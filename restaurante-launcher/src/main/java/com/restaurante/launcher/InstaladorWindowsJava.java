package com.restaurante.launcher;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Aprovisionador Java de archivo .env seguro + ACL NTFS + migración inicial (--instalar).
 * Reemplaza la lógica de generación de secretos y ACL de instalador_inteligente_1clic.ps1 / configurar_mysql.ps1.
 */
public final class InstaladorWindowsJava {

    private static final String ALFABETO_CLAVE = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private InstaladorWindowsJava() {
    }

    public static Path inicializarOProtegerEnv(Path appDir, String host, String puerto, String dbName, String dbUser)
            throws IOException {
        Objects.requireNonNull(appDir, "appDir es obligatorio");
        Path envFile = appDir.resolve(".env");
        boolean recienCreado = !Files.exists(envFile);
        if (recienCreado) {
            Files.createFile(envFile);
        }
        ProtectorAclNtfs.proteger(envFile);

        if (recienCreado || LanzadorProcesos.envRequiereConfiguracion(appDir)) {
            String claveApp = generarClaveAlfanumerica(24);
            String hmacKey = generarHex(32);
            String authSecret = generarHex(32);

            Path envExample = appDir.resolve(".env.example");
            List<String> lineas = !recienCreado && Files.isRegularFile(envFile)
                    ? Files.readAllLines(envFile, StandardCharsets.UTF_8)
                    : (Files.isRegularFile(envExample)
                    ? Files.readAllLines(envExample, StandardCharsets.UTF_8)
                    : plantillaBase(host, puerto, dbName, dbUser));
            Map<String, String> actuales = recienCreado ? Map.of() : LanzadorProcesos.cargarVariablesEnv(appDir);

            List<String> salida = new ArrayList<>();
            boolean tieneAuthSecret = false;
            boolean tieneHmac = false;
            for (String linea : lineas) {
                if (linea.startsWith("DB_HOST=") || linea.startsWith("MYSQL_HOST=")) {
                    salida.add(linea.substring(0, linea.indexOf('=') + 1)
                            + preservarOVerValor(actuales, linea, valorO(host, "127.0.0.1")));
                } else if (linea.startsWith("DB_PORT=") || linea.startsWith("MYSQL_PORT=")) {
                    salida.add(linea.substring(0, linea.indexOf('=') + 1)
                            + preservarOVerValor(actuales, linea, valorO(puerto, "3306")));
                } else if (linea.startsWith("DB_NAME=") || linea.startsWith("MYSQL_DATABASE=")) {
                    salida.add(linea.substring(0, linea.indexOf('=') + 1)
                            + preservarOVerValor(actuales, linea, valorO(dbName, "restaurante")));
                } else if (linea.startsWith("DB_USER=") || linea.startsWith("MYSQL_USER=")) {
                    salida.add(linea.substring(0, linea.indexOf('=') + 1)
                            + preservarOVerValor(actuales, linea, valorO(dbUser, "restaurante_app")));
                } else if (linea.startsWith("DB_PASSWORD=") || linea.startsWith("MYSQL_PASSWORD=")) {
                    salida.add(linea.substring(0, linea.indexOf('=') + 1)
                            + preservarSecretoExistente(linea, claveApp));
                } else if (linea.startsWith("BACKUP_HMAC_KEY=")) {
                    tieneHmac = true;
                    salida.add("BACKUP_HMAC_KEY=" + preservarSecretoExistente(linea, hmacKey));
                } else if (linea.startsWith("AUTH_TOKEN_SECRET=")) {
                    tieneAuthSecret = true;
                    salida.add("AUTH_TOKEN_SECRET=" + preservarSecretoExistente(linea, authSecret));
                } else if (linea.startsWith("DB_URL=")) {
                    String actualUrl = linea.substring(linea.indexOf('=') + 1).trim();
                    if (!actualUrl.isEmpty() && !actualUrl.contains("CAMBIAR_")) {
                        salida.add(linea);
                    } else {
                        String h = valorO(host, "127.0.0.1");
                        String p = valorO(puerto, "3306");
                        String d = valorO(dbName, "restaurante");
                        salida.add("DB_URL=jdbc:mysql://" + h + ":" + p + "/" + d
                                + "?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC");
                    }
                } else {
                    salida.add(linea);
                }
            }
            if (!tieneHmac) {
                salida.add("BACKUP_HMAC_KEY=" + hmacKey);
            }
            if (!tieneAuthSecret) {
                salida.add("AUTH_TOKEN_SECRET=" + authSecret);
            }
            Files.write(envFile, salida, StandardCharsets.UTF_8, StandardOpenOption.TRUNCATE_EXISTING);
            ProtectorAclNtfs.proteger(envFile);
        }

        return envFile;
    }

    private static String preservarOVerValor(Map<String, String> actuales, String linea, String nuevoValor) {
        String clave = linea.substring(0, linea.indexOf('=')).trim();
        String existente = actuales.get(clave);
        return (existente != null && !existente.isBlank()) ? existente : nuevoValor;
    }

    private static String preservarSecretoExistente(String linea, String secretoGenerado) {
        int eq = linea.indexOf('=');
        String actual = eq >= 0 ? linea.substring(eq + 1).trim() : "";
        if (!actual.isEmpty() && !actual.contains("CAMBIAR_POR_CLAVE_LOCAL_APP")) {
            return actual;
        }
        return secretoGenerado;
    }

    public static int instalarYMigrar(Path appDir) throws IOException, InterruptedException {
        inicializarOProtegerEnv(appDir, "127.0.0.1", "3306", "restaurante", "restaurante_app");
        return LanzadorProcesos.ejecutarCliRestaurante(appDir, "--migrate-db");
    }

    static String generarClaveAlfanumerica(int longitud) {
        StringBuilder sb = new StringBuilder(longitud);
        for (int i = 0; i < longitud; i++) {
            sb.append(ALFABETO_CLAVE.charAt(RANDOM.nextInt(ALFABETO_CLAVE.length())));
        }
        return sb.toString();
    }

    static String generarHex(int bytesLen) {
        byte[] bytes = new byte[bytesLen];
        RANDOM.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    private static List<String> plantillaBase(String host, String puerto, String dbName, String dbUser) {
        String h = valorO(host, "127.0.0.1");
        String p = valorO(puerto, "3306");
        String d = valorO(dbName, "restaurante");
        String u = valorO(dbUser, "restaurante_app");
        return List.of(
                "# Configuracion local generada por RestauranteLauncher",
                "DB_HOST=" + h,
                "DB_PORT=" + p,
                "DB_NAME=" + d,
                "DB_USER=" + u,
                "DB_PASSWORD=CAMBIAR_POR_CLAVE_LOCAL_APP",
                "DB_URL=jdbc:mysql://" + h + ":" + p + "/" + d + "?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC",
                "BACKUP_HMAC_KEY=",
                "AUTH_TOKEN_SECRET=",
                "API_HOST=0.0.0.0",
                "API_PORT=8080"
        );
    }

    private static String valorO(String v, String defecto) {
        return (v != null && !v.isBlank()) ? v.trim() : defecto;
    }
}
