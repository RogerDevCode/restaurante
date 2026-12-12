package com.restaurante.backend.catalogo;

import com.restaurante.shared.dto.CategoriaDto;
import com.restaurante.shared.dto.GrupoVarianteDto;
import com.restaurante.shared.dto.MesaDto;
import com.restaurante.shared.dto.OpcionVarianteDto;
import com.restaurante.shared.dto.PlatoDto;
import com.restaurante.shared.dto.ResultadoActualizacionPreciosPlatoDto;
import com.restaurante.shared.dto.SalaDto;
import com.restaurante.shared.dto.SolicitudAsignarCategoriaPlatoDto;
import com.restaurante.shared.dto.SolicitudGuardarCategoriaDto;
import com.restaurante.shared.dto.SolicitudGuardarGrupoVarianteDto;
import com.restaurante.shared.dto.SolicitudGuardarOpcionVarianteDto;
import com.restaurante.shared.dto.SolicitudGuardarPlatoDto;
import com.restaurante.shared.dto.SolicitudGuardarSalaDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ServicioCatalogoBackendTest {

    private final Clock clock = Clock.fixed(Instant.parse("2026-12-03T12:00:00Z"), ZoneOffset.UTC);

    private static RepositorioCatalogoBackend repoStubConPlatos(List<PlatoDto> platos) {
        return new RepositorioCatalogoBackend() {
            @Override public List<SalaDto> listarSalas() { return List.of(); }
            @Override public SalaDto registrarSala(SolicitudGuardarSalaDto s) { return null; }
            @Override public SalaDto modificarSala(int id, SolicitudGuardarSalaDto s) { return null; }
            @Override public void eliminarSala(int id) { }
            @Override public List<MesaDto> listarMesas(Integer idSala) { return List.of(); }
            @Override public List<CategoriaDto> listarCategorias(boolean incluirInactivas) {
                return List.of(
                        new CategoriaDto(1, "General", "#6B7280", 0, true, 0),
                        new CategoriaDto(2, "Activa Con Platos", "#2563EB", 1, true, 2),
                        new CategoriaDto(3, "Inactiva", "#E45A4E", 2, false, 0)
                );
            }
            @Override public Optional<CategoriaDto> buscarCategoria(int id) {
                return listarCategorias(true).stream().filter(c -> c.id() == id).findFirst();
            }
            @Override public Optional<CategoriaDto> buscarCategoriaPorNombre(String nombre) { return Optional.empty(); }
            @Override public CategoriaDto obtenerCategoriaGeneral() { return buscarCategoria(1).orElseThrow(); }
            @Override public CategoriaDto registrarCategoria(SolicitudGuardarCategoriaDto s) { return null; }
            @Override public CategoriaDto modificarCategoria(int id, SolicitudGuardarCategoriaDto s) { return null; }
            @Override public void eliminarCategoria(int id) { }
            @Override public boolean cambiarEstadoCategoria(int id, boolean activo) { return true; }
            @Override public boolean desactivarCategoriaConReasignacion(int o, int d) { return true; }
            @Override public boolean asignarCategoriaPlato(String n, Integer id) { return true; }
            @Override public List<PlatoDto> listarPlatos(String n, String f, boolean soloVenta) { return platos; }
            @Override public List<PlatoDto> listarPlatosInactivos() { return List.of(); }
            @Override public Optional<PlatoDto> buscarPlatoActivoPorNombre(String n) {
                return platos.stream().filter(p -> p.nombre().equalsIgnoreCase(n.trim())).findFirst();
            }
            @Override public PlatoDto registrarPlato(SolicitudGuardarPlatoDto s) { return null; }
            @Override public PlatoDto modificarPlato(int id, SolicitudGuardarPlatoDto s) { return null; }
            @Override public ResultadoActualizacionPreciosPlatoDto modificarPlatoYRecalcularPendientes(
                    int id, SolicitudGuardarPlatoDto s, String actor) { return null; }
            @Override public boolean desactivarPlato(int id) { return id == 1; }
            @Override public boolean reactivarPlato(int id) { return id == 1; }
            @Override public int contarPedidosAbiertosConPlato(int id) { return 0; }
            @Override public boolean marcarFavorito(String n, boolean f) { return true; }
            @Override public List<GrupoVarianteDto> listarGruposVariantesDePlato(int idPlato, boolean soloActivos) {
                return List.of();
            }
            @Override public GrupoVarianteDto guardarGrupoVariante(SolicitudGuardarGrupoVarianteDto solicitud) {
                return new GrupoVarianteDto(1, solicitud.idPlato(), solicitud.nombre(), solicitud.seleccion(), solicitud.orden(), solicitud.activo(), List.of());
            }
            @Override public void eliminarGrupoVariante(int id) { }
            @Override public OpcionVarianteDto guardarOpcionVariante(SolicitudGuardarOpcionVarianteDto solicitud) {
                return new OpcionVarianteDto(1, solicitud.idGrupo(), solicitud.nombre(), solicitud.orden(), solicitud.activo());
            }
            @Override public void eliminarOpcionVariante(int id) { }
        };
    }

    @Test
    void ordenaCatalogoPorFavoritoRankingCategoriaYNombreYUsaFechaActualSiFalta() {
        PlatoDto z = new PlatoDto(1, "Zumo", "2026-12-03", "USD", BigDecimal.ONE, BigDecimal.ONE, BigDecimal.TEN,
                false, false, true, true, null, 0, null, null, false, null);
        PlatoDto favBaja = new PlatoDto(2, "Té", "2026-12-03", "USD", BigDecimal.ONE, BigDecimal.ONE, BigDecimal.TEN,
                false, false, true, true, null, 2, "Bebidas", "#2563EB", true, new BigDecimal("2"));
        PlatoDto favAlta = new PlatoDto(3, "Café", "2026-12-03", "USD", BigDecimal.ONE, BigDecimal.ONE, BigDecimal.TEN,
                false, false, true, true, null, 2, "Bebidas", "#2563EB", true, new BigDecimal("10"));
        PlatoDto rank = new PlatoDto(4, "Arepa", "2026-12-03", "USD", BigDecimal.ONE, BigDecimal.ONE, BigDecimal.TEN,
                false, false, true, true, null, 1, "General", "#6B7280", false, new BigDecimal("5"));

        ServicioCatalogoBackend svc = new ServicioCatalogoBackend(
                repoStubConPlatos(List.of(z, favBaja, favAlta, rank)), clock, ZoneOffset.UTC);

        assertThat(svc.listarPlatos(null, null, true))
                .extracting(PlatoDto::nombre)
                .containsExactly("Café", "Té", "Arepa", "Zumo");
    }

    @Test
    void validaIdsReglasGeneralReasignacionYColisionesDePlatos() {
        PlatoDto existente = new PlatoDto(5, "Pizza", "2026-12-03", "USD", BigDecimal.TEN, BigDecimal.TEN, BigDecimal.TEN,
                false, false, true, true, null, 0, null, null, false, null);
        ServicioCatalogoBackend svc = new ServicioCatalogoBackend(repoStubConPlatos(List.of(existente)), clock, ZoneOffset.UTC);

        assertCodigo(CodigoErrorApi.VALIDACION, () -> svc.modificarSala(0, new SolicitudGuardarSalaDto("S", 1, "SALON")));
        assertCodigo(CodigoErrorApi.VALIDACION, () -> svc.eliminarSala(-1));
        assertCodigo(CodigoErrorApi.VALIDACION, () -> svc.listarMesas(0));
        assertCodigo(CodigoErrorApi.VALIDACION, () -> svc.buscarCategoria(0));
        assertCodigo(CodigoErrorApi.VALIDACION, () -> svc.desactivarCategoriaConReasignacion(2, 2));
        assertCodigo(CodigoErrorApi.NO_ENCONTRADO, () -> svc.buscarCategoria(99));
        assertCodigo(CodigoErrorApi.NO_ENCONTRADO, () -> svc.desactivarPlato(99));
        assertCodigo(CodigoErrorApi.NO_ENCONTRADO, () -> svc.reactivarPlato(99));

        assertCodigo(CodigoErrorApi.CONFLICTO, () -> svc.modificarCategoria(1,
                new SolicitudGuardarCategoriaDto("Renombrada", "#6B7280", 0, true)));
        assertCodigo(CodigoErrorApi.CONFLICTO, () -> svc.modificarCategoria(1,
                new SolicitudGuardarCategoriaDto("General", "#6B7280", 0, false)));
        assertCodigo(CodigoErrorApi.CONFLICTO, () -> svc.eliminarCategoria(1));
        assertCodigo(CodigoErrorApi.CONFLICTO, () -> svc.eliminarCategoria(2));
        assertCodigo(CodigoErrorApi.CONFLICTO, () -> svc.desactivarCategoriaConReasignacion(1, 2));
        assertCodigo(CodigoErrorApi.CONFLICTO, () -> svc.desactivarCategoriaConReasignacion(2, 3));
        assertCodigo(CodigoErrorApi.CONFLICTO, () -> svc.asignarCategoriaPlato(
                new SolicitudAsignarCategoriaPlatoDto("Pizza", 3)));

        assertCodigo(CodigoErrorApi.CONFLICTO, () -> svc.modificarPlato(9,
                new SolicitudGuardarPlatoDto("  pizza ", "USD", BigDecimal.TEN, "2026-12-03", false, false, null)));
    }

    @Test
    void variantesListarGruposConYSinFiltrarInactivos() {
        GrupoVarianteDto grupoActivo = new GrupoVarianteDto(1, 10, "Término", GrupoVarianteDto.Seleccion.UNICA, 1, true, List.of());
        GrupoVarianteDto grupoInactivo = new GrupoVarianteDto(2, 10, "Extras", GrupoVarianteDto.Seleccion.MULTIPLE, 2, false, List.of());

        RepositorioCatalogoBackend repo = new RepositorioCatalogoBackend() {
            @Override public List<SalaDto> listarSalas() { return List.of(); }
            @Override public SalaDto registrarSala(SolicitudGuardarSalaDto s) { return null; }
            @Override public SalaDto modificarSala(int id, SolicitudGuardarSalaDto s) { return null; }
            @Override public void eliminarSala(int id) { }
            @Override public List<MesaDto> listarMesas(Integer idSala) { return List.of(); }
            @Override public List<CategoriaDto> listarCategorias(boolean incluirInactivas) { return List.of(); }
            @Override public Optional<CategoriaDto> buscarCategoria(int id) { return Optional.empty(); }
            @Override public Optional<CategoriaDto> buscarCategoriaPorNombre(String nombre) { return Optional.empty(); }
            @Override public CategoriaDto obtenerCategoriaGeneral() { return null; }
            @Override public CategoriaDto registrarCategoria(SolicitudGuardarCategoriaDto s) { return null; }
            @Override public CategoriaDto modificarCategoria(int id, SolicitudGuardarCategoriaDto s) { return null; }
            @Override public void eliminarCategoria(int id) { }
            @Override public boolean cambiarEstadoCategoria(int id, boolean activo) { return true; }
            @Override public boolean desactivarCategoriaConReasignacion(int o, int d) { return true; }
            @Override public boolean asignarCategoriaPlato(String n, Integer id) { return true; }
            @Override public List<PlatoDto> listarPlatos(String n, String f, boolean soloVenta) { return List.of(); }
            @Override public List<PlatoDto> listarPlatosInactivos() { return List.of(); }
            @Override public Optional<PlatoDto> buscarPlatoActivoPorNombre(String n) { return Optional.empty(); }
            @Override public PlatoDto registrarPlato(SolicitudGuardarPlatoDto s) { return null; }
            @Override public PlatoDto modificarPlato(int id, SolicitudGuardarPlatoDto s) { return null; }
            @Override public ResultadoActualizacionPreciosPlatoDto modificarPlatoYRecalcularPendientes(
                    int id, SolicitudGuardarPlatoDto s, String actor) { return null; }
            @Override public boolean desactivarPlato(int id) { return false; }
            @Override public boolean reactivarPlato(int id) { return false; }
            @Override public int contarPedidosAbiertosConPlato(int id) { return 0; }
            @Override public boolean marcarFavorito(String n, boolean f) { return true; }
            @Override public List<GrupoVarianteDto> listarGruposVariantesDePlato(int idPlato, boolean soloActivos) {
                if (soloActivos) return List.of(grupoActivo);
                return List.of(grupoActivo, grupoInactivo);
            }
            @Override public GrupoVarianteDto guardarGrupoVariante(SolicitudGuardarGrupoVarianteDto solicitud) { return null; }
            @Override public void eliminarGrupoVariante(int id) { }
            @Override public OpcionVarianteDto guardarOpcionVariante(SolicitudGuardarOpcionVarianteDto solicitud) { return null; }
            @Override public void eliminarOpcionVariante(int id) { }
        };

        ServicioCatalogoBackend svc = new ServicioCatalogoBackend(repo, clock, ZoneOffset.UTC);

        assertThat(svc.listarGruposVariantesDePlato(10, true)).hasSize(1);
        assertThat(svc.listarGruposVariantesDePlato(10, true).get(0).nombre()).isEqualTo("Término");
        assertThat(svc.listarGruposVariantesDePlato(10, false)).hasSize(2);
    }

    @Test
    void variantesValidaIdPlatoPositivoEnGuardarGrupo() {
        ServicioCatalogoBackend svc = new ServicioCatalogoBackend(repoStubConPlatos(List.of()), clock, ZoneOffset.UTC);
        assertCodigo(CodigoErrorApi.VALIDACION, () -> svc.guardarGrupoVariante(
                new SolicitudGuardarGrupoVarianteDto(null, 0, "Término", GrupoVarianteDto.Seleccion.UNICA, 1, true)));
    }

    @Test
    void variantesValidaIdGrupoPositivoEnGuardarOpcion() {
        ServicioCatalogoBackend svc = new ServicioCatalogoBackend(repoStubConPlatos(List.of()), clock, ZoneOffset.UTC);
        assertCodigo(CodigoErrorApi.VALIDACION, () -> svc.guardarOpcionVariante(
                new SolicitudGuardarOpcionVarianteDto(null, 0, "Medio", 1, true)));
    }

    @Test
    void variantesValidaIdPositivoEnEliminar() {
        ServicioCatalogoBackend svc = new ServicioCatalogoBackend(repoStubConPlatos(List.of()), clock, ZoneOffset.UTC);
        assertCodigo(CodigoErrorApi.VALIDACION, () -> svc.eliminarGrupoVariante(0));
        assertCodigo(CodigoErrorApi.VALIDACION, () -> svc.eliminarOpcionVariante(-1));
    }

    @Test
    void variantesGuardaGrupoYOpcionDelegaAlRepositorio() {
        RepositorioCatalogoBackend repo = new RepositorioCatalogoBackend() {
            @Override public List<SalaDto> listarSalas() { return List.of(); }
            @Override public SalaDto registrarSala(SolicitudGuardarSalaDto s) { return null; }
            @Override public SalaDto modificarSala(int id, SolicitudGuardarSalaDto s) { return null; }
            @Override public void eliminarSala(int id) { }
            @Override public List<MesaDto> listarMesas(Integer idSala) { return List.of(); }
            @Override public List<CategoriaDto> listarCategorias(boolean incluirInactivas) { return List.of(); }
            @Override public Optional<CategoriaDto> buscarCategoria(int id) { return Optional.empty(); }
            @Override public Optional<CategoriaDto> buscarCategoriaPorNombre(String nombre) { return Optional.empty(); }
            @Override public CategoriaDto obtenerCategoriaGeneral() { return null; }
            @Override public CategoriaDto registrarCategoria(SolicitudGuardarCategoriaDto s) { return null; }
            @Override public CategoriaDto modificarCategoria(int id, SolicitudGuardarCategoriaDto s) { return null; }
            @Override public void eliminarCategoria(int id) { }
            @Override public boolean cambiarEstadoCategoria(int id, boolean activo) { return true; }
            @Override public boolean desactivarCategoriaConReasignacion(int o, int d) { return true; }
            @Override public boolean asignarCategoriaPlato(String n, Integer id) { return true; }
            @Override public List<PlatoDto> listarPlatos(String n, String f, boolean soloVenta) { return List.of(); }
            @Override public List<PlatoDto> listarPlatosInactivos() { return List.of(); }
            @Override public Optional<PlatoDto> buscarPlatoActivoPorNombre(String n) { return Optional.empty(); }
            @Override public PlatoDto registrarPlato(SolicitudGuardarPlatoDto s) { return null; }
            @Override public PlatoDto modificarPlato(int id, SolicitudGuardarPlatoDto s) { return null; }
            @Override public ResultadoActualizacionPreciosPlatoDto modificarPlatoYRecalcularPendientes(
                    int id, SolicitudGuardarPlatoDto s, String actor) { return null; }
            @Override public boolean desactivarPlato(int id) { return false; }
            @Override public boolean reactivarPlato(int id) { return false; }
            @Override public int contarPedidosAbiertosConPlato(int id) { return 0; }
            @Override public boolean marcarFavorito(String n, boolean f) { return true; }
            @Override public List<GrupoVarianteDto> listarGruposVariantesDePlato(int idPlato, boolean soloActivos) { return List.of(); }
            @Override public GrupoVarianteDto guardarGrupoVariante(SolicitudGuardarGrupoVarianteDto solicitud) {
                return new GrupoVarianteDto(42, solicitud.idPlato(), solicitud.nombre(), solicitud.seleccion(), solicitud.orden(), solicitud.activo(), List.of());
            }
            @Override public void eliminarGrupoVariante(int id) { }
            @Override public OpcionVarianteDto guardarOpcionVariante(SolicitudGuardarOpcionVarianteDto solicitud) {
                return new OpcionVarianteDto(101, solicitud.idGrupo(), solicitud.nombre(), solicitud.orden(), solicitud.activo());
            }
            @Override public void eliminarOpcionVariante(int id) { }
        };

        ServicioCatalogoBackend svc = new ServicioCatalogoBackend(repo, clock, ZoneOffset.UTC);

        GrupoVarianteDto grupo = svc.guardarGrupoVariante(new SolicitudGuardarGrupoVarianteDto(
                null, 10, "Término", GrupoVarianteDto.Seleccion.UNICA, 1, true));
        assertThat(grupo.id()).isEqualTo(42);
        assertThat(grupo.nombre()).isEqualTo("Término");
        assertThat(grupo.seleccion()).isEqualTo(GrupoVarianteDto.Seleccion.UNICA);

        OpcionVarianteDto opcion = svc.guardarOpcionVariante(new SolicitudGuardarOpcionVarianteDto(
                null, 42, "Medio", 1, true));
        assertThat(opcion.id()).isEqualTo(101);
        assertThat(opcion.nombre()).isEqualTo("Medio");
    }

    private static void assertCodigo(CodigoErrorApi esperado, org.assertj.core.api.ThrowableAssert.ThrowingCallable op) {
        assertThatThrownBy(op)
                .isInstanceOf(ExcepcionApi.class)
                .satisfies(ex -> assertThat(((ExcepcionApi) ex).getCodigo()).isEqualTo(esperado));
    }
}
