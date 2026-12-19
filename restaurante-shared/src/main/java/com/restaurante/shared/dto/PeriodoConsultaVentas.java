package com.restaurante.shared.dto;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.Objects;

/**
 * Períodos estándar del combo box para consolidación de ventas por producto.
 */
public enum PeriodoConsultaVentas {
    HOY("Hoy"),
    ESTA_SEMANA("Esta semana"),
    ESTE_MES("Este mes"),
    ESTE_ANO("Este año"),
    PERSONALIZADO("Personalizado");

    private final String etiqueta;

    PeriodoConsultaVentas(String etiqueta) {
        this.etiqueta = etiqueta;
    }

    public String etiqueta() {
        return etiqueta;
    }

    @Override
    public String toString() {
        return etiqueta;
    }

    public RangoFechas rango(LocalDate referencia) {
        LocalDate hoy = Objects.requireNonNull(referencia, "referencia es obligatoria");
        return switch (this) {
            case HOY, PERSONALIZADO -> new RangoFechas(hoy, hoy);
            case ESTA_SEMANA -> new RangoFechas(
                    hoy.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)), hoy);
            case ESTE_MES -> new RangoFechas(hoy.withDayOfMonth(1), hoy);
            case ESTE_ANO -> new RangoFechas(hoy.withDayOfYear(1), hoy);
        };
    }

    public record RangoFechas(LocalDate desde, LocalDate hasta) {
        public RangoFechas {
            Objects.requireNonNull(desde, "desde es obligatorio");
            Objects.requireNonNull(hasta, "hasta es obligatorio");
            if (hasta.isBefore(desde)) {
                throw new IllegalArgumentException("hasta no puede ser anterior a desde");
            }
        }
    }
}
