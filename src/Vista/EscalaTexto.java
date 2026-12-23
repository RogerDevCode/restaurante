package Vista;

import java.awt.Component;
import java.awt.Container;
import java.awt.Font;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.prefs.Preferences;
import javax.swing.JComponent;
import javax.swing.JTable;
import javax.swing.SwingUtilities;

/**
 * Preferencia global de tamaño de texto para operadores con vista cansada.
 *
 * <p>Niveles admitidos: 100 %, 125 % y 150 %. Se persiste por usuario/equipo en
 * {@link Preferences} y se aplica en las pantallas críticas de cobro y atención
 * dividida (Cobro y Split). Los componentes conservan su fuente base en una
 * propiedad cliente para que cambiar de nivel sea idempotente y no acumule
 * escalados.</p>
 */
public final class EscalaTexto {

    public static final int NIVEL_BASE = 100;
    public static final int NIVEL_GRANDE = 125;
    public static final int NIVEL_MUY_GRANDE = 150;
    private static final int[] NIVELES = {NIVEL_BASE, NIVEL_GRANDE, NIVEL_MUY_GRANDE};
    private static final String PREF_KEY = "escala_texto_pct";
    private static final String PROP_BASE_FONT = "escalaTexto.baseFont";
    private static final String PROP_BASE_ROW_HEIGHT = "escalaTexto.baseRowHeight";

    private static volatile int nivelActual = cargarPreferencia();
    private static final List<WeakReference<Runnable>> listeners = new CopyOnWriteArrayList<>();

    private EscalaTexto() {
    }

    public static int nivel() {
        return nivelActual;
    }

    public static float factor() {
        return nivelActual / 100f;
    }

    public static String etiquetaNivel() {
        return nivelActual + "%";
    }

    /** Escala una medida base (alto, ancho, tamaño de fuente para HTML/pintado). */
    public static int tamano(int base) {
        return Math.max(1, (int) Math.round(base * factor()));
    }

    public static boolean puedeSubir() {
        return nivelActual < NIVEL_MUY_GRANDE;
    }

    public static boolean puedeBajar() {
        return nivelActual > NIVEL_BASE;
    }

    public static void subir() {
        fijarNivel(siguienteNivel(nivelActual));
    }

    public static void bajar() {
        fijarNivel(anteriorNivel(nivelActual));
    }

    public static void fijarNivel(int nivel) {
        int normalizado = normalizar(nivel);
        boolean cambio = normalizado != nivelActual;
        nivelActual = normalizado;
        persistirPreferencia(normalizado);
        if (cambio) {
            notificarListeners();
        }
    }

    /** Solo para pruebas: cambia el nivel en memoria sin tocar las preferencias del usuario. */
    public static void fijarNivelParaPruebas(int nivel) {
        int normalizado = normalizar(nivel);
        boolean cambio = normalizado != nivelActual;
        nivelActual = normalizado;
        if (cambio) {
            notificarListeners();
        }
    }

    public static void addListener(Runnable listener) {
        if (listener == null) {
            return;
        }
        for (WeakReference<Runnable> ref : listeners) {
            if (ref.get() == listener) {
                return;
            }
        }
        listeners.add(new WeakReference<>(listener));
    }

    public static void removeListener(Runnable listener) {
        if (listener == null) {
            return;
        }
        listeners.removeIf(ref -> {
            Runnable actual = ref.get();
            return actual == null || actual == listener;
        });
    }

    /**
     * Aplica el nivel actual a la fuente de todos los componentes bajo {@code raiz}
     * y ajusta la altura de fila de las tablas. Idempotente.
     */
    public static void aplicar(Component raiz) {
        if (raiz == null) {
            return;
        }
        aplicarComponente(raiz);
        if (raiz instanceof Container contenedor) {
            for (Component hijo : contenedor.getComponents()) {
                aplicar(hijo);
            }
        }
    }

    private static void aplicarComponente(Component componente) {
        Font base = null;
        JComponent jc = componente instanceof JComponent j ? j : null;
        if (jc != null) {
            Object guardada = jc.getClientProperty(PROP_BASE_FONT);
            if (guardada instanceof Font f) {
                base = f;
            }
        }
        if (base == null) {
            Font actual = componente.getFont();
            if (actual != null && jc != null) {
                base = actual;
                jc.putClientProperty(PROP_BASE_FONT, base);
            }
        }
        if (base != null) {
            float nuevoTamano = Math.max(1f, base.getSize2D() * factor());
            componente.setFont(base.deriveFont(nuevoTamano));
        }
        if (componente instanceof JTable tabla) {
            Object baseFila = tabla.getClientProperty(PROP_BASE_ROW_HEIGHT);
            if (!(baseFila instanceof Integer)) {
                baseFila = tabla.getRowHeight();
                tabla.putClientProperty(PROP_BASE_ROW_HEIGHT, baseFila);
            }
            int alturaBase = (Integer) baseFila;
            tabla.setRowHeight(Math.max(alturaBase, tamano(alturaBase)));
            if (tabla.getTableHeader() != null) {
                aplicar(tabla.getTableHeader());
            }
        }
    }

    private static void notificarListeners() {
        Runnable tarea = () -> {
            List<WeakReference<Runnable>> copia = new ArrayList<>(listeners);
            for (WeakReference<Runnable> ref : copia) {
                Runnable listener = ref.get();
                if (listener == null) {
                    listeners.remove(ref);
                    continue;
                }
                try {
                    listener.run();
                } catch (RuntimeException ignored) {
                    // Un listener de una ventana ya cerrada no debe impedir el resto.
                }
            }
        };
        if (SwingUtilities.isEventDispatchThread()) {
            tarea.run();
        } else {
            SwingUtilities.invokeLater(tarea);
        }
    }

    private static int normalizar(int nivel) {
        int mejor = NIVELES[0];
        int menorDistancia = Integer.MAX_VALUE;
        for (int candidato : NIVELES) {
            int distancia = Math.abs(candidato - nivel);
            if (distancia < menorDistancia) {
                menorDistancia = distancia;
                mejor = candidato;
            }
        }
        return mejor;
    }

    private static int siguienteNivel(int actual) {
        for (int nivel : NIVELES) {
            if (nivel > actual) {
                return nivel;
            }
        }
        return NIVEL_MUY_GRANDE;
    }

    private static int anteriorNivel(int actual) {
        int resultado = NIVEL_BASE;
        for (int nivel : NIVELES) {
            if (nivel < actual) {
                resultado = nivel;
            }
        }
        return resultado;
    }

    private static int cargarPreferencia() {
        try {
            String valor = Preferences.userNodeForPackage(EscalaTexto.class).get(PREF_KEY, "100");
            return normalizar(Integer.parseInt(valor.trim()));
        } catch (RuntimeException ex) {
            return NIVEL_BASE;
        }
    }

    private static void persistirPreferencia(int nivel) {
        try {
            Preferences.userNodeForPackage(EscalaTexto.class).put(PREF_KEY, String.valueOf(nivel));
        } catch (RuntimeException ignored) {
            // Si el sistema no permite preferencias, el nivel sigue activo en memoria.
        }
    }
}
