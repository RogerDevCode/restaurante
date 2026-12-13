package Vista;

import java.awt.Component;
import java.awt.Window;
import java.awt.event.KeyEvent;
import java.nio.file.Path;
import java.util.List;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.table.DefaultTableModel;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

/**
 * Suite E2E Virtual exhaustiva para verificar todas las combinaciones que el operador
 * puede realizar al anular o depurar facturas, cuentas y tickets (Xvfb :99).
 *
 * Cobertura combinatoria probada mediante Robot UI real:
 * 1. Atajo global F8 y manejo defensivo de entradas erróneas (texto, números negativos, inexistentes).
 * 2. Cierre y cancelación limpia con tecla ESC sin efectos colaterales.
 * 3. Anulación de Factura Cobrada (FINALIZADO) mediante diálogo asistido F8 con reversión y motivo.
 * 4. Verificación de cambio de estado a ANULADO en la tabla de historial en tiempo real.
 * 5. Idempotencia y blindaje: intento de re-anulación de factura ya anulada (bloqueado por UI).
 * 6. Anulación de Cuenta de Mesa / Pedido Pendiente (Fuga / No pagó) liberando el estado sin tocar caja.
 * 7. Depuración asistida en lote de cuentas pendientes por fecha (btnDepurarPendientesFecha).
 */
public class AnulacionFacturasCombinatoriaE2EVirtual {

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

            System.out.println("== [Anulación E2E] Paso 1: Login interactivo ==");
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

            System.out.println("== [Anulación E2E] Paso 2: Maximizar ventana Sistema ==");
            Sistema sistema = robot.esperarVentana(Sistema.class);
            robot.edt(() -> {
                sistema.setExtendedState(JFrame.MAXIMIZED_BOTH);
                sistema.setVisible(true);
                return null;
            });
            robot.esperar(() -> sistema.isShowing() && sistema.getBtnVentas().isShowing(),
                    "Ventana Sistema autenticada y botón Historial visible");

            // =========================================================================
            // FASE 1: Atajo F8 y Validación Defensiva de Entradas Erróneas
            // =========================================================================
            System.out.println("== [Anulación E2E] Fase 1: Atajo F8 y validación defensiva en DialogoAnulacionAsistida ==");
            robot.tecla(KeyEvent.VK_F8);
            DialogoAnulacionAsistida diagAsistido = robot.esperarVentana(DialogoAnulacionAsistida.class);

            JTextField txtIdDoc = (JTextField) robot.campo(diagAsistido, "txtIdDocumento");
            JButton btnConfirmar = (JButton) robot.campo(diagAsistido, "btnConfirmarAnular");

            // Caso A: Ingreso de texto no numérico
            robot.reemplazarTexto(txtIdDoc, "ABC");
            Thread.sleep(250);
            robot.esperar(() -> !btnConfirmar.isEnabled(), "Texto 'ABC' debe mantener deshabilitado el botón anular");
            System.out.println("OK   Validación defensiva con texto no numérico");

            // Caso B: Ingreso de número negativo
            robot.reemplazarTexto(txtIdDoc, "-5");
            Thread.sleep(250);
            robot.esperar(() -> !btnConfirmar.isEnabled(), "Número negativo '-5' debe mantener deshabilitado el botón anular");
            System.out.println("OK   Validación defensiva con número negativo");

            // Caso C: Documento inexistente
            robot.reemplazarTexto(txtIdDoc, "999999");
            Thread.sleep(250);
            robot.esperar(() -> !btnConfirmar.isEnabled(), "Documento #999999 inexistente mantiene deshabilitado el botón");
            System.out.println("OK   Validación defensiva con documento inexistente");

            // Caso D: Cancelación con tecla ESC
            robot.tecla(KeyEvent.VK_ESCAPE);
            robot.esperar(() -> !diagAsistido.isShowing(), "Tecla ESC debe cerrar limpiamente el diálogo asistido");
            System.out.println("OK   Cierre limpio con tecla ESC verificado");

            // =========================================================================
            // FASE 2: Crear un Pedido Rápido, Cobrarlo (FINALIZADO) y Anularlo vía F8
            // =========================================================================
            System.out.println("== [Anulación E2E] Fase 2: Crear factura cobrada (FINALIZADO) y anularla con reversión ==");
            Component btnPedidoRapido = (Component) robot.campo(sistema, "btnPedidoRapido");
            robot.clic(btnPedidoRapido);
            JTabbedPane tabs = sistema.getJTabbedPane1();
            robot.esperar(() -> tabs.getSelectedIndex() == 3, "Pestaña 3 (Toma de Pedidos) activa");

            robot.seleccionarPlato(sistema, SeedBaseE2EVirtual.PLATO_BASE);

            JButton btnGenerar = (JButton) robot.campo(sistema, "btnGenerarPedido");
            robot.clic(btnGenerar);
            robot.esperar(() -> tabs.getSelectedIndex() == 4, "Pestaña 4 (Caja) abierta para finalizar pedido");

            // Cobro exacto en efectivo
            // Capturar el ID del pedido en caja antes de finalizar el cobro
            JTextField txtIdEnCaja = (JTextField) robot.campo(sistema, "txtIdPedido");
            robot.esperar(() -> !txtIdEnCaja.getText().trim().isEmpty(), "ID de pedido asignado en caja");
            int idFacturaCobrada = robot.edt(() -> Integer.parseInt(txtIdEnCaja.getText().trim()));
            System.out.println("-> Factura generada para cobro: #" + idFacturaCobrada);

            JButton btnFinalizarCobro = (JButton) sistema.getBtnFinalizar();
            robot.esperar(btnFinalizarCobro::isEnabled, "Botón Finalizar cobro habilitado con monto cubierto");
            robot.clic(btnFinalizarCobro);

            // Finalizar abre el modal fiscal; el método precargado cubre la
            // cuenta y ENTER confirma el cobro.
            DialogoCobroPedido modalCobro = robot.esperarVentana(DialogoCobroPedido.class);
            robot.esperar(modalCobro::isShowing, "Modal de cobro visible");
            robot.tecla(KeyEvent.VK_ENTER);
            robot.esperar(() -> !modalCobro.isShowing(), "Modal de cobro cerrado tras ENTER");

            // Tras finalizar el cobro, la pantalla regresa
            robot.esperar(() -> tabs.getSelectedIndex() != 4, "Cobro completado y pantalla de caja cerrada");
            System.out.println("OK   Factura cobrada exitosamente (FINALIZADO)");

            // Navegar a Historial de Pedidos
            robot.irAHistorialPedidos(sistema);
            JTable tblHistorial = sistema.getTablePedidos();
            robot.esperar(() -> tblHistorial.getRowCount() > 0, "Historial de pedidos poblado");

            // Abrir diálogo de anulación rápida con F8
            robot.tecla(KeyEvent.VK_F8);
            DialogoAnulacionAsistida diagCobrado = robot.esperarVentana(DialogoAnulacionAsistida.class);
            JTextField txtIdDocCobrado = (JTextField) robot.campo(diagCobrado, "txtIdDocumento");
            JTextField txtMotivoCobrado = (JTextField) robot.campo(diagCobrado, "txtMotivo");
            JButton btnAnularCobrado = (JButton) robot.campo(diagCobrado, "btnConfirmarAnular");

            robot.reemplazarTexto(txtIdDocCobrado, String.valueOf(idFacturaCobrada));
            Thread.sleep(250);
            robot.esperar(btnAnularCobrado::isEnabled, "Botón Anular habilitado para factura #" + idFacturaCobrada);

            // Asignar motivo formal
            robot.reemplazarTexto(txtMotivoCobrado, "Anulación E2E de Factura Cobrada");
            robot.clic(btnAnularCobrado);

            // Confirmar diálogos modales de confirmación y éxito
            robot.confirmarDialogo("Confirmar Anulación");
            robot.confirmarDialogo("Anulación Exitosa");

            // Verificar que el diálogo asistido se cerró
            robot.esperar(() -> !diagCobrado.isShowing(), "Diálogo asistido cerrado tras anular factura");

            // Verificar en la tabla de historial que ahora figura como ANULADO
            robot.esperar(() -> {
                DefaultTableModel mod = (DefaultTableModel) tblHistorial.getModel();
                for (int m = 0; m < mod.getRowCount(); m++) {
                    Object idVal = mod.getValueAt(m, 0);
                    Object estVal = mod.getValueAt(m, 6);
                    String idLimpio = idVal != null ? String.valueOf(idVal).replaceAll("[^0-9]", "") : "";
                    String estStr = estVal != null ? estVal.toString().trim() : "";
                    if (String.valueOf(idFacturaCobrada).equals(idLimpio)) {
                        System.out.println("  [HISTORIAL MODELO] Pedido #" + idVal + " estado=" + estStr);
                        return estStr.toUpperCase(java.util.Locale.ROOT).contains("ANUL");
                    }
                }
                return false;
            }, "Factura #" + idFacturaCobrada + " debe figurar como ANULADO en el historial");
            System.out.println("OK   Factura #" + idFacturaCobrada + " anulada y verificada como ANULADO en tabla");

            // =========================================================================
            // FASE 3: Idempotencia: Intento de Re-anulación Bloqueado
            // =========================================================================
            System.out.println("== [Anulación E2E] Fase 3: Idempotencia: intento de re-anular factura ya anulada ==");
            robot.clic(sistema.getBtnAnularPedido());
            DialogoAnulacionAsistida diagReanular = robot.esperarVentana(DialogoAnulacionAsistida.class);
            JTextField txtIdReanular = (JTextField) robot.campo(diagReanular, "txtIdDocumento");
            JButton btnAnularReanular = (JButton) robot.campo(diagReanular, "btnConfirmarAnular");

            robot.reemplazarTexto(txtIdReanular, String.valueOf(idFacturaCobrada));
            Thread.sleep(250);
            robot.esperar(() -> !btnAnularReanular.isEnabled(), "Factura ya anulada DEBE deshabilitar el botón de anular");
            robot.tecla(KeyEvent.VK_ESCAPE);
            robot.esperar(() -> !diagReanular.isShowing(), "Diálogo cerrado tras probar idempotencia");
            System.out.println("OK   Idempotencia verificada: el sistema bloquea re-anular factura ya anulada");

            // =========================================================================
            // FASE 4: Anulación de Pedido Pendiente (Fuga / No pagó)
            // =========================================================================
            System.out.println("== [Anulación E2E] Fase 4: Anulación de cuenta PENDIENTE ==");
            // Xvfb sin WM: el primer clic real tras el Historial no siempre
            // dispara la acción; doClick ejercita el mismo handler.
            robot.edt(() -> { ((javax.swing.JButton) btnPedidoRapido).doClick(); return null; });
            robot.esperar(() -> tabs.getSelectedIndex() == 3, "Pestaña 3 activa");
            robot.seleccionarPlato(sistema, SeedBaseE2EVirtual.PLATO_BASE);

            // Enviar a comanda o generar para dejarlo en PENDIENTE
            robot.clic(btnGenerar);
            robot.esperar(() -> tabs.getSelectedIndex() == 4, "Caja abierta");

            // En vez de cobrarlo, cancelarlo por fuga desde la pantalla de cobro
            JButton btnAnularFuga = (JButton) robot.campo(sistema, "btnAnularFuga");
            robot.clic(btnAnularFuga);
            robot.llenarDialogoInput("Anular por Fuga / No Pagó", "Retiro del cliente sin pagar E2E");
            robot.confirmarDialogo("Confirmar No-Pago (Fuga)");

            robot.esperar(() -> tabs.getSelectedIndex() != 4, "Pantalla de cobro cerrada tras anular por fuga");
            System.out.println("OK   Cuenta pendiente anulada por fuga exitosamente");

            // =========================================================================
            // FASE 5: Depuración de Cuentas Pendientes por Fecha
            // =========================================================================
            System.out.println("== [Anulación E2E] Fase 5: Depuración de cuentas pendientes por fecha ==");
            // Xvfb sin WM: el primer clic real tras el Historial no siempre
            // dispara la acción; doClick ejercita el mismo handler.
            robot.edt(() -> { ((javax.swing.JButton) btnPedidoRapido).doClick(); return null; });
            robot.esperar(() -> tabs.getSelectedIndex() == 3, "Pestaña 3 activa");
            robot.seleccionarPlato(sistema, SeedBaseE2EVirtual.PLATO_BASE);
            robot.clic(btnGenerar);
            robot.esperar(() -> tabs.getSelectedIndex() == 4, "Caja abierta con pedido pendiente");

            robot.irAHistorialPedidos(sistema);
            JButton btnDepurar = sistema.getBtnDepurarPendientesFecha();
            robot.esperar(() -> btnDepurar.isShowing() && btnDepurar.isEnabled(), "Botón Depurar Fecha visible");
            robot.clic(btnDepurar);

            robot.confirmarDialogo("Depurar Cuentas Pendientes");
            robot.llenarDialogoInput("Depuración de Cuentas", "Limpieza de prueba E2E automatizada");
            robot.confirmarDialogo("Depuración Completada");
            System.out.println("OK   Depuración asistida por fecha ejecutada con éxito");

            System.out.println("=================================================================");
            System.out.println("🎉 E2E_ANULACION_COMBINATORIA_OK: Todas las combinaciones pasaron con éxito!");
            System.out.println("=================================================================");

        } catch (Throwable error) {
            fallo = error;
        } finally {
            try {
                SwingUtilities.invokeAndWait(() -> {
                    for (Window w : Window.getWindows()) {
                        w.dispose();
                    }
                });
            } catch (Throwable errorLimpieza) {
                if (fallo == null) fallo = errorLimpieza;
                else fallo.addSuppressed(errorLimpieza);
            }
        }

        if (fallo != null) {
            System.err.println("E2E_ANULACION_COMBINATORIA_FALLO: " + fallo.getMessage());
            fallo.printStackTrace(System.err);
            System.exit(1);
        }

        System.exit(0);
    }
}
