package Vista;

import Modelo.Mesonero;
import com.restaurante.shared.dto.ResultadoReasignarMesoneroDto;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import javax.swing.BorderFactory;
import javax.swing.DefaultComboBoxModel;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.SwingWorker;

/**
 * Diálogo modal para cambiar/reasignar el mesonero responsable de una mesa pendiente.
 * Ejecuta la reasignación fuera del EDT.
 */
public final class DialogoReasignarMesonero extends JDialog {

    @FunctionalInterface
    public interface EjecutorReasignarMesonero {
        ResultadoReasignarMesoneroDto ejecutar(int idMesoneroDestino, String motivo);
    }

    private record ItemMesonero(int id, String nombre) {
        @Override public String toString() { return nombre; }
    }

    private final EjecutorReasignarMesonero ejecutor;
    private final JComboBox<ItemMesonero> cbMesonero;
    private final JTextField txtMotivo;
    private final JLabel lblEstado;
    private final JButton btnCancelar;
    private final JButton btnConfirmar;

    private ResultadoReasignarMesoneroDto resultado;
    private boolean ejecutando = false;

    public DialogoReasignarMesonero(
            Window owner,
            int idPedido,
            String nombreSala,
            int numeroMesa,
            Integer idMesoneroActual,
            String nombreMesoneroActual,
            List<Mesonero> mesonerosActivos,
            EjecutorReasignarMesonero ejecutor) {
        super(owner, "Cambiar / reasignar mesonero", ModalityType.APPLICATION_MODAL);
        this.ejecutor = Objects.requireNonNull(ejecutor, "ejecutor es obligatorio");

        String salaTxt = nombreSala == null || nombreSala.isBlank() ? "Sala" : nombreSala.trim();
        String mesAntTxt = nombreMesoneroActual == null || nombreMesoneroActual.isBlank()
                ? "Sin asignar" : nombreMesoneroActual.trim();

        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setResizable(false);

        JPanel root = new JPanel(new BorderLayout(12, 12));
        root.setBorder(BorderFactory.createEmptyBorder(16, 18, 14, 18));
        root.setBackground(Color.WHITE);

        JPanel pnlHeader = new JPanel(new BorderLayout(4, 4));
        pnlHeader.setBackground(new Color(240, 248, 250));
        pnlHeader.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(180, 215, 222), 1),
                BorderFactory.createEmptyBorder(10, 12, 10, 12)));
        JLabel lblTitulo = new JLabel("Reasignar mesonero de la mesa");
        lblTitulo.setFont(new Font("Segoe UI", Font.BOLD, 15));
        lblTitulo.setForeground(new Color(15, 65, 75));
        JLabel lblInfo = new JLabel(salaTxt + " · Mesa " + numeroMesa
                + " (Pedido #" + idPedido + ")  |  Actual: " + mesAntTxt);
        lblInfo.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        pnlHeader.add(lblTitulo, BorderLayout.NORTH);
        pnlHeader.add(lblInfo, BorderLayout.CENTER);
        root.add(pnlHeader, BorderLayout.NORTH);

        JPanel pnlForm = new JPanel(new GridBagLayout());
        pnlForm.setOpaque(false);
        GridBagConstraints gc = new GridBagConstraints();
        gc.insets = new Insets(6, 4, 6, 4);
        gc.anchor = GridBagConstraints.WEST;
        gc.fill = GridBagConstraints.HORIZONTAL;

        gc.gridx = 0; gc.gridy = 0; gc.weightx = 0.0;
        JLabel lblMes = new JLabel("Nuevo mesonero:");
        lblMes.setFont(new Font("Segoe UI", Font.BOLD, 12));
        pnlForm.add(lblMes, gc);

        cbMesonero = new JComboBox<>();
        cbMesonero.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        cbMesonero.setPreferredSize(new Dimension(260, 32));
        DefaultComboBoxModel<ItemMesonero> modelo = new DefaultComboBoxModel<>();
        if (mesonerosActivos != null) {
            for (Mesonero m : mesonerosActivos) {
                if (m == null || m.getId() <= 0 || !m.isActivo()) continue;
                if (idMesoneroActual != null && m.getId() == idMesoneroActual) continue;
                String nom = m.getNombreCompleto() != null ? m.getNombreCompleto().trim() : ("Mesonero #" + m.getId());
                modelo.addElement(new ItemMesonero(m.getId(), nom));
            }
        }
        cbMesonero.setModel(modelo);
        gc.gridx = 1; gc.weightx = 1.0;
        pnlForm.add(cbMesonero, gc);

        gc.gridx = 0; gc.gridy = 1; gc.weightx = 0.0;
        pnlForm.add(new JLabel("Motivo (opcional):"), gc);
        txtMotivo = new JTextField();
        txtMotivo.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        txtMotivo.setPreferredSize(new Dimension(260, 32));
        txtMotivo.setToolTipText("Opcional: ej. cambio de turno o relevo (máx. 200 caracteres)");
        gc.gridx = 1; gc.weightx = 1.0;
        pnlForm.add(txtMotivo, gc);

        gc.gridx = 0; gc.gridy = 2; gc.gridwidth = 2;
        lblEstado = new JLabel(modelo.getSize() == 0 ? "No hay otros mesoneros activos disponibles." : " ");
        lblEstado.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        lblEstado.setForeground(new Color(180, 95, 20));
        pnlForm.add(lblEstado, gc);

        root.add(pnlForm, BorderLayout.CENTER);

        JPanel pnlBotones = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        pnlBotones.setOpaque(false);
        btnCancelar = new JButton("Cancelar");
        btnCancelar.setPreferredSize(new Dimension(100, 34));
        btnCancelar.addActionListener(e -> dispose());

        btnConfirmar = new JButton("Reasignar");
        btnConfirmar.setFont(new Font("Segoe UI", Font.BOLD, 12));
        btnConfirmar.setPreferredSize(new Dimension(140, 34));
        Sistema.botonSolido(btnConfirmar, IconosSistema.TEAL_MARCA, Color.WHITE);
        btnConfirmar.setCursor(new Cursor(Cursor.HAND_CURSOR));
        btnConfirmar.setEnabled(modelo.getSize() > 0);
        btnConfirmar.addActionListener(e -> confirmarAsync());

        pnlBotones.add(btnCancelar);
        pnlBotones.add(btnConfirmar);
        root.add(pnlBotones, BorderLayout.SOUTH);

        setContentPane(root);
        getRootPane().registerKeyboardAction(e -> { if (!ejecutando) dispose(); },
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        getRootPane().setDefaultButton(btnConfirmar);

        pack();
        setMinimumSize(new Dimension(450, 240));
        setLocationRelativeTo(owner);
    }

    private void confirmarAsync() {
        if (ejecutando) return;
        ItemMesonero sel = (ItemMesonero) cbMesonero.getSelectedItem();
        if (sel == null) {
            lblEstado.setForeground(new Color(180, 40, 40));
            lblEstado.setText("Seleccione un mesonero destino.");
            return;
        }
        String motivo = txtMotivo.getText() == null ? "" : txtMotivo.getText().trim();
        if (motivo.length() > 200) {
            lblEstado.setForeground(new Color(180, 40, 40));
            lblEstado.setText("El motivo no puede superar los 200 caracteres.");
            return;
        }

        ejecutando = true;
        cbMesonero.setEnabled(false);
        txtMotivo.setEnabled(false);
        btnConfirmar.setEnabled(false);
        btnCancelar.setEnabled(false);
        lblEstado.setForeground(new Color(15, 110, 120));
        lblEstado.setText("Reasignando mesonero...");

        final int idMes = sel.id();
        new SwingWorker<ResultadoReasignarMesoneroDto, Void>() {
            @Override
            protected ResultadoReasignarMesoneroDto doInBackground() {
                return ejecutor.ejecutar(idMes, motivo);
            }

            @Override
            protected void done() {
                ejecutando = false;
                try {
                    resultado = get();
                    dispose();
                } catch (Exception ex) {
                    Throwable c = ex.getCause() != null ? ex.getCause() : ex;
                    lblEstado.setForeground(new Color(180, 40, 40));
                    lblEstado.setText(c.getMessage() != null ? c.getMessage() : "No se pudo reasignar el mesonero.");
                    cbMesonero.setEnabled(cbMesonero.getItemCount() > 0);
                    txtMotivo.setEnabled(true);
                    btnConfirmar.setEnabled(cbMesonero.getItemCount() > 0);
                    btnCancelar.setEnabled(true);
                }
            }
        }.execute();
    }

    public ResultadoReasignarMesoneroDto getResultado() {
        return resultado;
    }

    // --- Accesores de prueba ---
    List<Integer> getIdsMesonerosMostrados() {
        List<Integer> ids = new ArrayList<>();
        for (int i = 0; i < cbMesonero.getItemCount(); i++) {
            ids.add(cbMesonero.getItemAt(i).id());
        }
        return ids;
    }

    boolean isConfirmarHabilitado() {
        return btnConfirmar.isEnabled();
    }

    void setMotivoParaTest(String motivo) {
        txtMotivo.setText(motivo);
    }

    void dispararConfirmarParaTest() {
        confirmarAsync();
    }
}
