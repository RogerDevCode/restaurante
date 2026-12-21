package Vista;

import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Toolkit;
import java.awt.Window;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.UIManager;

/**
 * E2E en Xvfb :99 para validar la combinatoria de controles de Inventario
 * (ítems 16–17 del plan): creación de productos inventariables (normal y en alerta),
 * filtros de búsqueda y "Solo alertas", Entrada, Ajuste con validación negativa
 * de motivo, pestaña Movimientos con filtro por producto y cierre por botón.
 */
public class InventarioE2EVirtual {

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

            System.out.println("== [E2E Inventario] Paso 1: Login interactivo ==");
            restaurante.Restaurante.lanzarLogin();
            FrmLogin login = robot.esperarVentana(FrmLogin.class);
            robot.edt(() -> {
                login.setLocationRelativeTo(null);
                return null;
            });
            robot.reemplazarTexto((JTextField) robot.campo(login, "txtIdentificador"),
                    SeedBaseE2EVirtual.credencialObligatoria("E2E_LOGIN_USERNAME"));
            robot.reemplazarTexto((JTextField) robot.campo(login, "txtPass"),
                    SeedBaseE2EVirtual.credencialObligatoria("E2E_LOGIN_PASSWORD"));
            robot.clic((Component) robot.campo(login, "btnIniciar"));

            Sistema sistema = robot.esperarVentana(Sistema.class);
            robot.edt(() -> {
                Dimension viewport = Toolkit.getDefaultToolkit().getScreenSize();
                sistema.setExtendedState(JFrame.NORMAL);
                sistema.setBounds(0, 0, viewport.width, viewport.height);
                sistema.setVisible(true);
                sistema.revalidate();
                return null;
            });
            robot.esperar(() -> sistema.isShowing() && sistema.getBtnAtencionDirecta().isShowing(),
                    "Ventana Sistema autenticada");

            System.out.println("== [E2E Inventario] Paso 2: Registrar productos inventariables (normal + alerta) ==");
            robot.clic((Component) robot.campo(sistema, "btnPlatos"));
            JTextField txtNombrePlato = (JTextField) robot.campo(sistema, "txtNombrePlato");
            JTextField txtPrecioPlato = (JTextField) robot.campo(sistema, "txtPrecioPlato");
            JCheckBox chkControlaStock = (JCheckBox) robot.campo(sistema, "chkControlaStock");
            JTextField txtStockActual = (JTextField) robot.campo(sistema, "txtStockActualPlato");
            JTextField txtStockMinimo = (JTextField) robot.campo(sistema, "txtStockMinimoPlato");
            JButton btnGuardarPlato = (JButton) robot.campo(sistema, "btnGuardarPlato");
            JTable tablePlatos = (JTable) robot.campo(sistema, "TablePlatos");

            robot.esperar(() -> txtNombrePlato.isShowing() && btnGuardarPlato.isShowing(),
                    "Formulario de Platos visible");

            String sufijo = String.valueOf(System.nanoTime() % 100000L);
            String prodNormal = "Refresco Cola E2E " + sufijo;
            String prodAlerta = "Agua Alerta E2E " + sufijo;

            crearProductoInventariable(robot, txtNombrePlato, txtPrecioPlato, chkControlaStock,
                    txtStockActual, txtStockMinimo, btnGuardarPlato, tablePlatos,
                    prodNormal, "2.50", "15", "4");
            crearProductoInventariable(robot, txtNombrePlato, txtPrecioPlato, chkControlaStock,
                    txtStockActual, txtStockMinimo, btnGuardarPlato, tablePlatos,
                    prodAlerta, "1.50", "2", "5");

            System.out.println("== [E2E Inventario] Paso 3: Abrir DialogoInventario y probar filtros ==");
            JButton btnInventario = (JButton) robot.campo(sistema, "btnInventario");
            new Thread(() -> javax.swing.SwingUtilities.invokeLater(btnInventario::doClick), "e2e-abrir-inventario").start();

            DialogoInventario dlgInv = robot.esperarVentana(DialogoInventario.class);
            JTable tblExistencias = (JTable) robot.campo(dlgInv, "tablaExistencias");
            JTextField txtBuscar = (JTextField) robot.campo(dlgInv, "txtBuscar");
            JCheckBox chkSoloAlertas = (JCheckBox) robot.campo(dlgInv, "chkSoloAlertas");

            robot.esperar(() -> buscarFilaConStock(robot, tblExistencias, prodNormal, "15") >= 0
                    && buscarFilaConStock(robot, tblExistencias, prodAlerta, "2") >= 0,
                    "Ambos productos visibles en Existencias");

            // Filtro de texto
            robot.reemplazarTexto(txtBuscar, "Agua Alerta");
            robot.esperar(() -> buscarFilaPorTexto(robot, tblExistencias, prodAlerta) >= 0
                    && buscarFilaPorTexto(robot, tblExistencias, prodNormal) < 0,
                    "Filtro txtBuscar deja solo producto buscado");
            robot.reemplazarTexto(txtBuscar, "");
            robot.esperar(() -> buscarFilaPorTexto(robot, tblExistencias, prodNormal) >= 0,
                    "Limpiar txtBuscar restaura filas");

            // Filtro Solo alertas
            robot.clic(chkSoloAlertas);
            robot.esperar(() -> buscarFilaPorTexto(robot, tblExistencias, prodAlerta) >= 0
                    && buscarFilaPorTexto(robot, tblExistencias, prodNormal) < 0,
                    "chkSoloAlertas oculta stock normal y mantiene bajo mínimo");
            robot.clic(chkSoloAlertas);
            robot.esperar(() -> buscarFilaPorTexto(robot, tblExistencias, prodNormal) >= 0,
                    "Desmarcar chkSoloAlertas restaura stock normal");
            System.out.println("OK   filtros txtBuscar y chkSoloAlertas verificados");

            System.out.println("== [E2E Inventario] Paso 4: Entrada (+5) y Ajuste (-3 con validación de motivo) ==");
            seleccionarFila(robot, tblExistencias, prodNormal);
            JButton btnEntrada = (JButton) robot.campo(dlgInv, "btnEntrada");
            robot.clic(btnEntrada);
            JDialog dlgEntrada = esperarDialogoPorTitulo(robot, "Registrar Entrada de Inventario");
            List<JTextField> camposEntrada = new ArrayList<>();
            DiaE2ERobot.recolectarComponentes(dlgEntrada, JTextField.class, camposEntrada);
            exigir(camposEntrada.size() >= 2, "campos de Entrada no encontrados");
            robot.reemplazarTexto(camposEntrada.get(0), "5");
            robot.reemplazarTexto(camposEntrada.get(1), "Reposicion E2E");
            robot.clic(buscarBotonPorTexto(dlgEntrada, "Aceptar", "OK"));
            robot.esperar(() -> buscarFilaConStock(robot, tblExistencias, prodNormal, "20") >= 0,
                    "Stock actualizado a 20 tras Entrada");
            System.out.println("OK   Entrada +5 aplicada (15 -> 20)");

            // Ajuste negativo: primero sin motivo (validación), luego con motivo válido
            seleccionarFila(robot, tblExistencias, prodNormal);
            JButton btnAjuste = (JButton) robot.campo(dlgInv, "btnAjuste");
            robot.clic(btnAjuste);
            JDialog dlgAjusteMal = esperarDialogoPorTitulo(robot, "Registrar Ajuste / Merma");
            List<JTextField> camposAjusteMal = new ArrayList<>();
            DiaE2ERobot.recolectarComponentes(dlgAjusteMal, JTextField.class, camposAjusteMal);
            robot.reemplazarTexto(camposAjusteMal.get(0), "-3");
            robot.reemplazarTexto(camposAjusteMal.get(1), "");
            robot.clic(buscarBotonPorTexto(dlgAjusteMal, "Aceptar", "OK"));
            JDialog dlgWarn = esperarDialogoPorTitulo(robot, "Datos inválidos", "Motivo", "requerido", "Validación", "Error", "Advertencia");
            robot.clic(buscarBotonPorTexto(dlgWarn, "Aceptar", "OK"));
            robot.esperar(() -> !dlgWarn.isShowing(), "aviso de motivo requerido cerrado");

            seleccionarFila(robot, tblExistencias, prodNormal);
            robot.clic(btnAjuste);
            JDialog dlgAjusteOk = esperarDialogoPorTitulo(robot, "Registrar Ajuste / Merma");
            List<JTextField> camposAjusteOk = new ArrayList<>();
            DiaE2ERobot.recolectarComponentes(dlgAjusteOk, JTextField.class, camposAjusteOk);
            robot.reemplazarTexto(camposAjusteOk.get(0), "-3");
            robot.reemplazarTexto(camposAjusteOk.get(1), "Merma E2E");
            robot.clic(buscarBotonPorTexto(dlgAjusteOk, "Aceptar", "OK"));
            robot.esperar(() -> buscarFilaConStock(robot, tblExistencias, prodNormal, "17") >= 0,
                    "Stock actualizado a 17 tras Ajuste");
            System.out.println("OK   Ajuste -3 aplicado con validación de motivo (20 -> 17)");

            System.out.println("== [E2E Inventario] Paso 5: Tab Movimientos y filtro por producto ==");
            seleccionarFila(robot, tblExistencias, prodNormal);
            JButton btnVerMov = (JButton) robot.campo(dlgInv, "btnVerMovProducto");
            robot.clic(btnVerMov);
            JTabbedPane tabsInv = (JTabbedPane) robot.campo(dlgInv, "tabs");
            JTable tblMovimientos = (JTable) robot.campo(dlgInv, "tablaMovimientos");
            @SuppressWarnings("unchecked")
            JComboBox<Object> cbFiltroMov = (JComboBox<Object>) robot.campo(dlgInv, "cbProductoMovimientos");

            robot.esperar(() -> {
                try {
                    return robot.edt(tabsInv::getSelectedIndex) == 1 && tblMovimientos.isShowing();
                } catch (Exception ex) {
                    return false;
                }
            }, "Pestaña Movimientos activa");
            robot.esperar(() -> buscarFilaPorTexto(robot, tblMovimientos, "Reposicion E2E") >= 0
                    && buscarFilaPorTexto(robot, tblMovimientos, "Merma E2E") >= 0,
                    "Movimientos ENTRADA y AJUSTE visibles en tablaMovimientos");
            robot.seleccionarComboPorIndice(cbFiltroMov, 0); // Todos
            robot.esperar(() -> {
                try {
                    return robot.edt(tblMovimientos::getRowCount) >= 2;
                } catch (Exception ex) {
                    return false;
                }
            }, "Filtro Todos en Movimientos muestra al menos 2 filas");
            System.out.println("OK   Movimientos verificados y filtro por producto ejercido");

            System.out.println("== [E2E Inventario] Paso 6: Cerrar DialogoInventario por botón ==");
            JButton btnCerrar = buscarBotonPorTexto(dlgInv, "Cerrar");
            exigir(btnCerrar != null, "botón Cerrar no localizado en DialogoInventario");
            robot.clic(btnCerrar);
            robot.esperar(() -> !dlgInv.isShowing(), "DialogoInventario cerrado por botón");

            System.out.println("INVENTARIO_E2E_OK");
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

    private static void crearProductoInventariable(
            DiaE2ERobot robot, JTextField txtNombre, JTextField txtPrecio, JCheckBox chkControla,
            JTextField txtStockActual, JTextField txtStockMinimo, JButton btnGuardar,
            JTable tabla, String nombre, String precio, String stock, String minimo) throws Exception {
        robot.reemplazarTexto(txtNombre, nombre);
        robot.reemplazarTexto(txtPrecio, precio);
        robot.edt(() -> {
            if (!chkControla.isSelected()) {
                chkControla.doClick();
            }
            return null;
        });
        robot.esperar(() -> chkControla.isSelected() && txtStockActual.isEnabled(),
                "Campos de stock habilitados");
        robot.reemplazarTexto(txtStockActual, stock);
        robot.reemplazarTexto(txtStockMinimo, minimo);
        robot.clic(btnGuardar);
        robot.esperar(() -> buscarFilaPorTexto(robot, tabla, nombre) >= 0,
                "Producto inventariable visible en TablePlatos: " + nombre);
    }

    private static void seleccionarFila(DiaE2ERobot robot, JTable tabla, String nombre) throws Exception {
        int fila = buscarFilaPorTexto(robot, tabla, nombre);
        exigir(fila >= 0, "No se encontró fila para " + nombre);
        robot.clicCelda(tabla, fila, 0);
    }

    private static JDialog esperarDialogoPorTitulo(DiaE2ERobot robot, String... fragmentos) throws Exception {
        final JDialog[] encontrado = new JDialog[1];
        robot.esperar(() -> {
            try {
                return robot.edt(() -> {
                    for (Window w : Window.getWindows()) {
                        if (w.isShowing() && w instanceof JDialog d && d.getTitle() != null) {
                            for (String f : fragmentos) {
                                if (d.getTitle().toLowerCase().contains(f.toLowerCase())) {
                                    encontrado[0] = d;
                                    return true;
                                }
                            }
                        }
                    }
                    return false;
                });
            } catch (Exception ex) {
                return false;
            }
        }, "diálogo con título: " + String.join("/", fragmentos));
        return encontrado[0];
    }

    private static JButton buscarBotonPorTexto(Container raiz, String... textos) {
        List<JButton> botones = new ArrayList<>();
        DiaE2ERobot.recolectarComponentes(raiz, JButton.class, botones);
        for (JButton b : botones) {
            if (!b.isShowing() || !b.isEnabled() || b.getText() == null) {
                continue;
            }
            for (String t : textos) {
                if (b.getText().trim().equalsIgnoreCase(t) || b.getText().contains(t)) {
                    return b;
                }
            }
        }
        return null;
    }

    private static int buscarFilaPorTexto(DiaE2ERobot robot, JTable tabla, String esperado) {
        try {
            return robot.edt(() -> {
                for (int r = 0; r < tabla.getRowCount(); r++) {
                    for (int c = 0; c < tabla.getColumnCount(); c++) {
                        Object v = tabla.getValueAt(r, c);
                        if (v != null && v.toString().toLowerCase().contains(esperado.toLowerCase())) {
                            return r;
                        }
                    }
                }
                return -1;
            });
        } catch (Exception ex) {
            return -1;
        }
    }

    private static int buscarFilaConStock(DiaE2ERobot robot, JTable tabla, String nombre, String stock) {
        try {
            return robot.edt(() -> {
                for (int r = 0; r < tabla.getRowCount(); r++) {
                    boolean tieneNombre = false;
                    boolean tieneStock = false;
                    for (int c = 0; c < tabla.getColumnCount(); c++) {
                        Object v = tabla.getValueAt(r, c);
                        if (v == null) continue;
                        String s = v.toString().trim();
                        if (s.equalsIgnoreCase(nombre)) tieneNombre = true;
                        if (s.equals(stock)) tieneStock = true;
                    }
                    if (tieneNombre && tieneStock) return r;
                }
                return -1;
            });
        } catch (Exception ex) {
            return -1;
        }
    }

    private static void exigir(boolean condicion, String mensaje) {
        if (!condicion) {
            throw new AssertionError(mensaje);
        }
    }
}
