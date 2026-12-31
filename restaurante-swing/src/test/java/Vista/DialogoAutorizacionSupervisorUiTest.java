package Vista;

import Servicio.AutorizacionSupervisorContexto;
import Servicio.AutorizadorSupervisor;
import Servicio.PoliticaAcceso;
import Modelo.ErrorAplicacionException;
import java.awt.Window;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DialogoAutorizacionSupervisorUiTest extends UiTestBase {

    @Test
    void dialogoSinSolapesA1024Escala150Y1366Escala100() throws Exception {
        AutorizadorSupervisor stub = (accion, id, usr, clave, motivo) ->
                new AutorizacionSupervisorContexto(1, "Carlos Admin", motivo, null);

        for (int[] esc : new int[][]{{1024, 640, 150}, {1366, 768, 100}}) {
            EscalaTexto.fijarNivelParaPruebas(esc[2]);
            JDialog dlg = enEdt(() -> {
                DialogoAutorizacionSupervisor d = DialogoAutorizacionSupervisor.crearParaInspeccion(
                        null,
                        PoliticaAcceso.Accion.RETIRAR_ITEMS_ENVIADOS,
                        104,
                        "Retirar 1x Parrilla Mixta de Mesa P-1",
                        "Pedro Cajero",
                        null,
                        stub);
                d.setLocation(0, 0);
                d.setVisible(true);
                d.validate();
                return d;
            });
            Thread.sleep(150);
            try {
                var problemas = enEdt(() -> DetectorSolapesUi.analizar(dlg));
                assertThat(problemas)
                        .as("Sin solapes a %dx%d@%d%%: %s", esc[0], esc[1], esc[2], problemas)
                        .isEmpty();
            } finally {
                enEdt(dlg::dispose);
            }
        }
        EscalaTexto.fijarNivelParaPruebas(100);
    }

    @Test
    void autorizaConCredencialesValidasYLimpiaClaveYMuestraErrorEnLineaSiFalla() throws Exception {
        EscalaTexto.fijarNivelParaPruebas(100);
        AtomicReference<String> ultimoUsuario = new AtomicReference<>();
        AutorizadorSupervisor stub = (accion, id, usr, clave, motivo) -> {
            ultimoUsuario.set(usr);
            String pass = new String(clave);
            if ("admin".equals(usr) && "ok123".equals(pass)) {
                return new AutorizacionSupervisorContexto(1, "Carlos Admin", motivo, "tok-1");
            }
            throw ErrorAplicacionException.validacion("Usuario o contraseña de supervisor incorrectos.");
        };

        DialogoAutorizacionSupervisor dlg = enEdt(() -> {
            DialogoAutorizacionSupervisor d = DialogoAutorizacionSupervisor.crearParaInspeccion(
                    null,
                    PoliticaAcceso.Accion.RETIRAR_ITEMS_ENVIADOS,
                    104,
                    "Retirar 1x Parrilla Mixta",
                    "Pedro Cajero",
                    null,
                    stub);
            d.pack();
            d.setVisible(true);
            return d;
        });
        try {
            JTextField txtUsr = buscarPorNombre(dlg, JTextField.class, "txtSupervisorIdentificador").orElseThrow();
            JPasswordField txtClave = buscarPorNombre(dlg, JPasswordField.class, "txtSupervisorClave").orElseThrow();
            JTextField txtMotivo = buscarPorNombre(dlg, JTextField.class, "txtSupervisorMotivo").orElseThrow();
            JLabel lblError = buscarPorNombre(dlg, JLabel.class, "lblSupervisorError").orElseThrow();
            JButton btnAutorizar = buscarPorNombre(dlg, JButton.class, "btnAutorizarSupervisor").orElseThrow();

            // 1. Clave incorrecta: muestra error inline, limpia clave y NO cierra el diálogo
            enEdt(() -> {
                txtUsr.setText("admin");
                txtClave.setText("mala");
                txtMotivo.setText("Cliente se arrepintió");
                btnAutorizar.doClick();
            });
            esperarCondicionOfallar(() -> {
                        try { return enEdt(() -> !lblError.getText().isBlank()); } catch (Exception ex) { return false; }
                    }, java.time.Duration.ofSeconds(3), "Debe mostrar error inline");
            assertThat(enEdt(dlg::isShowing)).isTrue();
            assertThat(enEdt(() -> txtClave.getPassword().length)).isZero();

            // 2. Clave correcta: resuelve contexto y cierra el diálogo
            enEdt(() -> {
                txtClave.setText("ok123");
                btnAutorizar.doClick();
            });
            esperarCondicionOfallar(() -> {
                        try { return enEdt(() -> !dlg.isShowing()); } catch (Exception ex) { return false; }
                    }, java.time.Duration.ofSeconds(3), "Debe cerrar tras autorizar");

            Optional<AutorizacionSupervisorContexto> res = dlg.obtenerResultado();
            assertThat(res).isPresent();
            assertThat(res.get().supervisorNombre()).isEqualTo("Carlos Admin");
            assertThat(res.get().motivo()).isEqualTo("Cliente se arrepintió");
            assertThat(res.get().tokenRemotoOpcional()).isEqualTo("tok-1");
            assertThat(ultimoUsuario.get()).isEqualTo("admin");
        } finally {
            enEdt(dlg::dispose);
        }
    }
}
