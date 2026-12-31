package Servicio;

import Modelo.DetallePedido;
import Modelo.ErrorAplicacionException;
import Modelo.Pedidos;
import Modelo.PedidosRepositorio;
import java.util.List;
import java.util.Map;

/** Consultas y finalización de pedidos con permisos explícitos por caso de uso. */
public final class ConsultaPedidosServicio {

    @FunctionalInterface
    public interface RegistradorAuditoria {
        boolean registrar(int idPedido, String accion, String motivo, String usuario);
    }

    private final PedidosRepositorio repositorio;
    private final PoliticaAcceso politica;
    private final Modelo.AuditoriaPedidosDao auditoriaDao;
    private final RegistradorAuditoria registradorAuditoria;

    public ConsultaPedidosServicio(PedidosRepositorio repositorio) {
        this(repositorio, new PoliticaAcceso(new Modelo.Usuario(0, "Sistema", "admin", "admin", RolesSistema.ADMINISTRADOR)));
    }

    public ConsultaPedidosServicio(PedidosRepositorio repositorio, PoliticaAcceso politica) {
        this(repositorio, politica, new Modelo.AuditoriaPedidosDao(), null);
    }

    public ConsultaPedidosServicio(PedidosRepositorio repositorio, PoliticaAcceso politica, Modelo.AuditoriaPedidosDao auditoriaDao) {
        this(repositorio, politica, auditoriaDao, null);
    }

    public ConsultaPedidosServicio(
            PedidosRepositorio repositorio,
            PoliticaAcceso politica,
            Modelo.AuditoriaPedidosDao auditoriaDao,
            RegistradorAuditoria registradorAuditoria) {
        if (repositorio == null || politica == null) {
            throw ErrorAplicacionException.validacion("El repositorio y la política de pedidos son obligatorios.");
        }
        this.repositorio = repositorio;
        this.politica = politica;
        this.auditoriaDao = auditoriaDao;
        this.registradorAuditoria = registradorAuditoria;
    }

    public int buscarPedidoPendiente(int mesa, int idSala) {
        exigir(PoliticaAcceso.Accion.CONSULTAR_OCUPACION_MESAS);
        if (mesa <= 0 || idSala <= 0) {
            throw ErrorAplicacionException.validacion("La sala y mesa deben ser válidas para buscar pedidos.");
        }
        int idPedido = repositorio.verificarStado(mesa, idSala);
        if (idPedido < 0) {
            throw new ErrorAplicacionException(
                    "La consulta devolvió un identificador de pedido no válido.",
                    new IllegalStateException("verificarStado devolvió un ID negativo."));
        }
        return idPedido;
    }

    public List<Pedidos> listarHistorial() {
        exigir(PoliticaAcceso.Accion.CONSULTAR_HISTORIAL);
        return repositorio.listarPedidos();
    }

    public Pedidos obtenerPedido(int idPedido) {
        exigir(PoliticaAcceso.Accion.CONSULTAR_PEDIDOS_PENDIENTES);
        validarId(idPedido);
        Pedidos pedido = repositorio.verPedido(idPedido);
        if (pedido == null) {
            throw new ErrorAplicacionException(
                    "No se encontró el pedido solicitado.",
                    new IllegalStateException("El repositorio devolvió null para el ID " + idPedido + "."));
        }
        return pedido;
    }

    public Pedidos obtenerPedidoParaHistorial(int idPedido) {
        exigir(PoliticaAcceso.Accion.CONSULTAR_HISTORIAL);
        validarId(idPedido);
        Pedidos pedido = repositorio.verPedido(idPedido);
        if (pedido == null) {
            throw ErrorAplicacionException.validacion("No se encontró el pedido seleccionado para la comanda.");
        }
        return pedido;
    }

    public List<DetallePedido> obtenerDetalles(int idPedido) {
        exigir(PoliticaAcceso.Accion.CONSULTAR_PEDIDOS_PENDIENTES);
        validarId(idPedido);
        List<DetallePedido> detalles = repositorio.verPedidoDetalle(idPedido);
        if (detalles == null) {
            throw new ErrorAplicacionException(
                    "No se pudieron cargar los detalles del pedido.",
                    new IllegalStateException("El repositorio devolvió null para los detalles del pedido "
                            + idPedido + "."));
        }
        return detalles;
    }

    public boolean finalizar(int idPedido) {
        exigir(PoliticaAcceso.Accion.COBRAR_PEDIDOS);
        validarId(idPedido);
        return repositorio.actualizarEstado(idPedido);
    }

    public boolean finalizarConCliente(int idPedido, String clienteNombre, String clienteDocumento) {
        return finalizarConCliente(idPedido, clienteNombre, clienteDocumento, "EFECTIVO");
    }

    public boolean finalizarConCliente(int idPedido, String clienteNombre, String clienteDocumento, String metodoPago) {
        return finalizarConCliente(idPedido, clienteNombre, clienteDocumento, metodoPago, null, null);
    }

    public boolean finalizarConCliente(int idPedido, String clienteNombre, String clienteDocumento,
            String metodoPago, java.math.BigDecimal efectivoBs, java.math.BigDecimal efectivoUsd) {
        exigir(PoliticaAcceso.Accion.COBRAR_PEDIDOS);
        validarId(idPedido);
        return repositorio.actualizarEstadoConCliente(idPedido, clienteNombre, clienteDocumento,
                metodoPago, efectivoBs, efectivoUsd);
    }

    public boolean finalizarConCliente(int idPedido, String clienteNombre, String clienteDocumento,
            String metodoPago, java.util.List<Modelo.PagoPedido> pagos) {
        return finalizarConCliente(idPedido, clienteNombre, clienteDocumento, metodoPago, pagos, null, null);
    }

    public boolean finalizarConCliente(int idPedido, String clienteNombre, String clienteDocumento,
            String metodoPago, java.util.List<Modelo.PagoPedido> pagos, String motivoCortesia,
            AutorizacionSupervisorContexto supervisor) {
        return finalizarConCliente(idPedido, clienteNombre, clienteDocumento, metodoPago, pagos,
                motivoCortesia, null, supervisor);
    }

    public boolean finalizarConCliente(int idPedido, String clienteNombre, String clienteDocumento,
            String metodoPago, java.util.List<Modelo.PagoPedido> pagos, String motivoCortesia,
            java.math.BigDecimal tasaSecundariaAplicada, AutorizacionSupervisorContexto supervisor) {
        exigir(PoliticaAcceso.Accion.COBRAR_PEDIDOS);
        validarId(idPedido);
        boolean usaTasaSec = tasaSecundariaAplicada != null && tasaSecundariaAplicada.signum() > 0;
        boolean esCortesia = "CORTESIA".equalsIgnoreCase(metodoPago)
                || (pagos != null && pagos.stream().anyMatch(p -> p != null && "CORTESIA".equalsIgnoreCase(p.metodo())));
        if (esCortesia && usaTasaSec) {
            throw Modelo.ErrorAplicacionException.validacion("No se puede combinar cortesía con tasa secundaria.");
        }
        if (usaTasaSec && (supervisor == null || !supervisor.tieneSupervisor())) {
            exigir(PoliticaAcceso.Accion.APLICAR_TASA_SECUNDARIA);
        }
        if (esCortesia && (supervisor == null || !supervisor.tieneSupervisor())) {
            exigir(PoliticaAcceso.Accion.APLICAR_CORTESIA);
        }
        if (usaTasaSec) {
            return repositorio.actualizarEstadoConCliente(
                    idPedido, clienteNombre, clienteDocumento, metodoPago, pagos,
                    motivoCortesia, tasaSecundariaAplicada, supervisor);
        }
        if (motivoCortesia != null || (supervisor != null && supervisor.tieneSupervisor())) {
            return repositorio.actualizarEstadoConCliente(
                    idPedido, clienteNombre, clienteDocumento, metodoPago, pagos, motivoCortesia, supervisor);
        }
        return repositorio.actualizarEstadoConCliente(idPedido, clienteNombre, clienteDocumento, metodoPago, pagos);
    }

    public com.restaurante.shared.dto.ResultadoCobroDto cobrarFiscal(int idPedido, String clave,
            com.restaurante.shared.dto.SolicitudCobroDto solicitud) {
        return cobrarFiscal(idPedido, clave, solicitud, null);
    }

    public com.restaurante.shared.dto.ResultadoCobroDto cobrarFiscal(int idPedido, String clave,
            com.restaurante.shared.dto.SolicitudCobroDto solicitud,
            AutorizacionSupervisorContexto supervisor) {
        exigir(PoliticaAcceso.Accion.COBRAR_PEDIDOS);
        validarId(idPedido);
        if (solicitud != null && solicitud.esCortesia() && (supervisor == null || !supervisor.tieneSupervisor())) {
            exigir(PoliticaAcceso.Accion.APLICAR_CORTESIA);
        }
        return supervisor != null && supervisor.tieneSupervisor()
                ? repositorio.cobrarFiscal(idPedido, clave, solicitud, supervisor)
                : repositorio.cobrarFiscal(idPedido, clave, solicitud);
    }

    public boolean soportaCobroFiscalRemoto() { return repositorio.soportaCobroFiscalRemoto(); }
    public com.restaurante.shared.dto.ConfiguracionOperativaDto consultarConfiguracionOperativaRemota() {
        return repositorio.consultarConfiguracionOperativaRemota();
    }

    public boolean cerrarMesa(int idPedido, int versionEsperada) {
        exigir(PoliticaAcceso.Accion.COBRAR_PEDIDOS);
        validarId(idPedido);
        return repositorio.cerrarMesa(idPedido, versionEsperada);
    }

    public boolean cerrarMesa(int idPedido) {
        return cerrarMesa(idPedido, 0);
    }

    public Modelo.ResumenConciliacionPedido resumenConciliacion(int idPedido) {
        exigir(PoliticaAcceso.Accion.COBRAR_PEDIDOS);
        validarId(idPedido);
        return repositorio.resumenConciliacion(idPedido);
    }

    public boolean anular(int idPedido, String motivo, String usuario) {
        return anular(idPedido, motivo, usuario, null);
    }

    public boolean anular(int idPedido, String motivo, String usuario, AutorizacionSupervisorContexto supervisor) {
        if (supervisor == null || !supervisor.tieneSupervisor()) {
            exigir(PoliticaAcceso.Accion.CANCELAR_CUENTA_PENDIENTE);
        }
        validarId(idPedido);
        if (motivo == null || motivo.trim().isEmpty()) {
            throw ErrorAplicacionException.validacion("Debe indicar el motivo de la anulación del pedido.");
        }
        String usr = (usuario != null && !usuario.isBlank()) ? usuario.trim() : "Sistema";
        return supervisor != null && supervisor.tieneSupervisor()
                ? repositorio.anularPedidoConAuditoria(idPedido, motivo.trim(), usr, supervisor)
                : repositorio.anularPedidoConAuditoria(idPedido, motivo.trim(), usr);
    }

    public boolean anularFacturaCobradaConDevolucion(int idPedido, String motivo, String usuario) {
        return anularFacturaCobradaConDevolucion(idPedido, motivo, usuario, null);
    }

    public boolean anularFacturaCobradaConDevolucion(int idPedido, String motivo, String usuario,
            AutorizacionSupervisorContexto supervisor) {
        if (supervisor == null || !supervisor.tieneSupervisor()) {
            exigir(PoliticaAcceso.Accion.ANULAR_FACTURA_COBRADA);
        }
        validarId(idPedido);
        if (motivo == null || motivo.trim().isEmpty()) {
            throw ErrorAplicacionException.validacion("Debe indicar el motivo de la anulación de la factura.");
        }
        String usr = (usuario != null && !usuario.isBlank()) ? usuario.trim() : "Sistema";
        return supervisor != null && supervisor.tieneSupervisor()
                ? repositorio.anularFacturaCobradaConDevolucion(idPedido, motivo.trim(), usr, supervisor)
                : repositorio.anularFacturaCobradaConDevolucion(idPedido, motivo.trim(), usr);
    }

    public com.restaurante.shared.dto.ResultadoAnulacionFacturaDto anularFacturaFiscal(int idPedido,
            int versionEsperada, String clave, String motivo) {
        return anularFacturaFiscal(idPedido, versionEsperada, clave, motivo, null);
    }

    public com.restaurante.shared.dto.ResultadoAnulacionFacturaDto anularFacturaFiscal(int idPedido,
            int versionEsperada, String clave, String motivo, AutorizacionSupervisorContexto supervisor) {
        if (supervisor == null || !supervisor.tieneSupervisor()) {
            exigir(PoliticaAcceso.Accion.ANULAR_FACTURA_COBRADA);
        }
        validarId(idPedido);
        if (motivo == null || motivo.isBlank()) throw ErrorAplicacionException.validacion("Debe indicar el motivo de anulación de la factura.");
        return supervisor != null && supervisor.tieneSupervisor()
                ? repositorio.anularFacturaFiscal(idPedido, versionEsperada, clave, motivo.trim(), supervisor)
                : repositorio.anularFacturaFiscal(idPedido, versionEsperada, clave, motivo.trim());
    }

    public com.restaurante.shared.dto.ArqueoCajaDto consultarArqueoRemoto(java.time.LocalDate fecha) {
        exigir(PoliticaAcceso.Accion.GESTIONAR_CIERRE_CAJA);
        return repositorio.consultarArqueoRemoto(fecha);
    }

    public com.restaurante.shared.dto.ResultadoCierreCajaDto cerrarCajaRemoto(String clave,
            com.restaurante.shared.dto.SolicitudCierreCajaDto solicitud) {
        exigir(PoliticaAcceso.Accion.GESTIONAR_CIERRE_CAJA);
        return repositorio.cerrarCajaRemoto(clave, solicitud);
    }

    public int anularPedidosPendientesPorFecha(java.time.LocalDate fecha, String motivo, String usuario) {
        exigir(PoliticaAcceso.Accion.CANCELAR_CUENTA_PENDIENTE);
        if (fecha == null) {
            throw ErrorAplicacionException.validacion("Debe indicar la fecha para anular los pedidos pendientes.");
        }
        if (motivo == null || motivo.trim().isEmpty()) {
            throw ErrorAplicacionException.validacion("Debe indicar el motivo de la anulación masiva.");
        }
        String usr = (usuario != null && !usuario.isBlank()) ? usuario.trim() : "Sistema";
        return repositorio.anularPedidosPendientesPorFecha(fecha, motivo.trim(), usr);
    }

    public void registrarAuditoria(int idPedido, String accion, String motivo, String usuario) {
        exigir(PoliticaAcceso.Accion.CONSULTAR_HISTORIAL);
        validarId(idPedido);
        if (motivo == null || motivo.trim().isEmpty()) {
            throw ErrorAplicacionException.validacion("Debe indicar el motivo de la acción a registrar.");
        }
        if (registradorAuditoria != null) {
            boolean exito = registradorAuditoria.registrar(idPedido, accion, motivo.trim(), usuario);
            if (!exito) {
                throw ErrorAplicacionException.validacion("No se pudo registrar el evento de auditoría. Acción cancelada por seguridad.");
            }
        } else if (auditoriaDao != null) {
            boolean exito = auditoriaDao.registrar(new Modelo.AuditoriaPedido(idPedido, accion, motivo.trim(), usuario));
            if (!exito) {
                throw ErrorAplicacionException.validacion("No se pudo registrar el evento de auditoría. Acción cancelada por seguridad.");
            }
        }
    }

    public List<Modelo.AuditoriaPedido> obtenerAuditoriaPedido(int idPedido) {
        exigir(PoliticaAcceso.Accion.CONSULTAR_HISTORIAL);
        validarId(idPedido);
        return auditoriaDao != null ? auditoriaDao.listarPorPedido(idPedido) : List.of();
    }

    public Map<Integer, Integer> contarMesasOcupadasPorSala() {
        exigir(PoliticaAcceso.Accion.CONSULTAR_SALAS);
        return repositorio.contarMesasOcupadasPorSala();
    }

    public Map<Integer, String> consultarMesonerosMesasPendientes(int idSala) {
        exigir(PoliticaAcceso.Accion.CONSULTAR_SALAS);
        return repositorio.consultarMesonerosMesasPendientes(idSala);
    }

    public Map<Integer, Modelo.PedidosRepositorio.InfoMesaResumen> consultarDetalleMesasPendientes(int idSala) {
        exigir(PoliticaAcceso.Accion.CONSULTAR_SALAS);
        return repositorio.consultarDetalleMesasPendientes(idSala);
    }

    public int purgarPedidosFinalizados(int mesesAnteriores) {
        exigir(PoliticaAcceso.Accion.PURGAR_HISTORIAL);
        if (!politica.esAdministrador()) {
            throw ErrorAplicacionException.validacion("Solo los administradores pueden purgar el historial.");
        }
        if (mesesAnteriores < 1) {
            throw ErrorAplicacionException.validacion("El período de retención debe ser de al menos 1 mes.");
        }
        return repositorio.purgarPedidosFinalizados(mesesAnteriores);
    }

    private void exigir(PoliticaAcceso.Accion accion) {
        if (!politica.permite(accion)) {
            throw ErrorAplicacionException.validacion("Tu rol no permite realizar esta acción.");
        }
    }

    private void validarId(int idPedido) {
        if (idPedido <= 0) {
            throw ErrorAplicacionException.validacion("El identificador del pedido debe ser válido.");
        }
    }
}
