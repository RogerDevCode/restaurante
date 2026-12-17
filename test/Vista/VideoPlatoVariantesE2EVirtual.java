package Vista;

import java.awt.Window;
import java.awt.event.KeyEvent;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

/**
 * Driver de grabacion del episodio especial V1 del tutorial: crea un
 * plato desde el panel de Platos, le asigna el grupo de variantes
 * "Tamaño" (seleccion unica) con sus opciones Personal, Mediano y
 * Familiar, y emite marcadores VIDEO_PASO para la postproduccion.
 *
 * Uso: igual que VideoCajaE2EVirtual (BD demo 3307, -De2e.permitir=SI,
 * credenciales E2E_LOGIN_* por entorno). Ver videos/tools/grabar_v1.sh.
 */
public final class VideoPlatoVariantesE2EVirtual {

    static final String NOMBRE_PLATO = "Plato Video Variantes";
    static final String PRECIO_PLATO = "6.50";
    static final String GRUPO = "Tamaño";
    static final String[] OPCIONES = {"Personal", "Mediano", "Familiar"};

    private static int fase = 0;

    private VideoPlatoVariantesE2EVirtual() {}

    public static void main(String[] args) throws Exception {
        if (!"SI".equals(System.getProperty("e2e.permitir"))) {
            System.err.println("Requiere -De2e.permitir=SI (ver videos/tools/grabar_v1.sh)");
            System.exit(2);
        }
        Path dirE2E = Path.of(System.getenv().getOrDefault("E2E_WORKDIR",
                System.getProperty("java.io.tmpdir")));
        System.setProperty("user.home", dirE2E.toString());
        System.setProperty("modo.automatizado", "true");
        System.setProperty("PDF_FACTURAS_DIR", dirE2E.resolve("facturas").toString());

        Throwable fallo = null;
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            DiaE2ERobot robot = new DiaE2ERobot();
            Sistema sistema = iniciarSesion(robot);
            episodio(sistema, robot);
            Thread.sleep(1200);
        } catch (Throwable error) {
            fallo = error;
        } finally {
            try {
                SwingUtilities.invokeAndWait(() -> {
                    for (Window v : Window.getWindows()) v.dispose();
                });
            } catch (Throwable errorLimpieza) {
                if (fallo == null) fallo = errorLimpieza;
                else fallo.addSuppressed(errorLimpieza);
            }
        }
        if (fallo != null) {
            System.err.println("VIDEO_V1_FALLO(fase=" + fase + "): " + fallo.getMessage());
            fallo.printStackTrace(System.err);
            System.exit(1);
            return;
        }
        System.out.println("VIDEO_V1_OK");
        System.exit(0);
    }

    // ── Pasos narrados ──────────────────────────────────────────────────────

    private static void paso(String titulo, String narracion) throws Exception {
        System.out.println("VIDEO_PASO\t" + System.currentTimeMillis() + "\t" + titulo + "\t" + narracion);
        System.out.flush();
        long dormirMs = (long) (narracion.length() * 0.095 + 0.8) * 1000L;
        Thread.sleep(dormirMs);
    }

    private static void esperar(DiaE2ERobot robot, java.util.concurrent.Callable<Boolean> condicion,
            String mensaje) throws Exception {
        robot.esperar(() -> {
            try {
                return Boolean.TRUE.equals(condicion.call());
            } catch (Exception e) {
                return false;
            }
        }, mensaje, 20_000);
    }

    // ── Arranque ────────────────────────────────────────────────────────────

    private static Sistema iniciarSesion(DiaE2ERobot robot) throws Exception {
        fase = 1;
        restaurante.Restaurante.lanzarLogin();
        Vista.FrmLogin login = robot.esperarVentana(Vista.FrmLogin.class);
        robot.edt(() -> { login.setLocationRelativeTo(null); login.setExtendedState(JFrame.MAXIMIZED_BOTH); return null; });
        Thread.sleep(1500);
        String usuario = SeedBaseE2EVirtual.credencialObligatoria("E2E_LOGIN_USERNAME");
        String clave = SeedBaseE2EVirtual.credencialObligatoria("E2E_LOGIN_PASSWORD");
        // Bajo Xvfb sin gestor de ventanas el foco puede quedar en el campo
        // equivocado al teclear (la clave termina tambien en el usuario):
        // se llena por rondas verificando AMBOS campos antes de iniciar.
        JTextField txtId = (JTextField) robot.campo(login, "txtIdentificador");
        javax.swing.JPasswordField txtPass = (javax.swing.JPasswordField) robot.campo(login, "txtPass");
        boolean ok = false;
        for (int ronda = 0; ronda < 3 && !ok; ronda++) {
            robot.reemplazarTexto(txtId, usuario);
            robot.reemplazarTexto(txtPass, clave);
            boolean idOk = robot.edt(() -> usuario.equals(txtId.getText()));
            boolean passOk = robot.edt(() -> clave.equals(new String(txtPass.getPassword())));
            ok = idOk && passOk;
            if (!ok) Thread.sleep(600);
        }
        if (!ok) throw new AssertionError("Login: los campos no quedaron con la credencial (rondas agotadas)");
        robot.clic((java.awt.Component) robot.campo(login, "btnIniciar"));
        Sistema sistema = robot.esperarVentana(Sistema.class);
        robot.edt(() -> {
            sistema.setExtendedState(JFrame.MAXIMIZED_BOTH);
            sistema.setVisible(true);
            return null;
        });
        esperar(robot, () -> robot.edt(() -> sistema.isShowing() && sistema.getTasaActual() != null
                && sistema.getIvaPorcentajeActual() != null), "Sistema visible con tasa e IVA listos");
        return sistema;
    }

    // ── Episodio V1: crear plato y asignarle variantes ─────────────────────

    private static void episodio(Sistema sistema, DiaE2ERobot robot) throws Exception {
        fase = 2;
        javax.swing.JTabbedPane tabs = sistema.getJTabbedPane1();
        // La pestaña "Platos" es la toma de pedido; el formulario de
        // administración del plato vive en "Catálogo de Platos".
        robot.seleccionarPestaña(tabs, "Catálogo de Platos");
        JTextField txtNombre = (JTextField) robot.campo(sistema, "txtNombrePlato");
        esperar(robot, () -> robot.edt(() -> tabs.getSelectedIndex() == tabs.indexOfTab("Catálogo de Platos")),
                "Pestaña Catálogo de Platos seleccionada");
        System.out.println("[V1] txtNombrePlato showing=" + robot.edt(txtNombre::isShowing)
                + " bounds=" + robot.edt(txtNombre::getBounds));
        paso("Panel de Platos",
                "En este video usted crea un plato nuevo y le asigna sus variantes de tamaño.");

        fase = 3;
        paso("Complete nombre y precio",
                "En el panel de Platos complete el nombre y el precio del plato nuevo.");
        robot.clic((JButton) robot.campo(sistema, "btnNuevoPlato"));
        robot.reemplazarTexto(txtNombre, NOMBRE_PLATO);
        robot.reemplazarTexto((JTextField) robot.campo(sistema, "txtPrecioPlato"), PRECIO_PLATO);

        fase = 4;
        paso("Guarde el plato en el catálogo",
                "Pulse Guardar. El plato queda registrado y aparece en la tabla de platos.");
        robot.clic((JButton) robot.campo(sistema, "btnGuardarPlato"));
        JTable tblPlatos = (JTable) robot.campo(sistema, "TablePlatos");
        esperar(robot, () -> robot.filaVistaDeTexto(tblPlatos, 1, NOMBRE_PLATO) >= 0,
                "plato nuevo visible en la tabla");

        fase = 5;
        paso("Seleccione el plato recién creado",
                "Seleccione el plato en la tabla. Al seleccionarlo se activa el panel Variantes del Plato.");
        int filaPlato = robot.filaVistaDeTexto(tblPlatos, 1, NOMBRE_PLATO);
        int colVistaNombre = robot.edt(() -> tblPlatos.convertColumnIndexToView(1));
        robot.clicCelda(tblPlatos, filaPlato, colVistaNombre);
        JTextField txtId = (JTextField) robot.campo(sistema, "txtIdPlato");
        esperar(robot, () -> {
            String id = robot.texto(txtId);
            return id != null && !id.trim().isEmpty();
        }, "código del plato cargado en el formulario");

        fase = 6;
        paso("Abra el modal Configurar Variantes y agregue el grupo",
                "Pulse Configurar Variantes, escriba Tamaño y deje la selección única: el cliente elige un solo tamaño por plato.");
        robot.clic((JButton) robot.campo(sistema, "btnConfigurarVariantes"));
        DialogoConfigurarVariantes dlg = robot.esperarVentana(DialogoConfigurarVariantes.class);
        robot.reemplazarTexto((JTextField) robot.campo(dlg, "txtNombreGrupo"), GRUPO);
        javax.swing.JRadioButton rbUnica = (javax.swing.JRadioButton) robot.campo(dlg, "rbUnica");
        if (!robot.edt(rbUnica::isSelected)) {
            robot.clic(rbUnica);
        }
        robot.clic((JButton) robot.campo(dlg, "btnGuardarGrupo"));
        JTable tblGrupos = (JTable) robot.campo(dlg, "tblGrupos");
        esperar(robot, () -> robot.edt(() -> tblGrupos.getModel().getRowCount() >= 1
                && GRUPO.equals(String.valueOf(tblGrupos.getModel().getValueAt(0, 1)))),
                "grupo Tamaño creado");
        robot.clicCelda(tblGrupos, 0, 0);

        fase = 7;
        paso("Agregue las opciones del grupo",
                "Con el grupo seleccionado, agregue en una sola pasada: Personal, Mediano y Familiar.");
        robot.reemplazarTexto((JTextField) robot.campo(dlg, "txtOpcionesRapidas"), String.join(", ", OPCIONES));
        robot.clic((JButton) robot.campo(dlg, "btnAgregarOpcionesRapidas"));
        JTable tblOpciones = (JTable) robot.campo(dlg, "tblOpciones");
        esperar(robot, () -> robot.edt(() -> tblOpciones.getModel().getRowCount() >= OPCIONES.length),
                "opciones creadas (" + OPCIONES.length + ")");
        robot.clic((JButton) robot.campo(dlg, "btnCerrar"));
        esperar(robot, () -> !robot.edt(dlg::isShowing), "modal Configurar Variantes cerrado");

        fase = 8;
        paso("Plato con variantes asignadas",
                "El plato ya tiene su grupo Tamaño con tres opciones. Ahora, en la comandera, podrá pedir este mismo plato dos veces con variantes distintas.");
    }

    /** Diálogo "Selección" (UNICA/MULTIPLE): elige UNICA y acepta. */
    private static void confirmarDialogoSeleccion(DiaE2ERobot robot) throws Exception {
        JDialog dialogo = robot.esperarDialogo("Selección");
        List<JComboBox> combos = new ArrayList<>();
        DiaE2ERobot.recolectarComponentes(dialogo, JComboBox.class, combos);
        if (combos.isEmpty()) {
            throw new AssertionError("El diálogo de selección no trae el selector UNICA/MULTIPLE.");
        }
        robot.seleccionarCombo(combos.get(0), "UNICA");
        AtomicReference<JButton> aceptar = new AtomicReference<>();
        robot.edt(() -> {
            List<JButton> botones = new ArrayList<>();
            DiaE2ERobot.recolectarComponentes(dialogo, JButton.class, botones);
            for (JButton b : botones) {
                String t = b.getText() == null ? "" : b.getText();
                if (t.contains("Aceptar") || t.contains("OK") || t.contains("Confirmar")) {
                    aceptar.set(b);
                    break;
                }
            }
            return null;
        });
        if (aceptar.get() != null) {
            robot.clic(aceptar.get());
        } else {
            robot.tecla(KeyEvent.VK_ENTER);
        }
        esperar(robot, () -> robot.edt(() -> !dialogo.isShowing()), "diálogo de selección cerrado");
    }
}
