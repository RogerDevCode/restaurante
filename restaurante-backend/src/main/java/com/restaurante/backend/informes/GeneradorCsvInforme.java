package com.restaurante.backend.informes;

import com.restaurante.shared.dto.SolicitudInformeDto;
import com.restaurante.shared.informes.SanitizadorCsv;

import java.nio.charset.StandardCharsets;
import java.util.List;

/** Generador CSV de informes: UTF-8 con BOM, separador ';' y neutralización de formula injection. */
public final class GeneradorCsvInforme {
    private GeneradorCsvInforme() {
    }

    public static byte[] generar(InformeTabla tabla, SolicitudInformeDto solicitud, String usuarioEmisor) {
        StringBuilder sb = new StringBuilder();
        sb.append('\uFEFF');
        sb.append(linea(tabla.encabezados())).append("\r\n");
        for (List<String> fila : tabla.filas()) {
            sb.append(linea(fila)).append("\r\n");
        }
        for (String lineaPie : tabla.pie()) {
            sb.append(escapeCelda(lineaPie)).append("\r\n");
        }
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    static String linea(List<String> celdas) {
        return SanitizadorCsv.linea(celdas);
    }

    /** Neutraliza el inicio de fórmula y entrecomilla celdas con separador, comillas o saltos. */
    static String escapeCelda(String celda) {
        return SanitizadorCsv.escapeCelda(celda);
    }
}
