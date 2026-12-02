package com.restaurante.backend.config;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

/** Configuración inmutable del servidor backend y su conexión a base de datos. */
public record ConfiguracionBackend(
        String hostHttp,
        int puertoHttp,
        List<String> origenesCors,
        String dbHost,
        int dbPort,
        String dbName,
        String dbUser,
        String dbPassword,
        boolean dbSsl
) {
    private static final String HOST_HTTP_DEFAULT = "127.0.0.1";
    private static final int PUERTO_HTTP_DEFAULT = 8080;
    private static final int PUERTO_DB_DEFAULT = 3306;

    public ConfiguracionBackend {
        if (hostHttp == null || hostHttp.isBlank()) {
            throw new IllegalArgumentException("hostHttp es obligatorio");
        }
        validarRangoPuerto(puertoHttp, "API_PORT");
        origenesCors = origenesCors == null ? List.of() : List.copyOf(origenesCors);
        if (dbHost == null || dbHost.isBlank()) {
            throw new IllegalArgumentException("dbHost es obligatorio");
        }
        validarSinCaracteresJdbc(dbHost, "DB_HOST");
        validarRangoPuerto(dbPort, "DB_PORT");
        if (dbName != null && !dbName.isBlank()) {
            validarSinCaracteresJdbc(dbName, "DB_NAME");
        }

        boolean hayNombre = noVacio(dbName);
        boolean hayUsuario = noVacio(dbUser);
        boolean hayPassword = dbPassword != null;
        if ((hayNombre || hayUsuario || hayPassword) && !(hayNombre && hayUsuario && hayPassword)) {
            throw new IllegalArgumentException(
                    "Configuracion de BD incompleta: define DB_NAME, DB_USER y DB_PASSWORD juntos");
        }
    }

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
        String hostHttp = valorO(obtenerTrim(fuente, "API_HOST"), HOST_HTTP_DEFAULT);
        int puertoHttp = parsearPuerto(obtenerTrim(fuente, "API_PORT", "restaurante.api.puerto"), PUERTO_HTTP_DEFAULT, "API_PORT");
        List<String> cors = parsearLista(obtenerTrim(fuente, "CORS_ORIGINS"));

        String dbHost = valorO(obtenerTrim(fuente, "DB_HOST", "MYSQL_HOST"), "127.0.0.1");
        int dbPort = parsearPuerto(obtenerTrim(fuente, "DB_PORT", "MYSQL_PORT"), PUERTO_DB_DEFAULT, "DB_PORT");
        String dbName = obtenerTrim(fuente, "DB_NAME", "MYSQL_DATABASE");
        String dbUser = obtenerTrim(fuente, "DB_USER", "MYSQL_USER");
        // No recortar espacios en contraseñas: los espacios pueden formar parte de la clave.
        String dbPassword = obtenerCrudo(fuente, "DB_PASSWORD", "MYSQL_PASSWORD");
        boolean dbSsl = Boolean.parseBoolean(valorO(obtenerTrim(fuente, "DB_SSL", "MYSQL_SSL"), "false"));

        return new ConfiguracionBackend(hostHttp, puertoHttp, cors, dbHost, dbPort, dbName, dbUser, dbPassword, dbSsl);
    }

    public boolean tieneConfiguracionBaseDatos() {
        return noVacio(dbName) && noVacio(dbUser) && dbPassword != null;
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

    public static String versionAplicacion() {
        String version = ConfiguracionBackend.class.getPackage().getImplementationVersion();
        return (version != null && !version.isBlank()) ? version : "dev";
    }

    private static String obtenerTrim(Map<String, String> fuente, String... claves) {
        for (String clave : claves) {
            String valor = fuente.get(clave);
            if (valor != null && !valor.isBlank()) {
                return valor.trim();
            }
        }
        return null;
    }

    private static String obtenerCrudo(Map<String, String> fuente, String... claves) {
        for (String clave : claves) {
            if (fuente.containsKey(clave) && fuente.get(clave) != null) {
                return fuente.get(clave);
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
            validarRangoPuerto(puerto, nombreCampo);
            return puerto;
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException(nombreCampo + " inválido: " + raw, ex);
        }
    }

    private static void validarRangoPuerto(int puerto, String nombreCampo) {
        if (puerto < 1 || puerto > 65535) {
            throw new IllegalArgumentException(nombreCampo + " fuera de rango [1-65535]: " + puerto);
        }
    }

    private static void validarSinCaracteresJdbc(String valor, String nombreCampo) {
        for (int i = 0; i < valor.length(); i++) {
            char c = valor.charAt(i);
            if (c == '?' || c == '&' || c == '/' || Character.isWhitespace(c)) {
                throw new IllegalArgumentException(nombreCampo + " contiene caracteres no permitidos para JDBC");
            }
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
