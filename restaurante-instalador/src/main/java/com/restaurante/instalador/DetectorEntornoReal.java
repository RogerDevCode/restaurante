package com.restaurante.instalador;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Inspector real del entorno Windows 10/11 (SO, Java >= 21, MySQL, carpeta fija y app activa).
 */
public final class DetectorEntornoReal {

    private DetectorEntornoReal() {
    }

    public static SnapshotEntorno detectar(Path dirPaquete, String versionPaquete, int esquemaPaquete) {
        String os = System.getProperty("os.name", "Desconocido");
        String arch = System.getProperty("os.arch", "");
        boolean es64 = arch.contains("64");
        int javaVer = Runtime.version().feature();
        String javaDet = "Java " + System.getProperty("java.version", String.valueOf(javaVer));

        Path carpetaFija = Path.of(EvaluadorEntorno.RUTA_FIJA_WINDOWS);
        boolean carpetaExiste = Files.isDirectory(carpetaFija);
        boolean carpetaVacia = true;
        if (carpetaExiste) {
            try (Stream<Path> s = Files.list(carpetaFija)) {
                carpetaVacia = s.findAny().isEmpty();
            } catch (Exception ignored) {
            }
        }

        Path pathEnv = carpetaFija.resolve(".env");
        boolean envExiste = Files.isRegularFile(pathEnv);
        int puertoMysql = 3306;
        String hostMysql = "127.0.0.1";
        String dbName = "restaurante";
        String dbUser = "";
        String dbPass = "";
        if (envExiste) {
            try {
                Map<String, String> env = GeneradorEnvInstalador.leerEnv(pathEnv);
                hostMysql = env.getOrDefault("DB_HOST", hostMysql);
                puertoMysql = Integer.parseInt(env.getOrDefault("DB_PORT", "3306"));
                dbName = env.getOrDefault("DB_NAME", dbName);
                dbUser = env.getOrDefault("DB_USER", "");
                dbPass = env.getOrDefault("DB_PASSWORD", "");
            } catch (Exception ignored) {
            }
        }

        boolean puertoMysqlResponde = puertoEscucha(hostMysql, puertoMysql, 1200);
        boolean servicioMysqlActivo = os.toLowerCase(Locale.ROOT).startsWith("windows")
                ? detectarServicioMysqlWindows()
                : puertoMysqlResponde;

        boolean paqueteIntegro = verificarIntegridadPaquete(dirPaquete);

        String verInstalada = null;
        Integer esqInstalado = null;
        boolean bdConTablas = false;
        DatosLicencia licenciaExistente = null;
        if (envExiste) {
            verInstalada = leerVersionTxt(carpetaFija.resolve("VERSION.txt"));
            Path pathLic = carpetaFija.resolve("licencia.lic");
            if (Files.isRegularFile(pathLic)) {
                Path pubKey = resolverClavePublicaParaLectura(dirPaquete);
                licenciaExistente = ValidadorLicenciaLocal.validar(pathLic, pubKey);
            }
            if (puertoMysqlResponde && !dbUser.isBlank()) {
                ResultadoPruebaMysql pr = ProbadorMysqlJdbc.probar(hostMysql, puertoMysql, dbName, dbUser, dbPass);
                bdConTablas = pr.ok() && pr.bdYaConDatos();
                if (bdConTablas) {
                    esqInstalado = ProbadorMysqlJdbc.leerVersionEsquema(hostMysql, puertoMysql, dbName, dbUser, dbPass);
                }
            }
        }

        boolean appActiva = puertoEscucha("127.0.0.1", 49200, 400) || puertoEscucha("127.0.0.1", 8080, 400);

        String rutaEjecucion = System.getProperty("user.dir", "");
        return new SnapshotEntorno(
                os, es64, javaVer, javaDet,
                servicioMysqlActivo, puertoMysqlResponde, puertoMysql,
                rutaEjecucion, paqueteIntegro, versionPaquete, esquemaPaquete,
                carpetaExiste, carpetaVacia, envExiste, bdConTablas,
                verInstalada, esqInstalado, appActiva, licenciaExistente
        );
    }

    private static boolean puertoEscucha(String host, int puerto, int timeoutMs) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, puerto), timeoutMs);
            return true;
        } catch (Exception ex) {
            return false;
        }
    }

    private static boolean detectarServicioMysqlWindows() {
        try {
            Process p = new ProcessBuilder("cmd.exe", "/c", "sc query state= all | findstr /I \"SERVICE_NAME:\"")
                    .redirectErrorStream(true)
                    .start();
            try (BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) {
                    if (line.toLowerCase(Locale.ROOT).contains("mysql")) {
                        String nombre = line.substring(line.indexOf(':') + 1).trim();
                        if (estaCorriendoServicioWindows(nombre)) {
                            return true;
                        }
                    }
                }
            }
            p.waitFor();
        } catch (Exception ignored) {
        }
        return false;
    }

    private static boolean estaCorriendoServicioWindows(String nombreServicio) {
        try {
            Process p = new ProcessBuilder("sc.exe", "query", nombreServicio)
                    .redirectErrorStream(true)
                    .start();
            try (BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) {
                    if (line.toUpperCase(Locale.ROOT).contains("RUNNING")) {
                        return true;
                    }
                }
            }
            p.waitFor();
        } catch (Exception ignored) {
        }
        return false;
    }

    private static Path resolverClavePublicaParaLectura(Path dirPaquete) {
        if (dirPaquete != null && Files.isRegularFile(dirPaquete.resolve("capip_publica.der"))) {
            return dirPaquete.resolve("capip_publica.der");
        }
        try (var is = DetectorEntornoReal.class.getResourceAsStream("/capip_publica.der")) {
            if (is != null) {
                Path tmp = Files.createTempFile("capip_pub_check_", ".der");
                Files.copy(is, tmp, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                tmp.toFile().deleteOnExit();
                return tmp;
            }
        } catch (Exception ignored) {
        }
        return dirPaquete != null ? dirPaquete.resolve("capip_publica.der") : Path.of("capip_publica.der");
    }

    private static boolean verificarIntegridadPaquete(Path dirPaquete) {
        if (dirPaquete != null && Files.isRegularFile(dirPaquete.resolve("ARTEFACTOS.sha256"))) {
            return ExtractorPayload.verificarSha256(dirPaquete);
        }
        try (var hashIn = DetectorEntornoReal.class.getResourceAsStream("/payload.zip.sha256");
             var payloadIn = DetectorEntornoReal.class.getResourceAsStream("/payload.zip")) {
            if (hashIn == null || payloadIn == null) {
                return false;
            }
            String esperado = new String(hashIn.readAllBytes(), StandardCharsets.UTF_8).trim();
            int sp = esperado.indexOf(' ');
            if (sp > 0) {
                esperado = esperado.substring(0, sp).trim();
            }
            return ExtractorPayload.verificarSha256Stream(payloadIn, esperado);
        } catch (Exception ex) {
            return false;
        }
    }

    private static String leerVersionTxt(Path versionTxt) {
        try {
            if (!Files.isRegularFile(versionTxt)) {
                return null;
            }
            for (String linea : Files.readAllLines(versionTxt, StandardCharsets.UTF_8)) {
                if (linea.startsWith("APP_VERSION=")) {
                    return linea.substring("APP_VERSION=".length()).trim();
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }
}
