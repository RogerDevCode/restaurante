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
    void cocinaYGerenciaHacenWrapSinClippingHorizontal() throws IOException {
        String cocinaHtml = cargarRecurso("web/cocina.html");
        String gerenciaHtml = cargarRecurso("web/gerencia.html");

        for (String selector : new String[]{".topbar", ".tabs-nav", ".actions-nav", ".card-header"}) {
            assertThat(cocinaHtml)
                    .as("cocina " + selector + " debe usar flex-wrap: wrap (topbar desbordaba a 320px)")
                    .containsPattern(Pattern.compile(Pattern.quote(selector) + "\\s*\\{[^}]*flex-wrap:\\s*wrap", Pattern.DOTALL));
        }
        for (String chipSel : new String[]{".tab-btn", ".btn-tool"}) {
            assertThat(cocinaHtml)
                    .as("cocina " + chipSel + " debe permitir ajuste con max-width: 100% y white-space: normal")
                    .containsPattern(Pattern.compile(Pattern.quote(chipSel) + "\\s*\\{[^}]*max-width:\\s*100%", Pattern.DOTALL))
                    .containsPattern(Pattern.compile(Pattern.quote(chipSel) + "\\s*\\{[^}]*white-space:\\s*normal", Pattern.DOTALL));
        }
        assertThat(cocinaHtml)
                .as("cocina .item-nota debe envolver palabras largas sin recortar")
                .containsPattern(Pattern.compile("\\.item-nota\\s*\\{[^}]*overflow-wrap:\\s*anywhere", Pattern.DOTALL))
                .as("cocina .kds-grid no debe fijar columnas de 280px en pantallas menores")
                .containsPattern(Pattern.compile("\\.kds-grid\\s*\\{[^}]*minmax\\(min\\(280px,\\s*100%\\),\\s*1fr\\)", Pattern.DOTALL));

        for (String selector : new String[]{".header", ".section-header", ".row-item"}) {
            assertThat(gerenciaHtml)
                    .as("gerencia " + selector + " debe usar flex-wrap: wrap")
                    .containsPattern(Pattern.compile(Pattern.quote(selector) + "\\s*\\{[^}]*flex-wrap:\\s*wrap", Pattern.DOTALL));
        }
        assertThat(gerenciaHtml)
                .as("gerencia .fila-informe debe usar columnas minmax(0, 1fr) (sin minimo intrinseco)")
                .containsPattern(Pattern.compile("\\.fila-informe\\s*\\{[^}]*repeat\\(2,\\s*minmax\\(0,\\s*1fr\\)\\)", Pattern.DOTALL))
                .as("gerencia .grid-kpis no debe fijar columnas de 150px en pantallas menores")
                .containsPattern(Pattern.compile("\\.grid-kpis\\s*\\{[^}]*minmax\\(min\\(150px,\\s*100%\\),\\s*1fr\\)", Pattern.DOTALL));

        assertThat(pwaHtml)
                .as("comandera .plato-nombre debe envolver palabras largas sin recortar")
                .containsPattern(Pattern.compile("\\.plato-nombre\\s*\\{[^}]*overflow-wrap:\\s*anywhere", Pattern.DOTALL));
    }

    @Test
    void pwaYkdsPermitenZoomYOfrecenControlLetraGrande() throws IOException {
        String cocinaHtml = cargarRecurso("web/cocina.html");
        for (String html : new String[]{pwaHtml, cocinaHtml}) {
            assertThat(html)
                    .as("viewport no debe bloquear zoom")
                    .contains("width=device-width, initial-scale=1.0")
                    .doesNotContain("user-scalable=no")
                    .doesNotContain("maximum-scale=1.0")
                    .as("debe ofrecer control A−/A+ persistente")
                    .contains("id=\"btnEscalaTextoMenos\"")
                    .contains("id=\"btnEscalaTextoMas\"")
                    .contains("id=\"lblEscalaTexto\"")
                    .contains("--escala-texto")
                    .contains("restaurante_escala_texto")
                    .contains("function cambiarEscalaTexto")
                    .contains("function inicializarEscalaTexto");
        }
    }

    private static String cargarRecurso(String recurso) throws IOException {
        try (InputStream is = ControladorWebPwaHttp.class.getClassLoader().getResourceAsStream(recurso)) {
            assertThat(is).as(recurso + " debe existir en el classpath").isNotNull();
            return new String(is.readAllBytes(), StandardCharsets.UTF_8);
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
                .contains("reintentarVariantes(")
                .as("Debe forzar refresco de variantes al renderizar el modal de ronda")
                .contains("construirChipsVariantes(it, itemEl, true)");

        int idxYaEstaba = pwaHtml.indexOf("const yaEstaba = variantChip.classList.contains('active');");
        int idxRemoveActive = pwaHtml.indexOf("chipsGrupo.forEach(c => c.classList.remove('active'));");
        assertThat(idxYaEstaba).isGreaterThan(0);
        assertThat(idxRemoveActive).isGreaterThan(idxYaEstaba);

        String swJs;
        try (InputStream is = ControladorWebPwaHttp.class.getClassLoader().getResourceAsStream("web/service-worker.js")) {
            assertThat(is).isNotNull();
            swJs = new String(is.readAllBytes(), StandardCharsets.UTF_8);
        }
        assertThat(swJs)
                .as("Service worker debe incrementar caché para invalidar HTML viejo")
                .contains("comandera-v10-offline-cache")
                .as("Service worker debe devolver 503 (no 200) ante fallo de API offline")
                .contains("status: 503")
                .as("Service worker debe usar network-first para navegación HTML")
                .contains("e.request.mode === 'navigate'");
    }

    @Test
    void pwaCocinaYGerenciaArrancanEn150YExponenControlEscala() throws IOException {
        String cocinaHtml = cargarRecurso("web/cocina.html");
        String gerenciaHtml = cargarRecurso("web/gerencia.html");
        for (String html : new String[]{pwaHtml, cocinaHtml, gerenciaHtml}) {
            assertThat(html)
                    .contains("id=\"btnEscalaTextoMenos\"")
                    .contains("id=\"btnEscalaTextoMas\"")
                    .contains("id=\"lblEscalaTexto\"")
                    .contains(">150%<")
                    .contains("localStorage.getItem(ESCALA_TEXTO_KEY) || '1.5'")
                    .contains("function cambiarEscalaTexto")
                    .contains("function inicializarEscalaTexto");
        }
    }

    @Test
    void pwaReflejaMesasUnidasAnexasPorLimpiarConEscapeHtmlYCsp() {
        assertThat(pwaHtml)
                .as("Debe existir estilo CSS para mesa unida y mesa por limpiar")
                .contains(".mesa-card.unida")
                .contains(".mesa-card.limpiar")
                .as("Debe interpretar campos de mesas unidas, anexas y por limpiar del MesaDto")
                .contains("idPedidoUnidaA")
                .contains("mesasAnexas")
                .contains("porLimpiar")
                .as("Debe invocar /marcar-lista para mesas por limpiar")
                .contains("/marcar-lista")
                .as("Debe escapar texto dinámico en tarjetas y modales con escHtml")
                .contains("escHtml(mesNombre)")
                .contains("escHtml(s.nombre)");

        io.javalin.Javalin app = io.javalin.Javalin.create(cfg -> {
            new ControladorWebPwaHttp().registrar(cfg.routes);
        });
        io.javalin.testtools.JavalinTest.test(app, (server, client) -> {
            var res = client.get("/");
            assertThat(res.code()).isEqualTo(200);
            assertThat(res.headers().get("Content-Security-Policy"))
                    .isNotNull()
                    .anyMatch(v -> v.contains("default-src 'self'"));
        });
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
