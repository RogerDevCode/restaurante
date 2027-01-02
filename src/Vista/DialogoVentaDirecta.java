package Vista;

import Controlador.PedidosControlador;
import Controlador.PlatosControlador;
import Servicio.CalculoMonetarioPedido;
import Modelo.Config;
import Modelo.DetallePedido;
import Modelo.Pedidos;
import Modelo.Platos;
import Modelo.ResultadoPedidoComanda;
import Servicio.PoliticaAcceso;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Window;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableModel;

/**
 * Diálogo ágil de «Venta directa» sin sala ni mesa (tipo_pedido = RAPIDO).
 * Permite seleccionar productos, indicar por línea si se envía a cocina o no
 * (precargado según la configuración de categoría/plato: bebidas=no, comidas=sí),
 * facturar en 1 paso e imprimir el ticket corto sin sala ni mesa.
 */
public final class DialogoVentaDirecta extends JDialog {

    private static final Color COLOR_HEADER = new Color(15, 118, 110);
    private static final Color COLOR_BG = new Color(248, 250, 252);
    private static final Color COLOR_VERDE = new Color(21, 128, 61);
    private static final Color COLOR_AMBAR = new Color(180, 83, 9);

    public record LineaVentaDirecta(Platos plato, int cantidad, boolean enviarCocina) { }

    public record ResultadoRegistroVentaDirecta(
            int idPedido,
            Pedidos pedido,
            List<DetallePedido> detalles,
            boolean envioACocina,
            ResultadoPedidoComanda resultadoComanda) { }

    private final Sistema sistemaOpcional;
    private final PlatosControlador platosControlador;
    private final PedidosControlador pedidosControlador;
    private final PoliticaAcceso politicaAcceso;
    private BigDecimal tasaActiva;
    private final BigDecimal ivaGlobal;
    private final String nombreUsuario;
    private final boolean emitirComandaSistema;
    private final Consumer<ResultadoRegistroVentaDirecta> alRegistrarParaCobro;

    private final JLabel lblIndicadorDiscretoModo;
    private final JTextField txtBuscar;
    private final JCheckBox chkFavoritos;
    private final DefaultTableModel modeloCatalogo;
    private final JTable tblCatalogo;
    private final DefaultTableModel modeloCarrito;
    private final JTable tblCarrito;
    private final JLabel lblResumenCocina;
    private final JLabel lblTotalUsd;
    private final JLabel lblTotalBs;
    private final JLabel lblEstado;
    private final JButton btnAgregar;
    private final JButton btnMas;
    private final JButton btnMenos;
    private final JButton btnQuitar;
    private final JButton btnNingunoCocina;
    private final JButton btnFacturar;
    private final JButton btnCerrar;
    private final JButton btnReintentarCatalogo;

    private List<Platos> catalogoCompleto = new ArrayList<>();
    private List<Platos> catalogoFiltrado = new ArrayList<>();
    private final List<LineaVentaDirecta> carrito = new ArrayList<>();
    private boolean actualizandoTablaCarrito = false;
    private boolean procesando = false;

    public DialogoVentaDirecta(
            Sistema owner,
            PlatosControlador platosControlador,
            PedidosControlador pedidosControlador,
            PoliticaAcceso politicaAcceso) {
        this(owner, ModalityType.APPLICATION_MODAL, owner, platosControlador, pedidosControlador, politicaAcceso,
                owner != null ? owner.getTasaActual() : BigDecimal.ONE,
                resolverIvaGlobal(owner),
                owner != null ? owner.getNombreUsuarioActual() : "Caja",
                owner == null || owner.debeEmitirComandaCocina(),
                null);
    }

    static DialogoVentaDirecta crearParaPrueba(
            Window owner,
            PlatosControlador platosControlador,
            PedidosControlador pedidosControlador,
            PoliticaAcceso politicaAcceso,
            BigDecimal tasaActiva,
            BigDecimal ivaGlobal,
            String nombreUsuario,
            boolean emitirComandaSistema,
            Consumer<ResultadoRegistroVentaDirecta> alRegistrarParaCobro) {
        return new DialogoVentaDirecta(owner, ModalityType.MODELESS, null,
                platosControlador, pedidosControlador, politicaAcceso,
                tasaActiva, ivaGlobal, nombreUsuario, emitirComandaSistema, alRegistrarParaCobro);
    }

    private DialogoVentaDirecta(
            Window owner,
            ModalityType modality,
            Sistema sistemaOpcional,
            PlatosControlador platosControlador,
            PedidosControlador pedidosControlador,
            PoliticaAcceso politicaAcceso,
            BigDecimal tasaActiva,
            BigDecimal ivaGlobal,
            String nombreUsuario,
            boolean emitirComandaSistema,
            Consumer<ResultadoRegistroVentaDirecta> alRegistrarParaCobro) {
        super(owner, "Venta directa (sin mesa · ticket corto)", modality);
        this.sistemaOpcional = sistemaOpcional;
        this.platosControlador = Objects.requireNonNull(platosControlador, "platosControlador es obligatorio");
        this.pedidosControlador = Objects.requireNonNull(pedidosControlador, "pedidosControlador es obligatorio");
        this.politicaAcceso = Objects.requireNonNull(politicaAcceso, "politicaAcceso es obligatorio");
        this.tasaActiva = (tasaActiva != null && tasaActiva.signum() > 0)
                ? tasaActiva.setScale(4, RoundingMode.HALF_UP) : BigDecimal.ONE.setScale(4, RoundingMode.HALF_UP);
        this.ivaGlobal = (ivaGlobal != null && ivaGlobal.signum() >= 0) ? ivaGlobal : BigDecimal.ZERO;
        this.nombreUsuario = (nombreUsuario == null || nombreUsuario.isBlank()) ? "Caja" : nombreUsuario.trim();
        this.emitirComandaSistema = emitirComandaSistema;
        this.alRegistrarParaCobro = alRegistrarParaCobro;

        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        java.awt.Rectangle areaUtil = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        int anchoVd = Math.min(1020, Math.max(640, areaUtil.width - 24));
        int altoVd = Math.min(620, Math.max(460, areaUtil.height - 40));
        setPreferredSize(new Dimension(anchoVd, altoVd));
        setMinimumSize(new Dimension(Math.min(860, anchoVd), Math.min(500, altoVd)));

        JPanel raiz = new JPanel(new BorderLayout(0, 10));
        raiz.setBackground(COLOR_BG);
        raiz.setBorder(new EmptyBorder(12, 14, 12, 14));

        // Cabecera
        JPanel cab = new JPanel(new BorderLayout(10, 0));
        cab.setBackground(COLOR_HEADER);
        cab.setBorder(new EmptyBorder(10, 14, 10, 14));
        JPanel cabTxt = new JPanel();
        cabTxt.setLayout(new BoxLayout(cabTxt, BoxLayout.Y_AXIS));
        cabTxt.setOpaque(false);
        JLabel lblTit = new JLabel("Venta Directa — Mostrador / Para llevar");
        lblTit.setFont(new Font("Segoe UI", Font.BOLD, 16));
        lblTit.setForeground(Color.WHITE);
        lblTit.setIcon(IconosSistema.icono(IconosSistema.Tipo.CAJA, 18, Color.WHITE));
        lblTit.setIconTextGap(8);
        JTextArea lblSub = AjusteTextoUi.crearTextoEnvolvente(
                "Sin sala ni mesa · Marca «Cocina» solo en los productos que deban prepararse · Ticket corto",
                new Font("Segoe UI", Font.PLAIN, 12), new Color(204, 251, 241));
        lblSub.setAlignmentX(LEFT_ALIGNMENT);
        cabTxt.add(lblTit);
        cabTxt.add(lblSub);
        cab.add(cabTxt, BorderLayout.CENTER);
        JPanel pnlCabDer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        pnlCabDer.setOpaque(false);
        lblIndicadorDiscretoModo = new JLabel("🌿");
        lblIndicadorDiscretoModo.setName("lblIndicadorDiscretoModoVD");
        lblIndicadorDiscretoModo.setFont(new Font("Segoe UI Emoji", Font.PLAIN, 15));
        lblIndicadorDiscretoModo.setForeground(Color.WHITE);
        lblIndicadorDiscretoModo.setVisible(sistemaOpcional != null && sistemaOpcional.isTasaSecundariaActivaGlobal());
        pnlCabDer.add(lblIndicadorDiscretoModo);
        pnlCabDer.add(new ControlEscalaTexto(Color.WHITE, new Color(17, 94, 89)));
        cab.add(pnlCabDer, BorderLayout.EAST);
        raiz.add(cab, BorderLayout.NORTH);

        // Panel izquierdo: catálogo rápido
        JPanel pnlIzq = new JPanel(new BorderLayout(0, 8));
        pnlIzq.setBackground(Color.WHITE);
        pnlIzq.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(203, 213, 225)),
                new EmptyBorder(10, 10, 10, 10)));

        JPanel barraBuscar = new JPanel(new BorderLayout(6, 0));
        barraBuscar.setOpaque(false);
        txtBuscar = new JTextField();
        txtBuscar.setName("txtBuscarVentaDirecta");
        txtBuscar.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        txtBuscar.setPreferredSize(new Dimension(220, 34));
        txtBuscar.setToolTipText("Buscar producto por nombre o categoría (Enter agrega el primero)");
        chkFavoritos = new JCheckBox("Favoritos");
        chkFavoritos.setName("chkFavoritosVentaDirecta");
        chkFavoritos.setOpaque(false);
        chkFavoritos.setFont(new Font("Segoe UI", Font.BOLD, 12));
        JPanel pnlFav = new JPanel(new FlowLayout(FlowLayout.LEFT, 3, 0));
        pnlFav.setOpaque(false);
        pnlFav.add(new JLabel(IconosSistema.estrellaFavorito(13)));
        pnlFav.add(chkFavoritos);
        barraBuscar.add(new JLabel("Buscar:"), BorderLayout.WEST);
        barraBuscar.add(txtBuscar, BorderLayout.CENTER);
        barraBuscar.add(pnlFav, BorderLayout.EAST);
        pnlIzq.add(barraBuscar, BorderLayout.NORTH);

        modeloCatalogo = new DefaultTableModel(new String[]{"Producto", "Precio $", "Precio Bs.", "Cocina"}, 0) {
            @Override public boolean isCellEditable(int row, int col) { return false; }
        };
        tblCatalogo = new JTable(modeloCatalogo);
        tblCatalogo.setName("tblCatalogoVentaDirecta");
        tblCatalogo.setRowHeight(28);
        tblCatalogo.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        tblCatalogo.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        tblCatalogo.getColumnModel().getColumn(0).setPreferredWidth(200);
        tblCatalogo.getColumnModel().getColumn(1).setPreferredWidth(88);
        tblCatalogo.getColumnModel().getColumn(1).setMinWidth(82);
        tblCatalogo.getColumnModel().getColumn(2).setPreferredWidth(108);
        tblCatalogo.getColumnModel().getColumn(2).setMinWidth(100);
        tblCatalogo.getColumnModel().getColumn(3).setPreferredWidth(72);
        tblCatalogo.getColumnModel().getColumn(3).setMinWidth(68);
        aplicarAlineacionNumerica(tblCatalogo, new int[]{1, 2}, new int[]{3});
        final javax.swing.Icon iconoEstrellaVd = IconosSistema.estrellaFavorito(14);
        tblCatalogo.getColumnModel().getColumn(0).setCellRenderer(new javax.swing.table.DefaultTableCellRenderer() {
            @Override public java.awt.Component getTableCellRendererComponent(
                    JTable t, Object v, boolean sel, boolean foc, int r, int c) {
                JLabel lbl = (JLabel) super.getTableCellRendererComponent(t, v, sel, foc, r, c);
                int modeloIdx = r;
                try {
                    modeloIdx = t.convertRowIndexToModel(r);
                } catch (Exception ignored) {}
                boolean fav = modeloIdx >= 0 && modeloIdx < catalogoFiltrado.size()
                        && catalogoFiltrado.get(modeloIdx).isFavorito();
                lbl.setIcon(fav ? iconoEstrellaVd : null);
                lbl.setIconTextGap(5);
                return lbl;
            }
        });
        pnlIzq.add(new JScrollPane(tblCatalogo), BorderLayout.CENTER);

        JPanel pieIzq = new JPanel(new WrapLayout(FlowLayout.RIGHT, 6, 4));
        pieIzq.setOpaque(false);
        btnAgregar = new JButton("+ Agregar producto [Enter]");
        btnAgregar.setName("btnAgregarVentaDirecta");
        btnAgregar.setFont(new Font("Segoe UI", Font.BOLD, 12));
        btnAgregar.setCursor(new Cursor(Cursor.HAND_CURSOR));
        Sistema.botonSolido(btnAgregar, COLOR_HEADER, Color.WHITE);
        AjusteTextoUi.registrarMedidaEstandar(btnAgregar, 195, 34);
        btnAgregar.addActionListener(e -> agregarSeleccionadoAlCarrito());
        pieIzq.add(btnAgregar);
        pnlIzq.add(pieIzq, BorderLayout.SOUTH);

        // Panel derecho: carrito + check Cocina por línea + totales
        JPanel pnlDer = new JPanel(new BorderLayout(0, 8));
        pnlDer.setBackground(Color.WHITE);
        pnlDer.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(203, 213, 225)),
                new EmptyBorder(10, 10, 10, 10)));

        JLabel lblTitCar = new JLabel("Carrito (marca «Cocina» si se prepara):");
        lblTitCar.setFont(new Font("Segoe UI", Font.BOLD, 12));
        lblTitCar.setForeground(new Color(30, 41, 59));
        pnlDer.add(lblTitCar, BorderLayout.NORTH);

        modeloCarrito = new DefaultTableModel(new String[]{"Producto", "Cant.", "P. Unit.", "Subtotal", "Cocina"}, 0) {
            @Override public boolean isCellEditable(int row, int col) { return col == 4; }
            @Override public Class<?> getColumnClass(int col) { return col == 4 ? Boolean.class : Object.class; }
        };
        tblCarrito = new JTable(modeloCarrito);
        tblCarrito.setName("tblCarritoVentaDirecta");
        tblCarrito.setRowHeight(28);
        tblCarrito.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        tblCarrito.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        tblCarrito.getColumnModel().getColumn(0).setPreferredWidth(175);
        tblCarrito.getColumnModel().getColumn(1).setPreferredWidth(56);
        tblCarrito.getColumnModel().getColumn(1).setMinWidth(52);
        tblCarrito.getColumnModel().getColumn(2).setPreferredWidth(86);
        tblCarrito.getColumnModel().getColumn(2).setMinWidth(80);
        tblCarrito.getColumnModel().getColumn(3).setPreferredWidth(94);
        tblCarrito.getColumnModel().getColumn(3).setMinWidth(88);
        tblCarrito.getColumnModel().getColumn(4).setPreferredWidth(72);
        tblCarrito.getColumnModel().getColumn(4).setMinWidth(68);
        aplicarAlineacionNumerica(tblCarrito, new int[]{2, 3}, new int[]{1});
        modeloCarrito.addTableModelListener(e -> {
            if (actualizandoTablaCarrito || e.getColumn() != 4) return;
            int fila = e.getFirstRow();
            if (fila >= 0 && fila < carrito.size()) {
                boolean nuevoCocina = Boolean.TRUE.equals(modeloCarrito.getValueAt(fila, 4));
                LineaVentaDirecta prev = carrito.get(fila);
                if (prev.enviarCocina() != nuevoCocina) {
                    carrito.set(fila, new LineaVentaDirecta(prev.plato(), prev.cantidad(), nuevoCocina));
                    actualizarResumenYTotales();
                }
            }
        });
        pnlDer.add(new JScrollPane(tblCarrito), BorderLayout.CENTER);

        JPanel surDer = new JPanel();
        surDer.setLayout(new BoxLayout(surDer, BoxLayout.Y_AXIS));
        surDer.setOpaque(false);

        JPanel accionesCar = new JPanel(new WrapLayout(FlowLayout.LEFT, 6, 4));
        accionesCar.setOpaque(false);
        btnMas = crearBotonAccion("+1", "btnMasVentaDirecta", 54, () -> ajustarCantidadSeleccionada(1));
        btnMenos = crearBotonAccion("-1", "btnMenosVentaDirecta", 54, () -> ajustarCantidadSeleccionada(-1));
        btnQuitar = crearBotonAccion("Quitar", "btnQuitarVentaDirecta", 76, this::quitarSeleccionado);
        btnNingunoCocina = crearBotonAccion("Ninguno a cocina", "btnNingunoCocinaVD", 136, this::desmarcarTodosCocina);
        accionesCar.add(btnMas);
        accionesCar.add(btnMenos);
        accionesCar.add(btnQuitar);
        accionesCar.add(btnNingunoCocina);
        surDer.add(accionesCar);

        lblResumenCocina = new JLabel("Agrega productos para comenzar.");
        lblResumenCocina.setName("lblResumenCocinaVD");
        lblResumenCocina.setFont(new Font("Segoe UI", Font.BOLD, 12));
        lblResumenCocina.setForeground(new Color(71, 85, 105));
        lblResumenCocina.setBorder(new EmptyBorder(4, 4, 4, 4));
        AjusteTextoUi.marcarTruncadoIntencional(lblResumenCocina);
        JPanel filaResCocina = new JPanel(new BorderLayout());
        filaResCocina.setOpaque(false);
        filaResCocina.add(lblResumenCocina, BorderLayout.CENTER);
        surDer.add(filaResCocina);

        JPanel cajaTotales = new JPanel(new BorderLayout(10, 0));
        cajaTotales.setBackground(new Color(240, 253, 250));
        cajaTotales.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(COLOR_HEADER, 1),
                new EmptyBorder(8, 12, 8, 12)));
        lblTotalUsd = new JLabel("TOTAL: $ 0.00");
        lblTotalUsd.setName("lblTotalUsdVD");
        lblTotalUsd.setFont(new Font("Segoe UI", Font.BOLD, 17));
        lblTotalUsd.setForeground(new Color(15, 23, 42));
        lblTotalBs = new JLabel("Bs. 0.00");
        lblTotalBs.setName("lblTotalBsVD");
        lblTotalBs.setFont(new Font("Segoe UI", Font.BOLD, 17));
        lblTotalBs.setForeground(COLOR_HEADER);
        cajaTotales.add(lblTotalUsd, BorderLayout.WEST);
        cajaTotales.add(lblTotalBs, BorderLayout.EAST);
        surDer.add(cajaTotales);

        pnlDer.add(surDer, BorderLayout.SOUTH);

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, pnlIzq, pnlDer);
        split.setResizeWeight(0.47);
        split.setDividerLocation(460);
        split.setBorder(null);
        raiz.add(split, BorderLayout.CENTER);

        // Pie de ventana
        JPanel pie = new JPanel(new BorderLayout(8, 0));
        pie.setOpaque(false);
        JPanel pnlEstado = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 6, 0));
        pnlEstado.setOpaque(false);
        lblEstado = new JLabel(" ");
        lblEstado.setName("lblEstadoVentaDirecta");
        lblEstado.setFont(new Font("Segoe UI", Font.BOLD, 12));
        lblEstado.setForeground(COLOR_HEADER);
        btnReintentarCatalogo = new JButton("Reintentar");
        btnReintentarCatalogo.setName("btnReintentarCatalogoVD");
        btnReintentarCatalogo.setFont(new Font("Segoe UI", Font.BOLD, 11));
        btnReintentarCatalogo.setCursor(new Cursor(Cursor.HAND_CURSOR));
        btnReintentarCatalogo.setVisible(false);
        AjusteTextoUi.registrarMedidaEstandar(btnReintentarCatalogo, 92, 28);
        btnReintentarCatalogo.addActionListener(e -> cargarCatalogoAsync());
        pnlEstado.add(lblEstado);
        pnlEstado.add(btnReintentarCatalogo);
        pie.add(pnlEstado, BorderLayout.CENTER);

        JPanel btnsPie = new JPanel(new WrapLayout(FlowLayout.RIGHT, 8, 4));
        btnsPie.setOpaque(false);
        btnCerrar = new JButton("Cerrar [Esc]");
        btnCerrar.setName("btnCerrarVentaDirecta");
        btnCerrar.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        btnCerrar.setCursor(new Cursor(Cursor.HAND_CURSOR));
        AjusteTextoUi.registrarMedidaEstandar(btnCerrar, 115, 36);
        btnCerrar.addActionListener(e -> dispose());

        btnFacturar = new JButton("Facturar y Cobrar [F12]");
        btnFacturar.setName("btnFacturarVentaDirecta");
        btnFacturar.setFont(new Font("Segoe UI", Font.BOLD, 13));
        btnFacturar.setCursor(new Cursor(Cursor.HAND_CURSOR));
        btnFacturar.setEnabled(false);
        Sistema.botonSolido(btnFacturar, COLOR_VERDE, Color.WHITE);
        AjusteTextoUi.registrarMedidaEstandar(btnFacturar, 200, 36);
        btnFacturar.addActionListener(e -> facturarYCobrarAsync());

        btnsPie.add(btnCerrar);
        btnsPie.add(btnFacturar);
        pie.add(btnsPie, BorderLayout.EAST);
        raiz.add(pie, BorderLayout.SOUTH);

        setContentPane(raiz);

        // Eventos y atajos
        txtBuscar.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { filtrarCatalogo(); }
            @Override public void removeUpdate(DocumentEvent e) { filtrarCatalogo(); }
            @Override public void changedUpdate(DocumentEvent e) { filtrarCatalogo(); }
        });
        txtBuscar.addActionListener(e -> {
            if (tblCatalogo.getRowCount() > 0) {
                if (tblCatalogo.getSelectedRow() < 0) tblCatalogo.setRowSelectionInterval(0, 0);
                agregarSeleccionadoAlCarrito();
            }
        });
        chkFavoritos.addActionListener(e -> filtrarCatalogo());
        tblCatalogo.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) agregarSeleccionadoAlCarrito();
            }
        });
        tblCatalogo.addKeyListener(new KeyAdapter() {
            @Override public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_ENTER) {
                    e.consume();
                    agregarSeleccionadoAlCarrito();
                }
            }
        });

        getRootPane().registerKeyboardAction(e -> dispose(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        getRootPane().registerKeyboardAction(e -> {
            if (btnFacturar.isEnabled() && !procesando) facturarYCobrarAsync();
        }, KeyStroke.getKeyStroke(KeyEvent.VK_F12, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        getRootPane().registerKeyboardAction(e -> abrirSwitchTasaDesdeVentaDirecta(),
                KeyStroke.getKeyStroke(KeyEvent.VK_F12, java.awt.event.InputEvent.ALT_DOWN_MASK),
                JComponent.WHEN_IN_FOCUSED_WINDOW);

        EscalaTexto.aplicar(this);
        AjusteTextoUi.reajustarBotonesMarcados(this, Set.of());
        pack();
        setLocationRelativeTo(owner);

        cargarCatalogoAsync();
    }

    private JButton crearBotonAccion(String texto, String nombre, int ancho, Runnable accion) {
        JButton b = new JButton(texto);
        b.setName(nombre);
        b.setFont(new Font("Segoe UI", Font.BOLD, 11));
        b.setCursor(new Cursor(Cursor.HAND_CURSOR));
        AjusteTextoUi.registrarMedidaEstandar(b, ancho, 30);
        b.addActionListener(e -> accion.run());
        return b;
    }

    private static BigDecimal resolverIvaGlobal(Sistema s) {
        if (s != null && s.conf != null && s.conf.getIvaPorcentaje() != null) {
            return s.conf.getIvaPorcentaje();
        }
        return BigDecimal.ZERO;
    }

    private void cargarCatalogoAsync() {
        lblEstado.setForeground(COLOR_HEADER);
        lblEstado.setText("Cargando productos…");
        btnReintentarCatalogo.setVisible(false);
        Servicio.ConcurrenciaServicio.ejecutarAsync(
                () -> platosControlador.listarPlatosParaVenta("", LocalDate.now().toString()),
                lista -> {
                    catalogoCompleto = lista != null
                            ? lista.stream().filter(p -> p != null && !p.isOculto()).toList()
                            : List.of();
                    filtrarCatalogo();
                    lblEstado.setText(" ");
                    btnReintentarCatalogo.setVisible(false);
                    txtBuscar.requestFocusInWindow();
                },
                ex -> {
                    lblEstado.setForeground(new Color(185, 28, 28));
                    lblEstado.setText("No se pudo cargar el catálogo. Revisa la conexión e inténtalo de nuevo.");
                    btnReintentarCatalogo.setVisible(true);
                });
    }

    private static void aplicarAlineacionNumerica(JTable tabla, int[] colsDerecha, int[] colsCentro) {
        Font fontNum = new Font(Font.MONOSPACED, Font.PLAIN, 12);
        javax.swing.table.DefaultTableCellRenderer derecha = new javax.swing.table.DefaultTableCellRenderer() {
            @Override public java.awt.Component getTableCellRendererComponent(
                    JTable t, Object v, boolean sel, boolean foc, int r, int c) {
                java.awt.Component comp = super.getTableCellRendererComponent(t, v, sel, foc, r, c);
                comp.setFont(fontNum);
                setHorizontalAlignment(javax.swing.SwingConstants.RIGHT);
                return comp;
            }
        };
        javax.swing.table.DefaultTableCellRenderer centro = new javax.swing.table.DefaultTableCellRenderer();
        centro.setHorizontalAlignment(javax.swing.SwingConstants.CENTER);
        for (int col : colsDerecha) {
            tabla.getColumnModel().getColumn(col).setCellRenderer(derecha);
        }
        for (int col : colsCentro) {
            tabla.getColumnModel().getColumn(col).setCellRenderer(centro);
        }
    }

    private void abrirSwitchTasaDesdeVentaDirecta() {
        if (sistemaOpcional == null) return;
        sistemaOpcional.abrirCrudTasaSecundaria(this);
        actualizarTasaYModo(
                sistemaOpcional.getTasaActual(),
                sistemaOpcional.isTasaSecundariaActivaGlobal());
    }

    void actualizarTasaYModo(BigDecimal nuevaTasa, boolean tasaSecundariaActiva) {
        if (nuevaTasa != null && nuevaTasa.signum() > 0) {
            this.tasaActiva = nuevaTasa.setScale(4, RoundingMode.HALF_UP);
        }
        lblIndicadorDiscretoModo.setVisible(tasaSecundariaActiva);
        String seleccionPrevia = tblCatalogo.getSelectedRow() >= 0 && tblCatalogo.getSelectedRow() < catalogoFiltrado.size()
                ? catalogoFiltrado.get(tblCatalogo.getSelectedRow()).getNombre()
                : null;
        filtrarCatalogo();
        if (seleccionPrevia != null) {
            for (int i = 0; i < catalogoFiltrado.size(); i++) {
                if (seleccionPrevia.equals(catalogoFiltrado.get(i).getNombre())) {
                    tblCatalogo.setRowSelectionInterval(i, i);
                    break;
                }
            }
        }
        refrescarTablaCarrito(tblCarrito.getSelectedRow());
    }

    private void filtrarCatalogo() {
        String filtro = txtBuscar.getText() == null ? "" : txtBuscar.getText().trim().toLowerCase(Locale.ROOT);
        boolean soloFav = chkFavoritos.isSelected();
        catalogoFiltrado = new ArrayList<>();
        modeloCatalogo.setRowCount(0);
        for (Platos p : catalogoCompleto) {
            if (soloFav && !p.isFavorito()) continue;
            if (!filtro.isEmpty()) {
                String nom = p.getNombre() != null ? p.getNombre().toLowerCase(Locale.ROOT) : "";
                String cat = p.getCategoriaNombre() != null ? p.getCategoriaNombre().toLowerCase(Locale.ROOT) : "";
                if (!nom.contains(filtro) && !cat.contains(filtro)) continue;
            }
            catalogoFiltrado.add(p);
            BigDecimal usd = precioUsdDe(p);
            BigDecimal bs = precioBsDe(p);
            String cocinaTxt = p.enviarCocinaEfectivo() ? "Sí" : "No";
            modeloCatalogo.addRow(new Object[]{
                    p.getNombre(),
                    String.format(Locale.US, "$%.2f", usd),
                    String.format(Locale.US, "Bs. %.2f", bs),
                    cocinaTxt
            });
        }
        if (tblCatalogo.getRowCount() > 0) {
            tblCatalogo.setRowSelectionInterval(0, 0);
        }
    }

    public void agregarPlatoAlCarrito(Platos plato, int cantidad) {
        if (plato == null || cantidad <= 0) return;
        boolean cocinaDefecto = plato.enviarCocinaEfectivo();
        for (int i = 0; i < carrito.size(); i++) {
            LineaVentaDirecta ln = carrito.get(i);
            if (ln.plato().getId() == plato.getId() && ln.enviarCocina() == cocinaDefecto) {
                carrito.set(i, new LineaVentaDirecta(plato, ln.cantidad() + cantidad, ln.enviarCocina()));
                refrescarTablaCarrito(i);
                return;
            }
        }
        carrito.add(new LineaVentaDirecta(plato, cantidad, cocinaDefecto));
        refrescarTablaCarrito(carrito.size() - 1);
    }

    private void agregarSeleccionadoAlCarrito() {
        int fila = tblCatalogo.getSelectedRow();
        if (fila < 0 || fila >= catalogoFiltrado.size()) return;
        agregarPlatoAlCarrito(catalogoFiltrado.get(fila), 1);
    }

    private void ajustarCantidadSeleccionada(int delta) {
        int fila = tblCarrito.getSelectedRow();
        if (fila < 0 || fila >= carrito.size()) return;
        LineaVentaDirecta ln = carrito.get(fila);
        int nuevaCant = ln.cantidad() + delta;
        if (nuevaCant <= 0) {
            carrito.remove(fila);
            refrescarTablaCarrito(Math.min(fila, carrito.size() - 1));
        } else {
            carrito.set(fila, new LineaVentaDirecta(ln.plato(), nuevaCant, ln.enviarCocina()));
            refrescarTablaCarrito(fila);
        }
    }

    private void quitarSeleccionado() {
        int fila = tblCarrito.getSelectedRow();
        if (fila < 0 || fila >= carrito.size()) return;
        carrito.remove(fila);
        refrescarTablaCarrito(Math.min(fila, carrito.size() - 1));
    }

    private void desmarcarTodosCocina() {
        for (int i = 0; i < carrito.size(); i++) {
            LineaVentaDirecta ln = carrito.get(i);
            carrito.set(i, new LineaVentaDirecta(ln.plato(), ln.cantidad(), false));
        }
        refrescarTablaCarrito(tblCarrito.getSelectedRow());
    }

    private void refrescarTablaCarrito(int filaSeleccionar) {
        actualizandoTablaCarrito = true;
        try {
            modeloCarrito.setRowCount(0);
            for (LineaVentaDirecta ln : carrito) {
                BigDecimal unitUsd = precioUsdDe(ln.plato());
                BigDecimal subUsd = unitUsd.multiply(BigDecimal.valueOf(ln.cantidad())).setScale(2, RoundingMode.HALF_UP);
                modeloCarrito.addRow(new Object[]{
                        ln.plato().getNombre(),
                        ln.cantidad(),
                        String.format(Locale.US, "$%.2f", unitUsd),
                        String.format(Locale.US, "$%.2f", subUsd),
                        ln.enviarCocina()
                });
            }
            if (filaSeleccionar >= 0 && filaSeleccionar < tblCarrito.getRowCount()) {
                tblCarrito.setRowSelectionInterval(filaSeleccionar, filaSeleccionar);
            }
        } finally {
            actualizandoTablaCarrito = false;
        }
        actualizarResumenYTotales();
    }

    private void actualizarResumenYTotales() {
        List<DetallePedido> detalles = construirDetalles();
        if (detalles.isEmpty()) {
            lblTotalUsd.setText("TOTAL: $ 0.00");
            lblTotalBs.setText("Bs. 0.00");
            lblResumenCocina.setForeground(new Color(71, 85, 105));
            lblResumenCocina.setText("Agrega productos para comenzar la venta directa.");
            lblResumenCocina.setToolTipText(null);
            btnFacturar.setEnabled(false);
            return;
        }
        CalculoMonetarioPedido.CalculoPedido calc = CalculoMonetarioPedido.calcularPedido(detalles, tasaActiva);
        lblTotalUsd.setText(String.format(Locale.US, "TOTAL: $ %.2f", calc.totalUsd()));
        lblTotalBs.setText(String.format(Locale.US, "Bs. %.2f", calc.totalVes()));

        int udsCocina = 0;
        int udsDirecto = 0;
        List<String> nombresCocina = new ArrayList<>();
        for (LineaVentaDirecta ln : carrito) {
            if (ln.enviarCocina()) {
                udsCocina += ln.cantidad();
                nombresCocina.add(ln.cantidad() + "× " + ln.plato().getNombre());
            } else {
                udsDirecto += ln.cantidad();
            }
        }
        if (udsCocina == 0) {
            String txt = "✓ Entrega directa (" + udsDirecto + " uds.) — NO se enviará comanda a cocina";
            aplicarResumenCocina(txt, COLOR_VERDE);
        } else {
            String listaCompleta = String.join(", ", nombresCocina);
            String sufijo = udsDirecto > 0 ? (" · Sin cocina: " + udsDirecto) : "";
            String listaCorta = listaCompleta.length() > 48
                    ? listaCompleta.substring(0, 45) + "…"
                    : listaCompleta;
            String txt = "🍳 Irá a cocina (" + udsCocina + "): " + listaCorta + sufijo;
            aplicarResumenCocina(txt, COLOR_AMBAR);
            lblResumenCocina.setToolTipText("Irá a cocina (" + udsCocina + "): " + listaCompleta + sufijo);
        }
        btnFacturar.setEnabled(!procesando);
    }

    private void aplicarResumenCocina(String txt, Color color) {
        lblResumenCocina.setForeground(color);
        int anchoCont = lblResumenCocina.getParent() != null && lblResumenCocina.getParent().getWidth() > 0
                ? lblResumenCocina.getParent().getWidth() - 16
                : 460;
        int anchoCss = Math.max(190, Math.round(anchoCont * 0.68f));
        String html = "<html><body style='width:" + anchoCss + "px'>"
                + txt.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                + "</body></html>";
        lblResumenCocina.setText(html);
        lblResumenCocina.setToolTipText(txt);
    }

    List<DetallePedido> construirDetalles() {
        List<DetallePedido> detalles = new ArrayList<>();
        for (LineaVentaDirecta ln : carrito) {
            Platos p = ln.plato();
            DetallePedido d = new DetallePedido();
            d.setIdPlato(p.getId());
            d.setNombre(p.getNombre());
            d.setCantidad(ln.cantidad());
            String moneda = (p.getMonedaBase() != null && !p.getMonedaBase().isBlank())
                    ? p.getMonedaBase().trim().toUpperCase(Locale.ROOT) : "USD";
            d.setMonedaBase(moneda);
            BigDecimal precioBase = "VES".equals(moneda) && p.getPrecioVes() != null
                    ? p.getPrecioVes()
                    : (p.getPrecioUsd() != null ? p.getPrecioUsd() : p.getPrecioDecimal());
            if (precioBase == null) precioBase = BigDecimal.ZERO;
            d.setPrecioDecimal(precioBase.setScale(2, RoundingMode.HALF_UP));
            d.setAplicaIva(p.isAplicaIva());
            d.setPrecioIncluyeIva(Boolean.TRUE.equals(p.getPrecioIncluyeIva()));
            d.setIvaPorcentaje(p.isAplicaIva() ? ivaGlobal : BigDecimal.ZERO);
            d.setEnviarCocina(ln.enviarCocina());
            d.setComentario("");
            detalles.add(d);
        }
        return detalles;
    }

    void facturarYCobrarAsync() {
        if (procesando || carrito.isEmpty()) return;
        List<DetallePedido> detalles = construirDetalles();
        boolean hayParaCocina = detalles.stream().anyMatch(DetallePedido::isEnviarCocina);
        boolean emitirComanda = hayParaCocina && emitirComandaSistema;

        CalculoMonetarioPedido.CalculoPedido calc = CalculoMonetarioPedido.calcularPedido(detalles, tasaActiva);
        Pedidos pedido = new Pedidos();
        pedido.setTipoPedido("RAPIDO");
        pedido.setId_sala(0);
        pedido.setNum_mesa(0);
        pedido.setSala("Pedido rápido");
        pedido.setUsuario(nombreUsuario);
        pedido.setTasaCambio(tasaActiva);
        pedido.setSubtotal(calc.subtotalUsd());
        pedido.setSubtotalBs(calc.subtotalVes());
        pedido.setIvaPorcentaje(ivaGlobal);
        pedido.setIvaMonto(calc.ivaUsd());
        pedido.setIvaBs(calc.ivaVes());
        pedido.setTotalDecimal(calc.totalUsd());
        pedido.setTotalBs(calc.totalVes());

        procesando = true;
        btnFacturar.setEnabled(false);
        lblEstado.setForeground(COLOR_HEADER);
        lblEstado.setText(emitirComanda ? "Registrando venta y enviando cocina..." : "Registrando venta directa...");

        new SwingWorker<ResultadoRegistroVentaDirecta, Void>() {
            @Override protected ResultadoRegistroVentaDirecta doInBackground() {
                ResultadoPedidoComanda res = pedidosControlador.registrarPedidoCompletoConMarcha(pedido, detalles, emitirComanda);
                if (res == null || !res.guardado() || res.idPedido() <= 0) {
                    throw new IllegalStateException("No se pudo registrar la venta directa.");
                }
                pedido.setId(res.idPedido());
                if (emitirComanda && res.marcha() != null && !res.marcha().movimientos().isEmpty()) {
                    Servicio.ServicioComandaCocina.imprimirAsync(res.marcha(), "PEDIDO RÁPIDO", 0, nombreUsuario);
                }
                return new ResultadoRegistroVentaDirecta(res.idPedido(), pedido, detalles, emitirComanda, res);
            }

            @Override protected void done() {
                procesando = false;
                try {
                    ResultadoRegistroVentaDirecta reg = get();
                    RefrescoVistas.notificar(RefrescoVistas.STOCK);
                    RefrescoVistas.notificar(RefrescoVistas.PLATOS);
                    RefrescoVistas.notificar(RefrescoVistas.PEDIDOS);
                    RefrescoVistas.notificar(RefrescoVistas.HISTORIAL);
                    RefrescoVistas.notificar(RefrescoVistas.DASHBOARD);

                    if (alRegistrarParaCobro != null) {
                        alRegistrarParaCobro.accept(reg);
                        limpiarTrasVenta("Venta #" + reg.idPedido() + " registrada.");
                        return;
                    }
                    abrirCobroInmediato(reg);
                } catch (Exception ex) {
                    Throwable c = ex.getCause() != null ? ex.getCause() : ex;
                    lblEstado.setForeground(new Color(185, 28, 28));
                    lblEstado.setText("Error: " + c.getMessage());
                    btnFacturar.setEnabled(!carrito.isEmpty());
                }
            }
        }.execute();
    }

    private void abrirCobroInmediato(ResultadoRegistroVentaDirecta reg) {
        if (sistemaOpcional == null) {
            limpiarTrasVenta("Venta #" + reg.idPedido() + " registrada.");
            return;
        }
        if (!politicaAcceso.permite(PoliticaAcceso.Accion.COBRAR_PEDIDOS)) {
            limpiarTrasVenta("Pedido rápido #" + reg.idPedido() + " enviado a caja.");
            return;
        }
        limpiarTrasVenta("Abriendo cobro para venta directa #" + reg.idPedido() + "...");
        dispose();
        sistemaOpcional.abrirModalCobroPedido(
                reg.idPedido(),
                Sistema.DestinoTrasCobro.PERMANECER,
                () -> sistemaOpcional.mostrarAvisoEnBanda("Venta directa #" + reg.idPedido() + " facturada (ticket corto)."));
    }

    private void limpiarTrasVenta(String mensaje) {
        carrito.clear();
        refrescarTablaCarrito(-1);
        lblEstado.setForeground(COLOR_VERDE);
        lblEstado.setText(mensaje);
        txtBuscar.setText("");
        txtBuscar.requestFocusInWindow();
    }

    private BigDecimal precioUsdDe(Platos p) {
        if ("VES".equalsIgnoreCase(p.getMonedaBase()) && p.getPrecioVes() != null && tasaActiva.signum() > 0) {
            return p.getPrecioVes().divide(tasaActiva, 2, RoundingMode.HALF_UP);
        }
        BigDecimal usd = p.getPrecioUsd() != null ? p.getPrecioUsd() : p.getPrecioDecimal();
        return usd != null ? usd.setScale(2, RoundingMode.HALF_UP) : BigDecimal.ZERO.setScale(2);
    }

    private BigDecimal precioBsDe(Platos p) {
        if ("VES".equalsIgnoreCase(p.getMonedaBase()) && p.getPrecioVes() != null) {
            return p.getPrecioVes().setScale(2, RoundingMode.HALF_UP);
        }
        return precioUsdDe(p).multiply(tasaActiva).setScale(2, RoundingMode.HALF_UP);
    }

    public List<LineaVentaDirecta> getCarrito() {
        return List.copyOf(carrito);
    }
}
