package Vista;

import Modelo.Categoria;
import java.awt.Component;
import java.awt.Container;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListModel;
import javax.swing.UIManager;
import javax.swing.table.DefaultTableModel;

/**
 * E2E en Xvfb :99 del destino a cocina a dos niveles (V26), solo por UI real:
 *  1) crea una categoría con «Va a cocina» desmarcado;
 *  2) crea un plato «según categoría» (hereda: No) y otro con override «Sí, siempre»;
 *  3) en el split, el heredado nace con Cocina desmarcada y el forzado marcada;
 *  4) enviar a cocina guarda el pedido.
 * Imprime DESTINO_COCINA_E2E_OK si todo pasa.
 */
public class DestinoCocinaE2EVirtual {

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
        String nombreCategoria = "E2E BEBIDAS NO " + sufijo;
        String nombreHeredado = "E2E GASEOSA HEREDA " + sufijo;
        String nombreForzado = "E2E JUGO FORZADO " + sufijo;

        Throwable fallo = null;
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            DiaE2ERobot robot = new DiaE2ERobot();

            System.out.println("== [E2E DestinoCocina] Paso 1: Login interactivo ==");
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
                    "Ventana Sistema autenticada");

            System.out.println("== [E2E DestinoCocina] Paso 2: Categoría sin cocina por defecto ==");
            robot.clic((JButton) robot.campo(sistema, "btnCategorias"));
            JTextField txtNombreCategoria = (JTextField) robot.campo(sistema, "txtNombreCategoria");
            JComboBox<Object> cbColorCategoria = (JComboBox<Object>) robot.campo(sistema, "cbColorCategoria");
            JCheckBox chkVaACocina = (JCheckBox) robot.campo(sistema, "chkVaACocinaCategoria");
            JButton btnGuardarCategoria = (JButton) robot.campo(sistema, "btnGuardarCategoria");
            JList<?> listaCategorias = (JList<?>) robot.campo(sistema, "listaCategorias");
            robot.esperar(() -> txtNombreCategoria.isShowing(), "Editor de categorías visible");

            robot.reemplazarTexto(txtNombreCategoria, nombreCategoria);
            robot.edt(() -> { cbColorCategoria.setSelectedItem("#0F9D9D"); return null; });
            robot.edt(() -> { if (chkVaACocina.isSelected()) chkVaACocina.doClick(); return null; });
            robot.esperar(() -> !chkVaACocina.isSelected(), "«Va a cocina» desmarcado en la categoría");
            robot.clic(btnGuardarCategoria);
            robot.esperar(() -> contieneCategoria(robot, listaCategorias, nombreCategoria),
                    "Categoría creada visible en la lista");
            System.out.println("OK   categoría '" + nombreCategoria + "' creada con Va a cocina = No");

            System.out.println("== [E2E DestinoCocina] Paso 3: Platos (heredado y override) ==");
            crearPlato(robot, sistema, nombreHeredado, "3.00", nombreCategoria, 0, "Efectivo: No");
            crearPlato(robot, sistema, nombreForzado, "6.00", nombreCategoria, 1, "Efectivo: Sí");
            System.out.println("OK   plato heredado y plato con override «Sí, siempre» creados");

            System.out.println("== [E2E DestinoCocina] Paso 4: Split — preselección por ítem ==");
            JComboBox<?> modo = sistema.getCbModoAtencionGlobal();
            robot.seleccionarComboPorIndice(modo, 2); // OPCION_C
            robot.clic(sistema.getBtnAtencionDirecta());
            robot.esperar(() -> "OPCION_C".equals(sistema.getModoAtencionActual()), "modo OPCION_C activo");
            PanelAtencionMesasSplit split = sistema.getPanelSplitScreen();
            robot.esperar(() -> split != null && split.isShowing(), "panel split visible");

            JButton btnSala = buscarBotonPorTexto(split, "Sala Principal");
            if (btnSala == null) {
                throw new AssertionError("sin botón de sala 'Sala Principal' en split");
            }
            robot.clic(btnSala);
            robot.clic(botonMesaSplit(robot, split, 1));
            robot.esperar(() -> split.getTablaCatalogo() != null
                    && filaSegura(robot, split.getTablaCatalogo(), 1, nombreHeredado) >= 0
                    && filaSegura(robot, split.getTablaCatalogo(), 1, nombreForzado) >= 0,
                    "catálogo split con ambos platos E2E");

            agregarPlatoDelCatalogo(robot, split, nombreHeredado);
            robot.esperar(() -> split.getCantidadItemsEnCarrito() >= 1, "ítem heredado en carrito");
            agregarPlatoDelCatalogo(robot, split, nombreForzado);
            robot.esperar(() -> split.getCantidadItemsEnCarrito() >= 2, "ítem forzado en carrito");

            DefaultTableModel carrito = (DefaultTableModel) robot.campo(split, "modeloCarrito");
            robot.edt(() -> null);
            Boolean cocinaHeredado = robot.edt(() -> (Boolean) valorFila(carrito, nombreHeredado, 7));
            Boolean cocinaForzado = robot.edt(() -> (Boolean) valorFila(carrito, nombreForzado, 7));
            if (!Boolean.FALSE.equals(cocinaHeredado)) {
                throw new AssertionError("El heredado debía nacer con Cocina=false y nació: " + cocinaHeredado);
            }
            if (!Boolean.TRUE.equals(cocinaForzado)) {
                throw new AssertionError("El forzado debía nacer con Cocina=true y nació: " + cocinaForzado);
            }
            System.out.println("OK   split: heredado Cocina=false, forzado Cocina=true");

            System.out.println("== [E2E DestinoCocina] Paso 5: Enviar a cocina ==");
            robot.clic(split.getBtnEnviarCocina());
            robot.esperar(() -> split.getIdPedidoActivo() > 0, "pedido persistido desde split");
            System.out.println("OK   pedido " + split.getIdPedidoActivo() + " guardado desde el split");

            System.out.println("DESTINO_COCINA_E2E_OK");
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

    private static void crearPlato(DiaE2ERobot robot, Sistema sistema, String nombre, String precio,
            String nombreCategoria, int indiceDestino, String etiquetaEsperada) throws Exception {
        robot.clic((JButton) robot.campo(sistema, "btnPlatos"));
        JTextField txtNombrePlato = (JTextField) robot.campo(sistema, "txtNombrePlato");
        JTextField txtPrecioPlato = (JTextField) robot.campo(sistema, "txtPrecioPlato");
        JComboBox<?> cbCategoriaFicha = (JComboBox<?>) robot.campo(sistema, "cbCategoriaFicha");
        JComboBox<Object> cbDestino = (JComboBox<Object>) robot.campo(sistema, "cbDestinoCocinaPlato");
        JLabel lblResuelto = (JLabel) robot.campo(sistema, "lblDestinoCocinaResuelto");
        JButton btnGuardarPlato = (JButton) robot.campo(sistema, "btnGuardarPlato");
        JTable tablePlatos = (JTable) robot.campo(sistema, "TablePlatos");
        robot.esperar(() -> txtNombrePlato.isShowing() && btnGuardarPlato.isShowing(),
                "Formulario de Platos visible");

        robot.reemplazarTexto(txtNombrePlato, nombre);
        robot.reemplazarTexto(txtPrecioPlato, precio);
        robot.edt(() -> {
            for (int i = 0; i < cbCategoriaFicha.getItemCount(); i++) {
                Object item = cbCategoriaFicha.getItemAt(i);
                if (item instanceof Categoria c && nombreCategoria.equals(c.getNombre())) {
                    cbCategoriaFicha.setSelectedIndex(i);
                    break;
                }
            }
            cbDestino.setSelectedIndex(indiceDestino);
            return null;
        });
        robot.esperar(() -> lblResuelto.getText().contains(etiquetaEsperada),
                "etiqueta de destino resuelto: " + etiquetaEsperada);
        robot.clic(btnGuardarPlato);
        robot.esperar(() -> filaSegura(robot, tablePlatos, 1, nombre) >= 0,
                "plato '" + nombre + "' visible en TablePlatos");
    }

    private static void agregarPlatoDelCatalogo(DiaE2ERobot robot, PanelAtencionMesasSplit split,
            String nombrePlato) throws Exception {
        int filaCat = robot.filaVistaDeTexto(split.getTablaCatalogo(), 1, nombrePlato);
        int colVista = robot.edt(() -> split.getTablaCatalogo().convertColumnIndexToView(1));
        robot.clicCelda(split.getTablaCatalogo(), filaCat, colVista);
        Thread.sleep(400);
        robot.confirmarDialogoSiExiste("Variantes del plato", 400);
    }

    private static Object valorFila(DefaultTableModel modelo, String nombrePlato, int columna) {
        for (int i = 0; i < modelo.getRowCount(); i++) {
            Object nombre = modelo.getValueAt(i, 1);
            if (nombre != null && nombrePlato.equals(nombre.toString())) {
                return modelo.getValueAt(i, columna);
            }
        }
        return null;
    }

    private static int filaSegura(DiaE2ERobot robot, JTable tabla, int columnaModelo, String texto) {
        try {
            return robot.filaVistaDeTexto(tabla, columnaModelo, texto);
        } catch (Exception ex) {
            return -1;
        }
    }

    private static boolean contieneCategoria(DiaE2ERobot robot, JList<?> lista, String nombre) {
        try {
            return robot.edt(() -> {
                ListModel<?> modelo = lista.getModel();
                for (int i = 0; i < modelo.getSize(); i++) {
                    Object item = modelo.getElementAt(i);
                    if (item instanceof Categoria c && nombre.equals(c.getNombre())) {
                        return true;
                    }
                }
                return false;
            });
        } catch (Exception ex) {
            return false;
        }
    }

    private static JButton buscarBotonPorTexto(Container contenedor, String fragmento) {
        for (Component comp : contenedor.getComponents()) {
            if (comp instanceof JButton boton && boton.getText() != null && boton.getText().contains(fragmento)) {
                return boton;
            }
            if (comp instanceof Container hijo) {
                JButton encontrado = buscarBotonPorTexto(hijo, fragmento);
                if (encontrado != null) {
                    return encontrado;
                }
            }
        }
        return null;
    }

    private static JButton botonMesaSplit(DiaE2ERobot robot, PanelAtencionMesasSplit split, int mesa) throws Exception {
        List<JButton> botones = new ArrayList<>();
        recolectarBotonesMesa(split, botones);
        for (JButton b : botones) {
            Object prop = b.getClientProperty("numMesa");
            if (prop != null && String.valueOf(prop).equals(String.valueOf(mesa))) {
                return b;
            }
        }
        throw new AssertionError("sin botón de mesa " + mesa + " en split (" + botones.size() + " botones)");
    }

    private static void recolectarBotonesMesa(Container contenedor, List<JButton> lista) {
        for (Component comp : contenedor.getComponents()) {
            if (comp instanceof JButton boton && boton.getClientProperty("numMesa") != null) {
                lista.add(boton);
            } else if (comp instanceof Container hijo) {
                recolectarBotonesMesa(hijo, lista);
            }
        }
    }
}
