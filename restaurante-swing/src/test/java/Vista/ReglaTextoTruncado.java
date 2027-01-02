package Vista;

import java.awt.Component;
import java.awt.Container;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.List;
import javax.swing.AbstractButton;
import javax.swing.Icon;
import javax.swing.JLabel;
import javax.swing.SwingUtilities;

/** Recorte horizontal de texto medido con FontMetrics real y layoutCompoundLabel
 *  (no contra preferredSize: correcto con HTML, iconos e insets del LAF).
 *  Respeta la marca intencional PROP_TRUNCADO_INTENCIONAL y los textos HTML. */
final class ReglaTextoTruncado implements LayoutRule {

    @Override
    public List<DetectorSolapesUi.Hallazgo> verificar(List<Component> visibles, Container raiz) {
        List<DetectorSolapesUi.Hallazgo> salida = new ArrayList<>();
        for (Component componente : visibles) {
            revisarTexto(componente, salida);
        }
        return salida;
    }

    private static void revisarTexto(Component componente, List<DetectorSolapesUi.Hallazgo> salida) {
        String texto;
        Icon icono = null;
        int gap = 0;
        int verticalAlignment;
        int horizontalAlignment;
        int verticalTextPosition;
        int horizontalTextPosition;
        if (componente instanceof JLabel etiqueta) {
            texto = etiqueta.getText();
            icono = etiqueta.getIcon();
            gap = etiqueta.getIconTextGap();
            verticalAlignment = etiqueta.getVerticalAlignment();
            horizontalAlignment = etiqueta.getHorizontalAlignment();
            verticalTextPosition = etiqueta.getVerticalTextPosition();
            horizontalTextPosition = etiqueta.getHorizontalTextPosition();
        } else if (componente instanceof AbstractButton boton) {
            texto = boton.getText();
            icono = boton.getIcon();
            gap = boton.getIconTextGap();
            verticalAlignment = boton.getVerticalAlignment();
            horizontalAlignment = boton.getHorizontalAlignment();
            verticalTextPosition = boton.getVerticalTextPosition();
            horizontalTextPosition = boton.getHorizontalTextPosition();
        } else return;
        // HTML se excluye a proposito: el View envuelve siempre al ancho asignado
        // (nunca recorta en X; su desborde real es vertical y lo cubre
        // ReglaRecorteVertical). Verificado experimentalmente con spans de View.
        if (texto == null || texto.isEmpty() || DetectorSolapesUi.esHtml(componente)
                || Boolean.TRUE.equals(((javax.swing.JComponent) componente)
                        .getClientProperty(DetectorSolapesUi.PROP_TRUNCADO_INTENCIONAL))) return;

        javax.swing.JComponent jc = (javax.swing.JComponent) componente;
        java.awt.Insets insets = jc.getInsets();
        // En Swing (BasicButtonUI/BasicLabelUI/BotonSolidoUI), calculateInnerArea
        // descuenta únicamente jc.getInsets() (que ya incluye getMargin() cuando el
        // borde del LAF usa MarginBorder). Restar ambos hacía doble conteo (~28 px).
        Rectangle view = new Rectangle(insets.left, insets.top,
                Math.max(0, jc.getWidth() - insets.left - insets.right),
                Math.max(0, jc.getHeight() - insets.top - insets.bottom));
        Rectangle iconRect = new Rectangle();
        Rectangle textRect = new Rectangle();
        String mostrado = SwingUtilities.layoutCompoundLabel(jc, jc.getFontMetrics(jc.getFont()), texto,
                icono, verticalAlignment, horizontalAlignment, verticalTextPosition,
                horizontalTextPosition, view, iconRect, textRect, gap);
        if (!texto.equals(mostrado)) {
            salida.add(new DetectorSolapesUi.Hallazgo(DetectorSolapesUi.Tipo.TEXTO_TRUNCADO,
                    DetectorSolapesUi.ruta(componente) + " muestra «" + mostrado + "» de «" + texto + "»",
                    componente, null, 0));
        }
    }
}
