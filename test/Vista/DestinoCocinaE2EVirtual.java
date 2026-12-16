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
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListModel;
import javax.swing.UIManager;
import javax.swing.table.DefaultTableModel;

/**
 * E2E combinatorio en Xvfb :99 del destino a cocina a dos niveles (V26), solo por UI real:
 *  1) Categorías: crea una con «Va a cocina = No» y otra con «Va a cocina = Sí».
 *  2) Catálogo de Platos: crea las 6 combinaciones (2 categorías × 3 opciones de destino)
 *     verificando lblDestinoCocinaResuelto en cada una.
 *  3) Edición cruzada: edita un plato (No, nunca -> Sí, siempre -> No, nunca) y edita
 *     la categoría sin cocina (No -> Sí -> No) verificando que el plato heredado
 *     recalcula su destino efectivo en la ficha.
 *  4) Split: agrega los 6 platos, aserta los 6 flags iniciales en modeloCarrito col 7,
 *     hace override manual en carrito sobre 2 ítems y envía a cocina.
 *  5) Historial -> Toma clásica (tableMenu): reabre el pedido y aserta que la columna 7
 *     (CocinaOculta) conservó exactamente los 6 valores persistidos (incluidos los overrides).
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
        String catNo = "E2E CAT NO " + sufijo;
        String catSi = "E2E CAT SI " + sufijo;

        String pNoHereda = "E2E NO HEREDA " + sufijo;
        String pNoForzadoSi = "E2E NO FORZ SI " + sufijo;
        String pNoForzadoNo = "E2E NO FORZ NO " + sufijo;
        String pSiHereda = "E2E SI HEREDA " + sufijo;
        String pSiForzadoSi = "E2E SI FORZ SI " + sufijo;
        String pSiForzadoNo = "E2E SI FORZ NO " + sufijo;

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

            System.out.println("== [E2E DestinoCocina] Paso 2: Categorías (Va a cocina = No y Sí) ==");
            crearCategoria(robot, sistema, catNo, false, 1);
            crearCategoria(robot, sistema, catSi, true, 2);
            System.out.println("OK   categorías creadas: '" + catNo + "' (No) y '" + catSi + "' (Sí)");

            System.out.println("== [E2E DestinoCocina] Paso 3: Catálogo — 6 combinaciones (2 cat × 3 destinos) ==");
            crearPlato(robot, sistema, pNoHereda, "3.00", catNo, 0, "Efectivo: No");
            crearPlato(robot, sistema, pNoForzadoSi, "4.00", catNo, 1, "Efectivo: Sí");
            crearPlato(robot, sistema, pNoForzadoNo, "5.00", catNo, 2, "Efectivo: No");
            crearPlato(robot, sistema, pSiHereda, "6.00", catSi, 0, "Efectivo: Sí");
            crearPlato(robot, sistema, pSiForzadoSi, "7.00", catSi, 1, "Efectivo: Sí");
            crearPlato(robot, sistema, pSiForzadoNo, "8.00", catSi, 2, "Efectivo: No");
            System.out.println("OK   6 combinaciones creadas y validadas en lblDestinoCocinaResuelto");

            System.out.println("== [E2E DestinoCocina] Paso 4: Edición de plato y edición de categoría ==");
            editarDestinoPlato(robot, sistema, pNoForzadoNo, 1, "Efectivo: Sí");
            editarDestinoPlato(robot, sistema, pNoForzadoNo, 2, "Efectivo: No");
            editarVaACocinaCategoria(robot, sistema, catNo, true);
            verificarDestinoResueltoPlato(robot, sistema, pNoHereda, "Efectivo: Sí");
            editarVaACocinaCategoria(robot, sistema, catNo, false);
            verificarDestinoResueltoPlato(robot, sistema, pNoHereda, "Efectivo: No");
            System.out.println("OK   edición de plato y propagación desde categoría verificadas");

            System.out.println("== [E2E DestinoCocina] Paso 5: Split — 6 platos + override manual en carrito ==");
            JComboBox<?> modo = sistema.getCbModoAtencionGlobal();
            robot.seleccionarComboPorIndice(modo, 2); // OPCION_C
            robot.clic(sistema.getBtnAtencionDirecta());
            robot.esperar(() -> "OPCION_C".equals(sistema.getModoAtencionActual()), "modo OPCION_C activo");
            PanelAtencionMesasSplit split = sistema.getPanelSplitScreen();
            robot.esperar(() -> split != null && split.isShowing(), "panel split visible");

            JButton btnSala = buscarBotonPorTexto(split, "Sala Principal");
            exigir(btnSala != null, "sin botón de sala 'Sala Principal' en split");
            robot.clic(btnSala);
            robot.clic(botonMesaSplit(robot, split, 1));
            robot.esperar(() -> split.getTablaCatalogo() != null
                    && filaSegura(robot, split.getTablaCatalogo(), 1, pNoHereda) >= 0
                    && filaSegura(robot, split.getTablaCatalogo(), 1, pSiForzadoNo) >= 0,
                    "catálogo split con los 6 platos E2E");

            String[] todos = {pNoHereda, pNoForzadoSi, pNoForzadoNo, pSiHereda, pSiForzadoSi, pSiForzadoNo};
            for (int i = 0; i < todos.length; i++) {
                agregarPlatoDelCatalogo(robot, split, todos[i]);
                final int esperado = i + 1;
                robot.esperar(() -> split.getCantidadItemsEnCarrito() >= esperado,
                        "ítem " + esperado + " en carrito");
            }

            DefaultTableModel carrito = (DefaultTableModel) robot.campo(split, "modeloCarrito");
            asertarValorCocina(robot, carrito, pNoHereda, false, "inicial");
            asertarValorCocina(robot, carrito, pNoForzadoSi, true, "inicial");
            asertarValorCocina(robot, carrito, pNoForzadoNo, false, "inicial");
            asertarValorCocina(robot, carrito, pSiHereda, true, "inicial");
            asertarValorCocina(robot, carrito, pSiForzadoSi, true, "inicial");
            asertarValorCocina(robot, carrito, pSiForzadoNo, false, "inicial");
            System.out.println("OK   split: 6 preselecciones iniciales verificadas");

            // Override manual en el carrito sobre 2 ítems: pNoHereda (false->true) y pSiHereda (true->false)
            toggleCocinaEnCarrito(robot, split, carrito, pNoHereda, true);
            toggleCocinaEnCarrito(robot, split, carrito, pSiHereda, false);
            System.out.println("OK   split: override manual en carrito aplicado");

            robot.clic(split.getBtnEnviarCocina());
            robot.esperar(() -> split.getIdPedidoActivo() > 0, "pedido persistido desde split");
            int idPedido = split.getIdPedidoActivo();
            System.out.println("OK   pedido " + idPedido + " guardado desde el split");

            System.out.println("== [E2E DestinoCocina] Paso 6: Historial -> Toma clásica (persistencia col 7) ==");
            if (robot.edt(sistema.getCbModoAtencionGlobal()::isEnabled)) {
                try {
                    robot.seleccionarCombo(sistema.getCbModoAtencionGlobal(), "Opción B (Mapa + Pestañas)");
                } catch (AssertionError popupNoAbrio) {
                    robot.edt(() -> {
                        sistema.getCbModoAtencionGlobal().setSelectedItem("Opción B (Mapa + Pestañas)");
                        return null;
                    });
                }
            }
            robot.esperar(() -> "OPCION_B".equals(sistema.getModoAtencionActual()), "modo OPCION_B activo");
            JTabbedPane tabs = sistema.getJTabbedPane1();
            robot.seleccionarPestaña(tabs, "Historial Pedidos");
            robot.abrirPedidoEnHistorial(sistema, idPedido, 1);
            JButton btnModificar = (JButton) robot.campo(sistema, "btnModificarPedido");
            robot.esperar(btnModificar::isShowing, "botón Agregar Productos visible en Finalizar");
            robot.clic(btnModificar);
            JTable tableMenu = (JTable) robot.campo(sistema, "tableMenu");
            robot.esperar(() -> {
                try {
                    return robot.edt(() -> tableMenu.getModel().getRowCount()) == 6;
                } catch (Exception ex) {
                    return false;
                }
            }, "tableMenu cargó las 6 líneas del pedido");
            DefaultTableModel modeloMenu = (DefaultTableModel) robot.edt(tableMenu::getModel);
            asertarValorCocina(robot, modeloMenu, pNoHereda, true, "persistido tras override");
            asertarValorCocina(robot, modeloMenu, pNoForzadoSi, true, "persistido");
            asertarValorCocina(robot, modeloMenu, pNoForzadoNo, false, "persistido");
            asertarValorCocina(robot, modeloMenu, pSiHereda, false, "persistido tras override");
            asertarValorCocina(robot, modeloMenu, pSiForzadoSi, true, "persistido");
            asertarValorCocina(robot, modeloMenu, pSiForzadoNo, false, "persistido");
            System.out.println("OK   toma clásica (tableMenu col 7) conserva los 6 destinos persistidos");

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

    private static void crearCategoria(DiaE2ERobot robot, Sistema sistema, String nombre,
            boolean vaACocina, int colorIdx) throws Exception {
        robot.clic((JButton) robot.campo(sistema, "btnCategorias"));
        JTextField txtNombreCategoria = (JTextField) robot.campo(sistema, "txtNombreCategoria");
        JComboBox<Object> cbColorCategoria = (JComboBox<Object>) robot.campo(sistema, "cbColorCategoria");
        JCheckBox chkVaACocina = (JCheckBox) robot.campo(sistema, "chkVaACocinaCategoria");
        JButton btnGuardarCategoria = (JButton) robot.campo(sistema, "btnGuardarCategoria");
        JList<?> listaCategorias = (JList<?>) robot.campo(sistema, "listaCategorias");
        robot.esperar(txtNombreCategoria::isShowing, "Editor de categorías visible");

        robot.reemplazarTexto(txtNombreCategoria, nombre);
        robot.edt(() -> {
            if (cbColorCategoria.getItemCount() > colorIdx) {
                cbColorCategoria.setSelectedIndex(colorIdx);
            }
            return null;
        });
        robot.edt(() -> {
            if (chkVaACocina.isSelected() != vaACocina) {
                chkVaACocina.doClick();
            }
            return null;
        });
        robot.esperar(() -> {
            try { return robot.edt(chkVaACocina::isSelected) == vaACocina; }
            catch (Exception ex) { return false; }
        }, "chkVaACocina = " + vaACocina);
        robot.clic(btnGuardarCategoria);
        robot.esperar(() -> contieneCategoria(robot, listaCategorias, nombre),
                "Categoría creada visible en la lista: " + nombre);
    }

    private static void editarVaACocinaCategoria(DiaE2ERobot robot, Sistema sistema, String nombre, boolean nuevoEstado)
            throws Exception {
        robot.clic((JButton) robot.campo(sistema, "btnCategorias"));
        JList<?> listaCategorias = (JList<?>) robot.campo(sistema, "listaCategorias");
        JCheckBox chkVaACocina = (JCheckBox) robot.campo(sistema, "chkVaACocinaCategoria");
        JButton btnEditarCategoria = (JButton) robot.campo(sistema, "btnEditarCategoria");
        robot.esperar(listaCategorias::isShowing, "Lista de categorías visible");
        robot.edt(() -> {
            ListModel<?> modelo = listaCategorias.getModel();
            for (int i = 0; i < modelo.getSize(); i++) {
                Object item = modelo.getElementAt(i);
                if (item instanceof Categoria c && nombre.equals(c.getNombre())) {
                    listaCategorias.setSelectedIndex(i);
                    break;
                }
            }
            return null;
        });
        robot.edt(() -> {
            if (chkVaACocina.isSelected() != nuevoEstado) {
                chkVaACocina.doClick();
            }
            return null;
        });
        robot.clic(btnEditarCategoria);
        robot.esperar(() -> {
            try {
                return robot.edt(() -> {
                    ListModel<?> modelo = listaCategorias.getModel();
                    for (int i = 0; i < modelo.getSize(); i++) {
                        Object item = modelo.getElementAt(i);
                        if (item instanceof Categoria c && nombre.equals(c.getNombre())) {
                            return c.isVaACocina() == nuevoEstado;
                        }
                    }
                    return false;
                });
            } catch (Exception ex) {
                return false;
            }
        }, "categoría actualizada a VaACocina=" + nuevoEstado);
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
        robot.esperar(() -> {
            try { return robot.edt(lblResuelto::getText).contains(etiquetaEsperada); }
            catch (Exception ex) { return false; }
        }, "etiqueta de destino resuelto: " + etiquetaEsperada);
        robot.clic(btnGuardarPlato);
        robot.esperar(() -> filaSegura(robot, tablePlatos, 1, nombre) >= 0,
                "plato '" + nombre + "' visible en TablePlatos");
    }

    private static void editarDestinoPlato(DiaE2ERobot robot, Sistema sistema, String nombrePlato,
            int nuevoIndiceDestino, String etiquetaEsperada) throws Exception {
        robot.clic((JButton) robot.campo(sistema, "btnPlatos"));
        JTable tablePlatos = (JTable) robot.campo(sistema, "TablePlatos");
        JComboBox<Object> cbDestino = (JComboBox<Object>) robot.campo(sistema, "cbDestinoCocinaPlato");
        JLabel lblResuelto = (JLabel) robot.campo(sistema, "lblDestinoCocinaResuelto");
        JButton btnActualizar = (JButton) robot.campo(sistema, "btnGuardarPlato");
        robot.esperar(tablePlatos::isShowing, "TablePlatos visible");
        int fila = robot.filaVistaDeTexto(tablePlatos, 1, nombrePlato);
        robot.clicCelda(tablePlatos, fila, 1);
        robot.edt(() -> { cbDestino.setSelectedIndex(nuevoIndiceDestino); return null; });
        robot.esperar(() -> {
            try { return robot.edt(lblResuelto::getText).contains(etiquetaEsperada); }
            catch (Exception ex) { return false; }
        }, "etiqueta tras editar plato: " + etiquetaEsperada);
        robot.clic(btnActualizar);
        Thread.sleep(500);
    }

    private static void verificarDestinoResueltoPlato(DiaE2ERobot robot, Sistema sistema,
            String nombrePlato, String etiquetaEsperada) throws Exception {
        robot.clic((JButton) robot.campo(sistema, "btnPlatos"));
        JTable tablePlatos = (JTable) robot.campo(sistema, "TablePlatos");
        JLabel lblResuelto = (JLabel) robot.campo(sistema, "lblDestinoCocinaResuelto");
        robot.esperar(tablePlatos::isShowing, "TablePlatos visible");
        int fila = robot.filaVistaDeTexto(tablePlatos, 1, nombrePlato);
        robot.clicCelda(tablePlatos, fila, 1);
        robot.esperar(() -> {
            try { return robot.edt(lblResuelto::getText).contains(etiquetaEsperada); }
            catch (Exception ex) { return false; }
        }, "herencia recalculada para " + nombrePlato + ": " + etiquetaEsperada);
    }

    private static void toggleCocinaEnCarrito(DiaE2ERobot robot, PanelAtencionMesasSplit split,
            DefaultTableModel carrito, String nombrePlato, boolean esperado) throws Exception {
        JTable tblCarrito = (JTable) robot.campo(split, "tblCarrito");
        int filaModelo = robot.edt(() -> {
            for (int i = 0; i < carrito.getRowCount(); i++) {
                Object v = carrito.getValueAt(i, 1);
                if (v != null && nombrePlato.equals(v.toString())) {
                    return i;
                }
            }
            return -1;
        });
        exigir(filaModelo >= 0, "fila en carrito no encontrada para " + nombrePlato);
        int filaVista = robot.edt(() -> tblCarrito.convertRowIndexToView(filaModelo));
        int colVista = robot.edt(() -> tblCarrito.convertColumnIndexToView(7));
        robot.edt(() -> {
            tblCarrito.scrollRectToVisible(tblCarrito.getCellRect(filaVista, colVista, true));
            return null;
        });
        robot.clicCelda(tblCarrito, filaVista, colVista);
        if (!Boolean.valueOf(esperado).equals(robot.edt(() -> valorFila(carrito, nombrePlato, 7)))) {
            robot.clicCelda(tblCarrito, filaVista, colVista);
        }
        robot.esperar(() -> {
            try {
                return Boolean.valueOf(esperado).equals(robot.edt(() -> valorFila(carrito, nombrePlato, 7)));
            } catch (Exception ex) {
                return false;
            }
        }, "override en carrito para " + nombrePlato + " -> " + esperado);
    }

    private static void asertarValorCocina(DiaE2ERobot robot, DefaultTableModel modelo,
            String nombrePlato, boolean esperado, String contexto) throws Exception {
        Object valor = robot.edt(() -> valorFila(modelo, nombrePlato, 7));
        if (!Boolean.valueOf(esperado).equals(valor)) {
            throw new AssertionError("[" + contexto + "] '" + nombrePlato + "' debía tener Cocina="
                    + esperado + " y tiene: " + valor);
        }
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

    private static void exigir(boolean condicion, String mensaje) {
        if (!condicion) {
            throw new AssertionError(mensaje);
        }
    }
}
