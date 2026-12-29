package com.restaurante.backend.pedidos;

import com.mysql.cj.jdbc.MysqlDataSource;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.restaurante.backend.auth.RepositorioSesionMesoneroJdbc;
import com.restaurante.backend.auth.ServicioSesionMesoneroBackend;
import com.restaurante.shared.dto.ItemComandaDto;
import com.restaurante.shared.dto.SolicitudAjustarComandaDto;
import com.restaurante.shared.dto.SolicitudComandaDto;
import com.restaurante.shared.dto.PagoCobroDto;
import com.restaurante.shared.dto.SolicitudCobroDto;
import com.restaurante.shared.dto.SolicitudAnularFacturaDto;
import com.restaurante.shared.dto.SolicitudCierreCajaDto;
import com.restaurante.shared.error.ExcepcionApi;
import com.restaurante.shared.error.CodigoErrorApi;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.List;
import java.util.UUID;
import java.math.BigDecimal;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.Base64;
import java.util.HexFormat;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Integración transaccional de comandas y ajustes en MySQL 8.4 efímero, nunca en producción. */
class RepositorioPedidosJdbcIT {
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

    @Test
    void leaseCobroUsaCasComparativoYSoloLiberaElValorEsperado() throws Exception {
        RepositorioPedidosJdbc repo = new RepositorioPedidosJdbc(dataSourceIntegracion());
        int idPedido = 700_000 + (int) (System.nanoTime() % 200_000);
        String lease = "1|e2e-it|Caja IT|" + System.currentTimeMillis() + "|token-it";
        assertThat(repo.obtenerBloqueoCobro(idPedido)).isNull();
        assertThat(repo.compararYMutarBloqueoCobro(idPedido, null, lease)).isTrue();
        assertThat(repo.compararYMutarBloqueoCobro(idPedido, null, "otro-lease")).isFalse();
        assertThat(repo.obtenerBloqueoCobro(idPedido)).isEqualTo(lease);
        assertThat(repo.compararYMutarBloqueoCobro(idPedido, "otro-lease", "robado")).isFalse();
        assertThat(repo.compararYMutarBloqueoCobro(idPedido, lease, "renovado")).isTrue();
        assertThat(repo.compararYMutarBloqueoCobro(idPedido, lease, null)).isFalse();
        assertThat(repo.compararYMutarBloqueoCobro(idPedido, "renovado", null)).isTrue();
        assertThat(repo.obtenerBloqueoCobro(idPedido)).isNull();
    }

    @Test
    void validaTokenHmacEmitidoConSecretoCompartidoEnLaBaseDelDespliegue() throws Exception {
        MysqlDataSource ds = dataSourceIntegracion();
        String claveHex = HexFormat.of().formatHex(java.security.SecureRandom.getInstanceStrong().generateSeed(32));
        try (Connection con = ds.getConnection(); PreparedStatement ps = con.prepareStatement(
                "INSERT INTO configuracion_sistema(clave,valor,descripcion) VALUES('api_tablets_jwt_secret',?,'prueba HMAC fase 5') ON DUPLICATE KEY UPDATE valor=VALUES(valor)")) {
            ps.setString(1, claveHex);
            ps.executeUpdate();
        }
        long expira = System.currentTimeMillis() + 60_000;
        String payload = "{\"sub\":1,\"cedula\":\"V-20111222\",\"nombre\":\"Juan Pérez\",\"rol\":\"MESONERO\",\"iat\":"
                + System.currentTimeMillis() + ",\"exp\":" + expira + ",\"nonce\":\"fase5-it\"}";
        String parte = Base64.getUrlEncoder().withoutPadding().encodeToString(payload.getBytes(StandardCharsets.UTF_8));
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(HexFormat.of().parseHex(claveHex), "HmacSHA256"));
        String token = parte + "." + HexFormat.of().formatHex(mac.doFinal(parte.getBytes(StandardCharsets.UTF_8)));

        var servicio = new ServicioSesionMesoneroBackend(new RepositorioSesionMesoneroJdbc(ds),
                new ObjectMapper(), Clock.systemUTC());

        assertThat(servicio.validar(token)).contains(new ServicioSesionMesoneroBackend.SesionMesonero(1, "Juan Pérez"));
        assertThat(servicio.validar(token + "x")).isEmpty();
    }

    @Test
    void ajusteSinCambiosEsNoOpRepetidoSinMarchaNiAuditoriaNueva() throws Exception {
        // D1/R1/R2/R4: destino agregado equivalente (x1+x1 ≡ x2, comentario
        // solo con caso/espacios) con clave de idempotencia NUEVA debe
        // absorberse como repetida sin tocar versión, marchas ni auditoría.
        // Con versión stale y clave nueva debe seguir siendo CONFLICTO.
        MysqlDataSource ds = dataSourceIntegracion();
        RepositorioPedidosJdbc repo = new RepositorioPedidosJdbc(ds);
        int sala;
        int plato;
        try (Connection con = ds.getConnection()) {
            try (PreparedStatement ps = con.prepareStatement(
                    "INSERT INTO salas(nombre,mesas,tipo) VALUES(?,4,'SALON')", Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, "Fase5 noop " + UUID.randomUUID());
                ps.executeUpdate();
                try (ResultSet rs = ps.getGeneratedKeys()) { rs.next(); sala = rs.getInt(1); }
            }
            try (PreparedStatement ps = con.prepareStatement(
                    "SELECT id FROM platos WHERE activo=1 AND precio_clasificado=1 ORDER BY id LIMIT 1");
                 ResultSet rs = ps.executeQuery()) {
                assertThat(rs.next()).isTrue();
                plato = rs.getInt(1);
            }
        }
        var inicial = repo.registrarComanda(new SolicitudComandaDto(sala, 2,
                List.of(new ItemComandaDto(plato, 2, "sin cebolla")), 0, true),
                UUID.randomUUID().toString(), "it", null);
        assertThat(inicial.versionPedido()).isEqualTo(1);

        var sinCambios = new SolicitudAjustarComandaDto(1, "sin cambios",
                List.of(new ItemComandaDto(plato, 1, " Sin Cebolla "),
                        new ItemComandaDto(plato, 1, "sin cebolla")), true);
        var resultado = repo.ajustarComanda(inicial.idPedido(), sinCambios,
                UUID.randomUUID().toString(), "it", null);
        assertThat(resultado.repetida()).isTrue();
        assertThat(resultado.versionPedido()).isEqualTo(1);
        assertThat(resultado.idMarcha()).isEqualTo(inicial.idMarcha());
        assertThat(resultado.secuenciaMarcha()).isEqualTo(inicial.secuenciaMarcha());
        try (Connection con = ds.getConnection()) {
            try (PreparedStatement ps = con.prepareStatement(
                    "SELECT COUNT(*) FROM comandas_marchas WHERE id_pedido=?")) {
                ps.setInt(1, inicial.idPedido());
                try (ResultSet rs = ps.executeQuery()) { rs.next(); assertThat(rs.getInt(1)).isEqualTo(1); }
            }
            try (PreparedStatement ps = con.prepareStatement(
                    "SELECT COUNT(*) FROM auditoria_pedidos WHERE id_pedido=? AND accion='AJUSTE_COMANDA'")) {
                ps.setInt(1, inicial.idPedido());
                try (ResultSet rs = ps.executeQuery()) { rs.next(); assertThat(rs.getInt(1)).isZero(); }
            }
        }

        var stale = new SolicitudAjustarComandaDto(99, "stale",
                List.of(new ItemComandaDto(plato, 2, "sin cebolla")), true);
        assertThatThrownBy(() -> repo.ajustarComanda(inicial.idPedido(), stale,
                UUID.randomUUID().toString(), "it", null))
                .isInstanceOfSatisfying(ExcepcionApi.class,
                        e -> assertThat(e.getCodigo()).isEqualTo(CodigoErrorApi.CONFLICTO));
    }

    @Test
    void auditaAjusteVersionadoYReenviaSoloLoQueAunNoSeHabiaImpreso() throws Exception {
        MysqlDataSource ds = dataSourceIntegracion();
        RepositorioPedidosJdbc repo = new RepositorioPedidosJdbc(ds);
        int sala;
        int plato;
        try (Connection con = ds.getConnection()) {
            try (PreparedStatement ps = con.prepareStatement(
                    "INSERT INTO salas(nombre,mesas,tipo) VALUES(?,4,'SALON')", Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, "Fase5 pedidos " + UUID.randomUUID());
                ps.executeUpdate();
                try (ResultSet rs = ps.getGeneratedKeys()) { rs.next(); sala = rs.getInt(1); }
            }
            try (PreparedStatement ps = con.prepareStatement(
                    "SELECT id FROM platos WHERE activo=1 AND precio_clasificado=1 ORDER BY id LIMIT 1");
                 ResultSet rs = ps.executeQuery()) {
                assertThat(rs.next()).isTrue();
                plato = rs.getInt(1);
            }
        }

        String keyInicial = UUID.randomUUID().toString();
        var inicial = repo.registrarComanda(new SolicitudComandaDto(sala, 1,
                List.of(new ItemComandaDto(plato, 3, "fase5 audit")), 0, true), keyInicial, "it", null);
        assertThat(inicial.comanda().tipo()).isEqualTo("INICIAL");

        String keyAjuste = UUID.randomUUID().toString();
        var solicitudAjuste = new SolicitudAjustarComandaDto(1, "Retiro solicitado en prueba", 
                List.of(new ItemComandaDto(plato, 1, "fase5 audit")), true);
        var ajuste = repo.ajustarComanda(inicial.idPedido(), solicitudAjuste, keyAjuste, "it", null);
        assertThat(ajuste.versionPedido()).isEqualTo(2);
        assertThat(ajuste.comanda().tipo()).isEqualTo("AJUSTE");
        assertThat(ajuste.comanda().movimientos()).singleElement()
                .satisfies(m -> assertThat(m.accion()).isEqualTo("RETIRAR"))
                .satisfies(m -> assertThat(m.cantidad()).isEqualTo(2));
        assertThat(repo.obtenerPendiente(inicial.idPedido()).detalles()).singleElement()
                .satisfies(d -> assertThat(d.cantidad()).isEqualTo(1));

        var repetido = repo.ajustarComanda(inicial.idPedido(), solicitudAjuste, keyAjuste, "it", null);
        assertThat(repetido.repetida()).isTrue();
        try (Connection con = ds.getConnection(); PreparedStatement ps = con.prepareStatement(
                "SELECT COUNT(*) FROM auditoria_pedidos WHERE id_pedido=? AND accion='AJUSTE_COMANDA'")) {
            ps.setInt(1, inicial.idPedido());
            try (ResultSet rs = ps.executeQuery()) { rs.next(); assertThat(rs.getInt(1)).isEqualTo(1); }
        }
        assertThat(repo.anularFuga(inicial.idPedido(), 2, "Cliente se retiró sin pagar", "it")).isTrue();
        try (Connection con = ds.getConnection(); PreparedStatement ps = con.prepareStatement(
                "SELECT estado FROM pedidos WHERE id=?")) {
            ps.setInt(1, inicial.idPedido());
            try (ResultSet rs = ps.executeQuery()) { rs.next(); assertThat(rs.getString(1)).isEqualTo("ANULADO"); }
        }

        int segundaSala;
        try (Connection con = ds.getConnection(); PreparedStatement ps = con.prepareStatement(
                "INSERT INTO salas(nombre,mesas,tipo) VALUES(?,4,'SALON')", Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, "Fase5 cola " + UUID.randomUUID());
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) { rs.next(); segundaSala = rs.getInt(1); }
        }
        repo.registrarComanda(new SolicitudComandaDto(segundaSala, 1,
                List.of(new ItemComandaDto(plato, 2, "sin imprimir")), 0, false), UUID.randomUUID().toString(), "it", null);
        var enviadoLuego = repo.registrarComanda(new SolicitudComandaDto(segundaSala, 1,
                List.of(new ItemComandaDto(plato, 1, "nuevo")), 1, true), UUID.randomUUID().toString(), "it", null);
        assertThat(enviadoLuego.comanda().movimientos()).extracting("cantidad").containsExactly(2, 1);
        assertThat(enviadoLuego.comanda().movimientos()).extracting("accion").containsOnly("PREPARAR");
    }

    @Test
    void registraPedidoRapidoSinOcuparMesaYConservaSuTipoAlConsultar() throws Exception {
        MysqlDataSource ds = dataSourceIntegracion();
        int plato;
        try (Connection con = ds.getConnection(); PreparedStatement ps = con.prepareStatement(
                "SELECT id FROM platos WHERE activo=1 AND precio_clasificado=1 ORDER BY id LIMIT 1");
             ResultSet rs = ps.executeQuery()) {
            assertThat(rs.next()).isTrue();
            plato = rs.getInt(1);
        }
        RepositorioPedidosJdbc repo = new RepositorioPedidosJdbc(ds);
        var resultado = repo.registrarComanda(new SolicitudComandaDto(0, 0,
                List.of(new ItemComandaDto(plato, 1, "para llevar")), 0, true, "RAPIDO"),
                UUID.randomUUID().toString(), "it", null);

        assertThat(resultado.idSala()).isZero();
        assertThat(resultado.numeroMesa()).isZero();
        var pendiente = repo.obtenerPendiente(resultado.idPedido());
        assertThat(pendiente.tipoPedido()).isEqualTo("RAPIDO");
        assertThat(pendiente.idSala()).isZero();
        assertThat(pendiente.numeroMesa()).isZero();
        try (Connection con = ds.getConnection(); PreparedStatement ps = con.prepareStatement(
                "SELECT id_sala,num_mesa,tipo_pedido FROM pedidos WHERE id=?")) {
            ps.setInt(1, resultado.idPedido());
            try (ResultSet rs = ps.executeQuery()) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getObject("id_sala")).isNull();
                assertThat(rs.getObject("num_mesa")).isNull();
                assertThat(rs.getString("tipo_pedido")).isEqualTo("RAPIDO");
            }
        }
    }

    @Test
    void cobraConSnapshotFiscalDurableYRechazaReusoDeClaveConOtroPayload() throws Exception {
        MysqlDataSource ds=dataSourceIntegracion();
        int plato;
        try (Connection con=ds.getConnection(); PreparedStatement ps=con.prepareStatement(
                "SELECT id FROM platos WHERE activo=1 AND precio_clasificado=1 ORDER BY id LIMIT 1"); ResultSet rs=ps.executeQuery()) {
            assertThat(rs.next()).isTrue(); plato=rs.getInt(1);
        }
        RepositorioPedidosJdbc repo=new RepositorioPedidosJdbc(ds);
        var creado=repo.registrarComanda(new SolicitudComandaDto(0,0,
                List.of(new ItemComandaDto(plato,1,"cobro fase6")),0,false,"RAPIDO"),UUID.randomUUID().toString(),"caja-it",null);
        var pendiente=repo.obtenerPendiente(creado.idPedido());
        BigDecimal pagoBs=pendiente.totalBs().setScale(2);
        var linea=new PagoCobroDto("CASHEA","VES",pagoBs,pagoBs,new BigDecimal("0.00"),"CASHEA-IT-247",6);
        var solicitud=new SolicitudCobroDto(pendiente.version(),"Cliente Fase6","V-12345678",List.of(linea),null);
        String key=UUID.randomUUID().toString();

        var emitido=repo.cobrar(creado.idPedido(),solicitud,key,"caja-it");
        var repetido=repo.cobrar(creado.idPedido(),solicitud,key,"caja-it");

        assertThat(emitido.repetida()).isFalse();
        assertThat(emitido.factura().numeroFactura()).isEqualTo("FAC-"+creado.idPedido());
        assertThat(repetido.repetida()).isTrue();
        assertThat(repetido.factura()).isEqualTo(emitido.factura());
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> repo.obtenerPendiente(creado.idPedido()))
                .isInstanceOf(ExcepcionApi.class)
                .extracting(ex -> ((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.NO_ENCONTRADO);
        var documento = repo.obtenerDocumento(creado.idPedido());
        assertThat(documento.estado()).isEqualTo("FINALIZADO");
        assertThat(documento.version()).isEqualTo(pendiente.version());
        assertThat(documento.detalles()).singleElement()
                .satisfies(d -> assertThat(d.cantidad()).isEqualTo(1));
        try (Connection con=ds.getConnection(); PreparedStatement ps=con.prepareStatement(
                "SELECT referencia,cuotas FROM pedido_pagos WHERE id_pedido=?")) {
            ps.setInt(1,creado.idPedido()); try(ResultSet rs=ps.executeQuery()){
                assertThat(rs.next()).isTrue();
                assertThat(rs.getString("referencia")).isEqualTo("CASHEA-IT-247");
                assertThat(rs.getInt("cuotas")).isEqualTo(6);
            }
        }
        var otraCarga=new SolicitudCobroDto(pendiente.version(),"Otro Cliente","V-12345678",List.of(linea),null);
        org.assertj.core.api.Assertions.assertThatThrownBy(()->repo.cobrar(creado.idPedido(),otraCarga,key,"caja-it"))
                .isInstanceOf(ExcepcionApi.class);
    }

    @Test
    void calculaIgtfConfiguradoSoloSobreEfectivoUsdYLoPersisteEnPagoYFactura() throws Exception {
        MysqlDataSource ds=dataSourceIntegracion();
        String valorPrevio=null;
        try (Connection con=ds.getConnection(); PreparedStatement ps=con.prepareStatement(
                "SELECT valor FROM configuracion_sistema WHERE clave='fiscal_alicuota_igtf'"); ResultSet rs=ps.executeQuery()) {
            if(rs.next()) valorPrevio=rs.getString(1);
        }
        try {
            try (Connection con=ds.getConnection(); PreparedStatement ps=con.prepareStatement(
                    "INSERT INTO configuracion_sistema(clave,valor,descripcion) VALUES('fiscal_alicuota_igtf','3.00','IT fase 6') ON DUPLICATE KEY UPDATE valor='3.00'")) { ps.executeUpdate(); }
            int plato;
            try (Connection con=ds.getConnection(); PreparedStatement ps=con.prepareStatement(
                    "SELECT id FROM platos WHERE activo=1 AND precio_clasificado=1 ORDER BY id LIMIT 1"); ResultSet rs=ps.executeQuery()) { rs.next(); plato=rs.getInt(1); }
            RepositorioPedidosJdbc repo=new RepositorioPedidosJdbc(ds);
            var creado=repo.registrarComanda(new SolicitudComandaDto(0,0,List.of(new ItemComandaDto(plato,1,"igtf")),0,false,"RAPIDO"),
                    UUID.randomUUID().toString(),"caja-it",null);
            var pendiente=repo.obtenerPendiente(creado.idPedido());
            BigDecimal usd=pendiente.total().setScale(2);
            BigDecimal esperado=usd.multiply(new BigDecimal("3.00")).divide(new BigDecimal("100"),8,java.math.RoundingMode.HALF_UP).setScale(2,java.math.RoundingMode.HALF_UP);
            var pago=new PagoCobroDto("EFECTIVO_USD","USD",usd.add(esperado),usd,new BigDecimal("0.00"));
            var resultado=repo.cobrar(creado.idPedido(),new SolicitudCobroDto(pendiente.version(),"Cliente IGTF","V-87654321",List.of(pago),null),
                    UUID.randomUUID().toString(),"caja-it");
            assertThat(resultado.factura().igtfBs()).isEqualByComparingTo(esperado.multiply(pendiente.tasaCambio()).setScale(2,java.math.RoundingMode.HALF_UP));
            try (Connection con=ds.getConnection(); PreparedStatement ps=con.prepareStatement(
                    "SELECT igtf_porcentaje,igtf_monto_usd,igtf_monto_bs FROM pedido_pagos WHERE id_pedido=?")) {
                ps.setInt(1,creado.idPedido()); try(ResultSet rs=ps.executeQuery()) {
                    assertThat(rs.next()).isTrue(); assertThat(rs.getBigDecimal(1)).isEqualByComparingTo("3.00");
                    assertThat(rs.getBigDecimal(2)).isEqualByComparingTo(esperado);
                    assertThat(rs.getBigDecimal(3)).isEqualByComparingTo(resultado.factura().igtfBs());
                }
            }
        } finally {
            try (Connection con=ds.getConnection()) {
                if (valorPrevio==null) try (PreparedStatement ps=con.prepareStatement("DELETE FROM configuracion_sistema WHERE clave='fiscal_alicuota_igtf'")) { ps.executeUpdate(); }
                else try (PreparedStatement ps=con.prepareStatement("UPDATE configuracion_sistema SET valor=? WHERE clave='fiscal_alicuota_igtf'")) { ps.setString(1,valorPrevio); ps.executeUpdate(); }
            }
        }
    }

    @Test
    void dosCobrosConcurrentesConVersionIgualSoloFinalizanUnaVez() throws Exception {
        MysqlDataSource ds=dataSourceIntegracion();
        int plato;
        try (Connection con=ds.getConnection(); PreparedStatement ps=con.prepareStatement(
                "SELECT id FROM platos WHERE activo=1 AND precio_clasificado=1 ORDER BY id LIMIT 1"); ResultSet rs=ps.executeQuery()) { rs.next(); plato=rs.getInt(1); }
        RepositorioPedidosJdbc repo=new RepositorioPedidosJdbc(ds);
        var creado=repo.registrarComanda(new SolicitudComandaDto(0,0,List.of(new ItemComandaDto(plato,1,"carrera cobro")),0,false,"RAPIDO"),
                UUID.randomUUID().toString(),"caja-it",null);
        var pendiente=repo.obtenerPendiente(creado.idPedido());
        BigDecimal monto=pendiente.totalBs().setScale(2);
        var solicitud=new SolicitudCobroDto(pendiente.version(),"Cliente Carrera","V-11111111",
                List.of(new PagoCobroDto("TRANSFERENCIA","VES",monto,monto,new BigDecimal("0.00"))),null);
        CountDownLatch salida=new CountDownLatch(1);
        try (var pool=Executors.newFixedThreadPool(2)) {
            var primero=pool.submit(()->intentarCobro(repo,creado.idPedido(),solicitud,UUID.randomUUID().toString(),salida));
            var segundo=pool.submit(()->intentarCobro(repo,creado.idPedido(),solicitud,UUID.randomUUID().toString(),salida));
            salida.countDown();
            assertThat(primero.get(10,TimeUnit.SECONDS).intValue()+segundo.get(10,TimeUnit.SECONDS).intValue()).isEqualTo(1);
        }
        try(Connection con=ds.getConnection();PreparedStatement ps=con.prepareStatement("SELECT COUNT(*) FROM pedido_pagos WHERE id_pedido=?")) {
            ps.setInt(1,creado.idPedido());try(ResultSet rs=ps.executeQuery()){rs.next();assertThat(rs.getInt(1)).isEqualTo(1);}
        }
    }

    @Test
    void fallaAlSellarLedgerReviertePagoLiquidacionYFinalizacion() throws Exception {
        MysqlDataSource ds=dataSourceIntegracion();
        String trigger="trg_it_falla_ledger_fase6";
        try (Connection con=ds.getConnection();Statement st=con.createStatement()) {
            st.executeUpdate("DROP TRIGGER IF EXISTS "+trigger);
            st.executeUpdate("CREATE TRIGGER "+trigger+" BEFORE INSERT ON ledger_fiscal FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='fallo fiscal IT'");
        }
        try {
            int plato;
            try (Connection con=ds.getConnection(); PreparedStatement ps=con.prepareStatement(
                    "SELECT id FROM platos WHERE activo=1 AND precio_clasificado=1 ORDER BY id LIMIT 1"); ResultSet rs=ps.executeQuery()) { rs.next(); plato=rs.getInt(1); }
            RepositorioPedidosJdbc repo=new RepositorioPedidosJdbc(ds);
            var creado=repo.registrarComanda(new SolicitudComandaDto(0,0,List.of(new ItemComandaDto(plato,1,"rollback cobro")),0,false,"RAPIDO"),
                    UUID.randomUUID().toString(),"caja-it",null);
            var pendiente=repo.obtenerPendiente(creado.idPedido());
            BigDecimal monto=pendiente.totalBs().setScale(2);
            var solicitud=new SolicitudCobroDto(pendiente.version(),"Cliente Rollback","V-22222222",
                    List.of(new PagoCobroDto("TRANSFERENCIA","VES",monto,monto,new BigDecimal("0.00"))),null);
            org.assertj.core.api.Assertions.assertThatThrownBy(()->repo.cobrar(creado.idPedido(),solicitud,UUID.randomUUID().toString(),"caja-it"))
                    .isInstanceOf(RuntimeException.class);
            try (Connection con=ds.getConnection();PreparedStatement ps=con.prepareStatement("SELECT estado FROM pedidos WHERE id=?")) {
                ps.setInt(1,creado.idPedido());try(ResultSet rs=ps.executeQuery()){assertThat(rs.next()).isTrue();assertThat(rs.getString(1)).isEqualTo("PENDIENTE");}
            }
            for(String tabla:List.of("pedido_pagos","pedido_liquidaciones")) try(Connection con=ds.getConnection();PreparedStatement ps=con.prepareStatement("SELECT COUNT(*) FROM "+tabla+" WHERE id_pedido=?")) {
                ps.setInt(1,creado.idPedido());try(ResultSet rs=ps.executeQuery()){rs.next();assertThat(rs.getInt(1)).isZero();}
            }
        } finally {
            try(Connection con=ds.getConnection();Statement st=con.createStatement()){st.executeUpdate("DROP TRIGGER IF EXISTS "+trigger);}
        }
    }

    @Test
    void anulaFacturaUnaVezConContraAsientoNotaCreditoYReplayDurable() throws Exception {
        MysqlDataSource ds=dataSourceIntegracion();
        int plato;
        try(Connection con=ds.getConnection();PreparedStatement ps=con.prepareStatement("SELECT id FROM platos WHERE activo=1 AND precio_clasificado=1 ORDER BY id LIMIT 1");ResultSet rs=ps.executeQuery()){rs.next();plato=rs.getInt(1);}
        RepositorioPedidosJdbc repo=new RepositorioPedidosJdbc(ds);
        var creado=repo.registrarComanda(new SolicitudComandaDto(0,0,List.of(new ItemComandaDto(plato,1,"anulacion")),0,false,"RAPIDO"),
                UUID.randomUUID().toString(),"caja-it",null);
        var pendiente=repo.obtenerPendiente(creado.idPedido());
        BigDecimal monto=pendiente.totalBs().setScale(2);
        var cobro=new SolicitudCobroDto(pendiente.version(),"Cliente Anulado","V-33333333",
                List.of(new PagoCobroDto("TRANSFERENCIA","VES",monto,monto,new BigDecimal("0.00"))),null);
        repo.cobrar(creado.idPedido(),cobro,UUID.randomUUID().toString(),"caja-it");
        String key=UUID.randomUUID().toString();
        var solicitud=new SolicitudAnularFacturaDto(pendiente.version(),"Factura duplicada");

        var nota=repo.anularFactura(creado.idPedido(),solicitud,key,"supervisor-it");
        var replay=repo.anularFactura(creado.idPedido(),solicitud,key,"supervisor-it");

        assertThat(nota.repetida()).isFalse();assertThat(nota.numeroNotaCredito()).isEqualTo("NC-"+creado.idPedido());
        assertThat(nota.totalRevertidoBs()).isEqualByComparingTo(monto);assertThat(replay.repetida()).isTrue();assertThat(replay).usingRecursiveComparison().ignoringFields("repetida").isEqualTo(nota);
        try(Connection con=ds.getConnection();PreparedStatement ps=con.prepareStatement("SELECT estado FROM pedidos WHERE id=?")){
            ps.setInt(1,creado.idPedido());try(ResultSet rs=ps.executeQuery()){rs.next();assertThat(rs.getString(1)).isEqualTo("ANULADO");}
        }
        try(Connection con=ds.getConnection();PreparedStatement ps=con.prepareStatement("SELECT COUNT(*) FROM pedido_saldos_movimientos WHERE id_pedido=? AND tipo='ANULACION'")){
            ps.setInt(1,creado.idPedido());try(ResultSet rs=ps.executeQuery()){rs.next();assertThat(rs.getInt(1)).isEqualTo(1);}
        }
        try(Connection con=ds.getConnection();PreparedStatement ps=con.prepareStatement("SELECT COUNT(*) FROM ledger_fiscal WHERE tipo_evento='ANULACION_FACTURA' AND referencia_id=?")){
            ps.setInt(1,creado.idPedido());try(ResultSet rs=ps.executeQuery()){rs.next();assertThat(rs.getInt(1)).isEqualTo(1);}
        }
        org.assertj.core.api.Assertions.assertThatThrownBy(()->repo.anularFactura(creado.idPedido(),solicitud,UUID.randomUUID().toString(),"supervisor-it"))
                .isInstanceOf(ExcepcionApi.class);
    }

    @Test
    void cierreZPersisteSnapshotLedgerYReplayDeLaMismaClave() throws Exception {
        MysqlDataSource ds=dataSourceIntegracion();RepositorioPedidosJdbc repo=new RepositorioPedidosJdbc(ds);
        var jornada=java.time.LocalDate.of(2001,1,1).plusDays(Math.floorMod(UUID.randomUUID().getLeastSignificantBits(),8000));
        int plato;
        try(Connection con=ds.getConnection();PreparedStatement ps=con.prepareStatement("SELECT id FROM platos WHERE activo=1 AND precio_clasificado=1 ORDER BY id LIMIT 1");ResultSet rs=ps.executeQuery()){rs.next();plato=rs.getInt(1);}
        var pedido=repo.registrarComanda(new SolicitudComandaDto(0,0,List.of(new ItemComandaDto(plato,1,"cierre test")),0,false,"RAPIDO"),
                UUID.randomUUID().toString(),"caja-it",null);
        var cuenta=repo.obtenerPendiente(pedido.idPedido());
        BigDecimal efectivo=cuenta.totalBs().setScale(2);
        repo.cobrar(pedido.idPedido(),new SolicitudCobroDto(cuenta.version(),"Cliente Cierre","V-44444444",
                List.of(new PagoCobroDto("EFECTIVO_BS","VES",efectivo,efectivo,new BigDecimal("0.00"))),null),UUID.randomUUID().toString(),"caja-it");
        try(Connection con=ds.getConnection();PreparedStatement ps=con.prepareStatement("UPDATE pedidos SET cerrada_en=? WHERE id=?")){
            ps.setTimestamp(1,java.sql.Timestamp.valueOf(jornada.atTime(12,0)));ps.setInt(2,pedido.idPedido());ps.executeUpdate();
        }
        var arqueo=repo.consultarArqueo(jornada);
        assertThat(arqueo.ventasBs()).isGreaterThan(BigDecimal.ZERO);
        assertThat(arqueo.efectivoEsperadoBs()).isEqualByComparingTo(efectivo);
        assertThat(arqueo.pagos()).extracting("metodo").contains("EFECTIVO_BS");
        var solicitud=new SolicitudCierreCajaDto("TOTAL",jornada,arqueo.efectivoEsperadoBs(),arqueo.efectivoEsperadoUsd());
        String key=UUID.randomUUID().toString();

        var cierre=repo.cerrarCaja(solicitud,key,"admin-it");
        var replay=repo.cerrarCaja(solicitud,key,"admin-it");

        assertThat(cierre.repetida()).isFalse();assertThat(replay.repetida()).isTrue();assertThat(replay.arqueo()).isEqualTo(cierre.arqueo());
        try(Connection con=ds.getConnection();PreparedStatement ps=con.prepareStatement("SELECT COUNT(*) FROM cierres_caja WHERE tipo='TOTAL' AND fecha_jornada=?")){
            ps.setObject(1,solicitud.fechaJornada());try(ResultSet rs=ps.executeQuery()){rs.next();assertThat(rs.getInt(1)).isEqualTo(1);}
        }
        try(Connection con=ds.getConnection();PreparedStatement ps=con.prepareStatement("SELECT COUNT(*) FROM ledger_fiscal WHERE tipo_evento='CIERRE_Z' AND referencia_id=?")){
            ps.setInt(1,cierre.idCierre());try(ResultSet rs=ps.executeQuery()){rs.next();assertThat(rs.getInt(1)).isEqualTo(1);}
        }
        var cargaIncompatible=new SolicitudCierreCajaDto("TOTAL",solicitud.fechaJornada(),new BigDecimal("1.00"),BigDecimal.ZERO.setScale(2));
        org.assertj.core.api.Assertions.assertThatThrownBy(()->repo.cerrarCaja(cargaIncompatible,key,"admin-it")).isInstanceOf(ExcepcionApi.class);
        org.assertj.core.api.Assertions.assertThatThrownBy(()->repo.cerrarCaja(solicitud,UUID.randomUUID().toString(),"admin-it"))
                .isInstanceOf(ExcepcionApi.class);
    }

    @Test
    void fallaLedgerDeCierreZRevierteFilaYClaveIdempotente() throws Exception {
        MysqlDataSource ds=dataSourceIntegracion();RepositorioPedidosJdbc repo=new RepositorioPedidosJdbc(ds);
        var fecha=java.time.LocalDate.of(1999,1,1).plusDays(Math.floorMod(UUID.randomUUID().getLeastSignificantBits(),8000));
        String trigger="trg_it_falla_cierre_z_fase6";
        try(Connection con=ds.getConnection();Statement st=con.createStatement()){
            st.executeUpdate("DROP TRIGGER IF EXISTS "+trigger);
            st.executeUpdate("CREATE TRIGGER "+trigger+" BEFORE INSERT ON ledger_fiscal FOR EACH ROW BEGIN IF NEW.tipo_evento='CIERRE_Z' THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='fallo Cierre Z IT'; END IF; END");
        }
        try{
            var arqueo=repo.consultarArqueo(fecha);
            var solicitud=new SolicitudCierreCajaDto("TOTAL",fecha,arqueo.efectivoEsperadoBs(),arqueo.efectivoEsperadoUsd());
            String key=UUID.randomUUID().toString();
            org.assertj.core.api.Assertions.assertThatThrownBy(()->repo.cerrarCaja(solicitud,key,"admin-it")).isInstanceOf(RuntimeException.class);
            try(Connection con=ds.getConnection();PreparedStatement ps=con.prepareStatement("SELECT COUNT(*) FROM cierres_caja WHERE tipo='TOTAL' AND fecha_jornada=?")){
                ps.setObject(1,fecha);try(ResultSet rs=ps.executeQuery()){rs.next();assertThat(rs.getInt(1)).isZero();}
            }
            try(Connection con=ds.getConnection();PreparedStatement ps=con.prepareStatement("SELECT COUNT(*) FROM cierres_caja WHERE idempotency_key=?")){
                ps.setString(1,key);try(ResultSet rs=ps.executeQuery()){rs.next();assertThat(rs.getInt(1)).isZero();}
            }
        }finally{try(Connection con=ds.getConnection();Statement st=con.createStatement()){st.executeUpdate("DROP TRIGGER IF EXISTS "+trigger);}}
    }

    private static Integer intentarCobro(RepositorioPedidosJdbc repo,int id,SolicitudCobroDto solicitud,String key,CountDownLatch salida) {
        try {
            salida.await(5,TimeUnit.SECONDS);
            repo.cobrar(id,solicitud,key,"caja-it");
            return 1;
        } catch (ExcepcionApi conflicto) { return 0; }
        catch (Exception ex) { throw new RuntimeException(ex); }
    }

    @Test
    void comandaDescuentaStockPermiteNegativoYLasTresAnulacionesReviertenEnMysql() throws Exception {
        MysqlDataSource ds = dataSourceIntegracion();
        RepositorioPedidosJdbc repo = new RepositorioPedidosJdbc(ds);
        int idBebida;
        int idCocina;
        try (Connection con = ds.getConnection()) {
            try (PreparedStatement ps = con.prepareStatement("""
                    INSERT INTO platos (nombre, precio, fecha, aplica_iva, moneda_base, precio_usd, precio_ves,
                                        precio_clasificado, precio_incluye_iva, activo, controla_stock, stock_actual, stock_minimo)
                    VALUES (?, 3.00, CURRENT_DATE(), 1, 'USD', 3.00, 134.40, 1, 0, 1, 1, 4, 2)
                    """, Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, "Cigarro IT " + UUID.randomUUID().toString().substring(0, 6));
                ps.executeUpdate();
                try (ResultSet rs = ps.getGeneratedKeys()) {
                    rs.next();
                    idBebida = rs.getInt(1);
                }
            }
            try (PreparedStatement ps = con.prepareStatement("""
                    INSERT INTO platos (nombre, precio, fecha, aplica_iva, moneda_base, precio_usd, precio_ves,
                                        precio_clasificado, precio_incluye_iva, activo, controla_stock, stock_actual, stock_minimo)
                    VALUES (?, 10.00, CURRENT_DATE(), 1, 'USD', 10.00, 448.00, 1, 0, 1, 0, 0, 0)
                    """, Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, "Asado IT " + UUID.randomUUID().toString().substring(0, 6));
                ps.executeUpdate();
                try (ResultSet rs = ps.getGeneratedKeys()) {
                    rs.next();
                    idCocina = rs.getInt(1);
                }
            }
        }

        // 1. Comanda descuenta 6 de producto inventariable (4 -> -2 negativo permitido) e ignora plato de cocina
        var comanda1 = repo.registrarComanda(
                new SolicitudComandaDto(0, 0, List.of(
                        new ItemComandaDto(idBebida, 6, ""),
                        new ItemComandaDto(idCocina, 2, "término medio")
                ), 0, false, "RAPIDO"),
                UUID.randomUUID().toString(), "mesonero-it", null);
        assertThat(leerStockActual(ds, idBebida)).isEqualTo(-2);
        assertThat(leerStockActual(ds, idCocina)).isZero();
        assertThat(contarMovimientosInventario(ds, idCocina)).isZero();

        // 2. Anulación ①: ajustarComanda reduciendo bebida de 6 -> 2 restaura +4 (-2 -> +2)
        var pend1 = repo.obtenerPendiente(comanda1.idPedido());
        repo.ajustarComanda(comanda1.idPedido(),
                new SolicitudAjustarComandaDto(pend1.version(), "Cliente redujo cantidad",
                        List.of(new ItemComandaDto(idBebida, 2, ""), new ItemComandaDto(idCocina, 2, "")), false),
                UUID.randomUUID().toString(), "mesonero-it", null);
        assertThat(leerStockActual(ds, idBebida)).isEqualTo(2);

        // 3. Anulación ②: anularFuga restaura las 2 unidades restantes (+2 -> +4)
        var pendAntesFuga = repo.obtenerPendiente(comanda1.idPedido());
        repo.anularFuga(comanda1.idPedido(), pendAntesFuga.version(), "Cliente se retiró", "supervisor-it");
        assertThat(leerStockActual(ds, idBebida)).isEqualTo(4);

        // 4. Anulación ③: factura cobrada y anulada restaura sus 3 unidades (4 -> 1 -> 4)
        var comanda2 = repo.registrarComanda(
                new SolicitudComandaDto(0, 0, List.of(new ItemComandaDto(idBebida, 3, "")), 0, false, "RAPIDO"),
                UUID.randomUUID().toString(), "caja-it", null);
        assertThat(leerStockActual(ds, idBebida)).isEqualTo(1);
        var pend2 = repo.obtenerPendiente(comanda2.idPedido());
        BigDecimal monto = pend2.totalBs().setScale(2);
        repo.cobrar(comanda2.idPedido(), new SolicitudCobroDto(pend2.version(), "Cliente Inv", "V-55555555",
                        List.of(new PagoCobroDto("EFECTIVO_BS", "VES", monto, monto, BigDecimal.ZERO.setScale(2))), null),
                UUID.randomUUID().toString(), "caja-it");
        repo.anularFactura(comanda2.idPedido(), new SolicitudAnularFacturaDto(pend2.version(), "Error en factura"),
                UUID.randomUUID().toString(), "supervisor-it");
        assertThat(leerStockActual(ds, idBebida)).isEqualTo(4);
        assertThat(contarMovimientosInventario(ds, idBebida)).isEqualTo(5);
    }

    private static int leerStockActual(MysqlDataSource ds, int idPlato) throws Exception {
        try (Connection con = ds.getConnection();
             PreparedStatement ps = con.prepareStatement("SELECT stock_actual FROM platos WHERE id = ?")) {
            ps.setInt(1, idPlato);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    private static int contarMovimientosInventario(MysqlDataSource ds, int idPlato) throws Exception {
        try (Connection con = ds.getConnection();
             PreparedStatement ps = con.prepareStatement("SELECT COUNT(*) FROM inventario_movimientos WHERE id_plato = ?")) {
            ps.setInt(1, idPlato);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    private static int crearSalaUnica(MysqlDataSource ds, String marca) throws Exception {
        try (Connection con = ds.getConnection(); PreparedStatement ps = con.prepareStatement(
                "INSERT INTO salas(nombre,mesas,tipo) VALUES(?,4,'SALON')", Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, marca + " " + UUID.randomUUID());
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    private static int primerPlatoClasificado(MysqlDataSource ds) throws Exception {
        try (Connection con = ds.getConnection();
             PreparedStatement ps = con.prepareStatement(
                     "SELECT id FROM platos WHERE activo=1 AND precio_clasificado=1 ORDER BY id LIMIT 1");
             ResultSet rs = ps.executeQuery()) {
            assertThat(rs.next()).isTrue();
            return rs.getInt(1);
        }
    }

    @Test
    void reimpresionYReenvioInteligenteDeComandas() throws Exception {
        MysqlDataSource ds = dataSourceIntegracion();
        RepositorioPedidosJdbc repo = new RepositorioPedidosJdbc(ds);
        int sala = crearSalaUnica(ds, "Fase reenvio");
        int plato = primerPlatoClasificado(ds);

        var inicial = repo.registrarComanda(new SolicitudComandaDto(sala, 1,
                List.of(new ItemComandaDto(plato, 2, "término medio")), 0, true),
                UUID.randomUUID().toString(), "it", null);
        int idPedido = inicial.idPedido();
        assertThat(inicial.comanda().tipo()).isEqualTo("INICIAL");

        // Reimpresión: devuelve el incremento exacto persistido, sin crear marchas.
        var reimpresa = repo.reimprimirComanda(idPedido, 1, "it");
        assertThat(reimpresa.secuenciaMarcha()).isEqualTo(1);
        assertThat(reimpresa.comanda().tipo()).isEqualTo("INICIAL");
        assertThat(reimpresa.comanda().movimientos()).singleElement()
                .satisfies(m -> assertThat(m.accion()).isEqualTo("PREPARAR"))
                .satisfies(m -> assertThat(m.cantidad()).isEqualTo(2))
                .satisfies(m -> assertThat(m.comentario()).contains("término medio"));
        assertThatThrownBy(() -> repo.reimprimirComanda(idPedido, 9, "it"))
                .isInstanceOf(ExcepcionApi.class)
                .extracting(ex -> ((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.NO_ENCONTRADO);

        // Reenvío: crea una sola marcha nueva con los ítems preparables de la origen.
        var nueva = repo.reenviarComanda(idPedido, 1, "it");
        assertThat(nueva.repetida()).isFalse();
        assertThat(nueva.secuenciaMarcha()).isEqualTo(2);
        assertThat(nueva.comanda().tipo()).isEqualTo("INCREMENTO");
        assertThat(nueva.comanda().movimientos()).singleElement()
                .satisfies(m -> assertThat(m.accion()).isEqualTo("PREPARAR"))
                .satisfies(m -> assertThat(m.cantidad()).isEqualTo(2));

        // Segundo reenvío de la misma origen: repetida, sin marcha nueva en BD.
        var repetida = repo.reenviarComanda(idPedido, 1, "it");
        assertThat(repetida.repetida()).isTrue();
        assertThat(repetida.secuenciaMarcha()).isEqualTo(2);
        assertThat(repo.listarComandasEnviadas(idPedido)).hasSize(2);

        // La cuenta no cambió: mismo total y mismos detalles tras reenviar.
        var pendiente = repo.obtenerPendiente(idPedido);
        assertThat(pendiente.detalles()).singleElement()
                .satisfies(d -> assertThat(d.cantidad()).isEqualTo(2));

        // Origen que ya no es la última marcha y nunca se reenvió: bloqueada por duplicada.
        int sala2 = crearSalaUnica(ds, "Fase reenvio vigente");
        var otro = repo.registrarComanda(new SolicitudComandaDto(sala2, 1,
                List.of(new ItemComandaDto(plato, 1, "primero")), 0, true),
                UUID.randomUUID().toString(), "it", null);
        repo.registrarComanda(new SolicitudComandaDto(sala2, 1,
                List.of(new ItemComandaDto(plato, 1, "segundo")),
                repo.obtenerPendiente(otro.idPedido()).version(), true),
                UUID.randomUUID().toString(), "it", null);
        assertThatThrownBy(() -> repo.reenviarComanda(otro.idPedido(), 1, "it"))
                .isInstanceOf(ExcepcionApi.class)
                .extracting(ex -> ((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.VALIDACION);
        // La última sí puede reenviarse.
        assertThat(repo.reenviarComanda(otro.idPedido(), 2, "it").secuenciaMarcha()).isEqualTo(3);

        // Cuenta cerrada (facturada): el reenvío se bloquea, la reimpresión histórica sigue disponible.
        int sala3 = crearSalaUnica(ds, "Fase reenvio cerrada");
        var cerrado = repo.registrarComanda(new SolicitudComandaDto(sala3, 1,
                List.of(new ItemComandaDto(plato, 1, "para llevar")), 0, true),
                UUID.randomUUID().toString(), "it", null);
        try (Connection con = ds.getConnection(); PreparedStatement ps = con.prepareStatement(
                "UPDATE pedidos SET estado='FINALIZADO', cerrada_en=NOW() WHERE id=?")) {
            ps.setInt(1, cerrado.idPedido());
            ps.executeUpdate();
        }
        assertThatThrownBy(() -> repo.reenviarComanda(cerrado.idPedido(), 1, "it"))
                .isInstanceOf(ExcepcionApi.class)
                .extracting(ex -> ((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.VALIDACION);
        assertThat(repo.reimprimirComanda(cerrado.idPedido(), 1, "it").secuenciaMarcha()).isEqualTo(1);
    }

    @Test
    void cambiarMesaValidaConcurrenciaBloqueoCobroAuditoriaYDestinos() throws Exception {
        MysqlDataSource ds = dataSourceIntegracion();
        RepositorioPedidosJdbc repo = new RepositorioPedidosJdbc(ds);
        int salaOrigen = crearSalaUnica(ds, "Salon Cambio");
        int salaDestino = crearSalaUnica(ds, "Terraza Cambio");
        int plato = primerPlatoClasificado(ds);

        // Abrir cuenta en salaOrigen mesa 1
        var comanda1 = repo.registrarComanda(new SolicitudComandaDto(salaOrigen, 1,
                List.of(new ItemComandaDto(plato, 2, "sin cebolla")), 0, true),
                UUID.randomUUID().toString(), "it-maitre", null);
        int idPedido = comanda1.idPedido();
        int versionInicial = repo.obtenerPendiente(idPedido).version();

        // Ocupar mesa 2 en salaDestino para probar conflicto 409
        repo.registrarComanda(new SolicitudComandaDto(salaDestino, 2,
                List.of(new ItemComandaDto(plato, 1, "")), 0, true),
                UUID.randomUUID().toString(), "it-maitre", null);

        // 1. Mesa ocupada -> CONFLICTO (409)
        assertThatThrownBy(() -> repo.cambiarMesa(idPedido,
                new com.restaurante.shared.dto.SolicitudCambiarMesaDto(salaDestino, 2, versionInicial, "ocupada"),
                "Maitre Ana"))
                .isInstanceOf(ExcepcionApi.class)
                .extracting(ex -> ((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.CONFLICTO);

        // 2. Versión desactualizada -> CONFLICTO (409)
        assertThatThrownBy(() -> repo.cambiarMesa(idPedido,
                new com.restaurante.shared.dto.SolicitudCambiarMesaDto(salaOrigen, 3, versionInicial + 9, ""),
                "Maitre Ana"))
                .isInstanceOf(ExcepcionApi.class)
                .extracting(ex -> ((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.CONFLICTO);

        // 3. Misma mesa origen -> VALIDACION (400)
        assertThatThrownBy(() -> repo.cambiarMesa(idPedido,
                new com.restaurante.shared.dto.SolicitudCambiarMesaDto(salaOrigen, 1, versionInicial, ""),
                "Maitre Ana"))
                .isInstanceOf(ExcepcionApi.class)
                .extracting(ex -> ((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.VALIDACION);

        // 4. Bloqueo de cobro vigente -> CONFLICTO (409)
        String leaseVigente = "1|caja-1|Cajero Pedro|" + System.currentTimeMillis() + "|tok-vigente";
        assertThat(repo.compararYMutarBloqueoCobro(idPedido, null, leaseVigente)).isTrue();
        assertThatThrownBy(() -> repo.cambiarMesa(idPedido,
                new com.restaurante.shared.dto.SolicitudCambiarMesaDto(salaOrigen, 3, versionInicial, ""),
                "Maitre Ana"))
                .isInstanceOf(ExcepcionApi.class)
                .extracting(ex -> ((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.CONFLICTO);

        // 5. Bloqueo de cobro vencido (> 180s) -> permite traslado dentro de misma sala
        String leaseVencido = "1|caja-1|Cajero Pedro|" + (System.currentTimeMillis() - 240_000L) + "|tok-viejo";
        assertThat(repo.compararYMutarBloqueoCobro(idPedido, leaseVigente, leaseVencido)).isTrue();
        var resMismaSala = repo.cambiarMesa(idPedido,
                new com.restaurante.shared.dto.SolicitudCambiarMesaDto(salaOrigen, 3, versionInicial, "Piden mesa mas grande"),
                "Maitre Ana");
        assertThat(resMismaSala.idPedido()).isEqualTo(idPedido);
        assertThat(resMismaSala.idSalaOrigen()).isEqualTo(salaOrigen);
        assertThat(resMismaSala.numeroMesaOrigen()).isEqualTo(1);
        assertThat(resMismaSala.idSalaDestino()).isEqualTo(salaOrigen);
        assertThat(resMismaSala.numeroMesaDestino()).isEqualTo(3);
        assertThat(resMismaSala.nuevaVersion()).isEqualTo(versionInicial + 1);
        assertThat(resMismaSala.tieneComandasEnviadas()).isTrue();
        assertThat(resMismaSala.destinosCocinaAfectados()).contains("COCINA");

        // 6. Traslado entre salas (salaOrigen M-3 -> salaDestino M-4)
        var resOtraSala = repo.cambiarMesa(idPedido,
                new com.restaurante.shared.dto.SolicitudCambiarMesaDto(salaDestino, 4, resMismaSala.nuevaVersion(), ""),
                "Maitre Ana");
        assertThat(resOtraSala.idSalaDestino()).isEqualTo(salaDestino);
        assertThat(resOtraSala.numeroMesaDestino()).isEqualTo(4);
        assertThat(repo.obtenerPendiente(idPedido).idSala()).isEqualTo(salaDestino);
        assertThat(repo.obtenerPendiente(idPedido).numeroMesa()).isEqualTo(4);
        // Comandas intactas (sigue habiendo exactamente 1 marcha)
        assertThat(repo.listarComandasEnviadas(idPedido)).hasSize(1);

        // Verificar 2 registros de auditoría CAMBIO_MESA
        try (Connection con = ds.getConnection(); PreparedStatement ps = con.prepareStatement(
                "SELECT COUNT(*) FROM auditoria_pedidos WHERE id_pedido=? AND accion='CAMBIO_MESA'")) {
            ps.setInt(1, idPedido);
            try (ResultSet rs = ps.executeQuery()) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getInt(1)).isEqualTo(2);
            }
        }

        // 7. Pedido finalizado -> CONFLICTO (409)
        try (Connection con = ds.getConnection(); PreparedStatement ps = con.prepareStatement(
                "UPDATE pedidos SET estado='FINALIZADO', cerrada_en=NOW() WHERE id=?")) {
            ps.setInt(1, idPedido);
            ps.executeUpdate();
        }
        assertThatThrownBy(() -> repo.cambiarMesa(idPedido,
                new com.restaurante.shared.dto.SolicitudCambiarMesaDto(salaOrigen, 2, resOtraSala.nuevaVersion(), ""),
                "Maitre Ana"))
                .isInstanceOf(ExcepcionApi.class)
                .extracting(ex -> ((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.CONFLICTO);
    }

    @Test
    void unirMesasValidaConcurrenciaTotalesAuditoriaYHerencia() throws Exception {
        MysqlDataSource ds = dataSourceIntegracion();
        RepositorioPedidosJdbc repo = new RepositorioPedidosJdbc(ds);
        int salaBarra = crearSalaUnica(ds, "Barra Fusion");
        int salaSalon = crearSalaUnica(ds, "Salon Fusion");
        int plato = primerPlatoClasificado(ds);

        // Abrir cuenta origen (Barra M-1, 1 unidad) y destino (Salon M-2, 2 unidades)
        var cmdOrig = repo.registrarComanda(new SolicitudComandaDto(salaBarra, 1,
                List.of(new ItemComandaDto(plato, 1, "sin hielo")), 0, true),
                UUID.randomUUID().toString(), "it-maitre", null);
        var cmdDest = repo.registrarComanda(new SolicitudComandaDto(salaSalon, 2,
                List.of(new ItemComandaDto(plato, 2, "normal")), 0, true),
                UUID.randomUUID().toString(), "it-maitre", null);

        int idOrig = cmdOrig.idPedido();
        int idDest = cmdDest.idPedido();
        var pedOrigAntes = repo.obtenerPendiente(idOrig);
        var pedDestAntes = repo.obtenerPendiente(idDest);
        BigDecimal sumaEsperadaUsd = pedOrigAntes.total().add(pedDestAntes.total());

        // Asignar cliente fiscal al origen para verificar herencia cuando destino es Consumidor Final
        try (Connection con = ds.getConnection(); PreparedStatement ps = con.prepareStatement(
                "UPDATE pedidos SET cliente_nombre='Empresa ABC', cliente_documento='J-12345678-0' WHERE id=?")) {
            ps.setInt(1, idOrig);
            ps.executeUpdate();
        }

        // 1. Versión desactualizada -> CONFLICTO (409)
        assertThatThrownBy(() -> repo.unirMesas(idOrig,
                new com.restaurante.shared.dto.SolicitudUnirMesasDto(idDest, pedOrigAntes.version() + 5, pedDestAntes.version(), ""),
                "Maitre Ana"))
                .isInstanceOf(ExcepcionApi.class)
                .extracting(ex -> ((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.CONFLICTO);

        // 2. Bloqueo de cobro activo en destino -> CONFLICTO (409)
        String leaseDest = "1|caja-1|Cajero|" + System.currentTimeMillis() + "|tok-dest";
        assertThat(repo.compararYMutarBloqueoCobro(idDest, null, leaseDest)).isTrue();
        assertThatThrownBy(() -> repo.unirMesas(idOrig,
                new com.restaurante.shared.dto.SolicitudUnirMesasDto(idDest, pedOrigAntes.version(), pedDestAntes.version(), ""),
                "Maitre Ana"))
                .isInstanceOf(ExcepcionApi.class)
                .extracting(ex -> ((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.CONFLICTO);
        assertThat(repo.compararYMutarBloqueoCobro(idDest, leaseDest, null)).isTrue();

        // 3. Fusión exitosa Barra M-1 -> Salon M-2
        var res = repo.unirMesas(idOrig,
                new com.restaurante.shared.dto.SolicitudUnirMesasDto(idDest, pedOrigAntes.version(), pedDestAntes.version(), "Mismo grupo"),
                "Maitre Ana");
        assertThat(res.idPedidoOrigen()).isEqualTo(idOrig);
        assertThat(res.idPedidoDestino()).isEqualTo(idDest);
        assertThat(res.itemsTransferidos()).isEqualTo(1);
        assertThat(res.nuevaVersionDestino()).isEqualTo(pedDestAntes.version() + 1);
        assertThat(res.nuevoTotalUsd()).isEqualByComparingTo(sumaEsperadaUsd);
        assertThat(res.tieneComandasEnviadas()).isTrue();

        // 4. Verificar BD: destino conserva todas las líneas y heredó cliente; origen quedó ANULADO en 0.00 y mesa libre
        var pedDestDespues = repo.obtenerPendiente(idDest);
        assertThat(pedDestDespues.total()).isEqualByComparingTo(sumaEsperadaUsd);
        assertThat(pedDestDespues.detalles()).hasSize(2);
        assertThat(repo.listarPendientes(salaBarra)).isEmpty();

        try (Connection con = ds.getConnection()) {
            try (PreparedStatement ps = con.prepareStatement("SELECT estado, total, total_bs FROM pedidos WHERE id=?")) {
                ps.setInt(1, idOrig);
                try (ResultSet rs = ps.executeQuery()) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getString("estado")).isEqualTo("ANULADO");
                    assertThat(rs.getBigDecimal("total")).isEqualByComparingTo(BigDecimal.ZERO);
                    assertThat(rs.getBigDecimal("total_bs")).isEqualByComparingTo(BigDecimal.ZERO);
                }
            }
            try (PreparedStatement ps = con.prepareStatement("SELECT cliente_nombre, cliente_documento FROM pedidos WHERE id=?")) {
                ps.setInt(1, idDest);
                try (ResultSet rs = ps.executeQuery()) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getString("cliente_nombre")).isEqualTo("Empresa ABC");
                    assertThat(rs.getString("cliente_documento")).isEqualTo("J-12345678-0");
                }
            }
            try (PreparedStatement ps = con.prepareStatement(
                    "SELECT COUNT(*) FROM auditoria_pedidos WHERE id_pedido IN (?,?) AND accion='FUSION_MESA'")) {
                ps.setInt(1, idOrig);
                ps.setInt(2, idDest);
                try (ResultSet rs = ps.executeQuery()) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getInt(1)).isEqualTo(2);
                }
            }
        }
    }

    @Test
    void unionFisicaBloqueaMesaSecundariaSoportaCadenaDesvinculaYLiberaAlCobrar() throws Exception {
        MysqlDataSource ds = dataSourceIntegracion();
        RepositorioPedidosJdbc repo = new RepositorioPedidosJdbc(ds);
        var repoCat = new com.restaurante.backend.catalogo.RepositorioCatalogoJdbc(ds);
        int sala = crearSalaUnica(ds, "Salon Union Fisica");
        int plato = primerPlatoClasificado(ds);

        // 3 mesas abiertas: M-1, M-2, M-3 (sala tiene 4 mesas)
        var cmd1 = repo.registrarComanda(new SolicitudComandaDto(sala, 1,
                List.of(new ItemComandaDto(plato, 1, "m1")), 0, true), UUID.randomUUID().toString(), "it-maitre", null);
        var cmd2 = repo.registrarComanda(new SolicitudComandaDto(sala, 2,
                List.of(new ItemComandaDto(plato, 1, "m2")), 0, true), UUID.randomUUID().toString(), "it-maitre", null);
        var cmd3 = repo.registrarComanda(new SolicitudComandaDto(sala, 3,
                List.of(new ItemComandaDto(plato, 1, "m3")), 0, true), UUID.randomUUID().toString(), "it-maitre", null);
        int id1 = cmd1.idPedido();
        int id2 = cmd2.idPedido();
        int id3 = cmd3.idPedido();

        // 1. Unir M-1 -> M-2 manteniendo M-1 ocupada físicamente
        var r1 = repo.unirMesas(id1, new com.restaurante.shared.dto.SolicitudUnirMesasDto(
                id2, repo.obtenerPendiente(id1).version(), repo.obtenerPendiente(id2).version(), "Mesas juntas", true), "Maitre");
        assertThat(r1.mesaOrigenMantenidaOcupada()).isTrue();

        // M-1 aparece ocupada como secundaria de M-2 en listarMesas
        var mesas1 = repoCat.listarMesas(sala);
        var m1 = mesas1.stream().filter(m -> m.numMesa() == 1).findFirst().orElseThrow();
        assertThat(m1.ocupada()).isTrue();
        assertThat(m1.esMesaUnidaSecundaria()).isTrue();
        assertThat(m1.idPedidoUnidaA()).isEqualTo(id2);
        assertThat(m1.numMesaUnidaA()).isEqualTo(2);

        // 2. Bloqueos: crear comanda, cambiarMesa y dividirCuenta hacia M-1 deben fallar con CONFLICTO
        assertThatThrownBy(() -> repo.registrarComanda(new SolicitudComandaDto(sala, 1,
                List.of(new ItemComandaDto(plato, 1, "bloqueado")), 0, true), UUID.randomUUID().toString(), "it-caja", null))
                .isInstanceOf(ExcepcionApi.class)
                .extracting(ex -> ((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.CONFLICTO);
        assertThatThrownBy(() -> repo.cambiarMesa(id3,
                new com.restaurante.shared.dto.SolicitudCambiarMesaDto(sala, 1, repo.obtenerPendiente(id3).version(), ""), "Maitre"))
                .isInstanceOf(ExcepcionApi.class)
                .extracting(ex -> ((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.CONFLICTO);

        // 3. Fusión en cadena: M-2 -> M-3 con unión física -> tanto M-1 como M-2 apuntan a M-3
        var r2 = repo.unirMesas(id2, new com.restaurante.shared.dto.SolicitudUnirMesasDto(
                id3, repo.obtenerPendiente(id2).version(), repo.obtenerPendiente(id3).version(), "Cadena", true), "Maitre");
        assertThat(r2.mesaOrigenMantenidaOcupada()).isTrue();
        var mesas2 = repoCat.listarMesas(sala);
        assertThat(mesas2.stream().filter(m -> m.numMesa() == 1).findFirst().orElseThrow().idPedidoUnidaA()).isEqualTo(id3);
        assertThat(mesas2.stream().filter(m -> m.numMesa() == 2).findFirst().orElseThrow().idPedidoUnidaA()).isEqualTo(id3);

        // 4. Desvincular manualmente solo M-1: M-1 queda libre, M-2 sigue unida a M-3
        var desv = repo.desvincularMesaUnida(sala, 1, "Maitre");
        assertThat(desv.estabaVinculada()).isTrue();
        assertThat(desv.idPedidoPrincipal()).isEqualTo(id3);
        var mesas3 = repoCat.listarMesas(sala);
        assertThat(mesas3.stream().filter(m -> m.numMesa() == 1).findFirst().orElseThrow().ocupada()).isFalse();
        assertThat(mesas3.stream().filter(m -> m.numMesa() == 2).findFirst().orElseThrow().idPedidoUnidaA()).isEqualTo(id3);

        // 5. Cobrar M-3 libera automáticamente M-2 (ambas quedan libres, 0 claves residuales)
        var ped3 = repo.obtenerPendiente(id3);
        repo.cobrar(id3, new SolicitudCobroDto(
                ped3.version(), "Consumidor Final", "V-00000000",
                List.of(new PagoCobroDto("TRANSFERENCIA", "VES", ped3.totalBs(), ped3.totalBs(), BigDecimal.ZERO)), null),
                UUID.randomUUID().toString(), "Caja");
        var mesas4 = repoCat.listarMesas(sala);
        assertThat(mesas4.stream().filter(m -> m.numMesa() == 2).findFirst().orElseThrow().ocupada()).isFalse();
        assertThat(mesas4.stream().filter(m -> m.numMesa() == 3).findFirst().orElseThrow().ocupada()).isFalse();
    }

    @Test
    void transferirItemsParcialYTotalValidaTotalesConcurrenciaYAuditoria() throws Exception {
        MysqlDataSource ds = dataSourceIntegracion();
        RepositorioPedidosJdbc repo = new RepositorioPedidosJdbc(ds);
        int sala = crearSalaUnica(ds, "Salon Transferencia");
        int plato = primerPlatoClasificado(ds);

        // Mesa 1: 3 unidades; Mesa 2: 1 unidad
        var cmd1 = repo.registrarComanda(new SolicitudComandaDto(sala, 1,
                List.of(new ItemComandaDto(plato, 3, "término medio")), 0, true),
                UUID.randomUUID().toString(), "it-maitre", null);
        var cmd2 = repo.registrarComanda(new SolicitudComandaDto(sala, 2,
                List.of(new ItemComandaDto(plato, 1, "")), 0, true),
                UUID.randomUUID().toString(), "it-maitre", null);

        int idOrig = cmd1.idPedido();
        int idDest = cmd2.idPedido();
        var ped1 = repo.obtenerPendiente(idOrig);
        var ped2 = repo.obtenerPendiente(idDest);
        int idDetOrig = ped1.detalles().get(0).id();
        BigDecimal sumaTotalAntes = ped1.total().add(ped2.total());

        // 1. Transferencia parcial: 1 de 3 unidades pasa de Mesa 1 -> Mesa 2
        var resParcial = repo.transferirItems(idOrig,
                new com.restaurante.shared.dto.SolicitudTransferirItemsDto(
                        idDest, ped1.version(), ped2.version(),
                        List.of(new com.restaurante.shared.dto.ItemTransferenciaDto(idDetOrig, 1)),
                        "Cliente se movió"),
                "Maitre Ana");

        assertThat(resParcial.origenCerradoPorVacio()).isFalse();
        assertThat(resParcial.itemsTransferidos()).singleElement()
                .satisfies(it -> assertThat(it.cantidad()).isEqualTo(1));
        assertThat(resParcial.nuevoTotalOrigenUsd().add(resParcial.nuevoTotalDestinoUsd()))
                .isEqualByComparingTo(sumaTotalAntes);

        var ped1TrasParcial = repo.obtenerPendiente(idOrig);
        var ped2TrasParcial = repo.obtenerPendiente(idDest);
        assertThat(ped1TrasParcial.detalles()).singleElement()
                .satisfies(d -> assertThat(d.cantidad()).isEqualTo(2));
        assertThat(ped2TrasParcial.detalles()).hasSize(2);

        // 2. Transferencia del resto (2 unidades) -> cierra origen automáticamente como ANULADO en 0.00
        var resTotal = repo.transferirItems(idOrig,
                new com.restaurante.shared.dto.SolicitudTransferirItemsDto(
                        idDest, ped1TrasParcial.version(), ped2TrasParcial.version(),
                        List.of(new com.restaurante.shared.dto.ItemTransferenciaDto(idDetOrig, 2)),
                        "Resto transferido"),
                "Maitre Ana");

        assertThat(resTotal.origenCerradoPorVacio()).isTrue();
        assertThat(resTotal.nuevoTotalOrigenUsd()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(resTotal.nuevoTotalDestinoUsd()).isEqualByComparingTo(sumaTotalAntes);

        try (Connection con = ds.getConnection(); PreparedStatement ps = con.prepareStatement(
                "SELECT COUNT(*) FROM auditoria_pedidos WHERE id_pedido IN (?,?) AND accion='TRANSFERENCIA_ITEMS'")) {
            ps.setInt(1, idOrig);
            ps.setInt(2, idDest);
            try (ResultSet rs = ps.executeQuery()) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getInt(1)).isEqualTo(4);
            }
        }
    }

    @Test
    void dividirCuentaEnSubcuentaRapidaYEnMesaLibreValidaTotalesYAuditoria() throws Exception {
        MysqlDataSource ds = dataSourceIntegracion();
        RepositorioPedidosJdbc repo = new RepositorioPedidosJdbc(ds);
        int sala = crearSalaUnica(ds, "Salon Division");
        int plato = primerPlatoClasificado(ds);

        // Mesa 1 con 4 unidades
        var cmd = repo.registrarComanda(new SolicitudComandaDto(sala, 1,
                List.of(new ItemComandaDto(plato, 4, "para compartir")), 0, true),
                UUID.randomUUID().toString(), "it-maitre", null);
        int idOrig = cmd.idPedido();
        var pedAntes = repo.obtenerPendiente(idOrig);
        int idDet = pedAntes.detalles().get(0).id();
        BigDecimal totalOriginal = pedAntes.total();

        // 1. Intentar separar TODAS las 4 unidades -> VALIDACION (400)
        assertThatThrownBy(() -> repo.dividirCuenta(idOrig,
                new com.restaurante.shared.dto.SolicitudDividirCuentaDto(
                        pedAntes.version(),
                        List.of(new com.restaurante.shared.dto.ItemTransferenciaDto(idDet, 4)),
                        null, null, ""),
                "Maitre Ana"))
                .isInstanceOf(ExcepcionApi.class)
                .extracting(ex -> ((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.VALIDACION);

        // 2. Dividir 1 unidad hacia cuenta independiente (RAPIDO, sin ocupar otra mesa)
        var resRapido = repo.dividirCuenta(idOrig,
                new com.restaurante.shared.dto.SolicitudDividirCuentaDto(
                        pedAntes.version(),
                        List.of(new com.restaurante.shared.dto.ItemTransferenciaDto(idDet, 1)),
                        null, null, "Factura separada 1"),
                "Maitre Ana");
        assertThat(resRapido.tipoPedidoNuevo()).isEqualTo("RAPIDO");
        assertThat(resRapido.idPedidoNuevo()).isPositive();
        assertThat(resRapido.nuevoTotalOrigenUsd().add(resRapido.totalNuevoUsd()))
                .isEqualByComparingTo(totalOriginal);

        // 3. Dividir 1 unidad más hacia Mesa 2 libre (tipo MESA)
        var resMesaLibre = repo.dividirCuenta(idOrig,
                new com.restaurante.shared.dto.SolicitudDividirCuentaDto(
                        resRapido.nuevaVersionOrigen(),
                        List.of(new com.restaurante.shared.dto.ItemTransferenciaDto(idDet, 1)),
                        sala, 2, "Se sentaron aparte"),
                "Maitre Ana");
        assertThat(resMesaLibre.tipoPedidoNuevo()).isEqualTo("MESA");
        assertThat(resMesaLibre.numeroMesaDestino()).isEqualTo(2);
        assertThat(resMesaLibre.nuevoTotalOrigenUsd()
                .add(resRapido.totalNuevoUsd())
                .add(resMesaLibre.totalNuevoUsd()))
                .isEqualByComparingTo(totalOriginal);

        try (Connection con = ds.getConnection(); PreparedStatement ps = con.prepareStatement(
                "SELECT COUNT(*) FROM auditoria_pedidos WHERE id_pedido IN (?,?,?) AND accion='DIVISION_CUENTA'")) {
            ps.setInt(1, idOrig);
            ps.setInt(2, resRapido.idPedidoNuevo());
            ps.setInt(3, resMesaLibre.idPedidoNuevo());
            try (ResultSet rs = ps.executeQuery()) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getInt(1)).isEqualTo(4);
            }
        }
    }

    @Test
    void reasignarMesoneroValidaActivoConcurrenciaBloqueoYAuditoria() throws Exception {
        MysqlDataSource ds = dataSourceIntegracion();
        RepositorioPedidosJdbc repo = new RepositorioPedidosJdbc(ds);
        int sala = crearSalaUnica(ds, "Salon Mesonero");
        int plato = primerPlatoClasificado(ds);

        int idMesActivo;
        int idMesInactivo;
        try (Connection con = ds.getConnection()) {
            try (PreparedStatement ps = con.prepareStatement(
                    "INSERT INTO mesoneros(nombre_completo, cedula, activo, eliminado) VALUES('Maria Relevo', ?, 1, 0)",
                    Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, "V-" + (System.nanoTime() % 90_000_000L));
                ps.executeUpdate();
                try (ResultSet rs = ps.getGeneratedKeys()) { rs.next(); idMesActivo = rs.getInt(1); }
            }
            try (PreparedStatement ps = con.prepareStatement(
                    "INSERT INTO mesoneros(nombre_completo, cedula, activo, eliminado) VALUES('Pedro Inactivo', ?, 0, 0)",
                    Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, "V-" + ((System.nanoTime() + 1) % 90_000_000L));
                ps.executeUpdate();
                try (ResultSet rs = ps.getGeneratedKeys()) { rs.next(); idMesInactivo = rs.getInt(1); }
            }
        }

        var cmd = repo.registrarComanda(new SolicitudComandaDto(sala, 1,
                List.of(new ItemComandaDto(plato, 1, "")), 0, true),
                UUID.randomUUID().toString(), "it-maitre", null);
        int idPedido = cmd.idPedido();
        int versionInicial = repo.obtenerPendiente(idPedido).version();

        // 1. Mesonero inactivo -> VALIDACION (400)
        assertThatThrownBy(() -> repo.reasignarMesonero(idPedido,
                new com.restaurante.shared.dto.SolicitudReasignarMesoneroDto(idMesInactivo, versionInicial, ""),
                "Maitre Ana"))
                .isInstanceOf(ExcepcionApi.class)
                .extracting(ex -> ((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.VALIDACION);

        // 2. Reasignación válida a mesonero activo
        var res = repo.reasignarMesonero(idPedido,
                new com.restaurante.shared.dto.SolicitudReasignarMesoneroDto(idMesActivo, versionInicial, "Cambio turno tarde"),
                "Maitre Ana");
        assertThat(res.idMesoneroNuevo()).isEqualTo(idMesActivo);
        assertThat(res.nombreMesoneroNuevo()).isEqualTo("Maria Relevo");
        assertThat(res.nuevaVersion()).isEqualTo(versionInicial + 1);

        // 3. Reasignar al mismo mesonero ya asignado -> VALIDACION (400)
        assertThatThrownBy(() -> repo.reasignarMesonero(idPedido,
                new com.restaurante.shared.dto.SolicitudReasignarMesoneroDto(idMesActivo, res.nuevaVersion(), ""),
                "Maitre Ana"))
                .isInstanceOf(ExcepcionApi.class)
                .extracting(ex -> ((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.VALIDACION);

        try (Connection con = ds.getConnection(); PreparedStatement ps = con.prepareStatement(
                "SELECT COUNT(*) FROM auditoria_pedidos WHERE id_pedido=? AND accion='REASIGNACION_MESONERO'")) {
            ps.setInt(1, idPedido);
            try (ResultSet rs = ps.executeQuery()) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getInt(1)).isEqualTo(1);
            }
        }
    }

    @Test
    void matrizCruzadaAnexarAliasPreFacturaYPorLimpiarEnMysql() throws Exception {
        MysqlDataSource ds = dataSourceIntegracion();
        RepositorioPedidosJdbc repo = new RepositorioPedidosJdbc(ds);
        var repoCat = new com.restaurante.backend.catalogo.RepositorioCatalogoJdbc(ds);
        int sala = crearSalaUnica(ds, "Salon Matriz");
        int plato = primerPlatoClasificado(ds);

        // 0. Activar estado opcional mesa_estado_por_limpiar = 1 para probar el ciclo completo
        try (Connection con = ds.getConnection(); PreparedStatement ps = con.prepareStatement(
                "INSERT INTO configuracion_sistema(clave, valor, descripcion) VALUES('mesa_estado_por_limpiar','1','IT') "
                        + "ON DUPLICATE KEY UPDATE valor='1'")) {
            ps.executeUpdate();
        }
        try {
            // 1. Abrir cuenta en Mesa 1 con 2 unidades
            var cmd = repo.registrarComanda(new SolicitudComandaDto(sala, 1,
                    List.of(new ItemComandaDto(plato, 2, "matriz")), 0, true),
                    UUID.randomUUID().toString(), "it-maitre", null);
            int idPed = cmd.idPedido();

            // 2. Anexar Mesa 4 libre (idempotente en segunda llamada)
            var resAnexo1 = repo.anexarMesaLibre(idPed,
                    new com.restaurante.shared.dto.SolicitudAnexarMesaLibreDto(sala, 4, "Grupo 8"), "Maitre Ana");
            assertThat(resAnexo1.yaEstabaAnexada()).isFalse();
            var resAnexo2 = repo.anexarMesaLibre(idPed,
                    new com.restaurante.shared.dto.SolicitudAnexarMesaLibreDto(sala, 4, "Grupo 8"), "Maitre Ana");
            assertThat(resAnexo2.yaEstabaAnexada()).isTrue();

            // 3. Guardar alias sanitizado y marcar pre-factura (primera vez conserva timestamp)
            String alias = repo.actualizarAliasPedido(idPed, "Cumpleaños Ana", "Maitre Ana");
            assertThat(alias).isEqualTo("Cumpleaños Ana");
            long ts1 = repo.marcarPreFactura(idPed, "Maitre Ana");
            Thread.sleep(25);
            long ts2 = repo.marcarPreFactura(idPed, "Maitre Ana");
            assertThat(ts2).isEqualTo(ts1);

            // 4. listarMesas expone mesasAnexas, aliasGrupo, minutosPreFactura y la secundaria unida
            var mesas = repoCat.listarMesas(sala);
            var m1 = mesas.stream().filter(m -> m.numMesa() == 1).findFirst().orElseThrow();
            var m4 = mesas.stream().filter(m -> m.numMesa() == 4).findFirst().orElseThrow();
            assertThat(m1.mesasAnexas()).hasSize(1);
            assertThat(m1.aliasGrupo()).isEqualTo("Cumpleaños Ana");
            assertThat(m1.minutosPreFactura()).isNotNull();
            assertThat(m4.esMesaUnidaSecundaria()).isTrue();
            assertThat(m4.idPedidoUnidaA()).isEqualTo(idPed);

            // 5. Dividir cuenta (1 unidad a cuenta independiente) conserva la anexa en el pedido principal
            var pedAntesDiv = repo.obtenerPendiente(idPed);
            int idDet = pedAntesDiv.detalles().get(0).id();
            var resDiv = repo.dividirCuenta(idPed,
                    new com.restaurante.shared.dto.SolicitudDividirCuentaDto(
                            pedAntesDiv.version(),
                            List.of(new com.restaurante.shared.dto.ItemTransferenciaDto(idDet, 1)),
                            null, null, "Split parcial"),
                    "Maitre Ana");
            assertThat(resDiv.idPedidoNuevo()).isPositive();
            var m4PostDiv = repoCat.listarMesas(sala).stream().filter(m -> m.numMesa() == 4).findFirst().orElseThrow();
            assertThat(m4PostDiv.idPedidoUnidaA()).isEqualTo(idPed);

            // 6. Cobrar el pedido principal libera la anexa, borra alias/prefactura y marca M1 + M4 'porLimpiar'
            var pedCobro = repo.obtenerPendiente(idPed);
            var pago = new com.restaurante.shared.dto.PagoCobroDto(
                    "TRANSFERENCIA", "VES", pedCobro.totalBs(), pedCobro.totalBs(), BigDecimal.ZERO, "", 1);
            repo.cobrar(idPed, new com.restaurante.shared.dto.SolicitudCobroDto(
                    pedCobro.version(), "Cliente IT", "V-12345678", List.of(pago), ""),
                    UUID.randomUUID().toString(), "Cajero IT");

            var mesasPostCobro = repoCat.listarMesas(sala);
            var m1Post = mesasPostCobro.stream().filter(m -> m.numMesa() == 1).findFirst().orElseThrow();
            var m4Post = mesasPostCobro.stream().filter(m -> m.numMesa() == 4).findFirst().orElseThrow();
            assertThat(m1Post.ocupada()).isFalse();
            assertThat(m1Post.porLimpiar()).isTrue();
            assertThat(m4Post.ocupada()).isFalse();
            assertThat(m4Post.esMesaUnidaSecundaria()).isFalse();
            assertThat(m4Post.porLimpiar()).isTrue();

            // Verificar 0 claves huérfanas alias/prefactura del pedido cobrado
            try (Connection con = ds.getConnection()) {
                assertThat(MetadatosMesaBackendJdbc.consultarAliasActivos(con)).doesNotContainKey(idPed);
                assertThat(MetadatosMesaBackendJdbc.consultarPreFacturasActivas(con)).doesNotContainKey(idPed);
            }

            // 7. Marcar M1 lista -> libre; abrir pedido en M4 auto-limpia su marca 'porLimpiar'
            assertThat(repo.marcarMesaLista(sala, 1, "Mesonero IT")).isTrue();
            assertThat(repo.marcarMesaLista(sala, 1, "Mesonero IT")).isFalse(); // idempotente
            var m1Lista = repoCat.listarMesas(sala).stream().filter(m -> m.numMesa() == 1).findFirst().orElseThrow();
            assertThat(m1Lista.porLimpiar()).isFalse();

            repo.registrarComanda(new SolicitudComandaDto(sala, 4,
                    List.of(new ItemComandaDto(plato, 1, "auto-clear")), 0, true),
                    UUID.randomUUID().toString(), "it-maitre", null);
            var m4Reabierta = repoCat.listarMesas(sala).stream().filter(m -> m.numMesa() == 4).findFirst().orElseThrow();
            assertThat(m4Reabierta.ocupada()).isTrue();
            assertThat(m4Reabierta.porLimpiar()).isFalse();
        } finally {
            try (Connection con = ds.getConnection(); PreparedStatement ps = con.prepareStatement(
                    "UPDATE configuracion_sistema SET valor='0' WHERE clave='mesa_estado_por_limpiar'")) {
                ps.executeUpdate();
            }
        }
    }
}
