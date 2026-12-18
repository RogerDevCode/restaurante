package Vista;

import java.awt.Frame;
import java.awt.Window;
import java.time.Duration;
import javax.swing.Action;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Diálogo piloto de la Fase 1: demuestra el harness {@link UiTestBase} (EDT, finders,
 * esperas por condición, layout dual y dispose garantizado) sin BD y sin mostrar el
 * diálogo modal (su <code>setVisible(true)</code> bloquearía el hilo de test).
 */
class DialogoAtajosTecladoUiTest extends UiTestBase {

    @Test
    void construyeConTituloSeccionesYBotonCerrar() throws Exception {
        Frame propietario = registrar(ejecutarEnEdt(() -> new Frame("owner-test")));
        DialogoAtajosTeclado dialogo = registrar(ejecutarEnEdt(() -> new DialogoAtajosTeclado(propietario)));

        assertThat(enEdt(dialogo::getTitle)).isEqualTo("Atajos de Teclado del Sistema (Cheat Sheet)");
        assertThat(enEdt(dialogo::isModal)).isTrue();
        assertThat(ejecutarEnEdt(() -> buscarTodos(dialogo, c -> c instanceof JLabel && "F12".equals(((JLabel) c).getText()))))
                .isNotEmpty();
        assertThat(ejecutarEnEdt(() -> buscarTodos(dialogo, c -> c instanceof JLabel
                && ((JLabel) c).getText() != null && ((JLabel) c).getText().contains("Mapa de Atajos"))))
                .isNotEmpty();

        verificarLayoutSinRecortes(dialogo, 1024, 600);
        verificarLayoutSinRecortes(dialogo, 1366, 711);

        JButton cerrar = ejecutarEnEdt(() -> exigirBotonPorTexto(dialogo, "Cerrar (ESC)"));
        enEdt((Runnable) cerrar::doClick);
        esperarCondicionOfallar(() -> !dialogo.isDisplayable(), Duration.ofSeconds(5),
                "el botón Cerrar dispone el diálogo");
    }

    @Test
    void teclaEscCierraElDialogo() throws Exception {
        Frame propietario = registrar(ejecutarEnEdt(() -> new Frame("owner-test")));
        DialogoAtajosTeclado dialogo = registrar(ejecutarEnEdt(() -> new DialogoAtajosTeclado(propietario)));

        enEdt(() -> {
            Action accionCerrar = ((JComponent) dialogo.getContentPane()).getActionMap().get("cerrar");
            assertThat(accionCerrar).as("acción ESC registrada en el content pane").isNotNull();
            accionCerrar.actionPerformed(null);
        });
        esperarCondicionOfallar(() -> !dialogo.isDisplayable(), Duration.ofSeconds(5),
                "ESC dispone el diálogo");
    }
}
