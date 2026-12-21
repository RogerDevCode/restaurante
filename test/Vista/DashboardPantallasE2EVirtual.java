package Vista;

import java.awt.Component;
import java.nio.file.Path;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.UIManager;

/**
 * E2E de las pantallas del Dashboard (ítems 29–34 del plan por dependencia):
 * Ventas y Métricas (KPIs con valores), Directorio de Clientes, Rendimiento
 * con sus dos tabs izquierdos (Top Platos, Mesoneros) e Informes (solo remoto).
 * Imprime DASHBOARD_PANTALLAS_E2E_OK.
 */
public class DashboardPantallasE2EVirtual {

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

            System.out.println("== [Dashboard] Paso 1: Login ==");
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

            System.out.println("== [Dashboard] Paso 2: Ventas y Métricas (KPIs con valores) ==");
            robot.clic((Component) robot.campo(sistema, "btnDashboard"));
            JTabbedPane tabs = sistema.getJTabbedPane1();
            robot.seleccionarPestaña(tabs, "Dashboard");
            JTabbedPane tabInterno = (JTabbedPane) robot.campo(sistema, "tabDashboardInterno");
            robot.seleccionarPestaña(tabInterno, "Ventas y Métricas");
            JLabel lblResumenUsd = (JLabel) robot.campo(sistema, "lblResumenUsd");
            JLabel lblResumenBs = (JLabel) robot.campo(sistema, "lblResumenBs");
            JLabel lblVentasHoy = (JLabel) robot.campo(sistema, "lblVentasHoy");
            JTable tblMetodos = (JTable) robot.campo(sistema, "tableMetodosResumen");
            robot.esperar(() -> textoContiene(robot, lblResumenUsd, "$"),
                    "KPI resumen USD con valor");
            robot.esperar(() -> textoContiene(robot, lblResumenBs, "Bs"),
                    "KPI resumen Bs con valor");
            exigir(robot.edt(lblVentasHoy::isShowing), "KPI ventas de hoy no visible");
            robot.esperar(() -> textoContiene(robot, lblVentasHoy, "Cortesías: $")
                    && textoContiene(robot, lblVentasHoy, "Ingreso por ventas: $"),
                    "KPI de ventas con consumo facturado, cortesías e ingreso neto");
            verificarKpiVentasSinRecorte(robot, sistema, lblVentasHoy, 1366, 711);
            verificarKpiVentasSinRecorte(robot, sistema, lblVentasHoy, 1024, 600);
            verificarKpiVentasSinRecorte(robot, sistema, lblVentasHoy, 1366, 711);
            exigir(robot.edt(tblMetodos::isShowing), "tabla de métodos de pago no visible");
            System.out.println("OK   Ventas y Métricas: resumen USD/Bs con valores "
                    + textoDe(robot, lblResumenUsd) + " / " + textoDe(robot, lblResumenBs));

            System.out.println("== [Dashboard] Paso 3: Directorio de Clientes (tabla + búsqueda) ==");
            robot.seleccionarPestaña(tabInterno, "Directorio de Clientes");
            JTable tblClientes = (JTable) robot.campo(sistema, "tableClientes");
            JTextField txtBuscarCliente = (JTextField) robot.campo(sistema, "txtBuscarCliente");
            robot.esperar(() -> {
                try {
                    return robot.edt(tblClientes::getRowCount) >= 1;
                } catch (Exception ex) {
                    return false;
                }
            }, "directorio con al menos el cliente del fixture");
            int filasIniciales = robot.edt(tblClientes::getRowCount);
            robot.reemplazarTexto(txtBuscarCliente, "ZZZ_NO_EXISTE_E2E");
            robot.tecla(java.awt.event.KeyEvent.VK_ENTER);
            robot.esperar(() -> {
                try {
                    return robot.edt(tblClientes::getRowCount) == 0;
                } catch (Exception ex) {
                    return false;
                }
            }, "búsqueda sin coincidencias deja tabla clientes vacía");
            robot.reemplazarTexto(txtBuscarCliente, "");
            robot.tecla(java.awt.event.KeyEvent.VK_ENTER);
            robot.esperar(() -> {
                try {
                    return robot.edt(tblClientes::getRowCount) >= filasIniciales;
                } catch (Exception ex) {
                    return false;
                }
            }, "limpiar búsqueda restaura clientes");
            System.out.println("OK   Directorio de Clientes: " + filasIniciales + " filas + filtro txtBuscarCliente verificado");

            System.out.println("== [Dashboard] Paso 4: Rendimiento (tabs izquierdos) ==");
            robot.seleccionarPestaña(tabInterno, "Rendimiento");
            JTabbedPane tabLeft = (JTabbedPane) robot.campo(sistema, "tabLeftDashboard");
            robot.esperar(tabLeft::isShowing, "tabLeftDashboard visible en Rendimiento");
            robot.seleccionarPestaña(tabLeft, "Top Platos");
            JLabel lblTopUsd = (JLabel) robot.campo(sistema, "lblTopPlatosTotalUsd");
            JTable tblTop = (JTable) robot.campo(sistema, "tableTopPlatos");
            robot.esperar(() -> tblTop.isShowing(), "tabla Top Platos visible");
            robot.esperar(() -> textoContiene(robot, lblTopUsd, "$"), "KPI total Top Platos con valor");
            System.out.println("OK   Top Platos: KPI " + textoDe(robot, lblTopUsd));
            robot.seleccionarPestaña(tabLeft, "Mesoneros");
            JLabel lblMesUsd = (JLabel) robot.campo(sistema, "lblMesonerosTotalUsd");
            JTable tblMesoneros = (JTable) robot.campo(sistema, "tableMesonerosDashboard");
            robot.esperar(() -> tblMesoneros.isShowing(), "tabla Mesoneros dashboard visible");
            robot.esperar(() -> textoContiene(robot, lblMesUsd, "$"), "KPI total Mesoneros con valor");
            System.out.println("OK   Mesoneros (dashboard): KPI " + textoDe(robot, lblMesUsd));

            System.out.println("== [Dashboard] Paso 5: Informes segun modo ==");
            boolean informesPresente = robot.edt(() -> tabInterno.indexOfTab("Informes") >= 0);
            if (remoto) {
                exigir(informesPresente, "Informes debe existir en remoto+admin");
                robot.seleccionarPestaña(tabInterno, "Informes");
                javax.swing.JComboBox<?> selTipo = (javax.swing.JComboBox<?>) robot.campo(sistema, "selTipoInforme");
                javax.swing.JComboBox<?> selPeriodo = (javax.swing.JComboBox<?>) robot.campo(sistema, "selPeriodoInforme");
                javax.swing.JComboBox<?> selFormato = (javax.swing.JComboBox<?>) robot.campo(sistema, "selFormatoInforme");
                JTextField txtDesde = (JTextField) robot.campo(sistema, "txtDesdeInforme");
                JTextField txtHasta = (JTextField) robot.campo(sistema, "txtHastaInforme");
                javax.swing.JButton btnDescargar = (javax.swing.JButton) robot.campo(sistema, "btnDescargarInforme");
                javax.swing.JButton btnImprimir = (javax.swing.JButton) robot.campo(sistema, "btnImprimirInforme");
                robot.esperar(() -> selTipo.isShowing() && btnDescargar.isShowing() && btnImprimir.isShowing(),
                        "controles de Informes visibles");
                exigir(!robot.edt(txtDesde::isEnabled) && !robot.edt(txtHasta::isEnabled),
                        "txtDesde/txtHasta deben iniciar deshabilitados en período Hoy");
                robot.seleccionarComboPorIndice(selPeriodo, 4); // Personalizado
                robot.esperar(() -> {
                    try {
                        return robot.edt(txtDesde::isEnabled) && robot.edt(txtHasta::isEnabled);
                    } catch (Exception ex) {
                        return false;
                    }
                }, "txtDesde/txtHasta habilitados en período Personalizado");
                robot.seleccionarComboPorIndice(selPeriodo, 0); // Hoy
                robot.seleccionarComboPorIndice(selFormato, 1); // PDF
                robot.seleccionarComboPorIndice(selTipo, 0);
                System.out.println("OK   Informes presente y combinatoria de período/formato verificada (remoto)");
            } else {
                exigir(!informesPresente, "Informes no debe montarse en monolito");
                System.out.println("OK   Informes ausente en monolito (por diseño)");
            }

            System.out.println("DASHBOARD_PANTALLAS_E2E_OK");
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

    private static boolean textoContiene(DiaE2ERobot robot, JLabel etiqueta, String fragmento) {
        try {
            String texto = robot.edt(etiqueta::getText);
            return texto != null && texto.contains(fragmento);
        } catch (Exception ex) {
            return false;
        }
    }

    private static String textoDe(DiaE2ERobot robot, JLabel etiqueta) throws Exception {
        return robot.edt(etiqueta::getText);
    }

    private static void verificarKpiVentasSinRecorte(DiaE2ERobot robot, Sistema sistema,
                                                       JLabel etiqueta, int ancho, int alto) throws Exception {
        robot.edt(() -> {
            sistema.setExtendedState(JFrame.NORMAL);
            sistema.setSize(ancho, alto);
            sistema.validate();
            return null;
        });
        robot.esperar(() -> {
            try {
                var medidas = robot.edt(() -> new java.awt.Dimension[]{
                        etiqueta.getSize(), etiqueta.getPreferredSize()});
                return medidas[0].height > 0 && medidas[0].height >= medidas[1].height;
            } catch (Exception ex) {
                return false;
            }
        }, "KPI de ventas sin recorte a " + ancho + "x" + alto);
        var medidas = robot.edt(() -> new java.awt.Dimension[]{etiqueta.getSize(), etiqueta.getPreferredSize()});
        exigir(medidas[0].height >= medidas[1].height,
                "KPI de ventas recortado a " + ancho + "x" + alto + ": " + medidas[0] + " < " + medidas[1]);
    }

    private static void exigir(boolean condicion, String mensaje) {
        if (!condicion) {
            throw new AssertionError(mensaje);
        }
    }
}
