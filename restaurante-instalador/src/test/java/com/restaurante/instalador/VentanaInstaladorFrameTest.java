package com.restaurante.instalador;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import javax.swing.JButton;
import javax.swing.SwingUtilities;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class VentanaInstaladorFrameTest {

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
    void muestraChequeosYPermiteContinuarEnInstalacionNueva() throws Exception {
        ResultadoPrechequeo r = EvaluadorEntorno.evaluar(snapshotNueva());
        AtomicReference<VentanaInstaladorFrame> ref = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            VentanaInstaladorFrame frame = new VentanaInstaladorFrame(r, () -> r);
            frame.setVisible(true);
            frame.validate();
            ref.set(frame);
        });
        try {
            VentanaInstaladorFrame frame = ref.get();
            capturarSiAplica(frame, "pantalla1_nueva.png");

            SwingUtilities.invokeAndWait(() -> {
                assertThat(frame.getTituloResumen()).isEqualTo("Instalación nueva detectada");
                assertThat(frame.getCantidadFilasChequeo()).isEqualTo(5);
                JButton btnPrincipal = frame.getBotonPrincipal();
                assertThat(btnPrincipal.getText()).isEqualTo("Continuar e Instalar");
                assertThat(btnPrincipal.isEnabled()).isTrue();
                assertThat(frame.getBotonCancelar().isVisible()).isTrue();
                assertThat(frame.getBotonReintentar().isVisible()).isFalse();
            });
        } finally {
            SwingUtilities.invokeAndWait(() -> {
                if (ref.get() != null) ref.get().dispose();
            });
        }
    }

    @Test
    void bloqueaYOfreceReintentarCuandoMysqlEstaDetenido() throws Exception {
        ResultadoPrechequeo r = EvaluadorEntorno.evaluar(
                snapshotNueva().conMysql(false, false, 3306));
        AtomicReference<VentanaInstaladorFrame> ref = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            VentanaInstaladorFrame frame = new VentanaInstaladorFrame(r, () -> r);
            frame.setVisible(true);
            frame.validate();
            ref.set(frame);
        });
        try {
            VentanaInstaladorFrame frame = ref.get();
            capturarSiAplica(frame, "pantalla1_bloqueada_mysql.png");

            SwingUtilities.invokeAndWait(() -> {
                assertThat(frame.getTituloResumen()).isEqualTo("No es posible continuar todavía");
                assertThat(frame.getBotonPrincipal().getText()).isEqualTo("Cerrar");
                assertThat(frame.getBotonReintentar().isVisible()).isTrue();
                assertThat(frame.getBotonCancelar().isVisible()).isFalse();
            });
        } finally {
            SwingUtilities.invokeAndWait(() -> {
                if (ref.get() != null) ref.get().dispose();
            });
        }
    }

    @Test
    void muestraResumenActualizacionConAdvertenciaDeAppAbierta() throws Exception {
        ResultadoPrechequeo r = EvaluadorEntorno.evaluar(
                snapshotNueva().conInstalacionExistente(true, false, true, true, "2.0.5", 25, true));
        AtomicReference<VentanaInstaladorFrame> ref = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            VentanaInstaladorFrame frame = new VentanaInstaladorFrame(r, () -> r);
            frame.setVisible(true);
            frame.validate();
            ref.set(frame);
        });
        try {
            VentanaInstaladorFrame frame = ref.get();
            capturarSiAplica(frame, "pantalla1_actualizar.png");

            SwingUtilities.invokeAndWait(() -> {
                assertThat(frame.getTituloResumen()).isEqualTo("Actualizar instalación existente");
                assertThat(frame.getCantidadFilasChequeo()).isEqualTo(6);
                assertThat(frame.getBotonPrincipal().getText()).isEqualTo("Continuar y Actualizar");
                assertThat(frame.getBotonPrincipal().isEnabled()).isTrue();
                assertThat(frame.getBotonReintentar().isVisible()).isFalse();
                assertThat(frame.getBotonActualizarLicencia().isVisible()).isTrue();
            });
        } finally {
            SwingUtilities.invokeAndWait(() -> {
                if (ref.get() != null) ref.get().dispose();
            });
        }
    }

    @Test
    void muestraDatosCompletosDeLicenciaYPermiteMarcarReemplazoEnActualizacion() throws Exception {
        DatosLicencia existente = new DatosLicencia(true, "Restaurante La Avalancha C.A.", "J-40123456-7", "2027-01-05", 20, null);
        ResultadoPrechequeo r = EvaluadorEntorno.evaluar(
                snapshotNueva()
                        .conInstalacionExistente(true, false, true, true, "2.0.5", 25, false)
                        .conLicenciaExistente(existente));
        AtomicReference<VentanaInstaladorFrame> ref = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            VentanaInstaladorFrame frame = new VentanaInstaladorFrame(r, () -> r);
            frame.setVisible(true);
            frame.validate();
            ref.set(frame);
        });
        try {
            VentanaInstaladorFrame frame = ref.get();
            capturarSiAplica(frame, "pantalla1_actualizar_con_licencia.png");

            SwingUtilities.invokeAndWait(() -> {
                assertThat(frame.getBotonActualizarLicencia().isVisible()).isTrue();
                assertThat(frame.getBotonActualizarLicencia().getText()).contains("licencia");
                assertThat(frame.getRutaLicenciaActualizacion()).isNull();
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
