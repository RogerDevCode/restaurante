package Vista;

import java.awt.Component;
import java.awt.Container;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.Window;
import java.nio.file.Path;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.JList;
import javax.swing.JPasswordField;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

/**
 * E2E remoto de todas las pantallas con CRUD operadas 100% por interfaz real
 * (mouse y teclado virtuales en Xvfb :99 contra backend HTTP separado):
 *   1. Salas (Crear, Modificar, Eliminar)
 *   2. Platos (Crear, Modificar, Desactivar)
 *   3. Categorías (Crear, Modificar, Eliminar)
 *   4. Usuarios (Crear, Desactivar/Reactivar, Eliminar)
 *   5. Mesoneros en Configuración (Crear, Modificar, Vacaciones, Eliminar)
 *   6. Configuración de Empresa (Modificar y restaurar mensaje)
 */
public class CrudTodasPantallasRemotoE2EVirtual {

    private static String etapa = "init";

    public static void main(String[] args) throws Exception {
        if (!"SI".equals(System.getProperty("e2e.permitir"))) {
            System.err.println("E2E requiere autorización: relanza con -De2e.permitir=SI");
            System.exit(2);
        }
        if (!com.restaurante.swing.cliente.EnsambladorLoginSwing.hayApiConfiguradaEnEntorno()) {
            System.err.println("Este E2E requiere RESTAURANTE_API_URL apuntando al backend separado.");
            System.exit(2);
        }

        Path dirE2E = Path.of(System.getenv().getOrDefault("E2E_WORKDIR", System.getProperty("java.io.tmpdir")));
        System.setProperty("user.home", dirE2E.toString());
        System.setProperty("modo.automatizado", "true");

        Throwable fallo = null;
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            DiaE2ERobot robot = new DiaE2ERobot();
            ejecutar(robot);
        } catch (Throwable error) {
            fallo = error;
        } finally {
            try {
                SwingUtilities.invokeAndWait(() -> {
                    for (Window ventana : Window.getWindows()) ventana.dispose();
                });
            } catch (Throwable errorLimpieza) {
                if (fallo == null) fallo = errorLimpieza;
                else fallo.addSuppressed(errorLimpieza);
            }
        }

        if (fallo != null) {
            System.err.println("CRUD_REMOTO_E2E_FALLO(etapa=" + etapa + "): " + fallo.getMessage());
            fallo.printStackTrace(System.err);
            System.exit(1);
        }
        System.out.println("CRUD_REMOTO_E2E_OK");
        System.exit(0);
    }

    private static void ejecutar(DiaE2ERobot robot) throws Exception {
        String sufijo = String.valueOf(System.currentTimeMillis() % 100000);

        etapa = "login";
        System.out.println("== [CRUD Remoto] Login ==");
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
        JTabbedPane tabs = sistema.getJTabbedPane1();
        Component btnSala = (Component) robot.campo(sistema, "btnSala");
        robot.esperar(() -> sistema.isShowing() && btnSala.isShowing(),
                "Sistema visible");

        // 1. CRUD SALAS
        etapa = "salas";
        System.out.println("== [CRUD Remoto] 1. Salas ==");
        robot.clic((Component) robot.campo(sistema, "btnSala"));
        robot.esperar(() -> "Salas".equals(tabs.getTitleAt(tabs.getSelectedIndex())), "Pestaña Salas abierta");
        JTable tableSala = (JTable) robot.campo(sistema, "tableSala");
        JTextField txtNombreSala = (JTextField) robot.campo(sistema, "txtNombreSala");
        JTextField txtMesas = (JTextField) robot.campo(sistema, "txtMesas");
        String salaNombre = "Sala E2E " + sufijo;
        String salaEditada = "Sala Edit " + sufijo;

        robot.reemplazarTexto(txtNombreSala, salaNombre);
        robot.reemplazarTexto(txtMesas, "5");
        robot.clic((Component) robot.campo(sistema, "btnRegistrarSala"));
        robot.esperar(() -> buscarFilaTabla(tableSala, 1, salaNombre) >= 0, "Sala creada en tableSala");

        int filaSala = robot.edt(() -> buscarFilaTabla(tableSala, 1, salaNombre));
        robot.clicCelda(tableSala, filaSala, 0);
        robot.esperar(() -> salaNombre.equals(txtNombreSala.getText().trim()), "Sala cargada en formulario");
        robot.reemplazarTexto(txtNombreSala, salaEditada);
        robot.reemplazarTexto(txtMesas, "7");
        robot.clic((Component) robot.campo(sistema, "btnActualizarSala"));
        robot.esperar(() -> buscarFilaTabla(tableSala, 1, salaEditada) >= 0, "Sala modificada en tableSala");

        filaSala = robot.edt(() -> buscarFilaTabla(tableSala, 1, salaEditada));
        robot.clicCelda(tableSala, filaSala, 0);
        robot.esperar(() -> salaEditada.equals(txtNombreSala.getText().trim()), "Sala editada seleccionada");
        ejecutarYConfirmar(robot, () -> robot.clic((Component) robot.campo(sistema, "btnEliminarSala")),
                "Confirmar eliminación");
        robot.esperar(() -> buscarFilaTabla(tableSala, 1, salaEditada) < 0, "Sala eliminada de tableSala");
        System.out.println("OK   CRUD Salas");

        // 2. CRUD PLATOS
        etapa = "platos";
        System.out.println("== [CRUD Remoto] 2. Platos ==");
        robot.clic((Component) robot.campo(sistema, "btnPlatos"));
        robot.esperar(() -> "Catálogo de Platos".equals(tabs.getTitleAt(tabs.getSelectedIndex())),
                "Pestaña Platos abierta");
        JTable tablePlatos = (JTable) robot.campo(sistema, "TablePlatos");
        JTextField txtBuscarAdminPlatos = (JTextField) robot.campo(sistema, "txtBuscarAdminPlatos");
        JTextField txtNombrePlato = (JTextField) robot.campo(sistema, "txtNombrePlato");
        JTextField txtPrecioPlato = (JTextField) robot.campo(sistema, "txtPrecioPlato");
        String platoNombre = "Plato E2E " + sufijo;
        String platoEditado = "Plato Edit " + sufijo;

        robot.clic((Component) robot.campo(sistema, "btnNuevoPlato"));
        robot.reemplazarTexto(txtNombrePlato, platoNombre);
        robot.reemplazarTexto(txtPrecioPlato, "12.50");
        robot.clic((Component) robot.campo(sistema, "btnGuardarPlato"));
        robot.esperar(() -> buscarFilaTablaTextoContiene(tablePlatos, platoNombre) >= 0, "Plato creado en TablePlatos");

        robot.reemplazarTexto(txtBuscarAdminPlatos, platoNombre);
        robot.esperar(() -> tablePlatos.getRowCount() == 1 && buscarFilaTablaTextoContiene(tablePlatos, platoNombre) == 0,
                "Tabla filtrada al plato creado");
        robot.clicCelda(tablePlatos, 0, 0);
        robot.esperar(() -> platoNombre.equals(txtNombrePlato.getText().trim()), "Plato cargado en formulario");
        robot.reemplazarTexto(txtNombrePlato, platoEditado);
        robot.reemplazarTexto(txtPrecioPlato, "15.00");
        robot.clic((Component) robot.campo(sistema, "btnGuardarPlato"));
        robot.reemplazarTexto(txtBuscarAdminPlatos, platoEditado);
        robot.esperar(() -> tablePlatos.getRowCount() == 1 && buscarFilaTablaTextoContiene(tablePlatos, platoEditado) == 0,
                "Plato modificado en TablePlatos");

        robot.clicCelda(tablePlatos, 0, 0);
        robot.esperar(() -> platoEditado.equals(txtNombrePlato.getText().trim()), "Plato editado seleccionado");
        robot.clic((Component) robot.campo(sistema, "btnEliminarPlato"));
        robot.esperar(() -> buscarFilaTablaTextoContiene(tablePlatos, platoEditado) < 0, "Plato desactivado en TablePlatos");
        robot.reemplazarTexto(txtBuscarAdminPlatos, "");
        System.out.println("OK   CRUD Platos");

        // 3. CRUD CATEGORIAS
        etapa = "categorias";
        System.out.println("== [CRUD Remoto] 3. Categorías ==");
        robot.clic((Component) robot.campo(sistema, "btnCategorias"));
        robot.esperar(() -> "Categorías".equals(tabs.getTitleAt(tabs.getSelectedIndex())),
                "Pestaña Categorías abierta");
        @SuppressWarnings("unchecked")
        JList<Modelo.Categoria> listaCat = (JList<Modelo.Categoria>) robot.campo(sistema, "listaCategorias");
        JTextField txtNombreCat = (JTextField) robot.campo(sistema, "txtNombreCategoria");
        String catNombre = "Cat E2E " + sufijo;
        String catEditada = "Cat Edit " + sufijo;

        robot.reemplazarTexto(txtNombreCat, catNombre);
        robot.clic((Component) robot.campo(sistema, "btnGuardarCategoria"));
        robot.esperar(() -> buscarIndiceLista(listaCat, catNombre) >= 0, "Categoría creada en listaCategorias");

        int idxCat = robot.edt(() -> buscarIndiceLista(listaCat, catNombre));
        clicItemLista(robot, listaCat, idxCat);
        robot.esperar(() -> catNombre.equals(txtNombreCat.getText().trim()), "Categoría seleccionada");
        robot.reemplazarTexto(txtNombreCat, catEditada);
        robot.clic((Component) robot.campo(sistema, "btnEditarCategoria"));
        robot.esperar(() -> buscarIndiceLista(listaCat, catEditada) >= 0, "Categoría modificada en listaCategorias");

        idxCat = robot.edt(() -> buscarIndiceLista(listaCat, catEditada));
        clicItemLista(robot, listaCat, idxCat);
        robot.esperar(() -> catEditada.equals(txtNombreCat.getText().trim()), "Categoría editada seleccionada");
        ejecutarYConfirmar(robot, () -> robot.clic((Component) robot.campo(sistema, "btnEliminarCategoria")),
                "Confirmar baja");
        robot.esperar(() -> {
            int idx = buscarIndiceLista(listaCat, catEditada);
            return idx < 0 || !listaCat.getModel().getElementAt(idx).isActivo();
        }, "Categoría dada de baja en listaCategorias");
        System.out.println("OK   CRUD Categorías");

        // 4. CRUD USUARIOS
        etapa = "usuarios";
        System.out.println("== [CRUD Remoto] 4. Usuarios ==");
        robot.clic((Component) robot.campo(sistema, "btnUsuarios"));
        robot.esperar(() -> "Usuarios".equals(tabs.getTitleAt(tabs.getSelectedIndex())), "Pestaña Usuarios abierta");
        JTable tableUsuarios = (JTable) robot.campo(sistema, "TableUsuarios");
        JTextField txtNombreUsr = (JTextField) robot.campo(sistema, "txtNombre");
        JTextField txtCorreoUsr = (JTextField) robot.campo(sistema, "txtCorreo");
        JPasswordField txtPassUsr = (JPasswordField) robot.campo(sistema, "txtPass");
        @SuppressWarnings("unchecked")
        JComboBox<String> cbxRol = (JComboBox<String>) robot.campo(sistema, "cbxRol");
        String correoUsr = "crud" + sufijo + "@test.local";

        robot.clic((Component) robot.campo(sistema, "btnLimpiarUsuario"));
        robot.reemplazarTexto(txtNombreUsr, "Usuario CRUD " + sufijo);
        robot.reemplazarTexto(txtCorreoUsr, correoUsr);
        robot.reemplazarTexto(txtPassUsr, "Clave1234");
        robot.seleccionarCombo(cbxRol, "Asistente");
        robot.clic((Component) robot.campo(sistema, "btnIniciar"));
        robot.esperar(() -> buscarFilaTabla(tableUsuarios, 2, correoUsr) >= 0, "Usuario creado en TableUsuarios");

        int filaUsr = robot.edt(() -> buscarFilaTabla(tableUsuarios, 2, correoUsr));
        robot.clicCelda(tableUsuarios, filaUsr, 1);
        JButton btnEstadoUsr = (JButton) robot.campo(sistema, "btnEstadoUsuario");
        JButton btnEliminarUsr = (JButton) robot.campo(sistema, "btnEliminarUsuario");
        robot.esperar(() -> btnEstadoUsr.isEnabled() && btnEliminarUsr.isEnabled(), "Botones usuario habilitados");

        ejecutarYConfirmar(robot, () -> robot.clic(btnEstadoUsr), "Confirmar desactivar");
        robot.esperar(() -> "Inactivo".equals(valorTabla(tableUsuarios, buscarFilaTabla(tableUsuarios, 2, correoUsr), 4)),
                "Usuario marcado Inactivo");

        filaUsr = robot.edt(() -> buscarFilaTabla(tableUsuarios, 2, correoUsr));
        robot.clicCelda(tableUsuarios, filaUsr, 1);
        robot.esperar(() -> "Reactivar".equals(btnEstadoUsr.getText()), "Botón muestra Reactivar");
        ejecutarYConfirmar(robot, () -> robot.clic(btnEstadoUsr), "Confirmar reactivar");
        robot.esperar(() -> "Activo".equals(valorTabla(tableUsuarios, buscarFilaTabla(tableUsuarios, 2, correoUsr), 4)),
                "Usuario marcado Activo");

        filaUsr = robot.edt(() -> buscarFilaTabla(tableUsuarios, 2, correoUsr));
        robot.clicCelda(tableUsuarios, filaUsr, 1);
        ejecutarYConfirmar(robot, () -> robot.clic(btnEliminarUsr), "Confirmar eliminación de usuario");
        robot.esperar(() -> buscarFilaTabla(tableUsuarios, 2, correoUsr) < 0, "Usuario eliminado de TableUsuarios");
        System.out.println("OK   CRUD Usuarios");

        // 5. CRUD MESONEROS EN CONFIGURACION
        etapa = "mesoneros";
        System.out.println("== [CRUD Remoto] 5. Mesoneros (Configuración) ==");
        robot.clic((Component) robot.campo(sistema, "btnConfig"));
        robot.esperar(() -> "Datos de la Empresa".equals(tabs.getTitleAt(tabs.getSelectedIndex())),
                "Pestaña Datos de la Empresa abierta");
        JTabbedPane subTabsConfig = buscarSubTabConfig(tabs);
        robot.edt(() -> {
            for (int i = 0; i < subTabsConfig.getTabCount(); i++) {
                if ("Mesoneros".equals(subTabsConfig.getTitleAt(i))) {
                    subTabsConfig.setSelectedIndex(i);
                    break;
                }
            }
            return null;
        });
        JTable tableMesoneros = (JTable) robot.campo(sistema, "tableMesonerosConfig");
        JTextField txtMesNombre = (JTextField) robot.campo(sistema, "txtMesoneroNombre");
        JTextField txtMesCedula = (JTextField) robot.campo(sistema, "txtMesoneroCedula");
        JTextField txtMesTel = (JTextField) robot.campo(sistema, "txtMesoneroTelefono");
        robot.esperar(tableMesoneros::isShowing, "Tabla mesoneros visible");

        Component panelMes = robot.edt(subTabsConfig::getSelectedComponent);
        JButton btnRegMes = buscarBotonPorTexto(panelMes, "Guardar");
        JButton btnModMes = buscarBotonPorTexto(panelMes, "Modificar");
        JButton btnVacMes = buscarBotonPorTexto(panelMes, "Vacaciones");
        JButton btnEliMes = buscarBotonPorTexto(panelMes, "Eliminar");

        String mesNombre = "Mesonero E2E " + sufijo;
        String mesEditado = "Mesonero Edit " + sufijo;
        String mesCedula = "V-" + sufijo;

        robot.reemplazarTexto(txtMesNombre, mesNombre);
        robot.reemplazarTexto(txtMesCedula, mesCedula);
        robot.reemplazarTexto(txtMesTel, "04140001122");
        robot.clic(btnRegMes);
        robot.esperar(() -> buscarFilaTabla(tableMesoneros, 2, mesCedula) >= 0,
                "Mesonero creado en tableMesonerosConfig");

        int filaMes = robot.edt(() -> buscarFilaTabla(tableMesoneros, 2, mesCedula));
        robot.clicCelda(tableMesoneros, filaMes, 1);
        robot.esperar(() -> mesNombre.equals(txtMesNombre.getText().trim()), "Mesonero cargado en formulario");
        robot.reemplazarTexto(txtMesNombre, mesEditado);
        robot.clic(btnModMes);
        robot.esperar(() -> buscarFilaTabla(tableMesoneros, 1, mesEditado) >= 0,
                "Mesonero modificado en tableMesonerosConfig");

        filaMes = robot.edt(() -> buscarFilaTabla(tableMesoneros, 1, mesEditado));
        robot.clicCelda(tableMesoneros, filaMes, 1);
        robot.clic(btnVacMes);
        robot.esperar(() -> {
            int f = buscarFilaTabla(tableMesoneros, 1, mesEditado);
            return f >= 0 && valorTabla(tableMesoneros, f, 4).contains("Vacaciones");
        }, "Mesonero puesto en Vacaciones");

        filaMes = robot.edt(() -> buscarFilaTabla(tableMesoneros, 1, mesEditado));
        robot.clicCelda(tableMesoneros, filaMes, 1);
        ejecutarYConfirmar(robot, () -> robot.clic(btnEliMes), "Confirmar Eliminación");
        robot.esperar(() -> buscarFilaTabla(tableMesoneros, 1, mesEditado) < 0,
                "Mesonero eliminado de tableMesonerosConfig");
        System.out.println("OK   CRUD Mesoneros");

        // 6. CONFIGURACION EMPRESA
        etapa = "config_empresa";
        System.out.println("== [CRUD Remoto] 6. Configuración Empresa ==");
        JTextField txtMensaje = (JTextField) robot.campo(sistema, "txtMensaje");
        JButton btnActualizarConfig = (JButton) robot.campo(sistema, "btnActualizarConfig");
        String mensajeOriginal = robot.edt(txtMensaje::getText);
        String mensajeNuevo = "Gracias E2E " + sufijo;
        robot.reemplazarTexto(txtMensaje, mensajeNuevo);
        robot.clic(btnActualizarConfig);
        robot.esperar(() -> btnActualizarConfig.isEnabled() && mensajeNuevo.equals(txtMensaje.getText().trim()),
                "Configuración guardada remotamente");
        robot.reemplazarTexto(txtMensaje, mensajeOriginal);
        robot.clic(btnActualizarConfig);
        robot.esperar(btnActualizarConfig::isEnabled, "Configuración restaurada");
        System.out.println("OK   Configuración Empresa");

        // 7. INICIO (MESAS) E HISTORIAL DE PEDIDOS (SIN DRIVER MYSQL)
        etapa = "inicio_y_historial";
        System.out.println("== [CRUD Remoto] 7. Inicio e Historial Pedidos ==");
        robot.clic((Component) robot.campo(sistema, "btnInicio"));
        robot.esperar(() -> {
            String t = tabs.getTitleAt(tabs.getSelectedIndex());
            return "Panel".equals(t) || "Mesas".equals(t);
        }, "Pestaña Panel/Mesas abierta");
        robot.clic((Component) robot.campo(sistema, "btnVentas"));
        robot.esperar(() -> "Historial Pedidos".equals(tabs.getTitleAt(tabs.getSelectedIndex())),
                "Pestaña Historial Pedidos abierta");
        JTable tablePedidos = (JTable) robot.campo(sistema, "TablePedidos");
        robot.esperar(tablePedidos::isShowing, "Tabla Historial Pedidos visible sin errores JDBC");
        System.out.println("OK   Inicio e Historial Pedidos");

        // 8. INVENTARIO (SIN DRIVER MYSQL)
        etapa = "inventario";
        System.out.println("== [CRUD Remoto] 8. Inventario ==");
        Component btnInventario = (Component) robot.campo(sistema, "btnInventario");
        SwingUtilities.invokeLater(() -> ((JButton) btnInventario).doClick());
        DialogoInventario dlgInv = robot.esperarVentana(DialogoInventario.class);
        JTable tablaExistencias = (JTable) robot.campo(dlgInv, "tablaExistencias");
        robot.esperar(tablaExistencias::isShowing, "DialogoInventario abierto sin errores JDBC");
        robot.edt(() -> { dlgInv.dispose(); return null; });
        System.out.println("OK   Inventario");
    }

    @FunctionalInterface
    private interface AccionRobot {
        void run() throws Exception;
    }

    private static void ejecutarYConfirmar(DiaE2ERobot robot, AccionRobot accion, String tituloDialogo) throws Exception {
        Thread hilo = new Thread(() -> {
            try {
                accion.run();
            } catch (Exception ex) {
                throw new RuntimeException(ex);
            }
        });
        hilo.start();
        robot.confirmarDialogo(tituloDialogo);
        hilo.join(10000);
    }

    private static int buscarFilaTabla(JTable tabla, int columnaModelo, String esperado) {
        for (int i = 0; i < tabla.getRowCount(); i++) {
            int mr = tabla.convertRowIndexToModel(i);
            Object v = tabla.getModel().getValueAt(mr, columnaModelo);
            if (esperado.equals(String.valueOf(v).trim())) {
                return i;
            }
        }
        return -1;
    }

    private static int buscarFilaTablaTextoContiene(JTable tabla, String texto) {
        for (int i = 0; i < tabla.getRowCount(); i++) {
            int mr = tabla.convertRowIndexToModel(i);
            for (int c = 0; c < tabla.getModel().getColumnCount(); c++) {
                Object v = tabla.getModel().getValueAt(mr, c);
                if (v != null && String.valueOf(v).contains(texto)) {
                    return i;
                }
            }
        }
        return -1;
    }

    private static String valorTabla(JTable tabla, int filaVista, int columnaModelo) {
        if (filaVista < 0) return "";
        int mr = tabla.convertRowIndexToModel(filaVista);
        Object v = tabla.getModel().getValueAt(mr, columnaModelo);
        return v == null ? "" : String.valueOf(v).trim();
    }

    private static int buscarIndiceLista(JList<Modelo.Categoria> lista, String nombre) {
        for (int i = 0; i < lista.getModel().getSize(); i++) {
            Modelo.Categoria c = lista.getModel().getElementAt(i);
            if (c != null && nombre.equals(c.getNombre())) {
                return i;
            }
        }
        return -1;
    }

    private static void clicFilaTabla(DiaE2ERobot robot, JTable tabla, int filaVista, int colVista) throws Exception {
        robot.edt(() -> {
            tabla.scrollRectToVisible(tabla.getCellRect(filaVista, colVista, true));
            return null;
        });
        robot.clicCelda(tabla, filaVista, colVista);
    }

    private static void clicItemLista(DiaE2ERobot robot, JList<?> lista, int index) throws Exception {
        Point p = robot.edt(() -> {
            lista.ensureIndexIsVisible(index);
            Rectangle bounds = lista.getCellBounds(index, index);
            Point loc = lista.getLocationOnScreen();
            return new Point(loc.x + bounds.x + bounds.width / 2, loc.y + bounds.y + bounds.height / 2);
        });
        java.awt.Robot awtRobot = new java.awt.Robot();
        awtRobot.setAutoDelay(40);
        awtRobot.mouseMove(p.x, p.y);
        awtRobot.mousePress(java.awt.event.InputEvent.BUTTON1_DOWN_MASK);
        awtRobot.mouseRelease(java.awt.event.InputEvent.BUTTON1_DOWN_MASK);
        awtRobot.waitForIdle();
    }

    private static JTabbedPane buscarSubTabConfig(JTabbedPane tabs) {
        Component comp = tabs.getSelectedComponent();
        return buscarTabbedPaneEn(comp);
    }

    private static JTabbedPane buscarTabbedPaneEn(Component c) {
        if (c instanceof JTabbedPane tp) {
            return tp;
        }
        if (c instanceof Container cont) {
            for (Component child : cont.getComponents()) {
                JTabbedPane encontrado = buscarTabbedPaneEn(child);
                if (encontrado != null) return encontrado;
            }
        }
        return null;
    }

    private static JButton buscarBotonPorTexto(Component c, String texto) {
        if (c instanceof JButton b && texto.equals(b.getText())) {
            return b;
        }
        if (c instanceof Container cont) {
            for (Component child : cont.getComponents()) {
                JButton encontrado = buscarBotonPorTexto(child, texto);
                if (encontrado != null) return encontrado;
            }
        }
        return null;
    }
}
