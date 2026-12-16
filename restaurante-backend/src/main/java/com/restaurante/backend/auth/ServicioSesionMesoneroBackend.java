package com.restaurante.backend.auth;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import com.restaurante.shared.seguridad.CodificadorContrasenaPbkdf2;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Emite, valida y revoca sesiones HMAC de mesoneros para la comandera PWA.
 * Exige PIN personal enrolado y almacenado con PBKDF2 (nunca acepta ID ni cédula como secreto).
 */
public final class ServicioSesionMesoneroBackend {
    private static final String ALGORITMO = "HmacSHA256";
    private static final long DURACION_TOKEN_MS = Duration.ofHours(12).toMillis();
    private static final int MAX_FALLOS_CONSECUTIVOS = 5;
    private static final long BLOQUEO_MS = Duration.ofSeconds(30).toMillis();

    private final RepositorioSesionMesoneroBackend repositorio;
    private final ObjectMapper mapper;
    private final Clock clock;
    private final CodificadorContrasenaPbkdf2 codificador = new CodificadorContrasenaPbkdf2();
    private final ConcurrentHashMap<Integer, long[]> intentosPorMesonero = new ConcurrentHashMap<>();

    public ServicioSesionMesoneroBackend(RepositorioSesionMesoneroBackend repositorio, ObjectMapper mapper, Clock clock) {
        this.repositorio = Objects.requireNonNull(repositorio, "repositorio es obligatorio");
        this.mapper = Objects.requireNonNull(mapper, "mapper es obligatorio");
        this.clock = Objects.requireNonNull(clock, "clock es obligatorio");
    }

    public TokenMesoneroEmitido autenticarPorCodigo(String codigo) {
        if (codigo == null || codigo.isBlank() || codigo.trim().length() < 4 || codigo.trim().length() > 40) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "Debe ingresar un PIN de mesonero válido (mínimo 4 caracteres).");
        }
        char[] pinChars = codigo.trim().toCharArray();
        try {
            long ahoraMs = clock.millis();
            List<RepositorioSesionMesoneroBackend.MesoneroActivoRow> candidatos = repositorio.listarMesonerosActivosConPin();
            RepositorioSesionMesoneroBackend.MesoneroActivoRow mesonero = null;
            for (var candidato : candidatos) {
                String hash = candidato.pinHash();
                if (hash == null || hash.isBlank() || !codificador.esHashSoportado(hash)) {
                    continue;
                }
                if (codificador.verificar(pinChars, hash)) {
                    long[] estado = intentosPorMesonero.get(candidato.id());
                    if (estado != null && estado[1] > ahoraMs) {
                        throw new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO,
                                "PIN de mesonero bloqueado temporalmente por intentos fallidos.");
                    }
                    mesonero = candidato;
                    break;
                }
            }
            if (mesonero == null) {
                codificador.verificarDummyAntiTiming(pinChars);
                throw new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO,
                        "PIN de mesonero inválido, no asignado o usuario inactivo.");
            }
            intentosPorMesonero.remove(mesonero.id());

            String claveHex = repositorio.asegurarClaveActualHex()
                    .filter(k -> k.length() == 64)
                    .orElseThrow(() -> new ExcepcionApi(CodigoErrorApi.ERROR_INTERNO,
                            "No se pudo inicializar el secreto de sesión PWA."));
            try {
                byte[] clave = HexFormat.of().parseHex(claveHex);
                long cortePrevio = repositorio.obtenerCorteRevocacionMesonero(mesonero.id());
                long iat = Math.max(clock.millis(), cortePrevio > 0 ? cortePrevio + 1 : 0L);
                long expira = iat + DURACION_TOKEN_MS;
                String jti = UUID.randomUUID().toString();
                Map<String, Object> payload = new LinkedHashMap<>();
                payload.put("jti", jti);
                payload.put("sub", mesonero.id());
                payload.put("nombre", mesonero.nombre());
                payload.put("rol", "MESONERO");
                payload.put("iat", iat);
                payload.put("exp", expira);
                byte[] jsonBytes = mapper.writeValueAsBytes(payload);
                String b64 = Base64.getUrlEncoder().withoutPadding().encodeToString(jsonBytes);
                String firmaHex = HexFormat.of().formatHex(firmar(b64, clave));

                // Re-chequeo post-emisión anti-TOCTOU
                long cortePost = repositorio.obtenerCorteRevocacionMesonero(mesonero.id());
                if (cortePost > cortePrevio || repositorio.nombreMesoneroActivo(mesonero.id()).isEmpty()) {
                    throw new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO,
                            "PIN de mesonero inválido, no asignado o usuario inactivo.");
                }
                return new TokenMesoneroEmitido(mesonero.id(), mesonero.nombre(), b64 + "." + firmaHex, expira);
            } catch (ExcepcionApi ex) {
                throw ex;
            } catch (Exception ex) {
                throw new ExcepcionApi(CodigoErrorApi.ERROR_INTERNO, "Error generando token de mesonero.");
            }
        } finally {
            Arrays.fill(pinChars, '\0');
        }
    }

    public void registrarIntentoFallido(int idMesonero) {
        if (idMesonero <= 0) {
            return;
        }
        long ahora = clock.millis();
        intentosPorMesonero.compute(idMesonero, (k, prev) -> {
            int conteo = (prev != null && prev[1] <= ahora) ? (int) prev[0] + 1 : 1;
            long bloqueo = conteo >= MAX_FALLOS_CONSECUTIVOS ? ahora + BLOQUEO_MS : 0L;
            return new long[]{conteo, bloqueo};
        });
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
            String jti = payload.path("jti").asText("");
            String rol = payload.path("rol").asText("");
            String nombreToken = payload.path("nombre").asText("");
            if (id <= 0 || expira <= clock.millis() || !"MESONERO".equals(rol) || nombreToken.isBlank()) {
                return Optional.empty();
            }
            long corte = repositorio.obtenerCorteRevocacionMesonero(id);
            if (corte > 0 && iat <= corte) {
                return Optional.empty();
            }
            if (!jti.isBlank() && repositorio.esTokenMesoneroRevocado(jti)) {
                return Optional.empty();
            }
            Optional<String> nombreActivo = repositorio.nombreMesoneroActivo(id);
            if (nombreActivo.isEmpty()) return Optional.empty();
            return Optional.of(new SesionMesonero(id, nombreActivo.get()));
        } catch (Exception ex) {
            return Optional.empty();
        }
    }

    /** Revoca de forma durable un token PWA específico al cerrar sesión. */
    public void cerrarSesionMesonero(String token) {
        if (token == null || token.isBlank()) return;
        String[] partes = token.trim().split("\\.", -1);
        if (partes.length != 2) return;
        try {
            byte[] clave = HexFormat.of().parseHex(repositorio.claveActualHex().orElse(""));
            if (clave.length != 32) return;
            byte[] firmaRecibida = HexFormat.of().parseHex(partes[1]);
            byte[] firmaEsperada = firmar(partes[0], clave);
            if (!MessageDigest.isEqual(firmaEsperada, firmaRecibida)) return;
            JsonNode payload = mapper.readTree(Base64.getUrlDecoder().decode(partes[0]));
            String jti = payload.path("jti").asText("");
            long expira = payload.path("exp").asLong(0);
            int id = payload.path("sub").asInt(0);
            if (!jti.isBlank()) {
                repositorio.registrarTokenMesoneroRevocado(jti, expira > 0 ? expira : clock.millis() + DURACION_TOKEN_MS);
            } else if (id > 0) {
                revocarSesionesDeMesonero(id);
            }
        } catch (Exception ignored) {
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
