package Servicio;

import Modelo.ErrorAplicacionException;
import Modelo.Usuario;
import Servicio.PoliticaAcceso.Accion;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Paso 4.1 (Fase 4 · P2 · RT-06): matriz completa de los 7 roles canónicos
 * (ADMINISTRADOR, ASISTENTE, MESONERO, COCINERO, CAJERO, MAITRE, HOST) × las 19 acciones
 * de {@link PoliticaAcceso.Accion}.
 */
class PoliticaAccesoMatriz7RolesTest {

    private static final List<String> SIETE_ROLES = List.of(
            RolesSistema.ADMINISTRADOR,
            RolesSistema.ASISTENTE,
            RolesSistema.MESONERO,
            RolesSistema.COCINERO,
            RolesSistema.CAJERO,
            RolesSistema.MAITRE,
            RolesSistema.HOST);

    @Test
    void catalogoContieneExactamenteLos7RolesCanonicos() {
        assertThat(RolesSistema.todos()).containsExactlyInAnyOrderElementsOf(SIETE_ROLES);
        assertThat(Accion.values()).hasSize(19);
    }

    @Test
    void administradorActivoPermiteTodasLasAccionesYInactivoDeniegaTodas() {
        Usuario admin = usuario(RolesSistema.ADMINISTRADOR, true);
        PoliticaAcceso politicaActiva = new PoliticaAcceso(admin);
        assertThat(politicaActiva.esAdministrador()).isTrue();
        assertThat(politicaActiva.permisos()).containsExactlyInAnyOrder(Accion.values());
        for (Accion accion : Accion.values()) {
            assertThat(politicaActiva.permite(accion)).as("admin activo -> %s", accion).isTrue();
        }
        assertThat(politicaActiva.permite(null)).isFalse();

        PoliticaAcceso politicaInactiva = new PoliticaAcceso(admin, () -> false);
        assertThat(politicaInactiva.esAdministrador()).isFalse();
        for (Accion accion : Accion.values()) {
            assertThat(politicaInactiva.permite(accion)).as("admin inactivo -> %s", accion).isFalse();
        }
    }

    @Test
    void ningunRolNoAdministradorObtieneAccionesSoloAdministradorInclusoInyectadas() {
        Set<Accion> todas = EnumSet.allOf(Accion.class);
        List<Accion> soloAdmin = EnumSet.allOf(Accion.class).stream()
                .filter(Accion::soloAdministrador).toList();
        assertThat(soloAdmin).isNotEmpty();

        for (String rol : SIETE_ROLES) {
            if (RolesSistema.ADMINISTRADOR.equals(rol)) {
                continue;
            }
            Usuario u = usuario(rol, true);
            PoliticaAcceso politicaDefault = new PoliticaAcceso(u);
            PoliticaAcceso politicaInyectada = new PoliticaAcceso(u, () -> true, todas);

            assertThat(politicaDefault.esAdministrador()).as(rol).isFalse();
            assertThat(politicaInyectada.esAdministrador()).as(rol).isFalse();
            assertThat(politicaDefault.permite(null)).isFalse();

            for (Accion critica : soloAdmin) {
                assertThat(politicaDefault.permite(critica))
                        .as("default %s NO debe permitir %s", rol, critica).isFalse();
                assertThat(politicaInyectada.permite(critica))
                        .as("inyectado %s NO debe permitir %s", rol, critica).isFalse();
            }
        }
    }

    @Test
    void matrizPredeterminadaPorRolCoincideConConfiguracionAccesos() {
        for (String rol : SIETE_ROLES) {
            Usuario u = usuario(rol, true);
            PoliticaAcceso politica = new PoliticaAcceso(u);
            Set<Accion> esperados = ConfiguracionAccesosServicio.permisosPredeterminados(rol);
            for (Accion accion : Accion.values()) {
                boolean esperado = RolesSistema.ADMINISTRADOR.equals(rol)
                        || (!accion.soloAdministrador() && esperados.contains(accion));
                assertThat(politica.permite(accion))
                        .as("rol=%s accion=%s", rol, accion).isEqualTo(esperado);
            }
        }
    }

    @Test
    void sesionDenegadaORolInvalidoBloqueanSinBypass() {
        PoliticaAcceso denegada = PoliticaAcceso.denegada();
        assertThat(denegada.esAdministrador()).isFalse();
        for (Accion accion : Accion.values()) {
            assertThat(denegada.permite(accion)).isFalse();
        }

        assertThatThrownBy(() -> new PoliticaAcceso(null))
                .isInstanceOf(ErrorAplicacionException.class);
        assertThatThrownBy(() -> new PoliticaAcceso(new Usuario(9, "X", "x", "p", "RolInexistente")))
                .isInstanceOf(ErrorAplicacionException.class);
    }

    private static Usuario usuario(String rol, boolean activo) {
        Usuario u = new Usuario(10, "Prueba " + rol, "u_" + rol.toLowerCase(), "hash", rol);
        u.setActivo(activo);
        return u;
    }
}
