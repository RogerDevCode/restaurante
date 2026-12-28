package Vista;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.HierarchyEvent;
import java.awt.event.HierarchyListener;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JScrollBar;
import javax.swing.JScrollPane;
import javax.swing.JViewport;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.event.ChangeEvent;
import javax.swing.event.ChangeListener;
import javax.swing.plaf.basic.BasicScrollBarUI;

/**
 * Resalta la barra de scroll vertical cuando hay desborde de contenido y hace
 * un pulso breve al activarse, para que el operador note que hay más contenido.
 */
public final class ScrollDestacado {

    public static final String PROP_SCROLL_DESTACADO = "ui.scrollDestacado";
    public static final long COOLDOWN_POR_DEFECTO_MS = 1000L;
    public static final int MARGEN_HISTERESIS_PX = 1;
    public static final Color COLOR_NEUTRO = new Color(148, 163, 184);
    public static final Color COLOR_ATENCION = IconosSistema.TEAL_MARCA;
    public static final Color COLOR_PULSO = new Color(245, 158, 11);

    public enum Estado { NEUTRO, PULSANDO, DESTACADO }

    private ScrollDestacado() {
    }

    public static void instalar(JScrollPane scroll) {
        instalar(scroll, COOLDOWN_POR_DEFECTO_MS);
    }

    static void instalar(JScrollPane scroll, long cooldownMs) {
        if (scroll == null) {
            return;
        }
        JScrollBar barra = scroll.getVerticalScrollBar();
        JViewport vp = scroll.getViewport();
        if (barra == null || vp == null || barra.getOrientation() != JScrollBar.VERTICAL) {
            return;
        }
        Object existente = scroll.getClientProperty(PROP_SCROLL_DESTACADO);
        if (existente instanceof ScrollBarDestacadoUI uiExistente && uiExistente.instaladaEn(barra)) {
            return;
        }
        int ancho = barra.getPreferredSize().width;
        if (ancho <= 0) {
            ancho = 12;
        }
        ScrollBarDestacadoUI ui = new ScrollBarDestacadoUI(scroll, vp, ancho, cooldownMs);
        barra.setUI(ui);
        barra.setBorder(null);
        scroll.putClientProperty(PROP_SCROLL_DESTACADO, ui);
        ui.registrarListeners();
        SwingUtilities.invokeLater(ui::actualizarEstado);
    }

    public static Estado estado(JScrollPane scroll) {
        ScrollBarDestacadoUI ui = uiDe(scroll);
        return ui == null ? Estado.NEUTRO : ui.estadoActual();
    }

    public static boolean hayDesbordeVertical(JScrollPane scroll) {
        if (scroll == null) {
            return false;
        }
        JViewport vp = scroll.getViewport();
        if (vp == null) {
            return false;
        }
        int extent = vp.getExtentSize().height;
        int view = vp.getViewSize().height;
        return extent > 0 && view > extent;
    }

    static Color colorThumbActual(JScrollPane scroll) {
        ScrollBarDestacadoUI ui = uiDe(scroll);
        return ui == null ? COLOR_NEUTRO : ui.colorThumbActual();
    }

    static int vecesPulsado(JScrollPane scroll) {
        ScrollBarDestacadoUI ui = uiDe(scroll);
        return ui == null ? 0 : ui.vecesPulsado();
    }

    static boolean pulsoActivo(JScrollPane scroll) {
        ScrollBarDestacadoUI ui = uiDe(scroll);
        return ui != null && ui.pulsoActivo();
    }

    static JScrollBar barraDestacada(JScrollPane scroll) {
        return uiDe(scroll) == null ? null : scroll.getVerticalScrollBar();
    }

    private static ScrollBarDestacadoUI uiDe(JScrollPane scroll) {
        if (scroll == null) {
            return null;
        }
        JScrollBar barra = scroll.getVerticalScrollBar();
        if (barra == null) {
            return null;
        }
        return barra.getUI() instanceof ScrollBarDestacadoUI ui ? ui : null;
    }

    static final class ScrollBarDestacadoUI extends BasicScrollBarUI {

        private static final int TICKS_PULSO = 8;
        private static final int MS_TICK = 90;
        private static final Color COLOR_PISTA = new Color(226, 232, 240);

        private final JScrollPane scroll;
        private final JViewport viewport;
        private final int anchoBarra;
        private final long cooldownMs;

        private JScrollBar barra;
        private Estado estado = Estado.NEUTRO;
        private Timer timerPulso;
        private int tickPulso;
        private int vecesPulsado;
        private boolean huboPulso;
        private long ultimoPulsoNanos;

        private final ComponentAdapter viewportComponentListener = new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                actualizarEstado();
            }
        };
        private final ChangeListener viewportChangeListener = new ChangeListener() {
            @Override
            public void stateChanged(ChangeEvent e) {
                actualizarEstado();
            }
        };
        private final ComponentAdapter scrollComponentListener = new ComponentAdapter() {
            @Override
            public void componentShown(ComponentEvent e) {
                actualizarEstado();
            }

            @Override
            public void componentHidden(ComponentEvent e) {
                actualizarEstado();
            }

            @Override
            public void componentResized(ComponentEvent e) {
                actualizarEstado();
            }
        };
        private final HierarchyListener scrollHierarchyListener = new HierarchyListener() {
            @Override
            public void hierarchyChanged(HierarchyEvent e) {
                if ((e.getChangeFlags()
                        & (HierarchyEvent.SHOWING_CHANGED | HierarchyEvent.DISPLAYABILITY_CHANGED)) != 0) {
                    actualizarEstado();
                }
            }
        };

        ScrollBarDestacadoUI(JScrollPane scroll, JViewport viewport, int anchoBarra, long cooldownMs) {
            this.scroll = scroll;
            this.viewport = viewport;
            this.anchoBarra = anchoBarra;
            this.cooldownMs = Math.max(0L, cooldownMs);
        }

        @Override
        public void installUI(JComponent c) {
            super.installUI(c);
            this.barra = (JScrollBar) c;
        }

        @Override
        public void uninstallUI(JComponent c) {
            detenerTimer();
            quitarListeners();
            super.uninstallUI(c);
            this.barra = null;
        }

        void registrarListeners() {
            if (viewport != null) {
                viewport.addComponentListener(viewportComponentListener);
                viewport.addChangeListener(viewportChangeListener);
            }
            if (scroll != null) {
                scroll.addComponentListener(scrollComponentListener);
                scroll.addHierarchyListener(scrollHierarchyListener);
            }
        }

        void quitarListeners() {
            if (viewport != null) {
                viewport.removeComponentListener(viewportComponentListener);
                viewport.removeChangeListener(viewportChangeListener);
            }
            if (scroll != null) {
                scroll.removeComponentListener(scrollComponentListener);
                scroll.removeHierarchyListener(scrollHierarchyListener);
            }
        }

        boolean instaladaEn(JScrollBar barraActual) {
            return barra != null && barra == barraActual && barra.getUI() == this;
        }

        void actualizarEstado() {
            if (!SwingUtilities.isEventDispatchThread()) {
                SwingUtilities.invokeLater(this::actualizarEstado);
                return;
            }
            if (barra == null) {
                return;
            }
            boolean mostrando = scroll != null && scroll.isShowing();
            if (!mostrando) {
                detenerTimer();
                estado = Estado.NEUTRO;
                barra.repaint();
                return;
            }
            int margen = estado != Estado.NEUTRO ? 0 : MARGEN_HISTERESIS_PX;
            boolean desborde = hayDesbordeConMargen(margen);
            if (desborde) {
                if (estado == Estado.NEUTRO) {
                    if (cooldownCumplido()) {
                        iniciarPulso();
                    } else {
                        estado = Estado.DESTACADO;
                        barra.repaint();
                    }
                }
            } else if (estado != Estado.NEUTRO) {
                detenerTimer();
                estado = Estado.NEUTRO;
                barra.repaint();
            }
        }

        private boolean hayDesbordeConMargen(int margen) {
            if (viewport == null) {
                return false;
            }
            int extent = viewport.getExtentSize().height;
            int view = viewport.getViewSize().height;
            return extent > 0 && view > extent + margen;
        }

        private boolean cooldownCumplido() {
            if (!huboPulso) {
                return true;
            }
            return System.nanoTime() - ultimoPulsoNanos >= cooldownMs * 1_000_000L;
        }

        private void iniciarPulso() {
            detenerTimer();
            estado = Estado.PULSANDO;
            tickPulso = 0;
            vecesPulsado++;
            huboPulso = true;
            ultimoPulsoNanos = System.nanoTime();
            Timer t = new Timer(MS_TICK, e -> tickPulso());
            t.setRepeats(true);
            timerPulso = t;
            t.start();
            if (barra != null) {
                barra.repaint();
            }
        }

        private void tickPulso() {
            if (barra == null || !barra.isDisplayable()) {
                detenerTimer();
                estado = Estado.NEUTRO;
                return;
            }
            tickPulso++;
            if (tickPulso >= TICKS_PULSO) {
                detenerTimer();
                estado = Estado.DESTACADO;
                barra.repaint();
                return;
            }
            barra.repaint();
        }

        private void detenerTimer() {
            Timer t = timerPulso;
            timerPulso = null;
            if (t != null) {
                t.stop();
            }
        }

        boolean pulsoActivo() {
            Timer t = timerPulso;
            return t != null && t.isRunning();
        }

        Estado estadoActual() {
            return estado;
        }

        int vecesPulsado() {
            return vecesPulsado;
        }

        int anchoBarra() {
            return anchoBarra;
        }

        JButton botonIncremento() {
            return incrButton;
        }

        JButton botonDecremento() {
            return decrButton;
        }

        Rectangle thumbBoundsParaPruebas() {
            Rectangle r = getThumbBounds();
            return r == null ? null : new Rectangle(r);
        }

        Color colorThumbActual() {
            return switch (estado) {
                case DESTACADO -> COLOR_ATENCION;
                case PULSANDO -> (tickPulso % 2 == 0) ? COLOR_PULSO : COLOR_ATENCION;
                case NEUTRO -> COLOR_NEUTRO;
            };
        }

        @Override
        public Dimension getPreferredSize(JComponent c) {
            Dimension base = super.getPreferredSize(c);
            int alto = base != null ? base.height : 0;
            return new Dimension(anchoBarra, alto);
        }

        @Override
        protected JButton createDecreaseButton(int orientation) {
            return botonCero();
        }

        @Override
        protected JButton createIncreaseButton(int orientation) {
            return botonCero();
        }

        private static JButton botonCero() {
            JButton b = new JButton();
            b.setText(null);
            b.setPreferredSize(new Dimension(0, 0));
            b.setMinimumSize(new Dimension(0, 0));
            b.setMaximumSize(new Dimension(0, 0));
            b.setBorder(null);
            b.setContentAreaFilled(false);
            b.setFocusable(false);
            return b;
        }

        @Override
        protected void paintTrack(Graphics g, JComponent c, Rectangle trackBounds) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(COLOR_PISTA);
                int m = 1;
                int w = Math.max(0, trackBounds.width - 2 * m);
                g2.fillRoundRect(trackBounds.x + m, trackBounds.y, w, trackBounds.height, 6, 6);
            } finally {
                g2.dispose();
            }
        }

        @Override
        protected void paintThumb(Graphics g, JComponent c, Rectangle thumbBounds) {
            if (thumbBounds == null || thumbBounds.isEmpty()) {
                return;
            }
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                Color color = colorThumbActual();
                if (isDragging) {
                    color = color.darker();
                } else if (isThumbRollover()) {
                    color = color.brighter();
                }
                g2.setColor(color);
                int m = 1;
                int w = Math.max(0, thumbBounds.width - 2 * m);
                int h = Math.max(0, thumbBounds.height - 2 * m);
                g2.fillRoundRect(thumbBounds.x + m, thumbBounds.y + m, w, h, 6, 6);
            } finally {
                g2.dispose();
            }
        }
    }
}
