package Vista;

import java.awt.Component;
import java.awt.Container;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JComponent;
import javax.swing.SwingUtilities;
import javax.swing.plaf.basic.BasicHTML;

/**
 * Fachada del validador de layout: recolecta los componentes visibles en el EDT
 * y aplica el registro de reglas {@link LayoutRule} (fuera-de-padre, texto
 * truncado por FontMetrics, recorte vertical y solape). Las reglas son
 * intercambiables y extensibles sin tocar esta clase; la sobrecarga
 * {@link #analizar(Container, List)} permite conjuntos a medida en tests.
 * Geometry and text clipping checks for visible Swing components. Call from the EDT.
 */
final class DetectorSolapesUi {

    static final String PROP_TRUNCADO_INTENCIONAL = AjusteTextoUi.PROP_TRUNCADO_INTENCIONAL;

    enum Tipo { SOLAPE, FUERA_DE_PADRE, TEXTO_TRUNCADO, RECORTE_VERTICAL, SEPARACION_INSUFICIENTE, TAMANO_MINIMO }

    record Hallazgo(Tipo tipo, String descripcion, Component a, Component b, int area) {}

    static final List<LayoutRule> REGLAS = List.of(
            new ReglaFueraDePadre(),
            new ReglaTextoTruncado(),
            new ReglaRecorteVertical(),
            new ReglaSolape());

    /** Reglas paranoicas (separacion/tamano minimo): solo las exige la matriz con baseline decreciente. */
    static final List<LayoutRule> REGLAS_PARANOICAS = List.of(
            new ReglaSeparacionMinima(),
            new ReglaTamanoMinimoAccionable(),
            new ReglaComboIconoParanoica(),
            new ReglaRecorteVerticalParanoica());

    static List<Hallazgo> analizarCompleto(Container raiz) {
        List<LayoutRule> todas = new ArrayList<>(REGLAS);
        todas.addAll(REGLAS_PARANOICAS);
        return analizar(raiz, todas);
    }

    private DetectorSolapesUi() {}

    static List<Hallazgo> analizar(Container raiz) {
        return analizar(raiz, REGLAS);
    }

    static List<Hallazgo> analizar(Container raiz, List<LayoutRule> reglas) {
        if (!SwingUtilities.isEventDispatchThread()) {
            throw new IllegalStateException("DetectorSolapesUi debe ejecutarse en el EDT");
        }
        List<Component> componentes = new ArrayList<>();
        recolectar(raiz, componentes);
        List<Hallazgo> hallazgos = new ArrayList<>();
        for (LayoutRule regla : reglas) {
            hallazgos.addAll(regla.verificar(componentes, raiz));
        }
        return List.copyOf(hallazgos);
    }

    static String informe(List<Hallazgo> hallazgos) {
        return hallazgos.stream()
                .map(h -> h.tipo() + ": " + h.descripcion())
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

    static boolean esHtml(Component c) {
        return c instanceof JComponent jc
                && jc.getClientProperty(BasicHTML.propertyKey) != null;
    }

    static String ruta(Component c) {
        List<String> partes = new ArrayList<>();
        for (Component actual = c; actual != null; actual = actual.getParent()) {
            String nombre = actual.getName();
            partes.add(0, actual.getClass().getSimpleName() + (nombre == null ? "" : "[" + nombre + "]"));
        }
        return String.join("/", partes);
    }
}
