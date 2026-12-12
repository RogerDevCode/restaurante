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
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JOptionPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

/**
 * Driver de grabacion del tutorial de caja (serie C del plan de video).
 * No es una suite de aserciones: ejecuta por la interfaz real (Robot) el
 * flujo de cada episodio, con pausas de narracion entre pasos, y emite
 * marcadores VIDEO_PASO <epochMillis> <titulo> | <narracion> por stdout
 * para la postproduccion (narracion TTS + subtitulos sincronizados).
 *
 * Uso: -Dvideo.episodio=C1|C2|C3|C4|C5|C6|C7 con BD demo restaurante_test
 * en 3307 (fixture BD-test: sala "Sala Principal", 4 mesas) ya levantada.
 */
public final class VideoCajaE2EVirtual {

    private static final String SALA = SeedBaseE2EVirtual.NOMBRE_SALA;
    private static int fase = 0;

    private VideoCajaE2EVirtual() {}

    public static void main(String[] args) throws Exception {
        if (!"SI".equals(System.getProperty("e2e.permitir"))) {
            System.err.println("Requiere -De2e.permitir=SI (ver videos/tools/grabar_caja.sh)");
            System.exit(2);
        }
        String episodio = System.getProperty("video.episodio", "C2").trim().toUpperCase();
        Path dirE2E = Path.of(System.getenv().getOrDefault("E2E_WORKDIR",
                System.getProperty("java.io.tmpdir")));
        System.setProperty("user.home", dirE2E.toString());
        System.setProperty("modo.automatizado", "true");
        System.setProperty("PDF_FACTURAS_DIR", dirE2E.resolve("facturas").toString());

        Throwable fallo = null;
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            DiaE2ERobot robot = new DiaE2ERobot();
            Sistema sistema = iniciarSesion(robot);
            switch (episodio) {
                case "C1" -> episodioC1(sistema, robot);
                case "C2" -> episodioC2(sistema, robot);
                case "C3" -> episodioC3(sistema, robot);
                case "C4" -> episodioC4(sistema, robot);
                case "C5" -> episodioC5(sistema, robot);
                case "C6" -> episodioC6(sistema, robot);
                case "C7" -> episodioC7(sistema, robot);
                default -> throw new IllegalArgumentException("video.episodio desconocido: " + episodio);
            }
            Thread.sleep(1200);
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
            System.err.println("VIDEO_CAJA_FALLO(ep=" + episodio + ",fase=" + fase + "): " + fallo.getMessage());
            fallo.printStackTrace(System.err);
            System.exit(1);
            return;
        }
        System.out.println("VIDEO_" + episodio + "_OK");
        System.exit(0);
    }

    // ── Pasos narrados ──────────────────────────────────────────────────────

    /** Marca el paso (para sincronizar narracion) y espera su lectura en voz alta. */
    private static void paso(String titulo, String narracion) throws Exception {
        System.out.println("VIDEO_PASO\t" + System.currentTimeMillis() + "\t" + titulo + "\t" + narracion);
        System.out.flush();
        long dormirMs = (long) (narracion.length() * 0.095 + 0.8) * 1000L;
        Thread.sleep(dormirMs);
    }

    // ── Arranque ────────────────────────────────────────────────────────────

    private static Sistema iniciarSesion(DiaE2ERobot robot) throws Exception {
        fase = 1;
        restaurante.Restaurante.lanzarLogin();
        Vista.FrmLogin login = robot.esperarVentana(Vista.FrmLogin.class);
        robot.edt(() -> { login.setLocationRelativeTo(null); login.setExtendedState(JFrame.MAXIMIZED_BOTH); return null; });
        Thread.sleep(800);
        String usuario = SeedBaseE2EVirtual.credencialObligatoria("E2E_LOGIN_USERNAME");
        String clave = SeedBaseE2EVirtual.credencialObligatoria("E2E_LOGIN_PASSWORD");
        robot.reemplazarTexto((JTextField) robot.campo(login, "txtIdentificador"), usuario);
        robot.reemplazarTexto((JTextField) robot.campo(login, "txtPass"), clave);
        robot.clic((Component) robot.campo(login, "btnIniciar"));
        Sistema sistema = robot.esperarVentana(Sistema.class);
        robot.edt(() -> {
            sistema.setExtendedState(JFrame.MAXIMIZED_BOTH);
            sistema.setVisible(true);
            return null;
        });
        esperar(robot, () -> robot.edt(() -> sistema.isShowing() && sistema.getTasaActual() != null
                && sistema.getIvaPorcentajeActual() != null), "Sistema visible con tasa e IVA listos");
        return sistema;
    }

    /** Crea una cuenta pendiente en la mesa libre indicada (plato 0 del catalogo). */
    private static void crearCuentaPendiente(Sistema sistema, DiaE2ERobot robot, int mesa) throws Exception {
        JTabbedPane tabs = sistema.getJTabbedPane1();
        robot.seleccionarMesa(sistema, SALA, mesa, false);
        esperar(robot, () -> robot.edt(() -> tabs.getSelectedIndex() == 3), "Pestaña toma de pedidos abierta");
        JTable tblMenu = (JTable) robot.campo(sistema, "tblTemPlatos");
        esperar(robot, () -> robot.edt(() -> tblMenu.getRowCount() > 0), "Catálogo de platos cargado");
        robot.clicCelda(tblMenu, 0, 0);
        robot.clic((JButton) robot.campo(sistema, "btnGenerarPedido"));
        esperar(robot, () -> robot.edt(() -> tabs.getSelectedIndex() != 3), "Comanda enviada a cocina");
    }

    private static void abrirCuentaPendiente(Sistema sistema, DiaE2ERobot robot, int mesa) throws Exception {
        JTabbedPane tabs = sistema.getJTabbedPane1();
        robot.seleccionarMesa(sistema, SALA, mesa, true);
        esperar(robot, () -> robot.edt(() -> tabs.getSelectedIndex() == 4), "Pantalla de cuenta abierta");
    }

    // ── Episodios ───────────────────────────────────────────────────────────

    private static void episodioC1(Sistema sistema, DiaE2ERobot robot) throws Exception {
        fase = 2;
        paso("Atención de mesas y envío de comandas",
                "Bienvenido a la estación de caja. Así atiende una mesa y envía la comanda a cocina.");
        JTabbedPane tabs = sistema.getJTabbedPane1();
        paso("El mapa muestra el estado de las mesas",
                "Este es el mapa de mesas de la sala. Toque una mesa libre para atenderla.");
        robot.seleccionarMesa(sistema, SALA, 1, false);
        esperar(robot, () -> robot.edt(() -> tabs.getSelectedIndex() == 3), "Pestaña toma de pedidos abierta");
        JTable tblMenu = (JTable) robot.campo(sistema, "tblTemPlatos");
        esperar(robot, () -> robot.edt(() -> tblMenu.getRowCount() > 0), "Catálogo de platos cargado");
        paso("Catálogo de platos de la mesa",
                "La pantalla de toma muestra el catálogo. Pulse un plato para agregarlo a la cuenta.");
        robot.clicCelda(tblMenu, 0, 0);
        paso("Generar pedido envía la comanda a cocina",
                "Pulse Generar Pedido. La comanda sale en cocina y la cuenta queda abierta en la mesa.");
        robot.clic((JButton) robot.campo(sistema, "btnGenerarPedido"));
        esperar(robot, () -> robot.edt(() -> tabs.getSelectedIndex() != 3), "Comanda enviada a cocina");
        paso("La mesa queda ocupada con su cuenta",
                "La mesa queda ocupada. La cuenta acumulada se cobra cuando el cliente termina.");
        abrirCuentaPendiente(sistema, robot, 1);
        paso("Cuenta acumulada de la mesa",
                "Aquí ve el consumo acumulado. El cobro se abre desde esta pantalla.");
    }

    private static void episodioC2(Sistema sistema, DiaE2ERobot robot) throws Exception {
        fase = 2;
        paso("Cobro simple en dólares",
                "En este video usted cobra una cuenta completa con un solo método de pago.");
        paso("Primero se crea la cuenta en una mesa libre",
                "Abra una mesa libre, agregue un plato y genere el pedido a cocina.");
        crearCuentaPendiente(sistema, robot, 2);
        paso("La cuenta queda pendiente en la mesa",
                "La cuenta queda pendiente. Ahora ábrala desde el mapa de mesas.");
        abrirCuentaPendiente(sistema, robot, 2);
        paso("Pulse Cobrar para abrir el diálogo de cobro",
                "Pulse el botón Cobrar. El diálogo trae el efectivo en dólares precargado.");
        JButton btnCobrar = sistema.getBtnCobrarModalTab4();
        esperar(robot, () -> robot.edt(() -> btnCobrar != null && btnCobrar.isShowing() && btnCobrar.isEnabled()),
                "Botón Cobrar habilitado");
        robot.clic(btnCobrar);
        DialogoCobroPedido modal = esperarModal(robot);
        esperar(robot, () -> robot.edt(modal::isShowing), "Modal de cobro visible");
        paso("El modal muestra el total y el método precargado",
                "Revise el total. El método precargado cubre la cuenta completa.");
        paso("Confirme con ENTER",
                "Pulse ENTER para cobrar. La factura se emite con su correlativo y el IVA.");
        robot.tecla(KeyEvent.VK_ENTER);
        esperar(robot, () -> robot.edt(() -> !modal.isShowing()), "Modal cerrado tras el cobro");
        paso("Mesa liberada tras el cobro",
                "La mesa queda libre. Una factura cobrada nunca se borra: el historial la conserva.");
    }

    private static void episodioC3(Sistema sistema, DiaE2ERobot robot) throws Exception {
        fase = 2;
        paso("Pago mixto y desglose de impuestos",
                "En este video usted cobra combinando dólares y bolívares, y lee el desglose fiscal.");
        paso("Primero se crea la cuenta en una mesa libre",
                "Abra una mesa libre, agregue un plato y genere el pedido a cocina.");
        crearCuentaPendiente(sistema, robot, 3);
        abrirCuentaPendiente(sistema, robot, 3);
        paso("Abra el diálogo de cobro",
                "Pulse Cobrar. El diálogo muestra los totales en dólares y bolívares.");
        robot.clic(sistema.getBtnCobrarModalTab4());
        DialogoCobroPedido modal = esperarModal(robot);
        esperar(robot, () -> robot.edt(modal::isShowing), "Modal de cobro visible");
        paso("Lea el desglose antes de cobrar",
                "El desglose muestra el IVA y los montos exentos. Si el pago usa IGTF o Cashea, el sistema aplica su tasa y la muestra aquí.");
        JTextField txtMonto = buscarComponentePorNombre(modal, "txtCobroMonto", JTextField.class);
        if (txtMonto == null) throw new AssertionError("No se encontró txtCobroMonto");
        paso("Pago parcial en dólares",
                "Escriba un monto parcial y pulse Efectivo en dólares para cubrir esa parte.");
        robot.reemplazarTexto(txtMonto, "1.00");
        robot.clic(buscarBotonPorNombre(modal, "btnCobroEfectivoUsd"));
        paso("El resto se cubre en bolívares",
                "Pulse Pago Móvil. El sistema calcula el resto exacto en bolívares.");
        robot.clic(buscarBotonPorNombre(modal, "btnCobroPagoMovil"));
        JButton btnConfirmar = buscarBotonPorNombre(modal, "btnConfirmarCobro");
        esperar(robot, () -> robot.edt(btnConfirmar::isEnabled), "Botón confirmar habilitado tras pago mixto");
        paso("Los pagos suman el total exacto",
                "Compruebe que la suma de pagos cuadra con el total. Luego confirme el cobro.");
        robot.clic(btnConfirmar);
        esperar(robot, () -> robot.edt(() -> !modal.isShowing()), "Modal cerrado tras cobro mixto");
        paso("Factura mixta emitida",
                "La factura guarda ambos métodos. Los totales cuadran en el Cierre Z del día.");
    }

    private static void episodioC4(Sistema sistema, DiaE2ERobot robot) throws Exception {
        fase = 2;
        paso("Reimprimir y reenviar desde caja",
                "En este video usted recupera una comanda ya enviada, desde la estación de caja.");
        paso("Cambie a la vista de atención dividida",
                "Cambie el modo de atención a la vista dividida. Ahí vive el panel de comandas.");
        robot.seleccionarComboPorIndice(sistema.getCbModoAtencionGlobal(), 2);
        PanelAtencionMesasSplit split = sistema.getPanelSplitScreen();
        esperar(robot, () -> robot.edt(() -> "OPCION_C".equals(sistema.getModoAtencionActual())
                && split != null && split.isShowing()), "Vista dividida activa");
        paso("Seleccione una mesa libre de la vista dividida",
                "Pulse una mesa libre. El panel de la derecha muestra su catálogo.");
        JButton btnMesa = buscarBotonMesa(split, 1);
        if (btnMesa == null) throw new AssertionError("No se encontró el botón de la mesa 1 en la vista dividida");
        robot.clic(btnMesa);
        Thread.sleep(1200);
        JTable tblCatalogo = split.getTablaCatalogo();
        esperar(robot, () -> robot.edt(() -> tblCatalogo != null && tblCatalogo.getRowCount() >= 1),
                "Catálogo del panel dividido cargado");
        paso("Agregue un plato desde el panel dividido",
                "Pulse un plato del catálogo y agréguelo a la comanda de la mesa.");
        robot.clicCelda(tblCatalogo, 0, 1);
        JButton btnAgregar = buscarBotonPorTooltip(split, "Agregar plato seleccionado al pedido (Enter)");
        if (btnAgregar == null) throw new AssertionError("No se encontró el botón Agregar del panel dividido");
        robot.clic(btnAgregar);
        esperar(robot, () -> robot.edt(() -> split.getCantidadItemsEnCarrito() >= 1), "Ítem en el carrito del panel");
        paso("Enviar a Cocina despacha la comanda de la mesa",
                "Deje marcado Imprimir comanda y pulse Enviar a Cocina. La comanda queda registrada como marcha enviada.");
        javax.swing.JCheckBox chkImprimir = buscarCheckPorTexto(split, "Imprimir Comanda");
        if (chkImprimir == null) throw new AssertionError("No se encontró el checkbox Imprimir Comanda");
        for (int intento = 0; intento < 3 && !robot.edt(chkImprimir::isSelected); intento++) {
            robot.clic(chkImprimir);
            Thread.sleep(900);
        }
        if (!robot.edt(chkImprimir::isSelected)) {
            throw new AssertionError("Imprimir Comanda quedó desmarcado tras reintentos");
        }
        JButton btnRealizar = split.getBtnEnviarCocina();
        if (btnRealizar == null) throw new AssertionError("No se encontró Enviar a Cocina en el panel dividido");
        robot.clic(btnRealizar);
        aceptarAvisos(robot);
        Thread.sleep(1200);
        paso("Abra Comandas enviadas",
                "Pulse Comandas enviadas. El sistema lista las marchas ya despachadas de esa mesa.");
        JButton btnComandas = buscarBotonPorTexto(split, "Comandas enviadas");
        if (btnComandas == null) throw new AssertionError("No se encontró el botón Comandas enviadas");
        robot.clic(btnComandas);
        Thread.sleep(1500);
        esperarDialogoComandas(robot);
        paso("Reimprimir vuelve a sacar el mismo papel",
                "Seleccione la comanda y pulse Reimprimir. Solo sale papel: la cuenta no cambia.");
        robot.clic(buscarBotonPorNombre(esperarDialogoComandas(robot), "btnReimprimirComandaCaja"));
        aceptarAvisos(robot);
        cerrarVisoresEmergentes(robot);
        Thread.sleep(1200);
        paso("Reenviar crea una comanda nueva, una sola vez",
                "Abra Comandas enviadas otra vez y pulse Reenviar a cocina. Cocina recibe la comanda como marcha nueva.");
        robot.clic(btnComandas);
        Thread.sleep(1500);
        robot.clic(buscarBotonPorNombre(esperarDialogoComandas(robot), "btnReenviarComandaCaja"));
        aceptarAvisos(robot);
        cerrarVisoresEmergentes(robot);
        Thread.sleep(1200);
        paso("El segundo reenvío no duplica",
                "Abra Comandas enviadas una vez más e intente reenviar de nuevo. El sistema avisa que ya se reenvió.");
        robot.clic(btnComandas);
        Thread.sleep(1500);
        robot.clic(buscarBotonPorNombre(esperarDialogoComandas(robot), "btnReenviarComandaCaja"));
        aceptarAvisos(robot);
        cerrarVisoresEmergentes(robot);
        paso("Resumen anti-duplicado",
                "Reimprimir es papel. Reenviar es cocina otra vez, una sola vez por comanda.");
    }

    private static void episodioC5(Sistema sistema, DiaE2ERobot robot) throws Exception {
        fase = 2;
        paso("Las tres anulaciones",
                "Existen tres anulaciones distintas. No las confunda: cada una toca el dinero de forma diferente.");
        paso("Caso de esta demostración: cuenta sin pagar",
                "El cliente se fue sin pagar. La cuenta nunca se cobró: no hay dinero que devolver.");
        paso("Primero se crea la cuenta pendiente",
                "Abra una mesa libre, agregue un plato y genere el pedido.");
        crearCuentaPendiente(sistema, robot, 4);
        paso("Busque la cuenta en el historial",
                "Abra el Historial y localice la cuenta pendiente de esa mesa.");
        robot.irAHistorialPedidos(sistema);
        JTable tabla = sistema.getTablePedidos();
        esperar(robot, () -> robot.edt(() -> tabla.getRowCount() > 0), "Historial cargado");
        int idPedido = buscarPedidoPendienteMesa(robot, tabla, 4);
        robot.abrirPedidoEnHistorial(sistema, idPedido, 4);
        paso("Anular por fuga libera la mesa sin tocar caja",
                "Pulse Anular por Fuga. No hay pago registrado y la caja no se mueve.");
        robot.clic((Component) robot.campo(sistema, "btnAnularFuga"));
        paso("El motivo queda registrado",
                "Escriba el motivo. Queda en el historial para auditoría.");
        robot.llenarDialogoInput("Anular por Fuga / No Pagó", "Cliente se retiro sin pagar");
        robot.confirmarDialogo("Confirmar No-Pago (Fuga)");
        esperar(robot, () -> estadoPedido(robot, tabla, idPedido).equals("ANULADO"),
                "La cuenta figura anulada en el historial");
        paso("Mesa libre y cuenta anulada",
                "La mesa vuelve a libre. Recuerde: la anulación de factura ya cobrada es otra operación, con contra-asiento.");
    }

    private static void episodioC6(Sistema sistema, DiaE2ERobot robot) throws Exception {
        fase = 2;
        paso("Arqueo, Corte X y Cierre Z",
                "Al terminar la jornada, usted arquea la caja y cierra el día con el Cierre Z.");
        robot.irAHistorialPedidos(sistema);
        paso("Cuente el efectivo y compare con el esperado",
                "Cuente los billetes en dólares y bolívares. El sistema muestra el efectivo esperado por método.");
        JButton btnCierre = (JButton) robot.campo(sistema, "btnCierreTotal");
        esperar(robot, () -> btnCierre.isShowing() && btnCierre.getWidth() > 0 && btnCierre.getHeight() > 0,
                "Botón de Cierre Total visible");
        paso("El Cierre Total es el definitivo de la jornada",
                "El Cierre Parcial X solo imprime un corte. El Cierre Total Z cierra la jornada.");
        robot.clic(btnCierre);
        JDialog dialogo = robot.esperarDialogo("CORTE Z - CIERRE TOTAL");
        paso("Revise el arqueo antes de imprimir",
                "El diálogo muestra ventas, efectivo esperado, diferencia y el estado de conciliación.");
        Thread.sleep(1500);
        paso("Imprima el Cierre Z",
                "Pulse Imprimir Directo. El cierre queda registrado y es inmutable.");
        robot.clicarBotonEnDialogo("CORTE Z - CIERRE TOTAL", "Imprimir Directo");
        esperar(robot, () -> robot.edt(() -> sistema.getTitle() != null
                && sistema.getTitle().contains("Cierre CORTE Z - CIERRE TOTAL procesado")),
                "La aplicación confirma el Cierre Z procesado");
        paso("Cierre Z procesado",
                "Sin el permiso de cierre de caja, estos botones están deshabilitados. El Z cuadra el día completo.");
    }

    private static void episodioC7(Sistema sistema, DiaE2ERobot robot) throws Exception {
        fase = 2;
        paso("Consultar el historial del día",
                "En este video usted busca una factura del día cuando un cliente reclama.");
        paso("Abra la pestaña Historial Pedidos",
                "El historial lista las cuentas del día con su estado y su método de pago.");
        robot.irAHistorialPedidos(sistema);
        try {
            JButton btnHoy = (JButton) robot.campo(sistema, "btnFiltroHoy");
            robot.clic(btnHoy);
            Thread.sleep(1200);
        } catch (Exception ignorada) {
            // sin filtro Hoy en esta pantalla: se trabaja con las filas visibles
        }
        JTable tabla = sistema.getTablePedidos();
        esperar(robot, () -> robot.edt(() -> tabla.getRowCount() > 0), "Historial cargado");
        for (int r = 0; r < Math.min(5, tabla.getModel().getRowCount()); r++) {
            final int fila = r;
            System.out.println("HIST_FILA " + fila + ": " + robot.edt(() -> {
                StringBuilder sb = new StringBuilder();
                for (int c = 0; c < tabla.getModel().getColumnCount(); c++) {
                    sb.append('[').append(tabla.getModel().getColumnName(c)).append("]=")
                      .append(tabla.getModel().getValueAt(fila, c)).append(' ');
                }
                return sb.toString();
            }));
        }
        System.out.flush();
        paso("Seleccione la factura a revisar",
                "Pulse la fila de la factura. El sistema carga su cuenta en la pantalla de cobro.");
        int[] idYMesa = robot.edt(() -> {
            int colM = columna(robot, tabla, "N° Mesa", 3);
            for (int r = 0; r < tabla.getModel().getRowCount(); r++) {
                try {
                    int id = Integer.parseInt(String.valueOf(
                            tabla.getModel().getValueAt(r, 0)).trim());
                    String mesaTxt = String.valueOf(
                            tabla.getModel().getValueAt(r, colM)).trim().replaceAll("[^0-9]", "");
                    if (!mesaTxt.isEmpty()) return new int[] {id, Integer.parseInt(mesaTxt)};
                } catch (NumberFormatException ignorada) {
                    // fila sin id/mesa aprovechable: se prueba la siguiente
                }
            }
            throw new AssertionError("historial sin filas con id y mesa validos");
        });
        int idPedido = idYMesa[0];
        int mesa = idYMesa[1];
        robot.abrirPedidoEnHistorial(sistema, idPedido, mesa);
        paso("La factura se consulta, no se edita",
                "Aquí revisa totales y pagos. Un documento fiscal cobrado no se modifica desde el historial.");
    }

    // ── Utilidades ──────────────────────────────────────────────────────────

    private static void esperar(DiaE2ERobot robot, java.util.concurrent.Callable<Boolean> condicion,
            String mensaje) throws Exception {
        robot.esperar(() -> {
            try {
                return Boolean.TRUE.equals(condicion.call());
            } catch (Exception e) {
                return false;
            }
        }, mensaje);
    }

    private static DialogoCobroPedido esperarModal(DiaE2ERobot robot) throws Exception {
        return robot.esperarVentana(DialogoCobroPedido.class);
    }

    private static JDialog esperarDialogoComandas(DiaE2ERobot robot) throws Exception {
        // El diálogo de comandas se construye sin título propio estable:
        // se busca el JDialog visible que contiene el selector de comandas.
        long limite = System.currentTimeMillis() + 20_000;
        while (System.currentTimeMillis() < limite) {
            for (Window w : Window.getWindows()) {
                if (w instanceof JDialog jd && w.isShowing()
                        && buscarBotonPorNombre(jd, "btnReimprimirComandaCaja") != null) {
                    return jd;
                }
            }
            Thread.sleep(400);
        }
        throw new AssertionError("No abrió el diálogo de Comandas enviadas");
    }

    private static void cerrarVisoresEmergentes(DiaE2ERobot robot) throws Exception {
        robot.edt(() -> {
            for (Window w : Window.getWindows()) {
                if (w instanceof JFrame && w.isShowing() && !(w instanceof Vista.Sistema)) {
                    w.dispose();
                }
            }
            return null;
        });
    }

    private static void aceptarAvisos(DiaE2ERobot robot) throws Exception {
        for (int intento = 0; intento < 25; intento++) {
            boolean acepto = false;
            for (Window w : Window.getWindows()) {
                if (!(w instanceof JDialog jd) || !w.isShowing()) continue;
                for (String texto : new String[] {"Aceptar", "OK", "Entendido", "Cerrar"}) {
                    JButton b = buscarBotonPorTexto(jd, texto);
                    if (b != null && b.isShowing() && b.isEnabled()) {
                        robot.clic(b);
                        acepto = true;
                        break;
                    }
                }
                if (acepto) break;
            }
            if (!acepto) return;
            Thread.sleep(300);
        }
    }

    private static int buscarPedidoPendienteMesa(DiaE2ERobot robot, JTable tabla, int mesa) throws Exception {
        int colMesa = columna(robot, tabla, "N° Mesa", 3);
        int colEstado = columna(robot, tabla, "Estado", 6);
        return robot.edt(() -> {
            for (int r = 0; r < tabla.getModel().getRowCount(); r++) {
                String est = String.valueOf(tabla.getModel().getValueAt(r, colEstado)).trim();
                String m = String.valueOf(tabla.getModel().getValueAt(r, colMesa)).trim().replaceAll("[^0-9]", "");
                if ("PENDIENTE".equalsIgnoreCase(est) && String.valueOf(mesa).equals(m)) {
                    return Integer.parseInt(String.valueOf(tabla.getModel().getValueAt(r, 0)));
                }
            }
            throw new AssertionError("sin pedido PENDIENTE en mesa " + mesa);
        });
    }

    private static String estadoPedido(DiaE2ERobot robot, JTable tabla, int idPedido) throws Exception {
        int colEstado = columna(robot, tabla, "Estado", 6);
        return robot.edt(() -> {
            for (int r = 0; r < tabla.getModel().getRowCount(); r++) {
                if (String.valueOf(tabla.getModel().getValueAt(r, 0)).equals(String.valueOf(idPedido))) {
                    return String.valueOf(tabla.getModel().getValueAt(r, colEstado)).trim();
                }
            }
            return "";
        });
    }

    private static int columna(DiaE2ERobot robot, JTable tabla, String nombre, int porDefecto) throws Exception {
        // Indices del MODELO: los escaneos de filas leen getModel().getValueAt(...).
        return robot.edt(() -> {
            for (int c = 0; c < tabla.getModel().getColumnCount(); c++) {
                if (nombre.equalsIgnoreCase(String.valueOf(tabla.getModel().getColumnName(c)).trim())) return c;
            }
            return porDefecto;
        });
    }

    private static JButton buscarBotonMesa(Component raiz, int numMesa) {
        List<JButton> lista = new ArrayList<>();
        recolectar(raiz, lista);
        for (JButton b : lista) {
            Object prop = b.getClientProperty("numMesa");
            if (prop != null && String.valueOf(numMesa).equals(String.valueOf(prop).trim())) return b;
        }
        return null;
    }

    private static void recolectar(Component c, List<JButton> lista) {
        if (c instanceof JButton b) lista.add(b);
        if (c instanceof Container cont) {
            for (Component hijo : cont.getComponents()) recolectar(hijo, lista);
        }
    }

    private static javax.swing.JCheckBox buscarCheckPorTexto(Container raiz, String texto) {
        for (Component comp : raiz.getComponents()) {
            if (comp instanceof javax.swing.JCheckBox chk && chk.getText() != null
                    && chk.getText().contains(texto)) return chk;
            if (comp instanceof Container cont) {
                javax.swing.JCheckBox encontrado = buscarCheckPorTexto(cont, texto);
                if (encontrado != null) return encontrado;
            }
        }
        return null;
    }

    private static JButton buscarBotonPorTooltip(Container raiz, String tooltip) {
        List<JButton> lista = new ArrayList<>();
        recolectar(raiz, lista);
        for (JButton b : lista) {
            if (tooltip.equals(b.getToolTipText())) return b;
        }
        return null;
    }

    private static JButton buscarBotonPorTexto(Container raiz, String texto) {
        List<JButton> lista = new ArrayList<>();
        recolectar(raiz, lista);
        for (JButton b : lista) {
            if (b.getText() != null && b.getText().contains(texto)) return b;
        }
        return null;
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
}
