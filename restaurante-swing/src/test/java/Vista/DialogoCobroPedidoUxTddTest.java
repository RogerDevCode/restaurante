package Vista;

import Modelo.ClienteRepositorio;
import org.junit.jupiter.api.Test;

import java.awt.GraphicsEnvironment;
import java.io.IOException;
import java.lang.reflect.Constructor;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertTrue;

class DialogoCobroPedidoUxTddTest {

    @Test
    void dialogoCobroExponeConstructorDeDoceParametrosConClienteRepositorio() {
        // Headless-safe: inspecciona contrato de constructores sin instanciar JDialog en entornos sin display.
        boolean headless = GraphicsEnvironment.isHeadless();
        Constructor<?>[] constructores = DialogoCobroPedido.class.getConstructors();

        boolean existe = Arrays.stream(constructores)
                .anyMatch(c -> c.getParameterCount() == 12
                        && Arrays.asList(c.getParameterTypes()).contains(ClienteRepositorio.class));

        assertTrue(existe,
                "DialogoCobroPedido debe exponer un constructor público de 12 parámetros con Modelo.ClienteRepositorio"
                        + " (headless=" + headless + ")");
    }

    @Test
    void dialogoCobroContieneControlesRapidosYAtajoF10() throws IOException {
        String fuente = leerFuente("src/Vista/DialogoCobroPedido.java");

        assertTrue(fuente.contains("btnBilleteFijo5") || (fuente.contains("\"btnBilleteFijo\"") && fuente.contains("{5, 10, 20, 50, 100}")),
                "Falta btnBilleteFijo5 en DialogoCobroPedido.java");
        assertTrue(fuente.contains("btnBilleteFijo100") || (fuente.contains("\"btnBilleteFijo\"") && fuente.contains("{5, 10, 20, 50, 100}")),
                "Falta btnBilleteFijo100 en DialogoCobroPedido.java");
        assertTrue(fuente.contains("btnPrellenarSaldo"), "Falta btnPrellenarSaldo en DialogoCobroPedido.java");
        assertTrue(fuente.contains("btnCobroClienteDefecto"), "Falta btnCobroClienteDefecto en DialogoCobroPedido.java");
        assertTrue(fuente.contains("KeyEvent.VK_F10"), "Falta KeyEvent.VK_F10 en DialogoCobroPedido.java");
    }

    @Test
    void panelAtencionMesasContieneDialogoAtajosYFocoEnBuscador() throws IOException {
        String fuente = leerFuente("src/Vista/PanelAtencionMesasSplit.java");

        assertTrue(fuente.contains("DialogoAtajosTeclado"),
                "Falta DialogoAtajosTeclado en PanelAtencionMesasSplit.java");
        assertTrue(fuente.contains("txtBuscarPlato.requestFocusInWindow()"),
                "Falta txtBuscarPlato.requestFocusInWindow() en PanelAtencionMesasSplit.java");
    }

    @Test
    void desgloseDePagosNoSeColapsaEnTamanoPorDefecto() throws IOException {
        String fuente = leerFuente("src/Vista/DialogoCobroPedido.java");

        assertTrue(fuente.contains("scrollLineas.setMinimumSize(new Dimension(380, 118))"),
                "El scroll de desglose debe tener alto mínimo para no colapsarse a ~0px");
        assertTrue(fuente.contains("Math.min(672, Math.max(360, pantalla.height - 16))"),
                "El diálogo debe abrir con alto suficiente para totales + desglose, limitado a la pantalla");
        assertTrue(fuente.contains("Math.min(1180, pantalla.width - 16)"),
                "El tamaño por defecto debe limitarse al área útil de la pantalla");
        assertTrue(fuente.contains("scrollRectToVisible"),
                "La línea recién aplicada debe quedar visible en el desglose");
        assertTrue(fuente.contains("VERTICAL_SCROLLBAR_AS_NEEDED"),
                "La barra del desglose solo debe aparecer si falta espacio");
    }

    private static String leerFuente(String rutaRelativa) throws IOException {
        Path directa = Path.of(rutaRelativa);
        if (Files.exists(directa)) {
            return Files.readString(directa, StandardCharsets.UTF_8);
        }
        Path desdeSubmodulo = Path.of("..", rutaRelativa);
        return Files.readString(desdeSubmodulo, StandardCharsets.UTF_8);
    }
}
