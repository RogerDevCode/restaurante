package com.restaurante.backend.operacion;

import com.mysql.cj.jdbc.MysqlDataSource;
import com.restaurante.shared.dto.DashboardGerencialDto;
import com.restaurante.shared.dto.MatrizPermisosRolDto;
import com.restaurante.shared.dto.SolicitudCrearUsuarioDto;
import com.restaurante.shared.dto.UsuarioResumenDto;
import com.restaurante.shared.seguridad.CatalogoRolesPermisos;
import com.restaurante.shared.seguridad.CodificadorContrasenaPbkdf2;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Integración JDBC de Fase 7 en MySQL 8.4 efímero (usuarios, roles, clientes, dashboard, libro SENIAT y KDS). */
class RepositorioOperacionJdbcIT {

    private static MysqlDataSource dataSourceIntegracion() {
        String url = System.getProperty("DB_URL",
                "jdbc:mysql://127.0.0.1:3307/restaurante_test?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC");
        assertThat(url).matches("jdbc:mysql://127\\.0\\.0\\.1:3307/restaurante_test(?:\\?.*)?");
        MysqlDataSource ds = new MysqlDataSource();
        ds.setURL(url);
        ds.setUser(System.getProperty("DB_USER", "restaurante_test_app"));
        ds.setPassword(System.getProperty("DB_PASSWORD", "test_only_app_password"));
        return ds;
    }

    @Test
    void gestionaUsuariosPermisosDashboardLibroVentasYAuditoriaEnMysqlReal() {
        MysqlDataSource ds = dataSourceIntegracion();
        RepositorioOperacionJdbc repo = new RepositorioOperacionJdbc(ds);
        ServicioOperacionBackend servicio = new ServicioOperacionBackend(
                repo, new CodificadorContrasenaPbkdf2(), Clock.systemUTC());

        String correo = "fase7-" + UUID.randomUUID().toString().substring(0, 8) + "@restaurante.com";
        UsuarioResumenDto creado = servicio.crearUsuario(
                new SolicitudCrearUsuarioDto("Operador F7", correo, "Segura1234", "Cajero"));
        assertThat(creado.id()).isPositive();
        assertThat(servicio.listarUsuarios()).anyMatch(u -> u.id() == creado.id() && u.activo());

        servicio.cambiarEstadoUsuario(creado.id(), 999999, false);
        assertThat(servicio.listarUsuarios()).anyMatch(u -> u.id() == creado.id() && !u.activo());

        servicio.eliminarUsuario(creado.id(), 999999);
        assertThat(servicio.listarUsuarios()).noneMatch(u -> u.id() == creado.id());

        Map<String, Boolean> permisos = new LinkedHashMap<>();
        for (CatalogoRolesPermisos.AccionDefinida accion : CatalogoRolesPermisos.acciones()) {
            permisos.put(accion.nombre(), "COBRAR_PEDIDOS".equals(accion.nombre()) || "CONSULTAR_HISTORIAL".equals(accion.nombre()));
        }
        MatrizPermisosRolDto guardada = servicio.guardarPermisosRol("Cajero", new MatrizPermisosRolDto("Cajero", permisos));
        assertThat(guardada.permisos()).containsEntry("CONSULTAR_HISTORIAL", true);
        assertThat(servicio.obtenerPermisosRol("Cajero").permisos()).containsEntry("CONSULTAR_HISTORIAL", true);

        DashboardGerencialDto dash = servicio.obtenerDashboardGerencial();
        assertThat(dash).isNotNull();
        assertThat(servicio.buscarClientes("")).isNotNull();
        assertThat(servicio.listarFacturasRecientesDelDia()).isNotNull();

        LocalDate hoy = LocalDate.now();
        var libro = servicio.consultarLibroVentas(hoy.getYear(), hoy.getMonthValue(), "MES_COMPLETO");
        assertThat(libro.resumen()).isNotNull();

        assertThat(servicio.listarUsuariosInvolucradosAnulados()).isNotNull();
        assertThat(servicio.listarMesonerosActivos()).isNotNull();
        assertThat(servicio.obtenerEstadoCocina(true).ok()).isTrue();
    }
}
