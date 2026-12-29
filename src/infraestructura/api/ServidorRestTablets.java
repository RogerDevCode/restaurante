package infraestructura.api;

import Modelo.*;
import com.restaurante.shared.config.CatalogoConfiguracionOperativa;
import com.restaurante.shared.dto.ResultadoReenvioComandaDto;
import com.restaurante.shared.dto.ResultadoReimpresionComandaDto;
import Servicio.CalculoMonetarioPedido;
import Servicio.ConfiguracionServicio;
import Servicio.ServicioComandaCocina;
import com.sun.net.httpserver.*;
import infraestructura.ProveedorConexionJdbc;
import infraestructura.impresion.CircuitBreakerImpresora;
import infraestructura.impresion.SpoolerCocinaTcp;
import infraestructura.red.ServicioTunelSsh;
import infraestructura.seguridad.ValidadorLicencia;

import java.io.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.*;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Servidor API REST Embebido en Java 21 para Comanderas Móviles y Tablets (Amazon Fire HD 8).
 * Opera mediante Virtual Threads (Project Loom) y está protegido contra saturación de base
 * de datos mediante mampara de contrapresión (Semaphore) que preserva conexiones prioritarias
 * para la estación de caja Swing.
 */
public final class ServidorRestTablets {

    private static final Logger LOGGER = Logger.getLogger(ServidorRestTablets.class.getName());
    private static final int PUERTO_DEFAULT = 8080;
    private static final int MAX_CONEXIONES_BD_API = 10;
    private static final Semaphore DB_THROTTLE = new Semaphore(MAX_CONEXIONES_BD_API, true);
    private static final Map<String, RespuestaIdempotente> CACHE_IDEMPOTENCIA = new ConcurrentHashMap<>();

    // Estado volátil de pantalla digital de cocina (KDS)
    private static final Set<Integer> KDS_PEDIDOS_DESPACHADOS = ConcurrentHashMap.newKeySet();
    private static final Set<Integer> KDS_ITEMS_LISTOS = ConcurrentHashMap.newKeySet();
    private static final Map<Integer, Integer> KDS_CONTEO_ITEMS = new ConcurrentHashMap<>();

    private static HttpServer servidorHttp;
    private static boolean activo = false;
    private static int puertoEnUso = PUERTO_DEFAULT;

    private ServidorRestTablets() {
    }

    public static synchronized void iniciarSiEstaHabilitado() {
        if (activo) {
            return;
        }
        String legacyEnv = System.getenv("RESTAURANTE_TABLETS_LEGACY");
        String legacyProp = System.getProperty("restaurante.tablets.legacy");
        if (!"SI".equalsIgnoreCase(legacyEnv) && !"true".equalsIgnoreCase(legacyProp)) {
            LOGGER.info("ServidorRestTablets legado deshabilitado por defecto (use RESTAURANTE_TABLETS_LEGACY=SI si se requiere).");
            return;
        }
        int puerto = PUERTO_DEFAULT;
        String puertoEnv = System.getenv("API_PORT");
        if (puertoEnv == null || puertoEnv.isBlank()) {
            puertoEnv = System.getProperty("restaurante.api.puerto");
        }
        if (puertoEnv != null && !puertoEnv.isBlank()) {
            try {
                puerto = Integer.parseInt(puertoEnv.trim());
            } catch (NumberFormatException ignored) {
            }
        }
        iniciar(puerto);
    }

    public static synchronized void iniciar(int puerto) {
        if (activo && servidorHttp != null) {
            LOGGER.info("El servidor API REST ya se encuentra en ejecución en el puerto " + puertoEnUso);
            return;
        }
        try {
            puertoEnUso = puerto;
            servidorHttp = HttpServer.create(new InetSocketAddress(puerto), 0);
            servidorHttp.setExecutor(Executors.newVirtualThreadPerTaskExecutor());

            // Endpoints de API REST
            servidorHttp.createContext("/api/v1/health", new HealthHandler());
            servidorHttp.createContext("/api/v1/auth/login", new LoginHandler());
            servidorHttp.createContext("/api/v1/auth/mesonero-pin", new LoginHandler());
            servidorHttp.createContext("/api/v1/mesoneros", new MesonerosHandler());
            servidorHttp.createContext("/api/v1/salas", new SalasHandler());
            servidorHttp.createContext("/api/v1/mesas/detalle", new MesaDetalleHandler());
            servidorHttp.createContext("/api/v1/mesas/precuenta", new MesaPrecuentaHandler());
            servidorHttp.createContext("/api/v1/mesas", new MesasHandler());
            servidorHttp.createContext("/api/v1/platos", new PlatosHandler());
            servidorHttp.createContext("/api/v1/comandas", new ComandasHandler());
            servidorHttp.createContext("/api/v1/pedidos/", new PedidoComandasHandler());
            servidorHttp.createContext("/api/v1/configuracion/indicaciones-cocina", new IndicacionesCocinaHandler());
            servidorHttp.createContext("/api/v1/telemetria/resumen", new TelemetriaHandler());
            servidorHttp.createContext("/api/v1/cocina/comandas", new CocinaComandasHandler());
            servidorHttp.createContext("/api/v1/cocina/despachar", new CocinaDespacharHandler());
            servidorHttp.createContext("/gerencia", new DashboardGerencialHandler());
            servidorHttp.createContext("/cocina", new CocinaKdsHandler());
            servidorHttp.createContext("/service-worker.js", new ServiceWorkerHandler());

            // Servir la aplicación web PWA para tablets en la raíz
            servidorHttp.createContext("/", new PwaWebHandler());

            servidorHttp.start();
            activo = true;

            String ipLocal = obtenerIpLocal();
            LOGGER.info("================================================================================");
            LOGGER.info(" [OK] SERVIDOR REST TABLETS ACTIVO (JAVA 21 VIRTUAL THREADS)");
            LOGGER.info(" URL para Tablets Fire HD 8: http://" + ipLocal + ":" + puerto + "/");
            LOGGER.info(" URL Pantalla Cocina (KDS):  http://" + ipLocal + ":" + puerto + "/cocina");
            LOGGER.info(" URL Gerencia Móvil:         http://" + ipLocal + ":" + puerto + "/gerencia");
            LOGGER.info("================================================================================");

        } catch (Exception ex) {
            LOGGER.log(Level.WARNING, "No se pudo iniciar el servidor API REST en el puerto " + puerto + ": " + ex.getMessage(), ex);
        }
    }

    public static synchronized void detener() {
        if (servidorHttp != null) {
            servidorHttp.stop(1);
            servidorHttp = null;
            activo = false;
            LOGGER.info("Servidor API REST para tablets detenido.");
        }
    }

    public static boolean isActivo() {
        return activo;
    }

    public static int getPuerto() {
        return puertoEnUso;
    }

    public static void limpiarEstadoKdsParaPruebas() {
        KDS_PEDIDOS_DESPACHADOS.clear();
        KDS_ITEMS_LISTOS.clear();
        KDS_CONTEO_ITEMS.clear();
    }

    public static String obtenerIpLocal() {
        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            while (interfaces.hasMoreElements()) {
                NetworkInterface iface = interfaces.nextElement();
                if (iface.isLoopback() || !iface.isUp() || iface.isVirtual()) continue;
                Enumeration<InetAddress> addresses = iface.getInetAddresses();
                while (addresses.hasMoreElements()) {
                    InetAddress addr = addresses.nextElement();
                    if (addr instanceof Inet4Address && !addr.isLoopbackAddress()) {
                        return addr.getHostAddress();
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return "localhost";
    }

    // --------------------------------------------------------------------------
    // Controladores de Endpoints (Handlers)
    // --------------------------------------------------------------------------

    private static class HealthHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                enviarCorsOk(exchange);
                return;
            }
            ValidadorLicencia lic = ValidadorLicencia.getInstancia();
            String json = "{\"status\":\"UP\",\"version\":\"2026.enterprise\",\"licencia_activa\":"
                    + lic.isActiva() + ",\"cliente\":\"" + escaparJson(lic.getNombreEmpresa()) + "\"}";
            enviarJson(exchange, 200, json);
        }
    }

    private static class LoginHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                enviarCorsOk(exchange);
                return;
            }
            if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                enviarError(exchange, 405, "Método no permitido. Use POST.");
                return;
            }

            // Rate Limiting por IP para mitigar fuerza bruta en credenciales (OWASP A07)
            String ipCliente = obtenerIpCliente(exchange);
            if (!GestorTokensApi.verificarRateLimitIp(ipCliente, 5)) {
                enviarError(exchange, 429, "Demasiados intentos de acceso desde esta IP. Intente más tarde.");
                return;
            }

            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            Map<String, String> params = parsearJsonSimple(body);
            String codigo = params.get("codigo");
            if (codigo == null || codigo.isBlank() || codigo.trim().length() < 4) {
                enviarError(exchange, 400, "Debe ingresar un PIN de mesonero válido.");
                return;
            }

            try {
                if (!DB_THROTTLE.tryAcquire(5, TimeUnit.SECONDS)) {
                    enviarError(exchange, 503, "Servidor ocupado. Intente en unos segundos.");
                    return;
                }
                try {
                    MesoneroDao dao = new MesoneroDao(new ProveedorConexionJdbc());
                    ConfiguracionServicio cfg = new ConfiguracionServicio();
                    com.restaurante.shared.seguridad.CodificadorContrasenaPbkdf2 codificador =
                            new com.restaurante.shared.seguridad.CodificadorContrasenaPbkdf2();
                    Mesonero encontrado = null;
                    char[] pinChars = codigo.trim().toCharArray();
                    try {
                        List<Mesonero> activos = dao.listarActivos();
                        for (Mesonero m : activos) {
                            String hash = cfg.getString("seguridad.mesonero.pin." + m.getId(), "").trim();
                            if (!hash.isEmpty() && codificador.esHashSoportado(hash) && codificador.verificar(pinChars, hash)) {
                                encontrado = m;
                                break;
                            }
                        }
                        if (encontrado == null) {
                            codificador.verificarDummyAntiTiming(pinChars);
                        }
                    } finally {
                        java.util.Arrays.fill(pinChars, '\0');
                    }

                    if (encontrado == null) {
                        enviarError(exchange, 401, "Credenciales de mesonero no válidas o usuario inactivo.");
                        return;
                    }

                    String token = GestorTokensApi.generarTokenMesonero(encontrado);
                    String resp = "{\"ok\":true,\"token\":\"" + token + "\",\"id_mesonero\":" + encontrado.getId()
                            + ",\"nombre\":\"" + escaparJson(encontrado.getNombreCompleto()) + "\",\"rol\":\"MESONERO\"}";
                    enviarJson(exchange, 200, resp);

                } finally {
                    DB_THROTTLE.release();
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                enviarError(exchange, 503, "Operación interrumpida.");
            } catch (Exception ex) {
                enviarError(exchange, 500, "Error interno: " + ex.getMessage());
            }
        }
    }

    private static class MesonerosHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                enviarCorsOk(exchange);
                return;
            }
            if (autenticarMesonero(exchange) == null) {
                enviarError(exchange, 401, "Sesión requerida para listar mesoneros.");
                return;
            }
            try {
                if (!DB_THROTTLE.tryAcquire(5, TimeUnit.SECONDS)) {
                    enviarError(exchange, 503, "Servidor ocupado.");
                    return;
                }
                try {
                    MesoneroDao dao = new MesoneroDao(new ProveedorConexionJdbc());
                    List<Mesonero> lista = dao.listarActivos();
                    StringBuilder sb = new StringBuilder("[");
                    for (int i = 0; i < lista.size(); i++) {
                        Mesonero m = lista.get(i);
                        if (i > 0) sb.append(",");
                        sb.append("{\"id\":").append(m.getId())
                          .append(",\"nombre\":\"").append(escaparJson(m.getNombreCompleto())).append("\"")
                          .append(",\"cedula\":\"\"}");
                    }
                    sb.append("]");
                    enviarJson(exchange, 200, sb.toString());
                } finally {
                    DB_THROTTLE.release();
                }
            } catch (Exception ex) {
                enviarError(exchange, 500, "Error al listar mesoneros: " + ex.getMessage());
            }
        }
    }

    private static class SalasHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                enviarCorsOk(exchange);
                return;
            }
            try {
                if (!DB_THROTTLE.tryAcquire(5, TimeUnit.SECONDS)) {
                    enviarError(exchange, 503, "Servidor ocupado.");
                    return;
                }
                try {
                    ProveedorConexionJdbc proveedor = new ProveedorConexionJdbc();
                    SalasDao salasDao = new SalasDao(proveedor);
                    PedidosDao pedidosDao = new PedidosDao(proveedor);

                    List<Salas> salas = salasDao.Listar();
                    Map<Integer, Integer> ocupadasPorSala = pedidosDao.contarMesasOcupadasPorSala();

                    StringBuilder sb = new StringBuilder("[");
                    for (int i = 0; i < salas.size(); i++) {
                        Salas s = salas.get(i);
                        if (i > 0) sb.append(",");
                        int ocupadas = ocupadasPorSala.getOrDefault(s.getId(), 0);
                        sb.append("{\"id\":").append(s.getId())
                          .append(",\"nombre\":\"").append(escaparJson(s.getNombre())).append("\"")
                          .append(",\"mesas\":").append(s.getMesas())
                          .append(",\"tipo\":\"").append(escaparJson(s.getTipo())).append("\"")
                          .append(",\"mesas_ocupadas\":").append(ocupadas)
                          .append("}");
                    }
                    sb.append("]");
                    enviarJson(exchange, 200, sb.toString());
                } finally {
                    DB_THROTTLE.release();
                }
            } catch (Exception ex) {
                enviarError(exchange, 500, "Error consultando salas: " + ex.getMessage());
            }
        }
    }

    private static class MesasHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                enviarCorsOk(exchange);
                return;
            }
            String query = exchange.getRequestURI().getQuery();
            int idSala = extraerQueryInt(query, "id_sala");

            try {
                if (!DB_THROTTLE.tryAcquire(5, TimeUnit.SECONDS)) {
                    enviarError(exchange, 503, "Servidor ocupado.");
                    return;
                }
                try (Connection con = new ProveedorConexionJdbc().getConnection()) {
                    String sql = """
                        SELECT p.id, p.id_sala, p.num_mesa, p.total, p.total_bs, p.fecha, p.id_mesonero, p.mesonero_nombre,
                               TIMESTAMPDIFF(MINUTE, p.fecha, NOW()) AS minutos_activa
                        FROM pedidos p
                        WHERE p.estado = 'PENDIENTE' AND p.cerrada_en IS NULL
                        """ + (idSala > 0 ? " AND p.id_sala = ?" : "") + " ORDER BY p.num_mesa ASC";

                    try (PreparedStatement ps = con.prepareStatement(sql)) {
                        if (idSala > 0) ps.setInt(1, idSala);
                        try (ResultSet rs = ps.executeQuery()) {
                            StringBuilder sb = new StringBuilder("[");
                            boolean primero = true;
                            while (rs.next()) {
                                if (!primero) sb.append(",");
                                primero = false;
                                sb.append("{\"id_pedido\":").append(rs.getInt("id"))
                                  .append(",\"id_sala\":").append(rs.getInt("id_sala"))
                                  .append(",\"num_mesa\":").append(rs.getInt("num_mesa"))
                                  .append(",\"total\":").append(rs.getBigDecimal("total"))
                                  .append(",\"total_bs\":").append(rs.getBigDecimal("total_bs"))
                                  .append(",\"id_mesonero\":").append(rs.getInt("id_mesonero"))
                                  .append(",\"mesonero\":\"").append(escaparJson(rs.getString("mesonero_nombre"))).append("\"")
                                  .append(",\"minutos_activa\":").append(rs.getInt("minutos_activa"))
                                  .append(",\"precuenta\":").append(Servicio.ServicioMesa.tienePreFactura(rs.getInt("id")))
                                  .append(",\"fecha\":\"").append(rs.getString("fecha")).append("\"}");
                            }
                            sb.append("]");
                            enviarJson(exchange, 200, sb.toString());
                        }
                    }
                } finally {
                    DB_THROTTLE.release();
                }
            } catch (Exception ex) {
                enviarError(exchange, 500, "Error consultando mesas: " + ex.getMessage());
            }
        }
    }

    private static class MesaDetalleHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                enviarCorsOk(exchange);
                return;
            }
            if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
                enviarError(exchange, 405, "Método no permitido. Use GET.");
                return;
            }

            GestorTokensApi.SesionMesonero sesion = autenticarMesonero(exchange);
            if (sesion == null) {
                enviarError(exchange, 401, "No autorizado. Token de mesonero requerido.");
                return;
            }

            String query = exchange.getRequestURI().getQuery();
            int idSala = extraerQueryInt(query, "id_sala");
            int numMesa = extraerQueryInt(query, "num_mesa");
            int idPedido = extraerQueryInt(query, "id_pedido");

            try {
                if (!DB_THROTTLE.tryAcquire(5, TimeUnit.SECONDS)) {
                    enviarError(exchange, 503, "Servidor ocupado.");
                    return;
                }
                try (Connection con = new ProveedorConexionJdbc().getConnection()) {
                    String sqlPedido;
                    if (idPedido > 0) {
                        sqlPedido = "SELECT p.id, p.id_sala, p.num_mesa, p.total, p.total_bs, p.subtotal, p.iva_monto, p.fecha, p.id_mesonero, p.mesonero_nombre, "
                                  + "TIMESTAMPDIFF(MINUTE, p.fecha, NOW()) AS minutos_activa, s.nombre AS sala_nombre "
                                  + "FROM pedidos p LEFT JOIN salas s ON s.id = p.id_sala "
                                  + "WHERE p.id = ? AND p.estado = 'PENDIENTE'";
                    } else if (idSala > 0 && numMesa > 0) {
                        sqlPedido = "SELECT p.id, p.id_sala, p.num_mesa, p.total, p.total_bs, p.subtotal, p.iva_monto, p.fecha, p.id_mesonero, p.mesonero_nombre, "
                                  + "TIMESTAMPDIFF(MINUTE, p.fecha, NOW()) AS minutos_activa, s.nombre AS sala_nombre "
                                  + "FROM pedidos p LEFT JOIN salas s ON s.id = p.id_sala "
                                  + "WHERE p.id_sala = ? AND p.num_mesa = ? AND p.estado = 'PENDIENTE' AND p.cerrada_en IS NULL";
                    } else {
                        enviarError(exchange, 400, "Parámetros insuficientes. Especifique id_pedido o (id_sala y num_mesa).");
                        return;
                    }

                    try (PreparedStatement ps = con.prepareStatement(sqlPedido)) {
                        if (idPedido > 0) {
                            ps.setInt(1, idPedido);
                        } else {
                            ps.setInt(1, idSala);
                            ps.setInt(2, numMesa);
                        }

                        try (ResultSet rs = ps.executeQuery()) {
                            if (!rs.next()) {
                                enviarJson(exchange, 200, "{\"ok\":true,\"ocupada\":false,\"mensaje\":\"Mesa libre sin consumo pendiente\"}");
                                return;
                            }

                            int pedidoId = rs.getInt("id");
                            int salaId = rs.getInt("id_sala");
                            int mesaNum = rs.getInt("num_mesa");
                            String salaNom = rs.getString("sala_nombre");
                            String mesNom = rs.getString("mesonero_nombre");
                            int mesId = rs.getInt("id_mesonero");
                            int minutos = rs.getInt("minutos_activa");
                            BigDecimal totalUsd = rs.getBigDecimal("total");
                            BigDecimal totalBs = rs.getBigDecimal("total_bs");
                            BigDecimal subtotalUsd = rs.getBigDecimal("subtotal");
                            BigDecimal ivaUsd = rs.getBigDecimal("iva_monto");
                            String fecha = rs.getString("fecha");

                            // Consultar detalles
                            StringBuilder sbItems = new StringBuilder("[");
                            String sqlDet = "SELECT id, id_plato, nombre, cantidad, precio, comentario FROM detalle_pedidos WHERE id_pedido = ? ORDER BY id ASC";
                            try (PreparedStatement psDet = con.prepareStatement(sqlDet)) {
                                psDet.setInt(1, pedidoId);
                                try (ResultSet rsDet = psDet.executeQuery()) {
                                    boolean first = true;
                                    while (rsDet.next()) {
                                        if (!first) sbItems.append(",");
                                        first = false;
                                        sbItems.append("{\"id\":").append(rsDet.getInt("id"))
                                               .append(",\"id_plato\":").append(rsDet.getInt("id_plato"))
                                               .append(",\"nombre\":\"").append(escaparJson(rsDet.getString("nombre"))).append("\"")
                                               .append(",\"cantidad\":").append(rsDet.getInt("cantidad"))
                                               .append(",\"precio_usd\":").append(rsDet.getBigDecimal("precio"))
                                               .append(",\"comentario\":\"").append(escaparJson(rsDet.getString("comentario"))).append("\"}");
                                    }
                                }
                            }
                            sbItems.append("]");

                            String resp = String.format(java.util.Locale.US,
                                "{\"ok\":true,\"ocupada\":true,\"id_pedido\":%d,\"id_sala\":%d,\"num_mesa\":%d,"
                                + "\"sala\":\"%s\",\"id_mesonero\":%d,\"mesonero\":\"%s\",\"fecha\":\"%s\","
                                + "\"minutos_activa\":%d,\"subtotal_usd\":%.2f,\"iva_usd\":%.2f,\"total_usd\":%.2f,\"total_ves\":%.2f,"
                                + "\"items\":%s}",
                                pedidoId, salaId, mesaNum,
                                escaparJson(salaNom != null ? salaNom : "Sala " + salaId),
                                mesId, escaparJson(mesNom != null ? mesNom : "Mesonero"),
                                fecha != null ? fecha : "", minutos,
                                subtotalUsd != null ? subtotalUsd.doubleValue() : 0.0,
                                ivaUsd != null ? ivaUsd.doubleValue() : 0.0,
                                totalUsd != null ? totalUsd.doubleValue() : 0.0,
                                totalBs != null ? totalBs.doubleValue() : 0.0,
                                sbItems.toString());

                            enviarJson(exchange, 200, resp);
                        }
                    }
                } finally {
                    DB_THROTTLE.release();
                }
            } catch (Exception ex) {
                enviarError(exchange, 500, "Error consultando detalle de mesa: " + ex.getMessage());
            }
        }
    }

    private static class MesaPrecuentaHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                enviarCorsOk(exchange);
                return;
            }
            if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                enviarError(exchange, 405, "Método no permitido. Use POST.");
                return;
            }

            GestorTokensApi.SesionMesonero sesion = autenticarMesonero(exchange);
            if (sesion == null) {
                enviarError(exchange, 401, "No autorizado. Token de mesonero requerido.");
                return;
            }

            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            int idSala = extraerInt(body, "id_sala");
            int numMesa = extraerInt(body, "num_mesa");
            int idPedido = extraerInt(body, "id_pedido");

            try {
                if (!DB_THROTTLE.tryAcquire(5, TimeUnit.SECONDS)) {
                    enviarError(exchange, 503, "Servidor ocupado.");
                    return;
                }
                try (Connection con = new ProveedorConexionJdbc().getConnection()) {
                    String sql = (idPedido > 0)
                            ? "SELECT id, id_sala, num_mesa, total, total_bs FROM pedidos WHERE id = ? AND estado = 'PENDIENTE'"
                            : "SELECT id, id_sala, num_mesa, total, total_bs FROM pedidos WHERE id_sala = ? AND num_mesa = ? AND estado = 'PENDIENTE' AND cerrada_en IS NULL";

                    try (PreparedStatement ps = con.prepareStatement(sql)) {
                        if (idPedido > 0) {
                            ps.setInt(1, idPedido);
                        } else {
                            if (idSala <= 0 || numMesa <= 0) {
                                enviarError(exchange, 400, "Debe especificar id_pedido o (id_sala y num_mesa).");
                                return;
                            }
                            ps.setInt(1, idSala);
                            ps.setInt(2, numMesa);
                        }

                        try (ResultSet rs = ps.executeQuery()) {
                            if (!rs.next()) {
                                enviarError(exchange, 404, "No existe consumo pendiente para emitir pre-cuenta en la mesa indicada.");
                                return;
                            }
                            int pedidoId = rs.getInt("id");
                            int salaId = rs.getInt("id_sala");
                            int mesaNum = rs.getInt("num_mesa");
                            BigDecimal totalUsd = rs.getBigDecimal("total");
                            BigDecimal totalBs = rs.getBigDecimal("total_bs");

                            // Marcar inmediatamente en el servicio de mesas el estado de pre-factura (cambio visual azul)
                            Servicio.ServicioMesa.marcarPreFactura(pedidoId);

                            // Solicitar emisión física/asíncrona de pre-factura en la impresora de sala
                            Executors.newVirtualThreadPerTaskExecutor().submit(() -> {
                                try {
                                    PedidosDao pedidosDao = new PedidosDao();
                                    LoginDao empresaDao = new LoginDao();
                                    Servicio.PedidoPdfServicio serv = new Servicio.PedidoPdfServicio(
                                            pedidosDao::verPedido,
                                            pedidosDao::verPedidoDetalle,
                                            empresaDao::datosEmpresa,
                                            Servicio.GeneradorPdfPedido.conEstructuraMensual(
                                                    Servicio.GeneradorPdfPedido.resolverDirectorioFacturasPorDefecto()),
                                            Servicio.PedidoPdfServicio.AbridorPdf.porDefecto());
                                    serv.emitirPreFactura(pedidoId);
                                } catch (Exception exImp) {
                                    LOGGER.log(Level.WARNING, "Aviso de emisión física de pre-cuenta: " + exImp.getMessage());
                                }
                            });

                            String resp = String.format(java.util.Locale.US,
                                "{\"ok\":true,\"id_pedido\":%d,\"id_sala\":%d,\"num_mesa\":%d,\"total_usd\":%.2f,\"total_ves\":%.2f,"
                                + "\"mensaje\":\"Pre-cuenta de Mesa #%d solicitada e impresa exitosamente\"}",
                                pedidoId, salaId, mesaNum,
                                totalUsd != null ? totalUsd.doubleValue() : 0.0,
                                totalBs != null ? totalBs.doubleValue() : 0.0,
                                mesaNum);

                            enviarJson(exchange, 200, resp);
                        }
                    }
                } finally {
                    DB_THROTTLE.release();
                }
            } catch (Exception ex) {
                enviarError(exchange, 500, "Error al procesar pre-cuenta: " + ex.getMessage());
            }
        }
    }

    private static class PlatosHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                enviarCorsOk(exchange);
                return;
            }
            try {
                if (!DB_THROTTLE.tryAcquire(5, TimeUnit.SECONDS)) {
                    enviarError(exchange, 503, "Servidor ocupado.");
                    return;
                }
                try (Connection con = new ProveedorConexionJdbc().getConnection()) {
                    String path = exchange.getRequestURI() != null ? exchange.getRequestURI().getPath() : "";
                    java.util.regex.Matcher varMatcher = java.util.regex.Pattern
                            .compile("^/api/v1/platos/(\\d+)/variantes/?$")
                            .matcher(path != null ? path : "");
                    if (varMatcher.matches()) {
                        int idPlato = Integer.parseInt(varMatcher.group(1));
                        List<com.restaurante.shared.dto.GrupoVarianteDto> grupos =
                                Modelo.VariantesPlatoDao.listarActivosPorPlato(con, idPlato);
                        enviarJson(exchange, 200, serializarGruposVariantesJson(grupos));
                        return;
                    }
                    String sql = """
                        SELECT p.id, p.nombre, p.precio_usd, p.precio_ves, p.aplica_iva,
                               COALESCE(c.nombre, 'General') AS categoria, COALESCE(c.id, 0) AS id_categoria,
                               p.enviar_cocina, COALESCE(c.va_a_cocina, 1) AS categoria_va_a_cocina,
                               CASE WHEN pf.nombre_clave IS NULL THEN 0 ELSE 1 END AS favorito
                        FROM platos p
                        LEFT JOIN plato_categoria pc ON pc.nombre_clave = p.nombre_clave
                        LEFT JOIN categorias c ON c.id = pc.id_categoria
                        LEFT JOIN plato_favorito pf ON pf.nombre_clave = p.nombre_clave
                        WHERE p.activo = 1 AND (p.oculto IS NULL OR p.oculto = 0)
                        ORDER BY favorito DESC, categoria ASC, p.nombre ASC
                        """;
                    try (PreparedStatement ps = con.prepareStatement(sql);
                         ResultSet rs = ps.executeQuery()) {
                        StringBuilder sb = new StringBuilder("[");
                        boolean primero = true;
                        while (rs.next()) {
                            if (!primero) sb.append(",");
                            primero = false;
                            int rawEnviarCocina = rs.getInt("enviar_cocina");
                            boolean enviarCocinaNulo = rs.wasNull();
                            sb.append("{\"id\":").append(rs.getInt("id"))
                              .append(",\"nombre\":\"").append(escaparJson(rs.getString("nombre"))).append("\"")
                              .append(",\"precio_usd\":").append(rs.getBigDecimal("precio_usd"))
                              .append(",\"precio_ves\":").append(rs.getBigDecimal("precio_ves"))
                              .append(",\"aplica_iva\":").append(rs.getInt("aplica_iva") != 0)
                              .append(",\"id_categoria\":").append(rs.getInt("id_categoria"))
                              .append(",\"categoria\":\"").append(escaparJson(rs.getString("categoria"))).append("\"")
                              .append(",\"favorito\":").append(rs.getInt("favorito") != 0)
                              .append(",\"enviarCocina\":").append(enviarCocinaNulo ? "null" : String.valueOf(rawEnviarCocina != 0))
                              .append(",\"categoriaVaACocina\":").append(rs.getInt("categoria_va_a_cocina") != 0)
                              .append("}");
                        }
                        sb.append("]");
                        enviarJson(exchange, 200, sb.toString());
                    }
                } finally {
                    DB_THROTTLE.release();
                }
            } catch (Exception ex) {
                enviarError(exchange, 500, "Error consultando platos: " + ex.getMessage());
            }
        }

        private static String serializarGruposVariantesJson(
                List<com.restaurante.shared.dto.GrupoVarianteDto> grupos) {
            StringBuilder sb = new StringBuilder("[");
            if (grupos != null) {
                for (int i = 0; i < grupos.size(); i++) {
                    com.restaurante.shared.dto.GrupoVarianteDto g = grupos.get(i);
                    if (i > 0) sb.append(",");
                    sb.append("{\"id\":").append(g.id())
                      .append(",\"idPlato\":").append(g.idPlato())
                      .append(",\"nombre\":\"").append(escaparJson(g.nombre())).append("\"")
                      .append(",\"seleccion\":\"").append(escaparJson(g.seleccion() != null ? g.seleccion().name() : "UNICA")).append("\"")
                      .append(",\"orden\":").append(g.orden())
                      .append(",\"activo\":").append(g.activo())
                      .append(",\"opciones\":[");
                    List<com.restaurante.shared.dto.OpcionVarianteDto> ops = g.opciones();
                    if (ops != null) {
                        for (int j = 0; j < ops.size(); j++) {
                            com.restaurante.shared.dto.OpcionVarianteDto o = ops.get(j);
                            if (j > 0) sb.append(",");
                            sb.append("{\"id\":").append(o.id())
                              .append(",\"idGrupo\":").append(o.idGrupo())
                              .append(",\"nombre\":\"").append(escaparJson(o.nombre())).append("\"")
                              .append(",\"orden\":").append(o.orden())
                              .append(",\"activo\":").append(o.activo())
                              .append("}");
                        }
                    }
                    sb.append("]}");
                }
            }
            sb.append("]");
            return sb.toString();
        }
    }

    private static class IndicacionesCocinaHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                enviarCorsOk(exchange);
                return;
            }
            if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
                enviarError(exchange, 405, "Método no permitido. Use GET.");
                return;
            }
            GestorTokensApi.SesionMesonero sesion = autenticarMesonero(exchange);
            if (sesion == null) {
                enviarError(exchange, 401, "No autorizado. Token de mesonero requerido.");
                return;
            }
            try {
                if (!DB_THROTTLE.tryAcquire(5, TimeUnit.SECONDS)) {
                    enviarError(exchange, 503, "Servidor ocupado.");
                    return;
                }
                try {
                    String valor = new ConfiguracionSistemaDao(new ProveedorConexionJdbc())
                            .obtener(CatalogoConfiguracionOperativa.INDICACIONES_COCINA, null);
                    List<String> indicaciones = CatalogoConfiguracionOperativa.indicacionesCocinaComoLista(valor);
                    StringBuilder sb = new StringBuilder("{\"indicaciones\":[");
                    for (int i = 0; i < indicaciones.size(); i++) {
                        if (i > 0) sb.append(",");
                        sb.append("\"").append(escaparJson(indicaciones.get(i))).append("\"");
                    }
                    sb.append("]}");
                    enviarJson(exchange, 200, sb.toString());
                } finally {
                    DB_THROTTLE.release();
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                enviarError(exchange, 503, "Operación interrumpida.");
            } catch (Exception ex) {
                enviarError(exchange, 500, "Error al consultar las indicaciones de cocina: " + ex.getMessage());
            }
        }
    }

    private static class ComandasHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                enviarCorsOk(exchange);
                return;
            }
            if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                enviarError(exchange, 405, "Método no permitido. Use POST.");
                return;
            }

            // Autenticación Zero-Trust: validar token de mesonero firmado con HMAC-SHA256 (NIST SP 800-207)
            GestorTokensApi.SesionMesonero sesion = autenticarMesonero(exchange);
            if (sesion == null) {
                enviarError(exchange, 401, "Acceso no autorizado. Token de comanda inválido o sesión expirada.");
                return;
            }

            // Rate Limiting diferenciado por mesonero (15 req/s) para evitar DoS sin bloquear el router Wi-Fi común
            if (!GestorTokensApi.verificarRateLimitMesonero(sesion.idMesonero(), 15)) {
                enviarError(exchange, 429, "Límite de tasa de comandas excedido para el mesonero #" + sesion.idMesonero());
                return;
            }

            // 1. Control de Idempotencia estricto (Anti-duplicación Wi-Fi)
            String idempotencyKey = exchange.getRequestHeaders().getFirst("Idempotency-Key");
            if (idempotencyKey != null && !idempotencyKey.isBlank()) {
                RespuestaIdempotente cacheada = CACHE_IDEMPOTENCIA.get(idempotencyKey.trim());
                if (cacheada != null && !cacheada.haExpirado()) {
                    LOGGER.info("Petición de comanda absorbida por Idempotency-Key: " + idempotencyKey);
                    enviarJson(exchange, cacheada.codigoStatus(), cacheada.cuerpoJson());
                    return;
                }
            }

            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            if (body.isBlank()) {
                enviarError(exchange, 400, "Payload vacío.");
                return;
            }

            String backendUrl = System.getProperty("restaurante.backend.url");
            if (backendUrl == null || backendUrl.isBlank()) backendUrl = System.getenv("RESTAURANTE_BACKEND_URL");
            if (backendUrl != null && !backendUrl.isBlank()) {
                reenviarComandaAlBackend(exchange, body, backendUrl.trim(), idempotencyKey);
                return;
            }

            try {
                if (!DB_THROTTLE.tryAcquire(5, TimeUnit.SECONDS)) {
                    enviarError(exchange, 503, "Servidor ocupado. Intente en unos segundos.");
                    return;
                }
                try {
                    ProveedorConexionJdbc proveedor = new ProveedorConexionJdbc();
                    PedidosDao pedidosDao = new PedidosDao(proveedor);

                    // Parsear comanda
                    ComandaPayload comanda = parsearComandaJson(body);
                    if (comanda.idSala <= 0 || comanda.numMesa <= 0) {
                        enviarError(exchange, 400, "Sala y número de mesa son obligatorios y deben ser mayores a cero.");
                        return;
                    }
                    if (comanda.items.isEmpty()) {
                        enviarError(exchange, 400, "Debe agregar al menos un ítem válido a la comanda.");
                        return;
                    }

                    // Enforzar identidad criptográfica autenticada (elimina suplantación OWASP A01)
                    comanda.idMesonero = sesion.idMesonero();
                    comanda.mesoneroNombre = sesion.nombre();

                    // Validación paranoica de sala y número de mesa contra base de datos
                    try (Connection conVal = proveedor.getConnection();
                         PreparedStatement psSala = conVal.prepareStatement("SELECT mesas FROM salas WHERE id = ?")) {
                        psSala.setInt(1, comanda.idSala);
                        try (ResultSet rsSala = psSala.executeQuery()) {
                            if (!rsSala.next()) {
                                enviarError(exchange, 400, "La sala #" + comanda.idSala + " no existe en el sistema.");
                                return;
                            }
                            int maxMesas = rsSala.getInt("mesas");
                            if (comanda.numMesa > maxMesas) {
                                enviarError(exchange, 400, "La mesa #" + comanda.numMesa + " no existe en la sala (máximo configurado: " + maxMesas + ").");
                                return;
                            }
                        }
                    }

                    // Validación paranoica de límites por ítem y sanitización contra inyecciones
                    for (ItemComandaDto it : comanda.items) {
                        if (it.idPlato <= 0) {
                            enviarError(exchange, 400, "Identificador de plato inválido (" + it.idPlato + ").");
                            return;
                        }
                        if (it.cantidad <= 0) {
                            enviarError(exchange, 400, "La cantidad del plato #" + it.idPlato + " debe ser mayor a cero.");
                            return;
                        }
                        if (it.cantidad > 100) {
                            enviarError(exchange, 400, "La cantidad del plato #" + it.idPlato + " excede el límite permitido por comanda (100).");
                            return;
                        }
                        if (it.notas != null) {
                            it.notas = it.notas.replaceAll("<[^>]*>", "").trim();
                            if (it.notas.length() > 250) {
                                it.notas = it.notas.substring(0, 250);
                            }
                        }
                    }

                    // Cargar parámetros de configuración del sistema (Tasa e IVA)
                    ConfiguracionServicio configServicio = new ConfiguracionServicio();
                    BigDecimal tasa = configServicio.tasaDolarVigente();
                    if (tasa == null || tasa.signum() <= 0) {
                        enviarError(exchange, 503, "Sin tasa de cambio oficial configurada.");
                        return;
                    }
                    BigDecimal ivaPorcentaje = configServicio.getDecimal(ConfigClaves.IVA_PORCENTAJE, BigDecimal.valueOf(16.00));
                    boolean imprimirComanda = configServicio.getBoolean(ConfigClaves.IMPRIMIR_COMANDA_COCINA, true)
                            && comanda.imprimirComanda;

                    // Cargar y validar cada ítem contra el catálogo oficial de la BD
                    List<DetallePedido> itemsNuevos = new ArrayList<>();
                    try (Connection con = proveedor.getConnection()) {
                        for (ItemComandaDto it : comanda.items) {
                            try (PreparedStatement ps = con.prepareStatement(
                                    "SELECT id, nombre, precio, moneda_base, precio_usd, precio_ves, precio_incluye_iva, aplica_iva FROM platos WHERE id = ? AND activo = 1")) {
                                ps.setInt(1, it.idPlato);
                                try (ResultSet rs = ps.executeQuery()) {
                                    if (!rs.next()) {
                                        enviarError(exchange, 400, "El plato #" + it.idPlato + " no existe o está inactivo.");
                                        return;
                                    }
                                    DetallePedido det = new DetallePedido();
                                    det.setIdPlato(rs.getInt("id"));
                                    det.setNombre(rs.getString("nombre"));
                                    det.setCantidad(it.cantidad);
                                    BigDecimal precio = rs.getBigDecimal("precio");
                                    det.setPrecioDecimal(precio != null ? precio : BigDecimal.ZERO);
                                    String moneda = rs.getString("moneda_base");
                                    det.setMonedaBase(moneda != null && !moneda.isBlank() ? moneda : "USD");
                                    det.setAplicaIva(rs.getInt("aplica_iva") != 0);
                                    det.setPrecioIncluyeIva(rs.getInt("precio_incluye_iva") == 1);
                                    det.setIvaPorcentaje(det.getAplicaIva() ? ivaPorcentaje : BigDecimal.ZERO.setScale(2));
                                    det.setComentario(it.notas != null ? it.notas.trim() : "");
                                    det.setEnviarCocina(it.enviarACocina);
                                    if (it.idsOpcionesVariantes != null && !it.idsOpcionesVariantes.isEmpty()) {
                                        det.setIdsOpcionesVariantes(new ArrayList<>(it.idsOpcionesVariantes));
                                    }
                                    itemsNuevos.add(det);
                                }
                            }
                        }
                    }

                    // Verificar si la mesa ya tiene pedido pendiente
                    int idPedidoExistente = 0;
                    try (Connection con = proveedor.getConnection();
                         PreparedStatement ps = con.prepareStatement(
                                 "SELECT id FROM pedidos WHERE id_sala = ? AND num_mesa = ? AND estado = 'PENDIENTE' AND cerrada_en IS NULL")) {
                        ps.setInt(1, comanda.idSala);
                        ps.setInt(2, comanda.numMesa);
                        try (ResultSet rs = ps.executeQuery()) {
                            if (rs.next()) {
                                idPedidoExistente = rs.getInt("id");
                            }
                        }
                    }

                    List<DetallePedido> detallesParaGuardar;
                    if (idPedidoExistente > 0) {
                        List<DetallePedido> detallesActuales = pedidosDao.verPedidoDetalle(idPedidoExistente);
                        detallesParaGuardar = new ArrayList<>(detallesActuales);
                        detallesParaGuardar.addAll(itemsNuevos);
                    } else {
                        detallesParaGuardar = itemsNuevos;
                    }

                    CalculoMonetarioPedido.CalculoPedido calc = CalculoMonetarioPedido.calcularPedido(detallesParaGuardar, tasa);

                    Pedidos p = new Pedidos();
                    if (idPedidoExistente > 0) {
                        p.setId(idPedidoExistente);
                    }
                    p.setId_sala(comanda.idSala);
                    p.setNum_mesa(comanda.numMesa);
                    p.setTipoPedido("MESA");
                    p.setSubtotal(calc.subtotalUsd());
                    p.setIvaPorcentaje(ivaPorcentaje);
                    p.setIvaMonto(calc.ivaUsd());
                    p.setTotalDecimal(calc.totalUsd());
                    p.setTasaCambio(tasa);
                    p.setSubtotalBs(calc.subtotalVes());
                    p.setIvaBs(calc.ivaVes());
                    p.setTotalBs(calc.totalVes());
                    p.setUsuario(sesion.nombre());
                    p.setIdMesonero(sesion.idMesonero());
                    p.setMesoneroNombre(sesion.nombre());

                    ResultadoPedidoComanda resultado;
                    if (idPedidoExistente > 0) {
                        resultado = pedidosDao.actualizarPedidoCompletoConMarcha(idPedidoExistente, p, detallesParaGuardar, imprimirComanda);
                    } else {
                        resultado = pedidosDao.registrarPedidoCompletoConMarcha(p, detallesParaGuardar, imprimirComanda);
                    }

                    int idPedidoFinal = resultado.idPedido();

                    // Impresión asíncrona de comanda a cocina para los ítems nuevos
                    if (imprimirComanda && resultado.marcha() != null && !resultado.marcha().movimientos().isEmpty()) {
                        String salaTexto = obtenerNombreSala(proveedor, comanda.idSala);
                        ServicioComandaCocina.imprimirAsync(resultado.marcha(), salaTexto, comanda.numMesa, p.getMesoneroNombre());
                    }

                    String jsonRespuesta = "{\"ok\":true,\"id_pedido\":" + idPedidoFinal
                            + ",\"id_sala\":" + comanda.idSala + ",\"num_mesa\":" + comanda.numMesa
                            + ",\"items_enviados\":" + itemsNuevos.size()
                            + ",\"mensaje\":\"Comanda enviada a cocina exitosamente\"}";

                    if (idempotencyKey != null && !idempotencyKey.isBlank()) {
                        CACHE_IDEMPOTENCIA.put(idempotencyKey.trim(), new RespuestaIdempotente(200, jsonRespuesta, Instant.now().plusSeconds(86400)));
                    }

                    enviarJson(exchange, 200, jsonRespuesta);

                } finally {
                    DB_THROTTLE.release();
                }
            } catch (PedidoPendienteExistenteException ex) {
                LOGGER.log(Level.INFO, "Conflicto de concurrencia al registrar comanda: {0}", ex.getMessage());
                enviarError(exchange, 409, ex.getMessage());
            } catch (Exception ex) {
                LOGGER.log(Level.WARNING, "Error procesando comanda desde tablet: " + ex.getMessage(), ex);
                enviarError(exchange, 500, "Error despachando comanda: " + ex.getMessage());
            }
        }

        private void reenviarComandaAlBackend(HttpExchange exchange, String body, String backendUrl,
                String idempotencyKey) throws IOException {
            try {
                ComandaPayload comanda = parsearComandaJson(body);
                if (comanda.idSala <= 0 || comanda.numMesa <= 0 || comanda.items.isEmpty()) {
                    enviarError(exchange, 400, "Sala, mesa e ítems válidos son obligatorios.");
                    return;
                }
                for (ItemComandaDto it : comanda.items) {
                    if (it.idPlato <= 0) {
                        enviarError(exchange, 400, "Identificador de plato inválido (" + it.idPlato + ").");
                        return;
                    }
                }
                String token = exchange.getRequestHeaders().getFirst("Authorization");
                if (token == null || token.isBlank()) token = "Bearer " + exchange.getRequestHeaders().getFirst("X-Auth-Token");
                String base = backendUrl.endsWith("/") ? backendUrl : backendUrl + "/";
                HttpClient cliente = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
                URI versionUri = URI.create(base).resolve("api/v1/pedidos/version-mesa?idSala="
                        + comanda.idSala + "&numeroMesa=" + comanda.numMesa);
                HttpRequest versionRequest = HttpRequest.newBuilder(versionUri).timeout(Duration.ofSeconds(5))
                        .header("Authorization", token).GET().build();
                HttpResponse<String> versionResponse = cliente.send(versionRequest,
                        HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                if (versionResponse.statusCode() != 200) {
                    enviarError(exchange, versionResponse.statusCode(), mensajeBackend(versionResponse.body()));
                    return;
                }
                int versionEsperada = extraerInt(versionResponse.body(), "version");
                StringBuilder json = new StringBuilder("{\"idSala\":").append(comanda.idSala)
                        .append(",\"numeroMesa\":").append(comanda.numMesa).append(",\"versionEsperada\":")
                        .append(versionEsperada).append(",\"imprimirComanda\":").append(comanda.imprimirComanda)
                        .append(",\"items\":[");
                for (int i = 0; i < comanda.items.size(); i++) {
                    ItemComandaDto item = comanda.items.get(i);
                    if (i > 0) json.append(',');
                    json.append("{\"idPlato\":").append(item.idPlato).append(",\"cantidad\":")
                            .append(item.cantidad).append(",\"comentario\":\"")
                            .append(escaparJson(item.notas)).append("\",\"enviarACocina\":")
                            .append(item.enviarACocina).append("}");
                }
                json.append("]}");
                String claveOriginal = idempotencyKey == null || idempotencyKey.isBlank()
                        ? UUID.randomUUID().toString() : idempotencyKey.trim();
                String claveBackend = UUID.nameUUIDFromBytes(claveOriginal.getBytes(StandardCharsets.UTF_8)).toString();
                HttpRequest comandaRequest = HttpRequest.newBuilder(URI.create(base).resolve("api/v1/comandas"))
                        .timeout(Duration.ofSeconds(8)).header("Authorization", token)
                        .header("Idempotency-Key", claveBackend).header("Content-Type", "application/json; charset=UTF-8")
                        .POST(HttpRequest.BodyPublishers.ofString(json.toString(), StandardCharsets.UTF_8)).build();
                HttpResponse<String> response = cliente.send(comandaRequest,
                        HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                if (response.statusCode() < 200 || response.statusCode() >= 300) {
                    enviarError(exchange, response.statusCode(), mensajeBackend(response.body()));
                    return;
                }
                String respuesta = "{\"ok\":true,\"id_pedido\":" + extraerInt(response.body(), "idPedido")
                        + ",\"id_sala\":" + comanda.idSala + ",\"num_mesa\":" + comanda.numMesa
                        + ",\"items_enviados\":" + comanda.items.size()
                        + ",\"mensaje\":\"Comanda enviada a cocina exitosamente\"}";
                enviarJson(exchange, response.statusCode(), respuesta);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                enviarError(exchange, 503, "Solicitud interrumpida hacia el backend.");
            } catch (Exception ex) {
                LOGGER.log(Level.WARNING, "No se pudo reenviar comanda al backend separado", ex);
                enviarError(exchange, 503, "El backend de pedidos no está disponible.");
            }
        }

        private String mensajeBackend(String body) {
            String mensaje = extraerString(body, "mensaje");
            if (mensaje.isBlank()) mensaje = extraerString(body, "error");
            return mensaje.isBlank() ? "El backend rechazó la operación." : mensaje;
        }
    }

    private static class PedidoComandasHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                enviarCorsOk(exchange);
                return;
            }
            String metodo = exchange.getRequestMethod();
            if (!"GET".equalsIgnoreCase(metodo) && !"POST".equalsIgnoreCase(metodo)) {
                enviarError(exchange, 405, "Método no permitido. Use GET o POST.");
                return;
            }

            GestorTokensApi.SesionMesonero sesion = autenticarMesonero(exchange);
            if (sesion == null) {
                enviarError(exchange, 401, "No autorizado. Token de mesonero requerido.");
                return;
            }

            if ("POST".equalsIgnoreCase(metodo)) {
                manejarAccionComanda(exchange, sesion);
                return;
            }

            int idPedido = extraerIdPedidoComandas(exchange.getRequestURI().getPath());
            if (idPedido <= 0) {
                enviarError(exchange, 400, "Identificador de pedido inválido.");
                return;
            }

            try {
                if (!DB_THROTTLE.tryAcquire(5, TimeUnit.SECONDS)) {
                    enviarError(exchange, 503, "Servidor ocupado.");
                    return;
                }
                try {
                    ProveedorConexionJdbc proveedor = new ProveedorConexionJdbc();
                    boolean existe;
                    Map<Long, String> creadoEnPorMarcha = new HashMap<>();
                    try (Connection con = proveedor.getConnection();
                         PreparedStatement psExiste = con.prepareStatement("SELECT id FROM pedidos WHERE id = ?");
                         PreparedStatement psCreado = con.prepareStatement(
                                 "SELECT id, creado_en FROM comandas_marchas WHERE id_pedido = ?")) {
                        psExiste.setInt(1, idPedido);
                        try (ResultSet rs = psExiste.executeQuery()) {
                            existe = rs.next();
                        }
                        if (existe) {
                            psCreado.setInt(1, idPedido);
                            try (ResultSet rs = psCreado.executeQuery()) {
                                while (rs.next()) {
                                    java.sql.Timestamp creadoEn = rs.getTimestamp("creado_en");
                                    creadoEnPorMarcha.put(rs.getLong("id"),
                                            creadoEn == null ? null : creadoEn.toLocalDateTime().toString());
                                }
                            }
                        }
                    }
                    if (!existe) {
                        enviarError(exchange, 404, "No existe el pedido " + idPedido + ".");
                        return;
                    }

                    List<ComandaMarcha> marchas = new PedidosDao(proveedor).listarComandasMarchas(idPedido);
                    StringBuilder sb = new StringBuilder("{\"ok\":true,\"id_pedido\":").append(idPedido)
                            .append(",\"comandas\":[");
                    boolean primeraMarcha = true;
                    for (ComandaMarcha marcha : marchas) {
                        if (!primeraMarcha) sb.append(",");
                        primeraMarcha = false;
                        String creadoEn = creadoEnPorMarcha.get(marcha.id());
                        sb.append("{\"numeroMarcha\":").append(marcha.secuencia())
                                .append(",\"tipo\":\"").append(escaparJson(marcha.tipo().name())).append("\"")
                                .append(",\"creadoEn\":");
                        if (creadoEn == null) sb.append("null");
                        else sb.append("\"").append(escaparJson(creadoEn)).append("\"");
                        sb.append(",\"movimientos\":[");
                        boolean primerMovimiento = true;
                        for (MovimientoComanda movimiento : marcha.movimientos()) {
                            if (!primerMovimiento) sb.append(",");
                            primerMovimiento = false;
                            sb.append("{\"accion\":\"").append(escaparJson(movimiento.accion().name())).append("\"")
                                    .append(",\"cantidad\":").append(movimiento.cantidad())
                                    .append(",\"nombre\":\"").append(escaparJson(movimiento.nombre())).append("\"")
                                    .append(",\"comentario\":\"")
                                    .append(escaparJson(movimiento.comentario() != null ? movimiento.comentario() : ""))
                                    .append("\"")
                                    .append(",\"variantes\":\"")
                                    .append(escaparJson(movimiento.variantes() != null ? movimiento.variantes() : ""))
                                    .append("\"}");
                        }
                        sb.append("]}");
                    }
                    sb.append("]}");
                    enviarJson(exchange, 200, sb.toString());
                } finally {
                    DB_THROTTLE.release();
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                enviarError(exchange, 503, "Operación interrumpida.");
            } catch (Exception ex) {
                enviarError(exchange, 500, "Error consultando comandas del pedido: " + ex.getMessage());
            }
        }

        private int extraerIdPedidoComandas(String path) {
            if (path == null) return 0;
            String[] partes = path.split("/");
            if (partes.length != 6 || !"api".equals(partes[1]) || !"v1".equals(partes[2])
                    || !"pedidos".equals(partes[3]) || !"comandas".equals(partes[5])) {
                return 0;
            }
            try {
                return Integer.parseInt(partes[4]);
            } catch (NumberFormatException ex) {
                return 0;
            }
        }

        /**
         * POST /api/v1/pedidos/{id}/comandas/{secuencia}/reimprimir|reenviar.
         * Delega en {@link PedidosDao} (reimpresión del incremento persistido y reenvío
         * inteligente anti-duplicado, solo última marcha de una cuenta PENDIENTE).
         */
        private void manejarAccionComanda(HttpExchange exchange, GestorTokensApi.SesionMesonero sesion)
                throws IOException {
            String path = exchange.getRequestURI().getPath();
            String[] partes = path == null ? new String[0] : path.split("/");
            if (partes.length != 8 || !"api".equals(partes[1]) || !"v1".equals(partes[2])
                    || !"pedidos".equals(partes[3]) || !"comandas".equals(partes[5])
                    || (!"reimprimir".equals(partes[7]) && !"reenviar".equals(partes[7]))) {
                enviarError(exchange, 404, "Ruta de acción de comanda no encontrada.");
                return;
            }
            int idPedido;
            int secuencia;
            try {
                idPedido = Integer.parseInt(partes[4]);
                secuencia = Integer.parseInt(partes[6]);
            } catch (NumberFormatException ex) {
                enviarError(exchange, 400, "Identificador de pedido o comanda inválido.");
                return;
            }
            if (idPedido <= 0 || secuencia <= 0) {
                enviarError(exchange, 400, "Identificador de pedido o comanda inválido.");
                return;
            }
            String actor = sesion.nombre() != null && !sesion.nombre().isBlank()
                    ? sesion.nombre() : "Mesonero PWA";
            boolean reimprimir = "reimprimir".equals(partes[7]);
            try {
                if (!DB_THROTTLE.tryAcquire(5, TimeUnit.SECONDS)) {
                    enviarError(exchange, 503, "Servidor ocupado.");
                    return;
                }
                try {
                    PedidosDao dao = new PedidosDao(new ProveedorConexionJdbc());
                    if (reimprimir) {
                        ResultadoReimpresionComandaDto resultado = dao.reimprimirComanda(idPedido, secuencia, actor);
                        enviarJson(exchange, 200, "{\"ok\":true,\"idPedido\":" + resultado.idPedido()
                                + ",\"secuencia\":" + resultado.secuencia()
                                + ",\"reimpresa\":" + resultado.reimpresa() + "}");
                    } else {
                        ResultadoReenvioComandaDto resultado = dao.reenviarComanda(idPedido, secuencia, actor);
                        enviarJson(exchange, 200, "{\"ok\":true,\"idPedido\":" + resultado.idPedido()
                                + ",\"secuenciaOrigen\":" + resultado.secuenciaOrigen()
                                + ",\"secuenciaNueva\":" + resultado.secuenciaNueva()
                                + ",\"repetida\":" + resultado.repetida() + "}");
                    }
                } finally {
                    DB_THROTTLE.release();
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                enviarError(exchange, 503, "Operación interrumpida.");
            } catch (ErrorAplicacionException ex) {
                String mensaje = ex.getMessage() != null ? ex.getMessage() : "La acción de comanda no es válida.";
                int status = mensaje.toLowerCase().contains("no encontrad") ? 404 : 400;
                enviarError(exchange, status, mensaje);
            } catch (Exception ex) {
                enviarError(exchange, 500, "Error ejecutando la acción de comanda: " + ex.getMessage());
            }
        }
    }

    private static class TelemetriaHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                enviarCorsOk(exchange);
                return;
            }

            // Validar token si está configurado
            String tokenConfigurado = ServicioTunelSsh.getTokenAdmin();
            if (!tokenConfigurado.isBlank()) {
                String tokenRecibido = "";
                String authHeader = exchange.getRequestHeaders().getFirst("Authorization");
                if (authHeader != null && authHeader.toLowerCase().startsWith("bearer ")) {
                    tokenRecibido = authHeader.substring(7).trim();
                }
                if (tokenRecibido.isBlank()) {
                    tokenRecibido = exchange.getRequestHeaders().getFirst("X-Admin-Token");
                }
                if (tokenRecibido == null || tokenRecibido.isBlank()) {
                    String query = exchange.getRequestURI().getQuery();
                    if (query != null && query.contains("token=")) {
                        tokenRecibido = query.replaceAll(".*token=([^&]+).*", "$1").trim();
                    }
                }
                if (tokenRecibido == null || !tokenConfigurado.equals(tokenRecibido.trim())) {
                    enviarError(exchange, 401, "Acceso no autorizado. Token gerencial inválido o ausente.");
                    return;
                }
            }

            try {
                if (!DB_THROTTLE.tryAcquire(5, TimeUnit.SECONDS)) {
                    enviarError(exchange, 503, "Servidor ocupado.");
                    return;
                }
                try {
                    ProveedorConexionJdbc proveedor = new ProveedorConexionJdbc();
                    EstadisticasDashboard stats;
                    boolean dbOk = true;
                    try {
                        ClienteDao clienteDao = new ClienteDao(proveedor);
                        stats = clienteDao.obtenerEstadisticasDashboard();
                    } catch (Exception exDb) {
                        LOGGER.log(Level.WARNING, "Error consultando estadísticas para telemetría: " + exDb.getMessage());
                        stats = new EstadisticasDashboard();
                        dbOk = false;
                    }

                    ValidadorLicencia lic = ValidadorLicencia.getInstancia();
                    CircuitBreakerImpresora cb = SpoolerCocinaTcp.getCircuitBreaker();
                    java.math.BigDecimal ventasHoyUsd = stats.getVentasHoyDolares() != null ? stats.getVentasHoyDolares() : java.math.BigDecimal.ZERO;
                    java.math.BigDecimal ticketPromUsd = stats.getPedidosHoy() > 0
                            ? ventasHoyUsd.divide(java.math.BigDecimal.valueOf(stats.getPedidosHoy()), 2, java.math.RoundingMode.HALF_UP)
                            : java.math.BigDecimal.ZERO.setScale(2, java.math.RoundingMode.HALF_UP);
                    java.math.BigDecimal ventasAyerUsd = java.math.BigDecimal.ZERO.setScale(2, java.math.RoundingMode.HALF_UP);
                    java.math.BigDecimal ventasAyerBs = java.math.BigDecimal.ZERO.setScale(2, java.math.RoundingMode.HALF_UP);
                    int platosAgotados = 0;
                    int platosStockBajo = 0;
                    int anuladosHoy = 0;
                    try (java.sql.Connection cn = proveedor.getConnection()) {
                        java.time.LocalDate ayer = java.time.LocalDate.now().minusDays(1);
                        try (java.sql.PreparedStatement psAyer = cn.prepareStatement(
                                "SELECT COALESCE(SUM(total), 0) AS usd, COALESCE(SUM(total_bs), 0) AS bs "
                                + "FROM pedidos WHERE estado = 'FINALIZADO' AND DATE(fecha) = ?")) {
                            psAyer.setDate(1, java.sql.Date.valueOf(ayer));
                            try (java.sql.ResultSet rsAyer = psAyer.executeQuery()) {
                                if (rsAyer.next()) {
                                    java.math.BigDecimal u = rsAyer.getBigDecimal("usd");
                                    java.math.BigDecimal b = rsAyer.getBigDecimal("bs");
                                    if (u != null) ventasAyerUsd = u.setScale(2, java.math.RoundingMode.HALF_UP);
                                    if (b != null) ventasAyerBs = b.setScale(2, java.math.RoundingMode.HALF_UP);
                                }
                            }
                        } catch (Exception ignored) { }
                        try (java.sql.PreparedStatement ps = cn.prepareStatement(
                                "SELECT COALESCE(SUM(CASE WHEN stock_actual <= 0 THEN 1 ELSE 0 END), 0) AS agotados, "
                                + "COALESCE(SUM(CASE WHEN stock_actual > 0 AND stock_actual <= stock_minimo THEN 1 ELSE 0 END), 0) AS bajos "
                                + "FROM platos WHERE controla_stock = 1 AND estado = 1");
                             java.sql.ResultSet rs = ps.executeQuery()) {
                            if (rs.next()) {
                                platosAgotados = rs.getInt("agotados");
                                platosStockBajo = rs.getInt("bajos");
                            }
                        } catch (Exception ignored) { }
                        try (java.sql.PreparedStatement psAnu = cn.prepareStatement(
                                "SELECT COUNT(*) FROM pedidos WHERE estado = 'ANULADO' AND DATE(fecha) = ?")) {
                            psAnu.setDate(1, java.sql.Date.valueOf(java.time.LocalDate.now()));
                            try (java.sql.ResultSet rsAnu = psAnu.executeQuery()) {
                                if (rsAnu.next()) {
                                    anuladosHoy = rsAnu.getInt(1);
                                }
                            }
                        } catch (Exception ignored) { }
                    } catch (Exception ignored) { }

                    StringBuilder sb = new StringBuilder("{");
                    sb.append("\"ok\":true,");
                    sb.append("\"empresa\":\"").append(escaparJson(lic.getNombreEmpresa())).append("\",");
                    sb.append("\"rif\":\"").append(escaparJson(lic.getRif())).append("\",");
                    sb.append("\"licencia_activa\":").append(lic.isActiva()).append(",");
                    sb.append("\"ventas\":{");
                    sb.append("\"ventas_usd\":").append(stats.getVentasHoyDolares()).append(",");
                    sb.append("\"ventas_bs\":").append(stats.getVentasHoyBs()).append(",");
                    sb.append("\"pedidos_hoy\":").append(stats.getPedidosHoy()).append(",");
                    sb.append("\"ventas_ayer_usd\":").append(ventasAyerUsd).append(",");
                    sb.append("\"ventas_ayer_bs\":").append(ventasAyerBs).append(",");
                    sb.append("\"ticket_promedio_usd\":").append(ticketPromUsd).append(",");
                    sb.append("\"pagos_metodos\":[");
                    List<EstadisticasDashboard.ItemEstadistica> pagos = stats.getPagosPorMetodoHoy();
                    for (int i = 0; i < pagos.size(); i++) {
                        EstadisticasDashboard.ItemEstadistica p = pagos.get(i);
                        if (i > 0) sb.append(",");
                        sb.append("{\"metodo\":\"").append(escaparJson(p.getNombre())).append("\"")
                          .append(",\"cantidad\":").append(p.getCantidad())
                          .append(",\"total_usd\":").append(p.getTotalDolares())
                          .append(",\"total_bs\":").append(p.getTotalBs()).append("}");
                    }
                    sb.append("]},");

                    sb.append("\"operaciones\":{");
                    sb.append("\"mesas_ocupadas\":").append(stats.getMesasOcupadasActuales()).append(",");
                    sb.append("\"platos_agotados\":").append(platosAgotados).append(",");
                    sb.append("\"platos_stock_bajo\":").append(platosStockBajo).append(",");
                    sb.append("\"anulados_hoy\":").append(anuladosHoy).append(",");
                    sb.append("\"top_platos\":[");
                    List<EstadisticasDashboard.ItemEstadistica> platos = stats.getTopPlatos();
                    for (int i = 0; i < Math.min(5, platos.size()); i++) {
                        EstadisticasDashboard.ItemEstadistica pl = platos.get(i);
                        if (i > 0) sb.append(",");
                        sb.append("{\"nombre\":\"").append(escaparJson(pl.getNombre())).append("\"")
                          .append(",\"cantidad\":").append(pl.getCantidad())
                          .append(",\"total_usd\":").append(pl.getTotalDolares()).append("}");
                    }
                    sb.append("]},");

                    sb.append("\"salud\":{");
                    sb.append("\"impresora_cocina\":\"").append(cb.getEstado().name()).append("\",");
                    sb.append("\"impresora_cocina_fallos\":").append(cb.getFallosConsecutivos()).append(",");
                    sb.append("\"tunel_ssh\":\"").append(ServicioTunelSsh.getEstado().name()).append("\",");
                    sb.append("\"tunel_ssh_mensaje\":\"").append(escaparJson(ServicioTunelSsh.getUltimoMensaje())).append("\"");
                    sb.append("},");
                    sb.append("\"timestamp\":\"").append(java.time.LocalDateTime.now().toString()).append("\"");
                    sb.append("}");

                    enviarJson(exchange, 200, sb.toString());

                } finally {
                    DB_THROTTLE.release();
                }
            } catch (Exception ex) {
                enviarError(exchange, 500, "Error recopilando telemetría: " + ex.getMessage());
            }
        }
    }

    private static class DashboardGerencialHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            agregarCabecerasCors(exchange);
            String html = generarDashboardGerencialHtml();
            exchange.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8");
            byte[] bytes = html.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        }
    }

    private static String generarDashboardGerencialHtml() {
        return """
            <!DOCTYPE html>
            <html lang="es">
            <head>
              <meta charset="UTF-8">
              <meta name="viewport" content="width=device-width, initial-scale=1.0">
              <meta name="theme-color" content="#0b1120">
              <title>Gerencia Móvil — Restaurante 2026</title>
              <style>
                :root {
                  --bg: #0b1120;
                  --card: #1e293b;
                  --border: #334155;
                  --text: #f8fafc;
                  --muted: #94a3b8;
                  --emerald: #10b981;
                  --sky: #38bdf8;
                  --amber: #f59e0b;
                  --rose: #f43f5e;
                }
                * { box-sizing: border-box; margin: 0; padding: 0; font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, Helvetica, Arial, sans-serif; }
                body { background: var(--bg); color: var(--text); padding: 16px; padding-bottom: 40px; }
                .header { display: flex; justify-content: space-between; align-items: center; padding-bottom: 16px; border-bottom: 1px solid var(--border); margin-bottom: 20px; }
                .brand { display: flex; align-items: center; gap: 8px; font-weight: 800; font-size: 1.2rem; color: var(--sky); }
                .live-badge { display: flex; align-items: center; gap: 6px; background: rgba(16, 185, 129, 0.15); border: 1px solid var(--emerald); color: var(--emerald); padding: 4px 10px; border-radius: 9999px; font-size: 0.75rem; font-weight: 700; text-transform: uppercase; letter-spacing: 0.05em; }
                .pulse-dot { width: 8px; height: 8px; background: var(--emerald); border-radius: 50%; animation: pulse 1.5s infinite; }
                @keyframes pulse { 0% { opacity: 1; transform: scale(1); } 50% { opacity: 0.3; transform: scale(1.3); } 100% { opacity: 1; transform: scale(1); } }
                
                .grid-kpis { display: grid; grid-template-columns: repeat(auto-fit, minmax(150px, 1fr)); gap: 12px; margin-bottom: 24px; }
                .card-kpi { background: var(--card); border: 1px solid var(--border); border-radius: 12px; padding: 14px; display: flex; flex-direction: column; }
                .kpi-title { font-size: 0.75rem; text-transform: uppercase; letter-spacing: 0.05em; color: var(--muted); font-weight: 600; margin-bottom: 6px; }
                .kpi-val { font-size: 1.35rem; font-weight: 800; font-variant-numeric: tabular-nums; }
                .kpi-sub { font-size: 0.75rem; font-weight: 700; margin-top: 4px; color: var(--muted); font-variant-numeric: tabular-nums; }
                .val-emerald { color: var(--emerald); }
                .val-sky { color: var(--sky); }
                .semaforo-box { display: flex; flex-wrap: wrap; gap: 8px; align-items: center; padding: 10px 14px; border-radius: 12px; margin-bottom: 16px; border: 1px solid var(--border); background: var(--card); font-size: 0.84rem; font-weight: 700; }
                .semaforo-box.ok { border-color: rgba(16, 185, 129, 0.45); background: rgba(16, 185, 129, 0.1); color: #34d399; }
                .semaforo-box.alerta { border-color: rgba(245, 158, 11, 0.55); background: rgba(245, 158, 11, 0.12); color: #fde68a; }
                .alerta-pill { padding: 4px 10px; border-radius: 999px; font-size: 0.76rem; font-weight: 800; }
                .alerta-pill.err { background: rgba(244, 63, 94, 0.22); color: #fecdd3; border: 1px solid rgba(244, 63, 94, 0.55); }
                .alerta-pill.warn { background: rgba(245, 158, 11, 0.22); color: #fef3c7; border: 1px solid rgba(245, 158, 11, 0.55); }
                .metodo-bar-track { width: 100%; height: 7px; background: rgba(15, 23, 42, 0.8); border-radius: 999px; overflow: hidden; margin-top: 6px; }
                .metodo-bar-fill { height: 100%; border-radius: 999px; background: linear-gradient(90deg, #0ea5e9, #10b981); transition: width 0.25s ease; }
                
                .section-card { background: var(--card); border: 1px solid var(--border); border-radius: 14px; padding: 16px; margin-bottom: 20px; }
                .section-header { font-size: 0.95rem; font-weight: 700; margin-bottom: 14px; display: flex; justify-content: space-between; align-items: center; }
                
                .row-item { display: flex; justify-content: space-between; align-items: center; padding: 10px 0; border-bottom: 1px solid rgba(51, 65, 85, 0.5); font-size: 0.9rem; }
                .row-item:last-child { border-bottom: none; }
                
                .badge-status { padding: 4px 8px; border-radius: 6px; font-size: 0.75rem; font-weight: 700; }
                .status-ok { background: rgba(16, 185, 129, 0.2); color: var(--emerald); }
                .status-warn { background: rgba(245, 158, 11, 0.2); color: var(--amber); }
                .status-err { background: rgba(244, 63, 94, 0.2); color: var(--rose); }

                .btn-refresh { background: var(--card); border: 1px solid var(--border); color: white; padding: 8px 14px; border-radius: 8px; font-size: 0.85rem; font-weight: 600; cursor: pointer; display: flex; align-items: center; gap: 6px; }
                .btn-refresh:active { background: #334155; }
              </style>
            </head>
            <body>
              <div class="header">
                <div>
                  <div class="brand">📊 <span>Gerencia Móvil</span></div>
                  <div style="font-size:0.75rem; color:var(--muted); margin-top:2px;" id="txtEmpresa">Cargando datos...</div>
                </div>
                <div style="display:flex; gap:8px; align-items:center;">
                  <div class="live-badge"><div class="pulse-dot"></div> En Vivo</div>
                  <button class="btn-refresh" onclick="cargarTelemetria()">🔄</button>
                </div>
              </div>

              <div id="semaforoOperativo" class="semaforo-box ok">Consultando estado operativo...</div>

              <!-- KPIs Principales -->
              <div class="grid-kpis">
                <div class="card-kpi">
                  <div class="kpi-title">Ventas Hoy (USD)</div>
                  <div class="kpi-val val-emerald" id="txtVentasUsd">$0.00</div>
                  <div class="kpi-sub" id="txtDeltaAyer">-- vs. ayer</div>
                </div>
                <div class="card-kpi">
                  <div class="kpi-title">Ventas Hoy (VES)</div>
                  <div class="kpi-val val-sky" id="txtVentasBs">Bs. 0.00</div>
                </div>
                <div class="card-kpi">
                  <div class="kpi-title">Facturas Hoy</div>
                  <div class="kpi-val" id="txtPedidosHoy">0</div>
                  <div class="kpi-sub" id="txtTicketPromedio">Ticket prom.: $0.00</div>
                </div>
                <div class="card-kpi">
                  <div class="kpi-title">Mesas Ocupadas</div>
                  <div class="kpi-val" id="txtMesasOcupadas">0</div>
                </div>
              </div>

              <!-- Salud y Estado del Sistema -->
              <div class="section-card">
                <div class="section-header">
                  <span>Monitor de Infraestructura</span>
                  <span style="font-size:0.75rem; color:var(--muted);" id="txtActualizado">--:--:--</span>
                </div>
                <div class="row-item">
                  <span>Impresora de Cocina (TCP 9100)</span>
                  <span id="badgeImpresora" class="badge-status status-ok">CONSULTANDO</span>
                </div>
                <div class="row-item">
                  <span>Túnel Seguro Zero-Trust</span>
                  <span id="badgeTunel" class="badge-status status-ok">ACTIVO</span>
                </div>
                <div class="row-item">
                  <span>Licencia Comercial</span>
                  <span id="badgeLicencia" class="badge-status status-ok">ACTIVA</span>
                </div>
              </div>

              <!-- Desglose por Método de Pago -->
              <div class="section-card">
                <div class="section-header">Cobros del Día por Método</div>
                <div id="listaPagos">
                  <div style="color:var(--muted); font-size:0.85rem; text-align:center; padding:12px;">Consultando pagos...</div>
                </div>
              </div>

              <!-- Top 5 Platos -->
              <div class="section-card">
                <div class="section-header">Top Platos Más Vendidos Hoy</div>
                <div id="listaPlatos">
                  <div style="color:var(--muted); font-size:0.85rem; text-align:center; padding:12px;">Consultando platos...</div>
                </div>
              </div>

              <script>
                async function cargarTelemetria() {
                  const token = localStorage.getItem('tunel_admin_token') || '';
                  try {
                    const headers = {};
                    if (token) headers['X-Admin-Token'] = token;

                    const res = await fetch('/api/v1/telemetria/resumen', { headers });
                    if (res.status === 401) {
                      const nuevoToken = prompt('Ingrese el Token de Acceso Gerencial:');
                      if (nuevoToken) {
                        localStorage.setItem('tunel_admin_token', nuevoToken.trim());
                        cargarTelemetria();
                      }
                      return;
                    }
                    const data = await res.json();
                    if (!data.ok) return;

                    // Actualizar UI
                    const ventasHoyUsd = Number(data.ventas.ventas_usd || 0);
                    const ventasAyerUsd = Number(data.ventas.ventas_ayer_usd || 0);
                    const ticketPromUsd = Number(data.ventas.ticket_promedio_usd || 0);

                    document.getElementById('txtEmpresa').textContent = (data.empresa || 'Restaurante') + ' — ' + (data.rif || '');
                    document.getElementById('txtVentasUsd').textContent = '$' + ventasHoyUsd.toFixed(2);
                    document.getElementById('txtVentasBs').textContent = 'Bs. ' + Number(data.ventas.ventas_bs).toFixed(2);
                    document.getElementById('txtPedidosHoy').textContent = data.ventas.pedidos_hoy + ' órdenes';
                    document.getElementById('txtMesasOcupadas').textContent = data.operaciones.mesas_ocupadas + ' activas';

                    const elDelta = document.getElementById('txtDeltaAyer');
                    if (elDelta) {
                      if (ventasAyerUsd > 0) {
                        const pct = ((ventasHoyUsd - ventasAyerUsd) / ventasAyerUsd) * 100;
                        const signo = pct >= 0 ? '▲ +' : '▼ ';
                        elDelta.style.color = pct >= 0 ? '#34d399' : '#fbbf24';
                        elDelta.textContent = `${signo}${pct.toFixed(1)}% vs. ayer ($${ventasAyerUsd.toFixed(2)})`;
                      } else {
                        elDelta.style.color = 'var(--muted)';
                        elDelta.textContent = 'Ayer: $0.00';
                      }
                    }
                    const elTicket = document.getElementById('txtTicketPromedio');
                    if (elTicket) {
                      elTicket.textContent = 'Ticket prom.: $' + ticketPromUsd.toFixed(2);
                    }

                    const sem = document.getElementById('semaforoOperativo');
                    if (sem) {
                      const alertas = [];
                      const agotados = Number(data.operaciones.platos_agotados || 0);
                      const stockBajo = Number(data.operaciones.platos_stock_bajo || 0);
                      const anulados = Number(data.operaciones.anulados_hoy || 0);
                      if (agotados > 0) alertas.push(`<span class="alerta-pill err">⛔ ${agotados} plato(s) agotado(s)</span>`);
                      if (stockBajo > 0) alertas.push(`<span class="alerta-pill warn">📦 ${stockBajo} con stock bajo</span>`);
                      if (anulados > 0) alertas.push(`<span class="alerta-pill ${anulados >= 3 ? 'err' : 'warn'}">🧾 ${anulados} anulado(s) hoy</span>`);
                      if (data.salud && data.salud.impresora_cocina && data.salud.impresora_cocina !== 'CLOSED') {
                        alertas.push(`<span class="alerta-pill err">🖨 Impresora cocina: ${data.salud.impresora_cocina}</span>`);
                      }
                      if (alertas.length === 0) {
                        sem.className = 'semaforo-box ok';
                        sem.innerHTML = '✓ Operación estable · Sin alertas de stock, anulaciones ni impresión';
                      } else {
                        sem.className = 'semaforo-box alerta';
                        sem.innerHTML = '<span>Alertas:</span> ' + alertas.join(' ');
                      }
                    }

                    const hora = new Date().toLocaleTimeString();
                    document.getElementById('txtActualizado').textContent = 'Act: ' + hora;

                    // Impresora
                    const bImp = document.getElementById('badgeImpresora');
                    if (data.salud.impresora_cocina === 'CLOSED') {
                      bImp.className = 'badge-status status-ok';
                      bImp.textContent = 'LISTA / EN LÍNEA';
                    } else if (data.salud.impresora_cocina === 'HALF_OPEN') {
                      bImp.className = 'badge-status status-warn';
                      bImp.textContent = 'PROBANDO ENLACE';
                    } else {
                      bImp.className = 'badge-status status-err';
                      bImp.textContent = 'OFFLINE (' + data.salud.impresora_cocina_fallos + ' fallos)';
                    }

                    // Túnel
                    const bTunel = document.getElementById('badgeTunel');
                    bTunel.textContent = data.salud.tunel_ssh;
                    bTunel.className = 'badge-status ' + (data.salud.tunel_ssh === 'ACTIVO' ? 'status-ok' : 'status-warn');

                    // Licencia
                    const bLic = document.getElementById('badgeLicencia');
                    bLic.textContent = data.licencia_activa ? 'VERIFICADA' : 'DEMO';

                    // Desglose de pagos
                    const divPagos = document.getElementById('listaPagos');
                    if (data.ventas.pagos_metodos.length === 0) {
                      divPagos.innerHTML = '<div style="color:var(--muted); font-size:0.85rem; text-align:center; padding:8px;">Sin cobros registrados aún hoy.</div>';
                    } else {
                      const totalPagosUsd = data.ventas.pagos_metodos.reduce((s, p) => s + Number(p.total_usd || 0), 0);
                      divPagos.innerHTML = data.ventas.pagos_metodos.map(p => {
                        const montoUsd = Number(p.total_usd || 0);
                        const pct = totalPagosUsd > 0 ? (montoUsd / totalPagosUsd) * 100 : 0;
                        return `
                        <div class="row-item" style="display:block;">
                          <div style="display:flex; justify-content:space-between; align-items:center;">
                            <div>
                              <div style="font-weight:600;">${p.metodo} <span style="font-size:0.74rem; color:var(--muted);">(${pct.toFixed(1)}%)</span></div>
                              <div style="font-size:0.75rem; color:var(--muted);">${p.cantidad} transacciones</div>
                            </div>
                            <div style="text-align:right; font-variant-numeric:tabular-nums;">
                              <div style="font-weight:700; color:var(--emerald);">$${montoUsd.toFixed(2)}</div>
                              <div style="font-size:0.75rem; color:var(--sky);">Bs. ${Number(p.total_bs).toFixed(2)}</div>
                            </div>
                          </div>
                          <div class="metodo-bar-track"><div class="metodo-bar-fill" style="width:${pct.toFixed(1)}%;"></div></div>
                        </div>
                      `;
                      }).join('');
                    }

                    // Top Platos
                    const divPlatos = document.getElementById('listaPlatos');
                    if (data.operaciones.top_platos.length === 0) {
                      divPlatos.innerHTML = '<div style="color:var(--muted); font-size:0.85rem; text-align:center; padding:8px;">Sin platos facturados aún hoy.</div>';
                    } else {
                      divPlatos.innerHTML = data.operaciones.top_platos.map((pl, idx) => `
                        <div class="row-item">
                          <div>
                            <span style="font-weight:700; color:var(--sky); margin-right:6px;">#${idx+1}</span>
                            <span>${pl.nombre}</span>
                          </div>
                          <div style="font-weight:700;">${pl.cantidad} un.</div>
                        </div>
                      `).join('');
                    }

                  } catch (e) {
                    console.error('Error cargando telemetría', e);
                  }
                }

                window.onload = () => {
                  cargarTelemetria();
                  setInterval(cargarTelemetria, 20000); // Polling cada 20 segundos
                };
              </script>
            </body>
            </html>
            """;
    }

    private static String obtenerNombreSala(ProveedorConexionJdbc proveedor, int idSala) {
        try (Connection con = proveedor.getConnection();
             PreparedStatement ps = con.prepareStatement("SELECT nombre FROM salas WHERE id = ?")) {
            ps.setInt(1, idSala);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return rs.getString("nombre");
            }
        } catch (Exception ignored) {
        }
        return "Sala " + idSala;
    }

    // --------------------------------------------------------------------------
    // KDS — Pantalla Digital de Cocina en Tablet (Kitchen Display System)
    // --------------------------------------------------------------------------

    private static class ItemKds {
        final int id;
        final String nombre;
        final int cantidad;
        final String comentario;
        final String variantes;
        final int idPlato;

        ItemKds(int id, String nombre, int cantidad, String comentario, String variantes, int idPlato) {
            this.id = id;
            this.nombre = nombre;
            this.cantidad = cantidad;
            this.comentario = comentario;
            this.variantes = variantes != null ? variantes : "";
            this.idPlato = idPlato;
        }
    }

    private static class CocinaComandasHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                enviarCorsOk(exchange);
                return;
            }
            if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
                enviarError(exchange, 405, "Método no permitido. Use GET.");
                return;
            }

            // Autenticación de Acceso a Cocina KDS (NIST SP 800-207 / OWASP A01)
            if (!autenticarAccesoCocina(exchange)) {
                enviarError(exchange, 401, "Acceso no autorizado a Comandas de Cocina. Token o PIN inválido o ausente.");
                return;
            }

            ConfiguracionServicio configServicio = new ConfiguracionServicio();
            boolean habilitada = configServicio.getBoolean(ConfigClaves.PANTALLA_COCINA_HABILITADA, true);
            if (!habilitada) {
                enviarJson(exchange, 200, "{\"ok\":true,\"habilitada\":false,\"total_activas\":0,\"comandas\":[]}");
                return;
            }

            try {
                if (!DB_THROTTLE.tryAcquire(5, TimeUnit.SECONDS)) {
                    enviarError(exchange, 503, "Servidor ocupado.");
                    return;
                }
                try {
                    ProveedorConexionJdbc proveedor = new ProveedorConexionJdbc();
                    String sqlPedidos = """
                        SELECT p.id, p.num_mesa, p.tipo_pedido, p.fecha, p.usuario, p.mesonero_nombre,
                               s.nombre AS sala_nombre,
                               TIMESTAMPDIFF(MINUTE, p.fecha, NOW()) AS minutos_transcurridos
                        FROM pedidos p
                        LEFT JOIN salas s ON p.id_sala = s.id
                        WHERE p.estado = 'PENDIENTE' AND p.cerrada_en IS NULL
                        ORDER BY p.id ASC
                    """;

                    String sqlItems = """
                        SELECT d.id, d.nombre, d.cantidad, d.comentario, COALESCE(d.variantes, '') AS variantes, d.id_plato
                        FROM detalle_pedidos d
                        WHERE d.id_pedido = ? AND d.enviar_cocina = 1
                        ORDER BY d.id ASC
                    """;

                    StringBuilder sb = new StringBuilder("{");
                    sb.append("\"ok\":true,");
                    sb.append("\"habilitada\":true,");
                    sb.append("\"timestamp\":").append(System.currentTimeMillis()).append(",");
                    sb.append("\"comandas\":[");

                    int totalActivas = 0;
                    try (Connection con = proveedor.getConnection();
                         PreparedStatement psPed = con.prepareStatement(sqlPedidos);
                         PreparedStatement psIt = con.prepareStatement(sqlItems);
                         ResultSet rsPed = psPed.executeQuery()) {

                        boolean firstPed = true;
                        while (rsPed.next()) {
                            int idPedido = rsPed.getInt("id");
                            int numMesa = rsPed.getInt("num_mesa");
                            String tipoPedido = rsPed.getString("tipo_pedido");
                            String usuario = rsPed.getString("usuario");
                            String mesonero = rsPed.getString("mesonero_nombre");
                            String sala = rsPed.getString("sala_nombre");
                            long minutos = rsPed.getLong("minutos_transcurridos");
                            if (minutos < 0) minutos = 0;

                            psIt.setInt(1, idPedido);
                            List<ItemKds> items = new ArrayList<>();
                            try (ResultSet rsIt = psIt.executeQuery()) {
                                while (rsIt.next()) {
                                    items.add(new ItemKds(
                                            rsIt.getInt("id"),
                                            rsIt.getString("nombre"),
                                            rsIt.getInt("cantidad"),
                                            rsIt.getString("comentario"),
                                            rsIt.getString("variantes"),
                                            rsIt.getInt("id_plato")
                                    ));
                                }
                            }

                            if (items.isEmpty()) continue;

                            int cantActual = items.size();
                            Integer cantPrevia = KDS_CONTEO_ITEMS.get(idPedido);
                            if (cantPrevia != null && cantActual > cantPrevia) {
                                KDS_PEDIDOS_DESPACHADOS.remove(idPedido);
                            }
                            KDS_CONTEO_ITEMS.put(idPedido, cantActual);

                            boolean despachada = KDS_PEDIDOS_DESPACHADOS.contains(idPedido);
                            if (!despachada) {
                                totalActivas++;
                            }

                            String urgencia = minutos < 10 ? "NORMAL" : (minutos < 20 ? "ADVERTENCIA" : "URGENTE");

                            if (!firstPed) sb.append(",");
                            firstPed = false;

                            sb.append("{");
                            sb.append("\"id_pedido\":").append(idPedido).append(",");
                            sb.append("\"num_mesa\":").append(numMesa).append(",");
                            sb.append("\"tipo_pedido\":\"").append(escaparJson(tipoPedido != null ? tipoPedido : "MESA")).append("\",");
                            sb.append("\"sala\":\"").append(escaparJson(sala != null ? sala : "Principal")).append("\",");
                            sb.append("\"mesonero\":\"").append(escaparJson(mesonero != null && !mesonero.isBlank() ? mesonero : (usuario != null ? usuario : "Caja"))).append("\",");
                            sb.append("\"minutos\":").append(minutos).append(",");
                            sb.append("\"urgencia\":\"").append(urgencia).append("\",");
                            sb.append("\"despachada\":").append(despachada).append(",");
                            sb.append("\"items\":[");

                            for (int i = 0; i < items.size(); i++) {
                                ItemKds it = items.get(i);
                                if (i > 0) sb.append(",");
                                sb.append("{");
                                sb.append("\"id\":").append(it.id).append(",");
                                sb.append("\"nombre\":\"").append(escaparJson(it.nombre)).append("\",");
                                sb.append("\"cantidad\":").append(it.cantidad).append(",");
                                sb.append("\"comentario\":\"").append(escaparJson(it.comentario != null ? it.comentario : "")).append("\",");
                                sb.append("\"variantes\":\"").append(escaparJson(it.variantes != null ? it.variantes : "")).append("\",");
                                sb.append("\"listo\":").append(KDS_ITEMS_LISTOS.contains(it.id));
                                sb.append("}");
                            }
                            sb.append("]}");
                        }
                    } catch (Exception exDb) {
                        LOGGER.log(Level.WARNING, "Error consultando comandas de cocina: " + exDb.getMessage());
                    }

                    sb.append("],");
                    sb.append("\"total_activas\":").append(totalActivas);
                    sb.append("}");

                    enviarJson(exchange, 200, sb.toString());
                } finally {
                    DB_THROTTLE.release();
                }
            } catch (Exception ex) {
                LOGGER.log(Level.WARNING, "Error procesando petición de comandas cocina: " + ex.getMessage(), ex);
                enviarError(exchange, 500, "Error interno consultando comandas: " + ex.getMessage());
            }
        }
    }

    private static class CocinaDespacharHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                enviarCorsOk(exchange);
                return;
            }
            if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                enviarError(exchange, 405, "Método no permitido. Use POST.");
                return;
            }

            // Autenticación de Acceso a Cocina KDS (NIST SP 800-207 / OWASP A01)
            if (!autenticarAccesoCocina(exchange)) {
                enviarError(exchange, 401, "Acceso no autorizado a Despacho de Cocina. Token o PIN inválido o ausente.");
                return;
            }

            ConfiguracionServicio configServicio = new ConfiguracionServicio();
            boolean habilitada = configServicio.getBoolean(ConfigClaves.PANTALLA_COCINA_HABILITADA, true);
            if (!habilitada) {
                enviarError(exchange, 403, "Pantalla de cocina deshabilitada.");
                return;
            }

            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            if (body.isBlank()) {
                enviarError(exchange, 400, "Payload vacío.");
                return;
            }

            try {
                String accion = extraerString(body, "accion").toUpperCase();
                int idPedido = extraerInt(body, "id_pedido");
                int idDetalle = extraerInt(body, "id_detalle");

                if (accion.isBlank()) {
                    if (idDetalle > 0 && idPedido <= 0) {
                        accion = "ITEM";
                    } else {
                        accion = "COMANDA";
                    }
                }

                if ("ITEM".equals(accion)) {
                    if (idDetalle > 0) {
                        if (KDS_ITEMS_LISTOS.contains(idDetalle)) {
                            KDS_ITEMS_LISTOS.remove(idDetalle);
                        } else {
                            KDS_ITEMS_LISTOS.add(idDetalle);
                        }
                    }
                } else if ("REABRIR".equals(accion)) {
                    if (idPedido > 0) {
                        KDS_PEDIDOS_DESPACHADOS.remove(idPedido);
                    }
                } else { // COMANDA
                    if (idPedido > 0) {
                        KDS_PEDIDOS_DESPACHADOS.add(idPedido);
                    }
                }

                StringBuilder sb = new StringBuilder("{");
                sb.append("\"ok\":true,");
                sb.append("\"accion\":\"").append(escaparJson(accion)).append("\",");
                sb.append("\"id_pedido\":").append(idPedido).append(",");
                sb.append("\"id_detalle\":").append(idDetalle);
                sb.append("}");

                enviarJson(exchange, 200, sb.toString());
            } catch (Exception ex) {
                LOGGER.log(Level.WARNING, "Error despachando comanda en KDS: " + ex.getMessage(), ex);
                enviarError(exchange, 500, "Error procesando despacho: " + ex.getMessage());
            }
        }
    }

    private static class CocinaKdsHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            agregarCabecerasCors(exchange);
            String html = generarCocinaKdsHtml();
            exchange.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8");
            byte[] bytes = html.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        }
    }

    static String generarCocinaKdsHtml() {
        return """
            <!DOCTYPE html>
            <html lang="es">
            <head>
              <meta charset="UTF-8">
              <meta name="viewport" content="width=device-width, initial-scale=1.0">
              <meta name="theme-color" content="#090d16">
              <title>Pantalla de Cocina — KDS Restaurante 2026</title>
              <style>
                :root {
                  --bg: #090d16;
                  --card-bg: #131b2e;
                  --card-border: #24324f;
                  --text: #f8fafc;
                  --muted: #94a3b8;
                  --emerald: #10b981;
                  --amber: #f59e0b;
                  --rose: #f43f5e;
                  --sky: #0ea5e9;
                }
                html { font-size: calc(100% * var(--escala-texto, 1.5)); }
                .escala-texto { display: inline-flex; align-items: center; gap: 4px; flex-shrink: 0; }
                .btn-escala { min-width: 42px; min-height: 42px; padding: 4px 10px; border-radius: 8px; background: #1e293b; border: 1px solid #475569; color: #f8fafc; font-weight: 800; font-size: 0.82rem; cursor: pointer; display: inline-flex; align-items: center; justify-content: center; }
                .btn-escala:active { background: #0369a1; }
                .btn-escala:disabled { opacity: 0.4; cursor: not-allowed; }
                .escala-label { min-width: 3.2em; text-align: center; font-size: 0.78rem; font-weight: 800; color: #e2e8f0; font-variant-numeric: tabular-nums; }
                * { box-sizing: border-box; margin: 0; padding: 0; font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, Helvetica, Arial, sans-serif; -webkit-tap-highlight-color: transparent; }
                body { background: var(--bg); color: var(--text); padding: 12px; height: 100vh; display: flex; flex-direction: column; overflow: hidden; }
                
                .topbar { display: flex; justify-content: space-between; align-items: center; background: #0f172a; border: 1px solid var(--card-border); border-radius: 12px; padding: 10px 16px; margin-bottom: 12px; gap: 12px; flex-shrink: 0; }
                .brand { display: flex; align-items: center; gap: 10px; font-weight: 800; font-size: 1.25rem; color: #fff; }
                .pulse-dot { width: 10px; height: 10px; background: var(--emerald); border-radius: 50%; box-shadow: 0 0 10px var(--emerald); animation: pulse 1.5s infinite; }
                @keyframes pulse { 0% { opacity: 1; transform: scale(1); } 50% { opacity: 0.4; transform: scale(1.2); } 100% { opacity: 1; transform: scale(1); } }
                
                .tabs-nav { display: flex; gap: 8px; }
                .tab-btn { background: #1e293b; border: 1px solid var(--card-border); color: var(--muted); padding: 8px 16px; border-radius: 8px; font-weight: 700; font-size: 0.9rem; cursor: pointer; transition: all 0.2s; }
                .tab-btn.active { background: var(--sky); color: #fff; border-color: var(--sky); box-shadow: 0 0 12px rgba(14, 165, 233, 0.4); }
                
                .actions-nav { display: flex; align-items: center; gap: 10px; }
                .clock-display { font-family: monospace; font-size: 1.15rem; font-weight: 800; color: #38bdf8; background: #020617; padding: 6px 12px; border-radius: 8px; border: 1px solid #1e293b; }
                .btn-tool { background: #1e293b; border: 1px solid var(--card-border); color: #fff; padding: 8px 12px; border-radius: 8px; font-size: 0.85rem; font-weight: 600; cursor: pointer; display: flex; align-items: center; gap: 6px; }
                .btn-tool:hover { background: #334155; }
                
                .kds-container { flex: 1; overflow-y: auto; overflow-x: hidden; padding-right: 4px; }
                .kds-grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(280px, 1fr)); gap: 14px; align-items: start; }
                
                .kds-card { background: var(--card-bg); border: 2px solid var(--card-border); border-radius: 14px; display: flex; flex-direction: column; overflow: hidden; box-shadow: 0 8px 20px rgba(0,0,0,0.4); transition: transform 0.15s, opacity 0.2s; }
                .kds-card.urgente { border-color: var(--rose); box-shadow: 0 0 14px rgba(244, 63, 94, 0.35); }
                .kds-card.advertencia { border-color: var(--amber); }
                .kds-card.normal { border-color: var(--emerald); }
                
                .card-header { padding: 10px 14px; background: rgba(255,255,255,0.03); border-bottom: 1px solid var(--card-border); display: flex; justify-content: space-between; align-items: center; }
                .kds-card.normal .card-header { background: rgba(16, 185, 129, 0.12); }
                .kds-card.advertencia .card-header { background: rgba(245, 158, 11, 0.16); }
                .kds-card.urgente .card-header { background: rgba(244, 63, 94, 0.22); }
                .mesa-badge { font-size: 1.25rem; font-weight: 900; color: #fff; letter-spacing: 0.02em; }
                .meta-info { font-size: 0.8rem; color: var(--muted); margin-top: 2px; }
                
                .timer-badge { font-weight: 800; font-size: 0.88rem; padding: 4px 10px; border-radius: 9999px; display: flex; align-items: center; gap: 4px; font-variant-numeric: tabular-nums; white-space: nowrap; }
                .timer-normal { background: rgba(16, 185, 129, 0.15); color: var(--emerald); border: 1px solid var(--emerald); }
                .timer-advertencia { background: rgba(245, 158, 11, 0.15); color: var(--amber); border: 1px solid var(--amber); }
                .timer-urgente { background: rgba(244, 63, 94, 0.15); color: var(--rose); border: 1px solid var(--rose); animation: pulse 1.2s infinite; }
                
                .card-body { padding: 12px 14px; display: flex; flex-direction: column; gap: 8px; flex: 1; max-height: 380px; overflow-y: auto; }
                .item-row { display: flex; align-items: flex-start; gap: 10px; padding: 8px 10px; background: rgba(255,255,255,0.02); border: 1px solid rgba(255,255,255,0.04); border-radius: 8px; cursor: pointer; transition: all 0.15s; min-height: 44px; }
                .item-row:hover { background: rgba(255,255,255,0.05); }
                .item-row.item-listo { opacity: 0.35; text-decoration: line-through; background: rgba(0,0,0,0.2); }
                .item-qty { font-weight: 900; font-size: 1.05rem; background: #020617; border: 1px solid var(--card-border); color: #38bdf8; padding: 2px 8px; border-radius: 6px; min-width: 32px; text-align: center; font-variant-numeric: tabular-nums; }
                .item-content { flex: 1; }
                .item-title { font-weight: 700; font-size: 0.98rem; color: #f8fafc; }
                .item-variantes { margin-top: 5px; padding: 4px 8px; border-radius: 6px; background: rgba(14, 165, 233, 0.2); border-left: 3px solid #38bdf8; color: #e0f2fe; font-size: 0.88rem; font-weight: 800; }
                .item-nota { margin-top: 5px; padding: 4px 8px; border-radius: 6px; background: rgba(245, 158, 11, 0.22); border-left: 3px solid #fbbf24; color: #fef3c7; font-size: 0.88rem; font-weight: 800; text-transform: uppercase; }
                .check-icon { font-size: 1.1rem; color: var(--emerald); opacity: 0; }
                .item-row.item-listo .check-icon { opacity: 1; }
                
                .card-footer { padding: 10px 14px; background: rgba(255,255,255,0.02); border-top: 1px solid var(--card-border); }
                .btn-despachar { width: 100%; padding: 12px; background: #059669; border: none; border-radius: 8px; color: #fff; font-weight: 800; font-size: 0.95rem; cursor: pointer; transition: all 0.2s; display: flex; justify-content: center; align-items: center; gap: 6px; }
                .btn-despachar:hover { background: #10b981; box-shadow: 0 0 12px rgba(16,185,129,0.4); }
                .btn-reabrir { width: 100%; padding: 12px; background: #d97706; border: none; border-radius: 8px; color: #fff; font-weight: 800; font-size: 0.95rem; cursor: pointer; transition: all 0.2s; }
                .btn-reabrir:hover { background: #f59e0b; }
                
                .state-box { display: flex; flex-direction: column; align-items: center; justify-content: center; height: 60vh; text-align: center; padding: 20px; }
                .state-icon { font-size: 4rem; margin-bottom: 16px; }
                .state-title { font-size: 1.5rem; font-weight: 800; margin-bottom: 8px; color: #f8fafc; }
                .state-desc { color: var(--muted); max-width: 450px; font-size: 0.95rem; line-height: 1.4; }
              </style>
            </head>
            <body>
              <div class="topbar">
                <div class="brand">
                  <div class="pulse-dot"></div>
                  <span>KDS COCINA</span>
                </div>
                
                <div class="tabs-nav">
                  <button id="tab-pendientes" class="tab-btn active" onclick="cambiarTab('pendientes')">
                    Pendientes (<span id="count-pendientes">0</span>)
                  </button>
                  <button id="tab-despachadas" class="tab-btn" onclick="cambiarTab('despachadas')">
                    Despachadas (<span id="count-despachadas">0</span>)
                  </button>
                </div>
                
                <div class="actions-nav">
                  <div class="escala-texto" role="group" aria-label="Tamaño de letra">
                    <button type="button" id="btnEscalaTextoMenos" class="btn-escala" onclick="cambiarEscalaTexto(-1)" aria-label="Disminuir tamaño de letra" title="Letra más pequeña">A−</button>
                    <span id="lblEscalaTexto" class="escala-label" aria-live="polite">150%</span>
                    <button type="button" id="btnEscalaTextoMas" class="btn-escala" onclick="cambiarEscalaTexto(1)" aria-label="Aumentar tamaño de letra" title="Letra más grande">A+</button>
                  </div>
                  <button id="btn-sonido" class="btn-tool" onclick="toggleSonido()">🔕 Activar Sonido</button>
                  <button class="btn-tool" onclick="toggleFullscreen()">⛶ Pantalla</button>
                  <div id="reloj" class="clock-display">--:--:--</div>
                </div>
              </div>

              <div class="kds-container">
                <div id="kds-grid" class="kds-grid">
                  <div class="state-box">
                    <div class="state-icon">⏳</div>
                    <div class="state-title">Cargando comandas...</div>
                  </div>
                </div>
              </div>

              <script>
                let audioCtx = null;
                let sonidoHabilitado = false;
                let pedidosConocidos = new Set();
                let primerCarga = true;
                let tabActual = 'pendientes';
                let comandasActuales = [];
                const ESCALA_TEXTO_KEY = 'restaurante_escala_texto';
                const ESCALA_TEXTO_NIVELES = [1, 1.25, 1.5];
                function indiceEscalaTextoActual() {
                  let crudo = 1.5;
                  try { crudo = parseFloat(localStorage.getItem(ESCALA_TEXTO_KEY) || '1.5'); } catch (e) {}
                  if (!isFinite(crudo) || crudo <= 0) crudo = 1.5;
                  let mejor = 0;
                  let menorDistancia = Infinity;
                  ESCALA_TEXTO_NIVELES.forEach((nivel, indice) => {
                    const distancia = Math.abs(nivel - crudo);
                    if (distancia < menorDistancia) { menorDistancia = distancia; mejor = indice; }
                  });
                  return mejor;
                }
                function aplicarEscalaTexto(indice) {
                  const i = Math.max(0, Math.min(ESCALA_TEXTO_NIVELES.length - 1, indice));
                  const nivel = ESCALA_TEXTO_NIVELES[i];
                  document.documentElement.style.setProperty('--escala-texto', String(nivel));
                  const lbl = document.getElementById('lblEscalaTexto');
                  if (lbl) lbl.textContent = Math.round(nivel * 100) + '%';
                  const btnMenos = document.getElementById('btnEscalaTextoMenos');
                  const btnMas = document.getElementById('btnEscalaTextoMas');
                  if (btnMenos) btnMenos.disabled = i === 0;
                  if (btnMas) btnMas.disabled = i === ESCALA_TEXTO_NIVELES.length - 1;
                }
                function cambiarEscalaTexto(delta) {
                  const i = indiceEscalaTextoActual();
                  const nuevo = Math.max(0, Math.min(ESCALA_TEXTO_NIVELES.length - 1, i + delta));
                  try { localStorage.setItem(ESCALA_TEXTO_KEY, String(ESCALA_TEXTO_NIVELES[nuevo])); } catch (e) {}
                  aplicarEscalaTexto(nuevo);
                }
                function inicializarEscalaTexto() {
                  aplicarEscalaTexto(indiceEscalaTextoActual());
                }
                inicializarEscalaTexto();

                function actualizarReloj() {
                  const d = new Date();
                  document.getElementById('reloj').textContent = d.toTimeString().split(' ')[0];
                }
                setInterval(actualizarReloj, 1000);
                actualizarReloj();

                function toggleSonido() {
                  if (!audioCtx) {
                    audioCtx = new (window.AudioContext || window.webkitAudioContext)();
                  }
                  if (audioCtx.state === 'suspended') {
                    audioCtx.resume();
                  }
                  sonidoHabilitado = !sonidoHabilitado;
                  actualizarBotonSonido();
                  if (sonidoHabilitado) {
                    tocarCampana();
                  }
                }

                function actualizarBotonSonido() {
                  const btn = document.getElementById('btn-sonido');
                  if (sonidoHabilitado) {
                    btn.innerHTML = '🔔 Sonido ACTIVO';
                    btn.style.borderColor = '#10b981';
                    btn.style.color = '#10b981';
                  } else {
                    btn.innerHTML = '🔕 Activar Sonido';
                    btn.style.borderColor = '#334155';
                    btn.style.color = '#fff';
                  }
                }

                function tocarCampana() {
                  try {
                    if (!audioCtx) {
                      audioCtx = new (window.AudioContext || window.webkitAudioContext)();
                    }
                    const t = audioCtx.currentTime;
                    const osc1 = audioCtx.createOscillator();
                    const g1 = audioCtx.createGain();
                    osc1.type = 'sine';
                    osc1.frequency.setValueAtTime(880, t);
                    osc1.frequency.exponentialRampToValueAtTime(1760, t + 0.12);
                    g1.gain.setValueAtTime(0.4, t);
                    g1.gain.exponentialRampToValueAtTime(0.001, t + 0.7);
                    osc1.connect(g1);
                    g1.connect(audioCtx.destination);
                    osc1.start(t);
                    osc1.stop(t + 0.7);

                    const osc2 = audioCtx.createOscillator();
                    const g2 = audioCtx.createGain();
                    osc2.type = 'triangle';
                    osc2.frequency.setValueAtTime(1320, t + 0.15);
                    g2.gain.setValueAtTime(0.3, t + 0.15);
                    g2.gain.exponentialRampToValueAtTime(0.001, t + 1.1);
                    osc2.connect(g2);
                    g2.connect(audioCtx.destination);
                    osc2.start(t + 0.15);
                    osc2.stop(t + 1.1);
                  } catch(e) {
                    console.error('Audio error:', e);
                  }
                }

                function toggleFullscreen() {
                  if (!document.fullscreenElement) {
                    document.documentElement.requestFullscreen().catch(err => console.log(err));
                  } else {
                    if (document.exitFullscreen) {
                      document.exitFullscreen();
                    }
                  }
                }

                function cambiarTab(tab) {
                  tabActual = tab;
                  document.getElementById('tab-pendientes').className = 'tab-btn' + (tab === 'pendientes' ? ' active' : '');
                  document.getElementById('tab-despachadas').className = 'tab-btn' + (tab === 'despachadas' ? ' active' : '');
                  renderizarComandas();
                }

                function escaparHtml(str) {
                  if (!str) return '';
                  return str.replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;").replace(/"/g, "&quot;");
                }

                function getKdsToken() {
                  return localStorage.getItem('kds_access_token') || '1234';
                }

                async function authFetchCocina(url, options = {}) {
                  options.headers = options.headers || {};
                  const token = getKdsToken();
                  if (token) {
                    options.headers['Authorization'] = 'Bearer ' + token;
                    options.headers['X-KDS-Token'] = token;
                  }
                  const res = await fetch(url, options);
                  if (res.status === 401) {
                    const nuevo = prompt('Acceso Restringido a Cocina (KDS).\\nIngrese el Token o PIN de Cocina (Predeterminado: 1234):');
                    if (nuevo && nuevo.trim()) {
                      localStorage.setItem('kds_access_token', nuevo.trim());
                      return authFetchCocina(url, options);
                    }
                  }
                  return res;
                }

                async function cargarComandas() {
                  try {
                    const res = await authFetchCocina('/api/v1/cocina/comandas');
                    if (!res.ok) throw new Error('HTTP ' + res.status);
                    const data = await res.json();

                    if (!data.habilitada) {
                      document.getElementById('kds-grid').innerHTML = `
                        <div class="state-box">
                          <div class="state-icon">⚠️</div>
                          <div class="state-title">Pantalla de Cocina Deshabilitada</div>
                          <div class="state-desc">La pantalla digital de cocina está desactivada en la configuración del sistema. Puede habilitarla en la estación de caja principal en <b>Configuración &rarr; Impresión y Cocina</b>.</div>
                        </div>
                      `;
                      return;
                    }

                    comandasActuales = data.comandas || [];

                    let hayNueva = false;
                    comandasActuales.forEach(c => {
                      if (!c.despachada) {
                        if (!primerCarga && !pedidosConocidos.has(c.id_pedido)) {
                          hayNueva = true;
                        }
                        pedidosConocidos.add(c.id_pedido);
                      }
                    });
                    primerCarga = false;

                    if (hayNueva && sonidoHabilitado) {
                      tocarCampana();
                    }

                    const cantPend = comandasActuales.filter(c => !c.despachada).length;
                    const cantDesp = comandasActuales.filter(c => c.despachada).length;
                    document.getElementById('count-pendientes').textContent = cantPend;
                    document.getElementById('count-despachadas').textContent = cantDesp;

                    renderizarComandas();
                  } catch(e) {
                    console.error('Error cargando comandas:', e);
                  }
                }

                function renderizarComandas() {
                  const grid = document.getElementById('kds-grid');
                  const filtradas = comandasActuales.filter(c => tabActual === 'pendientes' ? !c.despachada : c.despachada);

                  if (filtradas.length === 0) {
                    grid.innerHTML = `
                      <div class="state-box">
                        <div class="state-icon">👨‍🍳</div>
                        <div class="state-title">${tabActual === 'pendientes' ? '¡Cocina al Día!' : 'Sin comandas despachadas'}</div>
                        <div class="state-desc">${tabActual === 'pendientes' ? 'No hay pedidos pendientes por despachar en este momento.' : 'Las comandas completadas aparecerán aquí.'}</div>
                      </div>
                    `;
                    return;
                  }

                  grid.innerHTML = filtradas.map(c => {
                    const mins = Number(c.minutos ?? 0);
                    const urgClass = mins > 15 ? 'urgente' : (mins >= 8 ? 'advertencia' : (c.urgencia ? c.urgencia.toLowerCase() : 'normal'));
                    const urgLabel = urgClass === 'urgente' ? 'DEMORA' : (urgClass === 'advertencia' ? 'ATENCIÓN' : 'EN TIEMPO');
                    const timerClass = 'timer-' + urgClass;
                    const mesaText = c.tipo_pedido === 'LLEVAR' ? '🥡 PARA LLEVAR' : 'MESA ' + c.num_mesa;
                    const subText = `${escaparHtml(c.sala)} • Garzón: ${escaparHtml(c.mesonero)} • #${c.id_pedido}`;

                    const itemsHtml = c.items.map(it => `
                      <div class="item-row ${it.listo ? 'item-listo' : ''}" onclick="tacharItem(${c.id_pedido}, ${it.id}, this)">
                        <div class="item-qty">${it.cantidad}x</div>
                        <div class="item-content">
                          <div class="item-title">${escaparHtml(it.nombre)}</div>
                          ${it.variantes ? `<div class="item-variantes">🔹 ${escaparHtml(it.variantes)}</div>` : ''}
                          ${it.comentario ? `<div class="item-nota">⚠️ ${escaparHtml(it.comentario)}</div>` : ''}
                        </div>
                        <div class="check-icon">✓</div>
                      </div>
                    `).join('');

                    const btnFooter = tabActual === 'pendientes'
                      ? `<button class="btn-despachar" onclick="despacharComanda(${c.id_pedido})">✓ DESPACHAR COMANDA</button>`
                      : `<button class="btn-reabrir" onclick="reabrirComanda(${c.id_pedido})">↩ REABRIR A PENDIENTES</button>`;

                    return `
                      <div id="card-${c.id_pedido}" class="kds-card ${urgClass}">
                        <div class="card-header">
                          <div>
                            <div class="mesa-badge">${mesaText}</div>
                            <div class="meta-info">${subText}</div>
                          </div>
                          <div class="timer-badge ${timerClass}">⏱️ ${mins}m · ${urgLabel}</div>
                        </div>
                        <div class="card-body">
                          ${itemsHtml}
                        </div>
                        <div class="card-footer">
                          ${btnFooter}
                        </div>
                      </div>
                    `;
                  }).join('');
                }

                async function tacharItem(idPedido, idDetalle, el) {
                  el.classList.toggle('item-listo');
                  try {
                    await authFetchCocina('/api/v1/cocina/despachar', {
                      method: 'POST',
                      headers: { 'Content-Type': 'application/json' },
                      body: JSON.stringify({ accion: 'ITEM', id_pedido: idPedido, id_detalle: idDetalle })
                    });
                  } catch(e) { console.error(e); }
                }

                async function despacharComanda(idPedido) {
                  const card = document.getElementById('card-' + idPedido);
                  if (card) {
                    card.style.opacity = '0';
                    card.style.transform = 'scale(0.95)';
                  }
                  try {
                    await authFetchCocina('/api/v1/cocina/despachar', {
                      method: 'POST',
                      headers: { 'Content-Type': 'application/json' },
                      body: JSON.stringify({ accion: 'COMANDA', id_pedido: idPedido })
                    });
                    setTimeout(cargarComandas, 200);
                  } catch(e) {
                    console.error(e);
                    cargarComandas();
                  }
                }

                async function reabrirComanda(idPedido) {
                  try {
                    await authFetchCocina('/api/v1/cocina/despachar', {
                      method: 'POST',
                      headers: { 'Content-Type': 'application/json' },
                      body: JSON.stringify({ accion: 'REABRIR', id_pedido: idPedido })
                    });
                    cargarComandas();
                  } catch(e) { console.error(e); }
                }

                cargarComandas();
                setInterval(cargarComandas, 5000);
              </script>
            </body>
            </html>
            """;
    }

    // --------------------------------------------------------------------------
    // Servidor de PWA / Web App para Mesoneros (Modo Kiosco Amazon Fire HD 8)
    // --------------------------------------------------------------------------

    private static class ServiceWorkerHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            agregarCabecerasCors(exchange);
            String sw = generarServiceWorkerJs();
            exchange.getResponseHeaders().set("Content-Type", "application/javascript; charset=UTF-8");
            byte[] bytes = sw.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        }
    }

    static String generarServiceWorkerJs() {
        return """
            const CACHE_NAME = 'comandera-v10-offline-cache';
            const ASSETS = [
              '/',
              '/manifest.json'
            ];

            self.addEventListener('install', (e) => {
              e.waitUntil(
                caches.open(CACHE_NAME).then((cache) => cache.addAll(ASSETS))
              );
              self.skipWaiting();
            });

            self.addEventListener('activate', (e) => {
              e.waitUntil(
                caches.keys().then((keys) => {
                  return Promise.all(
                    keys.filter((key) => key !== CACHE_NAME).map((key) => caches.delete(key))
                  );
                })
              );
              self.clients.claim();
            });

            self.addEventListener('fetch', (e) => {
              if (e.request.url.includes('/api/')) {
                e.respondWith(
                  fetch(e.request).catch(() => {
                    return new Response(JSON.stringify({ ok: false, error: 'Sin conexión Wi-Fi', offline: true }), {
                      status: 503,
                      headers: { 'Content-Type': 'application/json' }
                    });
                  })
                );
                return;
              }

              // Navegación HTML: network-first para que tablets reciban siempre la última versión
              if (e.request.mode === 'navigate' || (e.request.headers.get('accept') || '').includes('text/html')) {
                e.respondWith(
                  fetch(e.request)
                    .then((res) => {
                      if (res && res.ok) {
                        const copia = res.clone();
                        caches.open(CACHE_NAME).then((cache) => cache.put(e.request, copia));
                      }
                      return res;
                    })
                    .catch(() => caches.match(e.request).then((res) => res || caches.match('/')))
                );
                return;
              }

              e.respondWith(
                caches.match(e.request).then((res) => res || fetch(e.request))
              );
            });
            """;
    }

    private static class PwaWebHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            agregarCabecerasCors(exchange);
            String path = exchange.getRequestURI().getPath();
            if (path.equals("/manifest.json")) {
                String manifest = """
                    {
                      "name": "Restaurante 2026 — Comandera",
                      "short_name": "Comandera",
                      "start_url": "/",
                      "display": "standalone",
                      "background_color": "#121824",
                      "theme_color": "#0ea5e9",
                      "icons": [
                        {
                          "src": "data:image/svg+xml,<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 100 100'><text y='.9em' font-size='90'>🍽️</text></svg>",
                          "sizes": "192x192 512x512",
                          "type": "image/svg+xml"
                        }
                      ]
                    }
                    """;
                exchange.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
                byte[] bytes = manifest.getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, bytes.length);
                try (OutputStream os = exchange.getResponseBody()) { os.write(bytes); }
                return;
            }

            if (path.equals("/service-worker.js")) {
                String sw = generarServiceWorkerJs();
                exchange.getResponseHeaders().set("Content-Type", "application/javascript; charset=UTF-8");
                exchange.getResponseHeaders().set("Cache-Control", "no-cache, no-store, must-revalidate");
                byte[] bytes = sw.getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, bytes.length);
                try (OutputStream os = exchange.getResponseBody()) { os.write(bytes); }
                return;
            }

            // HTML5 PWA Kiosk
            String html = generarPwaHtml();
            exchange.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8");
            exchange.getResponseHeaders().set("Cache-Control", "no-cache, no-store, must-revalidate");
            byte[] bytes = html.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        }
    }

    static String generarPwaHtml() {
        StringBuilder html = new StringBuilder(65536);
        html.append("""
            <!DOCTYPE html>
            <html lang="es">
            <head>
              <meta charset="UTF-8">
              <meta name="viewport" content="width=device-width, initial-scale=1.0">
              <meta name="theme-color" content="#0ea5e9">
              <title>Comandera Móvil — Restaurante 2026</title>
              <link rel="manifest" href="/manifest.json">
              <style>
                :root {
                  --bg: #0b1120;
                  --card: #1e293b;
                  --text: #f8fafc;
                  --muted: #94a3b8;
                  --primary: #0284c7;
                  --primary-hover: #0369a1;
                  --accent: #10b981;
                  --danger: #ef4444;
                  --amber: #f59e0b;
                  --border: #334155;
                }
                html { font-size: calc(100% * var(--escala-texto, 1.5)); }
                .escala-texto { display: inline-flex; align-items: center; gap: 4px; flex-shrink: 0; }
                .btn-escala { min-width: 42px; min-height: 42px; padding: 4px 10px; border-radius: 8px; background: #1e293b; border: 1px solid #475569; color: #f8fafc; font-weight: 800; font-size: 0.82rem; cursor: pointer; display: inline-flex; align-items: center; justify-content: center; }
                .btn-escala:active { background: #0369a1; }
                .btn-escala:disabled { opacity: 0.4; cursor: not-allowed; }
                .escala-label { min-width: 3.2em; text-align: center; font-size: 0.78rem; font-weight: 800; color: #e2e8f0; font-variant-numeric: tabular-nums; }
                * { box-sizing: border-box; margin: 0; padding: 0; font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif; touch-action: manipulation; }
                body { background: var(--bg); color: var(--text); padding-bottom: 95px; -webkit-tap-highlight-color: transparent; }
                header { background: #0b1120; border-bottom: 1px solid var(--border); padding: 10px 16px; position: sticky; top: 0; z-index: 50; display: flex; flex-wrap: wrap; justify-content: space-between; align-items: center; gap: 6px 10px; }
                .brand { font-size: 1.1rem; font-weight: 800; color: #38bdf8; display: flex; align-items: center; gap: 6px; min-width: 0; }
                .status-badge { font-size: 0.75rem; padding: 3px 8px; border-radius: 9999px; font-weight: 700; display: inline-flex; align-items: center; gap: 4px; }
                .status-online { background: rgba(16, 185, 129, 0.2); color: #34d399; border: 1px solid rgba(16, 185, 129, 0.4); }
                .status-offline { background: rgba(245, 158, 11, 0.2); color: #fbbf24; border: 1px solid rgba(245, 158, 11, 0.4); }
                .btn-user { background: #1e293b; border: 1px solid var(--border); color: #f8fafc; padding: 4px 10px; border-radius: 8px; font-size: 0.8rem; font-weight: 600; cursor: pointer; display: flex; align-items: center; gap: 6px; max-width: 100%; overflow: hidden; text-overflow: ellipsis; }
                
                .offline-banner { display: none; background: #b45309; color: #fef3c7; padding: 8px 16px; font-size: 0.82rem; font-weight: 700; text-align: center; justify-content: center; align-items: center; gap: 8px; flex-wrap: wrap; position: sticky; top: 48px; z-index: 49; }
                
                .container { max-width: 960px; margin: 0 auto; padding: 12px 16px; }
                .section-title { font-size: 0.9rem; color: var(--muted); text-transform: uppercase; letter-spacing: 0.05em; margin: 12px 0 8px; font-weight: 700; display: flex; flex-wrap: wrap; justify-content: space-between; align-items: center; gap: 4px 10px; }
                
                /* Salas y Mesas */
                .salas-nav { display: flex; flex-wrap: wrap; gap: 8px; overflow-x: visible; padding-bottom: 6px; margin-bottom: 10px; align-items: stretch; }
                .salas-nav::-webkit-scrollbar { display: none; }
                .tab-btn { background: var(--card); border: 1px solid var(--border); color: var(--text); min-height: 44px; padding: 10px 14px; border-radius: 8px; font-weight: 600; font-size: 0.85rem; white-space: normal; text-align: center; line-height: 1.25; overflow-wrap: anywhere; flex-shrink: 0; max-width: 100%; cursor: pointer; display: inline-flex; align-items: center; justify-content: center; }
                .tab-btn.active { background: var(--primary); border-color: var(--primary); color: white; }
                
                .mesas-grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(110px, 1fr)); gap: 10px; margin-bottom: 18px; }
                .mesa-card { background: var(--card); border: 2px solid var(--border); border-radius: 12px; padding: 10px 8px; text-align: center; cursor: pointer; transition: all 0.15s ease; min-height: 84px; display: flex; flex-direction: column; justify-content: center; }
                .mesa-card:active { transform: scale(0.96); }
                .mesa-card.libre { border-color: rgba(16, 185, 129, 0.4); background: rgba(16, 185, 129, 0.08); color: #34d399; }
                .mesa-card.ocupada { border-color: rgba(239, 68, 68, 0.4); background: rgba(239, 68, 68, 0.08); color: #f87171; }
                .mesa-card.precuenta { border-color: rgba(59, 130, 246, 0.7); background: rgba(21, 101, 192, 0.25); color: #60a5fa; }
                .mesa-card.demora { border-color: #f59e0b; box-shadow: inset 0 0 0 1px rgba(245, 158, 11, 0.35); }
                .mesa-card.seleccionada { border-color: #38bdf8; box-shadow: 0 0 0 2px #38bdf8; }
                .mesa-num { font-size: 1.25rem; font-weight: 800; color: #fff; }
                .mesa-sub { font-size: 0.72rem; margin-top: 2px; }
                .mesa-tiempo { font-size: 0.72rem; font-weight: 700; color: #cbd5e1; margin-top: 2px; }
                .mesa-card.demora .mesa-tiempo { color: #fbbf24; }
                .mesa-monto { font-size: 0.75rem; font-weight: 700; color: #38bdf8; margin-top: 3px; }
                .mesa-monto, .plato-precio, .cart-subtotal, .tabular { font-variant-numeric: tabular-nums; }
                
                /* Categorias y Platos */
                .cat-chips { display: flex; flex-wrap: wrap; gap: 8px; overflow-x: visible; padding-bottom: 6px; margin-bottom: 10px; align-items: stretch; }
                .cat-chips::-webkit-scrollbar { display: none; }
                .cat-chip { background: #1e293b; border: 1px solid var(--border); color: #94a3b8; font-size: 0.86rem; font-weight: 600; min-height: 42px; padding: 9px 14px; border-radius: 20px; white-space: normal; text-align: center; line-height: 1.25; overflow-wrap: anywhere; flex-shrink: 0; max-width: 100%; cursor: pointer; display: inline-flex; align-items: center; justify-content: center; }
                .cat-chip.active { background: #0369a1; color: #fff; border-color: #38bdf8; }
                
                .frecuentes-wrap { display: flex; flex-wrap: wrap; gap: 8px; overflow-x: visible; padding-bottom: 8px; margin-bottom: 8px; align-items: stretch; }
                .frecuentes-wrap::-webkit-scrollbar { display: none; }
                .frecuente-pill { background: #0f172a; border: 1px solid #0284c7; color: #e0f2fe; min-height: 42px; padding: 7px 12px; border-radius: 999px; font-size: 0.82rem; font-weight: 700; white-space: normal; text-align: left; line-height: 1.25; overflow-wrap: anywhere; flex-shrink: 0; max-width: 100%; cursor: pointer; display: inline-flex; align-items: center; gap: 6px; }
                .frecuente-pill:active { transform: scale(0.96); background: #0369a1; }
                
                .search-wrap { position: relative; margin-bottom: 12px; }
                .search-box { width: 100%; background: var(--card); border: 1px solid var(--border); color: white; min-height: 44px; padding: 10px 48px 10px 14px; border-radius: 10px; font-size: 0.95rem; outline: none; }
                .search-box:focus { border-color: var(--primary); }
                .btn-clear-search { position: absolute; right: 2px; top: 50%; transform: translateY(-50%); width: 44px; height: 44px; background: transparent; border: none; color: #cbd5e1; font-size: 1.1rem; font-weight: 700; cursor: pointer; border-radius: 8px; display: inline-flex; align-items: center; justify-content: center; }
                .btn-clear-search:active { background: rgba(255,255,255,0.08); }
                
                .platos-grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(260px, 1fr)); gap: 10px; }
                .plato-card { background: var(--card); border: 1px solid var(--border); border-radius: 10px; padding: 12px; display: flex; justify-content: space-between; align-items: center; gap: 8px; }
                .plato-info { flex: 1; padding-right: 6px; min-width: 0; }
                .plato-nombre { font-weight: 700; font-size: 0.9rem; line-height: 1.2; color: #f8fafc; }
                .plato-cat { font-size: 0.72rem; color: #94a3b8; margin-top: 2px; }
                .plato-precio { color: #38bdf8; font-weight: 800; font-size: 0.85rem; margin-top: 4px; }
                .plato-acciones { display: flex; align-items: center; gap: 6px; flex-shrink: 0; }
                .badge-en-ronda { min-width: 26px; height: 26px; padding: 0 7px; border-radius: 999px; background: #0f172a; border: 1px solid #38bdf8; color: #38bdf8; font-size: 0.82rem; font-weight: 800; display: inline-flex; align-items: center; justify-content: center; }
                .btn-minus-card { background: #334155; color: #fff; border: none; width: 44px; height: 44px; border-radius: 10px; font-size: 1.25rem; font-weight: 700; display: flex; align-items: center; justify-content: center; cursor: pointer; flex-shrink: 0; }
                .btn-minus-card:active { transform: scale(0.92); }
                .btn-add { background: var(--primary); color: white; border: none; width: 48px; height: 48px; border-radius: 10px; font-size: 1.5rem; font-weight: 700; display: flex; align-items: center; justify-content: center; cursor: pointer; flex-shrink: 0; }
                .btn-add:active { transform: scale(0.92); }
                
                /* Barra Inferior Flotante */
                .cart-bar { position: fixed; bottom: 0; left: 0; right: 0; background: #0b1120; border-top: 1px solid var(--border); padding: 10px 16px; display: flex; flex-wrap: wrap; justify-content: space-between; align-items: center; gap: 8px; z-index: 100; box-shadow: 0 -4px 10px rgba(0,0,0,0.4); }
                .btn-enviar { background: var(--accent); color: #022c22; font-weight: 800; font-size: 0.95rem; border: none; padding: 12px 20px; border-radius: 8px; cursor: pointer; display: flex; align-items: center; gap: 6px; max-width: 100%; }
                .btn-enviar:disabled { background: var(--border); color: var(--muted); cursor: not-allowed; }
                
                /* Modales */
                .modal-overlay { display: none; position: fixed; inset: 0; background: rgba(0,0,0,0.8); z-index: 200; align-items: center; justify-content: center; padding: 16px; }
                .modal-overlay.open { display: flex; }
                .modal-content { background: var(--card); border: 1px solid var(--border); border-radius: 16px; width: 100%; max-width: 520px; max-height: 85vh; display: flex; flex-direction: column; overflow: hidden; }
                .modal-header { padding: 14px 16px; border-bottom: 1px solid var(--border); display: flex; justify-content: space-between; align-items: center; font-weight: 700; font-size: 1rem; }
                .modal-body { padding: 14px 16px; overflow-y: auto; flex: 1; }
                
                /* Chips de modificadores / variantes */
                .chips-wrap { display: flex; flex-wrap: wrap; gap: 8px; margin-top: 6px; }
                .chip { font-size: 0.85rem; font-weight: 600; background: #0f172a; border: 1px solid #334155; color: #cbd5e1; min-height: 42px; padding: 8px 14px; border-radius: 999px; cursor: pointer; user-select: none; display: inline-flex; align-items: center; max-width: 100%; white-space: normal; overflow-wrap: anywhere; line-height: 1.25; }
                .chip:active { background: #0284c7; color: #fff; }
                .chip.active { background: #0284c7; border-color: #38bdf8; color: #fff; }
                .chip-group { margin-bottom: 12px; padding: 6px 8px; border-radius: 8px; border: 1px solid transparent; }
                .chip-group.falta-obligatorio { border-color: #f59e0b; background: rgba(245, 158, 11, 0.1); }
                .chip-group-head { display: flex; justify-content: space-between; align-items: center; gap: 8px; margin-bottom: 4px; }
                .chip-group-label { font-size: 0.75rem; color: var(--muted); text-transform: uppercase; letter-spacing: 0.05em; font-weight: 700; display: block; }
                .var-req-badge { font-size: 0.7rem; font-weight: 700; padding: 2px 8px; border-radius: 999px; background: rgba(245, 158, 11, 0.2); color: #fbbf24; border: 1px solid rgba(245, 158, 11, 0.45); }
                .var-req-badge.listo { background: rgba(16, 185, 129, 0.2); color: #34d399; border-color: rgba(16, 185, 129, 0.45); }
                .var-opt-badge { font-size: 0.7rem; font-weight: 600; padding: 2px 8px; border-radius: 999px; background: rgba(148, 163, 184, 0.15); color: #94a3b8; }
                .chips-summary { font-size: 0.75rem; color: #38bdf8; margin-top: 6px; min-height: 1em; }
                .ronda-tag { font-size: 0.78rem; font-weight: 800; text-transform: uppercase; letter-spacing: 0.04em; padding: 6px 14px; background: rgba(14, 165, 233, 0.12); color: #38bdf8; border-bottom: 1px solid var(--border); }
                .pwa-toast { position: fixed; left: 50%; bottom: 86px; transform: translateX(-50%) translateY(16px); z-index: 350; pointer-events: none; opacity: 0; transition: opacity 0.2s ease, transform 0.2s ease; max-width: min(92vw, 480px); padding: 11px 16px; border-radius: 10px; font-weight: 700; font-size: 0.88rem; box-shadow: 0 10px 25px rgba(0,0,0,0.45); text-align: center; }
                .pwa-toast.show { opacity: 1; transform: translateX(-50%) translateY(0); }
                .pwa-toast.ok { background: #065f46; color: #ecfdf5; border: 1px solid #34d399; }
                .pwa-toast.warn { background: #78350f; color: #fef3c7; border: 1px solid #fbbf24; }
                .pwa-toast.err { background: #7f1d1d; color: #fef2f2; border: 1px solid #f87171; }
                
                /* Keypad PIN */
                .pin-display { background: #0f172a; border: 1px solid var(--border); border-radius: 8px; padding: 12px; font-size: 1.5rem; text-align: center; letter-spacing: 0.3em; margin-bottom: 12px; font-weight: 800; color: #38bdf8; }
                .keypad-grid { display: grid; grid-template-columns: repeat(3, 1fr); gap: 8px; }
                .keypad-btn { background: #1e293b; border: 1px solid var(--border); color: #fff; font-size: 1.3rem; font-weight: 700; padding: 14px; border-radius: 10px; cursor: pointer; }
                .keypad-btn:active { background: #0369a1; }
                .keypad-btn.action { background: #334155; font-size: 1rem; }
              </style>
            </head>
            <body>
              <header>
                <div class="brand">🍽️ <span>Comandera</span></div>
                <div style="display: flex; gap: 8px; align-items: center; flex-wrap: wrap; justify-content: flex-end;">
                  <div class="escala-texto" role="group" aria-label="Tamaño de letra">
                    <button type="button" id="btnEscalaTextoMenos" class="btn-escala" onclick="cambiarEscalaTexto(-1)" aria-label="Disminuir tamaño de letra" title="Letra más pequeña">A−</button>
                    <span id="lblEscalaTexto" class="escala-label" aria-live="polite">150%</span>
                    <button type="button" id="btnEscalaTextoMas" class="btn-escala" onclick="cambiarEscalaTexto(1)" aria-label="Aumentar tamaño de letra" title="Letra más grande">A+</button>
                  </div>
                  <span id="badgeNet" class="status-badge status-online">🟢 Online</span>
                  <button class="btn-user" onclick="abrirPinPad()">
                    <span id="txtMesonero">Mesonero</span> 🔑
                  </button>
                </div>
              </header>

              <div id="offlineBanner" class="offline-banner">
                <span>⚠️ Conexión Wi-Fi perdida. Las comandas se guardarán en la tablet y se enviarán automáticamente al reconectar.</span>
                <button onclick="sincronizarColaOffline()" style="background:#fef3c7; color:#78350f; border:none; padding:3px 8px; border-radius:4px; font-weight:bold; cursor:pointer;">Sincronizar</button>
              </div>

              <div class="container">
                <!-- SECCIÓN 1: SALAS Y MESAS -->
                <div class="section-title">
                  <span>1. Mesas del Salón</span>
                  <span id="lblTasaBcv" style="font-size:0.75rem; color:#38bdf8;">Tasa: -- Bs.</span>
                </div>
                <div id="salasNav" class="salas-nav"></div>
                <div id="mesasGrid" class="mesas-grid"></div>

                <!-- SECCIÓN 2: CATÁLOGO DE PLATOS -->
                <div class="section-title">
                  <span>2. Catálogo de Platos</span>
                  <span id="lblConteoPlatos" style="font-size:0.75rem;">0 platos</span>
                </div>
                <div id="catChips" class="cat-chips"></div>
                <div id="frecuentesWrap" class="frecuentes-wrap" style="display:none;"></div>
                <div class="search-wrap">
                  <input type="text" id="txtBuscar" class="search-box" placeholder="🔍 Buscar plato por nombre o categoría..." oninput="filtrarPlatos()">
                  <button type="button" id="btnLimpiarBuscar" class="btn-clear-search" onclick="limpiarBusquedaPlatos()" aria-label="Limpiar búsqueda" style="display:none;">✕</button>
                </div>
                <div id="platosGrid" class="platos-grid"></div>
              </div>

              <!-- BARRA DE COMANDA FLOTANTE -->
              <div class="cart-bar">
                <div>
                  <div style="font-size:0.75rem; color:var(--muted);" id="lblMesaSel">Mesa no seleccionada</div>
                  <div style="display:flex; align-items:baseline; gap:8px; flex-wrap:wrap;">
                    <div style="font-weight:700; font-size:1.05rem;" id="lblItemsCant">0 ítems agregados</div>
                    <div id="lblSubtotalRonda" class="cart-subtotal" style="font-size:0.85rem; color:#38bdf8; font-weight:800;">$0.00</div>
                  </div>
                </div>
                <div style="display:flex; gap:8px;">
                  <button class="tab-btn" onclick="abrirModalCarrito()">Ver Ronda</button>
                  <button class="btn-enviar" id="btnEnviar" disabled onclick="enviarComanda()">🚀 Enviar</button>
                </div>
              </div>

              <!-- MODAL 1: GESTIÓN DE MESA OCUPADA -->
              <div class="modal-overlay" id="modalMesaOcupada">
                <div class="modal-content">
                  <div class="modal-header">
                    <span id="lblMesaOcupadaTitulo">Mesa #</span>
                    <button onclick="cerrarModal('modalMesaOcupada')" style="background:none; border:none; color:white; font-size:1.4rem; cursor:pointer;">✕</button>
                  </div>
                  <div class="modal-body" id="bodyMesaOcupada">
                    <div style="text-align:center; padding:16px; color:var(--muted);">Cargando cuenta de mesa...</div>
                  </div>
                  <div style="padding:14px; border-top:1px solid var(--border); display:flex; gap:8px;">
                    <button class="tab-btn" style="flex:1;" onclick="pedirPrecuentaMesaActual()">🧾 Pedir Pre-cuenta</button>
                    <button class="btn-enviar" style="flex:1; justify-content:center;" onclick="iniciarRondaMesaActual()">➕ Añadir Ronda</button>
                  </div>
                </div>
              </div>

              <!-- MODAL 2: CARRITO / RONDA DE COMANDA -->
              <div class="modal-overlay" id="modalCarrito">
                <div class="modal-content">
                  <div class="modal-header">
                    <span id="modalTitulo">Comanda para Mesa</span>
                    <button onclick="cerrarModal('modalCarrito')" style="background:none; border:none; color:white; font-size:1.4rem; cursor:pointer;">✕</button>
                  </div>
                  <div class="ronda-tag">📝 Ronda actual (editable antes de enviar)</div>
                  <div class="modal-body" id="modalCartItems"></div>
                  <details id="detailsComandasEnviadas" style="border-top:1px solid var(--border); padding:8px 14px; max-height:170px; overflow-y:auto;">
                    <summary style="cursor:pointer; font-size:0.82rem; font-weight:700; color:var(--muted);">🍳 Ya enviado a cocina (<span id="lblCountMarchas">0</span> marchas)</summary>
                    <div id="comandasEnviadas" style="margin-top:8px; font-size:0.8rem; color:var(--muted);"></div>
                  </details>
                  <div style="padding:14px; border-top:1px solid var(--border);">
                    <label style="display:block; margin-bottom:8px; font-size:0.85rem;"><input type="checkbox" id="chkImprimirComanda" checked> Imprimir comanda en cocina</label>
                    <button class="btn-enviar" style="width:100%; justify-content:center;" onclick="enviarComanda()">🚀 Confirmar y Despachar a Cocina</button>
                  </div>
                </div>
              </div>

              <!-- MODAL 3: KEYPAD NUMÉRICO PIN -->
              <div class="modal-overlay" id="modalPin">
                <div class="modal-content" style="max-width:360px;">
                  <div class="modal-header">
                    <span>Identificación de Mesonero</span>
                    <button onclick="cerrarModal('modalPin')" style="background:none; border:none; color:white; font-size:1.4rem; cursor:pointer;">✕</button>
                  </div>
                  <div class="modal-body">
                    <div class="pin-display" id="pinDisplay">----</div>
                    <div class="keypad-grid">
                      <button class="keypad-btn" onclick="presionarTeclaPin('1')">1</button>
                      <button class="keypad-btn" onclick="presionarTeclaPin('2')">2</button>
                      <button class="keypad-btn" onclick="presionarTeclaPin('3')">3</button>
                      <button class="keypad-btn" onclick="presionarTeclaPin('4')">4</button>
                      <button class="keypad-btn" onclick="presionarTeclaPin('5')">5</button>
                      <button class="keypad-btn" onclick="presionarTeclaPin('6')">6</button>
                      <button class="keypad-btn" onclick="presionarTeclaPin('7')">7</button>
                      <button class="keypad-btn" onclick="presionarTeclaPin('8')">8</button>
                      <button class="keypad-btn" onclick="presionarTeclaPin('9')">9</button>
                      <button class="keypad-btn action" onclick="limpiarPin()">C</button>
                      <button class="keypad-btn" onclick="presionarTeclaPin('0')">0</button>
                      <button class="keypad-btn action" style="background:#0284c7;" onclick="confirmarPin()">↵</button>
                    </div>
                  </div>
                </div>
              </div>

              <div id="pwaToast" class="pwa-toast" role="status" aria-live="polite"></div>
              <script>
                let pinActual = '';
                let state = {
                  salas: [],
                  salaActual: null,
                  mesaSeleccionada: null,
                  platos: [],
                  platosFiltrados: [],
                  categoriaActual: 'TODOS',
                  carrito: [],
                  lineaSeq: 0,
                  idMesonero: 1,
                  nombreMesonero: 'Mesonero 1',
                  mesaOcupadaDetalle: null,
                  indicaciones: [],
                  variantesCache: new Map(),
                  variantesInFlight: new Map(),
                  comandasEnviadas: []
                };

                async function authFetch(url, options = {}) {
                  options.headers = options.headers || {};
                  const token = localStorage.getItem('auth_token') || '';
                  if (token) {
                    options.headers['Authorization'] = 'Bearer ' + token;
                  }
                  const res = await fetch(url, options);
                  if (res.status === 401) {
                    abrirPinPad();
                  }
                  return res;
                }

                const ESCALA_TEXTO_KEY = 'restaurante_escala_texto';
                const ESCALA_TEXTO_NIVELES = [1, 1.25, 1.5];
                function indiceEscalaTextoActual() {
                  let crudo = 1.5;
                  try { crudo = parseFloat(localStorage.getItem(ESCALA_TEXTO_KEY) || '1.5'); } catch (e) {}
                  if (!isFinite(crudo) || crudo <= 0) crudo = 1.5;
                  let mejor = 0;
                  let menorDistancia = Infinity;
                  ESCALA_TEXTO_NIVELES.forEach((nivel, indice) => {
                    const distancia = Math.abs(nivel - crudo);
                    if (distancia < menorDistancia) { menorDistancia = distancia; mejor = indice; }
                  });
                  return mejor;
                }
                function aplicarEscalaTexto(indice) {
                  const i = Math.max(0, Math.min(ESCALA_TEXTO_NIVELES.length - 1, indice));
                  const nivel = ESCALA_TEXTO_NIVELES[i];
                  document.documentElement.style.setProperty('--escala-texto', String(nivel));
                  const lbl = document.getElementById('lblEscalaTexto');
                  if (lbl) lbl.textContent = Math.round(nivel * 100) + '%';
                  const btnMenos = document.getElementById('btnEscalaTextoMenos');
                  const btnMas = document.getElementById('btnEscalaTextoMas');
                  if (btnMenos) btnMenos.disabled = i === 0;
                  if (btnMas) btnMas.disabled = i === ESCALA_TEXTO_NIVELES.length - 1;
                }
                function cambiarEscalaTexto(delta) {
                  const i = indiceEscalaTextoActual();
                  const nuevo = Math.max(0, Math.min(ESCALA_TEXTO_NIVELES.length - 1, i + delta));
                  try { localStorage.setItem(ESCALA_TEXTO_KEY, String(ESCALA_TEXTO_NIVELES[nuevo])); } catch (e) {}
                  aplicarEscalaTexto(nuevo);
                }
                function inicializarEscalaTexto() {
                  aplicarEscalaTexto(indiceEscalaTextoActual());
                }
                async function init() {
                  inicializarEscalaTexto();
                  if ('serviceWorker' in navigator) {
                    navigator.serviceWorker.register('/service-worker.js').catch(console.error);
                  }

                  window.addEventListener('online', actualizarEstadoRed);
                  window.addEventListener('offline', actualizarEstadoRed);
                  actualizarEstadoRed();

                  const savedMes = localStorage.getItem('mesonero_id');
                  const savedToken = localStorage.getItem('auth_token');
                  if (savedMes && savedToken) {
                    state.idMesonero = parseInt(savedMes);
                    state.nombreMesonero = localStorage.getItem('mesonero_nombre') || 'Mesonero ' + savedMes;
                    await cargarIndicaciones();
                  } else {
                    abrirPinPad();
                  }
                  document.getElementById('txtMesonero').textContent = state.nombreMesonero;

                  await cargarSalas();
                  await cargarPlatos();

                  setupChipsDelegation();

                  setInterval(sincronizarColaOffline, 8000);
                  setInterval(() => { if (state.salaActual) renderMesas(); }, 12000);
                }

                function actualizarEstadoRed() {
                  const b = document.getElementById('badgeNet');
                  const banner = document.getElementById('offlineBanner');
                  if (navigator.onLine) {
                    b.className = 'status-badge status-online';
                    b.textContent = '🟢 Online';
                    banner.style.display = 'none';
                    sincronizarColaOffline();
                  } else {
                    b.className = 'status-badge status-offline';
                    b.textContent = '🟡 Sin Wi-Fi';
                    banner.style.display = 'flex';
                  }
                }

                async function cargarIndicaciones() {
                  if (!localStorage.getItem('auth_token')) return;
                  try {
                    const res = await authFetch('/api/v1/configuracion/indicaciones-cocina');
                    if (res.ok) {
                      const data = await res.json();
                      if (Array.isArray(data.indicaciones)) {
                        state.indicaciones = data.indicaciones;
                      }
                    }
                  } catch (e) {
                    console.warn('No se pudieron cargar indicaciones, se usan las por defecto', e);
                  }
                }

                // ---------------- PIN PAD ----------------
                function abrirPinPad() {
                  pinActual = '';
                  actualizarDisplayPin();
                  document.getElementById('modalPin').classList.add('open');
                }

                function presionarTeclaPin(d) {
                  if (pinActual.length < 8) {
                    pinActual += d;
                    actualizarDisplayPin();
                  }
                }

                function limpiarPin() {
                  pinActual = '';
                  actualizarDisplayPin();
                }

                function actualizarDisplayPin() {
                  document.getElementById('pinDisplay').textContent = pinActual ? '•'.repeat(pinActual.length) : '----';
                }

                async function confirmarPin() {
                  if (!pinActual) return;
                  try {
                    const res = await fetch('/api/v1/auth/mesonero-pin', {
                      method: 'POST',
                      headers: { 'Content-Type': 'application/json' },
                      body: JSON.stringify({ codigo: pinActual.trim() })
                    });
                    const json = await res.json();
                    if (res.ok && json.ok) {
                      state.idMesonero = json.id_mesonero;
                      state.nombreMesonero = json.nombre;
                      localStorage.setItem('mesonero_id', json.id_mesonero);
                      localStorage.setItem('mesonero_nombre', json.nombre);
                      localStorage.setItem('auth_token', json.token);
                      document.getElementById('txtMesonero').textContent = json.nombre;
                      cerrarModal('modalPin');
                      await cargarIndicaciones();
                      await cargarSalas();
                      await cargarPlatos();
                    } else {
                      alert('Error: ' + (json.mensaje || json.error || 'Código incorrecto (en Demo use 1 al 6)'));
                      limpiarPin();
                    }
                  } catch (e) {
                    alert('Fallo de conexión al validar código');
                  }
                }

                // ---------------- SALAS Y MESAS ----------------
                async function cargarSalas() {
                  try {
                    const res = await authFetch('/api/v1/salas');
                    state.salas = await res.json();
                    if (state.salas.length > 0) {
                      state.salaActual = state.salas[0];
                      renderSalasNav();
                      renderMesas();
                    }
                  } catch (e) {
                    console.error('Error cargando salas', e);
                  }
                }

                function renderSalasNav() {
                  const nav = document.getElementById('salasNav');
                  nav.innerHTML = state.salas.map(s => `
                    <button class="tab-btn ${s.id === state.salaActual.id ? 'active' : ''}" onclick="seleccionarSala(${s.id})">
                      ${s.nombre} (${s.mesas_ocupadas || 0}/${s.mesas})
                    </button>
                  `).join('');
                }

                function seleccionarSala(id) {
                  state.salaActual = state.salas.find(s => s.id === id);
                  renderSalasNav();
                  renderMesas();
                }

                async function renderMesas() {
                  const grid = document.getElementById('mesasGrid');
                  let listaMesas = [];
                  try {
                    const res = await authFetch('/api/v1/mesas?idSala=' + state.salaActual.id);
                    if (res.ok) listaMesas = await res.json();
                  } catch (e) {}

                  const mapaOcupadas = new Map();
                  (Array.isArray(listaMesas) ? listaMesas : []).forEach(m => {
                    const num = m.numMesa ?? m.num_mesa;
                    const estaOcupada = (m.ocupada !== undefined) ? Boolean(m.ocupada) : true;
                    if (num && estaOcupada) {
                      mapaOcupadas.set(num, {
                        num_mesa: num,
                        idPedidoPendiente: m.idPedidoPendiente ?? m.id_pedido ?? null,
                        mesonero: m.mesoneroNombre ?? m.mesonero ?? 'Mesa',
                        minutos_activa: Number(m.minutos_activa ?? m.minutosActiva ?? 0),
                        total: m.total ?? null,
                        precuenta: Boolean(m.precuenta)
                      });
                    }
                  });

                  grid.innerHTML = '';
                  for (let i = 1; i <= state.salaActual.mesas; i++) {
                    const oc = mapaOcupadas.get(i);
                    const btn = document.createElement('div');
                    const esSel = state.mesaSeleccionada === i;
                    const esPrecuenta = oc && (oc.precuenta === true);
                    const esDemora = oc && !esPrecuenta && oc.minutos_activa >= 45;
                    const claseEstado = oc ? (esPrecuenta ? 'precuenta' : 'ocupada') : 'libre';

                    btn.className = `mesa-card ${claseEstado} ${esDemora ? 'demora' : ''} ${esSel ? 'seleccionada' : ''}`;
                    btn.onclick = () => manejarClickMesa(i, oc);

                    btn.innerHTML = `
                      <div class="mesa-num">#${i}</div>
                      <div class="mesa-sub">${oc ? (esPrecuenta ? '🧾 Pre-cuenta' : (oc.mesonero || 'Ocupada')) : 'Libre'}</div>
                      ${oc && oc.minutos_activa > 0 ? '<div class="mesa-tiempo">⏱ ' + oc.minutos_activa + 'm' + (esDemora ? ' · Atender' : '') + '</div>' : ''}
                      ${oc && oc.total !== null ? '<div class="mesa-monto">$' + Number(oc.total).toFixed(2) + '</div>' : ''}
                    `;
                    grid.appendChild(btn);
                  }
                }

                function manejarClickMesa(num, ocupadaData) {
                  state.mesaSeleccionada = num;
                  document.getElementById('lblMesaSel').textContent = state.salaActual.nombre + ' — Mesa #' + num;
                  actualizarBotonEnviar();

                  if (ocupadaData) {
                    abrirModalMesaOcupada(num, ocupadaData);
                  } else {
                    renderMesas();
                  }
                }

                async function abrirModalMesaOcupada(num, oc) {
                  document.getElementById('lblMesaOcupadaTitulo').textContent = state.salaActual.nombre + ' — Mesa #' + num;
                  const body = document.getElementById('bodyMesaOcupada');
                  body.innerHTML = '<div style="text-align:center; padding:16px;">Consultando cuenta...</div>';
                  document.getElementById('modalMesaOcupada').classList.add('open');

                  try {
                    const res = await authFetch(`/api/v1/mesas/detalle?id_sala=${state.salaActual.id}&num_mesa=${num}`);
                    const data = await res.json();
                    state.mesaOcupadaDetalle = data;

                    if (data.ok && data.ocupada) {
                      let html = `
                        <div style="background:#0f172a; border:1px solid var(--border); border-radius:10px; padding:12px; margin-bottom:12px;">
                          <div style="display:flex; justify-content:space-between; font-weight:bold; font-size:0.95rem;">
                            <span>Mesonero: ${data.mesonero}</span>
                            <span style="color:#f59e0b;">⏱️ ${data.minutos_activa} min</span>
                          </div>
                          <div style="font-size:0.85rem; color:#38bdf8; margin-top:4px; font-weight:800;">
                            Total: $${data.total_usd.toFixed(2)} · Bs. ${data.total_ves.toFixed(2)}
                          </div>
                        </div>
                        <div style="font-weight:700; font-size:0.85rem; margin-bottom:6px;">Ítems Servidos:</div>
                      `;
                      if (data.items && data.items.length > 0) {
                        html += data.items.map(it => `
                          <div style="display:flex; justify-content:space-between; padding:6px 0; border-bottom:1px solid #1f2937; font-size:0.85rem;">
                            <span>${it.cantidad}x ${it.nombre} ${it.comentario ? '<small style=\"color:#94a3b8\">(' + it.comentario + ')</small>' : ''}</span>
                            <span style="font-weight:bold;">$${(it.precio_usd * it.cantidad).toFixed(2)}</span>
                          </div>
                        `).join('');
                      } else {
                        html += '<div style="color:var(--muted); font-size:0.8rem;">Sin platos acumulados.</div>';
                      }
                      body.innerHTML = html;
                    } else {
                      body.innerHTML = '<div style="text-align:center; padding:16px; color:#34d399;">Mesa liberada recientemente.</div>';
                    }
                  } catch (e) {
                    body.innerHTML = '<div style="color:#f87171; text-align:center; padding:16px;">Error consultando detalle de cuenta.</div>';
                  }
                }

                function iniciarRondaMesaActual() {
                  cerrarModal('modalMesaOcupada');
                  renderMesas();
                }

                async function pedirPrecuentaMesaActual() {
                  if (!state.mesaSeleccionada) return;
                  if (!confirm(`¿Emitir e imprimir pre-cuenta de la Mesa #${state.mesaSeleccionada}?`)) return;

                  try {
                    const res = await authFetch('/api/v1/mesas/precuenta', {
                      method: 'POST',
                      headers: { 'Content-Type': 'application/json' },
                      body: JSON.stringify({ id_sala: state.salaActual.id, num_mesa: state.mesaSeleccionada })
                    });
                    const json = await res.json();
                    if (res.ok && json.ok) {
                      alert('🧾 Pre-cuenta impresa exitosamente en la impresora de sala.');
                      cerrarModal('modalMesaOcupada');
                    } else {
                      alert('Aviso: ' + (json.error || 'No se pudo generar pre-cuenta'));
                    }
                  } catch (e) {
                    alert('Fallo de red al solicitar pre-cuenta');
                  }
                }

                // ---------------- CATÁLOGO Y PLATOS ----------------
                async function cargarPlatos() {
                  try {
                    const res = await authFetch('/api/v1/platos');
                    state.platos = await res.json();
                    state.variantesCache.clear();
                    state.platosFiltrados = [...state.platos];
                    document.getElementById('lblConteoPlatos').textContent = state.platos.length + ' platos';
                    construirChipsCategorias();
                    renderPlatosFrecuentes();
                    renderPlatos();
                  } catch (e) {
                    console.error('Error cargando platos', e);
                  }
                }

                function construirChipsCategorias() {
                  const cats = new Set(['TODOS']);
                  state.platos.forEach(p => { if (p.categoria) cats.add(p.categoria); });

                  const container = document.getElementById('catChips');
                  container.innerHTML = Array.from(cats).map(c => `
                    <button class="cat-chip ${c === state.categoriaActual ? 'active' : ''}" onclick="seleccionarCategoria('${c}')">
                      ${c === 'TODOS' ? '🍴 Todos' : c}
                    </button>
                  `).join('');
                }

                function seleccionarCategoria(c) {
                  state.categoriaActual = c;
                  construirChipsCategorias();
                  filtrarPlatos();
                  renderPlatosFrecuentes();
                }

                function limpiarBusquedaPlatos() {
                  const inp = document.getElementById('txtBuscar');
                  if (inp) inp.value = '';
                  filtrarPlatos();
                  if (inp) inp.focus();
                }

                function leerFrecuenciasPlatos() {
                  try {
                    return JSON.parse(localStorage.getItem('pwa_frecuencia_platos_v1') || '{}');
                  } catch (e) {
                    return {};
                  }
                }

                function registrarFrecuenciaCarrito(items) {
                  try {
                    const freq = leerFrecuenciasPlatos();
                    (items || []).forEach(it => {
                      const k = String(it.id);
                      freq[k] = (Number(freq[k]) || 0) + Number(it.cantidad || 1);
                    });
                    localStorage.setItem('pwa_frecuencia_platos_v1', JSON.stringify(freq));
                  } catch (e) {}
                }

                function renderPlatosFrecuentes() {
                  const wrap = document.getElementById('frecuentesWrap');
                  if (!wrap) return;
                  if (!state.platos || state.platos.length === 0) {
                    wrap.innerHTML = '';
                    wrap.style.display = 'none';
                    return;
                  }
                  const base = state.categoriaActual === 'TODOS'
                    ? state.platos
                    : state.platos.filter(p => p.categoria === state.categoriaActual);
                  const freq = leerFrecuenciasPlatos();
                  const conPeso = base
                    .map(p => ({ p, peso: Number(freq[String(p.id)] || 0) }))
                    .filter(x => x.peso > 0)
                    .sort((a, b) => b.peso - a.peso)
                    .slice(0, 6)
                    .map(x => x.p);
                  const lista = conPeso.length > 0 ? conPeso
                    : (state.categoriaActual === 'TODOS' && base.length > 8 ? base.slice(0, 6) : []);
                  if (lista.length === 0) {
                    wrap.innerHTML = '';
                    wrap.style.display = 'none';
                    return;
                  }
                  wrap.style.display = 'flex';
                  wrap.innerHTML = lista.map(p => `
                    <button type="button" class="frecuente-pill" onclick="agregarAlCarrito(${p.id})">
                      ⚡ ${escHtml(p.nombre)} <span class="tabular" style="color:#38bdf8;">$${Number(p.precio_usd || 0).toFixed(2)}</span>
                    </button>
                  `).join('');
                }

                function filtrarPlatos() {
                  const txt = document.getElementById('txtBuscar').value.toLowerCase().trim();
                  const btnClr = document.getElementById('btnLimpiarBuscar');
                  if (btnClr) btnClr.style.display = txt.length > 0 ? 'inline-flex' : 'none';
                  state.platosFiltrados = state.platos.filter(p => {
                    const coincideTexto = p.nombre.toLowerCase().includes(txt) || (p.categoria && p.categoria.toLowerCase().includes(txt));
                    const coincideCat = state.categoriaActual === 'TODOS' || p.categoria === state.categoriaActual;
                    return coincideTexto && coincideCat;
                  });
                  renderPlatos();
                }

                function renderPlatos() {
                  const grid = document.getElementById('platosGrid');
                  const conteoPorPlato = new Map();
                  state.carrito.forEach(it => {
                    conteoPorPlato.set(it.id, (conteoPorPlato.get(it.id) || 0) + Number(it.cantidad || 0));
                  });
                  grid.innerHTML = state.platosFiltrados.slice(0, 250).map(p => {
                    const cant = conteoPorPlato.get(p.id) || 0;
                    return `
                    <div class="plato-card">
                      <div class="plato-info">
                        <div class="plato-nombre">${p.favorito ? '★ ' : ''}${escHtml(p.nombre)}</div>
                        <div class="plato-cat">${escHtml(p.categoria || 'General')}</div>
                        <div class="plato-precio">$${Number(p.precio_usd || 0).toFixed(2)} · Bs. ${Number(p.precio_ves || 0).toFixed(2)}</div>
                      </div>
                      <div class="plato-acciones">
                        ${cant > 0 ? `<button type="button" class="btn-minus-card" onclick="restarUnoPlato(${p.id})" aria-label="Restar uno">−</button><span class="badge-en-ronda">${cant}</span>` : ''}
                        <button class="btn-add" onclick="agregarAlCarrito(${p.id})">+</button>
                      </div>
                    </div>
                  `;
                  }).join('');
                }
            """);
        html.append("""

                // ---------------- VARIANTES (N2) ----------------
                async function cargarVariantes(idPlato, forzarRefresco = false) {
                  const pid = Number(idPlato);
                  if (!(pid > 0)) return [];
                  if (!forzarRefresco && state.variantesCache.has(pid)) {
                    return state.variantesCache.get(pid);
                  }
                  if (!forzarRefresco && state.variantesInFlight.has(pid)) {
                    return state.variantesInFlight.get(pid);
                  }
                  const promesa = (async () => {
                    try {
                      const res = await authFetch('/api/v1/platos/' + pid + '/variantes');
                      if (!res.ok) {
                        console.warn('Error HTTP cargando variantes para plato', pid, res.status);
                        return null;
                      }
                      const data = await res.json();
                      if (data && data.ok === false) {
                        console.warn('Respuesta offline/error cargando variantes para plato', pid, data);
                        return null;
                      }
                      const grupos = Array.isArray(data)
                        ? data
                        : (data && Array.isArray(data.grupos) ? data.grupos : null);
                      if (grupos === null) {
                        console.warn('Formato inesperado de variantes para plato', pid, data);
                        return null;
                      }
                      if (grupos.length > 0) {
                        state.variantesCache.set(pid, grupos);
                      } else {
                        state.variantesCache.delete(pid);
                      }
                      return grupos;
                    } catch (e) {
                      console.warn('No se pudieron cargar variantes para plato', pid, e);
                      return null;
                    } finally {
                      state.variantesInFlight.delete(pid);
                    }
                  })();
                  state.variantesInFlight.set(pid, promesa);
                  return promesa;
                }

                function construirChipsVariantes(item, container, forzarRefresco = false) {
                  const pid = Number(item.id);
                  cargarVariantes(pid, forzarRefresco).then(grupos => {
                    const wrap = container.querySelector('.variantes-wrap');
                    if (!wrap || !container.isConnected) return;
                    if (grupos === null) {
                      wrap.innerHTML = `<div style="font-size:0.78rem; color:#fbbf24; display:flex; flex-wrap:wrap; align-items:center; gap:8px;">`
                        + `<span>⚠️ No se pudieron cargar variantes.</span>`
                        + `<button type="button" style="background:#0f172a; border:1px solid #f59e0b; color:#fde68a; border-radius:6px; padding:3px 8px; font-size:0.75rem; cursor:pointer;" onclick="reintentarVariantes(${item.lineaId})">Reintentar</button>`
                        + `</div>`;
                      return;
                    }
                    if (!grupos.length) {
                      wrap.innerHTML = '';
                      actualizarResumenVariantes(item, container);
                      return;
                    }
                    wrap.innerHTML = grupos.map(g => `
                      <div class="chip-group" data-grupo-id="${g.id}" data-seleccion="${g.seleccion || 'UNICA'}" data-obligatorio="${g.obligatorio ? '1' : '0'}">
                        <div class="chip-group-head">
                          <span class="chip-group-label">${escHtml(g.nombre)}</span>
                          ${g.obligatorio
                            ? `<span class="var-req-badge">Obligatorio · Elige 1</span>`
                            : `<span class="var-opt-badge">Opcional${g.seleccion === 'MULTIPLE' ? ' (varias)' : ''}</span>`}
                        </div>
                        <div class="chips-wrap" data-grupo-id="${g.id}">
                          ${(g.opciones || []).filter(o => o && o.activo !== false).sort((a,b) => (a.orden||0)-(b.orden||0)).map(o => `
                            <span class="chip" data-opcion-id="${o.id}" data-grupo-id="${g.id}">${escHtml(o.nombre)}</span>
                          `).join('')}
                        </div>
                      </div>
                    `).join('');
                    const idsSel = item.idsVariantes || [];
                    wrap.querySelectorAll('.chip').forEach(chip => {
                      if (idsSel.includes(parseInt(chip.dataset.opcionId))) {
                        chip.classList.add('active');
                      }
                    });
                    actualizarResumenVariantes(item, container);
                  });
                }

                function reintentarVariantes(lineaId) {
                  const item = buscarLinea(lineaId);
                  if (!item) return;
                  const el = document.querySelector('#modalCartItems [data-linea-id="' + lineaId + '"]');
                  if (el) construirChipsVariantes(item, el, true);
                }

                function actualizarResumenVariantes(item, container) {
                  const resumen = container.querySelector('.chips-summary');
                  if (!resumen) return;
                  const grupos = state.variantesCache.get(Number(item.id)) || [];
                  if (!grupos.length) { resumen.textContent = ''; return; }
                  const sel = item.idsVariantes || [];
                  const textos = [];
                  grupos.forEach(g => {
                    const opts = (g.opciones || []).filter(o => sel.includes(o.id)).map(o => o.nombre);
                    if (opts.length) textos.push(g.nombre + ': ' + opts.join(', '));
                    const gEl = container.querySelector('.chip-group[data-grupo-id="' + g.id + '"]');
                    if (gEl) {
                      const badge = gEl.querySelector('.var-req-badge');
                      if (badge) {
                        if (opts.length > 0) {
                          badge.textContent = '✓ Listo';
                          badge.classList.add('listo');
                          gEl.classList.remove('falta-obligatorio');
                        } else {
                          badge.textContent = 'Obligatorio · Elige 1';
                          badge.classList.remove('listo');
                        }
                      }
                    }
                  });
                  resumen.textContent = textos.length ? textos.join(' · ') : '';
                }

                function setupChipsDelegation() {
                  document.addEventListener('click', e => {
                    // Handle variant chips (data-opcion-id)
                    const variantChip = e.target.closest('.chip[data-opcion-id]');
                    if (variantChip) {
                      const grupoId = variantChip.dataset.grupoId;
                      const opcionId = parseInt(variantChip.dataset.opcionId);
                      const grupoEl = variantChip.closest('.chip-group');
                      if (!grupoEl) return;
                      const seleccion = grupoEl.dataset.seleccion;
                      const itemEl = variantChip.closest('[data-item-id]');
                      if (!itemEl) return;
                      const lineaId = parseInt(itemEl.dataset.lineaId);
                      const item = buscarLinea(lineaId);
                      if (!item) return;
                      if (!item.idsVariantes) item.idsVariantes = [];

                      if (seleccion === 'UNICA') {
                        const yaEstaba = variantChip.classList.contains('active');
                        const chipsGrupo = grupoEl.querySelectorAll('.chip[data-grupo-id="' + grupoId + '"]');
                        chipsGrupo.forEach(c => c.classList.remove('active'));
                        const idsDelGrupo = (state.variantesCache.get(Number(item.id)) || [])
                          .filter(g => g.id == grupoId)
                          .flatMap(g => g.opciones.map(o => o.id));
                        item.idsVariantes = item.idsVariantes.filter(id => !idsDelGrupo.includes(id));
                        if (!yaEstaba) {
                          variantChip.classList.add('active');
                          item.idsVariantes.push(opcionId);
                        }
                      } else {
                        const idx = item.idsVariantes.indexOf(opcionId);
                        if (idx >= 0) {
                          item.idsVariantes.splice(idx, 1);
                          variantChip.classList.remove('active');
                        } else {
                          item.idsVariantes.push(opcionId);
                          variantChip.classList.add('active');
                        }
                      }
                      actualizarResumenVariantes(item, itemEl);
                      return;
                    }

                    // Handle global modificador chips (data-indicacion)
                    const modChip = e.target.closest('.chip[data-indicacion]');
                    if (modChip) {
                      const indicacion = modChip.dataset.indicacion;
                      const itemEl = modChip.closest('[data-item-id]');
                      if (!itemEl) return;
                      const lineaId = parseInt(itemEl.dataset.lineaId);
                      const item = buscarLinea(lineaId);
                      if (!item) return;
                      if (item.notas) {
                        item.notas += ', ' + indicacion;
                      } else {
                        item.notas = indicacion;
                      }
                      renderModalCarritoItems();
                      return;
                    }
                  });
                }

                // ---------------- CARRITO Y COMANDA ----------------
                function nuevaLineaId() {
                  return ++state.lineaSeq;
                }

                function asegurarLineaId(it) {
                  if (it.lineaId == null) it.lineaId = nuevaLineaId();
                  return it.lineaId;
                }

                function buscarLinea(lineaId) {
                  return state.carrito.find(it => it.lineaId === lineaId);
                }

                let toastTimerPwa = null;
                function mostrarToastPwa(mensaje, tipo = 'ok') {
                  const el = document.getElementById('pwaToast');
                  if (!el) return;
                  el.textContent = mensaje;
                  el.className = 'pwa-toast show ' + tipo;
                  if (toastTimerPwa) clearTimeout(toastTimerPwa);
                  toastTimerPwa = setTimeout(() => { el.classList.remove('show'); }, 3200);
                }

                function restarUnoPlato(idPlato) {
                  for (let i = state.carrito.length - 1; i >= 0; i--) {
                    if (state.carrito[i].id === idPlato) {
                      cambiarCantidad(state.carrito[i].lineaId, -1);
                      return;
                    }
                  }
                }

                function agregarAlCarrito(idPlato) {
                  const plato = state.platos.find(p => p.id === idPlato);
                  if (!plato) return;
                  const item = state.carrito.find(it => it.id === idPlato);
                  let lineaObj = item;
                  if (item) {
                    item.cantidad++;
                  } else {
                    lineaObj = { lineaId: nuevaLineaId(), id: plato.id, nombre: plato.nombre, precio: plato.precio_usd, precioVes: plato.precio_ves || 0, cantidad: 1, notas: '', idsVariantes: [], enviarCocina: plato.enviarCocina != null ? plato.enviarCocina : plato.categoriaVaACocina !== false };
                    state.carrito.push(lineaObj);
                  }
                  actualizarCarritoUI();
                  cargarVariantes(idPlato, true).then(grupos => {
                    const gruposConOpciones = (grupos || []).filter(g => g && Array.isArray(g.opciones) && g.opciones.some(o => o && o.activo !== false));
                    if (!gruposConOpciones.length || !state.mesaSeleccionada) return;
                    const sel = lineaObj.idsVariantes || [];
                    const reqs = gruposConOpciones.filter(g => g.obligatorio === true);
                    const faltaObligatorio = reqs.some(g => !(g.opciones || []).some(o => sel.includes(o.id)));
                    const esNuevaSinSeleccion = !item && sel.length === 0;
                    if (faltaObligatorio || esNuevaSinSeleccion) {
                      abrirModalCarrito();
                      setTimeout(() => {
                        const el = document.querySelector('#modalCartItems [data-linea-id="' + lineaObj.lineaId + '"]');
                        if (el && el.scrollIntoView) el.scrollIntoView({ behavior: 'smooth', block: 'center' });
                      }, 80);
                    }
                  });
                }

                function duplicarLinea(lineaId) {
                  const origen = buscarLinea(lineaId);
                  if (!origen) return;
                  state.carrito.push({
                    lineaId: nuevaLineaId(),
                    id: origen.id,
                    nombre: origen.nombre,
                    precio: origen.precio,
                    precioVes: origen.precioVes || 0,
                    cantidad: 1,
                    notas: '',
                    idsVariantes: [],
                    enviarCocina: origen.enviarCocina !== false
                  });
                  actualizarCarritoUI();
                  renderModalCarritoItems();
                }

                function cambiarCantidad(lineaId, delta) {
                  const idx = state.carrito.findIndex(it => it.lineaId === lineaId);
                  if (idx < 0) return;
                  state.carrito[idx].cantidad += delta;
                  if (state.carrito[idx].cantidad <= 0) {
                    state.carrito.splice(idx, 1);
                  }
                  actualizarCarritoUI();
                  renderModalCarritoItems();
                }

                function agregarModificador(idPlato, modTexto) {
                  const it = state.carrito.find(x => x.id === idPlato);
                  if (!it) return;
                  if (it.notas) {
                    it.notas += ', ' + modTexto;
                  } else {
                    it.notas = modTexto;
                  }
                  renderModalCarritoItems();
                }

                function actualizarCarritoUI() {
                  const total = state.carrito.reduce((acc, it) => acc + it.cantidad, 0);
                  const subUsd = state.carrito.reduce((acc, it) => acc + (Number(it.precio || 0) * it.cantidad), 0);
                  const subVes = state.carrito.reduce((acc, it) => acc + (Number(it.precioVes || 0) * it.cantidad), 0);
                  document.getElementById('lblItemsCant').textContent = total + ' ítems en comanda';
                  const lblSub = document.getElementById('lblSubtotalRonda');
                  if (lblSub) {
                    lblSub.textContent = `$${subUsd.toFixed(2)}` + (subVes > 0 ? ` · Bs. ${subVes.toFixed(2)}` : '');
                  }
                  renderPlatos();
                  actualizarBotonEnviar();
                }

                function actualizarBotonEnviar() {
                  const btn = document.getElementById('btnEnviar');
                  btn.disabled = !(state.mesaSeleccionada && state.carrito.length > 0);
                }

                function abrirModalCarrito() {
                  if (!state.mesaSeleccionada) {
                    alert('Seleccione primero una mesa.');
                    return;
                  }
                  document.getElementById('modalTitulo').textContent = state.salaActual.nombre + ' — Ronda Mesa #' + state.mesaSeleccionada;
                  renderModalCarritoItems();
                  cargarComandasEnviadas();
                  document.getElementById('modalCarrito').classList.add('open');
                }

                function escHtml(s) {
                  return String(s ?? '').replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;').replace(/'/g, '&#39;');
                }

                async function cargarComandasEnviadas() {
                  const cont = document.getElementById('comandasEnviadas');
                  state.comandasEnviadas = [];
                  state.idPedidoComandas = null;
                  if (!state.salaActual) { cont.innerHTML = '<div style="color:var(--muted);">Sin comandas enviadas todavía en esta mesa.</div>'; return; }
                  let idPed = null;
                  try {
                    const res = await authFetch('/api/v1/mesas?idSala=' + state.salaActual.id);
                    if (res.ok) {
                      const lista = await res.json();
                      (Array.isArray(lista) ? lista : []).forEach(m => {
                        const num = m.numMesa ?? m.num_mesa;
                        if (num === state.mesaSeleccionada) {
                          idPed = m.idPedidoPendiente ?? m.id_pedido ?? null;
                        }
                      });
                    }
                  } catch (e) {}
                  if (!idPed) {
                    cont.innerHTML = '<div style="color:var(--muted);">Sin comandas enviadas todavía en esta mesa.</div>';
                    renderModalCarritoItems();
                    return;
                  }
                  state.idPedidoComandas = idPed;
                  try {
                    const res = await authFetch(`/api/v1/pedidos/${idPed}/comandas`);
                    if (res.ok) {
                      const json = await res.json();
                      const arr = Array.isArray(json) ? json : (json.comandas || []);
                      state.comandasEnviadas = arr;
                    }
                  } catch (e) {}
                  renderComandasEnviadas();
                  renderModalCarritoItems();
                }

                function renderComandasEnviadas() {
                  const cont = document.getElementById('comandasEnviadas');
                  const lblCount = document.getElementById('lblCountMarchas');
                  if (lblCount) lblCount.textContent = String((state.comandasEnviadas || []).length);
                  if (!cont.dataset.accBound) {
                    cont.dataset.accBound = '1';
                    cont.addEventListener('click', accionComandaEnviada);
                  }
                  if (!state.comandasEnviadas || state.comandasEnviadas.length === 0) {
                    cont.innerHTML = '<div style="color:var(--muted);">Sin comandas enviadas todavía en esta mesa.</div>';
                    return;
                  }
                  let html = '';
                  state.comandasEnviadas.forEach((c, idx) => {
                    const movs = c.movimientos || c.items || [];
                    const sec = parseInt(c.numeroMarcha ?? c.id ?? (idx + 1), 10);
                    html += `<div style="margin-bottom:8px;"><strong>Comanda #${sec || (idx+1)}</strong> · ${escHtml(c.tipo || '')} · ${escHtml(c.creadoEn || c.creado_en || '')}</div>`;
                    movs.forEach(mv => {
                      const partes = [];
                      if (mv.accion) partes.push(escHtml(mv.accion));
                      if (mv.cantidad) partes.push(escHtml(mv.cantidad) + '×');
                      if (mv.nombre) partes.push(escHtml(mv.nombre));
                      if (mv.variantes) partes.push('(' + escHtml(mv.variantes) + ')');
                      if (mv.comentario) partes.push("'" + escHtml(mv.comentario) + "'");
                      html += `<div style="margin-left:12px; color:var(--muted);">${partes.join(' ')}</div>`;
                    });
                    if (sec > 0) {
                      html += `<div style="margin:4px 0 10px 12px;">`
                        + `<button type="button" data-acc-comanda="reimprimir" data-secuencia="${sec}" style="margin-right:6px;">🖨 Reimprimir</button>`
                        + `<button type="button" data-acc-comanda="reenviar" data-secuencia="${sec}">↪ Reenviar a cocina</button>`
                        + `</div>`;
                    }
                  });
                  cont.innerHTML = html || '<div style="color:var(--muted);">Sin comandas enviadas todavía en esta mesa.</div>';
                }

                async function accionComandaEnviada(e) {
                  const btn = e.target.closest ? e.target.closest('[data-acc-comanda]') : null;
                  if (!btn || btn.disabled) return;
                  const accion = btn.dataset.accComanda;
                  const sec = parseInt(btn.dataset.secuencia, 10);
                  const idPed = state.idPedidoComandas;
                  if (!idPed || !(sec > 0)) return;
                  btn.disabled = true;
                  try {
                    const res = await authFetch(`/api/v1/pedidos/${idPed}/comandas/${sec}/${accion}`, { method: 'POST' });
                    const json = await res.json().catch(() => ({}));
                    if (!res.ok) throw new Error(json.mensaje || json.error || ('HTTP ' + res.status));
                    if (accion === 'reimprimir') {
                      mostrarToastPwa('🖨 Comanda #' + sec + ' reimpresa en cocina.', 'ok');
                    } else if (json.repetida) {
                      mostrarToastPwa('↪ La comanda #' + sec + ' ya fue reenviada como #' + (json.secuenciaNueva ?? '') + '; no se duplicó en cocina.', 'warn');
                    } else {
                      mostrarToastPwa('↪ Comanda #' + sec + ' reenviada a cocina como #' + (json.secuenciaNueva ?? '') + '.', 'ok');
                    }
                    await cargarComandasEnviadas();
                  } catch (err) {
                    alert('No se pudo ' + (accion === 'reimprimir' ? 'reimprimir' : 'reenviar') + ' la comanda #' + sec + ': ' + err.message);
                    btn.disabled = false;
                  }
                }

                function renderModalCarritoItems() {
                  const container = document.getElementById('modalCartItems');
                  if (state.carrito.length === 0) {
                    container.innerHTML = '<div style="color:var(--muted); text-align:center; padding:24px;">No hay ítems en la comanda.</div>';
                    return;
                  }
                  state.carrito.forEach(asegurarLineaId);
                  container.innerHTML = state.carrito.map(it => `
                    <div style="border-bottom:1px solid #1f2937; padding:10px 0;" data-item-id="${it.id}" data-linea-id="${it.lineaId}">
                      <div style="display:flex; justify-content:space-between; align-items:center;">
                        <span style="font-weight:700; font-size:0.9rem;">${it.nombre}</span>
                        <div style="display:flex; align-items:center; gap:8px;">
                          <button class="keypad-btn action" style="min-width:44px; min-height:44px; padding:8px 12px; font-size:0.95rem;" onclick="cambiarCantidad(${it.lineaId}, -1)">-</button>
                          <span style="font-weight:800; min-width:22px; text-align:center;">${it.cantidad}</span>
                          <button class="keypad-btn action" style="min-width:44px; min-height:44px; padding:8px 12px; font-size:0.95rem;" onclick="cambiarCantidad(${it.lineaId}, 1)">+</button>
                          <button class="keypad-btn action" style="min-height:44px; padding:8px 12px; font-size:0.85rem;" title="Agregar otra línea de este plato para elegir otra variante" onclick="duplicarLinea(${it.lineaId})">Otra variante</button>
                        </div>
                      </div>
                      <div style="margin-top:6px; font-size:0.8rem;">
                        <label><input type="checkbox" onchange="actualizarEnviarCocina(${it.lineaId}, this.checked)" ${it.enviarCocina === false ? '' : 'checked'}> Enviar a cocina</label>
                      </div>
                      ${(() => {
                        const norm = (s) => String(s||'').trim().toLowerCase();
                        const itName = norm(it.nombre);
                        let found = null;
                        (state.comandasEnviadas||[]).forEach(c => {
                          const movs = c.movimientos || c.items || [];
                          movs.forEach(mv => {
                            if (!found && norm(mv.nombre) === itName) found = { n: c.numeroMarcha ?? c.id };
                          });
                        });
                        if (found) return `<div style="color:#f59e0b; font-size:0.78rem; margin-top:4px;">⚠️ Este plato ya se envió en la comanda #${found.n ?? ''}</div>`;
                        return '';
                      })()}
                      <input type="text" placeholder="Instrucción de cocina..." value="${(it.notas || '').replace(/"/g, '&quot;')}"
                             oninput="actualizarNotas(${it.lineaId}, this.value)"
                             style="background:none; border:none; border-bottom:1px dashed var(--muted); color:#38bdf8; font-size:0.8rem; width:100%; outline:none; margin-top:6px;">
                      <div class="variantes-wrap" style="margin-top:6px;"></div>
                      <div class="chips-summary"></div>
                    </div>
                  `).join('');
                  state.carrito.forEach(it => {
                    const itemEl = container.querySelector('[data-linea-id="' + it.lineaId + '"]');
                    if (itemEl) construirChipsVariantes(it, itemEl, true);
                  });
                }

                function cerrarModal(id) {
                  document.getElementById(id).classList.remove('open');
                }

                function actualizarNotas(lineaId, notas) {
                  const it = buscarLinea(lineaId);
                  if (it) it.notas = notas;
                }

                function actualizarEnviarCocina(lineaId, checked) {
                  const it = buscarLinea(lineaId);
                  if (it) it.enviarCocina = checked;
                }

                function generarUuidV4() {
                  if (window.crypto && typeof window.crypto.randomUUID === 'function') {
                    return window.crypto.randomUUID();
                  }
                  return 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, function(c) {
                    const r = Math.random() * 16 | 0;
                    const v = c === 'x' ? r : (r & 0x3 | 0x8);
                    return v.toString(16);
                  });
                }

                async function enviarComanda() {
                  if (!state.mesaSeleccionada || state.carrito.length === 0) return;

                  for (const it of state.carrito) {
                    const grupos = await cargarVariantes(it.id);
                    const reqs = (grupos || []).filter(g => g && g.obligatorio === true);
                    for (const g of reqs) {
                      const sel = it.idsVariantes || [];
                      const tiene = (g.opciones || []).some(o => sel.includes(o.id));
                      if (!tiene) {
                        abrirModalCarrito();
                        setTimeout(() => {
                          const gEl = document.querySelector('#modalCartItems [data-linea-id="' + it.lineaId + '"] .chip-group[data-grupo-id="' + g.id + '"]');
                          if (gEl) {
                            gEl.classList.add('falta-obligatorio');
                            if (gEl.scrollIntoView) gEl.scrollIntoView({ behavior: 'smooth', block: 'center' });
                          }
                        }, 80);
                        mostrarToastPwa('Elija "' + g.nombre + '" en ' + it.nombre, 'warn');
                        return;
                      }
                    }
                  }

                  const btn = document.getElementById('btnEnviar');
                  btn.disabled = true;
                  btn.textContent = 'Enviando...';

                  let versionEsperada = null;
                  try {
                    const vRes = await authFetch(`/api/v1/pedidos/version-mesa?idSala=${state.salaActual.id}&numeroMesa=${state.mesaSeleccionada}`);
                    if (vRes.ok) {
                      const vJson = await vRes.json();
                      if (typeof vJson.version === 'number') versionEsperada = vJson.version;
                    }
                  } catch (e) {}

                  const payload = {
                    idSala: state.salaActual.id,
                    numeroMesa: state.mesaSeleccionada,
                    versionEsperada: versionEsperada,
                    imprimirComanda: (document.getElementById('chkImprimirComanda')?.checked ?? true),
                    tipoPedido: 'MESA',
                    items: state.carrito.map(it => ({
                      idPlato: it.id,
                      cantidad: it.cantidad,
                      comentario: it.notas || '',
                      enviarACocina: it.enviarCocina !== false,
                      idsOpcionesVariantes: (it.idsVariantes && it.idsVariantes.length) ? it.idsVariantes : undefined
                    }))
                  };

                  const idempKey = generarUuidV4();

                  if (!navigator.onLine) {
                    guardarEnColaOffline(payload, idempKey);
                    finalizarEnvioLocal();
                    return;
                  }

                  try {
                    const res = await authFetch('/api/v1/comandas', {
                      method: 'POST',
                      headers: {
                        'Content-Type': 'application/json',
                        'Idempotency-Key': idempKey
                      },
                      body: JSON.stringify(payload)
                    });

                    const json = await res.json();
                    const idPed = json.pedido ? json.pedido.id : (json.id_pedido || '');
                    if (res.ok && json.ok !== false) {
                      registrarFrecuenciaCarrito(state.carrito);
                      renderPlatosFrecuentes();
                      mostrarToastPwa('🚀 ¡Comanda #' + idPed + ' enviada a cocina exitosamente!', 'ok');
                      finalizarEnvioLocal();
                    } else {
                      mostrarToastPwa('Aviso del servidor: ' + (json.mensaje || json.error || 'No se pudo enviar comanda'), 'err');
                    }
                  } catch (e) {
                    registrarFrecuenciaCarrito(state.carrito);
                    renderPlatosFrecuentes();
                    guardarEnColaOffline(payload, idempKey);
                    finalizarEnvioLocal();
                  } finally {
                    btn.textContent = '🚀 Enviar';
                    actualizarBotonEnviar();
                  }
                }

                function finalizarEnvioLocal() {
                  state.carrito = [];
                  const chk = document.getElementById('chkImprimirComanda');
                  if (chk) chk.checked = true;
                  actualizarCarritoUI();
                  cerrarModal('modalCarrito');
                  renderMesas();
                }

                function guardarEnColaOffline(payload, idempKey) {
                  const cola = JSON.parse(localStorage.getItem('cola_comandas_offline') || '[]');
                  cola.push({ payload, idempKey, timestamp: Date.now() });
                  localStorage.setItem('cola_comandas_offline', JSON.stringify(cola));
                  mostrarToastPwa('🟡 Sin conexión: comanda guardada localmente para sincronizar al volver Wi-Fi.', 'warn');
                  actualizarEstadoRed();
                }

                async function sincronizarColaOffline() {
                  if (!navigator.onLine) return;
                  const colaStr = localStorage.getItem('cola_comandas_offline');
                  if (!colaStr) return;
                  const cola = JSON.parse(colaStr);
                  if (cola.length === 0) return;

                  const restante = [];
                  for (const item of cola) {
                    try {
                      const res = await authFetch('/api/v1/comandas', {
                        method: 'POST',
                        headers: {
                          'Content-Type': 'application/json',
                          'Idempotency-Key': item.idempKey
                        },
                        body: JSON.stringify(item.payload)
                      });
                      const json = await res.json();
                      if (!res.ok || !json.ok) {
                        restante.push(item);
                      }
                    } catch (e) {
                      restante.push(item);
                    }
                  }
                  localStorage.setItem('cola_comandas_offline', JSON.stringify(restante));
                  if (restante.length === 0) {
                    document.getElementById('offlineBanner').style.display = 'none';
                  }
                }

                window.onload = init;
              </script>
            </body>
            </html>
            """);
        return html.toString();
    }

    // --------------------------------------------------------------------------
    // Utilidades Criptográficas y Auxiliares
    // --------------------------------------------------------------------------

    private static GestorTokensApi.SesionMesonero autenticarMesonero(HttpExchange exchange) {
        if (exchange == null) {
            return null;
        }
        String token = null;
        String authHeader = exchange.getRequestHeaders().getFirst("Authorization");
        if (authHeader != null && authHeader.regionMatches(true, 0, "Bearer ", 0, 7)) {
            token = authHeader.substring(7).trim();
        } else {
            token = exchange.getRequestHeaders().getFirst("X-Auth-Token");
            if (token == null || token.isBlank()) {
                URI uri = exchange.getRequestURI();
                if (uri != null && uri.getQuery() != null) {
                    for (String param : uri.getQuery().split("&")) {
                        String[] par = param.split("=", 2);
                        if ("token".equalsIgnoreCase(par[0]) && par.length > 1) {
                            try {
                                token = java.net.URLDecoder.decode(par[1], StandardCharsets.UTF_8);
                            } catch (Exception ignored) {
                            }
                            break;
                        }
                    }
                }
            }
        }
        if (token == null || token.isBlank()) {
            return null;
        }
        GestorTokensApi.SesionMesonero sesion = GestorTokensApi.validarToken(token);
        if (sesion == null) {
            return null;
        }
        String backendUrl = System.getProperty("restaurante.backend.url");
        if (backendUrl != null && !backendUrl.isBlank()) {
            return sesion;
        }
        try {
            ConfiguracionServicio cfg = new ConfiguracionServicio();
            String corteStr = cfg.getString("seguridad.revocacion.mesonero." + sesion.idMesonero(), "").trim();
            if (!corteStr.isEmpty()) {
                long corteMs = Long.parseLong(corteStr);
                if (sesion.iat() <= corteMs) {
                    return null;
                }
            }
            Mesonero m = new MesoneroDao(new ProveedorConexionJdbc()).buscarPorId(sesion.idMesonero());
            if (m != null && (!m.isActivo() || m.isEliminado())) {
                return null;
            }
        } catch (Exception ex) {
            return null;
        }
        return sesion;
    }

    private static String obtenerIpCliente(HttpExchange exchange) {
        if (exchange == null) {
            return "127.0.0.1";
        }
        InetSocketAddress remote = exchange.getRemoteAddress();
        if (remote != null && remote.getAddress() != null) {
            return remote.getAddress().getHostAddress();
        }
        return "127.0.0.1";
    }

    public static final String DEFAULT_KDS_TOKEN = "kds_cocina_2026";
    public static final String DEFAULT_KDS_PIN = "1234";

    public static String getTokenCocina() {
        String prop = System.getProperty("COCINA_KDS_TOKEN");
        if (prop != null && !prop.isBlank()) return prop.trim();
        String env = System.getenv("COCINA_KDS_TOKEN");
        if (env != null && !env.isBlank()) return env.trim();
        try {
            return new ConfiguracionServicio().getString(ConfigClaves.PANTALLA_COCINA_TOKEN, "").trim();
        } catch (Exception e) {
            return "";
        }
    }

    public static String getPinCocina() {
        String prop = System.getProperty("COCINA_KDS_PIN");
        if (prop != null && !prop.isBlank()) return prop.trim();
        String env = System.getenv("COCINA_KDS_PIN");
        if (env != null && !env.isBlank()) return env.trim();
        try {
            return new ConfiguracionServicio().getString(ConfigClaves.PANTALLA_COCINA_PIN, "").trim();
        } catch (Exception e) {
            return "";
        }
    }

    private static boolean autenticarAccesoCocina(HttpExchange exchange) {
        if (exchange == null) {
            return false;
        }
        String tokenRecibido = "";
        String authHeader = exchange.getRequestHeaders().getFirst("Authorization");
        if (authHeader != null && authHeader.regionMatches(true, 0, "Bearer ", 0, 7)) {
            tokenRecibido = authHeader.substring(7).trim();
        }
        if (tokenRecibido.isBlank()) {
            tokenRecibido = exchange.getRequestHeaders().getFirst("X-KDS-Token");
        }
        if (tokenRecibido == null || tokenRecibido.isBlank()) {
            tokenRecibido = exchange.getRequestHeaders().getFirst("X-Cocina-Pin");
        }
        if (tokenRecibido == null || tokenRecibido.isBlank()) {
            tokenRecibido = exchange.getRequestHeaders().getFirst("X-Auth-Token");
        }
        if (tokenRecibido == null || tokenRecibido.isBlank()) {
            URI uri = exchange.getRequestURI();
            if (uri != null && uri.getQuery() != null) {
                for (String param : uri.getQuery().split("&")) {
                    String[] par = param.split("=", 2);
                    if (("token".equalsIgnoreCase(par[0]) || "pin".equalsIgnoreCase(par[0])) && par.length > 1) {
                        try {
                            tokenRecibido = java.net.URLDecoder.decode(par[1], StandardCharsets.UTF_8);
                        } catch (Exception ignored) {
                        }
                        break;
                    }
                }
            }
        }

        if (tokenRecibido == null || tokenRecibido.isBlank()) {
            return false;
        }

        // 1. Probar token de cocina configurado o por defecto (tiempo constante)
        String tokenEsperado = getTokenCocina();
        if (tokenEsperado.isBlank()) tokenEsperado = DEFAULT_KDS_TOKEN;
        if (MessageDigest.isEqual(tokenEsperado.getBytes(StandardCharsets.UTF_8), tokenRecibido.getBytes(StandardCharsets.UTF_8))) {
            return true;
        }

        // 2. Probar PIN de cocina configurado o por defecto (tiempo constante)
        String pinEsperado = getPinCocina();
        if (pinEsperado.isBlank()) pinEsperado = DEFAULT_KDS_PIN;
        if (MessageDigest.isEqual(pinEsperado.getBytes(StandardCharsets.UTF_8), tokenRecibido.getBytes(StandardCharsets.UTF_8))) {
            return true;
        }

        // 3. Probar si es un token válido de Mesonero firmado criptográficamente
        if (GestorTokensApi.validarToken(tokenRecibido) != null) {
            return true;
        }

        // 4. Probar token admin gerencial (si está configurado)
        String tokenAdmin = ServicioTunelSsh.getTokenAdmin();
        if (!tokenAdmin.isBlank() && MessageDigest.isEqual(tokenAdmin.getBytes(StandardCharsets.UTF_8), tokenRecibido.getBytes(StandardCharsets.UTF_8))) {
            return true;
        }

        return false;
    }

    private static void enviarJson(HttpExchange exchange, int status, String json) throws IOException {
        Headers headers = exchange.getResponseHeaders();
        headers.set("Content-Type", "application/json; charset=UTF-8");
        headers.set("Cache-Control", "no-store, no-cache, must-revalidate");
        agregarCabecerasCors(exchange);
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    private static void enviarError(HttpExchange exchange, int status, String mensaje) throws IOException {
        String json = "{\"ok\":false,\"error\":\"" + escaparJson(mensaje) + "\"}";
        enviarJson(exchange, status, json);
    }

    private static void enviarCorsOk(HttpExchange exchange) throws IOException {
        agregarCabecerasCors(exchange);
        exchange.sendResponseHeaders(204, -1);
    }

    private static void agregarCabecerasCors(HttpExchange exchange) {
        Headers headers = exchange.getResponseHeaders();
        // 1. Cabeceras de seguridad defensiva (OWASP A05 / CIS Control 4.8)
        headers.set("X-Content-Type-Options", "nosniff");
        headers.set("X-Frame-Options", "SAMEORIGIN");
        headers.set("Referrer-Policy", "strict-origin-when-cross-origin");
        headers.set("X-XSS-Protection", "1; mode=block");

        // 2. Control dinámico de CORS con soporte de credenciales seguras
        String origin = exchange.getRequestHeaders().getFirst("Origin");
        if (origin != null && !origin.isBlank()) {
            headers.set("Access-Control-Allow-Origin", origin);
            headers.set("Vary", "Origin");
        } else {
            headers.set("Access-Control-Allow-Origin", "*");
        }
        headers.set("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
        headers.set("Access-Control-Allow-Headers", "Content-Type, Authorization, Idempotency-Key, X-Auth-Token, X-KDS-Token, X-Cocina-Pin, X-Admin-Token");
        headers.set("Access-Control-Max-Age", "86400");
    }

    private static String escaparJson(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\b", "\\b")
                .replace("\f", "\\f")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("\t", "\\t");
    }

    private static Map<String, String> parsearJsonSimple(String body) {
        Map<String, String> map = new HashMap<>();
        if (body == null || body.isBlank()) return map;
        String clean = body.trim();
        if (clean.startsWith("{") && clean.endsWith("}")) {
            clean = clean.substring(1, clean.length() - 1);
        }
        for (String pair : clean.split(",")) {
            String[] kv = pair.split(":", 2);
            if (kv.length == 2) {
                String k = kv[0].replaceAll("[\"\\s]", "");
                String v = kv[1].replaceAll("[\"\\s]", "");
                map.put(k, v);
            }
        }
        return map;
    }

    private static ComandaPayload parsearComandaJson(String json) {
        ComandaPayload p = new ComandaPayload();
        try {
            com.fasterxml.jackson.databind.JsonNode root = new com.fasterxml.jackson.databind.ObjectMapper().readTree(json);
            if (root.has("idSala")) p.idSala = root.path("idSala").asInt(0);
            else p.idSala = root.path("id_sala").asInt(0);
            if (root.has("numeroMesa")) p.numMesa = root.path("numeroMesa").asInt(0);
            else p.numMesa = root.path("num_mesa").asInt(0);
            p.idMesonero = root.path("id_mesonero").asInt(0);
            if (root.has("mesonero_nombre")) p.mesoneroNombre = root.path("mesonero_nombre").asText("Mesonero");
            p.imprimirComanda = root.path("imprimirComanda").asBoolean(true);

            com.fasterxml.jackson.databind.JsonNode itemsNode = root.path("items");
            if (itemsNode.isArray()) {
                for (com.fasterxml.jackson.databind.JsonNode obj : itemsNode) {
                    int idPlato = obj.has("idPlato") ? obj.path("idPlato").asInt(0) : obj.path("id_plato").asInt(0);
                    ItemComandaDto it = new ItemComandaDto();
                    it.idPlato = idPlato;
                    it.cantidad = obj.path("cantidad").asInt(0);
                    if (obj.has("comentario")) it.notas = obj.path("comentario").asText("");
                    else it.notas = obj.path("notas").asText("");
                    if (obj.has("enviarACocina")) it.enviarACocina = obj.path("enviarACocina").asBoolean(true);
                    else if (obj.has("enviar_cocina")) it.enviarACocina = obj.path("enviar_cocina").asBoolean(true);
                    else it.enviarACocina = obj.path("enviarCocina").asBoolean(true);
                    com.fasterxml.jackson.databind.JsonNode vars = obj.path("idsOpcionesVariantes");
                    if (vars.isArray()) {
                        it.idsOpcionesVariantes = new ArrayList<>();
                        for (com.fasterxml.jackson.databind.JsonNode v : vars) {
                            if (v.canConvertToInt() && v.asInt() > 0) it.idsOpcionesVariantes.add(v.asInt());
                        }
                    }
                    p.items.add(it);
                }
            }
        } catch (Exception ex) {
            LOGGER.log(Level.WARNING, "Error parseando comanda JSON: " + ex.getMessage());
        }
        return p;
    }

    private static int extraerQueryInt(String query, String param) {
        if (query == null || query.isBlank()) return 0;
        for (String pair : query.split("&")) {
            String[] kv = pair.split("=", 2);
            if (kv.length == 2 && kv[0].trim().equalsIgnoreCase(param.trim())) {
                try {
                    return Integer.parseInt(kv[1].replaceAll("[^0-9-]", "").trim());
                } catch (Exception ignored) {
                }
            }
        }
        return 0;
    }

    private static boolean extraerBoolean(String json, String key, boolean defecto) {
        try {
            int idx = json.indexOf("\"" + key + "\"");
            if (idx < 0) return defecto;
            int colon = json.indexOf(":", idx);
            if (colon < 0) return defecto;
            String valor = json.substring(colon + 1).trim().toLowerCase(java.util.Locale.ROOT);
            if (valor.startsWith("false")) return false;
            if (valor.startsWith("true")) return true;
            return defecto;
        } catch (Exception e) {
            return defecto;
        }
    }

    private static int extraerInt(String json, String key) {
        try {
            int idx = json.indexOf("\"" + key + "\"");
            if (idx < 0) return 0;
            int colon = json.indexOf(":", idx);
            int end = json.indexOf(",", colon);
            if (end < 0) end = json.indexOf("}", colon);
            if (end < 0) end = json.length();
            return Integer.parseInt(json.substring(colon + 1, end).replaceAll("[^0-9-]", "").trim());
        } catch (Exception e) {
            return 0;
        }
    }

    private static String extraerString(String json, String key) {
        try {
            int idx = json.indexOf("\"" + key + "\"");
            if (idx < 0) return "";
            int colon = json.indexOf(":", idx);
            int quote1 = json.indexOf("\"", colon);
            if (quote1 < 0) return "";
            int quote2 = json.indexOf("\"", quote1 + 1);
            if (quote2 < 0) return "";
            return json.substring(quote1 + 1, quote2).trim();
        } catch (Exception e) {
            return "";
        }
    }

    public static class ItemComandaDto {
        public int idPlato;
        public int cantidad;
        public String notas = "";
        public boolean enviarACocina = true;
        public List<Integer> idsOpcionesVariantes;
    }

    public static class ComandaPayload {
        public int idSala;
        public int numMesa;
        public int idMesonero;
        public String mesoneroNombre = "Mesonero";
        public boolean imprimirComanda = true;
        public List<ItemComandaDto> items = new ArrayList<>();
    }

    private record RespuestaIdempotente(int codigoStatus, String cuerpoJson, Instant expiraEn) {
        boolean haExpirado() {
            return Instant.now().isAfter(expiraEn);
        }
    }
}
