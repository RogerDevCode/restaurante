package com.restaurante.instalador;

import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.UIManager;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Map;

/**
 * Punto de entrada del instalador gráfico Restaurante 2026 (empaquetado con Launch4j).
 */
public final class InstaladorMain {

    private static final String VERSION_PAQUETE = "2.1.0";
    private static final int ESQUEMA_PAQUETE = 27;

    private InstaladorMain() {
    }

    public static void main(String[] args) {
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception ignored) {
        }
        Path dirPaquete = Path.of(System.getProperty("user.dir", ".")).toAbsolutePath().normalize();
        Path pubKey = resolverClavePublica(dirPaquete);

        SwingUtilities.invokeLater(() -> {
            ResultadoPrechequeo inicial = EvaluadorEntorno.evaluar(
                    DetectorEntornoReal.detectar(dirPaquete, VERSION_PAQUETE, ESQUEMA_PAQUETE));
            VentanaInstaladorFrame frame = new VentanaInstaladorFrame(inicial, () ->
                    EvaluadorEntorno.evaluar(
                            DetectorEntornoReal.detectar(dirPaquete, VERSION_PAQUETE, ESQUEMA_PAQUETE)));
            frame.setPathClavePublicaDer(pubKey);
            PanelConfiguracionNueva p2 = frame.getPanelPaso2();
            p2.conectarAccionesReales(pubKey);

            frame.setEjecutorPaso3(etapas -> lanzarInstalacionEnFondo(frame, dirPaquete, inicial, p2, etapas));
            frame.setAccionAbrirApp(InstaladorMain::abrirRestaurante);
            frame.setVisible(true);
        });
    }

    private static void lanzarInstalacionEnFondo(
            VentanaInstaladorFrame frame,
            Path dirPaquete,
            ResultadoPrechequeo pre,
            PanelConfiguracionNueva p2,
            List<EtapaInstalacion> etapas
    ) {
        PanelEjecucionInstalacion p3 = frame.getPanelPaso3();
        new SwingWorker<ResultadoEjecucion, Object[]>() {
            @Override
            protected ResultadoEjecucion doInBackground() throws Exception {
                Path payloadZip = resolverPayloadZip(dirPaquete);
                Path destino = Path.of(EvaluadorEntorno.RUTA_FIJA_WINDOWS);
                Path escritorio = resolverCarpetaEscritorio();

                String host = p2.getHostMysql();
                int port = p2.getPuertoMysql();
                String bd = p2.getBaseDatosMysql();
                String usr = p2.getUsuarioMysql();
                String pwd = p2.getClaveMysql();
                if (pre.escenario() != EscenarioInstalacion.NUEVA) {
                    Map<String, String> env = GeneradorEnvInstalador.leerEnv(destino.resolve(".env"));
                    host = env.getOrDefault("DB_HOST", host);
                    port = Integer.parseInt(env.getOrDefault("DB_PORT", String.valueOf(port)));
                    bd = env.getOrDefault("DB_NAME", bd);
                    usr = env.getOrDefault("DB_USER", usr);
                    pwd = env.getOrDefault("DB_PASSWORD", pwd);
                }

                java.nio.file.Path licenciaAplicar = pre.escenario() == EscenarioInstalacion.NUEVA
                        ? p2.getRutaLicenciaSeleccionada()
                        : frame.getRutaLicenciaActualizacion();
                ContextoInstalacion ctx = new ContextoInstalacion(
                        pre.escenario(),
                        p2.getModo(),
                        p2.getAccionBdExistente() == AccionBdExistente.RESPALDAR_Y_REINICIAR,
                        destino,
                        escritorio,
                        payloadZip,
                        licenciaAplicar,
                        p2.getNombreRestaurante(),
                        p2.getRif(),
                        host, port, bd, usr, pwd
                );
                ServicioInstalacionReal servicio = new ServicioInstalacionReal(ctx);
                return EjecutorInstalacion.ejecutar(etapas, servicio::ejecutarEtapa,
                        (idx, total, etapa, estado, detalle) ->
                                publish(new Object[]{idx, estado, detalle}));
            }

            @Override
            protected void process(List<Object[]> chunks) {
                for (Object[] c : chunks) {
                    p3.actualizarEtapa((Integer) c[0], (EstadoEtapa) c[1], (String) c[2]);
                }
            }

            @Override
            protected void done() {
                try {
                    p3.mostrarResultadoFinal(get());
                } catch (Exception ex) {
                    p3.mostrarResultadoFinal(new ResultadoEjecucion(
                            false, 0, etapas.size(), "FATAL",
                            "Error inesperado: " + ex.getMessage(),
                            null,
                            "Vuelva atrás o guarde el detalle para soporte."
                    ));
                }
            }
        }.execute();
    }

    private static Path resolverPayloadZip(Path dirPaquete) throws Exception {
        Path externo = dirPaquete.resolve("payload.zip");
        if (Files.isRegularFile(externo)) {
            return externo;
        }
        try (InputStream is = InstaladorMain.class.getResourceAsStream("/payload.zip")) {
            if (is != null) {
                Path tmp = Files.createTempFile("rest2026_payload_", ".zip");
                Files.copy(is, tmp, StandardCopyOption.REPLACE_EXISTING);
                tmp.toFile().deleteOnExit();
                return tmp;
            }
        }
        throw new IllegalStateException("No se encontró payload.zip embebido ni junto al instalador.");
    }

    private static Path resolverClavePublica(Path dirPaquete) {
        Path externo = dirPaquete.resolve("capip_publica.der");
        if (Files.isRegularFile(externo)) {
            return externo;
        }
        try (InputStream is = InstaladorMain.class.getResourceAsStream("/capip_publica.der")) {
            if (is != null) {
                Path tmp = Files.createTempFile("capip_pub_", ".der");
                Files.copy(is, tmp, StandardCopyOption.REPLACE_EXISTING);
                tmp.toFile().deleteOnExit();
                return tmp;
            }
        } catch (Exception ignored) {
        }
        return externo;
    }

    private static Path resolverCarpetaEscritorio() {
        String os = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT);
        if (os.startsWith("windows")) {
            try {
                Process p = new ProcessBuilder("powershell.exe", "-NoProfile", "-Command",
                        "[Environment]::GetFolderPath('Desktop')")
                        .redirectErrorStream(true)
                        .start();
                String salida = new String(p.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).trim();
                if (p.waitFor() == 0 && !salida.isBlank()) {
                    return Path.of(salida);
                }
            } catch (Exception ignored) {
            }
        }
        return Path.of(System.getProperty("user.home", "."), "Desktop");
    }

    private static void abrirRestaurante() {
        try {
            Path vbs = Path.of(EvaluadorEntorno.RUTA_FIJA_WINDOWS, "iniciar_restaurante_silencioso.vbs");
            if (Files.isRegularFile(vbs)) {
                new ProcessBuilder("wscript.exe", vbs.toString()).start();
            }
        } catch (Exception ignored) {
        }
    }
}
