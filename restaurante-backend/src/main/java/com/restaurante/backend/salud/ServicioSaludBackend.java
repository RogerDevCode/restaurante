package com.restaurante.backend.salud;

import com.restaurante.shared.dto.RespuestaSaludDto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Clock;
import java.util.Objects;

/** Caso de uso de verificación de salud del backend. */
public final class ServicioSaludBackend {

    private static final Logger LOGGER = LoggerFactory.getLogger(ServicioSaludBackend.class);

    private final PuertoSaludBaseDatos puertoSalud;
    private final Clock clock;
    private final String nombreServicio;
    private final String version;

    public ServicioSaludBackend(
            PuertoSaludBaseDatos puertoSalud,
            Clock clock,
            String nombreServicio,
            String version
    ) {
        this.puertoSalud = Objects.requireNonNull(puertoSalud, "puertoSalud es obligatorio");
        this.clock = Objects.requireNonNull(clock, "clock es obligatorio");
        this.nombreServicio = Objects.requireNonNull(nombreServicio, "nombreServicio es obligatorio");
        this.version = Objects.requireNonNull(version, "version es obligatoria");
    }

    public RespuestaSaludDto consultar() {
        boolean bdDisponible;
        try {
            bdDisponible = puertoSalud.estaDisponible();
        } catch (RuntimeException ex) {
            LOGGER.warn("Error verificando disponibilidad de base de datos: {}", ex.getMessage());
            bdDisponible = false;
        }
        String estado = bdDisponible ? "OK" : "DEGRADADO";
        return new RespuestaSaludDto(estado, nombreServicio, version, bdDisponible, clock.instant());
    }
}
