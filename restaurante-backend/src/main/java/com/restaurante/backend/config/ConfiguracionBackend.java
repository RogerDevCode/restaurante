package com.restaurante.backend.config;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

/** Configuración inmutable del servidor backend y su conexión a base de datos. */
public record ConfiguracionBackend(
        int puertoHttp,
        String nombreServicio,
        String versionServicio,
        List<String> origenesCors,
        String dbHost,
        int dbPort,
        String dbName,
        String dbUser,
        String dbPassword,
        boolean dbSsl
) {
    private static final int PUERTO_HTTP_DEFAULT = 8080;
    private static final int PUERTO_DB_DEFAULT = 3306;
    private static final String NOMBRE_SERVICIO_DEFAULT = "restaurante-backend";
    private static final String VERSION_DEFAULT = "2.0.0-SNAPSHOT";

    public static ConfiguracionBackend desdeEntornoYPropiedades() {
        var mapa = new java.util.LinkedHashMap<String, String>(System.getenv());
        System.getProperties().forEach((k, v) -> {
            if (k != null && v != null) {
                mapa.put(String.valueOf(k), String.valueOf(v));
            }
        });
        return desdeMapa(mapa);
    }

    public static ConfiguracionBackend desdeMapa(Map<String, String> fuente) {
        if (fuente == null) {
            fuente = Map.of();
        }
        int puertoHttp = parsearPuerto(obtener(fuente, "API_PORT", "restaurante.api.puerto"), PUERTO_HTTP_DEFAULT, "API_PORT");
        String nombreServicio = valorO(obtener(fuente, "APP_SERVICE_NAME"), NOMBRE_SERVICIO_DEFAULT);
        String versionServicio = valorO(obtener(fuente, "APP_VERSION"), VERSION_DEFAULT);
        List<String> cors = parsearLista(obtener(fuente, "CORS_ORIGINS"));

        String dbHost = valorO(obtener(fuente, "DB_HOST", "MYSQL_HOST"), "127.0.0.1");
        int dbPort = parsearPuerto(obtener(fuente, "DB_PORT", "MYSQL_PORT"), PUERTO_DB_DEFAULT, "DB_PORT");
        String dbName = obtener(fuente, "DB_NAME", "MYSQL_DATABASE");
        String dbUser = obtener(fuente, "DB_USER", "MYSQL_USER");
        String dbPassword = obtener(fuente, "DB_PASSWORD", "MYSQL_PASSWORD");
        boolean dbSsl = Boolean.parseBoolean(valorO(obtener(fuente, "DB_SSL", "MYSQL_SSL"), "false"));

        return new ConfiguracionBackend(
                puertoHttp,
                nombreServicio,
                versionServicio,
                cors,
                dbHost,
                dbPort,
                dbName,
                dbUser,
                dbPassword,
                dbSsl
        );
    }

    public boolean tieneConfiguracionBaseDatos() {
        return noVacio(dbName) && noVacio(dbUser) && dbPassword != null && !dbPassword.isEmpty();
    }

    public String jdbcUrl() {
        if (!tieneConfiguracionBaseDatos()) {
            throw new IllegalStateException("La configuración de base de datos está incompleta");
        }
        return "jdbc:mysql://" + dbHost + ":" + dbPort + "/" + dbName
                + "?useSSL=" + dbSsl
                + "&allowPublicKeyRetrieval=" + (!dbSsl)
                + "&serverTimezone=UTC&characterEncoding=UTF-8";
    }

    private static String obtener(Map<String, String> fuente, String... claves) {
        for (String clave : claves) {
            String valor = fuente.get(clave);
            if (valor != null && !valor.isBlank()) {
                return valor.trim();
            }
        }
        return null;
    }

    private static String valorO(String valor, String porDefecto) {
        return noVacio(valor) ? valor : porDefecto;
    }

    private static boolean noVacio(String s) {
        return s != null && !s.isBlank();
    }

    private static int parsearPuerto(String raw, int porDefecto, String nombreCampo) {
        if (raw == null || raw.isBlank()) {
            return porDefecto;
        }
        try {
            int puerto = Integer.parseInt(raw.trim());
            if (puerto < 1 || puerto > 65535) {
                throw new IllegalArgumentException(nombreCampo + " fuera de rango [1-65535]: " + puerto);
            }
            return puerto;
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException(nombreCampo + " inválido: " + raw, ex);
        }
    }

    private static List<String> parsearLista(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        return Arrays.stream(raw.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }
}
