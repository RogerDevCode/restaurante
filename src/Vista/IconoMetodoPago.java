package Vista;

import Servicio.PlanPagosCobro.Metodo;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;
import java.util.Objects;

/**
 * Icono vectorial de método de pago, dibujado con Java2D sobre un lienzo lógico de 64×64.
 *
 * <p>Se pinta al tamaño exacto que se le pide (sin assets raster escalados), por lo que
 * conserva definición a cualquier DPI o tamaño de tile. Sustituye a los emoji de texto
 * usados antes en los botones de cobro, cuyo tamaño y nitidez dependían de la fuente
 * emoji del sistema operativo.</p>
 */
public final class IconoMetodoPago implements javax.swing.Icon {

    private static final double LIENZO = 64.0;

    private final Metodo metodo;
    private final Color primario;
    private final int ancho;
    private final int alto;

    public IconoMetodoPago(Metodo metodo, Color primario) {
        this(metodo, primario, 48, 48);
    }

    public IconoMetodoPago(Metodo metodo, Color primario, int ancho, int alto) {
        this.metodo = Objects.requireNonNull(metodo, "metodo");
        this.primario = primario != null ? primario : new Color(44, 62, 80);
        this.ancho = Math.max(1, ancho);
        this.alto = Math.max(1, alto);
    }

    public Metodo metodo() {
        return metodo;
    }

    /** Color pastel de fondo del tile: el color del método atenuado hacia blanco. */
    public static Color colorPastel(Color primario) {
        return mezclar(primario, Color.WHITE, 0.78);
    }

    /** Mezcla {@code base} con {@code destino}; factor 0 = base, 1 = destino. */
    public static Color mezclar(Color base, Color destino, double factor) {
        double f = Math.max(0.0, Math.min(1.0, factor));
        return new Color(
                (int) Math.round(base.getRed() + (destino.getRed() - base.getRed()) * f),
                (int) Math.round(base.getGreen() + (destino.getGreen() - base.getGreen()) * f),
                (int) Math.round(base.getBlue() + (destino.getBlue() - base.getBlue()) * f));
    }

    @Override
    public int getIconWidth() {
        return ancho;
    }

    @Override
    public int getIconHeight() {
        return alto;
    }

    @Override
    public void paintIcon(java.awt.Component c, Graphics g, int x, int y) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.translate(x, y);
            double escala = Math.min(ancho, alto) / LIENZO;
            g2.scale(escala, escala);
            switch (metodo) {
                case EFECTIVO_USD -> dibujarBillete(g2, "$", new Color(30, 132, 73), new Color(21, 94, 52));
                case EFECTIVO_BS -> dibujarBillete(g2, "Bs", new Color(41, 128, 185), new Color(27, 90, 133));
                case TARJETA -> dibujarTarjeta(g2);
                case PAGO_MOVIL -> dibujarMovil(g2);
                case TRANSFERENCIA -> dibujarBanco(g2);
                case CASHEA -> dibujarCashea(g2);
                case CORTESIA -> dibujarRegalo(g2);
            }
        } finally {
            g2.dispose();
        }
    }

    private void dibujarBillete(Graphics2D g2, String simbolo, Color fondo, Color borde) {
        g2.setColor(fondo);
        g2.fill(new RoundRectangle2D.Double(4, 16, 56, 32, 6, 6));
        g2.setColor(borde);
        g2.setStroke(new BasicStroke(2f));
        g2.draw(new RoundRectangle2D.Double(4, 16, 56, 32, 6, 6));
        g2.setColor(Color.WHITE);
        g2.setStroke(new BasicStroke(1.4f));
        g2.draw(new RoundRectangle2D.Double(9, 21, 46, 22, 4, 4));
        g2.setColor(mezclar(fondo, Color.WHITE, 0.25));
        int[][] esquinas = {{12, 24}, {48, 24}, {12, 36}, {48, 36}};
        for (int[] p : esquinas) {
            g2.fill(new Ellipse2D.Double(p[0] - 2, p[1] - 2, 4, 4));
        }
        g2.setColor(Color.WHITE);
        g2.setFont(new Font("Segoe UI", Font.BOLD, simbolo.length() > 1 ? 17 : 24));
        textoCentrado(g2, simbolo, 32, 32, 24);
    }

    private void dibujarTarjeta(Graphics2D g2) {
        Color oscuro = new Color(36, 49, 66);
        g2.setColor(oscuro);
        g2.fill(new RoundRectangle2D.Double(4, 14, 56, 36, 7, 7));
        g2.setColor(mezclar(oscuro, Color.WHITE, 0.18));
        g2.fill(new RoundRectangle2D.Double(4, 14, 56, 10, 7, 7));
        g2.setColor(new Color(241, 196, 15));
        g2.fill(new RoundRectangle2D.Double(11, 29, 13, 10, 2, 2));
        g2.setStroke(new BasicStroke(1.1f));
        g2.setColor(new Color(170, 130, 10));
        g2.draw(new RoundRectangle2D.Double(11, 29, 13, 10, 2, 2));
        g2.drawLine(11, 34, 24, 34);
        g2.setColor(new Color(220, 228, 238));
        g2.fillRect(11, 44, 22, 3);
        g2.setColor(new Color(231, 76, 60));
        g2.fill(new Ellipse2D.Double(40, 36, 11, 11));
        g2.setColor(mezclar(new Color(241, 196, 15), Color.WHITE, 0.1));
        g2.fill(new Ellipse2D.Double(47, 36, 11, 11));
    }

    private void dibujarMovil(Graphics2D g2) {
        Color borde = primario.darker();
        g2.setColor(primario);
        g2.fill(new RoundRectangle2D.Double(17, 6, 29, 52, 5, 5));
        g2.setColor(Color.WHITE);
        g2.fill(new RoundRectangle2D.Double(21, 12, 21, 39, 2, 2));
        g2.setColor(borde);
        g2.setFont(new Font("Segoe UI", Font.BOLD, 12));
        textoCentrado(g2, "Bs", 31.5, 32, 12);
        g2.setColor(primario);
        g2.fill(new Ellipse2D.Double(28, 53, 7, 3));
        g2.setStroke(new BasicStroke(2.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        int[][] arcos = {{47, 20, 9, 9}, {44, 13, 19, 19}};
        for (int[] a : arcos) {
            g2.drawArc(a[0], a[1], a[2], a[3], -50, 100);
        }
        g2.setColor(mezclar(primario, Color.WHITE, 0.35));
        g2.fill(new Ellipse2D.Double(45, 29, 5, 5));
    }

    private void dibujarBanco(Graphics2D g2) {
        Color color = primario;
        g2.setColor(color.darker());
        int[] tejadoX = {32, 62, 2};
        int[] tejadoY = {10, 24, 24};
        g2.fillPolygon(tejadoX, tejadoY, 3);
        g2.setColor(color);
        for (int cx : new int[]{10, 24, 38, 52}) {
            g2.fillRect(cx, 28, 5, 20);
        }
        g2.fillRect(6, 48, 52, 4);
        g2.fillRect(3, 53, 58, 4);
        g2.setColor(Color.WHITE);
        g2.fill(new Ellipse2D.Double(29.5, 14.5, 5, 5));
    }

    private void dibujarCashea(Graphics2D g2) {
        g2.setColor(new Color(247, 208, 56));
        g2.fill(new RoundRectangle2D.Double(10, 10, 44, 44, 10, 10));
        g2.setColor(new Color(35, 35, 35));
        g2.setStroke(new BasicStroke(2f));
        g2.draw(new RoundRectangle2D.Double(10, 10, 44, 44, 10, 10));
        g2.setColor(Color.BLACK);
        g2.setFont(new Font("Segoe UI", Font.BOLD, 34));
        textoCentrado(g2, "C", 32, 32, 34);
    }

    private void dibujarRegalo(Graphics2D g2) {
        Color color = primario;
        g2.setColor(color);
        g2.fillRect(12, 28, 40, 28);
        g2.fillRect(9, 20, 46, 10);
        g2.setColor(mezclar(color, Color.WHITE, 0.35));
        g2.fillRect(29, 20, 6, 36);
        g2.setColor(color.darker());
        g2.setStroke(new BasicStroke(2.2f));
        g2.draw(new Ellipse2D.Double(18, 7, 14, 12));
        g2.draw(new Ellipse2D.Double(32, 7, 14, 12));
        g2.drawRect(12, 28, 40, 28);
        g2.drawRect(9, 20, 46, 10);
    }

    private static void textoCentrado(Graphics2D g2, String texto, double cx, double cy, int tamanoFuente) {
        FontMetrics fm = g2.getFontMetrics();
        int anchoTexto = fm.stringWidth(texto);
        int altoTexto = fm.getAscent();
        g2.drawString(texto, (float) (cx - anchoTexto / 2.0), (float) (cy + altoTexto / 2.0 - fm.getDescent() / 2.0));
    }
}
