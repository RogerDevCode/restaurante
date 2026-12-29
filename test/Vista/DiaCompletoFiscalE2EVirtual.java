package Vista;

import java.awt.Component;
import java.awt.Window;
import java.awt.event.KeyEvent;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

/** Simula un día de servicio en la UI real dentro de Xvfb, con teclado y mouse de Robot. */
public final class DiaCompletoFiscalE2EVirtual {
    private static final BigDecimal TASA_INICIAL = DiaE2EFixture.TASA_INICIAL;
    private static final BigDecimal TASA_NUEVA = DiaE2EFixture.TASA_NUEVA;
    private static final BigDecimal IVA_INICIAL = DiaE2EFixture.IVA_INICIAL;
    private static final BigDecimal IVA_NUEVO = DiaE2EFixture.IVA_NUEVO;
    private static int fase;

    private record PagoUi(String metodo, String moneda, String monto) {}
    private record PedidoUi(String id, String sala, String mesa, String total, String estado, String metodo) {}
    private record TotalesUi(BigDecimal usd, BigDecimal ves) {}

    private DiaCompletoFiscalE2EVirtual() {}

    public static void main(String[] args) throws Exception {
        DiaE2EFixture.exigirBdAislada();
        DiaE2EFixture.Fixture fixture = DiaE2EFixture.nuevo();
        Path directorioE2E = Path.of(System.getenv().getOrDefault("E2E_WORKDIR", System.getProperty("java.io.tmpdir")));
        System.setProperty("user.home", directorioE2E.toString());
        System.setProperty("modo.automatizado", "true");
        System.setProperty("PDF_FACTURAS_DIR", directorioE2E.resolve("facturas").toString());
        Throwable fallo = null;
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            DiaE2ERobot robot = new DiaE2ERobot();
            restaurante.Restaurante.lanzarLogin();
            Vista.FrmLogin login = robot.esperarVentana(Vista.FrmLogin.class);
            maximizar(login);
            robot.reemplazarTexto((JTextField) robot.campo(login, "txtIdentificador"),
                    SeedBaseE2EVirtual.credencialObligatoria("E2E_LOGIN_USERNAME"));
            robot.reemplazarTexto((JTextField) robot.campo(login, "txtPass"),
                    SeedBaseE2EVirtual.credencialObligatoria("E2E_LOGIN_PASSWORD"));
            robot.clic((Component) robot.campo(login, "btnIniciar"));

            Sistema sistema = robot.esperarVentana(Sistema.class);
            maximizar(sistema);
            robot.esperar(() -> sistema.isShowing() && sistema.getBtnAtencionDirecta().isShowing(),
                    "Sistema autenticado disponible en Xvfb");
            jornada(sistema, robot, fixture);
            fase = 99;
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
            System.err.println("E2E_FALLO(" + fase + ") " + fallo.getMessage());
            fallo.printStackTrace(System.err);
            System.exit(1);
            return;
        }
        System.out.println("E2E_OK");
        System.exit(0);
    }

    private static void jornada(Sistema sistema, DiaE2ERobot robot,
            DiaE2EFixture.Fixture fixture) throws Exception {
        fase = 1;
        actualizarTasaEIvaPorInterfaz(sistema, robot, TASA_INICIAL, IVA_INICIAL, false);
        crearSalaPorInterfaz(sistema, robot, fixture);
        crearProductosPorInterfaz(sistema, robot, fixture, IVA_INICIAL);

        fase = 2;
        int combinado = crearPedidoCombinadoInicial(sistema, robot, fixture);
        verificarPedidoEnHistorial(sistema, robot, fixture, combinado,
                "Bs. 2096.00", "$ 52.40", "PENDIENTE");
        verificarDetallesEnPantalla(sistema, robot, combinado, fixture, 1, IVA_INICIAL, TASA_INICIAL,
                Map.of("EX_USD", 1, "EX_VES", 1, "MAS_USD", 1, "MAS_VES", 1, "INC_USD", 1, "INC_VES", 1));

        fase = 3;
        segundaRonda(sistema, robot, fixture, combinado);
        Map<String, PedidoUi> individuales = crearPedidosIndividuales(sistema, robot, fixture);

        fase = 4;
        cobrarSoloVesYSoloUsd(sistema, robot, individuales);
        PedidoUi rechazo = individuales.get("MAS_USD");
        rechazarMontosIncorrectos(sistema, robot, rechazo);
        finalizarCobro(sistema, robot, rechazo, List.of(
                new PagoUi("EFECTIVO_USD", "USD", "11.60")));
        List<PedidoUi> facturasCongeladas = List.of(
                pedidoActual(sistema, robot, Integer.parseInt(individuales.get("EX_VES").id())),
                pedidoActual(sistema, robot, Integer.parseInt(individuales.get("EX_USD").id())),
                pedidoActual(sistema, robot, Integer.parseInt(individuales.get("MAS_USD").id())));

        fase = 5;
        actualizarTasaEIvaPorInterfaz(sistema, robot, TASA_NUEVA, IVA_NUEVO, true);
        verificarFacturasPagadasCongeladas(sistema, robot, facturasCongeladas);
        PedidoUi combinadoRecalculado = pedidoActual(sistema, robot, combinado);
        exigir(contieneMonto(combinadoRecalculado.total(), "Bs. 2738.40")
                        && contieneMonto(combinadoRecalculado.total(), "$ 65.20"),
                "el historial muestra la cuenta abierta recalculada a tasa 42.0000");
        verificarDetallesEnPantalla(sistema, robot, combinado, fixture, 1, IVA_INICIAL, TASA_NUEVA,
                Map.of("EX_USD", 2, "EX_VES", 1, "MAS_USD", 1, "MAS_VES", 2, "INC_USD", 1, "INC_VES", 1));

        finalizarCobro(sistema, robot, individuales.get("MAS_VES"), List.of(
                new PagoUi("EFECTIVO_BS", "VES", "464.00")));
        finalizarCobro(sistema, robot, individuales.get("INC_USD"), List.of(
                new PagoUi("EFECTIVO_USD", "USD", "11.60")));
        finalizarCobro(sistema, robot, individuales.get("INC_VES"), List.of(
                new PagoUi("EFECTIVO_BS", "VES", "464.00")));

        fase = 6;
        finalizarCobro(sistema, robot, pedidoActual(sistema, robot, combinado), List.of(
                new PagoUi("EFECTIVO_BS", "VES", "1369.20"),
                new PagoUi("EFECTIVO_USD", "USD", "32.60")));

        fase = 7;
        PedidoUi posterior = crearPedidoPosteriorCambio(sistema, robot, fixture);
        verificarDetallesEnPantalla(sistema, robot, Integer.parseInt(posterior.id()), fixture, 2, IVA_NUEVO, TASA_NUEVA,
                Map.of("MAS_USD", 1, "INC_VES", 1));
        finalizarCobro(sistema, robot, posterior, List.of(
                new PagoUi("EFECTIVO_BS", "VES", "926.00")));

        fase = 8;
        PedidoUi fuga = crearPedidoDeFuga(sistema, robot, fixture);
        anularCuentaAbierta(sistema, robot, fuga);

        // Totales esperados de la jornada tras las fases combinatorias
        // (tasa 42.0000, IVA 10%): se acumulan flujo a flujo.
        BigDecimal totalBs = new BigDecimal("5783.60");
        int finalizados = 8;
        int anulados = 1;

        fase = 9;
        // 9a TARJETA (Bs) — INC_VES Bs 464.00
        PedidoUi pTarjeta = crearPedidoSimple(sistema, robot, fixture, 2, "INC_VES");
        finalizarCobro(sistema, robot, pTarjeta, List.of(new PagoUi("TARJETA", "VES", "464.00")));
        totalBs = totalBs.add(new BigDecimal("464.00")); finalizados++;
        // 9b PAGO MOVIL (Bs) — MAS_VES Bs 440.00
        PedidoUi pMovil = crearPedidoSimple(sistema, robot, fixture, 3, "MAS_VES");
        finalizarCobro(sistema, robot, pMovil, List.of(new PagoUi("PAGO_MOVIL", "VES", "440.00")));
        totalBs = totalBs.add(new BigDecimal("440.00")); finalizados++;
        // 9c TRANSFERENCIA (Bs) — EX_VES Bs 120.00
        PedidoUi pTransf = crearPedidoSimple(sistema, robot, fixture, 4, "EX_VES");
        finalizarCobro(sistema, robot, pTransf, List.of(new PagoUi("TRANSFERENCIA", "VES", "120.00")));
        totalBs = totalBs.add(new BigDecimal("120.00")); finalizados++;
        // 9d CASHEA — INC_USD $ 11.60 (en Bs 487.20 a tasa 42)
        PedidoUi pCashea = crearPedidoSimple(sistema, robot, fixture, 5, "INC_USD");
        finalizarCobro(sistema, robot, pCashea, List.of(new PagoUi("CASHEA", "VES", "487.20")));
        totalBs = totalBs.add(new BigDecimal("487.20")); finalizados++;
        // 9e Billete USD con vuelto — EX_USD $ 3.00 con chip $ 5
        PedidoUi pBillete = crearPedidoSimple(sistema, robot, fixture, 6, "EX_USD");
        cobrarConBilleteUsd(sistema, robot, pBillete);
        totalBs = totalBs.add(new BigDecimal("126.00")); finalizados++;
        // 9f Cortesia 100% — MAS_USD $ 11.00 (Bs 462.00)
        PedidoUi pCortesia = crearPedidoSimple(sistema, robot, fixture, 7, "MAS_USD");
        cobrarCortesia(sistema, robot, pCortesia);
        totalBs = totalBs.add(new BigDecimal("462.00")); finalizados++;
        // 9g Pre-factura y luego cobro real — EX_VES Bs 120.00 (mesa 8 libre tras la fuga)
        PedidoUi pPre = crearPedidoSimple(sistema, robot, fixture, 8, "EX_VES");
        cobrarConPreFactura(sistema, robot, pPre, List.of(new PagoUi("EFECTIVO_BS", "VES", "120.00")));
        totalBs = totalBs.add(new BigDecimal("120.00")); finalizados++;

        fase = 10;
        anularFacturaCobradaPorF8(sistema, robot, pTarjeta);
        finalizados--; anulados++;
        totalBs = totalBs.subtract(new BigDecimal("464.00"));

        fase = 11;
        flujoSplitSinCambios(sistema, robot, fixture);
        totalBs = totalBs.add(new BigDecimal("464.00")); finalizados++;

        fase = 12;
        flujoVariantesRepetidas(sistema, robot, fixture);
        totalBs = totalBs.add(new BigDecimal("600.60")); finalizados++;

        fase = 13;
        verificarPantallasGerencia(sistema, robot);

        fase = 14;
        verificarJornadaEnHistorial(sistema, robot, fuga, finalizados, anulados, totalBs);
        generarCierreZ(sistema, robot);
        verificarJornadaEnHistorial(sistema, robot, fuga, finalizados, anulados, totalBs);
    }

    private static void actualizarTasaEIvaPorInterfaz(Sistema sistema, DiaE2ERobot robot,
            BigDecimal tasa, BigDecimal iva, boolean exigirDialogoTasa) throws Exception {
        robot.clic((Component) robot.campo(sistema, "btnConfig"));
        int indiceConfig = sistema.getJTabbedPane1().indexOfTab("Configuración");
        if (indiceConfig < 0) indiceConfig = 6;
        int tab = indiceConfig;
        robot.esperar(() -> sistema.getJTabbedPane1().getSelectedIndex() == tab,
                "pestaña de configuración visible");

        JTextField campoTasa = (JTextField) robot.campo(sistema, "txtTasaConfig");
        JTextField campoIva = (JTextField) robot.campo(sistema, "txtIvaConfig");
        JTextField campoNombre = (JTextField) robot.campo(sistema, "txtNombreConfig");
        robot.esperar(() -> !campoNombre.getText().trim().isEmpty()
                        && campoTasa.getText().matches("[0-9]+(?:\\.[0-9]+)?")
                        && campoIva.getText().matches("[0-9]+(?:\\.[0-9]+)?"),
                "ficha de configuración cargada desde la interfaz");
        robot.reemplazarTexto(campoTasa, tasa.toPlainString());
        robot.reemplazarTexto(campoIva, iva.toPlainString());
        exigir(decimalIgual(robot.texto(campoTasa), tasa) && decimalIgual(robot.texto(campoIva), iva),
                "campos de tasa e IVA reciben los valores por teclado");
        JComboBox<?> salida = (JComboBox<?>) robot.campo(sistema, "cbModoSalidaConfig");
        robot.seleccionarCombo(salida, "Tickera Térmica (Directa 80mm)");
        JCheckBox imprimirComanda = (JCheckBox) robot.campo(sistema, "chkImprimirComandaCocina");
        if (robot.edt(imprimirComanda::isSelected)) robot.clic(imprimirComanda);
        // El diálogo solo surge si la tasa difiere de la sembrada/base; cuando
        // coincide (fase 1 con SeedBase a 40.0000) el asistente no pregunta.
        if (exigirDialogoTasa) {
            // Guarde o no el foco la ventana en el primer clic (Xvfb sin WM puede
            // tragarlo), se reintenta hasta ver el diálogo de confirmación.
            boolean dialogoTasa = false;
            AssertionError falloDialogoTasa = null;
            for (int intento = 0; intento < 2 && !dialogoTasa; intento++) {
                falloDialogoTasa = null;
                try {
                    robot.confirmarDialogo("Confirmar cambio de tasa global");
                    dialogoTasa = true;
                } catch (AssertionError e) {
                    falloDialogoTasa = e;
                    robot.clic((Component) robot.campo(sistema, "btnActualizarConfig"));
                }
            }
            if (!dialogoTasa) throw falloDialogoTasa;
        } else {
            robot.confirmarDialogoSiExiste("Confirmar cambio de tasa global", 4_000);
        }
        robot.esperar(() -> decimalIgual(campoTasa.getText(), tasa)
                        && decimalIgual(campoIva.getText(), iva),
                "configuración visible con tasa " + tasa + " e IVA " + iva);
        JComboBox<?> modoGlobal = sistema.getCbModoAtencionGlobal();
        if (modoGlobal != null && !"Opción B (Mapa + Pestañas)".equals(robot.edt(modoGlobal::getSelectedItem))) {
            robot.seleccionarCombo(modoGlobal, "Opción B (Mapa + Pestañas)");
            robot.esperar(() -> "OPCION_B".equals(sistema.getModoAtencionActual()),
                    "modo de atención Opción B activo");
        }
        System.out.println("OK   la UI muestra tasa " + tasa + " e IVA " + iva);
    }

    private static void crearSalaPorInterfaz(Sistema sistema, DiaE2ERobot robot,
            DiaE2EFixture.Fixture fixture) throws Exception {
        robot.clic((Component) robot.campo(sistema, "btnSala"));
        robot.clic((Component) robot.campo(sistema, "btnNuevoSala"));
        JTextField nombre = (JTextField) robot.campo(sistema, "txtNombreSala");
        JTextField mesas = (JTextField) robot.campo(sistema, "txtMesas");
        robot.reemplazarTexto(nombre, fixture.nombreSala());
        robot.reemplazarTexto(mesas, "8");
        robot.clic((Component) robot.campo(sistema, "btnRegistrarSala"));
        JTable tabla = (JTable) robot.campo(sistema, "tableSala");
        robot.esperar(() -> filaPorTexto(tabla, 1, fixture.nombreSala()) >= 0,
                "sala de ocho mesas registrada desde el formulario");
        int fila = robot.filaTablaModelo(tabla, 1, fixture.nombreSala());
        String cantidad = String.valueOf(robot.edt(() -> tabla.getModel().getValueAt(
                tabla.convertRowIndexToModel(fila), 2)));
        exigir("8".equals(cantidad), "la sala de la jornada muestra ocho mesas en la tabla de salas");
    }

    private static void crearProductosPorInterfaz(Sistema sistema, DiaE2ERobot robot,
            DiaE2EFixture.Fixture fixture, BigDecimal iva) throws Exception {
        robot.clic((Component) robot.campo(sistema, "btnPlatos"));
        JTable tabla = (JTable) robot.campo(sistema, "TablePlatos");
        for (String clave : DiaE2EFixture.CLAVES) {
            DiaE2EFixture.ProductoFiscal producto = fixture.productos().get(clave);
            String diagPuntoNuevo = robot.edt(() -> {
                try {
                    javax.swing.JButton btnNuevoReal =
                            (javax.swing.JButton) robot.campo(sistema, "btnNuevoPlato");
                    java.awt.Point loc = btnNuevoReal.getLocationOnScreen();
                    java.awt.Point centro = new java.awt.Point(
                            loc.x + btnNuevoReal.getWidth() / 2, loc.y + btnNuevoReal.getHeight() / 2);
                    java.awt.Point enContenido = new java.awt.Point(centro);
                    javax.swing.SwingUtilities.convertPointFromScreen(enContenido, sistema.getContentPane());
                    Component enPunto = sistema.getContentPane().findComponentAt(enContenido);
                    String extraDiag = "";
                    try {
                        java.awt.Component padreBtn = btnNuevoReal.getParent();
                        extraDiag = " padreSize=" + (padreBtn == null ? "null" : padreBtn.getSize())
                                + " padreLocScreen=" + (padreBtn == null ? "null" : padreBtn.getLocationOnScreen())
                                + " frameSize=" + sistema.getSize()
                                + " frameLoc=" + sistema.getLocationOnScreen()
                                + " enPuntoLocScreen=" + (enPunto == null ? "null" : enPunto.getLocationOnScreen());
                        StringBuilder cadena = new StringBuilder();
                        for (java.awt.Component actual = enPunto; actual != null; actual = actual.getParent()) {
                            cadena.append(" <- ").append(actual.getClass().getSimpleName())
                                    .append(actual.getName() != null ? "(" + actual.getName() + ")" : "")
                                    .append(actual.getBounds());
                            if (cadena.length() > 700) break;
                        }
                        extraDiag += " ancestros=" + cadena;
                        javax.swing.JTable tblPlatosReal =
                                (javax.swing.JTable) robot.campo(sistema, "TablePlatos");
                        extraDiag += " hdrPlatosLocScreen="
                                + tblPlatosReal.getTableHeader().getLocationOnScreen()
                                + " hdrPlatosSize=" + tblPlatosReal.getTableHeader().getSize();
                        java.awt.Component sp4 =
                                (java.awt.Component) robot.campo(sistema, "jScrollPane4");
                        extraDiag += " scrollPlatos=" + (sp4 == null ? "null"
                                : sp4.getBounds() + " locScreen=" + sp4.getLocationOnScreen());
                    } catch (Exception exExtra) {
                        extraDiag = " extraDiagError=" + exExtra;
                    }
                    return "centroPantalla=" + centro + " enPunto="
                            + (enPunto == null ? "null" : enPunto.getClass().getName()
                                    + " name=" + enPunto.getName() + " bounds=" + enPunto.getBounds()
                                    + " visible=" + enPunto.isVisible() + " showing=" + enPunto.isShowing())
                            + " btnBounds=" + btnNuevoReal.getBounds()
                            + " btnLocScreen=" + loc + " btnPadre="
                            + (btnNuevoReal.getParent() == null ? "null" : btnNuevoReal.getParent().getClass().getName())
                            + extraDiag;
                } catch (Exception exDiag) {
                    return "diagError=" + exDiag;
                }
            });
            System.err.println("[PLATO-NUEVO-DIAG] clave=" + clave + " " + diagPuntoNuevo);
            robot.clic((Component) robot.campo(sistema, "btnNuevoPlato"));
            System.err.println("[PLATO-NUEVO] clave=" + clave
                    + " txtId=[" + robot.texto((JTextField) robot.campo(sistema, "txtIdPlato")) + "]"
                    + " txtNombre=[" + robot.texto((JTextField) robot.campo(sistema, "txtNombrePlato")) + "]"
                    + " btnNuevoEnabled=" + robot.edt(() -> ((javax.swing.JButton) robot.campo(sistema, "btnNuevoPlato")).isEnabled())
                    + " btnGuardarEnabled=" + robot.edt(() -> ((javax.swing.JButton) robot.campo(sistema, "btnGuardarPlato")).isEnabled()));
            // Verificar por UI que "Nuevo" limpió la ficha (id y nombre vacíos);
            // un clic virtual perdido bajo Xvfb dejaría el plato anterior cargado
            // y el guardado entraría por la ruta Modificar sobre el registro previo.
            JTextField idPlatoEnNuevo = (JTextField) robot.campo(sistema, "txtIdPlato");
            JTextField nombreEnNuevo = (JTextField) robot.campo(sistema, "txtNombrePlato");
            boolean fichaLimpia = false;
            for (int intentoNuevo = 0; intentoNuevo < 3 && !fichaLimpia; intentoNuevo++) {
                try {
                    robot.esperar(() -> idPlatoEnNuevo.getText().isEmpty()
                                    && nombreEnNuevo.getText().isEmpty(),
                            "ficha limpia tras Nuevo (" + clave + ")", 3_000);
                    fichaLimpia = true;
                } catch (AssertionError errorNuevo) {
                    if (intentoNuevo == 2) throw errorNuevo;
                    robot.clic((Component) robot.campo(sistema, "btnNuevoPlato"));
                }
            }
            JTextField buscar = (JTextField) robot.campo(sistema, "txtBuscarAdminPlatos");
            robot.reemplazarTexto(buscar, "");
            JTextField nombre = (JTextField) robot.campo(sistema, "txtNombrePlato");
            JTextField precio = (JTextField) robot.campo(sistema, "txtPrecioPlato");
            robot.reemplazarTexto(nombre, producto.nombre());
            JComboBox<?> moneda = (JComboBox<?>) robot.campo(sistema, "cbMonedaBasePlato");
            robot.seleccionarCombo(moneda, producto.moneda());
            robot.reemplazarTexto(precio, producto.precio().toPlainString());
            JCheckBox aplica = (JCheckBox) robot.campo(sistema, "chkAplicaIvaPlato");
            JCheckBox incluye = (JCheckBox) robot.campo(sistema, "chkPrecioIncluyeIvaPlato");
            if (robot.edt(aplica::isSelected) != producto.aplicaIva()) robot.clic(aplica);
            if (robot.edt(incluye::isSelected) != producto.incluyeIva()) robot.clic(incluye);
            comprobarDesgloseFicha(sistema, robot, producto, iva);
            // El guardado es asíncrono: el callback exitoso limpia la ficha
            // (LimpiarPlatos). No basta la fila en el modelo de la tabla, porque
            // el formulario refleja los tecleos en vivo sobre la fila visible.
            // Si el clic se pierde, el nombre tecleado permanece: reintentar.
            boolean guardado = false;
            for (int intentoGuardar = 0; intentoGuardar < 3 && !guardado; intentoGuardar++) {
                robot.clic((Component) robot.campo(sistema, "btnGuardarPlato"));
                try {
                    robot.esperar(() -> nombreEnNuevo.getText().isEmpty(),
                            "producto " + clave + " guardado desde ficha (callback limpia la ficha)", 5_000);
                    guardado = true;
                } catch (AssertionError errorGuardar) {
                    if (intentoGuardar == 2) throw errorGuardar;
                }
            }
            System.err.println("[PLATO-GUARDADO] clave=" + clave
                    + " txtId=[" + robot.texto((JTextField) robot.campo(sistema, "txtIdPlato")) + "]"
                    + " txtNombre=[" + robot.texto((JTextField) robot.campo(sistema, "txtNombrePlato")) + "]"
                    + " filas=" + robot.edt(tabla::getRowCount) + " "
                    + robot.edt(() -> {
                        StringBuilder sb = new StringBuilder();
                        for (int f = 0; f < tabla.getRowCount(); f++) {
                            sb.append("vista").append(f)
                                    .append("->id=").append(Tables.valorModelo(tabla, f, 0))
                                    .append(",nombre=[").append(Tables.valorModelo(tabla, f, 1)).append("]; ");
                        }
                        return sb.toString();
                    }));

            // El filtro se dispara en keyReleased y la carga es asíncrona con
            // guarda de versión: un refresco posterior al guardado puede
            // descartar los workers del tecleo. Re-teclear hasta que la fila
            // filtrada aparezca (en uso real, la siguiente tecla re-dispara).
            boolean filtrado = false;
            for (int intentoFiltro = 0; intentoFiltro < 3 && !filtrado; intentoFiltro++) {
                robot.reemplazarTexto(buscar, producto.nombre());
                try {
                    robot.esperar(() -> filaPorTexto(tabla, 1, producto.nombre()) >= 0,
                            "producto " + clave + " filtrado en el catálogo", 5_000);
                    filtrado = true;
                } catch (AssertionError errorFiltro) {
                    System.err.println("[FILTRO] intento=" + intentoFiltro + " clave=" + clave
                            + " buscar=[" + robot.texto(buscar) + "]"
                            + " filas=" + robot.edt(tabla::getRowCount) + " "
                            + robot.edt(() -> {
                                StringBuilder sb = new StringBuilder();
                                for (int f = 0; f < tabla.getRowCount(); f++) {
                                    sb.append("vista").append(f)
                                            .append("->id=").append(Tables.valorModelo(tabla, f, 0))
                                            .append(",nombre=[").append(Tables.valorModelo(tabla, f, 1)).append("]; ");
                                }
                                return sb.toString();
                            })
                            + " nombreEsperado=[" + producto.nombre() + "]");
                    if (intentoFiltro == 2) {
                        // Diagnóstico de fallo: ¿la fila existe sin filtro?
                        robot.reemplazarTexto(buscar, "");
                        Thread.sleep(2_000);
                        System.err.println("[FILTRO-DIAG] sinFiltro filas=" + robot.edt(tabla::getRowCount) + " "
                                + robot.edt(() -> {
                                    StringBuilder sb = new StringBuilder();
                                    for (int f = 0; f < tabla.getRowCount(); f++) {
                                        sb.append("vista").append(f)
                                                .append("->id=").append(Tables.valorModelo(tabla, f, 0))
                                                .append(",nombre=[").append(Tables.valorModelo(tabla, f, 1)).append("]; ");
                                    }
                                    return sb.toString();
                                })
                                + " txtIdPlato=[" + robot.texto(
                                        (JTextField) robot.campo(sistema, "txtIdPlato")) + "]"
                                + " txtNombrePlato=[" + robot.texto(nombre) + "]");
                        throw errorFiltro;
                    }
                }
            }
            int columnaVisible = robot.edt(() -> tabla.getColumnCount() > 0 ? 0 : -1);
            if (columnaVisible < 0) throw new AssertionError("La tabla de platos no tiene columnas visibles.");
            boolean fichaCargada = false;
            AssertionError falloFicha = null;
            int filaVistaUsada = -1;
            for (int intento = 0; intento < 3 && !fichaCargada; intento++) {
                falloFicha = null;
                try {
                    // La fila se re-deduce por intento: el refresco tras guardar
                    // puede reordenar la tabla (vista↔modelo) entre pasos.
                    filaVistaUsada = robot.filaVistaDeTexto(tabla, 1, producto.nombre());
                    if (filaVistaUsada < 0) {
                        throw new AssertionError("Producto " + clave + " no visible en la tabla filtrada");
                    }
                    robot.clicCelda(tabla, filaVistaUsada, columnaVisible);
                    robot.esperar(() -> {
                        try {
                            return producto.nombre().equals(robot.texto(nombre));
                        } catch (Exception errorLectura) {
                            return false;
                        }
                    }, "ficha muestra el producto clicado tras el filtrado (" + clave + ")", 6_000);
                    fichaCargada = true;
                } catch (AssertionError errorClick) {
                    falloFicha = errorClick;
                    int filasVistas = robot.edt(tabla::getRowCount);
                    String filasDump = robot.edt(() -> {
                        StringBuilder b = new StringBuilder();
                        for (int f = 0; f < tabla.getRowCount(); f++) {
                            b.append("vista").append(f)
                                    .append("->id=").append(Tables.valorModelo(tabla, f, 0))
                                    .append(",nombre=").append(Tables.valorModelo(tabla, f, 1)).append("; ");
                        }
                        return b.toString();
                    });
                    System.err.println("[PLATO_CLICK] intento=" + intento + " filaVista=" + filaVistaUsada
                            + " filasVisibles=" + filasVistas + " " + filasDump
                            + "nombreEsperado=" + producto.nombre()
                            + " testa (=nombre)=" + robot.texto(nombre)
                            + " tcId=" + robot.edt(() -> ((JTextField) robot.campo(sistema, "txtIdPlato")).getText()));
                }
            }
            if (!fichaCargada) throw falloFicha;
            String monedaVista = String.valueOf(robot.edt(moneda::getSelectedItem));
            String precioVista = robot.texto(precio);
            exigir(producto.moneda().equalsIgnoreCase(monedaVista),
                    clave + " conserva su moneda principal en la ficha visible (vista=" + monedaVista + ")");
            exigir(decimalIgual(precioVista, producto.precio()),
                    clave + " conserva el precio principal en la ficha visible (esperado=" + producto.precio()
                            + " vista=" + precioVista + ")");
            exigir(robot.edt(aplica::isSelected) == producto.aplicaIva(),
                    clave + " conserva la bandera Aplica IVA");
            exigir(robot.edt(incluye::isSelected) == producto.incluyeIva(),
                    clave + " conserva la bandera Incluye IVA");
        }
    }

    private static void comprobarDesgloseFicha(Sistema sistema, DiaE2ERobot robot,
            DiaE2EFixture.ProductoFiscal producto, BigDecimal iva) throws Exception {
        JLabel precioFinal = (JLabel) robot.campo(sistema, "lblFichaPrecioFinal");
        JLabel base = (JLabel) robot.campo(sistema, "lblFichaBaseImponible");
        JLabel montoIva = (JLabel) robot.campo(sistema, "lblFichaIvaMonto");
        String finalTexto = robot.texto(precioFinal);
        String baseTexto = robot.texto(base);
        String ivaTexto = robot.texto(montoIva);
        String precio = producto.precio().toPlainString();
        if (!producto.aplicaIva()) {
            exigir(baseTexto.contains("EXENTO DE IVA") && ivaTexto.contains("0.00"),
                    producto.clave() + " se presenta como exento en la ficha");
            exigir(finalTexto.contains(precio), producto.clave() + " muestra su precio exento sin recargo");
            return;
        }
        if (producto.incluyeIva()) {
            BigDecimal baseEsperada = producto.precio().multiply(new BigDecimal("100"))
                    .divide(new BigDecimal("100").add(iva), 2, java.math.RoundingMode.HALF_UP);
            BigDecimal ivaEsperado = producto.precio().subtract(baseEsperada);
            exigir(baseTexto.contains(baseEsperada.toPlainString()),
                    producto.clave() + " muestra la base neta del precio con IVA incluido");
            exigir(ivaTexto.contains(ivaEsperado.toPlainString()),
                    producto.clave() + " muestra el IVA extraído del precio incluido");
            exigir(finalTexto.contains(precio), producto.clave() + " no suma IVA dos veces al precio incluido");
        } else {
            BigDecimal ivaEsperado = producto.precio().multiply(iva)
                    .divide(new BigDecimal("100"), 2, java.math.RoundingMode.HALF_UP);
            BigDecimal totalEsperado = producto.precio().add(ivaEsperado);
            exigir(baseTexto.contains(producto.precio().toPlainString()),
                    producto.clave() + " muestra la base antes de IVA");
            exigir(ivaTexto.contains(ivaEsperado.toPlainString()),
                    producto.clave() + " muestra el IVA añadido a la base");
            exigir(finalTexto.contains(totalEsperado.toPlainString()),
                    producto.clave() + " muestra precio final con IVA añadido una sola vez");
        }
    }

    private static int crearPedidoCombinadoInicial(Sistema sistema, DiaE2ERobot robot,
            DiaE2EFixture.Fixture fixture) throws Exception {
        robot.seleccionarMesa(sistema, fixture.nombreSala(), 1);
        for (String clave : DiaE2EFixture.CLAVES) robot.seleccionarPlato(sistema, fixture.productos().get(clave).nombre());
        JTable carrito = (JTable) robot.campo(sistema, "tableMenu");
        verificarCarrito(robot, carrito, fixture,
                Map.of("EX_USD", 1, "EX_VES", 1, "MAS_USD", 1, "MAS_VES", 1, "INC_USD", 1, "INC_VES", 1), IVA_INICIAL);
        robot.clic((Component) robot.campo(sistema, "btnGenerarPedido"));
        PedidoUi pedido = esperarPedido(sistema, robot, fixture, 1, "PENDIENTE");
        return Integer.parseInt(pedido.id());
    }

    private static void segundaRonda(Sistema sistema, DiaE2ERobot robot,
            DiaE2EFixture.Fixture fixture, int idPedido) throws Exception {
        robot.seleccionarMesa(sistema, fixture.nombreSala(), 1, true);
        JTextField idVisible = (JTextField) robot.campo(sistema, "txtIdPedido");
        robot.esperar(() -> String.valueOf(idPedido).equals(idVisible.getText().trim()),
                "mesa ocupada recupera la cuenta de la primera ronda");
        robot.clic((Component) robot.campo(sistema, "btnModificarPedido"));
        JTable carrito = (JTable) robot.campo(sistema, "tableMenu");
        robot.esperar(() -> carrito.getRowCount() == 6, "edición recupera las seis líneas anteriores");
        robot.seleccionarPlato(sistema, fixture.productos().get("EX_USD").nombre());
        robot.seleccionarPlato(sistema, fixture.productos().get("MAS_VES").nombre());
        verificarCarrito(robot, carrito, fixture,
                Map.of("EX_USD", 2, "EX_VES", 1, "MAS_USD", 1, "MAS_VES", 2, "INC_USD", 1, "INC_VES", 1), IVA_INICIAL);
        robot.clic((Component) robot.campo(sistema, "btnGenerarPedido"));
        PedidoUi pedido = esperarPedido(sistema, robot, fixture, 1, "PENDIENTE");
        exigir(pedido.id().equals(String.valueOf(idPedido)), "la segunda ronda conserva el mismo folio de cuenta");
        exigir(contieneMonto(pedido.total(), "Bs. 2680.00") && contieneMonto(pedido.total(), "$ 67.00"),
                "segunda ronda incrementa la cuenta en vez de abrir una nueva");
        verificarDetallesEnPantalla(sistema, robot, idPedido, fixture, 1, IVA_INICIAL, TASA_INICIAL,
                Map.of("EX_USD", 2, "EX_VES", 1, "MAS_USD", 1, "MAS_VES", 2, "INC_USD", 1, "INC_VES", 1));
    }

    private static Map<String, PedidoUi> crearPedidosIndividuales(Sistema sistema,
            DiaE2ERobot robot, DiaE2EFixture.Fixture fixture) throws Exception {
        Map<String, PedidoUi> pedidos = new LinkedHashMap<>();
        for (int i = 0; i < DiaE2EFixture.CLAVES.length; i++) {
            String clave = DiaE2EFixture.CLAVES[i];
            DiaE2EFixture.ProductoFiscal producto = fixture.productos().get(clave);
            int mesa = i + 2;
            robot.seleccionarMesa(sistema, fixture.nombreSala(), mesa);
            robot.seleccionarPlato(sistema, producto.nombre());
            verificarCarrito(robot, (JTable) robot.campo(sistema, "tableMenu"), fixture,
                    Map.of(clave, 1), IVA_INICIAL);
            robot.clic((Component) robot.campo(sistema, "btnGenerarPedido"));
            PedidoUi pedido = esperarPedido(sistema, robot, fixture, mesa, "PENDIENTE");
            exigir(montoPerfil(clave, pedido.total()), clave + " da el total esperado en su moneda equivalente");
            verificarDetallesEnPantalla(sistema, robot, Integer.parseInt(pedido.id()), fixture, mesa, IVA_INICIAL, TASA_INICIAL,
                    Map.of(clave, 1));
            pedidos.put(clave, pedido);
        }
        return Map.copyOf(pedidos);
    }

    private static void cobrarSoloVesYSoloUsd(Sistema sistema, DiaE2ERobot robot,
            Map<String, PedidoUi> pedidos) throws Exception {
        finalizarCobro(sistema, robot, pedidos.get("EX_VES"), List.of(
                new PagoUi("EFECTIVO_BS", "VES", "120.00")));
        finalizarCobro(sistema, robot, pedidos.get("EX_USD"), List.of(
                new PagoUi("EFECTIVO_USD", "USD", "3.00")));
        verificarPagosEnPantalla(sistema, robot, pedidos.get("EX_VES").id(), 3,
                Set.of("EFECTIVO_BS|VES|120.00"));
        verificarPagosEnPantalla(sistema, robot, pedidos.get("EX_USD").id(), 2,
                Set.of("EFECTIVO_USD|USD|3.00"));
    }

    private static void rechazarMontosIncorrectos(Sistema sistema, DiaE2ERobot robot,
            PedidoUi pedido) throws Exception {
        // El cobro va por el modal fiscal: pago corto mantiene Confirmar visible y avisa
        // el saldo pendiente al pulsarlo; el excedido se ajusta al saldo.
        robot.abrirPedidoEnHistorial(sistema, Integer.parseInt(pedido.id()), Integer.parseInt(pedido.mesa()));
        robot.clic((Component) sistema.getBtnFinalizar());
        DialogoCobroPedido modal = esperarModalCobro(robot);
        robot.esperar(modal::isShowing, "modal de cobro visible para rechazo de montos");
        JTextField txtMonto = buscarComponentePorNombre(modal, "txtCobroMonto", JTextField.class);
        JButton btnConfirmar = buscarBotonPorNombre(modal, "btnConfirmarCobro");
        JButton btnUsd = buscarBotonPorNombre(modal, "btnCobroEfectivoUsd");
        JLabel lblSaldo = buscarComponentePorNombre(modal, "lblCobroSaldo", JLabel.class);

        robot.reemplazarTexto(txtMonto, "11.59");
        robot.clic(btnUsd);
        robot.esperar(btnConfirmar::isEnabled, "confirmar permanece habilitado con pago corto");
        exigir(String.valueOf(robot.texto(lblSaldo)).contains("0.01"),
                "el modal señala el saldo restante de 0.01 tras el pago corto");
        JLabel lblEstadoCobro = buscarComponentePorNombre(modal, "lblCobroEstado", JLabel.class);
        robot.clic(btnConfirmar);
        robot.esperar(() -> btnConfirmar.isEnabled() && modal.isShowing(), "pago corto no cierra el modal");
        exigir(String.valueOf(robot.texto(lblEstadoCobro)).toLowerCase().contains("saldo pendiente"),
                "pulsar COBRAR con pago corto avisa que falta saldo");

        JButton btnQuitar = buscarBotonPorNombre(modal, "btnCobroQuitarPago0");
        robot.clic(btnQuitar);

        // Excedido en efectivo: se aplica con vuelto visible y confirmar
        // habilitado (el ajuste al saldo exacto es para métodos sin vuelto).
        robot.reemplazarTexto(txtMonto, "11.61");
        robot.clic(btnUsd);
        JLabel lblVuelto = buscarComponentePorNombre(modal, "lblCobroVuelto", JLabel.class);
        robot.esperar(btnConfirmar::isEnabled, "confirmar habilitado tras el excedido con vuelto");
        exigir(String.valueOf(robot.texto(lblVuelto)).contains("0.01"),
                "el excedido en efectivo muestra el vuelto de 0.01");
        exigir(robot.edt(btnConfirmar::isEnabled),
                "el pago excedido deja la cuenta lista para confirmar");

        btnQuitar = buscarBotonPorNombre(modal, "btnCobroQuitarPago0");
        if (btnQuitar != null) robot.clic(btnQuitar);
        robot.clic(buscarBotonPorNombre(modal, "btnCancelarCobro"));
        robot.esperar(() -> !modal.isShowing(), "modal cerrado tras validar montos");
        System.out.println("OK   validación visible de pago corto y pago excedido antes del monto exacto");
    }

    private static String nombreBotonMetodo(String metodo) {
        return switch (metodo) {
            case "EFECTIVO_USD" -> "btnCobroEfectivoUsd";
            case "EFECTIVO_BS" -> "btnCobroEfectivoBs";
            case "TARJETA" -> "btnCobroTarjeta";
            case "PAGO_MOVIL" -> "btnCobroPagoMovil";
            case "TRANSFERENCIA" -> "btnCobroTransferencia";
            case "CASHEA" -> "btnCobroCashea";
            case "CORTESIA" -> "btnCobroCortesia";
            default -> throw new IllegalArgumentException("método sin botón en modal: " + metodo);
        };
    }

    private static DialogoCobroPedido esperarModalCobro(DiaE2ERobot robot) throws Exception {
        DialogoCobroPedido modal = robot.esperarVentana(DialogoCobroPedido.class);
        robot.esperar(modal::isShowing, "modal de cobro visible");
        // Desde f7d0192 el dialogo abre en MULTIMETODO por defecto; los flujos de
        // este robot ejercitan la pantalla CLASICO (botones btnCobro*), asi que
        // se selecciona con el selector rapido A/B/C si hace falta.
        if (!"CLASICO".equals(robot.edt(modal::getModoCobroActual))) {
            JButton btnClasic = buscarBotonPorNombre(modal, "btnModoCobroA");
            if (btnClasic != null) {
                robot.clic(btnClasic);
                robot.esperar(() -> "CLASICO".equals(modal.getModoCobroActual()),
                        "pantalla CLASICO seleccionada en el modal de cobro");
            }
        }
        return modal;
    }

    private static JButton buscarBotonPorNombre(java.awt.Container contenedor, String nombre) {
        return buscarComponentePorNombre(contenedor, nombre, JButton.class);
    }

    private static <T extends Component> T buscarComponentePorNombre(java.awt.Container contenedor,
            String nombre, Class<T> tipo) {
        for (Component comp : contenedor.getComponents()) {
            if (tipo.isInstance(comp) && nombre.equals(comp.getName())) return tipo.cast(comp);
            if (comp instanceof java.awt.Container hijo) {
                T encontrado = buscarComponentePorNombre(hijo, nombre, tipo);
                if (encontrado != null) return encontrado;
            }
        }
        return null;
    }

    private static void finalizarCobro(Sistema sistema, DiaE2ERobot robot,
            PedidoUi pedido, List<PagoUi> pagos) throws Exception {
        if (pagos.isEmpty()) throw new IllegalArgumentException("El cobro requiere al menos un medio.");
        robot.abrirPedidoEnHistorial(sistema, Integer.parseInt(pedido.id()), Integer.parseInt(pedido.mesa()));
        robot.esperar(() -> sistema.getBtnFinalizar().isEnabled(), "botón Finalizar habilitado");
        robot.clic((Component) sistema.getBtnFinalizar());
        DialogoCobroPedido modal = esperarModalCobro(robot);
        JTextField txtMonto = buscarComponentePorNombre(modal, "txtCobroMonto", JTextField.class);
        for (int i = 0; i < pagos.size(); i++) {
            PagoUi pago = pagos.get(i);
            JButton btnMetodo = buscarBotonPorNombre(modal, nombreBotonMetodo(pago.metodo()));
            if (btnMetodo == null) {
                throw new AssertionError("sin botón de método " + pago.metodo() + " en el modal");
            }
            if (i < pagos.size() - 1) {
                robot.reemplazarTexto(txtMonto, pago.monto());
            }
            robot.clic(btnMetodo);
        }
        JButton btnConfirmar = buscarBotonPorNombre(modal, "btnConfirmarCobro");
        robot.esperar(btnConfirmar::isEnabled, "confirmar habilitado con la cuenta cubierta");
        robot.clic(btnConfirmar);
        robot.esperar(() -> !modal.isShowing(), "modal cerrado tras el cobro");
        // Desde 6454d04 (21/12) el cobro exitoso vuelve a Inicio (pestaña "Panel"),
        // no al mapa de Mesas.
        int tabPanel = sistema.getJTabbedPane1().indexOfTab("Panel");
        robot.esperar(() -> sistema.getJTabbedPane1().getSelectedIndex() == tabPanel,
                "la UI vuelve a Inicio (Panel) después de finalizar el cobro");
        PedidoUi actualizado = esperarPedidoPorId(sistema, robot,
                Integer.parseInt(pedido.id()), "FINALIZADO");
        exigir(actualizado.id().equals(pedido.id()), "pedido " + pedido.id() + " figura FINALIZADO en el historial");
        verificarPagosEnPantalla(sistema, robot, pedido.id(), Integer.parseInt(pedido.mesa()),
                firmasPago(pagos));
    }


    private static PedidoUi crearPedidoSimple(Sistema sistema, DiaE2ERobot robot,
            DiaE2EFixture.Fixture fixture, int mesa, String clave) throws Exception {
        robot.seleccionarMesa(sistema, fixture.nombreSala(), mesa);
        robot.seleccionarPlato(sistema, fixture.productos().get(clave).nombre());
        robot.clic((Component) robot.campo(sistema, "btnGenerarPedido"));
        return esperarPedido(sistema, robot, fixture, mesa, "PENDIENTE");
    }

    private static JButton buscarBotonPorTexto(java.awt.Container contenedor, String texto) {
        for (Component comp : contenedor.getComponents()) {
            if (comp instanceof JButton boton && boton.getText() != null
                    && boton.getText().trim().equalsIgnoreCase(texto)) {
                return boton;
            }
            if (comp instanceof java.awt.Container hijo) {
                JButton encontrado = buscarBotonPorTexto(hijo, texto);
                if (encontrado != null) return encontrado;
            }
        }
        return null;
    }

    private static void cobrarConBilleteUsd(Sistema sistema, DiaE2ERobot robot, PedidoUi pedido) throws Exception {
        robot.abrirPedidoEnHistorial(sistema, Integer.parseInt(pedido.id()), Integer.parseInt(pedido.mesa()));
        robot.clic((Component) sistema.getBtnFinalizar());
        DialogoCobroPedido modal = esperarModalCobro(robot);
        JButton chip5 = buscarBotonPorTexto(modal, "$ 5");
        if (chip5 == null) throw new AssertionError("sin chip de billete $ 5 en el modal");
        robot.clic(chip5);
        JLabel lblVuelto = buscarComponentePorNombre(modal, "lblCobroVuelto", JLabel.class);
        robot.esperar(() -> {
            try {
                return String.valueOf(robot.texto(lblVuelto)).contains("2.00");
            } catch (Exception e) {
                return false;
            }
        }, "el vuelto del billete de $ 5 sobre $ 3.00 es visible");
        JButton btnConfirmar = buscarBotonPorNombre(modal, "btnConfirmarCobro");
        robot.esperar(btnConfirmar::isEnabled, "confirmar habilitado tras aplicar el billete");
        robot.clic(btnConfirmar);
        robot.esperar(() -> !modal.isShowing(), "modal cerrado tras cobro con billete");
        esperarPedidoPorId(sistema, robot, Integer.parseInt(pedido.id()), "FINALIZADO");
        verificarPagosEnPantalla(sistema, robot, pedido.id(), Integer.parseInt(pedido.mesa()),
                Set.of("EFECTIVO_USD|USD|3.00"));
    }

    private static void cobrarCortesia(Sistema sistema, DiaE2ERobot robot, PedidoUi pedido) throws Exception {
        robot.abrirPedidoEnHistorial(sistema, Integer.parseInt(pedido.id()), Integer.parseInt(pedido.mesa()));
        robot.clic((Component) sistema.getBtnFinalizar());
        DialogoCobroPedido modal = esperarModalCobro(robot);
        robot.clic(buscarBotonPorNombre(modal, "btnCobroCortesia"));
        robot.llenarDialogoInput("Cortesía", "Test E2E - autorizado por Gerencia");
        // La cortesía en el modal ejecuta el cierre directo tras confirmar el
        // motivo: no hay paso COBRAR posterior (igual que en CobrosTodosModosABC).
        robot.esperar(() -> !modal.isShowing(), "modal cerrado tras la cortesía");
        PedidoUi fin = esperarPedidoPorId(sistema, robot, Integer.parseInt(pedido.id()), "FINALIZADO");
        exigir(fin.id().equals(pedido.id()), "la cortesía finaliza la factura #" + pedido.id());
    }

    private static void cobrarConPreFactura(Sistema sistema, DiaE2ERobot robot,
            PedidoUi pedido, List<PagoUi> pagos) throws Exception {
        robot.abrirPedidoEnHistorial(sistema, Integer.parseInt(pedido.id()), Integer.parseInt(pedido.mesa()));
        robot.clic((Component) sistema.getBtnFinalizar());
        DialogoCobroPedido modal = esperarModalCobro(robot);
        robot.clic(buscarBotonPorNombre(modal, "btnCobroPreFactura"));
        Thread.sleep(500);
        robot.tecla(KeyEvent.VK_ENTER); // descarta la confirmación de la pre-factura
        robot.esperar(modal::isShowing, "el modal sigue abierto tras emitir la pre-factura");
        JTextField txtMonto = buscarComponentePorNombre(modal, "txtCobroMonto", JTextField.class);
        for (int i = 0; i < pagos.size(); i++) {
            if (i < pagos.size() - 1) robot.reemplazarTexto(txtMonto, pagos.get(i).monto());
            robot.clic(buscarBotonPorNombre(modal, nombreBotonMetodo(pagos.get(i).metodo())));
        }
        JButton btnConfirmar = buscarBotonPorNombre(modal, "btnConfirmarCobro");
        robot.esperar(btnConfirmar::isEnabled, "confirmar habilitado tras la pre-factura");
        robot.clic(btnConfirmar);
        robot.esperar(() -> !modal.isShowing(), "modal cerrado tras cobrar con pre-factura previa");
        esperarPedidoPorId(sistema, robot, Integer.parseInt(pedido.id()), "FINALIZADO");
        verificarPagosEnPantalla(sistema, robot, pedido.id(), Integer.parseInt(pedido.mesa()),
                firmasPago(pagos));
    }

    private static void anularFacturaCobradaPorF8(Sistema sistema, DiaE2ERobot robot,
            PedidoUi pedido) throws Exception {
        robot.irAHistorialPedidos(sistema);
        robot.tecla(KeyEvent.VK_F8);
        DialogoAnulacionAsistida diag = robot.esperarVentana(DialogoAnulacionAsistida.class);
        JTextField txtId = (JTextField) robot.campo(diag, "txtIdDocumento");
        JTextField txtMotivo = (JTextField) robot.campo(diag, "txtMotivo");
        JButton btnAnular = (JButton) robot.campo(diag, "btnConfirmarAnular");
        robot.reemplazarTexto(txtId, pedido.id());
        Thread.sleep(400);
        robot.esperar(btnAnular::isEnabled, "botón Anular habilitado con la factura cobrada");
        robot.reemplazarTexto(txtMotivo, "Reversión E2E de factura cobrada");
        robot.clic(btnAnular);
        robot.confirmarDialogo("Confirmar Anulación");
        robot.confirmarDialogo("Anulación Exitosa");
        robot.esperar(() -> !diag.isShowing(), "diálogo de anulación cerrado");
        PedidoUi anulada = esperarPedidoPorId(sistema, robot, Integer.parseInt(pedido.id()), "ANULADO");
        exigir(anulada.estado().equals("ANULADO"),
                "la factura cobrada #" + pedido.id() + " figura ANULADA con reversión en caja");
    }

    private static List<JButton> obtenerBotonesMesaSplit(java.awt.Container raiz) {
        List<JButton> lista = new java.util.ArrayList<>();
        buscarBotonesMesaSplitRecursivo(raiz, lista);
        return lista;
    }

    private static void buscarBotonesMesaSplitRecursivo(Component comp, List<JButton> lista) {
        if (comp instanceof JButton boton && boton.getClientProperty("numMesa") != null) {
            lista.add(boton);
        } else if (comp instanceof java.awt.Container contenedor) {
            for (Component hijo : contenedor.getComponents()) buscarBotonesMesaSplitRecursivo(hijo, lista);
        }
    }

    private static JButton botonMesaSplit(DiaE2ERobot robot, PanelAtencionMesasSplit split, int mesa) throws Exception {
        List<JButton> botones = obtenerBotonesMesaSplit(split);
        for (JButton b : botones) {
            Object prop = b.getClientProperty("numMesa");
            if (prop != null && String.valueOf(prop).equals(String.valueOf(mesa))) return b;
        }
        throw new AssertionError("sin botón de mesa " + mesa + " en split (" + botones.size() + " botones)");
    }

    private static JButton buscarBotonPorTextoContiene(java.awt.Container contenedor, String fragmento) {
        for (Component comp : contenedor.getComponents()) {
            if (comp instanceof JButton boton && boton.getText() != null
                    && boton.getText().contains(fragmento)) {
                return boton;
            }
            if (comp instanceof java.awt.Container hijo) {
                JButton encontrado = buscarBotonPorTextoContiene(hijo, fragmento);
                if (encontrado != null) return encontrado;
            }
        }
        return null;
    }

    private static void irASalaEnSplit(Sistema sistema, DiaE2ERobot robot,
            PanelAtencionMesasSplit split, String nombreSala) throws Exception {
        JButton btnSala = buscarBotonPorTextoContiene(split, nombreSala);
        if (btnSala == null) {
            throw new AssertionError("sin botón de sala '" + nombreSala + "' en split; botones mesa="
                    + obtenerBotonesMesaSplit(split).size());
        }
        robot.clic(btnSala);
        robot.esperar(() -> obtenerBotonesMesaSplit(split).size() >= 8,
                "grilla de 8 mesas de la sala del fixture cargada en split");
    }

    private static void flujoSplitSinCambios(Sistema sistema, DiaE2ERobot robot,
            DiaE2EFixture.Fixture fixture) throws Exception {
        JComboBox<?> modo = sistema.getCbModoAtencionGlobal();
        robot.seleccionarComboPorIndice(modo, 2); // OPCION_C
        robot.clic(sistema.getBtnAtencionDirecta());
        robot.esperar(() -> "OPCION_C".equals(sistema.getModoAtencionActual()), "modo OPCION_C activo");
        PanelAtencionMesasSplit split = sistema.getPanelSplitScreen();
        robot.esperar(() -> split != null && split.isShowing(), "panel split visible");
        irASalaEnSplit(sistema, robot, split, fixture.nombreSala());

        // Mesa 2 libre (cobrada en 9a): comanda nueva con INC_VES y envío.
        robot.clic(botonMesaSplit(robot, split, 2));
        robot.esperar(() -> split.getTablaCatalogo() != null && split.getTablaCatalogo().getRowCount() >= 1,
                "catálogo split cargado");
        String nombreIncVes = fixture.productos().get("INC_VES").nombre();
        int filaCat = robot.filaVistaDeTexto(split.getTablaCatalogo(), 1, nombreIncVes);
        int colVista = robot.edt(() -> split.getTablaCatalogo().convertColumnIndexToView(1));
        robot.clicCelda(split.getTablaCatalogo(), filaCat, colVista);
        Thread.sleep(400);
        robot.confirmarDialogoSiExiste("Variantes del plato", 400);
        robot.esperar(() -> split.getCantidadItemsEnCarrito() >= 1, "ítem en carrito split");
        robot.clic(split.getBtnEnviarCocina());
        robot.esperar(() -> split.getIdPedidoActivo() > 0, "pedido persistido desde split");
        int idSplit = split.getIdPedidoActivo();

        // Recargar la mesa ocupada pasando antes por una libre (patrón del
        // driver de fixes): el split no recarga al re-clicar la misma mesa.
        robot.clic(botonMesaSplit(robot, split, 3));
        robot.esperar(() -> split.getCantidadItemsEnCarrito() == 0, "mesa libre: carrito vacío");
        robot.clic(botonMesaSplit(robot, split, 2));
        robot.esperar(() -> split.getIdPedidoActivo() == idSplit && split.getCantidadItemsEnCarrito() >= 1,
                "cuenta persistida recargada sin cambios");
        robot.esperar(split.getBtnCobrar()::isEnabled, "botón Cobrar habilitado tras recargar");
        robot.clic(split.getBtnCobrar());
        // El envío previo al modal es asíncrono: el botón se deshabilita
        // mientras guarda. Solo si no arrancó ni apareció el modal se
        // reintenta una vez vía doClick (nunca dos envíos en vuelo).
        boolean modalOEnProceso = false;
        for (int i = 0; i < 12 && !modalOEnProceso; i++) {
            Thread.sleep(500);
            modalOEnProceso = robot.edt(() -> !split.getBtnCobrar().isEnabled()
                    || java.util.Arrays.stream(Window.getWindows()).anyMatch(
                            w -> w.isShowing() && w instanceof DialogoCobroPedido));
        }
        if (!modalOEnProceso) {
            robot.edt(() -> { split.getBtnCobrar().doClick(); return null; });
        }
        Thread.sleep(400);
        // Cerrar hoja de atajos si un atajo global la abrió durante el flujo.
        robot.edt(() -> {
            for (Window w : Window.getWindows()) {
                if (w.isShowing() && w.getClass().getSimpleName().contains("Atajo")) w.dispose();
            }
            return null;
        });
        DialogoCobroPedido modal = esperarModalCobro(robot);
        robot.clic(buscarBotonPorNombre(modal, "btnCobroEfectivoBs"));
        JButton btnConfirmar = buscarBotonPorNombre(modal, "btnConfirmarCobro");
        robot.esperar(btnConfirmar::isEnabled, "confirmar habilitado en cobro split sin cambios");
        robot.clic(btnConfirmar);
        robot.esperar(() -> !modal.isShowing(), "modal cerrado tras cobro split sin cambios");
        esperarPedidoPorId(sistema, robot, idSplit, "FINALIZADO");
        System.out.println("OK   split cobró sin cambios (D1) y el pedido #" + idSplit + " quedó FINALIZADO");
    }

    private static void confirmarDialogoSeleccionVariante(DiaE2ERobot robot) throws Exception {
        javax.swing.JDialog dialogo = robot.esperarDialogo("Selección");
        List<JComboBox> combos = new java.util.ArrayList<>();
        DiaE2ERobot.recolectarComponentes(dialogo, JComboBox.class, combos);
        if (combos.isEmpty()) throw new AssertionError("sin selector UNICA/MULTIPLE en el diálogo de selección");
        robot.seleccionarCombo(combos.get(0), "UNICA");
        List<JButton> botones = new java.util.ArrayList<>();
        DiaE2ERobot.recolectarComponentes(dialogo, JButton.class, botones);
        JButton aceptar = null;
        for (JButton b : botones) {
            String t = b.getText() == null ? "" : b.getText();
            if (t.contains("Aceptar") || t.contains("OK") || t.contains("Confirmar")) { aceptar = b; break; }
        }
        if (aceptar != null) robot.clic(aceptar); else robot.tecla(KeyEvent.VK_ENTER);
        robot.esperar(() -> !dialogo.isShowing(), "diálogo de selección cerrado");
    }

    private static String crearPlatoConVariantes(Sistema sistema, DiaE2ERobot robot,
            DiaE2EFixture.Fixture fixture) throws Exception {
        String nombreVar = "DIAVAR" + fixture.sufijo();
        robot.clic((Component) robot.campo(sistema, "btnPlatos"));
        JTable tabla = (JTable) robot.campo(sistema, "TablePlatos");
        robot.clic((Component) robot.campo(sistema, "btnNuevoPlato"));
        JTextField txtId = (JTextField) robot.campo(sistema, "txtIdPlato");
        JTextField txtNombre = (JTextField) robot.campo(sistema, "txtNombrePlato");
        robot.esperar(() -> txtId.getText().isEmpty() && txtNombre.getText().isEmpty(),
                "ficha limpia para el plato con variantes", 5_000);
        robot.reemplazarTexto(txtNombre, nombreVar);
        JComboBox<?> moneda = (JComboBox<?>) robot.campo(sistema, "cbMonedaBasePlato");
        robot.seleccionarCombo(moneda, "USD");
        robot.reemplazarTexto((JTextField) robot.campo(sistema, "txtPrecioPlato"), "6.50");
        JCheckBox aplica = (JCheckBox) robot.campo(sistema, "chkAplicaIvaPlato");
        if (!robot.edt(aplica::isSelected)) robot.clic(aplica);
        JCheckBox incluye = (JCheckBox) robot.campo(sistema, "chkPrecioIncluyeIvaPlato");
        if (robot.edt(incluye::isSelected)) robot.clic(incluye);
        robot.clic((Component) robot.campo(sistema, "btnGuardarPlato"));
        robot.esperar(() -> {
            try {
                return robot.filaVistaDeTexto(tabla, 1, nombreVar) >= 0;
            } catch (Exception e) {
                return false;
            }
        }, "plato con variantes visible en la tabla");
        int fila = robot.filaVistaDeTexto(tabla, 1, nombreVar);
        int colVista = robot.edt(() -> tabla.convertColumnIndexToView(1));
        robot.clicCelda(tabla, fila, colVista);
        robot.esperar(() -> {
            try {
                return !robot.texto(txtId).trim().isEmpty();
            } catch (Exception e) {
                return false;
            }
        }, "código del plato con variantes cargado");

        robot.clic((Component) robot.campo(sistema, "btnConfigurarVariantes"));
        DialogoConfigurarVariantes dlg = robot.esperarVentana(DialogoConfigurarVariantes.class);
        robot.reemplazarTexto((JTextField) robot.campo(dlg, "txtNombreGrupo"), "Tamaño");
        javax.swing.JRadioButton rbUnica = (javax.swing.JRadioButton) robot.campo(dlg, "rbUnica");
        if (!robot.edt(rbUnica::isSelected)) {
            robot.clic(rbUnica);
        }
        robot.clic((Component) robot.campo(dlg, "btnGuardarGrupo"));
        JTable tblGrupos = (JTable) robot.campo(dlg, "tblGrupos");
        robot.esperar(() -> tblGrupos.getModel().getRowCount() >= 1
                && "Tamaño".equals(String.valueOf(tblGrupos.getModel().getValueAt(0, 0))), "grupo Tamaño creado");
        robot.clicCelda(tblGrupos, 0, 0);
        robot.reemplazarTexto((JTextField) robot.campo(dlg, "txtOpcionesRapidas"), "Personal, Familiar");
        robot.clic((Component) robot.campo(dlg, "btnAgregarOpcionesRapidas"));
        JTable tblOpciones = (JTable) robot.campo(dlg, "tblOpciones");
        robot.esperar(() -> tblOpciones.getModel().getRowCount() >= 2, "opciones Personal y Familiar creadas", 10_000);
        robot.clic((Component) robot.campo(dlg, "btnCerrar"));
        robot.esperar(() -> !dlg.isShowing(), "modal Configurar Variantes cerrado");
        return nombreVar;
    }

    private static void seleccionarRadioVariante(DiaE2ERobot robot, String texto) throws Exception {
        javax.swing.JDialog dialogo = robot.esperarDialogo("Variantes del plato");
        javax.swing.JRadioButton radio = null;
        List<javax.swing.JRadioButton> radios = new java.util.ArrayList<>();
        DiaE2ERobot.recolectarComponentes(dialogo, javax.swing.JRadioButton.class, radios);
        for (javax.swing.JRadioButton rb : radios) {
            if (rb.getText() != null && rb.getText().contains(texto)) { radio = rb; break; }
        }
        if (radio == null) throw new AssertionError("sin radio de variante '" + texto + "' en el diálogo");
        robot.clic(radio);
        try {
            robot.clicarBotonEnDialogo("Variantes del plato", "Aceptar");
        } catch (AssertionError sinAceptar) {
            robot.tecla(KeyEvent.VK_ENTER);
        }
        robot.esperar(() -> !dialogo.isShowing(), "diálogo de variantes cerrado");
    }

    private static void flujoVariantesRepetidas(Sistema sistema, DiaE2ERobot robot,
            DiaE2EFixture.Fixture fixture) throws Exception {
        String nombreVar = crearPlatoConVariantes(sistema, robot, fixture);
        // crearPlatoConVariantes navega a la pestaña Platos: volver a la pantalla
        // dividida antes de exigir que el split esté visible (fix fase 12, 15/12/2026).
        robot.clic(sistema.getBtnAtencionDirecta());
        PanelAtencionMesasSplit split = sistema.getPanelSplitScreen();
        robot.esperar(() -> split != null && split.isShowing(), "split visible tras volver de Platos");
        robot.esperar(() -> "OPCION_C".equals(sistema.getModoAtencionActual()) && split != null && split.isShowing(),
                "split activo para comandar variantes");
        irASalaEnSplit(sistema, robot, split, fixture.nombreSala());
        JButton btnMesa3 = botonMesaSplit(robot, split, 3);
        robot.clic(btnMesa3);
        robot.esperar(() -> split.getTablaCatalogo() != null && split.getTablaCatalogo().getRowCount() >= 1,
                "catálogo split cargado para variantes");
        JTable catalogo = split.getTablaCatalogo();
        for (String opcion : new String[]{"Personal", "Familiar"}) {
            int fila = robot.filaVistaDeTexto(catalogo, 1, nombreVar);
            int colVista = robot.edt(() -> catalogo.convertColumnIndexToView(1));
            robot.clicCelda(catalogo, fila, colVista);
            seleccionarRadioVariante(robot, opcion);
            Thread.sleep(400);
        }
        robot.esperar(() -> split.getCantidadItemsEnCarrito() >= 2,
                "dos líneas del mismo plato con variantes distintas en el carrito");
        robot.clic(split.getBtnEnviarCocina());
        robot.esperar(() -> split.getIdPedidoActivo() > 0, "comanda de variantes persistida");
        int idVar = split.getIdPedidoActivo();

        // El detalle de la cuenta muestra ambas variantes en líneas separadas.
        // La carga es asíncrona (SwingWorker): se espera hasta ver ambos textos.
        robot.abrirPedidoEnHistorial(sistema, idVar, 3);
        JTable detalles = (JTable) robot.campo(sistema, "tableFinalizar");
        robot.esperar(() -> {
            try {
                String textos = robot.edt(() -> {
                    StringBuilder sb = new StringBuilder();
                    for (int f = 0; f < detalles.getModel().getRowCount(); f++) {
                        for (int c = 0; c < detalles.getModel().getColumnCount(); c++) {
                            sb.append(detalles.getModel().getValueAt(f, c)).append(' ');
                        }
                        sb.append('\n');
                    }
                    return sb.toString();
                });
                return textos.contains("Personal") && textos.contains("Familiar");
            } catch (Exception ex) {
                return false;
            }
        }, "el detalle muestra el mismo plato con variantes Personal y Familiar como líneas separadas");

        PedidoUi pedidoVar = esperarPedidoPorId(sistema, robot, idVar, "PENDIENTE");
        // El cobro por modal retorna al mapa (modo B); restaurar B antes de cobrar
        // (igual que las fases 9) en vez de esperar el mapa estando en split.
        robot.seleccionarCombo(sistema.getCbModoAtencionGlobal(), "Opción B (Mapa + Pestañas)");
        robot.esperar(() -> "OPCION_B".equals(sistema.getModoAtencionActual()), "modo OPCION_B para el cobro de variantes");
        finalizarCobro(sistema, robot, pedidoVar, List.of(new PagoUi("EFECTIVO_USD", "USD", "14.30")));

        // Volver al modo B (mapa) para el cierre de la jornada.
        robot.seleccionarCombo(sistema.getCbModoAtencionGlobal(), "Opción B (Mapa + Pestañas)");
        robot.esperar(() -> "OPCION_B".equals(sistema.getModoAtencionActual()), "modo OPCION_B restaurado");
    }

    private static void verificarPantallasGerencia(Sistema sistema, DiaE2ERobot robot) throws Exception {
        robot.clic((Component) robot.campo(sistema, "btnDashboard"));
        int idxDash = robot.edt(() -> sistema.getJTabbedPane1().indexOfTab("Dashboard"));
        robot.esperar(() -> sistema.getJTabbedPane1().getSelectedIndex() == idxDash,
                "panel de gerencia (Dashboard) visible");
        robot.irAHistorialPedidos(sistema);
        JButton btnLibro = (JButton) robot.campo(sistema, "btnLibroVentasSeniat");
        robot.esperar(btnLibro::isShowing, "botón Libro de Ventas visible en historial");
        // El botón vive en x=1185 del panel de historial: fuera del viewport a 1366px.
        // Se desplaza el viewport ancestro para que el clic real caiga sobre el botón.
        robot.edt(() -> {
            java.awt.Container ancestro = btnLibro.getParent();
            while (ancestro != null) {
                if (ancestro instanceof javax.swing.JViewport vp && vp.getView() instanceof java.awt.Component vista) {
                    java.awt.Point p = javax.swing.SwingUtilities.convertPoint(btnLibro, 0, 0, vista);
                    int maxX = Math.max(0, vista.getWidth() - vp.getWidth());
                    int maxY = Math.max(0, vista.getHeight() - vp.getHeight());
                    vp.setViewPosition(new java.awt.Point(Math.min(p.x, maxX), Math.min(p.y, maxY)));
                }
                ancestro = ancestro.getParent();
            }
            return null;
        });
        robot.clic(btnLibro);
        DialogoLibroVentas libro = robot.esperarVentana(DialogoLibroVentas.class);
        robot.esperar(libro::isShowing, "Libro de Ventas visible");
        JButton btnCerrar = buscarBotonPorTexto(libro, "Cerrar");
        if (btnCerrar != null) robot.clic(btnCerrar);
        robot.esperar(() -> !libro.isShowing(), "Libro de Ventas cerrado");
        System.out.println("OK   pantallas de gerencia verificadas (Dashboard y Libro de Ventas)");
    }

    private static PedidoUi crearPedidoPosteriorCambio(Sistema sistema, DiaE2ERobot robot,
            DiaE2EFixture.Fixture fixture) throws Exception {
        robot.seleccionarMesa(sistema, fixture.nombreSala(), 2);
        robot.seleccionarPlato(sistema, fixture.productos().get("MAS_USD").nombre());
        robot.seleccionarPlato(sistema, fixture.productos().get("INC_VES").nombre());
        verificarCarrito(robot, (JTable) robot.campo(sistema, "tableMenu"), fixture,
                Map.of("MAS_USD", 1, "INC_VES", 1), IVA_NUEVO);
        robot.clic((Component) robot.campo(sistema, "btnGenerarPedido"));
        PedidoUi pedido = esperarPedido(sistema, robot, fixture, 2, "PENDIENTE");
        exigir(contieneMonto(pedido.total(), "Bs. 926.00") && contieneMonto(pedido.total(), "$ 22.04"),
                "el historial muestra el pedido nuevo calculado con IVA 10% y tasa 42");
        return pedido;
    }

    private static PedidoUi crearPedidoDeFuga(Sistema sistema, DiaE2ERobot robot,
            DiaE2EFixture.Fixture fixture) throws Exception {
        robot.seleccionarMesa(sistema, fixture.nombreSala(), 8);
        robot.seleccionarPlato(sistema, fixture.productos().get("EX_VES").nombre());
        robot.clic((Component) robot.campo(sistema, "btnGenerarPedido"));
        PedidoUi fuga = esperarPedido(sistema, robot, fixture, 8, "PENDIENTE");
        exigir(contieneMonto(fuga.total(), "Bs. 120.00"), "la cuenta para cancelar aparece pendiente en el historial");
        return fuga;
    }

    private static void anularCuentaAbierta(Sistema sistema, DiaE2ERobot robot,
            PedidoUi fuga) throws Exception {
        robot.abrirPedidoEnHistorial(sistema, Integer.parseInt(fuga.id()), Integer.parseInt(fuga.mesa()));
        robot.clic((Component) robot.campo(sistema, "btnAnularFuga"));
        robot.llenarDialogoInput("Anular por Fuga / No Pagó", "Cliente se retiro sin pagar");
        robot.confirmarDialogo("Confirmar No-Pago (Fuga)");
        PedidoUi anulada = esperarPedidoPorId(sistema, robot, Integer.parseInt(fuga.id()), "ANULADO");
        exigir(anulada.estado().equals("ANULADO"), "la UI registra la anulación por fuga");
        exigir(anulada.metodo().isBlank() || "—".equals(anulada.metodo()),
                "el historial de fuga no muestra un método de cobro");
        robot.mostrarSalaEnMapa(sistema, fuga.sala());
        JPanelMesaLibre.comprobar(robot, sistema, Integer.parseInt(fuga.mesa()));
    }

    private static void verificarJornadaEnHistorial(Sistema sistema, DiaE2ERobot robot,
            PedidoUi fuga, int finalizadosEsperados, int anuladosEsperados,
            BigDecimal totalBsEsperado) throws Exception {
        robot.irAHistorialPedidos(sistema);
        JButton btnHoy = (JButton) robot.campo(sistema, "btnFiltroHoy");
        robot.esperar(() -> btnHoy.isShowing() && btnHoy.getWidth() > 0 && btnHoy.getHeight() > 0,
                "botón de filtro Hoy visible en historial");
        JTextField desde = (JTextField) robot.campo(sistema, "txtFiltroFechaDesde");
        String fechaHoy = LocalDate.now().toString();
        if (!fechaHoy.equals(robot.texto(desde))) {
            robot.clic(btnHoy);
        }
        JTable tabla = sistema.getTablePedidos();
        robot.esperar(() -> tabla.getRowCount() == finalizadosEsperados + anuladosEsperados,
                "el filtro de hoy muestra todas las cuentas de la jornada");
        List<PedidoUi> filas = robot.edt(() -> {
            List<PedidoUi> resultado = new java.util.ArrayList<>();
            int colSala = columna(tabla, "Sala", 1);
            int colMesa = columna(tabla, "N° Mesa", 3);
            int colTotal = columna(tabla, "Total", 5);
            int colEstado = columna(tabla, "Estado", 6);
            int colMetodo = columna(tabla, "Método de Pago", 7);
            for (int vista = 0; vista < tabla.getRowCount(); vista++) {
                int modelo = tabla.convertRowIndexToModel(vista);
                resultado.add(new PedidoUi(
                        String.valueOf(tabla.getModel().getValueAt(modelo, 0)),
                        String.valueOf(tabla.getModel().getValueAt(modelo, colSala)),
                        String.valueOf(tabla.getModel().getValueAt(modelo, colMesa)).trim(),
                        String.valueOf(tabla.getModel().getValueAt(modelo, colTotal)),
                        String.valueOf(tabla.getModel().getValueAt(modelo, colEstado)),
                        String.valueOf(tabla.getModel().getValueAt(modelo, colMetodo)).trim()));
            }
            return resultado;
        });
        int finalizados = 0;
        int anulados = 0;
        int pendientes = 0;
        boolean fugaVista = false;
        BigDecimal totalFinalizadoBs = BigDecimal.ZERO.setScale(2);
        for (PedidoUi pedido : filas) {
            String estado = pedido.estado();
            if ("FINALIZADO".equals(estado)) {
                finalizados++;
                totalFinalizadoBs = totalFinalizadoBs.add(extraerBs(pedido.total()));
            } else if ("ANULADO".equals(estado)) {
                anulados++;
                if (fuga.sala().equalsIgnoreCase(pedido.sala()) && fuga.mesa().equals(pedido.mesa())) fugaVista = true;
            } else if ("PENDIENTE".equals(estado)) {
                pendientes++;
            }
        }
        exigir(fugaVista, "la anulación por fuga figura entre las anuladas de la jornada");
        exigir(finalizados == finalizadosEsperados,
                "el historial de hoy muestra " + finalizadosEsperados + " facturas finalizadas");
        exigir(anulados == anuladosEsperados,
                "el historial de hoy muestra " + anuladosEsperados + " cuentas anuladas");
        exigir(pendientes == 0, "el historial de hoy no deja cuentas pendientes");
        monto("suma visible de facturas finalizadas", totalBsEsperado.toPlainString(), totalFinalizadoBs);
        System.out.println("OK   la UI concilia los importes de la jornada en bolívares");
    }

    private static void generarCierreZ(Sistema sistema, DiaE2ERobot robot) throws Exception {
        // Corte X preliminar (arqueo sin cerrar la jornada) antes del Z.
        JButton btnParcial = (JButton) robot.campo(sistema, "btnCierreParcial");
        robot.esperar(() -> btnParcial.isShowing() && btnParcial.getWidth() > 0 && btnParcial.getHeight() > 0,
                "botón de Cierre Parcial visible en pantalla de pedidos");
        robot.clic(btnParcial);
        robot.clicarBotonEnDialogo("CORTE X - CIERRE PARCIAL", "Imprimir Directo");
        robot.esperar(() -> sistema.getTitle() != null
                        && sistema.getTitle().contains("Cierre CORTE X - CIERRE PARCIAL procesado"),
                "la banda de la aplicación confirma el corte X procesado");
        System.out.println("OK   corte X preliminar solicitado desde la interfaz de caja");

        JButton btnCierre = (JButton) robot.campo(sistema, "btnCierreTotal");
        robot.esperar(() -> btnCierre.isShowing() && btnCierre.getWidth() > 0 && btnCierre.getHeight() > 0,
                "botón de Cierre Total visible en pantalla de pedidos");
        robot.clic(btnCierre);
        robot.clicarBotonEnDialogo("CORTE Z - CIERRE TOTAL", "Imprimir Directo");
        robot.esperar(() -> sistema.getTitle() != null
                        && sistema.getTitle().contains("Cierre CORTE Z - CIERRE TOTAL procesado"),
                "la banda de la aplicación confirma el cierre Z procesado");
        exigir(robot.edt(() -> sistema.getTitle().contains("spooler")),
                "la salida del cierre confirma el envío al spooler simulado del entorno virtual");
        System.out.println("OK   cierre Z solicitado desde la interfaz de caja");
    }

    private static void verificarDetallesEnPantalla(Sistema sistema, DiaE2ERobot robot,
            int idPedido, DiaE2EFixture.Fixture fixture, int mesa, BigDecimal iva, BigDecimal tasa,
            Map<String, Integer> cantidades) throws Exception {
        robot.abrirPedidoEnHistorial(sistema, idPedido, mesa);
        JLabel total = (JLabel) robot.campo(sistema, "totalFinalizar");
        TotalesUi esperados = calcularTotalesEsperados(fixture, cantidades, iva, tasa);
        String textoTotal = robot.texto(total);
        exigir(contieneMonto(textoTotal, "$ " + esperados.usd().toPlainString())
                        && contieneMonto(textoTotal, "Bs. " + esperados.ves().toPlainString()),
                "pantalla de cuenta muestra los totales esperados con la matriz fiscal y tasa activa");

        JLabel desglose = (JLabel) robot.campo(sistema, "lblDesgloseFiscalFinalizar");
        String textoDesglose = robot.texto(desglose);
        boolean tieneIva = cantidades.keySet().stream().anyMatch(k -> fixture.productos().get(k).aplicaIva());
        boolean tieneExento = cantidades.keySet().stream().anyMatch(k -> !fixture.productos().get(k).aplicaIva());
        if (tieneIva) {
            String porcentaje = String.format(java.util.Locale.US, "%.2f", iva);
            exigir(textoDesglose.contains("IVA (" + porcentaje + "%)"),
                    "desglose fiscal de la cuenta muestra IVA " + porcentaje + "%");
        }
        if (tieneExento) {
            exigir(textoDesglose.contains("Exento:"), "desglose fiscal de la cuenta conserva el exento");
        }

        JTable detalles = (JTable) robot.campo(sistema, "tableFinalizar");
        robot.esperar(() -> detalles.getRowCount() == cantidades.size(),
                "detalle visible con " + cantidades.size() + " perfiles fiscales");
        for (Map.Entry<String, Integer> entrada : cantidades.entrySet()) {
            String nombre = fixture.productos().get(entrada.getKey()).nombre();
            DiaE2EFixture.ProductoFiscal producto = fixture.productos().get(entrada.getKey());
            int fila = robot.filaTablaModelo(detalles, 1, nombre);
            exigir(fila >= 0, entrada.getKey() + " aparece en el detalle de la cuenta");
            int cantidad = Integer.parseInt(String.valueOf(robot.edt(() -> detalles.getModel().getValueAt(
                    detalles.convertRowIndexToModel(fila), 2))));
            exigir(cantidad == entrada.getValue(), entrada.getKey() + " muestra cantidad " + cantidad + " en pantalla");
            String subtotalVisible = String.valueOf(robot.edt(() -> detalles.getModel().getValueAt(
                    detalles.convertRowIndexToModel(fila), 4)));
            BigDecimal cantidadDecimal = BigDecimal.valueOf(entrada.getValue());
            BigDecimal subtotalFuente = producto.aplicaIva() && producto.incluyeIva()
                    ? producto.precio().multiply(cantidadDecimal).multiply(new BigDecimal("100"))
                            .divide(new BigDecimal("100").add(iva), 2, java.math.RoundingMode.HALF_UP)
                    : producto.precio().multiply(cantidadDecimal).setScale(2, java.math.RoundingMode.HALF_UP);
            BigDecimal subtotalUsd = "USD".equals(producto.moneda())
                    ? subtotalFuente
                    : subtotalFuente.divide(tasa, 2, java.math.RoundingMode.HALF_UP);
            BigDecimal subtotalVes = "VES".equals(producto.moneda())
                    ? subtotalFuente
                    : subtotalFuente.multiply(tasa).setScale(2, java.math.RoundingMode.HALF_UP);
            exigir(subtotalVisible.contains("$ " + subtotalUsd.toPlainString())
                            && subtotalVisible.contains("Bs. " + subtotalVes.toPlainString()),
                    entrada.getKey() + " muestra subtotal fiscal esperado en USD y bolívares");
            int colIva = columna(detalles, "IVA", -1);
            if (colIva >= 0) {
                String etiqueta = String.valueOf(robot.edt(() -> detalles.getModel().getValueAt(
                        detalles.convertRowIndexToModel(fila), colIva)));
                boolean exento = entrada.getKey().startsWith("EX_");
                exigir(exento ? etiqueta.contains("Exento") : etiqueta.contains(iva.stripTrailingZeros().toPlainString()),
                        entrada.getKey() + " muestra su condición de IVA en el detalle");
            }
        }
    }

    private static void verificarCarrito(DiaE2ERobot robot, JTable carrito,
            DiaE2EFixture.Fixture fixture, Map<String, Integer> cantidades,
            BigDecimal iva) throws Exception {
        robot.esperar(() -> carrito.getRowCount() == cantidades.size(), "líneas esperadas en el carrito");
        for (Map.Entry<String, Integer> entrada : cantidades.entrySet()) {
            DiaE2EFixture.ProductoFiscal producto = fixture.productos().get(entrada.getKey());
            int fila = robot.filaTablaModelo(carrito, 1, producto.nombre());
            exigir(fila >= 0, entrada.getKey() + " aparece en el carrito");
            int filaModelo = robot.edt(() -> carrito.convertRowIndexToModel(fila));
            int cantidad = Integer.parseInt(String.valueOf(robot.edt(() -> carrito.getModel().getValueAt(filaModelo, 2))));
            exigir(cantidad == entrada.getValue(), entrada.getKey() + " tiene cantidad " + cantidad + " en carrito");
            String precioVisible = String.valueOf(robot.edt(() -> carrito.getModel().getValueAt(filaModelo, 3)));
            exigir(precioVisible.contains(producto.moneda().equals("VES") ? "Bs." : "$ ")
                            && precioVisible.contains(producto.precio().toPlainString()),
                    entrada.getKey() + " conserva moneda y precio base visibles en el carrito");
            if (carrito.getModel().getColumnCount() > 6) {
                String ivaVisible = String.valueOf(robot.edt(() -> carrito.getModel().getValueAt(filaModelo, 6)));
                exigir(producto.aplicaIva()
                                ? ivaVisible.contains(iva.stripTrailingZeros().toPlainString())
                                : ivaVisible.contains("Exento"),
                        entrada.getKey() + " muestra la condición fiscal actual en el carrito");
            }
        }
    }

    private static void verificarPagosEnPantalla(Sistema sistema, DiaE2ERobot robot,
            String id, int mesa, Set<String> firmasEsperadas) throws Exception {
        robot.abrirPedidoEnHistorial(sistema, Integer.parseInt(id), mesa);
        JTable tabla = sistema.getTablaPagosFac();
        robot.esperar(() -> tabla.getRowCount() == firmasEsperadas.size(),
                "detalle de pagos visible al consultar factura #" + id);
        Set<String> firmadas = new LinkedHashSet<>();
        for (int i = 0; i < tabla.getRowCount(); i++) {
            int fila = i;
            firmadas.add(robot.edt(() -> String.valueOf(tabla.getValueAt(fila, 0)) + "|"
                    + String.valueOf(tabla.getValueAt(fila, 1)) + "|"
                    + normalizarMonto(String.valueOf(tabla.getValueAt(fila, 2)))));
        }
        exigir(firmadas.equals(firmasEsperadas),
                "la factura #" + id + " muestra los medios/importes " + firmadas);
        JLabel alerta = (JLabel) robot.campo(sistema, "lblAlertaPagosFac");
        robot.esperar(() -> alerta.getText() != null && alerta.getText().contains("finalizado"),
                "estado finalizado visible junto a los pagos de #" + id);
    }

    private static void verificarFacturasPagadasCongeladas(Sistema sistema,
            DiaE2ERobot robot, List<PedidoUi> antes) throws Exception {
        for (PedidoUi factura : antes) {
            PedidoUi despues = pedidoActual(sistema, robot, Integer.parseInt(factura.id()));
            exigir(factura.total().equals(despues.total())
                            && factura.estado().equals(despues.estado())
                            && factura.metodo().equals(despues.metodo()),
                    "factura pagada #" + factura.id() + " mantiene total, estado y método tras cambio de tasa");
        }
    }

    private static void verificarPedidoEnHistorial(Sistema sistema, DiaE2ERobot robot,
            DiaE2EFixture.Fixture fixture, int id, String totalBs, String totalUsd,
            String estado) throws Exception {
        PedidoUi pedido = pedidoActual(sistema, robot, id);
        exigir(fixture.nombreSala().equalsIgnoreCase(pedido.sala()), "el historial mantiene la sala fixture");
        exigir(estado.equals(pedido.estado()), "la cuenta aparece " + estado + " en el historial");
        exigir(contieneMonto(pedido.total(), totalBs) && contieneMonto(pedido.total(), totalUsd),
                "el historial muestra " + totalUsd + " y " + totalBs);
    }

    private static PedidoUi pedidoActual(Sistema sistema, DiaE2ERobot robot, int id) throws Exception {
        robot.irAHistorialPedidos(sistema);
        JTable tabla = sistema.getTablePedidos();
        robot.esperar(() -> filaPorTexto(tabla, 0, String.valueOf(id)) >= 0,
                "pedido #" + id + " visible en historial");
        return leerPedido(tabla, robot.filaTablaModelo(tabla, 0, String.valueOf(id)), robot);
    }

    private static PedidoUi esperarPedido(Sistema sistema, DiaE2ERobot robot,
            DiaE2EFixture.Fixture fixture, int mesa, String estado) throws Exception {
        long limite = System.currentTimeMillis() + 20_000;
        while (System.currentTimeMillis() < limite) {
            robot.irAHistorialPedidos(sistema);
            JTable tabla = sistema.getTablePedidos();
            int fila = robot.edt(() -> filaPedido(tabla, fixture.nombreSala(), mesa, estado));
            if (fila >= 0) return leerPedido(tabla, fila, robot);
            Thread.sleep(200);
        }
        JTextField tempMesa = (JTextField) robot.campo(sistema, "txtTempNumMesa");
        JTextField tempSala = (JTextField) robot.campo(sistema, "txtTempIdSala");
        JTable carrito = (JTable) robot.campo(sistema, "tableMenu");
        JButton btnGenerar = (JButton) robot.campo(sistema, "btnGenerarPedido");
        String diagnostico = robot.edt(() -> {
            StringBuilder sb = new StringBuilder("; tab=")
                    .append(sistema.getJTabbedPane1().getSelectedIndex())
                    .append('/').append(sistema.getJTabbedPane1().getTitleAt(sistema.getJTabbedPane1().getSelectedIndex()))
                    .append(", tempSala=").append(tempSala.getText())
                    .append(", tempMesa=").append(tempMesa.getText())
                    .append(", carritoFilas=").append(carrito.getRowCount())
                    .append(", btnGenerarEnabled=").append(btnGenerar.isEnabled())
                    .append(", btnGenerarShowing=").append(btnGenerar.isShowing())
                    .append(", btnGenerarTexto=").append(btnGenerar.getText());
            for (Window ventana : Window.getWindows()) {
                if (!ventana.isShowing() || ventana == sistema) continue;
                sb.append(", ventana=").append(ventana.getClass().getSimpleName());
                if (ventana instanceof javax.swing.JDialog dialog) sb.append('(').append(dialog.getTitle()).append(')');
                java.util.ArrayDeque<Component> pendientes = new java.util.ArrayDeque<>();
                if (ventana instanceof java.awt.Container contenedor) pendientes.add(contenedor);
                while (!pendientes.isEmpty()) {
                    Component actual = pendientes.removeFirst();
                    if (actual instanceof JLabel etiqueta && etiqueta.getText() != null) {
                        sb.append('[').append(etiqueta.getText()).append(']');
                    }
                    if (actual instanceof java.awt.Container contenedor) {
                        java.util.Collections.addAll(pendientes, contenedor.getComponents());
                    }
                }
            }
            return sb.toString();
        });
        throw new AssertionError("Timeout: pedido de mesa " + mesa + " con estado " + estado
                + " visible en el historial" + diagnostico);
    }

    private static PedidoUi esperarPedidoPorId(Sistema sistema, DiaE2ERobot robot,
            int id, String estado) throws Exception {
        long limite = System.currentTimeMillis() + 20_000;
        while (System.currentTimeMillis() < limite) {
            PedidoUi pedido = pedidoActual(sistema, robot, id);
            if (estado.equals(pedido.estado())) return pedido;
            Thread.sleep(200);
        }
        throw new AssertionError("Timeout: pedido #" + id + " no llegó al estado " + estado);
    }

    private static PedidoUi leerPedido(JTable tabla, int filaVista, DiaE2ERobot robot) throws Exception {
        int filaModelo = robot.edt(() -> tabla.convertRowIndexToModel(filaVista));
        int colSala = columna(tabla, "Sala", 1);
        int colMesa = columna(tabla, "N° Mesa", 3);
        int colTotal = columna(tabla, "Total", 5);
        int colEstado = columna(tabla, "Estado", 6);
        int colMetodo = columna(tabla, "Método de Pago", 7);
        return new PedidoUi(
                String.valueOf(robot.edt(() -> tabla.getModel().getValueAt(filaModelo, 0))),
                String.valueOf(robot.edt(() -> tabla.getModel().getValueAt(filaModelo, colSala))),
                String.valueOf(robot.edt(() -> tabla.getModel().getValueAt(filaModelo, colMesa))).trim(),
                String.valueOf(robot.edt(() -> tabla.getModel().getValueAt(filaModelo, colTotal))),
                String.valueOf(robot.edt(() -> tabla.getModel().getValueAt(filaModelo, colEstado))),
                String.valueOf(robot.edt(() -> tabla.getModel().getValueAt(filaModelo, colMetodo))).trim());
    }

    private static void maximizar(JFrame ventana) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            ventana.setExtendedState(JFrame.MAXIMIZED_BOTH);
            ventana.setVisible(true);
        });
    }

    private static int filaPorTexto(JTable tabla, int columnaModelo, String valor) {
        for (int filaVista = 0; filaVista < tabla.getRowCount(); filaVista++) {
            int modelo = tabla.convertRowIndexToModel(filaVista);
            if (valor.equalsIgnoreCase(String.valueOf(tabla.getModel().getValueAt(modelo, columnaModelo)))) return filaVista;
        }
        return -1;
    }

    private static int filaPedido(JTable tabla, String sala, int mesa, String estado) {
        int cSala = columna(tabla, "Sala", 1);
        int cMesa = columna(tabla, "N° Mesa", 3);
        int cEstado = columna(tabla, "Estado", 6);
        for (int filaVista = 0; filaVista < tabla.getRowCount(); filaVista++) {
            int modelo = tabla.convertRowIndexToModel(filaVista);
            String actualSala = String.valueOf(tabla.getModel().getValueAt(modelo, cSala));
            String actualMesa = String.valueOf(tabla.getModel().getValueAt(modelo, cMesa)).trim();
            String actualEstado = String.valueOf(tabla.getModel().getValueAt(modelo, cEstado));
            if (sala.equalsIgnoreCase(actualSala) && String.valueOf(mesa).equals(actualMesa)
                    && estado.equalsIgnoreCase(actualEstado)) return filaVista;
        }
        return -1;
    }

    private static int columna(JTable tabla, String nombre, int defecto) {
        for (int indice = 0; indice < tabla.getModel().getColumnCount(); indice++) {
            if (nombre.equalsIgnoreCase(tabla.getModel().getColumnName(indice))) return indice;
        }
        return defecto;
    }

    private static TotalesUi calcularTotalesEsperados(DiaE2EFixture.Fixture fixture,
            Map<String, Integer> cantidades, BigDecimal iva, BigDecimal tasa) {
        BigDecimal subtotalUsd = BigDecimal.ZERO;
        BigDecimal ivaUsd = BigDecimal.ZERO;
        BigDecimal totalVes = BigDecimal.ZERO;
        for (Map.Entry<String, Integer> entrada : cantidades.entrySet()) {
            DiaE2EFixture.ProductoFiscal producto = fixture.productos().get(entrada.getKey());
            BigDecimal cantidad = BigDecimal.valueOf(entrada.getValue());
            BigDecimal precioLinea = producto.precio().multiply(cantidad).setScale(2, java.math.RoundingMode.HALF_UP);
            BigDecimal base = BigDecimal.ZERO.setScale(2);
            BigDecimal exento = BigDecimal.ZERO.setScale(2);
            BigDecimal impuesto = BigDecimal.ZERO.setScale(2);
            BigDecimal totalFuente = precioLinea;
            if (!producto.aplicaIva()) {
                exento = precioLinea;
            } else if (producto.incluyeIva()) {
                base = precioLinea.multiply(new BigDecimal("100"))
                        .divide(new BigDecimal("100").add(iva), 2, java.math.RoundingMode.HALF_UP);
                impuesto = precioLinea.subtract(base).setScale(2, java.math.RoundingMode.HALF_UP);
            } else {
                base = precioLinea;
                impuesto = base.multiply(iva).divide(new BigDecimal("100"), 2, java.math.RoundingMode.HALF_UP);
                totalFuente = base.add(impuesto).setScale(2, java.math.RoundingMode.HALF_UP);
            }

            if ("USD".equals(producto.moneda())) {
                subtotalUsd = subtotalUsd.add(base).add(exento);
                ivaUsd = ivaUsd.add(impuesto);
                totalVes = totalVes.add(totalFuente.multiply(tasa).setScale(2, java.math.RoundingMode.HALF_UP));
            } else {
                subtotalUsd = subtotalUsd.add(base.divide(tasa, 2, java.math.RoundingMode.HALF_UP))
                        .add(exento.divide(tasa, 2, java.math.RoundingMode.HALF_UP));
                ivaUsd = ivaUsd.add(impuesto.divide(tasa, 2, java.math.RoundingMode.HALF_UP));
                totalVes = totalVes.add(totalFuente);
            }
        }
        BigDecimal totalUsd = subtotalUsd.setScale(2, java.math.RoundingMode.HALF_UP)
                .add(ivaUsd.setScale(2, java.math.RoundingMode.HALF_UP)).setScale(2, java.math.RoundingMode.HALF_UP);
        return new TotalesUi(totalUsd, totalVes.setScale(2, java.math.RoundingMode.HALF_UP));
    }

    private static boolean montoPerfil(String clave, String total) {
        boolean exento = clave.startsWith("EX_");
        if (exento) return contieneMonto(total, "Bs. 120.00") && contieneMonto(total, "$ 3.00");
        return contieneMonto(total, "Bs. 464.00") && contieneMonto(total, "$ 11.60");
    }

    private static Set<String> firmasPago(List<PagoUi> pagos) {
        Set<String> resultado = new LinkedHashSet<>();
        for (PagoUi pago : pagos) resultado.add(pago.metodo() + "|" + pago.moneda() + "|" + normalizarMonto(pago.monto()));
        return resultado;
    }

    private static boolean decimalIgual(String valor, BigDecimal esperado) {
        try { return new BigDecimal(valor.trim()).compareTo(esperado) == 0; }
        catch (RuntimeException error) { return false; }
    }

    private static boolean contieneMonto(String texto, String importe) {
        return texto != null && texto.replaceAll("\\s+", " ").contains(importe.replaceAll("\\s+", " "));
    }

    private static String normalizarMonto(String monto) {
        try { return new BigDecimal(monto.trim().replace(',', '.')).setScale(2).toPlainString(); }
        catch (RuntimeException error) { return monto.trim(); }
    }

    private static BigDecimal extraerBs(String texto) {
        int inicio = texto.indexOf("Bs.");
        if (inicio < 0) throw new AssertionError("El historial no muestra importe en VES: " + texto);
        int desde = inicio + 3;
        int hasta = texto.indexOf('(', desde);
        String valor = (hasta >= 0 ? texto.substring(desde, hasta) : texto.substring(desde)).trim();
        return new BigDecimal(valor.replace(",", ""));
    }

    private static void monto(String nombre, String esperado, BigDecimal real) {
        BigDecimal esperadoDecimal = new BigDecimal(esperado);
        exigir(real != null && esperadoDecimal.compareTo(real) == 0,
                nombre + " esperado=" + esperadoDecimal.toPlainString() + " real=" + real);
    }

    private static void exigir(boolean condicion, String mensaje) {
        if (!condicion) throw new AssertionError(mensaje);
        System.out.println("OK   " + mensaje);
    }

    private static final class JPanelMesaLibre {
        static void comprobar(DiaE2ERobot robot, Sistema sistema, int mesa) throws Exception {
            javax.swing.JPanel panel = (javax.swing.JPanel) robot.campo(sistema, "PanelMesas");
            java.util.function.Predicate<JButton> criterio = boton -> {
                String tooltip = boton.getToolTipText() == null ? "" : boton.getToolTipText();
                String texto = boton.getText() == null ? "" : boton.getText().toUpperCase(java.util.Locale.ROOT);
                return tooltip.startsWith("Mesa " + mesa + " (") || texto.contains("MESA " + mesa);
            };
            robot.esperar(() -> buscarBoton(panel, criterio) != null,
                    "botón actualizado de la mesa " + mesa + " visible");
            JButton boton = robot.edt(() -> buscarBoton(panel, criterio));
            String tooltip = robot.edt(boton::getToolTipText);
            String texto = robot.edt(boton::getText);
            exigir((tooltip != null && tooltip.contains("Disponible"))
                            || (texto != null && texto.toUpperCase(java.util.Locale.ROOT).contains("LIBRE")),
                    "mesa " + mesa + " aparece libre en el mapa después de la fuga");
        }

        private static JButton buscarBoton(java.awt.Container raiz,
                java.util.function.Predicate<JButton> criterio) {
            for (Component componente : raiz.getComponents()) {
                if (componente instanceof JButton boton && criterio.test(boton)) return boton;
                if (componente instanceof java.awt.Container contenedor) {
                    JButton boton = buscarBoton(contenedor, criterio);
                    if (boton != null) return boton;
                }
            }
            return null;
        }
    }
}
