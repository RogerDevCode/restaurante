package Vista;

import com.restaurante.shared.dto.GrupoVarianteDto;
import com.restaurante.shared.dto.GrupoVarianteDto.Seleccion;
import com.restaurante.shared.dto.OpcionVarianteDto;
import java.awt.Component;
import java.awt.Container;
import java.awt.Window;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.AbstractButton;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JRadioButton;
import javax.swing.JTable;
import javax.swing.SwingUtilities;
import javax.swing.table.DefaultTableModel;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DialogoSeleccionVariantesUiTest extends UiTestBase {

    @Test
    void filtraGruposYOpcionesInactivasYOmiteGruposVacios() {
        List<GrupoVarianteDto> brutos = List.of(
                new GrupoVarianteDto(1, 10, "Término", Seleccion.UNICA, 1, true, List.of(
                        new OpcionVarianteDto(11, 1, "Medio", 1, true),
                        new OpcionVarianteDto(12, 1, "Borrado", 2, false))),
                new GrupoVarianteDto(2, 10, "Grupo inactivo", Seleccion.MULTIPLE, 2, false, List.of(
                        new OpcionVarianteDto(21, 2, "Arroz", 1, true))),
                new GrupoVarianteDto(3, 10, "Sin activas", Seleccion.MULTIPLE, 3, true, List.of(
                        new OpcionVarianteDto(31, 3, "Inactiva", 1, false)))
        );

        List<GrupoVarianteDto> activos = DialogoSeleccionVariantes.filtrarGruposYOpcionesActivos(brutos);

        assertThat(activos).hasSize(1);
        assertThat(activos.get(0).nombre()).isEqualTo("Término");
        assertThat(activos.get(0).opciones()).extracting(OpcionVarianteDto::nombre).containsExactly("Medio");
    }

    @Test
    void seleccionaUnicaYMultipleYDevuelveIdsYResumenCompuesto() throws Exception {
        JFrame padre = registrar(ejecutarEnEdt(() -> {
            JFrame f = new JFrame("padre-variantes");
            f.setBounds(100, 100, 300, 200);
            f.setVisible(true);
            return f;
        }));
        List<GrupoVarianteDto> grupos = List.of(
                new GrupoVarianteDto(1, 5, "Término", Seleccion.UNICA, 1, true, List.of(
                        new OpcionVarianteDto(101, 1, "Medio", 1, true),
                        new OpcionVarianteDto(102, 1, "Tres cuartos", 2, true))),
                new GrupoVarianteDto(2, 5, "Acompañamiento", Seleccion.MULTIPLE, 2, true, List.of(
                        new OpcionVarianteDto(201, 2, "Arroz", 1, true),
                        new OpcionVarianteDto(202, 2, "Tajada", 2, true),
                        new OpcionVarianteDto(203, 2, "Ensalada", 3, true)))
        );

        AtomicReference<DialogoSeleccionVariantes.Seleccion> resultado = new AtomicReference<>();
        SwingUtilities.invokeLater(() -> resultado.set(
                DialogoSeleccionVariantes.seleccionar(padre, 5, "Pabellón", id -> grupos, null)));

        JDialog modal = esperarModalPorNombre("dialogoSeleccionVariantes");
        enEdt(() -> {
            buscarPorNombre(modal, "rbVarOpcion_102", JRadioButton.class).setSelected(true);
            buscarPorNombre(modal, "cbVarOpcion_201", JCheckBox.class).setSelected(true);
            buscarPorNombre(modal, "cbVarOpcion_202", JCheckBox.class).setSelected(true);
            buscarPorNombre(modal, "btnAceptarSeleccionVariantes", JButton.class).doClick();
        });

        esperarCondicionOfallar(() -> resultado.get() != null, Duration.ofSeconds(5), "selección confirmada");
        assertThat(resultado.get().idsOpciones()).containsExactlyInAnyOrder(102, 201, 202);
        assertThat(resultado.get().textoResumen()).isEqualTo("Término: Tres cuartos | Acompañamiento: Arroz, Tajada");
    }

    @Test
    void cancelarDialogoDevuelveNull() throws Exception {
        JFrame padre = registrar(ejecutarEnEdt(() -> {
            JFrame f = new JFrame("padre-cancelar");
            f.setBounds(100, 100, 300, 200);
            f.setVisible(true);
            return f;
        }));
        List<GrupoVarianteDto> grupos = List.of(
                new GrupoVarianteDto(1, 5, "Acompañamiento", Seleccion.UNICA, 1, true, List.of(
                        new OpcionVarianteDto(201, 1, "Arroz", 1, true))));

        AtomicReference<Boolean> termino = new AtomicReference<>(false);
        AtomicReference<DialogoSeleccionVariantes.Seleccion> resultado = new AtomicReference<>();
        SwingUtilities.invokeLater(() -> {
            resultado.set(DialogoSeleccionVariantes.seleccionar(padre, 5, "Pollo", id -> grupos, null));
            termino.set(true);
        });

        JDialog modal = esperarModalPorNombre("dialogoSeleccionVariantes");
        enEdt(() -> buscarPorNombre(modal, "btnCancelarSeleccionVariantes", JButton.class).doClick());

        esperarCondicionOfallar(termino::get, Duration.ofSeconds(5), "diálogo cancelado");
        assertThat(resultado.get()).isNull();
    }

    @Test
    void anteErrorDeCargaPermiteReintentarYRecuperarVariantes() throws Exception {
        JFrame padre = registrar(ejecutarEnEdt(() -> {
            JFrame f = new JFrame("padre-reintento");
            f.setBounds(100, 100, 300, 200);
            f.setVisible(true);
            return f;
        }));
        AtomicInteger intentos = new AtomicInteger();
        List<GrupoVarianteDto> grupos = List.of(
                new GrupoVarianteDto(1, 5, "Contorno", Seleccion.UNICA, 1, true, List.of(
                        new OpcionVarianteDto(301, 1, "Papas fritas", 1, true))));

        AtomicReference<DialogoSeleccionVariantes.Seleccion> resultado = new AtomicReference<>();
        SwingUtilities.invokeLater(() -> resultado.set(
                DialogoSeleccionVariantes.seleccionar(padre, 5, "Carne", id -> {
                    if (intentos.incrementAndGet() == 1) {
                        throw new RuntimeException("Timeout simulado");
                    }
                    return grupos;
                }, msg -> { })));

        // Primer intento falla → aparece JOptionPane con botón "Reintentar"
        JDialog alerta = esperarDialogoConBoton("Reintentar");
        enEdt(() -> buscarBotonPorTexto(alerta, "Reintentar").doClick());

        // Segundo intento tiene éxito → aparece diálogo de variantes
        JDialog modal = esperarModalPorNombre("dialogoSeleccionVariantes");
        enEdt(() -> buscarPorNombre(modal, "btnAceptarSeleccionVariantes", JButton.class).doClick());

        esperarCondicionOfallar(() -> resultado.get() != null, Duration.ofSeconds(5), "selección tras reintento");
        assertThat(intentos.get()).isEqualTo(2);
        assertThat(resultado.get().idsOpciones()).containsExactly(301);
        assertThat(resultado.get().textoResumen()).isEqualTo("Contorno: Papas fritas");
    }

    @Test
    void utilidadesYRendererMuestranVariantesSinAlterarModelo() {
        assertThat(DialogoSeleccionVariantes.unirIds(List.of(10, 20, 30))).isEqualTo("10,20,30");
        assertThat(DialogoSeleccionVariantes.parsearIds("10, 20, abc, -1, 30")).containsExactly(10, 20, 30);
        assertThat(DialogoSeleccionVariantes.formatearNombreConVariantes("Pabellón", "Contorno: Arroz"))
                .isEqualTo("Pabellón (Contorno: Arroz)");

        DefaultTableModel modelo = new DefaultTableModel(new Object[]{"Plato", "Var"}, 0);
        modelo.addRow(new Object[]{"Pabellón", "Contorno: Arroz"});
        JTable tabla = new JTable(modelo);
        var renderer = DialogoSeleccionVariantes.crearRendererColumnaPlato(f -> String.valueOf(modelo.getValueAt(f, 1)));
        Component comp = renderer.getTableCellRendererComponent(tabla, "Pabellón", false, false, 0, 0);
        assertThat(comp).isInstanceOf(JLabel.class);
        assertThat(((JLabel) comp).getText()).isEqualTo("Pabellón (Contorno: Arroz)");
        assertThat(((JLabel) comp).getToolTipText()).isEqualTo("Pabellón (Contorno: Arroz)");
    }

    private JDialog esperarModalPorNombre(String nombre) throws Exception {
        AtomicReference<JDialog> encontrado = new AtomicReference<>();
        esperarCondicionOfallar(() -> {
            for (Window w : Window.getWindows()) {
                if (w instanceof JDialog d && d.isShowing() && nombre.equals(d.getName())) {
                    encontrado.set(d);
                    return true;
                }
            }
            return false;
        }, Duration.ofSeconds(5), "diálogo modal " + nombre);
        return encontrado.get();
    }

    private JDialog esperarDialogoConBoton(String textoBoton) throws Exception {
        AtomicReference<JDialog> encontrado = new AtomicReference<>();
        esperarCondicionOfallar(() -> {
            for (Window w : Window.getWindows()) {
                if (w instanceof JDialog d && d.isShowing() && buscarBotonPorTexto(d, textoBoton) != null) {
                    encontrado.set(d);
                    return true;
                }
            }
            return false;
        }, Duration.ofSeconds(5), "diálogo con botón " + textoBoton);
        return encontrado.get();
    }

    private static <T extends Component> T buscarPorNombre(Container raiz, String nombre, Class<T> tipo) {
        T hallado = buscarPorNombreOpcional(raiz, nombre, tipo);
        if (hallado == null) {
            throw new AssertionError("No se encontró componente '" + nombre + "'");
        }
        return hallado;
    }

    private static <T extends Component> T buscarPorNombreOpcional(Container raiz, String nombre, Class<T> tipo) {
        for (Component c : raiz.getComponents()) {
            if (nombre.equals(c.getName()) && tipo.isInstance(c)) {
                return tipo.cast(c);
            }
            if (c instanceof Container sub) {
                T hallado = buscarPorNombreOpcional(sub, nombre, tipo);
                if (hallado != null) return hallado;
            }
        }
        return null;
    }

    private static AbstractButton buscarBotonPorTexto(Container raiz, String texto) {
        for (Component c : raiz.getComponents()) {
            if (c instanceof AbstractButton b && texto.equals(b.getText())) {
                return b;
            }
            if (c instanceof Container sub) {
                AbstractButton hallado = buscarBotonPorTexto(sub, texto);
                if (hallado != null) return hallado;
            }
        }
        return null;
    }
}
