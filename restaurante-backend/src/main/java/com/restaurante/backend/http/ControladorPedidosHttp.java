package com.restaurante.backend.http;

import com.restaurante.backend.pedidos.ServicioPedidosBackend;
import com.restaurante.shared.dto.ResultadoComandaDto;
import com.restaurante.shared.dto.SolicitudComandaDto;
import com.restaurante.shared.dto.UsuarioSesionDto;
import com.restaurante.shared.dto.PedidoDto;
import com.restaurante.shared.dto.SolicitudAnularFugaDto;
import com.restaurante.shared.dto.SolicitudAjustarComandaDto;
import com.restaurante.shared.dto.SolicitudCobroDto;
import com.restaurante.shared.dto.SolicitudAnularFacturaDto;
import com.restaurante.shared.dto.SolicitudCierreCajaDto;
import com.restaurante.shared.dto.BloqueoCobroDto;
import com.restaurante.shared.dto.SolicitudMutarBloqueoCobroDto;
import com.restaurante.shared.dto.ResultadoMutacionBloqueoCobroDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import io.javalin.http.Context;
import io.javalin.router.JavalinDefaultRoutingApi;

import java.util.Map;
import java.time.LocalDate;

/** Endpoints de pedidos expuestos por el proceso backend separado. */
public final class ControladorPedidosHttp {
    private final ServicioPedidosBackend servicio;

    public ControladorPedidosHttp(ServicioPedidosBackend servicio) {
        this.servicio = servicio;
    }

    public void registrar(JavalinDefaultRoutingApi routes) {
        routes.get("/api/v1/pedidos", this::listarPendientes, RolRuta.PEDIDOS_HIBRIDO, RolRuta.CONSULTAR_PEDIDOS);
        routes.get("/api/v1/pedidos/historial", this::listarHistorial, RolRuta.CONSULTAR_PEDIDOS, RolRuta.CONSULTAR_HISTORIAL);
        routes.get("/api/v1/pedidos/version-mesa", this::versionMesa, RolRuta.PEDIDOS_HIBRIDO, RolRuta.CONSULTAR_PEDIDOS);
        routes.get("/api/v1/pedidos/{id}", this::obtenerPendiente, RolRuta.PEDIDOS_HIBRIDO, RolRuta.CONSULTAR_PEDIDOS);
        routes.get("/api/v1/pedidos/{id}/comandas", this::listarComandas, RolRuta.PEDIDOS_HIBRIDO, RolRuta.CONSULTAR_PEDIDOS);
        routes.post("/api/v1/pedidos/{id}/comandas/{secuencia}/reimprimir", this::reimprimirComanda, RolRuta.PEDIDOS_HIBRIDO, RolRuta.CONSULTAR_PEDIDOS);
        routes.post("/api/v1/pedidos/{id}/comandas/{secuencia}/reenviar", this::reenviarComanda, RolRuta.PEDIDOS_HIBRIDO, RolRuta.REGISTRAR_PEDIDOS);
        routes.get("/api/v1/pedidos/{id}/documento", this::obtenerDocumento, RolRuta.CONSULTAR_HISTORIAL);
        routes.post("/api/v1/comandas", this::registrarComanda, RolRuta.PEDIDOS_HIBRIDO, RolRuta.REGISTRAR_PEDIDOS);
        routes.post("/api/v1/pedidos/{id}/anular-fuga", this::anularFuga, RolRuta.CANCELAR_CUENTA_PENDIENTE);
        routes.post("/api/v1/pedidos/{id}/cambiar-mesa", this::cambiarMesa, RolRuta.OPERAR_MESAS);
        routes.post("/api/v1/pedidos/{id}/unir-mesa", this::unirMesas, RolRuta.OPERAR_MESAS);
        routes.post("/api/v1/pedidos/{id}/anexar-mesa", this::anexarMesaLibre, RolRuta.OPERAR_MESAS);
        routes.post("/api/v1/mesas/{idSala}/{numMesa}/desvincular", this::desvincularMesaUnida, RolRuta.OPERAR_MESAS);
        routes.post("/api/v1/mesas/{idSala}/{numMesa}/marcar-lista", this::marcarMesaLista,
                RolRuta.PEDIDOS_HIBRIDO, RolRuta.OPERAR_MESAS, RolRuta.REGISTRAR_PEDIDOS);
        routes.post("/api/v1/pedidos/{id}/prefactura", this::marcarPreFactura,
                RolRuta.PEDIDOS_HIBRIDO, RolRuta.CONSULTAR_PEDIDOS, RolRuta.REGISTRAR_PEDIDOS, RolRuta.COBRAR_PEDIDOS);
        routes.put("/api/v1/pedidos/{id}/alias", this::actualizarAliasPedido,
                RolRuta.PEDIDOS_HIBRIDO, RolRuta.OPERAR_MESAS, RolRuta.REGISTRAR_PEDIDOS);
        routes.post("/api/v1/pedidos/{id}/transferir-items", this::transferirItems, RolRuta.OPERAR_MESAS);
        routes.post("/api/v1/pedidos/{id}/dividir-cuenta", this::dividirCuenta, RolRuta.OPERAR_MESAS);
        routes.post("/api/v1/pedidos/{id}/reasignar-mesonero", this::reasignarMesonero, RolRuta.OPERAR_MESAS);
        routes.post("/api/v1/pedidos/{id}/cobrar", this::cobrar, RolRuta.COBRAR_PEDIDOS);
        routes.get("/api/v1/pedidos/{id}/bloqueo-cobro", this::obtenerBloqueoCobro, RolRuta.COBRAR_PEDIDOS);
        routes.put("/api/v1/pedidos/{id}/bloqueo-cobro", this::mutarBloqueoCobro, RolRuta.COBRAR_PEDIDOS);
        routes.post("/api/v1/pedidos/{id}/anular-factura", this::anularFactura, RolRuta.ANULAR_FACTURA_COBRADA);
        routes.get("/api/v1/caja/arqueo", this::consultarArqueo, RolRuta.GESTIONAR_CIERRE_CAJA);
        routes.post("/api/v1/caja/cierres", this::cerrarCaja, RolRuta.GESTIONAR_CIERRE_CAJA);
        routes.put("/api/v1/pedidos/{id}/comanda", this::ajustarComanda,
                RolRuta.PEDIDOS_HIBRIDO, RolRuta.REGISTRAR_PEDIDOS, RolRuta.COBRAR_PEDIDOS, RolRuta.OPERAR_MESAS);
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

    private void listarHistorial(Context ctx) {
        requerirServicio();
        int limite = 500;
        String rawLimite = ctx.queryParam("limite");
        if (rawLimite != null && !rawLimite.isBlank()) {
            try {
                limite = Integer.parseInt(rawLimite.trim());
            } catch (NumberFormatException ex) {
                throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "limite debe ser un entero válido.");
            }
        }
        ctx.status(200).json(servicio.listarHistorial(limite));
    }

    private void obtenerPendiente(Context ctx) {
        requerirServicio();
        int id;
        try { id = Integer.parseInt(ctx.pathParam("id")); }
        catch (NumberFormatException ex) { throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El identificador de pedido no es válido."); }
        PedidoDto pedido = servicio.obtenerPendiente(id);
        ctx.status(200).json(pedido);
    }

    private void obtenerDocumento(Context ctx) {
        requerirServicio();
        int id = enteroRequerido(ctx.pathParam("id"), "id");
        ctx.status(200).json(servicio.obtenerDocumento(id));
    }

    private void obtenerBloqueoCobro(Context ctx) {
        requerirServicio();
        int id = enteroRequerido(ctx.pathParam("id"), "id");
        ctx.status(200).json(new BloqueoCobroDto(servicio.obtenerBloqueoCobro(id)));
    }

    private void mutarBloqueoCobro(Context ctx) {
        requerirServicio();
        int id = enteroRequerido(ctx.pathParam("id"), "id");
        SolicitudMutarBloqueoCobroDto solicitud = ctx.bodyAsClass(SolicitudMutarBloqueoCobroDto.class);
        boolean aplicado = servicio.compararYMutarBloqueoCobro(
                id, solicitud.valorEsperado(), solicitud.valorNuevo());
        ctx.status(200).json(new ResultadoMutacionBloqueoCobroDto(aplicado));
    }

    private void listarComandas(Context ctx) {
        requerirServicio();
        int id = enteroRequerido(ctx.pathParam("id"), "id");
        ctx.status(200).json(servicio.listarComandasEnviadas(id));
    }

    private void reimprimirComanda(Context ctx) {
        requerirServicio();
        int id = enteroRequerido(ctx.pathParam("id"), "id");
        int secuencia = enteroRequerido(ctx.pathParam("secuencia"), "secuencia");
        ctx.status(200).json(servicio.reimprimirComanda(id, secuencia, actorActual(ctx)));
    }

    private void reenviarComanda(Context ctx) {
        requerirServicio();
        int id = enteroRequerido(ctx.pathParam("id"), "id");
        int secuencia = enteroRequerido(ctx.pathParam("secuencia"), "secuencia");
        ctx.status(200).json(servicio.reenviarComanda(id, secuencia, actorActual(ctx)));
    }

    /**
     * Nombre del actor para auditoría de comandas: usuario de caja o mesonero de la PWA
     * (las rutas PEDIDOS_HIBRIDO admiten sesión PIN de mesonero, sin sesión de usuario).
     */
    private String actorActual(Context ctx) {
        UsuarioSesionDto sesion = ManejadorAccesoHttp.sesionActual(ctx);
        if (sesion != null) {
            return sesion.nombre();
        }
        var mesonero = ManejadorAccesoHttp.mesoneroActual(ctx);
        if (mesonero != null) {
            return mesonero.nombre();
        }
        throw new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO, "Se requiere sesión de usuario o de mesonero.");
    }

    private void versionMesa(Context ctx) {
        requerirServicio();
        int sala = enteroRequerido(ctx.queryParam("idSala"), "idSala");
        int mesa = enteroRequerido(ctx.queryParam("numeroMesa"), "numeroMesa");
        ctx.status(200).json(Map.of("version", servicio.versionMesa(sala, mesa)));
    }

    private void anularFuga(Context ctx) {
        requerirServicio();
        int id = enteroRequerido(ctx.pathParam("id"), "id");
        SolicitudAnularFugaDto solicitud = ctx.bodyAsClass(SolicitudAnularFugaDto.class);
        UsuarioSesionDto sesion = ManejadorAccesoHttp.sesionActual(ctx);
        if (sesion == null) throw new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO, "Se requiere sesión de usuario.");
        ResultadoComandaDto resultado = servicio.anularFugaConSupervision(
                id, solicitud, sesion, ManejadorAccesoHttp.tokenSupervisorActual(ctx));
        if (resultado != null) {
            ctx.status(200).json(resultado);
        } else {
            ctx.status(204);
        }
    }

    private void cambiarMesa(Context ctx) {
        requerirServicio();
        int id = enteroRequerido(ctx.pathParam("id"), "id");
        com.restaurante.shared.dto.SolicitudCambiarMesaDto solicitud =
                ctx.bodyAsClass(com.restaurante.shared.dto.SolicitudCambiarMesaDto.class);
        UsuarioSesionDto sesion = ManejadorAccesoHttp.sesionActual(ctx);
        if (sesion == null) {
            throw new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO, "Se requiere sesión de usuario.");
        }
        ctx.status(200).json(servicio.cambiarMesa(id, solicitud, sesion.nombre()));
    }

    private void unirMesas(Context ctx) {
        requerirServicio();
        int idOrigen = enteroRequerido(ctx.pathParam("id"), "id");
        com.restaurante.shared.dto.SolicitudUnirMesasDto solicitud =
                ctx.bodyAsClass(com.restaurante.shared.dto.SolicitudUnirMesasDto.class);
        UsuarioSesionDto sesion = ManejadorAccesoHttp.sesionActual(ctx);
        if (sesion == null) {
            throw new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO, "Se requiere sesión de usuario.");
        }
        ctx.status(200).json(servicio.unirMesas(idOrigen, solicitud, sesion.nombre()));
    }

    private void desvincularMesaUnida(Context ctx) {
        requerirServicio();
        int idSala = enteroRequerido(ctx.pathParam("idSala"), "idSala");
        int numMesa = enteroRequerido(ctx.pathParam("numMesa"), "numMesa");
        UsuarioSesionDto sesion = ManejadorAccesoHttp.sesionActual(ctx);
        if (sesion == null) {
            throw new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO, "Se requiere sesión de usuario.");
        }
        ctx.status(200).json(servicio.desvincularMesaUnida(idSala, numMesa, sesion.nombre()));
    }

    private void anexarMesaLibre(Context ctx) {
        requerirServicio();
        int idPedido = enteroRequerido(ctx.pathParam("id"), "id");
        com.restaurante.shared.dto.SolicitudAnexarMesaLibreDto solicitud =
                ctx.bodyAsClass(com.restaurante.shared.dto.SolicitudAnexarMesaLibreDto.class);
        UsuarioSesionDto sesion = ManejadorAccesoHttp.sesionActual(ctx);
        if (sesion == null) {
            throw new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO, "Se requiere sesión de usuario.");
        }
        ctx.status(200).json(servicio.anexarMesaLibre(idPedido, solicitud, sesion.nombre()));
    }

    private void marcarMesaLista(Context ctx) {
        requerirServicio();
        int idSala = enteroRequerido(ctx.pathParam("idSala"), "idSala");
        int numMesa = enteroRequerido(ctx.pathParam("numMesa"), "numMesa");
        boolean estaba = servicio.marcarMesaLista(idSala, numMesa, actorActual(ctx));
        ctx.status(200).json(Map.of("idSala", idSala, "numMesa", numMesa, "estabaPorLimpiar", estaba));
    }

    private void marcarPreFactura(Context ctx) {
        requerirServicio();
        int idPedido = enteroRequerido(ctx.pathParam("id"), "id");
        long ts = servicio.marcarPreFactura(idPedido, actorActual(ctx));
        ctx.status(200).json(Map.of("idPedido", idPedido, "prefacturaEnMs", ts));
    }

    private void actualizarAliasPedido(Context ctx) {
        requerirServicio();
        int idPedido = enteroRequerido(ctx.pathParam("id"), "id");
        com.restaurante.shared.dto.SolicitudAliasMesaDto sol =
                ctx.bodyAsClass(com.restaurante.shared.dto.SolicitudAliasMesaDto.class);
        String alias = servicio.actualizarAliasPedido(idPedido, sol != null ? sol.alias() : "", actorActual(ctx));
        ctx.status(200).json(Map.of("idPedido", idPedido, "alias", alias));
    }

    private void transferirItems(Context ctx) {
        requerirServicio();
        int idOrigen = enteroRequerido(ctx.pathParam("id"), "id");
        com.restaurante.shared.dto.SolicitudTransferirItemsDto solicitud =
                ctx.bodyAsClass(com.restaurante.shared.dto.SolicitudTransferirItemsDto.class);
        UsuarioSesionDto sesion = ManejadorAccesoHttp.sesionActual(ctx);
        if (sesion == null) {
            throw new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO, "Se requiere sesión de usuario.");
        }
        ctx.status(200).json(servicio.transferirItems(idOrigen, solicitud, sesion.nombre()));
    }

    private void dividirCuenta(Context ctx) {
        requerirServicio();
        int idOrigen = enteroRequerido(ctx.pathParam("id"), "id");
        com.restaurante.shared.dto.SolicitudDividirCuentaDto solicitud =
                ctx.bodyAsClass(com.restaurante.shared.dto.SolicitudDividirCuentaDto.class);
        UsuarioSesionDto sesion = ManejadorAccesoHttp.sesionActual(ctx);
        if (sesion == null) {
            throw new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO, "Se requiere sesión de usuario.");
        }
        ctx.status(201).json(servicio.dividirCuenta(idOrigen, solicitud, sesion.nombre()));
    }

    private void reasignarMesonero(Context ctx) {
        requerirServicio();
        int id = enteroRequerido(ctx.pathParam("id"), "id");
        com.restaurante.shared.dto.SolicitudReasignarMesoneroDto solicitud =
                ctx.bodyAsClass(com.restaurante.shared.dto.SolicitudReasignarMesoneroDto.class);
        UsuarioSesionDto sesion = ManejadorAccesoHttp.sesionActual(ctx);
        if (sesion == null) {
            throw new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO, "Se requiere sesión de usuario.");
        }
        ctx.status(200).json(servicio.reasignarMesonero(id, solicitud, sesion.nombre()));
    }

    private void ajustarComanda(Context ctx) {
        requerirServicio();
        int id = enteroRequerido(ctx.pathParam("id"), "id");
        SolicitudAjustarComandaDto solicitud = ctx.bodyAsClass(SolicitudAjustarComandaDto.class);
        UsuarioSesionDto sesion = ManejadorAccesoHttp.sesionActual(ctx);
        var mesonero = ManejadorAccesoHttp.mesoneroActual(ctx);
        if (sesion == null && mesonero == null) {
            throw new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO, "Sesión de usuario o mesonero requerida.");
        }
        ResultadoComandaDto resultado = servicio.ajustarComandaConSupervision(
                id, solicitud, ctx.header("Idempotency-Key"), sesion,
                sesion != null ? sesion.nombre() : mesonero.nombre(),
                mesonero != null ? mesonero.idMesonero() : null,
                ManejadorAccesoHttp.tokenSupervisorActual(ctx));
        ctx.status(resultado.repetida() ? 200 : 201).json(resultado);
    }

    private void cobrar(Context ctx) {
        requerirServicio();
        int id = enteroRequerido(ctx.pathParam("id"), "id");
        UsuarioSesionDto sesion = ManejadorAccesoHttp.sesionActual(ctx);
        if (sesion == null) throw new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO, "Se requiere sesión de caja.");
        SolicitudCobroDto solicitud = ctx.bodyAsClass(SolicitudCobroDto.class);
        var resultado = servicio.cobrarConSupervision(
                id, solicitud, ctx.header("Idempotency-Key"), sesion, sesion.nombre(),
                ManejadorAccesoHttp.tokenSupervisorActual(ctx));
        ctx.status(resultado.repetida() ? 200 : 201).json(resultado);
    }

    private void anularFactura(Context ctx) {
        requerirServicio();
        int id = enteroRequerido(ctx.pathParam("id"), "id");
        UsuarioSesionDto sesion = ManejadorAccesoHttp.sesionActual(ctx);
        if (sesion == null) throw new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO, "Se requiere sesión de usuario.");
        SolicitudAnularFacturaDto solicitud = ctx.bodyAsClass(SolicitudAnularFacturaDto.class);
        var resultado = servicio.anularFacturaConSupervision(
                id, solicitud, ctx.header("Idempotency-Key"), sesion, sesion.nombre(),
                ManejadorAccesoHttp.tokenSupervisorActual(ctx));
        ctx.status(resultado.repetida() ? 200 : 201).json(resultado);
    }

    private void consultarArqueo(Context ctx) {
        requerirServicio();
        UsuarioSesionDto sesion=ManejadorAccesoHttp.sesionActual(ctx);
        if(sesion==null) throw new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO,"Se requiere sesión de caja.");
        try {ctx.status(200).json(servicio.consultarArqueo(LocalDate.parse(ctx.queryParam("fecha"))));}
        catch(java.time.format.DateTimeParseException|NullPointerException ex){throw new ExcepcionApi(CodigoErrorApi.VALIDACION,"fecha debe usar formato AAAA-MM-DD.");}
    }

    private void cerrarCaja(Context ctx) {
        requerirServicio();
        UsuarioSesionDto sesion=ManejadorAccesoHttp.sesionActual(ctx);
        if(sesion==null) throw new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO,"Se requiere sesión de caja.");
        SolicitudCierreCajaDto solicitud=ctx.bodyAsClass(SolicitudCierreCajaDto.class);
        var resultado=servicio.cerrarCaja(solicitud,ctx.header("Idempotency-Key"),sesion.nombre());
        ctx.status(resultado.repetida()?200:201).json(resultado);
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
