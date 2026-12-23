package Vista;

import Servicio.PlanPagosCobro.Metodo;

import javax.swing.JButton;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;
import java.util.Objects;

/**
 * Tile de método de pago para el diálogo de cobro: fondo pastel, icono vectorial
 * grande arriba, etiqueta y subtítulo centrados abajo, y distintivo con la tecla F*.
 *
 * <p>Es un {@link JButton} (mismos nombres de componente, foco y acciones que los
 * botones anteriores), pero su pintado no depende del look-and-feel ni de la fuente
 * emoji del sistema operativo.{@code getText()} conserva la etiqueta plana del método.</p>
 */
public final class BotonMetodoPago extends JButton {

    private static final Color COLOR_TEXTO = new Color(44, 62, 80);
    private static final Color COLOR_SUBTITULO = IconosSistema.SUBTITULO_OSCURO;
    private static final Color BORDE_ACTIVO = new Color(178, 132, 8);

    private final Metodo metodo;
    private final Color primario;
    private final IconoMetodoPago icono;
    private final String subtitulo;
    private final String teclaTexto;

    private boolean metodoActivo;

    public BotonMetodoPago(Metodo metodo, String etiqueta, String subtitulo, Color primario, String teclaTexto) {
        this.metodo = Objects.requireNonNull(metodo, "metodo");
        this.primario = primario != null ? primario : COLOR_TEXTO;
        this.icono = new IconoMetodoPago(metodo, this.primario, 48, 48);
        this.subtitulo = subtitulo != null ? subtitulo : "";
        this.teclaTexto = teclaTexto != null ? teclaTexto : "";
        setText(etiqueta);
        setToolTipText(etiqueta);
        setOpaque(false);
        setContentAreaFilled(false);
        setBorderPainted(false);
        setFocusPainted(false);
        setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        setMargin(new java.awt.Insets(2, 4, 2, 4));
    }

    public Metodo metodo() {
        return metodo;
    }

    /** Marca el método activo elegido (borde reforzado), sin tocar la lógica de cobro. */
    public void setMetodoActivo(boolean activo) {
        if (this.metodoActivo != activo) {
            this.metodoActivo = activo;
            repaint();
        }
    }

    public boolean esMetodoActivo() {
        return metodoActivo;
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            if (!isEnabled()) {
                g2.setComposite(AlphaComposite.SrcOver.derive(0.45f));
            }
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) {
                return;
            }

            Color fondo = IconoMetodoPago.colorPastel(primario);
            var modelo = getModel();
            if (modelo.isPressed() && modelo.isArmed()) {
                fondo = IconoMetodoPago.mezclar(fondo, primario.darker(), 0.25);
            } else if (modelo.isRollover()) {
                fondo = IconoMetodoPago.mezclar(fondo, Color.WHITE, 0.35);
            }
            g2.setColor(fondo);
            g2.fill(new RoundRectangle2D.Double(0.5, 0.5, w - 1, h - 1, 14, 14));

            if (metodoActivo) {
                g2.setColor(BORDE_ACTIVO);
                g2.setStroke(new BasicStroke(3.5f));
            } else {
                g2.setColor(primario.darker());
                g2.setStroke(new BasicStroke(1.4f));
            }
            g2.draw(new RoundRectangle2D.Double(1.5, 1.5, w - 3, h - 3, 13, 13));

            int tamIcono = Math.max(20, Math.min(EscalaTexto.tamano(52), h - EscalaTexto.tamano(34) - 4));
            Graphics2D iconoG = (Graphics2D) g2.create();
            try {
                iconoG.translate((w - tamIcono) / 2.0, 3);
                iconoG.scale(tamIcono / 48.0, tamIcono / 48.0);
                icono.paintIcon(this, iconoG, 0, 0);
            } finally {
                iconoG.dispose();
            }

            g2.setFont(new Font("Segoe UI", Font.BOLD, EscalaTexto.tamano(14)));
            g2.setColor(COLOR_TEXTO);
            dibujarCentrado(g2, getText(), w / 2.0,
                    h - (subtitulo.isBlank() ? EscalaTexto.tamano(10) : EscalaTexto.tamano(24)));

            if (!subtitulo.isBlank()) {
                g2.setFont(new Font("Segoe UI", Font.PLAIN, EscalaTexto.tamano(10)));
                g2.setColor(COLOR_SUBTITULO);
                dibujarCentrado(g2, subtitulo, w / 2.0, h - EscalaTexto.tamano(8));
            }

            if (!teclaTexto.isBlank()) {
                dibujarDistintivoTecla(g2, w);
            }

            if (hasFocus()) {
                g2.setColor(COLOR_TEXTO);
                g2.setStroke(new BasicStroke(1f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_BEVEL, 0,
                        new float[]{3f, 3f}, 0f));
                g2.draw(new RoundRectangle2D.Double(4.5, 4.5, w - 9, h - 9, 10, 10));
            }
        } finally {
            g2.dispose();
        }
    }

    private void dibujarDistintivoTecla(Graphics2D g2, int anchoTotal) {
        g2.setFont(new Font("Segoe UI", Font.BOLD, EscalaTexto.tamano(9)));
        int anchoTexto = g2.getFontMetrics().stringWidth(teclaTexto);
        int anchoBadge = anchoTexto + 10;
        int x = anchoTotal - anchoBadge - 7;
        int y = 6;
        Color fondoBadge = primario.darker();
        double luminancia = (0.2126 * fondoBadge.getRed() + 0.7152 * fondoBadge.getGreen()
                + 0.0722 * fondoBadge.getBlue()) / 255.0;
        if (luminancia > 0.28) {
            fondoBadge = fondoBadge.darker();
        }
        g2.setColor(fondoBadge);
        g2.fill(new RoundRectangle2D.Double(x, y, anchoBadge, EscalaTexto.tamano(15), 5, 5));
        g2.setColor(Color.WHITE);
        dibujarCentrado(g2, teclaTexto, x + anchoBadge / 2.0, y + EscalaTexto.tamano(12));
    }

    private static void dibujarCentrado(Graphics2D g2, String texto, double cx, double lineaBaseY) {
        if (texto == null || texto.isBlank()) {
            return;
        }
        int anchoTexto = g2.getFontMetrics().stringWidth(texto);
        g2.drawString(texto, (float) (cx - anchoTexto / 2.0), (float) lineaBaseY);
    }
}
