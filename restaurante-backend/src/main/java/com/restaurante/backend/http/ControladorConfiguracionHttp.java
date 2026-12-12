package com.restaurante.backend.http;

import com.restaurante.backend.configuracion.ServicioConfiguracionBackend;
import com.restaurante.shared.dto.SolicitudActualizarConfiguracionDto;
import com.restaurante.shared.dto.SolicitudActualizarEmpresaDto;
import com.restaurante.shared.dto.SolicitudActualizarTasaDto;
import com.restaurante.shared.dto.UsuarioSesionDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import io.javalin.http.Context;
import io.javalin.router.JavalinDefaultRoutingApi;

/** Endpoints REST para datos de empresa, parámetros operativos y actualización de tasa oficial. */
public final class ControladorConfiguracionHttp {

    private final ServicioConfiguracionBackend servicioConfiguracion;

    public ControladorConfiguracionHttp(ServicioConfiguracionBackend servicioConfiguracion) {
        this.servicioConfiguracion = servicioConfiguracion;
    }

    public void registrar(JavalinDefaultRoutingApi routes) {
        routes.get("/api/v1/empresa", this::consultarEmpresa, RolRuta.AUTENTICADO);
        routes.put("/api/v1/empresa", this::actualizarEmpresa, RolRuta.EDITAR_CONFIGURACION);

        routes.get("/api/v1/configuracion", this::consultarConfiguracion, RolRuta.AUTENTICADO);
        routes.put("/api/v1/configuracion", this::actualizarConfiguracion, RolRuta.EDITAR_CONFIGURACION);
        routes.get("/api/v1/configuracion/indicaciones-cocina", this::consultarIndicacionesCocina,
                RolRuta.PEDIDOS_HIBRIDO);

        routes.get("/api/v1/tasa-cambio", this::consultarTasa, RolRuta.AUTENTICADO);
        routes.put("/api/v1/tasa-cambio", this::actualizarTasa, RolRuta.EDITAR_CONFIGURACION);
    }

    private void consultarEmpresa(Context ctx) {
        ctx.status(200).json(requerirServicio().consultarEmpresa());
    }

    private void actualizarEmpresa(Context ctx) {
        ServicioConfiguracionBackend servicio = requerirServicio();
        SolicitudActualizarEmpresaDto sol = leerBody(ctx, SolicitudActualizarEmpresaDto.class,
                "El cuerpo JSON de datos de empresa es obligatorio");
        ctx.status(200).json(servicio.actualizarEmpresa(sol));
    }

    private void consultarConfiguracion(Context ctx) {
        ctx.status(200).json(requerirServicio().consultarConfiguracionOperativa());
    }

    private void consultarIndicacionesCocina(Context ctx) {
        ctx.status(200).json(requerirServicio().obtenerIndicacionesCocina());
    }

    private void actualizarConfiguracion(Context ctx) {
        ServicioConfiguracionBackend servicio = requerirServicio();
        SolicitudActualizarConfiguracionDto sol = leerBody(ctx, SolicitudActualizarConfiguracionDto.class,
                "El cuerpo JSON de configuración operativa es obligatorio");
        ctx.status(200).json(servicio.actualizarConfiguracionOperativa(sol));
    }

    private void consultarTasa(Context ctx) {
        ctx.status(200).json(requerirServicio().consultarEstadoTasaCambio());
    }

    private void actualizarTasa(Context ctx) {
        ServicioConfiguracionBackend servicio = requerirServicio();
        SolicitudActualizarTasaDto sol = leerBody(ctx, SolicitudActualizarTasaDto.class,
                "El cuerpo JSON de actualización de tasa es obligatorio");
        UsuarioSesionDto sesion = ManejadorAccesoHttp.sesionActual(ctx);
        String actor = sesion != null ? sesion.nombre() : "Sistema";
        ctx.status(200).json(servicio.actualizarTasa(sol, actor));
    }

    private ServicioConfiguracionBackend requerirServicio() {
        if (servicioConfiguracion == null) {
            throw new ExcepcionApi(CodigoErrorApi.SERVICIO_NO_DISPONIBLE,
                    "Servicio de configuración no disponible: base de datos sin configurar");
        }
        return servicioConfiguracion;
    }

    private static <T> T leerBody(Context ctx, Class<T> tipo, String mensajeVacio) {
        String body = ctx.body();
        if (body.isBlank() || "null".equals(body.trim())) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, mensajeVacio);
        }
        return ctx.bodyAsClass(tipo);
    }
}
