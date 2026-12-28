package Vista;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.time.Duration;
import java.util.concurrent.Callable;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.JScrollBar;
import javax.swing.JScrollPane;
import javax.swing.WindowConstants;
import javax.swing.plaf.basic.BasicScrollBarUI;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ScrollDestacadoUiTest extends UiTestBase {

    @Test
    void instalarConNulosEsNoOpSeguro() throws Exception {
        enEdt(() -> {
            ScrollDestacado.instalar(null);
            assertThat(ScrollDestacado.estado(null)).isEqualTo(ScrollDestacado.Estado.NEUTRO);
            assertThat(ScrollDestacado.hayDesbordeVertical(null)).isFalse();
            assertThat(ScrollDestacado.colorThumbActual(null)).isEqualTo(ScrollDestacado.COLOR_NEUTRO);
            assertThat(ScrollDestacado.vecesPulsado(null)).isZero();
            assertThat(ScrollDestacado.pulsoActivo(null)).isFalse();
        });
    }

    @Test
    void sinDesbordeQuedaNeutro() throws Exception {
        JScrollPane scroll = crearScrollCon(200, 100, 40);
        mostrar(scroll, 200, 100);
        esperarExtentListo(scroll);
        enEdt(() -> ScrollDestacado.instalar(scroll));
        enEdt(() -> { });
        assertThat(enEdt(() -> ScrollDestacado.hayDesbordeVertical(scroll))).isFalse();
        assertThat(enEdt(() -> ScrollDestacado.estado(scroll)))
                .isEqualTo(ScrollDestacado.Estado.NEUTRO);
        assertThat(enEdt(() -> ScrollDestacado.colorThumbActual(scroll)))
                .isEqualTo(ScrollDestacado.COLOR_NEUTRO);
        assertThat(enEdt(() -> scroll.getVerticalScrollBar().isVisible())).isFalse();
    }

    @Test
    void conDesbordeHacePulsoYQuedaDestacado() throws Exception {
        JScrollPane scroll = crearScrollCon(200, 100, 600);
        mostrar(scroll, 200, 100);
        instalarConDesborde(scroll, ScrollDestacado.COOLDOWN_POR_DEFECTO_MS);
        esperarCondicionOfallar(() -> seguro(() -> ScrollDestacado.estado(scroll)
                        == ScrollDestacado.Estado.PULSANDO),
                Duration.ofSeconds(1), "estado PULSANDO");
        esperarCondicionOfallar(() -> seguro(() -> ScrollDestacado.estado(scroll)
                        == ScrollDestacado.Estado.DESTACADO),
                Duration.ofSeconds(2), "estado DESTACADO");
        assertThat(enEdt(() -> ScrollDestacado.colorThumbActual(scroll)))
                .isEqualTo(ScrollDestacado.COLOR_ATENCION);
        assertThat(enEdt(() -> ScrollDestacado.vecesPulsado(scroll))).isEqualTo(1);
        assertThat(enEdt(() -> ScrollDestacado.pulsoActivo(scroll))).isFalse();
    }

    @Test
    void revalidarSinPerderDesbordeNoReiniciaPulso() throws Exception {
        JScrollPane scroll = crearScrollCon(200, 100, 600);
        mostrar(scroll, 200, 100);
        instalarConDesborde(scroll, ScrollDestacado.COOLDOWN_POR_DEFECTO_MS);
        esperarEstado(scroll, ScrollDestacado.Estado.DESTACADO, Duration.ofSeconds(2));
        enEdt(() -> {
            for (int i = 0; i < 5; i++) {
                scroll.revalidate();
                scroll.doLayout();
            }
        });
        enEdt(() -> { });
        assertThat(enEdt(() -> ScrollDestacado.vecesPulsado(scroll))).isEqualTo(1);
        assertThat(enEdt(() -> ScrollDestacado.estado(scroll)))
                .isEqualTo(ScrollDestacado.Estado.DESTACADO);
    }

    @Test
    void vuelveANeutroYRepulsaTrasCooldown() throws Exception {
        JScrollPane scroll = crearScrollCon(200, 100, 600);
        mostrar(scroll, 200, 100);
        instalarConDesborde(scroll, 0L);
        esperarEstado(scroll, ScrollDestacado.Estado.DESTACADO, Duration.ofSeconds(2));
        JPanel contenido = enEdt(() -> (JPanel) scroll.getViewport().getView());

        enEdt(() -> {
            contenido.setPreferredSize(new Dimension(180, 40));
            scroll.revalidate();
            scroll.doLayout();
        });
        esperarEstado(scroll, ScrollDestacado.Estado.NEUTRO, Duration.ofSeconds(2));

        enEdt(() -> {
            contenido.setPreferredSize(new Dimension(180, 600));
            scroll.revalidate();
            scroll.doLayout();
        });
        esperarEstado(scroll, ScrollDestacado.Estado.DESTACADO, Duration.ofSeconds(2));
        assertThat(enEdt(() -> ScrollDestacado.vecesPulsado(scroll))).isEqualTo(2);
    }

    @Test
    void oscilacionDentroDeCooldownNoReiniciaPulso() throws Exception {
        JScrollPane scroll = crearScrollCon(200, 100, 600);
        mostrar(scroll, 200, 100);
        instalarConDesborde(scroll, 60_000L);
        esperarEstado(scroll, ScrollDestacado.Estado.DESTACADO, Duration.ofSeconds(2));
        JPanel contenido = enEdt(() -> (JPanel) scroll.getViewport().getView());

        enEdt(() -> {
            contenido.setPreferredSize(new Dimension(180, 40));
            scroll.revalidate();
            scroll.doLayout();
        });
        esperarEstado(scroll, ScrollDestacado.Estado.NEUTRO, Duration.ofSeconds(2));

        enEdt(() -> {
            contenido.setPreferredSize(new Dimension(180, 600));
            scroll.revalidate();
            scroll.doLayout();
        });
        esperarEstado(scroll, ScrollDestacado.Estado.DESTACADO, Duration.ofSeconds(2));
        assertThat(enEdt(() -> ScrollDestacado.vecesPulsado(scroll))).isEqualTo(1);
    }

    @Test
    void ocultaNoPulsaYAlMostrarseConDesbordePulsa() throws Exception {
        JScrollPane scroll = crearScrollCon(200, 100, 600);
        JFrame frame = enEdt(() -> {
            JFrame f = new JFrame();
            f.setUndecorated(true);
            f.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
            JPanel raiz = new JPanel(new BorderLayout());
            raiz.add(scroll, BorderLayout.CENTER);
            f.setContentPane(raiz);
            f.setBounds(0, 0, 200, 100);
            registrar(f);
            return f;
        });
        enEdt(() -> ScrollDestacado.instalar(scroll));
        enEdt(() -> scroll.doLayout());
        enEdt(() -> { });
        assertThat(enEdt(() -> ScrollDestacado.estado(scroll)))
                .isEqualTo(ScrollDestacado.Estado.NEUTRO);
        assertThat(enEdt(() -> ScrollDestacado.vecesPulsado(scroll))).isZero();

        enEdt(() -> frame.setVisible(true));
        esperarCondicionOfallar(() -> seguro(() -> ScrollDestacado.hayDesbordeVertical(scroll)),
                Duration.ofSeconds(3), "desborde al mostrarse");
        esperarEstado(scroll, ScrollDestacado.Estado.DESTACADO, Duration.ofSeconds(2));
        assertThat(enEdt(() -> ScrollDestacado.vecesPulsado(scroll))).isEqualTo(1);

        enEdt(() -> frame.setVisible(false));
        esperarCondicionOfallar(() -> seguro(() -> ScrollDestacado.estado(scroll)
                        == ScrollDestacado.Estado.NEUTRO && !ScrollDestacado.pulsoActivo(scroll)),
                Duration.ofSeconds(2), "neutro y sin pulso al ocultar");
    }

    @Test
    void instalarDosVecesEsIdempotente() throws Exception {
        JScrollPane scroll = crearScrollCon(200, 100, 600);
        mostrar(scroll, 200, 100);
        instalarConDesborde(scroll, ScrollDestacado.COOLDOWN_POR_DEFECTO_MS);
        ScrollDestacado.ScrollBarDestacadoUI ui =
                enEdt(() -> (ScrollDestacado.ScrollBarDestacadoUI) scroll.getVerticalScrollBar().getUI());
        enEdt(() -> ScrollDestacado.instalar(scroll));
        assertThat(enEdt(() -> scroll.getVerticalScrollBar().getUI())).isSameAs(ui);
        esperarEstado(scroll, ScrollDestacado.Estado.DESTACADO, Duration.ofSeconds(2));
        assertThat(enEdt(() -> ScrollDestacado.vecesPulsado(scroll))).isEqualTo(1);
    }

    @Test
    void conservaAnchoPrevioDeBarra() throws Exception {
        JScrollPane scroll = crearScrollCon(200, 100, 600);
        int anchoPrevio = enEdt(() -> scroll.getVerticalScrollBar().getPreferredSize().width);
        enEdt(() -> ScrollDestacado.instalar(scroll));
        ScrollDestacado.ScrollBarDestacadoUI ui =
                enEdt(() -> (ScrollDestacado.ScrollBarDestacadoUI) scroll.getVerticalScrollBar().getUI());
        int esperado = anchoPrevio > 0 ? anchoPrevio : 12;
        assertThat(enEdt(ui::anchoBarra)).isEqualTo(esperado);
        assertThat(enEdt(() -> scroll.getVerticalScrollBar().getPreferredSize().width))
                .isEqualTo(esperado);
        enEdt(() -> {
            JButton inc = ui.botonIncremento();
            JButton dec = ui.botonDecremento();
            for (JButton b : new JButton[]{inc, dec}) {
                assertThat(b).isNotNull();
                assertThat(b.getPreferredSize()).isEqualTo(new Dimension(0, 0));
                assertThat(b.getMinimumSize()).isEqualTo(new Dimension(0, 0));
                assertThat(b.getMaximumSize()).isEqualTo(new Dimension(0, 0));
                assertThat(b.getText()).isNullOrEmpty();
                assertThat(b.getBorder()).isNull();
            }
        });
    }

    @Test
    void pintaTrackYThumbEnAmbosEstados() throws Exception {
        JScrollPane scroll = crearScrollCon(200, 100, 600);
        mostrar(scroll, 200, 100);
        instalarConDesborde(scroll, ScrollDestacado.COOLDOWN_POR_DEFECTO_MS);
        esperarEstado(scroll, ScrollDestacado.Estado.DESTACADO, Duration.ofSeconds(2));

        Color[][] pixelesDestacado = enEdt(() -> pintarThumbYTrack(scroll));
        assertThat(pixelesDestacado[0][0]).isEqualTo(ScrollDestacado.COLOR_ATENCION);
        assertThat(pixelesDestacado[1][0]).isNotEqualTo(pixelesDestacado[0][0]);

        JPanel contenido = enEdt(() -> (JPanel) scroll.getViewport().getView());
        enEdt(() -> {
            contenido.setPreferredSize(new Dimension(180, 40));
            scroll.revalidate();
            scroll.doLayout();
        });
        esperarEstado(scroll, ScrollDestacado.Estado.NEUTRO, Duration.ofSeconds(2));
        Color[][] pixelesNeutro = enEdt(() -> pintarThumbYTrack(scroll));
        assertThat(pixelesNeutro[0][0]).isEqualTo(ScrollDestacado.COLOR_NEUTRO);
        assertThat(pixelesNeutro[1][0]).isNotEqualTo(pixelesNeutro[0][0]);
    }

    @Test
    void desinstalarUIYDisposeDetienenTimerYListeners() throws Exception {
        JScrollPane scroll = crearScrollCon(200, 100, 600);
        mostrar(scroll, 200, 100);
        instalarConDesborde(scroll, ScrollDestacado.COOLDOWN_POR_DEFECTO_MS);
        esperarCondicionOfallar(() -> seguro(() -> ScrollDestacado.estado(scroll)
                        == ScrollDestacado.Estado.PULSANDO),
                Duration.ofSeconds(1), "pulso iniciado");
        ScrollDestacado.ScrollBarDestacadoUI ui =
                enEdt(() -> (ScrollDestacado.ScrollBarDestacadoUI) scroll.getVerticalScrollBar().getUI());
        int pulsosAntes = enEdt(() -> ScrollDestacado.vecesPulsado(scroll));
        enEdt(() -> scroll.getVerticalScrollBar().setUI(new BasicScrollBarUI()));
        assertThat(enEdt(ui::pulsoActivo)).isFalse();
        assertThat(enEdt(() -> ScrollDestacado.estado(scroll)))
                .isEqualTo(ScrollDestacado.Estado.NEUTRO);
        enEdt(() -> {
            scroll.revalidate();
            scroll.doLayout();
        });
        assertThat(enEdt(ui::vecesPulsado)).isEqualTo(pulsosAntes);

        JScrollPane scroll2 = crearScrollCon(200, 100, 600);
        JFrame frame = mostrar(scroll2, 200, 100);
        instalarConDesborde(scroll2, ScrollDestacado.COOLDOWN_POR_DEFECTO_MS);
        esperarCondicionOfallar(() -> seguro(() -> ScrollDestacado.estado(scroll2)
                        == ScrollDestacado.Estado.PULSANDO),
                Duration.ofSeconds(1), "pulso iniciado antes de dispose");
        ScrollDestacado.ScrollBarDestacadoUI ui2 =
                enEdt(() -> (ScrollDestacado.ScrollBarDestacadoUI) scroll2.getVerticalScrollBar().getUI());
        enEdt(frame::dispose);
        esperarCondicionOfallar(() -> seguro(() -> !ui2.pulsoActivo()),
                Duration.ofSeconds(2), "timer detenido tras dispose");
    }

    @Test
    void crearScrollVerticalLimpioInstalaDestacadoCondicional() throws Exception {
        JScrollPane alto = enEdt(() -> {
            JPanel contenido = new JPanel();
            contenido.setPreferredSize(new Dimension(300, 700));
            return Sistema.crearScrollVerticalLimpio(contenido, 320, 120);
        });
        mostrar(alto, 340, 160);
        esperarConditionDesborde(alto);
        esperarEstado(alto, ScrollDestacado.Estado.DESTACADO, Duration.ofSeconds(2));

        JScrollPane corto = enEdt(() -> {
            JPanel contenido = new JPanel();
            contenido.setPreferredSize(new Dimension(300, 40));
            return Sistema.crearScrollVerticalLimpio(contenido, 320, 120);
        });
        mostrar(corto, 340, 160);
        esperarExtentListo(corto);
        enEdt(() -> { });
        assertThat(enEdt(() -> ScrollDestacado.hayDesbordeVertical(corto))).isFalse();
        assertThat(enEdt(() -> ScrollDestacado.estado(corto)))
                .isEqualTo(ScrollDestacado.Estado.NEUTRO);
    }

    @Test
    void crearScrollVerticalAnchoViewportInstalaDestacadoCondicional() throws Exception {
        JScrollPane alto = enEdt(() -> {
            JPanel contenido = new JPanel();
            contenido.setPreferredSize(new Dimension(300, 700));
            return Sistema.crearScrollVerticalAnchoViewport(contenido);
        });
        mostrar(alto, 340, 160);
        esperarConditionDesborde(alto);
        esperarEstado(alto, ScrollDestacado.Estado.DESTACADO, Duration.ofSeconds(2));

        JScrollPane corto = enEdt(() -> {
            JPanel contenido = new JPanel();
            contenido.setPreferredSize(new Dimension(300, 40));
            return Sistema.crearScrollVerticalAnchoViewport(contenido);
        });
        mostrar(corto, 340, 160);
        esperarExtentListo(corto);
        enEdt(() -> { });
        assertThat(enEdt(() -> ScrollDestacado.hayDesbordeVertical(corto))).isFalse();
        assertThat(enEdt(() -> ScrollDestacado.estado(corto)))
                .isEqualTo(ScrollDestacado.Estado.NEUTRO);
    }

    // ---------- helpers ----------

    private JScrollPane crearScrollCon(int anchoVp, int altoVp, int altoContenido) throws Exception {
        return enEdt(() -> {
            JPanel contenido = new JPanel();
            contenido.setPreferredSize(new Dimension(180, altoContenido));
            JScrollPane sp = new JScrollPane(contenido,
                    JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
                    JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
            sp.setPreferredSize(new Dimension(anchoVp, altoVp));
            return sp;
        });
    }

    private JFrame mostrar(JScrollPane scroll, int ancho, int alto) throws Exception {
        return enEdt(() -> {
            JFrame f = new JFrame();
            f.setUndecorated(true);
            f.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
            JPanel raiz = new JPanel(new BorderLayout());
            raiz.add(scroll, BorderLayout.CENTER);
            f.setContentPane(raiz);
            f.setBounds(0, 0, ancho, alto);
            registrar(f);
            f.setVisible(true);
            return f;
        });
    }

    private void esperarExtentListo(JScrollPane scroll) throws Exception {
        esperarCondicionOfallar(() -> seguro(() ->
                        scroll.getViewport().getExtentSize().height > 0),
                Duration.ofSeconds(3), "viewport con extent");
    }

    private void instalarConDesborde(JScrollPane scroll, long cooldownMs) throws Exception {
        esperarConditionDesborde(scroll);
        enEdt(() -> ScrollDestacado.instalar(scroll, cooldownMs));
    }

    private void esperarConditionDesborde(JScrollPane scroll) throws Exception {
        esperarCondicionOfallar(() -> seguro(() ->
                        scroll.getViewport().getExtentSize().height > 0
                                && ScrollDestacado.hayDesbordeVertical(scroll)),
                Duration.ofSeconds(3), "viewport con desborde");
    }

    private void esperarEstado(JScrollPane scroll, ScrollDestacado.Estado esperado, Duration timeout)
            throws Exception {
        esperarCondicionOfallar(() -> seguro(() -> ScrollDestacado.estado(scroll) == esperado),
                timeout, "estado " + esperado);
    }

    private Color[][] pintarThumbYTrack(JScrollPane scroll) {
        JScrollBar barra = scroll.getVerticalScrollBar();
        ScrollDestacado.ScrollBarDestacadoUI ui =
                (ScrollDestacado.ScrollBarDestacadoUI) barra.getUI();
        barra.setValues(0, 30, 0, 100);
        barra.setSize(ui.anchoBarra(), 200);
        barra.doLayout();
        BufferedImage img = new BufferedImage(barra.getWidth(), barra.getHeight(),
                BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        try {
            g.setClip(0, 0, img.getWidth(), img.getHeight());
            ui.paint(g, barra);
        } finally {
            g.dispose();
        }
        Rectangle r = ui.thumbBoundsParaPruebas();
        assertThat(r).isNotNull();
        assertThat(r.isEmpty()).isFalse();
        Color thumb = new Color(img.getRGB(r.x + r.width / 2, r.y + r.height / 2), true);
        Color track = new Color(img.getRGB(barra.getWidth() / 2, barra.getHeight() - 2), true);
        return new Color[][]{{thumb}, {track}};
    }

    private boolean seguro(Callable<Boolean> tarea) {
        try {
            return Boolean.TRUE.equals(enEdt(tarea));
        } catch (Exception ex) {
            return false;
        }
    }
}
