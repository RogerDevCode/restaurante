package Vista;

import Modelo.ConfigClaves;
import Modelo.ConfiguracionRepositorio;
import com.restaurante.shared.dto.TasaSecundariaDto;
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
import java.math.RoundingMode;
import java.util.Objects;
import java.util.Set;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.SwingWorker;

/**
 * Diálogo oculto (Alt+F12 en Configuración) para el CRUD de la tasa de cambio
 * secundaria USD <-> VES persistida en {@code configuracion_sistema}.
 */
public final class DialogoTasaSecundaria extends JDialog {

    private static final Color COLOR_BANNER_BG = new Color(254, 243, 199);
    private static final Color COLOR_BANNER_BORDE = new Color(217, 119, 6);
    private static final Color COLOR_TITULO = new Color(146, 64, 14);

    private final ConfiguracionRepositorio configRepo;
    private final JLabel lblTasaPrincipal;
    private final JLabel lblTasaActualSec;
    private final JTextField txtTasaSecundaria;
    private final JLabel lblEstado;
    private final JButton btnGuardar;
    private final JButton btnEliminar;
    private final JButton btnCerrar;
    private BigDecimal tasaSecundariaVigente;

    public DialogoTasaSecundaria(Window owner, ConfiguracionRepositorio configRepo, BigDecimal tasaPrincipal) {
        this(owner, ModalityType.APPLICATION_MODAL, configRepo, tasaPrincipal);
    }

    static DialogoTasaSecundaria crearParaInspeccion(
            Window owner, ConfiguracionRepositorio configRepo, BigDecimal tasaPrincipal) {
        return new DialogoTasaSecundaria(owner, ModalityType.MODELESS, configRepo, tasaPrincipal);
    }

    private DialogoTasaSecundaria(
            Window owner,
            ModalityType modality,
            ConfiguracionRepositorio configRepo,
            BigDecimal tasaPrincipal) {
        super(owner, "Tasa de cambio secundaria (USD ↔ VES)", modality);
        this.configRepo = Objects.requireNonNull(configRepo, "configRepo es obligatorio");

        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setResizable(false);

        JPanel raiz = new JPanel(new BorderLayout(0, 12));
        raiz.setBackground(Color.WHITE);
        raiz.setBorder(BorderFactory.createEmptyBorder(14, 16, 14, 16));

        JPanel banner = new JPanel();
        banner.setLayout(new BoxLayout(banner, BoxLayout.Y_AXIS));
        banner.setBackground(COLOR_BANNER_BG);
        banner.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(COLOR_BANNER_BORDE, 1),
                BorderFactory.createEmptyBorder(10, 12, 10, 12)));

        JLabel lblTit = new JLabel("💱 Configuración de tasa secundaria (T2)");
        lblTit.setFont(new Font("Segoe UI", Font.BOLD, 14));
        lblTit.setForeground(COLOR_TITULO);
        lblTit.setAlignmentX(LEFT_ALIGNMENT);
        banner.add(lblTit);

        JTextArea txtInfo = AjusteTextoUi.crearTextoEnvolvente(
                "Esta tasa permanece oculta en la interfaz normal. Solo se aplica por única vez en una cuenta desde la ventana de cobro con Ctrl+F12 y autorización de supervisor.",
                new Font("Segoe UI", Font.PLAIN, 12), new Color(75, 45, 10));
        txtInfo.setColumns(38);
        txtInfo.setAlignmentX(LEFT_ALIGNMENT);
        txtInfo.setBorder(BorderFactory.createEmptyBorder(4, 0, 0, 0));
        banner.add(txtInfo);
        raiz.add(banner, BorderLayout.NORTH);

        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints gc = new GridBagConstraints();
        gc.insets = new Insets(5, 4, 5, 4);
        gc.anchor = GridBagConstraints.WEST;
        gc.fill = GridBagConstraints.HORIZONTAL;

        String txtPrinc = (tasaPrincipal != null && tasaPrincipal.signum() > 0)
                ? ("Bs. " + tasaPrincipal.setScale(4, RoundingMode.HALF_UP).toPlainString() + " / $")
                : "No configurada";
        gc.gridx = 0; gc.gridy = 0; gc.weightx = 0.0;
        form.add(etiquetaNegrita("Tasa principal actual:"), gc);
        lblTasaPrincipal = new JLabel(txtPrinc);
        lblTasaPrincipal.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        gc.gridx = 1; gc.weightx = 1.0;
        form.add(lblTasaPrincipal, gc);

        gc.gridx = 0; gc.gridy = 1; gc.weightx = 0.0;
        form.add(etiquetaNegrita("Tasa secundaria (T2):"), gc);
        lblTasaActualSec = new JLabel("Consultando...");
        lblTasaActualSec.setName("lblTasaSecActual");
        lblTasaActualSec.setFont(new Font("Segoe UI", Font.BOLD, 13));
        lblTasaActualSec.setForeground(new Color(180, 83, 9));
        gc.gridx = 1; gc.weightx = 1.0;
        form.add(lblTasaActualSec, gc);

        gc.gridx = 0; gc.gridy = 2; gc.weightx = 0.0;
        form.add(etiquetaNegrita("Nueva tasa T2 (Bs / $):"), gc);
        txtTasaSecundaria = new JTextField();
        txtTasaSecundaria.setName("txtTasaSecundaria");
        txtTasaSecundaria.setFont(new Font("Segoe UI", Font.PLAIN, 14));
        txtTasaSecundaria.setPreferredSize(new Dimension(220, 34));
        gc.gridx = 1; gc.weightx = 1.0;
        form.add(txtTasaSecundaria, gc);

        gc.gridx = 0; gc.gridy = 3; gc.gridwidth = 2;
        lblEstado = new JLabel(" ");
        lblEstado.setName("lblEstadoTasaSec");
        lblEstado.setFont(new Font("Segoe UI", Font.BOLD, 12));
        lblEstado.setForeground(new Color(15, 118, 110));
        form.add(lblEstado, gc);

        raiz.add(form, BorderLayout.CENTER);

        JPanel pnlBotones = new JPanel(new WrapLayout(FlowLayout.RIGHT, 8, 6));
        pnlBotones.setOpaque(false);

        btnEliminar = new JButton("Eliminar tasa T2");
        btnEliminar.setName("btnEliminarTasaSec");
        btnEliminar.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        btnEliminar.setForeground(new Color(185, 28, 28));
        btnEliminar.setCursor(new Cursor(Cursor.HAND_CURSOR));
        btnEliminar.setEnabled(false);
        AjusteTextoUi.registrarMedidaEstandar(btnEliminar, 130, 34);
        btnEliminar.addActionListener(e -> eliminarAsync());

        btnCerrar = new JButton("Cerrar [Esc]");
        btnCerrar.setName("btnCerrarTasaSec");
        btnCerrar.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        btnCerrar.setCursor(new Cursor(Cursor.HAND_CURSOR));
        AjusteTextoUi.registrarMedidaEstandar(btnCerrar, 110, 34);
        btnCerrar.addActionListener(e -> dispose());

        btnGuardar = new JButton("Guardar tasa T2");
        btnGuardar.setName("btnGuardarTasaSec");
        btnGuardar.setFont(new Font("Segoe UI", Font.BOLD, 12));
        btnGuardar.setCursor(new Cursor(Cursor.HAND_CURSOR));
        Sistema.botonSolido(btnGuardar, IconosSistema.TEAL_MARCA, Color.WHITE);
        AjusteTextoUi.registrarMedidaEstandar(btnGuardar, 145, 34);
        btnGuardar.addActionListener(e -> guardarAsync());

        pnlBotones.add(btnEliminar);
        pnlBotones.add(btnCerrar);
        pnlBotones.add(btnGuardar);
        raiz.add(pnlBotones, BorderLayout.SOUTH);

        setContentPane(raiz);
        getRootPane().registerKeyboardAction(e -> dispose(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        getRootPane().setDefaultButton(btnGuardar);

        EscalaTexto.aplicar(this);
        AjusteTextoUi.reajustarBotonesMarcados(this, Set.of());
        pack();
        setMinimumSize(getSize());
        setLocationRelativeTo(owner);

        cargarActualAsync();
    }

    private static JLabel etiquetaNegrita(String texto) {
        JLabel l = new JLabel(texto);
        l.setFont(new Font("Segoe UI", Font.BOLD, 12));
        return l;
    }

    private void cargarActualAsync() {
        setControlesHabilitados(false);
        new SwingWorker<BigDecimal, Void>() {
            @Override
            protected BigDecimal doInBackground() {
                String raw = configRepo.obtener(ConfigClaves.TASA_DOLAR_SECUNDARIA, null);
                if (raw == null || raw.isBlank()) return null;
                try {
                    BigDecimal val = new BigDecimal(raw.trim()).setScale(4, RoundingMode.HALF_UP);
                    return val.signum() > 0 ? val : null;
                } catch (NumberFormatException ex) {
                    return null;
                }
            }

            @Override
            protected void done() {
                try {
                    tasaSecundariaVigente = get();
                    refrescarEstadoVisual();
                } catch (Exception ex) {
                    mostrarError("No se pudo consultar la tasa secundaria: " + causaMensaje(ex));
                } finally {
                    setControlesHabilitados(true);
                }
            }
        }.execute();
    }

    private void guardarAsync() {
        String raw = txtTasaSecundaria.getText() == null ? "" : txtTasaSecundaria.getText().trim().replace(',', '.');
        BigDecimal nueva;
        try {
            nueva = new BigDecimal(raw);
            TasaSecundariaDto.activa(nueva);
            nueva = nueva.setScale(4, RoundingMode.HALF_UP);
        } catch (Exception ex) {
            mostrarError("Ingrese una tasa válida mayor que cero (ej. 52.5000).");
            txtTasaSecundaria.requestFocusInWindow();
            return;
        }
        final BigDecimal valorFinal = nueva;
        setControlesHabilitados(false);
        lblEstado.setForeground(new Color(15, 118, 110));
        lblEstado.setText("Guardando tasa secundaria...");

        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() {
                configRepo.guardar(ConfigClaves.TASA_DOLAR_SECUNDARIA, valorFinal.toPlainString());
                return null;
            }

            @Override
            protected void done() {
                try {
                    get();
                    tasaSecundariaVigente = valorFinal;
                    refrescarEstadoVisual();
                    lblEstado.setForeground(new Color(21, 128, 61));
                    lblEstado.setText("Tasa secundaria guardada: Bs. " + valorFinal.toPlainString() + " / $");
                } catch (Exception ex) {
                    mostrarError("No se pudo guardar: " + causaMensaje(ex));
                } finally {
                    setControlesHabilitados(true);
                }
            }
        }.execute();
    }

    private void eliminarAsync() {
        setControlesHabilitados(false);
        lblEstado.setForeground(new Color(180, 83, 9));
        lblEstado.setText("Eliminando tasa secundaria...");

        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() {
                configRepo.eliminar(ConfigClaves.TASA_DOLAR_SECUNDARIA);
                return null;
            }

            @Override
            protected void done() {
                try {
                    get();
                    tasaSecundariaVigente = null;
                    txtTasaSecundaria.setText("");
                    refrescarEstadoVisual();
                    lblEstado.setForeground(new Color(21, 128, 61));
                    lblEstado.setText("Tasa secundaria eliminada.");
                } catch (Exception ex) {
                    mostrarError("No se pudo eliminar: " + causaMensaje(ex));
                } finally {
                    setControlesHabilitados(true);
                }
            }
        }.execute();
    }

    private void refrescarEstadoVisual() {
        if (tasaSecundariaVigente != null && tasaSecundariaVigente.signum() > 0) {
            lblTasaActualSec.setText("Bs. " + tasaSecundariaVigente.toPlainString() + " / $");
            lblTasaActualSec.setForeground(new Color(180, 83, 9));
            if (txtTasaSecundaria.getText().isBlank()) {
                txtTasaSecundaria.setText(tasaSecundariaVigente.toPlainString());
            }
            btnEliminar.setEnabled(true);
        } else {
            lblTasaActualSec.setText("No configurada");
            lblTasaActualSec.setForeground(new Color(100, 116, 139));
            btnEliminar.setEnabled(false);
        }
    }

    private void setControlesHabilitados(boolean hab) {
        txtTasaSecundaria.setEnabled(hab);
        btnGuardar.setEnabled(hab);
        btnCerrar.setEnabled(hab);
        btnEliminar.setEnabled(hab && tasaSecundariaVigente != null && tasaSecundariaVigente.signum() > 0);
    }

    private void mostrarError(String msg) {
        lblEstado.setForeground(new Color(185, 28, 28));
        lblEstado.setText(msg);
    }

    private static String causaMensaje(Exception ex) {
        Throwable c = ex.getCause() != null ? ex.getCause() : ex;
        return c.getMessage() != null && !c.getMessage().isBlank() ? c.getMessage() : "Error inesperado";
    }

    public BigDecimal getTasaSecundariaVigente() {
        return tasaSecundariaVigente;
    }
}
