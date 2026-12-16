package com.restaurante.launcher;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Objects;

/** Localiza el ejecutable Java 21 (priorizando runtime privado jre21, JAVA_HOME y PATH). */
public final class BuscadorJava21 {

    private BuscadorJava21() {
    }

    public static boolean esWindows() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        return os.contains("win");
    }

    /**
     * Resuelve el ejecutable de Java en el directorio de aplicación.
     *
     * @param appDir carpeta raíz donde reside Restaurante.jar / runtime
     * @param silencioso si es true y es Windows, prefiere {@code javaw.exe} para evitar consola negra
     */
    public static Path resolverEjecutableJava(Path appDir, boolean silencioso) {
        Objects.requireNonNull(appDir, "appDir es obligatorio");
        boolean win = esWindows();
        String nombreExe = win ? (silencioso ? "javaw.exe" : "java.exe") : "java";

        Path jrePrivado = appDir.resolve("runtime").resolve("jre21").resolve("bin").resolve(nombreExe);
        if (Files.isRegularFile(jrePrivado)) {
            return jrePrivado.toAbsolutePath().normalize();
        }
        if (win && silencioso) {
            Path jrePrivadoConsola = appDir.resolve("runtime").resolve("jre21").resolve("bin").resolve("java.exe");
            if (Files.isRegularFile(jrePrivadoConsola)) {
                return jrePrivadoConsola.toAbsolutePath().normalize();
            }
        }

        String javaHomeEnv = System.getenv("JAVA_HOME");
        if (javaHomeEnv != null && !javaHomeEnv.isBlank()) {
            Path enJavaHome = Path.of(javaHomeEnv.trim()).resolve("bin").resolve(nombreExe);
            if (Files.isRegularFile(enJavaHome)) {
                return enJavaHome.toAbsolutePath().normalize();
            }
        }

        String javaHomeProp = System.getProperty("java.home");
        if (javaHomeProp != null && !javaHomeProp.isBlank()) {
            Path enProp = Path.of(javaHomeProp.trim()).resolve("bin").resolve(nombreExe);
            if (Files.isRegularFile(enProp)) {
                return enProp.toAbsolutePath().normalize();
            }
        }

        return Path.of(nombreExe);
    }
}
