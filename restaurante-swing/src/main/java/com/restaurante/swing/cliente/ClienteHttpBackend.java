package com.restaurante.swing.cliente;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.restaurante.shared.dto.ErrorApiDto;
import com.restaurante.shared.dto.RespuestaSaludDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.Objects;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Cliente HTTP del frontend Swing para consultar el backend REST sin dependencias JDBC. */
public final class ClienteHttpBackend implements AutoCloseable {

    private static final Logger LOGGER = Logger.getLogger(ClienteHttpBackend.class.getName());

    private final URI baseUriNormalizada;
    private final Duration timeout;
    private final HttpClient httpClient;
    private final boolean clientePropio;
    private final ObjectMapper mapper;

    public ClienteHttpBackend(URI baseUri, Duration timeout) {
        this(
                baseUri,
                timeout,
                HttpClient.newBuilder()
                        .connectTimeout(validarTimeout(timeout))
                        .followRedirects(HttpClient.Redirect.NEVER)
                        .build(),
                crearMapper(),
                true
        );
    }

    public ClienteHttpBackend(URI baseUri, Duration timeout, HttpClient httpClient, ObjectMapper mapper) {
        this(baseUri, timeout, httpClient, mapper, false);
    }

    private ClienteHttpBackend(
            URI baseUri,
            Duration timeout,
            HttpClient httpClient,
            ObjectMapper mapper,
            boolean clientePropio
    ) {
        this.baseUriNormalizada = normalizarBaseUri(baseUri);
        this.timeout = validarTimeout(timeout);
        this.httpClient = Objects.requireNonNull(httpClient, "httpClient es obligatorio");
        this.mapper = Objects.requireNonNull(mapper, "mapper es obligatorio");
        this.clientePropio = clientePropio;
    }

    public RespuestaSaludDto consultarSalud() {
        HttpResponse<String> response = ejecutarGet("api/v1/health");
        int status = response.statusCode();
        String body = response.body();
        if (status == 200) {
            return deserializarSalud(body);
        }
        if (status == 503) {
            try {
                return deserializarSalud(body);
            } catch (ExcepcionApi ignored) {
                // Proxy o balanceador puede responder 503 en HTML o texto plano sin JSON de salud.
                throw new ExcepcionApi(CodigoErrorApi.SERVICIO_NO_DISPONIBLE, extraerMensajeSeguro(body, "Servicio no disponible"));
            }
        }
        throw traducirErrorHttp(status, body);
    }

    @Override
    public void close() {
        if (clientePropio) {
            httpClient.close();
        }
    }

    private HttpResponse<String> ejecutarGet(String rutaRelativa) {
        URI destino = baseUriNormalizada.resolve(rutaRelativa);
        HttpRequest request = HttpRequest.newBuilder(destino)
                .timeout(timeout)
                .header("Accept", "application/json")
                .GET()
                .build();
        try {
            return httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new ExcepcionApi(CodigoErrorApi.SERVICIO_NO_DISPONIBLE, "Solicitud interrumpida hacia el backend", Map.of(), ex);
        } catch (IOException ex) {
            throw new ExcepcionApi(CodigoErrorApi.SERVICIO_NO_DISPONIBLE, "No hay conexión con el servidor backend", Map.of(), ex);
        }
    }

    private RespuestaSaludDto deserializarSalud(String json) {
        if (json == null || json.isBlank()) {
            throw new ExcepcionApi(CodigoErrorApi.ERROR_INTERNO, "Respuesta vacía del backend");
        }
        try {
            return mapper.readValue(json, RespuestaSaludDto.class);
        } catch (IOException | IllegalArgumentException ex) {
            throw new ExcepcionApi(CodigoErrorApi.ERROR_INTERNO, "Respuesta JSON inválida del backend", Map.of(), ex);
        }
    }

    private ExcepcionApi traducirErrorHttp(int status, String body) {
        if (body != null && !body.isBlank()) {
            try {
                ErrorApiDto err = mapper.readValue(body, ErrorApiDto.class);
                CodigoErrorApi codigo = parsearCodigo(err.codigo(), status);
                return new ExcepcionApi(codigo, err.mensaje(), err.detalles());
            } catch (IOException | IllegalArgumentException ex) {
                LOGGER.log(Level.WARNING, "Cuerpo de error HTTP " + status + " no cumple ErrorApiDto: " + ex.getMessage());
            }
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

    private String extraerMensajeSeguro(String body, String respaldo) {
        if (body != null && !body.isBlank()) {
            try {
                ErrorApiDto err = mapper.readValue(body, ErrorApiDto.class);
                return err.mensaje();
            } catch (Exception ignored) {
            }
        }
        return respaldo;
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
