package com.restaurante.backend.operacion;

import com.restaurante.backend.eventos.BusEventos;
import com.restaurante.backend.eventos.TopicosEventos;

import com.restaurante.shared.dto.AuditoriaPedidoDto;
import com.restaurante.shared.dto.ClienteResumenDto;
import com.restaurante.shared.dto.ComandaCocinaDto;
import com.restaurante.shared.dto.DashboardGerencialDto;
import com.restaurante.shared.dto.EstadoCocinaDto;
import com.restaurante.shared.dto.FacturaClienteDto;
import com.restaurante.shared.dto.ItemCocinaDto;
import com.restaurante.shared.dto.ItemEstadisticaMesoneroDto;
import com.restaurante.shared.dto.ItemInventarioDto;
import com.restaurante.shared.dto.SolicitudInformeDto;
import com.restaurante.shared.dto.ItemVentaProductoDto;
import com.restaurante.shared.dto.LibroVentasDto;
import com.restaurante.shared.dto.MatrizPermisosRolDto;
import com.restaurante.shared.dto.MesoneroDetalleDto;
import com.restaurante.shared.dto.MesoneroResumenDto;
import com.restaurante.shared.dto.MovimientoInventarioDto;
import com.restaurante.shared.dto.PreferenciaTablaDto;
import com.restaurante.shared.dto.RegistroLibroVentaDto;
import com.restaurante.shared.dto.RespaldoCreadoDto;
import com.restaurante.shared.dto.ResumenFiscalVentasDto;
import com.restaurante.shared.dto.ResumenVentasDto;
import com.restaurante.shared.dto.SolicitudCambiarContrasenaDto;
import com.restaurante.shared.dto.SolicitudCrearUsuarioDto;
import com.restaurante.shared.dto.SolicitudDespachoCocinaDto;
import com.restaurante.shared.dto.SolicitudMesoneroDto;
import com.restaurante.shared.dto.SolicitudMovimientoInventarioDto;
import com.restaurante.shared.dto.TicketAnuladoReporteDto;
import com.restaurante.shared.dto.UsuarioResumenDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import com.restaurante.shared.seguridad.CatalogoRolesPermisos;
import com.restaurante.shared.seguridad.CodificadorContrasenaPbkdf2;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

/** Servicio de negocio en el backend para clientes, usuarios/roles, dashboard, libro SENIAT, auditoría y KDS. */
public final class ServicioOperacionBackend {

    private static final String CLAVE_KDS_DESPACHADOS = "kds.pedidos_despachados";
    private static final String CLAVE_KDS_ITEMS_LISTOS = "kds.items_listos";

    private final RepositorioOperacionBackend repositorio;
    private final CodificadorContrasenaPbkdf2 codificador;
    private final Clock clock;
    private final Set<Integer> kdsPedidosDespachados = ConcurrentHashMap.newKeySet();
    private final Set<Integer> kdsItemsListos = ConcurrentHashMap.newKeySet();
    private final Map<Integer, Integer> kdsConteoItems = new ConcurrentHashMap<>();
    private final AtomicBoolean kdsHidratado = new AtomicBoolean(false);
    private BusEventos busEventos;
    private ServicioRespaldoBackend servicioRespaldo;

    public ServicioOperacionBackend conBusEventos(BusEventos busEventos) {
        this.busEventos = busEventos;
        return this;
    }

    public ServicioOperacionBackend conServicioRespaldo(ServicioRespaldoBackend servicioRespaldo) {
        this.servicioRespaldo = servicioRespaldo;
        return this;
    }

    public RespaldoCreadoDto crearRespaldo() {
        if (servicioRespaldo == null) {
            throw new ExcepcionApi(CodigoErrorApi.ERROR_INTERNO,
                    "Servicio de respaldo no configurado en el backend.");
        }
        return servicioRespaldo.crearRespaldo();
    }

    private void publicar(String topico) {
        if (busEventos != null) {
            busEventos.publicar(topico);
        }
    }

    public ServicioOperacionBackend(
            RepositorioOperacionBackend repositorio,
            CodificadorContrasenaPbkdf2 codificador,
            Clock clock
    ) {
        this.repositorio = Objects.requireNonNull(repositorio, "repositorio es obligatorio");
        this.codificador = Objects.requireNonNull(codificador, "codificador es obligatorio");
        this.clock = Objects.requireNonNull(clock, "clock es obligatorio");
    }

    public List<ClienteResumenDto> buscarClientes(String criterio) {
        return repositorio.buscarClientes(criterio);
    }

    public List<FacturaClienteDto> listarFacturasCliente(String criterio) {
        return repositorio.listarFacturasCliente(criterio);
    }

    public List<FacturaClienteDto> listarFacturasRecientesDelDia() {
        return repositorio.listarFacturasRecientesDelDia();
    }

    public List<UsuarioResumenDto> listarUsuarios() {
        return repositorio.listarUsuarios();
    }

    public UsuarioResumenDto crearUsuario(SolicitudCrearUsuarioDto solicitud) {
        if (solicitud == null) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "La solicitud de usuario es obligatoria.");
        }
        if (repositorio.existeCorreoUsuario(solicitud.correo())) {
            throw new ExcepcionApi(CodigoErrorApi.CONFLICTO, "Ya existe un usuario registrado con ese correo.");
        }
        String hash = codificador.hash(solicitud.pass().toCharArray());
        int id = repositorio.crearUsuario(solicitud.nombre(), solicitud.correo(), hash, solicitud.rol());
        publicar(TopicosEventos.USUARIOS);
        return new UsuarioResumenDto(id, solicitud.nombre(), solicitud.correo(), solicitud.rol(), true);
    }

    public void cambiarContrasena(int idUsuario, SolicitudCambiarContrasenaDto solicitud) {
        if (idUsuario <= 0 || solicitud == null) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "Datos inválidos para cambiar contraseña.");
        }
        String hash = codificador.hash(solicitud.nuevaContrasena().toCharArray());
        if (!repositorio.cambiarContrasenaUsuario(idUsuario, hash)) {
            throw new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO, "Usuario no encontrado.");
        }
        publicar(TopicosEventos.USUARIOS);
    }

    public void cambiarEstadoUsuario(int idUsuario, int actorId, boolean activo) {
        if (idUsuario <= 0) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "Identificador de usuario inválido.");
        }
        if (!activo && idUsuario == actorId) {
            throw new ExcepcionApi(CodigoErrorApi.CONFLICTO, "No puede desactivar su propio usuario en sesión.");
        }
        if (!activo && repositorio.esAdministradorPrimario(idUsuario)) {
            throw new ExcepcionApi(CodigoErrorApi.CONFLICTO, "No se puede desactivar al Administrador primario.");
        }
        if (!repositorio.cambiarEstadoUsuario(idUsuario, activo)) {
            throw new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO, "Usuario no encontrado.");
        }
        publicar(TopicosEventos.USUARIOS);
    }

    public void eliminarUsuario(int idUsuario, int actorId) {
        if (idUsuario <= 0) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "Identificador de usuario inválido.");
        }
        if (idUsuario == actorId) {
            throw new ExcepcionApi(CodigoErrorApi.CONFLICTO, "No puede eliminar su propio usuario en sesión.");
        }
        if (repositorio.esAdministradorPrimario(idUsuario)) {
            throw new ExcepcionApi(CodigoErrorApi.CONFLICTO, "No se puede eliminar al Administrador primario.");
        }
        if (!repositorio.eliminarUsuario(idUsuario)) {
            throw new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO, "Usuario no encontrado.");
        }
        publicar(TopicosEventos.USUARIOS);
    }

    public MatrizPermisosRolDto obtenerPermisosRol(String rol) {
        if (!CatalogoRolesPermisos.esRolReconocido(rol)) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "Rol no reconocido.");
        }
        String rolNorm = rol.trim();
        Map<String, String> valores = repositorio.obtenerMatrizPermisosConfig();
        Set<String> activos = CatalogoRolesPermisos.resolverPermisos(rolNorm, valores);
        Map<String, Boolean> mapa = new LinkedHashMap<>();
        for (CatalogoRolesPermisos.AccionDefinida accion : CatalogoRolesPermisos.acciones()) {
            mapa.put(accion.nombre(), activos.contains(accion.nombre()));
        }
        return new MatrizPermisosRolDto(rolNorm, mapa);
    }

    public MatrizPermisosRolDto guardarPermisosRol(String rol, MatrizPermisosRolDto solicitud) {
        if (!CatalogoRolesPermisos.esRolReconocido(rol) || CatalogoRolesPermisos.ROL_ADMINISTRADOR.equalsIgnoreCase(rol.trim())) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El rol seleccionado no puede modificarse.");
        }
        if (solicitud == null || solicitud.permisos() == null) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "La matriz de permisos es obligatoria.");
        }
        String rolNorm = rol.trim();
        Map<String, String> claves = new LinkedHashMap<>();
        Map<String, Boolean> resultado = new LinkedHashMap<>();
        for (CatalogoRolesPermisos.AccionDefinida accion : CatalogoRolesPermisos.acciones()) {
            Boolean valor = solicitud.permisos().get(accion.nombre());
            if (valor == null) {
                throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "Falta el permiso: " + accion.nombre());
            }
            if (accion.soloAdministrador() && valor) {
                throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                        "El permiso " + accion.nombre() + " está reservado al Administrador.");
            }
            claves.put(CatalogoRolesPermisos.claveConfiguracion(rolNorm, accion.nombre()), valor ? "1" : "0");
            resultado.put(accion.nombre(), valor);
        }
        repositorio.guardarPermisosRol(claves);
        return new MatrizPermisosRolDto(rolNorm, resultado);
    }

    public DashboardGerencialDto obtenerDashboardGerencial() {
        return repositorio.obtenerDashboardGerencial();
    }

    public ResumenVentasDto obtenerResumenVentas(LocalDate desde, LocalDate hasta, String usuarioEmisor) {
        LocalDate fDesde = desde != null ? desde : LocalDate.now(clock);
        LocalDate fHasta = hasta != null ? hasta : fDesde;
        if (fHasta.isBefore(fDesde)) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "La fecha final no puede ser anterior a la inicial.");
        }
        return repositorio.obtenerResumenVentas(fDesde, fHasta, usuarioEmisor);
    }

    public LibroVentasDto consultarLibroVentas(int ano, int mes, String periodo) {
        if (ano < 2000 || ano > 2100 || mes < 1 || mes > 12) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "Período fiscal inválido (año/mes).");
        }
        String per = periodo != null ? periodo.trim().toUpperCase(java.util.Locale.ROOT) : "MES_COMPLETO";
        LocalDate desde = "SEGUNDA_QUINCENA".equals(per) ? LocalDate.of(ano, mes, 16) : LocalDate.of(ano, mes, 1);
        YearMonth ym = YearMonth.of(ano, mes);
        LocalDate hasta = "PRIMERA_QUINCENA".equals(per) ? LocalDate.of(ano, mes, 15) : ym.atEndOfMonth();

        List<RegistroLibroVentaDto> registros = repositorio.consultarLibroVentas(desde, hasta);
        ResumenFiscalVentasDto resumen = calcularResumenFiscal(registros);
        List<Integer> saltos = detectarSaltosCorrelativo(registros);
        return new LibroVentasDto(registros, resumen, saltos);
    }

    static ResumenFiscalVentasDto calcularResumenFiscal(List<RegistroLibroVentaDto> registros) {
        if (registros == null || registros.isEmpty()) {
            return new ResumenFiscalVentasDto(0, 0, 0,
                    BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                    BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                    BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
        }
        int emitidas = 0;
        int anuladas = 0;
        BigDecimal exentas = BigDecimal.ZERO;
        BigDecimal baseGen = BigDecimal.ZERO;
        BigDecimal debitoGen = BigDecimal.ZERO;
        BigDecimal baseRed = BigDecimal.ZERO;
        BigDecimal debitoRed = BigDecimal.ZERO;
        BigDecimal baseAdic = BigDecimal.ZERO;
        BigDecimal debitoAdic = BigDecimal.ZERO;
        BigDecimal totalVentas = BigDecimal.ZERO;
        BigDecimal retenido = BigDecimal.ZERO;
        BigDecimal igtf = BigDecimal.ZERO;
        for (RegistroLibroVentaDto r : registros) {
            if ("03-ANU".equalsIgnoreCase(r.tipoTransaccion())) {
                anuladas++;
            } else {
                emitidas++;
            }
            exentas = exentas.add(r.ventasExentasBs());
            baseGen = baseGen.add(r.baseImponibleBs());
            debitoGen = debitoGen.add(r.ivaBs());
            baseRed = baseRed.add(r.baseImponibleReducidaBs());
            debitoRed = debitoRed.add(r.ivaReducidoBs());
            baseAdic = baseAdic.add(r.baseImponibleAdicionalBs());
            debitoAdic = debitoAdic.add(r.ivaAdicionalBs());
            totalVentas = totalVentas.add(r.totalVentasBs());
            retenido = retenido.add(r.ivaRetenidoBs());
            igtf = igtf.add(r.igtfPercibidoBs());
        }
        return new ResumenFiscalVentasDto(
                registros.size(), emitidas, anuladas,
                exentas.setScale(2, RoundingMode.HALF_UP),
                baseGen.setScale(2, RoundingMode.HALF_UP),
                debitoGen.setScale(2, RoundingMode.HALF_UP),
                baseRed.setScale(2, RoundingMode.HALF_UP),
                debitoRed.setScale(2, RoundingMode.HALF_UP),
                baseAdic.setScale(2, RoundingMode.HALF_UP),
                debitoAdic.setScale(2, RoundingMode.HALF_UP),
                totalVentas.setScale(2, RoundingMode.HALF_UP),
                retenido.setScale(2, RoundingMode.HALF_UP),
                igtf.setScale(2, RoundingMode.HALF_UP)
        );
    }

    static List<Integer> detectarSaltosCorrelativo(List<RegistroLibroVentaDto> registros) {
        if (registros == null || registros.size() < 2) {
            return List.of();
        }
        List<Integer> faltantes = new ArrayList<>();
        Integer anterior = null;
        for (RegistroLibroVentaDto reg : registros) {
            try {
                int actual = Integer.parseInt(reg.nroFactura());
                if (anterior != null && actual > anterior + 1) {
                    for (int s = anterior + 1; s < actual; s++) {
                        faltantes.add(s);
                    }
                }
                anterior = actual;
            } catch (NumberFormatException ignored) {
            }
        }
        return faltantes;
    }

    public List<TicketAnuladoReporteDto> consultarTicketsAnulados(
            LocalDate desde, LocalDate hasta, Integer numMesa, String usuario, String tipo, String textoBusqueda) {
        return repositorio.consultarTicketsAnulados(desde, hasta, numMesa, usuario, tipo, textoBusqueda);
    }

    public List<String> listarUsuariosInvolucradosAnulados() {
        return repositorio.listarUsuariosInvolucradosAnulados();
    }

    public List<AuditoriaPedidoDto> listarAuditoriaPedidos(Integer idPedido, int limite) {
        return repositorio.listarAuditoriaPedidos(idPedido, limite);
    }

    public boolean registrarAuditoriaPedido(
            com.restaurante.shared.dto.SolicitudRegistrarAuditoriaPedidoDto sol, String actorFallback) {
        if (sol == null || sol.idPedido() <= 0) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El identificador del pedido es obligatorio.");
        }
        if (sol.motivo() == null || sol.motivo().isBlank()) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "Debe indicar el motivo del evento de auditoría.");
        }
        String usr = (sol.usuario() != null && !sol.usuario().isBlank())
                ? sol.usuario().trim()
                : (actorFallback != null && !actorFallback.isBlank() ? actorFallback.trim() : "Sistema");
        String acc = (sol.accion() != null && !sol.accion().isBlank()) ? sol.accion().trim() : "REIMPRESION";
        return repositorio.registrarAuditoriaPedido(sol.idPedido(), acc, sol.motivo().trim(), usr);
    }

    public List<MesoneroResumenDto> listarMesonerosActivos() {
        return repositorio.listarMesonerosActivos();
    }

    public List<MesoneroDetalleDto> listarMesonerosTodos() {
        return repositorio.listarMesonerosTodos();
    }

    public MesoneroDetalleDto registrarMesonero(SolicitudMesoneroDto solicitud) {
        validarSolicitudMesonero(solicitud, true);
        MesoneroDetalleDto registrado = repositorio.registrarMesonero(solicitud);
        publicar(TopicosEventos.USUARIOS);
        return registrado;
    }

    public MesoneroDetalleDto modificarMesonero(int id, SolicitudMesoneroDto solicitud) {
        if (id <= 0) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El identificador del mesonero debe ser positivo.");
        }
        validarSolicitudMesonero(solicitud, false);
        MesoneroDetalleDto modificado = repositorio.modificarMesonero(id, solicitud);
        publicar(TopicosEventos.USUARIOS);
        return modificado;
    }

    public void cambiarEstadoMesonero(int id, boolean activo) {
        if (id <= 0) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El identificador del mesonero debe ser positivo.");
        }
        repositorio.cambiarEstadoMesonero(id, activo);
        publicar(TopicosEventos.USUARIOS);
    }

    public void eliminarMesonero(int id) {
        if (id <= 0) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El identificador del mesonero debe ser positivo.");
        }
        repositorio.eliminarMesonero(id);
        publicar(TopicosEventos.USUARIOS);
    }

    private void validarSolicitudMesonero(SolicitudMesoneroDto solicitud, boolean pinObligatorio) {
        if (solicitud == null) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "Los datos del mesonero son obligatorios.");
        }
        if (solicitud.nombreCompleto().isBlank()) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El nombre completo del mesonero es obligatorio.");
        }
        if (solicitud.cedula().isBlank()) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "La cédula o documento del mesonero es obligatorio.");
        }
        String pin = solicitud.pin();
        if (pinObligatorio && pin.isBlank()) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El PIN del mesonero es obligatorio (4 a 40 dígitos numéricos).");
        }
        if (!pin.isBlank() && !pin.matches("\\d{4,40}")) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El PIN del mesonero debe contener solo dígitos numéricos (4 a 40 dígitos).");
        }
    }

    public EstadoCocinaDto obtenerEstadoCocina(boolean habilitada) {
        if (!habilitada) {
            return new EstadoCocinaDto(true, false, clock.millis(), 0, List.of());
        }
        asegurarKdsHidratado();
        List<RepositorioOperacionBackend.ComandaCocinaRow> filas = repositorio.listarComandasPendientesCocina();
        List<ComandaCocinaDto> comandas = new ArrayList<>();
        int activas = 0;
        for (RepositorioOperacionBackend.ComandaCocinaRow fila : filas) {
            int cantActual = fila.items().size();
            Integer cantPrevia = kdsConteoItems.put(fila.idPedido(), cantActual);
            if (cantPrevia != null && cantActual > cantPrevia) {
                kdsPedidosDespachados.remove(fila.idPedido());
            }
            boolean despachada = kdsPedidosDespachados.contains(fila.idPedido());
            if (!despachada) {
                activas++;
            }
            String urgencia = fila.minutosTranscurridos() < 10
                    ? "NORMAL"
                    : (fila.minutosTranscurridos() < 20 ? "ADVERTENCIA" : "URGENTE");
            List<ItemCocinaDto> items = fila.items().stream()
                    .map(it -> new ItemCocinaDto(it.id(), it.nombre(), it.cantidad(), it.comentario(),
                            it.variantes(), kdsItemsListos.contains(it.id())))
                    .toList();
            comandas.add(new ComandaCocinaDto(
                    fila.idPedido(),
                    fila.numMesa(),
                    fila.tipoPedido(),
                    fila.sala(),
                    fila.mesonero(),
                    fila.minutosTranscurridos(),
                    urgencia,
                    despachada,
                    items
            ));
        }
        return new EstadoCocinaDto(true, true, clock.millis(), activas, comandas);
    }

    public Map<String, Object> despacharCocina(SolicitudDespachoCocinaDto solicitud) {
        if (solicitud == null) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "Payload vacío.");
        }
        asegurarKdsHidratado();
        String accion = solicitud.accion();
        if (accion.isBlank()) {
            accion = (solicitud.idDetalle() > 0 && solicitud.idPedido() <= 0) ? "ITEM" : "COMANDA";
        }
        if ("ITEM".equals(accion)) {
            if (solicitud.idDetalle() > 0) {
                if (!kdsItemsListos.remove(solicitud.idDetalle())) {
                    kdsItemsListos.add(solicitud.idDetalle());
                }
                repositorio.guardarClaveSistema(CLAVE_KDS_ITEMS_LISTOS, serializarIds(kdsItemsListos));
            }
        } else if ("REABRIR".equals(accion)) {
            if (solicitud.idPedido() > 0) {
                kdsPedidosDespachados.remove(solicitud.idPedido());
                repositorio.guardarClaveSistema(CLAVE_KDS_DESPACHADOS, serializarIds(kdsPedidosDespachados));
            }
        } else {
            if (solicitud.idPedido() > 0) {
                kdsPedidosDespachados.add(solicitud.idPedido());
                repositorio.guardarClaveSistema(CLAVE_KDS_DESPACHADOS, serializarIds(kdsPedidosDespachados));
            }
        }
        publicar(TopicosEventos.COMANDAS);
        Map<String, Object> res = new LinkedHashMap<>();
        res.put("ok", true);
        res.put("accion", accion);
        res.put("id_pedido", solicitud.idPedido());
        res.put("id_detalle", solicitud.idDetalle());
        return res;
    }

    public Optional<PreferenciaTablaDto> cargarPreferenciaTabla(int usuarioId, String tablaClave) {
        if (usuarioId <= 0 || tablaClave == null || tablaClave.isBlank() || tablaClave.trim().length() > 64) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "Usuario o clave de tabla inválida.");
        }
        return repositorio.cargarPreferenciaTabla(usuarioId, tablaClave.trim());
    }

    public PreferenciaTablaDto guardarPreferenciaTabla(int usuarioId, String tablaClave, String layoutJson) {
        if (usuarioId <= 0 || tablaClave == null || tablaClave.isBlank() || tablaClave.trim().length() > 64) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "Usuario o clave de tabla inválida.");
        }
        if (layoutJson == null || layoutJson.isBlank() || layoutJson.length() > 2000) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "Layout JSON de tabla inválido.");
        }
        String claveLimpia = tablaClave.trim();
        String jsonLimpio = layoutJson.trim();
        repositorio.guardarPreferenciaTabla(usuarioId, claveLimpia, jsonLimpio);
        return new PreferenciaTablaDto(claveLimpia, jsonLimpio);
    }

    private void asegurarKdsHidratado() {
        if (kdsHidratado.compareAndSet(false, true)) {
            Map<String, String> claves = repositorio.cargarClavesPrefijo("kds.");
            if (claves != null) {
                cargarIds(claves.get(CLAVE_KDS_DESPACHADOS), kdsPedidosDespachados);
                cargarIds(claves.get(CLAVE_KDS_ITEMS_LISTOS), kdsItemsListos);
            }
        }
    }

    private static void cargarIds(String raw, Set<Integer> destino) {
        if (raw == null || raw.isBlank()) {
            return;
        }
        for (String parte : raw.split(",")) {
            try {
                int id = Integer.parseInt(parte.trim());
                if (id > 0) {
                    destino.add(id);
                }
            } catch (NumberFormatException ignored) {
            }
        }
    }

    private static String serializarIds(Set<Integer> ids) {
        return ids.stream().sorted().map(String::valueOf).collect(Collectors.joining(","));
    }

    public List<ItemInventarioDto> listarInventario() {
        return repositorio.listarInventario();
    }

    public MovimientoInventarioDto registrarMovimientoInventario(
            SolicitudMovimientoInventarioDto solicitud, String usuario) {
        if (solicitud == null) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "Solicitud de movimiento de inventario vacía.");
        }
        MovimientoInventarioDto movimiento = repositorio.registrarMovimientoInventario(solicitud, usuario);
        publicar(TopicosEventos.STOCK);
        publicar(TopicosEventos.PLATOS);
        return movimiento;
    }

    public List<MovimientoInventarioDto> listarMovimientosInventario(Integer idPlato, int limite) {
        if (idPlato != null && idPlato <= 0) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "Identificador de producto inválido.");
        }
        int maxFilas = limite <= 0 ? 100 : Math.min(limite, 500);
        return repositorio.listarMovimientosInventario(idPlato, maxFilas);
    }

    public List<ItemVentaProductoDto> listarVentasPorProducto(
            LocalDate desde, LocalDate hasta, boolean soloControlStock) {
        LocalDate hoy = LocalDate.now();
        LocalDate fDesde = desde != null ? desde : hoy;
        LocalDate fHasta = hasta != null ? hasta : fDesde;
        if (fHasta.isBefore(fDesde)) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                    "La fecha 'hasta' no puede ser anterior a 'desde'.");
        }
        return repositorio.listarVentasPorProducto(fDesde, fHasta, soloControlStock);
    }

    public List<ItemEstadisticaMesoneroDto> listarEstadisticasMesoneros(LocalDate desde, LocalDate hasta) {
        if ((desde == null) != (hasta == null)) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                    "Debe indicar ambas fechas (desde y hasta) o ninguna para histórico.");
        }
        if (desde != null) {
            if (hasta.isBefore(desde)) {
                throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                        "La fecha inicial no puede ser posterior a la final.");
            }
            long dias = java.time.temporal.ChronoUnit.DAYS.between(desde, hasta) + 1;
            if (dias > SolicitudInformeDto.MAX_DIAS_RANGO) {
                throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                        "El rango no puede superar " + SolicitudInformeDto.MAX_DIAS_RANGO + " días.");
            }
        }
        return repositorio.listarEstadisticasMesoneros(desde, hasta);
    }
}
