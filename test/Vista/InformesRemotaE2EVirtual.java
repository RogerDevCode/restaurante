package Vista;

import java.awt.Component;
import java.awt.Window;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JTabbedPane;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

/**
 * E2E de informes gerenciales sobre backend separado: login remoto (admin),
 * pestaña Dashboard → Informes, descarga CSV de Ventas (Hoy) por el
 * JFileChooser real y verificación del archivo en disco. Solo UI, sin DAO/SQL.
 */
public class InformesRemotaE2EVirtual {

    private static int fase = 0;

    public static void main(String[] args) throws Exception {
        if (!"SI".equals(System.getProperty("e2e.permitir"))) {
            System.err.println("E2E requiere autorización: relanza con -De2e.permitir=SI");
            System.exit(2);
        }
        if (!com.restaurante.swing.cliente.EnsambladorLoginSwing.hayApiConfiguradaEnEntorno()) {
            System.err.println("E2E informes requiere RESTAURANTE_API_URL apuntando al backend separado.");
            System.exit(2);
        }

        Path dirE2E = Path.of(System.getenv().getOrDefault("E2E_WORKDIR", System.getProperty("java.io.tmpdir")));
        System.setProperty("user.home", dirE2E.toString());
        System.setProperty("modo.automatizado", "true");

        Throwable fallo = null;
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            DiaE2ERobot robot = new DiaE2ERobot();
            ejecutar(robot, dirE2E);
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
            System.err.println("INFORMES_REMOTA_E2E_FALLO(fase=" + fase + "): " + fallo.getMessage());
            fallo.printStackTrace(System.err);
            System.exit(1);
        }
        System.out.println("INFORMES_REMOTA_E2E_OK");
        System.exit(0);
    }

    private static void ejecutar(DiaE2ERobot robot, Path dirE2E) throws Exception {
        fase = 1;
        System.out.println("== [Informes remota] Fase 1: login remoto admin ==");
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
        System.out.println("OK   login remoto admin");

        fase = 2;
        System.out.println("== [Informes remota] Fase 2: Dashboard → Informes (Ventas/Hoy/CSV) ==");
        robot.clic((Component) robot.campo(sistema, "btnDashboard"));
        robot.seleccionarPestaña(sistema.getJTabbedPane1(), "Dashboard");
        JTabbedPane interno = sistema.getTabDashboardInterno();
        robot.esperar(() -> interno != null && interno.getTabCount() >= 4, "sub-pestañas del dashboard");
        robot.seleccionarPestaña(interno, "Informes");

        @SuppressWarnings("unchecked")
        JComboBox<String> selTipo = (JComboBox<String>) robot.campo(sistema, "selTipoInforme");
        @SuppressWarnings("unchecked")
        JComboBox<String> selPeriodo = (JComboBox<String>) robot.campo(sistema, "selPeriodoInforme");
        @SuppressWarnings("unchecked")
        JComboBox<String> selFormato = (JComboBox<String>) robot.campo(sistema, "selFormatoInforme");
        robot.seleccionarComboPorIndice(selTipo, 0);
        robot.seleccionarComboPorIndice(selPeriodo, 0);
        robot.seleccionarComboPorIndice(selFormato, 0);

        JButton btnDescargar = (JButton) robot.campo(sistema, "btnDescargarInforme");
        robot.esperar(btnDescargar::isShowing, "botón Descargar informe visible");
        robot.clic(btnDescargar);

        fase = 3;
        System.out.println("== [Informes remota] Fase 3: JFileChooser Guardar ==");
        JDialog chooser = robot.esperarDialogo("Guardar informe");
        robot.esperar(chooser::isShowing, "diálogo Guardar informe visible");
        List<JButton> botones = new ArrayList<>();
        DiaE2ERobot.recolectarComponentes(chooser, JButton.class, botones);
        JButton aprobar = botones.stream()
                .filter(b -> b.isShowing() && b.isEnabled())
                .filter(b -> {
                    String t = b.getText() == null ? "" : b.getText().trim().toLowerCase(Locale.ROOT);
                    return t.contains("guardar") || t.contains("save") || t.equals("aceptar") || t.equals("ok");
                })
                .findFirst()
                .orElse(null);
        if (aprobar != null) {
            robot.clic(aprobar);
        } else {
            robot.tecla(java.awt.event.KeyEvent.VK_ENTER);
        }
        robot.confirmarDialogo("Informes");
        System.out.println("OK   descarga confirmada en UI");

        fase = 4;
        System.out.println("== [Informes remota] Fase 4: archivo CSV en disco ==");
        robot.esperar(() -> !hayChooserVisible(), "diálogo de guardado cerrado");
        Path csv = buscarCsv(dirE2E);
        exigir(csv != null, "se generó el CSV de Ventas en " + dirE2E);
        byte[] contenido = Files.readAllBytes(csv);
        exigir(contenido.length > 3 && contenido[0] == (byte) 0xEF,
                "el CSV lleva BOM UTF-8 (Excel es-VE)");
        String texto = new String(contenido, StandardCharsets.UTF_8);
        exigir(texto.contains("TOTALES:"), "el CSV de Ventas trae la línea de totales");
        System.out.println("OK   CSV verificado: " + csv.getFileName() + " (" + contenido.length + " bytes)");
    }

    private static boolean hayChooserVisible() {
        Window[] ventanas = Window.getWindows();
        for (Window w : ventanas) {
            if (w.isShowing() && w instanceof JDialog dialogo
                    && dialogo.getTitle() != null && dialogo.getTitle().contains("Guardar informe")) {
                return true;
            }
        }
        return false;
    }

    private static Path buscarCsv(Path dirE2E) throws Exception {
        if (!Files.isDirectory(dirE2E)) return null;
        try (Stream<Path> archivos = Files.walk(dirE2E)) {
            return archivos.filter(Files::isRegularFile)
                    .filter(r -> r.getFileName().toString().toLowerCase(Locale.ROOT).startsWith("informe-ventas-"))
                    .filter(r -> r.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".csv"))
                    .findFirst()
                    .orElse(null);
        }
    }

    private static void exigir(boolean condicion, String mensaje) {
        if (!condicion) throw new AssertionError(mensaje);
    }
}
