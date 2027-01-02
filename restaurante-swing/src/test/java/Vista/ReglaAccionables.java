package Vista;

import java.awt.Component;
import java.awt.Container;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.List;
import javax.swing.AbstractButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLayeredPane;
import javax.swing.JRadioButton;
import javax.swing.JSpinner;
import javax.swing.JTextField;
import javax.swing.OverlayLayout;

/**
 * Reglas "paranoicas" sobre controles accionables entre hermanos: separacion
 * minima en fila/columna y tamano minimo tactil. Complementan a ReglaSolape
 * (que solo detecta cruces) con la friccion visual de componentes pegados.
 */
final class ReglaSeparacionMinima implements LayoutRule {

    static final int SEPARACION_MINIMA_PX = 4;

    @Override
    public List<DetectorSolapesUi.Hallazgo> verificar(List<Component> visibles, Container raiz) {
        List<DetectorSolapesUi.Hallazgo> salida = new ArrayList<>();
        // Solo comparan hermanos: agrupar por padre en vez de cruzar toda la lista.
        java.util.Map<Container, List<Component>> porPadre = new java.util.HashMap<>();
        for (Component c : visibles) {
            if (ReglaAccionables.esAccionable(c) && c.isShowing() && c.getParent() != null
                    && !ReglaAccionables.esPadreExento(c.getParent()) && !ReglaAccionables.esInternoDeControl(c)) {
                porPadre.computeIfAbsent(c.getParent(), k -> new ArrayList<>()).add(c);
            }
        }
        for (List<Component> hermanos : porPadre.values()) {
            for (int i = 0; i < hermanos.size(); i++) {
                Component a = hermanos.get(i);
                for (int j = i + 1; j < hermanos.size(); j++) {
                    Component b = hermanos.get(j);
                Rectangle ra = a.getBounds();
                Rectangle rb = b.getBounds();
                int solapeX = Math.min(ra.x + ra.width, rb.x + rb.width) - Math.max(ra.x, rb.x);
                int solapeY = Math.min(ra.y + ra.height, rb.y + rb.height) - Math.max(ra.y, rb.y);
                int gap = Integer.MAX_VALUE;
                String eje = null;
                if (solapeX > Math.min(ra.width, rb.width) / 2) {
                    int g = Math.max(ra.y - (rb.y + rb.height), rb.y - (ra.y + ra.height));
                    if (g >= 0 && g < SEPARACION_MINIMA_PX) { gap = g; eje = "vertical"; }
                }
                if (gap == Integer.MAX_VALUE && solapeY > Math.min(ra.height, rb.height) / 2) {
                    int g = Math.max(ra.x - (rb.x + rb.width), rb.x - (ra.x + ra.width));
                    if (g >= 0 && g < SEPARACION_MINIMA_PX) { gap = g; eje = "horizontal"; }
                }
                if (eje != null) {
                    salida.add(new DetectorSolapesUi.Hallazgo(DetectorSolapesUi.Tipo.SEPARACION_INSUFICIENTE,
                            DetectorSolapesUi.ruta(a) + " queda a " + gap + " px (" + eje + ") de "
                                    + DetectorSolapesUi.ruta(b) + "; minimo " + SEPARACION_MINIMA_PX + " px",
                            a, b, gap));
                }
            }
            }
        }
        return salida;
    }
}

/** Alto minimo tactil de botones/campos/combos/spinners y ancho minimo de botones solo-icono. */
final class ReglaTamanoMinimoAccionable implements LayoutRule {

    @Override
    public List<DetectorSolapesUi.Hallazgo> verificar(List<Component> visibles, Container raiz) {
        List<DetectorSolapesUi.Hallazgo> salida = new ArrayList<>();
        // Minimo en pixeles de pantalla (no escala con el zoom de texto de la app);
        // 20 px: por debajo de ahi un campo/boton ya no es operable con raton en POS denso.
        int altoMinimo = 20;
        for (Component c : visibles) {
            if (!c.isShowing() || ReglaAccionables.esInternoDeControl(c)) continue;
            boolean esBoton = c instanceof AbstractButton && !(c instanceof JCheckBox) && !(c instanceof JRadioButton);
            boolean esCampo = c instanceof JTextField || c instanceof JComboBox || c instanceof JSpinner;
            if (!esBoton && !esCampo) continue;
            if (c.getHeight() < altoMinimo) {
                salida.add(new DetectorSolapesUi.Hallazgo(DetectorSolapesUi.Tipo.TAMANO_MINIMO,
                        DetectorSolapesUi.ruta(c) + " alto " + c.getHeight() + " px < minimo tactil " + altoMinimo + " px",
                        c, null, altoMinimo - c.getHeight()));
                continue;
            }
            if (esBoton && ((AbstractButton) c).getText() != null && ((AbstractButton) c).getText().isEmpty()
                    && c.getWidth() < altoMinimo) {
                salida.add(new DetectorSolapesUi.Hallazgo(DetectorSolapesUi.Tipo.TAMANO_MINIMO,
                        DetectorSolapesUi.ruta(c) + " ancho " + c.getWidth() + " px < minimo tactil " + altoMinimo + " px (solo icono)",
                        c, null, altoMinimo - c.getWidth()));
            }
        }
        return salida;
    }
}

final class ReglaAccionables {

    private ReglaAccionables() {}

    static boolean esAccionable(Component c) {
        return c instanceof AbstractButton || c instanceof JTextField
                || c instanceof JComboBox || c instanceof JSpinner;
    }

    static boolean esPadreExento(Container padre) {
        return padre instanceof JLayeredPane || padre.getLayout() instanceof OverlayLayout;
    }

    static boolean esInternoDeControl(Component c) {
        // Flecha de combo, botones de scrollbar y demas internos del LAF: su
        // tamano lo fija el look&feel, no es un control del usuario.
        return c.getParent() instanceof JComboBox || c.getParent() instanceof javax.swing.JScrollBar
                || c.getParent() instanceof javax.swing.table.JTableHeader
                || c.getClass().getPackageName().contains(".plaf");
    }
}
