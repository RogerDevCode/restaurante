package Vista;

import Modelo.ConfiguracionRepositorio;
import Servicio.ServicioSwitchTasaSecundaria;
import Servicio.ServicioSwitchTasaSecundariaLocal;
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
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.SwingWorker;

/**
 * Diálogo oculto (Alt+F12 desde cualquier pantalla, con Admin o clave de supervisor) para el CRUD
 * de la tasa secundaria (T2) y el switch global Tasa 1 <-> Tasa 2 para todas las mesas.
 */
public final class DialogoTasaSecundaria extends JDialog {

    private static final Color COLOR_BANNER_BG = new Color(254, 243, 199);
    private static final Color COLOR_BANNER_BORDE = new Color(217, 119, 6);
    private static final Color COLOR_TITULO = new Color(146, 64, 14);
    private static final Color COLOR_T1_BG = new Color(220, 252, 231);
    private static final Color COLOR_T1_FG = new Color(22, 101, 52);
    private static final Color COLOR_T2_BG = new Color(180, 83, 9);
    private static final Color COLOR_T2_FG = new Color(255, 248, 225);

    private final ServicioSwitchTasaSecundaria servicio;
    private final String actor;
    private final String tokenSupervisor;
    private final Consumer<TasaSecundariaDto> alCambiarTasa;
    private final JLabel lblModoActivo;
    private final JLabel lblTasaPrincipal;
    private final JLabel lblTasaActualSec;
    private final JTextField txtTasaSecundaria;
    private final JLabel lblEstado;
    private final JButton btnSwitchModo;
    private final JButton btnGuardar;
    private final JButton btnEliminar;
    private final JButton btnCerrar;
    private TasaSecundariaDto estadoActual;
    private BigDecimal tasaPrincipalFallback;

    public DialogoTasaSecundaria(Window owner, ConfiguracionRepositorio configRepo, BigDecimal tasaPrincipal) {
        this(owner, ModalityType.APPLICATION_MODAL,
                new ServicioSwitchTasaSecundariaLocal(configRepo),
                tasaPrincipal, "Administrador", null, null);
    }

    public DialogoTasaSecundaria(
            Window owner,
            ServicioSwitchTasaSecundaria servicio,
            BigDecimal tasaPrincipal,
            String actor,
            String tokenSupervisor,
            Consumer<TasaSecundariaDto> alCambiarTasa) {
        this(owner, ModalityType.APPLICATION_MODAL, servicio, tasaPrincipal, actor, tokenSupervisor, alCambiarTasa);
    }

    static DialogoTasaSecundaria crearParaInspeccion(
            Window owner, ConfiguracionRepositorio configRepo, BigDecimal tasaPrincipal) {
        return new DialogoTasaSecundaria(owner, ModalityType.MODELESS,
                new ServicioSwitchTasaSecundariaLocal(configRepo),
                tasaPrincipal, "Administrador", null, null);
    }

    static DialogoTasaSecundaria crearParaPrueba(
            Window owner,
            ServicioSwitchTasaSecundaria servicio,
            BigDecimal tasaPrincipal,
            String actor,
            String tokenSupervisor,
            Consumer<TasaSecundariaDto> alCambiarTasa) {
        return new DialogoTasaSecundaria(owner, ModalityType.MODELESS,
                servicio, tasaPrincipal, actor, tokenSupervisor, alCambiarTasa);
    }

    private DialogoTasaSecundaria(
            Window owner,
            ModalityType modality,
            ServicioSwitchTasaSecundaria servicio,
            BigDecimal tasaPrincipal,
            String actor,
            String tokenSupervisor,
            Consumer<TasaSecundariaDto> alCambiarTasa) {
        super(owner, "Tasa secundaria (T2) y switch global T1 ↔ T2", modality);
        this.servicio = Objects.requireNonNull(servicio, "servicio es obligatorio");
        this.tasaPrincipalFallback = tasaPrincipal;
        this.actor = (actor == null || actor.isBlank()) ? "Administrador" : actor.trim();
        this.tokenSupervisor = tokenSupervisor;
        this.alCambiarTasa = alCambiarTasa;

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

        JLabel lblTit = new JLabel("💱 Switch global Tasa 1 ↔ Tasa 2 (Alt+F12)");
        lblTit.setFont(new Font("Segoe UI", Font.BOLD, 14));
        lblTit.setForeground(COLOR_TITULO);
        lblTit.setAlignmentX(LEFT_ALIGNMENT);
        banner.add(lblTit);

        JTextArea txtInfo = AjusteTextoUi.crearTextoEnvolvente(
                "Tasa 2 permanece oculta. Al activarla, todas las mesas abiertas y nuevos pedidos operan con Tasa 2 (igual que Tasa 1, sin imprimir 'T2' en los tickets) y regresa automáticamente a Tasa 1 al cambiar de día o al ejecutar el Cierre Z.",
                new Font("Segoe UI", Font.PLAIN, 12), new Color(75, 45, 10));
        txtInfo.setColumns(42);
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

        gc.gridx = 0; gc.gridy = 0; gc.weightx = 0.0;
        form.add(etiquetaNegrita("Modo activo en el sistema:"), gc);
        lblModoActivo = new JLabel("Consultando...");
        lblModoActivo.setName("lblModoActivoTasa");
        lblModoActivo.setFont(new Font("Segoe UI", Font.BOLD, 12));
        lblModoActivo.setOpaque(true);
        lblModoActivo.setBorder(BorderFactory.createEmptyBorder(3, 8, 3, 8));
        gc.gridx = 1; gc.weightx = 1.0;
        form.add(lblModoActivo, gc);

        gc.gridx = 0; gc.gridy = 1; gc.weightx = 0.0;
        form.add(etiquetaNegrita("Tasa 1 (Principal):"), gc);
        lblTasaPrincipal = new JLabel(formatearTasa(tasaPrincipal));
        lblTasaPrincipal.setName("lblTasaPrincipalValor");
        lblTasaPrincipal.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        gc.gridx = 1; gc.weightx = 1.0;
        form.add(lblTasaPrincipal, gc);

        gc.gridx = 0; gc.gridy = 2; gc.weightx = 0.0;
        form.add(etiquetaNegrita("Tasa 2 (Secundaria):"), gc);
        lblTasaActualSec = new JLabel("Consultando...");
        lblTasaActualSec.setName("lblTasaSecActual");
        lblTasaActualSec.setFont(new Font("Segoe UI", Font.BOLD, 13));
        lblTasaActualSec.setForeground(new Color(180, 83, 9));
        gc.gridx = 1; gc.weightx = 1.0;
        form.add(lblTasaActualSec, gc);

        gc.gridx = 0; gc.gridy = 3; gc.weightx = 0.0;
        form.add(etiquetaNegrita("Valor Tasa 2 (Bs / $):"), gc);
        txtTasaSecundaria = new JTextField();
        txtTasaSecundaria.setName("txtTasaSecundaria");
        txtTasaSecundaria.setFont(new Font("Segoe UI", Font.PLAIN, 14));
        txtTasaSecundaria.setPreferredSize(new Dimension(220, 34));
        gc.gridx = 1; gc.weightx = 1.0;
        form.add(txtTasaSecundaria, gc);

        gc.gridx = 0; gc.gridy = 4; gc.gridwidth = 2;
        btnSwitchModo = new JButton("⇄ Activar Tasa 2 (todas las mesas)");
        btnSwitchModo.setName("btnSwitchModoTasa");
        btnSwitchModo.setFont(new Font("Segoe UI", Font.BOLD, 13));
        btnSwitchModo.setCursor(new Cursor(Cursor.HAND_CURSOR));
        btnSwitchModo.setEnabled(false);
        Sistema.botonSolido(btnSwitchModo, new Color(180, 83, 9), Color.WHITE);
        AjusteTextoUi.registrarMedidaEstandar(btnSwitchModo, 290, 38);
        btnSwitchModo.addActionListener(e -> conmutarModoAsync());
        form.add(btnSwitchModo, gc);

        gc.gridx = 0; gc.gridy = 5; gc.gridwidth = 2;
        lblEstado = new JLabel(" ");
        lblEstado.setName("lblEstadoTasaSec");
        lblEstado.setFont(new Font("Segoe UI", Font.BOLD, 12));
        lblEstado.setForeground(new Color(15, 118, 110));
        form.add(lblEstado, gc);

        raiz.add(form, BorderLayout.CENTER);

        JPanel pnlBotones = new JPanel(new WrapLayout(FlowLayout.RIGHT, 8, 6));
        pnlBotones.setOpaque(false);

        btnEliminar = new JButton("Eliminar T2");
        btnEliminar.setName("btnEliminarTasaSec");
        btnEliminar.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        btnEliminar.setForeground(new Color(185, 28, 28));
        btnEliminar.setCursor(new Cursor(Cursor.HAND_CURSOR));
        btnEliminar.setEnabled(false);
        AjusteTextoUi.registrarMedidaEstandar(btnEliminar, 115, 34);
        btnEliminar.addActionListener(e -> eliminarAsync());

        btnCerrar = new JButton("Cerrar [Esc]");
        btnCerrar.setName("btnCerrarTasaSec");
        btnCerrar.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        btnCerrar.setCursor(new Cursor(Cursor.HAND_CURSOR));
        AjusteTextoUi.registrarMedidaEstandar(btnCerrar, 110, 34);
        btnCerrar.addActionListener(e -> dispose());

        btnGuardar = new JButton("Guardar valor T2");
        btnGuardar.setName("btnGuardarTasaSec");
        btnGuardar.setFont(new Font("Segoe UI", Font.BOLD, 12));
        btnGuardar.setCursor(new Cursor(Cursor.HAND_CURSOR));
        Sistema.botonSolido(btnGuardar, IconosSistema.TEAL_MARCA, Color.WHITE);
        AjusteTextoUi.registrarMedidaEstandar(btnGuardar, 150, 34);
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

    private static String formatearTasa(BigDecimal tasa) {
        return (tasa != null && tasa.signum() > 0)
                ? ("Bs. " + tasa.setScale(4, RoundingMode.HALF_UP).toPlainString() + " / $")
                : "No configurada";
    }

    private void cargarActualAsync() {
        setControlesHabilitados(false);
        new SwingWorker<TasaSecundariaDto, Void>() {
            @Override
            protected TasaSecundariaDto doInBackground() {
                return servicio.consultarEstado(tokenSupervisor);
            }

            @Override
            protected void done() {
                try {
                    estadoActual = get();
                    refrescarEstadoVisual();
                } catch (Exception ex) {
                    mostrarError("No se pudo consultar el estado de Tasa 2: " + causaMensaje(ex));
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
        lblEstado.setText("Guardando Tasa 2...");

        new SwingWorker<TasaSecundariaDto, Void>() {
            @Override
            protected TasaSecundariaDto doInBackground() {
                return servicio.guardarTasaSecundaria(valorFinal, actor, tokenSupervisor);
            }

            @Override
            protected void done() {
                try {
                    estadoActual = get();
                    refrescarEstadoVisual();
                    lblEstado.setForeground(new Color(21, 128, 61));
                    String extra = estadoActual.tasaSecundariaActiva()
                            ? (" (aplicada · " + estadoActual.pedidosRecalculados() + " mesas recalculadas)")
                            : "";
                    lblEstado.setText("Tasa 2 guardada: Bs. " + valorFinal.toPlainString() + " / $" + extra);
                    if (estadoActual.tasaSecundariaActiva() && alCambiarTasa != null) {
                        alCambiarTasa.accept(estadoActual);
                    }
                } catch (Exception ex) {
                    mostrarError("No se pudo guardar: " + causaMensaje(ex));
                } finally {
                    setControlesHabilitados(true);
                }
            }
        }.execute();
    }

    private void conmutarModoAsync() {
        if (estadoActual == null) return;
        final boolean activarT2 = !estadoActual.tasaSecundariaActiva();
        if (activarT2 && (!estadoActual.configurada() || estadoActual.tasa() == null)) {
            mostrarError("Configure y guarde primero el valor de Tasa 2.");
            return;
        }
        String pregunta = activarT2
                ? ("¿Activar Tasa 2 (Bs. " + estadoActual.tasa().toPlainString() + " / $) para TODAS las mesas abiertas y nuevos pedidos?\n"
                        + "Las facturas ya cobradas no cambian. Volverá automáticamente a Tasa 1 al cambiar de día o hacer Cierre Z.")
                : ("¿Volver a Tasa 1 (" + formatearTasa(estadoActual.tasaPrincipal() != null ? estadoActual.tasaPrincipal() : tasaPrincipalFallback)
                        + ") para TODAS las mesas abiertas y nuevos pedidos?");
        int r = JOptionPane.showConfirmDialog(this, pregunta,
                activarT2 ? "Activar Tasa 2 global" : "Volver a Tasa 1",
                JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
        if (r != JOptionPane.YES_OPTION) {
            return;
        }
        ejecutarConmutacionAsync(activarT2);
    }

    /** Ejecuta la conmutación del switch global sin diálogo de confirmación (útil también para pruebas). */
    void ejecutarConmutacionAsync(boolean activarT2) {
        setControlesHabilitados(false);
        lblEstado.setForeground(new Color(15, 118, 110));
        lblEstado.setText(activarT2 ? "Cambiando sistema a Tasa 2..." : "Restaurando Tasa 1...");

        new SwingWorker<TasaSecundariaDto, Void>() {
            @Override
            protected TasaSecundariaDto doInBackground() {
                return servicio.cambiarModoTasa(activarT2, actor, tokenSupervisor);
            }

            @Override
            protected void done() {
                try {
                    estadoActual = get();
                    refrescarEstadoVisual();
                    lblEstado.setForeground(new Color(21, 128, 61));
                    lblEstado.setText((estadoActual.tasaSecundariaActiva()
                            ? "● Tasa 2 ACTIVA en todo el sistema"
                            : "● Tasa 1 restaurada en todo el sistema")
                            + " (" + estadoActual.pedidosRecalculados() + " mesas recalculadas)");
                    if (alCambiarTasa != null) {
                        alCambiarTasa.accept(estadoActual);
                    }
                } catch (Exception ex) {
                    mostrarError("No se pudo cambiar el modo de tasa: " + causaMensaje(ex));
                } finally {
                    setControlesHabilitados(true);
                }
            }
        }.execute();
    }

    private void eliminarAsync() {
        setControlesHabilitados(false);
        lblEstado.setForeground(new Color(180, 83, 9));
        lblEstado.setText("Eliminando Tasa 2...");

        new SwingWorker<TasaSecundariaDto, Void>() {
            @Override
            protected TasaSecundariaDto doInBackground() {
                return servicio.eliminarTasaSecundaria(tokenSupervisor);
            }

            @Override
            protected void done() {
                try {
                    estadoActual = get();
                    txtTasaSecundaria.setText("");
                    refrescarEstadoVisual();
                    lblEstado.setForeground(new Color(21, 128, 61));
                    lblEstado.setText("Tasa 2 eliminada.");
                } catch (Exception ex) {
                    mostrarError("No se pudo eliminar: " + causaMensaje(ex));
                } finally {
                    setControlesHabilitados(true);
                }
            }
        }.execute();
    }

    private void refrescarEstadoVisual() {
        BigDecimal t1 = (estadoActual != null && estadoActual.tasaPrincipal() != null)
                ? estadoActual.tasaPrincipal() : tasaPrincipalFallback;
        lblTasaPrincipal.setText(formatearTasa(t1));

        boolean conf = estadoActual != null && estadoActual.configurada() && estadoActual.tasa() != null;
        boolean t2Activa = estadoActual != null && estadoActual.tasaSecundariaActiva();

        if (conf) {
            lblTasaActualSec.setText("Bs. " + estadoActual.tasa().toPlainString() + " / $");
            lblTasaActualSec.setForeground(new Color(180, 83, 9));
            if (txtTasaSecundaria.getText().isBlank()) {
                txtTasaSecundaria.setText(estadoActual.tasa().toPlainString());
            }
        } else {
            lblTasaActualSec.setText("No configurada");
            lblTasaActualSec.setForeground(new Color(100, 116, 139));
        }

        if (t2Activa) {
            String fecha = estadoActual.fechaActivacionT2() != null ? (" · " + estadoActual.fechaActivacionT2()) : "";
            lblModoActivo.setText("● T2 — Tasa 2 ACTIVA en todas las mesas" + fecha);
            lblModoActivo.setBackground(COLOR_T2_BG);
            lblModoActivo.setForeground(COLOR_T2_FG);
            btnSwitchModo.setText("⇄ Volver a Tasa 1 (Principal)");
            Sistema.botonSolido(btnSwitchModo, new Color(21, 128, 61), Color.WHITE);
        } else {
            lblModoActivo.setText("● Tasa 1 ACTIVA (Principal)");
            lblModoActivo.setBackground(COLOR_T1_BG);
            lblModoActivo.setForeground(COLOR_T1_FG);
            btnSwitchModo.setText("⇄ Activar Tasa 2 (todas las mesas)");
            Sistema.botonSolido(btnSwitchModo, new Color(180, 83, 9), Color.WHITE);
        }
        AjusteTextoUi.reajustarBotonesMarcados(this, Set.of());
    }

    private void setControlesHabilitados(boolean hab) {
        boolean conf = estadoActual != null && estadoActual.configurada() && estadoActual.tasa() != null;
        boolean t2Activa = estadoActual != null && estadoActual.tasaSecundariaActiva();
        txtTasaSecundaria.setEnabled(hab);
        btnGuardar.setEnabled(hab);
        btnCerrar.setEnabled(hab);
        btnEliminar.setEnabled(hab && conf && !t2Activa);
        btnSwitchModo.setEnabled(hab && (t2Activa || conf));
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
        return (estadoActual != null && estadoActual.configurada()) ? estadoActual.tasa() : null;
    }

    public TasaSecundariaDto getEstadoActual() {
        return estadoActual;
    }
}
