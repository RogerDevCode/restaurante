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
 * <p>Niveles admitidos: 100 % y 125 % (tope anti-solapes; quien necesite más
 * letra usa la escala de pantalla del sistema operativo). Se persiste por usuario/equipo en
 * {@link Preferences} y se aplica en las pantallas críticas de cobro y atención
 * dividida (Cobro y Split). Los componentes conservan su fuente base en una
 * propiedad cliente para que cambiar de nivel sea idempotente y no acumule
 * escalados.</p>
 */
public final class EscalaTexto {

    public static final int NIVEL_BASE = 100;
    public static final int NIVEL_GRANDE = 125;
    /** Nivel predeterminado al arrancar por primera vez: 125 % (letra grande, tope anti-solapes). */
    public static final int NIVEL_DEFECTO = NIVEL_GRANDE;
    private static final int[] NIVELES = {NIVEL_BASE, NIVEL_GRANDE};
    private static final String PREF_KEY = "escala_texto_pct";
    private static final String PROP_BASE_FONT = "escalaTexto.baseFont";
    private static final String PROP_BASE_ROW_HEIGHT = "escalaTexto.baseRowHeight";
    private static final String PROP_BASE_BORDER_FONT = "escalaTexto.baseBorderFont";
    private static final String PROP_BASE_RECT = "escalaTexto.baseRect";
    private static final String PROP_BASE_PREF = "escalaTexto.basePref";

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
        return nivelActual < NIVEL_GRANDE;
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
        if (jc != null) {
            escalarBordeTitulado(jc);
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

    private static void escalarBordeTitulado(JComponent jc) {
        javax.swing.border.TitledBorder tb = buscarTitledBorder(jc.getBorder());
        if (tb == null) {
            return;
        }
        Font base = null;
        Object guardada = jc.getClientProperty(PROP_BASE_BORDER_FONT);
        if (guardada instanceof Font f) {
            base = f;
        }
        if (base == null) {
            Font actual = tb.getTitleFont();
            if (actual == null) {
                actual = javax.swing.UIManager.getFont("TitledBorder.font");
            }
            if (actual != null) {
                base = actual;
                jc.putClientProperty(PROP_BASE_BORDER_FONT, base);
            }
        }
        if (base != null) {
            tb.setTitleFont(base.deriveFont(Math.max(1f, base.getSize2D() * factor())));
        }
    }

    private static javax.swing.border.TitledBorder buscarTitledBorder(javax.swing.border.Border border) {
        if (border instanceof javax.swing.border.TitledBorder tb) {
            return tb;
        }
        if (border instanceof javax.swing.border.CompoundBorder cb) {
            javax.swing.border.TitledBorder ext = buscarTitledBorder(cb.getOutsideBorder());
            return ext != null ? ext : buscarTitledBorder(cb.getInsideBorder());
        }
        return null;
    }

    /**
     * Ajusta el tamaño de un diálogo/ventana escalado al nivel actual sin exceder
     * el área disponible de la pantalla (margen de 16 px).
     */
    public static void ajustarTamanoVentana(java.awt.Window ventana, int anchoBase, int altoBase,
            int minAnchoBase, int minAltoBase) {
        if (ventana == null) {
            return;
        }
        java.awt.Dimension pantalla = java.awt.Toolkit.getDefaultToolkit().getScreenSize();
        int maxAncho = Math.max(480, pantalla.width - 16);
        int maxAlto = Math.max(360, pantalla.height - 40);
        int ancho = Math.min(maxAncho, Math.max(anchoBase, tamano(anchoBase)));
        int alto = Math.min(maxAlto, Math.max(altoBase, tamano(altoBase)));
        int minAncho = Math.min(ancho, Math.max(320, minAnchoBase));
        int minAlto = Math.min(alto, Math.max(240, minAltoBase));
        ventana.setMinimumSize(new java.awt.Dimension(minAncho, minAlto));
        ventana.setSize(ancho, alto);
    }

    /**
     * Aplica la escala de texto actual a toda la ventana, ajusta su tamaño acotado a la
     * pantalla y la suscribe a futuros cambios de {@code A−/A+} (desuscribiendo al cerrarse).
     */
    public static void vincularVentana(java.awt.Window ventana, int anchoBase, int altoBase,
            int minAnchoBase, int minAltoBase) {
        if (ventana == null) {
            return;
        }
        Runnable actualizar = () -> {
            aplicar(ventana);
            if (ventana instanceof Container contenedor) {
                AjusteTextoUi.reajustarBotonesMarcados(contenedor, java.util.Set.of());
            }
            ajustarTamanoVentana(ventana, anchoBase, altoBase, minAnchoBase, minAltoBase);
            ventana.revalidate();
            ventana.repaint();
        };
        actualizar.run();
        addListener(actualizar);
        ventana.addWindowListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowClosed(java.awt.event.WindowEvent e) {
                removeListener(actualizar);
            }
        });
    }

    /**
     * Escala de forma idempotente las coordenadas y tamaños de un panel que usa
     * {@code AbsoluteLayout} o {@code null} layout. Preserva los rectángulos base
     * (100 %) en client properties para que subir/bajar entre 100 % / 125 %
     * nunca acumule errores ni produzca solapamientos entre hermanos.
     */
    @SuppressWarnings("unchecked")
    public static void escalarContenedorCoordenadas(Container contenedor) {
        if (contenedor == null) {
            return;
        }
        java.awt.LayoutManager lm = contenedor.getLayout();
        if (lm instanceof org.netbeans.lib.awtextra.AbsoluteLayout al) {
            try {
                java.lang.reflect.Field f = org.netbeans.lib.awtextra.AbsoluteLayout.class.getDeclaredField("constraints");
                f.setAccessible(true);
                java.util.Map<Component, org.netbeans.lib.awtextra.AbsoluteConstraints> mapa =
                        (java.util.Map<Component, org.netbeans.lib.awtextra.AbsoluteConstraints>) f.get(al);
                if (mapa != null) {
                    int maxX = 0;
                    int maxY = 0;
                    for (Component hijo : contenedor.getComponents()) {
                        if (!(hijo instanceof JComponent jc)) {
                            continue;
                        }
                        int[] base = (int[]) jc.getClientProperty(PROP_BASE_RECT);
                        if (base == null) {
                            org.netbeans.lib.awtextra.AbsoluteConstraints ac = mapa.get(hijo);
                            if (ac == null) {
                                continue;
                            }
                            base = new int[]{ac.x, ac.y, ac.width, ac.height};
                            jc.putClientProperty(PROP_BASE_RECT, base);
                        }
                        int nx = tamano(base[0]);
                        int ny = tamano(base[1]);
                        int nw = base[2] > 0 ? tamano(base[2]) : base[2];
                        int nh = base[3] > 0 ? tamano(base[3]) : base[3];
                        al.addLayoutComponent(hijo, new org.netbeans.lib.awtextra.AbsoluteConstraints(nx, ny, nw, nh));
                        int effW = nw > 0 ? nw : Math.max(0, hijo.getPreferredSize().width);
                        int effH = nh > 0 ? nh : Math.max(0, hijo.getPreferredSize().height);
                        maxX = Math.max(maxX, nx + effW);
                        maxY = Math.max(maxY, ny + effH);
                    }
                    escalarPreferredSizeContenedor(contenedor, maxX + 12, maxY + 12);
                }
            } catch (ReflectiveOperationException ignored) {
                // Si el entorno restringe reflexión, el contenedor conserva su layout original.
            }
        } else if (lm == null) {
            int maxX = 0;
            int maxY = 0;
            for (Component hijo : contenedor.getComponents()) {
                if (!(hijo instanceof JComponent jc)) {
                    continue;
                }
                int[] base = (int[]) jc.getClientProperty(PROP_BASE_RECT);
                if (base == null) {
                    java.awt.Rectangle r = hijo.getBounds();
                    if (r.width <= 0 && r.height <= 0) {
                        continue;
                    }
                    base = new int[]{r.x, r.y, r.width, r.height};
                    jc.putClientProperty(PROP_BASE_RECT, base);
                }
                int nx = tamano(base[0]);
                int ny = tamano(base[1]);
                int nw = tamano(base[2]);
                int nh = tamano(base[3]);
                hijo.setBounds(nx, ny, nw, nh);
                maxX = Math.max(maxX, nx + nw);
                maxY = Math.max(maxY, ny + nh);
            }
            if (maxX > 0 && maxY > 0) {
                escalarPreferredSizeContenedor(contenedor, maxX + 12, maxY + 12);
            }
        }
        contenedor.revalidate();
        contenedor.repaint();
    }

    private static void escalarPreferredSizeContenedor(Container contenedor, int minW, int minH) {
        if (!(contenedor instanceof JComponent jc)) {
            return;
        }
        java.awt.Dimension basePref = (java.awt.Dimension) jc.getClientProperty(PROP_BASE_PREF);
        if (basePref == null && jc.isPreferredSizeSet()) {
            basePref = new java.awt.Dimension(jc.getPreferredSize());
            jc.putClientProperty(PROP_BASE_PREF, basePref);
        }
        int w = basePref != null ? Math.max(minW, tamano(basePref.width)) : minW;
        int h = basePref != null ? Math.max(minH, tamano(basePref.height)) : minH;
        jc.setPreferredSize(new java.awt.Dimension(w, h));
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
        return NIVEL_GRANDE;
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
            String valor = Preferences.userNodeForPackage(EscalaTexto.class)
                    .get(PREF_KEY, String.valueOf(NIVEL_DEFECTO));
            return normalizar(Integer.parseInt(valor.trim()));
        } catch (RuntimeException ex) {
            return NIVEL_DEFECTO;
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
