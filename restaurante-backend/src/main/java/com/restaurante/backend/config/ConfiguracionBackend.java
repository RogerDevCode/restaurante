package com.restaurante.backend.config;

import com.restaurante.backend.auth.ServicioTokensSesion;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Configuración inmutable del servidor backend y su conexión a base de datos. */
public record ConfiguracionBackend(
        String hostHttp,
        int puertoHttp,
        String authTokenSecret,
        String dbHost,
        int dbPort,
        String dbName,
        String dbUser,
        String dbPassword,
        boolean dbSsl,
        ZoneId zonaHoraria
) {
    private static final String HOST_HTTP_DEFAULT = "127.0.0.1";
    private static final int PUERTO_HTTP_DEFAULT = 8080;
    private static final int PUERTO_DB_DEFAULT = 3306;
    private static final Pattern PATRON_DB_JDBC = Pattern.compile("^[A-Za-z0-9._-]+$");
    private static final Pattern PATRON_IPV6_CARACTERES = Pattern.compile("^\\[?[0-9A-Fa-f:]+\\]?$");
    private static final Pattern PATRON_DB_URL = Pattern.compile(
            "(?i)^jdbc:mysql://(\\[[^\\]]+\\]|[^:/?#\\s]+)(?::(\\d+))?/([^?\\s]+)(?:\\?[^\\s]*)?$");

    public ConfiguracionBackend(
            String hostHttp,
            int puertoHttp,
            String authTokenSecret,
            String dbHost,
            int dbPort,
            String dbName,
            String dbUser,
            String dbPassword,
            boolean dbSsl
    ) {
        this(hostHttp, puertoHttp, authTokenSecret, dbHost, dbPort, dbName, dbUser, dbPassword, dbSsl, ZoneId.systemDefault());
    }

    public ConfiguracionBackend {
        zonaHoraria = zonaHoraria != null ? zonaHoraria : ZoneId.systemDefault();
        if (hostHttp == null || hostHttp.isBlank()) {
            throw new IllegalArgumentException("hostHttp es obligatorio");
        }
        validarRangoPuerto(puertoHttp, "API_PORT");
        ServicioTokensSesion.validarSecretoOpcional(authTokenSecret);
        if (dbHost == null || dbHost.isBlank()) {
            throw new IllegalArgumentException("dbHost es obligatorio");
        }
        validarHostJdbc(dbHost);
        validarRangoPuerto(dbPort, "DB_PORT");
        if (dbName != null && !dbName.isBlank()) {
            validarPatron(dbName, PATRON_DB_JDBC, "DB_NAME");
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
        var props = new LinkedHashMap<String, String>();
        System.getProperties().forEach((k, v) -> {
            if (k != null && v != null) {
                props.put(String.valueOf(k), String.valueOf(v));
            }
        });
        return desdeArchivoEnvYEntorno(Path.of(".env"), System.getenv(), props);
    }

    static ConfiguracionBackend desdeArchivoEnvYEntorno(
            Path archivoEnv,
            Map<String, String> env,
            Map<String, String> props
    ) {
        var capas = new java.util.ArrayList<Map<String, String>>(3);
        if (props != null && !props.isEmpty()) {
            capas.add(props);
        }
        if (env != null && !env.isEmpty()) {
            capas.add(env);
        }
        if (archivoEnv != null && Files.isRegularFile(archivoEnv)) {
            capas.add(leerArchivoEnv(archivoEnv));
        }
        return desdeCapas(capas);
    }

    public static ConfiguracionBackend desdeMapa(Map<String, String> fuente) {
        return desdeCapas(fuente != null && !fuente.isEmpty() ? List.of(fuente) : List.of());
    }

    private static ConfiguracionBackend desdeCapas(List<Map<String, String>> capas) {
        String hostHttp = valorO(obtenerTrim(capas, "API_HOST"), HOST_HTTP_DEFAULT);
        int puertoHttp = parsearPuerto(
                obtenerTrim(capas, "API_PORT", "restaurante.api.puerto"), PUERTO_HTTP_DEFAULT, "API_PORT");
        String authTokenSecret = obtenerCrudo(capas, "AUTH_TOKEN_SECRET", "restaurante.auth.secret");

        UrlJdbcParsed[] urlsPorCapa = new UrlJdbcParsed[capas.size()];
        for (int i = 0; i < capas.size(); i++) {
            String rawUrl = obtenerTrimEnMapa(capas.get(i), "DB_URL");
            if (rawUrl != null) {
                Matcher matcher = PATRON_DB_URL.matcher(rawUrl);
                if (!matcher.matches()) {
                    throw new IllegalArgumentException("DB_URL contiene un formato JDBC inválido");
                }
                validarHostJdbc(matcher.group(1));
                validarPatron(matcher.group(3), PATRON_DB_JDBC, "DB_URL");
                urlsPorCapa[i] = new UrlJdbcParsed(
                        matcher.group(1),
                        matcher.group(2) != null ? parsearPuerto(matcher.group(2), PUERTO_DB_DEFAULT, "DB_PORT") : null,
                        matcher.group(3)
                );
            }
        }

        String dbHost = valorO(resolverHostPorCapas(capas, urlsPorCapa), "127.0.0.1");
        Integer puertoResuelto = resolverPuertoPorCapas(capas, urlsPorCapa);
        int dbPort = puertoResuelto != null ? puertoResuelto : PUERTO_DB_DEFAULT;
        String dbName = resolverNombreBdPorCapas(capas, urlsPorCapa);
        String dbUser = obtenerTrim(capas, "DB_USER", "MYSQL_USER", "restaurante.db.user");
        // No recortar espacios en contraseñas: los espacios pueden formar parte de la clave.
        String dbPassword = obtenerCrudo(capas, "DB_PASSWORD", "MYSQL_PASSWORD", "DB_PASS", "restaurante.db.password");
        boolean dbSsl = Boolean.parseBoolean(valorO(obtenerTrim(capas, "DB_SSL", "MYSQL_SSL", "restaurante.db.ssl"), "false"));
        ZoneId zonaHoraria = parsearZonaHoraria(obtenerTrim(capas, "RESTAURANTE_ZONA_HORARIA", "restaurante.zonaHoraria"));

        return new ConfiguracionBackend(
                hostHttp, puertoHttp, authTokenSecret, dbHost, dbPort, dbName, dbUser, dbPassword, dbSsl, zonaHoraria);
    }

    private static String resolverHostPorCapas(List<Map<String, String>> capas, UrlJdbcParsed[] urls) {
        for (int i = 0; i < capas.size(); i++) {
            String explicito = obtenerTrimEnMapa(capas.get(i), "DB_HOST", "MYSQL_HOST", "restaurante.db.host");
            if (explicito != null) {
                return explicito;
            }
            if (urls[i] != null) {
                return urls[i].host();
            }
        }
        return null;
    }

    private static Integer resolverPuertoPorCapas(List<Map<String, String>> capas, UrlJdbcParsed[] urls) {
        for (int i = 0; i < capas.size(); i++) {
            String explicito = obtenerTrimEnMapa(capas.get(i), "DB_PORT", "MYSQL_PORT", "restaurante.db.port");
            if (explicito != null) {
                return parsearPuerto(explicito, PUERTO_DB_DEFAULT, "DB_PORT");
            }
            if (urls[i] != null) {
                return urls[i].port() != null ? urls[i].port() : PUERTO_DB_DEFAULT;
            }
        }
        return null;
    }

    private static String resolverNombreBdPorCapas(List<Map<String, String>> capas, UrlJdbcParsed[] urls) {
        for (int i = 0; i < capas.size(); i++) {
            String explicito = obtenerTrimEnMapa(capas.get(i), "DB_NAME", "MYSQL_DATABASE", "restaurante.db.name");
            if (explicito != null) {
                return explicito;
            }
            if (urls[i] != null) {
                return urls[i].dbName();
            }
        }
        return null;
    }

    private static String obtenerTrimEnMapa(Map<String, String> fuente, String... claves) {
        for (String clave : claves) {
            String valor = fuente.get(clave);
            if (valor != null && !valor.isBlank()) {
                return valor.trim();
            }
        }
        return null;
    }

    private record UrlJdbcParsed(String host, Integer port, String dbName) { }

    private static Map<String, String> leerArchivoEnv(Path archivoEnv) {
        var valores = new LinkedHashMap<String, String>();
        try {
            List<String> lineas = Files.readAllLines(archivoEnv, StandardCharsets.UTF_8);
            for (String linea : lineas) {
                String recortada = linea.trim();
                if (recortada.isEmpty() || recortada.startsWith("#")) {
                    continue;
                }
                int eq = recortada.indexOf('=');
                if (eq <= 0) {
                    continue;
                }
                String clave = recortada.substring(0, eq).trim();
                String valor = recortada.substring(eq + 1).trim();
                if (valor.length() >= 2 && ((valor.startsWith("\"") && valor.endsWith("\""))
                        || (valor.startsWith("'") && valor.endsWith("'")))) {
                    valor = valor.substring(1, valor.length() - 1);
                }
                valores.put(clave, valor);
            }
        } catch (IOException ignored) {
        }
        return valores;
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

    private static String obtenerTrim(List<Map<String, String>> capas, String... claves) {
        for (Map<String, String> fuente : capas) {
            for (String clave : claves) {
                String valor = fuente.get(clave);
                if (valor != null && !valor.isBlank()) {
                    return valor.trim();
                }
            }
        }
        return null;
    }

    private static String obtenerCrudo(List<Map<String, String>> capas, String... claves) {
        for (Map<String, String> fuente : capas) {
            for (String clave : claves) {
                if (fuente.containsKey(clave) && fuente.get(clave) != null) {
                    return fuente.get(clave);
                }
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

    private static void validarHostJdbc(String valor) {
        if (PATRON_DB_JDBC.matcher(valor).matches()) {
            return;
        }
        if (PATRON_IPV6_CARACTERES.matcher(valor).matches()) {
            String sinCorchetes = valor.startsWith("[") && valor.endsWith("]")
                    ? valor.substring(1, valor.length() - 1) : valor;
            if (sinCorchetes.indexOf(':') != sinCorchetes.lastIndexOf(':')) {
                try {
                    if (java.net.InetAddress.getByName(sinCorchetes) instanceof java.net.Inet6Address) {
                        return;
                    }
                } catch (java.net.UnknownHostException ignored) {
                }
            }
        }
        throw new IllegalArgumentException("DB_HOST contiene caracteres no permitidos para JDBC");
    }

    private static ZoneId parsearZonaHoraria(String raw) {
        if (raw == null || raw.isBlank()) {
            return ZoneId.systemDefault();
        }
        try {
            return ZoneId.of(raw.trim());
        } catch (RuntimeException ex) {
            throw new IllegalArgumentException("RESTAURANTE_ZONA_HORARIA inválida: " + raw, ex);
        }
    }

    private static void validarPatron(String valor, Pattern patron, String nombreCampo) {
        if (!patron.matcher(valor).matches()) {
            throw new IllegalArgumentException(nombreCampo + " contiene caracteres no permitidos para JDBC");
        }
    }
}
