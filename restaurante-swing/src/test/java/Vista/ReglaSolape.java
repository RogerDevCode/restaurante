package Vista;

import java.awt.Component;
import java.awt.Container;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.List;
import javax.swing.CellRendererPane;
import javax.swing.JComboBox;
import javax.swing.JLayeredPane;
import javax.swing.JPanel;
import javax.swing.JScrollBar;
import javax.swing.JSeparator;
import javax.swing.JViewport;
import javax.swing.OverlayLayout;
import javax.swing.SwingUtilities;
import javax.swing.plaf.basic.BasicArrowButton;

/** Solapamiento entre componentes visibles (rectVisible clips por viewport
 *  scroll y ventana). Excluye ancestro/descendiente, internos de control
 *  (combo, scrollbar, header) y contenedores que superponen por diseno:
 *  JLayeredPane y OverlayLayout como padre comun directo. */
final class ReglaSolape implements LayoutRule {

    @Override
    public List<DetectorSolapesUi.Hallazgo> verificar(List<Component> visibles, Container raiz) {
        List<DetectorSolapesUi.Hallazgo> salida = new ArrayList<>();
        // Cache por componente: rectVisible recorre ancestros y usa
        // getLocationOnScreen; repetirlo por pareja dominaba el tiempo de la matriz.
        java.util.List<Component> candidatos = new ArrayList<>();
        java.util.Map<Component, Rectangle> rects = new java.util.IdentityHashMap<>();
        for (Component c : visibles) {
            if (!esCandidatoSolape(c)) continue;
            Rectangle r = rectVisible(c);
            if (r != null) {
                candidatos.add(c);
                rects.put(c, r);
            }
        }
        for (int i = 0; i < candidatos.size(); i++) {
            Component a = candidatos.get(i);
            Rectangle ra = rects.get(a);
            for (int j = i + 1; j < candidatos.size(); j++) {
                Component b = candidatos.get(j);
                if (SwingUtilities.isDescendingFrom(a, b) || SwingUtilities.isDescendingFrom(b, a)
                        || esInternoDeControl(a, b)) continue;
                Rectangle rb = rects.get(b);
                Rectangle interseccion = ra.intersection(rb);
                int area = interseccion.width * interseccion.height;
                if (interseccion.width >= 1 && interseccion.height >= 1 && area >= 1) {
                    salida.add(new DetectorSolapesUi.Hallazgo(DetectorSolapesUi.Tipo.SOLAPE,
                            DetectorSolapesUi.ruta(a) + " se cruza con " + DetectorSolapesUi.ruta(b) + " en " + interseccion,
                            a, b, area));
                }
            }
        }
        return salida;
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
        if (a.getParent() == null || a.getParent() != b.getParent()) {
            return false;
        }
        // Contenedores que superponen por diseno: JLayeredPane y OverlayLayout.
        return a.getParent() instanceof JLayeredPane
                || a.getParent().getLayout() instanceof OverlayLayout;
    }
}
