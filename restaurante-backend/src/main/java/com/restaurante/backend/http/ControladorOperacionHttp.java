package com.restaurante.backend.http;

import com.restaurante.backend.auth.ServicioAutenticacion;
import com.restaurante.backend.auth.ServicioSesionMesoneroBackend;
import com.restaurante.backend.operacion.ServicioOperacionBackend;
import com.restaurante.shared.dto.MatrizPermisosRolDto;
import com.restaurante.shared.dto.PreferenciaTablaDto;
import com.restaurante.shared.dto.SolicitudCambiarContrasenaDto;
import com.restaurante.shared.dto.SolicitudCrearUsuarioDto;
import com.restaurante.shared.dto.SolicitudDespachoCocinaDto;
import com.restaurante.shared.dto.SolicitudEstadoUsuarioDto;
import com.restaurante.shared.dto.SolicitudMesoneroDto;
import com.restaurante.shared.dto.SolicitudMovimientoInventarioDto;
import com.restaurante.shared.dto.UsuarioSesionDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import io.javalin.config.RoutesConfig;
import io.javalin.http.Context;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.Map;

/** Controlador HTTP para clientes, usuarios/roles, dashboard, libro de ventas SENIAT, auditoría y KDS. */
public final class ControladorOperacionHttp {

    private final ServicioOperacionBackend servicio;
    private final ServicioAutenticacion servicioAutenticacion;
    private final ServicioSesionMesoneroBackend servicioSesionMesonero;

    public ControladorOperacionHttp(ServicioOperacionBackend servicio) {
        this(servicio, null, null);
    }

    public ControladorOperacionHttp(ServicioOperacionBackend servicio, ServicioAutenticacion servicioAutenticacion) {
        this(servicio, servicioAutenticacion, null);
    }

    public ControladorOperacionHttp(
            ServicioOperacionBackend servicio,
            ServicioAutenticacion servicioAutenticacion,
            ServicioSesionMesoneroBackend servicioSesionMesonero
    ) {
        this.servicio = servicio;
        this.servicioAutenticacion = servicioAutenticacion;
        this.servicioSesionMesonero = servicioSesionMesonero;
    }

    public void registrar(RoutesConfig routes) {
        if (servicio == null) {
            return;
        }
        // Clientes
        routes.get("/api/v1/clientes", this::buscarClientes, RolRuta.CONSULTAR_HISTORIAL);
        routes.get("/api/v1/clientes/facturas-recientes", this::listarFacturasRecientes, RolRuta.CONSULTAR_HISTORIAL);
        routes.get("/api/v1/clientes/{criterio}/facturas", this::listarFacturasCliente, RolRuta.CONSULTAR_HISTORIAL);

        // Usuarios y Roles
        routes.get("/api/v1/usuarios", this::listarUsuarios, RolRuta.GESTIONAR_USUARIOS);
        routes.post("/api/v1/usuarios", this::crearUsuario, RolRuta.GESTIONAR_USUARIOS);
        routes.put("/api/v1/usuarios/{id}/contrasena", this::cambiarContrasena, RolRuta.GESTIONAR_USUARIOS);
        routes.put("/api/v1/usuarios/{id}/estado", this::cambiarEstadoUsuario, RolRuta.GESTIONAR_USUARIOS);
        routes.delete("/api/v1/usuarios/{id}", this::eliminarUsuario, RolRuta.GESTIONAR_USUARIOS);
        routes.get("/api/v1/roles/{rol}/permisos", this::obtenerPermisosRol, RolRuta.GESTIONAR_ROLES_ACCESOS);
        routes.put("/api/v1/roles/{rol}/permisos", this::guardarPermisosRol, RolRuta.GESTIONAR_ROLES_ACCESOS);

        // Dashboard y Resumen de Ventas
        routes.get("/api/v1/dashboard/estadisticas", this::obtenerDashboard, RolRuta.CONSULTAR_HISTORIAL);
        routes.get("/api/v1/dashboard/resumen-ventas", this::obtenerResumenVentas, RolRuta.CONSULTAR_HISTORIAL);
        routes.get("/api/v1/dashboard/ventas-productos", this::listarVentasPorProducto, RolRuta.CONSULTAR_HISTORIAL);
        routes.get("/api/v1/dashboard/estadisticas-mesoneros", this::listarEstadisticasMesoneros, RolRuta.CONSULTAR_HISTORIAL);

        // Libro de Ventas SENIAT
        routes.get("/api/v1/reportes/libro-ventas", this::consultarLibroVentas, RolRuta.CONSULTAR_HISTORIAL);

        // Reporte de Anulados y Auditoría
        routes.get("/api/v1/reportes/anulados", this::consultarTicketsAnulados, RolRuta.CONSULTAR_HISTORIAL);
        routes.get("/api/v1/reportes/anulados/usuarios", this::listarUsuariosAnulados, RolRuta.CONSULTAR_HISTORIAL);
        routes.get("/api/v1/auditoria/pedidos", this::listarAuditoriaPedidos, RolRuta.CONSULTAR_HISTORIAL);
        routes.post("/api/v1/auditoria/pedidos", this::registrarAuditoriaPedido, RolRuta.CONSULTAR_HISTORIAL);

        // Mesoneros, Telemetría y Cocina KDS (unificación de ServidorRestTablets)
        routes.get("/api/v1/mesoneros", this::listarMesoneros, RolRuta.PEDIDOS_HIBRIDO);
        routes.get("/api/v1/mesoneros/todos", this::listarMesonerosTodos, RolRuta.EDITAR_CONFIGURACION);
        routes.post("/api/v1/mesoneros", this::registrarMesonero, RolRuta.EDITAR_CONFIGURACION);
        routes.put("/api/v1/mesoneros/{id}", this::modificarMesonero, RolRuta.EDITAR_CONFIGURACION);
        routes.put("/api/v1/mesoneros/{id}/estado", this::cambiarEstadoMesonero, RolRuta.EDITAR_CONFIGURACION);
        routes.delete("/api/v1/mesoneros/{id}", this::eliminarMesonero, RolRuta.EDITAR_CONFIGURACION);
        routes.get("/api/v1/telemetria/resumen", this::obtenerTelemetriaResumen, RolRuta.CONSULTAR_HISTORIAL);
        routes.get("/api/v1/cocina/comandas", this::obtenerComandasCocina, RolRuta.PEDIDOS_HIBRIDO);
        routes.post("/api/v1/cocina/despachar", this::despacharCocina, RolRuta.PEDIDOS_HIBRIDO);
        routes.post("/api/v1/operacion/respaldo", this::crearRespaldo, RolRuta.EDITAR_CONFIGURACION);

        // Preferencias de tablas por usuario autenticado
        routes.get("/api/v1/preferencias-tabla/{clave}", this::obtenerPreferenciaTabla, RolRuta.AUTENTICADO);
        routes.put("/api/v1/preferencias-tabla/{clave}", this::guardarPreferenciaTabla, RolRuta.AUTENTICADO);

        // Inventario básico de productos
        routes.get("/api/v1/inventario", this::listarInventario, RolRuta.CONSULTAR_PLATOS);
        routes.get("/api/v1/inventario/movimientos", this::listarMovimientosInventario, RolRuta.CONSULTAR_PLATOS);
        routes.post("/api/v1/inventario/movimientos", this::registrarMovimientoInventario, RolRuta.GESTIONAR_PLATOS);
    }

    private void buscarClientes(Context ctx) {
        ctx.json(servicio.buscarClientes(ctx.queryParam("q")));
    }

    private void listarFacturasRecientes(Context ctx) {
        ctx.json(servicio.listarFacturasRecientesDelDia());
    }

    private void listarFacturasCliente(Context ctx) {
        ctx.json(servicio.listarFacturasCliente(ctx.pathParam("criterio")));
    }

    private void listarUsuarios(Context ctx) {
        ctx.json(servicio.listarUsuarios());
    }

    private void crearUsuario(Context ctx) {
        SolicitudCrearUsuarioDto sol = ctx.bodyAsClass(SolicitudCrearUsuarioDto.class);
        ctx.status(201).json(servicio.crearUsuario(sol));
    }

    private void cambiarContrasena(Context ctx) {
        int id = parsearIdPositivo(ctx.pathParam("id"), "usuario");
        SolicitudCambiarContrasenaDto sol = ctx.bodyAsClass(SolicitudCambiarContrasenaDto.class);
        servicio.cambiarContrasena(id, sol);
        if (servicioAutenticacion != null) {
            servicioAutenticacion.revocarSesionesDeUsuario(id);
        }
        ctx.status(204);
    }

    private void cambiarEstadoUsuario(Context ctx) {
        int id = parsearIdPositivo(ctx.pathParam("id"), "usuario");
        SolicitudEstadoUsuarioDto sol = ctx.bodyAsClass(SolicitudEstadoUsuarioDto.class);
        UsuarioSesionDto sesion = ManejadorAccesoHttp.sesionActual(ctx);
        int actorId = sesion != null ? sesion.id() : 0;
        boolean activo = sol != null && sol.activo();
        servicio.cambiarEstadoUsuario(id, actorId, activo);
        if (!activo && servicioAutenticacion != null) {
            servicioAutenticacion.revocarSesionesDeUsuario(id);
        }
        ctx.status(204);
    }

    private void eliminarUsuario(Context ctx) {
        int id = parsearIdPositivo(ctx.pathParam("id"), "usuario");
        UsuarioSesionDto sesion = ManejadorAccesoHttp.sesionActual(ctx);
        int actorId = sesion != null ? sesion.id() : 0;
        servicio.eliminarUsuario(id, actorId);
        if (servicioAutenticacion != null) {
            servicioAutenticacion.revocarSesionesDeUsuario(id);
        }
        ctx.status(204);
    }

    private void obtenerPermisosRol(Context ctx) {
        ctx.json(servicio.obtenerPermisosRol(ctx.pathParam("rol")));
    }

    private void guardarPermisosRol(Context ctx) {
        String rol = ctx.pathParam("rol");
        MatrizPermisosRolDto sol = ctx.bodyAsClass(MatrizPermisosRolDto.class);
        MatrizPermisosRolDto guardado = servicio.guardarPermisosRol(rol, sol);
        if (servicioAutenticacion != null) {
            servicioAutenticacion.revocarSesionesDeRol(rol);
        }
        ctx.json(guardado);
    }

    private void obtenerDashboard(Context ctx) {
        ctx.json(servicio.obtenerDashboardGerencial());
    }

    private void obtenerResumenVentas(Context ctx) {
        LocalDate desde = parsearFechaOpcional(ctx.queryParam("desde"));
        LocalDate hasta = parsearFechaOpcional(ctx.queryParam("hasta"));
        String usuario = ctx.queryParam("usuario");
        ctx.json(servicio.obtenerResumenVentas(desde, hasta, usuario));
    }

    private void listarVentasPorProducto(Context ctx) {
        LocalDate desde = parsearFechaOpcional(ctx.queryParam("desde"));
        LocalDate hasta = parsearFechaOpcional(ctx.queryParam("hasta"));
        boolean soloControlStock = "true".equalsIgnoreCase(ctx.queryParam("soloControlStock"));
        ctx.json(servicio.listarVentasPorProducto(desde, hasta, soloControlStock));
    }

    private void listarEstadisticasMesoneros(Context ctx) {
        LocalDate desde = parsearFechaOpcional(ctx.queryParam("desde"));
        LocalDate hasta = parsearFechaOpcional(ctx.queryParam("hasta"));
        ctx.json(servicio.listarEstadisticasMesoneros(desde, hasta));
    }

    private void consultarLibroVentas(Context ctx) {
        LocalDate hoy = LocalDate.now();
        int ano = parsearEnteroOpcional(ctx.queryParam("ano"), hoy.getYear());
        int mes = parsearEnteroOpcional(ctx.queryParam("mes"), hoy.getMonthValue());
        String periodo = ctx.queryParam("periodo");
        ctx.json(servicio.consultarLibroVentas(ano, mes, periodo));
    }

    private void consultarTicketsAnulados(Context ctx) {
        LocalDate desde = parsearFechaOpcional(ctx.queryParam("desde"));
        LocalDate hasta = parsearFechaOpcional(ctx.queryParam("hasta"));
        Integer numMesa = parsearEnteroNulable(ctx.queryParam("numMesa"));
        String usuario = ctx.queryParam("usuario");
        String tipo = ctx.queryParam("tipo");
        String q = ctx.queryParam("q");
        ctx.json(servicio.consultarTicketsAnulados(desde, hasta, numMesa, usuario, tipo, q));
    }

    private void listarUsuariosAnulados(Context ctx) {
        ctx.json(servicio.listarUsuariosInvolucradosAnulados());
    }

    private void listarAuditoriaPedidos(Context ctx) {
        Integer idPedido = parsearEnteroNulable(ctx.queryParam("idPedido"));
        int limite = parsearEnteroOpcional(ctx.queryParam("limite"), 100);
        ctx.json(servicio.listarAuditoriaPedidos(idPedido, limite));
    }

    private void registrarAuditoriaPedido(Context ctx) {
        var sol = ctx.bodyAsClass(com.restaurante.shared.dto.SolicitudRegistrarAuditoriaPedidoDto.class);
        UsuarioSesionDto sesion = ManejadorAccesoHttp.sesionActual(ctx);
        String actor = sesion != null ? sesion.nombre() : "Sistema";
        boolean ok = servicio.registrarAuditoriaPedido(sol, actor);
        ctx.status(200).json(java.util.Map.of("registrado", ok));
    }

    private void listarMesoneros(Context ctx) {
        ctx.json(servicio.listarMesonerosActivos());
    }

    private void obtenerTelemetriaResumen(Context ctx) {
        var dash = servicio.obtenerDashboardGerencial();
        var lic = com.restaurante.shared.seguridad.SoporteCifradoLicencia.getInstancia();
        LocalDate hoy = LocalDate.now();
        LocalDate ayer = hoy.minusDays(1);

        java.math.BigDecimal ventasAyerUsd = java.math.BigDecimal.ZERO.setScale(2, java.math.RoundingMode.HALF_UP);
        java.math.BigDecimal ventasAyerBs = java.math.BigDecimal.ZERO.setScale(2, java.math.RoundingMode.HALF_UP);
        try {
            var resAyer = servicio.obtenerResumenVentas(ayer, ayer, "telemetria");
            if (resAyer != null) {
                if (resAyer.totalUsd() != null) ventasAyerUsd = resAyer.totalUsd();
                if (resAyer.totalBs() != null) ventasAyerBs = resAyer.totalBs();
            }
        } catch (RuntimeException ignored) { }

        java.math.BigDecimal ticketPromUsd = dash.pedidosHoy() > 0
                ? dash.ventasHoyDolares().divide(java.math.BigDecimal.valueOf(dash.pedidosHoy()), 2, java.math.RoundingMode.HALF_UP)
                : java.math.BigDecimal.ZERO.setScale(2, java.math.RoundingMode.HALF_UP);

        long agotados = 0;
        long stockBajo = 0;
        try {
            var inv = servicio.listarInventario();
            if (inv != null) {
                agotados = inv.stream().filter(i -> i.stockActual() <= 0).count();
                stockBajo = inv.stream().filter(i -> i.stockActual() > 0
                        && (i.bajoMinimo() || i.stockActual() <= i.stockMinimo())).count();
            }
        } catch (RuntimeException ignored) { }

        int anuladosHoy = 0;
        try {
            var anulados = servicio.consultarTicketsAnulados(hoy, hoy, null, null, null, null);
            anuladosHoy = anulados != null ? anulados.size() : 0;
        } catch (RuntimeException ignored) { }

        Map<String, Object> ventas = new LinkedHashMap<>();
        ventas.put("ventas_usd", dash.ventasHoyDolares());
        ventas.put("ventas_bs", dash.ventasHoyBs());
        ventas.put("pedidos_hoy", dash.pedidosHoy());
        ventas.put("ventas_ayer_usd", ventasAyerUsd);
        ventas.put("ventas_ayer_bs", ventasAyerBs);
        ventas.put("ticket_promedio_usd", ticketPromUsd);
        ventas.put("pagos_metodos", dash.pagosPorMetodoHoy());

        Map<String, Object> operaciones = new LinkedHashMap<>();
        operaciones.put("mesas_ocupadas", dash.mesasOcupadasActuales());
        operaciones.put("top_platos", dash.topPlatos().stream().limit(5).toList());
        operaciones.put("platos_agotados", agotados);
        operaciones.put("platos_stock_bajo", stockBajo);
        operaciones.put("anulados_hoy", anuladosHoy);

        Map<String, Object> salud = new LinkedHashMap<>();
        salud.put("impresora_cocina", "CLOSED");
        salud.put("impresora_cocina_fallos", 0);
        salud.put("tunel_ssh", "ACTIVO");
        salud.put("licencia_activa", lic.isActiva());

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("ok", true);
        res.put("licencia_activa", lic.isActiva());
        res.put("empresa", lic.isActiva() && !lic.getNombreEmpresa().isBlank() ? lic.getNombreEmpresa() : "Restaurante 2026");
        res.put("rif", lic.isActiva() ? lic.getRif() : "");
        res.put("ventas", ventas);
        res.put("operaciones", operaciones);
        res.put("salud", salud);
        res.put("timestamp", LocalDateTime.now().toString());
        ctx.json(res);
    }

    private void obtenerComandasCocina(Context ctx) {
        ctx.json(servicio.obtenerEstadoCocina(true));
    }

    private void despacharCocina(Context ctx) {
        SolicitudDespachoCocinaDto sol = ctx.bodyAsClass(SolicitudDespachoCocinaDto.class);
        ctx.json(servicio.despacharCocina(sol));
    }

    private void obtenerPreferenciaTabla(Context ctx) {
        UsuarioSesionDto sesion = ManejadorAccesoHttp.sesionActual(ctx);
        int uid = sesion != null ? sesion.id() : 0;
        String clave = ctx.pathParam("clave");
        var opt = servicio.cargarPreferenciaTabla(uid, clave);
        if (opt.isEmpty()) {
            ctx.status(404).json(Map.of("ok", false));
            return;
        }
        ctx.json(opt.get());
    }

    private void guardarPreferenciaTabla(Context ctx) {
        UsuarioSesionDto sesion = ManejadorAccesoHttp.sesionActual(ctx);
        int uid = sesion != null ? sesion.id() : 0;
        String clave = ctx.pathParam("clave");
        PreferenciaTablaDto body = ctx.bodyAsClass(PreferenciaTablaDto.class);
        ctx.json(servicio.guardarPreferenciaTabla(uid, clave, body != null ? body.layoutJson() : ""));
    }

    private void listarInventario(Context ctx) {
        ctx.json(servicio.listarInventario());
    }

    private void listarMovimientosInventario(Context ctx) {
        Integer idPlato = parsearEnteroNulable(ctx.queryParam("idPlato"));
        int limite = parsearEnteroOpcional(ctx.queryParam("limite"), 100);
        ctx.json(servicio.listarMovimientosInventario(idPlato, limite));
    }

    private void registrarMovimientoInventario(Context ctx) {
        UsuarioSesionDto sesion = ManejadorAccesoHttp.sesionActual(ctx);
        String usuario = (sesion != null && sesion.nombre() != null && !sesion.nombre().isBlank())
                ? sesion.nombre() : "sistema";
        SolicitudMovimientoInventarioDto body = ctx.bodyAsClass(SolicitudMovimientoInventarioDto.class);
        ctx.status(201).json(servicio.registrarMovimientoInventario(body, usuario));
    }

    private void listarMesonerosTodos(Context ctx) {
        ctx.json(servicio.listarMesonerosTodos());
    }

    private void registrarMesonero(Context ctx) {
        SolicitudMesoneroDto sol = ctx.bodyAsClass(SolicitudMesoneroDto.class);
        ctx.status(201).json(servicio.registrarMesonero(sol));
    }

    private void modificarMesonero(Context ctx) {
        int id = parsearIdPositivo(ctx.pathParam("id"), "mesonero");
        SolicitudMesoneroDto sol = ctx.bodyAsClass(SolicitudMesoneroDto.class);
        var res = servicio.modificarMesonero(id, sol);
        if (servicioSesionMesonero != null) {
            servicioSesionMesonero.revocarSesionesDeMesonero(id);
        }
        ctx.json(res);
    }

    private void cambiarEstadoMesonero(Context ctx) {
        int id = parsearIdPositivo(ctx.pathParam("id"), "mesonero");
        SolicitudEstadoUsuarioDto sol = ctx.bodyAsClass(SolicitudEstadoUsuarioDto.class);
        boolean activo = sol != null && sol.activo();
        servicio.cambiarEstadoMesonero(id, activo);
        if (!activo && servicioSesionMesonero != null) {
            servicioSesionMesonero.revocarSesionesDeMesonero(id);
        }
        ctx.status(204);
    }

    private void eliminarMesonero(Context ctx) {
        int id = parsearIdPositivo(ctx.pathParam("id"), "mesonero");
        servicio.eliminarMesonero(id);
        if (servicioSesionMesonero != null) {
            servicioSesionMesonero.revocarSesionesDeMesonero(id);
        }
        ctx.status(204);
    }

    private static int parsearIdPositivo(String raw, String entidad) {
        try {
            int id = Integer.parseInt(raw);
            if (id <= 0) {
                throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "Identificador de " + entidad + " inválido.");
            }
            return id;
        } catch (NumberFormatException ex) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "Identificador de " + entidad + " inválido.");
        }
    }

    private void crearRespaldo(Context ctx) {
        ctx.json(servicio.crearRespaldo());
    }

    private static LocalDate parsearFechaOpcional(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(raw.trim());
        } catch (DateTimeParseException ex) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "Formato de fecha inválido (use YYYY-MM-DD): " + raw);
        }
    }

    private static int parsearEnteroOpcional(String raw, int defecto) {
        if (raw == null || raw.isBlank()) {
            return defecto;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException ex) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "Parámetro numérico inválido: " + raw);
        }
    }

    private static Integer parsearEnteroNulable(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return Integer.valueOf(raw.trim());
        } catch (NumberFormatException ex) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "Parámetro numérico inválido: " + raw);
        }
    }
}
