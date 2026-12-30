package com.restaurante.backend.http;

import com.restaurante.backend.auth.ServicioAutenticacion;
import com.restaurante.backend.auth.ServicioAutorizacionSupervisor;
import com.restaurante.backend.auth.ServicioSesionMesoneroBackend;
import com.restaurante.shared.dto.RespuestaAutorizacionSupervisorDto;
import com.restaurante.shared.dto.RespuestaLoginDto;
import com.restaurante.shared.dto.SolicitudAutorizacionSupervisorDto;
import com.restaurante.shared.dto.SolicitudLoginDto;
import com.restaurante.shared.dto.UsuarioSesionDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import io.javalin.http.Context;
import io.javalin.router.JavalinDefaultRoutingApi;

import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/** Endpoints REST de autenticación y sesión multi-caja con rate limit por IP. */
public final class ControladorAuthHttp {

    static final int MAX_INTENTOS_POR_MINUTO_DEFAULT = 30;
    private static final long VENTANA_RATE_LIMIT_MS = 60_000L;
    private static final int MAX_IPS_SEGUIDAS = 2048;

    private final ServicioAutenticacion servicioAutenticacion;
    private final ServicioSesionMesoneroBackend servicioSesionMesonero;
    private final ServicioAutorizacionSupervisor servicioAutorizacionSupervisor;
    private final int maxIntentosPorMinuto;
    private final Clock clock;
    private final ConcurrentHashMap<String, VentanaIp> intentosPorIp = new ConcurrentHashMap<>();

    public ControladorAuthHttp(ServicioAutenticacion servicioAutenticacion, Clock clock) {
        this(servicioAutenticacion, null, null, MAX_INTENTOS_POR_MINUTO_DEFAULT, clock);
    }

    ControladorAuthHttp(ServicioAutenticacion servicioAutenticacion, int maxIntentosPorMinuto, Clock clock) {
        this(servicioAutenticacion, null, null, maxIntentosPorMinuto, clock);
    }

    ControladorAuthHttp(ServicioAutenticacion servicioAutenticacion,
            ServicioSesionMesoneroBackend servicioSesionMesonero,
            int maxIntentosPorMinuto, Clock clock) {
        this(servicioAutenticacion, servicioSesionMesonero, null, maxIntentosPorMinuto, clock);
    }

    ControladorAuthHttp(ServicioAutenticacion servicioAutenticacion,
            ServicioSesionMesoneroBackend servicioSesionMesonero,
            ServicioAutorizacionSupervisor servicioAutorizacionSupervisor,
            int maxIntentosPorMinuto, Clock clock) {
        this.servicioAutenticacion = servicioAutenticacion;
        this.servicioSesionMesonero = servicioSesionMesonero;
        this.servicioAutorizacionSupervisor = servicioAutorizacionSupervisor;
        if (maxIntentosPorMinuto <= 0) {
            throw new IllegalArgumentException("maxIntentosPorMinuto debe ser positivo");
        }
        this.maxIntentosPorMinuto = maxIntentosPorMinuto;
        this.clock = Objects.requireNonNull(clock, "clock es obligatorio");
    }

    public void registrar(JavalinDefaultRoutingApi routes) {
        routes.post("/api/v1/auth/login", this::login, RolRuta.PUBLICO);
        routes.post("/api/v1/auth/mesonero-pin", this::loginMesoneroPin, RolRuta.PUBLICO);
        routes.post("/api/v1/auth/mesonero-logout", this::logoutMesonero, RolRuta.PEDIDOS_HIBRIDO);
        routes.get("/api/v1/auth/me", this::me, RolRuta.AUTENTICADO);
        routes.post("/api/v1/auth/logout", this::logout, RolRuta.SOLO_BEARER);
        routes.post("/api/v1/auth/autorizar-supervisor", this::autorizarSupervisor, RolRuta.AUTENTICADO);
    }

    private record SolicitudPinMesonero(String codigo) { }

    private void loginMesoneroPin(Context ctx) {
        if (servicioSesionMesonero == null) {
            throw new ExcepcionApi(CodigoErrorApi.SERVICIO_NO_DISPONIBLE,
                    "Servicio de sesión PWA de mesoneros no disponible");
        }
        verificarRateLimitIp(ctx.ip());
        String body = ctx.body();
        if (body.isBlank() || "null".equals(body.trim())) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El código de mesonero es obligatorio");
        }
        SolicitudPinMesonero sol = ctx.bodyAsClass(SolicitudPinMesonero.class);
        ServicioSesionMesoneroBackend.TokenMesoneroEmitido emitido =
                servicioSesionMesonero.autenticarPorCodigo(sol != null ? sol.codigo() : null);
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("ok", true);
        resp.put("id_mesonero", emitido.idMesonero());
        resp.put("nombre", emitido.nombre());
        resp.put("token", emitido.token());
        resp.put("rol", "MESONERO");
        ctx.status(200).json(resp);
    }

    private void login(Context ctx) {
        ServicioAutenticacion servicio = requerirServicio();
        verificarRateLimitIp(ctx.ip());
        String body = ctx.body();
        if (body.isBlank() || "null".equals(body.trim())) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El cuerpo JSON de inicio de sesión es obligatorio");
        }
        SolicitudLoginDto solicitud = ctx.bodyAsClass(SolicitudLoginDto.class);
        RespuestaLoginDto respuesta = servicio.iniciarSesion(solicitud);
        ctx.status(200).json(respuesta);
    }

    private void me(Context ctx) {
        requerirServicio();
        UsuarioSesionDto sesion = ManejadorAccesoHttp.sesionActual(ctx);
        ctx.status(200).json(sesion);
    }

    private void autorizarSupervisor(Context ctx) {
        requerirServicio();
        if (servicioAutorizacionSupervisor == null) {
            throw new ExcepcionApi(CodigoErrorApi.SERVICIO_NO_DISPONIBLE,
                    "Servicio de autorización de supervisor no disponible");
        }
        verificarRateLimitIp(ctx.ip());
        UsuarioSesionDto operador = ManejadorAccesoHttp.sesionActual(ctx);
        if (operador == null) {
            throw new ExcepcionApi(CodigoErrorApi.PROHIBIDO,
                    "La autorización de supervisor solo aplica a sesiones de usuario de caja.");
        }
        String body = ctx.body();
        if (body.isBlank() || "null".equals(body.trim())) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El cuerpo JSON de autorización es obligatorio.");
        }
        SolicitudAutorizacionSupervisorDto solicitud = ctx.bodyAsClass(SolicitudAutorizacionSupervisorDto.class);
        RespuestaAutorizacionSupervisorDto respuesta = servicioAutorizacionSupervisor.autorizar(operador, solicitud);
        ctx.status(200).json(respuesta);
    }

    private void logout(Context ctx) {
        ServicioAutenticacion servicio = requerirServicio();
        String token = ManejadorAccesoHttp.tokenActual(ctx);
        servicio.cerrarSesion(token);
        ctx.status(204);
    }

    private void logoutMesonero(Context ctx) {
        if (servicioSesionMesonero != null) {
            String token = ManejadorAccesoHttp.tokenActual(ctx);
            servicioSesionMesonero.cerrarSesionMesonero(token);
        }
        ctx.status(204);
    }

    private ServicioAutenticacion requerirServicio() {
        if (servicioAutenticacion == null) {
            throw new ExcepcionApi(CodigoErrorApi.SERVICIO_NO_DISPONIBLE,
                    "Servicio de autenticación no disponible: base de datos sin configurar");
        }
        return servicioAutenticacion;
    }

    private void verificarRateLimitIp(String ipCruda) {
        String ip = (ipCruda == null || ipCruda.isBlank()) ? "desconocida" : ipCruda;
        long ahora = clock.millis();
        if (intentosPorIp.size() >= MAX_IPS_SEGUIDAS && !intentosPorIp.containsKey(ip)) {
            intentosPorIp.entrySet().removeIf(e -> ahora - e.getValue().inicioVentanaMs >= VENTANA_RATE_LIMIT_MS);
            if (intentosPorIp.size() >= MAX_IPS_SEGUIDAS) {
                throw new ExcepcionApi(CodigoErrorApi.LIMITE_EXCEDIDO,
                        "Demasiados intentos de inicio de sesión concurrentes; reintenta en un momento");
            }
        }
        VentanaIp actual = intentosPorIp.compute(ip, (k, previa) -> {
            if (previa == null || ahora - previa.inicioVentanaMs >= VENTANA_RATE_LIMIT_MS) {
                return new VentanaIp(ahora, new AtomicInteger(1));
            }
            previa.conteo.incrementAndGet();
            return previa;
        });
        if (actual.conteo.get() > maxIntentosPorMinuto) {
            throw new ExcepcionApi(CodigoErrorApi.LIMITE_EXCEDIDO,
                    "Demasiados intentos de inicio de sesión desde esta terminal; espera un momento");
        }
    }

    private record VentanaIp(long inicioVentanaMs, AtomicInteger conteo) { }
}
