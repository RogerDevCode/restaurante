package Vista;

import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Insets;
import java.util.Set;
import javax.swing.AbstractButton;
import javax.swing.Icon;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JTextArea;
import javax.swing.text.View;

/** Medición real de botones/etiquetas para que el texto nunca quede truncado (patrones P1/P3/P4). */
public final class AjusteTextoUi {

    public static final String PROP_TRUNCADO_INTENCIONAL = "ui.truncadoIntencional";
    public static final String PROP_MEDIDA_ESTANDAR = "ui.medidaEstandar";
    public static final String PROP_TEXTO_ENVOLVENTE = "ui.textoEnvolventeHtml";

    private AjusteTextoUi() {}

    /** Solo registra la medida base; quien llama reajusta tras bold+escala (Task 8). */
    public static void registrarMedidaEstandar(AbstractButton b, int anchoBase, int altoBase) {
        if (b != null) b.putClientProperty(PROP_MEDIDA_ESTANDAR, new int[]{anchoBase, altoBase});
    }

    public static void ajustarBotonAlTexto(AbstractButton b, int anchoBase, int altoBase) {
        aplicarMedida(b, anchoBase, altoBase, false);
    }

    public static void ajustarBotonAlTextoConTopeMax(AbstractButton b, int anchoBase, int altoBase) {
        aplicarMedida(b, anchoBase, altoBase, true);
    }

    private static void aplicarMedida(AbstractButton b, int anchoBase, int altoBase, boolean conTope) {
        if (b == null) return;
        registrarMedidaEstandar(b, anchoBase, altoBase);
        Font font = b.getFont();
        Insets in = b.getInsets();
        int top = in != null ? in.top : 0;
        int bottom = in != null ? in.bottom : 0;
        int altoTexto = font != null ? b.getFontMetrics(font).getHeight() : 0;
        int anchoNatural = anchoNecesario(b);
        int altoNatural = altoTexto + top + bottom + 4;
        int ancho = Math.max(anchoNatural, EscalaTexto.tamano(anchoBase));
        int alto = Math.max(altoNatural, EscalaTexto.tamano(altoBase));
        Dimension d = new Dimension(ancho, alto);
        b.setPreferredSize(d);
        b.setMinimumSize(d);
        if (conTope) b.setMaximumSize(d);
        b.revalidate();
    }

    /** Ancho total que el texto (con icono) necesita según los insets reales del UI (+4 px antialiasing). */
    public static int anchoNecesario(AbstractButton b) {
        if (b == null) return 0;
        Font font = b.getFont();
        FontMetrics fm = font != null ? b.getFontMetrics(font) : null;
        Insets in = b.getInsets();
        int left = in != null ? in.left : 0;
        int right = in != null ? in.right : 0;
        int anchoTexto = (b.getText() == null || fm == null) ? 0 : fm.stringWidth(b.getText());
        Icon icono = b.getIcon();
        int anchoIcono = icono == null ? 0 : icono.getIconWidth() + b.getIconTextGap();
        // En Swing, getInsets() ya incluye getMargin() vía MarginBorder; sumar ambos
        // duplica ~28 px en botones estándar y rompe filas compactas a 150 %.
        return anchoTexto + anchoIcono + left + right + 4;
    }

    public static void marcarTruncadoIntencional(JComponent c) {
        if (c == null) return;
        c.putClientProperty(PROP_TRUNCADO_INTENCIONAL, Boolean.TRUE);
        String texto = null;
        if (c instanceof JLabel lbl) texto = lbl.getText();
        else if (c instanceof AbstractButton btn) texto = btn.getText();
        if (texto != null && !texto.isEmpty()) c.setToolTipText(texto);
    }

    /**
     * Etiqueta HTML envolvente y transparente (no la pinta con fondo de LAF como
     * los JTextArea de Synth/Nimbus). El ancho se fija con
     * {@link #actualizarEtiquetaEnvolventeHtml(JLabel, int)}.
     */
    public static JLabel crearEtiquetaEnvolventeHtml(String textoPlano, Font fuente, Color color) {
        JLabel etiqueta = new JLabel();
        etiqueta.setOpaque(false);
        etiqueta.setAlignmentX(Component.LEFT_ALIGNMENT);
        etiqueta.setVerticalAlignment(javax.swing.SwingConstants.TOP);
        String plano = textoPlano == null ? "" : textoPlano;
        etiqueta.putClientProperty(PROP_TEXTO_ENVOLVENTE, plano);
        etiqueta.setText("<html>" + escaparHtml(plano) + "</html>");
        if (fuente != null) etiqueta.setFont(fuente);
        if (color != null) etiqueta.setForeground(color);
        return etiqueta;
    }

    public static void actualizarEtiquetaEnvolventeHtml(JLabel etiqueta, int anchoDisponible) {
        if (etiqueta == null) return;
        Object guardado = etiqueta.getClientProperty(PROP_TEXTO_ENVOLVENTE);
        String plano;
        if (guardado instanceof String s) {
            plano = s;
        } else {
            plano = etiqueta.getText() == null ? "" : etiqueta.getText();
            etiqueta.putClientProperty(PROP_TEXTO_ENVOLVENTE, plano);
        }
        int ancho = Math.max(1, anchoDisponible);
        String html = "<html><body style='width:" + ancho + "px'>"
                + escaparHtml(plano) + "</body></html>";
        if (!html.equals(etiqueta.getText())) {
            etiqueta.setText(html);
            etiqueta.revalidate();
        }
    }

    public static int anchoNecesarioEtiqueta(JLabel etiqueta) {
        if (etiqueta == null) return 0;
        Object guardado = etiqueta.getClientProperty(PROP_TEXTO_ENVOLVENTE);
        String texto = guardado instanceof String s ? s : etiqueta.getText();
        Font font = etiqueta.getFont();
        FontMetrics fm = font != null ? etiqueta.getFontMetrics(font) : null;
        int anchoTexto = (texto == null || fm == null) ? 0 : fm.stringWidth(texto);
        Icon icono = etiqueta.getIcon();
        int anchoIcono = icono == null ? 0 : icono.getIconWidth() + etiqueta.getIconTextGap();
        Insets in = etiqueta.getInsets();
        int izq = in == null ? 0 : in.left;
        int der = in == null ? 0 : in.right;
        return anchoTexto + anchoIcono + izq + der;
    }

    private static String escaparHtml(String texto) {
        return texto.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\n", "<br>");
    }

    public static void reajustarBotonesMarcados(Container raiz, Set<Component> excluidos) {
        if (raiz == null) return;
        Set<Component> excl = excluidos == null ? Set.of() : excluidos;
        reajustarRec(raiz, excl, false);
    }

    private static void reajustarRec(Component c, Set<Component> excluidos, boolean ancestroExcluido) {
        boolean excluido = ancestroExcluido || excluidos.contains(c);
        if (!excluido && c instanceof AbstractButton b) {
            Object prop = b.getClientProperty(PROP_MEDIDA_ESTANDAR);
            if (prop instanceof int[] medida && medida.length == 2) {
                aplicarMedida(b, medida[0], medida[1], false);
            }
        }
        if (c instanceof Container cont) {
            for (Component hijo : cont.getComponents()) reajustarRec(hijo, excluidos, excluido);
        }
    }

    public static JTextArea crearTextoEnvolvente(String texto, Font fuente, Color color) {
        JTextArea area = new JTextArea(texto == null ? "" : texto) {
            @Override
            public Dimension getPreferredSize() {
                Dimension base = super.getPreferredSize();
                int ancho = anchoEfectivoParaAlto(this, base.width);
                try {
                    View view = getUI().getRootView(this);
                    if (view != null) {
                        view.setSize(Math.max(1, ancho), 0);
                        int alto = (int) Math.ceil(view.getPreferredSpan(View.Y_AXIS));
                        Insets in = getInsets();
                        return new Dimension(base.width, Math.max(base.height, alto + in.top + in.bottom));
                    }
                } catch (RuntimeException ignored) {
                    // UI aún no instalada: se usa el tamaño por defecto.
                }
                return base;
            }
        };
        area.setFont(fuente);
        area.setForeground(color);
        area.setEditable(false);
        area.setOpaque(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setAlignmentX(Component.LEFT_ALIGNMENT);
        area.setBorder(javax.swing.BorderFactory.createEmptyBorder(2, 4, 2, 4));
        area.addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override
            public void componentResized(java.awt.event.ComponentEvent e) {
                area.invalidate();
                if (area.getParent() != null) area.getParent().revalidate();
            }
        });
        return area;
    }

    private static int anchoEfectivoParaAlto(JTextArea area, int anchoBase) {
        if (area.getWidth() > 0) return area.getWidth();
        Container p = area.getParent();
        if (p != null && p.getWidth() > 0) return p.getWidth();
        for (Container anc = p == null ? null : p.getParent(); anc != null; anc = anc.getParent()) {
            if (anc.getWidth() > 0) return anc.getWidth();
        }
        return Math.max(1, anchoBase);
    }

    public static int tamanoFuenteQueCabe(JLabel lbl, Font base, int min, int max, int anchoDisponible) {
        if (lbl == null || base == null || anchoDisponible <= 0) return -1;
        String texto = lbl.getText();
        if (texto == null || texto.isEmpty()) return max;
        int extra = 0;
        Icon icono = lbl.getIcon();
        if (icono != null) extra += icono.getIconWidth() + lbl.getIconTextGap();
        Insets in = lbl.getInsets();
        extra += in.left + in.right;
        for (int tam = max; tam >= min; tam--) {
            Font f = base.deriveFont((float) tam);
            FontMetrics fm = lbl.getFontMetrics(f);
            if (fm.stringWidth(texto) + extra <= anchoDisponible) return tam;
        }
        return -1;
    }
}
