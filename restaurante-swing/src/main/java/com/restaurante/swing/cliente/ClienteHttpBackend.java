package com.restaurante.swing.cliente;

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
import java.time.Duration;
import java.util.Map;
import java.util.Objects;

/** Cliente HTTP del frontend Swing para consumir la API REST del backend sin dependencias JDBC. */
public final class ClienteHttpBackend {

    private final URI baseUri;
    private final Duration timeout;
    private final HttpClient httpClient;
    private final ObjectMapper mapper;
    private volatile String tokenBearer;

    public ClienteHttpBackend(URI baseUri, Duration timeout) {
        this(
                baseUri,
                timeout,
                HttpClient.newBuilder().connectTimeout(Objects.requireNonNull(timeout, "timeout es obligatorio")).build(),
                crearMapper()
        );
    }

    public ClienteHttpBackend(URI baseUri, Duration timeout, HttpClient httpClient, ObjectMapper mapper) {
        this.baseUri = Objects.requireNonNull(baseUri, "baseUri es obligatorio");
        this.timeout = Objects.requireNonNull(timeout, "timeout es obligatorio");
        this.httpClient = Objects.requireNonNull(httpClient, "httpClient es obligatorio");
        this.mapper = Objects.requireNonNull(mapper, "mapper es obligatorio");
    }

    public void establecerTokenBearer(String token) {
        this.tokenBearer = (token == null || token.isBlank()) ? null : token.trim();
    }

    public RespuestaSaludDto consultarSalud() {
        HttpResponse<String> response = ejecutar("GET", "/api/v1/health", null);
        int status = response.statusCode();
        if (status == 200 || status == 503) {
            return deserializar(response.body(), RespuestaSaludDto.class);
        }
        throw traducirErrorHttp(response);
    }

    public <T> T get(String ruta, Class<T> tipoRespuesta) {
        HttpResponse<String> response = ejecutar("GET", ruta, null);
        if (response.statusCode() >= 200 && response.statusCode() < 300) {
            return deserializar(response.body(), tipoRespuesta);
        }
        throw traducirErrorHttp(response);
    }

    public <T> T post(String ruta, Object cuerpo, Class<T> tipoRespuesta) {
        String jsonCuerpo;
        try {
            jsonCuerpo = mapper.writeValueAsString(cuerpo);
        } catch (IOException ex) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "No se pudo serializar la solicitud", Map.of(), ex);
        }
        HttpResponse<String> response = ejecutar("POST", ruta, jsonCuerpo);
        if (response.statusCode() >= 200 && response.statusCode() < 300) {
            return tipoRespuesta == Void.class ? null : deserializar(response.body(), tipoRespuesta);
        }
        throw traducirErrorHttp(response);
    }

    private HttpResponse<String> ejecutar(String metodo, String ruta, String jsonCuerpo) {
        URI destino = baseUri.resolve(ruta);
        HttpRequest.Builder builder = HttpRequest.newBuilder(destino)
                .timeout(timeout)
                .header("Accept", "application/json");
        if (tokenBearer != null) {
            builder.header("Authorization", "Bearer " + tokenBearer);
        }
        if (jsonCuerpo != null) {
            builder.header("Content-Type", "application/json");
            builder.method(metodo, HttpRequest.BodyPublishers.ofString(jsonCuerpo));
        } else {
            builder.method(metodo, HttpRequest.BodyPublishers.noBody());
        }
        try {
            return httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new ExcepcionApi(CodigoErrorApi.SERVICIO_NO_DISPONIBLE, "Solicitud interrumpida hacia el backend", Map.of(), ex);
        } catch (IOException ex) {
            throw new ExcepcionApi(CodigoErrorApi.SERVICIO_NO_DISPONIBLE, "No hay conexión con el servidor backend", Map.of(), ex);
        }
    }

    private <T> T deserializar(String json, Class<T> tipo) {
        try {
            return mapper.readValue(json, tipo);
        } catch (IOException ex) {
            throw new ExcepcionApi(CodigoErrorApi.ERROR_INTERNO, "Respuesta JSON inválida del backend", Map.of(), ex);
        }
    }

    private ExcepcionApi traducirErrorHttp(HttpResponse<String> response) {
        try {
            ErrorApiDto err = mapper.readValue(response.body(), ErrorApiDto.class);
            CodigoErrorApi codigo = parsearCodigo(err.codigo(), response.statusCode());
            return new ExcepcionApi(codigo, err.mensaje(), err.detalles());
        } catch (Exception ignored) {
            CodigoErrorApi codigo = CodigoErrorApi.desdeStatusHttp(response.statusCode());
            return new ExcepcionApi(codigo, "Error HTTP " + response.statusCode() + " del backend");
        }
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

    private static ObjectMapper crearMapper() {
        ObjectMapper mapper = new ObjectMapper();
        mapper.registerModule(new JavaTimeModule());
        mapper.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        return mapper;
    }
}
