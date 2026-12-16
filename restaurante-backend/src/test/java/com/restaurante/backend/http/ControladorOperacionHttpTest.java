package com.restaurante.backend.http;

import com.restaurante.backend.auth.ServicioAutenticacion;
import com.restaurante.backend.operacion.ServicioOperacionBackend;
import com.restaurante.backend.salud.ServicioSaludBackend;
import com.restaurante.shared.dto.ClienteResumenDto;
import com.restaurante.shared.dto.DashboardGerencialDto;
import com.restaurante.shared.dto.EstadoCocinaDto;
import com.restaurante.shared.dto.LibroVentasDto;
import com.restaurante.shared.dto.MesoneroResumenDto;
import com.restaurante.shared.dto.ResumenFiscalVentasDto;
import com.restaurante.shared.dto.UsuarioResumenDto;
import com.restaurante.shared.dto.UsuarioSesionDto;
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
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ControladorOperacionHttpTest {

    @Mock
    private ServicioSaludBackend servicioSalud;
    @Mock
    private ServicioAutenticacion servicioAuth;
    @Mock
    private ServicioOperacionBackend servicioOperacion;

    private final Clock clock = Clock.fixed(Instant.parse("2026-12-06T12:00:00Z"), ZoneOffset.UTC);

    @Test
    void exigeAutorizacionPorPermisoYRespondeRutasDeOperacion() {
        UsuarioSesionDto admin = new UsuarioSesionDto(
                1, "Admin", "admin@r.com", CatalogoRolesPermisos.ROL_ADMINISTRADOR, "DIRECTA",
                CatalogoRolesPermisos.todosLosPermisos());
        UsuarioSesionDto cajero = new UsuarioSesionDto(
                2, "Cajero", "cajero@r.com", CatalogoRolesPermisos.ROL_CAJERO, "DIRECTA",
                Set.of("COBRAR_PEDIDOS"));

        when(servicioAuth.consultarSesionActual("tok-admin")).thenReturn(admin);
        when(servicioAuth.consultarSesionActual("tok-cajero")).thenReturn(cajero);
        when(servicioOperacion.buscarClientes("pedro")).thenReturn(List.of(
                new ClienteResumenDto(1, "V-10", "Pedro", "", "", "", 1, new BigDecimal("20.00"), new BigDecimal("720.00"))));
        when(servicioOperacion.listarUsuarios()).thenReturn(List.of(
                new UsuarioResumenDto(1, "Admin", "admin@r.com", "Administrador", true)));
        when(servicioOperacion.obtenerDashboardGerencial()).thenReturn(
                new DashboardGerencialDto(BigDecimal.TEN, BigDecimal.TEN, 1, BigDecimal.TEN, BigDecimal.TEN,
                        1, 1, 0, List.of(), List.of(), List.of(), List.of()));
        when(servicioOperacion.consultarLibroVentas(2026, 12, "MES_COMPLETO")).thenReturn(
                new LibroVentasDto(List.of(),
                        new ResumenFiscalVentasDto(0, 0, 0, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO),
                        List.of()));
        when(servicioOperacion.listarMesonerosActivos()).thenReturn(List.of(
                new MesoneroResumenDto(1, "V-55", "Carlos", true)));
        when(servicioOperacion.listarMesonerosTodos()).thenReturn(List.of(
                new com.restaurante.shared.dto.MesoneroDetalleDto(1, "Carlos", "V-55", "0414", true)));
        when(servicioOperacion.registrarMesonero(org.mockito.ArgumentMatchers.any())).thenReturn(
                new com.restaurante.shared.dto.MesoneroDetalleDto(2, "Luis", "V-99", "0412", true));
        when(servicioOperacion.obtenerEstadoCocina(true)).thenReturn(
                new EstadoCocinaDto(true, true, 123L, 0, List.of()));
        when(servicioOperacion.cargarPreferenciaTabla(1, "dash_clientes")).thenReturn(
                Optional.of(new com.restaurante.shared.dto.PreferenciaTablaDto("dash_clientes", "{\"v\":1,\"w\":[0.5,0.5]}")));

        Javalin app = new AplicacionBackend(servicioSalud, servicioAuth, null, null, null, null, servicioOperacion, clock)
                .crearApp();

        JavalinTest.test(app, (server, client) -> {
            // Sin token -> 401
            assertThat(client.get("/api/v1/usuarios").code()).isEqualTo(401);
            // Mesoneros activos requiere sesión autenticada (evita enumeración de cédulas sin token)
            assertThat(client.get("/api/v1/mesoneros").code()).isEqualTo(401);
            assertThat(client.get("/api/v1/mesoneros", req -> req.header("Authorization", "Bearer tok-admin")).code())
                    .isEqualTo(200);
            // Cajero sin GESTIONAR_USUARIOS -> 403
            assertThat(client.get("/api/v1/usuarios", req -> req.header("Authorization", "Bearer tok-cajero")).code())
                    .isEqualTo(403);
            // Admin -> 200 en clientes, usuarios, dashboard, libro de ventas y cocina
            assertThat(client.get("/api/v1/clientes?q=pedro", req -> req.header("Authorization", "Bearer tok-admin")).code())
                    .isEqualTo(200);
            assertThat(client.get("/api/v1/usuarios", req -> req.header("Authorization", "Bearer tok-admin")).code())
                    .isEqualTo(200);
            assertThat(client.get("/api/v1/dashboard/estadisticas", req -> req.header("Authorization", "Bearer tok-admin")).code())
                    .isEqualTo(200);
            assertThat(client.get("/api/v1/reportes/libro-ventas?ano=2026&mes=12&periodo=MES_COMPLETO",
                    req -> req.header("Authorization", "Bearer tok-admin")).code()).isEqualTo(200);
            assertThat(client.get("/api/v1/cocina/comandas", req -> req.header("Authorization", "Bearer tok-admin")).code())
                    .isEqualTo(200);
            // Vistas web PWA / KDS / Gerencia servidas desde el backend unificado
            assertThat(client.get("/").code()).isEqualTo(200);
            assertThat(client.get("/cocina").code()).isEqualTo(200);
            assertThat(client.get("/gerencia").code()).isEqualTo(200);
            assertThat(client.get("/service-worker.js").code()).isEqualTo(200);
            assertThat(client.get("/manifest.json").code()).isEqualTo(200);
            assertThat(client.get("/api/v1/preferencias-tabla/dash_clientes",
                    req -> req.header("Authorization", "Bearer tok-admin")).code()).isEqualTo(200);
            // Mesoneros CRUD administrativo requiere EDITAR_CONFIGURACION
            assertThat(client.get("/api/v1/mesoneros/todos").code()).isEqualTo(401);
            assertThat(client.get("/api/v1/mesoneros/todos",
                    req -> req.header("Authorization", "Bearer tok-cajero")).code()).isEqualTo(403);
            assertThat(client.get("/api/v1/mesoneros/todos",
                    req -> req.header("Authorization", "Bearer tok-admin")).code()).isEqualTo(200);
            assertThat(client.post("/api/v1/mesoneros",
                    "{\"nombreCompleto\":\"Luis\",\"cedula\":\"V-99\",\"telefono\":\"0412\",\"activo\":true}",
                    req -> req.header("Authorization", "Bearer tok-admin")).code()).isEqualTo(201);
        });
    }
}
