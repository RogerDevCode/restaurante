package com.restaurante.shared;

import com.restaurante.shared.seguridad.CatalogoRolesPermisos;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CatalogoRolesPermisosTest {

    @Test
    void reconoceRolesCanonicosYResuelveClaveConfiguracion() {
        assertThat(CatalogoRolesPermisos.esRolReconocido("Administrador")).isTrue();
        assertThat(CatalogoRolesPermisos.esRolReconocido("  Cajero  ")).isTrue();
        assertThat(CatalogoRolesPermisos.esRolReconocido("administrador")).isFalse();
        assertThat(CatalogoRolesPermisos.esRolReconocido(null)).isFalse();

        assertThat(CatalogoRolesPermisos.claveConfiguracion("Cajero", "COBRAR_PEDIDOS"))
                .isEqualTo("seguridad.rol.cajero.cobrar_pedidos");
        assertThatThrownBy(() -> CatalogoRolesPermisos.claveConfiguracion("Hacker", "COBRAR_PEDIDOS"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aplicaReglaSoloAdministradorYMatrizVaciaAlResolverPermisos() {
        // Admin siempre obtiene todas las acciones
        assertThat(CatalogoRolesPermisos.resolverPermisos("Administrador", Map.of()))
                .contains("GESTIONAR_USUARIOS", "ANULAR_FACTURA_COBRADA", "COBRAR_PEDIDOS");

        // Matriz vacía -> deniega todo por seguridad
        assertThat(CatalogoRolesPermisos.resolverPermisos("Cajero", Map.of())).isEmpty();

        // Rol no admin no puede recibir acciones soloAdministrador aunque estén en BD como "1"
        Map<String, String> bdManipulada = Map.of(
                "seguridad.rol.cajero.cobrar_pedidos", "1",
                "seguridad.rol.cajero.anular_factura_cobrada", "1",
                "seguridad.rol.cajero.consultar_historial", "0"
        );
        assertThat(CatalogoRolesPermisos.resolverPermisos("Cajero", bdManipulada))
                .containsExactly("COBRAR_PEDIDOS");
    }

    @Test
    void accionesSonUnicasYContienenRestriccionesCriticasDeAdministrador() {
        assertThat(CatalogoRolesPermisos.todosLosPermisos())
                .hasSameSizeAs(CatalogoRolesPermisos.acciones())
                .contains("ANULAR_FACTURA_COBRADA", "GESTIONAR_USUARIOS", "COBRAR_PEDIDOS");
        assertThat(CatalogoRolesPermisos.acciones().stream()
                .filter(CatalogoRolesPermisos.AccionDefinida::soloAdministrador)
                .map(CatalogoRolesPermisos.AccionDefinida::nombre))
                .contains("ANULAR_FACTURA_COBRADA", "GESTIONAR_ROLES_ACCESOS", "PURGAR_HISTORIAL");
    }
}
