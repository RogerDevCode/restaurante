package Controlador;

import Modelo.DetallePedido;
import Modelo.ErrorAplicacionException;
import Modelo.Pedidos;
import Servicio.PedidoPdfServicio;
import Servicio.PedidoServicio;
import Servicio.PoliticaAcceso;
import Servicio.ConsultaPedidosServicio;
import com.restaurante.shared.dto.ResultadoReenvioComandaDto;
import com.restaurante.shared.dto.ResultadoReimpresionComandaDto;
import java.util.List;
import java.util.Map;

/** Coordina desde la vista el caso de uso de registro completo de pedidos. */
public final class PedidosControlador {
    private final PedidoServicio servicio;
    private final PedidoPdfServicio servicioPdf;
    private final PoliticaAcceso politicaAcceso;
    private final ConsultaPedidosServicio consultas;
    private final Servicio.CierreCajaServicio cierreServicio;

    public PedidosControlador(PedidoServicio servicio, PedidoPdfServicio servicioPdf,
            PoliticaAcceso politicaAcceso, ConsultaPedidosServicio consultas) {
        this(servicio, servicioPdf, politicaAcceso, consultas, null);
    }

    public PedidosControlador(PedidoServicio servicio, PedidoPdfServicio servicioPdf,
            PoliticaAcceso politicaAcceso, ConsultaPedidosServicio consultas,
            Servicio.CierreCajaServicio cierreServicio) {
        if (servicio == null || servicioPdf == null || politicaAcceso == null || consultas == null) {
            throw ErrorAplicacionException.validacion(
                    "Los servicios, consultas y política de acceso de pedidos son obligatorios.");
        }
        this.servicio = servicio;
        this.servicioPdf = servicioPdf;
        this.politicaAcceso = politicaAcceso;
        this.consultas = consultas;
        this.cierreServicio = cierreServicio;
    }

    public Servicio.CierreCajaServicio getCierreServicio() {
        return cierreServicio;
    }

    public PoliticaAcceso getPoliticaAcceso() {
        return politicaAcceso;
    }

    public int registrarPedidoCompleto(Pedidos pedido, List<DetallePedido> detalles) {
        exigirPermiso(PoliticaAcceso.Accion.REGISTRAR_PEDIDOS);
        return servicio.registrarPedidoCompleto(pedido, detalles);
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
        exigirPermiso(PoliticaAcceso.Accion.REGISTRAR_PEDIDOS);
        return servicio.registrarPedidoCompletoConMarcha(
                pedido, detalles, imprimirComanda, imprimirEnCliente);
    }

    public boolean actualizarPedidoCompleto(int idPedido, Pedidos pedido, List<DetallePedido> detalles) {
        exigirPermiso(PoliticaAcceso.Accion.EDITAR_PEDIDOS_ABIERTOS);
        return servicio.actualizarPedidoCompleto(idPedido, pedido, detalles);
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
        exigirPermiso(PoliticaAcceso.Accion.EDITAR_PEDIDOS_ABIERTOS);
        return servicio.actualizarPedidoCompletoConMarcha(
                idPedido, pedido, detalles, imprimirComanda, imprimirEnCliente);
    }

    public Modelo.ResultadoPedidoComanda actualizarPedidoCompletoConMarcha(
            int idPedido, Pedidos pedido, List<DetallePedido> detalles, boolean imprimirComanda,
            boolean imprimirEnCliente, Servicio.AutorizacionSupervisorContexto supervisor) {
        if (supervisor == null || !supervisor.tieneSupervisor()) {
            exigirPermiso(PoliticaAcceso.Accion.EDITAR_PEDIDOS_ABIERTOS);
        }
        return servicio.actualizarPedidoCompletoConMarcha(
                idPedido, pedido, detalles, imprimirComanda, imprimirEnCliente, supervisor);
    }

    public Modelo.ResultadoPedidoComanda retirarUltimoItemYCancelarCuenta(
            int idPedido, String motivo, String usuario, boolean imprimirComanda,
            boolean imprimirEnCliente, Servicio.AutorizacionSupervisorContexto supervisor) {
        if (supervisor == null || !supervisor.tieneSupervisor()) {
            exigirPermiso(PoliticaAcceso.Accion.CANCELAR_CUENTA_PENDIENTE);
        }
        return servicio.retirarUltimoItemYCancelarCuenta(
                idPedido, motivo, usuario, imprimirComanda, imprimirEnCliente, supervisor);
    }

    public Modelo.ComandaMarcha obtenerComandaMarcha(long idMarcha) {
        exigirPermiso(PoliticaAcceso.Accion.CONSULTAR_HISTORIAL);
        return servicio.obtenerComandaMarcha(idMarcha);
    }

    public java.util.List<Modelo.ComandaMarcha> listarComandasMarchas(int idPedido) {
        exigirPermiso(PoliticaAcceso.Accion.CONSULTAR_HISTORIAL);
        return servicio.listarComandasMarchas(idPedido);
    }

    /** Reimprime el incremento exacto de una comanda ya enviada (la impresión la despacha el repositorio). */
    public ResultadoReimpresionComandaDto reimprimirComanda(int idPedido, int secuencia, String actor) {
        exigirPermiso(PoliticaAcceso.Accion.CONSULTAR_HISTORIAL);
        return servicio.reimprimirComanda(idPedido, secuencia, actor);
    }

    /** Reenvía a cocina una comanda vigente como marcha nueva, con anti-duplicado inteligente. */
    public ResultadoReenvioComandaDto reenviarComanda(int idPedido, int secuencia, String actor) {
        exigirPermiso(PoliticaAcceso.Accion.REGISTRAR_PEDIDOS);
        return servicio.reenviarComanda(idPedido, secuencia, actor);
    }

    public Modelo.ComandaMarcha solicitarReimpresionComanda(long idMarcha, String motivo, String usuario) {
        exigirPermiso(PoliticaAcceso.Accion.CONSULTAR_HISTORIAL);
        if (motivo == null || motivo.isBlank()) {
            throw ErrorAplicacionException.validacion("Debe indicar el motivo de la reimpresión de comanda.");
        }
        Modelo.ComandaMarcha marcha = servicio.obtenerComandaMarcha(idMarcha);
        if (marcha == null || marcha.tipo() == Modelo.ComandaMarcha.Tipo.BASE_LEGADA) {
            throw ErrorAplicacionException.validacion("La marcha solicitada no está disponible para reimpresión.");
        }
        String actor = usuario == null || usuario.isBlank() ? "Sistema" : usuario.trim();
        consultas.registrarAuditoria(marcha.idPedido(), "REIMPRESION_COMANDA",
                "Marcha #" + marcha.secuencia() + " (" + marcha.tipo() + "): " + motivo.trim(), actor);
        return marcha;
    }

    public boolean generarPdfPedido(int idPedido) {
        exigirPermiso(PoliticaAcceso.Accion.CONSULTAR_HISTORIAL);
        return servicioPdf.generar(idPedido);
    }

    public Servicio.ResultadoSalidaTicket generarPdfPedidoConResultado(int idPedido) {
        exigirPermiso(PoliticaAcceso.Accion.CONSULTAR_HISTORIAL);
        return servicioPdf.generarConResultado(idPedido);
    }

    public boolean reimprimirPdfPedido(int idPedido) {
        return reimprimirPdfPedido(idPedido, "Reimpresión de ticket solicitada", "Sistema");
    }

    public boolean reimprimirPdfPedido(int idPedido, String motivo, String usuario) {
        exigirPermiso(PoliticaAcceso.Accion.CONSULTAR_HISTORIAL);
        if (motivo == null || motivo.trim().isEmpty()) {
            throw ErrorAplicacionException.validacion("Debe indicar el motivo de la reimpresión.");
        }
        String usr = (usuario != null && !usuario.isBlank()) ? usuario.trim() : "Sistema";
        try {
            boolean ok = servicioPdf.reimprimir(idPedido);
            consultas.registrarAuditoria(idPedido, "REIMPRESION", motivo.trim(), usr);
            return ok;
        } catch (RuntimeException ex) {
            try {
                consultas.registrarAuditoria(idPedido, "REIMPRESION_FALLIDA", motivo.trim() + " [FALLO: " + ex.getMessage() + "]", usr);
            } catch (Exception ignored) {
            }
            throw ex;
        }
    }

    public Servicio.ResultadoSalidaTicket reimprimirPdfPedidoConResultado(int idPedido, String motivo, String usuario) {
        exigirPermiso(PoliticaAcceso.Accion.CONSULTAR_HISTORIAL);
        if (motivo == null || motivo.trim().isEmpty()) {
            throw ErrorAplicacionException.validacion("Debe indicar el motivo de la reimpresión.");
        }
        String usr = (usuario != null && !usuario.isBlank()) ? usuario.trim() : "Sistema";
        try {
            Servicio.ResultadoSalidaTicket resultado = servicioPdf.reimprimirConResultado(idPedido);
            consultas.registrarAuditoria(idPedido, "REIMPRESION", motivo.trim() + " [" + resultado.estado() + "]", usr);
            return resultado;
        } catch (RuntimeException ex) {
            try {
                consultas.registrarAuditoria(idPedido, "REIMPRESION_FALLIDA", motivo.trim() + " [FALLO: " + ex.getMessage() + "]", usr);
            } catch (Exception ignored) {
            }
            throw ex;
        }
    }

    public boolean anularPedido(int idPedido, String motivo, String usuario) {
        exigirPermiso(PoliticaAcceso.Accion.CANCELAR_CUENTA_PENDIENTE);
        return consultas.anular(idPedido, motivo, usuario);
    }

    public com.restaurante.shared.dto.ResultadoCambiarMesaDto cambiarMesa(
            int idPedido, int idSalaDestino, int numeroMesaDestino, int versionEsperada, String motivo, String usuario) {
        exigirPermiso(PoliticaAcceso.Accion.OPERAR_MESAS);
        var solicitud = new com.restaurante.shared.dto.SolicitudCambiarMesaDto(
                idSalaDestino, numeroMesaDestino, versionEsperada, motivo);
        return servicio.cambiarMesa(idPedido, solicitud, usuario);
    }

    public com.restaurante.shared.dto.ResultadoUnirMesasDto unirMesas(
            int idPedidoOrigen, int idPedidoDestino, int versionOrigen, int versionDestino, String motivo, String usuario) {
        return unirMesas(idPedidoOrigen, idPedidoDestino, versionOrigen, versionDestino, motivo, false, usuario);
    }

    public com.restaurante.shared.dto.ResultadoUnirMesasDto unirMesas(
            int idPedidoOrigen, int idPedidoDestino, int versionOrigen, int versionDestino,
            String motivo, boolean mantenerMesaOrigenOcupada, String usuario) {
        exigirPermiso(PoliticaAcceso.Accion.OPERAR_MESAS);
        var solicitud = new com.restaurante.shared.dto.SolicitudUnirMesasDto(
                idPedidoDestino, versionOrigen, versionDestino, motivo, mantenerMesaOrigenOcupada);
        return servicio.unirMesas(idPedidoOrigen, solicitud, usuario);
    }

    public com.restaurante.shared.dto.ResultadoDesvincularMesaDto desvincularMesaUnida(
            int idSala, int numMesa, String usuario) {
        exigirPermiso(PoliticaAcceso.Accion.OPERAR_MESAS);
        return servicio.desvincularMesaUnida(idSala, numMesa, usuario);
    }

    public java.util.Map<Integer, com.restaurante.shared.dto.MesaUnidaDto> consultarMesasUnidasEnSala(int idSala) {
        return servicio.consultarMesasUnidasEnSala(idSala);
    }

    public com.restaurante.shared.dto.ResultadoAnexarMesaLibreDto anexarMesaLibre(
            int idPedidoPrincipal, int idSalaSecundaria, int numMesaSecundaria, String motivo, String usuario) {
        exigirPermiso(PoliticaAcceso.Accion.OPERAR_MESAS);
        var solicitud = new com.restaurante.shared.dto.SolicitudAnexarMesaLibreDto(
                idSalaSecundaria, numMesaSecundaria, motivo);
        return servicio.anexarMesaLibre(idPedidoPrincipal, solicitud, usuario);
    }

    public java.util.List<com.restaurante.shared.dto.MesaUnidaDto> consultarAnexasDePedido(int idPedidoPrincipal) {
        return servicio.consultarAnexasDePedido(idPedidoPrincipal);
    }

    public boolean marcarMesaLista(int idSala, int numMesa, String usuario) {
        return servicio.marcarMesaLista(idSala, numMesa, usuario);
    }

    public java.util.Set<Integer> consultarMesasPorLimpiarEnSala(int idSala) {
        return servicio.consultarMesasPorLimpiarEnSala(idSala);
    }

    public long marcarPreFacturaPersistida(int idPedido) {
        return servicio.marcarPreFacturaPersistida(idPedido);
    }

    public java.util.Map<Integer, Long> consultarPreFacturasActivas() {
        return servicio.consultarPreFacturasActivas();
    }

    public String actualizarAliasPedido(int idPedido, String alias, String usuario) {
        return servicio.actualizarAliasPedido(idPedido, alias, usuario);
    }

    public java.util.Map<Integer, String> consultarAliasActivos() {
        return servicio.consultarAliasActivos();
    }

    public com.restaurante.shared.dto.ResultadoTransferirItemsDto transferirItems(
            int idPedidoOrigen, int idPedidoDestino, int versionOrigen, int versionDestino,
            List<com.restaurante.shared.dto.ItemTransferenciaDto> items, String motivo, String usuario) {
        exigirPermiso(PoliticaAcceso.Accion.OPERAR_MESAS);
        var solicitud = new com.restaurante.shared.dto.SolicitudTransferirItemsDto(
                idPedidoDestino, versionOrigen, versionDestino, items, motivo);
        return servicio.transferirItems(idPedidoOrigen, solicitud, usuario);
    }

    public com.restaurante.shared.dto.ResultadoDividirCuentaDto dividirCuenta(
            int idPedidoOrigen, int versionEsperada,
            List<com.restaurante.shared.dto.ItemTransferenciaDto> items,
            Integer idSalaDestino, Integer numeroMesaDestino, String motivo, String usuario) {
        exigirPermiso(PoliticaAcceso.Accion.OPERAR_MESAS);
        var solicitud = new com.restaurante.shared.dto.SolicitudDividirCuentaDto(
                versionEsperada, items, idSalaDestino, numeroMesaDestino, motivo);
        return servicio.dividirCuenta(idPedidoOrigen, solicitud, usuario);
    }

    public com.restaurante.shared.dto.ResultadoReasignarMesoneroDto reasignarMesonero(
            int idPedido, int idMesoneroDestino, int versionEsperada, String motivo, String usuario) {
        exigirPermiso(PoliticaAcceso.Accion.OPERAR_MESAS);
        var solicitud = new com.restaurante.shared.dto.SolicitudReasignarMesoneroDto(
                idMesoneroDestino, versionEsperada, motivo);
        return servicio.reasignarMesonero(idPedido, solicitud, usuario);
    }

    public boolean anularPedido(int idPedido, String motivo, String usuario,
            Servicio.AutorizacionSupervisorContexto supervisor) {
        if (supervisor == null || !supervisor.tieneSupervisor()) {
            exigirPermiso(PoliticaAcceso.Accion.CANCELAR_CUENTA_PENDIENTE);
        }
        return consultas.anular(idPedido, motivo, usuario, supervisor);
    }

    public boolean anularFacturaCobradaConDevolucion(int idPedido, String motivo, String usuario) {
        exigirPermiso(PoliticaAcceso.Accion.ANULAR_FACTURA_COBRADA);
        return consultas.anularFacturaCobradaConDevolucion(idPedido, motivo, usuario);
    }

    public boolean anularFacturaCobradaConDevolucion(int idPedido, String motivo, String usuario,
            Servicio.AutorizacionSupervisorContexto supervisor) {
        if (supervisor == null || !supervisor.tieneSupervisor()) {
            exigirPermiso(PoliticaAcceso.Accion.ANULAR_FACTURA_COBRADA);
        }
        return consultas.anularFacturaCobradaConDevolucion(idPedido, motivo, usuario, supervisor);
    }

    public int anularPedidosPendientesPorFecha(java.time.LocalDate fecha, String motivo, String usuario) {
        exigirPermiso(PoliticaAcceso.Accion.CANCELAR_CUENTA_PENDIENTE);
        return consultas.anularPedidosPendientesPorFecha(fecha, motivo, usuario);
    }

    public List<Modelo.AuditoriaPedido> obtenerAuditoriaPedido(int idPedido) {
        exigirPermiso(PoliticaAcceso.Accion.CONSULTAR_HISTORIAL);
        return consultas.obtenerAuditoriaPedido(idPedido);
    }

    public void previsualizarPdfPedido(int idPedido) {
        exigirPermiso(PoliticaAcceso.Accion.CONSULTAR_HISTORIAL);
        servicioPdf.previsualizar(idPedido);
    }

    public boolean emitirPreFactura(int idPedido) {
        exigirPermiso(PoliticaAcceso.Accion.CONSULTAR_PEDIDOS_PENDIENTES);
        boolean ok = servicioPdf.emitirPreFactura(idPedido);
        if (ok) {
            try { servicio.marcarPreFacturaPersistida(idPedido); } catch (RuntimeException ignored) {}
        }
        return ok;
    }

    public boolean emitirPreFactura(int idPedido, java.util.List<String> codigosAnexas, String aliasGrupo, int dividirEntrePersonas) {
        exigirPermiso(PoliticaAcceso.Accion.CONSULTAR_PEDIDOS_PENDIENTES);
        boolean ok = servicioPdf.emitirPreFactura(idPedido, codigosAnexas, aliasGrupo, dividirEntrePersonas);
        if (ok) {
            try { servicio.marcarPreFacturaPersistida(idPedido); } catch (RuntimeException ignored) {}
        }
        return ok;
    }

    public Servicio.CierreCajaServicio.ResultadoCierre imprimirCierreCaja(String fecha, Modelo.CierreCaja.TipoCierre tipo, String usuarioEmisor) {
        return imprimirCierreCaja(fecha, tipo, usuarioEmisor, null, null);
    }

    public Servicio.CierreCajaServicio.ResultadoCierre imprimirCierreCaja(String fecha, Modelo.CierreCaja.TipoCierre tipo, String usuarioEmisor, java.math.BigDecimal efBs, java.math.BigDecimal efUsd) {
        exigirPermiso(PoliticaAcceso.Accion.GESTIONAR_CIERRE_CAJA);
        if (cierreServicio == null) {
            throw new IllegalStateException("El servicio de cierre de caja no está configurado.");
        }
        return cierreServicio.imprimirCierre(fecha, tipo, usuarioEmisor, efBs, efUsd);
    }

    public Servicio.CierreCajaServicio.ResultadoCierre previsualizarCierreCaja(String fecha, Modelo.CierreCaja.TipoCierre tipo, String usuarioEmisor) {
        return previsualizarCierreCaja(fecha, tipo, usuarioEmisor, null, null);
    }

    public Servicio.CierreCajaServicio.ResultadoCierre previsualizarCierreCaja(String fecha, Modelo.CierreCaja.TipoCierre tipo, String usuarioEmisor, java.math.BigDecimal efBs, java.math.BigDecimal efUsd) {
        exigirPermiso(PoliticaAcceso.Accion.GESTIONAR_CIERRE_CAJA);
        if (cierreServicio == null) {
            throw new IllegalStateException("El servicio de cierre de caja no está configurado.");
        }
        return cierreServicio.previsualizarCierre(fecha, tipo, usuarioEmisor, efBs, efUsd);
    }

    public int buscarPedidoPendiente(int mesa, int idSala) {
        return consultas.buscarPedidoPendiente(mesa, idSala);
    }

    public java.util.Map<Integer, Modelo.PedidosRepositorio.InfoMesaResumen> consultarDetalleMesasPendientes(int idSala) {
        return consultas.consultarDetalleMesasPendientes(idSala);
    }

    public List<Pedidos> listarPedidos() {
        return consultas.listarHistorial();
    }

    public Pedidos verPedido(int idPedido) {
        return consultas.obtenerPedido(idPedido);
    }

    public Pedidos verPedidoDesdeHistorial(int idPedido) {
        return consultas.obtenerPedidoParaHistorial(idPedido);
    }

    public List<DetallePedido> verPedidoDetalle(int idPedido) {
        return consultas.obtenerDetalles(idPedido);
    }

    public boolean finalizarPedido(int idPedido) {
        exigirPermiso(PoliticaAcceso.Accion.COBRAR_PEDIDOS);
        return consultas.finalizar(idPedido);
    }

    public boolean finalizarPedidoConCliente(int idPedido, String clienteNombre, String clienteDocumento) {
        return finalizarPedidoConCliente(idPedido, clienteNombre, clienteDocumento, "EFECTIVO");
    }

    public boolean finalizarPedidoConCliente(int idPedido, String clienteNombre, String clienteDocumento, String metodoPago) {
        return finalizarPedidoConCliente(idPedido, clienteNombre, clienteDocumento, metodoPago, null, null);
    }

    public boolean finalizarPedidoConCliente(int idPedido, String clienteNombre, String clienteDocumento,
            String metodoPago, java.math.BigDecimal efectivoBs, java.math.BigDecimal efectivoUsd) {
        exigirPermiso(PoliticaAcceso.Accion.COBRAR_PEDIDOS);
        return consultas.finalizarConCliente(idPedido, clienteNombre, clienteDocumento,
                metodoPago, efectivoBs, efectivoUsd);
    }

    public boolean finalizarPedidoConCliente(int idPedido, String clienteNombre, String clienteDocumento,
            String metodoPago, List<Modelo.PagoPedido> pagos) {
        exigirPermiso(PoliticaAcceso.Accion.COBRAR_PEDIDOS);
        return consultas.finalizarConCliente(idPedido, clienteNombre, clienteDocumento, metodoPago, pagos);
    }

    public boolean finalizarPedidoConCliente(int idPedido, String clienteNombre, String clienteDocumento,
            String metodoPago, List<Modelo.PagoPedido> pagos, String motivoCortesia,
            Servicio.AutorizacionSupervisorContexto supervisor) {
        exigirPermiso(PoliticaAcceso.Accion.COBRAR_PEDIDOS);
        return consultas.finalizarConCliente(idPedido, clienteNombre, clienteDocumento,
                metodoPago, pagos, motivoCortesia, supervisor);
    }

    public boolean finalizarPedidoConCliente(int idPedido, String clienteNombre, String clienteDocumento,
            String metodoPago, List<Modelo.PagoPedido> pagos, String motivoCortesia,
            java.math.BigDecimal tasaSecundariaAplicada, Servicio.AutorizacionSupervisorContexto supervisor) {
        exigirPermiso(PoliticaAcceso.Accion.COBRAR_PEDIDOS);
        return consultas.finalizarConCliente(idPedido, clienteNombre, clienteDocumento,
                metodoPago, pagos, motivoCortesia, tasaSecundariaAplicada, supervisor);
    }

    public com.restaurante.shared.dto.ResultadoCobroDto cobrarFiscalRemoto(int idPedido, String clave,
            com.restaurante.shared.dto.SolicitudCobroDto solicitud) {
        exigirPermiso(PoliticaAcceso.Accion.COBRAR_PEDIDOS);
        return consultas.cobrarFiscal(idPedido, clave, solicitud);
    }

    public com.restaurante.shared.dto.ResultadoCobroDto cobrarFiscalRemoto(int idPedido, String clave,
            com.restaurante.shared.dto.SolicitudCobroDto solicitud,
            Servicio.AutorizacionSupervisorContexto supervisor) {
        exigirPermiso(PoliticaAcceso.Accion.COBRAR_PEDIDOS);
        return consultas.cobrarFiscal(idPedido, clave, solicitud, supervisor);
    }

    public boolean soportaCobroFiscalRemoto() { return consultas.soportaCobroFiscalRemoto(); }

    public com.restaurante.shared.dto.ConfiguracionOperativaDto consultarConfiguracionOperativaRemota() {
        exigirPermiso(PoliticaAcceso.Accion.COBRAR_PEDIDOS);
        return consultas.consultarConfiguracionOperativaRemota();
    }

    public com.restaurante.shared.dto.ResultadoAnulacionFacturaDto anularFacturaFiscalRemota(int idPedido,
            int versionEsperada, String clave, String motivo) {
        exigirPermiso(PoliticaAcceso.Accion.ANULAR_FACTURA_COBRADA);
        return consultas.anularFacturaFiscal(idPedido, versionEsperada, clave, motivo);
    }

    public com.restaurante.shared.dto.ResultadoAnulacionFacturaDto anularFacturaFiscalRemota(int idPedido,
            int versionEsperada, String clave, String motivo,
            Servicio.AutorizacionSupervisorContexto supervisor) {
        if (supervisor == null || !supervisor.tieneSupervisor()) {
            exigirPermiso(PoliticaAcceso.Accion.ANULAR_FACTURA_COBRADA);
        }
        return consultas.anularFacturaFiscal(idPedido, versionEsperada, clave, motivo, supervisor);
    }

    public com.restaurante.shared.dto.ArqueoCajaDto consultarArqueoRemoto(java.time.LocalDate fecha) {
        exigirPermiso(PoliticaAcceso.Accion.GESTIONAR_CIERRE_CAJA);
        return consultas.consultarArqueoRemoto(fecha);
    }

    public com.restaurante.shared.dto.ResultadoCierreCajaDto cerrarCajaRemoto(String clave,
            com.restaurante.shared.dto.SolicitudCierreCajaDto solicitud) {
        exigirPermiso(PoliticaAcceso.Accion.GESTIONAR_CIERRE_CAJA);
        return consultas.cerrarCajaRemoto(clave, solicitud);
    }

    public boolean cerrarMesa(int idPedido, int versionEsperada) {
        return consultas.cerrarMesa(idPedido, versionEsperada);
    }

    public boolean cerrarMesa(int idPedido) {
        return consultas.cerrarMesa(idPedido, 0);
    }

    public Modelo.ResumenConciliacionPedido resumenConciliacion(int idPedido) {
        return consultas.resumenConciliacion(idPedido);
    }

    private static final java.util.logging.Logger LOGGER =
            java.util.logging.Logger.getLogger(PedidosControlador.class.getName());

    public Map<Integer, Integer> contarMesasOcupadasPorSala() {
        exigirPermiso(PoliticaAcceso.Accion.CONSULTAR_SALAS);
        return consultas.contarMesasOcupadasPorSala();
    }

    public Map<Integer, String> consultarMesonerosMesasPendientes(int idSala) {
        exigirPermiso(PoliticaAcceso.Accion.CONSULTAR_SALAS);
        return consultas.consultarMesonerosMesasPendientes(idSala);
    }

    public int purgarPedidosFinalizados(int meses) {
        exigirPermiso(PoliticaAcceso.Accion.PURGAR_HISTORIAL);
        int eliminados = consultas.purgarPedidosFinalizados(meses);
        LOGGER.info("PURGA: " + eliminados + " pedidos finalizados eliminados (retención: " + meses + " meses)");
        return eliminados;
    }

    public boolean congelarLinea(int idDetalle, String motivo, String actor, String idempotencyKey) {
        exigirPermiso(PoliticaAcceso.Accion.CONGELAR_LINEA_PEDIDO);
        return servicio.congelarLinea(idDetalle, motivo, actor, idempotencyKey);
    }

    private void exigirPermiso(PoliticaAcceso.Accion accion) {
        if (!politicaAcceso.permite(accion)) {
            throw ErrorAplicacionException.validacion("Tu rol no permite realizar esta acción.");
        }
    }
}
