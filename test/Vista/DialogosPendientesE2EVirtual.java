package Vista;

import java.awt.Component;
import java.awt.Container;
import java.awt.Window;
import java.awt.event.KeyEvent;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.UIManager;

/**
 * E2E de los diálogos/pantallas pendientes del plan por dependencia (ítems
 * 27–28, 36–40): Acerca de, Atajos (F11), Guía de Cobro (F1 dentro del modal
 * de cobro, recorriendo sus 3 tabs), Libro de Ventas con exportación CSV real
 * y Reporte de Anulados. Imprime DIALOGOS_PENDIENTES_E2E_OK.
 */
public class DialogosPendientesE2EVirtual {

    public static void main(String[] args) throws Exception {
        if (!"SI".equals(System.getProperty("e2e.permitir"))) {
            System.err.println("E2E requiere autorización: relanza con -De2e.permitir=SI");
            System.exit(2);
        }
        Path dirE2E = Path.of(System.getenv().getOrDefault("E2E_WORKDIR", System.getProperty("java.io.tmpdir")));
        System.setProperty("user.home", dirE2E.toString());
        System.setProperty("modo.automatizado", "true");
        System.setProperty("modo.automatizado", "true");
        System.setProperty("PDF_FACTURAS_DIR", dirE2E.resolve("facturas").toString());

        Throwable fallo = null;
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            DiaE2ERobot robot = new DiaE2ERobot();

            System.out.println("== [DialogosPendientes] Paso 1: Login ==");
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
                    "Sistema autenticado");

            System.out.println("== [DialogosPendientes] Paso 2: Acerca de ==");
            robot.clic((Component) robot.campo(sistema, "btnAcercaDe"));
            robot.seleccionarPestaña(sistema.getJTabbedPane1(), "Acerca de");
            robot.esperar(() -> sistema.getJTabbedPane1().isShowing(), "tab Acerca de visible");
            System.out.println("OK   Acerca de abierto");

            System.out.println("== [DialogosPendientes] Paso 3: Atajos con F11 ==");
            robot.tecla(KeyEvent.VK_F11);
            DialogoAtajosTeclado atajos = robot.esperarVentana(DialogoAtajosTeclado.class);
            robot.esperar(atajos::isShowing, "diálogo de atajos visible");
            JButton btnCerrarAtajos = buscarBotonPorTexto(atajos, "Cerrar");
            if (btnCerrarAtajos != null) {
                robot.clic(btnCerrarAtajos);
            } else {
                robot.edt(() -> { atajos.dispose(); return null; });
            }
            robot.esperar(() -> !atajos.isShowing(), "diálogo de atajos cerrado");
            System.out.println("OK   Atajos (F11) abierto y cerrado");

            System.out.println("== [DialogosPendientes] Paso 4: pedido por split + Guía de Cobro (F1) ==");
            // Vía split: la clásica exige mesonero asignado y BD-test no trae ninguno.
            robot.seleccionarComboPorIndice(sistema.getCbModoAtencionGlobal(), 2); // OPCION_C
            robot.clic(sistema.getBtnAtencionDirecta());
            robot.esperar(() -> "OPCION_C".equals(sistema.getModoAtencionActual()), "modo OPCION_C activo");
            PanelAtencionMesasSplit split = sistema.getPanelSplitScreen();
            robot.esperar(() -> split != null && split.isShowing(), "panel split visible");
            JButton btnSala = buscarBotonPorTexto(split, "Sala Principal");
            exigir(btnSala != null, "sin botón de sala 'Sala Principal' en split");
            robot.clic(btnSala);
            robot.clic(botonMesaSplit(robot, split, 1));
            robot.esperar(() -> split.getTablaCatalogo() != null
                    && filaSegura(robot, split.getTablaCatalogo(), 1, "E2ESEED-POLLO") >= 0,
                    "catálogo split con E2ESEED-POLLO");
            int filaCat = robot.filaVistaDeTexto(split.getTablaCatalogo(), 1, "E2ESEED-POLLO");
            int colVista = robot.edt(() -> split.getTablaCatalogo().convertColumnIndexToView(1));
            robot.clicCelda(split.getTablaCatalogo(), filaCat, colVista);
            Thread.sleep(400);
            robot.confirmarDialogoSiExiste("Variantes del plato", 400);
            robot.esperar(() -> split.getCantidadItemsEnCarrito() >= 1, "ítem en carrito split");
            robot.clic(split.getBtnEnviarCocina());
            robot.esperar(() -> split.getIdPedidoActivo() > 0, "pedido persistido desde split");
            int idPedido = split.getIdPedidoActivo();
            irAHistorial(robot, sistema);
            robot.abrirPedidoEnHistorial(sistema, idPedido, 1);
            JTextField txtIdPedido = (JTextField) robot.campo(sistema, "txtIdPedido");
            robot.esperar(() -> {
                try {
                    return !robot.edt(txtIdPedido::getText).trim().isEmpty();
                } catch (Exception ex) {
                    return false;
                }
            }, "pedido cargado en pantalla (txtIdPedido)");
            robot.esperar(sistema.getBtnFinalizar()::isEnabled, "Finalizar habilitado");
            robot.seleccionarPestaña(sistema.getJTabbedPane1(), "Finalizar Pedido");
            robot.esperar(sistema.getBtnFinalizar()::isShowing, "botón Finalizar visible en su tab");
            robot.clic((Component) robot.campo(sistema, "btnFinalizar"));
            DialogoCobroPedido modal = robot.esperarVentana(DialogoCobroPedido.class);
            robot.esperar(modal::isShowing, "modal de cobro visible");
            robot.tecla(KeyEvent.VK_F1);
            DialogoGuiaCobro guia = robot.esperarVentana(DialogoGuiaCobro.class);
            robot.esperar(guia::isShowing, "guía de cobro visible");
            List<JTabbedPane> tabPanes = new ArrayList<>();
            DiaE2ERobot.recolectarComponentes(guia, JTabbedPane.class, tabPanes);
            exigir(!tabPanes.isEmpty(), "la guía no tiene su tabpanel");
            JTabbedPane tabsGuia = tabPanes.get(0);
            int totalGuia = robot.edt(tabsGuia::getTabCount);
            for (int i = 0; i < totalGuia; i++) {
                final int idxGuia = i;
                String titulo = robot.edt(() -> tabsGuia.getTitleAt(idxGuia));
                robot.seleccionarPestaña(tabsGuia, titulo);
                robot.esperar(() -> tabsGuia.getSelectedIndex() == idxGuia, "tab guía visible: " + titulo);
                System.out.println("OK   guía :: " + titulo);
            }
            JButton btnCerrarGuia = buscarBotonPorTexto(guia, "Cerrar");
            if (btnCerrarGuia != null) {
                robot.clic(btnCerrarGuia);
            } else {
                robot.edt(() -> { guia.dispose(); return null; });
            }
            robot.esperar(() -> !guia.isShowing(), "guía cerrada");
            System.out.println("OK   Guía de Cobro recorrida (F1) y cerrada");

            System.out.println("== [DialogosPendientes] Paso 5: cobrar la venta ==");
            JButton btnMetodo = buscarComponentePorNombre(modal, "btnCobroEfectivoUsd", JButton.class);
            exigir(btnMetodo != null, "sin botón de método Efectivo $ en el modal");
            robot.clic(btnMetodo);
            JButton btnConfirmar = buscarComponentePorNombre(modal, "btnConfirmarCobro", JButton.class);
            exigir(btnConfirmar != null, "sin botón Confirmar en el modal de cobro");
            robot.esperar(btnConfirmar::isEnabled, "confirmar habilitado con la cuenta cubierta");
            robot.clic(btnConfirmar);
            robot.esperar(() -> !modal.isShowing(), "modal cerrado tras el cobro");
            descartarCobroConfirmado(robot);
            System.out.println("OK   venta cobrada desde el modal");

            System.out.println("== [DialogosPendientes] Paso 6: Libro de Ventas (períodos + CSV + PDF) ==");
            if (robot.edt(sistema.getCbModoAtencionGlobal()::isEnabled)) {
                try {
                    robot.seleccionarCombo(sistema.getCbModoAtencionGlobal(), "Opción B (Mapa + Pestañas)");
                } catch (AssertionError popupNoAbrio) {
                    robot.edt(() -> {
                        sistema.getCbModoAtencionGlobal().setSelectedItem("Opción B (Mapa + Pestañas)");
                        return null;
                    });
                }
            }
            robot.esperar(() -> "OPCION_B".equals(sistema.getModoAtencionActual()), "modo OPCION_B restaurado");
            irAHistorial(robot, sistema);
            JButton btnLibro = (JButton) robot.campo(sistema, "btnLibroVentasSeniat");
            robot.esperar(btnLibro::isShowing, "botón Libro de Ventas visible");
            desplazarVistaAlComponente(robot, btnLibro);
            long csvAntes = contarArchivos(dirE2E.resolve("facturas"), ".csv");
            long pdfAntes = contarArchivos(dirE2E.resolve("facturas"), ".pdf");
            robot.clic(btnLibro);
            DialogoLibroVentas libro = robot.esperarVentana(DialogoLibroVentas.class);
            robot.esperar(libro::isShowing, "Libro de Ventas visible");
            javax.swing.JRadioButton rbQ1 = (javax.swing.JRadioButton) robot.campo(libro, "rbQuincena1");
            javax.swing.JRadioButton rbQ2 = (javax.swing.JRadioButton) robot.campo(libro, "rbQuincena2");
            javax.swing.JRadioButton rbMesComp = (javax.swing.JRadioButton) robot.campo(libro, "rbMesCompleto");
            JButton btnConsultarLibro = (JButton) robot.campo(libro, "btnConsultar");
            robot.clic(rbQ1);
            robot.clic(btnConsultarLibro);
            Thread.sleep(300);
            robot.clic(rbQ2);
            robot.clic(btnConsultarLibro);
            Thread.sleep(300);
            robot.clic(rbMesComp);
            robot.clic(btnConsultarLibro);
            Thread.sleep(300);

            JButton btnExportar = (JButton) robot.campo(libro, "btnExportarExcel");
            robot.clic(btnExportar);
            robot.esperar(() -> contarArchivos(dirE2E.resolve("facturas"), ".csv") > csvAntes,
                    "CSV del libro generado en facturas/");
            responderNoAlAbrirArchivo(robot);

            JButton btnPdfLibro = (JButton) robot.campo(libro, "btnGenerarPdf");
            robot.clic(btnPdfLibro);
            robot.esperar(() -> contarArchivos(dirE2E.resolve("facturas"), ".pdf") > pdfAntes,
                    "PDF del libro generado en facturas/");
            responderNoAlAbrirArchivoPorTitulo(robot, "PDF Legal SENIAT");

            JButton btnCerrarLibro = buscarBotonPorTexto(libro, "Cerrar");
            if (btnCerrarLibro != null) {
                robot.clic(btnCerrarLibro);
            } else {
                robot.edt(() -> { libro.dispose(); return null; });
            }
            robot.esperar(() -> !libro.isShowing(), "Libro de Ventas cerrado");
            System.out.println("OK   Libro de Ventas: períodos, CSV y PDF generados y diálogo cerrado");

            System.out.println("== [DialogosPendientes] Paso 7: Reporte de Anulados (filtros + PDF) ==");
            irAHistorial(robot, sistema);
            JButton btnReporte = (JButton) robot.campo(sistema, "btnReporteAnulados");
            robot.esperar(btnReporte::isShowing, "botón Reporte Anulados visible");
            desplazarVistaAlComponente(robot, btnReporte);
            long pdfAnulAntes = contarArchivos(dirE2E.resolve("facturas"), ".pdf");
            robot.clic(btnReporte);
            DialogoReporteAnulados reporte = robot.esperarVentana(DialogoReporteAnulados.class);
            robot.esperar(reporte::isShowing, "Reporte de Anulados visible");
            List<JTable> tablas = new ArrayList<>();
            DiaE2ERobot.recolectarComponentes(reporte, JTable.class, tablas);
            exigir(tablas.stream().anyMatch(JTable::isShowing), "el reporte no tiene tabla visible");

            JButton btnMesAnul = buscarBotonPorTexto(reporte, "Mes Actual");
            JButton btnHoyAnul = buscarBotonPorTexto(reporte, "Hoy");
            if (btnMesAnul != null) { robot.clic(btnMesAnul); Thread.sleep(300); }
            if (btnHoyAnul != null) { robot.clic(btnHoyAnul); Thread.sleep(300); }
            javax.swing.JComboBox<?> cbTipoAnul = (javax.swing.JComboBox<?>) robot.campo(reporte, "cbTipoAnulacion");
            if (robot.edt(cbTipoAnul::getItemCount) > 1) {
                robot.seleccionarComboPorIndice(cbTipoAnul, 1);
                Thread.sleep(200);
                robot.seleccionarComboPorIndice(cbTipoAnul, 0);
            }
            JTextField txtMesaAnul = (JTextField) robot.campo(reporte, "txtMesa");
            robot.reemplazarTexto(txtMesaAnul, "99");
            robot.tecla(KeyEvent.VK_ENTER);
            Thread.sleep(200);
            robot.reemplazarTexto(txtMesaAnul, "");
            robot.tecla(KeyEvent.VK_ENTER);

            JButton btnPdfAnul = (JButton) robot.campo(reporte, "btnExportarPdf");
            robot.clic(btnPdfAnul);
            // Si no hay tickets anulados en la sesión, muestra aviso informativo; si hay, genera PDF.
            robot.esperar(() -> {
                if (contarArchivos(dirE2E.resolve("facturas"), ".pdf") > pdfAnulAntes) {
                    return true;
                }
                return cerrarDialogoSiExiste(robot, "Aviso");
            }, "respuesta de exportación PDF en Reporte de Anulados");

            JButton btnCerrarReporte = buscarBotonPorTexto(reporte, "Cerrar");
            if (btnCerrarReporte != null) {
                robot.clic(btnCerrarReporte);
            } else {
                robot.edt(() -> { reporte.dispose(); return null; });
            }
            robot.esperar(() -> !reporte.isShowing(), "Reporte de Anulados cerrado");
            System.out.println("OK   Reporte de Anulados: filtros, PDF y cierre verificados");

            System.out.println("DIALOGOS_PENDIENTES_E2E_OK");
        } catch (Throwable t) {
            fallo = t;
        } finally {
            fallo = SembradorPlatosUI.cerrarVentanas(fallo);
        }
        if (fallo != null) {
            System.err.println("E2E_FALLO: " + fallo.getMessage());
            fallo.printStackTrace(System.err);
            System.exit(1);
        }
        System.exit(0);
    }

    private static void irAHistorial(DiaE2ERobot robot, Sistema sistema) throws Exception {
        JTabbedPane tabs = sistema.getJTabbedPane1();
        int idx = robot.edt(() -> tabs.indexOfTab("Historial Pedidos"));
        try {
            robot.seleccionarPestaña(tabs, "Historial Pedidos");
        } catch (AssertionError cabeceraNoClicable) {
            robot.edt(() -> { tabs.setSelectedIndex(idx); return null; });
        }
        robot.esperar(() -> tabs.getSelectedIndex() == idx, "tab Historial Pedidos seleccionada");
    }

    private static void descartarCobroConfirmado(DiaE2ERobot robot) throws Exception {
        for (int i = 0; i < 40; i++) {
            List<JButton> botones = new ArrayList<>();
            boolean[] visible = {false};
            robot.edt(() -> {
                for (Window w : Window.getWindows()) {
                    if (w.isShowing() && w instanceof JDialog d
                            && d.getTitle() != null && d.getTitle().contains("Cobro confirmado")) {
                        visible[0] = true;
                        DiaE2ERobot.recolectarComponentes(d, JButton.class, botones);
                    }
                }
                return null;
            });
            if (!visible[0]) {
                Thread.sleep(200);
                continue;
            }
            JButton ok = botones.stream()
                    .filter(b -> b.isShowing() && b.isEnabled())
                    .filter(b -> "OK".equals(b.getText()) || "Aceptar".equals(b.getText()))
                    .findFirst()
                    .orElse(null);
            if (ok != null) {
                robot.clic(ok);
            }
            return;
        }
    }

    private static void desplazarVistaAlComponente(DiaE2ERobot robot, Component componente) throws Exception {
        robot.edt(() -> {
            java.awt.Container ancestro = componente.getParent();
            while (ancestro != null) {
                if (ancestro instanceof javax.swing.JViewport vp && vp.getView() instanceof java.awt.Component vista) {
                    java.awt.Point p = javax.swing.SwingUtilities.convertPoint(componente, 0, 0, vista);
                    int maxX = Math.max(0, vista.getWidth() - vp.getWidth());
                    int maxY = Math.max(0, vista.getHeight() - vp.getHeight());
                    vp.setViewPosition(new java.awt.Point(Math.min(p.x, maxX), Math.min(p.y, maxY)));
                }
                ancestro = ancestro.getParent();
            }
            return null;
        });
    }

    private static void responderNoAlAbrirArchivo(DiaE2ERobot robot) throws Exception {
        responderNoAlAbrirArchivoPorTitulo(robot, "Exportación");
    }

    private static void responderNoAlAbrirArchivoPorTitulo(DiaE2ERobot robot, String tituloFragmento) throws Exception {
        robot.esperar(() -> {
            try {
                return robot.edt(() -> java.util.Arrays.stream(Window.getWindows())
                        .filter(w -> w.isShowing() && w instanceof JDialog)
                        .anyMatch(w -> ((JDialog) w).getTitle() != null
                                && ((JDialog) w).getTitle().contains(tituloFragmento)));
            } catch (Exception ex) {
                return false;
            }
        }, "confirmación de apertura: " + tituloFragmento);
        List<JButton> botones = new ArrayList<>();
        robot.edt(() -> {
            for (Window w : Window.getWindows()) {
                if (w.isShowing() && w instanceof JDialog d
                        && d.getTitle() != null && d.getTitle().contains(tituloFragmento)) {
                    DiaE2ERobot.recolectarComponentes(d, JButton.class, botones);
                }
            }
            return null;
        });
        JButton btnNo = botones.stream()
                .filter(b -> "No".equalsIgnoreCase(b.getText() == null ? "" : b.getText().trim()))
                .findFirst()
                .orElse(null);
        exigir(btnNo != null, "sin botón «No» en la confirmación: " + tituloFragmento);
        robot.clic(btnNo);
    }

    private static boolean cerrarDialogoSiExiste(DiaE2ERobot robot, String tituloFragmento) {
        try {
            return robot.edt(() -> {
                for (Window w : Window.getWindows()) {
                    if (w.isShowing() && w instanceof JDialog d
                            && d.getTitle() != null && d.getTitle().contains(tituloFragmento)) {
                        List<JButton> botones = new ArrayList<>();
                        DiaE2ERobot.recolectarComponentes(d, JButton.class, botones);
                        JButton ok = botones.stream()
                                .filter(b -> b.isShowing() && b.isEnabled())
                                .filter(b -> "OK".equals(b.getText()) || "Aceptar".equals(b.getText()))
                                .findFirst()
                                .orElse(null);
                        if (ok != null) {
                            ok.doClick();
                            return true;
                        }
                    }
                }
                return false;
            });
        } catch (Exception ex) {
            return false;
        }
    }

    private static long contarArchivos(Path dir, String extension) {
        try {
            if (!Files.isDirectory(dir)) {
                return 0;
            }
            try (var stream = Files.walk(dir)) {
                return stream.filter(Files::isRegularFile)
                        .filter(p -> p.getFileName().toString().toLowerCase().endsWith(extension))
                        .count();
            }
        } catch (IOException ex) {
            return 0;
        }
    }

    private static <T extends Component> T buscarComponentePorNombre(
            Container contenedor, String nombre, Class<T> tipo) {
        for (Component comp : contenedor.getComponents()) {
            if (tipo.isInstance(comp) && nombre.equals(comp.getName())) {
                return tipo.cast(comp);
            }
            if (comp instanceof Container hijo) {
                T encontrado = buscarComponentePorNombre(hijo, nombre, tipo);
                if (encontrado != null) {
                    return encontrado;
                }
            }
        }
        return null;
    }

    private static JButton buscarBotonPorTexto(Container contenedor, String texto) {
        for (Component comp : contenedor.getComponents()) {
            if (comp instanceof JButton boton && boton.getText() != null && boton.getText().contains(texto)) {
                return boton;
            }
            if (comp instanceof Container hijo) {
                JButton encontrado = buscarBotonPorTexto(hijo, texto);
                if (encontrado != null) {
                    return encontrado;
                }
            }
        }
        return null;
    }

    private static int filaSegura(DiaE2ERobot robot, JTable tabla, int columnaModelo, String texto) {
        try {
            return robot.filaVistaDeTexto(tabla, columnaModelo, texto);
        } catch (Exception ex) {
            return -1;
        }
    }

    private static JButton botonMesaSplit(DiaE2ERobot robot, PanelAtencionMesasSplit split, int mesa) throws Exception {
        List<JButton> botones = new ArrayList<>();
        recolectarBotonesMesa(split, botones);
        for (JButton b : botones) {
            Object prop = b.getClientProperty("numMesa");
            if (prop != null && String.valueOf(prop).equals(String.valueOf(mesa))) {
                return b;
            }
        }
        throw new AssertionError("sin botón de mesa " + mesa + " en split (" + botones.size() + " botones)");
    }

    private static void recolectarBotonesMesa(Container contenedor, List<JButton> lista) {
        for (Component comp : contenedor.getComponents()) {
            if (comp instanceof JButton boton && boton.getClientProperty("numMesa") != null) {
                lista.add(boton);
            } else if (comp instanceof Container hijo) {
                recolectarBotonesMesa(hijo, lista);
            }
        }
    }

    private static void exigir(boolean condicion, String mensaje) {
        if (!condicion) {
            throw new AssertionError(mensaje);
        }
    }

}
