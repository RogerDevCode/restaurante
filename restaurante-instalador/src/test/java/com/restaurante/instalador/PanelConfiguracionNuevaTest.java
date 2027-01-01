package com.restaurante.instalador;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class PanelConfiguracionNuevaTest {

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
    void botonInstalarDeshabilitadoEnProduccionHastaTenerLicenciaYMysql() throws Exception {
        ResultadoPrechequeo pre = EvaluadorEntorno.evaluar(snapshotNueva());
        AtomicReference<VentanaInstaladorFrame> ref = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            VentanaInstaladorFrame f = new VentanaInstaladorFrame(pre, () -> pre);
            f.setVisible(true);
            f.getBotonPrincipal().doClick();
            f.validate();
            ref.set(f);
        });
        try {
            VentanaInstaladorFrame f = ref.get();
            capturarSiAplica(f, "pantalla2_produccion_pendiente.png");

            SwingUtilities.invokeAndWait(() -> {
                assertThat(f.getPasoActual()).isEqualTo(2);
                assertThat(f.getBotonPrincipal().isEnabled()).isFalse();
                assertThat(f.getBotonPrincipal().getText()).contains("Instalar");
            });

            // Simular licencia válida y conexión MySQL correcta
            SwingUtilities.invokeAndWait(() -> {
                PanelConfiguracionNueva p2 = f.getPanelPaso2();
                p2.aplicarLicencia(new DatosLicencia(true, "Restaurante La Avalancha C.A.", "J-40123456-7", "2027-12-31", 20, null));
                p2.aplicarResultadoPruebaMysql(new ResultadoPruebaMysql(true, false, "Conexión OK · BD 'restaurante' vacía y lista."));
                f.validate();
            });
            capturarSiAplica(f, "pantalla2_produccion_lista.png");

            SwingUtilities.invokeAndWait(() -> {
                assertThat(f.getPanelPaso2().getNombreRestaurante()).isEqualTo("Restaurante La Avalancha C.A.");
                assertThat(f.getPanelPaso2().getRif()).isEqualTo("J-40123456-7");
                assertThat(f.getBotonPrincipal().isEnabled()).isTrue();
            });
        } finally {
            SwingUtilities.invokeAndWait(() -> {
                if (ref.get() != null) ref.get().dispose();
            });
        }
    }

    @Test
    void modoDemoMuestraFranjaAmbarYNoPideLicenciaExterna() throws Exception {
        ResultadoPrechequeo pre = EvaluadorEntorno.evaluar(snapshotNueva());
        AtomicReference<VentanaInstaladorFrame> ref = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            VentanaInstaladorFrame f = new VentanaInstaladorFrame(pre, () -> pre);
            f.setVisible(true);
            f.getBotonPrincipal().doClick();
            PanelConfiguracionNueva p2 = f.getPanelPaso2();
            p2.seleccionarModo(ModoInstalacion.DEMO);
            p2.aplicarResultadoPruebaMysql(new ResultadoPruebaMysql(true, false, "Conexión OK · BD 'restaurante' lista para Demo."));
            f.validate();
            ref.set(f);
        });
        try {
            VentanaInstaladorFrame f = ref.get();
            capturarSiAplica(f, "pantalla2_demo_lista.png");

            SwingUtilities.invokeAndWait(() -> {
                assertThat(f.getPanelPaso2().esBannerDemoVisible()).isTrue();
                assertThat(f.getPanelPaso2().getModo()).isEqualTo(ModoInstalacion.DEMO);
                assertThat(f.getBotonPrincipal().isEnabled()).isTrue();
            });
        } finally {
            SwingUtilities.invokeAndWait(() -> {
                if (ref.get() != null) ref.get().dispose();
            });
        }
    }

    @Test
    void siMysqlTieneDatosMuestraOpcionesMantenerORespaldarYReiniciar() throws Exception {
        ResultadoPrechequeo pre = EvaluadorEntorno.evaluar(snapshotNueva());
        AtomicReference<VentanaInstaladorFrame> ref = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            VentanaInstaladorFrame f = new VentanaInstaladorFrame(pre, () -> pre);
            f.setVisible(true);
            f.getBotonPrincipal().doClick();
            PanelConfiguracionNueva p2 = f.getPanelPaso2();
            p2.seleccionarModo(ModoInstalacion.DEMO);
            p2.aplicarResultadoPruebaMysql(new ResultadoPruebaMysql(
                    true, true, "La BD 'restaurante' ya contiene tablas con datos."));
            f.validate();
            ref.set(f);
        });
        try {
            VentanaInstaladorFrame f = ref.get();
            capturarSiAplica(f, "pantalla2_bd_existente_opciones.png");

            SwingUtilities.invokeAndWait(() -> {
                assertThat(f.getPanelPaso2().esPanelBdExistenteVisible()).isTrue();
                assertThat(f.getBotonPrincipal().isEnabled()).isFalse();
            });

            // Elegir mantener BD actual → botón principal cambia a "Mantener BD y salir"
            SwingUtilities.invokeAndWait(() -> {
                f.getPanelPaso2().seleccionarAccionBdExistente(AccionBdExistente.MANTENER_Y_ABORTAR);
                f.validate();
            });
            SwingUtilities.invokeAndWait(() -> {
                assertThat(f.getBotonPrincipal().getText()).contains("Mantener BD y salir");
                assertThat(f.getBotonPrincipal().isEnabled()).isTrue();
            });

            // Elegir respaldar y reiniciar sin check → bloqueado hasta confirmar
            SwingUtilities.invokeAndWait(() -> {
                f.getPanelPaso2().seleccionarAccionBdExistente(AccionBdExistente.RESPALDAR_Y_REINICIAR);
                f.validate();
            });
            SwingUtilities.invokeAndWait(() -> {
                assertThat(f.getBotonPrincipal().isEnabled()).isFalse();
                f.getPanelPaso2().marcarConfirmacionReinicioBd(true);
                f.validate();
            });
            capturarSiAplica(f, "pantalla2_bd_existente_reiniciar.png");

            SwingUtilities.invokeAndWait(() -> {
                assertThat(f.getBotonPrincipal().getText()).contains("Respaldar y Reiniciar");
                assertThat(f.getBotonPrincipal().isEnabled()).isTrue();
                f.getPanelPaso2().getScrollPaso2().getVerticalScrollBar().setValue(0);
                f.getPanelPaso2().actualizarIndicadorMasContenido();
            });
            SwingUtilities.invokeAndWait(() -> {
                javax.swing.JScrollBar bar = f.getPanelPaso2().getScrollPaso2().getVerticalScrollBar();
                if (bar.getMaximum() > bar.getVisibleAmount() + 2) {
                    assertThat(f.getPanelPaso2().esIndicadorMasContenidoVisible()).isTrue();
                    bar.setValue(bar.getMaximum());
                    f.getPanelPaso2().actualizarIndicadorMasContenido();
                    assertThat(f.getPanelPaso2().esIndicadorMasContenidoVisible()).isFalse();
                }
            });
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
