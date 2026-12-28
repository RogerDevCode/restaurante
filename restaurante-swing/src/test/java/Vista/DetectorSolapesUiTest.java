package Vista;

import java.awt.Container;
import java.awt.Dimension;
import java.awt.Rectangle;
import java.util.List;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DetectorSolapesUiTest extends UiTestBase {

    @Test
    void detectaBotonQueTapaEtiqueta() throws Exception {
        JPanel raiz = montar(240, 140);
        JLabel etiqueta = new JLabel("Estado");
        etiqueta.setBounds(20, 20, 100, 20);
        javax.swing.JButton boton = new javax.swing.JButton("Acción");
        boton.setBounds(20, 25, 100, 10);
        enEdt(() -> {
            raiz.add(etiqueta);
            raiz.add(boton);
        });

        List<DetectorSolapesUi.Hallazgo> hallazgos = enEdt(() -> DetectorSolapesUi.analizar(raiz));
        assertThat(hallazgos).anySatisfy(h -> {
            assertThat(h.tipo()).isEqualTo(DetectorSolapesUi.Tipo.SOLAPE);
            assertThat(h.area()).isEqualTo(100 * 10);
        });
    }

    @Test
    void ignoraAncestroDescendiente() throws Exception {
        JPanel raiz = montar(240, 140);
        JPanel interior = new JPanel(null);
        interior.setBounds(10, 10, 180, 80);
        JLabel etiqueta = new JLabel("Interior");
        etiqueta.setBounds(4, 4, 100, 24);
        enEdt(() -> {
            interior.add(etiqueta);
            raiz.add(interior);
        });

        assertThat(enEdt(() -> DetectorSolapesUi.analizar(raiz)))
                .noneMatch(h -> h.tipo() == DetectorSolapesUi.Tipo.SOLAPE);
    }

    @Test
    void detectaTextoTruncadoYRespetaMarcaIntencional() throws Exception {
        JPanel raiz = montar(180, 100);
        JLabel etiqueta = new JLabel("Este texto es demasiado largo para el ancho disponible");
        etiqueta.setBounds(10, 10, 70, 22);
        enEdt(() -> raiz.add(etiqueta));
        assertThat(enEdt(() -> DetectorSolapesUi.analizar(raiz)))
                .anyMatch(h -> h.tipo() == DetectorSolapesUi.Tipo.TEXTO_TRUNCADO);

        enEdt(() -> etiqueta.putClientProperty(DetectorSolapesUi.PROP_TRUNCADO_INTENCIONAL, Boolean.TRUE));
        assertThat(enEdt(() -> DetectorSolapesUi.analizar(raiz)))
                .noneMatch(h -> h.tipo() == DetectorSolapesUi.Tipo.TEXTO_TRUNCADO);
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

        assertThat(enEdt(() -> DetectorSolapesUi.analizar(raiz)))
                .anyMatch(h -> h.tipo() == DetectorSolapesUi.Tipo.FUERA_DE_PADRE);
    }

    @Test
    void detectaRecorteVerticalHtmlYTextAreaSinTruncadoHorizontal() throws Exception {
        JPanel raiz = montar(240, 140);
        JLabel html = new JLabel("<html>Primera línea<br>Segunda línea<br>Tercera línea</html>");
        html.setBounds(10, 10, 150, 18);
        JTextArea texto = new JTextArea("texto envolvente ".repeat(20));
        texto.setLineWrap(true);
        texto.setWrapStyleWord(true);
        texto.setBounds(10, 50, 150, 20);
        enEdt(() -> {
            raiz.add(html);
            raiz.add(texto);
        });

        List<DetectorSolapesUi.Hallazgo> hallazgos = enEdt(() -> DetectorSolapesUi.analizar(raiz));
        assertThat(hallazgos).anyMatch(h -> h.tipo() == DetectorSolapesUi.Tipo.RECORTE_VERTICAL);
        assertThat(hallazgos).noneMatch(h -> h.tipo() == DetectorSolapesUi.Tipo.TEXTO_TRUNCADO && h.a() == texto);
    }

    @Test
    void informeVacioSinHallazgos() {
        assertThat(DetectorSolapesUi.informe(List.of())).isEmpty();
    }

    private JPanel montar(int ancho, int alto) throws Exception {
        return enEdt(() -> {
            JPanel panel = new JPanel(null);
            panel.setPreferredSize(new Dimension(ancho, alto));
            JFrame marco = registrar(new JFrame("detector-solapes-test"));
            marco.setUndecorated(true);
            marco.setContentPane(panel);
            marco.setBounds(0, 0, ancho, alto);
            marco.setVisible(true);
            marco.validate();
            return panel;
        });
    }
}
