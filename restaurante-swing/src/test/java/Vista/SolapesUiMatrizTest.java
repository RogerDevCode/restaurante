package Vista;

import Controlador.PedidosControlador;
import Modelo.Cliente;
import Modelo.ClienteRepositorioMemoria;
import Modelo.Config;
import Modelo.DetallePedido;
import Modelo.Mesonero;
import Modelo.Pedidos;
import Modelo.PedidosRepositorio;
import Modelo.Salas;
import Servicio.GestorBloqueoCobro;
import Servicio.PoliticaAcceso;
import com.restaurante.shared.dto.ConfiguracionOperativaDto;
import com.restaurante.shared.dto.GrupoVarianteDto;
import com.restaurante.shared.dto.ItemInventarioDto;
import com.restaurante.shared.dto.ItemTransferidoResumenDto;
import com.restaurante.shared.dto.ItemVentaProductoDto;
import com.restaurante.shared.dto.OpcionVarianteDto;
import com.restaurante.shared.dto.ResultadoCambiarMesaDto;
import com.restaurante.shared.dto.ResultadoDividirCuentaDto;
import com.restaurante.shared.dto.ResultadoReasignarMesoneroDto;
import com.restaurante.shared.dto.ResultadoTransferirItemsDto;
import com.restaurante.shared.dto.ResultadoUnirMesasDto;
import java.time.LocalDate;
import com.restaurante.swing.cliente.AdaptadorOperacionHttp;
import com.restaurante.swing.cliente.AdaptadorVariantesHttp;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Frame;
import java.awt.Point;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import javax.swing.JDialog;
import javax.swing.JPanel;
import javax.swing.JLabel;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JViewport;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.when;

/**
 * Gate global anti-solapes (Task 9):
 * - 13 pestañas principales + 5 subtabs Empresa + 3 subtabs Dashboard
 *   × {1024×640, 1366×768, 2732×768} × {150%, 100%} con scroll vertical por pasos.
 * - 12 diálogos no modales (los otros 2, DialogoSeleccionVariantes y
 *   DialogoCredencialesMysql, tienen constructor privado / solo modal estático).
 */
class SolapesUiMatrizTest extends UiTestBase {

    /** Firmas normalizadas de hallazgos blandos (truncado/recorte/separación/tamaño) ya triados. */
    private final Set<String> firmasParanoicas = new LinkedHashSet<>();
    /** Baseline decreciente por tipo: solo puede bajar al corregir producción. */
    private static final Map<String, Integer> BASELINE_PARANOICO = Map.of(
            "SEPARACION_INSUFICIENTE", 8,
            "TAMANO_MINIMO", 0,
            "TEXTO_TRUNCADO", 3,
            "RECORTE_VERTICAL", 1);

    private static final String[] TITULOS_ENCABEZADO = {
            "INICIO - SELECCIÓN DE SALA", "GESTIÓN DE SALAS", "SELECCIÓN DE MESAS",
            "TOMA DE PEDIDO", "CAJA Y FACTURACIÓN", "HISTORIAL Y CIERRES",
            "CONFIGURACIÓN", "USUARIOS", "GESTIÓN DE PLATOS",
            "ATENCIÓN DIRECTA (SPLIT)", "DASHBOARD", "ACERCA DE", "GESTIÓN DE CATEGORÍAS"};

    @Test
    void todasLasPestanasSinHallazgos() throws Exception {
        Sistema sistema = SistemaUiFixture.crearSistema(this);
        JTabbedPane tabs = enEdt(sistema::getJTabbedPane1);
        Set<String> fallos = new LinkedHashSet<>();
        int[][] tamanos = {{960, 600}, {1024, 640}, {1280, 720}, {1366, 768}, {2732, 768}};
        for (int escala : new int[]{125, 100}) {
            EscalaTexto.fijarNivelParaPruebas(escala);
            for (int[] tam : tamanos) {
                enEdt(() -> {
                    sistema.setBounds(0, 0, tam[0], tam[1]);
                    sistema.setVisible(true);
                    sistema.revalidate();
                });
                Thread.sleep(150);
                for (int i = 0; i < tabs.getTabCount(); i++) {
                    final int idx = i;
                    enEdt(() -> {
                        tabs.setSelectedIndex(idx);
                        sistema.revalidate();
                    });
                    Thread.sleep(80);
                    esperarTituloEstable(tabs.getComponentAt(idx), idx);
                    String titulo = enEdt(() -> tabs.getTitleAt(idx));
                    Component pagina = enEdt(() -> tabs.getComponentAt(idx));
                    fallos.addAll(auditarConScrollPorPasos(sistema, pagina,
                            titulo + " @" + tam[0] + "x" + tam[1] + " " + escala + "%"));
                    if ("Datos de la Empresa".equals(titulo)) {
                        fallos.addAll(auditarSubTabs(sistema, "tabConfigDerecha",
                                "Empresa", tam[0], tam[1], escala));
                    } else if ("Dashboard".equals(titulo)) {
                        fallos.addAll(auditarSubTabs(sistema, "tabDashboardInterno",
                                "Dashboard", tam[0], tam[1], escala));
                        JTabbedPane tabDash = campo(sistema, "tabDashboardInterno", JTabbedPane.class);
                        int idxRend = -1;
                        for (int r = 0; r < tabDash.getTabCount(); r++) {
                            if ("Rendimiento".equals(tabDash.getTitleAt(r))) {
                                idxRend = r;
                                break;
                            }
                        }
                        if (idxRend >= 0) {
                            final int idxRendFinal = idxRend;
                            enEdt(() -> {
                                tabDash.setSelectedIndex(idxRendFinal);
                                sistema.revalidate();
                            });
                            Thread.sleep(90);
                            fallos.addAll(auditarSubTabs(sistema, "tabLeftDashboard",
                                    "Dashboard/Rendimiento", tam[0], tam[1], escala));
                            enEdt(() -> tabDash.setSelectedIndex(0));
                        }
                    }
                }
            }
        }
        assertParanoicosDentroBaseline();
        assertThat(String.join("\n", fallos)).isEmpty();
    }

    @Test
    void panelImpresionYCocinaControlesNuevosSinHallazgosEnMatriz() throws Exception {
        Sistema sistema = SistemaUiFixture.crearSistema(this);
        JTabbedPane tabs = enEdt(sistema::getJTabbedPane1);
        Set<String> fallos = new LinkedHashSet<>();
        int[][] tamanos = {{960, 600}, {1024, 640}, {1280, 720}, {1366, 768}, {2732, 768}};
        for (int escala : new int[]{125, 100}) {
            EscalaTexto.fijarNivelParaPruebas(escala);
            for (int[] tam : tamanos) {
                enEdt(() -> {
                    sistema.setBounds(0, 0, tam[0], tam[1]);
                    sistema.setVisible(true);
                    sistema.revalidate();
                });
                Thread.sleep(120);
                int idxEmpresa = -1;
                for (int i = 0; i < tabs.getTabCount(); i++) {
                    if ("Datos de la Empresa".equals(tabs.getTitleAt(i))) {
                        idxEmpresa = i;
                        break;
                    }
                }
                if (idxEmpresa < 0) throw new AssertionError("Falta la pestaña Datos de la Empresa.");
                final int idxEmpresaFinal = idxEmpresa;
                enEdt(() -> {
                    tabs.setSelectedIndex(idxEmpresaFinal);
                    sistema.revalidate();
                });
                Thread.sleep(120);
                JTabbedPane sub = campo(sistema, "tabConfigDerecha", JTabbedPane.class);
                int idxImpresion = -1;
                for (int i = 0; i < sub.getTabCount(); i++) {
                    if ("Impresión y Cocina".equals(sub.getTitleAt(i))) {
                        idxImpresion = i;
                        break;
                    }
                }
                if (idxImpresion < 0) throw new AssertionError("Falta el subtab Impresión y Cocina.");
                final int idxImpresionFinal = idxImpresion;
                enEdt(() -> {
                    sub.setSelectedIndex(idxImpresionFinal);
                    sistema.revalidate();
                });
                Thread.sleep(100);
                enEdt(() -> {
                    assertThat(sistema.getChkImprimirComandaLocal()).isNotNull();
                    assertThat(sistema.getTxtImpresoraCocinaIp()).isNotNull();
                    assertThat(sistema.getTxtImpresoraCocinaPuerto()).isNotNull();
                    assertThat(sistema.getChkImprimirComandaLocal().getName())
                            .isEqualTo("chkImprimirComandaLocal");
                    assertThat(sistema.getTxtImpresoraCocinaIp().getName()).isEqualTo("txtImpresoraCocinaIp");
                    assertThat(sistema.getTxtImpresoraCocinaPuerto().getName())
                            .isEqualTo("txtImpresoraCocinaPuerto");
                });
                Component panel = enEdt(() -> sub.getComponentAt(idxImpresionFinal));
                fallos.addAll(auditarConScrollPorPasos(sistema, panel,
                        "Impresión y Cocina @" + tam[0] + "x" + tam[1] + " " + escala + "%"));
            }
        }
        assertParanoicosDentroBaseline();
        assertThat(String.join("\n", fallos)).isEmpty();
    }

    @Test
    void pantallasConContenidoDinamicoNoInflanPanelScrollable() throws Exception {
        EscalaTexto.fijarNivelParaPruebas(100);
        Sistema sistema = SistemaUiFixture.crearSistema(this);
        enEdt(() -> {
            sistema.setBounds(0, 0, 1366, 768);
            sistema.setVisible(true);

            // 1. PanelSalas con 16 salas
            JPanel panelSalas = campo(sistema, "PanelSalas", JPanel.class);
            panelSalas.removeAll();
            for (int i = 1; i <= 16; i++) {
                javax.swing.JButton b = new javax.swing.JButton("Sala " + i);
                b.setPreferredSize(new Dimension(180, 140));
                panelSalas.add(b);
            }
            // 2. PanelMesas con 30 mesas y 10 pestañas de sala
            JPanel panelMesas = campo(sistema, "PanelMesas", JPanel.class);
            panelMesas.removeAll();
            for (int i = 1; i <= 30; i++) {
                javax.swing.JButton b = new javax.swing.JButton("M-" + i);
                b.setPreferredSize(new Dimension(140, 120));
                panelMesas.add(b);
            }
            JPanel tabsSalas = campo(sistema, "panelTabsSalasDirecto", JPanel.class);
            tabsSalas.removeAll();
            for (int i = 1; i <= 10; i++) {
                tabsSalas.add(new javax.swing.JButton("SALA LARGA PRINCIPAL " + i));
            }
            // 3. Roles y permisos con 25 permisos
            JPanel pnlPerm = campo(sistema, "pnlListaPermisosRol", JPanel.class);
            for (int i = 1; i <= 25; i++) {
                pnlPerm.add(new javax.swing.JCheckBox("Permiso operativo #" + i));
            }
            sistema.validate();
        });

        int hSalas = enEdt(() -> campo(sistema, "jPanel9", JPanel.class).getPreferredSize().height);
        Dimension dMesas = enEdt(() -> campo(sistema, "jPanel22", JPanel.class).getPreferredSize());
        int hDash = enEdt(() -> campo(sistema, "panelDashboard", JPanel.class).getPreferredSize().height);
        int hConfig = enEdt(() -> campo(sistema, "jPanel7", JPanel.class).getPreferredSize().height);

        assertThat(hSalas).as("PanelSalas (16 salas) no debe inflar jPanel9").isLessThanOrEqualTo(680);
        assertThat(dMesas.height).as("PanelMesas (30 mesas) no debe inflar alto de jPanel22").isLessThanOrEqualTo(680);
        assertThat(dMesas.width).as("10 salas no deben inflar ancho de jPanel22").isLessThanOrEqualTo(1150);
        assertThat(hDash).as("Dashboard (3 subtabs + split clientes) no debe inflar panelDashboard").isLessThanOrEqualTo(720);
        assertThat(hConfig).as("Configuración (25 permisos) no debe inflar jPanel7").isLessThanOrEqualTo(720);
    }

    @Test
    void dialogosSinHallazgos() throws Exception {
        Set<String> fallos = new LinkedHashSet<>();
        Frame owner = registrar(ejecutarEnEdt(() -> new Frame("owner-matriz")));
        List<Map.Entry<String, Supplier<JDialog>>> fabricas = construirDialogos(owner);
        for (int escala : new int[]{125, 100}) {
            EscalaTexto.fijarNivelParaPruebas(escala);
            for (var entrada : fabricas) {
                String nombre = entrada.getKey();
                JDialog dlg = registrar(ejecutarEnEdt(() -> {
                    JDialog d = entrada.getValue().get();
                    d.setModal(false);
                    d.setVisible(true);
                    d.revalidate();
                    return d;
                }));
                try {
                    Thread.sleep(160);
                    Dimension def = ejecutarEnEdt(dlg::getSize);
                    List<Dimension> tamanos = new ArrayList<>();
                    tamanos.add(def);
                    if (def.width > 1024 || def.height > 640) {
                        tamanos.add(new Dimension(Math.min(def.width, 1024), Math.min(def.height, 640)));
                    }
                    for (Dimension tam : tamanos) {
                        enEdt(() -> {
                            dlg.setSize(tam);
                            dlg.revalidate();
                        });
                        Thread.sleep(80);
                        fallos.addAll(auditarConScrollPorPasos(dlg, dlg.getContentPane(),
                                nombre + " @" + tam.width + "x" + tam.height + " " + escala + "%"));
                    }
                } finally {
                    enEdt(dlg::dispose);
                }
            }
        }
        assertParanoicosDentroBaseline();
        assertThat(String.join("\n", fallos)).isEmpty();
    }

    private List<Map.Entry<String, Supplier<JDialog>>> construirDialogos(Frame owner) {
        Salas salon = new Salas(1, "Salón Principal", 4);
        Salas barra = new Salas(2, "Barra", 2);
        DetallePedido d1 = new DetallePedido();
        d1.setId(101); d1.setNombre("Pabellón Criollo"); d1.setCantidad(2);
        d1.setPrecioDecimal(new BigDecimal("14.00"));
        DetallePedido d2 = new DetallePedido();
        d2.setId(102); d2.setNombre("Jugo de Parchita"); d2.setCantidad(1);
        d2.setPrecioDecimal(new BigDecimal("3.50"));
        Mesonero carlos = new Mesonero(); carlos.setId(2); carlos.setNombreCompleto("Carlos Pérez"); carlos.setActivo(true);
        Mesonero maria = new Mesonero(); maria.setId(3); maria.setNombreCompleto("María Alejandra Rodríguez"); maria.setActivo(true);

        AdaptadorOperacionHttp opInv = Mockito.mock(AdaptadorOperacionHttp.class);
        when(opInv.listarInventario()).thenReturn(List.of(
                new ItemInventarioDto(1, "Churrasco", "Carnes", 10, 2, false, false, 5, 15)));
        when(opInv.listarMovimientosInventario(any(), anyInt())).thenReturn(List.of());

        AdaptadorVariantesHttp opVar = Mockito.mock(AdaptadorVariantesHttp.class);
        GrupoVarianteDto g = new GrupoVarianteDto(1, 77, "Término", GrupoVarianteDto.Seleccion.UNICA, 1, true,
                List.of(new OpcionVarianteDto(101, 1, "Término medio", 1, true)));
        when(opVar.listar(anyInt())).thenReturn(List.of(g));
        when(opVar.listarTodas(anyInt())).thenReturn(List.of(g));

        AdaptadorOperacionHttp opVpp = Mockito.mock(AdaptadorOperacionHttp.class);
        when(opVpp.listarVentasPorProducto(any(LocalDate.class), any(LocalDate.class), anyBoolean()))
                .thenReturn(List.of(
                        new ItemVentaProductoDto("Churrasco", "Carnes", 5, new BigDecimal("75.00"), new BigDecimal("2737.50"), false)));

        PedidosControlador ctrlAnul = Mockito.mock(PedidosControlador.class);
        PoliticaAcceso polAnul = Mockito.mock(PoliticaAcceso.class);
        when(polAnul.permite(any())).thenReturn(true);

        PedidosControlador ctrlCobro = Mockito.mock(PedidosControlador.class);
        when(ctrlCobro.soportaCobroFiscalRemoto()).thenReturn(true);
        when(ctrlCobro.consultarConfiguracionOperativaRemota()).thenReturn(
                new ConfiguracionOperativaDto(Map.of("fiscal_alicuota_igtf", "3.00"), Map.of()));
        PoliticaAcceso polCobro = Mockito.mock(PoliticaAcceso.class);
        when(polCobro.permite(PoliticaAcceso.Accion.APLICAR_CORTESIA)).thenReturn(true);
        Pedidos ped = new Pedidos(7, 1, 2, "2026-12-28 10:15:00", new BigDecimal("20.00"),
                "Salón", "cajero1", "PENDIENTE", new BigDecimal("36.5000"), new BigDecimal("730.00"));
        ped.setClienteNombre("Ana Pérez"); ped.setClienteDocumento("V-123"); ped.setVersionPrecio(3);
        Config cfg = new Config(); cfg.setTasaDolar(new BigDecimal("36.5000"));
        ClienteRepositorioMemoria cli = new ClienteRepositorioMemoria()
                .sembrar(new Cliente(0, "V-123", "Ana Pérez", "0414-111", "Caracas"));

        return List.of(
                Map.entry("DialogoAtajosTeclado", () -> new DialogoAtajosTeclado(owner)),
                Map.entry("DialogoGuiaCobro", () -> new DialogoGuiaCobro(owner)),
                Map.entry("DialogoCambiarMesa", () -> new DialogoCambiarMesa(
                        owner, 42, 1, "Salón Principal", 1, 3, true,
                        List.of(salon, barra), id -> Map.of(),
                        (a, b, c) -> new ResultadoCambiarMesaDto(42, 1, "Salón Principal", 1, a, "Salón Principal", b, 4, "Carlos", c, true, List.of("COCINA")))),
                Map.entry("DialogoUnirMesas", () -> new DialogoUnirMesas(
                        owner, 42, 1, "Salón", 1, true, List.of(salon, barra),
                        id -> Map.of(3, new PedidosRepositorio.InfoMesaResumen(3, 55, "Ana", new BigDecimal("15.00"), new BigDecimal("600.00"), "")),
                        (a, b) -> new ResultadoUnirMesasDto(42, 1, "Salón", 1, a, 1, "Salón", 3, 4, 2, new BigDecimal("55.00"), new BigDecimal("2200.00"), "Ana", b, true, List.of("COCINA")))),
                Map.entry("DialogoTransferirItems", () -> new DialogoTransferirItems(
                        owner, 42, 1, "Salón", 1, List.of(d1, d2), true, List.of(salon),
                        id -> Map.of(1, new PedidosRepositorio.InfoMesaResumen(1, 42, "Carlos", new BigDecimal("31.50"), new BigDecimal("1149.75"), ""),
                                     3, new PedidosRepositorio.InfoMesaResumen(3, 55, "Ana", new BigDecimal("15.00"), new BigDecimal("600.00"), "")),
                        (a, b, c) -> new ResultadoTransferirItemsDto(42, 1, "Salón", 1, false, 3, new BigDecimal("17.50"), a, 1, "Salón", 3, 4, new BigDecimal("22.00"), new BigDecimal("880.00"), List.of(new ItemTransferidoResumenDto("Jugo de Parchita", 1, "", "")), "Ana", c, true, List.of("BARRA")))),
                Map.entry("DialogoDividirCuenta", () -> new DialogoDividirCuenta(
                        owner, 42, 1, "Salón", 1, List.of(d1, d2), List.of(salon), id -> Map.of(1, 42),
                        (items, idS, m, mot) -> new ResultadoDividirCuentaDto(42, 1, "Salón", 1, 3, new BigDecimal("17.50"), 88, "MESA", idS, "Salón", m, new BigDecimal("14.00"), new BigDecimal("560.00"), List.of(new ItemTransferidoResumenDto("Pabellón Criollo", 1, "", "")), mot))),
                Map.entry("DialogoReasignarMesonero", () -> new DialogoReasignarMesonero(
                        owner, 42, "Salón", 3, 2, "Carlos Pérez", List.of(carlos, maria),
                        (idM, mot) -> new ResultadoReasignarMesoneroDto(42, 1, "Salón", 3, 2, "Carlos Pérez", idM, "María Alejandra Rodríguez", 4, mot))),
                Map.entry("DialogoInventario", () -> new DialogoInventario(owner, opInv, "admin", true, () -> {})),
                Map.entry("DialogoConfigurarVariantes", () -> new DialogoConfigurarVariantes(
                        owner, 77, "Churrasco", opVar,
                        List.of(new DialogoConfigurarVariantes.PlatoResumen(88, "Parrilla")), () -> {})),
                Map.entry("DialogoVentasPorProducto", () -> new DialogoVentasPorProducto(owner, opVpp, "Administrador")),
                Map.entry("DialogoAnulacionAsistida", () -> new DialogoAnulacionAsistida(
                        owner, ctrlAnul, polAnul, "cajero1", null, new Config())),
                Map.entry("DialogoCobroPedido", () -> new DialogoCobroPedido(
                        owner, ctrlCobro, 7, ped, List.of(), new GestorBloqueoCobro(), 99, "cajero1",
                        cfg, polCobro, r -> {}, cli, () -> new BigDecimal("3.00"))),
                Map.entry("DialogoAutorizacionSupervisor", () -> DialogoAutorizacionSupervisor.crearParaInspeccion(
                        owner, PoliticaAcceso.Accion.RETIRAR_ITEMS_ENVIADOS, 42,
                        "Retirar 1× Pabellón Criollo (ya enviado a cocina)", "Pedro Cajero", null,
                        (a, id, u, c, m) -> new Servicio.AutorizacionSupervisorContexto(1, "Carlos Admin", m, null))),
                Map.entry("DialogoTasaSecundaria", () -> DialogoTasaSecundaria.crearParaInspeccion(
                        owner, Mockito.mock(Modelo.ConfiguracionRepositorio.class), new BigDecimal("40.0000"))));
    }

    private List<String> auditarSubTabs(Sistema sistema, String nombreCampo,
            String prefijo, int w, int h, int escala) throws Exception {
        JTabbedPane sub = campo(sistema, nombreCampo, JTabbedPane.class);
        List<String> out = new ArrayList<>();
        for (int i = 0; i < sub.getTabCount(); i++) {
            final int idx = i;
            enEdt(() -> {
                sub.setSelectedIndex(idx);
                sistema.revalidate();
            });
            Thread.sleep(90);
            String title = enEdt(() -> sub.getTitleAt(idx));
            out.addAll(auditarConScrollPorPasos(sistema, enEdt(() -> sub.getComponentAt(idx)),
                    prefijo + "/" + title + " @" + w + "x" + h + " " + escala + "%"));
        }
        enEdt(() -> sub.setSelectedIndex(0));
        return out;
    }

    private List<String> auditarConScrollPorPasos(Component ventana, Component raiz, String contexto) throws Exception {
        if (raiz == null) return List.of();
        List<String> out = new ArrayList<>();
        List<JScrollPane> scrolls = enEdt(() -> {
            List<JScrollPane> encontrados = new ArrayList<>();
            recolectarScrollsVerticales(raiz, encontrados);
            return encontrados;
        });
        out.addAll(formatear(enEdt(() -> DetectorSolapesUi.analizarCompleto((Container) raiz)), contexto));
        // Barrido paranoico: medios pasos (vp/2) en AMBOS ejes, por eje y sin
        // combinarlos (combinatorio en scrolls anidados; cada eje se audita solo).
        for (JScrollPane sp : scrolls) {
            int vpW = enEdt(() -> sp.getViewport().getWidth());
            int vpH = enEdt(() -> sp.getViewport().getHeight());
            int totalW = enEdt(() -> sp.getViewport().getViewSize().width);
            int totalH = enEdt(() -> sp.getViewport().getViewSize().height);
            if (vpH > 0 && totalH > vpH) {
                int pasoY = pasoAcotado(vpH, totalH);
                for (int y = pasoY; y < totalH; y += pasoY) {
                    final int posY = Math.min(y, Math.max(0, totalH - vpH));
                    enEdt(() -> {
                        sp.getViewport().setViewPosition(new Point(0, posY));
                        if (ventana instanceof Container c) c.revalidate();
                    });
                    Thread.sleep(10);
                    out.addAll(formatear(enEdt(() -> DetectorSolapesUi.analizarCompleto((Container) raiz)), contexto));
                }
            }
            if (vpW > 0 && totalW > vpW
                    && sp.getHorizontalScrollBarPolicy() != JScrollPane.HORIZONTAL_SCROLLBAR_NEVER) {
                int pasoX = pasoAcotado(vpW, totalW);
                for (int x = pasoX; x < totalW; x += pasoX) {
                    final int posX = Math.min(x, Math.max(0, totalW - vpW));
                    enEdt(() -> {
                        sp.getViewport().setViewPosition(new Point(posX, 0));
                        if (ventana instanceof Container c) c.revalidate();
                    });
                    Thread.sleep(10);
                    out.addAll(formatear(enEdt(() -> DetectorSolapesUi.analizarCompleto((Container) raiz)), contexto));
                }
            }
            enEdt(() -> sp.getViewport().setViewPosition(new Point(0, 0)));
        }
        return out;
    }

    /** Paso de barrido acotado a <=24 posiciones por eje (vistas con pref. enorme no explotan). */
    private static int pasoAcotado(int vp, int total) {
        int paso = Math.max(1, vp / 2);
        while ((total - vp) / paso + 1 > 24) {
            paso *= 2;
        }
        return paso;
    }

    private List<String> formatear(List<DetectorSolapesUi.Hallazgo> hallazgos, String ctx) {
        registrarParanoicos(hallazgos);
        return hallazgos.stream()
                .filter(h -> h.tipo() == DetectorSolapesUi.Tipo.SOLAPE
                        || h.tipo() == DetectorSolapesUi.Tipo.FUERA_DE_PADRE)
                .map(h -> ctx + " -> " + h.tipo() + ": " + h.descripcion())
                .distinct().toList();
    }

    private void registrarParanoicos(List<DetectorSolapesUi.Hallazgo> hallazgos) {
        for (DetectorSolapesUi.Hallazgo h : hallazgos) {
            String tipo = h.tipo().name();
            if (BASELINE_PARANOICO.containsKey(tipo)) {
                firmasParanoicas.add(firma(h));
            }
        }
    }

    private static String firma(DetectorSolapesUi.Hallazgo h) {
        String desc = h.descripcion();
        int corte = desc.length();
        for (String verbo : new String[]{" queda a ", " alto ", " muestra ", " icono recortado",
                " item seleccionado", " requiere ", " excede ", " se cruza "}) {
            int idx = desc.indexOf(verbo);
            if (idx >= 0 && idx < corte) corte = idx;
        }
        String[] seg = desc.substring(0, corte).split("/");
        String ultimos = seg.length >= 2 ? seg[seg.length - 2] + "/" + seg[seg.length - 1] : desc.substring(0, corte);
        String extra = "";
        if (h.b() != null) {
            String[] segB = DetectorSolapesUi.ruta(h.b()).split("/");
            extra = "|" + segB[segB.length - 1];
        }
        return h.tipo().name() + "|" + ultimos + extra;
    }

    private void assertParanoicosDentroBaseline() {
        Map<String, Long> conteos = firmasParanoicas.stream()
                .collect(java.util.stream.Collectors.groupingBy(f -> f.substring(0, f.indexOf('|')),
                        java.util.stream.Collectors.counting()));
        for (Map.Entry<String, Long> e : conteos.entrySet()) {
            assertThat(e.getValue())
                    .as("firmas paranoicas %s por encima del baseline decreciente: %s", e.getKey(), firmasParanoicas)
                    .isLessThanOrEqualTo(BASELINE_PARANOICO.getOrDefault(e.getKey(), 0));
        }
    }

    private void recolectarScrollsVerticales(Component c, List<JScrollPane> salida) {
        // Nombre historico: ahora recolecta scrolls con recorrido en cualquier eje.
        if (c instanceof JScrollPane sp
                && (sp.getVerticalScrollBarPolicy() != JScrollPane.VERTICAL_SCROLLBAR_NEVER
                        || sp.getHorizontalScrollBarPolicy() != JScrollPane.HORIZONTAL_SCROLLBAR_NEVER)
                && sp.getViewport().getView() instanceof Container) {
            salida.add(sp);
        }
        if (c instanceof Container cont) {
            for (Component h : cont.getComponents()) recolectarScrollsVerticales(h, salida);
        }
    }

    private void esperarTituloEstable(Component pagina, int idx) throws Exception {
        if (idx < 0 || idx >= TITULOS_ENCABEZADO.length || pagina == null) return;
        String esperado = TITULOS_ENCABEZADO[idx];
        long fin = System.currentTimeMillis() + 6000;
        while (System.currentTimeMillis() < fin) {
            String actual = enEdt(() -> buscarTitulo(pagina));
            if (esperado.equals(actual)) return;
            Thread.sleep(150);
        }
    }

    private String buscarTitulo(Component c) {
        if (c instanceof JLabel lbl && "uxTituloEncabezado".equals(lbl.getName())) return lbl.getText();
        if (c instanceof Container cont) {
            for (Component h : cont.getComponents()) {
                String hallado = buscarTitulo(h);
                if (hallado != null) return hallado;
            }
        }
        return null;
    }

    private static <T> T campo(Object contenedor, String nombreCampo, Class<T> tipo) {
        try {
            Field f = contenedor.getClass().getDeclaredField(nombreCampo);
            f.setAccessible(true);
            return tipo.cast(f.get(contenedor));
        } catch (ReflectiveOperationException ex) {
            throw new AssertionError("Sin campo " + nombreCampo, ex);
        }
    }
}
