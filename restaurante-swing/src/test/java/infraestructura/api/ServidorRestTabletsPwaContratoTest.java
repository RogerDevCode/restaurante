package infraestructura.api;

import org.junit.jupiter.api.Test;

import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Contrato dinámico anti-clipping y resiliencia offline/variantes para la PWA
 * embebida del servidor monolítico ({@link ServidorRestTablets}).
 */
class ServidorRestTabletsPwaContratoTest {

    private final String pwaHtml = ServidorRestTablets.generarPwaHtml();
    private final String swJs = ServidorRestTablets.generarServiceWorkerJs();

    @Test
    void contenedoresHorizontalesHacenWrapDinamicoSinClipping() {
        for (String selector : new String[]{"header", ".section-title", ".salas-nav", ".cat-chips", ".frecuentes-wrap", ".cart-bar"}) {
            assertThat(pwaHtml)
                    .as(selector + " debe usar flex-wrap: wrap y nunca overflow-x: auto")
                    .containsPattern(Pattern.compile(Pattern.quote(selector) + "\\s*\\{[^}]*flex-wrap:\\s*wrap", Pattern.DOTALL))
                    .doesNotMatch(Pattern.compile(".*" + Pattern.quote(selector) + "\\s*\\{[^}]*overflow-x:\\s*auto.*", Pattern.DOTALL));
        }
        for (String chipSel : new String[]{".tab-btn", ".cat-chip", ".frecuente-pill", ".chip"}) {
            assertThat(pwaHtml)
                    .as(chipSel + " debe permitir ajuste multilínea y acotar max-width: 100%")
                    .containsPattern(Pattern.compile(Pattern.quote(chipSel) + "\\s*\\{[^}]*max-width:\\s*100%", Pattern.DOTALL))
                    .containsPattern(Pattern.compile(Pattern.quote(chipSel) + "\\s*\\{[^}]*white-space:\\s*normal", Pattern.DOTALL));
        }
    }

    @Test
    void pwaYKdsMonoliticosPermitenZoomYOfrecenControlLetraGrande() {
        for (String html : new String[]{pwaHtml, ServidorRestTablets.generarCocinaKdsHtml()}) {
            assertThat(html)
                    .as("viewport no debe bloquear zoom en el monolito")
                    .contains("width=device-width, initial-scale=1.0")
                    .doesNotContain("user-scalable=no")
                    .doesNotContain("maximum-scale=1.0")
                    .as("debe ofrecer control A−/A+ persistente en el monolito")
                    .contains("id=\"btnEscalaTextoMenos\"")
                    .contains("id=\"btnEscalaTextoMas\"")
                    .contains("id=\"lblEscalaTexto\"")
                    .contains("--escala-texto")
                    .contains("restaurante_escala_texto")
                    .contains("function cambiarEscalaTexto")
                    .contains("function inicializarEscalaTexto");
        }
    }

    @Test
    void frecuentesSeActualizanYRespetanLaCategoriaActiva() {
        assertThat(pwaHtml)
                .as("cambiar categoría debe volver a renderizar la fila de frecuentes")
                .containsPattern(Pattern.compile(
                        "function seleccionarCategoria\\(c\\)\\s*\\{[^}]*renderPlatosFrecuentes\\(\\)", Pattern.DOTALL));
        assertThat(pwaHtml)
                .as("las frecuencias y el fallback deben tomar platos de la categoría actual")
                .containsPattern(Pattern.compile("const base = state\\.categoriaActual === 'TODOS'\\s*\\?\\s*state\\.platos\\s*:\\s*state\\.platos\\.filter\\(p => p\\.categoria === state\\.categoriaActual\\);"))
                .containsPattern(Pattern.compile("const lista = conPeso\\.length > 0 \\? conPeso\\s*: \\(state\\.categoriaActual === 'TODOS' && base\\.length > 8 \\? base\\.slice\\(0, 6\\) : \\[\\]\\);"));
    }

    @Test
    void variantesNoEnvenenanCacheYServiceWorkerUsaV10NetworkFirstY503() {
        assertThat(pwaHtml)
                .contains("variantesInFlight")
                .contains("data.ok === false")
                .contains("if (grupos.length > 0)")
                .contains("reintentarVariantes(")
                .contains("construirChipsVariantes(it, itemEl, true)")
                .contains("duplicarLinea(")
                .contains("data-linea-id=");

        int idxYaEstaba = pwaHtml.indexOf("const yaEstaba = variantChip.classList.contains('active');");
        int idxRemoveActive = pwaHtml.indexOf("chipsGrupo.forEach(c => c.classList.remove('active'));");
        assertThat(idxYaEstaba).isGreaterThan(0);
        assertThat(idxRemoveActive).isGreaterThan(idxYaEstaba);

        assertThat(swJs)
                .contains("comandera-v10-offline-cache")
                .contains("status: 503")
                .contains("e.request.mode === 'navigate'");
    }
}
