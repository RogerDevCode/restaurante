package com.restaurante.backend.http;

import com.restaurante.backend.auth.ServicioAutenticacion;
import com.restaurante.shared.dto.UsuarioSesionDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import com.restaurante.shared.seguridad.CatalogoRolesPermisos;
import io.javalin.http.Context;
import io.javalin.router.JavalinDefaultRoutingApi;
import io.javalin.security.RouteRole;

import java.util.Set;

/** Middleware {@code beforeMatched} encargado de validar Bearer, vigencia de sesión y permisos de ruta. */
public final class ManejadorAccesoHttp {

    static final String ATTR_SESION_USUARIO = "restaurante.sesionUsuario";
    static final String ATTR_TOKEN_SESION = "restaurante.tokenSesion";

    private final ServicioAutenticacion servicioAutenticacion;

    public ManejadorAccesoHttp(ServicioAutenticacion servicioAutenticacion) {
        this.servicioAutenticacion = servicioAutenticacion;
    }

    public void registrar(JavalinDefaultRoutingApi routes) {
        routes.beforeMatched(this::verificarAcceso);
    }

    static UsuarioSesionDto sesionActual(Context ctx) {
        return ctx.attribute(ATTR_SESION_USUARIO);
    }

    static String tokenActual(Context ctx) {
        return ctx.attribute(ATTR_TOKEN_SESION);
    }

    private void verificarAcceso(Context ctx) {
        Set<RouteRole> roles = ctx.routeRoles();
        if (roles.isEmpty()) {
            throw new IllegalStateException("Ruta sin RolRuta configurado: " + ctx.path());
        }
        if (roles.contains(RolRuta.PUBLICO)) {
            if (roles.size() > 1) {
                throw new IllegalStateException("RolRuta.PUBLICO no puede combinarse con otros roles en " + ctx.path());
            }
            return;
        }
        if (servicioAutenticacion == null) {
            throw new ExcepcionApi(CodigoErrorApi.SERVICIO_NO_DISPONIBLE,
                    "Servicio de autenticación no disponible: base de datos sin configurar");
        }
        String token = extraerTokenBearer(ctx);
        ctx.attribute(ATTR_TOKEN_SESION, token);
        if (roles.contains(RolRuta.SOLO_BEARER) && roles.size() == 1) {
            return;
        }

        UsuarioSesionDto sesion = servicioAutenticacion.consultarSesionActual(token);
        ctx.attribute(ATTR_SESION_USUARIO, sesion);

        boolean requierePermiso = false;
        boolean tieneAlguno = false;
        boolean esAdmin = CatalogoRolesPermisos.ROL_ADMINISTRADOR.equals(sesion.rol());
        for (RouteRole role : roles) {
            if (role instanceof RolRuta rolRuta && rolRuta.permisoRequerido() != null) {
                requierePermiso = true;
                if (esAdmin || sesion.permisos().contains(rolRuta.permisoRequerido())) {
                    tieneAlguno = true;
                    break;
                }
            }
        }
        if (requierePermiso && !tieneAlguno) {
            throw new ExcepcionApi(CodigoErrorApi.PROHIBIDO,
                    "No tienes permiso para realizar esta acción");
        }
    }

    private static String extraerTokenBearer(Context ctx) {
        String header = ctx.header("Authorization");
        if (header == null || header.length() < 8 || !header.regionMatches(true, 0, "Bearer ", 0, 7)) {
            throw new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO, "Cabecera Authorization Bearer requerida");
        }
        String token = header.substring(7).trim();
        if (token.isEmpty()) {
            throw new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO, "Token Bearer vacío");
        }
        return token;
    }
}
