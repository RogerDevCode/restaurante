package com.restaurante.instalador;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Extracción segura de payload.zip (protección Zip-Slip) y verificación SHA-256.
 * En actualizaciones preserva siempre .env, licencia.lic, respaldos/, facturas/, pdf/ y logs/.
 */
public final class ExtractorPayload {

    private static final Set<String> PROTEGIDOS_EN_ACTUALIZACION = Set.of(
            ".env",
            "licencia.lic",
            "respaldos",
            "facturas",
            "pdf",
            "logs",
            "tickets"
    );

    private ExtractorPayload() {
    }

    public static void extraer(Path zipPath, Path destino, boolean preservarDatosCliente) throws IOException {
        Path destNorm = destino.toAbsolutePath().normalize();
        Files.createDirectories(destNorm);

        try (InputStream fis = Files.newInputStream(zipPath);
             ZipInputStream zis = new ZipInputStream(fis)) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                String nombre = entry.getName().replace('\\', '/');
                if (nombre.startsWith("/")) {
                    throw new SecurityException("Entrada ZIP con ruta absoluta no permitida: " + nombre);
                }
                Path salida = destNorm.resolve(nombre).normalize();
                if (!salida.startsWith(destNorm)) {
                    throw new SecurityException("Entrada ZIP fuera de la ruta destino (Zip-Slip): " + nombre);
                }
                if (preservarDatosCliente && esProtegido(nombre) && Files.exists(salida)) {
                    zis.closeEntry();
                    continue;
                }
                if (entry.isDirectory()) {
                    Files.createDirectories(salida);
                } else {
                    if (salida.getParent() != null) {
                        Files.createDirectories(salida.getParent());
                    }
                    Files.copy(zis, salida, StandardCopyOption.REPLACE_EXISTING);
                }
                zis.closeEntry();
            }
        }
    }

    public static boolean verificarSha256(Path dirPaquete) {
        Path manifiesto = dirPaquete.resolve("ARTEFACTOS.sha256");
        if (!Files.isRegularFile(manifiesto)) {
            return false;
        }
        try {
            int verificados = 0;
            for (String raw : Files.readAllLines(manifiesto, StandardCharsets.UTF_8)) {
                String linea = raw.trim();
                if (linea.isEmpty() || linea.startsWith("#")) {
                    continue;
                }
                int sp = linea.indexOf(' ');
                if (sp <= 0) {
                    return false;
                }
                String esperado = linea.substring(0, sp).trim().toLowerCase();
                String rel = linea.substring(sp).trim();
                if (rel.startsWith("*")) {
                    rel = rel.substring(1);
                }
                Path archivo = dirPaquete.resolve(rel).normalize();
                if (!archivo.startsWith(dirPaquete.normalize()) || !Files.isRegularFile(archivo)) {
                    return false;
                }
                String real = sha256Hex(archivo);
                if (!real.equals(esperado)) {
                    return false;
                }
                verificados++;
            }
            return verificados > 0;
        } catch (Exception ex) {
            return false;
        }
    }

    public static String sha256Hex(Path archivo) throws Exception {
        try (InputStream is = Files.newInputStream(archivo)) {
            return sha256Hex(is);
        }
    }

    public static String sha256Hex(InputStream is) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        byte[] buf = new byte[8192];
        int n;
        while ((n = is.read(buf)) > 0) {
            md.update(buf, 0, n);
        }
        return HexFormat.of().formatHex(md.digest());
    }

    public static boolean verificarSha256Stream(InputStream is, String hashEsperado) {
        if (is == null || hashEsperado == null || hashEsperado.isBlank()) {
            return false;
        }
        try {
            String real = sha256Hex(is);
            return real.equalsIgnoreCase(hashEsperado.trim());
        } catch (Exception ex) {
            return false;
        }
    }

    private static boolean esProtegido(String nombreRelativo) {
        String limpio = nombreRelativo.toLowerCase();
        int slash = limpio.indexOf('/');
        String primero = slash >= 0 ? limpio.substring(0, slash) : limpio;
        return PROTEGIDOS_EN_ACTUALIZACION.contains(primero);
    }
}
