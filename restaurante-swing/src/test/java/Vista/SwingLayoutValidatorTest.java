package Vista;

import java.awt.Dimension;
import java.util.List;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tests del SwingLayoutValidator adaptado (propuesta de mision llevada al
 * proyecto): solape entre hermanos, clipping por FontMetrics, fuera-de-padre
 * (incluido el hijo inalcanzable dentro de scroll), exclusiones por diseno
 * (OverlayLayout/JLayeredPane/JViewport), exigencia de EDT, filtro a medida
 * e integracion sobre la pantalla real del video (Atencion Directa Split).
 */
class SwingLayoutValidatorTest extends UiTestBase {

    private static final SwingLayoutValidator.IssueType OVERLAP = SwingLayoutValidator.IssueType.OVERLAP;
    private static final SwingLayoutValidator.IssueType CLIPPING = SwingLayoutValidator.IssueType.CLIPPING_PREFERRED_SIZE;
    private static final SwingLayoutValidator.IssueType OUT = SwingLayoutValidator.IssueType.OUT_OF_PARENT_BOUNDS;

    @Test
    void detectaSolapeEntreHermanos() throws Exception {
        JPanel raiz = montar(240, 140);
        JLabel etiqueta = new JLabel("Estado");
        etiqueta.setBounds(20, 20, 100, 20);
        JButton boton = new JButton("Acción");
        boton.setBounds(20, 25, 100, 10);
        enEdt(() -> {
            raiz.add(etiqueta);
            raiz.add(boton);
        });

        var issues = enEdt(() -> SwingLayoutValidator.defaultValidator().validate(raiz));
        assertThat(issues).anyMatch(i -> i.type() == OVERLAP);
    }

    @Test
    void excluyeOverlayLayoutPorDiseno() throws Exception {
        JPanel raiz = montar(240, 140);
        JPanel overlay = new JPanel();
        overlay.setLayout(new javax.swing.OverlayLayout(overlay));
        JButton a = new JButton("A");
        a.setPreferredSize(new Dimension(100, 30));
        JButton b = new JButton("B");
        b.setPreferredSize(new Dimension(100, 30));
        overlay.setBounds(10, 10, 180, 80);
        enEdt(() -> {
            overlay.add(a);
            overlay.add(b);
            raiz.add(overlay);
        });

        var issues = enEdt(() -> SwingLayoutValidator.defaultValidator().validate(raiz));
        assertThat(issues).noneMatch(i -> i.type() == OVERLAP);
    }

    @Test
    void detectaClippingHorizontalYVerticalEnControlesDeTexto() throws Exception {
        JPanel raiz = montar(240, 160);
        JLabel largo = new JLabel("Este texto es demasiado largo para el ancho disponible");
        largo.setBounds(10, 10, 70, 22);
        JLabel html = new JLabel("<html>Primera línea<br>Segunda línea<br>Tercera línea</html>");
        html.setBounds(10, 50, 150, 18);
        enEdt(() -> {
            raiz.add(largo);
            raiz.add(html);
        });

        var issues = enEdt(() -> SwingLayoutValidator.defaultValidator().validate(raiz));
        assertThat(issues).anyMatch(i -> i.type() == CLIPPING && i.componentId().contains("JLabel"));
        assertThat(issues).filteredOn(i -> i.type() == CLIPPING).hasSizeGreaterThanOrEqualTo(2);
    }

    @Test
    void detectaFueraDePadreInclusoDentroDeScrollPane() throws Exception {
        JPanel raiz = montar(240, 140);
        JPanel contenido = new JPanel(null);
        contenido.setPreferredSize(new Dimension(100, 80));
        JLabel fuera = new JLabel("Fuera");
        fuera.setBounds(120, 10, 60, 20);
        contenido.add(fuera);
        JScrollPane scroll = new JScrollPane(contenido);
        scroll.setBounds(10, 10, 190, 100);
        enEdt(() -> raiz.add(scroll));

        var issues = enEdt(() -> SwingLayoutValidator.defaultValidator().validate(raiz));
        assertThat(issues).anyMatch(i -> i.type() == OUT);
        // La vista del JViewport es mas grande que el viewport por diseno: sin falso positivo.
        assertThat(issues).noneMatch(i -> i.type() == OUT && i.parentId().contains("JViewport"));
    }

    @Test
    void exigeEdt() {
        assertThatThrownBy(() -> SwingLayoutValidator.defaultValidator().validate(new JPanel()))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void filtroPersonalizadoVaciaElResultadoYReglaCustomSeEjecuta() throws Exception {
        JPanel raiz = montar(240, 140);
        JButton boton = new JButton("Acción");
        boton.setBounds(20, 20, 100, 30);
        enEdt(() -> raiz.add(boton));

        SwingLayoutValidator sinReglas = new SwingLayoutValidator(List.of(), c -> false);
        assertThat(enEdt(() -> sinReglas.validate(raiz))).isEmpty();

        SwingLayoutValidator.LayoutRule custom = (contenedor, hijos) -> hijos.stream()
                .filter(c -> c instanceof JButton)
                .map(c -> new SwingLayoutValidator.LayoutIssue(OVERLAP,
                        SwingLayoutValidator.describe(c), SwingLayoutValidator.describe(contenedor),
                        c.getBounds(), "custom"))
                .toList();
        SwingLayoutValidator conCustom = new SwingLayoutValidator(List.of(custom), c -> false);
        assertThat(enEdt(() -> conCustom.validate(raiz)))
                .anyMatch(i -> i.details().equals("custom"));
    }

    @Test
    void pantallaSplitRealSinIssuesEnDosTamanos() throws Exception {
        Sistema sistema = SistemaUiFixture.crearSistema(this);
        PanelAtencionMesasSplit split = enEdt(sistema::getPanelSplitScreen);
        JTabbedPane tabs = enEdt(sistema::getJTabbedPane1);
        for (int[] tam : new int[][]{{1366, 768}, {1024, 640}}) {
            enEdt(() -> {
                sistema.setBounds(0, 0, tam[0], tam[1]);
                sistema.setVisible(true);
                tabs.setSelectedIndex(tabs.indexOfTab("Atención Directa (Split)"));
                sistema.revalidate();
            });
            Thread.sleep(200);
            var issues = enEdt(() -> SwingLayoutValidator.defaultValidator().validate(split));
            assertThat(issues).as("Split @%dx%d", tam[0], tam[1]).isEmpty();
        }
    }

    private JPanel montar(int ancho, int alto) throws Exception {
        return enEdt(() -> {
            JPanel panel = new JPanel(null);
            panel.setPreferredSize(new Dimension(ancho, alto));
            JFrame marco = registrar(new JFrame("swing-layout-validator-test"));
            marco.setUndecorated(true);
            marco.setContentPane(panel);
            marco.setBounds(0, 0, ancho, alto);
            marco.setVisible(true);
            marco.validate();
            return panel;
        });
    }
}
