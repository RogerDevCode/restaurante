package com.restaurante.backend.http;

import com.restaurante.backend.auth.ServicioAutenticacion;
import com.restaurante.backend.auth.ServicioAutorizacionSupervisor;
import com.restaurante.backend.auth.ServicioSesionMesoneroBackend;
import com.restaurante.shared.dto.UsuarioSesionDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import com.restaurante.shared.seguridad.AccionesSupervisables;
import com.restaurante.shared.seguridad.CatalogoRolesPermisos;
import io.javalin.http.Context;
import io.javalin.router.JavalinDefaultRoutingApi;
import io.javalin.security.RouteRole;

import java.util.Set;

/** Middleware {@code beforeMatched} encargado de validar Bearer, vigencia de sesión y permisos de ruta. */
public final class ManejadorAccesoHttp {

    static final String ATTR_SESION_USUARIO = "restaurante.sesionUsuario";
    static final String ATTR_TOKEN_SESION = "restaurante.tokenSesion";
    static final String ATTR_SESION_MESONERO = "restaurante.sesionMesonero";
    static final String ATTR_TOKEN_SUPERVISOR = "restaurante.tokenSupervisor";

    private final ServicioAutenticacion servicioAutenticacion;
    private final ServicioSesionMesoneroBackend servicioSesionMesonero;
    private final ServicioAutorizacionSupervisor servicioSupervisor;

    public ManejadorAccesoHttp(ServicioAutenticacion servicioAutenticacion) {
        this(servicioAutenticacion, null, null);
    }

    public ManejadorAccesoHttp(ServicioAutenticacion servicioAutenticacion,
            ServicioSesionMesoneroBackend servicioSesionMesonero) {
        this(servicioAutenticacion, servicioSesionMesonero, null);
    }

    public ManejadorAccesoHttp(ServicioAutenticacion servicioAutenticacion,
            ServicioSesionMesoneroBackend servicioSesionMesonero,
            ServicioAutorizacionSupervisor servicioSupervisor) {
        this.servicioAutenticacion = servicioAutenticacion;
        this.servicioSesionMesonero = servicioSesionMesonero;
        this.servicioSupervisor = servicioSupervisor;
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

    static ServicioSesionMesoneroBackend.SesionMesonero mesoneroActual(Context ctx) {
        return ctx.attribute(ATTR_SESION_MESONERO);
    }

    static String tokenSupervisorActual(Context ctx) {
        return ctx.attribute(ATTR_TOKEN_SUPERVISOR);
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
        boolean admiteMesonero = roles.contains(RolRuta.PEDIDOS_HIBRIDO);
        if (servicioAutenticacion == null && (!admiteMesonero || servicioSesionMesonero == null)) {
            throw new ExcepcionApi(CodigoErrorApi.SERVICIO_NO_DISPONIBLE,
                    "Servicio de autenticación no disponible: base de datos sin configurar");
        }
        String token = extraerTokenBearer(ctx);
        ctx.attribute(ATTR_TOKEN_SESION, token);
        if (roles.contains(RolRuta.SOLO_BEARER) && roles.size() == 1) {
            return;
        }

        UsuarioSesionDto sesion;
        try {
            if (servicioAutenticacion == null) throw new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO,
                    "No es una sesión de usuario.");
            sesion = servicioAutenticacion.consultarSesionActual(token);
        } catch (ExcepcionApi ex) {
            if (admiteMesonero && ex.getCodigo() == CodigoErrorApi.NO_AUTORIZADO && servicioSesionMesonero != null) {
                var mesonero = servicioSesionMesonero.validar(token);
                if (mesonero.isPresent()) {
                    String hdrSup = ctx.header(AccionesSupervisables.HEADER_SUPERVISOR_TOKEN);
                    if (hdrSup != null && !hdrSup.isBlank()) {
                        throw new ExcepcionApi(CodigoErrorApi.PROHIBIDO,
                                "La autorización de supervisor no está permitida desde sesiones PIN de mesonero.");
                    }
                    ctx.attribute(ATTR_SESION_MESONERO, mesonero.get());
                    return;
                }
            }
            throw ex;
        }
        ctx.attribute(ATTR_SESION_USUARIO, sesion);

        // Extraer siempre X-Supervisor-Token si viene presente (incluso en rutas cuyo permiso base
        // ya está satisfecho, como /cobrar para CORTESIA o PUT /comanda para RETIRAR_ITEMS_ENVIADOS).
        String tokenSupervisor = ctx.header(AccionesSupervisables.HEADER_SUPERVISOR_TOKEN);
        if (tokenSupervisor != null && !tokenSupervisor.isBlank()) {
            ctx.attribute(ATTR_TOKEN_SUPERVISOR, tokenSupervisor.trim());
        }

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
            if (servicioSupervisor != null && tokenSupervisor != null && !tokenSupervisor.isBlank()) {
                int recursoId = extraerRecursoIdOpcional(ctx);
                if (recursoId > 0) {
                    for (RouteRole role : roles) {
                        if (role instanceof RolRuta rolRuta
                                && AccionesSupervisables.esSupervisable(rolRuta.permisoRequerido())) {
                            servicioSupervisor.verificarSinConsumir(
                                    tokenSupervisor.trim(), sesion.id(), rolRuta.permisoRequerido(), recursoId);
                            return;
                        }
                    }
                }
            }
            throw new ExcepcionApi(CodigoErrorApi.PROHIBIDO,
                    "No tienes permiso para realizar esta acción");
        }
    }

    private static int extraerRecursoIdOpcional(Context ctx) {
        String raw = ctx.pathParamMap().get("id");
        if (raw == null || raw.isBlank()) {
            return -1;
        }
        try {
            int val = Integer.parseInt(raw.trim());
            return val > 0 ? val : -1;
        } catch (NumberFormatException ex) {
            return -1;
        }
    }

    private static String extraerTokenBearer(Context ctx) {
        String header = ctx.header("Authorization");
        if (header == null || header.length() < 8 || !header.regionMatches(true, 0, "Bearer ", 0, 7)) {
            String tokenQuery = tokenPorConsultaEventos(ctx);
            if (tokenQuery != null) {
                return tokenQuery;
            }
            throw new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO, "Cabecera Authorization Bearer requerida");
        }
        String token = header.substring(7).trim();
        if (token.isEmpty()) {
            throw new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO, "Token Bearer vacío");
        }
        return token;
    }

    /** EventSource no puede fijar cabeceras: solo en /api/v1/eventos se admite ?token=. */
    private static String tokenPorConsultaEventos(Context ctx) {
        if (!"/api/v1/eventos".equals(ctx.path())) {
            return null;
        }
        String token = ctx.queryParam("token");
        return (token == null || token.isBlank()) ? null : token.trim();
    }
}
