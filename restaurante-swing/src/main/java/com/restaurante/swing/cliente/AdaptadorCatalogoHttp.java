package com.restaurante.swing.cliente;

import Modelo.Categoria;
import Modelo.CategoriaRepositorio;
import Modelo.DataAccessException;
import Modelo.ErrorAplicacionException;
import Modelo.FavoritoRepositorio;
import Modelo.Platos;
import Modelo.PlatosRepositorio;
import Modelo.ResultadoActualizacionPrecios;
import Modelo.Salas;
import Modelo.SalasRepositorio;
import com.restaurante.shared.dto.CategoriaDto;
import com.restaurante.shared.dto.PlatoDto;
import com.restaurante.shared.dto.ResultadoActualizacionPreciosPlatoDto;
import com.restaurante.shared.dto.SalaDto;
import com.restaurante.shared.dto.SolicitudAsignarCategoriaPlatoDto;
import com.restaurante.shared.dto.SolicitudFavoritoDto;
import com.restaurante.shared.dto.SolicitudGuardarCategoriaDto;
import com.restaurante.shared.dto.SolicitudGuardarPlatoDto;
import com.restaurante.shared.dto.SolicitudGuardarSalaDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Adaptador HTTP remoto de catálogo para Swing que expone los cuatro puertos del dominio
 * ({@link SalasRepositorio}, {@link CategoriaRepositorio}, {@link PlatosRepositorio},
 * {@link FavoritoRepositorio}) compartiendo cliente HTTP, bearer y traducción de errores.
 */
public final class AdaptadorCatalogoHttp {

    private final ClienteHttpBackend cliente;
    private final Supplier<String> proveedorToken;

    private final SalasRepositorio salasRepositorio = new SalasRemotas();
    private final CategoriaRepositorio categoriaRepositorio = new CategoriasRemotas();
    private final PlatosRepositorio platosRepositorio = new PlatosRemotos();
    private final FavoritoRepositorio favoritoRepositorio = new FavoritosRemotos();

    public AdaptadorCatalogoHttp(ClienteHttpBackend cliente, Supplier<String> proveedorToken) {
        this.cliente = Objects.requireNonNull(cliente, "cliente es obligatorio");
        this.proveedorToken = Objects.requireNonNull(proveedorToken, "proveedorToken es obligatorio");
    }

    public SalasRepositorio salas() {
        return salasRepositorio;
    }

    public CategoriaRepositorio categorias() {
        return categoriaRepositorio;
    }

    public PlatosRepositorio platos() {
        return platosRepositorio;
    }

    public FavoritoRepositorio favoritos() {
        return favoritoRepositorio;
    }

    private final class SalasRemotas implements SalasRepositorio {
        @Override
        public boolean registrar(Salas sala) {
            try {
                SalaDto creada = cliente.registrarSala(
                        requerirToken(),
                        new SolicitudGuardarSalaDto(sala.getNombre(), sala.getMesas(), sala.getTipo())
                );
                sala.setId(creada.id());
                sala.setTipo(creada.tipo());
                return true;
            } catch (ExcepcionApi ex) {
                throw traducirExcepcion(ex);
            }
        }

        @Override
        public List<Salas> listar() {
            try {
                return cliente.listarSalas(requerirToken()).stream()
                        .map(s -> new Salas(s.id(), s.nombre(), s.mesas(), s.tipo()))
                        .toList();
            } catch (ExcepcionApi ex) {
                throw traducirExcepcion(ex);
            }
        }

        @Override
        public boolean eliminar(int id) {
            try {
                cliente.eliminarSala(requerirToken(), id);
                return true;
            } catch (ExcepcionApi ex) {
                throw traducirExcepcion(ex);
            }
        }

        @Override
        public boolean modificar(Salas sala) {
            try {
                SalaDto modificada = cliente.modificarSala(
                        requerirToken(),
                        sala.getId(),
                        new SolicitudGuardarSalaDto(sala.getNombre(), sala.getMesas(), sala.getTipo())
                );
                sala.setTipo(modificada.tipo());
                return true;
            } catch (ExcepcionApi ex) {
                throw traducirExcepcion(ex);
            }
        }
    }

    private final class CategoriasRemotas implements CategoriaRepositorio {
        @Override
        public int registrar(Categoria categoria) {
            try {
                CategoriaDto creada = cliente.registrarCategoria(
                        requerirToken(),
                        new SolicitudGuardarCategoriaDto(
                                categoria.getNombre(), categoria.getColor(), categoria.getOrden(), categoria.isActivo(),
                                categoria.isVaACocina() ? Boolean.TRUE : Boolean.FALSE)
                );
                categoria.setId(creada.id());
                return creada.id();
            } catch (ExcepcionApi ex) {
                throw traducirExcepcion(ex);
            }
        }

        @Override
        public boolean modificar(Categoria categoria) {
            try {
                cliente.modificarCategoria(
                        requerirToken(),
                        categoria.getId(),
                        new SolicitudGuardarCategoriaDto(
                                categoria.getNombre(), categoria.getColor(), categoria.getOrden(), categoria.isActivo(),
                                categoria.isVaACocina() ? Boolean.TRUE : Boolean.FALSE)
                );
                return true;
            } catch (ExcepcionApi ex) {
                throw traducirExcepcion(ex);
            }
        }

        @Override
        public boolean eliminar(int id) {
            try {
                cliente.eliminarCategoria(requerirToken(), id);
                return true;
            } catch (ExcepcionApi ex) {
                throw traducirExcepcion(ex);
            }
        }

        @Override
        public List<Categoria> listar() {
            return listarCategorias(false);
        }

        @Override
        public List<Categoria> listarTodas() {
            return listarCategorias(true);
        }

        private List<Categoria> listarCategorias(boolean incluirInactivas) {
            try {
                return cliente.listarCategorias(requerirToken(), incluirInactivas).stream()
                        .map(AdaptadorCatalogoHttp::aModeloCategoria)
                        .toList();
            } catch (ExcepcionApi ex) {
                throw traducirExcepcion(ex);
            }
        }

        @Override
        public Categoria buscar(int id) {
            try {
                return aModeloCategoria(cliente.buscarCategoria(requerirToken(), id));
            } catch (ExcepcionApi ex) {
                if (ex.getCodigo() == CodigoErrorApi.NO_ENCONTRADO) {
                    return null;
                }
                throw traducirExcepcion(ex);
            }
        }

        @Override
        public Categoria buscarPorNombre(String nombre) {
            try {
                return aModeloCategoria(cliente.buscarCategoriaPorNombre(requerirToken(), nombre));
            } catch (ExcepcionApi ex) {
                if (ex.getCodigo() == CodigoErrorApi.NO_ENCONTRADO) {
                    return null;
                }
                throw traducirExcepcion(ex);
            }
        }

        @Override
        public Categoria obtenerGeneral() {
            try {
                return aModeloCategoria(cliente.obtenerCategoriaGeneral(requerirToken()));
            } catch (ExcepcionApi ex) {
                throw traducirExcepcion(ex);
            }
        }

        @Override
        public boolean cambiarEstadoActivo(int id, boolean activo) {
            try {
                cliente.cambiarEstadoCategoria(requerirToken(), id, activo);
                return true;
            } catch (ExcepcionApi ex) {
                throw traducirExcepcion(ex);
            }
        }

        @Override
        public boolean desactivarConReasignacion(int idCategoriaADesactivar, int idCategoriaDestino) {
            try {
                cliente.desactivarCategoriaConReasignacion(
                        requerirToken(), idCategoriaADesactivar, idCategoriaDestino);
                return true;
            } catch (ExcepcionApi ex) {
                throw traducirExcepcion(ex);
            }
        }

        @Override
        public boolean asignarPlato(String nombrePlato, int idCategoria) {
            try {
                cliente.asignarCategoriaPlato(
                        requerirToken(),
                        new SolicitudAsignarCategoriaPlatoDto(nombrePlato, idCategoria)
                );
                return true;
            } catch (ExcepcionApi ex) {
                throw traducirExcepcion(ex);
            }
        }

        @Override
        public boolean quitarAsignacionPlato(String nombrePlato) {
            try {
                cliente.asignarCategoriaPlato(
                        requerirToken(),
                        new SolicitudAsignarCategoriaPlatoDto(nombrePlato, null)
                );
                return true;
            } catch (ExcepcionApi ex) {
                throw traducirExcepcion(ex);
            }
        }

        @Override
        public boolean categoriaEnUso(int idCategoria) {
            return contarPlatosEnCategoria(idCategoria) > 0;
        }

        @Override
        public int contarPlatosEnCategoria(int idCategoria) {
            try {
                return cliente.buscarCategoria(requerirToken(), idCategoria).platosAsociados();
            } catch (ExcepcionApi ex) {
                if (ex.getCodigo() == CodigoErrorApi.NO_ENCONTRADO) {
                    return 0;
                }
                throw traducirExcepcion(ex);
            }
        }
    }

    private final class PlatosRemotos implements PlatosRepositorio {
        @Override
        public boolean registrar(Platos plato) {
            try {
                PlatoDto creado = cliente.registrarPlato(requerirToken(), aSolicitudPlato(plato, null));
                copiarAPlato(creado, plato);
                return true;
            } catch (ExcepcionApi ex) {
                throw traducirExcepcion(ex);
            }
        }

        @Override
        public List<Platos> listarPorFecha(String nombre, String fecha) {
            try {
                return cliente.listarPlatos(requerirToken(), nombre, fecha, false).stream()
                        .map(AdaptadorCatalogoHttp::aModeloPlato)
                        .toList();
            } catch (ExcepcionApi ex) {
                throw traducirExcepcion(ex);
            }
        }

        @Override
        public List<Platos> listarPlatosParaVenta(String nombre, String fecha) {
            try {
                return cliente.listarPlatos(requerirToken(), nombre, fecha, true).stream()
                        .map(AdaptadorCatalogoHttp::aModeloPlato)
                        .toList();
            } catch (ExcepcionApi ex) {
                throw traducirExcepcion(ex);
            }
        }

        @Override
        public boolean desactivar(int id) {
            try {
                cliente.desactivarPlato(requerirToken(), id);
                return true;
            } catch (ExcepcionApi ex) {
                throw traducirExcepcion(ex);
            }
        }

        @Override
        public boolean reactivar(int id) {
            try {
                cliente.reactivarPlato(requerirToken(), id);
                return true;
            } catch (ExcepcionApi ex) {
                throw traducirExcepcion(ex);
            }
        }

        @Override
        public List<Platos> listarInactivos() {
            try {
                return cliente.listarPlatosInactivos(requerirToken()).stream()
                        .map(AdaptadorCatalogoHttp::aModeloPlato)
                        .toList();
            } catch (ExcepcionApi ex) {
                throw traducirExcepcion(ex);
            }
        }

        @Override
        public boolean modificar(Platos plato) {
            try {
                PlatoDto actualizado = cliente.modificarPlato(
                        requerirToken(), plato.getId(), aSolicitudPlato(plato, null));
                copiarAPlato(actualizado, plato);
                return true;
            } catch (ExcepcionApi ex) {
                throw traducirExcepcion(ex);
            }
        }

        @Override
        public Optional<Platos> buscarActivoPorNombre(String nombre) {
            try {
                return Optional.of(aModeloPlato(cliente.buscarPlatoActivoPorNombre(requerirToken(), nombre)));
            } catch (ExcepcionApi ex) {
                if (ex.getCodigo() == CodigoErrorApi.NO_ENCONTRADO) {
                    return Optional.empty();
                }
                throw traducirExcepcion(ex);
            }
        }

        @Override
        public ResultadoActualizacionPrecios modificarProductoYRecalcularPendientes(Platos plato, String usuario) {
            try {
                String key = UUID.randomUUID().toString();
                ResultadoActualizacionPreciosPlatoDto res = cliente.modificarPlatoYRecalcularPendientes(
                        requerirToken(), plato.getId(), aSolicitudPlato(plato, key));
                copiarAPlato(res.productoActualizado(), plato);
                return new ResultadoActualizacionPrecios(
                        plato,
                        res.pedidosRecalculados(),
                        res.totalAnteriorVes(),
                        res.totalNuevoVes(),
                        res.pedidosAfectados(),
                        res.lineasNoEnlazadasOmitidas()
                );
            } catch (ExcepcionApi ex) {
                throw traducirExcepcion(ex);
            }
        }

        @Override
        public int contarPedidosAbiertosConPlato(int idPlato) {
            try {
                return cliente.contarPedidosAbiertosConPlato(requerirToken(), idPlato).pedidosAbiertos();
            } catch (ExcepcionApi ex) {
                throw traducirExcepcion(ex);
            }
        }
    }

    private final class FavoritosRemotos implements FavoritoRepositorio {
        @Override
        public boolean marcar(String nombrePlato, boolean favorito) {
            try {
                cliente.marcarFavorito(requerirToken(), new SolicitudFavoritoDto(nombrePlato, favorito));
                return true;
            } catch (ExcepcionApi ex) {
                throw traducirExcepcion(ex);
            }
        }
    }

    private String requerirToken() {
        String token = proveedorToken.get();
        if (token == null || token.isBlank()) {
            throw new DataAccessException("No hay sesión activa con el servidor backend.",
                    new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO, "No hay sesión activa con el servidor backend."));
        }
        return token.trim();
    }

    private static SolicitudGuardarPlatoDto aSolicitudPlato(Platos plato, String idempotencyKey) {
        BigDecimal primario = plato.getPrecioDecimal();
        if (primario == null) {
            primario = "VES".equalsIgnoreCase(plato.getMonedaBase()) ? plato.getPrecioVes() : plato.getPrecioUsd();
        }
        return new SolicitudGuardarPlatoDto(
                plato.getNombre(),
                plato.getMonedaBase(),
                primario,
                plato.getFecha(),
                plato.isAplicaIva(),
                plato.getPrecioIncluyeIva(),
                idempotencyKey,
                plato.isControlaStock(),
                plato.getStockActual(),
                plato.getStockMinimo(),
                plato.getEnviarCocina()
        );
    }

    private static Categoria aModeloCategoria(CategoriaDto dto) {
        Categoria categoria = new Categoria(dto.id(), dto.nombre(), dto.color(), dto.orden(), dto.activo());
        categoria.setVaACocina(!Boolean.FALSE.equals(dto.vaACocina()));
        return categoria;
    }

    private static Platos aModeloPlato(PlatoDto dto) {
        Platos p = new Platos();
        copiarAPlato(dto, p);
        return p;
    }

    private static void copiarAPlato(PlatoDto dto, Platos destino) {
        if (dto == null || destino == null) {
            return;
        }
        destino.setId(dto.id());
        destino.setNombre(dto.nombre());
        destino.setFecha(dto.fecha());
        destino.setMonedaBase(dto.monedaBase());
        destino.setPrecioUsd(dto.precioUsd());
        destino.setPrecioVes(dto.precioVes());
        if (dto.precio() != null) {
            destino.setPrecioDecimal(dto.precio());
        }
        destino.setAplicaIva(dto.aplicaIva());
        destino.setPrecioIncluyeIva(dto.precioIncluyeIva());
        destino.setPrecioClasificado(dto.precioClasificado());
        destino.setActivo(dto.activo());
        destino.setDesactivadoEn(dto.desactivadoEn());
        destino.setIdCategoria(dto.idCategoria());
        destino.setCategoriaNombre(dto.categoriaNombre());
        destino.setCategoriaColor(dto.categoriaColor());
        destino.setFavorito(dto.favorito());
        destino.setRankingTotal(dto.rankingTotal());
        destino.setControlaStock(dto.controlaStock());
        destino.setStockActual(dto.stockActual());
        destino.setStockMinimo(dto.stockMinimo());
        destino.setEnviarCocina(dto.enviarCocina());
        destino.setCategoriaVaACocina(!Boolean.FALSE.equals(dto.categoriaVaACocina()));
    }

    private static ErrorAplicacionException traducirExcepcion(ExcepcionApi ex) {
        CodigoErrorApi cod = ex.getCodigo();
        if (cod == CodigoErrorApi.VALIDACION
                || cod == CodigoErrorApi.CONFLICTO
                || cod == CodigoErrorApi.NO_ENCONTRADO
                || cod == CodigoErrorApi.PROHIBIDO) {
            return ErrorAplicacionException.validacion(ex.getMessage());
        }
        return new DataAccessException(ex.getMessage(), ex);
    }
}
