package Vista;

import com.restaurante.shared.config.LectorArchivoEnv;
import infraestructura.ProveedorConexionJdbc;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Frame;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermission;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Diálogo Swing para solicitar credenciales MySQL al operador cuando la conexión
 * inicial falla (clave inválida/rotada, falta .env o parámetros erróneos).
 */
public final class DialogoCredencialesMysql {

    private static final int MAX_INTENTOS = 3;
    private static final Pattern PATRON_DB_URL = Pattern.compile("(?i)^(jdbc:mysql://)([^:/?#]+)(?::(\\d+))?/([^?#]*)(.*)$");

    /** Datos capturados del operador (nunca se registran en logs). */
    public record CredencialesMysql(
            String host,
            String puerto,
            String baseDatos,
            String usuario,
            char[] clave,
            boolean guardarEnEnv
    ) {
        public void limpiarClave() {
            if (clave != null) {
                Arrays.fill(clave, '\0');
            }
        }
    }

    @FunctionalInterface
    public interface SolicitudCredenciales {
        Optional<CredencialesMysql> solicitar(CredencialesMysql sugeridas, String mensajeError);
    }

    @FunctionalInterface
    public interface PruebaConexion {
        void probar() throws SQLException;
    }

    private DialogoCredencialesMysql() {
    }

    /**
     * Verifica la conexión inicial y, si falla en entorno interactivo, solicita
     * credenciales al operador hasta conectar o cancelar (máximo {@value #MAX_INTENTOS} intentos).
     */
    public static boolean asegurarConexionInteractiva(ProveedorConexionJdbc proveedor) {
        return asegurarConexionInteractiva(
                proveedor,
                LectorArchivoEnv.ubicarArchivoEnvPredeterminado(),
                DialogoCredencialesMysql::mostrarDialogoEnEdt,
                () -> {
                    try (Connection ignored = proveedor.getConnection()) {
                        // Conexión verificada.
                    }
                },
                MAX_INTENTOS
        );
    }

    static boolean asegurarConexionInteractiva(
            ProveedorConexionJdbc proveedor,
            Path archivoEnv,
            SolicitudCredenciales solicitud,
            PruebaConexion pruebaConexion,
            int maxIntentos
    ) {
        try {
            pruebaConexion.probar();
            return true;
        } catch (SQLException | RuntimeException ex) {
            CredencialesMysql sugeridas = leerSugeridas(proveedor);
            registrarFalloConexion(archivoEnv, sugeridas, "conexionInicial", ex);
            String errorActual = describirErrorConexion(ex);

            for (int intento = 1; intento <= Math.max(1, maxIntentos); intento++) {
                Optional<CredencialesMysql> opt = solicitud.solicitar(sugeridas, errorActual);
                if (opt.isEmpty()) {
                    return false;
                }
                CredencialesMysql ingresadas = opt.get();
                try {
                    String dbUrlActual = obtenerDbUrlSilencioso(proveedor);
                    aplicarCredencialesEnSesion(ingresadas, dbUrlActual);
                    pruebaConexion.probar();
                    if (ingresadas.guardarEnEnv()) {
                        try {
                            actualizarArchivoEnv(archivoEnv, ingresadas, dbUrlActual);
                        } catch (IOException ioEx) {
                            java.util.logging.Logger.getLogger(DialogoCredencialesMysql.class.getName())
                                    .warning("Conexión OK, pero no se pudo actualizar .env: " + ioEx.getMessage());
                        }
                    }
                    return true;
                } catch (SQLException | RuntimeException retryEx) {
                    registrarFalloConexion(archivoEnv, ingresadas, "reintento" + intento, retryEx);
                    errorActual = describirErrorConexion(retryEx);
                    sugeridas = new CredencialesMysql(
                            ingresadas.host(),
                            ingresadas.puerto(),
                            ingresadas.baseDatos(),
                            ingresadas.usuario(),
                            new char[0],
                            ingresadas.guardarEnEnv()
                    );
                } finally {
                    ingresadas.limpiarClave();
                }
            }
            return false;
        }
    }

    static String describirErrorConexion(Throwable error) {
        Throwable raiz = error;
        while (raiz != null && raiz.getCause() != null && raiz.getCause() != raiz) {
            raiz = raiz.getCause();
        }
        String raw = raiz != null && raiz.getMessage() != null && !raiz.getMessage().isBlank()
                ? raiz.getMessage().trim()
                : (error != null && error.getMessage() != null ? error.getMessage().trim() : "Error desconocido");
        String lower = raw.toLowerCase(Locale.ROOT);
        if (lower.contains("access denied") || (raiz instanceof SQLException sqlEx && sqlEx.getErrorCode() == 1045)) {
            return "Acceso denegado por MySQL (usuario o clave incorrectos).";
        }
        if (lower.contains("communications link failure") || lower.contains("connection refused")) {
            return "No se pudo conectar con el servidor MySQL. Verifique que esté iniciado, host y puerto.";
        }
        if (lower.contains("unknown database")) {
            return "La base de datos indicada no existe en el servidor MySQL.";
        }
        if (lower.contains("falta configurar")) {
            return "Faltan credenciales de MySQL en el archivo .env.";
        }
        return raw.length() > 180 ? raw.substring(0, 180) + "..." : raw;
    }

    /** Log de diagnostico junto al .env efectivo: {@code <dir del .env>/logs/conexion-mysql.log}. */
    static Path rutaLogConexion(Path archivoEnv) {
        Path destino = archivoEnv != null ? archivoEnv.toAbsolutePath() : Path.of(".env").toAbsolutePath();
        Path padre = destino.getParent();
        if (padre == null) {
            padre = Path.of("").toAbsolutePath();
        }
        return padre.resolve("logs").resolve("conexion-mysql.log");
    }

    /**
     * Registra el detalle tecnico del fallo de conexion (host/puerto/BD/usuario,
     * SQLState, codigo de vendor y pila de la causa raiz). Nunca incluye la clave.
     * Best-effort: si el archivo no se puede escribir solo deja aviso en el log de la app.
     */
    static void registrarFalloConexion(Path archivoEnv, CredencialesMysql cred, String etapa, Throwable error) {
        try {
            Path log = rutaLogConexion(archivoEnv);
            Files.createDirectories(log.getParent());
            Throwable raiz = error;
            while (raiz != null && raiz.getCause() != null && raiz.getCause() != raiz) {
                raiz = raiz.getCause();
            }
            StringBuilder sqlInfo = new StringBuilder();
            for (Throwable t = error; t != null; t = t.getCause()) {
                if (t instanceof SQLException sqlEx) {
                    sqlInfo.append(" [SQLState=").append(sqlEx.getSQLState())
                            .append(", vendorCode=").append(sqlEx.getErrorCode()).append(']');
                }
                if (t.getCause() == t) break;
            }
            java.io.StringWriter pila = new java.io.StringWriter();
            (raiz != null ? raiz : error).printStackTrace(new java.io.PrintWriter(pila));
            String entrada = "[" + java.time.LocalDateTime.now() + "] etapa=" + etapa
                    + " host=" + unaLinea(cred != null ? cred.host() : null)
                    + " puerto=" + unaLinea(cred != null ? cred.puerto() : null)
                    + " bd=" + unaLinea(cred != null ? cred.baseDatos() : null)
                    + " usuario=" + unaLinea(cred != null ? cred.usuario() : null)
                    + " guardarEnEnv=" + (cred != null && cred.guardarEnEnv())
                    + " env=" + unaLinea(rutaLogConexion(archivoEnv).getParent().getParent().resolve(".env").toString())
                    + " errorAmigable=" + unaLinea(describirErrorConexion(error))
                    + " excepcionRaiz=" + (raiz != null ? raiz.getClass().getName() + ": " + unaLinea(raiz.getMessage()) : "null")
                    + sqlInfo + System.lineSeparator() + pila + "---" + System.lineSeparator();
            Files.writeString(log, entrada, StandardCharsets.UTF_8,
                    java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
            aplicarPermisosRestringidos(log);
        } catch (IOException | RuntimeException ioEx) {
            java.util.logging.Logger.getLogger(DialogoCredencialesMysql.class.getName())
                    .warning("No se pudo registrar el fallo de conexión MySQL en log: " + ioEx.getMessage());
        }
    }

    private static String unaLinea(String valor) {
        return valor == null ? "" : valor.replaceAll("[\\r\\n]+", " ").trim();
    }

    static CredencialesMysql leerSugeridas(ProveedorConexionJdbc proveedor) {
        String host = "127.0.0.1";
        String puerto = "3306";
        String baseDatos = "restaurante";
        String usuario = "root";
        try {
            String url = obtenerDbUrlSilencioso(proveedor);
            if (url != null && !url.isBlank()) {
                Matcher m = PATRON_DB_URL.matcher(url.trim());
                if (m.matches()) {
                    host = m.group(2);
                    if (m.group(3) != null && !m.group(3).isBlank()) {
                        puerto = m.group(3);
                    }
                    if (m.group(4) != null && !m.group(4).isBlank()) {
                        baseDatos = m.group(4);
                    }
                }
            }
            host = primeroNoVacio(proveedor.settingConfigurado("DB_HOST"), proveedor.settingConfigurado("MYSQL_HOST"), host);
            puerto = primeroNoVacio(proveedor.settingConfigurado("DB_PORT"), proveedor.settingConfigurado("MYSQL_PORT"), puerto);
            baseDatos = primeroNoVacio(proveedor.settingConfigurado("DB_NAME"), proveedor.settingConfigurado("MYSQL_DATABASE"), baseDatos);
            usuario = primeroNoVacio(proveedor.settingConfigurado("DB_USER"), proveedor.settingConfigurado("MYSQL_USER"), usuario);
        } catch (SQLException ignored) {
            // Se conservan valores sugeridos por defecto.
        }
        return new CredencialesMysql(host, puerto, baseDatos, usuario, new char[0], false);
    }

    static void aplicarCredencialesEnSesion(CredencialesMysql cred, String dbUrlActual) {
        String host = limpiar(cred.host(), "127.0.0.1");
        String puerto = limpiar(cred.puerto(), "3306");
        String db = limpiar(cred.baseDatos(), "restaurante");
        String user = limpiar(cred.usuario(), "root");
        String pass = cred.clave() != null ? new String(cred.clave()) : "";

        System.setProperty("MYSQL_HOST", host);
        System.setProperty("DB_HOST", host);
        System.setProperty("MYSQL_PORT", puerto);
        System.setProperty("DB_PORT", puerto);
        System.setProperty("MYSQL_DATABASE", db);
        System.setProperty("DB_NAME", db);
        System.setProperty("MYSQL_USER", user);
        System.setProperty("DB_USER", user);
        System.setProperty("MYSQL_PASSWORD", pass);
        System.setProperty("DB_PASSWORD", pass);
        if (dbUrlActual != null && !dbUrlActual.isBlank()) {
            System.setProperty("DB_URL", reescribirDbUrl(dbUrlActual, host, puerto, db));
        }
        ProveedorConexionJdbc.limpiarPool();
    }

    static String reescribirDbUrl(String urlOriginal, String host, String puerto, String baseDatos) {
        Matcher m = PATRON_DB_URL.matcher(urlOriginal.trim());
        if (!m.matches()) {
            return "jdbc:mysql://" + host + ":" + puerto + "/" + baseDatos;
        }
        return m.group(1) + host + ":" + puerto + "/" + baseDatos + m.group(5);
    }

    static void actualizarArchivoEnv(Path archivoEnv, CredencialesMysql cred, String dbUrlActual) throws IOException {
        Path destino = archivoEnv != null ? archivoEnv : Path.of(".env");
        Path padre = destino.getParent();
        if (padre != null) {
            Files.createDirectories(padre);
        }

        String host = limpiar(cred.host(), "127.0.0.1");
        String puerto = limpiar(cred.puerto(), "3306");
        String db = limpiar(cred.baseDatos(), "restaurante");
        String user = limpiar(cred.usuario(), "root");
        String pass = cred.clave() != null ? new String(cred.clave()) : "";

        Map<String, String> obligatorias = new LinkedHashMap<>();
        obligatorias.put("MYSQL_HOST", host);
        obligatorias.put("MYSQL_PORT", puerto);
        obligatorias.put("MYSQL_DATABASE", db);
        obligatorias.put("MYSQL_USER", user);
        obligatorias.put("MYSQL_PASSWORD", pass);

        Map<String, String> aliasOpcionales = Map.of(
                "DB_HOST", host,
                "DB_PORT", puerto,
                "DB_NAME", db,
                "DB_USER", user,
                "DB_PASSWORD", pass,
                "DB_URL", dbUrlActual != null && !dbUrlActual.isBlank()
                        ? reescribirDbUrl(dbUrlActual, host, puerto, db) : ""
        );

        String eol = "\n";
        List<String> lineasSalida = new ArrayList<>();
        Set<ClaveEnv> escritas = EnumSet.noneOf(ClaveEnv.class);

        if (Files.isRegularFile(destino)) {
            byte[] rawBytes = Files.readAllBytes(destino);
            String contenido = new String(rawBytes, StandardCharsets.UTF_8);
            if (contenido.contains("\r\n")) {
                eol = "\r\n";
            }
            String[] lineas = contenido.split("\\r?\\n", -1);
            int limite = lineas.length;
            if (limite > 0 && lineas[limite - 1].isEmpty()) {
                limite--;
            }
            for (int i = 0; i < limite; i++) {
                String linea = lineas[i];
                String recortada = linea.startsWith("\uFEFF") ? linea.substring(1).trim() : linea.trim();
                int eq = recortada.indexOf('=');
                if (!recortada.isEmpty() && !recortada.startsWith("#") && eq > 0) {
                    String clave = recortada.substring(0, eq).trim();
                    if (obligatorias.containsKey(clave)) {
                        lineasSalida.add(clave + "=" + formatearValorEnv(obligatorias.get(clave)));
                        marcarEscrita(clave, escritas);
                        continue;
                    }
                    if (aliasOpcionales.containsKey(clave) && !aliasOpcionales.get(clave).isEmpty()) {
                        lineasSalida.add(clave + "=" + formatearValorEnv(aliasOpcionales.get(clave)));
                        continue;
                    }
                }
                lineasSalida.add(linea);
            }
        }

        for (Map.Entry<String, String> entry : obligatorias.entrySet()) {
            ClaveEnv enumKey = ClaveEnv.valueOf(entry.getKey());
            if (!escritas.contains(enumKey)) {
                lineasSalida.add(entry.getKey() + "=" + formatearValorEnv(entry.getValue()));
            }
        }

        String nuevoContenido = String.join(eol, lineasSalida) + eol;
        Path temporal = destino.resolveSibling(destino.getFileName().toString() + ".tmp");
        Files.writeString(temporal, nuevoContenido, StandardCharsets.UTF_8);
        aplicarPermisosRestringidos(temporal);
        try {
            Files.move(temporal, destino, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ex) {
            Files.move(temporal, destino, StandardCopyOption.REPLACE_EXISTING);
        }
        aplicarPermisosRestringidos(destino);
    }

    private enum ClaveEnv {
        MYSQL_HOST, MYSQL_PORT, MYSQL_DATABASE, MYSQL_USER, MYSQL_PASSWORD
    }

    private static void marcarEscrita(String clave, Set<ClaveEnv> escritas) {
        try {
            escritas.add(ClaveEnv.valueOf(clave));
        } catch (IllegalArgumentException ignored) {
        }
    }

    private static String formatearValorEnv(String valor) {
        if (valor == null) {
            return "";
        }
        if (valor.isEmpty()) {
            return "";
        }
        if (valor.contains(" ") || valor.contains("#") || valor.contains("'") || valor.contains("\"")) {
            return "\"" + valor.replace("\"", "\\\"") + "\"";
        }
        return valor;
    }

    private static void aplicarPermisosRestringidos(Path archivo) {
        try {
            Set<PosixFilePermission> perms = EnumSet.of(
                    PosixFilePermission.OWNER_READ,
                    PosixFilePermission.OWNER_WRITE
            );
            Files.setPosixFilePermissions(archivo, perms);
        } catch (UnsupportedOperationException | IOException ignored) {
            // Windows / FS sin POSIX: se conserva ACL heredada.
        }
    }

    private static Optional<CredencialesMysql> mostrarDialogoEnEdt(CredencialesMysql sugeridas, String mensajeError) {
        @SuppressWarnings("unchecked")
        final Optional<CredencialesMysql>[] resultado = new Optional[]{Optional.empty()};
        Runnable tarea = () -> resultado[0] = mostrarDialogoModal(null, sugeridas, mensajeError);
        if (SwingUtilities.isEventDispatchThread()) {
            tarea.run();
        } else {
            try {
                SwingUtilities.invokeAndWait(tarea);
            } catch (Exception ex) {
                return Optional.empty();
            }
        }
        return resultado[0];
    }

    private static Optional<CredencialesMysql> mostrarDialogoModal(Frame owner, CredencialesMysql sugeridas, String mensajeError) {
        JDialog dialogo = new JDialog(owner, "Conexión a MySQL — Restaurante 2026", true);
        dialogo.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        dialogo.setLayout(new BorderLayout(10, 10));

        JPanel cabecera = new JPanel(new BorderLayout(4, 4));
        cabecera.setBackground(new Color(0, 102, 102));
        cabecera.setBorder(BorderFactory.createEmptyBorder(12, 16, 12, 16));
        JLabel lblTitulo = new JLabel("No se pudo conectar a MySQL");
        lblTitulo.setFont(new Font("Segoe UI", Font.BOLD, 15));
        lblTitulo.setForeground(Color.WHITE);
        JLabel lblSub = new JLabel("<html><body style='width:380px'>" + escaparHtml(mensajeError)
                + "<br>Ingrese el usuario y clave de MySQL para continuar.</body></html>");
        lblSub.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        lblSub.setForeground(new Color(224, 244, 244));
        JPanel filaCab = new JPanel(new BorderLayout(8, 0));
        filaCab.setOpaque(false);
        filaCab.add(lblTitulo, BorderLayout.WEST);
        filaCab.add(new ControlEscalaTexto(Color.WHITE, new Color(0, 76, 76)), BorderLayout.EAST);
        JLabel lblLog = new JLabel("Detalle técnico del fallo guardado en: "
                + rutaLogConexion(LectorArchivoEnv.ubicarArchivoEnvPredeterminado()));
        lblLog.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        lblLog.setForeground(new Color(224, 244, 244));
        cabecera.add(filaCab, BorderLayout.NORTH);
        cabecera.add(lblSub, BorderLayout.CENTER);
        cabecera.add(lblLog, BorderLayout.SOUTH);
        dialogo.add(cabecera, BorderLayout.NORTH);

        JTextField txtHost = new JTextField(sugeridas.host(), 22);
        JTextField txtPuerto = new JTextField(sugeridas.puerto(), 8);
        JTextField txtDb = new JTextField(sugeridas.baseDatos(), 22);
        JTextField txtUsuario = new JTextField(sugeridas.usuario(), 22);
        JPasswordField txtClave = new JPasswordField(22);
        JCheckBox chkGuardar = new JCheckBox("Guardar estas credenciales en el archivo .env", sugeridas.guardarEnEnv());

        JPanel form = new JPanel(new GridBagLayout());
        form.setBorder(BorderFactory.createEmptyBorder(8, 16, 4, 16));
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(4, 4, 4, 4);
        g.anchor = GridBagConstraints.WEST;

        agregarFila(form, g, 0, "Servidor MySQL:", txtHost);
        agregarFila(form, g, 1, "Puerto:", txtPuerto);
        agregarFila(form, g, 2, "Base de datos:", txtDb);
        agregarFila(form, g, 3, "Usuario MySQL:", txtUsuario);
        agregarFila(form, g, 4, "Clave MySQL:", txtClave);

        g.gridx = 0;
        g.gridy = 5;
        g.gridwidth = 2;
        g.insets = new Insets(8, 4, 2, 4);
        form.add(chkGuardar, g);
        dialogo.add(form, BorderLayout.CENTER);

        final boolean[] confirmado = {false};
        JButton btnConectar = new JButton("Conectar");
        btnConectar.setFont(new Font("Segoe UI", Font.BOLD, 12));
        btnConectar.addActionListener(e -> {
            confirmado[0] = true;
            dialogo.dispose();
        });
        JButton btnCancelar = new JButton("Cancelar");
        btnCancelar.addActionListener(e -> dialogo.dispose());

        JPanel botones = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 8));
        botones.setBorder(BorderFactory.createEmptyBorder(0, 12, 8, 12));
        botones.add(btnCancelar);
        botones.add(btnConectar);
        dialogo.add(botones, BorderLayout.SOUTH);

        dialogo.getRootPane().setDefaultButton(btnConectar);
        EscalaTexto.aplicar(dialogo);
        dialogo.pack();
        dialogo.setResizable(true);
        java.awt.Dimension prefCred = dialogo.getPreferredSize();
        EscalaTexto.ajustarTamanoVentana(dialogo,
                Math.max(520, prefCred.width + 24),
                Math.max(420, prefCred.height + 24),
                460, 360);
        dialogo.setLocationRelativeTo(owner);
        dialogo.addWindowListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowOpened(java.awt.event.WindowEvent e) {
                txtClave.requestFocusInWindow();
            }
        });
        dialogo.setVisible(true);

        if (!confirmado[0]) {
            Arrays.fill(txtClave.getPassword(), '\0');
            return Optional.empty();
        }
        return Optional.of(new CredencialesMysql(
                txtHost.getText().trim(),
                txtPuerto.getText().trim(),
                txtDb.getText().trim(),
                txtUsuario.getText().trim(),
                txtClave.getPassword(),
                chkGuardar.isSelected()
        ));
    }

    private static void agregarFila(JPanel panel, GridBagConstraints g, int fila, String etiqueta, java.awt.Component campo) {
        g.gridwidth = 1;
        g.gridx = 0;
        g.gridy = fila;
        g.weightx = 0;
        g.fill = GridBagConstraints.NONE;
        panel.add(new JLabel(etiqueta), g);
        g.gridx = 1;
        g.weightx = 1;
        g.fill = GridBagConstraints.HORIZONTAL;
        panel.add(campo, g);
    }

    private static String obtenerDbUrlSilencioso(ProveedorConexionJdbc proveedor) {
        try {
            return proveedor.settingConfigurado("DB_URL");
        } catch (SQLException ex) {
            return null;
        }
    }

    private static String primeroNoVacio(String a, String b, String defecto) {
        if (a != null && !a.isBlank()) {
            return a.trim();
        }
        if (b != null && !b.isBlank()) {
            return b.trim();
        }
        return defecto;
    }

    private static String limpiar(String valor, String defecto) {
        return valor != null && !valor.isBlank() ? valor.trim() : defecto;
    }

    private static String escaparHtml(String texto) {
        if (texto == null) {
            return "";
        }
        return texto.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;");
    }
}
