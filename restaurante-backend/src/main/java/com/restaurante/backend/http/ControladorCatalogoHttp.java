package com.restaurante.backend.http;

import com.restaurante.backend.catalogo.ServicioCatalogoBackend;
import com.restaurante.shared.dto.GrupoVarianteDto;
import com.restaurante.shared.dto.OpcionVarianteDto;
import com.restaurante.shared.dto.PlatoDto;
import com.restaurante.shared.dto.SalaDto;
import com.restaurante.shared.dto.SolicitudAsignarCategoriaPlatoDto;
import com.restaurante.shared.dto.SolicitudCambiarEstadoCategoriaDto;
import com.restaurante.shared.dto.SolicitudFavoritoDto;
import com.restaurante.shared.dto.SolicitudGuardarCategoriaDto;
import com.restaurante.shared.dto.SolicitudGuardarGrupoVarianteDto;
import com.restaurante.shared.dto.SolicitudGuardarOpcionVarianteDto;
import com.restaurante.shared.dto.SolicitudGuardarPlatoDto;
import com.restaurante.shared.dto.SolicitudGuardarSalaDto;
import com.restaurante.shared.dto.SolicitudReasignarCategoriaDto;
import com.restaurante.shared.dto.UsuarioSesionDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import io.javalin.http.Context;
import io.javalin.router.JavalinDefaultRoutingApi;

import java.util.Map;
import java.util.Optional;

/** Endpoints REST del catálogo del restaurante: salas, categorías, platos, favoritos y variantes (N2). */
public final class ControladorCatalogoHttp {

    private final ServicioCatalogoBackend servicioCatalogo;

    public ControladorCatalogoHttp(ServicioCatalogoBackend servicioCatalogo) {
        this.servicioCatalogo = servicioCatalogo;
    }

    public void registrar(JavalinDefaultRoutingApi routes) {
        routes.get("/api/v1/salas", this::listarSalas, RolRuta.PEDIDOS_HIBRIDO, RolRuta.CONSULTAR_SALAS);
        routes.get("/api/v1/salas/{id}/mesas", this::listarMesasDeSala, RolRuta.PEDIDOS_HIBRIDO, RolRuta.CONSULTAR_SALAS);
        routes.post("/api/v1/salas", this::registrarSala, RolRuta.GESTIONAR_SALAS);
        routes.put("/api/v1/salas/{id}", this::modificarSala, RolRuta.GESTIONAR_SALAS);
        routes.delete("/api/v1/salas/{id}", this::eliminarSala, RolRuta.GESTIONAR_SALAS);

        routes.get("/api/v1/mesas", this::listarMesas, RolRuta.PEDIDOS_HIBRIDO, RolRuta.CONSULTAR_SALAS);

        routes.get("/api/v1/categorias", this::listarCategorias, RolRuta.PEDIDOS_HIBRIDO, RolRuta.CONSULTAR_PLATOS);
        routes.get("/api/v1/categorias/general", this::obtenerGeneral, RolRuta.CONSULTAR_PLATOS);
        routes.get("/api/v1/categorias/por-nombre", this::buscarCategoriaPorNombre, RolRuta.CONSULTAR_PLATOS);
        routes.get("/api/v1/categorias/{id}", this::buscarCategoria, RolRuta.CONSULTAR_PLATOS);
        routes.post("/api/v1/categorias", this::registrarCategoria, RolRuta.GESTIONAR_PLATOS);
        routes.put("/api/v1/categorias/{id}", this::modificarCategoria, RolRuta.GESTIONAR_PLATOS);
        routes.delete("/api/v1/categorias/{id}", this::eliminarCategoria, RolRuta.GESTIONAR_PLATOS);
        routes.patch("/api/v1/categorias/{id}/estado", this::cambiarEstadoCategoria, RolRuta.GESTIONAR_PLATOS);
        routes.post("/api/v1/categorias/{id}/desactivar-reasignar",
                this::desactivarCategoriaConReasignacion, RolRuta.GESTIONAR_PLATOS);

        routes.get("/api/v1/platos", this::listarPlatos, RolRuta.PEDIDOS_HIBRIDO, RolRuta.CONSULTAR_PLATOS);
        routes.get("/api/v1/platos/inactivos", this::listarPlatosInactivos, RolRuta.GESTIONAR_PLATOS);
        routes.get("/api/v1/platos/activo", this::buscarPlatoActivoPorNombre, RolRuta.CONSULTAR_PLATOS);
        routes.put("/api/v1/platos/categoria", this::asignarCategoriaPlato, RolRuta.GESTIONAR_PLATOS);
        routes.get("/api/v1/platos/{id}/pedidos-abiertos", this::contarPedidosAbiertos, RolRuta.GESTIONAR_PLATOS);
        routes.post("/api/v1/platos", this::registrarPlato, RolRuta.GESTIONAR_PLATOS);
        routes.put("/api/v1/platos/{id}", this::modificarPlato, RolRuta.GESTIONAR_PLATOS);
        routes.put("/api/v1/platos/{id}/recalcular",
                this::modificarPlatoYRecalcularPendientes, RolRuta.GESTIONAR_PLATOS);
        routes.delete("/api/v1/platos/{id}", this::desactivarPlato, RolRuta.GESTIONAR_PLATOS);
        routes.post("/api/v1/platos/{id}/reactivar", this::reactivarPlato, RolRuta.GESTIONAR_PLATOS);

        routes.put("/api/v1/favoritos", this::marcarFavorito, RolRuta.GESTIONAR_PLATOS);

        // N2: Variantes de plato (grupos y opciones)
        routes.get("/api/v1/platos/{id}/variantes/administrar", this::listarVariantesDePlatoParaAdministrar,
                RolRuta.GESTIONAR_PLATOS);
        routes.get("/api/v1/platos/{id}/variantes", this::listarVariantesDePlato,
                RolRuta.PEDIDOS_HIBRIDO, RolRuta.CONSULTAR_PLATOS);
        routes.post("/api/v1/grupos-variantes", this::registrarGrupoVariante, RolRuta.GESTIONAR_PLATOS);
        routes.put("/api/v1/grupos-variantes/{id}", this::modificarGrupoVariante, RolRuta.GESTIONAR_PLATOS);
        routes.delete("/api/v1/grupos-variantes/{id}", this::eliminarGrupoVariante, RolRuta.GESTIONAR_PLATOS);
        routes.post("/api/v1/opciones-variantes", this::registrarOpcionVariante, RolRuta.GESTIONAR_PLATOS);
        routes.put("/api/v1/opciones-variantes/{id}", this::modificarOpcionVariante, RolRuta.GESTIONAR_PLATOS);
        routes.delete("/api/v1/opciones-variantes/{id}", this::eliminarOpcionVariante, RolRuta.GESTIONAR_PLATOS);
    }

    private void listarSalas(Context ctx) {
        ctx.status(200).json(requerirServicio().listarSalas());
    }

    private void registrarSala(Context ctx) {
        ServicioCatalogoBackend servicio = requerirServicio();
        SolicitudGuardarSalaDto sol = leerBody(ctx, SolicitudGuardarSalaDto.class, "El cuerpo JSON de sala es obligatorio.");
        SalaDto creada = servicio.registrarSala(sol);
        ctx.status(201).json(creada);
    }

    private void modificarSala(Context ctx) {
        ServicioCatalogoBackend servicio = requerirServicio();
        int id = leerIdPath(ctx);
        SolicitudGuardarSalaDto sol = leerBody(ctx, SolicitudGuardarSalaDto.class, "El cuerpo JSON de sala es obligatorio.");
        ctx.status(200).json(servicio.modificarSala(id, sol));
    }

    private void eliminarSala(Context ctx) {
        ServicioCatalogoBackend servicio = requerirServicio();
        servicio.eliminarSala(leerIdPath(ctx));
        ctx.status(204);
    }

    private void listarMesas(Context ctx) {
        String rawSala = ctx.queryParam("idSala");
        if (rawSala == null || rawSala.isBlank()) {
            rawSala = ctx.queryParam("id_sala");
        }
        Integer idSala = (rawSala != null && !rawSala.isBlank()) ? parsearIdPositivo(rawSala, "idSala") : null;
        ctx.status(200).json(requerirServicio().listarMesas(idSala));
    }

    private void listarMesasDeSala(Context ctx) {
        ctx.status(200).json(requerirServicio().listarMesas(leerIdPath(ctx)));
    }

    private void listarCategorias(Context ctx) {
        boolean incluirInactivas = Boolean.parseBoolean(ctx.queryParam("incluirInactivas"));
        ctx.status(200).json(requerirServicio().listarCategorias(incluirInactivas));
    }

    private void obtenerGeneral(Context ctx) {
        ctx.status(200).json(requerirServicio().obtenerCategoriaGeneral());
    }

    private void buscarCategoriaPorNombre(Context ctx) {
        ServicioCatalogoBackend servicio = requerirServicio();
        String nombre = ctx.queryParam("nombre");
        ctx.status(200).json(servicio.buscarCategoriaPorNombre(nombre));
    }

    private void buscarCategoria(Context ctx) {
        ctx.status(200).json(requerirServicio().buscarCategoria(leerIdPath(ctx)));
    }

    private void registrarCategoria(Context ctx) {
        ServicioCatalogoBackend servicio = requerirServicio();
        SolicitudGuardarCategoriaDto sol = leerBody(ctx, SolicitudGuardarCategoriaDto.class,
                "El cuerpo JSON de categoría es obligatorio.");
        ctx.status(201).json(servicio.registrarCategoria(sol));
    }

    private void modificarCategoria(Context ctx) {
        ServicioCatalogoBackend servicio = requerirServicio();
        int id = leerIdPath(ctx);
        SolicitudGuardarCategoriaDto sol = leerBody(ctx, SolicitudGuardarCategoriaDto.class,
                "El cuerpo JSON de categoría es obligatorio.");
        ctx.status(200).json(servicio.modificarCategoria(id, sol));
    }

    private void eliminarCategoria(Context ctx) {
        ServicioCatalogoBackend servicio = requerirServicio();
        servicio.eliminarCategoria(leerIdPath(ctx));
        ctx.status(204);
    }

    private void cambiarEstadoCategoria(Context ctx) {
        ServicioCatalogoBackend servicio = requerirServicio();
        int id = leerIdPath(ctx);
        SolicitudCambiarEstadoCategoriaDto sol = leerBody(ctx, SolicitudCambiarEstadoCategoriaDto.class,
                "El cuerpo JSON de estado es obligatorio.");
        if (!servicio.cambiarEstadoCategoria(id, sol.activo())) {
            throw new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO, "Categoría no encontrada: #" + id);
        }
        ctx.status(200).json(Map.of("id", id, "activo", sol.activo()));
    }

    private void desactivarCategoriaConReasignacion(Context ctx) {
        ServicioCatalogoBackend servicio = requerirServicio();
        int idOrigen = leerIdPath(ctx);
        SolicitudReasignarCategoriaDto sol = leerBody(ctx, SolicitudReasignarCategoriaDto.class,
                "El cuerpo JSON de reasignación es obligatorio.");
        servicio.desactivarCategoriaConReasignacion(idOrigen, sol.idDestino());
        ctx.status(204);
    }

    private void asignarCategoriaPlato(Context ctx) {
        ServicioCatalogoBackend servicio = requerirServicio();
        SolicitudAsignarCategoriaPlatoDto sol = leerBody(ctx, SolicitudAsignarCategoriaPlatoDto.class,
                "El cuerpo JSON de asignación es obligatorio.");
        servicio.asignarCategoriaPlato(sol);
        ctx.status(204);
    }

    private void listarPlatos(Context ctx) {
        ServicioCatalogoBackend servicio = requerirServicio();
        String nombre = ctx.queryParam("nombre");
        String fecha = ctx.queryParam("fecha");
        boolean soloVenta = Boolean.parseBoolean(ctx.queryParam("soloVenta"));
        ctx.status(200).json(servicio.listarPlatos(nombre, fecha, soloVenta));
    }

    private void listarPlatosInactivos(Context ctx) {
        ctx.status(200).json(requerirServicio().listarPlatosInactivos());
    }

    private void buscarPlatoActivoPorNombre(Context ctx) {
        ServicioCatalogoBackend servicio = requerirServicio();
        String nombre = ctx.queryParam("nombre");
        Optional<PlatoDto> encontrado = servicio.buscarPlatoActivoPorNombre(nombre);
        if (encontrado.isEmpty()) {
            throw new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO,
                    "Plato activo no encontrado: " + acotarTexto(nombre, 60));
        }
        ctx.status(200).json(encontrado.get());
    }

    private void contarPedidosAbiertos(Context ctx) {
        ctx.status(200).json(requerirServicio().contarPedidosAbiertosConPlato(leerIdPath(ctx)));
    }

    private void registrarPlato(Context ctx) {
        ServicioCatalogoBackend servicio = requerirServicio();
        SolicitudGuardarPlatoDto sol = leerBody(ctx, SolicitudGuardarPlatoDto.class,
                "El cuerpo JSON del plato es obligatorio.");
        ctx.status(201).json(servicio.registrarPlato(sol));
    }

    private void modificarPlato(Context ctx) {
        ServicioCatalogoBackend servicio = requerirServicio();
        int id = leerIdPath(ctx);
        SolicitudGuardarPlatoDto sol = leerBody(ctx, SolicitudGuardarPlatoDto.class,
                "El cuerpo JSON del plato es obligatorio.");
        ctx.status(200).json(servicio.modificarPlato(id, sol));
    }

    private void modificarPlatoYRecalcularPendientes(Context ctx) {
        ServicioCatalogoBackend servicio = requerirServicio();
        int id = leerIdPath(ctx);
        SolicitudGuardarPlatoDto sol = leerBody(ctx, SolicitudGuardarPlatoDto.class,
                "El cuerpo JSON del plato es obligatorio.");
        UsuarioSesionDto sesion = ManejadorAccesoHttp.sesionActual(ctx);
        String actor = sesion != null ? sesion.nombre() : "Sistema";
        ctx.status(200).json(servicio.modificarPlatoYRecalcularPendientes(id, sol, actor));
    }

    private void desactivarPlato(Context ctx) {
        requerirServicio().desactivarPlato(leerIdPath(ctx));
        ctx.status(204);
    }

    private void reactivarPlato(Context ctx) {
        requerirServicio().reactivarPlato(leerIdPath(ctx));
        ctx.status(204);
    }

    private void marcarFavorito(Context ctx) {
        ServicioCatalogoBackend servicio = requerirServicio();
        SolicitudFavoritoDto sol = leerBody(ctx, SolicitudFavoritoDto.class,
                "El cuerpo JSON de favorito es obligatorio.");
        servicio.marcarFavorito(sol);
        ctx.status(204);
    }

    // N2: Variantes de plato
    private void listarVariantesDePlato(Context ctx) {
        int idPlato = leerIdPath(ctx);
        ctx.status(200).json(requerirServicio().listarGruposVariantesDePlato(idPlato, true));
    }

    private void listarVariantesDePlatoParaAdministrar(Context ctx) {
        int idPlato = leerIdPath(ctx);
        ctx.status(200).json(requerirServicio().listarGruposVariantesDePlato(idPlato, false));
    }

    private void registrarGrupoVariante(Context ctx) {
        ServicioCatalogoBackend servicio = requerirServicio();
        SolicitudGuardarGrupoVarianteDto sol = leerBody(ctx, SolicitudGuardarGrupoVarianteDto.class,
                "El cuerpo JSON de grupo de variantes es obligatorio.");
        GrupoVarianteDto creado = servicio.guardarGrupoVariante(sol);
        ctx.status(201).json(creado);
    }

    private void modificarGrupoVariante(Context ctx) {
        ServicioCatalogoBackend servicio = requerirServicio();
        int id = leerIdPath(ctx);
        SolicitudGuardarGrupoVarianteDto sol = leerBody(ctx, SolicitudGuardarGrupoVarianteDto.class,
                "El cuerpo JSON de grupo de variantes es obligatorio.");
        GrupoVarianteDto actualizado = servicio.guardarGrupoVariante(new SolicitudGuardarGrupoVarianteDto(
                id, sol.idPlato(), sol.nombre(), sol.seleccion(), sol.orden(), sol.activo()));
        ctx.status(200).json(actualizado);
    }

    private void eliminarGrupoVariante(Context ctx) {
        requerirServicio().eliminarGrupoVariante(leerIdPath(ctx));
        ctx.status(204);
    }

    private void registrarOpcionVariante(Context ctx) {
        ServicioCatalogoBackend servicio = requerirServicio();
        SolicitudGuardarOpcionVarianteDto sol = leerBody(ctx, SolicitudGuardarOpcionVarianteDto.class,
                "El cuerpo JSON de opción de variante es obligatorio.");
        OpcionVarianteDto creado = servicio.guardarOpcionVariante(sol);
        ctx.status(201).json(creado);
    }

    private void modificarOpcionVariante(Context ctx) {
        ServicioCatalogoBackend servicio = requerirServicio();
        int id = leerIdPath(ctx);
        SolicitudGuardarOpcionVarianteDto sol = leerBody(ctx, SolicitudGuardarOpcionVarianteDto.class,
                "El cuerpo JSON de opción de variante es obligatorio.");
        OpcionVarianteDto actualizado = servicio.guardarOpcionVariante(new SolicitudGuardarOpcionVarianteDto(
                id, sol.idGrupo(), sol.nombre(), sol.orden(), sol.activo()));
        ctx.status(200).json(actualizado);
    }

    private void eliminarOpcionVariante(Context ctx) {
        requerirServicio().eliminarOpcionVariante(leerIdPath(ctx));
        ctx.status(204);
    }

    private ServicioCatalogoBackend requerirServicio() {
        if (servicioCatalogo == null) {
            throw new ExcepcionApi(CodigoErrorApi.SERVICIO_NO_DISPONIBLE,
                    "Servicio de catálogo no disponible: base de datos sin configurar");
        }
        return servicioCatalogo;
    }

    private static int leerIdPath(Context ctx) {
        return parsearIdPositivo(ctx.pathParam("id"), "la ruta");
    }

    private static int parsearIdPositivo(String raw, String campo) {
        try {
            int id = Integer.parseInt(raw != null ? raw.trim() : "");
            if (id <= 0) {
                throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El identificador en " + campo + " debe ser positivo.");
            }
            return id;
        } catch (NumberFormatException ex) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                    "Identificador numérico inválido en " + campo + ": " + acotarTexto(raw, 40));
        }
    }

    private static String acotarTexto(String valor, int max) {
        if (valor == null) {
            return "";
        }
        String limpio = valor.trim();
        return limpio.length() <= max ? limpio : limpio.substring(0, max) + "...";
    }

    private static <T> T leerBody(Context ctx, Class<T> tipo, String mensajeVacio) {
        String body = ctx.body();
        if (body.isBlank() || "null".equals(body.trim())) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, mensajeVacio);
        }
        return ctx.bodyAsClass(tipo);
    }
}
