package com.restaurante.swing.cliente;

import Modelo.ErrorAplicacionException;
import Modelo.Salas;
import Modelo.SalasRepositorio;
import Modelo.Usuario;
import Servicio.PoliticaAcceso;
import Servicio.RolesSistema;
import Servicio.SalasServicio;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.restaurante.shared.dto.RespuestaLoginDto;
import com.restaurante.shared.dto.SalaDto;
import com.restaurante.shared.dto.UsuarioSesionDto;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import restaurante.Restaurante;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CatalogoSwingYServicioFase4Test {

    @Test
    void salasServicioPreservaTipoBarraYValidaLimitesYPermisos() {
        AtomicReference<Salas> guardada = new AtomicReference<>();
        SalasRepositorio repo = new SalasRepositorio() {
            @Override public boolean registrar(Salas sala) { guardada.set(sala); return true; }
            @Override public List<Salas> listar() { return List.of(); }
            @Override public boolean eliminar(int id) { return true; }
            @Override public boolean modificar(Salas sala) { guardada.set(sala); return true; }
        };
        SalasServicio srv = new SalasServicio(repo);

        assertThat(srv.registrar(new Salas(0, "  Barra Central ", 12, "barra"))).isTrue();
        assertThat(guardada.get().getNombre()).isEqualTo("Barra Central");
        assertThat(guardada.get().getTipo()).isEqualTo("BARRA");
        assertThat(guardada.get().esBarra()).isTrue();

        assertThat(srv.modificar(new Salas(4, "Barra Sur", 500, "BARRA"))).isTrue();
        assertThat(guardada.get().getTipo()).isEqualTo("BARRA");

        assertThat(srv.registrar(new Salas(0, "Salón Principal", 10, "SALÓN"))).isTrue();
        assertThat(guardada.get().getTipo()).isEqualTo("SALON");
        assertThat(guardada.get().esBarra()).isFalse();

        assertThatThrownBy(() -> srv.registrar(new Salas(0, "A".repeat(101), 5, "SALON")))
                .isInstanceOf(ErrorAplicacionException.class);
        assertThatThrownBy(() -> srv.registrar(new Salas(0, "Principal", 501, "SALON")))
                .isInstanceOf(ErrorAplicacionException.class);
        assertThatThrownBy(() -> srv.registrar(new Salas(0, "Principal", 5, "TERRAZA")))
                .isInstanceOf(ErrorAplicacionException.class);

        Usuario mesero = new Usuario(2, "Juan", "juan@rest.local", "x", RolesSistema.MESONERO);
        PoliticaAcceso sinPermiso = new PoliticaAcceso(mesero, () -> true, Set.of(PoliticaAcceso.Accion.CONSULTAR_SALAS));
        SalasServicio srvRestringido = new SalasServicio(repo, sinPermiso);
        assertThatThrownBy(() -> srvRestringido.registrar(new Salas(0, "VIP", 4, "SALON")))
                .isInstanceOf(ErrorAplicacionException.class);
    }

    @Test
    void ensambladorRemotoInyectaAdaptadorCatalogoSinTocarDaosLocales() throws Exception {
        ObjectMapper mapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        AtomicBoolean salasEndpointLlamado = new AtomicBoolean(false);
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.createContext("/api/v1/auth/login", ex -> {
            byte[] json = mapper.writeValueAsBytes(new RespuestaLoginDto(
                    "tok.remoto.1",
                    Instant.now().plusSeconds(3600),
                    new UsuarioSesionDto(1, "Admin", "admin@local", "Administrador", "CAJA-1",
                            Set.of("CONSULTAR_SALAS", "GESTIONAR_SALAS", "CONSULTAR_PLATOS", "GESTIONAR_PLATOS"))));
            ex.getResponseHeaders().set("Content-Type", "application/json");
            ex.sendResponseHeaders(200, json.length);
            try (OutputStream os = ex.getResponseBody()) {
                os.write(json);
            }
        });
        server.createContext("/api/v1/salas", ex -> {
            salasEndpointLlamado.set(true);
            byte[] json = mapper.writeValueAsBytes(List.of(new SalaDto(1, "Barra Remota", 8, "BARRA")));
            ex.getResponseHeaders().set("Content-Type", "application/json");
            ex.sendResponseHeaders(200, json.length);
            try (OutputStream os = ex.getResponseBody()) {
                os.write(json);
            }
        });
        server.start();

        String url = "http://127.0.0.1:" + server.getAddress().getPort();
        try (EnsambladorLoginSwing ens = EnsambladorLoginSwing.desdeConfiguracion(
                Map.of("RESTAURANTE_API_URL", url, "RESTAURANTE_CAJA", "CAJA-1"),
                Duration.ofSeconds(3))) {
            assertThat(ens.esModoRemoto()).isTrue();
            assertThat(ens.adaptadorCatalogo()).isPresent();

            Usuario u = ens.controlador().autenticar("admin@local", "clave").orElseThrow();
            PoliticaAcceso politica = ens.crearPolitica(u);
            Restaurante.ControladoresCatalogo ctrl = Restaurante.crearControladoresCatalogo(ens, politica);
            List<Salas> salas = ctrl.salas().listar();

            assertThat(salasEndpointLlamado).isTrue();
            assertThat(salas).singleElement().satisfies(s -> {
                assertThat(s.getNombre()).isEqualTo("Barra Remota");
                assertThat(s.esBarra()).isTrue();
            });
        } finally {
            server.stop(0);
        }

        try (EnsambladorLoginSwing local = EnsambladorLoginSwing.desdeConfiguracion(Map.of(), Duration.ofSeconds(3))) {
            assertThat(local.esModoRemoto()).isFalse();
            assertThat(local.adaptadorCatalogo()).isEmpty();
        }
    }
}
