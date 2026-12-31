package Vista;

import java.awt.Component;
import java.awt.Container;
import java.awt.Frame;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.List;
import javax.swing.Action;
import javax.swing.ActionMap;
import javax.swing.InputMap;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JTabbedPane;
import javax.swing.JTextArea;
import javax.swing.KeyStroke;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AtajosTop5UiTest extends UiTestBase {

    @Test
    void registraLosTop5AtajosEnRootPane() throws Exception {
        Sistema sistema = SistemaUiFixture.crearSistema(this);
        enEdt(() -> {
            InputMap im = sistema.getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW);
            ActionMap am = sistema.getRootPane().getActionMap();

            assertAtajo(im, am, KeyStroke.getKeyStroke(KeyEvent.VK_F7, 0), "ux.atencionDirectaSplit");
            assertAtajo(im, am, KeyStroke.getKeyStroke(KeyEvent.VK_F9, 0), "ux.pedidos");
            assertAtajo(im, am, KeyStroke.getKeyStroke(KeyEvent.VK_H, InputEvent.CTRL_DOWN_MASK), "ux.inicio");
            assertAtajo(im, am, KeyStroke.getKeyStroke(KeyEvent.VK_I, InputEvent.CTRL_DOWN_MASK), "ux.inventario");
            assertAtajo(im, am, KeyStroke.getKeyStroke(KeyEvent.VK_L, InputEvent.CTRL_DOWN_MASK), "ux.cambiarUsuario");
        });
    }

    @Test
    void atajosNaveganAInicioSplitYHistorial() throws Exception {
        Sistema sistema = SistemaUiFixture.crearSistema(this);
        JTabbedPane tabs = enEdt(sistema::getJTabbedPane1);

        enEdt(() -> {
            ActionMap am = sistema.getRootPane().getActionMap();

            tabs.setSelectedIndex(tabs.indexOfTab("Acerca de"));
            am.get("ux.pedidos").actionPerformed(null);
            assertThat(tabs.getSelectedIndex()).isEqualTo(5);

            am.get("ux.inicio").actionPerformed(null);
            assertThat(tabs.getSelectedIndex()).isEqualTo(0);

            am.get("ux.atencionDirectaSplit").actionPerformed(null);
            assertThat(tabs.getSelectedIndex()).isEqualTo(tabs.indexOfTab("Atención Directa (Split)"));
        });
    }

    @Test
    void acercaDeMuestraTarjetaConLosTop5AtajosYBotonMapa() throws Exception {
        Sistema sistema = SistemaUiFixture.crearSistema(this);
        JTabbedPane tabs = enEdt(sistema::getJTabbedPane1);

        enEdt(() -> {
            Component pagina = tabs.getComponentAt(tabs.indexOfTab("Acerca de"));
            Component card = buscarPorNombre(pagina, "cardAtajosAcercaDe");
            assertThat(card).as("tarjeta cardAtajosAcercaDe").isNotNull();

            List<String> textos = new ArrayList<>();
            recolectarTextos(card, textos);
            assertThat(textos).contains("F7", "F9", "Ctrl + H", "Ctrl + I", "Ctrl + L");
            assertThat(textos.stream().anyMatch(t -> t.contains("Ver Mapa de Atajos [F11]"))).isTrue();
        });
    }

    @Test
    void cheatSheetIncluyeLosTop5Atajos() throws Exception {
        Frame propietario = registrar(ejecutarEnEdt(() -> new Frame("owner-test")));
        DialogoAtajosTeclado dialogo = registrar(ejecutarEnEdt(() -> new DialogoAtajosTeclado(propietario)));

        enEdt(() -> {
            List<String> textos = new ArrayList<>();
            recolectarTextos(dialogo.getContentPane(), textos);
            assertThat(textos).contains("Ctrl + H", "F7", "F9", "Ctrl + I", "Ctrl + L");
        });
    }

    private static void assertAtajo(InputMap im, ActionMap am, KeyStroke ks, String actionKey) {
        assertThat(im.get(ks)).as("KeyStroke %s", ks).isEqualTo(actionKey);
        Action action = am.get(actionKey);
        assertThat(action).as("Action %s", actionKey).isNotNull();
    }

    private static Component buscarPorNombre(Component raiz, String nombre) {
        if (raiz == null) return null;
        if (nombre.equals(raiz.getName())) return raiz;
        if (raiz instanceof Container cont) {
            for (Component h : cont.getComponents()) {
                Component hallado = buscarPorNombre(h, nombre);
                if (hallado != null) return hallado;
            }
        }
        return null;
    }

    private static void recolectarTextos(Component c, List<String> out) {
        if (c instanceof JLabel lbl && lbl.getText() != null) {
            out.add(lbl.getText());
        } else if (c instanceof JTextArea ta && ta.getText() != null) {
            out.add(ta.getText());
        } else if (c instanceof JButton btn && btn.getText() != null) {
            out.add(btn.getText());
        }
        if (c instanceof Container cont) {
            for (Component h : cont.getComponents()) {
                recolectarTextos(h, out);
            }
        }
    }
}
