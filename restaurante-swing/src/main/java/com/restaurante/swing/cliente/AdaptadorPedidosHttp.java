package com.restaurante.swing.cliente;

import Modelo.ComandaMarcha;
import Modelo.DetallePedido;
import Modelo.MovimientoComanda;
import Modelo.Pedidos;
import Modelo.PedidosRepositorio;
import Modelo.ResultadoPedidoComanda;
import com.restaurante.shared.dto.DetallePedidoDto;
import com.restaurante.shared.dto.ItemComandaDto;
import com.restaurante.shared.dto.PedidoDto;
import com.restaurante.shared.dto.SolicitudComandaDto;
import com.restaurante.shared.dto.SolicitudAnularFugaDto;
import com.restaurante.shared.dto.SolicitudAjustarComandaDto;
import com.restaurante.shared.dto.SolicitudCobroDto;
import com.restaurante.shared.dto.SolicitudAnularFacturaDto;
import com.restaurante.shared.dto.SolicitudCierreCajaDto;
import com.restaurante.shared.dto.ComandaDto;
import com.restaurante.shared.dto.ResultadoComandaDto;
import com.restaurante.shared.dto.ResultadoReenvioComandaDto;
import com.restaurante.shared.dto.ResultadoReimpresionComandaDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

/** Envía altas e incrementos de cuentas al backend y conserva el DAO para consultas/cobro en transición. */
public final class AdaptadorPedidosHttp implements PedidosRepositorio {
    private final ClienteHttpBackend cliente;
    private final Supplier<String> proveedorToken;
    private final PedidosRepositorio legado;
    private final GestorClaveIdempotencia clavesIdempotencia = new GestorClaveIdempotencia();

    public AdaptadorPedidosHttp(ClienteHttpBackend cliente, Supplier<String> proveedorToken, PedidosRepositorio legado) {
        this.cliente = Objects.requireNonNull(cliente, "cliente es obligatorio");
        this.proveedorToken = Objects.requireNonNull(proveedorToken, "proveedorToken es obligatorio");
        this.legado = Objects.requireNonNull(legado, "repositorio legado es obligatorio");
    }

    @Override public boolean soportaCobroFiscalRemoto() { return true; }
    @Override public com.restaurante.shared.dto.ConfiguracionOperativaDto consultarConfiguracionOperativaRemota() {
        return cliente.consultarConfiguracion(tokenActual());
    }

    @Override
    public int registrarPedidoCompleto(Pedidos pedido, List<DetallePedido> detalles) {
        return registrarPedidoCompletoConMarcha(pedido, detalles, true).idPedido();
    }

    @Override
    public ResultadoPedidoComanda registrarPedidoCompletoConMarcha(
            Pedidos pedido, List<DetallePedido> detalles, boolean imprimirComanda) {
        return registrarPedidoCompletoConMarcha(pedido, detalles, imprimirComanda, false);
    }

    @Override
    public ResultadoPedidoComanda registrarPedidoCompletoConMarcha(
            Pedidos pedido, List<DetallePedido> detalles, boolean imprimirComanda, boolean imprimirEnCliente) {
        Objects.requireNonNull(pedido, "pedido es obligatorio");
        List<ItemComandaDto> items = detalles.stream().map(AdaptadorPedidosHttp::aItem).toList();
        String tipoPedido = "RAPIDO".equalsIgnoreCase(pedido.getTipoPedido()) ? "RAPIDO" : "MESA";
        int sala = "RAPIDO".equals(tipoPedido) ? 0 : pedido.getId_sala();
        int numeroMesa = "RAPIDO".equals(tipoPedido) ? 0 : pedido.getNum_mesa();
        var solicitud = new SolicitudComandaDto(sala, numeroMesa, items, 0, imprimirComanda, tipoPedido,
                imprimirEnCliente);
        String mesa = "RAPIDO".equals(tipoPedido)
                ? clavePedidoRapido(pedido.getId() > 0 ? pedido.getId() : System.identityHashCode(pedido))
                : claveMesa(sala, numeroMesa);
        String huella = huella(solicitud);
        String clave = clavesIdempotencia.clavePara(mesa, huella);
        var respuesta = cliente.registrarComanda(tokenActual(), clave, solicitud);
        clavesIdempotencia.olvidar(mesa, huella);
        return new ResultadoPedidoComanda(respuesta.idPedido(), true,
                marchaParaImpresionLocal(respuesta, imprimirComanda, imprimirEnCliente));
    }

    @Override
    public boolean actualizarPedidoCompleto(int idPedido, Pedidos pedido, List<DetallePedido> detalles) {
        return actualizarPedidoCompletoConMarcha(idPedido, pedido, detalles, true).guardado();
    }

    @Override
    public ResultadoPedidoComanda actualizarPedidoCompletoConMarcha(
            int idPedido, Pedidos pedido, List<DetallePedido> detalles, boolean imprimirComanda) {
        return actualizarPedidoCompletoConMarcha(idPedido, pedido, detalles, imprimirComanda, false);
    }

    @Override
    public ResultadoPedidoComanda actualizarPedidoCompletoConMarcha(
            int idPedido, Pedidos pedido, List<DetallePedido> detalles, boolean imprimirComanda,
            boolean imprimirEnCliente) {
        return actualizarPedidoCompletoConMarcha(idPedido, pedido, detalles, imprimirComanda, imprimirEnCliente, null);
    }

    @Override
    public ResultadoPedidoComanda actualizarPedidoCompletoConMarcha(
            int idPedido, Pedidos pedido, List<DetallePedido> detalles, boolean imprimirComanda,
            boolean imprimirEnCliente, Servicio.AutorizacionSupervisorContexto supervisor) {
        PedidoDto actual = cliente.consultarPedidoPendiente(tokenActual(), idPedido);
        Map<Integer, DetallePedidoDto> existentes = new HashMap<>();
        for (DetallePedidoDto detalle : actual.detalles()) existentes.put(detalle.id(), detalle);
        boolean cambio = false;
        for (DetallePedido detalle : detalles) {
            if (detalle.getId() > 0 && !existentes.containsKey(detalle.getId())) {
                throw conflictoEdicion();
            }
            if (detalle.getIdsOpcionesVariantes() != null && !detalle.getIdsOpcionesVariantes().isEmpty()) {
                cambio = true;
            }
        }
        if (!cambio) {
            cambio = !agregadosActuales(actual.detalles()).equals(agregadosDestino(detalles));
        }
        if (!cambio) return new ResultadoPedidoComanda(idPedido, true, null);

        List<ItemComandaDto> destino = new ArrayList<>();
        for (DetallePedido detalle : detalles) {
            destino.add(aItem(detalle));
        }

        String motivoAdj = (supervisor != null && supervisor.motivo() != null && !supervisor.motivo().isBlank())
                ? supervisor.motivo()
                : "Ajuste o anulación de líneas solicitado desde Swing";
        SolicitudAjustarComandaDto solicitud = new SolicitudAjustarComandaDto(actual.version(),
                motivoAdj, destino, imprimirComanda, imprimirEnCliente);
        String mesa = "RAPIDO".equalsIgnoreCase(actual.tipoPedido())
                ? clavePedidoRapido(actual.id()) : claveMesa(actual.idSala(), actual.numeroMesa());
        String huella = huella(solicitud);
        String clave = clavesIdempotencia.clavePara(mesa, huella);
        String tokSup = supervisor != null ? supervisor.tokenRemotoOpcional() : null;
        var respuesta = tokSup != null && !tokSup.isBlank()
                ? cliente.ajustarComanda(tokenActual(), idPedido, clave, solicitud, tokSup)
                : cliente.ajustarComanda(tokenActual(), idPedido, clave, solicitud);
        clavesIdempotencia.olvidar(mesa, huella);
        return new ResultadoPedidoComanda(respuesta.idPedido(), true,
                marchaParaImpresionLocal(respuesta, imprimirComanda, imprimirEnCliente));
    }

    @Override
    public ResultadoPedidoComanda retirarUltimoItemYCancelarCuenta(
            int idPedido, String motivo, String usuario, boolean imprimirComanda,
            boolean imprimirEnCliente, Servicio.AutorizacionSupervisorContexto supervisor) {
        PedidoDto actual = cliente.consultarPedidoPendiente(tokenActual(), idPedido);
        String tokSup = supervisor != null ? supervisor.tokenRemotoOpcional() : null;
        SolicitudAnularFugaDto solicitud = new SolicitudAnularFugaDto(
                actual.version(), motivo, true, imprimirEnCliente);
        ResultadoComandaDto respuesta = cliente.anularFugaConRetiro(tokenActual(), idPedido, solicitud, tokSup);
        return new ResultadoPedidoComanda(respuesta.idPedido(), true,
                marchaParaImpresionLocal(respuesta, imprimirComanda, imprimirEnCliente));
    }

    private static ComandaMarcha marchaParaImpresionLocal(ResultadoComandaDto respuesta, boolean imprimirComanda,
            boolean imprimirEnCliente) {
        if (!imprimirComanda || !imprimirEnCliente || respuesta == null || respuesta.repetida()
                || respuesta.comanda() == null || respuesta.comanda().movimientos().isEmpty()) {
            return null;
        }
        return aMarcha(respuesta.comanda());
    }

    private static ComandaMarcha aMarcha(ComandaDto dto) {
        return new ComandaMarcha(dto.id(), dto.idPedido(), dto.secuencia(),
                ComandaMarcha.Tipo.valueOf(dto.tipo()),
                dto.movimientos().stream()
                        .map(mov -> new MovimientoComanda(
                                MovimientoComanda.Accion.valueOf(mov.accion()), mov.nombre(),
                                mov.cantidad(), mov.comentario(), mov.idPlato(), mov.monedaBase(),
                                mov.precio(), mov.aplicaIva(), mov.precioIncluyeIva(),
                                mov.ivaPorcentaje(), mov.variantes()))
                        .toList());
    }

    private static String claveMesa(int sala, int mesa) { return sala + ":" + mesa; }
    private static String clavePedidoRapido(int idPedido) { return "RAPIDO:" + idPedido; }

    private static String huella(SolicitudComandaDto solicitud) {
        StringBuilder valor = new StringBuilder().append(solicitud.tipoPedido()).append('|')
                .append(solicitud.imprimirComanda()).append('|')
                .append(Boolean.TRUE.equals(solicitud.imprimirEnCliente())).append('|');
        for (ItemComandaDto item : solicitud.items()) {
            valor.append(item.idPlato()).append(':').append(item.cantidad()).append(':')
                    .append(item.comentario()).append(":var=").append(item.idsOpcionesVariantes())
                    .append(":cocina=").append(item.enviarACocina() ? 1 : 0).append('|');
        }
        return valor.toString();
    }

    private static String huella(SolicitudAjustarComandaDto solicitud) {
        StringBuilder valor = new StringBuilder().append(solicitud.versionEsperada()).append('|')
                .append(solicitud.motivo()).append('|').append(solicitud.imprimirComanda()).append('|')
                .append(Boolean.TRUE.equals(solicitud.imprimirEnCliente()));
        for (ItemComandaDto item : solicitud.items()) {
            valor.append('|').append(item.idPlato()).append(':').append(item.cantidad()).append(':')
                    .append(item.comentario()).append(":var=").append(item.idsOpcionesVariantes())
                    .append(":cocina=").append(item.enviarACocina() ? 1 : 0);
        }
        return valor.toString();
    }

    private String tokenActual() {
        String token = proveedorToken.get();
        if (token == null || token.isBlank()) throw new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO, "No hay una sesión remota activa.");
        return token;
    }

    private static ItemComandaDto aItem(DetallePedido detalle) {
        if (detalle == null || detalle.getIdPlato() == null || detalle.getIdPlato() <= 0) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "Cada línea nueva debe identificar un plato del catálogo.");
        }
        return new ItemComandaDto(detalle.getIdPlato(), detalle.getCantidad(), detalle.getComentario(),
                detalle.getIdsOpcionesVariantes(), detalle.isEnviarCocina());
    }

    private static String normalizar(String valor) {
        return Normalizer.normalize(valor == null ? "" : valor.trim().toLowerCase(Locale.ROOT),
                Normalizer.Form.NFC);
    }

    /** Clave natural espejo de la del backend: plato + variantes + comentario + flag cocina. */
    private static String claveNatural(Integer idPlato, String nombre, String variantes,
                                       String comentario, boolean enviarCocina) {
        String plato = idPlato != null && idPlato > 0 ? "id:" + idPlato : "nombre:" + normalizar(nombre);
        return plato + "|var:" + normalizar(variantes) + "|nota:" + normalizar(comentario)
                + "|cocina=" + (enviarCocina ? 1 : 0);
    }

    private static Map<String, Integer> agregadosActuales(List<DetallePedidoDto> detalles) {
        Map<String, Integer> agregados = new HashMap<>();
        for (DetallePedidoDto d : detalles) {
            agregados.merge(claveNatural(d.idPlato(), d.nombre(), d.variantes(), d.comentario(),
                    d.enviarCocina()), d.cantidad(), Integer::sum);
        }
        return agregados;
    }

    private static Map<String, Integer> agregadosDestino(List<DetallePedido> detalles) {
        Map<String, Integer> agregados = new HashMap<>();
        for (DetallePedido d : detalles) {
            // El texto de variantes mostrado en la vista no trae ids: solo la
            // clave por plato/nombre + comentario + flag es comparable aquí.
            agregados.merge(claveNatural(d.getIdPlato(), d.getNombre(), variantesTexto(d),
                    d.getComentario(), d.isEnviarCocina()), d.getCantidad(), Integer::sum);
        }
        return agregados;
    }

    private static String variantesTexto(DetallePedido detalle) {
        // Sin ids de variantes, la línea de la vista conserva el snapshot de
        // texto en getVariantes(); con ids presentes ya se marcó cambio arriba.
        return detalle.getVariantes() == null ? "" : detalle.getVariantes();
    }

    private static Pedidos aPedido(PedidoDto dto) {
        Pedidos pedido = new Pedidos();
        pedido.setId(dto.id());
        pedido.setId_sala(dto.idSala());
        pedido.setNum_mesa(dto.numeroMesa());
        pedido.setSala("RAPIDO".equalsIgnoreCase(dto.tipoPedido()) ? "Pedido rápido" : "Sala " + dto.idSala());
        pedido.setFecha(dto.fecha());
        pedido.setTipoPedido(dto.tipoPedido());
        pedido.setEstado(dto.estado());
        pedido.setVersionPrecio(dto.version());
        pedido.setUsuario(dto.usuario());
        pedido.setIvaPorcentaje(dto.ivaPorcentaje());
        pedido.setSubtotal(dto.subtotal());
        pedido.setIvaMonto(dto.ivaMonto());
        pedido.setTotalDecimal(dto.total());
        pedido.setTasaCambio(dto.tasaCambio());
        pedido.setSubtotalBs(dto.subtotalBs());
        pedido.setIvaBs(dto.ivaBs());
        pedido.setTotalBs(dto.totalBs());
        return pedido;
    }

    private static DetallePedido aDetalle(DetallePedidoDto dto, int idPedido) {
        DetallePedido detalle = new DetallePedido(dto.id(), dto.nombre(), dto.precio(), dto.cantidad(), dto.comentario(), idPedido);
        detalle.setIdPlato(dto.idPlato());
        detalle.setMonedaBase(dto.monedaBase());
        detalle.setAplicaIva(dto.aplicaIva());
        detalle.setPrecioIncluyeIva(dto.precioIncluyeIva());
        detalle.setIvaPorcentaje(dto.ivaPorcentaje());
        detalle.setPrecioCongelado(dto.precioCongelado());
        detalle.setVariantes(dto.variantes());
        detalle.setEnviarCocina(dto.enviarCocina());
        return detalle;
    }

    private static ExcepcionApi conflictoEdicion() {
        return new ExcepcionApi(CodigoErrorApi.CONFLICTO,
                "La cuenta cambió desde la consulta; actualiza la mesa antes de ajustar sus líneas.");
    }

    @Override
    public int verificarStado(int mesa, int idSala) {
        return cliente.listarPedidosPendientes(tokenActual(), idSala).stream()
                .filter(p -> p.numeroMesa() == mesa)
                .mapToInt(PedidoDto::id)
                .findFirst().orElse(0);
    }
    @Override
    public Pedidos verPedido(int idPedido) {
        try {
            return aPedido(cliente.consultarPedidoPendiente(tokenActual(), idPedido));
        } catch (ExcepcionApi ex) {
            if (ex.getCodigo() == CodigoErrorApi.NO_ENCONTRADO) {
                return aPedido(cliente.consultarDocumento(tokenActual(), idPedido));
            }
            throw ex;
        }
    }

    @Override
    public List<DetallePedido> verPedidoDetalle(int idPedido) {
        try {
            return cliente.consultarPedidoPendiente(tokenActual(), idPedido).detalles().stream()
                    .map(dto -> aDetalle(dto, idPedido))
                    .toList();
        } catch (ExcepcionApi ex) {
            if (ex.getCodigo() == CodigoErrorApi.NO_ENCONTRADO) {
                return cliente.consultarDocumento(tokenActual(), idPedido).detalles().stream()
                        .map(dto -> aDetalle(dto, idPedido))
                        .toList();
            }
            throw ex;
        }
    }
    @Override public List<DetallePedido> finalizarPedido(int idPedido) { return legado.finalizarPedido(idPedido); }
    @Override public boolean actualizarEstado(int idPedido) { return legado.actualizarEstado(idPedido); }
    @Override public List<Pedidos> listarPedidos() {
        return cliente.listarHistorialPedidos(tokenActual()).stream()
                .map(AdaptadorPedidosHttp::aPedido)
                .toList();
    }
    @Override public ComandaMarcha obtenerComandaMarcha(long idMarcha) { return legado.obtenerComandaMarcha(idMarcha); }
    @Override public List<ComandaMarcha> listarComandasMarchas(int idPedido) {
        try {
            return cliente.consultarComandasEnviadas(tokenActual(), idPedido).stream()
                    .map(dto -> new ComandaMarcha(dto.numeroMarcha(), idPedido, dto.numeroMarcha(),
                            ComandaMarcha.Tipo.valueOf(dto.tipo()),
                            dto.movimientos().stream()
                                    .map(mov -> new MovimientoComanda(
                                            MovimientoComanda.Accion.valueOf(mov.accion()), mov.nombre(),
                                            mov.cantidad(), mov.comentario(), mov.idPlato(), mov.monedaBase(),
                                            mov.precio(), mov.aplicaIva(), mov.precioIncluyeIva(),
                                            mov.ivaPorcentaje(), mov.variantes()))
                                    .toList()))
                    .toList();
        } catch (ExcepcionApi ex) {
            if (ex.getCodigo() == CodigoErrorApi.NO_ENCONTRADO) return List.of();
            throw ex;
        }
    }

    /** La reimpresión la despacha el backend a la impresora de cocina; aquí solo se solicita. */
    @Override
    public ResultadoReimpresionComandaDto reimprimirComanda(int idPedido, int secuencia, String actor) {
        return cliente.reimprimirComanda(tokenActual(), idPedido, secuencia);
    }

    /** El backend crea la marcha nueva (con anti-duplicado) y la imprime; aquí solo se solicita. */
    @Override
    public ResultadoReenvioComandaDto reenviarComanda(int idPedido, int secuencia, String actor) {
        return cliente.reenviarComanda(tokenActual(), idPedido, secuencia);
    }

    @Override
    public Map<Integer, Integer> contarMesasOcupadasPorSala() {
        Map<Integer, Integer> conteo = new HashMap<>();
        cliente.listarPedidosPendientes(tokenActual(), null).stream().filter(p -> "MESA".equalsIgnoreCase(p.tipoPedido()))
                .forEach(p -> conteo.merge(p.idSala(), 1, Integer::sum));
        try {
            cliente.listarMesas(tokenActual(), null).stream()
                    .filter(com.restaurante.shared.dto.MesaDto::esMesaUnidaSecundaria)
                    .forEach(m -> conteo.merge(m.idSala(), 1, Integer::sum));
        } catch (RuntimeException ignored) {
            // Compatibilidad con mocks/entornos sin endpoint /api/v1/mesas
        }
        return Map.copyOf(conteo);
    }

    @Override
    public Map<Integer, com.restaurante.shared.dto.MesaUnidaDto> consultarMesasUnidasEnSala(int idSala) {
        if (idSala <= 0) return Map.of();
        try {
            Map<Integer, com.restaurante.shared.dto.MesaUnidaDto> unidas = new HashMap<>();
            for (com.restaurante.shared.dto.MesaDto m : cliente.listarMesasDeSala(tokenActual(), idSala)) {
                if (m.esMesaUnidaSecundaria() && m.idSalaUnidaA() != null && m.numMesaUnidaA() != null) {
                    unidas.put(m.numMesa(), new com.restaurante.shared.dto.MesaUnidaDto(
                            m.idSala(), m.numMesa(), m.idPedidoUnidaA(), m.idSalaUnidaA(), m.numMesaUnidaA()));
                }
            }
            return Map.copyOf(unidas);
        } catch (RuntimeException ignored) {
            return Map.of();
        }
    }

    @Override
    public Map<Integer, String> consultarMesonerosMesasPendientes(int idSala) {
        Map<Integer, String> mesoneros = new HashMap<>();
        cliente.listarPedidosPendientes(tokenActual(), idSala).stream().filter(p -> "MESA".equalsIgnoreCase(p.tipoPedido())).forEach(p ->
                mesoneros.put(p.numeroMesa(), p.usuario() == null ? "" : p.usuario()));
        return Map.copyOf(mesoneros);
    }

    @Override
    public Map<Integer, PedidosRepositorio.InfoMesaResumen> consultarDetalleMesasPendientes(int idSala) {
        Map<Integer, PedidosRepositorio.InfoMesaResumen> resumenes = new HashMap<>();
        cliente.listarPedidosPendientes(tokenActual(), idSala).stream().filter(p -> "MESA".equalsIgnoreCase(p.tipoPedido())).forEach(p -> resumenes.put(p.numeroMesa(),
                new PedidosRepositorio.InfoMesaResumen(p.numeroMesa(), p.id(), p.usuario() == null ? "" : p.usuario(),
                        p.total(), p.totalBs(), p.fecha() == null ? "" : p.fecha())));
        return Map.copyOf(resumenes);
    }

    @Override
    public boolean anularPedidoConAuditoria(int idPedido, String motivo, String usuario) {
        try {
            PedidoDto pendiente = cliente.consultarPedidoPendiente(tokenActual(), idPedido);
            cliente.anularFuga(tokenActual(), idPedido, new SolicitudAnularFugaDto(pendiente.version(), motivo));
            return true;
        } catch (ExcepcionApi ex) {
            if (ex.getCodigo() == CodigoErrorApi.NO_ENCONTRADO) {
                // Facturas finalizadas siguen en el flujo fiscal de fase 6.
                return legado.anularPedidoConAuditoria(idPedido, motivo, usuario);
            }
            throw ex;
        }
    }

    @Override public boolean anularFacturaCobradaConDevolucion(int idPedido, String motivo, String usuario) {
        throw new UnsupportedOperationException("La anulación fiscal remota requiere la versión del pedido.");
    }

    @Override
    public com.restaurante.shared.dto.ResultadoCambiarMesaDto cambiarMesa(
            int idPedido, com.restaurante.shared.dto.SolicitudCambiarMesaDto solicitud, String actor) {
        return cliente.cambiarMesa(tokenActual(), idPedido, solicitud);
    }

    @Override
    public com.restaurante.shared.dto.ResultadoUnirMesasDto unirMesas(
            int idPedidoOrigen, com.restaurante.shared.dto.SolicitudUnirMesasDto solicitud, String actor) {
        return cliente.unirMesas(tokenActual(), idPedidoOrigen, solicitud);
    }

    @Override
    public com.restaurante.shared.dto.ResultadoDesvincularMesaDto desvincularMesaUnida(
            int idSala, int numMesa, String actor) {
        return cliente.desvincularMesaUnida(tokenActual(), idSala, numMesa);
    }

    @Override
    public com.restaurante.shared.dto.ResultadoAnexarMesaLibreDto anexarMesaLibre(
            int idPedidoPrincipal, com.restaurante.shared.dto.SolicitudAnexarMesaLibreDto solicitud, String actor) {
        return cliente.anexarMesaLibre(tokenActual(), idPedidoPrincipal, solicitud);
    }

    @Override
    public java.util.List<com.restaurante.shared.dto.MesaUnidaDto> consultarAnexasDePedido(int idPedidoPrincipal) {
        if (idPedidoPrincipal <= 0) return java.util.List.of();
        try {
            return cliente.listarMesas(tokenActual(), null).stream()
                    .filter(m -> m.esMesaUnidaSecundaria()
                            && m.idPedidoUnidaA() != null && m.idPedidoUnidaA() == idPedidoPrincipal
                            && m.idSalaUnidaA() != null && m.numMesaUnidaA() != null)
                    .map(m -> new com.restaurante.shared.dto.MesaUnidaDto(
                            m.idSala(), m.numMesa(), m.idPedidoUnidaA(), m.idSalaUnidaA(), m.numMesaUnidaA()))
                    .toList();
        } catch (RuntimeException ignored) {
            return java.util.List.of();
        }
    }

    @Override
    public boolean marcarMesaLista(int idSala, int numMesa, String actor) {
        return cliente.marcarMesaLista(tokenActual(), idSala, numMesa);
    }

    @Override
    public java.util.Set<Integer> consultarMesasPorLimpiarEnSala(int idSala) {
        if (idSala <= 0) return java.util.Set.of();
        try {
            return cliente.listarMesas(tokenActual(), idSala).stream()
                    .filter(com.restaurante.shared.dto.MesaDto::porLimpiar)
                    .map(com.restaurante.shared.dto.MesaDto::numMesa)
                    .collect(java.util.stream.Collectors.toUnmodifiableSet());
        } catch (RuntimeException ignored) {
            return java.util.Set.of();
        }
    }

    @Override
    public long marcarPreFacturaPersistida(int idPedido) {
        if (idPedido <= 0) return 0L;
        return cliente.marcarPreFactura(tokenActual(), idPedido);
    }

    @Override
    public java.util.Map<Integer, Long> consultarPreFacturasActivas() {
        try {
            long ahora = System.currentTimeMillis();
            java.util.Map<Integer, Long> mapa = new java.util.LinkedHashMap<>();
            for (var m : cliente.listarMesas(tokenActual(), null)) {
                if (m.idPedidoPendiente() != null && m.minutosPreFactura() != null) {
                    mapa.put(m.idPedidoPendiente(), Math.max(1L, ahora - m.minutosPreFactura() * 60_000L));
                }
            }
            return java.util.Collections.unmodifiableMap(mapa);
        } catch (RuntimeException ignored) {
            return java.util.Map.of();
        }
    }

    @Override
    public String actualizarAliasPedido(int idPedido, String alias, String actor) {
        return cliente.actualizarAliasPedido(tokenActual(), idPedido, alias);
    }

    @Override
    public java.util.Map<Integer, String> consultarAliasActivos() {
        try {
            java.util.Map<Integer, String> mapa = new java.util.LinkedHashMap<>();
            for (var m : cliente.listarMesas(tokenActual(), null)) {
                if (m.idPedidoPendiente() != null && m.aliasGrupo() != null && !m.aliasGrupo().isBlank()) {
                    mapa.put(m.idPedidoPendiente(), m.aliasGrupo().trim());
                }
            }
            return java.util.Collections.unmodifiableMap(mapa);
        } catch (RuntimeException ignored) {
            return java.util.Map.of();
        }
    }

    @Override
    public com.restaurante.shared.dto.ResultadoTransferirItemsDto transferirItems(
            int idPedidoOrigen, com.restaurante.shared.dto.SolicitudTransferirItemsDto solicitud, String actor) {
        return cliente.transferirItems(tokenActual(), idPedidoOrigen, solicitud);
    }

    @Override
    public com.restaurante.shared.dto.ResultadoDividirCuentaDto dividirCuenta(
            int idPedidoOrigen, com.restaurante.shared.dto.SolicitudDividirCuentaDto solicitud, String actor) {
        return cliente.dividirCuenta(tokenActual(), idPedidoOrigen, solicitud);
    }

    @Override
    public com.restaurante.shared.dto.ResultadoReasignarMesoneroDto reasignarMesonero(
            int idPedido, com.restaurante.shared.dto.SolicitudReasignarMesoneroDto solicitud, String actor) {
        return cliente.reasignarMesonero(tokenActual(), idPedido, solicitud);
    }

    @Override
    public boolean anularPedidoConAuditoria(int idPedido, String motivo, String usuario,
            Servicio.AutorizacionSupervisorContexto supervisor) {
        PedidoDto actual = cliente.consultarPedidoPendiente(tokenActual(), idPedido);
        String tokSup = supervisor != null ? supervisor.tokenRemotoOpcional() : null;
        if (tokSup != null && !tokSup.isBlank()) {
            cliente.anularFuga(tokenActual(), idPedido, new SolicitudAnularFugaDto(actual.version(), motivo), tokSup);
        } else {
            cliente.anularFuga(tokenActual(), idPedido, new SolicitudAnularFugaDto(actual.version(), motivo));
        }
        return true;
    }

    @Override public com.restaurante.shared.dto.ResultadoCobroDto cobrarFiscal(int idPedido, String clave,
            SolicitudCobroDto solicitud) {
        return cliente.cobrarPedido(tokenActual(), idPedido, clave, solicitud);
    }

    @Override public com.restaurante.shared.dto.ResultadoCobroDto cobrarFiscal(int idPedido, String clave,
            SolicitudCobroDto solicitud, Servicio.AutorizacionSupervisorContexto supervisor) {
        String tokSup = supervisor != null ? supervisor.tokenRemotoOpcional() : null;
        return tokSup != null && !tokSup.isBlank()
                ? cliente.cobrarPedido(tokenActual(), idPedido, clave, solicitud, tokSup)
                : cliente.cobrarPedido(tokenActual(), idPedido, clave, solicitud);
    }

    @Override public com.restaurante.shared.dto.ResultadoAnulacionFacturaDto anularFacturaFiscal(int idPedido,
            int versionEsperada, String clave, String motivo) {
        return cliente.anularFactura(tokenActual(), idPedido, clave,
                new SolicitudAnularFacturaDto(versionEsperada, motivo));
    }

    @Override public com.restaurante.shared.dto.ResultadoAnulacionFacturaDto anularFacturaFiscal(int idPedido,
            int versionEsperada, String clave, String motivo,
            Servicio.AutorizacionSupervisorContexto supervisor) {
        String tokSup = supervisor != null ? supervisor.tokenRemotoOpcional() : null;
        SolicitudAnularFacturaDto sol = new SolicitudAnularFacturaDto(versionEsperada, motivo);
        return tokSup != null && !tokSup.isBlank()
                ? cliente.anularFactura(tokenActual(), idPedido, clave, sol, tokSup)
                : cliente.anularFactura(tokenActual(), idPedido, clave, sol);
    }

    @Override public com.restaurante.shared.dto.ArqueoCajaDto consultarArqueoRemoto(java.time.LocalDate fecha) {
        return cliente.consultarArqueo(tokenActual(), fecha);
    }

    @Override public com.restaurante.shared.dto.ResultadoCierreCajaDto cerrarCajaRemoto(String clave,
            SolicitudCierreCajaDto solicitud) {
        return cliente.cerrarCaja(tokenActual(), clave, solicitud);
    }

    @Override public boolean anularPedido(int idPedido) { return legado.anularPedido(idPedido); }
}
