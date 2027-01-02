package Vista;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.util.Objects;
import javax.swing.AbstractButton;
import javax.swing.Icon;
import javax.swing.JLabel;

/**
 * Biblioteca centralizada de iconos vectoriales Java2D y tokens de color WCAG AA
 * para botones, pestañas y cabeceras de Restaurante 2026.
 *
 * <p>Dibuja en un lienzo lógico de 24×24 con antialiasing para evitar depender de
 * fuentes emoji del sistema operativo y mantener nitidez a cualquier DPI.</p>
 */
public final class IconosSistema {

    private static final double LIENZO = 24.0;

    // Tokens de color WCAG AA (>= 4.5:1 con texto blanco)
    public static final Color VERDE_PRIMARIO = new Color(27, 110, 60);      // 6.21:1
    public static final Color AZUL_PRIMARIO = new Color(0, 86, 179);        // 7.12:1
    public static final Color TEAL_MARCA = new Color(0, 102, 102);          // 6.81:1
    public static final Color ROJO_PELIGRO = new Color(185, 28, 28);        // 6.41:1
    public static final Color MORADO_CORTESIA = new Color(125, 60, 152);    // 7.18:1
    public static final Color AMBAR_ALERTA = new Color(180, 83, 9);         // 5.02:1
    public static final Color GRIS_OSCURO = new Color(51, 65, 85);          // 9.48:1
    public static final Color TEXTO_OSCURO = new Color(31, 41, 55);
    public static final Color SUBTITULO_OSCURO = new Color(55, 68, 82);
    public static final Color DORADO_ESTRELLA = new Color(245, 158, 11);    // #F59E0B
    public static final Color BORDE_ESTRELLA = new Color(180, 83, 9);       // #B45309

    public enum Tipo {
        COCINA,
        CAJA,
        FACTURA,
        ANULAR,
        CORTESIA,
        FUGA,
        LIMPIAR,
        GUARDAR,
        EDITAR,
        ELIMINAR,
        BUSCAR,
        REFRESCAR,
        IMPRIMIR,
        PDF,
        EXCEL,
        HTML,
        INVENTARIO,
        ENTRADA,
        AJUSTE,
        MESONERO,
        USUARIO,
        ROLES,
        LOGO,
        RESPALDO,
        RESTAURAR,
        DASHBOARD,
        CLIENTE,
        AYUDA,
        ATAJOS,
        INFO,
        CERRAR,
        VOLVER,
        AUDITORIA,
        LIBRO,
        MAS,
        MENOS,
        ALERTA,
        LISTA,
        SALA,
        MESA,
        PLATO,
        CATEGORIA,
        ESTRELLA
    }

    /** Icono vectorial de estrella dorada rellena (nítida en Windows/Linux sin depender de fuentes Unicode). */
    public static Icon estrellaFavorito(int tam) {
        final int size = Math.max(10, tam);
        return new Icon() {
            @Override public int getIconWidth() { return size; }
            @Override public int getIconHeight() { return size; }
            @Override public void paintIcon(Component c, Graphics g, int x, int y) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.translate(x, y);
                    double s = size / LIENZO;
                    g2.scale(s, s);
                    Path2D estrella = crearTrazoEstrella();
                    g2.setColor(DORADO_ESTRELLA);
                    g2.fill(estrella);
                    g2.setColor(BORDE_ESTRELLA);
                    g2.setStroke(new BasicStroke(1.3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    g2.draw(estrella);
                } finally {
                    g2.dispose();
                }
            }
        };
    }

    private static Path2D crearTrazoEstrella() {
        Path2D p = new Path2D.Double();
        double cx = 12.0;
        double cy = 12.2;
        double rExt = 9.5;
        double rInt = 4.1;
        for (int i = 0; i < 10; i++) {
            double ang = Math.toRadians(-90.0 + i * 36.0);
            double r = (i % 2 == 0) ? rExt : rInt;
            double px = cx + r * Math.cos(ang);
            double py = cy + r * Math.sin(ang);
            if (i == 0) p.moveTo(px, py);
            else p.lineTo(px, py);
        }
        p.closePath();
        return p;
    }

    private IconosSistema() {
    }

    public static Icon icono(Tipo tipo, int tam, Color color) {
        return new IconoVectorial(tipo, tam, color);
    }

    /** Icono cuyo trazo adopta el color foreground del componente contenedor. */
    public static Icon iconoAdaptativo(Tipo tipo, int tam) {
        return new IconoVectorial(tipo, tam, null);
    }

    public static void aplicar(AbstractButton boton, Tipo tipo, int tam, Color color) {
        if (boton == null) {
            return;
        }
        boton.setIcon(icono(tipo, tam, color));
        boton.setIconTextGap(8);
    }

    public static void aplicarAdaptativo(AbstractButton boton, Tipo tipo, int tam) {
        if (boton == null) {
            return;
        }
        boton.setIcon(iconoAdaptativo(tipo, tam));
        boton.setIconTextGap(8);
    }

    public static void aplicar(JLabel etiqueta, Tipo tipo, int tam, Color color) {
        if (etiqueta == null) {
            return;
        }
        etiqueta.setIcon(icono(tipo, tam, color));
        etiqueta.setIconTextGap(8);
    }

    private static final class IconoVectorial implements Icon {
        private final Tipo tipo;
        private final int tam;
        private final Color colorFijo;

        IconoVectorial(Tipo tipo, int tam, Color colorFijo) {
            this.tipo = Objects.requireNonNull(tipo, "tipo");
            this.tam = Math.max(12, tam);
            this.colorFijo = colorFijo;
        }

        @Override
        public int getIconWidth() {
            return tam;
        }

        @Override
        public int getIconHeight() {
            return tam;
        }

        @Override
        public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
                Color trazo = colorFijo;
                if (trazo == null && c != null) {
                    trazo = c.getForeground();
                }
                if (trazo == null) {
                    trazo = TEXTO_OSCURO;
                }
                if (c != null && !c.isEnabled()) {
                    trazo = new Color(trazo.getRed(), trazo.getGreen(), trazo.getBlue(), 120);
                }
                g2.setColor(trazo);
                g2.translate(x, y);
                double esc = tam / LIENZO;
                g2.scale(esc, esc);
                g2.setStroke(new BasicStroke(2.0f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                dibujar(g2, tipo);
            } finally {
                g2.dispose();
            }
        }
    }

    private static void dibujar(Graphics2D g2, Tipo tipo) {
        switch (tipo) {
            case COCINA -> {
                // Campana/cloche de cocina
                g2.drawArc(4, 7, 16, 14, 0, 180);
                g2.drawLine(3, 15, 21, 15);
                g2.drawLine(2, 18, 22, 18);
                g2.draw(new Ellipse2D.Double(10.5, 4, 3, 3));
            }
            case CAJA -> {
                // Billete / terminal de cobro
                g2.draw(new RoundRectangle2D.Double(3, 6, 18, 12, 3, 3));
                g2.draw(new Ellipse2D.Double(9.5, 9.5, 5, 5));
                g2.drawLine(6, 9, 6, 15);
                g2.drawLine(18, 9, 18, 15);
            }
            case FACTURA, LISTA -> {
                // Ticket / documento con líneas
                g2.draw(new RoundRectangle2D.Double(5, 3, 14, 18, 2.5, 2.5));
                g2.drawLine(8, 8, 16, 8);
                g2.drawLine(8, 12, 16, 12);
                g2.drawLine(8, 16, 13, 16);
            }
            case ANULAR, CERRAR -> {
                g2.draw(new Ellipse2D.Double(3, 3, 18, 18));
                g2.draw(new Line2D.Double(8.5, 8.5, 15.5, 15.5));
                g2.draw(new Line2D.Double(15.5, 8.5, 8.5, 15.5));
            }
            case CORTESIA -> {
                // Caja de regalo
                g2.draw(new RoundRectangle2D.Double(4, 9, 16, 12, 2, 2));
                g2.draw(new RoundRectangle2D.Double(3, 6, 18, 4, 1.5, 1.5));
                g2.drawLine(12, 6, 12, 21);
                g2.draw(new Ellipse2D.Double(8.5, 3, 3.5, 3));
                g2.draw(new Ellipse2D.Double(12, 3, 3.5, 3));
            }
            case FUGA -> {
                // Puerta de salida / alerta
                g2.draw(new RoundRectangle2D.Double(4, 3, 10, 18, 2, 2));
                g2.drawLine(12, 12, 21, 12);
                g2.drawLine(18, 9, 21, 12);
                g2.drawLine(18, 15, 21, 12);
            }
            case LIMPIAR -> {
                // Escoba / borrador limpio
                g2.drawLine(5, 19, 19, 5);
                g2.draw(new RoundRectangle2D.Double(12, 12, 8, 8, 2, 2));
                g2.drawLine(14, 16, 18, 16);
            }
            case GUARDAR -> {
                // Disquete / confirmar guardado
                Path2D p = new Path2D.Double();
                p.moveTo(4, 4);
                p.lineTo(17, 4);
                p.lineTo(20, 7);
                p.lineTo(20, 20);
                p.lineTo(4, 20);
                p.closePath();
                g2.draw(p);
                g2.drawRect(8, 4, 7, 5);
                g2.drawRect(7, 13, 10, 7);
            }
            case EDITAR -> {
                Path2D p = new Path2D.Double();
                p.moveTo(4, 20);
                p.lineTo(6, 14);
                p.lineTo(16, 4);
                p.lineTo(20, 8);
                p.lineTo(10, 18);
                p.closePath();
                g2.draw(p);
                g2.drawLine(14, 6, 18, 10);
            }
            case ELIMINAR -> {
                g2.drawLine(4, 6, 20, 6);
                g2.draw(new RoundRectangle2D.Double(9, 3, 6, 3, 1, 1));
                g2.draw(new RoundRectangle2D.Double(6, 6, 12, 15, 2, 2));
                g2.drawLine(10, 10, 10, 17);
                g2.drawLine(14, 10, 14, 17);
            }
            case BUSCAR -> {
                g2.draw(new Ellipse2D.Double(4, 4, 12, 12));
                g2.draw(new Line2D.Double(14.5, 14.5, 20, 20));
            }
            case REFRESCAR -> {
                g2.drawArc(4, 4, 16, 16, 35, 280);
                g2.drawLine(17, 4, 20, 8);
                g2.drawLine(20, 8, 15, 9);
            }
            case IMPRIMIR -> {
                g2.drawRect(7, 3, 10, 5);
                g2.draw(new RoundRectangle2D.Double(3, 8, 18, 9, 2, 2));
                g2.drawRect(7, 14, 10, 7);
            }
            case PDF -> {
                g2.draw(new RoundRectangle2D.Double(4, 3, 16, 18, 2.5, 2.5));
                g2.drawLine(8, 9, 16, 9);
                g2.drawLine(8, 13, 16, 13);
                g2.drawLine(8, 17, 12, 17);
            }
            case EXCEL -> {
                g2.draw(new RoundRectangle2D.Double(4, 3, 16, 18, 2.5, 2.5));
                g2.drawLine(4, 9, 20, 9);
                g2.drawLine(4, 15, 20, 15);
                g2.drawLine(11, 9, 11, 21);
            }
            case HTML -> {
                g2.draw(new Ellipse2D.Double(3, 3, 18, 18));
                g2.draw(new Ellipse2D.Double(8, 3, 8, 18));
                g2.drawLine(3, 12, 21, 12);
            }
            case INVENTARIO -> {
                // Caja 3D de almacén
                g2.draw(new RoundRectangle2D.Double(4, 7, 16, 14, 2, 2));
                g2.drawLine(4, 11, 20, 11);
                g2.drawLine(9, 4, 15, 4);
                g2.drawLine(12, 14, 12, 18);
                g2.drawLine(10, 16, 14, 16);
            }
            case ENTRADA -> {
                g2.draw(new Ellipse2D.Double(3, 3, 18, 18));
                g2.drawLine(12, 8, 12, 16);
                g2.drawLine(8, 12, 16, 12);
            }
            case AJUSTE -> {
                // Sliders / calibración
                g2.drawLine(4, 7, 20, 7);
                g2.drawLine(4, 12, 20, 12);
                g2.drawLine(4, 17, 20, 17);
                g2.fill(new Ellipse2D.Double(7, 5, 4, 4));
                g2.fill(new Ellipse2D.Double(13, 10, 4, 4));
                g2.fill(new Ellipse2D.Double(8, 15, 4, 4));
            }
            case MESONERO, USUARIO -> {
                g2.draw(new Ellipse2D.Double(8, 4, 8, 8));
                g2.drawArc(4, 13, 16, 12, 0, 180);
            }
            case CLIENTE -> {
                g2.draw(new Ellipse2D.Double(6, 4, 7, 7));
                g2.drawArc(3, 13, 13, 10, 0, 180);
                g2.draw(new Ellipse2D.Double(14, 6, 5, 5));
                g2.drawArc(13, 14, 8, 8, 0, 180);
            }
            case ROLES -> {
                // Escudo de permisos
                Path2D p = new Path2D.Double();
                p.moveTo(12, 3);
                p.lineTo(19, 6);
                p.lineTo(19, 12);
                p.quadTo(19, 18, 12, 21);
                p.quadTo(5, 18, 5, 12);
                p.lineTo(5, 6);
                p.closePath();
                g2.draw(p);
                g2.drawLine(9, 12, 11, 14);
                g2.drawLine(11, 14, 15, 9);
            }
            case LOGO -> {
                g2.draw(new RoundRectangle2D.Double(3, 4, 18, 16, 2.5, 2.5));
                g2.draw(new Ellipse2D.Double(7, 7.5, 3, 3));
                g2.drawLine(5, 17, 10, 12);
                g2.drawLine(10, 12, 14, 15);
                g2.drawLine(14, 15, 17, 11);
                g2.drawLine(17, 11, 19, 17);
            }
            case RESPALDO -> {
                // Cilindro BD + flecha abajo
                g2.draw(new Ellipse2D.Double(5, 3, 14, 5));
                g2.draw(new Line2D.Double(5, 5.5, 5, 15));
                g2.draw(new Line2D.Double(19, 5.5, 19, 15));
                g2.draw(new Arc2D.Double(5, 12.5, 14, 5, 180, 180, Arc2D.OPEN));
                g2.drawLine(12, 15, 12, 21);
                g2.draw(new Line2D.Double(9.5, 18.5, 12, 21));
                g2.draw(new Line2D.Double(14.5, 18.5, 12, 21));
            }
            case RESTAURAR -> {
                g2.draw(new Ellipse2D.Double(5, 3, 14, 5));
                g2.draw(new Line2D.Double(5, 5.5, 5, 15));
                g2.draw(new Line2D.Double(19, 5.5, 19, 15));
                g2.draw(new Arc2D.Double(5, 12.5, 14, 5, 180, 180, Arc2D.OPEN));
                g2.drawLine(12, 21, 12, 15);
                g2.draw(new Line2D.Double(9.5, 17.5, 12, 15));
                g2.draw(new Line2D.Double(14.5, 17.5, 12, 15));
            }
            case DASHBOARD -> {
                // Barras de métricas
                g2.drawLine(3, 20, 21, 20);
                g2.draw(new Rectangle2D.Double(5, 13, 3.5, 7));
                g2.draw(new Rectangle2D.Double(10.5, 8, 3.5, 12));
                g2.draw(new Rectangle2D.Double(16, 4, 3.5, 16));
            }
            case AYUDA -> {
                g2.draw(new Ellipse2D.Double(3, 3, 18, 18));
                g2.drawArc(9, 7, 6, 5, 0, 220);
                g2.drawLine(12, 12, 12, 14);
                g2.fill(new Ellipse2D.Double(11, 16.5, 2, 2));
            }
            case ATAJOS -> {
                g2.draw(new RoundRectangle2D.Double(3, 6, 18, 12, 2.5, 2.5));
                g2.drawLine(6, 10, 8, 10);
                g2.drawLine(11, 10, 13, 10);
                g2.drawLine(16, 10, 18, 10);
                g2.drawLine(7, 14, 17, 14);
            }
            case INFO -> {
                g2.draw(new Ellipse2D.Double(3, 3, 18, 18));
                g2.drawLine(12, 11, 12, 17);
                g2.fill(new Ellipse2D.Double(11, 7, 2, 2));
            }
            case VOLVER -> {
                g2.drawLine(19, 12, 5, 12);
                g2.drawLine(10, 7, 5, 12);
                g2.drawLine(10, 17, 5, 12);
            }
            case AUDITORIA -> {
                g2.draw(new Ellipse2D.Double(4, 4, 16, 16));
                g2.drawLine(12, 7, 12, 12);
                g2.drawLine(12, 12, 16, 14);
            }
            case LIBRO -> {
                g2.draw(new RoundRectangle2D.Double(4, 4, 16, 16, 2, 2));
                g2.drawLine(9, 4, 9, 20);
                g2.drawLine(12, 9, 17, 9);
                g2.drawLine(12, 13, 17, 13);
            }
            case MAS -> {
                g2.drawLine(12, 5, 12, 19);
                g2.drawLine(5, 12, 19, 12);
            }
            case MENOS -> {
                g2.drawLine(5, 12, 19, 12);
            }
            case ALERTA -> {
                Path2D p = new Path2D.Double();
                p.moveTo(12, 3);
                p.lineTo(21, 19);
                p.lineTo(3, 19);
                p.closePath();
                g2.draw(p);
                g2.drawLine(12, 9, 12, 14);
                g2.fill(new Ellipse2D.Double(11, 16, 2, 2));
            }
            case SALA, MESA -> {
                g2.draw(new RoundRectangle2D.Double(4, 5, 16, 10, 2, 2));
                g2.drawLine(7, 15, 7, 20);
                g2.drawLine(17, 15, 17, 20);
            }
            case PLATO -> {
                g2.draw(new Ellipse2D.Double(4, 4, 16, 16));
                g2.draw(new Ellipse2D.Double(8, 8, 8, 8));
            }
            case CATEGORIA -> {
                g2.draw(new RoundRectangle2D.Double(4, 4, 7, 7, 1.5, 1.5));
                g2.draw(new RoundRectangle2D.Double(13, 4, 7, 7, 1.5, 1.5));
                g2.draw(new RoundRectangle2D.Double(4, 13, 7, 7, 1.5, 1.5));
                g2.draw(new RoundRectangle2D.Double(13, 13, 7, 7, 1.5, 1.5));
            }
            case ESTRELLA -> {
                g2.fill(crearTrazoEstrella());
            }
        }
    }
}
