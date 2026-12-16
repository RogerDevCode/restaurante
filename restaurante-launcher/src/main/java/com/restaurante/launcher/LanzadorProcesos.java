package com.restaurante.launcher;

import com.restaurante.shared.config.LectorArchivoEnv;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Orquestador Java de procesos para Restaurante 2026 (monolito, backend, cliente remoto y CLI de BD).
 * Reemplaza a iniciar_restaurante.bat, iniciar_backend.bat, iniciar_cliente.bat, actualizar_bd.bat y .vbs.
 */
public final class LanzadorProcesos {

    private LanzadorProcesos() {
    }

    public static Map<String, String> cargarVariablesEnv(Path appDir) {
        Path envFile = appDir.resolve(".env");
        if (!Files.isRegularFile(envFile)) {
            return Map.of();
        }
        return LectorArchivoEnv.leer(envFile);
    }

    public static boolean envRequiereConfiguracion(Path appDir) {
        Path envFile = appDir.resolve(".env");
        if (!Files.isRegularFile(envFile)) {
            return true;
        }
        try {
            String contenido = Files.readString(envFile);
            return contenido.contains("CAMBIAR_POR_CLAVE_LOCAL_APP");
        } catch (IOException ex) {
            return true;
        }
    }

    public static Process iniciarMonolito(Path appDir, boolean silencioso) throws IOException {
        Path jar = localizarJar(appDir, "Restaurante.jar");
        Path javaExe = BuscadorJava21.resolverEjecutableJava(appDir, silencioso);
        String cp = construirClasspathMonolito(appDir, jar);

        List<String> cmd = List.of(
                javaExe.toString(),
                "-cp", cp,
                "restaurante.Restaurante"
        );
        return iniciarProceso(appDir, cmd, cargarVariablesEnv(appDir), !silencioso);
    }

    public static Process iniciarBackend(Path appDir) throws IOException {
        Path jar = localizarJar(appDir, "RestauranteBackend.jar");
        Path javaExe = BuscadorJava21.resolverEjecutableJava(appDir, false);
        List<String> cmd = List.of(javaExe.toString(), "-jar", jar.toString());
        return iniciarProceso(appDir, cmd, cargarVariablesEnv(appDir), true);
    }

    public static Process iniciarClienteRemoto(Path appDir, boolean autoIniciarBackendLocal, boolean silencioso)
            throws IOException, InterruptedException {
        Map<String, String> env = cargarVariablesEnv(appDir);
        String apiPort = valorOEnv(env, "API_PORT", "8080");
        String apiUrl = valorOEnv(env, "RESTAURANTE_API_URL", "http://127.0.0.1:" + apiPort);

        URI uri = URI.create(apiUrl);
        if (autoIniciarBackendLocal && esHostLocal(uri.getHost()) && !backendSaludable(uri, Duration.ofMillis(400))) {
            Path jarBackend = appDir.resolve("RestauranteBackend.jar");
            if (Files.isRegularFile(jarBackend)) {
                iniciarBackendSilencioso(appDir, jarBackend, env);
                if (!esperarSaludBackend(uri, Duration.ofSeconds(20))) {
                    throw new IOException("El servidor Backend local no respondió en " + apiUrl + "/api/v1/health");
                }
            }
        }

        Path jarCliente = Files.isRegularFile(appDir.resolve("RestauranteCliente.jar"))
                ? appDir.resolve("RestauranteCliente.jar")
                : localizarJar(appDir, "Restaurante.jar");
        Path javaExe = BuscadorJava21.resolverEjecutableJava(appDir, silencioso);

        Map<String, String> envCliente = new java.util.LinkedHashMap<>(env);
        envCliente.put("RESTAURANTE_API_URL", apiUrl);
        List<String> cmd = List.of(javaExe.toString(), "-jar", jarCliente.toString());
        return iniciarProceso(appDir, cmd, envCliente, !silencioso);
    }

    public static int ejecutarCliRestaurante(Path appDir, String... args) throws IOException, InterruptedException {
        Path jar = localizarJar(appDir, "Restaurante.jar");
        Path javaExe = BuscadorJava21.resolverEjecutableJava(appDir, false);
        String cp = construirClasspathMonolito(appDir, jar);

        List<String> cmd = new ArrayList<>();
        cmd.add(javaExe.toString());
        cmd.add("-cp");
        cmd.add(cp);
        cmd.add("restaurante.Restaurante");
        for (String arg : args) {
            if (arg != null && !arg.isBlank()) {
                cmd.add(arg);
            }
        }
        Process proc = iniciarProceso(appDir, cmd, cargarVariablesEnv(appDir), true);
        return proc.waitFor();
    }

    public static boolean esperarSaludBackend(URI baseUri, Duration timeout) throws InterruptedException {
        long fin = System.nanoTime() + timeout.toNanos();
        while (System.nanoTime() < fin) {
            if (backendSaludable(baseUri, Duration.ofMillis(500))) {
                return true;
            }
            Thread.sleep(500L);
        }
        return false;
    }

    public static boolean backendSaludable(URI baseUri, Duration timeout) {
        Objects.requireNonNull(baseUri, "baseUri es obligatorio");
        try {
            String base = baseUri.toString().replaceAll("/+$", "");
            HttpClient client = HttpClient.newBuilder().connectTimeout(timeout).build();
            HttpRequest req = HttpRequest.newBuilder(URI.create(base + "/api/v1/health"))
                    .timeout(timeout)
                    .GET()
                    .build();
            HttpResponse<Void> resp = client.send(req, HttpResponse.BodyHandlers.discarding());
            return resp.statusCode() == 200;
        } catch (Exception ex) {
            return false;
        }
    }

    static boolean esHostLocal(String host) {
        if (host == null) {
            return false;
        }
        String h = host.trim().toLowerCase();
        return "127.0.0.1".equals(h) || "localhost".equals(h) || "::1".equals(h);
    }

    private static void iniciarBackendSilencioso(Path appDir, Path jarBackend, Map<String, String> env) throws IOException {
        Path javaExe = BuscadorJava21.resolverEjecutableJava(appDir, true);
        Path logsDir = appDir.resolve("logs");
        Files.createDirectories(logsDir);
        Path logFile = logsDir.resolve("backend-launcher.log");
        ProcessBuilder pb = new ProcessBuilder(javaExe.toString(), "-jar", jarBackend.toString())
                .directory(appDir.toFile())
                .redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.appendTo(logFile.toFile()));
        pb.environment().putAll(env);
        pb.start();
    }

    private static Process iniciarProceso(Path appDir, List<String> cmd, Map<String, String> env, boolean heredarIo)
            throws IOException {
        ProcessBuilder pb = new ProcessBuilder(cmd).directory(appDir.toFile());
        pb.environment().putAll(env);
        if (heredarIo) {
            pb.inheritIO();
        }
        return pb.start();
    }

    private static Path localizarJar(Path appDir, String nombreJar) throws IOException {
        Path directo = appDir.resolve(nombreJar);
        if (Files.isRegularFile(directo)) {
            return directo.toAbsolutePath().normalize();
        }
        Path enDist = appDir.resolve("dist").resolve(nombreJar);
        if (Files.isRegularFile(enDist)) {
            return enDist.toAbsolutePath().normalize();
        }
        Path enEjecutable = appDir.resolve("Restaurante_Ejecutable").resolve(nombreJar);
        if (Files.isRegularFile(enEjecutable)) {
            return enEjecutable.toAbsolutePath().normalize();
        }
        throw new IOException("No se encontró " + nombreJar + " en " + appDir);
    }

    private static String construirClasspathMonolito(Path appDir, Path jar) {
        String sep = java.io.File.pathSeparator;
        Path libDir = jar.getParent().resolve("lib");
        if (Files.isDirectory(libDir)) {
            return jar + sep + libDir.resolve("*");
        }
        Path libRaiz = appDir.resolve("lib");
        if (Files.isDirectory(libRaiz)) {
            return jar + sep + libRaiz.resolve("*");
        }
        return jar.toString();
    }

    private static String valorOEnv(Map<String, String> env, String clave, String defecto) {
        String deSistema = System.getenv(clave);
        if (deSistema != null && !deSistema.isBlank()) {
            return deSistema.trim();
        }
        String deArchivo = env.get(clave);
        if (deArchivo != null && !deArchivo.isBlank()) {
            return deArchivo.trim();
        }
        return defecto;
    }
}
