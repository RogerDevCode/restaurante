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
                CatalogoConfiguracionOperativa.FISCAL_ALICUOTA_IGTF, "3.5")).isEqualTo("3.50");
        assertThat(CatalogoConfiguracionOperativa.validarYNormalizarEntrada(
                CatalogoConfiguracionOperativa.IMPRESORA_TICKETS, "  ")).isEqualTo("DEFAULT");
        assertThat(CatalogoConfiguracionOperativa.validarYNormalizarEntrada(
                CatalogoConfiguracionOperativa.IMPRIMIR_COMANDA_LOCAL, "si")).isEqualTo("1");
        assertThat(CatalogoConfiguracionOperativa.validarYNormalizarEntrada(
                CatalogoConfiguracionOperativa.IMPRIMIR_COMANDA_LOCAL, "false")).isEqualTo("0");
        assertThat(CatalogoConfiguracionOperativa.validarYNormalizarEntrada(
                CatalogoConfiguracionOperativa.IMPRESORA_COCINA_IP, " 192.168.1.50 ")).isEqualTo("192.168.1.50");
        assertThat(CatalogoConfiguracionOperativa.validarYNormalizarEntrada(
                CatalogoConfiguracionOperativa.IMPRESORA_COCINA_IP, "impresora.local")).isEqualTo("impresora.local");
        assertThat(CatalogoConfiguracionOperativa.validarYNormalizarEntrada(
                CatalogoConfiguracionOperativa.IMPRESORA_COCINA_IP, "localhost")).isEqualTo("localhost");
        assertThat(CatalogoConfiguracionOperativa.validarYNormalizarEntrada(
                CatalogoConfiguracionOperativa.IMPRESORA_COCINA_IP, "   ")).isEmpty();
        assertThat(CatalogoConfiguracionOperativa.validarYNormalizarEntrada(
                CatalogoConfiguracionOperativa.IMPRESORA_COCINA_PUERTO, " 9101 ")).isEqualTo("9101");
        assertThat(CatalogoConfiguracionOperativa.validarYNormalizarEntrada(
                CatalogoConfiguracionOperativa.IMPRESORA_COCINA_PUERTO, "  ")).isEqualTo("9100");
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
        Map<String, String> crudos = Map.ofEntries(
                Map.entry("seguridad.rol.cajero.anular_factura_cobrada", "0"),
                Map.entry("pantalla_cocina_token", "secreto-kds"), Map.entry("pantalla_cocina_pin", "1234"),
                Map.entry("tunel_ssh_clave_privada", "BEGIN PRIVATE KEY"), Map.entry("tunel_ssh_token_admin", "adm-tok"),
                Map.entry("fiscal_proveedor_token", "tok-fiscal"), Map.entry("broma_inicio_conteo", "2"),
                Map.entry("tasa_dolar", "45.0000"), Map.entry("modo_atencion", "OPCION_C"),
                Map.entry("fiscal_alicuota_igtf", "3.00"), Map.entry("imprimir_comanda_cocina", "1"),
                Map.entry("imprimir_comanda_local", "1"), Map.entry("impresora_cocina_ip", "192.168.1.50"),
                Map.entry("impresora_cocina_puerto", "9100")
        );

        Map<String, String> filtrados = CatalogoConfiguracionOperativa.filtrarClavesVisibles(crudos);
        assertThat(filtrados).containsExactlyInAnyOrderEntriesOf(Map.of(
                "modo_atencion", "OPCION_C",
                "fiscal_alicuota_igtf", "3.00",
                "imprimir_comanda_cocina", "1",
                "imprimir_comanda_local", "1",
                "impresora_cocina_ip", "192.168.1.50",
                "impresora_cocina_puerto", "9100"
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
        assertThatThrownBy(() -> CatalogoConfiguracionOperativa.validarYNormalizarEntrada(
                CatalogoConfiguracionOperativa.FISCAL_ALICUOTA_IGTF, "100.01"))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> CatalogoConfiguracionOperativa.validarYNormalizarEntrada(
                CatalogoConfiguracionOperativa.FISCAL_ALICUOTA_IGTF, "3.001"))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> CatalogoConfiguracionOperativa.validarYNormalizarEntrada(
                CatalogoConfiguracionOperativa.IMPRESORA_COCINA_IP, "192.168.1.50; rm -rf /"))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> CatalogoConfiguracionOperativa.validarYNormalizarEntrada(
                CatalogoConfiguracionOperativa.IMPRESORA_COCINA_IP, "A".repeat(151)))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> CatalogoConfiguracionOperativa.validarYNormalizarEntrada(
                CatalogoConfiguracionOperativa.IMPRESORA_COCINA_IP, "A".repeat(254)))
                .isInstanceOf(ExcepcionApi.class);
        for (String hostInvalido : java.util.List.of(
                "192.168.1.50:9100", "192.168.1.256", "999.999.999.999", "host_con_guion_bajo.local",
                "impresora..local", "-impresora.local", "impresora.local-")) {
            assertThatThrownBy(() -> CatalogoConfiguracionOperativa.validarYNormalizarEntrada(
                    CatalogoConfiguracionOperativa.IMPRESORA_COCINA_IP, hostInvalido))
                    .as("host inválido: %s", hostInvalido)
                    .isInstanceOf(ExcepcionApi.class);
        }
        assertThatThrownBy(() -> CatalogoConfiguracionOperativa.validarYNormalizarEntrada(
                CatalogoConfiguracionOperativa.IMPRESORA_COCINA_PUERTO, "0"))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> CatalogoConfiguracionOperativa.validarYNormalizarEntrada(
                CatalogoConfiguracionOperativa.IMPRESORA_COCINA_PUERTO, "65536"))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> CatalogoConfiguracionOperativa.validarYNormalizarEntrada(
                CatalogoConfiguracionOperativa.IMPRESORA_COCINA_PUERTO, "abc"))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> CatalogoConfiguracionOperativa.validarYNormalizarEntrada(
                CatalogoConfiguracionOperativa.IMPRIMIR_COMANDA_LOCAL, "quizas"))
                .isInstanceOf(ExcepcionApi.class);
    }

    @Test
    void normalizaIndicacionesCocinaUnaPorLineaSinDuplicados() {
        String entrada = "  Término medio \r\n\nBien cocido\rSin cebolla\nsin CEBOLLA\n  Salsa aparte  \n";
        assertThat(CatalogoConfiguracionOperativa.validarYNormalizarEntrada(
                CatalogoConfiguracionOperativa.INDICACIONES_COCINA, entrada))
                .isEqualTo("Término medio\nBien cocido\nSin cebolla\nSalsa aparte");
        assertThat(CatalogoConfiguracionOperativa.validarYNormalizarEntrada(
                CatalogoConfiguracionOperativa.INDICACIONES_COCINA, "   \n\n"))
                .isEqualTo("");
        assertThat(CatalogoConfiguracionOperativa.esClaveVisible(
                CatalogoConfiguracionOperativa.INDICACIONES_COCINA)).isTrue();
        assertThat(CatalogoConfiguracionOperativa.filtrarClavesVisibles(Map.of(
                "indicaciones_cocina", "Sin cebolla",
                "pantalla_cocina_token", "secreto")))
                .containsExactly(Map.entry("indicaciones_cocina", "Sin cebolla"));
    }

    @Test
    void listaIndicacionesUsaDefectoSoloSiClaveAusenteOIlegible() {
        assertThat(CatalogoConfiguracionOperativa.indicacionesCocinaComoLista(null))
                .containsExactly("Término medio", "Bien cocido", "Sin cebolla", "Bien fría",
                        "Salsa aparte", "Hielo aparte", "Para llevar");
        assertThat(CatalogoConfiguracionOperativa.indicacionesCocinaComoLista("")).isEmpty();
        assertThat(CatalogoConfiguracionOperativa.indicacionesCocinaComoLista("con comillas ' rotas"))
                .containsExactly("Término medio", "Bien cocido", "Sin cebolla", "Bien fría",
                        "Salsa aparte", "Hielo aparte", "Para llevar");
        assertThat(CatalogoConfiguracionOperativa.indicacionesCocinaComoLista("Sin sal\r\nPoco picante"))
                .containsExactly("Sin sal", "Poco picante");
    }

    @Test
    void rechazaIndicacionesCocinaInvalidas() {
        String clave = CatalogoConfiguracionOperativa.INDICACIONES_COCINA;
        assertThatThrownBy(() -> CatalogoConfiguracionOperativa.validarYNormalizarEntrada(clave,
                String.join("\n", java.util.stream.IntStream.rangeClosed(1, 21).mapToObj(i -> "Opcion " + i).toList())))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> CatalogoConfiguracionOperativa.validarYNormalizarEntrada(clave, "A".repeat(61)))
                .isInstanceOf(ExcepcionApi.class);
        for (String hostil : java.util.List.of(
                "Sin 'cebolla'", "Con \"sal\"", "Ruta \\temp", "<script>alert(1)</script>", "a;b", "a=b",
                "Precio $5", "Llave {x}", "Tick `x`", "Con\ttab", "Emoji 😀")) {
            assertThatThrownBy(() -> CatalogoConfiguracionOperativa.validarYNormalizarEntrada(clave, hostil))
                    .isInstanceOf(ExcepcionApi.class);
        }
        assertThatThrownBy(() -> CatalogoConfiguracionOperativa.validarYNormalizarEntrada(clave, null))
                .isInstanceOf(ExcepcionApi.class);
    }

    @Test
    void validaClavesOperativasDeSalonPorLimpiarYAlertas() {
        assertThat(CatalogoConfiguracionOperativa.validarYNormalizarEntrada(
                CatalogoConfiguracionOperativa.MESA_ESTADO_POR_LIMPIAR, "si")).isEqualTo("1");
        assertThat(CatalogoConfiguracionOperativa.validarYNormalizarEntrada(
                CatalogoConfiguracionOperativa.MESA_ESTADO_POR_LIMPIAR, "0")).isEqualTo("0");
        assertThat(CatalogoConfiguracionOperativa.validarYNormalizarEntrada(
                CatalogoConfiguracionOperativa.MESA_ALERTA_ESPERA_MIN, " 45 ")).isEqualTo("45");
        assertThat(CatalogoConfiguracionOperativa.validarYNormalizarEntrada(
                CatalogoConfiguracionOperativa.MESA_ALERTA_ESPERA_MIN, "0")).isEqualTo("0");
        assertThat(CatalogoConfiguracionOperativa.validarYNormalizarEntrada(
                CatalogoConfiguracionOperativa.MESA_ALERTA_CUENTA_MIN, "15")).isEqualTo("15");

        assertThatThrownBy(() -> CatalogoConfiguracionOperativa.validarYNormalizarEntrada(
                CatalogoConfiguracionOperativa.MESA_ALERTA_ESPERA_MIN, "481")).isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> CatalogoConfiguracionOperativa.validarYNormalizarEntrada(
                CatalogoConfiguracionOperativa.MESA_ALERTA_CUENTA_MIN, "-1")).isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> CatalogoConfiguracionOperativa.validarYNormalizarEntrada(
                CatalogoConfiguracionOperativa.MESA_ALERTA_CUENTA_MIN, "241")).isInstanceOf(ExcepcionApi.class);
    }
}
