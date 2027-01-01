package Vista;

import Modelo.DetallePedido;
import Modelo.Salas;
import com.restaurante.shared.dto.ItemTransferenciaDto;
import com.restaurante.shared.dto.ResultadoDividirCuentaDto;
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
import javax.swing.ButtonGroup;
import javax.swing.DefaultComboBoxModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.SwingWorker;
import javax.swing.table.DefaultTableModel;

/**
 * Diálogo modal para dividir una cuenta pendiente separando ítems hacia una cuenta
 * independiente lista para cobrar o hacia una mesa libre. Toda E/S ocurre fuera del EDT.
 */
public final class DialogoDividirCuenta extends JDialog {

    @FunctionalInterface
    public interface EjecutorDividirCuenta {
        ResultadoDividirCuentaDto ejecutar(
                List<ItemTransferenciaDto> items, Integer idSalaDestino, Integer numeroMesaDestino, String motivo);
    }

    private record ItemSala(int id, String nombre, int mesas) {
        @Override public String toString() { return nombre + " (" + mesas + ")"; }
    }

    private record ItemMesaLibre(int numero) {
        @Override public String toString() { return "Mesa " + numero; }
    }

    private final int idSalaOrigen;
    private final int numeroMesaOrigen;
    private final List<DetallePedido> detallesValidos;
    private final int totalUnidadesOrigen;
    private final List<Salas> salas;
    private final Function<Integer, Map<Integer, Integer>> proveedorOcupacion;
    private final EjecutorDividirCuenta ejecutor;

    private final DefaultTableModel modeloTabla;
    private final JTable tblItems;
    private final JRadioButton rbCuentaIndependiente;
    private final JRadioButton rbMesaLibre;
    private final JComboBox<ItemSala> cbSalaDestino;
    private final JComboBox<ItemMesaLibre> cbMesaDestino;
    private final JTextField txtMotivo;
    private final JCheckBox chkAbrirCobro;
    private final JLabel lblEstado;
    private final JButton btnCancelar;
    private final JButton btnConfirmar;

    private ResultadoDividirCuentaDto resultado;
    private boolean ejecutando = false;
    private final AtomicLong tokenCarga = new AtomicLong(0);

    public DialogoDividirCuenta(
            Window owner,
            int idPedidoOrigen,
            int idSalaOrigen,
            String nombreSalaOrigen,
            int numeroMesaOrigen,
            List<DetallePedido> detallesOrigen,
            List<Salas> salas,
            Function<Integer, Map<Integer, Integer>> proveedorOcupacion,
            EjecutorDividirCuenta ejecutor) {
        super(owner, "Dividir cuenta (Split Check)", ModalityType.APPLICATION_MODAL);
        this.idSalaOrigen = idSalaOrigen;
        this.numeroMesaOrigen = numeroMesaOrigen;
        String salaTxt = nombreSalaOrigen == null || nombreSalaOrigen.isBlank()
                ? ("Sala " + idSalaOrigen) : nombreSalaOrigen.trim();
        this.detallesValidos = detallesOrigen == null ? List.of() : detallesOrigen.stream()
                .filter(d -> d != null && d.getId() > 0 && d.getCantidad() > 0).toList();
        this.totalUnidadesOrigen = this.detallesValidos.stream().mapToInt(DetallePedido::getCantidad).sum();
        this.salas = salas == null ? List.of() : List.copyOf(salas);
        this.proveedorOcupacion = Objects.requireNonNull(proveedorOcupacion, "proveedorOcupacion es obligatorio");
        this.ejecutor = Objects.requireNonNull(ejecutor, "ejecutor es obligatorio");

        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setResizable(true);

        JPanel root = new JPanel(new BorderLayout(10, 10));
        root.setBorder(BorderFactory.createEmptyBorder(14, 16, 12, 16));
        root.setBackground(Color.WHITE);

        JPanel pnlHeader = new JPanel(new BorderLayout(4, 4));
        pnlHeader.setBackground(new Color(240, 248, 250));
        pnlHeader.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(180, 215, 222), 1),
                BorderFactory.createEmptyBorder(9, 12, 9, 12)));
        JLabel lblTitulo = new JLabel("Separar ítems en una nueva cuenta");
        lblTitulo.setFont(new Font("Segoe UI", Font.BOLD, 15));
        lblTitulo.setForeground(new Color(15, 65, 75));
        JLabel lblOrigen = new JLabel("Cuenta actual: " + salaTxt + " · Mesa " + numeroMesaOrigen
                + " (Pedido #" + idPedidoOrigen + ")");
        lblOrigen.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        pnlHeader.add(lblTitulo, BorderLayout.NORTH);
        pnlHeader.add(lblOrigen, BorderLayout.CENTER);
        root.add(pnlHeader, BorderLayout.NORTH);

        modeloTabla = new DefaultTableModel(
                new String[]{"Separar", "Plato / Bebida", "Disp.", "Cant. a separar"}, 0) {
            @Override
            public Class<?> getColumnClass(int col) {
                return switch (col) {
                    case 0 -> Boolean.class;
                    case 2, 3 -> Integer.class;
                    default -> String.class;
                };
            }
            @Override
            public boolean isCellEditable(int row, int col) {
                return !ejecutando && (col == 0 || col == 3);
            }
        };
        for (DetallePedido d : this.detallesValidos) {
            modeloTabla.addRow(new Object[]{Boolean.FALSE, d.getNombre(), d.getCantidad(), 1});
        }
        tblItems = new JTable(modeloTabla);
        tblItems.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        tblItems.setRowHeight(28);
        tblItems.getColumnModel().getColumn(0).setMinWidth(74);
        tblItems.getColumnModel().getColumn(0).setMaxWidth(88);
        tblItems.getColumnModel().getColumn(2).setMinWidth(58);
        tblItems.getColumnModel().getColumn(2).setMaxWidth(74);
        tblItems.getColumnModel().getColumn(3).setMinWidth(122);
        tblItems.getColumnModel().getColumn(3).setMaxWidth(145);
        modeloTabla.addTableModelListener(e -> {
            int row = e.getFirstRow();
            if (row >= 0 && row < modeloTabla.getRowCount() && e.getColumn() == 3) {
                Object val = modeloTabla.getValueAt(row, 3);
                int max = (Integer) modeloTabla.getValueAt(row, 2);
                int cant = val instanceof Number n ? n.intValue() : 1;
                cant = Math.max(1, Math.min(max, cant));
                if (!Integer.valueOf(cant).equals(val)) {
                    modeloTabla.setValueAt(cant, row, 3);
                }
            }
            actualizarEstadoYValidacion();
        });

        JScrollPane scrollItems = new JScrollPane(tblItems);
        scrollItems.setPreferredSize(new Dimension(540, 170));

        JPanel pnlOpciones = new JPanel(new GridBagLayout());
        pnlOpciones.setOpaque(false);
        GridBagConstraints gc = new GridBagConstraints();
        gc.insets = new Insets(5, 4, 5, 4);
        gc.anchor = GridBagConstraints.WEST;
        gc.fill = GridBagConstraints.HORIZONTAL;

        rbCuentaIndependiente = new JRadioButton("Cuenta independiente lista para cobrar (sin ocupar otra mesa)", true);
        rbCuentaIndependiente.setOpaque(false);
        rbCuentaIndependiente.setFont(new Font("Segoe UI", Font.BOLD, 12));
        rbMesaLibre = new JRadioButton("Enviar ítems separados a una mesa libre:", false);
        rbMesaLibre.setOpaque(false);
        rbMesaLibre.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        ButtonGroup bg = new ButtonGroup();
        bg.add(rbCuentaIndependiente);
        bg.add(rbMesaLibre);

        gc.gridx = 0; gc.gridy = 0; gc.gridwidth = 2;
        pnlOpciones.add(rbCuentaIndependiente, gc);
        gc.gridy = 1;
        pnlOpciones.add(rbMesaLibre, gc);

        gc.gridwidth = 1; gc.gridy = 2; gc.gridx = 0; gc.weightx = 0.0;
        pnlOpciones.add(new JLabel("Sala destino:"), gc);
        cbSalaDestino = new JComboBox<>();
        cbSalaDestino.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        DefaultComboBoxModel<ItemSala> modeloSalas = new DefaultComboBoxModel<>();
        int idxInicial = 0;
        for (int i = 0; i < this.salas.size(); i++) {
            Salas s = this.salas.get(i);
            modeloSalas.addElement(new ItemSala(s.getId(), s.getNombre(), s.getMesas()));
            if (s.getId() == idSalaOrigen) idxInicial = i;
        }
        cbSalaDestino.setModel(modeloSalas);
        if (modeloSalas.getSize() > 0) cbSalaDestino.setSelectedIndex(idxInicial);
        cbSalaDestino.setEnabled(false);
        gc.gridx = 1; gc.weightx = 1.0;
        pnlOpciones.add(cbSalaDestino, gc);

        gc.gridy = 3; gc.gridx = 0; gc.weightx = 0.0;
        pnlOpciones.add(new JLabel("Mesa libre:"), gc);
        cbMesaDestino = new JComboBox<>();
        cbMesaDestino.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        cbMesaDestino.setEnabled(false);
        gc.gridx = 1; gc.weightx = 1.0;
        pnlOpciones.add(cbMesaDestino, gc);

        gc.gridy = 4; gc.gridx = 0; gc.weightx = 0.0;
        pnlOpciones.add(new JLabel("Motivo (opcional):"), gc);
        txtMotivo = new JTextField();
        txtMotivo.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        gc.gridx = 1; gc.weightx = 1.0;
        pnlOpciones.add(txtMotivo, gc);

        gc.gridy = 5; gc.gridx = 0; gc.gridwidth = 2;
        chkAbrirCobro = new JCheckBox("Abrir cobro de la nueva cuenta inmediatamente", true);
        chkAbrirCobro.setOpaque(false);
        chkAbrirCobro.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        pnlOpciones.add(chkAbrirCobro, gc);

        gc.gridy = 6;
        lblEstado = new JLabel(" ");
        lblEstado.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        lblEstado.setForeground(new Color(180, 40, 40));
        pnlOpciones.add(lblEstado, gc);

        JPanel pnlCentro = new JPanel(new BorderLayout(0, 10));
        pnlCentro.setOpaque(false);
        pnlCentro.add(scrollItems, BorderLayout.CENTER);
        pnlCentro.add(pnlOpciones, BorderLayout.SOUTH);
        root.add(pnlCentro, BorderLayout.CENTER);

        JPanel pnlBotones = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        pnlBotones.setOpaque(false);
        btnCancelar = new JButton("Cancelar");
        btnCancelar.setPreferredSize(new Dimension(100, 34));
        btnCancelar.addActionListener(e -> dispose());

        btnConfirmar = new JButton("Dividir cuenta");
        btnConfirmar.setFont(new Font("Segoe UI", Font.BOLD, 12));
        btnConfirmar.setPreferredSize(new Dimension(155, 34));
        Sistema.botonSolido(btnConfirmar, IconosSistema.TEAL_MARCA, Color.WHITE);
        btnConfirmar.setCursor(new Cursor(Cursor.HAND_CURSOR));
        btnConfirmar.setEnabled(false);
        btnConfirmar.addActionListener(e -> confirmarDivisionAsync());

        pnlBotones.add(btnCancelar);
        pnlBotones.add(btnConfirmar);
        root.add(pnlBotones, BorderLayout.SOUTH);

        setContentPane(root);
        getRootPane().registerKeyboardAction(e -> dispose(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        getRootPane().setDefaultButton(btnConfirmar);

        rbCuentaIndependiente.addActionListener(e -> {
            cbSalaDestino.setEnabled(false);
            cbMesaDestino.setEnabled(false);
            chkAbrirCobro.setSelected(true);
            actualizarEstadoYValidacion();
        });
        rbMesaLibre.addActionListener(e -> {
            cbSalaDestino.setEnabled(true);
            chkAbrirCobro.setSelected(false);
            cargarMesasLibresAsync();
        });
        cbSalaDestino.addActionListener(e -> {
            if (rbMesaLibre.isSelected()) cargarMesasLibresAsync();
        });

        pack();
        setMinimumSize(new Dimension(580, 490));
        setLocationRelativeTo(owner);
    }

    private void cargarMesasLibresAsync() {
        ItemSala sala = (ItemSala) cbSalaDestino.getSelectedItem();
        if (sala == null) return;
        final long token = tokenCarga.incrementAndGet();
        cbMesaDestino.setEnabled(false);
        btnConfirmar.setEnabled(false);
        lblEstado.setForeground(new Color(60, 90, 95));
        lblEstado.setText("Consultando mesas libres...");

        new SwingWorker<List<Integer>, Void>() {
            @Override
            protected List<Integer> doInBackground() {
                Map<Integer, Integer> occ = proveedorOcupacion.apply(sala.id());
                Map<Integer, Integer> mapa = occ != null ? occ : Map.of();
                List<Integer> libres = new ArrayList<>();
                for (int n = 1; n <= sala.mesas(); n++) {
                    if (sala.id() == idSalaOrigen && n == numeroMesaOrigen) continue;
                    if (mapa.getOrDefault(n, 0) <= 0) libres.add(n);
                }
                return libres;
            }

            @Override
            protected void done() {
                if (token != tokenCarga.get()) return;
                try {
                    List<Integer> libres = get();
                    DefaultComboBoxModel<ItemMesaLibre> m = new DefaultComboBoxModel<>();
                    for (Integer n : libres) m.addElement(new ItemMesaLibre(n));
                    cbMesaDestino.setModel(m);
                    cbMesaDestino.setEnabled(rbMesaLibre.isSelected() && !libres.isEmpty());
                    actualizarEstadoYValidacion();
                } catch (Exception ex) {
                    Throwable c = ex.getCause() != null ? ex.getCause() : ex;
                    lblEstado.setForeground(new Color(180, 40, 40));
                    lblEstado.setText("Error cargando mesas libres: " + c.getMessage());
                }
            }
        }.execute();
    }

    private List<ItemTransferenciaDto> recopilarItems() {
        if (tblItems.isEditing() && tblItems.getCellEditor() != null) {
            tblItems.getCellEditor().stopCellEditing();
        }
        List<ItemTransferenciaDto> lista = new ArrayList<>();
        for (int i = 0; i < modeloTabla.getRowCount() && i < detallesValidos.size(); i++) {
            if (!Boolean.TRUE.equals(modeloTabla.getValueAt(i, 0))) continue;
            Object val = modeloTabla.getValueAt(i, 3);
            int max = detallesValidos.get(i).getCantidad();
            int cant = val instanceof Number n ? n.intValue() : 1;
            cant = Math.max(1, Math.min(max, cant));
            lista.add(new ItemTransferenciaDto(detallesValidos.get(i).getId(), cant));
        }
        return lista;
    }

    private void actualizarEstadoYValidacion() {
        List<ItemTransferenciaDto> sel = recopilarItems();
        int unidadesSel = sel.stream().mapToInt(ItemTransferenciaDto::cantidad).sum();
        if (sel.isEmpty()) {
            lblEstado.setText(" ");
            btnConfirmar.setEnabled(false);
            return;
        }
        if (unidadesSel >= totalUnidadesOrigen) {
            lblEstado.setForeground(new Color(180, 95, 20));
            lblEstado.setText("La cuenta original debe conservar al menos un ítem.");
            btnConfirmar.setEnabled(false);
            return;
        }
        if (rbMesaLibre.isSelected() && cbMesaDestino.getItemCount() == 0) {
            lblEstado.setForeground(new Color(180, 95, 20));
            lblEstado.setText("No hay mesas libres en la sala seleccionada.");
            btnConfirmar.setEnabled(false);
            return;
        }
        lblEstado.setText(" ");
        btnConfirmar.setEnabled(!ejecutando);
    }

    private void confirmarDivisionAsync() {
        if (ejecutando) return;
        List<ItemTransferenciaDto> items = recopilarItems();
        int unidadesSel = items.stream().mapToInt(ItemTransferenciaDto::cantidad).sum();
        if (items.isEmpty() || unidadesSel >= totalUnidadesOrigen) {
            actualizarEstadoYValidacion();
            return;
        }
        Integer idSalaDest = null;
        Integer numMesaDest = null;
        if (rbMesaLibre.isSelected()) {
            ItemSala s = (ItemSala) cbSalaDestino.getSelectedItem();
            ItemMesaLibre m = (ItemMesaLibre) cbMesaDestino.getSelectedItem();
            if (s == null || m == null) {
                actualizarEstadoYValidacion();
                return;
            }
            idSalaDest = s.id();
            numMesaDest = m.numero();
        }
        String motivo = txtMotivo.getText() == null ? "" : txtMotivo.getText().trim();

        ejecutando = true;
        btnConfirmar.setEnabled(false);
        btnCancelar.setEnabled(false);
        lblEstado.setForeground(new Color(15, 110, 120));
        lblEstado.setText("Dividiendo cuenta...");

        final Integer fSala = idSalaDest;
        final Integer fMesa = numMesaDest;
        new SwingWorker<ResultadoDividirCuentaDto, Void>() {
            @Override
            protected ResultadoDividirCuentaDto doInBackground() {
                return ejecutor.ejecutar(items, fSala, fMesa, motivo);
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
                    lblEstado.setText(c.getMessage() != null ? c.getMessage() : "No se pudo dividir la cuenta.");
                    btnCancelar.setEnabled(true);
                    actualizarEstadoYValidacion();
                }
            }
        }.execute();
    }

    public ResultadoDividirCuentaDto getResultado() {
        return resultado;
    }

    public boolean debeAbrirCobroInmediato() {
        return chkAbrirCobro.isSelected();
    }

    // --- Accesores de prueba ---
    void seleccionarItemParaTest(int fila, boolean marcado, int cantidad) {
        modeloTabla.setValueAt(marcado, fila, 0);
        modeloTabla.setValueAt(cantidad, fila, 3);
        actualizarEstadoYValidacion();
    }

    void dispararConfirmarParaTest() {
        confirmarDivisionAsync();
    }

    boolean isConfirmarHabilitado() {
        return btnConfirmar.isEnabled();
    }

    String getMensajeEstado() {
        return lblEstado.getText();
    }
}
