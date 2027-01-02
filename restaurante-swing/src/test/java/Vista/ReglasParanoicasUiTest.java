package Vista;

import java.awt.Dimension;
import java.util.List;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Cobertura unitaria de las reglas endurecidas del detector: solape a
 * resolucion de 1 px, separacion minima, tamano minimo tactil, truncado en
 * combo seleccionado y recorte vertical en etiquetas.
 */
class ReglasParanoicasUiTest extends UiTestBase {

    @Test
    void solapeDeUnPixelSeReporta() throws Exception {
        JPanel raiz = montar(240, 140);
        JLabel etiqueta = new JLabel("Estado");
        etiqueta.setBounds(20, 20, 100, 20);
        JButton boton = new JButton("Accion");
        boton.setBounds(20, 39, 100, 28);
        enEdt(() -> { raiz.add(etiqueta); raiz.add(boton); });

        assertThat(enEdt(() -> DetectorSolapesUi.analizar(raiz)))
                .anyMatch(h -> h.tipo() == DetectorSolapesUi.Tipo.SOLAPE && h.area() >= 100);
    }

    @Test
    void botonesPegadosSeReportanPorSeparacionInsuficiente() throws Exception {
        JPanel raiz = montar(260, 120);
        JButton a = new JButton("Uno");
        a.setBounds(10, 20, 80, 30);
        JButton b = new JButton("Dos");
        b.setBounds(92, 20, 80, 30);
        enEdt(() -> { raiz.add(a); raiz.add(b); });

        assertThat(enEdt(() -> DetectorSolapesUi.analizarCompleto(raiz)))
                .anyMatch(h -> h.tipo() == DetectorSolapesUi.Tipo.SEPARACION_INSUFICIENTE);
    }

    @Test
    void botonBajoElMinimoTactilSeReporta() throws Exception {
        JPanel raiz = montar(220, 100);
        JButton boton = new JButton("Mini");
        boton.setBounds(10, 20, 90, 12);
        enEdt(() -> raiz.add(boton));

        assertThat(enEdt(() -> DetectorSolapesUi.analizarCompleto(raiz)))
                .anyMatch(h -> h.tipo() == DetectorSolapesUi.Tipo.TAMANO_MINIMO);
    }

    @Test
    void comboConItemSeleccionadoTruncadoSeReporta() throws Exception {
        JPanel raiz = montar(220, 100);
        JComboBox<String> combo = new JComboBox<>(new String[]{"Un mesonero con nombre extremadamente largo"});
        combo.setBounds(10, 20, 80, 28);
        enEdt(() -> raiz.add(combo));

        assertThat(enEdt(() -> DetectorSolapesUi.analizarCompleto(raiz)))
                .anyMatch(h -> h.tipo() == DetectorSolapesUi.Tipo.TEXTO_TRUNCADO && h.a() == combo);
    }

    @Test
    void etiquetaConAltoInsuficienteSeReportaRecorteVertical() throws Exception {
        JPanel raiz = montar(220, 100);
        JLabel etiqueta = new JLabel("Estado");
        etiqueta.setBounds(10, 10, 100, 8);
        enEdt(() -> raiz.add(etiqueta));

        assertThat(enEdt(() -> DetectorSolapesUi.analizarCompleto(raiz)))
                .anyMatch(h -> h.tipo() == DetectorSolapesUi.Tipo.RECORTE_VERTICAL && h.a() == etiqueta);
    }

    private JPanel montar(int ancho, int alto) throws Exception {
        return enEdt(() -> {
            JPanel panel = new JPanel(null);
            panel.setPreferredSize(new Dimension(ancho, alto));
            JFrame marco = registrar(new JFrame("reglas-paranoicas-test"));
            marco.setUndecorated(true);
            marco.setContentPane(panel);
            marco.setBounds(0, 0, ancho, alto);
            marco.setVisible(true);
            marco.validate();
            return panel;
        });
    }
}
