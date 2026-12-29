package com.restaurante.backend.http;

import com.restaurante.backend.auth.ServicioAutenticacion;
import com.restaurante.backend.operacion.ServicioOperacionBackend;
import com.restaurante.backend.salud.ServicioSaludBackend;
import com.restaurante.shared.dto.ItemEstadisticaMesoneroDto;
import com.restaurante.shared.dto.UsuarioSesionDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import com.restaurante.shared.seguridad.CatalogoRolesPermisos;
import io.javalin.Javalin;
import io.javalin.testtools.JavalinTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ControladorOperacionHttpEstadisticasMesonerosTest {

    @Mock private ServicioSaludBackend servicioSalud;
    @Mock private ServicioAutenticacion servicioAuth;
    @Mock private ServicioOperacionBackend servicioOperacion;

    private final Clock clock = Clock.fixed(Instant.parse("2026-12-29T12:00:00Z"), ZoneOffset.UTC);

    @Test
    void exigeAutenticacionPermisoYValidaFechasEnEndpointDeMesoneros() {
        UsuarioSesionDto admin = new UsuarioSesionDto(
                1, "Admin", "admin@r.com", CatalogoRolesPermisos.ROL_ADMINISTRADOR, "DIRECTA",
                CatalogoRolesPermisos.todosLosPermisos());
        UsuarioSesionDto sinHistorial = new UsuarioSesionDto(
                2, "Cajero", "cajero@r.com", CatalogoRolesPermisos.ROL_CAJERO, "DIRECTA",
                Set.of("COBRAR_PEDIDOS"));

        when(servicioAuth.consultarSesionActual("tok-admin")).thenReturn(admin);
        when(servicioAuth.consultarSesionActual("tok-sin")).thenReturn(sinHistorial);
        when(servicioOperacion.listarEstadisticasMesoneros(
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 29)))
                .thenReturn(List.of(new ItemEstadisticaMesoneroDto(
                        "Ana", true, 5, 1,
                        new BigDecimal("150.00"), new BigDecimal("6000.00"), new BigDecimal("12.00"))));
        when(servicioOperacion.listarEstadisticasMesoneros(null, null)).thenReturn(List.of());
        when(servicioOperacion.listarEstadisticasMesoneros(LocalDate.of(2026, 12, 29), null))
                .thenThrow(new ExcepcionApi(CodigoErrorApi.VALIDACION, "Debe indicar ambas fechas."));

        Javalin app = new AplicacionBackend(servicioSalud, servicioAuth, null, null, null, null, servicioOperacion, clock)
                .crearApp();
        JavalinTest.test(app, (server, client) -> {
            assertThat(client.get("/api/v1/dashboard/estadisticas-mesoneros").code()).isEqualTo(401);

            var r403 = client.get("/api/v1/dashboard/estadisticas-mesoneros",
                    req -> req.header("Authorization", "Bearer tok-sin"));
            assertThat(r403.code()).isEqualTo(403);

            var r400Formato = client.get("/api/v1/dashboard/estadisticas-mesoneros?desde=no-es-fecha&hasta=2026-12-29",
                    req -> req.header("Authorization", "Bearer tok-admin"));
            assertThat(r400Formato.code()).isEqualTo(400);

            var r400Parcial = client.get("/api/v1/dashboard/estadisticas-mesoneros?desde=2026-12-29",
                    req -> req.header("Authorization", "Bearer tok-admin"));
            assertThat(r400Parcial.code()).isEqualTo(400);

            var r200Rango = client.get("/api/v1/dashboard/estadisticas-mesoneros?desde=2026-12-01&hasta=2026-12-29",
                    req -> req.header("Authorization", "Bearer tok-admin"));
            assertThat(r200Rango.code()).isEqualTo(200);
            String body = r200Rango.body().string();
            assertThat(body).contains("\"nombre\":\"Ana\"").contains("\"pedidos\":5")
                    .contains("\"anuladas\":1").contains("\"ticketPromedioUsd\":30.00")
                    .contains("\"cortesiasUsd\":12.00");

            var r200Hist = client.get("/api/v1/dashboard/estadisticas-mesoneros",
                    req -> req.header("Authorization", "Bearer tok-admin"));
            assertThat(r200Hist.code()).isEqualTo(200);
        });
    }
}
