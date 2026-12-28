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
        // La descripción (JTextArea no editable) debe conservar color claro sobre fondo verde
        javax.swing.JTextArea desc = enEdt(() -> buscarTextArea(login.getContentPane()));
        assertThat(desc).isNotNull();
        assertThat(enEdt(() -> desc.getForeground().getRed())).isGreaterThan(180);
    }

    private javax.swing.JTextArea buscarTextArea(Component c) {
        if (c instanceof javax.swing.JTextArea ta) return ta;
        if (c instanceof Container cont) {
            for (Component h : cont.getComponents()) {
                javax.swing.JTextArea hallado = buscarTextArea(h);
                if (hallado != null) return hallado;
            }
        }
        return null;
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
