package Vista;

import Controlador.LoginControlador;
import com.restaurante.shared.config.VersionSistema;
import com.restaurante.shared.dto.RespuestaSaludDto;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.awt.Color;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class CompatibilidadVersionClienteServidorUiTest extends UiTestBase {

    @Test
    void frmLoginMuestraVersionYManejaLosTresEstadosDeCompatibilidadSinSolapes() throws Exception {
        LoginControlador ctrl = Mockito.mock(LoginControlador.class);
        RespuestaSaludDto incompatible = new RespuestaSaludDto(
                "OK", "restaurante-backend", "2.2.0", true, Instant.now(),
                VersionSistema.VERSION_ESQUEMA_BD + 1, VersionSistema.VERSION_ESQUEMA_BD + 1, "abc1234");

        FrmLogin login = registrar(ejecutarEnEdt(() -> new FrmLogin(
                ctrl,
                u -> null,
                () -> Optional.of(incompatible))));

        enEdt(() -> {
            login.setBounds(0, 0, 980, 620);
            login.setVisible(true);
            login.revalidate();
        });

        // 1. Etiqueta de versión visible en FrmLogin
        assertThat(ejecutarEnEdt(() -> login.getLblVersionLogin().getText()))
                .contains("v" + VersionSistema.versionAplicacion())
                .contains("BD V" + VersionSistema.VERSION_ESQUEMA_BD);

        // 2. Esquema incompatible -> banner rojo visible con guía actualizar_sistema.bat
        esperarCondicionOfallar(() -> {
            try {
                return ejecutarEnEdt(() -> login.getPanelAvisoVersion().isVisible());
            } catch (Exception ex) {
                throw new AssertionError(ex);
            }
        }, Duration.ofSeconds(3), "banner de incompatibilidad visible");
        assertThat(ejecutarEnEdt(() -> login.getLblAvisoVersion().getText()))
                .contains("Versión incompatible")
                .contains("actualizar_sistema.bat");
        assertThat(ejecutarEnEdt(() -> login.getPanelAvisoVersion().getBackground()))
                .isEqualTo(new Color(254, 226, 226));

        // 3. Sin solapes con banner activo a 850x560@150% y 1350x728@150%
        for (int[] tam : new int[][]{{850, 560}, {1350, 728}}) {
            EscalaTexto.fijarNivelParaPruebas(150);
            enEdt(() -> {
                login.setBounds(0, 0, tam[0], tam[1]);
                login.revalidate();
            });
            Thread.sleep(100);
            List<DetectorSolapesUi.Hallazgo> hallazgos = ejecutarEnEdt(
                    () -> DetectorSolapesUi.analizar(login.getContentPane()));
            assertThat(hallazgos)
                    .as("Solapes en FrmLogin con banner @%dx%d 150%%", tam[0], tam[1])
                    .isEmpty();
        }

        // 4. Mismo esquema pero distinto build -> aviso ámbar
        RespuestaSaludDto otroBuild = new RespuestaSaludDto(
                "OK", "restaurante-backend", "2.1.9", true, Instant.now(),
                VersionSistema.VERSION_ESQUEMA_BD, VersionSistema.VERSION_ESQUEMA_BD, "def5678");
        enEdt(() -> login.aplicarResultadoCompatibilidad(otroBuild));
        assertThat(ejecutarEnEdt(() -> login.getPanelAvisoVersion().isVisible())).isTrue();
        assertThat(ejecutarEnEdt(() -> login.getLblAvisoVersion().getText())).contains("Se recomienda actualizar");
        assertThat(ejecutarEnEdt(() -> login.getPanelAvisoVersion().getBackground()))
                .isEqualTo(new Color(254, 243, 199));

        // 5. Compatible exacto -> banner oculto
        RespuestaSaludDto igual = new RespuestaSaludDto(
                "OK", "restaurante-backend", VersionSistema.versionAplicacion(), true, Instant.now(),
                VersionSistema.VERSION_ESQUEMA_BD, VersionSistema.VERSION_ESQUEMA_BD, VersionSistema.commitCorto());
        enEdt(() -> login.aplicarResultadoCompatibilidad(igual));
        assertThat(ejecutarEnEdt(() -> login.getPanelAvisoVersion().isVisible())).isFalse();
    }
}
