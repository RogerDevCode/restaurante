package Vista;

import Controlador.PedidosControlador;
import Modelo.Config;
import Modelo.DetallePedido;
import Modelo.ErrorAplicacionException;
import Modelo.PagoPedido;
import Modelo.Pedidos;
import Servicio.CalculoMonetarioPedido;
import Servicio.GestorBloqueoCobro;
import Servicio.MotorCobroGrillaDirecta;
import Servicio.PlanPagosCobro;
import Servicio.PlanPagosCobro.Estado;
import Servicio.PlanPagosCobro.Linea;
import Servicio.PlanPagosCobro.Metodo;
import Servicio.PlanPagosCobro.Resultado;
import Servicio.PlanPagosCobro.Saldo;
import Servicio.PoliticaAcceso;
import com.restaurante.shared.config.CatalogoConfiguracionOperativa;

import javax.swing.*;
import javax.swing.border.Border;
import javax.swing.border.EmptyBorder;
import javax.swing.border.LineBorder;
import javax.swing.text.JTextComponent;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Diálogo modal de cobro para restaurante, bi-moneda (USD base, Bs derivado).
 *
 * <p>Diseñado ergonómicamente para pantallas táctiles y resoluciones de 1024×600
 * (altura acotada a 560 px). Los métodos de pago son tiles grandes con iconos
 * vectoriales Java2D ({@link BotonMetodoPago} / {@link IconoMetodoPago}) de ancho
 * completo, nítidos a cualquier DPI. Camino de 0 clics con Efectivo $ precargado
 * (ENTER cobra). Acceso directo a Pre-Factura y atajos F1-F9.</p>
 */
public class DialogoCobroPedido extends JDialog {

    private static final Logger LOGGER = Logger.getLogger(DialogoCobroPedido.class.getName());

    private record ResultadoCobroSwing(com.restaurante.shared.dto.ResultadoCobroDto cobro,
            Servicio.ResultadoSalidaTicket salidaTicket, String errorImpresion) { }

    private static final String CLIENTE_NOMBRE_DEFECTO = "Consumidor Final";
    private static final String CLIENTE_DOC_DEFECTO = "V-00000000";

    private static final Color COLOR_TEXTO = new Color(44, 62, 80);
    private static final Color COLOR_BORDE = new Color(218, 225, 231);
    private static final Border BORDE_ACTIVO = BorderFactory.createLineBorder(new Color(241, 196, 15), 3);

    private enum Nivel {
        INFO(new Color(44, 62, 80)),
        OK(new Color(30, 132, 73)),
        AVISO(new Color(183, 110, 0)),
        ERROR(new Color(192, 57, 43));

        final Color color;

        Nivel(Color color) {
            this.color = color;
        }
    }

    private record EstiloMetodo(String etiqueta, String subtitulo, String nombreComponente, Color color, int tecla) { }

    private static final Map<Metodo, EstiloMetodo> ESTILOS = new EnumMap<>(Metodo.class);

    static {
        ESTILOS.put(Metodo.EFECTIVO_USD, new EstiloMetodo("Efectivo $", "Divisas · IGTF", "btnCobroEfectivoUsd", new Color(39, 174, 96), KeyEvent.VK_F2));
        ESTILOS.put(Metodo.EFECTIVO_BS, new EstiloMetodo("Efectivo Bs", "Bolívares", "btnCobroEfectivoBs", new Color(41, 128, 185), KeyEvent.VK_F3));
        ESTILOS.put(Metodo.TARJETA, new EstiloMetodo("Punto / Tarjeta", "Débito · Crédito", "btnCobroTarjeta", new Color(52, 73, 94), KeyEvent.VK_F4));
        ESTILOS.put(Metodo.PAGO_MOVIL, new EstiloMetodo("Pago Móvil", "Bolívares", "btnCobroPagoMovil", new Color(142, 68, 173), KeyEvent.VK_F5));
        ESTILOS.put(Metodo.TRANSFERENCIA, new EstiloMetodo("Transferencia", "Bolívares", "btnCobroTransferencia", new Color(22, 160, 133), KeyEvent.VK_F6));
        ESTILOS.put(Metodo.CORTESIA, new EstiloMetodo("Cortesía", "Con permiso", "btnCobroCortesia", new Color(211, 84, 0), KeyEvent.VK_F7));
        ESTILOS.put(Metodo.CASHEA, new EstiloMetodo("CASHEA", "Bolívares", "btnCobroCashea", new Color(231, 184, 44), KeyEvent.VK_F9));
    }

    // ---------------------------------------------------------------- datos del pedido

    private final PedidosControlador controlador;
    private final int idPedido;
    private final Pedidos pedido;
    private final List<DetallePedido> detalles;
    private final GestorBloqueoCobro gestorBloqueo;
    private final int idUsuario;
    private final String nombreUsuario;
    private final Config configEmpresa;
    private final PoliticaAcceso politicaAcceso;
    private final Consumer<Boolean> callbackFinalizado;
    private final Modelo.ClienteRepositorio clienteRepositorio;
    private final java.util.function.Supplier<BigDecimal> proveedorAlicuotaIgtf;
    private BigDecimal alicuotaIgtf;

    private BigDecimal tasaCambio;
    private final BigDecimal tasaPrincipalOriginal;
    private final boolean tasaValida;
    private BigDecimal totalUsd;
    private BigDecimal totalBs;
    private CalculoMonetarioPedido.CalculoPedido calculo;

    // ---------------------------------------------------------------- estado del cobro

    private PlanPagosCobro plan;
    private BigDecimal tasaSecundariaActiva;
    private Servicio.AutorizacionSupervisorContexto supervisorTasaSecundaria;
    private java.util.function.Supplier<BigDecimal> proveedorTasaSecundariaOpcional;
    private JLabel lblTasaCabecera;
    private JLabel lblTestigoTasaSecundaria;
    private String modoCobroActual;
    private final Consumer<String> alCambiarModoCobro;
    private Metodo metodoActivo = Metodo.EFECTIVO_USD;
    private boolean montoAutocompletado = false;
    private boolean actualizandoMontoInterno = false;
    private boolean enProcesamiento = false;
    private boolean centinelaVigente = true;
    private boolean renovacionEnCurso = false;
    private javax.swing.Timer timerRenovacionCentinela;
    private final com.restaurante.swing.cliente.GestorClaveIdempotencia clavesIdempotencia =
            new com.restaurante.swing.cliente.GestorClaveIdempotencia();

    // ---------------------------------------------------------------- componentes

    private JLabel lblTotalUsd;
    private JLabel lblTotalBs;
    private JLabel lblIgtfEstimado;
    private JLabel lblSaldo;
    private JPanel cardSaldo;
    private JPanel pnlLineas;
    private JLabel lblVueltoValor;
    private JLabel lblEstado;

    private JLabel lblClienteResumen;
    private JButton btnCambiarCliente;
    private JButton btnClienteDefecto;
    private JPanel pnlClienteEdicion;
    private JTextField txtClienteNombre;
    private JTextField txtClienteDoc;

    private final Map<Metodo, JButton> botonesMetodo = new EnumMap<>(Metodo.class);
    private final Map<Metodo, Border> bordesOriginales = new EnumMap<>(Metodo.class);
    private final Map<Metodo, Boolean> bordesPintados = new EnumMap<>(Metodo.class);
    private final JButton[] chipsSugeridos = new JButton[4];
    private final BigDecimal[] montosChip = new BigDecimal[4];
    private JButton btnChipExactoUsd;
    private JButton btnPrellenarSaldo;
    private final JButton[] botonesBilleteFijo = new JButton[5];
    private JTextField txtMonto;
    private JTextField txtReferenciaPago;
    private javax.swing.JSpinner spnCuotasCashea;
    private JPanel cardVuelto;
    private JPanel cardTotal;
    private JPanel panelMetodos;
    private Component espaciadorMetodos;
    private JPanel gridMetodos;
    private CardLayout cardLayoutIzquierdo;
    private JPanel panelIzquierdoCards;
    private PanelCobroMultimetodo panelMultimetodo;
    private PanelCobroGrillaDirecta panelGrillaDirecta;
    private JButton btnModoCobroA;
    private JButton btnModoCobroB;
    private JButton btnModoCobroC;
    private JLabel lblBannerSinTasa;
    private JPanel datosPagoPanel;
    private JPanel chipsPanel;
    private JPanel filaFijosPanel;
    private JPanel panelCliente;
    private javax.swing.JScrollPane scrollLineas;
    private ControlEscalaTexto controlEscala;
    private final Runnable escalaListener = this::aplicarEscalaTexto;

    private JButton btnPreFactura;
    private JButton btnMas;
    private JButton btnAyuda;
    private JPopupMenu menuMas;
    private JButton btnCancelar;
    private JButton btnConfirmarCobro;
    private JProgressBar progressBar;

    public DialogoCobroPedido(Frame owner, PedidosControlador controlador, int idPedido,
                              Pedidos pedido, List<DetallePedido> detalles, GestorBloqueoCobro gestorBloqueo,
                              int idUsuario, String nombreUsuario, Config configEmpresa,
                              PoliticaAcceso politicaAcceso, Consumer<Boolean> callbackFinalizado) {
        this(owner, controlador, idPedido, pedido, detalles, gestorBloqueo, idUsuario, nombreUsuario,
                configEmpresa, politicaAcceso, callbackFinalizado, null, null);
    }

    public DialogoCobroPedido(Frame owner, PedidosControlador controlador, int idPedido,
                              Pedidos pedido, List<DetallePedido> detalles, GestorBloqueoCobro gestorBloqueo,
                              int idUsuario, String nombreUsuario, Config configEmpresa,
                              PoliticaAcceso politicaAcceso, Consumer<Boolean> callbackFinalizado,
                              Modelo.ClienteRepositorio clienteRepositorio) {
        this(owner, controlador, idPedido, pedido, detalles, gestorBloqueo, idUsuario, nombreUsuario,
                configEmpresa, politicaAcceso, callbackFinalizado, clienteRepositorio, null);
    }

    public DialogoCobroPedido(Frame owner, PedidosControlador controlador, int idPedido,
                              Pedidos pedido, List<DetallePedido> detalles, GestorBloqueoCobro gestorBloqueo,
                              int idUsuario, String nombreUsuario, Config configEmpresa,
                              PoliticaAcceso politicaAcceso, Consumer<Boolean> callbackFinalizado,
                              Modelo.ClienteRepositorio clienteRepositorio,
                              java.util.function.Supplier<BigDecimal> proveedorAlicuotaIgtf) {
        this(owner, controlador, idPedido, pedido, detalles, gestorBloqueo, idUsuario, nombreUsuario,
                configEmpresa, politicaAcceso, callbackFinalizado, clienteRepositorio, proveedorAlicuotaIgtf,
                CatalogoConfiguracionOperativa.MODO_COBRO_CLASICO, null);
    }

    public DialogoCobroPedido(Frame owner, PedidosControlador controlador, int idPedido,
                              Pedidos pedido, List<DetallePedido> detalles, GestorBloqueoCobro gestorBloqueo,
                              int idUsuario, String nombreUsuario, Config configEmpresa,
                              PoliticaAcceso politicaAcceso, Consumer<Boolean> callbackFinalizado,
                              Modelo.ClienteRepositorio clienteRepositorio,
                              java.util.function.Supplier<BigDecimal> proveedorAlicuotaIgtf,
                              String modoCobroInicial,
                              Consumer<String> alCambiarModoCobro) {
        super(owner, "Cobro y Facturación · Pedido #" + idPedido, true);
        this.controlador = controlador;
        this.idPedido = idPedido;
        this.pedido = pedido;
        this.detalles = detalles != null ? List.copyOf(detalles) : List.of();
        this.gestorBloqueo = gestorBloqueo != null ? gestorBloqueo : new GestorBloqueoCobro();
        this.idUsuario = idUsuario;
        this.nombreUsuario = nombreUsuario;
        this.configEmpresa = configEmpresa;
        this.politicaAcceso = politicaAcceso;
        this.callbackFinalizado = callbackFinalizado;
        this.clienteRepositorio = clienteRepositorio;
        this.proveedorAlicuotaIgtf = proveedorAlicuotaIgtf;
        this.modoCobroActual = CatalogoConfiguracionOperativa.normalizarModoCobro(modoCobroInicial, false);
        this.alCambiarModoCobro = alCambiarModoCobro;

        BigDecimal tasaResuelta = resolverTasa(pedido, configEmpresa);
        this.tasaValida = tasaResuelta != null && tasaResuelta.signum() > 0;
        this.tasaCambio = (this.tasaValida ? tasaResuelta : BigDecimal.ONE).setScale(4, RoundingMode.HALF_UP);
        this.tasaPrincipalOriginal = this.tasaCambio;

        if (!this.detalles.isEmpty()) {
            this.calculo = CalculoMonetarioPedido.calcularPedido(this.detalles, this.tasaCambio);
            this.totalUsd = this.calculo.totalUsd().setScale(2, RoundingMode.HALF_UP);
        } else if (pedido != null && pedido.getTotalDecimal() != null) {
            this.calculo = null;
            this.totalUsd = pedido.getTotalDecimal().setScale(2, RoundingMode.HALF_UP);
        } else {
            this.calculo = null;
            this.totalUsd = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }

        // Anclaje al total_bs oficial de la BD (exigido por PedidosDao para ajusteCambioBs)
        if (pedido != null && pedido.getTotalBs() != null && pedido.getTotalBs().signum() > 0) {
            this.totalBs = pedido.getTotalBs().setScale(2, RoundingMode.HALF_UP);
        } else if (this.calculo != null && this.tasaValida) {
            this.totalBs = this.calculo.totalVes().setScale(2, RoundingMode.HALF_UP);
        } else if (this.tasaValida) {
            this.totalBs = this.totalUsd.multiply(this.tasaCambio).setScale(2, RoundingMode.HALF_UP);
        } else {
            this.totalBs = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }

        this.plan = new PlanPagosCobro(this.totalUsd, this.totalBs, this.tasaCambio, this.tasaValida);
        this.plan.precargarEfectivoUsd();

        construirUi();
        configurarAtajosTeclado();
        EscalaTexto.addListener(escalaListener);
        aplicarModoCobroEnUi(false);
        refrescar();
        aplicarEscalaTexto();
        if (this.totalUsd.signum() <= 0) {
            estado("No se puede cobrar un pedido sin total positivo.", Nivel.ERROR);
        } else {
            estado(mensajeInicialSegunModo(), Nivel.INFO);
        }
        timerRenovacionCentinela = new javax.swing.Timer(
                (int) Math.max(1_000L, Servicio.GestorBloqueoCobro.TTL_MS / 3), e -> renovarCentinelaAsync());
        timerRenovacionCentinela.setRepeats(true);
        timerRenovacionCentinela.start();
        cargarAlicuotaIgtfAsync();
    }

    private static BigDecimal resolverTasa(Pedidos pedido, Config cfg) {
        BigDecimal t = pedido != null ? pedido.getTasaCambio() : null;
        if (t != null && t.signum() > 0) {
            return t;
        }
        t = cfg != null ? cfg.getTasaDolar() : null;
        return (t != null && t.signum() > 0) ? t : null;
    }

    // ================================================================= construcción de la UI

    private void construirUi() {
        Dimension pantalla = Toolkit.getDefaultToolkit().getScreenSize();
        setMinimumSize(new Dimension(
                Math.min(1024, Math.max(360, pantalla.width - 16)),
                Math.min(672, Math.max(360, pantalla.height - 16))));
        setSize(Math.min(1180, pantalla.width - 16), Math.min(700, pantalla.height - 16));
        setResizable(true);
        setLocationRelativeTo(getOwner());
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                if (!enProcesamiento) {
                    cancelarYCerrar();
                }
            }

            @Override
            public void windowOpened(WindowEvent e) {
                enfocarControlInicialSegunModo();
            }
        });

        JPanel principal = new JPanel(new BorderLayout(8, 8));
        principal.setBorder(new EmptyBorder(8, 12, 8, 12));
        principal.setBackground(new Color(245, 247, 250));

        principal.add(crearPanelCabecera(), BorderLayout.NORTH);

        JPanel centro = new PanelScrollableVertical();
        centro.setLayout(new BoxLayout(centro, BoxLayout.Y_AXIS));
        centro.setOpaque(false);
        JPanel pnlMetodos = crearPanelMetodos();
        pnlMetodos.setAlignmentX(Component.LEFT_ALIGNMENT);
        centro.add(pnlMetodos);
        espaciadorMetodos = Box.createVerticalStrut(EscalaTexto.tamano(8));
        centro.add(espaciadorMetodos);

        JPanel inferior = new JPanel(new GridBagLayout());
        inferior.setOpaque(false);
        inferior.setAlignmentX(Component.LEFT_ALIGNMENT);

        cardLayoutIzquierdo = new CardLayout();
        panelIzquierdoCards = new JPanel(cardLayoutIzquierdo);
        panelIzquierdoCards.setOpaque(false);
        panelIzquierdoCards.add(crearPanelIzquierdo(), CatalogoConfiguracionOperativa.MODO_COBRO_CLASICO);
        panelMultimetodo = new PanelCobroMultimetodo(totalUsd, totalBs, tasaCambio, tasaValida,
                this::refrescar, this::ejecutarCobro, this::aplicarCortesiaConPermiso);
        panelIzquierdoCards.add(panelMultimetodo, CatalogoConfiguracionOperativa.MODO_COBRO_MULTIMETODO);
        panelGrillaDirecta = new PanelCobroGrillaDirecta(totalUsd, totalBs, tasaCambio, tasaValida,
                this::refrescar, this::ejecutarCobro, this::aplicarCortesiaConPermiso);
        panelIzquierdoCards.add(panelGrillaDirecta, CatalogoConfiguracionOperativa.MODO_COBRO_GRILLA_DIRECTA);

        GridBagConstraints gcIzq = new GridBagConstraints();
        gcIzq.gridx = 0;
        gcIzq.gridy = 0;
        gcIzq.weightx = 0.56;
        gcIzq.weighty = 1.0;
        gcIzq.fill = GridBagConstraints.BOTH;
        gcIzq.insets = new Insets(0, 0, 0, 10);
        inferior.add(panelIzquierdoCards, gcIzq);

        GridBagConstraints gcDer = new GridBagConstraints();
        gcDer.gridx = 1;
        gcDer.gridy = 0;
        gcDer.weightx = 0.44;
        gcDer.weighty = 1.0;
        gcDer.fill = GridBagConstraints.BOTH;
        inferior.add(crearPanelDerecho(), gcDer);

        centro.add(inferior);
        JScrollPane scrollCentro = new JScrollPane(centro,
                ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scrollCentro.setBorder(null);
        scrollCentro.setOpaque(false);
        scrollCentro.getViewport().setOpaque(false);
        scrollCentro.getVerticalScrollBar().setUnitIncrement(16);
        principal.add(scrollCentro, BorderLayout.CENTER);

        JPanel sur = new JPanel(new BorderLayout(0, 4));
        sur.setOpaque(false);
        lblEstado = etiqueta(" ", 11, Font.BOLD, COLOR_TEXTO);
        lblEstado.setName("lblCobroEstado");
        lblEstado.setBorder(new EmptyBorder(0, 2, 0, 2));
        sur.add(lblEstado, BorderLayout.NORTH);
        sur.add(crearBarraInferior(), BorderLayout.CENTER);
        principal.add(sur, BorderLayout.SOUTH);

        setContentPane(principal);
    }

    // ----------------------------------------------------------------- cabecera

    private JPanel crearPanelCabecera() {
        JPanel contenedor = new JPanel(new BorderLayout(0, 4));
        contenedor.setOpaque(false);

        JPanel cab = new JPanel(new BorderLayout(10, 0));
        cab.setBackground(new Color(33, 47, 61));
        cab.setBorder(new EmptyBorder(6, 12, 6, 12));

        String numMesa = pedido != null && pedido.getNum_mesa() > 0 ? String.valueOf(pedido.getNum_mesa()) : "—";
        JLabel tit = etiqueta("PEDIDO #" + idPedido + "  ·  MESA: " + numMesa, 14, Font.BOLD, Color.WHITE);
        cab.add(tit, BorderLayout.WEST);

        // Selector rápido de pantalla de cobro (A / B / C)
        JPanel pnlModos = new JPanel(new FlowLayout(FlowLayout.CENTER, 4, 0));
        pnlModos.setOpaque(false);
        btnModoCobroA = crearBotonModoCobro("A · Clásica", "btnModoCobroA",
                "Pantalla A: botones rápidos (clásica)", CatalogoConfiguracionOperativa.MODO_COBRO_CLASICO);
        btnModoCobroB = crearBotonModoCobro("B · Multimétodo", "btnModoCobroB",
                "Pantalla B: planilla multimétodo $ ↔ Bs (por defecto)", CatalogoConfiguracionOperativa.MODO_COBRO_MULTIMETODO);
        btnModoCobroC = crearBotonModoCobro("C · Grilla POS", "btnModoCobroC",
                "Pantalla C: grilla directa POS con atajos F2–F9", CatalogoConfiguracionOperativa.MODO_COBRO_GRILLA_DIRECTA);
        pnlModos.add(btnModoCobroA);
        pnlModos.add(btnModoCobroB);
        pnlModos.add(btnModoCobroC);
        cab.add(pnlModos, BorderLayout.CENTER);

        String infoTasa = tasaValida
                ? "Tasa: Bs " + tasaCambio.toPlainString() + " / $"
                : "⚠ Sin tasa de cambio";
        lblTasaCabecera = etiqueta(infoTasa, 12, Font.PLAIN, tasaValida ? new Color(208, 236, 231) : new Color(245, 183, 177));
        lblTasaCabecera.setName("lblCobroTasa");
        lblTestigoTasaSecundaria = etiqueta("● T2", 11, Font.BOLD, new Color(255, 248, 225));
        lblTestigoTasaSecundaria.setName("lblTestigoTasaSecundaria");
        lblTestigoTasaSecundaria.setOpaque(true);
        lblTestigoTasaSecundaria.setBackground(new Color(180, 83, 9));
        lblTestigoTasaSecundaria.setBorder(new EmptyBorder(2, 7, 2, 7));
        lblTestigoTasaSecundaria.setToolTipText("Tasa secundaria activa solo para esta cuenta (no se imprime en el ticket)");
        lblTestigoTasaSecundaria.setVisible(false);
        controlEscala = new ControlEscalaTexto(Color.WHITE, new Color(52, 73, 94));
        JPanel pnlEste = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        pnlEste.setOpaque(false);
        pnlEste.add(controlEscala);
        pnlEste.add(lblTestigoTasaSecundaria);
        pnlEste.add(lblTasaCabecera);
        cab.add(pnlEste, BorderLayout.EAST);

        contenedor.add(cab, BorderLayout.CENTER);

        if (!tasaValida) {
            lblBannerSinTasa = etiqueta(
                    "⚠ SIN TASA DE CAMBIO ACTIVA — Métodos en Bs (F3–F6, F9) bloqueados. Solo Efectivo $ (F2) disponible.",
                    12, Font.BOLD, Color.WHITE);
            lblBannerSinTasa.setName("lblCobroBannerSinTasa");
            lblBannerSinTasa.setOpaque(true);
            lblBannerSinTasa.setBackground(new Color(192, 57, 43));
            lblBannerSinTasa.setBorder(new EmptyBorder(5, 12, 5, 12));
            lblBannerSinTasa.setHorizontalAlignment(SwingConstants.CENTER);
            contenedor.add(lblBannerSinTasa, BorderLayout.SOUTH);
        }

        return contenedor;
    }

    private JButton crearBotonModoCobro(String texto, String nombre, String tooltip, String codigoModo) {
        JButton b = new JButton(texto);
        b.setName(nombre);
        b.setFont(new Font("Segoe UI", Font.BOLD, 11));
        b.setFocusable(false);
        b.setCursor(new Cursor(Cursor.HAND_CURSOR));
        b.setMargin(new Insets(3, 8, 3, 8));
        b.setToolTipText(tooltip);
        b.addActionListener(e -> cambiarModoCobro(codigoModo));
        return b;
    }

    public String getModoCobroActual() {
        return modoCobroActual;
    }

    public void cambiarModoCobro(String nuevoModo) {
        if (enProcesamiento) {
            return;
        }
        String normalizado = CatalogoConfiguracionOperativa.normalizarModoCobro(nuevoModo, false);
        if (normalizado.equals(modoCobroActual)) {
            return;
        }
        modoCobroActual = normalizado;
        aplicarModoCobroEnUi(true);
        if (alCambiarModoCobro != null) {
            alCambiarModoCobro.accept(modoCobroActual);
        }
        refrescar();
        estado(mensajeInicialSegunModo(), Nivel.INFO);
        enfocarControlInicialSegunModo();
    }

    private void aplicarModoCobroEnUi(boolean revalidar) {
        boolean clasico = esModoClasico();
        if (panelMetodos != null) {
            panelMetodos.setVisible(clasico);
        }
        if (espaciadorMetodos != null) {
            espaciadorMetodos.setVisible(clasico);
        }
        if (cardLayoutIzquierdo != null && panelIzquierdoCards != null) {
            cardLayoutIzquierdo.show(panelIzquierdoCards, modoCobroActual);
        }
        estilizarBotonModoCobro(btnModoCobroA, CatalogoConfiguracionOperativa.MODO_COBRO_CLASICO.equals(modoCobroActual));
        estilizarBotonModoCobro(btnModoCobroB, CatalogoConfiguracionOperativa.MODO_COBRO_MULTIMETODO.equals(modoCobroActual));
        estilizarBotonModoCobro(btnModoCobroC, CatalogoConfiguracionOperativa.MODO_COBRO_GRILLA_DIRECTA.equals(modoCobroActual));
        if (revalidar) {
            revalidate();
            repaint();
        }
    }

    private static void estilizarBotonModoCobro(JButton boton, boolean activo) {
        if (boton == null) {
            return;
        }
        if (activo) {
            Sistema.botonSolido(boton, new Color(241, 196, 15), new Color(33, 47, 61));
        } else {
            Sistema.botonSolido(boton, new Color(52, 73, 94), new Color(218, 227, 235));
        }
    }

    private boolean esModoClasico() {
        return CatalogoConfiguracionOperativa.MODO_COBRO_CLASICO.equals(modoCobroActual);
    }

    private boolean esModoMultimetodo() {
        return CatalogoConfiguracionOperativa.MODO_COBRO_MULTIMETODO.equals(modoCobroActual);
    }

    private boolean esModoGrillaDirecta() {
        return CatalogoConfiguracionOperativa.MODO_COBRO_GRILLA_DIRECTA.equals(modoCobroActual);
    }

    private String mensajeInicialSegunModo() {
        if (esModoMultimetodo()) {
            return "Pantalla B (Multimétodo): ingrese montos en $ o Bs y use '= Resto' para cerrar el saldo.";
        }
        if (esModoGrillaDirecta()) {
            return "Pantalla C (Grilla POS): Efectivo $ precargado. Pulse ENTER para cobrar o F2–F6/F9 para cambiar método.";
        }
        return "Efectivo $ está precargado. ENTER en Monto aplica; use COBRAR para emitir la factura.";
    }

    private void enfocarControlInicialSegunModo() {
        if (esModoMultimetodo() && panelMultimetodo != null) {
            panelMultimetodo.enfocarInicial();
        } else if (esModoGrillaDirecta() && panelGrillaDirecta != null) {
            panelGrillaDirecta.enfocarInicial();
        } else if (btnConfirmarCobro != null) {
            btnConfirmarCobro.requestFocusInWindow();
        }
    }

    // ----------------------------------------------------------------- panel superior: forma de pago (tiles)

    private JPanel crearPanelMetodos() {
        JPanel pnl = panelBlanco();

        JLabel titMetodos = etiqueta("FORMA DE PAGO  (seleccione método; monto + ENTER aplica)", 11, Font.BOLD, COLOR_TEXTO);
        alinear(titMetodos);
        pnl.add(titMetodos);
        pnl.add(Box.createVerticalStrut(4));

        gridMetodos = new JPanel(new GridLayout(2, 4, 8, 8));
        gridMetodos.setOpaque(false);
        alinear(gridMetodos);
        for (Metodo m : Metodo.values()) {
            JButton b = crearBotonMetodo(m);
            botonesMetodo.put(m, b);
            bordesOriginales.put(m, b.getBorder());
            bordesPintados.put(m, b.isBorderPainted());
            gridMetodos.add(b);
        }
        gridMetodos.add(crearCeldaPagoMixto());
        pnl.add(gridMetodos);
        panelMetodos = pnl;
        return pnl;
    }

    private JPanel crearCeldaPagoMixto() {
        JPanel celda = new JPanel(new BorderLayout());
        celda.setName("pnlCobroPagoMixtoInfo");
        celda.setOpaque(false);
        celda.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createDashedBorder(new Color(160, 172, 184), 6f, 4f),
                new EmptyBorder(6, 10, 6, 10)));
        JLabel txt = etiqueta("<html><center><b>Pago mixto</b><br>"
                + "<span style='color:#4a5563;'>Combine varios métodos y pulse COBRAR</span></center></html>",
                11, Font.PLAIN, COLOR_TEXTO);
        txt.setHorizontalAlignment(SwingConstants.CENTER);
        celda.add(txt, BorderLayout.CENTER);
        return celda;
    }

    // ----------------------------------------------------------------- panel izquierdo: monto y billetes

    private JPanel crearPanelIzquierdo() {
        JPanel pnl = panelBlanco();

        JLabel titMonto = etiqueta("MONTO A PAGAR  (opcional, para pago parcial o vuelto)", 11, Font.BOLD, COLOR_TEXTO);
        alinear(titMonto);
        pnl.add(titMonto);
        pnl.add(Box.createVerticalStrut(3));

        txtMonto = new JTextField();
        txtMonto.setName("txtCobroMonto");
        txtMonto.getAccessibleContext().setAccessibleName("Monto del pago");
        titMonto.setLabelFor(txtMonto);
        txtMonto.setFont(new Font("Segoe UI", Font.BOLD, 18));
        txtMonto.setHorizontalAlignment(JTextField.RIGHT);
        txtMonto.setMaximumSize(new Dimension(Short.MAX_VALUE, 36));
        txtMonto.setPreferredSize(new Dimension(300, 36));
        txtMonto.setToolTipText("ENTER aplica el monto al método activo; F2–F7/F9 elige y aplica un método. Vacío = saldo completo.");
        txtMonto.addActionListener(e -> aplicarDesdeUi(metodoActivo));
        txtMonto.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            @Override
            public void insertUpdate(javax.swing.event.DocumentEvent e) {
                if (!actualizandoMontoInterno) montoAutocompletado = false;
            }

            @Override
            public void removeUpdate(javax.swing.event.DocumentEvent e) {
                if (!actualizandoMontoInterno) montoAutocompletado = false;
            }

            @Override
            public void changedUpdate(javax.swing.event.DocumentEvent e) {
                if (!actualizandoMontoInterno) montoAutocompletado = false;
            }
        });
        txtMonto.addFocusListener(new FocusAdapter() {
            @Override
            public void focusGained(FocusEvent e) {
                txtMonto.selectAll();
            }
        });
        alinear(txtMonto);
        pnl.add(txtMonto);

        JPanel datosPago = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 6, 0));
        datosPago.setOpaque(false);
        datosPago.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel lblReferencia = etiqueta("Referencia", 10, Font.BOLD, COLOR_TEXTO);
        txtReferenciaPago = new JTextField(13);
        txtReferenciaPago.setName("txtCobroReferencia");
        txtReferenciaPago.setToolTipText("Referencia opcional de Tarjeta, Pago Móvil, Transferencia o Cashea");
        txtReferenciaPago.getAccessibleContext().setAccessibleName("Referencia del pago, opcional");
        txtReferenciaPago.addActionListener(e -> aplicarDesdeUi(metodoActivo));
        lblReferencia.setLabelFor(txtReferenciaPago);
        JLabel lblCuotas = etiqueta("Cuotas Cashea", 10, Font.BOLD, COLOR_TEXTO);
        spnCuotasCashea = new javax.swing.JSpinner(new javax.swing.SpinnerNumberModel(1, 1, 36, 1));
        spnCuotasCashea.setName("spnCobroCuotasCashea");
        spnCuotasCashea.setToolTipText("Número de cuotas acordadas con Cashea");
        spnCuotasCashea.getAccessibleContext().setAccessibleName("Cuotas Cashea, de 1 a 36");
        lblCuotas.setLabelFor(spnCuotasCashea);
        datosPago.add(lblReferencia);
        datosPago.add(txtReferenciaPago);
        datosPago.add(lblCuotas);
        datosPago.add(spnCuotasCashea);
        pnl.add(Box.createVerticalStrut(3));
        pnl.add(datosPago);
        datosPagoPanel = datosPago;

        JLabel hint = etiqueta("<html><span style='color:#5c6773;'>Vacío = paga el saldo completo. "
                + "Se interpreta en <b>$</b> para Efectivo $ y en <b>Bs</b> para otros métodos.</span></html>", 10, Font.PLAIN, new Color(100, 112, 125));
        alinear(hint);
        pnl.add(Box.createVerticalStrut(2));
        pnl.add(hint);
        pnl.add(Box.createVerticalStrut(6));

        JLabel titChips = etiqueta("BILLETE ENTREGADO  (Efectivo $)", 11, Font.BOLD, COLOR_TEXTO);
        alinear(titChips);
        pnl.add(titChips);
        pnl.add(Box.createVerticalStrut(3));

        JPanel chips = new JPanel(new GridLayout(1, 5, 4, 0));
        chips.setOpaque(false);
        alinear(chips);
        for (int i = 0; i < chipsSugeridos.length; i++) {
            final int idx = i;
            JButton chip = new JButton("—");
            chip.setName("btnChipSugerido" + (i + 1));
            chip.setFont(new Font("Segoe UI", Font.BOLD, 13));
            chip.setBackground(new Color(240, 243, 244));
            chip.setForeground(COLOR_TEXTO);
            chip.setFocusable(false);
            chip.addActionListener(e -> {
                if (montosChip[idx] != null) {
                    aplicarBilleteUsd(montosChip[idx]);
                }
            });
            chipsSugeridos[i] = chip;
            chips.add(chip);
        }
        btnChipExactoUsd = new JButton("Exacto $");
        btnChipExactoUsd.setName("btnChipExactoUsd");
        btnChipExactoUsd.setFont(new Font("Segoe UI", Font.BOLD, 12));
        btnChipExactoUsd.setCursor(new Cursor(Cursor.HAND_CURSOR));
        Sistema.botonSolido(btnChipExactoUsd, new Color(0, 102, 102), Color.WHITE);
        btnChipExactoUsd.setToolTipText("Pagar exactamente el saldo restante en Efectivo USD ($)");
        btnChipExactoUsd.setFocusable(false);
        btnChipExactoUsd.addActionListener(e -> aplicarBilleteUsd(null));
        chips.add(btnChipExactoUsd);
        pnl.add(chips);
        chipsPanel = chips;
        pnl.add(Box.createVerticalStrut(5));

        JPanel filaFijos = new JPanel(new GridLayout(1, 6, 4, 0));
        filaFijos.setOpaque(false);
        alinear(filaFijos);
        int[] billetesFijos = {5, 10, 20, 50, 100};
        for (int i = 0; i < billetesFijos.length; i++) {
            final int valor = billetesFijos[i];
            JButton btnFijo = new JButton("+$" + valor);
            btnFijo.setName("btnBilleteFijo" + valor);
            btnFijo.setFont(new Font("Segoe UI", Font.BOLD, 11));
            btnFijo.setBackground(new Color(235, 245, 251));
            btnFijo.setForeground(new Color(21, 67, 96));
            btnFijo.setMargin(new Insets(1, 2, 1, 2));
            btnFijo.setFocusable(false);
            btnFijo.setToolTipText("Abonar billete de $" + valor + " en Efectivo USD (útil para pago mixto)");
            btnFijo.addActionListener(e -> aplicarBilleteUsd(BigDecimal.valueOf(valor)));
            botonesBilleteFijo[i] = btnFijo;
            filaFijos.add(btnFijo);
        }
        btnPrellenarSaldo = new JButton("Saldo (F10)");
        btnPrellenarSaldo.setName("btnPrellenarSaldo");
        btnPrellenarSaldo.setFont(new Font("Segoe UI", Font.BOLD, 10));
        btnPrellenarSaldo.setBackground(new Color(238, 242, 247));
        btnPrellenarSaldo.setForeground(COLOR_TEXTO);
        btnPrellenarSaldo.setMargin(new Insets(1, 2, 1, 2));
        btnPrellenarSaldo.setFocusable(false);
        btnPrellenarSaldo.setToolTipText("Pre-rellenar el saldo restante del método activo en el campo Monto (Atajo: F10)");
        btnPrellenarSaldo.addActionListener(e -> prellenarSaldoEnCampo());
        filaFijos.add(btnPrellenarSaldo);
        pnl.add(filaFijos);
        filaFijosPanel = filaFijos;

        pnl.add(Box.createVerticalGlue());
        return pnl;
    }

    private BotonMetodoPago crearBotonMetodo(Metodo m) {
        EstiloMetodo e = ESTILOS.get(m);
        BotonMetodoPago b = new BotonMetodoPago(m, e.etiqueta(), e.subtitulo(), e.color(),
                KeyEvent.getKeyText(e.tecla()));
        b.setName(e.nombreComponente());
        b.getAccessibleContext().setAccessibleName(m.nombreCorto() + ", atajo " + KeyEvent.getKeyText(e.tecla()));
        b.setPreferredSize(new Dimension(200, 78));
        b.setToolTipText(m.nombreCorto() + " (" + KeyEvent.getKeyText(e.tecla()) + ")"
                + ((!tasaValida && m != Metodo.EFECTIVO_USD) ? " — requiere tasa de cambio" : ""));
        b.addActionListener(ev -> aplicarDesdeMetodo(m));
        return b;
    }

    // ----------------------------------------------------------------- panel derecho: totales y saldo

    private JPanel crearPanelDerecho() {
        JPanel pnl = panelBlanco();

        // 1. Cliente (compacto y plegable)
        JPanel pnlCliente = new JPanel(new BorderLayout(6, 0));
        pnlCliente.setOpaque(false);
        alinear(pnlCliente);

        String nomIni = pedido != null && pedido.getClienteNombre() != null && !pedido.getClienteNombre().isBlank()
                ? pedido.getClienteNombre() : CLIENTE_NOMBRE_DEFECTO;
        lblClienteResumen = etiqueta("Cliente: " + nomIni, 11, Font.PLAIN, COLOR_TEXTO);
        lblClienteResumen.setName("lblCobroClienteResumen");
        AjusteTextoUi.marcarTruncadoIntencional(lblClienteResumen);
        pnlCliente.add(lblClienteResumen, BorderLayout.CENTER);

        btnCambiarCliente = new JButton("Editar");
        btnCambiarCliente.setName("btnCobroCambiarCliente");
        btnCambiarCliente.setFont(new Font("Segoe UI", Font.PLAIN, 10));
        btnCambiarCliente.setMargin(new Insets(1, 6, 1, 6));
        btnCambiarCliente.setFocusable(false);
        btnCambiarCliente.setToolTipText("Modificar el nombre y documento fiscal (C.I./RIF) del cliente");
        btnCambiarCliente.addActionListener(e -> alternarEdicionCliente());

        btnClienteDefecto = new JButton("Consumidor Final");
        btnClienteDefecto.setName("btnCobroClienteDefecto");
        btnClienteDefecto.setFont(new Font("Segoe UI", Font.PLAIN, 10));
        btnClienteDefecto.setMargin(new Insets(1, 5, 1, 5));
        btnClienteDefecto.setFocusable(false);
        btnClienteDefecto.setToolTipText("Restablecer cliente genérico Consumidor Final (V-00000000)");
        btnClienteDefecto.addActionListener(e -> restablecerClienteDefecto());

        JPanel pnlAccCli = new JPanel(new FlowLayout(FlowLayout.RIGHT, 3, 0));
        pnlAccCli.setOpaque(false);
        pnlAccCli.add(btnClienteDefecto);
        pnlAccCli.add(btnCambiarCliente);
        pnlCliente.add(pnlAccCli, BorderLayout.EAST);
        pnl.add(pnlCliente);
        panelCliente = pnlCliente;

        pnlClienteEdicion = crearPanelClienteEdicion();
        pnlClienteEdicion.setVisible(false);
        alinear(pnlClienteEdicion);
        pnl.add(pnlClienteEdicion);
        pnl.add(Box.createVerticalStrut(4));

        // 2. Tarjeta Total
        cardTotal = new JPanel(new GridLayout(3, 1, 0, 1));
        cardTotal.setBackground(new Color(235, 245, 251));
        cardTotal.setBorder(BorderFactory.createCompoundBorder(
                new LineBorder(new Color(174, 214, 241), 1, true), new EmptyBorder(4, 10, 4, 10)));
        alinear(cardTotal);

        lblTotalUsd = etiqueta("TOTAL:  $ " + totalUsd.toPlainString(), 24, Font.BOLD, new Color(21, 67, 96));
        lblTotalUsd.setName("lblCobroTotalUsd");
        lblTotalUsd.setToolTipText("Monto total del pedido en dólares estadounidenses (USD)");
        cardTotal.add(lblTotalUsd);

        lblTotalBs = etiqueta(tasaValida ? "Equivalente:  Bs " + totalBs.toPlainString() : "Sin equivalente en Bs", 16, Font.BOLD, new Color(46, 64, 83));
        lblTotalBs.setName("lblCobroTotalBs");
        lblTotalBs.setToolTipText("Monto equivalente en bolívares según la tasa de cambio oficial");
        cardTotal.add(lblTotalBs);

        lblIgtfEstimado = etiqueta("IGTF estimado: consultando alícuota…", 11, Font.BOLD, new Color(125, 82, 0));
        lblIgtfEstimado.setName("lblCobroIgtfEstimado");
        lblIgtfEstimado.getAccessibleContext().setAccessibleName("IGTF estimado antes de confirmar el cobro");
        lblIgtfEstimado.setToolTipText("Estimado según los pagos en efectivo USD; el importe definitivo se confirma al cobrar.");
        AjusteTextoUi.marcarTruncadoIntencional(lblIgtfEstimado);
        cardTotal.add(lblIgtfEstimado);
        pnl.add(cardTotal);
        pnl.add(Box.createVerticalStrut(4));

        // 3. Tarjeta Saldo
        cardSaldo = new JPanel(new BorderLayout());
        alinear(cardSaldo);

        lblSaldo = etiqueta("SALDO: —", 14, Font.BOLD, COLOR_TEXTO);
        lblSaldo.setName("lblCobroSaldo");
        lblSaldo.setHorizontalAlignment(SwingConstants.CENTER);
        lblSaldo.setToolTipText("Saldo restante por pagar para completar la factura");
        cardSaldo.add(lblSaldo, BorderLayout.CENTER);
        pnl.add(cardSaldo);
        pnl.add(Box.createVerticalStrut(4));

        // 4. Desglose de pagos
        JLabel titLineas = etiqueta("DESGLOSE DE PAGOS", 11, Font.BOLD, COLOR_TEXTO);
        alinear(titLineas);
        pnl.add(titLineas);
        pnl.add(Box.createVerticalStrut(2));

        pnlLineas = new JPanel();
        pnlLineas.setLayout(new BoxLayout(pnlLineas, BoxLayout.Y_AXIS));
        pnlLineas.setOpaque(false);

        scrollLineas = new JScrollPane(pnlLineas);
        scrollLineas.setName("scrollCobroLineas");
        scrollLineas.setBorder(BorderFactory.createCompoundBorder(
                new LineBorder(COLOR_BORDE, 1, true), new EmptyBorder(2, 4, 2, 4)));
        scrollLineas.setMinimumSize(new Dimension(380, 118));
        scrollLineas.setMaximumSize(new Dimension(Short.MAX_VALUE, 224));
        scrollLineas.setPreferredSize(new Dimension(380, 124));
        scrollLineas.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scrollLineas.setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED);
        alinear(scrollLineas);
        pnl.add(scrollLineas);
        pnl.add(Box.createVerticalStrut(4));

        // 5. Vuelto
        cardVuelto = new JPanel(new BorderLayout());
        cardVuelto.setBackground(new Color(254, 249, 231));
        cardVuelto.setBorder(BorderFactory.createCompoundBorder(
                new LineBorder(new Color(249, 231, 159), 1, true), new EmptyBorder(4, 8, 4, 8)));
        alinear(cardVuelto);

        lblVueltoValor = etiqueta("VUELTO: —", 15, Font.BOLD, new Color(125, 102, 8));
        lblVueltoValor.setName("lblCobroVuelto");
        lblVueltoValor.setToolTipText("Monto a devolver al cliente como cambio en efectivo");
        cardVuelto.add(lblVueltoValor, BorderLayout.CENTER);
        pnl.add(cardVuelto);

        pnl.add(Box.createVerticalGlue());
        return pnl;
    }

    private JPanel crearPanelClienteEdicion() {
        JPanel p = new JPanel(new GridLayout(2, 2, 6, 2));
        p.setOpaque(false);
        p.setBorder(new EmptyBorder(2, 0, 2, 0));

        p.add(etiqueta("C.I. / RIF (Enter busca):", 10, Font.PLAIN, COLOR_TEXTO));
        txtClienteDoc = new JTextField(pedido != null
                ? pedido.getClienteDocumento() : CLIENTE_DOC_DEFECTO);
        txtClienteDoc.setName("txtCobroClienteDoc");
        txtClienteDoc.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        txtClienteDoc.setToolTipText("Escriba C.I. o RIF y presione ENTER para buscar cliente");
        txtClienteDoc.addActionListener(e -> buscarClientePorDocumentoAsync());
        p.add(txtClienteDoc);

        p.add(etiqueta("Nombre:", 10, Font.PLAIN, COLOR_TEXTO));
        txtClienteNombre = new JTextField(pedido != null
                ? pedido.getClienteNombre() : CLIENTE_NOMBRE_DEFECTO);
        txtClienteNombre.setName("txtCobroClienteNombre");
        txtClienteNombre.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        txtClienteNombre.setToolTipText("Nombre o razón social para la factura fiscal (ENTER confirma)");
        txtClienteNombre.addActionListener(e -> confirmarEdicionClienteDesdeCampo());
        p.add(txtClienteNombre);

        return p;
    }

    private void alternarEdicionCliente() {
        boolean visible = !pnlClienteEdicion.isVisible();
        pnlClienteEdicion.setVisible(visible);
        btnCambiarCliente.setText(visible ? "Listo" : "Editar");
        if (visible) {
            txtClienteDoc.requestFocusInWindow();
            txtClienteDoc.selectAll();
        } else {
            String nom = textoOpcional(txtClienteNombre.getText(), CLIENTE_NOMBRE_DEFECTO);
            String doc = textoOpcional(txtClienteDoc.getText(), CLIENTE_DOC_DEFECTO);
            lblClienteResumen.setText("Cliente: " + nom + " (" + doc + ")");
        }
        revalidate();
        repaint();
    }

    private void restablecerClienteDefecto() {
        if (enProcesamiento) {
            return;
        }
        txtClienteNombre.setText(CLIENTE_NOMBRE_DEFECTO);
        txtClienteDoc.setText(CLIENTE_DOC_DEFECTO);
        lblClienteResumen.setText("Cliente: " + CLIENTE_NOMBRE_DEFECTO);
        if (pnlClienteEdicion.isVisible()) {
            pnlClienteEdicion.setVisible(false);
            btnCambiarCliente.setText("Editar");
        }
        estado("Cliente restablecido a " + CLIENTE_NOMBRE_DEFECTO + ".", Nivel.INFO);
        btnConfirmarCobro.requestFocusInWindow();
    }

    private void confirmarEdicionClienteDesdeCampo() {
        if (pnlClienteEdicion.isVisible()) {
            alternarEdicionCliente();
        }
        btnConfirmarCobro.requestFocusInWindow();
    }

    private void buscarClientePorDocumentoAsync() {
        String criterio = txtClienteDoc.getText() != null ? txtClienteDoc.getText().trim() : "";
        if (criterio.isEmpty() || CLIENTE_DOC_DEFECTO.equalsIgnoreCase(criterio)) {
            txtClienteNombre.requestFocusInWindow();
            txtClienteNombre.selectAll();
            return;
        }
        if (clienteRepositorio == null) {
            txtClienteNombre.requestFocusInWindow();
            txtClienteNombre.selectAll();
            return;
        }
        estado("Buscando cliente '" + criterio + "'...", Nivel.INFO);
        new SwingWorker<List<Modelo.Cliente>, Void>() {
            @Override
            protected List<Modelo.Cliente> doInBackground() {
                return clienteRepositorio.buscarClientes(criterio);
            }

            @Override
            protected void done() {
                try {
                    List<Modelo.Cliente> encontrados = get();
                    String normCriterio = criterio.replaceAll("[^A-Za-z0-9]", "").toUpperCase();
                    Modelo.Cliente match = null;
                    if (encontrados != null && !encontrados.isEmpty()) {
                        for (Modelo.Cliente c : encontrados) {
                            String d = c.getDocumento() != null ? c.getDocumento().replaceAll("[^A-Za-z0-9]", "").toUpperCase() : "";
                            if (d.equals(normCriterio)) {
                                match = c;
                                break;
                            }
                        }
                        if (match == null && encontrados.size() == 1) {
                            match = encontrados.get(0);
                        }
                    }
                    if (match != null) {
                        txtClienteDoc.setText(textoOpcional(match.getDocumento(), criterio));
                        txtClienteNombre.setText(textoOpcional(match.getNombre(), CLIENTE_NOMBRE_DEFECTO));
                        if (pnlClienteEdicion.isVisible()) {
                            alternarEdicionCliente();
                        }
                        estado("Cliente cargado: " + txtClienteNombre.getText(), Nivel.OK);
                        btnConfirmarCobro.requestFocusInWindow();
                    } else {
                        estado("Documento no registrado: ingrese nombre y pulse ENTER.", Nivel.INFO);
                        txtClienteNombre.requestFocusInWindow();
                        txtClienteNombre.selectAll();
                    }
                } catch (Exception ex) {
                    LOGGER.log(Level.FINE, "No se pudo consultar cliente rápido: " + ex.getMessage());
                    txtClienteNombre.requestFocusInWindow();
                    txtClienteNombre.selectAll();
                }
            }
        }.execute();
    }

    // ----------------------------------------------------------------- barra inferior

    private JPanel crearBarraInferior() {
        JPanel barra = new JPanel(new BorderLayout(8, 0));
        barra.setOpaque(false);

        // Izquierda: Pre-Factura, Menú Más y Ayuda (F1)
        btnPreFactura = new JButton("Pre-Factura (F8)");
        btnPreFactura.setName("btnCobroPreFactura");
        btnPreFactura.setFont(new Font("Segoe UI", Font.BOLD, 12));
        btnPreFactura.setPreferredSize(new Dimension(160, 42));
        btnPreFactura.setCursor(new Cursor(Cursor.HAND_CURSOR));
        Sistema.botonSolido(btnPreFactura, IconosSistema.AZUL_PRIMARIO, Color.WHITE);
        IconosSistema.aplicar(btnPreFactura, IconosSistema.Tipo.FACTURA, 18, Color.WHITE);
        btnPreFactura.setToolTipText("Imprimir comprobante preliminar / cuenta para el cliente sin cerrar la mesa (Atajo: F8)");
        btnPreFactura.addActionListener(e -> emitirPreFactura());

        btnMas = new JButton("Más");
        btnMas.setName("btnCobroMas");
        btnMas.setFont(new Font("Segoe UI", Font.BOLD, 12));
        btnMas.setPreferredSize(new Dimension(92, 42));
        IconosSistema.aplicarAdaptativo(btnMas, IconosSistema.Tipo.LISTA, 17);
        btnMas.setToolTipText("Opciones avanzadas: Previsualizar ticket o registrar Fuga / No pagó");
        menuMas = crearMenuMas();
        btnMas.addActionListener(e -> {
            if (!enProcesamiento) {
                menuMas.show(btnMas, 0, -menuMas.getPreferredSize().height);
            }
        });

        btnAyuda = new JButton("Ayuda (F1)");
        btnAyuda.setName("btnCobroAyuda");
        btnAyuda.setFont(new Font("Segoe UI", Font.BOLD, 12));
        btnAyuda.setPreferredSize(new Dimension(130, 42));
        IconosSistema.aplicarAdaptativo(btnAyuda, IconosSistema.Tipo.AYUDA, 18);
        btnAyuda.setCursor(new Cursor(Cursor.HAND_CURSOR));
        btnAyuda.setToolTipText("Guía interactiva con resumen de situaciones frecuentes de cobro (Atajo: F1)");
        btnAyuda.addActionListener(e -> mostrarGuiaAyudaCobro());

        JPanel izquierda = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        izquierda.setOpaque(false);
        izquierda.add(btnPreFactura);
        izquierda.add(btnMas);
        izquierda.add(btnAyuda);
        barra.add(izquierda, BorderLayout.WEST);

        progressBar = new JProgressBar();
        progressBar.setIndeterminate(true);
        progressBar.setVisible(false);
        progressBar.setPreferredSize(new Dimension(120, 20));
        JPanel centro = new JPanel(new FlowLayout(FlowLayout.CENTER, 6, 10));
        centro.setOpaque(false);
        centro.add(progressBar);
        barra.add(centro, BorderLayout.CENTER);

        JPanel derecha = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        derecha.setOpaque(false);

        btnCancelar = new JButton("Cancelar (ESC)");
        btnCancelar.setName("btnCancelarCobro");
        btnCancelar.setFont(new Font("Segoe UI", Font.BOLD, 12));
        btnCancelar.setPreferredSize(new Dimension(150, 42));
        btnCancelar.setCursor(new Cursor(Cursor.HAND_CURSOR));
        Sistema.botonSolido(btnCancelar, IconosSistema.ROJO_PELIGRO, Color.WHITE);
        IconosSistema.aplicar(btnCancelar, IconosSistema.Tipo.CERRAR, 18, Color.WHITE);
        btnCancelar.setToolTipText("Cancelar operación y regresar a la atención de mesas (Atajo: ESC)");
        btnCancelar.addActionListener(e -> cancelarYCerrar());
        derecha.add(btnCancelar);

        btnConfirmarCobro = new JButton("COBRAR (ENTER)");
        btnConfirmarCobro.setName("btnConfirmarCobro");
        btnConfirmarCobro.setFont(new Font("Segoe UI", Font.BOLD, 14));
        btnConfirmarCobro.setPreferredSize(new Dimension(185, 42));
        btnConfirmarCobro.setCursor(new Cursor(Cursor.HAND_CURSOR));
        btnConfirmarCobro.setToolTipText("Confirmar pagos, liberar mesa y emitir factura fiscal (Atajo: ENTER)");
        Sistema.botonSolido(btnConfirmarCobro, IconosSistema.VERDE_PRIMARIO, Color.WHITE);
        IconosSistema.aplicar(btnConfirmarCobro, IconosSistema.Tipo.CAJA, 20, Color.WHITE);
        btnConfirmarCobro.addActionListener(e -> ejecutarCobro());
        derecha.add(btnConfirmarCobro);

        barra.add(derecha, BorderLayout.EAST);
        return barra;
    }

    private JPopupMenu crearMenuMas() {
        JPopupMenu menu = new JPopupMenu();

        JMenuItem itVisor = new JMenuItem("👁 Previsualizar Ticket");
        itVisor.setName("itemCobroPrevisualizarTicket");
        itVisor.addActionListener(e -> previsualizarTicket());
        menu.add(itVisor);

        JMenuItem itDividirN = new JMenuItem("÷ Dividir saldo entre N...");
        itDividirN.setName("itemCobroDividirN");
        itDividirN.addActionListener(e -> solicitarDivisionEquitativaCobro());
        menu.add(itDividirN);

        JMenuItem itPreDiv = new JMenuItem("🧾 Pre-cuenta dividida ÷ N...");
        itPreDiv.setName("itemCobroPreFacturaDividida");
        itPreDiv.addActionListener(e -> solicitarPreFacturaDividida());
        menu.add(itPreDiv);

        menu.addSeparator();

        JMenuItem itFuga = new JMenuItem("🚪 No pagó (Fuga / Anular)");
        itFuga.setName("itemCobroNoPago");
        itFuga.setForeground(new Color(192, 57, 43));
        itFuga.addActionListener(e -> anularPorFuga());
        menu.add(itFuga);

        return menu;
    }

    // ----------------------------------------------------------------- atajos de teclado

    private void configurarAtajosTeclado() {
        JRootPane root = getRootPane();

        mapearAccion(root, KeyEvent.VK_ENTER, "cobrarEnter", this::ejecutarCobro);
        mapearAccion(root, KeyEvent.VK_ESCAPE, "cancelarEsc", this::cancelarYCerrar);
        mapearAccion(root, KeyEvent.VK_F8, "prefacturaF8", this::emitirPreFactura);
        mapearAccion(root, KeyEvent.VK_F10, "saldoMontoF10", () -> {
            if (esModoClasico()) prellenarSaldoEnCampo();
        });
        mapearAccion(root, KeyEvent.VK_F1, "ayudaCobroF1", this::mostrarGuiaAyudaCobro);

        // Atajo oculto Ctrl+F12: aplicar tasa secundaria USD <-> VES por única vez con clave de supervisor
        root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(
                KeyStroke.getKeyStroke(KeyEvent.VK_F12, java.awt.event.InputEvent.CTRL_DOWN_MASK),
                "tasaSecundariaCtrlF12");
        root.getActionMap().put("tasaSecundariaCtrlF12", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                if (!enProcesamiento) {
                    solicitarAplicacionTasaSecundaria();
                }
            }
        });

        for (Metodo m : Metodo.values()) {
            EstiloMetodo e = ESTILOS.get(m);
            mapearAccion(root, e.tecla(), "metodo" + m.name(), () -> despacharAtajoMetodo(m));
        }

        for (int i = 0; i < 4; i++) {
            final int idx = i;
            int tecla = KeyEvent.VK_1 + i;
            mapearAccion(root, tecla, "chip" + i, () -> {
                if (esModoClasico() && montosChip[idx] != null && !enProcesamiento) {
                    aplicarBilleteUsd(montosChip[idx]);
                }
            });
        }
    }

    private void despacharAtajoMetodo(Metodo m) {
        if (esModoMultimetodo() && panelMultimetodo != null) {
            panelMultimetodo.manejarAtajoMetodo(m);
        } else if (esModoGrillaDirecta() && panelGrillaDirecta != null) {
            panelGrillaDirecta.manejarAtajoMetodo(m);
        } else {
            aplicarDesdeMetodo(m);
        }
    }

    private void mapearAccion(JRootPane root, int keyCode, String nombre, Runnable accion) {
        KeyStroke stroke = KeyStroke.getKeyStroke(keyCode, 0);
        root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(stroke, nombre);
        root.getActionMap().put(nombre, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                if (accion != null && !enProcesamiento) {
                    Component focusOwner = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
                    if (keyCode == KeyEvent.VK_ENTER && (focusOwner instanceof JButton)) {
                        ((JButton) focusOwner).doClick();
                        return;
                    }
                    if (keyCode == KeyEvent.VK_ENTER && (focusOwner == txtClienteDoc || focusOwner == txtClienteNombre
                            || focusOwner == txtReferenciaPago)) {
                        return;
                    }
                    if (keyCode == KeyEvent.VK_ENTER && !esModoClasico() && (focusOwner instanceof JTextComponent)) {
                        return;
                    }
                    boolean atajoMetodoEnTexto = (keyCode >= KeyEvent.VK_F2 && keyCode <= KeyEvent.VK_F7)
                            || keyCode == KeyEvent.VK_F9;
                    if (focusOwner instanceof JTextComponent && keyCode != KeyEvent.VK_ENTER
                            && keyCode != KeyEvent.VK_ESCAPE && keyCode != KeyEvent.VK_F8
                            && keyCode != KeyEvent.VK_F1 && keyCode != KeyEvent.VK_F10 && !atajoMetodoEnTexto) {
                        return;
                    }
                    accion.run();
                }
            }
        });
    }

    // ================================================================= lógica de interacción

    private void establecerMonto(String valor, boolean autocompletado) {
        actualizandoMontoInterno = true;
        try {
            txtMonto.setText(valor == null ? "" : valor);
            montoAutocompletado = autocompletado && valor != null && !valor.isBlank();
        } finally {
            actualizandoMontoInterno = false;
        }
    }

    private BigDecimal cargarSaldoPendienteEnCampo(Metodo metodo) {
        BigDecimal sugerido = plan.montoSugeridoParaMetodo(metodo);
        if (sugerido.signum() > 0) {
            establecerMonto(sugerido.toPlainString(), true);
        } else {
            establecerMonto("", false);
        }
        return sugerido;
    }

    private boolean soloLineaAutomatica() {
        List<Linea> lineas = plan.lineas();
        return lineas.size() == 1 && lineas.get(0).automatica();
    }

    private void prellenarSaldoEnCampo() {
        if (enProcesamiento) {
            return;
        }
        BigDecimal sugerido = cargarSaldoPendienteEnCampo(metodoActivo);
        txtMonto.requestFocusInWindow();
        txtMonto.selectAll();
        if (sugerido.signum() > 0) {
            estado("Monto pre-rellenado para " + metodoActivo.nombreCorto() + ". Ajuste o pulse ENTER.", Nivel.INFO);
        } else if (metodoActivo.enUsd() && plan.saldoDisponible().bs().signum() > 0) {
            estado("El saldo restante (Bs " + plan.saldoDisponible().bs().toPlainString()
                    + ") es menor a $0.01; complételo en Bolívares.", Nivel.AVISO);
        } else {
            estado("Monto pre-rellenado para " + metodoActivo.nombreCorto() + ". Ajuste o pulse ENTER.", Nivel.INFO);
        }
    }

    private void aplicarBilleteUsd(BigDecimal monto) {
        metodoActivo = Metodo.EFECTIVO_USD;
        if (aplicarPago(Metodo.EFECTIVO_USD, monto)) {
            establecerMonto("", false);
        }
    }

    private boolean aplicarDesdeUi(Metodo m) {
        if (enProcesamiento) {
            return false;
        }
        metodoActivo = m;
        String texto = txtMonto.getText();
        BigDecimal montoIngresado = null;
        try {
            montoIngresado = PlanPagosCobro.parsearMonto(texto);
        } catch (NumberFormatException ex) {
            estado("Monto inválido: '" + texto + "'. Escriba un número positivo o borre para pagar el saldo.", Nivel.ERROR);
            txtMonto.requestFocusInWindow();
            txtMonto.selectAll();
            return false;
        }

        if (aplicarPago(m, montoIngresado)) {
            establecerMonto("", false);
            return true;
        }
        return false;
    }

    private void aplicarDesdeMetodo(Metodo m) {
        if (enProcesamiento) {
            return;
        }
        if (m == Metodo.CORTESIA) {
            metodoActivo = m;
            aplicarDesdeUi(m);
            return;
        }
        Metodo anterior = metodoActivo;
        metodoActivo = m;
        boolean textoVacio = txtMonto.getText().isBlank();
        if (textoVacio || (montoAutocompletado && anterior != m)) {
            BigDecimal sugerido = cargarSaldoPendienteEnCampo(m);
            refrescar();
            txtMonto.requestFocusInWindow();
            txtMonto.selectAll();
            if (plan.saldoDisponible().cubierto()) {
                estado("La cuenta ya está cubierta. Presione COBRAR o ENTER.", Nivel.AVISO);
            } else if (sugerido.signum() > 0) {
                String sim = m.enUsd() ? "$ " : "Bs ";
                estado(m.nombreCorto() + " seleccionado con saldo pendiente (" + sim + sugerido.toPlainString()
                        + "). Ajuste el monto o pulse ENTER / " + m.nombreCorto() + " para aplicar.", Nivel.INFO);
            } else if (!tasaValida && !m.enUsd()) {
                estado("No hay tasa de cambio válida. Solo se permite Efectivo $.", Nivel.ERROR);
            } else if (m.enUsd() && plan.saldoDisponible().bs().signum() > 0) {
                estado("El saldo restante (Bs " + plan.saldoDisponible().bs().toPlainString()
                        + ") es menor a $0.01; complételo en Bolívares.", Nivel.AVISO);
            } else {
                estado(m.nombreCorto() + " seleccionado. Ingrese monto y presione ENTER; F10 carga el saldo completo.", Nivel.INFO);
            }
            return;
        }
        aplicarDesdeUi(m);
    }

    private boolean aplicarPago(Metodo m, BigDecimal monto) {
        int cuotas = m == Metodo.CASHEA && spnCuotasCashea != null
                ? ((Number) spnCuotasCashea.getValue()).intValue() : 1;
        String referencia = txtReferenciaPago == null ? null : txtReferenciaPago.getText();
        return aplicarPago(m, monto, referencia, cuotas);
    }

    private boolean aplicarPago(Metodo m, BigDecimal monto, String referencia, int cuotas) {
        if (m == Metodo.CORTESIA) {
            aplicarCortesiaConPermiso();
            return true;
        }
        if (plan.motivoCortesia() != null) {
            int respuesta = JOptionPane.showConfirmDialog(this,
                    "La cortesía cubrirá todo el pedido. Si continúa, se reemplazará por el pago ingresado.\n"
                            + "¿Desea reemplazar la cortesía?",
                    "Confirmar reemplazo", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
            if (respuesta != JOptionPane.YES_OPTION) {
                return false;
            }
        }
        Resultado res = plan.aplicar(m, monto, referencia, cuotas);
        switch (res.estado()) {
            case SIN_TASA -> { estado("No hay tasa de cambio válida. Solo se permite Efectivo $.", Nivel.ERROR); return false; }
            case SIN_TOTAL -> { estado("El pedido no tiene un total positivo.", Nivel.ERROR); return false; }
            case YA_CUBIERTO -> { estado("La cuenta ya está cubierta. Presione COBRAR o ENTER.", Nivel.AVISO); return false; }
            case MONTO_EXCEDE_SALDO -> {
                estado("El monto supera el saldo; no se registró. Corrija el importe para conciliar el pago.", Nivel.ERROR);
                return false;
            }
            case SALDO_SOLO_EN_BS -> {
                estado("El saldo restante (Bs " + plan.saldoDisponible().bs().toPlainString()
                        + ") es menor a $0.01; complételo en Bolívares.", Nivel.AVISO);
                return false;
            }
            case APLICADO -> {
                estado(m.nombreCorto() + " aplicado. " + (plan.cubierto() ? "Listo para cobrar (ENTER)." : "Saldo restante visible."), Nivel.OK);
                if (txtReferenciaPago != null) txtReferenciaPago.setText("");
                refrescar();
                return true;
            }
        }
        return false;
    }

    private Servicio.AutorizadorSupervisor autorizadorSupervisorOpcional;
    private Servicio.AutorizacionSupervisorContexto supervisorCortesiaActivo;

    public void setAutorizadorSupervisor(Servicio.AutorizadorSupervisor autorizador) {
        this.autorizadorSupervisorOpcional = autorizador;
    }

    public void setProveedorTasaSecundaria(java.util.function.Supplier<BigDecimal> proveedor) {
        this.proveedorTasaSecundariaOpcional = proveedor;
    }

    private BigDecimal consultarTasaSecundariaDisponible() {
        if (proveedorTasaSecundariaOpcional != null) {
            return proveedorTasaSecundariaOpcional.get();
        }
        if (getOwner() instanceof Sistema s) {
            return s.consultarTasaSecundariaConfigurada();
        }
        return null;
    }

    /**
     * Atajo Ctrl+F12: solicita autorización de supervisor y aplica la tasa secundaria
     * configurada en BD por única vez a este cobro (mesas o pedido rápido).
     */
    void solicitarAplicacionTasaSecundaria() {
        if (enProcesamiento) return;
        if (tasaSecundariaActiva != null) {
            int r = JOptionPane.showConfirmDialog(this,
                    "La tasa secundaria (Bs " + tasaSecundariaActiva.toPlainString() + " / $) está activa en esta cuenta.\n"
                            + "¿Desea restaurar la tasa principal (Bs " + tasaPrincipalOriginal.toPlainString() + " / $)?",
                    "Restaurar tasa principal", JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
            if (r == JOptionPane.YES_OPTION) {
                aplicarTasaEnDialogo(tasaPrincipalOriginal, false, null);
            }
            return;
        }

        BigDecimal tasaSec;
        try {
            tasaSec = consultarTasaSecundariaDisponible();
        } catch (Exception ex) {
            estado("No se pudo consultar la tasa secundaria: " + ex.getMessage(), Nivel.ERROR);
            return;
        }
        if (tasaSec == null || tasaSec.signum() <= 0) {
            JOptionPane.showMessageDialog(this,
                    "No hay una tasa secundaria configurada.\n"
                            + "Configúrela primero desde la pestaña Configuración pulsando Alt+F12.",
                    "Tasa secundaria no configurada", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        BigDecimal tasaSecNorm = tasaSec.setScale(4, RoundingMode.HALF_UP);

        Servicio.AutorizadorSupervisor aut = resolverAutorizadorSupervisor();
        if (aut == null) {
            JOptionPane.showMessageDialog(this,
                    "Se requiere autorización de supervisor para aplicar la tasa secundaria.",
                    "Autorización requerida", JOptionPane.WARNING_MESSAGE);
            return;
        }

        var optSup = DialogoAutorizacionSupervisor.solicitar(
                this,
                PoliticaAcceso.Accion.APLICAR_TASA_SECUNDARIA,
                idPedido,
                "Aplicar tasa secundaria Bs " + tasaSecNorm.toPlainString()
                        + " / $ (por única vez) al pedido #" + idPedido,
                nombreUsuario,
                "Tasa secundaria puntual",
                aut);
        if (optSup.isEmpty()) {
            return;
        }
        aplicarTasaEnDialogo(tasaSecNorm, true, optSup.get());
    }

    /** Aplica (o restaura) la tasa de cambio en memoria solo para esta instancia de cobro. */
    void aplicarTasaEnDialogo(BigDecimal nuevaTasa, boolean esSecundaria,
            Servicio.AutorizacionSupervisorContexto supervisor) {
        BigDecimal tasaNorm = nuevaTasa.setScale(4, RoundingMode.HALF_UP);
        this.tasaCambio = tasaNorm;
        this.tasaSecundariaActiva = esSecundaria ? tasaNorm : null;
        this.supervisorTasaSecundaria = esSecundaria ? supervisor : null;
        if (esSecundaria) {
            this.supervisorCortesiaActivo = null;
        }

        if (!this.detalles.isEmpty()) {
            this.calculo = CalculoMonetarioPedido.calcularPedido(this.detalles, this.tasaCambio);
            this.totalUsd = this.calculo.totalUsd().setScale(2, RoundingMode.HALF_UP);
            this.totalBs = this.calculo.totalVes().setScale(2, RoundingMode.HALF_UP);
        } else {
            this.calculo = null;
            this.totalBs = this.totalUsd.multiply(this.tasaCambio).setScale(2, RoundingMode.HALF_UP);
        }

        this.plan = new PlanPagosCobro(this.totalUsd, this.totalBs, this.tasaCambio, true);
        this.plan.precargarEfectivoUsd();

        if (panelIzquierdoCards != null) {
            if (panelMultimetodo != null) panelIzquierdoCards.remove(panelMultimetodo);
            if (panelGrillaDirecta != null) panelIzquierdoCards.remove(panelGrillaDirecta);
            panelMultimetodo = new PanelCobroMultimetodo(totalUsd, totalBs, tasaCambio, true,
                    this::refrescar, this::ejecutarCobro, this::aplicarCortesiaConPermiso);
            panelIzquierdoCards.add(panelMultimetodo, CatalogoConfiguracionOperativa.MODO_COBRO_MULTIMETODO);
            panelGrillaDirecta = new PanelCobroGrillaDirecta(totalUsd, totalBs, tasaCambio, true,
                    this::refrescar, this::ejecutarCobro, this::aplicarCortesiaConPermiso);
            panelIzquierdoCards.add(panelGrillaDirecta, CatalogoConfiguracionOperativa.MODO_COBRO_GRILLA_DIRECTA);
            cardLayoutIzquierdo.show(panelIzquierdoCards, modoCobroActual);
            EscalaTexto.aplicar(panelIzquierdoCards);
        }

        if (lblTasaCabecera != null) {
            lblTasaCabecera.setText("Tasa: Bs " + tasaCambio.toPlainString() + " / $");
        }
        if (lblTotalUsd != null) {
            lblTotalUsd.setText("USD  $ " + totalUsd.toPlainString());
        }
        if (lblTotalBs != null) {
            lblTotalBs.setText("Equivalente:  Bs " + totalBs.toPlainString());
        }
        if (lblTestigoTasaSecundaria != null) {
            lblTestigoTasaSecundaria.setVisible(esSecundaria);
        }
        refrescar();
        revalidate();
        repaint();
        if (esSecundaria) {
            estado("● T2 activa (solo esta cuenta): Bs " + tasaCambio.toPlainString()
                    + " / $ · Total: $" + totalUsd.toPlainString() + " / Bs " + totalBs.toPlainString(), Nivel.AVISO);
        } else {
            estado("Tasa principal restaurada: Bs " + tasaCambio.toPlainString() + " / $", Nivel.INFO);
        }
    }

    public boolean isTasaSecundariaActiva() {
        return tasaSecundariaActiva != null && tasaSecundariaActiva.signum() > 0;
    }

    public BigDecimal getTasaCambioActiva() {
        return tasaCambio;
    }

    private Servicio.AutorizadorSupervisor resolverAutorizadorSupervisor() {
        if (autorizadorSupervisorOpcional != null) {
            return autorizadorSupervisorOpcional;
        }
        if (getOwner() instanceof Sistema s) {
            return s.getAutorizadorSupervisor();
        }
        return null;
    }

    private void aplicarCortesiaConPermiso() {
        String motivo;
        supervisorCortesiaActivo = null;
        if (politicaAcceso == null || !politicaAcceso.permite(PoliticaAcceso.Accion.APLICAR_CORTESIA)) {
            Servicio.AutorizadorSupervisor aut = resolverAutorizadorSupervisor();
            if (aut == null) {
                JOptionPane.showMessageDialog(this,
                        "Su usuario no tiene permisos para otorgar cortesías.",
                        "Acceso Denegado", JOptionPane.WARNING_MESSAGE);
                return;
            }
            var optSup = DialogoAutorizacionSupervisor.solicitar(
                    this, PoliticaAcceso.Accion.APLICAR_CORTESIA, idPedido,
                    "Aplicar cortesía al pedido #" + idPedido,
                    nombreUsuario, null, aut);
            if (optSup.isEmpty()) {
                return;
            }
            supervisorCortesiaActivo = optSup.get();
            motivo = supervisorCortesiaActivo.motivo();
        } else {
            motivo = JOptionPane.showInputDialog(this,
                    "Indique el motivo / autorización de la cortesía:",
                    "Cortesía de la Casa", JOptionPane.QUESTION_MESSAGE);
        }
        if (motivo == null || motivo.trim().isEmpty()) {
            return;
        }
        try {
            if (esModoMultimetodo() && panelMultimetodo != null) {
                panelMultimetodo.aplicarCortesia(motivo.trim());
            } else if (esModoGrillaDirecta() && panelGrillaDirecta != null) {
                panelGrillaDirecta.aplicarCortesia(motivo.trim());
            } else {
                plan.aplicarCortesia(motivo.trim());
            }
            estado("Cortesía de la casa aplicada por el total de la cuenta.", Nivel.OK);
            refrescar();
            ejecutarCobro();
        } catch (Exception ex) {
            estado(ex.getMessage(), Nivel.ERROR);
        }
    }

    private void quitarLinea(int indice) {
        if (enProcesamiento) {
            return;
        }
        if (esModoMultimetodo() && panelMultimetodo != null) {
            panelMultimetodo.quitarLinea(indice);
            return;
        }
        if (esModoGrillaDirecta() && panelGrillaDirecta != null) {
            panelGrillaDirecta.quitarLinea(indice);
            return;
        }
        Linea quitada = plan.quitar(indice);
        if (quitada != null) {
            if (montoAutocompletado) {
                cargarSaldoPendienteEnCampo(metodoActivo);
            }
            estado("Se quitó " + quitada.metodo().nombreCorto() + ". Saldo actualizado.", Nivel.INFO);
            refrescar();
        }
    }

    // ----------------------------------------------------------------- adaptador unificado de estado (A / B / C)

    private MotorCobroGrillaDirecta.EstadoCobro estadoPanelModerno() {
        if (esModoMultimetodo() && panelMultimetodo != null) {
            return panelMultimetodo.estadoActual();
        }
        if (esModoGrillaDirecta() && panelGrillaDirecta != null) {
            return panelGrillaDirecta.estadoActual();
        }
        return null;
    }

    private List<Linea> lineasActivas() {
        MotorCobroGrillaDirecta.EstadoCobro est = estadoPanelModerno();
        return est != null ? est.lineas() : plan.lineas();
    }

    private String motivoCortesiaActivo() {
        MotorCobroGrillaDirecta.EstadoCobro est = estadoPanelModerno();
        return est != null ? est.motivoCortesia() : plan.motivoCortesia();
    }

    private Saldo saldoActivo() {
        MotorCobroGrillaDirecta.EstadoCobro est = estadoPanelModerno();
        if (est != null) {
            return new Saldo(est.pendienteUsd(), est.pendienteBs(), est.cubierto());
        }
        return plan.saldo();
    }

    private BigDecimal vueltoUsdActivo() {
        MotorCobroGrillaDirecta.EstadoCobro est = estadoPanelModerno();
        return est != null ? est.vueltoUsd() : plan.vueltoUsd();
    }

    private BigDecimal vueltoBsActivo() {
        MotorCobroGrillaDirecta.EstadoCobro est = estadoPanelModerno();
        return est != null ? est.vueltoBs() : plan.vueltoBs();
    }

    private boolean hayPagosManualesActivo() {
        if (esModoMultimetodo() && panelMultimetodo != null) {
            return panelMultimetodo.hayPagosManuales();
        }
        if (esModoGrillaDirecta() && panelGrillaDirecta != null) {
            return panelGrillaDirecta.hayPagosManuales();
        }
        return plan.lineas().stream()
                .anyMatch(linea -> !linea.automatica() && linea.aplicado().signum() > 0);
    }

    // ================================================================= ejecución del cobro

    private void ejecutarCobro() {
        if (enProcesamiento) {
            return;
        }
        if (!centinelaVigente) {
            estado("Se perdió el bloqueo de este pedido. Cierre y vuelva a abrir el cobro.", Nivel.ERROR);
            return;
        }
        if (totalUsd.signum() <= 0) {
            estado("No se puede cobrar un pedido sin total positivo.", Nivel.ERROR);
            return;
        }
        if (esModoClasico()) {
            if (montoAutocompletado && !txtMonto.getText().isBlank() && metodoActivo != Metodo.CORTESIA
                    && (!plan.cubierto() || soloLineaAutomatica())) {
                if (!aplicarDesdeUi(metodoActivo)) {
                    return;
                }
            } else if (soloLineaAutomatica() && !txtMonto.getText().isBlank()) {
                estado("Pulse ENTER en Monto para aplicar el importe ingresado antes de cobrar.", Nivel.AVISO);
                txtMonto.requestFocusInWindow();
                return;
            }
            if (!plan.cubierto()) {
                estado("Aún queda saldo pendiente. Elija un método de pago.", Nivel.AVISO);
                return;
            }
        } else {
            MotorCobroGrillaDirecta.EstadoCobro est = estadoPanelModerno();
            if (est == null || !est.valido()) {
                estado(est != null && est.errorValidacion() != null
                        ? est.errorValidacion() : "Revise los montos ingresados antes de cobrar.", Nivel.ERROR);
                return;
            }
            if (!est.puedeCobrar()) {
                estado("Aún queda saldo pendiente. Complete los montos o pulse '= Resto'.", Nivel.AVISO);
                return;
            }
        }

        List<Linea> lineas = lineasActivas();
        List<PagoPedido> pagos = lineas.stream().map(this::aPagoPedido).toList();
        String metodoFinal = lineas.size() == 1 ? lineas.get(0).metodo().codigo() : "MIXTO";

        String cliNom = textoOpcional(txtClienteNombre.getText(), CLIENTE_NOMBRE_DEFECTO);
        String cliDoc = textoOpcional(txtClienteDoc.getText(), CLIENTE_DOC_DEFECTO);

        if (controlador.soportaCobroFiscalRemoto()) {
            ejecutarCobroFiscalRemoto(lineas, cliNom, cliDoc);
            return;
        }

        setProcesando(true);
        String motivoCort = motivoCortesiaActivo();
        BigDecimal tasaSecFinal = tasaSecundariaActiva;
        Servicio.AutorizacionSupervisorContexto supFinal = (tasaSecFinal != null && supervisorTasaSecundaria != null)
                ? supervisorTasaSecundaria : supervisorCortesiaActivo;
        new FinalizarPedidoSwingWorker(controlador, idPedido, cliNom, cliDoc, metodoFinal, pagos,
                (motivoCort != null && !motivoCort.isBlank()) ? motivoCort : null,
                tasaSecFinal, supFinal,
                resultado -> {
                    setProcesando(false);
                    if (resultado.finalizado()) {
                        liberarCentinela();
                        if (callbackFinalizado != null) {
                            callbackFinalizado.accept(true);
                        }
                        dispose();
                    } else {
                        JOptionPane.showMessageDialog(this,
                                "No se pudo finalizar el pedido en base de datos.",
                                "Error al Cobrar", JOptionPane.ERROR_MESSAGE);
                    }
                },
                (error, finalizado) -> {
                    setProcesando(false);
                    if (Boolean.TRUE.equals(finalizado)) {
                        // Transacción confirmada en BD exitosamente, fallo menor posterior (ej. ticket/impresora)
                        liberarCentinela();
                        if (callbackFinalizado != null) {
                            callbackFinalizado.accept(true);
                        }
                        dispose();
                        JOptionPane.showMessageDialog(null,
                                "Cobro guardado exitosamente en base de datos.\n"
                                + "Aviso secundario de ticket / visor: " + error.getMessage(),
                                "Cobro Registrado", JOptionPane.INFORMATION_MESSAGE);
                    } else {
                        String msg = error instanceof ErrorAplicacionException
                                ? error.getMessage() : "Error inesperado al cobrar: " + error.getMessage();
                        JOptionPane.showMessageDialog(this, msg, "Fallo de Cobro", JOptionPane.ERROR_MESSAGE);
                    }
                }).execute();
    }

    private void ejecutarCobroFiscalRemoto(List<Linea> lineas, String clienteNombre, String clienteDocumento) {
        setProcesando(true);
        new SwingWorker<ResultadoCobroSwing, Void>() {
            @Override protected ResultadoCobroSwing doInBackground() {
                var configuracion = controlador.consultarConfiguracionOperativaRemota();
                BigDecimal alicuota = new BigDecimal(configuracion.valores().getOrDefault("fiscal_alicuota_igtf", "0"));
                List<com.restaurante.shared.dto.PagoCobroDto> pagos = lineas.stream().map(linea -> {
                    Metodo metodo = linea.metodo();
                    BigDecimal igtf = metodo == Metodo.EFECTIVO_USD
                            ? linea.aplicado().multiply(alicuota).divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP)
                            : BigDecimal.ZERO.setScale(2);
                    BigDecimal recibido = linea.recibido().add(igtf).setScale(2, RoundingMode.UNNECESSARY);
                    return new com.restaurante.shared.dto.PagoCobroDto(metodo.codigo(), metodo.moneda(),
                            recibido, linea.aplicado(), linea.vuelto(), linea.referencia(), linea.cuotas());
                }).toList();
                var solicitud = new com.restaurante.shared.dto.SolicitudCobroDto(pedido.getVersionPrecio(),
                        clienteNombre, clienteDocumento, pagos, motivoCortesiaActivo(), tasaSecundariaActiva);
                String huella = solicitud.toString();
                String clave = clavesIdempotencia.clavePara("cobro:" + idPedido, huella);
                Servicio.AutorizacionSupervisorContexto supRemoto = (tasaSecundariaActiva != null && supervisorTasaSecundaria != null)
                        ? supervisorTasaSecundaria : supervisorCortesiaActivo;
                var resultado = supRemoto != null && supRemoto.tieneSupervisor()
                        ? controlador.cobrarFiscalRemoto(idPedido, clave, solicitud, supRemoto)
                        : controlador.cobrarFiscalRemoto(idPedido, clave, solicitud);
                clavesIdempotencia.olvidar("cobro:" + idPedido, huella);
                try {
                    Modelo.Config empresa = configEmpresa != null ? configEmpresa : new Modelo.Config();
                    java.nio.file.Path pdf = Servicio.GeneradorPdfDocumentoFiscal.generarFactura(
                            resultado.factura(), empresa, Servicio.GeneradorPdfPedido.resolverDirectorioFacturasPorDefecto());
                    var salida = Servicio.ServicioImpresionTicket.procesarSalidaResultado(pdf,
                            empresa.getModoSalidaTickets(), empresa.getImpresoraTickets());
                    return new ResultadoCobroSwing(resultado, salida, null);
                } catch (Exception ex) {
                    LOGGER.log(Level.WARNING, "El cobro quedó registrado, pero no se pudo imprimir su factura local.", ex);
                    return new ResultadoCobroSwing(resultado,
                            Servicio.ResultadoSalidaTicket.fallo("Impresión fiscal local", ex.getMessage()), ex.getMessage());
                }
            }

            @Override protected void done() {
                try {
                    var salida = get();
                    setProcesando(false);
                    liberarCentinela();
                    if (callbackFinalizado != null) callbackFinalizado.accept(true);
                    dispose();
                    var factura = salida.cobro().factura();
                    JOptionPane.showMessageDialog(getOwner(),
                            "Factura " + factura.numeroFactura() + " registrada.\n"
                                    + "Total fiscal: Bs " + factura.totalBs().toPlainString() + "\n"
                                    + "IGTF: Bs " + factura.igtfBs().toPlainString() + "\n"
                                    + (salida.salidaTicket().esExito() ? "Comprobante enviado a salida local."
                                            : "La venta quedó registrada; falló la impresión local: " + salida.errorImpresion()),
                            "Cobro confirmado", JOptionPane.INFORMATION_MESSAGE);
                } catch (Exception ex) {
                    setProcesando(false);
                    Throwable causa = ex instanceof java.util.concurrent.ExecutionException && ex.getCause() != null
                            ? ex.getCause() : ex;
                    JOptionPane.showMessageDialog(DialogoCobroPedido.this, causa.getMessage(),
                            "Fallo de Cobro", JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    private PagoPedido aPagoPedido(Linea l) {
        Metodo m = l.metodo();
        if (m.esEfectivo()) {
            return new PagoPedido(m.codigo(), m.moneda(), l.aplicado(), l.recibido(), l.aplicado(), l.vuelto(),
                    l.referencia(), l.cuotas());
        }
        return new PagoPedido(m.codigo(), m.moneda(), l.aplicado(), l.recibido(), l.aplicado(), l.vuelto(),
                l.referencia(), l.cuotas());
    }

    private void anularPorFuga() {
        if (enProcesamiento) {
            return;
        }
        String motivo = JOptionPane.showInputDialog(this,
                "Indique el motivo / detalle del no-pago para el pedido #" + idPedido + ":\n"
                        + "La mesa se liberará inmediatamente sin generar faltantes falsos en caja.",
                "Anular por Fuga / No Pagó", JOptionPane.WARNING_MESSAGE);
        if (motivo == null || motivo.trim().isEmpty()) {
            return;
        }

        String motivoFinal = motivo.trim();
        Servicio.AutorizacionSupervisorContexto ctxSup = null;
        if (politicaAcceso == null || !politicaAcceso.permite(PoliticaAcceso.Accion.CANCELAR_CUENTA_PENDIENTE)) {
            Servicio.AutorizadorSupervisor aut = resolverAutorizadorSupervisor();
            if (aut != null) {
                var optSup = DialogoAutorizacionSupervisor.solicitar(
                        this, PoliticaAcceso.Accion.CANCELAR_CUENTA_PENDIENTE, idPedido,
                        "Anular por Fuga / No Pagó — Pedido #" + idPedido,
                        nombreUsuario, motivoFinal, aut);
                if (optSup.isEmpty()) return;
                ctxSup = optSup.get();
            }
        }
        final Servicio.AutorizacionSupervisorContexto supervisorFinal = ctxSup;
        setProcesando(true);
        new SwingWorker<Boolean, Void>() {
            @Override protected Boolean doInBackground() {
                return supervisorFinal != null && supervisorFinal.tieneSupervisor()
                        ? controlador.anularPedido(idPedido, motivoFinal, nombreUsuario, supervisorFinal)
                        : controlador.anularPedido(idPedido, motivoFinal, nombreUsuario);
            }

            @Override protected void done() {
                setProcesando(false);
                try {
                    if (!get()) {
                        JOptionPane.showMessageDialog(DialogoCobroPedido.this,
                                "No se pudo anular el pedido en base de datos.", "Error", JOptionPane.ERROR_MESSAGE);
                        return;
                    }
                    liberarCentinela();
                    if (callbackFinalizado != null) callbackFinalizado.accept(false);
                    dispose();
                    JOptionPane.showMessageDialog(getOwner(),
                            "Pedido #" + idPedido + " anulado por fuga. No se emitió factura ni se registró un pago.",
                            "Anulación por fuga", JOptionPane.INFORMATION_MESSAGE);
                } catch (Exception ex) {
                    JOptionPane.showMessageDialog(DialogoCobroPedido.this,
                            "Error al anular por fuga: " + ex.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    private void emitirPreFactura() {
        emitirPreFactura(0);
    }

    private void emitirPreFactura(int dividirEntrePersonas) {
        if (enProcesamiento) {
            return;
        }
        setProcesando(true);
        new SwingWorker<Boolean, Void>() {
            @Override protected Boolean doInBackground() {
                if (dividirEntrePersonas >= 2) {
                    return controlador.emitirPreFactura(idPedido, java.util.List.of(), null, dividirEntrePersonas);
                }
                return controlador.emitirPreFactura(idPedido);
            }
            @Override protected void done() {
                setProcesando(false);
                try {
                    if (get()) {
                        JOptionPane.showMessageDialog(DialogoCobroPedido.this,
                                "Pre-factura emitida exitosamente.", "Pre-Factura", JOptionPane.INFORMATION_MESSAGE);
                    } else {
                        estado("No se pudo emitir la pre-factura del pedido.", Nivel.ERROR);
                    }
                } catch (Exception ex) {
                    estado("Error al emitir pre-factura: " + ex.getMessage(), Nivel.ERROR);
                }
            }
        }.execute();
    }

    /**
     * Aplica la cuota equitativa {@code ÷ personas} sobre el saldo restante actual en cualquier modo de cobro (A/B/C),
     * sin pre-hornear IGTF y manteniendo una única factura fiscal.
     */
    public com.restaurante.shared.finanzas.CalculadoraDivisionEquitativa.ResultadoDivision
            aplicarDivisionEquitativa(int personas) {
        if (esModoMultimetodo() && panelMultimetodo != null) {
            var res = panelMultimetodo.aplicarCuotaDivisionEquitativa(personas);
            estado("Cuota ÷ " + res.personas() + ": $" + res.cuotaUsd().toPlainString()
                    + " (Bs " + res.cuotaBs().toPlainString() + ") c/u · sin IGTF", Nivel.INFO);
            return res;
        }
        Saldo s = plan.saldoDisponible();
        var res = com.restaurante.shared.finanzas.CalculadoraDivisionEquitativa.calcular(s.usd(), s.bs(), personas);
        BigDecimal cuota = metodoActivo.enUsd() ? res.cuotaUsd() : res.cuotaBs();
        establecerMonto(cuota.toPlainString(), true);
        txtMonto.requestFocusInWindow();
        txtMonto.selectAll();
        estado("Cuota ÷ " + res.personas() + ": $" + res.cuotaUsd().toPlainString()
                + " (Bs " + res.cuotaBs().toPlainString() + ") c/u"
                + (res.tieneResiduoUsd() ? " · últ. $" + res.ultimaCuotaUsd().toPlainString() : "")
                + " · sin IGTF", Nivel.INFO);
        return res;
    }

    private void solicitarDivisionEquitativaCobro() {
        if (enProcesamiento) return;
        Object raw = JOptionPane.showInputDialog(this,
                "¿Entre cuántas personas dividir el saldo restante (2 a 50)?",
                "Dividir saldo ÷ N",
                JOptionPane.PLAIN_MESSAGE, null, null, "2");
        if (raw == null) return;
        try {
            int n = Integer.parseInt(raw.toString().trim());
            aplicarDivisionEquitativa(n);
        } catch (NumberFormatException ex) {
            estado("Ingrese un número entero entre 2 y 50 personas.", Nivel.AVISO);
        } catch (com.restaurante.shared.error.ExcepcionApi ex) {
            estado(ex.getMessage(), Nivel.AVISO);
        }
    }

    private void solicitarPreFacturaDividida() {
        if (enProcesamiento) return;
        Object raw = JOptionPane.showInputDialog(this,
                "¿Entre cuántas personas dividir la pre-cuenta referencial (2 a 50)?",
                "Pre-cuenta dividida ÷ N",
                JOptionPane.PLAIN_MESSAGE, null, null, "2");
        if (raw == null) return;
        try {
            int n = Integer.parseInt(raw.toString().trim());
            if (n < com.restaurante.shared.finanzas.CalculadoraDivisionEquitativa.MIN_PERSONAS
                    || n > com.restaurante.shared.finanzas.CalculadoraDivisionEquitativa.MAX_PERSONAS) {
                throw new NumberFormatException();
            }
            emitirPreFactura(n);
        } catch (NumberFormatException ex) {
            estado("Ingrese un número entero entre 2 y 50 personas.", Nivel.AVISO);
        }
    }

    private void previsualizarTicket() {
        if (enProcesamiento) {
            return;
        }
        setProcesando(true);
        new SwingWorker<Void, Void>() {
            @Override protected Void doInBackground() {
                controlador.previsualizarPdfPedido(idPedido);
                return null;
            }
            @Override protected void done() {
                setProcesando(false);
                try {
                    get();
                } catch (Exception ex) {
                    Throwable causa = ex instanceof java.util.concurrent.ExecutionException && ex.getCause() != null
                            ? ex.getCause() : ex;
                    JOptionPane.showMessageDialog(DialogoCobroPedido.this,
                            "Error al previsualizar ticket: " + causa.getMessage(), "Visor", JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    private void cancelarYCerrar() {
        if (enProcesamiento) return;
        if (hayPagosManualesActivo()) {
            int respuesta = JOptionPane.showConfirmDialog(this,
                    "Hay pagos cargados. Si cancela, se descartarán y deberá volver a ingresarlos.\n¿Desea cerrar el cobro?",
                    "Cancelar cobro", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
            if (respuesta != JOptionPane.YES_OPTION) return;
        }
        liberarCentinela();
        if (callbackFinalizado != null) {
            callbackFinalizado.accept(false);
        }
        dispose();
    }

    private void liberarCentinela() {
        if (timerRenovacionCentinela != null) {
            timerRenovacionCentinela.stop();
        }
        try {
            if (gestorBloqueo != null && idPedido > 0) {
                gestorBloqueo.liberar(idPedido, idUsuario);
            }
        } catch (Exception ex) {
            LOGGER.log(Level.FINE, "Error liberando centinela de pedido #" + idPedido + ": " + ex.getMessage());
        }
    }

    private void renovarCentinelaAsync() {
        if (renovacionEnCurso || !isDisplayable()) return;
        renovacionEnCurso = true;
        new SwingWorker<Boolean, Void>() {
            @Override
            protected Boolean doInBackground() {
                return gestorBloqueo != null && gestorBloqueo.renovar(idPedido, idUsuario);
            }

            @Override
            protected void done() {
                renovacionEnCurso = false;
                if (!isDisplayable()) return;
                boolean renovado;
                try {
                    renovado = get();
                } catch (Exception ex) {
                    renovado = false;
                }
                if (!renovado) {
                    centinelaVigente = false;
                    if (timerRenovacionCentinela != null) timerRenovacionCentinela.stop();
                    refrescar();
                    estado("Se perdió el bloqueo de este pedido. Cierre y vuelva a abrir el cobro.", Nivel.ERROR);
                }
            }
        }.execute();
    }

    // ================================================================= refresco de la vista

    private void setProcesando(boolean valor) {
        enProcesamiento = valor;
        progressBar.setVisible(valor);
        txtMonto.setEnabled(!valor);
        btnCambiarCliente.setEnabled(!valor);
        txtClienteNombre.setEnabled(!valor);
        txtClienteDoc.setEnabled(!valor);
        if (panelMultimetodo != null) {
            panelMultimetodo.setHabilitado(!valor);
        }
        if (panelGrillaDirecta != null) {
            panelGrillaDirecta.setHabilitado(!valor);
        }
        if (btnModoCobroA != null) btnModoCobroA.setEnabled(!valor);
        if (btnModoCobroB != null) btnModoCobroB.setEnabled(!valor);
        if (btnModoCobroC != null) btnModoCobroC.setEnabled(!valor);
        refrescar();
    }

    private void refrescar() {
        MotorCobroGrillaDirecta.EstadoCobro estadoModerno = estadoPanelModerno();
        Saldo saldo = saldoActivo();
        boolean validoModerno = estadoModerno == null || estadoModerno.valido();
        boolean cubierto = saldo.cubierto() && validoModerno;
        boolean libre = !enProcesamiento;
        if (txtReferenciaPago != null) {
            boolean medioElectronico = metodoActivo == Metodo.TARJETA || metodoActivo == Metodo.PAGO_MOVIL
                    || metodoActivo == Metodo.TRANSFERENCIA || metodoActivo == Metodo.CASHEA;
            txtReferenciaPago.setEnabled(libre && medioElectronico);
        }
        if (spnCuotasCashea != null) {
            spnCuotasCashea.setEnabled(libre && metodoActivo == Metodo.CASHEA);
        }

        Color colorSaldo = !validoModerno ? Nivel.ERROR.color : (cubierto ? Nivel.OK.color : Nivel.AVISO.color);
        cardSaldo.setBackground(!validoModerno ? new Color(253, 237, 236)
                : (cubierto ? new Color(234, 250, 234) : new Color(253, 243, 227)));
        cardSaldo.setBorder(BorderFactory.createCompoundBorder(
                new LineBorder(colorSaldo, 2, true), new EmptyBorder(4, 10, 4, 10)));
        lblSaldo.setForeground(colorSaldo);
        if (!validoModerno) {
            lblSaldo.setText("REVISE MONTOS  ⚠");
            if (estadoModerno.errorValidacion() != null) {
                estado(estadoModerno.errorValidacion(), Nivel.ERROR);
            }
        } else {
            lblSaldo.setText(cubierto ? "SALDO CUBIERTO  ✔" : "SALDO:  " + textoSaldo(saldo));
            if (estadoModerno != null && lblEstado != null && lblEstado.getForeground().equals(Nivel.ERROR.color)) {
                estado(cubierto ? "Saldo cubierto. Pulse COBRAR o ENTER para facturar."
                        : mensajeInicialSegunModo(), cubierto ? Nivel.OK : Nivel.INFO);
            }
        }

        reconstruirLineas();
        refrescarIgtfEstimado();

        BigDecimal vUsd = vueltoUsdActivo();
        BigDecimal vBs = vueltoBsActivo();
        boolean hayVuelto = vUsd.signum() > 0 || vBs.signum() > 0;
        StringBuilder v = new StringBuilder("VUELTO: ");
        if (!hayVuelto) {
            v.append('—');
            cardVuelto.setBackground(new Color(254, 249, 231));
            cardVuelto.setBorder(BorderFactory.createCompoundBorder(
                    new LineBorder(new Color(249, 231, 159), 1, true), new EmptyBorder(4, 8, 4, 8)));
            lblVueltoValor.setForeground(new Color(125, 102, 8));
        } else {
            if (vUsd.signum() > 0) {
                v.append("$ ").append(vUsd.toPlainString());
                if (tasaValida) {
                    v.append("  (≈ Bs ").append(vUsd.multiply(tasaCambio).setScale(2, RoundingMode.HALF_UP).toPlainString()).append(')');
                }
            }
            if (vBs.signum() > 0) {
                v.append(vUsd.signum() > 0 ? "  +  " : "").append("Bs ").append(vBs.toPlainString());
            }
            cardVuelto.setBackground(new Color(220, 252, 231));
            cardVuelto.setBorder(BorderFactory.createCompoundBorder(
                    new LineBorder(new Color(22, 163, 74), 2, true), new EmptyBorder(4, 8, 4, 8)));
            lblVueltoValor.setForeground(new Color(20, 83, 45));
        }
        lblVueltoValor.setText(v.toString());

        for (Map.Entry<Metodo, JButton> en : botonesMetodo.entrySet()) {
            Metodo m = en.getKey();
            JButton b = en.getValue();
            boolean disponible = tasaValida || m == Metodo.EFECTIVO_USD;
            b.setEnabled(libre && disponible);
            boolean activo = m == metodoActivo;
            if (b instanceof BotonMetodoPago tile) {
                tile.setMetodoActivo(activo);
            } else {
                b.setBorder(activo ? BORDE_ACTIVO : bordesOriginales.get(m));
                b.setBorderPainted(activo || Boolean.TRUE.equals(bordesPintados.get(m)));
            }
        }

        List<BigDecimal> sugeridos = libre ? plan.sugerirBilletesUsd() : List.of();
        for (int i = 0; i < chipsSugeridos.length; i++) {
            if (i < sugeridos.size()) {
                montosChip[i] = sugeridos.get(i);
                chipsSugeridos[i].setText("$ " + sugeridos.get(i).toBigInteger());
                chipsSugeridos[i].setToolTipText("Pagar con billete de $" + sugeridos.get(i).toBigInteger() + " (Atajo: tecla " + (i + 1) + ")");
                chipsSugeridos[i].setEnabled(true);
            } else {
                montosChip[i] = null;
                chipsSugeridos[i].setText("—");
                chipsSugeridos[i].setToolTipText(null);
                chipsSugeridos[i].setEnabled(false);
            }
        }
        boolean puedeAbonarUsd = libre && !plan.saldoDisponible().cubierto()
                && plan.saldoDisponible().usd().signum() > 0;
        btnChipExactoUsd.setEnabled(puedeAbonarUsd);
        for (JButton bFijo : botonesBilleteFijo) {
            if (bFijo != null) {
                bFijo.setEnabled(puedeAbonarUsd);
            }
        }
        if (btnPrellenarSaldo != null) {
            btnPrellenarSaldo.setEnabled(libre && !plan.saldoDisponible().cubierto());
        }
        if (btnClienteDefecto != null) {
            btnClienteDefecto.setEnabled(libre);
        }

        // En modo clásico mantener COBRAR habilitado con saldo pendiente (avisa al pulsar).
        // En pantallas B y C bloquear COBRAR ante error de sobrepago no-efectivo o saldo incompleto.
        if (estadoModerno != null) {
            btnConfirmarCobro.setEnabled(libre && centinelaVigente && totalUsd.signum() > 0 && estadoModerno.puedeCobrar());
        } else {
            btnConfirmarCobro.setEnabled(libre && centinelaVigente && totalUsd.signum() > 0);
        }
        btnCancelar.setEnabled(libre);
        btnPreFactura.setEnabled(libre);
        btnMas.setEnabled(libre);
        if (btnAyuda != null) {
            btnAyuda.setEnabled(libre);
        }
    }

    private void aplicarEscalaTexto() {
        if (getContentPane() == null) {
            return;
        }
        if (controlEscala != null) {
            controlEscala.actualizar();
        }
        EscalaTexto.aplicar(getContentPane());
        aplicarDimensionesEscala();
        if (panelMultimetodo != null) {
            panelMultimetodo.aplicarEscalaTexto();
        }
        if (panelGrillaDirecta != null) {
            panelGrillaDirecta.aplicarEscalaTexto();
        }
        Dimension pantalla = Toolkit.getDefaultToolkit().getScreenSize();
        int ancho = Math.min(EscalaTexto.tamano(1180), pantalla.width - 16);
        int alto = Math.min(EscalaTexto.tamano(700), pantalla.height - 16);
        setMinimumSize(new Dimension(
                Math.min(EscalaTexto.tamano(1024), Math.max(360, pantalla.width - 16)),
                Math.min(EscalaTexto.tamano(672), Math.max(360, pantalla.height - 16))));
        setSize(ancho, alto);
        reconstruirLineas();
        validate();
        repaint();
    }

    private void aplicarDimensionesEscala() {
        if (panelMetodos != null) {
            panelMetodos.setMaximumSize(new Dimension(Short.MAX_VALUE, EscalaTexto.tamano(180)));
            panelMetodos.setPreferredSize(new Dimension(900, EscalaTexto.tamano(180)));
        }
        if (gridMetodos != null) {
            gridMetodos.setMaximumSize(new Dimension(Short.MAX_VALUE, EscalaTexto.tamano(164)));
            gridMetodos.setPreferredSize(new Dimension(900, EscalaTexto.tamano(164)));
        }
        for (JButton b : botonesMetodo.values()) {
            b.setPreferredSize(new Dimension(200, EscalaTexto.tamano(78)));
        }
        if (txtMonto != null) {
            txtMonto.setMaximumSize(new Dimension(Short.MAX_VALUE, EscalaTexto.tamano(36)));
            txtMonto.setPreferredSize(new Dimension(300, EscalaTexto.tamano(36)));
        }
        escalarAlturaMaxima(datosPagoPanel, 42);
        if (spnCuotasCashea != null) {
            spnCuotasCashea.setPreferredSize(new Dimension(EscalaTexto.tamano(64), EscalaTexto.tamano(32)));
        }
        escalarAlturaMaxima(chipsPanel, 38, 400);
        escalarAlturaMaxima(filaFijosPanel, 34, 400);
        escalarAlturaMaxima(panelCliente, 30);
        escalarAlturaMaxima(pnlClienteEdicion, 48);
        escalarAlturaMaxima(cardTotal, 108);
        escalarAlturaMaxima(cardSaldo, 42);
        escalarAlturaMaxima(cardVuelto, 42);
        if (scrollLineas != null) {
            scrollLineas.setMinimumSize(new Dimension(380, EscalaTexto.tamano(118)));
            scrollLineas.setMaximumSize(new Dimension(Short.MAX_VALUE, EscalaTexto.tamano(224)));
            scrollLineas.setPreferredSize(new Dimension(380, EscalaTexto.tamano(124)));
        }
        escalarBoton(btnPreFactura, 160, 42);
        escalarBoton(btnMas, 92, 42);
        escalarBoton(btnAyuda, 130, 42);
        escalarBoton(btnCancelar, 150, 42);
        escalarBoton(btnConfirmarCobro, 185, 42);
    }

    private static void escalarAlturaMaxima(JComponent componente, int alturaBase) {
        if (componente != null) {
            componente.setMaximumSize(new Dimension(Short.MAX_VALUE, EscalaTexto.tamano(alturaBase)));
        }
    }

    private static void escalarAlturaMaxima(JComponent componente, int alturaBase, int anchoBase) {
        if (componente != null) {
            componente.setMaximumSize(new Dimension(Short.MAX_VALUE, EscalaTexto.tamano(alturaBase)));
            componente.setPreferredSize(new Dimension(EscalaTexto.tamano(anchoBase), EscalaTexto.tamano(alturaBase)));
        }
    }

    private static void escalarBoton(JButton boton, int anchoBase, int altoBase) {
        if (boton != null) {
            boton.setPreferredSize(null);
            Dimension nat = boton.getPreferredSize();
            int w = Math.max(EscalaTexto.tamano(anchoBase), (nat != null ? nat.width : anchoBase) + 8);
            int h = Math.max(EscalaTexto.tamano(altoBase), nat != null ? nat.height : altoBase);
            boton.setPreferredSize(new Dimension(w, h));
        }
    }

    @Override
    public void dispose() {
        EscalaTexto.removeListener(escalaListener);
        super.dispose();
    }

    private void cargarAlicuotaIgtfAsync() {
        new SwingWorker<BigDecimal, Void>() {
            @Override
            protected BigDecimal doInBackground() {
                if (proveedorAlicuotaIgtf == null) {
                    return null;
                }
                BigDecimal valor = proveedorAlicuotaIgtf.get();
                if (valor == null || valor.signum() < 0 || valor.compareTo(new BigDecimal("100")) > 0
                        || valor.scale() > 2) {
                    throw new IllegalArgumentException("La alícuota IGTF configurada no es válida.");
                }
                return valor.setScale(2, RoundingMode.UNNECESSARY);
            }

            @Override
            protected void done() {
                try {
                    alicuotaIgtf = get();
                } catch (Exception ex) {
                    alicuotaIgtf = null;
                    LOGGER.log(Level.WARNING, "No se pudo precargar la alícuota IGTF para mostrar el estimado.", ex);
                }
                refrescarIgtfEstimado();
            }
        }.execute();
    }

    private void refrescarIgtfEstimado() {
        if (lblIgtfEstimado == null) {
            return;
        }
        if (alicuotaIgtf == null) {
            lblIgtfEstimado.setText("IGTF estimado: no disponible; se confirmará al cobrar");
            lblIgtfEstimado.setForeground(Nivel.AVISO.color);
            AjusteTextoUi.marcarTruncadoIntencional(lblIgtfEstimado);
            return;
        }
        BigDecimal montoUsd = BigDecimal.ZERO.setScale(2);
        BigDecimal montoBs = BigDecimal.ZERO.setScale(2);
        for (Linea linea : lineasActivas()) {
            if (linea.metodo() == Metodo.EFECTIVO_USD && linea.aplicado().signum() > 0) {
                Modelo.IgtfRecord estimado = Modelo.IgtfRecord.calcular(linea.aplicado(), tasaCambio, alicuotaIgtf);
                montoUsd = montoUsd.add(estimado.montoIgtfUsd());
                montoBs = montoBs.add(estimado.montoIgtfBs());
            }
        }
        lblIgtfEstimado.setText("IGTF estimado (" + alicuotaIgtf.toPlainString() + "%): USD "
                + montoUsd.setScale(2, RoundingMode.HALF_UP).toPlainString() + " · Bs "
                + montoBs.setScale(2, RoundingMode.HALF_UP).toPlainString());
        lblIgtfEstimado.setForeground(montoUsd.signum() > 0 ? Nivel.AVISO.color : COLOR_TEXTO);
        AjusteTextoUi.marcarTruncadoIntencional(lblIgtfEstimado);
    }

    public void mostrarGuiaAyudaCobro() {
        if (enProcesamiento) {
            return;
        }
        DialogoGuiaCobro guia = new DialogoGuiaCobro(this);
        guia.setVisible(true);
    }

    private void reconstruirLineas() {
        pnlLineas.removeAll();
        List<Linea> lineas = lineasActivas();
        if (lineas.isEmpty()) {
            JLabel vacio = etiqueta("  Sin pagos aplicados. Elija un método.", 11, Font.ITALIC, new Color(120, 130, 140));
            vacio.setAlignmentX(Component.LEFT_ALIGNMENT);
            pnlLineas.add(vacio);
        }
        for (int i = 0; i < lineas.size(); i++) {
            pnlLineas.add(crearFilaLinea(i, lineas.get(i)));
        }
        EscalaTexto.aplicar(pnlLineas);
        pnlLineas.revalidate();
        pnlLineas.repaint();
        if (!lineas.isEmpty()) {
            Component ultima = pnlLineas.getComponent(pnlLineas.getComponentCount() - 1);
            javax.swing.SwingUtilities.invokeLater(() -> pnlLineas.scrollRectToVisible(ultima.getBounds()));
        }
    }

    private JComponent crearFilaLinea(int indice, Linea l) {
        JPanel fila = new JPanel(new BorderLayout(4, 0));
        fila.setOpaque(false);
        fila.setMaximumSize(new Dimension(Short.MAX_VALUE, EscalaTexto.tamano(40)));
        fila.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel texto = etiqueta(describirLinea(l), 11, Font.PLAIN, COLOR_TEXTO);
        texto.setToolTipText(describirLinea(l));

        JButton quitar = new JButton("✕");
        quitar.setName("btnCobroQuitarPago" + indice);
        quitar.getAccessibleContext().setAccessibleName("Quitar pago " + l.metodo().nombreCorto());
        quitar.setToolTipText("Quitar este pago");
        quitar.setFont(new Font("Segoe UI", Font.BOLD, 14));
        quitar.setPreferredSize(new Dimension(EscalaTexto.tamano(36), EscalaTexto.tamano(36)));
        quitar.setMinimumSize(new Dimension(EscalaTexto.tamano(36), EscalaTexto.tamano(36)));
        quitar.setMargin(new Insets(2, 6, 2, 6));
        quitar.setFocusable(false);
        quitar.setEnabled(!enProcesamiento);
        quitar.addActionListener(e -> quitarLinea(indice));

        fila.add(texto, BorderLayout.CENTER);
        fila.add(quitar, BorderLayout.EAST);
        return fila;
    }

    private String describirLinea(Linea l) {
        Metodo m = l.metodo();
        if (m == Metodo.CORTESIA) {
            return "Cortesía — " + motivoCortesiaActivo();
        }
        String sim = m.enUsd() ? "$ " : "Bs ";
        StringBuilder sb = new StringBuilder(m.nombreCorto()).append("  —  ").append(sim).append(l.aplicado().toPlainString());
        if (l.vuelto().signum() > 0) {
            sb.append(" (rec. ").append(sim).append(l.recibido().toPlainString())
                    .append(" · vto. ").append(sim).append(l.vuelto().toPlainString()).append(')');
        }
        if (m == Metodo.CASHEA && l.cuotas() > 1) {
            sb.append(" · ").append(l.cuotas()).append(" cuotas");
        }
        if (l.referencia() != null && !l.referencia().isBlank()) {
            sb.append(" · Ref ").append(l.referencia());
        }
        if (l.automatica()) {
            sb.append(" · por defecto");
        }
        return sb.toString();
    }

    private String textoSaldo(Saldo s) {
        if (!tasaValida) {
            return "$ " + s.usd().toPlainString();
        }
        return "$ " + s.usd().toPlainString() + "   /   Bs " + s.bs().toPlainString();
    }

    private void estado(String mensaje, Nivel nivel) {
        lblEstado.setText(mensaje);
        lblEstado.setForeground(nivel.color);
    }

    // ================================================================= utilidades de UI

    private static String textoOpcional(String texto, String defecto) {
        String t = texto == null ? "" : texto.trim();
        return t.isEmpty() ? defecto : t;
    }

    private static JPanel panelBlanco() {
        JPanel p = new JPanel();
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setBackground(Color.WHITE);
        p.setBorder(BorderFactory.createCompoundBorder(
                new LineBorder(COLOR_BORDE, 1, true), new EmptyBorder(8, 10, 8, 10)));
        return p;
    }

    private static JLabel etiqueta(String texto, int tamano, int estilo, Color color) {
        JLabel l = new JLabel(texto);
        l.setFont(new Font("Segoe UI", estilo, tamano));
        l.setForeground(color);
        return l;
    }

    private static <T extends JComponent> T alinear(T c) {
        c.setAlignmentX(Component.LEFT_ALIGNMENT);
        return c;
    }

    private static final class PanelScrollableVertical extends JPanel implements javax.swing.Scrollable {
        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(Rectangle visibleRect, int orientation, int direction) {
            return 16;
        }

        @Override
        public int getScrollableBlockIncrement(Rectangle visibleRect, int orientation, int direction) {
            return 96;
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return false;
        }
    }
}
