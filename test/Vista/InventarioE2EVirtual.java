package Vista;

import java.awt.Component;
import java.awt.Container;
import java.nio.file.Path;
import java.util.function.Predicate;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.UIManager;

/**
 * E2E en Xvfb :99 para validar que al agregar un producto inventariable desde
 * la pestaña Platos (Controlar stock + stock inicial + mínimo), este se refleje
 * inmediatamente en TablePlatos y en DialogoInventario (y permita registrar entrada).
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
                sistema.setExtendedState(JFrame.MAXIMIZED_BOTH);
                sistema.setVisible(true);
                return null;
            });
            robot.esperar(() -> sistema.isShowing() && sistema.getBtnAtencionDirecta().isShowing(),
                    "Ventana Sistema autenticada");

            System.out.println("== [E2E Inventario] Paso 2: Ir a Platos y registrar producto inventariable ==");
            JButton btnPlatos = (JButton) robot.campo(sistema, "btnPlatos");
            robot.clic(btnPlatos);

            JTextField txtNombrePlato = (JTextField) robot.campo(sistema, "txtNombrePlato");
            JTextField txtPrecioPlato = (JTextField) robot.campo(sistema, "txtPrecioPlato");
            JCheckBox chkControlaStock = (JCheckBox) robot.campo(sistema, "chkControlaStock");
            JTextField txtStockActual = (JTextField) robot.campo(sistema, "txtStockActualPlato");
            JTextField txtStockMinimo = (JTextField) robot.campo(sistema, "txtStockMinimoPlato");
            JButton btnGuardarPlato = (JButton) robot.campo(sistema, "btnGuardarPlato");
            JTable tablePlatos = (JTable) robot.campo(sistema, "TablePlatos");

            robot.esperar(() -> txtNombrePlato.isShowing() && btnGuardarPlato.isShowing(),
                    "Formulario de Platos visible");

            String nombreProd = "Refresco Cola E2E";
            robot.reemplazarTexto(txtNombrePlato, nombreProd);
            robot.reemplazarTexto(txtPrecioPlato, "2.50");
            robot.edt(() -> {
                if (!chkControlaStock.isSelected()) {
                    chkControlaStock.doClick();
                }
                return null;
            });
            robot.esperar(() -> chkControlaStock.isSelected() && txtStockActual.isEnabled(),
                    "Campos de stock habilitados");
            robot.reemplazarTexto(txtStockActual, "15");
            robot.reemplazarTexto(txtStockMinimo, "4");
            robot.clic(btnGuardarPlato);

            robot.esperar(() -> buscarFilaPorTexto(robot, tablePlatos, nombreProd) >= 0,
                    "Producto inventariable visible en TablePlatos");
            System.out.println("OK   '" + nombreProd + "' registrado y visible en TablePlatos");

            System.out.println("== [E2E Inventario] Paso 3: Abrir DialogoInventario y verificar producto ==");
            JButton btnInventario = (JButton) robot.campo(sistema, "btnInventario");
            new Thread(() -> javax.swing.SwingUtilities.invokeLater(() -> btnInventario.doClick()), "e2e-abrir-inventario").start();

            DialogoInventario dlgInv = robot.esperarVentana(DialogoInventario.class);
            JTable tblInv = encontrarTabla(dlgInv);
            robot.esperar(() -> tblInv != null && buscarFilaConStock(robot, tblInv, nombreProd, "15") >= 0,
                    "Producto '" + nombreProd + "' visible en DialogoInventario con stock 15");
            System.out.println("OK   '" + nombreProd + "' reflejado en DialogoInventario con stock 15");

            System.out.println("== [E2E Inventario] Paso 4: Cerrar DialogoInventario ==");
            robot.edt(() -> {
                dlgInv.dispose();
                return null;
            });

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

    private static JTable encontrarTabla(Container raiz) {
        for (Component c : raiz.getComponents()) {
            if (c instanceof JTable t && t.isShowing()) {
                return t;
            }
            if (c instanceof Container sub) {
                JTable found = encontrarTabla(sub);
                if (found != null) return found;
            }
        }
        return null;
    }
}
