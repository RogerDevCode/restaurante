package com.restaurante.backend.pedidos;

import com.mysql.cj.jdbc.MysqlDataSource;
import com.restaurante.shared.dto.ItemComandaDto;
import com.restaurante.shared.dto.SolicitudAjustarComandaDto;
import com.restaurante.shared.dto.SolicitudComandaDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Matriz combinatoria IT del ajuste de comanda tras el fix D1/R1/R3/R4 + R2:
 * ciclo de vida sobre un mismo pedido alternando no-ops y cambios reales
 * (comentario caso/espacios/doble-espacio, toggle cocina, cantidades,
 * split de líneas), versionado stale, replay idempotente con la misma
 * clave, pedidos sin marcha o solo BASE_LEGADA, variantes con ids y
 * vaciado parcial de la cuenta. Todo contra MySQL efímero 3307.
 */
class RepositorioPedidosJdbcAjusteCombinatorioIT {

    private static MysqlDataSource dataSourceIntegracion() {
        String url = System.getProperty("DB_URL",
                "jdbc:mysql://127.0.0.1:3307/restaurante_test?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC");
        assertThat(url).matches("jdbc:mysql://127\\.0\\.0\\.1:3307/restaurante_test(?:\\?.*)?");
        MysqlDataSource ds = new MysqlDataSource();
        ds.setURL(url);
        ds.setUser(System.getProperty("DB_USER", "restaurante_test_app"));
        ds.setPassword(System.getProperty("DB_PASSWORD", "test_only_app_password"));
        return ds;
    }

    private record Foto(int version, int marchas, int auditoriaAjuste, int inventario, List<String> detalles) {}

    private static Foto foto(MysqlDataSource ds, int idPedido) throws Exception {
        try (Connection con = ds.getConnection()) {
            int version = contar(con, "SELECT version_precio FROM pedidos WHERE id=?", idPedido);
            int marchas = contar(con, "SELECT COUNT(*) FROM comandas_marchas WHERE id_pedido=?", idPedido);
            int auditoria = contar(con,
                    "SELECT COUNT(*) FROM auditoria_pedidos WHERE id_pedido=? AND accion='AJUSTE_COMANDA'", idPedido);
            int inventario = contar(con,
                    "SELECT COUNT(*) FROM inventario_movimientos WHERE referencia_pedido_id=?", idPedido);
            List<String> detalles = new ArrayList<>();
            try (PreparedStatement ps = con.prepareStatement(
                    "SELECT id,id_plato,cantidad,comentario,COALESCE(enviar_cocina,1),COALESCE(variantes,'') "
                            + "FROM detalle_pedidos WHERE id_pedido=? ORDER BY id")) {
                ps.setInt(1, idPedido);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        detalles.add(rs.getInt(1) + "|" + rs.getInt(2) + "|" + rs.getInt(3) + "|"
                                + rs.getString(4) + "|" + rs.getInt(5) + "|" + rs.getString(6));
                    }
                }
            }
            return new Foto(version, marchas, auditoria, inventario, detalles);
        }
    }

    private static int contar(Connection con, String sql, int idPedido) throws Exception {
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, idPedido);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    private static List<String> accionesMarcha(MysqlDataSource ds, int idPedido) throws Exception {
        List<String> acciones = new ArrayList<>();
        try (Connection con = ds.getConnection();
             PreparedStatement ps = con.prepareStatement(
                     "SELECT CONCAT(md.accion,':',md.cantidad) FROM comandas_marchas_detalle md "
                             + "JOIN comandas_marchas m ON m.id=md.id_marcha WHERE m.id_pedido=? ORDER BY md.id")) {
            ps.setInt(1, idPedido);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) acciones.add(rs.getString(1));
            }
        }
        return acciones;
    }

    private static int crearSala(MysqlDataSource ds) throws Exception {
        try (Connection con = ds.getConnection();
             PreparedStatement ps = con.prepareStatement(
                     "INSERT INTO salas(nombre,mesas,tipo) VALUES(?,4,'SALON')", Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, "AjusteCombinatorio " + UUID.randomUUID());
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) { rs.next(); return rs.getInt(1); }
        }
    }

    /** Primeros N platos clasificados; prefiere uno con control de stock si existe. */
    private static List<Integer> platosClasificados(MysqlDataSource ds, int cantidad) throws Exception {
        try (Connection con = ds.getConnection()) {
            List<Integer> ids = new ArrayList<>();
            try (PreparedStatement ps = con.prepareStatement(
                    "SELECT id FROM platos WHERE activo=1 AND precio_clasificado=1 AND controla_stock=1 ORDER BY id LIMIT ?");
                 ResultSet rs = ejecutarConLimite(ps, cantidad)) {
                while (rs.next()) ids.add(rs.getInt(1));
            }
            if (ids.size() < cantidad) {
                try (PreparedStatement ps = con.prepareStatement(
                        "SELECT id FROM platos WHERE activo=1 AND precio_clasificado=1 ORDER BY id LIMIT ?");
                     ResultSet rs = ejecutarConLimite(ps, cantidad)) {
                    while (rs.next() && ids.size() < cantidad) {
                        int id = rs.getInt(1);
                        if (!ids.contains(id)) ids.add(id);
                    }
                }
            }
            assertThat(ids).as("platos clasificados del fixture").hasSize(cantidad);
            return ids;
        }
    }

    private static ResultSet ejecutarConLimite(PreparedStatement ps, int limite) throws SQLException {
        ps.setInt(1, limite);
        return ps.executeQuery();
    }

    private static SolicitudAjustarComandaDto ajuste(int version, List<ItemComandaDto> items) {
        return new SolicitudAjustarComandaDto(version, "matriz combinatoria", items, true);
    }

    @Test
    void cicloDeVidaNoOpYRealesSobreElMismoPedido() throws Exception {
        MysqlDataSource ds = dataSourceIntegracion();
        var repo = new RepositorioPedidosJdbc(ds);
        int sala = crearSala(ds);
        int plato = platosClasificados(ds, 1).get(0);

        var inicial = repo.registrarComanda(new SolicitudComandaDto(sala, 1,
                List.of(new ItemComandaDto(plato, 2, "sin cebolla")), 0, true),
                UUID.randomUUID().toString(), "it", null);
        int pedido = inicial.idPedido();
        assertThat(inicial.versionPedido()).isEqualTo(1);
        Foto base = foto(ds, pedido);
        assertThat(base.marchas()).isEqualTo(1);
        assertThat(base.auditoriaAjuste()).isZero();

        // (a) Idéntico con clave nueva: repetida, foto intacta (ids de detalle incluidos).
        var rIdentico = repo.ajustarComanda(pedido,
                ajuste(1, List.of(new ItemComandaDto(plato, 2, "sin cebolla"))),
                UUID.randomUUID().toString(), "it", null);
        assertThat(rIdentico.repetida()).isTrue();
        assertThat(rIdentico.versionPedido()).isEqualTo(1);
        assertThat(rIdentico.idMarcha()).isEqualTo(inicial.idMarcha());
        assertThat(foto(ds, pedido)).isEqualTo(base);

        // (b) Split x1+x1 y comentario solo caso/espacios laterales: no-op R1/R2.
        var rSplit = repo.ajustarComanda(pedido,
                ajuste(1, List.of(new ItemComandaDto(plato, 1, " SIN CEBOLLA "),
                        new ItemComandaDto(plato, 1, "Sin Cebolla"))),
                UUID.randomUUID().toString(), "it", null);
        assertThat(rSplit.repetida()).isTrue();
        assertThat(rSplit.versionPedido()).isEqualTo(1);
        assertThat(foto(ds, pedido)).as("no-op no reescribe ni el comentario").isEqualTo(base);

        // (c) Doble espacio INTERNO: cambio real (ensucia, pero no es el mismo destino).
        var rDobleEspacio = repo.ajustarComanda(pedido,
                ajuste(1, List.of(new ItemComandaDto(plato, 2, "sin  cebolla"))),
                UUID.randomUUID().toString(), "it", null);
        assertThat(rDobleEspacio.repetida()).isFalse();
        assertThat(rDobleEspacio.versionPedido()).isEqualTo(2);
        assertThat(foto(ds, pedido).marchas()).isEqualTo(2);
        assertThat(foto(ds, pedido).auditoriaAjuste()).isEqualTo(1);

        // (d) Toggle cocina true→false conservando la nota vigente: RETIRAR x2.
        var rToggleOff = repo.ajustarComanda(pedido,
                ajuste(2, List.of(new ItemComandaDto(plato, 2, "sin  cebolla", List.of(), false))),
                UUID.randomUUID().toString(), "it", null);
        assertThat(rToggleOff.repetida()).isFalse();
        assertThat(rToggleOff.versionPedido()).isEqualTo(3);
        assertThat(accionesMarcha(ds, pedido)).contains("RETIRAR:2");

        // (e) Toggle cocina false→true: PREPARAR x2.
        var rToggleOn = repo.ajustarComanda(pedido,
                ajuste(3, List.of(new ItemComandaDto(plato, 2, "sin  cebolla", List.of(), true))),
                UUID.randomUUID().toString(), "it", null);
        assertThat(rToggleOn.repetida()).isFalse();
        assertThat(rToggleOn.versionPedido()).isEqualTo(4);
        assertThat(accionesMarcha(ds, pedido)).contains("PREPARAR:2");

        // (f) Cantidad +1 luego −2: movimientos exactos y versión por ajuste.
        var rSube = repo.ajustarComanda(pedido,
                ajuste(4, List.of(new ItemComandaDto(plato, 3, "sin  cebolla"))),
                UUID.randomUUID().toString(), "it", null);
        assertThat(rSube.versionPedido()).isEqualTo(5);
        var rBaja = repo.ajustarComanda(pedido,
                ajuste(5, List.of(new ItemComandaDto(plato, 1, "sin  cebolla"))),
                UUID.randomUUID().toString(), "it", null);
        assertThat(rBaja.versionPedido()).isEqualTo(6);
        assertThat(accionesMarcha(ds, pedido))
                .contains("PREPARAR:1")
                .contains("RETIRAR:2");
        assertThat(foto(ds, pedido).marchas()).isEqualTo(6);
        assertThat(foto(ds, pedido).auditoriaAjuste()).isEqualTo(5);

        // (g) Cierre del ciclo: otro no-op con la versión vigente vuelve a ser repetida.
        var rCierre = repo.ajustarComanda(pedido,
                ajuste(6, List.of(new ItemComandaDto(plato, 1, "SIN  CEBOLLA"))),
                UUID.randomUUID().toString(), "it", null);
        assertThat(rCierre.repetida()).isTrue();
        assertThat(rCierre.versionPedido()).isEqualTo(6);
        assertThat(rCierre.idMarcha()).isEqualTo(rBaja.idMarcha());
        assertThat(foto(ds, pedido).marchas()).isEqualTo(6);
    }

    @Test
    void staleConClaveNuevaEsConflictoIdenticoYConCambio() throws Exception {
        MysqlDataSource ds = dataSourceIntegracion();
        var repo = new RepositorioPedidosJdbc(ds);
        int sala = crearSala(ds);
        int plato = platosClasificados(ds, 1).get(0);
        var inicial = repo.registrarComanda(new SolicitudComandaDto(sala, 1,
                List.of(new ItemComandaDto(plato, 1, "")), 0, true),
                UUID.randomUUID().toString(), "it", null);
        Foto antes = foto(ds, inicial.idPedido());

        for (List<ItemComandaDto> items : List.of(
                List.of(new ItemComandaDto(plato, 1, "")),
                List.of(new ItemComandaDto(plato, 5, "otro")))) {
            assertThatThrownBy(() -> repo.ajustarComanda(inicial.idPedido(),
                    ajuste(99, items), UUID.randomUUID().toString(), "it", null))
                    .isInstanceOfSatisfying(ExcepcionApi.class,
                            e -> assertThat(e.getCodigo()).isEqualTo(CodigoErrorApi.CONFLICTO));
        }
        assertThat(foto(ds, inicial.idPedido())).isEqualTo(antes);
    }

    @Test
    void mismaClaveMismoPayloadRepiteTrasCambioRealYMismaClaveOtroPayloadConflicta() throws Exception {
        MysqlDataSource ds = dataSourceIntegracion();
        var repo = new RepositorioPedidosJdbc(ds);
        int sala = crearSala(ds);
        int plato = platosClasificados(ds, 1).get(0);
        var inicial = repo.registrarComanda(new SolicitudComandaDto(sala, 1,
                List.of(new ItemComandaDto(plato, 1, "")), 0, true),
                UUID.randomUUID().toString(), "it", null);

        String clave = UUID.randomUUID().toString();
        var solicitud = ajuste(1, List.of(new ItemComandaDto(plato, 3, "")));
        var real = repo.ajustarComanda(inicial.idPedido(), solicitud, clave, "it", null);
        assertThat(real.repetida()).isFalse();
        assertThat(real.versionPedido()).isEqualTo(2);
        Foto trasReal = foto(ds, inicial.idPedido());

        // Reintento exacto (misma clave + mismo payload, versión ya vieja):
        // replay idempotente ANTES del chequeo de versión, sin tocar nada.
        var replay = repo.ajustarComanda(inicial.idPedido(), solicitud, clave, "it", null);
        assertThat(replay.repetida()).isTrue();
        assertThat(replay.versionPedido()).isEqualTo(2);
        assertThat(replay.idMarcha()).isEqualTo(real.idMarcha());
        assertThat(foto(ds, inicial.idPedido())).isEqualTo(trasReal);

        // Misma clave con otro payload: conflicto de idempotencia.
        assertThatThrownBy(() -> repo.ajustarComanda(inicial.idPedido(),
                ajuste(2, List.of(new ItemComandaDto(plato, 1, ""))), clave, "it", null))
                .isInstanceOfSatisfying(ExcepcionApi.class,
                        e -> assertThat(e.getCodigo()).isEqualTo(CodigoErrorApi.CONFLICTO));
        assertThat(foto(ds, inicial.idPedido())).isEqualTo(trasReal);
    }

    @Test
    void sinMarchaSeAutocuraConCocinaPeroExigeMarchaValidaSinCocina() throws Exception {
        MysqlDataSource ds = dataSourceIntegracion();
        var repo = new RepositorioPedidosJdbc(ds);
        int sala = crearSala(ds);
        int plato = platosClasificados(ds, 1).get(0);

        // Pedido A (línea a cocina): sin marchas, el estado preparado leído de
        // BD está vacío ⇒ el ajuste idéntico genera PREPARAR y se aplica como
        // cambio real (autocuración), creando la primera marcha válida.
        var inicialA = repo.registrarComanda(new SolicitudComandaDto(sala, 1,
                List.of(new ItemComandaDto(plato, 1, "")), 0, true),
                UUID.randomUUID().toString(), "it", null);
        borrarMarchas(ds, inicialA.idPedido());
        var autocurado = repo.ajustarComanda(inicialA.idPedido(),
                ajuste(1, List.of(new ItemComandaDto(plato, 1, ""))),
                UUID.randomUUID().toString(), "it", null);
        assertThat(autocurado.repetida()).isFalse();
        assertThat(autocurado.versionPedido()).isEqualTo(2);
        assertThat(foto(ds, inicialA.idPedido()).marchas()).isEqualTo(1);
        assertThat(accionesMarcha(ds, inicialA.idPedido())).contains("PREPARAR:1");

        // Pedido B (todo sin cocina): sin movimientos de preparación el ajuste
        // idéntico es no-op y exige una marcha válida que devolver (R3).
        var inicialB = repo.registrarComanda(new SolicitudComandaDto(sala, 2,
                List.of(new ItemComandaDto(plato, 1, "", List.of(), false)), 0, true),
                UUID.randomUUID().toString(), "it", null);
        int pedidoB = inicialB.idPedido();
        borrarMarchas(ds, pedidoB);
        var itemSinCocina = new ItemComandaDto(plato, 1, "", List.of(), false);
        assertThatThrownBy(() -> repo.ajustarComanda(pedidoB,
                ajuste(1, List.of(itemSinCocina)), UUID.randomUUID().toString(), "it", null))
                .isInstanceOfSatisfying(ExcepcionApi.class,
                        e -> assertThat(e.getCodigo()).isEqualTo(CodigoErrorApi.VALIDACION));

        // Solo BASE_LEGADA: sigue sin haber marcha válida para el acuse repetido.
        try (Connection con = ds.getConnection();
             PreparedStatement ps = con.prepareStatement(
                     "INSERT INTO comandas_marchas(id_pedido,secuencia,tipo,actor,idempotency_key,payload_sha256) "
                             + "VALUES(?,1,'BASE_LEGADA','it',?,?)")) {
            ps.setInt(1, pedidoB);
            ps.setString(2, UUID.randomUUID().toString());
            ps.setString(3, "0".repeat(64));
            ps.executeUpdate();
        }
        assertThatThrownBy(() -> repo.ajustarComanda(pedidoB,
                ajuste(1, List.of(itemSinCocina)), UUID.randomUUID().toString(), "it", null))
                .isInstanceOfSatisfying(ExcepcionApi.class,
                        e -> assertThat(e.getCodigo()).isEqualTo(CodigoErrorApi.VALIDACION));

        // Al pasar la línea a cocina el ajuste sí procede (PREPARAR) y crea la
        // primera marcha no-BASE_LEGADA sin romper la unicidad de secuencia.
        var toggle = repo.ajustarComanda(pedidoB,
                ajuste(1, List.of(new ItemComandaDto(plato, 1, "", List.of(), true))),
                UUID.randomUUID().toString(), "it", null);
        assertThat(toggle.repetida()).isFalse();
        assertThat(toggle.secuenciaMarcha()).isEqualTo(2);
        assertThat(accionesMarcha(ds, pedidoB)).contains("PREPARAR:1");
    }

    private static void borrarMarchas(MysqlDataSource ds, int idPedido) throws Exception {
        try (Connection con = ds.getConnection()) {
            ejecutar(con, "DELETE FROM comandas_marchas_detalle WHERE id_marcha IN "
                    + "(SELECT id FROM comandas_marchas WHERE id_pedido=?)", idPedido);
            ejecutar(con, "DELETE FROM comandas_marchas WHERE id_pedido=?", idPedido);
        }
    }

    private static void ejecutar(Connection con, String sql, int param) throws Exception {
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, param);
            ps.executeUpdate();
        }
    }

    @Test
    void todasSinCocinaIgualTienenMarchaYElNoOpRepite() throws Exception {
        MysqlDataSource ds = dataSourceIntegracion();
        var repo = new RepositorioPedidosJdbc(ds);
        int sala = crearSala(ds);
        int plato = platosClasificados(ds, 1).get(0);
        var item = new ItemComandaDto(plato, 2, "", List.of(), false);
        var inicial = repo.registrarComanda(new SolicitudComandaDto(sala, 1, List.of(item), 0, true),
                UUID.randomUUID().toString(), "it", null);
        assertThat(inicial.idMarcha()).isGreaterThan(0);
        assertThat(inicial.secuenciaMarcha()).isEqualTo(1);
        assertThat(accionesMarcha(ds, inicial.idPedido())).isEmpty();

        var noop = repo.ajustarComanda(inicial.idPedido(), ajuste(1, List.of(item)),
                UUID.randomUUID().toString(), "it", null);
        assertThat(noop.repetida()).isTrue();
        assertThat(noop.idMarcha()).isEqualTo(inicial.idMarcha());

        // Toggle a cocina sobre lo nunca preparado: PREPARAR x2 real.
        var toggle = repo.ajustarComanda(inicial.idPedido(),
                ajuste(1, List.of(new ItemComandaDto(plato, 2, "", List.of(), true))),
                UUID.randomUUID().toString(), "it", null);
        assertThat(toggle.repetida()).isFalse();
        assertThat(accionesMarcha(ds, inicial.idPedido())).contains("PREPARAR:2");
    }

    @Test
    void vaciarParcialPorAjusteYListaVaciaRechazadaEnElDto() throws Exception {
        MysqlDataSource ds = dataSourceIntegracion();
        var repo = new RepositorioPedidosJdbc(ds);
        int sala = crearSala(ds);
        List<Integer> platos = platosClasificados(ds, 2);
        var inicial = repo.registrarComanda(new SolicitudComandaDto(sala, 1,
                List.of(new ItemComandaDto(platos.get(0), 1, ""), new ItemComandaDto(platos.get(1), 1, "")), 0, true),
                UUID.randomUUID().toString(), "it", null);

        var retiraUno = repo.ajustarComanda(inicial.idPedido(),
                ajuste(1, List.of(new ItemComandaDto(platos.get(1), 1, ""))),
                UUID.randomUUID().toString(), "it", null);
        assertThat(retiraUno.repetida()).isFalse();
        assertThat(retiraUno.versionPedido()).isEqualTo(2);
        Foto trasRetiro = foto(ds, inicial.idPedido());
        assertThat(trasRetiro.detalles()).hasSize(1);
        assertThat(trasRetiro.detalles().get(0)).contains("|" + platos.get(1) + "|");

        // El DTO prohíbe 0 líneas: vaciar del todo por API no pasa del borde.
        assertThatThrownBy(() -> new SolicitudAjustarComandaDto(2, "vacio", List.of(), true))
                .isInstanceOfSatisfying(ExcepcionApi.class,
                        e -> assertThat(e.getCodigo()).isEqualTo(CodigoErrorApi.VALIDACION));
    }

    @Test
    void variantesConMismosIdsEsNoOpYCambioDeOpcionEsReal() throws Exception {
        MysqlDataSource ds = dataSourceIntegracion();
        var repo = new RepositorioPedidosJdbc(ds);
        int sala = crearSala(ds);
        int plato = platosClasificados(ds, 1).get(0);
        int opcionA;
        int opcionB;
        try (Connection con = ds.getConnection()) {
            int grupo;
            // Nombre único por corrida: la BD efímera persiste entre reintentos.
            String sufijo = UUID.randomUUID().toString().substring(0, 8);
            try (PreparedStatement ps = con.prepareStatement(
                    "INSERT INTO plato_grupo_variantes(id_plato,nombre,seleccion) VALUES(?,?, 'UNICA')",
                    Statement.RETURN_GENERATED_KEYS)) {
                ps.setInt(1, plato);
                ps.setString(2, "TamanoPrueba" + sufijo);
                ps.executeUpdate();
                try (ResultSet rs = ps.getGeneratedKeys()) { rs.next(); grupo = rs.getInt(1); }
            }
            opcionA = insertarOpcion(con, grupo, "NormalPrueba");
            opcionB = insertarOpcion(con, grupo, "GrandePrueba");
        }

        var inicial = repo.registrarComanda(new SolicitudComandaDto(sala, 1,
                List.of(new ItemComandaDto(plato, 1, "", List.of(opcionA))), 0, true),
                UUID.randomUUID().toString(), "it", null);
        Foto antes = foto(ds, inicial.idPedido());
        assertThat(antes.detalles().get(0)).contains("NormalPrueba");

        var noop = repo.ajustarComanda(inicial.idPedido(),
                ajuste(1, List.of(new ItemComandaDto(plato, 1, "", List.of(opcionA)))),
                UUID.randomUUID().toString(), "it", null);
        assertThat(noop.repetida()).isTrue();
        assertThat(foto(ds, inicial.idPedido())).isEqualTo(antes);

        var cambio = repo.ajustarComanda(inicial.idPedido(),
                ajuste(1, List.of(new ItemComandaDto(plato, 1, "", List.of(opcionB)))),
                UUID.randomUUID().toString(), "it", null);
        assertThat(cambio.repetida()).isFalse();
        assertThat(cambio.versionPedido()).isEqualTo(2);
        assertThat(foto(ds, inicial.idPedido()).detalles().get(0)).contains("GrandePrueba");
    }

    private static int insertarOpcion(Connection con, int grupo, String nombre) throws Exception {
        try (PreparedStatement ps = con.prepareStatement(
                "INSERT INTO plato_variante_opcion(id_grupo,nombre) VALUES(?,?)", Statement.RETURN_GENERATED_KEYS)) {
            ps.setInt(1, grupo);
            ps.setString(2, nombre);
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) { rs.next(); return rs.getInt(1); }
        }
    }
}
