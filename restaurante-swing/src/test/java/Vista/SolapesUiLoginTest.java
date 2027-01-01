package Vista;

import Controlador.LoginControlador;
import java.awt.Component;
import java.awt.Container;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JLabel;
import javax.swing.JScrollPane;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThat;

class SolapesUiLoginTest extends UiTestBase {

    @Test
    void panelBienvenidaSinSolapes() throws Exception {
        LoginControlador ctrl = Mockito.mock(LoginControlador.class);
        FrmLogin login = registrar(ejecutarEnEdt(() -> new FrmLogin(ctrl, u -> null)));
        int[][] tamanos = {{850, 560}, {980, 620}, {1350, 728}};
        for (int escala : new int[]{150, 125, 100}) {
            EscalaTexto.fijarNivelParaPruebas(escala);
            for (int[] tam : tamanos) {
                enEdt(() -> {
                    login.setBounds(0, 0, tam[0], tam[1]);
                    login.setVisible(true);
                    login.revalidate();
                });
                Thread.sleep(120);
                // Escalar de nuevo tras mostrar (vincularVentana puede reajustar el tamaño)
                enEdt(() -> login.revalidate());
                Thread.sleep(60);
                List<DetectorSolapesUi.Hallazgo> hallazgos =
                        enEdt(() -> DetectorSolapesUi.analizar(login.getContentPane()));
                assertThat(DetectorSolapesUi.informe(hallazgos))
                        .as("login %dx%d escala %d%%", tam[0], tam[1], escala)
                        .isEmpty();
                if (tam[0] == 1350 && escala == 150) {
                    // A tamaño generoso no debe aparecer scrollbar vertical innecesaria
                    JScrollPane scrollBienvenida = buscarScrollBienvenida(login);
                    if (scrollBienvenida != null) {
                        boolean scrollVisible = enEdt(() ->
                                scrollBienvenida.getVerticalScrollBar().isVisible());
                        assertThat(scrollVisible)
                                .as("sin scrollbar vertical a 1350x728/150%")
                                .isFalse();
                    }
                }
            }
        }
        // El pie queda por debajo del área desplazable del contenido (no solapado)
        JLabel pie = buscarPorTexto(login.getContentPane(), "Una experiencia simple, cada día.");
        assertThat(pie).isNotNull();
        // La insignia "R" nunca debe estirarse verticalmente como banda en pantallas apretadas
        JLabel marca = buscarPorTexto(login.getContentPane(), "R");
        assertThat(marca).isNotNull();
        assertThat(enEdt(marca::getHeight))
                .as("insignia R mantiene forma cuadrada")
                .isLessThanOrEqualTo(64);
        // La descripción debe conservar color claro sobre el fondo verde del panel
        Component desc = enEdt(() -> buscarDescripcion(login.getContentPane()));
        assertThat(desc).isNotNull();
        assertThat(enEdt(() -> desc.getForeground().getRed())).isGreaterThan(180);
        assertThat(enEdt(() -> desc instanceof javax.swing.JComponent jc ? jc.isOpaque() : null))
                .isFalse();
        assertThat(enEdt(() -> contrasteDescripcion(login, desc)))
                .as("descripción legible sobre fondo verde del panel")
                .isGreaterThanOrEqualTo(4.5);
    }

    private Component buscarDescripcion(Component c) {
        String texto = null;
        if (c instanceof javax.swing.JLabel lbl) {
            texto = lbl.getClientProperty(AjusteTextoUi.PROP_TEXTO_ENVOLVENTE) instanceof String s
                    ? s : lbl.getText();
        } else if (c instanceof javax.swing.JTextArea ta) {
            texto = ta.getText();
        }
        if (texto != null && texto.contains("Administra tus mesas")) return c;
        if (c instanceof Container cont) {
            for (Component h : cont.getComponents()) {
                Component hallado = buscarDescripcion(h);
                if (hallado != null) return hallado;
            }
        }
        return null;
    }

    private double contrasteDescripcion(FrmLogin login, Component desc) {
        java.awt.Rectangle r = javax.swing.SwingUtilities.convertRectangle(
                desc.getParent(), desc.getBounds(), login.getContentPane());
        java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(
                login.getContentPane().getWidth(), login.getContentPane().getHeight(),
                java.awt.image.BufferedImage.TYPE_INT_ARGB);
        java.awt.Graphics2D g = img.createGraphics();
        try {
            login.getContentPane().paint(g);
        } finally {
            g.dispose();
        }
        r = r.intersection(new java.awt.Rectangle(0, 0, img.getWidth(), img.getHeight()));
        java.util.Map<Integer, Integer> hist = new java.util.HashMap<>();
        for (int y = r.y; y < r.y + r.height; y += 2) {
            for (int x = r.x; x < r.x + r.width; x += 2) {
                hist.merge(img.getRGB(x, y) & 0xffffff, 1, Integer::sum);
            }
        }
        int dominante = hist.entrySet().stream().max(java.util.Map.Entry.comparingByValue())
                .orElseThrow().getKey();
        java.awt.Color fondo = new java.awt.Color(dominante);
        double la = luminancia(desc.getForeground());
        double lb = luminancia(fondo);
        return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
    }

    private static double luminancia(java.awt.Color c) {
        return 0.2126 * lineal(c.getRed() / 255.0)
                + 0.7152 * lineal(c.getGreen() / 255.0)
                + 0.0722 * lineal(c.getBlue() / 255.0);
    }

    private static double lineal(double v) {
        return v <= 0.03928 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4);
    }

    private JScrollPane buscarScrollBienvenida(Container raiz) throws Exception {
        return enEdt(() -> {
            List<JScrollPane> encontrados = new ArrayList<>();
            recolectarScrolls(raiz, encontrados);
            return encontrados.stream()
                    .filter(sp -> "scrollBienvenida".equals(sp.getName()))
                    .findFirst().orElse(null);
        });
    }

    private void recolectarScrolls(Component c, List<JScrollPane> salida) {
        if (c instanceof JScrollPane sp) salida.add(sp);
        if (c instanceof Container cont) {
            for (Component h : cont.getComponents()) recolectarScrolls(h, salida);
        }
    }

    private JLabel buscarPorTexto(Container raiz, String texto) throws Exception {
        return enEdt(() -> buscarTextoEn(raiz, texto));
    }

    private JLabel buscarTextoEn(Component c, String texto) {
        if (c instanceof JLabel lbl && texto.equals(lbl.getText())) return lbl;
        if (c instanceof Container cont) {
            for (Component h : cont.getComponents()) {
                JLabel hallado = buscarTextoEn(h, texto);
                if (hallado != null) return hallado;
            }
        }
        return null;
    }
}
