package com.restaurante.backend.http;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.restaurante.backend.auth.ServicioAutenticacion;
import com.restaurante.backend.operacion.ServicioOperacionBackend;
import com.restaurante.backend.salud.ServicioSaludBackend;
import com.restaurante.shared.dto.DashboardGerencialDto;
import com.restaurante.shared.dto.ItemInventarioDto;
import com.restaurante.shared.dto.ResumenVentasDto;
import com.restaurante.shared.dto.TicketAnuladoReporteDto;
import com.restaurante.shared.dto.UsuarioSesionDto;
import com.restaurante.shared.seguridad.CatalogoRolesPermisos;
import io.javalin.Javalin;
import io.javalin.testtools.JavalinTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ControladorOperacionTelemetriaUxTddTest {

    @Mock
    private ServicioSaludBackend servicioSalud;
    @Mock
    private ServicioAutenticacion servicioAuth;
    @Mock
    private ServicioOperacionBackend servicioOperacion;

    private final Clock clock = Clock.fixed(Instant.parse("2026-12-18T12:00:00Z"), ZoneOffset.UTC);
    private final ObjectMapper mapper = AplicacionBackend.crearObjectMapper();

    @Test
    void gerenciaHtmlIncluyeSemaforoDeltaAyerBarrasYPillsPeriodo() throws IOException {
        String gerenciaHtml;
        try (InputStream is = ControladorOperacionTelemetriaUxTddTest.class.getClassLoader()
                .getResourceAsStream("web/gerencia.html")) {
            assertThat(is).as("web/gerencia.html debe existir en el classpath").isNotNull();
            gerenciaHtml = new String(is.readAllBytes(), StandardCharsets.UTF_8);
        }

        assertThat(gerenciaHtml)
                .as("Debe existir el semáforo operativo #semaforoOperativo")
                .contains("id=\"semaforoOperativo\"");

        assertThat(gerenciaHtml)
                .as("Debe existir #txtDeltaAyer y #txtTicketPromedio")
                .contains("id=\"txtDeltaAyer\"")
                .contains("id=\"txtTicketPromedio\"");

        assertThat(gerenciaHtml)
                .as("Deben existir clases CSS .metodo-bar-track y .metodo-bar-fill")
                .contains(".metodo-bar-track")
                .contains(".metodo-bar-fill");

        assertThat(gerenciaHtml)
                .as("Deben existir pills de período 1-clic (.periodo-pill / seleccionarPeriodoInforme)")
                .contains("periodo-pill")
                .contains("seleccionarPeriodoInforme(");

        for (String periodo : List.of("HOY", "AYER", "7D", "30D", "RANGO")) {
            assertThat(gerenciaHtml)
                    .as("Debe existir pill de 1 clic para el período " + periodo)
                    .containsPattern(Pattern.compile("seleccionarPeriodoInforme\\(['\"]" + periodo + "['\"]\\)"));
        }

        assertThat(gerenciaHtml)
                .as("Debe usarse font-variant-numeric: tabular-nums")
                .containsPattern(Pattern.compile("font-variant-numeric:\\s*tabular-nums"));
    }

    @Test
    void telemetriaResumenIncluyeAyerTicketPromedioYAlertas() {
        UsuarioSesionDto admin = new UsuarioSesionDto(
                1, "Admin", "admin@r.com", CatalogoRolesPermisos.ROL_ADMINISTRADOR, "DIRECTA",
                CatalogoRolesPermisos.todosLosPermisos());
        when(servicioAuth.consultarSesionActual("tok-admin")).thenReturn(admin);

        LocalDate hoy = LocalDate.now();
        LocalDate ayer = hoy.minusDays(1);

        when(servicioOperacion.obtenerDashboardGerencial()).thenReturn(
                new DashboardGerencialDto(
                        new BigDecimal("120.00"),
                        new BigDecimal("6000.00"),
                        3,
                        new BigDecimal("120.00"),
                        new BigDecimal("6000.00"),
                        3,
                        5,
                        2,
                        List.of(),
                        List.of(),
                        List.of(),
                        List.of()));

        when(servicioOperacion.obtenerResumenVentas(ayer, ayer, "telemetria")).thenReturn(
                new ResumenVentasDto(
                        ayer.toString(),
                        ayer.toString(),
                        new BigDecimal("100.00"),
                        new BigDecimal("5000.00"),
                        2,
                        new BigDecimal("50.00"),
                        List.of()));

        when(servicioOperacion.listarInventario()).thenReturn(List.of(
                new ItemInventarioDto(1, "Pollo", "Platos", 0, 5, true, false),
                new ItemInventarioDto(2, "Carne", "Platos", 2, 5, true, false)));

        TicketAnuladoReporteDto anulado1 = new TicketAnuladoReporteDto(
                10, "Salon", 1, "MESA", "Carlos", hoy.toString(), 1700000000000L,
                new BigDecimal("15.00"), new BigDecimal("750.00"), new BigDecimal("50.0000"),
                "Cliente 1", "V-1", "Admin", "Error", "ANULACION", false);
        TicketAnuladoReporteDto anulado2 = new TicketAnuladoReporteDto(
                11, "Salon", 2, "MESA", "Carlos", hoy.toString(), 1700000001000L,
                new BigDecimal("20.00"), new BigDecimal("1000.00"), new BigDecimal("50.0000"),
                "Cliente 2", "V-2", "Admin", "Error", "ANULACION", true);
        when(servicioOperacion.consultarTicketsAnulados(hoy, hoy, null, null, null, null))
                .thenReturn(List.of(anulado1, anulado2));

        Javalin app = new AplicacionBackend(servicioSalud, servicioAuth, null, null, null, null, servicioOperacion, clock)
                .crearApp();

        JavalinTest.test(app, (server, client) -> {
            var res = client.get("/api/v1/telemetria/resumen",
                    req -> req.header("Authorization", "Bearer tok-admin"));
            assertThat(res.code()).isEqualTo(200);

            JsonNode root = mapper.readTree(res.body().string());
            JsonNode ventas = root.path("ventas");
            JsonNode operaciones = root.path("operaciones");

            assertThat(ventas.path("ventas_usd").asDouble()).isEqualTo(120.0);
            assertThat(ventas.path("ventas_ayer_usd").asDouble()).isEqualTo(100.0);
            assertThat(ventas.path("ticket_promedio_usd").asDouble()).isEqualTo(40.0);

            assertThat(operaciones.path("platos_agotados").asInt()).isEqualTo(1);
            assertThat(operaciones.path("platos_stock_bajo").asInt()).isEqualTo(1);
            assertThat(operaciones.path("anulados_hoy").asInt()).isEqualTo(2);

            // Caso borde: pedidosHoy == 0 -> ticket_promedio_usd == 0.0 sin división por cero
            when(servicioOperacion.obtenerDashboardGerencial()).thenReturn(
                    new DashboardGerencialDto(
                            BigDecimal.ZERO,
                            BigDecimal.ZERO,
                            0,
                            BigDecimal.ZERO,
                            BigDecimal.ZERO,
                            0,
                            0,
                            0,
                            List.of(),
                            List.of(),
                            List.of(),
                            List.of()));

            var resCero = client.get("/api/v1/telemetria/resumen",
                    req -> req.header("Authorization", "Bearer tok-admin"));
            assertThat(resCero.code()).isEqualTo(200);

            JsonNode rootCero = mapper.readTree(resCero.body().string());
            assertThat(rootCero.path("ventas").path("ticket_promedio_usd").asDouble()).isEqualTo(0.0);
        });
    }
}
