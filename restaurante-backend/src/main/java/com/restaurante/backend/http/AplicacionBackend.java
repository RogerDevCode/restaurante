package com.restaurante.backend.http;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.restaurante.backend.salud.ServicioSaludBackend;
import com.restaurante.shared.dto.RespuestaSaludDto;
import io.javalin.Javalin;
import io.javalin.json.JavalinJackson;
import io.javalin.router.JavalinDefaultRoutingApi;

import java.time.Clock;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/** Ensamblador HTTP del servidor Javalin 7 con virtual threads, Jackson y CORS opcional. */
public final class AplicacionBackend {

    private final ServicioSaludBackend servicioSalud;
    private final Clock clock;
    private final List<String> origenesCors;
    private final Consumer<JavalinDefaultRoutingApi> rutasAdicionales;

    public AplicacionBackend(
            ServicioSaludBackend servicioSalud,
            Clock clock,
            List<String> origenesCors
    ) {
        this(servicioSalud, clock, origenesCors, null);
    }

    AplicacionBackend(
            ServicioSaludBackend servicioSalud,
            Clock clock,
            List<String> origenesCors,
            Consumer<JavalinDefaultRoutingApi> rutasAdicionales
    ) {
        this.servicioSalud = Objects.requireNonNull(servicioSalud, "servicioSalud es obligatorio");
        this.clock = Objects.requireNonNull(clock, "clock es obligatorio");
        this.origenesCors = origenesCors == null ? List.of() : List.copyOf(origenesCors);
        this.rutasAdicionales = rutasAdicionales;
    }

    public Javalin crearApp() {
        boolean usarVirtualThreads = true;
        ManejadorErroresHttp manejadorErrores = new ManejadorErroresHttp(clock);
        return Javalin.create(config -> {
            config.concurrency.useVirtualThreads = usarVirtualThreads;
            config.jsonMapper(new JavalinJackson(crearObjectMapper(), usarVirtualThreads));

            if (!origenesCors.isEmpty()) {
                if (origenesCors.contains("*")) {
                    config.bundledPlugins.enableCors(cors -> cors.addRule(rule -> rule.anyHost()));
                } else {
                    String primero = origenesCors.getFirst();
                    String[] restantes = origenesCors.subList(1, origenesCors.size()).toArray(String[]::new);
                    config.bundledPlugins.enableCors(cors -> cors.addRule(rule -> rule.allowHost(primero, restantes)));
                }
            }

            manejadorErrores.registrar(config.routes);

            config.routes.get("/api/v1/health", ctx -> {
                RespuestaSaludDto salud = servicioSalud.consultar();
                ctx.status(salud.baseDatosDisponible() ? 200 : 503).json(salud);
            });

            if (rutasAdicionales != null) {
                rutasAdicionales.accept(config.routes);
            }
        });
    }

    static ObjectMapper crearObjectMapper() {
        return new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
                .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .setDefaultPropertyInclusion(JsonInclude.Include.NON_NULL);
    }
}
