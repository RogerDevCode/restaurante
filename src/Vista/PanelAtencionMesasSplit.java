package Vista;

import Controlador.PedidosControlador;
import Controlador.PlatosControlador;
import Controlador.SalasControlador;
import Modelo.DetallePedido;
import Modelo.ErrorAplicacionException;
import Modelo.Mesonero;
import Modelo.MesoneroDao;
import Modelo.Pedidos;
import Modelo.Platos;
import Modelo.VariantesPlatoDao;
import Servicio.PoliticaAcceso;
import Modelo.Salas;
import Servicio.ServicioMesa;
import Servicio.ServicioMesoneroNombre;
import Servicio.CalculoMonetarioPedido;

import com.restaurante.shared.dto.GrupoVarianteDto;
import com.restaurante.shared.dto.OpcionVarianteDto;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.ActionEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.swing.AbstractAction;
import javax.swing.ActionMap;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.DefaultListCellRenderer;
import javax.swing.ImageIcon;
import javax.swing.InputMap;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JRadioButton;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.border.TitledBorder;
import javax.swing.table.DefaultTableModel;

/**
 * Opción C: Pantalla dividida de alta productividad (Floreant POS style).
 *
 * Panel panorámico donde no se alternan pestañas:
 * - Izquierda (42%): Selector de salas y grilla interactiva de mesas con códigos (P-1, T-2) y estado en vivo.
 * - Derecha (58%): Comanda activa, catálogo de platos rápido, ajuste de cantidades, total y acciones (cocina/cobro).
 *
 * 100% compatible con los controladores existentes y la persistencia en MySQL.
 */
public class PanelAtencionMesasSplit extends JPanel {

    private final Sistema sistema;
    private final SalasControlador salasControlador;
    private final PlatosControlador platosControlador;
    private final PedidosControlador pedidosControlador;
    private final PoliticaAcceso politicaAcceso;
    private final Modelo.ConfiguracionRepositorio configRepo;

    // Cache de salas y prefijos
    private List<Salas> salasCache = new ArrayList<>();
    private Map<Integer, String> prefijosPorSala = new HashMap<>();

    // Estado de la mesa actualmente seleccionada en el split
    private int idSalaSeleccionada = 0;
    private String nombreSalaSeleccionada = "";
    private int cantMesasSalaSeleccionada = 0;
    private boolean salaSeleccionadaEsBarra = false;
    private int numMesaSeleccionada = 0;
    private int idPedidoActivo = -1; // -1 si es nueva comanda, >0 si es pedido pendiente existente
    private String codigoMesaSeleccionada = "";
    private Integer idMesoneroOriginal = null;
    private String nombreMesoneroOriginal = null;
    private boolean mesoneroQuitadoExplicito = false;
    private boolean sincronizandoComandaProgramaticamente = false;
    private final java.util.concurrent.atomic.AtomicLong tokenRevisionMesas = new java.util.concurrent.atomic.AtomicLong(0);
    private final java.util.concurrent.atomic.AtomicLong tokenRevisionPedido = new java.util.concurrent.atomic.AtomicLong(0);
    private final java.util.concurrent.atomic.AtomicLong tokenCargaMesoneros = new java.util.concurrent.atomic.AtomicLong(0);
    private final java.util.concurrent.atomic.AtomicLong tokenActualizarSalas = new java.util.concurrent.atomic.AtomicLong(0);
    private final java.util.concurrent.atomic.AtomicLong tokenPreseleccionMesonero = new java.util.concurrent.atomic.AtomicLong(0);
    private final java.util.concurrent.atomic.AtomicLong tokenFiltroPlatos = new java.util.concurrent.atomic.AtomicLong(0);

    // Componentes lado izquierdo (Salas y Mesas)
    private JPanel panelTabsSalas;
    private JPanel panelGrillaMesas;
    private JScrollPane scrollMesas;
    private JLabel lblEstadoSalas;
    private JButton btnRefrescarMesas;
    private JProgressBar progressRefrescoMesas;

    // Componentes lado derecho (Catálogo y Comanda)
    private JLabel lblCabeceraMesa;
    private JButton btnAtajosSplit;
    private JTextField txtBuscarPlato;
    private javax.swing.Timer timerDebounceBuscarSplit;
    private boolean filtroSplitPendiente;
    private boolean filtroSplitEnCurso;
    private boolean agregarAlCompletarFiltroSplit;
    private JTable tblCatalogoPlatos;
    private DefaultTableModel modeloCatalogoPlatos;
    private final Map<Integer, Platos> platosPorId = new HashMap<>();
    private JTable tblCarrito;
    private DefaultTableModel modeloCarrito;
    private JLabel lblTotalUsd;
    private JLabel lblTotalBs;
    private JComboBox<Object> cbMesonero;
    private JButton btnMenosCant;
    private JButton btnMasCant;
    private JTextField txtCantManual;
    private JButton btnEnviarCocina;
    private JButton btnPreFactura;
    private JButton btnCobrar;
    private JButton btnOperacionesMesa;
    private JButton btnCortesia;
    private JButton btnFuga;
    private JButton btnLimpiar;
    private JPanel wrapBtnLimpiar;
    private JPanel wrapBtnEnviarCocina;
    private JPanel wrapBtnPreFactura;
    private JPanel wrapBtnCobrar;
    private JPanel wrapBtnCortesia;
    private JPanel wrapBtnFuga;
    private JButton btnLimpiarBuscar;
    private JCheckBox chkImprimirComanda;
    private ImageIcon iconoMesaSplit;
    private JCheckBox chkFiltroRapidoSplit;
    private Integer desplazarAPlatoIdSplit = null;
    private final Map<Integer, DetallePedido> detallesExistentesCarrito = new HashMap<>();
    /** True mientras el carrito muestra una cuenta persistida cargada (R8: distinguir «vaciado por el usuario» de «nunca cargado»). */
    private boolean carritoDesdePersistido;
    /** Snapshot inmutable de cantidades persistidas al cargar el pedido, por clave (idPlato|variantes). */
    private final Map<String, Integer> cantidadesPersistidasPorClave = new java.util.LinkedHashMap<>();
    /** Ancho objetivo por tarjeta (botón 120 + gaps): la grilla ajusta columnas al viewport. */
    private static final int ANCHO_TARJETA_MESA_OBJETIVO = 135;
    private JSplitPane splitPrincipal;
    private JSplitPane splitDerecho;
    private JPanel contenedorSplitDerecho;
    private JScrollPane scrollSplitDerecho;
    private final List<JPanel> wrappersBotonesEscala = new ArrayList<>();
    private JPanel pnlCabeceraSplit;
    private JPanel pnlAccionesSplit;
    private Map<Integer, Integer> ultimosEstadosMesas;
    private Map<Integer, String> ultimosMesonerosMesas;
    private Map<Integer, Modelo.PedidosRepositorio.InfoMesaResumen> ultimosDetallesMesas;
    private Map<Integer, com.restaurante.shared.dto.MesaUnidaDto> ultimasMesasUnidas = Collections.emptyMap();
    private List<com.restaurante.shared.dto.MesaUnidaDto> ultimasAnexasPedidoActivo = Collections.emptyList();
    private java.util.Set<Integer> ultimasMesasPorLimpiar = Collections.emptySet();
    private Map<Integer, Long> ultimasPreFacturasActivas = Collections.emptyMap();
    private Map<Integer, String> ultimosAliasActivos = Collections.emptyMap();
    private volatile int umbralAlertaEsperaMin = 45;
    private volatile int umbralAlertaCuentaMin = 15;
    private final Runnable escalaListener = this::aplicarEscalaTexto;
    private boolean escalaListenerRegistrado;

    public PanelAtencionMesasSplit(
            Sistema sistema,
            SalasControlador salasControlador,
            PlatosControlador platosControlador,
            PedidosControlador pedidosControlador,
            PoliticaAcceso politicaAcceso
    ) {
        this(sistema, salasControlador, platosControlador, pedidosControlador, politicaAcceso,
                sistema != null ? sistema.obtenerRepositorioConfiguracion() : new Modelo.ConfiguracionSistemaDao());
    }

    public PanelAtencionMesasSplit(
            Sistema sistema,
            SalasControlador salasControlador,
            PlatosControlador platosControlador,
            PedidosControlador pedidosControlador,
            PoliticaAcceso politicaAcceso,
            Modelo.ConfiguracionRepositorio configRepo
    ) {
        this.sistema = sistema;
        this.salasControlador = salasControlador;
        this.platosControlador = platosControlador;
        this.pedidosControlador = pedidosControlador;
        this.politicaAcceso = politicaAcceso;
        this.configRepo = configRepo != null ? configRepo : new Modelo.ConfiguracionSistemaDao();

        initUI();
        configurarAtajosTeclado();
    }

    private void initUI() {
        setLayout(new BorderLayout());
        setBackground(Color.WHITE);

        splitPrincipal = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT);
        // El divisor se ubica cuando el Split ya tiene ancho real (ver asegurarVistaInicial/ajustarDivisorPrincipal).
        splitPrincipal.setResizeWeight(0.42);
        splitPrincipal.setContinuousLayout(true);
        splitPrincipal.setBorder(null);

        // --- Panel Izquierdo: Salas y Mesas ---
        JPanel pnlIzquierdo = new JPanel(new BorderLayout(0, 6));
        pnlIzquierdo.setBackground(new Color(245, 247, 250));
        pnlIzquierdo.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 4));
        pnlIzquierdo.setMinimumSize(new Dimension(290, 200));

        // Selector de salas en dos columnas: mantiene los nombres visibles sin
        // obligar a recorrer una tira horizontal de pestañas.
        JPanel pnlNorteSalas = new JPanel(new BorderLayout());
        pnlNorteSalas.setOpaque(false);

        JLabel lblTituloSeccion = new JLabel(" MAPA DE MESAS (1 Clic)");
        lblTituloSeccion.setFont(new Font("Segoe UI", Font.BOLD, 13));
        lblTituloSeccion.setForeground(new Color(0, 102, 102));
        pnlNorteSalas.add(lblTituloSeccion, BorderLayout.NORTH);

        panelTabsSalas = new JPanel(new GridLayout(0, 2, 6, 4));
        panelTabsSalas.setOpaque(false);
        JScrollPane scrollTabs = new JScrollPane(panelTabsSalas,
                JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scrollTabs.setBorder(null);
        scrollTabs.setOpaque(false);
        scrollTabs.getViewport().setOpaque(false);
        scrollTabs.setPreferredSize(new Dimension(320, 68));
        pnlNorteSalas.add(scrollTabs, BorderLayout.CENTER);

        pnlIzquierdo.add(pnlNorteSalas, BorderLayout.NORTH);

        // Grilla de mesas top-aligned (evita que 1 sola fila se estire verticalmente)
        panelGrillaMesas = new JPanel(new GridLayout(0, 4, 6, 6));
        panelGrillaMesas.setBackground(Color.WHITE);
        panelGrillaMesas.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        JPanel pnlContenedorMesas = new JPanel(new BorderLayout());
        pnlContenedorMesas.setBackground(Color.WHITE);
        pnlContenedorMesas.add(panelGrillaMesas, BorderLayout.NORTH);

        scrollMesas = new JScrollPane(pnlContenedorMesas,
                JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
                JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scrollMesas.setBorder(BorderFactory.createLineBorder(new Color(220, 224, 230), 1));
        scrollMesas.setPreferredSize(new Dimension(260, 220));
        scrollMesas.setMinimumSize(new Dimension(180, 120));
        scrollMesas.getVerticalScrollBar().setUnitIncrement(16);
        scrollMesas.getViewport().addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override
            public void componentResized(java.awt.event.ComponentEvent e) {
                ajustarColumnasGrillaMesas();
            }
        });
        pnlIzquierdo.add(scrollMesas, BorderLayout.CENTER);

        // Footer izquierdo: leyenda, estado de sala en ancho completo y botón de refresco apilados (evita recorte a 1024x600)
        JPanel pnlSurSalas = new JPanel();
        pnlSurSalas.setLayout(new BoxLayout(pnlSurSalas, BoxLayout.Y_AXIS));
        pnlSurSalas.setOpaque(false);
        pnlSurSalas.add(crearLeyendaMini());

        lblEstadoSalas = new JLabel("Seleccione una mesa para atender");
        lblEstadoSalas.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        lblEstadoSalas.setForeground(new Color(100, 100, 100));
        JPanel pnlEstadoWrap = new JPanel(new BorderLayout());
        pnlEstadoWrap.setOpaque(false);
        pnlEstadoWrap.setBorder(BorderFactory.createEmptyBorder(2, 0, 2, 0));
        pnlEstadoWrap.add(lblEstadoSalas, BorderLayout.CENTER);
        pnlSurSalas.add(pnlEstadoWrap);

        progressRefrescoMesas = new JProgressBar();
        progressRefrescoMesas.setIndeterminate(true);
        progressRefrescoMesas.getAccessibleContext().setAccessibleName("Actualizando mesas");
        progressRefrescoMesas.setPreferredSize(new Dimension(50, 14));
        progressRefrescoMesas.setVisible(false);

        btnRefrescarMesas = new JButton("Actualizar [F5]");
        btnRefrescarMesas.setFont(new Font("Segoe UI", Font.BOLD, 11));
        IconosSistema.aplicarAdaptativo(btnRefrescarMesas, IconosSistema.Tipo.REFRESCAR, 16);
        btnRefrescarMesas.setCursor(new Cursor(Cursor.HAND_CURSOR));
        btnRefrescarMesas.setToolTipText("Recargar el estado de las mesas de la sala (Atajo: F5)");
        btnRefrescarMesas.addActionListener(e -> refrescarMesasSalaActual());
        AjusteTextoUi.ajustarBotonAlTexto(btnRefrescarMesas, 120, 34);

        JPanel pnlSurEste = new JPanel(new FlowLayout(FlowLayout.CENTER, 4, 0));
        pnlSurEste.setOpaque(false);
        pnlSurEste.add(progressRefrescoMesas);
        pnlSurEste.add(btnRefrescarMesas);
        pnlSurSalas.add(pnlSurEste);

        pnlIzquierdo.add(pnlSurSalas, BorderLayout.SOUTH);

        // --- Panel Derecho: Comanda de la Mesa y Catálogo de Platos ---
        JPanel pnlDerecho = new JPanel(new BorderLayout(0, 6));
        pnlDerecho.setBackground(Color.WHITE);
        pnlDerecho.setBorder(BorderFactory.createEmptyBorder(6, 4, 6, 6));
        pnlDerecho.setMinimumSize(new Dimension(260, 200));

        // Cabecera de la mesa seleccionada
        JPanel pnlCabecera = new JPanel(new WrapLayout(FlowLayout.LEFT, 8, 2));
        pnlCabeceraSplit = pnlCabecera;
        pnlCabecera.setBackground(new Color(230, 243, 241));
        pnlCabecera.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(0, 102, 102), 1, true),
                BorderFactory.createEmptyBorder(6, 10, 6, 10)
        ));

        String cabeceraInicial = "MESA: Ninguna seleccionada (Haga clic en una mesa a la izquierda)";
        lblCabeceraMesa = AjusteTextoUi.crearEtiquetaEnvolventeHtml(
                cabeceraInicial,
                new Font("Segoe UI", Font.BOLD, 13),
                new Color(0, 102, 102));
        lblCabeceraMesa.setToolTipText(cabeceraInicial);
        pnlCabecera.add(lblCabeceraMesa);
        pnlCabecera.addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override
            public void componentResized(java.awt.event.ComponentEvent e) {
                actualizarCabeceraMesaAncho();
            }
        });

        btnAtajosSplit = new JButton("Atajos [F11]");
        btnAtajosSplit.setName("btnAtajosSplit");
        btnAtajosSplit.setFont(new Font("Segoe UI", Font.BOLD, 11));
        IconosSistema.aplicarAdaptativo(btnAtajosSplit, IconosSistema.Tipo.AYUDA, 15);
        btnAtajosSplit.setCursor(new Cursor(Cursor.HAND_CURSOR));
        btnAtajosSplit.setToolTipText("Ver mapa completo de atajos de teclado (F11 / Shift+F1)");
        btnAtajosSplit.addActionListener(e -> new DialogoAtajosTeclado(sistema).setVisible(true));
        AjusteTextoUi.ajustarBotonAlTexto(btnAtajosSplit, 100, 32);
        pnlCabecera.add(btnAtajosSplit);

        pnlDerecho.add(pnlCabecera, BorderLayout.NORTH);

        // Centro derecho: Dividido en catálogo (arriba) y comanda/carrito (abajo)
        splitDerecho = new JSplitPane(JSplitPane.VERTICAL_SPLIT);
        splitDerecho.setDividerLocation(180);
        splitDerecho.setResizeWeight(0.35);
        splitDerecho.setContinuousLayout(true);
        splitDerecho.setBorder(null);
        // El divisor por defecto (180) deja la comanda en una franja al redimensionar:
        // se reajusta para que la tabla del pedido conserve altura util (solo empuja
        // cuando falta espacio; respeta el arrastre manual del usuario).
        splitDerecho.addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override
            public void componentResized(java.awt.event.ComponentEvent e) {
                ajustarDivisorComanda(splitDerecho);
            }
        });

        // Parte superior: Buscador y catálogo de platos
        JPanel pnlCatalogo = new JPanel(new BorderLayout(0, 4));
        pnlCatalogo.setOpaque(false);
        pnlCatalogo.setBorder(BorderFactory.createTitledBorder(
                BorderFactory.createLineBorder(new Color(200, 205, 210), 1),
                "CATÁLOGO DE PLATOS (Clic para agregar)",
                TitledBorder.DEFAULT_JUSTIFICATION, TitledBorder.DEFAULT_POSITION,
                new Font("Segoe UI", Font.BOLD, 11), new Color(80, 80, 80)
        ));

        JPanel pnlBuscar = new JPanel(new WrapLayout(FlowLayout.LEFT, 4, 2));
        pnlBuscar.setOpaque(false);
        pnlBuscar.setBorder(BorderFactory.createEmptyBorder(0, 4, 4, 4));
        txtBuscarPlato = new JTextField();
        txtBuscarPlato.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        txtBuscarPlato.setPreferredSize(new Dimension(EscalaTexto.tamano(190), EscalaTexto.tamano(28)));
        txtBuscarPlato.putClientProperty("JTextField.placeholderText", "Buscar plato (F1) / Enter para agregar...");
        txtBuscarPlato.setToolTipText("Buscar platos por código o nombre (Atajos: F1 Buscar, F4 Favoritos, Enter Agregar, Flechas Navegar)");
        timerDebounceBuscarSplit = new javax.swing.Timer(150, ev -> {
            filtroSplitPendiente = false;
            filtrarCatalogoPlatos(txtBuscarPlato.getText().trim());
        });
        timerDebounceBuscarSplit.setRepeats(false);
        txtBuscarPlato.addKeyListener(new KeyAdapter() {
            @Override
            public void keyReleased(KeyEvent e) {
                int code = e.getKeyCode();
                if (code == KeyEvent.VK_ESCAPE) {
                    timerDebounceBuscarSplit.stop();
                    filtroSplitPendiente = false;
                    agregarAlCompletarFiltroSplit = false;
                    txtBuscarPlato.setText("");
                    filtrarCatalogoPlatos("");
                    return;
                }
                if (code == KeyEvent.VK_ENTER) {
                    if (filtroSplitPendiente || timerDebounceBuscarSplit.isRunning()) {
                        timerDebounceBuscarSplit.stop();
                        filtroSplitPendiente = false;
                        agregarAlCompletarFiltroSplit = true;
                        filtrarCatalogoPlatos(txtBuscarPlato.getText().trim());
                        return;
                    }
                    if (filtroSplitEnCurso) {
                        agregarAlCompletarFiltroSplit = true;
                        return;
                    }
                    if (tblCatalogoPlatos.getSelectedRow() < 0 && tblCatalogoPlatos.getRowCount() > 0) {
                        tblCatalogoPlatos.setRowSelectionInterval(0, 0);
                    }
                    agregarPlatoSeleccionadoAlCarrito();
                    return;
                }
                if (code == KeyEvent.VK_DOWN) {
                    agregarAlCompletarFiltroSplit = false;
                    if (filtroSplitPendiente || timerDebounceBuscarSplit.isRunning()) {
                        timerDebounceBuscarSplit.stop();
                        filtroSplitPendiente = false;
                        filtrarCatalogoPlatos(txtBuscarPlato.getText().trim());
                    }
                    if (tblCatalogoPlatos.getRowCount() > 0) {
                        tblCatalogoPlatos.requestFocusInWindow();
                        if (tblCatalogoPlatos.getSelectedRow() < 0) {
                            tblCatalogoPlatos.setRowSelectionInterval(0, 0);
                        }
                    }
                    return;
                }
                if (code == KeyEvent.VK_RIGHT) {
                    if (tblCarrito.getRowCount() > 0) {
                        tblCarrito.requestFocusInWindow();
                        if (tblCarrito.getSelectedRow() < 0) {
                            tblCarrito.setRowSelectionInterval(0, 0);
                        }
                    }
                    return;
                }
                agregarAlCompletarFiltroSplit = false;
                filtroSplitPendiente = true;
                timerDebounceBuscarSplit.restart();
            }
        });
        pnlBuscar.add(new JLabel(" Buscar: "));
        pnlBuscar.add(txtBuscarPlato);

        btnLimpiarBuscar = new JButton("✖");
        btnLimpiarBuscar.setFont(new Font("Segoe UI", Font.BOLD, 11));
        btnLimpiarBuscar.setVisible(false);
        btnLimpiarBuscar.setCursor(new Cursor(Cursor.HAND_CURSOR));
        btnLimpiarBuscar.setToolTipText("Limpiar filtro de búsqueda (ESC)");
        btnLimpiarBuscar.addActionListener(e -> {
            timerDebounceBuscarSplit.stop();
            filtroSplitPendiente = false;
            agregarAlCompletarFiltroSplit = false;
            txtBuscarPlato.setText("");
            filtrarCatalogoPlatos("");
            txtBuscarPlato.requestFocusInWindow();
        });
        txtBuscarPlato.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            private void actualizar() {
                btnLimpiarBuscar.setVisible(!txtBuscarPlato.getText().trim().isEmpty());
            }
            @Override public void insertUpdate(javax.swing.event.DocumentEvent e) { actualizar(); }
            @Override public void removeUpdate(javax.swing.event.DocumentEvent e) { actualizar(); }
            @Override public void changedUpdate(javax.swing.event.DocumentEvent e) { actualizar(); }
        });

        JButton btnAddPlato = new JButton("Agregar");
        btnAddPlato.setFont(new Font("Segoe UI", Font.BOLD, 12));
        btnAddPlato.setBackground(new Color(0, 102, 102));
        btnAddPlato.setForeground(Color.WHITE);
        btnAddPlato.setCursor(new Cursor(Cursor.HAND_CURSOR));
        btnAddPlato.setToolTipText("Agregar plato seleccionado al pedido (Enter)");
        btnAddPlato.addActionListener(e -> agregarPlatoSeleccionadoAlCarrito());
        AjusteTextoUi.ajustarBotonAlTexto(btnAddPlato, 34, 34);

        pnlBuscar.add(btnLimpiarBuscar);
        pnlBuscar.add(btnAddPlato);
        chkFiltroRapidoSplit = new JCheckBox("Auto-limpiar", true);
        chkFiltroRapidoSplit.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        chkFiltroRapidoSplit.setToolTipText("Al elegir un plato se limpia el filtro y se muestra en la lista completa");
        chkFiltroRapidoSplit.addItemListener(e -> {
            boolean sel = chkFiltroRapidoSplit.isSelected();
            sistema.guardarPreferenciaFiltroRapido(sel);
        });
        pnlBuscar.add(chkFiltroRapidoSplit);

        pnlCatalogo.add(pnlBuscar, BorderLayout.NORTH);

        modeloCatalogoPlatos = new DefaultTableModel(new Object[]{"ID", "Plato", "Precio"}, 0) {
            @Override
            public boolean isCellEditable(int row, int col) {
                return false;
            }
        };
        tblCatalogoPlatos = new JTable(modeloCatalogoPlatos);
        tblCatalogoPlatos.setPreferredScrollableViewportSize(new Dimension(320, 140));
        tblCatalogoPlatos.putClientProperty("ui.mantenerAutoResizeOff", Boolean.TRUE);
        tblCatalogoPlatos.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        tblCatalogoPlatos.setRowHeight(Tables.ALTURA_FILA_DEFECTO);
        tblCatalogoPlatos.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        tblCatalogoPlatos.setToolTipText("Catálogo de platos: doble clic o Enter para agregar a la comanda (F4: Favoritos)");
        tblCatalogoPlatos.getTableHeader().setFont(new Font("Segoe UI", Font.BOLD, 11));
        for (int i = 0; i < tblCatalogoPlatos.getColumnModel().getColumnCount(); i++) {
            tblCatalogoPlatos.getColumnModel().getColumn(i).setPreferredWidth(100);
            tblCatalogoPlatos.getColumnModel().getColumn(i).setMaxWidth(Integer.MAX_VALUE);
            tblCatalogoPlatos.getColumnModel().getColumn(i).setMinWidth(30);
        }
        tblCatalogoPlatos.getColumnModel().getColumn(1).setPreferredWidth(300);
        tblCatalogoPlatos.getColumnModel().getColumn(2).setPreferredWidth(140);
        Tables.ocultarColumnaModelo(tblCatalogoPlatos, 0); // ID interno: oculto, sigue en el modelo
        Tables.agregarColumnaMoneda(tblCatalogoPlatos, 2, this::monedaUbFilaCatalogo);
        tblCatalogoPlatos.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() >= 1 && tblCatalogoPlatos.getSelectedRow() >= 0) {
                    agregarPlatoSeleccionadoAlCarrito();
                }
            }
        });
        tblCatalogoPlatos.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_ENTER || e.getKeyCode() == KeyEvent.VK_ADD || e.getKeyChar() == '+') {
                    e.consume();
                    agregarPlatoSeleccionadoAlCarrito();
                } else if (e.getKeyCode() == KeyEvent.VK_RIGHT) {
                    if (tblCarrito.getRowCount() > 0) {
                        e.consume();
                        tblCarrito.requestFocusInWindow();
                        if (tblCarrito.getSelectedRow() < 0) {
                            tblCarrito.setRowSelectionInterval(0, 0);
                        }
                    }
                } else if (e.getKeyCode() == KeyEvent.VK_UP && tblCatalogoPlatos.getSelectedRow() <= 0) {
                    e.consume();
                    enfocarBuscador();
                }
            }
        });

        JScrollPane scrollCatalogo = new JScrollPane(tblCatalogoPlatos);
        scrollCatalogo.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        scrollCatalogo.setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED);
        scrollCatalogo.setBorder(BorderFactory.createEmptyBorder());
        pnlCatalogo.add(scrollCatalogo, BorderLayout.CENTER);

        splitDerecho.setTopComponent(pnlCatalogo);

        // Parte inferior: Carrito y Comanda
        JPanel pnlComanda = new JPanel(new BorderLayout(0, 4));
        pnlComanda.setOpaque(false);
        pnlComanda.setBorder(BorderFactory.createTitledBorder(
                BorderFactory.createLineBorder(new Color(200, 205, 210), 1),
                "ITEMS DEL PEDIDO",
                TitledBorder.DEFAULT_JUSTIFICATION, TitledBorder.DEFAULT_POSITION,
                new Font("Segoe UI", Font.BOLD, 11), new Color(80, 80, 80)
        ));

        modeloCarrito = new DefaultTableModel(
                new Object[]{"ID", "Plato", "Cant.", "Precio", "Sub-Total", "Comentario", "VariantesIds", "Cocina", "VariantesTexto"}, 0) {
            @Override
            public boolean isCellEditable(int row, int col) {
                return col == 5 || col == 7; // Comentario editable directo; Cocina = enviar a cocina por ítem
            }

            @Override
            public Class<?> getColumnClass(int columnIndex) {
                return columnIndex == 7 ? Boolean.class : super.getColumnClass(columnIndex);
            }
        };
        tblCarrito = new JTable(modeloCarrito);
        tblCarrito.setPreferredScrollableViewportSize(new Dimension(320, 150));
        tblCarrito.putClientProperty("ui.mantenerAutoResizeOff", Boolean.TRUE);
        tblCarrito.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        tblCarrito.setRowHeight(Tables.ALTURA_FILA_DEFECTO);
        tblCarrito.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        tblCarrito.setToolTipText("Comanda actual: detalle de platos consumidos por la mesa seleccionada");
        tblCarrito.getTableHeader().setFont(new Font("Segoe UI", Font.BOLD, 11));
        // Anchos legibles estables; el JScrollPane permite desplazamiento horizontal
        // en ventanas estrechas en vez de comprimir las columnas hasta volverlas ilegibles.
        for (int i = 0; i < tblCarrito.getColumnModel().getColumnCount(); i++) {
            tblCarrito.getColumnModel().getColumn(i).setPreferredWidth(100);
            tblCarrito.getColumnModel().getColumn(i).setMaxWidth(Integer.MAX_VALUE);
            tblCarrito.getColumnModel().getColumn(i).setMinWidth(30);
        }
        // Precio/SubTotal con mínimo suficiente para el importe más largo.
        for (int mc : new int[]{3, 4}) {
            int v = tblCarrito.convertColumnIndexToView(mc);
            if (v >= 0) {
                tblCarrito.getColumnModel().getColumn(v).setMinWidth(110);
                tblCarrito.getColumnModel().getColumn(v).setPreferredWidth(110);
            }
        }
        int vistaPlatoCarrito = tblCarrito.convertColumnIndexToView(1);
        if (vistaPlatoCarrito >= 0) {
            tblCarrito.getColumnModel().getColumn(vistaPlatoCarrito).setMinWidth(220);
            tblCarrito.getColumnModel().getColumn(vistaPlatoCarrito).setPreferredWidth(260);
        }
        int vistaCantidadCarrito = tblCarrito.convertColumnIndexToView(2);
        if (vistaCantidadCarrito >= 0) {
            tblCarrito.getColumnModel().getColumn(vistaCantidadCarrito).setMinWidth(58);
            tblCarrito.getColumnModel().getColumn(vistaCantidadCarrito).setPreferredWidth(64);
        }
        // ID, Comentario, VariantesIds y VariantesTexto fuera de la vista (siguen en el modelo para guardar correctamente).
        Tables.ocultarColumnaModelo(tblCarrito, 0);
        Tables.ocultarColumnaModelo(tblCarrito, 5);
        Tables.ocultarColumnaModelo(tblCarrito, 6);
        Tables.ocultarColumnaModelo(tblCarrito, 8);
        int vistaPlatoCarritoRend = tblCarrito.convertColumnIndexToView(1);
        if (vistaPlatoCarritoRend >= 0) {
            tblCarrito.getColumnModel().getColumn(vistaPlatoCarritoRend).setCellRenderer(
                    DialogoSeleccionVariantes.crearRendererColumnaPlato(filaModelo -> {
                        if (modeloCarrito.getColumnCount() <= 8
                                || filaModelo < 0 || filaModelo >= modeloCarrito.getRowCount()) {
                            return "";
                        }
                        Object val = modeloCarrito.getValueAt(filaModelo, 8);
                        return val != null ? val.toString() : "";
                    }));
        }
        int vistaCocina = tblCarrito.convertColumnIndexToView(7);
        if (vistaCocina >= 0) {
            tblCarrito.getColumnModel().getColumn(vistaCocina).setPreferredWidth(58);
            tblCarrito.getColumnModel().getColumn(vistaCocina).setMaxWidth(72);
            tblCarrito.getColumnModel().getColumn(vistaCocina).setMinWidth(44);
        }
        Tables.agregarColumnaMoneda(tblCarrito, 3, this::monedaUbFilaCarrito);

        tblCarrito.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting() && tblCarrito.getSelectedRow() >= 0) {
                int fila = tblCarrito.getSelectedRow();
                txtCantManual.setText(String.valueOf(Tables.valorModelo(tblCarrito, fila, 2)));
            }
        });

        tblCarrito.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_LEFT) {
                    e.consume();
                    if (tblCatalogoPlatos.getRowCount() > 0) {
                        tblCatalogoPlatos.requestFocusInWindow();
                        if (tblCatalogoPlatos.getSelectedRow() < 0) {
                            tblCatalogoPlatos.setRowSelectionInterval(0, 0);
                        }
                    } else {
                        enfocarBuscador();
                    }
                } else if (e.getKeyCode() == KeyEvent.VK_ADD || e.getKeyChar() == '+') {
                    e.consume();
                    ajustarCantidadFilaSeleccionada(1);
                } else if (e.getKeyCode() == KeyEvent.VK_SUBTRACT || e.getKeyChar() == '-') {
                    e.consume();
                    ajustarCantidadFilaSeleccionada(-1);
                } else if (e.getKeyCode() == KeyEvent.VK_DELETE) {
                    e.consume();
                    eliminarFilaSeleccionada();
                }
            }
        });

        JScrollPane scrollCarrito = new JScrollPane(tblCarrito);
        scrollCarrito.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        scrollCarrito.setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED);
        scrollCarrito.setBorder(BorderFactory.createEmptyBorder());
        pnlComanda.add(scrollCarrito, BorderLayout.CENTER);

        // Barra de ajuste de cantidades rápida
        JPanel pnlAjusteCant = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 2));
        pnlAjusteCant.setOpaque(false);

        btnMenosCant = new JButton("−");
        btnMenosCant.setFont(new Font("Segoe UI", Font.BOLD, 13));
        IconosSistema.aplicarAdaptativo(btnMenosCant, IconosSistema.Tipo.MENOS, 14);
        btnMenosCant.setText("");
        btnMenosCant.setPreferredSize(new Dimension(38, 32));
        btnMenosCant.setCursor(new Cursor(Cursor.HAND_CURSOR));
        // Icono contextual junto al campo numerico de cantidad (ver DetectorAccionableVisibleUi).
        btnMenosCant.putClientProperty("ui.accionable.iconoContextual", Boolean.TRUE);
        btnMenosCant.getAccessibleContext().setAccessibleName("Disminuir cantidad");
        btnMenosCant.setToolTipText("Disminuir cantidad de la línea seleccionada");
        btnMenosCant.addActionListener(e -> ajustarCantidadFilaSeleccionada(-1));
        pnlAjusteCant.add(btnMenosCant);

        txtCantManual = new JTextField("1", 3);
        txtCantManual.setFont(new Font("Segoe UI", Font.BOLD, 12));
        txtCantManual.setHorizontalAlignment(JTextField.CENTER);
        txtCantManual.setToolTipText("Cantidad para la línea seleccionada (escriba el número o use los botones + y -)");
        txtCantManual.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_ENTER) {
                    aplicarCantidadManual();
                }
            }
        });
        pnlAjusteCant.add(txtCantManual);

        btnMasCant = new JButton("+");
        btnMasCant.setFont(new Font("Segoe UI", Font.BOLD, 13));
        IconosSistema.aplicarAdaptativo(btnMasCant, IconosSistema.Tipo.MAS, 14);
        btnMasCant.setText("");
        btnMasCant.setPreferredSize(new Dimension(38, 32));
        btnMasCant.setCursor(new Cursor(Cursor.HAND_CURSOR));
        btnMasCant.putClientProperty("ui.accionable.iconoContextual", Boolean.TRUE);
        btnMasCant.getAccessibleContext().setAccessibleName("Aumentar cantidad");
        btnMasCant.setToolTipText("Aumentar cantidad de la línea seleccionada");
        btnMasCant.addActionListener(e -> ajustarCantidadFilaSeleccionada(1));
        pnlAjusteCant.add(btnMasCant);

        JButton btnEliminarFila = new JButton("Quitar");
        btnEliminarFila.setFont(new Font("Segoe UI", Font.BOLD, 11));
        btnEliminarFila.setForeground(IconosSistema.ROJO_PELIGRO);
        IconosSistema.aplicar(btnEliminarFila, IconosSistema.Tipo.ELIMINAR, 15, IconosSistema.ROJO_PELIGRO);
        btnEliminarFila.setCursor(new Cursor(Cursor.HAND_CURSOR));
        AjusteTextoUi.ajustarBotonAlTexto(btnEliminarFila, 80, 30);
        btnEliminarFila.setToolTipText("Quitar la línea seleccionada de la comanda");
        btnEliminarFila.addActionListener(e -> eliminarFilaSeleccionada());
        pnlAjusteCant.add(btnEliminarFila);

        pnlComanda.add(pnlAjusteCant, BorderLayout.SOUTH);

        splitDerecho.setBottomComponent(pnlComanda);

        contenedorSplitDerecho = new PanelScrollableVertical();
        contenedorSplitDerecho.setLayout(new BorderLayout());
        contenedorSplitDerecho.setOpaque(false);
        contenedorSplitDerecho.add(splitDerecho, BorderLayout.CENTER);
        scrollSplitDerecho = new JScrollPane(contenedorSplitDerecho,
                JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
                JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scrollSplitDerecho.setBorder(null);
        scrollSplitDerecho.setOpaque(false);
        scrollSplitDerecho.getViewport().setOpaque(false);
        scrollSplitDerecho.getVerticalScrollBar().setUnitIncrement(16);
        JButton btnMasAbajoSplit = new JButton("↓ Más abajo");
        btnMasAbajoSplit.setName("btnMasAbajoSplit");
        btnMasAbajoSplit.setFont(new Font("Segoe UI", Font.BOLD, 11));
        btnMasAbajoSplit.setForeground(new Color(0, 105, 107));
        btnMasAbajoSplit.setBackground(new Color(230, 242, 244));
        btnMasAbajoSplit.setOpaque(true);
        btnMasAbajoSplit.setFocusPainted(false);
        btnMasAbajoSplit.setMargin(new java.awt.Insets(0, 6, 0, 6));
        btnMasAbajoSplit.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(0, 105, 107), 1),
                BorderFactory.createEmptyBorder(1, 8, 1, 8)));
        btnMasAbajoSplit.setCursor(new Cursor(Cursor.HAND_CURSOR));
        btnMasAbajoSplit.setToolTipText("Hay más contenido hacia abajo en el catálogo/comanda. Clic para bajar.");
        btnMasAbajoSplit.setVisible(false);
        JPanel barraMasAbajoSplit = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 2));
        barraMasAbajoSplit.setOpaque(false);
        barraMasAbajoSplit.add(btnMasAbajoSplit);
        barraMasAbajoSplit.setVisible(false);

        JPanel pnlScrollConIndicador = new JPanel(new BorderLayout(0, 0));
        pnlScrollConIndicador.setOpaque(false);
        pnlScrollConIndicador.add(scrollSplitDerecho, BorderLayout.CENTER);
        pnlScrollConIndicador.add(barraMasAbajoSplit, BorderLayout.SOUTH);

        Runnable actualizarFlechaSplit = () -> javax.swing.SwingUtilities.invokeLater(() -> {
            javax.swing.JScrollBar bar = scrollSplitDerecho.getVerticalScrollBar();
            int altoVp = scrollSplitDerecho.getViewport().getHeight();
            boolean hayMas = altoVp >= 220
                    && bar.getMaximum() > bar.getVisibleAmount() + 24
                    && (bar.getValue() + bar.getVisibleAmount()) < (bar.getMaximum() - 2);
            if (barraMasAbajoSplit.isVisible() != hayMas || btnMasAbajoSplit.isVisible() != hayMas) {
                btnMasAbajoSplit.setVisible(hayMas);
                barraMasAbajoSplit.setVisible(hayMas);
                barraMasAbajoSplit.revalidate();
                pnlScrollConIndicador.revalidate();
                pnlDerecho.revalidate();
                pnlDerecho.repaint();
            }
        });
        scrollSplitDerecho.getVerticalScrollBar().addAdjustmentListener(e -> actualizarFlechaSplit.run());
        scrollSplitDerecho.getViewport().addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override public void componentResized(java.awt.event.ComponentEvent e) {
                actualizarFlechaSplit.run();
            }
        });
        btnMasAbajoSplit.addActionListener(e -> javax.swing.SwingUtilities.invokeLater(() -> {
            javax.swing.JScrollBar bar = scrollSplitDerecho.getVerticalScrollBar();
            bar.setValue(bar.getMaximum());
            actualizarFlechaSplit.run();
        }));
        pnlDerecho.add(pnlScrollConIndicador, BorderLayout.CENTER);

        // Sur derecho: Totales, Mesonero y Acciones de Comanda
        JPanel pnlAcciones = new AccionesSplitPanel();
        pnlAccionesSplit = pnlAcciones;
        pnlAcciones.setLayout(new AccionesVerticalLayout());
        pnlAcciones.setOpaque(false);
        pnlAcciones.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, new Color(210, 215, 220)),
                BorderFactory.createEmptyBorder(4, 4, 4, 4)
        ));

        // Fila 1: Mesonero y Totales en un único WrapLayout (evita paneles anidados que desborden al estrecharse)
        JPanel pnlFilaTotales = new JPanel(new WrapLayout(FlowLayout.LEFT, 8, 2));
        pnlFilaTotales.setOpaque(false);

        JLabel lblMesoneroPrompt = new JLabel("Mesonero:");
        lblMesoneroPrompt.setFont(new Font("Segoe UI", Font.BOLD, 12));
        pnlFilaTotales.add(lblMesoneroPrompt);
        cbMesonero = new JComboBox<>();
        cbMesonero.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        cbMesonero.setPreferredSize(new Dimension(EscalaTexto.tamano(168), EscalaTexto.tamano(28)));
        cbMesonero.setToolTipText("Mesonero asignado a la atención de esta mesa");
        cbMesonero.setRenderer(new DefaultListCellRenderer() {
            @Override
            public java.awt.Component getListCellRendererComponent(javax.swing.JList<?> list, Object value, int index, boolean isSelected, boolean cellHasFocus) {
                super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
                if (value instanceof Mesonero m) {
                    setText(m.getNombreCompleto());
                }
                return this;
            }
        });
        pnlFilaTotales.add(cbMesonero);
        JButton btnQuitarMesonero = new JButton("Quitar");
        btnQuitarMesonero.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        btnQuitarMesonero.setToolTipText("Quitar la asignación del mesonero (se guarda sin mesonero)");
        btnQuitarMesonero.addActionListener(e -> quitarMesoneroAsignado());
        AjusteTextoUi.ajustarBotonAlTexto(btnQuitarMesonero, 80, 30);
        pnlFilaTotales.add(btnQuitarMesonero);

        cbMesonero.addItemListener(e -> {
            if (e.getStateChange() == java.awt.event.ItemEvent.SELECTED && e.getItem() instanceof Mesonero) {
                mesoneroQuitadoExplicito = false;
            }
        });

        lblTotalUsd = new JLabel("USD $ 0.00");
        lblTotalUsd.setFont(new Font("Segoe UI", Font.BOLD, 15));
        lblTotalUsd.setForeground(IconosSistema.TEAL_MARCA);
        pnlFilaTotales.add(lblTotalUsd);

        lblTotalBs = new JLabel(" | Bs. 0.00");
        lblTotalBs.setFont(new Font("Segoe UI", Font.BOLD, 15));
        lblTotalBs.setForeground(IconosSistema.TEAL_MARCA);
        pnlFilaTotales.add(lblTotalBs);

        pnlAcciones.add(pnlFilaTotales);

        // Fila 1B: Opciones de comanda separadas de los totales para evitar colisión horizontal
        JPanel pnlFilaOpcionesComanda = new JPanel(new WrapLayout(FlowLayout.LEFT, 8, 2));
        pnlFilaOpcionesComanda.setOpaque(false);

        chkImprimirComanda = new JCheckBox("Imprimir Comanda", true);
        chkImprimirComanda.setFont(new Font("Segoe UI", Font.BOLD, 11));
        chkImprimirComanda.setForeground(IconosSistema.TEAL_MARCA);
        chkImprimirComanda.setOpaque(false);
        chkImprimirComanda.setCursor(new Cursor(Cursor.HAND_CURSOR));
        chkImprimirComanda.setToolTipText("Habilita o deshabilita la emisión automática de la comanda de cocina al enviar el pedido");
        chkImprimirComanda.setSelected(true);
        Servicio.ConcurrenciaServicio.ejecutarAsync(
                () -> configRepo.obtener(Modelo.ConfigClaves.IMPRIMIR_COMANDA_COCINA, "1"),
                confComanda -> {
                    sincronizandoComandaProgramaticamente = true;
                    try {
                        chkImprimirComanda.setSelected(!"0".equals(confComanda) && !"false".equalsIgnoreCase(confComanda));
                    } finally {
                        sincronizandoComandaProgramaticamente = false;
                    }
                },
                ex -> { }
        );
        chkImprimirComanda.addActionListener(e -> {
            if (sincronizandoComandaProgramaticamente) return;
            if (politicaAcceso == null || !politicaAcceso.esAdministrador()) {
                sincronizandoComandaProgramaticamente = true;
                try {
                    chkImprimirComanda.setSelected(!chkImprimirComanda.isSelected());
                } finally {
                    sincronizandoComandaProgramaticamente = false;
                }
                JOptionPane.showMessageDialog(this,
                        "Solo un Administrador puede cambiar la emisión automática de comandas.",
                        "Acceso restringido", JOptionPane.WARNING_MESSAGE);
                return;
            }
            final boolean seleccionado = chkImprimirComanda.isSelected();
            String val = seleccionado ? "1" : "0";
            Servicio.ConcurrenciaServicio.ejecutarAsync(
                    () -> {
                        configRepo.guardar(Modelo.ConfigClaves.IMPRIMIR_COMANDA_COCINA, val);
                        return null;
                    },
                    ok -> { },
                    ex -> {
                        sincronizandoComandaProgramaticamente = true;
                        try {
                            chkImprimirComanda.setSelected(!seleccionado);
                        } finally {
                            sincronizandoComandaProgramaticamente = false;
                        }
                        JOptionPane.showMessageDialog(this,
                                "No se pudo guardar la preferencia de comanda:\n"
                                        + (ex != null && ex.getMessage() != null ? ex.getMessage() : "Error de conexión"),
                                "Error de configuración", JOptionPane.WARNING_MESSAGE);
                    }
            );
        });
        pnlFilaOpcionesComanda.add(chkImprimirComanda);

        JButton btnComandasEnviadas = new JButton("Comandas enviadas");
        btnComandasEnviadas.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        IconosSistema.aplicarAdaptativo(btnComandasEnviadas, IconosSistema.Tipo.LISTA, 15);
        btnComandasEnviadas.setToolTipText("Ver las comandas ya enviadas a cocina de esta mesa (evita duplicados)");
        btnComandasEnviadas.addActionListener(e -> mostrarComandasEnviadas());

        btnOperacionesMesa = new JButton("Operaciones de mesa \u25BE");
        btnOperacionesMesa.setFont(new Font("Segoe UI", Font.BOLD, 11));
        btnOperacionesMesa.setCursor(new Cursor(Cursor.HAND_CURSOR));
        btnOperacionesMesa.setToolTipText("Trasladar u operar sobre la cuenta abierta de esta mesa");
        btnOperacionesMesa.setVisible(puedeVerMenuOperacionesMesa());
        btnOperacionesMesa.setEnabled(false);
        btnOperacionesMesa.addActionListener(e -> mostrarMenuOperacionesMesa(btnOperacionesMesa,
                idPedidoActivo, idSalaSeleccionada, nombreSalaSeleccionada, numMesaSeleccionada));

        AjusteTextoUi.ajustarBotonAlTexto(btnOperacionesMesa, 150, 34);
        AjusteTextoUi.ajustarBotonAlTexto(btnComandasEnviadas, 150, 34);
        pnlFilaOpcionesComanda.add(btnOperacionesMesa);
        pnlFilaOpcionesComanda.add(btnComandasEnviadas);

        pnlAcciones.add(pnlFilaOpcionesComanda);

        // Fila 2: Botones de Acción (estandarizados para pantallas táctiles y desktop, con salto adaptativo)
        JPanel pnlBotones = new JPanel(new WrapLayout(FlowLayout.RIGHT, 4, 4));
        pnlBotones.setOpaque(false);

        btnLimpiar = new JButton("Limpiar");
        btnLimpiar.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        btnLimpiar.setMargin(new java.awt.Insets(4, 8, 4, 8));
        IconosSistema.aplicarAdaptativo(btnLimpiar, IconosSistema.Tipo.LIMPIAR, 17);
        btnLimpiar.setCursor(new Cursor(Cursor.HAND_CURSOR));
        btnLimpiar.setToolTipText("Vaciar la comanda actual sin guardar");
        btnLimpiar.addActionListener(e -> limpiarComanda());
        wrapBtnLimpiar = envolverBotonConTamano(btnLimpiar, 102, 40);
        pnlBotones.add(wrapBtnLimpiar);

        btnEnviarCocina = new JButton("Enviar a Cocina [F2]");
        btnEnviarCocina.setFont(new Font("Segoe UI", Font.BOLD, 12));
        btnEnviarCocina.setMargin(new java.awt.Insets(4, 8, 4, 8));
        Sistema.botonSolido(btnEnviarCocina, IconosSistema.TEAL_MARCA, Color.WHITE);
        IconosSistema.aplicar(btnEnviarCocina, IconosSistema.Tipo.COCINA, 18, Color.WHITE);
        btnEnviarCocina.setCursor(new Cursor(Cursor.HAND_CURSOR));
        btnEnviarCocina.setToolTipText("Guardar la comanda y enviarla a cocina (Atajo: F2)");
        btnEnviarCocina.addActionListener(e -> enviarPedidoCocina());
        wrapBtnEnviarCocina = envolverBotonConTamano(btnEnviarCocina, 162, 40);
        pnlBotones.add(wrapBtnEnviarCocina);

        btnPreFactura = new JButton("Pre-Factura [F3]");
        btnPreFactura.setFont(new Font("Segoe UI", Font.BOLD, 12));
        btnPreFactura.setMargin(new java.awt.Insets(4, 8, 4, 8));
        Sistema.botonSolido(btnPreFactura, IconosSistema.VERDE_PRIMARIO, Color.WHITE);
        IconosSistema.aplicar(btnPreFactura, IconosSistema.Tipo.FACTURA, 18, Color.WHITE);
        btnPreFactura.setCursor(new Cursor(Cursor.HAND_CURSOR));
        btnPreFactura.setToolTipText("Emitir la cuenta / pre-factura para el cliente sin cerrar la mesa (Atajo: F3)");
        btnPreFactura.addActionListener(e -> emitirPreFacturaDirecta());
        wrapBtnPreFactura = envolverBotonConTamano(btnPreFactura, 140, 40);
        pnlBotones.add(wrapBtnPreFactura);

        btnCortesia = new JButton("Cortesía");
        btnCortesia.setFont(new Font("Segoe UI", Font.BOLD, 12));
        btnCortesia.setMargin(new java.awt.Insets(4, 8, 4, 8));
        Sistema.botonSolido(btnCortesia, IconosSistema.MORADO_CORTESIA, Color.WHITE);
        IconosSistema.aplicar(btnCortesia, IconosSistema.Tipo.CORTESIA, 17, Color.WHITE);
        btnCortesia.setCursor(new Cursor(Cursor.HAND_CURSOR));
        btnCortesia.setToolTipText("Registrar como consumo de la casa / cortesía autorizada");
        btnCortesia.addActionListener(e -> aplicarCortesiaDirecto());
        wrapBtnCortesia = envolverBotonConTamano(btnCortesia, 100, 40);
        pnlBotones.add(wrapBtnCortesia);

        btnFuga = new JButton("No Pagó");
        btnFuga.setFont(new Font("Segoe UI", Font.BOLD, 12));
        btnFuga.setMargin(new java.awt.Insets(4, 8, 4, 8));
        Sistema.botonSolido(btnFuga, IconosSistema.ROJO_PELIGRO, Color.WHITE);
        IconosSistema.aplicar(btnFuga, IconosSistema.Tipo.FUGA, 17, Color.WHITE);
        btnFuga.setCursor(new Cursor(Cursor.HAND_CURSOR));
        btnFuga.setToolTipText("Liberar la mesa anulando el pedido por retiro sin pago (Fuga / Incobrable)");
        btnFuga.addActionListener(e -> anularPedidoPorFugaDirecto());
        wrapBtnFuga = envolverBotonConTamano(btnFuga, 100, 40);
        pnlBotones.add(wrapBtnFuga);

        btnCobrar = new JButton("Cobrar [F12]");
        btnCobrar.setFont(new Font("Segoe UI", Font.BOLD, 12));
        btnCobrar.setMargin(new java.awt.Insets(4, 8, 4, 8));
        Sistema.botonSolido(btnCobrar, IconosSistema.AZUL_PRIMARIO, Color.WHITE);
        IconosSistema.aplicar(btnCobrar, IconosSistema.Tipo.CAJA, 18, Color.WHITE);
        btnCobrar.setCursor(new Cursor(Cursor.HAND_CURSOR));
        btnCobrar.setToolTipText("Cobrar y facturar la comanda de la mesa (Atajo: F12)");
        btnCobrar.addActionListener(e -> cobrarPedidoDirecto());
        wrapBtnCobrar = envolverBotonConTamano(btnCobrar, 126, 40);
        pnlBotones.add(wrapBtnCobrar);

        pnlAcciones.add(pnlBotones);
        pnlDerecho.add(pnlAcciones, BorderLayout.SOUTH);

        splitPrincipal.setLeftComponent(pnlIzquierdo);
        splitPrincipal.setRightComponent(pnlDerecho);
        splitPrincipal.addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override
            public void componentResized(java.awt.event.ComponentEvent e) {
                ajustarDivisorPrincipal();
                if (splitDerecho != null) {
                    ajustarDivisorComanda(splitDerecho);
                }
            }
        });
        add(splitPrincipal, BorderLayout.CENTER);
        addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override
            public void componentShown(java.awt.event.ComponentEvent e) {
                SwingUtilities.invokeLater(PanelAtencionMesasSplit.this::asegurarVistaInicial);
            }

            @Override
            public void componentResized(java.awt.event.ComponentEvent e) {
                SwingUtilities.invokeLater(PanelAtencionMesasSplit.this::ajustarDivisorPrincipal);
            }
        });

        cargarMesoneros();
        cargarCatalogoPlatosInicial();
        actualizarPermisosControles();

        RefrescoVistas.suscribir(RefrescoVistas.PLATOS, this::refrescarPlatos);
        RefrescoVistas.suscribir(RefrescoVistas.PEDIDOS, this::refrescarPedidos);
        registrarPersistenciaAnchos();
        EscalaTexto.addListener(escalaListener);
        escalaListenerRegistrado = true;
        aplicarEscalaTexto();
    }

    @Override
    public void addNotify() {
        super.addNotify();
        if (!escalaListenerRegistrado) {
            EscalaTexto.addListener(escalaListener);
            escalaListenerRegistrado = true;
        }
        aplicarEscalaTexto();
    }

    @Override
    public void removeNotify() {
        if (escalaListenerRegistrado) {
            EscalaTexto.removeListener(escalaListener);
            escalaListenerRegistrado = false;
        }
        super.removeNotify();
    }

    /** Persiste los anchos del catálogo y carrito por usuario (claves split_*). */
    private void registrarPersistenciaAnchos() {
        try {
            boolean modoRemoto = sistema != null && sistema.esModoRemoto();
            int uid = (sistema != null) ? sistema.getIdUsuarioActual() : 0;
            if (uid <= 0) {
                return;
            }
            Modelo.PreferenciasTablaDao dao = (sistema != null)
                    ? sistema.crearPreferenciasTablaActivo()
                    : new Modelo.PreferenciasTablaDao();
            if (dao == null || (modoRemoto && sistema.crearPreferenciasTablaActivo() == null)) {
                return;
            }
            new GestorAnchosTabla(tblCatalogoPlatos, "split_catalogo", uid, dao);
            new GestorAnchosTabla(tblCarrito, "split_carrito", uid, dao);
        } catch (RuntimeException ex) {
            java.util.logging.Logger.getLogger(PanelAtencionMesasSplit.class.getName())
                    .log(java.util.logging.Level.FINE, "Sin persistencia de anchos split: " + ex.getMessage());
        }
    }

    public void refrescarPlatos(Object carga) {
        platosPorId.clear();
        filtrarCatalogoPlatos(txtBuscarPlato != null ? txtBuscarPlato.getText().trim() : "");
        if (idPedidoActivo > 0) {
            cargarDetallesPedidoExistente(idPedidoActivo);
        }
    }

    public void refrescarPedidos(Object carga) {
        // La ocupación pudo cambiar en cualquier mesa (incluso desde otro terminal
        // o con el flujo de caja): repintar siempre la grilla, además de la comanda activa.
        refrescarMesasSalaActual();
        if (idPedidoActivo > 0) {
            if (carga instanceof Modelo.ResultadoActualizacionPrecios res) {
                if (res.pedidosAfectados() == null || res.pedidosAfectados().isEmpty() || res.pedidosAfectados().contains(idPedidoActivo)) {
                    cargarDetallesPedidoExistente(idPedidoActivo);
                }
            } else if (carga instanceof List<?> lista) {
                if (lista.contains(idPedidoActivo)) {
                    cargarDetallesPedidoExistente(idPedidoActivo);
                }
            } else {
                // Evento sin detalle (p. ej. cobro/facturación): el pedido activo pudo
                // finalizarse; verificar en BD y liberar la mesa si ya no está pendiente.
                verificarPedidoActivoTrasEvento();
            }
        }
    }

    /**
     * Repinta el mapa de mesas (para el refresco periódico del modo visible).
     */
    public void refrescarMapa() {
        refrescarMesasSalaActual();
    }

    /** Recarga catálogo, totales y mapa de mesas tras un cambio global de tasa (Switch T1 <-> T2). */
    public void refrescarCatalogoYMesasPorCambioDeTasa() {
        refrescarPlatos(null);
        refrescarMesasSalaActual();
        recalcularTotales();
    }

    /**
     * Tras un evento de pedidos sin carga, comprueba si la comanda activa sigue
     * pendiente; si se cobró/facturó (o desapareció), deja la mesa como
     * disponible y repinta la grilla en verde en vez de mostrarla ocupada.
     */
    private void verificarPedidoActivoTrasEvento() {
        final int idVerificar = idPedidoActivo;
        new javax.swing.SwingWorker<Pedidos, Void>() {
            @Override
            protected Pedidos doInBackground() {
                try {
                    return pedidosControlador.verPedido(idVerificar);
                } catch (Exception ex) {
                    return null;
                }
            }

            @Override
            protected void done() {
                if (idPedidoActivo != idVerificar) {
                    return; // El operador ya cambió de mesa; respuesta obsoleta.
                }
                Pedidos ped = null;
                try {
                    ped = get();
                } catch (Exception ignored) {
                }
                if (ped != null && "PENDIENTE".equalsIgnoreCase(ped.getEstado())) {
                    cargarDetallesPedidoExistente(idPedidoActivo);
                    return;
                }
                idPedidoActivo = -1;
                idMesoneroOriginal = null;
                nombreMesoneroOriginal = null;
                mesoneroQuitadoExplicito = false;
                modeloCarrito.setRowCount(0);
                fijarCabeceraMesa("MESA: " + codigoMesaSeleccionada + " (" + nombreSalaSeleccionada + ") — DISPONIBLE (Nuevo Pedido)");
                lblCabeceraMesa.setForeground(new Color(0, 102, 102));
                btnEnviarCocina.setText("Enviar a Cocina");
                btnCobrar.setEnabled(false);
                if (btnPreFactura != null) btnPreFactura.setEnabled(false);
                if (btnCortesia != null) btnCortesia.setEnabled(false);
                if (btnFuga != null) btnFuga.setEnabled(false);
                if (cbMesonero != null && cbMesonero.getItemCount() > 0) {
                    cbMesonero.setSelectedIndex(0);
                }
                recalcularTotales();
                sistema.mostrarAvisoEnBanda("Mesa " + codigoMesaSeleccionada + " liberada tras el cobro");
                refrescarMesasSalaActual();
            }
        }.execute();
    }

    /**
     * Actualiza la lista de salas disponibles y refresca las pestañas de sala.
     */
    public void actualizarSalas(List<Salas> salas, Map<Integer, String> prefijos) {
        if (salas == null) return;
        this.salasCache = new ArrayList<>(salas);
        this.prefijosPorSala = prefijos != null ? new HashMap<>(prefijos) : ServicioMesa.generarPrefijosSalas(salas);

        panelTabsSalas.removeAll();
        final long miTokenSalas = tokenActualizarSalas.incrementAndGet();
        final java.util.Map<Integer, JButton> botonesPorSala = new HashMap<>();

        Salas primeraSala = null;
        for (Salas s : salasCache) {
            if (s == null) continue;
            if (primeraSala == null) primeraSala = s;

            int id = s.getId();
            String prefijo = prefijosPorSala.getOrDefault(id, ServicioMesa.sugerirPrefijoBase(s.getNombre(), s.esBarra()));
            int cantMesas = s.getMesas();

            JButton btnTab = new JButton(s.getNombre() + " (" + prefijo + ")");
            btnTab.setFont(new Font("Segoe UI", Font.BOLD, 11));
            AjusteTextoUi.ajustarBotonAlTexto(btnTab, 110, 30);
            btnTab.setCursor(new Cursor(Cursor.HAND_CURSOR));
            btnTab.setToolTipText("Ver mesas de " + s.getNombre() + " · 0/" + cantMesas + " ocupadas");

            boolean esActiva = (id == idSalaSeleccionada);
            if (esActiva) {
                btnTab.setBackground(new Color(0, 102, 102));
                btnTab.setForeground(Color.WHITE);
            } else {
                btnTab.setBackground(new Color(235, 238, 242));
                btnTab.setForeground(new Color(50, 50, 50));
            }

            btnTab.addActionListener(e -> seleccionarSala(s));
            botonesPorSala.put(id, btnTab);
            panelTabsSalas.add(btnTab);
        }

        panelTabsSalas.revalidate();
        panelTabsSalas.repaint();

        Servicio.ConcurrenciaServicio.ejecutarAsync(
                () -> {
                    try {
                        Map<Integer, Integer> res = pedidosControlador.contarMesasOcupadasPorSala();
                        return res != null ? res : Collections.<Integer, Integer>emptyMap();
                    } catch (Exception ignored) {
                        return Collections.<Integer, Integer>emptyMap();
                    }
                },
                ocupadas -> {
                    if (miTokenSalas != tokenActualizarSalas.get()) {
                        return;
                    }
                    for (Salas s : salasCache) {
                        if (s == null) continue;
                        JButton btnTab = botonesPorSala.get(s.getId());
                        if (btnTab == null) continue;
                        String prefijo = prefijosPorSala.getOrDefault(s.getId(), ServicioMesa.sugerirPrefijoBase(s.getNombre(), s.esBarra()));
                        int cantOcupadas = ocupadas.getOrDefault(s.getId(), 0);
                        btnTab.setText(s.getNombre() + " (" + prefijo + ")");
                        btnTab.setToolTipText("Ver mesas de " + s.getNombre() + " · "
                                + cantOcupadas + "/" + s.getMesas() + " ocupadas");
                    }
                    panelTabsSalas.revalidate();
                    panelTabsSalas.repaint();
                },
                ex -> { }
        );

        // Si aún no hay sala seleccionada, seleccionar la primera
        if (idSalaSeleccionada == 0 && primeraSala != null) {
            seleccionarSala(primeraSala);
        } else if (idSalaSeleccionada > 0) {
            refrescarMesasSalaActual();
        }
    }

    /**
     * Selecciona una sala y carga su grilla de mesas con los prefijos correspondientes.
     */
    public void seleccionarSala(Salas sala) {
        if (sala == null) return;
        this.idSalaSeleccionada = sala.getId();
        this.nombreSalaSeleccionada = sala.getNombre();
        this.cantMesasSalaSeleccionada = sala.getMesas();
        this.salaSeleccionadaEsBarra = sala.esBarra();

        // Actualizar visual de los botones de pestañas
        for (java.awt.Component c : panelTabsSalas.getComponents()) {
            if (c instanceof JButton b) {
                String prefijo = prefijosPorSala.getOrDefault(sala.getId(), "");
                boolean coincide = b.getText().contains(sala.getNombre());
                if (coincide) {
                    b.setBackground(new Color(0, 102, 102));
                    b.setForeground(Color.WHITE);
                } else {
                    b.setBackground(new Color(235, 238, 242));
                    b.setForeground(new Color(50, 50, 50));
                }
            }
        }

        refrescarMesasSalaActual();
    }

    public void refrescarMesasSalaActual() {
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(this::refrescarMesasSalaActual);
            return;
        }
        if (idSalaSeleccionada <= 0 || cantMesasSalaSeleccionada <= 0) return;

        panelGrillaMesas.removeAll();
        lblEstadoSalas.setText("Cargando mesas de " + nombreSalaSeleccionada + "…");
        if (progressRefrescoMesas != null) {
            progressRefrescoMesas.setVisible(true);
        }
        if (btnRefrescarMesas != null) {
            btnRefrescarMesas.setEnabled(false);
        }

        final long tokenRevision = tokenRevisionMesas.incrementAndGet();
        final int idSalaPeticion = idSalaSeleccionada;
        final int cantMesasPeticion = cantMesasSalaSeleccionada;

        new javax.swing.SwingWorker<PanelMesasDatos, Void>() {
            @Override
            protected PanelMesasDatos doInBackground() {
                Map<Integer, Modelo.PedidosRepositorio.InfoMesaResumen> detalles =
                        pedidosControlador.consultarDetalleMesasPendientes(idSalaPeticion);
                Map<Integer, Integer> estados = new java.util.LinkedHashMap<>();
                Map<Integer, String> mesoneros = new java.util.HashMap<>();
                for (int m = 1; m <= cantMesasPeticion; m++) {
                    Modelo.PedidosRepositorio.InfoMesaResumen info = (detalles != null) ? detalles.get(m) : null;
                    if (info != null && info.idPedido() > 0) {
                        estados.put(m, info.idPedido());
                        if (info.mesoneroNombre() != null && !info.mesoneroNombre().isBlank()) {
                            mesoneros.put(m, info.mesoneroNombre());
                        }
                    } else if (detalles == null) {
                        // Respaldo de seguridad solo si falló la consulta consolidada
                        estados.put(m, pedidosControlador.buscarPedidoPendiente(m, idSalaPeticion));
                    } else {
                        estados.put(m, 0); // Mesa libre garantizada por la consulta consolidada
                    }
                }
                if (mesoneros.isEmpty()) {
                    mesoneros = pedidosControlador.consultarMesonerosMesasPendientes(idSalaPeticion);
                }
                Map<Integer, com.restaurante.shared.dto.MesaUnidaDto> unidas =
                        pedidosControlador.consultarMesasUnidasEnSala(idSalaPeticion);
                java.util.Set<Integer> porLimpiar =
                        pedidosControlador.consultarMesasPorLimpiarEnSala(idSalaPeticion);
                Map<Integer, Long> preFacturas = pedidosControlador.consultarPreFacturasActivas();
                Map<Integer, String> aliasActivos = pedidosControlador.consultarAliasActivos();
                try {
                    if (sistema != null) {
                        var ops = sistema.leerOperativasMesasActuales();
                        if (ops != null) {
                            umbralAlertaEsperaMin = parsearEnteroSeguro(ops.get(Modelo.ConfigClaves.MESA_ALERTA_ESPERA_MIN), 45);
                            umbralAlertaCuentaMin = parsearEnteroSeguro(ops.get(Modelo.ConfigClaves.MESA_ALERTA_CUENTA_MIN), 15);
                        }
                    }
                } catch (Exception ignored) {}
                return new PanelMesasDatos(estados, mesoneros, detalles, unidas, porLimpiar, preFacturas, aliasActivos);
            }

            @Override
            protected void done() {
                try {
                    if (tokenRevision != tokenRevisionMesas.get() || idSalaPeticion != idSalaSeleccionada) {
                        return; // Callback obsoleto, descartar
                    }
                    try {
                        PanelMesasDatos datos = get();
                        mostrarMesasEnGrilla(datos.estados, datos.mesoneros, datos.detalles, datos.unidas, datos.porLimpiar, datos.preFacturas, datos.aliasActivos);
                    } catch (Exception ex) {
                        lblEstadoSalas.setText("Error al cargar mesas: " + ex.getMessage());
                    }
                } finally {
                    if (tokenRevision == tokenRevisionMesas.get()) {
                        if (progressRefrescoMesas != null) {
                            progressRefrescoMesas.setVisible(false);
                        }
                        if (btnRefrescarMesas != null) {
                            btnRefrescarMesas.setEnabled(true);
                        }
                    }
                }
            }
        }.execute();
    }

    private static int parsearEnteroSeguro(String raw, int defecto) {
        if (raw == null || raw.isBlank()) return defecto;
        try {
            return Math.max(0, Integer.parseInt(raw.trim()));
        } catch (NumberFormatException ex) {
            return defecto;
        }
    }

    private record PanelMesasDatos(
            Map<Integer, Integer> estados,
            Map<Integer, String> mesoneros,
            Map<Integer, Modelo.PedidosRepositorio.InfoMesaResumen> detalles,
            Map<Integer, com.restaurante.shared.dto.MesaUnidaDto> unidas,
            java.util.Set<Integer> porLimpiar,
            Map<Integer, Long> preFacturas,
            Map<Integer, String> aliasActivos) {}

    private void mostrarMesasEnGrilla(
            Map<Integer, Integer> estados,
            Map<Integer, String> mesoneros,
            Map<Integer, Modelo.PedidosRepositorio.InfoMesaResumen> detalles) {
        mostrarMesasEnGrilla(estados, mesoneros, detalles, ultimasMesasUnidas, ultimasMesasPorLimpiar, ultimasPreFacturasActivas, ultimosAliasActivos);
    }

    private void mostrarMesasEnGrilla(
            Map<Integer, Integer> estados,
            Map<Integer, String> mesoneros,
            Map<Integer, Modelo.PedidosRepositorio.InfoMesaResumen> detalles,
            Map<Integer, com.restaurante.shared.dto.MesaUnidaDto> unidas,
            java.util.Set<Integer> porLimpiar,
            Map<Integer, Long> preFacturas,
            Map<Integer, String> aliasActivos) {
        ultimosEstadosMesas = estados != null ? new HashMap<>(estados) : new HashMap<>();
        ultimosMesonerosMesas = mesoneros != null ? new HashMap<>(mesoneros) : new HashMap<>();
        ultimosDetallesMesas = detalles != null ? new HashMap<>(detalles) : new HashMap<>();
        ultimasMesasUnidas = unidas != null ? new HashMap<>(unidas) : new HashMap<>();
        ultimasMesasPorLimpiar = porLimpiar != null ? new java.util.HashSet<>(porLimpiar) : new java.util.HashSet<>();
        ultimasPreFacturasActivas = preFacturas != null ? new HashMap<>(preFacturas) : new HashMap<>();
        ultimosAliasActivos = aliasActivos != null ? new HashMap<>(aliasActivos) : new HashMap<>();
        for (Integer idPre : ultimasPreFacturasActivas.keySet()) {
            ServicioMesa.marcarPreFactura(idPre);
        }
        panelGrillaMesas.removeAll();
        String prefijoSala = prefijosPorSala.getOrDefault(idSalaSeleccionada,
                ServicioMesa.sugerirPrefijoBase(nombreSalaSeleccionada, salaSeleccionadaEsBarra));

        Map<String, String> nombresVisuales = ServicioMesoneroNombre.resolverNombresVisualesDesdeStrings(mesoneros.values());

        long ahoraMs = System.currentTimeMillis();
        for (int i = 1; i <= cantMesasSalaSeleccionada; i++) {
            int numMesa = i;
            String codigoMesa = ServicioMesa.formatearCodigo(prefijoSala, numMesa);
            int idPed = estados.getOrDefault(numMesa, 0);
            com.restaurante.shared.dto.MesaUnidaDto vinculoUnida =
                    (idPed <= 0) ? ultimasMesasUnidas.get(numMesa) : null;
            boolean esPorLimpiar = (idPed <= 0) && (vinculoUnida == null) && ultimasMesasPorLimpiar.contains(numMesa);
            boolean ocupada = (idPed > 0);
            Long tsPre = ocupada ? ultimasPreFacturasActivas.get(idPed) : null;
            boolean prefactura = ocupada && (tsPre != null || ServicioMesa.tienePreFactura(idPed));
            String nombreMesonero = mesoneros.get(numMesa);
            String visualMesonero = (nombreMesonero != null && !nombreMesonero.isBlank())
                    ? nombresVisuales.getOrDefault(nombreMesonero.trim(), ServicioMesoneroNombre.extraerPrimerNombre(nombreMesonero))
                    : null;

            Modelo.PedidosRepositorio.InfoMesaResumen info = (detalles != null) ? detalles.get(numMesa) : null;
            String tiempo = (info != null && info.fechaTexto() != null)
                    ? ServicioMesa.formatearTiempoTranscurrido(info.fechaTexto())
                    : "";
            long minActiva = (info != null && info.fechaTexto() != null)
                    ? ServicioMesa.calcularMinutosTranscurridos(info.fechaTexto())
                    : 0L;
            Long minPre = (tsPre != null) ? Math.max(0L, (ahoraMs - tsPre) / 60_000L) : null;
            com.restaurante.shared.catalogo.AlertaRotacionMesa alertaRot = ocupada
                    ? com.restaurante.shared.catalogo.MetadatosMesaCodec.evaluarAlertaRotacion(
                            minActiva, minPre, umbralAlertaEsperaMin, umbralAlertaCuentaMin)
                    : com.restaurante.shared.catalogo.AlertaRotacionMesa.NONE;
            BigDecimal totalUsd = (info != null && info.totalUsd() != null) ? info.totalUsd() : BigDecimal.ZERO;
            String totalFmt = String.format(java.util.Locale.US, "%.2f", totalUsd);

            JButton btnMesa = new JButton();
            btnMesa.setMargin(new java.awt.Insets(4, 4, 4, 4));
            btnMesa.setIconTextGap(2);
            btnMesa.putClientProperty("numMesa", numMesa);
            btnMesa.setCursor(new Cursor(Cursor.HAND_CURSOR));
            ImageIcon iconoMesa = iconoMesaSplit();
            if (iconoMesa != null) {
                btnMesa.setIcon(iconoMesa);
                btnMesa.setHorizontalTextPosition(SwingConstants.CENTER);
                btnMesa.setVerticalTextPosition(SwingConstants.BOTTOM);
            }

            String escCodigoMesa = escapeHtml(codigoMesa);
            String badgeTiempoHtml = ServicioMesa.construirBadgeTiempoHtml(tiempo, minActiva, umbralAlertaEsperaMin);
            String escVisualMesonero = visualMesonero != null ? escapeHtml(visualMesonero) : null;
            String escTotalFmt = escapeHtml(totalFmt);
            String aliasGrupo = ocupada ? ultimosAliasActivos.getOrDefault(idPed, "") : "";
            String aliasCorto = aliasGrupo.length() > 16 ? aliasGrupo.substring(0, 15) + "…" : aliasGrupo;
            String escAliasCorto = !aliasCorto.isEmpty() ? escapeHtml(aliasCorto) : null;
            int pxCodigo = EscalaTexto.tamano(18);
            int pxSec = EscalaTexto.tamano(11);
            int pxSmall = EscalaTexto.tamano(10);
            int pxLibre = EscalaTexto.tamano(12);

            if (prefactura) {
                btnMesa.setBackground(ServicioMesa.FONDO_MESA_PREFACTURA);
                btnMesa.setForeground(Color.WHITE);
                btnMesa.setText("<html><center><span style='font-size:" + pxCodigo + "px;'><b>" + escCodigoMesa + "</b></span><br>"
                        + "<span style='font-size:" + pxSec + "px;'><b>" + (salaSeleccionadaEsBarra ? "Puesto " : "Mesa ") + numMesa + "</b>"
                        + badgeTiempoHtml + "</span><br>"
                        + "<span style='font-size:" + pxSmall + "px; background-color:#0D47A1; color:#FFFFFF; padding:1px 3px;'><b>[CUENTA]</b></span> "
                        + "<span style='font-size:" + pxSec + "px; color:#FFF176;'><b>$" + escTotalFmt + "</b></span>"
                        + (escAliasCorto != null ? "<br><span style='font-size:" + pxSmall + "px; color:#FFE082;'><b>" + escAliasCorto + "</b></span>"
                            : (escVisualMesonero != null ? "<br><span style='font-size:" + pxSmall + "px;'>" + escVisualMesonero + "</span>" : ""))
                        + "</center></html>");
                btnMesa.setToolTipText("Cuenta pedida (" + codigoMesa + ") - Pedido #" + idPed + " - $" + totalFmt
                        + (!tiempo.isEmpty() ? " · " + tiempo : "")
                        + (!aliasGrupo.isEmpty() ? " · Grupo: " + aliasGrupo : "")
                        + (nombreMesonero != null ? " (" + nombreMesonero + ")" : ""));
            } else if (ocupada) {
                btnMesa.setBackground(ServicioMesa.FONDO_MESA_OCUPADA);
                btnMesa.setForeground(Color.WHITE);
                btnMesa.setText("<html><center><span style='font-size:" + pxCodigo + "px;'><b>" + escCodigoMesa + "</b></span><br>"
                        + "<span style='font-size:" + pxSec + "px;'><b>" + (salaSeleccionadaEsBarra ? "Puesto " : "Mesa ") + numMesa + "</b>"
                        + badgeTiempoHtml + "</span><br>"
                        + (totalUsd.compareTo(BigDecimal.ZERO) > 0 ? "<span style='font-size:" + pxSec + "px; color:#FFF176;'><b>$" + escTotalFmt + "</b></span><br>" : "")
                        + (escAliasCorto != null ? "<span style='font-size:" + pxSmall + "px; color:#FFE082;'><b>" + escAliasCorto + "</b></span>"
                            : (escVisualMesonero != null ? "<span style='font-size:" + pxSec + "px;'><b>" + escVisualMesonero + "</b></span>" : "<span style='font-size:" + pxSmall + "px;'>Activa</span>"))
                        + "</center></html>");
                btnMesa.setToolTipText("Ocupada (" + codigoMesa + ") - Pedido #" + idPed
                        + (!tiempo.isEmpty() ? " · " + tiempo : "")
                        + (!aliasGrupo.isEmpty() ? " · Grupo: " + aliasGrupo : "")
                        + (totalUsd.compareTo(BigDecimal.ZERO) > 0 ? " - $" + totalFmt : "")
                        + (nombreMesonero != null ? " (" + nombreMesonero + ")" : ""));
            } else if (vinculoUnida != null) {
                String prefPrinc = prefijosPorSala.getOrDefault(vinculoUnida.idSalaPrincipal(),
                        "S" + vinculoUnida.idSalaPrincipal());
                String codigoPrinc = ServicioMesa.formatearCodigo(prefPrinc, vinculoUnida.numMesaPrincipal());
                btnMesa.setBackground(ServicioMesa.FONDO_MESA_UNIDA);
                btnMesa.setForeground(Color.WHITE);
                btnMesa.setText("<html><center><span style='font-size:" + pxCodigo + "px;'><b>" + escCodigoMesa + "</b></span><br>"
                        + "<span style='font-size:" + pxSec + "px;'><b>" + (salaSeleccionadaEsBarra ? "Puesto " : "Mesa ") + numMesa + "</b></span><br>"
                        + "<span style='font-size:" + pxSmall + "px; background-color:#4A148C; color:#FFF176; padding:1px 3px;'><b>UNIDA → " + escapeHtml(codigoPrinc) + "</b></span>"
                        + "</center></html>");
                btnMesa.setToolTipText("Unida físicamente a " + codigoPrinc + " (Pedido #"
                        + vinculoUnida.idPedidoPrincipal() + ") · Clic para abrir la cuenta principal");
            } else if (esPorLimpiar) {
                btnMesa.setBackground(ServicioMesa.FONDO_MESA_COBRADA);
                btnMesa.setForeground(Color.WHITE);
                btnMesa.setText("<html><center><span style='font-size:" + pxCodigo + "px;'><b>" + escCodigoMesa + "</b></span><br>"
                        + "<span style='font-size:" + pxSec + "px;'><b>" + (salaSeleccionadaEsBarra ? "Puesto " : "Mesa ") + numMesa + "</b></span><br>"
                        + "<span style='font-size:" + pxSmall + "px; background-color:#37474F; color:#FFF176; padding:1px 3px;'><b>POR LIMPIAR</b></span>"
                        + "</center></html>");
                btnMesa.setToolTipText("Pendiente por limpiar (" + codigoMesa + ") · Clic derecho para marcar lista");
            } else {
                btnMesa.setBackground(ServicioMesa.FONDO_MESA_LIBRE);
                btnMesa.setForeground(Color.WHITE);
                btnMesa.setText("<html><center><span style='font-size:" + pxCodigo + "px;'><b>" + escCodigoMesa + "</b></span><br>"
                        + "<span style='font-size:" + pxLibre + "px;'><b>" + (salaSeleccionadaEsBarra ? "Puesto " : "Mesa ") + numMesa + "</b></span><br>"
                        + "<span style='font-size:" + pxLibre + "px;'><b>LIBRE</b></span></center></html>");
                btnMesa.setToolTipText("Disponible (" + codigoMesa + ")");
            }

            // Resaltar si esta mesa es la actualmente abierta en el panel derecho (doble borde contrastante)
            if (numMesa == numMesaSeleccionada) {
                btnMesa.setBorder(BorderFactory.createCompoundBorder(
                        BorderFactory.createLineBorder(Color.WHITE, 1),
                        BorderFactory.createLineBorder(ServicioMesa.BORDE_MESA_SELECCIONADA, 3)));
            } else if (alertaRot == com.restaurante.shared.catalogo.AlertaRotacionMesa.CUENTA_DEMORADA) {
                btnMesa.setBorder(BorderFactory.createCompoundBorder(
                        BorderFactory.createLineBorder(ServicioMesa.BORDE_ALERTA_CUENTA, 3),
                        BorderFactory.createLineBorder(Color.WHITE, 1)));
                btnMesa.setToolTipText(btnMesa.getToolTipText()
                        + " · ⚠ Cuenta demorada (" + (minPre != null ? minPre : 0) + " min desde pre-factura)");
            } else if (alertaRot == com.restaurante.shared.catalogo.AlertaRotacionMesa.ESPERA_ALTA) {
                btnMesa.setBorder(BorderFactory.createCompoundBorder(
                        BorderFactory.createLineBorder(ServicioMesa.BORDE_ALERTA_ESPERA, 3),
                        BorderFactory.createLineBorder(Color.WHITE, 1)));
                btnMesa.setToolTipText(btnMesa.getToolTipText()
                        + " · ⚠ Espera alta (" + minActiva + " min activa)");
            } else {
                btnMesa.setBorder(BorderFactory.createLineBorder(btnMesa.getBackground().darker(), 2));
            }

            int anchoTarjeta = EscalaTexto.tamano(116);
            int altoNatural = btnMesa.getPreferredSize().height;
            int altoTarjeta = Math.max(EscalaTexto.tamano(126), altoNatural + 8);
            btnMesa.setPreferredSize(new Dimension(anchoTarjeta, altoTarjeta));
            btnMesa.setMinimumSize(new Dimension(EscalaTexto.tamano(96), Math.max(EscalaTexto.tamano(116), altoNatural + 4)));

            if (vinculoUnida != null) {
                final com.restaurante.shared.dto.MesaUnidaDto vincCtx = vinculoUnida;
                final String codigoMesaCtx = codigoMesa;
                btnMesa.addActionListener(e -> abrirMesaPrincipalDesdeUnida(vincCtx, codigoMesaCtx));
                if (politicaAcceso.permite(PoliticaAcceso.Accion.OPERAR_MESAS)) {
                    btnMesa.addMouseListener(new java.awt.event.MouseAdapter() {
                        private void intentarMenu(java.awt.event.MouseEvent ev) {
                            if (ev.isPopupTrigger()) {
                                mostrarMenuMesaUnida(btnMesa, vincCtx, codigoMesaCtx, ev.getX(), ev.getY());
                            }
                        }
                        @Override public void mousePressed(java.awt.event.MouseEvent ev) { intentarMenu(ev); }
                        @Override public void mouseReleased(java.awt.event.MouseEvent ev) { intentarMenu(ev); }
                    });
                }
            } else if (esPorLimpiar) {
                final int salaCtx = idSalaSeleccionada;
                final int mesaCtx = numMesa;
                final String codigoCtx = codigoMesa;
                btnMesa.addActionListener(e -> {
                    int r = JOptionPane.showConfirmDialog(PanelAtencionMesasSplit.this,
                            "La mesa " + codigoCtx + " está marcada como 'Por limpiar'.\n¿Marcarla lista y abrir pedido?",
                            "Mesa por limpiar", JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
                    if (r == JOptionPane.YES_OPTION) {
                        marcarMesaListaAsync(salaCtx, mesaCtx, codigoCtx, true);
                    }
                });
                if (politicaAcceso.permite(PoliticaAcceso.Accion.OPERAR_MESAS)
                        || politicaAcceso.permite(PoliticaAcceso.Accion.REGISTRAR_PEDIDOS)) {
                    btnMesa.addMouseListener(new java.awt.event.MouseAdapter() {
                        private void intentarMenu(java.awt.event.MouseEvent ev) {
                            if (ev.isPopupTrigger()) {
                                javax.swing.JPopupMenu menu = new javax.swing.JPopupMenu();
                                javax.swing.JMenuItem miLista = new javax.swing.JMenuItem("Marcar mesa " + codigoCtx + " lista (Libre)");
                                miLista.addActionListener(a -> marcarMesaListaAsync(salaCtx, mesaCtx, codigoCtx, false));
                                menu.add(miLista);
                                menu.show(btnMesa, ev.getX(), ev.getY());
                            }
                        }
                        @Override public void mousePressed(java.awt.event.MouseEvent ev) { intentarMenu(ev); }
                        @Override public void mouseReleased(java.awt.event.MouseEvent ev) { intentarMenu(ev); }
                    });
                }
            } else {
                btnMesa.addActionListener(e -> seleccionarMesaParaComanda(numMesa, codigoMesa, idPed));
                if (idPed > 0 && puedeVerMenuOperacionesMesa()) {
                    final int pedCtx = idPed;
                    final int salaCtx = idSalaSeleccionada;
                    final String nombreSalaCtx = nombreSalaSeleccionada;
                    final int mesaCtx = numMesa;
                    btnMesa.addMouseListener(new java.awt.event.MouseAdapter() {
                        private void intentarMenu(java.awt.event.MouseEvent ev) {
                            if (ev.isPopupTrigger()) {
                                mostrarMenuOperacionesMesa(btnMesa, pedCtx, salaCtx, nombreSalaCtx, mesaCtx, ev.getX(), ev.getY());
                            }
                        }
                        @Override public void mousePressed(java.awt.event.MouseEvent ev) { intentarMenu(ev); }
                        @Override public void mouseReleased(java.awt.event.MouseEvent ev) { intentarMenu(ev); }
                    });
                }
            }
            panelGrillaMesas.add(btnMesa);
        }

        ajustarColumnasGrillaMesas();
        panelGrillaMesas.revalidate();
        panelGrillaMesas.repaint();
        lblEstadoSalas.setText(nombreSalaSeleccionada + ": " + cantMesasSalaSeleccionada + (salaSeleccionadaEsBarra ? " puestos" : " mesas"));
    }

    /**
     * Rejilla responsiva: calcula columnas según el ancho visible para que cada
     * tarjeta conserve su tamaño y las mesas fluyan hacia abajo con scroll vertical.
     */
    private void ajustarColumnasGrillaMesas() {
        if (panelGrillaMesas == null || scrollMesas == null || scrollMesas.getViewport() == null) {
            return;
        }
        int ancho = scrollMesas.getViewport().getExtentSize().width;
        if (ancho <= 0) {
            ancho = scrollMesas.getWidth();
        }
        if (ancho <= 0) {
            return;
        }
        int n = panelGrillaMesas.getComponentCount();
        if (n == 0) {
            return;
        }
        int anchoObjetivo = Math.max(ANCHO_TARJETA_MESA_OBJETIVO, EscalaTexto.tamano(ANCHO_TARJETA_MESA_OBJETIVO));
        int cols = Math.max(1, (ancho - 16) / anchoObjetivo);
        cols = Math.min(cols, n);
        if (panelGrillaMesas.getLayout() instanceof java.awt.GridLayout rejilla && rejilla.getColumns() != cols) {
            rejilla.setColumns(cols);
            panelGrillaMesas.revalidate();
        }
    }

    /**
     * Altura minima util de la comanda: 6 filas visibles del pedido mas cabecera
     * de tabla, barra de ajuste de cantidad y margen.
     */
    static int alturaMinimaComanda(int altoFila) {
        return 6 * Math.max(24, altoFila) + 72;
    }

    /**
     * Divisor del panel derecho: si hay espacio, la comanda conserva su altura
     * minima util (6 filas) sin bajar el catalogo de 3 filas; si no alcanza para
     * ambos, se reparte equilibrado (45% catalogo / 55% comanda).
     */
    static int calcularDivisorComanda(int altoDisponible, int altoFila) {
        if (altoDisponible <= 0) {
            return 180;
        }
        int fila = Math.max(24, altoFila);
        int minimoComanda = alturaMinimaComanda(fila);
        int minimoCatalogo = 32 + 24 + 22 + 3 * fila;
        if (altoDisponible >= minimoComanda + minimoCatalogo) {
            return Math.min(180, altoDisponible - minimoComanda);
        }
        return Math.max(90, Math.min(180, (int) Math.round(altoDisponible * 0.45)));
    }

    private static int minimoIzquierdoSplit(int ancho) {
        int proporcion = (int) Math.round(ancho * 0.35);
        return Math.min(290, Math.max(250, proporcion));
    }

    private int minimoDerechoSplit(int ancho) {
        int proporcion = (int) Math.round(ancho * 0.35);
        int base = Math.min(EscalaTexto.tamano(420), Math.max(260, proporcion));
        int filaBotones = anchoBotonesAccionUnaFila();
        int maxPermitido = Math.max(base, ancho - minimoIzquierdoSplit(ancho));
        return Math.max(base, Math.min(filaBotones, maxPermitido));
    }

    private int anchoBotonesAccionUnaFila() {
        int suma = 40;
        for (JPanel w : wrappersBotonesEscala) {
            if (w != null && w.isVisible()) {
                suma += w.getPreferredSize().width + 6;
            }
        }
        return suma;
    }

    static int calcularDivisorHorizontal(int ancho, int minimoIzquierdo, int minimoDerecho) {
        if (ancho <= 0) {
            return 0;
        }
        int minIzq = Math.max(1, minimoIzquierdo);
        int minDer = Math.max(1, minimoDerecho);
        int objetivo = (int) Math.round(ancho * 0.42);
        int maxIzq = Math.max(minIzq, ancho - minDer);
        return Math.max(minIzq, Math.min(objetivo, maxIzq));
    }

    private void ajustarDivisorPrincipal() {
        if (splitPrincipal == null) {
            return;
        }
        int ancho = splitPrincipal.getWidth();
        if (ancho <= 0) {
            return;
        }
        int minIzq = minimoIzquierdoSplit(ancho);
        int minDer = minimoDerechoSplit(ancho);
        int actual = splitPrincipal.getDividerLocation();
        if (actual >= minIzq && actual <= ancho - minDer) {
            return;
        }
        int divisor = calcularDivisorHorizontal(ancho, minIzq, minDer);
        if (divisor != actual) {
            splitPrincipal.setDividerLocation(divisor);
        }
    }

    /**
     * Al mostrar la pestaña Split se restablece el scroll horizontal del contenedor
     * exterior y se recalcula el divisor con el ancho real ya disponible.
     */
    public void asegurarVistaInicial() {
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(this::asegurarVistaInicial);
            return;
        }
        for (Container p = getParent(); p != null; p = p.getParent()) {
            if (p instanceof JScrollPane sp && sp.getViewport() != null) {
                Point pos = sp.getViewport().getViewPosition();
                if (pos.x != 0) {
                    sp.getViewport().setViewPosition(new Point(0, pos.y));
                }
            }
        }
        ajustarDivisorPrincipal();
        if (splitDerecho != null) {
            ajustarDivisorComanda(splitDerecho);
        }
        revalidate();
        repaint();
        SwingUtilities.invokeLater(() -> {
            ajustarDivisorPrincipal();
            if (splitDerecho != null) {
                ajustarDivisorComanda(splitDerecho);
            }
            repaint();
        });
    }

    private void ajustarDivisorComanda(JSplitPane splitDerecho) {
        if (splitDerecho == null || tblCarrito == null) {
            return;
        }
        int alto = splitDerecho.getHeight();
        if (alto <= 0) {
            return;
        }
        int minimo = alturaMinimaComanda(tblCarrito.getRowHeight());
        if (alto - splitDerecho.getDividerLocation() >= minimo) {
            return; // Ya hay espacio suficiente: no pisa el ajuste manual del usuario.
        }
        int divisor = calcularDivisorComanda(alto, tblCarrito.getRowHeight());
        int minimoCatalogo = alturaMinimaCatalogoVisible();
        int minimoVisibleComanda = Math.max(90, alturaMinimaComandaVisible());
        int maximoParaComanda = alto - minimoVisibleComanda;
        if (maximoParaComanda > 0) {
            divisor = Math.min(divisor, maximoParaComanda);
            divisor = Math.max(divisor, Math.min(minimoCatalogo, maximoParaComanda));
        }
        if (divisor != splitDerecho.getDividerLocation()) {
            splitDerecho.setDividerLocation(divisor);
        }
    }

    /**
     * Al hacer 1 solo clic en una mesa, la carga instantáneamente en el lado derecho.
     */
    public void seleccionarMesaParaComanda(int numMesa, String codigoMesa, int idPedidoExistente) {
        this.numMesaSeleccionada = numMesa;
        this.codigoMesaSeleccionada = codigoMesa;
        this.idPedidoActivo = idPedidoExistente;

        // Actualizar bordes de selección en la grilla
        for (java.awt.Component c : panelGrillaMesas.getComponents()) {
            if (c instanceof JButton b) {
                Object val = b.getClientProperty("numMesa");
                if (val instanceof Integer nm && nm == numMesa) {
                    b.setBorder(BorderFactory.createCompoundBorder(
                            BorderFactory.createLineBorder(Color.WHITE, 1),
                            BorderFactory.createLineBorder(ServicioMesa.BORDE_MESA_SELECCIONADA, 3)));
                } else {
                    b.setBorder(BorderFactory.createLineBorder(b.getBackground().darker(), 2));
                }
            }
        }

        if (idPedidoExistente > 0) {
            if (politicaAcceso != null && !politicaAcceso.permite(PoliticaAcceso.Accion.CONSULTAR_PEDIDOS_PENDIENTES)) {
                JOptionPane.showMessageDialog(this,
                        "Este espacio tiene un pedido pendiente (#" + idPedidoExistente + "). Solicita a un administrador que lo gestione.",
                        "Pedido pendiente", JOptionPane.WARNING_MESSAGE);
                return;
            }
            // Mesa ocupada: Cargar su pedido pendiente en el carrito
            String aliasCabInit = ultimosAliasActivos.getOrDefault(idPedidoExistente, "");
            String sufijoAliasInit = !aliasCabInit.isEmpty() ? (" · " + aliasCabInit) : "";
            fijarCabeceraMesa("MESA: " + codigoMesa + " (" + nombreSalaSeleccionada + ")" + sufijoAliasInit
                    + " — OCUPADA [Pedido #" + idPedidoExistente + "]");
            final int idPedCab = idPedidoExistente;
            final String codCab = codigoMesa;
            final String salaCab = nombreSalaSeleccionada;
            Servicio.ConcurrenciaServicio.ejecutarAsync(
                    () -> {
                        List<com.restaurante.shared.dto.MesaUnidaDto> anexasDto =
                                pedidosControlador.consultarAnexasDePedido(idPedCab);
                        return anexasDto != null ? List.copyOf(anexasDto) : List.<com.restaurante.shared.dto.MesaUnidaDto>of();
                    },
                    anexasDto -> {
                        if (idPedidoActivo == idPedCab) {
                            ultimasAnexasPedidoActivo = anexasDto;
                            if (!anexasDto.isEmpty()) {
                                List<String> codigos = new ArrayList<>();
                                for (var a : anexasDto) {
                                    String pfx = prefijosPorSala.getOrDefault(a.idSalaSecundaria(), "S" + a.idSalaSecundaria());
                                    codigos.add(ServicioMesa.formatearCodigo(pfx, a.numMesaSecundaria()));
                                }
                                String comp = ServicioMesa.formatearMesaConAnexas(codCab, codigos, false);
                                String al = ultimosAliasActivos.getOrDefault(idPedCab, "");
                                String sufAl = !al.isEmpty() ? (" · " + al) : "";
                                fijarCabeceraMesa("MESA: " + comp + " (" + salaCab + ")" + sufAl + " — OCUPADA [Pedido #" + idPedCab + "]");
                            }
                        }
                    },
                    err -> {}
            );
            lblCabeceraMesa.setForeground(new Color(180, 40, 40));
            btnEnviarCocina.setText("Actualizar Pedido [F2]");
            btnCobrar.setEnabled(true);
            if (btnPreFactura != null) btnPreFactura.setEnabled(true);
            if (btnCortesia != null) btnCortesia.setEnabled(true);
            if (btnFuga != null) btnFuga.setEnabled(true);
            cargarMesoneros();
            cbMesonero.setSelectedIndex(0);
            preseleccionarMesoneroDelPedido(idPedidoExistente);
            cargarDetallesPedidoExistente(idPedidoExistente);
            actualizarPermisosControles();
        } else {
            // Mesa disponible: Comanda en blanco lista para agregar platos
            fijarCabeceraMesa("MESA: " + codigoMesa + " (" + nombreSalaSeleccionada + ") — DISPONIBLE (Nuevo Pedido)");
            lblCabeceraMesa.setForeground(new Color(0, 102, 102));
            btnEnviarCocina.setText("Enviar a Cocina [F2]");
            btnCobrar.setEnabled(false);
            if (btnPreFactura != null) btnPreFactura.setEnabled(false);
            if (btnCortesia != null) btnCortesia.setEnabled(false);
            if (btnFuga != null) btnFuga.setEnabled(false);
            idMesoneroOriginal = null;
            nombreMesoneroOriginal = null;
            mesoneroQuitadoExplicito = false;
            detallesExistentesCarrito.clear();
            carritoDesdePersistido = false;
            modeloCarrito.setRowCount(0);
            recalcularTotales();
            txtBuscarPlato.requestFocusInWindow();
            actualizarPermisosControles();
        }
    }

    private void actualizarPermisosControles() {
        if (politicaAcceso == null) return;
        boolean puedeRegistrar = politicaAcceso.permite(PoliticaAcceso.Accion.REGISTRAR_PEDIDOS);
        boolean puedeEditar = politicaAcceso.permite(PoliticaAcceso.Accion.EDITAR_PEDIDOS_ABIERTOS);
        boolean puedeCobrar = politicaAcceso.permite(PoliticaAcceso.Accion.COBRAR_PEDIDOS);
        boolean puedeConsultar = politicaAcceso.permite(PoliticaAcceso.Accion.CONSULTAR_PEDIDOS_PENDIENTES);
        boolean puedeMutar = idPedidoActivo > 0 ? puedeEditar : puedeRegistrar;
        if (tblCatalogoPlatos != null) tblCatalogoPlatos.setEnabled(puedeMutar);
        if (tblCarrito != null) tblCarrito.setEnabled(puedeMutar);
        if (txtBuscarPlato != null) txtBuscarPlato.setEnabled(puedeMutar);
        if (txtCantManual != null) txtCantManual.setEnabled(puedeMutar);
        if (btnMenosCant != null) btnMenosCant.setEnabled(puedeMutar);
        if (btnMasCant != null) btnMasCant.setEnabled(puedeMutar);
        if (cbMesonero != null) cbMesonero.setEnabled(puedeMutar);
        if (chkImprimirComanda != null) chkImprimirComanda.setEnabled(puedeMutar && politicaAcceso.esAdministrador());
        if (btnLimpiar != null) btnLimpiar.setEnabled(puedeMutar);
        if (btnEnviarCocina != null) btnEnviarCocina.setEnabled(puedeMutar);
        if (btnPreFactura != null) btnPreFactura.setEnabled(idPedidoActivo > 0 && puedeConsultar);
        if (btnCobrar != null) btnCobrar.setEnabled(idPedidoActivo > 0 && puedeCobrar);
        if (btnCortesia != null) {
            boolean permiteCort = politicaAcceso.permite(PoliticaAcceso.Accion.APLICAR_CORTESIA);
            boolean puedeConSup = sistema != null && politicaAcceso.permite(PoliticaAcceso.Accion.COBRAR_PEDIDOS);
            btnCortesia.setEnabled(idPedidoActivo > 0 && (permiteCort || puedeConSup));
            btnCortesia.setToolTipText(permiteCort
                    ? "Aplicar cortesía de la casa al pedido actual"
                    : "Aplicar cortesía de la casa (Requiere clave de supervisor)");
        }
        if (btnFuga != null) {
            boolean permiteFuga = politicaAcceso.permite(PoliticaAcceso.Accion.CANCELAR_CUENTA_PENDIENTE);
            boolean puedeConSup = sistema != null
                    && (politicaAcceso.permite(PoliticaAcceso.Accion.COBRAR_PEDIDOS)
                    || politicaAcceso.permite(PoliticaAcceso.Accion.OPERAR_MESAS));
            btnFuga.setEnabled(idPedidoActivo > 0 && (permiteFuga || puedeConSup));
            btnFuga.setToolTipText(permiteFuga
                    ? "Liberar la mesa anulando el pedido por retiro sin pago (Fuga / Incobrable)"
                    : "Liberar mesa por fuga / no pagó (Requiere clave de supervisor)");
        }
        if (btnOperacionesMesa != null) {
            boolean puedeOperar = puedeVerMenuOperacionesMesa();
            btnOperacionesMesa.setVisible(puedeOperar);
            btnOperacionesMesa.setEnabled(idPedidoActivo > 0 && puedeOperar);
        }
        actualizarTooltipsBotonesDeshabilitados();
    }

    private int alturaMinimaCatalogoVisible() {
        int fila = tblCatalogoPlatos != null ? Math.max(24, tblCatalogoPlatos.getRowHeight()) : 28;
        int cabeceraTabla = tblCatalogoPlatos != null && tblCatalogoPlatos.getTableHeader() != null
                ? Math.max(24, tblCatalogoPlatos.getTableHeader().getPreferredSize().height) : 28;
        return 18 + EscalaTexto.tamano(36) + cabeceraTabla + 2 * fila;
    }

    private int alturaMinimaComandaVisible() {
        int fila = tblCarrito != null ? Math.max(24, tblCarrito.getRowHeight()) : 28;
        int cabeceraTabla = tblCarrito != null && tblCarrito.getTableHeader() != null
                ? Math.max(24, tblCarrito.getTableHeader().getPreferredSize().height) : 28;
        return 24 + cabeceraTabla + 2 * fila + EscalaTexto.tamano(42);
    }

    private void actualizarAlturaMinimaSplitDerecho() {
        if (contenedorSplitDerecho == null) {
            return;
        }
        int minimo = alturaMinimaCatalogoVisible() + alturaMinimaComandaVisible() + 12;
        contenedorSplitDerecho.setPreferredSize(new Dimension(100, minimo));
        if (splitDerecho != null) {
            splitDerecho.setMinimumSize(new Dimension(200, minimo));
        }
        contenedorSplitDerecho.revalidate();
    }

    private void fijarCabeceraMesa(String texto) {
        if (lblCabeceraMesa == null) return;
        lblCabeceraMesa.putClientProperty(AjusteTextoUi.PROP_TEXTO_ENVOLVENTE,
                texto == null ? "" : texto);
        actualizarCabeceraMesaAncho();
    }

    private void actualizarCabeceraMesaAncho() {
        if (lblCabeceraMesa == null) return;
        Object plano = lblCabeceraMesa.getClientProperty(AjusteTextoUi.PROP_TEXTO_ENVOLVENTE);
        if (plano instanceof String s && !s.equals(lblCabeceraMesa.getToolTipText())) {
            lblCabeceraMesa.setToolTipText(s);
        }
        AjusteTextoUi.actualizarEtiquetaEnvolventeHtml(lblCabeceraMesa, anchoDisponibleCabeceraMesa());
    }

    private int anchoDisponibleCabeceraMesa() {
        int techo = EscalaTexto.tamano(520);
        if (pnlCabeceraSplit == null || pnlCabeceraSplit.getWidth() <= 0) {
            return EscalaTexto.tamano(280);
        }
        java.awt.Insets in = pnlCabeceraSplit.getInsets();
        int util = pnlCabeceraSplit.getWidth() - (in != null ? in.left + in.right : 20);
        int boton = btnAtajosSplit != null ? btnAtajosSplit.getPreferredSize().width + 8 : 0;
        int ancho = util - boton - 8;
        return ancho > 60 ? Math.min(ancho, techo) : EscalaTexto.tamano(280);
    }

    int alturaMinimaOperable() {
        int altoCabecera = pnlCabeceraSplit != null ? pnlCabeceraSplit.getPreferredSize().height : 0;
        int altoAcciones = pnlAccionesSplit != null ? pnlAccionesSplit.getPreferredSize().height : 0;
        return altoCabecera + altoAcciones + EscalaTexto.tamano(160) + getInsets().top + getInsets().bottom;
    }

    java.util.Set<Component> botonesConWrapperPropio() {
        return new java.util.LinkedHashSet<>(wrappersBotonesEscala);
    }

    private void aplicarEscalaTexto() {
        EscalaTexto.aplicar(this);
        actualizarCabeceraMesaAncho();
        if (lblCabeceraMesa != null) {
            lblCabeceraMesa.revalidate();
            if (pnlCabeceraSplit != null) pnlCabeceraSplit.revalidate();
        }
        // Ajustar ancho de combo mesonero para evitar truncado ("— Sin mes...") a 150%
        if (cbMesonero != null) {
            cbMesonero.setPreferredSize(new Dimension(EscalaTexto.tamano(168), EscalaTexto.tamano(28)));
        }
        if (txtBuscarPlato != null) {
            txtBuscarPlato.setPreferredSize(new Dimension(EscalaTexto.tamano(190), EscalaTexto.tamano(28)));
        }
        // Escalar columnas de catálogo y carrito para evitar truncados en Precio y Cocina a 150%
        ajustarAnchosColumnasSplitPorEscala();
        // Ajustar botones de acción al tamaño natural del texto escalado (sin wrap forzado en 1366px)
        for (JPanel wrapper : wrappersBotonesEscala) {
            Object baseObj = wrapper.getClientProperty("escala.baseSize");
            if (baseObj instanceof Dimension base) {
                int alto = Math.min(48, Math.max(base.height, EscalaTexto.tamano(34)));
                int ancho = base.width;
                if (wrapper.getComponentCount() > 0 && wrapper.getComponent(0) instanceof JButton boton) {
                    boton.setPreferredSize(null);
                    Dimension nat = boton.getPreferredSize();
                    ancho = Math.max(base.width, (nat != null ? nat.width : base.width) + 12);
                    alto = Math.max(alto, nat != null ? nat.height : alto);
                    Dimension escalada = new Dimension(ancho, alto);
                    boton.setPreferredSize(escalada);
                    wrapper.setPreferredSize(escalada);
                    wrapper.setMinimumSize(escalada);
                } else {
                    Dimension escalada = new Dimension(EscalaTexto.tamano(ancho), alto);
                    wrapper.setPreferredSize(escalada);
                    wrapper.setMinimumSize(escalada);
                }
            }
        }
        AjusteTextoUi.reajustarBotonesMarcados(panelTabsSalas, java.util.Set.of());
        actualizarAlturaMinimaSplitDerecho();
        if (ultimosEstadosMesas != null && cantMesasSalaSeleccionada > 0) {
            mostrarMesasEnGrilla(ultimosEstadosMesas, ultimosMesonerosMesas, ultimosDetallesMesas);
        }
        ajustarDivisorPrincipal();
        if (splitDerecho != null) {
            ajustarDivisorComanda(splitDerecho);
        }
        revalidate();
        repaint();
    }

    private void ajustarAnchosColumnasSplitPorEscala() {
        if (tblCatalogoPlatos != null) {
            int colPlato = tblCatalogoPlatos.convertColumnIndexToView(1);
            if (colPlato >= 0) {
                tblCatalogoPlatos.getColumnModel().getColumn(colPlato).setMinWidth(EscalaTexto.tamano(140));
                tblCatalogoPlatos.getColumnModel().getColumn(colPlato).setPreferredWidth(EscalaTexto.tamano(260));
            }
            int colPrecio = tblCatalogoPlatos.convertColumnIndexToView(2);
            if (colPrecio >= 0) {
                int anchoPrecio = EscalaTexto.tamano(165);
                tblCatalogoPlatos.getColumnModel().getColumn(colPrecio).setMinWidth(anchoPrecio);
                tblCatalogoPlatos.getColumnModel().getColumn(colPrecio).setPreferredWidth(anchoPrecio);
            }
        }
        if (tblCarrito != null) {
            int colPlato = tblCarrito.convertColumnIndexToView(1);
            if (colPlato >= 0) {
                tblCarrito.getColumnModel().getColumn(colPlato).setMinWidth(EscalaTexto.tamano(170));
                tblCarrito.getColumnModel().getColumn(colPlato).setPreferredWidth(EscalaTexto.tamano(230));
            }
            int colCant = tblCarrito.convertColumnIndexToView(2);
            if (colCant >= 0) {
                int w = EscalaTexto.tamano(54);
                tblCarrito.getColumnModel().getColumn(colCant).setMinWidth(w);
                tblCarrito.getColumnModel().getColumn(colCant).setPreferredWidth(w);
            }
            for (int mc : new int[]{3, 4}) {
                int v = tblCarrito.convertColumnIndexToView(mc);
                if (v >= 0) {
                    int w = EscalaTexto.tamano(115);
                    tblCarrito.getColumnModel().getColumn(v).setMinWidth(w);
                    tblCarrito.getColumnModel().getColumn(v).setPreferredWidth(w);
                }
            }
            int colCocina = tblCarrito.convertColumnIndexToView(7);
            if (colCocina >= 0) {
                int w = EscalaTexto.tamano(62);
                tblCarrito.getColumnModel().getColumn(colCocina).setMinWidth(EscalaTexto.tamano(54));
                tblCarrito.getColumnModel().getColumn(colCocina).setPreferredWidth(w);
                tblCarrito.getColumnModel().getColumn(colCocina).setMaxWidth(EscalaTexto.tamano(96));
            }
        }
    }

    private JPanel envolverBotonConTamano(JButton btn, int anchoMin, int altoMin) {
        JPanel wrapper = new JPanel(new BorderLayout());
        wrapper.setOpaque(false);
        int w = Math.max(anchoMin, btn.getPreferredSize().width);
        int h = Math.max(altoMin, btn.getPreferredSize().height);
        wrapper.putClientProperty("escala.baseSize", new Dimension(w, h));
        wrapper.setPreferredSize(new Dimension(w, h));
        btn.setPreferredSize(new Dimension(w, h));
        wrapper.add(btn, BorderLayout.CENTER);
        wrappersBotonesEscala.add(wrapper);
        return wrapper;
    }

    private void actualizarTooltipsBotonesDeshabilitados() {
        if (wrapBtnCobrar != null) {
            if (numMesaSeleccionada <= 0) {
                wrapBtnCobrar.setToolTipText("Primero seleccione una mesa a la izquierda");
            } else if (idPedidoActivo <= 0) {
                wrapBtnCobrar.setToolTipText("No hay comanda guardada en esta mesa para cobrar");
            } else if (politicaAcceso != null && !politicaAcceso.permite(PoliticaAcceso.Accion.COBRAR_PEDIDOS)) {
                wrapBtnCobrar.setToolTipText("Su rol no tiene permisos para cobrar pedidos");
            } else {
                wrapBtnCobrar.setToolTipText(null);
            }
        }
        if (wrapBtnPreFactura != null) {
            if (numMesaSeleccionada <= 0) {
                wrapBtnPreFactura.setToolTipText("Primero seleccione una mesa a la izquierda");
            } else if (idPedidoActivo <= 0) {
                wrapBtnPreFactura.setToolTipText("Primero guarde la comanda antes de emitir pre-factura");
            } else if (politicaAcceso != null && !politicaAcceso.permite(PoliticaAcceso.Accion.CONSULTAR_PEDIDOS_PENDIENTES)) {
                wrapBtnPreFactura.setToolTipText("Su rol no tiene permisos para consultar pedidos");
            } else {
                wrapBtnPreFactura.setToolTipText(null);
            }
        }
        if (wrapBtnEnviarCocina != null) {
            if (numMesaSeleccionada <= 0) {
                wrapBtnEnviarCocina.setToolTipText("Primero seleccione una mesa a la izquierda");
            } else if (tblCarrito != null && tblCarrito.getRowCount() <= 0) {
                wrapBtnEnviarCocina.setToolTipText("Agregue al menos un plato a la comanda");
            } else {
                wrapBtnEnviarCocina.setToolTipText(null);
            }
        }
        if (wrapBtnCortesia != null) {
            if (idPedidoActivo <= 0) {
                wrapBtnCortesia.setToolTipText("No hay pedido activo para aplicar cortesía");
            } else {
                wrapBtnCortesia.setToolTipText(null);
            }
        }
        if (wrapBtnFuga != null) {
            if (idPedidoActivo <= 0) {
                wrapBtnFuga.setToolTipText("No hay pedido activo para anular por fuga");
            } else {
                wrapBtnFuga.setToolTipText(null);
            }
        }
    }

    private void asegurarVisibilidadFilaCarrito(int fila) {
        if (tblCarrito == null || fila < 0) return;
        SwingUtilities.invokeLater(() -> {
            if (fila < tblCarrito.getRowCount()) {
                Rectangle rect = tblCarrito.getCellRect(fila, 0, true);
                tblCarrito.scrollRectToVisible(rect);
            }
        });
    }

    /** Acción explícita para dejar el pedido sin mesonero (con confirmación). */
    private void quitarMesoneroAsignado() {
        int confirm = JOptionPane.showConfirmDialog(this,
                "¿Quitar al mesonero asignado? Al guardar, el pedido quedará sin mesonero.",
                "Quitar mesonero", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (confirm != JOptionPane.YES_OPTION) {
            return;
        }
        idMesoneroOriginal = null;
        nombreMesoneroOriginal = null;
        cbMesonero.setSelectedIndex(0);
        mesoneroQuitadoExplicito = true;
        sistema.mostrarAvisoEnBanda("Asignación de mesonero retirada; se guardará sin mesonero.");
    }

    /** Al abrir una mesa ocupada, deja seleccionado el mesonero del pedido para no sobrescribirlo.
     * El combo solo lista mesoneros 100% activos; si el asignado ya no lo está, se avisa y
     * se conserva la asignación original salvo que se elija explícitamente otro activo. */
    private void preseleccionarMesoneroDelPedido(int idPedido) {
        idMesoneroOriginal = null;
        nombreMesoneroOriginal = null;
        mesoneroQuitadoExplicito = false;
        final long miTokenMesonero = tokenPreseleccionMesonero.incrementAndGet();
        new javax.swing.SwingWorker<Pedidos, Void>() {
            @Override
            protected Pedidos doInBackground() {
                return pedidosControlador.verPedido(idPedido);
            }

            @Override
            protected void done() {
                try {
                    if (miTokenMesonero != tokenPreseleccionMesonero.get() || idPedidoActivo != idPedido) {
                        return; // El operador ya cambió de mesa; respuesta obsoleta.
                    }
                    Pedidos ped = get();
                    if (ped == null || ped.getIdMesonero() == null || ped.getIdMesonero() <= 0) {
                        cbMesonero.setSelectedIndex(0);
                        return;
                    }
                    for (int i = 0; i < cbMesonero.getItemCount(); i++) {
                        Object item = cbMesonero.getItemAt(i);
                        if (item instanceof Mesonero m && m.getId() == ped.getIdMesonero()) {
                            idMesoneroOriginal = ped.getIdMesonero();
                            nombreMesoneroOriginal = ped.getMesoneroNombre();
                            cbMesonero.setSelectedIndex(i);
                            return;
                        }
                    }
                    idMesoneroOriginal = ped.getIdMesonero();
                    nombreMesoneroOriginal = ped.getMesoneroNombre();
                    cbMesonero.setSelectedIndex(0);
                    sistema.mostrarAvisoEnBanda("El mesonero asignado ('"
                            + (nombreMesoneroOriginal != null ? nombreMesoneroOriginal : ("#" + idMesoneroOriginal))
                            + "') ya no está activo; seleccione uno activo, use Quitar para liberarlo o se conservará la asignación.");
                } catch (Exception ex) {
                    java.util.logging.Logger.getLogger(PanelAtencionMesasSplit.class.getName())
                            .log(java.util.logging.Level.WARNING, "No se pudo preseleccionar el mesonero del pedido #" + idPedido + ": " + ex.getMessage());
                }
            }
        }.execute();
    }

    private void cargarDetallesPedidoExistente(int idPedido) {
        final long tokenRevision = tokenRevisionPedido.incrementAndGet();
        modeloCarrito.setRowCount(0);
        new javax.swing.SwingWorker<List<DetallePedido>, Void>() {
            @Override
            protected List<DetallePedido> doInBackground() {
                return pedidosControlador.verPedidoDetalle(idPedido);
            }

            @Override
            protected void done() {
                if (tokenRevision != tokenRevisionPedido.get() || idPedido != idPedidoActivo) {
                    return; // Callback obsoleto, descartar
                }
                try {
                    List<DetallePedido> detalles = get();
                    carritoDesdePersistido = !detalles.isEmpty();
                    detallesExistentesCarrito.clear();
                    cantidadesPersistidasPorClave.clear();
                    cantidadesPersistidasPorClave.putAll(construirMapaCantidadesPersistidas(detalles));
                    for (int fila = 0; fila < detalles.size(); fila++) {
                        DetallePedido d = detalles.get(fila);
                        detallesExistentesCarrito.put(fila, d);
                        int idPlato = (d.getIdPlato() != null && d.getIdPlato() > 0) ? d.getIdPlato() : (d.getId() > 0 ? -d.getId() : 0);
                        if (!platosPorId.containsKey(idPlato)) {
                            Platos platoDummy = new Platos();
                            platoDummy.setId(idPlato);
                            platoDummy.setNombre(d.getNombre());
                            platoDummy.setMonedaBase(d.getMonedaBase() != null && !d.getMonedaBase().isBlank() ? d.getMonedaBase() : "VES");
                            platoDummy.setAplicaIva(d.getAplicaIva() != null ? d.getAplicaIva() : false);
                            platoDummy.setPrecioIncluyeIva(Boolean.TRUE.equals(d.getPrecioIncluyeIva()) && platoDummy.isAplicaIva());
                            platosPorId.put(idPlato, platoDummy);
                        }
                        BigDecimal precio = d.getPrecioDecimal().setScale(2, RoundingMode.HALF_UP);
                        BigDecimal sub = precio.multiply(BigDecimal.valueOf(d.getCantidad())).setScale(2, RoundingMode.HALF_UP);
                        BigDecimal tasa = sistema.getTasaActual();
                        String mBase = d.getMonedaBase() != null && !d.getMonedaBase().isBlank() ? d.getMonedaBase() : "VES";
                        modeloCarrito.addRow(new Object[]{
                                idPlato,
                                d.getNombre(),
                                d.getCantidad(),
                                Sistema.formatearMontoCelda(precio, mBase, tasa),
                                Sistema.formatearMontoCelda(sub, mBase, tasa),
                                d.getComentario() != null ? d.getComentario() : "",
                                unirIdsVariantes(d.getIdsOpcionesVariantes()),
                                d.isEnviarCocina(),
                                d.getVariantes() != null ? d.getVariantes().trim() : ""
                        });
                    }
                    recalcularTotales();
                } catch (Exception ex) {
                    sistema.mostrarAvisoEnBanda("Error al cargar comanda existente: " + ex.getMessage());
                }
            }
        }.execute();
    }

    private void cargarCatalogoPlatosInicial() {
        filtrarCatalogoPlatos("");
    }

    private void filtrarCatalogoPlatos(String filtro) {
        final long miTokenFiltro = tokenFiltroPlatos.incrementAndGet();
        filtroSplitEnCurso = true;
        new javax.swing.SwingWorker<List<Platos>, Void>() {
            @Override
            protected List<Platos> doInBackground() {
                String hoy = java.time.LocalDate.now().toString();
                List<Platos> platos = platosControlador.listarPlatosParaVenta(filtro, hoy);
                return platos != null ? platos : java.util.Collections.emptyList();
            }

            @Override
            protected void done() {
                try {
                    if (miTokenFiltro != tokenFiltroPlatos.get()) {
                        return;
                    }
                    List<Platos> platos = get();
                    int filaSel = tblCatalogoPlatos.getSelectedRow();
                    Integer idSel = (filaSel >= 0 && filaSel < tblCatalogoPlatos.getRowCount())
                            ? (Integer) Tables.valorModelo(tblCatalogoPlatos, filaSel, 0) : null;
                    platosPorId.clear();
                    modeloCatalogoPlatos.setRowCount(0);
                    int filaRestaurar = -1;
                    if (platos != null) {
                        BigDecimal tasa = sistema.getTasaActual();
                        for (Platos p : platos) {
                            platosPorId.put(p.getId(), p);
                            String moneda = p.getMonedaBase() != null ? p.getMonedaBase().toUpperCase() : "USD";
                            BigDecimal precioPrimario = "VES".equals(moneda) && p.getPrecioVes() != null
                                    ? p.getPrecioVes()
                                    : (p.getPrecioUsd() != null ? p.getPrecioUsd() : p.getPrecioDecimal());
                            if (precioPrimario == null) precioPrimario = BigDecimal.ZERO;
                            precioPrimario = precioPrimario.setScale(2, RoundingMode.HALF_UP);

                            String displayPrecio;
                            if ("VES".equals(moneda)) {
                                BigDecimal refUsd = (tasa != null && tasa.signum() > 0)
                                        ? precioPrimario.divide(tasa, 2, RoundingMode.HALF_UP)
                                        : BigDecimal.ZERO;
                                displayPrecio = "Bs. " + String.format(java.util.Locale.US, "%.2f", precioPrimario)
                                        + " ($ " + String.format(java.util.Locale.US, "%.2f", refUsd) + ")";
                            } else {
                                BigDecimal refVes = (tasa != null && tasa.signum() > 0)
                                        ? precioPrimario.multiply(tasa).setScale(2, RoundingMode.HALF_UP)
                                        : BigDecimal.ZERO;
                                displayPrecio = "$ " + String.format(java.util.Locale.US, "%.2f", precioPrimario)
                                        + " (Bs. " + String.format(java.util.Locale.US, "%.2f", refVes) + ")";
                            }
                            if (!p.isPrecioClasificado()) {
                                displayPrecio = "[Sin clasificar] " + displayPrecio;
                            }

                            modeloCatalogoPlatos.addRow(new Object[]{
                                    p.getId(),
                                    p.getNombre(),
                                    displayPrecio
                            });
                            if (idSel != null && idSel.equals(p.getId())) {
                                filaRestaurar = modeloCatalogoPlatos.getRowCount() - 1;
                            }
                        }
                    }
                    java.util.List<String> monedasCat = new java.util.ArrayList<>();
                    if (platos != null) {
                        for (Platos p : platos) {
                            monedasCat.add(p.getMonedaBase());
                        }
                    }
                    Tables.fijarCabeceraMoneda(tblCatalogoPlatos, 2, monedasCat);
                    if (filaRestaurar >= 0 && filaRestaurar < tblCatalogoPlatos.getRowCount()) {
                        tblCatalogoPlatos.setRowSelectionInterval(filaRestaurar, filaRestaurar);
                    } else if (tblCatalogoPlatos.getRowCount() > 0) {
                        tblCatalogoPlatos.setRowSelectionInterval(0, 0);
                    }
                    if (desplazarAPlatoIdSplit != null) {
                        int objetivo = desplazarAPlatoIdSplit;
                        desplazarAPlatoIdSplit = null;
                        for (int i = 0; i < modeloCatalogoPlatos.getRowCount(); i++) {
                            Object v = modeloCatalogoPlatos.getValueAt(i, 0);
                            if (v != null && String.valueOf(objetivo).equals(v.toString())) {
                                int filaV = tblCatalogoPlatos.convertRowIndexToView(i);
                                if (filaV >= 0) {
                                    tblCatalogoPlatos.setRowSelectionInterval(filaV, filaV);
                                    tblCatalogoPlatos.scrollRectToVisible(tblCatalogoPlatos.getCellRect(filaV, 0, true));
                                }
                                break;
                            }
                        }
                    }
                    RendererPlato renderer = new RendererPlato(platosPorId);
                    for (int i = 0; i < tblCatalogoPlatos.getColumnCount(); i++) {
                        if (Tables.ID_COLUMNA_MONEDA.equals(tblCatalogoPlatos.getColumnModel().getColumn(i).getIdentifier())) {
                            continue;
                        }
                        tblCatalogoPlatos.getColumnModel().getColumn(i).setCellRenderer(renderer);
                    }
                    tblCatalogoPlatos.repaint();
                    filtroSplitEnCurso = false;
                    if (agregarAlCompletarFiltroSplit) {
                        agregarAlCompletarFiltroSplit = false;
                        if (tblCatalogoPlatos.getSelectedRow() < 0 && tblCatalogoPlatos.getRowCount() > 0) {
                            tblCatalogoPlatos.setRowSelectionInterval(0, 0);
                        }
                        if (tblCatalogoPlatos.getRowCount() > 0) {
                            agregarPlatoSeleccionadoAlCarrito();
                        }
                    }
                } catch (Exception ignored) {
                    if (miTokenFiltro == tokenFiltroPlatos.get()) {
                        filtroSplitEnCurso = false;
                        agregarAlCompletarFiltroSplit = false;
                    }
                }
            }
        }.execute();
    }

    private void agregarPlatoSeleccionadoAlCarrito() {
        if (numMesaSeleccionada <= 0) {
            sistema.mostrarAvisoEnBanda("Primero selecciona una mesa a la izquierda");
            return;
        }

        int fila = tblCatalogoPlatos.getSelectedRow();
        if (fila < 0) return;

        int idPlato = (int) Tables.valorModelo(tblCatalogoPlatos, fila, 0);
        Platos platoObj = platosPorId.get(idPlato);
        if (platoObj != null && !platoObj.isPrecioClasificado()) {
            sistema.mostrarAvisoEnBanda("El producto '" + platoObj.getNombre() + "' no está clasificado con moneda/IVA.");
            JOptionPane.showMessageDialog(this,
                    "El producto '" + platoObj.getNombre() + "' no tiene moneda base ni condición de IVA clasificadas.\n" +
                            "Debe editarse y guardarse en el catálogo de platos antes de poder agregarse a pedidos.",
                    "Producto sin clasificar", JOptionPane.WARNING_MESSAGE);
            return;
        }

        // N2: Verificar si el plato tiene variantes y mostrar diálogo de selección
        DialogoSeleccionVariantes.Seleccion seleccionVar = seleccionarVariantesParaPlato(idPlato, platoObj);
        if (seleccionVar == null) {
            // Usuario canceló el diálogo
            return;
        }
        String variantesStr = seleccionVar.idsComoTexto();
        String variantesTexto = seleccionVar.textoResumen();

        // Feedback visual verde de confirmacion al agregar
        tblCatalogoPlatos.setSelectionBackground(new Color(144, 238, 144));
        javax.swing.Timer timerFeedback = new javax.swing.Timer(300, ev -> {
            tblCatalogoPlatos.setSelectionBackground(javax.swing.UIManager.getColor("Table.selectionBackground"));
        });
        timerFeedback.setRepeats(false);
        timerFeedback.start();

        String nombre = (String) Tables.valorModelo(tblCatalogoPlatos, fila, 1);
        insertarFilaEnCarritoSplit(idPlato, nombre, platoObj, variantesStr, variantesTexto);
    }

    private void insertarFilaEnCarritoSplit(
            int idPlato, String nombre, Platos platoObj, String variantesStr, String variantesTexto) {
        String moneda = (platoObj != null && platoObj.getMonedaBase() != null) ? platoObj.getMonedaBase().toUpperCase() : "USD";
        BigDecimal precio;
        if (platoObj != null) {
            precio = "VES".equals(moneda) && platoObj.getPrecioVes() != null
                    ? platoObj.getPrecioVes()
                    : (platoObj.getPrecioUsd() != null ? platoObj.getPrecioUsd() : platoObj.getPrecioDecimal());
        } else {
            precio = BigDecimal.ZERO;
        }
        if (precio == null) precio = BigDecimal.ZERO;
        precio = precio.setScale(2, RoundingMode.HALF_UP);

        String idsNuevos = variantesStr == null ? "" : variantesStr.trim();
        String textoNuevo = variantesTexto == null ? "" : variantesTexto.trim();
        BigDecimal tasa = sistema.getTasaActual();
        // Si ya existe en el carrito, sumar 1 (pero solo si las variantes coinciden en IDs y texto)
        for (int i = 0; i < modeloCarrito.getRowCount(); i++) {
            int idFila = (int) modeloCarrito.getValueAt(i, 0);
            if (idFila == idPlato) {
                String variantesExistentes = java.util.Objects.toString(modeloCarrito.getValueAt(i, 6), "").trim();
                String textoExistente = modeloCarrito.getColumnCount() > 8
                        ? java.util.Objects.toString(modeloCarrito.getValueAt(i, 8), "").trim()
                        : "";
                boolean coincideVariante = (!variantesExistentes.isEmpty() || !idsNuevos.isEmpty())
                        ? (variantesExistentes.equals(idsNuevos) && textoExistente.equalsIgnoreCase(textoNuevo))
                        : textoExistente.equalsIgnoreCase(textoNuevo);
                if (coincideVariante) {
                    int cantActual = (int) modeloCarrito.getValueAt(i, 2);
                    if (cantActual >= Modelo.DetallePedido.CANTIDAD_MAXIMA_POR_PLATO) {
                        sistema.mostrarAvisoEnBanda("La cantidad máxima por plato es " + Modelo.DetallePedido.CANTIDAD_MAXIMA_POR_PLATO);
                        return;
                    }
                    int nuevaCant = cantActual + 1;
                    modeloCarrito.setValueAt(nuevaCant, i, 2);
                    BigDecimal sub = precio.multiply(BigDecimal.valueOf(nuevaCant)).setScale(2, RoundingMode.HALF_UP);
                    modeloCarrito.setValueAt(Sistema.formatearMontoCelda(sub, moneda, tasa), i, 4);
                    tblCarrito.setRowSelectionInterval(i, i);
                    asegurarVisibilidadFilaCarrito(i);
                    txtCantManual.setText(String.valueOf(nuevaCant));
                    recalcularTotales();
                    autoLimpiarFiltroSplitTrasAgregar(idPlato);
                    return;
                }
            }
        }

        // Si no existe, agregar nueva fila con cantidad 1
        modeloCarrito.addRow(new Object[]{
                idPlato,
                nombre,
                1,
                Sistema.formatearMontoCelda(precio, moneda, tasa),
                Sistema.formatearMontoCelda(precio, moneda, tasa),
                "",          // Columna 5: Comentario libre del ítem
                idsNuevos,   // Columna 6 (oculta): IDs de opciones de variantes seleccionadas
                platoObj != null ? platoObj.enviarCocinaEfectivo() : Boolean.TRUE, // Columna 7: enviar este ítem a cocina
                textoNuevo   // Columna 8 (oculta): resumen textual de variantes (para vista y preservación)
        });
        int indexNuevo = modeloCarrito.getRowCount() - 1;
        tblCarrito.setRowSelectionInterval(indexNuevo, indexNuevo);
        asegurarVisibilidadFilaCarrito(indexNuevo);
        txtCantManual.setText("1");
        recalcularTotales();
        autoLimpiarFiltroSplitTrasAgregar(idPlato);
    }

    private static String unirIdsVariantes(java.util.List<Integer> ids) {
        if (ids == null || ids.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (Integer id : ids) {
            if (id == null) continue;
            if (sb.length() > 0) sb.append(',');
            sb.append(id.intValue());
        }
        return sb.toString();
    }

    private java.util.List<Integer> leerIdsVariantes(int fila) {
        java.util.List<Integer> ids = new ArrayList<>();
        String texto = java.util.Objects.toString(modeloCarrito.getValueAt(fila, 6), "");
        if (texto.isBlank()) return ids;
        for (String token : texto.split(",")) {
            try {
                int id = Integer.parseInt(token.trim());
                if (id > 0) ids.add(id);
            } catch (NumberFormatException ignored) { }
        }
        return ids;
    }

    private void mostrarComandasEnviadas() {
        if (idPedidoActivo <= 0) {
            sistema.mostrarAvisoEnBanda("Seleccione una mesa con pedido activo para ver las comandas ya enviadas.");
            return;
        }
        final int idPedido = idPedidoActivo;
        new javax.swing.SwingWorker<List<Modelo.ComandaMarcha>, Void>() {
            @Override
            protected List<Modelo.ComandaMarcha> doInBackground() {
                return pedidosControlador.listarComandasMarchas(idPedido);
            }

            @Override
            protected void done() {
                try {
                    mostrarDialogoComandasEnviadas(idPedido, get());
                } catch (Exception ex) {
                    sistema.mostrarAvisoEnBanda("No se pudieron consultar las comandas enviadas: " + ex.getMessage());
                }
            }
        }.execute();
    }

    /**
     * Diálogo de comandas ya enviadas con acciones de reimpresión y reenvío por comanda
     * seleccionada. Reenviar lo valida el repositorio (anti-duplicado inteligente): la
     * respuesta repetida no crea otra marcha en cocina.
     */
    private void mostrarDialogoComandasEnviadas(int idPedido, List<Modelo.ComandaMarcha> marchas) {
        StringBuilder sb = new StringBuilder();
        if (marchas == null || marchas.isEmpty()) {
            sb.append("Sin comandas enviadas todavía en esta mesa.");
        } else {
            for (Modelo.ComandaMarcha marcha : marchas) {
                sb.append("Comanda #").append(marcha.secuencia()).append(" · ")
                        .append(marcha.tipo()).append('\n');
                for (Modelo.MovimientoComanda mov : marchasMovimientos(marcha)) {
                    sb.append("  ").append(mov.accion()).append(' ').append(mov.cantidad())
                            .append("× ").append(mov.nombre());
                    if (mov.variantes() != null && !mov.variantes().isBlank()) {
                        sb.append(" (").append(mov.variantes()).append(')');
                    }
                    if (mov.comentario() != null && !mov.comentario().isBlank()) {
                        sb.append(" «").append(mov.comentario()).append('»');
                    }
                    sb.append('\n');
                }
            }
        }
        javax.swing.JTextArea area = new javax.swing.JTextArea(sb.toString(), 16, 52);
        area.setEditable(false);
        area.setFont(new Font("Segoe UI", Font.PLAIN, 12));

        javax.swing.JPanel panel = new javax.swing.JPanel(new java.awt.BorderLayout(0, 8));
        panel.add(new JScrollPane(area), java.awt.BorderLayout.CENTER);
        if (marchas != null && !marchas.isEmpty()) {
            javax.swing.JComboBox<Modelo.ComandaMarcha> selComanda = new javax.swing.JComboBox<>(
                    marchas.toArray(new Modelo.ComandaMarcha[0]));
            selComanda.setName("selComandaCaja");
            selComanda.setRenderer(new javax.swing.DefaultListCellRenderer() {
                @Override
                public java.awt.Component getListCellRendererComponent(javax.swing.JList<?> list, Object value,
                        int index, boolean isSelected, boolean cellHasFocus) {
                    javax.swing.JLabel etiqueta = (javax.swing.JLabel) super.getListCellRendererComponent(
                            list, value, index, isSelected, cellHasFocus);
                    if (value instanceof Modelo.ComandaMarcha marcha) {
                        etiqueta.setText("Comanda #" + marcha.secuencia() + " — " + marcha.tipo()
                                + " (" + marcha.movimientos().size() + " línea(s))");
                    }
                    return etiqueta;
                }
            });
            javax.swing.JButton btnReimprimir = new javax.swing.JButton("🖨 Reimprimir comanda");
            btnReimprimir.setName("btnReimprimirComandaCaja");
            javax.swing.JButton btnReenviar = new javax.swing.JButton("↪ Reenviar a cocina");
            btnReenviar.setName("btnReenviarComandaCaja");
            javax.swing.JPanel filaAcciones = new javax.swing.JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.RIGHT, 6, 0));
            filaAcciones.add(selComanda);
            filaAcciones.add(btnReimprimir);
            filaAcciones.add(btnReenviar);
            panel.add(filaAcciones, java.awt.BorderLayout.SOUTH);

            javax.swing.JDialog dialogo = new javax.swing.JDialog(
                    javax.swing.SwingUtilities.getWindowAncestor(PanelAtencionMesasSplit.this),
                    "Comandas enviadas — Mesa #" + numMesaSeleccionada,
                    java.awt.Dialog.ModalityType.APPLICATION_MODAL);
            btnReimprimir.addActionListener(e -> {
                Modelo.ComandaMarcha elegida = (Modelo.ComandaMarcha) selComanda.getSelectedItem();
                if (elegida == null) return;
                ejecutarAccionComandaCaja(dialogo, idPedido, elegida.secuencia(), true);
            });
            btnReenviar.addActionListener(e -> {
                Modelo.ComandaMarcha elegida = (Modelo.ComandaMarcha) selComanda.getSelectedItem();
                if (elegida == null) return;
                ejecutarAccionComandaCaja(dialogo, idPedido, elegida.secuencia(), false);
            });
            dialogo.setContentPane(panel);
            dialogo.pack();
            dialogo.setLocationRelativeTo(PanelAtencionMesasSplit.this);
            dialogo.setVisible(true);
        } else {
            JOptionPane.showMessageDialog(PanelAtencionMesasSplit.this,
                    panel,
                    "Comandas enviadas — Mesa #" + numMesaSeleccionada,
                    JOptionPane.INFORMATION_MESSAGE);
        }
    }

    private static List<Modelo.MovimientoComanda> marchasMovimientos(Modelo.ComandaMarcha marcha) {
        return marcha.movimientos() == null ? List.of() : marcha.movimientos();
    }

    private void ejecutarAccionComandaCaja(javax.swing.JDialog dialogo, int idPedido, int secuencia,
            boolean reimprimir) {
        String actor = sistema != null ? sistema.getNombreUsuarioActual() : "Sistema";
        new javax.swing.SwingWorker<Object, Void>() {
            @Override
            protected Object doInBackground() {
                return reimprimir
                        ? pedidosControlador.reimprimirComanda(idPedido, secuencia, actor)
                        : pedidosControlador.reenviarComanda(idPedido, secuencia, actor);
            }

            @Override
            protected void done() {
                try {
                    Object resultado = get();
                    dialogo.dispose();
                    if (reimprimir) {
                        sistema.mostrarAvisoEnBanda(
                                "Reimpresión de la comanda #" + secuencia + " enviada a la impresora de cocina.");
                    } else if (resultado instanceof com.restaurante.shared.dto.ResultadoReenvioComandaDto dto) {
                        if (dto.repetida()) {
                            sistema.mostrarAvisoEnBanda("La comanda #" + secuencia
                                    + " ya había sido reenviada (nueva comanda #" + dto.secuenciaNueva()
                                    + "); no se duplicó en cocina.");
                        } else {
                            sistema.mostrarAvisoEnBanda("Comanda #" + secuencia
                                    + " reenviada a cocina como comanda #" + dto.secuenciaNueva() + ".");
                            mostrarComandasEnviadas();
                        }
                    }
                } catch (Exception ex) {
                    sistema.mostrarAvisoEnBanda("No se pudo " + (reimprimir ? "reimprimir" : "reenviar")
                            + " la comanda #" + secuencia + ": " + ex.getMessage());
                }
            }
        }.execute();
    }

    private DialogoSeleccionVariantes.Seleccion seleccionarVariantesParaPlato(int idPlato, Platos platoObj) {
        com.restaurante.swing.cliente.AdaptadorVariantesHttp adaptador =
                sistema != null ? sistema.getAdaptadorVariantesHttp() : null;
        return DialogoSeleccionVariantes.seleccionar(
                this,
                idPlato,
                platoObj,
                adaptador,
                sistema != null ? sistema::mostrarAvisoEnBanda : null);
    }

    /**
     * Filtro rápido: tras agregar un plato, limpia el filtro y muestra la lista
     * completa dejando seleccionado y visible el plato elegido.
     */
    private void autoLimpiarFiltroSplitTrasAgregar(int idPlato) {
        if (chkFiltroRapidoSplit != null && chkFiltroRapidoSplit.isSelected()
                && txtBuscarPlato != null && !txtBuscarPlato.getText().trim().isEmpty()) {
            desplazarAPlatoIdSplit = idPlato;
            txtBuscarPlato.setText("");
            filtrarCatalogoPlatos("");
        }
    }

    private void ajustarCantidadFilaSeleccionada(int delta) {
        int fila = tblCarrito.getSelectedRow();
        if (fila < 0) return;

        int cantActual = (int) modeloCarrito.getValueAt(fila, 2);
        int nuevaCant = cantActual + delta;
        if (nuevaCant <= 0) {
            modeloCarrito.removeRow(fila);
            recalcularTotales();
            return;
        }
        if (nuevaCant > DetallePedido.CANTIDAD_MAXIMA_POR_PLATO) {
            sistema.mostrarAvisoEnBanda("Cantidad máxima permitida: " + DetallePedido.CANTIDAD_MAXIMA_POR_PLATO);
            return;
        }

        BigDecimal precio = Sistema.importeMonetario(modeloCarrito.getValueAt(fila, 3));
        String moneda = resolverMonedaFilaCarrito(fila);
        BigDecimal tasa = sistema.getTasaActual();
        BigDecimal sub = precio.multiply(BigDecimal.valueOf(nuevaCant)).setScale(2, RoundingMode.HALF_UP);
        modeloCarrito.setValueAt(nuevaCant, fila, 2);
        modeloCarrito.setValueAt(Sistema.formatearMontoCelda(sub, moneda, tasa), fila, 4);
        txtCantManual.setText(String.valueOf(nuevaCant));
        recalcularTotales();
    }

    private void aplicarCantidadManual() {
        int fila = tblCarrito.getSelectedRow();
        if (fila < 0) return;

        try {
            int cant = Integer.parseInt(txtCantManual.getText().trim());
            if (cant <= 0) {
                modeloCarrito.removeRow(fila);
            } else if (cant > DetallePedido.CANTIDAD_MAXIMA_POR_PLATO) {
                sistema.mostrarAvisoEnBanda("Cantidad máxima permitida: " + DetallePedido.CANTIDAD_MAXIMA_POR_PLATO);
                txtCantManual.setText(String.valueOf(modeloCarrito.getValueAt(fila, 2)));
            } else {
                BigDecimal precio = Sistema.importeMonetario(modeloCarrito.getValueAt(fila, 3));
                String moneda = resolverMonedaFilaCarrito(fila);
                BigDecimal tasa = sistema.getTasaActual();
                BigDecimal sub = precio.multiply(BigDecimal.valueOf(cant)).setScale(2, RoundingMode.HALF_UP);
                modeloCarrito.setValueAt(cant, fila, 2);
                modeloCarrito.setValueAt(Sistema.formatearMontoCelda(sub, moneda, tasa), fila, 4);
            }
            recalcularTotales();
        } catch (NumberFormatException ex) {
            txtCantManual.setText(String.valueOf(modeloCarrito.getValueAt(fila, 2)));
        }
    }

    private void eliminarFilaSeleccionada() {
        int fila = tblCarrito.getSelectedRow();
        if (fila >= 0) {
            Object[] respaldoFila = new Object[modeloCarrito.getColumnCount()];
            for (int c = 0; c < respaldoFila.length; c++) {
                respaldoFila[c] = modeloCarrito.getValueAt(fila, c);
            }
            DetallePedido respaldoDet = detallesExistentesCarrito.get(fila);
            modeloCarrito.removeRow(fila);
            detallesExistentesCarrito.remove(fila);
            Map<Integer, DetallePedido> temp = new HashMap<>();
            for (Map.Entry<Integer, DetallePedido> e : detallesExistentesCarrito.entrySet()) {
                if (e.getKey() > fila) {
                    temp.put(e.getKey() - 1, e.getValue());
                } else if (e.getKey() < fila) {
                    temp.put(e.getKey(), e.getValue());
                }
            }
            detallesExistentesCarrito.clear();
            detallesExistentesCarrito.putAll(temp);
            recalcularTotales();

            if (modeloCarrito.getRowCount() == 0 && idPedidoActivo > 0 && !cantidadesPersistidasPorClave.isEmpty()) {
                boolean iniciado = iniciarRetiroUltimoItemYCancelar();
                if (!iniciado) {
                    modeloCarrito.insertRow(fila, respaldoFila);
                    if (respaldoDet != null) {
                        detallesExistentesCarrito.put(fila, respaldoDet);
                    }
                    recalcularTotales();
                }
            }
        }
    }

    static Map<String, Integer> construirMapaCantidadesPersistidas(List<DetallePedido> detalles) {
        Map<String, Integer> mapa = new java.util.LinkedHashMap<>();
        if (detalles == null) return mapa;
        for (DetallePedido d : detalles) {
            if (d == null || d.getCantidad() <= 0) continue;
            mapa.merge(claveProductoVariantesSplit(d), d.getCantidad(), Integer::sum);
        }
        return mapa;
    }

    static String detectarRetirosContraPersistido(Map<String, Integer> persistidas, List<DetallePedido> actuales) {
        if (persistidas == null || persistidas.isEmpty()) return null;
        Map<String, Integer> ahora = construirMapaCantidadesPersistidas(actuales);
        List<String> retiros = new ArrayList<>();
        for (Map.Entry<String, Integer> e : persistidas.entrySet()) {
            int antes = e.getValue();
            int despues = ahora.getOrDefault(e.getKey(), 0);
            if (despues < antes) {
                retiros.add((antes - despues) + "x " + e.getKey());
            }
        }
        return retiros.isEmpty() ? null : String.join(", ", retiros);
    }

    private static String claveProductoVariantesSplit(DetallePedido d) {
        String var = d.getVariantes() == null ? "" : d.getVariantes().trim().toLowerCase(java.util.Locale.ROOT);
        String base = (d.getIdPlato() != null && d.getIdPlato() > 0)
                ? "ID:" + d.getIdPlato()
                : "NOM:" + (d.getNombre() == null ? "" : d.getNombre().trim().toLowerCase(java.util.Locale.ROOT));
        return base + "|" + var;
    }

    private boolean iniciarRetiroUltimoItemYCancelar() {
        if (idPedidoActivo <= 0) return false;
        int resp = JOptionPane.showConfirmDialog(this,
                "Al retirar el último plato se cancelará la cuenta #" + idPedidoActivo
                        + " (" + codigoMesaSeleccionada + "), se enviará aviso RETIRAR a cocina "
                        + "y se liberará la mesa.\n\n¿Desea continuar?",
                "Retirar último plato y liberar mesa",
                JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (resp != JOptionPane.YES_OPTION) {
            return false;
        }
        Servicio.AutorizacionSupervisorContexto ctxSup;
        String motivo;
        if (sistema != null) {
            var optSup = sistema.resolverAutorizacionConSupervisor(
                    PoliticaAcceso.Accion.CANCELAR_CUENTA_PENDIENTE,
                    idPedidoActivo,
                    "Retirar último plato y cancelar " + codigoMesaSeleccionada + " (#" + idPedidoActivo + ")",
                    null);
            if (optSup.isEmpty()) return false;
            ctxSup = optSup.get();
            motivo = ctxSup.motivo() != null && !ctxSup.motivo().isBlank() ? ctxSup.motivo() : "";
            if (motivo.isBlank()) {
                String ingresado = JOptionPane.showInputDialog(this,
                        "Indique el motivo del retiro del último plato:",
                        "Motivo obligatorio", JOptionPane.QUESTION_MESSAGE);
                if (ingresado == null || ingresado.trim().isBlank()) return false;
                motivo = ingresado.trim();
            }
        } else {
            return false;
        }

        final int idCancelar = idPedidoActivo;
        final String codMesa = codigoMesaSeleccionada;
        final String salaTexto = (nombreSalaSeleccionada != null && !nombreSalaSeleccionada.isBlank())
                ? nombreSalaSeleccionada : "Sala " + idSalaSeleccionada;
        final String actor = sistema.getNombreUsuarioActual();
        final boolean imprimirComanda = chkImprimirComanda != null && chkImprimirComanda.isSelected();
        final boolean imprimirEnCliente = sistema.isImprimirComandaLocal();
        final String motivoFinal = motivo;
        final Servicio.AutorizacionSupervisorContexto supFinal = ctxSup;

        btnEnviarCocina.setEnabled(false);
        btnCobrar.setEnabled(false);
        setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));

        new javax.swing.SwingWorker<Modelo.ResultadoPedidoComanda, Void>() {
            @Override
            protected Modelo.ResultadoPedidoComanda doInBackground() {
                return pedidosControlador.retirarUltimoItemYCancelarCuenta(
                        idCancelar, motivoFinal, actor, imprimirComanda, imprimirEnCliente, supFinal);
            }

            @Override
            protected void done() {
                setCursor(Cursor.getDefaultCursor());
                btnEnviarCocina.setEnabled(true);
                btnCobrar.setEnabled(true);
                try {
                    Modelo.ResultadoPedidoComanda res = get();
                    if (res != null && res.marcha() != null && imprimirComanda) {
                        Servicio.ServicioComandaCocina.imprimirAsync(res.marcha(), salaTexto,
                                numMesaSeleccionada, actor);
                    }
                    idPedidoActivo = 0;
                    cantidadesPersistidasPorClave.clear();
                    detallesExistentesCarrito.clear();
                    modeloCarrito.setRowCount(0);
                    recalcularTotales();
                    refrescarMesasSalaActual();
                    sistema.mostrarAvisoEnBanda("Último ítem retirado; cuenta #" + idCancelar + " cancelada y mesa " + codMesa + " liberada.");
                } catch (Exception ex) {
                    Throwable causa = ex.getCause() != null ? ex.getCause() : ex;
                    JOptionPane.showMessageDialog(PanelAtencionMesasSplit.this,
                            "No se pudo retirar el último ítem:\n" + causa.getMessage(),
                            "Error al retirar último ítem", JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
        return true;
    }

    private void limpiarComanda() {
        if (modeloCarrito.getRowCount() > 0) {
            Object[] opciones = {"Limpiar comanda", "Cancelar"};
            int resp = JOptionPane.showOptionDialog(
                    this,
                    "¿Desea limpiar los ítems de la comanda actual?",
                    "Limpiar comanda",
                    JOptionPane.YES_NO_OPTION,
                    JOptionPane.QUESTION_MESSAGE,
                    null,
                    opciones,
                    opciones[1]);
            if (resp == 0) {
                modeloCarrito.setRowCount(0);
                detallesExistentesCarrito.clear();
                recalcularTotales();
            }
        }
    }

    private void recalcularTotales() {
        if (modeloCarrito.getRowCount() == 0) {
            lblTotalUsd.setText("USD $ 0.00");
            lblTotalBs.setText("  |  Bs. 0.00");
            boolean permitir = idPedidoActivo > 0;
            btnCobrar.setEnabled(permitir);
            if (btnPreFactura != null) btnPreFactura.setEnabled(permitir);
            if (btnCortesia != null) btnCortesia.setEnabled(permitir);
            if (btnFuga != null) btnFuga.setEnabled(permitir);
            actualizarTooltipsBotonesDeshabilitados();
            return;
        }

        BigDecimal tasa = sistema.getTasaActual();
        if (tasa == null || tasa.signum() <= 0) {
            lblTotalUsd.setText("USD $ 0.00");
            lblTotalBs.setText("  |  (Tasa no configurada)");
            btnCobrar.setEnabled(false);
            if (btnPreFactura != null) btnPreFactura.setEnabled(false);
            if (btnCortesia != null) btnCortesia.setEnabled(false);
            if (btnFuga != null) btnFuga.setEnabled(idPedidoActivo > 0);
            actualizarTooltipsBotonesDeshabilitados();
            return;
        }
        BigDecimal ivaPorcentaje = sistema.getIvaPorcentajeActual();
        if (ivaPorcentaje == null || ivaPorcentaje.compareTo(BigDecimal.ZERO) < 0) {
            lblTotalUsd.setText("USD $ 0.00");
            lblTotalBs.setText("  |  (IVA no configurado)");
            btnCobrar.setEnabled(false);
            if (btnPreFactura != null) btnPreFactura.setEnabled(false);
            if (btnCortesia != null) btnCortesia.setEnabled(false);
            if (btnFuga != null) btnFuga.setEnabled(idPedidoActivo > 0);
            actualizarTooltipsBotonesDeshabilitados();
            return;
        }

        List<DetallePedido> detalles = new ArrayList<>();
        for (int i = 0; i < modeloCarrito.getRowCount(); i++) {
            int idPlato = (int) modeloCarrito.getValueAt(i, 0);
            int cant = (int) modeloCarrito.getValueAt(i, 2);
            BigDecimal precio = Sistema.importeMonetario(modeloCarrito.getValueAt(i, 3));
            DetallePedido detExistente = detallesExistentesCarrito.get(i);
            String mb;
            boolean gravado;
            boolean incIva;
            BigDecimal ivaLinea;

            if (detExistente != null && detExistente.getMonedaBase() != null && !detExistente.getMonedaBase().isBlank()) {
                mb = detExistente.getMonedaBase();
                gravado = Boolean.TRUE.equals(detExistente.getAplicaIva());
                incIva = Boolean.TRUE.equals(detExistente.getPrecioIncluyeIva());
                ivaLinea = detExistente.getIvaPorcentaje() != null ? detExistente.getIvaPorcentaje() : (gravado ? ivaPorcentaje : BigDecimal.ZERO.setScale(2));
            } else {
                Platos plato = platosPorId.get(idPlato);
                if (plato == null || plato.getMonedaBase() == null || plato.getMonedaBase().isBlank()) {
                    lblTotalUsd.setText("USD $ 0.00");
                    lblTotalBs.setText("  |  (Producto sin clasificar)");
                    btnCobrar.setEnabled(false);
                    if (btnPreFactura != null) btnPreFactura.setEnabled(false);
                    if (btnCortesia != null) btnCortesia.setEnabled(false);
                    if (btnFuga != null) btnFuga.setEnabled(idPedidoActivo > 0);
                    return;
                }
                if (plato.isAplicaIva() && plato.getPrecioIncluyeIva() == null) {
                    lblTotalUsd.setText("USD $ 0.00");
                    lblTotalBs.setText("  |  (IVA inc. no definido)");
                    btnCobrar.setEnabled(false);
                    if (btnPreFactura != null) btnPreFactura.setEnabled(false);
                    if (btnCortesia != null) btnCortesia.setEnabled(false);
                    if (btnFuga != null) btnFuga.setEnabled(idPedidoActivo > 0);
                    return;
                }
                mb = plato.getMonedaBase();
                gravado = plato.isAplicaIva();
                incIva = Boolean.TRUE.equals(plato.getPrecioIncluyeIva());
                ivaLinea = gravado ? ivaPorcentaje : BigDecimal.ZERO.setScale(2);
            }

            DetallePedido det = new DetallePedido();
            det.setPrecioDecimal(precio);
            det.setCantidad(cant);
            det.setMonedaBase(mb);
            det.setAplicaIva(gravado);
            det.setPrecioIncluyeIva(incIva);
            det.setIvaPorcentaje(ivaLinea);
            detalles.add(det);
        }

        CalculoMonetarioPedido.CalculoPedido calc = CalculoMonetarioPedido.calcularPedido(detalles, tasa);
        lblTotalUsd.setText("USD $ " + String.format(java.util.Locale.US, "%.2f", calc.totalUsd()));
        lblTotalBs.setText("  |  Bs. " + String.format(java.util.Locale.US, "%.2f", calc.totalVes()));

        boolean puedeAccion = idPedidoActivo > 0 || modeloCarrito.getRowCount() > 0;
        btnCobrar.setEnabled(puedeAccion);
        if (btnPreFactura != null) btnPreFactura.setEnabled(puedeAccion);
        if (btnCortesia != null) btnCortesia.setEnabled(puedeAccion);
        if (btnFuga != null) btnFuga.setEnabled(idPedidoActivo > 0);
        actualizarCabecerasMonedaCarrito();
        actualizarTooltipsBotonesDeshabilitados();
    }

    /** Cabeceras Precio/SubTotal según la moneda de las líneas (USD, VES o USD/VES). */
    private void actualizarCabecerasMonedaCarrito() {
        java.util.List<String> monedas = new java.util.ArrayList<>();
        for (int i = 0; i < modeloCarrito.getRowCount(); i++) {
            Object idObj = modeloCarrito.getValueAt(i, 0);
            if (idObj instanceof Number n) {
                Platos p = platosPorId.get(n.intValue());
                if (p != null && p.getMonedaBase() != null) {
                    monedas.add(p.getMonedaBase());
                }
            }
        }
        Tables.fijarCabeceraMoneda(tblCarrito, 3, monedas);
        Tables.fijarCabeceraMoneda(tblCarrito, 4, monedas);
    }

    private void enviarPedidoCocina() {
        enviarPedidoCocina(null);
    }

    private void enviarPedidoCocina(Runnable callbackPostGuardado) {
        if (numMesaSeleccionada <= 0 || idSalaSeleccionada <= 0) {
            sistema.mostrarAvisoEnBanda("Seleccione una mesa primero");
            return;
        }
        if (modeloCarrito.getRowCount() == 0) {
            if (idPedidoActivo > 0 && !cantidadesPersistidasPorClave.isEmpty()) {
                iniciarRetiroUltimoItemYCancelar();
                return;
            }
            sistema.mostrarAvisoEnBanda("Agregue al menos un plato a la comanda");
            return;
        }

        BigDecimal tasa = sistema.getTasaActual();
        if (tasa == null || tasa.signum() <= 0) {
            sistema.mostrarAvisoEnBanda("Configure una tasa de cambio válida antes de enviar el pedido.");
            return;
        }
        BigDecimal ivaPorcentaje = sistema.getIvaPorcentajeActual();
        if (ivaPorcentaje == null || ivaPorcentaje.compareTo(BigDecimal.ZERO) < 0) {
            sistema.mostrarAvisoEnBanda("Configure un porcentaje de IVA válido antes de enviar el pedido.");
            return;
        }

        List<DetallePedido> detalles = new ArrayList<>();

        for (int i = 0; i < modeloCarrito.getRowCount(); i++) {
            int idPlato = (int) modeloCarrito.getValueAt(i, 0);
            String nombre = modeloCarrito.getValueAt(i, 1).toString();
            int cant = (int) modeloCarrito.getValueAt(i, 2);
            BigDecimal precio = Sistema.importeMonetario(modeloCarrito.getValueAt(i, 3));
            String comentario = modeloCarrito.getValueAt(i, 5) != null ? modeloCarrito.getValueAt(i, 5).toString() : "";

            Platos plato = platosPorId.get(idPlato);
            if (plato == null || plato.getMonedaBase() == null || plato.getMonedaBase().isBlank()) {
                sistema.mostrarAvisoEnBanda("El producto '" + nombre + "' no tiene moneda base asignada (requiere clasificación).");
                return;
            }
            if (plato.isAplicaIva() && plato.getPrecioIncluyeIva() == null) {
                sistema.mostrarAvisoEnBanda("El producto '" + nombre + "' no tiene clasificada la condición de IVA incluido.");
                return;
            }

            DetallePedido det = new DetallePedido();
            det.setIdPlato(idPlato > 0 ? idPlato : null);
            det.setNombre(nombre);
            det.setCantidad(cant);
            det.setPrecioDecimal(precio);
            det.setComentario(comentario);
            det.setMonedaBase(plato.getMonedaBase());
            det.setAplicaIva(plato.isAplicaIva());
            det.setPrecioIncluyeIva(Boolean.TRUE.equals(plato.getPrecioIncluyeIva()));
            det.setIvaPorcentaje(plato.isAplicaIva() ? ivaPorcentaje : BigDecimal.ZERO.setScale(2));
            List<Integer> idsVar = leerIdsVariantes(i);
            det.setIdsOpcionesVariantes(idsVar);
            String textoVar = modeloCarrito.getColumnCount() > 8
                    ? java.util.Objects.toString(modeloCarrito.getValueAt(i, 8), "").trim()
                    : "";
            if (!textoVar.isEmpty()) {
                det.setVariantes(textoVar);
            }
            det.setEnviarCocina(Boolean.TRUE.equals(modeloCarrito.getValueAt(i, 7)));

            detalles.add(det);
        }

        CalculoMonetarioPedido.CalculoPedido calc = CalculoMonetarioPedido.calcularPedido(detalles, tasa);

        Pedidos p = new Pedidos();
        p.setId_sala(idSalaSeleccionada);
        p.setNum_mesa(numMesaSeleccionada);
        p.setTipoPedido("MESA");
        p.setSubtotal(calc.subtotalUsd());
        p.setIvaPorcentaje(ivaPorcentaje);
        p.setIvaMonto(calc.ivaUsd());
        p.setTotalDecimal(calc.totalUsd());
        p.setTasaCambio(tasa);
        p.setSubtotalBs(calc.subtotalVes());
        p.setIvaBs(calc.ivaVes());
        p.setTotalBs(calc.totalVes());
        p.setUsuario(sistema.getNombreUsuarioActual());

        if (cbMesonero.getSelectedItem() instanceof Mesonero m) {
            p.setIdMesonero(m.getId());
            p.setMesoneroNombre(m.getNombreCompleto());
        } else if (!mesoneroQuitadoExplicito && idPedidoActivo > 0 && idMesoneroOriginal != null) {
            p.setIdMesonero(idMesoneroOriginal);
            p.setMesoneroNombre(nombreMesoneroOriginal);
        }

        final boolean eraEdicion = idPedidoActivo > 0;
        final String resumenRetiros = eraEdicion
                ? detectarRetirosContraPersistido(cantidadesPersistidasPorClave, detalles)
                : null;
        Servicio.AutorizacionSupervisorContexto supervisorAutorizado = null;
        if (eraEdicion) {
            if (resumenRetiros != null) {
                if (sistema != null) {
                    var optSup = sistema.resolverAutorizacionConSupervisor(
                            PoliticaAcceso.Accion.RETIRAR_ITEMS_ENVIADOS,
                            idPedidoActivo,
                            "Retiro en " + codigoMesaSeleccionada + " (" + resumenRetiros + ")",
                            null);
                    if (optSup.isEmpty()) return;
                    supervisorAutorizado = optSup.get();
                } else if (politicaAcceso != null
                        && !politicaAcceso.permite(PoliticaAcceso.Accion.RETIRAR_ITEMS_ENVIADOS)) {
                    JOptionPane.showMessageDialog(this,
                            "Tu rol no permite retirar ítems ya enviados a cocina.",
                            "Acceso Denegado", JOptionPane.WARNING_MESSAGE);
                    return;
                }
            } else if (sistema != null) {
                if (!sistema.autorizar(PoliticaAcceso.Accion.EDITAR_PEDIDOS_ABIERTOS)) return;
            } else if (politicaAcceso != null
                    && !politicaAcceso.permite(PoliticaAcceso.Accion.EDITAR_PEDIDOS_ABIERTOS)) {
                JOptionPane.showMessageDialog(this,
                        "Tu rol no permite modificar pedidos existentes.",
                        "Acceso Denegado", JOptionPane.WARNING_MESSAGE);
                return;
            }
        }
        final Servicio.AutorizacionSupervisorContexto ctxSupervisorFinal = supervisorAutorizado;

        final boolean imprimirComanda = chkImprimirComanda != null && chkImprimirComanda.isSelected();
        final boolean imprimirEnCliente = sistema != null && sistema.isImprimirComandaLocal();
        final int idEdicion = idPedidoActivo;
        final String codMesa = codigoMesaSeleccionada;
        final String salaTexto = (nombreSalaSeleccionada != null && !nombreSalaSeleccionada.isBlank()) ? nombreSalaSeleccionada : "Sala " + idSalaSeleccionada;
        final String mesoneroTexto = (p.getMesoneroNombre() != null && !p.getMesoneroNombre().isBlank()) ? p.getMesoneroNombre() : sistema.getNombreUsuarioActual();
        final int numMesa = numMesaSeleccionada;

        btnEnviarCocina.setEnabled(false);
        btnCobrar.setEnabled(false);
        if (btnPreFactura != null) btnPreFactura.setEnabled(false);
        Cursor cursorPrevio = getCursor();
        setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));

        new javax.swing.SwingWorker<Modelo.ResultadoPedidoComanda, Void>() {
            @Override
            protected Modelo.ResultadoPedidoComanda doInBackground() {
                if (eraEdicion) {
                    return ctxSupervisorFinal != null && ctxSupervisorFinal.tieneSupervisor()
                            ? pedidosControlador.actualizarPedidoCompletoConMarcha(
                                    idEdicion, p, detalles, imprimirComanda, imprimirEnCliente, ctxSupervisorFinal)
                            : pedidosControlador.actualizarPedidoCompletoConMarcha(
                                    idEdicion, p, detalles, imprimirComanda, imprimirEnCliente);
                } else {
                    return pedidosControlador.registrarPedidoCompletoConMarcha(
                            p, detalles, imprimirComanda, imprimirEnCliente);
                }
            }

            @Override
            protected void done() {
                setCursor(cursorPrevio);
                btnEnviarCocina.setEnabled(true);
                btnCobrar.setEnabled(true);
                if (btnPreFactura != null) btnPreFactura.setEnabled(true);
                try {
                    Modelo.ResultadoPedidoComanda resultado = get();
                    cantidadesPersistidasPorClave.clear();
                    cantidadesPersistidasPorClave.putAll(construirMapaCantidadesPersistidas(detalles));
                    if (eraEdicion) {
                        sistema.mostrarAvisoEnBanda(resultado.marcha() == null
                                ? "Pedido actualizado; sin salida de cocina nueva para " + codMesa
                                : "Pedido actualizado para " + codMesa);
                    } else {
                        int idNuevo = resultado.idPedido();
                        idPedidoActivo = idNuevo;
                        sistema.mostrarAvisoEnBanda(imprimirComanda
                                ? "Pedido enviado a cocina para " + codMesa + " [#" + idNuevo + "]"
                                : "Pedido guardado sin emitir comanda para " + codMesa + " [#" + idNuevo + "]");
                    }
                    if (resultado.marcha() != null) {
                        Servicio.ServicioComandaCocina.imprimirAsync(resultado.marcha(), salaTexto,
                                numMesa, mesoneroTexto);
                    }
                    refrescarMesasSalaActual();
                    if (callbackPostGuardado != null) {
                        callbackPostGuardado.run();
                    }
                } catch (Exception ex) {
                    Throwable causa = ex.getCause() != null ? ex.getCause() : ex;
                    sistema.mostrarAvisoEnBanda("Error al procesar: " + causa.getMessage());
                    JOptionPane.showMessageDialog(PanelAtencionMesasSplit.this,
                            "Error al procesar el pedido: " + causa.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    /** Reset completo del panel tras un cobro exitoso (mismo patrón que la liberación por fuga). */
    private void limpiarTrasCobroSplit() {
        idPedidoActivo = -1;
        idMesoneroOriginal = null;
        nombreMesoneroOriginal = null;
        mesoneroQuitadoExplicito = false;
        modeloCarrito.setRowCount(0);
        detallesExistentesCarrito.clear();
        carritoDesdePersistido = false;
        if (lblCabeceraMesa != null) {
            fijarCabeceraMesa("MESA: " + codigoMesaSeleccionada + " (" + nombreSalaSeleccionada + ") — DISPONIBLE (Nuevo Pedido)");
            lblCabeceraMesa.setForeground(new Color(0, 102, 102));
        }
        if (btnEnviarCocina != null) btnEnviarCocina.setText("Enviar a Cocina");
        btnCobrar.setEnabled(false);
        if (btnPreFactura != null) btnPreFactura.setEnabled(false);
        if (btnCortesia != null) btnCortesia.setEnabled(false);
        if (btnFuga != null) btnFuga.setEnabled(false);
        if (cbMesonero != null && cbMesonero.getItemCount() > 0) {
            cbMesonero.setSelectedIndex(0);
        }
        recalcularTotales();
    }

    private void cobrarPedidoDirecto() {
        if (idPedidoActivo > 0 && carritoDesdePersistido && modeloCarrito.getRowCount() == 0) {
            sistema.mostrarAvisoEnBanda("El carrito está vacío: agregue ítems o recargue la mesa antes de cobrar");
            return;
        }
        if (modeloCarrito.getRowCount() > 0) {
            // Guardar o actualizar cambios locales primero de forma asíncrona y luego cobrar
            enviarPedidoCocina(() -> {
                if (idPedidoActivo > 0) {
                    final int idACobrar = idPedidoActivo;
                    sistema.abrirModalCobroPedido(idACobrar, () -> {
                        ServicioMesa.limpiarPreFactura(idACobrar);
                        limpiarTrasCobroSplit();
                    });
                } else {
                    java.util.logging.Logger.getLogger(PanelAtencionMesasSplit.class.getName())
                            .warning("cobrarPedidoDirecto: enviarPedidoCocina no fijó idPedidoActivo válido (" + idPedidoActivo + ")");
                }
            });
        } else if (idPedidoActivo > 0) {
            final int idACobrar = idPedidoActivo;
            sistema.abrirModalCobroPedido(idACobrar, () -> {
                ServicioMesa.limpiarPreFactura(idACobrar);
                limpiarTrasCobroSplit();
            });
        } else {
            sistema.mostrarAvisoEnBanda("No hay pedido para cobrar en esta mesa");
        }
    }

    private void emitirPreFacturaDirecta() {
        if (idPedidoActivo > 0 && carritoDesdePersistido && modeloCarrito.getRowCount() == 0) {
            sistema.mostrarAvisoEnBanda("El carrito está vacío: agregue ítems o recargue la mesa antes de emitir la pre-factura");
            return;
        }
        if (idPedidoActivo <= 0 && modeloCarrito.getRowCount() == 0) {
            sistema.mostrarAvisoEnBanda("No hay pedido activo ni consumos en esta mesa");
            return;
        }

        // Si hay consumos en el carrito pero el pedido aún no se ha guardado, o se han modificado items,
        // guardamos/actualizamos primero para tener el pedido persistido en BD de forma asíncrona.
        if (modeloCarrito.getRowCount() > 0) {
            enviarPedidoCocina(this::ejecutarEmisionPreFactura);
            return;
        }

        ejecutarEmisionPreFactura();
    }

    private void ejecutarEmisionPreFactura() {
        ejecutarEmisionPreFactura(0);
    }

    private void ejecutarEmisionPreFactura(int dividirEntrePersonas) {
        if (idPedidoActivo <= 0) {
            sistema.mostrarAvisoEnBanda("No se pudo emitir la pre-factura: pedido no guardado.");
            return;
        }

        final int id = idPedidoActivo;
        final String alias = ultimosAliasActivos.getOrDefault(id, "");
        Cursor cursorPrevio = getCursor();
        setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
        Thread.startVirtualThread(() -> {
            boolean exito = false;
            Throwable error = null;
            try {
                List<String> anexas = codigosAnexasDePedido(id, salasCache);
                exito = pedidosControlador.emitirPreFactura(id, anexas, alias, dividirEntrePersonas);
            } catch (Exception ex) {
                error = ex;
            }
            final boolean ok = exito;
            final Throwable err = error;
            SwingUtilities.invokeLater(() -> {
                setCursor(cursorPrevio);
                if (err != null) {
                    sistema.mostrarAvisoEnBanda("Error al emitir pre-factura: " + err.getMessage());
                    ToastNotificacion.mostrarError(PanelAtencionMesasSplit.this, "Error pre-factura: " + err.getMessage());
                } else if (ok) {
                    ServicioMesa.marcarPreFactura(id);
                    refrescarMesasSalaActual();
                    sistema.mostrarAvisoEnBanda("Pre-factura emitida exitosamente para pedido #" + id);
                    ToastNotificacion.mostrarExito(PanelAtencionMesasSplit.this, "Pre-factura emitida y enviada a impresión.");
                }
            });
        });
    }

    private void anularPedidoPorFugaDirecto() {
        if (idPedidoActivo <= 0) {
            sistema.mostrarAvisoEnBanda("No hay pedido activo en esta mesa para anular por fuga");
            return;
        }
        int id = idPedidoActivo;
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

        Servicio.AutorizacionSupervisorContexto ctxSup = null;
        if (sistema != null) {
            var optSup = sistema.resolverAutorizacionConSupervisor(
                    PoliticaAcceso.Accion.CANCELAR_CUENTA_PENDIENTE, id,
                    "Anular por Fuga / No Pagó — Pedido #" + id + " (" + codigoMesaSeleccionada + ")",
                    motivo.trim());
            if (optSup.isEmpty()) return;
            ctxSup = optSup.get();
        }
        final Servicio.AutorizacionSupervisorContexto supervisorFinal = ctxSup;
        String usr = (sistema != null) ? sistema.getNombreUsuarioActual() : "Sistema";
        btnEnviarCocina.setEnabled(false);
        btnCobrar.setEnabled(false);
        Cursor cursorPrevio = getCursor();
        setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
        Thread.startVirtualThread(() -> {
            boolean ok = false;
            Throwable error = null;
            try {
                ok = supervisorFinal != null && supervisorFinal.tieneSupervisor()
                        ? pedidosControlador.anularPedido(id, motivo.trim(), usr, supervisorFinal)
                        : pedidosControlador.anularPedido(id, motivo.trim(), usr);
            } catch (Exception ex) {
                error = ex;
            }
            final boolean exito = ok;
            final Throwable err = error;
            SwingUtilities.invokeLater(() -> {
                setCursor(cursorPrevio);
                btnEnviarCocina.setEnabled(true);
                btnCobrar.setEnabled(true);
                if (err != null) {
                    JOptionPane.showMessageDialog(PanelAtencionMesasSplit.this,
                            "Error al anular pedido por fuga: " + err.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
                } else if (exito) {
                    ServicioMesa.limpiarPreFactura(id);
                    sistema.mostrarAvisoEnBanda("Pedido #" + id + " anulado por fuga. Mesa liberada.");
                    ToastNotificacion.mostrarAdvertencia(PanelAtencionMesasSplit.this, "Mesa liberada: Pedido #" + id + " anulado por fuga");
                    idPedidoActivo = -1;
                    idMesoneroOriginal = null;
                    nombreMesoneroOriginal = null;
                    mesoneroQuitadoExplicito = false;
                    modeloCarrito.setRowCount(0);
                    fijarCabeceraMesa("MESA: " + codigoMesaSeleccionada + " (" + nombreSalaSeleccionada + ") — DISPONIBLE (Nuevo Pedido)");
                    lblCabeceraMesa.setForeground(new Color(0, 102, 102));
                    btnEnviarCocina.setText("Enviar a Cocina");
                    btnCobrar.setEnabled(false);
                    if (btnPreFactura != null) btnPreFactura.setEnabled(false);
                    if (btnCortesia != null) btnCortesia.setEnabled(false);
                    if (btnFuga != null) btnFuga.setEnabled(false);
                    recalcularTotales();
                    refrescarMesasSalaActual();
                    RefrescoVistas.notificar(RefrescoVistas.PEDIDOS);
                    RefrescoVistas.notificar(RefrescoVistas.HISTORIAL);
                    RefrescoVistas.notificar(RefrescoVistas.DASHBOARD);
                } else {
                    JOptionPane.showMessageDialog(PanelAtencionMesasSplit.this,
                            "No se pudo anular el pedido #" + id + ".", "Error", JOptionPane.ERROR_MESSAGE);
                }
            });
        });
    }

    private void aplicarCortesiaDirecto() {
        if (idPedidoActivo > 0 && cantidadesPersistidasPorClave.size() == modeloCarrito.getRowCount()) {
            ejecutarCortesiaDirecto();
            return;
        }
        if (modeloCarrito.getRowCount() > 0) {
            enviarPedidoCocina(this::ejecutarCortesiaDirecto);
            return;
        }
        ejecutarCortesiaDirecto();
    }

    private void ejecutarCortesiaDirecto() {
        if (idPedidoActivo <= 0) {
            sistema.mostrarAvisoEnBanda("No hay pedido activo en esta mesa para aplicar cortesía");
            return;
        }
        sistema.cargarPedidoEnPantallaDesdeSplit(idPedidoActivo, sistema::aplicarCortesiaActual);
    }

    /** Icono de mesa compartido con el modo clásico (48px, se carga una vez). */
    private ImageIcon iconoMesaSplit() {
        if (iconoMesaSplit == null) {
            java.net.URL url = getClass().getResource("/Img/mesa.png");
            if (url != null) {
                java.awt.Image img = new ImageIcon(url).getImage()
                        .getScaledInstance(48, 48, java.awt.Image.SCALE_SMOOTH);
                iconoMesaSplit = new ImageIcon(img);
            }
        }
        return iconoMesaSplit;
    }
    private String monedaUbFilaCatalogo(int filaModelo) {
        return monedaUbDePlato(modeloCatalogoPlatos, filaModelo);
    }

    private String monedaUbFilaCarrito(int filaModelo) {
        return monedaUbDePlato(modeloCarrito, filaModelo);
    }

    private String resolverMonedaFilaCarrito(int fila) {
        if (fila < 0 || fila >= modeloCarrito.getRowCount()) return "USD";
        Object idObj = modeloCarrito.getValueAt(fila, 0);
        if (idObj instanceof Number n) {
            Platos p = platosPorId.get(n.intValue());
            if (p != null && p.getMonedaBase() != null) {
                return p.getMonedaBase().toUpperCase(java.util.Locale.ROOT);
            }
        }
        Object celda = modeloCarrito.getValueAt(fila, 3);
        if (celda != null) {
            String s = celda.toString().trim().toUpperCase(java.util.Locale.ROOT);
            if (s.startsWith("BS") || s.contains("BS.")) {
                return "VES";
            }
        }
        return "USD";
    }

    private String monedaUbDePlato(javax.swing.table.DefaultTableModel modelo, int filaModelo) {
        if (filaModelo < 0 || filaModelo >= modelo.getRowCount()) {
            return "";
        }
        Object idObj = modelo.getValueAt(filaModelo, 0);
        if (!(idObj instanceof Number n)) {
            return "";
        }
        Platos p = platosPorId.get(n.intValue());
        if (p == null || p.getMonedaBase() == null) {
            return "";
        }
        return "VES".equalsIgnoreCase(p.getMonedaBase().trim()) ? "B" : "U";
    }

    private void cargarMesoneros() {
        Object seleccionado = cbMesonero.getSelectedItem();
        Integer idSeleccionado = (seleccionado instanceof Mesonero m) ? m.getId() : null;
        cbMesonero.removeAllItems();
        cbMesonero.addItem("— Sin mesonero —");
        final long token = tokenCargaMesoneros.incrementAndGet();
        Servicio.ConcurrenciaServicio.ejecutarAsync(
                () -> sistema != null ? sistema.listarMesonerosActivos() : new MesoneroDao().listarActivos(),
                activos -> {
                    if (token != tokenCargaMesoneros.get()) {
                        return;
                    }
                    Object selActual = cbMesonero.getSelectedItem();
                    Integer idFinal = (selActual instanceof Mesonero m) ? m.getId() : idSeleccionado;
                    cbMesonero.removeAllItems();
                    cbMesonero.addItem("— Sin mesonero —");
                    if (activos != null) {
                        for (Mesonero m : activos) {
                            cbMesonero.addItem(m);
                        }
                    }
                    if (idFinal != null) {
                        preseleccionarMesoneroPorId(idFinal);
                    }
                },
                ex -> java.util.logging.Logger.getLogger(PanelAtencionMesasSplit.class.getName())
                        .log(java.util.logging.Level.WARNING, "Error al cargar mesoneros activos: " + ex.getMessage())
        );
    }

    /** Recarga el combo tras altas/bajas en Configuración; conserva la selección si sigue activa. */
    public void recargarMesoneros() {
        cargarMesoneros();
    }

    /** Sincroniza el toggle de filtro rápido con el de la toma clásica. */
    public void setFiltroRapido(boolean sel) {
        if (chkFiltroRapidoSplit != null && chkFiltroRapidoSplit.isSelected() != sel) {
            chkFiltroRapidoSplit.setSelected(sel);
        }
    }

    private void preseleccionarMesoneroPorId(int idMesonero) {
        for (int i = 0; i < cbMesonero.getItemCount(); i++) {
            Object item = cbMesonero.getItemAt(i);
            if (item instanceof Mesonero m && m.getId() == idMesonero) {
                cbMesonero.setSelectedIndex(i);
                return;
            }
        }
    }

    public void seleccionarSalaPorId(int idSala) {
        for (Salas s : salasCache) {
            if (s.getId() == idSala) {
                seleccionarSala(s);
                return;
            }
        }
    }

    public void seleccionarMesa(int numMesa, String codigoMesa) {
        seleccionarMesaParaComanda(numMesa, codigoMesa, -1);
    }

    private void mostrarMenuOperacionesMesa(java.awt.Component invoker, int idPedido,
            int idSalaOrig, String nombreSalaOrig, int numMesaOrig) {
        mostrarMenuOperacionesMesa(invoker, idPedido, idSalaOrig, nombreSalaOrig, numMesaOrig, 0, invoker.getHeight());
    }

    private boolean puedeVerMenuOperacionesMesa() {
        return politicaAcceso != null
                && (politicaAcceso.permite(PoliticaAcceso.Accion.OPERAR_MESAS)
                        || politicaAcceso.permite(PoliticaAcceso.Accion.REGISTRAR_PEDIDOS)
                        || politicaAcceso.permite(PoliticaAcceso.Accion.COBRAR_PEDIDOS)
                        || politicaAcceso.permite(PoliticaAcceso.Accion.CANCELAR_CUENTA_PENDIENTE));
    }

    private void mostrarMenuOperacionesMesa(java.awt.Component invoker, int idPedido,
            int idSalaOrig, String nombreSalaOrig, int numMesaOrig, int x, int y) {
        if (idPedido <= 0 || !puedeVerMenuOperacionesMesa()) {
            return;
        }
        javax.swing.JPopupMenu menu = construirMenuOperacionesMesa(idPedido, idSalaOrig, nombreSalaOrig, numMesaOrig);
        if (menu != null) {
            menu.show(invoker, x, y);
        }
    }

    javax.swing.JPopupMenu construirMenuOperacionesMesa(int idPedido,
            int idSalaOrig, String nombreSalaOrig, int numMesaOrig) {
        if (idPedido <= 0 || !puedeVerMenuOperacionesMesa()) {
            return null;
        }
        boolean puedeOperar = politicaAcceso.permite(PoliticaAcceso.Accion.OPERAR_MESAS);
        javax.swing.JPopupMenu menu = new javax.swing.JPopupMenu();
        if (puedeOperar) {
            javax.swing.JMenuItem miCambiar = new javax.swing.JMenuItem("Cambiar de mesa...");
            miCambiar.setFont(new Font("Segoe UI", Font.PLAIN, 12));
            miCambiar.addActionListener(ev -> iniciarCambioDeMesa(idPedido, idSalaOrig, nombreSalaOrig, numMesaOrig));
            menu.add(miCambiar);

            javax.swing.JMenuItem miUnir = new javax.swing.JMenuItem("Unir con otra mesa...");
            miUnir.setFont(new Font("Segoe UI", Font.PLAIN, 12));
            miUnir.addActionListener(ev -> iniciarUnionDeMesas(idPedido, idSalaOrig, nombreSalaOrig, numMesaOrig));
            menu.add(miUnir);

            javax.swing.JMenuItem miAnexar = new javax.swing.JMenuItem("Anexar mesa libre...");
            miAnexar.setFont(new Font("Segoe UI", Font.PLAIN, 12));
            miAnexar.addActionListener(ev -> iniciarAnexoMesaLibre(idPedido, idSalaOrig, nombreSalaOrig, numMesaOrig));
            menu.add(miAnexar);

            // Si esta cuenta principal tiene mesas secundarias unidas físicamente, ofrecer separarlas directo
            Map<String, com.restaurante.shared.dto.MesaUnidaDto> anexasMap = new java.util.LinkedHashMap<>();
            if (ultimasMesasUnidas != null) {
                for (com.restaurante.shared.dto.MesaUnidaDto v : ultimasMesasUnidas.values()) {
                    if (v != null && v.idPedidoPrincipal() == idPedido) {
                        anexasMap.put(v.idSalaSecundaria() + ":" + v.numMesaSecundaria(), v);
                    }
                }
            }
            if (ultimasAnexasPedidoActivo != null) {
                for (com.restaurante.shared.dto.MesaUnidaDto v : ultimasAnexasPedidoActivo) {
                    if (v != null && v.idPedidoPrincipal() == idPedido) {
                        anexasMap.putIfAbsent(v.idSalaSecundaria() + ":" + v.numMesaSecundaria(), v);
                    }
                }
            }
            List<com.restaurante.shared.dto.MesaUnidaDto> anexas = new ArrayList<>(anexasMap.values());
            anexas.sort(java.util.Comparator.comparingInt(com.restaurante.shared.dto.MesaUnidaDto::idSalaSecundaria)
                    .thenComparingInt(com.restaurante.shared.dto.MesaUnidaDto::numMesaSecundaria));
            if (!anexas.isEmpty()) {
                String prefPrinc = prefijosPorSala.getOrDefault(idSalaOrig, "S" + idSalaOrig);
                String codPrinc = ServicioMesa.formatearCodigo(prefPrinc, numMesaOrig);
                for (com.restaurante.shared.dto.MesaUnidaDto v : anexas) {
                    String prefSec = prefijosPorSala.getOrDefault(v.idSalaSecundaria(), "S" + v.idSalaSecundaria());
                    String codSec = ServicioMesa.formatearCodigo(prefSec, v.numMesaSecundaria());
                    javax.swing.JMenuItem miSep = new javax.swing.JMenuItem(
                            "Separar mesa " + codSec + " (liberar; productos quedan en " + codPrinc + ")");
                    miSep.setFont(new Font("Segoe UI", Font.BOLD, 12));
                    miSep.addActionListener(ev -> desvincularMesaSecundariaAsync(v, codSec));
                    menu.add(miSep);
                }
                if (anexas.size() > 1) {
                    final List<com.restaurante.shared.dto.MesaUnidaDto> todas = List.copyOf(anexas);
                    javax.swing.JMenuItem miSepTodas = new javax.swing.JMenuItem(
                            "Separar todas las mesas unidas (" + todas.size() + ")");
                    miSepTodas.setFont(new Font("Segoe UI", Font.BOLD, 12));
                    miSepTodas.addActionListener(ev -> desvincularMesasSecundariasAsync(todas, codPrinc));
                    menu.add(miSepTodas);
                }
            }

            javax.swing.JMenuItem miTransferir = new javax.swing.JMenuItem("Transferir ítems...");
            miTransferir.setFont(new Font("Segoe UI", Font.PLAIN, 12));
            miTransferir.addActionListener(ev -> iniciarTransferenciaDeItems(idPedido, idSalaOrig, nombreSalaOrig, numMesaOrig));
            menu.add(miTransferir);

            javax.swing.JMenuItem miDividir = new javax.swing.JMenuItem("Dividir cuenta...");
            miDividir.setFont(new Font("Segoe UI", Font.PLAIN, 12));
            miDividir.addActionListener(ev -> iniciarDivisionDeCuenta(idPedido, idSalaOrig, nombreSalaOrig, numMesaOrig));
            menu.add(miDividir);

            javax.swing.JMenuItem miMesonero = new javax.swing.JMenuItem("Cambiar / reasignar mesonero...");
            miMesonero.setFont(new Font("Segoe UI", Font.PLAIN, 12));
            miMesonero.addActionListener(ev -> iniciarReasignacionMesonero(idPedido, idSalaOrig, nombreSalaOrig, numMesaOrig));
            menu.add(miMesonero);

            menu.addSeparator();
            javax.swing.JMenuItem miAlias = new javax.swing.JMenuItem("Etiquetar grupo / alias...");
            miAlias.setFont(new Font("Segoe UI", Font.PLAIN, 12));
            miAlias.addActionListener(ev -> iniciarEtiquetarGrupo(idPedido));
            menu.add(miAlias);

            javax.swing.JMenuItem miPreDiv = new javax.swing.JMenuItem("Pre-cuenta dividida entre N...");
            miPreDiv.setFont(new Font("Segoe UI", Font.PLAIN, 12));
            miPreDiv.addActionListener(ev -> iniciarPreFacturaDividida(idPedido));
            menu.add(miPreDiv);

            menu.addSeparator();
        }
        javax.swing.JMenuItem miLimpiar = new javax.swing.JMenuItem("Limpiar mesa (retiro sin servir)...");
        miLimpiar.setName("miLimpiarMesaOperacion");
        miLimpiar.setFont(new Font("Segoe UI", Font.BOLD, 12));
        miLimpiar.setForeground(new Color(185, 28, 28));
        miLimpiar.addActionListener(ev -> iniciarLimpiezaMesa(idPedido, idSalaOrig, nombreSalaOrig, numMesaOrig));
        menu.add(miLimpiar);
        return menu;
    }

    /**
     * Limpia una mesa ocupada cuando los comensales se retiran sin haberles servido los platos:
     * exige clave de supervisor (si el usuario no está autorizado directo), anula el pedido pendiente
     * devolviendo automáticamente el stock al inventario, envía aviso RETIRAR a cocina si aplica
     * y deja la mesa disponible de inmediato.
     */
    void iniciarLimpiezaMesa(int idPedido, int idSalaOrig, String nombreSalaOrig, int numMesaOrig) {
        if (idPedido <= 0) {
            return;
        }
        String pref = prefijosPorSala.getOrDefault(idSalaOrig, "S" + idSalaOrig);
        String codMesa = ServicioMesa.formatearCodigo(pref, numMesaOrig);
        Cursor cursorPrevio = getCursor();
        setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
        Thread.startVirtualThread(() -> {
            List<DetallePedido> detalles = List.of();
            String nombreMesonero = null;
            Throwable errorCarga = null;
            try {
                Pedidos ped = pedidosControlador.verPedido(idPedido);
                if (ped != null) {
                    nombreMesonero = ped.getMesoneroNombre();
                }
                List<DetallePedido> dets = pedidosControlador.verPedidoDetalle(idPedido);
                if (dets != null) {
                    detalles = dets;
                }
            } catch (Exception ex) {
                errorCarga = ex;
            }
            final List<DetallePedido> detallesFinal = detalles;
            final String mesoneroFinal = nombreMesonero;
            final Throwable errFinal = errorCarga;
            SwingUtilities.invokeLater(() -> {
                setCursor(cursorPrevio);
                if (errFinal != null) {
                    JOptionPane.showMessageDialog(PanelAtencionMesasSplit.this,
                            "No se pudo consultar el detalle de la mesa: " + errFinal.getMessage(),
                            "Limpiar mesa", JOptionPane.ERROR_MESSAGE);
                    return;
                }
                DialogoLimpiarMesa.Resultado confLimpieza = DialogoLimpiarMesa.solicitar(
                        SwingUtilities.getWindowAncestor(PanelAtencionMesasSplit.this),
                        idPedido, codMesa, nombreSalaOrig, detallesFinal);
                if (confLimpieza == null) {
                    return;
                }
                ejecutarLimpiezaMesaConfirmada(
                        idPedido, codMesa, nombreSalaOrig, numMesaOrig, mesoneroFinal, detallesFinal, confLimpieza);
            });
        });
    }

    void ejecutarLimpiezaMesaConfirmada(
            int idPedido,
            String codMesa,
            String nombreSalaOrig,
            int numMesaOrig,
            String nombreMesonero,
            List<DetallePedido> detalles,
            DialogoLimpiarMesa.Resultado confLimpieza) {
        Servicio.AutorizacionSupervisorContexto ctxSup = null;
        if (sistema != null) {
            var optSup = sistema.resolverAutorizacionConSupervisor(
                    PoliticaAcceso.Accion.CANCELAR_CUENTA_PENDIENTE,
                    idPedido,
                    "Limpiar mesa " + codMesa + " — Pedido #" + idPedido + " (devolver productos al stock)",
                    confLimpieza.motivo());
            if (optSup.isEmpty()) {
                return;
            }
            ctxSup = optSup.get();
        }
        final Servicio.AutorizacionSupervisorContexto supervisorFinal = ctxSup;
        final String usr = (sistema != null) ? sistema.getNombreUsuarioActual() : "Sistema";
        final String motivoAud = "LIMPIEZA_MESA: " + confLimpieza.motivo();

        Cursor cursorPrevio = getCursor();
        setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
        Thread.startVirtualThread(() -> {
            boolean ok = false;
            Throwable err = null;
            try {
                ok = supervisorFinal != null && supervisorFinal.tieneSupervisor()
                        ? pedidosControlador.anularPedido(idPedido, motivoAud, usr, supervisorFinal)
                        : pedidosControlador.anularPedido(idPedido, motivoAud, usr);
            } catch (Exception ex) {
                err = ex;
            }
            final boolean exito = ok;
            final Throwable error = err;
            SwingUtilities.invokeLater(() -> {
                setCursor(cursorPrevio);
                if (error != null) {
                    JOptionPane.showMessageDialog(PanelAtencionMesasSplit.this,
                            "No se pudo limpiar la mesa " + codMesa + ": " + error.getMessage(),
                            "Limpiar mesa", JOptionPane.ERROR_MESSAGE);
                    return;
                }
                if (!exito) {
                    JOptionPane.showMessageDialog(PanelAtencionMesasSplit.this,
                            "No se pudo limpiar la mesa " + codMesa + " (Pedido #" + idPedido + ").",
                            "Limpiar mesa", JOptionPane.ERROR_MESSAGE);
                    return;
                }
                ServicioMesa.limpiarPreFactura(idPedido);
                if (idPedidoActivo == idPedido) {
                    idPedidoActivo = -1;
                    idMesoneroOriginal = null;
                    nombreMesoneroOriginal = null;
                    mesoneroQuitadoExplicito = false;
                    ultimasAnexasPedidoActivo = List.of();
                    modeloCarrito.setRowCount(0);
                    fijarCabeceraMesa("MESA: " + codigoMesaSeleccionada + " (" + nombreSalaSeleccionada + ") — DISPONIBLE (Nuevo Pedido)");
                    lblCabeceraMesa.setForeground(new Color(0, 102, 102));
                    btnEnviarCocina.setText("Enviar a Cocina");
                    btnCobrar.setEnabled(false);
                    if (btnPreFactura != null) btnPreFactura.setEnabled(false);
                    if (btnCortesia != null) btnCortesia.setEnabled(false);
                    if (btnFuga != null) btnFuga.setEnabled(false);
                    if (btnOperacionesMesa != null) btnOperacionesMesa.setEnabled(false);
                    recalcularTotales();
                }
                if (sistema != null) {
                    sistema.mostrarAvisoEnBanda("Mesa " + codMesa + " limpiada: productos devueltos al stock y mesa disponible.");
                }
                ToastNotificacion.mostrarExito(PanelAtencionMesasSplit.this,
                        "Mesa " + codMesa + " limpiada · Stock restaurado");
                refrescarMesasSalaActual();
                refrescarPlatos(null);
                RefrescoVistas.notificar(RefrescoVistas.STOCK);
                RefrescoVistas.notificar(RefrescoVistas.PLATOS);
                RefrescoVistas.notificar(RefrescoVistas.MESAS);
                RefrescoVistas.notificar(RefrescoVistas.PEDIDOS);
                RefrescoVistas.notificar(RefrescoVistas.HISTORIAL);
                RefrescoVistas.notificar(RefrescoVistas.DASHBOARD);
            });
        });
    }

    private void iniciarPreFacturaDividida(int idPedido) {
        if (idPedido <= 0) return;
        Object raw = JOptionPane.showInputDialog(
                this,
                "¿Entre cuántas personas dividir la pre-cuenta referencial (2 a 50)?",
                "Pre-cuenta dividida ÷ N",
                JOptionPane.PLAIN_MESSAGE,
                null,
                null,
                "2");
        if (raw == null) return;
        int n;
        try {
            n = Integer.parseInt(raw.toString().trim());
            if (n < com.restaurante.shared.finanzas.CalculadoraDivisionEquitativa.MIN_PERSONAS
                    || n > com.restaurante.shared.finanzas.CalculadoraDivisionEquitativa.MAX_PERSONAS) {
                throw new NumberFormatException();
            }
        } catch (NumberFormatException ex) {
            JOptionPane.showMessageDialog(this,
                    "Ingrese un número entero entre 2 y 50 personas.",
                    "Pre-cuenta dividida", JOptionPane.WARNING_MESSAGE);
            return;
        }
        idPedidoActivo = idPedido;
        ejecutarEmisionPreFactura(n);
    }

    private void iniciarEtiquetarGrupo(int idPedido) {
        if (idPedido <= 0) return;
        String actual = ultimosAliasActivos.getOrDefault(idPedido, "");
        Object entrada = JOptionPane.showInputDialog(
                this,
                "Nombre corto del grupo o reserva (máx. 40 caracteres; vacío para quitar):",
                "Etiquetar grupo / alias",
                JOptionPane.PLAIN_MESSAGE,
                null,
                null,
                actual);
        if (entrada == null) return;
        final String crudo = entrada.toString();
        final String limpio;
        try {
            limpio = com.restaurante.shared.catalogo.AliasMesaSanitizador.validarYNormalizar(crudo);
        } catch (com.restaurante.shared.error.ExcepcionApi ex) {
            JOptionPane.showMessageDialog(this, ex.getMessage(), "Alias inválido", JOptionPane.WARNING_MESSAGE);
            return;
        }
        String actor = sistema != null ? sistema.getNombreUsuarioActual() : "Sistema";
        new javax.swing.SwingWorker<String, Void>() {
            @Override protected String doInBackground() {
                return pedidosControlador.actualizarAliasPedido(idPedido, limpio, actor);
            }
            @Override protected void done() {
                try {
                    String guardado = get();
                    if (guardado == null || guardado.isEmpty()) {
                        ultimosAliasActivos.remove(idPedido);
                        if (sistema != null) sistema.mostrarAvisoEnBanda("Alias de grupo eliminado del pedido #" + idPedido + ".");
                    } else {
                        ultimosAliasActivos.put(idPedido, guardado);
                        if (sistema != null) sistema.mostrarAvisoEnBanda("Alias de grupo guardado: " + guardado);
                    }
                    refrescarMesasSalaActual();
                    if (idPedidoActivo == idPedido && numMesaSeleccionada > 0 && codigoMesaSeleccionada != null) {
                        seleccionarMesaParaComanda(numMesaSeleccionada, codigoMesaSeleccionada, idPedido);
                    }
                } catch (Exception ex) {
                    Throwable causa = ex.getCause() != null ? ex.getCause() : ex;
                    JOptionPane.showMessageDialog(PanelAtencionMesasSplit.this,
                            "No se pudo guardar el alias:\n"
                                    + (causa.getMessage() != null ? causa.getMessage() : "Error inesperado"),
                            "Etiquetar grupo / alias", JOptionPane.WARNING_MESSAGE);
                }
            }
        }.execute();
    }

    private void iniciarCambioDeMesa(int idPedido, int idSalaOrig, String nombreSalaOrig, int numMesaOrig) {
        if (idPedido <= 0 || !politicaAcceso.permite(PoliticaAcceso.Accion.OPERAR_MESAS)) {
            return;
        }
        record DatosCambioMesa(int version, boolean tieneComandas, List<Salas> salas, List<String> codigosAnexas) {}
        String actor = sistema != null ? sistema.getNombreUsuarioActual() : "Sistema";

        new javax.swing.SwingWorker<DatosCambioMesa, Void>() {
            @Override
            protected DatosCambioMesa doInBackground() {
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
                List<String> codigosAnexas = codigosAnexasDePedido(idPedido, salas);
                return new DatosCambioMesa(version, tieneComandas, salas != null ? salas : List.of(), codigosAnexas);
            }

            @Override
            protected void done() {
                try {
                    DatosCambioMesa datos = get();
                    java.awt.Window owner = SwingUtilities.getWindowAncestor(PanelAtencionMesasSplit.this);
                    DialogoCambiarMesa dlg = new DialogoCambiarMesa(
                            owner,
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
                                Map<Integer, Integer> ocup = new HashMap<>();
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
                                    SwingUtilities.invokeLater(() -> {
                                        if (sistema != null) {
                                            sistema.mostrarAvisoEnBanda(
                                                    "Mesa trasladada, pero no se pudo imprimir aviso a cocina: " + err);
                                        }
                                    }));
                        }
                        if (sistema != null) {
                            sistema.mostrarAvisoEnBanda("Cuenta #" + res.idPedido() + " trasladada a "
                                    + res.nombreSalaDestino() + " · Mesa " + res.numeroMesaDestino());
                        }
                        // Refrescar y mover la selección hacia la mesa destino
                        Salas salaDestinoObj = datos.salas().stream()
                                .filter(s -> s.getId() == res.idSalaDestino())
                                .findFirst().orElse(null);
                        if (salaDestinoObj != null) {
                            seleccionarSala(salaDestinoObj);
                        }
                        String pref = prefijosPorSala.getOrDefault(res.idSalaDestino(),
                                ServicioMesa.sugerirPrefijoBase(res.nombreSalaDestino(),
                                        salaDestinoObj != null && salaDestinoObj.esBarra()));
                        String codigoDest = ServicioMesa.formatearCodigo(pref, res.numeroMesaDestino());
                        seleccionarMesaParaComanda(res.numeroMesaDestino(), codigoDest, res.idPedido());
                    }
                } catch (Exception ex) {
                    Throwable causa = ex.getCause() != null ? ex.getCause() : ex;
                    JOptionPane.showMessageDialog(PanelAtencionMesasSplit.this,
                            "No se pudo preparar el cambio de mesa:\n"
                                    + (causa.getMessage() != null ? causa.getMessage() : "Error inesperado"),
                            "Cambiar de mesa", JOptionPane.WARNING_MESSAGE);
                }
            }
        }.execute();
    }

    private List<String> codigosAnexasDePedido(int idPedido, List<Salas> salas) {
        List<com.restaurante.shared.dto.MesaUnidaDto> anexas = pedidosControlador.consultarAnexasDePedido(idPedido);
        if (anexas == null || anexas.isEmpty()) return List.of();
        Map<Integer, String> prefs = salas != null && !salas.isEmpty()
                ? ServicioMesa.generarPrefijosSalas(salas)
                : prefijosPorSala;
        List<String> cods = new ArrayList<>();
        for (var u : anexas) {
            String pref = prefs.getOrDefault(u.idSalaSecundaria(), "S" + u.idSalaSecundaria());
            cods.add(ServicioMesa.formatearCodigo(pref, u.numMesaSecundaria()));
        }
        return cods;
    }

    private void iniciarAnexoMesaLibre(int idPedidoPrinc, int idSalaPrinc, String nombreSalaPrinc, int numMesaPrinc) {
        if (idPedidoPrinc <= 0 || !politicaAcceso.permite(PoliticaAcceso.Accion.OPERAR_MESAS)) {
            return;
        }
        String actor = sistema != null ? sistema.getNombreUsuarioActual() : "Sistema";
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
                    java.awt.Window owner = SwingUtilities.getWindowAncestor(PanelAtencionMesasSplit.this);
                    DialogoAnexarMesaLibre dlg = new DialogoAnexarMesaLibre(
                            owner, idPedidoPrinc, idSalaPrinc, nombreSalaPrinc, numMesaPrinc, salas,
                            idSala -> {
                                Map<Integer, Modelo.PedidosRepositorio.InfoMesaResumen> det =
                                        pedidosControlador.consultarDetalleMesasPendientes(idSala);
                                Map<Integer, Integer> ocup = new HashMap<>();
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
                        if (sistema != null) {
                            sistema.mostrarAvisoEnBanda("Mesa " + res.codigoSecundaria()
                                    + " anexada físicamente a la cuenta #" + res.idPedidoPrincipal() + ".");
                        }
                        refrescarMesasSalaActual();
                    }
                } catch (Exception ex) {
                    Throwable causa = ex.getCause() != null ? ex.getCause() : ex;
                    JOptionPane.showMessageDialog(PanelAtencionMesasSplit.this,
                            "No se pudo anexar la mesa libre:\n"
                                    + (causa.getMessage() != null ? causa.getMessage() : "Error inesperado"),
                            "Anexar mesa libre", JOptionPane.WARNING_MESSAGE);
                }
            }
        }.execute();
    }

    private void iniciarUnionDeMesas(int idPedidoOrig, int idSalaOrig, String nombreSalaOrig, int numMesaOrig) {
        if (idPedidoOrig <= 0 || !politicaAcceso.permite(PoliticaAcceso.Accion.OPERAR_MESAS)) {
            return;
        }
        record DatosUnion(int versionOrigen, boolean tieneComandas, List<Salas> salas) {}
        String actor = sistema != null ? sistema.getNombreUsuarioActual() : "Sistema";

        new javax.swing.SwingWorker<DatosUnion, Void>() {
            @Override
            protected DatosUnion doInBackground() {
                Pedidos ped = pedidosControlador.verPedido(idPedidoOrig);
                int version = ped != null && ped.getVersionPrecio() > 0 ? ped.getVersionPrecio() : 1;
                List<Salas> salas = salasControlador.listar();
                return new DatosUnion(version, true, salas != null ? salas : List.of());
            }

            @Override
            protected void done() {
                try {
                    DatosUnion datos = get();
                    java.awt.Window owner = SwingUtilities.getWindowAncestor(PanelAtencionMesasSplit.this);
                    DialogoUnirMesas dlg = new DialogoUnirMesas(
                            owner,
                            idPedidoOrig,
                            idSalaOrig,
                            nombreSalaOrig,
                            numMesaOrig,
                            datos.tieneComandas(),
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
                                    SwingUtilities.invokeLater(() -> {
                                        if (sistema != null) {
                                            sistema.mostrarAvisoEnBanda(
                                                    "Mesas unidas, pero no se pudo imprimir aviso a cocina: " + err);
                                        }
                                    }));
                        }
                        if (sistema != null) {
                            String extraFisica = res.mesaOrigenMantenidaOcupada()
                                    ? " · Mesa " + res.numeroMesaOrigen() + " sigue unida hasta cobrar"
                                    : "";
                            sistema.mostrarAvisoEnBanda("Cuenta #" + res.idPedidoOrigen() + " unida a "
                                    + res.nombreSalaDestino() + " · Mesa " + res.numeroMesaDestino()
                                    + " (Pedido #" + res.idPedidoDestino() + ")" + extraFisica);
                        }
                        Salas salaDestinoObj = datos.salas().stream()
                                .filter(s -> s.getId() == res.idSalaDestino())
                                .findFirst().orElse(null);
                        if (salaDestinoObj != null) {
                            seleccionarSala(salaDestinoObj);
                        }
                        String pref = prefijosPorSala.getOrDefault(res.idSalaDestino(),
                                ServicioMesa.sugerirPrefijoBase(res.nombreSalaDestino(),
                                        salaDestinoObj != null && salaDestinoObj.esBarra()));
                        String codigoDest = ServicioMesa.formatearCodigo(pref, res.numeroMesaDestino());
                        seleccionarMesaParaComanda(res.numeroMesaDestino(), codigoDest, res.idPedidoDestino());
                    }
                } catch (Exception ex) {
                    Throwable causa = ex.getCause() != null ? ex.getCause() : ex;
                    JOptionPane.showMessageDialog(PanelAtencionMesasSplit.this,
                            "No se pudo preparar la unión de mesas:\n"
                                    + (causa.getMessage() != null ? causa.getMessage() : "Error inesperado"),
                            "Unir mesas", JOptionPane.WARNING_MESSAGE);
                }
            }
        }.execute();
    }

    private void iniciarTransferenciaDeItems(int idPedidoOrig, int idSalaOrig, String nombreSalaOrig, int numMesaOrig) {
        if (idPedidoOrig <= 0 || !politicaAcceso.permite(PoliticaAcceso.Accion.OPERAR_MESAS)) {
            return;
        }
        record DatosTransferencia(int versionOrigen, List<DetallePedido> detalles, List<Salas> salas) {}
        String actor = sistema != null ? sistema.getNombreUsuarioActual() : "Sistema";

        new javax.swing.SwingWorker<DatosTransferencia, Void>() {
            @Override
            protected DatosTransferencia doInBackground() {
                Pedidos ped = pedidosControlador.verPedido(idPedidoOrig);
                int version = ped != null && ped.getVersionPrecio() > 0 ? ped.getVersionPrecio() : 1;
                List<DetallePedido> detalles = pedidosControlador.verPedidoDetalle(idPedidoOrig);
                List<Salas> salas = salasControlador.listar();
                return new DatosTransferencia(version,
                        detalles != null ? detalles : List.of(),
                        salas != null ? salas : List.of());
            }

            @Override
            protected void done() {
                try {
                    DatosTransferencia datos = get();
                    java.awt.Window owner = SwingUtilities.getWindowAncestor(PanelAtencionMesasSplit.this);
                    DialogoTransferirItems dlg = new DialogoTransferirItems(
                            owner,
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
                                    SwingUtilities.invokeLater(() -> {
                                        if (sistema != null) {
                                            sistema.mostrarAvisoEnBanda(
                                                    "Ítems transferidos, pero no se pudo imprimir aviso a cocina: " + err);
                                        }
                                    }));
                        }
                        if (sistema != null) {
                            sistema.mostrarAvisoEnBanda("Ítems transferidos a " + res.nombreSalaDestino()
                                    + " · Mesa " + res.numeroMesaDestino()
                                    + (res.origenCerradoPorVacio() ? " (mesa origen liberada)" : ""));
                        }
                        int salaTarget = res.origenCerradoPorVacio() ? res.idSalaDestino() : res.idSalaOrigen();
                        int mesaTarget = res.origenCerradoPorVacio() ? res.numeroMesaDestino() : res.numeroMesaOrigen();
                        int pedTarget = res.origenCerradoPorVacio() ? res.idPedidoDestino() : res.idPedidoOrigen();
                        String nomSalaTarget = res.origenCerradoPorVacio() ? res.nombreSalaDestino() : res.nombreSalaOrigen();
                        Salas salaObj = datos.salas().stream().filter(s -> s.getId() == salaTarget).findFirst().orElse(null);
                        if (salaObj != null) seleccionarSala(salaObj);
                        String pref = prefijosPorSala.getOrDefault(salaTarget,
                                ServicioMesa.sugerirPrefijoBase(nomSalaTarget, salaObj != null && salaObj.esBarra()));
                        seleccionarMesaParaComanda(mesaTarget, ServicioMesa.formatearCodigo(pref, mesaTarget), pedTarget);
                    }
                } catch (Exception ex) {
                    Throwable causa = ex.getCause() != null ? ex.getCause() : ex;
                    JOptionPane.showMessageDialog(PanelAtencionMesasSplit.this,
                            "No se pudo preparar la transferencia de ítems:\n"
                                    + (causa.getMessage() != null ? causa.getMessage() : "Error inesperado"),
                            "Transferir ítems", JOptionPane.WARNING_MESSAGE);
                }
            }
        }.execute();
    }

    private void iniciarDivisionDeCuenta(int idPedidoOrig, int idSalaOrig, String nombreSalaOrig, int numMesaOrig) {
        if (idPedidoOrig <= 0 || !politicaAcceso.permite(PoliticaAcceso.Accion.OPERAR_MESAS)) {
            return;
        }
        record DatosDivision(int versionOrigen, List<DetallePedido> detalles, List<Salas> salas) {}
        String actor = sistema != null ? sistema.getNombreUsuarioActual() : "Sistema";

        new javax.swing.SwingWorker<DatosDivision, Void>() {
            @Override
            protected DatosDivision doInBackground() {
                Pedidos ped = pedidosControlador.verPedido(idPedidoOrig);
                int version = ped != null && ped.getVersionPrecio() > 0 ? ped.getVersionPrecio() : 1;
                List<DetallePedido> dets = pedidosControlador.verPedidoDetalle(idPedidoOrig);
                List<Salas> salas = salasControlador.listar();
                return new DatosDivision(version, dets != null ? dets : List.of(), salas != null ? salas : List.of());
            }

            @Override
            protected void done() {
                try {
                    DatosDivision datos = get();
                    java.awt.Window owner = SwingUtilities.getWindowAncestor(PanelAtencionMesasSplit.this);
                    DialogoDividirCuenta dlg = new DialogoDividirCuenta(
                            owner,
                            idPedidoOrig,
                            idSalaOrig,
                            nombreSalaOrig,
                            numMesaOrig,
                            datos.detalles(),
                            datos.salas(),
                            idSala -> {
                                Map<Integer, Modelo.PedidosRepositorio.InfoMesaResumen> det =
                                        pedidosControlador.consultarDetalleMesasPendientes(idSala);
                                Map<Integer, Integer> ocup = new HashMap<>();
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
                        if (sistema != null) {
                            String destinoTxt = res.numeroMesaDestino() != null
                                    ? (res.nombreSalaDestino() + " · Mesa " + res.numeroMesaDestino())
                                    : "Cuenta independiente #" + res.idPedidoNuevo();
                            sistema.mostrarAvisoEnBanda("Cuenta dividida → " + destinoTxt
                                    + " ($" + res.totalNuevoUsd().toPlainString() + ")");
                        }
                        Salas salaActualObj = datos.salas().stream()
                                .filter(s -> s.getId() == idSalaOrig).findFirst().orElse(null);
                        if (salaActualObj != null) seleccionarSala(salaActualObj);
                        if (dlg.debeAbrirCobroInmediato() && sistema != null
                                && politicaAcceso.permite(PoliticaAcceso.Accion.COBRAR_PEDIDOS)) {
                            sistema.abrirPedidoParaCobro(res.idPedidoNuevo());
                        } else {
                            seleccionarMesaParaComanda(numMesaOrig, codigoMesaSeleccionada, idPedidoOrig);
                        }
                    }
                } catch (Exception ex) {
                    Throwable causa = ex.getCause() != null ? ex.getCause() : ex;
                    JOptionPane.showMessageDialog(PanelAtencionMesasSplit.this,
                            "No se pudo preparar la división de cuenta:\n"
                                    + (causa.getMessage() != null ? causa.getMessage() : "Error inesperado"),
                            "Dividir cuenta", JOptionPane.WARNING_MESSAGE);
                }
            }
        }.execute();
    }

    private void iniciarReasignacionMesonero(int idPedido, int idSalaOrig, String nombreSalaOrig, int numMesaOrig) {
        if (idPedido <= 0 || !politicaAcceso.permite(PoliticaAcceso.Accion.OPERAR_MESAS)) {
            return;
        }
        record DatosReasig(int version, Integer idMesActual, String nomMesActual, List<Modelo.Mesonero> activos) {}
        String actor = sistema != null ? sistema.getNombreUsuarioActual() : "Sistema";

        new javax.swing.SwingWorker<DatosReasig, Void>() {
            @Override
            protected DatosReasig doInBackground() {
                Pedidos ped = pedidosControlador.verPedido(idPedido);
                int version = ped != null && ped.getVersionPrecio() > 0 ? ped.getVersionPrecio() : 1;
                Integer idMes = ped != null ? ped.getIdMesonero() : null;
                String nomMes = ped != null ? ped.getMesoneroNombre() : null;
                List<Modelo.Mesonero> activos = sistema != null ? sistema.listarMesonerosActivos() : List.of();
                return new DatosReasig(version, idMes, nomMes, activos != null ? activos : List.of());
            }

            @Override
            protected void done() {
                try {
                    DatosReasig datos = get();
                    java.awt.Window owner = SwingUtilities.getWindowAncestor(PanelAtencionMesasSplit.this);
                    DialogoReasignarMesonero dlg = new DialogoReasignarMesonero(
                            owner,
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
                        if (sistema != null) {
                            sistema.mostrarAvisoEnBanda("Mesonero reasignado en " + res.nombreSala()
                                    + " · Mesa " + res.numeroMesa() + " → " + res.nombreMesoneroNuevo());
                        }
                        Salas salaActualObj = salasCache.stream()
                                .filter(s -> s.getId() == idSalaOrig).findFirst().orElse(null);
                        if (salaActualObj != null) seleccionarSala(salaActualObj);
                        seleccionarMesaParaComanda(numMesaOrig, codigoMesaSeleccionada, idPedido);
                    }
                } catch (Exception ex) {
                    Throwable causa = ex.getCause() != null ? ex.getCause() : ex;
                    JOptionPane.showMessageDialog(PanelAtencionMesasSplit.this,
                            "No se pudo preparar la reasignación de mesonero:\n"
                                    + (causa.getMessage() != null ? causa.getMessage() : "Error inesperado"),
                            "Reasignar mesonero", JOptionPane.WARNING_MESSAGE);
                }
            }
        }.execute();
    }

    public int getCantidadItemsEnCarrito() {
        return modeloCarrito != null ? modeloCarrito.getRowCount() : 0;
    }

    public JTable getTablaCatalogo() {
        return tblCatalogoPlatos;
    }

    public java.util.Collection<Platos> getPlatosCatalogo() {
        return new java.util.ArrayList<>(platosPorId.values());
    }

    public JTable getTablaCarrito() {
        return tblCarrito;
    }

    public void agregarPlatoSeleccionadoACarrito() {
        agregarPlatoSeleccionadoAlCarrito();
    }

    public JButton getBtnLimpiar() {
        return btnLimpiar;
    }

    public JButton getBtnCortesia() {
        return btnCortesia;
    }

    public JButton getBtnFuga() {
        return btnFuga;
    }

    public JButton getBtnEnviarCocina() {
        return btnEnviarCocina;
    }

    public JButton getBtnCobrar() {
        return btnCobrar;
    }

    public int getIdPedidoActivo() {
        return idPedidoActivo;
    }

    public boolean tieneMesaSeleccionada() {
        return numMesaSeleccionada > 0 && idSalaSeleccionada > 0;
    }

    public int getNumMesaSeleccionada() {
        return numMesaSeleccionada;
    }

    public String getCodigoMesaSeleccionada() {
        return codigoMesaSeleccionada != null && !codigoMesaSeleccionada.isBlank()
                ? codigoMesaSeleccionada : ("Mesa " + numMesaSeleccionada);
    }

    public javax.swing.JComponent getComponenteParaAnclarPopup() {
        return txtBuscarPlato != null ? txtBuscarPlato : this;
    }

    public void agregarPlatoDirectoAlCarrito(Platos platoObj) {
        if (numMesaSeleccionada <= 0) {
            sistema.mostrarAvisoEnBanda("Primero selecciona una mesa a la izquierda");
            return;
        }
        if (platoObj == null) return;
        if (!platoObj.isPrecioClasificado()) {
            sistema.mostrarAvisoEnBanda("El producto '" + platoObj.getNombre() + "' no está clasificado con moneda/IVA.");
            return;
        }
        int idPlato = platoObj.getId();
        DialogoSeleccionVariantes.Seleccion seleccionVar = seleccionarVariantesParaPlato(idPlato, platoObj);
        if (seleccionVar == null) {
            return;
        }
        insertarFilaEnCarritoSplit(idPlato, platoObj.getNombre(), platoObj,
                seleccionVar.idsComoTexto(), seleccionVar.textoResumen());
    }

    private void abrirMesaPrincipalDesdeUnida(com.restaurante.shared.dto.MesaUnidaDto vinculo, String codigoSecundaria) {
        if (vinculo == null) return;
        String prefPrinc = prefijosPorSala.getOrDefault(vinculo.idSalaPrincipal(), "S" + vinculo.idSalaPrincipal());
        String codigoPrinc = ServicioMesa.formatearCodigo(prefPrinc, vinculo.numMesaPrincipal());
        if (vinculo.idSalaPrincipal() != idSalaSeleccionada && salasCache != null) {
            Salas salaObj = salasCache.stream().filter(s -> s != null && s.getId() == vinculo.idSalaPrincipal())
                    .findFirst().orElse(null);
            if (salaObj != null) {
                seleccionarSala(salaObj);
            }
        }
        seleccionarMesaParaComanda(vinculo.numMesaPrincipal(), codigoPrinc, vinculo.idPedidoPrincipal());
        if (sistema != null) {
            sistema.mostrarAvisoEnBanda("Mesa " + codigoSecundaria + " unida físicamente a " + codigoPrinc
                    + " (Pedido #" + vinculo.idPedidoPrincipal() + ")");
        }
    }

    private void mostrarMenuMesaUnida(Component invoker, com.restaurante.shared.dto.MesaUnidaDto vinculo,
            String codigoSecundaria, int x, int y) {
        if (vinculo == null) return;
        String prefPrinc = prefijosPorSala.getOrDefault(vinculo.idSalaPrincipal(), "S" + vinculo.idSalaPrincipal());
        String codigoPrinc = ServicioMesa.formatearCodigo(prefPrinc, vinculo.numMesaPrincipal());
        javax.swing.JPopupMenu menu = new javax.swing.JPopupMenu();
        javax.swing.JMenuItem miIr = new javax.swing.JMenuItem("Ir a cuenta principal (" + codigoPrinc + ")");
        miIr.addActionListener(a -> abrirMesaPrincipalDesdeUnida(vinculo, codigoSecundaria));
        menu.add(miIr);

        javax.swing.JMenuItem miDesv = new javax.swing.JMenuItem(
                "Separar mesa " + codigoSecundaria + " (liberar; productos quedan en " + codigoPrinc + ")");
        miDesv.addActionListener(a -> desvincularMesaSecundariaAsync(vinculo, codigoSecundaria));
        menu.add(miDesv);
        menu.show(invoker, x, y);
    }

    private void desvincularMesaSecundariaAsync(com.restaurante.shared.dto.MesaUnidaDto vinculo, String codigoSecundaria) {
        String prefPrinc = prefijosPorSala.getOrDefault(vinculo.idSalaPrincipal(), "S" + vinculo.idSalaPrincipal());
        String codigoPrinc = ServicioMesa.formatearCodigo(prefPrinc, vinculo.numMesaPrincipal());
        desvincularMesasSecundariasAsync(List.of(vinculo), codigoPrinc);
    }

    private void desvincularMesasSecundariasAsync(
            List<com.restaurante.shared.dto.MesaUnidaDto> vinculos, String codigoPrinc) {
        if (vinculos == null || vinculos.isEmpty()) return;
        String actor = sistema != null ? sistema.getNombreUsuarioActual() : "Sistema";
        com.restaurante.shared.dto.MesaUnidaDto primero = vinculos.get(0);
        new javax.swing.SwingWorker<List<com.restaurante.shared.dto.ResultadoDesvincularMesaDto>, Void>() {
            @Override
            protected List<com.restaurante.shared.dto.ResultadoDesvincularMesaDto> doInBackground() {
                List<com.restaurante.shared.dto.ResultadoDesvincularMesaDto> resultados = new ArrayList<>();
                for (var v : vinculos) {
                    resultados.add(pedidosControlador.desvincularMesaUnida(
                            v.idSalaSecundaria(), v.numMesaSecundaria(), actor));
                }
                return resultados;
            }

            @Override
            protected void done() {
                try {
                    get();
                    if (ultimasMesasUnidas != null && !ultimasMesasUnidas.isEmpty()) {
                        Map<Integer, com.restaurante.shared.dto.MesaUnidaDto> copia = new HashMap<>(ultimasMesasUnidas);
                        for (var v : vinculos) {
                            if (v.idSalaSecundaria() == idSalaSeleccionada) {
                                copia.remove(v.numMesaSecundaria());
                            }
                        }
                        ultimasMesasUnidas = copia;
                    }
                    if (ultimasAnexasPedidoActivo != null && !ultimasAnexasPedidoActivo.isEmpty()) {
                        ultimasAnexasPedidoActivo = ultimasAnexasPedidoActivo.stream()
                                .filter(a -> vinculos.stream().noneMatch(v ->
                                        v.idSalaSecundaria() == a.idSalaSecundaria()
                                                && v.numMesaSecundaria() == a.numMesaSecundaria()))
                                .toList();
                    }
                    if (sistema != null) {
                        if (vinculos.size() == 1) {
                            String prefSec = prefijosPorSala.getOrDefault(
                                    primero.idSalaSecundaria(), "S" + primero.idSalaSecundaria());
                            String codSec = ServicioMesa.formatearCodigo(prefSec, primero.numMesaSecundaria());
                            sistema.mostrarAvisoEnBanda("Mesa " + codSec
                                    + " separada y liberada. Los productos se conservan en "
                                    + codigoPrinc + " (Pedido #" + primero.idPedidoPrincipal() + ").");
                        } else {
                            sistema.mostrarAvisoEnBanda(vinculos.size()
                                    + " mesas secundarias separadas y liberadas. Los productos se conservan en "
                                    + codigoPrinc + " (Pedido #" + primero.idPedidoPrincipal() + ").");
                        }
                    }
                    refrescarMesasSalaActual();
                    // Re-seleccionar y recargar la mesa principal activa para reflejar cabecera limpia y todos sus productos
                    boolean secundariaEstabaActiva = vinculos.stream().anyMatch(
                            v -> v.idSalaSecundaria() == idSalaSeleccionada && v.numMesaSecundaria() == numMesaSeleccionada);
                    if (primero.idPedidoPrincipal() > 0
                            && (idPedidoActivo == primero.idPedidoPrincipal()
                                    || secundariaEstabaActiva
                                    || idPedidoActivo <= 0)) {
                        if (primero.idSalaPrincipal() == idSalaSeleccionada) {
                            seleccionarMesaParaComanda(
                                    primero.numMesaPrincipal(), codigoPrinc, primero.idPedidoPrincipal());
                        } else {
                            cargarDetallesPedidoExistente(primero.idPedidoPrincipal());
                        }
                    }
                } catch (Exception ex) {
                    Throwable causa = ex.getCause() != null ? ex.getCause() : ex;
                    JOptionPane.showMessageDialog(PanelAtencionMesasSplit.this,
                            "No se pudo separar la mesa:\n"
                                    + (causa.getMessage() != null ? causa.getMessage() : "Error inesperado"),
                            "Separar mesa", JOptionPane.WARNING_MESSAGE);
                }
            }
        }.execute();
    }

    private void marcarMesaListaAsync(int idSala, int numMesa, String codigoMesa, boolean abrirDespues) {
        String actor = sistema != null ? sistema.getNombreUsuarioActual() : "Sistema";
        new javax.swing.SwingWorker<Boolean, Void>() {
            @Override
            protected Boolean doInBackground() {
                return pedidosControlador.marcarMesaLista(idSala, numMesa, actor);
            }

            @Override
            protected void done() {
                try {
                    get();
                    if (sistema != null) {
                        sistema.mostrarAvisoEnBanda("Mesa " + codigoMesa + " marcada como lista (Libre).");
                    }
                    refrescarMesasSalaActual();
                    if (abrirDespues) {
                        seleccionarMesaParaComanda(numMesa, codigoMesa, 0);
                    }
                } catch (Exception ex) {
                    Throwable causa = ex.getCause() != null ? ex.getCause() : ex;
                    JOptionPane.showMessageDialog(PanelAtencionMesasSplit.this,
                            "No se pudo marcar la mesa como lista:\n"
                                    + (causa.getMessage() != null ? causa.getMessage() : "Error inesperado"),
                            "Marcar mesa lista", JOptionPane.WARNING_MESSAGE);
                }
            }
        }.execute();
    }

    private JPanel crearLeyendaMini() {
        JPanel pnl = new JPanel(new WrapLayout(FlowLayout.LEFT, 6, 2));
        pnl.setOpaque(false);
        pnl.add(cuadroLeyenda(ServicioMesa.FONDO_MESA_LIBRE, "Libre"));
        pnl.add(cuadroLeyenda(ServicioMesa.FONDO_MESA_OCUPADA, "Ocupada"));
        pnl.add(cuadroLeyenda(ServicioMesa.FONDO_MESA_UNIDA, "Unida"));
        pnl.add(cuadroLeyenda(ServicioMesa.FONDO_MESA_PREFACTURA, "Cuenta"));
        pnl.add(cuadroLeyenda(ServicioMesa.FONDO_MESA_COBRADA, "Por limpiar"));
        return pnl;
    }

    private JPanel cuadroLeyenda(Color color, String texto) {
        JPanel item = new JPanel(new FlowLayout(FlowLayout.LEFT, 3, 0));
        item.setOpaque(false);
        JPanel dot = new JPanel();
        dot.setPreferredSize(new Dimension(10, 10));
        dot.setBackground(color);
        dot.setBorder(BorderFactory.createLineBorder(Color.DARK_GRAY, 1));
        JLabel lbl = new JLabel(texto);
        lbl.setFont(new Font("Segoe UI", Font.PLAIN, 10));
        lbl.setForeground(new Color(80, 80, 80));
        item.add(dot);
        item.add(lbl);
        return item;
    }

    private static String escapeHtml(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }

    public void enfocarBuscador() {
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(this::enfocarBuscador);
            return;
        }
        if (txtBuscarPlato != null) {
            txtBuscarPlato.requestFocusInWindow();
            txtBuscarPlato.selectAll();
        }
    }

    public void ejecutarAccionEnviarCocina() {
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(this::ejecutarAccionEnviarCocina);
            return;
        }
        if (btnEnviarCocina != null && btnEnviarCocina.isEnabled() && btnEnviarCocina.isShowing()) {
            enviarPedidoCocina();
        }
    }

    public void ejecutarAccionPreFactura() {
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(this::ejecutarAccionPreFactura);
            return;
        }
        if (btnPreFactura != null && btnPreFactura.isEnabled() && btnPreFactura.isShowing()) {
            emitirPreFacturaDirecta();
        }
    }

    public void ejecutarAccionCobrar() {
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(this::ejecutarAccionCobrar);
            return;
        }
        if (btnCobrar != null && btnCobrar.isEnabled() && btnCobrar.isShowing()) {
            cobrarPedidoDirecto();
        }
    }

    public boolean puedeCobrar() {
        return btnCobrar != null && btnCobrar.isEnabled();
    }

    public void manejarTeclaEscape() {
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(this::manejarTeclaEscape);
            return;
        }
        // 1. Si el buscador tiene texto o foco, limpiarlo y restaurar catálogo
        if (txtBuscarPlato != null && (txtBuscarPlato.isFocusOwner() || !txtBuscarPlato.getText().trim().isEmpty())) {
            txtBuscarPlato.setText("");
            filtrarCatalogoPlatos("");
            txtBuscarPlato.requestFocusInWindow();
            return;
        }
        // 2. Deseleccionar filas sin destruir la comanda (evita borrar comanda por accidente)
        if (tblCarrito != null && tblCarrito.isFocusOwner()) {
            tblCarrito.clearSelection();
            if (txtBuscarPlato != null) {
                txtBuscarPlato.requestFocusInWindow();
            }
            return;
        }
        if (tblCatalogoPlatos != null && tblCatalogoPlatos.isFocusOwner()) {
            tblCatalogoPlatos.clearSelection();
            if (txtBuscarPlato != null) {
                txtBuscarPlato.requestFocusInWindow();
            }
        }
    }

    public void configurarAtajosTeclado() {
        InputMap im = getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT);
        ActionMap am = getActionMap();

        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_F1, 0), "split.buscar");
        am.put("split.buscar", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                enfocarBuscador();
            }
        });

        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_F2, 0), "split.cocina");
        am.put("split.cocina", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                ejecutarAccionEnviarCocina();
            }
        });

        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_F3, 0), "split.prefactura");
        am.put("split.prefactura", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                ejecutarAccionPreFactura();
            }
        });

        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_F4, 0), "split.favoritos");
        am.put("split.favoritos", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                if (sistema != null) {
                    sistema.mostrarPopupFavoritos();
                }
            }
        });

        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_F5, 0), "split.refrescar");
        am.put("split.refrescar", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                refrescarMesasSalaActual();
            }
        });

        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_F12, 0), "split.cobrar");
        am.put("split.cobrar", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                ejecutarAccionCobrar();
            }
        });

        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "split.escape");
        am.put("split.escape", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                manejarTeclaEscape();
            }
        });

        configurarAtajosCarrito();
    }

    private void configurarAtajosCarrito() {
        if (tblCarrito == null) return;
        InputMap imCarrito = tblCarrito.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT);
        ActionMap amCarrito = tblCarrito.getActionMap();

        imCarrito.put(KeyStroke.getKeyStroke(KeyEvent.VK_ADD, 0), "carrito.mas");
        imCarrito.put(KeyStroke.getKeyStroke(KeyEvent.VK_PLUS, 0), "carrito.mas");
        amCarrito.put("carrito.mas", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                ajustarCantidadFilaSeleccionada(1);
            }
        });

        imCarrito.put(KeyStroke.getKeyStroke(KeyEvent.VK_SUBTRACT, 0), "carrito.menos");
        imCarrito.put(KeyStroke.getKeyStroke(KeyEvent.VK_MINUS, 0), "carrito.menos");
        amCarrito.put("carrito.menos", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                ajustarCantidadFilaSeleccionada(-1);
            }
        });

        imCarrito.put(KeyStroke.getKeyStroke(KeyEvent.VK_DELETE, 0), "carrito.quitar");
        amCarrito.put("carrito.quitar", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                eliminarFilaSeleccionada();
            }
        });
    }

    /**
     * Apila filas de acciones asignando primero el ancho real del panel y luego
     * consultando su alto preferido; así los WrapLayout internos hacen el salto
     * de fila antes de que se calcule la altura total.
     */
    private static final class AccionesSplitPanel extends JPanel {
        @Override
        public Dimension getPreferredSize() {
            int ancho = getWidth();
            if (ancho <= 0 && getParent() != null) {
                ancho = getParent().getWidth();
            }
            if (ancho <= 0) {
                ancho = 480;
            }
            if (getLayout() instanceof AccionesVerticalLayout layout) {
                return layout.dimensionParaAncho(this, ancho);
            }
            return super.getPreferredSize();
        }
    }

    private static final class AccionesVerticalLayout implements java.awt.LayoutManager {
        @Override
        public void addLayoutComponent(String name, Component comp) {
        }

        @Override
        public void removeLayoutComponent(Component comp) {
        }

        @Override
        public Dimension preferredLayoutSize(Container parent) {
            int ancho = parent.getWidth();
            if (ancho <= 0 && parent.getParent() != null) {
                ancho = parent.getParent().getWidth();
            }
            if (ancho <= 0) {
                ancho = 480;
            }
            return dimensionParaAncho(parent, ancho);
        }

        @Override
        public Dimension minimumLayoutSize(Container parent) {
            return preferredLayoutSize(parent);
        }

        Dimension dimensionParaAncho(Container parent, int ancho) {
            java.awt.Insets in = parent.getInsets();
            int anchoUtil = Math.max(1, ancho - in.left - in.right);
            int alto = in.top + in.bottom;
            for (Component c : parent.getComponents()) {
                if (!c.isVisible()) {
                    continue;
                }
                Dimension pref = tamanoHijo(c, anchoUtil);
                alto += pref.height;
            }
            return new Dimension(anchoUtil + in.left + in.right, alto);
        }

        private Dimension tamanoHijo(Component c, int ancho) {
            if (c instanceof Container cont && cont.getLayout() instanceof WrapLayout wrap) {
                return wrap.preferredLayoutSizeParaAncho(cont, ancho);
            }
            return c.getPreferredSize();
        }

        @Override
        public void layoutContainer(Container parent) {
            java.awt.Insets in = parent.getInsets();
            int ancho = Math.max(1, parent.getWidth() - in.left - in.right);
            int y = in.top;
            for (Component c : parent.getComponents()) {
                if (!c.isVisible()) {
                    continue;
                }
                int alto = Math.max(1, tamanoHijo(c, ancho).height);
                c.setBounds(in.left, y, ancho, alto);
                y += alto;
            }
        }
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
            return orientation == SwingConstants.VERTICAL ? visibleRect.height : visibleRect.width;
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return getParent() != null && getParent().getHeight() >= getPreferredSize().height;
        }
    }
}
