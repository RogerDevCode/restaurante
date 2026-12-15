package Vista;

import java.awt.Component;
import java.awt.Container;
import java.nio.file.Path;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JTabbedPane;
import javax.swing.JTextField;
import javax.swing.UIManager;

/**
 * Bloque -1 del plan de pruebas por pantalla: smoke traversal de TODAS las
 * superficies Swing (tabs principales + sub-tabpanels + diálogo de Inventario).
 * Abre cada tabpanel, aserta título/visible y que no aparezca un diálogo de
 * error; verifica ausencias por modo (Informes solo existe en remoto+admin).
 * Válida en monolito y en remoto (lo detecta por el adaptador HTTP presente).
 * Imprime SMOKE_PANTALLAS_E2E_OK.
 */
public class SmokePantallasE2EVirtual {

    public static void main(String[] args) throws Exception {
        if (!"SI".equals(System.getProperty("e2e.permitir"))) {
            System.err.println("E2E requiere autorización: relanza con -De2e.permitir=SI");
            System.exit(2);
        }
        Path dirE2E = Path.of(System.getenv().getOrDefault("E2E_WORKDIR", System.getProperty("java.io.tmpdir")));
        System.setProperty("user.home", dirE2E.toString());
        System.setProperty("modo.automatizado", "true");
        System.setProperty("PDF_FACTURAS_DIR", dirE2E.resolve("facturas").toString());

        Throwable fallo = null;
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            DiaE2ERobot robot = new DiaE2ERobot();

            System.out.println("== [SmokePantallas] Paso 1: Login ==");
            restaurante.Restaurante.lanzarLogin();
            FrmLogin login = robot.esperarVentana(FrmLogin.class);
            robot.edt(() -> { login.setLocationRelativeTo(null); return null; });
            robot.reemplazarTexto((JTextField) robot.campo(login, "txtIdentificador"),
                    SeedBaseE2EVirtual.credencialObligatoria("E2E_LOGIN_USERNAME"));
            robot.reemplazarTexto((JTextField) robot.campo(login, "txtPass"),
                    SeedBaseE2EVirtual.credencialObligatoria("E2E_LOGIN_PASSWORD"));
            robot.clic((Component) robot.campo(login, "btnIniciar"));
            Sistema sistema = robot.esperarVentana(Sistema.class);
            robot.edt(() -> {
                sistema.setExtendedState(JFrame.MAXIMIZED_BOTH);
                sistema.setVisible(true);
                return null;
            });
            robot.esperar(() -> sistema.isShowing() && sistema.getBtnAtencionDirecta().isShowing(),
                    "Sistema autenticado");
            boolean remoto = robot.edt(() -> robot.campo(sistema, "adaptadorConfigHttp") != null);
            System.out.println("Modo detectado: " + (remoto ? "REMOTO" : "MONOLITO"));

            System.out.println("== [SmokePantallas] Paso 2: tabs principales ==");
            JTabbedPane tabs = sistema.getJTabbedPane1();
            int total = robot.edt(tabs::getTabCount);
            for (int i = 0; i < total; i++) {
                final int idx = i;
                String titulo = robot.edt(() -> tabs.getTitleAt(idx));
                if ("Categorías".equals(titulo)) {
                    // La cabecera de la ultima tab queda fuera del viewport a 1366px;
                    // la navegacion real del operador es el boton lateral.
                    robot.clic((Component) robot.campo(sistema, "btnCategorias"));
                } else {
                    robot.seleccionarPestaña(tabs, titulo);
                }
                robot.esperar(() -> tabs.getSelectedIndex() == idx && tabs.isShowing(),
                        "tab visible: " + titulo);
                System.out.println("OK   tab principal: " + titulo);
            }
            exigirSinDialogoDeError(robot, "tras recorrer tabs principales");

            System.out.println("== [SmokePantallas] Paso 3: sub-tabpanels de Datos de la Empresa ==");
            robot.seleccionarPestaña(tabs, "Datos de la Empresa");
            JTabbedPane tabConfig = (JTabbedPane) robot.campo(sistema, "tabConfigDerecha");
            recorrerSubtabs(robot, tabConfig, "Config");

            System.out.println("== [SmokePantallas] Paso 4: sub-tabpanels de Dashboard ==");
            robot.seleccionarPestaña(tabs, "Dashboard");
            JTabbedPane tabInterno = (JTabbedPane) robot.campo(sistema, "tabDashboardInterno");
            recorrerSubtabs(robot, tabInterno, "DashboardInterno");
            JTabbedPane tabLeft = (JTabbedPane) robot.campo(sistema, "tabLeftDashboard");
            robot.seleccionarPestaña(tabInterno, "Rendimiento");
            recorrerSubtabs(robot, tabLeft, "DashboardLeft");
            boolean informesPresente = robot.edt(() -> tabInterno.indexOfTab("Informes") >= 0);
            if (remoto) {
                exigir(informesPresente, "Informes debe existir en remoto+admin");
                System.out.println("OK   tab Informes presente (remoto+admin)");
                robot.seleccionarPestaña(tabInterno, "Informes");
                robot.esperar(() -> tabInterno.getSelectedComponent() != null
                        && tabInterno.isShowing(), "panel Informes montado");
            } else {
                exigir(!informesPresente, "Informes no debe existir en monolito");
                System.out.println("OK   tab Informes ausente en monolito (por diseño)");
            }
            exigirSinDialogoDeError(robot, "tras recorrer Dashboard");

            System.out.println("== [SmokePantallas] Paso 5: diálogo de Inventario (ambas tabs) ==");
            JButton btnInventario = (JButton) robot.campo(sistema, "btnInventario");
            robot.clic(btnInventario);
            DialogoInventario dlg = robot.esperarVentana(DialogoInventario.class);
            JTabbedPane tabsInv = (JTabbedPane) robot.campo(dlg, "tabs");
            recorrerSubtabs(robot, tabsInv, "Inventario");
            JButton btnCerrar = buscarBotonPorTexto(dlg, "Cerrar");
            if (btnCerrar != null) {
                robot.clic(btnCerrar);
            } else {
                robot.edt(() -> { dlg.dispose(); return null; });
            }
            robot.esperar(() -> !dlg.isShowing(), "diálogo de Inventario cerrado");
            System.out.println("OK   diálogo de Inventario recorrido y cerrado");

            System.out.println("SMOKE_PANTALLAS_E2E_OK");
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

    private static void recorrerSubtabs(DiaE2ERobot robot, JTabbedPane tabs, String grupo) throws Exception {
        int total = robot.edt(tabs::getTabCount);
        for (int i = 0; i < total; i++) {
            final int idx = i;
            String titulo = robot.edt(() -> tabs.getTitleAt(idx));
            robot.seleccionarPestaña(tabs, titulo);
            robot.esperar(() -> tabs.getSelectedIndex() == idx && tabs.isShowing(),
                    grupo + ": subtab visible: " + titulo);
            System.out.println("OK   " + grupo + " :: " + titulo);
        }
    }

    private static void exigirSinDialogoDeError(DiaE2ERobot robot, String contexto) throws Exception {
        robot.esperar(() -> {
            try {
                return robot.edt(() -> java.util.Arrays.stream(java.awt.Window.getWindows())
                        .filter(w -> w.isShowing() && w instanceof JDialog)
                        .map(w -> ((JDialog) w).getTitle())
                        .noneMatch(tit -> tit != null && (tit.toLowerCase().contains("error")
                                || tit.toLowerCase().contains("advertencia")
                                || tit.toLowerCase().contains("acceso"))));
            } catch (Exception ex) {
                return false;
            }
        }, "sin diálogo de error " + contexto);
    }

    private static void exigir(boolean condicion, String mensaje) {
        if (!condicion) {
            throw new AssertionError(mensaje);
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
}
