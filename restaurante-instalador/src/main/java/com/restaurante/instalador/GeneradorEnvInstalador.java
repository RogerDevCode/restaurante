package com.restaurante.instalador;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Genera y lee archivos .env seguros sin exponer secretos fijos.
 */
public final class GeneradorEnvInstalador {

    private static final SecureRandom RNG = new SecureRandom();

    private GeneradorEnvInstalador() {
    }

    public static String generarContenido(String host, int puerto, String baseDatos, String usuario, String clave) {
        String authSecret = hexAleatorio(32);
        String backupKey = hexAleatorio(32);
        return "# Generado por Instalador Restaurante 2026\n"
                + "DB_HOST=" + limpiar(host) + "\n"
                + "DB_PORT=" + puerto + "\n"
                + "DB_NAME=" + limpiar(baseDatos) + "\n"
                + "DB_USER=" + limpiar(usuario) + "\n"
                + "DB_PASSWORD=" + limpiar(clave) + "\n"
                + "DB_URL=jdbc:mysql://" + limpiar(host) + ":" + puerto + "/" + limpiar(baseDatos)
                + "?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC\n"
                + "API_HOST=0.0.0.0\n"
                + "API_PORT=8080\n"
                + "AUTH_TOKEN_SECRET=" + authSecret + "\n"
                + "BACKUP_HMAC_KEY=" + backupKey + "\n";
    }

    public static Map<String, String> leerEnv(Path pathEnv) throws IOException {
        if (pathEnv == null || !Files.isRegularFile(pathEnv)) {
            return Map.of();
        }
        return parsearEnv(Files.readString(pathEnv, StandardCharsets.UTF_8));
    }

    public static Map<String, String> parsearEnv(String contenido) {
        Map<String, String> mapa = new LinkedHashMap<>();
        if (contenido == null || contenido.isBlank()) {
            return mapa;
        }
        for (String raw : contenido.split("\\R")) {
            String linea = raw.trim();
            if (linea.isEmpty() || linea.startsWith("#")) {
                continue;
            }
            int eq = linea.indexOf('=');
            if (eq <= 0) {
                continue;
            }
            String k = linea.substring(0, eq).trim();
            String v = linea.substring(eq + 1).trim();
            if (v.length() >= 2 && ((v.startsWith("\"") && v.endsWith("\""))
                    || (v.startsWith("'") && v.endsWith("'")))) {
                v = v.substring(1, v.length() - 1);
            }
            mapa.put(k, v);
        }
        return mapa;
    }

    private static String hexAleatorio(int bytes) {
        byte[] buf = new byte[bytes];
        RNG.nextBytes(buf);
        return HexFormat.of().formatHex(buf);
    }

    private static String limpiar(String valor) {
        return valor == null ? "" : valor.replace("\r", "").replace("\n", "").trim();
    }
}
