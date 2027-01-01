package com.restaurante.instalador;

import java.util.Locale;

/**
 * Regla de seguridad en ejecución: en Windows 10/11 la aplicación solo puede
 * ejecutarse desde C:\Restaurant-CAPIP_Sistemas (salvo bypass explícito dev/test).
 */
public final class GuardRutaFijaWindows {

    private GuardRutaFijaWindows() {
    }

    public static boolean esRutaPermitida(String osNombre, String dirActual, boolean bypassDev) {
        if (bypassDev) {
            return true;
        }
        if (osNombre == null || !osNombre.toLowerCase(Locale.ROOT).startsWith("windows")) {
            return true;
        }
        if (dirActual == null || dirActual.isBlank()) {
            return false;
        }
        String norm = normalizar(dirActual);
        String fija = normalizar(EvaluadorEntorno.RUTA_FIJA_WINDOWS);
        return norm.equals(fija);
    }

    private static String normalizar(String ruta) {
        String s = ruta.trim().replace('/', '\\').toLowerCase(Locale.ROOT);
        while (s.endsWith("\\") && s.length() > 3) {
            s = s.substring(0, s.length() - 1);
        }
        return s;
    }
}
