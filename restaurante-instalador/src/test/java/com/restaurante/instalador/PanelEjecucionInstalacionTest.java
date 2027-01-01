package com.restaurante.instalador;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class PanelEjecucionInstalacionTest {

    private static SnapshotEntorno snapshotNueva() {
        return new SnapshotEntorno(
                "Windows 11", true, 21, "Eclipse Temurin 21.0.5 (64-bit)",
                true, true, 3306,
                "C:\\Users\\Operador\\Downloads\\Restaurante2026",
                true, "2.1.0", 27,
                false, true, false, false, null, null, false
        );
    }

    @Test
    void muestraProgresoYResumenDeExitoAlFinalizarInstalacion() throws Exception {
        ResultadoPrechequeo pre = EvaluadorEntorno.evaluar(snapshotNueva());
        List<EtapaInstalacion> etapas = PlanInstalacion.construirEtapas(
                EscenarioInstalacion.NUEVA, ModoInstalacion.PRODUCCION, true, false);
        AtomicReference<VentanaInstaladorFrame> ref = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            VentanaInstaladorFrame f = new VentanaInstaladorFrame(pre, () -> pre);
            f.mostrarPaso3(etapas, "Instalación en Producción (con respaldo previo)");
            PanelEjecucionInstalacion p3 = f.getPanelPaso3();
            for (int i = 0; i < etapas.size(); i++) {
                p3.actualizarEtapa(i, EstadoEtapa.LISTO, "Completado");
            }
            p3.mostrarResultadoFinal(new ResultadoEjecucion(
                    true, etapas.size(), etapas.size(), null,
                    "Instalación completada en C:\\Restaurant-CAPIP_Sistemas.",
                    "C:\\Restaurant-CAPIP_Sistemas\\respaldos\\pre_reinicio_20270101.sql",
                    "Acceso inicial: usuario admin / clave admin"
            ));
            f.setVisible(true);
            f.validate();
            ref.set(f);
        });
        try {
            VentanaInstaladorFrame f = ref.get();
            capturarSiAplica(f, "pantalla3_exito_respaldo_reinicio.png");

            SwingUtilities.invokeAndWait(() -> {
                assertThat(f.getPasoActual()).isEqualTo(3);
                assertThat(f.getPanelPaso3().getProgreso()).isEqualTo(100);
                assertThat(f.getPanelPaso3().getTituloResultado()).contains("completada");
                assertThat(f.getBotonPrincipal().getText()).contains("Abrir Restaurante");
                assertThat(f.getBotonPrincipal().isEnabled()).isTrue();
            });
        } finally {
            SwingUtilities.invokeAndWait(() -> {
                if (ref.get() != null) ref.get().dispose();
            });
        }
    }

    @Test
    void muestraErrorClaroCuandoFallaRespaldoYSinPermitirAbrirApp() throws Exception {
        ResultadoPrechequeo pre = EvaluadorEntorno.evaluar(snapshotNueva());
        List<EtapaInstalacion> etapas = PlanInstalacion.construirEtapas(
                EscenarioInstalacion.NUEVA, ModoInstalacion.PRODUCCION, true, false);
        AtomicReference<VentanaInstaladorFrame> ref = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            VentanaInstaladorFrame f = new VentanaInstaladorFrame(pre, () -> pre);
            f.mostrarPaso3(etapas, "Instalación en Producción (con respaldo previo)");
            PanelEjecucionInstalacion p3 = f.getPanelPaso3();
            p3.actualizarEtapa(0, EstadoEtapa.ERROR, "No se pudo crear el respaldo SQL (permiso denegado).");
            p3.mostrarResultadoFinal(new ResultadoEjecucion(
                    false, 0, etapas.size(), "RESPALDO_BD",
                    "Operación detenida por seguridad: no se borró la base de datos ni se modificó ningún archivo.",
                    null,
                    "Revise permisos/espacio en disco y vuelva a intentar."
            ));
            f.setVisible(true);
            f.validate();
            ref.set(f);
        });
        try {
            VentanaInstaladorFrame f = ref.get();
            capturarSiAplica(f, "pantalla3_error_respaldo.png");

            SwingUtilities.invokeAndWait(() -> {
                assertThat(f.getPasoActual()).isEqualTo(3);
                assertThat(f.getPanelPaso3().getTituloResultado()).contains("detenida");
                assertThat(f.getBotonPrincipal().getText()).isEqualTo("Cerrar");
                assertThat(f.getBotonAtras().isVisible()).isTrue();
            });

            // Volver atrás desde error en Paso 3 retorna al paso de origen
            SwingUtilities.invokeAndWait(() -> f.getBotonAtras().doClick());
            SwingUtilities.invokeAndWait(() -> assertThat(f.getPasoActual()).isEqualTo(1));
        } finally {
            SwingUtilities.invokeAndWait(() -> {
                if (ref.get() != null) ref.get().dispose();
            });
        }
    }

    private static void capturarSiAplica(VentanaInstaladorFrame frame, String nombreArchivo) throws Exception {
        String dir = System.getProperty("instalador.captura.dir");
        if (dir == null || dir.isBlank()) {
            return;
        }
        Path out = Path.of(dir);
        Files.createDirectories(out);
        SwingUtilities.invokeAndWait(() -> {
            BufferedImage bi = new BufferedImage(
                    frame.getWidth(), frame.getHeight(), BufferedImage.TYPE_INT_ARGB);
            Graphics2D g2 = bi.createGraphics();
            frame.paintAll(g2);
            g2.dispose();
            try {
                ImageIO.write(bi, "png", out.resolve(nombreArchivo).toFile());
            } catch (Exception ex) {
                throw new RuntimeException(ex);
            }
        });
    }
}
