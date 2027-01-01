
package Vista;

import Modelo.DataAccessException;
import Modelo.ErrorAplicacionException;
import Modelo.Usuario;
import Controlador.LoginControlador;
import java.awt.Image;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.GridLayout;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Component;
import java.awt.Rectangle;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JLabel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JPanel;
import javax.swing.SwingConstants;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import javax.swing.Icon;
import javax.swing.ImageIcon;
import javax.swing.JOptionPane;
import javax.swing.Timer;
import java.util.Optional;
import java.util.function.Function;


public class FrmLogin extends javax.swing.JFrame {
    private static final Color VERDE = new Color(27, 62, 55);
    private static final Color VERDE_BOTON = new Color(35, 91, 76);
    private static final Color DORADO = new Color(218, 166, 91);
    private static final Color FONDO = new Color(250, 248, 243);
    private static final Color TEXTO = new Color(37, 46, 43);
    private static final Color SECUNDARIO = new Color(88, 96, 91);
    private static final Color ROJO_SALIR = new Color(168, 70, 60);
    private Usuario usuarioAutenticado;
    private final LoginControlador controlador;
    private final Function<Usuario, Sistema> crearSistema;
    private final java.util.function.Supplier<java.util.Optional<com.restaurante.shared.dto.RespuestaSaludDto>> proveedorSaludRemota;
    private JLabel lblVersionLogin;
    private JPanel panelAvisoVersion;
    private JLabel lblAvisoVersion;
    private Timer tiempo;
    private volatile java.util.concurrent.CompletableFuture<Void> cierreAbortadoEnCurso;
    private JPanel panelBienvenida;
    private JLabel tituloBienvenida;
    private JLabel descripcionBienvenida;
    private JScrollPane scrollBienvenidaLogin;
    private int ultimoAnchoPanelBienvenida = -1;
    private int ultimoFactorBienvenida = -1;
    private final Runnable escalaListener = this::ajustarAlturasPorEscala;
    int contador;
    int segundos = 5;
    public FrmLogin(LoginControlador controlador, Function<Usuario, Sistema> crearSistema) {
        this(controlador, crearSistema, null);
    }

    public FrmLogin(
            LoginControlador controlador,
            Function<Usuario, Sistema> crearSistema,
            java.util.function.Supplier<java.util.Optional<com.restaurante.shared.dto.RespuestaSaludDto>> proveedorSaludRemota) {
        if (controlador == null) {
            throw ErrorAplicacionException.validacion("El controlador de inicio de sesión es obligatorio.");
        }
        if (crearSistema == null) {
            throw ErrorAplicacionException.validacion("La fábrica del sistema es obligatoria.");
        }
        this.controlador = controlador;
        this.crearSistema = crearSistema;
        this.proveedorSaludRemota = proveedorSaludRemota;
        initComponents();
        construirInterfazLogin();
        getContentPane().addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override public void componentResized(java.awt.event.ComponentEvent e) {
                ajustarColumnaBienvenida();
            }
        });
        EscalaTexto.vincularVentana(this, 980, 620, 820, 520);
        ajustarAlturasPorEscala();
        EscalaTexto.addListener(escalaListener);
        addWindowListener(new java.awt.event.WindowAdapter() {
            @Override public void windowOpened(java.awt.event.WindowEvent e) {
                javax.swing.SwingUtilities.invokeLater(escalaListener);
            }

            @Override public void windowClosed(java.awt.event.WindowEvent e) {
                EscalaTexto.removeListener(escalaListener);
            }
        });
        this.setLocationRelativeTo(null);
        barra.setVisible(false);
        ImageIcon img = new ImageIcon(getClass().getResource("/Img/logo.png"));
        this.setIconImage(img.getImage());
        Sistema.aplicarFondoTiffanyInputs(getContentPane());
        if (proveedorSaludRemota != null) {
            verificarCompatibilidadServidorAsync();
        }
    }

    private void construirInterfazLogin() {
        setTitle("Restaurante | Iniciar sesión");
        getContentPane().removeAll();
        getContentPane().setLayout(new BorderLayout());
        getContentPane().setBackground(FONDO);

        JPanel raiz = new JPanel(new BorderLayout());
        raiz.setBackground(FONDO);
        raiz.setPreferredSize(new Dimension(980, 620));
        raiz.add(crearPanelBienvenida(), BorderLayout.WEST);
        raiz.add(crearPanelFormulario(), BorderLayout.CENTER);
        getContentPane().add(raiz, BorderLayout.CENTER);

        setMinimumSize(new Dimension(850, 560));
        setPreferredSize(new Dimension(980, 620));
        setResizable(true);
        getRootPane().setDefaultButton(btnIniciar);
        // ESC cierra la aplicacion desde cualquier parte de la ventana.
        getRootPane().getInputMap(javax.swing.JComponent.WHEN_IN_FOCUSED_WINDOW)
                .put(javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_ESCAPE, 0), "salir");
        getRootPane().getActionMap().put("salir", new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                cerrarAplicacion();
            }
        });
        pack();
        setLocationRelativeTo(null);
    }

    private static final class PanelScrollableVertical extends JPanel implements javax.swing.Scrollable {
        @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        @Override public int getScrollableUnitIncrement(Rectangle visibleRect, int orientation, int direction) { return 16; }
        @Override public int getScrollableBlockIncrement(Rectangle visibleRect, int orientation, int direction) {
            return orientation == SwingConstants.VERTICAL ? visibleRect.height : visibleRect.width;
        }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
        @Override public boolean getScrollableTracksViewportHeight() {
            return getParent() != null && getParent().getHeight() >= getPreferredSize().height;
        }
    }

    private JPanel crearPanelBienvenida() {
        JPanel panel = new JPanel(new BorderLayout()) {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(new Color(255, 255, 255, 13));
                g2.fillOval(getWidth() - 150, 34, 260, 260);
                g2.fillOval(getWidth() - 90, getHeight() - 210, 200, 200);
                g2.setColor(new Color(DORADO.getRed(), DORADO.getGreen(), DORADO.getBlue(), 45));
                g2.fillOval(-90, getHeight() - 175, 230, 230);
                g2.dispose();
            }
        };
        panel.setBackground(VERDE);
        panel.setPreferredSize(new Dimension(350, 600));
        panel.setBorder(BorderFactory.createEmptyBorder(44, 30, 28, 22));
        this.panelBienvenida = panel;
        panel.addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override public void componentResized(java.awt.event.ComponentEvent e) {
                ajustarColumnaBienvenida();
            }
        });

        JPanel contenido = new JPanel();
        contenido.setOpaque(false);
        contenido.setLayout(new BoxLayout(contenido, BoxLayout.Y_AXIS));

        JLabel marca = new JLabel("R");
        marca.setFont(new Font("Serif", Font.BOLD, 30));
        marca.setForeground(VERDE);
        marca.setHorizontalAlignment(SwingConstants.CENTER);
        marca.setPreferredSize(new Dimension(58, 58));
        marca.setMinimumSize(new Dimension(58, 58));
        marca.setMaximumSize(new Dimension(58, 58));
        marca.setOpaque(true);
        marca.setBackground(DORADO);
        marca.setBorder(BorderFactory.createLineBorder(new Color(255, 255, 255, 100), 1));
        marca.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel eyebrow = new JLabel("GESTIÓN RESTAURANTE");
        eyebrow.setFont(new Font("SansSerif", Font.BOLD, 12));
        eyebrow.setForeground(new Color(231, 215, 188));
        eyebrow.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel titulo = new JLabel("<html>Todo listo<br>para servir.</html>");
        titulo.setFont(new Font("Serif", Font.BOLD, 37));
        titulo.setForeground(Color.WHITE);
        titulo.setAlignmentX(Component.LEFT_ALIGNMENT);
        this.tituloBienvenida = titulo;

        JLabel descripcion = AjusteTextoUi.crearEtiquetaEnvolventeHtml(
                "Administra tus mesas, pedidos y platos desde un solo lugar.",
                new Font("SansSerif", Font.PLAIN, 15),
                new Color(218, 228, 221));
        descripcion.setAlignmentX(Component.LEFT_ALIGNMENT);
        this.descripcionBienvenida = descripcion;

        JPanel textoMarca = new JPanel();
        textoMarca.setOpaque(false);
        textoMarca.setLayout(new BoxLayout(textoMarca, BoxLayout.Y_AXIS));
        JLabel nombre = new JLabel("RESTAURANTE");
        nombre.setFont(new Font("SansSerif", Font.BOLD, 15));
        nombre.setForeground(Color.WHITE);
        JLabel sistema = new JLabel("Panel de administración");
        sistema.setFont(new Font("SansSerif", Font.PLAIN, 12));
        sistema.setForeground(new Color(201, 218, 207));
        textoMarca.add(nombre);
        textoMarca.add(Box.createVerticalStrut(5));
        textoMarca.add(sistema);

        JPanel cabeceraMarca = new JPanel(new BorderLayout(14, 0));
        cabeceraMarca.setOpaque(false);
        cabeceraMarca.setAlignmentX(Component.LEFT_ALIGNMENT);
        JPanel wrapMarca = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 0, 0));
        wrapMarca.setOpaque(false);
        wrapMarca.add(marca);
        cabeceraMarca.add(wrapMarca, BorderLayout.WEST);
        cabeceraMarca.add(textoMarca, BorderLayout.CENTER);
        cabeceraMarca.setMaximumSize(new Dimension(Integer.MAX_VALUE, Math.max(60, cabeceraMarca.getPreferredSize().height)));

        JPanel bloqueTexto = new JPanel();
        bloqueTexto.setOpaque(false);
        bloqueTexto.setLayout(new BoxLayout(bloqueTexto, BoxLayout.Y_AXIS));
        bloqueTexto.setAlignmentX(Component.LEFT_ALIGNMENT);
        bloqueTexto.add(eyebrow);
        bloqueTexto.add(Box.createVerticalStrut(10));
        bloqueTexto.add(titulo);
        bloqueTexto.add(Box.createVerticalStrut(12));
        bloqueTexto.add(descripcion);

        contenido.add(cabeceraMarca);
        contenido.add(Box.createVerticalGlue());
        contenido.add(Box.createVerticalStrut(20));
        contenido.add(bloqueTexto);
        contenido.add(Box.createVerticalGlue());
        contenido.add(Box.createVerticalStrut(12));

        // Contenido desplazable: el pie (SOUTH) nunca queda bajo el contenido (H1)
        PanelScrollableVertical contenidoDesplazable = new PanelScrollableVertical();
        contenidoDesplazable.setOpaque(false);
        contenidoDesplazable.setLayout(new BoxLayout(contenidoDesplazable, BoxLayout.Y_AXIS));
        contenidoDesplazable.add(contenido);
        JScrollPane scrollBienvenida = new JScrollPane(contenidoDesplazable,
                JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
                JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scrollBienvenida.setName("scrollBienvenida");
        scrollBienvenida.setBorder(null);
        scrollBienvenida.setOpaque(false);
        scrollBienvenida.getViewport().setOpaque(false);
        scrollBienvenida.getVerticalScrollBar().setUnitIncrement(16);
        this.scrollBienvenidaLogin = scrollBienvenida;
        scrollBienvenida.getViewport().addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override public void componentResized(java.awt.event.ComponentEvent e) {
                ajustarColumnaBienvenida();
            }
        });
        panel.add(scrollBienvenida, BorderLayout.CENTER);

        JLabel pie = new JLabel("Una experiencia simple, cada día.");
        pie.setFont(new Font("SansSerif", Font.PLAIN, 12));
        pie.setForeground(new Color(201, 218, 207));
        pie.setAlignmentX(Component.LEFT_ALIGNMENT);
        pie.setBorder(BorderFactory.createEmptyBorder(10, 0, 0, 0));
        panel.add(pie, BorderLayout.SOUTH);
        return panel;
    }

    private JPanel crearPanelFormulario() {
        JPanel panel = new JPanel(new BorderLayout());
        panel.setBackground(FONDO);
        panel.setBorder(BorderFactory.createEmptyBorder(16, 36, 28, 36));

        JPanel barraEscala = new JPanel(new BorderLayout(8, 0));
        barraEscala.setOpaque(false);
        barraEscala.setBorder(BorderFactory.createEmptyBorder(0, 0, 8, 0));
        String verCorta = "v" + com.restaurante.shared.config.VersionSistema.versionAplicacion()
                + " · BD V" + com.restaurante.shared.config.VersionSistema.VERSION_ESQUEMA_BD;
        lblVersionLogin = new JLabel(verCorta);
        lblVersionLogin.setName("lblVersionLogin");
        lblVersionLogin.setToolTipText(com.restaurante.shared.config.VersionSistema.etiquetaCompleta());
        lblVersionLogin.setFont(new Font("SansSerif", Font.PLAIN, 11));
        lblVersionLogin.setForeground(SECUNDARIO);
        AjusteTextoUi.marcarTruncadoIntencional(lblVersionLogin);
        barraEscala.add(lblVersionLogin, BorderLayout.CENTER);
        barraEscala.add(new ControlEscalaTexto(new Color(0, 70, 70), Color.WHITE), BorderLayout.EAST);

        panelAvisoVersion = new JPanel(new BorderLayout());
        panelAvisoVersion.setName("panelAvisoVersion");
        panelAvisoVersion.setVisible(false);
        lblAvisoVersion = new JLabel();
        lblAvisoVersion.setName("lblAvisoVersion");
        lblAvisoVersion.setFont(new Font("SansSerif", Font.BOLD, 11));
        AjusteTextoUi.marcarTruncadoIntencional(lblAvisoVersion);
        panelAvisoVersion.add(lblAvisoVersion, BorderLayout.CENTER);

        JPanel pnlNorteForm = new JPanel(new BorderLayout(0, 6));
        pnlNorteForm.setOpaque(false);
        pnlNorteForm.add(barraEscala, BorderLayout.NORTH);
        pnlNorteForm.add(panelAvisoVersion, BorderLayout.SOUTH);
        panel.add(pnlNorteForm, BorderLayout.NORTH);

        JPanel formulario = new JPanel();
        formulario.setOpaque(false);
        formulario.setLayout(new BoxLayout(formulario, BoxLayout.Y_AXIS));
        formulario.setMaximumSize(new Dimension(420, 470));

        JLabel titulo = new JLabel("Iniciar sesión");
        titulo.setFont(new Font("SansSerif", Font.BOLD, 30));
        titulo.setForeground(TEXTO);
        titulo.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel ayuda = new JLabel("Ingresa tus datos para continuar");
        ayuda.setFont(new Font("SansSerif", Font.PLAIN, 14));
        ayuda.setForeground(SECUNDARIO);
        ayuda.setAlignmentX(Component.LEFT_ALIGNMENT);

        configurarEtiqueta(jLabel3, "Usuario o Correo");
        configurarEtiqueta(jLabel4, "Contraseña");
        configurarCampo(txtIdentificador);
        configurarCampo(txtPass);
        JPanel panelPass = ControlVisibilidadPassword.crearPanelPassword(txtPass, Color.WHITE);
        panelPass.setAlignmentX(Component.LEFT_ALIGNMENT);
        panelPass.setMaximumSize(new Dimension(Integer.MAX_VALUE, 46));
        panelPass.setPreferredSize(new Dimension(390, 46));
        panelPass.setBorder(BorderFactory.createLineBorder(new Color(218, 221, 215)));
        txtPass.setBorder(BorderFactory.createEmptyBorder(10, 13, 10, 5));
        txtIdentificador.addActionListener(e -> txtPass.requestFocusInWindow());
        txtPass.addActionListener(e -> {
            if (btnIniciar.isEnabled()) {
                btnIniciar.doClick();
            }
        });

        btnIniciar.setText("Ingresar");
        btnIniciar.setToolTipText("Ingresar al sistema con las credenciales");
        btnIniciar.setFont(new Font("SansSerif", Font.BOLD, 15));
        Sistema.botonSolido(btnIniciar, VERDE_BOTON, Color.WHITE);
        btnIniciar.setFocusPainted(false);
        btnIniciar.setBorder(BorderFactory.createEmptyBorder(0, 18, 0, 18));
        btnIniciar.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btnIniciar.setMinimumSize(new Dimension(180, 46));
        btnIniciar.setMaximumSize(new Dimension(Integer.MAX_VALUE, 46));
        btnIniciar.setPreferredSize(new Dimension(189, 46));

        jButton1.setText("Salir");
        jButton1.setFont(new Font("SansSerif", Font.BOLD, 14));
        Sistema.botonSolido(jButton1, ROJO_SALIR, Color.WHITE);
        jButton1.setFocusPainted(false);
        jButton1.setOpaque(true);
        jButton1.setBorder(BorderFactory.createEmptyBorder(0, 18, 0, 18));
        jButton1.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        jButton1.setMinimumSize(new Dimension(180, 46));
        jButton1.setMaximumSize(new Dimension(Integer.MAX_VALUE, 46));
        jButton1.setPreferredSize(new Dimension(189, 46));

        JPanel filaBotones = new JPanel(new GridLayout(1, 2, 12, 0));
        filaBotones.setOpaque(false);
        filaBotones.setAlignmentX(Component.LEFT_ALIGNMENT);
        filaBotones.setMaximumSize(new Dimension(Integer.MAX_VALUE, 46));
        filaBotones.setPreferredSize(new Dimension(390, 46));
        filaBotones.add(btnIniciar);
        filaBotones.add(jButton1);

        barra.setForeground(VERDE_BOTON);
        barra.setBackground(new Color(231, 233, 227));
        barra.setBorderPainted(false);
        barra.setAlignmentX(Component.LEFT_ALIGNMENT);
        barra.setMaximumSize(new Dimension(Integer.MAX_VALUE, 10));

        formulario.add(titulo);
        formulario.add(Box.createVerticalStrut(9));
        formulario.add(ayuda);
        formulario.add(Box.createVerticalStrut(34));
        formulario.add(jLabel3);
        formulario.add(Box.createVerticalStrut(9));
        formulario.add(txtIdentificador);
        formulario.add(Box.createVerticalStrut(22));
        formulario.add(jLabel4);
        formulario.add(Box.createVerticalStrut(9));
        formulario.add(panelPass);
        formulario.add(Box.createVerticalStrut(30));
        formulario.add(filaBotones);
        formulario.add(Box.createVerticalStrut(14));
        formulario.add(barra);

        JPanel centrado = new JPanel(new java.awt.GridBagLayout());
        centrado.setOpaque(false);
        centrado.add(formulario);
        JScrollPane scrollForm = new JScrollPane(centrado,
                JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
                JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scrollForm.setBorder(null);
        scrollForm.setOpaque(false);
        scrollForm.getViewport().setOpaque(false);
        scrollForm.getVerticalScrollBar().setUnitIncrement(14);
        panel.add(scrollForm, BorderLayout.CENTER);
        return panel;
    }

    private void verificarCompatibilidadServidorAsync() {
        final var proveedor = this.proveedorSaludRemota;
        if (proveedor == null) {
            return;
        }
        new javax.swing.SwingWorker<com.restaurante.shared.dto.RespuestaSaludDto, Void>() {
            @Override
            protected com.restaurante.shared.dto.RespuestaSaludDto doInBackground() {
                try {
                    return proveedor.get().orElse(null);
                } catch (RuntimeException ex) {
                    return null;
                }
            }

            @Override
            protected void done() {
                try {
                    aplicarResultadoCompatibilidad(get());
                } catch (Exception ignored) {
                    // Sin conexión al servidor al abrir login; el intento de ingreso informará si persiste.
                }
            }
        }.execute();
    }

    void aplicarResultadoCompatibilidad(com.restaurante.shared.dto.RespuestaSaludDto salud) {
        if (panelAvisoVersion == null || lblAvisoVersion == null) {
            return;
        }
        if (salud == null) {
            panelAvisoVersion.setVisible(false);
            return;
        }
        int esquemaLocal = com.restaurante.shared.config.VersionSistema.VERSION_ESQUEMA_BD;
        Integer esquemaRemoto = salud.versionEsquemaEsperada() != null
                ? salud.versionEsquemaEsperada()
                : salud.versionEsquemaBd();
        var estado = com.restaurante.shared.config.VersionSistema.compatibilidadEsquema(esquemaLocal, esquemaRemoto);
        String verLocal = com.restaurante.shared.config.VersionSistema.versionAplicacion();
        String verRemota = salud.version() != null ? salud.version().trim() : "";

        if (estado == com.restaurante.shared.config.VersionSistema.EstadoCompatibilidad.CLIENTE_DESACTUALIZADO
                || estado == com.restaurante.shared.config.VersionSistema.EstadoCompatibilidad.SERVIDOR_DESACTUALIZADO) {
            String msg = "Versión incompatible: esta caja es v" + verLocal + " (BD V" + esquemaLocal
                    + ") y el servidor es v" + verRemota + " (BD V" + esquemaRemoto
                    + "). Ejecute actualizar_sistema.bat.";
            panelAvisoVersion.setBackground(new Color(254, 226, 226));
            panelAvisoVersion.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(new Color(220, 38, 38), 1),
                    BorderFactory.createEmptyBorder(6, 10, 6, 10)));
            lblAvisoVersion.setForeground(new Color(153, 27, 27));
            lblAvisoVersion.setText(msg);
            lblAvisoVersion.setToolTipText(msg);
            panelAvisoVersion.setVisible(true);
            panelAvisoVersion.revalidate();
            return;
        }
        if (!verRemota.isEmpty() && !verRemota.equalsIgnoreCase(verLocal) && !"dev".equalsIgnoreCase(verRemota)) {
            String msg = "Aviso: esta caja tiene v" + verLocal + " y el servidor v" + verRemota
                    + " (BD V" + esquemaLocal + "). Se recomienda actualizar esta caja.";
            panelAvisoVersion.setBackground(new Color(254, 243, 199));
            panelAvisoVersion.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(new Color(217, 119, 6), 1),
                    BorderFactory.createEmptyBorder(6, 10, 6, 10)));
            lblAvisoVersion.setForeground(new Color(146, 64, 14));
            lblAvisoVersion.setText(msg);
            lblAvisoVersion.setToolTipText(msg);
            panelAvisoVersion.setVisible(true);
            panelAvisoVersion.revalidate();
            return;
        }
        panelAvisoVersion.setVisible(false);
    }

    JLabel getLblVersionLogin() {
        return lblVersionLogin;
    }

    JPanel getPanelAvisoVersion() {
        return panelAvisoVersion;
    }

    JLabel getLblAvisoVersion() {
        return lblAvisoVersion;
    }

    private void configurarEtiqueta(JLabel etiqueta, String texto) {
        etiqueta.setText(texto);
        etiqueta.setFont(new Font("SansSerif", Font.BOLD, 13));
        etiqueta.setForeground(TEXTO);
        etiqueta.setAlignmentX(Component.LEFT_ALIGNMENT);
    }

    /** Altos de campos/botones según la escala vigente (a 150 % la fuente lavada supera 46 px). */
    private void ajustarAlturasPorEscala() {
        int alto = EscalaTexto.tamano(46);
        if (txtIdentificador != null) {
            txtIdentificador.setPreferredSize(new Dimension(390, alto));
            txtIdentificador.setMaximumSize(new Dimension(Integer.MAX_VALUE, alto));
        }
        if (txtPass != null) {
            txtPass.setPreferredSize(new Dimension(390, alto));
            txtPass.setMaximumSize(new Dimension(Integer.MAX_VALUE, alto));
        }
        // panelPass / filaBotones se localizan por tipo en el árbol del formulario
        ajustarAltoPanelPassword(alto);
        if (btnIniciar != null) {
            btnIniciar.setPreferredSize(new Dimension(189, alto));
            btnIniciar.setMinimumSize(new Dimension(180, alto));
            btnIniciar.setMaximumSize(new Dimension(Integer.MAX_VALUE, alto));
        }
        if (jButton1 != null) {
            jButton1.setPreferredSize(new Dimension(189, alto));
            jButton1.setMinimumSize(new Dimension(180, alto));
            jButton1.setMaximumSize(new Dimension(Integer.MAX_VALUE, alto));
        }
        if (txtIdentificador != null) txtIdentificador.revalidate();
        if (txtPass != null) txtPass.revalidate();
        if (btnIniciar != null) btnIniciar.revalidate();
        if (jButton1 != null) jButton1.revalidate();
        ajustarColumnaBienvenida();
        if (getContentPane() != null) {
            getContentPane().revalidate();
            if (isDisplayable()) {
                getContentPane().validate();
            }
        }
    }

    /**
     * Columna de bienvenida responsive: ancho escalado/capado, título ajustado por
     * ancho real y descripción HTML envolvente (transparente en Nimbus). Idempotente.
     */
    private void ajustarColumnaBienvenida() {
        if (panelBienvenida == null || tituloBienvenida == null || descripcionBienvenida == null) {
            return;
        }
        int anchoVentana = getContentPane() != null && getContentPane().getWidth() > 0
                ? getContentPane().getWidth()
                : Math.max(getWidth(), EscalaTexto.tamano(980));
        int anchoPanel = Math.min(EscalaTexto.tamano(350),
                Math.max(300, Math.round(anchoVentana * 0.45f)));
        // Reservar al menos 500 px para el formulario (borde + campos a 150 %) en ventanas mínimas.
        anchoPanel = Math.min(anchoPanel, Math.max(280, anchoVentana - 500));
        java.awt.Insets in = panelBienvenida.getInsets();
        int anchoContenido = Math.max(80, anchoPanel - (in != null ? in.left + in.right : 0));
        if (scrollBienvenidaLogin != null && scrollBienvenidaLogin.getViewport() != null
                && scrollBienvenidaLogin.getViewport().getWidth() > 0) {
            anchoContenido = Math.min(anchoContenido, scrollBienvenidaLogin.getViewport().getWidth());
        }
        int factor = EscalaTexto.nivel();
        if (anchoPanel == ultimoAnchoPanelBienvenida && factor == ultimoFactorBienvenida) {
            return;
        }
        ultimoAnchoPanelBienvenida = anchoPanel;
        ultimoFactorBienvenida = factor;

        panelBienvenida.setPreferredSize(new Dimension(anchoPanel, EscalaTexto.tamano(600)));

        int anchoTexto = Math.max(60, anchoContenido - 38);
        int maxFuente = Math.max(18, EscalaTexto.tamano(37));
        int fuente = 18;
        for (int tam = maxFuente; tam >= 18; tam--) {
            tituloBienvenida.setFont(new Font("Serif", Font.BOLD, tam));
            if (tituloBienvenida.getPreferredSize().width <= anchoTexto) {
                fuente = tam;
                break;
            }
        }
        tituloBienvenida.setFont(new Font("Serif", Font.BOLD, fuente));

        int anchoDesc = Math.max(120, Math.round(anchoTexto * 0.72f));
        AjusteTextoUi.actualizarEtiquetaEnvolventeHtml(descripcionBienvenida, anchoDesc);
        Dimension prefDesc = descripcionBienvenida.getPreferredSize();
        descripcionBienvenida.setMaximumSize(new Dimension(Integer.MAX_VALUE, prefDesc.height));
        revalidate();
    }

    private void ajustarAltoPanelPassword(int alto) {
        // El panel de contraseña es el contenedor del campo txtPass con borde de línea
        java.awt.Container cont = txtPass != null ? txtPass.getParent() : null;
        while (cont != null && cont != getContentPane()) {
            if (cont instanceof JPanel panel && panel.getBorder() != null) {
                panel.setPreferredSize(new Dimension(390, alto));
                panel.setMaximumSize(new Dimension(Integer.MAX_VALUE, alto));
                panel.revalidate();
                return;
            }
            cont = cont.getParent();
        }
    }

    private void configurarCampo(javax.swing.JTextField campo) {
        campo.setHorizontalAlignment(javax.swing.JTextField.LEFT);
        campo.setFont(new Font("SansSerif", Font.PLAIN, 15));
        campo.setForeground(TEXTO);
        campo.setBackground(Color.WHITE);
        campo.setCaretColor(VERDE_BOTON);
        campo.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(218, 221, 215)),
                BorderFactory.createEmptyBorder(10, 13, 10, 13)));
        campo.setAlignmentX(Component.LEFT_ALIGNMENT);
        campo.setMaximumSize(new Dimension(Integer.MAX_VALUE, 46));
        campo.setPreferredSize(new Dimension(390, 46));
    }

    public class BarraProgreso implements ActionListener {

        @Override
        public void actionPerformed(ActionEvent ae) {
            contador++;
            barra.setValue(contador);
            if (contador == 100) {
                tiempo.stop();
                if (barra.getValue() == 100) {
                    try {
                        Sistema sis = crearSistema.apply(usuarioAutenticado);
                        sis.setVisible(true);
                        dispose();
                    } catch (RuntimeException ex) {
                        usuarioAutenticado = null;
                        revocarSesionAbortada();
                        cambiarEstadoFormulario(true);
                        JOptionPane.showMessageDialog(FrmLogin.this,
                                "No se pudo cargar la configuración de accesos. Por seguridad, no se inició la sesión. "
                                        + "Verifica la conexión con la base de datos.",
                                "Acceso no disponible", JOptionPane.ERROR_MESSAGE);
                    }
                }
            }
        }
    }

    public void validar(){
        String correo = txtIdentificador != null ? txtIdentificador.getText().trim() : "";
        char[] claveCapturada = txtPass.getPassword();
        String pass = new String(claveCapturada);
        java.util.Arrays.fill(claveCapturada, '\0');
        if (correo.isEmpty() || pass.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Ingresa el usuario o correo y la contraseña.",
                    "Datos requeridos", JOptionPane.WARNING_MESSAGE);
            return;
        }
        cambiarEstadoFormulario(false);
        new AutenticacionSwingWorker(controlador, correo, pass,
                this::autenticacionCompletada, this::autenticacionFallida).execute();
    }

    private void autenticacionCompletada(Optional<Usuario> resultado) {
        if (!resultado.isPresent()) {
            cambiarEstadoFormulario(true);
            JOptionPane.showMessageDialog(this,
                    "Usuario o contraseña incorrectos, o la cuenta está temporalmente bloqueada.",
                    "Acceso denegado", JOptionPane.WARNING_MESSAGE);
            return;
        }
        usuarioAutenticado = resultado.get();
        txtPass.setText("");
        if (Servicio.RolesSistema.COCINERO.equals(usuarioAutenticado.getRol())) {
            usuarioAutenticado = null;
            revocarSesionAbortada();
            cambiarEstadoFormulario(true);
            JOptionPane.showMessageDialog(this,
                    "El módulo interactivo de cocina está en desarrollo. Este perfil aún no puede operar terminales de sala ni caja.",
                    "Perfil de cocina no disponible", JOptionPane.INFORMATION_MESSAGE);
            txtIdentificador.requestFocusInWindow();
            return;
        }
        barra.setVisible(true);
        contador = -1;
        barra.setValue(0);
        barra.setStringPainted(true);
        tiempo = new Timer(segundos, new BarraProgreso());
        tiempo.start();
    }

    private void revocarSesionAbortada() {
        Runnable cierreRemoto = controlador.desvincularSesionActiva();
        this.cierreAbortadoEnCurso = java.util.concurrent.CompletableFuture.runAsync(
                cierreRemoto, r -> Thread.ofVirtual().name("cierre-sesion-abortada").start(r));
    }

    private void cerrarAplicacion() {
        if (tiempo != null) {
            tiempo.stop();
        }
        if (usuarioAutenticado != null) {
            usuarioAutenticado = null;
            revocarSesionAbortada();
        }
        java.util.concurrent.CompletableFuture<Void> pendiente = this.cierreAbortadoEnCurso;
        if (pendiente != null && !pendiente.isDone()) {
            try {
                pendiente.get(300, java.util.concurrent.TimeUnit.MILLISECONDS);
            } catch (Exception ignored) {
            }
        }
        dispose();
        System.exit(0);
    }

    private void autenticacionFallida(Throwable error) {
        cambiarEstadoFormulario(true);
        if (error instanceof DataAccessException) {
            JOptionPane.showMessageDialog(this,
                    "No se pudo acceder a la base de datos. Revisa la conexión e inténtalo nuevamente.",
                    "Error de conexión", JOptionPane.ERROR_MESSAGE);
        } else if (error instanceof ErrorAplicacionException appEx) {
            JOptionPane.showMessageDialog(this, appEx.getMessage(),
                    "No se pudo iniciar sesión", JOptionPane.WARNING_MESSAGE);
        } else {
            JOptionPane.showMessageDialog(this,
                    "No se pudo iniciar sesión. El detalle quedó registrado.",
                    "Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void cambiarEstadoFormulario(boolean habilitado) {
        btnIniciar.setEnabled(habilitado);
        if (txtIdentificador != null) {
            txtIdentificador.setEnabled(habilitado);
        }
        txtPass.setEnabled(habilitado);
    }
    /**
     * This method is called from within the constructor to initialize the form.
     * WARNING: Do NOT modify this code. The content of this method is always
     * regenerated by the Form Editor.
     */
    @SuppressWarnings("unchecked")
    // <editor-fold defaultstate="collapsed" desc="Generated Code">//GEN-BEGIN:initComponents
    private void initComponents() {

        jPanel2 = new javax.swing.JPanel();
        jLabel3 = new javax.swing.JLabel();
        jLabel4 = new javax.swing.JLabel();
        txtIdentificador = new javax.swing.JTextField();
        txtPass = new javax.swing.JPasswordField();
        btnIniciar = new javax.swing.JButton();
        jButton1 = new javax.swing.JButton();
        jPanel4 = new javax.swing.JPanel();
        jLabel1 = new javax.swing.JLabel();
        barra = new javax.swing.JProgressBar();

        setDefaultCloseOperation(javax.swing.WindowConstants.EXIT_ON_CLOSE);
        setUndecorated(false);
        getContentPane().setLayout(new org.netbeans.lib.awtextra.AbsoluteLayout());

        jPanel2.setBackground(new java.awt.Color(153, 153, 153));
        jPanel2.setLayout(new org.netbeans.lib.awtextra.AbsoluteLayout());

        jLabel3.setFont(new java.awt.Font("Tahoma", 1, 14)); // NOI18N
        jLabel3.setText("Correo Electrónico");
        jPanel2.add(jLabel3, new org.netbeans.lib.awtextra.AbsoluteConstraints(30, 190, -1, -1));

        jLabel4.setFont(new java.awt.Font("Tahoma", 1, 14)); // NOI18N
        jLabel4.setText("Password");
        jPanel2.add(jLabel4, new org.netbeans.lib.awtextra.AbsoluteConstraints(30, 280, -1, -1));

        txtPass.setBorder(null);
        jPanel2.add(txtPass, new org.netbeans.lib.awtextra.AbsoluteConstraints(30, 300, 250, 35));

        btnIniciar.setBackground(new java.awt.Color(0, 0, 0));
        btnIniciar.setFont(new java.awt.Font("Times New Roman", 3, 14)); // NOI18N
        btnIniciar.setForeground(new java.awt.Color(255, 255, 255));
        btnIniciar.setText("Login");
        btnIniciar.setCursor(new java.awt.Cursor(java.awt.Cursor.DEFAULT_CURSOR));
        btnIniciar.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnIniciarActionPerformed(evt);
            }
        });
        jPanel2.add(btnIniciar, new org.netbeans.lib.awtextra.AbsoluteConstraints(30, 360, 93, 35));

        jButton1.setBackground(new java.awt.Color(204, 0, 0));
        jButton1.setFont(new java.awt.Font("Times New Roman", 3, 14)); // NOI18N
        jButton1.setForeground(new java.awt.Color(255, 255, 255));
        jButton1.setText("Salir");
        jButton1.setToolTipText("Salir de la aplicación");
        jButton1.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                jButton1ActionPerformed(evt);
            }
        });
        jPanel2.add(jButton1, new org.netbeans.lib.awtextra.AbsoluteConstraints(190, 360, 93, 35));

        jPanel4.setBackground(new java.awt.Color(0, 0, 0));

        jLabel1.setFont(new java.awt.Font("Tw Cen MT", 3, 36)); // NOI18N
        jLabel1.setForeground(new java.awt.Color(255, 255, 255));
        jLabel1.setHorizontalAlignment(javax.swing.SwingConstants.CENTER);
        jLabel1.setIcon(new javax.swing.ImageIcon(getClass().getResource("/Img/iniciar.png"))); // NOI18N
        jLabel1.setText("Iniciar Sesión");

        javax.swing.GroupLayout jPanel4Layout = new javax.swing.GroupLayout(jPanel4);
        jPanel4.setLayout(jPanel4Layout);
        jPanel4Layout.setHorizontalGroup(
            jPanel4Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addComponent(jLabel1, javax.swing.GroupLayout.DEFAULT_SIZE, 310, Short.MAX_VALUE)
        );
        jPanel4Layout.setVerticalGroup(
            jPanel4Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addComponent(jLabel1, javax.swing.GroupLayout.Alignment.TRAILING, javax.swing.GroupLayout.DEFAULT_SIZE, 110, Short.MAX_VALUE)
        );

        jPanel2.add(jPanel4, new org.netbeans.lib.awtextra.AbsoluteConstraints(0, 0, 310, 110));

        barra.setBackground(new java.awt.Color(255, 255, 255));
        barra.setForeground(new java.awt.Color(0, 110, 255));
        jPanel2.add(barra, new org.netbeans.lib.awtextra.AbsoluteConstraints(30, 130, 250, 30));

        getContentPane().add(jPanel2, new org.netbeans.lib.awtextra.AbsoluteConstraints(0, 0, 310, 430));

        pack();
    }// </editor-fold>//GEN-END:initComponents

    private void btnIniciarActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnIniciarActionPerformed
      validar();
    }//GEN-LAST:event_btnIniciarActionPerformed

    private void jButton1ActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_jButton1ActionPerformed
        cerrarAplicacion();
    }//GEN-LAST:event_jButton1ActionPerformed

    // Variables declaration - do not modify//GEN-BEGIN:variables
    private javax.swing.JProgressBar barra;
    private javax.swing.JButton btnIniciar;
    private javax.swing.JButton jButton1;
    private javax.swing.JLabel jLabel1;
    private javax.swing.JLabel jLabel3;
    private javax.swing.JLabel jLabel4;
    private javax.swing.JPanel jPanel2;
    private javax.swing.JPanel jPanel4;
    private javax.swing.JTextField txtIdentificador;
    private javax.swing.JPasswordField txtPass;
    // End of variables declaration//GEN-END:variables
}
