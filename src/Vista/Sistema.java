/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */
package Vista;
import java.awt.GridLayout;

import Controlador.PedidosControlador;
import Controlador.PlatosControlador;
import Controlador.SalasControlador;
import Modelo.Cliente;
import Modelo.EstadisticasDashboard;
import Modelo.CalculoFiscalRecord;
import Modelo.Config;
import Modelo.DataAccessException;
import Modelo.ErrorAplicacionException;
import Modelo.DetallePedido;
import Modelo.LoginDao;
import Modelo.Pedidos;
import Modelo.PedidoPendienteExistenteException;
import Modelo.Platos;
import Modelo.Salas;
import Modelo.Usuario;
import Modelo.Mesonero;
import Modelo.MesoneroDao;
import Modelo.PaletaCategorias;
import Servicio.AutenticacionServicio;
import Servicio.PoliticaAcceso;
import Servicio.ServicioMesa;
import Servicio.ServicioMesa.MesaIdentificada;
import Servicio.ServicioMesa.MesaVisual;
import Servicio.ServicioMesoneroNombre;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Image;
import java.awt.event.ActionEvent;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.Icon;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingConstants;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.JTableHeader;

// Shared DTOs para variantes (N2)
import com.restaurante.shared.dto.GrupoVarianteDto;
import com.restaurante.shared.dto.OpcionVarianteDto;
import com.restaurante.shared.dto.SolicitudGuardarGrupoVarianteDto;
import com.restaurante.shared.dto.SolicitudGuardarOpcionVarianteDto;

public final class Sistema extends javax.swing.JFrame {

    private static final java.util.logging.Logger LOGGER = java.util.logging.Logger.getLogger(Sistema.class.getName());

    /** Rojo de peligro con contraste suficiente para texto blanco, incluso en hover. */
    private static final java.awt.Color COLOR_PELIGRO = new java.awt.Color(168, 70, 60);
    /** Pizarra: cabeceras y navegacion lateral (unifica la paleta). */
    private static final java.awt.Color COLOR_CABECERA = new java.awt.Color(44, 62, 80);
    /** Tiffany para el fondo de todos los campos de entrada. */
    private static final java.awt.Color COLOR_TIFFANY = new java.awt.Color(129, 216, 208);
    /** Texto oscuro para garantizar contraste sobre el fondo tiffany. */
    private static final java.awt.Color COLOR_TEXTO_INPUT = new java.awt.Color(51, 51, 51);
    private static final int ANCHO_BOTON_ESTANDAR = 100;
    private static final int ALTO_BOTON_ESTANDAR = 38;
    /** Barra lateral izquierda original 200 px reducida un 25 %. */
    private static final int ANCHO_BARRA_LATERAL = 150;
    private static final int ALTO_CABECERA = 90;
    private static final int ALTO_BARRA_ESTADO = 26;
    private javax.swing.JPanel pnlBarraEstado;
    private javax.swing.JLabel lblEstadoUsuario;
    private javax.swing.JLabel lblEstadoTasa;
    private javax.swing.JLabel lblEstadoBd;
    private javax.swing.JLabel lblEstadoReloj;
    private javax.swing.JButton btnCheatSheetAtajos;

    Salas sl = new Salas();
    volatile Config conf;
    volatile boolean tasaDesactualizadaEnCache = true;
    Eventos event = new Eventos();

    Platos pla = new Platos();

    Pedidos ped = new Pedidos();
    private final PedidosControlador pedidosControlador;
    private final SalasControlador salasControlador;
    private final PlatosControlador platosControlador;

    DefaultTableModel modelo = new DefaultTableModel();
    DefaultTableModel tmp = new DefaultTableModel();

    LoginDao lgDao = new LoginDao();
    private final PoliticaAcceso politicaAcceso;
    int item;
    private long versionMenuPlatos;
    private long versionCatalogoPlatos;
    private long versionHistorialPedidos;
    private boolean historialAnchosEscalados;
    private long versionPanelMesas;
    private long versionPedidoPantalla;
    private long versionDashboard;
    private long versionResumenVentas;
    private long versionCargaUsuarios;
    private long versionCargaConfig;
    private long versionEstadoTasa;
    private long versionMostrarSalas;
    private long versionBusquedaMesaDirecta;
    private long versionCargaPermisosRol;
    private long versionCargaMesonerosConfig;
    private long versionCargaComboMesoneros;
    private boolean cargandoConfigProgramaticamente;
    private final java.util.List<ControlEscalaTexto> controlesEscalaEncabezados = new java.util.ArrayList<>();
    private final java.util.List<javax.swing.JComponent> camposMesoneroEscala = new java.util.ArrayList<>();
    private javax.swing.JPanel panelLogoConfigRef;
    private javax.swing.JPanel panelImpresionConfigRef;
    private javax.swing.JScrollPane scrollFichaPlato;
    private javax.swing.JScrollPane scrollFichaSala;
    private javax.swing.JScrollPane scrollFichaUsuario;
    private final Runnable listenerEscalaSistema = this::aplicarEscalaTextoSistema;

    /** Indica si la ventana opera contra el backend REST HTTP (sin BD directa para lo ya migrado). */
    public boolean esModoRemoto() {
        return adaptadorConfigHttp != null;
    }
    private long versionCargaCategorias;
    private long versionBusquedaClientes;
    private long versionFacturasCliente;
    BigDecimal Totalpagar = BigDecimal.ZERO.setScale(2);
    private javax.swing.JTextField txtBuscarHistorial;
    private javax.swing.JTextField txtFiltroMesa;
    private javax.swing.JButton btnFiltroHoy;
    private javax.swing.JButton btnFiltroPendientes;
    private javax.swing.JButton btnFiltroFinalizados;
    private javax.swing.JTextField txtFiltroFechaDesde;
    private javax.swing.JTextField txtFiltroFechaHasta;
    private javax.swing.JButton btnFiltroRangoFecha;
    private javax.swing.JButton btnLimpiarFiltrosHistorial;
    private String filtroEstadoSeleccionado;
    private boolean filtroSoloHoyActivo;
    private javax.swing.JButton btnMasCantidad;
    private javax.swing.JButton btnMenosCantidad;
    private javax.swing.JButton btnReimprimirHistorial;
    private javax.swing.JButton btnReimprimirComandaHistorial;
    private javax.swing.JButton btnPrevisualizarHistorial;
    private javax.swing.JButton btnPrevisualizarPedido;
    private javax.swing.JButton btnCierreParcial;
    private javax.swing.JButton btnCierreTotal;
    private javax.swing.JTextField txtCantidadManual;
    private int platoSeleccionadoFilaFoco = -1;
    private int idPedidoEdicion = -1;
    private int idSalaEdicion = -1;
    private int numMesaEdicion = -1;
    private boolean sincronizandoPlatoForm = false;
    private javax.swing.JCheckBox chkFiltroRapido;
    private Integer desplazarAPlatoIdToma = null;
    private javax.swing.JCheckBox chkFiltroRapidoAdminPlatos;
    private javax.swing.JTextField txtBuscarAdminPlatos;
    private Integer desplazarAPlatoIdAdmin = null;
    private boolean desplazarAlInicioAdminPlatos = false;
    private Integer idMesoneroEdicionOriginal = null;
    private String nombreMesoneroEdicionOriginal = null;
    private boolean quitarMesoneroEdicion = false;
    private javax.swing.JButton btnQuitarMesoneroPedido;
    /** Paneles de la toma de pedido reutilizados por la redistribución responsiva. */
    private javax.swing.JPanel pnlMesoneroPedido;
    private javax.swing.JPanel pnlBotonesCantidad;
    private javax.swing.JPanel pnlControlCantidad;
    private String ultimoTextoIngresado = "";
    private boolean isUpdatingUI = false;
    private Servicio.CierreCajaServicio cierreCajaServicio;
    private final com.restaurante.swing.cliente.GestorClaveIdempotencia clavesIdempotencia =
            new com.restaurante.swing.cliente.GestorClaveIdempotencia();
    private javax.swing.JLabel lblTituloSalaMesas;
    private javax.swing.JLabel lblUltimaCargaMesas;
    private javax.swing.JButton btnActualizarMesas;
    private int idSalaActualMesas;
    private String nombreSalaActualMesas;
    private int cantMesasActual;
    private javax.swing.Timer temporizadorRefrescoModos;
    private javax.swing.Timer temporizadorVigenciaSesion;
    private javax.swing.Timer timerReloj;
    private boolean revocacionEnCurso;
    private boolean verificacionVigenciaEnProgreso;
    private long ultimaVerificacionVigenciaMs;
    private final java.util.function.BooleanSupplier verificadorVigenciaRemota;
    private final Runnable alCerrarSesion;
    private final com.restaurante.swing.cliente.AdaptadorConfiguracionHttp adaptadorConfigHttp;
    private final com.restaurante.swing.cliente.AdaptadorOperacionHttp adaptadorOperacionHttp;
    private final com.restaurante.swing.cliente.AdaptadorVariantesHttp adaptadorVariantesHttp;
    private final Modelo.ClienteRepositorio clienteRepositorioRemoto;
    private java.util.Set<PoliticaAcceso.Accion> ultimosPermisosAplicados = java.util.Set.of();
    private javax.swing.JLabel lblLogoPreview;
    private javax.swing.JTextField txtRutaLogo;
    private javax.swing.JButton btnCambiarLogo;
    private javax.swing.JButton btnRestablecerLogo;
    private javax.swing.JCheckBox chkImprimirLogoTicket;
    private javax.swing.JCheckBox chkImprimirComandaCocina;
    private javax.swing.JCheckBox chkImprimirComandaLocal;
    private javax.swing.JCheckBox chkPorLimpiarMesas;
    private javax.swing.JTextField txtAlertaEsperaMin;
    private javax.swing.JTextField txtAlertaCuentaMin;
    private javax.swing.JTextField txtImpresoraCocinaIp;
    private javax.swing.JTextField txtImpresoraCocinaPuerto;
    private javax.swing.JCheckBox chkPantallaCocina;
    private javax.swing.JTextArea txtIndicacionesCocina;
    private javax.swing.JComboBox<String> cbImpresorasConfig;
    private javax.swing.JComboBox<Modelo.ModoSalidaTicket> cbModoSalidaConfig;
    private javax.swing.JComboBox<String> cbModoCobroConfig;
    private String modoCobroActual = com.restaurante.shared.config.CatalogoConfiguracionOperativa.MODO_COBRO_MULTIMETODO;
    private boolean imprimirComandaLocalActual;
    private boolean colaComandasRemotasReintentada;
    private static final String[] NOMBRES_MODOS_COBRO = {
        "A · Clásica (botones rápidos)",
        "B · Multimétodo (planilla $ ↔ Bs)",
        "C · Grilla POS directa (atajos F2–F9)"
    };
    private javax.swing.JComboBox<Modelo.ModoSalidaTicket> cbModoSalidaFinalizar;
    private javax.swing.JComboBox<Modelo.ModoSalidaTicket> cbModoSalidaHistorial;
    private javax.swing.JComboBox<Modelo.ModoSalidaTicket> cbModoSalidaClientes;
    private javax.swing.JButton btnRefrescarImpresoras;
    private javax.swing.JButton btnProbarImpresion;
    private boolean sincronizandoModoSalida = false;
    private boolean sincronizandoImpresora = false;
    private javax.swing.JButton btnReactivarPlato;
    private javax.swing.JSpinner spMesesRetencion;
    private javax.swing.JButton btnPurgarHistorial;
    private javax.swing.JLabel lblRetencionConfig;
    private Usuario usuarioActual;
    private final Modelo.ClienteDao clienteDao = new Modelo.ClienteDao();
    private javax.swing.JPanel panelDashboard;
    private javax.swing.JButton btnDashboard;
    private javax.swing.JButton btnInventario;
    private javax.swing.JButton btnAcercaDe;
    private javax.swing.JPanel panelAcercaDe;
    private javax.swing.JButton btnPedidoRapido;
    private boolean modoPedidoRapido;
    private javax.swing.JTextField txtBuscarCliente;
    private javax.swing.JTable tableClientes;
    private javax.swing.JTable tableFacturasCliente;
    private javax.swing.JTable tableTopPlatos;
    private javax.swing.JTabbedPane tabLeftDashboard;
    private javax.swing.JTabbedPane tabDashboardInterno;
    private javax.swing.JComboBox<String> selTipoInforme;
    private javax.swing.JComboBox<String> selPeriodoInforme;
    private javax.swing.JTextField txtDesdeInforme;
    private javax.swing.JTextField txtHastaInforme;
    private javax.swing.JComboBox<String> selFormatoInforme;
    private javax.swing.JComboBox<String> selImpresoraInforme;
    private javax.swing.JButton btnDescargarInforme;
    private javax.swing.JButton btnImprimirInforme;
    private javax.swing.JTabbedPane tabConfigDerecha;
    private javax.swing.JLabel lblVentasHoy;
    private javax.swing.JLabel lblVentasHistoricas;
    private javax.swing.JLabel lblTicketPromedio;
    private javax.swing.JLabel lblClientesYMesas;
    private javax.swing.JLabel lblTopPlatoEstrella;
    private javax.swing.JLabel lblTopPlatosTotalUsd;
    private javax.swing.JLabel lblTopPlatosUnidades;
    private javax.swing.JLabel lblTopMesoneroDestacado;
    private javax.swing.JLabel lblMesonerosTotalUsd;
    private javax.swing.JLabel lblMesonerosTotalPedidos;
    private javax.swing.JTextField txtClienteDefaultNombre;
    private javax.swing.JTextField txtClienteDefaultDoc;
    private final Servicio.ServicioRespaldoBaseDatos servicioRespaldo = new Servicio.ServicioRespaldoBaseDatos();
    private final Servicio.ConfiguracionServicio configServicio;
    private javax.swing.JButton btnAnularPedido;
    private javax.swing.JButton btnDepurarPendientesFecha;
    private javax.swing.JButton btnReporteAnulados;
    private javax.swing.JButton btnLibroVentasSeniat;
    private final Modelo.AuditoriaPedidosDao auditoriaPedidosDao = new Modelo.AuditoriaPedidosDao();
    private javax.swing.JButton btnCobrarHistorialModal;
    private javax.swing.JButton btnAuditoriaPedido;
    private javax.swing.JLabel lblBannerTasa;
    private javax.swing.JLabel lblFechaTasaConfig;
    private final MesoneroDao mesoneroDao = new MesoneroDao();
    private javax.swing.JComboBox<Object> cbMesoneroPedido;
    private javax.swing.JTextField txtMesoneroId;
    private javax.swing.JTextField txtMesoneroNombre;
    private javax.swing.JTextField txtMesoneroCedula;
    private javax.swing.JTextField txtMesoneroTelefono;
    private javax.swing.JPasswordField txtMesoneroPin;
    private javax.swing.JCheckBox chkMesoneroActivo;
    private javax.swing.JTable tableMesonerosConfig;
    private javax.swing.JTable tableMesonerosDashboard;
    private javax.swing.JComboBox<String> comboRangoResumen;
    private javax.swing.JLabel lblDesdeResumen;
    private javax.swing.JLabel lblHastaResumen;
    private javax.swing.JSpinner spinnerDesdeResumen;
    private javax.swing.JSpinner spinnerHastaResumen;
    private javax.swing.JButton btnVerResumen;
    private javax.swing.JButton btnPdfResumen;
    private javax.swing.JLabel lblResumenUsd;
    private javax.swing.JLabel lblResumenBs;
    private javax.swing.JTable tableMetodosResumen;
    private Modelo.CierreCaja resumenVentasEnPantalla;
    private javax.swing.JTextField txtMesoneroFinalizar;
    private final Map<Integer, Boolean> platoAplicaIvaMap = new java.util.concurrent.ConcurrentHashMap<>();
    private final Map<Integer, String> salaTipoMap = new java.util.concurrent.ConcurrentHashMap<>();
    private final Map<Integer, Platos> platosPorId = new java.util.concurrent.ConcurrentHashMap<>();
    /** Moneda U/B por fila-modelo de tableFinalizar (su modelo no trae moneda). */
    private final Map<Integer, String> monedaFilaFinalizar = new java.util.concurrent.ConcurrentHashMap<>();
    private boolean salaActualEsBarra = false;
    private javax.swing.JCheckBox chkAplicaIvaPlato;
    private javax.swing.JComboBox<String> cbMonedaBasePlato;
    private javax.swing.JComboBox<Modelo.Categoria> cbCategoriaFicha;
    private javax.swing.JLabel lblPrecioReferenciaPlato;
    private javax.swing.JCheckBox chkPrecioIncluyeIvaPlato;
    private javax.swing.JComboBox<String> cbTipoSala;
    private javax.swing.JPanel pnlDesgloseFiscalPlato;
    private javax.swing.JLabel lblFichaPrecioFinal;
    private javax.swing.JLabel lblFichaBaseImponible;
    private javax.swing.JLabel lblFichaIvaMonto;

    private Controlador.CategoriaControlador categoriaControlador;
    private Controlador.FavoritoControlador favoritoControlador;
    private javax.swing.JPanel panelCategorias;
    private javax.swing.JList<Modelo.Categoria> listaCategorias;
    private javax.swing.DefaultListModel<Modelo.Categoria> modeloListaCategorias;
    private javax.swing.JTextField txtNombreCategoria;
    private javax.swing.JCheckBox chkVaACocinaCategoria;
    private javax.swing.JComboBox<String> cbDestinoCocinaPlato;
    private javax.swing.JLabel lblDestinoCocinaResuelto;
    private javax.swing.JComboBox<String> cbColorCategoria;
    private javax.swing.JButton btnGuardarCategoria;
    private javax.swing.JButton btnEditarCategoria;
    private javax.swing.JButton btnEliminarCategoria;
    private javax.swing.JButton btnReactivarCategoria;
    private javax.swing.JComboBox<Platos> cbPlatoAsignacion;
    private javax.swing.JComboBox<Modelo.Categoria> cbCategoriaPlato;
    private javax.swing.JCheckBox chkFavoritoPlato;
    private javax.swing.JCheckBox chkFavoritoFicha;
    private javax.swing.JCheckBox chkOcultoFicha;
    private javax.swing.JCheckBox chkControlaStock;
    private javax.swing.JTextField txtStockActualPlato;
    private javax.swing.JTextField txtStockMinimoPlato;
    private boolean platoEditandoYaControlabaStock;
    private javax.swing.JButton btnAsignarCategoria;
    private final Servicio.ConfiguracionAccesosServicio configuracionAccesos =
            new Servicio.ConfiguracionAccesosServicio();
    private javax.swing.JComboBox<String> cbRolAccesos;
    private javax.swing.JPanel pnlListaPermisosRol;
    private javax.swing.JLabel lblEstadoPermisosRol;
    private javax.swing.JButton btnGuardarPermisosRol;
    private final java.util.Map<PoliticaAcceso.Accion, javax.swing.JCheckBox> checksPermisosRol =
            new java.util.EnumMap<>(PoliticaAcceso.Accion.class);

    // --- Modalidad de Atención Directa de Mesas y Prefijos ---
    private List<Salas> salasCache = new ArrayList<>();
    private long versionCargaSalasDirecta;
    private long versionCargaSalasTabla;
    private long versionCargaSalasPanel;
    private final Map<Integer, String> salaIdAPrefijo = new java.util.concurrent.ConcurrentHashMap<>();
    private final Map<String, Integer> prefijoASalaId = new java.util.concurrent.ConcurrentHashMap<>();

    // Opción B: Barra de pestañas horizontales de sala en panel de mesas
    private javax.swing.JPanel panelTabsSalasDirecto;

    // Opción A: Cabecera interactiva y selector rápido de mesa en toma de pedidos
    private javax.swing.JPanel panelCabeceraMesaDirecta;
    private javax.swing.JButton btnSelectorMesaCabecera;
    private javax.swing.JTextField txtCodigoMesaDirecto;

    // Opción C: Panel Split-Screen
    private PanelAtencionMesasSplit panelSplitScreen;

    // Conmutador de modos de atención
    private static final String[] NOMBRES_MODOS_ATENCION = new String[]{
        "Opción B (Mapa + Pestañas)",
        "Opción A (Selector Cabecera)",
        "Opción C (Pantalla Dividida)",
        "Clásico (Menú Salas)"
    };
    private javax.swing.JComboBox<String> cbModoAtencion;
    private javax.swing.JComboBox<String> cbModoAtencionGlobal;
    private javax.swing.JPanel panelConmutadorModoGlobal;
    private boolean cambiandoModoProgramaticamente = false;
    private boolean actualizandoFiltroProgramaticamente = false;
    private javax.swing.JButton btnAtencionDirecta;
    private String modoAtencionActual = "OPCION_B";

    public Sistema(Usuario priv, SalasControlador salasControlador, PlatosControlador platosControlador,
            PedidosControlador pedidosControlador) {
        this(priv, salasControlador, platosControlador, pedidosControlador, null, null, new LoginDao());
    }

    public Sistema(Usuario priv, SalasControlador salasControlador, PlatosControlador platosControlador,
            PedidosControlador pedidosControlador, LoginDao loginDao) {
        this(priv, salasControlador, platosControlador, pedidosControlador, null, null, loginDao);
    }

    public Sistema(Usuario priv, SalasControlador salasControlador, PlatosControlador platosControlador,
            PedidosControlador pedidosControlador, Controlador.CategoriaControlador categoriaControlador,
            Controlador.FavoritoControlador favoritoControlador, LoginDao loginDao) {
        this(priv, salasControlador, platosControlador, pedidosControlador,
                categoriaControlador, favoritoControlador, loginDao, null, null);
    }

    public Sistema(Usuario priv, SalasControlador salasControlador, PlatosControlador platosControlador,
            PedidosControlador pedidosControlador, Controlador.CategoriaControlador categoriaControlador,
            Controlador.FavoritoControlador favoritoControlador, LoginDao loginDao,
            java.util.function.BooleanSupplier verificadorVigenciaRemota,
            Runnable alCerrarSesion) {
        this(priv, salasControlador, platosControlador, pedidosControlador,
                categoriaControlador, favoritoControlador, loginDao,
                verificadorVigenciaRemota, alCerrarSesion, null);
    }

    public Sistema(Usuario priv, SalasControlador salasControlador, PlatosControlador platosControlador,
            PedidosControlador pedidosControlador, Controlador.CategoriaControlador categoriaControlador,
            Controlador.FavoritoControlador favoritoControlador, LoginDao loginDao,
            java.util.function.BooleanSupplier verificadorVigenciaRemota,
            Runnable alCerrarSesion,
            com.restaurante.swing.cliente.AdaptadorConfiguracionHttp adaptadorConfigHttp) {
        this(priv, salasControlador, platosControlador, pedidosControlador,
                categoriaControlador, favoritoControlador, loginDao,
                verificadorVigenciaRemota, alCerrarSesion, adaptadorConfigHttp, null, null);
    }

    public Sistema(Usuario priv, SalasControlador salasControlador, PlatosControlador platosControlador,
            PedidosControlador pedidosControlador, Controlador.CategoriaControlador categoriaControlador,
            Controlador.FavoritoControlador favoritoControlador, LoginDao loginDao,
            java.util.function.BooleanSupplier verificadorVigenciaRemota,
            Runnable alCerrarSesion,
            com.restaurante.swing.cliente.AdaptadorConfiguracionHttp adaptadorConfigHttp,
            com.restaurante.swing.cliente.AdaptadorOperacionHttp adaptadorOperacionHttp,
            com.restaurante.swing.cliente.AdaptadorVariantesHttp adaptadorVariantesHttp) {
        if (salasControlador == null || platosControlador == null || pedidosControlador == null) {
            throw ErrorAplicacionException.validacion("Los controladores de salas, platos y pedidos son obligatorios.");
        }
        this.verificadorVigenciaRemota = verificadorVigenciaRemota;
        this.alCerrarSesion = alCerrarSesion;
        this.adaptadorConfigHttp = adaptadorConfigHttp;
        infraestructura.impresion.SpoolerCocinaTcp.configurarSesionRemota(adaptadorConfigHttp != null);
        this.gestorBloqueoCobro = new Servicio.GestorBloqueoCobro(adaptadorConfigHttp != null
                ? adaptadorConfigHttp : new Modelo.ConfiguracionSistemaDao());
        this.adaptadorOperacionHttp = adaptadorOperacionHttp;
        this.adaptadorVariantesHttp = adaptadorVariantesHttp;
        this.clienteRepositorioRemoto = adaptadorOperacionHttp != null ? crearClienteRepositorioRemoto(adaptadorOperacionHttp) : null;
        this.configServicio = adaptadorConfigHttp != null
                ? new Servicio.ConfiguracionServicio(
                        adaptadorConfigHttp,
                        adaptadorConfigHttp::contarPedidosAbiertosTasa,
                        (tasa, usr, key) -> adaptadorConfigHttp.actualizarTasaYRecalcular(tasa, key))
                : new Servicio.ConfiguracionServicio();
        this.salasControlador = salasControlador;
        this.platosControlador = platosControlador;
        this.pedidosControlador = pedidosControlador;
        if (loginDao != null) {
            this.lgDao = loginDao;
        }
        this.usuarioActual = priv;
        unificarFuentesBase();
        unificarFondosBase();
        initComponents();
        
        // Intercept close operation to validate open tables
        this.setDefaultCloseOperation(javax.swing.WindowConstants.DO_NOTHING_ON_CLOSE);
        this.addWindowListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowClosing(java.awt.event.WindowEvent e) {
                confirmarCierreSistema();
            }
        });
        aplicarMejorasDeUX();
        tableMenu.setRowHeight(25);
        tblTemPlatos.setRowHeight(30);
        tblTemPlatos.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        politicaAcceso = pedidosControlador.getPoliticaAcceso();
        this.ultimosPermisosAplicados = politicaAcceso != null
                ? java.util.Set.copyOf(politicaAcceso.permisos())
                : java.util.Set.of();
        this.categoriaControlador = categoriaControlador;
        this.favoritoControlador = favoritoControlador;
        this.cierreCajaServicio = (pedidosControlador != null && pedidosControlador.getCierreServicio() != null)
                ? pedidosControlador.getCierreServicio()
                : (pedidosControlador != null && pedidosControlador.soportaCobroFiscalRemoto()) ? null
                        : new Servicio.CierreCajaServicio(new Modelo.CierreCajaDao(),
                                () -> conf != null ? conf : obtenerEmpresaOffEdt(),
                                new Servicio.GeneradorPdfCierre());
        ImageIcon img = new ImageIcon(getClass().getResource("/Img/logo.png"));
        int boxW = Math.max(1, labelLogo.getWidth());
        int boxH = Math.max(1, labelLogo.getHeight());
        int lado = Math.min(boxW, boxH);
        int imgW = img.getIconWidth() > 0 ? img.getIconWidth() : lado;
        int imgH = img.getIconHeight() > 0 ? img.getIconHeight() : lado;
        double escala = Math.min((double) lado / imgW, (double) lado / imgH);
        int wEsc = Math.max(1, (int) Math.round(imgW * escala));
        int hEsc = Math.max(1, (int) Math.round(imgH * escala));
        Image igmEscalada = img.getImage().getScaledInstance(wEsc, hEsc, Image.SCALE_SMOOTH);
        Icon icono = new ImageIcon(igmEscalada);
        labelLogo.setHorizontalAlignment(javax.swing.SwingConstants.CENTER);
        labelLogo.setVerticalAlignment(javax.swing.SwingConstants.CENTER);
        labelLogo.setIcon(icono);
        this.setIconImage(img.getImage());
        this.setLocationRelativeTo(null);
        txtIdHistorialPedido.setVisible(false);
        txtIdConfig.setVisible(false);
        LabelVendedor.setText(priv != null && priv.getNombre() != null ? priv.getNombre() : "Usuario");
        txtIdConfig.setVisible(false);
        txtIdHistorialPedido.setVisible(false);
        txtIdPedido.setVisible(false);
        txtIdPlato.setVisible(false);
        txtIdSala.setVisible(false);
        txtTempIdSala.setVisible(false);
        txtTempNumMesa.setVisible(false);
        jTabbedPane1.setEnabled(false);

        String nombreUsuario = (priv != null && priv.getNombre() != null && !priv.getNombre().isBlank())
                ? priv.getNombre() : "Usuario";
        setTitle("Panel de Administración - " + nombreUsuario);

        lblBannerTasa = new javax.swing.JLabel();
        lblBannerTasa.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        lblBannerTasa.setOpaque(true);
        lblBannerTasa.setBackground(new java.awt.Color(245, 247, 250));
        lblBannerTasa.setBorder(javax.swing.BorderFactory.createCompoundBorder(
                javax.swing.BorderFactory.createLineBorder(new java.awt.Color(200, 205, 215), 1),
                javax.swing.BorderFactory.createEmptyBorder(6, 10, 6, 10)
        ));
        lblBannerTasa.setToolTipText("Haga clic para ir a Configuración y actualizar la tasa de cambio oficial");
        lblBannerTasa.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseClicked(java.awt.event.MouseEvent e) {
                if (politicaAcceso.permite(PoliticaAcceso.Accion.EDITAR_CONFIGURACION)) {
                    ListarConfig();
                    jTabbedPane1.setSelectedIndex(6);
                    if (txtTasaConfig != null) {
                        txtTasaConfig.requestFocus();
                        txtTasaConfig.selectAll();
                    }
                }
            }
        });
        getContentPane().add(lblBannerTasa, new org.netbeans.lib.awtextra.AbsoluteConstraints(205, 15, 305, 65));

        TablePedidos.setAutoCreateRowSorter(true);

        if (tableMenu != null) {
            tableMenu.getSelectionModel().addListSelectionListener(e -> {
                if (!e.getValueIsAdjusting()) {
                    if (txtCantidadManual != null && txtCantidadManual.hasFocus()) {
                        txtCantidadManual.transferFocus();
                    }
                    actualizarEstadoBotonesCarrito();
                    javax.swing.SwingUtilities.invokeLater(this::actualizarEstadoBotonesCarrito);
                }
            });
        }
        actualizarEstadoBotonesCarrito();
        cargarComboMesoneros();

        btnEliminarPlato.setText("Desactivar");
        btnEliminarPlato.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 11));
        btnEliminarPlato.setToolTipText("Oculta el plato del menú sin eliminarlo");

        btnNuevoPlato.setText("Limpiar Campos");
        btnNuevoPlato.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 10));
        btnNuevoPlato.setToolTipText("Limpiar todos los campos del formulario para registrar un plato nuevo");

        btnGuardarPlato.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 11));
        btnEditarPlato.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 11));
        actualizarEstadoBotonesPlatos();

        if (txtPrecioPlato != null) {
            txtPrecioPlato.addActionListener(e -> {
                // El atajo ENTER SOLO se activa cuando el plato ya existe y se está actualizando el precio
                if (txtIdPlato != null && !txtIdPlato.getText().trim().isEmpty()) {
                    guardarOActualizarPlato();
                }
            });
        }

        actualizarEstadoBotonesSalas();
        if (txtMesas != null) {
            txtMesas.addActionListener(e -> guardarOActualizarSala());
        }
        if (txtNombreSala != null) {
            txtNombreSala.addActionListener(e -> {
                if (txtMesas != null && !txtMesas.getText().trim().isEmpty()) {
                    guardarOActualizarSala();
                } else if (txtMesas != null) {
                    txtMesas.requestFocusInWindow();
                }
            });
        }

        btnReactivarPlato = new javax.swing.JButton("Reactivar Platos");
        btnReactivarPlato.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        btnReactivarPlato.setToolTipText("Ver y reactivar platos inactivos");
        btnReactivarPlato.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        boolean puedeGestionarPlatos = politicaAcceso.permite(PoliticaAcceso.Accion.GESTIONAR_PLATOS);
        btnReactivarPlato.setVisible(puedeGestionarPlatos);
        btnReactivarPlato.setEnabled(puedeGestionarPlatos);
        btnReactivarPlato.addActionListener(e -> mostrarDialogoReactivarPlatos());
        jPanel11.add(btnReactivarPlato, new org.netbeans.lib.awtextra.AbsoluteConstraints(174, 606, 150, 36));

        if (jLabel16 != null) {
            jLabel16.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 15));
            jLabel16.setText("HISTORIAL PEDIDOS");
            jLabel16.setHorizontalAlignment(javax.swing.SwingConstants.LEFT);
            jPanel6.remove(jLabel16);
            jPanel6.add(jLabel16, new org.netbeans.lib.awtextra.AbsoluteConstraints(30, 12, 160, 28));
        }

        btnAnularPedido = new javax.swing.JButton("Anular (F8)");
        btnAnularPedido.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 11));
        btnAnularPedido.setForeground(java.awt.Color.WHITE);
        btnAnularPedido.setBackground(IconosSistema.ROJO_PELIGRO);
        IconosSistema.aplicar(btnAnularPedido, IconosSistema.Tipo.ANULAR, 15, java.awt.Color.WHITE);
        btnAnularPedido.setContentAreaFilled(true);
        btnAnularPedido.setOpaque(true);
        btnAnularPedido.setBorder(javax.swing.BorderFactory.createEmptyBorder(6, 12, 6, 12));
        btnAnularPedido.setToolTipText("<html><body style='width: 260px; padding: 3px;'>"
                + "<b style='color:#c0392b;'>Anulación Asistida (Atajo F8)</b><br>"
                + "Anula el comprobante seleccionado en la tabla o presione <b>F8</b> para buscar por número de ticket.<br>"
                + "Muestra en vivo la mesa, cliente y total para <i>doble verificación</i> antes de confirmar la anulación."
                + "</body></html>");
        btnAnularPedido.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        btnAnularPedido.setEnabled(politicaAcceso.permite(PoliticaAcceso.Accion.CANCELAR_CUENTA_PENDIENTE)
                || politicaAcceso.permite(PoliticaAcceso.Accion.ANULAR_FACTURA_COBRADA));
        btnAnularPedido.addActionListener(e -> anularPedidoSeleccionado());
        jPanel6.add(btnAnularPedido, new org.netbeans.lib.awtextra.AbsoluteConstraints(195, 10, 110, 34));

        btnDepurarPendientesFecha = new javax.swing.JButton("Depurar Fecha");
        btnDepurarPendientesFecha.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 11));
        btnDepurarPendientesFecha.setForeground(IconosSistema.ROJO_PELIGRO);
        btnDepurarPendientesFecha.setBackground(new java.awt.Color(254, 242, 242));
        IconosSistema.aplicar(btnDepurarPendientesFecha, IconosSistema.Tipo.LIMPIAR, 14, IconosSistema.ROJO_PELIGRO);
        btnDepurarPendientesFecha.setIconTextGap(4);
        btnDepurarPendientesFecha.setBorder(javax.swing.BorderFactory.createCompoundBorder(
                javax.swing.BorderFactory.createLineBorder(new java.awt.Color(252, 165, 165), 1),
                javax.swing.BorderFactory.createEmptyBorder(2, 6, 2, 6)));
        btnDepurarPendientesFecha.setToolTipText("<html><body style='width: 260px; padding: 3px;'>"
                + "<b style='color:#c0392b;'>Depuración Masiva por Fecha</b><br>"
                + "Anula en un solo clic todas las cuentas pendientes de la fecha indicada y libera las mesas colgadas.<br>"
                + "<i>Cero impacto en caja:</i> No modifica el dinero de caja chica ni altera el Cierre Z fiscal."
                + "</body></html>");
        btnDepurarPendientesFecha.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        btnDepurarPendientesFecha.setEnabled(politicaAcceso.permite(PoliticaAcceso.Accion.CANCELAR_CUENTA_PENDIENTE));
        btnDepurarPendientesFecha.addActionListener(e -> depurarPendientesPorFechaSeleccionada());
        jPanel6.add(btnDepurarPendientesFecha, new org.netbeans.lib.awtextra.AbsoluteConstraints(310, 10, 115, 34));

        btnAuditoriaPedido = new javax.swing.JButton("Ver Auditoría");
        btnAuditoriaPedido.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 11));
        IconosSistema.aplicarAdaptativo(btnAuditoriaPedido, IconosSistema.Tipo.AUDITORIA, 15);
        btnAuditoriaPedido.setToolTipText("Consultar historial de auditoría del pedido (reimpresiones y anulaciones)");
        btnAuditoriaPedido.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        btnAuditoriaPedido.setEnabled(false);
        btnAuditoriaPedido.addActionListener(e -> mostrarAuditoriaPedidoSeleccionado());
        jPanel6.add(btnAuditoriaPedido, new org.netbeans.lib.awtextra.AbsoluteConstraints(430, 10, 136, 34));

        btnCobrarHistorialModal = new javax.swing.JButton("Cobrar");
        btnCobrarHistorialModal.setName("btnCobroHistorialModal");
        btnCobrarHistorialModal.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 11));
        Sistema.botonSolido(btnCobrarHistorialModal, IconosSistema.VERDE_PRIMARIO, java.awt.Color.WHITE);
        IconosSistema.aplicar(btnCobrarHistorialModal, IconosSistema.Tipo.CAJA, 16, java.awt.Color.WHITE);
        btnCobrarHistorialModal.setToolTipText("Cobrar el pedido pendiente seleccionado usando el modal interactivo");
        btnCobrarHistorialModal.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        btnCobrarHistorialModal.setEnabled(false);
        btnCobrarHistorialModal.addActionListener(e -> {
            String txtId = txtIdHistorialPedido.getText().trim();
            if (!txtId.isEmpty()) {
                try {
                    int id = Integer.parseInt(txtId);
                    abrirModalCobroPedido(id, DestinoTrasCobro.PERMANECER, this::ListarPedidos);
                } catch (NumberFormatException ignored) {}
            }
        });
        jPanel6.add(btnCobrarHistorialModal, new org.netbeans.lib.awtextra.AbsoluteConstraints(1095, 10, 105, 34));

        btnReporteAnulados = new javax.swing.JButton("Reporte Anulados");
        btnReporteAnulados.setName("btnReporteAnulados");
        btnReporteAnulados.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 11));
        IconosSistema.aplicarAdaptativo(btnReporteAnulados, IconosSistema.Tipo.ALERTA, 15);
        btnReporteAnulados.setToolTipText("<html><body style='width: 260px; padding: 3px;'>"
                + "<b style='color:#0284c7;'>Reporte de Tickets y Facturas Anuladas</b><br>"
                + "Abre el reporte detallado con filtros por fecha, mes actual, mesa y usuario.<br>"
                + "Permite impresión física en impresora o exportación a PDF y HTML."
                + "</body></html>");
        btnReporteAnulados.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        btnReporteAnulados.addActionListener(e -> abrirReporteTicketsAnulados());
        jPanel6.add(btnReporteAnulados, new org.netbeans.lib.awtextra.AbsoluteConstraints(1205, 10, 160, 34));

        btnLibroVentasSeniat = new javax.swing.JButton("Libro de Ventas");
        btnLibroVentasSeniat.setName("btnLibroVentasSeniat");
        btnLibroVentasSeniat.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 11));
        IconosSistema.aplicarAdaptativo(btnLibroVentasSeniat, IconosSistema.Tipo.LIBRO, 15);
        btnLibroVentasSeniat.setToolTipText("<html><body style='width: 280px; padding: 3px;'>"
                + "<b style='color:#0284c7;'>Libro de Ventas Fiscal SENIAT</b><br>"
                + "Genera y exporta el Libro de Ventas reglamentario según Ley del IVA.<br>"
                + "Consultas mensuales o quincenales y exportación a HTML, Excel/CSV y PDF oficial."
                + "</body></html>");
        btnLibroVentasSeniat.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        btnLibroVentasSeniat.addActionListener(e -> abrirLibroVentasSeniat());
        jPanel6.add(btnLibroVentasSeniat, new org.netbeans.lib.awtextra.AbsoluteConstraints(1370, 10, 145, 34));

        javax.swing.JLabel lblModoHistorial = new javax.swing.JLabel("Salida:");
        lblModoHistorial.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        jPanel6.add(lblModoHistorial, new org.netbeans.lib.awtextra.AbsoluteConstraints(572, 12, 45, 28));

        cbModoSalidaHistorial = new javax.swing.JComboBox<>(Modelo.ModoSalidaTicket.values());
        cbModoSalidaHistorial.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 11));
        cbModoSalidaHistorial.setToolTipText("Modo de salida del comprobante para reimpresiones");
        cbModoSalidaHistorial.addActionListener(e -> {
            if (!sincronizandoModoSalida && cbModoSalidaHistorial.getSelectedItem() instanceof Modelo.ModoSalidaTicket m) {
                cambiarModoSalidaGlobal(m);
            }
        });
        jPanel6.add(cbModoSalidaHistorial, new org.netbeans.lib.awtextra.AbsoluteConstraints(620, 10, 115, 34));

        btnCierreParcial = new javax.swing.JButton("Cierre Parcial (X)");
        btnCierreParcial.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        btnCierreParcial.setMargin(new java.awt.Insets(4, 10, 4, 10));
        btnCierreParcial.setToolTipText("Generar e imprimir Cierre Parcial de Caja (Corte X) de la jornada");
        btnCierreParcial.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        java.net.URL urlPrintHist = getClass().getResource("/Img/print.png");
        if (urlPrintHist != null) {
            java.awt.Image imgPrint = new javax.swing.ImageIcon(urlPrintHist).getImage().getScaledInstance(16, 16, java.awt.Image.SCALE_SMOOTH);
            btnCierreParcial.setIcon(new javax.swing.ImageIcon(imgPrint));
        }
        btnCierreParcial.addActionListener(e -> solicitarCierreCaja(Modelo.CierreCaja.TipoCierre.PARCIAL));
        jPanel6.add(btnCierreParcial, new org.netbeans.lib.awtextra.AbsoluteConstraints(740, 9, 175, 36));

        btnCierreTotal = new javax.swing.JButton("Cierre Total (Z)");
        btnCierreTotal.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        btnCierreTotal.setMargin(new java.awt.Insets(4, 10, 4, 10));
        btnCierreTotal.setToolTipText("Generar e imprimir Cierre Total definitivo de Caja (Corte Z) de la jornada");
        btnCierreTotal.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        if (urlPrintHist != null) {
            java.awt.Image imgPrintZ = new javax.swing.ImageIcon(urlPrintHist).getImage().getScaledInstance(16, 16, java.awt.Image.SCALE_SMOOTH);
            btnCierreTotal.setIcon(new javax.swing.ImageIcon(imgPrintZ));
        }
        btnCierreTotal.addActionListener(e -> solicitarCierreCaja(Modelo.CierreCaja.TipoCierre.TOTAL));
        jPanel6.add(btnCierreTotal, new org.netbeans.lib.awtextra.AbsoluteConstraints(920, 9, 165, 36));

        javax.swing.JLabel lblBuscarHistorial = new javax.swing.JLabel("Buscar:");
        lblBuscarHistorial.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        lblBuscarHistorial.setToolTipText("Búsqueda general por texto libre en todas las columnas");
        txtBuscarHistorial = new javax.swing.JTextField();
        txtBuscarHistorial.setName("txtBuscarHistorial");
        txtBuscarHistorial.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 12));
        txtBuscarHistorial.setToolTipText("<html><body style='width: 250px; padding: 3px;'>"
                + "<b style='color:#0284c7;'>Búsqueda General Libre</b><br>"
                + "Busca en todas las columnas: ID de ticket, cliente, nombre de sala, atendido por, etc."
                + "</body></html>");
        txtBuscarHistorial.addKeyListener(new java.awt.event.KeyAdapter() {
            @Override
            public void keyReleased(java.awt.event.KeyEvent evt) {
                aplicarFiltroHistorial();
            }
        });
        jPanel6.add(lblBuscarHistorial, new org.netbeans.lib.awtextra.AbsoluteConstraints(40, 48, 46, 30));
        jPanel6.add(txtBuscarHistorial, new org.netbeans.lib.awtextra.AbsoluteConstraints(88, 48, 90, 30));

        javax.swing.JLabel lblFiltroMesa = new javax.swing.JLabel("Mesa:");
        lblFiltroMesa.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        lblFiltroMesa.setToolTipText("Filtro exclusivo por número de mesa para ubicar tickets y verificar antes de anular");
        txtFiltroMesa = new javax.swing.JTextField();
        txtFiltroMesa.setName("txtFiltroMesaHistorial");
        txtFiltroMesa.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        txtFiltroMesa.setHorizontalAlignment(javax.swing.JTextField.CENTER);
        txtFiltroMesa.setToolTipText("<html><body style='width: 260px; padding: 3px;'>"
                + "<b style='color:#0284c7;'>Filtro Exclusivo por N° de Mesa</b><br>"
                + "Escriba el número de mesa (ej. <b>1</b>, <b>2</b>, <b>5</b>) para aislar únicamente sus comprobantes en la lista.<br>"
                + "<hr style='border: 0; border-top: 1px solid #cbd5e1; margin: 4px 0;'>"
                + "<b>Doble verificación:</b> Compruebe en la tabla que la mesa, el cliente y el monto coincidan exactamente antes de anular o cobrar.<br>"
                + "<i>Consejo: Use 'Limpiar' o borre el campo para restaurar todas las mesas.</i>"
                + "</body></html>");
        txtFiltroMesa.addKeyListener(new java.awt.event.KeyAdapter() {
            @Override
            public void keyReleased(java.awt.event.KeyEvent evt) {
                aplicarFiltroHistorial();
            }
        });
        txtFiltroMesa.addActionListener(e -> aplicarFiltroHistorial());
        jPanel6.add(lblFiltroMesa, new org.netbeans.lib.awtextra.AbsoluteConstraints(182, 48, 40, 30));
        jPanel6.add(txtFiltroMesa, new org.netbeans.lib.awtextra.AbsoluteConstraints(224, 48, 46, 30));

        btnFiltroHoy = new javax.swing.JButton("Hoy");
        btnFiltroHoy.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        btnFiltroHoy.setMargin(new java.awt.Insets(4, 8, 4, 8));
        btnFiltroHoy.setToolTipText("<html><body style='width: 220px; padding: 2px;'>"
                + "<b style='color:#0284c7;'>Filtro Solo Hoy</b><br>"
                + "Muestra únicamente los pedidos y tickets registrados durante la fecha actual."
                + "</body></html>");
        btnFiltroHoy.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        btnFiltroHoy.addActionListener(e -> filtrarHistorialHoy());
        jPanel6.add(btnFiltroHoy, new org.netbeans.lib.awtextra.AbsoluteConstraints(274, 48, 100, 38));

        btnFiltroPendientes = new javax.swing.JButton("Pendientes");
        btnFiltroPendientes.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        btnFiltroPendientes.setMargin(new java.awt.Insets(4, 8, 4, 8));
        btnFiltroPendientes.setToolTipText("<html><body style='width: 230px; padding: 2px;'>"
                + "<b style='color:#d97706;'>Filtro Cuentas Pendientes</b><br>"
                + "Muestra solo las cuentas activas en mesa aún no cobradas (candidatas a cobro o anulación por fuga)."
                + "</body></html>");
        btnFiltroPendientes.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        btnFiltroPendientes.addActionListener(e -> filtrarHistorialPendientes());
        jPanel6.add(btnFiltroPendientes, new org.netbeans.lib.awtextra.AbsoluteConstraints(378, 48, 106, 38));

        btnFiltroFinalizados = new javax.swing.JButton("Finalizados");
        btnFiltroFinalizados.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        btnFiltroFinalizados.setMargin(new java.awt.Insets(4, 8, 4, 8));
        btnFiltroFinalizados.setToolTipText("<html><body style='width: 230px; padding: 2px;'>"
                + "<b style='color:#059669;'>Filtro Facturas Cobradas</b><br>"
                + "Muestra solo las ventas cobradas y finalizadas (anulables únicamente con reversión en caja chica)."
                + "</body></html>");
        btnFiltroFinalizados.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        btnFiltroFinalizados.addActionListener(e -> filtrarHistorialFinalizados());
        jPanel6.add(btnFiltroFinalizados, new org.netbeans.lib.awtextra.AbsoluteConstraints(488, 48, 108, 38));

        javax.swing.JLabel lblDesde = new javax.swing.JLabel("Desde:");
        lblDesde.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        lblDesde.setToolTipText("Fecha inicial del rango de búsqueda (AAAA-MM-DD)");
        jPanel6.add(lblDesde, new org.netbeans.lib.awtextra.AbsoluteConstraints(602, 48, 46, 38));

        txtFiltroFechaDesde = new javax.swing.JTextField();
        txtFiltroFechaDesde.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 12));
        txtFiltroFechaDesde.setToolTipText("Fecha inicial (AAAA-MM-DD)");
        txtFiltroFechaDesde.addActionListener(e -> { filtroSoloHoyActivo = false; aplicarFiltroHistorial(); });
        jPanel6.add(txtFiltroFechaDesde, new org.netbeans.lib.awtextra.AbsoluteConstraints(650, 48, 82, 38));

        javax.swing.JLabel lblHasta = new javax.swing.JLabel("Hasta:");
        lblHasta.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        lblHasta.setToolTipText("Fecha final del rango de búsqueda (AAAA-MM-DD)");
        jPanel6.add(lblHasta, new org.netbeans.lib.awtextra.AbsoluteConstraints(738, 48, 44, 38));

        txtFiltroFechaHasta = new javax.swing.JTextField();
        txtFiltroFechaHasta.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 12));
        txtFiltroFechaHasta.setToolTipText("Fecha final (AAAA-MM-DD)");
        txtFiltroFechaHasta.addActionListener(e -> { filtroSoloHoyActivo = false; aplicarFiltroHistorial(); });
        jPanel6.add(txtFiltroFechaHasta, new org.netbeans.lib.awtextra.AbsoluteConstraints(784, 48, 82, 38));

        btnFiltroRangoFecha = new javax.swing.JButton("Rango");
        btnFiltroRangoFecha.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        btnFiltroRangoFecha.setMargin(new java.awt.Insets(4, 8, 4, 8));
        btnFiltroRangoFecha.setToolTipText("<html><body style='width: 220px; padding: 2px;'>"
                + "<b style='color:#0284c7;'>Aplicar Rango de Fechas</b><br>"
                + "Filtra los comprobantes registrados entre la fecha 'Desde' y 'Hasta'."
                + "</body></html>");
        btnFiltroRangoFecha.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        btnFiltroRangoFecha.addActionListener(e -> { filtroSoloHoyActivo = false; aplicarFiltroHistorial(); });
        jPanel6.add(btnFiltroRangoFecha, new org.netbeans.lib.awtextra.AbsoluteConstraints(872, 48, 100, 38));

        btnLimpiarFiltrosHistorial = new javax.swing.JButton("Limpiar");
        btnLimpiarFiltrosHistorial.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        btnLimpiarFiltrosHistorial.setMargin(new java.awt.Insets(4, 8, 4, 8));
        btnLimpiarFiltrosHistorial.setToolTipText("<html><body style='width: 220px; padding: 2px;'>"
                + "<b style='color:#0284c7;'>Restaurar Vista Completa</b><br>"
                + "Limpia los filtros de mesa, búsqueda general, estado y fechas para ver el historial completo."
                + "</body></html>");
        btnLimpiarFiltrosHistorial.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        btnLimpiarFiltrosHistorial.addActionListener(e -> limpiarFiltrosHistorial());
        jPanel6.add(btnLimpiarFiltrosHistorial, new org.netbeans.lib.awtextra.AbsoluteConstraints(976, 48, 100, 38));

        btnPdfPedido.setToolTipText("Ver / Reimprimir factura del pedido seleccionado");

        btnReimprimirHistorial = new javax.swing.JButton("Reimprimir");
        btnReimprimirHistorial.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        btnReimprimirHistorial.setMargin(new java.awt.Insets(4, 8, 4, 8));
        btnReimprimirHistorial.setToolTipText("Ver / Reimprimir factura del pedido seleccionado");
        btnReimprimirHistorial.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        btnReimprimirHistorial.setEnabled(false);
        java.net.URL urlPdfHist = getClass().getResource("/Img/pdf.png");
        if (urlPdfHist != null) {
            java.awt.Image imgPdfHist = new javax.swing.ImageIcon(urlPdfHist).getImage().getScaledInstance(16, 16, java.awt.Image.SCALE_SMOOTH);
            btnReimprimirHistorial.setIcon(new javax.swing.ImageIcon(imgPdfHist));
        }
        btnReimprimirHistorial.addActionListener(e -> {
            if (!autorizar(PoliticaAcceso.Accion.CONSULTAR_HISTORIAL)) return;
            if (txtIdHistorialPedido.getText().isBlank()) {
                mostrarAvisoEnBanda("Seleccione un pedido finalizado de la tabla para reimprimir");
                return;
            }
            try {
                int id = Integer.parseInt(txtIdHistorialPedido.getText());
                String motivo = solicitarMotivoAccion("Reimpresión de Factura",
                        "Ingrese el motivo de la reimpresión del pedido #" + id + ":", "Copia para el cliente");
                if (motivo == null) return;
                String usr = (LabelVendedor != null && !LabelVendedor.getText().isBlank()) ? LabelVendedor.getText().trim() : "Sistema";
                ejecutarReimpresionAsync(id, motivo, usr);
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(this, "No se pudo generar el PDF: " + mensajeError(ex),
                        "Error", JOptionPane.ERROR_MESSAGE);
            }

        });
        jPanel6.add(btnReimprimirHistorial, new org.netbeans.lib.awtextra.AbsoluteConstraints(1082, 48, 134, 38));

        btnPrevisualizarHistorial = new javax.swing.JButton("Previsualizar");
        btnPrevisualizarHistorial.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        btnPrevisualizarHistorial.setMargin(new java.awt.Insets(4, 8, 4, 8));
        btnPrevisualizarHistorial.setToolTipText("Pre-visualizar ticket en pantalla (opcional - puede imprimir desde el visor)");
        btnPrevisualizarHistorial.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        btnPrevisualizarHistorial.setEnabled(false);
        java.net.URL urlLupa = getClass().getResource("/Img/lupa.png");
        if (urlLupa != null) {
            java.awt.Image imgLupaHist = new javax.swing.ImageIcon(urlLupa).getImage().getScaledInstance(16, 16, java.awt.Image.SCALE_SMOOTH);
            btnPrevisualizarHistorial.setIcon(new javax.swing.ImageIcon(imgLupaHist));
        }
        btnPrevisualizarHistorial.addActionListener(e -> {
            if (!autorizar(PoliticaAcceso.Accion.CONSULTAR_HISTORIAL)) return;
            if (txtIdHistorialPedido.getText().isBlank()) {
                mostrarAvisoEnBanda("Seleccione un pedido de la tabla para previsualizar");
                return;
            }
            try {
                int id = Integer.parseInt(txtIdHistorialPedido.getText());
                pedidosControlador.previsualizarPdfPedido(id);
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(this, "No se pudo previsualizar el PDF: " + mensajeError(ex),
                        "Error", JOptionPane.ERROR_MESSAGE);
            }
        });
        jPanel6.add(btnPrevisualizarHistorial, new org.netbeans.lib.awtextra.AbsoluteConstraints(1222, 48, 142, 38));

        btnReimprimirComandaHistorial = new javax.swing.JButton("Comanda");
        btnReimprimirComandaHistorial.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        btnReimprimirComandaHistorial.setMargin(new java.awt.Insets(4, 8, 4, 8));
        btnReimprimirComandaHistorial.setToolTipText("Elegir y reimprimir una marcha exacta de cocina del pedido seleccionado");
        btnReimprimirComandaHistorial.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        btnReimprimirComandaHistorial.setEnabled(false);
        btnReimprimirComandaHistorial.addActionListener(e -> reimprimirMarchaSeleccionada());
        jPanel6.add(btnReimprimirComandaHistorial, new org.netbeans.lib.awtextra.AbsoluteConstraints(1370, 48, 108, 38));

        btnPrevisualizarPedido = new javax.swing.JButton("Previsualizar");
        btnPrevisualizarPedido.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        btnPrevisualizarPedido.setToolTipText("Pre-visualizar ticket en pantalla (opcional - puede imprimir desde el visor)");
        btnPrevisualizarPedido.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        btnPrevisualizarPedido.setEnabled(false);
        if (urlLupa != null) {
            btnPrevisualizarPedido.setIcon(new javax.swing.ImageIcon(urlLupa));
        }
        btnPrevisualizarPedido.addActionListener(this::btnPrevisualizarPedidoActionPerformed);
        jPanel25.add(btnPrevisualizarPedido, new org.netbeans.lib.awtextra.AbsoluteConstraints(821, 440, 145, 40));

        javax.swing.JLabel lblDestinoFinalizar = new javax.swing.JLabel("Salida:");
        lblDestinoFinalizar.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        jPanel25.add(lblDestinoFinalizar, new org.netbeans.lib.awtextra.AbsoluteConstraints(420, 420, 60, 20));

        cbModoSalidaFinalizar = new javax.swing.JComboBox<>(Modelo.ModoSalidaTicket.values());
        cbModoSalidaFinalizar.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 11));
        cbModoSalidaFinalizar.setToolTipText("Modo de salida del comprobante (Tickera térmica, PDF o PDF24 Creator)");
        cbModoSalidaFinalizar.addActionListener(e -> {
            if (!sincronizandoModoSalida && cbModoSalidaFinalizar.getSelectedItem() instanceof Modelo.ModoSalidaTicket m) {
                cambiarModoSalidaGlobal(m);
            }
        });
        jPanel25.add(cbModoSalidaFinalizar, new org.netbeans.lib.awtextra.AbsoluteConstraints(420, 442, 205, 36));

        TablePedidos.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                int viewRow = TablePedidos.getSelectedRow();
                if (viewRow >= 0) {
                    int modelRow = TablePedidos.convertRowIndexToModel(viewRow);
                    Object idObj = TablePedidos.getModel().getValueAt(modelRow, 0);
                    txtIdHistorialPedido.setText(idObj != null ? idObj.toString() : "");
                    int colEstado = TablePedidos.getModel() instanceof javax.swing.table.DefaultTableModel dtm
                            ? dtm.findColumn("Estado") : -1;
                    if (colEstado < 0) colEstado = 6;
                    Object estadoObj = TablePedidos.getModel().getValueAt(modelRow, colEstado);
                    boolean finalizado = "FINALIZADO".equals(estadoObj);
                    boolean esAnulado = "ANULADO".equals(estadoObj);
                    boolean esPendiente = "PENDIENTE".equals(estadoObj) || "CUENTA".equals(estadoObj);
                    if (btnCobrarHistorialModal != null) {
                        btnCobrarHistorialModal.setEnabled(esPendiente && politicaAcceso.permite(PoliticaAcceso.Accion.COBRAR_PEDIDOS));
                    }
                    btnPdfPedido.setEnabled(finalizado);
                    if (btnReimprimirHistorial != null) {
                        btnReimprimirHistorial.setEnabled(finalizado);
                    }
                    if (btnPrevisualizarHistorial != null) {
                        btnPrevisualizarHistorial.setEnabled(finalizado);
                    }
                    if (btnReimprimirComandaHistorial != null) {
                        btnReimprimirComandaHistorial.setEnabled(
                                politicaAcceso.permite(PoliticaAcceso.Accion.CONSULTAR_HISTORIAL));
                    }
                    if (btnPrevisualizarPedido != null) {
                        btnPrevisualizarPedido.setEnabled(finalizado);
                    }
                    if (btnAnularPedido != null) {
                        btnAnularPedido.setEnabled(politicaAcceso.permite(PoliticaAcceso.Accion.CONSULTAR_HISTORIAL) && !esAnulado);
                    }
                    if (btnAuditoriaPedido != null) {
                        btnAuditoriaPedido.setEnabled(true);
                    }
                } else {
                    btnPdfPedido.setEnabled(false);
                    if (btnReimprimirHistorial != null) {
                        btnReimprimirHistorial.setEnabled(false);
                    }
                    if (btnPrevisualizarHistorial != null) {
                        btnPrevisualizarHistorial.setEnabled(false);
                    }
                    if (btnReimprimirComandaHistorial != null) {
                        btnReimprimirComandaHistorial.setEnabled(false);
                    }
                    if (btnAnularPedido != null) {
                        btnAnularPedido.setEnabled(politicaAcceso.permite(PoliticaAcceso.Accion.CONSULTAR_HISTORIAL));
                    }
                    if (btnCobrarHistorialModal != null) {
                        btnCobrarHistorialModal.setEnabled(false);
                    }
                    if (btnAuditoriaPedido != null) {
                        btnAuditoriaPedido.setEnabled(false);
                    }
                }
            }
        });

        // El refresco del tab Historial (índice 5) se unifica en el ChangeListener principal vía refrescarVistaVisible.

        // Configuración de RIF venezolano
        jLabel27.setText("RIF");

        // Panel de logo/icono en pestaña 6 (Datos de la Empresa)
        javax.swing.JPanel panelLogoConfig = new javax.swing.JPanel();
        panelLogoConfigRef = panelLogoConfig;
        panelLogoConfig.setBackground(new java.awt.Color(245, 245, 245));
        panelLogoConfig.setLayout(new org.netbeans.lib.awtextra.AbsoluteLayout());

        lblLogoPreview = new javax.swing.JLabel();
        lblLogoPreview.setHorizontalAlignment(javax.swing.SwingConstants.CENTER);
        lblLogoPreview.setBorder(javax.swing.BorderFactory.createLineBorder(new java.awt.Color(180, 180, 180), 1));
        panelLogoConfig.add(lblLogoPreview, new org.netbeans.lib.awtextra.AbsoluteConstraints(180, 20, 220, 150));

        javax.swing.JLabel lblInfoLogo = new javax.swing.JLabel(
                "<html><center>Personaliza el logo que aparecerá en los tickets PDF, facturas y barra del sistema.</center></html>");
        lblInfoLogo.setHorizontalAlignment(javax.swing.SwingConstants.CENTER);
        panelLogoConfig.add(lblInfoLogo, new org.netbeans.lib.awtextra.AbsoluteConstraints(30, 185, 520, 30));

        javax.swing.JLabel lblRutaLogo = new javax.swing.JLabel("Ruta de la imagen:");
        lblRutaLogo.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        panelLogoConfig.add(lblRutaLogo, new org.netbeans.lib.awtextra.AbsoluteConstraints(40, 225, 200, 25));

        txtRutaLogo = new javax.swing.JTextField();
        txtRutaLogo.setEditable(false);
        txtRutaLogo.setBackground(new java.awt.Color(255, 255, 255));
        panelLogoConfig.add(txtRutaLogo, new org.netbeans.lib.awtextra.AbsoluteConstraints(40, 255, 500, 30));

        btnCambiarLogo = new javax.swing.JButton("Cambiar Logo / Ícono...");
        btnCambiarLogo.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        IconosSistema.aplicarAdaptativo(btnCambiarLogo, IconosSistema.Tipo.LOGO, 18);
        btnCambiarLogo.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        btnCambiarLogo.addActionListener(e -> seleccionarNuevoLogo());
        panelLogoConfig.add(btnCambiarLogo, new org.netbeans.lib.awtextra.AbsoluteConstraints(55, 310, 210, 40));

        btnRestablecerLogo = new javax.swing.JButton("Restablecer Predeterminado");
        btnRestablecerLogo.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        IconosSistema.aplicarAdaptativo(btnRestablecerLogo, IconosSistema.Tipo.REFRESCAR, 16);
        btnRestablecerLogo.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        btnRestablecerLogo.addActionListener(e -> {
            txtRutaLogo.setText("");
            actualizarLogoEIcono(null);
        });
        panelLogoConfig.add(btnRestablecerLogo, new org.netbeans.lib.awtextra.AbsoluteConstraints(280, 310, 235, 40));

        // Pestaña de Impresión y Salida de Tickets
        javax.swing.JPanel panelImpresionConfig = new javax.swing.JPanel(null);
        panelImpresionConfigRef = panelImpresionConfig;
        panelImpresionConfig.setBackground(new java.awt.Color(245, 245, 245));

        javax.swing.JLabel lblImpTit = new javax.swing.JLabel("Impresora de Tickets (Windows 11 / Sistema):");
        lblImpTit.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        lblImpTit.setBounds(30, 20, 350, 22);
        panelImpresionConfig.add(lblImpTit);

        cbImpresorasConfig = new javax.swing.JComboBox<>();
        cbImpresorasConfig.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 12));
        cbImpresorasConfig.setBounds(30, 45, 360, 32);
        
        panelImpresionConfig.add(cbImpresorasConfig);

        btnRefrescarImpresoras = new javax.swing.JButton("Actualizar");
        btnRefrescarImpresoras.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        btnRefrescarImpresoras.setMargin(new java.awt.Insets(4, 10, 4, 10));
        btnRefrescarImpresoras.setBounds(400, 43, 120, 36);
        btnRefrescarImpresoras.setToolTipText("Escanear impresoras físicas y virtuales instaladas en Windows");
        btnRefrescarImpresoras.addActionListener(e -> {
            String sel = (cbImpresorasConfig.getSelectedItem() != null) ? cbImpresorasConfig.getSelectedItem().toString() : "DEFAULT";
            refrescarImpresorasEnCombo(sel);
            mostrarAvisoEnBanda("Impresoras actualizadas (" + (cbImpresorasConfig.getItemCount() - 1) + " detectadas)");
        });
        panelImpresionConfig.add(btnRefrescarImpresoras);

        javax.swing.JLabel lblModoTit = new javax.swing.JLabel("Modo de Salida Predeterminado:");
        lblModoTit.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        lblModoTit.setBounds(30, 95, 350, 22);
        panelImpresionConfig.add(lblModoTit);

        cbModoSalidaConfig = new javax.swing.JComboBox<>(Modelo.ModoSalidaTicket.values());
        cbModoSalidaConfig.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 12));
        cbModoSalidaConfig.setBounds(30, 120, 360, 32);
        
        panelImpresionConfig.add(cbModoSalidaConfig);

        chkImprimirLogoTicket = new javax.swing.JCheckBox("Imprimir Logo en Tickera de 80 mm");
        chkImprimirLogoTicket.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        chkImprimirLogoTicket.setSelected(true);
        chkImprimirLogoTicket.setOpaque(false);
        chkImprimirLogoTicket.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        chkImprimirLogoTicket.setToolTipText("Si se desmarca, los tickets y cierres de caja saldrán solo con texto limpio, ahorrando papel y tiempo");
        chkImprimirLogoTicket.setBounds(30, 160, 440, 26);
        panelImpresionConfig.add(chkImprimirLogoTicket);

        chkImprimirComandaCocina = new javax.swing.JCheckBox("Imprimir Comanda al Enviar a Cocina");
        chkImprimirComandaCocina.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        chkImprimirComandaCocina.setSelected(true);
        chkImprimirComandaCocina.setOpaque(false);
        chkImprimirComandaCocina.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        chkImprimirComandaCocina.setToolTipText("Habilita o deshabilita la emisión automática de la comanda de cocina al enviar pedidos");
        chkImprimirComandaCocina.setBounds(30, 188, 440, 26);
        panelImpresionConfig.add(chkImprimirComandaCocina);

        chkPantallaCocina = new javax.swing.JCheckBox("Habilitar Pantalla Digital de Cocina (KDS Tablet)");
        chkPantallaCocina.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        chkPantallaCocina.setSelected(true);
        chkPantallaCocina.setOpaque(false);
        chkPantallaCocina.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        chkPantallaCocina.setToolTipText("Habilita la pantalla web táctil para tablet de cocina en /cocina (Kitchen Display System con alertas y tiempos en vivo)");
        chkPantallaCocina.setBounds(30, 216, 440, 26);
        panelImpresionConfig.add(chkPantallaCocina);

        chkImprimirComandaLocal = new javax.swing.JCheckBox("Imprimir Comanda desde esta Terminal (Monolito/Swing)");
        chkImprimirComandaLocal.setName("chkImprimirComandaLocal");
        chkImprimirComandaLocal.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        chkImprimirComandaLocal.setSelected(false);
        chkImprimirComandaLocal.setOpaque(false);
        chkImprimirComandaLocal.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        chkImprimirComandaLocal.setToolTipText("En modo remoto, si está activo el backend solo registra la marcha y esta terminal la imprime con la IP/puerto de cocina o la impresora local");
        chkImprimirComandaLocal.setBounds(30, 244, 500, 26);
        panelImpresionConfig.add(chkImprimirComandaLocal);

        javax.swing.JLabel lblImpresoraCocinaTit = new javax.swing.JLabel("Impresora de Cocina (TCP RAW / IP y Puerto):");
        lblImpresoraCocinaTit.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        lblImpresoraCocinaTit.setBounds(30, 278, 480, 20);
        panelImpresionConfig.add(lblImpresoraCocinaTit);

        txtImpresoraCocinaIp = new javax.swing.JTextField();
        txtImpresoraCocinaIp.setName("txtImpresoraCocinaIp");
        txtImpresoraCocinaIp.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 12));
        txtImpresoraCocinaIp.setBackground(COLOR_TIFFANY);
        txtImpresoraCocinaIp.setForeground(COLOR_TEXTO_INPUT);
        txtImpresoraCocinaIp.setBounds(30, 300, 250, 30);
        txtImpresoraCocinaIp.setToolTipText("IP o host de la impresora térmica de cocina; deje vacío para usar la impresora local del sistema");
        panelImpresionConfig.add(txtImpresoraCocinaIp);

        txtImpresoraCocinaPuerto = new javax.swing.JTextField();
        txtImpresoraCocinaPuerto.setName("txtImpresoraCocinaPuerto");
        txtImpresoraCocinaPuerto.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 12));
        txtImpresoraCocinaPuerto.setBackground(COLOR_TIFFANY);
        txtImpresoraCocinaPuerto.setForeground(COLOR_TEXTO_INPUT);
        txtImpresoraCocinaPuerto.setBounds(300, 300, 80, 30);
        txtImpresoraCocinaPuerto.setToolTipText("Puerto TCP RAW de la impresora de cocina (por defecto 9100)");
        panelImpresionConfig.add(txtImpresoraCocinaPuerto);

        javax.swing.JLabel lblImpresoraCocinaAyuda = new javax.swing.JLabel("IP vacía = impresora local del sistema (Impresora de Tickets)");
        lblImpresoraCocinaAyuda.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 11));
        lblImpresoraCocinaAyuda.setForeground(new java.awt.Color(70, 70, 70));
        lblImpresoraCocinaAyuda.setBounds(30, 334, 480, 18);
        panelImpresionConfig.add(lblImpresoraCocinaAyuda);

        javax.swing.JLabel lblIndicacionesCocina = new javax.swing.JLabel("Indicaciones rápidas de cocina (una por línea, máx. 20):");
        lblIndicacionesCocina.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        lblIndicacionesCocina.setBounds(30, 362, 480, 20);
        panelImpresionConfig.add(lblIndicacionesCocina);

        txtIndicacionesCocina = new javax.swing.JTextArea();
        txtIndicacionesCocina.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 12));
        txtIndicacionesCocina.setLineWrap(true);
        txtIndicacionesCocina.setWrapStyleWord(true);
        txtIndicacionesCocina.setBackground(COLOR_TIFFANY);
        txtIndicacionesCocina.setForeground(COLOR_TEXTO_INPUT);
        txtIndicacionesCocina.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new java.awt.Color(180, 180, 180)),
                BorderFactory.createEmptyBorder(4, 6, 4, 6)));
        javax.swing.JScrollPane scrollIndicaciones = new javax.swing.JScrollPane(txtIndicacionesCocina);
        scrollIndicaciones.setBounds(30, 384, 480, 120);
        scrollIndicaciones.setVerticalScrollBarPolicy(javax.swing.ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED);
        scrollIndicaciones.setHorizontalScrollBarPolicy(javax.swing.ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        panelImpresionConfig.add(scrollIndicaciones);

        btnProbarImpresion = new javax.swing.JButton("Probar Impresión de Ticket");
        btnProbarImpresion.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        IconosSistema.aplicarAdaptativo(btnProbarImpresion, IconosSistema.Tipo.IMPRIMIR, 18);
        btnProbarImpresion.setBounds(30, 512, 250, 34);
        btnProbarImpresion.setToolTipText("Enviar un ticket de prueba usando la impresora y modo seleccionados");
        btnProbarImpresion.addActionListener(e -> probarImpresionTicket());
        panelImpresionConfig.add(btnProbarImpresion);

        javax.swing.JTextArea txtInfoModos = AjusteTextoUi.crearTextoEnvolvente(
                "• Tickera Térmica (Directa 80mm): Emisión rápida y silenciosa a la impresora física.\n"
                + "• Archivo PDF: Genera el ticket y abre el visor predeterminado para guardar/ver.\n"
                + "• PDF24 Creator: Envía a la impresora virtual PDF24 o abre su asistente para enviar por WhatsApp, correo o guardar con calidad.\n"
                + "Nota: Si 'PDF24' no está instalado en este equipo, el sistema abrirá automáticamente el visor PDF estándar.",
                new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 11),
                new java.awt.Color(70, 70, 70));
        txtInfoModos.setBounds(30, 552, 480, 200);
        panelImpresionConfig.add(txtInfoModos);

        javax.swing.JLabel lblModoCobroTit = new javax.swing.JLabel("Pantalla de cobro predeterminada (A / B / C):");
        lblModoCobroTit.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        lblModoCobroTit.setBounds(30, 762, 480, 22);
        panelImpresionConfig.add(lblModoCobroTit);

        cbModoCobroConfig = new javax.swing.JComboBox<>(NOMBRES_MODOS_COBRO);
        cbModoCobroConfig.setName("cbModoCobroConfig");
        cbModoCobroConfig.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 12));
        cbModoCobroConfig.setSelectedIndex(indiceModoCobro(modoCobroActual));
        cbModoCobroConfig.setToolTipText("Elige la pantalla con la que abre el cobro: A Clásica, B Multimétodo (por defecto) o C Grilla POS");
        cbModoCobroConfig.setBounds(30, 786, 420, 32);
        panelImpresionConfig.add(cbModoCobroConfig);

        chkPorLimpiarMesas = new javax.swing.JCheckBox("Marcar mesas como 'Por limpiar' al cobrar (opcional)");
        chkPorLimpiarMesas.setName("chkPorLimpiarMesas");
        chkPorLimpiarMesas.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        chkPorLimpiarMesas.setSelected(false);
        chkPorLimpiarMesas.setOpaque(false);
        chkPorLimpiarMesas.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        chkPorLimpiarMesas.setToolTipText("Si se activa, al cobrar una mesa (y sus anexas) pasará a estado gris 'Por limpiar' hasta marcarla lista");
        chkPorLimpiarMesas.setBounds(30, 828, 480, 26);
        panelImpresionConfig.add(chkPorLimpiarMesas);

        javax.swing.JLabel lblAlertasRotacionTit = new javax.swing.JLabel("Alertas de rotación de mesas (min; 0 desactiva):");
        lblAlertasRotacionTit.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        lblAlertasRotacionTit.setBounds(30, 862, 480, 20);
        panelImpresionConfig.add(lblAlertasRotacionTit);

        javax.swing.JLabel lblAlertaEsp = new javax.swing.JLabel("Espera alta (min):");
        lblAlertaEsp.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 12));
        lblAlertaEsp.setBounds(30, 888, 125, 28);
        panelImpresionConfig.add(lblAlertaEsp);

        txtAlertaEsperaMin = new javax.swing.JTextField("45");
        txtAlertaEsperaMin.setName("txtAlertaEsperaMin");
        txtAlertaEsperaMin.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 12));
        txtAlertaEsperaMin.setBackground(COLOR_TIFFANY);
        txtAlertaEsperaMin.setForeground(COLOR_TEXTO_INPUT);
        txtAlertaEsperaMin.setBounds(158, 888, 70, 28);
        txtAlertaEsperaMin.setToolTipText("Minutos de permanencia antes de resaltar alerta ámbar (0 = desactivar)");
        panelImpresionConfig.add(txtAlertaEsperaMin);

        javax.swing.JLabel lblAlertaCta = new javax.swing.JLabel("Cuenta demorada (min):");
        lblAlertaCta.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 12));
        lblAlertaCta.setBounds(250, 888, 165, 28);
        panelImpresionConfig.add(lblAlertaCta);

        txtAlertaCuentaMin = new javax.swing.JTextField("15");
        txtAlertaCuentaMin.setName("txtAlertaCuentaMin");
        txtAlertaCuentaMin.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 12));
        txtAlertaCuentaMin.setBackground(COLOR_TIFFANY);
        txtAlertaCuentaMin.setForeground(COLOR_TEXTO_INPUT);
        txtAlertaCuentaMin.setBounds(418, 888, 70, 28);
        txtAlertaCuentaMin.setToolTipText("Minutos desde la pre-factura antes de resaltar alerta naranja (0 = desactivar)");
        panelImpresionConfig.add(txtAlertaCuentaMin);

        panelImpresionConfig.setPreferredSize(new java.awt.Dimension(540, 940));

        javax.swing.JScrollPane scrollImpresionConfig = new javax.swing.JScrollPane(panelImpresionConfig,
                javax.swing.JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
                javax.swing.JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        scrollImpresionConfig.setBorder(null);
        scrollImpresionConfig.getVerticalScrollBar().setUnitIncrement(16);

        javax.swing.JScrollPane scrollLogoConfig = new javax.swing.JScrollPane(panelLogoConfig,
                javax.swing.JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
                javax.swing.JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        scrollLogoConfig.setBorder(null);
        scrollLogoConfig.getVerticalScrollBar().setUnitIncrement(16);

        tabConfigDerecha = new javax.swing.JTabbedPane();
        tabConfigDerecha.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        tabConfigDerecha.addTab("Impresión y Cocina",
                IconosSistema.icono(IconosSistema.Tipo.IMPRIMIR, 16, IconosSistema.AZUL_PRIMARIO),
                scrollImpresionConfig);
        tabConfigDerecha.addTab("Logo e Ícono",
                IconosSistema.icono(IconosSistema.Tipo.LOGO, 16, IconosSistema.TEAL_MARCA),
                scrollLogoConfig);
        tabConfigDerecha.addTab("Base de Datos y Respaldos",
                IconosSistema.icono(IconosSistema.Tipo.RESPALDO, 16, IconosSistema.VERDE_PRIMARIO),
                crearScrollVerticalAnchoViewport(crearPanelRespaldoConfig()));
        tabConfigDerecha.addTab("Mesoneros",
                IconosSistema.icono(IconosSistema.Tipo.MESONERO, 16, IconosSistema.MORADO_CORTESIA),
                crearScrollVerticalAnchoViewport(crearPanelMesonerosConfig()));
        tabConfigDerecha.addTab("Roles y accesos",
                IconosSistema.icono(IconosSistema.Tipo.ROLES, 16, IconosSistema.AMBAR_ALERTA),
                crearPanelRolesAccesos());
        tabConfigDerecha.setEnabledAt(4, politicaAcceso.permite(PoliticaAcceso.Accion.GESTIONAR_ROLES_ACCESOS));

        jPanel7.add(tabConfigDerecha, new org.netbeans.lib.awtextra.AbsoluteConstraints(450, 60, 580, 490));

        lblFechaTasaConfig = new javax.swing.JLabel("");
        lblFechaTasaConfig.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 11));
        lblFechaTasaConfig.setForeground(new java.awt.Color(55, 65, 81));
        jPanel8.add(lblFechaTasaConfig, new org.netbeans.lib.awtextra.AbsoluteConstraints(10, 286, 260, 14));

        // Campos para configuración de Cliente Predeterminado en jPanel8
        javax.swing.JLabel lblCliDef = new javax.swing.JLabel("Cliente Predeterminado");
        lblCliDef.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        jPanel8.add(lblCliDef, new org.netbeans.lib.awtextra.AbsoluteConstraints(190, 310, 200, 20));

        txtClienteDefaultNombre = new javax.swing.JTextField();
        txtClienteDefaultNombre.setBackground(new java.awt.Color(255, 255, 255));
        jPanel8.add(txtClienteDefaultNombre, new org.netbeans.lib.awtextra.AbsoluteConstraints(190, 332, 220, 28));

        javax.swing.JLabel lblDocDef = new javax.swing.JLabel("Cédula / RIF Predeterminado");
        lblDocDef.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        jPanel8.add(lblDocDef, new org.netbeans.lib.awtextra.AbsoluteConstraints(10, 362, 200, 20));

        txtClienteDefaultDoc = new javax.swing.JTextField();
        txtClienteDefaultDoc.setBackground(new java.awt.Color(255, 255, 255));
        jPanel8.add(txtClienteDefaultDoc, new org.netbeans.lib.awtextra.AbsoluteConstraints(10, 382, 147, 28));

        // Retención de historial y purga en jPanel8
        lblRetencionConfig = new javax.swing.JLabel("Retención Historial (meses):");
        lblRetencionConfig.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        jPanel8.add(lblRetencionConfig, new org.netbeans.lib.awtextra.AbsoluteConstraints(215, 362, 195, 20));

        spMesesRetencion = new javax.swing.JSpinner(new javax.swing.SpinnerNumberModel(24, 1, 600, 1));
        spMesesRetencion.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 12));
        spMesesRetencion.setToolTipText("Cantidad de meses que se conservan los pedidos finalizados antes de purgar");
        spMesesRetencion.setEnabled(politicaAcceso.esAdministrador());
        jPanel8.add(spMesesRetencion, new org.netbeans.lib.awtextra.AbsoluteConstraints(215, 382, 120, 28));

        btnActualizarConfig.setBounds(15, 415, 185, 45);
        IconosSistema.aplicar(btnActualizarConfig, IconosSistema.Tipo.GUARDAR, 18, java.awt.Color.WHITE);
        botonSolido(btnActualizarConfig, IconosSistema.TEAL_MARCA, java.awt.Color.WHITE);

        btnPurgarHistorial = new javax.swing.JButton("Purgar Historial");
        btnPurgarHistorial.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        btnPurgarHistorial.setBackground(IconosSistema.ROJO_PELIGRO);
        btnPurgarHistorial.setForeground(java.awt.Color.WHITE);
        IconosSistema.aplicar(btnPurgarHistorial, IconosSistema.Tipo.ELIMINAR, 18, java.awt.Color.WHITE);
        btnPurgarHistorial.setToolTipText("Elimina pedidos finalizados anteriores al período de retención");
        btnPurgarHistorial.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        boolean esAdminRetencion = politicaAcceso.esAdministrador();
        btnPurgarHistorial.setVisible(esAdminRetencion);
        btnPurgarHistorial.setEnabled(esAdminRetencion);
        btnPurgarHistorial.addActionListener(e -> purgarHistorialPedidos());
        jPanel8.add(btnPurgarHistorial, new org.netbeans.lib.awtextra.AbsoluteConstraints(215, 422, 195, 45));

        jPanel8.setBackground(new java.awt.Color(241, 245, 249));
        javax.swing.border.Border bordeCampoConfig = javax.swing.BorderFactory.createCompoundBorder(
                javax.swing.BorderFactory.createLineBorder(new java.awt.Color(180, 192, 204), 1),
                javax.swing.BorderFactory.createEmptyBorder(2, 6, 2, 6));
        for (javax.swing.JTextField campo : new javax.swing.JTextField[]{
                txtRucConfig, txtNombreConfig, txtTelefonoConfig, txtDireccionConfig,
                txtTasaConfig, txtMensaje, txtIvaConfig, txtClienteDefaultNombre, txtClienteDefaultDoc}) {
            if (campo != null) {
                campo.setBackground(java.awt.Color.WHITE);
                campo.setForeground(IconosSistema.TEXTO_OSCURO);
                campo.setBorder(bordeCampoConfig);
            }
        }

        initConmutadorModosAtencion();
        initPanelMesasMejorado();
        initCabeceraMesaDirecta();
        initPanelAtencionSplit();
        initDashboardYClientes();
        initIvaPlatosYBarraSalas();
        initGestionUsuarios();
        initAcercaDe();

        if (politicaAcceso.esAdministrador() && panelDashboard != null) {
            int idxDashboard = jTabbedPane1.indexOfComponent(panelDashboard);
            if (idxDashboard >= 0) {
                jTabbedPane1.setEnabledAt(idxDashboard, true);
                jTabbedPane1.setSelectedIndex(idxDashboard);
            }
            cargarDashboardYClientes();
        }

        panelSalas();
        observarEdicionConfig();
        ListarConfig();
        cargarPreferenciaFiltroRapido();
        actualizarEstadoTasaUI();
        configurarTabCategorias();

        jTabbedPane1.addChangeListener(e -> {
            int idx = jTabbedPane1.getSelectedIndex();
            if (idx == -1) return;
            String title = jTabbedPane1.getTitleAt(idx);
            javax.swing.SwingUtilities.invokeLater(() -> refrescarVistaVisible(idx, title));
        });
        configurarObservadoresVistas();
        aplicarMedidaEstandarBotones(getContentPane(), new java.util.HashSet<>());
        aplicarEncabezados();
        configurarVentanaResponsiva();
        configurarTodasLasTablas(getContentPane());
        ocultarColumnasId(); // IDs fuera de la vista antes de repartir anchos (siguen en el modelo)
        configurarTablaSalasProporcional();
        configurarTablaUsuariosIgualitaria();
        configurarTablaHistorialProporcional();
        configurarTablaFinalizarProporcional();
        configurarColumnasProporcionales(tableMenu,
                new int[]{120, 50, 110, 100, 100, 60},
                new int[]{220, 50, 110, 100, 160, 60},
                new int[]{-1, 50, -1, -1, -1, 60});
        configurarColumnasProporcionales(tblTemPlatos,
                new int[]{150, 175},
                new int[]{200, 175},
                new int[]{-1, -1});
        configurarColumnasProporcionales(TablePlatos,
                new int[]{150, 110, 70},
                new int[]{220, 120, 80},
                new int[]{-1, -1, 90});
        configurarColumnasProporcionales(tableMesonerosConfig,
                new int[]{150, 100, 100, 90},
                new int[]{200, 110, 110, 100},
                new int[]{-1, 120, 120, 110});
        configurarColumnasProporcionales(tableTopPlatos,
                new int[]{120, 50, 80, 80},
                new int[]{250, 90, 130, 130},
                new int[]{-1, -1, -1, -1});
        configurarColumnasProporcionales(tableMesonerosDashboard,
                new int[]{120, 70, 80, 80},
                new int[]{250, 100, 130, 130},
                new int[]{-1, -1, -1, -1});
        configurarColumnasProporcionales(tableClientes,
                new int[]{100, 140, 100, 70, 90, 90},
                new int[]{110, 180, 110, 80, 100, 100},
                new int[]{120, -1, 120, 80, 110, 110});
        configurarColumnasProporcionales(tableFacturasCliente,
                new int[]{100, 100, 60, 90, 90, 100, 90},
                new int[]{110, 120, 70, 100, 100, 130, 100},
                new int[]{110, 120, 70, 100, 100, -1, 100});
        registrarPersistenciaAnchos();
        // tableMesonerosConfig y tablas del dashboard se configuran en sus constructores
        // (se crean despues de aplicarMejorasDeUX).
        configurarScrollHistorialResponsivo();
        crearCamposFacturacionRapida();
        configurarScrollFinalizarResponsivo();
        aplicarFondoTiffanyInputs(getContentPane());
        centrarTextoBarraLateral();
        estilizarBarraLateral();
        solidificarBotones(getContentPane());
        if (jTabbedPane1 != null) {
            jTabbedPane1.setUI(new javax.swing.plaf.basic.BasicTabbedPaneUI() {
                @Override
                protected int calculateTabAreaHeight(int tabPlacement, int horizRunCount, int maxTabHeight) {
                    return 0;
                }
                @Override
                protected int calculateTabAreaWidth(int tabPlacement, int vertRunCount, int maxTabWidth) {
                    return 0;
                }
                @Override
                protected void paintTabArea(java.awt.Graphics g, int tabPlacement, int selectedIndex) {
                    // La barra de ubicación (Breadcrumb) reemplaza la tira superior de pestañas
                }
            });
            inicializarBarraBreadcrumb();
            aplicarTitulosTabsContraste();
            jTabbedPane1.addChangeListener(e -> aplicarTitulosTabsContraste());
        }

        // Carga de catálogo diferida al final de la construcción de UI para garantizar modelos listos
        ListarPlatos(TablePlatos, "");
        ListarPlatos(tblTemPlatos, "");
        if (panelSplitScreen != null) {
            panelSplitScreen.refrescarPlatos(null);
        }
        reorganizarTomaDePedido();
        envolverFormulariosEnScrollParaEscala();
        aplicarAccesosInterfaz();
        EscalaTexto.addListener(listenerEscalaSistema);
        aplicarEscalaTextoSistema();
    }

    @Override
    public void dispose() {
        EscalaTexto.removeListener(listenerEscalaSistema);
        super.dispose();
    }

    private void envolverFormulariosEnScrollParaEscala() {
        if (jPanel4 != null && jPanel10 != null && scrollFichaSala == null) {
            jPanel4.remove(jPanel10);
            scrollFichaSala = crearScrollVerticalLimpio(jPanel10, 320, 460);
            jPanel4.add(scrollFichaSala, java.awt.BorderLayout.WEST);
            jPanel4.revalidate();
        }
        if (jPanel12 != null && jPanel15 != null && scrollFichaUsuario == null) {
            jPanel12.remove(jPanel15);
            scrollFichaUsuario = crearScrollVerticalLimpio(jPanel15, 320, 480);
            jPanel12.add(scrollFichaUsuario, java.awt.BorderLayout.WEST);
            jPanel12.revalidate();
        }
        if (jTabbedPane1 != null) {
            envolverTabEnScroll(jPanel25);
            envolverTabEnScroll(jPanel7);
        }
    }

    static javax.swing.JScrollPane crearScrollVerticalAnchoViewport(javax.swing.JComponent contenido) {
        ScrollableAnchoViewport host = new ScrollableAnchoViewport();
        host.add(contenido, java.awt.BorderLayout.CENTER);
        javax.swing.JScrollPane sp = new javax.swing.JScrollPane(host,
                javax.swing.JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
                javax.swing.JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        sp.setBorder(null);
        sp.setOpaque(false);
        sp.getViewport().setOpaque(false);
        sp.getVerticalScrollBar().setUnitIncrement(16);
        ScrollDestacado.instalar(sp);
        return sp;
    }

    private static final class ScrollableAnchoViewport extends javax.swing.JPanel implements javax.swing.Scrollable {
        ScrollableAnchoViewport() {
            super(new java.awt.BorderLayout());
            setOpaque(false);
        }
        @Override public java.awt.Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        @Override public int getScrollableUnitIncrement(java.awt.Rectangle visibleRect, int orientation, int direction) { return 16; }
        @Override public int getScrollableBlockIncrement(java.awt.Rectangle visibleRect, int orientation, int direction) {
            return orientation == javax.swing.SwingConstants.VERTICAL ? visibleRect.height : visibleRect.width;
        }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
        @Override public boolean getScrollableTracksViewportHeight() {
            return getParent() != null && getParent().getHeight() >= getPreferredSize().height;
        }
    }

    static javax.swing.JScrollPane crearScrollVerticalLimpio(javax.swing.JComponent contenido, int ancho, int alto) {
        javax.swing.JScrollPane sp = new javax.swing.JScrollPane(contenido,
                javax.swing.JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
                javax.swing.JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        sp.setBorder(null);
        sp.setOpaque(false);
        sp.getViewport().setOpaque(false);
        sp.getVerticalScrollBar().setUnitIncrement(16);
        sp.getHorizontalScrollBar().setUnitIncrement(16);
        sp.setPreferredSize(new java.awt.Dimension(ancho, alto));
        ScrollDestacado.instalar(sp);
        return sp;
    }

    private void envolverTabEnScroll(javax.swing.JPanel panelTab) {
        if (jTabbedPane1 == null || panelTab == null) {
            return;
        }
        int idx = jTabbedPane1.indexOfComponent(panelTab);
        if (idx < 0) {
            return;
        }
        javax.swing.JScrollPane sp = new javax.swing.JScrollPane(panelTab,
                javax.swing.JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
                javax.swing.JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        sp.setBorder(null);
        sp.getVerticalScrollBar().setUnitIncrement(16);
        sp.getHorizontalScrollBar().setUnitIncrement(16);
        jTabbedPane1.setComponentAt(idx, sp);
    }

    /** En AbsoluteLayout el ancho lo manda la constraint, no el preferredSize:
     *  se ensancha la constraint al ancho natural real del botón si no cabe. */
    private void ensancharBotonesLayoutAbsoluto(java.awt.Container contenedor,
            java.util.Set<java.awt.Component> excluidos) {
        if (contenedor == null) return;
        if (contenedor.getLayout() instanceof org.netbeans.lib.awtextra.AbsoluteLayout al) {
            try {
                java.lang.reflect.Field f = org.netbeans.lib.awtextra.AbsoluteLayout.class.getDeclaredField("constraints");
                f.setAccessible(true);
                @SuppressWarnings("unchecked")
                java.util.Map<java.awt.Component, org.netbeans.lib.awtextra.AbsoluteConstraints> mapa =
                        (java.util.Map<java.awt.Component, org.netbeans.lib.awtextra.AbsoluteConstraints>) f.get(al);
                for (java.awt.Component c : contenedor.getComponents()) {
                    if (!(c instanceof javax.swing.JButton boton) || excluidos.contains(c)
                            || boton.getText() == null || boton.getText().trim().length() <= 2) continue;
                    org.netbeans.lib.awtextra.AbsoluteConstraints ac = mapa.get(c);
                    if (ac == null) continue;
                    int necesario = AjusteTextoUi.anchoNecesario(boton);
                    if (necesario > ac.width) {
                        al.addLayoutComponent(boton, new org.netbeans.lib.awtextra.AbsoluteConstraints(
                                ac.x, ac.y, necesario, ac.height));
                    }
                }
            } catch (ReflectiveOperationException ignored) {
                // Sin reflexion disponible se conserva el layout original.
            }
        }
        for (java.awt.Component c : contenedor.getComponents()) {
            if (c instanceof java.awt.Container sub && !excluidos.contains(sub)) {
                ensancharBotonesLayoutAbsoluto(sub, excluidos);
            }
        }
    }

    private void aplicarEscalaTextoSistema() {
        for (ControlEscalaTexto ctrlEncabezado : controlesEscalaEncabezados) {
            ctrlEncabezado.actualizar();
        }
        EscalaTexto.aplicar(getContentPane());
        EscalaTexto.escalarContenedorCoordenadas(jPanel11);
        EscalaTexto.escalarContenedorCoordenadas(jPanel10);
        EscalaTexto.escalarContenedorCoordenadas(jPanel15);
        EscalaTexto.escalarContenedorCoordenadas(jPanel8);
        EscalaTexto.escalarContenedorCoordenadas(jPanel7);
        EscalaTexto.escalarContenedorCoordenadas(panelLogoConfigRef);
        EscalaTexto.escalarContenedorCoordenadas(panelImpresionConfigRef);
        if (chkImprimirComandaLocal != null) {
            chkImprimirComandaLocal.setEnabled(adaptadorConfigHttp != null);
            chkImprimirComandaLocal.setToolTipText(adaptadorConfigHttp != null
                    ? "En modo remoto, si está activo el backend solo registra la marcha y esta terminal la imprime con la IP/puerto de cocina o la impresora local"
                    : "En modo monolítico la comanda siempre se imprime desde esta aplicación");
        }
        // Tras escalar fuentes (bold + factor), registrar y re-medir botones (P1).
        // Los botones con wrapper propio del Split los gestiona PanelAtencionMesasSplit.
        java.util.Set<java.awt.Component> excluidosEscala = panelSplitScreen != null
                ? panelSplitScreen.botonesConWrapperPropio() : java.util.Set.of();
        aplicarMedidaEstandarBotones(getContentPane(), excluidosEscala);
        AjusteTextoUi.reajustarBotonesMarcados(getContentPane(), excluidosEscala);
        ensancharBotonesLayoutAbsoluto(getContentPane(), excluidosEscala);

        if (scrollFichaPlato != null) {
            int w = Math.min(540, EscalaTexto.tamano(356));
            scrollFichaPlato.setPreferredSize(new java.awt.Dimension(w, EscalaTexto.tamano(655)));
        }
        if (scrollFichaSala != null) {
            int w = Math.min(480, EscalaTexto.tamano(320));
            scrollFichaSala.setPreferredSize(new java.awt.Dimension(w, EscalaTexto.tamano(460)));
        }
        if (scrollFichaUsuario != null) {
            int w = Math.min(480, EscalaTexto.tamano(320));
            scrollFichaUsuario.setPreferredSize(new java.awt.Dimension(w, EscalaTexto.tamano(480)));
        }
        if (pnlBotonesCantidad != null) {
            ajustarBotonesTeclado(pnlBotonesCantidad);
        }
        if (pnlControlCantidad != null) {
            pnlControlCantidad.setPreferredSize(new java.awt.Dimension(EscalaTexto.tamano(180), EscalaTexto.tamano(40)));
        }
        if (btnMenosCantidad != null) {
            btnMenosCantidad.setPreferredSize(new java.awt.Dimension(EscalaTexto.tamano(56), EscalaTexto.tamano(36)));
        }
        if (btnMasCantidad != null) {
            btnMasCantidad.setPreferredSize(new java.awt.Dimension(EscalaTexto.tamano(56), EscalaTexto.tamano(36)));
        }
        if (txtCantidadManual != null) {
            txtCantidadManual.setMinimumSize(new java.awt.Dimension(EscalaTexto.tamano(40), EscalaTexto.tamano(28)));
        }
        if (tableMenu != null) {
            configurarColumnasProporcionales(tableMenu,
                    new int[]{EscalaTexto.tamano(120), EscalaTexto.tamano(50), EscalaTexto.tamano(110), EscalaTexto.tamano(100), EscalaTexto.tamano(90), EscalaTexto.tamano(60)},
                    new int[]{EscalaTexto.tamano(220), EscalaTexto.tamano(54), EscalaTexto.tamano(120), EscalaTexto.tamano(115), EscalaTexto.tamano(140), EscalaTexto.tamano(68)},
                    new int[]{-1, EscalaTexto.tamano(75), -1, -1, -1, EscalaTexto.tamano(90)});
        }
        if (tblTemPlatos != null) {
            configurarColumnasProporcionales(tblTemPlatos,
                    new int[]{EscalaTexto.tamano(140), EscalaTexto.tamano(155)},
                    new int[]{EscalaTexto.tamano(220), EscalaTexto.tamano(175)},
                    new int[]{-1, -1});
        }
        if (TablePlatos != null) {
            configurarColumnasProporcionales(TablePlatos,
                    new int[]{EscalaTexto.tamano(140), EscalaTexto.tamano(110), EscalaTexto.tamano(70)},
                    new int[]{EscalaTexto.tamano(220), EscalaTexto.tamano(135), EscalaTexto.tamano(85)},
                    new int[]{-1, -1, EscalaTexto.tamano(110)});
        }
        if (tableFinalizar != null && tableFinalizar.getColumnModel().getColumnCount() >= 5) {
            int[] maximos = {Integer.MAX_VALUE, EscalaTexto.tamano(65), Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE};
            int[] minimos = {EscalaTexto.tamano(150), EscalaTexto.tamano(50), EscalaTexto.tamano(95), EscalaTexto.tamano(105), EscalaTexto.tamano(60)};
            int[] preferidos = {EscalaTexto.tamano(220), EscalaTexto.tamano(56), EscalaTexto.tamano(135), EscalaTexto.tamano(145), EscalaTexto.tamano(85)};
            for (int i = 0; i < 5; i++) {
                tableFinalizar.getColumnModel().getColumn(i).setMaxWidth(maximos[i]);
                tableFinalizar.getColumnModel().getColumn(i).setMinWidth(minimos[i]);
                tableFinalizar.getColumnModel().getColumn(i).setPreferredWidth(preferidos[i]);
            }
        }
        // Re-escalar alto de campos de Mesoneros cuando cambia la escala en caliente (H5).
        for (javax.swing.JComponent campo : camposMesoneroEscala) {
            java.awt.Dimension pref = campo.getPreferredSize();
            int wBase = campo.getClientProperty("ui.anchoBase") instanceof Integer wb ? wb : pref.width;
            campo.setPreferredSize(new java.awt.Dimension(wBase, EscalaTexto.tamano(28)));
        }
        reacomodarComponentes();
        ajustarScrollHistorial();
        ajustarScrollFinalizar();
        revalidate();
        repaint();
    }

    /**
     * Redistribuye la pestaña "Platos" (TOMA DE PEDIDO) en dos paneles
     * independientes con BorderLayout dentro de un JSplitPane horizontal:
     * izquierda (45%) la comanda de la mesa y derecha (55%) el catálogo con la
     * captura rápida. Los componentes conservan sus listeners; solo cambia su
     * contenedor, y el redimensionado lo calcula Swing (sin bounds manuales).
     */
    private void reorganizarTomaDePedido() {
        if (jPanel23 == null || jPanel24 == null || tableMenu == null
                || jScrollPane11 == null || jScrollPane10 == null) {
            return;
        }
        jPanel23.removeAll();
        jPanel24.removeAll();

        // ── Columna izquierda: COMANDA DE LA MESA ──────────────────────────
        javax.swing.JPanel comanda = new javax.swing.JPanel(new java.awt.BorderLayout(0, 6));
        comanda.setOpaque(false);
        comanda.setBorder(javax.swing.BorderFactory.createEmptyBorder(6, 8, 6, 4));

        javax.swing.JPanel comandaNorte = new javax.swing.JPanel();
        comandaNorte.setOpaque(false);
        comandaNorte.setLayout(new javax.swing.BoxLayout(comandaNorte, javax.swing.BoxLayout.Y_AXIS));

        javax.swing.JPanel filaMesonero = new javax.swing.JPanel(new java.awt.BorderLayout());
        filaMesonero.setOpaque(false);
        filaMesonero.add(pnlMesoneroPedido, java.awt.BorderLayout.WEST);
        comandaNorte.add(filaMesonero);

        javax.swing.JPanel filaComentario = new javax.swing.JPanel(new java.awt.BorderLayout(6, 0));
        filaComentario.setOpaque(false);
        filaComentario.add(jLabel6, java.awt.BorderLayout.WEST);
        jScrollPane12.setPreferredSize(new java.awt.Dimension(10, 48)); // comentario compacto de 2 líneas
        filaComentario.add(jScrollPane12, java.awt.BorderLayout.CENTER);
        comandaNorte.add(filaComentario);
        comanda.add(comandaNorte, java.awt.BorderLayout.NORTH);

        comanda.add(jScrollPane11, java.awt.BorderLayout.CENTER);

        // WrapLayout evita colisión WEST/EAST entre Quitar y Total/Realizar Pedido a 150 % (P2).
        javax.swing.JPanel comandaSur = new javax.swing.JPanel(new WrapLayout(java.awt.FlowLayout.RIGHT, 8, 4));
        comandaSur.setOpaque(false);
        comandaSur.add(btnEliminarTempPlato);
        comandaSur.add(jLabel11);
        comandaSur.add(totalMenu);
        comandaSur.add(btnGenerarPedido);
        comanda.add(comandaSur, java.awt.BorderLayout.SOUTH);

        // ── Columna derecha: CATÁLOGO Y CAPTURA ────────────────────────────
        javax.swing.JPanel catalogo = new javax.swing.JPanel(new java.awt.BorderLayout(0, 6));
        catalogo.setOpaque(false);
        catalogo.setBorder(javax.swing.BorderFactory.createEmptyBorder(6, 4, 6, 8));

        javax.swing.JPanel catalogoNorte = new javax.swing.JPanel(new java.awt.BorderLayout(6, 0));
        catalogoNorte.setOpaque(false);
        catalogoNorte.add(new javax.swing.JLabel(" Buscar:"), java.awt.BorderLayout.WEST);
        catalogoNorte.add(txtBuscarPlato, java.awt.BorderLayout.CENTER);
        javax.swing.JPanel accionesBuscar = new javax.swing.JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 4, 0));
        accionesBuscar.setOpaque(false);
        accionesBuscar.add(btnLimpiarBuscar);
        accionesBuscar.add(chkFiltroRapido);
        catalogoNorte.add(accionesBuscar, java.awt.BorderLayout.EAST);
        catalogo.add(catalogoNorte, java.awt.BorderLayout.NORTH);

        jPanel24.setLayout(new java.awt.BorderLayout());
        jPanel24.add(jScrollPane10, java.awt.BorderLayout.CENTER);
        catalogo.add(jPanel24, java.awt.BorderLayout.CENTER);

        javax.swing.JPanel catalogoSur = new javax.swing.JPanel(new java.awt.BorderLayout(8, 0));
        catalogoSur.setOpaque(false);
        // Una sola fila: [- 1 +] y teclado 1-10 juntos a la izquierda, Agregar a la
        // derecha; libera el alto que antes ocupaba el apilado vertical.
        pnlBotonesCantidad.setLayout(new WrapLayout(java.awt.FlowLayout.LEFT, 6, 0));
        catalogoSur.add(pnlBotonesCantidad, java.awt.BorderLayout.CENTER);
        javax.swing.JPanel filaAgregar = new javax.swing.JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.RIGHT, 4, 0));
        filaAgregar.setOpaque(false);
        filaAgregar.add(btnAddPlato);
        filaAgregar.add(jButton2);
        catalogoSur.add(filaAgregar, java.awt.BorderLayout.EAST);
        catalogo.add(catalogoSur, java.awt.BorderLayout.SOUTH);

        // ── División horizontal responsiva 45/55 ────────────────────────────
        javax.swing.JSplitPane division = new javax.swing.JSplitPane(
                javax.swing.JSplitPane.HORIZONTAL_SPLIT, comanda, catalogo);
        division.setResizeWeight(0.45);
        division.setContinuousLayout(true);
        division.setBorder(null);
        division.setDividerSize(8);

        jPanel23.setLayout(new java.awt.BorderLayout());
        jPanel23.add(division, java.awt.BorderLayout.CENTER);

        // Campos de mesa internos: siguen en la jerarquía sin ocupar espacio.
        javax.swing.JPanel camposOcultos = new javax.swing.JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 0, 0));
        camposOcultos.setOpaque(false);
        camposOcultos.setPreferredSize(new java.awt.Dimension(0, 0));
        camposOcultos.add(txtTempIdSala);
        camposOcultos.add(txtTempNumMesa);
        jPanel23.add(camposOcultos, java.awt.BorderLayout.SOUTH);

        // Alturas y anchos de la tabla del pedido según la propuesta.
        tableMenu.setRowHeight(30);
        tableMenu.setAutoResizeMode(javax.swing.JTable.AUTO_RESIZE_SUBSEQUENT_COLUMNS);
        // Preferidas acotadas: el JTabbedPane entrega a la página su alto preferido
        // cuando excede el área visible; con estas el Split cabe y los SOUTH se ven.
        jScrollPane11.setPreferredSize(new java.awt.Dimension(420, 200));
        jScrollPane10.setPreferredSize(new java.awt.Dimension(420, 240));

        jPanel23.revalidate();
        jPanel23.repaint();
        ajustarBotonesTeclado(pnlBotonesCantidad);
        // Campo de cantidad protegido: los botones -/+ no lo desplazan (2 digitos).
        if (pnlControlCantidad != null) {
            pnlControlCantidad.setPreferredSize(new java.awt.Dimension(180, 40));
        }
        if (btnMenosCantidad != null) {
            btnMenosCantidad.setPreferredSize(new java.awt.Dimension(69, 36));
        }
        if (btnMasCantidad != null) {
            btnMasCantidad.setPreferredSize(new java.awt.Dimension(69, 36));
        }
        if (txtCantidadManual != null) {
            txtCantidadManual.setMinimumSize(new java.awt.Dimension(34, 28));
        }
        javax.swing.SwingUtilities.invokeLater(() -> division.setDividerLocation(0.45));
    }

    /**
     * Dimensiona cada botón del teclado de captura según las métricas reales de
     * su texto: con un tamaño fijo, una fuente grande (LAF/DPI del equipo) deja
     * el texto fuera y el botón se pinta como "...".
     */
    private void ajustarBotonesTeclado(java.awt.Container contenedor) {
        for (java.awt.Component c : contenedor.getComponents()) {
            if (c instanceof javax.swing.JButton b && b.getText() != null && b.getText().trim().length() > 1) {
                // Solo botones con texto real (1-10): los glifos (-, +) conservan su
                // tamano para no comerse el campo de cantidad.
                java.awt.FontMetrics fm = b.getFontMetrics(b.getFont());
                java.awt.Insets m = b.getMargin();
                java.awt.Insets i = b.getInsets();
                int anchoTexto = Math.min(64,
                        fm.stringWidth(b.getText()) + m.left + m.right + i.left + i.right + 8);
                int altoTexto = Math.min(40, fm.getHeight() + m.top + m.bottom + i.top + i.bottom + 6);
                java.awt.Dimension actual = b.getPreferredSize();
                b.setPreferredSize(new java.awt.Dimension(
                        Math.max(actual.width, anchoTexto), Math.max(actual.height, altoTexto)));
            }
            if (c instanceof java.awt.Container sub) {
                ajustarBotonesTeclado(sub);
            }
        }
    }

    /**
     * Títulos de pestaña con color explícito (el L&F GTK ignora los UIManager de
     * TabbedPane y los deja tenues). Usa componentes de pestaña para no alterar el
     * título interno (los indexOfTab siguen funcionando). Seleccionada en verde
     * petróleo, resto en negro suave; se reaplica al cambiar de pestaña.
     */
    private void inicializarBarraBreadcrumb() {
        // La antigua fila de migas (pnlBreadcrumbUbicacion) se fusionó en el
        // encabezado de cada pantalla (Task 3, H3): título + descripción +
        // ControlEscalaTexto viven en envolverConEncabezado. Este método se
        // conserva como no-op porque el constructor ya lo invocaba.
    }

    private void actualizarBreadcrumbYMenuLateral(String titulo) {
        if (titulo == null) return;
        javax.swing.JButton activo = switch (titulo) {
            case "Atención Directa (Split)" -> btnAtencionDirecta;
            case "Panel", "Mesas", "Finalizar Pedido" -> btnInicio;
            case "Platos" -> modoPedidoRapido ? btnPedidoRapido : btnInicio;
            case "Catálogo de Platos" -> btnPlatos;
            case "Categorías" -> btnCategorias;
            case "Salas" -> btnSala;
            case "Historial Pedidos" -> btnVentas;
            case "Datos de la Empresa" -> btnConfig;
            case "Usuarios" -> btnUsuarios;
            case "Dashboard" -> btnDashboard;
            case "Acerca de" -> btnAcercaDe;
            default -> null;
        };
        javax.swing.JButton[] botonesMenu = {
            btnInicio, btnPedidoRapido, btnAtencionDirecta, btnPlatos, btnCategorias,
            btnSala, btnVentas, btnConfig, btnUsuarios, btnDashboard, btnInventario, btnAcercaDe
        };
        for (javax.swing.JButton b : botonesMenu) {
            if (b == null) continue;
            if (b == activo) {
                b.setBackground(new java.awt.Color(0, 102, 102));
                b.setBorder(javax.swing.BorderFactory.createMatteBorder(0, 4, 0, 0, new java.awt.Color(74, 222, 128)));
            } else {
                b.setBackground(new java.awt.Color(0, 0, 0));
                b.setBorder(javax.swing.UIManager.getBorder("Button.border"));
            }
        }
    }

    private void aplicarTitulosTabsContraste() {
        if (jTabbedPane1 == null) {
            return;
        }
        int sel = jTabbedPane1.getSelectedIndex();
        if (sel >= 0 && sel < jTabbedPane1.getTabCount()) {
            actualizarBreadcrumbYMenuLateral(jTabbedPane1.getTitleAt(sel));
        }
    }

    private static String obtenerIconoTab(String titulo) {
        if (titulo == null) return "";
        return switch (titulo) {
            case "Atención Directa (Split)" -> "⚡";
            case "Panel" -> "❖";
            case "Salas" -> "◫";
            case "Mesas" -> "▦";
            case "Platos" -> "✦";
            case "Catálogo de Platos", "Platos (Catálogo)" -> "☰";
            case "Finalizar Pedido" -> "✔";
            case "Historial Pedidos" -> "≡";
            case "Datos de la Empresa" -> "⚙";
            case "Usuarios" -> "♟";
            case "Dashboard" -> "▲";
            case "Categorías" -> "★";
            case "Acerca de" -> "ℹ";
            default -> "•";
        };
    }

    private static String obtenerTooltipTab(String titulo) {
        if (titulo == null) return "";
        return switch (titulo) {
            case "Atención Directa (Split)" -> "Punto de venta táctil: mapa de mesas y comanda en una sola pantalla";
            case "Panel" -> "Vista general de salas y mesas del restaurante";
            case "Salas" -> "Administración y configuración de salas del local";
            case "Mesas" -> "Mapa interactivo de mesas por sala";
            case "Platos" -> "Toma rápida de pedido y selección de productos";
            case "Catálogo de Platos", "Platos (Catálogo)" -> "Gestión del menú maestro, precios y clasificación fiscal";
            case "Finalizar Pedido" -> "Facturación, cobro y cierre de cuentas";
            case "Historial Pedidos" -> "Historial de ventas, reimpresiones y auditoría";
            case "Datos de la Empresa" -> "Configuración fiscal, impresoras, respaldos y mesoneros";
            case "Usuarios" -> "Gestión de operadores, roles y credenciales de acceso";
            case "Dashboard" -> "Panel de métricas, ventas del día y estadísticas";
            case "Categorías" -> "Organización de platos en categorías y favoritos";
            case "Acerca de" -> "Información del sistema, versión y licencias";
            default -> titulo;
        };
    }

    private void aplicarAccesosInterfaz() {
        if (jTabbedPane1 == null || politicaAcceso == null) return;
        jTabbedPane1.setEnabled(true);
        habilitarTab("Panel", PoliticaAcceso.Accion.CONSULTAR_SALAS);
        habilitarTab("Salas", PoliticaAcceso.Accion.CONSULTAR_SALAS);
        habilitarTab("Mesas", PoliticaAcceso.Accion.CONSULTAR_SALAS);
        habilitarTab("Platos", PoliticaAcceso.Accion.CONSULTAR_PLATOS);
        habilitarTab("Catálogo de Platos", PoliticaAcceso.Accion.GESTIONAR_PLATOS, PoliticaAcceso.Accion.CONSULTAR_PLATOS);
        habilitarTab("Finalizar Pedido", PoliticaAcceso.Accion.CONSULTAR_PEDIDOS_PENDIENTES,
                PoliticaAcceso.Accion.COBRAR_PEDIDOS, PoliticaAcceso.Accion.REGISTRAR_PEDIDOS);
        habilitarTab("Historial Pedidos", PoliticaAcceso.Accion.CONSULTAR_HISTORIAL);
        habilitarTab("Datos de la Empresa", PoliticaAcceso.Accion.EDITAR_CONFIGURACION);
        habilitarTab("Usuarios", PoliticaAcceso.Accion.GESTIONAR_USUARIOS);
        habilitarTab("Dashboard", PoliticaAcceso.Accion.EDITAR_CONFIGURACION);
        habilitarTab("Atención Directa (Split)", PoliticaAcceso.Accion.REGISTRAR_PEDIDOS,
                PoliticaAcceso.Accion.CONSULTAR_PEDIDOS_PENDIENTES,
                PoliticaAcceso.Accion.COBRAR_PEDIDOS, PoliticaAcceso.Accion.EDITAR_PEDIDOS_ABIERTOS);
        habilitarTab("Categorías", PoliticaAcceso.Accion.CONSULTAR_PLATOS);
        for (int i = 0; i < jTabbedPane1.getTabCount(); i++) {
            if ("Acerca de".equals(jTabbedPane1.getTitleAt(i))) {
                jTabbedPane1.setEnabledAt(i, true);
                break;
            }
        }

        if (btnSala != null) btnSala.setEnabled(politicaAcceso.permite(PoliticaAcceso.Accion.CONSULTAR_SALAS));
        if (btnPlatos != null) btnPlatos.setEnabled(politicaAcceso.permite(PoliticaAcceso.Accion.CONSULTAR_PLATOS));
        if (btnInventario != null) btnInventario.setEnabled(politicaAcceso.permite(PoliticaAcceso.Accion.CONSULTAR_PLATOS));
        if (btnVentas != null) btnVentas.setEnabled(politicaAcceso.permite(PoliticaAcceso.Accion.CONSULTAR_HISTORIAL));
        if (btnUsuarios != null) btnUsuarios.setEnabled(politicaAcceso.permite(PoliticaAcceso.Accion.GESTIONAR_USUARIOS));
        if (btnConfig != null) btnConfig.setEnabled(politicaAcceso.permite(PoliticaAcceso.Accion.EDITAR_CONFIGURACION)
                || politicaAcceso.permite(PoliticaAcceso.Accion.GESTIONAR_ROLES_ACCESOS));
        if (btnActualizarConfig != null) btnActualizarConfig.setEnabled(politicaAcceso.permite(PoliticaAcceso.Accion.EDITAR_CONFIGURACION));
        if (btnCategorias != null) btnCategorias.setEnabled(politicaAcceso.permite(PoliticaAcceso.Accion.CONSULTAR_PLATOS));
        if (btnAtencionDirecta != null) btnAtencionDirecta.setEnabled(algunaPermite(
                PoliticaAcceso.Accion.REGISTRAR_PEDIDOS, PoliticaAcceso.Accion.CONSULTAR_PEDIDOS_PENDIENTES,
                PoliticaAcceso.Accion.EDITAR_PEDIDOS_ABIERTOS, PoliticaAcceso.Accion.COBRAR_PEDIDOS));
        if (btnPedidoRapido != null) btnPedidoRapido.setEnabled(politicaAcceso.permite(PoliticaAcceso.Accion.REGISTRAR_PEDIDOS));
        if (btnAcercaDe != null) btnAcercaDe.setEnabled(true);

        boolean gestionarSalas = politicaAcceso.permite(PoliticaAcceso.Accion.GESTIONAR_SALAS);
        for (javax.swing.JButton boton : new javax.swing.JButton[]{btnRegistrarSala, btnActualizarSala, btnNuevoSala, btnEliminarSala}) {
            if (boton != null) boton.setEnabled(gestionarSalas);
        }
        if (txtNombreSala != null) txtNombreSala.setEnabled(gestionarSalas);
        if (txtMesas != null) txtMesas.setEnabled(gestionarSalas);

        boolean gestionarPlatos = politicaAcceso.permite(PoliticaAcceso.Accion.GESTIONAR_PLATOS);
        for (javax.swing.JButton boton : new javax.swing.JButton[]{btnGuardarPlato, btnEditarPlato, btnEliminarPlato, btnNuevoPlato}) {
            if (boton != null) boton.setEnabled(gestionarPlatos);
        }
        if (btnReactivarPlato != null) btnReactivarPlato.setEnabled(gestionarPlatos);
        if (txtNombrePlato != null) txtNombrePlato.setEnabled(gestionarPlatos);
        if (txtPrecioPlato != null) txtPrecioPlato.setEnabled(gestionarPlatos);
        if (chkFavoritoFicha != null) chkFavoritoFicha.setEnabled(gestionarPlatos);
        if (chkControlaStock != null) chkControlaStock.setEnabled(gestionarPlatos);
        boolean invActivo = gestionarPlatos && chkControlaStock != null && chkControlaStock.isSelected();
        if (txtStockMinimoPlato != null) txtStockMinimoPlato.setEnabled(invActivo);
        if (txtStockActualPlato != null) txtStockActualPlato.setEnabled(invActivo && !platoEditandoYaControlabaStock);

        boolean gestionarUsuarios = politicaAcceso.permite(PoliticaAcceso.Accion.GESTIONAR_USUARIOS);
        for (javax.swing.JButton boton : new javax.swing.JButton[]{btnIniciar, btnLimpiarUsuario, btnEstadoUsuario, btnEliminarUsuario}) {
            if (boton != null) boton.setEnabled(gestionarUsuarios);
        }
        for (javax.swing.JTextField campo : new javax.swing.JTextField[]{txtNombre, txtCorreo, txtPass}) {
            if (campo != null) campo.setEnabled(gestionarUsuarios);
        }
        if (cbxRol != null) cbxRol.setEnabled(gestionarUsuarios);

        if (btnFinalizar != null) btnFinalizar.setEnabled(politicaAcceso.permite(PoliticaAcceso.Accion.COBRAR_PEDIDOS));
        if (btnCierreParcial != null) btnCierreParcial.setEnabled(politicaAcceso.permite(PoliticaAcceso.Accion.GESTIONAR_CIERRE_CAJA));
        if (btnCierreTotal != null) btnCierreTotal.setEnabled(politicaAcceso.permite(PoliticaAcceso.Accion.GESTIONAR_CIERRE_CAJA));
        if (btnPurgarHistorial != null) btnPurgarHistorial.setEnabled(politicaAcceso.permite(PoliticaAcceso.Accion.PURGAR_HISTORIAL));

        if (jTabbedPane1.getSelectedIndex() < 0 || !jTabbedPane1.isEnabledAt(jTabbedPane1.getSelectedIndex())) {
            for (int i = 0; i < jTabbedPane1.getTabCount(); i++) {
                if (jTabbedPane1.isEnabledAt(i)) {
                    jTabbedPane1.setSelectedIndex(i);
                    break;
                }
            }
        }
        if (!politicaAcceso.esAdministrador()) {
            int idxSplit = jTabbedPane1.indexOfTab("Atención Directa (Split)");
            if (idxSplit >= 0 && jTabbedPane1.isEnabledAt(idxSplit) && jTabbedPane1.getSelectedIndex() == 0) {
                jTabbedPane1.setSelectedIndex(idxSplit);
            }
        }
    }

    private void habilitarTab(String titulo, PoliticaAcceso.Accion... acciones) {
        boolean permitido = algunaPermite(acciones);
        for (int i = 0; i < jTabbedPane1.getTabCount(); i++) {
            if (titulo.equals(jTabbedPane1.getTitleAt(i))) jTabbedPane1.setEnabledAt(i, permitido);
        }
    }

    private boolean algunaPermite(PoliticaAcceso.Accion... acciones) {
        for (PoliticaAcceso.Accion accion : acciones) {
            if (politicaAcceso.permite(accion)) return true;
        }
        return false;
    }

    /** Fuente base Segoe UI para los componentes que no traen fuente explicita (tablas, campos, combos). */
    private static void unificarFuentesBase() {
        javax.swing.plaf.FontUIResource base = new javax.swing.plaf.FontUIResource("Segoe UI", java.awt.Font.PLAIN, 12);
        javax.swing.plaf.FontUIResource baseNegrita = new javax.swing.plaf.FontUIResource("Segoe UI", java.awt.Font.BOLD, 12);
        String[] claves = {"Button.font", "Label.font", "Table.font", "TableHeader.font", "TextField.font",
                "PasswordField.font", "TextArea.font", "TextPane.font", "EditorPane.font",
                "ComboBox.font", "List.font", "Spinner.font", "CheckBox.font", "TabbedPane.font"};
        for (String clave : claves) {
            javax.swing.UIManager.put(clave, base);
        }
        javax.swing.UIManager.put("Button.font", baseNegrita);
        javax.swing.UIManager.put("TableHeader.font", baseNegrita);
        // Selección visible en celeste suave con texto negro para scanability.
        javax.swing.UIManager.put("Table.selectionBackground", new javax.swing.plaf.ColorUIResource(new java.awt.Color(184, 218, 240)));
        javax.swing.UIManager.put("Table.selectionForeground", new javax.swing.plaf.ColorUIResource(java.awt.Color.BLACK));
        // Pestañas legibles en cualquier tema del SO: texto oscuro sobre fondo claro.
        javax.swing.UIManager.put("TabbedPane.foreground", new javax.swing.plaf.ColorUIResource(new java.awt.Color(33, 33, 33)));
        javax.swing.UIManager.put("TabbedPane.background", new javax.swing.plaf.ColorUIResource(new java.awt.Color(232, 235, 239)));
        javax.swing.UIManager.put("TabbedPane.selected", new javax.swing.plaf.ColorUIResource(java.awt.Color.WHITE));
        javax.swing.UIManager.put("TabbedPane.focus", new javax.swing.plaf.ColorUIResource(new java.awt.Color(0, 102, 102)));
    }

    /** Tabla de salas proporcional: sin topes rígidos para permitir redimensionado manual persistido. */
    private void configurarTablaSalasProporcional() {
        if (tableSala == null || tableSala.getColumnModel().getColumnCount() < 2) {
            return;
        }
        tableSala.setAutoResizeMode(javax.swing.JTable.AUTO_RESIZE_ALL_COLUMNS);
        tableSala.getColumnModel().getColumn(0).setMinWidth(100);
        tableSala.getColumnModel().getColumn(0).setPreferredWidth(200);
        tableSala.getColumnModel().getColumn(1).setMinWidth(60);
        tableSala.getColumnModel().getColumn(1).setPreferredWidth(110);
        if (tableSala.getColumnModel().getColumnCount() > 2) {
            tableSala.getColumnModel().getColumn(2).setMinWidth(60);
            tableSala.getColumnModel().getColumn(2).setPreferredWidth(110);
        }
    }

    /** Fondo tiffany por defecto para los componentes de entrada creados despues (incluye dialogos). */
    private static void unificarFondosBase() {
        String[] claves = {"TextField.background", "PasswordField.background", "FormattedTextField.background",
                "TextArea.background", "TextPane.background", "EditorPane.background",
                "ComboBox.background", "Spinner.background", "List.background"};
        for (String clave : claves) {
            javax.swing.UIManager.put(clave, COLOR_TIFFANY);
        }
        String[] clavesTexto = {"TextField.foreground", "PasswordField.foreground", "FormattedTextField.foreground",
                "TextArea.foreground", "TextPane.foreground", "EditorPane.foreground",
                "ComboBox.foreground", "Spinner.foreground", "List.foreground"};
        for (String clave : clavesTexto) {
            javax.swing.UIManager.put(clave, COLOR_TEXTO_INPUT);
        }
    }

    /** Pinta de tiffany los campos de entrada y unifica su texto en un tono oscuro legible. */
    public static void aplicarFondoTiffanyInputs(java.awt.Container contenedor) {
        if (contenedor == null) {
            return;
        }
        for (java.awt.Component c : contenedor.getComponents()) {
            if (c instanceof javax.swing.JTextField campo) {
                campo.setBackground(COLOR_TIFFANY);
                normalizarTextoInput(campo);
            } else if (c instanceof javax.swing.JTextArea area) {
                // Los JTextArea no editables son texto informativo/envolvente (login,
                // Acerca de, Respaldos, Mesoneros): conservar su color/opacidad propios.
                if (area.isEditable()) {
                    area.setBackground(COLOR_TIFFANY);
                    normalizarTextoInput(area);
                }
            } else if (c instanceof javax.swing.JEditorPane panelTexto) {
                panelTexto.setBackground(COLOR_TIFFANY);
                normalizarTextoInput(panelTexto);
            } else if (c instanceof javax.swing.JComboBox<?> combo) {
                combo.setBackground(COLOR_TIFFANY);
                normalizarTextoInput(combo);
                java.awt.Component editor = combo.getEditor() != null ? combo.getEditor().getEditorComponent() : null;
                if (editor instanceof javax.swing.JComponent jc) {
                    jc.setBackground(COLOR_TIFFANY);
                    normalizarTextoInput(jc);
                }
            } else if (c instanceof javax.swing.JSpinner spinner) {
                if (spinner.getEditor() instanceof javax.swing.JSpinner.DefaultEditor ed) {
                    ed.getTextField().setBackground(COLOR_TIFFANY);
                    normalizarTextoInput(ed.getTextField());
                }
            }
            if (c instanceof java.awt.Container hijo) {
                aplicarFondoTiffanyInputs(hijo);
            }
        }
    }

    private static void normalizarTextoInput(javax.swing.JComponent comp) {
        comp.setForeground(COLOR_TEXTO_INPUT);
    }

    /** Tabla de usuarios: 4 columnas visibles repartiendose el ancho disponible con proporciones legibles. */
    private void configurarTablaUsuariosIgualitaria() {
        if (TableUsuarios == null || TableUsuarios.getColumnModel().getColumnCount() == 0) {
            return;
        }
        TableUsuarios.setAutoResizeMode(javax.swing.JTable.AUTO_RESIZE_ALL_COLUMNS);
        int cols = TableUsuarios.getColumnModel().getColumnCount();
        if (cols >= 4) {
            TableUsuarios.getColumnModel().getColumn(0).setMaxWidth(Integer.MAX_VALUE);
            TableUsuarios.getColumnModel().getColumn(0).setMinWidth(90);
            TableUsuarios.getColumnModel().getColumn(0).setPreferredWidth(140);

            TableUsuarios.getColumnModel().getColumn(1).setMaxWidth(Integer.MAX_VALUE);
            TableUsuarios.getColumnModel().getColumn(1).setMinWidth(110);
            TableUsuarios.getColumnModel().getColumn(1).setPreferredWidth(160);

            TableUsuarios.getColumnModel().getColumn(2).setMaxWidth(160);
            TableUsuarios.getColumnModel().getColumn(2).setMinWidth(90);
            TableUsuarios.getColumnModel().getColumn(2).setPreferredWidth(110);

            TableUsuarios.getColumnModel().getColumn(3).setMaxWidth(130);
            TableUsuarios.getColumnModel().getColumn(3).setMinWidth(80);
            TableUsuarios.getColumnModel().getColumn(3).setPreferredWidth(100);
        } else {
            for (int i = 0; i < cols; i++) {
                // Orden: maximo primero (setPreferredWidth recorta contra el maximo vigente).
                TableUsuarios.getColumnModel().getColumn(i).setMaxWidth(Integer.MAX_VALUE);
                TableUsuarios.getColumnModel().getColumn(i).setMinWidth(70);
                TableUsuarios.getColumnModel().getColumn(i).setPreferredWidth(150);
            }
        }
    }

    /** Tabla de historial: anchos por encabezado redimensionables por el usuario. */
    private void configurarTablaHistorialProporcional() {
        if (TablePedidos == null || TablePedidos.getColumnModel().getColumnCount() < 6) {
            return;
        }
        // Sin AUTO_RESIZE_ALL_COLUMNS: ese modo pelea con el redimensionado manual
        // por arrastre y, con topes, dejaba una columna fantasma a la derecha.
        TablePedidos.setAutoResizeMode(javax.swing.JTable.AUTO_RESIZE_OFF);
        // Anchos por encabezado (no por índice): la columna Id se oculta removiéndola
        // de la vista, y «Método de Pago» debe quedar visible —sin su ancho explícito
        // nacía empujada fuera de la ventana y Cortesía no se veía.
        java.util.Map<String, int[]> anchos = java.util.Map.of(
                "Id", new int[]{40, 60},
                "Sala", new int[]{110, 140},
                "Atendido", new int[]{120, 135},
                "N° Mesa", new int[]{70, 80},
                "Fecha", new int[]{130, 140},
                "Total", new int[]{110, 135},
                "Estado", new int[]{90, 100},
                "Método de Pago", new int[]{120, 135});
        for (int i = 0; i < TablePedidos.getColumnModel().getColumnCount(); i++) {
            javax.swing.table.TableColumn columna = TablePedidos.getColumnModel().getColumn(i);
            int[] par = anchos.get(String.valueOf(columna.getHeaderValue()));
            if (par == null) continue;
            columna.setMinWidth(par[0]);
            columna.setPreferredWidth(par[1]);
            columna.setMaxWidth(Integer.MAX_VALUE);
        }
    }

    /** El scroll del historial llena el panel con margenes fijos (proporcional al tamano de ventana). */
    private void configurarScrollHistorialResponsivo() {
        if (jPanel6 == null || jScrollPane5 == null) {
            return;
        }
        jPanel6.addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override
            public void componentResized(java.awt.event.ComponentEvent e) {
                ajustarScrollHistorial();
            }
        });
        ajustarScrollHistorial();
    }

    private void ajustarScrollHistorial() {
        int w = jPanel6.getWidth();
        int h = jPanel6.getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        // Una sola vez, al verse con ancho útil real: escalar los preferidos para
        // llenar el área visible (tope 1.5x). Después manda el arrastre del usuario.
        if (!historialAnchosEscalados && jPanel6.isShowing() && TablePedidos != null
                && TablePedidos.getColumnModel() != null) {
            int visible = jPanel6.getVisibleRect().width;
            if (visible <= 0) {
                javax.swing.JScrollPane externo = (javax.swing.JScrollPane) javax.swing.SwingUtilities.getAncestorOfClass(
                        javax.swing.JScrollPane.class, jPanel6);
                visible = externo != null ? externo.getViewport().getWidth()
                        : jPanel6.getParent() != null ? jPanel6.getParent().getWidth() : 0;
            }
            int suma = 0;
            for (int i = 0; i < TablePedidos.getColumnModel().getColumnCount(); i++) {
                suma += TablePedidos.getColumnModel().getColumn(i).getPreferredWidth();
            }
            if (visible > 0 && suma > 0) {
                double factor = Math.min(1.5, Math.max(1.0, (visible - 80) / (double) suma));
                if (factor > 1.0) {
                    for (int i = 0; i < TablePedidos.getColumnModel().getColumnCount(); i++) {
                        javax.swing.table.TableColumn columna = TablePedidos.getColumnModel().getColumn(i);
                        columna.setPreferredWidth(Math.max(columna.getMinWidth(),
                                (int) Math.round(columna.getPreferredWidth() * factor)));
                    }
                    // Solo se marca cuando realmente escaló: un primer resize angosto no debe quemar el intento.
                    historialAnchosEscalados = true;
                }
            }
        }
        // El scroll se dimensiona a la tabla (suma de anchos visibles + bordes/barra):
        // sin espacio fantasma a la derecha ni columnas estiradas por AUTO_RESIZE.
        int anchoTabla = 0;
        if (TablePedidos != null && TablePedidos.getColumnModel() != null) {
            for (int i = 0; i < TablePedidos.getColumnModel().getColumnCount(); i++) {
                anchoTabla += TablePedidos.getColumnModel().getColumn(i).getPreferredWidth();
            }
        }
        int anchoScroll = Math.max(300, Math.min(w - 80, anchoTabla + 32));
        EscalaTexto.escalarContenedorCoordenadas(jPanel6);
        int yTablaHist = EscalaTexto.tamano(90);
        if (jPanel6.getLayout() instanceof org.netbeans.lib.awtextra.AbsoluteLayout al) {
            al.addLayoutComponent(jScrollPane5, new org.netbeans.lib.awtextra.AbsoluteConstraints(
                    40, yTablaHist, anchoScroll, Math.max(200, h - yTablaHist - 30)));
        } else {
            jScrollPane5.setBounds(40, yTablaHist, anchoScroll, Math.max(200, h - yTablaHist - 30));
        }
        jPanel6.setPreferredSize(new java.awt.Dimension(Math.max(w, EscalaTexto.tamano(1620)), h));
        jPanel6.revalidate();
    }

    /** Tabla de caja/facturacion: columnas fijas + Plato y Comentario absorbiendo el 100 % libre. */
    private void configurarTablaFinalizarProporcional() {
        if (tableFinalizar == null || tableFinalizar.getColumnModel().getColumnCount() < 5) {
            return;
        }
        tableFinalizar.setAutoResizeMode(javax.swing.JTable.AUTO_RESIZE_ALL_COLUMNS);
        // Orden maximo-primero: setPreferredWidth recorta contra el maximo vigente.
        // Comentario a la mitad para ceder espacio a Precio/SubTotal (USD/VES), sin topes
        // que bloqueen el redimensionado manual (se persisten por usuario).
        int[] maximos = {Integer.MAX_VALUE, 50, Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE};
        int[] minimos = {150, 50, 90, 100, 60};
        int[] preferidos = {220, 50, 130, 140, 80};
        for (int i = 0; i < 5; i++) {
            tableFinalizar.getColumnModel().getColumn(i).setMaxWidth(maximos[i]);
            tableFinalizar.getColumnModel().getColumn(i).setMinWidth(minimos[i]);
            tableFinalizar.getColumnModel().getColumn(i).setPreferredWidth(preferidos[i]);
        }
    }

    /** El scroll de caja llena el ancho del panel con margenes fijos (alto intacto: debajo hay mas seccion). */
    private void configurarScrollFinalizarResponsivo() {
        if (jPanel25 == null || jScrollPane13 == null) {
            return;
        }
        jPanel25.setLayout(null);
        jPanel25.setPreferredSize(new java.awt.Dimension(1194, 620));
        jPanel25.addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override
            public void componentResized(java.awt.event.ComponentEvent e) {
                ajustarScrollFinalizar();
            }
        });
        jTabbedPane1.addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override
            public void componentResized(java.awt.event.ComponentEvent e) {
                ajustarScrollFinalizar();
            }
        });
        ajustarScrollFinalizar();
    }

    private void ajustarScrollFinalizar() {
        int anchoPestana = jTabbedPane1.getWidth();
        int altoPestana = jTabbedPane1.getHeight();
        int wMin = EscalaTexto.tamano(980);
        int w = anchoPestana > 0 ? Math.max(wMin, anchoPestana - 34) : Math.max(wMin, jPanel25.getWidth());
        int h = altoPestana > 0 ? Math.max(480, altoPestana - 40) : Math.max(480, jPanel25.getHeight());
        if (w <= 0 || h <= 0) {
            return;
        }

        int rowH = EscalaTexto.tamano(28);
        int rowStep = rowH + 6;
        int wLbl1 = EscalaTexto.tamano(104);
        int wInp1 = EscalaTexto.tamano(152);
        int xInp1 = 30 + wLbl1 + 6;
        int xLbl2 = xInp1 + wInp1 + 12;
        int wLbl2 = EscalaTexto.tamano(86);
        int xInp2 = xLbl2 + wLbl2 + 6;
        int wInp2 = EscalaTexto.tamano(152);
        int xLblDoc = xInp2 + wInp2 + 10;
        int wLblDoc = EscalaTexto.tamano(44);
        int xInpDoc = xLblDoc + wLblDoc + 6;
        int wInpDoc = EscalaTexto.tamano(120);

        // 1. Tabla de platos del pedido: altura proporcional para dejar espacio a la captura y cobro.
        int hScroll = Math.max(EscalaTexto.tamano(135), Math.min(EscalaTexto.tamano(210), h - EscalaTexto.tamano(320)));
        jScrollPane13.setBounds(30, 10, Math.max(300, w - 60), hScroll);

        // 2. Fila 1 de información básica debajo de la tabla de platos
        int yInfo = 10 + hScroll + 12;
        jLabel7.setBounds(30, yInfo, wLbl1, rowH);
        txtFechaHora.setBounds(xInp1, yInfo, wInp1, rowH);
        if (lblMesoneroFin != null) lblMesoneroFin.setBounds(xLbl2, yInfo, wLbl2, rowH);
        if (txtMesoneroFinalizar != null) txtMesoneroFinalizar.setBounds(xInp2, yInfo, wInp2, rowH);

        // 3. Fila 2 de información: Sala, Cliente, Doc
        jLabel8.setBounds(30, yInfo + rowStep, wLbl1, rowH);
        txtSalaFinalizar.setBounds(xInp1, yInfo + rowStep, wInp1, rowH);
        if (lblClienteFac != null) lblClienteFac.setBounds(xLbl2, yInfo + rowStep, wLbl2, rowH);
        if (txtClienteNombreFac != null) txtClienteNombreFac.setBounds(xInp2, yInfo + rowStep, wInp2, rowH);
        if (lblDocFac != null) lblDocFac.setBounds(xLblDoc, yInfo + rowStep, wLblDoc, rowH);
        if (txtClienteDocFac != null) txtClienteDocFac.setBounds(xInpDoc, yInfo + rowStep, wInpDoc, rowH);

        // 4. Fila 3: Mesa
        jLabel9.setBounds(30, yInfo + rowStep * 2, wLbl1, rowH);
        txtNumMesaFinalizar.setBounds(xInp1, yInfo + rowStep * 2, wInp1, rowH);

        // Bloque de Total adaptable: a la derecha si cabe sin solapar Doc, apilado en pantallas compactas
        int xFinDoc = xInpDoc + wInpDoc + 14;
        int wTotalDer = EscalaTexto.tamano(320);
        boolean totalApilado = w < (xFinDoc + wTotalDer + 20);
        int hLblTot = EscalaTexto.tamano(22);
        int hValTot = EscalaTexto.tamano(30);
        int yPagos;
        if (totalApilado) {
            int yTotal = yInfo + rowStep * 3;
            int wTotal = Math.max(300, Math.min(w - 60, EscalaTexto.tamano(540)));
            jLabel17.setBounds(30, yTotal, wTotal, hLblTot);
            totalFinalizar.setBounds(30, yTotal + hLblTot, wTotal, hValTot);
            if (lblDesgloseFiscalFinalizar != null) {
                lblDesgloseFiscalFinalizar.setBounds(30, yTotal + hLblTot + hValTot, wTotal, hLblTot);
            }
            yPagos = yTotal + hLblTot * 2 + hValTot + 8;
        } else {
            int xTotal = Math.max(xFinDoc, w - wTotalDer - 20);
            jLabel17.setBounds(xTotal, yInfo, wTotalDer, hLblTot);
            totalFinalizar.setBounds(xTotal, yInfo + hLblTot, wTotalDer, hValTot);
            if (lblDesgloseFiscalFinalizar != null) {
                lblDesgloseFiscalFinalizar.setBounds(xTotal, yInfo + hLblTot + hValTot, wTotalDer, hLblTot);
            }
            yPagos = yInfo + rowStep * 3;
        }

        // 5. Sección de Pagos inline
        int xTablaPagos = 30 + EscalaTexto.tamano(82);
        int hPagos = EscalaTexto.tamano(76);
        int wBtnPago = EscalaTexto.tamano(104);
        int hBtnPago = EscalaTexto.tamano(34);
        if (lblPagoFac != null) lblPagoFac.setBounds(30, yPagos, EscalaTexto.tamano(78), hLblTot);

        int wPagos = Math.max(320, Math.min(EscalaTexto.tamano(620), w - xTablaPagos - wBtnPago - 40));
        if (scrollPagosFac != null) scrollPagosFac.setBounds(xTablaPagos, yPagos, wPagos, hPagos);

        int xBtnPago = xTablaPagos + wPagos + 10;
        if (btnAgregarPagoFac != null) btnAgregarPagoFac.setBounds(xBtnPago, yPagos, wBtnPago, hBtnPago);
        if (btnQuitarPagoFac != null) btnQuitarPagoFac.setBounds(xBtnPago, yPagos + hBtnPago + 6, wBtnPago, hBtnPago);

        int yResumen = yPagos + Math.max(hPagos, hBtnPago * 2 + 6) + 6;
        int hRes = EscalaTexto.tamano(20);
        if (lblResumenPagosFac != null) lblResumenPagosFac.setBounds(xTablaPagos, yResumen, Math.max(300, w - xTablaPagos - 20), hRes);
        if (lblAlertaPagosFac != null) lblAlertaPagosFac.setBounds(xTablaPagos, yResumen + hRes + 2, Math.max(300, w - xTablaPagos - 20), hRes);

        // 6. Fila inferior de botones de acción (dimensionados al texto escalado sin solapar)
        int hBtn = Math.max(38, EscalaTexto.tamano(36));
        int yBotones = yResumen + hRes * 2 + 12;
        int xCur = 30;
        int gap = 8;
        javax.swing.JButton[] botonesAccion = {
                btnModificarPedido, btnPreFacturaPedido, btnCortesiaPedido, btnAnularFuga, btnPdfPedido, btnFinalizar
        };
        int[] baseAnchos = {180, 134, 114, 154, 112, 120};
        for (int i = 0; i < botonesAccion.length; i++) {
            javax.swing.JButton b = botonesAccion[i];
            if (b == null) continue;
            int bw = Math.max(EscalaTexto.tamano(baseAnchos[i]), b.getPreferredSize().width + 8);
            if (xCur + bw > w - 20 && xCur > 30) {
                xCur = 30;
                yBotones += hBtn + 8;
            }
            b.setBounds(xCur, yBotones, bw, hBtn);
            xCur += bw + gap;
        }
        int hNecesaria = Math.max(h, yBotones + hBtn + 16);
        int wNecesario = Math.max(w, xCur + 20);
        if (jPanel25.getPreferredSize().width != wNecesario || jPanel25.getPreferredSize().height != hNecesaria) {
            jPanel25.setPreferredSize(new java.awt.Dimension(wNecesario, hNecesaria));
            jPanel25.revalidate();
        }
        jScrollPane13.validate();
    }

    /**
     * Columnas proporcionales genericas: la tabla llena el 100 % del viewport.
     * maximo -1 = sin tope. Orden maximo-primero (setPreferredWidth recorta contra el maximo vigente).
     */
    private static void configurarColumnasProporcionales(javax.swing.JTable tabla, int[] minimos, int[] preferidos, int[] maximos) {
        if (tabla == null || tabla.getColumnModel() == null) {
            return;
        }
        int n = Math.min(tabla.getColumnModel().getColumnCount(),
                Math.min(minimos.length, Math.min(preferidos.length, maximos.length)));
        if (n == 0) {
            return;
        }
        tabla.setAutoResizeMode(javax.swing.JTable.AUTO_RESIZE_ALL_COLUMNS);
        for (int i = 0; i < n; i++) {
            tabla.getColumnModel().getColumn(i).setMaxWidth(maximos[i] < 0 ? Integer.MAX_VALUE : maximos[i]);
            tabla.getColumnModel().getColumn(i).setMinWidth(minimos[i]);
            tabla.getColumnModel().getColumn(i).setPreferredWidth(preferidos[i]);
        }
    }

    /** Persiste los anchos de las 14 tablas por usuario (claves semanticas estables). */
    private void registrarPersistenciaAnchos() {
        int uid = (usuarioActual != null) ? usuarioActual.getId() : 0;
        if (uid <= 0) {
            return;
        }
        final Modelo.PreferenciasTablaDao dao = crearPreferenciasTablaActivo();
        if (dao == null) {
            return;
        }
        registrarAnchos(dao, uid, tableSala, "salas_crud");
        registrarAnchos(dao, uid, tblTemPlatos, "toma_menu");
        registrarAnchos(dao, uid, tableMenu, "toma_carrito");
        registrarAnchos(dao, uid, tableFinalizar, "caja");
        registrarAnchos(dao, uid, TablePedidos, "historial");
        registrarAnchos(dao, uid, TableUsuarios, "usuarios");
        registrarAnchos(dao, uid, TablePlatos, "platos_crud");
        registrarAnchos(dao, uid, tableMesonerosConfig, "mesoneros_config");
        registrarAnchos(dao, uid, tableTopPlatos, "dash_top");
        registrarAnchos(dao, uid, tableMesonerosDashboard, "dash_mesoneros");
        registrarAnchos(dao, uid, tableClientes, "dash_clientes");
        registrarAnchos(dao, uid, tableFacturasCliente, "dash_facturas");
        registrarAnchos(dao, uid, tableMetodosResumen, "dash_metodos");
        registrarAnchos(dao, uid, tablaPagosFac, "caja_pagos");
    }

    /**
     * Oculta visualmente las columnas ID internas de todas las grillas (el ID sigue
     * en el modelo para selecciones). Se aplica después de anchos/persistencia para
     * que ninguna restauración de layout vuelva a mostrarlas. tableClientes conserva
     * su primera columna (Cédula/RIF es clave de negocio, no ID interno).
     */
    private void ocultarColumnasId() {
        Tables.ocultarColumnaModelo(tableSala, 0);
        Tables.ocultarColumnaModelo(TablePedidos, 0);
        Tables.ocultarColumnaModelo(TableUsuarios, 0);
        Tables.ocultarColumnaModelo(tblTemPlatos, 0);
        Tables.ocultarColumnaModelo(TablePlatos, 0);
        ocultarColumnasTecnicasTableMenu();
        instalarRendererVariantesTableMenu();
        Tables.ocultarColumnaModelo(tableFinalizar, 0);
        Tables.ocultarColumnaModelo(tableMesonerosConfig, 0);
        Tables.ocultarColumnaModelo(tableFacturasCliente, 0);
        configurarColumnasMoneda();
    }

    /** U/B por fila según el plato (U=USD, B=VES, ""=desconocida). */
    private String monedaUbFila(javax.swing.JTable tabla, int filaModelo) {
        if (tabla == null) {
            return "";
        }
        javax.swing.table.TableModel m = tabla.getModel();
        if (filaModelo < 0 || filaModelo >= m.getRowCount()) {
            return "";
        }
        Object idObj = m.getValueAt(filaModelo, 0);
        if (idObj == null) {
            return "";
        }
        try {
            Platos p = platosPorId.get(Integer.parseInt(idObj.toString().trim()));
            return ub(p == null ? null : p.getMonedaBase());
        } catch (NumberFormatException ex) {
            return "";
        }
    }

    private static String ub(String moneda) {
        if (moneda == null) {
            return "";
        }
        String n = moneda.trim().toUpperCase(java.util.Locale.ROOT);
        if ("VES".equals(n)) {
            return "B";
        }
        return "USD".equals(n) ? "U" : "";
    }

    /** Columna M (U/B) junto al precio unitario; sin efecto en el modelo. */
    private void configurarColumnasMoneda() {
        Tables.agregarColumnaMoneda(tableFinalizar, 3, mf -> monedaFilaFinalizar.getOrDefault(mf, ""));
        Tables.agregarColumnaMoneda(tblTemPlatos, 2, mf -> monedaUbFila(tblTemPlatos, mf));
        Tables.agregarColumnaMoneda(TablePlatos, 2, mf -> monedaUbFila(TablePlatos, mf));
    }

    private static void registrarAnchos(Modelo.PreferenciasTablaDao dao, int uid,
            javax.swing.JTable tabla, String clave) {
        if (tabla == null) {
            return;
        }
        try {
            new GestorAnchosTabla(tabla, clave, uid, dao);
        } catch (RuntimeException ex) {
            java.util.logging.Logger.getLogger(Sistema.class.getName())
                    .log(java.util.logging.Level.FINE, "Sin persistencia para " + clave + ": " + ex.getMessage());
        }
    }

    /**
     * Si el operador edita mientras una carga esta en vuelo, esa carga queda obsoleta:
     * al completarse se descarta para no pisar lo tecleado. Se instala una sola vez.
     */
    private void observarEdicionConfig() {
        Runnable marcarEdicion = () -> {
            if (!cargandoConfigProgramaticamente) {
                versionCargaConfig++;
            }
        };
        javax.swing.event.DocumentListener invalidador = new javax.swing.event.DocumentListener() {
            @Override public void insertUpdate(javax.swing.event.DocumentEvent e) { marcarEdicion.run(); }
            @Override public void removeUpdate(javax.swing.event.DocumentEvent e) { marcarEdicion.run(); }
            @Override public void changedUpdate(javax.swing.event.DocumentEvent e) { marcarEdicion.run(); }
        };
        for (javax.swing.JTextField campo : new javax.swing.JTextField[]{txtRucConfig, txtNombreConfig,
                txtTelefonoConfig, txtDireccionConfig, txtMensaje, txtTasaConfig, txtIvaConfig,
                txtRutaLogo, txtClienteDefaultNombre, txtClienteDefaultDoc}) {
            if (campo != null) {
                campo.getDocument().addDocumentListener(invalidador);
            }
        }
        if (spMesesRetencion != null) {
            spMesesRetencion.addChangeListener(e -> marcarEdicion.run());
        }
        if (chkImprimirLogoTicket != null) {
            chkImprimirLogoTicket.addActionListener(e -> marcarEdicion.run());
        }
        if (chkImprimirComandaCocina != null) {
            chkImprimirComandaCocina.addActionListener(e -> marcarEdicion.run());
        }
        if (chkPantallaCocina != null) {
            chkPantallaCocina.addActionListener(e -> marcarEdicion.run());
        }
        if (chkPorLimpiarMesas != null) {
            chkPorLimpiarMesas.addActionListener(e -> marcarEdicion.run());
        }
        if (cbImpresorasConfig != null) {
            cbImpresorasConfig.addActionListener(e -> marcarEdicion.run());
        }
        if (cbModoSalidaConfig != null) {
            cbModoSalidaConfig.addActionListener(e -> marcarEdicion.run());
        }
        if (cbModoCobroConfig != null) {
            cbModoCobroConfig.addActionListener(e -> {
                if (!cargandoConfigProgramaticamente) {
                    modoCobroActual = codigoModoCobroPorIndice(cbModoCobroConfig.getSelectedIndex());
                    marcarEdicion.run();
                }
            });
        }
    }

    private javax.swing.Timer temporizadorAviso;
    private javax.swing.JLabel encabezadoAvisoActual;

    /**
     * Mensaje no bloqueante en la banda (cabecera) de la pestana visible.
     * Reemplaza avisos de exito e informacion para no interrumpir al operador;
     * se restaura el titulo original a los pocos segundos. Solo llamar desde el EDT.
     */
    void mostrarAvisoEnBanda(String mensaje) {
        if (mensaje == null || mensaje.isBlank()) {
            return;
        }
        try {
            ToastNotificacion.mostrarExito(this, mensaje);
            if (getRootPane() != null) {
                String origWinTitle = (String) getRootPane().getClientProperty("ux.winTituloOriginal");
                if (origWinTitle == null) {
                    origWinTitle = getTitle();
                    if (origWinTitle != null) {
                        getRootPane().putClientProperty("ux.winTituloOriginal", origWinTitle);
                    }
                }
                if (origWinTitle != null) {
                    setTitle("✓ " + mensaje + " — " + origWinTitle);
                }
            }
            if (jTabbedPane1 != null) {
                java.awt.Component vista = jTabbedPane1.getSelectedComponent();
                javax.swing.JLabel tituloAnterior = encabezadoAvisoActual;
                if (tituloAnterior != null && (vista == null || !javax.swing.SwingUtilities.isDescendingFrom(tituloAnterior, vista))) {
                    restaurarEncabezadoAviso();
                }
                if (vista instanceof java.awt.Container contenedor) {
                    // Mostrar el aviso transitorio en la descripción truncable (CENTER),
                    // nunca reemplazando uxTituloEncabezado (WEST), para no pisar ControlEscalaTexto.
                    javax.swing.JLabel destino = buscarEtiquetaPorNombre(contenedor, "uxDescEncabezado");
                    if (destino == null) destino = buscarTituloEncabezado(contenedor);
                    if (destino != null) {
                        if (destino.getClientProperty("ux.tituloOriginal") == null) {
                            destino.putClientProperty("ux.tituloOriginal", destino.getText());
                        }
                        if (destino.getClientProperty("ux.tooltipOriginal") == null) {
                            destino.putClientProperty("ux.tooltipOriginal", destino.getToolTipText());
                        }
                        String aviso = "✓ " + mensaje;
                        destino.setText(aviso);
                        destino.setToolTipText(aviso);
                        encabezadoAvisoActual = destino;
                    }
                }
            }
            if (temporizadorAviso != null && temporizadorAviso.isRunning()) {
                temporizadorAviso.stop();
            }
            temporizadorAviso = new javax.swing.Timer(4000, e -> {
                if (getRootPane() != null) {
                    Object origWin = getRootPane().getClientProperty("ux.winTituloOriginal");
                    if (origWin != null) {
                        setTitle(origWin.toString());
                        getRootPane().putClientProperty("ux.winTituloOriginal", null);
                    }
                }
                restaurarEncabezadoAviso();
            });
            temporizadorAviso.setRepeats(false);
            temporizadorAviso.start();
        } catch (Throwable t) {
            java.util.logging.Logger.getLogger(Sistema.class.getName())
                    .log(java.util.logging.Level.WARNING, "No se pudo actualizar la banda de aviso: " + t.getMessage(), t);
        }
    }

    private void restaurarEncabezadoAviso() {
        javax.swing.JLabel titulo = encabezadoAvisoActual;
        encabezadoAvisoActual = null;
        if (titulo == null) return;
        Object original = titulo.getClientProperty("ux.tituloOriginal");
        if (original != null) {
            titulo.setText(original.toString());
            titulo.putClientProperty("ux.tituloOriginal", null);
        }
        Object tipOriginal = titulo.getClientProperty("ux.tooltipOriginal");
        if (tipOriginal != null) {
            titulo.setToolTipText(tipOriginal.toString());
            titulo.putClientProperty("ux.tooltipOriginal", null);
        }
    }

    private static javax.swing.JLabel buscarEtiquetaPorNombre(java.awt.Container raiz, String nombre) {
        if (raiz == null || nombre == null) return null;
        for (java.awt.Component c : raiz.getComponents()) {
            if (c instanceof javax.swing.JLabel lbl && nombre.equals(lbl.getName())) return lbl;
            if (c instanceof java.awt.Container sub) {
                javax.swing.JLabel hallado = buscarEtiquetaPorNombre(sub, nombre);
                if (hallado != null) return hallado;
            }
        }
        return null;
    }

    /** Muestra una alerta roja junto al campo sin interrumpir el trabajo con un diálogo. */
    private void mostrarAlertaCampo(javax.swing.JComponent campo, String mensaje) {
        if (campo == null || mensaje == null || mensaje.isBlank()) return;
        try {
            Object popupAnterior = campo.getClientProperty("ux.alertaPopup");
            if (popupAnterior instanceof javax.swing.Popup popup) {
                try { popup.hide(); } catch (Throwable ignored) {}
            }
            if (campo.getClientProperty("ux.alertaBordeOriginal") == null) {
                campo.putClientProperty("ux.alertaBordeOriginal", campo.getBorder());
                campo.putClientProperty("ux.alertaTooltipOriginal", campo.getToolTipText());
            }
            campo.setBorder(javax.swing.BorderFactory.createLineBorder(COLOR_PELIGRO, 2));
            campo.setToolTipText(mensaje);

            javax.swing.JLabel aviso = new javax.swing.JLabel("Aviso: " + mensaje);
            aviso.setOpaque(true);
            aviso.setForeground(new java.awt.Color(120, 35, 30));
            aviso.setBackground(new java.awt.Color(255, 238, 235));
            aviso.setBorder(javax.swing.BorderFactory.createCompoundBorder(
                    javax.swing.BorderFactory.createLineBorder(COLOR_PELIGRO),
                    javax.swing.BorderFactory.createEmptyBorder(4, 7, 4, 7)));
            aviso.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
            aviso.setSize(aviso.getPreferredSize());
            if (campo.isShowing()) {
                java.awt.Point punto = campo.getLocationOnScreen();
                java.awt.Dimension pantalla = java.awt.Toolkit.getDefaultToolkit().getScreenSize();
                int x = punto.x + campo.getWidth() + 6;
                if (x + aviso.getWidth() > pantalla.width) x = Math.max(0, punto.x - aviso.getWidth() - 6);
                int y = Math.min(Math.max(0, punto.y), pantalla.height - aviso.getHeight());
                javax.swing.Popup popup = javax.swing.PopupFactory.getSharedInstance().getPopup(campo, aviso, x, y);
                popup.show();
                campo.putClientProperty("ux.alertaPopup", popup);
                javax.swing.Timer timerOcultar = new javax.swing.Timer(6000, ev -> {
                    Object pAct = campo.getClientProperty("ux.alertaPopup");
                    if (pAct == popup) {
                        try { popup.hide(); } catch (Throwable ignored) {}
                        campo.putClientProperty("ux.alertaPopup", null);
                    }
                });
                timerOcultar.setRepeats(false);
                timerOcultar.start();
            }
            if (!Boolean.TRUE.equals(campo.getClientProperty("ux.alertaObservada"))) {
                campo.putClientProperty("ux.alertaObservada", Boolean.TRUE);
                Runnable limpiar = () -> limpiarAlertaCampo(campo);
                campo.addHierarchyListener(ev -> {
                    if ((ev.getChangeFlags() & java.awt.event.HierarchyEvent.SHOWING_CHANGED) != 0
                            && !campo.isShowing()) {
                        limpiar.run();
                    }
                });
                if (campo instanceof javax.swing.text.JTextComponent texto) {
                    texto.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
                        @Override public void insertUpdate(javax.swing.event.DocumentEvent e) { limpiar.run(); }
                        @Override public void removeUpdate(javax.swing.event.DocumentEvent e) { limpiar.run(); }
                        @Override public void changedUpdate(javax.swing.event.DocumentEvent e) { limpiar.run(); }
                    });
                } else if (campo instanceof javax.swing.JSpinner spinner) {
                    spinner.addChangeListener(e -> limpiar.run());
                } else {
                    campo.addFocusListener(new java.awt.event.FocusAdapter() {
                        @Override public void focusGained(java.awt.event.FocusEvent e) { limpiar.run(); }
                    });
                }
            }
            campo.requestFocusInWindow();
        } catch (Throwable t) {
            java.util.logging.Logger.getLogger(Sistema.class.getName())
                    .log(java.util.logging.Level.FINE, "No se pudo mostrar alerta visual de campo: " + t.getMessage(), t);
        }
    }

    private void limpiarAlertaCampo(javax.swing.JComponent campo) {
        if (campo == null) return;
        try {
            Object popupAnterior = campo.getClientProperty("ux.alertaPopup");
            if (popupAnterior instanceof javax.swing.Popup popup) {
                try { popup.hide(); } catch (Throwable ignored) {}
            }
            campo.putClientProperty("ux.alertaPopup", null);
            Object borde = campo.getClientProperty("ux.alertaBordeOriginal");
            if (borde instanceof javax.swing.border.Border bordeOriginal) campo.setBorder(bordeOriginal);
            campo.putClientProperty("ux.alertaBordeOriginal", null);
            Object tooltip = campo.getClientProperty("ux.alertaTooltipOriginal");
            campo.setToolTipText(tooltip instanceof String texto ? texto : null);
            campo.putClientProperty("ux.alertaTooltipOriginal", null);
        } catch (Throwable t) {
            java.util.logging.Logger.getLogger(Sistema.class.getName())
                    .log(java.util.logging.Level.FINE, "No se pudo limpiar alerta de campo: " + t.getMessage(), t);
        }
    }

    private static javax.swing.JLabel buscarTituloEncabezado(java.awt.Container contenedor) {
        return buscarTituloEncabezado(contenedor, 0);
    }

    private static javax.swing.JLabel buscarTituloEncabezado(java.awt.Container contenedor, int profundidad) {
        if (contenedor == null || profundidad > 25) {
            return null;
        }
        for (java.awt.Component c : contenedor.getComponents()) {
            if (c instanceof javax.swing.JLabel lbl && "uxTituloEncabezado".equals(lbl.getName())) {
                return lbl;
            }
            if (c instanceof java.awt.Container hijo) {
                javax.swing.JLabel hallado = buscarTituloEncabezado(hijo, profundidad + 1);
                if (hallado != null) {
                    return hallado;
                }
            }
        }
        return null;
    }

    /** Captura de cliente y desglose multimoneda integrado en la misma factura. */
    private void crearCamposFacturacionRapida() {
        jPanel25.setLayout(null);
        lblClienteFac = new javax.swing.JLabel("Cliente:");
        lblClienteFac.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        jPanel25.add(lblClienteFac);

        txtClienteNombreFac = new javax.swing.JTextField();
        txtClienteNombreFac.setToolTipText("Nombre del cliente (vacio = consumidor predeterminado)");
        jPanel25.add(txtClienteNombreFac);

        lblDocFac = new javax.swing.JLabel("Doc:");
        lblDocFac.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        jPanel25.add(lblDocFac);

        txtClienteDocFac = new javax.swing.JTextField();
        txtClienteDocFac.setToolTipText("Cedula / RIF (vacio = documento predeterminado)");
        jPanel25.add(txtClienteDocFac);

        lblPagoFac = new javax.swing.JLabel("Pagos:");
        lblPagoFac.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        jPanel25.add(lblPagoFac);

        modeloPagosFac = new javax.swing.table.DefaultTableModel(
                new Object[][]{{"Se define al cobrar", "—", "—"}},
                new String[]{"Medio", "Moneda", "Monto"}) {
            // Solo-lectura: el cobro se captura en el modal fiscal (btnFinalizar lo abre).
            @Override public boolean isCellEditable(int row, int column) { return false; }
            @Override public Class<?> getColumnClass(int column) { return String.class; }
            @Override public void setValueAt(Object value, int row, int column) {
                super.setValueAt(value, row, column);
                if (column == 0) {
                    String metodo = String.valueOf(value);
                    if ("EFECTIVO_BS".equals(metodo)) super.setValueAt("VES", row, 1);
                    if ("EFECTIVO_USD".equals(metodo)) super.setValueAt("USD", row, 1);
                    if ("CORTESIA".equals(metodo)) {
                        Object mActual = super.getValueAt(row, 2);
                        if (mActual == null || String.valueOf(mActual).trim().isEmpty()) {
                            super.setValueAt(totalPagoBsFac != null ? totalPagoBsFac.toPlainString() : "", row, 2);
                        }
                    }
                }
            }
        };
        tablaPagosFac = new javax.swing.JTable(modeloPagosFac);
        tablaPagosFac.setRowHeight(23);
        tablaPagosFac.setFillsViewportHeight(true);
        tablaPagosFac.setEnabled(false);
        tablaPagosFac.setSelectionMode(javax.swing.ListSelectionModel.SINGLE_SELECTION);
        tablaPagosFac.getColumnModel().getColumn(0).setPreferredWidth(180);
        tablaPagosFac.getColumnModel().getColumn(1).setPreferredWidth(70);
        tablaPagosFac.getColumnModel().getColumn(2).setPreferredWidth(120);
        tablaPagosFac.getColumnModel().getColumn(0).setCellEditor(new javax.swing.DefaultCellEditor(
                new javax.swing.JComboBox<>(new String[]{"EFECTIVO_BS", "EFECTIVO_USD", "TRANSFERENCIA", "TARJETA", "PAGO_MOVIL", "CASHEA", "CORTESIA"})));
        tablaPagosFac.getColumnModel().getColumn(1).setCellEditor(new javax.swing.DefaultCellEditor(
                new javax.swing.JComboBox<>(new String[]{"VES", "USD"})));
        tablaPagosFac.getColumnModel().getColumn(2).setCellEditor(new javax.swing.DefaultCellEditor(new javax.swing.JTextField()));
        scrollPagosFac = new javax.swing.JScrollPane(tablaPagosFac);
        jPanel25.add(scrollPagosFac);

        btnAgregarPagoFac = new javax.swing.JButton("+ Medio");
        btnAgregarPagoFac.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 11));
        btnAgregarPagoFac.setToolTipText("Agregar otra forma o moneda de pago");
        btnAgregarPagoFac.addActionListener(e -> {
            modeloPagosFac.addRow(new Object[]{"TRANSFERENCIA", "VES", ""});
            int fila = modeloPagosFac.getRowCount() - 1;
            tablaPagosFac.changeSelection(fila, 2, false, false);
            tablaPagosFac.editCellAt(fila, 2);
            tablaPagosFac.requestFocusInWindow();
        });
        btnAgregarPagoFac.setEnabled(false);
        jPanel25.add(btnAgregarPagoFac);

        btnQuitarPagoFac = new javax.swing.JButton("− Medio");
        btnQuitarPagoFac.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 11));
        btnQuitarPagoFac.setToolTipText("Quitar la forma de pago seleccionada");
        btnQuitarPagoFac.addActionListener(e -> {
            int fila = tablaPagosFac.getSelectedRow();
            if (fila >= 0 && modeloPagosFac.getRowCount() > 1) modeloPagosFac.removeRow(fila);
            actualizarResumenPagosFac();
        });
        btnQuitarPagoFac.setEnabled(false);
        jPanel25.add(btnQuitarPagoFac);

        lblResumenPagosFac = new javax.swing.JLabel("Tasa del pedido: — | Pagado: Bs. 0.00 | Saldo: —");
        lblResumenPagosFac.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        jPanel25.add(lblResumenPagosFac);

        lblAlertaPagosFac = new javax.swing.JLabel(
                "Configure los métodos y montos en el diálogo de cobro al pulsar Finalizar.");
        lblAlertaPagosFac.setForeground(COLOR_PELIGRO);
        lblAlertaPagosFac.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 11));
        jPanel25.add(lblAlertaPagosFac);

        btnPreFacturaPedido = new javax.swing.JButton("Pre-Factura");
        btnPreFacturaPedido.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        btnPreFacturaPedido.setBackground(IconosSistema.VERDE_PRIMARIO);
        btnPreFacturaPedido.setForeground(java.awt.Color.WHITE);
        IconosSistema.aplicar(btnPreFacturaPedido, IconosSistema.Tipo.FACTURA, 16, java.awt.Color.WHITE);
        btnPreFacturaPedido.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        btnPreFacturaPedido.setToolTipText("Emitir la cuenta / pre-factura para el cliente sin cerrar la mesa");
        btnPreFacturaPedido.addActionListener(e -> emitirPreFacturaActual());
        jPanel25.add(btnPreFacturaPedido);

        btnCortesiaPedido = new javax.swing.JButton("Cortesía");
        btnCortesiaPedido.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        btnCortesiaPedido.setBackground(IconosSistema.MORADO_CORTESIA);
        btnCortesiaPedido.setForeground(java.awt.Color.WHITE);
        IconosSistema.aplicar(btnCortesiaPedido, IconosSistema.Tipo.CORTESIA, 16, java.awt.Color.WHITE);
        btnCortesiaPedido.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        btnCortesiaPedido.setToolTipText("Aplicar consumo de la casa / cortesía autorizada (Total al cliente: $0.00)");
        btnCortesiaPedido.addActionListener(e -> aplicarCortesiaActual());
        jPanel25.add(btnCortesiaPedido);

        btnAnularFuga = new javax.swing.JButton("No Pagó (Fuga)");
        btnAnularFuga.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        btnAnularFuga.setBackground(IconosSistema.ROJO_PELIGRO);
        btnAnularFuga.setForeground(java.awt.Color.WHITE);
        IconosSistema.aplicar(btnAnularFuga, IconosSistema.Tipo.FUGA, 16, java.awt.Color.WHITE);
        btnAnularFuga.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        btnAnularFuga.setToolTipText("Liberar la mesa anulando el pedido por retiro sin pago (Fuga / Incobrable)");
        btnAnularFuga.addActionListener(e -> anularPorFugaActual());
        jPanel25.add(btnAnularFuga);


        lblDesgloseFiscalFinalizar = new javax.swing.JLabel(" ");
        lblDesgloseFiscalFinalizar.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 12));
        lblDesgloseFiscalFinalizar.setForeground(new java.awt.Color(80, 90, 100));
        lblDesgloseFiscalFinalizar.setHorizontalAlignment(javax.swing.SwingConstants.RIGHT);
        jPanel25.add(lblDesgloseFiscalFinalizar);

        modeloPagosFac.addTableModelListener(e -> actualizarResumenPagosFac());
        ajustarScrollFinalizar();
        configurarTablaIndividual(tablaPagosFac);
        aplicarTooltipsDefecto(jPanel25);
    }

    /** Unifica la barra lateral: botones pizarra con texto blanco y fuente Segoe UI. */
    public static void botonSolido(javax.swing.AbstractButton boton, java.awt.Color fondo, java.awt.Color texto) {
        // Los LaF (Windows ignora setBackground y pinta el tema del SO; GTK respeta
        // a medias) no garantizan el fondo: este delegado SIEMPRE pinta el color dado.
        // El LaF solo se usa una vez al arranque, asi que no hay updateUI que lo revierta.
        // Orden: setUI primero porque BasicButtonUI.installDefaults resetea opaque.
        boton.setUI(new BotonSolidoUI());
        boton.setBackground(fondo);
        boton.setForeground(texto);
        boton.setOpaque(true);
        boton.setContentAreaFilled(false);
        boton.setBorderPainted(true);
        java.awt.Font fuente = boton.getFont();
        if (fuente != null && !fuente.isBold()) {
            boton.setFont(fuente.deriveFont(java.awt.Font.BOLD));
        }
    }

    /** UI que rellena el fondo del boton (con estados hover/pressed) en cualquier LaF. */
    private static final class BotonSolidoUI extends javax.swing.plaf.basic.BasicButtonUI {
        @Override
        public void paint(java.awt.Graphics g, javax.swing.JComponent c) {
            javax.swing.AbstractButton b = (javax.swing.AbstractButton) c;
            java.awt.Color base = b.getBackground() != null
                    ? b.getBackground() : new java.awt.Color(44, 62, 80);
            javax.swing.ButtonModel m = b.getModel();
            if (m.isPressed() && m.isArmed()) {
                base = base.darker();
            } else if (m.isRollover()) {
                java.awt.Color hover = base.brighter();
                if (contraste(hover, b.getForeground()) < 4.5) {
                    hover = base.darker();
                }
                base = hover;
            }
            g.setColor(base);
            g.fillRect(0, 0, c.getWidth(), c.getHeight());
            super.paint(g, c);
        }

        /**
         * Texto siempre del color del boton (el LaF sustiuiria el fg por el gris
         * "disabled" del tema, que sobre fondos de color deja la letra fantasma);
         * en estado deshabilitado se atiranta con alpha en vez de cambiar de color.
         */
        @Override
        protected void paintText(java.awt.Graphics g, javax.swing.JComponent c,
                java.awt.Rectangle rectTexto, String texto) {
            javax.swing.AbstractButton b = (javax.swing.AbstractButton) c;
            String cadena = b.getText();
            if (cadena == null || rectTexto == null) {
                return;
            }
            java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
            try {
                if (!b.isEnabled()) {
                    g2.setComposite(java.awt.AlphaComposite.SrcOver.derive(0.45f));
                }
                java.awt.FontMetrics fm = g2.getFontMetrics(c.getFont());
                g2.setFont(c.getFont());
                g2.setColor(b.getForeground());
                g2.drawString(cadena, rectTexto.x, rectTexto.y + fm.getAscent());
            } finally {
                g2.dispose();
            }
        }
    }

    /** Aplica botonSolido a todo boton con fondo personalizado (el nativo ignora el color en Windows). */
    private static void solidificarBotones(java.awt.Container contenedor) {
        if (contenedor == null) {
            return;
        }
        javax.swing.JButton defecto = new javax.swing.JButton();
        java.awt.Color fondoDefecto = defecto.getBackground();
        for (java.awt.Component c : contenedor.getComponents()) {
            if (c instanceof javax.swing.JButton boton) {
                java.awt.Font fuente = boton.getFont();
                if (fuente != null && !fuente.isBold()) {
                    boton.setFont(fuente.deriveFont(java.awt.Font.BOLD));
                }
                if (!(boton.getUI() instanceof BotonSolidoUI)) {
                    java.awt.Color fondo = boton.getBackground();
                    if (fondo != null && !fondo.equals(fondoDefecto)) {
                        botonSolido(boton, fondo, boton.getForeground() != null
                                ? boton.getForeground() : new java.awt.Color(255, 255, 255));
                    }
                }
            }
            if (c instanceof java.awt.Container hijo) {
                solidificarBotones(hijo);
            }
        }
    }

    private static double contraste(java.awt.Color fondo, java.awt.Color texto) {
        double lFondo = luminancia(fondo);
        double lTexto = luminancia(texto);
        return (Math.max(lFondo, lTexto) + 0.05) / (Math.min(lFondo, lTexto) + 0.05);
    }

    /** Texto normalizado a blanco o negro: elige el que rinde más contraste sobre el fondo (WCAG). */
    public static java.awt.Color colorTextoContraste(java.awt.Color fondo) {
        java.awt.Color negro = new java.awt.Color(0, 0, 0);
        return contraste(fondo, negro) >= contraste(fondo, java.awt.Color.WHITE) ? negro : java.awt.Color.WHITE;
    }

    private static double luminancia(java.awt.Color color) {
        double r = canalLineal(color.getRed());
        double g = canalLineal(color.getGreen());
        double b = canalLineal(color.getBlue());
        return 0.2126 * r + 0.7152 * g + 0.0722 * b;
    }

    private static double canalLineal(int canal) {
        double valor = canal / 255.0;
        return valor <= 0.04045 ? valor / 12.92 : Math.pow((valor + 0.055) / 1.055, 2.4);
    }

    private void estilizarBarraLateral() {
        if (jPanel1 == null) {
            return;
        }
        java.awt.Font fuenteBarra = new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12);
        for (java.awt.Component c : jPanel1.getComponents()) {
            if (c instanceof javax.swing.AbstractButton boton) {
                botonSolido(boton, COLOR_CABECERA, new java.awt.Color(255, 255, 255));
                boton.setFont(fuenteBarra);
                boton.setHorizontalAlignment(javax.swing.SwingConstants.LEFT);
                boton.setHorizontalTextPosition(javax.swing.SwingConstants.TRAILING);
                boton.setIconTextGap(6);
                boton.setMargin(new java.awt.Insets(0, 8, 0, 6));
            }
        }
        IconosSistema.aplicar(btnDashboard, IconosSistema.Tipo.DASHBOARD, 20, java.awt.Color.WHITE);
        IconosSistema.aplicar(btnInventario, IconosSistema.Tipo.INVENTARIO, 20, java.awt.Color.WHITE);
        IconosSistema.aplicar(btnCategorias, IconosSistema.Tipo.CATEGORIA, 20, java.awt.Color.WHITE);
        IconosSistema.aplicar(btnAcercaDe, IconosSistema.Tipo.INFO, 20, java.awt.Color.WHITE);
    }

    /** Carga un icono de la barra lateral y lo escala a un tamano uniforme de 20x20. */
    private static javax.swing.ImageIcon iconoBarra(String recurso) {
        try {
            java.net.URL url = Sistema.class.getResource(recurso);
            if (url == null) {
                return null;
            }
            java.awt.Image img = new javax.swing.ImageIcon(url).getImage();
            return new javax.swing.ImageIcon(img.getScaledInstance(20, 20, java.awt.Image.SCALE_SMOOTH));
        } catch (Exception ex) {
            return null;
        }
    }

    /**
     * Abre la aplicacion maximizada y hace que la barra lateral y el area de
     * pestañas se redimensionen con la ventana para aprovechar todo el espacio.
     */
    private void configurarVentanaResponsiva() {
        setResizable(true);
        setMinimumSize(new java.awt.Dimension(960, 600));
        java.awt.Container cp = getContentPane();
        cp.setLayout(null);
        construirBarraEstado();
        cp.addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override
            public void componentResized(java.awt.event.ComponentEvent e) {
                reacomodarComponentes();
            }
        });
        setExtendedState(getExtendedState() | javax.swing.JFrame.MAXIMIZED_BOTH);
        javax.swing.SwingUtilities.invokeLater(this::reacomodarComponentes);
    }

    private void construirBarraEstado() {
        if (pnlBarraEstado != null) return;
        pnlBarraEstado = new javax.swing.JPanel(new java.awt.BorderLayout(8, 0));
        pnlBarraEstado.setBackground(new java.awt.Color(241, 245, 249));
        pnlBarraEstado.setBorder(javax.swing.BorderFactory.createCompoundBorder(
                javax.swing.BorderFactory.createMatteBorder(1, 0, 0, 0, new java.awt.Color(203, 213, 225)),
                javax.swing.BorderFactory.createEmptyBorder(2, 10, 2, 10)
        ));

        // Izquierda: Usuario activo y rol
        String nombreUsr = (usuarioActual != null && usuarioActual.getNombre() != null)
                ? usuarioActual.getNombre() : "Usuario";
        String rolUsr = (usuarioActual != null && usuarioActual.getRol() != null)
                ? usuarioActual.getRol() : "Operador";
        lblEstadoUsuario = new javax.swing.JLabel("👤 " + nombreUsr + " (" + rolUsr + ")");
        lblEstadoUsuario.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 11));
        lblEstadoUsuario.setForeground(new java.awt.Color(51, 65, 85));
        AjusteTextoUi.marcarTruncadoIntencional(lblEstadoUsuario);

        javax.swing.JPanel pnlIzq = new javax.swing.JPanel(new java.awt.BorderLayout());
        pnlIzq.setOpaque(false);
        pnlIzq.setBorder(javax.swing.BorderFactory.createEmptyBorder(0, 10, 0, 10));
        pnlIzq.add(lblEstadoUsuario, java.awt.BorderLayout.CENTER);
        pnlBarraEstado.add(pnlIzq, java.awt.BorderLayout.CENTER);

        // Derecha unificada: tasa + BD + reloj + atajos en UNA fila (BoxLayout nunca envuelve)
        javax.swing.JPanel pnlDerechaUnificada = new javax.swing.JPanel();
        pnlDerechaUnificada.setLayout(new javax.swing.BoxLayout(pnlDerechaUnificada, javax.swing.BoxLayout.X_AXIS));
        pnlDerechaUnificada.setOpaque(false);

        java.math.BigDecimal tasaActual = getTasaActual();
        String strTasa = (tasaActual != null && tasaActual.signum() > 0)
                ? String.format(java.util.Locale.US, "%.2f", tasaActual)
                : "No conf.";
        lblEstadoTasa = new javax.swing.JLabel("💵 Tasa: " + strTasa + " Bs/$");
        lblEstadoTasa.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 11));
        lblEstadoTasa.setForeground(new java.awt.Color(15, 118, 110));

        lblEstadoBd = new javax.swing.JLabel("🟢 BD: Operativa");
        lblEstadoBd.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 11));
        lblEstadoBd.setForeground(new java.awt.Color(22, 101, 52));

        pnlDerechaUnificada.add(lblEstadoTasa);
        pnlDerechaUnificada.add(javax.swing.Box.createHorizontalStrut(12));
        pnlDerechaUnificada.add(lblEstadoBd);

        java.time.format.DateTimeFormatter dtf = java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss");
        lblEstadoReloj = new javax.swing.JLabel("🕒 " + java.time.LocalTime.now().format(dtf));
        lblEstadoReloj.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 11));
        lblEstadoReloj.setForeground(new java.awt.Color(71, 85, 105));

        this.timerReloj = new javax.swing.Timer(1000, e -> {
            lblEstadoReloj.setText("🕒 " + java.time.LocalTime.now().format(dtf));
        });
        this.timerReloj.start();

        btnCheatSheetAtajos = new javax.swing.JButton("❓ Atajos [F11]");
        btnCheatSheetAtajos.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 11));
        btnCheatSheetAtajos.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        btnCheatSheetAtajos.setFocusable(false);
        btnCheatSheetAtajos.setToolTipText("Ver mapa completo de atajos de teclado del sistema (Atajo: F11 / Shift+F1)");
        btnCheatSheetAtajos.addActionListener(e -> mostrarCheatSheetAtajos());

        AjusteTextoUi.ajustarBotonAlTexto(btnCheatSheetAtajos, 110, 30);
        pnlDerechaUnificada.add(javax.swing.Box.createHorizontalStrut(12));
        pnlDerechaUnificada.add(lblEstadoReloj);
        pnlDerechaUnificada.add(javax.swing.Box.createHorizontalStrut(8));
        pnlDerechaUnificada.add(btnCheatSheetAtajos);
        pnlBarraEstado.add(pnlDerechaUnificada, java.awt.BorderLayout.EAST);

        getContentPane().add(pnlBarraEstado);
    }

    public void notificarEstadoBd(boolean operativa) {
        if (!javax.swing.SwingUtilities.isEventDispatchThread()) {
            javax.swing.SwingUtilities.invokeLater(() -> notificarEstadoBd(operativa));
            return;
        }
        if (lblEstadoBd != null) {
            if (operativa) {
                lblEstadoBd.setText("🟢 BD: Operativa");
                lblEstadoBd.setForeground(new java.awt.Color(22, 101, 52));
            } else {
                lblEstadoBd.setText("🔴 BD: Error de enlace");
                lblEstadoBd.setForeground(new java.awt.Color(185, 28, 28));
            }
            reacomodarComponentes();
        }
    }

    public void mostrarCheatSheetAtajos() {
        DialogoAtajosTeclado diag = new DialogoAtajosTeclado(this);
        diag.setVisible(true);
    }

    private int anchoBarraEstado(int ancho, int anchoBarra) {
        return pnlBarraEstado != null && pnlBarraEstado.getWidth() > 0
                ? pnlBarraEstado.getWidth() : Math.max(0, ancho - anchoBarra);
    }

    private void ajustarVisibilidadTasaEstado(int anchoBarraEstado) {
        if (lblEstadoTasa == null || lblEstadoBd == null || lblEstadoReloj == null
                || btnCheatSheetAtajos == null) return;
        int prefConTasa = lblEstadoTasa.getPreferredSize().width + 12
                + lblEstadoBd.getPreferredSize().width + 12
                + lblEstadoReloj.getPreferredSize().width + 8
                + btnCheatSheetAtajos.getPreferredSize().width;
        int anchoUsuario = lblEstadoUsuario != null
                ? AjusteTextoUi.anchoNecesarioEtiqueta(lblEstadoUsuario) + 4 : 180;
        if (lblEstadoUsuario != null && lblEstadoUsuario.getText() != null
                && !lblEstadoUsuario.getText().equals(lblEstadoUsuario.getToolTipText())) {
            lblEstadoUsuario.setToolTipText(lblEstadoUsuario.getText());
        }
        int reservaUsuario = anchoUsuario + 20; // borde izquierdo/derecho de pnlIzq
        boolean mostrar = anchoBarraEstado >= prefConTasa + 8 + reservaUsuario;
        if (lblEstadoTasa.isVisible() != mostrar) {
            lblEstadoTasa.setVisible(mostrar);
            pnlBarraEstado.revalidate();
        }
    }

    private javax.swing.ImageIcon iconoTituloOriginal;
    private javax.swing.ImageIcon iconoTituloEscalado48;

    private static final int TAM_TITULO_MIN = 12;
    private static final int TAM_TITULO_MAX = 48;
    // Constante L * S ≈ C (calibrada para que nombres <= 10 chars usen 48 px y >= 40 chars lleguen al piso de 12 px).
    private static final double CONSTANTE_ANCHO_TITULO = 480.0;

    /**
     * Fórmula inversa continua entre largo del nombre y tamaño base de fuente:
     * S(L) = clamp(round(480 / max(L, 1)), 12, 48).
     * Monótona decreciente y proporcional al ancho visual estimado.
     */
    static int calcularTamanoBaseTitulo(String texto) {
        String limpio = (texto != null) ? texto.trim() : "";
        if (limpio.isEmpty()) {
            return TAM_TITULO_MAX;
        }
        int calculado = (int) Math.round(CONSTANTE_ANCHO_TITULO / limpio.length());
        return Math.clamp(calculado, TAM_TITULO_MIN, TAM_TITULO_MAX);
    }

    /** Ubica icono+texto del título según el ancho disponible real (H6).
     *  No descuenta el icono antes de llamar a AjusteTextoUi.tamanoFuenteQueCabe
     *  porque esa utilidad ya incluye icono + iconTextGap + insets (evita doble conteo). */
    private void ajustarTituloCabecera(int anchoDisp, int altoCab) {
        if (iconoTituloOriginal == null && jLabel38.getIcon() != null) {
            iconoTituloOriginal = jLabel38.getIcon() instanceof javax.swing.ImageIcon img ? img : null;
        }
        Object completoObj = jLabel38.getClientProperty("ui.tituloCompleto");
        String completo = (completoObj instanceof String s && !s.isEmpty())
                ? s : (jLabel38.getText() != null ? jLabel38.getText() : "");
        if (!completo.isEmpty()) {
            jLabel38.setToolTipText(completo);
            jLabel38.setText(anchoDisp < 24 ? "" : completo);
        }
        Object baseObj = jLabel38.getClientProperty("ui.tamFuenteBaseTitulo");
        int base = baseObj instanceof Integer tamBase ? tamBase : calcularTamanoBaseTitulo(completo);
        int tope = Math.max(TAM_TITULO_MIN, Math.min(52, Math.round(base * EscalaTexto.factor())));
        java.awt.Font fuenteBase = new java.awt.Font("Zilla Slab",
                java.awt.Font.BOLD | java.awt.Font.ITALIC, base);

        int cabe = -1;
        // 1) Icono completo (96×96) si el texto cabe al menos a 18 pt
        if (iconoTituloOriginal != null && anchoDisp >= 140) {
            jLabel38.setIcon(iconoTituloOriginal);
            cabe = AjusteTextoUi.tamanoFuenteQueCabe(jLabel38, fuenteBase, 18, tope, anchoDisp);
        }
        // 2) Icono reducido (48×48) si el texto cabe al menos a 14 pt
        if (cabe < 0 && iconoTituloOriginal != null && anchoDisp >= 80) {
            if (iconoTituloEscalado48 == null) {
                iconoTituloEscalado48 = new javax.swing.ImageIcon(iconoTituloOriginal.getImage()
                        .getScaledInstance(48, 48, java.awt.Image.SCALE_SMOOTH));
            }
            jLabel38.setIcon(iconoTituloEscalado48);
            cabe = AjusteTextoUi.tamanoFuenteQueCabe(jLabel38, fuenteBase, 14, tope, anchoDisp);
        }
        // 3) Sin icono: todo el ancho disponible para el nombre completo (hasta TAM_TITULO_MIN = 12)
        if (cabe < 0) {
            jLabel38.setIcon(null);
            if (anchoDisp > 0) {
                cabe = AjusteTextoUi.tamanoFuenteQueCabe(jLabel38, fuenteBase, TAM_TITULO_MIN, tope, anchoDisp);
            }
        }
        // 4) Nombre muy largo en ventana estrecha: 2 líneas HTML sin truncar (mínimo 12 px)
        boolean usoHtml = false;
        if (cabe < 0 && !completo.isEmpty() && anchoDisp >= 90) {
            String esc = completo.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
            int anchoHtml = Math.max(40, anchoDisp - jLabel38.getInsets().left - jLabel38.getInsets().right - 4);
            jLabel38.setText("<html><div style='width:" + anchoHtml + "px;text-align:right;'>" + esc + "</div></html>");
            int tamHtml = Math.max(TAM_TITULO_MIN, Math.min(13, tope));
            jLabel38.setFont(new java.awt.Font("Zilla Slab",
                    java.awt.Font.BOLD | java.awt.Font.ITALIC, tamHtml));
            javax.swing.text.View view = (javax.swing.text.View) jLabel38.getClientProperty(
                    javax.swing.plaf.basic.BasicHTML.propertyKey);
            if (view != null) {
                view.setSize(anchoHtml, 0);
                if (view.getPreferredSpan(javax.swing.text.View.Y_AXIS) > altoCab - 4) {
                    tamHtml = TAM_TITULO_MIN;
                    jLabel38.setFont(new java.awt.Font("Zilla Slab",
                            java.awt.Font.BOLD | java.awt.Font.ITALIC, tamHtml));
                }
            }
            int baseParaEscala = Math.max(1, Math.round(tamHtml / Math.max(0.01f, EscalaTexto.factor())));
            jLabel38.putClientProperty("escalaTexto.baseFont", new java.awt.Font("Zilla Slab",
                    java.awt.Font.BOLD | java.awt.Font.ITALIC, baseParaEscala));
            jLabel38.putClientProperty(AjusteTextoUi.PROP_TRUNCADO_INTENCIONAL, null);
            usoHtml = true;
        }
        if (!usoHtml) {
            int tam = cabe > 0 ? cabe : TAM_TITULO_MIN;
            java.awt.Font fuenteFit = new java.awt.Font("Zilla Slab",
                    java.awt.Font.BOLD | java.awt.Font.ITALIC, tam);
            jLabel38.setFont(fuenteFit);
            int baseParaEscala = Math.max(1, Math.round(tam / Math.max(0.01f, EscalaTexto.factor())));
            jLabel38.putClientProperty("escalaTexto.baseFont", new java.awt.Font("Zilla Slab",
                    java.awt.Font.BOLD | java.awt.Font.ITALIC, baseParaEscala));
            if (cabe < 0) {
                AjusteTextoUi.marcarTruncadoIntencional(jLabel38);
            } else {
                jLabel38.putClientProperty(AjusteTextoUi.PROP_TRUNCADO_INTENCIONAL, null);
            }
        }
    }

    /** Ancho mínimo real del conmutador de modo (texto más largo + flecha + padding). */
    private int anchoRequeridoModoAtencion() {
        if (cbModoAtencionGlobal == null) return 0;
        java.awt.FontMetrics fm = cbModoAtencionGlobal.getFontMetrics(cbModoAtencionGlobal.getFont());
        int maxTexto = 0;
        if (fm != null) {
            for (String nombre : NOMBRES_MODOS_ATENCION) {
                if (nombre != null) {
                    maxTexto = Math.max(maxTexto, fm.stringWidth(nombre));
                }
            }
        }
        java.awt.Insets in = cbModoAtencionGlobal.getInsets();
        int combo = maxTexto + (in != null ? in.left + in.right : 0) + 30;
        int label = 0;
        if (panelConmutadorModoGlobal != null && panelConmutadorModoGlobal.getComponentCount() > 0) {
            java.awt.Component norte = panelConmutadorModoGlobal.getComponent(0);
            label = norte != null ? norte.getPreferredSize().width : 0;
        }
        int contenido = Math.max(combo, label);
        int paddingPanel = 22;
        if (panelConmutadorModoGlobal != null) {
            java.awt.Insets pin = panelConmutadorModoGlobal.getInsets();
            if (pin != null) paddingPanel = pin.left + pin.right;
        }
        return contenido + paddingPanel;
    }

    /** Reubica los paneles principales (barra lateral, banner, pestañas) al tamano actual. */
    private void reacomodarComponentes() {
        java.awt.Container cp = getContentPane();
        int ancho = cp.getWidth();
        int alto = cp.getHeight();
        if (ancho <= 0 || alto <= 0) {
            return;
        }
        int anchoBarra = Math.min(220, EscalaTexto.tamano(ANCHO_BARRA_LATERAL));
        int altoCab = Math.min(110, Math.max(ALTO_CABECERA, EscalaTexto.tamano(82)));
        int altoEstado = Math.max(ALTO_BARRA_ESTADO, EscalaTexto.tamano(ALTO_BARRA_ESTADO));

        if (scrollBarraLateral != null) {
            scrollBarraLateral.setBounds(0, 0, anchoBarra, alto);
        } else if (jPanel1 != null) {
            jPanel1.setBounds(0, 0, anchoBarra, alto);
        }
        int wTasaDeseado = Math.min(390, EscalaTexto.tamano(305));
        int wModoDeseado = Math.max(Math.min(360, EscalaTexto.tamano(280)),
                anchoRequeridoModoAtencion());
        int disponibleCab = Math.max(0, ancho - anchoBarra - 20);
        int minTitulo = Math.max(90, Math.min(180, disponibleCab / 5));
        int maxSuma = Math.max(0, disponibleCab - 13 - minTitulo);
        boolean mostrarBannerTasa = true;
        int wTasa = Math.min(wTasaDeseado, Math.max(210, maxSuma - wModoDeseado));
        if (wTasa + wModoDeseado > maxSuma) {
            mostrarBannerTasa = false;
            wTasa = 0;
        }
        wTasa = Math.max(0, Math.min(wTasa, maxSuma));
        int wModo = Math.max(0, Math.min(wModoDeseado, maxSuma - wTasa));
        int hBannerItem = Math.max(65, altoCab - 16);
        if (lblBannerTasa != null) {
            if (lblBannerTasa.isVisible() != mostrarBannerTasa) {
                lblBannerTasa.setVisible(mostrarBannerTasa);
            }
            lblBannerTasa.setBounds(anchoBarra + 5, 8, wTasa, hBannerItem);
        }
        int xModo = anchoBarra + 5 + wTasa + 10;
        if (panelConmutadorModoGlobal != null) {
            panelConmutadorModoGlobal.setBounds(xModo, 8, wModo, hBannerItem);
            try {
                cp.setComponentZOrder(panelConmutadorModoGlobal, 0);
            } catch (Exception ignored) {}
        }
        if (jLabel38 != null) {
            int xTitulo = xModo + wModo + 8;
            int anchoDisp = Math.max(0, ancho - xTitulo - 10);
            ajustarTituloCabecera(anchoDisp, altoCab);
            jLabel38.setBounds(xTitulo, 0, anchoDisp, altoCab);
        }
        if (jTabbedPane1 != null) {
            int yTabs = altoCab + 4;
            int altoTabs = Math.max(150, alto - yTabs - altoEstado);
            jTabbedPane1.setBounds(anchoBarra, yTabs,
                    Math.max(200, ancho - anchoBarra), altoTabs);
        }
        if (pnlBarraEstado != null) {
            pnlBarraEstado.setBounds(anchoBarra, alto - altoEstado,
                    Math.max(200, ancho - anchoBarra), altoEstado);
            ajustarVisibilidadTasaEstado(anchoBarraEstado(ancho, anchoBarra));
        }
    }

    /** Refresca desde la BD la vista que acaba de hacerse visible (pestaña activa). */
    private void refrescarVistaVisible(String title) {
        refrescarVistaVisible(jTabbedPane1 != null ? jTabbedPane1.getSelectedIndex() : -1, title);
    }

    private void refrescarVistaVisible(int idx, String title) {
        if (idx == 5) {
            if (politicaAcceso.permite(PoliticaAcceso.Accion.CONSULTAR_HISTORIAL)) {
                ListarPedidos();
            }
            return;
        }
        if (title == null) return;
        switch (title) {
            case "Mesas" -> {
                refrescarPanelMesasActual();
            }
            case "Panel" -> {
                panelSalas();
            }
            case "Salas" -> ListarSalas();
            case "Platos" -> {
                int selIdx = jTabbedPane1.getSelectedIndex();
                if (selIdx == 3) {
                    refrescarMenuPlatos();
                } else {
                    ListarPlatos(TablePlatos, "");
                    if (cacheCategoriasActivas.isEmpty()) {
                        cargarCategorias();
                    }
                }
            }
            case "Catálogo de Platos" -> {
                ListarPlatos(TablePlatos, "");
                if (cacheCategoriasActivas.isEmpty()) {
                    cargarCategorias();
                }
            }
            case "Datos de la Empresa" -> ListarConfig();
            case "Usuarios" -> ListarUsuarios();
            case "Dashboard" -> { if (politicaAcceso.esAdministrador()) cargarDashboardYClientes(); }
            case "Atención Directa (Split)" -> {
                if (panelSplitScreen != null && !salasCache.isEmpty()) {
                    panelSplitScreen.actualizarSalas(salasCache, salaIdAPrefijo);
                }
            }
            default -> { }
        }
    }

    /** Patrón Observer: registra qué vistas se refrescan cuando cambian los datos. */
    private void configurarObservadoresVistas() {
        RefrescoVistas.limpiar();
        RefrescoVistas.suscribir(RefrescoVistas.PLATOS, carga -> {
            refrescarMenuPlatos();
            if (TablePlatos != null) {
                ListarPlatos(TablePlatos, txtBuscarAdminPlatos != null ? txtBuscarAdminPlatos.getText().trim() : "");
            }
            if (panelSplitScreen != null) {
                panelSplitScreen.refrescarPlatos(carga);
            }
        });
        RefrescoVistas.suscribir(RefrescoVistas.CATEGORIAS, this::cargarCategorias);
        RefrescoVistas.suscribir(RefrescoVistas.CATEGORIAS, this::refrescarMenuPlatos);
        RefrescoVistas.suscribir(RefrescoVistas.SALAS, this::panelSalas);
        RefrescoVistas.suscribir(RefrescoVistas.MESAS, this::refrescarPanelMesasActual);
        RefrescoVistas.suscribir(RefrescoVistas.PEDIDOS, carga -> {
            refrescarPanelMesasActual();
            ListarPedidos();
            if (ped != null && ped.getId() > 0 && jTabbedPane1.getSelectedIndex() == 4) {
                if (carga instanceof Modelo.ResultadoActualizacionPrecios res) {
                    if (res.pedidosAfectados() == null || res.pedidosAfectados().isEmpty() || res.pedidosAfectados().contains(ped.getId())) {
                        cargarPedidoEnPantalla(ped.getId(), btnFinalizar.isEnabled());
                    }
                } else if (carga instanceof List<?> lista) {
                    if (lista.contains(ped.getId())) {
                        cargarPedidoEnPantalla(ped.getId(), btnFinalizar.isEnabled());
                    }
                }
            }
            if (panelSplitScreen != null) {
                panelSplitScreen.refrescarPedidos(carga);
            }
        });
        RefrescoVistas.suscribir(RefrescoVistas.HISTORIAL, this::ListarPedidos);
        RefrescoVistas.suscribir(RefrescoVistas.USUARIOS, this::ListarUsuarios);
        RefrescoVistas.suscribir(RefrescoVistas.CONFIG, this::ListarConfig);
        RefrescoVistas.suscribir(RefrescoVistas.DASHBOARD, () -> { if (politicaAcceso.esAdministrador()) cargarDashboardYClientes(); });
        iniciarRefrescoPeriodicoModos();
        iniciarVigilanciaSesion();
    }

    /** Vuelve a leer el menú/selector de platos (pestaña de toma de pedido). */
    private void refrescarMenuPlatos() {
        if (tblTemPlatos != null) {
            ListarPlatos(tblTemPlatos, txtBuscarPlato != null ? txtBuscarPlato.getText() : "");
        }
    }

    /**
     * Refresco permanente: cada 30 s relee la vista del modo visible (A/B/C/Clásico)
     * para que ningún mapa quede obsoleto (p. ej. cambios desde otro terminal, que el
     * bus en-proceso no recibe). Solo relee; no mueve selección ni foco. Desactivado
     * en E2E para no interferir con pruebas guiadas.
     */
    private void iniciarRefrescoPeriodicoModos() {
        if (temporizadorRefrescoModos != null) {
            return;
        }
        if ("SI".equals(System.getProperty("e2e.permitir"))) {
            return;
        }
        temporizadorRefrescoModos = new javax.swing.Timer(30000, e -> refrescarVistaModoVisible());
        temporizadorRefrescoModos.setRepeats(true);
        temporizadorRefrescoModos.setCoalesce(true);
        temporizadorRefrescoModos.start();
    }

    /**
     * Revoca la sesión en caliente cuando el usuario es desactivado o pierde su
     * rol, aunque no intente ejecutar ninguna acción. Se comprueba al recuperar
     * el foco de la ventana y cada minuto, con una ventana mínima de 5 s entre
     * consultas para no saturar la BD.
     */
    private void iniciarVigilanciaSesion() {
        if (temporizadorVigenciaSesion != null) {
            return;
        }
        addWindowFocusListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowGainedFocus(java.awt.event.WindowEvent e) {
                verificarVigenciaSesion();
            }
        });
        temporizadorVigenciaSesion = new javax.swing.Timer(60000, e -> verificarVigenciaSesion());
        temporizadorVigenciaSesion.setRepeats(true);
        temporizadorVigenciaSesion.setCoalesce(true);
        temporizadorVigenciaSesion.start();
    }

    private void verificarVigenciaSesion() {
        if (revocacionEnCurso || verificacionVigenciaEnProgreso
                || usuarioActual == null || usuarioActual.getId() <= 0) {
            return;
        }
        long ahora = System.currentTimeMillis();
        if (ahora - ultimaVerificacionVigenciaMs < 5000L) {
            return;
        }
        ultimaVerificacionVigenciaMs = ahora;
        verificacionVigenciaEnProgreso = true;
        final int usuarioId = usuarioActual.getId();
        final String rolEsperado = usuarioActual.getRol();
        final java.util.function.BooleanSupplier remoto = verificadorVigenciaRemota;
        new javax.swing.SwingWorker<Boolean, Void>() {
            @Override
            protected Boolean doInBackground() {
                if (remoto != null) {
                    return remoto.getAsBoolean();
                }
                return lgDao.esUsuarioActivoConRol(usuarioId, rolEsperado);
            }

            @Override
            protected void done() {
                verificacionVigenciaEnProgreso = false;
                if (revocacionEnCurso) {
                    return;
                }
                boolean activo;
                try {
                    activo = get();
                } catch (Exception ex) {
                    notificarEstadoBd(false);
                    Throwable causa = ex.getCause() != null ? ex.getCause() : ex;
                    java.util.logging.Logger.getLogger(Sistema.class.getName())
                            .log(java.util.logging.Level.FINE,
                                    "No se pudo verificar la vigencia de la sesión; se reintentará: " + causa.getMessage());
                    return;
                }
                if (!activo) {
                    cerrarPorRevocacion();
                    return;
                }
                notificarEstadoBd(true);
                if (remoto != null && politicaAcceso != null) {
                    java.util.Set<PoliticaAcceso.Accion> vigentes = java.util.Set.copyOf(politicaAcceso.permisos());
                    if (!vigentes.equals(ultimosPermisosAplicados)) {
                        ultimosPermisosAplicados = vigentes;
                        aplicarAccesosInterfaz();
                    }
                }
            }
        }.execute();
    }

    private void detenerTemporizadores() {
        if (temporizadorVigenciaSesion != null) {
            temporizadorVigenciaSesion.stop();
        }
        if (temporizadorRefrescoModos != null) {
            temporizadorRefrescoModos.stop();
        }
        if (timerReloj != null) {
            timerReloj.stop();
        }
    }

    private void cerrarPorRevocacion() {
        if (revocacionEnCurso) {
            return;
        }
        revocacionEnCurso = true;
        detenerTemporizadores();
        if (alCerrarSesion != null) {
            Thread.ofVirtual().name("cierre-sesion-revocado").start(alCerrarSesion);
        }
        if (usuarioActual != null) {
            usuarioActual.setActivo(false);
        }
        JOptionPane.showMessageDialog(this,
                "Tu cuenta fue desactivada o cambió de rol. La sesión ha sido revocada.",
                "Acceso revocado", JOptionPane.ERROR_MESSAGE);
        this.dispose();
        restaurante.Restaurante.lanzarLogin();
    }

    private void refrescarVistaModoVisible() {
        if (!isVisible() || jTabbedPane1 == null) {
            return;
        }
        try {
            java.awt.Component sel = jTabbedPane1.getSelectedComponent();
            if (sel == null) {
                return;
            }
            if (panelSplitScreen != null && javax.swing.SwingUtilities.isDescendingFrom(panelSplitScreen, sel)) {
                panelSplitScreen.refrescarMapa();
                return;
            }
            int idxSel = jTabbedPane1.getSelectedIndex();
            if (idxSel == jTabbedPane1.indexOfTab("Mesas")) {
                refrescarPanelMesasActual();
            } else if (idxSel == jTabbedPane1.indexOfTab("Panel")) {
                panelSalas();
            }
        } catch (Exception ignored) {
        }
    }

    /** Reconstruye la cuadrícula de mesas de la sala actualmente abierta, si la hay. */
    private void refrescarPanelMesasActual() {
        if (idSalaActualMesas > 0 && cantMesasActual > 0 && nombreSalaActualMesas != null) {
            panelMesas(idSalaActualMesas, nombreSalaActualMesas, cantMesasActual);
        } else if (!salasCache.isEmpty()) {
            Salas s = salasCache.get(0);
            panelMesas(s.getId(), s.getNombre(), s.getMesas(), s.esBarra());
        }
        refrescarBarraSalasMesas();
    }

    /**
     * Aplica una medida estándar (ancho/alto) a los botones con texto, según la
     * recomendación de ergonomía para interfaces de escritorio. Se omiten los botones
     * de glifos o con icono (numpad, navegación lateral, +/- cantidades, etc.).
     */
    private void aplicarMedidaEstandarBotones(java.awt.Container contenedor, java.util.Set<java.awt.Component> excluidos) {
        if (contenedor == null) return;
        for (java.awt.Component c : contenedor.getComponents()) {
            if (c instanceof javax.swing.JButton boton && !excluidos.contains(c)) {
                String texto = boton.getText();
                boolean esGlifo = texto == null || texto.trim().length() <= 2;
                if (!esGlifo) {
                    // No congelar el tamaño aquí: esta pasada corre antes de
                    // solidificarBotones (BOLD) y de la escala. Solo se registra
                    // la medida base; aplicarEscalaTextoSistema re-mide después (P1).
                    AjusteTextoUi.registrarMedidaEstandar(boton, ANCHO_BOTON_ESTANDAR, ALTO_BOTON_ESTANDAR);
                }
                aplicarTooltipsDefecto(boton);
            }
            if (c instanceof java.awt.Container sub && !excluidos.contains(sub)) {
                aplicarMedidaEstandarBotones(sub, excluidos);
            }
        }
    }

    /**
     * Garantiza tooltip en un botón (usa su texto si no tiene) y, para contenedores,
     * lo aplica recursivamente. Usado en ventanas de diálogo construidas bajo demanda.
     */
    public static void aplicarTooltipsDefecto(java.awt.Component comp) {
        if (comp instanceof javax.swing.JButton boton) {
            String tip = boton.getToolTipText();
            String texto = boton.getText();
            if ((tip == null || tip.isBlank()) && texto != null && !texto.isBlank()) {
                boton.setToolTipText(texto.trim());
            }
            return;
        }
        if (comp instanceof java.awt.Container cont) {
            for (java.awt.Component hijo : cont.getComponents()) {
                aplicarTooltipsDefecto(hijo);
            }
        }
    }

    private Controlador.CategoriaControlador categoriaControlador() {
        if (categoriaControlador == null) {
            if (adaptadorConfigHttp != null
                    || com.restaurante.swing.cliente.EnsambladorLoginSwing.hayApiConfiguradaEnEntorno()) {
                throw new IllegalStateException(
                        "En modo remoto deben inyectarse los controladores de catálogo HTTP.");
            }
            categoriaControlador = new Controlador.CategoriaControlador(
                    new Servicio.CategoriaServicio(new Modelo.CategoriaDao(), politicaAcceso));
        }
        return categoriaControlador;
    }

    private Controlador.FavoritoControlador favoritoControlador() {
        if (favoritoControlador == null) {
            if (adaptadorConfigHttp != null
                    || com.restaurante.swing.cliente.EnsambladorLoginSwing.hayApiConfiguradaEnEntorno()) {
                throw new IllegalStateException(
                        "En modo remoto deben inyectarse los controladores de catálogo HTTP.");
            }
            favoritoControlador = new Controlador.FavoritoControlador(
                    new Servicio.FavoritoServicio(new Modelo.FavoritoDao(), politicaAcceso));
        }
        return favoritoControlador;
    }

    boolean autorizar(PoliticaAcceso.Accion accion) {
        if (revocacionEnCurso) {
            return false;
        }
        if (verificadorVigenciaRemota != null) {
            if (usuarioActual != null && !usuarioActual.isActivo()) {
                cerrarPorRevocacion();
                return false;
            }
            verificarVigenciaSesion();
        } else if (usuarioActual != null && usuarioActual.getId() > 0) {
            boolean activo;
            try {
                activo = lgDao.esUsuarioActivoConRol(usuarioActual.getId(), usuarioActual.getRol());
            } catch (Exception ex) {
                java.util.logging.Logger.getLogger(Sistema.class.getName())
                        .warning("No se pudo verificar el estado activo del usuario #" + usuarioActual.getId() + " en la BD; acceso denegado por seguridad: " + ex.getMessage());
                JOptionPane.showMessageDialog(this,
                        "No se pudo verificar el estado de su cuenta con la base de datos por un error de conexión.\nPor seguridad, la acción ha sido denegada.",
                        "Error de verificación", JOptionPane.WARNING_MESSAGE);
                return false;
            }
            if (!activo) {
                cerrarPorRevocacion();
                return false;
            }
        }
        if (politicaAcceso.permite(accion)) {
            return true;
        }
        JOptionPane.showMessageDialog(this,
                "Tu rol no permite realizar esta acción.",
                "Acceso restringido", JOptionPane.WARNING_MESSAGE);
        return false;
    }

    private javax.swing.JPanel crearPanelRolesAccesos() {
        javax.swing.JPanel panel = new javax.swing.JPanel(new java.awt.BorderLayout(8, 8));
        panel.setBorder(javax.swing.BorderFactory.createEmptyBorder(12, 12, 12, 12));
        javax.swing.JPanel norte = new javax.swing.JPanel(new java.awt.BorderLayout(8, 4));
        norte.add(new javax.swing.JLabel("Rol:"), java.awt.BorderLayout.WEST);
        cbRolAccesos = new javax.swing.JComboBox<>(Servicio.RolesSistema.todos().toArray(String[]::new));
        norte.add(cbRolAccesos, java.awt.BorderLayout.CENTER);
        javax.swing.JLabel avisoAdmin = new javax.swing.JLabel(
                "Administrador conserva todos los permisos y no puede modificarse.");
        avisoAdmin.setForeground(new java.awt.Color(0, 90, 90));
        norte.add(avisoAdmin, java.awt.BorderLayout.SOUTH);
        panel.add(norte, java.awt.BorderLayout.NORTH);

        pnlListaPermisosRol = new javax.swing.JPanel();
        pnlListaPermisosRol.setLayout(new javax.swing.BoxLayout(pnlListaPermisosRol, javax.swing.BoxLayout.Y_AXIS));
        java.util.Map<String, java.util.List<PoliticaAcceso.Accion>> grupos = new java.util.LinkedHashMap<>();
        for (PoliticaAcceso.Accion accion : PoliticaAcceso.Accion.values()) {
            grupos.computeIfAbsent(accion.grupo(), ignorado -> new java.util.ArrayList<>()).add(accion);
        }
        for (var grupo : grupos.entrySet()) {
            javax.swing.JLabel titulo = new javax.swing.JLabel(grupo.getKey());
            titulo.setFont(titulo.getFont().deriveFont(java.awt.Font.BOLD, 13f));
            titulo.setBorder(javax.swing.BorderFactory.createEmptyBorder(8, 0, 3, 0));
            pnlListaPermisosRol.add(titulo);
            for (PoliticaAcceso.Accion accion : grupo.getValue()) {
                javax.swing.JCheckBox check = new javax.swing.JCheckBox(accion.etiqueta());
                if (accion.soloAdministrador()) {
                    check.setToolTipText("Permiso reservado al Administrador por seguridad.");
                }
                checksPermisosRol.put(accion, check);
                pnlListaPermisosRol.add(check);
            }
        }
        panel.add(new javax.swing.JScrollPane(pnlListaPermisosRol), java.awt.BorderLayout.CENTER);

        javax.swing.JPanel sur = new javax.swing.JPanel(new java.awt.BorderLayout(8, 4));
        lblEstadoPermisosRol = new javax.swing.JLabel(" ");
        sur.add(lblEstadoPermisosRol, java.awt.BorderLayout.CENTER);
        btnGuardarPermisosRol = new javax.swing.JButton("Guardar permisos");
        btnGuardarPermisosRol.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        botonSolido(btnGuardarPermisosRol, IconosSistema.VERDE_PRIMARIO, java.awt.Color.WHITE);
        IconosSistema.aplicar(btnGuardarPermisosRol, IconosSistema.Tipo.GUARDAR, 16, java.awt.Color.WHITE);
        btnGuardarPermisosRol.addActionListener(e -> guardarPermisosRolSeleccionado());
        sur.add(btnGuardarPermisosRol, java.awt.BorderLayout.EAST);
        panel.add(sur, java.awt.BorderLayout.SOUTH);
        cbRolAccesos.addActionListener(e -> cargarPermisosRolSeleccionado());
        cargarPermisosRolSeleccionado();
        return panel;
    }

    private void cargarPermisosRolSeleccionado() {
        if (cbRolAccesos == null || pnlListaPermisosRol == null) return;
        if (adaptadorConfigHttp != null && adaptadorOperacionHttp == null) {
            cbRolAccesos.setEnabled(false);
            for (javax.swing.JCheckBox check : checksPermisosRol.values()) {
                check.setSelected(false);
                check.setEnabled(false);
            }
            btnGuardarPermisosRol.setEnabled(false);
            lblEstadoPermisosRol.setText("En modo remoto, los roles requieren adaptador de operación HTTP.");
            return;
        }
        final String rol = (String) cbRolAccesos.getSelectedItem();
        final boolean administrador = Servicio.RolesSistema.ADMINISTRADOR.equals(rol);
        final boolean puedeEditar = politicaAcceso.esAdministrador()
                && politicaAcceso.permite(PoliticaAcceso.Accion.GESTIONAR_ROLES_ACCESOS);
        btnGuardarPermisosRol.setEnabled(false);
        lblEstadoPermisosRol.setText("Cargando permisos...");
        final long miVersion = ++versionCargaPermisosRol;
        Servicio.ConcurrenciaServicio.ejecutarAsync(
                () -> {
                    if (adaptadorOperacionHttp != null) {
                        var matriz = adaptadorOperacionHttp.obtenerPermisosRol(rol);
                        java.util.EnumSet<PoliticaAcceso.Accion> set = java.util.EnumSet.noneOf(PoliticaAcceso.Accion.class);
                        matriz.permisos().forEach((nombre, activo) -> {
                            if (Boolean.TRUE.equals(activo)) {
                                try {
                                    set.add(PoliticaAcceso.Accion.valueOf(nombre));
                                } catch (IllegalArgumentException ignored) {
                                }
                            }
                        });
                        return java.util.Collections.unmodifiableSet(set);
                    }
                    return configuracionAccesos.cargarPermisos(rol);
                },
                permisos -> {
                    if (miVersion != versionCargaPermisosRol || !java.util.Objects.equals(rol, cbRolAccesos.getSelectedItem())) {
                        return;
                    }
                    for (var entrada : checksPermisosRol.entrySet()) {
                        PoliticaAcceso.Accion accion = entrada.getKey();
                        javax.swing.JCheckBox check = entrada.getValue();
                        check.setSelected(administrador || permisos.contains(accion));
                        check.setEnabled(puedeEditar && !administrador && !accion.soloAdministrador());
                    }
                    lblEstadoPermisosRol.setText(administrador
                            ? "Acceso total fijo." : "Los cambios se aplican en el próximo inicio de sesión.");
                    btnGuardarPermisosRol.setEnabled(puedeEditar && !administrador);
                },
                ex -> {
                    if (miVersion != versionCargaPermisosRol) {
                        return;
                    }
                    for (javax.swing.JCheckBox check : checksPermisosRol.values()) {
                        check.setSelected(false);
                        check.setEnabled(false);
                    }
                    btnGuardarPermisosRol.setEnabled(false);
                    lblEstadoPermisosRol.setText("No se pudieron leer permisos; edición bloqueada por seguridad.");
                }
        );
    }

    private void guardarPermisosRolSeleccionado() {
        if (adaptadorConfigHttp != null && adaptadorOperacionHttp == null) {
            btnGuardarPermisosRol.setEnabled(false);
            lblEstadoPermisosRol.setText("En modo remoto, los roles requieren adaptador de operación HTTP.");
            return;
        }
        String rol = cbRolAccesos != null ? (String) cbRolAccesos.getSelectedItem() : null;
        if (!politicaAcceso.esAdministrador()
                || !politicaAcceso.permite(PoliticaAcceso.Accion.GESTIONAR_ROLES_ACCESOS)
                || Servicio.RolesSistema.ADMINISTRADOR.equals(rol)) {
            JOptionPane.showMessageDialog(this, "Solo un Administrador activo puede modificar permisos de otros roles.",
                    "Acceso restringido", JOptionPane.WARNING_MESSAGE);
            cargarPermisosRolSeleccionado();
            return;
        }
        java.util.Map<PoliticaAcceso.Accion, Boolean> cambios = new java.util.EnumMap<>(PoliticaAcceso.Accion.class);
        for (var entrada : checksPermisosRol.entrySet()) {
            cambios.put(entrada.getKey(), entrada.getValue().isSelected());
        }
        btnGuardarPermisosRol.setEnabled(false);
        lblEstadoPermisosRol.setText("Guardando permisos...");
        Servicio.ConcurrenciaServicio.ejecutarAsync(
                () -> {
                    if (adaptadorOperacionHttp != null) {
                        java.util.Map<String, Boolean> mapa = new java.util.LinkedHashMap<>();
                        cambios.forEach((k, v) -> mapa.put(k.name(), v));
                        adaptadorOperacionHttp.guardarPermisosRol(rol, mapa);
                    } else {
                        configuracionAccesos.guardarPermisos(rol, cambios, politicaAcceso,
                                usuarioActual != null ? usuarioActual.getId() : 0);
                    }
                    return null;
                },
                ignorado -> {
                    btnGuardarPermisosRol.setEnabled(true);
                    lblEstadoPermisosRol.setText("Permisos guardados; se aplicarán en el próximo inicio de sesión.");
                    mostrarAvisoEnBanda("Permisos del rol " + rol + " guardados exitosamente.");
                },
                ex -> {
                    btnGuardarPermisosRol.setEnabled(true);
                    lblEstadoPermisosRol.setText("No se pudieron guardar los permisos.");
                    JOptionPane.showMessageDialog(this, "No se pudieron guardar los permisos. No se aplicaron cambios.",
                            "Error al guardar", JOptionPane.ERROR_MESSAGE);
                    cargarPermisosRolSeleccionado();
                }
        );
    }

    @SuppressWarnings("unchecked")
    // <editor-fold defaultstate="collapsed" desc="Generated Code">//GEN-BEGIN:initComponents
    private void initComponents() {

        jPanel1 = new javax.swing.JPanel();
        labelLogo = new javax.swing.JLabel();
        btnSala = new javax.swing.JButton();
        btnVentas = new javax.swing.JButton();
        btnConfig = new javax.swing.JButton();
        LabelVendedor = new javax.swing.JLabel();
        tipo = new javax.swing.JLabel();
        btnUsuarios = new javax.swing.JButton();
        btnCategorias = new javax.swing.JButton();
        btnInicio = new javax.swing.JButton();
        btnPedidoRapido = new javax.swing.JButton();
        btnAtencionDirecta = new javax.swing.JButton();
        btnPlatos = new javax.swing.JButton();
        jLabel38 = new javax.swing.JLabel();
        jTabbedPane1 = new javax.swing.JTabbedPane();
        jPanel9 = new javax.swing.JPanel();
        jScrollPane8 = new javax.swing.JScrollPane();
        PanelSalas = new javax.swing.JPanel();
        jPanel4 = new javax.swing.JPanel();
        jScrollPane3 = new javax.swing.JScrollPane();
        tableSala = new javax.swing.JTable();
        jPanel10 = new javax.swing.JPanel();
        jLabel18 = new javax.swing.JLabel();
        txtNombreSala = new javax.swing.JTextField();
        btnRegistrarSala = new javax.swing.JButton();
        btnActualizarSala = new javax.swing.JButton();
        btnNuevoSala = new javax.swing.JButton();
        btnEliminarSala = new javax.swing.JButton();
        txtIdSala = new javax.swing.JTextField();
        jPanel35 = new javax.swing.JPanel();
        jPanel38 = new javax.swing.JPanel();
        jLabel33 = new javax.swing.JLabel();
        jPanel36 = new javax.swing.JPanel();
        txtMesas = new javax.swing.JTextField();
        jLabel19 = new javax.swing.JLabel();
        jPanel22 = new javax.swing.JPanel();
        jScrollPane9 = new javax.swing.JScrollPane();
        PanelMesas = new javax.swing.JPanel();
        jPanel23 = new javax.swing.JPanel();
        jPanel24 = new javax.swing.JPanel();
        txtBuscarPlato = new javax.swing.JTextField();
        jScrollPane10 = new javax.swing.JScrollPane();
        tblTemPlatos = new javax.swing.JTable();
        btnAddPlato = new javax.swing.JButton();
        btnLimpiarBuscar = new javax.swing.JButton();
        chkFiltroRapido = new javax.swing.JCheckBox("Auto-limpiar", true);
        chkFiltroRapido.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 11));
        chkFiltroRapido.setToolTipText("Al elegir un plato se limpia el filtro y se muestra en la lista completa");
        chkFiltroRapido.addItemListener(e -> {
            guardarPreferenciaFiltroRapido(chkFiltroRapido.isSelected());
        });
        jScrollPane11 = new javax.swing.JScrollPane();
        tableMenu = new javax.swing.JTable();
        jLabel6 = new javax.swing.JLabel();
        jScrollPane12 = new javax.swing.JScrollPane();
        txtComentario = new javax.swing.JTextPane();
        jLabel11 = new javax.swing.JLabel();
        totalMenu = new javax.swing.JLabel();
        btnGenerarPedido = new javax.swing.JButton();
        jButton2 = new javax.swing.JButton();
        btnEliminarTempPlato = new javax.swing.JButton();
        txtTempIdSala = new javax.swing.JTextField();
        txtTempNumMesa = new javax.swing.JTextField();
        jPanel25 = new javax.swing.JPanel();
        btnFinalizar = new javax.swing.JButton();
        totalFinalizar = new javax.swing.JLabel();
        jLabel17 = new javax.swing.JLabel();
        jScrollPane13 = new javax.swing.JScrollPane();
        tableFinalizar = new javax.swing.JTable();
        txtIdPedido = new javax.swing.JTextField();
        jLabel7 = new javax.swing.JLabel();
        jLabel8 = new javax.swing.JLabel();
        jLabel9 = new javax.swing.JLabel();
        txtFechaHora = new javax.swing.JTextField();
        txtSalaFinalizar = new javax.swing.JTextField();
        txtNumMesaFinalizar = new javax.swing.JTextField();
        btnPdfPedido = new javax.swing.JButton();
        btnModificarPedido = new javax.swing.JButton();
        txtIdHistorialPedido = new javax.swing.JTextField();
        jPanel6 = new javax.swing.JPanel();
        jScrollPane5 = new javax.swing.JScrollPane();
        TablePedidos = new javax.swing.JTable();
        jLabel16 = new javax.swing.JLabel();
        jPanel7 = new javax.swing.JPanel();
        jLabel32 = new javax.swing.JLabel();
        jPanel8 = new javax.swing.JPanel();
        txtIdConfig = new javax.swing.JTextField();
        jLabel30 = new javax.swing.JLabel();
        jLabel29 = new javax.swing.JLabel();
        txtTelefonoConfig = new javax.swing.JTextField();
        txtDireccionConfig = new javax.swing.JTextField();
        jLabel31 = new javax.swing.JLabel();
        txtMensaje = new javax.swing.JTextField();
        jLabelTasaConfig = new javax.swing.JLabel();
        txtTasaConfig = new javax.swing.JTextField();
        jLabelIvaConfig = new javax.swing.JLabel();
        txtIvaConfig = new javax.swing.JTextField();
        btnActualizarConfig = new javax.swing.JButton();
        jLabel27 = new javax.swing.JLabel();
        txtRucConfig = new javax.swing.JTextField();
        jLabel28 = new javax.swing.JLabel();
        txtNombreConfig = new javax.swing.JTextField();
        jPanel41 = new javax.swing.JPanel();
        jPanel42 = new javax.swing.JPanel();
        jPanel43 = new javax.swing.JPanel();
        jPanel44 = new javax.swing.JPanel();
        jPanel45 = new javax.swing.JPanel();
        jPanel40 = new javax.swing.JPanel();
        jPanel12 = new javax.swing.JPanel();
        jScrollPane6 = new javax.swing.JScrollPane();
        TableUsuarios = new javax.swing.JTable();
        jPanel15 = new javax.swing.JPanel();
        jLabel34 = new javax.swing.JLabel();
        jLabel35 = new javax.swing.JLabel();
        txtCorreo = new javax.swing.JTextField();
        txtPass = new javax.swing.JPasswordField();
        btnIniciar = new javax.swing.JButton();
        jLabel36 = new javax.swing.JLabel();
        txtNombre = new javax.swing.JTextField();
        jLabel37 = new javax.swing.JLabel();
        cbxRol = new javax.swing.JComboBox<>();
        jPanel16 = new javax.swing.JPanel();
        jPanel17 = new javax.swing.JPanel();
        jPanel18 = new javax.swing.JPanel();
        jPanel21 = new javax.swing.JPanel();
        jLabel39 = new javax.swing.JLabel();
        jPanel2 = new javax.swing.JPanel();
        jPanel11 = new javax.swing.JPanel();
        jLabel23 = new javax.swing.JLabel();
        txtNombrePlato = new javax.swing.JTextField();
        jLabel25 = new javax.swing.JLabel();
        txtPrecioPlato = new javax.swing.JTextField();
        btnGuardarPlato = new javax.swing.JButton();
        btnEditarPlato = new javax.swing.JButton();
        btnEliminarPlato = new javax.swing.JButton();
        btnNuevoPlato = new javax.swing.JButton();
        jPanel31 = new javax.swing.JPanel();
        jPanel33 = new javax.swing.JPanel();
        jPanel39 = new javax.swing.JPanel();
        jLabel40 = new javax.swing.JLabel();
        txtIdPlato = new javax.swing.JTextField();
        jScrollPane4 = new javax.swing.JScrollPane();
        TablePlatos = new javax.swing.JTable();

        setDefaultCloseOperation(javax.swing.WindowConstants.EXIT_ON_CLOSE);
        setTitle("Panel de Adminstración");
        setResizable(false);
        getContentPane().setLayout(new org.netbeans.lib.awtextra.AbsoluteLayout());

        jPanel1.setBackground(new java.awt.Color(255, 255, 255));

        labelLogo.setHorizontalAlignment(javax.swing.SwingConstants.CENTER);
        labelLogo.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        labelLogo.addMouseListener(new java.awt.event.MouseAdapter() {
            public void mouseClicked(java.awt.event.MouseEvent evt) {
                labelLogoMouseClicked(evt);
            }
        });

        btnSala.setBackground(new java.awt.Color(0, 0, 0));
        btnSala.setForeground(new java.awt.Color(255, 255, 255));
        btnSala.setIcon(iconoBarra("/Img/sala.png"));
        btnSala.setText("Salas");
        btnSala.setToolTipText("Gestión de Salas y distribución física de mesas");
        btnSala.setCursor(new java.awt.Cursor(java.awt.Cursor.DEFAULT_CURSOR));
        btnSala.setFocusable(false);
        btnSala.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnSalaActionPerformed(evt);
            }
        });

        btnVentas.setBackground(new java.awt.Color(0, 0, 0));
        btnVentas.setForeground(new java.awt.Color(255, 255, 255));
        btnVentas.setIcon(iconoBarra("/Img/pedidos.png"));
        btnVentas.setText("Pedidos");
        btnVentas.setToolTipText("Historial de pedidos, auditoría de ventas y cobros");
        btnVentas.setCursor(new java.awt.Cursor(java.awt.Cursor.DEFAULT_CURSOR));
        btnVentas.setFocusable(false);
        btnVentas.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnVentasActionPerformed(evt);
            }
        });

        btnConfig.setBackground(new java.awt.Color(0, 0, 0));
        btnConfig.setForeground(new java.awt.Color(255, 255, 255));
        btnConfig.setIcon(iconoBarra("/Img/config.png"));
        btnConfig.setText("Config");
        btnConfig.setToolTipText("Configuración general del sistema, empresa e impresora");
        btnConfig.setCursor(new java.awt.Cursor(java.awt.Cursor.DEFAULT_CURSOR));
        btnConfig.setFocusable(false);
        btnConfig.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnConfigActionPerformed(evt);
            }
        });

        LabelVendedor.setHorizontalAlignment(javax.swing.SwingConstants.CENTER);
        LabelVendedor.setText("Administrador");

        tipo.setForeground(new java.awt.Color(255, 255, 255));

        btnUsuarios.setBackground(new java.awt.Color(0, 0, 0));
        btnUsuarios.setForeground(new java.awt.Color(255, 255, 255));
        btnUsuarios.setIcon(iconoBarra("/Img/usuarios.png"));
        btnUsuarios.setText("Usuarios");
        btnUsuarios.setToolTipText("Gestión de usuarios operadores y control de accesos");
        btnUsuarios.setCursor(new java.awt.Cursor(java.awt.Cursor.DEFAULT_CURSOR));
        btnUsuarios.setFocusable(false);
        btnUsuarios.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnUsuariosActionPerformed(evt);
            }
        });

        btnPlatos.setBackground(new java.awt.Color(0, 0, 0));
        btnPlatos.setForeground(new java.awt.Color(255, 255, 255));
        btnPlatos.setIcon(iconoBarra("/Img/platos.png"));
        btnPlatos.setText("Platos");
        btnPlatos.setToolTipText("Catálogo general de platos, precios y productos");
        btnPlatos.setCursor(new java.awt.Cursor(java.awt.Cursor.DEFAULT_CURSOR));
        btnPlatos.setFocusable(false);
        btnPlatos.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnPlatosActionPerformed(evt);
            }
        });

        btnCategorias.setBackground(new java.awt.Color(0, 0, 0));
        btnCategorias.setForeground(new java.awt.Color(255, 255, 255));
        // Reuse platos icon or config icon
        btnCategorias.setIcon(iconoBarra("/Img/platos.png"));
        btnCategorias.setText("Categorías");
        btnCategorias.setToolTipText("Organización de platos por categorías y favoritos");
        btnCategorias.setCursor(new java.awt.Cursor(java.awt.Cursor.DEFAULT_CURSOR));
        btnCategorias.setFocusable(false);
        btnCategorias.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                if (!autorizar(PoliticaAcceso.Accion.GESTIONAR_PLATOS)) return;
                int idx = jTabbedPane1.indexOfTab("Categorías");
                if(idx != -1) jTabbedPane1.setSelectedIndex(idx);
            }
        });

        btnInicio.setBackground(new java.awt.Color(0, 0, 0));
        btnInicio.setForeground(new java.awt.Color(255, 255, 255));
        btnInicio.setIcon(iconoBarra("/Img/mesa.png"));
        btnInicio.setText("Inicio");
        btnInicio.setToolTipText("Mapa general de mesas y atención en salas");
        btnInicio.setHorizontalAlignment(javax.swing.SwingConstants.CENTER);
        btnInicio.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        btnInicio.setFocusable(false);
        btnInicio.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                LimpiarTableMenu();
                modoPedidoRapido = false;
                jTabbedPane1.setSelectedIndex(0);
                panelSalas();
            }
        });

        btnPedidoRapido.setBackground(java.awt.Color.BLACK);
        btnPedidoRapido.setForeground(java.awt.Color.WHITE);
        btnPedidoRapido.setIcon(iconoBarra("/Img/pedidos.png"));
        btnPedidoRapido.setText("Pedido rápido");
        btnPedidoRapido.setHorizontalAlignment(javax.swing.SwingConstants.CENTER);
        btnPedidoRapido.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        btnPedidoRapido.setFocusable(false);
        btnPedidoRapido.setToolTipText("Registrar un pedido para llevar sin asignarlo a una mesa");
        btnPedidoRapido.addActionListener(e -> abrirPedidoRapido());

        btnAtencionDirecta.setBackground(java.awt.Color.BLACK);
        btnAtencionDirecta.setForeground(java.awt.Color.WHITE);
        btnAtencionDirecta.setIcon(iconoBarra("/Img/mesa.png"));
        btnAtencionDirecta.setText("Atn. directa");
        btnAtencionDirecta.setHorizontalAlignment(javax.swing.SwingConstants.CENTER);
        btnAtencionDirecta.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        btnAtencionDirecta.setFocusable(false);
        btnAtencionDirecta.setToolTipText("Atención directa: Acceso rápido a atención de mesas");
        btnAtencionDirecta.addActionListener(e -> abrirAtencionDirectaSegunModo());

        btnDashboard = new javax.swing.JButton("Dashboard");
        btnDashboard.setBackground(new java.awt.Color(0, 0, 0));
        btnDashboard.setForeground(new java.awt.Color(255, 255, 255));
        btnDashboard.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        btnDashboard.setIcon(iconoBarra("/Img/pedidos.png"));
        btnDashboard.setToolTipText("Tablero de control: métricas y gráficos de ventas");
        btnDashboard.setHorizontalAlignment(javax.swing.SwingConstants.CENTER);
        btnDashboard.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        btnDashboard.setFocusable(false);
        btnDashboard.addActionListener(e -> {
            int idx = jTabbedPane1.indexOfTab("Dashboard");
            if (idx != -1) {
                if (jTabbedPane1.getSelectedIndex() == idx) {
                    javax.swing.SwingUtilities.invokeLater(() -> refrescarVistaVisible(idx, "Dashboard"));
                } else {
                    jTabbedPane1.setSelectedIndex(idx);
                }
            }
        });

        btnInventario = new javax.swing.JButton("Inventario");
        btnInventario.setBackground(new java.awt.Color(0, 0, 0));
        btnInventario.setForeground(new java.awt.Color(255, 255, 255));
        btnInventario.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        btnInventario.setIcon(iconoBarra("/Img/producto.png"));
        btnInventario.setToolTipText("Existencias, alertas, entradas y ajustes de productos inventariables");
        btnInventario.setHorizontalAlignment(javax.swing.SwingConstants.CENTER);
        btnInventario.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        btnInventario.setFocusable(false);
        btnInventario.addActionListener(e -> abrirDialogoInventario());

        btnAcercaDe = new javax.swing.JButton("Acerca de");
        btnAcercaDe.setBackground(new java.awt.Color(0, 0, 0));
        btnAcercaDe.setForeground(new java.awt.Color(255, 255, 255));
        btnAcercaDe.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        btnAcercaDe.setIcon(iconoBarra("/Img/capip_icon.png"));
        btnAcercaDe.setHorizontalAlignment(javax.swing.SwingConstants.CENTER);
        btnAcercaDe.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        btnAcercaDe.setFocusable(false);
        btnAcercaDe.setToolTipText("Información de CAPIP Sistemas C.A., soporte y licencia");
        btnAcercaDe.addActionListener(e -> {
            int idx = jTabbedPane1.indexOfTab("Acerca de");
            if (idx != -1) {
                jTabbedPane1.setEnabledAt(idx, true);
                jTabbedPane1.setSelectedIndex(idx);
            }
        });

        javax.swing.GroupLayout jPanel1Layout = new javax.swing.GroupLayout(jPanel1);
        jPanel1.setLayout(jPanel1Layout);
        jPanel1Layout.setHorizontalGroup(
            jPanel1Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addComponent(btnSala, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
            .addComponent(btnVentas, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
            .addComponent(btnConfig, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
            .addComponent(LabelVendedor, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
            .addComponent(btnUsuarios, javax.swing.GroupLayout.DEFAULT_SIZE, 150, Short.MAX_VALUE)
            .addGroup(jPanel1Layout.createSequentialGroup()
                .addGap(74, 74, 74)
                .addComponent(tipo)
                .addContainerGap(javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE))
            .addComponent(btnInicio, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
            .addComponent(btnPedidoRapido, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
            .addComponent(btnAtencionDirecta, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
            .addComponent(btnPlatos, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
            .addComponent(btnCategorias, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
            .addComponent(btnDashboard, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
            .addComponent(btnInventario, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
            .addComponent(btnAcercaDe, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
            .addGroup(jPanel1Layout.createSequentialGroup()
                .addContainerGap(javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
                .addComponent(labelLogo, javax.swing.GroupLayout.PREFERRED_SIZE, 130, javax.swing.GroupLayout.PREFERRED_SIZE)
                .addContainerGap(javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE))
        );
        jPanel1Layout.setVerticalGroup(
            jPanel1Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(jPanel1Layout.createSequentialGroup()
                .addGap(8, 8, 8)
                .addComponent(labelLogo, javax.swing.GroupLayout.PREFERRED_SIZE, 130, javax.swing.GroupLayout.PREFERRED_SIZE)
                .addGap(10, 10, 10)
                .addComponent(tipo)
                .addGap(12, 12, 12)
                .addComponent(LabelVendedor)
                .addGap(12, 12, 12)
                .addComponent(btnInicio, javax.swing.GroupLayout.PREFERRED_SIZE, 45, javax.swing.GroupLayout.PREFERRED_SIZE)
                .addGap(6, 6, 6)
                .addComponent(btnPedidoRapido, javax.swing.GroupLayout.PREFERRED_SIZE, 45, javax.swing.GroupLayout.PREFERRED_SIZE)
                .addGap(6, 6, 6)
                .addComponent(btnAtencionDirecta, javax.swing.GroupLayout.PREFERRED_SIZE, 45, javax.swing.GroupLayout.PREFERRED_SIZE)
                .addGap(6, 6, 6)
                .addComponent(btnPlatos, javax.swing.GroupLayout.PREFERRED_SIZE, 45, javax.swing.GroupLayout.PREFERRED_SIZE)
                .addGap(6, 6, 6)
                .addComponent(btnCategorias, javax.swing.GroupLayout.PREFERRED_SIZE, 45, javax.swing.GroupLayout.PREFERRED_SIZE)
                .addGap(6, 6, 6)
                .addComponent(btnSala, javax.swing.GroupLayout.PREFERRED_SIZE, 45, javax.swing.GroupLayout.PREFERRED_SIZE)
                .addGap(12, 12, 12)
                .addComponent(btnVentas, javax.swing.GroupLayout.PREFERRED_SIZE, 45, javax.swing.GroupLayout.PREFERRED_SIZE)
                .addGap(12, 12, 12)
                .addComponent(btnConfig, javax.swing.GroupLayout.PREFERRED_SIZE, 45, javax.swing.GroupLayout.PREFERRED_SIZE)
                .addGap(12, 12, 12)
                .addComponent(btnUsuarios, javax.swing.GroupLayout.PREFERRED_SIZE, 45, javax.swing.GroupLayout.PREFERRED_SIZE)
                .addGap(12, 12, 12)
                .addComponent(btnDashboard, javax.swing.GroupLayout.PREFERRED_SIZE, 45, javax.swing.GroupLayout.PREFERRED_SIZE)
                .addGap(12, 12, 12)
                .addComponent(btnInventario, javax.swing.GroupLayout.PREFERRED_SIZE, 45, javax.swing.GroupLayout.PREFERRED_SIZE)
                .addGap(12, 12, 12)
                .addComponent(btnAcercaDe, javax.swing.GroupLayout.PREFERRED_SIZE, 45, javax.swing.GroupLayout.PREFERRED_SIZE)
                .addContainerGap(javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE))
        );

        // AVISO DISEÑADOR: bloque manual (no está en Sistema.form). Ver nota en el campo.
        // Barra lateral con scroll: jPanel1 supera los 720 px con 10 botones y el
        // Dashboard quedaba recortado. El viewport muestra scroll vertical solo si hace falta.
        scrollBarraLateral = new javax.swing.JScrollPane(jPanel1,
                javax.swing.JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
                javax.swing.JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scrollBarraLateral.setBorder(null);
        scrollBarraLateral.getVerticalScrollBar().setUnitIncrement(16);
        getContentPane().add(scrollBarraLateral, new org.netbeans.lib.awtextra.AbsoluteConstraints(0, 0, 150, 720));

        jLabel38.setFont(new java.awt.Font("Zilla Slab", 3, 48)); // NOI18N
        jLabel38.setIcon(new javax.swing.ImageIcon(getClass().getResource("/Img/titulo.png"))); // NOI18N
        jLabel38.setText("Restaurante");
        jLabel38.setFocusable(false);
        jLabel38.setHorizontalTextPosition(javax.swing.SwingConstants.LEFT);
        getContentPane().add(jLabel38, new org.netbeans.lib.awtextra.AbsoluteConstraints(520, 0, 540, 90));

        jTabbedPane1.setBackground(new java.awt.Color(255, 255, 255));

        PanelSalas.setBackground(new java.awt.Color(245, 247, 250));
        PanelSalas.setLayout(new java.awt.GridLayout(0, 5, 12, 12));
        PanelSalas.setBorder(javax.swing.BorderFactory.createEmptyBorder(12, 12, 12, 12));
        jScrollPane8.setViewportView(PanelSalas);
        // Rejilla proporcional: recalcula columnas al cambiar el ancho (ver ajustarColumnasSalas).
        jScrollPane8.getViewport().addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override
            public void componentResized(java.awt.event.ComponentEvent e) {
                ajustarColumnasSalas();
            }
        });

        javax.swing.GroupLayout jPanel9Layout = new javax.swing.GroupLayout(jPanel9);
        jPanel9.setLayout(jPanel9Layout);
        jPanel9Layout.setHorizontalGroup(
            jPanel9Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(jPanel9Layout.createSequentialGroup()
                .addGap(30, 30, 30)
                .addComponent(jScrollPane8, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
                .addGap(30, 30, 30))
        );
        jPanel9Layout.setVerticalGroup(
            jPanel9Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(jPanel9Layout.createSequentialGroup()
                .addGap(30, 30, 30)
                .addComponent(jScrollPane8, javax.swing.GroupLayout.DEFAULT_SIZE, 480, Short.MAX_VALUE)
                .addGap(30, 30, 30))
        );

        jTabbedPane1.addTab("Panel", jPanel9);

        jPanel4.setBackground(new java.awt.Color(255, 255, 255));
        jPanel4.setLayout(new java.awt.BorderLayout(15, 0));
        jPanel4.setBorder(javax.swing.BorderFactory.createEmptyBorder(25, 30, 25, 30));

        tableSala.setModel(new javax.swing.table.DefaultTableModel(
            new Object [][] {

            },
            new String [] {
                "ID", "NOMBRE", "Mesas"
            }
        ));
        tableSala.setRowHeight(23);
        tableSala.addMouseListener(new java.awt.event.MouseAdapter() {
            public void mouseClicked(java.awt.event.MouseEvent evt) {
                tableSalaMouseClicked(evt);
            }
        });
        jScrollPane3.setViewportView(tableSala);
        if (tableSala.getColumnModel().getColumnCount() > 0) {
            tableSala.getColumnModel().getColumn(0).setMinWidth(80);
            tableSala.getColumnModel().getColumn(0).setPreferredWidth(80);
            tableSala.getColumnModel().getColumn(0).setMaxWidth(130);
            tableSala.getColumnModel().getColumn(1).setPreferredWidth(100);
            tableSala.getColumnModel().getColumn(2).setMinWidth(80);
            tableSala.getColumnModel().getColumn(2).setPreferredWidth(80);
            tableSala.getColumnModel().getColumn(2).setMaxWidth(150);
        }

        jPanel4.add(jScrollPane3, java.awt.BorderLayout.CENTER);

        jPanel10.setBackground(new java.awt.Color(255, 255, 255));
        jPanel10.setBorder(javax.swing.BorderFactory.createLineBorder(COLOR_CABECERA, 1));
        jPanel10.setLayout(new org.netbeans.lib.awtextra.AbsoluteLayout());

        jLabel18.setFont(new java.awt.Font("Segoe UI", 1, 12)); // NOI18N
        jLabel18.setText("Nombre:");
        jPanel10.add(jLabel18, new org.netbeans.lib.awtextra.AbsoluteConstraints(20, 80, -1, -1));

        txtNombreSala.setBackground(new java.awt.Color(255, 255, 255));
        txtNombreSala.setBorder(null);
        jPanel10.add(txtNombreSala, new org.netbeans.lib.awtextra.AbsoluteConstraints(100, 70, 190, 30));

        btnRegistrarSala.setIcon(new javax.swing.ImageIcon(getClass().getResource("/Img/GuardarTodo.png"))); // NOI18N
        btnRegistrarSala.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnRegistrarSalaActionPerformed(evt);
            }
        });
        jPanel10.add(btnRegistrarSala, new org.netbeans.lib.awtextra.AbsoluteConstraints(12, 230, 146, 40));

        btnActualizarSala.setIcon(new javax.swing.ImageIcon(getClass().getResource("/Img/Actualizar (2).png"))); // NOI18N
        btnActualizarSala.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnActualizarSalaActionPerformed(evt);
            }
        });
        jPanel10.add(btnActualizarSala, new org.netbeans.lib.awtextra.AbsoluteConstraints(166, 230, 146, 40));

        btnNuevoSala.setIcon(new javax.swing.ImageIcon(getClass().getResource("/Img/nuevo.png"))); // NOI18N
        btnNuevoSala.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnNuevoSalaActionPerformed(evt);
            }
        });
        jPanel10.add(btnNuevoSala, new org.netbeans.lib.awtextra.AbsoluteConstraints(166, 300, 146, 40));

        btnEliminarSala.setIcon(new javax.swing.ImageIcon(getClass().getResource("/Img/eliminar.png"))); // NOI18N
        btnEliminarSala.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnEliminarSalaActionPerformed(evt);
            }
        });
        jPanel10.add(btnEliminarSala, new org.netbeans.lib.awtextra.AbsoluteConstraints(12, 300, 146, 40));
        jPanel10.add(txtIdSala, new org.netbeans.lib.awtextra.AbsoluteConstraints(20, 50, 24, -1));

        jPanel35.setBackground(COLOR_CABECERA);

        javax.swing.GroupLayout jPanel35Layout = new javax.swing.GroupLayout(jPanel35);
        jPanel35.setLayout(jPanel35Layout);
        jPanel35Layout.setHorizontalGroup(
            jPanel35Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGap(0, 190, Short.MAX_VALUE)
        );
        jPanel35Layout.setVerticalGroup(
            jPanel35Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGap(0, 2, Short.MAX_VALUE)
        );

        jPanel10.add(jPanel35, new org.netbeans.lib.awtextra.AbsoluteConstraints(100, 100, 190, 2));

        jPanel38.setBackground(COLOR_CABECERA);
        jPanel38.setLayout(new org.netbeans.lib.awtextra.AbsoluteLayout());

        jLabel33.setFont(new java.awt.Font("Segoe UI", 1, 14)); // NOI18N
        jLabel33.setForeground(new java.awt.Color(255, 255, 255));
        jLabel33.setHorizontalAlignment(javax.swing.SwingConstants.CENTER);
        jLabel33.setText("Nueva Sala");
        jPanel38.add(jLabel33, new org.netbeans.lib.awtextra.AbsoluteConstraints(0, 0, 310, 30));

        jPanel10.add(jPanel38, new org.netbeans.lib.awtextra.AbsoluteConstraints(0, 0, 310, 35));

        jPanel36.setBackground(COLOR_CABECERA);

        javax.swing.GroupLayout jPanel36Layout = new javax.swing.GroupLayout(jPanel36);
        jPanel36.setLayout(jPanel36Layout);
        jPanel36Layout.setHorizontalGroup(
            jPanel36Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGap(0, 190, Short.MAX_VALUE)
        );
        jPanel36Layout.setVerticalGroup(
            jPanel36Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGap(0, 2, Short.MAX_VALUE)
        );

        jPanel10.add(jPanel36, new org.netbeans.lib.awtextra.AbsoluteConstraints(100, 170, 190, 2));

        txtMesas.setBackground(new java.awt.Color(255, 255, 255));
        txtMesas.setBorder(null);
        jPanel10.add(txtMesas, new org.netbeans.lib.awtextra.AbsoluteConstraints(100, 140, 190, 30));

        jLabel19.setFont(new java.awt.Font("Segoe UI", 1, 12)); // NOI18N
        jLabel19.setText("Mesas:");
        jPanel10.add(jLabel19, new org.netbeans.lib.awtextra.AbsoluteConstraints(20, 150, -1, -1));

        jPanel4.add(jPanel10, java.awt.BorderLayout.WEST);

        jTabbedPane1.addTab("Salas", jPanel4);

        PanelMesas.setLayout(new java.awt.GridLayout(0, 5, 8, 8));
        jScrollPane9.setViewportView(PanelMesas);

        javax.swing.GroupLayout jPanel22Layout = new javax.swing.GroupLayout(jPanel22);
        jPanel22.setLayout(jPanel22Layout);
        jPanel22Layout.setHorizontalGroup(
            jPanel22Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(jPanel22Layout.createSequentialGroup()
                .addContainerGap()
                .addComponent(jScrollPane9, javax.swing.GroupLayout.DEFAULT_SIZE, 1051, Short.MAX_VALUE)
                .addContainerGap())
        );
        jPanel22Layout.setVerticalGroup(
            jPanel22Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(jPanel22Layout.createSequentialGroup()
                .addContainerGap()
                .addComponent(jScrollPane9, javax.swing.GroupLayout.DEFAULT_SIZE, 564, Short.MAX_VALUE)
                .addContainerGap())
        );

        jTabbedPane1.addTab("Mesas", jPanel22);

        jPanel24.setBorder(javax.swing.BorderFactory.createTitledBorder("Platos del Dia"));

        txtBuscarPlato.addKeyListener(new java.awt.event.KeyAdapter() {
            public void keyReleased(java.awt.event.KeyEvent evt) {
                txtBuscarPlatoKeyReleased(evt);
            }
        });

        tblTemPlatos.setModel(new javax.swing.table.DefaultTableModel(
            new Object [][] {

            },
            new String [] {
                "", "Nombre", "Precio"
            }
        ) {
            boolean[] canEdit = new boolean [] {
                false, false, false
            };

            public boolean isCellEditable(int rowIndex, int columnIndex) {
                return canEdit [columnIndex];
            }
        });
        tblTemPlatos.setRowHeight(23);
        jScrollPane10.setViewportView(tblTemPlatos);
        if (tblTemPlatos.getColumnModel().getColumnCount() > 0) {
            tblTemPlatos.getColumnModel().getColumn(0).setMinWidth(30);
            tblTemPlatos.getColumnModel().getColumn(0).setPreferredWidth(30);
            tblTemPlatos.getColumnModel().getColumn(0).setMaxWidth(50);
            tblTemPlatos.getColumnModel().getColumn(2).setMinWidth(150);
            tblTemPlatos.getColumnModel().getColumn(2).setPreferredWidth(150);
            tblTemPlatos.getColumnModel().getColumn(2).setMaxWidth(200);
        }
        
        tblTemPlatos.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseClicked(java.awt.event.MouseEvent evt) {
                if (javax.swing.SwingUtilities.isLeftMouseButton(evt) && evt.getClickCount() >= 1) {
                    int row = tblTemPlatos.rowAtPoint(evt.getPoint());
                    if (row >= 0) {
                        tblTemPlatos.setRowSelectionInterval(row, row);
                        btnAddPlato.doClick();
                    }
                }
            }
        });

        tblTemPlatos.addKeyListener(new java.awt.event.KeyAdapter() {
            @Override
            public void keyPressed(java.awt.event.KeyEvent e) {
                if (e.getKeyCode() == java.awt.event.KeyEvent.VK_ENTER) {
                    e.consume();
                    if (tblTemPlatos.getSelectedRow() >= 0) {
                        btnAddPlato.doClick();
                        tblTemPlatos.setSelectionBackground(new java.awt.Color(144, 238, 144));
                        javax.swing.Timer timerFeedback = new javax.swing.Timer(300, ev -> {
                            tblTemPlatos.setSelectionBackground(javax.swing.UIManager.getColor("Table.selectionBackground"));
                        });
                        timerFeedback.setRepeats(false);
                        timerFeedback.start();
                    }
                }
            }
        });


        btnAddPlato.setBackground(new java.awt.Color(0, 0, 0));
        btnAddPlato.setFont(new java.awt.Font("Arial Black", 1, 24)); // NOI18N
        btnAddPlato.setForeground(new java.awt.Color(255, 255, 255));
        btnAddPlato.setText("+");
        btnAddPlato.setToolTipText("Agregar plato seleccionado al pedido");
        btnAddPlato.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        btnAddPlato.setFocusable(false);
        btnAddPlato.setHorizontalTextPosition(javax.swing.SwingConstants.CENTER);
        btnAddPlato.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnAddPlatoActionPerformed(evt);
            }
        });

        btnLimpiarBuscar.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        btnLimpiarBuscar.setText("x");
        btnLimpiarBuscar.setToolTipText("Limpiar filtro de búsqueda");
        btnLimpiarBuscar.setFocusable(false);
        btnLimpiarBuscar.addActionListener(e -> {
            txtBuscarPlato.setText("");
            ListarPlatos(tblTemPlatos, "");
        });

        javax.swing.GroupLayout jPanel24Layout = new javax.swing.GroupLayout(jPanel24);
        jPanel24.setLayout(jPanel24Layout);
        jPanel24Layout.setHorizontalGroup(
            jPanel24Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(jPanel24Layout.createSequentialGroup()
                .addContainerGap()
                .addGroup(jPanel24Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                    .addComponent(jScrollPane10, javax.swing.GroupLayout.PREFERRED_SIZE, 0, Short.MAX_VALUE)
                    .addGroup(jPanel24Layout.createSequentialGroup()
                        .addComponent(txtBuscarPlato, javax.swing.GroupLayout.PREFERRED_SIZE, 230, javax.swing.GroupLayout.PREFERRED_SIZE)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addComponent(btnLimpiarBuscar, javax.swing.GroupLayout.PREFERRED_SIZE, 42, javax.swing.GroupLayout.PREFERRED_SIZE)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addComponent(chkFiltroRapido, javax.swing.GroupLayout.PREFERRED_SIZE, 105, javax.swing.GroupLayout.PREFERRED_SIZE)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED, 2, Short.MAX_VALUE)
                        .addComponent(btnAddPlato)))
                .addContainerGap())
        );
        jPanel24Layout.setVerticalGroup(
            jPanel24Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(jPanel24Layout.createSequentialGroup()
                .addContainerGap()
                .addGroup(jPanel24Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING, false)
                    .addComponent(txtBuscarPlato, javax.swing.GroupLayout.DEFAULT_SIZE, 32, Short.MAX_VALUE)
                    .addComponent(btnLimpiarBuscar, javax.swing.GroupLayout.PREFERRED_SIZE, 32, javax.swing.GroupLayout.PREFERRED_SIZE)
                    .addComponent(chkFiltroRapido, javax.swing.GroupLayout.PREFERRED_SIZE, 32, javax.swing.GroupLayout.PREFERRED_SIZE)
                    .addComponent(btnAddPlato, javax.swing.GroupLayout.PREFERRED_SIZE, 0, Short.MAX_VALUE))
                .addGap(18, 18, 18)
                .addComponent(jScrollPane10, javax.swing.GroupLayout.DEFAULT_SIZE, 330, Short.MAX_VALUE)
                .addContainerGap())
        );

        tableMenu.setModel(new javax.swing.table.DefaultTableModel(
            new Object [][] {

            },
            new String [] {
                "", "Plato", "Cant.", "Precio", "Sub-Total", "Comentario"
            }
        ) {
            boolean[] canEdit = new boolean [] {
                false, false, false, false, false, true
            };

            public boolean isCellEditable(int rowIndex, int columnIndex) {
                return canEdit [columnIndex];
            }
        });
        tableMenu.setRowHeight(23);
        jScrollPane11.setViewportView(tableMenu);
        if (tableMenu.getColumnModel().getColumnCount() > 0) {
            tableMenu.getColumnModel().getColumn(0).setMinWidth(30);
            tableMenu.getColumnModel().getColumn(0).setPreferredWidth(30);
            tableMenu.getColumnModel().getColumn(0).setMaxWidth(50);
            tableMenu.getColumnModel().getColumn(1).setPreferredWidth(100);
            tableMenu.getColumnModel().getColumn(2).setMinWidth(40);
            tableMenu.getColumnModel().getColumn(2).setPreferredWidth(40);
            tableMenu.getColumnModel().getColumn(2).setMaxWidth(50);
            tableMenu.getColumnModel().getColumn(3).setPreferredWidth(50);
            tableMenu.getColumnModel().getColumn(4).setPreferredWidth(60);
        }

        jLabel6.setText("Comentario:");

        jScrollPane12.setViewportView(txtComentario);

        jLabel11.setFont(new java.awt.Font("Segoe UI", 0, 18)); // NOI18N
        jLabel11.setIcon(new javax.swing.ImageIcon(getClass().getResource("/Img/money.png"))); // NOI18N
        jLabel11.setText("Total a Pagar");

        totalMenu.setFont(new java.awt.Font("Segoe UI", 0, 18)); // NOI18N
        totalMenu.setHorizontalAlignment(javax.swing.SwingConstants.RIGHT);
        totalMenu.setText("00.00");

        btnGenerarPedido.setText("Realizar Pedido");
        AjusteTextoUi.ajustarBotonAlTexto(btnGenerarPedido, ANCHO_BOTON_ESTANDAR, ALTO_BOTON_ESTANDAR);
        btnGenerarPedido.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnGenerarPedidoActionPerformed(evt);
            }
        });

        jButton2.setText("Agregar");
        jButton2.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        jButton2.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                jButton2ActionPerformed(evt);
            }
        });

        btnEliminarTempPlato.setIcon(new javax.swing.ImageIcon(getClass().getResource("/Img/eliminar.png"))); // NOI18N
        btnEliminarTempPlato.setToolTipText("Eliminar plato seleccionado del pedido");
        btnEliminarTempPlato.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        btnEliminarTempPlato.setToolTipText("Eliminar plato seleccionado del pedido");
        btnEliminarTempPlato.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnEliminarTempPlatoActionPerformed(evt);
            }
        });

        btnMasCantidad = new javax.swing.JButton("+");
        btnMasCantidad.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 13));
        btnMasCantidad.setMargin(new java.awt.Insets(2, 10, 2, 10));
        btnMasCantidad.setPreferredSize(new java.awt.Dimension(46, 36));
        btnMasCantidad.setToolTipText("Aumentar cantidad (+1)");
        btnMasCantidad.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        btnMasCantidad.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                aumentarCantidadSeleccionada();
            }
        });

        btnMenosCantidad = new javax.swing.JButton("−");
        btnMenosCantidad.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 13));
        btnMenosCantidad.setMargin(new java.awt.Insets(2, 10, 2, 10));
        btnMenosCantidad.setPreferredSize(new java.awt.Dimension(46, 36));
        btnMenosCantidad.setToolTipText("Disminuir cantidad (-1)");
        btnMenosCantidad.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        btnMenosCantidad.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                disminuirCantidadSeleccionada();
            }
        });


        txtCantidadManual = new javax.swing.JTextField("1");
        txtCantidadManual.setHorizontalAlignment(javax.swing.JTextField.CENTER);
        txtCantidadManual.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 14));
        txtCantidadManual.addFocusListener(new java.awt.event.FocusAdapter() {
            private Object platoIdFoco = null;

            @Override
            public void focusGained(java.awt.event.FocusEvent evt) {
                javax.swing.SwingUtilities.invokeLater(() -> txtCantidadManual.selectAll());
                int selRow = tableMenu.getSelectedRow();
                if (selRow >= 0 && selRow < tableMenu.getRowCount()) {
                    platoSeleccionadoFilaFoco = selRow;
                    platoIdFoco = tableMenu.getModel().getValueAt(selRow, 0);
                } else {
                    platoSeleccionadoFilaFoco = -1;
                    platoIdFoco = null;
                }
                ultimoTextoIngresado = txtCantidadManual.getText();
            }
            @Override
            public void focusLost(java.awt.event.FocusEvent evt) {
                int filaObjetivo = -1;
                if (platoSeleccionadoFilaFoco >= 0 && platoSeleccionadoFilaFoco < tableMenu.getRowCount()
                        && (platoIdFoco == null || platoIdFoco.equals(tableMenu.getModel().getValueAt(platoSeleccionadoFilaFoco, 0)))) {
                    filaObjetivo = platoSeleccionadoFilaFoco;
                } else if (platoIdFoco != null) {
                    for (int i = 0; i < tableMenu.getRowCount(); i++) {
                        if (platoIdFoco.equals(tableMenu.getModel().getValueAt(i, 0))) {
                            filaObjetivo = i;
                            break;
                        }
                    }
                }
                if (filaObjetivo != -1) {
                    String texto = txtCantidadManual.getText();
                    aplicarCantidadManual(texto != null && !texto.trim().isEmpty() ? texto.trim() : ultimoTextoIngresado, filaObjetivo);
                }
                platoIdFoco = null;
                platoSeleccionadoFilaFoco = -1;
                actualizarEstadoBotonesCarrito();
            }
        });
        txtCantidadManual.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            public void insertUpdate(javax.swing.event.DocumentEvent e) { updateText(); }
            public void removeUpdate(javax.swing.event.DocumentEvent e) { updateText(); }
            public void changedUpdate(javax.swing.event.DocumentEvent e) { updateText(); }
            private void updateText() {
                if (txtCantidadManual.hasFocus() && !isUpdatingUI) {
                    ultimoTextoIngresado = txtCantidadManual.getText();
                }
            }
        });
        txtCantidadManual.addKeyListener(new java.awt.event.KeyAdapter() {
            @Override
            public void keyPressed(java.awt.event.KeyEvent evt) {
                if (evt.getKeyCode() == java.awt.event.KeyEvent.VK_ENTER) {
                    if (tableMenu.getSelectedRow() >= 0) {
                        int currentRow = tableMenu.getSelectedRow();
                        aplicarCantidadManual(txtCantidadManual.getText(), currentRow);
                        tableMenu.requestFocusInWindow();
                    }
                }
            }
        });

        pnlBotonesCantidad = new javax.swing.JPanel(new java.awt.BorderLayout(0, 4));
        pnlBotonesCantidad.setOpaque(false);

        pnlControlCantidad = new javax.swing.JPanel(new java.awt.BorderLayout(4, 0));
        pnlControlCantidad.setOpaque(false);
        pnlControlCantidad.setPreferredSize(new java.awt.Dimension(180, 45));
        pnlControlCantidad.add(btnMenosCantidad, java.awt.BorderLayout.WEST);
        pnlControlCantidad.add(txtCantidadManual, java.awt.BorderLayout.CENTER);
        pnlControlCantidad.add(btnMasCantidad, java.awt.BorderLayout.EAST);
        pnlBotonesCantidad.add(pnlControlCantidad, java.awt.BorderLayout.NORTH);

        javax.swing.JPanel pnlGrilla = new javax.swing.JPanel(new java.awt.GridLayout(2, 5, 2, 2));
        pnlGrilla.setOpaque(false);
        for (int i = 1; i <= 10; i++) {
            javax.swing.JButton btnNum = new javax.swing.JButton(String.valueOf(i));
            btnNum.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
            btnNum.setMargin(new java.awt.Insets(1, 2, 1, 2));
            btnNum.setPreferredSize(new java.awt.Dimension(34, 28));
            int qty = i;
            btnNum.addActionListener(e -> {
                if (tableMenu.getSelectedRow() >= 0) {
                    int currentRow = tableMenu.getSelectedRow();
                    aplicarCantidadManual(String.valueOf(qty), currentRow);
                }
            });
            pnlGrilla.add(btnNum);
        }
        pnlBotonesCantidad.add(pnlGrilla, java.awt.BorderLayout.CENTER);


        pnlMesoneroPedido = new javax.swing.JPanel(new java.awt.BorderLayout(0, 3));
        pnlMesoneroPedido.setOpaque(false);
        javax.swing.JLabel lblMesoneroPedido = new javax.swing.JLabel("Mesonero asignado (opcional):");
        lblMesoneroPedido.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        cbMesoneroPedido = new javax.swing.JComboBox<>();
        cbMesoneroPedido.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 12));
        cbMesoneroPedido.setRenderer(new javax.swing.DefaultListCellRenderer() {
            @Override
            public java.awt.Component getListCellRendererComponent(javax.swing.JList<?> list, Object value, int index, boolean isSelected, boolean cellHasFocus) {
                super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
                if (value instanceof Mesonero m) {
                    setText(m.getNombreCompleto() + " (" + m.getCedula() + ")");
                }
                return this;
            }
        });
        pnlMesoneroPedido.add(lblMesoneroPedido, java.awt.BorderLayout.NORTH);
        pnlMesoneroPedido.add(cbMesoneroPedido, java.awt.BorderLayout.CENTER);
        btnQuitarMesoneroPedido = new javax.swing.JButton("Quitar");
        btnQuitarMesoneroPedido.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        btnQuitarMesoneroPedido.setMargin(new java.awt.Insets(2, 8, 2, 8));
        btnQuitarMesoneroPedido.setPreferredSize(new java.awt.Dimension(80, 32));
        btnQuitarMesoneroPedido.setToolTipText("Quitar la asignación del mesonero (se guarda sin mesonero)");
        btnQuitarMesoneroPedido.addActionListener(e -> quitarMesoneroAsignadoPedido());
        pnlMesoneroPedido.add(btnQuitarMesoneroPedido, java.awt.BorderLayout.EAST);
        cbMesoneroPedido.addItemListener(e -> {
            if (e.getStateChange() == java.awt.event.ItemEvent.SELECTED && e.getItem() instanceof Mesonero) {
                quitarMesoneroEdicion = false;
            }
        });

        javax.swing.GroupLayout jPanel23Layout = new javax.swing.GroupLayout(jPanel23);
        jPanel23.setLayout(jPanel23Layout);
        jPanel23Layout.setHorizontalGroup(
            jPanel23Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(javax.swing.GroupLayout.Alignment.TRAILING, jPanel23Layout.createSequentialGroup()
                .addContainerGap()
                .addGroup(jPanel23Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                    .addGroup(jPanel23Layout.createSequentialGroup()
                        .addComponent(jLabel6)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.UNRELATED)
                        .addComponent(jScrollPane12, javax.swing.GroupLayout.PREFERRED_SIZE, 380, javax.swing.GroupLayout.PREFERRED_SIZE)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
                        .addGroup(jPanel23Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING, false)
                            .addComponent(jButton2, javax.swing.GroupLayout.DEFAULT_SIZE, 80, Short.MAX_VALUE)
                            .addComponent(pnlBotonesCantidad, javax.swing.GroupLayout.DEFAULT_SIZE, 180, Short.MAX_VALUE)
                            .addComponent(btnEliminarTempPlato, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)))
                    .addGroup(javax.swing.GroupLayout.Alignment.TRAILING, jPanel23Layout.createSequentialGroup()
                        .addGap(0, 3, Short.MAX_VALUE)
                        .addGroup(jPanel23Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.TRAILING)
                            .addComponent(jScrollPane11, javax.swing.GroupLayout.PREFERRED_SIZE, 570, javax.swing.GroupLayout.PREFERRED_SIZE)
                            .addGroup(jPanel23Layout.createSequentialGroup()
                                .addGroup(jPanel23Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                                    .addComponent(pnlMesoneroPedido, javax.swing.GroupLayout.PREFERRED_SIZE, 260, javax.swing.GroupLayout.PREFERRED_SIZE)
                                    .addGroup(jPanel23Layout.createSequentialGroup()
                                        .addComponent(txtTempIdSala, javax.swing.GroupLayout.PREFERRED_SIZE, 0, javax.swing.GroupLayout.PREFERRED_SIZE)
                                        .addComponent(txtTempNumMesa, javax.swing.GroupLayout.PREFERRED_SIZE, 0, javax.swing.GroupLayout.PREFERRED_SIZE)))
                                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED, 180, Short.MAX_VALUE)
                                .addGroup(jPanel23Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                                    .addGroup(javax.swing.GroupLayout.Alignment.TRAILING, jPanel23Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                                        .addComponent(jLabel11)
                                        .addGroup(jPanel23Layout.createSequentialGroup()
                                            .addGap(10, 10, 10)
                                            .addComponent(totalMenu, javax.swing.GroupLayout.PREFERRED_SIZE, 260, javax.swing.GroupLayout.PREFERRED_SIZE)))
                                    .addComponent(btnGenerarPedido, javax.swing.GroupLayout.Alignment.TRAILING))))))
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                .addComponent(jPanel24, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                .addContainerGap())
        );
        jPanel23Layout.setVerticalGroup(
            jPanel23Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(javax.swing.GroupLayout.Alignment.TRAILING, jPanel23Layout.createSequentialGroup()
                .addContainerGap(27, 27)
                .addGroup(jPanel23Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                    .addGroup(jPanel23Layout.createSequentialGroup()
                        .addGroup(jPanel23Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                            .addComponent(jLabel6)
                            .addGroup(jPanel23Layout.createSequentialGroup()
                                .addComponent(jButton2, javax.swing.GroupLayout.PREFERRED_SIZE, 38, javax.swing.GroupLayout.PREFERRED_SIZE)
                                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                                .addComponent(pnlBotonesCantidad, javax.swing.GroupLayout.PREFERRED_SIZE, 105, javax.swing.GroupLayout.PREFERRED_SIZE)
                                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                                .addComponent(btnEliminarTempPlato, javax.swing.GroupLayout.PREFERRED_SIZE, 34, javax.swing.GroupLayout.PREFERRED_SIZE))
                            .addComponent(jScrollPane12, javax.swing.GroupLayout.PREFERRED_SIZE, 83, javax.swing.GroupLayout.PREFERRED_SIZE))
                        .addGap(18, 18, 18)
                        .addComponent(jScrollPane11, javax.swing.GroupLayout.DEFAULT_SIZE, 260, Short.MAX_VALUE)
                        .addGap(18, 18, 18)
                        .addGroup(jPanel23Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                            .addComponent(pnlMesoneroPedido, javax.swing.GroupLayout.PREFERRED_SIZE, 58, javax.swing.GroupLayout.PREFERRED_SIZE)
                            .addGroup(jPanel23Layout.createSequentialGroup()
                                .addComponent(txtTempIdSala, javax.swing.GroupLayout.PREFERRED_SIZE, 0, javax.swing.GroupLayout.PREFERRED_SIZE)
                                .addComponent(txtTempNumMesa, javax.swing.GroupLayout.PREFERRED_SIZE, 0, javax.swing.GroupLayout.PREFERRED_SIZE))
                            .addGroup(jPanel23Layout.createSequentialGroup()
                                .addComponent(jLabel11)
                                .addGap(14, 14, 14)
                                .addComponent(totalMenu)
                                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.UNRELATED)
                                .addComponent(btnGenerarPedido, javax.swing.GroupLayout.PREFERRED_SIZE, 40, javax.swing.GroupLayout.PREFERRED_SIZE)))
                        .addGap(39, 39, 39))
                    .addComponent(jPanel24, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE))
                .addContainerGap(javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE))
        );

        jTabbedPane1.addTab("Platos", jPanel23);

        jPanel25.setLayout(new org.netbeans.lib.awtextra.AbsoluteLayout());

        btnFinalizar.setText("Finalizar");
        IconosSistema.aplicar(btnFinalizar, IconosSistema.Tipo.CAJA, 18, IconosSistema.VERDE_PRIMARIO);
        btnFinalizar.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnFinalizarActionPerformed(evt);
            }
        });
        jPanel25.add(btnFinalizar, new org.netbeans.lib.awtextra.AbsoluteConstraints(1090, 480, 100, 40));

        totalFinalizar.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 16)); // NOI18N
        totalFinalizar.setHorizontalAlignment(javax.swing.SwingConstants.RIGHT);
        totalFinalizar.setText("USD $ 0.00  |  Bs. 0.00");
        jPanel25.add(totalFinalizar, new org.netbeans.lib.awtextra.AbsoluteConstraints(910, 390, 120, -1));

        jLabel17.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 15)); // NOI18N
        jLabel17.setIcon(new javax.swing.ImageIcon(getClass().getResource("/Img/money.png"))); // NOI18N
        jLabel17.setHorizontalAlignment(javax.swing.SwingConstants.RIGHT);
        jLabel17.setText("Total a pagar (IVA incluido)");
        jPanel25.add(jLabel17, new org.netbeans.lib.awtextra.AbsoluteConstraints(900, 340, -1, -1));

        tableFinalizar.setModel(new javax.swing.table.DefaultTableModel(
            new Object [][] {

            },
            new String [] {
                "", "Plato", "Cant.", "Precio", "Sub-Total", "Comentario"
            }
        ) {
            boolean[] canEdit = new boolean [] {
                false, false, false, false, false, true
            };

            public boolean isCellEditable(int rowIndex, int columnIndex) {
                return canEdit [columnIndex];
            }
        });
        tableFinalizar.setRowHeight(23);
        jScrollPane13.setViewportView(tableFinalizar);
        if (tableFinalizar.getColumnModel().getColumnCount() > 0) {
            tableFinalizar.getColumnModel().getColumn(0).setMinWidth(30);
            tableFinalizar.getColumnModel().getColumn(0).setPreferredWidth(30);
            tableFinalizar.getColumnModel().getColumn(0).setMaxWidth(50);
            tableFinalizar.getColumnModel().getColumn(1).setPreferredWidth(100);
            tableFinalizar.getColumnModel().getColumn(2).setMinWidth(40);
            tableFinalizar.getColumnModel().getColumn(2).setPreferredWidth(40);
            tableFinalizar.getColumnModel().getColumn(2).setMaxWidth(50);
            tableFinalizar.getColumnModel().getColumn(3).setPreferredWidth(50);
            tableFinalizar.getColumnModel().getColumn(4).setPreferredWidth(60);
        }

        jPanel25.add(jScrollPane13, new org.netbeans.lib.awtextra.AbsoluteConstraints(39, 13, 1030, 316));
        jPanel25.add(txtIdPedido, new org.netbeans.lib.awtextra.AbsoluteConstraints(620, 380, 50, -1));

        jLabel7.setFont(new java.awt.Font("Segoe UI", 1, 14)); // NOI18N
        jLabel7.setText("Fecha y Hora:");
        jPanel25.add(jLabel7, new org.netbeans.lib.awtextra.AbsoluteConstraints(40, 350, -1, -1));

        jLabel8.setFont(new java.awt.Font("Segoe UI", 1, 14)); // NOI18N
        jLabel8.setText("Sala:");
        jPanel25.add(jLabel8, new org.netbeans.lib.awtextra.AbsoluteConstraints(40, 400, -1, -1));

        jLabel9.setFont(new java.awt.Font("Segoe UI", 1, 14)); // NOI18N
        jLabel9.setText("N° Mesa:");
        jPanel25.add(jLabel9, new org.netbeans.lib.awtextra.AbsoluteConstraints(40, 450, -1, -1));

        txtFechaHora.setEditable(false);
        jPanel25.add(txtFechaHora, new org.netbeans.lib.awtextra.AbsoluteConstraints(180, 350, 240, 30));

        txtSalaFinalizar.setEditable(false);
        jPanel25.add(txtSalaFinalizar, new org.netbeans.lib.awtextra.AbsoluteConstraints(180, 400, 240, 30));

        txtNumMesaFinalizar.setEditable(false);
        jPanel25.add(txtNumMesaFinalizar, new org.netbeans.lib.awtextra.AbsoluteConstraints(180, 450, 240, 30));

        lblMesoneroFin = new javax.swing.JLabel("Mesonero:");
        lblMesoneroFin.setFont(new java.awt.Font("Segoe UI", 1, 14));
        jPanel25.add(lblMesoneroFin, new org.netbeans.lib.awtextra.AbsoluteConstraints(440, 350, -1, -1));

        txtMesoneroFinalizar = new javax.swing.JTextField();
        txtMesoneroFinalizar.setEditable(false);
        txtMesoneroFinalizar.setBackground(new java.awt.Color(255, 255, 255));
        jPanel25.add(txtMesoneroFinalizar, new org.netbeans.lib.awtextra.AbsoluteConstraints(540, 350, 220, 30));

        btnPdfPedido.setIcon(new javax.swing.ImageIcon(getClass().getResource("/Img/pdf.png"))); // NOI18N
        btnPdfPedido.setToolTipText("Generar y ver el PDF del pedido");
        btnPdfPedido.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnPdfPedidoActionPerformed(evt);
            }
        });
        jPanel25.add(btnPdfPedido, new org.netbeans.lib.awtextra.AbsoluteConstraints(974, 480, 110, 40));
        
        btnModificarPedido.setText("Agregar Productos");
        btnModificarPedido.setIcon(new javax.swing.ImageIcon(getClass().getResource("/Img/nuevo.png"))); // Reuse "nuevo.png" if exists or just leave text
        btnModificarPedido.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnModificarPedidoActionPerformed(evt);
            }
        });
        jPanel25.add(btnModificarPedido, new org.netbeans.lib.awtextra.AbsoluteConstraints(633, 480, 180, 40));
        jPanel25.add(txtIdHistorialPedido, new org.netbeans.lib.awtextra.AbsoluteConstraints(630, 450, 50, -1));

        jTabbedPane1.addTab("Finalizar Pedido", jPanel25);

        jPanel6.setBackground(new java.awt.Color(204, 204, 204));
        jPanel6.setLayout(new org.netbeans.lib.awtextra.AbsoluteLayout());

        TablePedidos.setModel(new javax.swing.table.DefaultTableModel(
            new Object [][] {

            },
            new String [] {
                "Id", "Sala", "Atendido", "N° Mesa", "Fecha", "Total", "Estado", "Método de Pago"
            }
        ) {
            boolean[] canEdit = new boolean [] {
                false, false, false, false, false, false, false, false
            };

            public boolean isCellEditable(int rowIndex, int columnIndex) {
                return canEdit [columnIndex];
            }
        });
        TablePedidos.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        TablePedidos.setRowHeight(23);
        TablePedidos.addMouseListener(new java.awt.event.MouseAdapter() {
            public void mouseClicked(java.awt.event.MouseEvent evt) {
                TablePedidosMouseClicked(evt);
            }
        });
        jScrollPane5.setViewportView(TablePedidos);

        javax.swing.JPopupMenu menuCtxHistorial = new javax.swing.JPopupMenu();
        javax.swing.JMenuItem itmCtxAnular = new javax.swing.JMenuItem("🗑️ Anular Comprobante / Factura (F8)");
        itmCtxAnular.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        itmCtxAnular.addActionListener(e -> anularPedidoSeleccionado());
        menuCtxHistorial.add(itmCtxAnular);

        javax.swing.JMenuItem itmCtxReimprimir = new javax.swing.JMenuItem("📄 Reimprimir Factura");
        itmCtxReimprimir.addActionListener(e -> {
            if (btnReimprimirHistorial != null && btnReimprimirHistorial.isEnabled()) {
                btnReimprimirHistorial.doClick();
            }
        });
        menuCtxHistorial.add(itmCtxReimprimir);

        javax.swing.JMenuItem itmCtxAuditoria = new javax.swing.JMenuItem("📋 Ver Historial de Auditoría");
        itmCtxAuditoria.addActionListener(e -> {
            if (btnAuditoriaPedido != null && btnAuditoriaPedido.isEnabled()) {
                btnAuditoriaPedido.doClick();
            }
        });
        menuCtxHistorial.add(itmCtxAuditoria);

        menuCtxHistorial.addSeparator();
        javax.swing.JMenuItem itmCtxReporteAnulados = new javax.swing.JMenuItem("📊 Reporte de Tickets Anulados");
        itmCtxReporteAnulados.addActionListener(e -> abrirReporteTicketsAnulados());
        menuCtxHistorial.add(itmCtxReporteAnulados);
        TablePedidos.setComponentPopupMenu(menuCtxHistorial);
        if (TablePedidos.getColumnModel().getColumnCount() > 0) {
            TablePedidos.getColumnModel().getColumn(0).setMinWidth(80);
            TablePedidos.getColumnModel().getColumn(0).setPreferredWidth(80);
            TablePedidos.getColumnModel().getColumn(0).setMaxWidth(120);
            TablePedidos.getColumnModel().getColumn(2).setPreferredWidth(60);
            TablePedidos.getColumnModel().getColumn(3).setMinWidth(100);
            TablePedidos.getColumnModel().getColumn(3).setPreferredWidth(100);
            TablePedidos.getColumnModel().getColumn(3).setMaxWidth(150);
            TablePedidos.getColumnModel().getColumn(4).setPreferredWidth(60);
        }

        jPanel6.add(jScrollPane5, new org.netbeans.lib.awtextra.AbsoluteConstraints(40, 90, 1020, 480));

        jLabel16.setFont(new java.awt.Font("Segoe UI", 1, 14)); // NOI18N
        jLabel16.setHorizontalAlignment(javax.swing.SwingConstants.CENTER);
        jLabel16.setText("Historial Pedidos");
        jPanel6.add(jLabel16, new org.netbeans.lib.awtextra.AbsoluteConstraints(470, 50, 280, -1));

        jTabbedPane1.addTab("Historial Pedidos", jPanel6);

        jPanel7.setBackground(new java.awt.Color(255, 255, 255));
        jPanel7.setLayout(new org.netbeans.lib.awtextra.AbsoluteLayout());

        jLabel32.setFont(new java.awt.Font("Segoe UI", 1, 14)); // NOI18N
        jLabel32.setText("DATOS DE LA EMPRESA");
        jPanel7.add(jLabel32, new org.netbeans.lib.awtextra.AbsoluteConstraints(290, 40, -1, -1));

        jPanel8.setBackground(new java.awt.Color(204, 204, 204));
        jPanel8.setLayout(new org.netbeans.lib.awtextra.AbsoluteLayout());

        txtIdConfig.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                txtIdConfigActionPerformed(evt);
            }
        });
        jPanel8.add(txtIdConfig, new org.netbeans.lib.awtextra.AbsoluteConstraints(350, 410, 24, -1));

        jLabel30.setFont(new java.awt.Font("Segoe UI", 1, 12)); // NOI18N
        jLabel30.setText("Dirección");
        jPanel8.add(jLabel30, new org.netbeans.lib.awtextra.AbsoluteConstraints(10, 160, -1, -1));

        jLabel29.setFont(new java.awt.Font("Segoe UI", 1, 12)); // NOI18N
        jLabel29.setText("Teléfono");
        jPanel8.add(jLabel29, new org.netbeans.lib.awtextra.AbsoluteConstraints(190, 160, -1, -1));

        txtTelefonoConfig.setBackground(new java.awt.Color(204, 204, 204));
        txtTelefonoConfig.setBorder(null);
        jPanel8.add(txtTelefonoConfig, new org.netbeans.lib.awtextra.AbsoluteConstraints(190, 190, 218, 30));

        txtDireccionConfig.setBackground(new java.awt.Color(204, 204, 204));
        txtDireccionConfig.setBorder(null);
        jPanel8.add(txtDireccionConfig, new org.netbeans.lib.awtextra.AbsoluteConstraints(10, 190, 147, 30));

        jLabelTasaConfig.setFont(new java.awt.Font("Segoe UI", 1, 12)); // NOI18N
        jLabelTasaConfig.setText("Tasa de Cambio (Bs. / $)");
        jPanel8.add(jLabelTasaConfig, new org.netbeans.lib.awtextra.AbsoluteConstraints(10, 230, -1, -1));

        txtTasaConfig.setBackground(new java.awt.Color(204, 204, 204));
        txtTasaConfig.setBorder(null);
        jPanel8.add(txtTasaConfig, new org.netbeans.lib.awtextra.AbsoluteConstraints(10, 255, 147, 30));

        jLabel31.setFont(new java.awt.Font("Segoe UI", 1, 12)); // NOI18N
        jLabel31.setText("Mensaje");
        jPanel8.add(jLabel31, new org.netbeans.lib.awtextra.AbsoluteConstraints(190, 230, -1, -1));

        txtMensaje.setBackground(new java.awt.Color(204, 204, 204));
        txtMensaje.setBorder(null);
        jPanel8.add(txtMensaje, new org.netbeans.lib.awtextra.AbsoluteConstraints(190, 255, 220, 30));

        jLabelIvaConfig.setFont(new java.awt.Font("Segoe UI", 1, 12)); // NOI18N
        jLabelIvaConfig.setText("IVA (%)");
        jPanel8.add(jLabelIvaConfig, new org.netbeans.lib.awtextra.AbsoluteConstraints(10, 302, -1, -1));

        txtIvaConfig.setBackground(new java.awt.Color(204, 204, 204));
        txtIvaConfig.setBorder(null);
        jPanel8.add(txtIvaConfig, new org.netbeans.lib.awtextra.AbsoluteConstraints(10, 325, 147, 30));

        btnActualizarConfig.setBackground(new java.awt.Color(255, 255, 255));
        btnActualizarConfig.setFont(new java.awt.Font("Segoe UI", 1, 12)); // NOI18N
        btnActualizarConfig.setText("Modificar");
        btnActualizarConfig.setBorder(null);
        btnActualizarConfig.setFocusable(false);
        btnActualizarConfig.setHorizontalTextPosition(javax.swing.SwingConstants.TRAILING);
        btnActualizarConfig.setVerticalTextPosition(javax.swing.SwingConstants.CENTER);
        btnActualizarConfig.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnActualizarConfigActionPerformed(evt);
            }
        });
        jPanel8.add(btnActualizarConfig, new org.netbeans.lib.awtextra.AbsoluteConstraints(15, 422, 185, 45));

        jLabel27.setFont(new java.awt.Font("Segoe UI", 1, 12)); // NOI18N
        jLabel27.setText("Ruc");
        jPanel8.add(jLabel27, new org.netbeans.lib.awtextra.AbsoluteConstraints(10, 30, -1, -1));

        txtRucConfig.setBackground(new java.awt.Color(204, 204, 204));
        txtRucConfig.setBorder(null);
        jPanel8.add(txtRucConfig, new org.netbeans.lib.awtextra.AbsoluteConstraints(10, 60, 147, 30));

        jLabel28.setFont(new java.awt.Font("Segoe UI", 1, 12)); // NOI18N
        jLabel28.setText("Nombre");
        jPanel8.add(jLabel28, new org.netbeans.lib.awtextra.AbsoluteConstraints(190, 30, -1, -1));

        txtNombreConfig.setBackground(new java.awt.Color(204, 204, 204));
        txtNombreConfig.setBorder(null);
        jPanel8.add(txtNombreConfig, new org.netbeans.lib.awtextra.AbsoluteConstraints(190, 60, 220, 30));

        jPanel41.setBackground(new java.awt.Color(0, 0, 0));

        javax.swing.GroupLayout jPanel41Layout = new javax.swing.GroupLayout(jPanel41);
        jPanel41.setLayout(jPanel41Layout);
        jPanel41Layout.setHorizontalGroup(
            jPanel41Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGap(0, 0, Short.MAX_VALUE)
        );
        jPanel41Layout.setVerticalGroup(
            jPanel41Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGap(0, 0, Short.MAX_VALUE)
        );

        jPanel8.add(jPanel41, new org.netbeans.lib.awtextra.AbsoluteConstraints(10, 90, 147, 2));

        jPanel42.setBackground(new java.awt.Color(0, 0, 0));

        javax.swing.GroupLayout jPanel42Layout = new javax.swing.GroupLayout(jPanel42);
        jPanel42.setLayout(jPanel42Layout);
        jPanel42Layout.setHorizontalGroup(
            jPanel42Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGap(0, 0, Short.MAX_VALUE)
        );
        jPanel42Layout.setVerticalGroup(
            jPanel42Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGap(0, 0, Short.MAX_VALUE)
        );

        jPanel8.add(jPanel42, new org.netbeans.lib.awtextra.AbsoluteConstraints(10, 220, 147, 2));

        jPanel43.setBackground(new java.awt.Color(0, 0, 0));

        javax.swing.GroupLayout jPanel43Layout = new javax.swing.GroupLayout(jPanel43);
        jPanel43.setLayout(jPanel43Layout);
        jPanel43Layout.setHorizontalGroup(
            jPanel43Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGap(0, 0, Short.MAX_VALUE)
        );
        jPanel43Layout.setVerticalGroup(
            jPanel43Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGap(0, 0, Short.MAX_VALUE)
        );

        jPanel8.add(jPanel43, new org.netbeans.lib.awtextra.AbsoluteConstraints(10, 357, 400, 2));

        jPanel44.setBackground(new java.awt.Color(0, 0, 0));

        javax.swing.GroupLayout jPanel44Layout = new javax.swing.GroupLayout(jPanel44);
        jPanel44.setLayout(jPanel44Layout);
        jPanel44Layout.setHorizontalGroup(
            jPanel44Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGap(0, 0, Short.MAX_VALUE)
        );
        jPanel44Layout.setVerticalGroup(
            jPanel44Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGap(0, 0, Short.MAX_VALUE)
        );

        jPanel8.add(jPanel44, new org.netbeans.lib.awtextra.AbsoluteConstraints(190, 90, 220, 2));

        jPanel45.setBackground(new java.awt.Color(0, 0, 0));

        javax.swing.GroupLayout jPanel45Layout = new javax.swing.GroupLayout(jPanel45);
        jPanel45.setLayout(jPanel45Layout);
        jPanel45Layout.setHorizontalGroup(
            jPanel45Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGap(0, 0, Short.MAX_VALUE)
        );
        jPanel45Layout.setVerticalGroup(
            jPanel45Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGap(0, 0, Short.MAX_VALUE)
        );

        jPanel8.add(jPanel45, new org.netbeans.lib.awtextra.AbsoluteConstraints(190, 220, 220, 2));

        jPanel7.add(jPanel8, new org.netbeans.lib.awtextra.AbsoluteConstraints(10, 100, 420, 470));

        javax.swing.GroupLayout jPanel40Layout = new javax.swing.GroupLayout(jPanel40);
        jPanel40.setLayout(jPanel40Layout);
        jPanel40Layout.setHorizontalGroup(
            jPanel40Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGap(0, 100, Short.MAX_VALUE)
        );
        jPanel40Layout.setVerticalGroup(
            jPanel40Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGap(0, 10, Short.MAX_VALUE)
        );

        jPanel40.setVisible(false);
        jPanel7.add(jPanel40, new org.netbeans.lib.awtextra.AbsoluteConstraints(20, 160, -1, 10));

        jTabbedPane1.addTab("Datos de la Empresa", jPanel7);

        jPanel12.setLayout(new java.awt.BorderLayout(15, 0));
        jPanel12.setBorder(javax.swing.BorderFactory.createEmptyBorder(25, 30, 25, 30));

        TableUsuarios.setModel(new javax.swing.table.DefaultTableModel(
            new Object [][] {

            },
            new String [] {
                "Id", "Nombre", "Correo", "Rol", "Estado"
            }
        ) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        });
        TableUsuarios.setRowHeight(23);
        jScrollPane6.setViewportView(TableUsuarios);
        if (TableUsuarios.getColumnModel().getColumnCount() > 0) {
            TableUsuarios.getColumnModel().getColumn(0).setMinWidth(50);
            TableUsuarios.getColumnModel().getColumn(0).setPreferredWidth(60);
            TableUsuarios.getColumnModel().getColumn(0).setMaxWidth(80);
            TableUsuarios.getColumnModel().getColumn(3).setMinWidth(110);
            TableUsuarios.getColumnModel().getColumn(3).setPreferredWidth(130);
            TableUsuarios.getColumnModel().getColumn(3).setMaxWidth(160);
            TableUsuarios.getColumnModel().getColumn(4).setMinWidth(90);
            TableUsuarios.getColumnModel().getColumn(4).setPreferredWidth(100);
            TableUsuarios.getColumnModel().getColumn(4).setMaxWidth(120);
        }

        javax.swing.JPanel panelTablaUsuariosConAcciones = new javax.swing.JPanel(new java.awt.BorderLayout(0, 10));
        panelTablaUsuariosConAcciones.setOpaque(false);
        panelTablaUsuariosConAcciones.add(jScrollPane6, java.awt.BorderLayout.CENTER);

        javax.swing.JPanel barraAccionesUsuarios = new javax.swing.JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.RIGHT, 10, 5));
        barraAccionesUsuarios.setOpaque(false);

        btnEstadoUsuario = new javax.swing.JButton("Desactivar");
        btnEstadoUsuario.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        btnEstadoUsuario.setEnabled(false);
        btnEstadoUsuario.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        btnEstadoUsuario.setToolTipText("Desactiva o reactiva la cuenta de usuario seleccionada");
        btnEstadoUsuario.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                alternarEstadoUsuarioSeleccionado();
            }
        });

        btnEliminarUsuario = new javax.swing.JButton("Eliminar");
        btnEliminarUsuario.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        btnEliminarUsuario.setForeground(java.awt.Color.WHITE);
        btnEliminarUsuario.setBackground(COLOR_PELIGRO);
        btnEliminarUsuario.setContentAreaFilled(true);
        btnEliminarUsuario.setOpaque(true);
        btnEliminarUsuario.setEnabled(false);
        btnEliminarUsuario.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        btnEliminarUsuario.setToolTipText("Elimina permanentemente la cuenta de usuario seleccionada");
        btnEliminarUsuario.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                eliminarUsuarioSeleccionado();
            }
        });

        btnCambiarClaveUsuario = new javax.swing.JButton("Cambiar contraseña");
        btnCambiarClaveUsuario.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        btnCambiarClaveUsuario.setEnabled(false);
        btnCambiarClaveUsuario.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        btnCambiarClaveUsuario.setToolTipText("Cambia la contraseña de la cuenta seleccionada");
        btnCambiarClaveUsuario.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                cambiarContrasenaUsuarioSeleccionado();
            }
        });

        barraAccionesUsuarios.add(btnCambiarClaveUsuario);
        barraAccionesUsuarios.add(btnEstadoUsuario);
        barraAccionesUsuarios.add(btnEliminarUsuario);
        panelTablaUsuariosConAcciones.add(barraAccionesUsuarios, java.awt.BorderLayout.SOUTH);

        jPanel12.add(panelTablaUsuariosConAcciones, java.awt.BorderLayout.CENTER);

        jPanel15.setBackground(new java.awt.Color(204, 204, 204));
        jPanel15.setLayout(new org.netbeans.lib.awtextra.AbsoluteLayout());

        jLabel34.setFont(new java.awt.Font("Segoe UI", 1, 12)); // NOI18N
        jLabel34.setText("Correo Electrónico");
        jPanel15.add(jLabel34, new org.netbeans.lib.awtextra.AbsoluteConstraints(30, 102, -1, -1));

        jLabel35.setFont(new java.awt.Font("Segoe UI", 1, 12)); // NOI18N
        jLabel35.setText("Password");
        jPanel15.add(jLabel35, new org.netbeans.lib.awtextra.AbsoluteConstraints(30, 180, 130, -1));

        txtCorreo.setBackground(new java.awt.Color(204, 204, 204));
        txtCorreo.setBorder(null);
        txtCorreo.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                txtCorreoActionPerformed(evt);
            }
        });
        jPanel15.add(txtCorreo, new org.netbeans.lib.awtextra.AbsoluteConstraints(30, 126, 300, 30));

        txtPass.setBackground(new java.awt.Color(204, 204, 204));
        txtPass.setBorder(null);
        jPanel15.add(ControlVisibilidadPassword.crearPanelPassword(txtPass, new java.awt.Color(204, 204, 204)), new org.netbeans.lib.awtextra.AbsoluteConstraints(30, 200, 300, 30));

        btnIniciar.setBackground(new java.awt.Color(0, 0, 0));
        btnIniciar.setFont(new java.awt.Font("Segoe UI", 1, 12)); // NOI18N
        btnIniciar.setForeground(new java.awt.Color(255, 255, 255));
        btnIniciar.setText("Registrar");
        btnIniciar.setCursor(new java.awt.Cursor(java.awt.Cursor.DEFAULT_CURSOR));
        btnIniciar.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnIniciarActionPerformed(evt);
            }
        });
        jPanel15.add(btnIniciar, new org.netbeans.lib.awtextra.AbsoluteConstraints(30, 440, 140, 45));

        btnLimpiarUsuario = new javax.swing.JButton("Limpiar Campos");
        btnLimpiarUsuario.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 11));
        btnLimpiarUsuario.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        btnLimpiarUsuario.setToolTipText("Limpiar todos los campos del formulario de usuario");
        btnLimpiarUsuario.addActionListener(e -> limpiarFormularioUsuario());
        jPanel15.add(btnLimpiarUsuario, new org.netbeans.lib.awtextra.AbsoluteConstraints(180, 440, 150, 45));

        txtNombre.addActionListener(e -> txtCorreo.requestFocusInWindow());
        txtCorreo.addActionListener(e -> txtPass.requestFocusInWindow());
        txtPass.addActionListener(e -> btnIniciarActionPerformed(null));

        jLabel36.setFont(new java.awt.Font("Segoe UI", 1, 12)); // NOI18N
        jLabel36.setText("Nombre:");
        jPanel15.add(jLabel36, new org.netbeans.lib.awtextra.AbsoluteConstraints(30, 280, -1, -1));

        txtNombre.setBackground(new java.awt.Color(204, 204, 204));
        txtNombre.setBorder(null);
        jPanel15.add(txtNombre, new org.netbeans.lib.awtextra.AbsoluteConstraints(30, 300, 300, 30));

        jLabel37.setFont(new java.awt.Font("Segoe UI", 1, 12)); // NOI18N
        jLabel37.setText("Rol:");
        jPanel15.add(jLabel37, new org.netbeans.lib.awtextra.AbsoluteConstraints(30, 360, 90, -1));

        cbxRol.setModel(new javax.swing.DefaultComboBoxModel<>(Servicio.RolesSistema.todos().stream()
                .filter(rol -> !Servicio.RolesSistema.COCINERO.equals(rol))
                .toArray(String[]::new)));
        jPanel15.add(cbxRol, new org.netbeans.lib.awtextra.AbsoluteConstraints(30, 380, 300, 30));

        jPanel16.setBackground(new java.awt.Color(0, 0, 0));

        javax.swing.GroupLayout jPanel16Layout = new javax.swing.GroupLayout(jPanel16);
        jPanel16.setLayout(jPanel16Layout);
        jPanel16Layout.setHorizontalGroup(
            jPanel16Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGap(0, 300, Short.MAX_VALUE)
        );
        jPanel16Layout.setVerticalGroup(
            jPanel16Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGap(0, 2, Short.MAX_VALUE)
        );

        jPanel15.add(jPanel16, new org.netbeans.lib.awtextra.AbsoluteConstraints(30, 156, 300, 2));

        jPanel17.setBackground(new java.awt.Color(0, 0, 0));

        javax.swing.GroupLayout jPanel17Layout = new javax.swing.GroupLayout(jPanel17);
        jPanel17.setLayout(jPanel17Layout);
        jPanel17Layout.setHorizontalGroup(
            jPanel17Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGap(0, 300, Short.MAX_VALUE)
        );
        jPanel17Layout.setVerticalGroup(
            jPanel17Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGap(0, 2, Short.MAX_VALUE)
        );

        jPanel15.add(jPanel17, new org.netbeans.lib.awtextra.AbsoluteConstraints(30, 230, 300, 2));

        jPanel18.setBackground(new java.awt.Color(0, 0, 0));

        javax.swing.GroupLayout jPanel18Layout = new javax.swing.GroupLayout(jPanel18);
        jPanel18.setLayout(jPanel18Layout);
        jPanel18Layout.setHorizontalGroup(
            jPanel18Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGap(0, 300, Short.MAX_VALUE)
        );
        jPanel18Layout.setVerticalGroup(
            jPanel18Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGap(0, 2, Short.MAX_VALUE)
        );

        jPanel15.add(jPanel18, new org.netbeans.lib.awtextra.AbsoluteConstraints(30, 330, 300, 2));

        jPanel21.setBackground(new java.awt.Color(0, 0, 0));
        jPanel21.setLayout(new org.netbeans.lib.awtextra.AbsoluteLayout());

        jLabel39.setFont(new java.awt.Font("Segoe UI", 1, 14)); // NOI18N
        jLabel39.setForeground(new java.awt.Color(255, 255, 255));
        jLabel39.setHorizontalAlignment(javax.swing.SwingConstants.CENTER);
        jLabel39.setText("Nuevo Usuario");
        jPanel21.add(jLabel39, new org.netbeans.lib.awtextra.AbsoluteConstraints(0, 0, 310, 35));

        jPanel15.add(jPanel21, new org.netbeans.lib.awtextra.AbsoluteConstraints(0, 0, 360, 35));

        jPanel12.add(jPanel15, java.awt.BorderLayout.WEST);

        jTabbedPane1.addTab("Usuarios", jPanel12);

        jPanel11.setBackground(new java.awt.Color(204, 204, 204));
        jPanel11.setLayout(new org.netbeans.lib.awtextra.AbsoluteLayout());

        jLabel23.setFont(new java.awt.Font("Segoe UI", 1, 12)); // NOI18N
        jLabel23.setText("Nombre:");
        jPanel11.add(jLabel23, new org.netbeans.lib.awtextra.AbsoluteConstraints(12, 60, 68, 25));

        txtNombrePlato.setBackground(new java.awt.Color(204, 204, 204));
        txtNombrePlato.setBorder(null);
        jPanel11.add(txtNombrePlato, new org.netbeans.lib.awtextra.AbsoluteConstraints(85, 55, 240, 28));

        jLabel25.setFont(new java.awt.Font("Segoe UI", 1, 12)); // NOI18N
        jLabel25.setText("Precio:");
        jPanel11.add(jLabel25, new org.netbeans.lib.awtextra.AbsoluteConstraints(12, 154, 68, 25));

        txtPrecioPlato.setBackground(new java.awt.Color(204, 204, 204));
        txtPrecioPlato.setBorder(null);
        txtPrecioPlato.addKeyListener(new java.awt.event.KeyAdapter() {
            public void keyTyped(java.awt.event.KeyEvent evt) {
                txtPrecioPlatoKeyTyped(evt);
            }
        });
        jPanel11.add(txtPrecioPlato, new org.netbeans.lib.awtextra.AbsoluteConstraints(85, 149, 240, 28));

        btnGuardarPlato.setIcon(new javax.swing.ImageIcon(getClass().getResource("/Img/GuardarTodo.png"))); // NOI18N
        btnGuardarPlato.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnGuardarPlatoActionPerformed(evt);
            }
        });
        jPanel11.add(btnGuardarPlato, new org.netbeans.lib.awtextra.AbsoluteConstraints(12, 556, 150, 42));

        btnEditarPlato.setIcon(new javax.swing.ImageIcon(getClass().getResource("/Img/Actualizar (2).png"))); // NOI18N
        btnEditarPlato.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnEditarPlatoActionPerformed(evt);
            }
        });

        btnEliminarPlato.setIcon(new javax.swing.ImageIcon(getClass().getResource("/Img/eliminar.png"))); // NOI18N
        btnEliminarPlato.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnEliminarPlatoActionPerformed(evt);
            }
        });
        jPanel11.add(btnEliminarPlato, new org.netbeans.lib.awtextra.AbsoluteConstraints(12, 606, 150, 36));

        btnNuevoPlato.setIcon(new javax.swing.ImageIcon(getClass().getResource("/Img/nuevo.png"))); // NOI18N
        btnNuevoPlato.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnNuevoPlatoActionPerformed(evt);
            }
        });
        jPanel11.add(btnNuevoPlato, new org.netbeans.lib.awtextra.AbsoluteConstraints(174, 556, 150, 42));

        jPanel31.setBackground(new java.awt.Color(0, 0, 0));

        javax.swing.GroupLayout jPanel31Layout = new javax.swing.GroupLayout(jPanel31);
        jPanel31.setLayout(jPanel31Layout);
        jPanel31Layout.setHorizontalGroup(
            jPanel31Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGap(0, 0, Short.MAX_VALUE)
        );
        jPanel31Layout.setVerticalGroup(
            jPanel31Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGap(0, 0, Short.MAX_VALUE)
        );

        jPanel11.add(jPanel31, new org.netbeans.lib.awtextra.AbsoluteConstraints(85, 83, 240, 2));

        jPanel33.setBackground(new java.awt.Color(0, 0, 0));

        javax.swing.GroupLayout jPanel33Layout = new javax.swing.GroupLayout(jPanel33);
        jPanel33.setLayout(jPanel33Layout);
        jPanel33Layout.setHorizontalGroup(
            jPanel33Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGap(0, 0, Short.MAX_VALUE)
        );
        jPanel33Layout.setVerticalGroup(
            jPanel33Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGap(0, 0, Short.MAX_VALUE)
        );

        jPanel11.add(jPanel33, new org.netbeans.lib.awtextra.AbsoluteConstraints(85, 177, 240, 2));

        jPanel39.setBackground(new java.awt.Color(0, 0, 0));

        jLabel40.setFont(new java.awt.Font("Segoe UI", 1, 14)); // NOI18N
        jLabel40.setForeground(new java.awt.Color(255, 255, 255));
        jLabel40.setHorizontalAlignment(javax.swing.SwingConstants.CENTER);
        jLabel40.setText("Platos del Día");

        javax.swing.GroupLayout jPanel39Layout = new javax.swing.GroupLayout(jPanel39);
        jPanel39.setLayout(jPanel39Layout);
        jPanel39Layout.setHorizontalGroup(
            jPanel39Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addComponent(jLabel40, javax.swing.GroupLayout.DEFAULT_SIZE, 290, Short.MAX_VALUE)
        );
        jPanel39Layout.setVerticalGroup(
            jPanel39Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(jPanel39Layout.createSequentialGroup()
                .addContainerGap()
                .addComponent(jLabel40, javax.swing.GroupLayout.DEFAULT_SIZE, 24, Short.MAX_VALUE)
                .addContainerGap())
        );

        jPanel11.add(jPanel39, new org.netbeans.lib.awtextra.AbsoluteConstraints(0, 0, 340, 45));
        jPanel11.add(txtIdPlato, new org.netbeans.lib.awtextra.AbsoluteConstraints(110, 470, 80, -1));

        TablePlatos.setModel(new javax.swing.table.DefaultTableModel(
            new Object [][] {

            },
            new String [] {
                "ID", "DESCRIPCIÓN", "PRECIO"
            }
        ));
        TablePlatos.setRowHeight(23);
        TablePlatos.addMouseListener(new java.awt.event.MouseAdapter() {
            public void mouseClicked(java.awt.event.MouseEvent evt) {
                TablePlatosMouseClicked(evt);
            }
        });
        jScrollPane4.setViewportView(TablePlatos);
        if (TablePlatos.getColumnModel().getColumnCount() > 0) {
            TablePlatos.getColumnModel().getColumn(0).setMinWidth(100);
            TablePlatos.getColumnModel().getColumn(0).setPreferredWidth(100);
            TablePlatos.getColumnModel().getColumn(0).setMaxWidth(150);
            TablePlatos.getColumnModel().getColumn(2).setMinWidth(200);
            TablePlatos.getColumnModel().getColumn(2).setPreferredWidth(200);
            TablePlatos.getColumnModel().getColumn(2).setMaxWidth(300);
        }

        javax.swing.GroupLayout jPanel2Layout = new javax.swing.GroupLayout(jPanel2);
        jPanel2.setLayout(jPanel2Layout);
        jPanel2Layout.setHorizontalGroup(
            jPanel2Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(jPanel2Layout.createSequentialGroup()
                .addGap(26, 26, 26)
                .addComponent(jPanel11, javax.swing.GroupLayout.PREFERRED_SIZE, 289, javax.swing.GroupLayout.PREFERRED_SIZE)
                .addGap(30, 30, 30)
                .addComponent(jScrollPane4, javax.swing.GroupLayout.DEFAULT_SIZE, 718, Short.MAX_VALUE)
                .addContainerGap())
        );
        jPanel2Layout.setVerticalGroup(
            jPanel2Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(jPanel2Layout.createSequentialGroup()
                .addGap(25, 25, 25)
                .addGroup(jPanel2Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING, false)
                    .addComponent(jScrollPane4)
                    .addComponent(jPanel11, javax.swing.GroupLayout.DEFAULT_SIZE, 543, Short.MAX_VALUE))
                .addContainerGap(22, Short.MAX_VALUE))
        );

        jTabbedPane1.addTab("Catálogo de Platos", jPanel2);

        getContentPane().add(jTabbedPane1, new org.netbeans.lib.awtextra.AbsoluteConstraints(150, 95, 1080, 620));

        pack();
    }// </editor-fold>//GEN-END:initComponents

    private void btnSalaActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnSalaActionPerformed
        if (!autorizar(PoliticaAcceso.Accion.CONSULTAR_SALAS)) return;
        LimpiarTableMenu();
        if (jTabbedPane1.getSelectedIndex() == 1) {
            javax.swing.SwingUtilities.invokeLater(() -> refrescarVistaVisible(1, jTabbedPane1.getTitleAt(1)));
        } else {
            jTabbedPane1.setSelectedIndex(1);
        }
    }//GEN-LAST:event_btnSalaActionPerformed

    private void btnConfigActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnConfigActionPerformed
        boolean puedeConfig = politicaAcceso.permite(PoliticaAcceso.Accion.EDITAR_CONFIGURACION);
        boolean puedeRoles = politicaAcceso.permite(PoliticaAcceso.Accion.GESTIONAR_ROLES_ACCESOS);
        if (!puedeConfig && !puedeRoles) {
            autorizar(PoliticaAcceso.Accion.EDITAR_CONFIGURACION);
            return;
        }
        jTabbedPane1.setSelectedIndex(6);
        if (!puedeConfig && tabConfigDerecha != null) {
            int idxRoles = tabConfigDerecha.indexOfTab("Roles y accesos");
            if (idxRoles >= 0) {
                tabConfigDerecha.setSelectedIndex(idxRoles);
            }
        }
    }//GEN-LAST:event_btnConfigActionPerformed

    private void btnVentasActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnVentasActionPerformed
        if (!autorizar(PoliticaAcceso.Accion.CONSULTAR_HISTORIAL)) return;
        if (jTabbedPane1.getSelectedIndex() == 5) {
            javax.swing.SwingUtilities.invokeLater(() -> refrescarVistaVisible(5, jTabbedPane1.getTitleAt(5)));
        } else {
            jTabbedPane1.setSelectedIndex(5);
        }
    }//GEN-LAST:event_btnVentasActionPerformed

    private void btnUsuariosActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnUsuariosActionPerformed
        if (!autorizar(PoliticaAcceso.Accion.GESTIONAR_USUARIOS)) return;
        if (jTabbedPane1.getSelectedIndex() == 7) {
            javax.swing.SwingUtilities.invokeLater(() -> refrescarVistaVisible(7, jTabbedPane1.getTitleAt(7)));
        } else {
            jTabbedPane1.setSelectedIndex(7);
        }
    }//GEN-LAST:event_btnUsuariosActionPerformed

    private void btnActualizarConfigActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnActualizarConfigActionPerformed
        if (!autorizar(PoliticaAcceso.Accion.EDITAR_CONFIGURACION)) return;
        Config candidata = recogerYValidarConfiguracionFormulario();
        if (candidata == null) {
            return;
        }
        if (!validarCamposImpresionCocina()) {
            return;
        }
        boolean tasaCambio = candidata.getTasaDolar() != null && (
                conf == null || conf.getTasaDolar() == null
                || conf.getTasaDolar().compareTo(candidata.getTasaDolar()) != 0
        );
        Map<String, String> operativasCocina = recogerFlagsOperativasCocina();

        if (adaptadorConfigHttp != null) {
            iniciarActualizacionConfiguracionRemota(candidata, tasaCambio, operativasCocina);
            return;
        }
        ejecutarActualizacionConfiguracionLocal(candidata, tasaCambio, operativasCocina);
    }//GEN-LAST:event_btnActualizarConfigActionPerformed

    private Config recogerYValidarConfiguracionFormulario() {
        if (txtRucConfig.getText().trim().isEmpty()) {
            mostrarAlertaCampo(txtRucConfig, "El RIF es obligatorio.");
            return null;
        }
        if (txtNombreConfig.getText().trim().isEmpty()) {
            mostrarAlertaCampo(txtNombreConfig, "El nombre de la empresa es obligatorio.");
            return null;
        }
        if (txtTelefonoConfig.getText().trim().isEmpty()) {
            mostrarAlertaCampo(txtTelefonoConfig, "El teléfono es obligatorio.");
            return null;
        }
        if (txtDireccionConfig.getText().trim().isEmpty()) {
            mostrarAlertaCampo(txtDireccionConfig, "La dirección es obligatoria.");
            return null;
        }

        Config candidata = copiarConfiguracion(conf != null ? conf : nuevoConfigPorDefecto());
        candidata.setRif(txtRucConfig.getText().trim());
        candidata.setNombre(txtNombreConfig.getText().trim());
        candidata.setTelefono(txtTelefonoConfig.getText().trim());
        candidata.setDireccion(txtDireccionConfig.getText().trim());
        candidata.setMensaje(txtMensaje.getText().trim());

        if (txtTasaConfig == null || txtTasaConfig.getText().trim().isEmpty()) {
            mostrarAlertaCampo(txtTasaConfig, "La tasa de cambio oficial es obligatoria.");
            return null;
        }
        try {
            BigDecimal tasa = new BigDecimal(txtTasaConfig.getText().trim());
            BigDecimal tasaValida = com.restaurante.shared.finanzas.CalculadoraMonetariaPedido.validarTasa(tasa);
            candidata.setTasaDolar(tasaValida);
        } catch (NumberFormatException | com.restaurante.shared.error.ExcepcionApi ex) {
            mostrarAlertaCampo(txtTasaConfig, "La tasa debe ser numérica positiva con hasta cuatro decimales.");
            return null;
        }

        if (txtIvaConfig == null || txtIvaConfig.getText().trim().isEmpty()) {
            mostrarAlertaCampo(txtIvaConfig, "El porcentaje de IVA es obligatorio.");
            return null;
        }
        try {
            BigDecimal iva = new BigDecimal(txtIvaConfig.getText().trim());
            BigDecimal ivaValido = com.restaurante.shared.finanzas.CalculadoraMonetariaPedido.validarIva(iva);
            candidata.setIvaPorcentaje(ivaValido);
        } catch (NumberFormatException | com.restaurante.shared.error.ExcepcionApi ex) {
            mostrarAlertaCampo(txtIvaConfig, "El IVA debe estar entre 0 y 100%, con hasta dos decimales.");
            return null;
        }

        if (txtRutaLogo != null) {
            String rutaLogo = txtRutaLogo.getText().trim();
            candidata.setLogoPath(rutaLogo.isEmpty() ? null : rutaLogo);
        }
        if (chkImprimirLogoTicket != null) {
            candidata.setImprimirLogoTicket(chkImprimirLogoTicket.isSelected());
        }
        if (txtClienteDefaultNombre != null) {
            candidata.setClienteDefaultNombre(txtClienteDefaultNombre.getText());
        }
        if (txtClienteDefaultDoc != null) {
            candidata.setClienteDefaultDocumento(txtClienteDefaultDoc.getText());
        }
        if (spMesesRetencion != null) {
            try {
                int meses = (Integer) spMesesRetencion.getValue();
                candidata.setMesesRetencionPedidos(
                        com.restaurante.shared.config.CatalogoConfiguracionOperativa.validarMesesRetencion(meses));
            } catch (Exception ex) {
                mostrarAlertaCampo(spMesesRetencion, "Indica un período de retención válido (al menos 1 mes).");
                return null;
            }
        }
        try {
            String idTxt = txtIdConfig.getText().trim();
            if (!idTxt.isEmpty()) {
                candidata.setId(Integer.parseInt(idTxt));
            } else if (adaptadorConfigHttp != null && conf == null) {
                candidata.setId(0);
            } else {
                candidata.setId(candidata.getId() > 0 ? candidata.getId() : 1);
            }
        } catch (NumberFormatException ex) {
            candidata.setId((adaptadorConfigHttp != null && conf == null) ? 0
                    : (candidata.getId() > 0 ? candidata.getId() : 1));
        }
        if (cbImpresorasConfig != null && cbImpresorasConfig.getSelectedItem() != null) {
            candidata.setImpresoraTickets(cbImpresorasConfig.getSelectedItem().toString());
        }
        if (cbModoSalidaConfig != null && cbModoSalidaConfig.getSelectedItem() instanceof Modelo.ModoSalidaTicket m) {
            candidata.setModoSalidaTickets(m);
        }
        candidata.setModoAtencion(modoAtencionActual);
        return candidata;
    }

    private boolean validarCamposImpresionCocina() {
        try {
            if (txtImpresoraCocinaIp != null) {
                com.restaurante.shared.config.CatalogoConfiguracionOperativa.validarYNormalizarEntrada(
                        Modelo.ConfigClaves.IMPRESORA_COCINA_IP, txtImpresoraCocinaIp.getText());
            }
            if (txtImpresoraCocinaPuerto != null) {
                com.restaurante.shared.config.CatalogoConfiguracionOperativa.validarYNormalizarEntrada(
                        Modelo.ConfigClaves.IMPRESORA_COCINA_PUERTO, txtImpresoraCocinaPuerto.getText());
            }
            return true;
        } catch (com.restaurante.shared.error.ExcepcionApi ex) {
            String mensaje = ex.getMessage() == null ? "Datos de impresora de cocina inválidos." : ex.getMessage();
            if (mensaje.toLowerCase(java.util.Locale.ROOT).contains("puerto") && txtImpresoraCocinaPuerto != null) {
                mostrarAlertaCampo(txtImpresoraCocinaPuerto, mensaje);
            } else if (txtImpresoraCocinaIp != null) {
                mostrarAlertaCampo(txtImpresoraCocinaIp, mensaje);
            }
            return false;
        }
    }

    private Map<String, String> recogerFlagsOperativasCocina() {
        Map<String, String> flags = new java.util.LinkedHashMap<>();
        if (chkImprimirComandaCocina != null) {
            flags.put(Modelo.ConfigClaves.IMPRIMIR_COMANDA_COCINA,
                    chkImprimirComandaCocina.isSelected() ? "1" : "0");
        }
        if (chkImprimirComandaLocal != null) {
            flags.put(Modelo.ConfigClaves.IMPRIMIR_COMANDA_LOCAL,
                    chkImprimirComandaLocal.isSelected() ? "1" : "0");
        }
        try {
            if (txtImpresoraCocinaIp != null) {
                flags.put(Modelo.ConfigClaves.IMPRESORA_COCINA_IP,
                        com.restaurante.shared.config.CatalogoConfiguracionOperativa.validarYNormalizarEntrada(
                                Modelo.ConfigClaves.IMPRESORA_COCINA_IP, txtImpresoraCocinaIp.getText()));
            }
            if (txtImpresoraCocinaPuerto != null) {
                flags.put(Modelo.ConfigClaves.IMPRESORA_COCINA_PUERTO,
                        com.restaurante.shared.config.CatalogoConfiguracionOperativa.validarYNormalizarEntrada(
                                Modelo.ConfigClaves.IMPRESORA_COCINA_PUERTO, txtImpresoraCocinaPuerto.getText()));
            }
        } catch (com.restaurante.shared.error.ExcepcionApi ex) {
            throw Modelo.ErrorAplicacionException.validacion(
                    ex.getMessage() == null ? "Datos de impresora de cocina inválidos." : ex.getMessage());
        }
        if (chkPantallaCocina != null) {
            flags.put(Modelo.ConfigClaves.PANTALLA_COCINA_HABILITADA,
                    chkPantallaCocina.isSelected() ? "1" : "0");
        }
        if (chkPorLimpiarMesas != null) {
            flags.put(Modelo.ConfigClaves.MESA_ESTADO_POR_LIMPIAR,
                    chkPorLimpiarMesas.isSelected() ? "1" : "0");
        }
        try {
            if (txtAlertaEsperaMin != null) {
                flags.put(Modelo.ConfigClaves.MESA_ALERTA_ESPERA_MIN,
                        com.restaurante.shared.config.CatalogoConfiguracionOperativa.validarYNormalizarEntrada(
                                Modelo.ConfigClaves.MESA_ALERTA_ESPERA_MIN, txtAlertaEsperaMin.getText()));
            }
            if (txtAlertaCuentaMin != null) {
                flags.put(Modelo.ConfigClaves.MESA_ALERTA_CUENTA_MIN,
                        com.restaurante.shared.config.CatalogoConfiguracionOperativa.validarYNormalizarEntrada(
                                Modelo.ConfigClaves.MESA_ALERTA_CUENTA_MIN, txtAlertaCuentaMin.getText()));
            }
        } catch (com.restaurante.shared.error.ExcepcionApi ex) {
            throw Modelo.ErrorAplicacionException.validacion(
                    ex.getMessage() == null ? "Umbrales de alerta de mesa inválidos." : ex.getMessage());
        }
        if (txtIndicacionesCocina != null) {
            String valorCrudo = txtIndicacionesCocina.getText();
            try {
                String normalizado = com.restaurante.shared.config.CatalogoConfiguracionOperativa.validarYNormalizarEntrada(
                        Modelo.ConfigClaves.INDICACIONES_COCINA, valorCrudo);
                flags.put(Modelo.ConfigClaves.INDICACIONES_COCINA, normalizado);
            } catch (Modelo.ErrorAplicacionException ex) {
                // Validación previa para feedback en UI; el backend también valida
                throw ex;
            }
        }
        if (cbModoCobroConfig != null) {
            String modoSel = codigoModoCobroPorIndice(cbModoCobroConfig.getSelectedIndex());
            modoCobroActual = modoSel;
            flags.put(Modelo.ConfigClaves.MODO_COBRO, modoSel);
        }
        return flags;
    }

    private void ejecutarActualizacionConfiguracionLocal(
            Config candidata, boolean tasaCambioLocal, Map<String, String> operativasCocina) {
        versionCargaConfig++;
        if (btnActualizarConfig != null) {
            btnActualizarConfig.setEnabled(false);
        }
        record VerificacionTasaLocal(boolean tasaCambio, int estimados) { }

        Servicio.ConcurrenciaServicio.ejecutarAsync(
                () -> {
                    boolean tasaCambio = tasaCambioLocal;
                    if (!tasaCambio && candidata.getTasaDolar() != null) {
                        try {
                            Config vigenteBd = lgDao.datosEmpresa();
                            if (vigenteBd != null && vigenteBd.getTasaDolar() != null
                                    && vigenteBd.getTasaDolar().compareTo(candidata.getTasaDolar()) != 0) {
                                tasaCambio = true;
                            }
                        } catch (Exception ignored) {
                        }
                    }
                    int estimados = tasaCambio ? configServicio.contarPedidosAbiertosAfectadosPorTasa() : 0;
                    return new VerificacionTasaLocal(tasaCambio, estimados);
                },
                verificacion -> {
                    if (verificacion.tasaCambio()
                            && !confirmarCambioTasaConUsuario(candidata.getTasaDolar(), verificacion.estimados())) {
                        if (btnActualizarConfig != null) {
                            btnActualizarConfig.setEnabled(true);
                        }
                        return;
                    }
                    persistirConfiguracionLocalAsync(candidata, verificacion.tasaCambio(), operativasCocina);
                },
                ex -> {
                    if (btnActualizarConfig != null) {
                        btnActualizarConfig.setEnabled(true);
                    }
                    String mensaje = (ex instanceof ErrorAplicacionException || ex instanceof DataAccessException)
                            ? ex.getMessage() : "No se pudo verificar la configuración actual: " + ex.getMessage();
                    JOptionPane.showMessageDialog(this, mensaje, "Error al guardar configuración", JOptionPane.ERROR_MESSAGE);
                }
        );
    }

    private void persistirConfiguracionLocalAsync(
            Config candidata, boolean actualizarTasa, Map<String, String> operativasCocina) {
        record ResultadoLocal(boolean modificado, Modelo.ResultadoActualizacionPrecios resTasa) { }
        final String actorEdt = getNombreUsuarioActual();
        final java.util.concurrent.atomic.AtomicReference<Modelo.ResultadoActualizacionPrecios> tasaAplicadaRef =
                new java.util.concurrent.atomic.AtomicReference<>();

        Servicio.ConcurrenciaServicio.ejecutarAsync(
                () -> {
                    Modelo.ResultadoActualizacionPrecios resTasa = null;
                    if (actualizarTasa) {
                        try {
                            resTasa = configServicio.actualizarTasaYRecalcularPendientes(
                                    candidata.getTasaDolar(), actorEdt);
                            tasaAplicadaRef.set(resTasa);
                        } catch (Exception ex) {
                            throw new IllegalStateException("RECALCULO_TASA_FALLIDO:" + mensajeError(ex), ex);
                        }
                    }
                    if (!operativasCocina.isEmpty()) {
                        configServicio.guardarVarios(operativasCocina);
                    }
                    boolean modif = lgDao.ModificarDatos(candidata);
                    return new ResultadoLocal(modif, resTasa);
                },
                ok -> {
                    if (btnActualizarConfig != null) {
                        btnActualizarConfig.setEnabled(true);
                    }
                    if (ok.modificado() || ok.resTasa() != null || !operativasCocina.isEmpty()) {
                        aplicarConfiguracionGuardadaEnEdt(candidata, ok.resTasa(), null, operativasCocina);
                    } else {
                        mostrarAvisoEnBanda("No había cambios en la configuración");
                    }
                },
                ex -> {
                    if (btnActualizarConfig != null) {
                        btnActualizarConfig.setEnabled(true);
                    }
                    Throwable causa = ex instanceof java.util.concurrent.ExecutionException && ex.getCause() != null
                            ? ex.getCause() : ex;
                    if (causa instanceof IllegalStateException ise && ise.getMessage() != null
                            && ise.getMessage().startsWith("RECALCULO_TASA_FALLIDO:")) {
                        JOptionPane.showMessageDialog(this,
                                "La operación fue completamente revertida. No se aplicaron cambios a la tasa ni a los pedidos:\n"
                                        + ise.getMessage().substring("RECALCULO_TASA_FALLIDO:".length()),
                                "Error en actualización de tasa", JOptionPane.ERROR_MESSAGE);
                        return;
                    }
                    Modelo.ResultadoActualizacionPrecios tasaYaAplicada = tasaAplicadaRef.get();
                    if (tasaYaAplicada != null) {
                        if (conf == null) {
                            conf = nuevoConfigPorDefecto();
                            conf.setId(0);
                        }
                        conf.setTasaDolar(candidata.getTasaDolar());
                        actualizarEstadoTasaUI();
                        RefrescoVistas.notificar(RefrescoVistas.PLATOS, tasaYaAplicada);
                        RefrescoVistas.notificar(RefrescoVistas.PEDIDOS, tasaYaAplicada);
                    }
                    String mensaje = (causa instanceof ErrorAplicacionException || causa instanceof DataAccessException)
                            ? causa.getMessage() : "No se pudo actualizar la configuración: " + mensajeError(causa);
                    JOptionPane.showMessageDialog(this, mensaje, "Error al guardar configuración", JOptionPane.ERROR_MESSAGE);
                }
        );
    }

    private void iniciarActualizacionConfiguracionRemota(
            Config candidata, boolean tasaCambio, Map<String, String> operativasCocina) {
        versionCargaConfig++;
        if (btnActualizarConfig != null) {
            btnActualizarConfig.setEnabled(false);
        }
        if (!tasaCambio) {
            guardarConfiguracionRemotaAsync(candidata, false, null, operativasCocina);
            return;
        }
        Servicio.ConcurrenciaServicio.ejecutarAsync(
                () -> adaptadorConfigHttp.contarPedidosAbiertosTasa(),
                estimados -> {
                    if (!confirmarCambioTasaConUsuario(candidata.getTasaDolar(), estimados)) {
                        if (btnActualizarConfig != null) {
                            btnActualizarConfig.setEnabled(true);
                        }
                        return;
                    }
                    String idempotencyKey = java.util.UUID.randomUUID().toString();
                    guardarConfiguracionRemotaAsync(candidata, true, idempotencyKey, operativasCocina);
                },
                ex -> {
                    if (btnActualizarConfig != null) {
                        btnActualizarConfig.setEnabled(true);
                    }
                    JOptionPane.showMessageDialog(this,
                            "No se pudo consultar el impacto de la tasa de cambio:\n" + mensajeError(ex),
                            "Error de conexión", JOptionPane.ERROR_MESSAGE);
                }
        );
    }

    private void guardarConfiguracionRemotaAsync(
            Config candidata, boolean actualizarTasa, String idempotencyKey, Map<String, String> operativasCocina) {
        record ResultadoGuardadoRemoto(
                Config guardada,
                Modelo.ResultadoActualizacionPrecios resultadoTasa,
                com.restaurante.shared.dto.EstadoTasaCambioDto estadoTasa) { }

        final java.util.concurrent.atomic.AtomicReference<Modelo.ResultadoActualizacionPrecios> tasaAplicadaRef =
                new java.util.concurrent.atomic.AtomicReference<>();

        Servicio.ConcurrenciaServicio.ejecutarAsync(
                () -> {
                    Modelo.ResultadoActualizacionPrecios resTasa = actualizarTasa
                            ? adaptadorConfigHttp.actualizarTasaYRecalcular(candidata.getTasaDolar(), idempotencyKey)
                            : null;
                    if (resTasa != null) {
                        tasaAplicadaRef.set(resTasa);
                    }
                    if (!operativasCocina.isEmpty()) {
                        adaptadorConfigHttp.guardarVarios(operativasCocina);
                    }
                    Config guardada = adaptadorConfigHttp.guardarEmpresa(candidata);
                    com.restaurante.shared.dto.EstadoTasaCambioDto estado = adaptadorConfigHttp.consultarEstadoTasaCambio();
                    return new ResultadoGuardadoRemoto(guardada, resTasa, estado);
                },
                ok -> {
                    if (btnActualizarConfig != null) {
                        btnActualizarConfig.setEnabled(true);
                    }
                    aplicarConfiguracionGuardadaEnEdt(ok.guardada(), ok.resultadoTasa(), ok.estadoTasa(), operativasCocina);
                },
                ex -> {
                    if (btnActualizarConfig != null) {
                        btnActualizarConfig.setEnabled(true);
                    }
                    Modelo.ResultadoActualizacionPrecios tasaYaAplicada = tasaAplicadaRef.get();
                    if (tasaYaAplicada != null) {
                        if (conf == null) {
                            conf = nuevoConfigPorDefecto();
                            conf.setId(0);
                        }
                        conf.setTasaDolar(candidata.getTasaDolar());
                        actualizarEstadoTasaUI();
                        RefrescoVistas.notificar(RefrescoVistas.PLATOS, tasaYaAplicada);
                        RefrescoVistas.notificar(RefrescoVistas.PEDIDOS, tasaYaAplicada);
                    }
                    String prefijo = tasaYaAplicada != null
                            ? "La tasa oficial YA fue actualizada y propagada, pero falló guardar el resto de datos:\n"
                            : "No se pudo actualizar la configuración:\n";
                    JOptionPane.showMessageDialog(this,
                            prefijo + mensajeError(ex),
                            "Error al guardar configuración", JOptionPane.ERROR_MESSAGE);
                }
        );
    }

    private boolean confirmarCambioTasaConUsuario(BigDecimal tasaNueva, int estimados) {
        int confirmacion = JOptionPane.showConfirmDialog(
                this,
                "La nueva tasa de cambio (" + tasaNueva.toPlainString() + ") recalculará "
                        + (estimados > 0 ? "aproximadamente " + estimados + " pedido(s) abierto(s)" : "los pedidos abiertos")
                        + " pendientes de cobro.\n¿Desea continuar con la actualización?",
                "Confirmar cambio de tasa global",
                JOptionPane.YES_NO_OPTION,
                JOptionPane.WARNING_MESSAGE);
        return confirmacion == JOptionPane.YES_OPTION;
    }

    private void aplicarConfiguracionGuardadaEnEdt(
            Config guardada,
            Modelo.ResultadoActualizacionPrecios resTasa,
            com.restaurante.shared.dto.EstadoTasaCambioDto estadoTasaRemoto,
            Map<String, String> operativasCocina) {
        conf = guardada;
        if (operativasCocina != null) {
            if (operativasCocina.containsKey(Modelo.ConfigClaves.IMPRIMIR_COMANDA_LOCAL)) {
                imprimirComandaLocalActual = parsearBooleanoConfig(
                        operativasCocina.get(Modelo.ConfigClaves.IMPRIMIR_COMANDA_LOCAL), false);
            }
            boolean contieneIp = operativasCocina.containsKey(Modelo.ConfigClaves.IMPRESORA_COCINA_IP);
            boolean contienePuerto = operativasCocina.containsKey(Modelo.ConfigClaves.IMPRESORA_COCINA_PUERTO);
            if (contieneIp || contienePuerto) {
                String ip = operativasCocina.getOrDefault(Modelo.ConfigClaves.IMPRESORA_COCINA_IP, "");
                int puerto = parsearPuertoCocinaSeguro(
                        operativasCocina.getOrDefault(Modelo.ConfigClaves.IMPRESORA_COCINA_PUERTO, "9100"));
                infraestructura.impresion.SpoolerCocinaTcp.configurarDestinoCocina(ip, puerto);
            }
        }
        actualizarNombreRestaurante(conf.getNombre());
        actualizarLogoEIcono(conf.getLogoPath());
        Servicio.ServicioImpresionTicket.setImpresoraGlobal(conf.getImpresoraTickets());
        cambiarModoSalidaGlobal(conf.getModoSalidaTickets());
        if (estadoTasaRemoto != null) {
            aplicarEstadoTasaEnEdt(
                    estadoTasaRemoto.tasaDolar(),
                    estadoTasaRemoto.actualizadoEn() != null ? java.sql.Timestamp.from(estadoTasaRemoto.actualizadoEn()) : null,
                    estadoTasaRemoto.desactualizada());
        } else {
            actualizarEstadoTasaUI();
        }
        actualizarTextoCheckboxIvaPlato();
        if (resTasa != null) {
            RefrescoVistas.notificar(RefrescoVistas.PLATOS, resTasa);
            RefrescoVistas.notificar(RefrescoVistas.PEDIDOS, resTasa);
        }
        reintentarComandasRemotasPendientes(true);
        versionCargaConfig++;
        String aviso = "Configuración guardada";
        if (resTasa != null && resTasa.pedidosRecalculados() > 0) {
            aviso += " (Recalculados " + resTasa.pedidosRecalculados() + " pedidos abiertos con la nueva tasa).";
        }
        mostrarAvisoEnBanda(aviso);
    }

    private Config copiarConfiguracion(Config original) {
        Config copia = new Config(original.getId(), original.getRuc(), original.getNombre(),
                original.getTelefono(), original.getDireccion(), original.getMensaje(),
                original.getTasaDolar(), original.getIvaPorcentaje(), original.getLogoPath());
        copia.setClienteDefaultNombre(original.getClienteDefaultNombre());
        copia.setClienteDefaultDocumento(original.getClienteDefaultDocumento());
        copia.setMesesRetencionPedidos(original.getMesesRetencionPedidos());
        copia.setImprimirLogoTicket(original.isImprimirLogoTicket());
        copia.setImpresoraTickets(original.getImpresoraTickets());
        copia.setModoSalidaTickets(original.getModoSalidaTickets());
        copia.setModoAtencion(original.getModoAtencion());
        return copia;
    }

    private void btnPdfPedidoActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnPdfPedidoActionPerformed
        if (!autorizar(PoliticaAcceso.Accion.CONSULTAR_HISTORIAL)) return;

        String idStr = txtIdHistorialPedido.getText().trim();
        if (idStr.isEmpty()) {
            idStr = txtIdPedido.getText().trim();
        }
        if (idStr.isEmpty()) {
            JOptionPane.showMessageDialog(null, "Selecciona una fila");
        } else {
            try {
                int id = Integer.parseInt(idStr);
                String motivo = solicitarMotivoAccion("Reimpresión de Factura",
                        "Ingrese el motivo de la reimpresión del pedido #" + id + ":", "Copia para el cliente");
                if (motivo == null) return;
                String usr = (LabelVendedor != null && !LabelVendedor.getText().isBlank()) ? LabelVendedor.getText().trim() : "Sistema";
                ejecutarReimpresionAsync(id, motivo, usr);

            } catch (Exception ex) {
                JOptionPane.showMessageDialog(this, "No se pudo generar el PDF: " + mensajeError(ex),
                        "Error", JOptionPane.ERROR_MESSAGE);
            }
        }
    }//GEN-LAST:event_btnPdfPedidoActionPerformed

    public void emitirPreFacturaActual() {
        if (!autorizar(PoliticaAcceso.Accion.CONSULTAR_PEDIDOS_PENDIENTES)) return;
        String idStr = txtIdPedido.getText().trim();
        if (idStr.isEmpty()) {
            idStr = txtIdHistorialPedido.getText().trim();
        }
        if (idStr.isEmpty()) {
            mostrarAvisoEnBanda("Seleccione un pedido para emitir la pre-factura");
            return;
        }
        try {
            int id = Integer.parseInt(idStr);
            pedidosControlador.emitirPreFactura(id);
            mostrarAvisoEnBanda("Pre-factura emitida exitosamente para pedido #" + id);
        } catch (NumberFormatException nfe) {
            mostrarAvisoEnBanda("Identificador de pedido inválido");
        } catch (Exception ex) {
            mostrarAvisoEnBanda("Error al emitir pre-factura: " + ex.getMessage());
            JOptionPane.showMessageDialog(this,
                    "No se pudo emitir la pre-factura: " + mensajeError(ex),
                    "Pre-Factura", JOptionPane.ERROR_MESSAGE);
        }
    }

    public void anularPorFugaActual() {
        if (!autorizar(PoliticaAcceso.Accion.CANCELAR_CUENTA_PENDIENTE)) return;
        String idStr = txtIdPedido.getText().trim();
        if (idStr.isEmpty()) {
            idStr = txtIdHistorialPedido.getText().trim();
        }
        if (idStr.isEmpty()) {
            mostrarAvisoEnBanda("Seleccione un pedido para anular por fuga");
            return;
        }
        int id;
        try {
            id = Integer.parseInt(idStr);
        } catch (NumberFormatException nfe) {
            mostrarAvisoEnBanda("Identificador de pedido inválido");
            return;
        }

        String motivo = (String) JOptionPane.showInputDialog(this,
                "Indique el motivo / detalle del no-pago para el pedido #" + id + ":\n"
                        + "La mesa se liberará inmediatamente sin generar faltantes falsos en caja.",
                "Anular por Fuga / No Pagó",
                JOptionPane.WARNING_MESSAGE,
                null,
                null,
                "Cliente se retiró sin pagar");

        if (motivo == null || motivo.trim().isEmpty()) {
            return;
        }

        int confirmacion = JOptionPane.showConfirmDialog(this,
                "¿Confirma anular el pedido #" + id + " por FUGA / NO-PAGO?\nMotivo: " + motivo.trim(),
                "Confirmar No-Pago (Fuga)",
                JOptionPane.YES_NO_OPTION,
                JOptionPane.WARNING_MESSAGE);
        if (confirmacion != JOptionPane.YES_OPTION) return;

        String usr = (LabelVendedor != null && !LabelVendedor.getText().isBlank()) ? LabelVendedor.getText().trim() : "Sistema";
        try {
            boolean exito = pedidosControlador.anularPedido(id, motivo.trim(), usr);
            if (exito) {
                mostrarAvisoEnBanda("Pedido #" + id + " anulado por fuga. Mesa liberada.");
                volverAInicioSeleccionSala();
                ListarPedidos();
                RefrescoVistas.notificar(RefrescoVistas.PEDIDOS);
                RefrescoVistas.notificar(RefrescoVistas.HISTORIAL);
                RefrescoVistas.notificar(RefrescoVistas.DASHBOARD);
            } else {
                JOptionPane.showMessageDialog(this, "No se pudo anular el pedido #" + id + ".", "Error", JOptionPane.ERROR_MESSAGE);
            }
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Error al anular pedido por fuga: " + mensajeError(ex), "Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    public void aplicarCortesiaActual() {
        if (!autorizar(PoliticaAcceso.Accion.APLICAR_CORTESIA)) return;
        String idStr = txtIdPedido.getText().trim();
        if (idStr.isEmpty()) {
            mostrarAvisoEnBanda("Seleccione un pedido para aplicar cortesía");
            return;
        }
        int idPedido;
        try {
            idPedido = Integer.parseInt(idStr);
        } catch (NumberFormatException nfe) {
            mostrarAvisoEnBanda("Identificador de pedido inválido");
            return;
        }

        if (totalPagoBsFac == null) {
            mostrarAvisoEnBanda("No se puede aplicar cortesía: el pedido no tiene total válido.");
            return;
        }

        String motivo = (String) JOptionPane.showInputDialog(this,
                "Indique el motivo / autorización de la Cortesía para el pedido #" + idPedido + ":\n"
                        + "Total de la cuenta: Bs. " + totalPagoBsFac.toPlainString() + "\n"
                        + "El saldo al cliente quedará en 0 y se registrará en Cierre Z como Cortesía.",
                "Registrar Cortesía / Consumo de la Casa",
                JOptionPane.QUESTION_MESSAGE,
                null,
                null,
                "Consumo de la casa / Autorizado por Gerencia");

        if (motivo == null || motivo.trim().isEmpty()) {
            return;
        }

        int confirmacion = JOptionPane.showConfirmDialog(this,
                "¿Confirma registrar el pedido #" + idPedido + " como CORTESÍA (consumo de la casa / 100% descuento)?",
                "Confirmar Cortesía",
                JOptionPane.YES_NO_OPTION,
                JOptionPane.QUESTION_MESSAGE);
        if (confirmacion != JOptionPane.YES_OPTION) return;

        Config cfg = obtenerEmpresaCacheOEnEdt();
        String defaultNombre = (cfg != null && cfg.getClienteDefaultNombre() != null)
                ? cfg.getClienteDefaultNombre() : "Consumidor Final";
        String defaultDoc = (cfg != null && cfg.getClienteDefaultDocumento() != null)
                ? cfg.getClienteDefaultDocumento() : "V-00000000";
        String clienteNombre = txtClienteNombreFac.getText().trim().isEmpty() ? defaultNombre : txtClienteNombreFac.getText().trim();
        String clienteDoc = txtClienteDocFac.getText().trim().isEmpty() ? defaultDoc : txtClienteDocFac.getText().trim();
        String mesaInfo = ped != null && ped.esPedidoRapido() ? "" : txtNumMesaFinalizar.getText().trim();
        long version = versionPedidoPantalla;
        ejecutarCortesiaPedido(idPedido, clienteNombre, clienteDoc, motivo.trim(), totalPagoBsFac, version, mesaInfo);
    }

    void ejecutarCortesiaPedido(int idPedido, String clienteNombre, String clienteDoc,
            String motivo, BigDecimal totalBs, long version, String mesaInfo) {
        if (btnCortesiaPedido != null) btnCortesiaPedido.setEnabled(false);
        if (btnFinalizar != null) btnFinalizar.setEnabled(false);

        if (pedidosControlador.soportaCobroFiscalRemoto()) {
            BigDecimal totalBs2 = totalBs.setScale(2, RoundingMode.HALF_UP);
            int versionEsperada = (ped != null && ped.getId() == idPedido && ped.getVersionPrecio() > 0)
                    ? ped.getVersionPrecio() : 1;
            Config empresa = obtenerEmpresaCacheOEnEdt();
            new javax.swing.SwingWorker<String, Void>() {
                @Override protected String doInBackground() {
                    var pago = new com.restaurante.shared.dto.PagoCobroDto("CORTESIA", "VES",
                            totalBs2, totalBs2, BigDecimal.ZERO.setScale(2), null, 1);
                    var solicitud = new com.restaurante.shared.dto.SolicitudCobroDto(
                            versionEsperada, clienteNombre, clienteDoc, List.of(pago), motivo);
                    String espacio = "cortesia:" + idPedido;
                    String huella = solicitud.toString();
                    String clave = clavesIdempotencia.clavePara(espacio, huella);
                    var resultado = pedidosControlador.cobrarFiscalRemoto(idPedido, clave, solicitud);
                    clavesIdempotencia.olvidar(espacio, huella);
                    try {
                        Config cfgImp = empresa != null ? empresa : new Config();
                        java.nio.file.Path pdf = Servicio.GeneradorPdfDocumentoFiscal.generarFactura(
                                resultado.factura(), cfgImp,
                                Servicio.GeneradorPdfPedido.resolverDirectorioFacturasPorDefecto());
                        var salida = Servicio.ServicioImpresionTicket.procesarSalidaResultado(pdf,
                                cfgImp.getModoSalidaTickets(), cfgImp.getImpresoraTickets());
                        return salida.esExito() ? null : salida.detalleError();
                    } catch (Exception ex) {
                        java.util.logging.Logger.getLogger(Sistema.class.getName()).log(
                                java.util.logging.Level.WARNING,
                                "La cortesía quedó registrada, pero no se pudo imprimir su comprobante local.", ex);
                        return ex.getMessage();
                    }
                }

                @Override protected void done() {
                    boolean mismoPedido = version == versionPedidoPantalla
                            && String.valueOf(idPedido).equals(txtIdPedido.getText());
                    try {
                        String avisoImpresion = get();
                        if (mismoPedido) {
                            volverAInicioSeleccionSala();
                        }
                        ListarPedidos();
                        RefrescoVistas.notificar(RefrescoVistas.PEDIDOS);
                        RefrescoVistas.notificar(RefrescoVistas.HISTORIAL);
                        RefrescoVistas.notificar(RefrescoVistas.DASHBOARD);
                        String prefijo = mesaInfo == null || mesaInfo.isEmpty()
                                ? "Pedido #" + idPedido : "Mesa " + mesaInfo;
                        if (avisoImpresion == null || avisoImpresion.isBlank()) {
                            mostrarAvisoEnBanda(prefijo + " registrado como CORTESÍA exitosamente.");
                        } else {
                            mostrarAvisoEnBanda(prefijo + " registrado como CORTESÍA (aviso impresión: "
                                    + avisoImpresion + ").");
                        }
                    } catch (Exception ex) {
                        if (mismoPedido) {
                            if (btnCortesiaPedido != null) btnCortesiaPedido.setEnabled(true);
                            if (btnFinalizar != null) btnFinalizar.setEnabled(true);
                        }
                        Throwable causa = ex instanceof java.util.concurrent.ExecutionException && ex.getCause() != null
                                ? ex.getCause() : ex;
                        JOptionPane.showMessageDialog(Sistema.this,
                                "No se pudo registrar la cortesía: " + mensajeError(causa),
                                "Error al aplicar cortesía", JOptionPane.ERROR_MESSAGE);
                    }
                }
            }.execute();
            return;
        }

        String clienteNombreMonolitico = clienteNombre;
        if (!clienteNombreMonolitico.contains("Cortesía") && !clienteNombreMonolitico.contains("Consumo de la Casa")) {
            clienteNombreMonolitico = clienteNombreMonolitico + " [Cortesía: " + motivo + "]";
        }
        List<Modelo.PagoPedido> pagos = List.of(new Modelo.PagoPedido("CORTESIA", "VES", totalBs));

        new FinalizarPedidoSwingWorker(pedidosControlador, idPedido, clienteNombreMonolitico, clienteDoc, "CORTESIA",
                pagos, resultado -> {
            boolean finalizado = resultado.finalizado();
            boolean mismoPedido = version == versionPedidoPantalla
                    && String.valueOf(idPedido).equals(txtIdPedido.getText());
            if (finalizado) {
                if (mismoPedido) {
                    volverAInicioSeleccionSala();
                }
                ListarPedidos();
                RefrescoVistas.notificar(RefrescoVistas.PEDIDOS);
                RefrescoVistas.notificar(RefrescoVistas.HISTORIAL);
                RefrescoVistas.notificar(RefrescoVistas.DASHBOARD);
                mostrarAvisoEnBanda((mesaInfo.isEmpty() ? "Pedido #" + idPedido : "Mesa " + mesaInfo)
                        + " registrado como CORTESÍA exitosamente.");
            } else {
                if (mismoPedido) {
                    if (btnCortesiaPedido != null) btnCortesiaPedido.setEnabled(true);
                    if (btnFinalizar != null) btnFinalizar.setEnabled(true);
                }
                mostrarAvisoEnBanda("El pedido no se finalizó");
            }
        }, (error, finalizacionConfirmada) -> {
            if (finalizacionConfirmada) {
                ListarPedidos();
                RefrescoVistas.notificar(RefrescoVistas.PEDIDOS);
                RefrescoVistas.notificar(RefrescoVistas.HISTORIAL);
                RefrescoVistas.notificar(RefrescoVistas.DASHBOARD);
            }
            boolean mismoPedido = version == versionPedidoPantalla
                    && String.valueOf(idPedido).equals(txtIdPedido.getText());
            if (finalizacionConfirmada) {
                if (mismoPedido) {
                    volverAInicioSeleccionSala();
                }
                mostrarErrorPdfFinalizado(idPedido, error);
            } else {
                if (mismoPedido) {
                    if (btnCortesiaPedido != null) btnCortesiaPedido.setEnabled(true);
                    if (btnFinalizar != null) btnFinalizar.setEnabled(true);
                }
                JOptionPane.showMessageDialog(this,
                        "No se pudo registrar la cortesía: " + mensajeError(error),
                        "Error al aplicar cortesía", JOptionPane.ERROR_MESSAGE);
            }
        }).execute();
    }

    private String formatearMetodoPagoUI(Pedidos p) {
        if (p == null) return "—";
        if (!"FINALIZADO".equalsIgnoreCase(p.getEstado())) {
            if (p.getPagos() != null && !p.getPagos().isEmpty()) {
                if (p.getPagos().size() == 1) {
                    return formatearNombreMetodoPago(p.getPagos().get(0).metodo());
                } else {
                    return "Mixto (" + p.getPagos().size() + ")";
                }
            }
            return "—";
        }
        if (p.getPagos() != null && !p.getPagos().isEmpty()) {
            if (p.getPagos().size() == 1) {
                return formatearNombreMetodoPago(p.getPagos().get(0).metodo());
            } else {
                return "Mixto (" + p.getPagos().size() + ")";
            }
        }
        if (p.getMetodoPago() != null && !p.getMetodoPago().isBlank()) {
            return formatearNombreMetodoPago(p.getMetodoPago());
        }
        return "Efectivo";
    }

    private String formatearNombreMetodoPago(String metodo) {
        if (metodo == null) return "—";
        return switch (metodo.toUpperCase(java.util.Locale.ROOT).trim()) {
            case "EFECTIVO_BS" -> "Efectivo Bs.";
            case "EFECTIVO_USD" -> "Efectivo $";
            case "EFECTIVO" -> "Efectivo";
            case "PAGO_MOVIL" -> "Pago móvil";
            case "CASHEA" -> "CASHEA";
            case "TARJETA" -> "Tarjeta";
            case "TRANSFERENCIA" -> "Transferencia";
            case "CORTESIA" -> "Cortesía";
            case "MIXTO" -> "Mixto";
            default -> metodo;
        };
    }

    private void btnModificarPedidoActionPerformed(java.awt.event.ActionEvent evt) {
        if (!autorizar(PoliticaAcceso.Accion.EDITAR_PEDIDOS_ABIERTOS)) return;
        if (ped == null || ped.getId() <= 0) {
            mostrarAvisoEnBanda("Selecciona un pedido para modificar");
            return;
        }

        final int idPedMod = ped.getId();
        final int idSalaMod = ped.getId_sala();
        final int numMesaMod = ped.getNum_mesa();
        final String nombreSalaMod = ped.getSala();

        vaciarCarritoVisual();
        idPedidoEdicion = idPedMod;
        idSalaEdicion = idSalaMod;
        numMesaEdicion = numMesaMod;
        txtTempIdSala.setText(String.valueOf(idSalaMod));
        txtTempNumMesa.setText(String.valueOf(numMesaMod));

        jPanel23.setBorder(javax.swing.BorderFactory.createTitledBorder(
                javax.swing.BorderFactory.createLineBorder(new java.awt.Color(0, 102, 102)),
                "MODIFICANDO PEDIDO N° " + idPedMod + " - " + (nombreSalaMod != null ? nombreSalaMod : "") + " | MESA " + numMesaMod,
                javax.swing.border.TitledBorder.DEFAULT_JUSTIFICATION,
                javax.swing.border.TitledBorder.DEFAULT_POSITION,
                new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 14),
                new java.awt.Color(0, 102, 102)));

        btnGenerarPedido.setText("Actualizar Pedido");
        AjusteTextoUi.ajustarBotonAlTexto(btnGenerarPedido, ANCHO_BOTON_ESTANDAR, ALTO_BOTON_ESTANDAR);
        jTabbedPane1.setSelectedIndex(3);
        txtBuscarPlato.requestFocusInWindow();

        DefaultTableModel tmp = (DefaultTableModel) tableMenu.getModel();
        asegurarColumnasTableMenu();
        boolean tieneColumnaIva = tmp.getColumnCount() >= 7;

        try {
            java.util.List<Modelo.DetallePedido> detalles = pedidosControlador.verPedidoDetalle(idPedMod);

            for (Modelo.DetallePedido det : detalles) {
                String nombre = det.getNombre();
                int idPlato = (det.getIdPlato() != null && det.getIdPlato() > 0) ? det.getIdPlato() : 0;
                boolean aplicaIva = det.getAplicaIva() != null ? det.getAplicaIva() : true;
                if (idPlato <= 0) {
                    for (int k = 0; k < tblTemPlatos.getRowCount(); k++) {
                        if (Tables.valorModelo(tblTemPlatos, k, 1).toString().equalsIgnoreCase(nombre)) {
                            idPlato = Integer.parseInt(Tables.valorModelo(tblTemPlatos, k, 0).toString());
                            if (det.getAplicaIva() == null) {
                                aplicaIva = platoAplicaIvaMap.getOrDefault(idPlato, true);
                            }
                            break;
                        }
                    }
                } else if (det.getAplicaIva() == null) {
                    aplicaIva = platoAplicaIvaMap.getOrDefault(idPlato, true);
                }
                Object[] O = new Object[Math.max(10, tmp.getColumnCount())];
                O[0] = idPlato > 0 ? idPlato : ""; 
                O[1] = nombre;
                O[2] = det.getCantidad();
                java.math.BigDecimal precio = det.getPrecioDecimal().setScale(2, java.math.RoundingMode.HALF_UP);
                String monedaDet = (det.getMonedaBase() != null && !det.getMonedaBase().isBlank())
                        ? det.getMonedaBase()
                        : "USD";
                BigDecimal tasaActual = getTasaActual();
                java.math.BigDecimal subtotal = precio.multiply(new java.math.BigDecimal(det.getCantidad())).setScale(2, java.math.RoundingMode.HALF_UP);
                O[3] = formatearMontoCelda(precio, monedaDet, tasaActual);
                O[4] = formatearMontoCelda(subtotal, monedaDet, tasaActual);
                O[5] = det.getComentario() != null ? det.getComentario() : "";
                if (tieneColumnaIva) {
                    BigDecimal ivaRef = (ped != null && ped.getIvaPorcentaje() != null)
                            ? ped.getIvaPorcentaje()
                            : ((conf != null && conf.getIvaPorcentaje() != null) ? conf.getIvaPorcentaje() : null);
                    O[6] = formatearEtiquetaIva(aplicaIva, ivaRef);
                }
                if (tmp.getColumnCount() > 7) {
                    O[7] = det.isEnviarCocina();
                }
                if (tmp.getColumnCount() > 8) {
                    O[8] = DialogoSeleccionVariantes.unirIds(det.getIdsOpcionesVariantes());
                }
                if (tmp.getColumnCount() > 9) {
                    O[9] = det.getVariantes() != null ? det.getVariantes().trim() : "";
                }
                tmp.addRow(O);
            }
            ocultarColumnasTecnicasTableMenu();
            instalarRendererVariantesTableMenu();
            TotalPagar(tableMenu, totalMenu);
            actualizarEstadoBotonesCarrito();

            if (ped.getIdMesonero() != null && ped.getIdMesonero() > 0) {
                boolean encontrado = false;
                for (int i = 0; i < cbMesoneroPedido.getItemCount(); i++) {
                    Object mObj = cbMesoneroPedido.getItemAt(i);
                    if (mObj instanceof Modelo.Mesonero m) {
                        if (m.getId() == ped.getIdMesonero()) {
                            cbMesoneroPedido.setSelectedIndex(i);
                            encontrado = true;
                            break;
                        }
                    }
                }
                if (encontrado) {
                    idMesoneroEdicionOriginal = ped.getIdMesonero();
                    nombreMesoneroEdicionOriginal = ped.getMesoneroNombre();
                    quitarMesoneroEdicion = false;
                } else {
                    idMesoneroEdicionOriginal = ped.getIdMesonero();
                    nombreMesoneroEdicionOriginal = ped.getMesoneroNombre();
                    cbMesoneroPedido.setSelectedIndex(0);
                    quitarMesoneroEdicion = false;
                    mostrarAvisoEnBanda("El mesonero asignado ('"
                            + (nombreMesoneroEdicionOriginal != null ? nombreMesoneroEdicionOriginal : ("#" + idMesoneroEdicionOriginal))
                            + "') ya no está activo; seleccione uno activo, use Quitar para liberarlo o se conservará la asignación.");
                }
            } else {
                idMesoneroEdicionOriginal = null;
                nombreMesoneroEdicionOriginal = null;
                quitarMesoneroEdicion = false;
            }
        } catch (Exception ex) {
            LimpiarTableMenu();
            mostrarAvisoEnBanda("Error al cargar detalles del pedido #" + idPedMod + ": " + ex.getMessage());
            JOptionPane.showMessageDialog(this,
                    "No se pudieron cargar los detalles del pedido #" + idPedMod + " para edición:\n" + ex.getMessage(),
                    "Error de Carga", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void btnPrevisualizarPedidoActionPerformed(java.awt.event.ActionEvent evt) {
        if (!autorizar(PoliticaAcceso.Accion.CONSULTAR_HISTORIAL)) return;

        String idStr = txtIdHistorialPedido.getText().trim();
        if (idStr.isEmpty()) {
            idStr = txtIdPedido.getText().trim();
        }
        if (idStr.isEmpty()) {
            mostrarAvisoEnBanda("Seleccione un pedido para previsualizar");
            return;
        }
        try {
            int id = Integer.parseInt(idStr);
            pedidosControlador.previsualizarPdfPedido(id);
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "No se pudo previsualizar el PDF: " + mensajeError(ex),
                    "Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void TablePedidosMouseClicked(java.awt.event.MouseEvent evt) {//GEN-FIRST:event_TablePedidosMouseClicked
        if (!autorizar(PoliticaAcceso.Accion.CONSULTAR_HISTORIAL)) return;
        int fila = TablePedidos.rowAtPoint(evt.getPoint());
        if (fila < 0) {
            return;
        }
        if (javax.swing.SwingUtilities.isRightMouseButton(evt)) {
            TablePedidos.setRowSelectionInterval(fila, fila);
        }
        if (evt.getClickCount() != 2) {
            return;
        }
        int id_pedido = Integer.parseInt(Tables.valorModelo(TablePedidos, fila, 0).toString());
        String estado = "";
        if (TablePedidos.getModel().getColumnCount() > 6) {
            Object estObj = Tables.valorModelo(TablePedidos, fila, 6);
            if (estObj != null) {
                estado = estObj.toString().trim();
            }
        }
        boolean esPendiente = "PENDIENTE".equalsIgnoreCase(estado) || "CUENTA".equalsIgnoreCase(estado);
        cargarPedidoEnPantalla(id_pedido, esPendiente);
    }//GEN-LAST:event_TablePedidosMouseClicked

    private void tableSalaMouseClicked(java.awt.event.MouseEvent evt) {//GEN-FIRST:event_tableSalaMouseClicked
        int fila = tableSala.rowAtPoint(evt.getPoint());
        if (fila < 0) {
            return;
        }
        txtIdSala.setText(Tables.valorModelo(tableSala, fila, 0).toString());
        txtNombreSala.setText(Tables.valorModelo(tableSala, fila, 1).toString());
        txtMesas.setText(Tables.valorModelo(tableSala, fila, 2).toString());
        try {
            int idSala = Integer.parseInt(Tables.valorModelo(tableSala, fila, 0).toString());
            String tipo = salaTipoMap.getOrDefault(idSala, "SALON");
            if (tableSala.getModel().getColumnCount() > 3 && Tables.valorModelo(tableSala, fila, 3) != null) {
                tipo = Tables.valorModelo(tableSala, fila, 3).toString();
            }
            boolean esBarra = "BARRA".equalsIgnoreCase(tipo);
            if (cbTipoSala != null) {
                cbTipoSala.setSelectedItem(esBarra ? "BARRA" : "SALÓN");
            }
            if (jLabel19 != null) {
                jLabel19.setText(esBarra ? "Puestos:" : "Mesas:");
            }
        } catch (Exception ignored) {}
        actualizarEstadoBotonesSalas();
    }//GEN-LAST:event_tableSalaMouseClicked

    private void txtIdConfigActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_txtIdConfigActionPerformed
        // TODO add your handling code here:
    }//GEN-LAST:event_txtIdConfigActionPerformed

    public void guardarOActualizarSala() {
        if (!autorizar(PoliticaAcceso.Accion.GESTIONAR_SALAS)) return;
        String idTxt = txtIdSala != null ? txtIdSala.getText().trim() : "";
        if (idTxt.isEmpty()) {
            ejecutarRegistrarSala();
        } else {
            ejecutarModificarSala();
        }
    }

    private static void establecerHabilitadoBotones(boolean habilitado, javax.swing.JButton... botones) {
        if (botones == null) {
            return;
        }
        for (javax.swing.JButton boton : botones) {
            if (boton != null) {
                boton.setEnabled(habilitado);
            }
        }
    }

    private void ejecutarRegistrarSala() {
        if (txtNombreSala.getText().trim().isEmpty() || txtMesas.getText().trim().isEmpty()) {
            if (txtNombreSala.getText().trim().isEmpty()) mostrarAlertaCampo(txtNombreSala, "El nombre de la sala es obligatorio.");
            else mostrarAlertaCampo(txtMesas, "El número de mesas es obligatorio.");
        } else {
            try {
                Salas candidata = new Salas();
                candidata.setNombre(txtNombreSala.getText().trim());
                candidata.setMesas(Integer.parseInt(txtMesas.getText().trim()));
                if (cbTipoSala != null) {
                    candidata.setTipo(String.valueOf(cbTipoSala.getSelectedItem()));
                }
                candidata.validarParaGuardar();
                establecerHabilitadoBotones(false, btnRegistrarSala, btnActualizarSala, btnEliminarSala);
                Servicio.ConcurrenciaServicio.ejecutarAsync(
                        () -> salasControlador.registrar(candidata),
                        ok -> {
                            establecerHabilitadoBotones(true, btnRegistrarSala, btnActualizarSala, btnEliminarSala);
                            actualizarEstadoBotonesSalas();
                            if (Boolean.TRUE.equals(ok)) {
                                LimpiarSala();
                                ListarSalas();
                                RefrescoVistas.notificar(RefrescoVistas.SALAS);
                                mostrarAvisoEnBanda("Sala registrada");
                            } else {
                                mostrarAvisoEnBanda("No se registró la sala");
                            }
                        },
                        err -> {
                            establecerHabilitadoBotones(true, btnRegistrarSala, btnActualizarSala, btnEliminarSala);
                            actualizarEstadoBotonesSalas();
                            manejarErrorSalaEnEdt(err, "Error al registrar sala");
                        });
            } catch (NumberFormatException ex) {
                mostrarAlertaCampo(txtMesas, "Indica el número de mesas como un entero válido.");
            } catch (ErrorAplicacionException ex) {
                manejarErrorSalaEnEdt(ex, "Error al registrar sala");
            }
        }
    }

    private void ejecutarModificarSala() {
        if (!txtNombreSala.getText().trim().isEmpty()) {
            try {
                Salas candidata = new Salas();
                candidata.setNombre(txtNombreSala.getText().trim());
                candidata.setId(Integer.parseInt(txtIdSala.getText().trim()));
                if (!txtMesas.getText().trim().isEmpty()) {
                    candidata.setMesas(Integer.parseInt(txtMesas.getText().trim()));
                }
                if (cbTipoSala != null) {
                    candidata.setTipo(String.valueOf(cbTipoSala.getSelectedItem()));
                }
                candidata.validarParaGuardar();
                establecerHabilitadoBotones(false, btnRegistrarSala, btnActualizarSala, btnEliminarSala);
                Servicio.ConcurrenciaServicio.ejecutarAsync(
                        () -> salasControlador.modificar(candidata),
                        ok -> {
                            establecerHabilitadoBotones(true, btnRegistrarSala, btnActualizarSala, btnEliminarSala);
                            actualizarEstadoBotonesSalas();
                            if (Boolean.TRUE.equals(ok)) {
                                LimpiarSala();
                                ListarSalas();
                                RefrescoVistas.notificar(RefrescoVistas.SALAS);
                                mostrarAvisoEnBanda("Sala modificada");
                            } else {
                                mostrarAvisoEnBanda("No se aplicaron cambios a la sala");
                            }
                        },
                        err -> {
                            establecerHabilitadoBotones(true, btnRegistrarSala, btnActualizarSala, btnEliminarSala);
                            actualizarEstadoBotonesSalas();
                            manejarErrorSalaEnEdt(err, "Error al actualizar sala");
                        });
            } catch (NumberFormatException ex) {
                mostrarAlertaCampo(txtMesas, "El número de mesas debe ser un entero válido.");
            } catch (ErrorAplicacionException ex) {
                manejarErrorSalaEnEdt(ex, "Error al actualizar sala");
            }
        } else {
            mostrarAlertaCampo(txtNombreSala, "El nombre de la sala es obligatorio.");
        }
    }

    private void manejarErrorSalaEnEdt(Throwable err, String titulo) {
        if (err instanceof Modelo.DataAccessException dataEx) {
            JOptionPane.showMessageDialog(this, dataEx.getMessage(), titulo, JOptionPane.ERROR_MESSAGE);
        } else if (err instanceof ErrorAplicacionException appEx) {
            String msg = appEx.getMessage() != null ? appEx.getMessage() : "Error de validación";
            String lower = msg.toLowerCase(java.util.Locale.ROOT);
            javax.swing.JComponent campo = lower.contains("nombre")
                    ? txtNombreSala
                    : (lower.contains("tipo") && cbTipoSala != null ? cbTipoSala : txtMesas);
            mostrarAlertaCampo(campo, msg);
        } else {
            JOptionPane.showMessageDialog(this, mensajeError(err), titulo, JOptionPane.ERROR_MESSAGE);
        }
    }

    private void btnRegistrarSalaActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnRegistrarSalaActionPerformed
        guardarOActualizarSala();
    }//GEN-LAST:event_btnRegistrarSalaActionPerformed

    private void btnActualizarSalaActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnActualizarSalaActionPerformed
        guardarOActualizarSala();
    }//NOI18N:event_btnActualizarSalaActionPerformed

    private void btnNuevoSalaActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnNuevoSalaActionPerformed
        if (!autorizar(PoliticaAcceso.Accion.GESTIONAR_SALAS)) return;
        // TODO add your handling code here:
        LimpiarSala();
    }//GEN-LAST:event_btnNuevoSalaActionPerformed

    private void btnEliminarSalaActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnEliminarSalaActionPerformed
        if (!autorizar(PoliticaAcceso.Accion.GESTIONAR_SALAS)) return;
        if (!"".equals(txtIdSala.getText())) {
            try {
                int id = Integer.parseInt(txtIdSala.getText().trim());
                int confirmacion = JOptionPane.showConfirmDialog(this,
                        "¿Eliminar la sala '" + txtNombreSala.getText().trim() + "'? Esta acción no se puede deshacer.",
                        "Confirmar eliminación", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
                if (confirmacion != JOptionPane.YES_OPTION) return;
                establecerHabilitadoBotones(false, btnRegistrarSala, btnActualizarSala, btnEliminarSala);
                Servicio.ConcurrenciaServicio.ejecutarAsync(
                        () -> salasControlador.eliminar(id),
                        ok -> {
                            establecerHabilitadoBotones(true, btnRegistrarSala, btnActualizarSala, btnEliminarSala);
                            actualizarEstadoBotonesSalas();
                            if (Boolean.TRUE.equals(ok)) {
                                LimpiarSala();
                                ListarSalas();
                                RefrescoVistas.notificar(RefrescoVistas.SALAS);
                                mostrarAvisoEnBanda("Sala eliminada");
                            } else {
                                mostrarAvisoEnBanda("No se eliminó la sala");
                            }
                        },
                        err -> {
                            establecerHabilitadoBotones(true, btnRegistrarSala, btnActualizarSala, btnEliminarSala);
                            actualizarEstadoBotonesSalas();
                            manejarErrorSalaEnEdt(err, "Error al eliminar sala");
                        });
            } catch (NumberFormatException ex) {
                JOptionPane.showMessageDialog(this, "Identificador de sala inválido.", "Error", JOptionPane.ERROR_MESSAGE);
            }
        } else {
            mostrarAvisoEnBanda("Seleccione una fila de la tabla");
        }
    }//GEN-LAST:event_btnEliminarSalaActionPerformed

    private void txtCorreoActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_txtCorreoActionPerformed
        // TODO add your handling code here:
    }//GEN-LAST:event_txtCorreoActionPerformed

    private void btnIniciarActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnIniciarActionPerformed
        if (!autorizar(PoliticaAcceso.Accion.GESTIONAR_USUARIOS)) return;
        char[] passChars = txtPass.getPassword();
        try {
            if (txtNombre.getText().trim().isEmpty() || txtCorreo.getText().trim().isEmpty() || passChars.length == 0 || LoginDao.esBlanco(passChars)) {
                if (txtNombre.getText().trim().isEmpty()) mostrarAlertaCampo(txtNombre, "El nombre es obligatorio.");
                else if (txtCorreo.getText().trim().isEmpty()) mostrarAlertaCampo(txtCorreo, "El correo es obligatorio.");
                else mostrarAlertaCampo(txtPass, "La contraseña es obligatoria.");
                return;
            }
            if (LoginDao.contarLongitudSinEspacios(passChars) < LoginDao.LONGITUD_MINIMA_CONTRASENA) {
                mostrarAlertaCampo(txtPass, "La contraseña debe tener al menos " + LoginDao.LONGITUD_MINIMA_CONTRASENA + " caracteres.");
                return;
            }
            Usuario lg = new Usuario();
            String correo;
            try {
                correo = LoginDao.normalizarCorreoRegistro(txtCorreo.getText());
            } catch (ErrorAplicacionException ex) {
                mostrarAlertaCampo(txtCorreo, ex.getMessage());
                return;
            }
            String pass = new String(passChars);
            String nom = txtNombre.getText();
            String rol = cbxRol.getSelectedItem().toString();
            lg.setNombre(nom);
            lg.setCorreo(correo);
            lg.setPassword(pass);
            lg.setRol(rol);
            try {
                boolean registrado;
                if (adaptadorOperacionHttp != null) {
                    adaptadorOperacionHttp.crearUsuario(nom, correo, pass, rol);
                    registrado = true;
                } else {
                    registrado = lgDao.Registrar(lg);
                }
                if (registrado) {
                    mostrarAvisoEnBanda("Usuario registrado");
                    ListarUsuarios();
                    RefrescoVistas.notificar(RefrescoVistas.USUARIOS);
                    txtPass.setText("");
                    txtNombre.setText("");
                    txtCorreo.setText("");
                } else {
                    JOptionPane.showMessageDialog(this, "No se pudo registrar el usuario.", "Error al registrar usuario", JOptionPane.ERROR_MESSAGE);
                }
            } catch (Modelo.DataAccessException ex) {
                JOptionPane.showMessageDialog(this, ex.getMessage(), "Error al registrar usuario", JOptionPane.ERROR_MESSAGE);
            } catch (ErrorAplicacionException ex) {
                String mensaje = ex.getMessage() != null ? ex.getMessage() : "No se pudo validar el usuario.";
                String lower = mensaje.toLowerCase(java.util.Locale.ROOT);
                if (lower.contains("nombre")) {
                    mostrarAlertaCampo(txtNombre, mensaje);
                } else if (lower.contains("contraseña") || lower.contains("clave")) {
                    mostrarAlertaCampo(txtPass, mensaje);
                } else {
                    mostrarAlertaCampo(txtCorreo, mensaje);
                }
            }
        } finally {
            java.util.Arrays.fill(passChars, '\0');
        }
    }//GEN-LAST:event_btnIniciarActionPerformed

    private void labelLogoMouseClicked(java.awt.event.MouseEvent evt) {//GEN-FIRST:event_labelLogoMouseClicked
                LimpiarTableMenu();
                jTabbedPane1.setSelectedIndex(0);
                RefrescoVistas.notificar(RefrescoVistas.PEDIDOS);
                RefrescoVistas.notificar(RefrescoVistas.DASHBOARD);
        panelSalas();
    }//GEN-LAST:event_labelLogoMouseClicked

    private void txtBuscarPlatoKeyReleased(java.awt.event.KeyEvent evt) {//GEN-FIRST:event_txtBuscarPlatoKeyReleased
        ListarPlatos(tblTemPlatos, txtBuscarPlato.getText());
        if (evt.getKeyCode() == java.awt.event.KeyEvent.VK_ENTER) {
            // A1: Enter agrega la fila SELECCIONADA (nunca se fuerza la primera).
            int fila = tblTemPlatos.getSelectedRow();
            if (fila >= 0 && fila < tblTemPlatos.getRowCount()) {
                btnAddPlato.doClick();
                // Animación visual rápida de feedback (Verde) en la tabla
                tblTemPlatos.setSelectionBackground(new java.awt.Color(144, 238, 144));
                javax.swing.Timer timerFeedback = new javax.swing.Timer(300, e -> {
                    tblTemPlatos.setSelectionBackground(javax.swing.UIManager.getColor("Table.selectionBackground"));
                });
                timerFeedback.setRepeats(false);
                timerFeedback.start();
            }
        }
    }//GEN-LAST:event_txtBuscarPlatoKeyReleased

    private void btnAddPlatoActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnAddPlatoActionPerformed
        if (tblTemPlatos.getSelectedRow() >= 0) {
            int filaSel = tblTemPlatos.getSelectedRow();
            int id = Integer.parseInt(Tables.valorModelo(tblTemPlatos, filaSel, 0).toString());
            String descripcion = Tables.valorModelo(tblTemPlatos, filaSel, 1).toString();
            Platos plato = platosPorId.get(id);
            BigDecimal precio = plato != null
                    ? ("VES".equalsIgnoreCase(plato.getMonedaBase()) && plato.getPrecioVes() != null
                            ? plato.getPrecioVes()
                            : (plato.getPrecioUsd() != null ? plato.getPrecioUsd() : plato.getPrecioDecimal()))
                    : importeMonetario(Tables.valorModelo(tblTemPlatos, filaSel, 2));
            agregarPlatoATableMenu(id, descripcion, plato, precio, true);
        } else {
            mostrarAvisoEnBanda("Seleccione un plato del menú");
        }
    }//GEN-LAST:event_btnAddPlatoActionPerformed

    /**
     * Flujo único para agregar un plato al carrito tradicional ({@code tableMenu}):
     * usado por Pedido Normal (Modo B), Atención Directa (Modo A), Clásico, Pedido Rápido
     * y Favoritos (F4). Si el plato tiene variantes/acompañamientos activos, abre
     * {@link DialogoSeleccionVariantes} y permite múltiples líneas del mismo plato
     * con distintas variantes.
     */
    private void agregarPlatoATableMenu(int id, String descripcion, Platos plato, BigDecimal precio, boolean enfocarCantidad) {
        if (plato != null && !plato.isPrecioClasificado()) {
            mostrarAvisoEnBanda("El producto '" + plato.getNombre() + "' no está clasificado con moneda/IVA.");
            JOptionPane.showMessageDialog(this,
                    "El producto '" + plato.getNombre() + "' no tiene moneda base ni condición de IVA clasificadas.\n"
                            + "Debe editarse y guardarse en el catálogo de platos antes de poder agregarse a pedidos.",
                    "Producto sin clasificar", JOptionPane.WARNING_MESSAGE);
            return;
        }
        DialogoSeleccionVariantes.Seleccion seleccion = DialogoSeleccionVariantes.seleccionar(
                this, id, plato, adaptadorVariantesHttp, this::mostrarAvisoEnBanda);
        if (seleccion == null) {
            return; // Usuario canceló la selección de variantes
        }
        String variantesIdsNuevas = seleccion.idsComoTexto();
        String variantesTextoNuevas = seleccion.textoResumen();

        if (precio == null) {
            precio = BigDecimal.ZERO;
        }
        asegurarColumnasTableMenu();
        item = item + 1;
        tmp = (DefaultTableModel) tableMenu.getModel();
        for (int i = 0; i < tableMenu.getRowCount(); i++) {
            String idFila = Tables.valorModelo(tableMenu, i, 0).toString();
            String nombreFila = Tables.valorModelo(tableMenu, i, 1).toString();
            boolean coincide = false;
            if (!idFila.isBlank() && idFila.matches("\\d+")) {
                coincide = Integer.parseInt(idFila) == id;
            }
            if (!coincide && nombreFila.equalsIgnoreCase(descripcion)) {
                coincide = true;
            }
            if (coincide && coincidenVariantesEnFilaTableMenu(i, variantesIdsNuevas, variantesTextoNuevas)) {
                int cantActual = Integer.parseInt(Tables.valorModelo(tableMenu, i, 2).toString());
                if (cantActual >= Modelo.DetallePedido.CANTIDAD_MAXIMA_POR_PLATO) {
                    tableMenu.setRowSelectionInterval(i, i);
                    mostrarAlertaCampo(txtCantidadManual, "La cantidad máxima por plato es "
                            + Modelo.DetallePedido.CANTIDAD_MAXIMA_POR_PLATO + ".");
                    return;
                }
                setCantidadPlatoPorFila(i, cantActual + 1);
                tableMenu.setRowSelectionInterval(i, i);
                tableMenu.scrollRectToVisible(tableMenu.getCellRect(i, 0, true));
                autoLimpiarFiltroPlatosTrasAgregar(id);
                if (enfocarCantidad && txtCantidadManual != null) {
                    txtCantidadManual.requestFocusInWindow();
                    txtCantidadManual.selectAll();
                }
                return;
            }
        }
        BigDecimal precio2Dec = precio.setScale(2, RoundingMode.HALF_UP);
        boolean aplicaIva = platoAplicaIvaMap.getOrDefault(id, plato == null || plato.isAplicaIva());
        boolean tieneColumnaIva = tmp.getColumnCount() >= 7;
        String mb = (plato != null && plato.getMonedaBase() != null) ? plato.getMonedaBase() : "USD";
        BigDecimal tasaActual = getTasaActual();
        Object[] O = new Object[Math.max(10, tmp.getColumnCount())];
        O[0] = id;
        O[1] = descripcion;
        O[2] = 1;
        O[3] = formatearMontoCelda(precio2Dec, mb, tasaActual);
        O[4] = formatearMontoCelda(precio2Dec, mb, tasaActual);
        O[5] = "";
        if (tieneColumnaIva) {
            O[6] = formatearEtiquetaIva(aplicaIva);
        }
        if (tmp.getColumnCount() > 7) {
            O[7] = plato != null ? plato.enviarCocinaEfectivo() : Boolean.TRUE;
        }
        if (tmp.getColumnCount() > 8) {
            O[8] = variantesIdsNuevas;
        }
        if (tmp.getColumnCount() > 9) {
            O[9] = variantesTextoNuevas;
        }
        tmp.addRow(O);
        tableMenu.setModel(tmp);
        ocultarColumnasTecnicasTableMenu();
        instalarRendererVariantesTableMenu();
        TotalPagar(tableMenu, totalMenu);
        actualizarEstadoBotonesCarrito();
        autoLimpiarFiltroPlatosTrasAgregar(id);
        int nuevaFila = tmp.getRowCount() - 1;
        if (nuevaFila >= 0) {
            tableMenu.setRowSelectionInterval(nuevaFila, nuevaFila);
            tableMenu.scrollRectToVisible(tableMenu.getCellRect(nuevaFila, 0, true));
            actualizarEstadoBotonesCarrito();
            if (enfocarCantidad && txtCantidadManual != null) {
                txtCantidadManual.requestFocusInWindow();
                txtCantidadManual.selectAll();
            }
        }
    }

    private boolean coincidenVariantesEnFilaTableMenu(int filaVista, String idsNuevos, String textoNuevo) {
        String idsFila = tableMenu.getModel().getColumnCount() > 8
                ? java.util.Objects.toString(Tables.valorModelo(tableMenu, filaVista, 8), "").trim()
                : "";
        String textoFila = tableMenu.getModel().getColumnCount() > 9
                ? java.util.Objects.toString(Tables.valorModelo(tableMenu, filaVista, 9), "").trim()
                : "";
        String idsNorm = idsNuevos == null ? "" : idsNuevos.trim();
        String textoNorm = textoNuevo == null ? "" : textoNuevo.trim();
        if (!idsFila.isEmpty() || !idsNorm.isEmpty()) {
            return idsFila.equals(idsNorm) && textoFila.equalsIgnoreCase(textoNorm);
        }
        return textoFila.equalsIgnoreCase(textoNorm);
    }

    private void asegurarColumnasTableMenu() {
        if (tableMenu != null && tableMenu.getModel() instanceof DefaultTableModel modelMenu) {
            if (modelMenu.getColumnCount() == 6) {
                modelMenu.addColumn("IVA");
            }
            if (modelMenu.getColumnCount() == 7) {
                modelMenu.addColumn("CocinaOculta");
            }
            if (modelMenu.getColumnCount() == 8) {
                modelMenu.addColumn("VariantesIds");
            }
            if (modelMenu.getColumnCount() == 9) {
                modelMenu.addColumn("VariantesTexto");
            }
            ocultarColumnasTecnicasTableMenu();
            instalarRendererVariantesTableMenu();
        }
    }

    private void ocultarColumnasTecnicasTableMenu() {
        if (tableMenu == null) {
            return;
        }
        Tables.ocultarColumnaModelo(tableMenu, 0);
        if (tableMenu.getModel().getColumnCount() > 7) {
            Tables.ocultarColumnaModelo(tableMenu, 7);
        }
        if (tableMenu.getModel().getColumnCount() > 8) {
            Tables.ocultarColumnaModelo(tableMenu, 8);
        }
        if (tableMenu.getModel().getColumnCount() > 9) {
            Tables.ocultarColumnaModelo(tableMenu, 9);
        }
    }

    private void instalarRendererVariantesTableMenu() {
        if (tableMenu == null) {
            return;
        }
        int colVistaPlato = tableMenu.convertColumnIndexToView(1);
        if (colVistaPlato >= 0) {
            tableMenu.getColumnModel().getColumn(colVistaPlato).setCellRenderer(
                    DialogoSeleccionVariantes.crearRendererColumnaPlato(filaModelo -> {
                        if (tableMenu.getModel().getColumnCount() <= 9
                                || filaModelo < 0 || filaModelo >= tableMenu.getModel().getRowCount()) {
                            return "";
                        }
                        Object val = tableMenu.getModel().getValueAt(filaModelo, 9);
                        return val != null ? val.toString() : "";
                    }));
        }
    }

    /**
     * Filtro rápido: tras agregar un plato, limpia el filtro y muestra la lista
     * completa dejando seleccionado y visible el plato elegido.
     */
    private void autoLimpiarFiltroPlatosTrasAgregar(int idPlato) {
        if (chkFiltroRapido != null && chkFiltroRapido.isSelected()
                && txtBuscarPlato != null && !txtBuscarPlato.getText().trim().isEmpty()) {
            desplazarAPlatoIdToma = idPlato;
            txtBuscarPlato.setText("");
            ListarPlatos(tblTemPlatos, "");
        }
    }

    private void btnGenerarPedidoActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnGenerarPedidoActionPerformed
        if (tableMenu.getRowCount() > 0) {
            // Envio directo: sin confirmacion y sin mostrar numero de pedido.
            boolean eraEdicion = idPedidoEdicion > 0;
            boolean esPedidoRapido = modoPedidoRapido;
            String numMesa = esPedidoRapido ? "" : (txtTempNumMesa != null ? txtTempNumMesa.getText().trim() : "");
            String idSalaStr = esPedidoRapido ? "" : (txtTempIdSala != null ? txtTempIdSala.getText().trim() : "");

            if (!eraEdicion && !esPedidoRapido && !numMesa.isEmpty() && !idSalaStr.isEmpty()) {
                try {
                    int numMesaInt = Integer.parseInt(numMesa);
                    int idSalaInt = Integer.parseInt(idSalaStr);
                    if (numMesaInt > 0 && idSalaInt > 0) {
                        int pedidoActivo = pedidosControlador.buscarPedidoPendiente(numMesaInt, idSalaInt);
                        if (pedidoActivo > 0) {
                            javax.swing.JOptionPane.showMessageDialog(this,
                                    "La mesa " + numMesa + " ya posee una comanda activa (#" + pedidoActivo + ").\n"
                                    + "Debes pulsar 'Agregar Productos' para complementarla o finalizarla antes de abrir otra.",
                                    "Mesa Ocupada", javax.swing.JOptionPane.WARNING_MESSAGE);
                            return;
                        }
                    }
                } catch (NumberFormatException ignored) {
                }
            }

            try {
                boolean emitirComanda = debeEmitirComandaCocina();
                Modelo.ResultadoPedidoComanda resultado;
                if (eraEdicion) {
                    resultado = actualizarPedidoEnEdicion(emitirComanda);
                    if (resultado == null) return;
                    if (!resultado.guardado()) return;
                    idPedidoEdicion = -1;
                    idSalaEdicion = -1;
                    numMesaEdicion = -1;
                    idMesoneroEdicionOriginal = null;
                    nombreMesoneroEdicionOriginal = null;
                    quitarMesoneroEdicion = false;
                    btnGenerarPedido.setText("Realizar Pedido");
                    AjusteTextoUi.ajustarBotonAlTexto(btnGenerarPedido, ANCHO_BOTON_ESTANDAR, ALTO_BOTON_ESTANDAR);
                } else {
                    resultado = registrarPedidoCompleto(emitirComanda);
                }
                int idPedidoRegistrado = resultado.idPedido();
                if (idPedidoRegistrado > 0) {
                    imprimirComandaCocina(resultado.marcha());
                }
                LimpiarTableMenu();
                RefrescoVistas.notificar(RefrescoVistas.PEDIDOS);
                RefrescoVistas.notificar(RefrescoVistas.HISTORIAL);
                RefrescoVistas.notificar(RefrescoVistas.DASHBOARD);
                if (esPedidoRapido && idPedidoRegistrado > 0
                        && politicaAcceso.permite(PoliticaAcceso.Accion.CONSULTAR_PEDIDOS_PENDIENTES)) {
                    modoPedidoRapido = false;
                    cargarPedidoEnPantalla(idPedidoRegistrado, true);
                    mostrarAvisoEnBanda("Pedido rápido listo para cobrar");
                } else if (esPedidoRapido && idPedidoRegistrado > 0) {
                    modoPedidoRapido = false;
                    jTabbedPane1.setSelectedIndex(0);
                    mostrarAvisoEnBanda(resultado.marcha() == null
                            ? "Pedido rápido guardado; comanda no emitida"
                            : "Pedido rápido enviado a cocina");
                } else {
                    modoPedidoRapido = false;
                    if (idSalaActualMesas > 0 && cantMesasActual > 0) {
                        panelMesas(idSalaActualMesas, nombreSalaActualMesas, cantMesasActual);
                        int idxMesas = jTabbedPane1.indexOfTab("Mesas");
                        if (idxMesas != -1) jTabbedPane1.setSelectedIndex(idxMesas);
                        else jTabbedPane1.setSelectedIndex(0);
                    } else {
                        jTabbedPane1.setSelectedIndex(0);
                    }
                    String estadoComanda = resultado.marcha() == null
                            ? (eraEdicion ? "Pedido actualizado; sin salida nueva para cocina" : "Pedido guardado; comanda no emitida")
                            : (eraEdicion ? "Comanda parcial enviada a cocina" : "Pedido enviado a cocina");
                    mostrarAvisoEnBanda(numMesa.isEmpty() ? estadoComanda : estadoComanda + " — Mesa " + numMesa);
                }
            } catch (Modelo.PedidoPendienteExistenteException ex) {
                JOptionPane.showMessageDialog(this,
                        "Otra sesión ya registró un pedido para esta mesa. Vuelve a seleccionar la sala para actualizar su estado.",
                        "Mesa ocupada", JOptionPane.WARNING_MESSAGE);
            } catch (Modelo.DataAccessException ex) {
                JOptionPane.showMessageDialog(this,
                        ex.getMessage() + " El carrito se conservó; verifica el historial antes de reintentar.",
                        "Error al guardar pedido", JOptionPane.ERROR_MESSAGE);
            } catch (ErrorAplicacionException ex) {
                JOptionPane.showMessageDialog(this, ex.getMessage(),
                        "No se pudo registrar el pedido", JOptionPane.ERROR_MESSAGE);
            }
        } else {
            mostrarAvisoEnBanda("El carrito está vacío: agrega platos antes de enviar");
        }
    }//GEN-LAST:event_btnGenerarPedidoActionPerformed

    private void btnEliminarTempPlatoActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnEliminarTempPlatoActionPerformed
        if (tableMenu.getSelectedRow() < 0) {
            mostrarAvisoEnBanda("Selecciona un producto del pedido");
            return;
        }
        modelo = (DefaultTableModel) tableMenu.getModel();
        int fila = tableMenu.getSelectedRow();
        modelo.removeRow(fila);
        int totalFilas = tableMenu.getRowCount();
        if (totalFilas > 0) {
            int nuevaFila = Math.min(fila, totalFilas - 1);
            tableMenu.setRowSelectionInterval(nuevaFila, nuevaFila);
        } else {
            tableMenu.clearSelection();
        }
        TotalPagar(tableMenu, totalMenu);
        actualizarEstadoBotonesCarrito();
    }//GEN-LAST:event_btnEliminarTempPlatoActionPerformed

    private void aplicarCantidadManual(String qtyText, int fila) {
        if (fila == -1) return;
        try {
            int nuevaCant = Integer.parseInt(qtyText.trim());
            if (nuevaCant < 1 || nuevaCant > Modelo.DetallePedido.CANTIDAD_MAXIMA_POR_PLATO) {
                javax.swing.table.DefaultTableModel tmp = (javax.swing.table.DefaultTableModel) tableMenu.getModel();
                if (fila >= 0 && fila < tmp.getRowCount()) {
                    Object valOld = tmp.getValueAt(fila, 2);
                    if (txtCantidadManual != null && valOld != null) {
                        isUpdatingUI = true;
                        txtCantidadManual.setText(valOld.toString());
                        isUpdatingUI = false;
                    }
                }
                actualizarEstadoBotonesCarrito();
                mostrarAlertaCampo(txtCantidadManual, "La cantidad debe estar entre 1 y "
                        + Modelo.DetallePedido.CANTIDAD_MAXIMA_POR_PLATO + ".");
                return;
            }
            setCantidadPlatoPorFila(fila, nuevaCant);
        } catch (NumberFormatException e) {
            // Revertir en UI al valor numérico válido previo de la fila
            javax.swing.table.DefaultTableModel tmp = (javax.swing.table.DefaultTableModel) tableMenu.getModel();
            if (fila >= 0 && fila < tmp.getRowCount()) {
                Object valOld = tmp.getValueAt(fila, 2);
                if (txtCantidadManual != null && valOld != null) {
                    isUpdatingUI = true;
                    txtCantidadManual.setText(valOld.toString());
                    isUpdatingUI = false;
                }
            }
            actualizarEstadoBotonesCarrito();
        }
    }

    private void setCantidadPlatoPorFila(int fila, int nuevaCant) {
        if (nuevaCant < 1 || nuevaCant > Modelo.DetallePedido.CANTIDAD_MAXIMA_POR_PLATO) {
            mostrarAlertaCampo(txtCantidadManual, "La cantidad debe estar entre 1 y "
                    + Modelo.DetallePedido.CANTIDAD_MAXIMA_POR_PLATO + ".");
            return;
        }
        javax.swing.table.DefaultTableModel tmp = (javax.swing.table.DefaultTableModel) tableMenu.getModel();
        if (fila >= 0 && fila < tmp.getRowCount()) {
            java.math.BigDecimal precio = importeMonetario(tmp.getValueAt(fila, 3));
            String monedaFila = monedaFilaEnCarrito(tableMenu, fila);
            BigDecimal nuevoSub = precio.multiply(new java.math.BigDecimal(nuevaCant)).setScale(2, RoundingMode.HALF_UP);
            tmp.setValueAt(nuevaCant, fila, 2);
            tmp.setValueAt(formatearMontoCelda(nuevoSub, monedaFila, getTasaActual()), fila, 4);
            TotalPagar(tableMenu, totalMenu);
            // Solo sincronizar selección si la fila era la seleccionada o no había selección,
            // evitando secuestrar la selección cuando el usuario hizo clic sobre otra fila de la tabla.
            if (tableMenu.getSelectedRow() == -1 || tableMenu.getSelectedRow() == fila) {
                tableMenu.setRowSelectionInterval(fila, fila);
            }
            if (tableMenu.getSelectedRow() == fila) {
                isUpdatingUI = true;
                if(txtCantidadManual != null) txtCantidadManual.setText(String.valueOf(nuevaCant));
                isUpdatingUI = false;
            }
        }
    }

    private void setCantidadPlatoSeleccionadoById(int platoId, int nuevaCant) {
        javax.swing.table.DefaultTableModel tmp = (javax.swing.table.DefaultTableModel) tableMenu.getModel();
        for (int i = 0; i < tmp.getRowCount(); i++) {
            Object idObj = tmp.getValueAt(i, 0);
            if (idObj != null && !idObj.toString().isEmpty()) {
                try {
                    if (Integer.parseInt(idObj.toString()) == platoId) {
                        setCantidadPlatoPorFila(i, nuevaCant);
                        break;
                    }
                } catch (NumberFormatException ignored) {}
            }
        }
    }


    public void aumentarCantidadSeleccionada() {
        int fila = tableMenu.getSelectedRow();
        if (fila < 0) {
            mostrarAvisoEnBanda("Selecciona un producto del pedido");
            return;
        }
        try {
            int cantActual = Integer.parseInt(Tables.valorModelo(tableMenu, fila, 2).toString().trim());
            if (cantActual < 0) {
                cantActual = 0;
            }
            if (cantActual >= Modelo.DetallePedido.CANTIDAD_MAXIMA_POR_PLATO) {
                mostrarAlertaCampo(txtCantidadManual, "La cantidad máxima por plato es "
                        + Modelo.DetallePedido.CANTIDAD_MAXIMA_POR_PLATO + ".");
                return;
            }
            int nuevaCantidad = Math.addExact(cantActual, 1);
            BigDecimal precioUnitario = importeMonetario(Tables.valorModelo(tableMenu, fila, 3));
            String monedaFila = monedaFilaEnCarrito(tableMenu, fila);
            BigDecimal nuevoSub = precioUnitario.multiply(BigDecimal.valueOf(nuevaCantidad))
                    .setScale(2, RoundingMode.HALF_UP);

            tmp = (DefaultTableModel) tableMenu.getModel();
            tmp.setValueAt(nuevaCantidad, fila, 2);
            tmp.setValueAt(formatearMontoCelda(nuevoSub, monedaFila, getTasaActual()), fila, 4);
            TotalPagar(tableMenu, totalMenu);
            tableMenu.setRowSelectionInterval(fila, fila);
            actualizarEstadoBotonesCarrito();
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "No se pudo actualizar la cantidad: " + ex.getMessage(),
                    "Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    public void disminuirCantidadSeleccionada() {
        int fila = tableMenu.getSelectedRow();
        if (fila < 0) {
            mostrarAvisoEnBanda("Selecciona un producto del pedido");
            return;
        }
        try {
            int cantActual = Integer.parseInt(Tables.valorModelo(tableMenu, fila, 2).toString().trim());
            tmp = (DefaultTableModel) tableMenu.getModel();
            if (cantActual > 1) {
                int nuevaCantidad = cantActual - 1;
                BigDecimal precioUnitario = importeMonetario(Tables.valorModelo(tableMenu, fila, 3));
                String monedaFila = monedaFilaEnCarrito(tableMenu, fila);
                BigDecimal nuevoSub = precioUnitario.multiply(BigDecimal.valueOf(nuevaCantidad))
                        .setScale(2, RoundingMode.HALF_UP);
                tmp.setValueAt(nuevaCantidad, fila, 2);
                tmp.setValueAt(formatearMontoCelda(nuevoSub, monedaFila, getTasaActual()), fila, 4);
                tableMenu.setRowSelectionInterval(fila, fila);
            } else {
                tmp.removeRow(fila);
                int totalFilas = tableMenu.getRowCount();
                if (totalFilas > 0) {
                    int nuevaFila = Math.min(fila, totalFilas - 1);
                    tableMenu.setRowSelectionInterval(nuevaFila, nuevaFila);
                } else {
                    tableMenu.clearSelection();
                }
            }
            TotalPagar(tableMenu, totalMenu);
            actualizarEstadoBotonesCarrito();
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "No se pudo actualizar la cantidad: " + ex.getMessage(),
                    "Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    public void actualizarEstadoBotonesCarrito() {
        boolean haySeleccion = tableMenu != null && tableMenu.getSelectedRow() >= 0;
        if (btnMasCantidad != null) btnMasCantidad.setEnabled(haySeleccion);
        if (btnMenosCantidad != null) btnMenosCantidad.setEnabled(haySeleccion);
        if (btnEliminarTempPlato != null) btnEliminarTempPlato.setEnabled(haySeleccion);
        if (txtCantidadManual != null) {
            txtCantidadManual.setEnabled(haySeleccion);
            if (haySeleccion && !isUpdatingUI) {
                if (!txtCantidadManual.hasFocus()) {
                    isUpdatingUI = true;
                    Object val = Tables.valorModelo(tableMenu, tableMenu.getSelectedRow(), 2);
                    txtCantidadManual.setText(val != null ? val.toString() : "1");
                    isUpdatingUI = false;
                }
            } else if (!haySeleccion) {
                txtCantidadManual.setText("");
            }
        }
    }

    public javax.swing.JButton getBtnMasCantidad() {
        return btnMasCantidad;
    }

    public javax.swing.JButton getBtnMenosCantidad() {
        return btnMenosCantidad;
    }

    private void jButton2ActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_jButton2ActionPerformed
        if (tableMenu.getSelectedRow() < 0) {
            mostrarAvisoEnBanda("Seleccione una fila del carrito");
        } else {
            int id = Integer.parseInt(Tables.valorModelo(tableMenu, tableMenu.getSelectedRow(), 0).toString());
            for (int i = 0; i < tableMenu.getRowCount(); i++) {
                if (Tables.valorModelo(tableMenu, i, 0).equals(id)) {
                    tmp.setValueAt(txtComentario.getText(), i, 5);
                    txtComentario.setText("");
                    tableMenu.clearSelection();
                    return;
                }
            }
        }
    }//GEN-LAST:event_jButton2ActionPerformed

    private void btnFinalizarActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnFinalizarActionPerformed
        if (!autorizar(PoliticaAcceso.Accion.COBRAR_PEDIDOS)) return;
        if (txtIdPedido.getText().trim().isEmpty()) {
            mostrarAvisoEnBanda("Selecciona un pedido antes de finalizarlo");
            return;
        }
        try {
            int idPedido = Integer.parseInt(txtIdPedido.getText().trim());
            // Único camino de cobro: el modal fiscal (el alta inline por JDBC
            // legado no funciona en modo remoto y descartaba los pagos).
            // La vuelta a Inicio la hace el modal al cobrar con exito (regla unica).
            abrirModalCobroPedido(idPedido, () -> { });
        } catch (NumberFormatException ignored) {
            mostrarAvisoEnBanda("Selecciona un pedido antes de finalizarlo");
        }
    }//GEN-LAST:event_btnFinalizarActionPerformed

    
    
    
    private void actualizarResumenPagosFac() {
        if (lblResumenPagosFac == null || modeloPagosFac == null) return;
        if (tasaPagoFac == null || tasaPagoFac.signum() <= 0 || totalPagoBsFac == null) {
            lblResumenPagosFac.setText("Tasa del pedido no disponible en BD; el cobro está bloqueado.");
            return;
        }
        BigDecimal asignadoBs = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        for (int fila = 0; fila < modeloPagosFac.getRowCount(); fila++) {
            try {
                String metodo = String.valueOf(modeloPagosFac.getValueAt(fila, 0));
                String moneda = String.valueOf(modeloPagosFac.getValueAt(fila, 1));
                String texto = String.valueOf(modeloPagosFac.getValueAt(fila, 2)).trim().replace(',', '.');
                BigDecimal monto = new BigDecimal(texto);
                asignadoBs = asignadoBs.add(new Modelo.PagoPedido(metodo, moneda, monto).equivalenteBs(tasaPagoFac));
            } catch (RuntimeException ignorado) {
                // La fila incompleta se señala al intentar finalizar; el resumen no interrumpe la edición.
            }
        }
        asignadoBs = asignadoBs.setScale(2, RoundingMode.HALF_UP);
        BigDecimal saldoBs = totalPagoBsFac.subtract(asignadoBs).setScale(2, RoundingMode.HALF_UP);
        BigDecimal saldoUsd = saldoBs.abs().divide(tasaPagoFac, 2, RoundingMode.HALF_UP);
        String estado = saldoBs.signum() > 0 ? "Saldo" : saldoBs.signum() < 0 ? "Exceso" : "Saldo";
        lblResumenPagosFac.setText("Tasa Bs. " + tasaPagoFac.stripTrailingZeros().toPlainString()
                + "/USD | Pagado Bs. " + asignadoBs.toPlainString() + " | " + estado + " Bs. "
                + saldoBs.abs().toPlainString() + " (USD " + saldoUsd.toPlainString() + ")");
    }

    private List<Modelo.PagoPedido> leerPagosInline() {
        if (tablaPagosFac.isEditing() && !tablaPagosFac.getCellEditor().stopCellEditing()) return null;
        if (tasaPagoFac == null || tasaPagoFac.signum() <= 0 || totalPagoBsFac == null) {
            lblAlertaPagosFac.setText("No se puede cobrar: falta una tasa válida guardada en el pedido.");
            lblResumenPagosFac.setForeground(COLOR_PELIGRO);
            return null;
        }
        List<Modelo.PagoPedido> pagos = new ArrayList<>();
        BigDecimal sumaBs = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        for (int fila = 0; fila < modeloPagosFac.getRowCount(); fila++) {
            try {
                String metodo = String.valueOf(modeloPagosFac.getValueAt(fila, 0));
                String moneda = String.valueOf(modeloPagosFac.getValueAt(fila, 1));
                String texto = String.valueOf(modeloPagosFac.getValueAt(fila, 2)).trim().replace(',', '.');
                if (texto.isEmpty()) throw new IllegalArgumentException("Ingrese el monto.");
                BigDecimal monto = new BigDecimal(texto);
                Modelo.PagoPedido pago = new Modelo.PagoPedido(metodo, moneda, monto);
                pagos.add(pago);
                sumaBs = sumaBs.add(pago.equivalenteBs(tasaPagoFac));
            } catch (RuntimeException ex) {
                lblAlertaPagosFac.setText("Revise método, moneda y monto de la fila " + (fila + 1) + ".");
                lblResumenPagosFac.setForeground(COLOR_TEXTO_INPUT);
                tablaPagosFac.changeSelection(fila, 2, false, false);
                tablaPagosFac.requestFocusInWindow();
                return null;
            }
        }
        sumaBs = sumaBs.setScale(2, RoundingMode.HALF_UP);
        BigDecimal targetBs = totalPagoBsFac.setScale(2, RoundingMode.HALF_UP);
        BigDecimal ajusteCambioBs = targetBs.subtract(sumaBs);
        boolean tieneUsd = pagos.stream().anyMatch(p -> "USD".equalsIgnoreCase(p.moneda()));
        boolean descuadrado;
        if (ajusteCambioBs.signum() == 0) {
            descuadrado = false;
        } else if (!tieneUsd) {
            descuadrado = true;
        } else {
            BigDecimal maxTolBs = new BigDecimal("0.005").multiply(tasaPagoFac).setScale(2, RoundingMode.HALF_UP);
            if (maxTolBs.compareTo(new BigDecimal("0.05")) < 0) {
                maxTolBs = new BigDecimal("0.05");
            }
            descuadrado = ajusteCambioBs.abs().compareTo(maxTolBs) > 0;
        }
        if (descuadrado) {
            int comparacion = sumaBs.compareTo(targetBs);
            BigDecimal diferencia = ajusteCambioBs.abs().setScale(2, RoundingMode.HALF_UP);
            BigDecimal diferenciaUsd = diferencia.divide(tasaPagoFac, 2, RoundingMode.HALF_UP);
            lblAlertaPagosFac.setText((comparacion < 0 ? "Falta " : "Excede ") + "Bs. "
                    + diferencia.toPlainString() + " (USD " + diferenciaUsd.toPlainString() + "). Ajuste los pagos al total.");
            lblResumenPagosFac.setForeground(COLOR_PELIGRO);
            return null;
        }
        lblAlertaPagosFac.setText(" ");
        lblResumenPagosFac.setForeground(COLOR_TEXTO_INPUT);
        return List.copyOf(pagos);
    }

    private void volverAInicioSeleccionSala() {
        if (txtClienteNombreFac != null) txtClienteNombreFac.setText("");
        if (txtClienteDocFac != null) txtClienteDocFac.setText("");
        LimpiarTableMenu();
        // Respetar el modo de atención del selector (A/B/C/Clásico) en vez de ir fijo a "Mesas".
        abrirAtencionDirectaSegunModo();
    }

    private void mostrarResumenCobroExitoso(int idPedido, String mesaInfo, String totalInfo, List<Modelo.PagoPedido> pagos) {
        if (java.awt.GraphicsEnvironment.isHeadless() || Boolean.getBoolean("test.headless") || Boolean.getBoolean("modo.automatizado")) {
            return;
        }
        StringBuilder sb = new StringBuilder();
        sb.append("<html><div style='width:320px;font-family:Segoe UI;'>");
        sb.append("<h3 style='color:#007ACC;margin-bottom:8px;'>Cobro Procesado con Éxito</h3>");
        sb.append("<p><b>Factura/Pedido:</b> #").append(idPedido).append("</p>");
        if (mesaInfo != null && !mesaInfo.trim().isEmpty()) {
            sb.append("<p><b>Mesa:</b> ").append(mesaInfo.trim()).append("</p>");
        } else {
            sb.append("<p><b>Tipo:</b> Pedido Rápido / Para llevar</p>");
        }
        sb.append("<p><b>Total Facturado:</b> ").append(totalInfo).append("</p>");
        sb.append("<hr style='border:0;border-top:1px solid #ccc;margin:8px 0;'>");
        sb.append("<p><b>Métodos de Pago Procesados:</b></p><ul style='margin-top:4px;padding-left:18px;'>");
        if (pagos != null && !pagos.isEmpty()) {
            for (Modelo.PagoPedido p : pagos) {
                String sim = "VES".equalsIgnoreCase(p.moneda()) ? "Bs. " : "$ ";
                sb.append("<li><b>").append(p.metodo()).append(":</b> ").append(sim)
                        .append(String.format(java.util.Locale.US, "%.2f", p.monto())).append("</li>");
            }
        } else {
            sb.append("<li>Pago registrado</li>");
        }
        sb.append("</ul>");
        sb.append("</div></html>");

        JOptionPane.showMessageDialog(this, sb.toString(), "Factura #" + idPedido + " Finalizada", JOptionPane.INFORMATION_MESSAGE);
    }

    private String mensajeError(Throwable error) {
        if (error == null) return "Error desconocido";
        Throwable causa = error;
        while (causa.getCause() != null && causa.getCause() != causa) {
            causa = causa.getCause();
        }
        String principal = error.getMessage() != null ? error.getMessage() : error.getClass().getSimpleName();
        String detalle = causa.getMessage();
        if (detalle != null && !detalle.equals(principal)) {
            return principal + " (" + detalle + ")";
        }
        return principal;
    }

    private void btnPlatosActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnPlatosActionPerformed
        if (!autorizar(PoliticaAcceso.Accion.GESTIONAR_PLATOS)) return;
        if (jTabbedPane1.getSelectedIndex() == 8) {
            javax.swing.SwingUtilities.invokeLater(() -> refrescarVistaVisible(8, jTabbedPane1.getTitleAt(8)));
        } else {
            jTabbedPane1.setSelectedIndex(8);
        }
    }//GEN-LAST:event_btnPlatosActionPerformed

    private void txtPrecioPlatoKeyTyped(java.awt.event.KeyEvent evt) {//GEN-FIRST:event_txtPrecioPlatoKeyTyped
        // TODO add your handling code here:
        event.numberDecimalKeyPress(evt, txtPrecioPlato);
    }//GEN-LAST:event_txtPrecioPlatoKeyTyped

    public void guardarOActualizarPlato() {
        if (!autorizar(PoliticaAcceso.Accion.GESTIONAR_PLATOS)) return;
        String idTxt = txtIdPlato != null ? txtIdPlato.getText().trim() : "";
        if (idTxt.isEmpty()) {
            ejecutarRegistrarPlato();
        } else {
            ejecutarModificarPlato();
        }
    }

    private record FichaCategoriaSnapshot(boolean tieneCategoria, int idCategoria, boolean tieneFavorito, boolean favorito) {
    }

    private FichaCategoriaSnapshot capturarFichaCategoriaEnEdt() {
        boolean tieneCat = cbCategoriaFicha != null;
        int idCat = 0;
        if (tieneCat && cbCategoriaFicha.getSelectedItem() instanceof Modelo.Categoria c) {
            idCat = c.getId();
        }
        boolean tieneFav = chkFavoritoFicha != null;
        boolean fav = tieneFav && chkFavoritoFicha.isSelected();
        return new FichaCategoriaSnapshot(tieneCat, idCat, tieneFav, fav);
    }

    private String aplicarCategoriaFichaFueraEdt(String nombrePlato, FichaCategoriaSnapshot snap) {
        if (nombrePlato == null || nombrePlato.isBlank() || snap == null) {
            return null;
        }
        String nombreLimpio = nombrePlato.trim();
        String aviso = null;
        if (snap.tieneCategoria()) {
            try {
                categoriaControlador().asignarPlato(nombreLimpio, snap.idCategoria());
            } catch (Exception ex) {
                aviso = "Plato guardado, pero la categoría no se aplicó: " + mensajeError(ex);
            }
        }
        if (snap.tieneFavorito()) {
            try {
                favoritoControlador().marcar(nombreLimpio, snap.favorito());
            } catch (Exception ex) {
                aviso = "Plato guardado, pero el estado favorito no se aplicó: " + mensajeError(ex);
            }
        }
        return aviso;
    }

    private void ejecutarRegistrarPlato() {
        if (txtNombrePlato.getText().trim().isEmpty()) {
            mostrarAlertaCampo(txtNombrePlato, "El nombre del plato es obligatorio.");
            return;
        }
        if (txtPrecioPlato.getText().trim().isEmpty()) {
            mostrarAlertaCampo(txtPrecioPlato, "El precio del plato es obligatorio.");
            return;
        }
        try {
            Platos candidato = new Platos();
            candidato.setNombre(txtNombrePlato.getText().trim());
            candidato.setPrecioDecimal(importeMonetario(txtPrecioPlato.getText().trim()));
            candidato.setFecha(fechaActual());
            String moneda = cbMonedaBasePlato != null ? String.valueOf(cbMonedaBasePlato.getSelectedItem()) : "USD";
            candidato.setMonedaBase(moneda);
            boolean aplicaIva = chkAplicaIvaPlato == null || chkAplicaIvaPlato.isSelected();
            candidato.setAplicaIva(aplicaIva);
            candidato.setPrecioIncluyeIva(aplicaIva && chkPrecioIncluyeIvaPlato != null && chkPrecioIncluyeIvaPlato.isSelected());
            candidato.setOculto(chkOcultoFicha != null && chkOcultoFicha.isSelected());
            aplicarCamposInventarioEnPlato(candidato);
            candidato.setEnviarCocina(destinoCocinaSeleccionadoEnFicha());
            candidato.setCategoriaVaACocina(vaACocinaDeLaCategoriaFicha());
            BigDecimal tasa = getTasaActual();
            FichaCategoriaSnapshot fichaCat = capturarFichaCategoriaEnEdt();

            establecerHabilitadoBotones(false, btnGuardarPlato, btnEditarPlato, btnEliminarPlato);
            Servicio.ConcurrenciaServicio.ejecutarAsync(
                    () -> {
                        boolean ok = platosControlador.registrar(candidato, tasa);
                        String avisoFicha = ok ? aplicarCategoriaFichaFueraEdt(candidato.getNombre(), fichaCat) : null;
                        return new Object[]{ok, avisoFicha};
                    },
                    res -> {
                        establecerHabilitadoBotones(true, btnGuardarPlato, btnEditarPlato, btnEliminarPlato);
                        actualizarEstadoBotonesPlatos();
                        boolean ok = Boolean.TRUE.equals(res[0]);
                        String avisoFicha = (String) res[1];
                        if (ok) {
                            if (fichaCat != null && fichaCat.favorito()) {
                                desplazarAlInicioAdminPlatos = true;
                            }
                            ListarPlatos(TablePlatos, "");
                            LimpiarPlatos();
                            RefrescoVistas.notificar(RefrescoVistas.PLATOS);
                            mostrarAvisoEnBanda(avisoFicha != null ? avisoFicha : "Plato registrado");
                        } else {
                            mostrarAvisoEnBanda("No se registró el plato");
                        }
                    },
                    ex -> {
                        establecerHabilitadoBotones(true, btnGuardarPlato, btnEditarPlato, btnEliminarPlato);
                        actualizarEstadoBotonesPlatos();
                        manejarErrorPlatoEnEdt(ex, "Error al registrar plato");
                    });
        } catch (ErrorAplicacionException ex) {
            manejarErrorPlatoEnEdt(ex, "Error al registrar plato");
        }
    }

    private void ejecutarModificarPlato() {
        if (txtNombrePlato.getText().trim().isEmpty()) {
            mostrarAlertaCampo(txtNombrePlato, "El nombre del plato es obligatorio.");
            return;
        }
        if (txtPrecioPlato.getText().trim().isEmpty()) {
            mostrarAlertaCampo(txtPrecioPlato, "El precio del plato es obligatorio.");
            return;
        }
        try {
            Platos candidato = new Platos();
            candidato.setNombre(txtNombrePlato.getText().trim());
            candidato.setPrecioDecimal(importeMonetario(txtPrecioPlato.getText().trim()));
            candidato.setId(Integer.parseInt(txtIdPlato.getText().trim()));
            candidato.setFecha(fechaActual());
            String moneda = cbMonedaBasePlato != null ? String.valueOf(cbMonedaBasePlato.getSelectedItem()) : "USD";
            candidato.setMonedaBase(moneda);
            boolean aplicaIva = chkAplicaIvaPlato == null || chkAplicaIvaPlato.isSelected();
            candidato.setAplicaIva(aplicaIva);
            candidato.setPrecioIncluyeIva(aplicaIva && chkPrecioIncluyeIvaPlato != null && chkPrecioIncluyeIvaPlato.isSelected());
            candidato.setOculto(chkOcultoFicha != null && chkOcultoFicha.isSelected());
            aplicarCamposInventarioEnPlato(candidato);
            candidato.setEnviarCocina(destinoCocinaSeleccionadoEnFicha());
            candidato.setCategoriaVaACocina(vaACocinaDeLaCategoriaFicha());
            BigDecimal tasa = getTasaActual();
            String usuarioActor = getNombreUsuarioActual();
            FichaCategoriaSnapshot fichaCat = capturarFichaCategoriaEnEdt();

            establecerHabilitadoBotones(false, btnGuardarPlato, btnEditarPlato, btnEliminarPlato);
            Servicio.ConcurrenciaServicio.ejecutarAsync(
                    () -> platosControlador.contarPedidosAbiertosConPlato(candidato.getId()),
                    estimados -> {
                        if (estimados != null && estimados > 0) {
                            int confirmacion = JOptionPane.showConfirmDialog(
                                    this,
                                    "Modificar este plato recalculará aproximadamente " + estimados
                                            + " pedido(s) abierto(s) pendiente(s) de cobro.\n¿Desea continuar?",
                                    "Confirmar modificación de catálogo",
                                    JOptionPane.YES_NO_OPTION,
                                    JOptionPane.WARNING_MESSAGE);
                            if (confirmacion != JOptionPane.YES_OPTION) {
                                establecerHabilitadoBotones(true, btnGuardarPlato, btnEditarPlato, btnEliminarPlato);
                                actualizarEstadoBotonesPlatos();
                                return;
                            }
                        }
                        ejecutarPropagacionPlatoAsync(candidato, tasa, usuarioActor, fichaCat);
                    },
                    ex -> {
                        establecerHabilitadoBotones(true, btnGuardarPlato, btnEditarPlato, btnEliminarPlato);
                        actualizarEstadoBotonesPlatos();
                        JOptionPane.showMessageDialog(this,
                                "No se pudo consultar los pedidos abiertos:\n" + mensajeError(ex),
                                "Error al modificar plato", JOptionPane.ERROR_MESSAGE);
                    });
        } catch (NumberFormatException ex) {
            mostrarAvisoEnBanda("No se pudo leer el identificador del plato");
        } catch (ErrorAplicacionException ex) {
            manejarErrorPlatoEnEdt(ex, "Error al modificar plato");
        }
    }

    private void ejecutarPropagacionPlatoAsync(
            Platos candidato, BigDecimal tasa, String usuarioActor, FichaCategoriaSnapshot fichaCat) {
        Servicio.ConcurrenciaServicio.ejecutarAsync(
                () -> {
                    Modelo.ResultadoActualizacionPrecios res =
                            platosControlador.modificarProductoYRecalcularPendientes(candidato, tasa, usuarioActor);
                    String avisoFicha = (res != null) ? aplicarCategoriaFichaFueraEdt(candidato.getNombre(), fichaCat) : null;
                    return new Object[]{res, avisoFicha};
                },
                salida -> {
                    establecerHabilitadoBotones(true, btnGuardarPlato, btnEditarPlato, btnEliminarPlato);
                    actualizarEstadoBotonesPlatos();
                    Modelo.ResultadoActualizacionPrecios res = (Modelo.ResultadoActualizacionPrecios) salida[0];
                    String avisoFicha = (String) salida[1];
                    if (res != null) {
                        if (fichaCat != null && fichaCat.favorito()) {
                            desplazarAlInicioAdminPlatos = true;
                        }
                        ListarPlatos(TablePlatos, "");
                        LimpiarPlatos();
                        RefrescoVistas.notificar(RefrescoVistas.PLATOS, res);
                        RefrescoVistas.notificar(RefrescoVistas.PEDIDOS, res);
                        String mensaje = "Plato modificado.";
                        if (res.pedidosRecalculados() > 0) {
                            mensaje += " Recalculados " + res.pedidosRecalculados() + " pedidos abiertos.";
                        }
                        if (res.lineasNoEnlazadasOmitidas() > 0) {
                            mensaje += " (" + res.lineasNoEnlazadasOmitidas() + " líneas históricas no vinculadas permanecen intactas).";
                        }
                        if (avisoFicha != null) {
                            mensaje = avisoFicha;
                        }
                        mostrarAvisoEnBanda(mensaje);
                    } else {
                        mostrarAvisoEnBanda("No se aplicaron cambios al plato");
                    }
                },
                ex -> {
                    establecerHabilitadoBotones(true, btnGuardarPlato, btnEditarPlato, btnEliminarPlato);
                    actualizarEstadoBotonesPlatos();
                    if (ex instanceof ErrorAplicacionException && !(ex instanceof Modelo.DataAccessException)) {
                        manejarErrorPlatoEnEdt(ex, "Error al modificar plato");
                    } else {
                        JOptionPane.showMessageDialog(this,
                                "La operación fue completamente revertida. No se aplicaron cambios al catálogo ni a los pedidos:\n"
                                        + mensajeError(ex),
                                "Error al modificar plato", JOptionPane.ERROR_MESSAGE);
                    }
                });
    }

    private void manejarErrorPlatoEnEdt(Throwable ex, String titulo) {
        if (ex instanceof Modelo.DataAccessException dataEx) {
            JOptionPane.showMessageDialog(this, dataEx.getMessage(), titulo, JOptionPane.ERROR_MESSAGE);
            return;
        }
        String msg = ex != null && ex.getMessage() != null ? ex.getMessage() : "Error al procesar el plato";
        javax.swing.JComponent campo = (chkPrecioIncluyeIvaPlato != null && msg.toLowerCase(java.util.Locale.ROOT).contains("iva"))
                ? chkPrecioIncluyeIvaPlato : txtPrecioPlato;
        mostrarAlertaCampo(campo, msg);
        campo.requestFocusInWindow();
    }

    private void btnGuardarPlatoActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnGuardarPlatoActionPerformed
        guardarOActualizarPlato();
    }//GEN-LAST:event_btnGuardarPlatoActionPerformed

    private void btnEditarPlatoActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnEditarPlatoActionPerformed
        guardarOActualizarPlato();
    }//GEN-LAST:event_btnEditarPlatoActionPerformed

    private void btnEliminarPlatoActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnEliminarPlatoActionPerformed
        if (!autorizar(PoliticaAcceso.Accion.GESTIONAR_PLATOS)) return;
        if (!"".equals(txtIdPlato.getText())) {
            try {
                int id = Integer.parseInt(txtIdPlato.getText().trim());
                establecerHabilitadoBotones(false, btnGuardarPlato, btnEditarPlato, btnEliminarPlato);
                Servicio.ConcurrenciaServicio.ejecutarAsync(
                        () -> platosControlador.desactivar(id),
                        ok -> {
                            establecerHabilitadoBotones(true, btnGuardarPlato, btnEditarPlato, btnEliminarPlato);
                            actualizarEstadoBotonesPlatos();
                            if (Boolean.TRUE.equals(ok)) {
                                LimpiarPlatos();
                                ListarPlatos(TablePlatos, "");
                                RefrescoVistas.notificar(RefrescoVistas.PLATOS);
                                mostrarAvisoEnBanda("Plato desactivado");
                            } else {
                                mostrarAvisoEnBanda("No se desactivó el plato");
                            }
                        },
                        err -> {
                            establecerHabilitadoBotones(true, btnGuardarPlato, btnEditarPlato, btnEliminarPlato);
                            actualizarEstadoBotonesPlatos();
                            JOptionPane.showMessageDialog(this, "Error al desactivar plato: " + mensajeError(err),
                                    "Error", JOptionPane.ERROR_MESSAGE);
                        });
            } catch (NumberFormatException ex) {
                JOptionPane.showMessageDialog(this, "Identificador de plato inválido.", "Error", JOptionPane.ERROR_MESSAGE);
            }
        } else {
            mostrarAvisoEnBanda("Selecciona un plato de la tabla");
        }
    }//GEN-LAST:event_btnEliminarPlatoActionPerformed

    private void btnNuevoPlatoActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnNuevoPlatoActionPerformed
        if (!autorizar(PoliticaAcceso.Accion.GESTIONAR_PLATOS)) return;
        // TODO add your handling code here:
        LimpiarPlatos();
    }//GEN-LAST:event_btnNuevoPlatoActionPerformed

    private void TablePlatosMouseClicked(java.awt.event.MouseEvent evt) {//GEN-FIRST:event_TablePlatosMouseClicked
        int fila = TablePlatos.rowAtPoint(evt.getPoint());
        if (fila < 0) {
            return;
        }
        // Evitar recarga doble cuando el ListSelectionListener ya cargó este mismo plato
        Object idFilaObj = Tables.valorModelo(TablePlatos, fila, 0);
        int idActual = obtenerIdPlatoActual();
        if (idFilaObj != null && String.valueOf(idActual).equals(idFilaObj.toString().trim()) && idActual > 0) {
            cargarVariantesSiHayPlato();
            return;
        }
        cargarPlatoEnFormulario(fila);
    }//GEN-LAST:event_TablePlatosMouseClicked

    /**
     * Sincroniza el formulario de plato con la fila indicada (tabla→detalles).
     * La edición inversa vive en {@link #reflejarFormularioEnFilaPlato()}.
     */
    private Boolean destinoCocinaSeleccionadoEnFicha() {
        if (cbDestinoCocinaPlato == null) {
            return null;
        }
        return switch (cbDestinoCocinaPlato.getSelectedIndex()) {
            case 1 -> Boolean.TRUE;
            case 2 -> Boolean.FALSE;
            default -> null;
        };
    }

    private void aplicarDestinoCocinaPlatoEnFormulario(Platos plato) {
        if (cbDestinoCocinaPlato == null) {
            return;
        }
        Boolean destino = plato != null ? plato.getEnviarCocina() : null;
        cbDestinoCocinaPlato.setSelectedIndex(Boolean.TRUE.equals(destino) ? 1 : Boolean.FALSE.equals(destino) ? 2 : 0);
        refrescarEtiquetaDestinoCocinaPlato();
    }

    private boolean vaACocinaDeLaCategoriaFicha() {
        Object sel = cbCategoriaFicha != null ? cbCategoriaFicha.getSelectedItem() : null;
        return !(sel instanceof Modelo.Categoria c) || c.getId() == 0 || c.isVaACocina();
    }

    private void refrescarEtiquetaDestinoCocinaPlato() {
        if (lblDestinoCocinaResuelto == null) {
            return;
        }
        Boolean override = destinoCocinaSeleccionadoEnFicha();
        boolean efectivo = override != null ? override : vaACocinaDeLaCategoriaFicha();
        Object sel = cbCategoriaFicha != null ? cbCategoriaFicha.getSelectedItem() : null;
        String nombreCat = sel instanceof Modelo.Categoria c && c.getId() > 0 ? c.getNombre() : "sin categoría";
        lblDestinoCocinaResuelto.setText("Efectivo: " + (efectivo ? "Sí" : "No") + " (categoría: " + nombreCat + ")");
    }

    private void cargarPlatoEnFormulario(int filaVista) {
        if (sincronizandoPlatoForm) {
            return;
        }
        sincronizandoPlatoForm = true;
        int idPlato = -1;
        try {
        txtIdPlato.setText(Tables.valorModelo(TablePlatos, filaVista, 0).toString());
        txtNombrePlato.setText(Tables.valorModelo(TablePlatos, filaVista, 1).toString());
        try {
            idPlato = Integer.parseInt(Tables.valorModelo(TablePlatos, filaVista, 0).toString());
            Platos platoSel = platosPorId.get(idPlato);
            if (platoSel != null) {
                String mb = platoSel.getMonedaBase() != null ? platoSel.getMonedaBase().toUpperCase() : "USD";
                if (cbMonedaBasePlato != null) {
                    cbMonedaBasePlato.setSelectedItem(mb);
                }
                BigDecimal precioPrimario = "VES".equals(mb) && platoSel.getPrecioVes() != null
                        ? platoSel.getPrecioVes()
                        : (platoSel.getPrecioUsd() != null ? platoSel.getPrecioUsd() : platoSel.getPrecioDecimal());
                if (precioPrimario != null) {
                    txtPrecioPlato.setText(precioPrimario.setScale(2, RoundingMode.HALF_UP).toPlainString());
                } else {
                    txtPrecioPlato.setText(Tables.valorModelo(TablePlatos, filaVista, 2).toString().replaceAll("[^0-9.]", "").trim());
                }
                if (chkAplicaIvaPlato != null) {
                    chkAplicaIvaPlato.setSelected(platoSel.isAplicaIva());
                }
                if (chkPrecioIncluyeIvaPlato != null) {
                    chkPrecioIncluyeIvaPlato.setEnabled(platoSel.isAplicaIva());
                    chkPrecioIncluyeIvaPlato.setSelected(platoSel.isAplicaIva() && Boolean.TRUE.equals(platoSel.getPrecioIncluyeIva()));
                }
                seleccionarCategoriaFicha(platoSel.getIdCategoria());
                if (chkFavoritoFicha != null) {
                    chkFavoritoFicha.setSelected(platoSel.isFavorito());
                }
                if (chkOcultoFicha != null) {
                    chkOcultoFicha.setSelected(platoSel.isOculto());
                }
                sincronizarCamposInventarioEnFormulario(platoSel);
                aplicarDestinoCocinaPlatoEnFormulario(platoSel);
                actualizarPrecioReferenciaPlato();
            } else {
                txtPrecioPlato.setText(Tables.valorModelo(TablePlatos, filaVista, 2).toString().replaceAll("[^0-9.]", "").trim());
                boolean aplicaIva = platoAplicaIvaMap.getOrDefault(idPlato, true);
                if (TablePlatos.getModel().getColumnCount() > 3 && Tables.valorModelo(TablePlatos, filaVista, 3) != null) {
                    String val = Tables.valorModelo(TablePlatos, filaVista, 3).toString().toLowerCase(java.util.Locale.ROOT);
                    aplicaIva = !val.contains("exento") && !val.contains("no");
                }
                if (chkAplicaIvaPlato != null) {
                    chkAplicaIvaPlato.setSelected(aplicaIva);
                }
                if (chkPrecioIncluyeIvaPlato != null) {
                    chkPrecioIncluyeIvaPlato.setEnabled(aplicaIva);
                    chkPrecioIncluyeIvaPlato.setSelected(false);
                }
                if (chkFavoritoFicha != null) {
                    chkFavoritoFicha.setSelected(false);
                }
                if (chkOcultoFicha != null) {
                    chkOcultoFicha.setSelected(false);
                }
                sincronizarCamposInventarioEnFormulario(null);
                aplicarDestinoCocinaPlatoEnFormulario(null);
                actualizarPrecioReferenciaPlato();
            }
        } catch (Exception ignored) {
            txtPrecioPlato.setText(Tables.valorModelo(TablePlatos, filaVista, 2).toString().replaceAll("[^0-9.]", "").trim());
        }
        } finally {
            sincronizandoPlatoForm = false;
        }
        if (idPlato > 0) {
            autoLimpiarFiltroAdminTrasSeleccionar(idPlato);
        }
        // N2: Cargar variantes del plato si tiene ID
        cargarVariantesSiHayPlato();
        actualizarEstadoBotonesPlatos();
    }

    private void autoLimpiarFiltroAdminTrasSeleccionar(int idPlato) {
        if (chkFiltroRapidoAdminPlatos != null && chkFiltroRapidoAdminPlatos.isSelected()
                && txtBuscarAdminPlatos != null && !txtBuscarAdminPlatos.getText().trim().isEmpty()) {
            desplazarAPlatoIdAdmin = idPlato;
            txtBuscarAdminPlatos.setText("");
            ListarPlatos(TablePlatos, "");
        }
    }


    // Variables declaration - do not modify//GEN-BEGIN:variables
    private javax.swing.JLabel LabelVendedor;
    private javax.swing.JPanel PanelMesas;
    private javax.swing.JPanel PanelSalas;
    private javax.swing.JTable TablePedidos;
    private javax.swing.JTable TablePlatos;
    public javax.swing.JTable TableUsuarios;
    private javax.swing.JButton btnActualizarConfig;
    private javax.swing.JButton btnActualizarSala;
    private javax.swing.JButton btnAddPlato;
    private javax.swing.JButton btnLimpiarBuscar;
    private javax.swing.JButton btnConfig;
    private javax.swing.JButton btnEditarPlato;
    private javax.swing.JButton btnEliminarPlato;
    private javax.swing.JButton btnEliminarSala;
    private javax.swing.JButton btnEliminarTempPlato;
    private javax.swing.JButton btnFinalizar;
    private javax.swing.JButton btnModificarPedido;
    private javax.swing.JButton btnGenerarPedido;
    private javax.swing.JButton btnGuardarPlato;
    private javax.swing.JButton btnIniciar;
    private javax.swing.JButton btnLimpiarUsuario;
    public javax.swing.JButton btnCambiarClaveUsuario;
    public javax.swing.JButton btnEstadoUsuario;
    public javax.swing.JButton btnEliminarUsuario;
    private javax.swing.JButton btnNuevoPlato;
    private javax.swing.JButton btnNuevoSala;
    private javax.swing.JButton btnPdfPedido;
    private javax.swing.JButton btnPreFacturaPedido;
    private javax.swing.JButton btnCortesiaPedido;
    private javax.swing.JButton btnAnularFuga;
    private javax.swing.JLabel lblDesgloseFiscalFinalizar;
    private javax.swing.JButton btnCategorias;
    private javax.swing.JButton btnInicio;
    private javax.swing.JButton btnPlatos;
    private javax.swing.JButton btnRegistrarSala;
    private javax.swing.JButton btnSala;
    private javax.swing.JButton btnUsuarios;
    private javax.swing.JButton btnVentas;
    private javax.swing.JComboBox<String> cbxRol;
    private javax.swing.JButton jButton2;
    private javax.swing.JLabel jLabel11;
    private javax.swing.JLabel jLabel16;
    private javax.swing.JLabel jLabel17;
    private javax.swing.JLabel jLabel18;
    private javax.swing.JLabel jLabel19;
    private javax.swing.JLabel jLabel23;
    private javax.swing.JLabel jLabel25;
    private javax.swing.JLabel jLabel27;
    private javax.swing.JLabel jLabel28;
    private javax.swing.JLabel jLabel29;
    private javax.swing.JLabel jLabel30;
    private javax.swing.JLabel jLabel31;
    private javax.swing.JLabel jLabel32;
    private javax.swing.JLabel jLabel33;
    private javax.swing.JLabel jLabel34;
    private javax.swing.JLabel jLabel35;
    private javax.swing.JLabel jLabel36;
    private javax.swing.JLabel jLabel37;
    private javax.swing.JLabel jLabel38;
    private javax.swing.JLabel jLabel39;
    private javax.swing.JLabel jLabel40;
    private javax.swing.JLabel jLabel6;
    private javax.swing.JLabel jLabel7;
    private javax.swing.JLabel jLabel8;
    private javax.swing.JLabel jLabel9;
    private javax.swing.JPanel jPanel1;
    /**
     * AVISO DISEÑADOR (NetBeans/Matisse): este scroll y btnDashboard son edición
     * manual fuera del .form (ver creación en initComponents y reacomodarComponentes).
     * No regenerar Sistema.java desde el diseñador: se perderían y Dashboard volvería
     * a quedar recortado. Si se edita el .form, remodelar el JScrollPane allí.
     */
    private javax.swing.JScrollPane scrollBarraLateral;
    private javax.swing.JPanel jPanel10;
    private javax.swing.JPanel jPanel11;
    private javax.swing.JPanel jPanel12;
    private javax.swing.JPanel jPanel15;
    private javax.swing.JPanel jPanel16;
    private javax.swing.JPanel jPanel17;
    private javax.swing.JPanel jPanel18;
    private javax.swing.JPanel jPanel2;
    private javax.swing.JPanel jPanel21;
    private javax.swing.JPanel jPanel22;
    private javax.swing.JPanel jPanel23;
    private javax.swing.JPanel jPanel24;
    private javax.swing.JPanel jPanel25;
    private javax.swing.JPanel jPanel31;
    private javax.swing.JPanel jPanel33;
    private javax.swing.JPanel jPanel35;
    private javax.swing.JPanel jPanel36;
    private javax.swing.JPanel jPanel38;
    private javax.swing.JPanel jPanel39;
    private javax.swing.JPanel jPanel4;
    private javax.swing.JPanel jPanel40;
    private javax.swing.JPanel jPanel41;
    private javax.swing.JPanel jPanel42;
    private javax.swing.JPanel jPanel43;
    private javax.swing.JPanel jPanel44;
    private javax.swing.JPanel jPanel45;
    private javax.swing.JPanel jPanel6;
    private javax.swing.JPanel jPanel7;
    private javax.swing.JPanel jPanel8;
    private javax.swing.JPanel jPanel9;
    private javax.swing.JScrollPane jScrollPane10;
    private javax.swing.JScrollPane jScrollPane11;
    private javax.swing.JScrollPane jScrollPane12;
    private javax.swing.JScrollPane jScrollPane13;
    private javax.swing.JScrollPane jScrollPane3;
    private javax.swing.JScrollPane jScrollPane4;
    private javax.swing.JScrollPane jScrollPane5;
    private javax.swing.JScrollPane jScrollPane6;
    private javax.swing.JScrollPane jScrollPane8;
    private javax.swing.JScrollPane jScrollPane9;
    private javax.swing.JTabbedPane jTabbedPane1;
    private javax.swing.JLabel labelLogo;
    private javax.swing.JTable tableFinalizar;
    private javax.swing.JTable tableMenu;
    private javax.swing.JTable tableSala;
    private javax.swing.JTable tblTemPlatos;
    private javax.swing.JLabel tipo;
    private javax.swing.JLabel totalFinalizar;
    private javax.swing.JLabel totalMenu;
    private javax.swing.JTextField txtBuscarPlato;
    private javax.swing.JTextPane txtComentario;
    private javax.swing.JTextField txtCorreo;
    private javax.swing.JTextField txtDireccionConfig;
    private javax.swing.JTextField txtFechaHora;
    private javax.swing.JTextField txtIdConfig;
    private javax.swing.JTextField txtIdHistorialPedido;
    private javax.swing.JTextField txtIdPedido;
    private javax.swing.JTextField txtClienteNombreFac;
    private javax.swing.JTextField txtClienteDocFac;
    private javax.swing.table.DefaultTableModel modeloPagosFac;
    private javax.swing.JTable tablaPagosFac;
    private javax.swing.JButton btnAgregarPagoFac;
    private javax.swing.JButton btnQuitarPagoFac;
    private javax.swing.JScrollPane scrollPagosFac;
    private javax.swing.JLabel lblClienteFac;
    private javax.swing.JLabel lblDocFac;
    private javax.swing.JLabel lblPagoFac;
    private javax.swing.JLabel lblMesoneroFin;
    private javax.swing.JLabel lblResumenPagosFac;
    private javax.swing.JLabel lblAlertaPagosFac;
    private BigDecimal tasaPagoFac;
    private BigDecimal totalPagoBsFac;
    private javax.swing.JTextField txtIdPlato;
    private javax.swing.JTextField txtIdSala;
    private javax.swing.JTextField txtMensaje;
    private javax.swing.JTextField txtMesas;
    private javax.swing.JTextField txtNombre;
    private javax.swing.JTextField txtNombreConfig;
    private javax.swing.JTextField txtNombrePlato;
    private javax.swing.JTextField txtNombreSala;
    private javax.swing.JTextField txtNumMesaFinalizar;
    private javax.swing.JPasswordField txtPass;
    private javax.swing.JTextField txtPrecioPlato;
    private javax.swing.JTextField txtRucConfig;
    private javax.swing.JTextField txtSalaFinalizar;
    private javax.swing.JTextField txtTasaConfig;
    private javax.swing.JLabel jLabelTasaConfig;
    private javax.swing.JTextField txtIvaConfig;
    private javax.swing.JLabel jLabelIvaConfig;
    private javax.swing.JTextField txtTelefonoConfig;
    private javax.swing.JTextField txtTempIdSala;
    private javax.swing.JTextField txtTempNumMesa;
    // N2: Variantes del plato (solo componentes creados por código, no en .form)
    private javax.swing.JButton btnConfigurarVariantes;
    private javax.swing.JTextArea txtResumenVariantesPlato;
    private final java.util.concurrent.atomic.AtomicLong versionCargaVariantes = new java.util.concurrent.atomic.AtomicLong();
    // End of variables declaration//GEN-END:variables

    private void TotalPagar(JTable tabla, JLabel label) {
        int numFila = tabla.getRowCount();
        if (numFila == 0) {
            Totalpagar = BigDecimal.ZERO.setScale(2);
            label.setText("$ 0.00");
            label.setToolTipText("Consumo en mesa: $ 0.00 (IVA y total en Bs. se calculan al facturar)");
            if (tabla == tableMenu) {
                actualizarCabecerasMonedaMenu();
            }
            return;
        }

        BigDecimal tasa = getTasaActual();
        boolean tasaValida = tasa != null && tasa.signum() > 0;
        BigDecimal tasaNorm = tasaValida ? tasa.setScale(4, RoundingMode.HALF_UP) : null;

        BigDecimal ivaPorcentaje = getIvaPorcentajeActual();
        BigDecimal ivaNorm = (ivaPorcentaje != null && ivaPorcentaje.compareTo(BigDecimal.ZERO) >= 0)
                ? ivaPorcentaje.setScale(2, RoundingMode.HALF_UP) : BigDecimal.ZERO.setScale(2);

        boolean tienePlatosVes = false;
        List<DetallePedido> detalles = new ArrayList<>();
        BigDecimal totalUsdDirecto = BigDecimal.ZERO.setScale(2);
        BigDecimal totalBsDirecto = BigDecimal.ZERO.setScale(2);

        for (int i = 0; i < numFila; i++) {
            BigDecimal subtotal = importeMonetario(tabla.getModel().getValueAt(i, 4));
            int cant = 1;
            try {
                cant = Integer.parseInt(tabla.getModel().getValueAt(i, 2).toString().trim());
                if (cant < 1) cant = 1;
            } catch (Exception ignored) {}

            BigDecimal precioUnit;
            try {
                precioUnit = importeMonetario(tabla.getModel().getValueAt(i, 3));
            } catch (Exception ex) {
                precioUnit = subtotal.divide(BigDecimal.valueOf(cant), 2, RoundingMode.HALF_UP);
            }

            Object idObj = tabla.getModel().getValueAt(i, 0);
            Integer idPlato = null;
            if (idObj != null && !idObj.toString().isBlank()) {
                try {
                    idPlato = Integer.parseInt(idObj.toString().trim());
                } catch (NumberFormatException ignored) {}
            }
            Platos plato = idPlato != null ? platosPorId.get(idPlato) : null;
            String nombre = tabla.getModel().getValueAt(i, 1) != null ? tabla.getModel().getValueAt(i, 1).toString() : "";
            if (plato == null && !nombre.isBlank()) {
                for (Platos p : platosPorId.values()) {
                    if (p != null && p.getNombre() != null && p.getNombre().equalsIgnoreCase(nombre)) {
                        plato = p;
                        break;
                    }
                }
            }

            String mb = (plato != null && plato.getMonedaBase() != null)
                    ? plato.getMonedaBase().toUpperCase(java.util.Locale.ROOT)
                    : null;
            if (mb == null) {
                String valCelda = String.valueOf(tabla.getModel().getValueAt(i, 3)).trim().toUpperCase(java.util.Locale.ROOT);
                if (valCelda.startsWith("BS") || valCelda.contains("BS.")) {
                    mb = "VES";
                } else if (valCelda.startsWith("$")) {
                    mb = "USD";
                } else {
                    String r = monedaUbFila(tabla, i);
                    if ("B".equalsIgnoreCase(r) || "VES".equalsIgnoreCase(r)) {
                        mb = "VES";
                    } else {
                        mb = "USD";
                    }
                }
            }
            if ("VES".equals(mb)) {
                tienePlatosVes = true;
                totalBsDirecto = totalBsDirecto.add(subtotal);
            } else {
                totalUsdDirecto = totalUsdDirecto.add(subtotal);
            }

            boolean itemAplicaIva = true;
            if (tabla.getModel().getColumnCount() > 6 && tabla.getModel().getValueAt(i, 6) != null) {
                String valIva = tabla.getModel().getValueAt(i, 6).toString().toLowerCase(java.util.Locale.ROOT);
                if (valIva.contains("exento") || valIva.contains("no") || valIva.equals("false") || valIva.equals("0")) {
                    itemAplicaIva = false;
                }
            } else if (plato != null) {
                itemAplicaIva = plato.isAplicaIva();
            } else if (idPlato != null) {
                itemAplicaIva = platoAplicaIvaMap.getOrDefault(idPlato, true);
            }

            Boolean incIva = (plato != null) ? plato.getPrecioIncluyeIva() : Boolean.FALSE;
            if (incIva == null || !itemAplicaIva) incIva = Boolean.FALSE;

            DetallePedido det = new DetallePedido();
            det.setNombre(nombre.isBlank() ? "Plato" : nombre);
            det.setCantidad(cant);
            det.setPrecioDecimal(precioUnit);
            det.setMonedaBase(mb);
            det.setAplicaIva(itemAplicaIva);
            det.setPrecioIncluyeIva(incIva);
            det.setIvaPorcentaje(itemAplicaIva ? ivaNorm : BigDecimal.ZERO.setScale(2));
            detalles.add(det);
        }

        BigDecimal totalUsd;
        BigDecimal totalBs;
        BigDecimal subUsd;
        BigDecimal subBs;
        if (tasaValida) {
            try {
                Servicio.CalculoMonetarioPedido.CalculoPedido calc = Servicio.CalculoMonetarioPedido.calcularPedido(detalles, tasaNorm);
                totalUsd = calc.totalUsd();
                totalBs = calc.totalVes();
                subUsd = calc.subtotalUsd();
                subBs = calc.subtotalVes();
            } catch (Exception ex) {
                totalUsd = totalUsdDirecto.add(totalBsDirecto.divide(tasaNorm, 2, RoundingMode.HALF_UP));
                totalBs = totalBsDirecto.add(totalUsdDirecto.multiply(tasaNorm).setScale(2, RoundingMode.HALF_UP));
                subUsd = totalUsd;
                subBs = totalBs;
            }
        } else {
            totalUsd = totalUsdDirecto;
            totalBs = totalBsDirecto;
            subUsd = totalUsdDirecto;
            subBs = totalBsDirecto;
        }

        Totalpagar = totalUsd.setScale(2, RoundingMode.HALF_UP);
        String totalUsdStr = String.format(java.util.Locale.US, "%.2f", Totalpagar);
        String totalBsStr = String.format(java.util.Locale.US, "%.2f", totalBs.setScale(2, RoundingMode.HALF_UP));

        if (tienePlatosVes) {
            label.setText("USD $ " + totalUsdStr + "  |  Bs. " + totalBsStr);
            label.setToolTipText("Consumo en mesa: USD $ " + totalUsdStr + " | Bs. " + totalBsStr
                    + " (Subtotal: $ " + String.format(java.util.Locale.US, "%.2f", subUsd)
                    + " / Bs. " + String.format(java.util.Locale.US, "%.2f", subBs)
                    + " - IVA y total oficial se confirman al facturar)");
        } else {
            label.setText("$ " + totalUsdStr);
            if (tasaValida) {
                label.setToolTipText("Consumo en mesa: $ " + totalUsdStr + " (Bs. " + totalBsStr + ")"
                        + " - IVA y total en Bs. se calculan al facturar");
            } else {
                label.setToolTipText("Consumo en mesa: $ " + totalUsdStr
                        + " (IVA y total en Bs. se calculan al facturar)");
            }
        }

        if (tabla == tableMenu) {
            actualizarCabecerasMonedaMenu();
        }
    }

    /** Cabeceras Precio/SubTotal del carrito según la moneda de sus líneas. */
    private void actualizarCabecerasMonedaMenu() {
        if (tableMenu == null || !(tableMenu.getModel() instanceof DefaultTableModel m)) {
            return;
        }
        java.util.List<String> monedas = new java.util.ArrayList<>();
        for (int i = 0; i < m.getRowCount(); i++) {
            Object idObj = m.getValueAt(i, 0);
            if (idObj == null) {
                continue;
            }
            try {
                Platos p = platosPorId.get(Integer.parseInt(idObj.toString()));
                if (p != null && p.getMonedaBase() != null) {
                    monedas.add(p.getMonedaBase());
                }
            } catch (NumberFormatException ignored) {
            }
        }
        Tables.fijarCabeceraMoneda(tableMenu, 3, monedas);
        Tables.fijarCabeceraMoneda(tableMenu, 4, monedas);
    }

    private void envolverConEncabezado(java.awt.Component target, String titulo, java.awt.Color bg, Runnable accionVolver) {
        envolverConEncabezado(target, titulo, bg, accionVolver, null);
    }

    private void envolverConEncabezado(java.awt.Component target, String titulo, java.awt.Color bg, Runnable accionVolver, javax.swing.JComponent extra) {
        int idx = jTabbedPane1.indexOfComponent(target);
        if (idx == -1) return;
        
        javax.swing.JPanel wrap = new javax.swing.JPanel(new java.awt.BorderLayout());
        javax.swing.JPanel header = new javax.swing.JPanel(new java.awt.BorderLayout(12, 2));
        header.setBackground(bg);
        header.setBorder(javax.swing.BorderFactory.createEmptyBorder(6, 12, 6, 12));

        javax.swing.JPanel filaSuperior = new javax.swing.JPanel(new java.awt.BorderLayout(8, 0));
        filaSuperior.setOpaque(false);
        javax.swing.JPanel pnlIzq = new javax.swing.JPanel(new java.awt.BorderLayout(8, 0));
        pnlIzq.setOpaque(false);
        javax.swing.JPanel pnlBtnYTitulo = new javax.swing.JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 8, 0));
        pnlBtnYTitulo.setOpaque(false);

        if (accionVolver != null) {
            javax.swing.JButton btnVolver = new javax.swing.JButton("⬅ Volver");
            btnVolver.setToolTipText("Volver a la pantalla anterior");
            btnVolver.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 14));
            btnVolver.setForeground(new java.awt.Color(50, 50, 50));
            btnVolver.setBackground(new java.awt.Color(255, 255, 255));
            btnVolver.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
            btnVolver.setFocusable(false);
            btnVolver.addActionListener(e -> accionVolver.run());
            AjusteTextoUi.ajustarBotonAlTexto(btnVolver, 92, 34);
            pnlBtnYTitulo.add(btnVolver);
        }

        javax.swing.JLabel lblTitulo = new javax.swing.JLabel(titulo);
        lblTitulo.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 18));
        lblTitulo.setForeground(COLOR_CABECERA);
        lblTitulo.setName("uxTituloEncabezado");
        pnlBtnYTitulo.add(lblTitulo);

        String tituloPestana = idx >= 0 ? jTabbedPane1.getTitleAt(idx) : null;
        String descPestana = tituloPestana != null ? obtenerTooltipTab(tituloPestana) : null;
        javax.swing.JLabel lblDesc = new javax.swing.JLabel(descPestana != null && !descPestana.isEmpty() ? "—  " + descPestana : "");
        lblDesc.setName("uxDescEncabezado");
        lblDesc.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 12));
        lblDesc.setForeground(new java.awt.Color(71, 85, 105));
        AjusteTextoUi.marcarTruncadoIntencional(lblDesc);
        if (extra != null) {
            // Platos: todo el lado izquierdo envuelve en filas (título + mesa rápida
            // comparten el ancho útil sin que WEST/EAST fijos lo estrangulen)
            pnlIzq.setLayout(new WrapLayout(java.awt.FlowLayout.LEFT, 8, 4));
            pnlIzq.add(pnlBtnYTitulo);
            for (java.awt.Component hijoExtra : extra.getComponents()) {
                pnlIzq.add(hijoExtra);
            }
        } else {
            pnlIzq.add(pnlBtnYTitulo, java.awt.BorderLayout.WEST);
        }

        filaSuperior.add(pnlIzq, java.awt.BorderLayout.CENTER);
        ControlEscalaTexto controlEscala = new ControlEscalaTexto(new java.awt.Color(0, 70, 70), java.awt.Color.WHITE);
        controlesEscalaEncabezados.add(controlEscala);
        filaSuperior.add(controlEscala, java.awt.BorderLayout.EAST);
        header.add(filaSuperior, java.awt.BorderLayout.NORTH);
        header.add(lblDesc, java.awt.BorderLayout.SOUTH);
        
        wrap.add(header, java.awt.BorderLayout.NORTH);
        jTabbedPane1.setComponentAt(idx, wrap);

        javax.swing.JPanel contenido = new PanelScrollable(new java.awt.BorderLayout());
        contenido.add(target, java.awt.BorderLayout.CENTER);
        javax.swing.JScrollPane scroll = new javax.swing.JScrollPane(contenido,
                javax.swing.JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
                javax.swing.JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        scroll.setBorder(null);
        scroll.getHorizontalScrollBar().setUnitIncrement(16);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        ScrollDestacado.instalar(scroll);
        wrap.add(scroll, java.awt.BorderLayout.CENTER);
        target.setVisible(true);
    }

    /**
     * Panel que delega su tamano preferido en su contenido y que se estira para
     * llenar el viewport del JScrollPane cuando este es mas grande, mostrando
     * barras de desplazamiento (horizontal y vertical) cuando es mas pequeno.
     */
    private static final class PanelScrollable extends javax.swing.JPanel implements javax.swing.Scrollable {
        PanelScrollable(java.awt.LayoutManager layout) {
            super(layout);
        }

        @Override
        public java.awt.Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(java.awt.Rectangle visibleRect, int orientation, int direction) {
            return 16;
        }

        @Override
        public int getScrollableBlockIncrement(java.awt.Rectangle visibleRect, int orientation, int direction) {
            return orientation == javax.swing.SwingConstants.VERTICAL ? visibleRect.height : visibleRect.width;
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return getParent() != null && getParent().getWidth() >= getPreferredSize().width;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return getParent() != null && getParent().getHeight() >= getPreferredSize().height;
        }
    }

    private void mostrarErrorPdfFinalizado(int idPedido, Throwable error) {
        String[] opciones = {"Reintentar PDF", "Abrir historial", "Cerrar"};
        int opcion = JOptionPane.showOptionDialog(this,
                "La factura del pedido #" + idPedido + " quedó registrada y la mesa está cerrada, "
                + "pero no se pudo enviar el ticket a la impresora ni abrir el PDF.\n\n"
                + mensajeError(error) + "\n\nPuede reintentar el PDF sin volver a facturar.",
                "Factura registrada; PDF pendiente",
                JOptionPane.DEFAULT_OPTION, JOptionPane.ERROR_MESSAGE, null, opciones, opciones[0]);
        if (opcion == 0) {
            reintentarPdfFinalizado(idPedido);
        } else if (opcion == 1) {
            abrirHistorialPedido(idPedido);
        }
    }

    private void reintentarPdfFinalizado(int idPedido) {
        new javax.swing.SwingWorker<Servicio.ResultadoSalidaTicket, Void>() {
            @Override
            protected Servicio.ResultadoSalidaTicket doInBackground() {
                // Este flujo solo vuelve a generar/abrir el PDF; no toca el estado de la mesa ni la factura.
                return pedidosControlador.generarPdfPedidoConResultado(idPedido);
            }

            @Override
            protected void done() {
                try {
                    Servicio.ResultadoSalidaTicket salida = get();
                    if (salida.estado() == Servicio.ResultadoSalidaTicket.EstadoSalida.FALLO) {
                        mostrarAvisoEnBanda("El cobro sigue registrado; no se pudo procesar el ticket: " + salida.detalleError());
                    } else if (salida.estado() == Servicio.ResultadoSalidaTicket.EstadoSalida.ABIERTO_EN_VISOR) {
                        mostrarAvisoEnBanda("PDF del pedido #" + idPedido + " abierto en el visor.");
                    } else {
                        mostrarAvisoEnBanda("PDF del pedido #" + idPedido + " enviado al spooler del sistema.");
                    }
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    mostrarErrorPdfFinalizado(idPedido, ex);
                } catch (java.util.concurrent.ExecutionException ex) {
                    Throwable causa = ex.getCause() != null ? ex.getCause() : ex;
                    mostrarErrorPdfFinalizado(idPedido, causa);
                }
            }
        }.execute();
    }

    /**
     * Ejecuta la reimpresión de un pedido fuera del EDT usando un hilo virtual,
     * mostrando cursor WAIT durante la operación para no congelar la ventana ante
     * timeouts de impresora (hasta 14 segundos en PowerShell / CUPS).
     */
    private void ejecutarReimpresionAsync(int idPedido, String motivo, String usuario) {
        java.awt.Cursor cursorOriginal = getCursor();
        setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.WAIT_CURSOR));
        Thread.startVirtualThread(() -> {
            Servicio.ResultadoSalidaTicket salida = null;
            Throwable error = null;
            try {
                salida = pedidosControlador.reimprimirPdfPedidoConResultado(idPedido, motivo, usuario);
            } catch (Exception ex) {
                error = ex;
            }
            final Servicio.ResultadoSalidaTicket resultado = salida;
            final Throwable causa = error;
            javax.swing.SwingUtilities.invokeLater(() -> {
                setCursor(cursorOriginal);
                if (causa != null) {
                    JOptionPane.showMessageDialog(this, "No se pudo generar el PDF: " + mensajeError(causa),
                            "Error", JOptionPane.ERROR_MESSAGE);
                } else if (resultado.estado() == Servicio.ResultadoSalidaTicket.EstadoSalida.FALLO) {
                    mostrarAvisoEnBanda("No se pudo procesar la salida del ticket: " + resultado.detalleError());
                } else if (resultado.estado() == Servicio.ResultadoSalidaTicket.EstadoSalida.ABIERTO_EN_VISOR) {
                    mostrarAvisoEnBanda("PDF generado y abierto en el visor.");
                } else {
                    mostrarAvisoEnBanda("Ticket enviado al spooler del sistema.");
                }
            });
        });
    }

    private void reimprimirMarchaSeleccionada() {
        if (!autorizar(PoliticaAcceso.Accion.CONSULTAR_HISTORIAL)) return;
        if (txtIdHistorialPedido.getText().isBlank()) {
            mostrarAvisoEnBanda("Seleccione un pedido del historial para consultar sus comandas");
            return;
        }
        final int idPedido;
        try {
            idPedido = Integer.parseInt(txtIdHistorialPedido.getText().trim());
        } catch (NumberFormatException ex) {
            mostrarAvisoEnBanda("El pedido seleccionado no tiene un identificador válido");
            return;
        }

        new javax.swing.SwingWorker<java.util.List<Modelo.ComandaMarcha>, Void>() {
            @Override
            protected java.util.List<Modelo.ComandaMarcha> doInBackground() {
                return pedidosControlador.listarComandasMarchas(idPedido);
            }

            @Override
            protected void done() {
                try {
                    java.util.List<Modelo.ComandaMarcha> marchas = get();
                    if (marchas.isEmpty()) {
                        mostrarAvisoEnBanda("Este pedido no tiene marchas de cocina imprimibles");
                        return;
                    }
                    String[] opciones = marchas.stream()
                            .map(m -> "Marcha #" + m.secuencia() + " — " + m.tipo()
                                    + " — " + m.movimientos().size() + " línea(s)")
                            .toArray(String[]::new);
                    Object elegida = JOptionPane.showInputDialog(Sistema.this,
                            "Seleccione la marcha exacta que desea reimprimir:",
                            "Historial de comandas — Pedido #" + idPedido,
                            JOptionPane.QUESTION_MESSAGE, null, opciones, opciones[opciones.length - 1]);
                    if (elegida == null) return;
                    int indice = java.util.Arrays.asList(opciones).indexOf(elegida.toString());
                    if (indice < 0 || indice >= marchas.size()) return;
                    Modelo.ComandaMarcha seleccionada = marchas.get(indice);
                    String motivo = solicitarMotivoAccion("Reimpresión de Comanda",
                            "Indique el motivo para reimprimir la marcha #" + seleccionada.secuencia()
                                    + " del pedido #" + idPedido + ":", "Copia solicitada por cocina");
                    if (motivo == null) return;
                    String actor = LabelVendedor != null && !LabelVendedor.getText().isBlank()
                            ? LabelVendedor.getText().trim() : "Sistema";
                    Thread.startVirtualThread(() -> {
                        try {
                            Modelo.ComandaMarcha marcha = pedidosControlador.solicitarReimpresionComanda(
                                    seleccionada.id(), motivo, actor);
                            Modelo.Pedidos pedido = pedidosControlador.verPedidoDesdeHistorial(idPedido);
                            if (pedido == null) throw Modelo.ErrorAplicacionException.validacion("No se encontró el pedido seleccionado.");
                            String sala = pedido.getSala() == null || pedido.getSala().isBlank()
                                    ? "Sala " + pedido.getId_sala() : pedido.getSala();
                            String mesonero = pedido.getMesoneroNombre() == null || pedido.getMesoneroNombre().isBlank()
                                    ? pedido.getUsuario() : pedido.getMesoneroNombre();
                            Servicio.ServicioComandaCocina.imprimirAsync(marcha, sala,
                                    pedido.getNum_mesa(), mesonero);
                            javax.swing.SwingUtilities.invokeLater(() -> mostrarAvisoEnBanda(
                                    "Reimpresión de marcha #" + marcha.secuencia() + " enviada al spooler"));
                        } catch (Exception ex) {
                            javax.swing.SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(Sistema.this,
                                    "No se pudo reimprimir la comanda: " + mensajeError(ex),
                                    "Error de impresión", JOptionPane.ERROR_MESSAGE));
                        }
                    });
                } catch (Exception ex) {
                    JOptionPane.showMessageDialog(Sistema.this,
                            "No se pudo consultar el historial de comandas: " + mensajeError(ex),
                            "Error", JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    private void abrirHistorialPedido(int idPedido) {
        filtroEstadoSeleccionado = null;
        filtroSoloHoyActivo = false;
        if (txtFiltroFechaDesde != null) txtFiltroFechaDesde.setText("");
        if (txtFiltroFechaHasta != null) txtFiltroFechaHasta.setText("");
        if (txtFiltroMesa != null) txtFiltroMesa.setText("");
        if (txtBuscarHistorial != null) txtBuscarHistorial.setText(String.valueOf(idPedido));
        int indiceHistorial = jTabbedPane1.indexOfComponent(jPanel6);
        if (indiceHistorial >= 0) jTabbedPane1.setSelectedIndex(indiceHistorial);
        aplicarFiltroHistorial();
    }
        

    private void aplicarEstiloInputs(java.awt.Container contenedor) {
        for (java.awt.Component c : contenedor.getComponents()) {
            if (c instanceof javax.swing.JTextField) {
                c.setBackground(java.awt.Color.WHITE);
                ((javax.swing.JTextField) c).setOpaque(true);
            } else if (c instanceof java.awt.Container) {
                aplicarEstiloInputs((java.awt.Container) c);
            }
        }
    }

    private java.util.List<java.awt.Component> todosLosComponentes(java.awt.Container contenedor) {
        java.util.List<java.awt.Component> lista = new java.util.ArrayList<>();
        for (java.awt.Component c : contenedor.getComponents()) {
            lista.add(c);
            if (c instanceof java.awt.Container) {
                lista.addAll(todosLosComponentes((java.awt.Container) c));
            }
        }
        return lista;
    }

    private void confirmarCierreSistema() {
        boolean hayMesasAbiertas = false;
        if (adaptadorConfigHttp == null) {
            try {
                java.util.Map<Integer, Integer> ocupadas = pedidosControlador.contarMesasOcupadasPorSala();
                for (Integer cant : ocupadas.values()) {
                    if (cant != null && cant > 0) {
                        hayMesasAbiertas = true;
                        break;
                    }
                }
            } catch (Exception ex) {
                // Ignorar para no bloquear el cierre si falla DB
            }
        }

        String titulo = "Confirmar Cierre";
        String mensaje = "¿Está seguro de que desea salir del sistema de administración?";
        
        if (hayMesasAbiertas) {
            titulo = "¡ADVERTENCIA: Mesas abiertas!";
            mensaje = "Hay mesas o puestos que todavía tienen pedidos sin finalizar ni cobrar.\n\n"
                    + "Cerrar el programa ahora no perderá los pedidos, pero asegúrese de\n"
                    + "que no hay clientes esperando la cuenta o platos en preparación.\n\n"
                    + "¿Aún así desea salir del sistema?";
        }

        int opcion = javax.swing.JOptionPane.showConfirmDialog(
                this,
                mensaje,
                titulo,
                javax.swing.JOptionPane.YES_NO_OPTION,
                hayMesasAbiertas ? javax.swing.JOptionPane.WARNING_MESSAGE : javax.swing.JOptionPane.QUESTION_MESSAGE
        );

        if (opcion == javax.swing.JOptionPane.YES_OPTION) {
            detenerTemporizadores();
            this.dispose();
            System.exit(0);
        }
    }

    private void aplicarEncabezados() {
        // --- UX: un color pastel distinto por pantalla, acorde a su funcion ---
        envolverConEncabezado(jPanel9, "INICIO - SELECCIÓN DE SALA", new java.awt.Color(214, 234, 251), null);   // Azul cielo: recepcion
        envolverConEncabezado(jPanel4, "GESTIÓN DE SALAS", new java.awt.Color(253, 235, 208), null);             // Melocoton: espacios
        envolverConEncabezado(jPanel22, "SELECCIÓN DE MESAS", new java.awt.Color(209, 242, 235), null);          // Turquesa: comedor

        envolverConEncabezado(jPanel23, "TOMA DE PEDIDO", new java.awt.Color(213, 245, 227), () -> {             // Verde menta: accion
            if (idSalaActualMesas > 0 && cantMesasActual > 0) {
                panelMesas(idSalaActualMesas, nombreSalaActualMesas, cantMesasActual);
                int idx = jTabbedPane1.indexOfTab("Mesas");
                if(idx != -1) jTabbedPane1.setSelectedIndex(idx);
            } else {
                int idx = jTabbedPane1.indexOfTab("Salas");
                if(idx != -1) jTabbedPane1.setSelectedIndex(idx);
            }
        }, panelCabeceraMesaDirecta);

        envolverConEncabezado(jPanel25, "CAJA Y FACTURACIÓN", new java.awt.Color(254, 249, 231), () -> {          // Amarillo manteca: dinero
            int idx = jTabbedPane1.indexOfTab("Platos");
            if(idx != -1) jTabbedPane1.setSelectedIndex(idx);
        });
        envolverConEncabezado(jPanel6, "HISTORIAL Y CIERRES", new java.awt.Color(234, 236, 238), null);           // Gris perla: archivo

        envolverConEncabezado(jPanel7, "CONFIGURACIÓN", new java.awt.Color(232, 218, 239), null);               // Lila: ajustes
        envolverConEncabezado(jPanel12, "USUARIOS", new java.awt.Color(249, 235, 234), null);                   // Rosa palido: personas
        envolverConEncabezado(jPanel2, "GESTIÓN DE PLATOS", new java.awt.Color(250, 215, 160), null);             // Terracota: comida
        if(panelCategorias != null) envolverConEncabezado(panelCategorias, "GESTIÓN DE CATEGORÍAS", new java.awt.Color(169, 223, 191), null); // Salvia: clasificar
        if(panelDashboard != null) envolverConEncabezado(panelDashboard, "DASHBOARD", new java.awt.Color(212, 230, 241), null);               // Acero: metricas
        if(panelSplitScreen != null) envolverConEncabezado(panelSplitScreen, "ATENCIÓN DIRECTA (SPLIT)", new java.awt.Color(209, 242, 235), null);
        if(panelAcercaDe != null) envolverConEncabezado(panelAcercaDe, "ACERCA DE", new java.awt.Color(226, 232, 240), null);
        // -----------------------------------------------------------------
    }

    private void aplicarMejorasDeUX() {
        // Force white background and better borders on all TextFields inside this frame
        aplicarEstiloInputs(this.getContentPane());

        // Highlighting
        java.awt.event.FocusAdapter highlighter = new java.awt.event.FocusAdapter() {
            public void focusGained(java.awt.event.FocusEvent evt) {
                if (evt.getComponent() instanceof javax.swing.JTextField) {
                    javax.swing.JTextField f = (javax.swing.JTextField) evt.getComponent();
                    f.setBackground(new java.awt.Color(230, 245, 255));
                    f.selectAll();
                }
            }
            public void focusLost(java.awt.event.FocusEvent evt) {
                if (evt.getComponent() instanceof javax.swing.JTextField) {
                    evt.getComponent().setBackground(COLOR_TIFFANY);
                }
            }
        };
        txtBuscarPlato.addFocusListener(highlighter);
        txtCantidadManual.addFocusListener(highlighter);
        
        // Loop recursively through all components
        for (java.awt.Component c : todosLosComponentes(this)) {
            if (c instanceof javax.swing.JTextField) {
                c.addFocusListener(highlighter);
            }
        }
        
        configurarAtajos();
    }

    /**
     * A2: atajos via InputMap/ActionMap del rootPane (WHEN_IN_FOCUSED_WINDOW) en
     * lugar de un KeyEventDispatcher global (process-wide). ESC se acota al panel
     * del carrito (jPanel23) para no secuestrar la tecla en combos, dialogos ni
     * editores de celda.
     */
    private void configurarAtajos() {
        javax.swing.JRootPane rootPane = getRootPane();
        javax.swing.InputMap im = rootPane.getInputMap(javax.swing.JComponent.WHEN_IN_FOCUSED_WINDOW);
        javax.swing.ActionMap am = rootPane.getActionMap();

        im.put(javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_F1, 0), "ux.ayuda");
        am.put("ux.ayuda", new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                if (panelSplitScreen != null && panelSplitScreen.isShowing()) {
                    panelSplitScreen.enfocarBuscador();
                } else {
                    mostrarPanelAyuda();
                }
            }
        });

        im.put(javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_F2, 0), "ux.irMenu");
        am.put("ux.irMenu", new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                if (panelSplitScreen != null && panelSplitScreen.isShowing()) {
                    panelSplitScreen.ejecutarAccionEnviarCocina();
                } else {
                    jTabbedPane1.setSelectedIndex(3);
                    txtBuscarPlato.requestFocusInWindow();
                    txtBuscarPlato.requestFocus();
                }
            }
        });

        im.put(javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_F3, 0), "ux.prefactura");
        am.put("ux.prefactura", new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                if (panelSplitScreen != null && panelSplitScreen.isShowing()) {
                    panelSplitScreen.ejecutarAccionPreFactura();
                } else if (jTabbedPane1.getSelectedIndex() == 3 && btnPreFacturaPedido != null && btnPreFacturaPedido.isShowing() && btnPreFacturaPedido.isEnabled()) {
                    btnPreFacturaPedido.doClick();
                }
            }
        });

        im.put(javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_F4, 0), "ux.favoritos");
        am.put("ux.favoritos", new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                mostrarPopupFavoritos();
            }
        });

        im.put(javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_F5, 0), "ux.generar");
        am.put("ux.generar", new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                if (panelSplitScreen != null && panelSplitScreen.isShowing()) {
                    panelSplitScreen.refrescarMesasSalaActual();
                } else if (jTabbedPane1.getSelectedIndex() == 3) {
                    btnGenerarPedido.doClick();
                }
            }
        });

        im.put(javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_F12, 0), "ux.cobrar");
        am.put("ux.cobrar", new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                if (panelSplitScreen != null && panelSplitScreen.isShowing()) {
                    panelSplitScreen.ejecutarAccionCobrar();
                } else if (jTabbedPane1.getSelectedIndex() == jTabbedPane1.indexOfTab("Finalizar Pedido")
                        && btnFinalizar != null && btnFinalizar.isEnabled()) {
                    btnFinalizar.doClick();
                } else if (btnCobrarHistorialModal != null && btnCobrarHistorialModal.isShowing() && btnCobrarHistorialModal.isEnabled()) {
                    btnCobrarHistorialModal.doClick();
                }
            }
        });

        javax.swing.AbstractAction accionAtajos = new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                mostrarCheatSheetAtajos();
            }
        };
        im.put(javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_F11, 0), "ux.atajos");
        im.put(javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_F1, java.awt.event.InputEvent.SHIFT_DOWN_MASK), "ux.atajos");
        am.put("ux.atajos", accionAtajos);

        im.put(javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_F8, 0), "ux.anular");
        am.put("ux.anular", new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                anularPedidoSeleccionado();
            }
        });

        javax.swing.InputMap imCarrito = jPanel23.getInputMap(javax.swing.JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT);
        javax.swing.ActionMap amCarrito = jPanel23.getActionMap();
        imCarrito.put(javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_ESCAPE, 0), "ux.cancelarPedido");
        amCarrito.put("ux.cancelarPedido", new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                LimpiarTableMenu();
            }
        });
    }

    private void mostrarPanelAyuda() {
        mostrarCheatSheetAtajos();
    }

    private javax.swing.JPopupMenu popupFavoritosActivo;

    public javax.swing.JPopupMenu getPopupFavoritosActivo() {
        return popupFavoritosActivo;
    }

    /**
     * Muestra el menú flotante emergente con los platos favoritos (F4).
     * Solo se activa si en la ventana está abierta la JTable de platos y una mesa seleccionada.
     * Permite seleccionar con teclado numérico (1..9) o con clic del ratón.
     */
    public void mostrarPopupFavoritos() {
        if (popupFavoritosActivo != null && (popupFavoritosActivo.isVisible() || popupFavoritosActivo.isShowing())) {
            popupFavoritosActivo.setVisible(false);
            popupFavoritosActivo = null;
            return;
        }
        // 1. Determinar si en la ventana está abierta la JTable de platos y si hay una mesa seleccionada
        boolean esSplit = (panelSplitScreen != null && panelSplitScreen.isShowing());
        boolean esTradicional = (tblTemPlatos != null && tblTemPlatos.isShowing());

        boolean tablaPlatosAbierta = false;
        boolean mesaSeleccionada = false;
        String descMesa = "";
        javax.swing.JComponent ancla = null;

        if (esSplit) {
            if (panelSplitScreen.getTablaCatalogo() != null && panelSplitScreen.getTablaCatalogo().isShowing()) {
                tablaPlatosAbierta = true;
                if (panelSplitScreen.tieneMesaSeleccionada()) {
                    mesaSeleccionada = true;
                    descMesa = panelSplitScreen.getCodigoMesaSeleccionada();
                    ancla = panelSplitScreen.getComponenteParaAnclarPopup();
                }
            }
        } else if (esTradicional) {
            tablaPlatosAbierta = true;
            String mesaTxt = txtTempNumMesa != null ? txtTempNumMesa.getText().trim() : "";
            int numMesa = numMesaEdicion > 0 ? numMesaEdicion : (mesaTxt.matches("\\d+") ? Integer.parseInt(mesaTxt) : 0);
            if (numMesa > 0) {
                mesaSeleccionada = true;
                descMesa = "Mesa " + numMesa;
                ancla = txtBuscarPlato;
            }
        }

        // Si la JTable de platos no está abierta en la ventana o no hay una mesa seleccionada, no se activa el menú
        if (!tablaPlatosAbierta || !mesaSeleccionada) {
            return;
        }

        // 2. Obtener lista de platos favoritos
        java.util.Collection<Platos> poolPlatos = (esSplit && panelSplitScreen != null)
                ? panelSplitScreen.getPlatosCatalogo()
                : platosPorId.values();

        java.util.List<Platos> favoritos = new java.util.ArrayList<>();
        for (Platos p : poolPlatos) {
            if (p != null && p.isFavorito()) {
                favoritos.add(p);
            }
        }
        if (favoritos.isEmpty() && platosControlador != null) {
            final boolean splitFinal = esSplit;
            final String descFinal = descMesa;
            final Component anclaFinal = ancla;
            final String fecha = fechaActual();
            Servicio.ConcurrenciaServicio.ejecutarAsync(
                    () -> {
                        java.util.List<Platos> encontrados = new java.util.ArrayList<>();
                        for (Platos p : platosControlador.listarPlatosParaVenta("", fecha)) {
                            if (p != null && p.isFavorito()) {
                                encontrados.add(p);
                            }
                        }
                        return encontrados;
                    },
                    encontrados -> mostrarPopupFavoritosConLista(encontrados, splitFinal, descFinal, anclaFinal),
                    err -> mostrarAvisoEnBanda("No se pudieron cargar los platos favoritos."));
            return;
        }
        mostrarPopupFavoritosConLista(favoritos, esSplit, descMesa, ancla);
    }

    private void mostrarPopupFavoritosConLista(
            java.util.List<Platos> favoritosIn, boolean esSplit, String descMesa, Component ancla) {
        java.util.List<Platos> favoritos = new java.util.ArrayList<>(favoritosIn);
        favoritos.sort((a, b) -> a.getNombre().compareToIgnoreCase(b.getNombre()));

        if (favoritos.isEmpty()) {
            mostrarAvisoEnBanda("No hay platos marcados como favoritos. Márcalos con [★ Favorito] en Platos.");
            return;
        }

        // 3. Construir JPopupMenu estilizado
        javax.swing.JPopupMenu popup = new javax.swing.JPopupMenu();
        popup.setBorder(javax.swing.BorderFactory.createCompoundBorder(
                javax.swing.BorderFactory.createLineBorder(new java.awt.Color(0, 102, 102), 2),
                javax.swing.BorderFactory.createEmptyBorder(4, 4, 4, 4)
        ));

        // Título del popup
        javax.swing.JLabel lblTitulo = new javax.swing.JLabel("  ★ PLATOS FAVORITOS — " + descMesa + "  ");
        lblTitulo.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        lblTitulo.setForeground(new java.awt.Color(0, 102, 102));
        lblTitulo.setBorder(javax.swing.BorderFactory.createEmptyBorder(4, 8, 6, 8));
        popup.add(lblTitulo);
        popup.addSeparator();

        BigDecimal tasa = getTasaActual();

        for (int i = 0; i < favoritos.size(); i++) {
            Platos p = favoritos.get(i);
            if (p.isOculto()) continue;
            String moneda = (p.getMonedaBase() != null) ? p.getMonedaBase().toUpperCase() : "USD";
            BigDecimal precio = "VES".equals(moneda) && p.getPrecioVes() != null
                    ? p.getPrecioVes()
                    : (p.getPrecioUsd() != null ? p.getPrecioUsd() : p.getPrecioDecimal());
            if (precio == null) precio = BigDecimal.ZERO;
            String precioStr = formatearMontoCelda(precio.setScale(2, RoundingMode.HALF_UP), moneda, tasa);

            String atajoTexto = (i < 9) ? ("[" + (i + 1) + "] ") : "    ";
            String textoItem = atajoTexto + p.getNombre() + "  —  " + precioStr;

            javax.swing.JMenuItem item = new javax.swing.JMenuItem(textoItem);
            item.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
            item.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));

            if (i < 9) {
                int keyCode = java.awt.event.KeyEvent.VK_1 + i;
                item.setMnemonic(keyCode);
                item.setAccelerator(javax.swing.KeyStroke.getKeyStroke(keyCode, 0));
            }

            final boolean finalEsSplit = esSplit;
            item.addActionListener(ev -> {
                if (finalEsSplit) {
                    panelSplitScreen.agregarPlatoDirectoAlCarrito(p);
                } else {
                    agregarPlatoACarritoDirecto(p);
                }
                mostrarAvisoEnBanda("Agregado a la comanda: " + p.getNombre());
            });

            popup.add(item);
        }

        this.popupFavoritosActivo = popup;
        popup.addPopupMenuListener(new javax.swing.event.PopupMenuListener() {
            @Override public void popupMenuWillBecomeVisible(javax.swing.event.PopupMenuEvent e) {}
            @Override public void popupMenuWillBecomeInvisible(javax.swing.event.PopupMenuEvent e) {
                if (popupFavoritosActivo == popup) popupFavoritosActivo = null;
            }
            @Override public void popupMenuCanceled(javax.swing.event.PopupMenuEvent e) {
                if (popupFavoritosActivo == popup) popupFavoritosActivo = null;
            }
        });

        // Mostrar popup anclado
        if (ancla != null && ancla.isShowing()) {
            popup.show(ancla, 0, ancla.getHeight() + 2);
        } else {
            popup.show(this, getWidth() / 2 - 120, getHeight() / 2 - 100);
        }
    }

    /**
     * Inserta directamente una unidad del plato indicado al carrito tradicional (tableMenu).
     */
    public void agregarPlatoACarritoDirecto(Platos plato) {
        if (plato == null) return;
        BigDecimal precio = ("VES".equalsIgnoreCase(plato.getMonedaBase()) && plato.getPrecioVes() != null)
                ? plato.getPrecioVes()
                : (plato.getPrecioUsd() != null ? plato.getPrecioUsd() : plato.getPrecioDecimal());
        agregarPlatoATableMenu(plato.getId(), plato.getNombre(), plato, precio, false);
    }

    /**
     * Vacía exclusivamente las filas y totales del carrito visual (tableMenu)
     * sin alterar el estado de edición del pedido (idPedidoEdicion, sala, mesa).
     */
    private void vaciarCarritoVisual() {
        tmp = (DefaultTableModel) tableMenu.getModel();
        tmp.setRowCount(0);
        item = 0;
        Totalpagar = BigDecimal.ZERO.setScale(2);
        if (totalMenu != null) {
            TotalPagar(tableMenu, totalMenu);
        }
        actualizarEstadoBotonesCarrito();
    }

    private static boolean parsearBooleanoConfig(String valor, boolean porDefecto) {
        if (valor == null || valor.isBlank()) {
            return porDefecto;
        }
        String normalizado = valor.trim().toLowerCase(java.util.Locale.ROOT);
        if ("1".equals(normalizado) || "true".equals(normalizado) || "si".equals(normalizado)
                || "yes".equals(normalizado) || "on".equals(normalizado)) {
            return true;
        }
        if ("0".equals(normalizado) || "false".equals(normalizado) || "no".equals(normalizado)
                || "off".equals(normalizado)) {
            return false;
        }
        return porDefecto;
    }

    private static int parsearPuertoCocinaSeguro(String valor) {
        if (valor == null || valor.isBlank()) {
            return 9100;
        }
        try {
            int puerto = Integer.parseInt(valor.trim());
            return puerto >= 1 && puerto <= 65535 ? puerto : 9100;
        } catch (NumberFormatException ex) {
            return 9100;
        }
    }

    private void LimpiarTableMenu() {
        idPedidoEdicion = -1;
        idSalaEdicion = -1;
        numMesaEdicion = -1;
        idMesoneroEdicionOriginal = null;
        nombreMesoneroEdicionOriginal = null;
        quitarMesoneroEdicion = false;
        if (btnGenerarPedido != null) btnGenerarPedido.setText("Realizar Pedido");
        AjusteTextoUi.ajustarBotonAlTexto(btnGenerarPedido, ANCHO_BOTON_ESTANDAR, ALTO_BOTON_ESTANDAR);
        vaciarCarritoVisual();
    }

    public Modelo.ConfiguracionRepositorio obtenerRepositorioConfiguracion() {
        return adaptadorConfigHttp != null ? adaptadorConfigHttp : new Modelo.ConfiguracionSistemaDao();
    }

    private Config obtenerEmpresaOffEdt() {
        return adaptadorConfigHttp != null ? adaptadorConfigHttp.cargarEmpresa() : lgDao.datosEmpresa();
    }

    private Config obtenerEmpresaCacheOEnEdt() {
        return conf != null ? conf : nuevoConfigPorDefecto();
    }

    public void ListarConfig() {
        final long miVersion = ++versionCargaConfig;
        Servicio.ConcurrenciaServicio.ejecutarAsync(
                this::cargarConfigEnFondo,
                carga -> { if (miVersion == versionCargaConfig) mostrarConfigEnPantalla(carga); },
                ex -> { if (miVersion == versionCargaConfig) mostrarConfigEnPantalla(new CargaConfig(null, java.util.List.of(), true, true, null, true, null, modoCobroActual, false, "", "9100", false, false, "45", "15")); });
    }

    private static Config nuevoConfigPorDefecto() {
        java.util.logging.Logger.getLogger(Sistema.class.getName()).log(
                java.util.logging.Level.WARNING,
                "nuevoConfigPorDefecto: Instanciando configuración referencial por defecto para arranque UI.");
        Config c = new Config();
        c.setId(1);
        c.setTasaDolar(null);
        c.setIvaPorcentaje(new BigDecimal("16.00"));
        return c;
    }

    /** Lectura de configuracion + impresoras fuera del EDT. */
    private CargaConfig cargarConfigEnFondo() {
        Config c = null;
        boolean errorCarga = false;
        try {
            c = obtenerEmpresaOffEdt();
        } catch (Exception ex) {
            errorCarga = true;
            java.util.logging.Logger.getLogger(Sistema.class.getName())
                    .log(java.util.logging.Level.WARNING, "No se pudo cargar configuración de empresa: " + ex.getMessage());
        }
        java.util.List<String> impresoras;
        try {
            impresoras = Servicio.ServicioImpresionTicket.listarImpresorasDisponibles();
        } catch (Exception ex) {
            impresoras = java.util.List.of();
        }
        String valComanda = "1";
        String valKds = "1";
        String valModoCobro = com.restaurante.shared.config.CatalogoConfiguracionOperativa.MODO_COBRO_MULTIMETODO;
        String valLocal = "0";
        String valPorLimpiar = "0";
        String valAlertaEspera = "45";
        String valAlertaCuenta = "15";
        String valIp = "";
        String valPuerto = "9100";
        boolean destinoConfigurado = false;
        try {
            if (adaptadorConfigHttp != null) {
                Map<String, String> ops = adaptadorConfigHttp.cargarOperativas().valores();
                valComanda = ops.getOrDefault(Modelo.ConfigClaves.IMPRIMIR_COMANDA_COCINA, "1");
                valKds = ops.getOrDefault(Modelo.ConfigClaves.PANTALLA_COCINA_HABILITADA, "1");
                valModoCobro = com.restaurante.shared.config.CatalogoConfiguracionOperativa.normalizarModoCobro(
                        ops.get(Modelo.ConfigClaves.MODO_COBRO), false);
                valLocal = ops.getOrDefault(Modelo.ConfigClaves.IMPRIMIR_COMANDA_LOCAL, "0");
                valPorLimpiar = ops.getOrDefault(Modelo.ConfigClaves.MESA_ESTADO_POR_LIMPIAR, "0");
                valAlertaEspera = ops.getOrDefault(Modelo.ConfigClaves.MESA_ALERTA_ESPERA_MIN, "45");
                valAlertaCuenta = ops.getOrDefault(Modelo.ConfigClaves.MESA_ALERTA_CUENTA_MIN, "15");
                String ipRaw = ops.get(Modelo.ConfigClaves.IMPRESORA_COCINA_IP);
                String puertoRaw = ops.get(Modelo.ConfigClaves.IMPRESORA_COCINA_PUERTO);
                destinoConfigurado = ipRaw != null || puertoRaw != null;
                valIp = ipRaw == null ? "" : ipRaw;
                valPuerto = puertoRaw == null ? "9100" : puertoRaw;
            } else {
                Modelo.ConfiguracionRepositorio repo = obtenerRepositorioConfiguracion();
                valComanda = repo.obtener(Modelo.ConfigClaves.IMPRIMIR_COMANDA_COCINA, "1");
                valKds = repo.obtener(Modelo.ConfigClaves.PANTALLA_COCINA_HABILITADA, "1");
                valModoCobro = com.restaurante.shared.config.CatalogoConfiguracionOperativa.normalizarModoCobro(
                        repo.obtener(Modelo.ConfigClaves.MODO_COBRO,
                                com.restaurante.shared.config.CatalogoConfiguracionOperativa.MODO_COBRO_MULTIMETODO),
                        false);
                valLocal = repo.obtener(Modelo.ConfigClaves.IMPRIMIR_COMANDA_LOCAL, "0");
                valPorLimpiar = repo.obtener(Modelo.ConfigClaves.MESA_ESTADO_POR_LIMPIAR, "0");
                valAlertaEspera = repo.obtener(Modelo.ConfigClaves.MESA_ALERTA_ESPERA_MIN, "45");
                valAlertaCuenta = repo.obtener(Modelo.ConfigClaves.MESA_ALERTA_CUENTA_MIN, "15");
                String ipRaw = repo.obtener(Modelo.ConfigClaves.IMPRESORA_COCINA_IP, null);
                String puertoRaw = repo.obtener(Modelo.ConfigClaves.IMPRESORA_COCINA_PUERTO, null);
                destinoConfigurado = ipRaw != null || puertoRaw != null;
                valIp = ipRaw == null ? "" : ipRaw;
                valPuerto = puertoRaw == null ? "9100" : puertoRaw;
            }
        } catch (Exception ignored) {
        }
        com.restaurante.shared.dto.EstadoTasaCambioDto estadoTasa = null;
        String valIndicaciones = "";
        if (adaptadorConfigHttp != null) {
            try {
                estadoTasa = adaptadorConfigHttp.consultarEstadoTasaCambio();
                Map<String, String> ops = adaptadorConfigHttp.cargarOperativas().valores();
                valIndicaciones = ops.getOrDefault(Modelo.ConfigClaves.INDICACIONES_COCINA, "");
            } catch (Exception ignored) {
            }
        } else {
            try {
                Modelo.ConfiguracionRepositorio repo = obtenerRepositorioConfiguracion();
                valIndicaciones = repo.obtener(Modelo.ConfigClaves.INDICACIONES_COCINA, "");
            } catch (Exception ignored) {
            }
        }
        boolean cmdCocina = !"0".equals(valComanda) && !"false".equalsIgnoreCase(valComanda);
        boolean kds = !"0".equals(valKds) && !"false".equalsIgnoreCase(valKds);
        boolean cmdLocal = parsearBooleanoConfig(valLocal, false);
        boolean porLimpiar = parsearBooleanoConfig(valPorLimpiar, false);
        int puertoSeguro = parsearPuertoCocinaSeguro(valPuerto);
        return new CargaConfig(c, impresoras, cmdCocina, kds, estadoTasa, errorCarga, valIndicaciones,
                valModoCobro, cmdLocal, valIp, String.valueOf(puertoSeguro), destinoConfigurado, porLimpiar,
                valAlertaEspera, valAlertaCuenta);
    }

    /** Devuelve los umbrales de alertas de mesas vigentes desde memoria/configuración. */
    Map<String, String> leerOperativasMesasActuales() {
        Map<String, String> mapa = new java.util.LinkedHashMap<>();
        try {
            if (adaptadorConfigHttp != null) {
                Map<String, String> ops = adaptadorConfigHttp.cargarOperativas().valores();
                mapa.put(Modelo.ConfigClaves.MESA_ALERTA_ESPERA_MIN,
                        ops.getOrDefault(Modelo.ConfigClaves.MESA_ALERTA_ESPERA_MIN, "45"));
                mapa.put(Modelo.ConfigClaves.MESA_ALERTA_CUENTA_MIN,
                        ops.getOrDefault(Modelo.ConfigClaves.MESA_ALERTA_CUENTA_MIN, "15"));
            } else {
                Modelo.ConfiguracionRepositorio repo = obtenerRepositorioConfiguracion();
                mapa.put(Modelo.ConfigClaves.MESA_ALERTA_ESPERA_MIN,
                        repo.obtener(Modelo.ConfigClaves.MESA_ALERTA_ESPERA_MIN, "45"));
                mapa.put(Modelo.ConfigClaves.MESA_ALERTA_CUENTA_MIN,
                        repo.obtener(Modelo.ConfigClaves.MESA_ALERTA_CUENTA_MIN, "15"));
            }
        } catch (Exception ignored) {
            mapa.putIfAbsent(Modelo.ConfigClaves.MESA_ALERTA_ESPERA_MIN, "45");
            mapa.putIfAbsent(Modelo.ConfigClaves.MESA_ALERTA_CUENTA_MIN, "15");
        }
        return mapa;
    }

    private record CargaConfig(
            Config conf,
            java.util.List<String> impresoras,
            boolean imprimirComandaCocina,
            boolean pantallaCocinaHabilitada,
            com.restaurante.shared.dto.EstadoTasaCambioDto estadoTasa,
            boolean errorCarga,
            String indicacionesCocina,
            String modoCobro,
            boolean imprimirComandaLocal,
            String impresoraCocinaIp,
            String impresoraCocinaPuerto,
            boolean destinoCocinaConfigurado,
            boolean estadoPorLimpiarMesas,
            String alertaEsperaMin,
            String alertaCuentaMin) {}

    private void mostrarConfigEnPantalla(CargaConfig carga) {
        if (carga.errorCarga() && this.conf != null) {
            mostrarAvisoEnBanda("⚠ No se pudo recargar configuración desde el servidor; se mantienen datos locales.");
            return;
        }
        if (carga.errorCarga() && this.conf == null) {
            mostrarAvisoEnBanda("⚠ No se pudo cargar la configuración del servidor.");
            aplicarErrorEstadoTasaEnEdt();
            return;
        }
        conf = carga.conf();
        if (conf == null) {
            conf = nuevoConfigPorDefecto();
        }
        cargandoConfigProgramaticamente = true;
        try {
            txtIdConfig.setText("" + conf.getId());
            txtRucConfig.setText(conf.getRif() != null ? conf.getRif() : "");
            txtNombreConfig.setText(conf.getNombre() != null ? conf.getNombre() : "");
            txtTelefonoConfig.setText(conf.getTelefono() != null ? conf.getTelefono() : "");
            txtDireccionConfig.setText(conf.getDireccion() != null ? conf.getDireccion() : "");
            txtMensaje.setText(conf.getMensaje() != null ? conf.getMensaje() : "");
            if (txtTasaConfig != null) {
                txtTasaConfig.setText(conf.getTasaDolar() != null ? conf.getTasaDolar().toPlainString() : "");
            }
            if (txtIvaConfig != null) {
                txtIvaConfig.setText(conf.getIvaPorcentaje() != null ? conf.getIvaPorcentaje().toPlainString() : "");
                actualizarTextoCheckboxIvaPlato();
            }
            if (txtRutaLogo != null) {
                txtRutaLogo.setText(conf.getLogoPath() != null ? conf.getLogoPath() : "");
            }
            if (chkImprimirLogoTicket != null) {
                chkImprimirLogoTicket.setSelected(conf.isImprimirLogoTicket());
            }
            if (chkImprimirComandaCocina != null) {
                chkImprimirComandaCocina.setSelected(carga.imprimirComandaCocina());
            }
            if (chkImprimirComandaLocal != null) {
                chkImprimirComandaLocal.setSelected(carga.imprimirComandaLocal());
                chkImprimirComandaLocal.setEnabled(adaptadorConfigHttp != null);
                chkImprimirComandaLocal.setToolTipText(adaptadorConfigHttp != null
                        ? "En modo remoto, si está activo el backend solo registra la marcha y esta terminal la imprime con la IP/puerto de cocina o la impresora local"
                        : "En modo monolítico la comanda siempre se imprime desde esta aplicación");
            }
            if (chkPorLimpiarMesas != null) {
                chkPorLimpiarMesas.setSelected(carga.estadoPorLimpiarMesas());
            }
            if (txtAlertaEsperaMin != null) {
                txtAlertaEsperaMin.setText(carga.alertaEsperaMin() != null ? carga.alertaEsperaMin() : "45");
            }
            if (txtAlertaCuentaMin != null) {
                txtAlertaCuentaMin.setText(carga.alertaCuentaMin() != null ? carga.alertaCuentaMin() : "15");
            }
            if (txtImpresoraCocinaIp != null) {
                txtImpresoraCocinaIp.setText(carga.impresoraCocinaIp() != null ? carga.impresoraCocinaIp() : "");
            }
            if (txtImpresoraCocinaPuerto != null) {
                txtImpresoraCocinaPuerto.setText(carga.impresoraCocinaPuerto() != null
                        ? carga.impresoraCocinaPuerto() : "9100");
            }
            imprimirComandaLocalActual = carga.imprimirComandaLocal();
            if (carga.destinoCocinaConfigurado()) {
                infraestructura.impresion.SpoolerCocinaTcp.configurarDestinoCocina(
                        carga.impresoraCocinaIp(), parsearPuertoCocinaSeguro(carga.impresoraCocinaPuerto()));
            } else {
                infraestructura.impresion.SpoolerCocinaTcp.limpiarDestinoCocina();
            }
            if (chkPantallaCocina != null) {
                chkPantallaCocina.setSelected(carga.pantallaCocinaHabilitada());
            }
            if (txtIndicacionesCocina != null) {
                txtIndicacionesCocina.setText(carga.indicacionesCocina() != null ? carga.indicacionesCocina() : "");
            }
            if (txtClienteDefaultNombre != null) {
                txtClienteDefaultNombre.setText(conf.getClienteDefaultNombre());
            }
            if (txtClienteDefaultDoc != null) {
                txtClienteDefaultDoc.setText(conf.getClienteDefaultDocumento());
            }
            if (spMesesRetencion != null) {
                int mesesSeguros = Math.clamp(conf.getMesesRetencionPedidos() > 0 ? conf.getMesesRetencionPedidos() : 24, 1, 600);
                spMesesRetencion.setValue(mesesSeguros);
            }
            if (cbImpresorasConfig != null) {
                refrescarImpresorasEnCombo(conf.getImpresoraTickets(), carga.impresoras());
            }
            if (conf.getImpresoraTickets() != null) {
                Servicio.ServicioImpresionTicket.setImpresoraGlobal(conf.getImpresoraTickets());
            }
            if (conf.getModoSalidaTickets() != null) {
                cambiarModoSalidaGlobal(conf.getModoSalidaTickets());
            }
            if (conf.getModoAtencion() != null) {
                sincronizarCombosModo(conf.getModoAtencion());
            }
            modoCobroActual = com.restaurante.shared.config.CatalogoConfiguracionOperativa
                    .normalizarModoCobro(carga.modoCobro(), false);
            if (cbModoCobroConfig != null) {
                cbModoCobroConfig.setSelectedIndex(indiceModoCobro(modoCobroActual));
            }
        } finally {
            cargandoConfigProgramaticamente = false;
        }
        actualizarNombreRestaurante(conf.getNombre());
        actualizarLogoEIcono(conf.getLogoPath());
        if (carga.estadoTasa() != null) {
            var estado = carga.estadoTasa();
            aplicarEstadoTasaEnEdt(
                    estado.tasaDolar(),
                    estado.actualizadoEn() != null ? java.sql.Timestamp.from(estado.actualizadoEn()) : null,
                    estado.desactualizada());
        } else {
            actualizarEstadoTasaUI();
        }
        reintentarComandasRemotasPendientes(false);
    }

    public void actualizarNombreRestaurante(String nombre) {
        String texto = (nombre != null && !nombre.trim().isEmpty()) ? nombre.trim() : "Restaurante";
        if (jLabel38 != null) {
            jLabel38.setText(texto);
            jLabel38.setToolTipText(texto);
            int tamFuente = calcularTamanoBaseTitulo(texto);
            java.awt.Font fuenteTitulo = new java.awt.Font("Zilla Slab", java.awt.Font.BOLD | java.awt.Font.ITALIC, tamFuente);
            jLabel38.setFont(fuenteTitulo);
            jLabel38.putClientProperty("ui.tituloCompleto", texto);
            jLabel38.putClientProperty("ui.tamFuenteBaseTitulo", tamFuente);
            jLabel38.putClientProperty("escalaTexto.baseFont", fuenteTitulo);
            reacomodarComponentes();
        }
        String nombreUsuario = (usuarioActual != null && usuarioActual.getNombre() != null && !usuarioActual.getNombre().isBlank())
                ? usuarioActual.getNombre() : "Usuario";
        setTitle("Panel de Administración - " + nombreUsuario + " [" + texto + "]");
    }

    public javax.swing.JLabel getLabelTituloRestaurante() {
        return jLabel38;
    }

    private void seleccionarNuevoLogo() {
        if (!autorizar(PoliticaAcceso.Accion.EDITAR_CONFIGURACION)) return;
        javax.swing.JFileChooser selector = new javax.swing.JFileChooser();
        selector.setDialogTitle("Seleccionar Logo del Negocio");
        selector.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter(
                "Imágenes (*.png, *.jpg, *.jpeg)", "png", "jpg", "jpeg"));
        int resultado = selector.showOpenDialog(this);
        if (resultado == javax.swing.JFileChooser.APPROVE_OPTION) {
            java.io.File archivoSeleccionado = selector.getSelectedFile();
            if (archivoSeleccionado != null && archivoSeleccionado.isFile()) {
                if (adaptadorConfigHttp != null) {
                    String rutaPrevia = txtRutaLogo != null ? txtRutaLogo.getText() : null;
                    final java.io.File archivoFinal = archivoSeleccionado;
                    Servicio.ConcurrenciaServicio.ejecutarAsync(
                            () -> {
                                String rutaSrv = adaptadorConfigHttp.subirLogo(archivoFinal.toPath());
                                Image preview = leerImagenLocal(archivoFinal.toPath());
                                return new Object[]{rutaSrv, preview};
                            },
                            res -> {
                                String rutaServidor = (String) res[0];
                                java.awt.Image preview = (java.awt.Image) res[1];
                                if (txtRutaLogo != null && rutaServidor != null && !rutaServidor.isBlank()) {
                                    txtRutaLogo.setText(rutaServidor);
                                }
                                if (preview != null) {
                                    aplicarImagenLogo(preview);
                                } else {
                                    actualizarLogoEIcono(rutaServidor);
                                }
                                mostrarAvisoEnBanda("Logo subido al servidor; pulse Guardar para confirmar.");
                            },
                            ex -> {
                                actualizarLogoEIcono(rutaPrevia);
                                JOptionPane.showMessageDialog(this,
                                        "No se pudo subir el logo al servidor: " + ex.getMessage(),
                                        "Error al subir logo", JOptionPane.ERROR_MESSAGE);
                            }
                    );
                    return;
                }
                try {
                    java.nio.file.Path carpetaConfig = java.nio.file.Path.of("config");
                    java.nio.file.Files.createDirectories(carpetaConfig);
                    String nombreArchivo = archivoSeleccionado.getName();
                    String extension = nombreArchivo.contains(".")
                            ? nombreArchivo.substring(nombreArchivo.lastIndexOf(".")) : ".png";
                    java.nio.file.Path destino = carpetaConfig.resolve("logo_empresa" + extension);
                    java.nio.file.Files.copy(archivoSeleccionado.toPath(), destino,
                            java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                    String rutaGuardada = destino.toAbsolutePath().toString();
                    if (txtRutaLogo != null) {
                        txtRutaLogo.setText(rutaGuardada);
                    }
                    actualizarLogoEIcono(rutaGuardada);
                } catch (Exception ex) {
                    String rutaDirecta = archivoSeleccionado.getAbsolutePath();
                    if (txtRutaLogo != null) {
                        txtRutaLogo.setText(rutaDirecta);
                    }
                    actualizarLogoEIcono(rutaDirecta);
                }
            }
        }
    }

    public void actualizarLogoEIcono(String rutaPersonalizada) {
        Image imagenBase = null;
        if (rutaPersonalizada != null && !rutaPersonalizada.isBlank()) {
            java.nio.file.Path p = java.nio.file.Path.of(rutaPersonalizada);
            boolean forzarDescargaRemota = adaptadorConfigHttp != null
                    && !rutaPersonalizada.contains("logo_remoto_cache")
                    && !p.isAbsolute();
            if (!forzarDescargaRemota && java.nio.file.Files.isRegularFile(p)) {
                try {
                    imagenBase = new ImageIcon(p.toAbsolutePath().toString()).getImage();
                } catch (Exception ignored) {
                }
            } else if (adaptadorConfigHttp != null && !rutaPersonalizada.contains("logo_remoto_cache")) {
                Servicio.ConcurrenciaServicio.ejecutarAsync(
                        () -> {
                            java.nio.file.Path descargado = adaptadorConfigHttp.descargarLogoCacheado();
                            if (descargado == null || !java.nio.file.Files.isRegularFile(descargado)) {
                                return null;
                            }
                            return leerImagenLocal(descargado);
                        },
                        imgRemota -> {
                            if (imgRemota != null) {
                                aplicarImagenLogo(imgRemota);
                            }
                        },
                        ignored -> { }
                );
            }
        }
        if (imagenBase == null) {
            java.net.URL url = getClass().getResource("/Img/logo.png");
            if (url != null) {
                imagenBase = new ImageIcon(url).getImage();
            }
        }
        if (imagenBase != null) {
            aplicarImagenLogo(imagenBase);
        }
    }

    private static Image leerImagenLocal(java.nio.file.Path archivo) {
        if (archivo == null || !java.nio.file.Files.isRegularFile(archivo)) {
            return null;
        }
        try {
            return javax.imageio.ImageIO.read(archivo.toFile());
        } catch (Exception ignored) {
            return null;
        }
    }

    private void aplicarImagenLogo(Image imagenBase) {
        if (imagenBase == null) {
            return;
        }
        try {
            this.setIconImage(imagenBase);
        } catch (Exception ignored) {
        }
        if (labelLogo != null && labelLogo.getWidth() > 0 && labelLogo.getHeight() > 0) {
            Image escalada = imagenBase.getScaledInstance(labelLogo.getWidth(), labelLogo.getHeight(), Image.SCALE_SMOOTH);
            labelLogo.setIcon(new ImageIcon(escalada));
        }
        if (lblLogoPreview != null) {
            int w = Math.max(lblLogoPreview.getWidth(), 180);
            int h = Math.max(lblLogoPreview.getHeight(), 130);
            Image previa = imagenBase.getScaledInstance(w, h, Image.SCALE_SMOOTH);
            lblLogoPreview.setIcon(new ImageIcon(previa));
        }
    }

    private void initDashboardYClientes() {
        panelDashboard = new javax.swing.JPanel(new java.awt.BorderLayout(8, 8));
        panelDashboard.setBackground(new java.awt.Color(245, 247, 250));
        panelDashboard.setBorder(javax.swing.BorderFactory.createEmptyBorder(8, 12, 8, 12));

        // 1. Barra Superior con Título Compacto y Botones de Acción
        javax.swing.JPanel pnlHeader = new javax.swing.JPanel(new java.awt.BorderLayout(10, 0));
        pnlHeader.setOpaque(false);
        javax.swing.JLabel lblTituloDash = new javax.swing.JLabel("Control & Métricas");
        lblTituloDash.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 16));
        lblTituloDash.setForeground(new java.awt.Color(20, 40, 80));
        pnlHeader.add(lblTituloDash, java.awt.BorderLayout.WEST);

        javax.swing.JPanel pnlAccionesDash = new javax.swing.JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.RIGHT, 6, 0));
        pnlAccionesDash.setOpaque(false);

        javax.swing.JButton btnCierreXDash = new javax.swing.JButton("Corte X");
        btnCierreXDash.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        btnCierreXDash.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        java.net.URL urlPrintDash = getClass().getResource("/Img/print.png");
        if (urlPrintDash != null) btnCierreXDash.setIcon(new javax.swing.ImageIcon(urlPrintDash));
        btnCierreXDash.setToolTipText("Generar e imprimir Cierre Parcial de Caja (Corte X)");
        btnCierreXDash.addActionListener(e -> solicitarCierreCaja(Modelo.CierreCaja.TipoCierre.PARCIAL));
        pnlAccionesDash.add(btnCierreXDash);

        javax.swing.JButton btnCierreZDash = new javax.swing.JButton("Corte Z");
        btnCierreZDash.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        btnCierreZDash.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        if (urlPrintDash != null) btnCierreZDash.setIcon(new javax.swing.ImageIcon(urlPrintDash));
        btnCierreZDash.setToolTipText("Generar e imprimir Cierre Total definitivo de la jornada (Corte Z)");
        btnCierreZDash.addActionListener(e -> solicitarCierreCaja(Modelo.CierreCaja.TipoCierre.TOTAL));
        pnlAccionesDash.add(btnCierreZDash);

        javax.swing.JButton btnLogsDash = new javax.swing.JButton("Logs");
        btnLogsDash.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        btnLogsDash.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        java.net.URL urlLogsDash = getClass().getResource("/Img/lupa.png");
        if (urlLogsDash != null) btnLogsDash.setIcon(new javax.swing.ImageIcon(urlLogsDash));
        btnLogsDash.setToolTipText("Consultar los logs del día, errores SQL y eventos de carga");
        btnLogsDash.addActionListener(e -> mostrarDialogoLogsDelDia());
        pnlAccionesDash.add(btnLogsDash);

        javax.swing.JButton btnRefrescar = new javax.swing.JButton("Actualizar");
        btnRefrescar.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        btnRefrescar.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        java.net.URL urlRefresh = getClass().getResource("/Img/Actualizar (2).png");
        if (urlRefresh != null) {
            btnRefrescar.setIcon(new javax.swing.ImageIcon(urlRefresh));
        }
        btnRefrescar.setToolTipText("Actualizar métricas y datos del Dashboard");
        btnRefrescar.addActionListener(e -> cargarDashboardYClientes());
        pnlAccionesDash.add(btnRefrescar);

        javax.swing.JButton btnPdfDashboard = new javax.swing.JButton("Informe PDF");
        btnPdfDashboard.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        btnPdfDashboard.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        btnPdfDashboard.setToolTipText("Generar y abrir informe gerencial en PDF");
        btnPdfDashboard.addActionListener(e -> exportarInformeDashboardPdfAsync(btnPdfDashboard));
        pnlAccionesDash.add(btnPdfDashboard);

        pnlHeader.add(pnlAccionesDash, java.awt.BorderLayout.EAST);
        panelDashboard.add(pnlHeader, java.awt.BorderLayout.NORTH);

        // 2. Tarjetas KPI en Grid 2x2 (+10% de altura para mayor holgura)
        javax.swing.JPanel pnlKpis = new javax.swing.JPanel(new java.awt.GridLayout(2, 2, 14, 10));
        pnlKpis.setOpaque(false);
        pnlKpis.setPreferredSize(new java.awt.Dimension(1000, 300));
        pnlKpis.setMinimumSize(new java.awt.Dimension(800, 265));

        lblVentasHoy = new javax.swing.JLabel("Cargando...", javax.swing.SwingConstants.CENTER);
        lblTicketPromedio = new javax.swing.JLabel("Cargando...", javax.swing.SwingConstants.CENTER);
        lblVentasHistoricas = new javax.swing.JLabel("Cargando...", javax.swing.SwingConstants.CENTER);
        lblClientesYMesas = new javax.swing.JLabel("Cargando...", javax.swing.SwingConstants.CENTER);

        // Fila 1: Ventas Hoy y Ticket Promedio
        pnlKpis.add(crearCardKpi("VENTAS HOY", lblVentasHoy, new java.awt.Color(230, 248, 235), new java.awt.Color(40, 167, 69)));
        pnlKpis.add(crearCardKpi("TICKET PROMEDIO", lblTicketPromedio, new java.awt.Color(235, 245, 255), new java.awt.Color(0, 123, 255)));

        // Fila 2: Ventas Totales y Clientes y Actividad (debajo de Fila 1)
        pnlKpis.add(crearCardKpi("VENTAS TOTALES", lblVentasHistoricas, new java.awt.Color(255, 245, 230), new java.awt.Color(253, 126, 20)));
        pnlKpis.add(crearCardKpi("CLIENTES Y ACTIVIDAD", lblClientesYMesas, new java.awt.Color(245, 235, 255), new java.awt.Color(111, 66, 193)));

        // 2.1 Franja: Resumen de Ventas (USD / Bs / métodos de pago)
        javax.swing.JPanel pnlResumen = new javax.swing.JPanel(new java.awt.BorderLayout(8, 4));
        pnlResumen.setBackground(java.awt.Color.WHITE);
        pnlResumen.setBorder(javax.swing.BorderFactory.createTitledBorder(
                javax.swing.BorderFactory.createLineBorder(new java.awt.Color(200, 200, 200)),
                "Resumen de Ventas por Período",
                javax.swing.border.TitledBorder.DEFAULT_JUSTIFICATION,
                javax.swing.border.TitledBorder.DEFAULT_POSITION,
                new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 13),
                new java.awt.Color(40, 40, 40)));

        javax.swing.JPanel pnlControlesResumen = new javax.swing.JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 6, 4));
        pnlControlesResumen.setOpaque(false);
        String[] etiquetasRapidas = {"Hoy", "Ayer", "7 días", "Este mes"};
        for (int i = 0; i < etiquetasRapidas.length; i++) {
            final int idxRango = i;
            javax.swing.JButton btnRapido = new javax.swing.JButton(etiquetasRapidas[i]);
            btnRapido.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 11));
            btnRapido.setFocusable(false);
            btnRapido.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
            btnRapido.addActionListener(e -> {
                if (comboRangoResumen.getSelectedIndex() != idxRango) {
                    comboRangoResumen.setSelectedIndex(idxRango);
                } else {
                    cargarResumenVentas();
                }
            });
            pnlControlesResumen.add(btnRapido);
        }
        pnlControlesResumen.add(new javax.swing.JLabel("Período:"));
        comboRangoResumen = new javax.swing.JComboBox<>(new String[]{"Hoy", "Ayer", "Últimos 7 días", "Este mes", "Personalizado"});
        comboRangoResumen.addActionListener(e -> {
            actualizarVisibilidadFechasResumen();
            if (comboRangoResumen.getSelectedIndex() != 4 && panelDashboard != null && panelDashboard.isShowing()) {
                cargarResumenVentas();
            }
        });
        pnlControlesResumen.add(comboRangoResumen);
        lblDesdeResumen = new javax.swing.JLabel("Desde:");
        pnlControlesResumen.add(lblDesdeResumen);
        spinnerDesdeResumen = crearSpinnerFechaResumen(java.time.LocalDate.now());
        pnlControlesResumen.add(spinnerDesdeResumen);
        lblHastaResumen = new javax.swing.JLabel("Hasta:");
        pnlControlesResumen.add(lblHastaResumen);
        spinnerHastaResumen = crearSpinnerFechaResumen(java.time.LocalDate.now());
        pnlControlesResumen.add(spinnerHastaResumen);
        btnVerResumen = new javax.swing.JButton("Ver");
        btnVerResumen.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 11));
        btnVerResumen.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        btnVerResumen.addActionListener(e -> cargarResumenVentas());
        pnlControlesResumen.add(btnVerResumen);
        btnPdfResumen = new javax.swing.JButton("PDF");
        btnPdfResumen.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 11));
        btnPdfResumen.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        btnPdfResumen.setToolTipText("Genera el PDF informativo (no fiscal) del resumen");
        btnPdfResumen.addActionListener(e -> exportarPdfResumenVentas());
        pnlControlesResumen.add(btnPdfResumen);
        javax.swing.JButton btnVentasPorProducto = new javax.swing.JButton("Por Producto");
        btnVentasPorProducto.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 11));
        btnVentasPorProducto.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        btnVentasPorProducto.setToolTipText("Ventas consolidadas por producto (Hoy, Esta semana, Este mes, Este año)");
        btnVentasPorProducto.addActionListener(e -> {
            String usuarioEmisor = (LabelVendedor != null && LabelVendedor.getText() != null && !LabelVendedor.getText().isBlank())
                    ? LabelVendedor.getText().trim() : "Administrador";
            DialogoVentasPorProducto dlg = new DialogoVentasPorProducto(this, adaptadorOperacionHttp, usuarioEmisor,
                    idUsuarioActualParaPreferencias(), crearPreferenciasTablaActivo());
            dlg.setVisible(true);
        });
        pnlControlesResumen.add(btnVentasPorProducto);
        pnlResumen.add(pnlControlesResumen, java.awt.BorderLayout.NORTH);

        javax.swing.JPanel pnlTarjetasResumen = new javax.swing.JPanel(new java.awt.GridLayout(2, 1, 6, 8));
        pnlTarjetasResumen.setOpaque(false);
        pnlTarjetasResumen.setPreferredSize(new java.awt.Dimension(340, 160));
        lblResumenUsd = new javax.swing.JLabel("Pulsa Ver para calcular", javax.swing.SwingConstants.CENTER);
        lblResumenBs = new javax.swing.JLabel("Pulsa Ver para calcular", javax.swing.SwingConstants.CENTER);
        pnlTarjetasResumen.add(crearCardKpi("VENTAS DEL PERÍODO (USD)", lblResumenUsd, new java.awt.Color(230, 248, 235), new java.awt.Color(40, 167, 69)));
        pnlTarjetasResumen.add(crearCardKpi("VENTAS DEL PERÍODO (Bs.)", lblResumenBs, new java.awt.Color(225, 242, 244), new java.awt.Color(0, 123, 255)));

        tableMetodosResumen = new javax.swing.JTable(new javax.swing.table.DefaultTableModel(
                new Object[][]{}, new String[]{"Método", "Pagos", "USD ($)", "Bs.", "%"}
        ) {
            @Override
            public boolean isCellEditable(int r, int c) { return false; }
        });
        tableMetodosResumen.setRowHeight(25);
        configurarTablaIndividual(tableMetodosResumen);
        configurarColumnasProporcionales(tableMetodosResumen,
                new int[]{120, 60, 90, 110, 60},
                new int[]{180, 90, 120, 140, 80},
                new int[]{-1, 110, 150, 180, 100});
        javax.swing.JScrollPane scrollMetodosResumen = new javax.swing.JScrollPane(tableMetodosResumen);
        scrollMetodosResumen.setHorizontalScrollBarPolicy(javax.swing.JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        scrollMetodosResumen.setVerticalScrollBarPolicy(javax.swing.JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED);
        scrollMetodosResumen.getVerticalScrollBar().setUnitIncrement(16);

        javax.swing.JPanel pnlCuerpoResumen = new javax.swing.JPanel(new java.awt.BorderLayout(10, 4));
        pnlCuerpoResumen.setOpaque(false);
        pnlCuerpoResumen.add(scrollMetodosResumen, java.awt.BorderLayout.CENTER);
        pnlCuerpoResumen.add(pnlTarjetasResumen, java.awt.BorderLayout.EAST);
        pnlResumen.add(pnlCuerpoResumen, java.awt.BorderLayout.CENTER);
        actualizarVisibilidadFechasResumen();

        // SUB-TAB 1: Ventas & Métricas
        javax.swing.JPanel pnlTabVentas = new javax.swing.JPanel(new java.awt.BorderLayout(8, 10));
        pnlTabVentas.setOpaque(false);
        pnlTabVentas.setBorder(javax.swing.BorderFactory.createEmptyBorder(8, 6, 8, 6));
        pnlTabVentas.add(pnlKpis, java.awt.BorderLayout.NORTH);
        pnlTabVentas.add(pnlResumen, java.awt.BorderLayout.CENTER);

        // SUB-TAB 2: Directorio de Clientes y Facturas
        javax.swing.JPanel pnlTabClientes = new javax.swing.JPanel(new java.awt.BorderLayout(5, 5));
        pnlTabClientes.setOpaque(false);
        pnlTabClientes.setBorder(javax.swing.BorderFactory.createEmptyBorder(6, 6, 6, 6));

        // Subpanel Clientes (Norte de Split)
        javax.swing.JPanel pnlClientes = new javax.swing.JPanel(new java.awt.BorderLayout(5, 5));
        pnlClientes.setBackground(java.awt.Color.WHITE);
        pnlClientes.setBorder(javax.swing.BorderFactory.createTitledBorder(
                javax.swing.BorderFactory.createLineBorder(new java.awt.Color(200, 200, 200)),
                "Búsqueda y Directorio de Clientes",
                javax.swing.border.TitledBorder.DEFAULT_JUSTIFICATION,
                javax.swing.border.TitledBorder.DEFAULT_POSITION,
                new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 13),
                new java.awt.Color(40, 40, 40)));

        javax.swing.JPanel pnlBarraBuscar = new javax.swing.JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 8, 4));
        pnlBarraBuscar.setOpaque(false);
        pnlBarraBuscar.add(new javax.swing.JLabel("Buscar por Nombre o Cédula/RIF:"));
        txtBuscarCliente = new javax.swing.JTextField(22);
        txtBuscarCliente.addActionListener(e -> buscarYListarClientes(txtBuscarCliente.getText().trim()));
        pnlBarraBuscar.add(txtBuscarCliente);

        javax.swing.JButton btnBuscar = new javax.swing.JButton("Buscar");
        java.net.URL urlLupa = getClass().getResource("/Img/lupa.png");
        if (urlLupa != null) btnBuscar.setIcon(new javax.swing.ImageIcon(urlLupa));
        btnBuscar.addActionListener(e -> buscarYListarClientes(txtBuscarCliente.getText().trim()));
        pnlBarraBuscar.add(btnBuscar);

        javax.swing.JButton btnTodos = new javax.swing.JButton("Todos");
        btnTodos.addActionListener(e -> { txtBuscarCliente.setText(""); buscarYListarClientes(""); });
        pnlBarraBuscar.add(btnTodos);

        javax.swing.JButton btnVerFacCli = new javax.swing.JButton("Ver Facturas");
        btnVerFacCli.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 11));
        btnVerFacCli.addActionListener(e -> cargarFacturasClienteSeleccionado());
        pnlBarraBuscar.add(btnVerFacCli);

        pnlClientes.add(pnlBarraBuscar, java.awt.BorderLayout.NORTH);

        tableClientes = new javax.swing.JTable(new javax.swing.table.DefaultTableModel(
                new Object[][]{}, new String[]{"Cédula / RIF", "Nombre", "Teléfono", "Facturas", "Total ($)", "Total (Bs.)"}
        ) {
            @Override
            public boolean isCellEditable(int r, int c) { return false; }
        });
        tableClientes.setRowHeight(25);
        tableClientes.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                cargarFacturasClienteSeleccionado();
            }
        });
        javax.swing.JScrollPane scrollClientes = new javax.swing.JScrollPane(tableClientes);
        scrollClientes.setHorizontalScrollBarPolicy(javax.swing.JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        scrollClientes.setVerticalScrollBarPolicy(javax.swing.JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED);
        scrollClientes.getVerticalScrollBar().setUnitIncrement(16);
        pnlClientes.add(scrollClientes, java.awt.BorderLayout.CENTER);
        configurarTablaIndividual(tableClientes);
        configurarColumnasProporcionales(tableClientes,
                new int[]{100, 140, 100, 70, 90, 90},
                new int[]{120, 260, 120, 80, 110, 130},
                new int[]{160, -1, 160, 100, 150, 180});

        // Subpanel Facturas del Cliente (Sur de Split)
        javax.swing.JPanel pnlFacturas = new javax.swing.JPanel(new java.awt.BorderLayout(5, 5));
        pnlFacturas.setBackground(java.awt.Color.WHITE);
        pnlFacturas.setBorder(javax.swing.BorderFactory.createTitledBorder(
                javax.swing.BorderFactory.createLineBorder(new java.awt.Color(200, 200, 200)),
                "Facturas del Cliente (Desde la más reciente en adelante)",
                javax.swing.border.TitledBorder.DEFAULT_JUSTIFICATION,
                javax.swing.border.TitledBorder.DEFAULT_POSITION,
                new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 13),
                new java.awt.Color(0, 102, 153)));

        javax.swing.JPanel pnlBarraFacturas = new javax.swing.JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.RIGHT, 8, 4));
        pnlBarraFacturas.setOpaque(false);

        cbModoSalidaClientes = new javax.swing.JComboBox<>(Modelo.ModoSalidaTicket.values());
        cbModoSalidaClientes.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 12));
        cbModoSalidaClientes.setToolTipText("Modo de salida del comprobante para clientes");
        cbModoSalidaClientes.addActionListener(e -> {
            if (!sincronizandoModoSalida && cbModoSalidaClientes.getSelectedItem() instanceof Modelo.ModoSalidaTicket m) {
                cambiarModoSalidaGlobal(m);
            }
        });
        javax.swing.JLabel lblSalidaCli = new javax.swing.JLabel("Salida:");
        lblSalidaCli.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        pnlBarraFacturas.add(lblSalidaCli);
        pnlBarraFacturas.add(cbModoSalidaClientes);

        javax.swing.JButton btnPrevisualizarFacturaCliente = new javax.swing.JButton("Previsualizar Factura");
        btnPrevisualizarFacturaCliente.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        btnPrevisualizarFacturaCliente.setToolTipText("Pre-visualizar ticket en pantalla sin imprimir directo (opcional)");
        btnPrevisualizarFacturaCliente.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        if (urlLupa != null) btnPrevisualizarFacturaCliente.setIcon(new javax.swing.ImageIcon(urlLupa));
        btnPrevisualizarFacturaCliente.addActionListener(e -> previsualizarFacturaClienteSeleccionada());
        pnlBarraFacturas.add(btnPrevisualizarFacturaCliente);

        javax.swing.JButton btnReimprimirPdf = new javax.swing.JButton("Ver / Reimprimir PDF Factura");
        btnReimprimirPdf.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        java.net.URL urlPdf = getClass().getResource("/Img/pdf.png");
        if (urlPdf != null) btnReimprimirPdf.setIcon(new javax.swing.ImageIcon(urlPdf));
        btnReimprimirPdf.addActionListener(e -> reimprimirFacturaClienteSeleccionada());
        pnlBarraFacturas.add(btnReimprimirPdf);
        pnlFacturas.add(pnlBarraFacturas, java.awt.BorderLayout.NORTH);

        tableFacturasCliente = new javax.swing.JTable(new javax.swing.table.DefaultTableModel(
                new Object[][]{}, new String[]{"N° Factura", "Fecha", "Sala", "Mesa", "Total ($)", "Total (Bs.)", "Atendido Por", "Estado"}
        ) {
            @Override
            public boolean isCellEditable(int r, int c) { return false; }
        });
        tableFacturasCliente.setRowHeight(25);
        javax.swing.JScrollPane scrollFacturas = new javax.swing.JScrollPane(tableFacturasCliente);
        scrollFacturas.setHorizontalScrollBarPolicy(javax.swing.JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        scrollFacturas.setVerticalScrollBarPolicy(javax.swing.JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED);
        scrollFacturas.getVerticalScrollBar().setUnitIncrement(16);
        pnlFacturas.add(scrollFacturas, java.awt.BorderLayout.CENTER);
        configurarTablaIndividual(tableFacturasCliente);
        configurarColumnasProporcionales(tableFacturasCliente,
                new int[]{80, 120, 90, 60, 90, 110, 120, 85},
                new int[]{90, 150, 120, 70, 110, 130, 160, 100},
                new int[]{120, 180, 160, 90, 140, 160, -1, 130});

        javax.swing.JSplitPane splitClientes = new javax.swing.JSplitPane(javax.swing.JSplitPane.VERTICAL_SPLIT, pnlClientes, pnlFacturas);
        splitClientes.setDividerLocation(280);
        splitClientes.setResizeWeight(0.5);
        splitClientes.setContinuousLayout(true);
        splitClientes.setOneTouchExpandable(true);
        splitClientes.setOpaque(false);
        pnlTabClientes.add(splitClientes, java.awt.BorderLayout.CENTER);

        // SUB-TAB 3: Rendimiento y Atención (Top Platos y Mesoneros)
        javax.swing.JPanel pnlTabRendimiento = new javax.swing.JPanel(new java.awt.BorderLayout(5, 5));
        pnlTabRendimiento.setOpaque(false);
        pnlTabRendimiento.setBorder(javax.swing.BorderFactory.createEmptyBorder(6, 6, 6, 6));

        tabLeftDashboard = new javax.swing.JTabbedPane();
        tabLeftDashboard.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));

        javax.swing.JPanel pnlTopPlatos = new javax.swing.JPanel(new java.awt.BorderLayout(10, 8));
        pnlTopPlatos.setBackground(java.awt.Color.WHITE);
        pnlTopPlatos.setBorder(javax.swing.BorderFactory.createTitledBorder(
                javax.swing.BorderFactory.createLineBorder(new java.awt.Color(200, 200, 200)),
                "Top Platos Más Vendidos",
                javax.swing.border.TitledBorder.DEFAULT_JUSTIFICATION,
                javax.swing.border.TitledBorder.DEFAULT_POSITION,
                new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 13),
                new java.awt.Color(40, 40, 40)));

        tableTopPlatos = new javax.swing.JTable(new javax.swing.table.DefaultTableModel(
                new Object[][]{}, new String[]{"Plato", "Cant.", "Total ($)", "Total (Bs.)"}
        ) {
            @Override
            public boolean isCellEditable(int r, int c) { return false; }
        });
        tableTopPlatos.setRowHeight(25);
        javax.swing.JScrollPane scrollTopPlatos = new javax.swing.JScrollPane(tableTopPlatos);
        scrollTopPlatos.setHorizontalScrollBarPolicy(javax.swing.JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        scrollTopPlatos.setVerticalScrollBarPolicy(javax.swing.JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED);
        scrollTopPlatos.getVerticalScrollBar().setUnitIncrement(16);
        pnlTopPlatos.add(scrollTopPlatos, java.awt.BorderLayout.CENTER);
        configurarTablaIndividual(tableTopPlatos);
        configurarColumnasProporcionales(tableTopPlatos,
                new int[]{120, 50, 80, 80},
                new int[]{320, 95, 125, 145},
                new int[]{-1, 130, 160, 180});

        javax.swing.JPanel pnlKpisTopPlatos = new javax.swing.JPanel(new java.awt.GridLayout(3, 1, 8, 8));
        pnlKpisTopPlatos.setOpaque(false);
        pnlKpisTopPlatos.setPreferredSize(new java.awt.Dimension(320, 0));
        lblTopPlatoEstrella = new javax.swing.JLabel("Calculando...", javax.swing.SwingConstants.CENTER);
        lblTopPlatosTotalUsd = new javax.swing.JLabel("Calculando...", javax.swing.SwingConstants.CENTER);
        lblTopPlatosUnidades = new javax.swing.JLabel("Calculando...", javax.swing.SwingConstants.CENTER);
        pnlKpisTopPlatos.add(crearCardKpi("PLATO ESTRELLA", lblTopPlatoEstrella, new java.awt.Color(255, 248, 235), new java.awt.Color(230, 126, 34)));
        pnlKpisTopPlatos.add(crearCardKpi("INGRESOS TOP PLATOS", lblTopPlatosTotalUsd, new java.awt.Color(235, 248, 240), new java.awt.Color(40, 167, 69)));
        pnlKpisTopPlatos.add(crearCardKpi("UNIDADES DESPACHADAS", lblTopPlatosUnidades, new java.awt.Color(238, 245, 255), new java.awt.Color(0, 123, 255)));
        
        javax.swing.JScrollPane scrollKpisTop = new javax.swing.JScrollPane(pnlKpisTopPlatos);
        scrollKpisTop.setBorder(null);
        scrollKpisTop.setOpaque(false);
        scrollKpisTop.getViewport().setOpaque(false);
        scrollKpisTop.setHorizontalScrollBarPolicy(javax.swing.JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scrollKpisTop.setVerticalScrollBarPolicy(javax.swing.JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED);
        scrollKpisTop.getVerticalScrollBar().setUnitIncrement(16);
        pnlTopPlatos.add(scrollKpisTop, java.awt.BorderLayout.EAST);
        tabLeftDashboard.addTab("Top Platos",
                IconosSistema.icono(IconosSistema.Tipo.PLATO, 16, IconosSistema.TEAL_MARCA),
                pnlTopPlatos);

        javax.swing.JPanel pnlMesonerosDashboard = new javax.swing.JPanel(new java.awt.BorderLayout(10, 8));
        pnlMesonerosDashboard.setBackground(java.awt.Color.WHITE);
        pnlMesonerosDashboard.setBorder(javax.swing.BorderFactory.createTitledBorder(
                javax.swing.BorderFactory.createLineBorder(new java.awt.Color(200, 200, 200)),
                "Atención por Mesonero",
                javax.swing.border.TitledBorder.DEFAULT_JUSTIFICATION,
                javax.swing.border.TitledBorder.DEFAULT_POSITION,
                new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 13),
                new java.awt.Color(40, 40, 40)));

        tableMesonerosDashboard = new javax.swing.JTable(new javax.swing.table.DefaultTableModel(
                new Object[][]{}, new String[]{"Mesonero / Atención", "Pedidos", "Total ($)", "Total (Bs.)"}
        ) {
            @Override
            public boolean isCellEditable(int r, int c) { return false; }
        });
        tableMesonerosDashboard.setRowHeight(25);
        javax.swing.JScrollPane scrollMesoneros = new javax.swing.JScrollPane(tableMesonerosDashboard);
        scrollMesoneros.setHorizontalScrollBarPolicy(javax.swing.JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        scrollMesoneros.setVerticalScrollBarPolicy(javax.swing.JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED);
        scrollMesoneros.getVerticalScrollBar().setUnitIncrement(16);
        pnlMesonerosDashboard.add(scrollMesoneros, java.awt.BorderLayout.CENTER);
        configurarTablaIndividual(tableMesonerosDashboard);
        configurarColumnasProporcionales(tableMesonerosDashboard,
                new int[]{120, 70, 80, 80},
                new int[]{320, 95, 125, 145},
                new int[]{-1, 130, 160, 180});

        javax.swing.JPanel pnlKpisMesoneros = new javax.swing.JPanel(new java.awt.GridLayout(3, 1, 8, 8));
        pnlKpisMesoneros.setOpaque(false);
        pnlKpisMesoneros.setPreferredSize(new java.awt.Dimension(320, 0));
        lblTopMesoneroDestacado = new javax.swing.JLabel("Calculando...", javax.swing.SwingConstants.CENTER);
        lblMesonerosTotalUsd = new javax.swing.JLabel("Calculando...", javax.swing.SwingConstants.CENTER);
        lblMesonerosTotalPedidos = new javax.swing.JLabel("Calculando...", javax.swing.SwingConstants.CENTER);
        pnlKpisMesoneros.add(crearCardKpi("MESONERO DESTACADO", lblTopMesoneroDestacado, new java.awt.Color(248, 238, 255), new java.awt.Color(111, 66, 193)));
        pnlKpisMesoneros.add(crearCardKpi("TOTAL VENTAS POR EQUIPO", lblMesonerosTotalUsd, new java.awt.Color(235, 248, 240), new java.awt.Color(40, 167, 69)));
        pnlKpisMesoneros.add(crearCardKpi("TOTAL PEDIDOS ATENDIDOS", lblMesonerosTotalPedidos, new java.awt.Color(238, 245, 255), new java.awt.Color(0, 123, 255)));

        javax.swing.JScrollPane scrollKpisMesoneros = new javax.swing.JScrollPane(pnlKpisMesoneros);
        scrollKpisMesoneros.setBorder(null);
        scrollKpisMesoneros.setOpaque(false);
        scrollKpisMesoneros.getViewport().setOpaque(false);
        scrollKpisMesoneros.setHorizontalScrollBarPolicy(javax.swing.JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scrollKpisMesoneros.setVerticalScrollBarPolicy(javax.swing.JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED);
        scrollKpisMesoneros.getVerticalScrollBar().setUnitIncrement(16);
        pnlMesonerosDashboard.add(scrollKpisMesoneros, java.awt.BorderLayout.EAST);
        tabLeftDashboard.addTab("Mesoneros",
                IconosSistema.icono(IconosSistema.Tipo.MESONERO, 16, IconosSistema.MORADO_CORTESIA),
                pnlMesonerosDashboard);

        pnlTabRendimiento.add(tabLeftDashboard, java.awt.BorderLayout.CENTER);

        // La persistencia de anchos del dashboard se registra una sola vez en
        // registrarPersistenciaAnchos() (incluye dash_metodos); aqui no se duplica.

        // Ensamble de Sub-Pestañas en tabDashboardInterno
        tabDashboardInterno = new javax.swing.JTabbedPane();
        tabDashboardInterno.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 13));
        tabDashboardInterno.addTab("Ventas y Métricas",
                IconosSistema.icono(IconosSistema.Tipo.DASHBOARD, 16, IconosSistema.VERDE_PRIMARIO),
                pnlTabVentas);
        tabDashboardInterno.addTab("Directorio de Clientes",
                IconosSistema.icono(IconosSistema.Tipo.CLIENTE, 16, IconosSistema.AZUL_PRIMARIO),
                pnlTabClientes);
        tabDashboardInterno.addTab("Rendimiento",
                IconosSistema.icono(IconosSistema.Tipo.AUDITORIA, 16, IconosSistema.MORADO_CORTESIA),
                pnlTabRendimiento);
        if (adaptadorOperacionHttp != null && politicaAcceso != null && politicaAcceso.esAdministrador()) {
            tabDashboardInterno.addTab("Informes",
                    IconosSistema.icono(IconosSistema.Tipo.LIBRO, 16, IconosSistema.TEAL_MARCA),
                    crearPanelInformes());
        }

        tabDashboardInterno.addChangeListener(e -> {
            int sel = tabDashboardInterno.getSelectedIndex();
            if (sel == 0) {
                cargarResumenVentas();
            } else if (sel == 1) {
                if (tableClientes != null && tableClientes.getRowCount() == 0) {
                    buscarYListarClientes("");
                }
            }
        });

        panelDashboard.add(tabDashboardInterno, java.awt.BorderLayout.CENTER);

        // Añadir Pestaña a jTabbedPane1
        jTabbedPane1.addTab("Dashboard", panelDashboard);

        // El boton Dashboard vive en el GroupLayout de la barra lateral (ver initComponents).
    }

    private javax.swing.JPanel crearCardKpi(String titulo, javax.swing.JLabel lblValor, java.awt.Color fondo, java.awt.Color borde) {
        javax.swing.JPanel card = new javax.swing.JPanel(new java.awt.BorderLayout(4, 4));
        card.setBackground(fondo);
        card.setBorder(javax.swing.BorderFactory.createCompoundBorder(
                javax.swing.BorderFactory.createLineBorder(borde, 2, true),
                javax.swing.BorderFactory.createEmptyBorder(6, 8, 6, 8)));
        javax.swing.JLabel lblT = new javax.swing.JLabel(titulo);
        lblT.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 11));
        lblT.setForeground(borde.darker());
        card.add(lblT, java.awt.BorderLayout.NORTH);
        if (lblValor != null) {
            lblValor.setVerticalAlignment(javax.swing.SwingConstants.CENTER);
            lblValor.setHorizontalAlignment(javax.swing.SwingConstants.CENTER);
            javax.swing.JPanel pnlCentro = new javax.swing.JPanel(new java.awt.BorderLayout());
            pnlCentro.setOpaque(false);
            pnlCentro.add(lblValor, java.awt.BorderLayout.CENTER);

            javax.swing.JScrollPane scroll = new javax.swing.JScrollPane(pnlCentro);
            scroll.setBorder(null);
            scroll.setOpaque(false);
            scroll.getViewport().setOpaque(false);
            scroll.setHorizontalScrollBarPolicy(javax.swing.JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
            scroll.setVerticalScrollBarPolicy(javax.swing.JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED);
            scroll.getVerticalScrollBar().setUnitIncrement(12);
            card.add(scroll, java.awt.BorderLayout.CENTER);
        }
        return card;
    }

    /** Panel con ancho máximo pero alto libre: el máximo sigue al alto preferido real (P4). */
    private static javax.swing.JPanel panelConAnchoMaximo(java.awt.LayoutManager layout, int maxW) {
        return new javax.swing.JPanel(layout) {
            @Override
            public java.awt.Dimension getMaximumSize() {
                return new java.awt.Dimension(maxW, Math.max(1, getPreferredSize().height));
            }
        };
    }

    private void initAcercaDe() {
        panelAcercaDe = new javax.swing.JPanel(new java.awt.BorderLayout());
        panelAcercaDe.setBackground(new java.awt.Color(245, 247, 250));

        javax.swing.JPanel pnlContenedor = new javax.swing.JPanel();
        pnlContenedor.setLayout(new javax.swing.BoxLayout(pnlContenedor, javax.swing.BoxLayout.Y_AXIS));
        pnlContenedor.setOpaque(false);
        pnlContenedor.setBorder(javax.swing.BorderFactory.createEmptyBorder(20, 30, 25, 30));

        // 1. Tarjeta Cabecera: Logo Profesional e Identidad Corporativa
        javax.swing.JPanel cardHero = panelConAnchoMaximo(new java.awt.BorderLayout(20, 15), 950);
        cardHero.setBackground(java.awt.Color.WHITE);
        cardHero.setBorder(javax.swing.BorderFactory.createCompoundBorder(
                javax.swing.BorderFactory.createLineBorder(new java.awt.Color(218, 224, 233), 1, true),
                javax.swing.BorderFactory.createEmptyBorder(20, 25, 20, 25)));
        cardHero.setAlignmentX(java.awt.Component.CENTER_ALIGNMENT);

        javax.swing.JLabel lblLogo = new javax.swing.JLabel();
        lblLogo.setHorizontalAlignment(javax.swing.SwingConstants.CENTER);
        java.net.URL urlLogo = Sistema.class.getResource("/Img/capip_logo.png");
        if (urlLogo != null) {
            javax.swing.ImageIcon raw = new javax.swing.ImageIcon(urlLogo);
            java.awt.Image scaled = raw.getImage().getScaledInstance(380, 95, java.awt.Image.SCALE_SMOOTH);
            lblLogo.setIcon(new javax.swing.ImageIcon(scaled));
        } else {
            lblLogo.setText("CAPIP SISTEMAS C.A.");
            lblLogo.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 22));
            lblLogo.setForeground(new java.awt.Color(11, 37, 69));
        }
        cardHero.add(lblLogo, java.awt.BorderLayout.WEST);

        javax.swing.JPanel pnlHeroInfo = new javax.swing.JPanel();
        pnlHeroInfo.setLayout(new javax.swing.BoxLayout(pnlHeroInfo, javax.swing.BoxLayout.Y_AXIS));
        pnlHeroInfo.setOpaque(false);

        javax.swing.JLabel lblAppTitulo = new javax.swing.JLabel("Restaurante 2026");
        lblAppTitulo.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 22));
        lblAppTitulo.setForeground(new java.awt.Color(20, 40, 80));

        javax.swing.JTextArea lblAppSubtitulo = AjusteTextoUi.crearTextoEnvolvente(
                "Sistema de Gestión Gastronómica & Punto de Venta (POS)",
                new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 13),
                new java.awt.Color(85, 96, 112));
        lblAppSubtitulo.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);

        javax.swing.JLabel lblVersion = new javax.swing.JLabel("Versión 2.0 LTS — Edición Empresarial (2026 - 2027)");
        lblVersion.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        lblVersion.setForeground(new java.awt.Color(0, 102, 102));

        pnlHeroInfo.add(lblAppTitulo);
        pnlHeroInfo.add(javax.swing.Box.createRigidArea(new java.awt.Dimension(0, 4)));
        pnlHeroInfo.add(lblAppSubtitulo);
        pnlHeroInfo.add(javax.swing.Box.createRigidArea(new java.awt.Dimension(0, 8)));
        pnlHeroInfo.add(lblVersion);

        cardHero.add(pnlHeroInfo, java.awt.BorderLayout.CENTER);
        pnlContenedor.add(cardHero);
        pnlContenedor.add(javax.swing.Box.createRigidArea(new java.awt.Dimension(0, 16)));

        // 2. Fila con dos tarjetas: Licencia Comercial y Contacto/Soporte
        javax.swing.JPanel pnlFilaMedia = panelConAnchoMaximo(new java.awt.GridLayout(1, 2, 16, 0), 950);
        pnlFilaMedia.setOpaque(false);
        pnlFilaMedia.setAlignmentX(java.awt.Component.CENTER_ALIGNMENT);

        // Tarjeta Licencia Comercial
        javax.swing.JPanel cardLicencia = new javax.swing.JPanel(new java.awt.BorderLayout(10, 12));
        cardLicencia.setBackground(java.awt.Color.WHITE);
        cardLicencia.setBorder(javax.swing.BorderFactory.createCompoundBorder(
                javax.swing.BorderFactory.createLineBorder(new java.awt.Color(218, 224, 233), 1, true),
                javax.swing.BorderFactory.createEmptyBorder(16, 20, 16, 20)));

        javax.swing.JPanel pnlLicenciaHeader = new javax.swing.JPanel(new WrapLayout(java.awt.FlowLayout.LEFT, 8, 4));
        pnlLicenciaHeader.setOpaque(false);
        javax.swing.JLabel lblLicenciaTitulo = new javax.swing.JLabel("Licencia de Software");
        lblLicenciaTitulo.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 15));
        lblLicenciaTitulo.setForeground(new java.awt.Color(20, 40, 80));

        javax.swing.JLabel badgeLicencia = new javax.swing.JLabel("  LICENCIA COMERCIAL  ");
        badgeLicencia.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 11));
        badgeLicencia.setOpaque(true);
        badgeLicencia.setBackground(new java.awt.Color(232, 245, 233));
        badgeLicencia.setForeground(new java.awt.Color(27, 94, 32));
        badgeLicencia.setBorder(javax.swing.BorderFactory.createLineBorder(new java.awt.Color(129, 199, 132), 1, true));

        pnlLicenciaHeader.add(lblLicenciaTitulo);
        pnlLicenciaHeader.add(badgeLicencia);
        cardLicencia.add(pnlLicenciaHeader, java.awt.BorderLayout.NORTH);

        javax.swing.JPanel pnlLicenciaDetalles = new javax.swing.JPanel();
        pnlLicenciaDetalles.setLayout(new javax.swing.BoxLayout(pnlLicenciaDetalles, javax.swing.BoxLayout.Y_AXIS));
        pnlLicenciaDetalles.setOpaque(false);

        javax.swing.JTextArea lblTitular = AjusteTextoUi.crearTextoEnvolvente(
                "Titular: CAPIP Sistemas C.A.",
                new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 12),
                new java.awt.Color(40, 40, 40));

        javax.swing.JTextArea lblDerechos = AjusteTextoUi.crearTextoEnvolvente(
                "Derechos Reservados: Todos los derechos reservados © 2026, 2027",
                new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 12),
                new java.awt.Color(40, 40, 40));

        javax.swing.JTextArea lblTipoLic = AjusteTextoUi.crearTextoEnvolvente(
                "Modalidad: Licencia Comercial",
                new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 12),
                new java.awt.Color(40, 40, 40));

        javax.swing.JLabel lblProteccionTit = new javax.swing.JLabel("Seguridad:");
        lblProteccionTit.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        lblProteccionTit.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 11));
        lblProteccionTit.setForeground(new java.awt.Color(100, 110, 120));
        javax.swing.JTextArea lblProteccion = AjusteTextoUi.crearTextoEnvolvente(
                "Criptografía asimétrica y verificación de integridad HMAC SHA-256.",
                new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 11),
                new java.awt.Color(100, 110, 120));

        pnlLicenciaDetalles.add(lblTitular);
        pnlLicenciaDetalles.add(javax.swing.Box.createRigidArea(new java.awt.Dimension(0, 6)));
        pnlLicenciaDetalles.add(lblDerechos);
        pnlLicenciaDetalles.add(javax.swing.Box.createRigidArea(new java.awt.Dimension(0, 6)));
        pnlLicenciaDetalles.add(lblTipoLic);
        pnlLicenciaDetalles.add(javax.swing.Box.createRigidArea(new java.awt.Dimension(0, 8)));
        pnlLicenciaDetalles.add(lblProteccionTit);
        pnlLicenciaDetalles.add(lblProteccion);

        cardLicencia.add(pnlLicenciaDetalles, java.awt.BorderLayout.CENTER);
        pnlFilaMedia.add(cardLicencia);

        // Tarjeta Contacto, Ventas y Soporte
        javax.swing.JPanel cardSoporte = new javax.swing.JPanel(new java.awt.BorderLayout(10, 12));
        cardSoporte.setBackground(java.awt.Color.WHITE);
        cardSoporte.setBorder(javax.swing.BorderFactory.createCompoundBorder(
                javax.swing.BorderFactory.createLineBorder(new java.awt.Color(218, 224, 233), 1, true),
                javax.swing.BorderFactory.createEmptyBorder(16, 20, 16, 20)));

        javax.swing.JLabel lblSoporteTitulo = new javax.swing.JLabel("Ventas y Soporte");
        lblSoporteTitulo.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 15));
        lblSoporteTitulo.setForeground(new java.awt.Color(20, 40, 80));
        cardSoporte.add(lblSoporteTitulo, java.awt.BorderLayout.NORTH);

        javax.swing.JPanel pnlSoporteDetalles = new javax.swing.JPanel();
        pnlSoporteDetalles.setLayout(new javax.swing.BoxLayout(pnlSoporteDetalles, javax.swing.BoxLayout.Y_AXIS));
        pnlSoporteDetalles.setOpaque(false);

        javax.swing.JLabel lblEmpresaNombre = new javax.swing.JLabel("CAPIP Sistemas C.A.");
        lblEmpresaNombre.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        lblEmpresaNombre.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 14));
        lblEmpresaNombre.setForeground(new java.awt.Color(11, 37, 69));

        javax.swing.JTextArea lblEmailTag = AjusteTextoUi.crearTextoEnvolvente(
                "Correo electrónico directo:",
                new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 12),
                new java.awt.Color(100, 110, 120));

        javax.swing.JTextArea lblEmailValor = AjusteTextoUi.crearTextoEnvolvente(
                "capipsistemas@gmail.com",
                new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 14),
                new java.awt.Color(11, 94, 215));

        javax.swing.JTextArea lblAtencion = AjusteTextoUi.crearTextoEnvolvente(
                "Ventas, soporte técnico, asesoría y nuevas terminales.",
                new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 11),
                new java.awt.Color(80, 80, 80));

        pnlSoporteDetalles.add(lblEmpresaNombre);
        pnlSoporteDetalles.add(javax.swing.Box.createRigidArea(new java.awt.Dimension(0, 4)));
        pnlSoporteDetalles.add(lblEmailTag);
        pnlSoporteDetalles.add(lblEmailValor);
        pnlSoporteDetalles.add(javax.swing.Box.createRigidArea(new java.awt.Dimension(0, 6)));
        pnlSoporteDetalles.add(lblAtencion);

        cardSoporte.add(pnlSoporteDetalles, java.awt.BorderLayout.CENTER);

        javax.swing.JPanel pnlBotonesSoporte = new javax.swing.JPanel(new WrapLayout(java.awt.FlowLayout.LEFT, 8, 4));
        pnlBotonesSoporte.setOpaque(false);

        javax.swing.JButton btnCopiarCorreo = new javax.swing.JButton("Copiar Correo");
        btnCopiarCorreo.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 11));
        btnCopiarCorreo.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        btnCopiarCorreo.setToolTipText("Copiar capipsistemas@gmail.com al portapapeles");
        AjusteTextoUi.ajustarBotonAlTexto(btnCopiarCorreo, 100, 34);
        btnCopiarCorreo.addActionListener(e -> {
            try {
                java.awt.datatransfer.StringSelection sel = new java.awt.datatransfer.StringSelection("capipsistemas@gmail.com");
                java.awt.Toolkit.getDefaultToolkit().getSystemClipboard().setContents(sel, null);
                javax.swing.JOptionPane.showMessageDialog(this,
                        "Correo 'capipsistemas@gmail.com' copiado al portapapeles con éxito.",
                        "Soporte CAPIP Sistemas", javax.swing.JOptionPane.INFORMATION_MESSAGE);
            } catch (Exception ex) {
                // Modo sin portapapeles o headless
            }
        });

        javax.swing.JButton btnContactar = new javax.swing.JButton("Escribir Correo");
        btnContactar.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 11));
        btnContactar.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        btnContactar.setToolTipText("Abrir cliente de correo predeterminado");
        AjusteTextoUi.ajustarBotonAlTexto(btnContactar, 100, 34);
        btnContactar.addActionListener(e -> {
            boolean enviado = false;
            try {
                if (java.awt.Desktop.isDesktopSupported() && java.awt.Desktop.getDesktop().isSupported(java.awt.Desktop.Action.MAIL)) {
                    java.awt.Desktop.getDesktop().mail(new java.net.URI("mailto:capipsistemas@gmail.com?subject=Contacto%20Restaurante%202026%20-%20Ventas%20y%20Soporte"));
                    enviado = true;
                }
            } catch (Exception ignored) {
            }
            if (!enviado) {
                try {
                    java.awt.datatransfer.StringSelection sel = new java.awt.datatransfer.StringSelection("capipsistemas@gmail.com");
                    java.awt.Toolkit.getDefaultToolkit().getSystemClipboard().setContents(sel, null);
                    javax.swing.JOptionPane.showMessageDialog(this,
                            "Correo 'capipsistemas@gmail.com' copiado al portapapeles.",
                            "Soporte CAPIP Sistemas", javax.swing.JOptionPane.INFORMATION_MESSAGE);
                } catch (Exception ignored) {
                }
            }
        });

        pnlBotonesSoporte.add(btnCopiarCorreo);
        pnlBotonesSoporte.add(btnContactar);
        cardSoporte.add(pnlBotonesSoporte, java.awt.BorderLayout.SOUTH);

        pnlFilaMedia.add(cardSoporte);
        pnlContenedor.add(pnlFilaMedia);
        pnlContenedor.add(javax.swing.Box.createRigidArea(new java.awt.Dimension(0, 16)));

        // 3. Tarjeta Inferior: Especificaciones Técnicas
        javax.swing.JPanel cardTecnico = panelConAnchoMaximo(new java.awt.BorderLayout(10, 10), 950);
        cardTecnico.setBackground(java.awt.Color.WHITE);
        cardTecnico.setBorder(javax.swing.BorderFactory.createCompoundBorder(
                javax.swing.BorderFactory.createLineBorder(new java.awt.Color(218, 224, 233), 1, true),
                javax.swing.BorderFactory.createEmptyBorder(16, 20, 16, 20)));
        cardTecnico.setAlignmentX(java.awt.Component.CENTER_ALIGNMENT);

        javax.swing.JLabel lblTecnicoTitulo = new javax.swing.JLabel("Arquitectura & Especificaciones Técnicas");
        lblTecnicoTitulo.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 14));
        lblTecnicoTitulo.setForeground(new java.awt.Color(20, 40, 80));
        cardTecnico.add(lblTecnicoTitulo, java.awt.BorderLayout.NORTH);

        javax.swing.JPanel pnlGridTecnico = new javax.swing.JPanel(new java.awt.GridLayout(2, 2, 14, 10));
        pnlGridTecnico.setOpaque(false);

        pnlGridTecnico.add(crearFichaInfoTecnica("Plataforma Runtime", "Java SE 21 LTS 64-Bit Enterprise OpenJDK"));
        pnlGridTecnico.add(crearFichaInfoTecnica("Motor de Datos", "MySQL 8.4 LTS Transaccional InnoDB"));
        pnlGridTecnico.add(crearFichaInfoTecnica("Seguridad & Cifrado", "Auditoría Encadenada SHA-256 + HMAC"));
        pnlGridTecnico.add(crearFichaInfoTecnica("Motor de Impresión", "iText 5 & PDFBox Vectorial POS Directo"));

        cardTecnico.add(pnlGridTecnico, java.awt.BorderLayout.CENTER);

        javax.swing.JLabel lblPieLegal = new javax.swing.JLabel("© 2026 - 2027 CAPIP Sistemas C.A. — Prohibida su copia o distribución no autorizada. Licencia Comercial.");
        lblPieLegal.setFont(new java.awt.Font("Segoe UI", java.awt.Font.ITALIC, 11));
        lblPieLegal.setForeground(new java.awt.Color(120, 130, 140));
        lblPieLegal.setHorizontalAlignment(javax.swing.SwingConstants.CENTER);
        AjusteTextoUi.marcarTruncadoIntencional(lblPieLegal);
        cardTecnico.add(lblPieLegal, java.awt.BorderLayout.SOUTH);

        pnlContenedor.add(cardTecnico);
        pnlContenedor.add(javax.swing.Box.createRigidArea(new java.awt.Dimension(0, 16)));

        // 4. Tarjeta Conexión Móvil / Tablet (redacción clara estilo ASD-STE100)
        String ipServidor = infraestructura.api.ServidorRestTablets.obtenerIpLocal();
        String puertoApiRaw = System.getProperty("API_PORT", System.getenv("API_PORT"));
        String puertoApi = (puertoApiRaw != null && puertoApiRaw.trim().matches("\\d+")) ? puertoApiRaw.trim() : "8080";
        String urlMovilBase = "http://" + ipServidor + ":" + puertoApi + "/";

        javax.swing.JPanel cardMovil = panelConAnchoMaximo(new java.awt.BorderLayout(10, 10), 950);
        cardMovil.setBackground(java.awt.Color.WHITE);
        cardMovil.setBorder(javax.swing.BorderFactory.createCompoundBorder(
                javax.swing.BorderFactory.createLineBorder(new java.awt.Color(218, 224, 233), 1, true),
                javax.swing.BorderFactory.createEmptyBorder(16, 20, 16, 20)));
        cardMovil.setAlignmentX(java.awt.Component.CENTER_ALIGNMENT);

        javax.swing.JLabel lblMovilTitulo = new javax.swing.JLabel("Conexión desde Teléfono o Tablet (Wi-Fi)");
        lblMovilTitulo.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 14));
        lblMovilTitulo.setForeground(new java.awt.Color(20, 40, 80));
        cardMovil.add(lblMovilTitulo, java.awt.BorderLayout.NORTH);

        String guiaMovil = "1. Conecte la laptop y el teléfono a la misma red Wi-Fi.\n"
                + "Si no hay Wi-Fi: active Zona Wi-Fi (Hotspot) en la laptop o en el teléfono y conecte el otro equipo.\n"
                + "2. Inicie el servidor del sistema en la laptop.\n"
                + "3. Abra el navegador web en el teléfono o la tablet.\n"
                + "4. Escriba una de estas direcciones:\n"
                + "• Comandera (Mesoneros): " + urlMovilBase + "\n"
                + "• Cocina (KDS): " + urlMovilBase + "cocina\n"
                + "• Gerencia: " + urlMovilBase + "gerencia\n"
                + "5. Ingrese su usuario o PIN de mesonero.\n"
                + "Nota: Si el teléfono no conecta, permita el puerto TCP " + puertoApi + " en el Firewall de Windows.";
        javax.swing.JTextArea lblGuiaMovil = AjusteTextoUi.crearTextoEnvolvente(
                guiaMovil,
                new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 11),
                new java.awt.Color(40, 40, 40));
        cardMovil.add(lblGuiaMovil, java.awt.BorderLayout.CENTER);

        javax.swing.JPanel pnlMovilAcciones = new javax.swing.JPanel(new WrapLayout(java.awt.FlowLayout.LEFT, 8, 4));
        pnlMovilAcciones.setOpaque(false);
        javax.swing.JButton btnCopiarUrlMovil = new javax.swing.JButton("Copiar URL Móvil");
        btnCopiarUrlMovil.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 11));
        btnCopiarUrlMovil.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        btnCopiarUrlMovil.setToolTipText("Copiar " + urlMovilBase + " al portapapeles");
        AjusteTextoUi.ajustarBotonAlTexto(btnCopiarUrlMovil, 100, 34);
        btnCopiarUrlMovil.addActionListener(e -> {
            try {
                java.awt.datatransfer.StringSelection sel = new java.awt.datatransfer.StringSelection(urlMovilBase);
                java.awt.Toolkit.getDefaultToolkit().getSystemClipboard().setContents(sel, null);
                javax.swing.JOptionPane.showMessageDialog(this,
                        "Dirección '" + urlMovilBase + "' copiada al portapapeles.",
                        "Conexión Móvil", javax.swing.JOptionPane.INFORMATION_MESSAGE);
            } catch (Exception ignored) {
            }
        });
        pnlMovilAcciones.add(btnCopiarUrlMovil);
        cardMovil.add(pnlMovilAcciones, java.awt.BorderLayout.SOUTH);

        pnlContenedor.add(cardMovil);

        javax.swing.JScrollPane scrollAcercaDe = new javax.swing.JScrollPane(pnlContenedor);
        scrollAcercaDe.setBorder(null);
        scrollAcercaDe.setOpaque(false);
        scrollAcercaDe.getViewport().setOpaque(false);
        scrollAcercaDe.setHorizontalScrollBarPolicy(javax.swing.JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scrollAcercaDe.setVerticalScrollBarPolicy(javax.swing.JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED);
        scrollAcercaDe.getVerticalScrollBar().setUnitIncrement(16);

        panelAcercaDe.add(scrollAcercaDe, java.awt.BorderLayout.CENTER);

        jTabbedPane1.addTab("Acerca de", panelAcercaDe);
    }

    private javax.swing.JPanel crearFichaInfoTecnica(String etiqueta, String valor) {
        javax.swing.JPanel p = new javax.swing.JPanel(new java.awt.BorderLayout(4, 2));
        p.setOpaque(false);
        javax.swing.JLabel lblE = new javax.swing.JLabel(etiqueta);
        lblE.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 11));
        lblE.setForeground(new java.awt.Color(100, 110, 120));
        javax.swing.JLabel lblV = new javax.swing.JLabel(valor);
        lblV.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 12));
        lblV.setForeground(new java.awt.Color(30, 41, 59));
        p.add(lblE, java.awt.BorderLayout.NORTH);
        p.add(lblV, java.awt.BorderLayout.CENTER);
        return p;
    }

    private javax.swing.JSpinner crearSpinnerFechaResumen(java.time.LocalDate inicial) {
        javax.swing.SpinnerDateModel modelo = new javax.swing.SpinnerDateModel(
                java.util.Date.from(inicial.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant()),
                null, null, java.util.Calendar.DAY_OF_YEAR);
        javax.swing.JSpinner spinner = new javax.swing.JSpinner(modelo);
        spinner.setEditor(new javax.swing.JSpinner.DateEditor(spinner, "yyyy-MM-dd"));
        return spinner;
    }

    private void actualizarVisibilidadFechasResumen() {
        boolean personalizado = comboRangoResumen != null
                && "Personalizado".equals(comboRangoResumen.getSelectedItem());
        if (lblDesdeResumen != null) lblDesdeResumen.setVisible(personalizado);
        if (spinnerDesdeResumen != null) spinnerDesdeResumen.setVisible(personalizado);
        if (lblHastaResumen != null) lblHastaResumen.setVisible(personalizado);
        if (spinnerHastaResumen != null) spinnerHastaResumen.setVisible(personalizado);
    }

    private java.time.LocalDate fechaDeSpinner(javax.swing.JSpinner spinner, java.time.LocalDate porDefecto) {
        if (spinner == null || !(spinner.getValue() instanceof java.util.Date valor)) {
            return porDefecto;
        }
        return valor.toInstant().atZone(java.time.ZoneId.systemDefault()).toLocalDate();
    }

    /**
     * Resuelve el rango [desde, hasta] del combo/spinners; null si el rango es inválido
     * (ya avisa al usuario en pantalla).
     */
    private java.time.LocalDate[] rangoResumenActual() {
        if (comboRangoResumen == null) return null;
        java.time.LocalDate hoy = java.time.LocalDate.now();
        String rango = String.valueOf(comboRangoResumen.getSelectedItem());
        java.time.LocalDate desde;
        java.time.LocalDate hasta = hoy;
        switch (rango) {
            case "Ayer" -> desde = hoy.minusDays(1);
            case "Últimos 7 días" -> desde = hoy.minusDays(6);
            case "Este mes" -> desde = hoy.withDayOfMonth(1);
            case "Personalizado" -> {
                desde = fechaDeSpinner(spinnerDesdeResumen, hoy);
                hasta = fechaDeSpinner(spinnerHastaResumen, hoy);
            }
            default -> desde = hoy;
        }
        if (desde.isAfter(hasta)) {
            javax.swing.JOptionPane.showMessageDialog(this,
                    "La fecha inicial no puede ser posterior a la fecha final.",
                    "Resumen de Ventas", javax.swing.JOptionPane.WARNING_MESSAGE);
            return null;
        }
        return new java.time.LocalDate[]{desde, hasta};
    }

    private String usuarioEmisorResumen() {
        return (LabelVendedor != null && !LabelVendedor.getText().isBlank())
                ? LabelVendedor.getText().trim() : "Sistema";
    }

    private Servicio.CierreCajaServicio servicioResumenVentas() {
        if (cierreCajaServicio == null) {
            cierreCajaServicio = new Servicio.CierreCajaServicio(
                    new Modelo.CierreCajaDao(),
                    () -> conf != null ? conf : obtenerEmpresaOffEdt(),
                    new Servicio.GeneradorPdfCierre());
        }
        return cierreCajaServicio;
    }

    private static Modelo.CierreCaja modeloCierreDesdeArqueo(com.restaurante.shared.dto.ArqueoCajaDto arqueo,
            Modelo.CierreCaja.TipoCierre tipo, String usuario, java.math.BigDecimal declaradoBs,
            java.math.BigDecimal declaradoUsd) {
        Modelo.CierreCaja cierre = new Modelo.CierreCaja();
        cierre.setTipo(tipo);
        cierre.setFecha(arqueo.fechaJornada().toString());
        cierre.setUsuarioEmisor(usuario);
        cierre.setTasaCambioReferencia(arqueo.tasaCambio());
        cierre.setTotalVentasUsd(arqueo.ventasUsd());
        cierre.setTotalVentasBs(arqueo.ventasBs());
        cierre.setSubtotalUsd(arqueo.ventasUsd());
        cierre.setSubtotalBs(arqueo.ventasBs());
        cierre.setIvaUsd(java.math.BigDecimal.ZERO.setScale(2));
        cierre.setIvaBs(java.math.BigDecimal.ZERO.setScale(2));
        cierre.setResumenEfectivo(arqueo.efectivoEsperadoBs(), arqueo.efectivoEsperadoUsd(), 0);
        cierre.setEfectivoDeclaradoBs(declaradoBs);
        cierre.setEfectivoDeclaradoUsd(declaradoUsd);
        java.util.Map<String, java.math.BigDecimal[]> montos = new java.util.TreeMap<>();
        java.util.Map<String, Integer> cantidades = new java.util.HashMap<>();
        for (var pago : arqueo.pagos()) {
            java.math.BigDecimal[] par = montos.computeIfAbsent(pago.metodo(), k -> new java.math.BigDecimal[]{
                java.math.BigDecimal.ZERO.setScale(2), java.math.BigDecimal.ZERO.setScale(2)});
            int moneda = pago.moneda().equals("USD") ? 0 : 1;
            par[moneda] = par[moneda].add(pago.monto());
            cantidades.merge(pago.metodo(), 1, Integer::sum);
        }
        cierre.setDesgloseMetodos(montos.entrySet().stream().map(e -> new Modelo.CierreCaja.ResumenMetodoPago(
                e.getKey(), cantidades.getOrDefault(e.getKey(), 0), e.getValue()[0], e.getValue()[1])).toList());
        return cierre;
    }

    public void cargarResumenVentas() {
        java.time.LocalDate[] rango = rangoResumenActual();
        if (rango == null) return;
        java.time.LocalDate fDesde = rango[0];
        java.time.LocalDate fHasta = rango[1];
        long version = ++versionResumenVentas;
        if (lblResumenUsd != null) lblResumenUsd.setText("<html><small>Calculando...</small></html>");
        if (lblResumenBs != null) lblResumenBs.setText("<html><small>Calculando...</small></html>");
        if (tableMetodosResumen != null) {
            ((javax.swing.table.DefaultTableModel) tableMetodosResumen.getModel()).setRowCount(0);
        }
        resumenVentasEnPantalla = null;
        String usuarioEmisor = usuarioEmisorResumen();
        new ResumenVentasSwingWorker(
                () -> adaptadorOperacionHttp != null
                        ? mapearResumenVentasRemoto(adaptadorOperacionHttp.obtenerResumenVentas(fDesde.toString(), fHasta.toString(), usuarioEmisor), usuarioEmisor)
                        : servicioResumenVentas().obtenerResumenVentas(fDesde.toString(), fHasta.toString(), usuarioEmisor),
                datos -> {
                    if (version == versionResumenVentas) {
                        mostrarResumenVentasEnPantalla(datos);
                    }
                },
                error -> {
                    if (version == versionResumenVentas) {
                        mostrarErrorResumenVentas(error);
                    }
                }).execute();
    }

    private void mostrarResumenVentasEnPantalla(Modelo.CierreCaja resumen) {
        if (resumen == null) return;
        resumenVentasEnPantalla = resumen;
        if (lblResumenUsd != null) {
            lblResumenUsd.setText("<html><div style='text-align:center;'><b style='font-size:15px;color:#007700;'>$ "
                    + String.format(java.util.Locale.US, "%.2f", resumen.getTotalVentasUsd())
                    + "</b><br><span style='color:#444444;font-size:11px;'>" + resumen.getPedidosFinalizados()
                    + " pedidos · $" + String.format(java.util.Locale.US, "%.2f", resumen.getTicketPromedioUsd())
                    + " prom.</span></div></html>");
        }
        if (lblResumenBs != null) {
            lblResumenBs.setText("<html><div style='text-align:center;'><b style='font-size:15px;color:#003366;'>Bs. "
                    + String.format(java.util.Locale.US, "%.2f", resumen.getTotalVentasBs())
                    + "</b><br><span style='color:#555555;font-size:11px;'>Tasa ref: "
                    + String.format(java.util.Locale.US, "%.2f", resumen.getTasaCambioReferencia())
                    + " Bs/USD</span></div></html>");
        }
        if (tableMetodosResumen != null) {
            javax.swing.table.DefaultTableModel modelResumen =
                    (javax.swing.table.DefaultTableModel) tableMetodosResumen.getModel();
            modelResumen.setRowCount(0);
            java.math.BigDecimal totalUsd = resumen.getTotalVentasUsd();
            int totalPagos = 0;
            java.math.BigDecimal sumUsd = java.math.BigDecimal.ZERO;
            java.math.BigDecimal sumBs = java.math.BigDecimal.ZERO;
            for (Modelo.CierreCaja.ResumenMetodoPago rm : resumen.getDesgloseMetodos()) {
                totalPagos += rm.getCantidadTransacciones();
                sumUsd = sumUsd.add(rm.getMontoUsd());
                sumBs = sumBs.add(rm.getMontoBs());
                String pct = totalUsd != null && totalUsd.signum() > 0
                        ? String.format(java.util.Locale.US, "%.1f%%",
                                rm.getMontoUsd().multiply(new java.math.BigDecimal("100"))
                                        .divide(totalUsd, 1, java.math.RoundingMode.HALF_UP).doubleValue())
                        : "—";
                modelResumen.addRow(new Object[]{
                    normalizarNombreMetodoPago(rm.getMetodo()),
                    rm.getCantidadTransacciones(),
                    "$ " + String.format(java.util.Locale.US, "%.2f", rm.getMontoUsd()),
                    "Bs. " + String.format(java.util.Locale.US, "%.2f", rm.getMontoBs()),
                    pct
                });
            }
            String pctTotal = totalUsd != null && totalUsd.signum() > 0 ? "100.0%" : "—";
            modelResumen.addRow(new Object[]{
                "TOTAL", totalPagos,
                "$ " + String.format(java.util.Locale.US, "%.2f", sumUsd),
                "Bs. " + String.format(java.util.Locale.US, "%.2f", sumBs),
                pctTotal
            });
        }
    }

    private void mostrarErrorResumenVentas(Throwable error) {
        java.util.logging.Logger.getLogger(Sistema.class.getName())
                .log(java.util.logging.Level.WARNING, "Fallo al cargar el resumen de ventas", error);
        String msg = mensajeError(error);
        if (lblResumenUsd != null) lblResumenUsd.setText("<html><span style='color:red;'>Error al cargar</span></html>");
        if (lblResumenBs != null) lblResumenBs.setText("<html><span style='color:red;'>Error al cargar</span></html>");
        mostrarAvisoEnBanda("Resumen de Ventas: " + msg);
    }

    private void exportarPdfResumenVentas() {
        if (resumenVentasEnPantalla == null) {
            javax.swing.JOptionPane.showMessageDialog(this,
                    "Genera primero el resumen con el botón Ver.",
                    "Resumen de Ventas", javax.swing.JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        java.time.LocalDate[] rango = rangoResumenActual();
        if (rango == null) return;
        java.time.LocalDate fDesde = rango[0];
        java.time.LocalDate fHasta = rango[1];
        String usuarioEmisor = usuarioEmisorResumen();
        new javax.swing.SwingWorker<Servicio.CierreCajaServicio.ResultadoCierre, Void>() {
            @Override
            protected Servicio.CierreCajaServicio.ResultadoCierre doInBackground() throws Exception {
                return servicioResumenVentas().generarResumenVentas(fDesde.toString(), fHasta.toString(), usuarioEmisor);
            }

            @Override
            protected void done() {
                try {
                    Servicio.CierreCajaServicio.ResultadoCierre resultado = get();
                    Servicio.ResultadoSalidaTicket salida = resultado.salidaTicket();
                    String detalleDestino = salida == null ? "sin resultado de salida."
                            : switch (salida.estado()) {
                                case ENVIADO_A_SPOOLER -> "enviado al spooler (" + salida.canal() + ").";
                                case ABIERTO_EN_VISOR -> "abierto en visor PDF.";
                                case FALLO -> "falló la salida del ticket: " + salida.detalleError();
                            };
                    mostrarAvisoEnBanda("Resumen de Ventas generado (" + detalleDestino + ")");
                } catch (Exception ex) {
                    Throwable causa = ex.getCause() == null ? ex : ex.getCause();
                    JOptionPane.showMessageDialog(Sistema.this,
                            "No se pudo generar el PDF del resumen: " + mensajeError(causa),
                            "Resumen de Ventas", JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    public void cargarDashboardYClientes() {
        long version = ++versionDashboard;
        if (lblVentasHoy != null) lblVentasHoy.setText("<html><small>Cargando métricas...</small></html>");
        if (lblTicketPromedio != null) lblTicketPromedio.setText("<html><small>Cargando métricas...</small></html>");
        if (lblVentasHistoricas != null) lblVentasHistoricas.setText("<html><small>Cargando métricas...</small></html>");
        if (lblClientesYMesas != null) lblClientesYMesas.setText("<html><small>Cargando métricas...</small></html>");
        if (lblTopPlatoEstrella != null) lblTopPlatoEstrella.setText("<html><small>Cargando...</small></html>");
        if (lblTopPlatosTotalUsd != null) lblTopPlatosTotalUsd.setText("<html><small>Cargando...</small></html>");
        if (lblTopPlatosUnidades != null) lblTopPlatosUnidades.setText("<html><small>Cargando...</small></html>");
        if (lblTopMesoneroDestacado != null) lblTopMesoneroDestacado.setText("<html><small>Cargando...</small></html>");
        if (lblMesonerosTotalUsd != null) lblMesonerosTotalUsd.setText("<html><small>Cargando...</small></html>");
        if (lblMesonerosTotalPedidos != null) lblMesonerosTotalPedidos.setText("<html><small>Cargando...</small></html>");

        String criterio = (txtBuscarCliente != null) ? txtBuscarCliente.getText().trim() : "";
        new DashboardSwingWorker(repositorioClientesActivo(), criterio,
                datos -> {
                    if (version == versionDashboard) {
                        mostrarDashboardEnPantalla(datos);
                    }
                },
                error -> {
                    if (version == versionDashboard) {
                        mostrarErrorDashboard(error);
                    }
                }).execute();
        cargarResumenVentas();
    }

    public static String normalizarNombreMetodoPago(String metodo) {
        if (metodo == null || metodo.isBlank()) return "Otro";
        String m = metodo.trim().toUpperCase(java.util.Locale.ROOT);
        return switch (m) {
            case "EFECTIVO_BS", "EFECTIVO BS", "EFECTIVO (BS)" -> "Efectivo Bs";
            case "EFECTIVO_USD", "EFECTIVO USD", "EFECTIVO ($)", "EFECTIVO DOLARES", "EFECTIVO DÓLARES" -> "Efectivo $";
            case "PAGO_MOVIL", "PAGOMOVIL", "PAGO MÓVIL" -> "Pago Móvil";
            case "PUNTO_VENTA", "TARJETA", "TARJETA_DEBITO", "TARJETA_CREDITO" -> "Tarjeta";
            case "TRANSFERENCIA", "TRANSFERENCIA_BANCARIA" -> "Transf.";
            case "BIOPAGO" -> "BioPago";
            case "CASHEA" -> "CASHEA";
            default -> {
                String limpio = metodo.replace('_', ' ').toLowerCase(java.util.Locale.ROOT);
                yield Character.toUpperCase(limpio.charAt(0)) + limpio.substring(1);
            }
        };
    }

    private void mostrarDashboardEnPantalla(DashboardSwingWorker.DatosDashboard datos) {
        if (datos == null) return;
        Modelo.EstadisticasDashboard stats = datos.getStats();
        if (stats != null) {
            if (lblVentasHoy != null) {
                StringBuilder htmlVentas = new StringBuilder();
                htmlVentas.append("<html><table width='100%' cellpadding='0' cellspacing='0'><tr>");
                htmlVentas.append("<td width='46%' align='center' valign='middle' style='border-right:1px solid #c3e6cb;padding-right:6px;'>")
                        .append("<b style='font-size:16px;color:#007700;'>$ ")
                        .append(String.format(java.util.Locale.US, "%.2f", stats.getVentasHoyDolares()))
                        .append("</b><br><span style='font-size:12px;font-weight:bold;color:#003366;'>Bs. ")
                        .append(String.format(java.util.Locale.US, "%.2f", stats.getVentasHoyBs()))
                        .append("</span><br><span style='color:#555555;font-size:11px;'>")
                        .append(stats.getPedidosHoy()).append(" pedidos cerrados hoy</span>")
                        .append("<br>")
                        .append(ResumenKpiDashboard.detalleCortesias(
                                stats.getVentasHoyDolares(), stats.getCortesiasHoyUsd()))
                        .append("</td>");

                htmlVentas.append("<td width='54%' align='center' valign='middle' style='padding-left:8px;'>")
                        .append("<span style='color:#555555;font-size:10px;font-weight:bold;'>POR MÉTODO DE PAGO:</span><br>");

                if (stats.getPagosPorMetodoHoy() != null && !stats.getPagosPorMetodoHoy().isEmpty()) {
                    htmlVentas.append("<span style='color:#005A9E;font-size:10px;'>");
                    boolean primero = true;
                    int cont = 0;
                    for (Modelo.EstadisticasDashboard.ItemEstadistica pMet : stats.getPagosPorMetodoHoy()) {
                        if (!primero) {
                            if (cont % 2 == 0) {
                                htmlVentas.append("<br>");
                            } else {
                                htmlVentas.append(" &nbsp;|&nbsp; ");
                            }
                        }
                        String nom = normalizarNombreMetodoPago(pMet.getNombre());
                        htmlVentas.append("<b>").append(nom).append(":</b> $")
                                .append(String.format(java.util.Locale.US, "%.2f", pMet.getTotalDolares()));
                        primero = false;
                        cont++;
                    }
                    htmlVentas.append("</span>");
                } else {
                    htmlVentas.append("<span style='color:#888888;font-size:10px;'>Sin cobros registrados hoy</span>");
                }
                htmlVentas.append("</td></tr></table></html>");
                lblVentasHoy.setText(htmlVentas.toString());
            }
            if (lblTicketPromedio != null) {
                lblTicketPromedio.setText("<html><table width='100%' cellpadding='0' cellspacing='0'><tr>"
                        + "<td width='50%' align='center' valign='middle' style='border-right:1px solid #b8daff;padding-right:6px;'>"
                        + "<span style='color:#555555;font-size:10px;font-weight:bold;'>PROMEDIO HOY</span><br>"
                        + "<b style='font-size:16px;color:#004488;'>$ "
                        + String.format(java.util.Locale.US, "%.2f", stats.getTicketPromedioHoyDolares())
                        + "</b><br><span style='font-size:12px;font-weight:bold;color:#003366;'>Bs. "
                        + String.format(java.util.Locale.US, "%.2f", stats.getTicketPromedioHoyBs())
                        + "</span><br><span style='color:#666666;font-size:10px;'>Por pedido hoy</span>"
                        + "</td>"
                        + "<td width='50%' align='center' valign='middle' style='padding-left:8px;'>"
                        + "<span style='color:#555555;font-size:10px;font-weight:bold;'>PROMEDIO HISTÓRICO</span><br>"
                        + "<b style='font-size:15px;color:#333333;'>$ "
                        + String.format(java.util.Locale.US, "%.2f", stats.getTicketPromedioHistoricoDolares())
                        + "</b><br><span style='color:#005A9E;font-size:10px;font-weight:bold;'>Referencia acumulada</span>"
                        + "</td></tr></table></html>");
            }
            if (lblVentasHistoricas != null) {
                lblVentasHistoricas.setText("<html><table width='100%' cellpadding='0' cellspacing='0'><tr>"
                        + "<td width='50%' align='center' valign='middle' style='border-right:1px solid #ffe8cc;padding-right:6px;'>"
                        + "<span style='color:#555555;font-size:10px;font-weight:bold;'>ACUMULADO GLOBAL</span><br>"
                        + "<b style='font-size:16px;color:#a04000;'>$ "
                        + String.format(java.util.Locale.US, "%.2f", stats.getVentasHistoricasDolares())
                        + "</b><br><span style='font-size:12px;font-weight:bold;color:#003366;'>Bs. "
                        + String.format(java.util.Locale.US, "%.2f", stats.getVentasHistoricasBs())
                        + "</span><br><span style='color:#666666;font-size:10px;'>Consumo facturado</span>"
                        + ResumenKpiDashboard.detalleCortesias(
                                stats.getVentasHistoricasDolares(), stats.getCortesiasHistoricasUsd())
                        + "</td>"
                        + "<td width='50%' align='center' valign='middle' style='padding-left:8px;'>"
                        + "<span style='color:#555555;font-size:10px;font-weight:bold;'>VOLUMEN OPERATIVO</span><br>"
                        + "<b style='font-size:16px;color:#333333;'>"
                        + stats.getPedidosHistoricos() + "</b> <span style='font-size:11px;color:#555555;'>pedidos</span><br>"
                        + "<span style='color:#a04000;font-size:10px;font-weight:bold;'>Histórico finalizado</span>"
                        + "</td></tr></table></html>");
            }
            if (lblClientesYMesas != null) {
                lblClientesYMesas.setText("<html><table width='100%' cellpadding='0' cellspacing='0'><tr>"
                        + "<td width='50%' align='center' valign='middle' style='border-right:1px solid #e2d9f3;padding-right:6px;'>"
                        + "<span style='color:#555555;font-size:10px;font-weight:bold;'>DIRECTORIO CRM</span><br>"
                        + "<b style='font-size:16px;color:#4a148c;'>"
                        + stats.getTotalClientes() + "</b> <span style='font-size:11px;color:#333333;'>Clientes</span><br>"
                        + "<span style='color:#666666;font-size:10px;'>Registrados en sistema</span>"
                        + "</td>"
                        + "<td width='50%' align='center' valign='middle' style='padding-left:8px;'>"
                        + "<span style='color:#555555;font-size:10px;font-weight:bold;'>ESTADO EN SALA</span><br>"
                        + "<b style='font-size:16px;color:#28a745;'>"
                        + stats.getMesasOcupadasActuales() + "</b> <span style='font-size:11px;color:#155724;'>mesas ocupadas</span><br>"
                        + "<span style='color:#28a745;font-size:10px;font-weight:bold;'>● Monitoreo en vivo</span>"
                        + "</td></tr></table></html>");
            }

            if (tableTopPlatos != null) {
                javax.swing.table.DefaultTableModel modelPlatos = (javax.swing.table.DefaultTableModel) tableTopPlatos.getModel();
                modelPlatos.setRowCount(0);
                String topNombre = "—";
                int topMaxCant = 0;
                int totalUnidadesTop = 0;
                java.math.BigDecimal totalUsdTop = java.math.BigDecimal.ZERO;
                java.math.BigDecimal totalBsTop = java.math.BigDecimal.ZERO;
                for (Modelo.EstadisticasDashboard.ItemEstadistica item : stats.getTopPlatos()) {
                    java.math.BigDecimal dUsd = item.getTotalDolares() != null ? item.getTotalDolares().setScale(2, java.math.RoundingMode.HALF_UP) : java.math.BigDecimal.ZERO.setScale(2);
                    java.math.BigDecimal dBs = item.getTotalBs() != null ? item.getTotalBs().setScale(2, java.math.RoundingMode.HALF_UP) : java.math.BigDecimal.ZERO.setScale(2);
                    modelPlatos.addRow(new Object[]{
                        item.getNombre(),
                        item.getCantidad(),
                        "$ " + dUsd.toPlainString(),
                        "Bs. " + dBs.toPlainString()
                    });
                    totalUnidadesTop += item.getCantidad();
                    totalUsdTop = totalUsdTop.add(dUsd);
                    totalBsTop = totalBsTop.add(dBs);
                    if (item.getCantidad() > topMaxCant) {
                        topMaxCant = item.getCantidad();
                        topNombre = item.getNombre();
                    }
                }
                if (lblTopPlatoEstrella != null) {
                    lblTopPlatoEstrella.setText("<html><div style='text-align:center;'><b style='font-size:13px;color:#d35400;'>"
                            + topNombre + "</b><br><span style='color:#555555;font-size:11px;'>"
                            + topMaxCant + " unidades despachadas</span></div></html>");
                }
                if (lblTopPlatosTotalUsd != null) {
                    lblTopPlatosTotalUsd.setText("<html><div style='text-align:center;'><b style='font-size:14px;color:#007700;'>$ "
                            + totalUsdTop.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString()
                            + "</b><br><span style='color:#003366;font-size:11px;'>Bs. "
                            + totalBsTop.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString() + "</span></div></html>");
                }
                if (lblTopPlatosUnidades != null) {
                    lblTopPlatosUnidades.setText("<html><div style='text-align:center;'><b style='font-size:15px;color:#004488;'>"
                            + totalUnidadesTop + " platos</b><br><span style='color:#555555;font-size:11px;'>Rotación del top</span></div></html>");
                }
            }

            if (tableMesonerosDashboard != null && stats.getEstadisticasMesoneros() != null) {
                javax.swing.table.DefaultTableModel modelMesoneros = (javax.swing.table.DefaultTableModel) tableMesonerosDashboard.getModel();
                modelMesoneros.setRowCount(0);
                String topMesonero = "—";
                int topMaxPedidos = 0;
                int totalPedidosMes = 0;
                java.math.BigDecimal totalUsdMes = java.math.BigDecimal.ZERO;
                java.math.BigDecimal totalBsMes = java.math.BigDecimal.ZERO;
                for (Modelo.EstadisticasDashboard.ItemEstadistica item : stats.getEstadisticasMesoneros()) {
                    java.math.BigDecimal mUsd = item.getTotalDolares() != null ? item.getTotalDolares().setScale(2, java.math.RoundingMode.HALF_UP) : java.math.BigDecimal.ZERO.setScale(2);
                    java.math.BigDecimal mBs = item.getTotalBs() != null ? item.getTotalBs().setScale(2, java.math.RoundingMode.HALF_UP) : java.math.BigDecimal.ZERO.setScale(2);
                    modelMesoneros.addRow(new Object[]{
                        item.getNombre(),
                        item.getCantidad(),
                        "$ " + mUsd.toPlainString(),
                        "Bs. " + mBs.toPlainString()
                    });
                    totalPedidosMes += item.getCantidad();
                    totalUsdMes = totalUsdMes.add(mUsd);
                    totalBsMes = totalBsMes.add(mBs);
                    if (item.getCantidad() > topMaxPedidos) {
                        topMaxPedidos = item.getCantidad();
                        topMesonero = item.getNombre();
                    }
                }
                if (lblTopMesoneroDestacado != null) {
                    lblTopMesoneroDestacado.setText("<html><div style='text-align:center;'><b style='font-size:13px;color:#5e2a84;'>"
                            + topMesonero + "</b><br><span style='color:#555555;font-size:11px;'>"
                            + topMaxPedidos + " pedidos atendidos</span></div></html>");
                }
                if (lblMesonerosTotalUsd != null) {
                    lblMesonerosTotalUsd.setText("<html><div style='text-align:center;'><b style='font-size:14px;color:#007700;'>$ "
                            + totalUsdMes.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString()
                            + "</b><br><span style='color:#003366;font-size:11px;'>Bs. "
                            + totalBsMes.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString() + "</span></div></html>");
                }
                if (lblMesonerosTotalPedidos != null) {
                    lblMesonerosTotalPedidos.setText("<html><div style='text-align:center;'><b style='font-size:15px;color:#004488;'>"
                            + totalPedidosMes + " pedidos</b><br><span style='color:#555555;font-size:11px;'>Gestión del equipo</span></div></html>");
                }
            }
        }
        mostrarClientesEnTabla(datos.getClientes());
        if (tableClientes == null || tableClientes.getSelectedRow() < 0) {
            cargarFacturasRecientesDelDia();
        }
    }

    public void cargarFacturasRecientesDelDia() {
        if (tableFacturasCliente == null) return;
        long version = ++versionFacturasCliente;
        new javax.swing.SwingWorker<List<Pedidos>, Void>() {
            @Override
            protected List<Pedidos> doInBackground() {
                return repositorioClientesActivo().listarFacturasRecientesDelDia();
            }

            @Override
            protected void done() {
                if (version != versionFacturasCliente) return;
                try {
                    List<Pedidos> facturas = get();
                    if (tableFacturasCliente != null) {
                        javax.swing.table.DefaultTableModel modelFac = (javax.swing.table.DefaultTableModel) tableFacturasCliente.getModel();
                        modelFac.setRowCount(0);
                        if (facturas != null) {
                            for (Pedidos p : facturas) {
                                modelFac.addRow(new Object[]{
                                    p.getId(),
                                    p.getFecha(),
                                    p.esPedidoRapido() ? "Pedido rápido" : p.getSala(),
                                    p.esPedidoRapido() ? "—" : p.getNum_mesa(),
                                    "$ " + (p.getTotalDecimal() != null ? p.getTotalDecimal().toPlainString() : "0.00"),
                                    "Bs. " + (p.getTotalBs() != null ? p.getTotalBs().toPlainString() : "0.00"),
                                    p.getUsuario(),
                                    p.getEstado()
                                });
                            }
                        }
                    }
                } catch (Exception ex) {
                    java.util.logging.Logger.getLogger(Sistema.class.getName())
                            .log(java.util.logging.Level.WARNING, "Error al cargar facturas recientes del día: " + ex.getMessage());
                }
            }
        }.execute();
    }

    private void mostrarClientesEnTabla(List<Modelo.Cliente> clientes) {
        if (tableClientes == null) return;
        javax.swing.table.DefaultTableModel modelCli = (javax.swing.table.DefaultTableModel) tableClientes.getModel();
        modelCli.setRowCount(0);
        if (clientes != null) {
            for (Modelo.Cliente c : clientes) {
                modelCli.addRow(new Object[]{
                    c.getDocumento(),
                    c.getNombre(),
                    c.getTelefono() != null ? c.getTelefono() : "-",
                    c.getTotalFacturas(),
                    "$ " + String.format(java.util.Locale.US, "%.2f", c.getTotalGastadoDolares()),
                    "Bs. " + String.format(java.util.Locale.US, "%.2f", c.getTotalGastadoBs())
                });
            }
        }
        if (clientes == null || clientes.isEmpty()) {
            cargarFacturasRecientesDelDia();
        }
    }

    private void mostrarErrorDashboard(Throwable error) {
        java.util.logging.Logger.getLogger(Sistema.class.getName())
                .log(java.util.logging.Level.WARNING, "Fallo al actualizar métricas del dashboard", error);
        String msg = mensajeError(error);
        if (lblVentasHoy != null) lblVentasHoy.setText("<html><span style='color:red;'>Error al cargar</span></html>");
        if (lblTicketPromedio != null) lblTicketPromedio.setText("<html><span style='color:red;'>Error al cargar</span></html>");
        if (lblVentasHistoricas != null) lblVentasHistoricas.setText("<html><span style='color:red;'>Error al cargar</span></html>");
        if (lblClientesYMesas != null) lblClientesYMesas.setText("<html><span style='color:red;'>Error al cargar</span></html>");
        if (lblTopPlatoEstrella != null) lblTopPlatoEstrella.setText("<html><span style='color:red;'>Error</span></html>");
        if (lblTopPlatosTotalUsd != null) lblTopPlatosTotalUsd.setText("<html><span style='color:red;'>Error</span></html>");
        if (lblTopPlatosUnidades != null) lblTopPlatosUnidades.setText("<html><span style='color:red;'>Error</span></html>");
        if (lblTopMesoneroDestacado != null) lblTopMesoneroDestacado.setText("<html><span style='color:red;'>Error</span></html>");
        if (lblMesonerosTotalUsd != null) lblMesonerosTotalUsd.setText("<html><span style='color:red;'>Error</span></html>");
        if (lblMesonerosTotalPedidos != null) lblMesonerosTotalPedidos.setText("<html><span style='color:red;'>Error</span></html>");

        String sugerencia = "";
        if (msg.contains("clientes") || msg.contains("Unknown column") || msg.contains("doesn't exist")) {
            sugerencia = "\n\nSugerencia: Ejecute 'actualizar_bd.bat' en la carpeta del sistema para sincronizar las tablas y columnas.";
        }

        JOptionPane.showMessageDialog(this, "No se pudieron actualizar las métricas del dashboard: " + msg + sugerencia,
                "Error en Dashboard", JOptionPane.WARNING_MESSAGE);
    }

    public void mostrarDialogoLogsDelDia() {
        java.time.LocalDate hoy = java.time.LocalDate.now();
        javax.swing.JDialog dialog = new javax.swing.JDialog(this, "Logs del Sistema — " + hoy, true);
        dialog.setSize(950, 600);
        dialog.setMinimumSize(new java.awt.Dimension(720, 450));
        dialog.setLocationRelativeTo(this);

        javax.swing.JPanel pnlPrincipal = new javax.swing.JPanel(new java.awt.BorderLayout(10, 10));
        pnlPrincipal.setBorder(javax.swing.BorderFactory.createEmptyBorder(12, 12, 12, 12));

        // Header con filtros y botones
        javax.swing.JPanel pnlTop = new javax.swing.JPanel(new java.awt.BorderLayout(8, 8));

        javax.swing.JPanel pnlFiltros = new javax.swing.JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 8, 4));
        pnlFiltros.add(new javax.swing.JLabel("Filtrar por:"));

        javax.swing.JComboBox<String> cmbNivel = new javax.swing.JComboBox<>(new String[]{
            "Todos los eventos",
            "Errores SQL ([SQL_ERROR])",
            "Carga de datos 0 items ([CARGA_DATOS])",
            "Solo Advertencias y Errores (WARNING/SEVERE)",
            "Fallbacks Fiscales/Monetarios"
        });
        cmbNivel.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 12));
        pnlFiltros.add(cmbNivel);

        javax.swing.JTextField txtBusqueda = new javax.swing.JTextField(16);
        txtBusqueda.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 12));
        txtBusqueda.setToolTipText("Buscar texto en los logs...");
        pnlFiltros.add(new javax.swing.JLabel("Buscar:"));
        pnlFiltros.add(txtBusqueda);

        javax.swing.JPanel pnlBotones = new javax.swing.JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.RIGHT, 6, 4));
        javax.swing.JButton btnRecargar = new javax.swing.JButton("Actualizar");
        btnRecargar.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        javax.swing.JButton btnCopiar = new javax.swing.JButton("Copiar");
        btnCopiar.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        javax.swing.JButton btnCerrar = new javax.swing.JButton("Cerrar");
        btnCerrar.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        pnlBotones.add(btnRecargar);
        pnlBotones.add(btnCopiar);
        pnlBotones.add(btnCerrar);

        pnlTop.add(pnlFiltros, java.awt.BorderLayout.WEST);
        pnlTop.add(pnlBotones, java.awt.BorderLayout.EAST);

        // Área central de texto
        javax.swing.JTextArea txtLogs = new javax.swing.JTextArea();
        txtLogs.setEditable(false);
        txtLogs.setFont(new java.awt.Font("Monospaced", java.awt.Font.PLAIN, 12));
        txtLogs.setBackground(new java.awt.Color(30, 30, 30));
        txtLogs.setForeground(new java.awt.Color(220, 220, 220));
        txtLogs.setCaretColor(java.awt.Color.WHITE);
        javax.swing.JScrollPane scroll = new javax.swing.JScrollPane(txtLogs);

        // Barra inferior de estado
        javax.swing.JLabel lblEstado = new javax.swing.JLabel("Archivo: " + infraestructura.ArchivoLogDiario.obtenerRutaLog(hoy).toAbsolutePath());
        lblEstado.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 11));
        lblEstado.setForeground(java.awt.Color.GRAY);

        pnlPrincipal.add(pnlTop, java.awt.BorderLayout.NORTH);
        pnlPrincipal.add(scroll, java.awt.BorderLayout.CENTER);
        pnlPrincipal.add(lblEstado, java.awt.BorderLayout.SOUTH);

        java.util.function.Consumer<Void> cargarLogs = (v) -> {
            List<String> lineas = infraestructura.ArchivoLogDiario.leerLineasLog(hoy);
            String filtroNivel = (String) cmbNivel.getSelectedItem();
            String query = txtBusqueda.getText().trim().toLowerCase(java.util.Locale.ROOT);

            StringBuilder sb = new StringBuilder();
            int coincidencia = 0;
            for (String linea : lineas) {
                boolean pasaNivel = true;
                if ("Errores SQL ([SQL_ERROR])".equals(filtroNivel)) {
                    pasaNivel = linea.contains("[SQL_ERROR]");
                } else if ("Carga de datos 0 items ([CARGA_DATOS])".equals(filtroNivel)) {
                    pasaNivel = linea.contains("[CARGA_DATOS]");
                } else if ("Solo Advertencias y Errores (WARNING/SEVERE)".equals(filtroNivel)) {
                    pasaNivel = linea.contains("WARNING") || linea.contains("SEVERE");
                } else if ("Fallbacks Fiscales/Monetarios".equals(filtroNivel)) {
                    pasaNivel = linea.contains("Fallback aplicado") || linea.contains("referencial");
                }

                boolean pasaTexto = query.isEmpty() || linea.toLowerCase(java.util.Locale.ROOT).contains(query);

                if (pasaNivel && pasaTexto) {
                    sb.append(linea).append("\n");
                    coincidencia++;
                }
            }
            txtLogs.setText(sb.toString());
            txtLogs.setCaretPosition(txtLogs.getDocument().getLength());
            lblEstado.setText(String.format("Eventos/Líneas: %d de %d | Archivo: %s | Actualizado: %s",
                    coincidencia, lineas.size(),
                    infraestructura.ArchivoLogDiario.obtenerRutaLog(hoy).getFileName(),
                    java.time.LocalTime.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS)));
        };

        btnRecargar.addActionListener(e -> cargarLogs.accept(null));
        cmbNivel.addActionListener(e -> cargarLogs.accept(null));
        txtBusqueda.addActionListener(e -> cargarLogs.accept(null));
        txtBusqueda.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            public void insertUpdate(javax.swing.event.DocumentEvent e) { cargarLogs.accept(null); }
            public void removeUpdate(javax.swing.event.DocumentEvent e) { cargarLogs.accept(null); }
            public void changedUpdate(javax.swing.event.DocumentEvent e) { cargarLogs.accept(null); }
        });

        btnCopiar.addActionListener(e -> {
            java.awt.datatransfer.StringSelection sel = new java.awt.datatransfer.StringSelection(txtLogs.getText());
            java.awt.Toolkit.getDefaultToolkit().getSystemClipboard().setContents(sel, null);
            ToastNotificacion.mostrar(dialog, "Contenido copiado al portapapeles.", ToastNotificacion.Tipo.EXITO);
        });

        btnCerrar.addActionListener(e -> dialog.dispose());

        cargarLogs.accept(null);
        dialog.setContentPane(pnlPrincipal);
        aplicarTooltipsDefecto(dialog.getContentPane());
        dialog.setVisible(true);
    }

    public void buscarYListarClientes(String criterio) {
        long version = ++versionBusquedaClientes;
        new javax.swing.SwingWorker<List<Modelo.Cliente>, Void>() {
            @Override
            protected List<Modelo.Cliente> doInBackground() {
                return repositorioClientesActivo().buscarClientes(criterio);
            }

            @Override
            protected void done() {
                if (version != versionBusquedaClientes) return;
                try {
                    mostrarClientesEnTabla(get());
                } catch (Exception ex) {
                    System.err.println("Error al buscar clientes: " + ex.getMessage());
                }
            }
        }.execute();
    }

    public void cargarFacturasClienteSeleccionado() {
        if (tableClientes == null) return;
        int fila = tableClientes.getSelectedRow();
        if (fila < 0) {
            return;
        }
        String doc = String.valueOf(tableClientes.getValueAt(fila, 0));
        long version = ++versionFacturasCliente;
        new javax.swing.SwingWorker<List<Pedidos>, Void>() {
            @Override
            protected List<Pedidos> doInBackground() {
                return repositorioClientesActivo().listarFacturasCliente(doc);
            }

            @Override
            protected void done() {
                if (version != versionFacturasCliente) return;
                try {
                    List<Pedidos> facturas = get();
                    if (tableFacturasCliente != null) {
                        javax.swing.table.DefaultTableModel modelFac = (javax.swing.table.DefaultTableModel) tableFacturasCliente.getModel();
                        modelFac.setRowCount(0);
                        if (facturas != null) {
                            for (Pedidos p : facturas) {
                                modelFac.addRow(new Object[]{
                                    p.getId(),
                                    p.getFecha(),
                                    p.esPedidoRapido() ? "Pedido rápido" : p.getSala(),
                                    p.esPedidoRapido() ? "—" : p.getNum_mesa(),
                                    "$ " + (p.getTotalDecimal() != null ? p.getTotalDecimal().toPlainString() : "0.00"),
                                    "Bs. " + (p.getTotalBs() != null ? p.getTotalBs().toPlainString() : "0.00"),
                                    p.getUsuario(),
                                    p.getEstado()
                                });
                            }
                        }
                    }
                } catch (Exception ex) {
                    JOptionPane.showMessageDialog(Sistema.this, "Error al listar facturas del cliente: " + mensajeError(ex),
                            "Error", JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    public void reimprimirFacturaClienteSeleccionada() {
        int fila = tableFacturasCliente.getSelectedRow();
        if (fila < 0) {
            mostrarAvisoEnBanda("Selecciona una factura de la tabla para ver/reimprimir");
            return;
        }
        int idPedido = Integer.parseInt(String.valueOf(Tables.valorModelo(tableFacturasCliente, fila, 0)));
        try {
            String motivo = solicitarMotivoAccion("Reimpresión de Factura de Cliente",
                    "Ingrese el motivo de la reimpresión del pedido #" + idPedido + ":", "Copia solicitada por cliente");
            if (motivo == null) return;
            String usr = (LabelVendedor != null && !LabelVendedor.getText().isBlank()) ? LabelVendedor.getText().trim() : "Sistema";
            ejecutarReimpresionAsync(idPedido, motivo, usr);
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "No se pudo generar el PDF: " + mensajeError(ex),
                    "Error", JOptionPane.ERROR_MESSAGE);
        }
    }


    public void previsualizarFacturaClienteSeleccionada() {
        int fila = tableFacturasCliente.getSelectedRow();
        if (fila < 0) {
            mostrarAvisoEnBanda("Selecciona una factura de la tabla para previsualizar");
            return;
        }
        int idPedido = Integer.parseInt(String.valueOf(Tables.valorModelo(tableFacturasCliente, fila, 0)));
        try {
            pedidosControlador.previsualizarPdfPedido(idPedido);
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "No se pudo previsualizar el PDF: " + mensajeError(ex),
                    "Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void ListarPedidos() {
        if (!politicaAcceso.permite(PoliticaAcceso.Accion.CONSULTAR_HISTORIAL)) return;
        long version = ++versionHistorialPedidos;
        new ListaPedidosSwingWorker(pedidosControlador,
                pedidos -> {
                    if (version == versionHistorialPedidos) {
                        mostrarPedidosEnTabla(pedidos);
                    }
                }, error -> {
                    if (version == versionHistorialPedidos) {
                        mostrarErrorCargaPedidos(error);
                    }
                }).execute();
    }

    private void mostrarPedidosEnTabla(List<Pedidos> Listar) {
        Tables color = new Tables();
        modelo = (DefaultTableModel) TablePedidos.getModel();
        modelo.setRowCount(0);
        int cols = modelo.getColumnCount();
        Object[] ob = new Object[cols];
        for (int i = 0; i < Listar.size(); i++) {
            Pedidos p = Listar.get(i);
            ob[0] = p.getId();
            ob[1] = p.esPedidoRapido() ? "Pedido rápido" : p.getSala();
            ob[2] = p.getUsuario();
            ob[3] = p.esPedidoRapido() ? "—" : p.getNum_mesa();
            ob[4] = p.getFecha();
            BigDecimal montoUsd = p.getTotalDecimal() != null ? p.getTotalDecimal().setScale(2, RoundingMode.HALF_UP) : BigDecimal.ZERO.setScale(2);
            BigDecimal montoBs = p.getTotalBs() != null ? p.getTotalBs().setScale(2, RoundingMode.HALF_UP) : null;
            String usdStr = String.format(java.util.Locale.US, "%.2f", montoUsd);
            ob[5] = montoBs != null
                    ? "Bs. " + String.format(java.util.Locale.US, "%.2f", montoBs) + " ($ " + usdStr + ")"
                    : "$ " + usdStr;
            if (cols > 6) {
                String est = p.getEstado();
                if ("PENDIENTE".equalsIgnoreCase(est) && Servicio.ServicioMesa.tienePreFactura(p.getId())) {
                    ob[6] = "CUENTA";
                } else {
                    ob[6] = est;
                }
            }
            if (cols > 7) {
                ob[7] = formatearMetodoPagoUI(p);
            }
            modelo.addRow(ob);
        }
        colorHeader(TablePedidos);
        TablePedidos.setDefaultRenderer(Object.class, color);
        TablePedidos.setAutoCreateRowSorter(true);
        // Al cargar el historial el panel ya está visible y con layout: aquí sí
        // puede aplicarse la escala única de anchos al área visible.
        ajustarScrollHistorial();
        aplicarFiltroHistorial();
    }

    public void filtrarHistorialHoy() {
        filtroSoloHoyActivo = !filtroSoloHoyActivo;
        if (filtroSoloHoyActivo) {
            String hoy = java.time.LocalDate.now().toString();
            if (txtFiltroFechaDesde != null) txtFiltroFechaDesde.setText(hoy);
            if (txtFiltroFechaHasta != null) txtFiltroFechaHasta.setText(hoy);
        } else {
            if (txtFiltroFechaDesde != null) txtFiltroFechaDesde.setText("");
            if (txtFiltroFechaHasta != null) txtFiltroFechaHasta.setText("");
        }
        aplicarFiltroHistorial();
    }

    public void filtrarHistorialPendientes() {
        if ("PENDIENTE".equals(filtroEstadoSeleccionado)) {
            filtroEstadoSeleccionado = null;
        } else {
            filtroEstadoSeleccionado = "PENDIENTE";
        }
        aplicarFiltroHistorial();
    }

    public void filtrarHistorialFinalizados() {
        if ("FINALIZADO".equals(filtroEstadoSeleccionado)) {
            filtroEstadoSeleccionado = null;
        } else {
            filtroEstadoSeleccionado = "FINALIZADO";
        }
        aplicarFiltroHistorial();
    }

    public void filtrarHistorialRangoFechas(String desde, String hasta) {
        filtroSoloHoyActivo = false;
        if (txtFiltroFechaDesde != null) txtFiltroFechaDesde.setText(desde != null ? desde.trim() : "");
        if (txtFiltroFechaHasta != null) txtFiltroFechaHasta.setText(hasta != null ? hasta.trim() : "");
        aplicarFiltroHistorial();
    }

    public void filtrarHistorialPorMesa(int numMesa) {
        filtrarHistorialPorMesa(String.valueOf(numMesa));
    }

    public void filtrarHistorialPorMesa(String mesaStr) {
        if (txtFiltroMesa != null) {
            txtFiltroMesa.setText(mesaStr != null ? mesaStr.trim() : "");
            aplicarFiltroHistorial();
        }
    }

    public void limpiarFiltrosHistorial() {
        filtroEstadoSeleccionado = null;
        filtroSoloHoyActivo = false;
        if (txtBuscarHistorial != null) txtBuscarHistorial.setText("");
        if (txtFiltroMesa != null) txtFiltroMesa.setText("");
        if (txtFiltroFechaDesde != null) txtFiltroFechaDesde.setText("");
        if (txtFiltroFechaHasta != null) txtFiltroFechaHasta.setText("");
        aplicarFiltroHistorial();
    }

    public void aplicarFiltroHistorial() {
        if (TablePedidos == null) return;
        if (!(TablePedidos.getRowSorter() instanceof javax.swing.table.TableRowSorter<?> sorter)) {
            return;
        }

        List<javax.swing.RowFilter<Object, Object>> filtros = new ArrayList<>();

        // 1. Filtro libre de texto general
        if (txtBuscarHistorial != null) {
            String texto = txtBuscarHistorial.getText().trim();
            if (!texto.isEmpty()) {
                filtros.add(javax.swing.RowFilter.regexFilter("(?i)" + java.util.regex.Pattern.quote(texto)));
            }
        }

        // 1.1. Filtro exclusivo por número de mesa (Columna 3: N° Mesa) para doble verificación
        if (txtFiltroMesa != null) {
            String rawMesa = txtFiltroMesa.getText().trim();
            if (!rawMesa.isEmpty()) {
                String limpio = rawMesa.replaceAll("(?i)[^0-9—]", "").trim();
                if (limpio.isEmpty()) {
                    limpio = rawMesa;
                }
                if (rawMesa.equalsIgnoreCase("rapido") || rawMesa.equalsIgnoreCase("barra") || rawMesa.equals("0")) {
                    limpio = "—";
                }
                filtros.add(javax.swing.RowFilter.regexFilter("(?i)^" + java.util.regex.Pattern.quote(limpio) + "$", 3));
            }
        }

        // 2. Filtro de estado ("PENDIENTE" o "FINALIZADO") en columna 6
        if (filtroEstadoSeleccionado != null && !filtroEstadoSeleccionado.isBlank()) {
            filtros.add(javax.swing.RowFilter.regexFilter("(?i)^" + java.util.regex.Pattern.quote(filtroEstadoSeleccionado) + "$", 6));
        }

        // 3. Filtro por fecha (Hoy o Rango) en columna 4
        if (filtroSoloHoyActivo) {
            String hoy = java.time.LocalDate.now().toString();
            filtros.add(javax.swing.RowFilter.regexFilter("(?i)^" + java.util.regex.Pattern.quote(hoy), 4));
        } else {
            String desde = txtFiltroFechaDesde != null ? txtFiltroFechaDesde.getText().trim() : "";
            String hasta = txtFiltroFechaHasta != null ? txtFiltroFechaHasta.getText().trim() : "";
            if (!desde.isEmpty() || !hasta.isEmpty()) {
                filtros.add(crearFiltroRangoFechas(desde, hasta, 4));
            }
        }

        if (filtros.isEmpty()) {
            sorter.setRowFilter(null);
        } else {
            sorter.setRowFilter(javax.swing.RowFilter.andFilter(filtros));
        }
    }

    private javax.swing.RowFilter<Object, Object> crearFiltroRangoFechas(String desdeStr, String hastaStr, int colFecha) {
        LocalDate parsedDesde = null;
        LocalDate parsedHasta = null;
        try {
            if (desdeStr != null && !desdeStr.isBlank()) {
                parsedDesde = LocalDate.parse(desdeStr.trim());
            }
        } catch (Exception ignored) {
        }
        try {
            if (hastaStr != null && !hastaStr.isBlank()) {
                parsedHasta = LocalDate.parse(hastaStr.trim());
            }
        } catch (Exception ignored) {
        }

        final LocalDate d = parsedDesde;
        final LocalDate h = parsedHasta;

        return new javax.swing.RowFilter<Object, Object>() {
            @Override
            public boolean include(Entry<?, ?> entry) {
                Object val = entry.getValue(colFecha);
                if (val == null) return false;
                String fechaTexto = val.toString().trim();
                if (fechaTexto.isEmpty()) return false;
                String fechaParte = fechaTexto.length() >= 10 ? fechaTexto.substring(0, 10) : fechaTexto;
                try {
                    LocalDate f = LocalDate.parse(fechaParte);
                    if (d != null && f.isBefore(d)) return false;
                    if (h != null && f.isAfter(h)) return false;
                    return true;
                } catch (Exception ex) {
                    return false;
                }
            }
        };
    }

    public javax.swing.JButton getBtnFiltroHoy() { return btnFiltroHoy; }
    public javax.swing.JButton getBtnFiltroPendientes() { return btnFiltroPendientes; }
    public javax.swing.JButton getBtnFiltroFinalizados() { return btnFiltroFinalizados; }
    public javax.swing.JTextField getTxtFiltroFechaDesde() { return txtFiltroFechaDesde; }
    public javax.swing.JTextField getTxtFiltroFechaHasta() { return txtFiltroFechaHasta; }
    public javax.swing.JButton getBtnLimpiarFiltrosHistorial() { return btnLimpiarFiltrosHistorial; }
    public javax.swing.JButton getBtnReimprimirHistorial() { return btnReimprimirHistorial; }
    public javax.swing.JButton getBtnReimprimirComandaHistorial() { return btnReimprimirComandaHistorial; }
    public javax.swing.JButton getBtnPrevisualizarHistorial() { return btnPrevisualizarHistorial; }
    public javax.swing.JButton getBtnPrevisualizarPedido() { return btnPrevisualizarPedido; }
    public javax.swing.JButton getBtnPdfPedido() { return btnPdfPedido; }
    public javax.swing.JButton getBtnPreFacturaPedido() { return btnPreFacturaPedido; }
    public javax.swing.JButton getBtnCortesiaPedido() { return btnCortesiaPedido; }
    public javax.swing.JButton getBtnAnularFuga() { return btnAnularFuga; }
    public javax.swing.JLabel getLblDesgloseFiscalFinalizar() { return lblDesgloseFiscalFinalizar; }
    public javax.swing.JButton getBtnReactivarPlato() { return btnReactivarPlato; }
    public javax.swing.JSpinner getSpMesesRetencion() { return spMesesRetencion; }
    public javax.swing.JButton getBtnPurgarHistorial() { return btnPurgarHistorial; }
    public javax.swing.JButton getBtnCierreParcial() { return btnCierreParcial; }
    public javax.swing.JButton getBtnCierreTotal() { return btnCierreTotal; }
    public javax.swing.JCheckBox getChkImprimirLogoTicket() { return chkImprimirLogoTicket; }
    public javax.swing.JCheckBox getChkImprimirComandaCocina() { return chkImprimirComandaCocina; }
    public javax.swing.JCheckBox getChkImprimirComandaLocal() { return chkImprimirComandaLocal; }
    public javax.swing.JTextField getTxtImpresoraCocinaIp() { return txtImpresoraCocinaIp; }
    public javax.swing.JTextField getTxtImpresoraCocinaPuerto() { return txtImpresoraCocinaPuerto; }
    public javax.swing.JCheckBox getChkPantallaCocina() { return chkPantallaCocina; }
    public javax.swing.JTextField getTxtClienteNombreFac() { return txtClienteNombreFac; }
    public javax.swing.JTextField getTxtClienteDocFac() { return txtClienteDocFac; }
    public javax.swing.JButton getBtnFinalizar() { return btnFinalizar; }
    public void volverAInicioSeleccionSalaPublica() { volverAInicioSeleccionSala(); }
    public void mostrarPedidoEnPantallaPublica(Modelo.Pedidos ped, java.util.List<Modelo.DetallePedido> detalles) { mostrarPedidoEnPantalla(ped, detalles); }
    public void mostrarResumenCobroExitosoPublico(int idPedido, String mesaInfo, String totalInfo, java.util.List<Modelo.PagoPedido> pagos) { mostrarResumenCobroExitoso(idPedido, mesaInfo, totalInfo, pagos); }
    public void cargarPedidoEnPantallaPublica(int id, boolean permitirFinalizar) { cargarPedidoEnPantalla(id, permitirFinalizar); }
    public javax.swing.JTable getTablePedidos() { return TablePedidos; }
    public javax.swing.JTable getTablaPagosFac() { return tablaPagosFac; }

    /** Compatibilidad con llamadas legadas: la impresión ahora requiere la marcha incremental exacta. */
    @Deprecated
    public void imprimirComandaCocinaSiHabilitada(int idPedido, boolean esActualizacion) {
        java.util.logging.Logger.getLogger(Sistema.class.getName()).fine(
                "Se omite impresión heredada del pedido #" + idPedido + "; use una ComandaMarcha persistida.");
    }

    public boolean isImprimirComandaLocal() {
        return imprimirComandaLocalActual;
    }

    private void reintentarComandasRemotasPendientes(boolean forzar) {
        if (!esModoRemoto()) {
            return;
        }
        if (!forzar && colaComandasRemotasReintentada) {
            return;
        }
        colaComandasRemotasReintentada = true;
        Thread.ofVirtual().name("Reintento-Cola-Comandas-Remotas").start(() -> {
            for (var pendiente : infraestructura.impresion.ColaComandasRemotasPendientes.listarPendientes()) {
                Servicio.ServicioComandaCocina.imprimirAsync(
                        pendiente.marcha(), pendiente.nombreSala(), pendiente.numMesa(),
                        pendiente.nombreMesonero());
            }
        });
    }

    private boolean debeEmitirComandaCocina() {
        if (chkImprimirComandaCocina == null || !chkImprimirComandaCocina.isSelected()) return false;
        if (!java.awt.GraphicsEnvironment.isHeadless() && isDisplayable()
                && !Boolean.getBoolean("test.headless") && !Boolean.getBoolean("modo.automatizado")) {
            int opcion = JOptionPane.showConfirmDialog(this,
                    "¿Desea imprimir la comanda en cocina para este pedido?",
                    "Comanda de Cocina",
                    JOptionPane.YES_NO_OPTION,
                    JOptionPane.QUESTION_MESSAGE);
            if (opcion != JOptionPane.YES_OPTION) {
                mostrarAvisoEnBanda("Impresión de comanda omitida por el operador");
                return false;
            }
        }
        return true;
    }

    private void imprimirComandaCocina(Modelo.ComandaMarcha marcha) {
        if (marcha == null) return;
        new Thread(() -> {
            try {
                Modelo.Pedidos ped = pedidosControlador.verPedido(marcha.idPedido());
                if (ped == null) return;
                String salaNom = "Sala " + ped.getId_sala();
                for (Modelo.Salas s : salasControlador.listar()) {
                    if (s.getId() == ped.getId_sala()) {
                        salaNom = s.getNombre();
                        break;
                    }
                }
                String mesoneroNom = ped.getMesoneroNombre() != null ? ped.getMesoneroNombre() : ped.getUsuario();
                Servicio.ServicioComandaCocina.imprimirAsync(marcha, salaNom, ped.getNum_mesa(), mesoneroNom);
            } catch (Exception ex) {
                java.util.logging.Logger.getLogger(Sistema.class.getName())
                        .log(java.util.logging.Level.WARNING, "Error al imprimir comanda de cocina para pedido #" + marcha.idPedido() + ": " + ex.getMessage());
            }
        }, "Hilo-Verif-Comanda-Cocina").start();
    }
    public Servicio.CierreCajaServicio getCierreCajaServicio() { return cierreCajaServicio; }
    public void setCierreCajaServicio(Servicio.CierreCajaServicio servicio) { this.cierreCajaServicio = servicio; }

    public javax.swing.JComboBox<String> getCbImpresorasConfig() { return cbImpresorasConfig; }
    public javax.swing.JComboBox<Modelo.ModoSalidaTicket> getCbModoSalidaConfig() { return cbModoSalidaConfig; }
    public javax.swing.JComboBox<Modelo.ModoSalidaTicket> getCbModoSalidaFinalizar() { return cbModoSalidaFinalizar; }
    public javax.swing.JComboBox<Modelo.ModoSalidaTicket> getCbModoSalidaHistorial() { return cbModoSalidaHistorial; }
    public javax.swing.JComboBox<Modelo.ModoSalidaTicket> getCbModoSalidaClientes() { return cbModoSalidaClientes; }
    public javax.swing.JButton getBtnRefrescarImpresoras() { return btnRefrescarImpresoras; }
    public javax.swing.JButton getBtnActualizarConfig() { return btnActualizarConfig; }
    public com.restaurante.swing.cliente.AdaptadorVariantesHttp getAdaptadorVariantesHttp() {
        return adaptadorVariantesHttp;
    }

    public javax.swing.JButton getBtnProbarImpresion() { return btnProbarImpresion; }
    public javax.swing.JButton getBtnAnularPedido() { return btnAnularPedido; }
    public javax.swing.JButton getBtnDepurarPendientesFecha() { return btnDepurarPendientesFecha; }
    public javax.swing.JButton getBtnReporteAnulados() { return btnReporteAnulados; }
    public javax.swing.JButton getBtnLibroVentasSeniat() { return btnLibroVentasSeniat; }
    public javax.swing.JTextField getTxtBuscarHistorial() { return txtBuscarHistorial; }
    public javax.swing.JTextField getTxtFiltroMesa() { return txtFiltroMesa; }
    public javax.swing.JButton getBtnAuditoriaPedido() { return btnAuditoriaPedido; }
    public javax.swing.JButton getBtnCobrarHistorialModal() { return btnCobrarHistorialModal; }
    public javax.swing.JLabel getLblBannerTasa() { return lblBannerTasa; }
    public javax.swing.JLabel getLblFechaTasaConfig() { return lblFechaTasaConfig; }
    public Servicio.ServicioRespaldoBaseDatos getServicioRespaldo() { return servicioRespaldo; }

    public void cambiarModoSalidaGlobal(Modelo.ModoSalidaTicket nuevoModo) {
        if (nuevoModo == null || sincronizandoModoSalida) {
            return;
        }
        sincronizandoModoSalida = true;
        try {
            Servicio.ServicioImpresionTicket.setModoGlobal(nuevoModo);
            if (cbModoSalidaConfig != null && cbModoSalidaConfig.getSelectedItem() != nuevoModo) {
                cbModoSalidaConfig.setSelectedItem(nuevoModo);
            }
            if (cbModoSalidaFinalizar != null && cbModoSalidaFinalizar.getSelectedItem() != nuevoModo) {
                cbModoSalidaFinalizar.setSelectedItem(nuevoModo);
            }
            if (cbModoSalidaHistorial != null && cbModoSalidaHistorial.getSelectedItem() != nuevoModo) {
                cbModoSalidaHistorial.setSelectedItem(nuevoModo);
            }
            if (cbModoSalidaClientes != null && cbModoSalidaClientes.getSelectedItem() != nuevoModo) {
                cbModoSalidaClientes.setSelectedItem(nuevoModo);
            }
        } finally {
            sincronizandoModoSalida = false;
        }
    }

    public void refrescarImpresorasEnCombo(String seleccionPrevia) {
        refrescarImpresorasEnCombo(seleccionPrevia, Servicio.ServicioImpresionTicket.listarImpresorasDisponibles());
    }

    public void refrescarImpresorasEnCombo(String seleccionPrevia, java.util.List<String> impresoras) {
        if (cbImpresorasConfig == null) {
            return;
        }
        sincronizandoImpresora = true;
        try {
            cbImpresorasConfig.removeAllItems();
            cbImpresorasConfig.addItem("DEFAULT");
            java.util.List<String> lista = impresoras != null ? impresoras : java.util.List.of();
            for (String imp : lista) {
                cbImpresorasConfig.addItem(imp);
            }
            if (seleccionPrevia != null && !seleccionPrevia.trim().isEmpty()) {
                boolean encontrado = false;
                for (int i = 0; i < cbImpresorasConfig.getItemCount(); i++) {
                    if (seleccionPrevia.equalsIgnoreCase(cbImpresorasConfig.getItemAt(i))) {
                        cbImpresorasConfig.setSelectedIndex(i);
                        encontrado = true;
                        break;
                    }
                }
                if (!encontrado && !"DEFAULT".equalsIgnoreCase(seleccionPrevia)) {
                    cbImpresorasConfig.addItem(seleccionPrevia);
                    cbImpresorasConfig.setSelectedItem(seleccionPrevia);
                }
            } else {
                cbImpresorasConfig.setSelectedIndex(0);
            }
        } finally {
            sincronizandoImpresora = false;
        }
    }

    public void probarImpresionTicket() {
        String imp = (cbImpresorasConfig != null && cbImpresorasConfig.getSelectedItem() != null)
                ? cbImpresorasConfig.getSelectedItem().toString()
                : "DEFAULT";
        Modelo.ModoSalidaTicket modo = (cbModoSalidaConfig != null && cbModoSalidaConfig.getSelectedItem() instanceof Modelo.ModoSalidaTicket m)
                ? m
                : Servicio.ServicioImpresionTicket.getModoGlobal();

        if (btnProbarImpresion != null) {
            btnProbarImpresion.setEnabled(false);
        }
        setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.WAIT_CURSOR));

        new javax.swing.SwingWorker<Boolean, Void>() {
            @Override
            protected Boolean doInBackground() {
                return Servicio.ServicioImpresionTicket.imprimirTicketPrueba(imp, modo);
            }

            @Override
            protected void done() {
                setCursor(java.awt.Cursor.getDefaultCursor());
                if (btnProbarImpresion != null) {
                    btnProbarImpresion.setEnabled(true);
                }
                try {
                    boolean ok = get();
                    if (ok) {
                        mostrarAvisoEnBanda("Ticket de prueba enviado a " + imp + " (" + modo.getEtiqueta() + ")");
                    } else {
                        JOptionPane.showMessageDialog(Sistema.this,
                                "No se pudo completar la prueba de impresión hacia '" + imp + "'. Revise la conexión de la tickera.",
                                "Error de Impresión", JOptionPane.WARNING_MESSAGE);
                    }
                } catch (Exception ex) {
                    JOptionPane.showMessageDialog(Sistema.this,
                            "Error ejecutando la prueba de impresión: " + mensajeError(ex),
                            "Error de Impresión", JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    public void solicitarCierreCaja(Modelo.CierreCaja.TipoCierre tipo) {
        if (!autorizar(PoliticaAcceso.Accion.GESTIONAR_CIERRE_CAJA)) return;

        String fechaDefecto = java.time.LocalDate.now().toString();
        javax.swing.JTextField txtFecha = new javax.swing.JTextField(fechaDefecto, 10);
        txtFecha.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 13));

        javax.swing.JPanel panel = new javax.swing.JPanel(new java.awt.GridLayout(0, 1, 6, 6));
        String desc = tipo == Modelo.CierreCaja.TipoCierre.TOTAL
                ? "<html><b>¿Desea generar el CIERRE TOTAL (CORTE Z) del día?</b><br><small>Resume la jornada completa definitiva y totaliza ventas, impuestos y formas de pago.</small></html>"
                : "<html><b>¿Desea generar el CIERRE PARCIAL (CORTE X) del día?</b><br><small>Arqueo preliminar de caja al momento actual (cambio de turno o corte temporal).</small></html>";
        panel.add(new javax.swing.JLabel(desc));
        panel.add(new javax.swing.JLabel("Fecha de la jornada a cerrar (AAAA-MM-DD):"));
        panel.add(txtFecha);
        javax.swing.JLabel alertaFecha = new javax.swing.JLabel(" ");
        alertaFecha.setForeground(COLOR_PELIGRO);
        panel.add(alertaFecha);
        javax.swing.JTextField txtEfectivoContadoBs = new javax.swing.JTextField("", 10);
        txtEfectivoContadoBs.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 13));
        panel.add(new javax.swing.JLabel("Efectivo Contado en Gaveta (Bs. - dejar vacío para omitir):"));
        panel.add(txtEfectivoContadoBs);
        javax.swing.JLabel alertaEfectivoBs = new javax.swing.JLabel(" ");
        alertaEfectivoBs.setForeground(COLOR_PELIGRO);
        panel.add(alertaEfectivoBs);
        javax.swing.JTextField txtEfectivoContadoUsd = new javax.swing.JTextField("", 10);
        txtEfectivoContadoUsd.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 13));
        panel.add(new javax.swing.JLabel("Efectivo Contado en Gaveta ($ USD - dejar vacío para omitir):"));
        panel.add(txtEfectivoContadoUsd);
        javax.swing.JLabel alertaEfectivoUsd = new javax.swing.JLabel(" ");
        alertaEfectivoUsd.setForeground(COLOR_PELIGRO);
        panel.add(alertaEfectivoUsd);
        javax.swing.JComboBox<Modelo.ModoSalidaTicket> cbDestinoCierre = new javax.swing.JComboBox<>(Modelo.ModoSalidaTicket.values());
        cbDestinoCierre.setSelectedItem(Servicio.ServicioImpresionTicket.getModoGlobal());
        panel.add(new javax.swing.JLabel("Destino de Impresión:"));
        panel.add(cbDestinoCierre);

        javax.swing.JDialog dialogoCierre = new javax.swing.JDialog(this, tipo.getEtiqueta(), true);
        dialogoCierre.setDefaultCloseOperation(javax.swing.WindowConstants.DISPOSE_ON_CLOSE);
        dialogoCierre.add(panel, java.awt.BorderLayout.CENTER);
        javax.swing.JButton imprimir = new javax.swing.JButton("Imprimir Directo (80mm)");
        javax.swing.JButton previsualizar = new javax.swing.JButton("Previsualizar");
        javax.swing.JButton cancelar = new javax.swing.JButton("Cancelar");
        JPanel botonesCierre = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        botonesCierre.add(cancelar);
        botonesCierre.add(previsualizar);
        botonesCierre.add(imprimir);
        dialogoCierre.add(botonesCierre, java.awt.BorderLayout.SOUTH);
        java.util.concurrent.atomic.AtomicInteger seleccionRef = new java.util.concurrent.atomic.AtomicInteger(-1);
        Runnable validarYContinuar = () -> {
            alertaFecha.setText(" ");
            alertaEfectivoBs.setText(" ");
            alertaEfectivoUsd.setText(" ");
            String fechaIngresada = txtFecha.getText().trim();
            try {
                java.time.LocalDate parsed = java.time.LocalDate.parse(fechaIngresada.isEmpty() ? fechaDefecto : fechaIngresada,
                        java.time.format.DateTimeFormatter.ISO_LOCAL_DATE);
                if (parsed.isAfter(java.time.LocalDate.now())) {
                    alertaFecha.setText("La fecha del cierre no puede ser futura.");
                    txtFecha.setBorder(javax.swing.BorderFactory.createLineBorder(COLOR_PELIGRO, 2));
                    txtFecha.requestFocusInWindow();
                    return;
                }
            } catch (Exception ex) {
                alertaFecha.setText("Usa una fecha válida con formato AAAA-MM-DD.");
                txtFecha.setBorder(javax.swing.BorderFactory.createLineBorder(COLOR_PELIGRO, 2));
                txtFecha.requestFocusInWindow();
                return;
            }
            if (!montoArqueoValido(txtEfectivoContadoBs, alertaEfectivoBs)
                    || !montoArqueoValido(txtEfectivoContadoUsd, alertaEfectivoUsd)) return;
        };
        imprimir.addActionListener(e -> {
            validarYContinuar.run();
            if (alertaFecha.getText().isBlank() && alertaEfectivoBs.getText().isBlank() && alertaEfectivoUsd.getText().isBlank()) {
                seleccionRef.set(0);
                dialogoCierre.dispose();
            }
        });
        previsualizar.addActionListener(e -> {
            validarYContinuar.run();
            if (alertaFecha.getText().isBlank() && alertaEfectivoBs.getText().isBlank() && alertaEfectivoUsd.getText().isBlank()) {
                seleccionRef.set(1);
                dialogoCierre.dispose();
            }
        });
        cancelar.addActionListener(e -> dialogoCierre.dispose());
        dialogoCierre.pack();
        dialogoCierre.setLocationRelativeTo(this);
        aplicarTooltipsDefecto(dialogoCierre.getContentPane());
        dialogoCierre.setVisible(true);
        int seleccion = seleccionRef.get();
        if (seleccion < 0) return;

        if (seleccion == 0 || seleccion == 1) {
            if (cbDestinoCierre.getSelectedItem() instanceof Modelo.ModoSalidaTicket m) {
                cambiarModoSalidaGlobal(m);
            }
            String fecha = txtFecha.getText().trim();
            if (fecha.isEmpty()) {
                fecha = fechaDefecto;
            }
            java.time.LocalDate fechaParsed;
            try {
                fechaParsed = java.time.LocalDate.parse(fecha, java.time.format.DateTimeFormatter.ISO_LOCAL_DATE);
            } catch (Exception ex) {
                mostrarAlertaCampo(txtFecha, "Usa una fecha válida con formato AAAA-MM-DD.");
                return;
            }
            if (fechaParsed.isAfter(java.time.LocalDate.now())) {
                mostrarAlertaCampo(txtFecha, "La fecha del cierre no puede ser futura.");
                return;
            }

            java.math.BigDecimal efBs = null;
            String efBsTxt = txtEfectivoContadoBs.getText().trim();
            if (!efBsTxt.isEmpty()) {
                try {
                    efBs = new java.math.BigDecimal(efBsTxt.replace(',', '.'));
                    if (efBs.compareTo(java.math.BigDecimal.ZERO) < 0) {
                        mostrarAlertaCampo(txtEfectivoContadoBs, "El efectivo contado en Bs. no puede ser negativo.");
                        return;
                    }
                } catch (NumberFormatException ex) {
                    mostrarAlertaCampo(txtEfectivoContadoBs, "Ingresa un monto válido o deja el campo vacío.");
                    return;
                }
            }

            java.math.BigDecimal efUsd = null;
            String efUsdTxt = txtEfectivoContadoUsd.getText().trim();
            if (!efUsdTxt.isEmpty()) {
                try {
                    efUsd = new java.math.BigDecimal(efUsdTxt.replace(',', '.'));
                    if (efUsd.compareTo(java.math.BigDecimal.ZERO) < 0) {
                        mostrarAlertaCampo(txtEfectivoContadoUsd, "El efectivo contado en USD no puede ser negativo.");
                        return;
                    }
                } catch (NumberFormatException ex) {
                    mostrarAlertaCampo(txtEfectivoContadoUsd, "Ingresa un monto válido o deja el campo vacío.");
                    return;
                }
            }

            if (fechaParsed.isBefore(java.time.LocalDate.now()) && (efBs != null || efUsd != null)) {
                int confArqueoPasado = JOptionPane.showConfirmDialog(this,
                        "Está realizando un arqueo de efectivo físico para una jornada anterior (" + fecha + ").\n"
                        + "¿Desea continuar con los montos de efectivo ingresados?",
                        "Confirmar Arqueo en Fecha Pasada", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
                if (confArqueoPasado != JOptionPane.YES_OPTION) {
                    return;
                }
            }

            final java.math.BigDecimal fEfBs = efBs;
            final java.math.BigDecimal fEfUsd = efUsd;
            String usuarioEmisor = (LabelVendedor != null && !LabelVendedor.getText().isBlank())
                    ? LabelVendedor.getText().trim() : "Sistema";
            boolean esImpresionDirecta = (seleccion == 0);

            final String fFecha = fecha;
            new javax.swing.SwingWorker<Servicio.CierreCajaServicio.ResultadoCierre, Void>() {
                @Override
                protected Servicio.CierreCajaServicio.ResultadoCierre doInBackground() throws Exception {
                    if (pedidosControlador.soportaCobroFiscalRemoto()) {
                        java.time.LocalDate jornada = java.time.LocalDate.parse(fFecha);
                        java.math.BigDecimal declaradoBs = fEfBs != null ? fEfBs : java.math.BigDecimal.ZERO.setScale(2);
                        java.math.BigDecimal declaradoUsd = fEfUsd != null ? fEfUsd : java.math.BigDecimal.ZERO.setScale(2);
                        var solicitud = new com.restaurante.shared.dto.SolicitudCierreCajaDto(
                                tipo == Modelo.CierreCaja.TipoCierre.TOTAL ? "TOTAL" : "PARCIAL",
                                jornada, declaradoBs, declaradoUsd);
                        com.restaurante.shared.dto.ArqueoCajaDto arqueo;
                        if (esImpresionDirecta) {
                            String huella = solicitud.toString();
                            String espacio = "cierre:" + jornada;
                            String clave = clavesIdempotencia.clavePara(espacio, huella);
                            var cierre = pedidosControlador.cerrarCajaRemoto(clave, solicitud);
                            clavesIdempotencia.olvidar(espacio, huella);
                            arqueo = cierre.arqueo();
                        } else {
                            arqueo = pedidosControlador.consultarArqueoRemoto(jornada);
                        }
                        Modelo.Config configRemota = adaptadorConfigHttp != null
                                ? adaptadorConfigHttp.cargarEmpresa() : obtenerEmpresaOffEdt();
                        Modelo.CierreCaja modelo = modeloCierreDesdeArqueo(arqueo, tipo, usuarioEmisor,
                                declaradoBs, declaradoUsd);
                        java.nio.file.Path archivo = new Servicio.GeneradorPdfCierre().generar(modelo, configRemota);
                        Servicio.ResultadoSalidaTicket salida;
                        if (esImpresionDirecta) {
                            boolean enviado = Servicio.ServicioImpresionTicket.procesarSalida(archivo);
                            salida = enviado ? Servicio.ResultadoSalidaTicket.spooler("Spooler local")
                                    : Servicio.ResultadoSalidaTicket.fallo("Cierre remoto", "El spooler local no aceptó el PDF.");
                        } else {
                            boolean abierto = Servicio.ServicioImpresionTicket.abrirVisor(archivo);
                            salida = abierto ? Servicio.ResultadoSalidaTicket.visor("Visor local", "PDF abierto para revisión.")
                                    : Servicio.ResultadoSalidaTicket.fallo("Cierre remoto", "El visor local no aceptó el PDF.");
                        }
                        return new Servicio.CierreCajaServicio.ResultadoCierre(archivo, salida);
                    }
                    if (cierreCajaServicio == null) {
                        cierreCajaServicio = new Servicio.CierreCajaServicio(
                                new Modelo.CierreCajaDao(),
                                () -> conf != null ? conf : obtenerEmpresaOffEdt(),
                                new Servicio.GeneradorPdfCierre());
                    }
                    Servicio.CierreCajaServicio.ResultadoCierre resultadoGenerado;
                    try {
                        if (esImpresionDirecta) {
                            resultadoGenerado = cierreCajaServicio.imprimirCierre(fFecha, tipo, usuarioEmisor, fEfBs, fEfUsd);
                        } else {
                            resultadoGenerado = cierreCajaServicio.previsualizarCierre(fFecha, tipo, usuarioEmisor, fEfBs, fEfUsd);
                        }
                    } finally {
                        if (tipo == Modelo.CierreCaja.TipoCierre.TOTAL) {
                            try {
                                if (adaptadorOperacionHttp != null) {
                                    adaptadorOperacionHttp.crearRespaldo();
                                } else if (!pedidosControlador.soportaCobroFiscalRemoto()) {
                                    servicioRespaldo.crearRespaldoAutomaticoSiEsNecesario();
                                }
                            } catch (Exception ex) {
                                java.util.logging.Logger.getLogger(Sistema.class.getName())
                                        .log(java.util.logging.Level.WARNING, "Aviso creando respaldo automático al cierre Z: " + ex.getMessage());
                            }
                        }
                    }
                    return resultadoGenerado;
                }

                @Override
                protected void done() {
                    try {
                        Servicio.CierreCajaServicio.ResultadoCierre resultado = get();
                        if (esImpresionDirecta) {
                            Servicio.ResultadoSalidaTicket salida = resultado.salidaTicket();
                            String detalleDestino = salida == null ? "sin resultado de salida."
                                    : switch (salida.estado()) {
                                        case ENVIADO_A_SPOOLER -> "enviado al spooler (" + salida.canal() + ").";
                                        case ABIERTO_EN_VISOR -> "abierto en visor PDF.";
                                        case FALLO -> "falló la salida del ticket: " + salida.detalleError();
                                    };
                            mostrarAvisoEnBanda("Cierre " + tipo.getEtiqueta() + " procesado (" + detalleDestino + ")");
                        }
                    } catch (Exception ex) {
                        JOptionPane.showMessageDialog(Sistema.this,
                                "No se pudo completar el " + tipo.getEtiqueta() + ": " + mensajeError(ex),
                                "Error en Cierre de Caja", JOptionPane.ERROR_MESSAGE);
                    }
                }
            }.execute();
        }
    }

    private boolean montoArqueoValido(JTextField campo, JLabel alerta) {
        String texto = campo.getText().trim();
        if (texto.isEmpty()) return true;
        try {
            BigDecimal monto = new BigDecimal(texto.replace(',', '.'));
            if (monto.signum() < 0 || monto.scale() > 2) throw new NumberFormatException();
            return true;
        } catch (NumberFormatException ex) {
            alerta.setText("Ingresa un monto no negativo con hasta dos decimales, o deja el campo vacío.");
            campo.setBorder(javax.swing.BorderFactory.createLineBorder(COLOR_PELIGRO, 2));
            campo.requestFocusInWindow();
            return false;
        }
    }

    void purgarHistorialPedidos() {
        if (!autorizar(PoliticaAcceso.Accion.EDITAR_CONFIGURACION) || !politicaAcceso.esAdministrador()) {
            JOptionPane.showMessageDialog(this, "Solo los administradores pueden purgar el historial de pedidos.",
                    "Acceso Denegado", JOptionPane.WARNING_MESSAGE);
            return;
        }

        int meses = 24;
        if (spMesesRetencion != null) {
            meses = (Integer) spMesesRetencion.getValue();
        }
        if (meses < 1) {
            mostrarAlertaCampo(spMesesRetencion, "El período de retención debe ser de al menos 1 mes.");
            return;
        }

        // Diálogo 1: Confirmación de purga irreversible
        int pregunta = JOptionPane.showConfirmDialog(this,
                "¿Eliminar pedidos finalizados anteriores a " + meses + " meses? Esta acción es irreversible.",
                "Confirmar Purga Histórica", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (pregunta != JOptionPane.YES_OPTION) {
            return;
        }

        // Diálogo 2: Contraseña de administrador obligatoria
        javax.swing.JPasswordField pwd = new javax.swing.JPasswordField(18);
        javax.swing.JDialog dialogoClave = new javax.swing.JDialog(this, "Autorización de administrador", true);
        dialogoClave.setLayout(new java.awt.BorderLayout(8, 8));
        JPanel panelClave = new JPanel(new java.awt.BorderLayout(6, 6));
        panelClave.setBorder(javax.swing.BorderFactory.createEmptyBorder(12, 12, 4, 12));
        panelClave.add(new JLabel("Ingrese la contraseña de administrador para autorizar la purga:"), java.awt.BorderLayout.NORTH);
        panelClave.add(pwd, java.awt.BorderLayout.CENTER);
        JLabel alertaClave = new JLabel(" ");
        alertaClave.setForeground(COLOR_PELIGRO);
        panelClave.add(alertaClave, java.awt.BorderLayout.SOUTH);
        dialogoClave.add(panelClave, java.awt.BorderLayout.CENTER);
        JButton confirmarClave = new JButton("Autorizar purga");
        JButton cancelarClave = new JButton("Cancelar");
        JPanel botonesClave = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        botonesClave.add(cancelarClave);
        botonesClave.add(confirmarClave);
        dialogoClave.add(botonesClave, java.awt.BorderLayout.SOUTH);
        java.util.concurrent.atomic.AtomicBoolean claveConfirmada = new java.util.concurrent.atomic.AtomicBoolean();
        confirmarClave.addActionListener(e -> {
            char[] pass = pwd.getPassword();
            boolean vacio = pass.length == 0 || LoginDao.esBlanco(pass);
            java.util.Arrays.fill(pass, '\0');
            if (vacio) {
                alertaClave.setText("La contraseña es obligatoria.");
                pwd.setBorder(javax.swing.BorderFactory.createLineBorder(COLOR_PELIGRO, 2));
                pwd.requestFocusInWindow();
                return;
            }
            claveConfirmada.set(true);
            dialogoClave.dispose();
        });
        cancelarClave.addActionListener(e -> {
            pwd.setText("");
            dialogoClave.dispose();
        });
        dialogoClave.getRootPane().setDefaultButton(confirmarClave);
        dialogoClave.pack();
        dialogoClave.setLocationRelativeTo(this);
        aplicarTooltipsDefecto(dialogoClave.getContentPane());
        dialogoClave.setVisible(true);
        if (!claveConfirmada.get()) {
            pwd.setText("");
            return;
        }

        char[] claveChars = pwd.getPassword();
        pwd.setText("");

        String correoAdminTemp = (usuarioActual != null && usuarioActual.getCorreo() != null)
                ? usuarioActual.getCorreo().trim() : "";
        if (correoAdminTemp.isEmpty()) {
            String inputCorreo = JOptionPane.showInputDialog(this,
                    "Confirme el usuario o correo del administrador:", "Identificación de Administrador",
                    JOptionPane.QUESTION_MESSAGE);
            if (inputCorreo == null || inputCorreo.trim().isEmpty()) {
                java.util.Arrays.fill(claveChars, '\0');
                return;
            }
            correoAdminTemp = inputCorreo.trim();
        }
        final String correoAdmin = correoAdminTemp;

        final int mesesFinal = meses;
        if (btnPurgarHistorial != null) {
            btnPurgarHistorial.setEnabled(false);
        }
        setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.WAIT_CURSOR));

        new javax.swing.SwingWorker<Integer, Void>() {
            @Override
            protected Integer doInBackground() throws Exception {
                try {
                    AutenticacionServicio auth = new AutenticacionServicio(lgDao);
                    java.util.Optional<Usuario> usuarioAuth = auth.autenticar(correoAdmin, claveChars);
                    if (usuarioAuth.isEmpty() || !"Administrador".equalsIgnoreCase(usuarioAuth.get().getRol())) {
                        throw Modelo.ErrorAplicacionException.validacion(
                                "Contraseña incorrecta o usuario sin permisos de administrador.");
                    }
                } finally {
                    java.util.Arrays.fill(claveChars, '\0');
                }
                return pedidosControlador.purgarPedidosFinalizados(mesesFinal);
            }

            @Override
            protected void done() {
                setCursor(java.awt.Cursor.getDefaultCursor());
                if (btnPurgarHistorial != null) {
                    btnPurgarHistorial.setEnabled(politicaAcceso.esAdministrador());
                }
                try {
                    int eliminados = get();
                    mostrarAvisoEnBanda("Purga completada: " + eliminados + " pedidos finalizados eliminados");
                    if (jTabbedPane1.getSelectedIndex() == 5) {
                        ListarPedidos();
                    }
                    RefrescoVistas.notificar(RefrescoVistas.HISTORIAL);
                    RefrescoVistas.notificar(RefrescoVistas.DASHBOARD);
                } catch (Exception ex) {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    if (cause instanceof Modelo.ErrorAplicacionException) {
                        JOptionPane.showMessageDialog(Sistema.this,
                                cause.getMessage(),
                                "Autenticación Fallida", JOptionPane.ERROR_MESSAGE);
                    } else {
                        JOptionPane.showMessageDialog(Sistema.this,
                                "No se pudo completar la purga: " + mensajeError((Exception) (cause instanceof Exception ? cause : ex)),
                                "Error en Purga", JOptionPane.ERROR_MESSAGE);
                    }
                }
            }
        }.execute();
    }

    void mostrarDialogoReactivarPlatos() {
        if (!autorizar(PoliticaAcceso.Accion.GESTIONAR_PLATOS)) {
            return;
        }
        Servicio.ConcurrenciaServicio.ejecutarAsync(
                () -> platosControlador.listarInactivos(),
                inactivos -> {
                    if (inactivos == null || inactivos.isEmpty()) {
                        mostrarAvisoEnBanda("No hay platos desactivados para reactivar");
                        return;
                    }
                    abrirDialogoReactivarPlatos(inactivos);
                },
                err -> JOptionPane.showMessageDialog(this, "Error consultando platos inactivos: " + mensajeError(err),
                        "Error", JOptionPane.ERROR_MESSAGE));
    }

    private void abrirDialogoReactivarPlatos(List<Platos> inactivos) {
        javax.swing.JDialog dialogo = new javax.swing.JDialog(this, "Reactivar Platos Inactivos", true);
        dialogo.setSize(520, 360);
        dialogo.setLocationRelativeTo(this);
        dialogo.setLayout(new java.awt.BorderLayout(10, 10));

        javax.swing.table.DefaultTableModel modeloInactivos = new javax.swing.table.DefaultTableModel(
                new Object[]{"ID", "Nombre", "Precio", "Desactivado En"}, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };

        java.time.format.DateTimeFormatter dtf = java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
        for (Platos p : inactivos) {
            String fechaBaja = p.getDesactivadoEn() != null ? p.getDesactivadoEn().format(dtf) : "-";
            modeloInactivos.addRow(new Object[]{
                    p.getId(),
                    p.getNombre(),
                    p.getPrecioDecimal(),
                    fechaBaja
            });
        }

        javax.swing.JTable tablaInactivos = new javax.swing.JTable(modeloInactivos);
        tablaInactivos.setSelectionMode(javax.swing.ListSelectionModel.SINGLE_SELECTION);
        tablaInactivos.setRowHeight(24);
        Tables.ocultarColumnaModelo(tablaInactivos, 0); // ID interno oculto, sigue en el modelo
        java.util.Map<Integer, String> monedaInact = new java.util.HashMap<>();
        for (int i = 0; i < inactivos.size(); i++) {
            monedaInact.put(i, ub(inactivos.get(i).getMonedaBase()));
        }
        final java.util.Map<Integer, String> monedaInactFija = java.util.Collections.unmodifiableMap(monedaInact);
        Tables.agregarColumnaMoneda(tablaInactivos, 2, mf -> monedaInactFija.getOrDefault(mf, ""));
        Tables.aplicarAlineacionNumerica(tablaInactivos);
        java.util.List<String> monedasInact = new java.util.ArrayList<>();
        for (Platos p : inactivos) {
            monedasInact.add(p.getMonedaBase());
        }
        Tables.fijarCabeceraMoneda(tablaInactivos, 2, monedasInact);
        if (tablaInactivos.getRowCount() > 0) {
            tablaInactivos.setRowSelectionInterval(0, 0);
        }

        javax.swing.JPanel panelBotones = new javax.swing.JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.RIGHT, 10, 10));
        javax.swing.JButton btnConfirmar = new javax.swing.JButton("Reactivar Seleccionado");
        btnConfirmar.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        javax.swing.JButton btnCancelar = new javax.swing.JButton("Cerrar");

        btnConfirmar.addActionListener(e -> {
            int fila = tablaInactivos.getSelectedRow();
            if (fila < 0) {
                JOptionPane.showMessageDialog(dialogo, "Seleccione un plato de la lista para reactivar.",
                        "Aviso", JOptionPane.WARNING_MESSAGE);
                return;
            }
            int id = (int) Tables.valorModelo(tablaInactivos, fila, 0);
            String nombrePlato = Tables.valorModelo(tablaInactivos, fila, 1).toString();
            btnConfirmar.setEnabled(false);
            Servicio.ConcurrenciaServicio.ejecutarAsync(
                    () -> platosControlador.reactivar(id),
                    ok -> {
                        btnConfirmar.setEnabled(true);
                        if (Boolean.TRUE.equals(ok)) {
                            dialogo.dispose();
                            LimpiarPlatos();
                            ListarPlatos(TablePlatos, "");
                            RefrescoVistas.notificar(RefrescoVistas.PLATOS);
                            mostrarAvisoEnBanda("Plato reactivado: " + nombrePlato);
                        } else {
                            JOptionPane.showMessageDialog(dialogo, "No se pudo reactivar el plato.",
                                    "Error", JOptionPane.ERROR_MESSAGE);
                        }
                    },
                    ex -> {
                        btnConfirmar.setEnabled(true);
                        JOptionPane.showMessageDialog(dialogo, "Error al reactivar el plato: " + mensajeError(ex),
                                "Error", JOptionPane.ERROR_MESSAGE);
                    });
        });

        btnCancelar.addActionListener(e -> dialogo.dispose());

        panelBotones.add(btnConfirmar);
        panelBotones.add(btnCancelar);

        javax.swing.JLabel lblTitulo = new javax.swing.JLabel(" Seleccione el plato que desea reactivar en el menú:");
        lblTitulo.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        lblTitulo.setBorder(javax.swing.BorderFactory.createEmptyBorder(8, 10, 4, 10));

        dialogo.add(lblTitulo, java.awt.BorderLayout.NORTH);
        dialogo.add(new javax.swing.JScrollPane(tablaInactivos), java.awt.BorderLayout.CENTER);
        configurarTablaIndividual(tablaInactivos);
        dialogo.add(panelBotones, java.awt.BorderLayout.SOUTH);

        aplicarTooltipsDefecto(dialogo.getContentPane());
        dialogo.setVisible(true);
    }

    private void mostrarErrorCargaPedidos(Throwable error) {
        String mensaje = error instanceof ErrorAplicacionException
                ? error.getMessage()
                : "No se pudo cargar el historial. El detalle quedó registrado.";
        JOptionPane.showMessageDialog(this, mensaje, "Error al cargar historial", JOptionPane.ERROR_MESSAGE);
    }

    public void actualizarEstadoTasaUI() {
        record EstadoTasaVisual(BigDecimal tasa, java.sql.Timestamp ts, boolean desactualizada) { }
        final long miVersionTasa = ++versionEstadoTasa;
        Servicio.ConcurrenciaServicio.ejecutarAsync(
                () -> {
                    if (adaptadorConfigHttp != null) {
                        var estado = adaptadorConfigHttp.consultarEstadoTasaCambio();
                        return new EstadoTasaVisual(
                                estado.tasaDolar(),
                                estado.actualizadoEn() != null ? java.sql.Timestamp.from(estado.actualizadoEn()) : null,
                                estado.desactualizada());
                    }
                    configServicio.recargar();
                    BigDecimal tasa = configServicio.getDecimal(Modelo.ConfigClaves.TASA_DOLAR, null);
                    java.sql.Timestamp ts = (tasa != null && tasa.compareTo(BigDecimal.ZERO) > 0)
                            ? configServicio.getFechaActualizacionTasaDolar() : null;
                    boolean desactualizada = tasa == null
                            || tasa.compareTo(BigDecimal.ZERO) <= 0
                            || configServicio.esTasaDolarDesactualizada();
                    return new EstadoTasaVisual(tasa, ts, desactualizada);
                },
                visual -> {
                    if (miVersionTasa == versionEstadoTasa) {
                        aplicarEstadoTasaEnEdt(visual.tasa(), visual.ts(), visual.desactualizada());
                    }
                },
                ex -> {
                    java.util.logging.Logger.getLogger(Sistema.class.getName())
                            .log(java.util.logging.Level.FINE, "Error al actualizar estado visual de tasa: " + ex.getMessage());
                    if (miVersionTasa == versionEstadoTasa && conf == null) {
                        aplicarErrorEstadoTasaEnEdt();
                    }
                }
        );
    }

    private void aplicarErrorEstadoTasaEnEdt() {
        this.tasaDesactualizadaEnCache = true;
        if (lblBannerTasa != null) {
            lblBannerTasa.setBackground(new java.awt.Color(248, 215, 218));
            lblBannerTasa.setBorder(javax.swing.BorderFactory.createCompoundBorder(
                    javax.swing.BorderFactory.createLineBorder(new java.awt.Color(220, 53, 69), 1),
                    javax.swing.BorderFactory.createEmptyBorder(6, 10, 6, 10)
            ));
            lblBannerTasa.setText("<html><b style='color:#721c24;font-size:11px;'>⚠️ ERROR DE CONEXIÓN EN TASA</b><br>"
                    + "<span style='font-size:12px;font-weight:bold;color:#721c24;'>Reintente en Ajustes</span></html>");
        }
        if (lblEstadoTasa != null) {
            lblEstadoTasa.setText("💵 Tasa: Error red");
            lblEstadoTasa.setForeground(new java.awt.Color(185, 28, 28));
        }
    }

    private void aplicarEstadoTasaEnEdt(BigDecimal tasa, java.sql.Timestamp ts, boolean desactualizada) {
        this.tasaDesactualizadaEnCache = desactualizada;
        if (tasa == null || tasa.compareTo(BigDecimal.ZERO) <= 0) {
            if (lblBannerTasa != null) {
                lblBannerTasa.setBackground(new java.awt.Color(248, 215, 218));
                lblBannerTasa.setBorder(javax.swing.BorderFactory.createCompoundBorder(
                        javax.swing.BorderFactory.createLineBorder(new java.awt.Color(220, 53, 69), 1),
                        javax.swing.BorderFactory.createEmptyBorder(6, 10, 6, 10)
                ));
                lblBannerTasa.setText("<html><b style='color:#721c24;font-size:11px;'>⚠️ TASA NO CONFIGURADA</b><br>"
                        + "<span style='font-size:12px;font-weight:bold;color:#721c24;'>Configure la tasa en Ajustes</span></html>");
            }
            if (lblEstadoTasa != null) {
                lblEstadoTasa.setText("💵 Tasa: No conf.");
                lblEstadoTasa.setForeground(new java.awt.Color(185, 28, 28));
            }
            return;
        }
        String tasaStr = String.format(java.util.Locale.US, "%.2f", tasa);
        String fechaStr = ts != null
                ? ts.toLocalDateTime().format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"))
                : "No registrada";

        if (lblEstadoTasa != null) {
            lblEstadoTasa.setText("💵 Tasa: " + tasaStr + " Bs/$");
            lblEstadoTasa.setForeground(new java.awt.Color(15, 118, 110));
        }

        if (lblBannerTasa != null) {
            if (desactualizada) {
                lblBannerTasa.setBackground(new java.awt.Color(255, 243, 205));
                lblBannerTasa.setBorder(javax.swing.BorderFactory.createCompoundBorder(
                        javax.swing.BorderFactory.createLineBorder(new java.awt.Color(255, 193, 7), 1),
                        javax.swing.BorderFactory.createEmptyBorder(6, 10, 6, 10)
                ));
                lblBannerTasa.setText("<html><b style='color:#856404;font-size:11px;'>⚠️ TASA NO ACTUALIZADA HOY</b><br>"
                        + "<span style='font-size:12px;font-weight:bold;color:#111111;'>Bs. " + tasaStr + " / $</span> "
                        + "<small style='color:#6c757d;'>(Últ: " + fechaStr + ")</small></html>");
            } else {
                lblBannerTasa.setBackground(new java.awt.Color(235, 247, 238));
                lblBannerTasa.setBorder(javax.swing.BorderFactory.createCompoundBorder(
                        javax.swing.BorderFactory.createLineBorder(new java.awt.Color(40, 167, 69), 1),
                        javax.swing.BorderFactory.createEmptyBorder(6, 10, 6, 10)
                ));
                lblBannerTasa.setText("<html><b style='color:#155724;font-size:11px;'>💵 TASA ACTIVA (INGRESADA HOY)</b><br>"
                        + "<span style='font-size:12px;font-weight:bold;color:#111111;'>Bs. " + tasaStr + " / $</span> "
                        + "<small style='color:#6c757d;'>(Act: " + fechaStr + ")</small></html>");
            }
        }

        if (lblFechaTasaConfig != null) {
            if (desactualizada) {
                lblFechaTasaConfig.setText("⚠️ Act: " + fechaStr + " (Sin actualizar hoy)");
                lblFechaTasaConfig.setForeground(new java.awt.Color(180, 40, 40));
            } else {
                lblFechaTasaConfig.setText("Actualizada: " + fechaStr);
                lblFechaTasaConfig.setForeground(new java.awt.Color(40, 120, 40));
            }
        }
    }

    private javax.swing.JPanel crearPanelRespaldoConfig() {
        javax.swing.JPanel panel = new javax.swing.JPanel(new java.awt.BorderLayout(0, 12));
        panel.setBackground(new java.awt.Color(255, 255, 255));
        panel.setBorder(javax.swing.BorderFactory.createEmptyBorder(16, 20, 16, 20));
        javax.swing.JPanel contenido = new javax.swing.JPanel();
        contenido.setLayout(new javax.swing.BoxLayout(contenido, javax.swing.BoxLayout.Y_AXIS));
        contenido.setOpaque(false);
        javax.swing.JLabel lblTitulo = new javax.swing.JLabel("Copias de Seguridad y Restauración de Base de Datos");
        lblTitulo.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        lblTitulo.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 14));
        contenido.add(lblTitulo);
        contenido.add(javax.swing.Box.createVerticalStrut(10));
        javax.swing.JTextArea txtDesc = AjusteTextoUi.crearTextoEnvolvente(
                "Proteja toda la información operativa del restaurante (pedidos, clientes, platos, "
                + "cierres y auditoría) ante posibles cortes de energía, fallas de equipo o errores de disco.\n\n"
                + "• Respaldo Manual: Genera un archivo SQL completo con toda la estructura y registros.\n"
                + "• Respaldo Automático: Se efectúa automáticamente cada día al realizar el Cierre Total (Corte Z).\n"
                + "• Restauración: Permite recuperar la base de datos a partir de cualquier archivo de respaldo .sql.",
                new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 12),
                new java.awt.Color(60, 60, 60));
        contenido.add(txtDesc);
        contenido.add(javax.swing.Box.createVerticalStrut(14));
        javax.swing.JPanel filaBotones = new javax.swing.JPanel(new WrapLayout(java.awt.FlowLayout.LEFT, 8, 4));
        filaBotones.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        filaBotones.setOpaque(false);
        javax.swing.JButton btnCrear = new javax.swing.JButton("Crear Respaldo Ahora (.sql)");
        btnCrear.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        IconosSistema.aplicar(btnCrear, IconosSistema.Tipo.RESPALDO, 18, IconosSistema.VERDE_PRIMARIO);
        btnCrear.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        btnCrear.addActionListener(e -> ejecutarCreacionRespaldo());
        AjusteTextoUi.ajustarBotonAlTexto(btnCrear, 200, 40);
        filaBotones.add(btnCrear);
        javax.swing.JButton btnRestaurar = new javax.swing.JButton("Restaurar Copia (.sql)");
        btnRestaurar.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        IconosSistema.aplicar(btnRestaurar, IconosSistema.Tipo.RESTAURAR, 18, IconosSistema.AMBAR_ALERTA);
        btnRestaurar.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        btnRestaurar.addActionListener(e -> ejecutarRestauracionRespaldo());
        AjusteTextoUi.ajustarBotonAlTexto(btnRestaurar, 190, 40);
        filaBotones.add(btnRestaurar);
        contenido.add(filaBotones);
        contenido.add(javax.swing.Box.createVerticalStrut(12));
        javax.swing.JTextArea lblRuta = AjusteTextoUi.crearTextoEnvolvente(
                "Los respaldos se almacenan de forma organizada en la carpeta 'respaldos/'.",
                new java.awt.Font("Segoe UI", java.awt.Font.ITALIC, 11),
                new java.awt.Color(110, 110, 110));
        contenido.add(lblRuta);
        panel.add(contenido, java.awt.BorderLayout.CENTER);
        return panel;
    }

    private javax.swing.JPanel crearPanelMesonerosConfig() {
        javax.swing.JPanel panel = new javax.swing.JPanel(new java.awt.BorderLayout(0, 10));
        panel.setBackground(new java.awt.Color(255, 255, 255));
        panel.setBorder(javax.swing.BorderFactory.createEmptyBorder(12, 15, 12, 15));
        javax.swing.JPanel norte = new javax.swing.JPanel();
        norte.setLayout(new javax.swing.BoxLayout(norte, javax.swing.BoxLayout.Y_AXIS));
        norte.setOpaque(false);
        javax.swing.JLabel lblTitulo = new javax.swing.JLabel("Gestión de Mesoneros / Personal de Atención");
        lblTitulo.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        lblTitulo.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 13));
        norte.add(lblTitulo);
        norte.add(javax.swing.Box.createVerticalStrut(8));
        txtMesoneroId = new javax.swing.JTextField();
        txtMesoneroId.setVisible(false);
        norte.add(txtMesoneroId);
        javax.swing.JPanel formulario = new javax.swing.JPanel(new WrapLayout(java.awt.FlowLayout.LEFT, 8, 6));
        formulario.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        formulario.setOpaque(false);
        txtMesoneroNombre = new javax.swing.JTextField();
        txtMesoneroCedula = new javax.swing.JTextField();
        txtMesoneroTelefono = new javax.swing.JTextField();
        txtMesoneroPin = new javax.swing.JPasswordField();
        txtMesoneroPin.setName("txtMesoneroPin");
        txtMesoneroPin.setToolTipText("PIN numérico único (4 a 40 dígitos) para ingresar en tablet/PWA. Al modificar, déjelo vacío para conservar el actual.");
        chkMesoneroActivo = new javax.swing.JCheckBox("Activo", true);
        chkMesoneroActivo.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 11));
        chkMesoneroActivo.setBackground(java.awt.Color.WHITE);
        chkMesoneroActivo.setToolTipText("Desmarcar si sale de vacaciones o está temporalmente inactivo");
        formulario.add(campoMesonero("Nombre Completo *:", txtMesoneroNombre, 190));
        formulario.add(campoMesonero("Cédula / Documento *:", txtMesoneroCedula, 150));
        formulario.add(campoMesonero("Teléfono:", txtMesoneroTelefono, 130));
        javax.swing.JPanel pnlChk = new javax.swing.JPanel();
        pnlChk.setLayout(new javax.swing.BoxLayout(pnlChk, javax.swing.BoxLayout.Y_AXIS));
        pnlChk.setOpaque(false);
        javax.swing.JLabel lblChkTit = new javax.swing.JLabel("Estado:");
        lblChkTit.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 11));
        pnlChk.add(lblChkTit);
        pnlChk.add(javax.swing.Box.createVerticalStrut(3));
        pnlChk.add(chkMesoneroActivo);
        formulario.add(pnlChk);
        norte.add(formulario);
        norte.add(javax.swing.Box.createVerticalStrut(8));
        javax.swing.JPanel filaPin = new javax.swing.JPanel(new WrapLayout(java.awt.FlowLayout.LEFT, 8, 4));
        filaPin.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        filaPin.setOpaque(false);
        filaPin.add(campoMesonero("PIN PWA * (4-40 dígitos):", txtMesoneroPin, 190));
        norte.add(filaPin);
        norte.add(javax.swing.Box.createVerticalStrut(4));
        javax.swing.JTextArea lblPinAyuda = AjusteTextoUi.crearTextoEnvolvente(
                "Obligatorio al crear (único). Vacío al modificar conserva PIN",
                new java.awt.Font("Segoe UI", java.awt.Font.ITALIC, 11),
                new java.awt.Color(110, 110, 110));
        lblPinAyuda.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        norte.add(lblPinAyuda);
        norte.add(javax.swing.Box.createVerticalStrut(10));
        javax.swing.JPanel filaBotones = new javax.swing.JPanel(new WrapLayout(java.awt.FlowLayout.LEFT, 8, 4));
        filaBotones.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        filaBotones.setOpaque(false);
        javax.swing.JButton btnGuardar = new javax.swing.JButton("Guardar");
        btnGuardar.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        btnGuardar.setMargin(new java.awt.Insets(4, 8, 4, 8));
        btnGuardar.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        btnGuardar.addActionListener(e -> {
            if (txtMesoneroId != null && !txtMesoneroId.getText().trim().isEmpty()) {
                modificarMesoneroConfig();
            } else {
                guardarMesoneroConfig();
            }
        });
        AjusteTextoUi.ajustarBotonAlTexto(btnGuardar, 100, 38);
        filaBotones.add(btnGuardar);
        javax.swing.JButton btnModificar = new javax.swing.JButton("Modificar");
        btnModificar.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        btnModificar.setMargin(new java.awt.Insets(4, 8, 4, 8));
        btnModificar.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        btnModificar.addActionListener(e -> modificarMesoneroConfig());
        AjusteTextoUi.ajustarBotonAlTexto(btnModificar, 100, 38);
        filaBotones.add(btnModificar);
        javax.swing.JButton btnVacaciones = new javax.swing.JButton("Vacaciones");
        btnVacaciones.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        btnVacaciones.setMargin(new java.awt.Insets(4, 8, 4, 8));
        btnVacaciones.setToolTipText("Alternar estado Activo / Vacaciones del mesonero seleccionado");
        btnVacaciones.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        btnVacaciones.addActionListener(e -> alternarVacacionesMesoneroConfig());
        AjusteTextoUi.ajustarBotonAlTexto(btnVacaciones, 110, 38);
        filaBotones.add(btnVacaciones);
        javax.swing.JButton btnEliminar = new javax.swing.JButton("Eliminar");
        btnEliminar.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        btnEliminar.setMargin(new java.awt.Insets(4, 8, 4, 8));
        btnEliminar.setForeground(java.awt.Color.WHITE);
        btnEliminar.setBackground(COLOR_PELIGRO);
        btnEliminar.setContentAreaFilled(true);
        btnEliminar.setOpaque(true);
        btnEliminar.setBorder(javax.swing.BorderFactory.createEmptyBorder(6, 12, 6, 12));
        btnEliminar.setToolTipText("Eliminar lógicamente (soft-delete)");
        btnEliminar.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        btnEliminar.addActionListener(e -> eliminarMesoneroConfig());
        AjusteTextoUi.ajustarBotonAlTexto(btnEliminar, 100, 38);
        filaBotones.add(btnEliminar);
        javax.swing.JButton btnNuevo = new javax.swing.JButton("Limpiar Campos");
        btnNuevo.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        btnNuevo.setMargin(new java.awt.Insets(4, 8, 4, 8));
        btnNuevo.setToolTipText("Limpiar todos los campos del formulario de mesonero");
        btnNuevo.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        btnNuevo.addActionListener(e -> limpiarFormularioMesonero());
        AjusteTextoUi.ajustarBotonAlTexto(btnNuevo, 134, 38);
        filaBotones.add(btnNuevo);
        norte.add(filaBotones);
        norte.add(javax.swing.Box.createVerticalStrut(10));
        txtMesoneroNombre.addActionListener(e -> txtMesoneroCedula.requestFocusInWindow());
        txtMesoneroCedula.addActionListener(e -> txtMesoneroTelefono.requestFocusInWindow());
        txtMesoneroTelefono.addActionListener(e -> {
            if (txtMesoneroPin != null) {
                txtMesoneroPin.requestFocusInWindow();
            }
        });
        txtMesoneroPin.addActionListener(e -> {
            if (txtMesoneroId != null && !txtMesoneroId.getText().trim().isEmpty()) {
                modificarMesoneroConfig();
            } else {
                guardarMesoneroConfig();
            }
        });
        tableMesonerosConfig = new javax.swing.JTable(new javax.swing.table.DefaultTableModel(
                new Object[][]{},
                new String[]{"ID", "Nombre Completo", "Cédula", "Teléfono", "Estado"}
        ) {
            @Override
            public boolean isCellEditable(int row, int column) { return false; }
        });
        tableMesonerosConfig.setRowHeight(22);
        tableMesonerosConfig.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                seleccionarMesoneroDeTabla();
            }
        });
        javax.swing.JScrollPane scrollTabla = new javax.swing.JScrollPane(tableMesonerosConfig);
        configurarTablaIndividual(tableMesonerosConfig);
        panel.add(norte, java.awt.BorderLayout.NORTH);
        panel.add(scrollTabla, java.awt.BorderLayout.CENTER);
        listarMesonerosConfig();
        return panel;
    }

    private javax.swing.JPanel campoMesonero(String etiqueta, javax.swing.JComponent campo, int anchoPref) {
        javax.swing.JPanel p = new javax.swing.JPanel();
        p.setLayout(new javax.swing.BoxLayout(p, javax.swing.BoxLayout.Y_AXIS));
        p.setOpaque(false);
        javax.swing.JLabel lbl = new javax.swing.JLabel(etiqueta);
        lbl.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 11));
        campo.putClientProperty("ui.anchoBase", anchoPref);
        campo.setPreferredSize(new java.awt.Dimension(anchoPref, EscalaTexto.tamano(28)));
        camposMesoneroEscala.add(campo);
        p.add(lbl);
        p.add(javax.swing.Box.createVerticalStrut(3));
        p.add(campo);
        return p;
    }

    private void listarMesonerosConfig() {
        if (tableMesonerosConfig == null) return;
        final DefaultTableModel model = (DefaultTableModel) tableMesonerosConfig.getModel();
        model.setRowCount(0);
        final long miVersion = ++versionCargaMesonerosConfig;
        Servicio.ConcurrenciaServicio.ejecutarAsync(
                () -> adaptadorOperacionHttp != null
                        ? adaptadorOperacionHttp.listarMesonerosTodos().stream()
                                .map(m -> new Mesonero(m.id(), m.nombreCompleto(), m.cedula(), m.telefono(), m.activo(), false))
                                .toList()
                        : mesoneroDao.listarTodos(),
                lista -> {
                    if (miVersion != versionCargaMesonerosConfig) {
                        return;
                    }
                    model.setRowCount(0);
                    if (lista != null) {
                        for (Mesonero m : lista) {
                            model.addRow(new Object[]{
                                m.getId(),
                                m.getNombreCompleto(),
                                m.getCedula(),
                                m.getTelefono() != null ? m.getTelefono() : "",
                                m.isActivo() ? "Activo" : "Vacaciones / Inactivo"
                            });
                        }
                    }
                },
                ex -> java.util.logging.Logger.getLogger(Sistema.class.getName())
                        .log(java.util.logging.Level.WARNING, "Error al listar mesoneros: " + ex.getMessage())
        );
    }

    private void limpiarFormularioMesonero() {
        if (txtMesoneroId != null) txtMesoneroId.setText("");
        if (txtMesoneroNombre != null) txtMesoneroNombre.setText("");
        if (txtMesoneroCedula != null) txtMesoneroCedula.setText("");
        if (txtMesoneroTelefono != null) txtMesoneroTelefono.setText("");
        if (txtMesoneroPin != null) txtMesoneroPin.setText("");
        if (chkMesoneroActivo != null) chkMesoneroActivo.setSelected(true);
        if (tableMesonerosConfig != null) tableMesonerosConfig.clearSelection();
    }

    private void seleccionarMesoneroDeTabla() {
        if (tableMesonerosConfig == null) return;
        int fila = tableMesonerosConfig.getSelectedRow();
        if (fila >= 0) {
            int modelRow = tableMesonerosConfig.convertRowIndexToModel(fila);
            Object id = tableMesonerosConfig.getModel().getValueAt(modelRow, 0);
            Object nom = tableMesonerosConfig.getModel().getValueAt(modelRow, 1);
            Object ced = tableMesonerosConfig.getModel().getValueAt(modelRow, 2);
            Object tel = tableMesonerosConfig.getModel().getValueAt(modelRow, 3);
            Object est = tableMesonerosConfig.getModel().getValueAt(modelRow, 4);

            if (txtMesoneroId != null) txtMesoneroId.setText(id != null ? id.toString() : "");
            if (txtMesoneroNombre != null) txtMesoneroNombre.setText(nom != null ? nom.toString() : "");
            if (txtMesoneroCedula != null) txtMesoneroCedula.setText(ced != null ? ced.toString() : "");
            if (txtMesoneroTelefono != null) txtMesoneroTelefono.setText(tel != null ? tel.toString() : "");
            if (txtMesoneroPin != null) txtMesoneroPin.setText("");
            if (chkMesoneroActivo != null) chkMesoneroActivo.setSelected(est != null && est.toString().startsWith("Activo"));
        }
    }

    private void guardarMesoneroConfig() {
        if (!autorizar(PoliticaAcceso.Accion.EDITAR_CONFIGURACION)) return;
        String nombre = txtMesoneroNombre.getText().trim();
        String cedula = txtMesoneroCedula.getText().trim();
        String telefono = txtMesoneroTelefono.getText().trim();
        String pin = leerPinMesoneroFormulario();
        boolean activo = chkMesoneroActivo.isSelected();

        if (nombre.isEmpty()) {
            mostrarAlertaCampo(txtMesoneroNombre, "El nombre completo del mesonero es obligatorio.");
            return;
        }
        if (cedula.isEmpty()) {
            mostrarAlertaCampo(txtMesoneroCedula, "La cédula o documento del mesonero es obligatorio.");
            return;
        }
        if (pin.isEmpty()) {
            mostrarAlertaCampo(txtMesoneroPin, "El PIN del mesonero es obligatorio (4 a 40 dígitos numéricos).");
            return;
        }
        if (!pin.matches("\\d{4,40}")) {
            mostrarAlertaCampo(txtMesoneroPin, "El PIN debe contener solo dígitos numéricos (4 a 40 dígitos).");
            return;
        }

        try {
            if (adaptadorOperacionHttp != null) {
                adaptadorOperacionHttp.registrarMesonero(nombre, cedula, telefono, activo, pin);
            } else {
                Mesonero m = new Mesonero(nombre, cedula, telefono, activo);
                mesoneroDao.registrar(m, pin);
            }
            mostrarAvisoEnBanda("Mesonero '" + nombre + "' registrado");
            limpiarFormularioMesonero();
            listarMesonerosConfig();
            cargarComboMesoneros();
            RefrescoVistas.notificar(RefrescoVistas.CONFIG);
            RefrescoVistas.notificar(RefrescoVistas.DASHBOARD);
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Error al registrar mesonero: " + ex.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void modificarMesoneroConfig() {
        if (!autorizar(PoliticaAcceso.Accion.EDITAR_CONFIGURACION)) return;
        String idStr = txtMesoneroId.getText().trim();
        if (idStr.isEmpty()) {
            mostrarAvisoEnBanda("Seleccione un mesonero para modificar");
            return;
        }
        int id = Integer.parseInt(idStr);
        String nombre = txtMesoneroNombre.getText().trim();
        String cedula = txtMesoneroCedula.getText().trim();
        String telefono = txtMesoneroTelefono.getText().trim();
        String pin = leerPinMesoneroFormulario();
        boolean activo = chkMesoneroActivo.isSelected();

        if (nombre.isEmpty() || cedula.isEmpty()) {
            mostrarAlertaCampo(nombre.isEmpty() ? txtMesoneroNombre : txtMesoneroCedula,
                    nombre.isEmpty() ? "El nombre completo es obligatorio." : "La cédula o documento es obligatorio.");
            return;
        }
        if (!pin.isEmpty() && !pin.matches("\\d{4,40}")) {
            mostrarAlertaCampo(txtMesoneroPin, "El PIN debe contener solo dígitos numéricos (4 a 40 dígitos).");
            return;
        }

        try {
            boolean ok;
            if (adaptadorOperacionHttp != null) {
                adaptadorOperacionHttp.modificarMesonero(id, nombre, cedula, telefono, activo, pin);
                ok = true;
            } else {
                Mesonero m = new Mesonero(id, nombre, cedula, telefono, activo, false);
                ok = mesoneroDao.modificar(m, pin);
            }
            if (ok) {
                mostrarAvisoEnBanda("Mesonero actualizado");
                limpiarFormularioMesonero();
                listarMesonerosConfig();
                cargarComboMesoneros();
                RefrescoVistas.notificar(RefrescoVistas.CONFIG);
                RefrescoVistas.notificar(RefrescoVistas.DASHBOARD);
            } else {
                JOptionPane.showMessageDialog(this, "No se pudo actualizar el mesonero.", "Error", JOptionPane.ERROR_MESSAGE);
            }
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Error al modificar mesonero: " + ex.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    private String leerPinMesoneroFormulario() {
        if (txtMesoneroPin == null) {
            return "";
        }
        char[] chars = txtMesoneroPin.getPassword();
        try {
            return new String(chars).trim();
        } finally {
            java.util.Arrays.fill(chars, '\0');
        }
    }

    private void alternarVacacionesMesoneroConfig() {
        if (!autorizar(PoliticaAcceso.Accion.EDITAR_CONFIGURACION)) return;
        String idStr = txtMesoneroId.getText().trim();
        if (idStr.isEmpty()) {
            mostrarAvisoEnBanda("Seleccione un mesonero para cambiar su estado");
            return;
        }
        int id = Integer.parseInt(idStr);
        boolean actual = chkMesoneroActivo.isSelected();
        boolean nuevo = !actual;

        try {
            boolean ok;
            if (adaptadorOperacionHttp != null) {
                adaptadorOperacionHttp.cambiarEstadoMesonero(id, nuevo);
                ok = true;
            } else {
                ok = mesoneroDao.cambiarActivo(id, nuevo);
            }
            if (ok) {
                String estadoStr = nuevo ? "Activo / Disponible" : "De Vacaciones / Inactivo";
                mostrarAvisoEnBanda("Estado del mesonero: " + estadoStr);
                chkMesoneroActivo.setSelected(nuevo);
                listarMesonerosConfig();
                cargarComboMesoneros();
                RefrescoVistas.notificar(RefrescoVistas.CONFIG);
                RefrescoVistas.notificar(RefrescoVistas.DASHBOARD);
            }
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Error al alternar estado: " + ex.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void eliminarMesoneroConfig() {
        if (!autorizar(PoliticaAcceso.Accion.EDITAR_CONFIGURACION)) return;
        String idStr = txtMesoneroId.getText().trim();
        if (idStr.isEmpty()) {
            mostrarAvisoEnBanda("Seleccione un mesonero para eliminar");
            return;
        }
        int id = Integer.parseInt(idStr);
        String nombre = txtMesoneroNombre.getText().trim();

        int confirm = JOptionPane.showConfirmDialog(this,
                "¿Está seguro de eliminar al mesonero '" + nombre + "'?\nNo se borrarán los pedidos históricos que atendió.",
                "Confirmar Eliminación", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (confirm == JOptionPane.YES_OPTION) {
            try {
                boolean ok;
                if (adaptadorOperacionHttp != null) {
                    adaptadorOperacionHttp.eliminarMesonero(id);
                    ok = true;
                } else {
                    ok = mesoneroDao.eliminarLogico(id);
                }
                if (ok) {
                    mostrarAvisoEnBanda("Mesonero eliminado");
                    limpiarFormularioMesonero();
                    listarMesonerosConfig();
                    cargarComboMesoneros();
                    RefrescoVistas.notificar(RefrescoVistas.CONFIG);
                    RefrescoVistas.notificar(RefrescoVistas.DASHBOARD);
                }
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(this, "Error al eliminar mesonero: " + ex.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
            }
        }
    }

    /** Acción explícita para dejar el pedido en edición sin mesonero (con confirmación). */
    private void quitarMesoneroAsignadoPedido() {
        int confirm = javax.swing.JOptionPane.showConfirmDialog(this,
                "¿Quitar al mesonero asignado? Al guardar, el pedido quedará sin mesonero.",
                "Quitar mesonero", javax.swing.JOptionPane.YES_NO_OPTION, javax.swing.JOptionPane.WARNING_MESSAGE);
        if (confirm != javax.swing.JOptionPane.YES_OPTION) {
            return;
        }
        idMesoneroEdicionOriginal = null;
        nombreMesoneroEdicionOriginal = null;
        if (cbMesoneroPedido != null) {
            cbMesoneroPedido.setSelectedIndex(0);
        }
        quitarMesoneroEdicion = true;
        mostrarAvisoEnBanda("Asignación de mesonero retirada; se guardará sin mesonero.");
    }

    private void cargarComboMesoneros() {
        if (cbMesoneroPedido == null) return;
        Object seleccionado = cbMesoneroPedido.getSelectedItem();
        final Integer idSeleccionado = (seleccionado instanceof Mesonero m) ? m.getId() : null;
        cbMesoneroPedido.removeAllItems();
        cbMesoneroPedido.addItem("- Sin Mesonero Asignado -");
        cbMesoneroPedido.setSelectedIndex(0);
        if (panelSplitScreen != null) {
            panelSplitScreen.recargarMesoneros();
        }
        final long miVersion = ++versionCargaComboMesoneros;
        Servicio.ConcurrenciaServicio.ejecutarAsync(
                () -> listarMesonerosActivos(),
                activos -> {
                    if (miVersion != versionCargaComboMesoneros || cbMesoneroPedido == null) {
                        return;
                    }
                    Object selActual = cbMesoneroPedido.getSelectedItem();
                    Integer idFinal = (selActual instanceof Mesonero m) ? m.getId() : idSeleccionado;
                    cbMesoneroPedido.removeAllItems();
                    cbMesoneroPedido.addItem("- Sin Mesonero Asignado -");
                    int indiceRestaurar = 0;
                    if (activos != null) {
                        for (Mesonero m : activos) {
                            cbMesoneroPedido.addItem(m);
                            if (idFinal != null && m.getId() == idFinal) {
                                indiceRestaurar = cbMesoneroPedido.getItemCount() - 1;
                            }
                        }
                    }
                    cbMesoneroPedido.setSelectedIndex(indiceRestaurar);
                },
                ex -> java.util.logging.Logger.getLogger(Sistema.class.getName())
                        .log(java.util.logging.Level.WARNING, "Error al cargar mesoneros activos: " + ex.getMessage())
        );
    }

    void ejecutarCreacionRespaldo() {
        if (!autorizar(PoliticaAcceso.Accion.EDITAR_CONFIGURACION)) return;

        new javax.swing.SwingWorker<String, Void>() {
            @Override
            protected String doInBackground() throws Exception {
                if (adaptadorOperacionHttp != null) {
                    com.restaurante.shared.dto.RespaldoCreadoDto res = adaptadorOperacionHttp.crearRespaldo();
                    return "Respaldo creado en servidor: " + res.nombreArchivo()
                            + " (" + (res.tamanoBytes() / 1024) + " KB)";
                }
                java.nio.file.Path p = servicioRespaldo.crearRespaldo();
                long tamBytes = java.nio.file.Files.size(p);
                return "Respaldo creado: " + p.getFileName() + " (" + (tamBytes / 1024) + " KB)";
            }

            @Override
            protected void done() {
                try {
                    mostrarAvisoEnBanda(get());
                } catch (Exception ex) {
                    String detalle = "No se pudo crear el respaldo:\n" + mensajeError(ex);
                    javax.swing.JTextArea area = new javax.swing.JTextArea(detalle);
                    area.setEditable(false);
                    area.setLineWrap(true);
                    area.setWrapStyleWord(true);
                    area.setOpaque(false);
                    area.setColumns(46);
                    area.setRows(Math.min(8, Math.max(3, detalle.length() / 46 + 1)));
                    JOptionPane.showMessageDialog(Sistema.this, area,
                            "Error de Respaldo", JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    void ejecutarRestauracionRespaldo() {
        if (!autorizar(PoliticaAcceso.Accion.EDITAR_CONFIGURACION) || !politicaAcceso.esAdministrador()) {
            JOptionPane.showMessageDialog(this, "Solo los administradores pueden restaurar la base de datos.",
                    "Acceso Denegado", JOptionPane.WARNING_MESSAGE);
            return;
        }

        javax.swing.JFileChooser fc = new javax.swing.JFileChooser(servicioRespaldo.getDirectorioRespaldos().toFile());
        fc.setDialogTitle("Seleccionar archivo de respaldo SQL para restaurar");
        fc.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter("Archivos SQL (*.sql)", "sql"));
        int res = fc.showOpenDialog(this);
        if (res != javax.swing.JFileChooser.APPROVE_OPTION) {
            return;
        }

        java.io.File archivoSel = fc.getSelectedFile();
        if (archivoSel == null || !archivoSel.exists()) {
            return;
        }

        int confirm = JOptionPane.showConfirmDialog(this,
                "⚠️ ¡ADVERTENCIA DE SEGURIDAD!\n\n"
                + "Restaurar reemplazará las tablas y datos actuales de la base de datos\n"
                + "por la información contenida en el archivo:\n" + archivoSel.getName() + "\n\n"
                + "¿Está seguro de continuar con la restauración?",
                "Confirmar Restauración de BD", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);

        if (confirm != JOptionPane.YES_OPTION) {
            return;
        }

        new javax.swing.SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() throws Exception {
                servicioRespaldo.restaurarRespaldo(archivoSel.toPath());
                return null;
            }

            @Override
            protected void done() {
                try {
                    get();
                    mostrarAvisoEnBanda("Base de datos restaurada: " + archivoSel.getName());
                    ListarConfig();
                    ListarPedidos();
                    ListarPlatos(TablePlatos, "");
                    panelSalas();
                    actualizarEstadoTasaUI();
                    ListarUsuarios();
                    cargarCategorias();
                    RefrescoVistas.notificar(RefrescoVistas.DASHBOARD);
                    RefrescoVistas.notificar(RefrescoVistas.PLATOS);
                } catch (Exception ex) {
                    JOptionPane.showMessageDialog(Sistema.this,
                            "No se pudo completar la restauración: " + mensajeError(ex),
                            "Error de Restauración", JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    void anularPedidoSeleccionado() {
        if (!autorizar(PoliticaAcceso.Accion.CONSULTAR_HISTORIAL)) return;

        Integer idInicial = null;
        String idStr = (txtIdHistorialPedido != null) ? txtIdHistorialPedido.getText().trim() : "";
        if (!idStr.isEmpty()) {
            try {
                idInicial = Integer.parseInt(idStr.replace("#", "").trim());
            } catch (NumberFormatException ignored) {}
        }

        String usr = (LabelVendedor != null && !LabelVendedor.getText().isBlank()) ? LabelVendedor.getText().trim() : "Sistema";
        DialogoAnulacionAsistida dialogo = new DialogoAnulacionAsistida(this, pedidosControlador, politicaAcceso, usr, idInicial, obtenerEmpresaCacheOEnEdt(), adaptadorOperacionHttp);
        dialogo.setVisible(true);

        if (dialogo.isAnulacionExitosa()) {
            if (txtIdHistorialPedido != null) txtIdHistorialPedido.setText("");
            mostrarAvisoEnBanda("Documento anulado exitosamente");
            ListarPedidos();
            RefrescoVistas.notificar(RefrescoVistas.HISTORIAL);
            RefrescoVistas.notificar(RefrescoVistas.PEDIDOS);
        }
    }

    public void abrirReporteTicketsAnulados() {
        if (!autorizar(PoliticaAcceso.Accion.CONSULTAR_HISTORIAL)) return;
        Config cfg = obtenerEmpresaCacheOEnEdt();
        String usr = (LabelVendedor != null && !LabelVendedor.getText().isBlank()) ? LabelVendedor.getText().trim() : "Sistema";
        DialogoReporteAnulados dlg = new DialogoReporteAnulados(this, auditoriaPedidosDao, cfg, usr,
                adaptadorOperacionHttp, idUsuarioActualParaPreferencias(), crearPreferenciasTablaActivo());
        dlg.setVisible(true);
    }

    public void abrirLibroVentasSeniat() {
        if (!autorizar(PoliticaAcceso.Accion.CONSULTAR_HISTORIAL)) return;
        Config cfg = obtenerEmpresaCacheOEnEdt();
        String usr = (LabelVendedor != null && !LabelVendedor.getText().isBlank()) ? LabelVendedor.getText().trim() : "Sistema";
        DialogoLibroVentas dlg = new DialogoLibroVentas(this, cfg, usr, adaptadorOperacionHttp,
                idUsuarioActualParaPreferencias(), crearPreferenciasTablaActivo());
        dlg.setVisible(true);
    }

    void depurarPendientesPorFechaSeleccionada() {
        if (!autorizar(PoliticaAcceso.Accion.CANCELAR_CUENTA_PENDIENTE)) return;

        java.time.LocalDate fecha;
        String fechaStr = (txtFiltroFechaDesde != null && !txtFiltroFechaDesde.getText().isBlank())
                ? txtFiltroFechaDesde.getText().trim()
                : java.time.LocalDate.now().toString();
        try {
            fecha = java.time.LocalDate.parse(fechaStr);
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this,
                    "La fecha indicada (\"" + fechaStr + "\") no tiene un formato válido (AAAA-MM-DD).",
                    "Fecha Inválida", JOptionPane.ERROR_MESSAGE);
            return;
        }

        int confirmacion = JOptionPane.showConfirmDialog(this,
                "¿Confirma la anulación y depuración de todas las cuentas o pedidos PENDIENTES del día " + fecha + "?\n\n" +
                "• Esta acción liberará mesas ocupadas por abandono o retiro sin pago.\n" +
                "• No afectará dinero en caja ni facturas cobradas.",
                "Depurar Cuentas Pendientes (" + fecha + ")",
                JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (confirmacion != JOptionPane.YES_OPTION) return;

        String motivo = JOptionPane.showInputDialog(this,
                "Indique el motivo para la depuración de cuentas pendientes del " + fecha + ":",
                "Depuración de Cuentas Abandonadas", JOptionPane.QUESTION_MESSAGE);
        if (motivo == null || motivo.trim().isEmpty()) {
            JOptionPane.showMessageDialog(this, "Debe indicar el motivo para la auditoría.", "Aviso", JOptionPane.WARNING_MESSAGE);
            return;
        }

        String usr = (LabelVendedor != null && !LabelVendedor.getText().isBlank()) ? LabelVendedor.getText().trim() : "Sistema";
        try {
            int anulados = pedidosControlador.anularPedidosPendientesPorFecha(fecha, motivo.trim(), usr);
            JOptionPane.showMessageDialog(this,
                    "Se anularon " + anulados + " cuentas pendientes del día " + fecha + ".",
                    "Depuración Completada", JOptionPane.INFORMATION_MESSAGE);
            ListarPedidos();
            RefrescoVistas.notificar(RefrescoVistas.HISTORIAL);
            RefrescoVistas.notificar(RefrescoVistas.PEDIDOS);
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this,
                    "Error al depurar pedidos pendientes: " + mensajeError(ex),
                    "Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    private String solicitarMotivoAnulacion(int idPedido) {
        javax.swing.JDialog dialogo = new javax.swing.JDialog(this, "Motivo de anulación", true);
        dialogo.setLayout(new java.awt.BorderLayout(8, 8));
        JPanel contenido = new JPanel(new java.awt.BorderLayout(6, 6));
        contenido.setBorder(javax.swing.BorderFactory.createEmptyBorder(12, 12, 4, 12));
        contenido.add(new JLabel("Indique el motivo para anular el pedido #" + idPedido + ":"), java.awt.BorderLayout.NORTH);
        JTextField campoMotivo = new JTextField(32);
        contenido.add(campoMotivo, java.awt.BorderLayout.CENTER);
        JLabel alerta = new JLabel(" ");
        alerta.setForeground(COLOR_PELIGRO);
        alerta.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        contenido.add(alerta, java.awt.BorderLayout.SOUTH);
        dialogo.add(contenido, java.awt.BorderLayout.CENTER);
        JButton aceptar = new JButton("Continuar");
        JButton cancelar = new JButton("Cancelar");
        JPanel acciones = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        acciones.add(cancelar);
        acciones.add(aceptar);
        dialogo.add(acciones, java.awt.BorderLayout.SOUTH);
        java.util.concurrent.atomic.AtomicReference<String> resultado = new java.util.concurrent.atomic.AtomicReference<>();
        aceptar.addActionListener(e -> {
            if (campoMotivo.getText().trim().isEmpty()) {
                alerta.setText("El motivo es obligatorio.");
                campoMotivo.setBorder(javax.swing.BorderFactory.createLineBorder(COLOR_PELIGRO, 2));
                campoMotivo.requestFocusInWindow();
                return;
            }
            resultado.set(campoMotivo.getText().trim());
            dialogo.dispose();
        });
        cancelar.addActionListener(e -> dialogo.dispose());
        dialogo.getRootPane().setDefaultButton(aceptar);
        dialogo.pack();
        dialogo.setLocationRelativeTo(this);
        aplicarTooltipsDefecto(dialogo.getContentPane());
        dialogo.setVisible(true);
        return resultado.get();
    }

    void mostrarAuditoriaPedidoSeleccionado() {
        if (!autorizar(PoliticaAcceso.Accion.CONSULTAR_HISTORIAL)) return;
        String idStr = txtIdHistorialPedido.getText().trim();
        if (idStr.isEmpty()) {
            mostrarAvisoEnBanda("Seleccione un pedido de la tabla para ver su auditoría");
            return;
        }
        int id = Integer.parseInt(idStr);
        List<Modelo.AuditoriaPedido> lista = pedidosControlador.obtenerAuditoriaPedido(id);
        if (lista == null || lista.isEmpty()) {
            mostrarAvisoEnBanda("No hay eventos de auditoría para el pedido #" + id);
            return;
        }

        javax.swing.JDialog dlg = new javax.swing.JDialog(this, "Auditoría de Acciones - Pedido #" + id, true);
        dlg.setSize(620, 320);
        dlg.setLocationRelativeTo(this);

        String[] cols = {"Fecha / Hora", "Acción", "Usuario", "Motivo"};
        javax.swing.table.DefaultTableModel tm = new javax.swing.table.DefaultTableModel(cols, 0) {
            @Override
            public boolean isCellEditable(int r, int c) { return false; }
        };
        for (Modelo.AuditoriaPedido a : lista) {
            tm.addRow(new Object[]{a.getFechaHoraFormateada(), a.getAccion(), a.getUsuario(), a.getMotivo()});
        }
        javax.swing.JTable tablaAud = new javax.swing.JTable(tm);
        tablaAud.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 12));
        tablaAud.setRowHeight(22);
        dlg.add(new javax.swing.JScrollPane(tablaAud));
        configurarTablaIndividual(tablaAud);
        aplicarTooltipsDefecto(dlg.getContentPane());        dlg.setVisible(true);
    }

    private java.util.function.Function<String, String> proveedorMotivoAccion = null;

    void setProveedorMotivoAccion(java.util.function.Function<String, String> proveedor) {
        this.proveedorMotivoAccion = proveedor;
    }

    private String solicitarMotivoAccion(String titulo, String mensaje, String valorDefecto) {
        if (proveedorMotivoAccion != null) {
            String resp = proveedorMotivoAccion.apply(titulo);
            return (resp != null && !resp.trim().isEmpty()) ? resp.trim() : valorDefecto;
        }
        if (java.awt.GraphicsEnvironment.isHeadless()) {
            return valorDefecto;
        }
        Object res = JOptionPane.showInputDialog(this, mensaje, titulo, JOptionPane.QUESTION_MESSAGE, null, null, valorDefecto);
        if (res == null) return null;
        String m = res.toString().trim();
        return m.isEmpty() ? valorDefecto : m;
    }

    private void ListarUsuarios() {
        final long miVersion = ++versionCargaUsuarios;
        Servicio.ConcurrenciaServicio.ejecutarAsync(
                () -> {
                    if (adaptadorOperacionHttp != null) {
                        return adaptadorOperacionHttp.listarUsuarios().stream().map(u -> {
                            Usuario usr = new Usuario();
                            usr.setId(u.id());
                            usr.setNombre(u.nombre());
                            usr.setCorreo(u.correo());
                            usr.setRol(u.rol());
                            usr.setActivo(u.activo());
                            return usr;
                        }).toList();
                    }
                    return lgDao.ListarUsuarios();
                },
                lista -> { if (miVersion == versionCargaUsuarios) mostrarUsuariosEnTabla(lista); },
                ex -> { if (miVersion == versionCargaUsuarios) mostrarErrorCargaUsuarios(ex); });
    }

    private void mostrarUsuariosEnTabla(List<Usuario> Listar) {
        modelo = (DefaultTableModel) TableUsuarios.getModel();
        modelo.setRowCount(0);
        Object[] ob = new Object[5];
        for (int i = 0; i < Listar.size(); i++) {
            Usuario u = Listar.get(i);
            ob[0] = u.getId();
            ob[1] = u.getNombre();
            ob[2] = u.getCorreo();
            ob[3] = u.getRol();
            ob[4] = u.isActivo() ? "Activo" : "Inactivo";
            modelo.addRow(ob);
        }
        colorHeader(TableUsuarios);
        actualizarEstadoBotonesUsuarios();
    }

    private void initGestionUsuarios() {
        if (TableUsuarios == null) return;

        TableUsuarios.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                actualizarEstadoBotonesUsuarios();
            }
        });

        if (TableUsuarios.getModel().getColumnCount() >= 5) {
            int vistaEstado = TableUsuarios.convertColumnIndexToView(4);
            if (vistaEstado >= 0) {
                TableUsuarios.getColumnModel().getColumn(vistaEstado).setCellRenderer(new DefaultTableCellRenderer() {
                @Override
                public java.awt.Component getTableCellRendererComponent(
                        JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
                    java.awt.Component c = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
                    if (!isSelected) {
                        if ("Inactivo".equalsIgnoreCase(String.valueOf(value))) {
                            c.setForeground(new java.awt.Color(180, 40, 40));
                            c.setFont(c.getFont().deriveFont(java.awt.Font.ITALIC | java.awt.Font.BOLD));
                        } else {
                            c.setForeground(new java.awt.Color(20, 120, 40));
                            c.setFont(c.getFont().deriveFont(java.awt.Font.BOLD));
                        }
                    }
                    setHorizontalAlignment(CENTER);
                    return c;
                }
            });
            }
        }

        javax.swing.JPopupMenu popupUsuarios = new javax.swing.JPopupMenu();
        javax.swing.JMenuItem itemCambiarClave = new javax.swing.JMenuItem("Cambiar contraseña");
        itemCambiarClave.addActionListener(e -> cambiarContrasenaUsuarioSeleccionado());
        javax.swing.JMenuItem itemCambiarEstado = new javax.swing.JMenuItem("Desactivar cuenta");
        itemCambiarEstado.addActionListener(e -> alternarEstadoUsuarioSeleccionado());
        javax.swing.JMenuItem itemEliminar = new javax.swing.JMenuItem("Eliminar cuenta");
        itemEliminar.addActionListener(e -> eliminarUsuarioSeleccionado());
        popupUsuarios.add(itemCambiarClave);
        popupUsuarios.add(itemCambiarEstado);
        popupUsuarios.add(itemEliminar);

        TableUsuarios.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mousePressed(java.awt.event.MouseEvent e) {
                evaluarPopup(e);
            }
            @Override
            public void mouseReleased(java.awt.event.MouseEvent e) {
                evaluarPopup(e);
            }
            private void evaluarPopup(java.awt.event.MouseEvent e) {
                if (e.isPopupTrigger()) {
                    int r = TableUsuarios.rowAtPoint(e.getPoint());
                    if (r >= 0 && r < TableUsuarios.getRowCount()) {
                        TableUsuarios.setRowSelectionInterval(r, r);
                    } else {
                        TableUsuarios.clearSelection();
                    }
                    actualizarEstadoBotonesUsuarios();
                    if (TableUsuarios.getSelectedRow() >= 0 && politicaAcceso != null && politicaAcceso.permite(PoliticaAcceso.Accion.GESTIONAR_USUARIOS)) {
                        int sel = TableUsuarios.getSelectedRow();
                        Object est = Tables.valorModelo(TableUsuarios, sel, 4);
                        boolean act = est == null || !"Inactivo".equalsIgnoreCase(est.toString());
                        itemCambiarEstado.setText(act ? "Desactivar cuenta" : "Reactivar cuenta");
                        popupUsuarios.show(e.getComponent(), e.getX(), e.getY());
                    }
                }
            }
        });
    }

    public void actualizarEstadoBotonesUsuarios() {
        if (btnEstadoUsuario == null || btnEliminarUsuario == null || TableUsuarios == null) {
            return;
        }
        int fila = TableUsuarios.getSelectedRow();
        boolean hayFila = fila >= 0 && fila < TableUsuarios.getRowCount();
        boolean puedeGestionar = politicaAcceso != null && politicaAcceso.permite(PoliticaAcceso.Accion.GESTIONAR_USUARIOS);
        if (btnCambiarClaveUsuario != null) {
            btnCambiarClaveUsuario.setEnabled(puedeGestionar && hayFila);
        }
        if (!puedeGestionar || !hayFila) {
            btnEstadoUsuario.setEnabled(false);
            btnEliminarUsuario.setEnabled(false);
            btnEstadoUsuario.setText("Desactivar");
            AjusteTextoUi.ajustarBotonAlTexto(btnEstadoUsuario, ANCHO_BOTON_ESTANDAR, ALTO_BOTON_ESTANDAR);
            return;
        }
        Object estadoObj = Tables.valorModelo(TableUsuarios, fila, 4);
        boolean estaActivo = estadoObj == null || !"Inactivo".equalsIgnoreCase(estadoObj.toString());
        btnEstadoUsuario.setEnabled(true);
        btnEstadoUsuario.setText(estaActivo ? "Desactivar" : "Reactivar");
        AjusteTextoUi.ajustarBotonAlTexto(btnEstadoUsuario, ANCHO_BOTON_ESTANDAR, ALTO_BOTON_ESTANDAR);
        btnEliminarUsuario.setEnabled(true);
    }

    public void cambiarContrasenaUsuarioSeleccionado() {
        if (!autorizar(PoliticaAcceso.Accion.GESTIONAR_USUARIOS)) return;
        int fila = TableUsuarios.getSelectedRow();
        if (fila < 0 || fila >= TableUsuarios.getRowCount()) {
            JOptionPane.showMessageDialog(this, "Selecciona un usuario de la tabla.", "Aviso", JOptionPane.WARNING_MESSAGE);
            return;
        }
        int idUsuario = Integer.parseInt(Tables.valorModelo(TableUsuarios, fila, 0).toString());
        String nombre = Tables.valorModelo(TableUsuarios, fila, 1).toString();

        JPasswordField pwd = new JPasswordField(20);
        JPasswordField pwdConfirm = new JPasswordField(20);
        JPanel panel = new JPanel(new GridLayout(0, 1, 5, 5));
        panel.add(new JLabel("Nueva contraseña para '" + nombre + "' (mínimo " + LoginDao.LONGITUD_MINIMA_CONTRASENA + " caracteres):"));
        panel.add(ControlVisibilidadPassword.crearPanelPassword(pwd, null));
        panel.add(new JLabel("Confirmar contraseña:"));
        panel.add(ControlVisibilidadPassword.crearPanelPassword(pwdConfirm, null));

        int opt = JOptionPane.showConfirmDialog(this, panel, "Cambiar contraseña de usuario",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (opt != JOptionPane.OK_OPTION) {
            pwd.setText("");
            pwdConfirm.setText("");
            return;
        }

        char[] pass1 = pwd.getPassword();
        char[] pass2 = pwdConfirm.getPassword();
        pwd.setText("");
        pwdConfirm.setText("");

        try {
            if (pass1.length == 0 || LoginDao.esBlanco(pass1)) {
                JOptionPane.showMessageDialog(this, "La contraseña es obligatoria.", "Validación", JOptionPane.WARNING_MESSAGE);
                return;
            }
            if (LoginDao.contarLongitudSinEspacios(pass1) < LoginDao.LONGITUD_MINIMA_CONTRASENA) {
                JOptionPane.showMessageDialog(this, "La contraseña debe tener al menos " + LoginDao.LONGITUD_MINIMA_CONTRASENA + " caracteres.", "Validación", JOptionPane.WARNING_MESSAGE);
                return;
            }
            if (!java.util.Arrays.equals(pass1, pass2)) {
                JOptionPane.showMessageDialog(this, "Las contraseñas no coinciden.", "Validación", JOptionPane.WARNING_MESSAGE);
                return;
            }

            try {
                boolean exito;
                if (adaptadorOperacionHttp != null) {
                    adaptadorOperacionHttp.cambiarContrasenaUsuario(idUsuario, new String(pass1));
                    exito = true;
                } else {
                    exito = lgDao.cambiarContrasena(idUsuario, pass1);
                }
                if (exito) {
                    mostrarAvisoEnBanda("Contraseña actualizada con éxito para " + nombre);
                } else {
                    JOptionPane.showMessageDialog(this, "No se pudo actualizar la contraseña.", "Error", JOptionPane.ERROR_MESSAGE);
                }
            } catch (ErrorAplicacionException ex) {
                JOptionPane.showMessageDialog(this, ex.getMessage(), "Validación de contraseña", JOptionPane.WARNING_MESSAGE);
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(this, "Error al actualizar contraseña: " + ex.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
            }
        } finally {
            java.util.Arrays.fill(pass1, '\0');
            java.util.Arrays.fill(pass2, '\0');
        }
    }

    public void alternarEstadoUsuarioSeleccionado() {
        if (!autorizar(PoliticaAcceso.Accion.GESTIONAR_USUARIOS)) return;
        int fila = TableUsuarios.getSelectedRow();
        if (fila < 0 || fila >= TableUsuarios.getRowCount()) {
            JOptionPane.showMessageDialog(this, "Selecciona un usuario de la tabla.", "Aviso", JOptionPane.WARNING_MESSAGE);
            return;
        }
        int idUsuario = Integer.parseInt(Tables.valorModelo(TableUsuarios, fila, 0).toString());
        String nombre = Tables.valorModelo(TableUsuarios, fila, 1).toString();
        Object estadoObj = Tables.valorModelo(TableUsuarios, fila, 4);
        boolean estaActivo = estadoObj == null || !"Inactivo".equalsIgnoreCase(estadoObj.toString());

        String accion = estaActivo ? "desactivar" : "reactivar";
        int confirm = JOptionPane.showConfirmDialog(
                this,
                "¿Estás seguro de que deseas " + accion + " al usuario '" + nombre + "'?",
                "Confirmar " + accion,
                JOptionPane.YES_NO_OPTION,
                JOptionPane.QUESTION_MESSAGE
        );
        if (confirm != JOptionPane.YES_OPTION) {
            return;
        }

        try {
            boolean exito;
            if (adaptadorOperacionHttp != null) {
                adaptadorOperacionHttp.cambiarEstadoUsuario(idUsuario, !estaActivo);
                exito = true;
            } else {
                exito = estaActivo ? lgDao.desactivarUsuario(idUsuario) : lgDao.reactivarUsuario(idUsuario);
            }
            if (exito) {
                mostrarAvisoEnBanda("Usuario " + (estaActivo ? "desactivado" : "reactivado") + " con éxito");
                ListarUsuarios();
                RefrescoVistas.notificar(RefrescoVistas.USUARIOS);
            } else {
                JOptionPane.showMessageDialog(this, "No se pudo " + accion + " el usuario.", "Operación no realizada", JOptionPane.WARNING_MESSAGE);
            }
        } catch (ErrorAplicacionException ex) {
            JOptionPane.showMessageDialog(this, ex.getMessage(), "Aviso de seguridad", JOptionPane.WARNING_MESSAGE);
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Error al " + accion + " usuario: " + ex.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    public void eliminarUsuarioSeleccionado() {
        if (!autorizar(PoliticaAcceso.Accion.GESTIONAR_USUARIOS)) return;
        int fila = TableUsuarios.getSelectedRow();
        if (fila < 0 || fila >= TableUsuarios.getRowCount()) {
            JOptionPane.showMessageDialog(this, "Selecciona un usuario de la tabla.", "Aviso", JOptionPane.WARNING_MESSAGE);
            return;
        }
        int idUsuario = Integer.parseInt(Tables.valorModelo(TableUsuarios, fila, 0).toString());
        String nombre = Tables.valorModelo(TableUsuarios, fila, 1).toString();

        int confirm = JOptionPane.showConfirmDialog(
                this,
                "¿Estás seguro de que deseas ELIMINAR permanentemente al usuario '" + nombre + "'?\nEsta acción no se puede deshacer.",
                "Confirmar eliminación de usuario",
                JOptionPane.YES_NO_OPTION,
                JOptionPane.WARNING_MESSAGE
        );
        if (confirm != JOptionPane.YES_OPTION) {
            return;
        }

        try {
            boolean exito;
            if (adaptadorOperacionHttp != null) {
                adaptadorOperacionHttp.eliminarUsuario(idUsuario);
                exito = true;
            } else {
                exito = lgDao.eliminarUsuario(idUsuario);
            }
            if (exito) {
                mostrarAvisoEnBanda("Usuario eliminado con éxito");
                ListarUsuarios();
                RefrescoVistas.notificar(RefrescoVistas.USUARIOS);
            } else {
                JOptionPane.showMessageDialog(this, "No se pudo eliminar el usuario.", "Operación no realizada", JOptionPane.WARNING_MESSAGE);
            }
        } catch (ErrorAplicacionException ex) {
            JOptionPane.showMessageDialog(this, ex.getMessage(), "Aviso de seguridad", JOptionPane.WARNING_MESSAGE);
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Error al eliminar usuario: " + ex.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    public String formatearEtiquetaIva(boolean aplicaIva, BigDecimal ivaPorcentaje) {
        if (!aplicaIva) {
            return "Exento (0%)";
        }
        BigDecimal pct = ivaPorcentaje != null ? ivaPorcentaje
                : (conf != null && conf.getIvaPorcentaje() != null ? conf.getIvaPorcentaje() : null);
        if (pct == null) {
            return "Sí";
        }
        String pctStr = (pct.scale() <= 0 || pct.remainder(BigDecimal.ONE).compareTo(BigDecimal.ZERO) == 0)
                ? String.valueOf(pct.intValue())
                : pct.stripTrailingZeros().toPlainString();
        return "Sí (" + pctStr + "%)";
    }

    public String formatearEtiquetaIva(boolean aplicaIva) {
        return formatearEtiquetaIva(aplicaIva, null);
    }

    public String textoCheckboxIvaPlato() {
        BigDecimal pct = (conf != null && conf.getIvaPorcentaje() != null) ? conf.getIvaPorcentaje() : null;
        if (pct == null) {
            return "Aplica IVA";
        }
        String pctStr = (pct.scale() <= 0 || pct.remainder(BigDecimal.ONE).compareTo(BigDecimal.ZERO) == 0)
                ? String.valueOf(pct.intValue())
                : pct.stripTrailingZeros().toPlainString();
        return "Aplica IVA (" + pctStr + "%)";
    }

    public void actualizarTextoCheckboxIvaPlato() {
        if (chkAplicaIvaPlato != null) {
            chkAplicaIvaPlato.setText(textoCheckboxIvaPlato());
        }
    }

    private void mostrarErrorCargaUsuarios(Throwable error) {
        String mensaje = error instanceof ErrorAplicacionException
                ? error.getMessage()
                : "No se pudieron cargar los usuarios. El detalle quedó registrado.";
        JOptionPane.showMessageDialog(this, mensaje, "Error al cargar usuarios", JOptionPane.ERROR_MESSAGE);
    }

    private void ListarSalas() {
        final long miVersion = ++versionCargaSalasTabla;
        new ListaSalasSwingWorker(
                salasControlador,
                lista -> { if (miVersion == versionCargaSalasTabla) mostrarSalasEnTabla(lista); },
                error -> { if (miVersion == versionCargaSalasTabla) mostrarErrorCargaSalas(error); }).execute();
    }

    private void mostrarSalasEnTabla(List<Salas> Listar) {
        modelo = (DefaultTableModel) tableSala.getModel();
        modelo.setRowCount(0);
        boolean tieneColumnaTipo = modelo.getColumnCount() >= 4;
        Object[] ob = new Object[tieneColumnaTipo ? 4 : 3];
        for (int i = 0; i < Listar.size(); i++) {
            Salas s = Listar.get(i);
            salaTipoMap.put(s.getId(), s.getTipo());
            ob[0] = s.getId();
            ob[1] = s.getNombre();
            ob[2] = s.getMesas();
            if (tieneColumnaTipo) {
                ob[3] = s.esBarra() ? "Barra" : "Salón";
            }
            modelo.addRow(ob);
        }
        colorHeader(tableSala);

    }

    private void mostrarErrorCargaSalas(Throwable error) {
        String mensaje = error instanceof ErrorAplicacionException
                ? error.getMessage()
                : "No se pudieron cargar las salas. El detalle quedó registrado.";
        JOptionPane.showMessageDialog(this, mensaje, "Error al cargar salas", JOptionPane.ERROR_MESSAGE);
    }

    private void colorHeader(JTable tabla) {
        JTableHeader header = tabla.getTableHeader();
        header.setOpaque(false);
        header.setBackground(IconosSistema.AZUL_PRIMARIO);
        header.setForeground(Color.white);
    }

    /**
     * Hace que todas las columnas de la tabla sean redimensionables por el usuario
     * y que ocupen el 100 % del ancho del viewport (AUTO_RESIZE_ALL_COLUMNS reparte
     * el espacio según los preferredWidth; los min/max se respetan y el scroll
     * vertical sigue disponible en su JScrollPane).
     */
    public static void configurarTablaIndividual(javax.swing.JTable tabla) {
        if (tabla == null) {
            return;
        }
        tabla.setRowHeight(Tables.ALTURA_FILA_DEFECTO);
        if (!Boolean.TRUE.equals(tabla.getClientProperty("ui.mantenerAutoResizeOff"))) {
            tabla.setAutoResizeMode(javax.swing.JTable.AUTO_RESIZE_ALL_COLUMNS);
        }
        javax.swing.table.TableColumnModel columnas = tabla.getColumnModel();
        for (int i = 0; i < columnas.getColumnCount(); i++) {
            columnas.getColumn(i).setResizable(true);
        }
        Tables.aplicarAlineacionNumerica(tabla);
        java.awt.Container padre = tabla.getParent();
        while (padre != null && !(padre instanceof javax.swing.JScrollPane)) {
            padre = padre.getParent();
        }
        if (padre instanceof javax.swing.JScrollPane scroll) {
            scroll.setHorizontalScrollBarPolicy(javax.swing.JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED);
            scroll.setVerticalScrollBarPolicy(javax.swing.JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED);
            scroll.getVerticalScrollBar().setUnitIncrement(16);
        }
    }

    /** Recorre el arbol de componentes y aplica {@link #configurarTablaIndividual} a cada JTable. */
    private void configurarTodasLasTablas(java.awt.Container raiz) {
        if (raiz == null) {
            return;
        }
        for (java.awt.Component c : raiz.getComponents()) {
            if (c instanceof javax.swing.JTable tabla) {
                configurarTablaIndividual(tabla);
            }
            if (c instanceof java.awt.Container contenedor) {
                configurarTodasLasTablas(contenedor);
            }
        }
    }

    /** Centra horizontalmente el texto de todos los botones de la barra lateral izquierda. */
    private void centrarTextoBarraLateral() {
        centrarBotonesDe(jPanel1);
    }

    private static void centrarBotonesDe(java.awt.Container contenedor) {
        if (contenedor == null) {
            return;
        }
        for (java.awt.Component c : contenedor.getComponents()) {
            if (c instanceof javax.swing.AbstractButton boton) {
                boton.setHorizontalAlignment(javax.swing.SwingConstants.CENTER);
            }
            if (c instanceof java.awt.Container hijo) {
                centrarBotonesDe(hijo);
            }
        }
    }

    private void LimpiarSala() {
        txtIdSala.setText("");
        txtNombreSala.setText("");
        txtMesas.setText("");
        if (cbTipoSala != null) {
            cbTipoSala.setSelectedIndex(0);
        }
        if (jLabel19 != null) {
            jLabel19.setText("Mesas:");
        }
        if (tableSala != null) {
            tableSala.clearSelection();
        }
        actualizarEstadoBotonesSalas();
    }

    public void actualizarEstadoBotonesSalas() {
        boolean haySala = txtIdSala != null && !txtIdSala.getText().trim().isEmpty();
        if (btnRegistrarSala != null) {
            btnRegistrarSala.setText(haySala ? "Guardar Cambios" : "Guardar");
            btnRegistrarSala.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, haySala ? 10 : 11));
            btnRegistrarSala.setToolTipText(haySala
                    ? "Guardar modificaciones de esta sala (o pulsa Enter en mesas)"
                    : "Registrar nueva sala (o pulsa Enter en mesas)");
        }
        if (btnActualizarSala != null) {
            btnActualizarSala.setText(haySala ? "Guardar Cambios" : "Modificar");
            btnActualizarSala.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, haySala ? 10 : 11));
            btnActualizarSala.setToolTipText(haySala
                    ? "Guardar modificaciones de esta sala"
                    : "Selecciona una sala de la tabla para modificar");
        }
        if (btnNuevoSala != null) {
            btnNuevoSala.setText("Limpiar Campos");
            btnNuevoSala.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 10));
            btnNuevoSala.setToolTipText("Limpiar todos los campos del formulario de salas");
        }
    }

    private void LimpiarPlatos() {
        txtIdPlato.setText("");
        txtNombrePlato.setText("");
        txtPrecioPlato.setText("");
        if (cbMonedaBasePlato != null) {
            cbMonedaBasePlato.setSelectedItem("USD");
        }
        if (chkAplicaIvaPlato != null) {
            chkAplicaIvaPlato.setSelected(true);
        }
        if (chkPrecioIncluyeIvaPlato != null) {
            chkPrecioIncluyeIvaPlato.setSelected(false);
            chkPrecioIncluyeIvaPlato.setEnabled(true);
        }
        if (lblPrecioReferenciaPlato != null) {
            lblPrecioReferenciaPlato.setText("Ref: ---");
        }
        if (chkFavoritoFicha != null) {
            chkFavoritoFicha.setSelected(false);
        }
        if (chkOcultoFicha != null) {
            chkOcultoFicha.setSelected(false);
        }
        sincronizarCamposInventarioEnFormulario(null);
        aplicarDestinoCocinaPlatoEnFormulario(null);
        if (TablePlatos != null) {
            TablePlatos.clearSelection();
        }
        // N2: Resetear panel de variantes
        resetearPanelVariantes();
        actualizarEstadoBotonesPlatos();
        actualizarDesgloseFiscalFichaPlato();
    }

    public void actualizarEstadoBotonesPlatos() {
        boolean hayPlato = txtIdPlato != null && !txtIdPlato.getText().trim().isEmpty();
        if (btnGuardarPlato != null) {
            btnGuardarPlato.setText(hayPlato ? "Guardar Cambios" : "Guardar");
            btnGuardarPlato.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, hayPlato ? 10 : 11));
            btnGuardarPlato.setToolTipText(hayPlato
                    ? "Guardar modificaciones de este plato (o pulsa Enter en el precio)"
                    : "Guardar como plato nuevo");
        }
        if (btnEditarPlato != null) {
            btnEditarPlato.setText(hayPlato ? "Guardar Cambios" : "Editar");
            btnEditarPlato.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, hayPlato ? 10 : 11));
            btnEditarPlato.setToolTipText(hayPlato
                    ? "Guardar modificaciones de este plato"
                    : "Selecciona un plato de la tabla para editar");
        }
        if (btnNuevoPlato != null) {
            btnNuevoPlato.setText("Limpiar Campos");
            btnNuevoPlato.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 10));
            btnNuevoPlato.setToolTipText("Limpiar todos los campos del formulario para crear un plato nuevo");
        }
    }

    public void actualizarPrecioReferenciaPlato() {
        if (lblPrecioReferenciaPlato == null || txtPrecioPlato == null || cbMonedaBasePlato == null) {
            return;
        }
        String texto = txtPrecioPlato.getText().trim();
        if (texto.isEmpty()) {
            lblPrecioReferenciaPlato.setText("Ref: ---");
            actualizarDesgloseFiscalFichaPlato();
            return;
        }
        try {
            BigDecimal precio = importeMonetario(texto);
            BigDecimal tasa = getTasaActual();
            if (tasa == null || tasa.signum() <= 0) {
                lblPrecioReferenciaPlato.setText("Ref: (sin tasa)");
                actualizarDesgloseFiscalFichaPlato();
                return;
            }
            String moneda = String.valueOf(cbMonedaBasePlato.getSelectedItem());
            if ("VES".equalsIgnoreCase(moneda)) {
                BigDecimal refUsd = precio.divide(tasa, 2, RoundingMode.HALF_UP);
                lblPrecioReferenciaPlato.setText("Ref: $ " + String.format(java.util.Locale.US, "%.2f", refUsd));
            } else {
                BigDecimal refVes = precio.multiply(tasa).setScale(2, RoundingMode.HALF_UP);
                lblPrecioReferenciaPlato.setText("Ref: Bs. " + String.format(java.util.Locale.US, "%.2f", refVes));
            }
        } catch (Exception ex) {
            lblPrecioReferenciaPlato.setText("Ref: ---");
        }
        actualizarDesgloseFiscalFichaPlato();
        reflejarFormularioEnFilaPlato();
    }

    /**
     * Muestra en tiempo real en la ficha del plato (TAB de Platos) el desglose
     * exacto de Base Imponible, IVA y Precio Final que pagará el cliente,
     * adaptándose al instante según si se marca o desmarca "Incluye IVA" o "Genera IVA".
     */
    public void actualizarDesgloseFiscalFichaPlato() {
        if (lblFichaPrecioFinal == null || lblFichaBaseImponible == null || lblFichaIvaMonto == null) {
            return;
        }
        String texto = (txtPrecioPlato != null) ? txtPrecioPlato.getText().trim() : "";
        if (texto.isEmpty()) {
            lblFichaPrecioFinal.setText("Precio al Cliente: ---");
            lblFichaBaseImponible.setText("Base Imponible Neta: ---");
            lblFichaIvaMonto.setText("IVA (16%): ---");
            return;
        }
        try {
            BigDecimal precioIngresado = importeMonetario(texto);
            BigDecimal tasa = getTasaActual();
            boolean tasaValida = tasa != null && tasa.signum() > 0;
            BigDecimal ivaPorcentaje = getIvaPorcentajeActual();
            if (ivaPorcentaje == null || ivaPorcentaje.compareTo(BigDecimal.ZERO) < 0) {
                ivaPorcentaje = new BigDecimal("16.00");
            }
            String moneda = (cbMonedaBasePlato != null && cbMonedaBasePlato.getSelectedItem() != null)
                    ? String.valueOf(cbMonedaBasePlato.getSelectedItem()) : "USD";
            boolean esVes = "VES".equalsIgnoreCase(moneda);

            boolean aplicaIva = (chkAplicaIvaPlato == null || chkAplicaIvaPlato.isSelected());
            boolean incluyeIva = aplicaIva && (chkPrecioIncluyeIvaPlato != null && chkPrecioIncluyeIvaPlato.isSelected());

            BigDecimal baseFuente;
            BigDecimal ivaFuente;
            BigDecimal totalFuente;

            if (!aplicaIva) {
                baseFuente = BigDecimal.ZERO.setScale(2);
                ivaFuente = BigDecimal.ZERO.setScale(2);
                totalFuente = precioIngresado.setScale(2, RoundingMode.HALF_UP);

                String sim = esVes ? "Bs. " : "$ ";
                String refStr = "";
                if (tasaValida) {
                    BigDecimal ref = esVes ? totalFuente.divide(tasa, 2, RoundingMode.HALF_UP)
                            : totalFuente.multiply(tasa).setScale(2, RoundingMode.HALF_UP);
                    refStr = esVes ? " ($ " + String.format(java.util.Locale.US, "%.2f", ref) + ")"
                            : " (Bs. " + String.format(java.util.Locale.US, "%.2f", ref) + ")";
                }
                lblFichaPrecioFinal.setText("Precio al Cliente: " + sim + String.format(java.util.Locale.US, "%.2f", totalFuente) + refStr);
                lblFichaPrecioFinal.setForeground(new java.awt.Color(0, 120, 50));
                lblFichaBaseImponible.setText("Condición Fiscal: EXENTO DE IVA");
                lblFichaBaseImponible.setForeground(new java.awt.Color(90, 90, 90));
                lblFichaIvaMonto.setText("IVA discriminado: $ 0.00 (Bs. 0.00)");
                lblFichaIvaMonto.setForeground(new java.awt.Color(90, 90, 90));
            } else {
                BigDecimal cien = new BigDecimal("100");
                if (incluyeIva) {
                    totalFuente = precioIngresado.setScale(2, RoundingMode.HALF_UP);
                    baseFuente = totalFuente.multiply(cien).divide(cien.add(ivaPorcentaje), 2, RoundingMode.HALF_UP);
                    ivaFuente = totalFuente.subtract(baseFuente).setScale(2, RoundingMode.HALF_UP);
                } else {
                    baseFuente = precioIngresado.setScale(2, RoundingMode.HALF_UP);
                    ivaFuente = baseFuente.multiply(ivaPorcentaje).divide(cien, 2, RoundingMode.HALF_UP);
                    totalFuente = baseFuente.add(ivaFuente).setScale(2, RoundingMode.HALF_UP);
                }

                String sim = esVes ? "Bs. " : "$ ";
                String refTot = "", refBase = "", refIva = "";
                if (tasaValida) {
                    BigDecimal totAlt = esVes ? totalFuente.divide(tasa, 2, RoundingMode.HALF_UP)
                            : totalFuente.multiply(tasa).setScale(2, RoundingMode.HALF_UP);
                    BigDecimal baseAlt = esVes ? baseFuente.divide(tasa, 2, RoundingMode.HALF_UP)
                            : baseFuente.multiply(tasa).setScale(2, RoundingMode.HALF_UP);
                    BigDecimal ivaAlt = esVes ? ivaFuente.divide(tasa, 2, RoundingMode.HALF_UP)
                            : ivaFuente.multiply(tasa).setScale(2, RoundingMode.HALF_UP);

                    refTot = esVes ? " ($ " + String.format(java.util.Locale.US, "%.2f", totAlt) + ")"
                            : " (Bs. " + String.format(java.util.Locale.US, "%.2f", totAlt) + ")";
                    refBase = esVes ? " ($ " + String.format(java.util.Locale.US, "%.2f", baseAlt) + ")"
                            : " (Bs. " + String.format(java.util.Locale.US, "%.2f", baseAlt) + ")";
                    refIva = esVes ? " ($ " + String.format(java.util.Locale.US, "%.2f", ivaAlt) + ")"
                            : " (Bs. " + String.format(java.util.Locale.US, "%.2f", ivaAlt) + ")";
                }

                String etiFinal = incluyeIva ? "Precio al Cliente (con IVA): " : "Precio al Cliente (+IVA): ";
                lblFichaPrecioFinal.setText(etiFinal + sim + String.format(java.util.Locale.US, "%.2f", totalFuente) + refTot);
                lblFichaPrecioFinal.setForeground(new java.awt.Color(0, 90, 160));

                lblFichaBaseImponible.setText("Base Imponible Neta: " + sim + String.format(java.util.Locale.US, "%.2f", baseFuente) + refBase);
                lblFichaBaseImponible.setForeground(new java.awt.Color(40, 40, 40));

                String etiIva = incluyeIva ? "IVA incluido (" : "IVA a agregar (";
                lblFichaIvaMonto.setText(etiIva + String.format(java.util.Locale.US, "%.2f", ivaPorcentaje) + "%): "
                        + sim + String.format(java.util.Locale.US, "%.2f", ivaFuente) + refIva);
                lblFichaIvaMonto.setForeground(new java.awt.Color(180, 50, 0));
            }
        } catch (Exception ex) {
            lblFichaPrecioFinal.setText("Precio al Cliente: (inválido)");
            lblFichaBaseImponible.setText("Base Imponible: ---");
            lblFichaIvaMonto.setText("IVA: ---");
        }
    }

    /**
     * Sincroniza los detalles editados con la fila del plato (detalles→tabla, solo vista).
     * La persistencia real sigue ocurriendo en Guardar/Editar + refresco de catálogo.
     */
    private void reflejarFormularioEnFilaPlato() {
        if (sincronizandoPlatoForm || TablePlatos == null || txtIdPlato == null) {
            return;
        }
        String idTxt = txtIdPlato.getText().trim();
        if (idTxt.isEmpty() || !(TablePlatos.getModel() instanceof DefaultTableModel m)) {
            return;
        }
        int filaModelo = -1;
        for (int i = 0; i < m.getRowCount(); i++) {
            Object v = m.getValueAt(i, 0);
            if (v != null && idTxt.equals(v.toString())) {
                filaModelo = i;
                break;
            }
        }
        if (filaModelo < 0) {
            return;
        }
        sincronizandoPlatoForm = true;
        try {
            if (txtNombrePlato != null) {
                m.setValueAt(txtNombrePlato.getText().trim(), filaModelo, 1);
            }
            String actual = String.valueOf(m.getValueAt(filaModelo, 2));
            String sufijo = actual.contains("[!]") ? " [!]" : "";
            String moneda = (cbMonedaBasePlato != null && cbMonedaBasePlato.getSelectedItem() != null)
                    ? String.valueOf(cbMonedaBasePlato.getSelectedItem()) : "USD";
            String numTxt = txtPrecioPlato != null ? txtPrecioPlato.getText().trim() : "";
            String precioCelda;
            if (numTxt.isEmpty()) {
                precioCelda = "" + sufijo;
            } else {
                try {
                    precioCelda = ("VES".equalsIgnoreCase(moneda) ? "Bs. " : "$ ")
                            + String.format(java.util.Locale.US, "%.2f", importeMonetario(numTxt)) + sufijo;
                } catch (Exception ex) {
                    precioCelda = numTxt + sufijo;
                }
            }
            m.setValueAt(precioCelda, filaModelo, 2);
            if (m.getColumnCount() > 3) {
                boolean aplica = chkAplicaIvaPlato == null || chkAplicaIvaPlato.isSelected();
                boolean incluye = aplica && chkPrecioIncluyeIvaPlato != null && chkPrecioIncluyeIvaPlato.isSelected();
                m.setValueAt(formatearEtiquetaIva(aplica) + (incluye ? " (Inc.)" : ""), filaModelo, 3);
            }
        } finally {
            sincronizandoPlatoForm = false;
        }
    }

    public javax.swing.JComboBox<String> getCbMonedaBasePlato() {
        return cbMonedaBasePlato;
    }

    public javax.swing.JCheckBox getChkPrecioIncluyeIvaPlato() {
        return chkPrecioIncluyeIvaPlato;
    }

    public javax.swing.JLabel getLblPrecioReferenciaPlato() {
        return lblPrecioReferenciaPlato;
    }

    public javax.swing.JCheckBox getChkAplicaIvaPlato() {
        return chkAplicaIvaPlato;
    }

    public javax.swing.JCheckBox getChkFavoritoFicha() {
        return chkFavoritoFicha;
    }

    public javax.swing.JCheckBox getChkOcultoFicha() {
        return chkOcultoFicha;
    }

    public javax.swing.JPanel getPnlDesgloseFiscalPlato() {
        return pnlDesgloseFiscalPlato;
    }

    public javax.swing.JLabel getLblFichaPrecioFinal() {
        return lblFichaPrecioFinal;
    }

    public javax.swing.JLabel getLblFichaBaseImponible() {
        return lblFichaBaseImponible;
    }

    public javax.swing.JLabel getLblFichaIvaMonto() {
        return lblFichaIvaMonto;
    }

    public javax.swing.JTextField getTxtNombrePlato() {
        return txtNombrePlato;
    }

    public javax.swing.JTextField getTxtIdPlato() {
        return txtIdPlato;
    }

    public javax.swing.JTextField getTxtPrecioPlato() {
        return txtPrecioPlato;
    }

    public javax.swing.JButton getBtnGuardarPlato() {
        return btnGuardarPlato;
    }

    public javax.swing.JButton getBtnEditarPlato() {
        return btnEditarPlato;
    }

    public javax.swing.JButton getBtnNuevoPlato() {
        return btnNuevoPlato;
    }

    public javax.swing.JButton getBtnRegistrarSala() {
        return btnRegistrarSala;
    }

    public javax.swing.JButton getBtnActualizarSala() {
        return btnActualizarSala;
    }

    public javax.swing.JButton getBtnNuevoSala() {
        return btnNuevoSala;
    }

    public javax.swing.JButton getBtnLimpiarUsuario() {
        return btnLimpiarUsuario;
    }

    public javax.swing.JTable getTablePlatos() {
        return TablePlatos;
    }

    public javax.swing.JTable getTableSala() {
        return tableSala;
    }

    public javax.swing.JTextField getTxtIdSala() {
        return txtIdSala;
    }

    public javax.swing.JTextField getTxtNombreSala() {
        return txtNombreSala;
    }

    public javax.swing.JTextField getTxtMesas() {
        return txtMesas;
    }

    public javax.swing.JTextField getTxtNombre() {
        return txtNombre;
    }

    public javax.swing.JTextField getTxtCorreo() {
        return txtCorreo;
    }

    public javax.swing.JPasswordField getTxtPass() {
        return txtPass;
    }

    public javax.swing.JTabbedPane getJTabbedPane1() {
        return jTabbedPane1;
    }

    public void limpiarFormularioUsuario() {
        if (txtNombre != null) txtNombre.setText("");
        if (txtCorreo != null) txtCorreo.setText("");
        if (txtPass != null) txtPass.setText("");
        if (cbxRol != null) cbxRol.setSelectedIndex(0);
        if (TableUsuarios != null) TableUsuarios.clearSelection();
        if (txtNombre != null) txtNombre.requestFocusInWindow();
    }

    private void panelSalas() {
        final long miVersion = ++versionCargaSalasPanel;
        new ListaSalasSwingWorker(
                salasControlador,
                lista -> { if (miVersion == versionCargaSalasPanel) mostrarSalasEnPanel(lista); },
                error -> { if (miVersion == versionCargaSalasPanel) mostrarErrorCargaSalas(error); }).execute();
    }

    private void abrirPedidoRapido() {
        if (!autorizar(PoliticaAcceso.Accion.REGISTRAR_PEDIDOS)) return;
        LimpiarTableMenu();
        modoPedidoRapido = true;
        idPedidoEdicion = -1;
        txtTempIdSala.setText("0");
        txtTempNumMesa.setText("0");
        txtComentario.setText("");
        txtBuscarPlato.setText("");
        actualizarCabeceraMesaDirecta(0, "Pedido Rápido", 0, "RÁPIDO");
        jPanel23.setBorder(javax.swing.BorderFactory.createTitledBorder(
                javax.swing.BorderFactory.createLineBorder(COLOR_CABECERA, 1),
                "PEDIDO RÁPIDO | PARA LLEVAR",
                javax.swing.border.TitledBorder.DEFAULT_JUSTIFICATION,
                javax.swing.border.TitledBorder.DEFAULT_POSITION,
                new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 14), COLOR_CABECERA));
        btnGenerarPedido.setText(politicaAcceso.permite(PoliticaAcceso.Accion.COBRAR_PEDIDOS)
                ? "Cobrar y finalizar" : "Enviar a cocina");
        AjusteTextoUi.ajustarBotonAlTexto(btnGenerarPedido, ANCHO_BOTON_ESTANDAR, ALTO_BOTON_ESTANDAR);
        cargarComboMesoneros();
        ListarPlatos(tblTemPlatos, "");
        jTabbedPane1.setSelectedIndex(3);
        txtBuscarPlato.requestFocusInWindow();
    }

    private void mostrarSalasEnPanel(List<Salas> Listar) {
        this.salasCache = new ArrayList<>(Listar);
        this.salaIdAPrefijo.clear();
        this.salaIdAPrefijo.putAll(ServicioMesa.generarPrefijosSalas(Listar));
        this.prefijoASalaId.clear();
        this.prefijoASalaId.putAll(ServicioMesa.invertirPrefijos(this.salaIdAPrefijo));
        refrescarBarraSalasMesas();
        if (panelSplitScreen != null) {
            panelSplitScreen.actualizarSalas(Listar, this.salaIdAPrefijo);
        }

        PanelSalas.removeAll();
        final long miVersionSalas = ++versionMostrarSalas;
        final java.util.Map<Integer, JButton> botonesSalas = new java.util.HashMap<>();
        javax.swing.ImageIcon iconoSala = new javax.swing.ImageIcon(getClass().getResource("/Img/salas.png"));
        java.awt.Image imgSala = iconoSala.getImage().getScaledInstance(64, 64, java.awt.Image.SCALE_SMOOTH);
        javax.swing.ImageIcon iconoEscalado = new javax.swing.ImageIcon(imgSala);
        for (int i = 0; i < Listar.size(); i++) {
            Salas s = Listar.get(i);
            int id = s.getId();
            String nombre = s.getNombre();
            int cantidad = s.getMesas();
            boolean esBarra = s.esBarra();
            salaTipoMap.put(id, s.getTipo());

            int ocupadas = 0;
            String unidad = esBarra ? "puestos" : "ocupadas";
            String colorOcupacion = "#1C7430";
            String nombreHtml = nombre.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
            JButton boton = new JButton();
            boton.setIcon(iconoEscalado);
            boton.setText("<html><center><b>" + nombreHtml + "</b><br><span style='color:" + colorOcupacion + ";'>"
                    + ocupadas + "/" + cantidad + " " + unidad + "</span></center></html>");
            boton.setToolTipText(nombre + (esBarra ? " [BARRA]" : "") + " - " + ocupadas + " de " + cantidad + " " + (esBarra ? "puestos ocupados" : "mesas ocupadas"));
            boton.setCursor(new Cursor(Cursor.HAND_CURSOR));
            boton.setHorizontalTextPosition(JButton.CENTER);
            boton.setVerticalTextPosition(JButton.BOTTOM);
            boton.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
            boton.setBackground(new Color(255, 255, 255));
            boton.setBorder(javax.swing.BorderFactory.createCompoundBorder(
                    javax.swing.BorderFactory.createLineBorder(COLOR_CABECERA, 1),
                    javax.swing.BorderFactory.createEmptyBorder(10, 10, 10, 10)));
            boton.setFocusPainted(false);
            botonesSalas.put(id, boton);
            PanelSalas.add(boton);
            boton.addActionListener((ActionEvent e) -> {
                panelMesas(id, nombre, cantidad, esBarra);
                jTabbedPane1.setSelectedIndex(2);
            });
        }
        PanelSalas.revalidate();
        PanelSalas.repaint();
        ajustarColumnasSalas();

        Servicio.ConcurrenciaServicio.ejecutarAsync(
                () -> {
                    try {
                        Map<Integer, Integer> res = pedidosControlador.contarMesasOcupadasPorSala();
                        return res != null ? res : Collections.<Integer, Integer>emptyMap();
                    } catch (Exception e) {
                        return Collections.<Integer, Integer>emptyMap();
                    }
                },
                ocupadasPorSala -> {
                    if (miVersionSalas != versionMostrarSalas) {
                        return;
                    }
                    for (Salas s : Listar) {
                        JButton boton = botonesSalas.get(s.getId());
                        if (boton == null) continue;
                        int cantidad = s.getMesas();
                        boolean esBarra = s.esBarra();
                        int ocupadas = ocupadasPorSala.getOrDefault(s.getId(), 0);
                        String unidad = esBarra ? "puestos" : "ocupadas";
                        String colorOcupacion = ocupadas >= cantidad ? "#B42828" : (ocupadas == 0 ? "#1C7430" : "#B1580E");
                        String nombreHtml = s.getNombre().replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
                        boton.setText("<html><center><b>" + nombreHtml + "</b><br><span style='color:" + colorOcupacion + ";'>"
                                + ocupadas + "/" + cantidad + " " + unidad + "</span></center></html>");
                        boton.setToolTipText(s.getNombre() + (esBarra ? " [BARRA]" : "") + " - " + ocupadas + " de " + cantidad
                                + " " + (esBarra ? "puestos ocupados" : "mesas ocupadas"));
                    }
                    PanelSalas.repaint();
                },
                ex -> { }
        );
    }

    /** Ancho objetivo de cada tarjeta de sala para el calculo proporcional de columnas. */
    private static final int ANCHO_TARJETA_SALA_OBJETIVO = 220;

    /**
     * Rejilla proporcional de salas: las columnas se calculan como porcentaje del
     * ancho visible (ancho viewport / ancho objetivo), limitadas al numero de salas.
     * Asi en pantallas angostas salen 2 o mas filas y en pantallas anchas las tarjetas
     * se reparten el 100 % del ancho sin cortarse. Si hay mas salas de las que caben,
     * el scroll vertical las muestra todas.
     */
    private void ajustarColumnasSalas() {
        if (PanelSalas == null || jScrollPane8 == null || jScrollPane8.getViewport() == null) {
            return;
        }
        int ancho = jScrollPane8.getViewport().getExtentSize().width;
        if (ancho <= 0) {
            ancho = jScrollPane8.getWidth();
        }
        if (ancho <= 0) {
            return;
        }
        int n = PanelSalas.getComponentCount();
        if (n == 0) {
            return;
        }
        int cols = Math.max(1, ancho / ANCHO_TARJETA_SALA_OBJETIVO);
        cols = Math.min(cols, n);
        if (PanelSalas.getLayout() instanceof java.awt.GridLayout rejilla && rejilla.getColumns() != cols) {
            rejilla.setColumns(cols);
            PanelSalas.revalidate();
        }
    }

    private void initIvaPlatosYBarraSalas() {
        // 1. Selector moneda, referencia convertida y checkboxes IVA en formulario de Platos (Tab 2)
        if (jPanel11 != null) {
            jPanel11.setPreferredSize(new java.awt.Dimension(340, 520));

            if (txtNombrePlato != null) {
                String ayudaNombreTicket = "Se sugieren nombres cortos o abreviados de platos/productos. "
                        + "Si el nombre supera el ancho del ticket, se recortará automáticamente al imprimir.";
                txtNombrePlato.setToolTipText(ayudaNombreTicket);

                javax.swing.JLabel lblAyudaNombreTicket = new javax.swing.JLabel(
                        "<html>Se sugieren nombres cortos o abreviados<br>para que quepan en el ticket.</html>");
                lblAyudaNombreTicket.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 10));
                lblAyudaNombreTicket.setForeground(new java.awt.Color(75, 85, 99));
                lblAyudaNombreTicket.setToolTipText(ayudaNombreTicket);
                jPanel11.add(lblAyudaNombreTicket,
                        new org.netbeans.lib.awtextra.AbsoluteConstraints(85, 84, 240, 28));
            }

            javax.swing.JLabel lblMoneda = new javax.swing.JLabel("Moneda:");
            lblMoneda.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
            jPanel11.add(lblMoneda, new org.netbeans.lib.awtextra.AbsoluteConstraints(12, 119, 68, 25));

            cbMonedaBasePlato = new javax.swing.JComboBox<>(new String[]{"USD", "VES"});
            cbMonedaBasePlato.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 12));
            cbMonedaBasePlato.setBackground(java.awt.Color.WHITE);
            cbMonedaBasePlato.setToolTipText("Moneda principal fijada para este producto");
            cbMonedaBasePlato.addActionListener(e -> actualizarPrecioReferenciaPlato());
            jPanel11.add(cbMonedaBasePlato, new org.netbeans.lib.awtextra.AbsoluteConstraints(85, 117, 75, 26));

            lblPrecioReferenciaPlato = new javax.swing.JLabel("Ref: ---");
            lblPrecioReferenciaPlato.setFont(new java.awt.Font("Segoe UI", java.awt.Font.ITALIC, 11));
            lblPrecioReferenciaPlato.setForeground(new java.awt.Color(90, 90, 90));
            lblPrecioReferenciaPlato.setToolTipText("Precio convertido referencialmente con la tasa activa del sistema");
            jPanel11.add(lblPrecioReferenciaPlato, new org.netbeans.lib.awtextra.AbsoluteConstraints(165, 117, 160, 26));

            javax.swing.JLabel lblCategoriaFicha = new javax.swing.JLabel("Categoría:");
            lblCategoriaFicha.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
            jPanel11.add(lblCategoriaFicha, new org.netbeans.lib.awtextra.AbsoluteConstraints(12, 189, 68, 25));

            cbCategoriaFicha = new javax.swing.JComboBox<>();
            cbCategoriaFicha.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 12));
            cbCategoriaFicha.setBackground(java.awt.Color.WHITE);
            cbCategoriaFicha.setRenderer(new RendererCategoria());
            cbCategoriaFicha.setToolTipText("Categoría del plato (se guarda con Guardar/Editar)");
            jPanel11.add(cbCategoriaFicha, new org.netbeans.lib.awtextra.AbsoluteConstraints(85, 187, 135, 26));
            cargarCategoriasFicha();

            chkFavoritoFicha = new javax.swing.JCheckBox("★ Favorito");
            chkFavoritoFicha.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 11));
            chkFavoritoFicha.setForeground(new java.awt.Color(160, 100, 0));
            chkFavoritoFicha.setBackground(new java.awt.Color(204, 204, 204));
            chkFavoritoFicha.setOpaque(false);
            chkFavoritoFicha.setFocusable(false);
            chkFavoritoFicha.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
            chkFavoritoFicha.setToolTipText("Marcar como plato favorito (aparece siempre de primero con ★ en pedidos y comandas)");
            jPanel11.add(chkFavoritoFicha, new org.netbeans.lib.awtextra.AbsoluteConstraints(224, 187, 105, 26));

            chkAplicaIvaPlato = new javax.swing.JCheckBox(textoCheckboxIvaPlato(), true);
            chkAplicaIvaPlato.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 11));
            chkAplicaIvaPlato.setBackground(new java.awt.Color(204, 204, 204));
            chkAplicaIvaPlato.setOpaque(false);
            chkAplicaIvaPlato.setFocusable(false);
            chkAplicaIvaPlato.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
            chkAplicaIvaPlato.setToolTipText("Marcar si el plato genera IVA o desmarcar si está exento");
            jPanel11.add(chkAplicaIvaPlato, new org.netbeans.lib.awtextra.AbsoluteConstraints(12, 221, 150, 25));

            chkPrecioIncluyeIvaPlato = new javax.swing.JCheckBox("Incluye IVA", false);
            chkPrecioIncluyeIvaPlato.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 11));
            chkPrecioIncluyeIvaPlato.setBackground(new java.awt.Color(204, 204, 204));
            chkPrecioIncluyeIvaPlato.setOpaque(false);
            chkPrecioIncluyeIvaPlato.setFocusable(false);
            chkPrecioIncluyeIvaPlato.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
            chkPrecioIncluyeIvaPlato.setToolTipText("Indica si el precio ingresado ya incluye el porcentaje de IVA");
            jPanel11.add(chkPrecioIncluyeIvaPlato, new org.netbeans.lib.awtextra.AbsoluteConstraints(165, 221, 110, 25));

            chkOcultoFicha = new javax.swing.JCheckBox("Oculto", false);
            chkOcultoFicha.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 11));
            chkOcultoFicha.setBackground(new java.awt.Color(204, 204, 204));
            chkOcultoFicha.setOpaque(false);
            chkOcultoFicha.setFocusable(false);
            chkOcultoFicha.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
            chkOcultoFicha.setToolTipText("Marcar para ocultar este plato del catálogo de pedido y del popup de favoritos");
            jPanel11.add(chkOcultoFicha, new org.netbeans.lib.awtextra.AbsoluteConstraints(280, 221, 60, 25));

            chkAplicaIvaPlato.addActionListener(e -> {
                boolean gravado = chkAplicaIvaPlato.isSelected();
                chkPrecioIncluyeIvaPlato.setEnabled(gravado);
                if (!gravado) {
                    chkPrecioIncluyeIvaPlato.setSelected(false);
                }
                actualizarDesgloseFiscalFichaPlato();
            });
            chkPrecioIncluyeIvaPlato.addActionListener(e -> actualizarDesgloseFiscalFichaPlato());

            // Panel de Desglose Fiscal en Vivo (Ficha informativa dinámica)
            pnlDesgloseFiscalPlato = new javax.swing.JPanel();
            pnlDesgloseFiscalPlato.setBackground(new java.awt.Color(248, 250, 252));
            pnlDesgloseFiscalPlato.setBorder(javax.swing.BorderFactory.createCompoundBorder(
                    javax.swing.BorderFactory.createLineBorder(new java.awt.Color(0, 122, 204), 1, true),
                    javax.swing.BorderFactory.createEmptyBorder(6, 10, 6, 10)));
            pnlDesgloseFiscalPlato.setLayout(new java.awt.GridLayout(3, 1, 0, 4));

            lblFichaPrecioFinal = new javax.swing.JLabel("Precio al Cliente: ---");
            lblFichaPrecioFinal.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 11));
            lblFichaPrecioFinal.setForeground(new java.awt.Color(0, 90, 160));
            pnlDesgloseFiscalPlato.add(lblFichaPrecioFinal);

            lblFichaBaseImponible = new javax.swing.JLabel("Base Imponible Neta: ---");
            lblFichaBaseImponible.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 11));
            lblFichaBaseImponible.setForeground(new java.awt.Color(40, 40, 40));
            pnlDesgloseFiscalPlato.add(lblFichaBaseImponible);

            lblFichaIvaMonto = new javax.swing.JLabel("IVA (16%): ---");
            lblFichaIvaMonto.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 11));
            lblFichaIvaMonto.setForeground(new java.awt.Color(180, 50, 0));
            pnlDesgloseFiscalPlato.add(lblFichaIvaMonto);

            jPanel11.add(pnlDesgloseFiscalPlato, new org.netbeans.lib.awtextra.AbsoluteConstraints(12, 253, 312, 86));

            chkControlaStock = new javax.swing.JCheckBox("Controlar stock", false);
            chkControlaStock.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 11));
            chkControlaStock.setBackground(new java.awt.Color(204, 204, 204));
            chkControlaStock.setOpaque(false);
            chkControlaStock.setFocusable(false);
            chkControlaStock.setToolTipText("Marcar solo para bebidas, cigarros o productos inventariables (no platos de cocina)");
            jPanel11.add(chkControlaStock, new org.netbeans.lib.awtextra.AbsoluteConstraints(12, 345, 130, 25));

            javax.swing.JLabel lblDestinoCocina = new javax.swing.JLabel("Enviar a cocina:");
            lblDestinoCocina.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 11));
            jPanel11.add(lblDestinoCocina, new org.netbeans.lib.awtextra.AbsoluteConstraints(12, 375, 110, 25));

            cbDestinoCocinaPlato = new javax.swing.JComboBox<>(new String[]{"Según categoría", "Sí, siempre", "No, nunca"});
            cbDestinoCocinaPlato.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 11));
            cbDestinoCocinaPlato.setToolTipText("Destino por defecto del plato. «Según categoría» hereda el flag de la categoría elegida en la ficha; el ítem siempre se puede cambiar en el carrito.");
            cbDestinoCocinaPlato.addActionListener(e -> refrescarEtiquetaDestinoCocinaPlato());
            jPanel11.add(cbDestinoCocinaPlato, new org.netbeans.lib.awtextra.AbsoluteConstraints(124, 375, 150, 25));

            lblDestinoCocinaResuelto = new javax.swing.JLabel("Efectivo: —");
            lblDestinoCocinaResuelto.setFont(new java.awt.Font("Segoe UI", java.awt.Font.ITALIC, 11));
            jPanel11.add(lblDestinoCocinaResuelto, new org.netbeans.lib.awtextra.AbsoluteConstraints(12, 402, 330, 20));

            javax.swing.JLabel lblStockActual = new javax.swing.JLabel("Stock:");
            lblStockActual.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 11));
            jPanel11.add(lblStockActual, new org.netbeans.lib.awtextra.AbsoluteConstraints(144, 345, 42, 25));

            txtStockActualPlato = new javax.swing.JTextField("0");
            txtStockActualPlato.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 12));
            txtStockActualPlato.setHorizontalAlignment(javax.swing.JTextField.RIGHT);
            txtStockActualPlato.setEnabled(false);
            jPanel11.add(txtStockActualPlato, new org.netbeans.lib.awtextra.AbsoluteConstraints(186, 345, 52, 26));

            javax.swing.JLabel lblStockMin = new javax.swing.JLabel("Mín:");
            lblStockMin.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 11));
            jPanel11.add(lblStockMin, new org.netbeans.lib.awtextra.AbsoluteConstraints(243, 345, 32, 25));

            txtStockMinimoPlato = new javax.swing.JTextField("0");
            txtStockMinimoPlato.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 12));
            txtStockMinimoPlato.setHorizontalAlignment(javax.swing.JTextField.RIGHT);
            txtStockMinimoPlato.setEnabled(false);
            txtStockMinimoPlato.setToolTipText("Alerta amarilla cuando el stock baje o iguale este mínimo");
            jPanel11.add(txtStockMinimoPlato, new org.netbeans.lib.awtextra.AbsoluteConstraints(276, 345, 48, 26));

            chkControlaStock.addActionListener(e -> {
                boolean activo = chkControlaStock.isSelected() && chkControlaStock.isEnabled();
                if (txtStockMinimoPlato != null) {
                    txtStockMinimoPlato.setEnabled(activo);
                }
                if (txtStockActualPlato != null) {
                    txtStockActualPlato.setEnabled(activo && !platoEditandoYaControlabaStock);
                }
            });

            // N2: Panel de Variantes del Plato (se muestra solo si hay ID de plato)
            // Posiciona pnlVariantes (y=428..676) y los botones debajo (y=684 / y=734).
            inicializarPanelVariantesPlato();
            if (tblTemPlatos != null && tblTemPlatos.getColumnModel().getColumnCount() > 1) {
                tblTemPlatos.getColumnModel().getColumn(1).setCellRenderer(new javax.swing.table.DefaultTableCellRenderer() {
                    @Override
                    public java.awt.Component getTableCellRendererComponent(
                            javax.swing.JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
                        java.awt.Component comp = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
                        setToolTipText(null);
                        if (!isSelected) {
                            comp.setBackground(table.getBackground());
                            comp.setForeground(table.getForeground());
                            Object idVal = Tables.valorModelo(table, row, 0);
                            if (idVal != null) {
                                try {
                                    Platos p = platosPorId.get(Integer.parseInt(idVal.toString()));
                                    if (p != null && p.isControlaStock()) {
                                        if (p.getStockActual() <= 0) {
                                            comp.setBackground(new java.awt.Color(254, 226, 226));
                                            comp.setForeground(new java.awt.Color(153, 27, 27));
                                            setToolTipText("Stock agotado / negativo (" + p.getStockActual() + ")");
                                        } else if (p.getStockActual() <= p.getStockMinimo()) {
                                            comp.setBackground(new java.awt.Color(254, 243, 199));
                                            comp.setForeground(new java.awt.Color(146, 64, 14));
                                            setToolTipText("Stock bajo (" + p.getStockActual() + " / mín " + p.getStockMinimo() + ")");
                                        }
                                    }
                                } catch (NumberFormatException ignored) {
                                }
                            }
                        }
                        return comp;
                    }
                });
            }
            if (btnEditarPlato != null) {
                btnEditarPlato.setVisible(false);
            }
            if (txtIdPlato != null) {
                txtIdPlato.setVisible(false);
            }

            if (txtPrecioPlato != null) {
                txtPrecioPlato.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
                    @Override
                    public void insertUpdate(javax.swing.event.DocumentEvent e) {
                        actualizarPrecioReferenciaPlato();
                    }
                    @Override
                    public void removeUpdate(javax.swing.event.DocumentEvent e) {
                        actualizarPrecioReferenciaPlato();
                    }
                    @Override
                    public void changedUpdate(javax.swing.event.DocumentEvent e) {
                        actualizarPrecioReferenciaPlato();
                    }
                });
            }
            actualizarDesgloseFiscalFichaPlato();
        }

        // 2. Combo Tipo de Sala en formulario de Salas (Tab 8)
        if (jPanel10 != null) {
            javax.swing.JLabel lblTipoSala = new javax.swing.JLabel("Tipo:");
            lblTipoSala.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
            jPanel10.add(lblTipoSala, new org.netbeans.lib.awtextra.AbsoluteConstraints(20, 185, 60, 25));

            cbTipoSala = new javax.swing.JComboBox<>(new String[]{"SALÓN", "BARRA"});
            cbTipoSala.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 12));
            cbTipoSala.setBackground(java.awt.Color.WHITE);
            cbTipoSala.setToolTipText("Selecciona si el espacio es un Salón tradicional (mesas) o Barra (puestos)");
            cbTipoSala.addActionListener(e -> {
                boolean esBarra = "BARRA".equalsIgnoreCase(String.valueOf(cbTipoSala.getSelectedItem()));
                if (jLabel19 != null) {
                    jLabel19.setText(esBarra ? "Puestos:" : "Mesas:");
                }
            });
            jPanel10.add(cbTipoSala, new org.netbeans.lib.awtextra.AbsoluteConstraints(100, 185, 190, 28));
        }

        // 3. Agregar columna IVA y buscador estándar a TablePlatos
        if (TablePlatos != null && TablePlatos.getModel() instanceof DefaultTableModel modelPlatos) {
            if (modelPlatos.getColumnCount() == 3) {
                modelPlatos.addColumn("IVA");
            }
            TablePlatos.setRowHeight(25);
        }
        // 3b. Sincronización bidireccional tabla <-> formulario de plato:
        // selección (clic o teclado) carga detalles; editar detalles refleja la fila.
        if (TablePlatos != null) {
            TablePlatos.getSelectionModel().addListSelectionListener(e -> {
                if (e.getValueIsAdjusting() || sincronizandoPlatoForm) {
                    return;
                }
                int fila = TablePlatos.getSelectedRow();
                if (fila >= 0) {
                    cargarPlatoEnFormulario(fila);
                }
            });
        }
        javax.swing.event.DocumentListener reflejoPlato = new javax.swing.event.DocumentListener() {
            @Override public void insertUpdate(javax.swing.event.DocumentEvent e) { reflejarFormularioEnFilaPlato(); }
            @Override public void removeUpdate(javax.swing.event.DocumentEvent e) { reflejarFormularioEnFilaPlato(); }
            @Override public void changedUpdate(javax.swing.event.DocumentEvent e) { reflejarFormularioEnFilaPlato(); }
        };
        if (txtNombrePlato != null) {
            txtNombrePlato.getDocument().addDocumentListener(reflejoPlato);
        }
        java.awt.event.ItemListener reflejoIvaPlato = e -> reflejarFormularioEnFilaPlato();
        if (chkAplicaIvaPlato != null) {
            chkAplicaIvaPlato.addItemListener(reflejoIvaPlato);
        }
        if (chkPrecioIncluyeIvaPlato != null) {
            chkPrecioIncluyeIvaPlato.addItemListener(reflejoIvaPlato);
        }
        if (jPanel2 != null && jScrollPane4 != null && TablePlatos != null) {
            javax.swing.JPanel pnlDerechaPlatos = new javax.swing.JPanel(new java.awt.BorderLayout(0, 8));
            pnlDerechaPlatos.setOpaque(false);

            javax.swing.JPanel pnlBuscarAdmin = new javax.swing.JPanel(new java.awt.BorderLayout(6, 0));
            pnlBuscarAdmin.setOpaque(false);
            pnlBuscarAdmin.setBorder(javax.swing.BorderFactory.createEmptyBorder(0, 0, 6, 0));

            javax.swing.JLabel lblBuscarAdmin = new javax.swing.JLabel(" Buscar plato: ");
            lblBuscarAdmin.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
            pnlBuscarAdmin.add(lblBuscarAdmin, java.awt.BorderLayout.WEST);

            txtBuscarAdminPlatos = new javax.swing.JTextField();
            txtBuscarAdminPlatos.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 12));
            txtBuscarAdminPlatos.putClientProperty("JTextField.placeholderText", "Buscar por nombre o categoría...");
            txtBuscarAdminPlatos.addKeyListener(new java.awt.event.KeyAdapter() {
                @Override
                public void keyReleased(java.awt.event.KeyEvent e) {
                    ListarPlatos(TablePlatos, txtBuscarAdminPlatos.getText().trim());
                }
            });
            pnlBuscarAdmin.add(txtBuscarAdminPlatos, java.awt.BorderLayout.CENTER);

            javax.swing.JPanel pnlAccionesAdmin = new javax.swing.JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.RIGHT, 6, 0));
            pnlAccionesAdmin.setOpaque(false);

            javax.swing.JButton btnLimpiarAdmin = new javax.swing.JButton("x");
            btnLimpiarAdmin.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 11));
            btnLimpiarAdmin.setFocusable(false);
            btnLimpiarAdmin.setToolTipText("Limpiar filtro");
            btnLimpiarAdmin.addActionListener(e -> {
                txtBuscarAdminPlatos.setText("");
                ListarPlatos(TablePlatos, "");
                txtBuscarAdminPlatos.requestFocusInWindow();
            });
            pnlAccionesAdmin.add(btnLimpiarAdmin);

            chkFiltroRapidoAdminPlatos = new javax.swing.JCheckBox("Auto-limpiar", true);
            chkFiltroRapidoAdminPlatos.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 11));
            chkFiltroRapidoAdminPlatos.setOpaque(false);
            chkFiltroRapidoAdminPlatos.setFocusable(false);
            chkFiltroRapidoAdminPlatos.setToolTipText("Al elegir un plato se limpia el filtro y se muestra en la lista completa");
            chkFiltroRapidoAdminPlatos.addItemListener(e -> {
                guardarPreferenciaFiltroRapido(chkFiltroRapidoAdminPlatos.isSelected());
            });
            pnlAccionesAdmin.add(chkFiltroRapidoAdminPlatos);

            javax.swing.JButton btnPdfPlatos = new javax.swing.JButton("Exportar PDF");
            btnPdfPlatos.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 11));
            btnPdfPlatos.setFocusable(false);
            btnPdfPlatos.setToolTipText("Exportar catálogo general de platos a PDF");
            btnPdfPlatos.addActionListener(e -> exportarCatalogoPlatosPdfAsync(btnPdfPlatos));
            pnlAccionesAdmin.add(btnPdfPlatos);
            pnlBuscarAdmin.add(pnlAccionesAdmin, java.awt.BorderLayout.EAST);

            jPanel2.removeAll();
            jPanel2.setLayout(new java.awt.BorderLayout(20, 10));
            jPanel2.setBorder(javax.swing.BorderFactory.createEmptyBorder(15, 20, 15, 20));
            scrollFichaPlato = new javax.swing.JScrollPane(jPanel11,
                    javax.swing.JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
                    javax.swing.JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED);
            scrollFichaPlato.setBorder(null);
            scrollFichaPlato.setOpaque(false);
            scrollFichaPlato.getViewport().setOpaque(false);
            scrollFichaPlato.getVerticalScrollBar().setUnitIncrement(16);
            scrollFichaPlato.getHorizontalScrollBar().setUnitIncrement(16);
            scrollFichaPlato.setPreferredSize(new java.awt.Dimension(356, 655));
            jPanel2.add(scrollFichaPlato, java.awt.BorderLayout.WEST);
            pnlDerechaPlatos.add(pnlBuscarAdmin, java.awt.BorderLayout.NORTH);
            pnlDerechaPlatos.add(jScrollPane4, java.awt.BorderLayout.CENTER);
            jPanel2.add(pnlDerechaPlatos, java.awt.BorderLayout.CENTER);
            jPanel2.revalidate();
            jPanel2.repaint();
        }

        // 4. Agregar columna Tipo a tableSala si no la tiene
        if (tableSala != null && tableSala.getModel() instanceof DefaultTableModel modelSala) {
            if (modelSala.getColumnCount() == 3) {
                modelSala.addColumn("Tipo");
            }
        }

        // 5. Columnas adicionales de tableMenu: IVA (6), CocinaOculta (7), VariantesIds (8), VariantesTexto (9)
        asegurarColumnasTableMenu();
    }

    // N2: Variantes del Plato — UI y lógica dual (HTTP remoto / DAO local)
    private void inicializarPanelVariantesPlato() {
        if (jPanel11 == null) {
            return;
        }
        // Panel contenedor para variantes (debajo de inventario, encima de botones)
        javax.swing.JPanel pnlVariantes = new javax.swing.JPanel();
        pnlVariantes.setName("pnlVariantesPlato");
        pnlVariantes.setOpaque(false);
        pnlVariantes.setLayout(new java.awt.BorderLayout(0, 6));
        pnlVariantes.setBorder(javax.swing.BorderFactory.createTitledBorder(
                javax.swing.BorderFactory.createLineBorder(new java.awt.Color(180, 180, 180), 1, true),
                "Variantes del Plato",
                javax.swing.border.TitledBorder.LEFT,
                javax.swing.border.TitledBorder.TOP,
                new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 11),
                new java.awt.Color(80, 80, 80)));

        btnConfigurarVariantes = new javax.swing.JButton("Configurar Variantes (0)...");
        btnConfigurarVariantes.setName("btnConfigurarVariantes");
        btnConfigurarVariantes.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        btnConfigurarVariantes.setPreferredSize(new java.awt.Dimension(290, 32));
        btnConfigurarVariantes.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        btnConfigurarVariantes.setToolTipText("Abre el asistente guiado con plantillas en 1 clic, alta rápida por coma y copia desde otro plato");
        botonSolido(btnConfigurarVariantes, IconosSistema.TEAL_MARCA, java.awt.Color.WHITE);
        IconosSistema.aplicar(btnConfigurarVariantes, IconosSistema.Tipo.LISTA, 15, java.awt.Color.WHITE);
        btnConfigurarVariantes.addActionListener(e -> abrirDialogoConfigurarVariantes());
        pnlVariantes.add(btnConfigurarVariantes, java.awt.BorderLayout.NORTH);

        txtResumenVariantesPlato = new javax.swing.JTextArea("Sin variantes configuradas.");
        txtResumenVariantesPlato.setName("txtResumenVariantesPlato");
        txtResumenVariantesPlato.setEditable(false);
        txtResumenVariantesPlato.setLineWrap(true);
        txtResumenVariantesPlato.setWrapStyleWord(true);
        txtResumenVariantesPlato.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 11));
        txtResumenVariantesPlato.setForeground(new java.awt.Color(70, 75, 85));
        txtResumenVariantesPlato.setBackground(new java.awt.Color(248, 250, 252));
        txtResumenVariantesPlato.setBorder(javax.swing.BorderFactory.createEmptyBorder(4, 6, 4, 6));
        javax.swing.JScrollPane scrollResumen = new javax.swing.JScrollPane(txtResumenVariantesPlato);
        scrollResumen.setBorder(javax.swing.BorderFactory.createLineBorder(new java.awt.Color(220, 224, 230)));
        pnlVariantes.add(scrollResumen, java.awt.BorderLayout.CENTER);

        // Insertar tarjeta resumen de variantes en jPanel11 debajo de lblDestinoCocinaResuelto (y=402..422)
        jPanel11.add(pnlVariantes, new org.netbeans.lib.awtextra.AbsoluteConstraints(10, 428, 320, 118));
        pnlVariantes.setVisible(false);
        jPanel11.setPreferredSize(new java.awt.Dimension(340, 655));
    }

    /**
     * Carga las variantes del plato en el formulario (llamado desde cargarPlatoEnFormulario).
     */
    private void cargarVariantesPlatoEnFormulario(int idPlato) {
        javax.swing.JPanel pnlVariantes = findPanelVariantes();
        if (pnlVariantes == null) {
            return;
        }
        final long miVersion = versionCargaVariantes.incrementAndGet();
        if (idPlato <= 0) {
            pnlVariantes.setVisible(false);
            if (btnConfigurarVariantes != null) {
                btnConfigurarVariantes.setText("Configurar Variantes (0)...");
            }
            limpiarTablasVariantes();
            return;
        }
        // Mostrar inmediatamente la tarjeta para que nunca quede invisible durante la carga
        pnlVariantes.setVisible(true);
        if (txtResumenVariantesPlato != null) {
            txtResumenVariantesPlato.setText("Cargando variantes...");
        }
        jPanel11.revalidate();
        jPanel11.repaint();
        Servicio.ConcurrenciaServicio.ejecutarAsync(
                () -> {
                    if (adaptadorVariantesHttp != null) {
                        return adaptadorVariantesHttp.listar(idPlato);
                    } else {
                        return new Modelo.VariantesPlatoDao().listarActivosPorPlato(idPlato);
                    }
                },
                grupos -> {
                    if (miVersion != versionCargaVariantes.get() || obtenerIdPlatoActual() != idPlato) {
                        return; // Respuesta obsoleta tras cambiar de plato o limpiar ficha
                    }
                    int n = grupos != null ? grupos.size() : 0;
                    if (btnConfigurarVariantes != null) {
                        btnConfigurarVariantes.setText("Configurar Variantes (" + n + ")...");
                    }
                    if (txtResumenVariantesPlato != null) {
                        txtResumenVariantesPlato.setText(formatearResumenVariantes(grupos));
                        txtResumenVariantesPlato.setCaretPosition(0);
                    }
                    pnlVariantes.setVisible(true);
                    jPanel11.revalidate();
                    jPanel11.repaint();
                },
                err -> {
                    if (miVersion != versionCargaVariantes.get() || obtenerIdPlatoActual() != idPlato) {
                        return;
                    }
                    if (btnConfigurarVariantes != null) {
                        btnConfigurarVariantes.setText("Configurar Variantes...");
                    }
                    if (txtResumenVariantesPlato != null) {
                        txtResumenVariantesPlato.setText("No se pudieron cargar las variantes: " + mensajeError(err));
                    }
                    pnlVariantes.setVisible(true);
                    jPanel11.revalidate();
                    jPanel11.repaint();
                });
    }

    private static String formatearResumenVariantes(java.util.List<com.restaurante.shared.dto.GrupoVarianteDto> grupos) {
        if (grupos == null || grupos.isEmpty()) {
            return "Sin variantes configuradas. Pulse 'Configurar Variantes' para agregar grupos y opciones.";
        }
        StringBuilder sb = new StringBuilder();
        for (com.restaurante.shared.dto.GrupoVarianteDto g : grupos) {
            if (sb.length() > 0) sb.append('\n');
            sb.append("• ").append(g.nombre())
              .append(" (").append(g.seleccion().name()).append("): ");
            if (g.opciones() == null || g.opciones().isEmpty()) {
                sb.append("sin opciones");
            } else {
                for (int i = 0; i < g.opciones().size(); i++) {
                    if (i > 0) sb.append(", ");
                    sb.append(g.opciones().get(i).nombre());
                }
            }
        }
        return sb.toString();
    }

    private void limpiarTablasVariantes() {
        if (txtResumenVariantesPlato != null) {
            txtResumenVariantesPlato.setText("Sin variantes configuradas.");
        }
    }

    private javax.swing.JPanel findPanelVariantes() {
        if (jPanel11 == null) {
            return null;
        }
        for (java.awt.Component comp : jPanel11.getComponents()) {
            if ("pnlVariantesPlato".equals(comp.getName())) {
                return (javax.swing.JPanel) comp;
            }
        }
        return null;
    }

    private int obtenerIdPlatoActual() {
        if (txtIdPlato != null && !txtIdPlato.getText().trim().isEmpty()) {
            try {
                return Integer.parseInt(txtIdPlato.getText().trim());
            } catch (NumberFormatException ignored) {
            }
        }
        return -1;
    }

    // --- Modal unificado Configurar Variantes ---

    private void abrirDialogoConfigurarVariantes() {
        int idPlato = obtenerIdPlatoActual();
        if (idPlato <= 0) {
            mostrarAvisoEnBanda("Primero guarde el plato para configurar sus variantes.");
            return;
        }
        String nombrePlato = txtNombrePlato != null ? txtNombrePlato.getText().trim() : ("Plato #" + idPlato);
        if (nombrePlato.isEmpty()) {
            nombrePlato = "Plato #" + idPlato;
        }
        java.util.List<DialogoConfigurarVariantes.PlatoResumen> otrosPlatos = new java.util.ArrayList<>();
        if (TablePlatos != null) {
            for (int i = 0; i < TablePlatos.getRowCount(); i++) {
                Object valId = Tables.valorModelo(TablePlatos, i, 0);
                Object valNombre = Tables.valorModelo(TablePlatos, i, 1);
                if (valId != null && valNombre != null) {
                    try {
                        int pid = Integer.parseInt(valId.toString().trim());
                        if (pid > 0 && pid != idPlato) {
                            otrosPlatos.add(new DialogoConfigurarVariantes.PlatoResumen(pid, valNombre.toString().trim()));
                        }
                    } catch (NumberFormatException ignorado) {
                    }
                }
            }
        }
        DialogoConfigurarVariantes dlg = new DialogoConfigurarVariantes(
                this,
                idPlato,
                nombrePlato,
                adaptadorVariantesHttp,
                otrosPlatos,
                () -> cargarVariantesPlatoEnFormulario(idPlato),
                idUsuarioActualParaPreferencias(),
                crearPreferenciasTablaActivo());
        dlg.setVisible(true);
        // Al cerrar el modal, asegurar sincronización inmediata de la ficha principal
        if (obtenerIdPlatoActual() == idPlato) {
            cargarVariantesPlatoEnFormulario(idPlato);
        }
    }

    /**
     * Llama a esto desde cargarPlatoEnFormulario tras cargar el plato.
     */
    private void cargarVariantesSiHayPlato() {
        int idPlato = obtenerIdPlatoActual();
        if (idPlato > 0) {
            cargarVariantesPlatoEnFormulario(idPlato);
        } else {
            javax.swing.JPanel pnl = findPanelVariantes();
            if (pnl != null) {
                pnl.setVisible(false);
            }
            limpiarTablasVariantes();
        }
    }

    /**
     * Llama a esto desde LimpiarPlatos para resetear el panel de variantes.
     */
    private void resetearPanelVariantes() {
        versionCargaVariantes.incrementAndGet();
        javax.swing.JPanel pnl = findPanelVariantes();
        if (pnl != null) {
            pnl.setVisible(false);
        }
        if (btnConfigurarVariantes != null) {
            btnConfigurarVariantes.setText("Configurar Variantes (0)...");
        }
        limpiarTablasVariantes();
    }

    /**
     * Llena el combo de categoría de la ficha (con opción "Sin categoría").
     * Preserva la selección actual si sigue existiendo.
     */
    private List<Modelo.Categoria> cacheCategoriasActivas = new ArrayList<>();

    private void cargarCategoriasFicha() {
        cargarCategoriasFicha(cacheCategoriasActivas);
    }

    private void cargarCategoriasFicha(List<Modelo.Categoria> categorias) {
        if (cbCategoriaFicha == null) {
            return;
        }
        Object sel = cbCategoriaFicha.getSelectedItem();
        int idSel = (sel instanceof Modelo.Categoria c) ? c.getId() : -1;
        cbCategoriaFicha.removeAllItems();
        cbCategoriaFicha.addItem(new Modelo.Categoria(0, "Sin categoría", null, 0));
        if (categorias != null) {
            for (Modelo.Categoria c : categorias) {
                if (c != null && c.isActivo()) {
                    cbCategoriaFicha.addItem(c);
                }
            }
        }
        if (idSel >= 0) {
            seleccionarCategoriaFicha(idSel);
        }
    }

    private void seleccionarCategoriaFicha(int idCategoria) {
        if (cbCategoriaFicha == null) {
            return;
        }
        for (int i = 0; i < cbCategoriaFicha.getItemCount(); i++) {
            Object o = cbCategoriaFicha.getItemAt(i);
            if (o instanceof Modelo.Categoria c && c.getId() == idCategoria) {
                cbCategoriaFicha.setSelectedIndex(i);
                refrescarEtiquetaDestinoCocinaPlato();
                return;
            }
        }
        cbCategoriaFicha.setSelectedIndex(0);
        refrescarEtiquetaDestinoCocinaPlato();
    }

    private void initPanelMesasMejorado() {
        jPanel22.removeAll();
        jPanel22.setLayout(new java.awt.BorderLayout(8, 8));
        jPanel22.setBorder(javax.swing.BorderFactory.createEmptyBorder(10, 12, 10, 12));

        // Contenedor Norte: Pestañas de Sala arriba + Header de control abajo
        javax.swing.JPanel panelNorteContenedor = new javax.swing.JPanel(new java.awt.BorderLayout(0, 6));
        panelNorteContenedor.setOpaque(false);

        // Barra superior de pestañas de sala (Opción B: 1 solo clic para cambiar de sala)
        panelTabsSalasDirecto = new javax.swing.JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 6, 2));
        panelTabsSalasDirecto.setOpaque(false);
        javax.swing.JScrollPane scrollTabsSalas = new javax.swing.JScrollPane(panelTabsSalasDirecto,
                javax.swing.JScrollPane.VERTICAL_SCROLLBAR_NEVER, javax.swing.JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        scrollTabsSalas.setBorder(null);
        scrollTabsSalas.setOpaque(false);
        scrollTabsSalas.getViewport().setOpaque(false);
        panelNorteContenedor.add(scrollTabsSalas, java.awt.BorderLayout.NORTH);

        // Header Panel (Norte - Línea 2)
        javax.swing.JPanel panelHeader = new javax.swing.JPanel(new java.awt.BorderLayout(10, 0));
        panelHeader.setOpaque(false);

        lblTituloSalaMesas = new javax.swing.JLabel("Selecciona una sala para ver sus mesas");
        lblTituloSalaMesas.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 15));
        lblTituloSalaMesas.setForeground(new java.awt.Color(0, 102, 102));
        panelHeader.add(lblTituloSalaMesas, java.awt.BorderLayout.WEST);

        javax.swing.JPanel panelAcciones = new javax.swing.JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.RIGHT, 10, 0));
        panelAcciones.setOpaque(false);

        lblUltimaCargaMesas = new javax.swing.JLabel("Última actualización: --:--:--");
        lblUltimaCargaMesas.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 12));
        lblUltimaCargaMesas.setForeground(new java.awt.Color(100, 100, 100));
        panelAcciones.add(lblUltimaCargaMesas);

        btnActualizarMesas = new javax.swing.JButton("Actualizar mesas");
        btnActualizarMesas.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        btnActualizarMesas.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        btnActualizarMesas.setToolTipText("Recargar el estado de las mesas de esta sala");
        btnActualizarMesas.setEnabled(false);
        IconosSistema.aplicarAdaptativo(btnActualizarMesas, IconosSistema.Tipo.REFRESCAR, 16);
        btnActualizarMesas.addActionListener(e -> {
            if (idSalaActualMesas > 0 && cantMesasActual > 0) {
                panelMesas(idSalaActualMesas, nombreSalaActualMesas, cantMesasActual);
            }
        });
        panelAcciones.add(btnActualizarMesas);

        if (cbModoAtencion != null) {
            javax.swing.JPanel pnlModo = new javax.swing.JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 4, 0));
            pnlModo.setOpaque(false);
            javax.swing.JLabel lblModo = new javax.swing.JLabel("Modo:");
            lblModo.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 11));
            lblModo.setForeground(COLOR_CABECERA);
            pnlModo.add(lblModo);
            pnlModo.add(cbModoAtencion);
            panelAcciones.add(pnlModo);
        }

        panelHeader.add(panelAcciones, java.awt.BorderLayout.EAST);
        panelHeader.addComponentListener(new java.awt.event.ComponentAdapter() {
            private void ajustarDistribucion() {
                java.awt.LayoutManager layout = panelHeader.getLayout();
                if (!(layout instanceof java.awt.BorderLayout)) return;
                int anchoNecesario = lblTituloSalaMesas.getPreferredSize().width
                        + panelAcciones.getPreferredSize().width + 10;
                boolean apilado = panelHeader.getWidth() < anchoNecesario;
                panelHeader.remove(lblTituloSalaMesas);
                panelHeader.remove(panelAcciones);
                if (apilado) {
                    panelHeader.add(lblTituloSalaMesas, java.awt.BorderLayout.NORTH);
                    panelHeader.add(panelAcciones, java.awt.BorderLayout.SOUTH);
                } else {
                    panelHeader.add(lblTituloSalaMesas, java.awt.BorderLayout.WEST);
                    panelHeader.add(panelAcciones, java.awt.BorderLayout.EAST);
                }
                panelHeader.revalidate();
            }

            @Override
            public void componentResized(java.awt.event.ComponentEvent e) {
                ajustarDistribucion();
            }
        });
        panelNorteContenedor.add(panelHeader, java.awt.BorderLayout.SOUTH);

        jPanel22.add(panelNorteContenedor, java.awt.BorderLayout.NORTH);

        // Centro (Scroll de mesas)
        jPanel22.add(jScrollPane9, java.awt.BorderLayout.CENTER);

        // Footer Panel (Sur - Leyenda)
        javax.swing.JPanel panelFooter = new javax.swing.JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 15, 4));
        panelFooter.setOpaque(false);
        javax.swing.JLabel lblLeyendaTitulo = new javax.swing.JLabel("Leyenda:");
        lblLeyendaTitulo.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        panelFooter.add(lblLeyendaTitulo);
        panelFooter.add(cuadroColor(Servicio.ServicioMesa.FONDO_MESA_LIBRE, "Libre"));
        panelFooter.add(cuadroColor(Servicio.ServicioMesa.FONDO_MESA_OCUPADA, "Ocupada"));
        panelFooter.add(cuadroColor(Servicio.ServicioMesa.FONDO_MESA_UNIDA, "Unida"));
        panelFooter.add(cuadroColor(Servicio.ServicioMesa.FONDO_MESA_PREFACTURA, "Cuenta"));
        panelFooter.add(cuadroColor(Servicio.ServicioMesa.FONDO_MESA_COBRADA, "Por limpiar"));

        jPanel22.add(panelFooter, java.awt.BorderLayout.SOUTH);
        jPanel22.revalidate();
        jPanel22.repaint();
    }

    javax.swing.JLabel cuadroColor(java.awt.Color color, String texto) {
        javax.swing.JLabel label = new javax.swing.JLabel("  " + texto + "  ");
        label.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        label.setOpaque(true);
        label.setBackground(color);
        double luminancia = (0.299 * color.getRed() + 0.587 * color.getGreen() + 0.114 * color.getBlue()) / 255.0;
        label.setForeground(luminancia > 0.6 ? java.awt.Color.BLACK : java.awt.Color.WHITE);
        label.setBorder(javax.swing.BorderFactory.createCompoundBorder(
                javax.swing.BorderFactory.createLineBorder(color.darker(), 1, true),
                javax.swing.BorderFactory.createEmptyBorder(3, 8, 3, 8)));
        return label;
    }

    //crear mesas / puestos
    private void panelMesas(int id_sala, int cant) {
        panelMesas(id_sala, "SALA " + id_sala, cant, false);
    }

    private void panelMesas(int id_sala, String nombreSala, int cant) {
        boolean esBarra = "BARRA".equalsIgnoreCase(salaTipoMap.getOrDefault(id_sala, "SALON"));
        panelMesas(id_sala, nombreSala, cant, esBarra);
    }

    private void panelMesas(int id_sala, String nombreSala, int cant, boolean esBarra) {
        this.idSalaActualMesas = id_sala;
        this.nombreSalaActualMesas = nombreSala;
        this.cantMesasActual = cant;
        this.salaActualEsBarra = esBarra;
        if (lblTituloSalaMesas != null) {
            String etiqueta = esBarra ? "puestos de la Barra: " : "mesas de: ";
            lblTituloSalaMesas.setText("Cargando " + etiqueta + (nombreSala != null ? nombreSala : ("SALA " + id_sala)) + "...");
        }
        if (btnActualizarMesas != null) {
            btnActualizarMesas.setEnabled(true);
        }
        PanelMesas.removeAll();
        PanelMesas.revalidate();
        PanelMesas.repaint();
        long version = ++versionPanelMesas;
        new PanelMesasSwingWorker(pedidosControlador, id_sala, cant,
                datos -> {
                    if (version == versionPanelMesas) {
                        mostrarPanelMesas(id_sala, nombreSala, cant, datos);
                    }
                }, error -> {
                    if (version == versionPanelMesas) {
                        mostrarErrorConsultaMesas(error);
                    }
                }).execute();
    }

    private void mostrarPanelMesas(int id_sala, int cant, Map<Integer, Integer> estados) {
        mostrarPanelMesas(id_sala, "SALA " + id_sala, cant, new PanelMesasSwingWorker.DatosMesasSala(estados, Collections.emptyMap()));
    }

    private void mostrarPanelMesas(int id_sala, String nombreSala, int cant, Map<Integer, Integer> estados) {
        mostrarPanelMesas(id_sala, nombreSala, cant, new PanelMesasSwingWorker.DatosMesasSala(estados, Collections.emptyMap()));
    }

    private void mostrarPanelMesas(int id_sala, String nombreSala, int cant, PanelMesasSwingWorker.DatosMesasSala datos) {
        this.idSalaActualMesas = id_sala;
        this.nombreSalaActualMesas = nombreSala;
        this.cantMesasActual = cant;
        boolean esBarra = this.salaActualEsBarra || "BARRA".equalsIgnoreCase(salaTipoMap.getOrDefault(id_sala, "SALON"));
        if (lblTituloSalaMesas != null) {
            String etiqueta = esBarra ? "Puestos de la Barra: " : "Mesas de: ";
            String unidad = esBarra ? " puestos" : " mesas";
            lblTituloSalaMesas.setText(etiqueta + (nombreSala != null ? nombreSala : ("SALA " + id_sala)) + " (" + cant + unidad + ")");
        }
        if (lblUltimaCargaMesas != null) {
            lblUltimaCargaMesas.setText("Última actualización: "
                    + java.time.LocalTime.now().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss")));
        }
        if (btnActualizarMesas != null) {
            btnActualizarMesas.setEnabled(true);
        }
        Map<Integer, Integer> estados = datos != null ? datos.getPedidosPendientes() : Collections.emptyMap();
        Map<Integer, String> mesonerosMesas = datos != null ? datos.getMesonerosMesas() : Collections.emptyMap();
        Map<Integer, com.restaurante.shared.dto.MesaUnidaDto> mesasUnidas =
                datos != null ? datos.getMesasUnidas() : Collections.emptyMap();
        java.util.Set<Integer> mesasPorLimpiar =
                datos != null ? datos.getMesasPorLimpiar() : Collections.emptySet();
        Map<String, String> nombresVisuales = ServicioMesoneroNombre.resolverNombresVisualesDesdeStrings(mesonerosMesas.values());

        String prefijoSala = salaIdAPrefijo.getOrDefault(id_sala, ServicioMesa.sugerirPrefijoBase(nombreSala, esBarra));

        List<JButton> botonesMesa = new ArrayList<>();
        for (int i = 1; i <= cant; i++) {
            int num_mesa = i;
            String codigoMesa = ServicioMesa.formatearCodigo(prefijoSala, num_mesa);
            JButton boton = new JButton() {
                @Override
                protected void paintComponent(java.awt.Graphics g) {
                    java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
                    g2.setColor(getBackground());
                    g2.fillRect(0, 0, getWidth(), getHeight());
                    super.paintComponent(g2);
                    g2.dispose();
                }
            };
            boton.setContentAreaFilled(false);
            boton.setOpaque(true);
            java.net.URL urlMesa = getClass().getResource("/Img/mesa.png");
            if (urlMesa != null) {
                java.awt.Image imgMesa = new ImageIcon(urlMesa).getImage()
                        .getScaledInstance(48, 48, java.awt.Image.SCALE_SMOOTH);
                boton.setIcon(new ImageIcon(imgMesa));
            }
            boton.setHorizontalTextPosition(JButton.CENTER);
            boton.setVerticalTextPosition(JButton.BOTTOM);
            int verificar = estados.getOrDefault(num_mesa, 0);
            com.restaurante.shared.dto.MesaUnidaDto vinculoUnida =
                    (verificar <= 0) ? mesasUnidas.get(num_mesa) : null;
            boolean esPorLimpiar = (verificar <= 0) && (vinculoUnida == null) && mesasPorLimpiar.contains(num_mesa);
            String nombreMesonero = mesonerosMesas.get(num_mesa);
            String visual = (nombreMesonero != null && !nombreMesonero.isBlank())
                    ? nombresVisuales.getOrDefault(nombreMesonero.trim(), ServicioMesoneroNombre.extraerPrimerNombre(nombreMesonero))
                    : null;

            String prefijoTexto = esBarra ? "PUESTO " : "MESA ";
            boolean prefactura = verificar > 0 && ServicioMesa.tienePreFactura(verificar);
            String escCodigoMesa = escapeHtml(codigoMesa);
            String escPrefijoTexto = escapeHtml(prefijoTexto);
            String escVisual = visual != null ? escapeHtml(visual) : null;

            if (prefactura) {
                boton.setBackground(Servicio.ServicioMesa.FONDO_MESA_PREFACTURA);
                boton.setText("<html><center><font size='+2'><b>" + escCodigoMesa + "</b></font><br>"
                        + "<span style='font-size:11px;'><b>" + escPrefijoTexto + i + "</b></span><br>"
                        + "<span style='font-size:10px; background-color:#0D47A1; color:#FFFFFF; padding:1px 3px;'><b>[CUENTA]</b></span>"
                        + (escVisual != null ? "<br><span style='font-size:10px;'><b>" + escVisual + "</b></span>" : "")
                        + "</center></html>");
                boton.setToolTipText("Cuenta solicitada (" + codigoMesa + ") - Pedido #" + verificar + (nombreMesonero != null ? " (" + nombreMesonero + ")" : ""));
            } else if (verificar > 0) {
                boton.setBackground(Servicio.ServicioMesa.FONDO_MESA_OCUPADA);
                if (escVisual != null && !escVisual.isBlank()) {
                    boton.setText("<html><center><font size='+2'><b>" + escCodigoMesa + "</b></font><br><span style='font-size:12px;'><b>" + escPrefijoTexto + i + "</b></span><br><span style='font-size:12px;'><b>" + escVisual + "</b></span></center></html>");
                    boton.setToolTipText((esBarra ? "Puesto Ocupado (" : "Mesa Ocupada (") + codigoMesa + ") - Atendida por: " + nombreMesonero);
                } else {
                    boton.setText("<html><center><font size='+2'><b>" + escCodigoMesa + "</b></font><br><span style='font-size:12px;'><b>" + escPrefijoTexto + i + "</b></span></center></html>");
                    boton.setToolTipText((esBarra ? "Puesto Ocupado (" : "Mesa Ocupada (") + codigoMesa + ") (Sin mesonero asignado)");
                }
            } else if (vinculoUnida != null) {
                String prefPrinc = salaIdAPrefijo.getOrDefault(vinculoUnida.idSalaPrincipal(),
                        "S" + vinculoUnida.idSalaPrincipal());
                String codigoPrinc = ServicioMesa.formatearCodigo(prefPrinc, vinculoUnida.numMesaPrincipal());
                boton.setBackground(Servicio.ServicioMesa.FONDO_MESA_UNIDA);
                boton.setText("<html><center><font size='+2'><b>" + escCodigoMesa + "</b></font><br>"
                        + "<span style='font-size:11px;'><b>" + escPrefijoTexto + i + "</b></span><br>"
                        + "<span style='font-size:10px; background-color:#4A148C; color:#FFF176; padding:1px 3px;'><b>UNIDA → " + escapeHtml(codigoPrinc) + "</b></span>"
                        + "</center></html>");
                boton.setToolTipText("Unida físicamente a " + codigoPrinc + " (Pedido #"
                        + vinculoUnida.idPedidoPrincipal() + ") · Clic para abrir la cuenta principal");
            } else if (esPorLimpiar) {
                boton.setBackground(Servicio.ServicioMesa.FONDO_MESA_COBRADA);
                boton.setText("<html><center><font size='+2'><b>" + escCodigoMesa + "</b></font><br>"
                        + "<span style='font-size:11px;'><b>" + escPrefijoTexto + i + "</b></span><br>"
                        + "<span style='font-size:10px; background-color:#37474F; color:#FFF176; padding:1px 3px;'><b>POR LIMPIAR</b></span>"
                        + "</center></html>");
                boton.setToolTipText("Pendiente por limpiar (" + codigoMesa + ") · Clic derecho para marcar lista");
            } else {
                boton.setBackground(Servicio.ServicioMesa.FONDO_MESA_LIBRE);
                boton.setText("<html><center><font size='+2'><b>" + escCodigoMesa + "</b></font><br><span style='font-size:12px;'><b>" + escPrefijoTexto + i + "</b></span><br><span style='font-size:12px;'><b>LIBRE</b></span></center></html>");
                boton.setToolTipText((esBarra ? "Puesto " : "Mesa ") + i + " (" + codigoMesa + ") Disponible");
            }
            boton.setForeground(Color.WHITE);
            // Borde visible por estado (el fondo aclara/oscurece el contorno) y margen
            // interno para que el texto no toque el borde.
            boton.setBorder(javax.swing.BorderFactory.createCompoundBorder(
                    javax.swing.BorderFactory.createLineBorder(boton.getBackground().darker(), 2),
                    javax.swing.BorderFactory.createEmptyBorder(4, 6, 4, 6)));
            boton.setFocusable(false);
            boton.setCursor(new Cursor(Cursor.HAND_CURSOR));
            botonesMesa.add(boton);
            if (verificar > 0 && politicaAcceso.permite(PoliticaAcceso.Accion.OPERAR_MESAS)) {
                final int pedCtx = verificar;
                final int salaCtx = id_sala;
                final String nombreSalaCtx = nombreSala != null ? nombreSala : ("SALA " + id_sala);
                final int mesaCtx = num_mesa;
                final int cantCtx = cant;
                final boolean esBarraCtx = esBarra;
                boton.addMouseListener(new java.awt.event.MouseAdapter() {
                    private void intentarMenu(java.awt.event.MouseEvent ev) {
                        if (ev.isPopupTrigger()) {
                            javax.swing.JPopupMenu menu = new javax.swing.JPopupMenu();
                            javax.swing.JMenuItem miCambiar = new javax.swing.JMenuItem("Cambiar de mesa...");
                            miCambiar.addActionListener(a -> abrirCambioMesaDesdeMapa(
                                    pedCtx, salaCtx, nombreSalaCtx, mesaCtx, cantCtx, esBarraCtx));
                            menu.add(miCambiar);
                            javax.swing.JMenuItem miUnir = new javax.swing.JMenuItem("Unir con otra mesa...");
                            miUnir.addActionListener(a -> abrirUnionMesasDesdeMapa(
                                    pedCtx, salaCtx, nombreSalaCtx, mesaCtx, cantCtx, esBarraCtx));
                            menu.add(miUnir);
                            javax.swing.JMenuItem miAnexar = new javax.swing.JMenuItem("Anexar mesa libre...");
                            miAnexar.addActionListener(a -> abrirAnexoMesaLibreDesdeMapa(
                                    pedCtx, salaCtx, nombreSalaCtx, mesaCtx, cantCtx, esBarraCtx));
                            menu.add(miAnexar);
                            javax.swing.JMenuItem miTransf = new javax.swing.JMenuItem("Transferir ítems...");
                            miTransf.addActionListener(a -> abrirTransferenciaItemsDesdeMapa(
                                    pedCtx, salaCtx, nombreSalaCtx, mesaCtx, cantCtx, esBarraCtx));
                            menu.add(miTransf);
                            javax.swing.JMenuItem miDividir = new javax.swing.JMenuItem("Dividir cuenta...");
                            miDividir.addActionListener(a -> abrirDivisionCuentaDesdeMapa(
                                    pedCtx, salaCtx, nombreSalaCtx, mesaCtx, cantCtx, esBarraCtx));
                            menu.add(miDividir);
                            javax.swing.JMenuItem miMesonero = new javax.swing.JMenuItem("Cambiar / reasignar mesonero...");
                            miMesonero.addActionListener(a -> abrirReasignacionMesoneroDesdeMapa(
                                    pedCtx, salaCtx, nombreSalaCtx, mesaCtx, cantCtx, esBarraCtx));
                            menu.add(miMesonero);
                            menu.show(boton, ev.getX(), ev.getY());
                        }
                    }
                    @Override public void mousePressed(java.awt.event.MouseEvent ev) { intentarMenu(ev); }
                    @Override public void mouseReleased(java.awt.event.MouseEvent ev) { intentarMenu(ev); }
                });
            } else if (vinculoUnida != null && politicaAcceso.permite(PoliticaAcceso.Accion.OPERAR_MESAS)) {
                final com.restaurante.shared.dto.MesaUnidaDto vincCtx = vinculoUnida;
                final String codigoCtx = codigoMesa;
                final int salaOrigCtx = id_sala;
                final String nombreSalaOrigCtx = nombreSala != null ? nombreSala : ("SALA " + id_sala);
                final int cantOrigCtx = cant;
                final boolean esBarraOrigCtx = esBarra;
                boton.addMouseListener(new java.awt.event.MouseAdapter() {
                    private void intentarMenu(java.awt.event.MouseEvent ev) {
                        if (ev.isPopupTrigger()) {
                            String prefPrinc = salaIdAPrefijo.getOrDefault(vincCtx.idSalaPrincipal(),
                                    "S" + vincCtx.idSalaPrincipal());
                            String codigoPrinc = ServicioMesa.formatearCodigo(prefPrinc, vincCtx.numMesaPrincipal());
                            javax.swing.JPopupMenu menu = new javax.swing.JPopupMenu();
                            javax.swing.JMenuItem miIr = new javax.swing.JMenuItem("Ir a cuenta principal (" + codigoPrinc + ")");
                            miIr.addActionListener(a -> {
                                mostrarAvisoEnBanda("Mesa " + codigoCtx + " unida físicamente a " + codigoPrinc
                                        + " (Pedido #" + vincCtx.idPedidoPrincipal() + ")");
                                cargarPedidoEnPantalla(vincCtx.idPedidoPrincipal(), true);
                            });
                            menu.add(miIr);
                            javax.swing.JMenuItem miDesv = new javax.swing.JMenuItem("Desvincular mesa " + codigoCtx + " (liberar)");
                            miDesv.addActionListener(a -> desvincularMesaDesdeMapa(
                                    vincCtx, codigoCtx, salaOrigCtx, nombreSalaOrigCtx, cantOrigCtx, esBarraOrigCtx));
                            menu.add(miDesv);
                            menu.show(boton, ev.getX(), ev.getY());
                        }
                    }
                    @Override public void mousePressed(java.awt.event.MouseEvent ev) { intentarMenu(ev); }
                    @Override public void mouseReleased(java.awt.event.MouseEvent ev) { intentarMenu(ev); }
                });
            } else if (esPorLimpiar && (politicaAcceso.permite(PoliticaAcceso.Accion.OPERAR_MESAS)
                    || politicaAcceso.permite(PoliticaAcceso.Accion.REGISTRAR_PEDIDOS))) {
                final int salaCtx = id_sala;
                final int mesaCtx = num_mesa;
                final String codigoCtx = codigoMesa;
                final String nombreSalaOrigCtx = nombreSala != null ? nombreSala : ("SALA " + id_sala);
                final int cantOrigCtx = cant;
                final boolean esBarraOrigCtx = esBarra;
                boton.addMouseListener(new java.awt.event.MouseAdapter() {
                    private void intentarMenu(java.awt.event.MouseEvent ev) {
                        if (ev.isPopupTrigger()) {
                            javax.swing.JPopupMenu menu = new javax.swing.JPopupMenu();
                            javax.swing.JMenuItem miLista = new javax.swing.JMenuItem("Marcar mesa " + codigoCtx + " lista (Libre)");
                            miLista.addActionListener(a -> {
                                String actor = getNombreUsuarioActual();
                                new javax.swing.SwingWorker<Boolean, Void>() {
                                    @Override protected Boolean doInBackground() {
                                        return pedidosControlador.marcarMesaLista(salaCtx, mesaCtx, actor);
                                    }
                                    @Override protected void done() {
                                        mostrarAvisoEnBanda("Mesa " + codigoCtx + " marcada como lista (Libre).");
                                        panelMesas(salaCtx, nombreSalaOrigCtx, cantOrigCtx, esBarraOrigCtx);
                                    }
                                }.execute();
                            });
                            menu.add(miLista);
                            menu.show(boton, ev.getX(), ev.getY());
                        }
                    }
                    @Override public void mousePressed(java.awt.event.MouseEvent ev) { intentarMenu(ev); }
                    @Override public void mouseReleased(java.awt.event.MouseEvent ev) { intentarMenu(ev); }
                });
            }
            boton.addActionListener((ActionEvent e) -> {
                if (verificar > 0) {
                    if (!politicaAcceso.permite(PoliticaAcceso.Accion.CONSULTAR_PEDIDOS_PENDIENTES)) {
                        JOptionPane.showMessageDialog(this,
                                "Este espacio tiene un pedido pendiente. Solicita a un administrador que lo gestione.",
                                "Pedido pendiente", JOptionPane.WARNING_MESSAGE);
                        return;
                    }
                    cargarPedidoEnPantalla(verificar, true);
                } else if (vinculoUnida != null) {
                    if (!politicaAcceso.permite(PoliticaAcceso.Accion.CONSULTAR_PEDIDOS_PENDIENTES)) {
                        JOptionPane.showMessageDialog(this,
                                "Esta mesa está unida físicamente a otra cuenta abierta. Solicita a un administrador que la gestione.",
                                "Mesa unida", JOptionPane.WARNING_MESSAGE);
                        return;
                    }
                    String prefPrinc = salaIdAPrefijo.getOrDefault(vinculoUnida.idSalaPrincipal(),
                            "S" + vinculoUnida.idSalaPrincipal());
                    String codigoPrinc = ServicioMesa.formatearCodigo(prefPrinc, vinculoUnida.numMesaPrincipal());
                    mostrarAvisoEnBanda("Mesa " + codigoMesa + " unida físicamente a " + codigoPrinc
                            + " (Pedido #" + vinculoUnida.idPedidoPrincipal() + ")");
                    cargarPedidoEnPantalla(vinculoUnida.idPedidoPrincipal(), true);
                } else {
                    LimpiarTableMenu();
                    txtComentario.setText("");
                    txtBuscarPlato.setText("");
                    ListarPlatos(tblTemPlatos, txtBuscarPlato.getText());
                    txtTempIdSala.setText("" + id_sala);
                    txtTempNumMesa.setText("" + num_mesa);
                    cargarComboMesoneros();
                    actualizarCabeceraMesaDirecta(id_sala, nombreSala, num_mesa, codigoMesa);
                    jPanel23.setBorder(javax.swing.BorderFactory.createTitledBorder(
                            javax.swing.BorderFactory.createLineBorder(new java.awt.Color(0, 102, 102)),
                            "PEDIDO - " + (nombreSala != null ? nombreSala : ("SALA " + id_sala)) + " | " + codigoMesa + " (" + (esBarra ? "PUESTO " : "MESA ") + num_mesa + ")",
                            javax.swing.border.TitledBorder.DEFAULT_JUSTIFICATION,
                            javax.swing.border.TitledBorder.DEFAULT_POSITION,
                            new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 14),
                            new java.awt.Color(0, 102, 102)));
                    jTabbedPane1.setSelectedIndex(3);
                    txtBuscarPlato.requestFocusInWindow();
                }
            });
        }
        PanelMesas.removeAll();
        for (JButton boton : botonesMesa) {
            PanelMesas.add(boton);
        }
        PanelMesas.revalidate();
        PanelMesas.repaint();
        refrescarBarraSalasMesas();
    }

    private void abrirCambioMesaDesdeMapa(int idPedido, int idSalaOrig, String nombreSalaOrig,
            int numMesaOrig, int cantMesasOrig, boolean esBarraOrig) {
        if (idPedido <= 0 || !politicaAcceso.permite(PoliticaAcceso.Accion.OPERAR_MESAS)) {
            return;
        }
        record DatosMapa(int version, boolean tieneComandas, List<Salas> salas, List<String> codigosAnexas) {}
        String actor = getNombreUsuarioActual();
        new javax.swing.SwingWorker<DatosMapa, Void>() {
            @Override
            protected DatosMapa doInBackground() {
                Pedidos ped = pedidosControlador.verPedido(idPedido);
                int version = ped != null && ped.getVersionPrecio() > 0 ? ped.getVersionPrecio() : 1;
                boolean tieneComandas = false;
                try {
                    List<Modelo.ComandaMarcha> marchas = pedidosControlador.listarComandasMarchas(idPedido);
                    tieneComandas = marchas != null && !marchas.isEmpty();
                } catch (Exception ignored) { }
                if (!tieneComandas) {
                    try {
                        List<DetallePedido> dets = pedidosControlador.verPedidoDetalle(idPedido);
                        tieneComandas = dets != null && !dets.isEmpty();
                    } catch (Exception ignored) { }
                }
                List<Salas> salas = salasControlador.listar();
                List<String> anexas = codigosAnexasDePedidoMapa(idPedido, salas);
                return new DatosMapa(version, tieneComandas, salas != null ? salas : List.of(), anexas);
            }

            @Override
            protected void done() {
                try {
                    DatosMapa datos = get();
                    DialogoCambiarMesa dlg = new DialogoCambiarMesa(
                            Sistema.this,
                            idPedido,
                            idSalaOrig,
                            nombreSalaOrig,
                            numMesaOrig,
                            datos.version(),
                            datos.tieneComandas(),
                            datos.salas(),
                            idSala -> {
                                Map<Integer, Modelo.PedidosRepositorio.InfoMesaResumen> det =
                                        pedidosControlador.consultarDetalleMesasPendientes(idSala);
                                Map<Integer, Integer> ocup = new java.util.HashMap<>();
                                if (det != null) {
                                    det.forEach((m, info) -> ocup.put(m, info != null ? info.idPedido() : 1));
                                }
                                Map<Integer, com.restaurante.shared.dto.MesaUnidaDto> un =
                                        pedidosControlador.consultarMesasUnidasEnSala(idSala);
                                if (un != null) {
                                    un.forEach((m, v) -> ocup.putIfAbsent(m, v.idPedidoPrincipal()));
                                }
                                java.util.Set<Integer> limp = pedidosControlador.consultarMesasPorLimpiarEnSala(idSala);
                                if (limp != null) {
                                    limp.forEach(m -> ocup.putIfAbsent(m, -1));
                                }
                                return ocup;
                            },
                            (idSalaDest, numMesaDest, motivo) -> pedidosControlador.cambiarMesa(
                                    idPedido, idSalaDest, numMesaDest, datos.version(), motivo, actor),
                            datos.codigosAnexas()
                    );
                    dlg.setVisible(true);
                    com.restaurante.shared.dto.ResultadoCambiarMesaDto res = dlg.getResultado();
                    if (res != null) {
                        if (dlg.debeAvisarCocina()) {
                            Servicio.ServicioComandaCocina.imprimirAvisoCambioMesaAsync(res, actor, err ->
                                    javax.swing.SwingUtilities.invokeLater(() -> mostrarAvisoEnBanda(
                                            "Mesa trasladada, pero no se pudo imprimir aviso a cocina: " + err)));
                        }
                        mostrarAvisoEnBanda("Cuenta #" + res.idPedido() + " trasladada a "
                                + res.nombreSalaDestino() + " · Mesa " + res.numeroMesaDestino());
                        panelMesas(idSalaOrig, nombreSalaOrig, cantMesasOrig, esBarraOrig);
                    }
                } catch (Exception ex) {
                    Throwable causa = ex.getCause() != null ? ex.getCause() : ex;
                    JOptionPane.showMessageDialog(Sistema.this,
                            "No se pudo preparar el cambio de mesa:\n"
                                    + (causa.getMessage() != null ? causa.getMessage() : "Error inesperado"),
                            "Cambiar de mesa", JOptionPane.WARNING_MESSAGE);
                }
            }
        }.execute();
    }

    private List<String> codigosAnexasDePedidoMapa(int idPedido, List<Salas> salas) {
        List<com.restaurante.shared.dto.MesaUnidaDto> anexas = pedidosControlador.consultarAnexasDePedido(idPedido);
        if (anexas == null || anexas.isEmpty()) return List.of();
        Map<Integer, String> prefs = salas != null && !salas.isEmpty()
                ? ServicioMesa.generarPrefijosSalas(salas)
                : salaIdAPrefijo;
        List<String> cods = new ArrayList<>();
        for (var u : anexas) {
            String pref = prefs.getOrDefault(u.idSalaSecundaria(), "S" + u.idSalaSecundaria());
            cods.add(ServicioMesa.formatearCodigo(pref, u.numMesaSecundaria()));
        }
        return cods;
    }

    private void abrirAnexoMesaLibreDesdeMapa(int idPedidoPrinc, int idSalaPrinc, String nombreSalaPrinc,
            int numMesaPrinc, int cantMesasOrig, boolean esBarraOrig) {
        if (idPedidoPrinc <= 0 || !politicaAcceso.permite(PoliticaAcceso.Accion.OPERAR_MESAS)) {
            return;
        }
        String actor = getNombreUsuarioActual();
        new javax.swing.SwingWorker<List<Salas>, Void>() {
            @Override
            protected List<Salas> doInBackground() {
                List<Salas> s = salasControlador.listar();
                return s != null ? s : List.of();
            }

            @Override
            protected void done() {
                try {
                    List<Salas> salas = get();
                    DialogoAnexarMesaLibre dlg = new DialogoAnexarMesaLibre(
                            Sistema.this, idPedidoPrinc, idSalaPrinc, nombreSalaPrinc, numMesaPrinc, salas,
                            idSala -> {
                                Map<Integer, Modelo.PedidosRepositorio.InfoMesaResumen> det =
                                        pedidosControlador.consultarDetalleMesasPendientes(idSala);
                                Map<Integer, Integer> ocup = new java.util.HashMap<>();
                                if (det != null) {
                                    det.forEach((m, info) -> ocup.put(m, info != null ? info.idPedido() : 1));
                                }
                                Map<Integer, com.restaurante.shared.dto.MesaUnidaDto> un =
                                        pedidosControlador.consultarMesasUnidasEnSala(idSala);
                                if (un != null) {
                                    un.forEach((m, v) -> ocup.putIfAbsent(m, v.idPedidoPrincipal()));
                                }
                                java.util.Set<Integer> limp = pedidosControlador.consultarMesasPorLimpiarEnSala(idSala);
                                if (limp != null) {
                                    limp.forEach(m -> ocup.putIfAbsent(m, -1));
                                }
                                return ocup;
                            },
                            (idSalaSec, numMesaSec, motivo) -> pedidosControlador.anexarMesaLibre(
                                    idPedidoPrinc, idSalaSec, numMesaSec, motivo, actor)
                    );
                    dlg.setVisible(true);
                    var res = dlg.getResultado();
                    if (res != null) {
                        mostrarAvisoEnBanda("Mesa " + res.codigoSecundaria()
                                + " anexada físicamente a la cuenta #" + res.idPedidoPrincipal() + ".");
                        panelMesas(idSalaPrinc, nombreSalaPrinc, cantMesasOrig, esBarraOrig);
                    }
                } catch (Exception ex) {
                    Throwable causa = ex.getCause() != null ? ex.getCause() : ex;
                    JOptionPane.showMessageDialog(Sistema.this,
                            "No se pudo anexar la mesa libre:\n"
                                    + (causa.getMessage() != null ? causa.getMessage() : "Error inesperado"),
                            "Anexar mesa libre", JOptionPane.WARNING_MESSAGE);
                }
            }
        }.execute();
    }

    private void abrirUnionMesasDesdeMapa(int idPedidoOrig, int idSalaOrig, String nombreSalaOrig,
            int numMesaOrig, int cantMesasOrig, boolean esBarraOrig) {
        if (idPedidoOrig <= 0 || !politicaAcceso.permite(PoliticaAcceso.Accion.OPERAR_MESAS)) {
            return;
        }
        record DatosUnionMapa(int versionOrigen, List<Salas> salas) {}
        String actor = getNombreUsuarioActual();
        new javax.swing.SwingWorker<DatosUnionMapa, Void>() {
            @Override
            protected DatosUnionMapa doInBackground() {
                Pedidos ped = pedidosControlador.verPedido(idPedidoOrig);
                int version = ped != null && ped.getVersionPrecio() > 0 ? ped.getVersionPrecio() : 1;
                List<Salas> salas = salasControlador.listar();
                return new DatosUnionMapa(version, salas != null ? salas : List.of());
            }

            @Override
            protected void done() {
                try {
                    DatosUnionMapa datos = get();
                    DialogoUnirMesas dlg = new DialogoUnirMesas(
                            Sistema.this,
                            idPedidoOrig,
                            idSalaOrig,
                            nombreSalaOrig,
                            numMesaOrig,
                            true,
                            datos.salas(),
                            idSala -> pedidosControlador.consultarDetalleMesasPendientes(idSala),
                            (idPedidoDest, motivo, mantenerOcupada) -> {
                                Pedidos pedDest = pedidosControlador.verPedido(idPedidoDest);
                                int versionDest = pedDest != null && pedDest.getVersionPrecio() > 0
                                        ? pedDest.getVersionPrecio() : 1;
                                return pedidosControlador.unirMesas(
                                        idPedidoOrig, idPedidoDest, datos.versionOrigen(), versionDest,
                                        motivo, mantenerOcupada, actor);
                            }
                    );
                    dlg.setVisible(true);
                    com.restaurante.shared.dto.ResultadoUnirMesasDto res = dlg.getResultado();
                    if (res != null) {
                        if (dlg.debeAvisarCocina()) {
                            Servicio.ServicioComandaCocina.imprimirAvisoFusionMesasAsync(res, actor, err ->
                                    javax.swing.SwingUtilities.invokeLater(() -> mostrarAvisoEnBanda(
                                            "Mesas unidas, pero no se pudo imprimir aviso a cocina: " + err)));
                        }
                        String extraFisica = res.mesaOrigenMantenidaOcupada()
                                ? " · Mesa " + res.numeroMesaOrigen() + " sigue unida hasta cobrar"
                                : "";
                        mostrarAvisoEnBanda("Cuenta #" + res.idPedidoOrigen() + " unida a "
                                + res.nombreSalaDestino() + " · Mesa " + res.numeroMesaDestino()
                                + " (Pedido #" + res.idPedidoDestino() + ")" + extraFisica);
                        panelMesas(idSalaOrig, nombreSalaOrig, cantMesasOrig, esBarraOrig);
                    }
                } catch (Exception ex) {
                    Throwable causa = ex.getCause() != null ? ex.getCause() : ex;
                    JOptionPane.showMessageDialog(Sistema.this,
                            "No se pudo preparar la unión de mesas:\n"
                                    + (causa.getMessage() != null ? causa.getMessage() : "Error inesperado"),
                            "Unir mesas", JOptionPane.WARNING_MESSAGE);
                }
            }
        }.execute();
    }

    private void desvincularMesaDesdeMapa(com.restaurante.shared.dto.MesaUnidaDto vinculo, String codigoMesa,
            int idSalaOrig, String nombreSalaOrig, int cantMesasOrig, boolean esBarraOrig) {
        String actor = getNombreUsuarioActual();
        new javax.swing.SwingWorker<com.restaurante.shared.dto.ResultadoDesvincularMesaDto, Void>() {
            @Override
            protected com.restaurante.shared.dto.ResultadoDesvincularMesaDto doInBackground() {
                return pedidosControlador.desvincularMesaUnida(
                        vinculo.idSalaSecundaria(), vinculo.numMesaSecundaria(), actor);
            }

            @Override
            protected void done() {
                try {
                    get();
                    mostrarAvisoEnBanda("Mesa " + codigoMesa + " desvinculada y liberada.");
                    panelMesas(idSalaOrig, nombreSalaOrig, cantMesasOrig, esBarraOrig);
                } catch (Exception ex) {
                    Throwable causa = ex.getCause() != null ? ex.getCause() : ex;
                    JOptionPane.showMessageDialog(Sistema.this,
                            "No se pudo desvincular la mesa:\n"
                                    + (causa.getMessage() != null ? causa.getMessage() : "Error inesperado"),
                            "Desvincular mesa", JOptionPane.WARNING_MESSAGE);
                }
            }
        }.execute();
    }

    private void abrirTransferenciaItemsDesdeMapa(int idPedidoOrig, int idSalaOrig, String nombreSalaOrig,
            int numMesaOrig, int cantMesasOrig, boolean esBarraOrig) {
        if (idPedidoOrig <= 0 || !politicaAcceso.permite(PoliticaAcceso.Accion.OPERAR_MESAS)) {
            return;
        }
        record DatosTrfMapa(int versionOrigen, List<DetallePedido> detalles, List<Salas> salas) {}
        String actor = getNombreUsuarioActual();
        new javax.swing.SwingWorker<DatosTrfMapa, Void>() {
            @Override
            protected DatosTrfMapa doInBackground() {
                Pedidos ped = pedidosControlador.verPedido(idPedidoOrig);
                int version = ped != null && ped.getVersionPrecio() > 0 ? ped.getVersionPrecio() : 1;
                List<DetallePedido> dets = pedidosControlador.verPedidoDetalle(idPedidoOrig);
                List<Salas> salas = salasControlador.listar();
                return new DatosTrfMapa(version, dets != null ? dets : List.of(), salas != null ? salas : List.of());
            }

            @Override
            protected void done() {
                try {
                    DatosTrfMapa datos = get();
                    DialogoTransferirItems dlg = new DialogoTransferirItems(
                            Sistema.this,
                            idPedidoOrig,
                            idSalaOrig,
                            nombreSalaOrig,
                            numMesaOrig,
                            datos.detalles(),
                            true,
                            datos.salas(),
                            idSala -> pedidosControlador.consultarDetalleMesasPendientes(idSala),
                            (idPedidoDest, items, motivo) -> {
                                Pedidos pedDest = pedidosControlador.verPedido(idPedidoDest);
                                int versionDest = pedDest != null && pedDest.getVersionPrecio() > 0
                                        ? pedDest.getVersionPrecio() : 1;
                                return pedidosControlador.transferirItems(
                                        idPedidoOrig, idPedidoDest, datos.versionOrigen(), versionDest, items, motivo, actor);
                            }
                    );
                    dlg.setVisible(true);
                    com.restaurante.shared.dto.ResultadoTransferirItemsDto res = dlg.getResultado();
                    if (res != null) {
                        if (dlg.debeAvisarCocina()) {
                            Servicio.ServicioComandaCocina.imprimirAvisoTransferenciaItemsAsync(res, actor, err ->
                                    javax.swing.SwingUtilities.invokeLater(() -> mostrarAvisoEnBanda(
                                            "Ítems transferidos, pero no se pudo imprimir aviso a cocina: " + err)));
                        }
                        mostrarAvisoEnBanda("Ítems transferidos a " + res.nombreSalaDestino()
                                + " · Mesa " + res.numeroMesaDestino());
                        panelMesas(idSalaOrig, nombreSalaOrig, cantMesasOrig, esBarraOrig);
                    }
                } catch (Exception ex) {
                    Throwable causa = ex.getCause() != null ? ex.getCause() : ex;
                    JOptionPane.showMessageDialog(Sistema.this,
                            "No se pudo preparar la transferencia de ítems:\n"
                                    + (causa.getMessage() != null ? causa.getMessage() : "Error inesperado"),
                            "Transferir ítems", JOptionPane.WARNING_MESSAGE);
                }
            }
        }.execute();
    }

    private void abrirDivisionCuentaDesdeMapa(int idPedidoOrig, int idSalaOrig, String nombreSalaOrig,
            int numMesaOrig, int cantMesasOrig, boolean esBarraOrig) {
        if (idPedidoOrig <= 0 || !politicaAcceso.permite(PoliticaAcceso.Accion.OPERAR_MESAS)) {
            return;
        }
        record DatosDivMapa(int versionOrigen, List<DetallePedido> detalles, List<Salas> salas) {}
        String actor = getNombreUsuarioActual();
        new javax.swing.SwingWorker<DatosDivMapa, Void>() {
            @Override
            protected DatosDivMapa doInBackground() {
                Pedidos ped = pedidosControlador.verPedido(idPedidoOrig);
                int version = ped != null && ped.getVersionPrecio() > 0 ? ped.getVersionPrecio() : 1;
                List<DetallePedido> dets = pedidosControlador.verPedidoDetalle(idPedidoOrig);
                List<Salas> salas = salasControlador.listar();
                return new DatosDivMapa(version, dets != null ? dets : List.of(), salas != null ? salas : List.of());
            }

            @Override
            protected void done() {
                try {
                    DatosDivMapa datos = get();
                    DialogoDividirCuenta dlg = new DialogoDividirCuenta(
                            Sistema.this,
                            idPedidoOrig,
                            idSalaOrig,
                            nombreSalaOrig,
                            numMesaOrig,
                            datos.detalles(),
                            datos.salas(),
                            idSala -> {
                                Map<Integer, Modelo.PedidosRepositorio.InfoMesaResumen> det =
                                        pedidosControlador.consultarDetalleMesasPendientes(idSala);
                                Map<Integer, Integer> ocup = new java.util.HashMap<>();
                                if (det != null) {
                                    det.forEach((m, info) -> ocup.put(m, info != null ? info.idPedido() : 1));
                                }
                                Map<Integer, com.restaurante.shared.dto.MesaUnidaDto> un =
                                        pedidosControlador.consultarMesasUnidasEnSala(idSala);
                                if (un != null) {
                                    un.forEach((m, v) -> ocup.putIfAbsent(m, v.idPedidoPrincipal()));
                                }
                                java.util.Set<Integer> limp = pedidosControlador.consultarMesasPorLimpiarEnSala(idSala);
                                if (limp != null) {
                                    limp.forEach(m -> ocup.putIfAbsent(m, -1));
                                }
                                return ocup;
                            },
                            (items, idSalaDest, numMesaDest, motivo) -> pedidosControlador.dividirCuenta(
                                    idPedidoOrig, datos.versionOrigen(), items, idSalaDest, numMesaDest, motivo, actor)
                    );
                    dlg.setVisible(true);
                    com.restaurante.shared.dto.ResultadoDividirCuentaDto res = dlg.getResultado();
                    if (res != null) {
                        mostrarAvisoEnBanda("Cuenta dividida → Pedido #" + res.idPedidoNuevo()
                                + " ($" + res.totalNuevoUsd().toPlainString() + ")");
                        panelMesas(idSalaOrig, nombreSalaOrig, cantMesasOrig, esBarraOrig);
                        if (dlg.debeAbrirCobroInmediato() && politicaAcceso.permite(PoliticaAcceso.Accion.COBRAR_PEDIDOS)) {
                            cargarPedidoEnPantalla(res.idPedidoNuevo(), true);
                        }
                    }
                } catch (Exception ex) {
                    Throwable causa = ex.getCause() != null ? ex.getCause() : ex;
                    JOptionPane.showMessageDialog(Sistema.this,
                            "No se pudo preparar la división de cuenta:\n"
                                    + (causa.getMessage() != null ? causa.getMessage() : "Error inesperado"),
                            "Dividir cuenta", JOptionPane.WARNING_MESSAGE);
                }
            }
        }.execute();
    }

    /** Abre la pantalla de cobro/detalle sobre un pedido pendiente (usado tras dividir cuenta). */
    void abrirPedidoParaCobro(int idPedido) {
        if (idPedido > 0) {
            cargarPedidoEnPantalla(idPedido, true);
        }
    }

    private void abrirReasignacionMesoneroDesdeMapa(int idPedido, int idSalaOrig, String nombreSalaOrig,
            int numMesaOrig, int cantMesasOrig, boolean esBarraOrig) {
        if (idPedido <= 0 || !politicaAcceso.permite(PoliticaAcceso.Accion.OPERAR_MESAS)) {
            return;
        }
        record DatosReasigMapa(int version, Integer idMesActual, String nomMesActual, List<Modelo.Mesonero> activos) {}
        String actor = getNombreUsuarioActual();
        new javax.swing.SwingWorker<DatosReasigMapa, Void>() {
            @Override
            protected DatosReasigMapa doInBackground() {
                Pedidos ped = pedidosControlador.verPedido(idPedido);
                int version = ped != null && ped.getVersionPrecio() > 0 ? ped.getVersionPrecio() : 1;
                Integer idMes = ped != null ? ped.getIdMesonero() : null;
                String nomMes = ped != null ? ped.getMesoneroNombre() : null;
                List<Modelo.Mesonero> activos = listarMesonerosActivos();
                return new DatosReasigMapa(version, idMes, nomMes, activos != null ? activos : List.of());
            }

            @Override
            protected void done() {
                try {
                    DatosReasigMapa datos = get();
                    DialogoReasignarMesonero dlg = new DialogoReasignarMesonero(
                            Sistema.this,
                            idPedido,
                            nombreSalaOrig,
                            numMesaOrig,
                            datos.idMesActual(),
                            datos.nomMesActual(),
                            datos.activos(),
                            (idMesDest, motivo) -> pedidosControlador.reasignarMesonero(
                                    idPedido, idMesDest, datos.version(), motivo, actor)
                    );
                    dlg.setVisible(true);
                    com.restaurante.shared.dto.ResultadoReasignarMesoneroDto res = dlg.getResultado();
                    if (res != null) {
                        mostrarAvisoEnBanda("Mesonero reasignado en " + res.nombreSala()
                                + " · Mesa " + res.numeroMesa() + " → " + res.nombreMesoneroNuevo());
                        panelMesas(idSalaOrig, nombreSalaOrig, cantMesasOrig, esBarraOrig);
                    }
                } catch (Exception ex) {
                    Throwable causa = ex.getCause() != null ? ex.getCause() : ex;
                    JOptionPane.showMessageDialog(Sistema.this,
                            "No se pudo preparar la reasignación de mesonero:\n"
                                    + (causa.getMessage() != null ? causa.getMessage() : "Error inesperado"),
                            "Reasignar mesonero", JOptionPane.WARNING_MESSAGE);
                }
            }
        }.execute();
    }

    private void mostrarErrorConsultaMesas(Throwable error) {
        if (lblTituloSalaMesas != null && idSalaActualMesas > 0) {
            lblTituloSalaMesas.setText("Error cargando mesas de: " + (nombreSalaActualMesas != null ? nombreSalaActualMesas : ("SALA " + idSalaActualMesas)));
        }
        String mensaje = error instanceof ErrorAplicacionException
                ? error.getMessage()
                : "No se pudo consultar el estado de las mesas. El detalle quedó registrado.";
        JOptionPane.showMessageDialog(this, mensaje, "Error al cargar mesas", JOptionPane.ERROR_MESSAGE);
    }

    private void refrescarBarraSalasMesas() {
        if (panelTabsSalasDirecto == null) return;
        panelTabsSalasDirecto.removeAll();
        if (salasCache != null && !salasCache.isEmpty()) {
            for (Salas sala : salasCache) {
                if (sala == null) continue;
                String prefijo = salaIdAPrefijo.getOrDefault(sala.getId(),
                        ServicioMesa.sugerirPrefijoBase(sala.getNombre(), sala.esBarra()));
                boolean esSeleccionada = (sala.getId() == idSalaActualMesas);
                JButton btn = new JButton(sala.getNombre() + " (" + prefijo + ")");
                btn.setToolTipText("Ver mesas de " + sala.getNombre());
                btn.setFont(new java.awt.Font("Segoe UI", esSeleccionada ? java.awt.Font.BOLD : java.awt.Font.PLAIN, 12));
                btn.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
                btn.setFocusable(false);
                if (esSeleccionada) {
                    btn.setBackground(new java.awt.Color(0, 102, 102));
                    btn.setForeground(java.awt.Color.WHITE);
                } else {
                    btn.setBackground(new java.awt.Color(235, 240, 245));
                    btn.setForeground(new java.awt.Color(40, 40, 40));
                }
                btn.addActionListener(e -> {
                    panelMesas(sala.getId(), sala.getNombre(), sala.getMesas());
                });
                panelTabsSalasDirecto.add(btn);
            }
        }
        panelTabsSalasDirecto.revalidate();
        panelTabsSalasDirecto.repaint();
    }

    private void initCabeceraMesaDirecta() {
        panelCabeceraMesaDirecta = new javax.swing.JPanel(new WrapLayout(java.awt.FlowLayout.RIGHT, 8, 2));
        panelCabeceraMesaDirecta.setOpaque(false);

        btnSelectorMesaCabecera = new javax.swing.JButton("📍 Mesa: -- ▾");
        btnSelectorMesaCabecera.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        btnSelectorMesaCabecera.setForeground(new java.awt.Color(0, 102, 102));
        btnSelectorMesaCabecera.setBackground(new java.awt.Color(255, 255, 255));
        btnSelectorMesaCabecera.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        btnSelectorMesaCabecera.setFocusable(false);
        btnSelectorMesaCabecera.setToolTipText("Clic para elegir o cambiar de mesa rápidamente");
        btnSelectorMesaCabecera.addActionListener(e -> mostrarMenuSeleccionMesaDirecta(btnSelectorMesaCabecera));
        // Huérfano hasta aplicarEncabezados: registrar aquí para el reajuste por escala (P1)
        AjusteTextoUi.ajustarBotonAlTexto(btnSelectorMesaCabecera, ANCHO_BOTON_ESTANDAR, ALTO_BOTON_ESTANDAR);

        javax.swing.JLabel lblIr = new javax.swing.JLabel("Mesa rápida:");
        lblIr.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 11));
        lblIr.setForeground(new java.awt.Color(80, 80, 80));

        txtCodigoMesaDirecto = new javax.swing.JTextField(4);
        txtCodigoMesaDirecto.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        txtCodigoMesaDirecto.setHorizontalAlignment(javax.swing.JTextField.CENTER);
        txtCodigoMesaDirecto.setToolTipText("Escribe el código (ej: P1, T2) y pulsa Enter");
        txtCodigoMesaDirecto.addActionListener(e -> procesarDigitacionMesaDirecta(txtCodigoMesaDirecto.getText()));

        panelCabeceraMesaDirecta.add(lblIr);
        panelCabeceraMesaDirecta.add(txtCodigoMesaDirecto);
        panelCabeceraMesaDirecta.add(btnSelectorMesaCabecera);
    }

    private void initPanelAtencionSplit() {
        panelSplitScreen = new PanelAtencionMesasSplit(this, salasControlador, platosControlador, pedidosControlador, politicaAcceso);
        // El encabezado real se aplica en aplicarEncabezados(); aquí solo se registra la pestaña.
        jTabbedPane1.addTab("Atención Directa (Split)", panelSplitScreen);
    }

    private void initConmutadorModosAtencion() {
        int idxInicial = switch (modoAtencionActual != null ? modoAtencionActual : "OPCION_B") {
            case "OPCION_B" -> 0;
            case "OPCION_A" -> 1;
            case "OPCION_C" -> 2;
            case "CLASICO" -> 3;
            default -> 0;
        };

        cbModoAtencion = new javax.swing.JComboBox<>(NOMBRES_MODOS_ATENCION);
        cbModoAtencion.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 11));
        cbModoAtencion.setBackground(java.awt.Color.WHITE);
        cbModoAtencion.setFocusable(false);
        cbModoAtencion.setToolTipText("Selecciona el modo de atención directa para mesas");
        cbModoAtencion.setSelectedIndex(idxInicial);

        cbModoAtencionGlobal = new javax.swing.JComboBox<>(NOMBRES_MODOS_ATENCION);
        cbModoAtencionGlobal.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        cbModoAtencionGlobal.setBackground(java.awt.Color.WHITE);
        cbModoAtencionGlobal.setFocusable(false);
        cbModoAtencionGlobal.setToolTipText("Modo de atención activo para mesas");
        cbModoAtencionGlobal.setSelectedIndex(idxInicial);

        cbModoAtencion.addActionListener(e -> {
            if (cambiandoModoProgramaticamente) return;
            cambiarModoAtencion(cbModoAtencion.getSelectedIndex());
        });

        cbModoAtencionGlobal.addActionListener(e -> {
            if (cambiandoModoProgramaticamente) return;
            cambiarModoAtencion(cbModoAtencionGlobal.getSelectedIndex());
        });

        panelConmutadorModoGlobal = new javax.swing.JPanel(new java.awt.BorderLayout(4, 2));
        panelConmutadorModoGlobal.setOpaque(true);
        panelConmutadorModoGlobal.setBackground(new java.awt.Color(245, 247, 250));
        panelConmutadorModoGlobal.setBorder(javax.swing.BorderFactory.createCompoundBorder(
                javax.swing.BorderFactory.createLineBorder(new java.awt.Color(200, 205, 215), 1),
                javax.swing.BorderFactory.createEmptyBorder(6, 10, 6, 10)
        ));
        javax.swing.JLabel lblTituloModoG = new javax.swing.JLabel("Modo de Atención:");
        lblTituloModoG.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 11));
        lblTituloModoG.setForeground(new java.awt.Color(0, 102, 102));
        panelConmutadorModoGlobal.add(lblTituloModoG, java.awt.BorderLayout.NORTH);
        panelConmutadorModoGlobal.add(cbModoAtencionGlobal, java.awt.BorderLayout.CENTER);
        getContentPane().add(panelConmutadorModoGlobal, new org.netbeans.lib.awtextra.AbsoluteConstraints(520, 15, 275, 65));
    }

    void cambiarModoAtencion(int nuevoIndice) {
        if (cambiandoModoProgramaticamente) return;
        if (!autorizar(PoliticaAcceso.Accion.EDITAR_CONFIGURACION)) {
            sincronizarCombosModo(modoAtencionActual);
            return;
        }
        final String modoPrevio = modoAtencionActual;
        cambiandoModoProgramaticamente = true;
        try {
            switch (nuevoIndice) {
                case 0 -> modoAtencionActual = "OPCION_B";
                case 1 -> modoAtencionActual = "OPCION_A";
                case 2 -> modoAtencionActual = "OPCION_C";
                case 3 -> modoAtencionActual = "CLASICO";
                default -> modoAtencionActual = "OPCION_B";
            }
            if (cbModoAtencion != null && cbModoAtencion.getSelectedIndex() != nuevoIndice) {
                cbModoAtencion.setSelectedIndex(nuevoIndice);
            }
            if (cbModoAtencionGlobal != null && cbModoAtencionGlobal.getSelectedIndex() != nuevoIndice) {
                cbModoAtencionGlobal.setSelectedIndex(nuevoIndice);
            }
            guardarModoAtencionPersistente(modoAtencionActual, modoPrevio);
        } finally {
            cambiandoModoProgramaticamente = false;
        }
        abrirAtencionDirectaSegunModo();
    }

    private void guardarModoAtencionPersistente(String modo, String modoPrevio) {
        if (conf != null) {
            conf.setModoAtencion(modo);
        }
        Servicio.ConcurrenciaServicio.ejecutarAsync(
                () -> {
                    if (adaptadorConfigHttp != null) {
                        adaptadorConfigHttp.guardar(Modelo.ConfigClaves.MODO_ATENCION, modo);
                        return true;
                    }
                    return lgDao.actualizarModoAtencion(modo);
                },
                exito -> {
                    if (Boolean.FALSE.equals(exito)) {
                        revertirModoAtencionEnEdt(modoPrevio, "No se pudo guardar el modo de atención.");
                        return;
                    }
                    java.util.logging.Logger.getLogger(Sistema.class.getName())
                            .log(java.util.logging.Level.FINE, "Modo de atención persistido en configuración: {0}", modo);
                },
                ex -> revertirModoAtencionEnEdt(modoPrevio, "No se pudo guardar el modo de atención: " + mensajeError(ex))
        );
    }

    private void revertirModoAtencionEnEdt(String modoPrevio, String mensajeAviso) {
        String restaurado = (modoPrevio != null && !modoPrevio.isBlank()) ? modoPrevio : "OPCION_B";
        this.modoAtencionActual = restaurado;
        if (conf != null) {
            conf.setModoAtencion(restaurado);
        }
        sincronizarCombosModo(restaurado);
        mostrarAvisoEnBanda("⚠ " + mensajeAviso);
    }

    /** Lee la preferencia de auto-limpiar filtro y la aplica a ambos checkboxes. */
    private void cargarPreferenciaFiltroRapido() {
        Servicio.ConcurrenciaServicio.ejecutarAsync(
                () -> {
                    if (adaptadorConfigHttp != null) {
                        return java.util.prefs.Preferences.userNodeForPackage(Sistema.class)
                                .get(Modelo.ConfigClaves.FILTRO_RAPIDO_PLATOS, "1");
                    }
                    try {
                        return obtenerRepositorioConfiguracion()
                                .obtener(Modelo.ConfigClaves.FILTRO_RAPIDO_PLATOS, "1");
                    } catch (Exception ex) {
                        return "1";
                    }
                },
                valor -> {
                    boolean sel = !"0".equals(valor);
                    actualizandoFiltroProgramaticamente = true;
                    try {
                        if (chkFiltroRapido != null) {
                            chkFiltroRapido.setSelected(sel);
                        }
                        if (chkFiltroRapidoAdminPlatos != null) {
                            chkFiltroRapidoAdminPlatos.setSelected(sel);
                        }
                        if (panelSplitScreen != null) {
                            panelSplitScreen.setFiltroRapido(sel);
                        }
                    } finally {
                        actualizandoFiltroProgramaticamente = false;
                    }
                },
                ex -> {
                });
    }

    void guardarPreferenciaFiltroRapido(boolean sel) {
        if (actualizandoFiltroProgramaticamente) {
            return;
        }
        if (!autorizar(PoliticaAcceso.Accion.CONSULTAR_PLATOS)) {
            aplicarFiltroRapidoSinDispararEventos(!sel);
            return;
        }
        aplicarFiltroRapidoSinDispararEventos(sel);
        final String valor = sel ? "1" : "0";
        Servicio.ConcurrenciaServicio.ejecutarAsync(
                () -> {
                    if (adaptadorConfigHttp != null) {
                        java.util.prefs.Preferences.userNodeForPackage(Sistema.class)
                                .put(Modelo.ConfigClaves.FILTRO_RAPIDO_PLATOS, valor);
                        return null;
                    }
                    obtenerRepositorioConfiguracion().guardar(Modelo.ConfigClaves.FILTRO_RAPIDO_PLATOS, valor);
                    return null;
                },
                exito -> {
                },
                ex -> {
                    aplicarFiltroRapidoSinDispararEventos(!sel);
                    java.util.logging.Logger.getLogger(Sistema.class.getName())
                            .log(java.util.logging.Level.WARNING, "Aviso al persistir filtro rápido: " + ex.getMessage());
                });
    }

    private void aplicarFiltroRapidoSinDispararEventos(boolean sel) {
        actualizandoFiltroProgramaticamente = true;
        try {
            if (chkFiltroRapido != null && chkFiltroRapido.isSelected() != sel) {
                chkFiltroRapido.setSelected(sel);
            }
            if (chkFiltroRapidoAdminPlatos != null && chkFiltroRapidoAdminPlatos.isSelected() != sel) {
                chkFiltroRapidoAdminPlatos.setSelected(sel);
            }
            if (panelSplitScreen != null) {
                panelSplitScreen.setFiltroRapido(sel);
            }
        } finally {
            actualizandoFiltroProgramaticamente = false;
        }
    }

    private void sincronizarCombosModo(String modo) {
        if (cambiandoModoProgramaticamente) return;
        cambiandoModoProgramaticamente = true;
        try {
            modoAtencionActual = modo;
            int idx = switch (modo) {
                case "OPCION_B" -> 0;
                case "OPCION_A" -> 1;
                case "OPCION_C" -> 2;
                case "CLASICO" -> 3;
                default -> 0;
            };
            if (cbModoAtencion != null && cbModoAtencion.getSelectedIndex() != idx) {
                cbModoAtencion.setSelectedIndex(idx);
            }
            if (cbModoAtencionGlobal != null && cbModoAtencionGlobal.getSelectedIndex() != idx) {
                cbModoAtencionGlobal.setSelectedIndex(idx);
            }
        } finally {
            cambiandoModoProgramaticamente = false;
        }
    }

    private void asegurarSalasCargadas() {
        asegurarSalasCargadas(null);
    }

    private void asegurarSalasCargadas(Runnable alCompletar) {
        if (salasCache != null && !salasCache.isEmpty()) {
            if (alCompletar != null) {
                alCompletar.run();
            }
            return;
        }
        final long version = ++versionCargaSalasDirecta;
        Servicio.ConcurrenciaServicio.ejecutarAsync(
                () -> salasControlador.listar(),
                cargadas -> {
                    if (version != versionCargaSalasDirecta) {
                        return;
                    }
                    if (cargadas != null && !cargadas.isEmpty()) {
                        mostrarSalasEnPanel(cargadas);
                    }
                    if (alCompletar != null) {
                        alCompletar.run();
                    }
                },
                this::mostrarErrorCargaSalas);
    }

    private void abrirAtencionDirectaSegunModo() {
        switch (modoAtencionActual) {
            case "OPCION_A" -> abrirModoA();
            case "OPCION_C" -> abrirModoC();
            case "CLASICO" -> abrirModoClasico();
            case "OPCION_B" -> abrirModoB();
            default -> abrirModoB();
        }
    }

    private void abrirModoB() {
        Runnable mostrarVistaModoB = () -> {
            if (idSalaActualMesas <= 0 && !salasCache.isEmpty()) {
                Salas primera = salasCache.get(0);
                panelMesas(primera.getId(), primera.getNombre(), primera.getMesas(), primera.esBarra());
            } else if (idSalaActualMesas > 0) {
                refrescarPanelMesasActual();
            } else {
                panelSalas();
            }
            int idx = jTabbedPane1.indexOfTab("Mesas");
            if (idx != -1) {
                jTabbedPane1.setSelectedIndex(idx);
            }
            mostrarAvisoEnBanda("Modo B activo: Mapa con pestañas de sala");
        };
        asegurarSalasCargadas(mostrarVistaModoB);
    }

    private void abrirModoA() {
        Runnable cuandoListas = () -> {
            if (tblTemPlatos != null) {
                ListarPlatos(tblTemPlatos, "");
            }
            cargarComboMesoneros();
            int idx = 3;
            if (jTabbedPane1.getTabCount() > 3) {
                jTabbedPane1.setSelectedIndex(idx);
            }
            if (txtCodigoMesaDirecto != null) {
                txtCodigoMesaDirecto.requestFocusInWindow();
                txtCodigoMesaDirecto.selectAll();
            }
            mostrarAvisoEnBanda("Modo A activo: Digita código de mesa (ej: P1, T2) o usa el selector");
        };
        if (salasCache != null && !salasCache.isEmpty() && !prefijoASalaId.isEmpty()) {
            cuandoListas.run();
        } else {
            asegurarSalasCargadas(cuandoListas);
        }
    }

    private void abrirModoC() {
        Runnable mostrarVistaModoC = () -> {
            if (salaIdAPrefijo.isEmpty() && !salasCache.isEmpty()) {
                salaIdAPrefijo.putAll(ServicioMesa.generarPrefijosSalas(salasCache));
                prefijoASalaId.putAll(ServicioMesa.invertirPrefijos(salaIdAPrefijo));
            }
            int idx = jTabbedPane1.indexOfTab("Atención Directa (Split)");
            if (idx != -1) {
                jTabbedPane1.setSelectedIndex(idx);
                if (panelSplitScreen != null && !salasCache.isEmpty()) {
                    panelSplitScreen.actualizarSalas(salasCache, salaIdAPrefijo);
                }
            }
            mostrarAvisoEnBanda("Modo C activo: Pantalla dividida (Split-Screen)");
        };
        asegurarSalasCargadas(mostrarVistaModoC);
    }

    private void abrirModoClasico() {
        panelSalas();
        int idx = jTabbedPane1.indexOfTab("Panel");
        if (idx != -1) {
            jTabbedPane1.setSelectedIndex(idx);
        }
        mostrarAvisoEnBanda("Modo Clásico activo: Selecciona una sala");
    }

    private void actualizarCabeceraMesaDirecta(int idSala, String nombreSala, int numMesa, String codigoMesa) {
        if (btnSelectorMesaCabecera == null) return;
        if (codigoMesa == null || codigoMesa.isBlank() || codigoMesa.equals("--")) {
            if (idSala > 0 && numMesa > 0) {
                String pref = salaIdAPrefijo.getOrDefault(idSala, ServicioMesa.sugerirPrefijoBase(nombreSala, false));
                codigoMesa = ServicioMesa.formatearCodigo(pref, numMesa);
            } else if ("RÁPIDO".equalsIgnoreCase(codigoMesa)) {
                codigoMesa = "RÁPIDO";
            } else {
                codigoMesa = "--";
            }
        }
        btnSelectorMesaCabecera.setText("📍 Mesa: " + codigoMesa + " ▾");
        AjusteTextoUi.ajustarBotonAlTexto(btnSelectorMesaCabecera, ANCHO_BOTON_ESTANDAR, ALTO_BOTON_ESTANDAR);
        if (txtCodigoMesaDirecto != null) {
            txtCodigoMesaDirecto.setText(codigoMesa.equals("--") ? "" : codigoMesa);
        }
    }

    private void procesarDigitacionMesaDirecta(String texto) {
        if (texto == null || texto.trim().isEmpty()) {
            return;
        }
        asegurarSalasCargadas();
        if (prefijoASalaId.isEmpty() && !salasCache.isEmpty()) {
            salaIdAPrefijo.clear();
            salaIdAPrefijo.putAll(ServicioMesa.generarPrefijosSalas(salasCache));
            prefijoASalaId.clear();
            prefijoASalaId.putAll(ServicioMesa.invertirPrefijos(salaIdAPrefijo));
        }
        java.util.Optional<ServicioMesa.MesaIdentificada> opt = ServicioMesa.parsearCodigoMesa(texto, prefijoASalaId);
        if (opt.isEmpty()) {
            mostrarAvisoEnBanda("Código de mesa no encontrado o formato incorrecto (ej: P1, T2): " + texto);
            return;
        }
        ServicioMesa.MesaIdentificada mesa = opt.get();
        Salas salaEncontrada = salasCache.stream()
                .filter(s -> s.getId() == mesa.idSala())
                .findFirst().orElse(null);
        if (salaEncontrada == null) {
            mostrarAvisoEnBanda("Sala con ID " + mesa.idSala() + " no encontrada.");
            return;
        }
        if (mesa.numMesa() > salaEncontrada.getMesas()) {
            mostrarAvisoEnBanda("La sala " + salaEncontrada.getNombre() + " solo tiene " + salaEncontrada.getMesas() + " mesas.");
            return;
        }
        final long miBusqueda = ++versionBusquedaMesaDirecta;
        Servicio.ConcurrenciaServicio.ejecutarAsync(
                () -> pedidosControlador.buscarPedidoPendiente(mesa.numMesa(), mesa.idSala()),
                idPedido -> {
                    if (miBusqueda == versionBusquedaMesaDirecta) {
                        asignarMesaDirecta(mesa.idSala(), salaEncontrada.getNombre(), mesa.numMesa(), mesa.codigoFormateado(), idPedido);
                    }
                },
                ex -> mostrarAvisoEnBanda("Error verificando mesa " + mesa.codigoFormateado() + ": " + mensajeError(ex))
        );
    }

    private void asignarMesaDirecta(int idSala, String nombreSala, int numMesa, String codigoMesa, int idPedidoExistente) {
        idSalaActualMesas = idSala;
        nombreSalaActualMesas = nombreSala;
        if (idPedidoExistente > 0) {
            if (!politicaAcceso.permite(PoliticaAcceso.Accion.CONSULTAR_PEDIDOS_PENDIENTES)) {
                JOptionPane.showMessageDialog(this,
                        "Este espacio tiene un pedido pendiente (#" + idPedidoExistente + ").",
                        "Pedido pendiente", JOptionPane.WARNING_MESSAGE);
                return;
            }
            cargarPedidoEnPantalla(idPedidoExistente, true);
            actualizarCabeceraMesaDirecta(idSala, nombreSala, numMesa, codigoMesa);
        } else {
            LimpiarTableMenu();
            txtComentario.setText("");
            txtBuscarPlato.setText("");
            ListarPlatos(tblTemPlatos, "");
            txtTempIdSala.setText(String.valueOf(idSala));
            txtTempNumMesa.setText(String.valueOf(numMesa));
            cargarComboMesoneros();
            actualizarCabeceraMesaDirecta(idSala, nombreSala, numMesa, codigoMesa);
            jPanel23.setBorder(javax.swing.BorderFactory.createTitledBorder(
                    javax.swing.BorderFactory.createLineBorder(new java.awt.Color(0, 102, 102)),
                    "PEDIDO - " + (nombreSala != null ? nombreSala : ("SALA " + idSala)) + " | " + codigoMesa + " (MESA " + numMesa + ")",
                    javax.swing.border.TitledBorder.DEFAULT_JUSTIFICATION,
                    javax.swing.border.TitledBorder.DEFAULT_POSITION,
                    new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 14),
                    new java.awt.Color(0, 102, 102)));
            jTabbedPane1.setSelectedIndex(3);
            txtBuscarPlato.requestFocusInWindow();
            mostrarAvisoEnBanda("Mesa " + codigoMesa + " seleccionada");
        }
    }

    private void mostrarMenuSeleccionMesaDirecta(java.awt.Component invoker) {
        asegurarSalasCargadas();
        if (salasCache == null || salasCache.isEmpty()) {
            mostrarAvisoEnBanda("Cargando salas...");
            panelSalas();
            return;
        }
        final List<Salas> snapshotSalas = new ArrayList<>(salasCache);
        final long miBusqueda = ++versionBusquedaMesaDirecta;
        Servicio.ConcurrenciaServicio.ejecutarAsync(
                () -> {
                    Map<String, Integer> estados = new java.util.HashMap<>();
                    for (Salas sala : snapshotSalas) {
                        if (sala == null) continue;
                        for (int m = 1; m <= sala.getMesas(); m++) {
                            estados.put(sala.getId() + ":" + m, pedidosControlador.buscarPedidoPendiente(m, sala.getId()));
                        }
                    }
                    return estados;
                },
                estados -> {
                    if (miBusqueda != versionBusquedaMesaDirecta || (invoker != null && !invoker.isShowing())) {
                        return;
                    }
                    javax.swing.JPopupMenu popup = new javax.swing.JPopupMenu();
                    javax.swing.JLabel lblTitulo = new javax.swing.JLabel("  Seleccione Mesa Rápida:");
                    lblTitulo.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
                    lblTitulo.setForeground(new java.awt.Color(0, 102, 102));
                    popup.add(lblTitulo);
                    popup.addSeparator();

                    for (Salas sala : snapshotSalas) {
                        if (sala == null) continue;
                        String prefijo = salaIdAPrefijo.getOrDefault(sala.getId(),
                                ServicioMesa.sugerirPrefijoBase(sala.getNombre(), sala.esBarra()));
                        javax.swing.JMenu menuSala = new javax.swing.JMenu(sala.getNombre() + " (" + prefijo + ")");
                        menuSala.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 12));

                        int totalMesas = sala.getMesas();
                        for (int m = 1; m <= totalMesas; m++) {
                            final int numMesa = m;
                            String cod = ServicioMesa.formatearCodigo(prefijo, numMesa);
                            int verif = estados.getOrDefault(sala.getId() + ":" + numMesa, 0);
                            boolean ocupada = (verif > 0);
                            String estadoStr = ocupada ? " [Ocupada #" + verif + "]" : " [Libre]";
                            javax.swing.JMenuItem item = new javax.swing.JMenuItem(cod + (sala.esBarra() ? " (Puesto " : " (Mesa ") + numMesa + ")" + estadoStr);
                            item.setFont(new java.awt.Font("Segoe UI", ocupada ? java.awt.Font.BOLD : java.awt.Font.PLAIN, 11));
                            if (ocupada) {
                                item.setForeground(new java.awt.Color(180, 40, 40));
                            } else {
                                item.setForeground(new java.awt.Color(0, 120, 80));
                            }
                            item.addActionListener(e -> asignarMesaDirecta(sala.getId(), sala.getNombre(), numMesa, cod, verif));
                            menuSala.add(item);
                        }
                        popup.add(menuSala);
                    }
                    popup.show(invoker, 0, invoker.getHeight());
                },
                ex -> mostrarAvisoEnBanda("Error consultando mesas rápidas: " + mensajeError(ex))
        );
    }

    public BigDecimal getTasaActual() {
        if (conf != null && conf.getTasaDolar() != null && conf.getTasaDolar().compareTo(BigDecimal.ZERO) > 0) {
            return conf.getTasaDolar();
        }
        if (txtTasaConfig != null && !txtTasaConfig.getText().trim().isEmpty()) {
            try {
                BigDecimal t = new BigDecimal(txtTasaConfig.getText().trim());
                if (t.compareTo(BigDecimal.ZERO) > 0) {
                    return t;
                }
            } catch (Exception ignored) {}
        }
        return null;
    }

    public BigDecimal getIvaPorcentajeActual() {
        if (conf != null && conf.getIvaPorcentaje() != null && conf.getIvaPorcentaje().compareTo(BigDecimal.ZERO) >= 0) {
            return conf.getIvaPorcentaje();
        }
        if (txtIvaConfig != null && !txtIvaConfig.getText().trim().isEmpty()) {
            try {
                BigDecimal iva = new BigDecimal(txtIvaConfig.getText().trim());
                if (iva.compareTo(BigDecimal.ZERO) >= 0) {
                    return iva;
                }
            } catch (Exception ignored) {}
        }
        return null;
    }

    public String getNombreUsuarioActual() {
        if (LabelVendedor != null && !LabelVendedor.getText().isBlank()) {
            return LabelVendedor.getText().trim();
        }
        if (usuarioActual != null && usuarioActual.getNombre() != null && !usuarioActual.getNombre().isBlank()) {
            return usuarioActual.getNombre().trim();
        }
        return "Sistema";
    }

    private final Servicio.GestorBloqueoCobro gestorBloqueoCobro;

    public Servicio.GestorBloqueoCobro getGestorBloqueoCobro() {
        return gestorBloqueoCobro;
    }

    /** Destino de navegacion al cerrarse con exito el dialogo de cobro. */
    public enum DestinoTrasCobro { INICIO, PERMANECER }

    /**
     * Regla unica: solo un cobro exitoso navega, y solo si el origen no pidio permanecer
     * (p. ej. el Historial se queda en el Historial). Cancelar nunca navega.
     */
    static boolean debeVolverAInicio(boolean cobroExitoso, DestinoTrasCobro destino) {
        return cobroExitoso && destino == DestinoTrasCobro.INICIO;
    }

    /**
     * Vuelve a Inicio (pestaña Panel) tras un cobro exitoso: limpia la ficha de facturacion
     * y refresca las salas, porque los observadores de PEDIDOS no actualizan sus tarjetas.
     */
    void volverAInicioTrasCobro() {
        if (txtClienteNombreFac != null) txtClienteNombreFac.setText("");
        if (txtClienteDocFac != null) txtClienteDocFac.setText("");
        LimpiarTableMenu();
        int idx = jTabbedPane1.indexOfTab("Panel");
        if (idx != -1) jTabbedPane1.setSelectedIndex(idx);
        panelSalas();
    }

    public void abrirModalCobroPedido(int idPedido, Runnable alFinalizarExitoso) {
        abrirModalCobroPedido(idPedido, DestinoTrasCobro.INICIO, alFinalizarExitoso);
    }

    public void abrirModalCobroPedido(int idPedido, DestinoTrasCobro destino, Runnable alFinalizarExitoso) {
        LOGGER.info("abrirModalCobroPedido: Solicitando cobro para pedido #" + idPedido);
        if (!autorizar(PoliticaAcceso.Accion.COBRAR_PEDIDOS)) {
            LOGGER.warning("abrirModalCobroPedido: No autorizado para cobrar pedidos");
            return;
        }
        if (idPedido <= 0) {
            LOGGER.warning("abrirModalCobroPedido: ID pedido inválido: " + idPedido);
            mostrarAvisoEnBanda("ID de pedido inválido para cobrar");
            return;
        }

        int idUser = getIdUsuarioActual() > 0 ? getIdUsuarioActual() : 1;
        String nomUser = getNombreUsuarioActual();

        // 1. Validar centinela anti-colisión
        Servicio.GestorBloqueoCobro.ResultadoBloqueo resBloqueo = gestorBloqueoCobro.adquirir(idPedido, idUser, nomUser);
        if (!resBloqueo.adquirido()) {
            LOGGER.warning("abrirModalCobroPedido: Centinela ocupado: " + resBloqueo.mensaje());
            JOptionPane.showMessageDialog(this,
                    resBloqueo.mensaje() + "\n(Intente nuevamente cuando termine la operación).",
                    "Pedido en Proceso de Cobro", JOptionPane.WARNING_MESSAGE);
            return;
        }

        // 2. Cargar pedido y detalles en background
        new PedidoEnPantallaSwingWorker(pedidosControlador, idPedido,
                resultado -> {
                    Pedidos pedidoCargado = resultado.getPedido();
                    List<DetallePedido> detallesCargados = resultado.getDetalles();

                    if (pedidoCargado == null || !"PENDIENTE".equalsIgnoreCase(pedidoCargado.getEstado())) {
                        LOGGER.warning("abrirModalCobroPedido: Pedido #" + idPedido + " no está PENDIENTE o es nulo");
                        gestorBloqueoCobro.liberar(idPedido, idUser);
                        mostrarAvisoEnBanda("El pedido #" + idPedido + " no está en estado pendiente para cobrar.");
                        return;
                    }

                    try {
                        Config cfg = obtenerEmpresaCacheOEnEdt();
                        LOGGER.info("abrirModalCobroPedido: Creando DialogoCobroPedido para #" + idPedido);
                        DialogoCobroPedido dialog = new DialogoCobroPedido(
                                this, pedidosControlador, idPedido, pedidoCargado, detallesCargados,
                                gestorBloqueoCobro, idUser, nomUser, cfg, politicaAcceso, finalizado -> {
                            if (finalizado) {
                                Servicio.ServicioMesa.limpiarPreFactura(idPedido);
                                if (alFinalizarExitoso != null) {
                                    alFinalizarExitoso.run();
                                }
                                mostrarAvisoEnBanda("Pedido #" + idPedido + " finalizado exitosamente.");
                            }
                            ListarPedidos();
                            RefrescoVistas.notificar(RefrescoVistas.PEDIDOS);
                            RefrescoVistas.notificar(RefrescoVistas.HISTORIAL);
                            RefrescoVistas.notificar(RefrescoVistas.DASHBOARD);
                            if (debeVolverAInicio(Boolean.TRUE.equals(finalizado), destino)) {
                                volverAInicioTrasCobro();
                            }
                        }, repositorioClientesActivo(),
                                () -> configServicio.getDecimal(Modelo.ConfigClaves.FISCAL_ALICUOTA_IGTF,
                                        java.math.BigDecimal.ZERO),
                                modoCobroActual,
                                this::guardarModoCobroDesdeDialogo);

                        // Apertura asíncrona no bloqueante
                        javax.swing.SwingUtilities.invokeLater(() -> {
                            LOGGER.info("abrirModalCobroPedido: Mostrando diálogo modal...");
                            dialog.setVisible(true);
                        });
                    } catch (Exception ex) {
                        LOGGER.log(java.util.logging.Level.SEVERE, "abrirModalCobroPedido: Error instanciando diálogo: " + ex.getMessage(), ex);
                        gestorBloqueoCobro.liberar(idPedido, idUser);
                        mostrarErrorCargaPedido(ex);
                    }
                },
                error -> {
                    LOGGER.log(java.util.logging.Level.SEVERE, "abrirModalCobroPedido: Error en PedidoEnPantallaSwingWorker: " + error.getMessage(), error);
                    gestorBloqueoCobro.liberar(idPedido, idUser);
                    mostrarErrorCargaPedido(error);
                }).execute();
    }

    public void cargarPedidoEnPantallaDesdeSplit(int idPedido) {
        cargarPedidoEnPantalla(idPedido, true);
    }

    public void cargarPedidoEnPantallaDesdeSplit(int idPedido, Runnable alCargar) {
        cargarPedidoEnPantalla(idPedido, true, alCargar);
    }

    public javax.swing.JComboBox<String> getCbModoAtencion() {
        return cbModoAtencion;
    }

    public javax.swing.JComboBox<String> getCbModoAtencionGlobal() {
        return cbModoAtencionGlobal;
    }

    public String getModoAtencionActual() {
        return modoAtencionActual;
    }

    public String getModoCobroActual() {
        return modoCobroActual;
    }

    public javax.swing.JComboBox<String> getCbModoCobroConfig() {
        return cbModoCobroConfig;
    }

    private static int indiceModoCobro(String modo) {
        String norm = com.restaurante.shared.config.CatalogoConfiguracionOperativa.normalizarModoCobro(modo, false);
        return switch (norm) {
            case com.restaurante.shared.config.CatalogoConfiguracionOperativa.MODO_COBRO_CLASICO -> 0;
            case com.restaurante.shared.config.CatalogoConfiguracionOperativa.MODO_COBRO_GRILLA_DIRECTA -> 2;
            default -> 1;
        };
    }

    private static String codigoModoCobroPorIndice(int indice) {
        return switch (indice) {
            case 0 -> com.restaurante.shared.config.CatalogoConfiguracionOperativa.MODO_COBRO_CLASICO;
            case 2 -> com.restaurante.shared.config.CatalogoConfiguracionOperativa.MODO_COBRO_GRILLA_DIRECTA;
            default -> com.restaurante.shared.config.CatalogoConfiguracionOperativa.MODO_COBRO_MULTIMETODO;
        };
    }

    private void guardarModoCobroDesdeDialogo(String nuevoModo) {
        String norm = com.restaurante.shared.config.CatalogoConfiguracionOperativa.normalizarModoCobro(nuevoModo, false);
        modoCobroActual = norm;
        if (cbModoCobroConfig != null) {
            boolean prev = cargandoConfigProgramaticamente;
            cargandoConfigProgramaticamente = true;
            try {
                cbModoCobroConfig.setSelectedIndex(indiceModoCobro(norm));
            } finally {
                cargandoConfigProgramaticamente = prev;
            }
        }
        Servicio.ConcurrenciaServicio.ejecutarAsync(
                () -> {
                    if (adaptadorConfigHttp != null) {
                        adaptadorConfigHttp.guardar(Modelo.ConfigClaves.MODO_COBRO, norm);
                    } else if (configServicio != null) {
                        configServicio.guardarVarios(Map.of(Modelo.ConfigClaves.MODO_COBRO, norm));
                    }
                    return true;
                },
                ok -> LOGGER.log(java.util.logging.Level.FINE, "Modo de cobro persistido: {0}", norm),
                ex -> LOGGER.log(java.util.logging.Level.WARNING, "No se pudo persistir modo_cobro: " + mensajeError(ex))
        );
    }

    public javax.swing.JButton getBtnAtencionDirecta() {
        return btnAtencionDirecta;
    }

    public javax.swing.JTextField getTxtCodigoMesaDirecto() {
        return txtCodigoMesaDirecto;
    }

    public javax.swing.JButton getBtnSelectorMesaCabecera() {
        return btnSelectorMesaCabecera;
    }

    public PanelAtencionMesasSplit getPanelSplitScreen() {
        return panelSplitScreen;
    }

    public javax.swing.JPanel getPanelBarraEstado() {
        return pnlBarraEstado;
    }

    public javax.swing.JButton getBtnSala() {
        return btnSala;
    }

    public javax.swing.JButton getBtnConfig() {
        return btnConfig;
    }

    public javax.swing.JButton getBtnPlatos() {
        return btnPlatos;
    }

    public javax.swing.JButton getBtnDashboard() {
        return btnDashboard;
    }

    public javax.swing.JButton getBtnInventario() {
        return btnInventario;
    }

    private void abrirDialogoInventario() {
        boolean puedeGestionar = politicaAcceso.permite(PoliticaAcceso.Accion.GESTIONAR_PLATOS);
        DialogoInventario dlg = new DialogoInventario(
                this,
                adaptadorOperacionHttp,
                getNombreUsuarioActual(),
                puedeGestionar,
                () -> {
                    ListarPlatos(TablePlatos, txtBuscarAdminPlatos != null ? txtBuscarAdminPlatos.getText().trim() : "");
                    ListarPlatos(tblTemPlatos, txtBuscarPlato != null ? txtBuscarPlato.getText().trim() : "");
                    RefrescoVistas.notificar(RefrescoVistas.PLATOS);
                },
                platosControlador,
                categoriaControlador(),
                () -> {
                    Config cfg = obtenerEmpresaCacheOEnEdt();
                    return cfg != null ? cfg.getTasaDolar() : null;
                },
                idUsuarioActualParaPreferencias(),
                crearPreferenciasTablaActivo());
        dlg.setVisible(true);
    }

    private int idUsuarioActualParaPreferencias() {
        return usuarioActual != null ? usuarioActual.getId() : 0;
    }

    private void sincronizarCamposInventarioEnFormulario(Platos platoSel) {
        boolean gestionarPlatos = politicaAcceso == null
                || politicaAcceso.permite(PoliticaAcceso.Accion.GESTIONAR_PLATOS);
        if (platoSel == null) {
            platoEditandoYaControlabaStock = false;
            if (chkControlaStock != null) {
                chkControlaStock.setSelected(false);
            }
            if (txtStockActualPlato != null) {
                txtStockActualPlato.setText("0");
                txtStockActualPlato.setEnabled(false);
                txtStockActualPlato.setToolTipText("Stock inicial para productos inventariables");
            }
            if (txtStockMinimoPlato != null) {
                txtStockMinimoPlato.setText("0");
                txtStockMinimoPlato.setEnabled(false);
            }
            return;
        }
        platoEditandoYaControlabaStock = platoSel.isControlaStock();
        if (chkControlaStock != null) {
            chkControlaStock.setSelected(platoSel.isControlaStock());
        }
        if (txtStockActualPlato != null) {
            txtStockActualPlato.setText(platoSel.isControlaStock() ? String.valueOf(platoSel.getStockActual()) : "0");
            txtStockActualPlato.setEnabled(gestionarPlatos && platoSel.isControlaStock() && !platoEditandoYaControlabaStock);
            txtStockActualPlato.setToolTipText(platoEditandoYaControlabaStock
                    ? "Usa el módulo Inventario (+ Entrada / Ajuste) para modificar existencias"
                    : "Stock inicial al activar control de inventario");
        }
        if (txtStockMinimoPlato != null) {
            txtStockMinimoPlato.setText(platoSel.isControlaStock() ? String.valueOf(platoSel.getStockMinimo()) : "0");
            txtStockMinimoPlato.setEnabled(gestionarPlatos && platoSel.isControlaStock());
        }
    }

    private void aplicarCamposInventarioEnPlato(Platos candidato) {
        if (chkControlaStock == null || !chkControlaStock.isSelected()) {
            candidato.setControlaStock(false);
            candidato.setStockActual(0);
            candidato.setStockMinimo(0);
            return;
        }
        int stockActual = parsearEnteroInventario(txtStockActualPlato, "Stock actual", true);
        int stockMinimo = parsearEnteroInventario(txtStockMinimoPlato, "Stock mínimo", false);
        candidato.setControlaStock(true);
        candidato.setStockActual(stockActual);
        candidato.setStockMinimo(stockMinimo);
    }

    private int parsearEnteroInventario(javax.swing.JTextField campo, String etiqueta, boolean permiteNegativo) {
        String raw = campo != null ? campo.getText().trim() : "0";
        if (raw.isEmpty()) {
            raw = "0";
        }
        int valor;
        try {
            valor = Integer.parseInt(raw);
        } catch (NumberFormatException ex) {
            mostrarAlertaCampo(campo, etiqueta + " debe ser un número entero.");
            throw ErrorAplicacionException.validacion(etiqueta + " debe ser un número entero.");
        }
        if (!permiteNegativo && valor < 0) {
            mostrarAlertaCampo(campo, etiqueta + " no puede ser negativo.");
            throw ErrorAplicacionException.validacion(etiqueta + " no puede ser negativo.");
        }
        return valor;
    }

    public javax.swing.JButton getBtnAcercaDe() {
        return btnAcercaDe;
    }

    public javax.swing.JButton getBtnUsuarios() {
        return btnUsuarios;
    }

    public javax.swing.JButton getBtnVentas() {
        return btnVentas;
    }

    public javax.swing.JTabbedPane getTabConfigDerecha() {
        return tabConfigDerecha;
    }

    public javax.swing.JTabbedPane getTabLeftDashboard() {
        return tabLeftDashboard;
    }

    public javax.swing.JTabbedPane getTabDashboardInterno() {
        return tabDashboardInterno;
    }

    public javax.swing.JTable getTableUsuarios() {
        return TableUsuarios;
    }

    public javax.swing.JTable getTableMesonerosConfig() {
        return tableMesonerosConfig;
    }

    public javax.swing.JTable getTableTopPlatos() {
        return tableTopPlatos;
    }

    public javax.swing.JTable getTableMesonerosDashboard() {
        return tableMesonerosDashboard;
    }

    public javax.swing.JTable getTableClientes() {
        return tableClientes;
    }

    public javax.swing.JTable getTableFacturasCliente() {
        return tableFacturasCliente;
    }

    public javax.swing.JTable getTblTemPlatos() {
        return tblTemPlatos;
    }

    public javax.swing.JTable getTableMenu() {
        return tableMenu;
    }

    public javax.swing.JTable getTableFinalizar() {
        return tableFinalizar;
    }

    public javax.swing.JPanel getPanelSalas() {
        return PanelSalas;
    }

    public javax.swing.JPanel getPanelTabsSalasDirecto() {
        return panelTabsSalasDirecto;
    }

    public javax.swing.JPanel getPanelConmutadorModoGlobal() {
        return panelConmutadorModoGlobal;
    }

    /** Id del usuario autenticado (0 si no hay); usado para preferencias por usuario. */
    public int getIdUsuarioActual() {
        return usuarioActual != null ? usuarioActual.getId() : 0;
    }

    // platos
    private void ListarPlatos(JTable tabla, String filtro) {
        boolean menuPedido = tabla == tblTemPlatos;
        long version = menuPedido ? ++versionMenuPlatos : ++versionCatalogoPlatos;
        String fecha = fechaActual();
        new ListaPlatosSwingWorker(platosControlador, filtro, fecha, menuPedido,
                platos -> {
                    long actual = menuPedido ? versionMenuPlatos : versionCatalogoPlatos;
                    if (actual == version) {
                        mostrarPlatosEnTabla(tabla, platos);
                    }
                }, error -> {
                    long actual = menuPedido ? versionMenuPlatos : versionCatalogoPlatos;
                    if (actual == version) {
                        mostrarErrorCargaPlatos(error);
                    }
                }).execute();
    }

    private void mostrarPlatosEnTabla(JTable tabla, List<Platos> Listar) {
        // A1: preservar la seleccion por ID entre refrescos (el filtrado no debe perderla).
        int filaSel = tabla.getSelectedRow();
        String idSel = (filaSel >= 0 && filaSel < tabla.getRowCount())
                ? String.valueOf(Tables.valorModelo(tabla, filaSel, 0)) : null;
        DefaultTableModel modeloTabla = (DefaultTableModel) tabla.getModel();
        modeloTabla.setRowCount(0);
        boolean tieneColumnaIva = modeloTabla.getColumnCount() >= 4;
        Object[] ob = new Object[tieneColumnaIva ? 4 : 3];
        int filaRestaurar = -1;
        for (int i = 0; i < Listar.size(); i++) {
            Platos p = Listar.get(i);
            platoAplicaIvaMap.put(p.getId(), p.isAplicaIva());
            platosPorId.put(p.getId(), p);
            ob[0] = p.getId();
            ob[1] = p.getNombre();
            String moneda = p.getMonedaBase() != null ? p.getMonedaBase().toUpperCase() : "USD";
            BigDecimal precioPrimario = "VES".equals(moneda) && p.getPrecioVes() != null
                    ? p.getPrecioVes()
                    : (p.getPrecioUsd() != null ? p.getPrecioUsd() : p.getPrecioDecimal());
            if (precioPrimario == null) precioPrimario = BigDecimal.ZERO;
            String precioStr = String.format(java.util.Locale.US, "%.2f", precioPrimario.setScale(2, RoundingMode.HALF_UP));
            String clasif = !p.isPrecioClasificado() ? " [!]" : "";
            if ("VES".equals(moneda)) {
                BigDecimal tasa = getTasaActual();
                BigDecimal refUsd = (tasa != null && tasa.signum() > 0)
                        ? precioPrimario.divide(tasa, 2, RoundingMode.HALF_UP)
                        : null;
                ob[2] = "Bs. " + precioStr + (refUsd != null ? " ($ " + String.format(java.util.Locale.US, "%.2f", refUsd) + ")" : "") + clasif;
            } else {
                ob[2] = "$ " + precioStr + clasif;
            }
            if (tieneColumnaIva) {
                String ivaLabel = formatearEtiquetaIva(p.isAplicaIva());
                if (p.isAplicaIva() && Boolean.TRUE.equals(p.getPrecioIncluyeIva())) {
                    ivaLabel += " (Inc.)";
                }
                ob[3] = ivaLabel;
            }
            modeloTabla.addRow(ob);
            if (idSel != null && idSel.equals(String.valueOf(p.getId()))) {
                filaRestaurar = modeloTabla.getRowCount() - 1;
            }
        }
        java.util.List<String> monedasPlatos = new java.util.ArrayList<>();
        for (Platos p : Listar) {
            monedasPlatos.add(p.getMonedaBase());
        }
        Tables.fijarCabeceraMoneda(tabla, 2, monedasPlatos);
            if (filaRestaurar >= 0 && filaRestaurar < tabla.getRowCount()) {
                tabla.setRowSelectionInterval(filaRestaurar, filaRestaurar);
            }
            Integer desplazarObj = (tabla == tblTemPlatos) ? desplazarAPlatoIdToma
                    : (tabla == TablePlatos ? desplazarAPlatoIdAdmin : null);
            if (desplazarObj != null) {
                int objetivo = desplazarObj;
                if (tabla == tblTemPlatos) {
                    desplazarAPlatoIdToma = null;
                }
                if (tabla == TablePlatos) {
                    desplazarAPlatoIdAdmin = null;
                }
                for (int i = 0; i < modeloTabla.getRowCount(); i++) {
                    Object v = modeloTabla.getValueAt(i, 0);
                    if (v != null && String.valueOf(objetivo).equals(v.toString())) {
                        int filaV = tabla.convertRowIndexToView(i);
                        if (filaV >= 0) {
                            tabla.setRowSelectionInterval(filaV, filaV);
                            tabla.scrollRectToVisible(tabla.getCellRect(filaV, 0, true));
                        }
                        break;
                    }
                }
            } else if (tabla == TablePlatos && desplazarAlInicioAdminPlatos) {
                desplazarAlInicioAdminPlatos = false;
                if (tabla.getRowCount() > 0) {
                    tabla.scrollRectToVisible(tabla.getCellRect(0, 0, true));
                }
            }
            installarRenderersPlatos(tabla);
        colorHeader(tabla);
    }

    private void installarRenderersPlatos(JTable tabla) {
        RendererPlato renderer = new RendererPlato(platosPorId);
        for (int i = 0; i < tabla.getColumnCount(); i++) {
            if (Tables.ID_COLUMNA_MONEDA.equals(tabla.getColumnModel().getColumn(i).getIdentifier())) {
                continue;
            }
            tabla.getColumnModel().getColumn(i).setCellRenderer(renderer);
        }
    }

    private void mostrarErrorCargaPlatos(Throwable error) {
        String mensaje = error instanceof ErrorAplicacionException
                ? error.getMessage()
                : "No se pudieron cargar los platos. El detalle quedó registrado.";
        JOptionPane.showMessageDialog(this, mensaje, "Error al cargar platos", JOptionPane.ERROR_MESSAGE);
    }

    // categorias
    private void configurarTabCategorias() {
        panelCategorias = new JPanel(new BorderLayout(12, 12));
        panelCategorias.setBorder(BorderFactory.createEmptyBorder(14, 14, 14, 14));

        modeloListaCategorias = new DefaultListModel<>();
        listaCategorias = new JList<>(modeloListaCategorias);
        listaCategorias.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        listaCategorias.setCellRenderer(new RendererCategoria());
        listaCategorias.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                cargarCategoriaSeleccionadaEnFormulario();
            }
        });
        JScrollPane scrollCategorias = new JScrollPane(listaCategorias);
        scrollCategorias.setPreferredSize(new Dimension(300, 320));

        JButton btnSubirCategoria = new JButton("↑ Subir");
        JButton btnBajarCategoria = new JButton("↓ Bajar");
        btnSubirCategoria.setToolTipText("Mueve la categoría seleccionada hacia arriba en el orden visual.");
        btnBajarCategoria.setToolTipText("Mueve la categoría seleccionada hacia abajo en el orden visual.");
        btnSubirCategoria.addActionListener(e -> intercambiarCategorias(-1));
        btnBajarCategoria.addActionListener(e -> intercambiarCategorias(1));

        JPanel panelListaConBotones = new JPanel(new BorderLayout(4, 0));
        panelListaConBotones.add(scrollCategorias, BorderLayout.CENTER);
        
        JPanel panelBotonesMover = new JPanel(new GridLayout(2, 1, 0, 4));
        panelBotonesMover.add(btnSubirCategoria);
        panelBotonesMover.add(btnBajarCategoria);
        
        JPanel wrapperBotones = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
        wrapperBotones.add(panelBotonesMover);
        panelListaConBotones.add(wrapperBotones, BorderLayout.EAST);

        txtNombreCategoria = new JTextField(16);
        cbColorCategoria = new JComboBox<>();
        cbColorCategoria.setRenderer(new RendererColor());

        btnGuardarCategoria = new JButton("Agregar");
        btnEditarCategoria = new JButton("Guardar cambios");
        btnEliminarCategoria = new JButton("Eliminar");
        btnReactivarCategoria = new JButton("Reactivar");
        btnReactivarCategoria.setToolTipText("Reactivar la categoría seleccionada (undelete)");
        btnReactivarCategoria.setEnabled(false);
        btnGuardarCategoria.addActionListener(e -> registrarCategoria());
        btnEditarCategoria.addActionListener(e -> modificarCategoria());
        btnEliminarCategoria.addActionListener(e -> eliminarCategoria());
        btnReactivarCategoria.addActionListener(e -> reactivarCategoria());

        boolean puedeGestionar = politicaAcceso.permite(PoliticaAcceso.Accion.GESTIONAR_PLATOS);
        btnGuardarCategoria.setEnabled(puedeGestionar);
        btnEditarCategoria.setEnabled(puedeGestionar);
        btnEliminarCategoria.setEnabled(puedeGestionar);
        txtNombreCategoria.setEnabled(puedeGestionar);
        cbColorCategoria.setEnabled(puedeGestionar);
        btnSubirCategoria.setEnabled(puedeGestionar);
        btnBajarCategoria.setEnabled(puedeGestionar);

        JPanel panelCrud = new JPanel(new GridBagLayout());
        panelCrud.setBorder(BorderFactory.createTitledBorder("Categorías del menú"));
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(4, 4, 4, 4);
        gbc.anchor = GridBagConstraints.WEST;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.gridx = 0; gbc.gridy = 0; gbc.gridwidth = 2;
        gbc.fill = GridBagConstraints.BOTH; gbc.weightx = 1; gbc.weighty = 1;
        panelCrud.add(panelListaConBotones, gbc);
        gbc.fill = GridBagConstraints.HORIZONTAL; gbc.gridwidth = 1; gbc.weighty = 0;
        gbc.gridx = 0; gbc.gridy = 1; panelCrud.add(new JLabel("Nombre:"), gbc);
        txtNombreCategoria.addActionListener(e -> {
            if (listaCategorias != null && listaCategorias.getSelectedValue() != null) {
                modificarCategoria();
            } else {
                registrarCategoria();
            }
        });
        gbc.gridx = 1; panelCrud.add(txtNombreCategoria, gbc);
        gbc.gridx = 0; gbc.gridy = 2; panelCrud.add(new JLabel("Color:"), gbc);
        gbc.gridx = 1; panelCrud.add(cbColorCategoria, gbc);
        chkVaACocinaCategoria = new javax.swing.JCheckBox("Va a cocina", true);
        chkVaACocinaCategoria.setToolTipText("Los platos de esta categoría se preseleccionan para enviar a cocina (el plato puede tener su excepción y el ítem se puede cambiar en el carrito)");
        chkVaACocinaCategoria.setEnabled(puedeGestionar);
        gbc.gridx = 0; gbc.gridy = 3; panelCrud.add(new JLabel("Destino:"), gbc);
        gbc.gridx = 1; panelCrud.add(chkVaACocinaCategoria, gbc);
        JButton btnLimpiarCategoria = new JButton("Limpiar campos");
        btnLimpiarCategoria.setToolTipText("Limpiar el formulario de categorías");
        btnLimpiarCategoria.setEnabled(puedeGestionar);
        btnLimpiarCategoria.addActionListener(e -> {
            limpiarFormularioCategoria();
            txtNombreCategoria.requestFocusInWindow();
        });
        JPanel accionesCrud = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        accionesCrud.add(btnGuardarCategoria);
        accionesCrud.add(btnEditarCategoria);
        accionesCrud.add(btnEliminarCategoria);
        accionesCrud.add(btnReactivarCategoria);
        accionesCrud.add(btnLimpiarCategoria);
        gbc.gridx = 0; gbc.gridy = 4; gbc.gridwidth = 2;
        panelCrud.add(accionesCrud, gbc);

        cbPlatoAsignacion = new JComboBox<>();
        cbPlatoAsignacion.setRenderer(new RendererPlatoCombo());
        cbCategoriaPlato = new JComboBox<>();
        cbCategoriaPlato.setRenderer(new RendererCategoria());
        chkFavoritoPlato = new JCheckBox("Marcar como favorito (siempre visible arriba en el pedido)");
        btnAsignarCategoria = new JButton("Aplicar al plato");
        btnAsignarCategoria.setEnabled(puedeGestionar);
        cbPlatoAsignacion.setEnabled(puedeGestionar);
        cbCategoriaPlato.setEnabled(puedeGestionar);
        chkFavoritoPlato.setEnabled(puedeGestionar);
        cbPlatoAsignacion.addActionListener(e -> sincronizarFavoritoDelPlato());
        btnAsignarCategoria.addActionListener(e -> aplicarCategoriaYFavorito());

        JPanel panelAsignacion = new JPanel(new GridBagLayout());
        panelAsignacion.setBorder(BorderFactory.createTitledBorder("Plato: categoría y favorito"));
        GridBagConstraints gbcA = new GridBagConstraints();
        gbcA.insets = new Insets(6, 4, 6, 4);
        gbcA.anchor = GridBagConstraints.WEST;
        gbcA.fill = GridBagConstraints.HORIZONTAL;
        gbcA.weightx = 1;
        gbcA.gridx = 0; gbcA.gridy = 0; gbcA.gridwidth = 2;
        panelAsignacion.add(new JLabel("Plato del menú de hoy:"), gbcA);
        gbcA.gridy = 1; panelAsignacion.add(cbPlatoAsignacion, gbcA);
        gbcA.gridy = 2; panelAsignacion.add(new JLabel("Categoría:"), gbcA);
        gbcA.gridy = 3; panelAsignacion.add(cbCategoriaPlato, gbcA);
        gbcA.gridy = 4; panelAsignacion.add(chkFavoritoPlato, gbcA);
        gbcA.gridy = 5; gbcA.fill = GridBagConstraints.NONE;
        panelAsignacion.add(btnAsignarCategoria, gbcA);

        panelCategorias.add(panelCrud, BorderLayout.WEST);
        panelCategorias.add(panelAsignacion, BorderLayout.CENTER);
        jTabbedPane1.addTab("Categorías", panelCategorias);
        jTabbedPane1.addChangeListener(e -> {
            int idx = jTabbedPane1.getSelectedIndex();
            if (idx == -1) return;
            if ("Categorías".equals(jTabbedPane1.getTitleAt(idx))) {
                cargarCategorias();
                cargarPlatosAsignacion();
            }
        });
    }

    private void cargarCategorias() {
        final Modelo.Categoria seleccionada = listaCategorias != null ? listaCategorias.getSelectedValue() : null;
        final long miVersion = ++versionCargaCategorias;
        Servicio.ConcurrenciaServicio.ejecutarAsync(
                () -> categoriaControlador().listarTodas(),
                categorias -> { if (miVersion == versionCargaCategorias) mostrarCategoriasEnLista(categorias, seleccionada); },
                ex -> { if (miVersion == versionCargaCategorias) mostrarErrorCategorias(ex); });
    }

    private void mostrarCategoriasEnLista(java.util.List<Modelo.Categoria> categorias,
            Modelo.Categoria seleccionada) {
        try {
            modeloListaCategorias.clear();
            for (Modelo.Categoria c : categorias) {
                modeloListaCategorias.addElement(c);
            }
            List<Modelo.Categoria> activas = new ArrayList<>();
            for (Modelo.Categoria c : categorias) {
                if (c.isActivo()) {
                    activas.add(c);
                }
            }
            cacheCategoriasActivas = activas;
            poblarComboCategorias(activas);
            cargarCategoriasFicha(activas);
            if (seleccionada != null) {
                for (Modelo.Categoria c : categorias) {
                    if (c.getId() == seleccionada.getId()) {
                        listaCategorias.setSelectedValue(c, true);
                        break;
                    }
                }
            }
            refrescarColoresDisponibles();
            cargarCategoriaSeleccionadaEnFormulario();
        } catch (Exception ex) {
            mostrarErrorCategorias(ex);
        }
    }

    private void poblarComboCategorias(List<Modelo.Categoria> categorias) {
        Modelo.Categoria actual = (Modelo.Categoria) cbCategoriaPlato.getSelectedItem();
        cbCategoriaPlato.removeAllItems();
        Modelo.Categoria sinCategoria = new Modelo.Categoria(0, "(Sin categoría)", PaletaCategorias.COLOR_CATEGORIA_GENERAL, 0);
        cbCategoriaPlato.addItem(sinCategoria);
        for (Modelo.Categoria c : categorias) {
            cbCategoriaPlato.addItem(c);
        }
        if (actual != null) {
            for (int i = 0; i < cbCategoriaPlato.getItemCount(); i++) {
                if (cbCategoriaPlato.getItemAt(i).getId() == actual.getId()) {
                    cbCategoriaPlato.setSelectedIndex(i);
                    return;
                }
            }
        }
    }

    private void refrescarColoresDisponibles() {
        Modelo.Categoria seleccionada = listaCategorias.getSelectedValue();
        java.util.Set<String> usados = new java.util.HashSet<>();
        for (int i = 0; i < modeloListaCategorias.size(); i++) {
            Modelo.Categoria c = modeloListaCategorias.getElementAt(i);
            if (c.getColor() != null) {
                usados.add(c.getColor().toUpperCase(java.util.Locale.ROOT));
            }
        }
        String colorActual = seleccionada != null ? seleccionada.getColor() : null;
        String elegido = (String) cbColorCategoria.getSelectedItem();
        cbColorCategoria.removeAllItems();
        for (String hex : PaletaCategorias.coloresDisponibles(usados)) {
            cbColorCategoria.addItem(hex);
        }
        if (colorActual != null && !contieneColor(colorActual)) {
            cbColorCategoria.addItem(colorActual);
        }
        if (elegido != null && contieneColor(elegido)) {
            cbColorCategoria.setSelectedItem(elegido);
        } else if (colorActual != null && contieneColor(colorActual)) {
            cbColorCategoria.setSelectedItem(colorActual);
        }
    }

    private boolean contieneColor(String hex) {
        for (int i = 0; i < cbColorCategoria.getItemCount(); i++) {
            if (hex != null && hex.equalsIgnoreCase(cbColorCategoria.getItemAt(i))) {
                return true;
            }
        }
        return false;
    }

    private void cargarCategoriaSeleccionadaEnFormulario() {
        Modelo.Categoria c = listaCategorias != null ? listaCategorias.getSelectedValue() : null;
        boolean puedeGestionar = politicaAcceso.permite(PoliticaAcceso.Accion.GESTIONAR_PLATOS);
        if (c == null) {
            if (btnEliminarCategoria != null) btnEliminarCategoria.setEnabled(puedeGestionar);
            if (btnReactivarCategoria != null) btnReactivarCategoria.setEnabled(false);
            return;
        }
        txtNombreCategoria.setText(c.getNombre());
        if (chkVaACocinaCategoria != null) {
            chkVaACocinaCategoria.setSelected(c.isVaACocina());
        }
        refrescarColoresDisponibles();
        if (c.getColor() != null) {
            cbColorCategoria.setSelectedItem(c.getColor());
        }
        boolean esGeneral = c.isGeneral() || "General".equalsIgnoreCase(c.getNombre().trim());
        if (esGeneral) {
            if (btnEliminarCategoria != null) {
                btnEliminarCategoria.setEnabled(false);
                btnEliminarCategoria.setToolTipText("La categoría 'General' es la categoría canónica y no se puede eliminar ni desactivar.");
            }
            if (btnReactivarCategoria != null) {
                btnReactivarCategoria.setEnabled(false);
            }
        } else if (!c.isActivo()) {
            if (btnEliminarCategoria != null) {
                btnEliminarCategoria.setEnabled(false);
                btnEliminarCategoria.setToolTipText("La categoría ya se encuentra inactiva.");
            }
            if (btnReactivarCategoria != null) {
                btnReactivarCategoria.setEnabled(puedeGestionar);
                btnReactivarCategoria.setToolTipText("Reactivar esta categoría para que vuelva a estar disponible en el menú.");
            }
        } else {
            if (btnEliminarCategoria != null) {
                btnEliminarCategoria.setEnabled(puedeGestionar);
                btnEliminarCategoria.setToolTipText("Dar de baja o eliminar esta categoría.");
            }
            if (btnReactivarCategoria != null) {
                btnReactivarCategoria.setEnabled(false);
            }
        }
    }

    private void bloquearBotonesCategoriaEnCurso() {
        establecerHabilitadoBotones(false, btnGuardarCategoria, btnEditarCategoria,
                btnEliminarCategoria, btnReactivarCategoria, btnAsignarCategoria);
    }

    private void restaurarBotonesCategoriaTrasAccion() {
        boolean puedeGestionar = politicaAcceso != null && politicaAcceso.permite(PoliticaAcceso.Accion.GESTIONAR_PLATOS);
        establecerHabilitadoBotones(puedeGestionar, btnGuardarCategoria, btnEditarCategoria, btnAsignarCategoria);
        cargarCategoriaSeleccionadaEnFormulario();
    }

    private void registrarCategoria() {
        if (!autorizar(PoliticaAcceso.Accion.GESTIONAR_PLATOS)) {
            return;
        }
        if (txtNombreCategoria.getText().trim().isEmpty()) {
            mostrarAlertaCampo(txtNombreCategoria, "El nombre de la categoría es obligatorio.");
            return;
        }
        Modelo.Categoria c = new Modelo.Categoria();
        c.setNombre(txtNombreCategoria.getText());
        c.setColor((String) cbColorCategoria.getSelectedItem());
        c.setVaACocina(chkVaACocinaCategoria == null || chkVaACocinaCategoria.isSelected());
        bloquearBotonesCategoriaEnCurso();
        Servicio.ConcurrenciaServicio.ejecutarAsync(
                () -> categoriaControlador().registrar(c),
                id -> {
                    limpiarFormularioCategoria();
                    restaurarBotonesCategoriaTrasAccion();
                    RefrescoVistas.notificar(RefrescoVistas.CATEGORIAS);
                    RefrescoVistas.notificar(RefrescoVistas.PLATOS);
                    mostrarAvisoEnBanda("Categoría registrada");
                },
                ex -> {
                    restaurarBotonesCategoriaTrasAccion();
                    mostrarErrorCategorias(ex);
                });
    }

    private void modificarCategoria() {
        if (!autorizar(PoliticaAcceso.Accion.GESTIONAR_PLATOS)) {
            return;
        }
        Modelo.Categoria seleccionada = listaCategorias.getSelectedValue();
        if (seleccionada == null) {
            mostrarAvisoEnBanda("Selecciona una categoría para modificar");
            return;
        }
        if (txtNombreCategoria.getText().trim().isEmpty()) {
            mostrarAlertaCampo(txtNombreCategoria, "El nombre de la categoría es obligatorio.");
            return;
        }
        Modelo.Categoria c = new Modelo.Categoria(seleccionada.getId(), txtNombreCategoria.getText(),
                (String) cbColorCategoria.getSelectedItem(), seleccionada.getOrden());
        c.setActivo(seleccionada.isActivo());
        c.setVaACocina(chkVaACocinaCategoria == null || chkVaACocinaCategoria.isSelected());
        bloquearBotonesCategoriaEnCurso();
        Servicio.ConcurrenciaServicio.ejecutarAsync(
                () -> categoriaControlador().modificar(c),
                ok -> {
                    restaurarBotonesCategoriaTrasAccion();
                    RefrescoVistas.notificar(RefrescoVistas.CATEGORIAS);
                    RefrescoVistas.notificar(RefrescoVistas.PLATOS);
                },
                ex -> {
                    restaurarBotonesCategoriaTrasAccion();
                    mostrarErrorCategorias(ex);
                });
    }

    private void intercambiarCategorias(int direccion) {
        if (!autorizar(PoliticaAcceso.Accion.GESTIONAR_PLATOS)) return;

        int idx = listaCategorias.getSelectedIndex();
        if (idx == -1) return;

        int nuevoIdx = idx + direccion;
        if (nuevoIdx < 0 || nuevoIdx >= modeloListaCategorias.getSize()) return;

        List<Modelo.Categoria> aActualizar = new ArrayList<>();
        for (int i = 0; i < modeloListaCategorias.getSize(); i++) {
            Modelo.Categoria orig = modeloListaCategorias.getElementAt(i);
            int ordenObjetivo = (i == idx) ? nuevoIdx : (i == nuevoIdx ? idx : i);
            if (orig.getOrden() != ordenObjetivo || i == idx || i == nuevoIdx) {
                aActualizar.add(new Modelo.Categoria(
                        orig.getId(), orig.getNombre(), orig.getColor(), ordenObjetivo, orig.isActivo()));
            }
        }
        String filtroPlatos = txtBuscarPlato != null ? txtBuscarPlato.getText() : "";

        bloquearBotonesCategoriaEnCurso();
        Servicio.ConcurrenciaServicio.ejecutarAsync(
                () -> {
                    for (Modelo.Categoria item : aActualizar) {
                        categoriaControlador().modificar(item);
                    }
                    return Boolean.TRUE;
                },
                ok -> {
                    restaurarBotonesCategoriaTrasAccion();
                    RefrescoVistas.notificar(RefrescoVistas.CATEGORIAS);
                    ListarPlatos(tblTemPlatos, filtroPlatos);
                    cargarPlatosAsignacion();
                },
                ex -> {
                    restaurarBotonesCategoriaTrasAccion();
                    mostrarErrorCategorias(ex);
                });
    }

    private void eliminarCategoria() {
        if (!autorizar(PoliticaAcceso.Accion.GESTIONAR_PLATOS)) {
            return;
        }
        Modelo.Categoria seleccionada = listaCategorias.getSelectedValue();
        if (seleccionada == null) {
            mostrarAvisoEnBanda("Selecciona una categoría para eliminar");
            return;
        }
        if (seleccionada.isGeneral() || "General".equalsIgnoreCase(seleccionada.getNombre().trim())) {
            mostrarAvisoEnBanda("La categoría 'General' es la categoría canónica y no se puede eliminar.");
            JOptionPane.showMessageDialog(this,
                    "La categoría 'General' es la categoría canónica del sistema y no se puede eliminar ni dar de baja.",
                    "Acción no permitida", JOptionPane.WARNING_MESSAGE);
            return;
        }

        bloquearBotonesCategoriaEnCurso();
        Servicio.ConcurrenciaServicio.ejecutarAsync(
                () -> {
                    int platosAsociados = categoriaControlador().contarPlatosEnCategoria(seleccionada.getId());
                    List<Modelo.Categoria> activas = platosAsociados > 0 ? categoriaControlador().listar() : List.of();
                    Modelo.Categoria catGeneral = platosAsociados > 0 ? categoriaControlador().obtenerGeneral() : null;
                    return new Object[]{platosAsociados, activas, catGeneral};
                },
                datos -> manejarConfirmacionEliminacionCategoriaEnEdt(
                        seleccionada,
                        (Integer) datos[0],
                        (List<Modelo.Categoria>) datos[1],
                        (Modelo.Categoria) datos[2]),
                ex -> {
                    restaurarBotonesCategoriaTrasAccion();
                    mostrarErrorCategorias(ex);
                });
    }

    private void manejarConfirmacionEliminacionCategoriaEnEdt(
            Modelo.Categoria seleccionada,
            int platosAsociados,
            List<Modelo.Categoria> activas,
            Modelo.Categoria catGeneral) {
        if (platosAsociados > 0) {
            List<Modelo.Categoria> opciones = new ArrayList<>();
            Modelo.Categoria generalActiva = null;
            for (Modelo.Categoria c : activas) {
                if (c.getId() != seleccionada.getId()) {
                    opciones.add(c);
                    if (c.isGeneral() || "General".equalsIgnoreCase(c.getNombre().trim())) {
                        generalActiva = c;
                    }
                }
            }
            if (generalActiva == null && catGeneral != null) {
                generalActiva = catGeneral;
                if (!opciones.contains(generalActiva)) {
                    opciones.add(0, generalActiva);
                }
            }

            JComboBox<Modelo.Categoria> cbDestino = new JComboBox<>(opciones.toArray(new Modelo.Categoria[0]));
            cbDestino.setRenderer(new RendererCategoria());
            if (generalActiva != null) {
                cbDestino.setSelectedItem(generalActiva);
            }

            JPanel pnlReasignacion = new JPanel(new BorderLayout(8, 10));
            pnlReasignacion.add(new JLabel("<html><b>La categoría \"" + seleccionada.getNombre() + "\" tiene "
                    + platosAsociados + " plato(s) asociado(s).</b><br><br>"
                    + "¿A qué categoría deseas reasignar los platos antes de darla de baja?</html>"),
                    BorderLayout.NORTH);
            pnlReasignacion.add(cbDestino, BorderLayout.CENTER);

            int opcion = JOptionPane.showConfirmDialog(this, pnlReasignacion,
                    "Reasignar platos asociados",
                    JOptionPane.OK_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE);
            if (opcion != JOptionPane.OK_OPTION) {
                restaurarBotonesCategoriaTrasAccion();
                mostrarAvisoEnBanda("Operación cancelada: La categoría '" + seleccionada.getNombre() + "' no se puede eliminar.");
                JOptionPane.showMessageDialog(this,
                        "La categoría '" + seleccionada.getNombre() + "' no se puede eliminar.",
                        "Operación cancelada", JOptionPane.INFORMATION_MESSAGE);
                return;
            }

            Modelo.Categoria destino = (Modelo.Categoria) cbDestino.getSelectedItem();
            if (destino == null) {
                destino = generalActiva;
            }
            final Modelo.Categoria destinoFinal = destino;
            Servicio.ConcurrenciaServicio.ejecutarAsync(
                    () -> categoriaControlador().desactivarConReasignacion(seleccionada.getId(), destinoFinal.getId()),
                    ok -> {
                        limpiarFormularioCategoria();
                        restaurarBotonesCategoriaTrasAccion();
                        RefrescoVistas.notificar(RefrescoVistas.CATEGORIAS);
                        RefrescoVistas.notificar(RefrescoVistas.PLATOS);
                        mostrarAvisoEnBanda("Categoría \"" + seleccionada.getNombre() + "\" dada de baja. Platos reasignados a \"" + destinoFinal.getNombre() + "\".");
                    },
                    ex -> {
                        restaurarBotonesCategoriaTrasAccion();
                        mostrarErrorCategorias(ex);
                    });
        } else {
            int confirm = JOptionPane.showConfirmDialog(this,
                    "¿Dar de baja la categoría \"" + seleccionada.getNombre() + "\"?",
                    "Confirmar baja", JOptionPane.YES_NO_OPTION);
            if (confirm != JOptionPane.YES_OPTION) {
                restaurarBotonesCategoriaTrasAccion();
                mostrarAvisoEnBanda("Operación cancelada: La categoría '" + seleccionada.getNombre() + "' no se puede eliminar.");
                JOptionPane.showMessageDialog(this,
                        "La categoría '" + seleccionada.getNombre() + "' no se puede eliminar.",
                        "Operación cancelada", JOptionPane.INFORMATION_MESSAGE);
                return;
            }
            Servicio.ConcurrenciaServicio.ejecutarAsync(
                    () -> categoriaControlador().eliminar(seleccionada.getId()),
                    ok -> {
                        limpiarFormularioCategoria();
                        restaurarBotonesCategoriaTrasAccion();
                        RefrescoVistas.notificar(RefrescoVistas.CATEGORIAS);
                        RefrescoVistas.notificar(RefrescoVistas.PLATOS);
                        mostrarAvisoEnBanda("Categoría \"" + seleccionada.getNombre() + "\" dada de baja.");
                    },
                    ex -> {
                        restaurarBotonesCategoriaTrasAccion();
                        mostrarErrorCategorias(ex);
                    });
        }
    }

    private void reactivarCategoria() {
        if (!autorizar(PoliticaAcceso.Accion.GESTIONAR_PLATOS)) {
            return;
        }
        Modelo.Categoria seleccionada = listaCategorias.getSelectedValue();
        if (seleccionada == null) {
            mostrarAvisoEnBanda("Selecciona una categoría para reactivar");
            return;
        }
        bloquearBotonesCategoriaEnCurso();
        Servicio.ConcurrenciaServicio.ejecutarAsync(
                () -> categoriaControlador().reactivar(seleccionada.getId()),
                ok -> {
                    limpiarFormularioCategoria();
                    restaurarBotonesCategoriaTrasAccion();
                    RefrescoVistas.notificar(RefrescoVistas.CATEGORIAS);
                    RefrescoVistas.notificar(RefrescoVistas.PLATOS);
                    mostrarAvisoEnBanda("Categoría \"" + seleccionada.getNombre() + "\" reactivada con éxito.");
                },
                ex -> {
                    restaurarBotonesCategoriaTrasAccion();
                    mostrarErrorCategorias(ex);
                });
    }

    private void limpiarFormularioCategoria() {
        txtNombreCategoria.setText("");
        if (chkVaACocinaCategoria != null) {
            chkVaACocinaCategoria.setSelected(true);
        }
        listaCategorias.clearSelection();
        refrescarColoresDisponibles();
        cargarCategoriaSeleccionadaEnFormulario();
    }

    private void cargarPlatosAsignacion() {
        new ListaPlatosSwingWorker(platosControlador, "", fechaActual(),
                this::poblarComboPlatos, this::mostrarErrorCargaPlatos).execute();
    }

    private void poblarComboPlatos(List<Platos> platos) {
        Platos actual = (Platos) cbPlatoAsignacion.getSelectedItem();
        cbPlatoAsignacion.removeAllItems();
        for (Platos p : platos) {
            platosPorId.put(p.getId(), p);
            cbPlatoAsignacion.addItem(p);
        }
        if (actual != null) {
            for (int i = 0; i < cbPlatoAsignacion.getItemCount(); i++) {
                if (cbPlatoAsignacion.getItemAt(i).getId() == actual.getId()) {
                    cbPlatoAsignacion.setSelectedIndex(i);
                    return;
                }
            }
        }
        sincronizarFavoritoDelPlato();
    }

    private void sincronizarFavoritoDelPlato() {
        Platos p = (Platos) cbPlatoAsignacion.getSelectedItem();
        if (p == null) {
            chkFavoritoPlato.setSelected(false);
            return;
        }
        chkFavoritoPlato.setSelected(p.isFavorito());
        for (int i = 0; i < cbCategoriaPlato.getItemCount(); i++) {
            if (cbCategoriaPlato.getItemAt(i).getId() == p.getIdCategoria()) {
                cbCategoriaPlato.setSelectedIndex(i);
                break;
            }
        }
    }

    private void aplicarCategoriaYFavorito() {
        if (!autorizar(PoliticaAcceso.Accion.GESTIONAR_PLATOS)) {
            return;
        }
        Platos p = (Platos) cbPlatoAsignacion.getSelectedItem();
        Modelo.Categoria c = (Modelo.Categoria) cbCategoriaPlato.getSelectedItem();
        if (p == null) {
            mostrarAlertaCampo(cbPlatoAsignacion, "Selecciona un plato.");
            return;
        }
        if (c == null) {
            mostrarAlertaCampo(cbCategoriaPlato, "Selecciona una categoría.");
            return;
        }
        String nombrePlato = p.getNombre();
        int idCat = c.getId();
        boolean fav = chkFavoritoPlato.isSelected();
        String filtroPlatos = txtBuscarPlato != null ? txtBuscarPlato.getText() : "";
        establecerHabilitadoBotones(false, btnAsignarCategoria);
        Servicio.ConcurrenciaServicio.ejecutarAsync(
                () -> {
                    categoriaControlador().asignarPlato(nombrePlato, idCat);
                    favoritoControlador().marcar(nombrePlato, fav);
                    return Boolean.TRUE;
                },
                ok -> {
                    establecerHabilitadoBotones(true, btnAsignarCategoria);
                    cargarPlatosAsignacion();
                    ListarPlatos(tblTemPlatos, filtroPlatos);
                    RefrescoVistas.notificar(RefrescoVistas.CATEGORIAS);
                    RefrescoVistas.notificar(RefrescoVistas.PLATOS);
                },
                ex -> {
                    establecerHabilitadoBotones(true, btnAsignarCategoria);
                    mostrarErrorCategorias(ex);
                });
    }

    private void mostrarErrorCategorias(Throwable error) {
        if (error instanceof Modelo.DataAccessException dataEx) {
            JOptionPane.showMessageDialog(this, dataEx.getMessage(), "Categorías", JOptionPane.ERROR_MESSAGE);
            return;
        }
        if (error instanceof ErrorAplicacionException) {
            mostrarAlertaCampo(txtNombreCategoria, error.getMessage());
            return;
        }
        String mensaje = "No se pudieron actualizar las categorías. El detalle quedó registrado.";
        JOptionPane.showMessageDialog(this, mensaje, "Categorías", JOptionPane.ERROR_MESSAGE);
    }

    private final class RendererCategoria extends DefaultListCellRenderer {
        @Override
        public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                boolean isSelected, boolean cellHasFocus) {
            super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
            if (value instanceof Modelo.Categoria c) {
                String sufijoEstado = !c.isActivo() ? " [INACTIVA]" : "";
                setText(c.getNombre() + sufijoEstado + (c.getId() == 0 ? "" : "  " + (c.getColor() != null ? c.getColor() : "")));
                setIcon(new IconoColor(c.getColor()));
                if (!c.isActivo() && !isSelected) {
                    setForeground(java.awt.Color.GRAY);
                }
            }
            return this;
        }
    }

    private final class RendererColor extends DefaultListCellRenderer {
        @Override
        public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                boolean isSelected, boolean cellHasFocus) {
            super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
            if (value instanceof String hex) {
                setText(hex);
                setIcon(new IconoColor(hex));
            }
            return this;
        }
    }

    private final class RendererPlatoCombo extends DefaultListCellRenderer {
        @Override
        public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                boolean isSelected, boolean cellHasFocus) {
            super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
            if (value instanceof Platos p) {
                String categoria = p.getCategoriaNombre() != null ? " · " + p.getCategoriaNombre() : "";
                StringBuilder prefijo = new StringBuilder();
                if (p.isFavorito()) {
                    prefijo.append("★ ");
                }
                if (p.getRankingTotal() != null && p.getRankingTotal().compareTo(BigDecimal.ZERO) > 0) {
                    prefijo.append("🔥 ");
                }
                setText(prefijo.toString() + p.getNombre() + categoria);
                if (p.getCategoriaColor() != null) {
                    setIcon(new IconoColor(p.getCategoriaColor()));
                } else {
                    setIcon(null);
                }
            }
            return this;
        }
    }

    private static final class IconoColor implements Icon {
        private final Color color;

        private IconoColor(String hex) {
            Color c;
            try {
                c = hex != null ? Modelo.PaletaCategorias.atenuar(hex, 0.30) : Color.GRAY;
            } catch (NumberFormatException e) {
                c = Color.GRAY;
            }
            this.color = c;
        }

        @Override
        public void paintIcon(Component c, java.awt.Graphics g, int x, int y) {
            g.setColor(color);
            g.fillRect(x, y + 3, 12, 12);
            g.setColor(Color.DARK_GRAY);
            g.drawRect(x, y + 3, 12, 12);
        }

        @Override
        public int getIconWidth() {
            return 18;
        }

        @Override
        public int getIconHeight() {
            return 18;
        }
    }


    //registrar pedido
    /** Compatibilidad con pruebas y llamadas legadas que guardan el pedido sin controlar la salida. */
    private int registrarPedidoCompleto() {
        return registrarPedidoCompleto(false).idPedido();
    }

    private Modelo.ResultadoPedidoComanda registrarPedidoCompleto(boolean imprimirComanda) {
        int id_sala = Integer.parseInt(txtTempIdSala.getText());
        int num_mesa = Integer.parseInt(txtTempNumMesa.getText());
        BigDecimal tasa = getTasaActual();
        if (tasa == null || tasa.signum() <= 0) {
            throw ErrorAplicacionException.validacion("La tasa de cambio configurada en el sistema es inválida o no ha sido establecida.");
        }
        tasa = tasa.setScale(4, RoundingMode.HALF_UP);
        BigDecimal ivaPorcentaje = getIvaPorcentajeActual();
        if (ivaPorcentaje == null || ivaPorcentaje.compareTo(BigDecimal.ZERO) < 0) {
            throw ErrorAplicacionException.validacion("El porcentaje de IVA configurado en el sistema es inválido o no ha sido establecido.");
        }
        ivaPorcentaje = ivaPorcentaje.setScale(2, RoundingMode.HALF_UP);
        List<DetallePedido> detalles = construirDetallesDesdeCarrito();
        Servicio.CalculoMonetarioPedido.CalculoPedido calc = Servicio.CalculoMonetarioPedido.calcularPedido(detalles, tasa);

        Pedidos pedido = new Pedidos();
        pedido.setId_sala(id_sala);
        pedido.setNum_mesa(num_mesa);
        pedido.setTipoPedido(modoPedidoRapido ? "RAPIDO" : "MESA");
        pedido.setSubtotal(calc.subtotalUsd());
        pedido.setIvaPorcentaje(ivaPorcentaje);
        pedido.setIvaMonto(calc.ivaUsd());
        pedido.setTotalDecimal(calc.totalUsd());
        pedido.setTasaCambio(tasa);
        pedido.setSubtotalBs(calc.subtotalVes());
        pedido.setIvaBs(calc.ivaVes());
        pedido.setTotalBs(calc.totalVes());
        pedido.setUsuario(LabelVendedor.getText());
        if (cbMesoneroPedido != null && cbMesoneroPedido.getSelectedItem() instanceof Mesonero m) {
            pedido.setIdMesonero(m.getId());
            pedido.setMesoneroNombre(m.getNombreCompleto());
        }

        return pedidosControlador.registrarPedidoCompletoConMarcha(
                pedido, detalles, imprimirComanda, imprimirComandaLocalActual);
    }

    private Modelo.ResultadoPedidoComanda actualizarPedidoEnEdicion(boolean imprimirComanda) {
        if (!autorizar(PoliticaAcceso.Accion.EDITAR_PEDIDOS_ABIERTOS)) return null;
        int id_sala = Integer.parseInt(txtTempIdSala.getText());
        int num_mesa = Integer.parseInt(txtTempNumMesa.getText());
        BigDecimal tasa = getTasaActual();
        if (tasa == null || tasa.signum() <= 0) {
            throw ErrorAplicacionException.validacion("La tasa de cambio configurada en el sistema es inválida o no ha sido establecida.");
        }
        tasa = tasa.setScale(4, RoundingMode.HALF_UP);
        BigDecimal ivaPorcentaje = getIvaPorcentajeActual();
        if (ivaPorcentaje == null || ivaPorcentaje.compareTo(BigDecimal.ZERO) < 0) {
            throw ErrorAplicacionException.validacion("El porcentaje de IVA configurado en el sistema es inválido o no ha sido establecido.");
        }
        ivaPorcentaje = ivaPorcentaje.setScale(2, RoundingMode.HALF_UP);

        List<DetallePedido> detalles = construirDetallesDesdeCarrito();
        Servicio.CalculoMonetarioPedido.CalculoPedido calc = Servicio.CalculoMonetarioPedido.calcularPedido(detalles, tasa);

        Pedidos pedido = new Pedidos();
        pedido.setId_sala(id_sala);
        pedido.setNum_mesa(num_mesa);
        pedido.setSubtotal(calc.subtotalUsd());
        pedido.setIvaPorcentaje(ivaPorcentaje);
        pedido.setIvaMonto(calc.ivaUsd());
        pedido.setTotalDecimal(calc.totalUsd());
        pedido.setTasaCambio(tasa);
        pedido.setSubtotalBs(calc.subtotalVes());
        pedido.setIvaBs(calc.ivaVes());
        pedido.setTotalBs(calc.totalVes());
        pedido.setUsuario(LabelVendedor.getText());
        if (cbMesoneroPedido != null && cbMesoneroPedido.getSelectedItem() instanceof Mesonero m) {
            pedido.setIdMesonero(m.getId());
            pedido.setMesoneroNombre(m.getNombreCompleto());
        } else if (!quitarMesoneroEdicion && idPedidoEdicion > 0 && idMesoneroEdicionOriginal != null) {
            pedido.setIdMesonero(idMesoneroEdicionOriginal);
            pedido.setMesoneroNombre(nombreMesoneroEdicionOriginal);
        }

        return pedidosControlador.actualizarPedidoCompletoConMarcha(
                idPedidoEdicion, pedido, detalles, imprimirComanda, imprimirComandaLocalActual);
    }

    private List<DetallePedido> construirDetallesDesdeCarrito() {
        BigDecimal ivaPorcentaje = getIvaPorcentajeActual();
        if (ivaPorcentaje == null || ivaPorcentaje.compareTo(BigDecimal.ZERO) < 0) {
            throw ErrorAplicacionException.validacion("El porcentaje de IVA configurado en el sistema es inválido o no ha sido establecido.");
        }
        ivaPorcentaje = ivaPorcentaje.setScale(2, RoundingMode.HALF_UP);
        List<DetallePedido> detalles = new ArrayList<>();
        for (int i = 0; i < tableMenu.getRowCount(); i++) {
            DetallePedido detalle = new DetallePedido();
            detalle.setNombre(Tables.valorModelo(tableMenu, i, 1).toString());
            detalle.setCantidad(Integer.parseInt(Tables.valorModelo(tableMenu, i, 2).toString()));
            detalle.setPrecioDecimal(importeMonetario(Tables.valorModelo(tableMenu, i, 3)));
            Object comentario = Tables.valorModelo(tableMenu, i, 5);
            detalle.setComentario(comentario == null ? "" : comentario.toString());

            Object idObj = Tables.valorModelo(tableMenu, i, 0);
            Integer idPlato = null;
            if (idObj != null && !idObj.toString().isBlank()) {
                try {
                    idPlato = Integer.parseInt(idObj.toString().trim());
                } catch (NumberFormatException ignored) {
                }
            }
            detalle.setIdPlato(idPlato);

            Platos plato = idPlato != null ? platosPorId.get(idPlato) : null;
            if (plato == null) {
                for (Platos p : platosPorId.values()) {
                    if (p != null && p.getNombre() != null && p.getNombre().equalsIgnoreCase(detalle.getNombre())) {
                        plato = p;
                        detalle.setIdPlato(p.getId());
                        break;
                    }
                }
            }

            if (plato != null) {
                detalle.setMonedaBase(plato.getMonedaBase());
                detalle.setAplicaIva(plato.isAplicaIva());
                detalle.setPrecioIncluyeIva(plato.getPrecioIncluyeIva());
                detalle.setIvaPorcentaje(plato.isAplicaIva() ? ivaPorcentaje : BigDecimal.ZERO.setScale(2));
            } else {
                String valCelda = String.valueOf(Tables.valorModelo(tableMenu, i, 3)).trim().toUpperCase(java.util.Locale.ROOT);
                if (valCelda.startsWith("BS") || valCelda.contains("BS.")) {
                    detalle.setMonedaBase("VES");
                } else {
                    detalle.setMonedaBase("USD");
                }
                boolean aplica = aplicaIvaEnFila(i);
                detalle.setAplicaIva(aplica);
                detalle.setPrecioIncluyeIva(Boolean.FALSE);
                detalle.setIvaPorcentaje(aplica ? ivaPorcentaje : BigDecimal.ZERO.setScale(2));
            }
            Object cocinaFila = tableMenu.getModel().getColumnCount() > 7 ? Tables.valorModelo(tableMenu, i, 7) : null;
            if (cocinaFila instanceof Boolean bCocina) {
                detalle.setEnviarCocina(bCocina);
            } else if (plato != null) {
                detalle.setEnviarCocina(plato.enviarCocinaEfectivo());
            }
            List<Integer> idsVar = tableMenu.getModel().getColumnCount() > 8
                    ? DialogoSeleccionVariantes.parsearIds(Tables.valorModelo(tableMenu, i, 8))
                    : List.of();
            String textoVar = tableMenu.getModel().getColumnCount() > 9
                    ? java.util.Objects.toString(Tables.valorModelo(tableMenu, i, 9), "").trim()
                    : "";
            if (!idsVar.isEmpty()) {
                detalle.setIdsOpcionesVariantes(idsVar);
            }
            if (!textoVar.isEmpty()) {
                detalle.setVariantes(textoVar);
            }
            detalles.add(detalle);
        }
        return detalles;
    }

    private boolean aplicaIvaEnFila(int fila) {
        if (tableMenu.getModel().getColumnCount() > 6 && Tables.valorModelo(tableMenu, fila, 6) != null) {
            String valor = Tables.valorModelo(tableMenu, fila, 6).toString().toLowerCase(java.util.Locale.ROOT);
            return !(valor.contains("exento") || valor.contains("no") || valor.equals("false") || valor.equals("0"));
        }
        Object idObj = Tables.valorModelo(tableMenu, fila, 0);
        if (idObj != null) {
            try {
                return platoAplicaIvaMap.getOrDefault(Integer.parseInt(idObj.toString()), true);
            } catch (NumberFormatException ignored) {
                // Las líneas sin ID de plato conservan el comportamiento gravado por defecto.
            }
        }
        return true;
    }

    private String fechaActual() {
        return LocalDate.now().toString();
    }

    public static BigDecimal importeMonetario(Object valor) {
        if (valor == null) {
            throw ErrorAplicacionException.validacion("El importe es obligatorio.");
        }
        if (valor instanceof BigDecimal bd) {
            return bd.setScale(2, RoundingMode.HALF_UP);
        }
        String str = String.valueOf(valor).trim();
        if (str.isEmpty()) {
            throw ErrorAplicacionException.validacion("El importe es obligatorio.");
        }
        // Si contiene información adicional como "$ 12.25 (Bs. 450.00)", quedarse con el primer monto
        if (str.contains("(")) {
            str = str.substring(0, str.indexOf('(')).trim();
        }
        // Limpiar etiqueta de producto no clasificado si existe
        str = str.replace("[!]", "").trim();
        // Limpiar prefijos de moneda como $, Bs., Bs
        str = str.replace("Bs.", "").replace("Bs", "").replace("$", "").trim();
        // Aceptar coma decimal convirtiéndola a punto
        str = str.replace(',', '.');
        try {
            BigDecimal importe = new BigDecimal(str);
            if (importe.precision() - importe.scale() > 12) {
                throw new ArithmeticException("El importe excede DECIMAL(14,2).");
            }
            return importe.setScale(2, RoundingMode.HALF_UP);
        } catch (NumberFormatException | ArithmeticException ex) {
            throw ErrorAplicacionException.validacion("Ingresa un importe válido.");
        }
    }

    public static String formatearMontoCelda(BigDecimal monto, String monedaBase, BigDecimal tasa) {
        if (monto == null) {
            return "0.00";
        }
        BigDecimal montoNorm = monto.setScale(2, RoundingMode.HALF_UP);
        boolean tasaValida = tasa != null && tasa.signum() > 0;
        if ("VES".equalsIgnoreCase(monedaBase)) {
            BigDecimal refUsd = tasaValida ? montoNorm.divide(tasa, 2, RoundingMode.HALF_UP) : null;
            return "Bs. " + String.format(java.util.Locale.US, "%.2f", montoNorm)
                    + (refUsd != null ? " ($ " + String.format(java.util.Locale.US, "%.2f", refUsd) + ")" : "");
        } else {
            BigDecimal refBs = tasaValida ? montoNorm.multiply(tasa).setScale(2, RoundingMode.HALF_UP) : null;
            return "$ " + String.format(java.util.Locale.US, "%.2f", montoNorm)
                    + (refBs != null ? " (Bs. " + String.format(java.util.Locale.US, "%.2f", refBs) + ")" : "");
        }
    }

    private String monedaFilaEnCarrito(JTable tabla, int fila) {
        if (tabla == null || fila < 0 || fila >= tabla.getRowCount()) {
            return "USD";
        }
        Object idObj = tabla.getModel().getValueAt(fila, 0);
        if (idObj != null && !idObj.toString().isBlank()) {
            try {
                Platos p = platosPorId.get(Integer.parseInt(idObj.toString().trim()));
                if (p != null && p.getMonedaBase() != null) {
                    return p.getMonedaBase().toUpperCase(java.util.Locale.ROOT);
                }
            } catch (NumberFormatException ignored) {}
        }
        Object celda = tabla.getModel().getValueAt(fila, 3);
        if (celda != null) {
            String s = celda.toString().trim().toUpperCase(java.util.Locale.ROOT);
            if (s.startsWith("BS") || s.contains("BS.")) {
                return "VES";
            }
        }
        return "USD";
    }

    private void cargarPedidoEnPantalla(int id_pedido, boolean permitirFinalizar) {
        cargarPedidoEnPantalla(id_pedido, permitirFinalizar, null);
    }

    private void cargarPedidoEnPantalla(int id_pedido, boolean permitirFinalizar, Runnable alCargar) {
        if (!autorizar(PoliticaAcceso.Accion.CONSULTAR_PEDIDOS_PENDIENTES)) return;
        long version = ++versionPedidoPantalla;
        btnFinalizar.setEnabled(false);
        new PedidoEnPantallaSwingWorker(pedidosControlador, id_pedido,
                resultado -> {
                    if (version != versionPedidoPantalla) return;
                    mostrarPedidoEnPantalla(resultado.getPedido(), resultado.getDetalles());
                    btnFinalizar.setEnabled(permitirFinalizar);
                    btnPdfPedido.setEnabled(!permitirFinalizar);
                    if (btnPrevisualizarPedido != null) {
                        btnPrevisualizarPedido.setEnabled(true);
                    }
                    txtIdHistorialPedido.setText(permitirFinalizar ? "" : String.valueOf(id_pedido));
                    jTabbedPane1.setSelectedIndex(4);
                    if (alCargar != null) alCargar.run();
                }, error -> {
                    if (version == versionPedidoPantalla) {
                        mostrarErrorCargaPedido(error);
                    }
                }).execute();
    }

    private void mostrarPedidoEnPantalla(Pedidos pedido, List<DetallePedido> Listar) {
        ped = pedido;
        BigDecimal tasa = ped.getTasaCambio();
        boolean tasaValida = tasa != null && tasa.signum() > 0;
        boolean esClasificado = tasaValida && Listar != null && !Listar.isEmpty()
                && Listar.stream().allMatch(d -> d.getMonedaBase() != null && d.getAplicaIva() != null && d.getPrecioIncluyeIva() != null);
        Servicio.CalculoMonetarioPedido.CalculoPedido calcPantalla = esClasificado
                ? Servicio.CalculoMonetarioPedido.calcularPedido(Listar, tasa) : null;

        BigDecimal totalBs = calcPantalla != null ? calcPantalla.totalVes() : ped.getTotalBs();
        if (totalBs == null && tasaValida) {
            totalBs = ped.getTotalDecimal().multiply(tasa).setScale(2, RoundingMode.HALF_UP);
        }
        BigDecimal totalBs2Dec = totalBs != null ? totalBs.setScale(2, RoundingMode.HALF_UP) : null;
        BigDecimal totalUsd2Dec = calcPantalla != null ? calcPantalla.totalUsd() : ped.getTotalDecimal().setScale(2, RoundingMode.HALF_UP);

        BigDecimal subtotalUsd = calcPantalla != null ? calcPantalla.subtotalUsd() : (ped.getSubtotal() != null ? ped.getSubtotal().setScale(2, RoundingMode.HALF_UP) : totalUsd2Dec);
        BigDecimal ivaUsd = calcPantalla != null ? calcPantalla.ivaUsd() : (ped.getIvaMonto() != null ? ped.getIvaMonto().setScale(2, RoundingMode.HALF_UP) : BigDecimal.ZERO.setScale(2));
        BigDecimal ivaBs = calcPantalla != null ? calcPantalla.ivaVes() : (ped.getIvaBs() != null
                ? ped.getIvaBs().setScale(2, RoundingMode.HALF_UP)
                : tasaValida ? ivaUsd.multiply(tasa).setScale(2, RoundingMode.HALF_UP) : null);
        BigDecimal ivaPct = ped.getIvaPorcentaje() != null ? ped.getIvaPorcentaje().setScale(2, RoundingMode.HALF_UP) : BigDecimal.ZERO.setScale(2);

        BigDecimal baseImpUsd;
        BigDecimal exentoUsd;
        BigDecimal baseImpBs;
        BigDecimal exentoBs;

        if (calcPantalla != null) {
            baseImpUsd = calcPantalla.baseImponibleUsd();
            exentoUsd = calcPantalla.exentoUsd();
            baseImpBs = calcPantalla.baseImponibleVes();
            exentoBs = calcPantalla.exentoVes();
        } else {
            if (ivaPct.compareTo(BigDecimal.ZERO) > 0 && ivaUsd.compareTo(BigDecimal.ZERO) > 0) {
                baseImpUsd = ivaUsd.multiply(new BigDecimal("100")).divide(ivaPct, 2, RoundingMode.HALF_UP).min(subtotalUsd);
                exentoUsd = subtotalUsd.subtract(baseImpUsd).max(BigDecimal.ZERO);
            } else {
                baseImpUsd = BigDecimal.ZERO.setScale(2);
                exentoUsd = subtotalUsd;
            }
            baseImpBs = tasaValida ? baseImpUsd.multiply(tasa).setScale(2, RoundingMode.HALF_UP) : null;
            exentoBs = tasaValida ? exentoUsd.multiply(tasa).setScale(2, RoundingMode.HALF_UP) : null;
        }

        String totalBsStr = totalBs2Dec != null
                ? String.format(java.util.Locale.US, "%.2f", totalBs2Dec) : "N/D";
        String totalUsdStr = String.format(java.util.Locale.US, "%.2f", totalUsd2Dec);
        String subtotalUsdStr = String.format(java.util.Locale.US, "%.2f", subtotalUsd);
        String ivaUsdStr = String.format(java.util.Locale.US, "%.2f", ivaUsd);
        String ivaBsStr = ivaBs != null ? String.format(java.util.Locale.US, "%.2f", ivaBs) : "N/D";
        String ivaPctStr = String.format(java.util.Locale.US, "%.2f", ivaPct);

        totalFinalizar.setText("USD $ " + totalUsdStr + "  |  Bs. " + totalBsStr);

        StringBuilder tip = new StringBuilder("Subtotal: $ ").append(subtotalUsdStr);
        if (tasaValida && totalBs2Dec != null) {
            BigDecimal subBs = (calcPantalla != null) ? calcPantalla.subtotalVes() : subtotalUsd.multiply(tasa).setScale(2, RoundingMode.HALF_UP);
            tip.append(" (Bs. ").append(String.format(java.util.Locale.US, "%.2f", subBs)).append(")");
        }
        if (baseImpUsd.compareTo(BigDecimal.ZERO) > 0) {
            tip.append(" | Base Imponible: $ ").append(String.format(java.util.Locale.US, "%.2f", baseImpUsd));
            if (baseImpBs != null) {
                tip.append(" (Bs. ").append(String.format(java.util.Locale.US, "%.2f", baseImpBs)).append(")");
            }
        }
        if (exentoUsd.compareTo(BigDecimal.ZERO) > 0) {
            tip.append(" | Exento: $ ").append(String.format(java.util.Locale.US, "%.2f", exentoUsd));
            if (exentoBs != null) {
                tip.append(" (Bs. ").append(String.format(java.util.Locale.US, "%.2f", exentoBs)).append(")");
            }
        }
        if (ivaPct.compareTo(BigDecimal.ZERO) > 0) {
            tip.append(" | IVA (").append(ivaPctStr).append("%): $ ").append(ivaUsdStr);
            if (ivaBsStr != null && !ivaBsStr.equals("N/D")) {
                tip.append(" (Bs. ").append(ivaBsStr).append(")");
            }
        }
        tip.append(" | Total a Pagar (IVA incluido): USD $ ").append(totalUsdStr)
           .append(" | Bs. ").append(totalBsStr);
        totalFinalizar.setToolTipText(tip.toString());

        if (lblDesgloseFiscalFinalizar != null) {
            StringBuilder desc = new StringBuilder();
            if (baseImpUsd.compareTo(BigDecimal.ZERO) > 0) {
                desc.append("Base: $ ").append(String.format(java.util.Locale.US, "%.2f", baseImpUsd));
            }
            if (exentoUsd.compareTo(BigDecimal.ZERO) > 0) {
                if (!desc.isEmpty()) desc.append(" | ");
                desc.append("Exento: $ ").append(String.format(java.util.Locale.US, "%.2f", exentoUsd));
            }
            if (ivaUsd.compareTo(BigDecimal.ZERO) > 0) {
                if (!desc.isEmpty()) desc.append(" | ");
                desc.append("IVA (").append(ivaPctStr).append("%): $ ").append(ivaUsdStr);
            }
            lblDesgloseFiscalFinalizar.setText(desc.toString());
            lblDesgloseFiscalFinalizar.setToolTipText(tip.toString());
        }

        txtFechaHora.setText("" + ped.getFecha());
        txtSalaFinalizar.setText(ped.esPedidoRapido() ? "Para llevar" : String.valueOf(ped.getSala()));
        txtNumMesaFinalizar.setText(ped.esPedidoRapido() ? "—" : String.valueOf(ped.getNum_mesa()));
        jLabel8.setText(ped.esPedidoRapido() ? "Tipo:" : "Sala:");
        jLabel9.setText(ped.esPedidoRapido() ? "Mesa:" : "N° Mesa:");

        if (txtClienteNombreFac != null && txtClienteDocFac != null) {
            String cliNom = ped != null ? ped.getClienteNombre() : null;
            String cliDoc = ped != null ? ped.getClienteDocumento() : null;
            boolean esDefaultNom = cliNom == null || cliNom.isBlank() || "Consumidor Final".equalsIgnoreCase(cliNom.trim());
            boolean esDefaultDoc = cliDoc == null || cliDoc.isBlank() || "V-00000000".equalsIgnoreCase(cliDoc.trim());
            txtClienteNombreFac.setText(esDefaultNom ? "" : cliNom.trim());
            txtClienteDocFac.setText(esDefaultDoc ? "" : cliDoc.trim());
        }

        tasaPagoFac = tasa;
        totalPagoBsFac = totalBs2Dec;
        modeloPagosFac.setRowCount(0);
        boolean finalizado = "FINALIZADO".equalsIgnoreCase(ped.getEstado());
        if (finalizado) {
            if (ped.getPagos() != null && !ped.getPagos().isEmpty()) {
                for (Modelo.PagoPedido pgo : ped.getPagos()) {
                    modeloPagosFac.addRow(new Object[]{pgo.metodo(), pgo.moneda(), pgo.monto().toPlainString()});
                }
            } else if (ped.getMetodoPago() != null && !ped.getMetodoPago().isBlank()) {
                String met = ped.getMetodoPago().toUpperCase(java.util.Locale.ROOT).trim();
                if ("EFECTIVO_USD".equals(met)) {
                    modeloPagosFac.addRow(new Object[]{"EFECTIVO_USD", "USD", totalUsd2Dec.toPlainString()});
                } else if ("MIXTO".equals(met)) {
                    if (ped.getEfectivoUsd() != null && ped.getEfectivoUsd().signum() > 0) {
                        modeloPagosFac.addRow(new Object[]{"EFECTIVO_USD", "USD", ped.getEfectivoUsd().toPlainString()});
                    }
                    if (ped.getEfectivoBs() != null && ped.getEfectivoBs().signum() > 0) {
                        modeloPagosFac.addRow(new Object[]{"EFECTIVO_BS", "VES", ped.getEfectivoBs().toPlainString()});
                    }
                    if (modeloPagosFac.getRowCount() == 0) {
                        modeloPagosFac.addRow(new Object[]{"MIXTO", "VES", totalBs2Dec != null ? totalBs2Dec.toPlainString() : ""});
                    }
                } else {
                    String mon = met.contains("USD") ? "USD" : "VES";
                    String montoStr = "USD".equals(mon) ? totalUsd2Dec.toPlainString() : (totalBs2Dec != null ? totalBs2Dec.toPlainString() : "");
                    modeloPagosFac.addRow(new Object[]{met, mon, montoStr});
                }
            } else {
                modeloPagosFac.addRow(new Object[]{"EFECTIVO_BS", "VES",
                        totalBs2Dec == null ? "" : totalBs2Dec.toPlainString()});
            }
            if (tablaPagosFac != null) tablaPagosFac.setEnabled(false);
            if (btnAgregarPagoFac != null) btnAgregarPagoFac.setEnabled(false);
            if (btnQuitarPagoFac != null) btnQuitarPagoFac.setEnabled(false);
            if (btnCortesiaPedido != null) btnCortesiaPedido.setEnabled(false);
            if (btnAnularFuga != null) btnAnularFuga.setEnabled(false);
            lblAlertaPagosFac.setText("Pedido ya cobrado y finalizado (" + formatearMetodoPagoUI(ped) + ").");
        } else {
            modeloPagosFac.addRow(new Object[]{"Se define al cobrar", "—", "—"});
            if (tablaPagosFac != null) tablaPagosFac.setEnabled(false);
            if (btnAgregarPagoFac != null) btnAgregarPagoFac.setEnabled(false);
            if (btnQuitarPagoFac != null) btnQuitarPagoFac.setEnabled(false);
            if (btnCortesiaPedido != null) btnCortesiaPedido.setEnabled(true);
            if (btnAnularFuga != null) btnAnularFuga.setEnabled(true);
            if (!tasaValida || totalBs2Dec == null) {
                lblAlertaPagosFac.setText("No se puede cobrar: el pedido no tiene tasa/total Bs. válidos guardados en BD.");
            } else {
                lblAlertaPagosFac.setText("Configure los métodos y montos en el diálogo de cobro al pulsar Finalizar.");
            }
        }
        if (btnPreFacturaPedido != null) {
            btnPreFacturaPedido.setEnabled(true);
        }
        actualizarResumenPagosFac();
        if (ped.getSala() != null && ped.getSala().toUpperCase(java.util.Locale.ROOT).contains("BARRA")) {
            txtNumMesaFinalizar.setToolTipText("Puesto N° " + ped.getNum_mesa());
        }
        txtIdPedido.setText("" + ped.getId());
        if (txtMesoneroFinalizar != null) {
            String mNom = ped.getMesoneroNombre();
            txtMesoneroFinalizar.setText((mNom != null && !mNom.isBlank()) ? mNom : "Sin Mesonero Asignado");
        }

        modelo = (DefaultTableModel) tableFinalizar.getModel();
        modelo.setRowCount(0);
        monedaFilaFinalizar.clear();
        Object[] ob = new Object[6];

        for (int i = 0; i < Listar.size(); i++) {
            DetallePedido det = Listar.get(i);
            ob[0] = det.getId();
            ob[1] = det.getNombre()
                    + (det.getVariantes() != null && !det.getVariantes().isBlank()
                            ? " (" + det.getVariantes() + ")" : "");
            ob[2] = det.getCantidad();
            BigDecimal precioUsd;
            BigDecimal subtotalPlatoUsd;
            String precioBs;
            String subtotalBsStr;
            if (calcPantalla != null) {
                Servicio.CalculoMonetarioPedido.CalculoLinea lin = calcPantalla.lineas().get(i);
                subtotalPlatoUsd = lin.subtotalUsd(tasa);
                BigDecimal subNetoBs = lin.subtotalVes();
                precioUsd = subtotalPlatoUsd.divide(BigDecimal.valueOf(det.getCantidad()), 2, RoundingMode.HALF_UP);
                BigDecimal unitBs = subNetoBs.divide(BigDecimal.valueOf(det.getCantidad()), 2, RoundingMode.HALF_UP);
                precioBs = "Bs. " + String.format(java.util.Locale.US, "%.2f", unitBs);
                subtotalBsStr = "Bs. " + String.format(java.util.Locale.US, "%.2f", subNetoBs);
            } else {
                precioUsd = det.getPrecioDecimal().setScale(2, RoundingMode.HALF_UP);
                subtotalPlatoUsd = precioUsd.multiply(BigDecimal.valueOf(det.getCantidad())).setScale(2, RoundingMode.HALF_UP);
                precioBs = tasaValida
                        ? "Bs. " + String.format(java.util.Locale.US, "%.2f", precioUsd.multiply(tasa).setScale(2, RoundingMode.HALF_UP))
                        : "Bs. N/D";
                BigDecimal subBs = tasaValida ? subtotalPlatoUsd.multiply(tasa).setScale(2, RoundingMode.HALF_UP) : null;
                subtotalBsStr = subBs != null ? "Bs. " + String.format(java.util.Locale.US, "%.2f", subBs) : "Bs. N/D";
            }
            ob[3] = "$ " + String.format(java.util.Locale.US, "%.2f", precioUsd) + " (" + precioBs + ")";
            ob[4] = "$ " + String.format(java.util.Locale.US, "%.2f", subtotalPlatoUsd) + " (" + subtotalBsStr + ")";
            ob[5] = det.getComentario();
            modelo.addRow(ob);
            monedaFilaFinalizar.put(modelo.getRowCount() - 1, ub(det.getMonedaBase()));
        }
        java.util.List<String> monedasFin = new java.util.ArrayList<>();
        for (Modelo.DetallePedido det : Listar) {
            monedasFin.add(det.getMonedaBase());
        }
        Tables.fijarCabeceraMoneda(tableFinalizar, 3, monedasFin);
        Tables.fijarCabeceraMoneda(tableFinalizar, 4, monedasFin);
        colorHeader(tableFinalizar);
    }

    private void mostrarErrorCargaPedido(Throwable error) {
        String mensaje = error instanceof ErrorAplicacionException
                ? error.getMessage()
                : "No se pudo cargar el pedido. El detalle quedó registrado.";
        JOptionPane.showMessageDialog(this, mensaje, "Error al cargar pedido", JOptionPane.ERROR_MESSAGE);
    }

    public Modelo.PreferenciasTablaDao crearPreferenciasTablaActivo() {
        if (adaptadorOperacionHttp != null) {
            return new Modelo.PreferenciasTablaDao(
                    adaptadorOperacionHttp::cargarPreferenciaTabla,
                    adaptadorOperacionHttp::guardarPreferenciaTabla);
        }
        if (adaptadorConfigHttp != null) {
            return null;
        }
        try {
            return new Modelo.PreferenciasTablaDao();
        } catch (RuntimeException ex) {
            return null;
        }
    }

    public List<Mesonero> listarMesonerosActivos() {
        if (adaptadorOperacionHttp != null) {
            return adaptadorOperacionHttp.listarMesonerosActivos().stream()
                    .map(m -> new Mesonero(m.id(), m.nombre(), m.cedula(), "", m.activo(), false))
                    .toList();
        }
        return mesoneroDao.listarActivos();
    }

    private Modelo.ClienteRepositorio repositorioClientesActivo() {
        return clienteRepositorioRemoto != null ? clienteRepositorioRemoto : clienteDao;
    }

    private static Modelo.ClienteRepositorio crearClienteRepositorioRemoto(
            com.restaurante.swing.cliente.AdaptadorOperacionHttp adaptador) {
        return new Modelo.ClienteRepositorio() {
            @Override
            public boolean guardarOActualizar(Modelo.Cliente cliente) {
                throw new UnsupportedOperationException("El registro de clientes ocurre vía backend al facturar.");
            }

            @Override
            public List<Modelo.Cliente> buscarClientes(String criterio) {
                return adaptador.buscarClientes(criterio).stream().map(dto -> {
                    Modelo.Cliente c = new Modelo.Cliente(dto.id(), dto.documento(), dto.nombre(), dto.telefono(), dto.direccion());
                    c.setCreadoEn(dto.creadoEn());
                    c.setTotalFacturas(dto.totalFacturas());
                    c.setTotalGastadoDolares(dto.totalGastadoDolares());
                    c.setTotalGastadoBs(dto.totalGastadoBs());
                    return c;
                }).toList();
            }

            @Override
            public Modelo.Cliente buscarPorDocumento(String documento) {
                return buscarClientes(documento).stream()
                        .filter(c -> c.getDocumento() != null && c.getDocumento().equalsIgnoreCase(documento))
                        .findFirst().orElse(null);
            }

            @Override
            public List<Pedidos> listarFacturasCliente(String criterio) {
                return mapearFacturasCliente(adaptador.listarFacturasCliente(criterio));
            }

            @Override
            public List<Pedidos> listarFacturasRecientesDelDia() {
                return mapearFacturasCliente(adaptador.listarFacturasRecientesDelDia());
            }

            @Override
            public Modelo.EstadisticasDashboard obtenerEstadisticasDashboard() {
                var dto = adaptador.obtenerDashboardGerencial();
                Modelo.EstadisticasDashboard stats = new Modelo.EstadisticasDashboard();
                stats.setVentasHoyDolares(dto.ventasHoyDolares());
                stats.setVentasHoyBs(dto.ventasHoyBs());
                stats.setCortesiasHoyUsd(dto.cortesiasHoyUsd());
                stats.setCortesiasHoyBs(dto.cortesiasHoyBs());
                stats.setPedidosHoy(dto.pedidosHoy());
                stats.setVentasHistoricasDolares(dto.ventasHistoricasDolares());
                stats.setVentasHistoricasBs(dto.ventasHistoricasBs());
                stats.setCortesiasHistoricasUsd(dto.cortesiasHistoricasUsd());
                stats.setCortesiasHistoricasBs(dto.cortesiasHistoricasBs());
                stats.setPedidosHistoricos(dto.pedidosHistoricos());
                stats.setTotalClientes(dto.totalClientes());
                stats.setMesasOcupadasActuales(dto.mesasOcupadasActuales());
                stats.setTopPlatos(mapearItemsEstadistica(dto.topPlatos()));
                stats.setTopSalas(mapearItemsEstadistica(dto.topSalas()));
                stats.setEstadisticasMesoneros(mapearItemsEstadistica(dto.estadisticasMesoneros()));
                stats.setPagosPorMetodoHoy(mapearItemsEstadistica(dto.pagosPorMetodoHoy()));
                return stats;
            }
        };
    }

    private static List<Pedidos> mapearFacturasCliente(List<com.restaurante.shared.dto.FacturaClienteDto> lista) {
        return lista.stream().map(f -> {
            Pedidos p = new Pedidos();
            p.setId(f.id());
            p.setFecha(f.fecha());
            p.setSala(f.sala());
            p.setNum_mesa(f.numMesa());
            p.setTipoPedido(f.pedidoRapido() ? "RAPIDO" : "MESA");
            p.setTotalDecimal(f.totalUsd());
            p.setTotalBs(f.totalBs());
            p.setUsuario(f.usuario());
            p.setEstado(f.estado());
            return p;
        }).toList();
    }

    private static List<Modelo.EstadisticasDashboard.ItemEstadistica> mapearItemsEstadistica(
            List<com.restaurante.shared.dto.ItemEstadisticaDto> items) {
        return items.stream()
                .map(i -> new Modelo.EstadisticasDashboard.ItemEstadistica(
                        i.nombre(), i.cantidad(), i.totalDolares(), i.totalBs()))
                .toList();
    }

    private static Modelo.CierreCaja mapearResumenVentasRemoto(
            com.restaurante.shared.dto.ResumenVentasDto dto, String usuarioEmisor) {
        Modelo.CierreCaja c = new Modelo.CierreCaja();
        c.setTipo(Modelo.CierreCaja.TipoCierre.RESUMEN);
        c.setFecha(dto.fechaDesde());
        c.setUsuarioEmisor(usuarioEmisor != null ? usuarioEmisor : "Sistema");
        c.setTotalVentasUsd(dto.totalUsd());
        c.setTotalVentasBs(dto.totalBs());
        c.setPedidosFinalizados(dto.pedidosFinalizados());
        c.setTasaCambioReferencia(dto.tasaCambioReferencia());
        List<Modelo.CierreCaja.ResumenMetodoPago> metodos = new ArrayList<>();
        for (var m : dto.desgloseMetodos()) {
            metodos.add(new Modelo.CierreCaja.ResumenMetodoPago(
                    m.metodo(), m.cantidad(), m.totalUsd(), m.totalBs()));
        }
        c.setDesgloseMetodos(metodos);
        return c;
    }

    private void exportarCatalogoPlatosPdfAsync(javax.swing.JButton boton) {
        if (boton != null) boton.setEnabled(false);
        final String usr = getNombreUsuarioActual();
        Servicio.ConcurrenciaServicio.ejecutarAsync(
                () -> {
                    List<Platos> lista = platosControlador.listarPorFecha("", "");
                    Config cfg = obtenerEmpresaOffEdt();
                    java.nio.file.Path pdf = new Servicio.GeneradorPdfReportesOperativos()
                            .generarCatalogoPlatos(lista, cfg, usr);
                    abrirPdfOEnvolver(pdf);
                    return pdf;
                },
                pdf -> {
                    if (boton != null) boton.setEnabled(true);
                    mostrarAvisoEnBanda("PDF del catálogo generado: " + pdf.getFileName());
                    JOptionPane.showMessageDialog(this,
                            "PDF del catálogo generado en:\n" + pdf.toAbsolutePath(),
                            "Catálogo PDF", JOptionPane.INFORMATION_MESSAGE);
                },
                ex -> {
                    if (boton != null) boton.setEnabled(true);
                    JOptionPane.showMessageDialog(this,
                            "No se pudo generar el PDF del catálogo: " + mensajeError(ex),
                            "Error", JOptionPane.ERROR_MESSAGE);
                }
        );
    }

    private void exportarInformeDashboardPdfAsync(javax.swing.JButton boton) {
        if (boton != null) boton.setEnabled(false);
        final String usr = getNombreUsuarioActual();
        Servicio.ConcurrenciaServicio.ejecutarAsync(
                () -> {
                    Modelo.EstadisticasDashboard stats = repositorioClientesActivo().obtenerEstadisticasDashboard();
                    Config cfg = obtenerEmpresaOffEdt();
                    java.nio.file.Path pdf = new Servicio.GeneradorPdfReportesOperativos()
                            .generarInformeDashboard(stats, cfg, usr);
                    abrirPdfOEnvolver(pdf);
                    return pdf;
                },
                pdf -> {
                    if (boton != null) boton.setEnabled(true);
                    mostrarAvisoEnBanda("Informe PDF del Dashboard generado: " + pdf.getFileName());
                    JOptionPane.showMessageDialog(this,
                            "Informe PDF del Dashboard generado en:\n" + pdf.toAbsolutePath(),
                            "Informe Dashboard PDF", JOptionPane.INFORMATION_MESSAGE);
                },
                ex -> {
                    if (boton != null) boton.setEnabled(true);
                    JOptionPane.showMessageDialog(this,
                            "No se pudo generar el informe PDF del Dashboard: " + mensajeError(ex),
                            "Error", JOptionPane.ERROR_MESSAGE);
                }
        );
    }

    private javax.swing.JPanel crearPanelInformes() {
        javax.swing.JPanel pnl = new javax.swing.JPanel();
        pnl.setLayout(new javax.swing.BoxLayout(pnl, javax.swing.BoxLayout.Y_AXIS));
        pnl.setBorder(javax.swing.BorderFactory.createEmptyBorder(14, 14, 14, 14));

        javax.swing.JLabel lblDesc = new javax.swing.JLabel(
                "Genere el informe en el backend (CSV/PDF) y guárdelo o imprímalo. La emisión queda registrada.");
        pnl.add(lblDesc);
        pnl.add(javax.swing.Box.createVerticalStrut(12));

        selTipoInforme = new javax.swing.JComboBox<>();
        javax.swing.JComboBox<String> selTipo = selTipoInforme;
        selTipo.setName("selTipoInforme");
        for (com.restaurante.shared.dto.TipoInforme tipo : com.restaurante.shared.dto.TipoInforme.values()) {
            selTipo.addItem(tipo.titulo());
        }
        agregarFilaInforme(pnl, "Informe:", selTipo);

        selPeriodoInforme = new javax.swing.JComboBox<>(
                new String[]{"Hoy", "Ayer", "Últimos 7 días", "Últimos 30 días", "Personalizado"});
        javax.swing.JComboBox<String> selPeriodo = selPeriodoInforme;
        selPeriodo.setName("selPeriodoInforme");
        agregarFilaInforme(pnl, "Período:", selPeriodo);

        String hoyIso = java.time.LocalDate.now().toString();
        txtDesdeInforme = new javax.swing.JTextField(hoyIso, 12);
        javax.swing.JTextField txtDesde = txtDesdeInforme;
        txtDesde.setName("txtDesdeInforme");
        txtDesde.setEnabled(false);
        agregarFilaInforme(pnl, "Desde (AAAA-MM-DD):", txtDesde);
        txtHastaInforme = new javax.swing.JTextField(hoyIso, 12);
        javax.swing.JTextField txtHasta = txtHastaInforme;
        txtHasta.setName("txtHastaInforme");
        txtHasta.setEnabled(false);
        agregarFilaInforme(pnl, "Hasta (AAAA-MM-DD):", txtHasta);
        selPeriodo.addActionListener(e -> {
            boolean personalizado = selPeriodo.getSelectedIndex() == 4;
            txtDesde.setEnabled(personalizado);
            txtHasta.setEnabled(personalizado);
        });

        selFormatoInforme = new javax.swing.JComboBox<>(new String[]{"CSV (Excel)", "PDF"});
        javax.swing.JComboBox<String> selFormato = selFormatoInforme;
        selFormato.setName("selFormatoInforme");
        agregarFilaInforme(pnl, "Formato:", selFormato);

        selImpresoraInforme = new javax.swing.JComboBox<>();
        javax.swing.JComboBox<String> selImpresora = selImpresoraInforme;
        selImpresora.setName("selImpresoraInforme");
        try {
            for (String impresora : Servicio.ServicioImpresionTicket.listarImpresorasDisponibles()) {
                selImpresora.addItem(impresora);
            }
        } catch (RuntimeException ignored) {
            // Sin impresoras detectadas: imprimir caerá al diálogo de guardar.
        }
        agregarFilaInforme(pnl, "Impresora (PDF):", selImpresora);

        btnDescargarInforme = new javax.swing.JButton("Descargar informe");
        javax.swing.JButton btnDescargar = btnDescargarInforme;
        btnDescargar.setName("btnDescargarInforme");
        btnDescargar.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 13));
        btnDescargar.setPreferredSize(new java.awt.Dimension(200, 40));
        btnDescargar.setMaximumSize(new java.awt.Dimension(220, 40));
        btnDescargar.addActionListener(e -> emitirInformeSwing(false, selTipo, selPeriodo,
                txtDesde, txtHasta, selFormato, selImpresora, btnDescargar));
        pnl.add(btnDescargar);
        pnl.add(javax.swing.Box.createVerticalStrut(8));

        btnImprimirInforme = new javax.swing.JButton("Imprimir PDF");
        javax.swing.JButton btnImprimir = btnImprimirInforme;
        btnImprimir.setName("btnImprimirInforme");
        btnImprimir.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 13));
        btnImprimir.setPreferredSize(new java.awt.Dimension(200, 40));
        btnImprimir.setMaximumSize(new java.awt.Dimension(220, 40));
        btnImprimir.addActionListener(e -> emitirInformeSwing(true, selTipo, selPeriodo,
                txtDesde, txtHasta, selFormato, selImpresora, btnImprimir));
        pnl.add(btnImprimir);
        return pnl;
    }

    private static void agregarFilaInforme(javax.swing.JPanel pnl, String etiqueta, javax.swing.JComponent campo) {
        javax.swing.JPanel fila = new javax.swing.JPanel(new java.awt.BorderLayout(8, 0));
        fila.setMaximumSize(new java.awt.Dimension(560, 34));
        javax.swing.JLabel lbl = new javax.swing.JLabel(etiqueta);
        lbl.setPreferredSize(new java.awt.Dimension(170, 28));
        fila.add(lbl, java.awt.BorderLayout.WEST);
        fila.add(campo, java.awt.BorderLayout.CENTER);
        pnl.add(fila);
        pnl.add(javax.swing.Box.createVerticalStrut(8));
    }

    private void emitirInformeSwing(boolean imprimir,
            javax.swing.JComboBox<String> selTipo, javax.swing.JComboBox<String> selPeriodo,
            javax.swing.JTextField txtDesde, javax.swing.JTextField txtHasta,
            javax.swing.JComboBox<String> selFormato, javax.swing.JComboBox<String> selImpresora,
            javax.swing.JButton boton) {
        if (adaptadorOperacionHttp == null) {
            JOptionPane.showMessageDialog(this, "Los informes se emiten desde el backend (modo remoto).",
                    "Informes", JOptionPane.WARNING_MESSAGE);
            return;
        }
        com.restaurante.shared.dto.TipoInforme tipo = com.restaurante.shared.dto.TipoInforme.values()[selTipo.getSelectedIndex()];
        java.time.LocalDate hoy = java.time.LocalDate.now();
        java.time.LocalDate desde;
        java.time.LocalDate hasta;
        try {
            switch (selPeriodo.getSelectedIndex()) {
                case 1 -> { desde = hoy.minusDays(1); hasta = desde; }
                case 2 -> { desde = hoy.minusDays(6); hasta = hoy; }
                case 3 -> { desde = hoy.minusDays(29); hasta = hoy; }
                case 4 -> {
                    desde = java.time.LocalDate.parse(txtDesde.getText().trim());
                    hasta = java.time.LocalDate.parse(txtHasta.getText().trim());
                }
                default -> { desde = hoy; hasta = hoy; }
            }
        } catch (RuntimeException ex) {
            JOptionPane.showMessageDialog(this, "Fechas inválidas (use AAAA-MM-DD).",
                    "Informes", JOptionPane.ERROR_MESSAGE);
            return;
        }
        com.restaurante.shared.dto.FormatoInforme formato = imprimir
                ? com.restaurante.shared.dto.FormatoInforme.PDF
                : (selFormato.getSelectedIndex() == 1
                        ? com.restaurante.shared.dto.FormatoInforme.PDF
                        : com.restaurante.shared.dto.FormatoInforme.CSV);
        com.restaurante.shared.dto.SolicitudInformeDto solicitud;
        try {
            solicitud = new com.restaurante.shared.dto.SolicitudInformeDto(tipo, desde, hasta, formato);
        } catch (RuntimeException ex) {
            JOptionPane.showMessageDialog(this, mensajeError(ex), "Informes", JOptionPane.ERROR_MESSAGE);
            return;
        }
        java.nio.file.Path destino = null;
        if (!imprimir) {
            javax.swing.JFileChooser chooser = new javax.swing.JFileChooser();
            chooser.setDialogTitle("Guardar informe");
            chooser.setSelectedFile(new java.io.File(solicitud.nombreArchivo()));
            if (chooser.showSaveDialog(this) != javax.swing.JFileChooser.APPROVE_OPTION) {
                return;
            }
            destino = chooser.getSelectedFile().toPath();
        }
        String impresora = selImpresora.getSelectedItem() == null ? null : selImpresora.getSelectedItem().toString();
        boton.setEnabled(false);
        final java.nio.file.Path destinoFinal = destino;
        Servicio.ConcurrenciaServicio.ejecutarAsync(
                () -> {
                    try {
                        var informe = adaptadorOperacionHttp.descargarInforme(solicitud);
                        java.nio.file.Path temporal = null;
                        if (imprimir) {
                            temporal = java.nio.file.Files.createTempFile("informe-", ".pdf");
                            java.nio.file.Files.write(temporal, informe.contenido());
                            boolean impreso = impresora != null && !impresora.isBlank()
                                    && Servicio.ServicioImpresionTicket.imprimirDirectoJavaSpooler(temporal, impresora);
                            return new Object[]{temporal, impreso};
                        }
                        java.nio.file.Files.write(destinoFinal, informe.contenido());
                        return new Object[]{destinoFinal, true};
                    } catch (java.io.IOException ex) {
                        throw new java.io.UncheckedIOException("No se pudo escribir el informe", ex);
                    }
                },
                resultado -> {
                    boton.setEnabled(true);
                    java.nio.file.Path ruta = (java.nio.file.Path) resultado[0];
                    boolean ok = (Boolean) resultado[1];
                    if (imprimir && !ok) {
                        JOptionPane.showMessageDialog(this,
                                "La impresora no aceptó el PDF. Puede abrir el archivo generado:\n" + ruta.toAbsolutePath(),
                                "Informes", JOptionPane.WARNING_MESSAGE);
                        abrirPdfOEnvolver(ruta);
                    } else {
                        mostrarAvisoEnBanda("Informe generado: " + ruta.getFileName());
                        JOptionPane.showMessageDialog(this, "Informe generado en:\n" + ruta.toAbsolutePath(),
                                "Informes", JOptionPane.INFORMATION_MESSAGE);
                    }
                },
                ex -> {
                    boton.setEnabled(true);
                    JOptionPane.showMessageDialog(this, "No se pudo emitir el informe: " + mensajeError(ex),
                            "Informes", JOptionPane.ERROR_MESSAGE);
                }
        );
    }

    private static void abrirPdfOEnvolver(java.nio.file.Path pdf) {
        try {
            Servicio.ServicioImpresionTicket.abrirVisor(pdf);
        } catch (java.io.IOException ex) {
            throw new java.io.UncheckedIOException("No se pudo abrir el visor de PDF", ex);
        }
    }

    private static String escapeHtml(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }

}
