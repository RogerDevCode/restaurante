package com.restaurante.swing.cliente;

import Modelo.Categoria;
import Modelo.DataAccessException;
import Modelo.ErrorAplicacionException;
import Modelo.Platos;
import Modelo.ResultadoActualizacionPrecios;
import Modelo.Salas;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.restaurante.shared.dto.CategoriaDto;
import com.restaurante.shared.dto.ConteoPedidosPlatoDto;
import com.restaurante.shared.dto.ErrorApiDto;
import com.restaurante.shared.dto.MesaDto;
import com.restaurante.shared.dto.PlatoDto;
import com.restaurante.shared.dto.ResultadoActualizacionPreciosPlatoDto;
import com.restaurante.shared.dto.SalaDto;
import com.restaurante.shared.dto.SolicitudAsignarCategoriaPlatoDto;
import com.restaurante.shared.dto.SolicitudFavoritoDto;
import com.restaurante.shared.dto.SolicitudGuardarPlatoDto;
import com.restaurante.shared.dto.SolicitudGuardarSalaDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AdaptadorCatalogoHttpTest {

    private HttpServer servidor;
    private ObjectMapper mapper;
    private URI baseUri;

    @BeforeEach
    void setUp() throws Exception {
        mapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        servidor.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        servidor.start();
        baseUri = URI.create("http://127.0.0.1:" + servidor.getAddress().getPort());
    }

    @AfterEach
    void tearDown() {
        if (servidor != null) {
            servidor.stop(0);
        }
    }

    @Test
    void adaptadorEjecutaSalasCategoriasPlatosYFavoritosConBearerYCodificaQuery() throws Exception {
        AtomicReference<String> ultimoAuth = new AtomicReference<>();
        AtomicReference<String> queryPlatos = new AtomicReference<>();
        AtomicReference<SolicitudGuardarPlatoDto> ultimaSolRecal = new AtomicReference<>();
        AtomicReference<SolicitudFavoritoDto> ultimaSolFav = new AtomicReference<>();
        AtomicReference<SolicitudAsignarCategoriaPlatoDto> ultimaSolAsig = new AtomicReference<>();

        servidor.createContext("/api/v1/salas", ex -> {
            ultimoAuth.set(ex.getRequestHeaders().getFirst("Authorization"));
            String path = ex.getRequestURI().getPath();
            if ("GET".equals(ex.getRequestMethod()) && path.endsWith("/mesas")) {
                responder(ex, 200, List.of(new MesaDto(1, "Barra 1", "B", 1, "B-1", "BARRA", true, false, null, null)));
                return;
            }
            switch (ex.getRequestMethod()) {
                case "GET" -> responder(ex, 200, List.of(new SalaDto(1, "Barra 1", 6, "BARRA")));
                case "POST" -> {
                    SolicitudGuardarSalaDto sol = mapper.readValue(ex.getRequestBody(), SolicitudGuardarSalaDto.class);
                    responder(ex, 201, new SalaDto(9, sol.nombre(), sol.mesas(), sol.tipo()));
                }
                case "PUT" -> {
                    SolicitudGuardarSalaDto sol = mapper.readValue(ex.getRequestBody(), SolicitudGuardarSalaDto.class);
                    responder(ex, 200, new SalaDto(9, sol.nombre(), sol.mesas(), sol.tipo()));
                }
                case "DELETE" -> {
                    if (path.endsWith("/99")) {
                        responder(ex, 409, ErrorApiDto.of(CodigoErrorApi.CONFLICTO,
                                "Sala en uso", path, Instant.now(), Map.of()));
                    } else {
                        responderVacio(ex, 204);
                    }
                }
                default -> responderVacio(ex, 405);
            }
        });

        servidor.createContext("/api/v1/mesas", ex -> responder(ex, 200,
                List.of(new MesaDto(1, "Barra 1", "B", 1, "B-1", "BARRA", true, true, 55, "Luis"))));

        servidor.createContext("/api/v1/categorias", ex -> {
            String path = ex.getRequestURI().getPath();
            String query = ex.getRequestURI().getQuery();
            if ("GET".equals(ex.getRequestMethod()) && path.endsWith("/general")) {
                responder(ex, 200, new CategoriaDto(1, "General", "#6B7280", 0, true, 2));
            } else if ("GET".equals(ex.getRequestMethod()) && path.endsWith("/999")) {
                responder(ex, 404, ErrorApiDto.of(CodigoErrorApi.NO_ENCONTRADO,
                        "No existe", path, Instant.now(), Map.of()));
            } else if ("GET".equals(ex.getRequestMethod()) && path.endsWith("/2")) {
                responder(ex, 200, new CategoriaDto(2, "Bebidas", "#2563EB", 1, true, 4));
            } else if ("GET".equals(ex.getRequestMethod()) && path.endsWith("/por-nombre")) {
                responder(ex, 200, new CategoriaDto(2, "Bebidas", "#2563EB", 1, true, 4));
            } else if ("GET".equals(ex.getRequestMethod())) {
                boolean todas = query != null && query.contains("incluirInactivas=true");
                responder(ex, 200, todas
                        ? List.of(
                                new CategoriaDto(1, "General", "#6B7280", 0, true, 2),
                                new CategoriaDto(3, "Inactiva", "#E45A4E", 2, false, 0))
                        : List.of(new CategoriaDto(1, "General", "#6B7280", 0, true, 2)));
            } else if ("POST".equals(ex.getRequestMethod()) && path.endsWith("/desactivar-reasignar")) {
                responderVacio(ex, 204);
            } else if ("POST".equals(ex.getRequestMethod())) {
                responder(ex, 201, new CategoriaDto(4, "Postres", "#A270DB", 3, true, 0));
            } else if ("PATCH".equals(ex.getRequestMethod())) {
                responder(ex, 200, Map.of("id", 4, "activo", false));
            } else if ("PUT".equals(ex.getRequestMethod())) {
                responder(ex, 200, new CategoriaDto(4, "Postres", "#A270DB", 3, true, 0));
            } else if ("DELETE".equals(ex.getRequestMethod())) {
                responderVacio(ex, 204);
            }
        });

        PlatoDto platoDto = new PlatoDto(
                5, "Tequeños", "2026-12-03", "USD",
                new BigDecimal("6.50"), new BigDecimal("6.50"), new BigDecimal("260.00"),
                true, false, true, true, null,
                2, "Bebidas", "#2563EB", true, new BigDecimal("20.00")
        );

        servidor.createContext("/api/v1/platos", ex -> {
            String path = ex.getRequestURI().getPath();
            String query = ex.getRequestURI().getRawQuery();
            if ("GET".equals(ex.getRequestMethod()) && path.endsWith("/activo")) {
                if (query != null && query.contains("Inexistente")) {
                    responder(ex, 404, ErrorApiDto.of(CodigoErrorApi.NO_ENCONTRADO, "No", path, Instant.now(), Map.of()));
                } else {
                    responder(ex, 200, platoDto);
                }
            } else if ("GET".equals(ex.getRequestMethod()) && path.endsWith("/inactivos")) {
                responder(ex, 200, List.of(platoDto));
            } else if ("GET".equals(ex.getRequestMethod()) && path.endsWith("/pedidos-abiertos")) {
                responder(ex, 200, new ConteoPedidosPlatoDto(5, 2));
            } else if ("GET".equals(ex.getRequestMethod())) {
                queryPlatos.set(query);
                responder(ex, 200, List.of(platoDto));
            } else if ("PUT".equals(ex.getRequestMethod()) && path.endsWith("/categoria")) {
                ultimaSolAsig.set(mapper.readValue(ex.getRequestBody(), SolicitudAsignarCategoriaPlatoDto.class));
                responderVacio(ex, 204);
            } else if ("PUT".equals(ex.getRequestMethod()) && path.endsWith("/recalcular")) {
                SolicitudGuardarPlatoDto sol = mapper.readValue(ex.getRequestBody(), SolicitudGuardarPlatoDto.class);
                ultimaSolRecal.set(sol);
                responder(ex, 200, new ResultadoActualizacionPreciosPlatoDto(
                        platoDto, 2, new BigDecimal("100.00"), new BigDecimal("130.00"), List.of(1, 2), 1, false));
            } else if ("POST".equals(ex.getRequestMethod()) && path.endsWith("/reactivar")) {
                responderVacio(ex, 204);
            } else if ("POST".equals(ex.getRequestMethod())) {
                responder(ex, 201, platoDto);
            } else if ("PUT".equals(ex.getRequestMethod())) {
                responder(ex, 200, platoDto);
            } else if ("DELETE".equals(ex.getRequestMethod())) {
                responderVacio(ex, 204);
            }
        });

        servidor.createContext("/api/v1/favoritos", ex -> {
            ultimaSolFav.set(mapper.readValue(ex.getRequestBody(), SolicitudFavoritoDto.class));
            responderVacio(ex, 204);
        });

        try (ClienteHttpBackend cliente = new ClienteHttpBackend(baseUri, Duration.ofSeconds(3))) {
            AdaptadorCatalogoHttp adaptador = new AdaptadorCatalogoHttp(cliente, () -> "tok.cat.1");

            // Salas
            Salas nueva = new Salas(0, "Barra Vip", 6, "BARRA");
            assertThat(adaptador.salas().registrar(nueva)).isTrue();
            assertThat(nueva.getId()).isEqualTo(9);
            assertThat(adaptador.salas().listar()).extracting(Salas::getTipo).containsExactly("BARRA");
            assertThat(adaptador.salas().modificar(nueva)).isTrue();
            assertThat(adaptador.salas().eliminar(9)).isTrue();
            assertThat(ultimoAuth.get()).isEqualTo("Bearer tok.cat.1");
            assertThatThrownBy(() -> adaptador.salas().eliminar(99))
                    .isInstanceOf(ErrorAplicacionException.class)
                    .isNotInstanceOf(DataAccessException.class);

            // Categorías
            assertThat(adaptador.categorias().listar()).hasSize(1);
            assertThat(adaptador.categorias().listarTodas()).hasSize(2);
            assertThat(adaptador.categorias().obtenerGeneral().isGeneral()).isTrue();
            assertThat(adaptador.categorias().buscar(999)).isNull();
            assertThat(adaptador.categorias().contarPlatosEnCategoria(2)).isEqualTo(4);
            assertThat(adaptador.categorias().categoriaEnUso(2)).isTrue();
            assertThat(adaptador.categorias().desactivarConReasignacion(2, 1)).isTrue();
            assertThat(adaptador.categorias().cambiarEstadoActivo(4, false)).isTrue();
            assertThat(adaptador.categorias().asignarPlato("Tequeños", 2)).isTrue();
            assertThat(ultimaSolAsig.get().idCategoria()).isEqualTo(2);
            assertThat(adaptador.categorias().quitarAsignacionPlato("Tequeños")).isTrue();
            assertThat(ultimaSolAsig.get().idCategoria()).isNull();

            // Platos + URL encoding + recálculo idempotente
            List<Platos> venta = adaptador.platos().listarPlatosParaVenta("Café & Pan", "2026-12-03");
            assertThat(venta).hasSize(1);
            assertThat(queryPlatos.get()).contains("soloVenta=true").contains("Caf%C3%A9");
            assertThat(adaptador.platos().buscarActivoPorNombre("Inexistente")).isEmpty();
            assertThat(adaptador.platos().buscarActivoPorNombre("Tequeños")).isPresent();
            assertThat(adaptador.platos().contarPedidosAbiertosConPlato(5)).isEqualTo(2);

            Platos pMod = new Platos(5, "Tequeños", new BigDecimal("6.50"), "2026-12-03");
            pMod.setMonedaBase("USD");
            pMod.setAplicaIva(true);
            pMod.setPrecioIncluyeIva(false);
            ResultadoActualizacionPrecios res = adaptador.platos().modificarProductoYRecalcularPendientes(pMod, "Admin");
            assertThat(ultimaSolRecal.get().idempotencyKey()).isNotBlank();
            assertThat(res.pedidosRecalculados()).isEqualTo(2);
            assertThat(res.lineasNoEnlazadasOmitidas()).isEqualTo(1);
            assertThat(adaptador.platos().desactivar(5)).isTrue();
            assertThat(adaptador.platos().reactivar(5)).isTrue();
            assertThat(adaptador.platos().listarInactivos()).hasSize(1);

            // Favoritos
            assertThat(adaptador.favoritos().marcar("Tequeños", true)).isTrue();
            assertThat(ultimaSolFav.get().favorito()).isTrue();

            // Mesas REST
            assertThat(cliente.listarMesas("tok-f4", 1)).singleElement().satisfies(m -> {
                assertThat(m.codigoMesa()).isEqualTo("B-1");
                assertThat(m.ocupada()).isTrue();
            });
            assertThat(cliente.listarMesasDeSala("tok-f4", 1)).singleElement().satisfies(m ->
                    assertThat(m.esBarra()).isTrue());
        }
    }

    @Test
    void traduccionDeErrores400_403_500_503YSinToken() throws Exception {
        java.util.concurrent.atomic.AtomicInteger codigoHttp = new java.util.concurrent.atomic.AtomicInteger(503);
        servidor.createContext("/api/v1/salas", ex -> {
            int st = codigoHttp.get();
            CodigoErrorApi cod = switch (st) {
                case 400 -> CodigoErrorApi.VALIDACION;
                case 403 -> CodigoErrorApi.PROHIBIDO;
                case 500 -> CodigoErrorApi.ERROR_INTERNO;
                default -> CodigoErrorApi.SERVICIO_NO_DISPONIBLE;
            };
            responder(ex, st, ErrorApiDto.of(cod, "Error " + st, "/api/v1/salas", Instant.now(), Map.of()));
        });

        try (ClienteHttpBackend cliente = new ClienteHttpBackend(baseUri, Duration.ofSeconds(2))) {
            AdaptadorCatalogoHttp sinToken = new AdaptadorCatalogoHttp(cliente, () -> " ");
            assertThatThrownBy(() -> sinToken.salas().listar()).isInstanceOf(DataAccessException.class);

            AdaptadorCatalogoHttp conToken = new AdaptadorCatalogoHttp(cliente, () -> "tok");
            assertThatThrownBy(() -> conToken.salas().listar()).isInstanceOf(DataAccessException.class);

            codigoHttp.set(500);
            assertThatThrownBy(() -> conToken.salas().listar()).isInstanceOf(DataAccessException.class);

            codigoHttp.set(400);
            assertThatThrownBy(() -> conToken.salas().listar())
                    .isInstanceOf(ErrorAplicacionException.class)
                    .isNotInstanceOf(DataAccessException.class);

            codigoHttp.set(403);
            assertThatThrownBy(() -> conToken.salas().listar())
                    .isInstanceOf(ErrorAplicacionException.class)
                    .isNotInstanceOf(DataAccessException.class);
        }
    }

    private void responder(com.sun.net.httpserver.HttpExchange ex, int status, Object payload)
            throws java.io.IOException {
        byte[] bytes = mapper.writeValueAsBytes(payload);
        ex.getResponseHeaders().set("Content-Type", "application/json");
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(bytes);
        }
    }

    private void responderVacio(com.sun.net.httpserver.HttpExchange ex, int status) throws java.io.IOException {
        ex.sendResponseHeaders(status, -1);
        ex.close();
    }
}
