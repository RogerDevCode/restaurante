package Vista;

import Modelo.DetallePedido;
import Modelo.PedidosRepositorio;
import Modelo.Salas;
import com.restaurante.shared.dto.ItemTransferenciaDto;
import com.restaurante.shared.dto.ResultadoTransferirItemsDto;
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
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;
import javax.swing.BorderFactory;
import javax.swing.DefaultComboBoxModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.SwingWorker;
import javax.swing.table.DefaultTableModel;

/**
 * Diálogo modal para transferir ítems seleccionados (línea completa o cantidad parcial)
 * desde una cuenta pendiente hacia otra mesa ocupada. Toda E/S ocurre fuera del EDT.
 */
public final class DialogoTransferirItems extends JDialog {

    @FunctionalInterface
    public interface EjecutorTransferirItems {
        ResultadoTransferirItemsDto ejecutar(int idPedidoDestino, List<ItemTransferenciaDto> items, String motivo);
    }

    private record ItemSala(int id, String nombre, int mesas) {
        @Override public String toString() { return nombre + " (" + mesas + ")"; }
    }

    private record ItemMesaOcupada(int numeroMesa, int idPedido, BigDecimal totalUsd) {
        @Override
        public String toString() {
            String totalTxt = totalUsd != null ? (" · $" + totalUsd.toPlainString()) : "";
            return "Mesa " + numeroMesa + " (Pedido #" + idPedido + totalTxt + ")";
        }
    }

    private final int idPedidoOrigen;
    private final int idSalaOrigen;
    private final int numeroMesaOrigen;
    private final List<DetallePedido> detallesOrigen;
    private final List<Salas> salas;
    private final Function<Integer, Map<Integer, PedidosRepositorio.InfoMesaResumen>> proveedorOcupacion;
    private final EjecutorTransferirItems ejecutor;

    private final DefaultTableModel modeloTabla;
    private final JTable tblItems;
    private final JComboBox<ItemSala> cbSalaDestino;
    private final JComboBox<ItemMesaOcupada> cbMesaDestino;
    private final JTextField txtMotivo;
    private final JCheckBox chkAvisarCocina;
    private final JLabel lblEstado;
    private final JButton btnCancelar;
    private final JButton btnConfirmar;

    private ResultadoTransferirItemsDto resultado;
    private boolean ejecutando = false;
    private final AtomicLong tokenCarga = new AtomicLong(0);

    public DialogoTransferirItems(
            Window owner,
            int idPedidoOrigen,
            int idSalaOrigen,
            String nombreSalaOrigen,
            int numeroMesaOrigen,
            List<DetallePedido> detallesOrigen,
            boolean tieneComandasEnviadas,
            List<Salas> salas,
            Function<Integer, Map<Integer, PedidosRepositorio.InfoMesaResumen>> proveedorOcupacion,
            EjecutorTransferirItems ejecutor) {
        super(owner, "Transferir ítems entre mesas", ModalityType.APPLICATION_MODAL);
        this.idPedidoOrigen = idPedidoOrigen;
        this.idSalaOrigen = idSalaOrigen;
        String salaTxt = nombreSalaOrigen == null || nombreSalaOrigen.isBlank()
                ? ("Sala " + idSalaOrigen) : nombreSalaOrigen.trim();
        this.numeroMesaOrigen = numeroMesaOrigen;
        this.detallesOrigen = detallesOrigen == null ? List.of() : List.copyOf(detallesOrigen);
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
        JLabel lblTitulo = new JLabel("Seleccionar ítems a transferir");
        lblTitulo.setFont(new Font("Segoe UI", Font.BOLD, 15));
        lblTitulo.setForeground(new Color(15, 65, 75));
        JLabel lblOrigen = new JLabel("Origen: " + salaTxt + " · Mesa " + numeroMesaOrigen
                + " (Pedido #" + idPedidoOrigen + ")");
        lblOrigen.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        pnlHeader.add(lblTitulo, BorderLayout.NORTH);
        pnlHeader.add(lblOrigen, BorderLayout.CENTER);
        root.add(pnlHeader, BorderLayout.NORTH);

        // Tabla de ítems seleccionables con cantidad parcial
        modeloTabla = new DefaultTableModel(
                new String[]{"Mover", "Plato / Bebida", "Disp.", "Cant. a mover"}, 0) {
            @Override
            public Class<?> getColumnClass(int columnIndex) {
                return switch (columnIndex) {
                    case 0 -> Boolean.class;
                    case 2, 3 -> Integer.class;
                    default -> String.class;
                };
            }
            @Override
            public boolean isCellEditable(int row, int column) {
                return !ejecutando && (column == 0 || column == 3);
            }
        };
        for (DetallePedido d : this.detallesOrigen) {
            if (d.getId() <= 0 || d.getCantidad() <= 0) continue;
            modeloTabla.addRow(new Object[]{Boolean.FALSE, d.getNombre(), d.getCantidad(), d.getCantidad()});
        }

        tblItems = new JTable(modeloTabla);
        tblItems.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        tblItems.setRowHeight(28);
        tblItems.getColumnModel().getColumn(0).setMinWidth(64);
        tblItems.getColumnModel().getColumn(0).setMaxWidth(78);
        tblItems.getColumnModel().getColumn(2).setMinWidth(58);
        tblItems.getColumnModel().getColumn(2).setMaxWidth(74);
        tblItems.getColumnModel().getColumn(3).setMinWidth(115);
        tblItems.getColumnModel().getColumn(3).setMaxWidth(135);
        modeloTabla.addTableModelListener(e -> {
            int row = e.getFirstRow();
            if (row >= 0 && row < modeloTabla.getRowCount() && e.getColumn() == 3) {
                Object valObj = modeloTabla.getValueAt(row, 3);
                int max = (Integer) modeloTabla.getValueAt(row, 2);
                int cant = valObj instanceof Number n ? n.intValue() : 1;
                if (cant < 1) cant = 1;
                if (cant > max) cant = max;
                if (!Integer.valueOf(cant).equals(valObj)) {
                    modeloTabla.setValueAt(cant, row, 3);
                }
            }
            actualizarEstadoConfirmar();
        });

        JScrollPane scrollItems = new JScrollPane(tblItems);
        scrollItems.setPreferredSize(new Dimension(540, 175));

        // Controles de destino debajo de la tabla
        JPanel pnlDestino = new JPanel(new GridBagLayout());
        pnlDestino.setOpaque(false);
        GridBagConstraints gc = new GridBagConstraints();
        gc.insets = new Insets(5, 4, 5, 4);
        gc.anchor = GridBagConstraints.WEST;
        gc.fill = GridBagConstraints.HORIZONTAL;

        gc.gridx = 0; gc.gridy = 0; gc.weightx = 0.0;
        pnlDestino.add(new JLabel("Sala destino:"), gc);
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
        gc.gridx = 1; gc.weightx = 1.0;
        pnlDestino.add(cbSalaDestino, gc);

        gc.gridx = 0; gc.gridy = 1; gc.weightx = 0.0;
        pnlDestino.add(new JLabel("Mesa destino:"), gc);
        cbMesaDestino = new JComboBox<>();
        cbMesaDestino.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        gc.gridx = 1; gc.weightx = 1.0;
        pnlDestino.add(cbMesaDestino, gc);

        gc.gridx = 0; gc.gridy = 2; gc.weightx = 0.0;
        pnlDestino.add(new JLabel("Motivo (opcional):"), gc);
        txtMotivo = new JTextField();
        txtMotivo.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        gc.gridx = 1; gc.weightx = 1.0;
        pnlDestino.add(txtMotivo, gc);

        gc.gridx = 0; gc.gridy = 3; gc.gridwidth = 2;
        chkAvisarCocina = new JCheckBox("Avisar a cocina/barra (imprimir ticket)");
        chkAvisarCocina.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        chkAvisarCocina.setOpaque(false);
        chkAvisarCocina.setSelected(tieneComandasEnviadas);
        chkAvisarCocina.setEnabled(tieneComandasEnviadas);
        pnlDestino.add(chkAvisarCocina, gc);

        gc.gridx = 0; gc.gridy = 4; gc.gridwidth = 2;
        lblEstado = new JLabel(" ");
        lblEstado.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        lblEstado.setForeground(new Color(180, 40, 40));
        pnlDestino.add(lblEstado, gc);

        JPanel pnlCentro = new JPanel(new BorderLayout(0, 10));
        pnlCentro.setOpaque(false);
        pnlCentro.add(scrollItems, BorderLayout.CENTER);
        pnlCentro.add(pnlDestino, BorderLayout.SOUTH);
        root.add(pnlCentro, BorderLayout.CENTER);

        JPanel pnlBotones = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        pnlBotones.setOpaque(false);
        btnCancelar = new JButton("Cancelar");
        btnCancelar.setPreferredSize(new Dimension(100, 34));
        btnCancelar.addActionListener(e -> dispose());

        btnConfirmar = new JButton("Transferir ítems");
        btnConfirmar.setFont(new Font("Segoe UI", Font.BOLD, 12));
        btnConfirmar.setPreferredSize(new Dimension(160, 34));
        Sistema.botonSolido(btnConfirmar, IconosSistema.TEAL_MARCA, Color.WHITE);
        btnConfirmar.setCursor(new Cursor(Cursor.HAND_CURSOR));
        btnConfirmar.setEnabled(false);
        btnConfirmar.addActionListener(e -> confirmarTransferenciaAsync());

        pnlBotones.add(btnCancelar);
        pnlBotones.add(btnConfirmar);
        root.add(pnlBotones, BorderLayout.SOUTH);

        setContentPane(root);
        getRootPane().registerKeyboardAction(e -> dispose(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        getRootPane().setDefaultButton(btnConfirmar);

        cbSalaDestino.addActionListener(e -> cargarMesasOcupadasAsync());

        pack();
        setMinimumSize(new Dimension(580, 450));
        setLocationRelativeTo(owner);

        cargarMesasOcupadasAsync();
    }

    private void cargarMesasOcupadasAsync() {
        ItemSala sala = (ItemSala) cbSalaDestino.getSelectedItem();
        if (sala == null) {
            aplicarMesasOcupadas(List.of(), "No hay salas disponibles.");
            return;
        }
        final long token = tokenCarga.incrementAndGet();
        cbMesaDestino.setEnabled(false);
        btnConfirmar.setEnabled(false);
        lblEstado.setForeground(new Color(60, 90, 95));
        lblEstado.setText("Consultando mesas ocupadas...");

        new SwingWorker<List<ItemMesaOcupada>, Void>() {
            @Override
            protected List<ItemMesaOcupada> doInBackground() {
                return calcularMesasOcupadas(sala);
            }

            @Override
            protected void done() {
                if (token != tokenCarga.get()) return;
                try {
                    aplicarMesasOcupadas(get(), null);
                } catch (Exception ex) {
                    Throwable causa = ex.getCause() != null ? ex.getCause() : ex;
                    aplicarMesasOcupadas(List.of(), "No se pudieron cargar mesas: " + causa.getMessage());
                }
            }
        }.execute();
    }

    private List<ItemMesaOcupada> calcularMesasOcupadas(ItemSala sala) {
        Map<Integer, PedidosRepositorio.InfoMesaResumen> occ = proveedorOcupacion.apply(sala.id());
        if (occ == null || occ.isEmpty()) return List.of();
        List<ItemMesaOcupada> res = new ArrayList<>();
        for (Map.Entry<Integer, PedidosRepositorio.InfoMesaResumen> e : occ.entrySet()) {
            PedidosRepositorio.InfoMesaResumen info = e.getValue();
            if (info == null || info.idPedido() <= 0 || info.idPedido() == idPedidoOrigen) continue;
            if (sala.id() == idSalaOrigen && e.getKey() == numeroMesaOrigen) continue;
            res.add(new ItemMesaOcupada(e.getKey(), info.idPedido(), info.totalUsd()));
        }
        res.sort(Comparator.comparingInt(ItemMesaOcupada::numeroMesa));
        return res;
    }

    private void aplicarMesasOcupadas(List<ItemMesaOcupada> items, String error) {
        DefaultComboBoxModel<ItemMesaOcupada> modelo = new DefaultComboBoxModel<>();
        for (ItemMesaOcupada item : items) modelo.addElement(item);
        cbMesaDestino.setModel(modelo);
        if (error != null && !error.isBlank()) {
            lblEstado.setForeground(new Color(180, 40, 40));
            lblEstado.setText(error);
            cbMesaDestino.setEnabled(false);
        } else if (items.isEmpty()) {
            lblEstado.setForeground(new Color(180, 95, 20));
            lblEstado.setText("No hay otras mesas ocupadas en esta sala.");
            cbMesaDestino.setEnabled(false);
        } else {
            lblEstado.setText(" ");
            cbMesaDestino.setEnabled(!ejecutando);
        }
        actualizarEstadoConfirmar();
    }

    private List<ItemTransferenciaDto> recopilarItemsSeleccionados() {
        if (tblItems.isEditing() && tblItems.getCellEditor() != null) {
            tblItems.getCellEditor().stopCellEditing();
        }
        List<ItemTransferenciaDto> lista = new ArrayList<>();
        List<DetallePedido> validos = detallesOrigen.stream()
                .filter(d -> d.getId() > 0 && d.getCantidad() > 0).toList();
        for (int i = 0; i < modeloTabla.getRowCount() && i < validos.size(); i++) {
            boolean marcado = Boolean.TRUE.equals(modeloTabla.getValueAt(i, 0));
            if (!marcado) continue;
            Object val = modeloTabla.getValueAt(i, 3);
            int max = validos.get(i).getCantidad();
            int cant = val instanceof Number n ? n.intValue() : max;
            cant = Math.max(1, Math.min(max, cant));
            lista.add(new ItemTransferenciaDto(validos.get(i).getId(), cant));
        }
        return lista;
    }

    private void actualizarEstadoConfirmar() {
        boolean tieneDestino = cbMesaDestino.getItemCount() > 0;
        boolean tieneItems = false;
        for (int i = 0; i < modeloTabla.getRowCount(); i++) {
            if (Boolean.TRUE.equals(modeloTabla.getValueAt(i, 0))) {
                tieneItems = true;
                break;
            }
        }
        btnConfirmar.setEnabled(!ejecutando && tieneDestino && tieneItems);
    }

    private void confirmarTransferenciaAsync() {
        if (ejecutando) return;
        ItemMesaOcupada dest = (ItemMesaOcupada) cbMesaDestino.getSelectedItem();
        List<ItemTransferenciaDto> items = recopilarItemsSeleccionados();
        if (dest == null || items.isEmpty()) {
            lblEstado.setForeground(new Color(180, 40, 40));
            lblEstado.setText("Seleccione al menos un ítem y una mesa destino.");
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
        lblEstado.setForeground(new Color(15, 110, 120));
        lblEstado.setText("Transfiriendo ítems...");

        final int idPedDest = dest.idPedido();
        new SwingWorker<ResultadoTransferirItemsDto, Void>() {
            @Override
            protected ResultadoTransferirItemsDto doInBackground() {
                return ejecutor.ejecutar(idPedDest, items, motivo);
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
                    lblEstado.setText(causa.getMessage() != null ? causa.getMessage() : "No se pudieron transferir los ítems.");
                    cbSalaDestino.setEnabled(true);
                    cbMesaDestino.setEnabled(cbMesaDestino.getItemCount() > 0);
                    txtMotivo.setEnabled(true);
                    btnCancelar.setEnabled(true);
                    actualizarEstadoConfirmar();
                }
            }
        }.execute();
    }

    public ResultadoTransferirItemsDto getResultado() {
        return resultado;
    }

    public boolean debeAvisarCocina() {
        return chkAvisarCocina.isEnabled() && chkAvisarCocina.isSelected();
    }

    // --- Accesores de prueba ---
    void cargarMesasOcupadasSincronoParaTest() {
        ItemSala sala = (ItemSala) cbSalaDestino.getSelectedItem();
        if (sala == null) aplicarMesasOcupadas(List.of(), "No hay salas disponibles.");
        else aplicarMesasOcupadas(calcularMesasOcupadas(sala), null);
    }

    void seleccionarItemParaTest(int fila, boolean marcado, int cantidad) {
        modeloTabla.setValueAt(marcado, fila, 0);
        modeloTabla.setValueAt(cantidad, fila, 3);
        actualizarEstadoConfirmar();
    }

    void dispararConfirmarParaTest() {
        confirmarTransferenciaAsync();
    }

    boolean isConfirmarHabilitado() {
        return btnConfirmar.isEnabled();
    }

    boolean isAvisarCocinaSeleccionado() {
        return chkAvisarCocina.isSelected();
    }
}
