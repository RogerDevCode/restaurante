package Vista;

import java.awt.Component;
import java.awt.Window;
import java.nio.file.Path;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

/** Verifica el cobro CASHEA desde la UI real en una BD E2E desechable. */
public final class CasheaMetodoPagoE2EVirtual {

    private static int fase;

    private CasheaMetodoPagoE2EVirtual() {}

    public static void main(String[] args) throws Exception {
        DiaE2EFixture.exigirBdAislada();
        if (!"SI".equals(System.getProperty("e2e.permitir"))) {
            throw new IllegalStateException("Ejecute esta clase con e2e_dia_completo_virtual.sh.");
        }
        Path dirE2E = Path.of(System.getenv().getOrDefault("E2E_WORKDIR", System.getProperty("java.io.tmpdir")));
        System.setProperty("user.home", dirE2E.toString());
        System.setProperty("modo.automatizado", "true");
        System.setProperty("PDF_FACTURAS_DIR", dirE2E.resolve("facturas").toString());

        Throwable fallo = null;
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            ejecutar(new DiaE2ERobot());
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
            System.err.println("CASHEA_E2E_FALLO(fase=" + fase + "): " + fallo.getMessage());
            fallo.printStackTrace(System.err);
            System.exit(1);
            throw new AssertionError("Falló la fase E2E " + fase, fallo);
        }
        System.out.println("CASHEA_E2E_OK");
        System.exit(0);
    }

    private static void ejecutar(DiaE2ERobot robot) throws Exception {
        fase = 1;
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
                "sistema visible después del acceso");

        fase = 2;
        seleccionarMesaDesdeMapa(sistema, robot, 1, false);
        JTable menu = (JTable) robot.campo(sistema, "tblTemPlatos");
        JTextField buscar = (JTextField) robot.campo(sistema, "txtBuscarPlato");
        robot.reemplazarTexto(buscar, SeedBaseE2EVirtual.PLATO_BASE);
        robot.esperar(() -> {
            for (int fila = 0; fila < menu.getRowCount(); fila++) {
                Object nombre = menu.getModel().getValueAt(menu.convertRowIndexToModel(fila), 1);
                if (nombre != null && nombre.toString().contains(SeedBaseE2EVirtual.PLATO_BASE)) return true;
            }
            return false;
        }, "plato base visible en el menú");
        int filaPlato = robot.edt(() -> {
            for (int fila = 0; fila < menu.getRowCount(); fila++) {
                Object nombre = menu.getModel().getValueAt(menu.convertRowIndexToModel(fila), 1);
                if (nombre != null && nombre.toString().contains(SeedBaseE2EVirtual.PLATO_BASE)) return fila;
            }
            return -1;
        });
        if (filaPlato < 0) throw new AssertionError("No aparece el plato base en el menú.");
        robot.clicCelda(menu, filaPlato, 0);
        JTable carrito = (JTable) robot.campo(sistema, "tableMenu");
        robot.esperar(() -> carrito.getRowCount() > 0, "plato agregado a la cuenta");
        robot.clic((Component) robot.campo(sistema, "btnGenerarPedido"));
        robot.esperar(() -> sistema.getJTabbedPane1().getSelectedIndex() != 3,
                "pedido enviado desde la pantalla de toma");

        JTextField campoIdPedido = (JTextField) robot.campo(sistema, "txtIdPedido");
        seleccionarMesaDesdeMapa(sistema, robot, 1, true);
        robot.esperar(() -> sistema.getJTabbedPane1().getSelectedIndex() == 4,
                "cuenta abierta para la mesa ocupada");
        String idPedido = robot.edt(() -> campoIdPedido.getText().trim());
        if (idPedido.isBlank()) throw new AssertionError("La cuenta no muestra el número del pedido.");

        fase = 3;
        JButton abrirCobro = sistema.getBtnFinalizar();
        robot.esperar(() -> abrirCobro != null && abrirCobro.isShowing() && abrirCobro.isEnabled(),
                "botón de cobro visible");
        robot.clic(abrirCobro);
        DialogoCobroPedido modal = robot.esperarVentana(DialogoCobroPedido.class);
        JButton btnCashea = buscarBoton(modal, "btnCobroCashea");
        if (btnCashea == null) throw new AssertionError("No aparece la opción CASHEA en el cobro.");
        robot.clic(btnCashea);
        JButton confirmar = buscarBoton(modal, "btnConfirmarCobro");
        robot.esperar(() -> confirmar != null && confirmar.isEnabled(), "confirmación de cobro habilitada");
        robot.clic(confirmar);
        robot.esperar(() -> !modal.isShowing(), "cobro CASHEA completado");

        fase = 4;
        robot.abrirPedidoEnHistorial(sistema, Integer.parseInt(idPedido), 1);
        JTable pagos = sistema.getTablaPagosFac();
        robot.esperar(() -> pagos.getRowCount() == 1, "pago visible al volver a abrir la factura");
        String firma = robot.edt(() -> String.valueOf(pagos.getValueAt(0, 0)) + "|"
                + String.valueOf(pagos.getValueAt(0, 1)));
        if (!"CASHEA|VES".equals(firma)) {
            throw new AssertionError("La factura no muestra CASHEA en VES: " + firma);
        }
    }

    private static JButton buscarBoton(java.awt.Container contenedor, String nombre) {
        for (Component componente : contenedor.getComponents()) {
            if (componente instanceof JButton boton && nombre.equals(boton.getName())) return boton;
            if (componente instanceof java.awt.Container hijo) {
                JButton boton = buscarBoton(hijo, nombre);
                if (boton != null) return boton;
            }
        }
        return null;
    }

    private static void seleccionarMesaDesdeMapa(Sistema sistema, DiaE2ERobot robot,
            int numeroMesa, boolean ocupada) throws Exception {
        robot.clic(sistema.getBtnAtencionDirecta());
        javax.swing.JTabbedPane tabs = sistema.getJTabbedPane1();
        int indiceMapa = tabs.indexOfTab("Mesas");
        robot.esperar(() -> tabs.getSelectedIndex() == indiceMapa, "mapa de mesas visible");

        java.awt.Container barraSalas = (java.awt.Container) robot.campo(sistema, "panelTabsSalasDirecto");
        JButton botonSala = robot.edt(() -> buscarBotonQueEmpiezaCon(barraSalas,
                SeedBaseE2EVirtual.NOMBRE_SALA + " ("));
        if (botonSala == null) throw new AssertionError("La sala principal no aparece en el mapa.");
        robot.clic(botonSala);

        robot.esperar(() -> buscarBotonMesa(sistema, numeroMesa, ocupada) != null,
                "mesa " + numeroMesa + " visible en el mapa");
        JButton botonMesa = robot.edt(() -> buscarBotonMesa(sistema, numeroMesa, ocupada));
        robot.clic(botonMesa);
        int indiceDestino = ocupada ? 4 : 3;
        robot.esperar(() -> tabs.getSelectedIndex() == indiceDestino,
                ocupada ? "cuenta abierta para la mesa ocupada" : "pedido abierto para la mesa libre");
    }

    private static JButton buscarBotonQueEmpiezaCon(java.awt.Container contenedor, String prefijo) {
        for (Component componente : contenedor.getComponents()) {
            if (componente instanceof JButton boton && boton.getText() != null
                    && boton.getText().startsWith(prefijo) && boton.isShowing()) return boton;
            if (componente instanceof java.awt.Container hijo) {
                JButton boton = buscarBotonQueEmpiezaCon(hijo, prefijo);
                if (boton != null) return boton;
            }
        }
        return null;
    }

    private static JButton buscarBotonMesa(java.awt.Container contenedor, int numeroMesa, boolean ocupada) {
        for (Component componente : contenedor.getComponents()) {
            if (componente instanceof JButton boton && boton.isShowing()) {
                String texto = boton.getText();
                String ayuda = boton.getToolTipText();
                boolean numeroVisible = texto != null && texto.contains("MESA " + numeroMesa);
                boolean mesaLibre = ayuda != null && ayuda.contains("Mesa " + numeroMesa + " (")
                        && ayuda.contains("Disponible");
                if (numeroVisible && (ocupada || mesaLibre)) return boton;
            }
            if (componente instanceof java.awt.Container hijo) {
                JButton boton = buscarBotonMesa(hijo, numeroMesa, ocupada);
                if (boton != null) return boton;
            }
        }
        return null;
    }
}
