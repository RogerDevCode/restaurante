package com.restaurante.swing.cliente;

import Modelo.DataAccessException;
import Modelo.ErrorAplicacionException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.restaurante.shared.dto.GrupoVarianteDto;
import com.restaurante.shared.dto.OpcionVarianteDto;
import com.restaurante.shared.dto.SolicitudGuardarGrupoVarianteDto;
import com.restaurante.shared.dto.SolicitudGuardarOpcionVarianteDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.dto.ErrorApiDto;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.OutputStream;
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

class AdaptadorVariantesHttpTest {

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
    void adaptadorEjecutaCrudGruposYOpcionesConBearer() throws Exception {
        AtomicReference<String> ultimoAuth = new AtomicReference<>();
        AtomicReference<SolicitudGuardarGrupoVarianteDto> ultimaSolGrupo = new AtomicReference<>();
        AtomicReference<SolicitudGuardarOpcionVarianteDto> ultimaSolOpcion = new AtomicReference<>();

        servidor.createContext("/api/v1/platos", ex -> {
            String path = ex.getRequestURI().getPath();
            ultimoAuth.set(ex.getRequestHeaders().getFirst("Authorization"));
            if ("GET".equals(ex.getRequestMethod()) && path.endsWith("/1/variantes")) {
                GrupoVarianteDto grupo = new GrupoVarianteDto(
                        1, 1, "Punto de cocción", GrupoVarianteDto.Seleccion.UNICA, 1, true,
                        List.of(
                                new OpcionVarianteDto(1, 1, "Poco hecho", 1, true),
                                new OpcionVarianteDto(2, 1, "Al punto", 2, true),
                                new OpcionVarianteDto(3, 1, "Bien cocido", 3, true)
                        )
                );
                responder(ex, 200, List.of(grupo));
            } else if ("GET".equals(ex.getRequestMethod()) && path.endsWith("/1/variantes/administrar")) {
                GrupoVarianteDto inactivo = new GrupoVarianteDto(
                        9, 1, "Extra antiguo", GrupoVarianteDto.Seleccion.UNICA, 9, false,
                        List.of(new OpcionVarianteDto(91, 9, "Contorno borrado", 1, false)));
                responder(ex, 200, List.of(inactivo));
            }
        });

        servidor.createContext("/api/v1/grupos-variantes", ex -> {
            String path = ex.getRequestURI().getPath();
            ultimoAuth.set(ex.getRequestHeaders().getFirst("Authorization"));
            if ("POST".equals(ex.getRequestMethod()) && path.equals("/api/v1/grupos-variantes")) {
                SolicitudGuardarGrupoVarianteDto sol = mapper.readValue(ex.getRequestBody(), SolicitudGuardarGrupoVarianteDto.class);
                ultimaSolGrupo.set(sol);
                responder(ex, 201, new GrupoVarianteDto(10, sol.idPlato(), sol.nombre(), sol.seleccion(), sol.orden(), sol.activo(), List.of()));
            } else if ("PUT".equals(ex.getRequestMethod()) && path.matches(".*/grupos-variantes/\\d+")) {
                SolicitudGuardarGrupoVarianteDto sol = mapper.readValue(ex.getRequestBody(), SolicitudGuardarGrupoVarianteDto.class);
                ultimaSolGrupo.set(sol);
                responder(ex, 200, new GrupoVarianteDto(sol.id(), sol.idPlato(), sol.nombre(), sol.seleccion(), sol.orden(), sol.activo(), List.of()));
            } else if ("DELETE".equals(ex.getRequestMethod()) && path.matches(".*/grupos-variantes/\\d+")) {
                if (path.endsWith("/99")) {
                    responder(ex, 409, ErrorApiDto.of(CodigoErrorApi.CONFLICTO,
                            "Grupo en uso", path, Instant.now(), Map.of()));
                } else {
                    responderVacio(ex, 204);
                }
            }
        });

        servidor.createContext("/api/v1/opciones-variantes", ex -> {
            String path = ex.getRequestURI().getPath();
            ultimoAuth.set(ex.getRequestHeaders().getFirst("Authorization"));
            if ("POST".equals(ex.getRequestMethod()) && path.equals("/api/v1/opciones-variantes")) {
                SolicitudGuardarOpcionVarianteDto sol = mapper.readValue(ex.getRequestBody(), SolicitudGuardarOpcionVarianteDto.class);
                ultimaSolOpcion.set(sol);
                responder(ex, 201, new OpcionVarianteDto(20, sol.idGrupo(), sol.nombre(), sol.orden(), sol.activo()));
            } else if ("PUT".equals(ex.getRequestMethod()) && path.matches(".*/opciones-variantes/\\d+")) {
                SolicitudGuardarOpcionVarianteDto sol = mapper.readValue(ex.getRequestBody(), SolicitudGuardarOpcionVarianteDto.class);
                ultimaSolOpcion.set(sol);
                responder(ex, 200, new OpcionVarianteDto(sol.id(), sol.idGrupo(), sol.nombre(), sol.orden(), sol.activo()));
            } else if ("DELETE".equals(ex.getRequestMethod()) && path.matches(".*/opciones-variantes/\\d+")) {
                if (path.endsWith("/99")) {
                    responder(ex, 409, ErrorApiDto.of(CodigoErrorApi.CONFLICTO,
                            "Opción en uso", path, Instant.now(), Map.of()));
                } else {
                    responderVacio(ex, 204);
                }
            }
        });

        try (ClienteHttpBackend cliente = new ClienteHttpBackend(baseUri, Duration.ofSeconds(3))) {
            AdaptadorVariantesHttp adaptador = new AdaptadorVariantesHttp(cliente, () -> "tok.var.1");

            // listar
            List<GrupoVarianteDto> grupos = adaptador.listar(1);
            assertThat(grupos).hasSize(1);
            assertThat(grupos.get(0).id()).isEqualTo(1);
            assertThat(grupos.get(0).nombre()).isEqualTo("Punto de cocción");
            assertThat(grupos.get(0).seleccion()).isEqualTo(GrupoVarianteDto.Seleccion.UNICA);
            assertThat(grupos.get(0).opciones()).hasSize(3);
            assertThat(ultimoAuth.get()).isEqualTo("Bearer tok.var.1");

            List<GrupoVarianteDto> todos = adaptador.listarTodas(1);
            assertThat(todos).singleElement().satisfies(g -> {
                assertThat(g.activo()).isFalse();
                assertThat(g.opciones()).singleElement().satisfies(o -> assertThat(o.activo()).isFalse());
            });
            assertThat(ultimoAuth.get()).isEqualTo("Bearer tok.var.1");

            // guardarGrupo
            SolicitudGuardarGrupoVarianteDto solGrupo = new SolicitudGuardarGrupoVarianteDto(
                    null, 1, "Nuevo grupo", GrupoVarianteDto.Seleccion.MULTIPLE, 2, true);
            int idGrupo = adaptador.guardarGrupo(solGrupo);
            assertThat(idGrupo).isEqualTo(10);
            assertThat(ultimaSolGrupo.get()).satisfies(s -> {
                assertThat(s.idPlato()).isEqualTo(1);
                assertThat(s.nombre()).isEqualTo("Nuevo grupo");
                assertThat(s.seleccion()).isEqualTo(GrupoVarianteDto.Seleccion.MULTIPLE);
                assertThat(s.orden()).isEqualTo(2);
                assertThat(s.activo()).isTrue();
            });

            // modificarGrupo
            SolicitudGuardarGrupoVarianteDto solGrupoMod = new SolicitudGuardarGrupoVarianteDto(
                    10, 1, "Grupo modificado", GrupoVarianteDto.Seleccion.UNICA, 3, false);
            int idGrupoMod = adaptador.modificarGrupo(solGrupoMod);
            assertThat(idGrupoMod).isEqualTo(10);
            assertThat(ultimaSolGrupo.get()).satisfies(s -> {
                assertThat(s.id()).isEqualTo(10);
                assertThat(s.nombre()).isEqualTo("Grupo modificado");
                assertThat(s.seleccion()).isEqualTo(GrupoVarianteDto.Seleccion.UNICA);
                assertThat(s.orden()).isEqualTo(3);
                assertThat(s.activo()).isFalse();
            });

            // eliminarGrupo
            adaptador.eliminarGrupo(10);
            assertThatThrownBy(() -> adaptador.eliminarGrupo(99))
                    .isInstanceOf(ErrorAplicacionException.class)
                    .isNotInstanceOf(DataAccessException.class);

            // guardarOpcion
            SolicitudGuardarOpcionVarianteDto solOpcion = new SolicitudGuardarOpcionVarianteDto(
                    null, 1, "Opción nueva", 1, true);
            int idOpcion = adaptador.guardarOpcion(solOpcion);
            assertThat(idOpcion).isEqualTo(20);
            assertThat(ultimaSolOpcion.get()).satisfies(s -> {
                assertThat(s.idGrupo()).isEqualTo(1);
                assertThat(s.nombre()).isEqualTo("Opción nueva");
                assertThat(s.orden()).isEqualTo(1);
                assertThat(s.activo()).isTrue();
            });

            // modificarOpcion
            SolicitudGuardarOpcionVarianteDto solOpcionMod = new SolicitudGuardarOpcionVarianteDto(
                    20, 1, "Opción modificada", 2, false);
            int idOpcionMod = adaptador.modificarOpcion(solOpcionMod);
            assertThat(idOpcionMod).isEqualTo(20);
            assertThat(ultimaSolOpcion.get()).satisfies(s -> {
                assertThat(s.id()).isEqualTo(20);
                assertThat(s.nombre()).isEqualTo("Opción modificada");
                assertThat(s.orden()).isEqualTo(2);
                assertThat(s.activo()).isFalse();
            });

            // eliminarOpcion
            adaptador.eliminarOpcion(20);
            assertThatThrownBy(() -> adaptador.eliminarOpcion(99))
                    .isInstanceOf(ErrorAplicacionException.class)
                    .isNotInstanceOf(DataAccessException.class);
        }
    }

    @Test
    void traduccionDeErrores400_403_500_503YSinToken() throws Exception {
        java.util.concurrent.atomic.AtomicInteger codigoHttp = new java.util.concurrent.atomic.AtomicInteger(503);
        servidor.createContext("/api/v1/platos", ex -> {
            int st = codigoHttp.get();
            CodigoErrorApi cod = switch (st) {
                case 400 -> CodigoErrorApi.VALIDACION;
                case 403 -> CodigoErrorApi.PROHIBIDO;
                case 500 -> CodigoErrorApi.ERROR_INTERNO;
                default -> CodigoErrorApi.SERVICIO_NO_DISPONIBLE;
            };
            responder(ex, st, ErrorApiDto.of(cod, "Error " + st, "/api/v1/platos/1/variantes", Instant.now(), Map.of()));
        });

        try (ClienteHttpBackend cliente = new ClienteHttpBackend(baseUri, Duration.ofSeconds(2))) {
            AdaptadorVariantesHttp sinToken = new AdaptadorVariantesHttp(cliente, () -> " ");
            assertThatThrownBy(() -> sinToken.listar(1)).isInstanceOf(DataAccessException.class);

            AdaptadorVariantesHttp conToken = new AdaptadorVariantesHttp(cliente, () -> "tok");
            assertThatThrownBy(() -> conToken.listar(1)).isInstanceOf(DataAccessException.class);

            codigoHttp.set(500);
            assertThatThrownBy(() -> conToken.listar(1)).isInstanceOf(DataAccessException.class);

            codigoHttp.set(400);
            assertThatThrownBy(() -> conToken.listar(1))
                    .isInstanceOf(ErrorAplicacionException.class)
                    .isNotInstanceOf(DataAccessException.class);

            codigoHttp.set(403);
            assertThatThrownBy(() -> conToken.listar(1))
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
