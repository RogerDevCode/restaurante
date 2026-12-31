package Modelo;

import com.restaurante.shared.dto.ResultadoReenvioComandaDto;
import com.restaurante.shared.dto.ResultadoReimpresionComandaDto;
import java.util.List;

/** Puerto de persistencia de pedidos, inyectable para probar el servicio sin MySQL. */
public interface PedidosRepositorio {
    default boolean soportaCobroFiscalRemoto() { return false; }
    default com.restaurante.shared.dto.ConfiguracionOperativaDto consultarConfiguracionOperativaRemota() {
        throw new UnsupportedOperationException("El repositorio no ofrece configuración remota.");
    }

    /** Ejecuta el cobro remoto si el repositorio ofrece el contrato fiscal backend. */
    default com.restaurante.shared.dto.ResultadoCobroDto cobrarFiscal(int idPedido, String clave,
            com.restaurante.shared.dto.SolicitudCobroDto solicitud) {
        throw new UnsupportedOperationException("El repositorio no ofrece cobro fiscal remoto.");
    }

    default com.restaurante.shared.dto.ResultadoAnulacionFacturaDto anularFacturaFiscal(int idPedido,
            int versionEsperada, String clave, String motivo) {
        throw new UnsupportedOperationException("El repositorio no ofrece anulación fiscal remota.");
    }

    default com.restaurante.shared.dto.ArqueoCajaDto consultarArqueoRemoto(java.time.LocalDate fecha) {
        throw new UnsupportedOperationException("El repositorio no ofrece arqueo remoto.");
    }

    default com.restaurante.shared.dto.ResultadoCierreCajaDto cerrarCajaRemoto(String clave,
            com.restaurante.shared.dto.SolicitudCierreCajaDto solicitud) {
        throw new UnsupportedOperationException("El repositorio no ofrece cierre remoto.");
    }

    int registrarPedidoCompleto(Pedidos pedido, List<DetallePedido> detalles);

    /** Registra el pedido y su primera marcha de cocina de forma atómica. */
    default ResultadoPedidoComanda registrarPedidoCompletoConMarcha(Pedidos pedido, List<DetallePedido> detalles) {
        return registrarPedidoCompletoConMarcha(pedido, detalles, true);
    }

    default ResultadoPedidoComanda registrarPedidoCompletoConMarcha(
            Pedidos pedido, List<DetallePedido> detalles, boolean imprimirComanda) {
        int idPedido = registrarPedidoCompleto(pedido, detalles);
        if (!imprimirComanda) return new ResultadoPedidoComanda(idPedido, true, null);
        List<MovimientoComanda> movimientos = detalles.stream()
                .map(d -> MovimientoComanda.desde(MovimientoComanda.Accion.PREPARAR, d, d.getCantidad()))
                .toList();
        return new ResultadoPedidoComanda(idPedido, true,
                new ComandaMarcha(0, idPedido, 1, ComandaMarcha.Tipo.INICIAL, movimientos));
    }

    /** Permite decidir si la impresión local ocurre en el cliente (modo remoto) sin cambiar el monolito. */
    default ResultadoPedidoComanda registrarPedidoCompletoConMarcha(
            Pedidos pedido, List<DetallePedido> detalles, boolean imprimirComanda, boolean imprimirEnCliente) {
        return registrarPedidoCompletoConMarcha(pedido, detalles, imprimirComanda);
    }

    /** Actualiza un pedido pendiente sobrescribiendo sus totales y detalles. */
    boolean actualizarPedidoCompleto(int idPedido, Pedidos pedidoModificado, List<DetallePedido> detallesNuevos);

    /** Actualiza el pedido y devuelve solo la marcha incremental persistida; null si no hubo movimiento de cocina. */
    default ResultadoPedidoComanda actualizarPedidoCompletoConMarcha(
            int idPedido, Pedidos pedidoModificado, List<DetallePedido> detallesNuevos) {
        return actualizarPedidoCompletoConMarcha(idPedido, pedidoModificado, detallesNuevos, true);
    }

    default ResultadoPedidoComanda actualizarPedidoCompletoConMarcha(
            int idPedido, Pedidos pedidoModificado, List<DetallePedido> detallesNuevos, boolean imprimirComanda) {
        if (!actualizarPedidoCompleto(idPedido, pedidoModificado, detallesNuevos)) {
            throw ErrorAplicacionException.validacion("No se pudo actualizar el pedido pendiente.");
        }
        return new ResultadoPedidoComanda(idPedido, true, null);
    }

    /** Permite decidir si la impresión local ocurre en el cliente (modo remoto) sin cambiar el monolito. */
    default ResultadoPedidoComanda actualizarPedidoCompletoConMarcha(
            int idPedido, Pedidos pedidoModificado, List<DetallePedido> detallesNuevos,
            boolean imprimirComanda, boolean imprimirEnCliente) {
        return actualizarPedidoCompletoConMarcha(idPedido, pedidoModificado, detallesNuevos, imprimirComanda);
    }

    /** Sobrecarga con contexto de autorización puntual de supervisor para retiros de ítems ya persistidos. */
    default ResultadoPedidoComanda actualizarPedidoCompletoConMarcha(
            int idPedido, Pedidos pedidoModificado, List<DetallePedido> detallesNuevos,
            boolean imprimirComanda, boolean imprimirEnCliente,
            Servicio.AutorizacionSupervisorContexto supervisor) {
        return actualizarPedidoCompletoConMarcha(idPedido, pedidoModificado, detallesNuevos,
                imprimirComanda, imprimirEnCliente);
    }

    /**
     * Retira el último ítem de una mesa abierta: emite marcha RETIRAR a cocina,
     * revierte stock controla_stock=1, anula la cuenta pendiente, libera satélites y audita.
     */
    default ResultadoPedidoComanda retirarUltimoItemYCancelarCuenta(
            int idPedido, String motivo, String usuario, boolean imprimirComanda,
            boolean imprimirEnCliente, Servicio.AutorizacionSupervisorContexto supervisor) {
        throw new UnsupportedOperationException("El retiro del último ítem no está implementado en este repositorio.");
    }

    /** Recupera una marcha exacta e inmutable para reimpresión. */
    default ComandaMarcha obtenerComandaMarcha(long idMarcha) {
        return null;
    }

    /** Devuelve las marchas imprimibles de un pedido ordenadas por secuencia. */
    default List<ComandaMarcha> listarComandasMarchas(int idPedido) {
        return List.of();
    }

    /**
     * Reimprime el incremento exacto de una marcha persistida (auditoría incluida).
     * En modo remoto la impresión la despacha el backend; en monolito, el DAO local.
     */
    default ResultadoReimpresionComandaDto reimprimirComanda(int idPedido, int secuencia, String actor) {
        throw ErrorAplicacionException.validacion(
                "La reimpresión de comandas no está disponible en este modo de operación.");
    }

    /**
     * Reenvía a cocina una comanda vigente como marcha nueva, sin tocar la cuenta ni el stock.
     * Anti-duplicado: solo la última marcha de cocina de un pedido PENDIENTE, una sola vez por origen.
     */
    default ResultadoReenvioComandaDto reenviarComanda(int idPedido, int secuencia, String actor) {
        throw ErrorAplicacionException.validacion(
                "El reenvío de comandas no está disponible en este modo de operación.");
    }

    /** Traslada atómicamente una cuenta pendiente a otra mesa libre (misma sala u otra). */
    default com.restaurante.shared.dto.ResultadoCambiarMesaDto cambiarMesa(
            int idPedido, com.restaurante.shared.dto.SolicitudCambiarMesaDto solicitud, String actor) {
        throw new UnsupportedOperationException("El cambio de mesa no está implementado en este repositorio.");
    }

    /** Fusiona atómicamente una cuenta pendiente (origen) dentro de otra cuenta pendiente (destino). */
    default com.restaurante.shared.dto.ResultadoUnirMesasDto unirMesas(
            int idPedidoOrigen, com.restaurante.shared.dto.SolicitudUnirMesasDto solicitud, String actor) {
        throw new UnsupportedOperationException("La unión de mesas no está implementada en este repositorio.");
    }

    /** Desvincula manualmente una mesa secundaria unida físicamente a otra cuenta abierta. */
    default com.restaurante.shared.dto.ResultadoDesvincularMesaDto desvincularMesaUnida(
            int idSala, int numMesa, String actor) {
        throw new UnsupportedOperationException("La desvinculación de mesas no está implementada en este repositorio.");
    }

    /** Anexa físicamente una mesa libre a una cuenta pendiente abierta (grupos grandes). */
    default com.restaurante.shared.dto.ResultadoAnexarMesaLibreDto anexarMesaLibre(
            int idPedidoPrincipal, com.restaurante.shared.dto.SolicitudAnexarMesaLibreDto solicitud, String actor) {
        throw new UnsupportedOperationException("Anexar mesa libre no está implementado en este repositorio.");
    }

    /** Devuelve todas las mesas secundarias anexadas físicamente a un pedido principal. */
    default java.util.List<com.restaurante.shared.dto.MesaUnidaDto> consultarAnexasDePedido(int idPedidoPrincipal) {
        return java.util.Collections.emptyList();
    }

    /** Consulta las mesas secundarias unidas físicamente activas en una sala (numMesa -> vínculo). */
    default java.util.Map<Integer, com.restaurante.shared.dto.MesaUnidaDto> consultarMesasUnidasEnSala(int idSala) {
        return java.util.Collections.emptyMap();
    }

    /** Marca una mesa pendiente por limpiar como lista (libre) de forma idempotente. */
    default boolean marcarMesaLista(int idSala, int numMesa, String actor) {
        return false;
    }

    /** Devuelve los números de mesa actualmente marcados como "Por limpiar" en la sala indicada. */
    default java.util.Set<Integer> consultarMesasPorLimpiarEnSala(int idSala) {
        return java.util.Collections.emptySet();
    }

    /** Persiste la marca de primera pre-factura emitida para el pedido y devuelve su epochMs. */
    default long marcarPreFacturaPersistida(int idPedido) {
        return System.currentTimeMillis();
    }

    /** Devuelve mapa {@code idPedido -> epochMs} de pre-facturas activas persistidas. */
    default java.util.Map<Integer, Long> consultarPreFacturasActivas() {
        return java.util.Collections.emptyMap();
    }

    /** Guarda o elimina (si vacío) el alias corto de grupo de una cuenta pendiente. */
    default String actualizarAliasPedido(int idPedido, String alias, String actor) {
        return "";
    }

    /** Devuelve mapa {@code idPedido -> aliasGrupo} de los alias activos. */
    default java.util.Map<Integer, String> consultarAliasActivos() {
        return java.util.Collections.emptyMap();
    }

    /** Transfiere ítems seleccionados (parcial o totalmente) de una cuenta pendiente a otra. */
    default com.restaurante.shared.dto.ResultadoTransferirItemsDto transferirItems(
            int idPedidoOrigen, com.restaurante.shared.dto.SolicitudTransferirItemsDto solicitud, String actor) {
        throw new UnsupportedOperationException("La transferencia de ítems no está implementada en este repositorio.");
    }

    /** Divide una cuenta pendiente separando ítems seleccionados en una nueva cuenta independiente o mesa libre. */
    default com.restaurante.shared.dto.ResultadoDividirCuentaDto dividirCuenta(
            int idPedidoOrigen, com.restaurante.shared.dto.SolicitudDividirCuentaDto solicitud, String actor) {
        throw new UnsupportedOperationException("La división de cuenta no está implementada en este repositorio.");
    }

    /** Reasigna el mesonero responsable de una mesa pendiente sin alterar consumo ni stock. */
    default com.restaurante.shared.dto.ResultadoReasignarMesoneroDto reasignarMesonero(
            int idPedido, com.restaurante.shared.dto.SolicitudReasignarMesoneroDto solicitud, String actor) {
        throw new UnsupportedOperationException("La reasignación de mesonero no está implementada en este repositorio.");
    }

    /** Devuelve el identificador pendiente de una mesa o cero cuando no tiene pedido abierto. */
    int verificarStado(int mesa, int idSala);

    /** Consulta un pedido existente; falla si el identificador no existe. */
    Pedidos verPedido(int idPedido);

    /** Devuelve los detalles guardados de un pedido. */
    List<DetallePedido> verPedidoDetalle(int idPedido);

    /** Consulta los detalles que se muestran al finalizar un pedido. */
    List<DetallePedido> finalizarPedido(int idPedido);

    /** Marca como finalizado un pedido existente. */
    boolean actualizarEstado(int idPedido);

    /** Marca como finalizado un pedido asociándolo a los datos del cliente. */
    default boolean actualizarEstadoConCliente(int idPedido, String clienteNombre, String clienteDocumento) {
        return actualizarEstadoConCliente(idPedido, clienteNombre, clienteDocumento, "EFECTIVO");
    }

    /** Marca como finalizado un pedido asociándolo a los datos del cliente y método de pago. */
    default boolean actualizarEstadoConCliente(int idPedido, String clienteNombre, String clienteDocumento, String metodoPago) {
        return actualizarEstado(idPedido);
    }

    /** Finaliza el pedido y registra la parte cobrada en efectivo en cada moneda (requerida para MIXTO). */
    default boolean actualizarEstadoConCliente(int idPedido, String clienteNombre, String clienteDocumento,
            String metodoPago, java.math.BigDecimal efectivoBs, java.math.BigDecimal efectivoUsd) {
        return actualizarEstadoConCliente(idPedido, clienteNombre, clienteDocumento, metodoPago);
    }

    /** Finaliza el pedido guardando cada medio de un pago MIXTO. */
    default boolean actualizarEstadoConCliente(int idPedido, String clienteNombre, String clienteDocumento,
            String metodoPago, java.util.List<PagoPedido> pagos) {
        return actualizarEstadoConCliente(idPedido, clienteNombre, clienteDocumento, metodoPago);
    }

    /** Devuelve el historial de pedidos ordenado por fecha descendente. */
    List<Pedidos> listarPedidos();

    /** Devuelve la cantidad de mesas ocupadas (con pedidos pendientes) agrupadas por id de sala. */
    default java.util.Map<Integer, Integer> contarMesasOcupadasPorSala() {
        return java.util.Collections.emptyMap();
    }

    /** Devuelve un mapa de numeroMesa -> mesoneroNombre (o ID) de los pedidos pendientes en una sala. */
    default java.util.Map<Integer, String> consultarMesonerosMesasPendientes(int idSala) {
        return java.util.Collections.emptyMap();
    }

    /** Registro con el detalle resumido de una mesa con pedido pendiente. */
    record InfoMesaResumen(
            int numMesa,
            int idPedido,
            String mesoneroNombre,
            java.math.BigDecimal totalUsd,
            java.math.BigDecimal totalBs,
            String fechaTexto
    ) {}

    /** Devuelve el detalle consolidado (id pedido, mesonero, totales, tiempo) de las mesas ocupadas en una sala. */
    default java.util.Map<Integer, InfoMesaResumen> consultarDetalleMesasPendientes(int idSala) {
        return java.util.Collections.emptyMap();
    }

    /** Purga pedidos finalizados anteriores a la cantidad de meses especificada. Retorna la cantidad eliminada. */
    default int purgarPedidosFinalizados(int mesesAnteriores) {
        return 0;
    }

    /** Marca como anulado un pedido existente. */
    default boolean anularPedido(int idPedido) {
        return false;
    }

    default boolean actualizarEstadoConCliente(int idPedido, String clienteNombre, String clienteDocumento,
            String metodoPago, List<PagoPedido> pagos, String motivoCortesia,
            Servicio.AutorizacionSupervisorContexto supervisor) {
        return actualizarEstadoConCliente(idPedido, clienteNombre, clienteDocumento, metodoPago, pagos);
    }

    default boolean actualizarEstadoConCliente(int idPedido, String clienteNombre, String clienteDocumento,
            String metodoPago, List<PagoPedido> pagos, String motivoCortesia,
            java.math.BigDecimal tasaSecundariaAplicada, Servicio.AutorizacionSupervisorContexto supervisor) {
        return actualizarEstadoConCliente(idPedido, clienteNombre, clienteDocumento, metodoPago, pagos,
                motivoCortesia, supervisor);
    }

    default com.restaurante.shared.dto.ResultadoCobroDto cobrarFiscal(int idPedido, String claveIdempotencia,
            com.restaurante.shared.dto.SolicitudCobroDto solicitud,
            Servicio.AutorizacionSupervisorContexto supervisor) {
        return cobrarFiscal(idPedido, claveIdempotencia, solicitud);
    }

    /** Marca como anulado un pedido existente y registra su auditoría de forma atómica. */
    default boolean anularPedidoConAuditoria(int idPedido, String motivo, String usuario) {
        return anularPedido(idPedido);
    }

    default boolean anularPedidoConAuditoria(int idPedido, String motivo, String usuario,
            Servicio.AutorizacionSupervisorContexto supervisor) {
        return anularPedidoConAuditoria(idPedido, motivo, usuario);
    }

    /**
     * Anula una factura cobrada registrando formalmente la reversión contable/contra-asientos
     * de los pagos existentes en la misma transacción y marcando el pedido como ANULADO.
     */
    default boolean anularFacturaCobradaConDevolucion(int idPedido, String motivo, String usuario) {
        return false;
    }

    default boolean anularFacturaCobradaConDevolucion(int idPedido, String motivo, String usuario,
            Servicio.AutorizacionSupervisorContexto supervisor) {
        return anularFacturaCobradaConDevolucion(idPedido, motivo, usuario);
    }

    default com.restaurante.shared.dto.ResultadoAnulacionFacturaDto anularFacturaFiscal(int idPedido,
            int versionEsperada, String claveIdempotencia, String motivo,
            Servicio.AutorizacionSupervisorContexto supervisor) {
        return anularFacturaFiscal(idPedido, versionEsperada, claveIdempotencia, motivo);
    }

    /**
     * Anula de forma atómica todas las cuentas o pedidos en estado PENDIENTE correspondientes
     * a una fecha específica, liberando las mesas y registrando auditoría para cada uno.
     *
     * @param fecha   fecha de los pedidos a depurar/anular
     * @param motivo  justificación de la anulación masiva
     * @param usuario operador responsable
     * @return cantidad de pedidos efectivamente anulados
     */
    default int anularPedidosPendientesPorFecha(java.time.LocalDate fecha, String motivo, String usuario) {
        return 0;
    }

    /**
     * Cierra el servicio de la mesa congelando su cotización (Task 7).
     * @param idPedido identificador del pedido
     * @param versionEsperada versión de cotización esperada (o 0 si no se valida versión previa)
     * @return true si se cerró o ya estaba cerrada en esa versión (idempotente)
     */
    default boolean cerrarMesa(int idPedido, int versionEsperada) {
        return false;
    }

    default boolean cerrarMesa(int idPedido) {
        return cerrarMesa(idPedido, 0);
    }

    /**
     * Devuelve el resumen de conciliación financiera de una mesa cerrada o abierta (Task 7).
     */
    default ResumenConciliacionPedido resumenConciliacion(int idPedido) {
        return null;
    }

    /**
     * Acción de emergencia (P2-C): congela el precio de una línea de pedido abierto cuyo producto
     * ya no existe en el catálogo para excluirla del recálculo por tasa o catálogo.
     */
    default boolean congelarLinea(int idDetalle, String motivo, String actor, String idempotencyKey) {
        return false;
    }
}

