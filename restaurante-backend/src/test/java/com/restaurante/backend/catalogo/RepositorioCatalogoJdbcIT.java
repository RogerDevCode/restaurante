package com.restaurante.backend.catalogo;

import com.mysql.cj.jdbc.MysqlDataSource;
import com.restaurante.shared.catalogo.ReglasCatalogo;
import com.restaurante.shared.dto.CategoriaDto;
import com.restaurante.shared.dto.MesaDto;
import com.restaurante.shared.dto.PlatoDto;
import com.restaurante.shared.dto.ResultadoActualizacionPreciosPlatoDto;
import com.restaurante.shared.dto.SalaDto;
import com.restaurante.shared.dto.SolicitudGuardarCategoriaDto;
import com.restaurante.shared.dto.SolicitudGuardarPlatoDto;
import com.restaurante.shared.dto.SolicitudGuardarSalaDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Pruebas de integración de {@link RepositorioCatalogoJdbc} contra MySQL 8.4 efímero
 * ({@code restaurante_test} en puerto {@code 3307}).
 */
class RepositorioCatalogoJdbcIT {

    private static MysqlDataSource dataSourceIntegracion() {
        String url = System.getProperty("DB_URL",
                "jdbc:mysql://127.0.0.1:3307/restaurante_test?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC");
        String user = System.getProperty("DB_USER", "restaurante_test_app");
        String pass = System.getProperty("DB_PASSWORD", "test_only_app_password");
        assertThat(url).matches("jdbc:mysql://127\\.0\\.0\\.1:3307/restaurante_test(?:\\?.*)?");

        MysqlDataSource ds = new MysqlDataSource();
        ds.setURL(url);
        ds.setUser(user);
        ds.setPassword(pass);
        return ds;
    }

    @Test
    void cicloCompletoSalasCategoriasPlatosYPropagacionConMysql84() throws Exception {
        MysqlDataSource ds = dataSourceIntegracion();
        RepositorioCatalogoJdbc repo = new RepositorioCatalogoJdbc(ds);

        // 1. Salas CRUD + límites + protección FK 1451
        SalaDto barra = repo.registrarSala(new SolicitudGuardarSalaDto("Barra IT", 500, "BARRA"));
        assertThat(barra.tipo()).isEqualTo("BARRA");
        assertThat(barra.mesas()).isEqualTo(500);
        SalaDto barraMod = repo.modificarSala(barra.id(), new SolicitudGuardarSalaDto("Barra Mod", 1, "BARRA"));
        assertThat(barraMod.nombre()).isEqualTo("Barra Mod");
        assertThat(repo.listarSalas()).extracting(SalaDto::id).contains(barra.id());
        repo.eliminarSala(barra.id());
        assertThat(repo.listarSalas()).extracting(SalaDto::id).doesNotContain(barra.id());

        // Sala referenciada por un pedido no se puede eliminar (FK 1451 -> 409 CONFLICTO)
        SalaDto salaConPedido = repo.registrarSala(new SolicitudGuardarSalaDto("Sala Con Pedido IT", 4, "SALON"));

        // 2. Categorías: General, color único, reasignación atómica
        CategoriaDto general = repo.obtenerCategoriaGeneral();
        assertThat(ReglasCatalogo.esCategoriaGeneral(general.nombre())).isTrue();
        assertThatThrownBy(() -> repo.eliminarCategoria(general.id()))
                .isInstanceOf(ExcepcionApi.class)
                .satisfies(ex -> assertThat(((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.CONFLICTO));

        CategoriaDto catA = repo.registrarCategoria(new SolicitudGuardarCategoriaDto("Grill IT", "#12AB34", 20, true));
        CategoriaDto catB = repo.registrarCategoria(new SolicitudGuardarCategoriaDto("Fusión IT", "#98FE76", 21, true));
        assertThatThrownBy(() -> repo.registrarCategoria(new SolicitudGuardarCategoriaDto("Otro Color", "#12ab34", 22, true)))
                .isInstanceOf(ExcepcionApi.class)
                .satisfies(ex -> assertThat(((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.CONFLICTO));

        // 3. Platos: registro con tasa autoritativa de BD, asignación categoría/favorito, renombre con migración de satélite
        PlatoDto plato = repo.registrarPlato(new SolicitudGuardarPlatoDto(
                "Parrilla IT", "USD", new BigDecimal("10.00"), "2026-12-03", true, false, null));
        assertThat(plato.precioUsd()).isEqualByComparingTo("10.00");
        assertThat(plato.precioVes()).isPositive();
        assertThat(repo.asignarCategoriaPlato("Parrilla IT", catA.id())).isTrue();
        assertThat(repo.marcarFavorito("Parrilla IT", true)).isTrue();

        assertThatThrownBy(() -> repo.registrarPlato(new SolicitudGuardarPlatoDto(
                "  parrilla it ", "USD", new BigDecimal("11.00"), "2026-12-03", true, false, null)))
                .isInstanceOf(ExcepcionApi.class)
                .satisfies(ex -> assertThat(((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.CONFLICTO));

        // Reasignación atómica de catA -> catB
        assertThat(repo.desactivarCategoriaConReasignacion(catA.id(), catB.id())).isTrue();
        assertThat(repo.buscarCategoria(catA.id()).orElseThrow().activo()).isFalse();
        assertThat(repo.buscarCategoria(catB.id()).orElseThrow().platosAsociados()).isGreaterThanOrEqualTo(1);

        // Renombrar debe migrar plato_categoria y plato_favorito sin huérfanos
        PlatoDto renombrado = repo.modificarPlato(plato.id(), new SolicitudGuardarPlatoDto(
                "Parrilla Especial IT", "USD", new BigDecimal("12.00"), "2026-12-03", true, false, null));
        assertThat(renombrado.idCategoria()).isEqualTo(catB.id());
        assertThat(renombrado.favorito()).isTrue();

        // 4. Propagación atómica de precio a pedidos abiertos (tasa 40.0000, IVA 16%) + idempotencia + rollback
        int idPedidoMixto;
        int idDetalleCongelado;
        int idDetalleNoEnlazado;
        int idPedidoLegacyEnlazado;
        try (Connection con = ds.getConnection()) {
            // Pedido mixto: línea enlazada + línea congelada + línea heredada sin id_plato
            try (PreparedStatement ps = con.prepareStatement(
                    """
                    INSERT INTO pedidos (
                        id_sala, num_mesa, fecha, total, subtotal, iva_porcentaje, iva_monto,
                        tasa_cambio, subtotal_bs, iva_bs, total_bs, usuario, estado, cerrada_en, version_precio
                    ) VALUES (?, 1, NOW(), 0.00, 0.00, 16.00, 0.00, 40.0000, 0.00, 0.00, 0.00, 'IT', 'PENDIENTE', NULL, 1)
                    """, Statement.RETURN_GENERATED_KEYS)) {
                ps.setInt(1, salaConPedido.id());
                ps.executeUpdate();
                try (ResultSet rs = ps.getGeneratedKeys()) {
                    rs.next();
                    idPedidoMixto = rs.getInt(1);
                }
            }
            try (PreparedStatement ps = con.prepareStatement(
                    """
                    INSERT INTO detalle_pedidos (
                        id_pedido, id_plato, nombre, precio, cantidad, aplica_iva,
                        moneda_base, precio_incluye_iva, iva_porcentaje, precio_congelado
                    ) VALUES (?, ?, 'Parrilla Especial IT', 12.00, 2, 1, 'USD', 0, 16.00, 0)
                    """)) {
                ps.setInt(1, idPedidoMixto);
                ps.setInt(2, plato.id());
                ps.executeUpdate();
            }
            try (PreparedStatement ps = con.prepareStatement(
                    """
                    INSERT INTO detalle_pedidos (
                        id_pedido, id_plato, nombre, precio, cantidad, aplica_iva,
                        moneda_base, precio_incluye_iva, iva_porcentaje, precio_congelado
                    ) VALUES (?, ?, 'Parrilla Congelada', 12.00, 1, 0, 'USD', 0, 0.00, 1)
                    """, Statement.RETURN_GENERATED_KEYS)) {
                ps.setInt(1, idPedidoMixto);
                ps.setInt(2, plato.id());
                ps.executeUpdate();
                try (ResultSet rs = ps.getGeneratedKeys()) {
                    rs.next();
                    idDetalleCongelado = rs.getInt(1);
                }
            }
            try (PreparedStatement ps = con.prepareStatement(
                    """
                    INSERT INTO detalle_pedidos (
                        id_pedido, id_plato, nombre, precio, cantidad, aplica_iva,
                        moneda_base, precio_incluye_iva, iva_porcentaje, precio_congelado
                    ) VALUES (?, NULL, 'Sopa Legacy', 100.00, 1, 0, NULL, NULL, NULL, 0)
                    """, Statement.RETURN_GENERATED_KEYS)) {
                ps.setInt(1, idPedidoMixto);
                ps.executeUpdate();
                try (ResultSet rs = ps.getGeneratedKeys()) {
                    rs.next();
                    idDetalleNoEnlazado = rs.getInt(1);
                }
            }

            // Pedido con detalle enlazado (id_plato > 0) sin clasificar para probar rollback completo si coincide el plato
            try (PreparedStatement ps = con.prepareStatement(
                    """
                    INSERT INTO pedidos (
                        id_sala, num_mesa, fecha, total, subtotal, iva_porcentaje, iva_monto,
                        tasa_cambio, subtotal_bs, iva_bs, total_bs, usuario, estado, cerrada_en, version_precio
                    ) VALUES (?, 2, NOW(), 0.00, 0.00, 16.00, 0.00, 40.0000, 0.00, 0.00, 0.00, 'IT', 'PENDIENTE', NULL, 1)
                    """, Statement.RETURN_GENERATED_KEYS)) {
                ps.setInt(1, salaConPedido.id());
                ps.executeUpdate();
                try (ResultSet rs = ps.getGeneratedKeys()) {
                    rs.next();
                    idPedidoLegacyEnlazado = rs.getInt(1);
                }
            }
        }

        // FK 1451 sobre salaConPedido y protección de mesas ocupadas (pedido en mesa 2 -> no puede bajar a 1)
        assertThatThrownBy(() -> repo.eliminarSala(salaConPedido.id()))
                .isInstanceOf(ExcepcionApi.class)
                .satisfies(ex -> assertThat(((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.CONFLICTO));
        assertThatThrownBy(() -> repo.modificarSala(salaConPedido.id(),
                new SolicitudGuardarSalaDto("Sala Con Pedido IT", 1, "SALON")))
                .isInstanceOf(ExcepcionApi.class)
                .satisfies(ex -> assertThat(((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.CONFLICTO));

        List<MesaDto> mesasSalaPedido = repo.listarMesas(salaConPedido.id());
        assertThat(mesasSalaPedido).hasSize(4);
        assertThat(mesasSalaPedido.get(0).ocupada()).isTrue();
        assertThat(mesasSalaPedido.get(0).idPedidoPendiente()).isEqualTo(idPedidoMixto);
        assertThat(mesasSalaPedido.get(3).ocupada()).isFalse();

        assertThat(repo.contarPedidosAbiertosConPlato(plato.id())).isEqualTo(1);

        // Ejecutar propagación idempotente (tasa pedido 40.0000: 2 * 15.00 USD exento? Con IVA 16% sin incluir -> 2*15=30 USD + 4.80 = 34.80*40=1392.00 Bs + cong 12*40=480.00 + legacy 100.00 = 1972.00 Bs)
        String idemKey = "f4-it-" + UUID.randomUUID();
        SolicitudGuardarPlatoDto solRecal = new SolicitudGuardarPlatoDto(
                "Parrilla Final IT", "USD", new BigDecimal("15.00"), "2026-12-03", true, false, idemKey);

        ResultadoActualizacionPreciosPlatoDto res1 = repo.modificarPlatoYRecalcularPendientes(plato.id(), solRecal, "Chef IT");
        assertThat(res1.aplicadaPorIdempotencia()).isFalse();
        assertThat(res1.pedidosRecalculados()).isEqualTo(1);
        assertThat(res1.pedidosAfectados()).containsExactly(idPedidoMixto);
        assertThat(res1.totalNuevoVes()).isEqualByComparingTo("1972.00");

        // Verificar en BD que la línea congelada se mantuvo en 12.00 y la no enlazada se auto-congeló
        try (Connection con = ds.getConnection();
             PreparedStatement ps = con.prepareStatement("SELECT precio, precio_congelado FROM detalle_pedidos WHERE id = ?")) {
            ps.setInt(1, idDetalleCongelado);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                assertThat(rs.getBigDecimal("precio")).isEqualByComparingTo("12.00");
                assertThat(rs.getInt("precio_congelado")).isEqualTo(1);
            }
            ps.setInt(1, idDetalleNoEnlazado);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                assertThat(rs.getInt("precio_congelado")).isEqualTo(1);
            }
        }

        // Replay idempotente con la misma clave y parámetros exactos retorna aplicadaPorIdempotencia = true
        ResultadoActualizacionPreciosPlatoDto replay = repo.modificarPlatoYRecalcularPendientes(plato.id(), solRecal, "Chef IT");
        assertThat(replay.aplicadaPorIdempotencia()).isTrue();
        assertThat(replay.pedidosAfectados()).containsExactly(idPedidoMixto);
        assertThat(replay.lineasNoEnlazadasOmitidas()).isEqualTo(res1.lineasNoEnlazadasOmitidas());

        // Conflicto de idempotencia con precio diferente O distinto régimen IVA/nombre
        assertThatThrownBy(() -> repo.modificarPlatoYRecalcularPendientes(
                plato.id(),
                new SolicitudGuardarPlatoDto("Parrilla Final IT", "USD", new BigDecimal("16.00"),
                        "2026-12-03", true, false, idemKey),
                "Chef IT"))
                .isInstanceOf(ExcepcionApi.class)
                .satisfies(ex -> assertThat(((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.CONFLICTO));
        assertThatThrownBy(() -> repo.modificarPlatoYRecalcularPendientes(
                plato.id(),
                new SolicitudGuardarPlatoDto("Parrilla Final IT", "USD", new BigDecimal("15.00"),
                        "2026-12-03", true, true, idemKey),
                "Chef IT"))
                .isInstanceOf(ExcepcionApi.class)
                .satisfies(ex -> assertThat(((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.CONFLICTO));

        // Plato inactivo homónimo NO puede editarse ni destruir categoría/favorito del activo
        PlatoDto inactivo = repo.registrarPlato(new SolicitudGuardarPlatoDto(
                "Homonimo IT", "USD", new BigDecimal("8.00"), "2026-12-03", true, false, null));
        assertThat(repo.desactivarPlato(inactivo.id())).isTrue();
        PlatoDto activoHomonimo = repo.registrarPlato(new SolicitudGuardarPlatoDto(
                "Homonimo IT", "USD", new BigDecimal("9.00"), "2026-12-03", true, false, null));
        assertThat(repo.asignarCategoriaPlato("Homonimo IT", catB.id())).isTrue();
        assertThat(repo.marcarFavorito("Homonimo IT", true)).isTrue();
        assertThatThrownBy(() -> repo.modificarPlato(inactivo.id(), new SolicitudGuardarPlatoDto(
                "Homonimo Robado IT", "USD", new BigDecimal("8.00"), "2026-12-03", true, false, null)))
                .isInstanceOf(ExcepcionApi.class)
                .satisfies(ex -> assertThat(((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.CONFLICTO));
        PlatoDto activoIntacto = repo.buscarPlatoActivoPorNombre("Homonimo IT").orElseThrow();
        assertThat(activoIntacto.idCategoria()).isEqualTo(catB.id());
        assertThat(activoIntacto.favorito()).isTrue();

        // Asignar categoría o favorito a plato inexistente falla con 404 NO_ENCONTRADO
        assertThatThrownBy(() -> repo.asignarCategoriaPlato("Plato Fantasma IT", catB.id()))
                .isInstanceOf(ExcepcionApi.class)
                .satisfies(ex -> assertThat(((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.NO_ENCONTRADO));
        assertThatThrownBy(() -> repo.marcarFavorito("Plato Fantasma IT", true))
                .isInstanceOf(ExcepcionApi.class)
                .satisfies(ex -> assertThat(((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.NO_ENCONTRADO));

        // Rollback atómico ante detalle enlazado sin clasificar en idPedidoLegacyEnlazado
        PlatoDto platoOtro = repo.registrarPlato(new SolicitudGuardarPlatoDto(
                "Plato Sano IT", "USD", new BigDecimal("5.00"), "2026-12-03", true, false, null));
        try (Connection con = ds.getConnection();
             PreparedStatement ps = con.prepareStatement(
                     """
                     INSERT INTO detalle_pedidos (
                         id_pedido, id_plato, nombre, precio, cantidad, aplica_iva,
                         moneda_base, precio_incluye_iva, iva_porcentaje, precio_congelado
                     ) VALUES (?, ?, 'Parrilla Final IT', 15.00, 1, 1, 'USD', 0, 16.00, 0),
                              (?, ?, 'Plato Roto', 5.00, 1, 1, NULL, NULL, NULL, 0)
                     """)) {
            ps.setInt(1, idPedidoLegacyEnlazado);
            ps.setInt(2, plato.id());
            ps.setInt(3, idPedidoLegacyEnlazado);
            ps.setInt(4, platoOtro.id());
            ps.executeUpdate();
        }
        assertThatThrownBy(() -> repo.modificarPlatoYRecalcularPendientes(
                plato.id(),
                new SolicitudGuardarPlatoDto("Parrilla Rollback IT", "USD", new BigDecimal("20.00"),
                        "2026-12-03", true, false, null),
                "Chef IT"))
                .isInstanceOf(ExcepcionApi.class)
                .satisfies(ex -> assertThat(((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.CONFLICTO));

        // El plato NO debe haber cambiado a 20.00 tras el rollback
        PlatoDto trasRollback = repo.buscarPlatoActivoPorNombre("Parrilla Final IT").orElseThrow();
        assertThat(trasRollback.precioUsd()).isEqualByComparingTo("15.00");

        // Desactivar / reactivar / listarInactivos y concurrencia segura sin deadlocks no manejados
        assertThat(repo.desactivarPlato(platoOtro.id())).isTrue();
        assertThat(repo.listarPlatosInactivos()).extracting(PlatoDto::id).contains(platoOtro.id());
        assertThat(repo.reactivarPlato(platoOtro.id())).isTrue();

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch listo = new CountDownLatch(2);
        try {
            List<Future<PlatoDto>> futs = pool.invokeAll(List.<Callable<PlatoDto>>of(
                    () -> {
                        listo.countDown();
                        listo.await();
                        return repo.modificarPlatoYRecalcularPendientes(
                                platoOtro.id(),
                                new SolicitudGuardarPlatoDto("Plato Sano A", "USD", new BigDecimal("6.00"),
                                        "2026-12-03", true, false, null),
                                "T1").productoActualizado();
                    },
                    () -> {
                        listo.countDown();
                        listo.await();
                        return repo.modificarPlato(
                                platoOtro.id(),
                                new SolicitudGuardarPlatoDto("Plato Sano B", "USD", new BigDecimal("7.00"),
                                        "2026-12-03", true, false, null));
                    }
            ));
            for (Future<PlatoDto> fut : futs) {
                assertThat(fut.get().id()).isEqualTo(platoOtro.id());
            }
        } finally {
            pool.shutdownNow();
        }

        // Verificar persistencia final de idPedidoMixto en BD
        try (Connection con = ds.getConnection();
             PreparedStatement ps = con.prepareStatement("SELECT total_bs, version_precio FROM pedidos WHERE id = ?")) {
            ps.setInt(1, idPedidoMixto);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                assertThat(rs.getBigDecimal("total_bs")).isEqualByComparingTo("1972.00");
                assertThat(rs.getInt("version_precio")).isEqualTo(2);
            }
        }
    }
    @Test
    void destinoCocinaCategoriaYPlatoPersisteYHeredaConMysql84() throws Exception {
        MysqlDataSource ds = dataSourceIntegracion();
        RepositorioCatalogoJdbc repo = new RepositorioCatalogoJdbc(ds);

        // Categoría «no cocina» y su vuelta a «sí cocina» persisten.
        CategoriaDto bebidas = repo.registrarCategoria(new SolicitudGuardarCategoriaDto(
                "Bebidas Destino IT", "#12AB35", 30, true, Boolean.FALSE));
        assertThat(bebidas.vaACocina()).isFalse();
        CategoriaDto bebidasSi = repo.modificarCategoria(bebidas.id(), new SolicitudGuardarCategoriaDto(
                "Bebidas Destino IT", "#12AB35", 30, true, Boolean.TRUE));
        assertThat(bebidasSi.vaACocina()).isTrue();
        repo.modificarCategoria(bebidas.id(), new SolicitudGuardarCategoriaDto(
                "Bebidas Destino IT", "#12AB35", 30, true, Boolean.FALSE));

        // Plato heredado (override null) en categoría «no cocina» ⇒ resuelve a false.
        PlatoDto heredado = repo.registrarPlato(new SolicitudGuardarPlatoDto(
                "Gaseosa Destino IT", "USD", new BigDecimal("3.00"), "2026-12-15", false, Boolean.FALSE, null,
                false, 0, 0, null));
        assertThat(repo.asignarCategoriaPlato("Gaseosa Destino IT", bebidas.id())).isTrue();
        PlatoDto leido = repo.buscarPlatoActivoPorNombre("Gaseosa Destino IT").orElseThrow();
        assertThat(leido.enviarCocina()).isNull();
        assertThat(leido.categoriaVaACocina()).isFalse();
        assertThat(ReglasCatalogo.resolverEnviarCocina(leido.enviarCocina(), leido.categoriaVaACocina())).isFalse();

        // Override explícito del plato gana sobre su categoría en ambos sentidos.
        PlatoDto forzado = repo.modificarPlato(heredado.id(), new SolicitudGuardarPlatoDto(
                "Gaseosa Destino IT", "USD", new BigDecimal("3.00"), "2026-12-15", false, Boolean.FALSE, null,
                false, 0, 0, Boolean.TRUE));
        assertThat(forzado.enviarCocina()).isTrue();
        assertThat(forzado.categoriaVaACocina()).isFalse();
        PlatoDto releido = repo.buscarPlatoActivoPorNombre("Gaseosa Destino IT").orElseThrow();
        assertThat(ReglasCatalogo.resolverEnviarCocina(releido.enviarCocina(), releido.categoriaVaACocina())).isTrue();

        PlatoDto volverHeredar = repo.modificarPlato(heredado.id(), new SolicitudGuardarPlatoDto(
                "Gaseosa Destino IT", "USD", new BigDecimal("3.00"), "2026-12-15", false, Boolean.FALSE, null,
                false, 0, 0, null));
        assertThat(volverHeredar.enviarCocina()).isNull();
    }
}
