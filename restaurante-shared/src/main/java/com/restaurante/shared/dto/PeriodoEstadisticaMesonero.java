package com.restaurante.shared.dto;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.Objects;

/**
 * Períodos estándar para consultar estadísticas de rendimiento de mesoneros
 * (diarias, semanales, mensuales, anuales, histórico total y rango personalizado).
 */
public enum PeriodoEstadisticaMesonero {
    HOY("Hoy"),
    AYER("Ayer"),
    ESTA_SEMANA("Esta semana"),
    ULTIMOS_7_DIAS("Últimos 7 días"),
    ESTE_MES("Este mes"),
    ULTIMOS_30_DIAS("Últimos 30 días"),
    ESTE_ANO("Este año"),
    HISTORICO("Histórico (todo)"),
    PERSONALIZADO("Personalizado");

    private final String etiqueta;

    PeriodoEstadisticaMesonero(String etiqueta) {
        this.etiqueta = etiqueta;
    }

    public String etiqueta() {
        return etiqueta;
    }

    @Override
    public String toString() {
        return etiqueta;
    }

    /**
     * Resuelve el rango inclusivo {@code [desde, hasta]} respecto a {@code referencia}.
     * Para {@link #HISTORICO}, devuelve {@code RangoFechas(null, null)}.
     */
    public RangoFechas rango(LocalDate referencia) {
        LocalDate hoy = Objects.requireNonNull(referencia, "referencia es obligatoria");
        return switch (this) {
            case HOY, PERSONALIZADO -> new RangoFechas(hoy, hoy);
            case AYER -> {
                LocalDate ayer = hoy.minusDays(1);
                yield new RangoFechas(ayer, ayer);
            }
            case ESTA_SEMANA -> new RangoFechas(
                    hoy.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)), hoy);
            case ULTIMOS_7_DIAS -> new RangoFechas(hoy.minusDays(6), hoy);
            case ESTE_MES -> new RangoFechas(hoy.withDayOfMonth(1), hoy);
            case ULTIMOS_30_DIAS -> new RangoFechas(hoy.minusDays(29), hoy);
            case ESTE_ANO -> new RangoFechas(hoy.withDayOfYear(1), hoy);
            case HISTORICO -> new RangoFechas(null, null);
        };
    }

    public record RangoFechas(LocalDate desde, LocalDate hasta) {
        public RangoFechas {
            if ((desde == null) != (hasta == null)) {
                throw new IllegalArgumentException("desde y hasta deben ser ambos nulos (histórico) o ambos definidos.");
            }
            if (desde != null && hasta.isBefore(desde)) {
                throw new IllegalArgumentException("hasta no puede ser anterior a desde.");
            }
        }

        public boolean esHistorico() {
            return desde == null && hasta == null;
        }
    }
}
