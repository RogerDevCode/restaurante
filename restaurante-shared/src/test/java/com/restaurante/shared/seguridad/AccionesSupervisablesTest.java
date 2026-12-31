package com.restaurante.shared.seguridad;

import com.restaurante.shared.dto.PagoCobroDto;
import com.restaurante.shared.dto.SolicitudAnularFugaDto;
import com.restaurante.shared.dto.SolicitudAutorizacionSupervisorDto;
import com.restaurante.shared.dto.SolicitudCobroDto;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AccionesSupervisablesTest {

    @Test
    void soloCuatroAccionesOperativasSonSupervisables() {
        assertThat(AccionesSupervisables.todas()).containsExactlyInAnyOrder(
                "RETIRAR_ITEMS_ENVIADOS",
                "CANCELAR_CUENTA_PENDIENTE",
                "APLICAR_CORTESIA",
                "ANULAR_FACTURA_COBRADA",
                "APLICAR_TASA_SECUNDARIA"
        );
        for (String ok : AccionesSupervisables.todas()) {
            assertThat(AccionesSupervisables.esSupervisable(ok)).as(ok).isTrue();
        }
        for (String prohibida : List.of(
                "GESTIONAR_USUARIOS",
                "GESTIONAR_ROLES_ACCESOS",
                "EDITAR_CONFIGURACION",
                "PURGAR_HISTORIAL",
                "GESTIONAR_CIERRE_CAJA",
                "EDITAR_PEDIDOS_ABIERTOS",
                "",
                "INEXISTENTE")) {
            assertThat(AccionesSupervisables.esSupervisable(prohibida)).as(prohibida).isFalse();
        }
        assertThat(AccionesSupervisables.esSupervisable(null)).isFalse();
    }

    @Test
    void retirarItemsEnviadosEsFailClosedEnMatrizExistenteYConcedidoAlAdministrador() {
        Map<String, String> matrizPrevia = Map.of(
                CatalogoRolesPermisos.claveConfiguracion("Cajero", "COBRAR_PEDIDOS"), "1",
                CatalogoRolesPermisos.claveConfiguracion("Cajero", "OPERAR_MESAS"), "1"
        );
        Set<String> cajero = CatalogoRolesPermisos.resolverPermisos("Cajero", matrizPrevia);
        assertThat(cajero).doesNotContain(CatalogoRolesPermisos.ACCION_RETIRAR_ITEMS_ENVIADOS);

        Set<String> admin = CatalogoRolesPermisos.resolverPermisos("Administrador", Map.of());
        assertThat(admin).contains(CatalogoRolesPermisos.ACCION_RETIRAR_ITEMS_ENVIADOS);

        Map<String, String> matrizConcedida = Map.of(
                CatalogoRolesPermisos.claveConfiguracion("Cajero", CatalogoRolesPermisos.ACCION_RETIRAR_ITEMS_ENVIADOS), "1"
        );
        assertThat(CatalogoRolesPermisos.resolverPermisos("Cajero", matrizConcedida))
                .contains(CatalogoRolesPermisos.ACCION_RETIRAR_ITEMS_ENVIADOS);
    }

    @Test
    void solicitudSupervisorRedactaClaveEnToStringYValidaCampos() {
        SolicitudAutorizacionSupervisorDto dto = new SolicitudAutorizacionSupervisorDto(
                "admin", "ClaveSuperSecreta99!", "RETIRAR_ITEMS_ENVIADOS", 104, "Cliente se arrepintió");
        assertThat(dto.toString()).doesNotContain("ClaveSuperSecreta99!").contains("[REDACTED]");

        assertThatThrownBy(() -> new SolicitudAutorizacionSupervisorDto(
                "admin", "clave", "GESTIONAR_USUARIOS", 104, "motivo"))
                .hasMessageContaining("supervisable");
        assertThatThrownBy(() -> new SolicitudAutorizacionSupervisorDto(
                "admin", "clave", "RETIRAR_ITEMS_ENVIADOS", 0, "motivo"))
                .hasMessageContaining("recurso");
    }

    @Test
    void solicitudCobroDetectaCortesiaYAnularFugaConservaCompatibilidad() {
        SolicitudCobroDto cortesia = new SolicitudCobroDto(
                1, "Cliente", "V-1",
                List.of(new PagoCobroDto("CORTESIA", "USD", BigDecimal.TEN, BigDecimal.TEN, BigDecimal.ZERO, null, 1)),
                "Cortesía gerencial");
        assertThat(cortesia.esCortesia()).isTrue();

        SolicitudCobroDto efectivo = new SolicitudCobroDto(
                1, "Cliente", "V-1",
                List.of(new PagoCobroDto("EFECTIVO_USD", "USD", BigDecimal.TEN, BigDecimal.TEN, BigDecimal.ZERO, null, 1)),
                "");
        assertThat(efectivo.esCortesia()).isFalse();
        assertThat(efectivo.usaTasaSecundaria()).isFalse();

        SolicitudCobroDto conTasaSec = new SolicitudCobroDto(
                1, "Cliente", "V-1",
                List.of(new PagoCobroDto("EFECTIVO_BS", "VES", new BigDecimal("520.00"), new BigDecimal("520.00"), BigDecimal.ZERO, null, 1)),
                "", new BigDecimal("52.0"));
        assertThat(conTasaSec.usaTasaSecundaria()).isTrue();
        assertThat(conTasaSec.tasaSecundariaAplicada()).isEqualByComparingTo("52.0000");

        assertThat(com.restaurante.shared.config.CatalogoConfiguracionOperativa.esClaveVisible(
                com.restaurante.shared.config.CatalogoConfiguracionOperativa.TASA_DOLAR_SECUNDARIA)).isFalse();
        assertThat(com.restaurante.shared.dto.TasaSecundariaDto.activa(new BigDecimal("52.5")).tasa())
                .isEqualByComparingTo("52.5000");
        assertThat(com.restaurante.shared.dto.TasaSecundariaDto.noConfigurada().configurada()).isFalse();

        SolicitudAnularFugaDto legado = new SolicitudAnularFugaDto(2, "Fuga");
        assertThat(legado.enviarRetiroCocina()).isFalse();
        assertThat(legado.imprimirEnCliente()).isFalse();

        SolicitudAnularFugaDto retiroUltimo = new SolicitudAnularFugaDto(2, "Se arrepintió", true, true);
        assertThat(retiroUltimo.enviarRetiroCocina()).isTrue();
        assertThat(retiroUltimo.imprimirEnCliente()).isTrue();
    }
}
