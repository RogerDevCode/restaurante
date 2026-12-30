package Vista;

import java.awt.Component;
import java.awt.Container;
import java.awt.LayoutManager;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;
import javax.swing.JLayeredPane;
import javax.swing.JViewport;
import javax.swing.OverlayLayout;
import javax.swing.SwingUtilities;

/**
 * Validador de layout adaptado de la propuesta SwingLayoutValidator al proyecto
 * (Java 21, Maven, JUnit 5, sin AssertJ-Swing): mismo contrato publico
 * (validate en EDT, reglas intercambiables por contenedor, exclusiones), con la
 * semantica ya probada en DetectorSolapesUi:
 * <ul>
 *   <li>CLIPPING: medicion real con FontMetrics/layoutCompoundLabel y spans de
 *       View (ReglaTextoTruncado/ReglaRecorteVertical), no solo preferredSize:
 *       en este proyecto hay setPreferredSize manuales, HTML en labels y un
 *       doble conteo historico de insets+margen que preferredSize no ve.</li>
 *   <li>OVERLAP/OUT_OF_BOUNDS delegan en ReglaSolape/ReglaFueraDePadre, que ya
 *       recortan por JViewport/ventana y conocen el caso "vista de scroll con
 *       layout null inalcanzable por scroll".</li>
 *   <li>El ignoreFilter por defecto excluye internos del LAF (paquete .plaf.)
 *       e invisibles, pero conserva hijos que exceden a su padre aunque ya no
 *       esten showing por clipping (defecto real cazado en Task 1).</li>
 * </ul>
 * Vive en los tests junto a DetectorSolapesUi: es una herramienta de gate CI,
 * no codigo de produccion (la app no lo carga en runtime).
 */
public final class SwingLayoutValidator {

    public enum IssueType {
        OVERLAP,
        CLIPPING_PREFERRED_SIZE,
        OUT_OF_PARENT_BOUNDS
    }

    public record LayoutIssue(
            IssueType type,
            String componentId,
            String parentId,
            Rectangle bounds,
            String details
    ) {
        @Override
        public String toString() {
            return String.format("[%s] %s (en %s) %s -> %s",
                    type, componentId, parentId, bounds, details);
        }
    }

    @FunctionalInterface
    public interface LayoutRule {
        List<LayoutIssue> check(Container container, List<Component> visibleChildren);
    }

    private final List<LayoutRule> rules;
    private final Predicate<Component> ignoreFilter;

    public SwingLayoutValidator(List<LayoutRule> rules, Predicate<Component> ignoreFilter) {
        this.rules = List.copyOf(Objects.requireNonNull(rules, "rules no puede ser null"));
        this.ignoreFilter = Objects.requireNonNull(ignoreFilter, "ignoreFilter no puede ser null");
    }

    public static SwingLayoutValidator defaultValidator() {
        return new SwingLayoutValidator(
                List.of(
                        new OverlapRule(Set.of(JLayeredPane.class)),
                        new PreferredSizeClippingRule(),
                        new ParentBoundsRule(Set.of(JViewport.class))
                ),
                comp -> !comp.isVisible()
                        || comp.getClass().getPackageName().contains(".plaf.")
                        || (!comp.isShowing() && !excedePadre(comp))
        );
    }

    public List<LayoutIssue> validate(Container root) {
        Objects.requireNonNull(root, "root no puede ser null");
        if (!SwingUtilities.isEventDispatchThread()) {
            throw new IllegalStateException(
                    "SwingLayoutValidator.validate() debe ejecutarse en el EDT.");
        }
        List<LayoutIssue> issues = new ArrayList<>();
        traverse(root, issues);
        return Collections.unmodifiableList(issues);
    }

    private void traverse(Container container, List<LayoutIssue> accumulator) {
        if (ignoreFilter.test(container)) {
            return;
        }
        Component[] rawChildren = container.getComponents();
        List<Component> visibleChildren = new ArrayList<>(rawChildren.length);

        for (Component child : rawChildren) {
            if (!ignoreFilter.test(child)) {
                visibleChildren.add(child);
            }
        }

        for (LayoutRule rule : rules) {
            accumulator.addAll(rule.check(container, visibleChildren));
        }

        for (Component child : visibleChildren) {
            if (child instanceof Container childContainer) {
                traverse(childContainer, accumulator);
            }
        }
    }

    static String describe(Component c) {
        String name = c.getName();
        String type = c.getClass().getSimpleName();
        if (type.isEmpty()) {
            type = c.getClass().getName();
        }
        return (name != null && !name.isBlank()) ? type + "#" + name : type;
    }

    private static boolean excedePadre(Component c) {
        Container p = c.getParent();
        return p != null && (c.getX() < 0 || c.getY() < 0
                || c.getX() + c.getWidth() > p.getWidth() + 1
                || c.getY() + c.getHeight() > p.getHeight() + 1);
    }

    private static LayoutIssue mapear(DetectorSolapesUi.Hallazgo h, Container padre, IssueType tipo) {
        Component c = h.a();
        return new LayoutIssue(tipo, describe(c), describe(padre),
                new Rectangle(c.getBounds()), h.descripcion());
    }

    // --- Regla 1: Solapamientos entre hermanos (delega en ReglaSolape) ---
    public static final class OverlapRule implements LayoutRule {
        private final Set<Class<? extends Container>> excludedContainers;

        public OverlapRule(Set<Class<? extends Container>> excludedContainers) {
            this.excludedContainers = Set.copyOf(excludedContainers);
        }

        @Override
        public List<LayoutIssue> check(Container container, List<Component> children) {
            if (isExcluded(container) || children.size() < 2) {
                return List.of();
            }
            return new ReglaSolape().verificar(children, container).stream()
                    .map(h -> mapear(h, container, IssueType.OVERLAP))
                    .toList();
        }

        private boolean isExcluded(Container container) {
            LayoutManager lm = container.getLayout();
            if (lm instanceof OverlayLayout) {
                return true;
            }
            return excludedContainers.stream().anyMatch(cls -> cls.isInstance(container));
        }
    }

    // --- Regla 2: Recorte en controles de texto (adaptada: FontMetrics real) ---
    public static final class PreferredSizeClippingRule implements LayoutRule {
        @Override
        public List<LayoutIssue> check(Container container, List<Component> children) {
            List<LayoutIssue> issues = new ArrayList<>();
            for (var delegada : List.of(new ReglaTextoTruncado(), new ReglaRecorteVertical())) {
                for (Component child : children) {
                    // Las reglas del proyecto operan por componente; se invocan por hijo.
                    issues.addAll(delegada.verificar(List.of(child), container).stream()
                            .map(h -> mapear(h, container, IssueType.CLIPPING_PREFERRED_SIZE))
                            .toList());
                }
            }
            return issues;
        }
    }

    // --- Regla 3: Desbordamiento fuera de los límites del padre (delega en ReglaFueraDePadre) ---
    public static final class ParentBoundsRule implements LayoutRule {
        private final Set<Class<? extends Container>> excludedParents;

        public ParentBoundsRule(Set<Class<? extends Container>> excludedParents) {
            this.excludedParents = Set.copyOf(excludedParents);
        }

        @Override
        public List<LayoutIssue> check(Container container, List<Component> children) {
            if (excludedParents.stream().anyMatch(cls -> cls.isInstance(container))) {
                return List.of();
            }
            return new ReglaFueraDePadre().verificar(children, container).stream()
                    .map(h -> mapear(h, container, IssueType.OUT_OF_PARENT_BOUNDS))
                    .toList();
        }
    }
}
