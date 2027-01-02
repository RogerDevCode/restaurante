package Vista;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Lint estructural anti-solapes (solo tests): ningun archivo nuevo de
 * {@code src/Vista} puede nacer con layout absoluto/nulo ni marcar textos como
 * truncados intencionales. Los topes por archivo son la deuda actual medida
 * (2027-01-02): solo pueden bajar al migrar cada panel a MigLayout; subirlos
 * exige justificar la excepcion en este mapa.
 *
 * <p>Allowlist permanente (motivo): {@code EscalaTexto} (escalador de los
 * paneles legados), {@code WrapLayout} y el layout de grilla de
 * {@code PanelAtencionMesasSplit} (layout managers internos que asignan
 * bounds por contrato) y {@code ToastNotificacion} (overlay flotante).</p>
 */
class LayoutProhibidoStaticTest {

    private static final Pattern ABS_CREACION =
            Pattern.compile("new\\s+org\\.netbeans\\.lib\\.AbsoluteLayout\\s*\\(");
    private static final Pattern SET_LAYOUT_NULL = Pattern.compile("setLayout\\s*\\(\\s*null\\s*\\)");
    private static final Pattern PANEL_NULL = Pattern.compile("JPanel\\s*\\(\\s*null\\s*\\)");
    private static final Pattern SET_BOUNDS = Pattern.compile("\\.setBounds\\s*\\(");
    private static final Pattern MARCAR_TRUNCADO = Pattern.compile("marcarTruncadoIntencional");

    /** Topes actuales por archivo; cualquier archivo no listado tiene tope 0. */
    private static final Map<String, Integer> TOPE_ABS_CREACION = Map.of(
            "FrmLogin.java", 2,
            "Sistema.java", 10);
    private static final Map<String, Integer> TOPE_SET_LAYOUT_NULL = Map.of(
            "Sistema.java", 3);
    private static final Map<String, Integer> TOPE_SET_BOUNDS = Map.of(
            "EscalaTexto.java", 1,
            "PanelAtencionMesasSplit.java", 1,
            "Sistema.java", 35,
            "ToastNotificacion.java", 1,
            "WrapLayout.java", 1);
    private static final Map<String, Integer> TOPE_MARCAR_TRUNCADO = Map.of(
            "AjusteTextoUi.java", 1,
            "DialogoAutorizacionSupervisor.java", 1,
            "DialogoCobroPedido.java", 4,
            "DialogoConfigurarVariantes.java", 1,
            "DialogoInventario.java", 1,
            "DialogoVentaDirecta.java", 1,
            "FrmLogin.java", 2,
            "Sistema.java", 6);

    @Test
    void ningunPanelNuevoNaceConLayoutAbsolutoONulo() throws IOException {
        Path vista = directorioVista();
        try (Stream<Path> archivos = Files.list(vista)) {
            for (Path archivo : archivos.filter(p -> p.getFileName().toString().endsWith(".java")).toList()) {
                String nombre = archivo.getFileName().toString();
                String texto = Files.readString(archivo);
                assertThat(contar(texto, ABS_CREACION))
                        .as("%s: AbsoluteLayout creados (tope %d; migra a MigLayout)", nombre,
                                TOPE_ABS_CREACION.getOrDefault(nombre, 0))
                        .isLessThanOrEqualTo(TOPE_ABS_CREACION.getOrDefault(nombre, 0));
                assertThat(contar(texto, SET_LAYOUT_NULL))
                        .as("%s: setLayout(null) (tope %d)", nombre,
                                TOPE_SET_LAYOUT_NULL.getOrDefault(nombre, 0))
                        .isLessThanOrEqualTo(TOPE_SET_LAYOUT_NULL.getOrDefault(nombre, 0));
                assertThat(contar(texto, PANEL_NULL))
                        .as("%s: JPanel(null) prohibido siempre; usa MigLayout", nombre)
                        .isZero();
            }
        }
    }

    @Test
    void setBoundsNoCreceFueraDeLaAllowlist() throws IOException {
        Path vista = directorioVista();
        try (Stream<Path> archivos = Files.list(vista)) {
            for (Path archivo : archivos.filter(p -> p.getFileName().toString().endsWith(".java")).toList()) {
                String nombre = archivo.getFileName().toString();
                String texto = Files.readString(archivo);
                assertThat(contar(texto, SET_BOUNDS))
                        .as("%s: setBounds (tope %d; asigna el layout, no el panel)", nombre,
                                TOPE_SET_BOUNDS.getOrDefault(nombre, 0))
                        .isLessThanOrEqualTo(TOPE_SET_BOUNDS.getOrDefault(nombre, 0));
            }
        }
    }

    @Test
    void marcasDeTruncadoIntencionalNoCrecenSinRegistro() throws IOException {
        Path vista = directorioVista();
        try (Stream<Path> archivos = Files.list(vista)) {
            for (Path archivo : archivos.filter(p -> p.getFileName().toString().endsWith(".java")).toList()) {
                String nombre = archivo.getFileName().toString();
                String texto = Files.readString(archivo);
                assertThat(contar(texto, MARCAR_TRUNCADO))
                        .as("%s: marcarTruncadoIntencional (tope %d; apaga el detector)", nombre,
                                TOPE_MARCAR_TRUNCADO.getOrDefault(nombre, 0))
                        .isLessThanOrEqualTo(TOPE_MARCAR_TRUNCADO.getOrDefault(nombre, 0));
            }
        }
    }

    private static int contar(String texto, Pattern patron) {
        int n = 0;
        var m = patron.matcher(texto);
        while (m.find()) n++;
        return n;
    }

    private static Path directorioVista() {
        Path actual = Path.of(System.getProperty("user.dir")).toAbsolutePath();
        for (Path p = actual; p != null; p = p.getParent()) {
            Path candidato = p.resolve("src/Vista");
            if (Files.isDirectory(candidato) && Files.exists(candidato.resolve("Sistema.java"))) {
                return candidato;
            }
        }
        throw new AssertionError("No se encontro src/Vista desde " + actual);
    }
}
