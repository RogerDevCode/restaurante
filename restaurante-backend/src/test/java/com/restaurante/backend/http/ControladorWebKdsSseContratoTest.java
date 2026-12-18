package com.restaurante.backend.http;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

class ControladorWebKdsSseContratoTest {

    private static String cocinaHtml;
    private static String pwaHtml;
    private static String gerenciaHtml;

    @BeforeAll
    static void cargarRecursosWeb() throws IOException {
        new ControladorWebPwaHttp();
        cocinaHtml = leerRecurso("web/cocina.html");
        pwaHtml = leerRecurso("web/pwa.html");
        gerenciaHtml = leerRecurso("web/gerencia.html");
    }

    private static String leerRecurso(String ruta) throws IOException {
        try (InputStream is = ControladorWebPwaHttp.class.getClassLoader().getResourceAsStream(ruta)) {
            assertThat(is).as("%s debe existir en el classpath", ruta).isNotNull();
            return new String(is.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void solicitarCredencialesKdsNoEstaDuplicadaEnCocinaHtml() {
        Matcher matcher = Pattern.compile(Pattern.quote("function solicitarCredencialesKds(")).matcher(cocinaHtml);
        int conteo = 0;
        while (matcher.find()) {
            conteo++;
        }
        assertThat(conteo)
                .as("function solicitarCredencialesKds( debe definirse exactamente 1 vez en web/cocina.html")
                .isEqualTo(1);
    }

    @Test
    void respaldoSseUsaReadyStateOpenEnTodasLasPwas() {
        String[][] archivos = {
                {"web/cocina.html", cocinaHtml},
                {"web/pwa.html", pwaHtml},
                {"web/gerencia.html", gerenciaHtml}
        };
        for (String[] par : archivos) {
            String nombre = par[0];
            String contenido = par[1];
            assertThat(contenido)
                    .as("%s no debe usar readyState !== 0 (CONNECTING) en el respaldo SSE", nombre)
                    .doesNotContain("readyState !== 0");
            assertThat(contenido)
                    .as("%s debe usar readyState !== 1 (OPEN) en el respaldo SSE", nombre)
                    .contains("readyState !== 1");
        }
    }

    @Test
    void kdsAplicaSemaforoPorTiempoYAltoContrasteEnVariantesYNotas() {
        assertThat(cocinaHtml)
                .as("web/cocina.html debe evaluar mins > 15 para semáforo de demora")
                .containsPattern(Pattern.compile("mins\\s*>\\s*15"));

        assertThat(cocinaHtml)
                .as("web/cocina.html debe evaluar mins >= 8 para semáforo de atención")
                .containsPattern(Pattern.compile("mins\\s*>=\\s*8"));

        assertThat(cocinaHtml)
                .as("web/cocina.html debe mostrar etiquetas de semáforo DEMORA, ATENCIÓN y EN TIEMPO")
                .contains("DEMORA")
                .contains("ATENCIÓN")
                .contains("EN TIEMPO");

        assertThat(cocinaHtml)
                .as("web/cocina.html debe definir regla CSS .item-variantes")
                .containsPattern(Pattern.compile("\\.item-variantes\\s*\\{", Pattern.DOTALL));

        assertThat(cocinaHtml)
                .as("web/cocina.html debe definir regla CSS .item-nota")
                .containsPattern(Pattern.compile("\\.item-nota\\s*\\{", Pattern.DOTALL));

        assertThat(cocinaHtml)
                .as(".item-variantes no debe tener estilo inline style=\"color:#38bdf8")
                .doesNotContain("style=\"color:#38bdf8");

        assertThat(cocinaHtml)
                .as(".item-nota no debe usar font-style: italic")
                .doesNotContainPattern(Pattern.compile("\\.item-nota\\s*\\{[^}]*font-style:\\s*italic", Pattern.DOTALL));

        assertThat(cocinaHtml)
                .as(".timer-badge debe usar font-variant-numeric: tabular-nums")
                .containsPattern(Pattern.compile("\\.timer-badge\\s*\\{[^}]*tabular-nums", Pattern.DOTALL));

        assertThat(cocinaHtml)
                .as("web/cocina.html debe conservar .kds-card y el título KDS COCINA")
                .contains(".kds-card")
                .contains("KDS COCINA");
    }
}
