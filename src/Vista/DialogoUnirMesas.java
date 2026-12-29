package Vista;

import Modelo.PedidosRepositorio;
import Modelo.Salas;
import com.restaurante.shared.dto.ResultadoUnirMesasDto;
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
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.SwingWorker;

/**
 * Diálogo modal para unir/fusionar una cuenta pendiente (origen) dentro de otra mesa ocupada (destino).
 * Toda E/S ocurre fuera del EDT con control de secuencia para evitar carreras al cambiar de sala.
 */
public final class DialogoUnirMesas extends JDialog {

    @FunctionalInterface
    public interface EjecutorUnirMesas {
        ResultadoUnirMesasDto ejecutar(int idPedidoDestino, String motivo);
    }

    @FunctionalInterface
    public interface EjecutorUnirMesasConModo {
        ResultadoUnirMesasDto ejecutar(int idPedidoDestino, String motivo, boolean mantenerMesaOrigenOcupada);
    }

    private record ItemSala(int id, String nombre, int mesas) {
        @Override
        public String toString() {
            return nombre + " (" + mesas + ")";
        }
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
    private final String nombreSalaOrigen;
    private final int numeroMesaOrigen;
    private final List<Salas> salas;
    private final Function<Integer, Map<Integer, PedidosRepositorio.InfoMesaResumen>> proveedorOcupacion;
    private final EjecutorUnirMesasConModo ejecutor;

    private final JLabel lblOrigen;
    private final JComboBox<ItemSala> cbSalaDestino;
    private final JComboBox<ItemMesaOcupada> cbMesaDestino;
    private final JTextField txtMotivo;
    private final JCheckBox chkMantenerOcupada;
    private final JCheckBox chkAvisarCocina;
    private final JLabel lblEstado;
    private final JButton btnCancelar;
    private final JButton btnConfirmar;

    private ResultadoUnirMesasDto resultado;
    private boolean ejecutando = false;
    private final AtomicLong tokenCarga = new AtomicLong(0);

    public DialogoUnirMesas(
            Window owner,
            int idPedidoOrigen,
            int idSalaOrigen,
            String nombreSalaOrigen,
            int numeroMesaOrigen,
            boolean tieneComandasEnviadas,
            List<Salas> salas,
            Function<Integer, Map<Integer, PedidosRepositorio.InfoMesaResumen>> proveedorOcupacion,
            EjecutorUnirMesas ejecutor) {
        this(owner, idPedidoOrigen, idSalaOrigen, nombreSalaOrigen, numeroMesaOrigen, tieneComandasEnviadas,
                salas, proveedorOcupacion,
                (dest, motivo, mantener) -> Objects.requireNonNull(ejecutor, "ejecutor es obligatorio")
                        .ejecutar(dest, motivo));
    }

    public DialogoUnirMesas(
            Window owner,
            int idPedidoOrigen,
            int idSalaOrigen,
            String nombreSalaOrigen,
            int numeroMesaOrigen,
            boolean tieneComandasEnviadas,
            List<Salas> salas,
            Function<Integer, Map<Integer, PedidosRepositorio.InfoMesaResumen>> proveedorOcupacion,
            EjecutorUnirMesasConModo ejecutor) {
        super(owner, "Unir / fusionar mesas", ModalityType.APPLICATION_MODAL);
        this.idPedidoOrigen = idPedidoOrigen;
        this.idSalaOrigen = idSalaOrigen;
        this.nombreSalaOrigen = nombreSalaOrigen == null || nombreSalaOrigen.isBlank()
                ? ("Sala " + idSalaOrigen) : nombreSalaOrigen.trim();
        this.numeroMesaOrigen = numeroMesaOrigen;
        this.salas = salas == null ? List.of() : List.copyOf(salas);
        this.proveedorOcupacion = Objects.requireNonNull(proveedorOcupacion, "proveedorOcupacion es obligatorio");
        this.ejecutor = Objects.requireNonNull(ejecutor, "ejecutor es obligatorio");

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

        JLabel lblTitulo = new JLabel("Unir cuenta actual con otra mesa ocupada");
        lblTitulo.setFont(new Font("Segoe UI", Font.BOLD, 15));
        lblTitulo.setForeground(new Color(15, 65, 75));
        pnlHeader.add(lblTitulo, BorderLayout.NORTH);

        lblOrigen = new JLabel();
        lblOrigen.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        lblOrigen.setForeground(new Color(45, 70, 75));
        pnlHeader.add(lblOrigen, BorderLayout.CENTER);
        root.add(pnlHeader, BorderLayout.NORTH);

        JPanel pnlForm = new JPanel(new GridBagLayout());
        pnlForm.setOpaque(false);
        GridBagConstraints gc = new GridBagConstraints();
        gc.insets = new Insets(6, 4, 6, 4);
        gc.anchor = GridBagConstraints.WEST;
        gc.fill = GridBagConstraints.HORIZONTAL;

        gc.gridx = 0; gc.gridy = 0; gc.weightx = 0.0;
        JLabel lblSala = new JLabel("Sala destino:");
        lblSala.setFont(new Font("Segoe UI", Font.BOLD, 12));
        pnlForm.add(lblSala, gc);

        cbSalaDestino = new JComboBox<>();
        cbSalaDestino.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        cbSalaDestino.setPreferredSize(new Dimension(280, 32));
        DefaultComboBoxModel<ItemSala> modeloSalas = new DefaultComboBoxModel<>();
        int indiceInicial = 0;
        for (int i = 0; i < this.salas.size(); i++) {
            Salas s = this.salas.get(i);
            modeloSalas.addElement(new ItemSala(s.getId(), s.getNombre(), s.getMesas()));
            if (s.getId() == idSalaOrigen) indiceInicial = i;
        }
        cbSalaDestino.setModel(modeloSalas);
        if (modeloSalas.getSize() > 0) cbSalaDestino.setSelectedIndex(indiceInicial);
        gc.gridx = 1; gc.weightx = 1.0;
        pnlForm.add(cbSalaDestino, gc);

        gc.gridx = 0; gc.gridy = 1; gc.weightx = 0.0;
        JLabel lblMesa = new JLabel("Mesa destino:");
        lblMesa.setFont(new Font("Segoe UI", Font.BOLD, 12));
        pnlForm.add(lblMesa, gc);

        cbMesaDestino = new JComboBox<>();
        cbMesaDestino.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        cbMesaDestino.setPreferredSize(new Dimension(280, 32));
        gc.gridx = 1; gc.weightx = 1.0;
        pnlForm.add(cbMesaDestino, gc);

        gc.gridx = 0; gc.gridy = 2; gc.weightx = 0.0;
        JLabel lblMotivo = new JLabel("Motivo (opcional):");
        lblMotivo.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        pnlForm.add(lblMotivo, gc);

        txtMotivo = new JTextField();
        txtMotivo.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        txtMotivo.setPreferredSize(new Dimension(280, 32));
        txtMotivo.setToolTipText("Opcional: ej. dos grupos se juntaron en una sola cuenta (máx. 200 caracteres)");
        gc.gridx = 1; gc.weightx = 1.0;
        pnlForm.add(txtMotivo, gc);

        gc.gridx = 0; gc.gridy = 3; gc.gridwidth = 2; gc.insets = new Insets(10, 4, 2, 4);
        chkMantenerOcupada = new JCheckBox("Mantener mesa origen ocupada (unión física hasta cobrar)", true);
        chkMantenerOcupada.setFont(new Font("Segoe UI", Font.BOLD, 12));
        chkMantenerOcupada.setForeground(new Color(74, 20, 140));
        chkMantenerOcupada.setOpaque(false);
        chkMantenerOcupada.setToolTipText(
                "Marcado: la mesa origen sigue ocupada físicamente hasta que se pague la cuenta principal. "
                        + "Desmarcado: la mesa origen queda libre de inmediato.");
        chkMantenerOcupada.addActionListener(e -> actualizarEtiquetaOrigen());
        pnlForm.add(chkMantenerOcupada, gc);
        actualizarEtiquetaOrigen();

        gc.gridx = 0; gc.gridy = 4; gc.gridwidth = 2; gc.insets = new Insets(4, 4, 4, 4);
        chkAvisarCocina = new JCheckBox("Avisar a cocina/barra (imprimir ticket)");
        chkAvisarCocina.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        chkAvisarCocina.setOpaque(false);
        chkAvisarCocina.setSelected(tieneComandasEnviadas);
        chkAvisarCocina.setEnabled(tieneComandasEnviadas);
        chkAvisarCocina.setToolTipText(tieneComandasEnviadas
                ? "Imprime un ticket corto informando a cocina/barra que las mesas se fusionaron"
                : "No hay comandas enviadas a cocina/barra para avisar");
        pnlForm.add(chkAvisarCocina, gc);

        gc.gridx = 0; gc.gridy = 5; gc.gridwidth = 2; gc.insets = new Insets(4, 4, 2, 4);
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

        btnConfirmar = new JButton("Unir cuentas");
        btnConfirmar.setFont(new Font("Segoe UI", Font.BOLD, 12));
        btnConfirmar.setPreferredSize(new Dimension(150, 34));
        Sistema.botonSolido(btnConfirmar, IconosSistema.TEAL_MARCA, Color.WHITE);
        btnConfirmar.setCursor(new Cursor(Cursor.HAND_CURSOR));
        btnConfirmar.setEnabled(false);
        btnConfirmar.addActionListener(e -> confirmarFusionAsync());

        pnlBotones.add(btnCancelar);
        pnlBotones.add(btnConfirmar);
        root.add(pnlBotones, BorderLayout.SOUTH);

        setContentPane(root);
        getRootPane().registerKeyboardAction(e -> dispose(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        getRootPane().setDefaultButton(btnConfirmar);

        cbSalaDestino.addActionListener(e -> cargarMesasOcupadasAsync());

        pack();
        setMinimumSize(new Dimension(510, 330));
        setLocationRelativeTo(owner);

        cargarMesasOcupadasAsync();
    }

    private void actualizarEtiquetaOrigen() {
        String sufijo = chkMantenerOcupada != null && chkMantenerOcupada.isSelected()
                ? "y seguirá ocupada hasta cobrar"
                : "y quedará libre";
        lblOrigen.setText("Se absorberá: " + this.nombreSalaOrigen + " · Mesa " + numeroMesaOrigen
                + " (Pedido #" + idPedidoOrigen + ") " + sufijo);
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
            if (info == null || info.idPedido() <= 0) continue;
            if (info.idPedido() == idPedidoOrigen) continue;
            if (sala.id() == idSalaOrigen && e.getKey() == numeroMesaOrigen) continue;
            res.add(new ItemMesaOcupada(e.getKey(), info.idPedido(), info.totalUsd()));
        }
        res.sort(Comparator.comparingInt(ItemMesaOcupada::numeroMesa));
        return res;
    }

    private void aplicarMesasOcupadas(List<ItemMesaOcupada> items, String error) {
        DefaultComboBoxModel<ItemMesaOcupada> modelo = new DefaultComboBoxModel<>();
        for (ItemMesaOcupada item : items) {
            modelo.addElement(item);
        }
        cbMesaDestino.setModel(modelo);
        if (error != null && !error.isBlank()) {
            lblEstado.setForeground(new Color(180, 40, 40));
            lblEstado.setText(error);
            cbMesaDestino.setEnabled(false);
            btnConfirmar.setEnabled(false);
        } else if (items.isEmpty()) {
            lblEstado.setForeground(new Color(180, 95, 20));
            lblEstado.setText("No hay otras mesas ocupadas en esta sala.");
            cbMesaDestino.setEnabled(false);
            btnConfirmar.setEnabled(false);
        } else {
            lblEstado.setText(" ");
            cbMesaDestino.setEnabled(!ejecutando);
            btnConfirmar.setEnabled(!ejecutando);
        }
    }

    private void confirmarFusionAsync() {
        if (ejecutando) return;
        ItemMesaOcupada dest = (ItemMesaOcupada) cbMesaDestino.getSelectedItem();
        if (dest == null) {
            lblEstado.setForeground(new Color(180, 40, 40));
            lblEstado.setText("Seleccione una mesa ocupada destino.");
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
        chkMantenerOcupada.setEnabled(false);
        btnConfirmar.setEnabled(false);
        btnCancelar.setEnabled(false);
        lblEstado.setForeground(new Color(15, 110, 120));
        lblEstado.setText("Uniendo cuentas...");

        final int idPedDest = dest.idPedido();
        final boolean mantenerOcupada = chkMantenerOcupada.isSelected();
        new SwingWorker<ResultadoUnirMesasDto, Void>() {
            @Override
            protected ResultadoUnirMesasDto doInBackground() {
                return ejecutor.ejecutar(idPedDest, motivo, mantenerOcupada);
            }

            @Override
            protected void done() {
                ejecutando = false;
                try {
                    resultado = get();
                    dispose();
                } catch (Exception ex) {
                    Throwable causa = ex.getCause() != null ? ex.getCause() : ex;
                    String msg = causa.getMessage() != null && !causa.getMessage().isBlank()
                            ? causa.getMessage() : "No se pudieron unir las mesas.";
                    lblEstado.setForeground(new Color(180, 40, 40));
                    lblEstado.setText(msg);
                    cbSalaDestino.setEnabled(true);
                    cbMesaDestino.setEnabled(cbMesaDestino.getItemCount() > 0);
                    txtMotivo.setEnabled(true);
                    chkMantenerOcupada.setEnabled(true);
                    btnConfirmar.setEnabled(cbMesaDestino.getItemCount() > 0);
                    btnCancelar.setEnabled(true);
                }
            }
        }.execute();
    }

    public ResultadoUnirMesasDto getResultado() {
        return resultado;
    }

    public boolean debeAvisarCocina() {
        return chkAvisarCocina.isEnabled() && chkAvisarCocina.isSelected();
    }

    public boolean isMantenerMesaOrigenOcupada() {
        return chkMantenerOcupada.isSelected();
    }

    void setMantenerMesaOrigenOcupadaParaTest(boolean mantener) {
        chkMantenerOcupada.setSelected(mantener);
        actualizarEtiquetaOrigen();
    }

    // --- Accesores de prueba ---
    void cargarMesasOcupadasSincronoParaTest() {
        ItemSala sala = (ItemSala) cbSalaDestino.getSelectedItem();
        if (sala == null) aplicarMesasOcupadas(List.of(), "No hay salas disponibles.");
        else aplicarMesasOcupadas(calcularMesasOcupadas(sala), null);
    }

    void seleccionarSalaParaTest(int idSala) {
        for (int i = 0; i < cbSalaDestino.getItemCount(); i++) {
            if (cbSalaDestino.getItemAt(i).id() == idSala) {
                cbSalaDestino.setSelectedIndex(i);
                return;
            }
        }
    }

    void setMotivoParaTest(String motivo) {
        txtMotivo.setText(motivo);
    }

    void dispararConfirmarParaTest() {
        confirmarFusionAsync();
    }

    String getTextoOrigen() {
        return lblOrigen.getText();
    }

    List<Integer> getIdsPedidosDestinoMostrados() {
        List<Integer> ids = new ArrayList<>();
        for (int i = 0; i < cbMesaDestino.getItemCount(); i++) {
            ids.add(cbMesaDestino.getItemAt(i).idPedido());
        }
        return ids;
    }

    boolean isAvisarCocinaSeleccionado() {
        return chkAvisarCocina.isSelected();
    }

    boolean isConfirmarHabilitado() {
        return btnConfirmar.isEnabled();
    }

    String getMensajeEstado() {
        return lblEstado.getText();
    }
}
