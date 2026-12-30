package Servicio;

import Modelo.DetallePedido;
import Modelo.ErrorAplicacionException;
import Modelo.Pedidos;
import Modelo.PedidosRepositorio;
import com.restaurante.shared.dto.ResultadoReenvioComandaDto;
import com.restaurante.shared.dto.ResultadoReimpresionComandaDto;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/** Reglas de aplicación para registrar un pedido completo. */
public final class PedidoServicio {
    private final PedidosRepositorio repositorio;
    private final PoliticaAcceso politica;

    public PedidoServicio(PedidosRepositorio repositorio) {
        this(repositorio, new PoliticaAcceso(new Modelo.Usuario(0, "Sistema", "admin", "admin", RolesSistema.ADMINISTRADOR)));
    }

    public PedidoServicio(PedidosRepositorio repositorio, PoliticaAcceso politica) {
        if (repositorio == null || politica == null) {
            throw ErrorAplicacionException.validacion("El repositorio y la política de pedidos son obligatorios.");
        }
        this.repositorio = repositorio;
        this.politica = politica;
    }

    public int registrarPedidoCompleto(Pedidos pedido, List<DetallePedido> detalles) {
        exigir(PoliticaAcceso.Accion.REGISTRAR_PEDIDOS);
        validar(pedido, detalles);
        return repositorio.registrarPedidoCompleto(pedido, detalles);
    }

    public Modelo.ResultadoPedidoComanda registrarPedidoCompletoConMarcha(Pedidos pedido, List<DetallePedido> detalles) {
        return registrarPedidoCompletoConMarcha(pedido, detalles, true);
    }

    public Modelo.ResultadoPedidoComanda registrarPedidoCompletoConMarcha(
            Pedidos pedido, List<DetallePedido> detalles, boolean imprimirComanda) {
        return registrarPedidoCompletoConMarcha(pedido, detalles, imprimirComanda, false);
    }

    public Modelo.ResultadoPedidoComanda registrarPedidoCompletoConMarcha(
            Pedidos pedido, List<DetallePedido> detalles, boolean imprimirComanda, boolean imprimirEnCliente) {
        exigir(PoliticaAcceso.Accion.REGISTRAR_PEDIDOS);
        validar(pedido, detalles);
        return repositorio.registrarPedidoCompletoConMarcha(
                pedido, detalles, imprimirComanda, imprimirEnCliente);
    }

    public boolean actualizarPedidoCompleto(int idPedido, Pedidos pedido, List<DetallePedido> detalles) {
        exigir(PoliticaAcceso.Accion.EDITAR_PEDIDOS_ABIERTOS);
        validar(pedido, detalles);
        return repositorio.actualizarPedidoCompleto(idPedido, pedido, detalles);
    }

    public Modelo.ResultadoPedidoComanda actualizarPedidoCompletoConMarcha(
            int idPedido, Pedidos pedido, List<DetallePedido> detalles) {
        return actualizarPedidoCompletoConMarcha(idPedido, pedido, detalles, true);
    }

    public Modelo.ResultadoPedidoComanda actualizarPedidoCompletoConMarcha(
            int idPedido, Pedidos pedido, List<DetallePedido> detalles, boolean imprimirComanda) {
        return actualizarPedidoCompletoConMarcha(idPedido, pedido, detalles, imprimirComanda, false);
    }

    public Modelo.ResultadoPedidoComanda actualizarPedidoCompletoConMarcha(
            int idPedido, Pedidos pedido, List<DetallePedido> detalles, boolean imprimirComanda,
            boolean imprimirEnCliente) {
        exigir(PoliticaAcceso.Accion.EDITAR_PEDIDOS_ABIERTOS);
        validar(pedido, detalles);
        return repositorio.actualizarPedidoCompletoConMarcha(
                idPedido, pedido, detalles, imprimirComanda, imprimirEnCliente);
    }

    public Modelo.ResultadoPedidoComanda actualizarPedidoCompletoConMarcha(
            int idPedido, Pedidos pedido, List<DetallePedido> detalles, boolean imprimirComanda,
            boolean imprimirEnCliente, AutorizacionSupervisorContexto supervisor) {
        boolean tieneSupervisor = supervisor != null && supervisor.tieneSupervisor();
        if (!tieneSupervisor) {
            exigir(PoliticaAcceso.Accion.EDITAR_PEDIDOS_ABIERTOS);
        } else if (!politica.permite(PoliticaAcceso.Accion.EDITAR_PEDIDOS_ABIERTOS)
                && !politica.permite(PoliticaAcceso.Accion.COBRAR_PEDIDOS)
                && !politica.permite(PoliticaAcceso.Accion.OPERAR_MESAS)) {
            throw ErrorAplicacionException.validacion("Tu rol no permite operar comandas de mesa.");
        }
        validar(pedido, detalles);
        return repositorio.actualizarPedidoCompletoConMarcha(
                idPedido, pedido, detalles, imprimirComanda, imprimirEnCliente, supervisor);
    }

    public Modelo.ResultadoPedidoComanda retirarUltimoItemYCancelarCuenta(
            int idPedido, String motivo, String usuario, boolean imprimirComanda,
            boolean imprimirEnCliente, AutorizacionSupervisorContexto supervisor) {
        boolean tieneSupervisor = supervisor != null && supervisor.tieneSupervisor();
        if (!tieneSupervisor) {
            exigir(PoliticaAcceso.Accion.CANCELAR_CUENTA_PENDIENTE);
        }
        if (idPedido <= 0) {
            throw ErrorAplicacionException.validacion("El identificador del pedido debe ser válido.");
        }
        if (motivo == null || motivo.isBlank()) {
            throw ErrorAplicacionException.validacion("Debe indicar el motivo del retiro del último ítem.");
        }
        String usr = (usuario != null && !usuario.isBlank()) ? usuario.trim() : "Sistema";
        return repositorio.retirarUltimoItemYCancelarCuenta(
                idPedido, motivo.trim(), usr, imprimirComanda, imprimirEnCliente, supervisor);
    }

    public Modelo.ComandaMarcha obtenerComandaMarcha(long idMarcha) {
        exigir(PoliticaAcceso.Accion.CONSULTAR_HISTORIAL);
        if (idMarcha <= 0) throw ErrorAplicacionException.validacion("El identificador de marcha debe ser válido.");
        return repositorio.obtenerComandaMarcha(idMarcha);
    }

    public List<Modelo.ComandaMarcha> listarComandasMarchas(int idPedido) {
        exigir(PoliticaAcceso.Accion.CONSULTAR_HISTORIAL);
        if (idPedido <= 0) throw ErrorAplicacionException.validacion("El pedido debe ser válido para consultar sus marchas.");
        return repositorio.listarComandasMarchas(idPedido);
    }

    /** Reimprime el incremento exacto de una marcha ya enviada a cocina (con auditoría en el repositorio). */
    public ResultadoReimpresionComandaDto reimprimirComanda(int idPedido, int secuencia, String actor) {
        exigir(PoliticaAcceso.Accion.CONSULTAR_HISTORIAL);
        if (idPedido <= 0 || secuencia <= 0) {
            throw ErrorAplicacionException.validacion("El pedido y la comanda deben ser válidos para reimprimir.");
        }
        return repositorio.reimprimirComanda(idPedido, secuencia, actor);
    }

    /** Reenvía a cocina una comanda vigente como marcha nueva; el repositorio aplica el anti-duplicado. */
    public ResultadoReenvioComandaDto reenviarComanda(int idPedido, int secuencia, String actor) {
        exigir(PoliticaAcceso.Accion.REGISTRAR_PEDIDOS);
        if (idPedido <= 0 || secuencia <= 0) {
            throw ErrorAplicacionException.validacion("El pedido y la comanda deben ser válidos para reenviar.");
        }
        return repositorio.reenviarComanda(idPedido, secuencia, actor);
    }

    public boolean cerrarMesa(int idPedido, int versionEsperada) {
        exigir(PoliticaAcceso.Accion.COBRAR_PEDIDOS);
        return repositorio.cerrarMesa(idPedido, versionEsperada);
    }

    public boolean cerrarMesa(int idPedido) {
        exigir(PoliticaAcceso.Accion.COBRAR_PEDIDOS);
        return repositorio.cerrarMesa(idPedido, 0);
    }

    public Modelo.ResumenConciliacionPedido resumenConciliacion(int idPedido) {
        exigir(PoliticaAcceso.Accion.COBRAR_PEDIDOS);
        return repositorio.resumenConciliacion(idPedido);
    }

    public com.restaurante.shared.dto.ResultadoCambiarMesaDto cambiarMesa(
            int idPedido, com.restaurante.shared.dto.SolicitudCambiarMesaDto solicitud, String actor) {
        exigir(PoliticaAcceso.Accion.OPERAR_MESAS);
        if (idPedido <= 0) {
            throw ErrorAplicacionException.validacion("El identificador del pedido debe ser positivo.");
        }
        if (solicitud == null) {
            throw ErrorAplicacionException.validacion("La solicitud de cambio de mesa es obligatoria.");
        }
        String usr = (actor != null && !actor.isBlank()) ? actor.trim() : "Sistema";
        return repositorio.cambiarMesa(idPedido, solicitud, usr);
    }

    public com.restaurante.shared.dto.ResultadoUnirMesasDto unirMesas(
            int idPedidoOrigen, com.restaurante.shared.dto.SolicitudUnirMesasDto solicitud, String actor) {
        exigir(PoliticaAcceso.Accion.OPERAR_MESAS);
        if (idPedidoOrigen <= 0 || solicitud == null || idPedidoOrigen == solicitud.idPedidoDestino()) {
            throw ErrorAplicacionException.validacion("Los pedidos origen y destino deben ser válidos y distintos.");
        }
        String usr = (actor != null && !actor.isBlank()) ? actor.trim() : "Sistema";
        return repositorio.unirMesas(idPedidoOrigen, solicitud, usr);
    }

    public com.restaurante.shared.dto.ResultadoDesvincularMesaDto desvincularMesaUnida(
            int idSala, int numMesa, String actor) {
        exigir(PoliticaAcceso.Accion.OPERAR_MESAS);
        if (idSala <= 0 || numMesa <= 0) {
            throw ErrorAplicacionException.validacion("La sala y el número de mesa deben ser positivos.");
        }
        String usr = (actor != null && !actor.isBlank()) ? actor.trim() : "Sistema";
        return repositorio.desvincularMesaUnida(idSala, numMesa, usr);
    }

    public java.util.Map<Integer, com.restaurante.shared.dto.MesaUnidaDto> consultarMesasUnidasEnSala(int idSala) {
        return repositorio.consultarMesasUnidasEnSala(idSala);
    }

    public com.restaurante.shared.dto.ResultadoAnexarMesaLibreDto anexarMesaLibre(
            int idPedidoPrincipal, com.restaurante.shared.dto.SolicitudAnexarMesaLibreDto solicitud, String actor) {
        exigir(PoliticaAcceso.Accion.OPERAR_MESAS);
        if (idPedidoPrincipal <= 0 || solicitud == null) {
            throw ErrorAplicacionException.validacion("El pedido principal y la mesa a anexar son obligatorios.");
        }
        String usr = (actor != null && !actor.isBlank()) ? actor.trim() : "Sistema";
        return repositorio.anexarMesaLibre(idPedidoPrincipal, solicitud, usr);
    }

    public java.util.List<com.restaurante.shared.dto.MesaUnidaDto> consultarAnexasDePedido(int idPedidoPrincipal) {
        return repositorio.consultarAnexasDePedido(idPedidoPrincipal);
    }

    public boolean marcarMesaLista(int idSala, int numMesa, String actor) {
        if (!politica.permite(PoliticaAcceso.Accion.OPERAR_MESAS)
                && !politica.permite(PoliticaAcceso.Accion.REGISTRAR_PEDIDOS)) {
            exigir(PoliticaAcceso.Accion.OPERAR_MESAS);
        }
        if (idSala <= 0 || numMesa <= 0) {
            throw ErrorAplicacionException.validacion("La sala y el número de mesa deben ser positivos.");
        }
        String usr = (actor != null && !actor.isBlank()) ? actor.trim() : "Sistema";
        return repositorio.marcarMesaLista(idSala, numMesa, usr);
    }

    public java.util.Set<Integer> consultarMesasPorLimpiarEnSala(int idSala) {
        return repositorio.consultarMesasPorLimpiarEnSala(idSala);
    }

    public long marcarPreFacturaPersistida(int idPedido) {
        if (idPedido <= 0) return 0L;
        long ts = repositorio.marcarPreFacturaPersistida(idPedido);
        ServicioMesa.marcarPreFactura(idPedido);
        return ts;
    }

    public java.util.Map<Integer, Long> consultarPreFacturasActivas() {
        return repositorio.consultarPreFacturasActivas();
    }

    public String actualizarAliasPedido(int idPedido, String alias, String actor) {
        if (!politica.permite(PoliticaAcceso.Accion.OPERAR_MESAS)
                && !politica.permite(PoliticaAcceso.Accion.REGISTRAR_PEDIDOS)) {
            exigir(PoliticaAcceso.Accion.OPERAR_MESAS);
        }
        if (idPedido <= 0) {
            throw ErrorAplicacionException.validacion("El pedido debe ser válido.");
        }
        String limpio;
        try {
            limpio = com.restaurante.shared.catalogo.AliasMesaSanitizador.validarYNormalizar(alias);
        } catch (com.restaurante.shared.error.ExcepcionApi ex) {
            throw ErrorAplicacionException.validacion(ex.getMessage());
        }
        String usr = (actor != null && !actor.isBlank()) ? actor.trim() : "Sistema";
        return repositorio.actualizarAliasPedido(idPedido, limpio, usr);
    }

    public java.util.Map<Integer, String> consultarAliasActivos() {
        return repositorio.consultarAliasActivos();
    }

    public com.restaurante.shared.dto.ResultadoTransferirItemsDto transferirItems(
            int idPedidoOrigen, com.restaurante.shared.dto.SolicitudTransferirItemsDto solicitud, String actor) {
        exigir(PoliticaAcceso.Accion.OPERAR_MESAS);
        if (idPedidoOrigen <= 0 || solicitud == null || idPedidoOrigen == solicitud.idPedidoDestino()) {
            throw ErrorAplicacionException.validacion("Los pedidos origen y destino deben ser válidos y distintos.");
        }
        String usr = (actor != null && !actor.isBlank()) ? actor.trim() : "Sistema";
        return repositorio.transferirItems(idPedidoOrigen, solicitud, usr);
    }

    public com.restaurante.shared.dto.ResultadoDividirCuentaDto dividirCuenta(
            int idPedidoOrigen, com.restaurante.shared.dto.SolicitudDividirCuentaDto solicitud, String actor) {
        exigir(PoliticaAcceso.Accion.OPERAR_MESAS);
        if (idPedidoOrigen <= 0 || solicitud == null) {
            throw ErrorAplicacionException.validacion("El pedido origen y la solicitud son obligatorios.");
        }
        String usr = (actor != null && !actor.isBlank()) ? actor.trim() : "Sistema";
        return repositorio.dividirCuenta(idPedidoOrigen, solicitud, usr);
    }

    public com.restaurante.shared.dto.ResultadoReasignarMesoneroDto reasignarMesonero(
            int idPedido, com.restaurante.shared.dto.SolicitudReasignarMesoneroDto solicitud, String actor) {
        exigir(PoliticaAcceso.Accion.OPERAR_MESAS);
        if (idPedido <= 0 || solicitud == null) {
            throw ErrorAplicacionException.validacion("El pedido y la solicitud son obligatorios.");
        }
        String usr = (actor != null && !actor.isBlank()) ? actor.trim() : "Sistema";
        return repositorio.reasignarMesonero(idPedido, solicitud, usr);
    }

    private void exigir(PoliticaAcceso.Accion accion) {
        if (!politica.permite(accion)) {
            throw ErrorAplicacionException.validacion("Tu rol no permite realizar esta acción.");
        }
    }

    private void validar(Pedidos pedido, List<DetallePedido> detalles) {
        if (pedido == null) {
            throw ErrorAplicacionException.validacion("El pedido es obligatorio.");
        }
        boolean rapido = pedido.esPedidoRapido();
        if ((!rapido && (pedido.getId_sala() <= 0 || pedido.getNum_mesa() <= 0))
                || (rapido && (pedido.getId_sala() != 0 || pedido.getNum_mesa() != 0))) {
            throw ErrorAplicacionException.validacion("La sala y el número de mesa deben ser válidos.");
        }
        if (pedido.getUsuario() == null || pedido.getUsuario().trim().isEmpty()) {
            throw ErrorAplicacionException.validacion("El usuario que registra el pedido es obligatorio.");
        }
        if (pedido.getIvaPorcentaje() == null || pedido.getIvaPorcentaje().compareTo(BigDecimal.ZERO) < 0) {
            throw ErrorAplicacionException.validacion("El pedido debe tener un porcentaje de IVA válido mayor o igual a cero.");
        }
        validarImporte(pedido.getTotalDecimal(), "El total del pedido");
        if (detalles == null || detalles.isEmpty()) {
            throw ErrorAplicacionException.validacion("El pedido debe incluir al menos un detalle.");
        }
        for (DetallePedido detalle : detalles) {
            if (detalle == null) {
                throw ErrorAplicacionException.validacion("El pedido contiene un detalle vacío.");
            }
            if (detalle.getNombre() == null || detalle.getNombre().trim().isEmpty()) {
                throw ErrorAplicacionException.validacion("Cada detalle debe incluir el nombre del plato.");
            }
            if (detalle.getCantidad() <= 0) {
                throw ErrorAplicacionException.validacion("La cantidad de cada plato debe ser mayor que cero.");
            }
            validarImporte(detalle.getPrecioDecimal(), "El precio de cada plato");

            if (detalle.getMonedaBase() == null || detalle.getMonedaBase().trim().isEmpty()) {
                throw ErrorAplicacionException.validacion("El producto '" + detalle.getNombre() + "' debe tener asignada su moneda base (USD o VES).");
            }
            if (detalle.getAplicaIva() == null) {
                throw ErrorAplicacionException.validacion("El producto '" + detalle.getNombre() + "' debe indicar si aplica IVA o es exento (fiscalidad incompleta).");
            }
            if (detalle.getPrecioIncluyeIva() == null) {
                throw ErrorAplicacionException.validacion("El producto '" + detalle.getNombre() + "' debe indicar si el precio incluye IVA.");
            }
            if (detalle.getIvaPorcentaje() == null) {
                detalle.setIvaPorcentaje(Boolean.TRUE.equals(detalle.getAplicaIva())
                        ? pedido.getIvaPorcentaje()
                        : BigDecimal.ZERO.setScale(2));
            }
        }

        BigDecimal tasa = pedido.getTasaCambio();
        if (tasa == null || tasa.signum() <= 0) {
            throw ErrorAplicacionException.validacion("El pedido debe tener una tasa de cambio válida mayor a cero.");
        }

        CalculoMonetarioPedido.CalculoPedido resultado = CalculoMonetarioPedido.calcularPedido(detalles, tasa);

        BigDecimal subtotalEsperado = resultado.subtotalUsd();
        BigDecimal ivaEsperado = resultado.ivaUsd();
        BigDecimal totalEsperadoExacto = resultado.totalUsd();

        if (pedido.getSubtotal() != null && pedido.getSubtotal().setScale(2, RoundingMode.HALF_UP).compareTo(subtotalEsperado) != 0) {
            throw ErrorAplicacionException.validacion("El subtotal del pedido no coincide con sus detalles.");
        }

        if (pedido.getIvaMonto() != null) {
            BigDecimal ivaMonto = pedido.getIvaMonto().setScale(2, RoundingMode.HALF_UP);
            if (ivaMonto.compareTo(ivaEsperado) != 0) {
                throw ErrorAplicacionException.validacion("El monto del IVA no coincide con la condición fiscal de los detalles.");
            }
        }

        BigDecimal totalPedido = pedido.getTotalDecimal().setScale(2, RoundingMode.HALF_UP);
        if (totalPedido.compareTo(totalEsperadoExacto) != 0) {
            throw ErrorAplicacionException.validacion("El total del pedido no coincide con sus detalles.");
        }
    }

    private void validarImporte(BigDecimal importe, String nombreCampo) {
        if (importe == null || importe.signum() <= 0 || importe.scale() > 2
                || importe.precision() - importe.scale() > 8) {
            throw ErrorAplicacionException.validacion(
                    nombreCampo + " debe ser positivo y caber en DECIMAL(10,2).");
        }
    }

    public boolean congelarLinea(int idDetalle, String motivo, String actor, String idempotencyKey) {
        return repositorio.congelarLinea(idDetalle, motivo, actor, idempotencyKey);
    }
}

