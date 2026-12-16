package com.restaurante.backend.auth;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class ServicioSesionMesoneroBackendTest {
    private static final String CLAVE = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-03T15:00:00Z"), ZoneOffset.UTC);

    @Test
    void aceptaTokenHmacVigenteSoloParaMesoneroActivo() throws Exception {
        var servicio = new ServicioSesionMesoneroBackend(
                new RepositorioSesionMesoneroBackend() {
                    @Override public Optional<String> claveActualHex() { return Optional.of(CLAVE); }
                    @Override public Optional<String> nombreMesoneroActivo(int id) {
                        return id == 12 ? Optional.of("Ana Pérez") : Optional.empty();
                    }
                }, new ObjectMapper(), clock);
        String token = token("{\"sub\":12,\"cedula\":\"V-12\",\"nombre\":\"Ana Pérez\",\"rol\":\"MESONERO\",\"iat\":1796300000000,\"exp\":1796310001000,\"nonce\":\"n\"}");

        assertThat(servicio.validar(token)).contains(new ServicioSesionMesoneroBackend.SesionMesonero(12, "Ana Pérez"));
        assertThat(servicio.validar(token("{\"sub\":13,\"nombre\":\"No activo\",\"rol\":\"MESONERO\",\"exp\":1796310001000}"))).isEmpty();
    }

    @Test
    void rechazaFirmaExpiracionYRolInvalidos() throws Exception {
        var servicio = new ServicioSesionMesoneroBackend(
                new RepositorioSesionMesoneroBackend() {
                    @Override public Optional<String> claveActualHex() { return Optional.of(CLAVE); }
                    @Override public Optional<String> nombreMesoneroActivo(int id) { return Optional.of("Activo"); }
                }, new ObjectMapper(), clock);

        assertThat(servicio.validar("payload.firma-invalida")).isEmpty();
        assertThat(servicio.validar(token("{\"sub\":12,\"nombre\":\"Activo\",\"rol\":\"MESONERO\",\"exp\":1796300000000}"))).isEmpty();
        assertThat(servicio.validar(token("{\"sub\":12,\"nombre\":\"Activo\",\"rol\":\"ADMIN\",\"exp\":1796310000000}"))).isEmpty();
    }

    @Test
    void revocacionDurableInvalidaTokenPrevioDeMesonero() throws Exception {
        var cuts = new java.util.concurrent.ConcurrentHashMap<Integer, Long>();
        var servicio = new ServicioSesionMesoneroBackend(
                new RepositorioSesionMesoneroBackend() {
                    @Override public Optional<String> claveActualHex() { return Optional.of(CLAVE); }
                    @Override public Optional<String> nombreMesoneroActivo(int id) { return Optional.of("Ana Pérez"); }
                    @Override public void guardarCorteRevocacionMesonero(int id, long corteMs) {
                        cuts.merge(id, corteMs, Math::max);
                    }
                    @Override public long obtenerCorteRevocacionMesonero(int id) {
                        return cuts.getOrDefault(id, 0L);
                    }
                }, new ObjectMapper(), clock);

        String tokenPrevio = token("{\"sub\":12,\"nombre\":\"Ana Pérez\",\"rol\":\"MESONERO\",\"iat\":"
                + clock.millis() + ",\"exp\":" + (clock.millis() + 60_000) + "}");
        assertThat(servicio.validar(tokenPrevio)).isPresent();

        servicio.revocarSesionesDeMesonero(12);
        assertThat(servicio.validar(tokenPrevio)).isEmpty();
    }

    @Test
    void autenticarPorCodigoExigePinPbkdf2YRechazaIdOCedulaOInactivo() {
        var codificador = new com.restaurante.shared.seguridad.CodificadorContrasenaPbkdf2();
        String pinHash = codificador.hash("951753".toCharArray());
        var jtiRevocados = new java.util.concurrent.ConcurrentHashMap<String, Long>();
        var rowConPin = new RepositorioSesionMesoneroBackend.MesoneroActivoRow(12, "V-12345678", "Ana Pérez", pinHash);
        var rowSinPin = new RepositorioSesionMesoneroBackend.MesoneroActivoRow(13, "V-87654321", "Luis SinPin", "");

        var servicio = new ServicioSesionMesoneroBackend(
                new RepositorioSesionMesoneroBackend() {
                    @Override public Optional<String> claveActualHex() { return Optional.of(CLAVE); }
                    @Override public Optional<String> nombreMesoneroActivo(int id) {
                        return id == 12 ? Optional.of("Ana Pérez") : Optional.empty();
                    }
                    @Override public java.util.List<MesoneroActivoRow> listarMesonerosActivosConPin() {
                        return java.util.List.of(rowConPin, rowSinPin);
                    }
                    @Override public void registrarTokenMesoneroRevocado(String jti, long exp) { jtiRevocados.put(jti, exp); }
                    @Override public boolean esTokenMesoneroRevocado(String jti) { return jtiRevocados.containsKey(jti); }
                }, new ObjectMapper(), clock);

        // Rechaza ID secuencial ("1", "12") y cédula ("12345678", "87654321")
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> servicio.autenticarPorCodigo("12"))
                .isInstanceOf(com.restaurante.shared.error.ExcepcionApi.class);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> servicio.autenticarPorCodigo("12345678"))
                .isInstanceOf(com.restaurante.shared.error.ExcepcionApi.class);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> servicio.autenticarPorCodigo("87654321"))
                .isInstanceOf(com.restaurante.shared.error.ExcepcionApi.class);

        // Acepta PIN PBKDF2 correcto
        var emitido = servicio.autenticarPorCodigo("951753");
        assertThat(emitido.idMesonero()).isEqualTo(12);
        assertThat(servicio.validar(emitido.token())).isPresent();

        // Logout durable revoca el JTI del token de mesonero
        servicio.cerrarSesionMesonero(emitido.token());
        assertThat(servicio.validar(emitido.token())).isEmpty();
    }

    private static String token(String payload) throws Exception {
        String encoded = Base64.getUrlEncoder().withoutPadding().encodeToString(payload.getBytes(StandardCharsets.UTF_8));
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(HexFormat.of().parseHex(CLAVE), "HmacSHA256"));
        return encoded + "." + HexFormat.of().formatHex(mac.doFinal(encoded.getBytes(StandardCharsets.UTF_8)));
    }
}
