package Vista;

import java.awt.Component;
import java.awt.Container;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JButton;
import javax.swing.JTabbedPane;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Reproduce el hallazgo H2 del auditor (Acerca de) antes de corregirlo en Task 4. */
@Disabled("se habilita en Task 4")
class SolapesUiCaracterizacionTest extends UiTestBase {

    @Test
    void reproduceHallazgosDelAuditor() throws Exception {
        EscalaTexto.fijarNivelParaPruebas(150);
        Sistema sistema = SistemaUiFixture.crearSistema(this);
        enEdt(() -> {
            sistema.setBounds(0, 0, 1366, 768);
            sistema.setVisible(true);
            sistema.validate();
            JTabbedPane tabs = sistema.getJTabbedPane1();
            tabs.setSelectedIndex(tabs.indexOfTab("Acerca de"));
            sistema.validate();
        });
        Thread.sleep(600);
        JButton copiar = buscarBotonCopiar(sistema);
        assertThat(copiar).isNotNull();
        enEdt(() -> copiar.scrollRectToVisible(copiar.getBounds()));
        esperarCondicionOfallar(() -> copiar.isShowing(), Duration.ofSeconds(5),
                "botón Copiar Correo visible");
        List<DetectorSolapesUi.Hallazgo> hallazgos =
                enEdt(() -> DetectorSolapesUi.analizar(sistema.getContentPane()));
        assertThat(DetectorSolapesUi.informe(hallazgos))
                .contains("Copiar Correo");
        assertThat(hallazgos).anyMatch(h -> h.tipo() == DetectorSolapesUi.Tipo.SOLAPE
                && (h.a() == copiar || h.b() == copiar));
    }

    private JButton buscarBotonCopiar(Container raiz) throws Exception {
        return enEdt(() -> {
            List<JButton> encontrados = new ArrayList<>();
            recolectarBotones(raiz, encontrados);
            return encontrados.stream()
                    .filter(b -> "Copiar Correo".equals(b.getText()))
                    .findFirst().orElse(null);
        });
    }

    private void recolectarBotones(Component c, List<JButton> salida) {
        if (c instanceof JButton b) salida.add(b);
        if (c instanceof Container cont) {
            for (Component hijo : cont.getComponents()) recolectarBotones(hijo, salida);
        }
    }
}
