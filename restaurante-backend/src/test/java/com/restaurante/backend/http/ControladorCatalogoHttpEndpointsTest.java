package com.restaurante.backend.http;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.restaurante.backend.auth.RepositorioAutenticacion;
import com.restaurante.backend.auth.ServicioAutenticacion;
import com.restaurante.backend.auth.ServicioTokensSesion;
import com.restaurante.backend.catalogo.RepositorioCatalogoBackend;
import com.restaurante.backend.catalogo.ServicioCatalogoBackend;
import com.restaurante.backend.salud.ServicioSaludBackend;
import com.restaurante.shared.catalogo.ReglasCatalogo;
import com.restaurante.shared.dto.CategoriaDto;
import com.restaurante.shared.dto.ConteoPedidosPlatoDto;
import com.restaurante.shared.dto.ErrorApiDto;
import com.restaurante.shared.dto.GrupoVarianteDto;
import com.restaurante.shared.dto.MesaDto;
import com.restaurante.shared.dto.OpcionVarianteDto;
import com.restaurante.shared.dto.PlatoDto;
import com.restaurante.shared.dto.RespuestaLoginDto;
import com.restaurante.shared.dto.ResultadoActualizacionPreciosPlatoDto;
import com.restaurante.shared.dto.SalaDto;
import com.restaurante.shared.dto.SolicitudAsignarCategoriaPlatoDto;
import com.restaurante.shared.dto.SolicitudCambiarEstadoCategoriaDto;
import com.restaurante.shared.dto.SolicitudFavoritoDto;
import com.restaurante.shared.dto.SolicitudGuardarCategoriaDto;
import com.restaurante.shared.dto.SolicitudGuardarGrupoVarianteDto;
import com.restaurante.shared.dto.SolicitudGuardarOpcionVarianteDto;
import com.restaurante.shared.dto.SolicitudGuardarPlatoDto;
import com.restaurante.shared.dto.SolicitudGuardarSalaDto;
import com.restaurante.shared.dto.SolicitudLoginDto;
import com.restaurante.shared.dto.SolicitudReasignarCategoriaDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import com.restaurante.shared.seguridad.CodificadorContrasenaPbkdf2;
import io.javalin.Javalin;
import io.javalin.testtools.JavalinTest;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class ControladorCatalogoHttpEndpointsTest {

    private static final Instant INSTANTE = Instant.parse("2026-12-03T12:00:00Z");
    private static final byte[] SECRETO = "0123456789abcdef0123456789abcdef".getBytes(StandardCharsets.UTF_8);

    private final Clock reloj = Clock.fixed(INSTANTE, ZoneOffset.UTC);
    private final ObjectMapper mapper = AplicacionBackend.crearObjectMapper();

    private static final class CatalogoRepoMemoria implements RepositorioCatalogoBackend {
        final Map<Integer, SalaDto> salas = new LinkedHashMap<>();
        final Map<Integer, CategoriaDto> categorias = new LinkedHashMap<>();
        final Map<Integer, PlatoDto> platos = new LinkedHashMap<>();
        final Map<String, Integer> platoCategoria = new HashMap<>();
        final Set<String> favoritos = new HashSet<>();
        final Set<Integer> salasConPedidos = new HashSet<>();
        // N2: Variantes
        final Map<Integer, GrupoVarianteDto> gruposVariantes = new LinkedHashMap<>();
        final Map<Integer, OpcionVarianteDto> opcionesVariantes = new LinkedHashMap<>();
        int seqSala = 10;
        int seqCat = 10;
        int seqPlato = 10;
        int seqGrupoVar = 10;
        int seqOpcionVar = 10;
        String ultimoActorRecalculo;

        CatalogoRepoMemoria() {
            salas.put(1, new SalaDto(1, "Principal", 10, "SALON"));
            categorias.put(1, new CategoriaDto(1, "General", "#6B7280", 0, true, 0));
            categorias.put(2, new CategoriaDto(2, "Bebidas", "#2563EB", 1, true, 1));
            categorias.put(3, new CategoriaDto(3, "Inactiva", "#E45A4E", 2, false, 0));
            platos.put(1, new PlatoDto(1, "Arepa", "2026-12-03", "USD", new BigDecimal("5.00"),
                    new BigDecimal("5.00"), new BigDecimal("200.00"), true, false, true, true,
                    null, 2, "Bebidas", "#2563EB", false, null));
            platos.put(2, new PlatoDto(2, "Plato Legacy", "2026-12-03", null, new BigDecimal("10.00"),
                    null, null, true, null, false, true,
                    null, 0, null, null, false, null));
            platoCategoria.put("arepa", 2);

            // Datos de prueba para variantes
            GrupoVarianteDto grupoTermino = new GrupoVarianteDto(1, 1, "Término", GrupoVarianteDto.Seleccion.UNICA, 1, true,
                    List.of(new OpcionVarianteDto(1, 1, "Medio", 1, true),
                            new OpcionVarianteDto(2, 1, "Bien cocido", 2, true)));
            GrupoVarianteDto grupoExtras = new GrupoVarianteDto(2, 1, "Extras", GrupoVarianteDto.Seleccion.MULTIPLE, 2, true,
                    List.of(new OpcionVarianteDto(3, 2, "Sin cebolla", 1, true),
                            new OpcionVarianteDto(4, 2, "Salsa aparte", 2, true)));
            gruposVariantes.put(1, grupoTermino);
            gruposVariantes.put(2, grupoExtras);
            opcionesVariantes.put(1, new OpcionVarianteDto(1, 1, "Medio", 1, true));
            opcionesVariantes.put(2, new OpcionVarianteDto(2, 1, "Bien cocido", 2, true));
            opcionesVariantes.put(3, new OpcionVarianteDto(3, 2, "Sin cebolla", 1, true));
            opcionesVariantes.put(4, new OpcionVarianteDto(4, 2, "Salsa aparte", 2, true));
        }

        @Override
        public List<SalaDto> listarSalas() {
            return List.copyOf(salas.values());
        }

        @Override
        public SalaDto registrarSala(SolicitudGuardarSalaDto s) {
            int id = ++seqSala;
            SalaDto dto = new SalaDto(id, s.nombre(), s.mesas(), s.tipo());
            salas.put(id, dto);
            return dto;
        }

        @Override
        public SalaDto modificarSala(int id, SolicitudGuardarSalaDto s) {
            if (!salas.containsKey(id)) throw new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO, "Sala #" + id);
            SalaDto dto = new SalaDto(id, s.nombre(), s.mesas(), s.tipo());
            salas.put(id, dto);
            return dto;
        }

        @Override
        public void eliminarSala(int id) {
            if (!salas.containsKey(id)) throw new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO, "Sala #" + id);
            if (salasConPedidos.contains(id)) {
                throw new ExcepcionApi(CodigoErrorApi.CONFLICTO, "Sala en uso por pedidos");
            }
            salas.remove(id);
        }

        @Override
        public List<MesaDto> listarMesas(Integer idSala) {
            List<SalaDto> todas = List.copyOf(salas.values());
            List<SalaDto> objetivo = idSala == null ? todas : todas.stream().filter(s -> s.id() == idSala).toList();
            if (idSala != null && objetivo.isEmpty()) {
                throw new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO, "Sala #" + idSala);
            }
            var prefijos = ReglasCatalogo.generarPrefijosSalas(todas);
            List<MesaDto> salida = new ArrayList<>();
            for (SalaDto s : objetivo) {
                boolean esBarra = ReglasCatalogo.TIPO_SALA_BARRA.equalsIgnoreCase(s.tipo());
                String pref = prefijos.getOrDefault(s.id(), "S");
                for (int n = 1; n <= s.mesas(); n++) {
                    boolean ocupada = s.id() == 1 && n == 2 && salasConPedidos.contains(1);
                    salida.add(new MesaDto(s.id(), s.nombre(), pref, n,
                            ReglasCatalogo.formatearCodigoMesa(pref, n), s.tipo(), esBarra,
                            ocupada, ocupada ? 77 : null, ocupada ? "Mesonero Juan" : null));
                }
            }
            return List.copyOf(salida);
        }

        @Override
        public List<CategoriaDto> listarCategorias(boolean incluirInactivas) {
            return categorias.values().stream()
                    .filter(c -> incluirInactivas || c.activo())
                    .map(this::conConteo)
                    .toList();
        }

        @Override
        public Optional<CategoriaDto> buscarCategoria(int id) {
            return Optional.ofNullable(categorias.get(id)).map(this::conConteo);
        }

        @Override
        public Optional<CategoriaDto> buscarCategoriaPorNombre(String nombre) {
            return categorias.values().stream()
                    .filter(c -> c.nombre().equalsIgnoreCase(nombre.trim()))
                    .map(this::conConteo)
                    .findFirst();
        }

        @Override
        public CategoriaDto obtenerCategoriaGeneral() {
            return buscarCategoriaPorNombre("General").orElseThrow();
        }

        @Override
        public CategoriaDto registrarCategoria(SolicitudGuardarCategoriaDto s) {
            int id = ++seqCat;
            CategoriaDto c = new CategoriaDto(id, s.nombre(), s.color(), s.orden(), s.activo(), 0);
            categorias.put(id, c);
            return c;
        }

        @Override
        public CategoriaDto modificarCategoria(int id, SolicitudGuardarCategoriaDto s) {
            if (!categorias.containsKey(id)) throw new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO, "Cat #" + id);
            CategoriaDto c = new CategoriaDto(id, s.nombre(), s.color(), s.orden(), s.activo(), 0);
            categorias.put(id, c);
            return conConteo(c);
        }

        @Override
        public void eliminarCategoria(int id) {
            CategoriaDto c = categorias.get(id);
            if (c != null) categorias.put(id, new CategoriaDto(c.id(), c.nombre(), c.color(), c.orden(), false, 0));
        }

        @Override
        public boolean cambiarEstadoCategoria(int id, boolean activo) {
            CategoriaDto c = categorias.get(id);
            if (c == null) return false;
            categorias.put(id, new CategoriaDto(c.id(), c.nombre(), c.color(), c.orden(), activo, c.platosAsociados()));
            return true;
        }

        @Override
        public boolean desactivarCategoriaConReasignacion(int idOrigen, int idDestino) {
            platoCategoria.replaceAll((k, v) -> v == idOrigen ? idDestino : v);
            return cambiarEstadoCategoria(idOrigen, false);
        }

        @Override
        public boolean asignarCategoriaPlato(String nombrePlato, Integer idCategoria) {
            String k = ReglasCatalogo.clavePlato(nombrePlato);
            if (idCategoria == null || idCategoria <= 0) platoCategoria.remove(k);
            else platoCategoria.put(k, idCategoria);
            return true;
        }

        @Override
        public List<PlatoDto> listarPlatos(String nombre, String fecha, boolean soloVenta) {
            return platos.values().stream()
                    .filter(PlatoDto::activo)
                    .filter(p -> !soloVenta || p.precioClasificado())
                    .filter(p -> nombre.isEmpty() || p.nombre().toLowerCase().contains(nombre.toLowerCase()))
                    .map(this::enriquecer)
                    .toList();
        }

        @Override
        public List<PlatoDto> listarPlatosInactivos() {
            return platos.values().stream().filter(p -> !p.activo()).map(this::enriquecer).toList();
        }

        @Override
        public Optional<PlatoDto> buscarPlatoActivoPorNombre(String nombre) {
            String k = ReglasCatalogo.clavePlato(nombre);
            return platos.values().stream()
                    .filter(p -> p.activo() && ReglasCatalogo.clavePlato(p.nombre()).equals(k))
                    .map(this::enriquecer)
                    .findFirst();
        }

        @Override
        public PlatoDto registrarPlato(SolicitudGuardarPlatoDto s) {
            int id = ++seqPlato;
            BigDecimal ves = "VES".equals(s.monedaBase()) ? s.precio() : s.precio().multiply(new BigDecimal("40"));
            BigDecimal usd = "USD".equals(s.monedaBase()) ? s.precio() : s.precio().divide(new BigDecimal("40"));
            PlatoDto dto = new PlatoDto(id, s.nombre(), s.fecha(), s.monedaBase(), s.precio(), usd, ves,
                    s.aplicaIva(), s.precioIncluyeIva(), true, true, null, 0, null, null, false, null);
            platos.put(id, dto);
            return enriquecer(dto);
        }

        @Override
        public PlatoDto modificarPlato(int id, SolicitudGuardarPlatoDto s) {
            PlatoDto prev = platos.get(id);
            if (prev == null) throw new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO, "Plato #" + id);
            String kAnt = ReglasCatalogo.clavePlato(prev.nombre());
            String kNva = ReglasCatalogo.clavePlato(s.nombre());
            if (!kAnt.equals(kNva)) {
                Integer cat = platoCategoria.remove(kAnt);
                if (cat != null) platoCategoria.put(kNva, cat);
                if (favoritos.remove(kAnt)) favoritos.add(kNva);
            }
            PlatoDto dto = new PlatoDto(id, s.nombre(), s.fecha(), s.monedaBase(), s.precio(),
                    s.precio(), s.precio().multiply(new BigDecimal("40")), s.aplicaIva(), s.precioIncluyeIva(),
                    true, prev.activo(), prev.desactivadoEn(), 0, null, null, false, null);
            platos.put(id, dto);
            return enriquecer(dto);
        }

        @Override
        public ResultadoActualizacionPreciosPlatoDto modificarPlatoYRecalcularPendientes(
                int id, SolicitudGuardarPlatoDto s, String actor) {
            this.ultimoActorRecalculo = actor;
            PlatoDto act = modificarPlato(id, s);
            return new ResultadoActualizacionPreciosPlatoDto(
                    act, 2, new BigDecimal("200.00"), new BigDecimal("280.00"), List.of(10, 11), 0, false);
        }

        @Override
        public boolean desactivarPlato(int id) {
            PlatoDto p = platos.get(id);
            if (p == null) return false;
            platos.put(id, new PlatoDto(p.id(), p.nombre(), p.fecha(), p.monedaBase(), p.precio(),
                    p.precioUsd(), p.precioVes(), p.aplicaIva(), p.precioIncluyeIva(), p.precioClasificado(),
                    false, p.desactivadoEn(), p.idCategoria(), p.categoriaNombre(), p.categoriaColor(),
                    p.favorito(), p.rankingTotal()));
            return true;
        }

        @Override
        public boolean reactivarPlato(int id) {
            PlatoDto p = platos.get(id);
            if (p == null) return false;
            platos.put(id, new PlatoDto(p.id(), p.nombre(), p.fecha(), p.monedaBase(), p.precio(),
                    p.precioUsd(), p.precioVes(), p.aplicaIva(), p.precioIncluyeIva(), p.precioClasificado(),
                    true, null, p.idCategoria(), p.categoriaNombre(), p.categoriaColor(),
                    p.favorito(), p.rankingTotal()));
            return true;
        }

        @Override
        public int contarPedidosAbiertosConPlato(int idPlato) {
            return idPlato == 1 ? 3 : 0;
        }

        @Override
        public boolean marcarFavorito(String nombrePlato, boolean favorito) {
            String k = ReglasCatalogo.clavePlato(nombrePlato);
            if (favorito) favoritos.add(k);
            else favoritos.remove(k);
            return true;
        }

        // N2: Variantes
        @Override
        public List<GrupoVarianteDto> listarGruposVariantesDePlato(int idPlato, boolean soloActivos) {
            return gruposVariantes.values().stream()
                    .filter(g -> g.idPlato() == idPlato)
                    .filter(g -> !soloActivos || g.activo())
                    .sorted((a, b) -> {
                        int cmp = Integer.compare(a.orden(), b.orden());
                        return cmp != 0 ? cmp : Integer.compare(a.id(), b.id());
                    })
                    .map(g -> {
                        List<OpcionVarianteDto> ops = opcionesVariantes.values().stream()
                                .filter(o -> o.idGrupo() == g.id())
                                .filter(o -> !soloActivos || o.activo())
                                .sorted((a, b) -> {
                                    int cmp = Integer.compare(a.orden(), b.orden());
                                    return cmp != 0 ? cmp : Integer.compare(a.id(), b.id());
                                })
                                .toList();
                        return new GrupoVarianteDto(g.id(), g.idPlato(), g.nombre(), g.seleccion(), g.orden(), g.activo(), ops);
                    })
                    .toList();
        }

        @Override
        public GrupoVarianteDto guardarGrupoVariante(SolicitudGuardarGrupoVarianteDto solicitud) {
            int id = solicitud.id() != null && solicitud.id() > 0 ? solicitud.id() : ++seqGrupoVar;
            GrupoVarianteDto dto = new GrupoVarianteDto(id, solicitud.idPlato(), solicitud.nombre(),
                    solicitud.seleccion(), solicitud.orden(), solicitud.activo(), List.of());
            gruposVariantes.put(id, dto);
            return dto;
        }

        @Override
        public void eliminarGrupoVariante(int id) {
            GrupoVarianteDto grupo = gruposVariantes.get(id);
            if (grupo == null || !grupo.activo()) {
                throw new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO, "Grupo de variantes no encontrado: #" + id);
            }
            gruposVariantes.put(id, new GrupoVarianteDto(grupo.id(), grupo.idPlato(), grupo.nombre(),
                    grupo.seleccion(), grupo.orden(), false, grupo.opciones()));
        }

        @Override
        public OpcionVarianteDto guardarOpcionVariante(SolicitudGuardarOpcionVarianteDto solicitud) {
            int id = solicitud.id() != null && solicitud.id() > 0 ? solicitud.id() : ++seqOpcionVar;
            OpcionVarianteDto dto = new OpcionVarianteDto(id, solicitud.idGrupo(), solicitud.nombre(),
                    solicitud.orden(), solicitud.activo());
            opcionesVariantes.put(id, dto);
            return dto;
        }

        @Override
        public void eliminarOpcionVariante(int id) {
            OpcionVarianteDto opcion = opcionesVariantes.get(id);
            if (opcion == null || !opcion.activo()) {
                throw new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO, "Opción de variante no encontrada: #" + id);
            }
            opcionesVariantes.put(id, new OpcionVarianteDto(opcion.id(), opcion.idGrupo(), opcion.nombre(),
                    opcion.orden(), false));
        }

        private CategoriaDto conConteo(CategoriaDto c) {
            int count = (int) platoCategoria.values().stream().filter(id -> id == c.id()).count();
            return new CategoriaDto(c.id(), c.nombre(), c.color(), c.orden(), c.activo(), count);
        }

        private PlatoDto enriquecer(PlatoDto p) {
            String k = ReglasCatalogo.clavePlato(p.nombre());
            int catId = platoCategoria.getOrDefault(k, 0);
            CategoriaDto cat = categorias.get(catId);
            return new PlatoDto(p.id(), p.nombre(), p.fecha(), p.monedaBase(), p.precio(), p.precioUsd(), p.precioVes(),
                    p.aplicaIva(), p.precioIncluyeIva(), p.precioClasificado(), p.activo(), p.desactivadoEn(),
                    catId, cat != null ? cat.nombre() : null, cat != null ? cat.color() : null,
                    favoritos.contains(k), p.rankingTotal());
        }
    }

    private Javalin crearApp(CatalogoRepoMemoria repo) {
        CodificadorContrasenaPbkdf2 pbkdf2 = new CodificadorContrasenaPbkdf2();
        String hashAdmin = pbkdf2.hash("admin".toCharArray());
        String hashMesero = pbkdf2.hash("mesero".toCharArray());

        RepositorioAutenticacion authRepo = new RepositorioAutenticacion() {
            @Override
            public Optional<UsuarioAuthRegistro> buscarPorIdentificador(String correo) {
                if ("admin@local".equals(correo)) {
                    return Optional.of(new UsuarioAuthRegistro(1, "Admin Principal", correo, hashAdmin, "Administrador", true));
                }
                if ("mesero@local".equals(correo)) {
                    return Optional.of(new UsuarioAuthRegistro(2, "Mesonero Juan", correo, hashMesero, "Mesonero", true));
                }
                return Optional.empty();
            }

            @Override
            public Optional<UsuarioAuthRegistro> buscarPorId(int id) {
                return switch (id) {
                    case 1 -> Optional.of(new UsuarioAuthRegistro(1, "Admin Principal", "admin@local", hashAdmin, "Administrador", true));
                    case 2 -> Optional.of(new UsuarioAuthRegistro(2, "Mesonero Juan", "mesero@local", hashMesero, "Mesonero", true));
                    default -> Optional.empty();
                };
            }

            @Override public boolean estaBloqueado(int usuarioId, long ahoraMs) { return false; }
            @Override public void registrarIntentoFallidoAtomico(int usuarioId, int maxIntentos, long duracionMs, long ahoraMs) { }
            @Override public void limpiarIntentos(int usuarioId) { }
            @Override public void actualizarHashPasswordSiCoincide(int usuarioId, String esperada, String hashAct) { }

            @Override
            public Set<String> cargarPermisosRol(String rol) {
                return "Administrador".equals(rol)
                        ? com.restaurante.shared.seguridad.CatalogoRolesPermisos.todosLosPermisos()
                        : Set.of("CONSULTAR_SALAS", "CONSULTAR_PLATOS");
            }
        };

        ServicioAutenticacion auth = new ServicioAutenticacion(
                authRepo, pbkdf2, new ServicioTokensSesion(SECRETO, reloj, java.time.Duration.ofHours(2)), reloj);
        ServicioSaludBackend salud = new ServicioSaludBackend(() -> true, reloj, "test", "2.0");
        ServicioCatalogoBackend svc = repo != null
                ? new ServicioCatalogoBackend(repo, reloj, ZoneOffset.UTC)
                : null;
        return new AplicacionBackend(salud, auth, null, svc, reloj).crearApp();
    }

    @Test
    void sinBaseDeDatosRetorna503() {
        JavalinTest.test(crearApp(null), (server, client) -> {
            String token = login(client, "admin@local", "admin");
            var res = client.get("/api/v1/salas", req -> req.header("Authorization", "Bearer " + token));
            assertThat(res.code()).isEqualTo(503);
        });
    }

    @Test
    void rbacPermiteConsultaAMeseroYRechazaMutaciones() {
        CatalogoRepoMemoria repo = new CatalogoRepoMemoria();
        JavalinTest.test(crearApp(repo), (server, client) -> {
            assertThat(client.get("/api/v1/salas").code()).isEqualTo(401);

            String tokenMesero = login(client, "mesero@local", "mesero");
            assertThat(client.get("/api/v1/salas", r -> r.header("Authorization", "Bearer " + tokenMesero)).code())
                    .isEqualTo(200);
            assertThat(client.get("/api/v1/mesas", r -> r.header("Authorization", "Bearer " + tokenMesero)).code())
                    .isEqualTo(200);
            assertThat(client.get("/api/v1/salas/1/mesas", r -> r.header("Authorization", "Bearer " + tokenMesero)).code())
                    .isEqualTo(200);
            assertThat(client.get("/api/v1/categorias", r -> r.header("Authorization", "Bearer " + tokenMesero)).code())
                    .isEqualTo(200);
            assertThat(client.get("/api/v1/platos?soloVenta=true", r -> r.header("Authorization", "Bearer " + tokenMesero)).code())
                    .isEqualTo(200);

            var postSala = client.post("/api/v1/salas",
                    new SolicitudGuardarSalaDto("VIP", 4, "SALON"),
                    r -> r.header("Authorization", "Bearer " + tokenMesero));
            assertThat(postSala.code()).isEqualTo(403);

            var putFav = client.put("/api/v1/favoritos",
                    new SolicitudFavoritoDto("Arepa", true),
                    r -> r.header("Authorization", "Bearer " + tokenMesero));
            assertThat(putFav.code()).isEqualTo(403);

            assertThat(client.get("/api/v1/platos/inactivos",
                    r -> r.header("Authorization", "Bearer " + tokenMesero)).code()).isEqualTo(403);
        });
    }

    @Test
    void cicloCrudSalasCategoriasPlatosFavoritosYReglas() {
        CatalogoRepoMemoria repo = new CatalogoRepoMemoria();
        repo.salasConPedidos.add(1);

        JavalinTest.test(crearApp(repo), (server, client) -> {
            String tokenAdmin = login(client, "admin@local", "admin");

            // Salas: crear BARRA, modificar, error id no numérico 400, FK conflicto 409
            var creaSala = client.post("/api/v1/salas",
                    new SolicitudGuardarSalaDto("Barra Cocktail", 6, "BARRA"),
                    r -> r.header("Authorization", "Bearer " + tokenAdmin));
            assertThat(creaSala.code()).isEqualTo(201);
            SalaDto salaCreada = mapper.readValue(creaSala.body().string(), SalaDto.class);
            assertThat(salaCreada.tipo()).isEqualTo("BARRA");

            assertThat(client.get("/api/v1/salas", r -> r.header("Authorization", "Bearer " + tokenAdmin)).code())
                    .isEqualTo(200);
            var mesasSala1 = client.get("/api/v1/salas/1/mesas", r -> r.header("Authorization", "Bearer " + tokenAdmin));
            assertThat(mesasSala1.code()).isEqualTo(200);
            List<MesaDto> listaMesas = List.of(mapper.readValue(mesasSala1.body().string(), MesaDto[].class));
            assertThat(listaMesas).hasSize(10);
            assertThat(listaMesas.get(1).codigoMesa()).isEqualTo("P-2");
            assertThat(listaMesas.get(1).ocupada()).isTrue();
            assertThat(listaMesas.get(1).idPedidoPendiente()).isEqualTo(77);
            assertThat(client.get("/api/v1/mesas?idSala=abc", r -> r.header("Authorization", "Bearer " + tokenAdmin)).code())
                    .isEqualTo(400);
            assertThat(client.get("/api/v1/mesas?idSala=0", r -> r.header("Authorization", "Bearer " + tokenAdmin)).code())
                    .isEqualTo(400);
            assertThat(client.get("/api/v1/salas/999/mesas", r -> r.header("Authorization", "Bearer " + tokenAdmin)).code())
                    .isEqualTo(404);
            assertThat(client.put("/api/v1/salas/abc",
                    new SolicitudGuardarSalaDto("X", 2, "SALON"),
                    r -> r.header("Authorization", "Bearer " + tokenAdmin)).code()).isEqualTo(400);
            assertThat(client.delete("/api/v1/salas/1", null,
                    r -> r.header("Authorization", "Bearer " + tokenAdmin)).code()).isEqualTo(409);
            assertThat(client.delete("/api/v1/salas/" + salaCreada.id(), null,
                    r -> r.header("Authorization", "Bearer " + tokenAdmin)).code()).isEqualTo(204);

            // Categorías: General no se elimina ni renombra (409), color duplicado (409), reasignación atómica (204)
            assertThat(client.delete("/api/v1/categorias/1", null,
                    r -> r.header("Authorization", "Bearer " + tokenAdmin)).code()).isEqualTo(409);
            assertThat(client.delete("/api/v1/categorias/2", null,
                    r -> r.header("Authorization", "Bearer " + tokenAdmin)).code()).isEqualTo(409); // tiene 1 plato
            assertThat(client.post("/api/v1/categorias",
                    new SolicitudGuardarCategoriaDto("Nueva", "#2563eb", 3, true),
                    r -> r.header("Authorization", "Bearer " + tokenAdmin)).code()).isEqualTo(409);

            var creaCat = client.post("/api/v1/categorias",
                    new SolicitudGuardarCategoriaDto("Postres", "#A270DB", 4, true),
                    r -> r.header("Authorization", "Bearer " + tokenAdmin));
            assertThat(creaCat.code()).isEqualTo(201);
            CategoriaDto postres = mapper.readValue(creaCat.body().string(), CategoriaDto.class);

            assertThat(client.post("/api/v1/categorias/2/desactivar-reasignar",
                    new SolicitudReasignarCategoriaDto(postres.id()),
                    r -> r.header("Authorization", "Bearer " + tokenAdmin)).code()).isEqualTo(204);
            assertThat(repo.platoCategoria.get("arepa")).isEqualTo(postres.id());

            // Platos: soloVenta filtra no clasificados, favorito y migración de identidad en renombrado
            var ventaRes = client.get("/api/v1/platos?soloVenta=true",
                    r -> r.header("Authorization", "Bearer " + tokenAdmin));
            assertThat(ventaRes.code()).isEqualTo(200);
            List<PlatoDto> enVenta = List.of(mapper.readValue(ventaRes.body().string(), PlatoDto[].class));
            assertThat(enVenta).extracting(PlatoDto::nombre).containsExactly("Arepa");

            assertThat(client.put("/api/v1/favoritos",
                    new SolicitudFavoritoDto("Arepa", true),
                    r -> r.header("Authorization", "Bearer " + tokenAdmin)).code()).isEqualTo(204);

            var recalRes = client.put("/api/v1/platos/1/recalcular",
                    new SolicitudGuardarPlatoDto("Arepa Reina", "USD", new BigDecimal("7.50"),
                            "2026-12-03", true, false, "idem-1"),
                    r -> r.header("Authorization", "Bearer " + tokenAdmin));
            assertThat(recalRes.code()).isEqualTo(200);
            ResultadoActualizacionPreciosPlatoDto resPrecio = mapper.readValue(
                    recalRes.body().string(), ResultadoActualizacionPreciosPlatoDto.class);
            assertThat(repo.ultimoActorRecalculo).isEqualTo("Admin Principal");
            assertThat(resPrecio.productoActualizado().favorito()).isTrue();
            assertThat(resPrecio.productoActualizado().idCategoria()).isEqualTo(postres.id());

            assertThat(client.get("/api/v1/platos/1/pedidos-abiertos",
                    r -> r.header("Authorization", "Bearer " + tokenAdmin)).code()).isEqualTo(200);
            var conteo = mapper.readValue(
                    client.get("/api/v1/platos/1/pedidos-abiertos",
                            r -> r.header("Authorization", "Bearer " + tokenAdmin)).body().string(),
                    ConteoPedidosPlatoDto.class);
            assertThat(conteo.pedidosAbiertos()).isEqualTo(3);

            assertThat(client.delete("/api/v1/platos/1", null,
                    r -> r.header("Authorization", "Bearer " + tokenAdmin)).code()).isEqualTo(204);
            assertThat(client.post("/api/v1/platos/1/reactivar", Map.of(),
                    r -> r.header("Authorization", "Bearer " + tokenAdmin)).code()).isEqualTo(204);
            assertThat(client.put("/api/v1/platos/categoria",
                    new SolicitudAsignarCategoriaPlatoDto("Arepa Reina", null),
                    r -> r.header("Authorization", "Bearer " + tokenAdmin)).code()).isEqualTo(204);
            assertThat(repo.platoCategoria).doesNotContainKey("arepa reina");

            // Estado inválido en General -> 409
            var estGeneral = client.patch("/api/v1/categorias/1/estado",
                    new SolicitudCambiarEstadoCategoriaDto(false),
                    r -> r.header("Authorization", "Bearer " + tokenAdmin));
            assertThat(estGeneral.code()).isEqualTo(409);
            ErrorApiDto err = mapper.readValue(estGeneral.body().string(), ErrorApiDto.class);
            assertThat(err.codigo()).isEqualTo("CONFLICTO");

            // 404 y 400 de ruta / cuerpo vacío / ID 0 / truncado de texto largo
            assertThat(client.get("/api/v1/categorias/999",
                    r -> r.header("Authorization", "Bearer " + tokenAdmin)).code()).isEqualTo(404);
            var platoInex = client.get("/api/v1/platos/activo?nombre=" + "X".repeat(120),
                    r -> r.header("Authorization", "Bearer " + tokenAdmin));
            assertThat(platoInex.code()).isEqualTo(404);
            ErrorApiDto errInex = mapper.readValue(platoInex.body().string(), ErrorApiDto.class);
            assertThat(errInex.mensaje()).endsWith("...");

            assertThat(client.post("/api/v1/platos/999/reactivar", Map.of(),
                    r -> r.header("Authorization", "Bearer " + tokenAdmin)).code()).isEqualTo(404);
            assertThat(client.put("/api/v1/salas/0",
                    new SolicitudGuardarSalaDto("S", 1, "SALON"),
                    r -> r.header("Authorization", "Bearer " + tokenAdmin)).code()).isEqualTo(400);
            assertThat(client.post("/api/v1/salas", "null",
                    r -> r.header("Authorization", "Bearer " + tokenAdmin)).code()).isEqualTo(400);
        });
    }

    @Test
    void variantesGetConRolLecturaOkYPostSinPermisoGestionarPlatos403() {
        CatalogoRepoMemoria repo = new CatalogoRepoMemoria();
        JavalinTest.test(crearApp(repo), (server, client) -> {
            String tokenMesero = login(client, "mesero@local", "mesero");
            String tokenAdmin = login(client, "admin@local", "admin");

            // GET /api/v1/platos/{id}/variantes con rol CONSULTAR_PLATOS (mesero) -> 200
            var getVar = client.get("/api/v1/platos/1/variantes",
                    r -> r.header("Authorization", "Bearer " + tokenMesero));
            assertThat(getVar.code()).isEqualTo(200);
            List<GrupoVarianteDto> lista = List.of(mapper.readValue(getVar.body().string(), GrupoVarianteDto[].class));
            assertThat(lista).hasSize(2);
            assertThat(lista.get(0).nombre()).isEqualTo("Término");
            assertThat(lista.get(0).opciones()).hasSize(2);
            assertThat(lista.get(1).nombre()).isEqualTo("Extras");
            assertThat(lista.get(1).opciones()).hasSize(2);

            // POST /api/v1/grupos-variantes sin permiso GESTIONAR_PLATOS (mesero) -> 403
            var postGrupo = client.post("/api/v1/grupos-variantes",
                    new SolicitudGuardarGrupoVarianteDto(null, 1, "Nuevo", GrupoVarianteDto.Seleccion.UNICA, 3, true),
                    r -> r.header("Authorization", "Bearer " + tokenMesero));
            assertThat(postGrupo.code()).isEqualTo(403);

            // POST con admin -> 201
            String jsonBody = """
                    {
                        "id": null,
                        "idPlato": 1,
                        "nombre": "Nuevo Grupo",
                        "seleccion": "UNICA",
                        "orden": 3,
                        "activo": true
                    }
                    """;
            var postGrupoAdmin = client.post("/api/v1/grupos-variantes",
                    jsonBody,
                    r -> r.header("Authorization", "Bearer " + tokenAdmin)
                         .header("Content-Type", "application/json"));
            assertThat(postGrupoAdmin.code()).isEqualTo(201);
            GrupoVarianteDto creado = mapper.readValue(postGrupoAdmin.body().string(), GrupoVarianteDto.class);
            assertThat(creado.id()).isGreaterThan(0);
            assertThat(creado.nombre()).isEqualTo("Nuevo Grupo");

            // PUT /api/v1/grupos-variantes/{id} con admin -> 200
            var putGrupo = client.put("/api/v1/grupos-variantes/" + creado.id(),
                    new SolicitudGuardarGrupoVarianteDto(creado.id(), 1, "Grupo Modificado", GrupoVarianteDto.Seleccion.MULTIPLE, 4, true),
                    r -> r.header("Authorization", "Bearer " + tokenAdmin));
            assertThat(putGrupo.code()).isEqualTo(200);
            GrupoVarianteDto modificado = mapper.readValue(putGrupo.body().string(), GrupoVarianteDto.class);
            assertThat(modificado.nombre()).isEqualTo("Grupo Modificado");
            assertThat(modificado.seleccion()).isEqualTo(GrupoVarianteDto.Seleccion.MULTIPLE);

            // DELETE /api/v1/grupos-variantes/{id} con admin -> 204
            var delGrupo = client.delete("/api/v1/grupos-variantes/" + creado.id(), null,
                    r -> r.header("Authorization", "Bearer " + tokenAdmin));
            assertThat(delGrupo.code()).isEqualTo(204);

            // Opciones: POST /api/v1/opciones-variantes con admin -> 201
            var postOpcion = client.post("/api/v1/opciones-variantes",
                    new SolicitudGuardarOpcionVarianteDto(null, 1, "Nueva Opcion", 3, true),
                    r -> r.header("Authorization", "Bearer " + tokenAdmin));
            assertThat(postOpcion.code()).isEqualTo(201);
            OpcionVarianteDto opcionCreada = mapper.readValue(postOpcion.body().string(), OpcionVarianteDto.class);
            assertThat(opcionCreada.id()).isGreaterThan(0);
            assertThat(opcionCreada.nombre()).isEqualTo("Nueva Opcion");

            // PUT /api/v1/opciones-variantes/{id} con admin -> 200
            var putOpcion = client.put("/api/v1/opciones-variantes/" + opcionCreada.id(),
                    new SolicitudGuardarOpcionVarianteDto(opcionCreada.id(), 1, "Opcion Modificada", 4, true),
                    r -> r.header("Authorization", "Bearer " + tokenAdmin));
            assertThat(putOpcion.code()).isEqualTo(200);
            OpcionVarianteDto opcionMod = mapper.readValue(putOpcion.body().string(), OpcionVarianteDto.class);
            assertThat(opcionMod.nombre()).isEqualTo("Opcion Modificada");
            assertThat(opcionMod.activo()).isTrue();

            // DELETE /api/v1/opciones-variantes/{id} con admin -> 204
            var delOpcion = client.delete("/api/v1/opciones-variantes/" + opcionCreada.id(), null,
                    r -> r.header("Authorization", "Bearer " + tokenAdmin));
            assertThat(delOpcion.code()).isEqualTo(204);

            var verInactivosSinPermiso = client.get("/api/v1/platos/1/variantes/administrar",
                    r -> r.header("Authorization", "Bearer " + tokenMesero));
            assertThat(verInactivosSinPermiso.code()).isEqualTo(403);
            var verInactivos = client.get("/api/v1/platos/1/variantes/administrar",
                    r -> r.header("Authorization", "Bearer " + tokenAdmin));
            assertThat(verInactivos.code()).isEqualTo(200);
            List<GrupoVarianteDto> historial = List.of(mapper.readValue(verInactivos.body().string(), GrupoVarianteDto[].class));
            assertThat(historial).anySatisfy(g -> {
                assertThat(g.id()).isEqualTo(creado.id());
                assertThat(g.activo()).isFalse();
            });
            assertThat(historial).flatExtracting(GrupoVarianteDto::opciones)
                    .anySatisfy(o -> {
                        assertThat(o.id()).isEqualTo(opcionCreada.id());
                        assertThat(o.activo()).isFalse();
                    });

            // GET variantes filtra inactivos (soloActivos=true por defecto en el endpoint)
            var getVarFiltrado = client.get("/api/v1/platos/1/variantes",
                    r -> r.header("Authorization", "Bearer " + tokenMesero));
            assertThat(getVarFiltrado.code()).isEqualTo(200);
            List<GrupoVarianteDto> listaFiltrada = List.of(mapper.readValue(getVarFiltrado.body().string(), GrupoVarianteDto[].class));
            // Solo grupos y opciones activos
            assertThat(listaFiltrada).allSatisfy(g -> {
                assertThat(g.activo()).isTrue();
                assertThat(g.opciones()).allSatisfy(o -> assertThat(o.activo()).isTrue());
            });
        });
    }

    private String login(io.javalin.testtools.HttpClient client, String correo, String clave) throws Exception {
        var res = client.post("/api/v1/auth/login", new SolicitudLoginDto(correo, clave, "CAJA-1"));
        assertThat(res.code()).isEqualTo(200);
        return mapper.readValue(res.body().string(), RespuestaLoginDto.class).token();
    }
}
