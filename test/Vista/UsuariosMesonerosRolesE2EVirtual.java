package Vista;

import Servicio.PoliticaAcceso;
import java.awt.Component;
import java.awt.Container;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPasswordField;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.UIManager;

/**
 * E2E de las pantallas de administración de personas (ítems 07–09 del plan):
 * alta de mesonero por la UI de Configuración, creación de usuario Cajero y
 * login con él, y edición de la matriz de Roles (solo monolito: en remoto los
 * controles están deshabilitados por diseño y así se aserta).
 * Imprime USUARIOS_MESONEROS_ROLES_E2E_OK.
 */
public class UsuariosMesonerosRolesE2EVirtual {

    public static void main(String[] args) throws Exception {
        if (!"SI".equals(System.getProperty("e2e.permitir"))) {
            System.err.println("E2E requiere autorización: relanza con -De2e.permitir=SI");
            System.exit(2);
        }
        Path dirE2E = Path.of(System.getenv().getOrDefault("E2E_WORKDIR", System.getProperty("java.io.tmpdir")));
        System.setProperty("user.home", dirE2E.toString());
        System.setProperty("modo.automatizado", "true");
        System.setProperty("PDF_FACTURAS_DIR", dirE2E.resolve("facturas").toString());

        String sufijo = String.valueOf(System.nanoTime() % 100000000L);
        String nombreMesonero = "Mesonero E2E " + sufijo;
        String cedulaMesonero = "V" + (20000000L + (System.nanoTime() % 90000000L));
        String correoCajero = "cajero.e2e." + sufijo + "@test.local";
        String claveCajero = "ClaveCajero99";

        Throwable fallo = null;
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            DiaE2ERobot robot = new DiaE2ERobot();

            System.out.println("== [UsuariosRoles] Paso 1: Login admin ==");
            Sistema sistema = login(robot,
                    SeedBaseE2EVirtual.credencialObligatoria("E2E_LOGIN_USERNAME"),
                    SeedBaseE2EVirtual.credencialObligatoria("E2E_LOGIN_PASSWORD"));
            final Sistema sistemaInicial = sistema;
            boolean remoto = robot.edt(() -> robot.campo(sistemaInicial, "adaptadorConfigHttp") != null);
            System.out.println("Modo detectado: " + (remoto ? "REMOTO" : "MONOLITO"));

            System.out.println("== [UsuariosRoles] Paso 2: alta y desactivación de mesonero por UI (Configuración) ==");
            robot.clic((Component) robot.campo(sistema, "btnConfig"));
            JTabbedPane tabConfig = (JTabbedPane) robot.campo(sistema, "tabConfigDerecha");
            robot.seleccionarPestaña(tabConfig, "Mesoneros");
            JTextField txtNombreMesonero = (JTextField) robot.campo(sistema, "txtMesoneroNombre");
            JTextField txtCedulaMesonero = (JTextField) robot.campo(sistema, "txtMesoneroCedula");
            JTextField txtTelefonoMesonero = (JTextField) robot.campo(sistema, "txtMesoneroTelefono");
            JCheckBox chkMesoneroActivo = (JCheckBox) robot.campo(sistema, "chkMesoneroActivo");
            JTable tblMesoneros = (JTable) robot.campo(sistema, "tableMesonerosConfig");
            robot.esperar(txtNombreMesonero::isShowing, "tab Mesoneros visible");
            robot.reemplazarTexto(txtNombreMesonero, nombreMesonero);
            robot.reemplazarTexto(txtCedulaMesonero, cedulaMesonero);
            robot.reemplazarTexto(txtTelefonoMesonero, "0414-5550101");
            JButton btnGuardarMesonero = buscarBotonPorTexto(
                    (Container) tabConfig.getComponentAt(tabConfig.getSelectedIndex()), "Guardar");
            exigir(btnGuardarMesonero != null, "botón Guardar de Mesoneros no localizado");
            robot.clic(btnGuardarMesonero);
            robot.esperar(() -> filaContieneTexto(robot, tblMesoneros, nombreMesonero),
                    "mesonero creado visible en la tabla");
            // Seleccionar fila y desactivar mesonero
            int filaMes = filaIndiceConTexto(robot, tblMesoneros, nombreMesonero);
            exigir(filaMes >= 0, "fila del mesonero creado no encontrada");
            robot.clicCelda(tblMesoneros, filaMes, 0);
            robot.esperar(() -> {
                try {
                    return nombreMesonero.equals(robot.edt(txtNombreMesonero::getText).trim());
                } catch (Exception ex) {
                    return false;
                }
            }, "mesonero cargado en formulario al seleccionar fila");
            if (robot.edt(chkMesoneroActivo::isSelected)) {
                robot.clic(chkMesoneroActivo);
            }
            robot.clic(btnGuardarMesonero);
            robot.esperar(() -> filaContieneTexto(robot, tblMesoneros, "Vacaciones / Inactivo"),
                    "mesonero desactivado en UI");
            System.out.println("OK   mesonero '" + nombreMesonero + "' creado con teléfono y desactivado por UI");

            System.out.println("== [UsuariosRoles] Paso 3: crear usuario Cajero (tab Usuarios) ==");
            robot.clic((Component) robot.campo(sistema, "btnUsuarios"));
            JTable tableUsuarios = (JTable) robot.campo(sistema, "TableUsuarios");
            JTextField txtNombre = (JTextField) robot.campo(sistema, "txtNombre");
            JTextField txtCorreo = (JTextField) robot.campo(sistema, "txtCorreo");
            JPasswordField txtPass = (JPasswordField) robot.campo(sistema, "txtPass");
            @SuppressWarnings("unchecked")
            JComboBox<String> cbxRol = (JComboBox<String>) robot.campo(sistema, "cbxRol");
            JButton btnGuardarUsuario = (JButton) robot.campo(sistema, "btnIniciar");
            robot.esperar(() -> txtNombre.isShowing(), "tab Usuarios visible");
            robot.reemplazarTexto(txtNombre, "Cajero E2E " + sufijo);
            robot.reemplazarTexto(txtCorreo, correoCajero);
            robot.reemplazarTexto(txtPass, claveCajero);
            robot.seleccionarCombo(cbxRol, "Cajero");
            robot.clic(btnGuardarUsuario);
            robot.esperar(() -> filaConCorreo(robot, tableUsuarios, correoCajero),
                    "cajero creado visible en TableUsuarios");
            System.out.println("OK   usuario Cajero creado: " + correoCajero);

            if (remoto) {
                System.out.println("== [UsuariosRoles] Paso 4 (remoto): Roles deshabilitado por diseño ==");
                robot.clic((Component) robot.campo(sistema, "btnConfig"));
                robot.seleccionarPestaña(tabConfig, "Roles y accesos");
                JComboBox<?> cbRol = (JComboBox<?>) robot.campo(sistema, "cbRolAccesos");
                JButton btnGuardarPermisos = (JButton) robot.campo(sistema, "btnGuardarPermisosRol");
                robot.esperar(() -> !cbRol.isEnabled() && !btnGuardarPermisos.isEnabled(),
                        "controles de Roles deshabilitados en remoto");
                System.out.println("OK   roles: edición deshabilitada en remoto (por diseño)");
            } else {
                System.out.println("== [UsuariosRoles] Paso 4 (mono): quitar COBRAR_PEDIDOS y CONSULTAR_HISTORIAL al Cajero ==");
                robot.clic((Component) robot.campo(sistema, "btnConfig"));
                robot.seleccionarPestaña(tabConfig, "Roles y accesos");
                JComboBox<?> cbRol = (JComboBox<?>) robot.campo(sistema, "cbRolAccesos");
                robot.esperar(cbRol::isShowing, "tab Roles visible");
                robot.seleccionarCombo(cbRol, "Cajero");
                JCheckBox chkCobrar = checkDePermiso(robot, sistema, PoliticaAcceso.Accion.COBRAR_PEDIDOS);
                JCheckBox chkHistorial = checkDePermiso(robot, sistema, PoliticaAcceso.Accion.CONSULTAR_HISTORIAL);
                robot.esperar(chkCobrar::isEnabled, "checks de permisos habilitados");
                if (robot.edt(chkCobrar::isSelected)) {
                    robot.clic(chkCobrar);
                }
                if (robot.edt(chkHistorial::isSelected)) {
                    robot.clic(chkHistorial);
                }
                robot.clic((JButton) robot.campo(sistema, "btnGuardarPermisosRol"));
                JLabel lblEstado = (JLabel) robot.campo(sistema, "lblEstadoPermisosRol");
                robot.esperar(() -> {
                    try {
                        return robot.edt(lblEstado::getText).contains("guardados");
                    } catch (Exception ex) {
                        return false;
                    }
                }, "permisos guardados");
                System.out.println("OK   COBRAR_PEDIDOS y CONSULTAR_HISTORIAL retirados al rol Cajero");

                System.out.println("== [UsuariosRoles] Paso 5 (mono): login como Cajero sin permisos de cobro/historial ==");
                final Sistema sistemaACerrar = sistema;
                robot.edt(() -> { sistemaACerrar.dispose(); return null; });
                final Sistema sesionCajero = login(robot, correoCajero, claveCajero);
                robot.esperar(() -> {
                    try {
                        return !sesionCajero.getBtnFinalizar().isEnabled()
                                && !((Component) robot.campo(sesionCajero, "btnVentas")).isEnabled();
                    } catch (Exception ex) {
                        return false;
                    }
                }, "Finalizar y Historial (btnVentas) deshabilitados para Cajero sin permisos");
                System.out.println("OK   login con usuario nuevo y restricciones múltiples visibles en UI");

                System.out.println("== [UsuariosRoles] Paso 6 (mono): restaurar permisos como admin ==");
                robot.edt(() -> { sesionCajero.dispose(); return null; });
                sistema = login(robot,
                        SeedBaseE2EVirtual.credencialObligatoria("E2E_LOGIN_USERNAME"),
                        SeedBaseE2EVirtual.credencialObligatoria("E2E_LOGIN_PASSWORD"));
                robot.clic((Component) robot.campo(sistema, "btnConfig"));
                tabConfig = (JTabbedPane) robot.campo(sistema, "tabConfigDerecha");
                robot.seleccionarPestaña(tabConfig, "Roles y accesos");
                robot.seleccionarCombo((JComboBox<?>) robot.campo(sistema, "cbRolAccesos"), "Cajero");
                JCheckBox chkCobrar2 = checkDePermiso(robot, sistema, PoliticaAcceso.Accion.COBRAR_PEDIDOS);
                JCheckBox chkHistorial2 = checkDePermiso(robot, sistema, PoliticaAcceso.Accion.CONSULTAR_HISTORIAL);
                robot.esperar(chkCobrar2::isEnabled, "checks de permisos habilitados (restauración)");
                if (!robot.edt(chkCobrar2::isSelected)) {
                    robot.clic(chkCobrar2);
                }
                if (!robot.edt(chkHistorial2::isSelected)) {
                    robot.clic(chkHistorial2);
                }
                robot.clic((JButton) robot.campo(sistema, "btnGuardarPermisosRol"));
                JLabel lblEstado2 = (JLabel) robot.campo(sistema, "lblEstadoPermisosRol");
                robot.esperar(() -> {
                    try {
                        return robot.edt(lblEstado2::getText).contains("guardados");
                    } catch (Exception ex) {
                        return false;
                    }
                }, "permisos restaurados");
                System.out.println("OK   COBRAR_PEDIDOS restaurado al rol Cajero");
            }

            System.out.println("USUARIOS_MESONEROS_ROLES_E2E_OK");
        } catch (Throwable t) {
            fallo = t;
        } finally {
            fallo = SembradorPlatosUI.cerrarVentanas(fallo);
        }
        if (fallo != null) {
            System.err.println("E2E_FALLO: " + fallo.getMessage());
            fallo.printStackTrace(System.err);
            System.exit(1);
        }
        System.exit(0);
    }

    private static void descartarOptionPanes(DiaE2ERobot robot) throws Exception {
        // Al cerrar la sesion anterior puede quedar un JOptionPane modal (p. ej. de
        // confirmacion) que roba el foco al nuevo FrmLogin en Xvfb sin WM.
        for (int i = 0; i < 3; i++) {
            List<JButton> botones = new ArrayList<>();
            robot.edt(() -> {
                for (java.awt.Window w : java.awt.Window.getWindows()) {
                    if (w.isShowing() && w instanceof JDialog) {
                        DiaE2ERobot.recolectarComponentes(w, JButton.class, botones);
                    }
                }
                return null;
            });
            JButton ok = botones.stream()
                    .filter(b -> b.isShowing() && b.isEnabled())
                    .filter(b -> "OK".equals(b.getText()) || "Aceptar".equals(b.getText())
                            || "OptionPane.button".equals(b.getName()))
                    .findFirst()
                    .orElse(null);
            if (ok == null) {
                return;
            }
            robot.clic(ok);
            Thread.sleep(300);
        }
    }

    private static Sistema login(DiaE2ERobot robot, String usuario, String clave) throws Exception {
        descartarOptionPanes(robot);
        restaurante.Restaurante.lanzarLogin();
        FrmLogin login = robot.esperarVentana(FrmLogin.class);
        robot.edt(() -> { login.setLocationRelativeTo(null); return null; });
        JTextField txtId = (JTextField) robot.campo(login, "txtIdentificador");
        robot.esperar(txtId::isShowing, "campo de identificador visible");
        robot.edt(() -> { login.toFront(); login.requestFocusInWindow(); return null; });
        for (int intento = 0; intento < 10; intento++) {
            robot.clic(txtId);
            if (robot.edt(txtId::hasFocus)) {
                break;
            }
            Thread.sleep(200);
        }
        robot.reemplazarTexto(txtId, usuario);
        robot.reemplazarTexto((JTextField) robot.campo(login, "txtPass"), clave);
        robot.clic((Component) robot.campo(login, "btnIniciar"));
        Sistema sistema = robot.esperarVentana(Sistema.class);
        robot.edt(() -> {
            sistema.setExtendedState(JFrame.MAXIMIZED_BOTH);
            sistema.setVisible(true);
            return null;
        });
        robot.esperar(() -> sistema.isShowing() && sistema.getBtnAtencionDirecta().isShowing(),
                "Sistema autenticado como " + usuario);
        return sistema;
    }

    private static JCheckBox checkDePermiso(DiaE2ERobot robot, Sistema sistema,
            PoliticaAcceso.Accion accion) throws Exception {
        @SuppressWarnings("unchecked")
        Map<PoliticaAcceso.Accion, JCheckBox> checks =
                (Map<PoliticaAcceso.Accion, JCheckBox>) robot.campo(sistema, "checksPermisosRol");
        JCheckBox chk = checks.get(accion);
        exigir(chk != null, "sin check para la acción " + accion);
        return chk;
    }

    private static int filaIndiceConTexto(DiaE2ERobot robot, JTable tabla, String texto) {
        try {
            return robot.edt(() -> {
                for (int i = 0; i < tabla.getRowCount(); i++) {
                    for (int c = 0; c < tabla.getColumnCount(); c++) {
                        Object v = tabla.getValueAt(i, c);
                        if (v != null && texto.equals(String.valueOf(v))) {
                            return i;
                        }
                    }
                }
                return -1;
            });
        } catch (Exception ex) {
            return -1;
        }
    }

    private static boolean filaContieneTexto(DiaE2ERobot robot, JTable tabla, String texto) {
        try {
            return robot.edt(() -> {
                for (int i = 0; i < tabla.getModel().getRowCount(); i++) {
                    for (int c = 0; c < tabla.getModel().getColumnCount(); c++) {
                        Object v = tabla.getModel().getValueAt(i, c);
                        if (v != null && texto.equals(String.valueOf(v))) {
                            return true;
                        }
                    }
                }
                return false;
            });
        } catch (Exception ex) {
            return false;
        }
    }

    private static boolean filaConCorreo(DiaE2ERobot robot, JTable tabla, String correo) {
        try {
            return robot.edt(() -> {
                for (int i = 0; i < tabla.getModel().getRowCount(); i++) {
                    Object v = tabla.getModel().getValueAt(tabla.convertRowIndexToModel(i), 2);
                    if (correo.equals(String.valueOf(v))) {
                        return true;
                    }
                }
                return false;
            });
        } catch (Exception ex) {
            return false;
        }
    }

    private static JButton buscarBotonPorTexto(Container contenedor, String texto) {
        for (Component comp : contenedor.getComponents()) {
            if (comp instanceof JButton boton && boton.getText() != null && boton.getText().contains(texto)) {
                return boton;
            }
            if (comp instanceof Container hijo) {
                JButton encontrado = buscarBotonPorTexto(hijo, texto);
                if (encontrado != null) {
                    return encontrado;
                }
            }
        }
        return null;
    }

    private static void exigir(boolean condicion, String mensaje) {
        if (!condicion) {
            throw new AssertionError(mensaje);
        }
    }
}
