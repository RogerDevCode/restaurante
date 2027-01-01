package com.restaurante.instalador;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JRadioButton;
import javax.swing.JTextField;
import javax.swing.JToggleButton;
import javax.swing.SwingConstants;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;

/**
 * Paso 2 de 3 (solo instalación nueva):
 * Tipo de instalación (Producción / Demo), licencia obligatoria en Producción,
 * nombre del restaurante y prueba de conexión a MySQL.
 */
public class PanelConfiguracionNueva extends JPanel {

    private static final Color FONDO_LIENZO = new Color(244, 246, 249);
    private static final Color BORDE_CARD = new Color(220, 226, 234);
    private static final Color TEAL_ACCION = new Color(0, 105, 107);
    private static final Color TEAL_CLARO = new Color(230, 242, 244);
    private static final Color TEXTO_PRIMARIO = new Color(24, 34, 48);
    private static final Color TEXTO_SECUNDARIO = new Color(71, 85, 105);

    private static final Color OK_BG = new Color(232, 245, 233);
    private static final Color OK_FG = new Color(27, 94, 32);
    private static final Color ERR_BG = new Color(255, 235, 238);
    private static final Color ERR_FG = new Color(183, 28, 28);
    private static final Color DEMO_BG = new Color(255, 248, 225);
    private static final Color DEMO_FG = new Color(138, 75, 8);
    private static final Color DEMO_BORDE = new Color(217, 119, 6);

    private final Runnable onCambioValidacion;

    private ModoInstalacion modo = ModoInstalacion.PRODUCCION;
    private DatosLicencia licenciaActual;
    private java.nio.file.Path rutaLicenciaSeleccionada;
    private ResultadoPruebaMysql pruebaMysqlActual;
    private AccionBdExistente accionBdExistente = AccionBdExistente.PENDIENTE;

    private JToggleButton btnProduccion;
    private JToggleButton btnDemo;
    private JPanel bannerDemo;

    private CardLayout cardsModo;
    private JPanel panelDetalleModo;
    private JPanel cardProduccion;
    private JPanel cardDemo;

    private JButton btnSeleccionarLicencia;
    private JLabel lblEstadoLicencia;
    private JTextField txtNombreRestaurante;
    private JTextField txtRif;

    private JTextField txtHost;
    private JTextField txtPuerto;
    private JTextField txtBaseDatos;
    private JTextField txtUsuarioMysql;
    private JPasswordField txtClaveMysql;
    private JButton btnProbarMysql;
    private JLabel lblEstadoMysql;

    private JPanel panelBdExistente;
    private ButtonGroup grupoBdExistente;
    private JRadioButton rbMantenerBd;
    private JRadioButton rbRespaldarReiniciarBd;
    private JCheckBox chkConfirmarReinicioBd;

    private JLabel lblResumenValidacion;
    private JButton btnMasContenidoAbajo;
    private javax.swing.JScrollPane scrollPaso2;

    public PanelConfiguracionNueva(Runnable onCambioValidacion) {
        this.onCambioValidacion = onCambioValidacion != null ? onCambioValidacion : () -> {};
        setBackground(FONDO_LIENZO);
        setLayout(new BorderLayout(0, 10));
        setBorder(BorderFactory.createEmptyBorder(14, 26, 12, 26));

        JPanel arriba = new JPanel();
        arriba.setOpaque(false);
        arriba.setLayout(new BoxLayout(arriba, BoxLayout.Y_AXIS));
        arriba.add(crearSelectorModo());
        arriba.add(Box.createVerticalStrut(8));
        bannerDemo = crearBannerDemo();
        bannerDemo.setVisible(false);
        arriba.add(bannerDemo);
        add(arriba, BorderLayout.NORTH);

        JPanel centro = new JPanel();
        centro.setOpaque(false);
        centro.setLayout(new BoxLayout(centro, BoxLayout.Y_AXIS));

        cardsModo = new CardLayout();
        panelDetalleModo = new JPanel(cardsModo) {
            @Override
            public Dimension getPreferredSize() {
                JPanel activa = (modo == ModoInstalacion.DEMO) ? cardDemo : cardProduccion;
                return activa != null ? activa.getPreferredSize() : super.getPreferredSize();
            }
        };
        panelDetalleModo.setOpaque(false);
        cardProduccion = crearCardProduccion();
        cardDemo = crearCardDemo();
        panelDetalleModo.add(cardProduccion, ModoInstalacion.PRODUCCION.name());
        panelDetalleModo.add(cardDemo, ModoInstalacion.DEMO.name());

        JPanel cardMysql = crearCardMysql();
        centro.add(panelDetalleModo);
        centro.add(Box.createVerticalStrut(8));
        centro.add(cardMysql);

        JPanel anclaArriba = new JPanel(new BorderLayout());
        anclaArriba.setOpaque(false);
        anclaArriba.add(centro, BorderLayout.NORTH);

        scrollPaso2 = new javax.swing.JScrollPane(anclaArriba);
        scrollPaso2.setBorder(null);
        scrollPaso2.setOpaque(false);
        scrollPaso2.getViewport().setOpaque(false);
        scrollPaso2.setHorizontalScrollBarPolicy(javax.swing.JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scrollPaso2.getVerticalScrollBar().setUnitIncrement(16);
        scrollPaso2.getVerticalScrollBar().addAdjustmentListener(e -> actualizarIndicadorMasContenido());
        scrollPaso2.getViewport().addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override
            public void componentResized(java.awt.event.ComponentEvent e) {
                actualizarIndicadorMasContenido();
            }
        });
        add(scrollPaso2, BorderLayout.CENTER);

        JPanel filaSur = new JPanel(new BorderLayout(8, 0));
        filaSur.setOpaque(false);

        lblResumenValidacion = new JLabel(" ");
        lblResumenValidacion.setFont(new Font("SansSerif", Font.BOLD, 12));
        lblResumenValidacion.setBorder(BorderFactory.createEmptyBorder(2, 2, 0, 2));
        filaSur.add(lblResumenValidacion, BorderLayout.CENTER);

        btnMasContenidoAbajo = new JButton("↓ Más abajo");
        btnMasContenidoAbajo.setFont(new Font("SansSerif", Font.BOLD, 11));
        btnMasContenidoAbajo.setForeground(TEAL_ACCION);
        btnMasContenidoAbajo.setBackground(TEAL_CLARO);
        btnMasContenidoAbajo.setOpaque(true);
        btnMasContenidoAbajo.setFocusPainted(false);
        btnMasContenidoAbajo.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(TEAL_ACCION, 1),
                BorderFactory.createEmptyBorder(2, 10, 2, 10)
        ));
        btnMasContenidoAbajo.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btnMasContenidoAbajo.setToolTipText("Hay más contenido hacia abajo. Clic para bajar.");
        btnMasContenidoAbajo.getAccessibleContext().setAccessibleName("Bajar para ver más contenido");
        btnMasContenidoAbajo.setVisible(false);
        btnMasContenidoAbajo.addActionListener(e -> desplazarScrollAlFinal());
        filaSur.add(btnMasContenidoAbajo, BorderLayout.EAST);

        add(filaSur, BorderLayout.SOUTH);

        actualizarEstilosModo();
        notificarCambio();
    }

    private JPanel crearSelectorModo() {
        JPanel wrap = new JPanel(new BorderLayout(0, 6));
        wrap.setOpaque(false);

        JLabel titulo = new JLabel("Tipo de instalación");
        titulo.setFont(new Font("SansSerif", Font.BOLD, 14));
        titulo.setForeground(TEXTO_PRIMARIO);
        wrap.add(titulo, BorderLayout.NORTH);

        JPanel grid = new JPanel(new GridLayout(1, 2, 10, 0));
        grid.setOpaque(false);

        btnProduccion = crearToggleModo(
                "<html><b>Producción (Uso real)</b><br><span style='font-size:10px;color:#475569;'>BD limpia · requiere licencia.lic</span></html>");
        btnDemo = crearToggleModo(
                "<html><b>Demo (Datos de prueba)</b><br><span style='font-size:10px;color:#475569;'>90 platos + 7 días · licencia demo</span></html>");

        ButtonGroup grupo = new ButtonGroup();
        grupo.add(btnProduccion);
        grupo.add(btnDemo);
        btnProduccion.setSelected(true);

        btnProduccion.addActionListener(e -> seleccionarModo(ModoInstalacion.PRODUCCION));
        btnDemo.addActionListener(e -> seleccionarModo(ModoInstalacion.DEMO));

        grid.add(btnProduccion);
        grid.add(btnDemo);
        wrap.add(grid, BorderLayout.CENTER);
        return wrap;
    }

    private static JToggleButton crearToggleModo(String html) {
        JToggleButton b = new JToggleButton(html);
        b.setHorizontalAlignment(SwingConstants.LEFT);
        b.setContentAreaFilled(false);
        b.setOpaque(true);
        b.setFocusPainted(false);
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.setPreferredSize(new Dimension(200, 52));
        b.setFont(new Font("SansSerif", Font.PLAIN, 12));
        return b;
    }

    private JPanel crearBannerDemo() {
        JPanel p = new JPanel(new BorderLayout());
        p.setBackground(DEMO_BG);
        p.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 4, 0, 0, DEMO_BORDE),
                BorderFactory.createEmptyBorder(7, 12, 7, 12)
        ));
        JLabel lbl = new JLabel("MODO DEMOSTRACIÓN — Se instalará con datos de ejemplo y licencia_demo.lic.");
        lbl.setFont(new Font("SansSerif", Font.BOLD, 12));
        lbl.setForeground(DEMO_FG);
        p.add(lbl, BorderLayout.CENTER);
        p.setMaximumSize(new Dimension(Integer.MAX_VALUE, 36));
        return p;
    }

    private JPanel crearCardProduccion() {
        JPanel card = crearCardBaseCompacta("Licencia y datos del restaurante");
        JPanel body = new JPanel(new GridBagLayout());
        body.setOpaque(false);
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(4, 0, 4, 8);
        g.fill = GridBagConstraints.HORIZONTAL;
        g.anchor = GridBagConstraints.WEST;

        // Fila licencia
        g.gridx = 0; g.gridy = 0; g.weightx = 0;
        btnSeleccionarLicencia = new JButton("Seleccionar licencia.lic…");
        btnSeleccionarLicencia.setFont(new Font("SansSerif", Font.BOLD, 12));
        btnSeleccionarLicencia.setBackground(TEAL_CLARO);
        btnSeleccionarLicencia.setForeground(TEAL_ACCION);
        btnSeleccionarLicencia.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(TEAL_ACCION, 1),
                BorderFactory.createEmptyBorder(6, 12, 6, 12)
        ));
        btnSeleccionarLicencia.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        body.add(btnSeleccionarLicencia, g);

        g.gridx = 1; g.weightx = 1; g.insets = new Insets(4, 4, 4, 0);
        lblEstadoLicencia = new JLabel("Obligatoria · aún no seleccionada");
        lblEstadoLicencia.setFont(new Font("SansSerif", Font.BOLD, 12));
        lblEstadoLicencia.setForeground(ERR_FG);
        body.add(lblEstadoLicencia, g);

        // Nombre
        g.gridx = 0; g.gridy = 1; g.weightx = 0; g.insets = new Insets(6, 0, 3, 8);
        JLabel lblNombre = new JLabel("Nombre / Razón social:");
        lblNombre.setFont(new Font("SansSerif", Font.PLAIN, 12));
        lblNombre.setForeground(TEXTO_PRIMARIO);
        body.add(lblNombre, g);

        g.gridx = 1; g.weightx = 1; g.insets = new Insets(6, 4, 3, 0);
        txtNombreRestaurante = new JTextField();
        txtNombreRestaurante.setFont(new Font("SansSerif", Font.PLAIN, 12));
        txtNombreRestaurante.getDocument().addDocumentListener(simpleListener(this::notificarCambio));
        body.add(txtNombreRestaurante, g);

        // RIF
        g.gridx = 0; g.gridy = 2; g.weightx = 0; g.insets = new Insets(3, 0, 3, 8);
        JLabel lblRif = new JLabel("RIF / ID fiscal:");
        lblRif.setFont(new Font("SansSerif", Font.PLAIN, 12));
        lblRif.setForeground(TEXTO_PRIMARIO);
        body.add(lblRif, g);

        g.gridx = 1; g.weightx = 1; g.insets = new Insets(3, 4, 3, 0);
        txtRif = new JTextField();
        txtRif.setFont(new Font("SansSerif", Font.PLAIN, 12));
        txtRif.getDocument().addDocumentListener(simpleListener(this::notificarCambio));
        body.add(txtRif, g);

        // Nota admin/admin
        g.gridx = 0; g.gridy = 3; g.gridwidth = 2; g.insets = new Insets(6, 0, 0, 0);
        JLabel notaAdmin = new JLabel("Acceso inicial: usuario admin / clave admin (cámbiela luego dentro de Config).");
        notaAdmin.setFont(new Font("SansSerif", Font.PLAIN, 11));
        notaAdmin.setForeground(TEXTO_SECUNDARIO);
        body.add(notaAdmin, g);

        card.add(body, BorderLayout.CENTER);
        return card;
    }

    private JPanel crearCardDemo() {
        JPanel card = crearCardBaseCompacta("Configuración automática de demostración");
        JPanel body = new JPanel();
        body.setOpaque(false);
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));

        String[] lineas = {
                "• Licencia: se copia automáticamente licencia_demo.lic → licencia.lic.",
                "• Catálogo: 90 platos + 7 días de ventas simuladas (BD-con-platos.sql).",
                "• Nombre: «Restaurante Demo» (editable luego dentro del sistema).",
                "• Usuarios listos: admin / admin · cajero / cajero · mesonero / mesonero · cocina / cocina."
        };
        for (String l : lineas) {
            JLabel lbl = new JLabel(l);
            lbl.setFont(new Font("SansSerif", Font.PLAIN, 12));
            lbl.setForeground(TEXTO_PRIMARIO);
            lbl.setBorder(BorderFactory.createEmptyBorder(1, 0, 1, 0));
            body.add(lbl);
        }

        card.add(body, BorderLayout.CENTER);
        return card;
    }

    private JPanel crearCardMysql() {
        JPanel card = crearCardBaseCompacta("Conexión a MySQL local");
        JPanel body = new JPanel(new GridBagLayout());
        body.setOpaque(false);
        GridBagConstraints g = new GridBagConstraints();
        g.fill = GridBagConstraints.HORIZONTAL;
        g.anchor = GridBagConstraints.WEST;
        g.insets = new Insets(3, 0, 3, 8);

        txtHost = new JTextField("127.0.0.1");
        txtPuerto = new JTextField("3306");
        txtBaseDatos = new JTextField("restaurante");
        txtUsuarioMysql = new JTextField("root");
        txtClaveMysql = new JPasswordField();

        // Fila 1: Host / Puerto / BD
        g.gridy = 0; g.gridx = 0; g.weightx = 0; body.add(label("Host:"), g);
        g.gridx = 1; g.weightx = 0.45; body.add(txtHost, g);
        g.gridx = 2; g.weightx = 0; body.add(label("Puerto:"), g);
        g.gridx = 3; g.weightx = 0.18; body.add(txtPuerto, g);
        g.gridx = 4; g.weightx = 0; body.add(label("BD:"), g);
        g.gridx = 5; g.weightx = 0.37; g.insets = new Insets(3, 0, 3, 0); body.add(txtBaseDatos, g);

        // Fila 2: Usuario / Clave / Probar
        g.gridy = 1; g.insets = new Insets(6, 0, 3, 8);
        g.gridx = 0; g.weightx = 0; body.add(label("Usuario:"), g);
        g.gridx = 1; g.weightx = 0.45; body.add(txtUsuarioMysql, g);
        g.gridx = 2; g.weightx = 0; body.add(label("Clave:"), g);
        g.gridx = 3; g.weightx = 0.35; body.add(txtClaveMysql, g);

        g.gridx = 4; g.gridwidth = 2; g.weightx = 0; g.insets = new Insets(6, 0, 3, 0);
        btnProbarMysql = new JButton("Probar conexión");
        btnProbarMysql.setFont(new Font("SansSerif", Font.BOLD, 12));
        btnProbarMysql.setBackground(Color.WHITE);
        btnProbarMysql.setForeground(TEAL_ACCION);
        btnProbarMysql.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(TEAL_ACCION, 1),
                BorderFactory.createEmptyBorder(5, 12, 5, 12)
        ));
        btnProbarMysql.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        body.add(btnProbarMysql, g);

        // Estado prueba
        g.gridy = 2; g.gridx = 0; g.gridwidth = 6; g.insets = new Insets(4, 0, 0, 0);
        lblEstadoMysql = new JLabel("Pendiente: pulse «Probar conexión» para verificar credenciales y que la BD esté vacía.");
        lblEstadoMysql.setFont(new Font("SansSerif", Font.PLAIN, 12));
        lblEstadoMysql.setForeground(TEXTO_SECUNDARIO);
        body.add(lblEstadoMysql, g);

        // Panel condicional cuando la BD ya existe con datos
        panelBdExistente = crearPanelBdExistente();
        panelBdExistente.setVisible(false);
        g.gridy = 3; g.gridx = 0; g.gridwidth = 6; g.insets = new Insets(8, 0, 0, 0);
        body.add(panelBdExistente, g);

        card.add(body, BorderLayout.CENTER);
        return card;
    }

    private JPanel crearPanelBdExistente() {
        JPanel p = new JPanel();
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setBackground(ERR_BG);
        p.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 4, 0, 0, ERR_FG),
                BorderFactory.createEmptyBorder(8, 12, 8, 12)
        ));

        JLabel titulo = new JLabel("La base de datos ya contiene registros. ¿Qué desea hacer?");
        titulo.setFont(new Font("SansSerif", Font.BOLD, 12));
        titulo.setForeground(ERR_FG);
        p.add(titulo);

        rbMantenerBd = new JRadioButton("Mantener la base de datos actual y abortar (no se modifica nada)");
        rbMantenerBd.setOpaque(false);
        rbMantenerBd.setFont(new Font("SansSerif", Font.PLAIN, 12));
        rbMantenerBd.setForeground(TEXTO_PRIMARIO);
        rbMantenerBd.addActionListener(e -> seleccionarAccionBdExistente(AccionBdExistente.MANTENER_Y_ABORTAR));

        rbRespaldarReiniciarBd = new JRadioButton("Respaldar BD actual (.sql verificado), borrarla y comenzar desde cero");
        rbRespaldarReiniciarBd.setOpaque(false);
        rbRespaldarReiniciarBd.setFont(new Font("SansSerif", Font.PLAIN, 12));
        rbRespaldarReiniciarBd.setForeground(TEXTO_PRIMARIO);
        rbRespaldarReiniciarBd.addActionListener(e -> seleccionarAccionBdExistente(AccionBdExistente.RESPALDAR_Y_REINICIAR));

        grupoBdExistente = new ButtonGroup();
        grupoBdExistente.add(rbMantenerBd);
        grupoBdExistente.add(rbRespaldarReiniciarBd);

        p.add(Box.createVerticalStrut(3));
        p.add(rbMantenerBd);
        p.add(rbRespaldarReiniciarBd);

        chkConfirmarReinicioBd = new JCheckBox("<html>Confirmo respaldar y borrar la BD existente (si falla el respaldo, no se borra nada).</html>");
        chkConfirmarReinicioBd.setOpaque(false);
        chkConfirmarReinicioBd.setFont(new Font("SansSerif", Font.BOLD, 11));
        chkConfirmarReinicioBd.setForeground(DEMO_FG);
        chkConfirmarReinicioBd.setVisible(false);
        chkConfirmarReinicioBd.setBorder(BorderFactory.createEmptyBorder(2, 18, 0, 0));
        chkConfirmarReinicioBd.addActionListener(e -> notificarCambio());
        p.add(chkConfirmarReinicioBd);

        return p;
    }

    private static JPanel crearCardBase(String titulo) {
        JPanel card = new JPanel(new BorderLayout(0, 8));
        card.setBackground(Color.WHITE);
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDE_CARD, 1),
                BorderFactory.createEmptyBorder(11, 14, 11, 14)
        ));
        JLabel lbl = new JLabel(titulo);
        lbl.setFont(new Font("SansSerif", Font.BOLD, 13));
        lbl.setForeground(TEAL_ACCION);
        card.add(lbl, BorderLayout.NORTH);
        return card;
    }

    private static JPanel crearCardBaseCompacta(String titulo) {
        JPanel card = new JPanel(new BorderLayout(0, 6));
        card.setBackground(Color.WHITE);
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDE_CARD, 1),
                BorderFactory.createEmptyBorder(9, 14, 9, 14)
        ));
        JLabel lbl = new JLabel(titulo);
        lbl.setFont(new Font("SansSerif", Font.BOLD, 13));
        lbl.setForeground(TEAL_ACCION);
        card.add(lbl, BorderLayout.NORTH);
        return card;
    }

    private static JLabel label(String texto) {
        JLabel l = new JLabel(texto);
        l.setFont(new Font("SansSerif", Font.PLAIN, 12));
        l.setForeground(TEXTO_PRIMARIO);
        return l;
    }

    private static DocumentListener simpleListener(Runnable r) {
        return new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { r.run(); }
            @Override public void removeUpdate(DocumentEvent e) { r.run(); }
            @Override public void changedUpdate(DocumentEvent e) { r.run(); }
        };
    }

    public void seleccionarModo(ModoInstalacion nuevoModo) {
        this.modo = nuevoModo;
        btnProduccion.setSelected(nuevoModo == ModoInstalacion.PRODUCCION);
        btnDemo.setSelected(nuevoModo == ModoInstalacion.DEMO);
        bannerDemo.setVisible(nuevoModo == ModoInstalacion.DEMO);
        cardsModo.show(panelDetalleModo, nuevoModo.name());
        panelDetalleModo.revalidate();
        revalidate();
        actualizarEstilosModo();
        notificarCambio();
    }

    private void actualizarEstilosModo() {
        estilizarToggle(btnProduccion, modo == ModoInstalacion.PRODUCCION, TEAL_ACCION, TEAL_CLARO);
        estilizarToggle(btnDemo, modo == ModoInstalacion.DEMO, DEMO_BORDE, DEMO_BG);
    }

    private static void estilizarToggle(JToggleButton b, boolean activo, Color bordeActivo, Color fondoActivo) {
        b.setBackground(activo ? fondoActivo : Color.WHITE);
        b.setForeground(TEXTO_PRIMARIO);
        b.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(activo ? bordeActivo : BORDE_CARD, activo ? 2 : 1),
                BorderFactory.createEmptyBorder(6, 12, 6, 12)
        ));
    }

    public void aplicarLicencia(DatosLicencia licencia) {
        this.licenciaActual = licencia;
        if (licencia != null && licencia.valida()) {
            lblEstadoLicencia.setText("VÁLIDA · Vence " + licencia.vencimiento()
                    + " · " + (licencia.maxMesas() <= 0 ? "Mesas ilimitadas" : "Hasta " + licencia.maxMesas() + " mesas"));
            lblEstadoLicencia.setForeground(OK_FG);
            if (licencia.nombreEmpresa() != null && !licencia.nombreEmpresa().isBlank()) {
                txtNombreRestaurante.setText(licencia.nombreEmpresa());
            }
            if (licencia.rif() != null && !licencia.rif().isBlank()) {
                txtRif.setText(licencia.rif());
            }
        } else {
            String err = (licencia != null && licencia.mensajeError() != null)
                    ? licencia.mensajeError()
                    : "Obligatoria · aún no seleccionada";
            lblEstadoLicencia.setText(err);
            lblEstadoLicencia.setForeground(ERR_FG);
        }
        notificarCambio();
    }

    public void aplicarResultadoPruebaMysql(ResultadoPruebaMysql resultado) {
        this.pruebaMysqlActual = resultado;
        this.accionBdExistente = AccionBdExistente.PENDIENTE;
        if (grupoBdExistente != null) {
            grupoBdExistente.clearSelection();
        }
        if (chkConfirmarReinicioBd != null) {
            chkConfirmarReinicioBd.setSelected(false);
            chkConfirmarReinicioBd.setVisible(false);
        }

        if (resultado == null) {
            lblEstadoMysql.setText("Pendiente de probar conexión.");
            lblEstadoMysql.setForeground(TEXTO_SECUNDARIO);
            panelBdExistente.setVisible(false);
        } else if (resultado.ok() && !resultado.bdYaConDatos()) {
            lblEstadoMysql.setText("✓ " + resultado.mensaje());
            lblEstadoMysql.setForeground(OK_FG);
            panelBdExistente.setVisible(false);
        } else if (resultado.ok()) {
            lblEstadoMysql.setText("⚠ " + resultado.mensaje());
            lblEstadoMysql.setForeground(DEMO_FG);
            panelBdExistente.setVisible(true);
        } else {
            lblEstadoMysql.setText("✗ " + resultado.mensaje());
            lblEstadoMysql.setForeground(ERR_FG);
            panelBdExistente.setVisible(false);
        }
        revalidate();
        repaint();
        notificarCambio();
        if (resultado != null && resultado.ok() && resultado.bdYaConDatos()) {
            desplazarScrollAlFinal();
        }
    }

    public void seleccionarAccionBdExistente(AccionBdExistente accion) {
        this.accionBdExistente = accion != null ? accion : AccionBdExistente.PENDIENTE;
        if (rbMantenerBd != null) {
            rbMantenerBd.setSelected(this.accionBdExistente == AccionBdExistente.MANTENER_Y_ABORTAR);
        }
        if (rbRespaldarReiniciarBd != null) {
            rbRespaldarReiniciarBd.setSelected(this.accionBdExistente == AccionBdExistente.RESPALDAR_Y_REINICIAR);
        }
        if (chkConfirmarReinicioBd != null) {
            boolean mostrarCheck = this.accionBdExistente == AccionBdExistente.RESPALDAR_Y_REINICIAR;
            chkConfirmarReinicioBd.setVisible(mostrarCheck);
            if (!mostrarCheck) {
                chkConfirmarReinicioBd.setSelected(false);
            }
        }
        revalidate();
        repaint();
        notificarCambio();
        actualizarIndicadorMasContenido();
        if (this.accionBdExistente == AccionBdExistente.RESPALDAR_Y_REINICIAR) {
            desplazarScrollAlFinal();
        }
    }

    private void desplazarScrollAlFinal() {
        javax.swing.SwingUtilities.invokeLater(() -> {
            if (scrollPaso2 != null && scrollPaso2.getVerticalScrollBar() != null) {
                javax.swing.JScrollBar bar = scrollPaso2.getVerticalScrollBar();
                bar.setValue(bar.getMaximum());
                actualizarIndicadorMasContenido();
            }
        });
    }

    javax.swing.JScrollPane getScrollPaso2() {
        return scrollPaso2;
    }

    void actualizarIndicadorMasContenido() {
        if (btnMasContenidoAbajo == null || scrollPaso2 == null) {
            return;
        }
        javax.swing.JScrollBar bar = scrollPaso2.getVerticalScrollBar();
        boolean hayMasAbajo = bar.getMaximum() > bar.getVisibleAmount() + 2
                && (bar.getValue() + bar.getVisibleAmount()) < (bar.getMaximum() - 2);
        btnMasContenidoAbajo.setVisible(hayMasAbajo);
    }

    boolean esIndicadorMasContenidoVisible() {
        return btnMasContenidoAbajo != null && btnMasContenidoAbajo.isVisible();
    }

    public void marcarConfirmacionReinicioBd(boolean confirmado) {
        if (chkConfirmarReinicioBd != null) {
            chkConfirmarReinicioBd.setSelected(confirmado);
        }
        notificarCambio();
    }

    public boolean esPanelBdExistenteVisible() {
        return panelBdExistente != null && panelBdExistente.isVisible();
    }

    public AccionBdExistente getAccionBdExistente() {
        return accionBdExistente;
    }

    public ResultadoValidacionPaso2 validarActual() {
        return ValidadorPaso2.validar(
                modo,
                txtNombreRestaurante.getText(),
                txtRif.getText(),
                licenciaActual,
                pruebaMysqlActual,
                accionBdExistente,
                chkConfirmarReinicioBd != null && chkConfirmarReinicioBd.isSelected()
        );
    }

    private void notificarCambio() {
        ResultadoValidacionPaso2 v = validarActual();
        lblResumenValidacion.setText(v.resumenEstado());
        if (v.valido()) {
            lblResumenValidacion.setForeground(OK_FG);
        } else if (v.debeAbortarConservandoBd()) {
            lblResumenValidacion.setForeground(DEMO_FG);
        } else {
            lblResumenValidacion.setForeground(ERR_FG);
        }
        onCambioValidacion.run();
    }

    public ModoInstalacion getModo() {
        return modo;
    }

    public boolean esBannerDemoVisible() {
        return bannerDemo.isVisible();
    }

    public String getNombreRestaurante() {
        return modo == ModoInstalacion.DEMO ? "Restaurante Demo" : txtNombreRestaurante.getText().trim();
    }

    public String getRif() {
        return txtRif.getText().trim();
    }

    public JButton getBtnSeleccionarLicencia() {
        return btnSeleccionarLicencia;
    }

    public JButton getBtnProbarMysql() {
        return btnProbarMysql;
    }

    public String getHostMysql() {
        return txtHost.getText().trim();
    }

    public int getPuertoMysql() {
        try {
            return Integer.parseInt(txtPuerto.getText().trim());
        } catch (NumberFormatException ex) {
            return 3306;
        }
    }

    public String getBaseDatosMysql() {
        return txtBaseDatos.getText().trim();
    }

    public String getUsuarioMysql() {
        return txtUsuarioMysql.getText().trim();
    }

    public String getClaveMysql() {
        return new String(txtClaveMysql.getPassword());
    }

    public java.nio.file.Path getRutaLicenciaSeleccionada() {
        return rutaLicenciaSeleccionada;
    }

    public void conectarAccionesReales(java.nio.file.Path pathClavePublicaDer) {
        btnSeleccionarLicencia.addActionListener(e -> {
            javax.swing.JFileChooser fc = new javax.swing.JFileChooser();
            fc.setDialogTitle("Seleccionar archivo licencia.lic");
            fc.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter("Licencia CAPIP (*.lic)", "lic"));
            if (fc.showOpenDialog(this) == javax.swing.JFileChooser.APPROVE_OPTION) {
                java.nio.file.Path elegida = fc.getSelectedFile().toPath();
                DatosLicencia datos = ValidadorLicenciaLocal.validar(elegida, pathClavePublicaDer);
                this.rutaLicenciaSeleccionada = datos.valida() ? elegida : null;
                aplicarLicencia(datos);
            }
        });

        btnProbarMysql.addActionListener(e -> {
            btnProbarMysql.setEnabled(false);
            lblEstadoMysql.setText("Probando conexión a MySQL…");
            lblEstadoMysql.setForeground(TEXTO_SECUNDARIO);
            String host = getHostMysql();
            int puerto = getPuertoMysql();
            String bd = getBaseDatosMysql();
            String usr = getUsuarioMysql();
            String pwd = getClaveMysql();
            new javax.swing.SwingWorker<ResultadoPruebaMysql, Void>() {
                @Override
                protected ResultadoPruebaMysql doInBackground() {
                    return ProbadorMysqlJdbc.probar(host, puerto, bd, usr, pwd);
                }

                @Override
                protected void done() {
                    btnProbarMysql.setEnabled(true);
                    try {
                        aplicarResultadoPruebaMysql(get());
                    } catch (Exception ex) {
                        aplicarResultadoPruebaMysql(new ResultadoPruebaMysql(
                                false, false, "Error probando MySQL: " + ex.getMessage()));
                    }
                }
            }.execute();
        });
    }
}
