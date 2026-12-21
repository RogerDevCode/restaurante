package Modelo;

import com.restaurante.shared.dto.SolicitudLoginDto;
import com.restaurante.shared.seguridad.CodificadorContrasenaPbkdf2;
import com.restaurante.shared.seguridad.SoporteCifradoLicencia;
import infraestructura.PasswordHasher;
import infraestructura.ProveedorConexionJdbc;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Arrays;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.logging.Level;
import java.util.logging.Logger;

public class LoginDao implements AutenticacionRepositorio {
    private static final Logger LOGGER = Logger.getLogger(LoginDao.class.getName());
    private static final Pattern PATRON_CORREO = Pattern.compile(
            "^[A-Z0-9.!#$%&'*+/=?^_`{|}~-]+@(?:[A-Z0-9](?:[A-Z0-9-]{0,61}[A-Z0-9])?\\.)+[A-Z]{2,63}$",
            Pattern.CASE_INSENSITIVE);
    private final ProveedorConexionJdbc conexiones;
    private final PasswordHasher passwordHasher;
    private final CodificadorContrasenaPbkdf2 codificadorCompartido;
    private final ConfiguracionRepositorio configuracionRepo;
    private final SoporteCifradoLicencia cifrado;

    public LoginDao() {
        this(new ProveedorConexionJdbc(), new PasswordHasher(), new ConfiguracionSistemaDao());
    }

    public LoginDao(ProveedorConexionJdbc conexiones, PasswordHasher passwordHasher) {
        this(conexiones, passwordHasher, new ConfiguracionSistemaDao(conexiones));
    }

    public LoginDao(ProveedorConexionJdbc conexiones, PasswordHasher passwordHasher, ConfiguracionRepositorio configuracionRepo) {
        this(conexiones, passwordHasher, configuracionRepo, SoporteCifradoLicencia.getInstancia());
    }

    public LoginDao(
            ProveedorConexionJdbc conexiones,
            PasswordHasher passwordHasher,
            ConfiguracionRepositorio configuracionRepo,
            SoporteCifradoLicencia cifrado) {
        if (conexiones == null || passwordHasher == null) {
            throw ErrorAplicacionException.validacion("Las dependencias de autenticación son obligatorias.");
        }
        this.conexiones = conexiones;
        this.passwordHasher = passwordHasher;
        this.codificadorCompartido = new CodificadorContrasenaPbkdf2();
        this.configuracionRepo = configuracionRepo != null ? configuracionRepo : new ConfiguracionSistemaDao(conexiones);
        this.cifrado = cifrado != null ? cifrado : SoporteCifradoLicencia.getInstancia();
    }

    public ConfiguracionRepositorio getConfiguracionRepo() {
        return configuracionRepo;
    }

    @Override
    public Optional<Usuario> autenticar(String correo, String clave) {
        if (correo == null || correo.trim().isEmpty() || clave == null || clave.isEmpty()) {
            throw ErrorAplicacionException.validacion("El correo y la contraseña son obligatorios.");
        }
        String sqlUsuario = """
            SELECT id, nombre, correo, pass, rol
            FROM usuarios
            WHERE (correo = ? OR nombre = ?)
              AND (activo = 1 OR activo IS NULL)
            ORDER BY id ASC
            LIMIT 1
            """;
        Usuario usuario = null;
        String contrasenaGuardada = null;
        try (Connection conLectura = conexiones.getConnection();
             PreparedStatement psLectura = conLectura.prepareStatement(sqlUsuario)) {
            String identificador = correo.trim();
            psLectura.setString(1, identificador);
            psLectura.setString(2, identificador);
            try (ResultSet rs = psLectura.executeQuery()) {
                if (rs.next()) {
                    usuario = new Usuario();
                    usuario.setId(rs.getInt("id"));
                    usuario.setNombre(rs.getString("nombre"));
                    usuario.setCorreo(rs.getString("correo"));
                    usuario.setRol(rs.getString("rol"));
                    contrasenaGuardada = rs.getString("pass");
                }
            }
        } catch (SQLException exLectura) {
            throw new DataAccessException("No se pudo validar el usuario.", exLectura);
        }

        if (usuario == null || !rolReconocido(usuario.getRol())) {
            // F-28: Ejecutar verificación dummy con costo PBKDF2 idéntico para evitar timing attack de enumeración de usuarios
            char[] dummy = clave != null ? clave.toCharArray() : new char[0];
            try {
                codificadorCompartido.verificarDummyAntiTiming(dummy);
            } finally {
                Arrays.fill(dummy, '\0');
            }
            ErrorAplicacionException.registrarAdvertencia("Intento de inicio de sesión rechazado.");
            return Optional.empty();
        }

        // 1. Verificación preliminar de bloqueo sin retener transacciones
        try (Connection conCheck = conexiones.getConnection()) {
            long ahora = obtenerAhoraServidorMs(conCheck);
            EstadoIntentosLogin estado = leerEstadoIntentos(conCheck, usuario.getId(), false);
            if (estado.bloqueadoHastaMs() > ahora) {
                return Optional.empty();
            }
        } catch (SQLException exCheck) {
            throw new DataAccessException("No se pudo consultar el estado de intentos.", exCheck);
        }

        // 2. N-06: Verificación de hash PBKDF2 (600k iteraciones) en memoria FUERA de cualquier transacción o lock
        boolean claveValida = verificarClaveEnMemoria(clave, contrasenaGuardada);

        // 3. N-07: Actualización transaccional de intentos con reintento acotado ante deadlock (1213 / 1205)
        int maxReintentos = 3;
        for (int intento = 1; intento <= maxReintentos; intento++) {
            try (Connection conexion = conexiones.getConnection()) {
                boolean autoCommitPrevio = conexion.getAutoCommit();
                conexion.setAutoCommit(false);
                try {
                    long ahora = obtenerAhoraServidorMs(conexion);
                    EstadoIntentosLogin estado = leerEstadoIntentos(conexion, usuario.getId(), true);
                    if (estado.bloqueadoHastaMs() > ahora) {
                        conexion.commit();
                        return Optional.empty();
                    }
                    if (estado.bloqueadoHastaMs() > 0) {
                        borrarEstadoIntentos(conexion, usuario.getId());
                        estado = new EstadoIntentosLogin(0, 0);
                    }

                    if (!claveValida) {
                        int fallos = estado.intentos() + 1;
                        long bloqueoHasta = fallos >= MAX_INTENTOS_LOGIN
                                ? ahora + DURACION_BLOQUEO_LOGIN_MS : 0;
                        guardarEstadoIntentos(conexion, usuario.getId(), fallos, bloqueoHasta);
                        conexion.commit();
                        ErrorAplicacionException.registrarAdvertencia("Intento de inicio de sesión rechazado.");
                        return Optional.empty();
                    }

                    borrarEstadoIntentos(conexion, usuario.getId());
                    migrarHashSiEsNecesario(conexion, usuario.getId(), clave, contrasenaGuardada);
                    conexion.commit();
                    return Optional.of(usuario);
                } catch (SQLException exTx) {
                    try { conexion.rollback(); } catch (SQLException rollback) { exTx.addSuppressed(rollback); }
                    if (esDeadlock(exTx) && intento < maxReintentos) {
                        try {
                            Thread.sleep(20L * intento);
                        } catch (InterruptedException ie) {
                            Thread.currentThread().interrupt();
                        }
                        continue;
                    }
                    throw exTx;
                } finally {
                    try { conexion.setAutoCommit(autoCommitPrevio); } catch (SQLException ignored) { }
                }
            } catch (SQLException ex) {
                if (esDeadlock(ex) && intento < maxReintentos) {
                    continue;
                }
                throw new DataAccessException("No se pudo validar el usuario.", ex);
            }
        }
        return Optional.empty();
    }

    private boolean esDeadlock(SQLException ex) {
        return ex.getErrorCode() == 1213 || ex.getErrorCode() == 1205
                || (ex.getMessage() != null && ex.getMessage().contains("Deadlock"));
    }

    private static final int MAX_INTENTOS_LOGIN = 5;
    private static final long DURACION_BLOQUEO_LOGIN_MS = 30_000L;
    private record EstadoIntentosLogin(int intentos, long bloqueadoHastaMs) { }

    private long obtenerAhoraServidorMs(Connection conexion) throws SQLException {
        try (PreparedStatement ps = conexion.prepareStatement(
                "SELECT CAST(FLOOR(UNIX_TIMESTAMP(CURRENT_TIMESTAMP(3)) * 1000) AS UNSIGNED)");
             ResultSet rs = ps.executeQuery()) {
            if (!rs.next()) throw new SQLException("La BD no devolvió su hora actual.");
            return rs.getLong(1);
        }
    }

    private EstadoIntentosLogin leerEstadoIntentos(Connection conexion, int usuarioId, boolean bloquearFila) throws SQLException {
        String sql = "SELECT intentos, bloqueado_hasta_ms FROM login_intentos WHERE usuario_id = ?"
                + (bloquearFila ? " FOR UPDATE" : "");
        try (PreparedStatement ps = conexion.prepareStatement(sql)) {
            ps.setInt(1, usuarioId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? new EstadoIntentosLogin(rs.getInt(1), rs.getLong(2))
                        : new EstadoIntentosLogin(0, 0);
            }
        }
    }

    private void guardarEstadoIntentos(Connection conexion, int usuarioId, int intentos, long bloqueoHasta) throws SQLException {
        try (PreparedStatement ps = conexion.prepareStatement("""
                INSERT INTO login_intentos (usuario_id, intentos, bloqueado_hasta_ms)
                VALUES (?, ?, ?)
                ON DUPLICATE KEY UPDATE intentos = VALUES(intentos), bloqueado_hasta_ms = VALUES(bloqueado_hasta_ms)
                """)) {
            ps.setInt(1, usuarioId);
            ps.setInt(2, intentos);
            ps.setLong(3, bloqueoHasta);
            ps.executeUpdate();
        }
    }

    private void borrarEstadoIntentos(Connection conexion, int usuarioId) throws SQLException {
        try (PreparedStatement ps = conexion.prepareStatement("DELETE FROM login_intentos WHERE usuario_id = ?")) {
            ps.setInt(1, usuarioId);
            ps.executeUpdate();
        }
    }

    public Usuario log(String correo, String pass) {
        return autenticar(correo, pass).orElseGet(Usuario::new);
    }

    public boolean Registrar(Usuario reg) {
        validarRegistro(reg);
        String sql = """
            INSERT INTO usuarios (nombre, correo, pass, rol)
            VALUES (?, ?, ?, ?)
            """;
        try (Connection conexion = conexiones.getConnection();
                PreparedStatement sentencia = conexion.prepareStatement(sql)) {
            sentencia.setString(1, reg.getNombre());
            sentencia.setString(2, normalizarCorreoRegistro(reg.getCorreo()));
            sentencia.setString(3, passwordHasher.hash(reg.getPassword().toCharArray()));
            sentencia.setString(4, reg.getRol());
            return ErrorAplicacionException.resultadoUnaFila(
                    sentencia.executeUpdate(), "registrar usuario");
        } catch (SQLException ex) {
            if (ex.getErrorCode() == 1062) {
                if (ex.getMessage() != null && ex.getMessage().contains("uq_usuarios_nombre")) {
                    throw new ErrorAplicacionException("Ese nombre de usuario ya está registrado.", ex, Level.WARNING);
                }
                throw new ErrorAplicacionException("El correo electrónico ya está registrado.", ex, Level.WARNING);
            }
            throw new DataAccessException("No se pudo registrar el usuario.", ex);
        }
    }

    private boolean verificarClaveEnMemoria(String clave, String guardada) {
        char[] contrasena = clave != null ? clave.toCharArray() : new char[0];
        try {
            if (guardada == null) {
                codificadorCompartido.verificarDummyAntiTiming(contrasena);
                return false;
            }
            if (!passwordHasher.esHash(guardada)) {
                if (!codificadorCompartido.esPrefijoPbkdf2(guardada)) {
                    // Normaliza latencia frente a cuentas ya migradas a PBKDF2
                    codificadorCompartido.verificarDummyAntiTiming(contrasena);
                    return codificadorCompartido.verificar(contrasena, guardada);
                }
                codificadorCompartido.verificarDummyAntiTiming(contrasena);
                return false;
            }
            return passwordHasher.verificar(contrasena, guardada);
        } catch (ErrorAplicacionException | IllegalArgumentException ex) {
            codificadorCompartido.verificarDummyAntiTiming(contrasena);
            return false;
        } finally {
            Arrays.fill(contrasena, '\0');
        }
    }

    private void migrarHashSiEsNecesario(Connection conexion, int id, String clave, String guardada) throws SQLException {
        if (guardada == null || passwordHasher.esHash(guardada)) {
            return;
        }
        char[] contrasena = clave.toCharArray();
        try {
            String hashNuevo = passwordHasher.hash(contrasena);
            String sql = """
                UPDATE usuarios
                SET pass = ?
                WHERE id = ? AND BINARY pass = BINARY ?
                """;
            try (PreparedStatement sentencia = conexion.prepareStatement(sql)) {
                sentencia.setString(1, hashNuevo);
                sentencia.setInt(2, id);
                sentencia.setString(3, guardada);
                sentencia.executeUpdate();
            }
        } finally {
            Arrays.fill(contrasena, '\0');
        }
    }

    private boolean rolReconocido(String rol) {
        return Servicio.RolesSistema.reconocido(rol);
    }

    public static final int LONGITUD_MINIMA_CONTRASENA = 4;

    public static int contarLongitudSinEspacios(char[] chars) {
        if (chars == null) return 0;
        int count = 0;
        for (char c : chars) {
            if (!Character.isWhitespace(c)) {
                count++;
            }
        }
        return count;
    }

    public static boolean esBlanco(char[] chars) {
        if (chars == null || chars.length == 0) return true;
        for (char c : chars) {
            if (!Character.isWhitespace(c)) {
                return false;
            }
        }
        return true;
    }

    public static void validarLongitudContrasena(char[] password) {
        if (password == null || password.length == 0 || esBlanco(password)) {
            throw ErrorAplicacionException.validacion("La contraseña es obligatoria.");
        }
        if (contarLongitudSinEspacios(password) < LONGITUD_MINIMA_CONTRASENA) {
            throw ErrorAplicacionException.validacion(
                    "La contraseña debe tener al menos " + LONGITUD_MINIMA_CONTRASENA + " caracteres.");
        }
        if (password.length > SolicitudLoginDto.MAX_LONGITUD_CLAVE) {
            throw ErrorAplicacionException.validacion(
                    "La contraseña no puede superar los " + SolicitudLoginDto.MAX_LONGITUD_CLAVE + " caracteres.");
        }
    }

    public static void validarLongitudContrasena(String password) {
        if (password == null) {
            validarLongitudContrasena((char[]) null);
            return;
        }
        char[] chars = password.toCharArray();
        try {
            validarLongitudContrasena(chars);
        } finally {
            java.util.Arrays.fill(chars, '\0');
        }
    }

    private void validarRegistro(Usuario reg) {
        if (reg == null || reg.getNombre() == null || reg.getNombre().trim().isEmpty()
                || reg.getCorreo() == null || reg.getCorreo().trim().isEmpty()
                || reg.getRol() == null || reg.getRol().trim().isEmpty()) {
            throw ErrorAplicacionException.validacion("Todos los datos del usuario son obligatorios.");
        }
        validarLongitudContrasena(reg.getPassword());
        if (!Servicio.RolesSistema.reconocido(reg.getRol())) {
            throw ErrorAplicacionException.validacion("El rol del usuario no es válido.");
        }
        reg.setNombre(NombreUsuario.normalizar(reg.getNombre()));
        normalizarCorreoRegistro(reg.getCorreo());
    }

    public static String normalizarCorreoRegistro(String correo) {
        if (correo == null) {
            throw ErrorAplicacionException.validacion("El correo electrónico es obligatorio.");
        }
        String normalizado = correo.trim().toLowerCase(Locale.ROOT);
        int arroba = normalizado.lastIndexOf('@');
        if (normalizado.length() > 254 || arroba < 1 || arroba > 64
                || !PATRON_CORREO.matcher(normalizado).matches()) {
            throw ErrorAplicacionException.validacion("Ingresa un correo electrónico válido.");
        }
        return normalizado;
    }

    public List<Usuario> ListarUsuarios() {
        List<Usuario> usuarios = new ArrayList<>();
        String sql = """
            SELECT id, nombre, correo, pass, rol, activo
            FROM usuarios
            ORDER BY id ASC
            """;
        try (Connection conexion = conexiones.getConnection()) {
            try (PreparedStatement sentencia = conexion.prepareStatement(sql);
                 ResultSet resultados = sentencia.executeQuery()) {
                while (resultados.next()) {
                    Usuario usuario = new Usuario();
                    usuario.setId(resultados.getInt("id"));
                    usuario.setNombre(resultados.getString("nombre"));
                    usuario.setCorreo(resultados.getString("correo"));
                    usuario.setRol(resultados.getString("rol"));
                    try {
                        Object act = resultados.getObject("activo");
                        // MySQL TINYINT(1) llega como Boolean; otros motores como Number.
                        boolean activo;
                        if (act == null) {
                            activo = true;
                        } else if (act instanceof Boolean b) {
                            activo = b;
                        } else if (act instanceof Number n) {
                            activo = n.intValue() == 1;
                        } else {
                            activo = "1".equals(act.toString()) || "true".equalsIgnoreCase(act.toString());
                        }
                        usuario.setActivo(activo);
                    } catch (SQLException ignored) {
                        usuario.setActivo(true);
                    }
                    usuarios.add(usuario);
                }
            } catch (SQLException ex) {
                if (ex.getErrorCode() == 1054) {
                    return listarUsuariosSinColumnaActivo(conexion);
                }
                throw ex;
            }
        } catch (SQLException ex) {
            throw new DataAccessException("No se pudieron listar los usuarios.", ex);
        }
        return usuarios;
    }

    private List<Usuario> listarUsuariosSinColumnaActivo(Connection conexion) throws SQLException {
        List<Usuario> usuarios = new ArrayList<>();
        String sql = """
            SELECT id, nombre, correo, pass, rol
            FROM usuarios
            ORDER BY id ASC
            """;
        try (PreparedStatement sentencia = conexion.prepareStatement(sql);
             ResultSet resultados = sentencia.executeQuery()) {
            while (resultados.next()) {
                Usuario usuario = new Usuario();
                usuario.setId(resultados.getInt("id"));
                usuario.setNombre(resultados.getString("nombre"));
                usuario.setCorreo(resultados.getString("correo"));
                usuario.setRol(resultados.getString("rol"));
                usuario.setActivo(true);
                usuarios.add(usuario);
            }
        }
        return usuarios;
    }

    public boolean cambiarContrasena(int idUsuario, char[] nuevaClave) {
        if (idUsuario <= 0) {
            throw ErrorAplicacionException.validacion("El identificador de usuario no es válido.");
        }
        validarLongitudContrasena(nuevaClave);
        String nuevoHash = passwordHasher.hash(nuevaClave);
        String sql = "UPDATE usuarios SET pass = ? WHERE id = ?";
        try (Connection con = conexiones.getConnection();
             PreparedStatement st = con.prepareStatement(sql)) {
            st.setString(1, nuevoHash);
            st.setInt(2, idUsuario);
            boolean actualizado = st.executeUpdate() > 0;
            if (actualizado) {
                registrarCorteRevocacionUsuario(con, idUsuario,
                        "Corte durable de revocación de sesión por cambio de contraseña");
            }
            return actualizado;
        } catch (SQLException ex) {
            throw new DataAccessException("No se pudo cambiar la contraseña del usuario.", ex);
        }
    }

    private static void registrarCorteRevocacionUsuario(Connection con, int idUsuario, String descripcion) {
        String sql = "INSERT INTO configuracion_sistema (clave, valor, descripcion) VALUES (?, ?, ?) "
                + "ON DUPLICATE KEY UPDATE valor = GREATEST("
                + "IF(valor REGEXP '^[0-9]+$', CAST(valor AS UNSIGNED) + 1, 1), "
                + "CAST(VALUES(valor) AS UNSIGNED))";
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, "seguridad.revocacion.usuario." + idUsuario);
            ps.setString(2, String.valueOf(System.currentTimeMillis()));
            ps.setString(3, descripcion);
            ps.executeUpdate();
        } catch (SQLException ignored) {
            // Best-effort: si configuracion_sistema no existe en algún test unitario mínimo, no bloquea el cambio.
        }
    }

    public boolean cambiarContrasena(int idUsuario, String nuevaClave) {
        if (nuevaClave == null) {
            return cambiarContrasena(idUsuario, (char[]) null);
        }
        char[] chars = nuevaClave.toCharArray();
        try {
            return cambiarContrasena(idUsuario, chars);
        } finally {
            java.util.Arrays.fill(chars, '\0');
        }
    }

    private static final Object LOCK_MUTACION_ADMIN = new Object();
    private static final String LOCK_MUTACION_ADMIN_BD = "restaurante_admin_mutation_lock";

    public static boolean esAdministradorPrimario(String correo, String nombre) {
        return (correo != null && "admin".equalsIgnoreCase(correo.trim()))
                || (nombre != null && "admin".equalsIgnoreCase(nombre.trim()));
    }

    public boolean desactivarUsuario(int idUsuario) {
        if (idUsuario <= 0) {
            throw ErrorAplicacionException.validacion("El identificador de usuario no es válido.");
        }
        return ejecutarMutacionUsuarioProtegida(idUsuario, "desactivar");
    }

    public boolean reactivarUsuario(int idUsuario) {
        if (idUsuario <= 0) {
            throw ErrorAplicacionException.validacion("El identificador de usuario no es válido.");
        }
        String sql = "UPDATE usuarios SET activo = 1 WHERE id = ?";
        try (Connection con = conexiones.getConnection();
             PreparedStatement st = con.prepareStatement(sql)) {
            st.setInt(1, idUsuario);
            return st.executeUpdate() > 0;
        } catch (SQLException ex) {
            throw new DataAccessException("No se pudo reactivar el usuario.", ex);
        }
    }

    public boolean eliminarUsuario(int idUsuario) {
        if (idUsuario <= 0) {
            throw ErrorAplicacionException.validacion("El identificador de usuario no es válido.");
        }
        return ejecutarMutacionUsuarioProtegida(idUsuario, "eliminar");
    }

    public boolean esUsuarioActivo(int idUsuario) {
        if (idUsuario <= 0) return false;
        String sql = "SELECT activo FROM usuarios WHERE id = ?";
        try (Connection con = conexiones.getConnection();
             PreparedStatement st = con.prepareStatement(sql)) {
            st.setInt(1, idUsuario);
            try (ResultSet rs = st.executeQuery()) {
                if (rs.next()) {
                    Object act = rs.getObject("activo");
                    if (act == null) return true;
                    if (act instanceof Boolean b) return b;
                    if (act instanceof Number n) return n.intValue() == 1;
                    return "1".equals(act.toString()) || "true".equalsIgnoreCase(act.toString());
                }
            }
        } catch (SQLException ex) {
            throw new DataAccessException("No se pudo verificar el estado del usuario.", ex);
        }
        return false;
    }

    /** Revalida cuenta y rol durante la sesión para revocar accesos tras un cambio de rol. */
    public boolean esUsuarioActivoConRol(int idUsuario, String rolEsperado) {
        if (idUsuario <= 0 || !Servicio.RolesSistema.reconocido(rolEsperado)) return false;
        String sql = "SELECT rol, COALESCE(activo, 1) AS activo FROM usuarios WHERE id = ?";
        try (Connection conexion = conexiones.getConnection();
             PreparedStatement sentencia = conexion.prepareStatement(sql)) {
            sentencia.setInt(1, idUsuario);
            try (ResultSet rs = sentencia.executeQuery()) {
                if (!rs.next()) return false;
                String rolDb = rs.getString("rol");
                return rs.getBoolean("activo")
                        && rolEsperado.trim().equals(rolDb != null ? rolDb.trim() : null);
            }
        } catch (SQLException ex) {
            throw new DataAccessException("No se pudo revalidar el rol de la sesión.", ex);
        }
    }

    private boolean ejecutarMutacionUsuarioProtegida(int idUsuario, String accion) {
        synchronized (LOCK_MUTACION_ADMIN) {
            String sqlUsuario = "SELECT rol, correo, nombre FROM usuarios WHERE id = ? FOR UPDATE";
            String sqlOtros = "SELECT COUNT(*) FROM usuarios WHERE LOWER(rol) = 'administrador' AND id <> ? AND (activo = 1 OR activo IS NULL) FOR UPDATE";
            String sqlMutacion = "desactivar".equalsIgnoreCase(accion)
                    ? "UPDATE usuarios SET activo = 0 WHERE id = ?"
                    : "DELETE FROM usuarios WHERE id = ?";

            try (Connection con = conexiones.getConnection()) {
                adquirirBloqueoMutacionAdmin(con);
                try {
                    boolean autoCommitPrevio = con.getAutoCommit();
                    con.setAutoCommit(false);
                    try {
                        String rol = null;
                        String correo = null;
                        String nombre = null;
                        try (PreparedStatement stUsuario = con.prepareStatement(sqlUsuario)) {
                            stUsuario.setInt(1, idUsuario);
                            try (ResultSet rs = stUsuario.executeQuery()) {
                                if (!rs.next()) {
                                    con.rollback();
                                    return false;
                                }
                                rol = rs.getString("rol");
                                correo = rs.getString("correo");
                                nombre = rs.getString("nombre");
                            }
                        }

                        if (esAdministradorPrimario(correo, nombre)) {
                            con.rollback();
                            throw ErrorAplicacionException.validacion(
                                    "El usuario 'admin' es el administrador primario y no puede ser "
                                            + ("eliminar".equalsIgnoreCase(accion) ? "eliminado." : "desactivado."));
                        }

                        if ("administrador".equalsIgnoreCase(rol)) {
                            try (PreparedStatement stOtros = con.prepareStatement(sqlOtros)) {
                                stOtros.setInt(1, idUsuario);
                                try (ResultSet rsOtros = stOtros.executeQuery()) {
                                    if (rsOtros.next() && rsOtros.getInt(1) == 0) {
                                        con.rollback();
                                        throw ErrorAplicacionException.validacion(
                                                "No se puede " + accion + " al único administrador activo del sistema.");
                                    }
                                }
                            }
                        }

                        int filas;
                        try (PreparedStatement stMutacion = con.prepareStatement(sqlMutacion)) {
                            stMutacion.setInt(1, idUsuario);
                            filas = stMutacion.executeUpdate();
                        }
                        if (filas > 0) {
                            registrarCorteRevocacionUsuario(con, idUsuario,
                                    "Corte durable de revocación de sesión por acción de administración: " + accion);
                        }

                        con.commit();
                        return filas > 0;
                    } catch (SQLException | RuntimeException ex) {
                        try {
                            con.rollback();
                        } catch (SQLException rb) {
                            ex.addSuppressed(rb);
                        }
                        throw ex;
                    } finally {
                        try {
                            con.setAutoCommit(autoCommitPrevio);
                        } catch (SQLException ignored) {
                        }
                    }
                } finally {
                    liberarBloqueoMutacionAdmin(con);
                }
            } catch (SQLException ex) {
                throw new DataAccessException("No se pudo " + accion + " el usuario.", ex);
            }
        }
    }

    private static void adquirirBloqueoMutacionAdmin(Connection con) throws SQLException {
        try (PreparedStatement st = con.prepareStatement("SELECT GET_LOCK(?, 10)")) {
            st.setString(1, LOCK_MUTACION_ADMIN_BD);
            try (ResultSet rs = st.executeQuery()) {
                if (!rs.next() || rs.getInt(1) != 1) {
                    throw new SQLException("No se pudo adquirir el bloqueo exclusivo para mutar Administradores.");
                }
            }
        }
    }

    private static void liberarBloqueoMutacionAdmin(Connection con) {
        try (PreparedStatement st = con.prepareStatement("SELECT RELEASE_LOCK(?)")) {
            st.setString(1, LOCK_MUTACION_ADMIN_BD);
            try (ResultSet rs = st.executeQuery()) {
                if (!rs.next() || rs.getObject(1) == null) {
                    LOGGER.warning("No se confirmó la liberación explícita del bloqueo de mutación de Administradores.");
                }
            }
        } catch (SQLException ex) {
            LOGGER.log(java.util.logging.Level.WARNING,
                    "No se pudo liberar explícitamente el bloqueo de mutación de Administradores.", ex);
        }
    }

    private void cifrarCamposEmpresa(PreparedStatement sentencia, Config conf) throws SQLException {
        sentencia.setString(1, cifrado.cifrarDato(conf.getRuc()));
        sentencia.setString(2, cifrado.cifrarDato(conf.getNombre()));
        sentencia.setString(3, cifrado.cifrarDato(conf.getTelefono()));
        sentencia.setString(4, cifrado.cifrarDato(conf.getDireccion()));
    }

    private void descifrarCamposEmpresa(Config configuracion, ResultSet resultados) throws SQLException {
        configuracion.setRuc(cifrado.descifrarDato(resultados.getString("ruc")));
        configuracion.setNombre(cifrado.descifrarDato(resultados.getString("nombre")));
        configuracion.setTelefono(cifrado.descifrarDato(resultados.getString("telefono")));
        configuracion.setDireccion(cifrado.descifrarDato(resultados.getString("direccion")));
    }

    public boolean ModificarDatos(Config conf) {
        if (conf == null) {
            throw ErrorAplicacionException.validacion("Los datos de configuración son obligatorios.");
        }
        if (com.restaurante.shared.seguridad.SoporteCifradoLicencia.contieneMarcadorOPrefijoCifrado(conf.getRif())
                || com.restaurante.shared.seguridad.SoporteCifradoLicencia.contieneMarcadorOPrefijoCifrado(conf.getNombre())
                || com.restaurante.shared.seguridad.SoporteCifradoLicencia.contieneMarcadorOPrefijoCifrado(conf.getTelefono())
                || com.restaurante.shared.seguridad.SoporteCifradoLicencia.contieneMarcadorOPrefijoCifrado(conf.getDireccion())) {
            throw ErrorAplicacionException.validacion("No se pueden guardar marcadores ni valores cifrados crudos sin licencia válida.");
        }
        if (conf.getTasaDolar() == null || conf.getTasaDolar().compareTo(BigDecimal.ZERO) <= 0) {
            throw ErrorAplicacionException.validacion("La tasa de cambio oficial es obligatoria y debe ser mayor a cero.");
        }
        if (conf.getIvaPorcentaje() == null || conf.getIvaPorcentaje().compareTo(BigDecimal.ZERO) < 0 || conf.getIvaPorcentaje().compareTo(new BigDecimal("100.00")) > 0) {
            throw ErrorAplicacionException.validacion("El porcentaje de IVA es obligatorio y debe estar entre 0.00% y 100.00%.");
        }
        boolean idExplicito = conf.getId() > 0;
        String sqlLockConfig = idExplicito
                ? "SELECT id, ruc, nombre, telefono, direccion FROM config WHERE id = ? FOR UPDATE"
                : "SELECT id, ruc, nombre, telefono, direccion FROM config ORDER BY id ASC LIMIT 1 FOR UPDATE";
        String sqlCompleto = """
            UPDATE config
            SET ruc = ?, nombre = ?, telefono = ?, direccion = ?, mensaje = ?, tasa_dolar = ?, iva_porcentaje = ?, logo_path = ?, cliente_predeterminado_nombre = ?, cliente_predeterminado_documento = ?, meses_retencion_pedidos = ?, imprimir_logo_ticket = ?, impresora_tickets = ?, modo_salida_tickets = ?
            WHERE id = ?
            """;
        final int maxIntentos = 3;
        for (int intento = 1; intento <= maxIntentos; intento++) {
            try (Connection conexion = conexiones.getConnection()) {
                boolean autoCommitPrevio = conexion.getAutoCommit();
                conexion.setAutoCommit(false);
                try {
                    try (PreparedStatement psLock = conexion.prepareStatement(sqlLockConfig)) {
                        if (idExplicito) {
                            psLock.setInt(1, conf.getId());
                        }
                        try (ResultSet rsLock = psLock.executeQuery()) {
                            if (rsLock.next()) {
                                if (!cifrado.isActiva() && (cifrado.isDatoCifrado(rsLock.getString("ruc"))
                                        || cifrado.isDatoCifrado(rsLock.getString("nombre"))
                                        || cifrado.isDatoCifrado(rsLock.getString("telefono"))
                                        || cifrado.isDatoCifrado(rsLock.getString("direccion")))) {
                                    throw ErrorAplicacionException.validacion(
                                            "No se pueden sobrescribir en texto plano datos empresariales cifrados sin una licencia comercial activa.");
                                }
                                if (!idExplicito) {
                                    conf.setId(rsLock.getInt("id"));
                                }
                            }
                        }
                    }
                    int filas;
                    try (PreparedStatement sentencia = conexion.prepareStatement(sqlCompleto)) {
                        cifrarCamposEmpresa(sentencia, conf);
                        sentencia.setString(5, conf.getMensaje());
                        sentencia.setBigDecimal(6, conf.getTasaDolar());
                        sentencia.setBigDecimal(7, conf.getIvaPorcentaje());
                        sentencia.setString(8, conf.getLogoPath());
                        sentencia.setString(9, conf.getClienteDefaultNombre());
                        sentencia.setString(10, conf.getClienteDefaultDocumento());
                        sentencia.setInt(11, conf.getMesesRetencionPedidos() > 0 ? conf.getMesesRetencionPedidos() : 24);
                        sentencia.setInt(12, conf.isImprimirLogoTicket() ? 1 : 0);
                        sentencia.setString(13, conf.getImpresoraTickets());
                        sentencia.setString(14, conf.getModoSalidaTickets() != null ? conf.getModoSalidaTickets().name() : "TERMICA_DIRECTA");
                        sentencia.setInt(15, conf.getId());
                        filas = sentencia.executeUpdate();
                    } catch (SQLException ex) {
                        if (ex.getErrorCode() == 1054) {
                            filas = modificarDatosSinImpresora(conexion, conf);
                        } else {
                            throw ex;
                        }
                    }

                    if (filas == 0) {
                        filas = autoRecuperarConfig(conexion, conf);
                    }
                    if (filas <= 0) {
                        throw new SQLException("No se actualizó ni se pudo crear la fila de configuración empresarial.");
                    }

                    java.util.Map<String, String> pares = new java.util.TreeMap<>();
                    if (conf.getTasaDolar() != null) {
                        pares.put(ConfigClaves.TASA_DOLAR, conf.getTasaDolar().toPlainString());
                    }
                    if (conf.getIvaPorcentaje() != null) {
                        pares.put(ConfigClaves.IVA_PORCENTAJE, conf.getIvaPorcentaje().toPlainString());
                    }
                    if (conf.getImpresoraTickets() != null) {
                        pares.put(ConfigClaves.IMPRESORA_TICKETS, conf.getImpresoraTickets());
                    }
                    if (conf.getModoSalidaTickets() != null) {
                        pares.put(ConfigClaves.MODO_SALIDA_TICKETS, conf.getModoSalidaTickets().name());
                    }
                    pares.put(ConfigClaves.IMPRIMIR_LOGO_TICKET, String.valueOf(conf.isImprimirLogoTicket()));
                    if (conf.getClienteDefaultNombre() != null) {
                        pares.put(ConfigClaves.CLIENTE_DEFAULT_NOMBRE, conf.getClienteDefaultNombre());
                    }
                    if (conf.getClienteDefaultDocumento() != null) {
                        pares.put(ConfigClaves.CLIENTE_DEFAULT_DOCUMENTO, conf.getClienteDefaultDocumento());
                    }
                    pares.put(ConfigClaves.MESES_RETENCION_PEDIDOS, String.valueOf(conf.getMesesRetencionPedidos() > 0 ? conf.getMesesRetencionPedidos() : 24));
                    if (conf.getModoAtencion() != null) {
                        pares.put(ConfigClaves.MODO_ATENCION, conf.getModoAtencion());
                    }
                    configuracionRepo.guardarVarios(conexion, pares);
                    conexion.commit();
                    return true;
                } catch (SQLException | RuntimeException error) {
                    try {
                        conexion.rollback();
                    } catch (SQLException errorRollback) {
                        error.addSuppressed(errorRollback);
                    }
                    if (error instanceof SQLException errorSql) {
                        if (("40001".equals(errorSql.getSQLState()) || errorSql.getErrorCode() == 1213 || errorSql.getErrorCode() == 1205)
                                && intento < maxIntentos) {
                            continue;
                        }
                        throw new DataAccessException("No se pudo actualizar atómicamente la configuración.", errorSql);
                    }
                    throw error;
                } finally {
                    try {
                        conexion.setAutoCommit(autoCommitPrevio);
                    } catch (SQLException errorRestauracion) {
                        LOGGER.log(Level.WARNING, "No se pudo restaurar el autocommit de la conexión de configuración.", errorRestauracion);
                    }
                }
            } catch (SQLException ex) {
                throw new DataAccessException("No se pudo actualizar la configuración.", ex);
            }
        }
        return false;
    }

    private int modificarDatosSinImpresora(Connection conexion, Config conf) throws SQLException {
        String sql = """
            UPDATE config
            SET ruc = ?, nombre = ?, telefono = ?, direccion = ?, mensaje = ?, tasa_dolar = ?, iva_porcentaje = ?, logo_path = ?, cliente_predeterminado_nombre = ?, cliente_predeterminado_documento = ?, meses_retencion_pedidos = ?, imprimir_logo_ticket = ?
            WHERE id = ?
            """;
        try (PreparedStatement sentencia = conexion.prepareStatement(sql)) {
            cifrarCamposEmpresa(sentencia, conf);
            sentencia.setString(5, conf.getMensaje());
            sentencia.setBigDecimal(6, conf.getTasaDolar());
            sentencia.setBigDecimal(7, conf.getIvaPorcentaje());
            sentencia.setString(8, conf.getLogoPath());
            sentencia.setString(9, conf.getClienteDefaultNombre());
            sentencia.setString(10, conf.getClienteDefaultDocumento());
            sentencia.setInt(11, conf.getMesesRetencionPedidos() > 0 ? conf.getMesesRetencionPedidos() : 24);
            sentencia.setInt(12, conf.isImprimirLogoTicket() ? 1 : 0);
            sentencia.setInt(13, conf.getId());
            return sentencia.executeUpdate();
        } catch (SQLException ex) {
            if (ex.getErrorCode() == 1054) {
                return modificarDatosSinImprimirLogo(conexion, conf);
            }
            throw ex;
        }
    }

    private int modificarDatosSinImprimirLogo(Connection conexion, Config conf) throws SQLException {
        String sql = """
            UPDATE config
            SET ruc = ?, nombre = ?, telefono = ?, direccion = ?, mensaje = ?, tasa_dolar = ?, iva_porcentaje = ?, logo_path = ?, cliente_predeterminado_nombre = ?, cliente_predeterminado_documento = ?, meses_retencion_pedidos = ?
            WHERE id = ?
            """;
        try (PreparedStatement sentencia = conexion.prepareStatement(sql)) {
            cifrarCamposEmpresa(sentencia, conf);
            sentencia.setString(5, conf.getMensaje());
            sentencia.setBigDecimal(6, conf.getTasaDolar());
            sentencia.setBigDecimal(7, conf.getIvaPorcentaje());
            sentencia.setString(8, conf.getLogoPath());
            sentencia.setString(9, conf.getClienteDefaultNombre());
            sentencia.setString(10, conf.getClienteDefaultDocumento());
            sentencia.setInt(11, conf.getMesesRetencionPedidos() > 0 ? conf.getMesesRetencionPedidos() : 24);
            sentencia.setInt(12, conf.getId());
            return sentencia.executeUpdate();
        } catch (SQLException ex) {
            if (ex.getErrorCode() == 1054) {
                return modificarDatosSinRetencion(conexion, conf);
            }
            throw ex;
        }
    }

    private int modificarDatosSinRetencion(Connection conexion, Config conf) throws SQLException {
        String sql = """
            UPDATE config
            SET ruc = ?, nombre = ?, telefono = ?, direccion = ?, mensaje = ?, tasa_dolar = ?, iva_porcentaje = ?, logo_path = ?, cliente_predeterminado_nombre = ?, cliente_predeterminado_documento = ?
            WHERE id = ?
            """;
        try (PreparedStatement sentencia = conexion.prepareStatement(sql)) {
            cifrarCamposEmpresa(sentencia, conf);
            sentencia.setString(5, conf.getMensaje());
            sentencia.setBigDecimal(6, conf.getTasaDolar());
            sentencia.setBigDecimal(7, conf.getIvaPorcentaje());
            sentencia.setString(8, conf.getLogoPath());
            sentencia.setString(9, conf.getClienteDefaultNombre());
            sentencia.setString(10, conf.getClienteDefaultDocumento());
            sentencia.setInt(11, conf.getId());
            return sentencia.executeUpdate();
        } catch (SQLException ex) {
            if (ex.getErrorCode() == 1054) {
                return modificarDatosSinLogo(conexion, conf);
            }
            throw ex;
        }
    }

    private int modificarDatosSinLogo(Connection conexion, Config conf) throws SQLException {
        String sql = """
            UPDATE config
            SET ruc = ?, nombre = ?, telefono = ?, direccion = ?, mensaje = ?, tasa_dolar = ?, iva_porcentaje = ?
            WHERE id = ?
            """;
        try (PreparedStatement sentencia = conexion.prepareStatement(sql)) {
            cifrarCamposEmpresa(sentencia, conf);
            sentencia.setString(5, conf.getMensaje());
            sentencia.setBigDecimal(6, conf.getTasaDolar());
            sentencia.setBigDecimal(7, conf.getIvaPorcentaje());
            sentencia.setInt(8, conf.getId());
            return sentencia.executeUpdate();
        }
    }

    private int autoRecuperarConfig(Connection conexion, Config conf) throws SQLException {
        // Intentar actualizar cualquier primera fila existente
        String sqlUpdatePrimero = """
            UPDATE config
            SET ruc = ?, nombre = ?, telefono = ?, direccion = ?, mensaje = ?, tasa_dolar = ?, iva_porcentaje = ?
            LIMIT 1
            """;
        try (PreparedStatement sentencia = conexion.prepareStatement(sqlUpdatePrimero)) {
            cifrarCamposEmpresa(sentencia, conf);
            sentencia.setString(5, conf.getMensaje());
            sentencia.setBigDecimal(6, conf.getTasaDolar());
            sentencia.setBigDecimal(7, conf.getIvaPorcentaje());
            int filas = sentencia.executeUpdate();
            if (filas > 0) {
                return filas;
            }
        }

        // Si la tabla estaba totalmente vacía, insertar fila inicial
        String sqlInsert = """
            INSERT INTO config (ruc, nombre, telefono, direccion, mensaje, tasa_dolar, iva_porcentaje)
            VALUES (?, ?, ?, ?, ?, ?, ?)
            """;
        try (PreparedStatement sentencia = conexion.prepareStatement(sqlInsert, java.sql.Statement.RETURN_GENERATED_KEYS)) {
            cifrarCamposEmpresa(sentencia, conf);
            sentencia.setString(5, conf.getMensaje());
            sentencia.setBigDecimal(6, conf.getTasaDolar());
            sentencia.setBigDecimal(7, conf.getIvaPorcentaje());
            int filas = sentencia.executeUpdate();
            if (filas > 0) {
                try (ResultSet rs = sentencia.getGeneratedKeys()) {
                    if (rs.next()) {
                        conf.setId(rs.getInt(1));
                    }
                }
            }
            return filas;
        }
    }

    public Config datosEmpresa() {
        Config configuracion = consultarEmpresaActualOCompatibles();
        aplicarConfiguracionClaveValor(configuracion);
        return configuracion;
    }

    private Config consultarEmpresaActualOCompatibles() {
        Config configuracion = null;
        String sql = """
            SELECT id, ruc, nombre, telefono, direccion, mensaje, tasa_dolar, iva_porcentaje, logo_path,
                   cliente_predeterminado_nombre, cliente_predeterminado_documento, meses_retencion_pedidos, imprimir_logo_ticket,
                   impresora_tickets, modo_salida_tickets
            FROM config
            """;
        try (Connection conexion = conexiones.getConnection();
                PreparedStatement sentencia = conexion.prepareStatement(sql);
                ResultSet resultados = sentencia.executeQuery()) {
            if (resultados.next()) {
                configuracion = new Config();
                configuracion.setId(resultados.getInt("id"));
                descifrarCamposEmpresa(configuracion, resultados);
                configuracion.setMensaje(resultados.getString("mensaje"));
                configuracion.setTasaDolar(resultados.getBigDecimal("tasa_dolar"));
                configuracion.setIvaPorcentaje(resultados.getBigDecimal("iva_porcentaje"));
                configuracion.setLogoPath(resultados.getString("logo_path"));
                configuracion.setClienteDefaultNombre(resultados.getString("cliente_predeterminado_nombre"));
                configuracion.setClienteDefaultDocumento(resultados.getString("cliente_predeterminado_documento"));
                int meses = resultados.getInt("meses_retencion_pedidos");
                configuracion.setMesesRetencionPedidos(meses > 0 ? meses : 24);
                configuracion.setImprimirLogoTicket(resultados.getInt("imprimir_logo_ticket") != 0);
                String imp = resultados.getString("impresora_tickets");
                configuracion.setImpresoraTickets(imp != null ? imp : "DEFAULT");
                String modo = resultados.getString("modo_salida_tickets");
                configuracion.setModoSalidaTickets(ModoSalidaTicket.desdeCodigo(modo));
            }
        } catch (SQLException ex) {
            if (ex.getErrorCode() == 1054) {
                return datosEmpresaLegacyConLogoTicket();
            }
            throw new DataAccessException("No se pudo consultar la configuración.", ex);
        }
        if (configuracion == null) {
            throw ErrorAplicacionException.configuracionNoEncontrada();
        }
        return configuracion;
    }

    private Config datosEmpresaLegacyConLogoTicket() {
        Config configuracion = null;
        String sql = """
            SELECT id, ruc, nombre, telefono, direccion, mensaje, tasa_dolar, iva_porcentaje, logo_path,
                   cliente_predeterminado_nombre, cliente_predeterminado_documento, meses_retencion_pedidos, imprimir_logo_ticket
            FROM config
            """;
        try (Connection conexion = conexiones.getConnection();
                PreparedStatement sentencia = conexion.prepareStatement(sql);
                ResultSet resultados = sentencia.executeQuery()) {
            if (resultados.next()) {
                configuracion = new Config();
                configuracion.setId(resultados.getInt("id"));
                descifrarCamposEmpresa(configuracion, resultados);
                configuracion.setMensaje(resultados.getString("mensaje"));
                configuracion.setTasaDolar(resultados.getBigDecimal("tasa_dolar"));
                configuracion.setIvaPorcentaje(resultados.getBigDecimal("iva_porcentaje"));
                configuracion.setLogoPath(resultados.getString("logo_path"));
                configuracion.setClienteDefaultNombre(resultados.getString("cliente_predeterminado_nombre"));
                configuracion.setClienteDefaultDocumento(resultados.getString("cliente_predeterminado_documento"));
                int meses = resultados.getInt("meses_retencion_pedidos");
                configuracion.setMesesRetencionPedidos(meses > 0 ? meses : 24);
                configuracion.setImprimirLogoTicket(resultados.getInt("imprimir_logo_ticket") != 0);
            }
        } catch (SQLException ex) {
            if (ex.getErrorCode() == 1054) {
                return datosEmpresaLegacyConRetencion();
            }
            throw new DataAccessException("No se pudo consultar la configuración.", ex);
        }
        if (configuracion == null) {
            throw ErrorAplicacionException.configuracionNoEncontrada();
        }
        return configuracion;
    }

    private Config datosEmpresaLegacyConRetencion() {
        Config configuracion = null;
        String sql = """
            SELECT id, ruc, nombre, telefono, direccion, mensaje, tasa_dolar, iva_porcentaje, logo_path,
                   cliente_predeterminado_nombre, cliente_predeterminado_documento, meses_retencion_pedidos
            FROM config
            """;
        try (Connection conexion = conexiones.getConnection();
                PreparedStatement sentencia = conexion.prepareStatement(sql);
                ResultSet resultados = sentencia.executeQuery()) {
            if (resultados.next()) {
                configuracion = new Config();
                configuracion.setId(resultados.getInt("id"));
                descifrarCamposEmpresa(configuracion, resultados);
                configuracion.setMensaje(resultados.getString("mensaje"));
                configuracion.setTasaDolar(resultados.getBigDecimal("tasa_dolar"));
                configuracion.setIvaPorcentaje(resultados.getBigDecimal("iva_porcentaje"));
                configuracion.setLogoPath(resultados.getString("logo_path"));
                configuracion.setClienteDefaultNombre(resultados.getString("cliente_predeterminado_nombre"));
                configuracion.setClienteDefaultDocumento(resultados.getString("cliente_predeterminado_documento"));
                int meses = resultados.getInt("meses_retencion_pedidos");
                configuracion.setMesesRetencionPedidos(meses > 0 ? meses : 24);
                configuracion.setImprimirLogoTicket(true);
            }
        } catch (SQLException ex) {
            if (ex.getErrorCode() == 1054) {
                return datosEmpresaLegacyConClientes();
            }
            throw new DataAccessException("No se pudo consultar la configuración.", ex);
        }
        if (configuracion == null) {
            throw ErrorAplicacionException.configuracionNoEncontrada();
        }
        return configuracion;
    }

    private Config datosEmpresaLegacyConClientes() {
        Config configuracion = null;
        String sql = """
            SELECT id, ruc, nombre, telefono, direccion, mensaje, tasa_dolar, iva_porcentaje, logo_path,
                   cliente_predeterminado_nombre, cliente_predeterminado_documento
            FROM config
            """;
        try (Connection conexion = conexiones.getConnection();
                PreparedStatement sentencia = conexion.prepareStatement(sql);
                ResultSet resultados = sentencia.executeQuery()) {
            if (resultados.next()) {
                configuracion = new Config();
                configuracion.setId(resultados.getInt("id"));
                descifrarCamposEmpresa(configuracion, resultados);
                configuracion.setMensaje(resultados.getString("mensaje"));
                configuracion.setTasaDolar(resultados.getBigDecimal("tasa_dolar"));
                configuracion.setIvaPorcentaje(resultados.getBigDecimal("iva_porcentaje"));
                configuracion.setLogoPath(resultados.getString("logo_path"));
                configuracion.setClienteDefaultNombre(resultados.getString("cliente_predeterminado_nombre"));
                configuracion.setClienteDefaultDocumento(resultados.getString("cliente_predeterminado_documento"));
            }
        } catch (SQLException ex) {
            if (ex.getErrorCode() == 1054) {
                return datosEmpresaLegacyConLogo();
            }
            throw new DataAccessException("No se pudo consultar la configuración.", ex);
        }
        if (configuracion == null) {
            throw ErrorAplicacionException.configuracionNoEncontrada();
        }
        return configuracion;
    }

    private Config datosEmpresaLegacyConLogo() {
        Config configuracion = null;
        String sql = """
            SELECT id, ruc, nombre, telefono, direccion, mensaje, tasa_dolar, iva_porcentaje, logo_path
            FROM config
            """;
        try (Connection conexion = conexiones.getConnection();
                PreparedStatement sentencia = conexion.prepareStatement(sql);
                ResultSet resultados = sentencia.executeQuery()) {
            if (resultados.next()) {
                configuracion = new Config();
                configuracion.setId(resultados.getInt("id"));
                descifrarCamposEmpresa(configuracion, resultados);
                configuracion.setMensaje(resultados.getString("mensaje"));
                configuracion.setTasaDolar(resultados.getBigDecimal("tasa_dolar"));
                configuracion.setIvaPorcentaje(resultados.getBigDecimal("iva_porcentaje"));
                configuracion.setLogoPath(resultados.getString("logo_path"));
            }
        } catch (SQLException ex) {
            if (ex.getErrorCode() == 1054) {
                return datosEmpresaLegacyConIva();
            }
            throw new DataAccessException("No se pudo consultar la configuración.", ex);
        }
        if (configuracion == null) {
            throw ErrorAplicacionException.configuracionNoEncontrada();
        }
        return configuracion;
    }

    private Config datosEmpresaLegacyConIva() {
        Config configuracion = null;
        String sql = """
            SELECT id, ruc, nombre, telefono, direccion, mensaje, tasa_dolar, iva_porcentaje
            FROM config
            """;
        try (Connection conexion = conexiones.getConnection();
                PreparedStatement sentencia = conexion.prepareStatement(sql);
                ResultSet resultados = sentencia.executeQuery()) {
            if (resultados.next()) {
                configuracion = new Config();
                configuracion.setId(resultados.getInt("id"));
                descifrarCamposEmpresa(configuracion, resultados);
                configuracion.setMensaje(resultados.getString("mensaje"));
                configuracion.setTasaDolar(resultados.getBigDecimal("tasa_dolar"));
                configuracion.setIvaPorcentaje(resultados.getBigDecimal("iva_porcentaje"));
            }
        } catch (SQLException ex) {
            if (ex.getErrorCode() == 1054) {
                return datosEmpresaLegacy();
            }
            throw new DataAccessException("No se pudo consultar la configuración.", ex);
        }
        if (configuracion == null) {
            throw ErrorAplicacionException.configuracionNoEncontrada();
        }
        return configuracion;
    }

    private Config datosEmpresaLegacy() {
        Config configuracion = null;
        String sql = """
            SELECT id, ruc, nombre, telefono, direccion, mensaje
            FROM config
            """;
        try (Connection conexion = conexiones.getConnection();
                PreparedStatement sentencia = conexion.prepareStatement(sql);
                ResultSet resultados = sentencia.executeQuery()) {
            if (resultados.next()) {
                configuracion = new Config();
                configuracion.setId(resultados.getInt("id"));
                descifrarCamposEmpresa(configuracion, resultados);
                configuracion.setMensaje(resultados.getString("mensaje"));
                configuracion.setTasaDolar(null);
                configuracion.setIvaPorcentaje(new java.math.BigDecimal("16.00"));
                LOGGER.log(Level.WARNING, "datosEmpresaLegacy: Columnas tasa_dolar/iva_porcentaje no existen en tabla config.");
            }
        } catch (SQLException ex) {
            throw new DataAccessException("No se pudo consultar la configuración.", ex);
        }
        if (configuracion == null) {
            throw ErrorAplicacionException.configuracionNoEncontrada();
        }
        return configuracion;
    }

    private void aplicarConfiguracionClaveValor(Config configuracion) {
        if (configuracion == null || configuracionRepo == null) {
            return;
        }
        try {
            java.util.Map<String, String> ajustes = configuracionRepo.obtenerTodos();
            if (ajustes != null && !ajustes.isEmpty()) {
                if (ajustes.containsKey(ConfigClaves.TASA_DOLAR)) {
                    // SSOT: el KV manda solo si es una tasa positiva; un KV en cero o
                    // inválido nunca anula la tasa del espejo config.tasa_dolar.
                    java.math.BigDecimal tasaKv = com.restaurante.shared.config.CatalogoConfiguracionOperativa
                            .parsearTasaDolar(ajustes.get(ConfigClaves.TASA_DOLAR));
                    if (tasaKv != null) {
                        configuracion.setTasaDolar(tasaKv);
                    }
                }
                if (ajustes.containsKey(ConfigClaves.IVA_PORCENTAJE)) {
                    try {
                        configuracion.setIvaPorcentaje(new java.math.BigDecimal(ajustes.get(ConfigClaves.IVA_PORCENTAJE).trim()));
                    } catch (Exception ignored) {
                    }
                }
                if (ajustes.containsKey(ConfigClaves.IMPRESORA_TICKETS)) {
                    configuracion.setImpresoraTickets(ajustes.get(ConfigClaves.IMPRESORA_TICKETS));
                }
                if (ajustes.containsKey(ConfigClaves.MODO_SALIDA_TICKETS)) {
                    configuracion.setModoSalidaTickets(ModoSalidaTicket.desdeCodigo(ajustes.get(ConfigClaves.MODO_SALIDA_TICKETS)));
                }
                if (ajustes.containsKey(ConfigClaves.IMPRIMIR_LOGO_TICKET)) {
                    String v = ajustes.get(ConfigClaves.IMPRIMIR_LOGO_TICKET);
                    configuracion.setImprimirLogoTicket(!"false".equalsIgnoreCase(v) && !"0".equals(v));
                }
                if (ajustes.containsKey(ConfigClaves.CLIENTE_DEFAULT_NOMBRE)) {
                    configuracion.setClienteDefaultNombre(ajustes.get(ConfigClaves.CLIENTE_DEFAULT_NOMBRE));
                }
                if (ajustes.containsKey(ConfigClaves.CLIENTE_DEFAULT_DOCUMENTO)) {
                    configuracion.setClienteDefaultDocumento(ajustes.get(ConfigClaves.CLIENTE_DEFAULT_DOCUMENTO));
                }
                if (ajustes.containsKey(ConfigClaves.MESES_RETENCION_PEDIDOS)) {
                    try {
                        configuracion.setMesesRetencionPedidos(Integer.parseInt(ajustes.get(ConfigClaves.MESES_RETENCION_PEDIDOS).trim()));
                    } catch (Exception ignored) {
                    }
                }
                if (ajustes.containsKey(ConfigClaves.MODO_ATENCION)) {
                    configuracion.setModoAtencion(ajustes.get(ConfigClaves.MODO_ATENCION));
                }
            }
        } catch (Exception ex) {
            LOGGER.log(Level.FINE, "Aviso aplicando configuración clave-valor: " + ex.getMessage());
        }
    }

    public boolean actualizarModoAtencion(String modo) {
        String modoNormalizado;
        try {
            modoNormalizado = com.restaurante.shared.config.CatalogoConfiguracionOperativa.normalizarModoAtencion(modo, true);
        } catch (com.restaurante.shared.error.ExcepcionApi ex) {
            throw ErrorAplicacionException.validacion(ex.getMessage());
        }
        if (configuracionRepo == null) {
            return false;
        }
        configuracionRepo.guardar(ConfigClaves.MODO_ATENCION, modoNormalizado);
        return true;
    }

}
