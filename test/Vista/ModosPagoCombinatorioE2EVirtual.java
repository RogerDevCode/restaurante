package Vista;

import java.awt.Component;
import java.awt.Container;
import java.awt.Window;
import java.awt.event.KeyEvent;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

public final class ModosPagoCombinatorioE2EVirtual {

    private static int fase = 0;

    private ModosPagoCombinatorioE2EVirtual() {}

    public static void main(String[] args) throws Exception {
        if (!"SI".equals(System.getProperty("e2e.permitir"))) {
            System.err.println("E2E requiere: ./e2e_virtual.sh Vista.ModosPagoCombinatorioE2EVirtual");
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
            ejecutar(robot);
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
            System.err.println("MODOS_PAGO_E2E_FALLO(fase=" + fase + "): " + fallo.getMessage());
            fallo.printStackTrace(System.err);
            throw new AssertionError("Falló fase E2E " + fase, fallo);
        }
        System.out.println("MODOS_PAGO_E2E_OK");
    }

    private static void ejecutar(DiaE2ERobot robot) throws Exception {
        fase = 1;
        System.out.println("\n=== FASE 1: Login (Opción B por defecto) ===");
        restaurante.Restaurante.lanzarLogin();
        Vista.FrmLogin login = robot.esperarVentana(Vista.FrmLogin.class);
        robot.edt(() -> { login.setLocationRelativeTo(null); return null; });
        robot.reemplazarTexto((JTextField) robot.campo(login, "txtIdentificador"),
                SeedBaseE2EVirtual.credencialObligatoria("E2E_LOGIN_USERNAME"));
        robot.reemplazarTexto((JTextField) robot.campo(login, "txtPass"),
                SeedBaseE2EVirtual.credencialObligatoria("E2E_LOGIN_PASSWORD"));
        robot.clic((Component) robot.campo(login, "btnIniciar"));
        Sistema sistema = robot.esperarVentana(Sistema.class);
        robot.edt(() -> {
            sistema.setBounds(0, 0, 1366, 711);
            sistema.setExtendedState(JFrame.MAXIMIZED_BOTH);
            sistema.setVisible(true);
            return null;
        });
        JTabbedPane tabs = sistema.getJTabbedPane1();
        JTable tblMenu = (JTable) robot.campo(sistema, "tblTemPlatos");
        JButton btnGenerar = (JButton) robot.campo(sistema, "btnGenerarPedido");
        esperar(robot, () -> sistema.isShowing() && sistema.getTasaActual() != null && sistema.getIvaPorcentajeActual() != null,
                "Sistema visible con tasa e IVA");
        System.out.println("OK   Login completado en modo " + sistema.getModoAtencionActual());

        fase = 2;
        System.out.println("\n=== FASE 2: Opción B — edición de cantidad sobre persistido -> cobro ===");
        crearComandaClasica(robot, sistema, tblMenu, btnGenerar, 1);
        robot.seleccionarMesa(sistema, SeedBaseE2EVirtual.NOMBRE_SALA, 1, true);
        int tabFinalizar = robot.edt(() -> tabs.indexOfTab("Finalizar Pedido"));
        esperar(robot, () -> robot.edt(() -> tabs.getSelectedIndex() == tabFinalizar), "Cuenta abierta en Finalizar");
        JButton btnModificar = buscarBotonPorTexto(sistema, "Agregar Productos");
        if (btnModificar == null) throw new AssertionError("Botón Agregar Productos no encontrado");
        esperar(robot, () -> robot.edt(() -> btnModificar.isShowing() && btnModificar.isEnabled()),
                "Agregar Productos habilitado");
        robot.clic(btnModificar);
        JTable tablaMenu = buscarTablaMenu(sistema);
        if (tablaMenu == null) throw new AssertionError("Tabla carrito clásico (Cant.) no encontrada");
        esperar(robot, () -> robot.edt(() -> tablaMenu.getRowCount() >= 1), "Carrito clásico cargado en edición");
        int cantAntes = cantidadFila(robot, tablaMenu, 0);
        robot.clicCelda(tablaMenu, 0, 2);
        robot.clic(sistema.getBtnMasCantidad());
        esperar(robot, () -> cantidadFila(robot, tablaMenu, 0) == cantAntes + 1, "Cantidad incrementada en edición");
        robot.clic(btnGenerar);
        esperarSalidaToma(robot, tabs);
        asentamientoTabs(robot, tabs);
        robot.seleccionarMesa(sistema, SeedBaseE2EVirtual.NOMBRE_SALA, 1, true);
        cobrarModalEnter(robot, sistema, tabs);
        System.out.println("OK   Opción B: cantidad editada sobre persistido y cobrada");

        fase = 3;
        System.out.println("\n=== FASE 3: Opción A (selector cabecera) — mesa libre sin cambios -> cobro ===");
        cambiarModo(robot, sistema, 1, "OPCION_A");
        int tabPlatos = robot.edt(() -> tabs.indexOfTab("Platos"));
        esperar(robot, () -> robot.edt(() -> tabs.getSelectedIndex() == tabPlatos), "Toma abierta en modo A");
        robot.reemplazarTexto(sistema.getTxtCodigoMesaDirecto(), "P1");
        robot.tecla(KeyEvent.VK_ENTER);
        JTextField txtMesa = (JTextField) robot.campo(sistema, "txtTempNumMesa");
        esperar(robot, () -> robot.edt(() -> "1".equals(txtMesa.getText().trim())
                && tabs.getSelectedIndex() == tabPlatos), "Mesa P1 libre asignada en modo A");
        esperar(robot, () -> robot.edt(() -> tblMenu.getRowCount() > 0), "Catálogo cargado en modo A");
        robot.clicCelda(tblMenu, 0, 0);
        robot.confirmarDialogoSiExiste("Variantes del plato", 400);
        robot.clic(btnGenerar);
        esperarSalidaToma(robot, tabs);
        asentamientoTabs(robot, tabs);
        JTextField txtIdPedido3 = (JTextField) robot.campo(sistema, "txtIdPedido");
        Container panelMesas3 = (Container) robot.campo(sistema, "PanelMesas");
        JButton btnOcupada3 = esperarBoton(robot, () -> buscarBoton(panelMesas3,
                b -> b.getToolTipText() != null && b.getToolTipText().contains("(P-1)")
                        && (b.getToolTipText().startsWith("Mesa Ocupada") || b.getToolTipText().startsWith("Cuenta solicitada"))),
                "Mesa P-1 ocupada en PanelMesas (modo A)");
        robot.clic(btnOcupada3);
        int tabFin3 = robot.edt(() -> tabs.indexOfTab("Finalizar Pedido"));
        esperar(robot, () -> robot.edt(() -> tabs.getSelectedIndex() == tabFin3
                && !txtIdPedido3.getText().trim().isEmpty()), "Cuenta cargada desde PanelMesas (modo A)");
        cobrarModalEnter(robot, sistema, tabs);
        System.out.println("OK   Opción A libre: comanda sin cambios cobrada por modal");

        fase = 4;
        System.out.println("\n=== FASE 4: Opción A — código sobre mesa ocupada carga su cuenta -> cobro ===");
        robot.clic(sistema.getBtnAtencionDirecta());
        esperar(robot, () -> robot.edt(() -> tabs.getSelectedIndex() == tabs.indexOfTab("Platos")),
                "Toma abierta en modo A (fase 4)");
        robot.reemplazarTexto(sistema.getTxtCodigoMesaDirecto(), "P1");
        robot.tecla(KeyEvent.VK_ENTER);
        esperar(robot, () -> robot.edt(() -> tblMenu.getRowCount() > 0), "Catálogo tras asignar P1 (ocupada o libre)");
        robot.clicCelda(tblMenu, 0, 0);
        robot.confirmarDialogoSiExiste("Variantes del plato", 400);
        robot.clic(btnGenerar);
        esperarSalidaToma(robot, tabs);
        asentamientoTabs(robot, tabs);
        JTextField txtIdPedido = (JTextField) robot.campo(sistema, "txtIdPedido");
        robot.clic(sistema.getBtnAtencionDirecta());
        esperar(robot, () -> robot.edt(() -> tabs.getSelectedIndex() == tabs.indexOfTab("Platos")),
                "Toma abierta en modo A (código ocupado)");
        robot.reemplazarTexto(sistema.getTxtCodigoMesaDirecto(), "P1");
        robot.tecla(KeyEvent.VK_ENTER);
        int tabFin4 = robot.edt(() -> tabs.indexOfTab("Finalizar Pedido"));
        esperar(robot, () -> robot.edt(() -> tabs.getSelectedIndex() == tabFin4
                && !txtIdPedido.getText().trim().isEmpty()), "Código P1 ocupado cargó la cuenta");
        String idCargado = robot.edt(() -> txtIdPedido.getText().trim());
        System.out.println("[MODOS] Cuenta cargada por código directo: pedido #" + idCargado);
        cobrarModalEnter(robot, sistema, tabs);
        System.out.println("OK   Opción A ocupada: cuenta cargada por código y cobrada");

        fase = 5;
        System.out.println("\n=== FASE 5: Clásico (menú salas) — sin cambios -> cobro ===");
        cambiarModo(robot, sistema, 3, "CLASICO");
        int tabPanel = robot.edt(() -> tabs.indexOfTab("Panel"));
        esperar(robot, () -> robot.edt(() -> tabs.getSelectedIndex() == tabPanel), "Panel de salas clásico");
        Container panelSalas = (Container) robot.campo(sistema, "PanelSalas");
        JButton btnSala = esperarBoton(robot, () -> buscarBoton(panelSalas,
                b -> b.getToolTipText() != null && b.getToolTipText().startsWith(SeedBaseE2EVirtual.NOMBRE_SALA)),
                "Tarjeta de sala en Panel clásico");
        robot.clic(btnSala);
        int tabMesas = robot.edt(() -> tabs.indexOfTab("Mesas"));
        esperar(robot, () -> robot.edt(() -> tabs.getSelectedIndex() == tabMesas), "Mesas de la sala");
        Container panelMesas = (Container) robot.campo(sistema, "PanelMesas");
        JButton btnMesa1 = esperarBoton(robot, () -> buscarBoton(panelMesas,
                b -> b.getToolTipText() != null && b.getToolTipText().contains("(P-1)")
                        && b.getToolTipText().endsWith("Disponible")),
                "Mesa P-1 libre en grilla clásica");
        robot.clic(btnMesa1);
        JTextField txtMesa5 = (JTextField) robot.campo(sistema, "txtTempNumMesa");
        esperar(robot, () -> robot.edt(() -> "1".equals(txtMesa5.getText().trim())), "Mesa 1 asignada desde clásico");
        esperar(robot, () -> robot.edt(() -> tblMenu.getRowCount() > 0), "Catálogo clásico cargado");
        robot.clicCelda(tblMenu, 0, 0);
        robot.confirmarDialogoSiExiste("Variantes del plato", 400);
        robot.clic(btnGenerar);
        esperarSalidaToma(robot, tabs);
        asentamientoTabs(robot, tabs);
        robot.clic(sistema.getBtnAtencionDirecta());
        esperar(robot, () -> robot.edt(() -> tabs.getSelectedIndex() == tabPanel), "Panel clásico tras enviar");
        JButton btnSala5 = esperarBoton(robot, () -> buscarBoton(panelSalas,
                b -> b.getToolTipText() != null && b.getToolTipText().startsWith(SeedBaseE2EVirtual.NOMBRE_SALA)),
                "Tarjeta de sala (regreso)");
        robot.clic(btnSala5);
        esperar(robot, () -> robot.edt(() -> tabs.getSelectedIndex() == tabMesas), "Mesas clásico (regreso)");
        JButton btnMesaOcupada = esperarBoton(robot, () -> buscarBoton(panelMesas,
                b -> b.getToolTipText() != null && b.getToolTipText().contains("(P-1)")
                        && (b.getToolTipText().startsWith("Mesa Ocupada") || b.getToolTipText().startsWith("Cuenta solicitada"))),
                "Mesa P-1 ocupada en grilla clásica");
        robot.clic(btnMesaOcupada);
        int tabFin5 = robot.edt(() -> tabs.indexOfTab("Finalizar Pedido"));
        esperar(robot, () -> robot.edt(() -> tabs.getSelectedIndex() == tabFin5), "Cuenta clásica cargada");
        cobrarModalEnter(robot, sistema, tabs);
        System.out.println("OK   Clásico: sala->mesa->comanda sin cambios cobrada");

        fase = 6;
        System.out.println("\n=== FASE 6: Split pre-factura -> Historial CUENTA -> cobrar con modal ===");
        cambiarModo(robot, sistema, 2, "OPCION_C");
        PanelAtencionMesasSplit split = sistema.getPanelSplitScreen();
        esperar(robot, () -> split != null && split.isShowing(), "Split visible");
        esperar(robot, () -> obtenerBotonesMesa(split).size() >= 2, "Grilla split con mesas");
        JButton btnMesa2 = botonMesaSeguro(split, 1);
        if (btnMesa2 == null || esMesaOcupada(btnMesa2)) {
            robot.clic(botonMesaSeguro(split, 1));
            esperar(robot, () -> split.getIdPedidoActivo() > 0, "Pedido previo en mesa 2 para liberar");
            Thread hiloFuga = new Thread(() -> {
                try { robot.clic(split.getBtnFuga()); } catch (Exception ignored) {}
            });
            hiloFuga.start();
            robot.llenarDialogoInput("Anular por Fuga / No Pagó", "Limpieza inicial ModosPago mesa 2");
            robot.confirmarDialogo("Confirmar No-Pago (Fuga)");
            hiloFuga.join(5000);
            esperar(robot, () -> esMesaLibre(botonMesaSeguro(split, 1)), "Mesa 2 liberada");
            btnMesa2 = botonMesaSeguro(split, 1);
        }
        robot.clic(btnMesa2);
        agregarUnItem(robot, split);
        robot.clic(split.getBtnEnviarCocina());
        esperar(robot, () -> split.getIdPedidoActivo() > 0, "Pedido persistido en mesa 2 (split)");
        JButton btnPreFacturaSplit = buscarBotonPorTexto(split, "Pre-Factura");
        if (btnPreFacturaSplit == null) throw new AssertionError("Pre-Factura split no encontrada");
        robot.clic(btnPreFacturaSplit);
        Thread.sleep(1800);
        cambiarModo(robot, sistema, 0, "OPCION_B");
        robot.irAHistorialPedidos(sistema);
        int idxHistorial = robot.edt(() -> tabs.indexOfTab("Historial Pedidos"));
        esperar(robot, () -> robot.edt(() -> tabs.getSelectedIndex() == idxHistorial), "Historial visible");
        JTable tblHist = sistema.getTablePedidos();
        esperar(robot, () -> robot.edt(() -> tblHist.getRowCount() > 0), "Tabla historial cargada");
        int filaCuenta = robot.edt(() -> {
            int colEstado = tblHist.getModel() instanceof javax.swing.table.DefaultTableModel dtm
                    ? dtm.findColumn("Estado") : 6;
            if (colEstado < 0) colEstado = 6;
            for (int r = 0; r < tblHist.getRowCount(); r++) {
                Object est = tblHist.getModel().getValueAt(tblHist.convertRowIndexToModel(r), colEstado);
                if (est != null && "CUENTA".equalsIgnoreCase(est.toString().trim())) return r;
            }
            return -1;
        });
        if (filaCuenta < 0) {
            String estados = robot.edt(() -> {
                StringBuilder sb = new StringBuilder();
                int colEstado = tblHist.getModel() instanceof javax.swing.table.DefaultTableModel dtm
                        ? dtm.findColumn("Estado") : 6;
                if (colEstado < 0) colEstado = 6;
                for (int r = 0; r < tblHist.getRowCount(); r++) {
                    sb.append(tblHist.getModel().getValueAt(tblHist.convertRowIndexToModel(r), colEstado)).append(' ');
                }
                return sb.toString();
            });
            throw new AssertionError("Sin fila CUENTA en historial; estados=" + estados);
        }
        robot.clicCelda(tblHist, filaCuenta, 0);
        JButton btnCobrarHist = sistema.getBtnCobrarHistorialModal();
        esperar(robot, () -> robot.edt(() -> btnCobrarHist.isShowing() && btnCobrarHist.isEnabled()),
                "Cobrar Historial habilitado para fila CUENTA");
        robot.clic(btnCobrarHist);
        DialogoCobroPedido modal6 = robot.esperarVentana(DialogoCobroPedido.class);
        esperar(robot, modal6::isShowing, "Modal abierto desde historial CUENTA");
        robot.tecla(KeyEvent.VK_ENTER);
        esperar(robot, () -> !modal6.isShowing(), "Modal cerrado tras cobro CUENTA");
        robot.seleccionarMesa(sistema, SeedBaseE2EVirtual.NOMBRE_SALA, 2, false);
        System.out.println("OK   Fila CUENTA cobrable desde Historial y mesa 2 liberada");
    }

    private interface Condicion {
        boolean verificar() throws Exception;
    }

    private static void esperar(DiaE2ERobot robot, Condicion condicion, String mensaje) throws Exception {
        robot.esperar(() -> {
            try {
                return condicion.verificar();
            } catch (Exception e) {
                return false;
            }
        }, mensaje);
    }

    private static void cambiarModo(DiaE2ERobot robot, Sistema sistema, int indice, String esperado) throws Exception {
        robot.seleccionarComboPorIndice(sistema.getCbModoAtencionGlobal(), indice);
        robot.clic(sistema.getBtnAtencionDirecta());
        esperar(robot, () -> esperado.equals(sistema.getModoAtencionActual()), "Modo activo " + esperado);
    }

    private static void crearComandaClasica(DiaE2ERobot robot, Sistema sistema, JTable tblMenu,
                                            JButton btnGenerar, int numMesa) throws Exception {
        robot.seleccionarMesa(sistema, SeedBaseE2EVirtual.NOMBRE_SALA, numMesa, false);
        JTabbedPane tabs = sistema.getJTabbedPane1();
        int tabPlatos = robot.edt(() -> tabs.indexOfTab("Platos"));
        esperar(robot, () -> robot.edt(() -> tabs.getSelectedIndex() == tabPlatos), "Toma abierta mesa " + numMesa);
        esperar(robot, () -> robot.edt(() -> tblMenu.getRowCount() > 0), "Catálogo cargado");
        robot.clicCelda(tblMenu, 0, 0);
        robot.confirmarDialogoSiExiste("Variantes del plato", 400);
        robot.clic(btnGenerar);
        esperarSalidaToma(robot, tabs);
        asentamientoTabs(robot, tabs);
    }

    private static void esperarSalidaToma(DiaE2ERobot robot, JTabbedPane tabs) throws Exception {
        int tabPlatos = robot.edt(() -> tabs.indexOfTab("Platos"));
        esperar(robot, () -> robot.edt(() -> tabs.getSelectedIndex() != tabPlatos), "Comanda enviada");
    }

    private static void asentamientoTabs(DiaE2ERobot robot, JTabbedPane tabs) throws Exception {
        int estable = -1;
        int iguales = 0;
        for (int i = 0; i < 40 && iguales < 3; i++) {
            int actual = robot.edt(tabs::getSelectedIndex);
            if (actual == estable) iguales++;
            else { estable = actual; iguales = 0; }
            Thread.sleep(300);
        }
        System.out.println("[MODOS] tab estable=" + estable);
    }

    private static void cobrarModalEnter(DiaE2ERobot robot, Sistema sistema, JTabbedPane tabs) throws Exception {
        int tabFinalizar = robot.edt(() -> tabs.indexOfTab("Finalizar Pedido"));
        JButton btnFinalizar = sistema.getBtnFinalizar();
        esperar(robot, () -> robot.edt(() -> btnFinalizar != null && btnFinalizar.isShowing() && btnFinalizar.isEnabled()),
                "Finalizar habilitado en cuenta");
        robot.clic(btnFinalizar);
        DialogoCobroPedido modal = robot.esperarVentana(DialogoCobroPedido.class);
        esperar(robot, modal::isShowing, "Modal de cobro visible");
        robot.tecla(KeyEvent.VK_ENTER);
        esperar(robot, () -> !modal.isShowing(), "Modal cerrado tras cobro");
        esperar(robot, () -> robot.edt(() -> tabs.getSelectedIndex() != tabFinalizar), "Post-cobro fuera de la cuenta");
    }

    private static int cantidadFila(DiaE2ERobot robot, JTable tabla, int filaVista) {
        try {
            return robot.edt(() -> {
                int mr = tabla.convertRowIndexToModel(filaVista);
                Object valor = tabla.getModel().getValueAt(mr, 2);
                return valor instanceof Number n ? n.intValue() : 0;
            });
        } catch (Exception e) {
            return -1;
        }
    }

    private static JTable buscarTablaMenu(Container raiz) {
        if (raiz instanceof JTable t && t.getModel() != null && t.getModel().getColumnCount() > 2
                && "Cant.".equals(t.getModel().getColumnName(2))) return t;
        for (Component c : raiz.getComponents()) {
            if (c instanceof Container cont) {
                JTable encontrada = buscarTablaMenu(cont);
                if (encontrada != null) return encontrada;
            }
        }
        return null;
    }

    private static JButton buscarBotonPorTexto(Container raiz, String texto) {
        for (Component c : raiz.getComponents()) {
            if (c instanceof JButton b && b.getText() != null && b.getText().contains(texto)) return b;
            if (c instanceof Container cont) {
                JButton encontrado = buscarBotonPorTexto(cont, texto);
                if (encontrado != null) return encontrado;
            }
        }
        return null;
    }

    private static JButton buscarBoton(Container raiz, java.util.function.Predicate<JButton> criterio) {
        for (Component c : raiz.getComponents()) {
            if (c instanceof JButton b && criterio.test(b)) return b;
            if (c instanceof Container cont) {
                JButton encontrado = buscarBoton(cont, criterio);
                if (encontrado != null) return encontrado;
            }
        }
        return null;
    }

    private static JButton esperarBoton(DiaE2ERobot robot, java.util.concurrent.Callable<JButton> proveedor,
                                        String mensaje) throws Exception {
        long limite = System.currentTimeMillis() + 15_000;
        JButton ultimo = null;
        while (System.currentTimeMillis() < limite) {
            ultimo = robot.edt(proveedor::call);
            if (ultimo != null && ultimo.isShowing()) return ultimo;
            Thread.sleep(200);
        }
        throw new AssertionError("Timeout: " + mensaje);
    }

    private static void agregarUnItem(DiaE2ERobot robot, PanelAtencionMesasSplit split) throws Exception {
        int antes = split.getCantidadItemsEnCarrito();
        int total = robot.edt(() -> split.getTablaCatalogo().getRowCount());
        for (int f = 0; f < Math.min(8, total); f++) {
            robot.clicCelda(split.getTablaCatalogo(), f, 0);
            Thread.sleep(600);
            robot.confirmarDialogoSiExiste("Variantes del plato", 400);
            Thread.sleep(300);
            if (cantidadTotalCarrito(robot, split) > 0 && split.getCantidadItemsEnCarrito() > antes) return;
            if (split.getCantidadItemsEnCarrito() > antes) return;
        }
        throw new AssertionError("Ninguna fila del catálogo split agregó ítem");
    }

    private static int cantidadTotalCarrito(DiaE2ERobot robot, PanelAtencionMesasSplit split) {
        try {
            return robot.edt(() -> {
                JTable carrito = split.getTablaCarrito();
                int suma = 0;
                for (int r = 0; r < carrito.getRowCount(); r++) {
                    Object valor = carrito.getModel().getValueAt(r, 2);
                    if (valor instanceof Number n) suma += n.intValue();
                }
                return suma;
            });
        } catch (Exception e) {
            return 0;
        }
    }

    private static List<JButton> obtenerBotonesMesa(Container root) {
        List<JButton> lista = new ArrayList<>();
        buscarBotonesMesaRecursivo(root, lista);
        return lista;
    }

    private static void buscarBotonesMesaRecursivo(Component c, List<JButton> lista) {
        if (c instanceof JButton b && b.getClientProperty("numMesa") != null) {
            lista.add(b);
        } else if (c instanceof Container cont) {
            for (Component child : cont.getComponents()) buscarBotonesMesaRecursivo(child, lista);
        }
    }

    private static JButton botonMesaSeguro(Container root, int indice) {
        List<JButton> lista = obtenerBotonesMesa(root);
        return indice >= 0 && indice < lista.size() ? lista.get(indice) : null;
    }

    private static boolean esMesaOcupada(JButton b) {
        if (b == null) return false;
        String tip = b.getToolTipText();
        if (tip != null && tip.contains("Ocupada")) return true;
        return Servicio.ServicioMesa.FONDO_MESA_OCUPADA.equals(b.getBackground());
    }

    private static boolean esMesaLibre(JButton b) {
        if (b == null) return false;
        String tip = b.getToolTipText();
        if (tip != null && tip.contains("Disponible")) return true;
        String txt = b.getText();
        if (txt != null && txt.contains("LIBRE")) return true;
        return Servicio.ServicioMesa.FONDO_MESA_LIBRE.equals(b.getBackground());
    }
}
