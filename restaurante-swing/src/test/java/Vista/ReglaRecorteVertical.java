package Vista;

import java.awt.Component;
import java.awt.Container;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JLabel;
import javax.swing.JViewport;
import javax.swing.JTextArea;
import javax.swing.plaf.basic.BasicHTML;
import javax.swing.text.View;

/** Recorte vertical: alto asignado menor que el requerido por el View HTML,
 *  el area con wrap o el alto de fuente de campos/combos. */
final class ReglaRecorteVertical implements LayoutRule {

    @Override
    public List<DetectorSolapesUi.Hallazgo> verificar(List<Component> visibles, Container raiz) {
        List<DetectorSolapesUi.Hallazgo> salida = new ArrayList<>();
        for (Component componente : visibles) {
            revisarRecorteVertical(componente, salida);
        }
        return salida;
    }

    private static void revisarRecorteVertical(Component componente, List<DetectorSolapesUi.Hallazgo> salida) {
        if (!(componente instanceof javax.swing.JComponent jc)) return;
        boolean recortado = false;
        if (componente instanceof JLabel && DetectorSolapesUi.esHtml(componente)) {
            View view = (View) jc.getClientProperty(BasicHTML.propertyKey);
            if (view != null) {
                view.setSize(Math.max(1, jc.getWidth()), 0);
                recortado = view.getPreferredSpan(View.Y_AXIS) > jc.getHeight() + 1;
            }
        } else if (componente instanceof JTextArea area && area.getLineWrap()
                && !(area.getParent() instanceof JViewport)) {
            View view = area.getUI().getRootView(area);
            view.setSize(Math.max(1, area.getWidth()), 0);
            recortado = view.getPreferredSpan(View.Y_AXIS) > area.getHeight() + 1;
        } else if (componente instanceof javax.swing.text.JTextComponent
                || componente instanceof javax.swing.JComboBox<?>) {
            java.awt.Insets insets = jc.getInsets();
            recortado = jc.getHeight() + 1 < jc.getFontMetrics(jc.getFont()).getHeight()
                    + insets.top + insets.bottom;
        }
        if (recortado) salida.add(new DetectorSolapesUi.Hallazgo(DetectorSolapesUi.Tipo.RECORTE_VERTICAL,
                DetectorSolapesUi.ruta(componente) + " requiere más alto que " + componente.getHeight() + " px",
                componente, null, 0));
    }
}
