package com.restaurante.swing.cliente;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.restaurante.shared.dto.CategoriaDto;
import com.restaurante.shared.dto.ComandaEnviadaDto;
import com.restaurante.shared.dto.ConfiguracionOperativaDto;
import com.restaurante.shared.dto.BloqueoCobroDto;
import com.restaurante.shared.dto.ResultadoMutacionBloqueoCobroDto;
import com.restaurante.shared.dto.SolicitudMutarBloqueoCobroDto;
import com.restaurante.shared.dto.ConteoPedidosPlatoDto;
import com.restaurante.shared.dto.EmpresaConfigDto;
import com.restaurante.shared.dto.ErrorApiDto;
import com.restaurante.shared.dto.EstadoTasaCambioDto;
import com.restaurante.shared.dto.MesaDto;
import com.restaurante.shared.dto.PlatoDto;
import com.restaurante.shared.dto.RespuestaAutorizacionSupervisorDto;
import com.restaurante.shared.dto.RespuestaLoginDto;
import com.restaurante.shared.dto.SolicitudAutorizacionSupervisorDto;
import com.restaurante.shared.dto.RespuestaLogoDto;
import com.restaurante.shared.dto.RespuestaSaludDto;
import com.restaurante.shared.dto.ResultadoActualizacionPreciosPlatoDto;
import com.restaurante.shared.dto.ResultadoReenvioComandaDto;
import com.restaurante.shared.dto.ResultadoReimpresionComandaDto;
import com.restaurante.shared.dto.ResultadoTasaCambioDto;
import com.restaurante.shared.dto.SalaDto;
import com.restaurante.shared.dto.SolicitudActualizarConfiguracionDto;
import com.restaurante.shared.dto.SolicitudActualizarEmpresaDto;
import com.restaurante.shared.dto.SolicitudActualizarTasaDto;
import com.restaurante.shared.dto.SolicitudAsignarCategoriaPlatoDto;
import com.restaurante.shared.dto.SolicitudCambiarEstadoCategoriaDto;
import com.restaurante.shared.dto.SolicitudFavoritoDto;
import com.restaurante.shared.dto.SolicitudGuardarCategoriaDto;
import com.restaurante.shared.dto.SolicitudGuardarGrupoVarianteDto;
import com.restaurante.shared.dto.SolicitudGuardarOpcionVarianteDto;
import com.restaurante.shared.dto.SolicitudGuardarPlatoDto;
import com.restaurante.shared.dto.SolicitudGuardarSalaDto;
import com.restaurante.shared.dto.SolicitudInformeDto;
import com.restaurante.shared.dto.SolicitudLoginDto;
import com.restaurante.shared.dto.SolicitudReasignarCategoriaDto;
import com.restaurante.shared.dto.SolicitudSubirLogoDto;
import com.restaurante.shared.dto.ArqueoCajaDto;
import com.restaurante.shared.dto.AuditoriaPedidoDto;
import com.restaurante.shared.dto.ClienteResumenDto;
import com.restaurante.shared.dto.DashboardGerencialDto;
import com.restaurante.shared.dto.FacturaClienteDto;
import com.restaurante.shared.dto.GrupoVarianteDto;
import com.restaurante.shared.dto.ItemInventarioDto;
import com.restaurante.shared.dto.ItemVentaProductoDto;
import com.restaurante.shared.dto.LibroVentasDto;
import com.restaurante.shared.dto.MatrizPermisosRolDto;
import com.restaurante.shared.dto.MesoneroDetalleDto;
import com.restaurante.shared.dto.MesoneroResumenDto;
import com.restaurante.shared.dto.MovimientoInventarioDto;
import com.restaurante.shared.dto.RespaldoCreadoDto;
import com.restaurante.shared.dto.OpcionVarianteDto;
import com.restaurante.shared.dto.PreferenciaTablaDto;
import com.restaurante.shared.dto.ResumenVentasDto;
import com.restaurante.shared.dto.SolicitudCambiarContrasenaDto;
import com.restaurante.shared.dto.SolicitudCrearUsuarioDto;
import com.restaurante.shared.dto.SolicitudEstadoUsuarioDto;
import com.restaurante.shared.dto.SolicitudMesoneroDto;
import com.restaurante.shared.dto.SolicitudMovimientoInventarioDto;
import com.restaurante.shared.dto.TicketAnuladoReporteDto;
import com.restaurante.shared.dto.UsuarioResumenDto;
import com.restaurante.shared.dto.UsuarioSesionDto;
import com.restaurante.shared.dto.SolicitudComandaDto;
import com.restaurante.shared.dto.ResultadoComandaDto;
import com.restaurante.shared.dto.PedidoDto;
import com.restaurante.shared.dto.VersionPedidoMesaDto;
import com.restaurante.shared.dto.SolicitudAnularFugaDto;
import com.restaurante.shared.dto.SolicitudAjustarComandaDto;
import com.restaurante.shared.dto.SolicitudCobroDto;
import com.restaurante.shared.dto.ResultadoCobroDto;
import com.restaurante.shared.dto.SolicitudAnularFacturaDto;
import com.restaurante.shared.dto.ResultadoAnulacionFacturaDto;
import com.restaurante.shared.dto.ArqueoCajaDto;
import com.restaurante.shared.dto.SolicitudCierreCajaDto;
import com.restaurante.shared.dto.ResultadoCierreCajaDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Stream;

/** Cliente HTTP sin estado del frontend Swing para consumir la API REST del backend. */
public final class ClienteHttpBackend implements AutoCloseable {

    private static final Logger LOGGER = Logger.getLogger(ClienteHttpBackend.class.getName());

    private final URI baseUriNormalizada;
    private final Duration timeout;
    private final HttpClient httpClient;
    private final ObjectMapper mapper;

    public ClienteHttpBackend(URI baseUri, Duration timeout) {
        this.baseUriNormalizada = normalizarBaseUri(baseUri);
        this.timeout = validarTimeout(timeout);
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(this.timeout)
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        this.mapper = crearMapper();
    }

    public RespuestaSaludDto consultarSalud() {
        HttpResponse<String> response = ejecutar("GET", "api/v1/health", null, null);
        int status = response.statusCode();
        String body = response.body();
        if (status == 200) {
            return deserializar(body, RespuestaSaludDto.class);
        }
        if (status == 503) {
            try {
                return deserializar(body, RespuestaSaludDto.class);
            } catch (ExcepcionApi ignored) {
                String mensaje = intentarLeerErrorDto(body, status)
                        .map(ErrorApiDto::mensaje)
                        .orElse("Servicio no disponible");
                throw new ExcepcionApi(CodigoErrorApi.SERVICIO_NO_DISPONIBLE, mensaje);
            }
        }
        throw traducirErrorHttp(status, body);
    }

    public RespuestaLoginDto iniciarSesion(SolicitudLoginDto solicitud) {
        Objects.requireNonNull(solicitud, "solicitud es obligatoria");
        return ejecutarJsonSinToken("POST", "api/v1/auth/login", solicitud, RespuestaLoginDto.class);
    }

    public RespuestaAutorizacionSupervisorDto autorizarSupervisor(
            String bearerToken, SolicitudAutorizacionSupervisorDto solicitud) {
        Objects.requireNonNull(solicitud, "solicitud es obligatoria");
        return ejecutarJsonConBearer("POST", "api/v1/auth/autorizar-supervisor",
                solicitud, bearerToken, RespuestaAutorizacionSupervisorDto.class);
    }

    public UsuarioSesionDto consultarSesionActual(String bearerToken) {
        return ejecutarJsonConBearer("GET", "api/v1/auth/me", null, bearerToken, UsuarioSesionDto.class);
    }

    public void cerrarSesion(String bearerToken) {
        String token = validarBearer(bearerToken);
        HttpResponse<String> response = ejecutar("POST", "api/v1/auth/logout", null, token);
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw traducirErrorHttp(response.statusCode(), response.body());
        }
    }

    public VersionPedidoMesaDto consultarVersionMesa(String bearerToken, int idSala, int numeroMesa) {
        if (idSala <= 0 || numeroMesa <= 0) throw new IllegalArgumentException("Sala y mesa deben ser positivas.");
        return ejecutarJsonConBearer("GET", "api/v1/pedidos/version-mesa?idSala=" + idSala
                + "&numeroMesa=" + numeroMesa, null, bearerToken, VersionPedidoMesaDto.class);
    }

    public List<PedidoDto> listarPedidosPendientes(String bearerToken, Integer idSala) {
        String ruta = "api/v1/pedidos" + (idSala == null ? "" : "?idSala=" + idSala);
        return List.of(ejecutarJsonConBearer("GET", ruta, null, bearerToken, PedidoDto[].class));
    }

    public List<PedidoDto> listarHistorialPedidos(String bearerToken) {
        return List.of(ejecutarJsonConBearer("GET", "api/v1/pedidos/historial", null, bearerToken, PedidoDto[].class));
    }

    public PedidoDto consultarPedidoPendiente(String bearerToken, int idPedido) {
        if (idPedido <= 0) throw new IllegalArgumentException("El pedido debe ser positivo.");
        return ejecutarJsonConBearer("GET", "api/v1/pedidos/" + idPedido, null, bearerToken, PedidoDto.class);
    }

    /** Consulta una cuenta o factura por id sin exigir que siga pendiente. */
    public PedidoDto consultarDocumento(String bearerToken, int idPedido) {
        if (idPedido <= 0) throw new IllegalArgumentException("El pedido debe ser positivo.");
        return ejecutarJsonConBearer("GET", "api/v1/pedidos/" + idPedido + "/documento", null,
                bearerToken, PedidoDto.class);
    }

    /** Marchas ya enviadas a cocina de un pedido (vista anti-duplicado del mesonero). */
    public List<ComandaEnviadaDto> consultarComandasEnviadas(String bearerToken, int idPedido) {
        if (idPedido <= 0) throw new IllegalArgumentException("El pedido debe ser positivo.");
        return List.of(ejecutarJsonConBearer("GET", "api/v1/pedidos/" + idPedido + "/comandas", null,
                bearerToken, ComandaEnviadaDto[].class));
    }

    /** Reimprime en cocina (vía backend) el incremento exacto de una marcha ya enviada. */
    public ResultadoReimpresionComandaDto reimprimirComanda(String bearerToken, int idPedido, int secuencia) {
        if (idPedido <= 0 || secuencia <= 0) throw new IllegalArgumentException("Pedido y comanda deben ser positivos.");
        return ejecutarJsonConBearer("POST", "api/v1/pedidos/" + idPedido + "/comandas/" + secuencia + "/reimprimir",
                null, bearerToken, ResultadoReimpresionComandaDto.class);
    }

    /** Reenvía a cocina una comanda vigente como marcha nueva (el backend aplica el anti-duplicado). */
    public ResultadoReenvioComandaDto reenviarComanda(String bearerToken, int idPedido, int secuencia) {
        if (idPedido <= 0 || secuencia <= 0) throw new IllegalArgumentException("Pedido y comanda deben ser positivos.");
        return ejecutarJsonConBearer("POST", "api/v1/pedidos/" + idPedido + "/comandas/" + secuencia + "/reenviar",
                null, bearerToken, ResultadoReenvioComandaDto.class);
    }

    /** Contenido binario de un informe gerencial y su nombre de archivo (del servidor). */
    public record InformeDescargado(byte[] contenido, String nombreArchivo) {
    }

    /** Descarga un informe gerencial (CSV/PDF) ya generado por el backend; nunca genera en el cliente. */
    public InformeDescargado descargarInforme(String bearerToken, SolicitudInformeDto solicitud) {
        Objects.requireNonNull(solicitud, "solicitud es obligatoria");
        String ruta = "api/v1/informes/" + solicitud.tipo().name()
                + "?desde=" + codificar(solicitud.desde().toString())
                + "&hasta=" + codificar(solicitud.hasta().toString())
                + "&formato=" + codificar(solicitud.formato().name().toLowerCase());
        URI destino = baseUriNormalizada.resolve(ruta);
        HttpRequest request = HttpRequest.newBuilder(destino)
                .timeout(timeout)
                .header("Authorization", "Bearer " + validarBearer(bearerToken))
                .header("Accept", solicitud.formato().name().equals("PDF") ? "application/pdf" : "text/csv")
                .GET()
                .build();
        HttpResponse<byte[]> response;
        try {
            response = httpClient.send(request, HttpResponse.BodyHandlers.ofByteArray());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new ExcepcionApi(CodigoErrorApi.SERVICIO_NO_DISPONIBLE, "Descarga de informe interrumpida", Map.of(), ex);
        } catch (IOException ex) {
            throw new ExcepcionApi(CodigoErrorApi.SERVICIO_NO_DISPONIBLE, "No hay conexión con el servidor backend", Map.of(), ex);
        }
        if (response.statusCode() != 200) {
            throw traducirErrorHttp(response.statusCode(),
                    response.body() == null ? "" : new String(response.body(), StandardCharsets.UTF_8));
        }
        String nombre = extraerNombreArchivo(response, solicitud.nombreArchivo());
        return new InformeDescargado(response.body() == null ? new byte[0] : response.body(), nombre);
    }

    private static String extraerNombreArchivo(HttpResponse<?> response, String porDefecto) {
        Optional<String> disp = response.headers().firstValue("Content-Disposition");
        if (disp.isPresent()) {
            var m = java.util.regex.Pattern.compile("filename=\"?([^\";]+)\"?").matcher(disp.get());
            if (m.find()) {
                String nombre = m.group(1).trim().replace('\\', '/');
                int barra = nombre.lastIndexOf('/');
                if (barra >= 0) nombre = nombre.substring(barra + 1);
                if (!nombre.isBlank()) return nombre;
            }
        }
        return porDefecto;
    }

    public ResultadoComandaDto registrarComanda(String bearerToken, String idempotencyKey,
            SolicitudComandaDto solicitud) {
        Objects.requireNonNull(solicitud, "solicitud es obligatoria");
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new IllegalArgumentException("Idempotency-Key es obligatorio.");
        }
        HttpResponse<String> response = ejecutar("POST", "api/v1/comandas", solicitud,
                validarBearer(bearerToken), idempotencyKey.trim());
        if (response.statusCode() == 200 || response.statusCode() == 201) {
            return deserializar(response.body(), ResultadoComandaDto.class);
        }
        throw traducirErrorHttp(response.statusCode(), response.body());
    }

    public void anularFuga(String bearerToken, int idPedido, SolicitudAnularFugaDto solicitud) {
        anularFuga(bearerToken, idPedido, solicitud, null);
    }

    public void anularFuga(String bearerToken, int idPedido, SolicitudAnularFugaDto solicitud,
            String supervisorTokenOpcional) {
        Objects.requireNonNull(solicitud, "solicitud es obligatoria");
        HttpResponse<String> response = ejecutar("POST", "api/v1/pedidos/" + idPedido + "/anular-fuga",
                solicitud, validarBearer(bearerToken), null, supervisorTokenOpcional);
        int status = response.statusCode();
        if (status != 200 && status != 204) {
            throw traducirErrorHttp(status, response.body());
        }
    }

    public ResultadoComandaDto anularFugaConRetiro(String bearerToken, int idPedido, SolicitudAnularFugaDto solicitud,
            String supervisorTokenOpcional) {
        Objects.requireNonNull(solicitud, "solicitud es obligatoria");
        HttpResponse<String> response = ejecutar("POST", "api/v1/pedidos/" + validarId(idPedido) + "/anular-fuga",
                solicitud, validarBearer(bearerToken), null, supervisorTokenOpcional);
        if (response.statusCode() == 200 || response.statusCode() == 201) {
            return deserializar(response.body(), ResultadoComandaDto.class);
        }
        throw traducirErrorHttp(response.statusCode(), response.body());
    }

    public com.restaurante.shared.dto.ResultadoCambiarMesaDto cambiarMesa(
            String bearerToken, int idPedido, com.restaurante.shared.dto.SolicitudCambiarMesaDto solicitud) {
        Objects.requireNonNull(solicitud, "solicitud es obligatoria");
        return ejecutarJsonConBearer("POST", "api/v1/pedidos/" + validarId(idPedido) + "/cambiar-mesa",
                solicitud, bearerToken, com.restaurante.shared.dto.ResultadoCambiarMesaDto.class);
    }

    public com.restaurante.shared.dto.ResultadoUnirMesasDto unirMesas(
            String bearerToken, int idPedidoOrigen, com.restaurante.shared.dto.SolicitudUnirMesasDto solicitud) {
        Objects.requireNonNull(solicitud, "solicitud es obligatoria");
        return ejecutarJsonConBearer("POST", "api/v1/pedidos/" + validarId(idPedidoOrigen) + "/unir-mesa",
                solicitud, bearerToken, com.restaurante.shared.dto.ResultadoUnirMesasDto.class);
    }

    public com.restaurante.shared.dto.ResultadoDesvincularMesaDto desvincularMesaUnida(
            String bearerToken, int idSala, int numMesa) {
        return ejecutarJsonConBearer("POST",
                "api/v1/mesas/" + validarId(idSala) + "/" + validarId(numMesa) + "/desvincular",
                java.util.Map.of(), bearerToken, com.restaurante.shared.dto.ResultadoDesvincularMesaDto.class);
    }

    public com.restaurante.shared.dto.ResultadoAnexarMesaLibreDto anexarMesaLibre(
            String bearerToken, int idPedidoPrincipal, com.restaurante.shared.dto.SolicitudAnexarMesaLibreDto solicitud) {
        Objects.requireNonNull(solicitud, "solicitud es obligatoria");
        return ejecutarJsonConBearer("POST",
                "api/v1/pedidos/" + validarId(idPedidoPrincipal) + "/anexar-mesa",
                solicitud, bearerToken, com.restaurante.shared.dto.ResultadoAnexarMesaLibreDto.class);
    }

    public boolean marcarMesaLista(String bearerToken, int idSala, int numMesa) {
        @SuppressWarnings("unchecked")
        java.util.Map<String, Object> resp = ejecutarJsonConBearer("POST",
                "api/v1/mesas/" + validarId(idSala) + "/" + validarId(numMesa) + "/marcar-lista",
                java.util.Map.of(), bearerToken, java.util.Map.class);
        return resp != null && Boolean.TRUE.equals(resp.get("estabaPorLimpiar"));
    }

    public long marcarPreFactura(String bearerToken, int idPedido) {
        @SuppressWarnings("unchecked")
        java.util.Map<String, Object> resp = ejecutarJsonConBearer("POST",
                "api/v1/pedidos/" + validarId(idPedido) + "/prefactura",
                java.util.Map.of(), bearerToken, java.util.Map.class);
        if (resp != null && resp.get("prefacturaEnMs") instanceof Number n) {
            return n.longValue();
        }
        return System.currentTimeMillis();
    }

    public String actualizarAliasPedido(String bearerToken, int idPedido, String alias) {
        @SuppressWarnings("unchecked")
        java.util.Map<String, Object> resp = ejecutarJsonConBearer("PUT",
                "api/v1/pedidos/" + validarId(idPedido) + "/alias",
                new com.restaurante.shared.dto.SolicitudAliasMesaDto(alias), bearerToken, java.util.Map.class);
        return resp != null && resp.get("alias") != null ? resp.get("alias").toString() : "";
    }

    public com.restaurante.shared.dto.ResultadoTransferirItemsDto transferirItems(
            String bearerToken, int idPedidoOrigen, com.restaurante.shared.dto.SolicitudTransferirItemsDto solicitud) {
        Objects.requireNonNull(solicitud, "solicitud es obligatoria");
        return ejecutarJsonConBearer("POST", "api/v1/pedidos/" + validarId(idPedidoOrigen) + "/transferir-items",
                solicitud, bearerToken, com.restaurante.shared.dto.ResultadoTransferirItemsDto.class);
    }

    public com.restaurante.shared.dto.ResultadoDividirCuentaDto dividirCuenta(
            String bearerToken, int idPedidoOrigen, com.restaurante.shared.dto.SolicitudDividirCuentaDto solicitud) {
        Objects.requireNonNull(solicitud, "solicitud es obligatoria");
        return ejecutarJsonConBearer("POST", "api/v1/pedidos/" + validarId(idPedidoOrigen) + "/dividir-cuenta",
                solicitud, bearerToken, com.restaurante.shared.dto.ResultadoDividirCuentaDto.class);
    }

    public com.restaurante.shared.dto.ResultadoReasignarMesoneroDto reasignarMesonero(
            String bearerToken, int idPedido, com.restaurante.shared.dto.SolicitudReasignarMesoneroDto solicitud) {
        Objects.requireNonNull(solicitud, "solicitud es obligatoria");
        return ejecutarJsonConBearer("POST", "api/v1/pedidos/" + validarId(idPedido) + "/reasignar-mesonero",
                solicitud, bearerToken, com.restaurante.shared.dto.ResultadoReasignarMesoneroDto.class);
    }

    public ResultadoComandaDto ajustarComanda(String bearerToken, int idPedido, String idempotencyKey,
            SolicitudAjustarComandaDto solicitud) {
        return ajustarComanda(bearerToken, idPedido, idempotencyKey, solicitud, null);
    }

    public ResultadoComandaDto ajustarComanda(String bearerToken, int idPedido, String idempotencyKey,
            SolicitudAjustarComandaDto solicitud, String supervisorTokenOpcional) {
        if (idPedido <= 0) throw new IllegalArgumentException("El pedido debe ser positivo.");
        Objects.requireNonNull(solicitud, "solicitud es obligatoria");
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new IllegalArgumentException("Idempotency-Key es obligatorio.");
        }
        HttpResponse<String> response = ejecutar("PUT", "api/v1/pedidos/" + idPedido + "/comanda", solicitud,
                validarBearer(bearerToken), idempotencyKey.trim(), supervisorTokenOpcional);
        if (response.statusCode() == 200 || response.statusCode() == 201) {
            return deserializar(response.body(), ResultadoComandaDto.class);
        }
        throw traducirErrorHttp(response.statusCode(), response.body());
    }

    public ResultadoCobroDto cobrarPedido(String bearerToken, int idPedido, String idempotencyKey,
            SolicitudCobroDto solicitud) {
        return cobrarPedido(bearerToken, idPedido, idempotencyKey, solicitud, null);
    }

    public ResultadoCobroDto cobrarPedido(String bearerToken, int idPedido, String idempotencyKey,
            SolicitudCobroDto solicitud, String supervisorTokenOpcional) {
        return ejecutarIdempotente("POST", "api/v1/pedidos/" + validarId(idPedido) + "/cobrar",
                idempotencyKey, solicitud, bearerToken, supervisorTokenOpcional, ResultadoCobroDto.class);
    }

    public ResultadoAnulacionFacturaDto anularFactura(String bearerToken, int idPedido, String idempotencyKey,
            SolicitudAnularFacturaDto solicitud) {
        return anularFactura(bearerToken, idPedido, idempotencyKey, solicitud, null);
    }

    public ResultadoAnulacionFacturaDto anularFactura(String bearerToken, int idPedido, String idempotencyKey,
            SolicitudAnularFacturaDto solicitud, String supervisorTokenOpcional) {
        return ejecutarIdempotente("POST", "api/v1/pedidos/" + validarId(idPedido) + "/anular-factura",
                idempotencyKey, solicitud, bearerToken, supervisorTokenOpcional, ResultadoAnulacionFacturaDto.class);
    }

    public ArqueoCajaDto consultarArqueo(String bearerToken, java.time.LocalDate fecha) {
        Objects.requireNonNull(fecha, "fecha es obligatoria");
        return ejecutarJsonConBearer("GET", "api/v1/caja/arqueo?fecha=" + fecha, null,
                bearerToken, ArqueoCajaDto.class);
    }

    public ResultadoCierreCajaDto cerrarCaja(String bearerToken, String idempotencyKey,
            SolicitudCierreCajaDto solicitud) {
        return ejecutarIdempotente("POST", "api/v1/caja/cierres", idempotencyKey,
                solicitud, bearerToken, ResultadoCierreCajaDto.class);
    }

    private <T> T ejecutarIdempotente(String metodo, String ruta, String clave, Object solicitud,
            String bearerToken, Class<T> tipo) {
        return ejecutarIdempotente(metodo, ruta, clave, solicitud, bearerToken, null, tipo);
    }

    private <T> T ejecutarIdempotente(String metodo, String ruta, String clave, Object solicitud,
            String bearerToken, String supervisorTokenOpcional, Class<T> tipo) {
        Objects.requireNonNull(solicitud, "solicitud es obligatoria");
        if (clave == null || clave.isBlank()) throw new IllegalArgumentException("Idempotency-Key es obligatorio.");
        HttpResponse<String> response = ejecutar(metodo, ruta, solicitud, validarBearer(bearerToken),
                clave.trim(), supervisorTokenOpcional);
        if (response.statusCode() == 200 || response.statusCode() == 201) return deserializar(response.body(), tipo);
        throw traducirErrorHttp(response.statusCode(), response.body());
    }

    private static int validarId(int id) {
        if (id <= 0) throw new IllegalArgumentException("El pedido debe ser positivo.");
        return id;
    }

    public EmpresaConfigDto consultarEmpresa(String bearerToken) {
        return ejecutarJsonConBearer("GET", "api/v1/empresa", null, bearerToken, EmpresaConfigDto.class);
    }

    public EmpresaConfigDto actualizarEmpresa(String bearerToken, SolicitudActualizarEmpresaDto solicitud) {
        Objects.requireNonNull(solicitud, "solicitud es obligatoria");
        return ejecutarJsonConBearer("PUT", "api/v1/empresa", solicitud, bearerToken, EmpresaConfigDto.class);
    }

    public ConfiguracionOperativaDto consultarConfiguracion(String bearerToken) {
        return ejecutarJsonConBearer("GET", "api/v1/configuracion", null, bearerToken, ConfiguracionOperativaDto.class);
    }

    public ConfiguracionOperativaDto actualizarConfiguracion(
            String bearerToken, SolicitudActualizarConfiguracionDto solicitud) {
        Objects.requireNonNull(solicitud, "solicitud es obligatoria");
        return ejecutarJsonConBearer("PUT", "api/v1/configuracion", solicitud, bearerToken, ConfiguracionOperativaDto.class);
    }

    public BloqueoCobroDto consultarBloqueoCobro(String bearerToken, int idPedido) {
        return ejecutarJsonConBearer("GET", "api/v1/pedidos/" + validarId(idPedido) + "/bloqueo-cobro",
                null, bearerToken, BloqueoCobroDto.class);
    }

    public ResultadoMutacionBloqueoCobroDto mutarBloqueoCobro(String bearerToken, int idPedido,
            SolicitudMutarBloqueoCobroDto solicitud) {
        Objects.requireNonNull(solicitud, "solicitud es obligatoria");
        return ejecutarJsonConBearer("PUT", "api/v1/pedidos/" + validarId(idPedido) + "/bloqueo-cobro",
                solicitud, bearerToken, ResultadoMutacionBloqueoCobroDto.class);
    }

    public EstadoTasaCambioDto consultarTasaCambio(String bearerToken) {
        return ejecutarJsonConBearer("GET", "api/v1/tasa-cambio", null, bearerToken, EstadoTasaCambioDto.class);
    }

    public ResultadoTasaCambioDto actualizarTasaCambio(String bearerToken, SolicitudActualizarTasaDto solicitud) {
        Objects.requireNonNull(solicitud, "solicitud es obligatoria");
        return ejecutarJsonConBearer("PUT", "api/v1/tasa-cambio", solicitud, bearerToken, ResultadoTasaCambioDto.class);
    }

    public com.restaurante.shared.dto.TasaSecundariaDto consultarTasaSecundaria(String bearerToken) {
        return consultarTasaSecundaria(bearerToken, null);
    }

    public com.restaurante.shared.dto.TasaSecundariaDto consultarTasaSecundaria(
            String bearerToken, String supervisorTokenOpcional) {
        HttpResponse<String> response = ejecutar("GET", "api/v1/tasa-cambio-secundaria", null,
                validarBearer(bearerToken), null, supervisorTokenOpcional);
        if (response.statusCode() == 200) {
            return deserializar(response.body(), com.restaurante.shared.dto.TasaSecundariaDto.class);
        }
        throw traducirErrorHttp(response.statusCode(), response.body());
    }

    public com.restaurante.shared.dto.TasaSecundariaDto guardarTasaSecundaria(String bearerToken, java.math.BigDecimal tasa) {
        return guardarTasaSecundaria(bearerToken, tasa, null);
    }

    public com.restaurante.shared.dto.TasaSecundariaDto guardarTasaSecundaria(
            String bearerToken, java.math.BigDecimal tasa, String supervisorTokenOpcional) {
        HttpResponse<String> response = ejecutar("PUT", "api/v1/tasa-cambio-secundaria",
                com.restaurante.shared.dto.TasaSecundariaDto.activa(tasa),
                validarBearer(bearerToken), null, supervisorTokenOpcional);
        if (response.statusCode() == 200) {
            return deserializar(response.body(), com.restaurante.shared.dto.TasaSecundariaDto.class);
        }
        throw traducirErrorHttp(response.statusCode(), response.body());
    }

    public com.restaurante.shared.dto.TasaSecundariaDto eliminarTasaSecundaria(String bearerToken) {
        return eliminarTasaSecundaria(bearerToken, null);
    }

    public com.restaurante.shared.dto.TasaSecundariaDto eliminarTasaSecundaria(
            String bearerToken, String supervisorTokenOpcional) {
        HttpResponse<String> response = ejecutar("DELETE", "api/v1/tasa-cambio-secundaria", null,
                validarBearer(bearerToken), null, supervisorTokenOpcional);
        if (response.statusCode() == 200) {
            return deserializar(response.body(), com.restaurante.shared.dto.TasaSecundariaDto.class);
        }
        throw traducirErrorHttp(response.statusCode(), response.body());
    }

    public com.restaurante.shared.dto.TasaSecundariaDto cambiarModoTasaSecundaria(
            String bearerToken, boolean activarTasaSecundaria, String supervisorTokenOpcional) {
        HttpResponse<String> response = ejecutar("POST", "api/v1/tasa-cambio-secundaria/modo",
                new com.restaurante.shared.dto.SolicitudCambiarModoTasaDto(activarTasaSecundaria),
                validarBearer(bearerToken), null, supervisorTokenOpcional);
        if (response.statusCode() == 200) {
            return deserializar(response.body(), com.restaurante.shared.dto.TasaSecundariaDto.class);
        }
        throw traducirErrorHttp(response.statusCode(), response.body());
    }

    public List<SalaDto> listarSalas(String bearerToken) {
        return List.of(ejecutarJsonConBearer("GET", "api/v1/salas", null, bearerToken, SalaDto[].class));
    }

    public SalaDto registrarSala(String bearerToken, SolicitudGuardarSalaDto solicitud) {
        Objects.requireNonNull(solicitud, "solicitud es obligatoria");
        return ejecutarJsonConBearer("POST", "api/v1/salas", solicitud, bearerToken, SalaDto.class);
    }

    public SalaDto modificarSala(String bearerToken, int id, SolicitudGuardarSalaDto solicitud) {
        Objects.requireNonNull(solicitud, "solicitud es obligatoria");
        return ejecutarJsonConBearer("PUT", "api/v1/salas/" + id, solicitud, bearerToken, SalaDto.class);
    }

    public void eliminarSala(String bearerToken, int id) {
        ejecutarSinCuerpoConBearer("DELETE", "api/v1/salas/" + id, null, bearerToken);
    }

    public List<MesaDto> listarMesas(String bearerToken, Integer idSala) {
        String ruta = idSala != null ? "api/v1/mesas?idSala=" + idSala : "api/v1/mesas";
        return List.of(ejecutarJsonConBearer("GET", ruta, null, bearerToken, MesaDto[].class));
    }

    public List<MesaDto> listarMesasDeSala(String bearerToken, int idSala) {
        return List.of(ejecutarJsonConBearer("GET", "api/v1/salas/" + idSala + "/mesas", null, bearerToken, MesaDto[].class));
    }

    public List<CategoriaDto> listarCategorias(String bearerToken, boolean incluirInactivas) {
        String ruta = "api/v1/categorias?incluirInactivas=" + incluirInactivas;
        return List.of(ejecutarJsonConBearer("GET", ruta, null, bearerToken, CategoriaDto[].class));
    }

    public CategoriaDto buscarCategoria(String bearerToken, int id) {
        return ejecutarJsonConBearer("GET", "api/v1/categorias/" + id, null, bearerToken, CategoriaDto.class);
    }

    public CategoriaDto buscarCategoriaPorNombre(String bearerToken, String nombre) {
        String ruta = "api/v1/categorias/por-nombre?nombre=" + urlEncode(nombre != null ? nombre : "");
        return ejecutarJsonConBearer("GET", ruta, null, bearerToken, CategoriaDto.class);
    }

    public CategoriaDto obtenerCategoriaGeneral(String bearerToken) {
        return ejecutarJsonConBearer("GET", "api/v1/categorias/general", null, bearerToken, CategoriaDto.class);
    }

    public CategoriaDto registrarCategoria(String bearerToken, SolicitudGuardarCategoriaDto solicitud) {
        Objects.requireNonNull(solicitud, "solicitud es obligatoria");
        return ejecutarJsonConBearer("POST", "api/v1/categorias", solicitud, bearerToken, CategoriaDto.class);
    }

    public CategoriaDto modificarCategoria(String bearerToken, int id, SolicitudGuardarCategoriaDto solicitud) {
        Objects.requireNonNull(solicitud, "solicitud es obligatoria");
        return ejecutarJsonConBearer("PUT", "api/v1/categorias/" + id, solicitud, bearerToken, CategoriaDto.class);
    }

    public void eliminarCategoria(String bearerToken, int id) {
        ejecutarSinCuerpoConBearer("DELETE", "api/v1/categorias/" + id, null, bearerToken);
    }

    public void cambiarEstadoCategoria(String bearerToken, int id, boolean activo) {
        ejecutarSinCuerpoConBearer("PATCH", "api/v1/categorias/" + id + "/estado",
                new SolicitudCambiarEstadoCategoriaDto(activo), bearerToken);
    }

    public void desactivarCategoriaConReasignacion(String bearerToken, int idOrigen, int idDestino) {
        ejecutarSinCuerpoConBearer("POST", "api/v1/categorias/" + idOrigen + "/desactivar-reasignar",
                new SolicitudReasignarCategoriaDto(idDestino), bearerToken);
    }

    public void asignarCategoriaPlato(String bearerToken, SolicitudAsignarCategoriaPlatoDto solicitud) {
        Objects.requireNonNull(solicitud, "solicitud es obligatoria");
        ejecutarSinCuerpoConBearer("PUT", "api/v1/platos/categoria", solicitud, bearerToken);
    }

    public List<PlatoDto> listarPlatos(String bearerToken, String nombre, String fecha, boolean soloVenta) {
        String ruta = "api/v1/platos?nombre=" + urlEncode(nombre != null ? nombre : "")
                + "&fecha=" + urlEncode(fecha != null ? fecha : "")
                + "&soloVenta=" + soloVenta;
        return List.of(ejecutarJsonConBearer("GET", ruta, null, bearerToken, PlatoDto[].class));
    }

    public List<PlatoDto> listarPlatosInactivos(String bearerToken) {
        return List.of(ejecutarJsonConBearer("GET", "api/v1/platos/inactivos", null, bearerToken, PlatoDto[].class));
    }

    public PlatoDto buscarPlatoActivoPorNombre(String bearerToken, String nombre) {
        String ruta = "api/v1/platos/activo?nombre=" + urlEncode(nombre != null ? nombre : "");
        return ejecutarJsonConBearer("GET", ruta, null, bearerToken, PlatoDto.class);
    }

    public PlatoDto registrarPlato(String bearerToken, SolicitudGuardarPlatoDto solicitud) {
        Objects.requireNonNull(solicitud, "solicitud es obligatoria");
        return ejecutarJsonConBearer("POST", "api/v1/platos", solicitud, bearerToken, PlatoDto.class);
    }

    public PlatoDto modificarPlato(String bearerToken, int id, SolicitudGuardarPlatoDto solicitud) {
        Objects.requireNonNull(solicitud, "solicitud es obligatoria");
        return ejecutarJsonConBearer("PUT", "api/v1/platos/" + id, solicitud, bearerToken, PlatoDto.class);
    }

    public ResultadoActualizacionPreciosPlatoDto modificarPlatoYRecalcularPendientes(
            String bearerToken, int id, SolicitudGuardarPlatoDto solicitud) {
        Objects.requireNonNull(solicitud, "solicitud es obligatoria");
        return ejecutarJsonConBearer(
                "PUT", "api/v1/platos/" + id + "/recalcular",
                solicitud, bearerToken, ResultadoActualizacionPreciosPlatoDto.class);
    }

    public void desactivarPlato(String bearerToken, int id) {
        ejecutarSinCuerpoConBearer("DELETE", "api/v1/platos/" + id, null, bearerToken);
    }

    public void reactivarPlato(String bearerToken, int id) {
        ejecutarSinCuerpoConBearer("POST", "api/v1/platos/" + id + "/reactivar", Map.of(), bearerToken);
    }

    public ConteoPedidosPlatoDto contarPedidosAbiertosConPlato(String bearerToken, int idPlato) {
        return ejecutarJsonConBearer("GET", "api/v1/platos/" + idPlato + "/pedidos-abiertos",
                null, bearerToken, ConteoPedidosPlatoDto.class);
    }

    public void marcarFavorito(String bearerToken, SolicitudFavoritoDto solicitud) {
        Objects.requireNonNull(solicitud, "solicitud es obligatoria");
        ejecutarSinCuerpoConBearer("PUT", "api/v1/favoritos", solicitud, bearerToken);
    }

    // --- Fase 8 N2: Variantes de plato (grupos y opciones) ---
    public List<GrupoVarianteDto> listarVariantesDePlato(String bearerToken, int idPlato) {
        return List.of(ejecutarJsonConBearer("GET", "api/v1/platos/" + idPlato + "/variantes",
                null, bearerToken, GrupoVarianteDto[].class));
    }

    public List<GrupoVarianteDto> listarTodasVariantesDePlato(String bearerToken, int idPlato) {
        return List.of(ejecutarJsonConBearer("GET", "api/v1/platos/" + idPlato + "/variantes/administrar",
                null, bearerToken, GrupoVarianteDto[].class));
    }

    public GrupoVarianteDto registrarGrupoVariante(String bearerToken, SolicitudGuardarGrupoVarianteDto solicitud) {
        Objects.requireNonNull(solicitud, "solicitud es obligatoria");
        return ejecutarJsonConBearer("POST", "api/v1/grupos-variantes", solicitud, bearerToken, GrupoVarianteDto.class);
    }

    public GrupoVarianteDto modificarGrupoVariante(String bearerToken, int id, SolicitudGuardarGrupoVarianteDto solicitud) {
        Objects.requireNonNull(solicitud, "solicitud es obligatoria");
        return ejecutarJsonConBearer("PUT", "api/v1/grupos-variantes/" + id, solicitud, bearerToken, GrupoVarianteDto.class);
    }

    public void eliminarGrupoVariante(String bearerToken, int id) {
        ejecutarSinCuerpoConBearer("DELETE", "api/v1/grupos-variantes/" + id, null, bearerToken);
    }

    public OpcionVarianteDto registrarOpcionVariante(String bearerToken, SolicitudGuardarOpcionVarianteDto solicitud) {
        Objects.requireNonNull(solicitud, "solicitud es obligatoria");
        return ejecutarJsonConBearer("POST", "api/v1/opciones-variantes", solicitud, bearerToken, OpcionVarianteDto.class);
    }

    public OpcionVarianteDto modificarOpcionVariante(String bearerToken, int id, SolicitudGuardarOpcionVarianteDto solicitud) {
        Objects.requireNonNull(solicitud, "solicitud es obligatoria");
        return ejecutarJsonConBearer("PUT", "api/v1/opciones-variantes/" + id, solicitud, bearerToken, OpcionVarianteDto.class);
    }

    public void eliminarOpcionVariante(String bearerToken, int id) {
        ejecutarSinCuerpoConBearer("DELETE", "api/v1/opciones-variantes/" + id, null, bearerToken);
    }

    // --- Fase 7: Clientes, Usuarios/Roles, Dashboard, Libro de Ventas y Auditoría ---

    public List<ClienteResumenDto> buscarClientes(String bearerToken, String criterio) {
        String q = criterio != null ? codificar(criterio.trim()) : "";
        return ejecutarListaConBearer("GET", "api/v1/clientes?q=" + q, null, bearerToken, ClienteResumenDto.class);
    }

    public List<FacturaClienteDto> listarFacturasCliente(String bearerToken, String criterio) {
        String c = criterio != null ? codificar(criterio.trim()) : "";
        return ejecutarListaConBearer("GET", "api/v1/clientes/" + c + "/facturas",
                null, bearerToken, FacturaClienteDto.class);
    }

    public List<FacturaClienteDto> listarFacturasRecientesDelDia(String bearerToken) {
        return ejecutarListaConBearer("GET", "api/v1/clientes/facturas-recientes",
                null, bearerToken, FacturaClienteDto.class);
    }

    public List<UsuarioResumenDto> listarUsuarios(String bearerToken) {
        return ejecutarListaConBearer("GET", "api/v1/usuarios", null, bearerToken, UsuarioResumenDto.class);
    }

    public UsuarioResumenDto crearUsuario(String bearerToken, SolicitudCrearUsuarioDto solicitud) {
        Objects.requireNonNull(solicitud, "solicitud es obligatoria");
        return ejecutarJsonConBearer("POST", "api/v1/usuarios", solicitud, bearerToken, UsuarioResumenDto.class);
    }

    public void cambiarContrasenaUsuario(String bearerToken, int idUsuario, SolicitudCambiarContrasenaDto solicitud) {
        Objects.requireNonNull(solicitud, "solicitud es obligatoria");
        ejecutarSinCuerpoConBearer("PUT", "api/v1/usuarios/" + validarId(idUsuario) + "/contrasena",
                solicitud, bearerToken);
    }

    public void cambiarEstadoUsuario(String bearerToken, int idUsuario, boolean activo) {
        ejecutarSinCuerpoConBearer("PUT", "api/v1/usuarios/" + validarId(idUsuario) + "/estado",
                new SolicitudEstadoUsuarioDto(activo), bearerToken);
    }

    public void eliminarUsuario(String bearerToken, int idUsuario) {
        ejecutarSinCuerpoConBearer("DELETE", "api/v1/usuarios/" + validarId(idUsuario), null, bearerToken);
    }

    public MatrizPermisosRolDto obtenerPermisosRol(String bearerToken, String rol) {
        return ejecutarJsonConBearer("GET", "api/v1/roles/" + codificar(rol) + "/permisos",
                null, bearerToken, MatrizPermisosRolDto.class);
    }

    public MatrizPermisosRolDto guardarPermisosRol(String bearerToken, String rol, MatrizPermisosRolDto solicitud) {
        Objects.requireNonNull(solicitud, "solicitud es obligatoria");
        return ejecutarJsonConBearer("PUT", "api/v1/roles/" + codificar(rol) + "/permisos",
                solicitud, bearerToken, MatrizPermisosRolDto.class);
    }

    public RespuestaLogoDto subirLogo(String bearerToken, SolicitudSubirLogoDto solicitud) {
        Objects.requireNonNull(solicitud, "solicitud es obligatoria");
        return ejecutarJsonConBearer("POST", "api/v1/configuracion/logo",
                solicitud, bearerToken, RespuestaLogoDto.class);
    }

    public RespuestaLogoDto descargarLogo(String bearerToken) {
        return ejecutarJsonConBearer("GET", "api/v1/configuracion/logo",
                null, bearerToken, RespuestaLogoDto.class);
    }

    public DashboardGerencialDto obtenerDashboardGerencial(String bearerToken) {
        return ejecutarJsonConBearer("GET", "api/v1/dashboard/estadisticas",
                null, bearerToken, DashboardGerencialDto.class);
    }

    public ResumenVentasDto obtenerResumenVentas(String bearerToken, String desde, String hasta, String usuario) {
        StringBuilder ruta = new StringBuilder("api/v1/dashboard/resumen-ventas");
        String sep = "?";
        if (desde != null && !desde.isBlank()) {
            ruta.append(sep).append("desde=").append(codificar(desde));
            sep = "&";
        }
        if (hasta != null && !hasta.isBlank()) {
            ruta.append(sep).append("hasta=").append(codificar(hasta));
            sep = "&";
        }
        if (usuario != null && !usuario.isBlank()) {
            ruta.append(sep).append("usuario=").append(codificar(usuario));
        }
        return ejecutarJsonConBearer("GET", ruta.toString(), null, bearerToken, ResumenVentasDto.class);
    }

    public LibroVentasDto consultarLibroVentas(String bearerToken, int ano, int mes, String periodo) {
        String per = periodo != null ? codificar(periodo) : "MES_COMPLETO";
        return ejecutarJsonConBearer("GET",
                "api/v1/reportes/libro-ventas?ano=" + ano + "&mes=" + mes + "&periodo=" + per,
                null, bearerToken, LibroVentasDto.class);
    }

    public List<TicketAnuladoReporteDto> consultarTicketsAnulados(
            String bearerToken, String desde, String hasta, Integer numMesa, String usuario, String tipo, String q) {
        StringBuilder ruta = new StringBuilder("api/v1/reportes/anulados");
        String sep = "?";
        if (desde != null && !desde.isBlank()) {
            ruta.append(sep).append("desde=").append(codificar(desde));
            sep = "&";
        }
        if (hasta != null && !hasta.isBlank()) {
            ruta.append(sep).append("hasta=").append(codificar(hasta));
            sep = "&";
        }
        if (numMesa != null) {
            ruta.append(sep).append("numMesa=").append(numMesa);
            sep = "&";
        }
        if (usuario != null && !usuario.isBlank()) {
            ruta.append(sep).append("usuario=").append(codificar(usuario));
            sep = "&";
        }
        if (tipo != null && !tipo.isBlank()) {
            ruta.append(sep).append("tipo=").append(codificar(tipo));
            sep = "&";
        }
        if (q != null && !q.isBlank()) {
            ruta.append(sep).append("q=").append(codificar(q));
        }
        return ejecutarListaConBearer("GET", ruta.toString(), null, bearerToken, TicketAnuladoReporteDto.class);
    }

    public List<String> listarUsuariosAnulados(String bearerToken) {
        return ejecutarListaConBearer("GET", "api/v1/reportes/anulados/usuarios",
                null, bearerToken, String.class);
    }

    public List<AuditoriaPedidoDto> listarAuditoriaPedidos(String bearerToken, Integer idPedido, int limite) {
        StringBuilder ruta = new StringBuilder("api/v1/auditoria/pedidos?limite=").append(limite);
        if (idPedido != null && idPedido > 0) {
            ruta.append("&idPedido=").append(idPedido);
        }
        return ejecutarListaConBearer("GET", ruta.toString(), null, bearerToken, AuditoriaPedidoDto.class);
    }

    public boolean registrarAuditoriaPedido(
            String bearerToken,
            com.restaurante.shared.dto.SolicitudRegistrarAuditoriaPedidoDto solicitud) {
        Objects.requireNonNull(solicitud, "solicitud es obligatoria");
        java.util.Map<?, ?> resp = ejecutarJsonConBearer(
                "POST", "api/v1/auditoria/pedidos", solicitud, bearerToken, java.util.Map.class);
        return resp != null && Boolean.TRUE.equals(resp.get("registrado"));
    }

    public List<MesoneroResumenDto> listarMesonerosActivos(String bearerToken) {
        return ejecutarListaConBearer("GET", "api/v1/mesoneros", null, bearerToken, MesoneroResumenDto.class);
    }

    public List<MesoneroDetalleDto> listarMesonerosTodos(String bearerToken) {
        return ejecutarListaConBearer("GET", "api/v1/mesoneros/todos", null, bearerToken, MesoneroDetalleDto.class);
    }

    public MesoneroDetalleDto registrarMesonero(String bearerToken, SolicitudMesoneroDto solicitud) {
        Objects.requireNonNull(solicitud, "solicitud es obligatoria");
        return ejecutarJsonConBearer("POST", "api/v1/mesoneros", solicitud, bearerToken, MesoneroDetalleDto.class);
    }

    public MesoneroDetalleDto modificarMesonero(String bearerToken, int idMesonero, SolicitudMesoneroDto solicitud) {
        Objects.requireNonNull(solicitud, "solicitud es obligatoria");
        return ejecutarJsonConBearer("PUT", "api/v1/mesoneros/" + validarId(idMesonero),
                solicitud, bearerToken, MesoneroDetalleDto.class);
    }

    public void cambiarEstadoMesonero(String bearerToken, int idMesonero, boolean activo) {
        ejecutarSinCuerpoConBearer("PUT", "api/v1/mesoneros/" + validarId(idMesonero) + "/estado",
                new SolicitudEstadoUsuarioDto(activo), bearerToken);
    }

    public void eliminarMesonero(String bearerToken, int idMesonero) {
        ejecutarSinCuerpoConBearer("DELETE", "api/v1/mesoneros/" + validarId(idMesonero), null, bearerToken);
    }

    public Optional<PreferenciaTablaDto> cargarPreferenciaTabla(String bearerToken, String clave) {
        HttpResponse<String> response = ejecutar("GET", "api/v1/preferencias-tabla/" + codificar(clave),
                null, validarBearer(bearerToken));
        if (response.statusCode() == 404) {
            return Optional.empty();
        }
        if (response.statusCode() == 200) {
            return Optional.of(deserializar(response.body(), PreferenciaTablaDto.class));
        }
        throw traducirErrorHttp(response.statusCode(), response.body());
    }

    public PreferenciaTablaDto guardarPreferenciaTabla(String bearerToken, String clave, String layoutJson) {
        return ejecutarJsonConBearer("PUT", "api/v1/preferencias-tabla/" + codificar(clave),
                new PreferenciaTablaDto(clave, layoutJson), bearerToken, PreferenciaTablaDto.class);
    }

    public List<ItemInventarioDto> listarInventario(String bearerToken) {
        return ejecutarListaConBearer("GET", "api/v1/inventario", null, bearerToken, ItemInventarioDto.class);
    }

    public List<ItemVentaProductoDto> listarVentasPorProducto(
            String bearerToken, LocalDate desde, LocalDate hasta, boolean soloControlStock) {
        StringBuilder ruta = new StringBuilder("api/v1/dashboard/ventas-productos?soloControlStock=")
                .append(soloControlStock);
        if (desde != null) {
            ruta.append("&desde=").append(codificar(desde.toString()));
        }
        if (hasta != null) {
            ruta.append("&hasta=").append(codificar(hasta.toString()));
        }
        return ejecutarListaConBearer("GET", ruta.toString(), null, bearerToken, ItemVentaProductoDto.class);
    }

    public List<com.restaurante.shared.dto.ItemEstadisticaMesoneroDto> listarEstadisticasMesoneros(
            String bearerToken, LocalDate desde, LocalDate hasta) {
        StringBuilder ruta = new StringBuilder("api/v1/dashboard/estadisticas-mesoneros");
        if (desde != null && hasta != null) {
            ruta.append("?desde=").append(codificar(desde.toString()))
                .append("&hasta=").append(codificar(hasta.toString()));
        }
        return ejecutarListaConBearer("GET", ruta.toString(), null, bearerToken,
                com.restaurante.shared.dto.ItemEstadisticaMesoneroDto.class);
    }

    public List<MovimientoInventarioDto> listarMovimientosInventario(
            String bearerToken, Integer idPlato, int limite) {
        StringBuilder ruta = new StringBuilder("api/v1/inventario/movimientos?limite=").append(Math.max(1, limite));
        if (idPlato != null && idPlato > 0) {
            ruta.append("&idPlato=").append(idPlato);
        }
        return ejecutarListaConBearer("GET", ruta.toString(), null, bearerToken, MovimientoInventarioDto.class);
    }

    public MovimientoInventarioDto registrarMovimientoInventario(
            String bearerToken, SolicitudMovimientoInventarioDto solicitud) {
        return ejecutarJsonConBearer("POST", "api/v1/inventario/movimientos",
                solicitud, bearerToken, MovimientoInventarioDto.class);
    }

    public RespaldoCreadoDto crearRespaldo(String bearerToken) {
        return ejecutarJsonConBearer("POST", "api/v1/operacion/respaldo",
                Map.of(), bearerToken, RespaldoCreadoDto.class);
    }

    /**
     * Suscribe el canal SSE de invalidaciones del backend. Cada evento
     * {@code actualizacion} se entrega como su JSON de datos; la reconexión es
     * automática con espera creciente y {@code Last-Event-ID}. Cerrar la
     * suscripción detiene el hilo lector sin bloquear a quien llama.
     */
    public AutoCloseable suscribirEventos(String bearerToken, Consumer<String> alRecibirDatos) {
        String token = validarBearer(bearerToken);
        Objects.requireNonNull(alRecibirDatos, "alRecibirDatos es obligatorio");
        AtomicBoolean abierto = new AtomicBoolean(true);
        AtomicReference<Stream<String>> flujoActivo = new AtomicReference<>();
        AtomicLong ultimoEventoId = new AtomicLong(0);
        Thread lector = Thread.ofVirtual().name("lector-eventos-sse").start(() -> {
            long backoffMs = 1_000;
            while (abierto.get()) {
                try {
                    HttpRequest.Builder builder = HttpRequest.newBuilder(
                                    baseUriNormalizada.resolve("api/v1/eventos?token=" + codificar(token)))
                            .header("Accept", "text/event-stream")
                            .GET();
                    long ultimo = ultimoEventoId.get();
                    if (ultimo > 0) {
                        builder.header("Last-Event-Id", String.valueOf(ultimo));
                    }
                    HttpResponse<Stream<String>> respuesta =
                            httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofLines());
                    if (respuesta.statusCode() != 200) {
                        LOGGER.log(Level.FINE, "Canal SSE no disponible (HTTP " + respuesta.statusCode() + "); reintentando");
                        respuesta.body().close();
                        dormir(backoffMs);
                        backoffMs = Math.min(backoffMs * 2, 30_000);
                        continue;
                    }
                    backoffMs = 1_000;
                    Stream<String> cuerpo = respuesta.body();
                    flujoActivo.set(cuerpo);
                    consumirEventos(cuerpo, ultimoEventoId, alRecibirDatos, abierto);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    return;
                } catch (IOException | RuntimeException ex) {
                    if (abierto.get()) {
                        LOGGER.log(Level.FINE, "Canal SSE interrumpido; reintentando: " + ex.getMessage());
                        dormir(backoffMs);
                        backoffMs = Math.min(backoffMs * 2, 30_000);
                    }
                } finally {
                    Stream<String> cuerpo = flujoActivo.getAndSet(null);
                    if (cuerpo != null) {
                        try {
                            cuerpo.close();
                        } catch (RuntimeException ignorada) {
                            // El flujo ya estaba cerrado por el cierre de la suscripción.
                        }
                    }
                }
            }
        });
        return () -> {
            abierto.set(false);
            Stream<String> cuerpo = flujoActivo.getAndSet(null);
            if (cuerpo != null) {
                try {
                    cuerpo.close();
                } catch (RuntimeException ignorada) {
                    // Cerrar dos veces es inofensivo.
                }
            }
            lector.interrupt();
        };
    }

    private static void consumirEventos(Stream<String> cuerpo, AtomicLong ultimoEventoId,
            Consumer<String> alRecibirDatos, AtomicBoolean abierto) {
        String evento = null;
        String id = null;
        StringBuilder datos = new StringBuilder();
        Iterator<String> lineas = cuerpo.iterator();
        while (abierto.get() && lineas.hasNext()) {
            String linea = lineas.next();
            if (linea.isEmpty()) {
                if (datos.length() > 0 && (evento == null || "actualizacion".equals(evento))) {
                    if (id != null) {
                        try {
                            ultimoEventoId.set(Math.max(ultimoEventoId.get(), Long.parseLong(id.trim())));
                        } catch (NumberFormatException ignorada) {
                            // El id no es numérico: no afecta el replay.
                        }
                    }
                    alRecibirDatos.accept(datos.toString());
                }
                evento = null;
                id = null;
                datos.setLength(0);
            } else if (linea.startsWith("event:")) {
                evento = linea.substring("event:".length()).trim();
            } else if (linea.startsWith("data:")) {
                if (datos.length() > 0) {
                    datos.append('\n');
                }
                datos.append(linea.substring("data:".length()).trim());
            } else if (linea.startsWith("id:")) {
                id = linea.substring("id:".length()).trim();
            }
        }
    }

    private static void dormir(long milisegundos) {
        try {
            Thread.sleep(milisegundos);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public void close() {
        httpClient.close();
    }

    private static String codificar(String valor) {
        return URLEncoder.encode(valor != null ? valor : "", StandardCharsets.UTF_8);
    }

    private <T> List<T> ejecutarListaConBearer(String metodo, String ruta, Object cuerpoJson,
            String bearerToken, Class<T> tipoElemento) {
        HttpResponse<String> response = ejecutar(metodo, ruta, cuerpoJson, validarBearer(bearerToken));
        if (response.statusCode() == 200) {
            try {
                var tipoLista = mapper.getTypeFactory().constructCollectionType(List.class, tipoElemento);
                return mapper.readValue(response.body(), tipoLista);
            } catch (Exception ex) {
                throw new IllegalStateException("Error deserializando lista desde backend: " + ex.getMessage(), ex);
            }
        }
        throw traducirErrorHttp(response.statusCode(), response.body());
    }

    private <T> T ejecutarJsonSinToken(String metodo, String ruta, Object cuerpoJson, Class<T> tipo) {
        HttpResponse<String> response = ejecutar(metodo, ruta, cuerpoJson, null);
        if (response.statusCode() == 200) {
            return deserializar(response.body(), tipo);
        }
        throw traducirErrorHttp(response.statusCode(), response.body());
    }

    private <T> T ejecutarJsonConBearer(
            String metodo, String ruta, Object cuerpoJson, String bearerToken, Class<T> tipo) {
        String token = validarBearer(bearerToken);
        HttpResponse<String> response = ejecutar(metodo, ruta, cuerpoJson, token);
        int status = response.statusCode();
        if (status == 200 || status == 201) {
            return deserializar(response.body(), tipo);
        }
        throw traducirErrorHttp(status, response.body());
    }

    private void ejecutarSinCuerpoConBearer(String metodo, String ruta, Object cuerpoJson, String bearerToken) {
        String token = validarBearer(bearerToken);
        HttpResponse<String> response = ejecutar(metodo, ruta, cuerpoJson, token);
        int status = response.statusCode();
        if (status != 200 && status != 204) {
            throw traducirErrorHttp(status, response.body());
        }
    }

    private static String urlEncode(String valor) {
        return URLEncoder.encode(valor, StandardCharsets.UTF_8);
    }

    private static String validarBearer(String bearerToken) {
        if (bearerToken == null || bearerToken.isBlank()) {
            throw new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO, "No hay sesión activa");
        }
        return bearerToken.trim();
    }

    private HttpResponse<String> ejecutar(String metodo, String rutaRelativa, Object cuerpoJson, String bearerToken) {
        return ejecutar(metodo, rutaRelativa, cuerpoJson, bearerToken, null);
    }

    private HttpResponse<String> ejecutar(String metodo, String rutaRelativa, Object cuerpoJson,
            String bearerToken, String idempotencyKey) {
        return ejecutar(metodo, rutaRelativa, cuerpoJson, bearerToken, idempotencyKey, null);
    }

    private HttpResponse<String> ejecutar(String metodo, String rutaRelativa, Object cuerpoJson,
            String bearerToken, String idempotencyKey, String supervisorTokenOpcional) {
        URI destino = baseUriNormalizada.resolve(rutaRelativa);
        HttpRequest.Builder builder = HttpRequest.newBuilder(destino)
                .timeout(timeout)
                .header("Accept", "application/json");
        if (bearerToken != null) {
            builder.header("Authorization", "Bearer " + bearerToken);
        }
        if (idempotencyKey != null) builder.header("Idempotency-Key", idempotencyKey);
        if (supervisorTokenOpcional != null && !supervisorTokenOpcional.isBlank()) {
            builder.header(com.restaurante.shared.seguridad.AccionesSupervisables.HEADER_SUPERVISOR_TOKEN,
                    supervisorTokenOpcional.trim());
        }
        if (cuerpoJson != null) {
            String json = serializarJson(cuerpoJson);
            builder.header("Content-Type", "application/json; charset=UTF-8");
            builder.method(metodo, HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8));
        } else {
            builder.method(metodo, HttpRequest.BodyPublishers.noBody());
        }
        try {
            return httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new ExcepcionApi(CodigoErrorApi.SERVICIO_NO_DISPONIBLE, "Solicitud interrumpida hacia el backend", Map.of(), ex);
        } catch (IOException ex) {
            throw new ExcepcionApi(CodigoErrorApi.SERVICIO_NO_DISPONIBLE, "No hay conexión con el servidor backend", Map.of(), ex);
        }
    }

    private String serializarJson(Object valor) {
        try {
            return mapper.writeValueAsString(valor);
        } catch (IOException ex) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "No se pudo serializar la solicitud", Map.of(), ex);
        }
    }

    private <T> T deserializar(String json, Class<T> tipo) {
        if (json == null || json.isBlank()) {
            throw new ExcepcionApi(CodigoErrorApi.ERROR_INTERNO, "Respuesta vacía del backend");
        }
        try {
            return mapper.readValue(json, tipo);
        } catch (IOException | IllegalArgumentException ex) {
            throw new ExcepcionApi(CodigoErrorApi.ERROR_INTERNO, "Respuesta JSON inválida del backend", Map.of(), ex);
        }
    }

    private Optional<ErrorApiDto> intentarLeerErrorDto(String body, int status) {
        if (body == null || body.isBlank()) {
            return Optional.empty();
        }
        try {
            return Optional.of(mapper.readValue(body, ErrorApiDto.class));
        } catch (IOException | IllegalArgumentException ex) {
            LOGGER.log(Level.WARNING, "Cuerpo de error HTTP " + status + " no cumple ErrorApiDto: " + ex.getMessage());
            return Optional.empty();
        }
    }

    private ExcepcionApi traducirErrorHttp(int status, String body) {
        Optional<ErrorApiDto> error = intentarLeerErrorDto(body, status);
        if (error.isPresent()) {
            ErrorApiDto err = error.get();
            return new ExcepcionApi(parsearCodigo(err.codigo(), status), err.mensaje(), err.detalles());
        }
        return new ExcepcionApi(CodigoErrorApi.desdeStatusHttp(status), "Error HTTP " + status + " del backend");
    }

    private static CodigoErrorApi parsearCodigo(String raw, int status) {
        if (raw != null && !raw.isBlank()) {
            try {
                return CodigoErrorApi.valueOf(raw.trim());
            } catch (IllegalArgumentException ignored) {
            }
        }
        return CodigoErrorApi.desdeStatusHttp(status);
    }

    private static URI normalizarBaseUri(URI baseUri) {
        Objects.requireNonNull(baseUri, "baseUri es obligatorio");
        String scheme = baseUri.getScheme();
        if (scheme == null || (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme))) {
            throw new IllegalArgumentException("baseUri debe usar esquema http o https");
        }
        if (baseUri.getHost() == null || baseUri.getHost().isBlank()) {
            throw new IllegalArgumentException("baseUri debe especificar un host");
        }
        if (baseUri.getUserInfo() != null || baseUri.getQuery() != null || baseUri.getFragment() != null) {
            throw new IllegalArgumentException("baseUri no debe incluir credenciales, query ni fragmento");
        }
        String raw = baseUri.toString();
        return raw.endsWith("/") ? baseUri : URI.create(raw + "/");
    }

    private static Duration validarTimeout(Duration timeout) {
        Objects.requireNonNull(timeout, "timeout es obligatorio");
        if (timeout.isZero() || timeout.isNegative()) {
            throw new IllegalArgumentException("timeout debe ser positivo");
        }
        return timeout;
    }

    private static ObjectMapper crearMapper() {
        return new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
                .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
    }
}
