package com.restaurante.backend.http;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

class ControladorWebPwaUxContratoTest {

    private static String pwaHtml;

    @BeforeAll
    static void cargarPwaHtml() throws IOException {
        // Verifica que el controlador puede instanciarse y cargar los recursos web
        new ControladorWebPwaHttp();
        try (InputStream is = ControladorWebPwaHttp.class.getClassLoader().getResourceAsStream("web/pwa.html")) {
            assertThat(is).as("web/pwa.html debe existir en el classpath").isNotNull();
            pwaHtml = new String(is.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void targetsTactilesYNumerosTabularesPresentes() {
        assertThat(pwaHtml)
                .as(".chip debe tener min-height de 42px o 44px")
                .containsPattern(Pattern.compile("\\.chip\\s*\\{[^}]*min-height:\\s*(42|44)px", Pattern.DOTALL));

        assertThat(pwaHtml)
                .as(".btn-add debe tener width: 48px y height: 48px")
                .containsPattern(Pattern.compile("\\.btn-add\\s*\\{[^}]*width:\\s*48px;[^}]*height:\\s*48px;", Pattern.DOTALL));

        assertThat(pwaHtml)
                .as(".tab-btn debe tener min-height: 44px")
                .containsPattern(Pattern.compile("\\.tab-btn\\s*\\{[^}]*min-height:\\s*44px", Pattern.DOTALL));

        assertThat(pwaHtml)
                .as("Debe usarse font-variant-numeric: tabular-nums")
                .containsPattern(Pattern.compile("font-variant-numeric:\\s*tabular-nums"));
    }

    @Test
    void mesaMuestraTiempoActivoYAlertaDemora() {
        assertThat(pwaHtml)
                .as("Debe existir regla CSS .mesa-card.demora")
                .contains(".mesa-card.demora");

        assertThat(pwaHtml)
                .as("Debe existir clase .mesa-tiempo")
                .contains(".mesa-tiempo");

        assertThat(pwaHtml)
                .as("Debe evaluar minutos_activa >= 45 para alertar demora")
                .containsPattern(Pattern.compile("minutos_activa\\s*>=\\s*45"));
    }

    @Test
    void buscadorTieneLimpiarEnUnToqueYFrecuentes() {
        assertThat(pwaHtml)
                .as("Debe existir el botón #btnLimpiarBuscar")
                .contains("id=\"btnLimpiarBuscar\"");

        assertThat(pwaHtml)
                .as("Debe existir la función limpiarBusquedaPlatos()")
                .contains("limpiarBusquedaPlatos()");

        assertThat(pwaHtml)
                .as("Debe existir el contenedor #frecuentesWrap")
                .contains("id=\"frecuentesWrap\"");

        assertThat(pwaHtml)
                .as("Debe persistir frecuencia de platos en pwa_frecuencia_platos_v1")
                .contains("pwa_frecuencia_platos_v1");
    }

    @Test
    void tarjetaPlatoMuestraContadorYValidaVariantesObligatorias() {
        assertThat(pwaHtml)
                .as("Debe existir .badge-en-ronda en la tarjeta de plato")
                .contains("badge-en-ronda");

        assertThat(pwaHtml)
                .as("Debe existir .btn-minus-card en la tarjeta de plato")
                .contains("btn-minus-card");

        assertThat(pwaHtml)
                .as("Debe existir var-req-badge para variantes obligatorias")
                .contains("var-req-badge");

        String cuerpoEnviarComanda = extraerFuncion(pwaHtml, "enviarComanda");
        assertThat(cuerpoEnviarComanda)
                .as("enviarComanda debe validar grupos con g.obligatorio")
                .contains("g.obligatorio");

        assertThat(pwaHtml)
                .as("Debe conservar btn-add, chip[data-opcion-id] y data-linea-id")
                .contains("btn-add")
                .contains("chip[data-opcion-id]")
                .contains("data-linea-id");
    }

    @Test
    void barraInferiorMuestraSubtotalEnTiempoReal() {
        assertThat(pwaHtml)
                .as("Debe existir #lblSubtotalRonda en la barra inferior")
                .contains("id=\"lblSubtotalRonda\"");

        String cuerpoActualizarCarrito = extraerFuncion(pwaHtml, "actualizarCarritoUI");
        assertThat(cuerpoActualizarCarrito)
                .as("actualizarCarritoUI debe actualizar lblSubtotalRonda")
                .contains("lblSubtotalRonda");
    }

    @Test
    void modalCarritoSeparaBorradorYEnviadasYUsaToastNoBloqueante() {
        assertThat(pwaHtml)
                .as("Debe existir #detailsComandasEnviadas")
                .contains("id=\"detailsComandasEnviadas\"");

        assertThat(pwaHtml)
                .as("Debe existir #lblCountMarchas")
                .contains("id=\"lblCountMarchas\"");

        assertThat(pwaHtml)
                .as("Debe existir #pwaToast")
                .contains("id=\"pwaToast\"");

        assertThat(pwaHtml)
                .as("Debe existir función mostrarToastPwa(")
                .contains("mostrarToastPwa(");

        assertThat(pwaHtml)
                .as("No debe existir alert bloqueante al enviar comanda")
                .doesNotContain("alert('🚀 ¡Comanda #");
    }

    @Test
    void chipsYSalasHacenWrapSinClippingHorizontal() {
        for (String selector : new String[]{"header", ".section-title", ".salas-nav", ".cat-chips", ".frecuentes-wrap", ".cart-bar"}) {
            assertThat(pwaHtml)
                    .as(selector + " debe usar flex-wrap: wrap y evitar overflow-x: auto")
                    .containsPattern(Pattern.compile(Pattern.quote(selector) + "\\s*\\{[^}]*flex-wrap:\\s*wrap", Pattern.DOTALL))
                    .doesNotMatch(Pattern.compile(".*" + Pattern.quote(selector) + "\\s*\\{[^}]*overflow-x:\\s*auto.*", Pattern.DOTALL));
        }
        for (String chipSel : new String[]{".tab-btn", ".cat-chip", ".frecuente-pill", ".chip"}) {
            assertThat(pwaHtml)
                    .as(chipSel + " debe permitir ajuste dinámico con max-width: 100% y white-space: normal")
                    .containsPattern(Pattern.compile(Pattern.quote(chipSel) + "\\s*\\{[^}]*max-width:\\s*100%", Pattern.DOTALL))
                    .containsPattern(Pattern.compile(Pattern.quote(chipSel) + "\\s*\\{[^}]*white-space:\\s*normal", Pattern.DOTALL));
        }
    }

    @Test
    void variantesNoEnvenenanCacheYServiceWorkerUsaNetworkFirstY503() throws IOException {
        assertThat(pwaHtml)
                .as("Debe deduplicar peticiones de variantes en vuelo")
                .contains("variantesInFlight")
                .as("Debe rechazar respuestas offline { ok: false } antes de cachear")
                .contains("data.ok === false")
                .as("Debe no cachear listas vacías para reflejar altas hechas en escritorio")
                .contains("if (grupos.length > 0)")
                .as("Debe ofrecer botón Reintentar si falla la carga de variantes")
                .contains("reintentarVariantes(");

        String swJs;
        try (InputStream is = ControladorWebPwaHttp.class.getClassLoader().getResourceAsStream("web/service-worker.js")) {
            assertThat(is).isNotNull();
            swJs = new String(is.readAllBytes(), StandardCharsets.UTF_8);
        }
        assertThat(swJs)
                .as("Service worker debe incrementar caché para invalidar HTML viejo")
                .contains("comandera-v9-offline-cache")
                .as("Service worker debe devolver 503 (no 200) ante fallo de API offline")
                .contains("status: 503")
                .as("Service worker debe usar network-first para navegación HTML")
                .contains("e.request.mode === 'navigate'");
    }

    private static String extraerFuncion(String html, String nombreFuncion) {
        Matcher m = Pattern.compile("(async\\s+)?function\\s+" + Pattern.quote(nombreFuncion) + "\\s*\\([^)]*\\)\\s*\\{")
                .matcher(html);
        assertThat(m.find())
                .as("Debe existir la función " + nombreFuncion)
                .isTrue();
        int inicio = m.end() - 1;
        int nivel = 0;
        for (int i = inicio; i < html.length(); i++) {
            char c = html.charAt(i);
            if (c == '{') {
                nivel++;
            } else if (c == '}') {
                nivel--;
                if (nivel == 0) {
                    return html.substring(inicio, i + 1);
                }
            }
        }
        throw new IllegalStateException("No se pudo cerrar el bloque de la función " + nombreFuncion);
    }
}
