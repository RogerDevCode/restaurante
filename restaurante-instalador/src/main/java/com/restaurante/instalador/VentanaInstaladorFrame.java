package com.restaurante.instalador;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingConstants;
import javax.swing.WindowConstants;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.util.function.Supplier;

/**
 * Pantalla 1 del instalador: verificación automática del equipo y detección
 * del escenario (Instalación nueva, Actualización, Reparación o Bloqueo).
 */
public class VentanaInstaladorFrame extends JFrame {

    private static final Color TEAL_OSCURO = new Color(15, 61, 62);
    private static final Color TEAL_ACCION = new Color(0, 105, 107);
    private static final Color FONDO_LIENZO = new Color(244, 246, 249);
    private static final Color BORDE_CARD = new Color(220, 226, 234);
    private static final Color TEXTO_PRIMARIO = new Color(24, 34, 48);
    private static final Color TEXTO_SECUNDARIO = new Color(71, 85, 105);

    private static final Color OK_BG = new Color(232, 245, 233);
    private static final Color OK_FG = new Color(27, 94, 32);
    private static final Color WARN_BG = new Color(255, 248, 225);
    private static final Color WARN_FG = new Color(138, 75, 8);
    private static final Color ERR_BG = new Color(255, 235, 238);
    private static final Color ERR_FG = new Color(183, 28, 28);
    private static final Color INFO_BG = new Color(230, 242, 244);
    private static final Color INFO_FG = new Color(0, 77, 82);

    private final Supplier<ResultadoPrechequeo> proveedorChequeo;
    private java.util.function.Consumer<java.util.List<EtapaInstalacion>> ejecutorPaso3;
    private Runnable accionAbrirApp;
    private ResultadoPrechequeo resultadoActual;
    private int pasoActual = 1;
    private int pasoOrigenPaso3 = 1;

    private CardLayout cardsPasos;
    private JPanel panelPasos;
    private JLabel lblPaso;
    private PanelConfiguracionNueva panelPaso2;
    private PanelEjecucionInstalacion panelPaso3;

    private JPanel panelChequeos;
    private JPanel panelResumen;
    private JLabel lblTituloResumen;
    private JTextArea txtMensajeResumen;
    private JButton btnAtras;
    private JButton btnActualizarLicencia;
    private JButton btnReintentar;
    private JButton btnCancelar;
    private JButton btnPrincipal;
    private java.nio.file.Path rutaLicenciaActualizacion;
    private java.nio.file.Path pathClavePublicaDer;

    public VentanaInstaladorFrame(ResultadoPrechequeo inicial, Supplier<ResultadoPrechequeo> proveedorChequeo) {
        super("Restaurante 2026 — Asistente de Instalación");
        this.proveedorChequeo = proveedorChequeo;
        this.resultadoActual = inicial;

        setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        setSize(760, 700);
        setMinimumSize(new Dimension(680, 620));
        setLocationRelativeTo(null);
        construirInterfaz();
        aplicarResultado(inicial);
    }

    private void construirInterfaz() {
        JPanel raiz = new JPanel(new BorderLayout());
        raiz.setBackground(FONDO_LIENZO);

        cardsPasos = new CardLayout();
        panelPasos = new JPanel(cardsPasos);
        panelPasos.setOpaque(false);
        panelPasos.add(crearCuerpo(), "PASO1");
        panelPaso2 = new PanelConfiguracionNueva(this::actualizarEstadoBotonesPaso2);
        panelPasos.add(panelPaso2, "PASO2");
        panelPaso3 = new PanelEjecucionInstalacion(this::actualizarEstadoBotonesPaso3);
        panelPasos.add(panelPaso3, "PASO3");

        raiz.add(crearEncabezado(), BorderLayout.NORTH);
        raiz.add(panelPasos, BorderLayout.CENTER);
        raiz.add(crearPie(), BorderLayout.SOUTH);

        setContentPane(raiz);
        getRootPane().setDefaultButton(btnPrincipal);
    }

    private JPanel crearEncabezado() {
        JPanel header = new JPanel(new BorderLayout(16, 0));
        header.setBackground(TEAL_OSCURO);
        header.setBorder(BorderFactory.createEmptyBorder(20, 26, 20, 26));

        JPanel izquierda = new JPanel(new BorderLayout(14, 0));
        izquierda.setOpaque(false);

        JPanel insignia = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(new Color(255, 255, 255, 34));
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 14, 14);
                g2.dispose();
            }
        };
        insignia.setOpaque(false);
        insignia.setPreferredSize(new Dimension(48, 48));
        insignia.setLayout(new BorderLayout());
        JLabel lblLogo = new JLabel("R26", SwingConstants.CENTER);
        lblLogo.setForeground(Color.WHITE);
        lblLogo.setFont(new Font("SansSerif", Font.BOLD, 16));
        insignia.add(lblLogo, BorderLayout.CENTER);
        izquierda.add(insignia, BorderLayout.WEST);

        JPanel textos = new JPanel();
        textos.setOpaque(false);
        textos.setLayout(new BoxLayout(textos, BoxLayout.Y_AXIS));

        JLabel lblTitulo = new JLabel("Restaurante 2026");
        lblTitulo.setForeground(Color.WHITE);
        lblTitulo.setFont(new Font("SansSerif", Font.BOLD, 21));
        textos.add(lblTitulo);

        JLabel lblSubtitulo = new JLabel("Asistente de instalación y actualización · CAPIP Sistemas");
        lblSubtitulo.setForeground(new Color(204, 228, 228));
        lblSubtitulo.setFont(new Font("SansSerif", Font.PLAIN, 13));
        textos.add(lblSubtitulo);

        izquierda.add(textos, BorderLayout.CENTER);
        header.add(izquierda, BorderLayout.WEST);

        lblPaso = new JLabel("Paso 1 de 3");
        lblPaso.setOpaque(true);
        lblPaso.setBackground(new Color(46, 92, 93));
        lblPaso.setForeground(Color.WHITE);
        lblPaso.setFont(new Font("SansSerif", Font.BOLD, 12));
        lblPaso.setBorder(BorderFactory.createEmptyBorder(6, 12, 6, 12));
        JPanel wrapPaso = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 8));
        wrapPaso.setOpaque(false);
        wrapPaso.add(lblPaso);
        header.add(wrapPaso, BorderLayout.EAST);

        return header;
    }

    private JPanel crearCuerpo() {
        JPanel cuerpo = new JPanel(new BorderLayout(0, 14));
        cuerpo.setBackground(FONDO_LIENZO);
        cuerpo.setBorder(BorderFactory.createEmptyBorder(18, 26, 14, 26));

        JPanel encabezadoLista = new JPanel();
        encabezadoLista.setOpaque(false);
        encabezadoLista.setLayout(new BoxLayout(encabezadoLista, BoxLayout.Y_AXIS));

        JLabel lblSeccion = new JLabel("Verificación automática del equipo");
        lblSeccion.setFont(new Font("SansSerif", Font.BOLD, 15));
        lblSeccion.setForeground(TEXTO_PRIMARIO);
        encabezadoLista.add(lblSeccion);

        encabezadoLista.add(Box.createVerticalStrut(3));

        JLabel lblAyuda = new JLabel("Antes de copiar archivos o tocar la base de datos comprobamos los requisitos obligatorios.");
        lblAyuda.setFont(new Font("SansSerif", Font.PLAIN, 12));
        lblAyuda.setForeground(TEXTO_SECUNDARIO);
        encabezadoLista.add(lblAyuda);

        cuerpo.add(encabezadoLista, BorderLayout.NORTH);

        panelChequeos = new JPanel();
        panelChequeos.setLayout(new BoxLayout(panelChequeos, BoxLayout.Y_AXIS));
        panelChequeos.setBackground(Color.WHITE);
        panelChequeos.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));

        JScrollPane scroll = new JScrollPane(panelChequeos);
        scroll.setBorder(BorderFactory.createLineBorder(BORDE_CARD, 1));
        scroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        cuerpo.add(scroll, BorderLayout.CENTER);

        panelResumen = new JPanel(new BorderLayout(0, 4));
        lblTituloResumen = new JLabel();
        lblTituloResumen.setFont(new Font("SansSerif", Font.BOLD, 14));

        txtMensajeResumen = new JTextArea();
        txtMensajeResumen.setEditable(false);
        txtMensajeResumen.setFocusable(false);
        txtMensajeResumen.setLineWrap(true);
        txtMensajeResumen.setWrapStyleWord(true);
        txtMensajeResumen.setOpaque(false);
        txtMensajeResumen.setFont(new Font("SansSerif", Font.PLAIN, 12));
        txtMensajeResumen.setForeground(TEXTO_PRIMARIO);
        txtMensajeResumen.setBorder(null);

        panelResumen.add(lblTituloResumen, BorderLayout.NORTH);
        panelResumen.add(txtMensajeResumen, BorderLayout.CENTER);
        cuerpo.add(panelResumen, BorderLayout.SOUTH);

        return cuerpo;
    }

    private JPanel crearPie() {
        JPanel pie = new JPanel(new BorderLayout(12, 0));
        pie.setBackground(Color.WHITE);
        pie.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, BORDE_CARD),
                BorderFactory.createEmptyBorder(14, 26, 14, 26)
        ));

        JLabel lblDestino = new JLabel("Carpeta fija: " + EvaluadorEntorno.RUTA_FIJA_WINDOWS);
        lblDestino.setFont(new Font("SansSerif", Font.PLAIN, 12));
        lblDestino.setForeground(TEXTO_SECUNDARIO);
        pie.add(lblDestino, BorderLayout.WEST);

        JPanel botones = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        botones.setOpaque(false);

        btnAtras = crearBotonSecundario("Atrás");
        btnAtras.setVisible(false);
        btnAtras.addActionListener(e -> manejarClickAtras());

        btnActualizarLicencia = crearBotonSecundario("Actualizar licencia…");
        btnActualizarLicencia.setVisible(false);
        btnActualizarLicencia.addActionListener(e -> seleccionarLicenciaParaActualizacion());

        btnReintentar = crearBotonSecundario("Reintentar verificación");
        btnReintentar.addActionListener(e -> aplicarResultado(proveedorChequeo.get()));

        btnCancelar = crearBotonSecundario("Cancelar");
        btnCancelar.addActionListener(e -> dispose());

        btnPrincipal = new JButton();
        btnPrincipal.setUI(new javax.swing.plaf.metal.MetalButtonUI() {
            @Override
            protected Color getDisabledTextColor() {
                return new Color(71, 85, 105);
            }
        });
        btnPrincipal.setFont(new Font("SansSerif", Font.BOLD, 13));
        btnPrincipal.setForeground(Color.WHITE);
        btnPrincipal.setBackground(TEAL_ACCION);
        btnPrincipal.setOpaque(true);
        btnPrincipal.setFocusPainted(false);
        btnPrincipal.setBorder(BorderFactory.createEmptyBorder(9, 20, 9, 20));
        btnPrincipal.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btnPrincipal.addActionListener(e -> manejarClickPrincipal());

        botones.add(btnAtras);
        botones.add(btnActualizarLicencia);
        botones.add(btnReintentar);
        botones.add(btnCancelar);
        botones.add(btnPrincipal);
        pie.add(botones, BorderLayout.EAST);

        return pie;
    }

    private static JButton crearBotonSecundario(String texto) {
        JButton b = new JButton(texto);
        b.setFont(new Font("SansSerif", Font.PLAIN, 12));
        b.setForeground(TEXTO_PRIMARIO);
        b.setBackground(Color.WHITE);
        b.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(190, 200, 212), 1),
                BorderFactory.createEmptyBorder(8, 14, 8, 14)
        ));
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return b;
    }

    public void aplicarResultado(ResultadoPrechequeo r) {
        this.resultadoActual = r;
        panelChequeos.removeAll();
        for (int i = 0; i < r.chequeos().size(); i++) {
            ItemChequeo item = r.chequeos().get(i);
            panelChequeos.add(crearFilaChequeo(item, i < r.chequeos().size() - 1));
        }

        Color acento;
        Color fondo;
        Color fgTitulo;
        if (!r.puedeContinuar()) {
            acento = ERR_FG;
            fondo = ERR_BG;
            fgTitulo = ERR_FG;
        } else if (r.escenario() == EscenarioInstalacion.NUEVA) {
            acento = OK_FG;
            fondo = OK_BG;
            fgTitulo = OK_FG;
        } else {
            acento = INFO_FG;
            fondo = INFO_BG;
            fgTitulo = INFO_FG;
        }

        panelResumen.setBackground(fondo);
        panelResumen.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 4, 0, 0, acento),
                BorderFactory.createEmptyBorder(12, 14, 12, 14)
        ));
        lblTituloResumen.setText(r.tituloResumen());
        lblTituloResumen.setForeground(fgTitulo);
        txtMensajeResumen.setText(r.mensajeResumen());

        btnPrincipal.setText(r.textoBotonPrincipal());
        btnPrincipal.getAccessibleContext().setAccessibleName(r.textoBotonPrincipal());
        btnPrincipal.setBackground(r.puedeContinuar() ? TEAL_ACCION : new Color(71, 85, 105));
        btnCancelar.setVisible(r.puedeContinuar());
        btnReintentar.setVisible(!r.puedeContinuar());
        boolean mostrarActualizarLic = r.escenario() == EscenarioInstalacion.ACTUALIZAR
                || r.escenario() == EscenarioInstalacion.MISMA_VERSION_REPARAR;
        btnActualizarLicencia.setVisible(mostrarActualizarLic);

        panelChequeos.revalidate();
        panelChequeos.repaint();
        revalidate();
        repaint();
    }

    private JPanel crearFilaChequeo(ItemChequeo item, boolean conSeparador) {
        JPanel fila = new JPanel(new BorderLayout(12, 0));
        fila.setBackground(Color.WHITE);
        fila.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, conSeparador ? 1 : 0, 0, new Color(235, 239, 244)),
                BorderFactory.createEmptyBorder(7, 12, 7, 12)
        ));
        fila.setMaximumSize(new Dimension(Integer.MAX_VALUE, 54));

        Color bgBadge;
        Color fgBadge;
        String textoBadge;
        switch (item.estado()) {
            case OK -> {
                bgBadge = OK_BG;
                fgBadge = OK_FG;
                textoBadge = "LISTO";
            }
            case ADVERTENCIA -> {
                bgBadge = WARN_BG;
                fgBadge = WARN_FG;
                textoBadge = "ATENCIÓN";
            }
            default -> {
                bgBadge = ERR_BG;
                fgBadge = ERR_FG;
                textoBadge = "FALTA";
            }
        }

        JLabel badge = new JLabel(textoBadge, SwingConstants.CENTER);
        badge.setOpaque(true);
        badge.setBackground(bgBadge);
        badge.setForeground(fgBadge);
        badge.setFont(new Font("SansSerif", Font.BOLD, 11));
        badge.setPreferredSize(new Dimension(84, 26));
        badge.setBorder(BorderFactory.createLineBorder(fgBadge.brighter().brighter(), 0));

        JPanel wrapBadge = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 4));
        wrapBadge.setOpaque(false);
        wrapBadge.add(badge);
        fila.add(wrapBadge, BorderLayout.WEST);

        JPanel textos = new JPanel();
        textos.setOpaque(false);
        textos.setLayout(new BoxLayout(textos, BoxLayout.Y_AXIS));

        JLabel titulo = new JLabel(item.titulo());
        titulo.setFont(new Font("SansSerif", Font.BOLD, 13));
        titulo.setForeground(TEXTO_PRIMARIO);
        textos.add(titulo);

        JLabel detalle = new JLabel(item.detalle());
        detalle.setFont(new Font("SansSerif", Font.PLAIN, 12));
        detalle.setForeground(TEXTO_SECUNDARIO);
        textos.add(detalle);

        fila.add(textos, BorderLayout.CENTER);
        return fila;
    }

    private void manejarClickPrincipal() {
        if (pasoActual == 1) {
            if (!resultadoActual.puedeContinuar()) {
                dispose();
                return;
            }
            if (resultadoActual.escenario() == EscenarioInstalacion.NUEVA) {
                irAPaso2();
            } else {
                String tituloPlan = resultadoActual.escenario() == EscenarioInstalacion.ACTUALIZAR
                        ? "Actualizando instalación existente…"
                        : "Reparando archivos ejecutables…";
                java.util.List<EtapaInstalacion> etapas = PlanInstalacion.construirEtapas(
                        resultadoActual.escenario(), ModoInstalacion.PRODUCCION, false, false);
                mostrarPaso3(etapas, tituloPlan);
            }
        } else if (pasoActual == 2) {
            ResultadoValidacionPaso2 v = panelPaso2.validarActual();
            if (v.debeAbortarConservandoBd()) {
                dispose();
            } else if (v.valido()) {
                boolean reiniciarBd = panelPaso2.getAccionBdExistente() == AccionBdExistente.RESPALDAR_Y_REINICIAR;
                String tituloPlan = panelPaso2.getModo() == ModoInstalacion.DEMO
                        ? "Instalando Restaurante 2026 (Demo)…"
                        : "Instalando Restaurante 2026 (Producción)…";
                java.util.List<EtapaInstalacion> etapas = PlanInstalacion.construirEtapas(
                        EscenarioInstalacion.NUEVA, panelPaso2.getModo(), reiniciarBd, false);
                mostrarPaso3(etapas, tituloPlan);
            }
        } else if (pasoActual == 3) {
            ResultadoEjecucion res = panelPaso3.getResultadoFinal();
            if (res != null && res.exito() && accionAbrirApp != null) {
                accionAbrirApp.run();
            }
            dispose();
        }
    }

    private void irAPaso1() {
        pasoActual = 1;
        lblPaso.setText("Paso 1 de 3");
        cardsPasos.show(panelPasos, "PASO1");
        btnAtras.setVisible(false);
        aplicarResultado(resultadoActual);
    }

    private void irAPaso2() {
        pasoActual = 2;
        lblPaso.setText("Paso 2 de 3");
        cardsPasos.show(panelPasos, "PASO2");
        btnAtras.setVisible(true);
        btnActualizarLicencia.setVisible(false);
        btnReintentar.setVisible(false);
        btnCancelar.setVisible(true);
        btnPrincipal.setText("Instalar ahora");
        btnPrincipal.getAccessibleContext().setAccessibleName("Instalar ahora");
        actualizarEstadoBotonesPaso2();
    }

    private void actualizarEstadoBotonesPaso2() {
        if (pasoActual != 2 || btnPrincipal == null) {
            return;
        }
        ResultadoValidacionPaso2 v = panelPaso2.validarActual();
        boolean habilitado = v.valido() || v.debeAbortarConservandoBd();
        btnPrincipal.setText(v.textoBotonPrincipal());
        btnPrincipal.getAccessibleContext().setAccessibleName(v.textoBotonPrincipal());
        btnPrincipal.setEnabled(habilitado);
        if (!habilitado) {
            btnPrincipal.setBackground(new Color(226, 232, 240));
            btnPrincipal.setForeground(new Color(71, 85, 105));
        } else if (v.debeAbortarConservandoBd()) {
            btnPrincipal.setBackground(new Color(71, 85, 105));
            btnPrincipal.setForeground(Color.WHITE);
        } else if ("Respaldar y Reiniciar".equals(v.textoBotonPrincipal())) {
            btnPrincipal.setBackground(ERR_FG);
            btnPrincipal.setForeground(Color.WHITE);
        } else {
            btnPrincipal.setBackground(TEAL_ACCION);
            btnPrincipal.setForeground(Color.WHITE);
        }
        btnPrincipal.setToolTipText(habilitado ? null : v.resumenEstado());
    }

    private void manejarClickAtras() {
        if (pasoActual == 2) {
            irAPaso1();
        } else if (pasoActual == 3 && pasoOrigenPaso3 == 2) {
            irAPaso2();
        } else if (pasoActual == 3) {
            irAPaso1();
        }
    }

    public void setPathClavePublicaDer(java.nio.file.Path pathClavePublicaDer) {
        this.pathClavePublicaDer = pathClavePublicaDer;
    }

    public JButton getBotonActualizarLicencia() {
        return btnActualizarLicencia;
    }

    public java.nio.file.Path getRutaLicenciaActualizacion() {
        return rutaLicenciaActualizacion;
    }

    private void seleccionarLicenciaParaActualizacion() {
        javax.swing.JFileChooser fc = new javax.swing.JFileChooser();
        fc.setDialogTitle("Seleccionar nueva licencia.lic");
        fc.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter("Licencia CAPIP (*.lic)", "lic"));
        if (fc.showOpenDialog(this) != javax.swing.JFileChooser.APPROVE_OPTION) {
            return;
        }
        java.nio.file.Path elegida = fc.getSelectedFile().toPath();
        java.nio.file.Path pubKey = pathClavePublicaDer != null
                ? pathClavePublicaDer : java.nio.file.Path.of("capip_publica.der");
        DatosLicencia nueva = ValidadorLicenciaLocal.validar(elegida, pubKey);
        if (!nueva.valida()) {
            javax.swing.JOptionPane.showMessageDialog(this,
                    "La licencia seleccionada no es válida:\n" + nueva.mensajeError(),
                    "Licencia inválida", javax.swing.JOptionPane.ERROR_MESSAGE);
            return;
        }
        String mesas = nueva.maxMesas() <= 0 ? "Ilimitadas" : "Hasta " + nueva.maxMesas();
        String resumen = "Empresa: " + nueva.nombreEmpresa()
                + "\nRIF: " + nueva.rif()
                + "\nVencimiento: " + nueva.vencimiento()
                + "\nMesas: " + mesas
                + "\n\n¿Desea reemplazar la licencia actual al continuar?";
        Object[] opciones = {"Sí, actualizar licencia", "No, conservar actual"};
        int sel = javax.swing.JOptionPane.showOptionDialog(this, resumen,
                "Confirmar nueva licencia", javax.swing.JOptionPane.YES_NO_OPTION,
                javax.swing.JOptionPane.QUESTION_MESSAGE, null, opciones, opciones[1]);
        if (sel == 0) {
            this.rutaLicenciaActualizacion = elegida;
            btnActualizarLicencia.setText("Nueva licencia lista");
            java.util.List<ItemChequeo> lista = new java.util.ArrayList<>(resultadoActual.chequeos());
            lista.removeIf(c -> "LICENCIA".equals(c.codigo()));
            lista.add(new ItemChequeo("LICENCIA", "Nueva licencia seleccionada", EstadoChequeo.OK,
                    nueva.nombreEmpresa() + " · RIF " + nueva.rif()
                            + " · Vence: " + nueva.vencimiento() + " · " + mesas + " (se aplicará al continuar)"));
            aplicarResultado(new ResultadoPrechequeo(
                    resultadoActual.escenario(), lista,
                    resultadoActual.tituloResumen(), resultadoActual.mensajeResumen(),
                    resultadoActual.textoBotonPrincipal(), resultadoActual.puedeContinuar()));
        }
    }

    public JButton getBotonAtras() {
        return btnAtras;
    }

    public void setEjecutorPaso3(java.util.function.Consumer<java.util.List<EtapaInstalacion>> ejecutorPaso3) {
        this.ejecutorPaso3 = ejecutorPaso3;
    }

    public void setAccionAbrirApp(Runnable accionAbrirApp) {
        this.accionAbrirApp = accionAbrirApp;
    }

    public void mostrarPaso3(java.util.List<EtapaInstalacion> etapas, String tituloPlan) {
        pasoOrigenPaso3 = pasoActual;
        pasoActual = 3;
        lblPaso.setText("Paso 3 de 3");
        panelPaso3.cargarPlan(etapas, tituloPlan);
        cardsPasos.show(panelPasos, "PASO3");
        btnAtras.setVisible(false);
        btnActualizarLicencia.setVisible(false);
        btnReintentar.setVisible(false);
        btnCancelar.setVisible(false);
        actualizarEstadoBotonesPaso3();
        if (ejecutorPaso3 != null) {
            ejecutorPaso3.accept(etapas);
        }
    }

    private void actualizarEstadoBotonesPaso3() {
        if (pasoActual != 3 || btnPrincipal == null) {
            return;
        }
        ResultadoEjecucion res = panelPaso3.getResultadoFinal();
        if (res == null) {
            btnAtras.setVisible(false);
            btnPrincipal.setText("Instalando…");
            btnPrincipal.setEnabled(false);
            btnPrincipal.setBackground(new Color(226, 232, 240));
            btnPrincipal.setForeground(new Color(71, 85, 105));
        } else if (res.exito()) {
            btnAtras.setVisible(false);
            btnPrincipal.setText("Abrir Restaurante 2026");
            btnPrincipal.setEnabled(true);
            btnPrincipal.setBackground(TEAL_ACCION);
            btnPrincipal.setForeground(Color.WHITE);
            btnCancelar.setText("Cerrar");
            btnCancelar.setVisible(true);
        } else {
            btnAtras.setVisible(true);
            btnPrincipal.setText("Cerrar");
            btnPrincipal.setEnabled(true);
            btnPrincipal.setBackground(new Color(71, 85, 105));
            btnPrincipal.setForeground(Color.WHITE);
            btnCancelar.setVisible(false);
        }
    }

    public PanelEjecucionInstalacion getPanelPaso3() {
        return panelPaso3;
    }

    public int getPasoActual() {
        return pasoActual;
    }

    public PanelConfiguracionNueva getPanelPaso2() {
        return panelPaso2;
    }

    public String getTituloResumen() {
        return lblTituloResumen.getText();
    }

    public int getCantidadFilasChequeo() {
        return panelChequeos.getComponentCount();
    }

    public JButton getBotonPrincipal() {
        return btnPrincipal;
    }

    public JButton getBotonCancelar() {
        return btnCancelar;
    }

    public JButton getBotonReintentar() {
        return btnReintentar;
    }
}
