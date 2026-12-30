package Vista;

import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Insets;
import java.util.ArrayList;
import java.util.List;

/** FlowLayout que envuelve a una segunda fila calculando alto real (patrón P2). */
public class WrapLayout extends java.awt.FlowLayout {

    public WrapLayout() {
        super();
    }

    public WrapLayout(int align) {
        super(align);
    }

    public WrapLayout(int align, int hgap, int vgap) {
        super(align, hgap, vgap);
    }

    private int anchoEfectivo(Container target) {
        int w = target.getWidth();
        Container padre = target.getParent();
        // Con padre BoxLayout el ancho del padre ya es el asignado al hijo en este
        // pase (se fija antes de consultar preferidos): es más fiable que el
        // ancho viejo del propio panel.
        if (padre != null && padre.getLayout() instanceof javax.swing.BoxLayout && padre.getWidth() > 0) {
            return padre.getWidth();
        }
        if (w > 0) return w;
        for (Container p = padre; p != null; p = p.getParent()) {
            if (p.getWidth() > 0) return p.getWidth();
        }
        return Math.max(240, EscalaTexto.tamano(480));
    }

    private List<List<Component>> filas(Container target, int anchoMax) {
        List<List<Component>> filas = new ArrayList<>();
        List<Component> actual = new ArrayList<>();
        int anchoFila = 0;
        Insets in = target.getInsets();
        int disponible = anchoMax == Integer.MAX_VALUE ? Integer.MAX_VALUE
                : Math.max(1, anchoMax - in.left - in.right - 2 * getHgap());
        for (Component c : target.getComponents()) {
            if (!c.isVisible()) continue;
            Dimension pref = c.getPreferredSize();
            int necesario = actual.isEmpty() ? pref.width : anchoFila + getHgap() + pref.width;
            if (!actual.isEmpty() && necesario > disponible) {
                filas.add(actual);
                actual = new ArrayList<>();
                anchoFila = pref.width;
            } else {
                anchoFila = necesario;
            }
            actual.add(c);
        }
        if (!actual.isEmpty()) filas.add(actual);
        return filas;
    }

    @Override
    public Dimension preferredLayoutSize(Container target) {
        return calcular(target, true, anchoEfectivo(target));
    }

    @Override
    public Dimension minimumLayoutSize(Container target) {
        return calcular(target, false, anchoEfectivo(target));
    }

    /** Tamaño preferido calculado para un ancho concreto (sin depender del ancho actual del target). */
    public Dimension preferredLayoutSizeParaAncho(Container target, int ancho) {
        return calcular(target, true, Math.max(1, ancho));
    }

    private Dimension calcular(Container target, boolean preferido, int ancho) {
        Insets in = target.getInsets();
        if (target.getComponentCount() == 0) {
            return new Dimension(in.left + in.right + 2 * getHgap(), in.top + in.bottom + 2 * getVgap());
        }
        List<List<Component>> filas = filas(target, ancho);
        int anchoTotal = 0;
        int altoTotal = in.top + in.bottom + getVgap();
        for (List<Component> fila : filas) {
            int anchoFila = 0;
            int altoFila = 0;
            for (Component c : fila) {
                Dimension pref = c.getPreferredSize();
                anchoFila += pref.width + getHgap();
                altoFila = Math.max(altoFila, pref.height);
            }
            anchoTotal = Math.max(anchoTotal, anchoFila);
            altoTotal += altoFila + getVgap();
        }
        int anchoFinal = preferido ? anchoTotal + in.left + in.right + getHgap()
                : in.left + in.right + 2 * getHgap();
        return new Dimension(Math.max(1, anchoFinal), Math.max(1, altoTotal));
    }

    @Override
    public void layoutContainer(Container target) {
        Insets in = target.getInsets();
        int anchoMax = target.getWidth() > 0 ? target.getWidth() : anchoEfectivo(target);
        int disponible = anchoMax - in.left - in.right - 2 * getHgap();
        List<List<Component>> filas = filas(target, anchoMax);
        int y = in.top + getVgap();
        for (List<Component> fila : filas) {
            int anchoFila = 0;
            int altoFila = 0;
            for (Component c : fila) {
                Dimension pref = c.getPreferredSize();
                anchoFila += pref.width + getHgap();
                altoFila = Math.max(altoFila, pref.height);
            }
            int x = in.left + getHgap();
            int sobrante = Math.max(0, disponible - anchoFila + getHgap());
            if (getAlignment() == CENTER) x += sobrante / 2;
            else if (getAlignment() == RIGHT || getAlignment() == TRAILING) x += sobrante;
            for (Component c : fila) {
                Dimension pref = c.getPreferredSize();
                int disponibleFila = disponible - (x - in.left - getHgap());
                int ancho = pref.width;
                if (ancho > disponibleFila) ancho = Math.max(1, disponibleFila);
                c.setBounds(x, y + (altoFila - pref.height) / 2, ancho, pref.height);
                x += ancho + getHgap();
            }
            y += altoFila + getVgap();
        }
        // Si el alto requerido supera el asignado (el ancho conocido llegó tarde),
        // pedir un segundo pase de layout una sola vez por par (ancho, requerido)
        // para evitar bucles infinitos si el padre fija un alto menor.
        int requerido = y + in.bottom;
        if (target.getHeight() > 0 && requerido > target.getHeight()
                && target instanceof javax.swing.JComponent jc) {
            String firma = target.getWidth() + "x" + requerido;
            if (!firma.equals(jc.getClientProperty("wrapLayout.ultimaFirmaRevalidate"))) {
                jc.putClientProperty("wrapLayout.ultimaFirmaRevalidate", firma);
                javax.swing.SwingUtilities.invokeLater(() -> javax.swing.SwingUtilities.invokeLater(() -> {
                    if (target.isDisplayable()) {
                        target.revalidate();
                        if (target.getParent() != null) target.getParent().revalidate();
                    }
                }));
            }
        }
    }
}
