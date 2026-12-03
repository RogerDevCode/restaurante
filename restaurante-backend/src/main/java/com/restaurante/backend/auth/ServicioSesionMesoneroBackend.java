package com.restaurante.backend.auth;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Objects;
import java.util.Optional;

/** Valida sesiones HMAC emitidas por GestorTokensApi, respetando expiración y baja del mesonero. */
public final class ServicioSesionMesoneroBackend {
    private static final String ALGORITMO = "HmacSHA256";
    private final RepositorioSesionMesoneroBackend repositorio;
    private final ObjectMapper mapper;
    private final Clock clock;

    public ServicioSesionMesoneroBackend(RepositorioSesionMesoneroBackend repositorio, ObjectMapper mapper, Clock clock) {
        this.repositorio = Objects.requireNonNull(repositorio, "repositorio es obligatorio");
        this.mapper = Objects.requireNonNull(mapper, "mapper es obligatorio");
        this.clock = Objects.requireNonNull(clock, "clock es obligatorio");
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
            String rol = payload.path("rol").asText("");
            String nombreToken = payload.path("nombre").asText("");
            if (id <= 0 || expira <= clock.millis() || !"MESONERO".equals(rol) || nombreToken.isBlank()) {
                return Optional.empty();
            }
            Optional<String> nombreActivo = repositorio.nombreMesoneroActivo(id);
            if (nombreActivo.isEmpty()) return Optional.empty();
            return Optional.of(new SesionMesonero(id, nombreActivo.get()));
        } catch (Exception ex) {
            return Optional.empty();
        }
    }

    private static byte[] firmar(String payload, byte[] clave) throws Exception {
        Mac mac = Mac.getInstance(ALGORITMO);
        mac.init(new SecretKeySpec(clave, ALGORITMO));
        return mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
    }

    public record SesionMesonero(int idMesonero, String nombre) { }
}
