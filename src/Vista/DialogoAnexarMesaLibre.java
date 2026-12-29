package Vista;

import Modelo.Salas;
import com.restaurante.shared.dto.ResultadoAnexarMesaLibreDto;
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
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;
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
 * Diálogo modal para anexar físicamente una mesa libre a una cuenta pendiente (grupos grandes),
 * sin abrir pedidos vacíos. Toda E/S corre fuera del EDT con control de secuencia {@link AtomicLong}.
 */
public final class DialogoAnexarMesaLibre extends JDialog {

    @FunctionalInterface
    public interface EjecutorAnexarMesa {
        ResultadoAnexarMesaLibreDto ejecutar(int idSalaSecundaria, int numMesaSecundaria, String motivo);
    }

    private record ItemSala(int id, String nombre, int mesas) {
        @Override
        public String toString() {
            return nombre + " (" + mesas + ")";
        }
    }

    private record ItemMesa(int numero) {
        @Override
        public String toString() {
            return "Mesa " + numero;
        }
    }

    private final int idPedidoPrincipal;
    private final int idSalaPrincipal;
    private final String nombreSalaPrincipal;
    private final int numMesaPrincipal;
    private final List<Salas> salas;
    private final Function<Integer, Map<Integer, Integer>> proveedorOcupacion;
    private final EjecutorAnexarMesa ejecutor;

    private final JLabel lblOrigen;
    private final JComboBox<ItemSala> cbSalaDestino;
    private final JComboBox<ItemMesa> cbMesaDestino;
    private final JTextField txtMotivo;
    private final JLabel lblEstado;
    private final JButton btnCancelar;
    private final JButton btnConfirmar;

    private ResultadoAnexarMesaLibreDto resultado;
    private boolean ejecutando = false;
    private final AtomicLong tokenCarga = new AtomicLong(0);

    public DialogoAnexarMesaLibre(
            Window owner,
            int idPedidoPrincipal,
            int idSalaPrincipal,
            String nombreSalaPrincipal,
            int numMesaPrincipal,
            List<Salas> salas,
            Function<Integer, Map<Integer, Integer>> proveedorOcupacion,
            EjecutorAnexarMesa ejecutor) {
        super(owner, "Anexar mesa libre", ModalityType.APPLICATION_MODAL);
        this.idPedidoPrincipal = idPedidoPrincipal;
        this.idSalaPrincipal = idSalaPrincipal;
        this.nombreSalaPrincipal = nombreSalaPrincipal == null || nombreSalaPrincipal.isBlank()
                ? ("Sala " + idSalaPrincipal) : nombreSalaPrincipal.trim();
        this.numMesaPrincipal = numMesaPrincipal;
        this.salas = salas == null ? List.of() : List.copyOf(salas);
        this.proveedorOcupacion = Objects.requireNonNull(proveedorOcupacion, "proveedorOcupacion es obligatorio");
        this.ejecutor = Objects.requireNonNull(ejecutor, "ejecutor es obligatorio");

        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setResizable(false);

        JPanel root = new JPanel(new BorderLayout(12, 12));
        root.setBorder(BorderFactory.createEmptyBorder(16, 18, 14, 18));
        root.setBackground(Color.WHITE);

        JPanel pnlHeader = new JPanel(new BorderLayout(4, 4));
        pnlHeader.setBackground(new Color(243, 229, 245));
        pnlHeader.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(186, 104, 200), 1),
                BorderFactory.createEmptyBorder(10, 12, 10, 12)));

        JLabel lblTitulo = new JLabel("Anexar mesa libre (grupo grande)");
        lblTitulo.setFont(new Font("Segoe UI", Font.BOLD, 15));
        lblTitulo.setForeground(new Color(74, 20, 140));
        pnlHeader.add(lblTitulo, BorderLayout.NORTH);

        lblOrigen = new JLabel("Cuenta principal: " + this.nombreSalaPrincipal + " · Mesa " + numMesaPrincipal
                + " (Pedido #" + idPedidoPrincipal + ")");
        lblOrigen.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        lblOrigen.setForeground(new Color(55, 40, 75));
        pnlHeader.add(lblOrigen, BorderLayout.CENTER);
        root.add(pnlHeader, BorderLayout.NORTH);

        JPanel pnlForm = new JPanel(new GridBagLayout());
        pnlForm.setOpaque(false);
        GridBagConstraints gc = new GridBagConstraints();
        gc.insets = new Insets(6, 4, 6, 4);
        gc.anchor = GridBagConstraints.WEST;
        gc.fill = GridBagConstraints.HORIZONTAL;

        gc.gridx = 0; gc.gridy = 0; gc.weightx = 0.0;
        JLabel lblSala = new JLabel("Sala:");
        lblSala.setFont(new Font("Segoe UI", Font.BOLD, 12));
        pnlForm.add(lblSala, gc);

        cbSalaDestino = new JComboBox<>();
        cbSalaDestino.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        cbSalaDestino.setPreferredSize(new Dimension(270, 32));
        DefaultComboBoxModel<ItemSala> modeloSalas = new DefaultComboBoxModel<>();
        int idxInit = 0;
        for (int i = 0; i < this.salas.size(); i++) {
            Salas s = this.salas.get(i);
            modeloSalas.addElement(new ItemSala(s.getId(), s.getNombre(), s.getMesas()));
            if (s.getId() == idSalaPrincipal) idxInit = i;
        }
        cbSalaDestino.setModel(modeloSalas);
        if (modeloSalas.getSize() > 0) cbSalaDestino.setSelectedIndex(idxInit);
        gc.gridx = 1; gc.weightx = 1.0;
        pnlForm.add(cbSalaDestino, gc);

        gc.gridx = 0; gc.gridy = 1; gc.weightx = 0.0;
        JLabel lblMesa = new JLabel("Mesa libre:");
        lblMesa.setFont(new Font("Segoe UI", Font.BOLD, 12));
        pnlForm.add(lblMesa, gc);

        cbMesaDestino = new JComboBox<>();
        cbMesaDestino.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        cbMesaDestino.setPreferredSize(new Dimension(270, 32));
        gc.gridx = 1; gc.weightx = 1.0;
        pnlForm.add(cbMesaDestino, gc);

        gc.gridx = 0; gc.gridy = 2; gc.weightx = 0.0;
        JLabel lblMotivo = new JLabel("Motivo (opcional):");
        lblMotivo.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        pnlForm.add(lblMotivo, gc);

        txtMotivo = new JTextField();
        txtMotivo.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        txtMotivo.setPreferredSize(new Dimension(270, 32));
        txtMotivo.setToolTipText("Ej. Grupo de 10 personas juntó dos mesas (máx. 200 caracteres)");
        gc.gridx = 1; gc.weightx = 1.0;
        pnlForm.add(txtMotivo, gc);

        gc.gridx = 0; gc.gridy = 3; gc.gridwidth = 2; gc.insets = new Insets(6, 4, 2, 4);
        lblEstado = new JLabel(" ");
        lblEstado.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        lblEstado.setForeground(new Color(180, 40, 40));
        pnlForm.add(lblEstado, gc);

        root.add(pnlForm, BorderLayout.CENTER);

        JPanel pnlBotones = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        pnlBotones.setOpaque(false);

        btnCancelar = new JButton("Cancelar");
        btnCancelar.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        btnCancelar.setPreferredSize(new Dimension(100, 34));
        btnCancelar.setCursor(new Cursor(Cursor.HAND_CURSOR));
        btnCancelar.addActionListener(e -> dispose());

        btnConfirmar = new JButton("Anexar mesa");
        btnConfirmar.setFont(new Font("Segoe UI", Font.BOLD, 12));
        btnConfirmar.setPreferredSize(new Dimension(145, 34));
        Sistema.botonSolido(btnConfirmar, Servicio.ServicioMesa.FONDO_MESA_UNIDA, Color.WHITE);
        btnConfirmar.setCursor(new Cursor(Cursor.HAND_CURSOR));
        btnConfirmar.setEnabled(false);
        btnConfirmar.addActionListener(e -> confirmarAnexoAsync());

        pnlBotones.add(btnCancelar);
        pnlBotones.add(btnConfirmar);
        root.add(pnlBotones, BorderLayout.SOUTH);

        setContentPane(root);
        getRootPane().registerKeyboardAction(e -> dispose(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        getRootPane().setDefaultButton(btnConfirmar);

        cbSalaDestino.addActionListener(e -> cargarMesasLibresAsync());

        pack();
        setMinimumSize(new Dimension(470, 275));
        setLocationRelativeTo(owner);

        cargarMesasLibresAsync();
    }

    private void cargarMesasLibresAsync() {
        ItemSala sala = (ItemSala) cbSalaDestino.getSelectedItem();
        if (sala == null) {
            aplicarMesasLibres(List.of(), "No hay salas disponibles.");
            return;
        }
        final long token = tokenCarga.incrementAndGet();
        cbMesaDestino.setEnabled(false);
        btnConfirmar.setEnabled(false);
        lblEstado.setForeground(new Color(60, 90, 95));
        lblEstado.setText("Consultando mesas libres...");

        new SwingWorker<List<Integer>, Void>() {
            @Override
            protected List<Integer> doInBackground() {
                return calcularMesasLibres(sala);
            }

            @Override
            protected void done() {
                if (token != tokenCarga.get()) return;
                try {
                    aplicarMesasLibres(get(), null);
                } catch (Exception ex) {
                    Throwable causa = ex.getCause() != null ? ex.getCause() : ex;
                    aplicarMesasLibres(List.of(), "Error cargando mesas: " + causa.getMessage());
                }
            }
        }.execute();
    }

    private List<Integer> calcularMesasLibres(ItemSala sala) {
        Map<Integer, Integer> ocupadas = proveedorOcupacion.apply(sala.id());
        List<Integer> libres = new ArrayList<>();
        for (int n = 1; n <= sala.mesas(); n++) {
            if (sala.id() == idSalaPrincipal && n == numMesaPrincipal) continue;
            if (ocupadas != null && ocupadas.getOrDefault(n, 0) > 0) continue;
            libres.add(n);
        }
        return libres;
    }

    private void aplicarMesasLibres(List<Integer> libres, String error) {
        DefaultComboBoxModel<ItemMesa> modelo = new DefaultComboBoxModel<>();
        for (int n : libres) modelo.addElement(new ItemMesa(n));
        cbMesaDestino.setModel(modelo);
        if (error != null && !error.isBlank()) {
            lblEstado.setForeground(new Color(180, 40, 40));
            lblEstado.setText(error);
            cbMesaDestino.setEnabled(false);
            btnConfirmar.setEnabled(false);
        } else if (libres.isEmpty()) {
            lblEstado.setForeground(new Color(180, 95, 20));
            lblEstado.setText("No hay mesas libres disponibles en esta sala.");
            cbMesaDestino.setEnabled(false);
            btnConfirmar.setEnabled(false);
        } else {
            lblEstado.setText(" ");
            cbMesaDestino.setEnabled(!ejecutando);
            btnConfirmar.setEnabled(!ejecutando);
        }
    }

    private void confirmarAnexoAsync() {
        if (ejecutando) return;
        ItemSala sala = (ItemSala) cbSalaDestino.getSelectedItem();
        ItemMesa mesa = (ItemMesa) cbMesaDestino.getSelectedItem();
        if (sala == null || mesa == null) {
            lblEstado.setForeground(new Color(180, 40, 40));
            lblEstado.setText("Seleccione una mesa libre para anexar.");
            return;
        }
        String motivo = txtMotivo.getText() == null ? "" : txtMotivo.getText().trim();
        if (motivo.length() > 200) {
            lblEstado.setForeground(new Color(180, 40, 40));
            lblEstado.setText("El motivo no puede superar los 200 caracteres.");
            return;
        }

        ejecutando = true;
        cbSalaDestino.setEnabled(false);
        cbMesaDestino.setEnabled(false);
        txtMotivo.setEnabled(false);
        btnConfirmar.setEnabled(false);
        btnCancelar.setEnabled(false);
        lblEstado.setForeground(new Color(74, 20, 140));
        lblEstado.setText("Anexando mesa libre...");

        final int idSalaSec = sala.id();
        final int numMesaSec = mesa.numero();
        new SwingWorker<ResultadoAnexarMesaLibreDto, Void>() {
            @Override
            protected ResultadoAnexarMesaLibreDto doInBackground() {
                return ejecutor.ejecutar(idSalaSec, numMesaSec, motivo);
            }

            @Override
            protected void done() {
                ejecutando = false;
                try {
                    resultado = get();
                    dispose();
                } catch (Exception ex) {
                    Throwable causa = ex.getCause() != null ? ex.getCause() : ex;
                    lblEstado.setForeground(new Color(180, 40, 40));
                    lblEstado.setText(causa.getMessage() != null ? causa.getMessage() : "No se pudo anexar la mesa.");
                    cbSalaDestino.setEnabled(true);
                    cbMesaDestino.setEnabled(cbMesaDestino.getItemCount() > 0);
                    txtMotivo.setEnabled(true);
                    btnConfirmar.setEnabled(cbMesaDestino.getItemCount() > 0);
                    btnCancelar.setEnabled(true);
                }
            }
        }.execute();
    }

    public ResultadoAnexarMesaLibreDto getResultado() {
        return resultado;
    }

    // --- Accesores de prueba ---
    void cargarMesasSincronoParaTest() {
        ItemSala sala = (ItemSala) cbSalaDestino.getSelectedItem();
        if (sala == null) aplicarMesasLibres(List.of(), "No hay salas disponibles.");
        else aplicarMesasLibres(calcularMesasLibres(sala), null);
    }

    void seleccionarSalaParaTest(int idSala) {
        for (int i = 0; i < cbSalaDestino.getItemCount(); i++) {
            if (cbSalaDestino.getItemAt(i).id() == idSala) {
                cbSalaDestino.setSelectedIndex(i);
                return;
            }
        }
    }

    void setMotivoParaTest(String motivo) { txtMotivo.setText(motivo); }
    void dispararConfirmarParaTest() { confirmarAnexoAsync(); }
    boolean isConfirmarHabilitado() { return btnConfirmar.isEnabled(); }
    List<Integer> getMesasLibresMostradas() {
        List<Integer> res = new ArrayList<>();
        for (int i = 0; i < cbMesaDestino.getItemCount(); i++) res.add(cbMesaDestino.getItemAt(i).numero());
        return res;
    }
}
