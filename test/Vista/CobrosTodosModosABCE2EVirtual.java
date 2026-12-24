package Vista;

import java.awt.Component;
import java.awt.Container;
import java.awt.Window;
import java.awt.event.KeyEvent;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

/**
 * E2E integral 100% UI (Xvfb :99, ratón/teclado virtuales) sobre BD desechable:
 *   1) Pre-carga 6 platos/productos variados (USD/VES, exentos/IVA) por la interfaz.
 *   2) Prueba los 3 modos de pantalla de pago: OPCION_B (clásico), OPCION_A (directo por código)
 *      y OPCION_C (split screen).
 *   3) En CADA modo ejecuta las 10 combinaciones de cobro (30 pedidos reales con varios platos).
 */
public final class CobrosTodosModosABCE2EVirtual {

    private static final String[] COMBINACIONES = {
        "EFECTIVO_USD_EXACTO",
        "EFECTIVO_USD_VUELTO",
        "EFECTIVO_BS",
        "TARJETA",
        "PAGO_MOVIL",
        "TRANSFERENCIA",
        "CASHEA",
        "MIXTO_USD_PAGOMOVIL",
        "MIXTO_3_METODOS",
        "CORTESIA"
    };

    private static final String[] MODOS = {"OPCION_B", "OPCION_A", "OPCION_C"};
    private static final int[] INDICE_MODO = {0, 1, 2};

    private static int fase = 0;

    private CobrosTodosModosABCE2EVirtual() {}

    public static void main(String[] args) throws Exception {
        if (!"SI".equals(System.getProperty("e2e.permitir"))) {
            System.err.println("E2E requiere: ./e2e_dia_completo_virtual.sh Vista.CobrosTodosModosABCE2EVirtual");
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
            System.err.println("COBROS_TODOS_MODOS_ABC_FALLO(fase=" + fase + "): " + fallo.getMessage());
            fallo.printStackTrace(System.err);
            System.exit(1);
        }
        System.out.println("COBROS_TODOS_MODOS_ABC_OK");
        System.exit(0);
    }

    private static void ejecutar(DiaE2ERobot robot) throws Exception {
        fase = 1;
        System.out.println("\n=== FASE 1: Login ===");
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
            sistema.setBounds(0, 0, 1366, 711);
            sistema.setExtendedState(JFrame.MAXIMIZED_BOTH);
            sistema.setVisible(true);
            return null;
        });
        esperar(robot, () -> robot.edt(() -> sistema.isShowing()
                && sistema.getTasaActual() != null
                && sistema.getIvaPorcentajeActual() != null),
                "Sistema visible con tasa e IVA");
        System.out.println("OK   Login completado (tasa=" + sistema.getTasaActual()
                + ", IVA=" + sistema.getIvaPorcentajeActual() + ")");

        // ── Fase 2: Pre-cargar varios platos/productos por UI ───────────────
        fase = 2;
        System.out.println("\n=== FASE 2: Pre-carga de 6 platos/productos por UI ===");
        SembradorPlatosUI.Sesion sesion = new SembradorPlatosUI.Sesion(robot, sistema);
        SembradorPlatosUI.FichaPlatos ficha = SembradorPlatosUI.abrirFichaPlatos(sesion, null);
        List<SembradorPlatosUI.Spec> specs = List.of(
            new SembradorPlatosUI.Spec(0, "Hamburguesa Clasica", "USD", true, false, new BigDecimal("8.00"), SeedBaseE2EVirtual.CATEGORIA_SEED),
            new SembradorPlatosUI.Spec(1, "Pizza Margarita", "USD", true, true, new BigDecimal("12.00"), SeedBaseE2EVirtual.CATEGORIA_SEED),
            new SembradorPlatosUI.Spec(2, "Refresco Grande", "USD", false, false, new BigDecimal("2.50"), SeedBaseE2EVirtual.CATEGORIA_SEED),
            new SembradorPlatosUI.Spec(3, "Cafe Expresso", "USD", false, false, new BigDecimal("1.50"), SeedBaseE2EVirtual.CATEGORIA_SEED),
            new SembradorPlatosUI.Spec(4, "Postre Brownie", "VES", true, false, new BigDecimal("180.00"), SeedBaseE2EVirtual.CATEGORIA_SEED),
            new SembradorPlatosUI.Spec(5, "Ensalada Cesar", "VES", false, false, new BigDecimal("240.00"), SeedBaseE2EVirtual.CATEGORIA_SEED)
        );
        for (SembradorPlatosUI.Spec sp : specs) {
            if (SembradorPlatosUI.filaPorNombre(ficha.tabla, sp.nombre()) < 0) {
                ficha.crearPlato(sp);
                System.out.println("  + Creado por UI: " + sp.nombre() + " (" + sp.moneda() + " " + sp.precio() + ")");
            } else {
                System.out.println("  = Ya existe: " + sp.nombre());
            }
        }
        int totalPlatos = robot.edt(ficha.tabla::getRowCount);
        if (totalPlatos < 6) {
            throw new AssertionError("Se esperaban >= 6 platos cargados, hay " + totalPlatos);
        }
        System.out.println("OK   Catálogo con " + totalPlatos + " platos/productos listos");

        // ── Fase 3..5: Matriz 3 modos x 10 combinaciones = 30 cobros reales ─
        JTabbedPane tabs = sistema.getJTabbedPane1();
        JTable tblMenu = (JTable) robot.campo(sistema, "tblTemPlatos");
        JButton btnGenerar = (JButton) robot.campo(sistema, "btnGenerarPedido");

        Map<String, String> matriz = new LinkedHashMap<>();
        int fallos = 0;

        for (int m = 0; m < MODOS.length; m++) {
            String modo = MODOS[m];
            fase = 3 + m;
            System.out.println("\n=== FASE " + fase + ": Modo " + modo + " (10 combinaciones de cobro) ===");
            cambiarModo(robot, sistema, INDICE_MODO[m], modo);
            asentamientoTabs(robot, tabs);

            for (int c = 0; c < COMBINACIONES.length; c++) {
                String combo = COMBINACIONES[c];
                String clave = modo + " | " + combo;
                try {
                    DialogoCobroPedido modal = switch (modo) {
                        case "OPCION_B" -> abrirCobroOpcionB(robot, sistema, tabs, tblMenu, btnGenerar, c);
                        case "OPCION_A" -> abrirCobroOpcionA(robot, sistema, tabs, tblMenu, btnGenerar, c);
                        case "OPCION_C" -> abrirCobroOpcionC(robot, sistema, c);
                        default -> throw new IllegalStateException("Modo desconocido: " + modo);
                    };

                    String resumen = ejecutarCombinacion(robot, modal, combo, modo);

                    // Esperar cierre del modal y liberación post-cobro
                    esperar(robot, () -> robot.edt(() -> !modal.isShowing()), "Modal cerrado (" + clave + ")");
                    // La confirmación fiscal es una ventana real y modal. El flujo
                    // de usuario la acepta antes de iniciar la siguiente comanda.
                    robot.confirmarDialogoSiExiste("Cobro confirmado", 1_000);
                    if ("OPCION_C".equals(modo)) {
                        PanelAtencionMesasSplit split = sistema.getPanelSplitScreen();
                        esperar(robot, () -> split.getIdPedidoActivo() <= 0,
                                "Mesa split liberada tras " + clave);
                    } else {
                        int tabFin = robot.edt(() -> tabs.indexOfTab("Finalizar Pedido"));
                        esperar(robot, () -> robot.edt(() -> tabs.getSelectedIndex() != tabFin),
                                "Salida de Finalizar Pedido tras " + clave);
                    }
                    Thread.sleep(250);
                    matriz.put(clave, "PASS (" + resumen + ")");
                    System.out.println("  PASS  " + clave + " -> " + resumen);
                } catch (Throwable ex) {
                    fallos++;
                    matriz.put(clave, "FAIL: " + ex.getMessage());
                    System.err.println("  FAIL  " + clave + " -> " + ex.getMessage());
                    cerrarModalesResiduales(robot);
                    throw new AssertionError("Fallo en " + clave + ": " + ex.getMessage(), ex);
                }
            }
        }

        // ── Resumen final ───────────────────────────────────────────────────
        System.out.println("\n=== MATRIZ FINAL (3 modos x 10 combinaciones = " + matriz.size() + ") ===");
        for (Map.Entry<String, String> e : matriz.entrySet()) {
            System.out.println("  " + e.getKey() + " => " + e.getValue());
        }
        if (fallos > 0) {
            throw new AssertionError("Hubo " + fallos + " fallos en la matriz de cobros");
        }
    }

    private static DialogoCobroPedido abrirCobroOpcionB(DiaE2ERobot robot, Sistema sistema,
                                                        JTabbedPane tabs, JTable tblMenu,
                                                        JButton btnGenerar, int idxCombo) throws Exception {
        int tabPlatos = robot.edt(() -> tabs.indexOfTab("Platos"));
        int tabFin = robot.edt(() -> tabs.indexOfTab("Finalizar Pedido"));
        robot.seleccionarMesa(sistema, SeedBaseE2EVirtual.NOMBRE_SALA, 1, false);
        esperar(robot, () -> robot.edt(() -> tabs.getSelectedIndex() == tabPlatos), "Toma abierta (B)");
        esperar(robot, () -> robot.edt(() -> tblMenu.getRowCount() >= 6), "Catálogo cargado (B)");
        agregarVariosPlatosTabla(robot, tblMenu, idxCombo, 3);
        robot.clic(btnGenerar);
        esperar(robot, () -> robot.edt(() -> tabs.getSelectedIndex() != tabPlatos), "Comanda enviada (B)");
        asentamientoTabs(robot, tabs);

        robot.seleccionarMesa(sistema, SeedBaseE2EVirtual.NOMBRE_SALA, 1, true);
        esperar(robot, () -> robot.edt(() -> tabs.getSelectedIndex() == tabFin), "Cuenta abierta (B)");
        JButton btnFin = sistema.getBtnFinalizar();
        esperar(robot, () -> robot.edt(() -> btnFin != null && btnFin.isShowing() && btnFin.isEnabled()),
                "Botón Cobrar habilitado (B)");
        robot.clic(btnFin);
        DialogoCobroPedido modal = robot.esperarVentana(DialogoCobroPedido.class);
        esperar(robot, () -> robot.edt(modal::isShowing), "Modal abierto (B)");
        return modal;
    }

    private static DialogoCobroPedido abrirCobroOpcionA(DiaE2ERobot robot, Sistema sistema,
                                                        JTabbedPane tabs, JTable tblMenu,
                                                        JButton btnGenerar, int idxCombo) throws Exception {
        int tabPlatos = robot.edt(() -> tabs.indexOfTab("Platos"));
        int tabFin = robot.edt(() -> tabs.indexOfTab("Finalizar Pedido"));
        JTextField txtMesa = (JTextField) robot.campo(sistema, "txtTempNumMesa");
        JTextField txtIdPedido = (JTextField) robot.campo(sistema, "txtIdPedido");

        if (robot.edt(() -> tabs.getSelectedIndex() != tabPlatos)) {
            robot.clic(sistema.getBtnAtencionDirecta());
            esperar(robot, () -> robot.edt(() -> tabs.getSelectedIndex() == tabPlatos), "Toma abierta (A)");
        }
        robot.reemplazarTexto(sistema.getTxtCodigoMesaDirecto(), "P1");
        robot.tecla(KeyEvent.VK_ENTER);
        esperar(robot, () -> robot.edt(() -> "1".equals(txtMesa.getText().trim())
                && tabs.getSelectedIndex() == tabPlatos), "Mesa P1 libre asignada (A)");
        esperar(robot, () -> robot.edt(() -> tblMenu.getRowCount() >= 6), "Catálogo cargado (A)");
        agregarVariosPlatosTabla(robot, tblMenu, idxCombo, 3);
        robot.clic(btnGenerar);
        esperar(robot, () -> robot.edt(() -> tabs.getSelectedIndex() != tabPlatos), "Comanda enviada (A)");
        asentamientoTabs(robot, tabs);

        // Reabrir por código directo sobre mesa ocupada -> abre Finalizar Pedido
        robot.clic(sistema.getBtnAtencionDirecta());
        esperar(robot, () -> robot.edt(() -> tabs.getSelectedIndex() == tabPlatos), "Toma abierta para cargar P1 (A)");
        robot.reemplazarTexto(sistema.getTxtCodigoMesaDirecto(), "P1");
        robot.tecla(KeyEvent.VK_ENTER);
        esperar(robot, () -> robot.edt(() -> tabs.getSelectedIndex() == tabFin
                && !txtIdPedido.getText().trim().isEmpty()), "Cuenta P1 cargada por código (A)");

        JButton btnFin = sistema.getBtnFinalizar();
        esperar(robot, () -> robot.edt(() -> btnFin != null && btnFin.isShowing() && btnFin.isEnabled()),
                "Botón Cobrar habilitado (A)");
        robot.clic(btnFin);
        DialogoCobroPedido modal = robot.esperarVentana(DialogoCobroPedido.class);
        esperar(robot, () -> robot.edt(modal::isShowing), "Modal abierto (A)");
        return modal;
    }

    private static DialogoCobroPedido abrirCobroOpcionC(DiaE2ERobot robot, Sistema sistema,
                                                        int idxCombo) throws Exception {
        PanelAtencionMesasSplit split = sistema.getPanelSplitScreen();
        // Tras un cobro exitoso la UI vuelve a Inicio (6454d04), tambien desde
        // Split: se reentra a la vista split si ya no esta visible.
        if (split == null || !robot.edt(split::isShowing)) {
            robot.clic(sistema.getBtnAtencionDirecta());
        }
        esperar(robot, () -> split != null && split.isShowing(), "Split visible (C)");
        esperar(robot, () -> obtenerBotonesMesa(split).size() >= 1, "Mesas cargadas en split (C)");
        JButton btnMesa1 = botonMesa(split, 0);
        robot.clic(btnMesa1);
        esperar(robot, () -> robot.edt(() -> split.getTablaCatalogo().getRowCount() >= 6),
                "Catálogo split cargado (C)");

        int antes = split.getCantidadItemsEnCarrito();
        JTable catalogo = split.getTablaCatalogo();
        int totalFilas = robot.edt(catalogo::getRowCount);
        for (int i = 0; i < 3; i++) {
            int fila = (idxCombo + i) % totalFilas;
            robot.clicCelda(catalogo, fila, 0);
            Thread.sleep(250);
            robot.confirmarDialogoSiExiste("Variantes del plato", 300);
        }
        esperar(robot, () -> split.getCantidadItemsEnCarrito() >= antes + 3, "3 platos agregados en split (C)");

        robot.clic(split.getBtnEnviarCocina());
        esperar(robot, () -> split.getIdPedidoActivo() > 0, "Pedido persistido en split (C)");

        JButton btnCobrar = split.getBtnCobrar();
        esperar(robot, () -> robot.edt(() -> btnCobrar != null && btnCobrar.isShowing() && btnCobrar.isEnabled()),
                "Botón Cobrar habilitado en split (C)");
        robot.clic(btnCobrar);
        DialogoCobroPedido modal = robot.esperarVentana(DialogoCobroPedido.class);
        esperar(robot, () -> robot.edt(modal::isShowing), "Modal abierto (C)");
        return modal;
    }

    private static void agregarVariosPlatosTabla(DiaE2ERobot robot, JTable tblMenu, int seed, int cantidad) throws Exception {
        int totalFilas = robot.edt(tblMenu::getRowCount);
        for (int i = 0; i < cantidad; i++) {
            int fila = (seed + i) % totalFilas;
            robot.clicCelda(tblMenu, fila, 0);
            Thread.sleep(200);
            robot.confirmarDialogoSiExiste("Variantes del plato", 250);
        }
    }

    private static String ejecutarCombinacion(DiaE2ERobot robot, DialogoCobroPedido modal,
                                              String combo, String modo) throws Exception {
        // Desde f7d0192 el dialogo abre en MULTIMETODO por defecto; estas
        // combinaciones ejercitan la pantalla CLASICO (botones btnCobro* y
        // etiquetas lblCobro*), asi que se selecciona con el selector A/B/C.
        if (!"CLASICO".equals(robot.edt(modal::getModoCobroActual))) {
            JButton btnClasic = buscarPorNombreOpcional(modal, "btnModoCobroA", JButton.class);
            if (btnClasic != null) {
                robot.clic(btnClasic);
                esperar(robot, () -> "CLASICO".equals(robot.edt(modal::getModoCobroActual)),
                        "pantalla CLASICO seleccionada en el modal de cobro");
            }
        }
        JTextField txtMonto = buscarPorNombre(modal, "txtCobroMonto", JTextField.class);
        JLabel lblTotalUsd = buscarPorNombre(modal, "lblCobroTotalUsd", JLabel.class);
        JLabel lblTotalBs = buscarPorNombre(modal, "lblCobroTotalBs", JLabel.class);
        JLabel lblSaldo = buscarPorNombre(modal, "lblCobroSaldo", JLabel.class);
        JLabel lblVuelto = buscarPorNombre(modal, "lblCobroVuelto", JLabel.class);
        JButton btnCobrar = buscarPorNombre(modal, "btnConfirmarCobro", JButton.class);

        String totalUsdTxt = robot.edt(() -> lblTotalUsd.getText().trim());
        String totalBsTxt = robot.edt(() -> lblTotalBs.getText().trim());

        switch (combo) {
            case "EFECTIVO_USD_EXACTO" -> {
                // Viene precargado con Efectivo $ por el total
                esperarSaldoCubierto(robot, lblSaldo, combo);
            }
            case "EFECTIVO_USD_VUELTO" -> {
                quitarLineas(robot, modal);
                robot.reemplazarTexto(txtMonto, "100");
                robot.clic(buscarPorNombre(modal, "btnCobroEfectivoUsd", JButton.class));
                esperarSaldoCubierto(robot, lblSaldo, combo);
                esperar(robot, () -> robot.edt(() -> {
                    String v = lblVuelto.getText();
                    return v != null && v.contains("$") && v.contains("Bs") && !v.contains("—");
                }), "Vuelto visible en $ y Bs");
            }
            case "EFECTIVO_BS" -> {
                aplicarSaldoCompletoConMetodo(robot, modal, txtMonto, "btnCobroEfectivoBs");
                esperarSaldoCubierto(robot, lblSaldo, combo);
            }
            case "TARJETA" -> {
                aplicarSaldoCompletoConMetodo(robot, modal, txtMonto, "btnCobroTarjeta");
                esperarSaldoCubierto(robot, lblSaldo, combo);
            }
            case "PAGO_MOVIL" -> {
                aplicarSaldoCompletoConMetodo(robot, modal, txtMonto, "btnCobroPagoMovil");
                esperarSaldoCubierto(robot, lblSaldo, combo);
            }
            case "TRANSFERENCIA" -> {
                aplicarSaldoCompletoConMetodo(robot, modal, txtMonto, "btnCobroTransferencia");
                esperarSaldoCubierto(robot, lblSaldo, combo);
            }
            case "CASHEA" -> {
                aplicarSaldoCompletoConMetodo(robot, modal, txtMonto, "btnCobroCashea");
                esperarSaldoCubierto(robot, lblSaldo, combo);
            }
            case "MIXTO_USD_PAGOMOVIL" -> {
                quitarLineas(robot, modal);
                robot.reemplazarTexto(txtMonto, "5");
                robot.clic(buscarPorNombre(modal, "btnCobroEfectivoUsd", JButton.class));
                esperar(robot, () -> robot.edt(() -> !lblSaldo.getText().toUpperCase().contains("CUBIERTO")),
                        "Saldo parcial tras $5");
                aplicarSaldoCompletoConMetodo(robot, modal, txtMonto, "btnCobroPagoMovil");
                esperarSaldoCubierto(robot, lblSaldo, combo);
            }
            case "MIXTO_3_METODOS" -> {
                quitarLineas(robot, modal);
                robot.reemplazarTexto(txtMonto, "4");
                robot.clic(buscarPorNombre(modal, "btnCobroEfectivoUsd", JButton.class));
                esperar(robot, () -> robot.edt(() -> !lblSaldo.getText().toUpperCase().contains("CUBIERTO")),
                        "Saldo parcial tras $4");
                robot.reemplazarTexto(txtMonto, "80");
                robot.clic(buscarPorNombre(modal, "btnCobroEfectivoBs", JButton.class));
                esperar(robot, () -> robot.edt(() -> !lblSaldo.getText().toUpperCase().contains("CUBIERTO")),
                        "Saldo parcial tras Bs 80");
                aplicarSaldoCompletoConMetodo(robot, modal, txtMonto, "btnCobroTarjeta");
                esperarSaldoCubierto(robot, lblSaldo, combo);
            }
            case "CORTESIA" -> {
                Thread hilo = new Thread(() -> {
                    try {
                        robot.clic(buscarPorNombre(modal, "btnCobroCortesia", JButton.class));
                    } catch (Exception ignored) {}
                });
                hilo.start();
                robot.llenarDialogoInput("Cortesía de la Casa", "E2E Cortesía " + modo);
                hilo.join(6000);
                // Cortesía en DialogoCobroPedido ahora ejecuta el cierre directamente tras confirmar motivo.
                return totalUsdTxt + " / " + totalBsTxt + " | " + robot.edt(() -> lblVuelto.getText().trim());
            }
            default -> throw new IllegalArgumentException("Combinación desconocida: " + combo);
        }

        String vueltoTxt = robot.edt(() -> lblVuelto.getText().trim());
        esperar(robot, () -> robot.edt(btnCobrar::isEnabled), "btnConfirmarCobro habilitado (" + combo + ")");
        robot.clic(btnCobrar);
        return totalUsdTxt + " / " + totalBsTxt + " | " + vueltoTxt;
    }

    private static void aplicarSaldoCompletoConMetodo(DiaE2ERobot robot, DialogoCobroPedido modal,
                                                      JTextField txtMonto, String nombreBotonMetodo) throws Exception {
        robot.reemplazarTexto(txtMonto, "");
        JButton btnMetodo = buscarPorNombre(modal, nombreBotonMetodo, JButton.class);
        robot.clic(btnMetodo);
        // La UI actual selecciona el método cuando el monto está vacío y pide Saldo (F10) para cargar el saldo completo.
        robot.clic(buscarPorNombre(modal, "btnPrellenarSaldo", JButton.class));
        esperar(robot, () -> robot.edt(() -> !txtMonto.getText().isBlank()),
                "Saldo pre-rellenado para " + nombreBotonMetodo);
        robot.clic(btnMetodo);
    }

    private static void quitarLineas(DiaE2ERobot robot, DialogoCobroPedido modal) throws Exception {
        for (int i = 0; i < 6; i++) {
            JButton quitar = buscarPorNombreOpcional(modal, "btnCobroQuitarPago0", JButton.class);
            if (quitar == null || !robot.edt(quitar::isShowing)) break;
            robot.clic(quitar);
            Thread.sleep(150);
        }
    }

    private static void esperarSaldoCubierto(DiaE2ERobot robot, JLabel lblSaldo, String combo) throws Exception {
        esperar(robot, () -> robot.edt(() -> lblSaldo.getText() != null
                && lblSaldo.getText().toUpperCase().contains("CUBIERTO")),
                "SALDO CUBIERTO en " + combo);
    }

    private static void cambiarModo(DiaE2ERobot robot, Sistema sistema, int indice, String esperado) throws Exception {
        robot.seleccionarComboPorIndice(sistema.getCbModoAtencionGlobal(), indice);
        robot.clic(sistema.getBtnAtencionDirecta());
        esperar(robot, () -> esperado.equals(sistema.getModoAtencionActual()), "Modo activo " + esperado);
    }

    private static void asentamientoTabs(DiaE2ERobot robot, JTabbedPane tabs) throws Exception {
        int estable = -1;
        int iguales = 0;
        for (int i = 0; i < 30 && iguales < 3; i++) {
            int actual = robot.edt(tabs::getSelectedIndex);
            if (actual == estable) iguales++;
            else { estable = actual; iguales = 0; }
            Thread.sleep(200);
        }
    }

    private static void cerrarModalesResiduales(DiaE2ERobot robot) {
        try {
            robot.edt(() -> {
                for (Window w : Window.getWindows()) {
                    if (w instanceof DialogoCobroPedido && w.isShowing()) {
                        w.dispose();
                    }
                }
                return null;
            });
        } catch (Exception ignored) {}
    }

    private static List<JButton> obtenerBotonesMesa(Container root) {
        List<JButton> lista = new ArrayList<>();
        buscarBotonesMesaRec(root, lista);
        return lista;
    }

    private static void buscarBotonesMesaRec(Component c, List<JButton> lista) {
        if (c instanceof JButton b && b.getClientProperty("numMesa") != null) {
            lista.add(b);
        } else if (c instanceof Container cont) {
            for (Component hijo : cont.getComponents()) {
                buscarBotonesMesaRec(hijo, lista);
            }
        }
    }

    private static JButton botonMesa(PanelAtencionMesasSplit split, int indice) {
        List<JButton> lista = obtenerBotonesMesa(split);
        return indice < lista.size() ? lista.get(indice) : null;
    }

    private static <T extends Component> T buscarPorNombre(Container root, String nombre, Class<T> tipo) {
        T encontrado = buscarPorNombreOpcional(root, nombre, tipo);
        if (encontrado == null) {
            throw new AssertionError("No se encontró componente llamado '" + nombre + "'");
        }
        return encontrado;
    }

    private static <T extends Component> T buscarPorNombreOpcional(Container root, String nombre, Class<T> tipo) {
        if (nombre.equals(root.getName()) && tipo.isInstance(root)) {
            return tipo.cast(root);
        }
        for (Component c : root.getComponents()) {
            if (nombre.equals(c.getName()) && tipo.isInstance(c)) {
                return tipo.cast(c);
            }
            if (c instanceof Container cont) {
                T sub = buscarPorNombreOpcional(cont, nombre, tipo);
                if (sub != null) return sub;
            }
        }
        return null;
    }

    @FunctionalInterface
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
}
