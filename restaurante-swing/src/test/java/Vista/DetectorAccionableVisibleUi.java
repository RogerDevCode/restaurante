package Vista;

import java.awt.Component;
import java.awt.Container;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.List;
import javax.swing.AbstractButton;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.SwingUtilities;

/**
 * Detector de la anomalia del video app1.mp4, generalizado a cualquier pantalla,
 * JTabbedPane o JPanel: una accion habilitada que el usuario no puede descubrir
 * ni usar en el primer vistazo (sin desplazamiento ni arrastre de divisores).
 * <ul>
 *   <li>SIN_ROTULO: boton habilitado y a la vista cuyo texto visible no contiene
 *       letra ni digito (p. ej. solo "+", "x" o un icono): la accion depende de
 *       un tooltip por hover o de un gesto no evidente (doble clic en una fila).</li>
 *   <li>SPLIT_COLAPSADO: un lado de un JSplitPane visible queda por debajo del
 *       minimo util ({@link #MINIMO_LADO_SPLIT} px): el clasico "panel chiquitico"
 *       de la comanda tras el divisor.</li>
 *   <li>ACCION_OCULTA: boton habilitado cuyo rectangulo visible intersectado con
 *       sus ancestros queda vacio (o parcial tras un divisor). Se exime lo
 *       clipping por JScrollPane: la scrollbar visible es la affordance de
 *       desplazamiento; el divisor no ofrece ninguna senal.</li>
 * </ul>
 * Opt-out explicito por componente: client property
 * {@code ui.accionable.iconoContextual=true} para iconos cuyo significado da el
 * contexto inmediato (cantidad +/-, limpiar con "x" junto al campo).
 * Complementa a DetectorSolapesUi: aquel verifica
 * que nada se solape; este verifica que la accion se vea y se entienda.
 */
final class DetectorAccionableVisibleUi {

    static final String PROP_ICONO_CONTEXTUAL = "ui.accionable.iconoContextual";
    static final int MINIMO_LADO_SPLIT = 80;

    enum Tipo {SIN_ROTULO, SPLIT_COLAPSADO, ACCION_OCULTA}

    record Hallazgo(Tipo tipo, String descripcion, Component componente) {}

    private DetectorAccionableVisibleUi() {}

    static List<Hallazgo> analizar(Container raiz) {
        if (!SwingUtilities.isEventDispatchThread()) {
            throw new IllegalStateException("DetectorAccionableVisibleUi debe ejecutarse en el EDT");
        }
        List<Hallazgo> hallazgos = new ArrayList<>();
        if (raiz == null || !raiz.isVisible()) {
            return hallazgos;
        }
        List<Component> visibles = new ArrayList<>();
        recolectar(raiz, visibles);
        for (Component c : visibles) {
            if (c instanceof JSplitPane split) {
                revisarSplit(split, hallazgos);
            }
            if (c instanceof AbstractButton boton && boton.isEnabled() && !(c instanceof javax.swing.JToggleButton)) {
                revisarBoton(boton, raiz, hallazgos);
            }
        }
        return List.copyOf(hallazgos);
    }

    private static void revisarSplit(JSplitPane split, List<Hallazgo> hallazgos) {
        boolean vertical = split.getOrientation() == JSplitPane.VERTICAL_SPLIT;
        int total = vertical ? split.getHeight() : split.getWidth();
        if (total < 2 * MINIMO_LADO_SPLIT) {
            return;
        }
        Component[] lados = {split.getLeftComponent(), split.getTopComponent(),
                split.getRightComponent(), split.getBottomComponent()};
        for (Component lado : lados) {
            if (lado == null || !lado.isVisible()) {
                continue;
            }
            int util = visibleAlongSplit(split, lado, vertical);
            if (util >= 0 && util < MINIMO_LADO_SPLIT) {
                hallazgos.add(new Hallazgo(Tipo.SPLIT_COLAPSADO,
                        ruta(split) + " deja un lado visible de solo " + util + "px (minimo util "
                                + MINIMO_LADO_SPLIT + "px): " + ruta(lado), lado));
            }
        }
    }

    /** Tamaño del lado recortado por los bounds del split a lo largo del eje de division; -1 si no aplica. */
    private static int visibleAlongSplit(JSplitPane split, Component lado, boolean vertical) {
        if (lado.getParent() != split) {
            return -1;
        }
        int desde = vertical ? lado.getY() : lado.getX();
        int tam = vertical ? lado.getHeight() : lado.getWidth();
        int limite = vertical ? split.getHeight() : split.getWidth();
        int visible = Math.min(desde + tam, limite) - Math.max(desde, 0);
        return Math.max(visible, 0);
    }

    private static void revisarBoton(AbstractButton boton, Container raiz, List<Hallazgo> hallazgos) {
        if (Boolean.TRUE.equals(boton.getClientProperty(PROP_ICONO_CONTEXTUAL))) {
            return;
        }
        if (tieneAncestro(boton, JTable.class, raiz)) {
            return;
        }
        // Partes internas de controles del LAF (flecha del combo, botones de la
        // scrollbar/spinner, divisor del split): no son acciones de la aplicacion;
        // el control padre (combo/campo/scroll) ya lleva su rotulo o affordance.
        if (boton.getClass().getPackageName().contains(".plaf.")
                || tieneAncestro(boton, javax.swing.JComboBox.class, raiz)
                || tieneAncestro(boton, javax.swing.JSpinner.class, raiz)
                || tieneAncestro(boton, javax.swing.JScrollBar.class, raiz)) {
            return;
        }
        if (boton.isShowing() && !tieneRotuloVisible(boton.getText())) {
            hallazgos.add(new Hallazgo(Tipo.SIN_ROTULO,
                    ruta(boton) + " sin rotulo visible (texto=" + visibleTexto(boton.getText())
                            + "): la accion solo se descubre por tooltip o gesto no evidente", boton));
        }
        if (tieneAncestro(boton, JScrollPane.class, raiz)) {
            return;
        }
        Rectangle visible = rectVisible(boton, raiz);
        int areaTotal = Math.max(1, boton.getWidth() * boton.getHeight());
        int areaVisible = Math.max(0, visible.width) * Math.max(0, visible.height);
        boolean trasDivisor = tieneAncestro(boton, JSplitPane.class, raiz);
        if (areaVisible == 0 || (trasDivisor && areaVisible * 4 < areaTotal)) {
            hallazgos.add(new Hallazgo(Tipo.ACCION_OCULTA,
                    ruta(boton) + " habilitado pero invisible en el primer vistazo (area visible "
                            + areaVisible + "/" + areaTotal + ") sin scrollbar que lo anuncie", boton));
        }
    }

    private static boolean tieneRotuloVisible(String texto) {
        if (texto == null) {
            return false;
        }
        for (int i = 0; i < texto.length(); i++) {
            if (Character.isLetterOrDigit(texto.charAt(i))) {
                return true;
            }
        }
        return false;
    }

    private static boolean tieneAncestro(Component c, Class<?> tipo, Container raiz) {
        for (Component p = c.getParent(); p != null; p = p.getParent()) {
            if (tipo.isInstance(p)) {
                return true;
            }
            if (p == raiz) {
                return false;
            }
        }
        return false;
    }

    /** Rectangulo del componente en coords de la raiz, intersectado con cada ancestro hasta la raiz. */
    private static Rectangle rectVisible(Component c, Container raiz) {
        Rectangle r = SwingUtilities.convertRectangle(c.getParent(), c.getBounds(), raiz);
        for (Component p = c.getParent(); p != null && p != raiz; p = p.getParent()) {
            Rectangle boundsAncestro = SwingUtilities.convertRectangle(p.getParent(), p.getBounds(), raiz);
            r = r.intersection(boundsAncestro);
            if (r.isEmpty()) {
                break;
            }
        }
        return r;
    }

    private static void recolectar(Component c, List<Component> salida) {
        if (!c.isVisible()) {
            return;
        }
        if (c.getWidth() > 0 && c.getHeight() > 0) {
            salida.add(c);
        }
        if (c instanceof Container cont) {
            for (Component hijo : cont.getComponents()) {
                recolectar(hijo, salida);
            }
        }
    }

    private static String visibleTexto(String texto) {
        return texto == null ? "<null>" : "'" + texto + "'";
    }

    static String ruta(Component c) {
        StringBuilder sb = new StringBuilder();
        for (Component p = c; p != null; p = p.getParent()) {
            String desc = p.getClass().getSimpleName();
            if (p.getName() != null && !p.getName().isBlank()) {
                desc += "[" + p.getName() + "]";
            }
            if (p instanceof AbstractButton b) {
                if (b.getText() != null && !b.getText().isBlank()) {
                    desc += "('" + b.getText() + "')";
                }
                if (p == c) {
                    if (b.getIcon() != null) {
                        desc += "[icono]";
                    }
                    String tip = b.getToolTipText();
                    if (tip != null && !tip.isBlank()) {
                        desc += "[tip=" + (tip.length() > 40 ? tip.substring(0, 40) + "..." : tip) + "]";
                    }
                    desc += "[" + b.getWidth() + "x" + b.getHeight() + "]";
                }
            }
            if (sb.length() > 0) {
                sb.insert(0, " > ");
            }
            sb.insert(0, desc);
            if (p instanceof java.awt.Window) {
                break;
            }
        }
        return sb.toString();
    }
}
