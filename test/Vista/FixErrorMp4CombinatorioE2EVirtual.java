package Vista;

import java.awt.Component;
import java.awt.Container;
import java.awt.Window;
import java.awt.event.KeyEvent;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

public final class FixErrorMp4CombinatorioE2EVirtual {

    private static int fase = 0;

    private FixErrorMp4CombinatorioE2EVirtual() {}

    public static void main(String[] args) throws Exception {
        if (!"SI".equals(System.getProperty("e2e.permitir"))) {
            System.err.println("E2E requiere: ./e2e_virtual.sh Vista.FixErrorMp4CombinatorioE2EVirtual");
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
            System.err.println("FIX_ERROR_MP4_E2E_FALLO(fase=" + fase + "): " + fallo.getMessage());
            fallo.printStackTrace(System.err);
            throw new AssertionError("Falló fase E2E " + fase, fallo);
        }
        System.out.println("FIX_ERROR_MP4_E2E_OK");
    }

    private static void ejecutar(DiaE2ERobot robot) throws Exception {
        fase = 1;
        System.out.println("\n=== FASE 1: Login + modo OPCION_C (split) ===");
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
        JComboBox<?> modoGlobal = sistema.getCbModoAtencionGlobal();
        robot.esperar(() -> sistema.isShowing() && modoGlobal != null && sistema.getTasaActual() != null,
                "Sistema visible con tasa lista");
        robot.seleccionarComboPorIndice(modoGlobal, 2);
        robot.clic(sistema.getBtnAtencionDirecta());
        robot.esperar(() -> "OPCION_C".equals(sistema.getModoAtencionActual()), "Modo OPCION_C activo");
        PanelAtencionMesasSplit split = sistema.getPanelSplitScreen();
        robot.esperar(() -> split != null && split.isShowing(), "Panel split visible");
        robot.esperar(() -> !obtenerBotonesMesa(split).isEmpty(), "Grilla de mesas cargada");
        asegurarLibre(robot, split, 0);
        asegurarLibre(robot, split, 1);
        System.out.println("OK   Login y split listos, mesas 1-2 libres");

        fase = 2;
        System.out.println("\n=== FASE 2: Mesa 1 nueva -> Enviar a Cocina ===");
        robot.clic(obtenerBotonesMesa(split).get(0));
        robot.esperar(() -> split.getTablaCatalogo() != null && split.getTablaCatalogo().getRowCount() >= 1,
                "Catálogo split cargado");
        agregarUnItem(robot, split);
        robot.esperar(() -> split.getCantidadItemsEnCarrito() >= 1, "Plato en carrito");
        robot.clic(split.getBtnEnviarCocina());
        robot.esperar(() -> split.getIdPedidoActivo() > 0, "Pedido persistido tras Enviar a Cocina");
        int idPedido = split.getIdPedidoActivo();
        System.out.println("OK   Pedido #" + idPedido + " creado en mesa 1");

        fase = 3;
        System.out.println("\n=== FASE 3: R8 carrito vaciado tras cargar -> Cobrar/Pre-Factura bloqueados ===");
        recargarMesa1(robot, split);
        JButton btnLimpiar = split.getBtnLimpiar();
        Thread hiloLimpiar = new Thread(() -> {
            try { robot.clic(btnLimpiar); } catch (Exception ignored) {}
        });
        hiloLimpiar.start();
        robot.confirmarDialogo("Limpiar Comanda");
        hiloLimpiar.join(5000);
        robot.esperar(() -> split.getCantidadItemsEnCarrito() == 0, "Carrito vaciado por el usuario");
        robot.esperar(() -> split.getBtnCobrar().isEnabled(), "Cobrar sigue habilitado con carrito vacío (guarda R8)");
        robot.clic(split.getBtnCobrar());
        Thread.sleep(1500);
        assertSinModalCobro(robot, "R8: Cobrar con carrito vaciado no debe abrir el modal");
        JButton btnPreFactura = encontrarBotonPorTexto(split, "Pre-Factura");
        if (btnPreFactura == null) throw new AssertionError("Botón Pre-Factura no encontrado");
        robot.clic(btnPreFactura);
        Thread.sleep(1500);
        assertSinModalCobro(robot, "R8: Pre-Factura con carrito vaciado no debe abrir el modal");
        if (split.getIdPedidoActivo() != idPedido) {
            throw new AssertionError("R8: el pedido activo cambió tras los bloqueos: " + split.getIdPedidoActivo());
        }
        robot.esperar(() -> esMesaOcupada(botonMesa(split, 0)), "Mesa 1 sigue ocupada (pedido PENDIENTE intacto)");
        System.out.println("OK   R8 bloqueó Cobrar y Pre-Factura sin tocar el pedido");

        fase = 4;
        System.out.println("\n=== FASE 4: Pre-Factura sin cambios -> Cobrar sin cambios (D1/D2) ===");
        recargarMesa1(robot, split);
        robot.clic(encontrarBotonPorTexto(split, "Pre-Factura"));
        Thread.sleep(1500);
        assertSinModalCobro(robot, "Pre-Factura directa no abre el modal de cobro");
        if (split.getIdPedidoActivo() != idPedido || split.getCantidadItemsEnCarrito() < 1) {
            throw new AssertionError("Pre-Factura sin cambios alteró la pantalla split");
        }
        System.out.println("OK   Pre-Factura sin cambios emitida sin error ni modal");

        robot.clic(split.getBtnCobrar());
        DialogoCobroPedido modal = esperarModal(robot);
        robot.esperar(() -> modal.isShowing(), "Modal abierto tras Cobrar sin cambios");
        robot.tecla(KeyEvent.VK_ENTER);
        robot.esperar(() -> !modal.isShowing(), "Modal cerrado tras cobro");
        assertSplitLimpio(robot, split, 0);
        System.out.println("OK   Cobro sin cambios: modal cobró y el split quedó limpio");

        fase = 5;
        System.out.println("\n=== FASE 5: Comanda nueva sin guardar + cantidad 2 -> Cobrar ===");
        robot.clic(obtenerBotonesMesa(split).get(0));
        robot.esperar(() -> split.getCantidadItemsEnCarrito() == 0, "Mesa 1 libre con carrito vacío");
        agregarUnItem(robot, split);
        robot.esperar(() -> split.getCantidadItemsEnCarrito() >= 1, "Plato en carrito (sin guardar)");
        JButton btnMas = encontrarBotonPorTextoExacto(split, "+");
        if (btnMas == null) throw new AssertionError("Botón '+' no encontrado");
        robot.clic(btnMas);
        robot.esperar(() -> cantidadCarrito(robot, split) == 2, "Cantidad ajustada a 2");
        robot.clic(split.getBtnCobrar());
        DialogoCobroPedido modal5 = esperarModal(robot);
        robot.esperar(() -> modal5.isShowing(), "Modal abierto para comanda nueva sin guardar");
        robot.tecla(KeyEvent.VK_ENTER);
        robot.esperar(() -> !modal5.isShowing(), "Modal cerrado tras cobro de comanda nueva");
        assertSplitLimpio(robot, split, 0);
        System.out.println("OK   Comanda nueva con cantidad cambiada cobró y limpió el split");

        fase = 6;
        System.out.println("\n=== FASE 6: Persistido + cantidad cambiada -> Cobrar ===");
        robot.clic(obtenerBotonesMesa(split).get(0));
        agregarUnItem(robot, split);
        robot.esperar(() -> split.getCantidadItemsEnCarrito() >= 1, "Plato en carrito");
        robot.clic(split.getBtnEnviarCocina());
        robot.esperar(() -> split.getIdPedidoActivo() > 0, "Pedido persistido");
        recargarMesa1(robot, split);
        JButton btnMas6 = encontrarBotonPorTextoExacto(split, "+");
        robot.clic(btnMas6);
        robot.esperar(() -> cantidadCarrito(robot, split) == 2, "Cantidad persistida incrementada a 2");
        robot.clic(split.getBtnCobrar());
        DialogoCobroPedido modal6 = esperarModal(robot);
        robot.esperar(() -> modal6.isShowing(), "Modal abierto tras ajuste de cantidad");
        robot.tecla(KeyEvent.VK_ENTER);
        robot.esperar(() -> !modal6.isShowing(), "Modal cerrado tras cobro con ajuste");
        assertSplitLimpio(robot, split, 0);
        System.out.println("OK   Ajuste real de cantidad + cobro limpió el split");

        fase = 7;
        System.out.println("\n=== FASE 7: Cortesía sin cambios desde split ===");
        robot.clic(obtenerBotonesMesa(split).get(0));
        agregarUnItem(robot, split);
        robot.esperar(() -> split.getCantidadItemsEnCarrito() >= 1, "Plato en carrito");
        robot.clic(split.getBtnEnviarCocina());
        robot.esperar(() -> split.getIdPedidoActivo() > 0, "Pedido persistido para cortesía");
        recargarMesa1(robot, split);
        Thread hiloCortesia = new Thread(() -> {
            try { robot.clic(split.getBtnCortesia()); } catch (Exception ignored) {}
        });
        hiloCortesia.start();
        robot.llenarDialogoInput("Registrar Cortesía", "Prueba E2E FixErrorMp4");
        robot.confirmarDialogo("Confirmar Cortesía");
        hiloCortesia.join(5000);
        robot.seleccionarComboPorIndice(sistema.getCbModoAtencionGlobal(), 0);
        robot.clic(sistema.getBtnAtencionDirecta());
        robot.esperar(() -> "OPCION_B".equals(sistema.getModoAtencionActual()), "Retorno a modo clásico OPCION_B");
        boolean libreTrasCortesia = false;
        for (int i = 0; i < 3 && !libreTrasCortesia; i++) {
            try {
                robot.seleccionarMesa(sistema, SeedBaseE2EVirtual.NOMBRE_SALA, 1, false);
                libreTrasCortesia = true;
            } catch (AssertionError | Exception e) {
                Thread.sleep(1000);
            }
        }
        if (!libreTrasCortesia) throw new AssertionError("La mesa 1 no quedó libre tras la cortesía");
        System.out.println("OK   Cortesía sin cambios finalizó el pedido y liberó la mesa");

        fase = 8;
        System.out.println("\n=== FASE 8: Clásico Tab4 — tablaPagosFac no editable + Finalizar abre modal ===");
        JTabbedPane tabs = sistema.getJTabbedPane1();
        JTable tblMenu = (JTable) robot.campo(sistema, "tblTemPlatos");
        robot.esperar(() -> sistema.getTablaPagosFac() != null, "tablaPagosFac disponible");
        boolean editable = robot.edt(() -> {
            var modelo = sistema.getTablaPagosFac().getModel();
            return modelo.isCellEditable(0, 0) || modelo.isCellEditable(0, 1) || modelo.isCellEditable(0, 2);
        });
        if (editable) throw new AssertionError("tablaPagosFac debe ser solo-lectura (cobro por modal)");
        System.out.println("OK   tablaPagosFac no editable en ninguna columna");

        robot.esperar(() -> tabs.getSelectedIndex() == tabs.indexOfTab("Platos"), "Toma clásica abierta tras liberar mesa");
        robot.esperar(() -> tblMenu.getRowCount() > 0, "Catálogo clásico cargado");
        robot.clicCelda(tblMenu, 0, 0);
        robot.confirmarDialogoSiExiste("Variantes del plato", 400);
        JButton btnGenerar = (JButton) robot.campo(sistema, "btnGenerarPedido");
        robot.clic(btnGenerar);
        robot.esperar(() -> tabs.getSelectedIndex() != tabs.indexOfTab("Platos"), "Comanda clásica enviada");
        robot.seleccionarMesa(sistema, SeedBaseE2EVirtual.NOMBRE_SALA, 1, true);
        robot.esperar(() -> tabs.getSelectedIndex() == tabs.indexOfTab("Finalizar Pedido"), "Tab Finalizado abierto");
        JButton btnFinalizar = sistema.getBtnFinalizar();
        robot.esperar(() -> btnFinalizar != null && btnFinalizar.isShowing() && btnFinalizar.isEnabled(),
                "Botón Finalizar habilitado en Tab4");
        robot.clic(btnFinalizar);
        DialogoCobroPedido modal8 = esperarModal(robot);
        robot.esperar(() -> modal8.isShowing(), "Finalizar abrió el modal centralizado");
        boolean editableConCuenta = robot.edt(() -> {
            var modelo = sistema.getTablaPagosFac().getModel();
            return sistema.getTablaPagosFac().getRowCount() > 0
                    && (modelo.isCellEditable(0, 0) || modelo.isCellEditable(0, 1) || modelo.isCellEditable(0, 2));
        });
        if (editableConCuenta) throw new AssertionError("tablaPagosFac editable con cuenta cargada");
        robot.tecla(KeyEvent.VK_ENTER);
        robot.esperar(() -> !modal8.isShowing(), "Modal cerrado tras cobro clásico");
        robot.esperar(() -> tabs.getSelectedIndex() != tabs.indexOfTab("Finalizar Pedido"),
                "Post-cobro clásico retorna fuera de la cuenta");
        System.out.println("OK   Clásico: Finalizar abrió modal, cobró y retornó de la cuenta");
    }

    private static void agregarUnItem(DiaE2ERobot robot, PanelAtencionMesasSplit split) throws Exception {
        int antes = cantidadTotalCarrito(robot, split);
        int total = robot.edt(() -> split.getTablaCatalogo().getRowCount());
        for (int f = 0; f < Math.min(8, total); f++) {
            robot.clicCelda(split.getTablaCatalogo(), f, 0);
            Thread.sleep(600);
            robot.confirmarDialogoSiExiste("Variantes del plato", 400);
            Thread.sleep(300);
            if (cantidadTotalCarrito(robot, split) > antes) return;
        }
        throw new AssertionError("Ninguna fila del catálogo agregó un ítem al carrito");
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

    private static void asegurarLibre(DiaE2ERobot robot, PanelAtencionMesasSplit split, int indice) throws Exception {
        JButton boton = obtenerBotonesMesa(split).get(indice);
        if (!esMesaOcupada(boton)) return;
        robot.clic(boton);
        robot.esperar(() -> split.getIdPedidoActivo() > 0, "Pedido previo cargado para liberar");
        JButton btnFuga = split.getBtnFuga();
        Thread hilo = new Thread(() -> {
            try { robot.clic(btnFuga); } catch (Exception ignored) {}
        });
        hilo.start();
        robot.llenarDialogoInput("Anular por Fuga / No Pagó", "Limpieza inicial FixErrorMp4");
        robot.confirmarDialogo("Confirmar No-Pago (Fuga)");
        hilo.join(5000);
        final int idx = indice;
        robot.esperar(() -> esMesaLibre(botonMesa(split, idx)), "Mesa liberada en limpieza inicial");
    }

    private static void recargarMesa1(DiaE2ERobot robot, PanelAtencionMesasSplit split) throws Exception {
        robot.clic(obtenerBotonesMesa(split).get(1));
        robot.esperar(() -> split.getCantidadItemsEnCarrito() == 0, "Mesa 2 libre: carrito vacío");
        robot.clic(obtenerBotonesMesa(split).get(0));
        robot.esperar(() -> split.getIdPedidoActivo() > 0 && split.getCantidadItemsEnCarrito() >= 1,
                "Mesa 1 recargada desde persistido");
    }

    private static void assertSplitLimpio(DiaE2ERobot robot, PanelAtencionMesasSplit split, int indiceMesa) throws Exception {
        robot.esperar(() -> split.getIdPedidoActivo() == -1 && split.getCantidadItemsEnCarrito() == 0,
                "Split limpio: sin pedido activo ni carrito");
        if (split.getBtnCobrar().isEnabled()) throw new AssertionError("Cobrar debe quedar deshabilitado tras el cobro");
        if (split.getBtnCortesia().isEnabled()) throw new AssertionError("Cortesía debe quedar deshabilitada tras el cobro");
        JLabel cabecera = obtenerLabelCabecera(split);
        robot.esperar(() -> cabecera != null && cabecera.getText().contains("DISPONIBLE (Nuevo Pedido)"),
                "Cabecera DISPONIBLE (Nuevo Pedido)");
        robot.esperar(() -> esMesaLibre(botonMesa(split, indiceMesa)), "Mesa liberada tras cobro");
    }

    private static int cantidadCarrito(DiaE2ERobot robot, PanelAtencionMesasSplit split) {
        try {
            return robot.edt(() -> {
                JTable carrito = split.getTablaCarrito();
                if (carrito == null || carrito.getRowCount() == 0) return 0;
                Object valor = carrito.getModel().getValueAt(0, 2);
                return valor instanceof Number n ? n.intValue() : 0;
            });
        } catch (Exception e) {
            return -1;
        }
    }

    private static void assertSinModalCobro(DiaE2ERobot robot, String mensaje) throws Exception {
        boolean visible = robot.edt(() -> {
            for (Window w : Window.getWindows()) {
                if (w.isShowing() && w instanceof DialogoCobroPedido) return true;
            }
            return false;
        });
        if (visible) throw new AssertionError(mensaje);
    }

    private static DialogoCobroPedido esperarModal(DiaE2ERobot robot) throws Exception {
        return robot.esperarVentana(DialogoCobroPedido.class);
    }

    private static JButton botonMesa(Container root, int indice) {
        List<JButton> lista = obtenerBotonesMesa(root);
        return indice >= 0 && indice < lista.size() ? lista.get(indice) : null;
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

    private static JLabel obtenerLabelCabecera(Container root) {
        if (root instanceof JLabel l && l.getText() != null && l.getText().contains("MESA:")) return l;
        for (Component c : root.getComponents()) {
            if (c instanceof Container cont) {
                JLabel encontrado = obtenerLabelCabecera(cont);
                if (encontrado != null) return encontrado;
            }
        }
        return null;
    }

    private static JButton encontrarBotonPorTexto(Container root, String texto) {
        for (Component c : root.getComponents()) {
            if (c instanceof JButton b && b.getText() != null && b.getText().contains(texto)) return b;
            if (c instanceof Container cont) {
                JButton res = encontrarBotonPorTexto(cont, texto);
                if (res != null) return res;
            }
        }
        return null;
    }

    private static JButton encontrarBotonPorTextoExacto(Container root, String texto) {
        for (Component c : root.getComponents()) {
            if (c instanceof JButton b && texto.equals(b.getText())) return b;
            if (c instanceof Container cont) {
                JButton res = encontrarBotonPorTextoExacto(cont, texto);
                if (res != null) return res;
            }
        }
        return null;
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
