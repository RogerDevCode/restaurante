package com.restaurante.shared.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Lector unificado de archivos {@code .env} sin interpretacion de escapes tipo {@code java.util.Properties},
 * tolerante a BOM UTF-8 y seguro para rutas de Windows con barras invertidas.
 */
public final class LectorArchivoEnv {

    private LectorArchivoEnv() {
    }

    public static Map<String, String> leer(Path archivoEnv) {
        try {
            return leerEstricto(archivoEnv);
        } catch (IOException ex) {
            return Collections.emptyMap();
        }
    }

    public static Map<String, String> leerEstricto(Path archivoEnv) throws IOException {
        if (archivoEnv == null || !Files.isRegularFile(archivoEnv)) {
            return Collections.emptyMap();
        }
        List<String> lineas = Files.readAllLines(archivoEnv, StandardCharsets.UTF_8);
        return parsearLineas(lineas);
    }

    public static Map<String, String> parsearLineas(List<String> lineas) {
        Map<String, String> valores = new LinkedHashMap<>();
        if (lineas == null) {
            return valores;
        }
        for (String linea : lineas) {
            if (linea == null) {
                continue;
            }
            String sinBom = quitarBom(linea);
            String recortada = sinBom.trim();
            if (recortada.isEmpty() || recortada.startsWith("#")) {
                continue;
            }
            int eq = recortada.indexOf('=');
            if (eq <= 0) {
                continue;
            }
            String clave = quitarBom(recortada.substring(0, eq)).trim();
            if (clave.isEmpty()) {
                continue;
            }
            String valor = recortada.substring(eq + 1).trim();
            if (valor.length() >= 2 && ((valor.startsWith("\"") && valor.endsWith("\""))
                    || (valor.startsWith("'") && valor.endsWith("'")))) {
                valor = valor.substring(1, valor.length() - 1);
            }
            valores.put(clave, valor);
        }
        return valores;
    }

    public static Path ubicarArchivoEnvPredeterminado() {
        String configuredEnvFile = System.getProperty("restaurante.env");
        if (configuredEnvFile != null && !configuredEnvFile.isBlank()) {
            return Path.of(configuredEnvFile.trim());
        }
        Path local = Path.of(".env");
        if (Files.isRegularFile(local)) {
            return local;
        }
        Path padre = Path.of("..", ".env");
        if (Files.isRegularFile(padre)) {
            return padre;
        }
        return local;
    }

    public static Map<String, String> leerPredeterminado() {
        return leer(ubicarArchivoEnvPredeterminado());
    }

    public static String resolverValor(String clave, String respaldo) {
        if (clave == null || clave.isBlank()) {
            return respaldo;
        }
        String valor = System.getProperty(clave);
        if (valor == null || valor.isBlank()) {
            valor = System.getenv(clave);
        }
        if (valor == null || valor.isBlank()) {
            valor = leerPredeterminado().get(clave);
        }
        return (valor == null || valor.isBlank()) ? respaldo : valor.trim();
    }

    public static Path resolverDirectorioFacturasPorDefecto() {
        String override = resolverValor("PDF_FACTURAS_DIR", null);
        if (override != null && !override.isBlank()) {
            return Path.of(override);
        }
        return Path.of(System.getProperty("user.home", "."), "Restaurante", "facturas");
    }

    private static String quitarBom(String texto) {
        if (texto != null && !texto.isEmpty() && texto.charAt(0) == '\uFEFF') {
            return texto.substring(1);
        }
        return texto;
    }
}
