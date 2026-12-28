package Vista;

import Controlador.CategoriaControlador;
import Controlador.PlatosControlador;
import Modelo.Categoria;
import Modelo.Conexion;
import Modelo.Config;
import Modelo.PreferenciasTablaDao;
import Modelo.Platos;
import Servicio.GeneradorPdfReportesOperativos;
import Servicio.ServicioImpresionTicket;
import com.restaurante.shared.dto.ItemInventarioDto;
import com.restaurante.shared.dto.MovimientoInventarioDto;
import com.restaurante.shared.dto.SolicitudMovimientoInventarioDto;
import com.restaurante.swing.cliente.AdaptadorOperacionHttp;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSeparator;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.RowFilter;
import javax.swing.SwingConstants;
import javax.swing.SwingWorker;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableRowSorter;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Frame;
import java.awt.GridLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutionException;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Pattern;

/**
 * Diálogo modal para consultar existencias, alertas de mínimo/negativo, entradas,
 * ajustes/mermas e historial de movimientos de productos inventariables.
 */
public class DialogoInventario extends JDialog {

    private static final Logger LOGGER = Logger.getLogger(DialogoInventario.class.getName());

    private static final Color COLOR_FONDO = new Color(248, 250, 252);
    private static final Color COLOR_PRIMARIO = new Color(30, 41, 59);
    private static final Color COLOR_VERDE = IconosSistema.VERDE_PRIMARIO;
    private static final Color COLOR_AMBAR = IconosSistema.AMBAR_ALERTA;
    private static final Color COLOR_ROJO = IconosSistema.ROJO_PELIGRO;
    private static final Color FONDO_VERDE = new Color(240, 253, 244);
    private static final Color FONDO_AMBAR = new Color(254, 243, 199);
    private static final Color FONDO_ROJO = new Color(254, 226, 226);

    private final AdaptadorOperacionHttp adaptadorOperacionHttp;
    private final String usuarioActual;
    private final boolean puedeGestionar;
    private final Runnable onInventarioActualizado;
    private final PlatosControlador platosControlador;
    private final CategoriaControlador categoriaControlador;
    private final Supplier<BigDecimal> tasaCambioSupplier;

    private JTextField txtBuscar;
    private JCheckBox chkSoloAlertas;
    private JButton btnEntrada;
    private JButton btnAjuste;
    private JButton btnNuevoProducto;
    private JButton btnHabilitarCatalogo;
    private JButton btnSugerirDefecto;
    private JButton btnActualizar;
    private JButton btnExportarPdf;
    private JButton btnVerMovProducto;
    private JLabel lblResumen;
    private JLabel lblEstadoCarga;
    private JTabbedPane tabs;

    private JTable tablaExistencias;
    private DefaultTableModel modeloExistencias;
    private TableRowSorter<DefaultTableModel> sorterExistencias;

    private JTable tablaMovimientos;
    private DefaultTableModel modeloMovimientos;
    private JComboBox<FiltroProducto> cbProductoMovimientos;
    private boolean actualizandoFiltroMovimientos;

    private List<ItemInventarioDto> inventarioActual = List.of();

    private record FiltroProducto(Integer idPlato, String nombre) {
        @Override
        public String toString() {
            return nombre;
        }
    }

    public DialogoInventario(
            Frame owner,
            AdaptadorOperacionHttp adaptadorOperacionHttp,
            String usuarioActual,
            boolean puedeGestionar,
            Runnable onInventarioActualizado) {
        this(owner, adaptadorOperacionHttp, usuarioActual, puedeGestionar, onInventarioActualizado, null, null, null);
    }

    public DialogoInventario(
            Frame owner,
            AdaptadorOperacionHttp adaptadorOperacionHttp,
            String usuarioActual,
            boolean puedeGestionar,
            Runnable onInventarioActualizado,
            PlatosControlador platosControlador,
            CategoriaControlador categoriaControlador,
            Supplier<BigDecimal> tasaCambioSupplier) {
        this(owner, adaptadorOperacionHttp, usuarioActual, puedeGestionar, onInventarioActualizado,
                platosControlador, categoriaControlador, tasaCambioSupplier, 0, null);
    }

    public DialogoInventario(
            Frame owner,
            AdaptadorOperacionHttp adaptadorOperacionHttp,
            String usuarioActual,
            boolean puedeGestionar,
            Runnable onInventarioActualizado,
            PlatosControlador platosControlador,
            CategoriaControlador categoriaControlador,
            Supplier<BigDecimal> tasaCambioSupplier,
            int usuarioIdPref,
            PreferenciasTablaDao daoPref) {
        super(owner, "Inventario de Productos", true);
        this.adaptadorOperacionHttp = adaptadorOperacionHttp;
        this.usuarioActual = (usuarioActual == null || usuarioActual.isBlank()) ? "admin" : usuarioActual.trim();
        this.puedeGestionar = puedeGestionar;
        this.onInventarioActualizado = onInventarioActualizado;
        this.platosControlador = platosControlador;
        this.categoriaControlador = categoriaControlador;
        this.tasaCambioSupplier = tasaCambioSupplier;
        construirUi();
        GestorAnchosTabla.registrarSiSePuede(tablaExistencias, "inventario_existencias", usuarioIdPref, daoPref);
        GestorAnchosTabla.registrarSiSePuede(tablaMovimientos, "inventario_movimientos", usuarioIdPref, daoPref);
        EscalaTexto.vincularVentana(this, 920, 560, 800, 480);
        setLocationRelativeTo(owner);
        cargarDatosAsync(null);
    }

    private void construirUi() {
        JPanel root = new JPanel(new BorderLayout(0, 10));
        root.setBackground(COLOR_FONDO);
        root.setBorder(new EmptyBorder(12, 14, 12, 14));
        setContentPane(root);

        // Encabezado
        JPanel header = new JPanel(new BorderLayout(10, 4));
        header.setBackground(COLOR_PRIMARIO);
        header.setBorder(new EmptyBorder(12, 16, 12, 16));
        JLabel lblTitulo = new JLabel("Inventario de Productos");
        lblTitulo.setFont(new Font("Segoe UI", Font.BOLD, 18));
        lblTitulo.setForeground(Color.WHITE);
        JLabel lblSubtitulo = new JLabel(
                "Control de existencias por unidades (bebidas, cigarros y similares). Los platos de cocina no descuentan stock.");
        lblSubtitulo.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        lblSubtitulo.setForeground(new Color(203, 213, 225));
        AjusteTextoUi.marcarTruncadoIntencional(lblSubtitulo);
        JPanel textosHeader = new JPanel();
        textosHeader.setLayout(new BoxLayout(textosHeader, BoxLayout.Y_AXIS));
        textosHeader.setOpaque(false);
        textosHeader.add(lblTitulo);
        textosHeader.add(Box.createVerticalStrut(3));
        textosHeader.add(lblSubtitulo);
        header.add(textosHeader, BorderLayout.CENTER);
        header.add(new ControlEscalaTexto(Color.WHITE, new Color(41, 60, 86)), BorderLayout.EAST);

        lblResumen = new JLabel("Cargando...");
        lblResumen.setFont(new Font("Segoe UI", Font.BOLD, 12));
        lblResumen.setForeground(new Color(226, 232, 240));
        lblResumen.setHorizontalAlignment(SwingConstants.RIGHT);
        header.add(lblResumen, BorderLayout.SOUTH);
        root.add(header, BorderLayout.NORTH);

        // Panel central con pestañas
        tabs = new JTabbedPane();
        tabs.setFont(new Font("Segoe UI", Font.BOLD, 12));
        tabs.addTab("Existencias", IconosSistema.icono(IconosSistema.Tipo.INVENTARIO, 16, IconosSistema.TEAL_MARCA),
                crearPanelExistencias());
        tabs.addTab("Movimientos", IconosSistema.icono(IconosSistema.Tipo.LISTA, 16, IconosSistema.AZUL_PRIMARIO),
                crearPanelMovimientos());
        root.add(tabs, BorderLayout.CENTER);

        // Barra inferior de estado
        JPanel footer = new JPanel(new BorderLayout(8, 0));
        footer.setOpaque(false);
        lblEstadoCarga = new JLabel(" ");
        lblEstadoCarga.setFont(new Font("Segoe UI", Font.ITALIC, 11));
        lblEstadoCarga.setForeground(new Color(71, 85, 105));
        JLabel lblLeyenda = new JLabel("Verde: Disponible   |   Ámbar: Bajo mínimo / Agotado   |   Rojo: Stock negativo (venta permitida)");
        lblLeyenda.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        lblLeyenda.setForeground(new Color(71, 85, 105));
        JButton btnCerrar = crearBoton("Cerrar", new Color(71, 85, 105));
        IconosSistema.aplicar(btnCerrar, IconosSistema.Tipo.CERRAR, 16, Color.WHITE);
        btnCerrar.addActionListener(e -> dispose());
        footer.add(lblLeyenda, BorderLayout.WEST);
        footer.add(lblEstadoCarga, BorderLayout.CENTER);
        footer.add(btnCerrar, BorderLayout.EAST);
        root.add(footer, BorderLayout.SOUTH);
    }

    private JPanel crearPanelExistencias() {
        JPanel panel = new JPanel(new BorderLayout(0, 8));
        panel.setBackground(COLOR_FONDO);
        panel.setBorder(new EmptyBorder(8, 6, 6, 6));

        JPanel toolbar = new JPanel(new BorderLayout(8, 0));
        toolbar.setOpaque(false);

        JPanel filtros = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        filtros.setOpaque(false);
        filtros.add(new JLabel("Buscar:"));
        txtBuscar = new JTextField(14);
        txtBuscar.setToolTipText("Filtrar por producto o categoría");
        txtBuscar.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                aplicarFiltroExistencias();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                aplicarFiltroExistencias();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                aplicarFiltroExistencias();
            }
        });
        filtros.add(txtBuscar);

        chkSoloAlertas = new JCheckBox("Solo alertas");
        chkSoloAlertas.setToolTipText("Mostrar solo productos bajo mínimo o con stock negativo");
        chkSoloAlertas.setOpaque(false);
        chkSoloAlertas.addActionListener(e -> aplicarFiltroExistencias());
        filtros.add(chkSoloAlertas);
        toolbar.add(filtros, BorderLayout.WEST);

        JPanel acciones = new JPanel(new WrapLayout(FlowLayout.LEFT, 8, 2));
        acciones.setOpaque(false);
        btnEntrada = crearBoton("+ Entrada", COLOR_VERDE);
        IconosSistema.aplicar(btnEntrada, IconosSistema.Tipo.ENTRADA, 16, Color.WHITE);
        btnEntrada.setEnabled(puedeGestionar);
        btnEntrada.setToolTipText("Registrar ingreso de unidades compradas o repuestas");
        btnEntrada.addActionListener(e -> abrirDialogoMovimiento("ENTRADA"));

        btnAjuste = crearBoton("Ajuste / Merma", COLOR_AMBAR);
        IconosSistema.aplicar(btnAjuste, IconosSistema.Tipo.AJUSTE, 16, Color.WHITE);
        btnAjuste.setEnabled(puedeGestionar);
        btnAjuste.setToolTipText("Ajustar stock manualmente (merma, rotura o conteo físico)");
        btnAjuste.addActionListener(e -> abrirDialogoMovimiento("AJUSTE"));

        btnVerMovProducto = crearBoton("Ver Movimientos", IconosSistema.AZUL_PRIMARIO);
        IconosSistema.aplicar(btnVerMovProducto, IconosSistema.Tipo.LISTA, 16, Color.WHITE);
        btnVerMovProducto.addActionListener(e -> {
            ItemInventarioDto sel = obtenerProductoSeleccionado();
            if (sel != null) {
                seleccionarFiltroProductoMovimientos(sel.idPlato());
                tabs.setSelectedIndex(1);
                cargarMovimientosAsync(sel.idPlato());
            } else {
                tabs.setSelectedIndex(1);
                cargarMovimientosAsync(null);
            }
        });

        btnActualizar = crearBoton("Actualizar", COLOR_PRIMARIO);
        IconosSistema.aplicar(btnActualizar, IconosSistema.Tipo.REFRESCAR, 16, Color.WHITE);
        btnActualizar.addActionListener(e -> cargarDatosAsync(obtenerIdFiltroMovimientos()));

        btnExportarPdf = crearBoton("Exportar PDF", COLOR_ROJO);
        IconosSistema.aplicar(btnExportarPdf, IconosSistema.Tipo.PDF, 16, Color.WHITE);
        btnExportarPdf.setToolTipText("Generar y abrir reporte PDF del inventario actual");
        btnExportarPdf.addActionListener(e -> exportarInventarioPdfAsync());

        JButton btnVentasPeriodo = crearBoton("Ventas por Período", new Color(15, 118, 110));
        IconosSistema.aplicar(btnVentasPeriodo, IconosSistema.Tipo.LISTA, 16, Color.WHITE);
        btnVentasPeriodo.setToolTipText("Ver ventas consolidadas por producto (Hoy, Esta semana, Este mes, Este año)");
        btnVentasPeriodo.addActionListener(e -> {
            java.awt.Frame owner = getOwner() instanceof java.awt.Frame f ? f : null;
            DialogoVentasPorProducto dlg = new DialogoVentasPorProducto(owner, adaptadorOperacionHttp, usuarioActual);
            dlg.setVisible(true);
        });

        acciones.add(btnEntrada);
        acciones.add(btnAjuste);
        acciones.add(btnVerMovProducto);
        acciones.add(btnActualizar);
        acciones.add(btnExportarPdf);
        acciones.add(btnVentasPeriodo);

        JPanel barraAlta = new JPanel(new WrapLayout(FlowLayout.LEFT, 8, 2));
        barraAlta.setOpaque(false);
        boolean soportaCatalogo = puedeGestionar && platosControlador != null;
        btnNuevoProducto = crearBoton("+ Nuevo producto", new Color(15, 118, 110));
        IconosSistema.aplicar(btnNuevoProducto, IconosSistema.Tipo.MAS, 15, Color.WHITE);
        btnNuevoProducto.setEnabled(soportaCatalogo);
        btnNuevoProducto.setToolTipText("Crear un producto inventariable nuevo directamente desde Inventario");
        btnNuevoProducto.addActionListener(e -> abrirDialogoNuevoProducto());

        btnHabilitarCatalogo = crearBoton("Habilitar del catálogo", new Color(79, 70, 229));
        IconosSistema.aplicar(btnHabilitarCatalogo, IconosSistema.Tipo.PLATO, 15, Color.WHITE);
        btnHabilitarCatalogo.setEnabled(soportaCatalogo);
        btnHabilitarCatalogo.setToolTipText("Activar control de stock a platos existentes del catálogo");
        btnHabilitarCatalogo.addActionListener(e -> abrirDialogoHabilitarCatalogo(false));

        btnSugerirDefecto = crearBoton("Sugerir por defecto", new Color(71, 85, 105));
        IconosSistema.aplicar(btnSugerirDefecto, IconosSistema.Tipo.LISTA, 15, Color.WHITE);
        btnSugerirDefecto.setEnabled(soportaCatalogo);
        btnSugerirDefecto.setToolTipText("Sugerir bebidas/empacados del catálogo (o crear paquete base si el catálogo está vacío)");
        btnSugerirDefecto.addActionListener(e -> abrirDialogoHabilitarCatalogo(true));

        if (soportaCatalogo) {
            barraAlta.add(btnNuevoProducto);
            barraAlta.add(btnHabilitarCatalogo);
            barraAlta.add(btnSugerirDefecto);
        }

        JPanel cabeceraExistencias = new JPanel();
        cabeceraExistencias.setLayout(new BoxLayout(cabeceraExistencias, BoxLayout.Y_AXIS));
        cabeceraExistencias.setOpaque(false);
        cabeceraExistencias.add(toolbar);
        cabeceraExistencias.add(acciones);
        if (soportaCatalogo) {
            cabeceraExistencias.add(barraAlta);
        }
        panel.add(cabeceraExistencias, BorderLayout.NORTH);

        modeloExistencias = new DefaultTableModel(
                new Object[]{"ID", "Producto", "Categoría", "Entradas", "Vendido", "Stock Actual", "Stock Mínimo", "Estado", "FlagAlerta"}, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }

            @Override
            public Class<?> getColumnClass(int columnIndex) {
                return switch (columnIndex) {
                    case 0, 3, 4, 5, 6 -> Integer.class;
                    case 8 -> Boolean.class;
                    default -> String.class;
                };
            }
        };

        tablaExistencias = new JTable(modeloExistencias);
        tablaExistencias.setRowHeight(28);
        tablaExistencias.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        tablaExistencias.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        tablaExistencias.getTableHeader().setFont(new Font("Segoe UI", Font.BOLD, 12));
        tablaExistencias.getTableHeader().setReorderingAllowed(false);

        // Ocultar columnas técnicas (ID y FlagAlerta)
        ocultarColumna(tablaExistencias, 8);
        ocultarColumna(tablaExistencias, 0);

        sorterExistencias = new TableRowSorter<>(modeloExistencias);
        tablaExistencias.setRowSorter(sorterExistencias);

        DefaultTableCellRenderer rendererEstado = new RendererFilaInventario();
        for (int i = 0; i < tablaExistencias.getColumnModel().getColumnCount(); i++) {
            tablaExistencias.getColumnModel().getColumn(i).setCellRenderer(rendererEstado);
        }
        tablaExistencias.getColumnModel().getColumn(1).setPreferredWidth(230);
        tablaExistencias.getColumnModel().getColumn(2).setPreferredWidth(135);
        tablaExistencias.getColumnModel().getColumn(3).setPreferredWidth(80);
        tablaExistencias.getColumnModel().getColumn(4).setPreferredWidth(75);
        tablaExistencias.getColumnModel().getColumn(5).setPreferredWidth(92);
        tablaExistencias.getColumnModel().getColumn(6).setPreferredWidth(96);
        tablaExistencias.getColumnModel().getColumn(7).setPreferredWidth(145);
        tablaExistencias.getTableHeader().setToolTipText(
                "Entradas = stock inicial + movimientos ENTRADA (diferencias frente a Stock Actual corresponden a mermas/ajustes o comandas pendientes).");

        tablaExistencias.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && puedeGestionar && tablaExistencias.getSelectedRow() >= 0) {
                    abrirDialogoMovimiento("ENTRADA");
                }
            }
        });

        panel.add(new JScrollPane(tablaExistencias), BorderLayout.CENTER);
        return panel;
    }

    private JPanel crearPanelMovimientos() {
        JPanel panel = new JPanel(new BorderLayout(0, 8));
        panel.setBackground(COLOR_FONDO);
        panel.setBorder(new EmptyBorder(8, 6, 6, 6));

        JPanel toolbar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        toolbar.setOpaque(false);
        toolbar.add(new JLabel("Filtrar producto:"));
        cbProductoMovimientos = new JComboBox<>();
        cbProductoMovimientos.addItem(new FiltroProducto(null, "Todos los productos"));
        cbProductoMovimientos.setPreferredSize(new Dimension(260, 28));
        cbProductoMovimientos.addActionListener(e -> {
            if (!actualizandoFiltroMovimientos) {
                cargarMovimientosAsync(obtenerIdFiltroMovimientos());
            }
        });
        toolbar.add(cbProductoMovimientos);

        JButton btnRefrescarMov = crearBoton("Actualizar Historial", COLOR_PRIMARIO);
        btnRefrescarMov.addActionListener(e -> cargarMovimientosAsync(obtenerIdFiltroMovimientos()));
        toolbar.add(btnRefrescarMov);
        panel.add(toolbar, BorderLayout.NORTH);

        modeloMovimientos = new DefaultTableModel(
                new Object[]{"#", "Fecha/Hora", "Producto", "Tipo", "Delta", "Anterior", "Nuevo", "Pedido", "Motivo", "Usuario"}, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
        tablaMovimientos = new JTable(modeloMovimientos);
        tablaMovimientos.setRowHeight(25);
        tablaMovimientos.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        tablaMovimientos.getTableHeader().setFont(new Font("Segoe UI", Font.BOLD, 12));
        tablaMovimientos.getTableHeader().setReorderingAllowed(false);

        DefaultTableCellRenderer centrado = new DefaultTableCellRenderer();
        centrado.setHorizontalAlignment(SwingConstants.CENTER);
        tablaMovimientos.getColumnModel().getColumn(0).setPreferredWidth(45);
        tablaMovimientos.getColumnModel().getColumn(1).setPreferredWidth(135);
        tablaMovimientos.getColumnModel().getColumn(2).setPreferredWidth(180);
        tablaMovimientos.getColumnModel().getColumn(3).setPreferredWidth(130);
        tablaMovimientos.getColumnModel().getColumn(4).setPreferredWidth(60);
        tablaMovimientos.getColumnModel().getColumn(5).setPreferredWidth(65);
        tablaMovimientos.getColumnModel().getColumn(6).setPreferredWidth(65);
        tablaMovimientos.getColumnModel().getColumn(7).setPreferredWidth(70);
        tablaMovimientos.getColumnModel().getColumn(8).setPreferredWidth(210);
        tablaMovimientos.getColumnModel().getColumn(9).setPreferredWidth(95);
        for (int col : new int[]{0, 4, 5, 6, 7}) {
            tablaMovimientos.getColumnModel().getColumn(col).setCellRenderer(centrado);
        }

        panel.add(new JScrollPane(tablaMovimientos), BorderLayout.CENTER);
        return panel;
    }

    private void cargarDatosAsync(Integer filtroIdPlato) {
        setControlesCargando(true, "Consultando inventario...");
        new SwingWorker<ResultadoCarga, Void>() {
            @Override
            protected ResultadoCarga doInBackground() throws Exception {
                List<ItemInventarioDto> items = obtenerInventarioBackendOLocal();
                List<MovimientoInventarioDto> movs = obtenerMovimientosBackendOLocal(filtroIdPlato, 120);
                return new ResultadoCarga(items, movs);
            }

            @Override
            protected void done() {
                setControlesCargando(false, " ");
                try {
                    ResultadoCarga carga = get();
                    poblarExistencias(carga.items());
                    poblarMovimientos(carga.movimientos());
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException ex) {
                    Throwable causa = ex.getCause() != null ? ex.getCause() : ex;
                    LOGGER.log(Level.WARNING, "Error cargando inventario", causa);
                    JOptionPane.showMessageDialog(DialogoInventario.this,
                            "No se pudo cargar el inventario: " + causa.getMessage(),
                            "Error de inventario", JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    private void cargarMovimientosAsync(Integer filtroIdPlato) {
        setControlesCargando(true, "Consultando movimientos...");
        new SwingWorker<List<MovimientoInventarioDto>, Void>() {
            @Override
            protected List<MovimientoInventarioDto> doInBackground() throws Exception {
                return obtenerMovimientosBackendOLocal(filtroIdPlato, 120);
            }

            @Override
            protected void done() {
                setControlesCargando(false, " ");
                try {
                    poblarMovimientos(get());
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException ex) {
                    Throwable causa = ex.getCause() != null ? ex.getCause() : ex;
                    LOGGER.log(Level.WARNING, "Error cargando movimientos", causa);
                    JOptionPane.showMessageDialog(DialogoInventario.this,
                            "No se pudieron consultar los movimientos: " + causa.getMessage(),
                            "Error de inventario", JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    private void abrirDialogoMovimiento(String tipo) {
        if (!puedeGestionar) {
            JOptionPane.showMessageDialog(this, "No tienes permiso para modificar inventario.",
                    "Acceso restringido", JOptionPane.WARNING_MESSAGE);
            return;
        }
        ItemInventarioDto seleccionado = obtenerProductoSeleccionado();
        if (seleccionado == null) {
            JOptionPane.showMessageDialog(this,
                    "Selecciona primero un producto de la tabla de Existencias.",
                    "Producto requerido", JOptionPane.INFORMATION_MESSAGE);
            return;
        }

        boolean esEntrada = "ENTRADA".equals(tipo);
        JPanel form = new JPanel(new GridLayout(0, 1, 0, 6));
        form.add(new JLabel("<html><b>" + seleccionado.nombre() + "</b> (Stock actual: "
                + seleccionado.stockActual() + ")</html>"));
        form.add(new JSeparator());
        form.add(new JLabel(esEntrada
                ? "Cantidad a ingresar (unidades positivas):"
                : "Delta de ajuste (+ suma / - resta por merma o conteo):"));
        JTextField txtCantidad = new JTextField(esEntrada ? "1" : "-1");
        form.add(txtCantidad);
        form.add(new JLabel(esEntrada ? "Motivo (opcional):" : "Motivo obligatorio (mín. 3 caracteres):"));
        JTextField txtMotivo = new JTextField(esEntrada ? "Reposición de mercancía" : "");
        form.add(txtMotivo);

        int opcion = JOptionPane.showConfirmDialog(
                this,
                form,
                esEntrada ? "Registrar Entrada de Inventario" : "Registrar Ajuste / Merma",
                JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.PLAIN_MESSAGE);
        if (opcion != JOptionPane.OK_OPTION) {
            return;
        }

        int cantidad;
        try {
            cantidad = Integer.parseInt(txtCantidad.getText().trim());
        } catch (NumberFormatException ex) {
            JOptionPane.showMessageDialog(this, "Ingresa un número entero válido.",
                    "Cantidad inválida", JOptionPane.WARNING_MESSAGE);
            return;
        }
        String motivo = txtMotivo.getText().trim();
        SolicitudMovimientoInventarioDto solicitud;
        try {
            solicitud = new SolicitudMovimientoInventarioDto(seleccionado.idPlato(), tipo, cantidad, motivo);
        } catch (com.restaurante.shared.error.ExcepcionApi | IllegalArgumentException ex) {
            JOptionPane.showMessageDialog(this, ex.getMessage(),
                    "Datos inválidos", JOptionPane.WARNING_MESSAGE);
            return;
        }

        setControlesCargando(true, "Guardando movimiento...");
        new SwingWorker<MovimientoInventarioDto, Void>() {
            @Override
            protected MovimientoInventarioDto doInBackground() throws Exception {
                return registrarMovimientoBackendOLocal(solicitud);
            }

            @Override
            protected void done() {
                setControlesCargando(false, " ");
                try {
                    MovimientoInventarioDto mov = get();
                    lblEstadoCarga.setText("Movimiento #" + mov.id() + " guardado ("
                            + mov.nombrePlato() + ": " + mov.stockAnterior() + " -> " + mov.stockNuevo() + ")");
                    if (onInventarioActualizado != null) {
                        onInventarioActualizado.run();
                    }
                    cargarDatosAsync(obtenerIdFiltroMovimientos());
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException ex) {
                    Throwable causa = ex.getCause() != null ? ex.getCause() : ex;
                    LOGGER.log(Level.WARNING, "Error registrando movimiento", causa);
                    JOptionPane.showMessageDialog(DialogoInventario.this,
                            "No se pudo guardar el movimiento: " + causa.getMessage(),
                            "Error de inventario", JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    private void poblarExistencias(List<ItemInventarioDto> items) {
        this.inventarioActual = items != null ? items : List.of();
        ItemInventarioDto previo = obtenerProductoSeleccionado();
        Integer idPrevio = previo != null ? previo.idPlato() : null;

        modeloExistencias.setRowCount(0);
        int alertas = 0;
        int negativos = 0;
        int totalEntradas = 0;
        int totalVendidos = 0;
        for (ItemInventarioDto item : inventarioActual) {
            totalEntradas += item.totalEntradas();
            totalVendidos += item.totalVendido();
            String estado;
            if (item.negativo()) {
                estado = "NEGATIVO (< 0)";
                negativos++;
                alertas++;
            } else if (item.stockActual() == 0 && item.bajoMinimo()) {
                estado = "AGOTADO";
                alertas++;
            } else if (item.bajoMinimo()) {
                estado = "BAJO MÍNIMO";
                alertas++;
            } else {
                estado = "DISPONIBLE";
            }
            modeloExistencias.addRow(new Object[]{
                    item.idPlato(),
                    item.nombre(),
                    item.categoriaNombre(),
                    item.totalEntradas(),
                    item.totalVendido(),
                    item.stockActual(),
                    item.stockMinimo(),
                    estado,
                    item.bajoMinimo() || item.negativo()
            });
        }
        lblResumen.setText(String.format("Productos: %d  |  Entradas: %d  |  Vendidos: %d  |  Alertas: %d  |  Negativos: %d",
                inventarioActual.size(), totalEntradas, totalVendidos, alertas, negativos));
        actualizarComboFiltroMovimientos();
        if (idPrevio != null) {
            for (int r = 0; r < modeloExistencias.getRowCount(); r++) {
                if (idPrevio.equals(modeloExistencias.getValueAt(r, 0))) {
                    int vista = tablaExistencias.convertRowIndexToView(r);
                    if (vista >= 0) {
                        tablaExistencias.setRowSelectionInterval(vista, vista);
                    }
                    break;
                }
            }
        }
        aplicarFiltroExistencias();
    }

    private void poblarMovimientos(List<MovimientoInventarioDto> movs) {
        modeloMovimientos.setRowCount(0);
        if (movs == null) {
            return;
        }
        for (MovimientoInventarioDto m : movs) {
            String deltaTxt = m.cantidadDelta() > 0 ? "+" + m.cantidadDelta() : String.valueOf(m.cantidadDelta());
            String refPedido = m.referenciaPedidoId() == null ? "-" : "#" + m.referenciaPedidoId();
            modeloMovimientos.addRow(new Object[]{
                    m.id(),
                    m.creadoEn(),
                    m.nombrePlato(),
                    m.tipo(),
                    deltaTxt,
                    m.stockAnterior(),
                    m.stockNuevo(),
                    refPedido,
                    m.motivo(),
                    m.usuario()
            });
        }
    }

    private void actualizarComboFiltroMovimientos() {
        Integer seleccionActual = obtenerIdFiltroMovimientos();
        actualizandoFiltroMovimientos = true;
        try {
            cbProductoMovimientos.removeAllItems();
            cbProductoMovimientos.addItem(new FiltroProducto(null, "Todos los productos"));
            for (ItemInventarioDto item : inventarioActual) {
                cbProductoMovimientos.addItem(new FiltroProducto(item.idPlato(), item.nombre()));
            }
            seleccionarFiltroProductoMovimientos(seleccionActual);
        } finally {
            actualizandoFiltroMovimientos = false;
        }
    }

    private void seleccionarFiltroProductoMovimientos(Integer idPlato) {
        actualizandoFiltroMovimientos = true;
        try {
            for (int i = 0; i < cbProductoMovimientos.getItemCount(); i++) {
                FiltroProducto item = cbProductoMovimientos.getItemAt(i);
                if (idPlato == null ? item.idPlato() == null : idPlato.equals(item.idPlato())) {
                    cbProductoMovimientos.setSelectedIndex(i);
                    return;
                }
            }
            if (cbProductoMovimientos.getItemCount() > 0) {
                cbProductoMovimientos.setSelectedIndex(0);
            }
        } finally {
            actualizandoFiltroMovimientos = false;
        }
    }

    private Integer obtenerIdFiltroMovimientos() {
        Object sel = cbProductoMovimientos != null ? cbProductoMovimientos.getSelectedItem() : null;
        return sel instanceof FiltroProducto f ? f.idPlato() : null;
    }

    private void aplicarFiltroExistencias() {
        if (sorterExistencias == null) {
            return;
        }
        String texto = txtBuscar != null ? txtBuscar.getText().trim() : "";
        boolean soloAlertas = chkSoloAlertas != null && chkSoloAlertas.isSelected();
        List<RowFilter<DefaultTableModel, Object>> filtros = new ArrayList<>();
        if (!texto.isEmpty()) {
            filtros.add(RowFilter.regexFilter("(?i)" + Pattern.quote(texto), 1, 2));
        }
        if (soloAlertas) {
            filtros.add(new RowFilter<>() {
                @Override
                public boolean include(Entry<? extends DefaultTableModel, ? extends Object> entry) {
                    Object flag = entry.getValue(8);
                    return Boolean.TRUE.equals(flag);
                }
            });
        }
        sorterExistencias.setRowFilter(filtros.isEmpty() ? null : RowFilter.andFilter(filtros));
    }

    private ItemInventarioDto obtenerProductoSeleccionado() {
        int filaVista = tablaExistencias.getSelectedRow();
        if (filaVista < 0) {
            return null;
        }
        int filaModelo = tablaExistencias.convertRowIndexToModel(filaVista);
        int idPlato = ((Number) modeloExistencias.getValueAt(filaModelo, 0)).intValue();
        for (ItemInventarioDto item : inventarioActual) {
            if (item.idPlato() == idPlato) {
                return item;
            }
        }
        return null;
    }

    private void setControlesCargando(boolean cargando, String mensaje) {
        if (lblEstadoCarga != null) {
            lblEstadoCarga.setText(mensaje);
        }
        if (btnEntrada != null) {
            btnEntrada.setEnabled(!cargando && puedeGestionar);
        }
        if (btnAjuste != null) {
            btnAjuste.setEnabled(!cargando && puedeGestionar);
        }
        if (btnNuevoProducto != null) {
            btnNuevoProducto.setEnabled(!cargando && puedeGestionar && platosControlador != null);
        }
        if (btnHabilitarCatalogo != null) {
            btnHabilitarCatalogo.setEnabled(!cargando && puedeGestionar && platosControlador != null);
        }
        if (btnSugerirDefecto != null) {
            btnSugerirDefecto.setEnabled(!cargando && puedeGestionar && platosControlador != null);
        }
        if (btnActualizar != null) {
            btnActualizar.setEnabled(!cargando);
        }
        if (btnExportarPdf != null) {
            btnExportarPdf.setEnabled(!cargando);
        }
    }

    private List<ItemInventarioDto> obtenerInventarioBackendOLocal() throws SQLException {
        if (adaptadorOperacionHttp != null) {
            return adaptadorOperacionHttp.listarInventario();
        }
        String sql = """
                SELECT p.id, p.nombre, COALESCE(c.nombre, 'Sin categoría') AS categoria_nombre,
                       p.stock_actual, p.stock_minimo,
                       COALESCE(v.total_vendido, 0) AS total_vendido,
                       COALESCE(m.entradas_mov, 0) AS entradas_mov,
                       COALESCE(m.delta_total, 0) AS delta_total
                FROM platos p
                LEFT JOIN plato_categoria pc ON pc.nombre_clave = p.nombre_clave
                LEFT JOIN categorias c ON c.id = pc.id_categoria
                LEFT JOIN (
                    SELECT dp.id_plato, SUM(dp.cantidad) AS total_vendido
                    FROM detalle_pedidos dp
                    INNER JOIN pedidos ped ON ped.id = dp.id_pedido
                    WHERE ped.estado = 'FINALIZADO' AND dp.id_plato IS NOT NULL
                    GROUP BY dp.id_plato
                ) v ON v.id_plato = p.id
                LEFT JOIN (
                    SELECT id_plato,
                           COALESCE(SUM(CASE WHEN tipo = 'ENTRADA' THEN cantidad_delta ELSE 0 END), 0) AS entradas_mov,
                           COALESCE(SUM(cantidad_delta), 0) AS delta_total
                    FROM inventario_movimientos
                    GROUP BY id_plato
                ) m ON m.id_plato = p.id
                WHERE p.activo = 1 AND p.controla_stock = 1
                ORDER BY (p.stock_actual <= p.stock_minimo) DESC, p.stock_actual ASC, p.nombre ASC
                """;
        List<ItemInventarioDto> salida = new ArrayList<>();
        try (Connection con = new Conexion().getConnection();
             PreparedStatement ps = con.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                int stockActual = rs.getInt("stock_actual");
                int stockMinimo = rs.getInt("stock_minimo");
                int entradasMov = rs.getInt("entradas_mov");
                int deltaTotal = rs.getInt("delta_total");
                int stockInicial = stockActual - deltaTotal;
                int totalEntradas = Math.max(0, stockInicial) + entradasMov;
                salida.add(new ItemInventarioDto(
                        rs.getInt("id"),
                        rs.getString("nombre"),
                        rs.getString("categoria_nombre"),
                        stockActual,
                        stockMinimo,
                        stockActual <= stockMinimo,
                        stockActual < 0,
                        rs.getInt("total_vendido"),
                        totalEntradas
                ));
            }
        }
        return salida;
    }

    private List<MovimientoInventarioDto> obtenerMovimientosBackendOLocal(Integer idPlato, int limite)
            throws SQLException {
        if (adaptadorOperacionHttp != null) {
            return adaptadorOperacionHttp.listarMovimientosInventario(idPlato, limite);
        }
        String sql = """
                SELECT m.id, m.id_plato, p.nombre AS nombre_plato, m.tipo,
                       m.cantidad_delta, m.stock_anterior, m.stock_nuevo,
                       m.referencia_pedido_id, m.motivo, m.usuario, m.creado_en
                FROM inventario_movimientos m
                JOIN platos p ON p.id = m.id_plato
                WHERE (? IS NULL OR m.id_plato = ?)
                ORDER BY m.id DESC
                LIMIT ?
                """;
        List<MovimientoInventarioDto> salida = new ArrayList<>();
        try (Connection con = new Conexion().getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            if (idPlato == null || idPlato <= 0) {
                ps.setNull(1, Types.INTEGER);
                ps.setNull(2, Types.INTEGER);
            } else {
                ps.setInt(1, idPlato);
                ps.setInt(2, idPlato);
            }
            ps.setInt(3, Math.max(1, Math.min(limite, 500)));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Timestamp ts = rs.getTimestamp("creado_en");
                    int ref = rs.getInt("referencia_pedido_id");
                    Integer refPedido = rs.wasNull() ? null : ref;
                    salida.add(new MovimientoInventarioDto(
                            rs.getLong("id"),
                            rs.getInt("id_plato"),
                            rs.getString("nombre_plato"),
                            rs.getString("tipo"),
                            rs.getInt("cantidad_delta"),
                            rs.getInt("stock_anterior"),
                            rs.getInt("stock_nuevo"),
                            refPedido,
                            rs.getString("motivo"),
                            rs.getString("usuario"),
                            ts == null ? "" : ts.toLocalDateTime().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))
                    ));
                }
            }
        }
        return salida;
    }

    private MovimientoInventarioDto registrarMovimientoBackendOLocal(SolicitudMovimientoInventarioDto sol)
            throws SQLException {
        if (adaptadorOperacionHttp != null) {
            return adaptadorOperacionHttp.registrarMovimientoInventario(sol);
        }
        try (Connection con = new Conexion().getConnection()) {
            con.setAutoCommit(false);
            try {
                String nombre;
                int anterior;
                try (PreparedStatement ps = con.prepareStatement(
                        "SELECT nombre, controla_stock, stock_actual FROM platos WHERE id = ? FOR UPDATE")) {
                    ps.setInt(1, sol.idPlato());
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            throw new IllegalStateException("Producto no encontrado: #" + sol.idPlato());
                        }
                        if (rs.getInt("controla_stock") == 0) {
                            throw new IllegalStateException("El producto no controla stock.");
                        }
                        nombre = rs.getString("nombre");
                        anterior = rs.getInt("stock_actual");
                    }
                }
                int nuevo = anterior + sol.cantidad();
                try (PreparedStatement ps = con.prepareStatement("UPDATE platos SET stock_actual = ? WHERE id = ?")) {
                    ps.setInt(1, nuevo);
                    ps.setInt(2, sol.idPlato());
                    ps.executeUpdate();
                }
                long idMov;
                try (PreparedStatement ps = con.prepareStatement("""
                        INSERT INTO inventario_movimientos
                            (id_plato, tipo, cantidad_delta, stock_anterior, stock_nuevo, referencia_pedido_id, motivo, usuario)
                        VALUES (?, ?, ?, ?, ?, NULL, ?, ?)
                        """, Statement.RETURN_GENERATED_KEYS)) {
                    ps.setInt(1, sol.idPlato());
                    ps.setString(2, sol.tipo());
                    ps.setInt(3, sol.cantidad());
                    ps.setInt(4, anterior);
                    ps.setInt(5, nuevo);
                    ps.setString(6, sol.motivo());
                    ps.setString(7, usuarioActual);
                    ps.executeUpdate();
                    try (ResultSet rsKeys = ps.getGeneratedKeys()) {
                        rsKeys.next();
                        idMov = rsKeys.getLong(1);
                    }
                }
                con.commit();
                return new MovimientoInventarioDto(
                        idMov, sol.idPlato(), nombre, sol.tipo(), sol.cantidad(), anterior, nuevo,
                        null, sol.motivo(), usuarioActual, "");
            } catch (SQLException | RuntimeException ex) {
                try {
                    con.rollback();
                } catch (SQLException rollback) {
                    ex.addSuppressed(rollback);
                }
                throw ex;
            } finally {
                try {
                    con.setAutoCommit(true);
                } catch (SQLException ignored) {
                }
            }
        }
    }

    private static void ocultarColumna(JTable tabla, int indiceModelo) {
        var col = tabla.getColumnModel().getColumn(indiceModelo);
        col.setMinWidth(0);
        col.setMaxWidth(0);
        col.setPreferredWidth(0);
        col.setWidth(0);
    }

    private static JButton crearBoton(String texto, Color fondo) {
        JButton b = new JButton(texto);
        b.setBackground(fondo);
        b.setForeground(Color.WHITE);
        b.setFont(new Font("Segoe UI", Font.BOLD, 12));
        b.setFocusPainted(false);
        b.setBorder(BorderFactory.createEmptyBorder(7, 13, 7, 13));
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return b;
    }

    private record ResultadoCarga(List<ItemInventarioDto> items, List<MovimientoInventarioDto> movimientos) {
    }

    private final class RendererFilaInventario extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(
                JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
            Component c = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
            int modelRow = table.convertRowIndexToModel(row);
            int modelCol = table.convertColumnIndexToModel(column);
            int stockActual = ((Number) modeloExistencias.getValueAt(modelRow, 5)).intValue();
            int stockMinimo = ((Number) modeloExistencias.getValueAt(modelRow, 6)).intValue();
            setHorizontalAlignment((modelCol == 3 || modelCol == 4 || modelCol == 5 || modelCol == 6 || modelCol == 7) ? SwingConstants.CENTER : SwingConstants.LEFT);
            if (!isSelected) {
                if (stockActual < 0) {
                    c.setBackground(FONDO_ROJO);
                    c.setForeground(COLOR_ROJO);
                    setFont(getFont().deriveFont(modelCol == 5 || modelCol == 7 ? Font.BOLD : Font.PLAIN));
                } else if (stockActual <= stockMinimo) {
                    c.setBackground(FONDO_AMBAR);
                    c.setForeground(COLOR_AMBAR);
                    setFont(getFont().deriveFont(modelCol == 5 || modelCol == 7 ? Font.BOLD : Font.PLAIN));
                } else {
                    c.setBackground(FONDO_VERDE);
                    c.setForeground(COLOR_PRIMARIO);
                    setFont(getFont().deriveFont(Font.PLAIN));
                }
            }
            return c;
        }
    }

    private BigDecimal obtenerTasaActual() {
        BigDecimal tasa = tasaCambioSupplier != null ? tasaCambioSupplier.get() : null;
        return (tasa != null && tasa.compareTo(BigDecimal.ZERO) > 0) ? tasa : BigDecimal.ONE;
    }

    private void exportarInventarioPdfAsync() {
        final List<ItemInventarioDto> snapshot = List.copyOf(inventarioActual);
        setControlesCargando(true, "Generando PDF de inventario...");
        new SwingWorker<java.nio.file.Path, Void>() {
            @Override
            protected java.nio.file.Path doInBackground() throws Exception {
                Config cfg = new Config();
                cfg.setNombre("Restaurante 2026");
                java.nio.file.Path archivo = new GeneradorPdfReportesOperativos()
                        .generarInventario(snapshot, cfg, usuarioActual);
                ServicioImpresionTicket.abrirVisor(archivo);
                return archivo;
            }

            @Override
            protected void done() {
                setControlesCargando(false, "Listo");
                try {
                    java.nio.file.Path archivo = get();
                    JOptionPane.showMessageDialog(
                            DialogoInventario.this,
                            "PDF de inventario generado en:\n" + archivo.toAbsolutePath(),
                            "PDF generado",
                            JOptionPane.INFORMATION_MESSAGE);
                } catch (Exception ex) {
                    Throwable causa = ex instanceof ExecutionException && ex.getCause() != null ? ex.getCause() : ex;
                    JOptionPane.showMessageDialog(
                            DialogoInventario.this,
                            "No se pudo generar el PDF: " + causa.getMessage(),
                            "Error",
                            JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    private void abrirDialogoNuevoProducto() {
        if (platosControlador == null) {
            return;
        }
        JTextField txtNombre = new JTextField(22);
        JTextField txtPrecio = new JTextField("1.00", 10);
        JComboBox<String> cbMoneda = new JComboBox<>(new String[]{"USD", "VES"});
        JCheckBox chkAplicaIva = new JCheckBox("Aplica IVA", true);
        JCheckBox chkIncluyeIva = new JCheckBox("Precio incluye IVA", false);
        chkAplicaIva.addActionListener(e -> {
            boolean aplica = chkAplicaIva.isSelected();
            chkIncluyeIva.setEnabled(aplica);
            if (!aplica) chkIncluyeIva.setSelected(false);
        });
        JComboBox<Categoria> cbCategoria = new JComboBox<>();
        cbCategoria.addItem(new Categoria(0, "(Sin categoría)", "#475569", 999, true));
        JTextField txtStockInicial = new JTextField("0", 8);
        JTextField txtStockMinimo = new JTextField("5", 8);
        JCheckBox chkActivo = new JCheckBox("Activo para la venta", true);

        if (categoriaControlador != null) {
            new SwingWorker<List<Categoria>, Void>() {
                @Override
                protected List<Categoria> doInBackground() {
                    return categoriaControlador.listar();
                }

                @Override
                protected void done() {
                    try {
                        for (Categoria cat : get()) {
                            cbCategoria.addItem(cat);
                        }
                    } catch (Exception ignored) {
                    }
                }
            }.execute();
        }

        JPanel form = new JPanel(new GridLayout(0, 2, 8, 8));
        form.add(new JLabel("Nombre del producto:"));
        form.add(txtNombre);
        form.add(new JLabel("Moneda base:"));
        form.add(cbMoneda);
        form.add(new JLabel("Precio:"));
        form.add(txtPrecio);
        form.add(new JLabel("Categoría:"));
        form.add(cbCategoria);
        form.add(new JLabel("Stock inicial:"));
        form.add(txtStockInicial);
        form.add(new JLabel("Stock mínimo:"));
        form.add(txtStockMinimo);
        form.add(chkAplicaIva);
        form.add(chkIncluyeIva);
        form.add(chkActivo);
        form.add(new JLabel(""));

        int opcion = JOptionPane.showConfirmDialog(
                this, form, "Nuevo producto inventariable", JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (opcion != JOptionPane.OK_OPTION) {
            return;
        }

        String nombre = txtNombre.getText().trim();
        if (nombre.isEmpty()) {
            JOptionPane.showMessageDialog(this, "El nombre del producto es obligatorio.", "Validación", JOptionPane.WARNING_MESSAGE);
            return;
        }
        BigDecimal precio;
        int stockIni;
        int stockMin;
        try {
            precio = new BigDecimal(txtPrecio.getText().trim().replace(',', '.'));
            if (precio.compareTo(BigDecimal.ZERO) <= 0) {
                throw new IllegalArgumentException("El precio debe ser mayor a cero.");
            }
            stockIni = Integer.parseInt(txtStockInicial.getText().trim());
            stockMin = Integer.parseInt(txtStockMinimo.getText().trim());
            if (stockMin < 0) {
                throw new IllegalArgumentException("El stock mínimo no puede ser negativo.");
            }
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Datos numéricos inválidos: " + ex.getMessage(), "Validación", JOptionPane.WARNING_MESSAGE);
            return;
        }

        String moneda = String.valueOf(cbMoneda.getSelectedItem());
        boolean aplicaIva = chkAplicaIva.isSelected();
        boolean incluyeIva = aplicaIva && chkIncluyeIva.isSelected();
        boolean activo = chkActivo.isSelected();
        Categoria catSel = (Categoria) cbCategoria.getSelectedItem();

        setControlesCargando(true, "Guardando producto inventariable...");
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() {
                BigDecimal tasa = obtenerTasaActual();
                Platos plato = new Platos();
                plato.setNombre(nombre);
                plato.setMonedaBase(moneda);
                plato.setPrecioDecimal(precio);
                if ("VES".equals(moneda)) {
                    plato.setPrecioVes(precio);
                } else {
                    plato.setPrecioUsd(precio);
                }
                plato.setPrecioClasificado(true);
                plato.setAplicaIva(aplicaIva);
                plato.setPrecioIncluyeIva(aplicaIva ? incluyeIva : Boolean.FALSE);
                plato.setFecha(LocalDate.now().toString());
                plato.setControlaStock(true);
                plato.setStockActual(stockIni);
                plato.setStockMinimo(stockMin);
                plato.setActivo(true);

                platosControlador.registrar(plato, tasa);
                if (catSel != null && catSel.getId() > 0 && categoriaControlador != null) {
                    categoriaControlador.asignarPlato(nombre, catSel.getId());
                }
                if (!activo) {
                    platosControlador.listarPorFecha(nombre, "").stream()
                            .filter(p -> nombre.equalsIgnoreCase(p.getNombre()))
                            .findFirst()
                            .ifPresent(p -> platosControlador.desactivar(p.getId()));
                }
                return null;
            }

            @Override
            protected void done() {
                try {
                    get();
                    if (onInventarioActualizado != null) {
                        onInventarioActualizado.run();
                    }
                    cargarDatosAsync(obtenerIdFiltroMovimientos());
                    JOptionPane.showMessageDialog(
                            DialogoInventario.this,
                            "Producto '" + nombre + "' registrado en inventario"
                                    + (activo ? "." : " (inactivo para la venta)."),
                            "Producto registrado",
                            JOptionPane.INFORMATION_MESSAGE);
                } catch (Exception ex) {
                    Throwable causa = ex instanceof ExecutionException && ex.getCause() != null ? ex.getCause() : ex;
                    setControlesCargando(false, "Error al crear producto");
                    JOptionPane.showMessageDialog(
                            DialogoInventario.this,
                            "No se pudo crear el producto: " + causa.getMessage(),
                            "Error",
                            JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    private void abrirDialogoHabilitarCatalogo(boolean preseleccionarSugeridos) {
        if (platosControlador == null) {
            return;
        }
        setControlesCargando(true, "Consultando catálogo de productos...");
        new SwingWorker<List<Platos>, Void>() {
            @Override
            protected List<Platos> doInBackground() {
                return platosControlador.listarPorFecha("", "");
            }

            @Override
            protected void done() {
                setControlesCargando(false, "Listo");
                try {
                    List<Platos> todos = get();
                    if (preseleccionarSugeridos && todos.isEmpty()) {
                        crearPaqueteBaseSiCatalogoVacio();
                        return;
                    }
                    List<Platos> candidatos = todos.stream().filter(p -> !p.isControlaStock()).toList();
                    if (candidatos.isEmpty()) {
                        JOptionPane.showMessageDialog(
                                DialogoInventario.this,
                                "Todos los productos activos del catálogo ya tienen control de stock habilitado.",
                                "Catálogo al día",
                                JOptionPane.INFORMATION_MESSAGE);
                        return;
                    }
                    mostrarSelectorHabilitarStock(candidatos, preseleccionarSugeridos);
                } catch (Exception ex) {
                    Throwable causa = ex instanceof ExecutionException && ex.getCause() != null ? ex.getCause() : ex;
                    JOptionPane.showMessageDialog(
                            DialogoInventario.this,
                            "No se pudo consultar el catálogo: " + causa.getMessage(),
                            "Error",
                            JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    private void crearPaqueteBaseSiCatalogoVacio() {
        int resp = JOptionPane.showConfirmDialog(
                this,
                "El catálogo está vacío (0 productos).\n"
                        + "¿Desea crear 4 productos inventariables base (Agua Mineral, Refresco 1.5L, Cerveza y Café Negro)?",
                "Cargar productos base por defecto",
                JOptionPane.YES_NO_OPTION,
                JOptionPane.QUESTION_MESSAGE);
        if (resp != JOptionPane.YES_OPTION) {
            return;
        }
        setControlesCargando(true, "Creando productos base...");
        new SwingWorker<Integer, Void>() {
            @Override
            protected Integer doInBackground() {
                BigDecimal tasa = obtenerTasaActual();
                Object[][] base = {
                        {"AGUA MINERAL 500ML", new BigDecimal("2.00"), false, 24, 6},
                        {"REFRESCO 1.5 LITROS", new BigDecimal("5.00"), true, 20, 6},
                        {"CERVEZA", new BigDecimal("4.00"), true, 30, 8},
                        {"CAFE NEGRO", new BigDecimal("2.50"), false, 25, 5}
                };
                int creados = 0;
                for (Object[] row : base) {
                    Platos p = new Platos();
                    p.setNombre((String) row[0]);
                    p.setMonedaBase("USD");
                    p.setPrecioDecimal((BigDecimal) row[1]);
                    p.setPrecioUsd((BigDecimal) row[1]);
                    p.setPrecioClasificado(true);
                    p.setAplicaIva((Boolean) row[2]);
                    p.setPrecioIncluyeIva(Boolean.FALSE);
                    p.setFecha(LocalDate.now().toString());
                    p.setControlaStock(true);
                    p.setStockActual((Integer) row[3]);
                    p.setStockMinimo((Integer) row[4]);
                    p.setActivo(true);
                    platosControlador.registrar(p, tasa);
                    creados++;
                }
                return creados;
            }

            @Override
            protected void done() {
                try {
                    int creados = get();
                    if (onInventarioActualizado != null) {
                        onInventarioActualizado.run();
                    }
                    cargarDatosAsync(obtenerIdFiltroMovimientos());
                    JOptionPane.showMessageDialog(
                            DialogoInventario.this,
                            "Se crearon " + creados + " productos inventariables por defecto.",
                            "Productos base creados",
                            JOptionPane.INFORMATION_MESSAGE);
                } catch (Exception ex) {
                    Throwable causa = ex instanceof ExecutionException && ex.getCause() != null ? ex.getCause() : ex;
                    setControlesCargando(false, "Error creando productos base");
                    JOptionPane.showMessageDialog(
                            DialogoInventario.this,
                            "No se pudieron crear los productos base: " + causa.getMessage(),
                            "Error",
                            JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    private void mostrarSelectorHabilitarStock(List<Platos> candidatos, boolean preseleccionarSugeridos) {
        DefaultTableModel model = new DefaultTableModel(
                new Object[]{"Habilitar", "Producto", "Categoría", "Stock Inicial", "Stock Mínimo"}, 0) {
            @Override
            public Class<?> getColumnClass(int columnIndex) {
                return switch (columnIndex) {
                    case 0 -> Boolean.class;
                    case 3, 4 -> Integer.class;
                    default -> String.class;
                };
            }

            @Override
            public boolean isCellEditable(int row, int column) {
                return column == 0 || column == 3 || column == 4;
            }
        };

        for (Platos p : candidatos) {
            boolean sugerido = preseleccionarSugeridos && esProductoInventariableSugerido(p);
            model.addRow(new Object[]{
                    sugerido,
                    p.getNombre(),
                    p.getCategoriaNombre() != null && !p.getCategoriaNombre().isBlank() ? p.getCategoriaNombre() : "Sin categoría",
                    sugerido ? 12 : 0,
                    5
            });
        }

        JTable tablaSel = new JTable(model);
        tablaSel.setRowHeight(24);
        tablaSel.getColumnModel().getColumn(0).setMaxWidth(75);
        tablaSel.getColumnModel().getColumn(3).setMaxWidth(100);
        tablaSel.getColumnModel().getColumn(4).setMaxWidth(100);
        TableRowSorter<DefaultTableModel> sorter = new TableRowSorter<>(model);
        tablaSel.setRowSorter(sorter);

        JTextField txtFiltro = new JTextField(18);
        txtFiltro.getDocument().addDocumentListener(new DocumentListener() {
            private void filtrar() {
                String q = txtFiltro.getText().trim();
                sorter.setRowFilter(q.isEmpty() ? null : RowFilter.regexFilter("(?i)" + Pattern.quote(q), 1, 2));
            }
            @Override public void insertUpdate(DocumentEvent e) { filtrar(); }
            @Override public void removeUpdate(DocumentEvent e) { filtrar(); }
            @Override public void changedUpdate(DocumentEvent e) { filtrar(); }
        });

        JButton btnSugeridos = crearBoton("Marcar sugeridos", new Color(100, 116, 139));
        btnSugeridos.addActionListener(e -> {
            for (int i = 0; i < candidatos.size(); i++) {
                if (esProductoInventariableSugerido(candidatos.get(i))) {
                    model.setValueAt(Boolean.TRUE, i, 0);
                }
            }
        });

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        top.add(new JLabel("Filtrar:"));
        top.add(txtFiltro);
        top.add(btnSugeridos);

        JPanel cont = new JPanel(new BorderLayout(0, 8));
        cont.setPreferredSize(new Dimension(680, 360));
        cont.add(top, BorderLayout.NORTH);
        cont.add(new JScrollPane(tablaSel), BorderLayout.CENTER);

        int res = JOptionPane.showConfirmDialog(
                this, cont, "Habilitar control de stock en catálogo", JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (res != JOptionPane.OK_OPTION) {
            return;
        }
        if (tablaSel.isEditing()) {
            tablaSel.getCellEditor().stopCellEditing();
        }

        List<Platos> seleccionados = new ArrayList<>();
        for (int i = 0; i < candidatos.size(); i++) {
            if (Boolean.TRUE.equals(model.getValueAt(i, 0))) {
                Platos p = candidatos.get(i);
                Object iniObj = model.getValueAt(i, 3);
                Object minObj = model.getValueAt(i, 4);
                int ini = iniObj instanceof Number n ? n.intValue() : 0;
                int min = minObj instanceof Number n ? Math.max(0, n.intValue()) : 5;
                p.setControlaStock(true);
                p.setStockActual(ini);
                p.setStockMinimo(min);
                seleccionados.add(p);
            }
        }
        if (seleccionados.isEmpty()) {
            return;
        }

        setControlesCargando(true, "Habilitando control de stock...");
        new SwingWorker<Integer, Void>() {
            @Override
            protected Integer doInBackground() {
                BigDecimal tasa = obtenerTasaActual();
                int actualizados = 0;
                for (Platos p : seleccionados) {
                    if (platosControlador.modificar(p, tasa)) {
                        actualizados++;
                    }
                }
                return actualizados;
            }

            @Override
            protected void done() {
                try {
                    int n = get();
                    if (onInventarioActualizado != null) {
                        onInventarioActualizado.run();
                    }
                    cargarDatosAsync(obtenerIdFiltroMovimientos());
                    JOptionPane.showMessageDialog(
                            DialogoInventario.this,
                            "Control de stock habilitado en " + n + " producto(s).",
                            "Inventario actualizado",
                            JOptionPane.INFORMATION_MESSAGE);
                } catch (Exception ex) {
                    Throwable causa = ex instanceof ExecutionException && ex.getCause() != null ? ex.getCause() : ex;
                    setControlesCargando(false, "Error habilitando productos");
                    JOptionPane.showMessageDialog(
                            DialogoInventario.this,
                            "No se pudo habilitar el stock: " + causa.getMessage(),
                            "Error",
                            JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    private static boolean esProductoInventariableSugerido(Platos p) {
        String cat = p.getCategoriaNombre() != null ? p.getCategoriaNombre().toLowerCase(Locale.ROOT) : "";
        String nom = p.getNombre() != null ? p.getNombre().toLowerCase(Locale.ROOT) : "";
        if (cat.contains("bebida") || cat.contains("licor") || cat.contains("vino")
                || cat.contains("postre") || cat.contains("panader") || cat.contains("cafet")
                || cat.contains("coctel") || cat.contains("jugo")) {
            return true;
        }
        return nom.contains("coca") || nom.contains("cerveza") || nom.contains("agua")
                || nom.contains("malta") || nom.contains("refresco") || nom.contains("vino")
                || nom.contains("torta") || nom.contains("quesillo") || nom.contains("gaseosa");
    }
}
