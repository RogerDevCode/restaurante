package Vista;

import java.awt.Component;
import java.awt.Container;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.List;
import javax.swing.AbstractButton;
import javax.swing.CellRendererPane;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JLayeredPane;
import javax.swing.JScrollBar;
import javax.swing.JSeparator;
import javax.swing.JViewport;
import javax.swing.SwingUtilities;
import javax.swing.plaf.basic.BasicArrowButton;
import javax.swing.text.View;
import javax.swing.plaf.basic.BasicHTML;

/** Geometry and text clipping checks for visible Swing components. Call from the EDT. */
final class DetectorSolapesUi {

    static final String PROP_TRUNCADO_INTENCIONAL = AjusteTextoUi.PROP_TRUNCADO_INTENCIONAL;

    enum Tipo { SOLAPE, FUERA_DE_PADRE, TEXTO_TRUNCADO, RECORTE_VERTICAL }

    record Hallazgo(Tipo tipo, String descripcion, Component a, Component b, int area) {}

    private DetectorSolapesUi() {}

    static List<Hallazgo> analizar(Container raiz) {
        if (!SwingUtilities.isEventDispatchThread()) {
            throw new IllegalStateException("DetectorSolapesUi debe ejecutarse en el EDT");
        }
        List<Component> componentes = new ArrayList<>();
        recolectar(raiz, componentes);
        List<Hallazgo> hallazgos = new ArrayList<>();
        for (Component componente : componentes) {
            revisarPadre(componente, hallazgos);
            revisarTexto(componente, hallazgos);
            revisarRecorteVertical(componente, hallazgos);
        }
        for (int i = 0; i < componentes.size(); i++) {
            Component a = componentes.get(i);
            if (!esCandidatoSolape(a)) continue;
            Rectangle ra = rectVisible(a);
            if (ra == null) continue;
            for (int j = i + 1; j < componentes.size(); j++) {
                Component b = componentes.get(j);
                if (SwingUtilities.isDescendingFrom(a, b) || SwingUtilities.isDescendingFrom(b, a)
                        || !esCandidatoSolape(b) || esInternoDeControl(a, b)) continue;
                Rectangle rb = rectVisible(b);
                if (rb == null) continue;
                Rectangle interseccion = ra.intersection(rb);
                int area = interseccion.width * interseccion.height;
                if (interseccion.width >= 2 && interseccion.height >= 2 && area >= 24) {
                    hallazgos.add(new Hallazgo(Tipo.SOLAPE,
                            ruta(a) + " se cruza con " + ruta(b) + " en " + interseccion,
                            a, b, area));
                }
            }
        }
        return List.copyOf(hallazgos);
    }

    static String informe(List<Hallazgo> hallazgos) {
        return hallazgos.stream().map(h -> h.tipo() + ": " + h.descripcion())
                .collect(java.util.stream.Collectors.joining("\n"));
    }

    private static void recolectar(Component componente, List<Component> salida) {
        if (!componente.isVisible()) return;
        // Un hijo que sobresale de su padre dentro de un JViewport puede dejar de
        // ser "showing" por el propio clipping: se incluye igualmente para poder
        // reportarlo como FUERA_DE_PADRE (el scroll nunca llegará a él). Se
        // recorren los hijos aunque este contenedor aún mida 0 (sin validate).
        if (componente.getWidth() > 0 && componente.getHeight() > 0
                && (componente.isShowing() || excedePadre(componente))) salida.add(componente);
        if (componente instanceof Container contenedor) {
            for (Component hijo : contenedor.getComponents()) recolectar(hijo, salida);
        }
    }

    private static boolean excedePadre(Component c) {
        Container p = c.getParent();
        return p != null && (c.getX() < 0 || c.getY() < 0
                || c.getX() + c.getWidth() > p.getWidth() + 1
                || c.getY() + c.getHeight() > p.getHeight() + 1);
    }

    private static void revisarPadre(Component hijo, List<Hallazgo> salida) {
        Container padre = hijo.getParent();
        if (padre == null || padre instanceof JViewport) return;
        Rectangle b = hijo.getBounds();
        // En un JViewport el view se estira al viewport aunque su preferredSize
        // sea menor: un hijo de layout null más allá del preferredSize queda
        // inalcanzable por scroll (nunca se hace visible), también es defecto.
        int anchoUtil = padre.getWidth();
        int altoUtil = padre.getHeight();
        if (padre.getParent() instanceof JViewport && padre.getLayout() == null) {
            java.awt.Dimension pref = padre.getPreferredSize();
            if (pref.width > 0) anchoUtil = Math.min(anchoUtil, pref.width);
            if (pref.height > 0) altoUtil = Math.min(altoUtil, pref.height);
        }
        if (b.x < 0 || b.y < 0 || b.x + b.width > anchoUtil + 1
                || b.y + b.height > altoUtil + 1) {
            salida.add(new Hallazgo(Tipo.FUERA_DE_PADRE,
                    ruta(hijo) + " excede bounds de " + ruta(padre) + ": " + b,
                    hijo, padre, 0));
        }
    }

    private static void revisarTexto(Component componente, List<Hallazgo> salida) {
        String texto;
        javax.swing.Icon icono = null;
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
        if (texto == null || texto.isEmpty() || esHtml(componente)
                || Boolean.TRUE.equals(((javax.swing.JComponent) componente)
                        .getClientProperty(PROP_TRUNCADO_INTENCIONAL))) return;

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
            salida.add(new Hallazgo(Tipo.TEXTO_TRUNCADO,
                    ruta(componente) + " muestra «" + mostrado + "» de «" + texto + "»",
                    componente, null, 0));
        }
    }

    private static void revisarRecorteVertical(Component componente, List<Hallazgo> salida) {
        if (!(componente instanceof javax.swing.JComponent jc)) return;
        boolean recortado = false;
        if (componente instanceof JLabel && esHtml(componente)) {
            View view = (View) jc.getClientProperty(BasicHTML.propertyKey);
            if (view != null) {
                view.setSize(Math.max(1, jc.getWidth()), 0);
                recortado = view.getPreferredSpan(View.Y_AXIS) > jc.getHeight() + 1;
            }
        } else if (componente instanceof javax.swing.JTextArea area && area.getLineWrap()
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
        if (recortado) salida.add(new Hallazgo(Tipo.RECORTE_VERTICAL,
                ruta(componente) + " requiere más alto que " + componente.getHeight() + " px",
                componente, null, 0));
    }

    private static Rectangle rectVisible(Component componente) {
        if (!componente.isShowing()) return null;
        Rectangle rect = new Rectangle(componente.getLocationOnScreen(), componente.getSize());
        Component actual = componente.getParent();
        while (actual != null) {
            if (!actual.isShowing()) return null;
            if (actual instanceof JViewport || actual instanceof java.awt.Window) {
                Rectangle clip = new Rectangle(actual.getLocationOnScreen(), actual.getSize());
                rect = rect.intersection(clip);
                if (rect.isEmpty()) return null;
            }
            actual = actual.getParent();
        }
        return rect;
    }

    private static boolean esCandidatoSolape(Component c) {
        // 2-3 px horizontal divider bars (e.g. jPanel31/jPanel33/jPanel41..45 underline panels)
        if (c instanceof JPanel && c.getHeight() <= 3) return false;
        if (c instanceof JViewport || c instanceof JScrollBar || c instanceof CellRendererPane
                || c instanceof BasicArrowButton || c instanceof JSeparator && c.getHeight() <= 3) return false;
        if (c.getParent() instanceof JComboBox<?> || c.getParent() instanceof JScrollBar
                || c.getParent() instanceof javax.swing.table.JTableHeader) return false;
        if (c instanceof Container contenedor) {
            boolean hijosVisibles = false;
            for (Component hijo : contenedor.getComponents()) hijosVisibles |= hijo.isVisible();
            return !hijosVisibles && !(c instanceof JPanel && !c.isOpaque());
        }
        return true;
    }

    private static boolean esInternoDeControl(Component a, Component b) {
        return a.getParent() == b.getParent() && a.getParent() instanceof JLayeredPane;
    }

    private static boolean esHtml(Component c) {
        return c instanceof javax.swing.JComponent jc
                && jc.getClientProperty(BasicHTML.propertyKey) != null;
    }

    private static String ruta(Component c) {
        List<String> partes = new ArrayList<>();
        for (Component actual = c; actual != null; actual = actual.getParent()) {
            String nombre = actual.getName();
            partes.add(0, actual.getClass().getSimpleName() + (nombre == null ? "" : "[" + nombre + "]"));
        }
        return String.join("/", partes);
    }
}
