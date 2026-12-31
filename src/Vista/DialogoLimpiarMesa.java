package Vista;

import Modelo.DetallePedido;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Window;
import java.awt.event.KeyEvent;
import java.util.List;
import java.util.Set;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.KeyStroke;

/**
 * Diálogo de confirmación para «Limpiar mesa (comensales retirados antes de servir)».
 * Muestra los platos a retirar, informa el retorno automático al stock y permite enviar
 * aviso CANCELAR/RETIRAR a cocina/barra.
 */
public final class DialogoLimpiarMesa extends JDialog {

    public static final String MOTIVO_DEFECTO = "Comensales se retiraron antes de servir";

    public record Resultado(String motivo, boolean avisarCocina) { }

    private static final Color COLOR_BANNER_BG = new Color(254, 242, 242);
    private static final Color COLOR_BANNER_BORDE = new Color(220, 38, 38);
    private static final Color COLOR_TITULO = new Color(153, 27, 27);
    private static final Color COLOR_STOCK_BG = new Color(236, 253, 245);
    private static final Color COLOR_STOCK_BORDE = new Color(16, 185, 129);

    private final JTextField txtMotivo;
    private final JCheckBox chkAvisarCocina;
    private final JLabel lblError;
    private final JButton btnConfirmar;
    private final JButton btnCancelar;
    private Resultado resultado;

    public static Resultado solicitar(
            Window owner,
            int idPedido,
            String codigoMesa,
            String nombreSala,
            List<DetallePedido> detalles) {
        DialogoLimpiarMesa dlg = new DialogoLimpiarMesa(
                owner, ModalityType.APPLICATION_MODAL, idPedido, codigoMesa, nombreSala, detalles);
        dlg.setVisible(true);
        return dlg.getResultado();
    }

    static DialogoLimpiarMesa crearParaInspeccion(
            Window owner,
            int idPedido,
            String codigoMesa,
            String nombreSala,
            List<DetallePedido> detalles) {
        return new DialogoLimpiarMesa(
                owner, ModalityType.MODELESS, idPedido, codigoMesa, nombreSala, detalles);
    }

    private DialogoLimpiarMesa(
            Window owner,
            ModalityType modality,
            int idPedido,
            String codigoMesa,
            String nombreSala,
            List<DetallePedido> detalles) {
        super(owner, "Limpiar mesa " + (codigoMesa != null ? codigoMesa : "") + " — Retiro sin servir", modality);
        List<DetallePedido> items = detalles != null ? detalles : List.of();
        int totalUnidades = items.stream().mapToInt(d -> Math.max(0, d.getCantidad())).sum();

        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setResizable(false);

        JPanel raiz = new JPanel(new BorderLayout(0, 10));
        raiz.setBackground(Color.WHITE);
        raiz.setBorder(BorderFactory.createEmptyBorder(14, 16, 14, 16));

        JPanel banner = new JPanel();
        banner.setLayout(new BoxLayout(banner, BoxLayout.Y_AXIS));
        banner.setBackground(COLOR_BANNER_BG);
        banner.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(COLOR_BANNER_BORDE, 1),
                BorderFactory.createEmptyBorder(10, 12, 10, 12)));

        String salaTxt = (nombreSala != null && !nombreSala.isBlank()) ? (" (" + nombreSala + ")") : "";
        JLabel lblTit = new JLabel("🧹 Limpiar mesa " + (codigoMesa != null ? codigoMesa : "") + salaTxt + " — Pedido #" + idPedido);
        lblTit.setName("lblTituloLimpiarMesa");
        lblTit.setFont(new Font("Segoe UI", Font.BOLD, 14));
        lblTit.setForeground(COLOR_TITULO);
        lblTit.setAlignmentX(LEFT_ALIGNMENT);
        banner.add(lblTit);

        JTextArea txtSub = AjusteTextoUi.crearTextoEnvolvente(
                "Use esta opción cuando los comensales se retiran antes de servirles los platos. "
                        + "Se anulará la cuenta pendiente sin afectar caja y la mesa quedará libre de inmediato.",
                new Font("Segoe UI", Font.PLAIN, 12), new Color(127, 29, 29));
        txtSub.setColumns(42);
        txtSub.setAlignmentX(LEFT_ALIGNMENT);
        txtSub.setBorder(BorderFactory.createEmptyBorder(4, 0, 0, 0));
        banner.add(txtSub);
        raiz.add(banner, BorderLayout.NORTH);

        JPanel centro = new JPanel(new GridBagLayout());
        centro.setOpaque(false);
        GridBagConstraints gc = new GridBagConstraints();
        gc.insets = new Insets(4, 2, 4, 2);
        gc.anchor = GridBagConstraints.WEST;
        gc.fill = GridBagConstraints.HORIZONTAL;
        gc.weightx = 1.0;

        gc.gridx = 0; gc.gridy = 0;
        JLabel lblLista = new JLabel("Productos a eliminar (" + items.size() + " ítems · " + totalUnidades + " uds.):");
        lblLista.setFont(new Font("Segoe UI", Font.BOLD, 12));
        centro.add(lblLista, gc);

        JTextArea txtResumen = new JTextArea();
        txtResumen.setName("txtResumenLimpiarMesa");
        txtResumen.setEditable(false);
        txtResumen.setLineWrap(true);
        txtResumen.setWrapStyleWord(true);
        txtResumen.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        txtResumen.setBackground(new Color(248, 250, 252));
        txtResumen.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
        if (items.isEmpty()) {
            txtResumen.setText("• Sin productos registrados en la comanda.");
        } else {
            StringBuilder sb = new StringBuilder();
            for (DetallePedido d : items) {
                if (sb.length() > 0) sb.append('\n');
                sb.append("• ").append(d.getCantidad()).append(" × ").append(d.getNombre());
                if (d.getComentario() != null && !d.getComentario().isBlank()) {
                    sb.append("  [").append(d.getComentario().trim()).append("]");
                }
            }
            txtResumen.setText(sb.toString());
        }
        txtResumen.setCaretPosition(0);
        JScrollPane spResumen = new JScrollPane(txtResumen);
        spResumen.setPreferredSize(new Dimension(420, 110));
        gc.gridy = 1;
        centro.add(spResumen, gc);

        JPanel panelStock = new JPanel(new BorderLayout());
        panelStock.setBackground(COLOR_STOCK_BG);
        panelStock.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(COLOR_STOCK_BORDE, 1),
                BorderFactory.createEmptyBorder(6, 10, 6, 10)));
        JTextArea txtStock = AjusteTextoUi.crearTextoEnvolvente(
                "✓ Todos los productos con control de inventario regresarán automáticamente al stock (movimiento REVERSION_ANULACION).",
                new Font("Segoe UI", Font.BOLD, 11), new Color(6, 95, 70));
        txtStock.setColumns(40);
        panelStock.add(txtStock, BorderLayout.CENTER);
        gc.gridy = 2;
        centro.add(panelStock, gc);

        gc.gridy = 3;
        JLabel lblMot = new JLabel("Motivo (auditoría):");
        lblMot.setFont(new Font("Segoe UI", Font.BOLD, 12));
        centro.add(lblMot, gc);

        txtMotivo = new JTextField(MOTIVO_DEFECTO);
        txtMotivo.setName("txtMotivoLimpiarMesa");
        txtMotivo.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        txtMotivo.setPreferredSize(new Dimension(420, 34));
        gc.gridy = 4;
        centro.add(txtMotivo, gc);

        boolean hayItems = totalUnidades > 0;
        chkAvisarCocina = new JCheckBox(hayItems
                ? "Enviar aviso CANCELAR / RETIRAR a cocina/barra"
                : "Sin productos enviados a cocina");
        chkAvisarCocina.setName("chkAvisarCocinaLimpiarMesa");
        chkAvisarCocina.setOpaque(false);
        chkAvisarCocina.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        chkAvisarCocina.setSelected(hayItems);
        chkAvisarCocina.setEnabled(hayItems);
        gc.gridy = 5;
        centro.add(chkAvisarCocina, gc);

        lblError = new JLabel(" ");
        lblError.setName("lblErrorLimpiarMesa");
        lblError.setFont(new Font("Segoe UI", Font.BOLD, 12));
        lblError.setForeground(new Color(185, 28, 28));
        gc.gridy = 6;
        centro.add(lblError, gc);

        raiz.add(centro, BorderLayout.CENTER);

        JPanel pnlBotones = new JPanel(new WrapLayout(FlowLayout.RIGHT, 8, 6));
        pnlBotones.setOpaque(false);

        btnCancelar = new JButton("Cancelar [Esc]");
        btnCancelar.setName("btnCancelarLimpiarMesa");
        btnCancelar.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        btnCancelar.setCursor(new Cursor(Cursor.HAND_CURSOR));
        AjusteTextoUi.registrarMedidaEstandar(btnCancelar, 120, 34);
        btnCancelar.addActionListener(e -> {
            resultado = null;
            dispose();
        });

        btnConfirmar = new JButton("Limpiar mesa y devolver stock");
        btnConfirmar.setName("btnConfirmarLimpiarMesa");
        btnConfirmar.setFont(new Font("Segoe UI", Font.BOLD, 12));
        btnConfirmar.setCursor(new Cursor(Cursor.HAND_CURSOR));
        Sistema.botonSolido(btnConfirmar, new Color(185, 28, 28), Color.WHITE);
        AjusteTextoUi.registrarMedidaEstandar(btnConfirmar, 220, 34);
        btnConfirmar.addActionListener(e -> confirmar());

        pnlBotones.add(btnCancelar);
        pnlBotones.add(btnConfirmar);
        raiz.add(pnlBotones, BorderLayout.SOUTH);

        setContentPane(raiz);
        getRootPane().registerKeyboardAction(e -> {
            resultado = null;
            dispose();
        }, KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        getRootPane().setDefaultButton(btnConfirmar);

        EscalaTexto.aplicar(this);
        AjusteTextoUi.reajustarBotonesMarcados(this, Set.of());
        pack();
        setMinimumSize(getSize());
        setLocationRelativeTo(owner);
    }

    private void confirmar() {
        String mot = txtMotivo.getText() == null ? "" : txtMotivo.getText().trim();
        if (mot.isEmpty()) {
            lblError.setText("Indique un motivo para registrar en la auditoría.");
            txtMotivo.requestFocusInWindow();
            return;
        }
        resultado = new Resultado(mot, chkAvisarCocina.isEnabled() && chkAvisarCocina.isSelected());
        dispose();
    }

    public Resultado getResultado() {
        return resultado;
    }
}
