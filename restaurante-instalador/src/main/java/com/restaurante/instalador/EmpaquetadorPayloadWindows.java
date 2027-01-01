package com.restaurante.instalador;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Stream;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Empaqueta EXCLUSIVAMENTE lo necesario para instalar y ejecutar Restaurante 2026
 * en Windows 10/11 dentro de C:\Restaurant-CAPIP_Sistemas.
 *
 * Lista blanca estricta:
 * - SIN scripts Linux/macOS (.sh)
 * - SIN .env.example (solo existe el .env real creado por el instalador + LEEME_CONFIG_ENV.txt)
 * - SIN .env vivo ni licencia.lic del cliente
 * - SIN docs/, videos/, fuentes (.java, src/, test/), .class, runtime/, logs/, respaldos/, claves maestras
 * - SIN instaladores viejos (.bat/.ps1 duplicados)
 */
public final class EmpaquetadorPayloadWindows {

    public static final String NOMBRE_LEEME_ENV = "LEEME_CONFIG_ENV.txt";

    private static final Set<String> ARCHIVOS_RAIZ_PERMITIDOS = Set.of(
            "restaurante.jar",
            "restaurantebackend.jar",
            "restaurantecliente.jar",
            "restaurantelauncher.jar",
            "iniciar_restaurante.bat",
            "iniciar_backend.bat",
            "iniciar_cliente.bat",
            "iniciar_restaurante_silencioso.vbs",
            "listar_impresoras.bat",
            "verificar_version_bd.bat",
            "revertir_actualizacion.bat",
            "revertir_actualizacion.ps1",
            "icono_restaurante.ico",
            "icono_restaurante.png",
            "capip_publica.der",
            "licencia_demo.lic",
            "bd.sql",
            "bd-con-platos.sql",
            "actualizar_bd.sql",
            "version.txt"
    );

    private static final String CONTENIDO_LEEME_ENV = """
            ====================================================================
              RESTAURANTE 2026 - COMO EDITAR EL ARCHIVO .env (WINDOWS 10 / 11)
            ====================================================================

            Este sistema utiliza un unico archivo de configuracion llamado:
              C:\\Restaurant-CAPIP_Sistemas\\.env

            No existe archivo .env.example para evitar confusiones.
            Antes de editar .env, cierre Restaurante 2026 y haga una copia.

            Para editarlo:
              1. Haga clic derecho en .env -> Abrir con -> Bloc de notas.
              2. Cambie solo el valor despues del signo = (sin espacios extras).
              3. Guarde el archivo y vuelva a abrir Restaurante 2026.

            Parametros principales:
              DB_HOST     = Direccion del servidor MySQL (normalmente 127.0.0.1)
              DB_PORT     = Puerto de MySQL (normalmente 3306)
              DB_NAME     = Nombre de la base de datos (normalmente restaurante)
              DB_USER     = Usuario de MySQL
              DB_PASSWORD = Contrasena de MySQL
              API_PORT    = Puerto del servidor interno (normalmente 8080)

            IMPORTANTE:
              No modifique ni comparta AUTH_TOKEN_SECRET ni BACKUP_HMAC_KEY.
              Esas claves protegen sesiones y respaldos automaticos.
            ====================================================================
            """;

    private EmpaquetadorPayloadWindows() {
    }

    public static int generar(Path dirEjecutable, Path zipSalida) throws IOException {
        Path origen = dirEjecutable.toAbsolutePath().normalize();
        if (!Files.isDirectory(origen)) {
            throw new IOException("No existe la carpeta origen: " + origen);
        }
        if (zipSalida.getParent() != null) {
            Files.createDirectories(zipSalida.getParent());
        }

        int total = 0;
        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(zipSalida))) {
            zos.setLevel(Deflater.BEST_COMPRESSION);

            List<Path> archivos;
            try (Stream<Path> walk = Files.walk(origen)) {
                archivos = walk
                        .filter(Files::isRegularFile)
                        .sorted(Comparator.comparing(p -> origen.relativize(p).toString()))
                        .toList();
            }

            for (Path archivo : archivos) {
                String rel = origen.relativize(archivo).toString().replace('\\', '/');
                if (!esArchivoPermitido(rel)) {
                    continue;
                }
                zos.putNextEntry(new ZipEntry(rel));
                Files.copy(archivo, zos);
                zos.closeEntry();
                total++;
            }

            // Instrucciones claras en espanol para editar .env (sin incluir .env.example)
            byte[] leemeBytes = CONTENIDO_LEEME_ENV.replace("\n", "\r\n").getBytes(StandardCharsets.UTF_8);
            zos.putNextEntry(new ZipEntry(NOMBRE_LEEME_ENV));
            zos.write(leemeBytes);
            zos.closeEntry();
            total++;
        }
        return total;
    }

    static boolean esArchivoPermitido(String rutaRelativa) {
        if (rutaRelativa == null || rutaRelativa.isBlank()) {
            return false;
        }
        String lower = rutaRelativa.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".sh") || lower.endsWith(".java") || lower.endsWith(".class")
                || lower.endsWith(".env.example") || lower.equals(".env")
                || lower.equals("licencia.lic")) {
            return false;
        }
        if (!lower.contains("/")) {
            return ARCHIVOS_RAIZ_PERMITIDOS.contains(lower);
        }
        // Solo librerias JAR dentro de lib/ (sin subcarpetas de docs, videos, fuentes, logs, respaldos, runtime, claves)
        return lower.startsWith("lib/") && lower.endsWith(".jar");
    }

    public static void main(String[] args) throws Exception {
        if (args.length < 2) {
            System.err.println("Uso: EmpaquetadorPayloadWindows <dir_Restaurante_Ejecutable> <payload.zip>");
            System.exit(2);
        }
        Path origen = Path.of(args[0]);
        Path salida = Path.of(args[1]);
        int n = generar(origen, salida);
        System.out.println("PAYLOAD_WINDOWS_OK archivos=" + n + " ruta=" + salida.toAbsolutePath());
    }
}
