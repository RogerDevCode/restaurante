package com.restaurante.swing.cliente;

import Modelo.DetallePedido;
import Modelo.Pedidos;
import Modelo.PedidosRepositorio;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.restaurante.shared.dto.DetallePedidoDto;
import com.restaurante.shared.dto.PedidoDto;
import com.restaurante.shared.dto.ResultadoComandaDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * Matriz combinatoria del fix D1 en el adaptador remoto (R1/R2/R4):
 * persistido × destino (ids de línea, cantidades agregadas/split, comentario
 * en caso/espacios/NFC-NFD, toggle de cocina, variantes, líneas faltantes o
 * sobrantes, reintento tras respuesta perdida). En cada celda se fija si el
 * adaptador emite o no el PUT de ajuste.
 */
class AdaptadorPedidosHttpCombinatorioTest {

    private HttpServer server;
    private ClienteHttpBackend client;
    private AdaptadorPedidosHttp adapter;
    private final AtomicReference<PedidoDto> persistido = new AtomicReference<>();
    private final AtomicInteger puts = new AtomicInteger();
    private final AtomicReference<String> ultimoBody = new AtomicReference<>();
    private final AtomicInteger versionRespuesta = new AtomicInteger(1);

    @BeforeEach
    void iniciarServidorStub() throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/v1/pedidos/41", exchange -> {
            byte[] response = mapper.writeValueAsBytes(persistido.get());
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, response.length);
            try (OutputStream output = exchange.getResponseBody()) { output.write(response); }
        });
        server.createContext("/api/v1/pedidos/41/comanda", exchange -> {
            puts.incrementAndGet();
            ultimoBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] response = mapper.writeValueAsBytes(new ResultadoComandaDto(
                    41, 2, 4, 1, 99, 3, versionRespuesta.get(), false));
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(201, response.length);
            try (OutputStream output = exchange.getResponseBody()) { output.write(response); }
        });
        server.start();
        client = new ClienteHttpBackend(
                URI.create("http://127.0.0.1:" + server.getAddress().getPort()), Duration.ofSeconds(2));
        adapter = new AdaptadorPedidosHttp(client, () -> "token", mock(PedidosRepositorio.class));
        persistido.set(pedidoCon(List.of(lineaPersistida(8, 9, "Arepa", 2, "sin cebolla", "", true))));
        versionRespuesta.set(4);
    }

    @AfterEach
    void detenerServidorStub() throws Exception {
        if (client != null) client.close();
        if (server != null) server.stop(0);
    }

    @Test
    void matrizSinCambiosNuncaEmitePut() {
        record Caso(String nombre, java.util.function.Supplier<List<DetallePedido>> destino) {}
        List<Caso> casos = List.of(
                new Caso("identica sin id de linea", () -> List.of(destino(0, 9, "Arepa", 2, "sin cebolla", true))),
                new Caso("identica con id de linea persistido", () -> List.of(destino(8, 9, "Arepa", 2, "sin cebolla", true))),
                new Caso("comentario en mayusculas", () -> List.of(destino(0, 9, "Arepa", 2, "SIN CEBOLLA", true))),
                new Caso("comentario con espacios laterales", () -> List.of(destino(0, 9, "Arepa", 2, "  sin cebolla  ", true))),
                new Caso("comentario capitalizado", () -> List.of(destino(0, 9, "Arepa", 2, "Sin Cebolla", true))),
                new Caso("split x1+x1 mismo comentario", () -> List.of(
                        destino(0, 9, "Arepa", 1, "sin cebolla", true),
                        destino(0, 9, "Arepa", 1, "sin cebolla", true))),
                new Caso("split x1+x1 comentarios con caso distinto", () -> List.of(
                        destino(0, 9, "Arepa", 1, "SIN CEBOLLA", true),
                        destino(0, 9, "Arepa", 1, " sin cebolla ", true))),
                new Caso("nombre del plato con caso distinto", () -> List.of(destino(0, 9, "AREPA", 2, "sin cebolla", true)))
        );
        for (Caso caso : casos) {
            puts.set(0);
            var resultado = adapter.actualizarPedidoCompletoConMarcha(41, new Pedidos(), caso.destino().get(), true);
            assertThat(puts.get()).as("caso sin cambios: %s", caso.nombre()).isZero();
            assertThat(resultado.guardado()).as(caso.nombre()).isTrue();
            assertThat(resultado.marcha()).as(caso.nombre()).isNull();
        }
        // NFC persistido vs NFD en destino (jamón compuesto vs descompuesto).
        persistido.set(pedidoCon(List.of(lineaPersistida(8, 9, "Arepa", 1, "jamón", "", true))));
        puts.set(0);
        String nfd = Normalizer.normalize("jamón", Normalizer.Form.NFD);
        adapter.actualizarPedidoCompletoConMarcha(41, new Pedidos(),
                List.of(destino(0, 9, "Arepa", 1, nfd, true)), true);
        assertThat(puts.get()).as("NFC vs NFD").isZero();

        // Comentario nulo en destino contra persistido vacío.
        persistido.set(pedidoCon(List.of(lineaPersistida(8, 9, "Arepa", 1, "", "", true))));
        puts.set(0);
        var sinNota = destino(0, 9, "Arepa", 1, null, true);
        adapter.actualizarPedidoCompletoConMarcha(41, new Pedidos(), List.of(sinNota), true);
        assertThat(puts.get()).as("comentario nulo vs vacío").isZero();

        // Persistido con dos líneas: destino en orden inverso, una con id y otra sin id.
        persistido.set(pedidoCon(List.of(
                lineaPersistida(8, 9, "Arepa", 1, "sin cebolla", "", true),
                lineaPersistida(12, 10, "Jugo", 3, "", "", false))));
        puts.set(0);
        adapter.actualizarPedidoCompletoConMarcha(41, new Pedidos(), List.of(
                destino(0, 10, "Jugo", 3, "", false),
                destino(8, 9, "Arepa", 1, "SIN CEBOLLA", true)), true);
        assertThat(puts.get()).as("orden inverso + ids mezclados").isZero();

        // Variantes: solo cambia el caso del texto snapshot.
        persistido.set(pedidoCon(List.of(lineaPersistida(8, 9, "Arepa", 1, "", "Con queso", true))));
        puts.set(0);
        var conVariantes = destino(0, 9, "Arepa", 1, "", true);
        conVariantes.setVariantes("CON QUESO");
        adapter.actualizarPedidoCompletoConMarcha(41, new Pedidos(), List.of(conVariantes), true);
        assertThat(puts.get()).as("variantes solo caso").isZero();
    }

    @Test
    void matrizConCambiosEmiteExactamenteUnPut() {
        record Caso(String nombre, List<DetallePedido> destino) {}
        var conIdsVariantes = destino(0, 9, "Arepa", 2, "sin cebolla", true);
        conIdsVariantes.setIdsOpcionesVariantes(List.of(5));
        var variantesDistintas = destino(0, 9, "Arepa", 2, "sin cebolla", true);
        variantesDistintas.setVariantes("Con jamon");
        List<Caso> casos = List.of(
                new Caso("cantidad mayor", List.of(destino(0, 9, "Arepa", 3, "sin cebolla", true))),
                new Caso("cantidad menor", List.of(destino(0, 9, "Arepa", 1, "sin cebolla", true))),
                new Caso("comentario distinto", List.of(destino(0, 9, "Arepa", 2, "con todo", true))),
                new Caso("comentario con doble espacio interno", List.of(destino(0, 9, "Arepa", 2, "sin  cebolla", true))),
                new Caso("toggle cocina a false", List.of(destino(0, 9, "Arepa", 2, "sin cebolla", false))),
                new Caso("linea extra de otro plato", List.of(
                        destino(0, 9, "Arepa", 2, "sin cebolla", true),
                        destino(0, 10, "Jugo", 1, "", true))),
                new Caso("split con una linea sin cocina", List.of(
                        destino(0, 9, "Arepa", 1, "sin cebolla", true),
                        destino(0, 9, "Arepa", 1, "sin cebolla", false))),
                new Caso("split con notas distintas", List.of(
                        destino(0, 9, "Arepa", 1, "sin cebolla", true),
                        destino(0, 9, "Arepa", 1, "con todo", true))),
                new Caso("ids de variantes presentes (no comparable)", List.of(conIdsVariantes)),
                new Caso("texto de variantes distinto", List.of(variantesDistintas))
        );
        for (Caso caso : casos) {
            puts.set(0);
            var resultado = adapter.actualizarPedidoCompletoConMarcha(41, new Pedidos(), caso.destino(), true);
            assertThat(puts.get()).as("caso con cambio: %s", caso.nombre()).isEqualTo(1);
            assertThat(resultado.guardado()).as(caso.nombre()).isTrue();
            assertThat(ultimoBody.get()).as(caso.nombre())
                    .contains("\"versionEsperada\":3");
        }
        // Falta una línea persistida (persistido de 2 líneas, destino de 1).
        persistido.set(pedidoCon(List.of(
                lineaPersistida(8, 9, "Arepa", 1, "sin cebolla", "", true),
                lineaPersistida(12, 10, "Jugo", 3, "", "", true))));
        puts.set(0);
        adapter.actualizarPedidoCompletoConMarcha(41, new Pedidos(),
                List.of(destino(0, 9, "Arepa", 1, "sin cebolla", true)), true);
        assertThat(puts.get()).as("falta una linea persistida").isEqualTo(1);
    }

    @Test
    void destinoVacioContraPersistidoEsValidacionSinPut() {
        // El DTO de ajuste exige 1..100 líneas: vaciar por esta vía se rechaza
        // antes de HTTP. La vista split bloquea este caso con aviso (R8).
        assertThatThrownBy(() -> adapter.actualizarPedidoCompletoConMarcha(
                41, new Pedidos(), List.of(), true))
                .isInstanceOfSatisfying(ExcepcionApi.class,
                        e -> assertThat(e.getCodigo()).isEqualTo(CodigoErrorApi.VALIDACION));
        assertThat(puts.get()).isZero();
    }

    @Test
    void lineaSinIdPlatoFallaValidacionSinPutAunqueElNombreCoincida() {
        var sinPlato = destino(0, null, "Arepa", 2, "sin cebolla", true);
        assertThatThrownBy(() -> adapter.actualizarPedidoCompletoConMarcha(
                41, new Pedidos(), List.of(sinPlato), true))
                .isInstanceOfSatisfying(ExcepcionApi.class,
                        e -> assertThat(e.getCodigo()).isEqualTo(CodigoErrorApi.VALIDACION));
        assertThat(puts.get()).isZero();
    }

    @Test
    void lineaConIdDesconocidoEsConflictoSinPut() {
        var desconocida = destino(999, 9, "Arepa", 2, "sin cebolla", true);
        assertThatThrownBy(() -> adapter.actualizarPedidoCompletoConMarcha(
                41, new Pedidos(), List.of(desconocida), true))
                .isInstanceOfSatisfying(ExcepcionApi.class,
                        e -> assertThat(e.getCodigo()).isEqualTo(CodigoErrorApi.CONFLICTO));
        assertThat(puts.get()).isZero();
    }

    @Test
    void reintentoTrasAjusteAplicadoSeAbsorbeSinSegundoPut() {
        // 1er intento: cambio real ⇒ PUT aplicado. La cookie de doble clic en
        // Cobrar reintenta con lo ya persistido (versión fresca): no debe
        // emitir un segundo PUT aunque la respuesta del 1º se hubiera perdido.
        var destino = List.of(destino(0, 9, "Arepa", 3, "sin cebolla", true));
        adapter.actualizarPedidoCompletoConMarcha(41, new Pedidos(), destino, true);
        assertThat(puts.get()).isEqualTo(1);

        persistido.set(pedidoConVersion(List.of(
                lineaPersistida(8, 9, "Arepa", 3, "sin cebolla", "", true)), 4));
        var segundo = adapter.actualizarPedidoCompletoConMarcha(41, new Pedidos(), destino, true);
        assertThat(puts.get()).as("reintento absorbido").isEqualTo(1);
        assertThat(segundo.guardado()).isTrue();

        // Y al revés: si luego hay un cambio real nuevo, vuelve a emitir PUT.
        adapter.actualizarPedidoCompletoConMarcha(41, new Pedidos(),
                List.of(destino(0, 9, "Arepa", 4, "sin cebolla", true)), true);
        assertThat(puts.get()).as("cambio posterior vuelve a emitir").isEqualTo(2);
        assertThat(ultimoBody.get()).contains("\"versionEsperada\":4");
    }

    @Test
    void dobleLlamadaSinCambiosNoTocaLegado() {
        var destino = List.of(destino(0, 9, "Arepa", 2, "SIN CEBOLLA", true));
        adapter.actualizarPedidoCompletoConMarcha(41, new Pedidos(), destino, true);
        adapter.actualizarPedidoCompletoConMarcha(41, new Pedidos(), destino, true);
        assertThat(puts.get()).isZero();
    }

    private static PedidoDto pedidoCon(List<DetallePedidoDto> lineas) {
        return pedidoConVersion(lineas, 3);
    }

    private static PedidoDto pedidoConVersion(List<DetallePedidoDto> lineas, int version) {
        return new PedidoDto(41, 2, 4, "MESA", "PENDIENTE", version,
                new BigDecimal("16.00"), new BigDecimal("10.00"), new BigDecimal("1.60"),
                new BigDecimal("11.60"), new BigDecimal("40.00"), new BigDecimal("400.00"),
                new BigDecimal("64.00"), new BigDecimal("464.00"), "ana", "2026-12-03", lineas);
    }

    private static DetallePedidoDto lineaPersistida(int id, Integer idPlato, String nombre, int cantidad,
                                                    String comentario, String variantes, boolean enviarCocina) {
        return new DetallePedidoDto(id, idPlato, nombre, new BigDecimal("10.00"), cantidad, comentario,
                "USD", true, false, new BigDecimal("16.00"), false, variantes, enviarCocina);
    }

    private static DetallePedido destino(int idLinea, Integer idPlato, String nombre, int cantidad,
                                         String comentario, boolean enviarCocina) {
        DetallePedido d = new DetallePedido(idLinea, nombre, new BigDecimal("10.00"), cantidad, comentario, 41);
        d.setIdPlato(idPlato);
        d.setEnviarCocina(enviarCocina);
        return d;
    }
}
