package com.restaurante.swing.cliente;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.restaurante.shared.dto.CategoriaDto;
import com.restaurante.shared.dto.ConfiguracionOperativaDto;
import com.restaurante.shared.dto.ConteoPedidosPlatoDto;
import com.restaurante.shared.dto.EmpresaConfigDto;
import com.restaurante.shared.dto.ErrorApiDto;
import com.restaurante.shared.dto.EstadoTasaCambioDto;
import com.restaurante.shared.dto.MesaDto;
import com.restaurante.shared.dto.PlatoDto;
import com.restaurante.shared.dto.RespuestaLoginDto;
import com.restaurante.shared.dto.RespuestaSaludDto;
import com.restaurante.shared.dto.ResultadoActualizacionPreciosPlatoDto;
import com.restaurante.shared.dto.ResultadoTasaCambioDto;
import com.restaurante.shared.dto.SalaDto;
import com.restaurante.shared.dto.SolicitudActualizarConfiguracionDto;
import com.restaurante.shared.dto.SolicitudActualizarEmpresaDto;
import com.restaurante.shared.dto.SolicitudActualizarTasaDto;
import com.restaurante.shared.dto.SolicitudAsignarCategoriaPlatoDto;
import com.restaurante.shared.dto.SolicitudCambiarEstadoCategoriaDto;
import com.restaurante.shared.dto.SolicitudFavoritoDto;
import com.restaurante.shared.dto.SolicitudGuardarCategoriaDto;
import com.restaurante.shared.dto.SolicitudGuardarPlatoDto;
import com.restaurante.shared.dto.SolicitudGuardarSalaDto;
import com.restaurante.shared.dto.SolicitudLoginDto;
import com.restaurante.shared.dto.SolicitudReasignarCategoriaDto;
import com.restaurante.shared.dto.UsuarioSesionDto;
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
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;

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

    public EstadoTasaCambioDto consultarTasaCambio(String bearerToken) {
        return ejecutarJsonConBearer("GET", "api/v1/tasa-cambio", null, bearerToken, EstadoTasaCambioDto.class);
    }

    public ResultadoTasaCambioDto actualizarTasaCambio(String bearerToken, SolicitudActualizarTasaDto solicitud) {
        Objects.requireNonNull(solicitud, "solicitud es obligatoria");
        return ejecutarJsonConBearer("PUT", "api/v1/tasa-cambio", solicitud, bearerToken, ResultadoTasaCambioDto.class);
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

    @Override
    public void close() {
        httpClient.close();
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
        URI destino = baseUriNormalizada.resolve(rutaRelativa);
        HttpRequest.Builder builder = HttpRequest.newBuilder(destino)
                .timeout(timeout)
                .header("Accept", "application/json");
        if (bearerToken != null) {
            builder.header("Authorization", "Bearer " + bearerToken);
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
