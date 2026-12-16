package com.restaurante.backend.auth;

import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ServicioTokensSesionTest {

    private static final byte[] SECRETO = "0123456789abcdef0123456789abcdef".getBytes(StandardCharsets.UTF_8);

    @Test
    void emiteYValidaTokensIndependientesParaMultiplesCajasDelMismoUsuario() {
        Instant t0 = Instant.parse("2026-12-02T15:00:00Z");
        Clock reloj = Clock.fixed(t0, ZoneOffset.UTC);
        ServicioTokensSesion servicio = new ServicioTokensSesion(SECRETO, reloj, Duration.ofHours(8));

        var emitido1 = servicio.emitir(10, "Cajero", "CAJA-1");
        var emitido2 = servicio.emitir(10, "Cajero", "CAJA-2");

        assertThat(emitido1.token()).isNotEqualTo(emitido2.token());
        assertThat(emitido1.expiraEn()).isEqualTo(t0.plus(Duration.ofHours(8)));

        ServicioTokensSesion.DatosTokenSesion datos1 = servicio.validar(emitido1.token());
        ServicioTokensSesion.DatosTokenSesion datos2 = servicio.validar(emitido2.token());

        assertThat(datos1.usuarioId()).isEqualTo(10);
        assertThat(datos1.rol()).isEqualTo("Cajero");
        assertThat(datos1.caja()).isEqualTo("CAJA-1");
        assertThat(datos2.caja()).isEqualTo("CAJA-2");
        assertThat(datos2.idToken()).isNotEqualTo(datos1.idToken());
    }

    @Test
    void respetaLimiteDeExpiracionYRechazaTokensManipuladosBase64CorruptoOIncompletos() {
        AtomicReference<Instant> ahora = new AtomicReference<>(Instant.parse("2026-12-02T15:00:00Z"));
        Clock relojMutable = new Clock() {
            @Override public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
            @Override public Clock withZone(java.time.ZoneId zone) { return this; }
            @Override public Instant instant() { return ahora.get(); }
        };
        ServicioTokensSesion servicio = new ServicioTokensSesion(SECRETO, relojMutable, Duration.ofSeconds(60));
        String token = servicio.emitir(5, "Administrador", "").token();

        ahora.set(Instant.parse("2026-12-02T15:00:59.999Z"));
        assertThat(servicio.validar(token).usuarioId()).isEqualTo(5);

        ahora.set(Instant.parse("2026-12-02T15:01:00Z"));
        assertThatThrownBy(() -> servicio.validar(token))
                .isInstanceOf(ExcepcionApi.class)
                .satisfies(e -> assertThat(((ExcepcionApi) e).getCodigo()).isEqualTo(CodigoErrorApi.NO_AUTORIZADO));

        ahora.set(Instant.parse("2026-12-02T15:00:10Z"));
        String manipulado = token.substring(0, token.length() - 1) + (token.endsWith("A") ? "B" : "A");
        String payloadIncompleto = Base64.getUrlEncoder().withoutPadding().encodeToString("{}".getBytes(StandardCharsets.UTF_8));
        assertThatThrownBy(() -> servicio.validar(manipulado)).isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> servicio.validar("sin-punto")).isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> servicio.validar("a.b.c")).isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> servicio.validar(".firma")).isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> servicio.validar("no-b64!.firma")).isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> servicio.validar(payloadIncompleto + ".firmaInvalida")).isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> servicio.validar("   ")).isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> servicio.validar(null)).isInstanceOf(ExcepcionApi.class);
    }

    @Test
    void revocaSoloElTokenCerradoYPurgaRevocadosExpirados() {
        AtomicReference<Instant> ahora = new AtomicReference<>(Instant.parse("2026-12-02T15:00:00Z"));
        Clock reloj = new Clock() {
            @Override public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
            @Override public Clock withZone(java.time.ZoneId zone) { return this; }
            @Override public Instant instant() { return ahora.get(); }
        };
        ServicioTokensSesion servicio = new ServicioTokensSesion(SECRETO, reloj, Duration.ofHours(1));

        String tokenCaja1 = servicio.emitir(7, "Cajero", "CAJA-1").token();
        String tokenCaja2 = servicio.emitir(7, "Cajero", "CAJA-2").token();

        servicio.revocar(tokenCaja1);

        assertThatThrownBy(() -> servicio.validar(tokenCaja1)).isInstanceOf(ExcepcionApi.class);
        assertThat(servicio.validar(tokenCaja2).caja()).isEqualTo("CAJA-2");

        // Avanza el tiempo y fuerza barrido de expirados tras intervalo de validaciones
        ahora.set(ahora.get().plus(Duration.ofHours(2)));
        String tokenNuevo = servicio.emitir(7, "Cajero", "CAJA-2").token();
        for (int i = 0; i < 130; i++) {
            assertThat(servicio.validar(tokenNuevo).usuarioId()).isEqualTo(7);
        }
    }

    @Test
    void rechazaSecretoDebilEnBlancoTtlNoPositivoYArgumentosInvalidos() {
        Clock reloj = Clock.systemUTC();
        assertThatThrownBy(() -> new ServicioTokensSesion("corto".getBytes(StandardCharsets.UTF_8), reloj, Duration.ofHours(1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ServicioTokensSesion(SECRETO, reloj, Duration.ZERO))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ServicioTokensSesion.conClaveOGenerada("corto", reloj))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ServicioTokensSesion.conClaveOGenerada(" ".repeat(32), reloj))
                .isInstanceOf(IllegalArgumentException.class);

        ServicioTokensSesion servicio = ServicioTokensSesion.conClaveOGenerada(null, reloj);
        assertThatThrownBy(() -> servicio.emitir(0, "Cajero", "CAJA-1")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> servicio.emitir(1, " ", "CAJA-1")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rechazaPayloadsCorruptosOIncompletosConFirmaHmacValidaYLogoutEsIdempotente() throws Exception {
        AtomicReference<Instant> ahora = new AtomicReference<>(Instant.parse("2026-12-02T15:00:00Z"));
        Clock reloj = new Clock() {
            @Override public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
            @Override public Clock withZone(java.time.ZoneId zone) { return this; }
            @Override public Instant instant() { return ahora.get(); }
        };
        ServicioTokensSesion servicio = new ServicioTokensSesion(SECRETO, reloj, Duration.ofHours(1));

        for (String json : new String[]{
                "{json-corrupto",
                "{}",
                "{\"jti\":\" \",\"sub\":1,\"rol\":\"Cajero\",\"exp\":9999999999999}",
                "{\"jti\":\"id-1\",\"sub\":0,\"rol\":\"Cajero\",\"exp\":9999999999999}",
                "{\"jti\":\"id-1\",\"sub\":1,\"rol\":\" \",\"exp\":9999999999999}"
        }) {
            String tokenFirmado = firmarPayloadManual(json);
            assertThatThrownBy(() -> servicio.validar(tokenFirmado))
                    .isInstanceOf(ExcepcionApi.class)
                    .satisfies(e -> assertThat(((ExcepcionApi) e).getCodigo()).isEqualTo(CodigoErrorApi.NO_AUTORIZADO));
        }

        // Revocación idempotente (2da vez no falla con 401)
        String token = servicio.emitir(3, "Cajero", "CAJA-1").token();
        servicio.revocar(token);
        servicio.revocar(token);
        assertThatThrownBy(() -> servicio.validar(token)).isInstanceOf(ExcepcionApi.class);

        // Límite de revocaciones activas responde 503 y token expirado no ocupa capacidad
        ServicioTokensSesion servicioAcotado = new ServicioTokensSesion(SECRETO, reloj, Duration.ofHours(1), 2);
        String t1 = servicioAcotado.emitir(1, "Cajero", "CAJA-1").token();
        String t2 = servicioAcotado.emitir(2, "Cajero", "CAJA-2").token();
        String t3 = servicioAcotado.emitir(3, "Cajero", "CAJA-3").token();
        servicioAcotado.revocar(t1);
        servicioAcotado.revocar(t2);
        assertThatThrownBy(() -> servicioAcotado.revocar(t3))
                .isInstanceOf(ExcepcionApi.class)
                .satisfies(e -> assertThat(((ExcepcionApi) e).getCodigo()).isEqualTo(CodigoErrorApi.SERVICIO_NO_DISPONIBLE));
        ahora.set(ahora.get().plus(Duration.ofHours(2)));
        servicioAcotado.revocar(t3);
        ahora.set(Instant.parse("2026-12-02T15:00:00Z"));

        // Concurrencia de validación + purga + revocación
        String tokenConcurrente = servicio.emitir(4, "Cajero", "CAJA-2").token();
        int hilos = 6;
        CountDownLatch arrancar = new CountDownLatch(1);
        AtomicInteger validacionesOk = new AtomicInteger();
        try (var pool = Executors.newFixedThreadPool(hilos)) {
            for (int i = 0; i < hilos; i++) {
                final int idx = i;
                pool.submit(() -> {
                    arrancar.await();
                    for (int n = 0; n < 30; n++) {
                        if (idx == 0 && n == 25) {
                            servicio.revocar(tokenConcurrente);
                        } else {
                            try {
                                servicio.validar(tokenConcurrente);
                                validacionesOk.incrementAndGet();
                            } catch (ExcepcionApi ignored) {
                            }
                        }
                    }
                    return null;
                });
            }
            arrancar.countDown();
            pool.shutdown();
            assertThat(pool.awaitTermination(5, TimeUnit.SECONDS)).isTrue();
        }
        assertThat(validacionesOk.get()).isGreaterThan(0);
    }

    @Test
    void revocarPorUsuarioInvalidaTokensPreviosSinAfectarOtrosNiNuevosLogins() {
        Instant t0 = Instant.parse("2026-12-02T15:00:00Z");
        ServicioTokensSesion servicio = new ServicioTokensSesion(SECRETO, Clock.fixed(t0, ZoneOffset.UTC), Duration.ofHours(1));
        String tokenPrevioU7 = servicio.emitir(7, "Cajero", "Caja-1").token();
        String tokenOtroU8 = servicio.emitir(8, "Cajero", "Caja-2").token();

        servicio.revocarPorUsuario(7);

        assertThatThrownBy(() -> servicio.validar(tokenPrevioU7))
                .isInstanceOf(ExcepcionApi.class)
                .extracting("codigo")
                .isEqualTo(CodigoErrorApi.NO_AUTORIZADO);
        assertThat(servicio.validar(tokenOtroU8).usuarioId()).isEqualTo(8);

        String tokenNuevoU7 = servicio.emitir(7, "Cajero", "Caja-1").token();
        assertThat(servicio.validar(tokenNuevoU7).usuarioId()).isEqualTo(7);
    }

    @Test
    void revocarPorRolInvalidaSesionesDelRolSinAfectarOtrosRoles() {
        Instant t0 = Instant.parse("2026-12-02T15:00:00Z");
        ServicioTokensSesion servicio = new ServicioTokensSesion(SECRETO, Clock.fixed(t0, ZoneOffset.UTC), Duration.ofHours(1));
        String tokenCajero = servicio.emitir(10, "Cajero", "Caja-1").token();
        String tokenAdmin = servicio.emitir(1, "Administrador", "Caja-0").token();

        servicio.revocarPorRol("cajero");

        assertThatThrownBy(() -> servicio.validar(tokenCajero))
                .isInstanceOf(ExcepcionApi.class)
                .extracting("codigo")
                .isEqualTo(CodigoErrorApi.NO_AUTORIZADO);
        assertThat(servicio.validar(tokenAdmin).usuarioId()).isEqualTo(1);

        String tokenCajeroNuevo = servicio.emitir(10, "Cajero", "Caja-1").token();
        assertThat(servicio.validar(tokenCajeroNuevo).usuarioId()).isEqualTo(10);
    }

    private static String firmarPayloadManual(String jsonPayload) throws Exception {
        String payloadB64 = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(jsonPayload.getBytes(StandardCharsets.UTF_8));
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(SECRETO, "HmacSHA256"));
        String firmaB64 = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(mac.doFinal(payloadB64.getBytes(StandardCharsets.UTF_8)));
        return payloadB64 + "." + firmaB64;
    }
}
