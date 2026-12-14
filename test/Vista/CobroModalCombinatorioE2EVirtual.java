package Vista;

import java.awt.Component;
import java.awt.Container;
import java.awt.Window;
import java.awt.event.KeyEvent;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JOptionPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

/**
 * Suite E2E Combinatoria en Xvfb (:99) para el Diálogo Modal Centralizado de Cobro.
 * Valida con ratón y teclado propios (Robot):
 * <ol>
 *   <li><b>Caso 1 (Tab 4 · 0 Clics USD):</b> Crear comanda en Mesa 1 -> Abrir con Modal -> Precargado Efectivo USD -> ENTER -> Mesa liberada.</li>
 *   <li><b>Caso 2 (Tab 4 · Pre-Factura y Tarjeta Bs):</b> Comanda en Mesa 2 -> Abrir Modal -> Pre-Factura directa -> Clic Tarjeta (F3) -> Cobrar.</li>
 *   <li><b>Caso 3 (Tab 4 · Pago Mixto Asistido):</b> Comanda en Mesa 1 -> Modal -> Pago parcial USD ($2.00) -> Resto en Pago Móvil Bs -> Cobrar.</li>
 *   <li><b>Caso 4 (Colisión Multicaja / Centinela):</b> Intento de cobro simultáneo sobre mismo pedido -> Centinela bloquea apertura concurrente.</li>
 *   <li><b>Caso 5 (Historial · Cobro Directo con Modal):</b> Comanda en Mesa 2 -> Cobrar desde pestaña Historial con botón dedicado -> Finalizado sin saltar de pantalla.</li>
 * </ol>
 */
public final class CobroModalCombinatorioE2EVirtual {

    private static int fase = 0;

    private CobroModalCombinatorioE2EVirtual() {}

    public static void main(String[] args) throws Exception {
        if (!"SI".equals(System.getProperty("e2e.permitir"))) {
            System.err.println("E2E requiere: ./e2e_virtual.sh Vista.CobroModalCombinatorioE2EVirtual");
            System.exit(2);
        }

        Path dirE2E = Path.of(System.getenv().getOrDefault("E2E_WORKDIR",
                System.getProperty("java.io.tmpdir")));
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
            System.err.println("COBRO_MODAL_E2E_FALLO(fase=" + fase + "): " + fallo.getMessage());
            fallo.printStackTrace(System.err);
            throw new AssertionError("Falló fase E2E " + fase, fallo);
        }
        System.out.println("COBRO_MODAL_E2E_OK");
    }

    private static void ejecutar(DiaE2ERobot robot) throws Exception {

        // ── Fase 1: Login y Configuración UI ─────────────────────────────────
        fase = 1;
        System.out.println("\n=== FASE 1: Login ===");
        restaurante.Restaurante.lanzarLogin();
        Vista.FrmLogin login = robot.esperarVentana(Vista.FrmLogin.class);
        robot.edt(() -> { login.setLocationRelativeTo(null); return null; });

        String usuario = SeedBaseE2EVirtual.credencialObligatoria("E2E_LOGIN_USERNAME");
        String clave   = SeedBaseE2EVirtual.credencialObligatoria("E2E_LOGIN_PASSWORD");
        robot.reemplazarTexto((JTextField) robot.campo(login, "txtIdentificador"), usuario);
        robot.reemplazarTexto((JTextField) robot.campo(login, "txtPass"), clave);
        robot.clic((Component) robot.campo(login, "btnIniciar"));

        Vista.Sistema sistema = robot.esperarVentana(Vista.Sistema.class);
        robot.edt(() -> {
            sistema.setExtendedState(JFrame.MAXIMIZED_BOTH);
            sistema.setVisible(true);
            return null;
        });
        esperar(robot, () -> robot.edt(() -> sistema.isShowing() && sistema.getTasaActual() != null && sistema.getIvaPorcentajeActual() != null),
                "Sistema visible con tasa e IVA listos");
        System.out.println("OK   Login completado");

        JTabbedPane tabs = sistema.getJTabbedPane1();

        // ── Fase 2: Caso 1 — Cobro 100% Efectivo USD con 0 Clics (Camino por Defecto) ──
        fase = 2;
        System.out.println("\n=== FASE 2: Caso Combinatorio 1 — Cobro 100% Efectivo USD (0 Clics) ===");
        // 1. Abrir comanda en Mesa 1
        robot.seleccionarMesa(sistema, SeedBaseE2EVirtual.NOMBRE_SALA, 1, false);
        esperar(robot, () -> robot.edt(() -> tabs.getSelectedIndex() == 3), "Pestaña toma de pedidos abierta");

        JTable tblMenu = (JTable) robot.campo(sistema, "tblTemPlatos");
        esperar(robot, () -> robot.edt(() -> tblMenu.getRowCount() > 0), "Catálogo de platos cargado");
        robot.clicCelda(tblMenu, 0, 0);

        JButton btnGenerar = (JButton) robot.campo(sistema, "btnGenerarPedido");
        robot.clic(btnGenerar);
        esperar(robot, () -> robot.edt(() -> tabs.getSelectedIndex() != 3), "Comanda enviada a cocina");

        // 2. Abrir cuenta de Mesa 1 (ocupada)
        robot.seleccionarMesa(sistema, SeedBaseE2EVirtual.NOMBRE_SALA, 1, true);
        esperar(robot, () -> robot.edt(() -> tabs.getSelectedIndex() == 4), "Pantalla de cuenta abierta (Tab 4)");

        // 3. Abrir Diálogo Modal de Cobro
        JButton btnCobrarModal1 = sistema.getBtnFinalizar();
        esperar(robot, () -> robot.edt(() -> btnCobrarModal1 != null && btnCobrarModal1.isShowing() && btnCobrarModal1.isEnabled()),
                "Botón Cobrar Modal habilitado en Tab 4");
        robot.clic(btnCobrarModal1);

        DialogoCobroPedido modal1 = esperarModal(robot);
        esperar(robot, () -> robot.edt(modal1::isShowing), "Modal DialogoCobroPedido visible");
        System.out.println("OK   Modal abierto para Mesa 1");

        // 4. ENTER directo (camino de 0 clics con Efectivo $ precargado)
        robot.tecla(KeyEvent.VK_ENTER);

        esperar(robot, () -> robot.edt(() -> !modal1.isShowing()), "Modal 1 cerrado tras cobro directo");
        System.out.println("OK   Caso 1 completado con éxito (Efectivo USD 0 clics)");

        // ── Fase 3: Caso 2 — Pre-Factura Directa y Cobro 100% Tarjeta en Bs ────
        fase = 3;
        System.out.println("\n=== FASE 3: Caso Combinatorio 2 — Pre-Factura y Tarjeta en Bs ===");
        // 1. Abrir comanda en Mesa 2
        robot.seleccionarMesa(sistema, SeedBaseE2EVirtual.NOMBRE_SALA, 2, false);
        esperar(robot, () -> robot.edt(() -> tabs.getSelectedIndex() == 3), "Pestaña toma abierta para Mesa 2");
        robot.clicCelda(tblMenu, 0, 0);
        robot.clic(btnGenerar);
        esperar(robot, () -> robot.edt(() -> tabs.getSelectedIndex() != 3), "Comanda Mesa 2 enviada");

        // 2. Abrir cuenta de Mesa 2
        robot.seleccionarMesa(sistema, SeedBaseE2EVirtual.NOMBRE_SALA, 2, true);
        esperar(robot, () -> robot.edt(() -> tabs.getSelectedIndex() == 4), "Tab 4 abierto para Mesa 2");

        JButton btnCobrarModal2 = sistema.getBtnFinalizar();
        robot.clic(btnCobrarModal2);

        DialogoCobroPedido modal2 = esperarModal(robot);
        esperar(robot, () -> robot.edt(modal2::isShowing), "Modal 2 visible");

        // 3. Emitir Pre-Factura directa
        JButton btnPreFactura = buscarBotonPorNombre(modal2, "btnCobroPreFactura");
        if (btnPreFactura == null) throw new AssertionError("No se encontró btnCobroPreFactura");
        robot.clic(btnPreFactura);

        // Descartar confirmación de pre-factura
        Thread.sleep(400);
        robot.tecla(KeyEvent.VK_ENTER);

        // 4. Clic en botón Tarjeta (cubre el saldo completo en Bs)
        JButton btnTarjeta = buscarBotonPorNombre(modal2, "btnCobroTarjeta");
        if (btnTarjeta == null) throw new AssertionError("No se encontró btnCobroTarjeta");
        robot.clic(btnTarjeta);

        // 5. Confirmar cobro
        JButton btnConfirmar2 = buscarBotonPorNombre(modal2, "btnConfirmarCobro");
        robot.clic(btnConfirmar2);

        esperar(robot, () -> robot.edt(() -> !modal2.isShowing()), "Modal 2 cerrado tras cobro con tarjeta");
        System.out.println("OK   Caso 2 completado con éxito (Pre-factura + Tarjeta Bs)");

        // ── Fase 4: Caso 3 — Pago Mixto Asistido (USD + Pago Móvil Bs) ───────
        fase = 4;
        System.out.println("\n=== FASE 4: Caso Combinatorio 3 — Pago Mixto (USD + Pago Móvil Bs) ===");
        // 1. Abrir comanda en Mesa 1 (ahora libre)
        robot.seleccionarMesa(sistema, SeedBaseE2EVirtual.NOMBRE_SALA, 1, false);
        esperar(robot, () -> robot.edt(() -> tabs.getSelectedIndex() == 3), "Pestaña toma abierta para Mesa 1");
        robot.clicCelda(tblMenu, 0, 0);
        robot.clic(btnGenerar);
        esperar(robot, () -> robot.edt(() -> tabs.getSelectedIndex() != 3), "Comanda Mesa 1 enviada");

        robot.seleccionarMesa(sistema, SeedBaseE2EVirtual.NOMBRE_SALA, 1, true);
        esperar(robot, () -> robot.edt(() -> tabs.getSelectedIndex() == 4), "Tab 4 abierto para Mesa 1");

        JButton btnCobrarModal3 = sistema.getBtnFinalizar();
        robot.clic(btnCobrarModal3);

        DialogoCobroPedido modal3 = esperarModal(robot);
        esperar(robot, () -> robot.edt(modal3::isShowing), "Modal 3 visible");

        // 2. Ingresar $ 1.00 parcial en USD
        JTextField txtMonto = buscarComponentePorNombre(modal3, "txtCobroMonto", JTextField.class);
        if (txtMonto == null) throw new AssertionError("No se encontró txtCobroMonto");
        robot.reemplazarTexto(txtMonto, "1.00");
        JButton btnUsd = buscarBotonPorNombre(modal3, "btnCobroEfectivoUsd");
        robot.clic(btnUsd);

        // 3. Clic en Pago Móvil para cubrir el resto automáticamente en Bs
        JButton btnPagoMovil = buscarBotonPorNombre(modal3, "btnCobroPagoMovil");
        if (btnPagoMovil == null) throw new AssertionError("No se encontró btnCobroPagoMovil");
        robot.clic(btnPagoMovil);

        // 4. Confirmar cobro mixto
        JButton btnConfirmar3 = buscarBotonPorNombre(modal3, "btnConfirmarCobro");
        esperar(robot, () -> robot.edt(btnConfirmar3::isEnabled), "Botón confirmar habilitado tras pago mixto");
        robot.clic(btnConfirmar3);

        esperar(robot, () -> robot.edt(() -> !modal3.isShowing()), "Modal 3 cerrado tras cobro mixto");
        System.out.println("OK   Caso 3 completado con éxito (Pago Mixto USD+Bs)");

        // ── Fase 5: Caso 4 — Centinela Efímero Anti-Colisión ──────────────────
        fase = 5;
        System.out.println("\n=== FASE 5: Caso Combinatorio 4 — Centinela Efímero Anti-Colisión ===");
        Servicio.GestorBloqueoCobro gestor = sistema.getGestorBloqueoCobro();
        int idPedidoTest = 99999;
        Servicio.GestorBloqueoCobro gestorRemoto = new Servicio.GestorBloqueoCobro(new Modelo.ConfiguracionSistemaDao(), "caja-remota-uuid");
        Servicio.GestorBloqueoCobro.ResultadoBloqueo res1 = gestorRemoto.adquirir(idPedidoTest, 999, "Caja Remota");
        if (!res1.adquirido()) throw new AssertionError("Fallo adquiriendo lock inicial en caja remota");

        // Intento sobre mismo pedido por caja local (debe ser bloqueado)
        Servicio.GestorBloqueoCobro.ResultadoBloqueo res2 = gestor.adquirir(idPedidoTest, sistema.getIdUsuarioActual(), sistema.getNombreUsuarioActual());
        if (res2.adquirido()) throw new AssertionError("El centinela debió rechazar el cobro concurrente!");
        System.out.println("OK   Centinela bloqueó colisión: " + res2.mensaje());
        gestorRemoto.liberar(idPedidoTest, 999);
        System.out.println("OK   Lock remoto liberado");

        // ── Fase 6: Caso 5 — Cobro desde Historial de Pedidos ────────────────
        fase = 6;
        System.out.println("\n=== FASE 6: Caso Combinatorio 5 — Cobro desde Historial con Modal ===");
        // 1. Abrir comanda en Mesa 2
        robot.seleccionarMesa(sistema, SeedBaseE2EVirtual.NOMBRE_SALA, 2, false);
        esperar(robot, () -> robot.edt(() -> tabs.getSelectedIndex() == 3), "Pestaña toma abierta para Mesa 2");
        robot.clicCelda(tblMenu, 0, 0);
        robot.clic(btnGenerar);
        esperar(robot, () -> robot.edt(() -> tabs.getSelectedIndex() != 3), "Comanda Mesa 2 enviada");
        int indiceEstable = -1;
        int muestrasIguales = 0;
        for (int i = 0; i < 50 && muestrasIguales < 3; i++) {
            int actual = robot.edt(tabs::getSelectedIndex);
            if (actual == indiceEstable) muestrasIguales++;
            else { indiceEstable = actual; muestrasIguales = 0; }
            Thread.sleep(300);
        }
        System.out.println("[HISTORIAL] tab estable post-guardado=" + indiceEstable);

        // 2. Ir a Historial (la carga post-guardado navega de forma asíncrona;
        // navegar solo después de que esa navegación se asienta)
        robot.irAHistorialPedidos(sistema);
        int idxHistorial = robot.edt(() -> tabs.indexOfTab("Historial Pedidos"));
        int establesHistorial = 0;
        for (int i = 0; i < 30 && establesHistorial < 3; i++) {
            if (robot.edt(() -> tabs.getSelectedIndex() == idxHistorial)) {
                establesHistorial++;
            } else {
                establesHistorial = 0;
                robot.irAHistorialPedidos(sistema);
            }
            Thread.sleep(400);
        }
        esperar(robot, () -> robot.edt(() -> tabs.getSelectedIndex() == idxHistorial), "Tab Historial seleccionado estable");
        JTable tblHist = sistema.getTablePedidos();
        esperar(robot, () -> robot.edt(() -> tblHist.getRowCount() > 0), "Tabla de historial cargada");

        // 3. Seleccionar la fila PENDIENTE (o CUENTA si tiene pre-factura), por columna de modelo
        int filaPendiente = robot.edt(() -> {
            int colEstado = tblHist.getModel() instanceof javax.swing.table.DefaultTableModel dtm
                    ? dtm.findColumn("Estado") : -1;
            if (colEstado < 0) colEstado = 6;
            for (int r = 0; r < tblHist.getRowCount(); r++) {
                int mr = tblHist.convertRowIndexToModel(r);
                Object est = tblHist.getModel().getValueAt(mr, colEstado);
                if (est != null && ("PENDIENTE".equalsIgnoreCase(est.toString().trim())
                        || "CUENTA".equalsIgnoreCase(est.toString().trim()))) return r;
            }
            return 0;
        });
        JButton btnCobroHist = sistema.getBtnCobrarHistorialModal();
        robot.clicCelda(tblHist, filaPendiente, 0);
        String diagnostico = robot.edt(() -> "tabSel=" + tabs.getSelectedIndex()
                + " filaVista=" + tblHist.getSelectedRow()
                + " btnEnabled=" + btnCobroHist.isEnabled() + " btnShowing=" + btnCobroHist.isShowing());
        System.out.println("[HISTORIAL] tras clic " + diagnostico);
        esperar(robot, () -> robot.edt(() -> btnCobroHist != null && btnCobroHist.isShowing() && btnCobroHist.isEnabled()),
                "Botón Cobrar Historial habilitado");
        robot.clic(btnCobroHist);

        DialogoCobroPedido modalHist = esperarModal(robot);
        esperar(robot, () -> robot.edt(modalHist::isShowing), "Modal abierto desde Historial");

        // 5. Cobrar con Transferencia
        JButton btnTransf = buscarBotonPorNombre(modalHist, "btnCobroTransferencia");
        robot.clic(btnTransf);

        JButton btnConfirmarHist = buscarBotonPorNombre(modalHist, "btnConfirmarCobro");
        robot.clic(btnConfirmarHist);

        esperar(robot, () -> robot.edt(() -> !modalHist.isShowing()), "Modal cerrado tras cobro desde Historial");
        System.out.println("OK   Caso 5 completado con éxito (Cobro desde Historial)");
    }

    private static void esperar(DiaE2ERobot robot, java.util.concurrent.Callable<Boolean> condicion, String mensaje) throws Exception {
        robot.esperar(() -> {
            try {
                return Boolean.TRUE.equals(condicion.call());
            } catch (Exception e) {
                return false;
            }
        }, mensaje);
    }

    private static JButton buscarBotonPorNombre(Container c, String name) {
        return buscarComponentePorNombre(c, name, JButton.class);
    }

    @SuppressWarnings("unchecked")
    private static <T extends Component> T buscarComponentePorNombre(Container c, String name, Class<T> clazz) {
        for (Component comp : c.getComponents()) {
            if (clazz.isInstance(comp) && name.equals(comp.getName())) return (T) comp;
            if (comp instanceof Container child) {
                T found = buscarComponentePorNombre(child, name, clazz);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static DialogoCobroPedido esperarModal(DiaE2ERobot robot) throws Exception {
        try {
            return robot.esperarVentana(DialogoCobroPedido.class);
        } catch (AssertionError e) {
            String abiertas = robot.edt(() -> {
                StringBuilder sb = new StringBuilder();
                for (Window w : Window.getWindows()) {
                    if (w.isShowing()) {
                        sb.append(w.getClass().getSimpleName()).append("['");
                        if (w instanceof JDialog jd) sb.append(jd.getTitle());
                        sb.append("'] ");
                        if (w instanceof JDialog jd) {
                            for (Component c : jd.getContentPane().getComponents()) {
                                if (c instanceof JOptionPane p) {
                                    sb.append(" [Mensaje: ").append(p.getMessage()).append("] ");
                                }
                            }
                        }
                    }
                }
                return sb.toString();
            });
            throw new AssertionError("No abrió DialogoCobroPedido. Ventanas visibles: " + abiertas, e);
        }
    }
}
