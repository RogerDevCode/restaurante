package com.restaurante.backend.informes;

import com.restaurante.shared.dto.SolicitudInformeDto;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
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
        List<String> escapadas = new ArrayList<>(celdas.size());
        for (String celda : celdas) {
            escapadas.add(escapeCelda(celda));
        }
        return String.join(";", escapadas);
    }

    /** Neutraliza el inicio de fórmula y entrecomilla celdas con separador, comillas o saltos. */
    static String escapeCelda(String celda) {
        String valor = celda == null ? "" : celda;
        if (!valor.isEmpty() && "=+-@|\t".indexOf(valor.charAt(0)) >= 0) {
            valor = "'" + valor;
        }
        if (valor.indexOf(';') >= 0 || valor.indexOf('"') >= 0 || valor.indexOf('\n') >= 0 || valor.indexOf('\r') >= 0) {
            valor = "\"" + valor.replace("\"", "\"\"") + "\"";
        }
        return valor;
    }
}
