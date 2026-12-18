package Vista;

import Controlador.LoginControlador;
import Modelo.DataAccessException;
import Modelo.Usuario;
import Servicio.RolesSistema;
import Servicio.ServicioBootstrapInicial;
import java.awt.Frame;
import java.awt.Window;
import java.lang.reflect.Field;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.swing.AbstractButton;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Paso 4.2 (Fase 4 · P2): suites de UI de {@link FrmLogin} (incl. {@link ControlVisibilidadPassword},
 * credenciales vacías/inválidas/bloqueo, perfil cocinero, error de conexión y layout dual)
 * y {@link FrmBootstrapInicial} (validaciones, rechazo si ya existen usuarios y éxito).
 */
class FrmLoginYBootstrapUiTest extends UiTestBase {

    // ---------------- FrmLogin ----------------

    @Test
    void loginCamposVaciosMuestraDatosRequeridosSinInvocarControlador() throws Exception {
        LoginControlador ctrl = Mockito.mock(LoginControlador.class);
        FrmLogin login = registrar(ejecutarEnEdt(() -> new FrmLogin(ctrl, u -> null)));

        SwingUtilities.invokeLater(() -> campo(login, "btnIniciar", JButton.class).doClick());
        responderEmergente("Datos requeridos", false, "Aceptar", "OK");

        verify(ctrl, never()).autenticarUsuario(anyString(), anyString());
    }

    @Test
    void loginCredencialesInvalidasOBloqueadasMuestraAccesoDenegado() throws Exception {
        LoginControlador ctrl = Mockito.mock(LoginControlador.class);
        when(ctrl.autenticarUsuario("admin", "mal")).thenReturn(Optional.empty());
        FrmLogin login = registrar(ejecutarEnEdt(() -> new FrmLogin(ctrl, u -> null)));

        enEdt(() -> {
            campo(login, "txtIdentificador", JTextField.class).setText("admin");
            campo(login, "txtPass", JPasswordField.class).setText("mal");
        });
        SwingUtilities.invokeLater(() -> campo(login, "btnIniciar", JButton.class).doClick());
        responderEmergente("Acceso denegado", false, "Aceptar", "OK");

        verify(ctrl).autenticarUsuario("admin", "mal");
        assertThat(ejecutarEnEdt(() -> campo(login, "btnIniciar", JButton.class).isEnabled())).isTrue();
    }

    @Test
    void loginPerfilCocineroBloqueaYRevocaSesion() throws Exception {
        LoginControlador ctrl = Mockito.mock(LoginControlador.class);
        AtomicBoolean revocada = new AtomicBoolean(false);
        Usuario cocinero = new Usuario(5, "Chef", "chef", "x", RolesSistema.COCINERO);
        when(ctrl.autenticarUsuario("chef", "clave")).thenReturn(Optional.of(cocinero));
        when(ctrl.desvincularSesionActiva()).thenReturn(() -> revocada.set(true));
        FrmLogin login = registrar(ejecutarEnEdt(() -> new FrmLogin(ctrl, u -> null)));

        enEdt(() -> {
            campo(login, "txtIdentificador", JTextField.class).setText("chef");
            campo(login, "txtPass", JPasswordField.class).setText("clave");
        });
        SwingUtilities.invokeLater(() -> campo(login, "btnIniciar", JButton.class).doClick());
        responderEmergente("Perfil de cocina no disponible", false, "Aceptar", "OK");

        esperarCondicionOfallar(revocada::get, Duration.ofSeconds(5),
                "revocación de sesión abortada para COCINERO");
        verify(ctrl).desvincularSesionActiva();
    }

    @Test
    void loginBackendCaidoMuestraErrorDeConexion() throws Exception {
        LoginControlador ctrl = Mockito.mock(LoginControlador.class);
        when(ctrl.autenticarUsuario(anyString(), anyString()))
                .thenThrow(new DataAccessException("BD caída (fake)", new RuntimeException("offline")));
        FrmLogin login = registrar(ejecutarEnEdt(() -> new FrmLogin(ctrl, u -> null)));

        enEdt(() -> {
            campo(login, "txtIdentificador", JTextField.class).setText("admin");
            campo(login, "txtPass", JPasswordField.class).setText("admin");
        });
        SwingUtilities.invokeLater(() -> campo(login, "btnIniciar", JButton.class).doClick());
        responderEmergente("Error de conexión", false, "Aceptar", "OK");
    }

    @Test
    void loginToggleVisibilidadPasswordYLayoutDual() throws Exception {
        LoginControlador ctrl = Mockito.mock(LoginControlador.class);
        FrmLogin login = registrar(ejecutarEnEdt(() -> new FrmLogin(ctrl, u -> null)));
        JPasswordField txtPass = campo(login, "txtPass", JPasswordField.class);
        char ecoInicial = ejecutarEnEdt(txtPass::getEchoChar);
        assertThat(ecoInicial).isNotEqualTo((char) 0);

        AbstractButton toggle = ejecutarEnEdt(() -> exigirPorNombre(login, JButton.class, "btnOjoPassword"));
        enEdt((Runnable) toggle::doClick);
        assertThat(ejecutarEnEdt(txtPass::getEchoChar)).isEqualTo((char) 0);
        enEdt((Runnable) toggle::doClick);
        assertThat(ejecutarEnEdt(txtPass::getEchoChar)).isEqualTo(ecoInicial);

        verificarLayoutSinRecortes(login, 1024, 600);
        verificarLayoutSinRecortes(login, 1366, 711);
    }

    // ---------------- FrmBootstrapInicial ----------------

    @Test
    void bootstrapValidaCamposUsuarioPasswordYConfirmacion() throws Exception {
        ServicioBootstrapInicial servicio = Mockito.mock(ServicioBootstrapInicial.class);
        FrmBootstrapInicial dlg = crearBootstrap(servicio);

        // Vacío
        SwingUtilities.invokeLater(() -> campo(dlg, "btnGuardar", JButton.class).doClick());
        responderEmergente("Datos incompletos", false, "Aceptar", "OK");

        // Usuario inválido (símbolos)
        enEdt(() -> {
            campo(dlg, "txtUsuario", JTextField.class).setText("ab!");
            campo(dlg, "txtPass", JPasswordField.class).setText("Segura123");
            campo(dlg, "txtPassConfirm", JPasswordField.class).setText("Segura123");
        });
        SwingUtilities.invokeLater(() -> campo(dlg, "btnGuardar", JButton.class).doClick());
        responderEmergente("Usuario inválido", false, "Aceptar", "OK");

        // Contraseña corta
        enEdt(() -> {
            campo(dlg, "txtUsuario", JTextField.class).setText("admin1");
            campo(dlg, "txtPass", JPasswordField.class).setText("12345");
            campo(dlg, "txtPassConfirm", JPasswordField.class).setText("12345");
        });
        SwingUtilities.invokeLater(() -> campo(dlg, "btnGuardar", JButton.class).doClick());
        responderEmergente("Contraseña muy corta", false, "Aceptar", "OK");

        // Confirmación distinta
        enEdt(() -> {
            campo(dlg, "txtUsuario", JTextField.class).setText("admin1");
            campo(dlg, "txtPass", JPasswordField.class).setText("Segura123");
            campo(dlg, "txtPassConfirm", JPasswordField.class).setText("Otra12345");
        });
        SwingUtilities.invokeLater(() -> campo(dlg, "btnGuardar", JButton.class).doClick());
        responderEmergente("Error de coincidencia", false, "Aceptar", "OK");

        verify(servicio, never()).completarBootstrap(anyString(), any(char[].class));
        assertThat(campo(dlg, "completado", Boolean.class)).isFalse();
    }

    @Test
    void bootstrapRechazaSiYaExistenUsuariosYExitoMarcaCompletado() throws Exception {
        ServicioBootstrapInicial servicioFail = Mockito.mock(ServicioBootstrapInicial.class);
        doThrow(new IllegalStateException("Ya existen usuarios"))
                .when(servicioFail).completarBootstrap(anyString(), any(char[].class));
        FrmBootstrapInicial dlgFail = crearBootstrap(servicioFail);
        enEdt(() -> {
            campo(dlgFail, "txtUsuario", JTextField.class).setText("admin1");
            campo(dlgFail, "txtPass", JPasswordField.class).setText("Segura123");
            campo(dlgFail, "txtPassConfirm", JPasswordField.class).setText("Segura123");
        });
        SwingUtilities.invokeLater(() -> campo(dlgFail, "btnGuardar", JButton.class).doClick());
        responderEmergenteCualquiera("Ya existen usuarios");
        assertThat(campo(dlgFail, "completado", Boolean.class)).isFalse();

        ServicioBootstrapInicial servicioOk = Mockito.mock(ServicioBootstrapInicial.class);
        FrmBootstrapInicial dlgOk = crearBootstrap(servicioOk);
        enEdt(() -> {
            campo(dlgOk, "txtUsuario", JTextField.class).setText("admin1");
            campo(dlgOk, "txtPass", JPasswordField.class).setText("Segura123");
            campo(dlgOk, "txtPassConfirm", JPasswordField.class).setText("Segura123");
        });
        SwingUtilities.invokeLater(() -> campo(dlgOk, "btnGuardar", JButton.class).doClick());
        responderEmergente("Configuración Completada", false, "Aceptar", "OK");
        esperarCondicionOfallar(() -> campo(dlgOk, "completado", Boolean.class), Duration.ofSeconds(5),
                "bootstrap completado");
        verify(servicioOk).completarBootstrap(Mockito.eq("admin1"), any(char[].class));
    }

    // ---------- helpers ----------

    private FrmBootstrapInicial crearBootstrap(ServicioBootstrapInicial servicio) throws Exception {
        Frame owner = registrar(ejecutarEnEdt(() -> new Frame("owner-bootstrap")));
        return registrar(ejecutarEnEdt(() -> new FrmBootstrapInicial(owner, servicio)));
    }

    private <T> T campo(Object contenedor, String nombreCampo, Class<T> tipo) {
        try {
            Field campo = contenedor.getClass().getDeclaredField(nombreCampo);
            campo.setAccessible(true);
            return tipo.cast(campo.get(contenedor));
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("Sin campo " + nombreCampo + " en " + contenedor.getClass().getSimpleName(), e);
        }
    }

    private Window ventanaEmergente(String titulo) {
        return Arrays.stream(Window.getWindows())
                .filter(v -> v.isShowing() && titulo.equals(titula(v)))
                .findFirst().orElse(null);
    }

    private static String titula(Window v) {
        if (v instanceof Frame f) return f.getTitle();
        if (v instanceof java.awt.Dialog d) return d.getTitle();
        return null;
    }

    private void responderEmergente(String titulo, boolean exacto, String... textosBoton) throws Exception {
        esperarCondicionOfallar(() -> ventanaEmergente(titulo) != null, Duration.ofSeconds(5),
                "aparezca el diálogo '" + titulo + "'");
        JButton boton = ejecutarEnEdt(() -> {
            Window ventana = ventanaEmergente(titulo);
            List<AbstractButton> botones = buscarTodos(ventana, c -> c instanceof AbstractButton).stream()
                    .map(c -> (AbstractButton) c).filter(AbstractButton::isVisible).toList();
            AbstractButton elegido = botones.stream()
                    .filter(b -> Arrays.asList(textosBoton).contains(b.getText()))
                    .findFirst()
                    .orElseGet(() -> exacto
                            ? org.assertj.core.api.Assertions.fail("Sin botón " + Arrays.toString(textosBoton)
                                    + " en '" + titulo + "'")
                            : botones.stream().findFirst().orElseThrow());
            return (JButton) elegido;
        });
        enEdt((Runnable) boton::doClick);
    }

    private void responderEmergenteCualquiera(String textoEsperado) throws Exception {
        esperarCondicionOfallar(() -> Arrays.stream(Window.getWindows())
                .filter(v -> v.isShowing() && v instanceof java.awt.Dialog)
                .anyMatch(v -> buscarTodos(v, c -> c instanceof JLabel).stream()
                        .map(c -> ((JLabel) c).getText())
                        .anyMatch(t -> t != null && t.contains(textoEsperado))),
                Duration.ofSeconds(5), "aparezca diálogo con texto '" + textoEsperado + "'");
        JButton ok = ejecutarEnEdt(() -> {
            Window v = Arrays.stream(Window.getWindows())
                    .filter(w -> w.isShowing() && w instanceof java.awt.Dialog)
                    .filter(w -> buscarTodos(w, c -> c instanceof JLabel).stream()
                            .map(c -> ((JLabel) c).getText())
                            .anyMatch(t -> t != null && t.contains(textoEsperado)))
                    .findFirst().orElseThrow();
            return (JButton) buscarTodos(v, c -> c instanceof AbstractButton).stream()
                    .map(c -> (AbstractButton) c).filter(AbstractButton::isVisible).findFirst().orElseThrow();
        });
        enEdt((Runnable) ok::doClick);
    }
}
