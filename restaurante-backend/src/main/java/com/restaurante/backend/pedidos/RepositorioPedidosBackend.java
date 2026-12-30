package com.restaurante.backend.pedidos;

import com.restaurante.shared.dto.ResultadoComandaDto;
import com.restaurante.shared.dto.ComandaEnviadaDto;
import com.restaurante.shared.dto.SolicitudComandaDto;
import com.restaurante.shared.dto.SolicitudAjustarComandaDto;
import com.restaurante.shared.dto.PedidoDto;
import com.restaurante.shared.dto.ResultadoCobroDto;
import com.restaurante.shared.dto.SolicitudCobroDto;
import com.restaurante.shared.dto.ResultadoAnulacionFacturaDto;
import com.restaurante.shared.dto.SolicitudAnularFacturaDto;
import com.restaurante.shared.dto.ArqueoCajaDto;
import com.restaurante.shared.dto.ResultadoCierreCajaDto;
import com.restaurante.shared.dto.SolicitudCierreCajaDto;
import com.restaurante.shared.dto.ResultadoCambiarMesaDto;
import com.restaurante.shared.dto.SolicitudCambiarMesaDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;

import java.util.List;
import java.time.LocalDate;

/** Puerto para registrar una comanda incremental y su actualización de cuenta de mesa. */
public interface RepositorioPedidosBackend {
    List<PedidoDto> listarPendientes(Integer idSala);
    default List<PedidoDto> listarHistorial(int limite) {
        return List.of();
    }
    PedidoDto obtenerPendiente(int idPedido);
    /** Documento completo (pendiente o finalizado) para consulta de historial y anulación fiscal. */
    default PedidoDto obtenerDocumento(int idPedido) {
        return obtenerPendiente(idPedido);
    }
    ResultadoComandaDto registrarComanda(SolicitudComandaDto solicitud, String claveIdempotencia, String actor,
            Integer idMesonero);
    boolean anularFuga(int idPedido, int versionEsperada, String motivo, String actor);

    /**
     * Anula una cuenta pendiente retirando el último ítem enviado a cocina:
     * emite marcha AJUSTE con RETIRAR, revierte inventario, libera mesas satélites y audita.
     */
    default ResultadoComandaDto anularFugaConRetiro(int idPedido, int versionEsperada, String motivo,
            String actor, boolean imprimirEnCliente) {
        throw new ExcepcionApi(CodigoErrorApi.SERVICIO_NO_DISPONIBLE,
                "La anulación con retiro a cocina no está implementada en este repositorio.");
    }

    @FunctionalInterface
    interface ValidadorSupervisionRetiro {
        /**
         * Llamado dentro de {@code ajustarComanda} tras validar idempotencia, estado y versión.
         * Si {@code resumenRetirados != null} hubo reducción real en detalle_pedidos (incl. enviarCocina=false)
         * y debe devolver el motivo de auditoría formateado (&lt;= 255) o lanzar ExcepcionApi(PROHIBIDO).
         * Si {@code resumenRetirados == null} no hubo retiro y puede validar permiso de edición normal.
         */
        String validarYAutorizar(String resumenRetirados);
    }

    @FunctionalInterface
    interface AutorizadorOperacion {
        /** Valida/consume autorización puntual y devuelve el motivo de auditoría ya formateado. */
        String autorizarYFormatearMotivo();
    }
    default ResultadoCambiarMesaDto cambiarMesa(int idPedido, SolicitudCambiarMesaDto solicitud, String actor) {
        throw new ExcepcionApi(CodigoErrorApi.SERVICIO_NO_DISPONIBLE,
                "El cambio de mesa no está implementado en este repositorio.");
    }
    default com.restaurante.shared.dto.ResultadoUnirMesasDto unirMesas(
            int idPedidoOrigen, com.restaurante.shared.dto.SolicitudUnirMesasDto solicitud, String actor) {
        throw new ExcepcionApi(CodigoErrorApi.SERVICIO_NO_DISPONIBLE,
                "La unión de mesas no está implementada en este repositorio.");
    }
    default com.restaurante.shared.dto.ResultadoDesvincularMesaDto desvincularMesaUnida(
            int idSala, int numMesa, String actor) {
        throw new ExcepcionApi(CodigoErrorApi.SERVICIO_NO_DISPONIBLE,
                "La desvinculación de mesas no está implementada en este repositorio.");
    }
    default com.restaurante.shared.dto.ResultadoAnexarMesaLibreDto anexarMesaLibre(
            int idPedidoPrincipal, com.restaurante.shared.dto.SolicitudAnexarMesaLibreDto solicitud, String actor) {
        throw new ExcepcionApi(CodigoErrorApi.SERVICIO_NO_DISPONIBLE,
                "Anexar mesa libre no está implementado en este repositorio.");
    }
    default boolean marcarMesaLista(int idSala, int numMesa, String actor) {
        throw new ExcepcionApi(CodigoErrorApi.SERVICIO_NO_DISPONIBLE,
                "Marcar mesa lista no está implementado en este repositorio.");
    }
    default long marcarPreFactura(int idPedido, String actor) {
        throw new ExcepcionApi(CodigoErrorApi.SERVICIO_NO_DISPONIBLE,
                "La persistencia de pre-factura no está implementada en este repositorio.");
    }
    default String actualizarAliasPedido(int idPedido, String alias, String actor) {
        throw new ExcepcionApi(CodigoErrorApi.SERVICIO_NO_DISPONIBLE,
                "El alias de grupo no está implementado en este repositorio.");
    }
    default com.restaurante.shared.dto.ResultadoTransferirItemsDto transferirItems(
            int idPedidoOrigen, com.restaurante.shared.dto.SolicitudTransferirItemsDto solicitud, String actor) {
        throw new ExcepcionApi(CodigoErrorApi.SERVICIO_NO_DISPONIBLE,
                "La transferencia de ítems no está implementada en este repositorio.");
    }
    default com.restaurante.shared.dto.ResultadoDividirCuentaDto dividirCuenta(
            int idPedidoOrigen, com.restaurante.shared.dto.SolicitudDividirCuentaDto solicitud, String actor) {
        throw new ExcepcionApi(CodigoErrorApi.SERVICIO_NO_DISPONIBLE,
                "La división de cuenta no está implementada en este repositorio.");
    }
    default com.restaurante.shared.dto.ResultadoReasignarMesoneroDto reasignarMesonero(
            int idPedido, com.restaurante.shared.dto.SolicitudReasignarMesoneroDto solicitud, String actor) {
        throw new ExcepcionApi(CodigoErrorApi.SERVICIO_NO_DISPONIBLE,
                "La reasignación de mesonero no está implementada en este repositorio.");
    }
    ResultadoComandaDto ajustarComanda(int idPedido, SolicitudAjustarComandaDto solicitud,
            String claveIdempotencia, String actor, Integer idMesonero);

    default ResultadoComandaDto ajustarComanda(int idPedido, SolicitudAjustarComandaDto solicitud,
            String claveIdempotencia, String actor, Integer idMesonero,
            ValidadorSupervisionRetiro validadorRetiro) {
        if (validadorRetiro != null) {
            validadorRetiro.validarYAutorizar(null);
        }
        return ajustarComanda(idPedido, solicitud, claveIdempotencia, actor, idMesonero);
    }
    default String obtenerBloqueoCobro(int idPedido) {
        throw new ExcepcionApi(CodigoErrorApi.SERVICIO_NO_DISPONIBLE, "El lease remoto de cobro no está implementado.");
    }
    default boolean compararYMutarBloqueoCobro(int idPedido, String esperado, String nuevo) {
        throw new ExcepcionApi(CodigoErrorApi.SERVICIO_NO_DISPONIBLE, "El lease remoto de cobro no está implementado.");
    }
    default List<ComandaEnviadaDto> listarComandasEnviadas(int idPedido) {
        throw new ExcepcionApi(CodigoErrorApi.SERVICIO_NO_DISPONIBLE, "La consulta de comandas enviadas no está implementada en este repositorio.");
    }

    /** Reimprime el incremento exacto de una marcha persistida; no altera cuenta, stock ni marchas. */
    default ResultadoComandaDto reimprimirComanda(int idPedido, int secuencia, String actor) {
        throw new ExcepcionApi(CodigoErrorApi.SERVICIO_NO_DISPONIBLE, "La reimpresión de comandas no está implementada en este repositorio.");
    }

    /**
     * Reenvía a cocina los ítems preparables de una marcha como marcha nueva.
     * Anti-duplicado: solo la última marcha de cocina de un pedido PENDIENTE puede
     * reenviarse y una sola vez por marcha origen (clave reenvio-{pedido}-{secuencia}).
     *
     * <p>Precedencia deliberada: primero se valida que la cuenta siga PENDIENTE y sin
     * {@code cerrada_en}, después se consulta la clave de idempotencia. Así, repetir el
     * reenvío tras cobrar la cuenta responde VALIDACION (cuenta cerrada) y nunca un falso
     * éxito {@code repetida=true}; el cliente debe tratar ambos casos como "no reenviar".</p>
     */
    default ResultadoComandaDto reenviarComanda(int idPedido, int secuencia, String actor) {
        throw new ExcepcionApi(CodigoErrorApi.SERVICIO_NO_DISPONIBLE, "El reenvío de comandas no está implementado en este repositorio.");
    }

    default ResultadoCobroDto cobrar(int idPedido, SolicitudCobroDto solicitud, String claveIdempotencia, String actor) {
        throw new ExcepcionApi(CodigoErrorApi.SERVICIO_NO_DISPONIBLE, "El cobro remoto no está implementado en este repositorio.");
    }

    default ResultadoCobroDto cobrar(int idPedido, SolicitudCobroDto solicitud, String claveIdempotencia,
            String actor, AutorizadorOperacion autorizador) {
        if (autorizador != null) {
            autorizador.autorizarYFormatearMotivo();
        }
        return cobrar(idPedido, solicitud, claveIdempotencia, actor);
    }

    default ResultadoAnulacionFacturaDto anularFactura(int idPedido, SolicitudAnularFacturaDto solicitud,
            String claveIdempotencia, String actor) {
        throw new ExcepcionApi(CodigoErrorApi.SERVICIO_NO_DISPONIBLE, "La anulación fiscal remota no está implementada en este repositorio.");
    }

    default ResultadoAnulacionFacturaDto anularFactura(int idPedido, SolicitudAnularFacturaDto solicitud,
            String claveIdempotencia, String actor, AutorizadorOperacion autorizador) {
        if (autorizador != null) {
            autorizador.autorizarYFormatearMotivo();
        }
        return anularFactura(idPedido, solicitud, claveIdempotencia, actor);
    }
    default ArqueoCajaDto consultarArqueo(LocalDate fecha) {
        throw new ExcepcionApi(CodigoErrorApi.SERVICIO_NO_DISPONIBLE,"El arqueo remoto no está implementado.");
    }
    default ResultadoCierreCajaDto cerrarCaja(SolicitudCierreCajaDto solicitud,String claveIdempotencia,String actor) {
        throw new ExcepcionApi(CodigoErrorApi.SERVICIO_NO_DISPONIBLE,"El cierre remoto no está implementado.");
    }
}
