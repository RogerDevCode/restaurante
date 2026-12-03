package com.restaurante.shared;

import com.restaurante.shared.config.CatalogoConfiguracionOperativa;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CatalogoConfiguracionOperativaTest {

    @Test
    void normalizaModosYFlagsOperativosPermitidos() {
        assertThat(CatalogoConfiguracionOperativa.validarYNormalizarEntrada(
                CatalogoConfiguracionOperativa.MODO_ATENCION, " opcion_a ")).isEqualTo("OPCION_A");
        assertThat(CatalogoConfiguracionOperativa.validarYNormalizarEntrada(
                CatalogoConfiguracionOperativa.MODO_SALIDA_TICKETS, "visor")).isEqualTo("VISOR_PDF");
        assertThat(CatalogoConfiguracionOperativa.validarYNormalizarEntrada(
                CatalogoConfiguracionOperativa.IMPRIMIR_COMANDA_COCINA, "true")).isEqualTo("1");
        assertThat(CatalogoConfiguracionOperativa.validarYNormalizarEntrada(
                CatalogoConfiguracionOperativa.PANTALLA_COCINA_HABILITADA, "NO")).isEqualTo("0");
        assertThat(CatalogoConfiguracionOperativa.validarYNormalizarEntrada(
                CatalogoConfiguracionOperativa.FILTRO_RAPIDO_PLATOS, "si")).isEqualTo("1");
        assertThat(CatalogoConfiguracionOperativa.validarYNormalizarEntrada(
                CatalogoConfiguracionOperativa.IMPRIMIR_LOGO_TICKET, "0")).isEqualTo("false");
        assertThat(CatalogoConfiguracionOperativa.validarYNormalizarEntrada(
                CatalogoConfiguracionOperativa.MESES_RETENCION_PEDIDOS, " 24 ")).isEqualTo("24");
        assertThat(CatalogoConfiguracionOperativa.validarYNormalizarEntrada(
                CatalogoConfiguracionOperativa.IMPRESORA_TICKETS, "  ")).isEqualTo("DEFAULT");
        assertThat(CatalogoConfiguracionOperativa.validarYNormalizarEntrada(
                CatalogoConfiguracionOperativa.CLIENTE_DEFAULT_NOMBRE, "  " + "A".repeat(150) + " "))
                .hasSize(150);
        assertThat(CatalogoConfiguracionOperativa.validarYNormalizarEntrada(
                CatalogoConfiguracionOperativa.CLIENTE_DEFAULT_DOCUMENTO, "V-12345678"))
                .isEqualTo("V-12345678");
        assertThat(CatalogoConfiguracionOperativa.validarYNormalizarEntrada(
                CatalogoConfiguracionOperativa.IMPRIMIR_COMANDA_COCINA, "yes")).isEqualTo("1");
        assertThat(CatalogoConfiguracionOperativa.validarYNormalizarEntrada(
                CatalogoConfiguracionOperativa.PANTALLA_COCINA_HABILITADA, "off")).isEqualTo("0");
        assertThat(CatalogoConfiguracionOperativa.normalizarModoAtencion("invalido", false)).isEqualTo("OPCION_B");
        assertThat(CatalogoConfiguracionOperativa.normalizarModoSalida("invalido", false)).isEqualTo("TERMICA_DIRECTA");
    }

    @Test
    void filtraSecretosYRutasCriticasDeLecturaYFallaAlEscribirClavesProhibidas() {
        Map<String, String> crudos = Map.of(
                "seguridad.rol.cajero.anular_factura_cobrada", "0",
                "pantalla_cocina_token", "secreto-kds",
                "pantalla_cocina_pin", "1234",
                "tunel_ssh_clave_privada", "BEGIN PRIVATE KEY",
                "tunel_ssh_token_admin", "adm-tok",
                "fiscal_proveedor_token", "tok-fiscal",
                "broma_inicio_conteo", "2",
                "tasa_dolar", "45.0000",
                "modo_atencion", "OPCION_C",
                "imprimir_comanda_cocina", "1"
        );

        Map<String, String> filtrados = CatalogoConfiguracionOperativa.filtrarClavesVisibles(crudos);
        assertThat(filtrados).containsExactlyInAnyOrderEntriesOf(Map.of(
                "modo_atencion", "OPCION_C",
                "imprimir_comanda_cocina", "1"
        ));

        for (String claveProhibida : java.util.List.of(
                "tasa_dolar",
                "iva_porcentaje",
                "seguridad.rol.cajero.cobrar_pedidos",
                "pantalla_cocina_token",
                "pantalla_cocina_pin",
                "tunel_ssh_clave_privada",
                "tunel_ssh_token_admin",
                "fiscal_proveedor_token",
                "fiscal_alicuota_igtf",
                "broma_inicio_conteo",
                "clave_desconocida")) {
            assertThatThrownBy(() -> CatalogoConfiguracionOperativa.validarYNormalizarEntrada(claveProhibida, "x"))
                    .isInstanceOf(ExcepcionApi.class)
                    .extracting(e -> ((ExcepcionApi) e).getCodigo())
                    .isEqualTo(CodigoErrorApi.VALIDACION);
        }
    }

    @Test
    void rechazaValoresInvalidosParaModosRetencionYBooleanos() {
        assertThatThrownBy(() -> CatalogoConfiguracionOperativa.validarYNormalizarEntrada(
                CatalogoConfiguracionOperativa.MODO_ATENCION, "MODO_INVENTADO"))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> CatalogoConfiguracionOperativa.validarYNormalizarEntrada(
                CatalogoConfiguracionOperativa.MODO_SALIDA_TICKETS, "IMPRESORA_MAGICA"))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> CatalogoConfiguracionOperativa.validarYNormalizarEntrada(
                CatalogoConfiguracionOperativa.MESES_RETENCION_PEDIDOS, "0"))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> CatalogoConfiguracionOperativa.validarYNormalizarEntrada(
                CatalogoConfiguracionOperativa.MESES_RETENCION_PEDIDOS, "601"))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> CatalogoConfiguracionOperativa.validarYNormalizarEntrada(
                CatalogoConfiguracionOperativa.IMPRIMIR_COMANDA_COCINA, "quizas"))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> CatalogoConfiguracionOperativa.validarYNormalizarEntrada(
                CatalogoConfiguracionOperativa.IMPRIMIR_COMANDA_COCINA, null))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> CatalogoConfiguracionOperativa.validarYNormalizarEntrada(
                CatalogoConfiguracionOperativa.IMPRESORA_TICKETS, "P".repeat(151)))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> CatalogoConfiguracionOperativa.validarYNormalizarEntrada(
                CatalogoConfiguracionOperativa.CLIENTE_DEFAULT_NOMBRE, "   "))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> CatalogoConfiguracionOperativa.validarYNormalizarEntrada(
                CatalogoConfiguracionOperativa.CLIENTE_DEFAULT_DOCUMENTO, "V".repeat(31)))
                .isInstanceOf(ExcepcionApi.class);
    }
}
