package com.restaurante.backend.catalogo;

import com.restaurante.backend.eventos.BusEventos;
import com.restaurante.backend.eventos.TopicosEventos;
import com.restaurante.shared.catalogo.ReglasCatalogo;
import com.restaurante.shared.dto.CategoriaDto;
import com.restaurante.shared.dto.ConteoPedidosPlatoDto;
import com.restaurante.shared.dto.GrupoVarianteDto;
import com.restaurante.shared.dto.MesaDto;
import com.restaurante.shared.dto.OpcionVarianteDto;
import com.restaurante.shared.dto.PlatoDto;
import com.restaurante.shared.dto.ResultadoActualizacionPreciosPlatoDto;
import com.restaurante.shared.dto.SalaDto;
import com.restaurante.shared.dto.SolicitudAsignarCategoriaPlatoDto;
import com.restaurante.shared.dto.SolicitudFavoritoDto;
import com.restaurante.shared.dto.SolicitudGuardarCategoriaDto;
import com.restaurante.shared.dto.SolicitudGuardarGrupoVarianteDto;
import com.restaurante.shared.dto.SolicitudGuardarOpcionVarianteDto;
import com.restaurante.shared.dto.SolicitudGuardarPlatoDto;
import com.restaurante.shared.dto.SolicitudGuardarSalaDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** Reglas de negocio y coordinación del catálogo del restaurante en el backend HTTP. */
public final class ServicioCatalogoBackend {

    private static final Comparator<PlatoDto> ORDEN_CATALOGO_PLATOS = Comparator
            .comparing(PlatoDto::favorito, Comparator.reverseOrder())
            .thenComparing(p -> p.rankingTotal() != null ? p.rankingTotal() : BigDecimal.ZERO, Comparator.reverseOrder())
            .thenComparing(PlatoDto::categoriaNombre, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER))
            .thenComparing(p -> p.nombre() != null ? p.nombre() : "", String.CASE_INSENSITIVE_ORDER);

    private final RepositorioCatalogoBackend repositorio;
    private final Clock clock;
    private final ZoneId zonaHoraria;
    private BusEventos busEventos;

    public ServicioCatalogoBackend conBusEventos(BusEventos busEventos) {
        this.busEventos = busEventos;
        return this;
    }

    private void publicar(String topico) {
        if (busEventos != null) {
            busEventos.publicar(topico);
        }
    }

    public ServicioCatalogoBackend(RepositorioCatalogoBackend repositorio, Clock clock, ZoneId zonaHoraria) {
        this.repositorio = Objects.requireNonNull(repositorio, "repositorio es obligatorio");
        this.clock = Objects.requireNonNull(clock, "clock es obligatorio");
        this.zonaHoraria = Objects.requireNonNull(zonaHoraria, "zonaHoraria es obligatoria");
    }

    public List<SalaDto> listarSalas() {
        return repositorio.listarSalas();
    }

    public SalaDto registrarSala(SolicitudGuardarSalaDto solicitud) {
        Objects.requireNonNull(solicitud, "solicitud de sala es obligatoria");
        SalaDto registrada = repositorio.registrarSala(solicitud);
        publicar(TopicosEventos.SALAS);
        publicar(TopicosEventos.MESAS);
        return registrada;
    }

    public SalaDto modificarSala(int id, SolicitudGuardarSalaDto solicitud) {
        validarIdPositivo(id, "sala");
        Objects.requireNonNull(solicitud, "solicitud de sala es obligatoria");
        SalaDto modificada = repositorio.modificarSala(id, solicitud);
        publicar(TopicosEventos.SALAS);
        publicar(TopicosEventos.MESAS);
        return modificada;
    }

    public void eliminarSala(int id) {
        validarIdPositivo(id, "sala");
        repositorio.eliminarSala(id);
        publicar(TopicosEventos.SALAS);
        publicar(TopicosEventos.MESAS);
    }

    public List<MesaDto> listarMesas(Integer idSala) {
        if (idSala != null) {
            validarIdPositivo(idSala, "sala");
        }
        return repositorio.listarMesas(idSala);
    }

    public List<CategoriaDto> listarCategorias(boolean incluirInactivas) {
        return repositorio.listarCategorias(incluirInactivas);
    }

    public CategoriaDto buscarCategoria(int id) {
        validarIdPositivo(id, "categoría");
        return repositorio.buscarCategoria(id)
                .orElseThrow(() -> noEncontrado("Categoría no encontrada: #" + id));
    }

    public CategoriaDto buscarCategoriaPorNombre(String nombre) {
        String limpio = ReglasCatalogo.validarNombreCategoria(nombre);
        return repositorio.buscarCategoriaPorNombre(limpio)
                .orElseThrow(() -> noEncontrado("Categoría no encontrada: '" + limpio + "'."));
    }

    public CategoriaDto obtenerCategoriaGeneral() {
        return repositorio.obtenerCategoriaGeneral();
    }

    public CategoriaDto registrarCategoria(SolicitudGuardarCategoriaDto solicitud) {
        Objects.requireNonNull(solicitud, "solicitud de categoría es obligatoria");
        verificarColorUnico(solicitud.color(), -1);
        CategoriaDto registrada = repositorio.registrarCategoria(solicitud);
        publicar(TopicosEventos.CATEGORIAS);
        return registrada;
    }

    public CategoriaDto modificarCategoria(int id, SolicitudGuardarCategoriaDto solicitud) {
        validarIdPositivo(id, "categoría");
        Objects.requireNonNull(solicitud, "solicitud de categoría es obligatoria");
        CategoriaDto actual = buscarCategoria(id);
        if (ReglasCatalogo.esCategoriaGeneral(actual.nombre())) {
            if (!ReglasCatalogo.esCategoriaGeneral(solicitud.nombre())) {
                throw conflicto("La categoría 'General' es la categoría canónica del sistema y no se puede renombrar.");
            }
            if (!solicitud.activo()) {
                throw conflicto("La categoría 'General' es obligatoria y no se puede desactivar.");
            }
        }
        verificarColorUnico(solicitud.color(), id);
        CategoriaDto modificada = repositorio.modificarCategoria(id, solicitud);
        publicar(TopicosEventos.CATEGORIAS);
        publicar(TopicosEventos.PLATOS);
        return modificada;
    }

    public void eliminarCategoria(int id) {
        validarIdPositivo(id, "categoría");
        CategoriaDto actual = buscarCategoria(id);
        if (ReglasCatalogo.esCategoriaGeneral(actual.nombre())) {
            throw conflicto("La categoría 'General' no se puede eliminar ni dar de baja.");
        }
        if (actual.platosAsociados() > 0) {
            throw conflicto("No se puede eliminar una categoría que ya tiene platos asignados. Reasigna los platos primero.");
        }
        repositorio.eliminarCategoria(id);
        publicar(TopicosEventos.CATEGORIAS);
    }

    public boolean cambiarEstadoCategoria(int id, boolean activo) {
        validarIdPositivo(id, "categoría");
        CategoriaDto actual = buscarCategoria(id);
        if (!activo && ReglasCatalogo.esCategoriaGeneral(actual.nombre())) {
            throw conflicto("La categoría 'General' no se puede desactivar.");
        }
        boolean cambiado = repositorio.cambiarEstadoCategoria(id, activo);
        if (cambiado) {
            publicar(TopicosEventos.CATEGORIAS);
            publicar(TopicosEventos.PLATOS);
        }
        return cambiado;
    }

    public boolean desactivarCategoriaConReasignacion(int idOrigen, int idDestino) {
        validarIdPositivo(idOrigen, "categoría origen");
        validarIdPositivo(idDestino, "categoría destino");
        if (idOrigen == idDestino) {
            throw validacion("La categoría destino debe ser diferente a la categoría que se desea dar de baja.");
        }
        CategoriaDto origen = buscarCategoria(idOrigen);
        if (ReglasCatalogo.esCategoriaGeneral(origen.nombre())) {
            throw conflicto("La categoría 'General' no se puede eliminar ni dar de baja.");
        }
        CategoriaDto destino = buscarCategoria(idDestino);
        if (!destino.activo()) {
            throw conflicto("La categoría destino seleccionada debe estar activa.");
        }
        boolean desactivada = repositorio.desactivarCategoriaConReasignacion(idOrigen, idDestino);
        if (desactivada) {
            publicar(TopicosEventos.CATEGORIAS);
            publicar(TopicosEventos.PLATOS);
        }
        return desactivada;
    }

    public boolean asignarCategoriaPlato(SolicitudAsignarCategoriaPlatoDto solicitud) {
        Objects.requireNonNull(solicitud, "solicitud de asignación es obligatoria");
        if (solicitud.idCategoria() != null) {
            CategoriaDto cat = buscarCategoria(solicitud.idCategoria());
            if (!cat.activo()) {
                throw conflicto("No se puede asignar una categoría inactiva a un plato.");
            }
        }
        boolean asignada = repositorio.asignarCategoriaPlato(solicitud.nombrePlato(), solicitud.idCategoria());
        if (asignada) {
            publicar(TopicosEventos.PLATOS);
        }
        return asignada;
    }

    public List<PlatoDto> listarPlatos(String nombre, String fecha, boolean soloVenta) {
        String filtroNombre = nombre != null ? nombre.trim() : "";
        String fechaEfectiva = (fecha == null || fecha.isBlank())
                ? LocalDate.now(clock.withZone(zonaHoraria)).toString()
                : ReglasCatalogo.validarFechaMenu(fecha);
        List<PlatoDto> base = new ArrayList<>(repositorio.listarPlatos(filtroNombre, fechaEfectiva, soloVenta));
        base.sort(ORDEN_CATALOGO_PLATOS);
        return List.copyOf(base);
    }

    public List<PlatoDto> listarPlatosInactivos() {
        return repositorio.listarPlatosInactivos();
    }

    public Optional<PlatoDto> buscarPlatoActivoPorNombre(String nombre) {
        String limpio = ReglasCatalogo.validarNombrePlato(nombre);
        return repositorio.buscarPlatoActivoPorNombre(limpio);
    }

    public PlatoDto registrarPlato(SolicitudGuardarPlatoDto solicitud) {
        Objects.requireNonNull(solicitud, "solicitud de plato es obligatoria");
        if (repositorio.buscarPlatoActivoPorNombre(solicitud.nombre()).isPresent()) {
            throw conflicto("Ya existe el plato activo '" + solicitud.nombre()
                    + "'. Selecciónelo en la tabla y use Editar para modificarlo.");
        }
        PlatoDto registrado = repositorio.registrarPlato(solicitud);
        publicar(TopicosEventos.PLATOS);
        return registrado;
    }

    public PlatoDto modificarPlato(int id, SolicitudGuardarPlatoDto solicitud) {
        validarIdPositivo(id, "plato");
        Objects.requireNonNull(solicitud, "solicitud de plato es obligatoria");
        verificarSinOtroPlatoActivoConNombre(solicitud.nombre(), id);
        PlatoDto modificado = repositorio.modificarPlato(id, solicitud);
        publicar(TopicosEventos.PLATOS);
        publicar(TopicosEventos.STOCK);
        return modificado;
    }

    public ResultadoActualizacionPreciosPlatoDto modificarPlatoYRecalcularPendientes(
            int id,
            SolicitudGuardarPlatoDto solicitud,
            String actor
    ) {
        validarIdPositivo(id, "plato");
        Objects.requireNonNull(solicitud, "solicitud de plato es obligatoria");
        verificarSinOtroPlatoActivoConNombre(solicitud.nombre(), id);
        String actorEfectivo = (actor != null && !actor.isBlank()) ? actor.trim() : "Sistema";
        ResultadoActualizacionPreciosPlatoDto resultado = repositorio.modificarPlatoYRecalcularPendientes(id, solicitud, actorEfectivo);
        publicar(TopicosEventos.PLATOS);
        publicar(TopicosEventos.PEDIDOS);
        publicar(TopicosEventos.STOCK);
        return resultado;
    }

    private void verificarSinOtroPlatoActivoConNombre(String nombre, int idActual) {
        Optional<PlatoDto> existente = repositorio.buscarPlatoActivoPorNombre(nombre);
        if (existente.isPresent() && existente.get().id() != idActual) {
            throw conflicto("Ya existe el plato activo '" + nombre
                    + "'. Selecciónelo en la tabla y use Editar para modificarlo.");
        }
    }

    public boolean desactivarPlato(int id) {
        validarIdPositivo(id, "plato");
        if (!repositorio.desactivarPlato(id)) {
            throw noEncontrado("Plato no encontrado: #" + id);
        }
        publicar(TopicosEventos.PLATOS);
        return true;
    }

    public boolean reactivarPlato(int id) {
        validarIdPositivo(id, "plato");
        if (!repositorio.reactivarPlato(id)) {
            throw noEncontrado("Plato no encontrado: #" + id);
        }
        publicar(TopicosEventos.PLATOS);
        return true;
    }

    public ConteoPedidosPlatoDto contarPedidosAbiertosConPlato(int idPlato) {
        validarIdPositivo(idPlato, "plato");
        return new ConteoPedidosPlatoDto(idPlato, repositorio.contarPedidosAbiertosConPlato(idPlato));
    }

    public boolean marcarFavorito(SolicitudFavoritoDto solicitud) {
        Objects.requireNonNull(solicitud, "solicitud de favorito es obligatoria");
        boolean marcado = repositorio.marcarFavorito(solicitud.nombrePlato(), solicitud.favorito());
        if (marcado) {
            publicar(TopicosEventos.PLATOS);
        }
        return marcado;
    }

    // N2: Variantes de plato (grupos y opciones)
    public List<GrupoVarianteDto> listarGruposVariantesDePlato(int idPlato, boolean soloActivos) {
        validarIdPositivo(idPlato, "plato");
        return repositorio.listarGruposVariantesDePlato(idPlato, soloActivos);
    }

    public GrupoVarianteDto guardarGrupoVariante(SolicitudGuardarGrupoVarianteDto solicitud) {
        Objects.requireNonNull(solicitud, "solicitud de grupo de variantes es obligatoria");
        if (solicitud.idPlato() <= 0) {
            throw validacion("El identificador del plato debe ser positivo.");
        }
        // La integridad referencial (FK plato) se valida en la capa de persistencia
        GrupoVarianteDto guardado = repositorio.guardarGrupoVariante(solicitud);
        publicar(TopicosEventos.PLATOS);
        return guardado;
    }

    public void eliminarGrupoVariante(int id) {
        validarIdPositivo(id, "grupo de variantes");
        repositorio.eliminarGrupoVariante(id);
        publicar(TopicosEventos.PLATOS);
    }

    public OpcionVarianteDto guardarOpcionVariante(SolicitudGuardarOpcionVarianteDto solicitud) {
        Objects.requireNonNull(solicitud, "solicitud de opción de variante es obligatoria");
        if (solicitud.idGrupo() <= 0) {
            throw validacion("El identificador del grupo de variantes debe ser positivo.");
        }
        OpcionVarianteDto guardada = repositorio.guardarOpcionVariante(solicitud);
        publicar(TopicosEventos.PLATOS);
        return guardada;
    }

    public void eliminarOpcionVariante(int id) {
        validarIdPositivo(id, "opción de variante");
        repositorio.eliminarOpcionVariante(id);
        publicar(TopicosEventos.PLATOS);
    }

    private void verificarColorUnico(String colorHex, int idIgnorar) {
        for (CategoriaDto existente : repositorio.listarCategorias(true)) {
            if (existente.id() != idIgnorar && colorHex.equalsIgnoreCase(existente.color())) {
                throw conflicto("El color " + colorHex + " ya está usado por la categoría '" + existente.nombre() + "'.");
            }
        }
    }

    private static void validarIdPositivo(int id, String entidad) {
        if (id <= 0) {
            throw validacion("El identificador de " + entidad + " debe ser positivo.");
        }
    }

    private static ExcepcionApi validacion(String msg) {
        return new ExcepcionApi(CodigoErrorApi.VALIDACION, msg);
    }

    private static ExcepcionApi conflicto(String msg) {
        return new ExcepcionApi(CodigoErrorApi.CONFLICTO, msg);
    }

    private static ExcepcionApi noEncontrado(String msg) {
        return new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO, msg);
    }
}
