package Vista;

import java.awt.Component;
import java.awt.Container;
import java.awt.Window;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import javax.swing.AbstractButton;
import javax.swing.JLabel;
import javax.swing.JScrollPane;
import javax.swing.JViewport;
import javax.swing.SwingUtilities;
import javax.swing.text.JTextComponent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

/**
 * Base común para tests de UI Swing que corren en la suite Maven por defecto (sin BD).
 *
 * <p>Convención (paso 1.3 del plan de cobertura): los tests de lógica de componentes pueden correr
 * headless (<code>-Djava.awt.headless=true</code>); todo test que instancie <code>JFrame</code>/<code>JDialog</code>
 * o use <code>Robot</code> debe ejecutarse con display real o bajo <code>xvfb-run -a</code> y nunca en modo headless.
 * Los diálogos modales se prueban sin <code>setVisible(true)</code> (bloquearía el hilo de test):
 * se construyen, se inspeccionan y se cierran por sus acciones (botón/ESC) en el EDT.</p>
 *
 * <p>Disciplina de hilos (auditoría EDT): todo acceso a componentes ocurre en el EDT vía
 * {@link #enEdt}; las esperas son por condición con timeout desde el hilo de test —nunca
 * <code>Thread.sleep</code> sobre el EDT ni pausas fijas como sincronización de UI— y
 * {@link AfterEach} dispone siempre las ventanas registradas.</p>
 */
public abstract class UiTestBase {

    private final List<Window> ventanas = new ArrayList<>();

    @BeforeEach
    void prepararUiBase() {
        EscalaTexto.fijarNivelParaPruebas(100);
        assertThat(SwingUtilities.isEventDispatchThread())
                .as("los tests de UI arrancan fuera del EDT; todo acceso va por enEdt(...)")
                .isFalse();
    }

    @AfterEach
    void liberarUiBase() throws Exception {
        List<Window> copia = new ArrayList<>(ventanas);
        enEdt(() -> {
            for (int i = copia.size() - 1; i >= 0; i--) {
                copia.get(i).dispose();
            }
        });
        assertThat(esperarCondicion(() -> copia.stream().noneMatch(Window::isDisplayable), Duration.ofSeconds(5)))
                .as("todas las ventanas del test quedaron dispuestas")
                .isTrue();
        ventanas.clear();
    }

    /** Registra una ventana para disponerla siempre en {@link AfterEach}. */
    protected <T extends Window> T registrar(T ventana) {
        ventanas.add(ventana);
        return ventana;
    }

    /** Ejecuta en el EDT y devuelve el resultado, desempaquetando la causa real si falla. */
    protected <T> T enEdt(Callable<T> tarea) throws Exception {
        if (SwingUtilities.isEventDispatchThread()) {
            return tarea.call();
        }
        try {
            Object[] resultado = new Object[1];
            Throwable[] fallo = new Throwable[1];
            SwingUtilities.invokeAndWait(() -> {
                try {
                    resultado[0] = tarea.call();
                } catch (Throwable t) {
                    fallo[0] = t;
                }
            });
            if (fallo[0] instanceof Exception excepcion) {
                throw excepcion;
            }
            if (fallo[0] instanceof Error error) {
                throw error;
            }
            if (fallo[0] != null) {
                throw new AssertionError(fallo[0]);
            }
            @SuppressWarnings("unchecked")
            T valor = (T) resultado[0];
            return valor;
        } catch (java.lang.reflect.InvocationTargetException e) {
            throw e.getCause() instanceof Exception excepcion ? excepcion : e;
        }
    }

    /** Como {@link #enEdt(Callable)} pero con nombre propio: evita ambigüedad de sobrecarga en lambdas con valor devuelto. */
    protected <T> T ejecutarEnEdt(Callable<T> tarea) throws Exception {
        return enEdt(tarea);
    }

    protected void enEdt(Runnable tarea) throws Exception {
        if (SwingUtilities.isEventDispatchThread()) {
            tarea.run();
        } else {
            SwingUtilities.invokeAndWait(tarea);
        }
    }

    /**
     * Espera por condición (evaluada en el EDT) hasta el timeout, pausando el hilo de test
     * con un latch —sin <code>Thread.sleep</code>—; devuelve si la condición se cumplió.
     */
    protected boolean esperarCondicion(BooleanSupplier condicion, Duration timeout) throws Exception {
        long limite = System.nanoTime() + timeout.toNanos();
        CountDownLatch pausa = new CountDownLatch(1);
        while (true) {
            if (enEdt(condicion::getAsBoolean)) {
                return true;
            }
            if (System.nanoTime() >= limite) {
                return false;
            }
            pausa.await(25, TimeUnit.MILLISECONDS);
        }
    }

    protected void esperarCondicionOfallar(BooleanSupplier condicion, Duration timeout, String descripcion) throws Exception {
        if (!esperarCondicion(condicion, timeout)) {
            fail("Condición no cumplida en " + timeout + ": " + descripcion);
        }
    }

    /** Todos los componentes bajo <code>raiz</code> (incluida la raíz) que cumplen el predicado, en orden de recorrido. */
    protected List<Component> buscarTodos(Container raiz, Predicate<Component> predicado) {
        List<Component> salida = new ArrayList<>();
        buscarRecursivo(raiz, predicado, salida);
        return salida;
    }

    private void buscarRecursivo(Component actual, Predicate<Component> predicado, List<Component> salida) {
        if (predicado.test(actual)) {
            salida.add(actual);
        }
        if (actual instanceof Container contenedor) {
            for (Component hijo : contenedor.getComponents()) {
                buscarRecursivo(hijo, predicado, salida);
            }
        }
    }

    @SuppressWarnings("unchecked")
    protected <T extends Component> Optional<T> buscarPorNombre(Container raiz, Class<T> tipo, String nombre) {
        return buscarTodos(raiz, c -> tipo.isInstance(c) && nombre.equals(c.getName()))
                .stream().map(c -> (T) c).findFirst();
    }

    protected <T extends Component> T exigirPorNombre(Container raiz, Class<T> tipo, String nombre) {
        return buscarPorNombre(raiz, tipo, nombre)
                .orElseThrow(() -> new AssertionError("Sin componente " + tipo.getSimpleName() + " con name=" + nombre));
    }

    /** Busca por texto visible exacto en etiquetas, botones o campos de texto. */
    protected <T extends Component> Optional<T> buscarPorTexto(Container raiz, Class<T> tipo, String texto) {
        return buscarTodos(raiz, c -> tipo.isInstance(c) && texto.equals(textoDe(c)))
                .stream().map(c -> {
                    @SuppressWarnings("unchecked")
                    T valor = (T) c;
                    return valor;
                }).findFirst();
    }

    protected <T extends Component> T exigirPorTexto(Container raiz, Class<T> tipo, String texto) {
        return buscarPorTexto(raiz, tipo, texto)
                .orElseThrow(() -> new AssertionError("Sin componente " + tipo.getSimpleName() + " con texto=" + texto));
    }

    protected javax.swing.JButton exigirBotonPorTexto(Container raiz, String texto) {
        return exigirPorTexto(raiz, javax.swing.JButton.class, texto);
    }

    private static String textoDe(Component componente) {
        if (componente instanceof JLabel etiqueta) {
            return etiqueta.getText();
        }
        if (componente instanceof AbstractButton boton) {
            return boton.getText();
        }
        if (componente instanceof JTextComponent campo) {
            return campo.getText();
        }
        return null;
    }

    /**
     * Layout dual (1024x600 y 1366x711): redimensiona en el EDT, valida el layout,
     * espera por condición a que ningún componente se salga de su padre (fuera de viewports con scroll).
     */
    protected void verificarLayoutSinRecortes(Window ventana, int ancho, int alto) throws Exception {
        enEdt(() -> {
            ventana.setSize(ancho, alto);
            ventana.invalidate();
            ventana.validate();
        });
        if (!esperarCondicion(() -> sinRecortes(ventana), Duration.ofSeconds(2))) {
            String detalle = ejecutarEnEdt(() -> primerRecorte(ventana));
            fail("Condición no cumplida: sin componentes recortados a " + ancho + "x" + alto
                    + (detalle != null ? " -> " + detalle : ""));
        }
    }

    private String primerRecorte(Container raiz) {
        for (Component hijo : raiz.getComponents()) {
            if (!hijo.isVisible() || hijo instanceof JViewport) {
                continue;
            }
            if (hijo.getX() < 0 || hijo.getY() < 0
                    || hijo.getX() + hijo.getWidth() > raiz.getWidth() + 1
                    || hijo.getY() + hijo.getHeight() > raiz.getHeight() + 1) {
                return hijo.getClass().getSimpleName() + "[name=" + hijo.getName()
                        + ", bounds=" + hijo.getBounds() + "] fuera de "
                        + raiz.getClass().getSimpleName() + "[size=" + raiz.getWidth() + "x" + raiz.getHeight() + "]";
            }
            if (hijo instanceof JScrollPane) {
                continue;
            }
            if (hijo instanceof Container contenedor) {
                String recorte = primerRecorte(contenedor);
                if (recorte != null) {
                    return recorte;
                }
            }
        }
        return null;
    }

    private boolean sinRecortes(Container raiz) {
        for (Component hijo : raiz.getComponents()) {
            if (!hijo.isVisible()) {
                continue;
            }
            if (hijo instanceof JViewport) {
                continue;
            }
            if (hijo.getX() < 0 || hijo.getY() < 0
                    || hijo.getX() + hijo.getWidth() > raiz.getWidth() + 1
                    || hijo.getY() + hijo.getHeight() > raiz.getHeight() + 1) {
                return false;
            }
            if (hijo instanceof JScrollPane) {
                continue;
            }
            if (hijo instanceof Container contenedor && !sinRecortes(contenedor)) {
                return false;
            }
        }
        return true;
    }
}
