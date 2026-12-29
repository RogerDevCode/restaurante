package com.restaurante.shared.catalogo;

import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import java.text.Normalizer;
import java.util.regex.Pattern;

/**
 * Validación por allowlist y transliteración ESC/POS segura para alias cortos de grupo en mesas.
 * Impide inyección XSS/HTML en Swing/PWA e inyección de comandos de control/gaveta ESC/POS en impresoras térmicas.
 */
public final class AliasMesaSanitizador {

    public static final int MAX_LONGITUD = 40;
    private static final Pattern ALLOWLIST = Pattern.compile("^[\\p{L}\\p{N} .,'\\-_+()/#]{0,40}$");
    private static final Pattern COMBINING_MARKS = Pattern.compile("\\p{InCombiningDiacriticalMarks}+");

    private AliasMesaSanitizador() {}

    /**
     * Valida y normaliza el alias en frontera de escritura.
     * Un valor nulo o solo espacios se normaliza a {@code ""} (indica limpiar/quitar alias).
     * Lanza {@link ExcepcionApi} ({@code VALIDACION}) si supera 40 caracteres o contiene caracteres fuera de allowlist.
     */
    public static String validarYNormalizar(String raw) {
        if (raw == null) return "";
        String limpio = raw.trim();
        if (limpio.isEmpty()) return "";
        if (limpio.length() > MAX_LONGITUD) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                    "El alias de grupo no puede superar " + MAX_LONGITUD + " caracteres.");
        }
        if (!ALLOWLIST.matcher(limpio).matches()) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                    "El alias contiene caracteres no permitidos. Usa solo letras, números y puntuación básica.");
        }
        return limpio;
    }

    /**
     * Translitera un alias a ASCII imprimible ({@code 0x20..0x7E}) seguro para impresoras térmicas ESC/POS,
     * eliminando diacríticos y descartando cualquier byte de control ({@code < 0x20} o {@code >= 0x7F}).
     */
    public static String transliterarEscPos(String raw) {
        if (raw == null || raw.isBlank()) return "";
        String descompuesto = Normalizer.normalize(raw.trim(), Normalizer.Form.NFD);
        String sinTildes = COMBINING_MARKS.matcher(descompuesto).replaceAll("");
        StringBuilder sb = new StringBuilder(Math.min(MAX_LONGITUD, sinTildes.length()));
        boolean ultimoEspacio = false;
        for (int i = 0; i < sinTildes.length() && sb.length() < MAX_LONGITUD; i++) {
            char c = sinTildes.charAt(i);
            if (c >= 0x20 && c <= 0x7E) {
                if (c == ' ') {
                    if (!ultimoEspacio && sb.length() > 0) {
                        sb.append(' ');
                        ultimoEspacio = true;
                    }
                } else {
                    sb.append(c);
                    ultimoEspacio = false;
                }
            }
        }
        return sb.toString().trim();
    }
}
