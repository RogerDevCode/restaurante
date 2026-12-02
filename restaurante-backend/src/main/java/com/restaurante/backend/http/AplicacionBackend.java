package com.restaurante.backend.http;

import com.restaurante.backend.salud.ServicioSaludBackend;
import com.restaurante.shared.dto.RespuestaSaludDto;
import io.javalin.Javalin;

import java.time.Clock;
import java.util.List;
import java.util.Objects;

/** Ensamblador HTTP del servidor Javalin 7 con virtual threads, Jackson, CORS y módulos de rutas. */
public final class AplicacionBackend {

    private final ServicioSaludBackend servicioSalud;
    private final Clock clock;
    private final List<String> origenesCors;
    private final List<ModuloRutas> modulosRutas;

    public AplicacionBackend(
            ServicioSaludBackend servicioSalud,
            Clock clock,
            List<String> origenesCors,
            List<ModuloRutas> modulosRutas
    ) {
        this.servicioSalud = Objects.requireNonNull(servicioSalud, "servicioSalud es obligatorio");
        this.clock = Objects.requireNonNull(clock, "clock es obligatorio");
        this.origenesCors = origenesCors == null ? List.of() : List.copyOf(origenesCors);
        this.modulosRutas = modulosRutas == null ? List.of() : List.copyOf(modulosRutas);
    }

    public Javalin crearApp() {
        ManejadorErroresHttp manejadorErrores = new ManejadorErroresHttp(clock);
        return Javalin.create(config -> {
            config.concurrency.useVirtualThreads = true;
            config.jsonMapper(FabricaJackson.crearJsonMapper(true));

            if (!origenesCors.isEmpty()) {
                String primero = origenesCors.getFirst();
                String[] restantes = origenesCors.subList(1, origenesCors.size()).toArray(String[]::new);
                config.bundledPlugins.enableCors(cors -> cors.addRule(rule -> rule.allowHost(primero, restantes)));
            }

            manejadorErrores.registrar(config.routes);

            config.routes.get("/api/v1/health", ctx -> {
                RespuestaSaludDto salud = servicioSalud.consultar();
                ctx.status(salud.baseDatosDisponible() ? 200 : 503).json(salud);
            });

            for (ModuloRutas modulo : modulosRutas) {
                modulo.registrar(config.routes);
            }
        });
    }
}
