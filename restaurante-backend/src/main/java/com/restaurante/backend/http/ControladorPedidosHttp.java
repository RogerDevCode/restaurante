package com.restaurante.backend.http;

import com.restaurante.backend.pedidos.ServicioPedidosBackend;
import com.restaurante.shared.dto.ResultadoComandaDto;
import com.restaurante.shared.dto.SolicitudComandaDto;
import com.restaurante.shared.dto.UsuarioSesionDto;
import com.restaurante.shared.dto.PedidoDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import io.javalin.http.Context;
import io.javalin.router.JavalinDefaultRoutingApi;

import java.util.Map;

/** Endpoints de pedidos expuestos por el proceso backend separado. */
public final class ControladorPedidosHttp {
    private final ServicioPedidosBackend servicio;

    public ControladorPedidosHttp(ServicioPedidosBackend servicio) {
        this.servicio = servicio;
    }

    public void registrar(JavalinDefaultRoutingApi routes) {
        routes.get("/api/v1/pedidos", this::listarPendientes, RolRuta.PEDIDOS_HIBRIDO, RolRuta.CONSULTAR_PEDIDOS);
        routes.get("/api/v1/pedidos/version-mesa", this::versionMesa, RolRuta.PEDIDOS_HIBRIDO, RolRuta.CONSULTAR_PEDIDOS);
        routes.get("/api/v1/pedidos/{id}", this::obtenerPendiente, RolRuta.PEDIDOS_HIBRIDO, RolRuta.CONSULTAR_PEDIDOS);
        routes.post("/api/v1/comandas", this::registrarComanda, RolRuta.PEDIDOS_HIBRIDO, RolRuta.REGISTRAR_PEDIDOS);
    }

    private void listarPendientes(Context ctx) {
        requerirServicio();
        String rawSala = ctx.queryParam("idSala");
        Integer idSala = null;
        if (rawSala != null && !rawSala.isBlank()) {
            try { idSala = Integer.valueOf(rawSala); }
            catch (NumberFormatException ex) { throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "idSala debe ser un entero válido."); }
        }
        ctx.status(200).json(servicio.listarPendientes(idSala));
    }

    private void obtenerPendiente(Context ctx) {
        requerirServicio();
        int id;
        try { id = Integer.parseInt(ctx.pathParam("id")); }
        catch (NumberFormatException ex) { throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El identificador de pedido no es válido."); }
        PedidoDto pedido = servicio.obtenerPendiente(id);
        ctx.status(200).json(pedido);
    }

    private void versionMesa(Context ctx) {
        requerirServicio();
        int sala = enteroRequerido(ctx.queryParam("idSala"), "idSala");
        int mesa = enteroRequerido(ctx.queryParam("numeroMesa"), "numeroMesa");
        ctx.status(200).json(Map.of("version", servicio.versionMesa(sala, mesa)));
    }

    private static int enteroRequerido(String raw, String nombre) {
        try {
            int valor = Integer.parseInt(raw);
            if (valor <= 0) throw new NumberFormatException();
            return valor;
        } catch (NumberFormatException ex) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, nombre + " debe ser un entero positivo.");
        }
    }

    private void requerirServicio() {
        if (servicio == null) throw new ExcepcionApi(CodigoErrorApi.SERVICIO_NO_DISPONIBLE,
                "El servicio de pedidos no está disponible: base de datos sin configurar.");
    }

    private void registrarComanda(Context ctx) {
        requerirServicio();
        UsuarioSesionDto sesion = ManejadorAccesoHttp.sesionActual(ctx);
        var mesonero = ManejadorAccesoHttp.mesoneroActual(ctx);
        if (sesion == null && mesonero == null) throw new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO,
                "Sesión de usuario o mesonero requerida.");
        SolicitudComandaDto solicitud = ctx.bodyAsClass(SolicitudComandaDto.class);
        ResultadoComandaDto resultado = servicio.registrarComanda(solicitud,
                ctx.header("Idempotency-Key"), sesion != null ? sesion.nombre() : mesonero.nombre(),
                mesonero != null ? mesonero.idMesonero() : null);
        ctx.status(resultado.repetida() ? 200 : 201).json(resultado);
    }
}
