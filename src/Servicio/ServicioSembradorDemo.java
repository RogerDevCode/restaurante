package Servicio;

import Modelo.DataAccessException;
import infraestructura.PasswordHasher;
import infraestructura.ProveedorConexionJdbc;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.Random;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Sembrador integral e idempotente del entorno Demo 1-Clic:
 * - Matriz completa de permisos por rol (seguridad.rol.*) y bootstrap_inicial_completado=1.
 * - Secreto HMAC para tablets PWA (api_tablets_jwt_secret).
 * - Usuarios activos con hash PBKDF2: Administrador (admin/admin), Cajero (cajero/cajero),
 *   Mesonero (mesonero/mesonero) y Cocina (cocina/cocina).
 * - Mesoneros de sala (6 activos) y clientes venezolanos de ejemplo.
 * - 7 días cerrados de ventas (hasta ayer) con detalle_pedidos, pedido_liquidaciones,
 *   pedido_pagos y cierres_caja TOTAL cuadrados (dejando HOY libre para operar en vivo).
 */
public final class ServicioSembradorDemo {

    private static final Logger LOGGER = Logger.getLogger(ServicioSembradorDemo.class.getName());
    private static final String LOCK_SEED_DEMO = "restaurante_seed_demo_lock";
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    public record ResultadoSiembraDemo(
            int usuariosAsegurados,
            int mesonerosActivos,
            int clientesActivos,
            int pedidosSembrados,
            int cierresSembrados
    ) { }

    private record SalaRow(int id, int mesas) { }
    private record PlatoRow(int id, String nombre, BigDecimal precioUsd, boolean aplicaIva, String monedaBase, boolean incluyeIva) { }
    private record MesoneroRow(int id, String nombre) { }
    private record ClienteRow(String nombre, String documento) { }

    private final ProveedorConexionJdbc conexiones;
    private final PasswordHasher passwordHasher;

    public ServicioSembradorDemo(ProveedorConexionJdbc conexiones) {
        this(conexiones, new PasswordHasher());
    }

    public ServicioSembradorDemo(ProveedorConexionJdbc conexiones, PasswordHasher passwordHasher) {
        this.conexiones = Objects.requireNonNull(conexiones, "El proveedor de conexiones es obligatorio.");
        this.passwordHasher = Objects.requireNonNull(passwordHasher, "El hasher de contraseñas es obligatorio.");
    }

    public ResultadoSiembraDemo sembrar(boolean resetearClavesExistentes) {
        new ConfiguracionAccesosServicio().asegurarMatrizPredeterminada();

        try (Connection con = conexiones.getConnection()) {
            adquirirBloqueo(con);
            try {
                boolean autoCommitPrevio = con.getAutoCommit();
                con.setAutoCommit(false);
                try {
                    asegurarClavesConfiguracionDemo(con);
                    int usuariosAsegurados = asegurarUsuariosDemo(con, resetearClavesExistentes);
                    int mesonerosActivos = asegurarMesonerosDemo(con);
                    int clientesActivos = asegurarClientesDemo(con);
                    asegurarCatalogoDemo(con);
                    int[] ventas = sembrarSieteDiasVentasCerradas(con);

                    con.commit();
                    ResultadoSiembraDemo res = new ResultadoSiembraDemo(
                            usuariosAsegurados, mesonerosActivos, clientesActivos, ventas[0], ventas[1]);
                    LOGGER.info(() -> "Entorno Demo 1-Clic preparado: usuarios=" + res.usuariosAsegurados()
                            + ", mesoneros=" + res.mesonerosActivos()
                            + ", clientes=" + res.clientesActivos()
                            + ", pedidos=" + res.pedidosSembrados()
                            + ", cierres=" + res.cierresSembrados());
                    return res;
                } catch (SQLException | RuntimeException ex) {
                    try {
                        con.rollback();
                    } catch (SQLException rb) {
                        ex.addSuppressed(rb);
                    }
                    throw new DataAccessException("Falló la siembra del entorno Demo: " + ex.getMessage(), ex);
                } finally {
                    try {
                        con.setAutoCommit(autoCommitPrevio);
                    } catch (SQLException ignored) {
                    }
                }
            } finally {
                liberarBloqueo(con);
            }
        } catch (SQLException ex) {
            throw new DataAccessException("Error de conexión durante la siembra Demo: " + ex.getMessage(), ex);
        }
    }

    private void asegurarClavesConfiguracionDemo(Connection con) throws SQLException {
        upsertConfigSistema(con, "bootstrap_inicial_completado", "1",
                "Indica si se ha completado el asistente de bootstrap inicial");

        String secretActual = leerTextoConfig(con, "api_tablets_jwt_secret");
        if (secretActual == null || !secretActual.trim().matches("^[0-9a-fA-F]{64}$")) {
            byte[] keyBytes = new byte[32];
            SECURE_RANDOM.nextBytes(keyBytes);
            upsertConfigSistema(con, "api_tablets_jwt_secret", HexFormat.of().formatHex(keyBytes),
                    "Secreto HMAC-SHA256 para sesiones PWA de mesoneros");
        }
    }

    private int asegurarUsuariosDemo(Connection con, boolean resetearClavesExistentes) throws SQLException {
        int asegurados = 0;
        asegurados += asegurarUsuario(con, "Administrador", "admin", "admin", "Administrador", resetearClavesExistentes);
        asegurados += asegurarUsuario(con, "Cajero Principal", "cajero", "cajero", "Cajero", resetearClavesExistentes);
        asegurados += asegurarUsuario(con, "Mesonero Principal", "mesonero", "mesonero", "Mesonero", resetearClavesExistentes);
        asegurados += asegurarUsuario(con, "Cocina Principal", "cocina", "cocina", "Cocinero", resetearClavesExistentes);
        return asegurados;
    }

    private int asegurarUsuario(Connection con, String nombre, String correo, String clavePlana,
                                String rol, boolean resetearClaveSiActivo) throws SQLException {
        Integer idExistente = null;
        String passActual = null;
        int activoActual = 0;
        try (PreparedStatement ps = con.prepareStatement(
                "SELECT id, pass, activo FROM usuarios WHERE correo = ? OR LOWER(TRIM(nombre)) = LOWER(TRIM(?)) ORDER BY (correo = ?) DESC, id ASC LIMIT 1 FOR UPDATE")) {
            ps.setString(1, correo);
            ps.setString(2, nombre);
            ps.setString(3, correo);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    idExistente = rs.getInt("id");
                    passActual = rs.getString("pass");
                    activoActual = rs.getInt("activo");
                }
            }
        }

        boolean bloqueadoBootstrap = passActual == null
                || passActual.isBlank()
                || passActual.contains("BLOQUEADO_BOOTSTRAP")
                || activoActual == 0;

        if (idExistente == null) {
            String hash = passwordHasher.hash(clavePlana.toCharArray());
            try (PreparedStatement psIns = con.prepareStatement(
                    "INSERT INTO usuarios (nombre, correo, pass, rol, activo) VALUES (?, ?, ?, ?, 1)")) {
                psIns.setString(1, nombre);
                psIns.setString(2, correo);
                psIns.setString(3, hash);
                psIns.setString(4, rol);
                psIns.executeUpdate();
            }
            return 1;
        }

        if (bloqueadoBootstrap || resetearClaveSiActivo) {
            String hash = passwordHasher.hash(clavePlana.toCharArray());
            try (PreparedStatement psUpd = con.prepareStatement(
                    "UPDATE usuarios SET nombre = ?, correo = ?, pass = ?, rol = ?, activo = 1 WHERE id = ?")) {
                psUpd.setString(1, nombre);
                psUpd.setString(2, correo);
                psUpd.setString(3, hash);
                psUpd.setString(4, rol);
                psUpd.setInt(5, idExistente);
                psUpd.executeUpdate();
            }
            try (PreparedStatement psDelLock = con.prepareStatement("DELETE FROM login_intentos WHERE usuario_id = ?")) {
                psDelLock.setInt(1, idExistente);
                psDelLock.executeUpdate();
            }
            return 1;
        }
        return 0;
    }

    private int asegurarMesonerosDemo(Connection con) throws SQLException {
        int activos = contarMesonerosActivos(con);
        if (activos > 0) {
            return activos;
        }
        String[][] semilla = {
                {"Juan Pérez", "V-20111222", "0414-1112233"},
                {"Luis García", "V-21555666", "0412-7778899"},
                {"Pedro Sánchez", "V-18777888", "0424-5556677"},
                {"Ana Martínez", "V-18987654", "0424-4445566"},
                {"Carmen Ruiz", "V-17666777", "0416-0001122"},
                {"Lucía Fernández", "V-19888777", "0414-3334455"}
        };
        try (PreparedStatement ps = con.prepareStatement(
                "INSERT INTO mesoneros (nombre_completo, cedula, telefono, activo, eliminado) VALUES (?, ?, ?, 1, 0)")) {
            for (String[] m : semilla) {
                ps.setString(1, m[0]);
                ps.setString(2, m[1]);
                ps.setString(3, m[2]);
                ps.addBatch();
            }
            ps.executeBatch();
        }
        return contarMesonerosActivos(con);
    }

    private int asegurarClientesDemo(Connection con) throws SQLException {
        String[][] clientesDemo = {
                {"V-00000000", "Consumidor Final", null, null},
                {"V-14523890", "María Fernanda Gómez", "0414-2345678", "Altamira, Caracas"},
                {"J-31445566-8", "Inversiones El Ávila C.A.", "0212-2654321", "Chacao, Caracas"},
                {"V-18902341", "Carlos Eduardo Rivas", "0412-9876543", "Las Mercedes, Caracas"},
                {"J-40229911-2", "Comercializadora Orinoco S.A.", "0212-9911223", "La Castellana, Caracas"},
                {"V-22671094", "Valentina Morales", "0424-3344556", "Los Palos Grandes, Caracas"}
        };
        try (PreparedStatement ps = con.prepareStatement(
                "INSERT INTO clientes (documento, nombre, telefono, direccion) VALUES (?, ?, ?, ?) "
                        + "ON DUPLICATE KEY UPDATE nombre = VALUES(nombre)")) {
            for (String[] c : clientesDemo) {
                ps.setString(1, c[0]);
                ps.setString(2, c[1]);
                if (c[2] != null) ps.setString(3, c[2]); else ps.setNull(3, Types.VARCHAR);
                if (c[3] != null) ps.setString(4, c[3]); else ps.setNull(4, Types.VARCHAR);
                ps.addBatch();
            }
            ps.executeBatch();
        }
        try (PreparedStatement psCnt = con.prepareStatement("SELECT COUNT(*) FROM clientes");
             ResultSet rs = psCnt.executeQuery()) {
            return rs.next() ? rs.getInt(1) : 0;
        }
    }

    /**
     * Catálogo mínimo demo solo si la BD está vacía (BD.sql limpio: 0 salas,
     * 0 platos). Sin esto, el instalador 1-Clic Demo abortaba en PASO5 con
     * "debe contener salas y platos activos" tras importar la BD limpia.
     * Mismas salas de BD-con-platos.sql; platos con precio USD coherente.
     */
    private void asegurarCatalogoDemo(Connection con) throws SQLException {
        if (leerSalas(con).isEmpty()) {
            LOGGER.info("Sin salas en la BD: sembrando catalogo demo minimo (¿se importo BD-con-platos.sql?).");
            String[][] salasDemo = {
                    {"SALON PRINCIPAL", "15", "SALON"},
                    {"TERRAZA", "10", "SALON"},
                    {"SALON VIP", "6", "SALON"},
                    {"BARRA", "8", "BARRA"}
            };
            try (PreparedStatement ps = con.prepareStatement(
                    "INSERT INTO salas (nombre, mesas, tipo) VALUES (?, ?, ?)")) {
                for (String[] s : salasDemo) {
                    ps.setString(1, s[0]);
                    ps.setInt(2, Integer.parseInt(s[1]));
                    ps.setString(3, s[2]);
                    ps.addBatch();
                }
                ps.executeBatch();
            }
        }
        if (leerPlatosActivos(con).isEmpty()) {
            LOGGER.info("Sin platos activos en la BD: sembrando catalogo demo minimo.");
            BigDecimal tasa = leerDecimalConfig(con, "tasa_dolar", new BigDecimal("1014.0000"))
                    .setScale(4, RoundingMode.HALF_UP);
            // nombre, precio_usd, aplica_iva (1 = gravado, 0 = exento)
            String[][] platosDemo = {
                    {"POLLO ASADO", "45.00", "1"},
                    {"LOMO SALTADO", "32.50", "1"},
                    {"PARRILLA MIXTA", "55.00", "1"},
                    {"ARROZ CON POLLO", "10.00", "1"},
                    {"PABELLON CRIOLLO", "16.00", "1"},
                    {"AREPA REINA PEPIADA", "12.00", "1"},
                    {"EMPANADAS (3 UND)", "9.00", "1"},
                    {"ENSALADA CESAR", "14.00", "0"},
                    {"SOPA DEL DIA", "8.00", "0"},
                    {"GASEOSA COCA COLA 1.5 LITROS", "8.00", "1"},
                    {"CERVEZA", "8.00", "1"},
                    {"CAFE NEGRO", "3.00", "0"},
                    {"QUESILLO", "8.00", "1"},
                    {"Pizza Margarita", "3.50", "1"}
            };
            try (PreparedStatement ps = con.prepareStatement(
                    "INSERT INTO platos (nombre, precio, moneda_base, precio_usd, precio_ves, "
                            + "precio_clasificado, precio_incluye_iva, fecha, activo, aplica_iva) "
                            + "VALUES (?, ?, 'USD', ?, ?, 1, ?, CURRENT_DATE(), 1, ?)")) {
                for (String[] p : platosDemo) {
                    BigDecimal precioUsd = new BigDecimal(p[1]);
                    boolean aplicaIva = "1".equals(p[2]);
                    ps.setString(1, p[0]);
                    ps.setBigDecimal(2, precioUsd);
                    ps.setBigDecimal(3, precioUsd);
                    ps.setBigDecimal(4, precioUsd.multiply(tasa).setScale(2, RoundingMode.HALF_UP));
                    // precio_incluye_iva=0 intencional (precio sin IVA, como BD-con-platos.sql):
                    // el IVA de la venta demo se deriva de aplica_iva, no de este flag.
                    ps.setInt(5, 0);
                    ps.setInt(6, aplicaIva ? 1 : 0);
                    ps.addBatch();
                }
                ps.executeBatch();
            }
        }
    }

    private int[] sembrarSieteDiasVentasCerradas(Connection con) throws SQLException {
        BigDecimal tasa = leerDecimalConfig(con, "tasa_dolar", new BigDecimal("1014.0000")).setScale(4, RoundingMode.HALF_UP);
        BigDecimal ivaPct = leerDecimalConfig(con, "iva_porcentaje", new BigDecimal("16.00")).setScale(2, RoundingMode.HALF_UP);

        List<SalaRow> salas = leerSalas(con);
        List<PlatoRow> platos = leerPlatosActivos(con);
        List<MesoneroRow> mesoneros = leerMesonerosActivos(con);
        List<ClienteRow> clientes = leerClientes(con);
        if (salas.isEmpty() || platos.isEmpty()) {
            throw new IllegalStateException("La base de datos debe contener salas y platos activos antes de sembrar ventas demo.");
        }

        String[] metodos = {"EFECTIVO_USD", "EFECTIVO_BS", "PAGO_MOVIL", "TRANSFERENCIA", "TARJETA", "CASHEA"};
        Random rnd = new Random(20261209L);
        LocalDate hoy = LocalDate.now();
        int pedidosCreados = 0;
        int cierresCreados = 0;

        String sqlExisteCierre = "SELECT COUNT(*) FROM cierres_caja WHERE tipo = 'TOTAL' AND fecha_jornada = ?";
        String sqlInsPedido = """
                INSERT INTO pedidos (id_sala, num_mesa, tipo_pedido, fecha, total, estado, usuario, cerrada_en,
                    version_precio, subtotal, iva_porcentaje, iva_monto, tasa_cambio, tasa_es_estimada,
                    subtotal_bs, iva_bs, total_bs, cliente_nombre, cliente_documento, metodo_pago,
                    efectivo_bs, efectivo_usd, id_mesonero, mesonero_nombre)
                VALUES (?, ?, 'MESA', ?, ?, 'FINALIZADO', 'Administrador', ?, 1, ?, ?, ?, ?, 0, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        String sqlUpdNumControl = "UPDATE pedidos SET numero_control = ? WHERE id = ?";
        String sqlInsDet = """
                INSERT INTO detalle_pedidos (nombre, precio, id_plato, moneda_base, precio_incluye_iva,
                    iva_porcentaje, cantidad, comentario, id_pedido, aplica_iva)
                VALUES (?, ?, ?, ?, ?, ?, ?, '', ?, ?)
                """;
        String sqlInsLiq = """
                INSERT INTO pedido_liquidaciones (id_pedido, version_precio, saldo_restante_ves, aplicado_ves,
                    aplicado_usd, tasa_cambio, ajuste_cambio_bs, diferencia_usd, version_regla, actor, idempotency_key)
                VALUES (?, 1, 0.00, ?, ?, ?, 0.00, 0.00, 'DEMO_V1', 'Administrador', ?)
                """;
        String sqlInsPago = """
                INSERT INTO pedido_pagos (id_pedido, metodo_pago, moneda, monto, tasa_cambio, monto_bs, monto_usd,
                    monto_recibido, monto_aplicado, cambio_devuelto, es_legado, id_liquidacion, idempotency_key)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 0.00, 0, ?, ?)
                """;
        String sqlInsCierre = """
                INSERT INTO cierres_caja (tipo, fecha_jornada, fecha_hora_emision, usuario_emisor,
                    total_ventas_usd, total_ventas_bs,
                    efectivo_esperado_bs, efectivo_declarado_bs, diferencia_bs, estado_conciliacion_bs,
                    efectivo_esperado_usd, efectivo_declarado_usd, diferencia_usd, estado_conciliacion_usd,
                    tasa_cambio, idempotency_key)
                VALUES ('TOTAL', ?, ?, 'Administrador', ?, ?, ?, ?, 0.00, 'CUADRADO', ?, ?, 0.00, 'CUADRADO', ?, ?)
                """;

        for (int off = 7; off >= 1; off--) {
            LocalDate dia = hoy.minusDays(off);
            try (PreparedStatement psCheck = con.prepareStatement(sqlExisteCierre)) {
                psCheck.setDate(1, java.sql.Date.valueOf(dia));
                try (ResultSet rs = psCheck.executeQuery()) {
                    if (rs.next() && rs.getInt(1) > 0) {
                        continue;
                    }
                }
            }

            BigDecimal diaTotalUsd = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
            BigDecimal diaTotalBs = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
            BigDecimal diaEfUsd = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
            BigDecimal diaEfBs = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

            int cantidadPedidosDia = 12 + rnd.nextInt(7);
            for (int k = 0; k < cantidadPedidosDia; k++) {
                SalaRow sala = salas.get(rnd.nextInt(salas.size()));
                int mesa = 1 + rnd.nextInt(Math.max(1, sala.mesas()));
                int hora = 11 + rnd.nextInt(11);
                int min = (k * 4 + rnd.nextInt(4)) % 60;
                LocalDateTime fechaPed = LocalDateTime.of(dia, LocalTime.of(hora, min, 0));
                Timestamp tsPed = Timestamp.valueOf(fechaPed);

                int numLineas = 1 + rnd.nextInt(4);
                List<PlatoRow> elegidos = new ArrayList<>(numLineas);
                List<Integer> cantidades = new ArrayList<>(numLineas);
                BigDecimal baseGravada = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
                BigDecimal baseExenta = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

                for (int i = 0; i < numLineas; i++) {
                    PlatoRow p = platos.get(rnd.nextInt(platos.size()));
                    int qty = 1 + rnd.nextInt(2);
                    elegidos.add(p);
                    cantidades.add(qty);
                    BigDecimal subLinea = p.precioUsd().multiply(BigDecimal.valueOf(qty)).setScale(2, RoundingMode.HALF_UP);
                    if (p.aplicaIva()) {
                        baseGravada = baseGravada.add(subLinea);
                    } else {
                        baseExenta = baseExenta.add(subLinea);
                    }
                }

                BigDecimal subtotalUsd = baseGravada.add(baseExenta).setScale(2, RoundingMode.HALF_UP);
                BigDecimal ivaUsd = baseGravada.multiply(ivaPct).divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP);
                BigDecimal totalUsd = subtotalUsd.add(ivaUsd).setScale(2, RoundingMode.HALF_UP);
                BigDecimal subtotalBs = subtotalUsd.multiply(tasa).setScale(2, RoundingMode.HALF_UP);
                BigDecimal ivaBs = ivaUsd.multiply(tasa).setScale(2, RoundingMode.HALF_UP);
                BigDecimal totalBs = subtotalBs.add(ivaBs).setScale(2, RoundingMode.HALF_UP);

                ClienteRow cli = clientes.isEmpty()
                        ? new ClienteRow("Consumidor Final", "V-00000000")
                        : clientes.get(rnd.nextInt(clientes.size()));
                MesoneroRow mes = mesoneros.isEmpty() ? null : mesoneros.get(rnd.nextInt(mesoneros.size()));
                String metodo = metodos[rnd.nextInt(metodos.length)];
                String monedaPago = "EFECTIVO_USD".equals(metodo) ? "USD" : "VES";
                BigDecimal montoMoneda = "USD".equals(monedaPago) ? totalUsd : totalBs;

                int idPedido;
                try (PreparedStatement ps = con.prepareStatement(sqlInsPedido, Statement.RETURN_GENERATED_KEYS)) {
                    ps.setInt(1, sala.id());
                    ps.setInt(2, mesa);
                    ps.setTimestamp(3, tsPed);
                    ps.setBigDecimal(4, totalUsd);
                    ps.setTimestamp(5, tsPed);
                    ps.setBigDecimal(6, subtotalUsd);
                    ps.setBigDecimal(7, ivaPct);
                    ps.setBigDecimal(8, ivaUsd);
                    ps.setBigDecimal(9, tasa);
                    ps.setBigDecimal(10, subtotalBs);
                    ps.setBigDecimal(11, ivaBs);
                    ps.setBigDecimal(12, totalBs);
                    ps.setString(13, cli.nombre());
                    ps.setString(14, cli.documento());
                    ps.setString(15, metodo);
                    ps.setBigDecimal(16, "EFECTIVO_BS".equals(metodo) ? totalBs : BigDecimal.ZERO.setScale(2));
                    ps.setBigDecimal(17, "EFECTIVO_USD".equals(metodo) ? totalUsd : BigDecimal.ZERO.setScale(2));
                    if (mes != null) {
                        ps.setInt(18, mes.id());
                        ps.setString(19, mes.nombre());
                    } else {
                        ps.setNull(18, Types.INTEGER);
                        ps.setNull(19, Types.VARCHAR);
                    }
                    ps.executeUpdate();
                    try (ResultSet keys = ps.getGeneratedKeys()) {
                        keys.next();
                        idPedido = keys.getInt(1);
                    }
                }

                try (PreparedStatement psCtrl = con.prepareStatement(sqlUpdNumControl)) {
                    psCtrl.setString(1, String.format("00-%08d", idPedido));
                    psCtrl.setInt(2, idPedido);
                    psCtrl.executeUpdate();
                }

                try (PreparedStatement psDet = con.prepareStatement(sqlInsDet)) {
                    for (int i = 0; i < elegidos.size(); i++) {
                        PlatoRow p = elegidos.get(i);
                        psDet.setString(1, p.nombre());
                        psDet.setBigDecimal(2, p.precioUsd());
                        psDet.setInt(3, p.id());
                        psDet.setString(4, p.monedaBase());
                        psDet.setInt(5, (p.aplicaIva() && p.incluyeIva()) ? 1 : 0);
                        psDet.setBigDecimal(6, p.aplicaIva() ? ivaPct : BigDecimal.ZERO.setScale(2));
                        psDet.setInt(7, cantidades.get(i));
                        psDet.setInt(8, idPedido);
                        psDet.setInt(9, p.aplicaIva() ? 1 : 0);
                        psDet.addBatch();
                    }
                    psDet.executeBatch();
                }

                long idLiquidacion;
                String idemBase = UUID.nameUUIDFromBytes(("demo-liq-" + dia + "-" + idPedido).getBytes()).toString();
                try (PreparedStatement psLiq = con.prepareStatement(sqlInsLiq, Statement.RETURN_GENERATED_KEYS)) {
                    psLiq.setInt(1, idPedido);
                    psLiq.setBigDecimal(2, totalBs);
                    psLiq.setBigDecimal(3, totalUsd);
                    psLiq.setBigDecimal(4, tasa);
                    psLiq.setString(5, idemBase);
                    psLiq.executeUpdate();
                    try (ResultSet keys = psLiq.getGeneratedKeys()) {
                        keys.next();
                        idLiquidacion = keys.getLong(1);
                    }
                }

                String idemPago = UUID.nameUUIDFromBytes(("demo-pago-" + dia + "-" + idPedido).getBytes()).toString();
                try (PreparedStatement psPago = con.prepareStatement(sqlInsPago)) {
                    psPago.setInt(1, idPedido);
                    psPago.setString(2, metodo);
                    psPago.setString(3, monedaPago);
                    psPago.setBigDecimal(4, montoMoneda);
                    psPago.setBigDecimal(5, tasa);
                    psPago.setBigDecimal(6, totalBs);
                    psPago.setBigDecimal(7, totalUsd);
                    psPago.setBigDecimal(8, montoMoneda);
                    psPago.setBigDecimal(9, montoMoneda);
                    psPago.setLong(10, idLiquidacion);
                    psPago.setString(11, idemPago);
                    psPago.executeUpdate();
                }

                diaTotalUsd = diaTotalUsd.add(totalUsd);
                diaTotalBs = diaTotalBs.add(totalBs);
                if ("EFECTIVO_USD".equals(metodo)) {
                    diaEfUsd = diaEfUsd.add(totalUsd);
                } else if ("EFECTIVO_BS".equals(metodo)) {
                    diaEfBs = diaEfBs.add(totalBs);
                }
                pedidosCreados++;
            }

            String idemCierre = UUID.nameUUIDFromBytes(("demo-cierre-z-" + dia).getBytes()).toString();
            try (PreparedStatement psC = con.prepareStatement(sqlInsCierre)) {
                psC.setDate(1, java.sql.Date.valueOf(dia));
                psC.setTimestamp(2, Timestamp.valueOf(LocalDateTime.of(dia, LocalTime.of(22, 45, 0))));
                psC.setBigDecimal(3, diaTotalUsd);
                psC.setBigDecimal(4, diaTotalBs);
                psC.setBigDecimal(5, diaEfBs);
                psC.setBigDecimal(6, diaEfBs);
                psC.setBigDecimal(7, diaEfUsd);
                psC.setBigDecimal(8, diaEfUsd);
                psC.setBigDecimal(9, tasa);
                psC.setString(10, idemCierre);
                psC.executeUpdate();
            }
            cierresCreados++;
        }

        return new int[]{pedidosCreados, cierresCreados};
    }

    private static void upsertConfigSistema(Connection con, String clave, String valor, String descripcion) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement(
                "INSERT INTO configuracion_sistema (clave, valor, descripcion) VALUES (?, ?, ?) "
                        + "ON DUPLICATE KEY UPDATE valor = VALUES(valor)")) {
            ps.setString(1, clave);
            ps.setString(2, valor);
            ps.setString(3, descripcion);
            ps.executeUpdate();
        }
    }

    private static String leerTextoConfig(Connection con, String clave) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement("SELECT valor FROM configuracion_sistema WHERE clave = ?")) {
            ps.setString(1, clave);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        }
    }

    private static BigDecimal leerDecimalConfig(Connection con, String clave, BigDecimal defecto) throws SQLException {
        String v = leerTextoConfig(con, clave);
        if (v != null && !v.isBlank()) {
            try {
                return new BigDecimal(v.trim().replace(",", "."));
            } catch (NumberFormatException ignored) {
            }
        }
        return defecto;
    }

    private static int contarMesonerosActivos(Connection con) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement("SELECT COUNT(*) FROM mesoneros WHERE activo = 1 AND eliminado = 0");
             ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getInt(1) : 0;
        }
    }

    private static List<SalaRow> leerSalas(Connection con) throws SQLException {
        List<SalaRow> list = new ArrayList<>();
        try (PreparedStatement ps = con.prepareStatement("SELECT id, mesas FROM salas ORDER BY id ASC");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(new SalaRow(rs.getInt("id"), rs.getInt("mesas")));
            }
        }
        return list;
    }

    private static List<PlatoRow> leerPlatosActivos(Connection con) throws SQLException {
        List<PlatoRow> list = new ArrayList<>();
        String sql = "SELECT id, nombre, COALESCE(NULLIF(precio_usd, 0), precio) AS p_usd, aplica_iva, "
                + "COALESCE(moneda_base, 'USD') AS mon, COALESCE(precio_incluye_iva, 0) AS inc_iva "
                + "FROM platos WHERE activo = 1 LIMIT 80";
        try (PreparedStatement ps = con.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                BigDecimal p = rs.getBigDecimal("p_usd");
                if (p != null && p.compareTo(BigDecimal.ZERO) > 0) {
                    list.add(new PlatoRow(
                            rs.getInt("id"),
                            rs.getString("nombre"),
                            p.setScale(2, RoundingMode.HALF_UP),
                            rs.getInt("aplica_iva") == 1,
                            rs.getString("mon"),
                            rs.getInt("inc_iva") == 1));
                }
            }
        }
        return list;
    }

    private static List<MesoneroRow> leerMesonerosActivos(Connection con) throws SQLException {
        List<MesoneroRow> list = new ArrayList<>();
        try (PreparedStatement ps = con.prepareStatement(
                "SELECT id, nombre_completo FROM mesoneros WHERE activo = 1 AND eliminado = 0 ORDER BY id ASC");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(new MesoneroRow(rs.getInt(1), rs.getString(2)));
            }
        }
        return list;
    }

    private static List<ClienteRow> leerClientes(Connection con) throws SQLException {
        List<ClienteRow> list = new ArrayList<>();
        try (PreparedStatement ps = con.prepareStatement("SELECT nombre, documento FROM clientes ORDER BY id ASC LIMIT 30");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(new ClienteRow(rs.getString(1), rs.getString(2)));
            }
        }
        return list;
    }

    private static void adquirirBloqueo(Connection con) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement("SELECT GET_LOCK(?, 15)")) {
            ps.setString(1, LOCK_SEED_DEMO);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next() || rs.getInt(1) != 1) {
                    throw new SQLException("No se pudo adquirir el bloqueo de concurrencia (" + LOCK_SEED_DEMO + ").");
                }
            }
        }
    }

    private static void liberarBloqueo(Connection con) {
        try (PreparedStatement ps = con.prepareStatement("SELECT RELEASE_LOCK(?)")) {
            ps.setString(1, LOCK_SEED_DEMO);
            ps.executeQuery();
        } catch (Exception ex) {
            LOGGER.warning("No se pudo liberar el bloqueo de siembra demo: " + ex.getMessage());
        }
    }
}
