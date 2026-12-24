package Vista;

import Modelo.Conexion;
import Modelo.Config;
import Modelo.PreferenciasTablaDao;
import Servicio.GeneradorPdfReportesOperativos;
import Servicio.ServicioImpresionTicket;
import com.restaurante.shared.dto.ItemVentaProductoDto;
import com.restaurante.shared.dto.PeriodoConsultaVentas;
import com.restaurante.swing.cliente.AdaptadorOperacionHttp;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Frame;
import java.awt.GridLayout;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.RowFilter;
import javax.swing.SpinnerDateModel;
import javax.swing.SwingConstants;
import javax.swing.SwingWorker;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableRowSorter;

/**
 * Pantalla consolidada de ventas por producto (cantidades y montos USD/Bs.),
 * agrupable por Hoy, Esta semana, Este mes, Este año o Rango personalizado.
 * Toda E/S se ejecuta fuera del EDT mediante {@link SwingWorker}.
 */
public class DialogoVentasPorProducto extends JDialog {

    private static final Color COLOR_PRIMARIO = new Color(30, 41, 59);
    private static final Color COLOR_ACENTO = new Color(15, 118, 110);
    private static final Color COLOR_FONDO = new Color(241, 245, 249);
    private static final Color COLOR_ROJO = new Color(185, 28, 28);
    private static final Color COLOR_VERDE = new Color(21, 128, 61);
    private static final Color COLOR_ZEBRA = new Color(248, 250, 252);
    private static final Color COLOR_TOTAL_BG = new Color(226, 232, 240);

    private final AdaptadorOperacionHttp adaptadorOperacionHttp;
    private final String usuarioActual;

    private JComboBox<PeriodoConsultaVentas> cmbPeriodo;
    private JLabel lblDesde;
    private JSpinner spnDesde;
    private JLabel lblHasta;
    private JSpinner spnHasta;
    private JTextField txtBuscar;
    private JCheckBox chkSoloStock;
    private JButton btnActualizar;
    private JButton btnExportarPdf;
    private JButton btnExportarCsv;
    private JButton btnCerrar;

    private JLabel lblResumen;
    private JLabel lblKpiProductos;
    private JLabel lblKpiUnidades;
    private JLabel lblKpiUsd;
    private JLabel lblKpiBs;
    private JLabel lblTotalPie;
    private JLabel lblEstadoCarga;

    private DefaultTableModel modelo;
    private JTable tabla;
    private TableRowSorter<DefaultTableModel> sorter;

    private List<ItemVentaProductoDto> itemsActuales = List.of();
    private LocalDate desdeActual = LocalDate.now();
    private LocalDate hastaActual = LocalDate.now();
    private boolean suprimiendoAutoCarga;
    private long versionConsulta;

    public DialogoVentasPorProducto(
            Frame owner,
            AdaptadorOperacionHttp adaptadorOperacionHttp,
            String usuarioActual) {
        this(owner, adaptadorOperacionHttp, usuarioActual, 0, null);
    }

    public DialogoVentasPorProducto(
            Frame owner,
            AdaptadorOperacionHttp adaptadorOperacionHttp,
            String usuarioActual,
            int usuarioIdPref,
            PreferenciasTablaDao daoPref) {
        super(owner, "Ventas Consolidadas por Producto", true);
        this.adaptadorOperacionHttp = adaptadorOperacionHttp;
        this.usuarioActual = (usuarioActual == null || usuarioActual.isBlank())
                ? "Sistema" : usuarioActual.trim();
        inicializarUi();
        GestorAnchosTabla.registrarSiSePuede(tabla, "ventas_por_producto", usuarioIdPref, daoPref);
        EscalaTexto.vincularVentana(this, 1020, 620, 840, 500);
        setLocationRelativeTo(getOwner());
        aplicarPeriodoSeleccionado(false);
        cargarDatosAsync();
    }

    private void inicializarUi() {
        setSize(1020, 620);
        setMinimumSize(new java.awt.Dimension(860, 500));
        setLocationRelativeTo(getOwner());
        setLayout(new BorderLayout(0, 8));
        getContentPane().setBackground(COLOR_FONDO);

        // Cabecera
        JPanel header = new JPanel(new BorderLayout(12, 0));
        header.setBackground(COLOR_PRIMARIO);
        header.setBorder(BorderFactory.createEmptyBorder(12, 18, 12, 18));

        JPanel titulos = new JPanel(new GridLayout(2, 1, 0, 2));
        titulos.setOpaque(false);
        JLabel lblTit = new JLabel("Ventas Consolidadas por Producto");
        lblTit.setFont(new Font("Segoe UI", Font.BOLD, 18));
        lblTit.setForeground(Color.WHITE);
        JLabel lblSub = new JLabel("Totales vendidos (cantidades y montos USD / Bs.) de pedidos finalizados.");
        lblSub.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        lblSub.setForeground(new Color(203, 213, 225));
        titulos.add(lblTit);
        titulos.add(lblSub);

        lblResumen = new JLabel("Productos: 0  |  Unidades: 0  |  USD: $ 0.00  |  Bs.: 0.00");
        lblResumen.setFont(new Font("Segoe UI", Font.BOLD, 12));
        lblResumen.setForeground(new Color(248, 250, 252));
        lblResumen.setHorizontalAlignment(SwingConstants.RIGHT);

        JPanel derechaHeader = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        derechaHeader.setOpaque(false);
        derechaHeader.add(lblResumen);
        derechaHeader.add(new ControlEscalaTexto(Color.WHITE, new Color(41, 60, 86)));
        header.add(titulos, BorderLayout.WEST);
        header.add(derechaHeader, BorderLayout.EAST);
        add(header, BorderLayout.NORTH);

        // Cuerpo central
        JPanel cuerpo = new JPanel(new BorderLayout(0, 8));
        cuerpo.setBackground(COLOR_FONDO);
        cuerpo.setBorder(BorderFactory.createEmptyBorder(0, 12, 0, 12));

        // Barra de controles + KPIs
        JPanel pnlNorte = new JPanel(new BorderLayout(0, 8));
        pnlNorte.setOpaque(false);

        JPanel pnlFiltros = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 6));
        pnlFiltros.setBackground(Color.WHITE);
        pnlFiltros.setBorder(BorderFactory.createLineBorder(new Color(226, 232, 240)));

        JLabel lblPer = new JLabel("Período:");
        lblPer.setFont(new Font("Segoe UI", Font.BOLD, 12));
        cmbPeriodo = new JComboBox<>(PeriodoConsultaVentas.values());
        cmbPeriodo.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        cmbPeriodo.setSelectedItem(PeriodoConsultaVentas.HOY);
        cmbPeriodo.addActionListener(e -> {
            aplicarPeriodoSeleccionado(true);
            if (!suprimiendoAutoCarga && cmbPeriodo.getSelectedItem() != PeriodoConsultaVentas.PERSONALIZADO) {
                cargarDatosAsync();
            }
        });

        lblDesde = new JLabel("Desde:");
        spnDesde = crearSpinnerFecha(LocalDate.now());
        lblHasta = new JLabel("Hasta:");
        spnHasta = crearSpinnerFecha(LocalDate.now());

        JLabel lblBuscar = new JLabel("Buscar:");
        txtBuscar = new JTextField(12);
        txtBuscar.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { aplicarFiltroLocal(); }
            @Override public void removeUpdate(DocumentEvent e) { aplicarFiltroLocal(); }
            @Override public void changedUpdate(DocumentEvent e) { aplicarFiltroLocal(); }
        });

        chkSoloStock = new JCheckBox("Solo con control de stock");
        chkSoloStock.setOpaque(false);
        chkSoloStock.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        chkSoloStock.addActionListener(e -> {
            if (!suprimiendoAutoCarga) {
                cargarDatosAsync();
            }
        });

        btnActualizar = crearBoton("Actualizar", COLOR_PRIMARIO);
        btnActualizar.addActionListener(e -> cargarDatosAsync());

        pnlFiltros.add(lblPer);
        pnlFiltros.add(cmbPeriodo);
        pnlFiltros.add(lblDesde);
        pnlFiltros.add(spnDesde);
        pnlFiltros.add(lblHasta);
        pnlFiltros.add(spnHasta);
        pnlFiltros.add(lblBuscar);
        pnlFiltros.add(txtBuscar);
        pnlFiltros.add(chkSoloStock);
        pnlFiltros.add(btnActualizar);

        // KPIs
        JPanel pnlKpis = new JPanel(new GridLayout(1, 4, 10, 0));
        pnlKpis.setOpaque(false);
        lblKpiProductos = new JLabel("0", SwingConstants.CENTER);
        lblKpiUnidades = new JLabel("0", SwingConstants.CENTER);
        lblKpiUsd = new JLabel("$ 0.00", SwingConstants.CENTER);
        lblKpiBs = new JLabel("Bs. 0.00", SwingConstants.CENTER);
        pnlKpis.add(crearCardKpi("PRODUCTOS VENDIDOS", lblKpiProductos, COLOR_PRIMARIO));
        pnlKpis.add(crearCardKpi("UNIDADES TOTALES", lblKpiUnidades, COLOR_ACENTO));
        pnlKpis.add(crearCardKpi("TOTAL USD", lblKpiUsd, COLOR_VERDE));
        pnlKpis.add(crearCardKpi("TOTAL Bs.", lblKpiBs, new Color(2, 132, 199)));

        pnlNorte.add(pnlFiltros, BorderLayout.NORTH);
        pnlNorte.add(pnlKpis, BorderLayout.CENTER);
        cuerpo.add(pnlNorte, BorderLayout.NORTH);

        // Tabla
        modelo = new DefaultTableModel(
                new Object[]{"Producto", "Categoría", "Cantidad", "Total USD", "Total Bs.", "% USD"}, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }

            @Override
            public Class<?> getColumnClass(int columnIndex) {
                return switch (columnIndex) {
                    case 2 -> Integer.class;
                    case 3, 4, 5 -> BigDecimal.class;
                    default -> String.class;
                };
            }
        };

        tabla = new JTable(modelo);
        tabla.setRowHeight(28);
        tabla.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        tabla.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        tabla.getTableHeader().setFont(new Font("Segoe UI", Font.BOLD, 12));
        tabla.getTableHeader().setReorderingAllowed(false);

        sorter = new TableRowSorter<>(modelo);
        tabla.setRowSorter(sorter);

        DefaultTableCellRenderer renderer = new RendererVentas();
        for (int i = 0; i < tabla.getColumnModel().getColumnCount(); i++) {
            tabla.getColumnModel().getColumn(i).setCellRenderer(renderer);
        }
        tabla.getColumnModel().getColumn(0).setPreferredWidth(280);
        tabla.getColumnModel().getColumn(1).setPreferredWidth(170);
        tabla.getColumnModel().getColumn(2).setPreferredWidth(90);
        tabla.getColumnModel().getColumn(3).setPreferredWidth(115);
        tabla.getColumnModel().getColumn(4).setPreferredWidth(135);
        tabla.getColumnModel().getColumn(5).setPreferredWidth(85);

        // Contenedor de tabla + fila fija de TOTALES
        JPanel pnlTabla = new JPanel(new BorderLayout());
        pnlTabla.add(new JScrollPane(tabla), BorderLayout.CENTER);

        JPanel pnlTotalPie = new JPanel(new BorderLayout());
        pnlTotalPie.setBackground(COLOR_TOTAL_BG);
        pnlTotalPie.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(2, 1, 1, 1, COLOR_PRIMARIO),
                BorderFactory.createEmptyBorder(7, 12, 7, 12)));
        lblTotalPie = new JLabel("TOTALES: 0 productos  |  0 unidades  |  $ 0.00  |  Bs. 0.00  |  0.00%");
        lblTotalPie.setFont(new Font("Segoe UI", Font.BOLD, 12));
        lblTotalPie.setForeground(COLOR_PRIMARIO);
        pnlTotalPie.add(lblTotalPie, BorderLayout.CENTER);
        pnlTabla.add(pnlTotalPie, BorderLayout.SOUTH);

        cuerpo.add(pnlTabla, BorderLayout.CENTER);
        add(cuerpo, BorderLayout.CENTER);

        // Pie de diálogo
        JPanel pie = new JPanel(new BorderLayout());
        pie.setBackground(COLOR_FONDO);
        pie.setBorder(BorderFactory.createEmptyBorder(4, 12, 10, 12));

        lblEstadoCarga = new JLabel("Listo");
        lblEstadoCarga.setFont(new Font("Segoe UI", Font.ITALIC, 11));
        lblEstadoCarga.setForeground(new Color(71, 85, 105));

        JPanel botonesPie = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        botonesPie.setOpaque(false);
        btnExportarPdf = crearBoton("Exportar PDF", COLOR_ROJO);
        btnExportarPdf.addActionListener(e -> exportarPdfAsync());
        btnExportarCsv = crearBoton("Exportar CSV", COLOR_ACENTO);
        btnExportarCsv.addActionListener(e -> exportarCsvAsync());
        btnCerrar = crearBoton("Cerrar", new Color(71, 85, 105));
        btnCerrar.addActionListener(e -> dispose());

        botonesPie.add(btnExportarPdf);
        botonesPie.add(btnExportarCsv);
        botonesPie.add(btnCerrar);

        pie.add(lblEstadoCarga, BorderLayout.WEST);
        pie.add(botonesPie, BorderLayout.EAST);
        add(pie, BorderLayout.SOUTH);
    }

    private void aplicarPeriodoSeleccionado(boolean actualizarSpinners) {
        PeriodoConsultaVentas p = (PeriodoConsultaVentas) cmbPeriodo.getSelectedItem();
        if (p == null) {
            p = PeriodoConsultaVentas.HOY;
        }
        boolean personalizado = p == PeriodoConsultaVentas.PERSONALIZADO;
        lblDesde.setVisible(personalizado);
        spnDesde.setVisible(personalizado);
        lblHasta.setVisible(personalizado);
        spnHasta.setVisible(personalizado);

        if (!personalizado) {
            PeriodoConsultaVentas.RangoFechas r = p.rango(LocalDate.now());
            desdeActual = r.desde();
            hastaActual = r.hasta();
            if (actualizarSpinners) {
                spnDesde.setValue(Date.valueOf(desdeActual));
                spnHasta.setValue(Date.valueOf(hastaActual));
            }
        }
        revalidate();
    }

    private LocalDate leerFechaSpinner(JSpinner spn) {
        Object v = spn.getValue();
        if (v instanceof java.util.Date d) {
            return d.toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
        }
        return LocalDate.now();
    }

    private void cargarDatosAsync() {
        PeriodoConsultaVentas periodo = (PeriodoConsultaVentas) cmbPeriodo.getSelectedItem();
        if (periodo == PeriodoConsultaVentas.PERSONALIZADO) {
            desdeActual = leerFechaSpinner(spnDesde);
            hastaActual = leerFechaSpinner(spnHasta);
        } else if (periodo != null) {
            PeriodoConsultaVentas.RangoFechas r = periodo.rango(LocalDate.now());
            desdeActual = r.desde();
            hastaActual = r.hasta();
        }
        if (hastaActual.isBefore(desdeActual)) {
            JOptionPane.showMessageDialog(this,
                    "La fecha 'Hasta' no puede ser anterior a 'Desde'.",
                    "Rango inválido", JOptionPane.WARNING_MESSAGE);
            return;
        }

        final LocalDate fDesde = desdeActual;
        final LocalDate fHasta = hastaActual;
        final boolean soloStock = chkSoloStock.isSelected();
        final long version = ++versionConsulta;

        setCargando(true, "Consultando ventas de " + fDesde + " al " + fHasta + "...");
        new SwingWorker<List<ItemVentaProductoDto>, Void>() {
            @Override
            protected List<ItemVentaProductoDto> doInBackground() throws Exception {
                return obtenerVentasBackendOLocal(fDesde, fHasta, soloStock);
            }

            @Override
            protected void done() {
                if (version != versionConsulta) {
                    return;
                }
                setCargando(false, "Listo (" + fDesde + " al " + fHasta + ")");
                try {
                    poblarTabla(get());
                } catch (Exception ex) {
                    Throwable causa = ex.getCause() != null ? ex.getCause() : ex;
                    JOptionPane.showMessageDialog(DialogoVentasPorProducto.this,
                            "No se pudieron cargar las ventas por producto:\n" + causa.getMessage(),
                            "Error de consulta", JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    private List<ItemVentaProductoDto> obtenerVentasBackendOLocal(
            LocalDate desde, LocalDate hasta, boolean soloControlStock) throws SQLException {
        if (adaptadorOperacionHttp != null) {
            return adaptadorOperacionHttp.listarVentasPorProducto(desde, hasta, soloControlStock);
        }
        String filtroStock = soloControlStock ? "  AND COALESCE(pl.controla_stock, 0) = 1\n" : "";
        String sql = """
                SELECT dp.nombre AS nombre,
                       COALESCE(cat.nombre, 'Sin categoría') AS categoria_nombre,
                       COALESCE(SUM(dp.cantidad), 0) AS cantidad,
                       COALESCE(SUM(ROUND(dp.precio * dp.cantidad, 2)), 0) AS total_usd,
                       COALESCE(SUM(ROUND(dp.precio * dp.cantidad * COALESCE(NULLIF(p.tasa_cambio, 0), 0), 2)), 0) AS total_bs,
                       COALESCE(MAX(pl.controla_stock), 0) AS controla_stock
                FROM detalle_pedidos dp
                INNER JOIN pedidos p ON p.id = dp.id_pedido
                LEFT JOIN platos pl ON pl.id = dp.id_plato
                LEFT JOIN (
                    SELECT pc.nombre_clave, MIN(c.nombre) AS nombre
                    FROM plato_categoria pc
                    INNER JOIN categorias c ON c.id = pc.id_categoria
                    GROUP BY pc.nombre_clave
                ) cat ON cat.nombre_clave = dp.nombre_clave
                WHERE p.estado = 'FINALIZADO'
                  AND DATE(COALESCE(p.cerrada_en, p.fecha)) BETWEEN ? AND ?
                """ + filtroStock + """
                GROUP BY dp.nombre, cat.nombre
                ORDER BY cantidad DESC, total_usd DESC, dp.nombre ASC
                """;
        List<ItemVentaProductoDto> salida = new ArrayList<>();
        try (Connection con = new Conexion().getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setDate(1, Date.valueOf(desde));
            ps.setDate(2, Date.valueOf(hasta));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    salida.add(new ItemVentaProductoDto(
                            rs.getString("nombre"),
                            rs.getString("categoria_nombre"),
                            rs.getInt("cantidad"),
                            rs.getBigDecimal("total_usd"),
                            rs.getBigDecimal("total_bs"),
                            rs.getInt("controla_stock") == 1
                    ));
                }
            }
        }
        return salida;
    }

    private void poblarTabla(List<ItemVentaProductoDto> items) {
        this.itemsActuales = items != null ? List.copyOf(items) : List.of();
        modelo.setRowCount(0);

        BigDecimal totalUsd = itemsActuales.stream()
                .map(ItemVentaProductoDto::totalUsd)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        for (ItemVentaProductoDto it : itemsActuales) {
            BigDecimal pct = totalUsd.signum() > 0
                    ? it.totalUsd().multiply(BigDecimal.valueOf(100))
                            .divide(totalUsd, 2, RoundingMode.HALF_UP)
                    : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
            modelo.addRow(new Object[]{
                    it.nombre(),
                    it.categoriaNombre(),
                    it.cantidad(),
                    it.totalUsd(),
                    it.totalBs(),
                    pct
            });
        }
        aplicarFiltroLocal();
    }

    private void aplicarFiltroLocal() {
        String q = txtBuscar != null ? txtBuscar.getText().trim() : "";
        if (q.isEmpty()) {
            sorter.setRowFilter(null);
        } else {
            sorter.setRowFilter(RowFilter.regexFilter("(?i)" + Pattern.quote(q), 0, 1));
        }
        actualizarTotalesVisibles();
    }

    private void actualizarTotalesVisibles() {
        int filas = tabla.getRowCount();
        int unidades = 0;
        BigDecimal sumUsd = BigDecimal.ZERO;
        BigDecimal sumBs = BigDecimal.ZERO;
        for (int r = 0; r < filas; r++) {
            int m = tabla.convertRowIndexToModel(r);
            unidades += ((Number) modelo.getValueAt(m, 2)).intValue();
            sumUsd = sumUsd.add((BigDecimal) modelo.getValueAt(m, 3));
            sumBs = sumBs.add((BigDecimal) modelo.getValueAt(m, 4));
        }
        BigDecimal totalGeneralUsd = itemsActuales.stream()
                .map(ItemVentaProductoDto::totalUsd)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        String pctStr = totalGeneralUsd.signum() > 0
                ? sumUsd.multiply(BigDecimal.valueOf(100))
                        .divide(totalGeneralUsd, 2, RoundingMode.HALF_UP).toPlainString() + "%"
                : "0.00%";

        lblKpiProductos.setText(String.valueOf(filas));
        lblKpiUnidades.setText(String.valueOf(unidades));
        lblKpiUsd.setText("$ " + fmt(sumUsd));
        lblKpiBs.setText("Bs. " + fmt(sumBs));
        lblResumen.setText(String.format("Productos: %d  |  Unidades: %d  |  USD: $ %s  |  Bs.: %s",
                filas, unidades, fmt(sumUsd), fmt(sumBs)));
        lblTotalPie.setText(String.format(
                "TOTALES: %d productos  |  %d unidades  |  $ %s  |  Bs. %s  |  %s",
                filas, unidades, fmt(sumUsd), fmt(sumBs), pctStr));
    }

    private List<ItemVentaProductoDto> itemsVisiblesSnapshot() {
        List<ItemVentaProductoDto> visibles = new ArrayList<>(tabla.getRowCount());
        for (int r = 0; r < tabla.getRowCount(); r++) {
            int m = tabla.convertRowIndexToModel(r);
            String nombre = String.valueOf(modelo.getValueAt(m, 0));
            String cat = String.valueOf(modelo.getValueAt(m, 1));
            int cant = ((Number) modelo.getValueAt(m, 2)).intValue();
            BigDecimal usd = (BigDecimal) modelo.getValueAt(m, 3);
            BigDecimal bs = (BigDecimal) modelo.getValueAt(m, 4);
            visibles.add(new ItemVentaProductoDto(nombre, cat, cant, usd, bs, chkSoloStock.isSelected()));
        }
        return visibles;
    }

    private void exportarPdfAsync() {
        final List<ItemVentaProductoDto> snapshot = itemsVisiblesSnapshot();
        final String etiqueta = String.valueOf(cmbPeriodo.getSelectedItem());
        final LocalDate fDesde = desdeActual;
        final LocalDate fHasta = hastaActual;
        final boolean soloStock = chkSoloStock.isSelected();
        setCargando(true, "Generando PDF de ventas por producto...");
        new SwingWorker<Path, Void>() {
            @Override
            protected Path doInBackground() throws Exception {
                Config cfg = new Config();
                cfg.setNombre("Restaurante 2026");
                Path pdf = new GeneradorPdfReportesOperativos()
                        .generarVentasPorProducto(snapshot, etiqueta, fDesde, fHasta, soloStock, cfg, usuarioActual);
                ServicioImpresionTicket.abrirVisor(pdf);
                return pdf;
            }

            @Override
            protected void done() {
                setCargando(false, "Listo");
                try {
                    Path archivo = get();
                    JOptionPane.showMessageDialog(DialogoVentasPorProducto.this,
                            "PDF generado en:\n" + archivo.toAbsolutePath(),
                            "PDF generado", JOptionPane.INFORMATION_MESSAGE);
                } catch (Exception ex) {
                    Throwable causa = ex.getCause() != null ? ex.getCause() : ex;
                    JOptionPane.showMessageDialog(DialogoVentasPorProducto.this,
                            "No se pudo generar el PDF:\n" + causa.getMessage(),
                            "Error PDF", JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    private void exportarCsvAsync() {
        final List<ItemVentaProductoDto> snapshot = itemsVisiblesSnapshot();
        final String etiqueta = String.valueOf(cmbPeriodo.getSelectedItem());
        final LocalDate fDesde = desdeActual;
        final LocalDate fHasta = hastaActual;
        final boolean soloStock = chkSoloStock.isSelected();
        setCargando(true, "Generando CSV de ventas por producto...");
        new SwingWorker<Path, Void>() {
            @Override
            protected Path doInBackground() {
                return new GeneradorPdfReportesOperativos()
                        .generarVentasPorProductoCsv(snapshot, etiqueta, fDesde, fHasta, soloStock);
            }

            @Override
            protected void done() {
                setCargando(false, "Listo");
                try {
                    Path archivo = get();
                    JOptionPane.showMessageDialog(DialogoVentasPorProducto.this,
                            "CSV generado en:\n" + archivo.toAbsolutePath(),
                            "CSV generado", JOptionPane.INFORMATION_MESSAGE);
                } catch (Exception ex) {
                    Throwable causa = ex.getCause() != null ? ex.getCause() : ex;
                    JOptionPane.showMessageDialog(DialogoVentasPorProducto.this,
                            "No se pudo generar el CSV:\n" + causa.getMessage(),
                            "Error CSV", JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    private void setCargando(boolean cargando, String msg) {
        lblEstadoCarga.setText(msg);
        btnActualizar.setEnabled(!cargando);
        btnExportarPdf.setEnabled(!cargando);
        btnExportarCsv.setEnabled(!cargando);
    }

    private static JSpinner crearSpinnerFecha(LocalDate fecha) {
        SpinnerDateModel model = new SpinnerDateModel(Date.valueOf(fecha), null, null, java.util.Calendar.DAY_OF_MONTH);
        JSpinner spn = new JSpinner(model);
        spn.setEditor(new JSpinner.DateEditor(spn, "yyyy-MM-dd"));
        spn.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        return spn;
    }

    private static JPanel crearCardKpi(String titulo, JLabel lblValor, Color color) {
        JPanel card = new JPanel(new BorderLayout(0, 2));
        card.setBackground(Color.WHITE);
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(226, 232, 240)),
                BorderFactory.createEmptyBorder(8, 10, 8, 10)));
        JLabel lblTit = new JLabel(titulo, SwingConstants.CENTER);
        lblTit.setFont(new Font("Segoe UI", Font.BOLD, 10));
        lblTit.setForeground(new Color(100, 116, 139));
        lblValor.setFont(new Font("Segoe UI", Font.BOLD, 16));
        lblValor.setForeground(color);
        card.add(lblTit, BorderLayout.NORTH);
        card.add(lblValor, BorderLayout.CENTER);
        return card;
    }

    private static JButton crearBoton(String texto, Color fondo) {
        JButton b = new JButton(texto);
        b.setBackground(fondo);
        b.setForeground(Color.WHITE);
        b.setFont(new Font("Segoe UI", Font.BOLD, 12));
        b.setFocusPainted(false);
        b.setBorder(BorderFactory.createEmptyBorder(6, 12, 6, 12));
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return b;
    }

    private static String fmt(BigDecimal v) {
        return (v != null ? v : BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static final class RendererVentas extends DefaultTableCellRenderer {
        @Override
        public java.awt.Component getTableCellRendererComponent(
                JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
            Object texto = value;
            if (column == 3 && value instanceof BigDecimal bd) {
                texto = "$ " + fmt(bd);
            } else if (column == 4 && value instanceof BigDecimal bd) {
                texto = "Bs. " + fmt(bd);
            } else if (column == 5 && value instanceof BigDecimal bd) {
                texto = fmt(bd) + "%";
            }
            java.awt.Component c = super.getTableCellRendererComponent(
                    table, texto, isSelected, hasFocus, row, column);
            setHorizontalAlignment(switch (column) {
                case 2 -> SwingConstants.CENTER;
                case 3, 4, 5 -> SwingConstants.RIGHT;
                default -> SwingConstants.LEFT;
            });
            setFont(getFont().deriveFont((column == 0 || column == 2) ? Font.BOLD : Font.PLAIN));
            if (!isSelected) {
                c.setBackground(row % 2 == 1 ? COLOR_ZEBRA : Color.WHITE);
                c.setForeground(COLOR_PRIMARIO);
            }
            return c;
        }
    }
}
