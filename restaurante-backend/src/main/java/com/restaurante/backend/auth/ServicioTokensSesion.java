package com.restaurante.backend.auth;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/** Emite, valida y revoca tokens Bearer firmados con HMAC-SHA256 para sesiones multi-caja. */
public final class ServicioTokensSesion {

    private static final Logger LOGGER = LoggerFactory.getLogger(ServicioTokensSesion.class);
    private static final String ALGORITMO_HMAC = "HmacSHA256";
    private static final int MIN_BYTES_SECRETO = 32;
    private static final int INTERVALO_PURGA_VALIDACIONES = 128;
    private static final int MAX_REVOCADOS_EN_MEMORIA = 10_000;
    private static final Duration TTL_DEFAULT = Duration.ofHours(14);
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final byte[] claveSecreta;
    private final Clock clock;
    private final Duration ttl;
    private final int maxRevocadosEnMemoria;
    private final ConcurrentHashMap<String, Instant> revocadosPorId = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Integer, Long> revocadosPorUsuarioHastaSeq = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Long> revocadosPorRolHastaSeq = new ConcurrentHashMap<>();
    private final AtomicInteger contadorValidaciones = new AtomicInteger();
    private final AtomicLong secuenciaTokens = new AtomicLong();

    public ServicioTokensSesion(byte[] claveSecreta, Clock clock, Duration ttl) {
        this(claveSecreta, clock, ttl, MAX_REVOCADOS_EN_MEMORIA);
    }

    ServicioTokensSesion(byte[] claveSecreta, Clock clock, Duration ttl, int maxRevocadosEnMemoria) {
        Objects.requireNonNull(claveSecreta, "claveSecreta es obligatoria");
        if (claveSecreta.length < MIN_BYTES_SECRETO) {
            throw new IllegalArgumentException("La clave secreta debe tener al menos 32 bytes");
        }
        this.clock = Objects.requireNonNull(clock, "clock es obligatorio");
        Objects.requireNonNull(ttl, "ttl es obligatorio");
        if (ttl.isZero() || ttl.isNegative()) {
            throw new IllegalArgumentException("ttl debe ser positivo");
        }
        if (maxRevocadosEnMemoria <= 0) {
            throw new IllegalArgumentException("maxRevocadosEnMemoria debe ser positivo");
        }
        this.claveSecreta = claveSecreta.clone();
        this.ttl = ttl;
        this.maxRevocadosEnMemoria = maxRevocadosEnMemoria;
    }

    public static void validarSecretoOpcional(String secretoConfigurado) {
        if (secretoConfigurado != null && (secretoConfigurado.isBlank()
                || secretoConfigurado.getBytes(StandardCharsets.UTF_8).length < MIN_BYTES_SECRETO)) {
            throw new IllegalArgumentException(
                    "AUTH_TOKEN_SECRET debe no estar en blanco y tener al menos 32 bytes");
        }
    }

    public static ServicioTokensSesion conClaveOGenerada(String secretoConfigurado, Clock clock) {
        validarSecretoOpcional(secretoConfigurado);
        byte[] clave;
        if (secretoConfigurado != null) {
            clave = secretoConfigurado.getBytes(StandardCharsets.UTF_8);
        } else {
            LOGGER.warn("AUTH_TOKEN_SECRET no configurado; se usará una clave efímera en memoria (las sesiones expirarán al reiniciar el backend).");
            clave = new byte[MIN_BYTES_SECRETO];
            new SecureRandom().nextBytes(clave);
        }
        return new ServicioTokensSesion(clave, clock, TTL_DEFAULT);
    }

    public TokenEmitido emitir(int usuarioId, String rol, String caja) {
        return emitir(usuarioId, rol, caja, 0L);
    }

    public TokenEmitido emitir(int usuarioId, String rol, String caja, long iatMinimoMs) {
        if (usuarioId <= 0) {
            throw new IllegalArgumentException("usuarioId debe ser positivo");
        }
        if (rol == null || rol.isBlank()) {
            throw new IllegalArgumentException("rol es obligatorio");
        }
        Instant ahora = clock.instant();
        long iatMs = Math.max(ahora.toEpochMilli(), iatMinimoMs);
        Instant expira = Instant.ofEpochMilli(iatMs).plus(ttl);
        long seq = secuenciaTokens.incrementAndGet();
        PayloadToken payload = new PayloadToken(
                UUID.randomUUID().toString(),
                usuarioId,
                rol.trim(),
                caja == null ? "" : caja.trim(),
                iatMs,
                expira.toEpochMilli(),
                seq
        );
        try {
            byte[] jsonBytes = MAPPER.writeValueAsBytes(payload);
            String payloadB64 = Base64.getUrlEncoder().withoutPadding().encodeToString(jsonBytes);
            String firmaB64 = firmar(payloadB64);
            return new TokenEmitido(payloadB64 + "." + firmaB64, expira);
        } catch (Exception ex) {
            throw new IllegalStateException("No se pudo serializar el token de sesión", ex);
        }
    }

    public DatosTokenSesion validar(String token) {
        DatosTokenSesion datos = verificarFirmaYDecodificar(token);
        Instant ahora = clock.instant();
        if (!ahora.isBefore(datos.expiraEn())) {
            throw new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO, "Sesión expirada");
        }
        if (!revocadosPorId.isEmpty() && (contadorValidaciones.incrementAndGet() % INTERVALO_PURGA_VALIDACIONES == 0)) {
            purgarRevocadosExpirados(ahora);
        }
        if (revocadosPorId.containsKey(datos.idToken())) {
            throw new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO, "Sesión revocada");
        }
        Long corteUsuario = revocadosPorUsuarioHastaSeq.get(datos.usuarioId());
        if (corteUsuario != null && datos.secuencia() <= corteUsuario) {
            throw new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO, "Sesión revocada para el usuario");
        }
        Long corteRol = revocadosPorRolHastaSeq.get(datos.rol().toLowerCase(Locale.ROOT));
        if (corteRol != null && datos.secuencia() <= corteRol) {
            throw new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO, "Sesión revocada por cambio de permisos del rol");
        }
        return datos;
    }

    /** Revoca en caliente todos los tokens emitidos hasta este instante para un usuario. */
    public void revocarPorUsuario(int usuarioId) {
        if (usuarioId <= 0) {
            return;
        }
        long corte = secuenciaTokens.incrementAndGet();
        revocadosPorUsuarioHastaSeq.merge(usuarioId, corte, Math::max);
    }

    /** Revoca en caliente todos los tokens emitidos hasta este instante para un rol. */
    public void revocarPorRol(String rol) {
        if (rol == null || rol.isBlank()) {
            return;
        }
        long corte = secuenciaTokens.incrementAndGet();
        revocadosPorRolHastaSeq.merge(rol.trim().toLowerCase(Locale.ROOT), corte, Math::max);
    }

    /** Revoca el token de forma idempotente tras comprobar su firma criptográfica. */
    public DatosTokenSesion revocar(String token) {
        DatosTokenSesion datos = verificarFirmaYDecodificar(token);
        Instant ahora = clock.instant();
        purgarRevocadosExpirados(ahora);
        if (!ahora.isBefore(datos.expiraEn())) {
            return datos;
        }
        if (revocadosPorId.size() >= maxRevocadosEnMemoria && !revocadosPorId.containsKey(datos.idToken())) {
            throw new ExcepcionApi(CodigoErrorApi.SERVICIO_NO_DISPONIBLE,
                    "Capacidad máxima de revocaciones activas alcanzada");
        }
        revocadosPorId.put(datos.idToken(), datos.expiraEn());
        return datos;
    }

    /** Verifica firma y registra en caché en memoria solo si hay capacidad disponible (el caller persiste en BD). */
    public DatosTokenSesion registrarRevocadoSinExcederCapacidad(String token) {
        DatosTokenSesion datos = verificarFirmaYDecodificar(token);
        Instant ahora = clock.instant();
        purgarRevocadosExpirados(ahora);
        if (ahora.isBefore(datos.expiraEn())
                && (revocadosPorId.size() < maxRevocadosEnMemoria || revocadosPorId.containsKey(datos.idToken()))) {
            revocadosPorId.put(datos.idToken(), datos.expiraEn());
        }
        return datos;
    }

    private DatosTokenSesion verificarFirmaYDecodificar(String token) {
        if (token == null || token.isBlank()) {
            throw new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO, "Token de sesión inválido o ausente");
        }
        String[] partes = token.trim().split("\\.", -1);
        if (partes.length != 2 || partes[0].isEmpty() || partes[1].isEmpty()) {
            throw new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO, "Formato de token inválido");
        }
        String firmaEsperada = firmar(partes[0]);
        byte[] recibidaBytes = partes[1].getBytes(StandardCharsets.UTF_8);
        byte[] esperadaBytes = firmaEsperada.getBytes(StandardCharsets.UTF_8);
        if (!MessageDigest.isEqual(recibidaBytes, esperadaBytes)) {
            throw new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO, "Firma de token inválida");
        }

        PayloadToken payload;
        try {
            byte[] decoded = Base64.getUrlDecoder().decode(partes[0]);
            payload = MAPPER.readValue(decoded, PayloadToken.class);
        } catch (Exception ex) {
            throw new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO, "Token malformado");
        }
        if (payload == null || payload.jti() == null || payload.jti().isBlank()
                || payload.sub() <= 0 || payload.rol() == null || payload.rol().isBlank()
                || (payload.typ() != null && !payload.typ().isBlank())) {
            throw new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO, "Token incompleto");
        }
        return new DatosTokenSesion(
                payload.jti(),
                payload.sub(),
                payload.rol().trim(),
                payload.caja() == null ? "" : payload.caja().trim(),
                Instant.ofEpochMilli(payload.exp()),
                payload.seq(),
                payload.iat()
        );
    }

    private void purgarRevocadosExpirados(Instant ahora) {
        revocadosPorId.entrySet().removeIf(entry -> !ahora.isBefore(entry.getValue()));
    }

    /** Deriva una clave independiente de 32 bytes para otro dominio criptográfico sin exponer el secreto maestro. */
    byte[] derivarClaveDominio(String dominio) {
        if (dominio == null || dominio.isBlank()) {
            throw new IllegalArgumentException("El dominio de derivación es obligatorio");
        }
        try {
            Mac mac = Mac.getInstance(ALGORITMO_HMAC);
            mac.init(new SecretKeySpec(claveSecreta, ALGORITMO_HMAC));
            return mac.doFinal(dominio.trim().getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("No se pudo derivar clave HMAC de dominio", ex);
        }
    }

    private String firmar(String payloadB64) {
        try {
            Mac mac = Mac.getInstance(ALGORITMO_HMAC);
            mac.init(new SecretKeySpec(claveSecreta, ALGORITMO_HMAC));
            byte[] firma = mac.doFinal(payloadB64.getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(firma);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("No se pudo calcular firma HMAC-SHA256", ex);
        }
    }

    public record TokenEmitido(String token, Instant expiraEn) { }

    public record DatosTokenSesion(
            String idToken,
            int usuarioId,
            String rol,
            String caja,
            Instant expiraEn,
            long secuencia,
            long emitidoEnMs
    ) {
        public DatosTokenSesion(String idToken, int usuarioId, String rol, String caja, Instant expiraEn) {
            this(idToken, usuarioId, rol, caja, expiraEn, 0L, 0L);
        }

        public DatosTokenSesion(String idToken, int usuarioId, String rol, String caja, Instant expiraEn, long secuencia) {
            this(idToken, usuarioId, rol, caja, expiraEn, secuencia, 0L);
        }
    }

    private record PayloadToken(
            String jti,
            int sub,
            String rol,
            String caja,
            long iat,
            long exp,
            long seq,
            String typ
    ) {
        PayloadToken(String jti, int sub, String rol, String caja, long iat, long exp, long seq) {
            this(jti, sub, rol, caja, iat, exp, seq, null);
        }
    }
}
