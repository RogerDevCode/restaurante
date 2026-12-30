package com.restaurante.backend.salud;

import com.restaurante.shared.dto.RespuestaSaludDto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Clock;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/** Caso de uso de verificación de salud del backend. */
public final class ServicioSaludBackend {

    private static final Logger LOGGER = LoggerFactory.getLogger(ServicioSaludBackend.class);

    private final BooleanSupplier sondaBaseDatos;
    private final Supplier<Integer> proveedorVersionEsquema;
    private final Clock clock;
    private final String nombreServicio;
    private final String version;

    public ServicioSaludBackend(
            BooleanSupplier sondaBaseDatos,
            Clock clock,
            String nombreServicio,
            String version
    ) {
        this(sondaBaseDatos, () -> null, clock, nombreServicio, version);
    }

    public ServicioSaludBackend(
            BooleanSupplier sondaBaseDatos,
            Supplier<Integer> proveedorVersionEsquema,
            Clock clock,
            String nombreServicio,
            String version
    ) {
        this.sondaBaseDatos = Objects.requireNonNull(sondaBaseDatos, "sondaBaseDatos es obligatorio");
        this.proveedorVersionEsquema = proveedorVersionEsquema != null ? proveedorVersionEsquema : () -> null;
        this.clock = Objects.requireNonNull(clock, "clock es obligatorio");
        if (nombreServicio == null || nombreServicio.isBlank()) {
            throw new IllegalArgumentException("nombreServicio es obligatorio");
        }
        if (version == null || version.isBlank()) {
            throw new IllegalArgumentException("version es obligatoria");
        }
        this.nombreServicio = nombreServicio;
        this.version = version;
    }

    public RespuestaSaludDto consultar() {
        boolean bdDisponible;
        try {
            bdDisponible = sondaBaseDatos.getAsBoolean();
        } catch (RuntimeException ex) {
            LOGGER.warn("Error verificando disponibilidad de base de datos", ex);
            bdDisponible = false;
        }
        Integer versionEsquema = null;
        if (bdDisponible) {
            try {
                versionEsquema = proveedorVersionEsquema.get();
            } catch (RuntimeException ex) {
                LOGGER.debug("No se pudo obtener versión de esquema BD: {}", ex.getMessage());
            }
        }
        String estado = bdDisponible ? "OK" : "DEGRADADO";
        return new RespuestaSaludDto(
                estado,
                nombreServicio,
                version,
                bdDisponible,
                clock.instant(),
                versionEsquema,
                com.restaurante.shared.config.VersionSistema.VERSION_ESQUEMA_BD,
                com.restaurante.shared.config.VersionSistema.commitCorto());
    }
}
