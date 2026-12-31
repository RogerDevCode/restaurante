package Vista;

import Servicio.AutorizacionSupervisorContexto;
import Servicio.AutorizadorSupervisor;
import Servicio.PoliticaAcceso;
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
import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;

/**
 * Diálogo modal tipo supermercado para autorización puntual de supervisor (one-shot override).
 * Valida credenciales en segundo plano sin cerrar ni modificar la sesión del operador actual,
 * limpia la contraseña en {@code finally} y cierra con el contexto autorizado o vacío si se cancela.
 */
public final class DialogoAutorizacionSupervisor extends JDialog {

    private static final Color COLOR_BANNER_BG = new Color(254, 243, 199);
    private static final Color COLOR_BANNER_BORDE = new Color(217, 119, 6);
    private static final Color COLOR_TITULO = new Color(146, 64, 14);
    private static final Color COLOR_PRIMARIO = new Color(0, 102, 102);
    private static final String[] MOTIVOS_RAPIDOS = {
            "Cliente se arrepintió",
            "Error de comanda",
            "Sin disponibilidad",
            "Otro"
    };

    private final PoliticaAcceso.Accion accion;
    private final int recursoId;
    private final AutorizadorSupervisor autorizador;
    private final JTextField txtIdentificador;
    private final JPasswordField txtClave;
    private final JTextField txtMotivo;
    private final JLabel lblError;
    private final JButton btnAutorizar;
    private final JButton btnCancelar;
    private AutorizacionSupervisorContexto resultado;

    private DialogoAutorizacionSupervisor(
            Window owner,
            ModalityType modality,
            PoliticaAcceso.Accion accion,
            int recursoId,
            String resumenOperacion,
            String nombreOperadorActual,
            String motivoInicialOpcional,
            AutorizadorSupervisor autorizador
    ) {
        super(owner, "Autorización única de supervisor", modality);
        this.accion = Objects.requireNonNull(accion, "accion es obligatoria");
        this.recursoId = recursoId;
        this.autorizador = Objects.requireNonNull(autorizador, "autorizador es obligatorio");

        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setResizable(false);

        JPanel raiz = new JPanel(new BorderLayout(0, 12));
        raiz.setBackground(Color.WHITE);
        raiz.setBorder(BorderFactory.createEmptyBorder(14, 16, 14, 16));

        // 1. Banner informativo (sesión del operador intacta)
        JPanel banner = new JPanel();
        banner.setLayout(new BoxLayout(banner, BoxLayout.Y_AXIS));
        banner.setBackground(COLOR_BANNER_BG);
        banner.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(COLOR_BANNER_BORDE, 1),
                BorderFactory.createEmptyBorder(10, 12, 10, 12)));

        JLabel lblTitulo = new JLabel("🔑 Autorización única de supervisor");
        lblTitulo.setFont(new Font("Segoe UI", Font.BOLD, 14));
        lblTitulo.setForeground(COLOR_TITULO);
        lblTitulo.setAlignmentX(LEFT_ALIGNMENT);
        banner.add(lblTitulo);
        banner.add(Box.createVerticalStrut(4));

        String operador = (nombreOperadorActual != null && !nombreOperadorActual.isBlank())
                ? nombreOperadorActual.trim() : "operador actual";
        JTextArea txtInfo = AjusteTextoUi.crearTextoEnvolvente(
                "La sesión actual (" + operador + ") se mantendrá activa al terminar.\n"
                        + "Operación: " + (resumenOperacion != null && !resumenOperacion.isBlank()
                        ? resumenOperacion.trim() : accion.etiqueta()),
                new Font("Segoe UI", Font.PLAIN, 12),
                new Color(51, 65, 85));
        txtInfo.setName("lblSupervisorBannerInfo");
        txtInfo.setAlignmentX(LEFT_ALIGNMENT);
        banner.add(txtInfo);
        raiz.add(banner, BorderLayout.NORTH);

        // 2. Formulario central
        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints gc = new GridBagConstraints();
        gc.fill = GridBagConstraints.HORIZONTAL;
        gc.weightx = 1.0;
        gc.gridx = 0;
        gc.insets = new Insets(4, 0, 4, 0);

        int fila = 0;
        gc.gridy = fila++;
        JLabel lblUsr = new JLabel("Usuario o correo del supervisor:");
        lblUsr.setFont(new Font("Segoe UI", Font.BOLD, 12));
        form.add(lblUsr, gc);

        gc.gridy = fila++;
        txtIdentificador = new JTextField();
        txtIdentificador.setName("txtSupervisorIdentificador");
        txtIdentificador.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        txtIdentificador.setPreferredSize(new Dimension(380, EscalaTexto.tamano(34)));
        form.add(txtIdentificador, gc);

        gc.gridy = fila++;
        JLabel lblClave = new JLabel("Contraseña del supervisor:");
        lblClave.setFont(new Font("Segoe UI", Font.BOLD, 12));
        form.add(lblClave, gc);

        gc.gridy = fila++;
        txtClave = new JPasswordField();
        txtClave.setName("txtSupervisorClave");
        txtClave.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        txtClave.setPreferredSize(new Dimension(380, EscalaTexto.tamano(34)));
        form.add(ControlVisibilidadPassword.crearPanelPassword(txtClave, Color.WHITE), gc);

        gc.gridy = fila++;
        JLabel lblMotivo = new JLabel("Motivo (obligatorio para auditoría):");
        lblMotivo.setFont(new Font("Segoe UI", Font.BOLD, 12));
        form.add(lblMotivo, gc);

        gc.gridy = fila++;
        txtMotivo = new JTextField();
        txtMotivo.setName("txtSupervisorMotivo");
        txtMotivo.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        txtMotivo.setPreferredSize(new Dimension(380, EscalaTexto.tamano(34)));
        if (motivoInicialOpcional != null && !motivoInicialOpcional.isBlank()) {
            txtMotivo.setText(motivoInicialOpcional.trim());
        }
        form.add(txtMotivo, gc);

        gc.gridy = fila++;
        JPanel pnlChips = new JPanel(new WrapLayout(FlowLayout.LEFT, 6, 4));
        pnlChips.setOpaque(false);
        for (String chip : MOTIVOS_RAPIDOS) {
            JButton btnChip = new JButton(chip);
            btnChip.setFont(new Font("Segoe UI", Font.PLAIN, 11));
            btnChip.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            btnChip.setFocusable(false);
            AjusteTextoUi.registrarMedidaEstandar(btnChip, 70, 28);
            btnChip.addActionListener(e -> {
                if ("Otro".equals(chip)) {
                    txtMotivo.setText("");
                    txtMotivo.requestFocusInWindow();
                } else {
                    txtMotivo.setText(chip);
                }
            });
            pnlChips.add(btnChip);
        }
        form.add(pnlChips, gc);

        gc.gridy = fila++;
        lblError = new JLabel(" ");
        lblError.setName("lblSupervisorError");
        lblError.setFont(new Font("Segoe UI", Font.BOLD, 12));
        lblError.setForeground(new Color(185, 28, 28));
        AjusteTextoUi.marcarTruncadoIntencional(lblError);
        form.add(lblError, gc);

        raiz.add(form, BorderLayout.CENTER);

        // 3. Botonera inferior
        JPanel pie = new JPanel(new WrapLayout(FlowLayout.RIGHT, 8, 4));
        pie.setOpaque(false);

        btnCancelar = new JButton("Cancelar [Esc]");
        btnCancelar.setName("btnCancelarSupervisor");
        btnCancelar.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        btnCancelar.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        AjusteTextoUi.registrarMedidaEstandar(btnCancelar, 110, 36);
        btnCancelar.addActionListener(e -> cancelar());

        btnAutorizar = new JButton("Autorizar esta operación");
        btnAutorizar.setName("btnAutorizarSupervisor");
        btnAutorizar.setFont(new Font("Segoe UI", Font.BOLD, 12));
        Sistema.botonSolido(btnAutorizar, COLOR_PRIMARIO, Color.WHITE);
        btnAutorizar.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        AjusteTextoUi.registrarMedidaEstandar(btnAutorizar, 175, 36);
        btnAutorizar.addActionListener(e -> intentarAutorizar());

        pie.add(btnCancelar);
        pie.add(btnAutorizar);
        raiz.add(pie, BorderLayout.SOUTH);

        setContentPane(raiz);
        getRootPane().setDefaultButton(btnAutorizar);
        getRootPane().registerKeyboardAction(
                e -> cancelar(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW);

        EscalaTexto.aplicar(this);
        AjusteTextoUi.reajustarBotonesMarcados(this, java.util.Set.of());
        pack();
        Dimension pref = getPreferredSize();
        setSize(Math.max(EscalaTexto.tamano(480), pref.width), Math.max(EscalaTexto.tamano(390), pref.height));
        setLocationRelativeTo(owner);
        SwingUtilities.invokeLater(txtIdentificador::requestFocusInWindow);
    }

    public static Optional<AutorizacionSupervisorContexto> solicitar(
            Window owner,
            PoliticaAcceso.Accion accion,
            int recursoId,
            String resumenOperacion,
            String nombreOperadorActual,
            String motivoInicialOpcional,
            AutorizadorSupervisor autorizador
    ) {
        DialogoAutorizacionSupervisor dlg = new DialogoAutorizacionSupervisor(
                owner, ModalityType.APPLICATION_MODAL, accion, recursoId,
                resumenOperacion, nombreOperadorActual, motivoInicialOpcional, autorizador);
        dlg.setVisible(true);
        return dlg.obtenerResultado();
    }

    /** Fábrica no-modal exclusiva para inspección visual y pruebas de matriz UI. */
    static DialogoAutorizacionSupervisor crearParaInspeccion(
            Window owner,
            PoliticaAcceso.Accion accion,
            int recursoId,
            String resumenOperacion,
            String nombreOperadorActual,
            String motivoInicialOpcional,
            AutorizadorSupervisor autorizador
    ) {
        return new DialogoAutorizacionSupervisor(
                owner, ModalityType.MODELESS, accion, recursoId,
                resumenOperacion, nombreOperadorActual, motivoInicialOpcional, autorizador);
    }

    public Optional<AutorizacionSupervisorContexto> obtenerResultado() {
        return Optional.ofNullable(resultado);
    }

    private void cancelar() {
        limpiarClaveEnCampo();
        resultado = null;
        dispose();
    }

    private void intentarAutorizar() {
        String id = txtIdentificador.getText() == null ? "" : txtIdentificador.getText().trim();
        char[] clave = txtClave.getPassword();
        String motivo = txtMotivo.getText() == null ? "" : txtMotivo.getText().trim();

        if (id.isEmpty()) {
            mostrarError("Ingrese el usuario o correo del supervisor.");
            Arrays.fill(clave, '\0');
            txtIdentificador.requestFocusInWindow();
            return;
        }
        if (clave.length == 0) {
            mostrarError("Ingrese la contraseña del supervisor.");
            txtClave.requestFocusInWindow();
            return;
        }
        if (motivo.isEmpty()) {
            mostrarError("Indique el motivo de la operación para auditoría.");
            Arrays.fill(clave, '\0');
            txtMotivo.requestFocusInWindow();
            return;
        }

        lblError.setText(" ");
        btnAutorizar.setEnabled(false);
        btnCancelar.setEnabled(false);
        setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));

        new SwingWorker<AutorizacionSupervisorContexto, Void>() {
            @Override
            protected AutorizacionSupervisorContexto doInBackground() {
                try {
                    return autorizador.autorizar(accion, recursoId, id, clave, motivo);
                } finally {
                    Arrays.fill(clave, '\0');
                }
            }

            @Override
            protected void done() {
                setCursor(Cursor.getDefaultCursor());
                btnAutorizar.setEnabled(true);
                btnCancelar.setEnabled(true);
                limpiarClaveEnCampo();
                try {
                    resultado = get();
                    dispose();
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    mostrarError("Autorización interrumpida.");
                } catch (ExecutionException ex) {
                    Throwable causa = ex.getCause() != null ? ex.getCause() : ex;
                    mostrarError(causa.getMessage() != null && !causa.getMessage().isBlank()
                            ? causa.getMessage()
                            : "No se pudo validar la autorización del supervisor.");
                    txtClave.requestFocusInWindow();
                }
            }
        }.execute();
    }

    private void mostrarError(String mensaje) {
        lblError.setText(mensaje);
        lblError.setToolTipText(mensaje);
    }

    private void limpiarClaveEnCampo() {
        txtClave.setText("");
    }
}
