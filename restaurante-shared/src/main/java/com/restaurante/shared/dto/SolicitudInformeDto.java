package com.restaurante.shared.dto;

import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/** Solicitud de informe gerencial: tipo, rango de fechas inclusivo y formato de salida. */
public record SolicitudInformeDto(
        TipoInforme tipo,
        LocalDate desde,
        LocalDate hasta,
        FormatoInforme formato
) {
    public static final int MAX_DIAS_RANGO = 366;

    public SolicitudInformeDto {
        if (tipo == null) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El informe debe indicar su tipo.");
        }
        if (desde == null || hasta == null) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El informe debe indicar el rango de fechas completo.");
        }
        if (formato == null) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El informe debe indicar el formato (CSV o PDF).");
        }
        if (desde.isAfter(hasta)) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "La fecha inicial no puede ser posterior a la final.");
        }
        if (ChronoUnit.DAYS.between(desde, hasta) + 1 > MAX_DIAS_RANGO) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                    "El rango del informe no puede superar " + MAX_DIAS_RANGO + " días.");
        }
    }

    /** Días inclusivos del rango solicitado. */
    public long dias() {
        return ChronoUnit.DAYS.between(desde, hasta) + 1;
    }

    /** Nombre de archivo determinista: informe-&lt;slug&gt;-&lt;desde&gt;-&lt;hasta&gt;.&lt;extensión&gt;. */
    public String nombreArchivo() {
        return "informe-" + tipo.slug() + "-" + desde + "-" + hasta + "." + formato.extension();
    }
}
