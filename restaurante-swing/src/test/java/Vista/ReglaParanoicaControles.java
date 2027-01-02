package Vista;

import java.awt.Component;
import java.awt.Container;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.List;
import javax.swing.AbstractButton;
import javax.swing.Icon;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.SwingUtilities;

/**
 * Controles paranoicos que hoy son deuda legada medible (baseline en la
 * matriz): item seleccionado truncado en combo, icono que desborda el area
 * interior de su etiqueta/boton, y alto insuficiente en etiqueta/boton de
 * texto plano. Solo los exige la matriz con baseline decreciente.
 */
final class ReglaComboIconoParanoica implements LayoutRule {

    @Override
    public List<DetectorSolapesUi.Hallazgo> verificar(List<Component> visibles, Container raiz) {
        List<DetectorSolapesUi.Hallazgo> salida = new ArrayList<>();
        for (Component c : visibles) {
            if (c instanceof JComboBox<?> combo) {
                revisarCombo(combo, salida);
            } else if ((c instanceof JLabel || c instanceof AbstractButton) && !(c instanceof JComboBox)) {
                revisarIcono(c, salida);
            }
        }
        return salida;
    }

    private static void revisarCombo(JComboBox<?> combo, List<DetectorSolapesUi.Hallazgo> salida) {
        if (combo.isEditable() || combo.getSelectedItem() == null || combo.getWidth() <= 0) return;
        String texto = String.valueOf(combo.getSelectedItem());
        if (texto.isEmpty()) return;
        java.awt.Insets insets = combo.getInsets();
        int necesario = combo.getFontMetrics(combo.getFont()).stringWidth(texto)
                + insets.left + insets.right + 24; // flecha desplegable del LAF
        if (necesario > combo.getWidth()) {
            salida.add(new DetectorSolapesUi.Hallazgo(DetectorSolapesUi.Tipo.TEXTO_TRUNCADO,
                    DetectorSolapesUi.ruta(combo) + " item seleccionado «" + texto + "» exige ~"
                            + necesario + " px > asignado " + combo.getWidth() + " px",
                    combo, null, 0));
        }
    }

    private static void revisarIcono(Component componente, List<DetectorSolapesUi.Hallazgo> salida) {
        Icon icono;
        String texto;
        int gap;
        int vAlign, hAlign, vTextPos, hTextPos;
        if (componente instanceof JLabel etiqueta) {
            icono = etiqueta.getIcon(); texto = etiqueta.getText(); gap = etiqueta.getIconTextGap();
            vAlign = etiqueta.getVerticalAlignment(); hAlign = etiqueta.getHorizontalAlignment();
            vTextPos = etiqueta.getVerticalTextPosition(); hTextPos = etiqueta.getHorizontalTextPosition();
        } else {
            AbstractButton boton = (AbstractButton) componente;
            icono = boton.getIcon(); texto = boton.getText(); gap = boton.getIconTextGap();
            vAlign = boton.getVerticalAlignment(); hAlign = boton.getHorizontalAlignment();
            vTextPos = boton.getVerticalTextPosition(); hTextPos = boton.getHorizontalTextPosition();
        }
        if (icono == null || Boolean.TRUE.equals(((JComponent) componente)
                .getClientProperty(DetectorSolapesUi.PROP_TRUNCADO_INTENCIONAL))) return;
        JComponent jc = (JComponent) componente;
        java.awt.Insets insets = jc.getInsets();
        Rectangle view = new Rectangle(insets.left, insets.top,
                Math.max(0, jc.getWidth() - insets.left - insets.right),
                Math.max(0, jc.getHeight() - insets.top - insets.bottom));
        Rectangle iconRect = new Rectangle();
        Rectangle textRect = new Rectangle();
        SwingUtilities.layoutCompoundLabel(jc, jc.getFontMetrics(jc.getFont()), texto,
                icono, vAlign, hAlign, vTextPos, hTextPos, view, iconRect, textRect, gap);
        // Tolerancia de 2 px: el LAF centra iconos y 1 px de desborde es antialiasing.
        if (iconRect.width > 0
                && (iconRect.x < view.x - 2 || iconRect.y < view.y - 2
                        || iconRect.x + iconRect.width > view.x + view.width + 2
                        || iconRect.y + iconRect.height > view.y + view.height + 2)) {
            salida.add(new DetectorSolapesUi.Hallazgo(DetectorSolapesUi.Tipo.TEXTO_TRUNCADO,
                    DetectorSolapesUi.ruta(componente) + " icono recortado: " + iconRect + " fuera de " + view,
                    componente, null, 0));
        }
    }
}

/** Alto insuficiente en etiqueta/boton de texto plano (fuente + insets no caben). */
final class ReglaRecorteVerticalParanoica implements LayoutRule {

    @Override
    public List<DetectorSolapesUi.Hallazgo> verificar(List<Component> visibles, Container raiz) {
        List<DetectorSolapesUi.Hallazgo> salida = new ArrayList<>();
        for (Component componente : visibles) {
            String texto = null;
            if (componente instanceof JLabel etiqueta) texto = etiqueta.getText();
            else if (componente instanceof AbstractButton boton) texto = boton.getText();
            else continue;
            if (texto == null || texto.isEmpty() || DetectorSolapesUi.esHtml(componente)) continue;
            JComponent jc = (JComponent) componente;
            java.awt.Insets insets = jc.getInsets();
            boolean recortado = jc.getHeight() + 1 < jc.getFontMetrics(jc.getFont()).getHeight()
                    + insets.top + insets.bottom;
            if (recortado) {
                salida.add(new DetectorSolapesUi.Hallazgo(DetectorSolapesUi.Tipo.RECORTE_VERTICAL,
                        DetectorSolapesUi.ruta(componente) + " requiere más alto que " + componente.getHeight() + " px",
                        componente, null, 0));
            }
        }
        return salida;
    }
}
