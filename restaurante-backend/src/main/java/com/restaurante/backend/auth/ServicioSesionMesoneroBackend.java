package com.restaurante.backend.auth;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** Emite y valida sesiones HMAC de mesoneros para la comandera PWA, respetando expiración y baja. */
public final class ServicioSesionMesoneroBackend {
    private static final String ALGORITMO = "HmacSHA256";
    private static final long DURACION_TOKEN_MS = Duration.ofHours(12).toMillis();

    private final RepositorioSesionMesoneroBackend repositorio;
    private final ObjectMapper mapper;
    private final Clock clock;

    public ServicioSesionMesoneroBackend(RepositorioSesionMesoneroBackend repositorio, ObjectMapper mapper, Clock clock) {
        this.repositorio = Objects.requireNonNull(repositorio, "repositorio es obligatorio");
        this.mapper = Objects.requireNonNull(mapper, "mapper es obligatorio");
        this.clock = Objects.requireNonNull(clock, "clock es obligatorio");
    }

    public TokenMesoneroEmitido autenticarPorCodigo(String codigo) {
        if (codigo == null || codigo.isBlank() || codigo.trim().length() > 40) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "Debe ingresar el código o cédula del mesonero.");
        }
        RepositorioSesionMesoneroBackend.MesoneroActivoRow mesonero = repositorio
                .buscarMesoneroActivoPorCodigo(codigo.trim())
                .orElseThrow(() -> new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO,
                        "Código o cédula de mesonero inválido o inactivo."));
        String claveHex = repositorio.asegurarClaveActualHex()
                .filter(k -> k.length() == 64)
                .orElseThrow(() -> new ExcepcionApi(CodigoErrorApi.ERROR_INTERNO,
                        "No se pudo inicializar el secreto de sesión PWA."));
        try {
            byte[] clave = HexFormat.of().parseHex(claveHex);
            long cortePrevio = repositorio.obtenerCorteRevocacionMesonero(mesonero.id());
            long iat = Math.max(clock.millis(), cortePrevio > 0 ? cortePrevio + 1 : 0L);
            long expira = iat + DURACION_TOKEN_MS;
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("sub", mesonero.id());
            payload.put("nombre", mesonero.nombre());
            payload.put("rol", "MESONERO");
            payload.put("iat", iat);
            payload.put("exp", expira);
            byte[] jsonBytes = mapper.writeValueAsBytes(payload);
            String b64 = Base64.getUrlEncoder().withoutPadding().encodeToString(jsonBytes);
            String firmaHex = HexFormat.of().formatHex(firmar(b64, clave));
            return new TokenMesoneroEmitido(mesonero.id(), mesonero.nombre(), b64 + "." + firmaHex, expira);
        } catch (Exception ex) {
            throw new ExcepcionApi(CodigoErrorApi.ERROR_INTERNO, "Error generando token de mesonero.");
        }
    }

    public Optional<SesionMesonero> validar(String token) {
        if (token == null || token.isBlank()) return Optional.empty();
        String[] partes = token.trim().split("\\.", -1);
        if (partes.length != 2 || partes[0].isBlank() || partes[1].isBlank()) return Optional.empty();
        try {
            byte[] clave = HexFormat.of().parseHex(repositorio.claveActualHex().orElse(""));
            if (clave.length != 32) return Optional.empty();
            byte[] firmaRecibida = HexFormat.of().parseHex(partes[1]);
            byte[] firmaEsperada = firmar(partes[0], clave);
            if (!MessageDigest.isEqual(firmaEsperada, firmaRecibida)) return Optional.empty();

            JsonNode payload = mapper.readTree(Base64.getUrlDecoder().decode(partes[0]));
            int id = payload.path("sub").asInt(0);
            long expira = payload.path("exp").asLong(0);
            long iat = payload.path("iat").asLong(0);
            String rol = payload.path("rol").asText("");
            String nombreToken = payload.path("nombre").asText("");
            if (id <= 0 || expira <= clock.millis() || !"MESONERO".equals(rol) || nombreToken.isBlank()) {
                return Optional.empty();
            }
            long corte = repositorio.obtenerCorteRevocacionMesonero(id);
            if (corte > 0 && iat <= corte) {
                return Optional.empty();
            }
            Optional<String> nombreActivo = repositorio.nombreMesoneroActivo(id);
            if (nombreActivo.isEmpty()) return Optional.empty();
            return Optional.of(new SesionMesonero(id, nombreActivo.get()));
        } catch (Exception ex) {
            return Optional.empty();
        }
    }

    /** Revoca de forma durable todas las sesiones PWA activas del mesonero indicado. */
    public void revocarSesionesDeMesonero(int idMesonero) {
        if (idMesonero <= 0) {
            return;
        }
        long corte = Math.max(clock.millis(), repositorio.obtenerCorteRevocacionMesonero(idMesonero) + 1);
        repositorio.guardarCorteRevocacionMesonero(idMesonero, corte);
    }

    private static byte[] firmar(String payload, byte[] clave) throws Exception {
        Mac mac = Mac.getInstance(ALGORITMO);
        mac.init(new SecretKeySpec(clave, ALGORITMO));
        return mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
    }

    public record SesionMesonero(int idMesonero, String nombre) { }

    public record TokenMesoneroEmitido(int idMesonero, String nombre, String token, long expiraEnMs) { }
}
