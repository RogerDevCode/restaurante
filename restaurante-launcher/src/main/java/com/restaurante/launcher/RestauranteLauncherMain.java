package com.restaurante.launcher;

import javax.swing.SwingUtilities;
import java.nio.file.Path;

/**
 * Punto de entrada único de RestauranteLauncher.jar (GUI Swing sin argumentos, o CLI headless con subcomando).
 */
public final class RestauranteLauncherMain {

    public static final String RUTA_FIJA_WINDOWS = "C:\\Restaurant-CAPIP_Sistemas";

    private RestauranteLauncherMain() {
    }

    public static void main(String[] args) {
        Path appDir = resolverAppDir();
        boolean bypassDev = Boolean.getBoolean("restaurante.permitir_ruta_dev");
        if (!esRutaEjecucionValida(System.getProperty("os.name", ""), appDir.toString(), bypassDev)) {
            String msg = "Restaurante 2026 solo puede ejecutarse desde:\n" + RUTA_FIJA_WINDOWS
                    + "\n\nUbicación actual detectada:\n" + appDir;
            System.err.println(msg);
            if (args == null || args.length == 0) {
                javax.swing.JOptionPane.showMessageDialog(null, msg,
                        "Ubicación no permitida", javax.swing.JOptionPane.ERROR_MESSAGE);
            }
            System.exit(3);
            return;
        }
        if (args == null || args.length == 0) {
            SwingUtilities.invokeLater(() -> new CentroControlLauncherFrame(appDir).setVisible(true));
            return;
        }
        int exit = ejecutarCli(appDir, args);
        if (exit != 0) {
            System.exit(exit);
        }
    }

    static boolean esRutaEjecucionValida(String osNombre, String dirActual, boolean bypassDev) {
        if (bypassDev) {
            return true;
        }
        if (osNombre == null || !osNombre.toLowerCase(java.util.Locale.ROOT).startsWith("windows")) {
            return true;
        }
        if (dirActual == null || dirActual.isBlank()) {
            return false;
        }
        String norm = dirActual.trim().replace('/', '\\').toLowerCase(java.util.Locale.ROOT);
        while (norm.endsWith("\\") && norm.length() > 3) {
            norm = norm.substring(0, norm.length() - 1);
        }
        return norm.equals(RUTA_FIJA_WINDOWS.toLowerCase(java.util.Locale.ROOT));
    }

    public static int ejecutarCli(Path appDir, String... args) {
        String cmd = args[0].trim();
        try {
            return switch (cmd) {
                case "--help", "-h" -> {
                    imprimirAyuda();
                    yield 0;
                }
                case "--instalar" -> InstaladorWindowsJava.instalarYMigrar(appDir);
                case "--proteger-env" -> {
                    ProtectorAclNtfs.proteger(appDir.resolve(".env"));
                    System.out.println("ACL_PROTEGIDO_OK");
                    yield 0;
                }
                case "--iniciar-monolito" -> {
                    LanzadorProcesos.iniciarMonolito(appDir, true);
                    yield 0;
                }
                case "--iniciar-backend" -> {
                    Process p = LanzadorProcesos.iniciarBackend(appDir);
                    yield p.waitFor();
                }
                case "--iniciar-cliente" -> {
                    LanzadorProcesos.iniciarClienteRemoto(appDir, true, true);
                    yield 0;
                }
                case "--migrar" -> LanzadorProcesos.ejecutarCliRestaurante(appDir, "--migrate-db");
                case "--respaldar" -> args.length > 1
                        ? LanzadorProcesos.ejecutarCliRestaurante(appDir, "--respaldar", args[1])
                        : LanzadorProcesos.ejecutarCliRestaurante(appDir, "--respaldar");
                case "--limpiar-hoy" -> {
                    if (!confirmarAccionDestructiva("limpiar_para_comenzar_hoy.sql", args)) {
                        yield 2;
                    }
                    EjecutorMantenimientoSql.ejecutarConRespaldoPrevio(appDir, "limpiar_para_comenzar_hoy.sql");
                    yield 0;
                }
                case "--eliminar-ventas" -> {
                    if (!confirmarAccionDestructiva("eliminar_ventas_y_tickets.sql", args)) {
                        yield 2;
                    }
                    EjecutorMantenimientoSql.ejecutarConRespaldoPrevio(appDir, "eliminar_ventas_y_tickets.sql");
                    yield 0;
                }
                case "--seed-demo" -> LanzadorProcesos.ejecutarCliRestaurante(appDir, "--seed-demo");
                case "--listar-impresoras" -> {
                    for (var imp : ServicioImpresoras.listarImpresoras()) {
                        System.out.println(imp.nombre() + (imp.predeterminada() ? " [PREDETERMINADA]" : ""));
                    }
                    yield 0;
                }
                default -> {
                    System.err.println("Subcomando desconocido: " + cmd);
                    imprimirAyuda();
                    yield 2;
                }
            };
        } catch (Exception ex) {
            System.err.println("[ERROR] " + ex.getMessage());
            return 1;
        }
    }

    private static boolean confirmarAccionDestructiva(String descripcion, String... args) {
        for (int i = 1; i < args.length; i++) {
            String a = args[i] != null ? args[i].trim() : "";
            if ("--si".equals(a) || "-y".equals(a) || "--yes".equals(a)) {
                return true;
            }
        }
        var console = System.console();
        if (console != null) {
            String resp = console.readLine("Accion destructiva (%s). Escriba CONFIRMAR para continuar: ", descripcion);
            if (resp != null && "CONFIRMAR".equalsIgnoreCase(resp.trim())) {
                return true;
            }
            System.err.println("Operacion cancelada por el usuario.");
            return false;
        }
        System.err.println("Se requiere confirmacion explicita (--si) en modo no interactivo para: " + descripcion);
        return false;
    }

    private static Path resolverAppDir() {
        try {
            var source = RestauranteLauncherMain.class.getProtectionDomain().getCodeSource();
            if (source != null && source.getLocation() != null) {
                Path p = Path.of(source.getLocation().toURI());
                if (p.toString().endsWith(".jar")) {
                    return p.getParent().toAbsolutePath().normalize();
                }
            }
        } catch (Exception ignored) {
        }
        return Path.of("").toAbsolutePath().normalize();
    }

    private static void imprimirAyuda() {
        System.out.println("""
                RestauranteLauncher - Alternativa Java 21 a scripts Windows 10/11
                Uso sin argumentos: abre la interfaz gráfica Centro de Control.
                Subcomandos CLI:
                  --instalar            Aprovisiona .env con claves aleatorias, aplica ACL y migra BD
                  --proteger-env        Aplica ACL estricta sobre .env
                  --iniciar-monolito    Inicia Restaurante.jar sin consola
                  --iniciar-backend     Inicia RestauranteBackend.jar
                  --iniciar-cliente     Inicia RestauranteCliente.jar (auto-inicia backend local si falta)
                  --migrar              Ejecuta migraciones de BD (--migrate-db)
                  --respaldar [dir]     Genera respaldo firmado HMAC
                  --limpiar-hoy --si    Respaldo previo + limpiar_para_comenzar_hoy.sql + migrar
                  --eliminar-ventas --si Respaldo previo + eliminar_ventas_y_tickets.sql + migrar
                  --seed-demo           Siembra datos demo de 7 días
                  --listar-impresoras   Lista impresoras instaladas en el sistema
                """);
    }
}
