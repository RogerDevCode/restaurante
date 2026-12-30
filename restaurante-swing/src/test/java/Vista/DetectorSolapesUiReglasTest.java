package Vista;

import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.util.List;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JPanel;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Contrato de extensibilidad del detector (mision de layout): las reglas son
 * intercambiables tras {@link LayoutRule} y el detector acepta conjuntos de
 * reglas a medida sin tocar el nucleo; ademas, los contenedores que superponen
 * por diseno (OverlayLayout) no generan falsos SOLAPE.
 */
class DetectorSolapesUiReglasTest extends UiTestBase {

    @Test
    void reglaCustomEsEjecutableSinTocarElDetector() throws Exception {
        JPanel raiz = montar(240, 140);
        JButton sucio = new JButton("Revisar");
        sucio.setBounds(20, 20, 120, 30);
        enEdt(() -> raiz.add(sucio));

        LayoutRule reglaCustom = (visibles, r) -> visibles.stream()
                .filter(c -> c instanceof JButton)
                .map(c -> new DetectorSolapesUi.Hallazgo(DetectorSolapesUi.Tipo.SOLAPE,
                        "regla-custom sobre " + c.getClass().getSimpleName(), c, null, 0))
                .toList();

        assertThat(enEdt(() -> DetectorSolapesUi.analizar(raiz, List.of(reglaCustom))))
                .anyMatch(h -> h.descripcion().contains("regla-custom"));
        // Sin reglas registradas no hay hallazgos; con las de por defecto, este panel limpio tampoco.
        assertThat(enEdt(() -> DetectorSolapesUi.analizar(raiz, List.of()))).isEmpty();
        assertThat(enEdt(() -> DetectorSolapesUi.analizar(raiz))).isEmpty();
    }

    @Test
    void overlayLayoutNoEsFalsoSolape() throws Exception {
        JPanel raiz = montar(240, 140);
        JPanel overlay = new JPanel();
        // OverlayLayout exige envolver el contenedor objetivo.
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

        assertThat(enEdt(() -> DetectorSolapesUi.analizar(raiz)))
                .noneMatch(h -> h.tipo() == DetectorSolapesUi.Tipo.SOLAPE);
    }

    private JPanel montar(int ancho, int alto) throws Exception {
        return enEdt(() -> {
            JPanel panel = new JPanel(null);
            panel.setPreferredSize(new Dimension(ancho, alto));
            JFrame marco = registrar(new JFrame("detector-reglas-test"));
            marco.setUndecorated(true);
            marco.setContentPane(panel);
            marco.setBounds(0, 0, ancho, alto);
            marco.setVisible(true);
            marco.validate();
            return panel;
        });
    }
}
