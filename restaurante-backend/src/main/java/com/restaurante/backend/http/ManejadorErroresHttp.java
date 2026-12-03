package com.restaurante.backend.http;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.restaurante.shared.dto.ErrorApiDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import io.javalin.http.Context;
import io.javalin.http.HttpResponseException;
import io.javalin.router.JavalinDefaultRoutingApi;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Clock;
import java.util.Map;
import java.util.Objects;

/** Traduce excepciones y errores HTTP a {@link ErrorApiDto} de forma uniforme y sin filtrar detalles internos. */
public final class ManejadorErroresHttp {

    private static final Logger LOGGER = LoggerFactory.getLogger(ManejadorErroresHttp.class);

    private final Clock clock;

    public ManejadorErroresHttp(Clock clock) {
        this.clock = Objects.requireNonNull(clock, "clock es obligatorio");
    }

    public void registrar(JavalinDefaultRoutingApi routes) {
        routes.exception(ExcepcionApi.class, (ex, ctx) -> responder(
                ctx,
                ex.getStatusHttp(),
                ErrorApiDto.of(ex.getCodigo(), ex.getMessage(), ctx.path(), clock.instant(), ex.getDetalles())
        ));

        routes.exception(JsonProcessingException.class, (ex, ctx) -> responder(
                ctx,
                CodigoErrorApi.VALIDACION.statusHttp(),
                ErrorApiDto.of(
                        CodigoErrorApi.VALIDACION,
                        extraerMensajeJackson(ex),
                        ctx.path(),
                        clock.instant(),
                        Map.of()
                )
        ));

        routes.exception(HttpResponseException.class, (ex, ctx) -> {
            CodigoErrorApi codigo = CodigoErrorApi.desdeStatusHttp(ex.getStatus());
            responder(
                    ctx,
                    ex.getStatus(),
                    ErrorApiDto.of(
                            codigo,
                            mensajeSeguro(ex.getMessage(), "Error HTTP " + ex.getStatus()),
                            ctx.path(),
                            clock.instant(),
                            ex.getDetails()
                    )
            );
        });

        routes.exception(Exception.class, (ex, ctx) -> {
            LOGGER.error("Error no controlado atendiendo {} {}", ctx.method(), ctx.path(), ex);
            responder(
                    ctx,
                    CodigoErrorApi.ERROR_INTERNO.statusHttp(),
                    ErrorApiDto.of(
                            CodigoErrorApi.ERROR_INTERNO,
                            "Error interno del servidor",
                            ctx.path(),
                            clock.instant(),
                            Map.of()
                    )
            );
        });

        routes.error(404, ctx -> {
            if (Boolean.TRUE.equals(ctx.attribute("restaurante.errorApiAtendido"))) {
                return;
            }
            responder(
                    ctx,
                    404,
                    ErrorApiDto.of(
                            CodigoErrorApi.NO_ENCONTRADO,
                            "Recurso no encontrado",
                            ctx.path(),
                            clock.instant(),
                            Map.of()
                    )
            );
        });
    }

    private static String extraerMensajeJackson(JsonProcessingException ex) {
        if (ex instanceof JsonMappingException && ex.getCause() instanceof ExcepcionApi apiEx
                && apiEx.getMessage() != null && !apiEx.getMessage().isBlank()) {
            return apiEx.getMessage();
        }
        if (ex instanceof JsonMappingException && ex.getCause() instanceof IllegalArgumentException iae
                && iae.getClass() == IllegalArgumentException.class
                && iae.getMessage() != null && !iae.getMessage().isBlank()) {
            return iae.getMessage();
        }
        return "Cuerpo JSON inválido o incompleto";
    }

    private static String mensajeSeguro(String mensaje, String respaldo) {
        return (mensaje != null && !mensaje.isBlank()) ? mensaje : respaldo;
    }

    private static void responder(Context ctx, int status, ErrorApiDto dto) {
        ctx.attribute("restaurante.errorApiAtendido", Boolean.TRUE);
        ctx.status(status).json(dto);
    }
}
