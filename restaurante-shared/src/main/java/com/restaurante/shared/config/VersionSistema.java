package com.restaurante.shared.config;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

/**
 * Fuente única de verdad para la versión de la aplicación, metadatos de compilación
 * y versión oficial del esquema de base de datos compartida por monolito, backend y cliente.
 */
public final class VersionSistema {

    /** Versión oficial del esquema de base de datos requerida por esta compilación. */
    public static final int VERSION_ESQUEMA_BD = 27;

    private static final String RECURSO_VERSION = "/version-sistema.properties";
    private static final String APP_VERSION;
    private static final String BUILD_DATE;
    private static final String GIT_COMMIT;

    static {
        Properties props = new Properties();
        try (InputStream is = VersionSistema.class.getResourceAsStream(RECURSO_VERSION)) {
            if (is != null) {
                props.load(is);
            }
        } catch (IOException ignored) {
            // Fallback determinista cuando se ejecuta sin recursos filtrados.
        }
        String pkgVer = VersionSistema.class.getPackage() != null
                ? VersionSistema.class.getPackage().getImplementationVersion()
                : null;
        APP_VERSION = valorNoVacio(props.getProperty("app.version"), valorNoVacio(pkgVer, "2.1.0"));
        BUILD_DATE = valorNoVacio(props.getProperty("build.date"), "sin-fecha");
        GIT_COMMIT = valorNoVacio(props.getProperty("git.commit"), "local");
    }

    private VersionSistema() {
    }

    public enum EstadoCompatibilidad {
        COMPATIBLE,
        CLIENTE_DESACTUALIZADO,
        SERVIDOR_DESACTUALIZADO,
        DESCONOCIDO
    }

    public static String versionAplicacion() {
        return APP_VERSION;
    }

    public static String fechaCompilacion() {
        return BUILD_DATE;
    }

    public static String commitCorto() {
        return GIT_COMMIT;
    }

    public static String etiquetaCompleta() {
        return "v" + APP_VERSION + " (" + BUILD_DATE + " · " + GIT_COMMIT + ") · BD V" + VERSION_ESQUEMA_BD;
    }

    public static String etiquetaCorta() {
        return "v" + APP_VERSION + " (" + GIT_COMMIT + ")";
    }

    public static String bloqueCliVersion() {
        return "APP_VERSION=" + APP_VERSION + System.lineSeparator()
                + "BUILD_DATE=" + BUILD_DATE + System.lineSeparator()
                + "GIT_COMMIT=" + GIT_COMMIT + System.lineSeparator()
                + "DB_SCHEMA=" + VERSION_ESQUEMA_BD;
    }

    public static EstadoCompatibilidad compatibilidadEsquema(int versionCliente, Integer versionServidor) {
        if (versionCliente <= 0 || versionServidor == null || versionServidor <= 0) {
            return EstadoCompatibilidad.DESCONOCIDO;
        }
        if (versionCliente == versionServidor) {
            return EstadoCompatibilidad.COMPATIBLE;
        }
        return versionCliente < versionServidor
                ? EstadoCompatibilidad.CLIENTE_DESACTUALIZADO
                : EstadoCompatibilidad.SERVIDOR_DESACTUALIZADO;
    }

    private static String valorNoVacio(String valor, String porDefecto) {
        if (valor == null) {
            return porDefecto;
        }
        String limpio = valor.trim();
        if (limpio.isEmpty() || limpio.startsWith("${")) {
            return porDefecto;
        }
        return limpio;
    }
}
