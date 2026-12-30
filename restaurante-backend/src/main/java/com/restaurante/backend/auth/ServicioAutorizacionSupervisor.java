package com.restaurante.backend.auth;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.restaurante.shared.dto.RespuestaAutorizacionSupervisorDto;
import com.restaurante.shared.dto.SolicitudAutorizacionSupervisorDto;
import com.restaurante.shared.dto.UsuarioSesionDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import com.restaurante.shared.seguridad.AccionesSupervisables;
import com.restaurante.shared.seguridad.CatalogoRolesPermisos;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Emite, verifica y consume atómicamente tokens HMAC-SHA256 de un solo uso para
 * autorización puntual de supervisor (modelo supermercado), sin alterar la sesión del operador.
 */
public final class ServicioAutorizacionSupervisor {

    public static final Duration TTL_TOKEN_SUPERVISOR = Duration.ofSeconds(60);
    private static final String DOMINIO_HMAC = "SUPERVISOR_OVERRIDE_V1";
    private static final String TIPO_TOKEN = "SUPERVISOR_OVERRIDE";
    private static final String ALGORITMO_HMAC = "HmacSHA256";
    private static final int MAX_CONSUMIDOS_EN_MEMORIA = 10_000;
    private static final int INTERVALO_PURGA = 128;
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final ServicioAutenticacion servicioAutenticacion;
    private final byte[] claveDerivada;
    private final Clock clock;
    private final ConcurrentHashMap<String, Instant> jtiConsumidos = new ConcurrentHashMap<>();
    private final AtomicInteger contadorVerificaciones = new AtomicInteger();

    public ServicioAutorizacionSupervisor(ServicioAutenticacion servicioAutenticacion, Clock clock) {
        this.servicioAutenticacion = Objects.requireNonNull(servicioAutenticacion, "servicioAutenticacion es obligatorio");
        this.clock = Objects.requireNonNull(clock, "clock es obligatorio");
        this.claveDerivada = servicioAutenticacion.derivarClaveDominio(DOMINIO_HMAC);
    }

    public RespuestaAutorizacionSupervisorDto autorizar(
            UsuarioSesionDto operador,
            SolicitudAutorizacionSupervisorDto solicitud
    ) {
        if (operador == null || operador.id() <= 0) {
            throw new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO, "Se requiere sesión de operador activa.");
        }
        Objects.requireNonNull(solicitud, "solicitud es obligatoria");
        if (!AccionesSupervisables.esSupervisable(solicitud.accion())) {
            throw new ExcepcionApi(CodigoErrorApi.PROHIBIDO, "La acción solicitada no admite autorización de supervisor.");
        }

        char[] clave = solicitud.clave().toCharArray();
        try {
            ServicioAutenticacion.UsuarioSupervisorVerificado supervisor =
                    servicioAutenticacion.verificarCredencialesSupervisor(solicitud.identificador(), clave);
            boolean tienePermiso = CatalogoRolesPermisos.ROL_ADMINISTRADOR.equals(supervisor.rol())
                    || supervisor.permisos().contains(solicitud.accion());
            if (!tienePermiso) {
                throw new ExcepcionApi(CodigoErrorApi.PROHIBIDO,
                        "El usuario indicado no tiene permiso de supervisión para esta acción.");
            }

            long ahoraMs = clock.instant().toEpochMilli();
            long iatMs = Math.max(ahoraMs, supervisor.iatMinimoMs());
            Instant expiraEn = Instant.ofEpochMilli(iatMs).plus(TTL_TOKEN_SUPERVISOR);
            PayloadSupervisor payload = new PayloadSupervisor(
                    TIPO_TOKEN,
                    UUID.randomUUID().toString(),
                    operador.id(),
                    supervisor.id(),
                    supervisor.nombre(),
                    supervisor.rol(),
                    solicitud.accion(),
                    solicitud.recursoId(),
                    solicitud.motivo(),
                    iatMs,
                    expiraEn.toEpochMilli()
            );
            String token = serializarYFirmar(payload);
            return new RespuestaAutorizacionSupervisorDto(
                    token,
                    expiraEn,
                    supervisor.id(),
                    supervisor.nombre(),
                    solicitud.accion(),
                    solicitud.recursoId()
            );
        } finally {
            Arrays.fill(clave, '\0');
        }
    }

    /** Verifica firma, vigencia, binding y revocación en caliente SIN marcar como consumido. */
    public AutorizacionSupervisorVerificada verificarSinConsumir(
            String tokenSupervisor,
            int operadorId,
            String accionEsperada,
            int recursoIdEsperado
    ) {
        PayloadSupervisor payload = validarCompleto(tokenSupervisor, operadorId, accionEsperada, recursoIdEsperado);
        if (jtiConsumidos.containsKey(payload.jti())) {
            throw prohibido("La autorización de supervisor ya fue utilizada.");
        }
        return aVerificada(payload);
    }

    /** Verifica y consume atómicamente el token de supervisor para que jamás pueda reutilizarse. */
    public AutorizacionSupervisorVerificada consumirUnUso(
            String tokenSupervisor,
            int operadorId,
            String accionEsperada,
            int recursoIdEsperado
    ) {
        PayloadSupervisor payload = validarCompleto(tokenSupervisor, operadorId, accionEsperada, recursoIdEsperado);
        Instant ahora = clock.instant();
        if (contadorVerificaciones.incrementAndGet() % INTERVALO_PURGA == 0
                || jtiConsumidos.size() >= MAX_CONSUMIDOS_EN_MEMORIA) {
            jtiConsumidos.entrySet().removeIf(e -> !ahora.isBefore(e.getValue()));
        }
        if (jtiConsumidos.size() >= MAX_CONSUMIDOS_EN_MEMORIA && !jtiConsumidos.containsKey(payload.jti())) {
            throw new ExcepcionApi(CodigoErrorApi.SERVICIO_NO_DISPONIBLE,
                    "Capacidad máxima de autorizaciones de supervisor alcanzada.");
        }
        Instant expiraEn = Instant.ofEpochMilli(payload.exp());
        if (jtiConsumidos.putIfAbsent(payload.jti(), expiraEn) != null) {
            throw prohibido("La autorización de supervisor ya fue utilizada.");
        }
        return aVerificada(payload);
    }

    private PayloadSupervisor validarCompleto(
            String tokenSupervisor,
            int operadorId,
            String accionEsperada,
            int recursoIdEsperado
    ) {
        if (operadorId <= 0 || recursoIdEsperado <= 0 || !AccionesSupervisables.esSupervisable(accionEsperada)) {
            throw prohibido("Autorización de supervisor inválida.");
        }
        if (tokenSupervisor == null || tokenSupervisor.isBlank()) {
            throw prohibido("Se requiere autorización de supervisor para esta operación.");
        }
        String[] partes = tokenSupervisor.trim().split("\\.", -1);
        if (partes.length != 2 || partes[0].isEmpty() || partes[1].isEmpty()) {
            throw prohibido("Token de supervisor malformado.");
        }
        String firmaEsperada = firmar(partes[0]);
        if (!MessageDigest.isEqual(
                partes[1].getBytes(StandardCharsets.UTF_8),
                firmaEsperada.getBytes(StandardCharsets.UTF_8))) {
            throw prohibido("Firma de autorización de supervisor inválida.");
        }
        PayloadSupervisor payload;
        try {
            byte[] decoded = Base64.getUrlDecoder().decode(partes[0]);
            payload = MAPPER.readValue(decoded, PayloadSupervisor.class);
        } catch (Exception ex) {
            throw prohibido("Token de supervisor inválido.");
        }
        if (payload == null
                || !TIPO_TOKEN.equals(payload.typ())
                || payload.jti() == null || payload.jti().isBlank()
                || payload.supId() <= 0
                || payload.supNombre() == null || payload.supNombre().isBlank()
                || payload.supRol() == null || payload.supRol().isBlank()
                || !AccionesSupervisables.esSupervisable(payload.accion())) {
            throw prohibido("Token de supervisor incompleto.");
        }
        Instant ahora = clock.instant();
        if (!ahora.isBefore(Instant.ofEpochMilli(payload.exp()))) {
            throw prohibido("La autorización de supervisor expiró; solicite una nueva.");
        }
        if (payload.opId() != operadorId
                || !accionEsperada.equals(payload.accion())
                || payload.recursoId() != recursoIdEsperado) {
            throw prohibido("La autorización de supervisor no corresponde a esta operación ni recurso.");
        }
        boolean vigente = servicioAutenticacion.verificarVigenciaSupervisor(
                payload.supId(), payload.supRol(), payload.iat(), accionEsperada);
        if (!vigente) {
            throw prohibido("El supervisor ya no está activo o no conserva el permiso requerido.");
        }
        return payload;
    }

    private String serializarYFirmar(PayloadSupervisor payload) {
        try {
            String payloadB64 = Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(MAPPER.writeValueAsBytes(payload));
            return payloadB64 + "." + firmar(payloadB64);
        } catch (Exception ex) {
            throw new IllegalStateException("No se pudo serializar el token de supervisor", ex);
        }
    }

    private String firmar(String payloadB64) {
        try {
            Mac mac = Mac.getInstance(ALGORITMO_HMAC);
            mac.init(new SecretKeySpec(claveDerivada, ALGORITMO_HMAC));
            byte[] firma = mac.doFinal((DOMINIO_HMAC + ":" + payloadB64).getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(firma);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("No se pudo calcular firma HMAC-SHA256 de supervisor", ex);
        }
    }

    private static AutorizacionSupervisorVerificada aVerificada(PayloadSupervisor p) {
        return new AutorizacionSupervisorVerificada(
                p.supId(), p.supNombre(), p.supRol(), p.accion(), p.recursoId(), p.motivo());
    }

    private static ExcepcionApi prohibido(String mensaje) {
        return new ExcepcionApi(CodigoErrorApi.PROHIBIDO, mensaje);
    }

    public record AutorizacionSupervisorVerificada(
            int supervisorId,
            String supervisorNombre,
            String supervisorRol,
            String accion,
            int recursoId,
            String motivo
    ) { }

    private record PayloadSupervisor(
            String typ,
            String jti,
            int opId,
            int supId,
            String supNombre,
            String supRol,
            String accion,
            int recursoId,
            String motivo,
            long iat,
            long exp
    ) { }
}
