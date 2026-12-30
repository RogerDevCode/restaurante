package Vista;

import java.awt.Dimension;
import java.awt.FlowLayout;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Anomalia del video app1.mp4 ("Atencion directa"): el usuario selecciona mesa y
 * plato pero no encuentra como agregar el pedido: sin boton rotulado visible,
 * panel de items reducido a una franja ("chiquitico") tras el divisor.
 * Estos casos sinteticos fijan el contrato del detector generico aplicable a
 * cualquier pantalla, JTabbedPane o JPanel.
 */
class DetectorAccionableVisibleUiTest extends UiTestBase {

    @Test
    void divisorDejaLaComandaEnUnaFranjaInutilEsDetectado() throws Exception {
        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT);
        JPanel catalogo = new JPanel(new FlowLayout());
        catalogo.add(new JButton("Churrasco"));
        JPanel comanda = new JPanel(new FlowLayout());
        comanda.add(new JButton("Cobrar [F12]"));
        split.setTopComponent(catalogo);
        split.setBottomComponent(comanda);

        JFrame marco = registrar(ejecutarEnEdt(() -> {
            JFrame f = new JFrame("split-colapsado");
            f.setUndecorated(true);
            f.setContentPane(split);
            f.setBounds(0, 0, 800, 400);
            f.setVisible(true);
            return f;
        }));
        enEdt(() -> split.setDividerLocation(385));
        Thread.sleep(120);

        var hallazgos = ejecutarEnEdt(() -> DetectorAccionableVisibleUi.analizar(split));
        assertThat(hallazgos).isNotEmpty();
        assertThat(hallazgos.toString()).contains("SPLIT_COLAPSADO");
        assertThat(marco.isShowing()).isTrue();
    }

    @Test
    void botonSoloConSimboloYEfectoSoloPorTooltipEsDetectado() throws Exception {
        JButton agregar = new JButton("+");
        agregar.setToolTipText("Agregar plato seleccionado al pedido (Enter)");
        JPanel panel = new JPanel(new FlowLayout());
        panel.add(agregar);
        mostrarYValidar(panel, 400, 200);

        var hallazgos = ejecutarEnEdt(() -> DetectorAccionableVisibleUi.analizar(panel));
        assertThat(hallazgos).extracting(h -> h.tipo().name()).contains("SIN_ROTULO");
    }

    @Test
    void accionTrasScrollbarVisibleNoEsOcultaPorDivisor() throws Exception {
        JPanel contenido = new JPanel(new FlowLayout());
        contenido.setPreferredSize(new Dimension(300, 1200));
        JButton abajo = new JButton("Guardar cambios");
        JPanel fila = new JPanel();
        fila.setBounds(0, 1100, 300, 60);
        fila.setLayout(new FlowLayout());
        fila.add(abajo);
        contenido.setLayout(null);
        contenido.add(fila);
        JScrollPane scroll = new JScrollPane(contenido);
        mostrarYValidar(scroll, 500, 300);

        var hallazgos = ejecutarEnEdt(() -> DetectorAccionableVisibleUi.analizar(scroll));
        assertThat(hallazgos.toString()).doesNotContain("ACCION_OCULTA");
    }

    @Test
    void botonRotuladoYVisiblePasaSinHallazgos() throws Exception {
        JPanel panel = new JPanel(new FlowLayout());
        panel.add(new JButton("Agregar al pedido"));
        mostrarYValidar(panel, 400, 200);

        var hallazgos = ejecutarEnEdt(() -> DetectorAccionableVisibleUi.analizar(panel));
        assertThat(hallazgos).isEmpty();
    }

    private void mostrarYValidar(JPanel panel, int ancho, int alto) throws Exception {
        registrar(ejecutarEnEdt(() -> {
            JFrame f = new JFrame("sintetico");
            f.setUndecorated(true);
            f.setContentPane(panel);
            f.setBounds(0, 0, ancho, alto);
            f.setVisible(true);
            return f;
        }));
        Thread.sleep(100);
    }

    private void mostrarYValidar(JScrollPane scroll, int ancho, int alto) throws Exception {
        registrar(ejecutarEnEdt(() -> {
            JFrame f = new JFrame("sintetico-scroll");
            f.setUndecorated(true);
            f.setContentPane(scroll);
            f.setBounds(0, 0, ancho, alto);
            f.setVisible(true);
            return f;
        }));
        Thread.sleep(100);
    }
}
