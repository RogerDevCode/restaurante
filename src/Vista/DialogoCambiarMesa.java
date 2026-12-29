package Vista;

import Modelo.Salas;
import com.restaurante.shared.dto.ResultadoCambiarMesaDto;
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
 * Diálogo modal para trasladar una cuenta pendiente a otra mesa libre (misma sala u otra).
 * Toda E/S (carga de mesas libres y ejecución del cambio) ocurre fuera del EDT.
 */
public final class DialogoCambiarMesa extends JDialog {

    @FunctionalInterface
    public interface EjecutorCambioMesa {
        ResultadoCambiarMesaDto ejecutar(int idSalaDestino, int numeroMesaDestino, String motivo);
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

    private final int idPedido;
    private final int idSalaOrigen;
    private final String nombreSalaOrigen;
    private final int numeroMesaOrigen;
    private final int versionEsperada;
    private final boolean tieneComandasEnviadas;
    private final List<Salas> salas;
    private final Function<Integer, Map<Integer, Integer>> proveedorOcupacion;
    private final EjecutorCambioMesa ejecutor;

    private final JLabel lblOrigen;
    private final JLabel lblAvisoAnexas;
    private final JComboBox<ItemSala> cbSalaDestino;
    private final JComboBox<ItemMesa> cbMesaDestino;
    private final JTextField txtMotivo;
    private final JCheckBox chkAvisarCocina;
    private final JLabel lblEstado;
    private final JButton btnCancelar;
    private final JButton btnConfirmar;

    private ResultadoCambiarMesaDto resultado;
    private boolean ejecutando = false;
    private final java.util.concurrent.atomic.AtomicLong tokenCargaMesas = new java.util.concurrent.atomic.AtomicLong(0);

    public DialogoCambiarMesa(
            Window owner,
            int idPedido,
            int idSalaOrigen,
            String nombreSalaOrigen,
            int numeroMesaOrigen,
            int versionEsperada,
            boolean tieneComandasEnviadas,
            List<Salas> salas,
            Function<Integer, Map<Integer, Integer>> proveedorOcupacion,
            EjecutorCambioMesa ejecutor) {
        this(owner, idPedido, idSalaOrigen, nombreSalaOrigen, numeroMesaOrigen, versionEsperada,
                tieneComandasEnviadas, salas, proveedorOcupacion, ejecutor, List.of());
    }

    public DialogoCambiarMesa(
            Window owner,
            int idPedido,
            int idSalaOrigen,
            String nombreSalaOrigen,
            int numeroMesaOrigen,
            int versionEsperada,
            boolean tieneComandasEnviadas,
            List<Salas> salas,
            Function<Integer, Map<Integer, Integer>> proveedorOcupacion,
            EjecutorCambioMesa ejecutor,
            List<String> codigosMesasAnexas) {
        super(owner, "Cambiar de mesa", ModalityType.APPLICATION_MODAL);
        this.idPedido = idPedido;
        this.idSalaOrigen = idSalaOrigen;
        this.nombreSalaOrigen = nombreSalaOrigen == null || nombreSalaOrigen.isBlank()
                ? ("Sala " + idSalaOrigen) : nombreSalaOrigen.trim();
        this.numeroMesaOrigen = numeroMesaOrigen;
        this.versionEsperada = versionEsperada;
        this.tieneComandasEnviadas = tieneComandasEnviadas;
        this.salas = salas == null ? List.of() : List.copyOf(salas);
        this.proveedorOcupacion = Objects.requireNonNull(proveedorOcupacion, "proveedorOcupacion es obligatorio");
        this.ejecutor = Objects.requireNonNull(ejecutor, "ejecutor es obligatorio");

        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setResizable(false);

        JPanel root = new JPanel(new BorderLayout(12, 12));
        root.setBorder(BorderFactory.createEmptyBorder(16, 18, 14, 18));
        root.setBackground(Color.WHITE);

        // Encabezado con origen destacado
        JPanel pnlHeader = new JPanel(new BorderLayout(4, 4));
        pnlHeader.setBackground(new Color(240, 248, 250));
        pnlHeader.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(180, 215, 222), 1),
                BorderFactory.createEmptyBorder(10, 12, 10, 12)));

        JLabel lblTitulo = new JLabel("Trasladar cuenta a otra mesa libre");
        lblTitulo.setFont(new Font("Segoe UI", Font.BOLD, 15));
        lblTitulo.setForeground(new Color(15, 65, 75));
        pnlHeader.add(lblTitulo, BorderLayout.NORTH);

        lblOrigen = new JLabel("Origen: " + this.nombreSalaOrigen + " · Mesa " + numeroMesaOrigen
                + " (Pedido #" + idPedido + ")");
        lblOrigen.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        lblOrigen.setForeground(new Color(45, 70, 75));
        pnlHeader.add(lblOrigen, BorderLayout.CENTER);

        List<String> anexasLimpias = codigosMesasAnexas == null ? List.of() : codigosMesasAnexas.stream()
                .filter(s -> s != null && !s.isBlank()).map(String::trim).toList();
        if (!anexasLimpias.isEmpty()) {
            String resumen = anexasLimpias.size() <= 4
                    ? String.join(", ", anexasLimpias)
                    : String.join(", ", anexasLimpias.subList(0, 4)) + " (+" + (anexasLimpias.size() - 4) + ")";
            lblAvisoAnexas = new JLabel("Aviso: mesas anexas (" + resumen + ") quedarán libres al trasladar.");
            lblAvisoAnexas.setFont(new Font("Segoe UI", Font.BOLD, 11));
            lblAvisoAnexas.setForeground(new Color(145, 72, 0));
            lblAvisoAnexas.setOpaque(true);
            lblAvisoAnexas.setBackground(new Color(255, 243, 205));
            lblAvisoAnexas.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(new Color(230, 180, 60), 1),
                    BorderFactory.createEmptyBorder(4, 8, 4, 8)));
            pnlHeader.add(lblAvisoAnexas, BorderLayout.SOUTH);
        } else {
            lblAvisoAnexas = new JLabel("");
            lblAvisoAnexas.setVisible(false);
        }

        root.add(pnlHeader, BorderLayout.NORTH);

        // Formulario central
        JPanel pnlForm = new JPanel(new GridBagLayout());
        pnlForm.setOpaque(false);
        GridBagConstraints gc = new GridBagConstraints();
        gc.insets = new Insets(6, 4, 6, 4);
        gc.anchor = GridBagConstraints.WEST;
        gc.fill = GridBagConstraints.HORIZONTAL;

        // Sala destino
        gc.gridx = 0; gc.gridy = 0; gc.weightx = 0.0;
        JLabel lblSala = new JLabel("Sala destino:");
        lblSala.setFont(new Font("Segoe UI", Font.BOLD, 12));
        pnlForm.add(lblSala, gc);

        cbSalaDestino = new JComboBox<>();
        cbSalaDestino.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        cbSalaDestino.setPreferredSize(new Dimension(260, 32));
        DefaultComboBoxModel<ItemSala> modeloSalas = new DefaultComboBoxModel<>();
        int indiceInicial = 0;
        for (int i = 0; i < this.salas.size(); i++) {
            Salas s = this.salas.get(i);
            modeloSalas.addElement(new ItemSala(s.getId(), s.getNombre(), s.getMesas()));
            if (s.getId() == idSalaOrigen) {
                indiceInicial = i;
            }
        }
        cbSalaDestino.setModel(modeloSalas);
        if (modeloSalas.getSize() > 0) {
            cbSalaDestino.setSelectedIndex(indiceInicial);
        }
        gc.gridx = 1; gc.weightx = 1.0;
        pnlForm.add(cbSalaDestino, gc);

        // Mesa destino
        gc.gridx = 0; gc.gridy = 1; gc.weightx = 0.0;
        JLabel lblMesa = new JLabel("Mesa libre:");
        lblMesa.setFont(new Font("Segoe UI", Font.BOLD, 12));
        pnlForm.add(lblMesa, gc);

        cbMesaDestino = new JComboBox<>();
        cbMesaDestino.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        cbMesaDestino.setPreferredSize(new Dimension(260, 32));
        gc.gridx = 1; gc.weightx = 1.0;
        pnlForm.add(cbMesaDestino, gc);

        // Motivo opcional
        gc.gridx = 0; gc.gridy = 2; gc.weightx = 0.0;
        JLabel lblMotivo = new JLabel("Motivo (opcional):");
        lblMotivo.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        pnlForm.add(lblMotivo, gc);

        txtMotivo = new JTextField();
        txtMotivo.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        txtMotivo.setPreferredSize(new Dimension(260, 32));
        txtMotivo.setToolTipText("Opcional: ej. pidieron mesa más grande o cerca de la ventana (máx. 200 caracteres)");
        gc.gridx = 1; gc.weightx = 1.0;
        pnlForm.add(txtMotivo, gc);

        // Checkbox aviso a cocina/barra
        gc.gridx = 0; gc.gridy = 3; gc.gridwidth = 2; gc.insets = new Insets(10, 4, 4, 4);
        chkAvisarCocina = new JCheckBox("Avisar a cocina/barra (imprimir ticket)");
        chkAvisarCocina.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        chkAvisarCocina.setOpaque(false);
        if (tieneComandasEnviadas) {
            chkAvisarCocina.setSelected(true);
            chkAvisarCocina.setEnabled(true);
            chkAvisarCocina.setToolTipText("Imprime un ticket corto informando a cocina/barra el nuevo número de mesa");
        } else {
            chkAvisarCocina.setSelected(false);
            chkAvisarCocina.setEnabled(false);
            chkAvisarCocina.setToolTipText("Esta mesa aún no ha enviado comandas a cocina/barra");
        }
        pnlForm.add(chkAvisarCocina, gc);

        // Estado / mensaje inline
        gc.gridx = 0; gc.gridy = 4; gc.gridwidth = 2; gc.insets = new Insets(4, 4, 2, 4);
        lblEstado = new JLabel(" ");
        lblEstado.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        lblEstado.setForeground(new Color(180, 40, 40));
        pnlForm.add(lblEstado, gc);

        root.add(pnlForm, BorderLayout.CENTER);

        // Botones inferiores
        JPanel pnlBotones = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        pnlBotones.setOpaque(false);

        btnCancelar = new JButton("Cancelar");
        btnCancelar.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        btnCancelar.setPreferredSize(new Dimension(100, 34));
        btnCancelar.setCursor(new Cursor(Cursor.HAND_CURSOR));
        btnCancelar.addActionListener(e -> dispose());

        btnConfirmar = new JButton("Confirmar traslado");
        btnConfirmar.setFont(new Font("Segoe UI", Font.BOLD, 12));
        btnConfirmar.setPreferredSize(new Dimension(160, 34));
        Sistema.botonSolido(btnConfirmar, IconosSistema.TEAL_MARCA, Color.WHITE);
        btnConfirmar.setCursor(new Cursor(Cursor.HAND_CURSOR));
        btnConfirmar.setEnabled(false);
        btnConfirmar.addActionListener(e -> confirmarTrasladoAsync());

        pnlBotones.add(btnCancelar);
        pnlBotones.add(btnConfirmar);
        root.add(pnlBotones, BorderLayout.SOUTH);

        setContentPane(root);
        getRootPane().registerKeyboardAction(e -> dispose(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        getRootPane().setDefaultButton(btnConfirmar);

        cbSalaDestino.addActionListener(e -> cargarMesasLibresAsync());

        pack();
        setMinimumSize(new Dimension(460, 290));
        setLocationRelativeTo(owner);

        cargarMesasLibresAsync();
    }

    private void cargarMesasLibresAsync() {
        ItemSala sala = (ItemSala) cbSalaDestino.getSelectedItem();
        if (sala == null) {
            aplicarMesasLibres(List.of(), "No hay salas disponibles.");
            return;
        }
        final long token = tokenCargaMesas.incrementAndGet();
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
                if (token != tokenCargaMesas.get()) {
                    return;
                }
                try {
                    List<Integer> libres = get();
                    aplicarMesasLibres(libres, null);
                } catch (Exception ex) {
                    Throwable causa = ex.getCause() != null ? ex.getCause() : ex;
                    aplicarMesasLibres(List.of(), "No se pudieron cargar mesas: " + causa.getMessage());
                }
            }
        }.execute();
    }

    private List<Integer> calcularMesasLibres(ItemSala sala) {
        Map<Integer, Integer> ocupacion = proveedorOcupacion.apply(sala.id());
        Map<Integer, Integer> mapa = ocupacion != null ? ocupacion : Map.of();
        List<Integer> libres = new ArrayList<>();
        for (int num = 1; num <= sala.mesas(); num++) {
            boolean esOrigen = (sala.id() == idSalaOrigen && num == numeroMesaOrigen);
            boolean ocupada = mapa.getOrDefault(num, 0) > 0;
            if (!esOrigen && !ocupada) {
                libres.add(num);
            }
        }
        return libres;
    }

    private void aplicarMesasLibres(List<Integer> libres, String error) {
        DefaultComboBoxModel<ItemMesa> modelo = new DefaultComboBoxModel<>();
        for (Integer num : libres) {
            modelo.addElement(new ItemMesa(num));
        }
        cbMesaDestino.setModel(modelo);
        if (error != null && !error.isBlank()) {
            lblEstado.setForeground(new Color(180, 40, 40));
            lblEstado.setText(error);
            cbMesaDestino.setEnabled(false);
            btnConfirmar.setEnabled(false);
        } else if (libres.isEmpty()) {
            lblEstado.setForeground(new Color(180, 95, 20));
            lblEstado.setText("No hay mesas libres en esta sala.");
            cbMesaDestino.setEnabled(false);
            btnConfirmar.setEnabled(false);
        } else {
            lblEstado.setText(" ");
            cbMesaDestino.setEnabled(!ejecutando);
            btnConfirmar.setEnabled(!ejecutando);
        }
    }

    private void confirmarTrasladoAsync() {
        if (ejecutando) return;
        ItemSala sala = (ItemSala) cbSalaDestino.getSelectedItem();
        ItemMesa mesa = (ItemMesa) cbMesaDestino.getSelectedItem();
        if (sala == null || mesa == null) {
            lblEstado.setForeground(new Color(180, 40, 40));
            lblEstado.setText("Seleccione una sala y mesa libre.");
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
        lblEstado.setText("Trasladando cuenta...");

        final int idSalaDest = sala.id();
        final int numMesaDest = mesa.numero();

        new SwingWorker<ResultadoCambiarMesaDto, Void>() {
            @Override
            protected ResultadoCambiarMesaDto doInBackground() {
                return ejecutor.ejecutar(idSalaDest, numMesaDest, motivo);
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
                            ? causa.getMessage() : "No se pudo cambiar de mesa.";
                    lblEstado.setForeground(new Color(180, 40, 40));
                    lblEstado.setText(msg);
                    cbSalaDestino.setEnabled(true);
                    cbMesaDestino.setEnabled(cbMesaDestino.getItemCount() > 0);
                    txtMotivo.setEnabled(true);
                    btnConfirmar.setEnabled(cbMesaDestino.getItemCount() > 0);
                    btnCancelar.setEnabled(true);
                }
            }
        }.execute();
    }

    public ResultadoCambiarMesaDto getResultado() {
        return resultado;
    }

    public boolean debeAvisarCocina() {
        return chkAvisarCocina.isEnabled() && chkAvisarCocina.isSelected();
    }

    // --- Accesores de prueba deterministas (paquete Vista) ---

    void cargarMesasSincronoParaTest() {
        ItemSala sala = (ItemSala) cbSalaDestino.getSelectedItem();
        if (sala == null) {
            aplicarMesasLibres(List.of(), "No hay salas disponibles.");
        } else {
            aplicarMesasLibres(calcularMesasLibres(sala), null);
        }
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
        confirmarTrasladoAsync();
    }

    String getTextoOrigen() {
        return lblOrigen.getText();
    }

    List<Integer> getMesasLibresMostradas() {
        List<Integer> res = new ArrayList<>();
        for (int i = 0; i < cbMesaDestino.getItemCount(); i++) {
            res.add(cbMesaDestino.getItemAt(i).numero());
        }
        return res;
    }

    boolean isAvisarCocinaSeleccionado() {
        return chkAvisarCocina.isSelected();
    }

    boolean isAvisarCocinaHabilitado() {
        return chkAvisarCocina.isEnabled();
    }

    String getTooltipAvisarCocina() {
        return chkAvisarCocina.getToolTipText();
    }

    boolean isConfirmarHabilitado() {
        return btnConfirmar.isEnabled();
    }

    String getMensajeEstado() {
        return lblEstado.getText();
    }

    String getTextoAvisoAnexas() {
        return lblAvisoAnexas != null && lblAvisoAnexas.isVisible() ? lblAvisoAnexas.getText() : "";
    }
}
