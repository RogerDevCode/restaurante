package com.restaurante.shared.informes;

import java.util.ArrayList;
import java.util.List;

/**
 * Utilidad compartida de saneamiento CSV (separador ';', UTF-8) con neutralización
 * de CSV/formula injection (incluyendo caracteres peligrosos precedidos por espacios).
 */
public final class SanitizadorCsv {

    private static final String PREFIJOS_FORMULA = "=+-@|\t\r\n";

    private SanitizadorCsv() {
    }

    public static String linea(List<String> celdas) {
        if (celdas == null || celdas.isEmpty()) {
            return "";
        }
        List<String> escapadas = new ArrayList<>(celdas.size());
        for (String celda : celdas) {
            escapadas.add(escapeCelda(celda));
        }
        return String.join(";", escapadas);
    }

    /** Neutraliza inicios de fórmula (incluso tras espacios) y entrecomilla celdas con separador, comillas o saltos. */
    public static String escapeCelda(String celda) {
        String valor = celda == null ? "" : celda;
        if (requierePrefijoAntiformula(valor)) {
            valor = "'" + valor;
        }
        if (valor.indexOf(';') >= 0 || valor.indexOf('"') >= 0
                || valor.indexOf('\n') >= 0 || valor.indexOf('\r') >= 0) {
            valor = "\"" + valor.replace("\"", "\"\"") + "\"";
        }
        return valor;
    }

    private static boolean requierePrefijoAntiformula(String valor) {
        if (valor.isEmpty()) {
            return false;
        }
        if (PREFIJOS_FORMULA.indexOf(valor.charAt(0)) >= 0) {
            return true;
        }
        int i = 0;
        while (i < valor.length() && valor.charAt(i) == ' ') {
            i++;
        }
        return i > 0 && i < valor.length() && PREFIJOS_FORMULA.indexOf(valor.charAt(i)) >= 0;
    }
}
