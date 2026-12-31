package com.restaurante.backend.pedidos;

import com.restaurante.backend.auth.ServicioAutorizacionSupervisor;
import com.restaurante.backend.eventos.BusEventos;
import com.restaurante.backend.eventos.TopicosEventos;
import com.restaurante.shared.dto.UsuarioSesionDto;
import com.restaurante.shared.seguridad.AccionesSupervisables;
import com.restaurante.shared.seguridad.CatalogoRolesPermisos;
import com.restaurante.shared.seguridad.FormateadorAuditoriaSupervisor;
import java.util.LinkedHashMap;
import java.util.Map;

import com.restaurante.shared.dto.ResultadoComandaDto;
import com.restaurante.shared.dto.ItemComandaDto;
import com.restaurante.shared.dto.ResultadoReenvioComandaDto;
import com.restaurante.shared.dto.ResultadoReimpresionComandaDto;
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
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;

import java.util.Objects;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.UUID;
import java.time.LocalDate;

/** Reglas de aplicación para el ingreso idempotente de comandas desde clientes remotos. */
public final class ServicioPedidosBackend {
    private static final Logger LOGGER = Logger.getLogger(ServicioPedidosBackend.class.getName());
    private final RepositorioPedidosBackend repositorio;
    private final DespachadorImpresionComanda impresor;
    private BusEventos busEventos;
    private volatile ServicioAutorizacionSupervisor servicioSupervisor;

    /** Adjunta el bus de eventos para invalidar las vistas tras cada escritura confirmada. */
    public ServicioPedidosBackend conBusEventos(BusEventos busEventos) {
        this.busEventos = busEventos;
        return this;
    }

    public ServicioPedidosBackend conAutorizacionSupervisor(ServicioAutorizacionSupervisor servicioSupervisor) {
        this.servicioSupervisor = servicioSupervisor;
        return this;
    }

    private void publicarEvento(String topico, Map<String, Object> cargaUtil) {
        if (busEventos != null) {
            busEventos.publicar(topico, cargaUtil);
        }
    }

    private void publicarComanda(ResultadoComandaDto resultado) {
        if (resultado.repetida()) {
            return;
        }
        Map<String, Object> carga = new LinkedHashMap<>();
        carga.put("idPedido", resultado.idPedido());
        carga.put("idSala", resultado.idSala());
        carga.put("numeroMesa", resultado.numeroMesa());
        publicarEvento(TopicosEventos.COMANDAS, carga);
        publicarEvento(TopicosEventos.PEDIDOS, carga);
        publicarEvento(TopicosEventos.MESAS, carga);
    }

    public ServicioPedidosBackend(RepositorioPedidosBackend repositorio) {
        this(repositorio, (solicitud, resultado, actor) -> { });
    }

    public ServicioPedidosBackend(RepositorioPedidosBackend repositorio, DespachadorImpresionComanda impresor) {
        this.repositorio = Objects.requireNonNull(repositorio, "repositorio es obligatorio");
        this.impresor = Objects.requireNonNull(impresor, "impresor es obligatorio");
    }

    public String obtenerBloqueoCobro(int idPedido) {
        return repositorio.obtenerBloqueoCobro(idPedido);
    }

    public boolean compararYMutarBloqueoCobro(int idPedido, String esperado, String nuevo) {
        return repositorio.compararYMutarBloqueoCobro(idPedido, esperado, nuevo);
    }

    public ResultadoComandaDto registrarComanda(SolicitudComandaDto solicitud, String claveIdempotencia, String actor) {
        return registrarComanda(solicitud, claveIdempotencia, actor, null);
    }

    public ResultadoComandaDto registrarComanda(SolicitudComandaDto solicitud, String claveIdempotencia,
            String actor, Integer idMesonero) {
        Objects.requireNonNull(solicitud, "solicitud es obligatoria");
        if (solicitud.versionEsperada() == null) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                    "versionEsperada es obligatoria para registrar cambios sin sobrescribir una cuenta reciente.");
        }
        if (actor == null || actor.isBlank()) {
            throw new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO, "La sesión no identifica al usuario.");
        }
        UUID clave;
        try {
            clave = UUID.fromString(claveIdempotencia == null ? "" : claveIdempotencia.trim());
        } catch (IllegalArgumentException ex) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                    "La cabecera Idempotency-Key debe contener un UUID válido.");
        }
        String actorLimpio = actor.trim();
        ResultadoComandaDto resultado = repositorio.registrarComanda(solicitud, clave.toString(), actorLimpio, idMesonero);
        if (!resultado.repetida() && Boolean.TRUE.equals(solicitud.imprimirComanda())
                && !Boolean.TRUE.equals(solicitud.imprimirEnCliente())
                && tieneMovimientosImprimibles(resultado)) {
            try {
                impresor.despachar(solicitud, resultado, actorLimpio);
            } catch (RuntimeException ex) {
                LOGGER.log(Level.SEVERE, "La comanda se guardó, pero falló su despacho de impresión", ex);
            }
        }
        publicarComanda(resultado);
        return resultado;
    }

    public List<PedidoDto> listarPendientes(Integer idSala) {
        if (idSala != null && idSala <= 0) throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "La sala debe ser válida.");
        return repositorio.listarPendientes(idSala);
    }

    public List<PedidoDto> listarHistorial(int limite) {
        return repositorio.listarHistorial(limite);
    }

    public PedidoDto obtenerPendiente(int idPedido) {
        if (idPedido <= 0) throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El pedido debe ser válido.");
        return repositorio.obtenerPendiente(idPedido);
    }

    /** Devuelve la cuenta o factura completa, sin exigir que siga pendiente (historial y anulación). */
    public PedidoDto obtenerDocumento(int idPedido) {
        if (idPedido <= 0) throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El pedido debe ser válido.");
        return repositorio.obtenerDocumento(idPedido);
    }

    /** Marchas ya enviadas a cocina de un pedido, para la vista anti-duplicado del mesonero. */
    public List<ComandaEnviadaDto> listarComandasEnviadas(int idPedido) {
        if (idPedido <= 0) throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El pedido debe ser válido.");
        return repositorio.listarComandasEnviadas(idPedido);
    }

    /** Devuelve la versión que un cliente debe enviar al mutar una mesa; 0 significa mesa libre. */
    public int versionMesa(int idSala, int numeroMesa) {
        if (idSala <= 0 || numeroMesa <= 0) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "La sala y la mesa deben ser válidas.");
        }
        return repositorio.listarPendientes(idSala).stream()
                .filter(p -> p.numeroMesa() == numeroMesa)
                .mapToInt(PedidoDto::version)
                .findFirst().orElse(0);
    }

    public boolean anularFuga(int idPedido, int versionEsperada, String motivo, String actor) {
        if (idPedido <= 0 || versionEsperada <= 0) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "Pedido y versión esperada deben ser positivos.");
        }
        if (actor == null || actor.isBlank()) throw new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO, "La sesión no identifica al usuario.");
        String razon = motivo == null ? "" : motivo.trim();
        if (razon.isBlank() || razon.length() > 255) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El motivo debe contener entre 1 y 255 caracteres.");
        }
        boolean anulado = repositorio.anularFuga(idPedido, versionEsperada, razon, actor.trim());
        if (anulado) {
            publicarEvento(TopicosEventos.PEDIDOS, Map.of("idPedido", idPedido));
            publicarEvento(TopicosEventos.MESAS, Map.of("idPedido", idPedido));
            publicarEvento(TopicosEventos.HISTORIAL, Map.of("idPedido", idPedido));
        }
        return anulado;
    }

    /**
     * Anulación de cuenta pendiente (fuga clásica o retiro del último ítem con aviso a cocina)
     * con soporte de autorización puntual de supervisor.
     */
    public ResultadoComandaDto anularFugaConSupervision(
            int idPedido,
            com.restaurante.shared.dto.SolicitudAnularFugaDto solicitud,
            UsuarioSesionDto sesion,
            String tokenSupervisor
    ) {
        Objects.requireNonNull(solicitud, "solicitud es obligatoria");
        if (idPedido <= 0 || solicitud.versionEsperada() <= 0) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "Pedido y versión esperada deben ser positivos.");
        }
        if (sesion == null || sesion.nombre() == null || sesion.nombre().isBlank()) {
            throw new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO, "Se requiere sesión de usuario.");
        }
        String motivoAuditoria = solicitud.motivo();
        if (!tienePermiso(sesion, AccionesSupervisables.CANCELAR_CUENTA_PENDIENTE)) {
            var sup = consumirSupervisor(tokenSupervisor, sesion.id(),
                    AccionesSupervisables.CANCELAR_CUENTA_PENDIENTE, idPedido);
            motivoAuditoria = FormateadorAuditoriaSupervisor.formatear(
                    null, sup.supervisorNombre(), sup.supervisorId(),
                    solicitud.motivo(), null, FormateadorAuditoriaSupervisor.MAX_AUDITORIA_PEDIDOS);
        }
        if (!solicitud.enviarRetiroCocina()) {
            anularFuga(idPedido, solicitud.versionEsperada(), motivoAuditoria, sesion.nombre());
            return null;
        }
        String actorLimpio = sesion.nombre().trim();
        ResultadoComandaDto resultado = repositorio.anularFugaConRetiro(
                idPedido, solicitud.versionEsperada(), motivoAuditoria, actorLimpio, solicitud.imprimirEnCliente());
        if (!solicitud.imprimirEnCliente() && tieneMovimientosImprimibles(resultado)) {
            SolicitudComandaDto solicitudImpresion = new SolicitudComandaDto(
                    resultado.idSala(), resultado.numeroMesa(), List.of(), solicitud.versionEsperada(), true);
            try {
                impresor.despachar(solicitudImpresion, resultado, actorLimpio);
            } catch (RuntimeException ex) {
                LOGGER.log(Level.SEVERE, "La cancelación con retiro se guardó, pero falló su impresión a cocina", ex);
            }
        }
        publicarComanda(resultado);
        publicarEvento(TopicosEventos.HISTORIAL, Map.of("idPedido", idPedido));
        return resultado;
    }

    public com.restaurante.shared.dto.ResultadoCambiarMesaDto cambiarMesa(
            int idPedido, com.restaurante.shared.dto.SolicitudCambiarMesaDto solicitud, String actor) {
        Objects.requireNonNull(solicitud, "solicitud es obligatoria");
        if (idPedido <= 0) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El identificador del pedido debe ser positivo.");
        }
        if (actor == null || actor.isBlank()) {
            throw new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO, "La sesión no identifica al usuario.");
        }
        var resultado = repositorio.cambiarMesa(idPedido, solicitud, actor.trim());
        publicarEvento(TopicosEventos.PEDIDOS, Map.of(
                "idPedido", idPedido,
                "idSalaOrigen", resultado.idSalaOrigen(),
                "idSalaDestino", resultado.idSalaDestino()));
        publicarEvento(TopicosEventos.MESAS, Map.of(
                "idPedido", idPedido,
                "idSalaOrigen", resultado.idSalaOrigen(),
                "idSalaDestino", resultado.idSalaDestino()));
        return resultado;
    }

    public com.restaurante.shared.dto.ResultadoUnirMesasDto unirMesas(
            int idPedidoOrigen, com.restaurante.shared.dto.SolicitudUnirMesasDto solicitud, String actor) {
        Objects.requireNonNull(solicitud, "solicitud es obligatoria");
        if (idPedidoOrigen <= 0) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El identificador del pedido origen debe ser positivo.");
        }
        if (idPedidoOrigen == solicitud.idPedidoDestino()) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "No se puede unir una mesa consigo misma.");
        }
        if (actor == null || actor.isBlank()) {
            throw new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO, "La sesión no identifica al usuario.");
        }
        var resultado = repositorio.unirMesas(idPedidoOrigen, solicitud, actor.trim());
        publicarEvento(TopicosEventos.PEDIDOS, Map.of(
                "idPedidoOrigen", idPedidoOrigen,
                "idPedidoDestino", resultado.idPedidoDestino()));
        publicarEvento(TopicosEventos.MESAS, Map.of(
                "idSalaOrigen", resultado.idSalaOrigen(),
                "idSalaDestino", resultado.idSalaDestino()));
        return resultado;
    }

    public com.restaurante.shared.dto.ResultadoDesvincularMesaDto desvincularMesaUnida(
            int idSala, int numMesa, String actor) {
        if (idSala <= 0 || numMesa <= 0) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "La sala y la mesa deben ser positivas.");
        }
        if (actor == null || actor.isBlank()) {
            throw new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO, "La sesión no identifica al usuario.");
        }
        var resultado = repositorio.desvincularMesaUnida(idSala, numMesa, actor.trim());
        if (resultado.estabaVinculada()) {
            publicarEvento(TopicosEventos.MESAS, Map.of(
                    "idSala", idSala,
                    "numMesa", numMesa,
                    "idPedidoPrincipal", resultado.idPedidoPrincipal()));
        }
        return resultado;
    }

    public com.restaurante.shared.dto.ResultadoAnexarMesaLibreDto anexarMesaLibre(
            int idPedidoPrincipal, com.restaurante.shared.dto.SolicitudAnexarMesaLibreDto solicitud, String actor) {
        Objects.requireNonNull(solicitud, "solicitud es obligatoria");
        if (idPedidoPrincipal <= 0) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El identificador del pedido debe ser positivo.");
        }
        if (actor == null || actor.isBlank()) {
            throw new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO, "La sesión no identifica al usuario.");
        }
        var resultado = repositorio.anexarMesaLibre(idPedidoPrincipal, solicitud, actor.trim());
        publicarEvento(TopicosEventos.MESAS, Map.of(
                "idPedidoPrincipal", idPedidoPrincipal,
                "idSalaPrincipal", resultado.idSalaPrincipal(),
                "idSalaSecundaria", resultado.idSalaSecundaria()));
        return resultado;
    }

    public boolean marcarMesaLista(int idSala, int numMesa, String actor) {
        if (idSala <= 0 || numMesa <= 0) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "La sala y la mesa deben ser positivas.");
        }
        if (actor == null || actor.isBlank()) {
            throw new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO, "La sesión no identifica al usuario.");
        }
        boolean estaba = repositorio.marcarMesaLista(idSala, numMesa, actor.trim());
        publicarEvento(TopicosEventos.MESAS, Map.of("idSala", idSala, "numMesa", numMesa));
        return estaba;
    }

    public long marcarPreFactura(int idPedido, String actor) {
        if (idPedido <= 0) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El identificador del pedido debe ser positivo.");
        }
        if (actor == null || actor.isBlank()) {
            throw new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO, "La sesión no identifica al usuario.");
        }
        long ts = repositorio.marcarPreFactura(idPedido, actor.trim());
        publicarEvento(TopicosEventos.MESAS, Map.of("idPedido", idPedido, "prefacturaEnMs", ts));
        return ts;
    }

    public String actualizarAliasPedido(int idPedido, String alias, String actor) {
        if (idPedido <= 0) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El identificador del pedido debe ser positivo.");
        }
        if (actor == null || actor.isBlank()) {
            throw new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO, "La sesión no identifica al usuario.");
        }
        String normalizado = com.restaurante.shared.catalogo.AliasMesaSanitizador.validarYNormalizar(alias);
        String guardado = repositorio.actualizarAliasPedido(idPedido, normalizado, actor.trim());
        publicarEvento(TopicosEventos.MESAS, Map.of("idPedido", idPedido, "aliasGrupo", guardado));
        return guardado;
    }

    public com.restaurante.shared.dto.ResultadoTransferirItemsDto transferirItems(
            int idPedidoOrigen, com.restaurante.shared.dto.SolicitudTransferirItemsDto solicitud, String actor) {
        Objects.requireNonNull(solicitud, "solicitud es obligatoria");
        if (idPedidoOrigen <= 0) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El identificador del pedido origen debe ser positivo.");
        }
        if (idPedidoOrigen == solicitud.idPedidoDestino()) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "No se pueden transferir ítems a la misma mesa.");
        }
        if (actor == null || actor.isBlank()) {
            throw new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO, "La sesión no identifica al usuario.");
        }
        var resultado = repositorio.transferirItems(idPedidoOrigen, solicitud, actor.trim());
        publicarEvento(TopicosEventos.PEDIDOS, Map.of(
                "idPedidoOrigen", idPedidoOrigen,
                "idPedidoDestino", resultado.idPedidoDestino()));
        publicarEvento(TopicosEventos.MESAS, Map.of(
                "idSalaOrigen", resultado.idSalaOrigen(),
                "idSalaDestino", resultado.idSalaDestino()));
        return resultado;
    }

    public com.restaurante.shared.dto.ResultadoDividirCuentaDto dividirCuenta(
            int idPedidoOrigen, com.restaurante.shared.dto.SolicitudDividirCuentaDto solicitud, String actor) {
        Objects.requireNonNull(solicitud, "solicitud es obligatoria");
        if (idPedidoOrigen <= 0) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El identificador del pedido origen debe ser positivo.");
        }
        if (actor == null || actor.isBlank()) {
            throw new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO, "La sesión no identifica al usuario.");
        }
        var resultado = repositorio.dividirCuenta(idPedidoOrigen, solicitud, actor.trim());
        publicarEvento(TopicosEventos.PEDIDOS, Map.of(
                "idPedidoOrigen", idPedidoOrigen,
                "idPedidoNuevo", resultado.idPedidoNuevo()));
        publicarEvento(TopicosEventos.MESAS, Map.of("idSalaOrigen", resultado.idSalaOrigen()));
        return resultado;
    }

    public com.restaurante.shared.dto.ResultadoReasignarMesoneroDto reasignarMesonero(
            int idPedido, com.restaurante.shared.dto.SolicitudReasignarMesoneroDto solicitud, String actor) {
        Objects.requireNonNull(solicitud, "solicitud es obligatoria");
        if (idPedido <= 0) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El identificador del pedido debe ser positivo.");
        }
        if (actor == null || actor.isBlank()) {
            throw new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO, "La sesión no identifica al usuario.");
        }
        var resultado = repositorio.reasignarMesonero(idPedido, solicitud, actor.trim());
        publicarEvento(TopicosEventos.PEDIDOS, Map.of("idPedido", idPedido));
        publicarEvento(TopicosEventos.MESAS, Map.of("idSala", resultado.idSala(), "idPedido", idPedido));
        return resultado;
    }

    public ResultadoComandaDto ajustarComanda(int idPedido, SolicitudAjustarComandaDto solicitud,
            String claveIdempotencia, String actor, Integer idMesonero) {
        return ajustarComandaConSupervision(idPedido, solicitud, claveIdempotencia, null, actor, idMesonero, null);
    }

    public ResultadoComandaDto ajustarComandaConSupervision(int idPedido, SolicitudAjustarComandaDto solicitud,
            String claveIdempotencia, UsuarioSesionDto sesion, String actor, Integer idMesonero, String tokenSupervisor) {
        Objects.requireNonNull(solicitud, "solicitud es obligatoria");
        if (idPedido <= 0) throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El pedido debe ser válido.");
        if (actor == null || actor.isBlank()) throw new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO, "La sesión no identifica al usuario.");
        UUID clave;
        try {
            clave = UUID.fromString(claveIdempotencia == null ? "" : claveIdempotencia.trim());
        } catch (IllegalArgumentException ex) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "La cabecera Idempotency-Key debe contener un UUID válido.");
        }
        String actorLimpio = actor.trim();
        RepositorioPedidosBackend.ValidadorSupervisionRetiro validador = null;
        if (sesion != null || idMesonero != null) {
            validador = resumenRetiros -> {
                if (resumenRetiros != null) {
                    if (sesion == null) {
                        throw new ExcepcionApi(CodigoErrorApi.PROHIBIDO,
                                "El retiro de ítems ya enviados no está permitido desde sesión PIN de mesonero.");
                    }
                    if (tienePermiso(sesion, AccionesSupervisables.RETIRAR_ITEMS_ENVIADOS)) {
                        return FormateadorAuditoriaSupervisor.formatear(
                                null, null, 0, solicitud.motivo(), resumenRetiros,
                                FormateadorAuditoriaSupervisor.MAX_AUDITORIA_PEDIDOS);
                    }
                    var sup = consumirSupervisor(tokenSupervisor, sesion.id(),
                            AccionesSupervisables.RETIRAR_ITEMS_ENVIADOS, idPedido);
                    return FormateadorAuditoriaSupervisor.formatear(
                            null, sup.supervisorNombre(), sup.supervisorId(), sup.motivo(), resumenRetiros,
                            FormateadorAuditoriaSupervisor.MAX_AUDITORIA_PEDIDOS);
                }
                if (sesion != null && !tienePermiso(sesion, "REGISTRAR_PEDIDOS")
                        && !tienePermiso(sesion, "EDITAR_PEDIDOS_ABIERTOS")) {
                    throw new ExcepcionApi(CodigoErrorApi.PROHIBIDO,
                            "Tu rol no permite agregar o modificar ítems de una comanda abierta.");
                }
                return solicitud.motivo();
            };
        }
        ResultadoComandaDto resultado = validador != null
                ? repositorio.ajustarComanda(idPedido, solicitud, clave.toString(), actorLimpio, idMesonero, validador)
                : repositorio.ajustarComanda(idPedido, solicitud, clave.toString(), actorLimpio, idMesonero);
        if (!resultado.repetida() && Boolean.TRUE.equals(solicitud.imprimirComanda())
                && !Boolean.TRUE.equals(solicitud.imprimirEnCliente())
                && tieneMovimientosImprimibles(resultado)) {
            SolicitudComandaDto solicitudImpresion = new SolicitudComandaDto(resultado.idSala(), resultado.numeroMesa(),
                    solicitud.items(), solicitud.versionEsperada(), true);
            try {
                impresor.despachar(solicitudImpresion, resultado, actorLimpio);
            } catch (RuntimeException ex) {
                LOGGER.log(Level.SEVERE, "El ajuste se guardó, pero falló su despacho de impresión", ex);
            }
        }
        publicarComanda(resultado);
        return resultado;
    }

    public ResultadoCobroDto cobrar(int idPedido, SolicitudCobroDto solicitud, String claveIdempotencia, String actor) {
        return cobrarConSupervision(idPedido, solicitud, claveIdempotencia, null, actor, null);
    }

    public ResultadoCobroDto cobrarConSupervision(int idPedido, SolicitudCobroDto solicitud, String claveIdempotencia,
            UsuarioSesionDto sesion, String actor, String tokenSupervisor) {
        Objects.requireNonNull(solicitud, "solicitud de cobro es obligatoria");
        if (idPedido <= 0) throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El identificador del pedido debe ser positivo.");
        if (actor == null || actor.isBlank()) throw new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO, "La sesión no identifica al usuario.");
        UUID clave;
        try {
            clave = UUID.fromString(claveIdempotencia == null ? "" : claveIdempotencia.trim());
        } catch (IllegalArgumentException ex) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "La cabecera Idempotency-Key debe contener un UUID válido.");
        }
        if (solicitud.esCortesia() && solicitud.usaTasaSecundaria()) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                    "No se puede combinar cortesía con tasa de cambio secundaria.");
        }
        RepositorioPedidosBackend.AutorizadorOperacion autorizador = null;
        if (solicitud.usaTasaSecundaria()) {
            if (sesion != null) {
                autorizador = () -> {
                    var sup = consumirSupervisor(tokenSupervisor, sesion.id(),
                            AccionesSupervisables.APLICAR_TASA_SECUNDARIA, idPedido);
                    return FormateadorAuditoriaSupervisor.formatear(
                            "TASA_SECUNDARIA (" + solicitud.tasaSecundariaAplicada().toPlainString() + "): ",
                            sup.supervisorNombre(), sup.supervisorId(),
                            sup.motivo(), null, FormateadorAuditoriaSupervisor.MAX_AUDITORIA_PEDIDOS);
                };
            }
        } else if (sesion != null && solicitud.esCortesia() && !tienePermiso(sesion, AccionesSupervisables.APLICAR_CORTESIA)) {
            autorizador = () -> {
                var sup = consumirSupervisor(tokenSupervisor, sesion.id(),
                        AccionesSupervisables.APLICAR_CORTESIA, idPedido);
                return FormateadorAuditoriaSupervisor.formatear(
                        "CORTESIA: ", sup.supervisorNombre(), sup.supervisorId(),
                        solicitud.motivoCortesia(), null, FormateadorAuditoriaSupervisor.MAX_AUDITORIA_PEDIDOS);
            };
        }
        ResultadoCobroDto resultadoCobro = autorizador != null
                ? repositorio.cobrar(idPedido, solicitud, clave.toString(), actor.trim(), autorizador)
                : repositorio.cobrar(idPedido, solicitud, clave.toString(), actor.trim());
        publicarEvento(TopicosEventos.PEDIDOS, Map.of("idPedido", idPedido));
        publicarEvento(TopicosEventos.MESAS, Map.of("idPedido", idPedido));
        publicarEvento(TopicosEventos.HISTORIAL, Map.of("idPedido", idPedido));
        return resultadoCobro;
    }

    public ResultadoAnulacionFacturaDto anularFactura(int idPedido, SolicitudAnularFacturaDto solicitud,
            String claveIdempotencia, String actor) {
        return anularFacturaConSupervision(idPedido, solicitud, claveIdempotencia, null, actor, null);
    }

    public ResultadoAnulacionFacturaDto anularFacturaConSupervision(int idPedido, SolicitudAnularFacturaDto solicitud,
            String claveIdempotencia, UsuarioSesionDto sesion, String actor, String tokenSupervisor) {
        Objects.requireNonNull(solicitud,"solicitud de anulación es obligatoria");
        if (idPedido<=0) throw new ExcepcionApi(CodigoErrorApi.VALIDACION,"El identificador del pedido debe ser positivo.");
        if (actor==null || actor.isBlank()) throw new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO,"La sesión no identifica al usuario.");
        UUID clave;
        try { clave=UUID.fromString(claveIdempotencia==null?"":claveIdempotencia.trim()); }
        catch (IllegalArgumentException ex) { throw new ExcepcionApi(CodigoErrorApi.VALIDACION,"La cabecera Idempotency-Key debe contener un UUID válido."); }
        RepositorioPedidosBackend.AutorizadorOperacion autorizador = null;
        if (sesion != null && !tienePermiso(sesion, AccionesSupervisables.ANULAR_FACTURA_COBRADA)) {
            autorizador = () -> {
                var sup = consumirSupervisor(tokenSupervisor, sesion.id(),
                        AccionesSupervisables.ANULAR_FACTURA_COBRADA, idPedido);
                return FormateadorAuditoriaSupervisor.formatear(
                        null, sup.supervisorNombre(), sup.supervisorId(),
                        solicitud.motivo(), null, FormateadorAuditoriaSupervisor.MAX_SALDOS_MOVIMIENTOS);
            };
        }
        ResultadoAnulacionFacturaDto resultadoAnulacion = autorizador != null
                ? repositorio.anularFactura(idPedido, solicitud, clave.toString(), actor.trim(), autorizador)
                : repositorio.anularFactura(idPedido, solicitud, clave.toString(), actor.trim());
        publicarEvento(TopicosEventos.PEDIDOS, Map.of("idPedido", idPedido));
        publicarEvento(TopicosEventos.MESAS, Map.of("idPedido", idPedido));
        publicarEvento(TopicosEventos.HISTORIAL, Map.of("idPedido", idPedido));
        return resultadoAnulacion;
    }

    private static boolean tienePermiso(UsuarioSesionDto sesion, String accion) {
        if (sesion == null) {
            return false;
        }
        return CatalogoRolesPermisos.ROL_ADMINISTRADOR.equals(sesion.rol())
                || (sesion.permisos() != null && sesion.permisos().contains(accion));
    }

    private ServicioAutorizacionSupervisor.AutorizacionSupervisorVerificada consumirSupervisor(
            String tokenSupervisor, int operadorId, String accion, int recursoId) {
        ServicioAutorizacionSupervisor sup = this.servicioSupervisor;
        if (sup == null) {
            throw new ExcepcionApi(CodigoErrorApi.PROHIBIDO,
                    "No tienes permiso para realizar esta acción y la autorización de supervisor no está disponible.");
        }
        return sup.consumirUnUso(tokenSupervisor, operadorId, accion, recursoId);
    }

    public ArqueoCajaDto consultarArqueo(LocalDate fecha) {
        if(fecha==null) throw new ExcepcionApi(CodigoErrorApi.VALIDACION,"La fecha del arqueo es obligatoria.");
        if(fecha.isAfter(LocalDate.now())) throw new ExcepcionApi(CodigoErrorApi.VALIDACION,"No se puede consultar un arqueo futuro.");
        return repositorio.consultarArqueo(fecha);
    }

    public ResultadoCierreCajaDto cerrarCaja(SolicitudCierreCajaDto solicitud,String claveIdempotencia,String actor) {
        Objects.requireNonNull(solicitud,"solicitud de cierre es obligatoria");
        if(actor==null||actor.isBlank()) throw new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO,"La sesión no identifica al usuario.");
        UUID clave;
        try{clave=UUID.fromString(claveIdempotencia==null?"":claveIdempotencia.trim());}
        catch(IllegalArgumentException ex){throw new ExcepcionApi(CodigoErrorApi.VALIDACION,"La cabecera Idempotency-Key debe contener un UUID válido.");}
        ResultadoCierreCajaDto resultadoCierre = repositorio.cerrarCaja(solicitud,clave.toString(),actor.trim());
        publicarEvento(TopicosEventos.HISTORIAL, Map.of());
        publicarEvento(TopicosEventos.DASHBOARD, Map.of());
        return resultadoCierre;
    }

    /** Reimprime el incremento exacto de una marcha ya enviada, sin tocar cuenta ni stock. */
    public ResultadoReimpresionComandaDto reimprimirComanda(int idPedido, int secuencia, String actor) {
        if (idPedido <= 0 || secuencia <= 0) throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "Pedido y comanda deben ser válidos.");
        if (actor == null || actor.isBlank()) throw new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO, "La sesión no identifica al usuario.");
        String actorLimpio = actor.trim();
        ResultadoComandaDto resultado = repositorio.reimprimirComanda(idPedido, secuencia, actorLimpio);
        if (tieneMovimientosImprimibles(resultado)) {
            try {
                impresor.despachar(solicitudImpresionSintetica(resultado), resultado, actorLimpio);
            } catch (RuntimeException ex) {
                LOGGER.log(Level.SEVERE, "La reimpresión se preparó, pero falló su despacho de impresión", ex);
            }
        }
        return new ResultadoReimpresionComandaDto(idPedido, secuencia, true);
    }

    /**
     * Reenvía a cocina una comanda ya enviada como marcha nueva (sin tocar cuenta ni stock).
     * El repositorio aplica el anti-duplicado inteligente: pedido PENDIENTE, marcha origen
     * vigente (última de cocina) y un único reenvío por marcha; si ya se reenvió, devuelve
     * la misma marcha nueva marcada repetida y aquí no se vuelve a imprimir.
     */
    public ResultadoReenvioComandaDto reenviarComanda(int idPedido, int secuencia, String actor) {
        if (idPedido <= 0 || secuencia <= 0) throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "Pedido y comanda deben ser válidos.");
        if (actor == null || actor.isBlank()) throw new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO, "La sesión no identifica al usuario.");
        String actorLimpio = actor.trim();
        ResultadoComandaDto resultado = repositorio.reenviarComanda(idPedido, secuencia, actorLimpio);
        if (!resultado.repetida() && tieneMovimientosImprimibles(resultado)) {
            try {
                impresor.despachar(solicitudImpresionSintetica(resultado), resultado, actorLimpio);
            } catch (RuntimeException ex) {
                LOGGER.log(Level.SEVERE, "El reenvío se guardó, pero falló su despacho de impresión", ex);
            }
        }
        if (!resultado.repetida()) {
            publicarEvento(TopicosEventos.COMANDAS, Map.of("idPedido", idPedido));
        }
        return new ResultadoReenvioComandaDto(idPedido, secuencia, resultado.secuenciaMarcha(), resultado.repetida());
    }

    /**
     * Solicitud sintética solo para el formato del ticket: el impresor usa los movimientos
     * de {@code resultado.comanda()} cuando están presentes, por lo que el ítem es un comodín.
     */
    private static SolicitudComandaDto solicitudImpresionSintetica(ResultadoComandaDto resultado) {
        ItemComandaDto comodin = resultado.comanda().movimientos().stream()
                .filter(m -> m.idPlato() != null && m.idPlato() > 0)
                .findFirst()
                .map(m -> new ItemComandaDto(m.idPlato(), Math.max(1, m.cantidad()), m.comentario(),
                        m.variantes() == null || m.variantes().isBlank() ? List.of() : List.of(), true))
                .orElseGet(() -> new ItemComandaDto(1, 1, "", List.of(), true));
        boolean rapido = resultado.idSala() == 0 && resultado.numeroMesa() == 0;
        return new SolicitudComandaDto(resultado.idSala(), resultado.numeroMesa(), List.of(comodin),
                resultado.versionPedido(), true, rapido ? "RAPIDO" : "MESA");
    }

    private static boolean tieneMovimientosImprimibles(ResultadoComandaDto resultado) {
        return resultado.comanda() != null && !resultado.comanda().movimientos().isEmpty();
    }
}
