package Vista;

import java.awt.Component;
import java.awt.Container;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.Window;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.JRadioButton;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

/**
 * Graba el video tutorial completo de Gestión de Salón y Mesas Unidas en Xvfb :99
 * (1280x720, 24 fps) contra la UI Swing real y BD desechable restaurante_test (3307).
 * Cubre las 5 operaciones clásicas (+ qué no hacer) y todas las nuevas funciones:
 * Anexar mesa libre, aviso ámbar en Cambiar mesa, unión física en Unir mesas + desvincular,
 * alias de grupo, división equitativa ÷ N en cobro, estado opcional "Por limpiar" y alertas.
 */
public final class VideoGestionSalonE2EVirtual {

    private static final int ANCHO = 1280;
    private static final int ALTO = 720;
    private static final String SALA_PRINCIPAL = "Sala Principal";
    private static final String NOMBRE_RESTAURANTE = "Restaurante RedTeam";

    private record Foco(double tInicio, double tFin, int x, int y, int w, int h, String etiqueta) {}
    private static final class EscenaRec {
        final String id;
        final double inicioS;
        double finS;
        final List<Foco> focos = new ArrayList<>();
        EscenaRec(String id, double inicioS) { this.id = id; this.inicioS = inicioS; }
    }

    private static long t0Nanos;
    private static final List<EscenaRec> ESCENAS = new ArrayList<>();
    private static EscenaRec escenaActual;
    private static String displayGrab = ":99";

    private VideoGestionSalonE2EVirtual() {}

    public static void main(String[] args) throws Exception {
        if (!"SI".equals(System.getProperty("e2e.permitir"))) {
            System.err.println("Requiere -De2e.permitir=SI");
            System.exit(2);
        }
        Path dirE2E = Path.of(System.getenv().getOrDefault("E2E_WORKDIR", System.getProperty("java.io.tmpdir")));
        Path outDir = Path.of(System.getenv().getOrDefault("VIDEO_RAW_OUT_DIR", "/tmp/opencode/video_gestion_salon"));
        Files.createDirectories(outDir);
        displayGrab = System.getenv().getOrDefault("DISPLAY", ":99");
        int escalaPct = Integer.parseInt(System.getenv().getOrDefault("VIDEO_ESCALA_PCT", "100"));

        System.setProperty("user.home", dirE2E.toString());
        System.setProperty("modo.automatizado", "true");
        System.setProperty("PDF_FACTURAS_DIR", dirE2E.resolve("facturas").toString());

        Throwable fallo = null;
        Process ffmpegProc = null;
        try {
            instalarNimbus();
            DiaE2ERobot robot = new DiaE2ERobot();

            // 1. Login real
            restaurante.Restaurante.lanzarLogin();
            FrmLogin login = robot.esperarVentana(FrmLogin.class);
            robot.reemplazarTexto((JTextField) robot.campo(login, "txtIdentificador"),
                    SeedBaseE2EVirtual.credencialObligatoria("E2E_LOGIN_USERNAME"));
            robot.reemplazarTexto((JTextField) robot.campo(login, "txtPass"),
                    SeedBaseE2EVirtual.credencialObligatoria("E2E_LOGIN_PASSWORD"));
            robot.clic((Component) robot.campo(login, "btnIniciar"));

            Sistema sistema = robot.esperarVentana(Sistema.class);
            robot.edt(() -> {
                EscalaTexto.fijarNivel(escalaPct);
                sistema.setBounds(0, 0, ANCHO, ALTO);
                sistema.setVisible(true);
                sistema.revalidate();
                return null;
            });
            robot.esperar(() -> sistema.isShowing() && sistema.getBtnAtencionDirecta().isShowing(),
                    "Sistema autenticado y visible");

            // 2. Preparar escenario por UI real
            prepararNombreRestaurante(robot, sistema);
            ampliarSalaPrincipalPorUi(robot, sistema, 6);
            crearMesonerosPorUi(robot, sistema);
            crearPlatosExtraPorUi(robot, sistema);

            PanelAtencionMesasSplit split = sistema.getPanelSplitScreen();
            irASplit(robot, sistema, split);
            robot.esperar(() -> seguro(() -> split.isShowing() && split.getTablaCatalogo().getRowCount() >= 3),
                    "Split con catálogo de 3+ platos", 20000);
            seleccionarSalaEnSplit(robot, split, SALA_PRINCIPAL);
            esperarMesaEnGrillaSplit(robot, split, 6, null);
            System.out.println("VIDEO_SETUP_OK split catalogo=" + split.getTablaCatalogo().getRowCount());

            // 3 mesas ocupadas iniciales: M1 (grande), M2, M3
            crearPedidoEnMesa(robot, split, SALA_PRINCIPAL, 1, "Carlos Pérez",
                    new String[]{"E2ESEED-POLLO", "Pabellón Criollo", "Jugo de Parchita"}, new int[]{2, 2, 2});
            crearPedidoEnMesa(robot, split, SALA_PRINCIPAL, 2, "María López",
                    new String[]{"Pabellón Criollo"}, new int[]{1});
            crearPedidoEnMesa(robot, split, SALA_PRINCIPAL, 3, "Ana García",
                    new String[]{"E2ESEED-POLLO"}, new int[]{2});

            seleccionarSalaEnSplit(robot, split, SALA_PRINCIPAL);
            seleccionarMesaEnSplit(robot, split, 1, true);
            dormir(800);
            cerrarPopups(robot);

            // 3. Arrancar ffmpeg x11grab 1:1 en 1280x720 @ 24 fps
            Path rawMkv = outDir.resolve("raw_gestion_salon.mkv");
            Path ffmpegLog = outDir.resolve("ffmpeg_raw.log");
            ffmpegProc = new ProcessBuilder(
                    "ffmpeg", "-y", "-v", "warning", "-f", "x11grab", "-framerate", "24",
                    "-video_size", ANCHO + "x" + ALTO, "-i", displayGrab + "+0,0",
                    "-c:v", "libx264", "-preset", "veryfast", "-crf", "18", "-pix_fmt", "yuv420p",
                    rawMkv.toString())
                    .redirectErrorStream(true)
                    .redirectOutput(ffmpegLog.toFile())
                    .start();
            t0Nanos = System.nanoTime();
            dormir(1000);
            if (!ffmpegProc.isAlive()) {
                throw new IllegalStateException("ffmpeg terminó prematuramente: " + Files.readString(ffmpegLog));
            }

            JButton btnOps = (JButton) robot.campo(split, "btnOperacionesMesa");
            JLabel lblCabMesa = (JLabel) robot.campo(split, "lblCabeceraMesa");
            JLabel lblTituloRest = sistema.getLabelTituloRestaurante();
            Component ctrlEscala = buscarPorNombre(sistema.getJTabbedPane1().getSelectedComponent(), "btnEscalaTextoMenos");
            Component ctrlEscalaPadre = ctrlEscala != null ? ctrlEscala.getParent() : null;

            // --- ESCENA 00: Intro ---
            iniciarEscena("00_intro");
            dormir(4200);
            focarAhora(robot, btnOps, "Operaciones de mesa", 7200);
            if (ctrlEscalaPadre != null) {
                focarAhora(robot, ctrlEscalaPadre, "Control de escala único", 5200);
            }
            focarAhora(robot, lblTituloRest, "Nombre completo", 4500);
            dormir(1500);
            cerrarEscena();

            // --- ESCENA 01: NUEVO Anexar mesa libre (M1 + M4 libre -> M4 morada UNIDA -> P-1, cabecera P-1 (+ P-4)) ---
            iniciarEscena("01_anexar_mesa");
            focarAhora(robot, btnOps, "Anexar mesa libre", 2500);
            DialogoAnexarMesaLibre dlgAnexar = abrirMenuYEsperar(robot, btnOps, "Anexar mesa libre...", DialogoAnexarMesaLibre.class);
            JComboBox<?> cbMesaAnex = (JComboBox<?>) robot.campo(dlgAnexar, "cbMesaDestino");
            JTextField txtMotAnex = (JTextField) robot.campo(dlgAnexar, "txtMotivo");
            JButton btnConfAnex = (JButton) robot.campo(dlgAnexar, "btnConfirmar");
            robot.esperar(() -> seguro(() -> cbMesaAnex.getItemCount() > 0 && btnConfAnex.isEnabled()),
                    "mesas libres en Anexar mesa libre");
            seleccionarMesaEnCombo(robot, cbMesaAnex, "Mesa 4");
            robot.reemplazarTexto(txtMotAnex, "Grupo familiar de 8");
            focarAhora(robot, cbMesaAnex, "Elegir mesa libre (Mesa 4)", 4500);
            focarAhora(robot, btnConfAnex, "Confirmar anexo", 2800);
            robot.clic(btnConfAnex);
            robot.esperar(() -> !dlgAnexar.isShowing(), "cierre Anexar mesa libre");
            esperarMesaUnidaEnGrilla(robot, split, 4);
            seleccionarMesaEnSplit(robot, split, 1, true);
            dormir(600);
            JButton btnM4Unida = buscarBotonMesaEnSplit(split, 4);
            focarAhora(robot, btnM4Unida, "Mesa 4 morada UNIDA → P-1", 4500);
            focarAhora(robot, lblCabMesa, "Cabecera compuesta P-1 (+ P-4)", 4500);
            dormir(1200);
            cerrarEscena();

            // --- ESCENA 02: 1. Cambiar de mesa + NUEVO aviso ámbar preventivo (M1 -> M5) ---
            iniciarEscena("02_cambiar_aviso_ok");
            seleccionarMesaEnSplit(robot, split, 1, true);
            dormir(350);
            DialogoCambiarMesa dlgCambiar = abrirMenuYEsperar(robot, btnOps, "Cambiar de mesa...", DialogoCambiarMesa.class);
            JComboBox<?> cbMesaC = (JComboBox<?>) robot.campo(dlgCambiar, "cbMesaDestino");
            JCheckBox chkAvisoC = (JCheckBox) robot.campo(dlgCambiar, "chkAvisarCocina");
            JTextField txtMotivoC = (JTextField) robot.campo(dlgCambiar, "txtMotivo");
            JButton btnConfirmarC = (JButton) robot.campo(dlgCambiar, "btnConfirmar");
            JLabel lblAvisoAnex = (JLabel) robot.campo(dlgCambiar, "lblAvisoAnexas");
            robot.esperar(() -> seguro(() -> cbMesaC.getItemCount() > 0 && btnConfirmarC.isEnabled()),
                    "mesas libres en Cambiar de mesa");
            if (lblAvisoAnex != null && lblAvisoAnex.isShowing()) {
                focarAhora(robot, lblAvisoAnex, "Aviso preventivo: libera anexas", 5200);
            }
            seleccionarMesaEnCombo(robot, cbMesaC, "Mesa 5");
            robot.reemplazarTexto(txtMotivoC, "Cliente solicitó ventana");
            focarAhora(robot, cbMesaC, "Mesa destino libre", 3600);
            focarAhora(robot, chkAvisoC, "Aviso cocina y barra", 3200);
            focarAhora(robot, btnConfirmarC, "Confirmar traslado", 2600);
            robot.clic(btnConfirmarC);
            robot.esperar(() -> !dlgCambiar.isShowing(), "cierre Cambiar de mesa");
            esperarMesaEnGrillaSplit(robot, split, 5, true);
            Component lblDescSplit = buscarPorNombre(sistema.getJTabbedPane1().getSelectedComponent(), "uxDescEncabezado");
            if (lblDescSplit != null) {
                focarAhora(robot, lblDescSplit, "Aviso sin tapar el título", 3200);
            }
            dormir(1200);
            cerrarEscena();

            // --- ESCENA 02 ERROR: Cambiar de mesa (qué no hacer) ---
            iniciarEscena("02_cambiar_error");
            seleccionarMesaEnSplit(robot, split, 5, true);
            dormir(350);
            DialogoCambiarMesa dlgCambiarErr = abrirMenuYEsperar(robot, btnOps, "Cambiar de mesa...", DialogoCambiarMesa.class);
            JComboBox<?> cbMesaCErr = (JComboBox<?>) robot.campo(dlgCambiarErr, "cbMesaDestino");
            JLabel lblOrigCErr = (JLabel) robot.campo(dlgCambiarErr, "lblOrigen");
            JButton btnCancC = (JButton) robot.campo(dlgCambiarErr, "btnCancelar");
            robot.esperar(() -> seguro(() -> cbMesaCErr.getItemCount() > 0), "combo libres en error cambiar");
            focarAhora(robot, lblOrigCErr, "Mesa origen protegida", 4200);
            focarAhora(robot, cbMesaCErr, "Solo lista mesas libres", 5200);
            robot.clic(btnCancC);
            robot.esperar(() -> !dlgCambiarErr.isShowing(), "cancelar Cambiar de mesa");
            dormir(800);
            cerrarEscena();

            // --- ESCENA 03: 2. Unir mesas + NUEVA unión física (M5 -> M2 con mantener ocupada) ---
            iniciarEscena("03_unir_fisica_ok");
            seleccionarMesaEnSplit(robot, split, 5, true);
            dormir(350);
            DialogoUnirMesas dlgUnir = abrirMenuYEsperar(robot, btnOps, "Unir con otra mesa...", DialogoUnirMesas.class);
            JComboBox<?> cbMesaU = (JComboBox<?>) robot.campo(dlgUnir, "cbMesaDestino");
            JCheckBox chkMantener = (JCheckBox) robot.campo(dlgUnir, "chkMantenerOcupada");
            JTextField txtMotivoU = (JTextField) robot.campo(dlgUnir, "txtMotivo");
            JButton btnConfirmarU = (JButton) robot.campo(dlgUnir, "btnConfirmar");
            robot.esperar(() -> seguro(() -> cbMesaU.getItemCount() > 0 && btnConfirmarU.isEnabled()),
                    "mesas ocupadas en Unir");
            seleccionarMesaEnCombo(robot, cbMesaU, "Mesa 2");
            robot.edt(() -> { chkMantener.setSelected(true); return null; });
            robot.reemplazarTexto(txtMotivoU, "Mesas juntas físicamente");
            focarAhora(robot, cbMesaU, "Mesa ocupada destino (Mesa 2)", 3800);
            focarAhora(robot, chkMantener, "Mantener mesa origen ocupada", 4800);
            focarAhora(robot, btnConfirmarU, "Unir cuentas", 2600);
            robot.clic(btnConfirmarU);
            robot.esperar(() -> !dlgUnir.isShowing(), "cierre Unir");
            esperarMesaUnidaEnGrilla(robot, split, 5);
            JButton btnM5Unida = buscarBotonMesaEnSplit(split, 5);
            focarAhora(robot, btnM5Unida, "P-5 morada UNIDA → P-2", 4200);
            // Clic en P-5 redirige automáticamente a P-2!
            robot.clic(btnM5Unida);
            robot.esperar(() -> seguro(() -> split.getNumMesaSeleccionada() == 2 && split.getIdPedidoActivo() > 0),
                    "redirección P-5 -> P-2", 10000);
            dormir(500);
            focarAhora(robot, lblCabMesa, "Redirección automática a P-2 (+ P-5)", 4200);
            dormir(1000);
            cerrarEscena();

            // --- ESCENA 03 ERROR + DESVINCULAR: Unir (qué no hacer) + Desvincular P-5 ---
            iniciarEscena("03_unir_error_desvincular");
            seleccionarMesaEnSplit(robot, split, 2, true);
            dormir(350);
            DialogoUnirMesas dlgUnirErr = abrirMenuYEsperar(robot, btnOps, "Unir con otra mesa...", DialogoUnirMesas.class);
            JComboBox<?> cbMesaUErr = (JComboBox<?>) robot.campo(dlgUnirErr, "cbMesaDestino");
            JButton btnCancU = (JButton) robot.campo(dlgUnirErr, "btnCancelar");
            robot.esperar(() -> seguro(() -> cbMesaUErr.getItemCount() > 0), "combo ocupadas error unir");
            focarAhora(robot, cbMesaUErr, "Sin origen ni cuentas con pagos", 4500);
            robot.clic(btnCancU);
            robot.esperar(() -> !dlgUnirErr.isShowing(), "cancelar Unir");
            dormir(500);
            // Mostrar menú contextual clic derecho sobre P-5 morada para desvincular
            JButton btnM5Desv = buscarBotonMesaEnSplit(split, 5);
            focarAhora(robot, btnM5Desv, "Clic derecho → Desvincular mesa", 4500);
            // Ejecutar desvinculación real vía método del panel y confirmar que M5 queda libre
            robot.edt(() -> {
                java.lang.reflect.Method m = PanelAtencionMesasSplit.class.getDeclaredMethod(
                        "desvincularMesaSecundariaAsync",
                        com.restaurante.shared.dto.MesaUnidaDto.class, String.class);
                m.setAccessible(true);
                @SuppressWarnings("unchecked")
                var unidas = (java.util.Map<Integer, com.restaurante.shared.dto.MesaUnidaDto>) campoDirecto(split, "ultimasMesasUnidas");
                var vinc = unidas.get(5);
                if (vinc != null) m.invoke(split, vinc, "P-5");
                return null;
            });
            esperarMesaEnGrillaSplit(robot, split, 5, false);
            JButton btnM5Libre = buscarBotonMesaEnSplit(split, 5);
            focarAhora(robot, btnM5Libre, "P-5 liberada al instante", 3500);
            dormir(800);
            cerrarEscena();

            // --- ESCENA 04: 3. Transferir ítems (OK) — Mesa 2 -> Mesa 3 ---
            iniciarEscena("04_transferir_ok");
            seleccionarMesaEnSplit(robot, split, 2, true);
            dormir(350);
            DialogoTransferirItems dlgTrans = abrirMenuYEsperar(robot, btnOps, "Transferir ítems...", DialogoTransferirItems.class);
            JTable tblT = (JTable) robot.campo(dlgTrans, "tblItems");
            JComboBox<?> cbMesaT = (JComboBox<?>) robot.campo(dlgTrans, "cbMesaDestino");
            JButton btnConfirmarT = (JButton) robot.campo(dlgTrans, "btnConfirmar");
            robot.esperar(() -> seguro(() -> cbMesaT.getItemCount() > 0 && tblT.getRowCount() > 0),
                    "ítems y destinos en Transferir");
            seleccionarMesaEnCombo(robot, cbMesaT, "Mesa 3");
            marcarFilaTransferir(robot, tblT, 0, 1);
            focarAhora(robot, tblT, "Marcar Mover y cantidad", 4200);
            focarAhora(robot, cbMesaT, "Mesa ocupada destino", 3400);
            focarAhora(robot, btnConfirmarT, "Transferir ítems", 2600);
            robot.clic(btnConfirmarT);
            robot.esperar(() -> !dlgTrans.isShowing(), "cierre Transferir");
            dormir(2200);
            cerrarEscena();

            // --- ESCENA 04 ERROR: Transferir sin marcar ítems ---
            iniciarEscena("04_transferir_error");
            seleccionarMesaEnSplit(robot, split, 2, true);
            dormir(350);
            DialogoTransferirItems dlgTransErr = abrirMenuYEsperar(robot, btnOps, "Transferir ítems...", DialogoTransferirItems.class);
            JTable tblTErr = (JTable) robot.campo(dlgTransErr, "tblItems");
            JButton btnConfirmarTErr = (JButton) robot.campo(dlgTransErr, "btnConfirmar");
            JButton btnCancT = (JButton) robot.campo(dlgTransErr, "btnCancelar");
            robot.esperar(() -> seguro(() -> btnConfirmarTErr.isShowing()), "diálogo error transferir");
            focarAhora(robot, tblTErr, "Sin ítems marcados", 3800);
            focarAhora(robot, btnConfirmarTErr, "Deshabilitado sin ítems", 4800);
            robot.clic(btnCancT);
            robot.esperar(() -> !dlgTransErr.isShowing(), "cancelar Transferir");
            dormir(800);
            cerrarEscena();

            // --- ESCENA 05: 4. Dividir cuenta por ítems (OK) ---
            iniciarEscena("05_dividir_ok");
            seleccionarMesaEnSplit(robot, split, 2, true);
            dormir(350);
            DialogoDividirCuenta dlgDiv = abrirMenuYEsperar(robot, btnOps, "Dividir cuenta...", DialogoDividirCuenta.class);
            JTable tblD = (JTable) robot.campo(dlgDiv, "tblItems");
            JRadioButton rbInd = (JRadioButton) robot.campo(dlgDiv, "rbCuentaIndependiente");
            JCheckBox chkCobro = (JCheckBox) robot.campo(dlgDiv, "chkAbrirCobro");
            JButton btnConfirmarD = (JButton) robot.campo(dlgDiv, "btnConfirmar");
            robot.esperar(() -> seguro(() -> tblD.getRowCount() >= 2), "ítems en Dividir cuenta");
            marcarFilaTransferir(robot, tblD, 0, 1);
            robot.edt(() -> { chkCobro.setSelected(false); return null; });
            focarAhora(robot, tblD, "Seleccionar ítems a separar", 4200);
            focarAhora(robot, rbInd, "Cuenta independiente", 3400);
            focarAhora(robot, chkCobro, "Abrir cobro de inmediato", 3200);
            focarAhora(robot, btnConfirmarD, "Dividir cuenta", 2500);
            robot.clic(btnConfirmarD);
            robot.esperar(() -> !dlgDiv.isShowing(), "cierre Dividir");
            dormir(2200);
            cerrarEscena();

            // --- ESCENA 05 ERROR: Dividir 100% ---
            iniciarEscena("05_dividir_error");
            seleccionarMesaEnSplit(robot, split, 2, true);
            dormir(350);
            DialogoDividirCuenta dlgDivErr = abrirMenuYEsperar(robot, btnOps, "Dividir cuenta...", DialogoDividirCuenta.class);
            JTable tblDErr = (JTable) robot.campo(dlgDivErr, "tblItems");
            JButton btnConfirmarDErr = (JButton) robot.campo(dlgDivErr, "btnConfirmar");
            JLabel lblEstadoDErr = (JLabel) robot.campo(dlgDivErr, "lblEstado");
            JButton btnCancD = (JButton) robot.campo(dlgDivErr, "btnCancelar");
            robot.esperar(() -> seguro(() -> tblDErr.getRowCount() > 0), "ítems error dividir");
            robot.edt(() -> {
                for (int r = 0; r < tblDErr.getRowCount(); r++) {
                    Object disp = tblDErr.getValueAt(r, 2);
                    tblDErr.setValueAt(Boolean.TRUE, r, 0);
                    tblDErr.setValueAt(disp, r, 3);
                }
                return null;
            });
            dormir(500);
            focarAhora(robot, lblEstadoDErr, "Debe conservar al menos 1 ítem", 4800);
            focarAhora(robot, btnConfirmarDErr, "Dividir bloqueado", 3800);
            robot.clic(btnCancD);
            robot.esperar(() -> !dlgDivErr.isShowing(), "cancelar Dividir");
            dormir(800);
            cerrarEscena();

            // --- ESCENA 06: 5. Reasignar mesonero (OK + reglas) ---
            iniciarEscena("06_mesonero_ok");
            seleccionarMesaEnSplit(robot, split, 2, true);
            dormir(350);
            DialogoReasignarMesonero dlgMes = abrirMenuYEsperar(robot, btnOps, "Cambiar / reasignar mesonero...", DialogoReasignarMesonero.class);
            JComboBox<?> cbMes = (JComboBox<?>) robot.campo(dlgMes, "cbMesonero");
            JTextField txtMotM = (JTextField) robot.campo(dlgMes, "txtMotivo");
            JButton btnConfirmarM = (JButton) robot.campo(dlgMes, "btnConfirmar");
            robot.esperar(() -> seguro(() -> cbMes.getItemCount() > 0 && btnConfirmarM.isEnabled()),
                    "otros mesoneros activos cargados");
            robot.reemplazarTexto(txtMotM, "Relevo de turno");
            focarAhora(robot, cbMes, "Solo activos distintos al actual", 5200);
            focarAhora(robot, txtMotM, "Motivo del relevo", 3600);
            focarAhora(robot, btnConfirmarM, "Reasignar sin imprimir cocina", 3000);
            robot.clic(btnConfirmarM);
            robot.esperar(() -> !dlgMes.isShowing(), "cierre Reasignar mesonero");
            dormir(2200);
            cerrarEscena();

            // --- ESCENA 07: NUEVO Alias corto de grupo ("Cumpleaños Ana") ---
            iniciarEscena("07_alias_grupo");
            seleccionarMesaEnSplit(robot, split, 2, true);
            dormir(350);
            focarAhora(robot, btnOps, "Etiquetar grupo / alias", 2500);
            JDialog dlgAlias = abrirMenuYEsperarJOptionPane(robot, btnOps, "Etiquetar grupo / alias...");
            JTextField txtAlias = buscarPrimerTextField(dlgAlias);
            JButton btnOkAlias = buscarBotonEn(dlgAlias, "Aceptar");
            if (btnOkAlias == null) btnOkAlias = buscarBotonEn(dlgAlias, "OK");
            if (txtAlias != null) {
                robot.reemplazarTexto(txtAlias, "Cumpleaños Ana");
                focarAhora(robot, txtAlias, "Alias sanitizado (máx. 40 chars)", 4800);
            }
            if (btnOkAlias != null) {
                robot.clic(btnOkAlias);
            }
            robot.esperar(() -> !dlgAlias.isShowing(), "cierre diálogo alias");
            robot.esperar(() -> seguro(() -> {
                JButton b = buscarBotonMesaEnSplit(split, 2);
                return b != null && b.getToolTipText() != null && b.getToolTipText().contains("Cumpleaños Ana");
            }), "alias visible en tarjeta P-2", 10000);
            dormir(600);
            JButton btnM2Alias = buscarBotonMesaEnSplit(split, 2);
            focarAhora(robot, btnM2Alias, "Alias en tarjeta de mesa", 4200);
            focarAhora(robot, lblCabMesa, "Alias en cabecera, cocina y PWA", 4200);
            dormir(1000);
            cerrarEscena();

            // --- ESCENA 08: NUEVO División equitativa ÷ N en Cobro Multimétodo ---
            iniciarEscena("08_division_n_cobro");
            seleccionarMesaEnSplit(robot, split, 2, true);
            dormir(350);
            JButton btnCobrar = (JButton) robot.campo(split, "btnCobrar");
            focarAhora(robot, btnCobrar, "Abrir Cobro Multimétodo", 2200);
            SwingUtilities.invokeLater(btnCobrar::doClick);
            DialogoCobroPedido dlgCobro = robot.esperarVentana(DialogoCobroPedido.class);
            dormir(700);
            Component btnDivN = buscarPorNombre(dlgCobro, "btnMultiDividirN");
            if (btnDivN != null) {
                focarAhora(robot, btnDivN, "Botón dividir saldo ÷ N", 4800);
            }
            // Aplicar ÷ 2 en vivo sobre el saldo restante (sin IGTF pre-horneado)
            robot.edt(() -> {
                dlgCobro.aplicarDivisionEquitativa(2);
                return null;
            });
            dormir(600);
            Component pnlMulti = buscarPorNombre(dlgCobro, "panelCobroMultimetodo");
            if (pnlMulti != null) {
                focarAhora(robot, pnlMulti, "Cuota exacta 1/2 (sin pre-hornear IGTF)", 6200);
            }
            robot.edt(() -> {
                dlgCobro.dispose();
                return null;
            });
            robot.esperar(() -> !dlgCobro.isShowing(), "cierre diálogo cobro");
            dormir(1000);
            cerrarEscena();

            // --- ESCENA 09: NUEVO Estado opcional "Por limpiar", alertas de rotación y PWA ---
            iniciarEscena("09_por_limpiar_y_alertas");
            robot.clic((Component) robot.campo(sistema, "btnConfig"));
            JTabbedPane tabCfg = (JTabbedPane) robot.campo(sistema, "tabConfigDerecha");
            robot.seleccionarPestaña(tabCfg, "Impresión y Cocina");
            dormir(600);
            JCheckBox chkPorLimpiar = (JCheckBox) robot.campo(sistema, "chkPorLimpiarMesas");
            JTextField txtEsp = (JTextField) robot.campo(sistema, "txtAlertaEsperaMin");
            JTextField txtCta = (JTextField) robot.campo(sistema, "txtAlertaCuentaMin");
            robot.edt(() -> {
                if (tabCfg.getSelectedComponent() instanceof javax.swing.JScrollPane sp) {
                    sp.getVerticalScrollBar().setValue(sp.getVerticalScrollBar().getMaximum());
                }
                return null;
            });
            scrollIntoView(robot, chkPorLimpiar);
            dormir(400);
            robot.edt(() -> { chkPorLimpiar.setSelected(true); return null; });
            focarAhora(robot, chkPorLimpiar, "Activar estado opcional 'Por limpiar'", 5200);
            focarAhora(robot, txtEsp, "Umbral Espera alta (min)", 3200);
            focarAhora(robot, txtCta, "Umbral Cuenta demorada (min)", 3200);
            // Guardar configuración real en BD y cobrar Mesa 3 para ver la tarjeta gris POR LIMPIAR
            new Modelo.ConfiguracionSistemaDao().guardar(Modelo.ConfigClaves.MESA_ESTADO_POR_LIMPIAR, "1");
            irASplit(robot, sistema, split);
            seleccionarSalaEnSplit(robot, split, SALA_PRINCIPAL);
            seleccionarMesaEnSplit(robot, split, 3, true);
            int idPed3 = split.getIdPedidoActivo();
            int idSalaPrinc = (Integer) robot.campo(split, "idSalaSeleccionada");
            // Cobrar pedido #3 en BD para disparar el estado real POR LIMPIAR
            Modelo.PedidosDao dao = new Modelo.PedidosDao();
            dao.actualizarEstadoConCliente(idPed3, "Consumidor Final", "V-00000000", "TRANSFERENCIA");
            robot.edt(() -> { split.refrescarMesasSalaActual(); return null; });
            esperarMesaPorLimpiarEnGrilla(robot, split, 3);
            JButton btnM3Limpiar = buscarBotonMesaEnSplit(split, 3);
            focarAhora(robot, btnM3Limpiar, "P-3 gris 'POR LIMPIAR' (sincronizada con PWA)", 5200);
            // Marcar mesa lista -> vuelve a Libre (verde)
            dao.marcarMesaLista(idSalaPrinc, 3, "admin");
            robot.edt(() -> { split.refrescarMesasSalaActual(); return null; });
            esperarMesaEnGrillaSplit(robot, split, 3, false);
            JButton btnM3Lista = buscarBotonMesaEnSplit(split, 3);
            focarAhora(robot, btnM3Lista, "Marcada lista → Libre", 3800);
            dormir(1000);
            cerrarEscena();

            // --- ESCENA 10: Cierre ---
            iniciarEscena("10_cierre");
            seleccionarMesaEnSplit(robot, split, 2, true);
            focarAhora(robot, btnOps, "Gestión completa de salón", 6000);
            dormir(4000);
            cerrarEscena();

            cerrarFfmpeg(ffmpegProc);
            ffmpegProc = null;
            escribirTimestamps(outDir.resolve("timestamps.json"));
            System.out.println("VIDEO_RAW_OK mkv=" + rawMkv + " bytes=" + Files.size(rawMkv)
                    + " escenas=" + ESCENAS.size());
        } catch (Throwable t) {
            fallo = t;
            t.printStackTrace(System.err);
        } finally {
            if (ffmpegProc != null && ffmpegProc.isAlive()) {
                cerrarFfmpeg(ffmpegProc);
            }
        }
        if (fallo != null) {
            System.exit(1);
        }
        System.exit(0);
    }

    // ---------- Helpers de setup ----------
    private static void irASplit(DiaE2ERobot robot, Sistema sistema, PanelAtencionMesasSplit split) throws Exception {
        robot.edt(() -> {
            JTabbedPane tabs = sistema.getJTabbedPane1();
            tabs.setSelectedIndex(tabs.indexOfTab("Atención Directa (Split)"));
            split.refrescarPlatos(null);
            return null;
        });
        dormir(400);
    }

    private static void prepararNombreRestaurante(DiaE2ERobot robot, Sistema sistema) throws Exception {
        robot.edt(() -> {
            sistema.actualizarNombreRestaurante(NOMBRE_RESTAURANTE);
            sistema.revalidate();
            return null;
        });
    }

    private static void ampliarSalaPrincipalPorUi(DiaE2ERobot robot, Sistema sistema, int mesas) throws Exception {
        robot.clic((Component) robot.campo(sistema, "btnSala"));
        JTable tabla = (JTable) robot.campo(sistema, "tableSala");
        JTextField txtMesas = (JTextField) robot.campo(sistema, "txtMesas");
        JButton btnActualizar = (JButton) robot.campo(sistema, "btnActualizarSala");
        robot.esperar(() -> seguro(() -> tabla.isShowing() && tabla.getRowCount() > 0), "tabla salas visible");
        int fila = robot.filaVistaDeTexto(tabla, 1, SALA_PRINCIPAL);
        if (fila < 0) throw new IllegalStateException("No se encontró la sala: " + SALA_PRINCIPAL);
        robot.clicCelda(tabla, fila, 1);
        dormir(350);
        robot.reemplazarTexto(txtMesas, String.valueOf(mesas));
        robot.clic(btnActualizar);
        dormir(600);
        cerrarPopups(robot);
        robot.esperar(() -> seguro(() -> String.valueOf(mesas).equals(
                String.valueOf(tabla.getModel().getValueAt(tabla.convertRowIndexToModel(fila), 2)))),
                "Sala Principal ampliada a " + mesas + " mesas");
    }

    private static void crearMesonerosPorUi(DiaE2ERobot robot, Sistema sistema) throws Exception {
        robot.clic((Component) robot.campo(sistema, "btnConfig"));
        JTabbedPane tabCfg = (JTabbedPane) robot.campo(sistema, "tabConfigDerecha");
        robot.seleccionarPestaña(tabCfg, "Mesoneros");
        JTextField txtNom = (JTextField) robot.campo(sistema, "txtMesoneroNombre");
        JTextField txtCed = (JTextField) robot.campo(sistema, "txtMesoneroCedula");
        JTextField txtTel = (JTextField) robot.campo(sistema, "txtMesoneroTelefono");
        JTextField txtPin = (JTextField) robot.campo(sistema, "txtMesoneroPin");
        robot.esperar(() -> seguro(() -> txtNom.isShowing()), "pestaña Mesoneros visible");
        JButton btnGuardar = buscarBotonEn(tabCfg.getSelectedComponent(), "Guardar");
        String[][] datos = {
                {"Carlos Pérez", "V-11111111", "0414-1111111", "1111"},
                {"María López", "V-22222222", "0414-2222222", "2222"},
                {"Ana García", "V-33333333", "0414-3333333", "3333"}
        };
        for (String[] m : datos) {
            robot.edt(() -> {
                txtNom.setText(m[0]);
                txtCed.setText(m[1]);
                txtTel.setText(m[2]);
                txtPin.setText(m[3]);
                return null;
            });
            robot.clic(btnGuardar);
            dormir(650);
            cerrarPopups(robot);
        }
    }

    private static void crearPlatosExtraPorUi(DiaE2ERobot robot, Sistema sistema) throws Exception {
        robot.clic((Component) robot.campo(sistema, "btnPlatos"));
        JTextField txtNom = (JTextField) robot.campo(sistema, "txtNombrePlato");
        JTextField txtPrecio = (JTextField) robot.campo(sistema, "txtPrecioPlato");
        JButton btnGuardar = (JButton) robot.campo(sistema, "btnGuardarPlato");
        robot.esperar(() -> seguro(() -> txtNom.isShowing() && btnGuardar.isShowing()), "pestaña Platos visible");
        String[][] platos = {
                {"Pabellón Criollo", "14.00"},
                {"Jugo de Parchita", "3.50"}
        };
        for (String[] p : platos) {
            robot.reemplazarTexto(txtNom, p[0]);
            robot.reemplazarTexto(txtPrecio, p[1]);
            robot.clic(btnGuardar);
            dormir(600);
            cerrarPopups(robot);
            final String nombreEsperado = p[0];
            JTable tbl = (JTable) robot.campo(sistema, "TablePlatos");
            robot.esperar(() -> seguro(() -> {
                for (int r = 0; r < tbl.getRowCount(); r++) {
                    for (int c = 0; c < tbl.getColumnCount(); c++) {
                        Object v = tbl.getValueAt(r, c);
                        if (v != null && v.toString().contains(nombreEsperado)) return true;
                    }
                }
                return false;
            }), "plato creado en TablePlatos: " + nombreEsperado, 10000);
        }
    }

    private static void crearPedidoEnMesa(DiaE2ERobot robot, PanelAtencionMesasSplit split,
            String sala, int numMesa, String mesonero, String[] platos, int[] cants) throws Exception {
        seleccionarSalaEnSplit(robot, split, sala);
        seleccionarMesaEnSplit(robot, split, numMesa, false);
        dormir(300);
        JComboBox<?> cbMes = (JComboBox<?>) robot.campo(split, "cbMesonero");
        robot.edt(() -> {
            for (int i = 0; i < cbMes.getItemCount(); i++) {
                Object it = cbMes.getItemAt(i);
                if (it != null && it.toString().contains(mesonero)) {
                    cbMes.setSelectedIndex(i);
                    break;
                }
            }
            return null;
        });
        for (int i = 0; i < platos.length; i++) {
            for (int k = 0; k < cants[i]; k++) {
                agregarPlatoEnSplit(robot, split, platos[i]);
                dormir(160);
            }
        }
        JButton btnEnviar = (JButton) robot.campo(split, "btnEnviarCocina");
        scrollIntoView(robot, btnEnviar);
        robot.clic(btnEnviar);
        dormir(1200);
        cerrarPopups(robot);
        robot.esperar(() -> seguro(() -> {
            JButton btn = buscarBotonMesaEnSplit(split, numMesa);
            if (btn == null) return false;
            String tip = btn.getToolTipText();
            return tip != null && (tip.startsWith("Ocupada") || tip.startsWith("Cuenta pedida"));
        }), "pedido persistido en " + sala + " Mesa " + numMesa, 12000);
    }

    private static void seleccionarSalaEnSplit(DiaE2ERobot robot, PanelAtencionMesasSplit split, String nombreSala) throws Exception {
        javax.swing.JPanel panelTabs = (javax.swing.JPanel) robot.campo(split, "panelTabsSalas");
        robot.esperar(() -> seguro(() -> panelTabs.isShowing() && buscarBotonSalaEnSplit(panelTabs, nombreSala) != null),
                "pestaña sala en Split: " + nombreSala, 12000);
        JButton btnSala = robot.edt(() -> buscarBotonSalaEnSplit(panelTabs, nombreSala));
        scrollIntoView(robot, btnSala);
        robot.clic(btnSala);
        dormir(500);
    }

    private static JButton buscarBotonSalaEnSplit(javax.swing.JPanel panelTabs, String nombreSala) {
        String buscado = nombreSala.toLowerCase(Locale.ROOT);
        for (Component c : panelTabs.getComponents()) {
            if (c instanceof JButton b && b.getText() != null
                    && b.getText().toLowerCase(Locale.ROOT).contains(buscado)) {
                return b;
            }
        }
        return null;
    }

    private static JButton buscarBotonMesaEnSplit(PanelAtencionMesasSplit split, int numMesa) {
        try {
            javax.swing.JPanel grilla = (javax.swing.JPanel) campoDirecto(split, "panelGrillaMesas");
            for (Component c : grilla.getComponents()) {
                if (c instanceof JButton b && Integer.valueOf(numMesa).equals(b.getClientProperty("numMesa"))) {
                    return b;
                }
            }
        } catch (Exception ignored) {}
        return null;
    }

    private static Object campoDirecto(Object obj, String nombre) throws Exception {
        java.lang.reflect.Field f = obj.getClass().getDeclaredField(nombre);
        f.setAccessible(true);
        return f.get(obj);
    }

    private static JButton esperarMesaEnGrillaSplit(DiaE2ERobot robot, PanelAtencionMesasSplit split,
            int numMesa, Boolean esperaOcupada) throws Exception {
        robot.esperar(() -> seguro(() -> {
            JButton b = buscarBotonMesaEnSplit(split, numMesa);
            if (b == null || !b.isShowing()) return false;
            if (esperaOcupada == null) return true;
            String tip = b.getToolTipText();
            boolean ocupada = tip != null && (tip.startsWith("Ocupada") || tip.startsWith("Cuenta pedida"));
            boolean unida = tip != null && tip.startsWith("Unida físicamente");
            boolean limpiar = tip != null && tip.startsWith("Pendiente por limpiar");
            if (!esperaOcupada) return !ocupada && !unida && !limpiar;
            return ocupada;
        }), "mesa " + numMesa + " en grilla Split (ocupada=" + esperaOcupada + ")", 15000);
        return robot.edt(() -> buscarBotonMesaEnSplit(split, numMesa));
    }

    private static void esperarMesaUnidaEnGrilla(DiaE2ERobot robot, PanelAtencionMesasSplit split, int numMesa) throws Exception {
        robot.esperar(() -> seguro(() -> {
            JButton b = buscarBotonMesaEnSplit(split, numMesa);
            return b != null && b.isShowing() && b.getToolTipText() != null
                    && b.getToolTipText().startsWith("Unida físicamente");
        }), "mesa " + numMesa + " en estado UNIDA", 15000);
        dormir(300);
    }

    private static void esperarMesaPorLimpiarEnGrilla(DiaE2ERobot robot, PanelAtencionMesasSplit split, int numMesa) throws Exception {
        robot.esperar(() -> seguro(() -> {
            JButton b = buscarBotonMesaEnSplit(split, numMesa);
            return b != null && b.isShowing() && b.getToolTipText() != null
                    && b.getToolTipText().startsWith("Pendiente por limpiar");
        }), "mesa " + numMesa + " en estado POR LIMPIAR", 15000);
        dormir(300);
    }

    private static void seleccionarMesaEnSplit(DiaE2ERobot robot, PanelAtencionMesasSplit split,
            int numMesa, boolean esperaOcupada) throws Exception {
        JButton btnMesa = esperarMesaEnGrillaSplit(robot, split, numMesa, esperaOcupada);
        scrollIntoView(robot, btnMesa);
        robot.clic(btnMesa);
        JButton btnOps = (JButton) robot.campo(split, "btnOperacionesMesa");
        robot.esperar(() -> seguro(() -> split.getNumMesaSeleccionada() == numMesa
                && (!esperaOcupada || (split.getIdPedidoActivo() > 0 && btnOps.isEnabled()))),
                "mesa " + numMesa + " seleccionada en Split (ocupada=" + esperaOcupada + ")", 12000);
        dormir(350);
    }

    private static void scrollIntoView(DiaE2ERobot robot, Component comp) {
        if (!(comp instanceof javax.swing.JComponent jc)) return;
        try {
            robot.edt(() -> {
                jc.scrollRectToVisible(new Rectangle(0, 0, Math.max(1, jc.getWidth()), Math.max(1, jc.getHeight())));
                return null;
            });
            dormir(150);
        } catch (Exception ignored) {}
    }

    private static void agregarPlatoEnSplit(DiaE2ERobot robot, PanelAtencionMesasSplit split, String nombrePlato) throws Exception {
        JTable cat = split.getTablaCatalogo();
        robot.esperar(() -> seguro(() -> {
            for (int r = 0; r < cat.getRowCount(); r++) {
                Object v = Tables.valorModelo(cat, r, 1);
                if (v != null && v.toString().contains(nombrePlato)) return true;
            }
            return false;
        }), "plato visible en catálogo Split: " + nombrePlato, 10000);
        int fila = robot.edt(() -> {
            for (int r = 0; r < cat.getRowCount(); r++) {
                Object v = Tables.valorModelo(cat, r, 1);
                if (v != null && v.toString().contains(nombrePlato)) return r;
            }
            return -1;
        });
        robot.clicCelda(cat, fila, 0);
    }

    // ---------- Grabación y menús ----------
    private static void iniciarEscena(String id) {
        escenaActual = new EscenaRec(id, ahoraS());
    }

    private static void cerrarEscena() {
        if (escenaActual != null) {
            escenaActual.finS = ahoraS();
            ESCENAS.add(escenaActual);
            System.out.println("VIDEO_ESCENA_OK " + escenaActual.id
                    + String.format(Locale.US, " (%.1fs, focos=%d)",
                    escenaActual.finS - escenaActual.inicioS, escenaActual.focos.size()));
            escenaActual = null;
        }
    }

    private static void focarAhora(DiaE2ERobot robot, Component comp, String etiqueta, long durMs) {
        if (escenaActual == null || comp == null) return;
        try {
            scrollIntoView(robot, comp);
            Rectangle r = robot.edt(() -> {
                if (!comp.isShowing()) return null;
                Point p = comp.getLocationOnScreen();
                return new Rectangle(p.x, p.y, comp.getWidth(), comp.getHeight());
            });
            if (r == null || r.width <= 0 || r.height <= 0) return;
            double tIni = ahoraS();
            dormir(durMs);
            double tFin = ahoraS();
            escenaActual.focos.add(new Foco(tIni, tFin, r.x, r.y, r.width, r.height, etiqueta));
        } catch (Exception ignored) {}
    }

    private static double ahoraS() {
        return (System.nanoTime() - t0Nanos) / 1_000_000_000.0;
    }

    private static <T extends JDialog> T abrirMenuYEsperar(DiaE2ERobot robot, JButton btnOps,
            String textoItem, Class<T> tipoDlg) throws Exception {
        scrollIntoView(robot, btnOps);
        robot.clic(btnOps);
        dormir(400);
        JMenuItem item = robot.edt(() -> {
            for (Window w : Window.getWindows()) {
                if (!w.isShowing()) continue;
                JMenuItem hallado = buscarMenuItem(w, textoItem);
                if (hallado != null) return hallado;
            }
            return null;
        });
        if (item == null) throw new IllegalStateException("No apareció opción de menú: " + textoItem);
        SwingUtilities.invokeLater(() -> {
            javax.swing.MenuSelectionManager.defaultManager().clearSelectedPath();
            item.doClick();
        });
        T dlg = robot.esperarVentana(tipoDlg);
        dormir(500);
        return dlg;
    }

    private static JDialog abrirMenuYEsperarJOptionPane(DiaE2ERobot robot, JButton btnOps, String textoItem) throws Exception {
        scrollIntoView(robot, btnOps);
        robot.clic(btnOps);
        dormir(400);
        JMenuItem item = robot.edt(() -> {
            for (Window w : Window.getWindows()) {
                if (!w.isShowing()) continue;
                JMenuItem hallado = buscarMenuItem(w, textoItem);
                if (hallado != null) return hallado;
            }
            return null;
        });
        if (item == null) throw new IllegalStateException("No apareció opción de menú: " + textoItem);
        SwingUtilities.invokeLater(() -> {
            javax.swing.MenuSelectionManager.defaultManager().clearSelectedPath();
            item.doClick();
        });
        final JDialog[] hallado = new JDialog[1];
        robot.esperar(() -> seguro(() -> {
            for (Window w : Window.getWindows()) {
                if (w instanceof JDialog d && d.isShowing() && buscarPrimerTextField(d) != null) {
                    hallado[0] = d;
                    return true;
                }
            }
            return false;
        }), "diálogo JOptionPane para " + textoItem, 10000);
        dormir(400);
        return hallado[0];
    }

    private static JTextField buscarPrimerTextField(Component c) {
        if (c instanceof JTextField tf) return tf;
        if (c instanceof Container cont) {
            for (Component h : cont.getComponents()) {
                JTextField hit = buscarPrimerTextField(h);
                if (hit != null) return hit;
            }
        }
        return null;
    }

    private static JMenuItem buscarMenuItem(Component c, String texto) {
        if (c instanceof JMenuItem mi && texto.equals(mi.getText())) return mi;
        if (c instanceof JPopupMenu pm) {
            for (Component h : pm.getComponents()) {
                JMenuItem hit = buscarMenuItem(h, texto);
                if (hit != null) return hit;
            }
        }
        if (c instanceof Container cont) {
            for (Component h : cont.getComponents()) {
                JMenuItem hit = buscarMenuItem(h, texto);
                if (hit != null) return hit;
            }
        }
        return null;
    }

    private static void seleccionarMesaEnCombo(DiaE2ERobot robot, JComboBox<?> combo, String fragmento) throws Exception {
        robot.edt(() -> {
            for (int i = 0; i < combo.getItemCount(); i++) {
                Object it = combo.getItemAt(i);
                if (it != null && it.toString().contains(fragmento)) {
                    combo.setSelectedIndex(i);
                    break;
                }
            }
            return null;
        });
        dormir(350);
    }

    private static void marcarFilaTransferir(DiaE2ERobot robot, JTable tabla, int fila, int cant) throws Exception {
        robot.edt(() -> {
            tabla.setValueAt(Boolean.TRUE, fila, 0);
            tabla.setValueAt(cant, fila, 3);
            return null;
        });
        dormir(350);
    }

    private static JButton buscarBotonEn(Component raiz, String texto) {
        if (raiz instanceof JButton b && texto.equals(b.getText())) return b;
        if (raiz instanceof Container cont) {
            for (Component h : cont.getComponents()) {
                JButton hit = buscarBotonEn(h, texto);
                if (hit != null) return hit;
            }
        }
        return null;
    }

    private static Component buscarPorNombre(Component raiz, String nombre) {
        if (raiz == null) return null;
        if (nombre.equals(raiz.getName())) return raiz;
        if (raiz instanceof Container cont) {
            for (Component h : cont.getComponents()) {
                Component hit = buscarPorNombre(h, nombre);
                if (hit != null) return hit;
            }
        }
        return null;
    }

    private static void cerrarPopups(DiaE2ERobot robot) throws Exception {
        robot.edt(() -> {
            for (Window w : Window.getWindows()) {
                if (w instanceof JDialog d && d.isShowing()) {
                    JButton ok = buscarBotonEn(d, "OK");
                    if (ok != null) ok.doClick();
                    else {
                        JButton aceptar = buscarBotonEn(d, "Aceptar");
                        if (aceptar != null) aceptar.doClick();
                    }
                }
            }
            return null;
        });
    }

    private static void escribirTimestamps(Path destino) throws IOException {
        StringBuilder sb = new StringBuilder();
        sb.append("{\n  \"escenas\": [\n");
        for (int i = 0; i < ESCENAS.size(); i++) {
            EscenaRec e = ESCENAS.get(i);
            sb.append("    {\n")
              .append("      \"id\": \"").append(e.id).append("\",\n")
              .append(String.format(Locale.US, "      \"inicio_s\": %.3f,\n", e.inicioS))
              .append(String.format(Locale.US, "      \"fin_s\": %.3f,\n", e.finS))
              .append("      \"focos\": [");
            for (int j = 0; j < e.focos.size(); j++) {
                Foco f = e.focos.get(j);
                if (j > 0) sb.append(", ");
                sb.append(String.format(Locale.US,
                        "{\"t_inicio\": %.3f, \"t_fin\": %.3f, \"x\": %d, \"y\": %d, \"w\": %d, \"h\": %d, \"etiqueta\": \"%s\"}",
                        f.tInicio, f.tFin, f.x, f.y, f.w, f.h, f.etiqueta.replace("\"", "\\\"")));
            }
            sb.append("]\n    }").append(i + 1 < ESCENAS.size() ? "," : "").append("\n");
        }
        sb.append("  ]\n}\n");
        Files.writeString(destino, sb.toString(), StandardCharsets.UTF_8);
    }

    private static void cerrarFfmpeg(Process proc) {
        try {
            OutputStream os = proc.getOutputStream();
            os.write('q');
            os.flush();
            if (!proc.waitFor(10, TimeUnit.SECONDS)) {
                proc.destroyForcibly();
            }
        } catch (Exception ex) {
            proc.destroyForcibly();
        }
    }

    private static void instalarNimbus() throws Exception {
        for (UIManager.LookAndFeelInfo info : UIManager.getInstalledLookAndFeels()) {
            if ("Nimbus".equals(info.getName())) {
                UIManager.setLookAndFeel(info.getClassName());
                return;
            }
        }
        UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
    }

    private static boolean seguro(java.util.concurrent.Callable<Boolean> c) {
        try { return Boolean.TRUE.equals(c.call()); } catch (Exception ex) { return false; }
    }

    private static void dormir(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); }
    }
}
