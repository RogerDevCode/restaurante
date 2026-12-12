package com.restaurante.backend.catalogo;

import com.restaurante.shared.dto.CategoriaDto;
import com.restaurante.shared.dto.GrupoVarianteDto;
import com.restaurante.shared.dto.MesaDto;
import com.restaurante.shared.dto.OpcionVarianteDto;
import com.restaurante.shared.dto.PlatoDto;
import com.restaurante.shared.dto.ResultadoActualizacionPreciosPlatoDto;
import com.restaurante.shared.dto.SalaDto;
import com.restaurante.shared.dto.SolicitudGuardarCategoriaDto;
import com.restaurante.shared.dto.SolicitudGuardarGrupoVarianteDto;
import com.restaurante.shared.dto.SolicitudGuardarOpcionVarianteDto;
import com.restaurante.shared.dto.SolicitudGuardarPlatoDto;
import com.restaurante.shared.dto.SolicitudGuardarSalaDto;

import java.util.List;
import java.util.Optional;

/** Puerto de persistencia transaccional del backend para Salas, Categorías, Platos, Favoritos y Variantes. */
public interface RepositorioCatalogoBackend {

    List<SalaDto> listarSalas();

    SalaDto registrarSala(SolicitudGuardarSalaDto solicitud);

    SalaDto modificarSala(int id, SolicitudGuardarSalaDto solicitud);

    void eliminarSala(int id);

    List<MesaDto> listarMesas(Integer idSala);

    List<CategoriaDto> listarCategorias(boolean incluirInactivas);

    Optional<CategoriaDto> buscarCategoria(int id);

    Optional<CategoriaDto> buscarCategoriaPorNombre(String nombre);

    CategoriaDto obtenerCategoriaGeneral();

    CategoriaDto registrarCategoria(SolicitudGuardarCategoriaDto solicitud);

    CategoriaDto modificarCategoria(int id, SolicitudGuardarCategoriaDto solicitud);

    void eliminarCategoria(int id);

    boolean cambiarEstadoCategoria(int id, boolean activo);

    boolean desactivarCategoriaConReasignacion(int idOrigen, int idDestino);

    boolean asignarCategoriaPlato(String nombrePlato, Integer idCategoria);

    List<PlatoDto> listarPlatos(String nombre, String fecha, boolean soloVenta);

    List<PlatoDto> listarPlatosInactivos();

    Optional<PlatoDto> buscarPlatoActivoPorNombre(String nombre);

    PlatoDto registrarPlato(SolicitudGuardarPlatoDto solicitud);

    PlatoDto modificarPlato(int id, SolicitudGuardarPlatoDto solicitud);

    ResultadoActualizacionPreciosPlatoDto modificarPlatoYRecalcularPendientes(
            int id,
            SolicitudGuardarPlatoDto solicitud,
            String actor
    );

    boolean desactivarPlato(int id);

    boolean reactivarPlato(int id);

    int contarPedidosAbiertosConPlato(int idPlato);

    boolean marcarFavorito(String nombrePlato, boolean favorito);

    // N2: Variantes de plato (grupos y opciones)
    List<GrupoVarianteDto> listarGruposVariantesDePlato(int idPlato, boolean soloActivos);

    GrupoVarianteDto guardarGrupoVariante(SolicitudGuardarGrupoVarianteDto solicitud);

    void eliminarGrupoVariante(int id);

    OpcionVarianteDto guardarOpcionVariante(SolicitudGuardarOpcionVarianteDto solicitud);

    void eliminarOpcionVariante(int id);
}
