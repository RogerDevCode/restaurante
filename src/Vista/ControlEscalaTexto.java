package Vista;

import java.awt.Color;
import java.awt.Cursor;
import java.awt.FlowLayout;
import java.awt.Font;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;

/**
 * Control compacto A− / porcentaje / A+ para el Modo Letra Grande.
 * Reutilizable en las cabeceras de Cobro y Split.
 */
public final class ControlEscalaTexto extends JPanel {

    private final JButton btnMenos;
    private final JButton btnMas;
    private final JLabel lblNivel;
    private final Runnable listener = this::actualizar;
    private boolean listenerRegistrado;

    public ControlEscalaTexto(Color colorTexto, Color colorFondo) {
        super(new FlowLayout(FlowLayout.RIGHT, 2, 0));
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 0));

        btnMenos = crearBoton("A−", "Disminuir tamaño de letra", colorTexto, colorFondo);
        btnMenos.setName("btnEscalaTextoMenos");
        btnMenos.setToolTipText("Letra más pequeña");
        btnMenos.addActionListener(e -> EscalaTexto.bajar());
        add(btnMenos);

        lblNivel = new JLabel(EscalaTexto.etiquetaNivel());
        lblNivel.setName("lblEscalaTexto");
        lblNivel.setFont(new Font("Segoe UI", Font.BOLD, 11));
        lblNivel.setForeground(colorTexto);
        lblNivel.setBorder(BorderFactory.createEmptyBorder(0, 4, 0, 4));
        lblNivel.getAccessibleContext().setAccessibleName("Tamaño de letra " + EscalaTexto.etiquetaNivel());
        add(lblNivel);

        btnMas = crearBoton("A+", "Aumentar tamaño de letra", colorTexto, colorFondo);
        btnMas.setName("btnEscalaTextoMas");
        btnMas.setToolTipText("Letra más grande");
        btnMas.addActionListener(e -> EscalaTexto.subir());
        add(btnMas);

        actualizar();
    }

    private static JButton crearBoton(String texto, String accesible, Color colorTexto, Color colorFondo) {
        JButton b = new JButton(texto);
        b.setFont(new Font("Segoe UI", Font.BOLD, 11));
        b.setForeground(colorTexto);
        b.setBackground(colorFondo);
        b.setOpaque(true);
        b.setContentAreaFilled(true);
        b.setBorderPainted(true);
        b.setFocusable(false);
        b.setCursor(new Cursor(Cursor.HAND_CURSOR));
        b.setMargin(new java.awt.Insets(1, 6, 1, 6));
        AjusteTextoUi.ajustarBotonAlTexto(b, 28, 22);
        b.getAccessibleContext().setAccessibleName(accesible);
        return b;
    }

    @Override
    public void addNotify() {
        super.addNotify();
        if (!listenerRegistrado) {
            EscalaTexto.addListener(listener);
            listenerRegistrado = true;
        }
        actualizar();
        javax.swing.SwingUtilities.invokeLater(this::actualizar);
    }

    @Override
    public void removeNotify() {
        if (listenerRegistrado) {
            EscalaTexto.removeListener(listener);
            listenerRegistrado = false;
        }
        super.removeNotify();
    }

    public void actualizar() {
        AjusteTextoUi.ajustarBotonAlTexto(btnMenos, 28, 22);
        AjusteTextoUi.ajustarBotonAlTexto(btnMas, 28, 22);
        lblNivel.setText(EscalaTexto.etiquetaNivel());
        lblNivel.getAccessibleContext().setAccessibleName("Tamaño de letra " + EscalaTexto.etiquetaNivel());
        btnMenos.setEnabled(EscalaTexto.puedeBajar());
        btnMas.setEnabled(EscalaTexto.puedeSubir());
    }
}
