package Vista;

import java.awt.Component;
import java.awt.Window;
import java.awt.event.KeyEvent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

/**
 * E2E Fase 6 sobre backend separado: el cliente Swing corre en modo remoto
 * ({@code RESTAURANTE_API_URL}) contra un proceso Javalin independiente sobre
 * MySQL efímero. Todo el flujo se opera con mouse/teclado virtuales en Xvfb :99:
 * <ol>
 *   <li>Login remoto y verificación de que el cliente opera contra la API.</li>
 *   <li>Dos cuentas rápidas cobradas por el modal (factura fiscal en el backend).</li>
 *   <li>Una factura anulada por F8 con nota de crédito remota e idempotente.</li>
 *   <li>Cierre Z emitido por el backend y PDF local generado desde el snapshot remoto.</li>
 * </ol>
 * Prohibido preparar o verificar estado con DAOs, servicios o SQL: solo UI.
 */
public class Fase6RemotaE2EVirtual {

    private static int fase = 0;

    public static void main(String[] args) throws Exception {
        if (!"SI".equals(System.getProperty("e2e.permitir"))) {
            System.err.println("E2E requiere autorización: relanza con -De2e.permitir=SI");
            System.exit(2);
        }
        if (!com.restaurante.swing.cliente.EnsambladorLoginSwing.hayApiConfiguradaEnEntorno()) {
            System.err.println("E2E Fase 6 requiere RESTAURANTE_API_URL apuntando al backend separado.");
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
                    for (Window ventana : Window.getWindows()) ventana.dispose();
                });
            } catch (Throwable errorLimpieza) {
                if (fallo == null) fallo = errorLimpieza;
                else fallo.addSuppressed(errorLimpieza);
            }
        }

        if (fallo != null) {
            System.err.println("FASE6_REMOTA_E2E_FALLO(fase=" + fase + "): " + fallo.getMessage());
            fallo.printStackTrace(System.err);
            System.exit(1);
        }
        System.out.println("FASE6_REMOTA_E2E_OK");
        System.exit(0);
    }

    private static void ejecutar(DiaE2ERobot robot) throws Exception {
        fase = 1;
        System.out.println("== [F6 remota] Fase 1: login contra el backend separado ==");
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
                "Sistema autenticado y visible");
        exigir(robot.edt(sistema::esModoRemoto), "el cliente confirma que opera contra la API remota");
        System.out.println("OK   login remoto y sesión Bearer activa");

        fase = 2;
        System.out.println("== [F6 remota] Fase 2: dos facturas cobradas por el backend ==");
        int facturaViva = crearYcobrarPedidoRapido(robot, sistema, 1);
        int facturaAnulada = crearYcobrarPedidoRapido(robot, sistema, 2);
        exigir(facturaViva != facturaAnulada, "cada cobro remoto generó un pedido distinto");
        System.out.println("OK   facturas remotas #" + facturaViva + " y #" + facturaAnulada + " registradas");

        fase = 3;
        System.out.println("== [F6 remota] Fase 3: historial refleja las facturas FINALIZADO ==");
        robot.irAHistorialPedidos(sistema);
        JTable historial = sistema.getTablePedidos();
        robot.esperar(() -> estadoDe(historial, facturaViva).contains("FINALIZADO")
                        && estadoDe(historial, facturaAnulada).contains("FINALIZADO"),
                "el historial muestra ambas facturas como FINALIZADO");
        System.out.println("OK   historial concilia las facturas del backend");

        fase = 4;
        System.out.println("== [F6 remota] Fase 4: anulación fiscal remota por F8 ==");
        robot.tecla(KeyEvent.VK_F8);
        DialogoAnulacionAsistida dialogo = robot.esperarVentana(DialogoAnulacionAsistida.class);
        JTextField txtId = (JTextField) robot.campo(dialogo, "txtIdDocumento");
        JTextField txtMotivo = (JTextField) robot.campo(dialogo, "txtMotivo");
        JButton btnAnular = (JButton) robot.campo(dialogo, "btnConfirmarAnular");
        robot.reemplazarTexto(txtId, String.valueOf(facturaAnulada));
        robot.esperar(btnAnular::isEnabled, "factura remota habilitada para anulación");
        robot.reemplazarTexto(txtMotivo, "Anulación remota Fase 6 E2E");
        robot.clic(btnAnular);
        robot.confirmarDialogo("Confirmar Anulación");
        robot.confirmarDialogo("Anulación Exitosa");
        robot.esperar(() -> !dialogo.isShowing(), "diálogo de anulación cerrado tras la nota de crédito remota");
        robot.esperar(() -> estadoDe(historial, facturaAnulada).contains("ANUL"),
                "la factura anulada figura como ANULADO en el historial");
        System.out.println("OK   anulación fiscal remota con nota de crédito");

        fase = 5;
        System.out.println("== [F6 remota] Fase 5: Cierre Z emitido por el backend ==");
        JButton btnCierre = (JButton) robot.campo(sistema, "btnCierreTotal");
        robot.esperar(() -> btnCierre.isShowing() && btnCierre.isEnabled(), "botón Cierre Total habilitado");
        robot.clic(btnCierre);
        robot.clicarBotonEnDialogo("CORTE Z - CIERRE TOTAL", "Imprimir Directo");
        robot.esperar(() -> sistema.getTitle() != null
                        && sistema.getTitle().contains("Cierre CORTE Z - CIERRE TOTAL procesado"),
                "la banda confirma el Cierre Z remoto procesado");
        System.out.println("OK   Cierre Z remoto procesado");

        fase = 6;
        System.out.println("== [F6 remota] Fase 6: PDFs fiscales locales desde el snapshot remoto ==");
        Path facturas = Path.of(System.getProperty("PDF_FACTURAS_DIR"));
        long facturasPdf = contarPdf(facturas, "factura");
        long notasPdf = contarPdf(facturas, "nota");
        exigir(facturasPdf >= 2, "se generaron al menos dos facturas PDF locales");
        exigir(notasPdf >= 1, "se generó la nota de crédito PDF local");
        exigir(contarPdf(facturas, "cierre") >= 1, "se generó el PDF local del Cierre Z");
        System.out.println("OK   PDFs fiscales locales verificados en " + facturas);
    }

    private static int crearYcobrarPedidoRapido(DiaE2ERobot robot, Sistema sistema, int numero) throws Exception {
        Component btnPedidoRapido = (Component) robot.campo(sistema, "btnPedidoRapido");
        robot.clic(btnPedidoRapido);
        JTabbedPane tabs = sistema.getJTabbedPane1();
        robot.esperar(() -> tabs.getSelectedIndex() == 3, "pestaña de toma de pedidos para el cobro " + numero);
        robot.seleccionarPlato(sistema, SeedBaseE2EVirtual.PLATO_BASE);

        JButton btnGenerar = (JButton) robot.campo(sistema, "btnGenerarPedido");
        robot.clic(btnGenerar);
        robot.esperar(() -> tabs.getSelectedIndex() == 4, "caja abierta para el cobro " + numero);

        JTextField txtId = (JTextField) robot.campo(sistema, "txtIdPedido");
        robot.esperar(() -> !txtId.getText().trim().isEmpty(), "pedido remoto con identificador asignado");
        int id = robot.edt(() -> Integer.parseInt(txtId.getText().trim()));

        JButton btnCobrar = sistema.getBtnFinalizar();
        robot.esperar(() -> btnCobrar != null && btnCobrar.isShowing() && btnCobrar.isEnabled(),
                "botón de cobro modal habilitado");
        robot.clic(btnCobrar);
        DialogoCobroPedido modal = robot.esperarVentana(DialogoCobroPedido.class);
        robot.esperar(modal::isShowing, "modal de cobro visible para el pedido #" + id);
        // El dialogo abre en MULTIMETODO por defecto (f7d0192); el cobro rapido
        // con ENTER es de la pantalla CLASICO. Se selecciona con el selector A/B/C.
        if (!"CLASICO".equals(modal.getModoCobroActual())) {
            java.util.List<JButton> botones = new java.util.ArrayList<>();
            DiaE2ERobot.recolectarComponentes(modal, JButton.class, botones);
            JButton btnClasico = botones.stream()
                    .filter(b -> "btnModoCobroA".equals(b.getName())).findFirst().orElse(null);
            if (btnClasico != null) {
                robot.clic(btnClasico);
                robot.esperar(() -> "CLASICO".equals(modal.getModoCobroActual()),
                        "pantalla CLASICO seleccionada en el modal remoto");
            }
        }
        robot.tecla(KeyEvent.VK_ENTER);
        robot.esperar(() -> !modal.isShowing(), "modal cerrado tras el cobro remoto #" + id);
        robot.confirmarDialogo("Cobro confirmado");
        return id;
    }

    private static String estadoDe(JTable tabla, int idPedido) {
        for (int fila = 0; fila < tabla.getRowCount(); fila++) {
            int modelo = tabla.convertRowIndexToModel(fila);
            Object id = tabla.getModel().getValueAt(modelo, 0);
            String limpio = id == null ? "" : String.valueOf(id).replaceAll("[^0-9]", "");
            if (String.valueOf(idPedido).equals(limpio)) {
                Object estado = tabla.getModel().getValueAt(modelo, 6);
                return estado == null ? "" : estado.toString().trim().toUpperCase(java.util.Locale.ROOT);
            }
        }
        return "";
    }

    private static long contarPdf(Path directorio, String prefijo) throws Exception {
        if (!Files.isDirectory(directorio)) return 0;
        try (Stream<Path> archivos = Files.walk(directorio)) {
            return archivos.filter(Files::isRegularFile)
                    .map(ruta -> ruta.getFileName().toString().toLowerCase(java.util.Locale.ROOT))
                    .filter(nombre -> nombre.endsWith(".pdf") && nombre.contains(prefijo))
                    .count();
        }
    }

    private static void exigir(boolean condicion, String mensaje) {
        if (!condicion) throw new AssertionError(mensaje);
    }
}
