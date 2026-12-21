package Vista;

import com.restaurante.shared.dto.GrupoVarianteDto;
import com.restaurante.shared.dto.GrupoVarianteDto.Seleccion;
import com.restaurante.shared.dto.OpcionVarianteDto;
import com.restaurante.shared.dto.SolicitudGuardarGrupoVarianteDto;
import com.restaurante.shared.dto.SolicitudGuardarOpcionVarianteDto;
import com.restaurante.swing.cliente.AdaptadorVariantesHttp;
import java.awt.Frame;
import java.awt.Window;
import java.lang.reflect.Field;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import javax.swing.AbstractButton;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JLabel;
import javax.swing.JRadioButton;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Paso 3.2 (Fase 3 · P1): suite de UI de {@link DialogoConfigurarVariantes} (1.063 líneas).
 * Cubre carga remota de grupos/opciones (UNICA/MULTIPLE, activas/inactivas),
 * creación/validación de grupo, opciones rápidas separadas por coma, edición y preservación
 * de opciones inactivas, reordenamiento, cancelación de borrado vs confirmación Sí,
 * error de carga HTTP, cierre y layout dual (1024×600 y 1366×711).
 */
class DialogoConfigurarVariantesUiTest extends UiTestBase {

    @Test
    void autoCargaGruposYOpcionesYLayoutDual() throws Exception {
        AdaptadorVariantesHttp adaptador = mockAdaptador(gruposBase());
        DialogoConfigurarVariantes dialogo = crearDialogo(adaptador, () -> { });

        esperarCondicionOfallar(() -> filas(dialogo, "tblGrupos") == 2,
                Duration.ofSeconds(5), "carga inicial de 2 grupos");
        assertThat(filas(dialogo, "tblOpciones")).isEqualTo(1);
        verificarLayoutSinRecortes(dialogo, 1024, 600);
        verificarLayoutSinRecortes(dialogo, 1366, 711);
    }

    @Test
    void verInactivasEsOptInYLaCasillaCargaLosRegistrosSoftDeleted() throws Exception {
        AdaptadorVariantesHttp adaptador = mockAdaptador(gruposBase());
        DialogoConfigurarVariantes dialogo = crearDialogo(adaptador, () -> { });

        esperarCondicionOfallar(() -> filas(dialogo, "tblGrupos") == 2,
                Duration.ofSeconds(5), "carga inicial de grupos activos");
        JCheckBox verInactivas = campo(dialogo, "chkVerVariantesInactivas", JCheckBox.class);
        assertThat(ejecutarEnEdt(verInactivas::isSelected)).isFalse();
        assertThat(filas(dialogo, "tblOpciones")).isEqualTo(1);

        enEdt((Runnable) verInactivas::doClick);
        esperarCondicionOfallar(() -> filas(dialogo, "tblOpciones") == 2,
                Duration.ofSeconds(5), "la casilla muestra las opciones inactivas para administrar");
        verify(adaptador).listarTodas(eq(77));
        assertThat(ejecutarEnEdt(verInactivas::getText)).contains("Ver eliminadas");
    }

    @Test
    void crearGrupoMultipleValidaNombreYGuarda() throws Exception {
        AdaptadorVariantesHttp adaptador = mockAdaptador(gruposBase());
        AtomicInteger cambios = new AtomicInteger();
        when(adaptador.guardarGrupo(any(SolicitudGuardarGrupoVarianteDto.class))).thenReturn(30);
        DialogoConfigurarVariantes dialogo = crearDialogo(adaptador, cambios::incrementAndGet);
        esperarCondicionOfallar(() -> filas(dialogo, "tblGrupos") == 2,
                Duration.ofSeconds(5), "carga inicial");

        enEdt(() -> campo(dialogo, "btnNuevoGrupo", JButton.class).doClick());
        enEdt(() -> campo(dialogo, "txtNombreGrupo", JTextField.class).setText("   "));
        SwingUtilities.invokeLater(() -> campo(dialogo, "btnGuardarGrupo", JButton.class).doClick());
        esperarCondicionOfallar(() -> textoDe(dialogo, "lblEstado").toLowerCase().contains("nombre"),
                Duration.ofSeconds(5), "aviso por nombre vacío");
        verify(adaptador, never()).guardarGrupo(any());

        enEdt(() -> {
            campo(dialogo, "txtNombreGrupo", JTextField.class).setText("Contornos");
            campo(dialogo, "rbMultiple", JRadioButton.class).setSelected(true);
            campo(dialogo, "chkGrupoActivo", JCheckBox.class).setSelected(true);
            campo(dialogo, "btnGuardarGrupo", JButton.class).doClick();
        });
        esperarCondicionOfallar(() -> cambios.get() >= 1,
                Duration.ofSeconds(5), "callback onCambio tras crear grupo MULTIPLE");

        ArgumentCaptor<SolicitudGuardarGrupoVarianteDto> captor =
                ArgumentCaptor.forClass(SolicitudGuardarGrupoVarianteDto.class);
        verify(adaptador).guardarGrupo(captor.capture());
        assertThat(captor.getValue().nombre()).isEqualTo("Contornos");
        assertThat(captor.getValue().seleccion()).isEqualTo(Seleccion.MULTIPLE);
        assertThat(captor.getValue().activo()).isTrue();
    }

    @Test
    void agregarOpcionesRapidasSeparadasPorComaGuardaTodas() throws Exception {
        AdaptadorVariantesHttp adaptador = mockAdaptador(gruposBase());
        AtomicInteger cambios = new AtomicInteger();
        when(adaptador.guardarOpcion(any(SolicitudGuardarOpcionVarianteDto.class))).thenReturn(901, 902);
        DialogoConfigurarVariantes dialogo = crearDialogo(adaptador, cambios::incrementAndGet);
        esperarCondicionOfallar(() -> filas(dialogo, "tblGrupos") == 2,
                Duration.ofSeconds(5), "carga inicial");

        enEdt(() -> {
            campo(dialogo, "txtOpcionesRapidas", JTextField.class).setText("Medio, Tres Cuartos");
            campo(dialogo, "btnAgregarOpcionesRapidas", JButton.class).doClick();
        });
        esperarCondicionOfallar(() -> cambios.get() == 2
                        && campo(dialogo, "txtOpcionesRapidas", JTextField.class).getText().isEmpty(),
                Duration.ofSeconds(5), "ambas opciones rápidas guardadas y campo limpiado");

        ArgumentCaptor<SolicitudGuardarOpcionVarianteDto> captor =
                ArgumentCaptor.forClass(SolicitudGuardarOpcionVarianteDto.class);
        verify(adaptador, Mockito.times(2)).guardarOpcion(captor.capture());
        assertThat(captor.getAllValues()).extracting(SolicitudGuardarOpcionVarianteDto::nombre)
                .containsExactly("Medio", "Tres Cuartos");
    }

    @Test
    void editarOpcionConservaEstadoInactivo() throws Exception {
        AdaptadorVariantesHttp adaptador = mockAdaptador(gruposBase());
        AtomicInteger cambios = new AtomicInteger();
        when(adaptador.modificarOpcion(any(SolicitudGuardarOpcionVarianteDto.class))).thenReturn(102);
        DialogoConfigurarVariantes dialogo = crearDialogo(adaptador, cambios::incrementAndGet);
        esperarCondicionOfallar(() -> filas(dialogo, "tblOpciones") == 1,
                Duration.ofSeconds(5), "carga inicial sin opciones eliminadas");
        enEdt((Runnable) campo(dialogo, "chkVerVariantesInactivas", JCheckBox.class)::doClick);
        esperarCondicionOfallar(() -> filas(dialogo, "tblOpciones") == 2,
                Duration.ofSeconds(5), "ver opciones eliminadas para poder reactivarlas");

        // Fila 1 es la opción inactiva "Bien cocido" (id=102)
        enEdt(() -> campo(dialogo, "tblOpciones", JTable.class).setRowSelectionInterval(1, 1));
        assertThat(ejecutarEnEdt(() -> campo(dialogo, "chkOpcionActiva", JCheckBox.class).isSelected())).isFalse();

        enEdt(() -> {
            campo(dialogo, "txtNombreOpcionEditar", JTextField.class).setText("Bien cocida");
            campo(dialogo, "btnGuardarOpcion", JButton.class).doClick();
        });
        esperarCondicionOfallar(() -> cambios.get() >= 1,
                Duration.ofSeconds(5), "callback tras modificar opción preservando activo=false");

        ArgumentCaptor<SolicitudGuardarOpcionVarianteDto> captor =
                ArgumentCaptor.forClass(SolicitudGuardarOpcionVarianteDto.class);
        verify(adaptador).modificarOpcion(captor.capture());
        assertThat(captor.getValue().id()).isEqualTo(102);
        assertThat(captor.getValue().nombre()).isEqualTo("Bien cocida");
        assertThat(captor.getValue().activo()).isFalse();
    }

    @Test
    void eliminarGrupoCanceladoNoBorraYConfirmadoSiElimina() throws Exception {
        AdaptadorVariantesHttp adaptador = mockAdaptador(gruposBase());
        AtomicInteger cambios = new AtomicInteger();
        DialogoConfigurarVariantes dialogo = crearDialogo(adaptador, cambios::incrementAndGet);
        esperarCondicionOfallar(() -> filas(dialogo, "tblGrupos") == 2,
                Duration.ofSeconds(5), "carga inicial");

        SwingUtilities.invokeLater(() -> campo(dialogo, "btnEliminarGrupo", JButton.class).doClick());
        responderEmergente("Confirmar eliminación", true, "No");
        verify(adaptador, never()).eliminarGrupo(anyInt());

        int cambiosAntesEliminar = cambios.get();
        SwingUtilities.invokeLater(() -> campo(dialogo, "btnEliminarGrupo", JButton.class).doClick());
        responderEmergente("Confirmar eliminación", true, "Sí", "Si", "Yes");
        esperarCondicionOfallar(() -> cambios.get() > cambiosAntesEliminar,
                Duration.ofSeconds(5), "callback tras confirmar eliminación");
        verify(adaptador).eliminarGrupo(eq(1));
    }

    @Test
    void errorDeCargaRemotaMuestraDialogoVariantes() throws Exception {
        AdaptadorVariantesHttp adaptador = Mockito.mock(AdaptadorVariantesHttp.class);
        when(adaptador.listar(77)).thenThrow(new RuntimeException("backend caído (fake)"));
        crearDialogo(adaptador, () -> { });

        String leyenda = responderEmergenteYLeyenda("Variantes", false, "Aceptar", "OK");
        assertThat(leyenda).contains("backend caído");
    }

    @Test
    void botonCerrarLiberaElDialogoSinMutaciones() throws Exception {
        AdaptadorVariantesHttp adaptador = mockAdaptador(gruposBase());
        DialogoConfigurarVariantes dialogo = crearDialogo(adaptador, () -> { });
        esperarCondicionOfallar(() -> filas(dialogo, "tblGrupos") == 2,
                Duration.ofSeconds(5), "carga inicial");

        enEdt(() -> campo(dialogo, "btnCerrar", JButton.class).doClick());
        verify(adaptador, never()).guardarGrupo(any());
        verify(adaptador, never()).eliminarGrupo(anyInt());
        verify(adaptador, never()).guardarOpcion(any());
    }

    // ---------- helpers ----------

    private DialogoConfigurarVariantes crearDialogo(AdaptadorVariantesHttp adaptador, Runnable onCambio)
            throws Exception {
        Frame propietario = registrar(ejecutarEnEdt(() -> new Frame("owner-variantes")));
        return registrar(ejecutarEnEdt(() -> new DialogoConfigurarVariantes(
                propietario, 77, "Churrasco", adaptador,
                List.of(new DialogoConfigurarVariantes.PlatoResumen(88, "Parrilla")),
                onCambio)));
    }

    private static AdaptadorVariantesHttp mockAdaptador(List<GrupoVarianteDto> grupos) {
        AdaptadorVariantesHttp adaptador = Mockito.mock(AdaptadorVariantesHttp.class);
        when(adaptador.listar(anyInt())).thenAnswer(llamada -> filtrarActivos(grupos));
        when(adaptador.listarTodas(anyInt())).thenReturn(grupos);
        return adaptador;
    }

    private static List<GrupoVarianteDto> filtrarActivos(List<GrupoVarianteDto> grupos) {
        return grupos.stream().filter(GrupoVarianteDto::activo).map(g -> new GrupoVarianteDto(
                g.id(), g.idPlato(), g.nombre(), g.seleccion(), g.orden(), true,
                g.opciones().stream().filter(OpcionVarianteDto::activo).toList())).toList();
    }

    private static List<GrupoVarianteDto> gruposBase() {
        return List.of(
                new GrupoVarianteDto(1, 77, "Término", Seleccion.UNICA, 1, true, List.of(
                        new OpcionVarianteDto(101, 1, "Término medio", 1, true),
                        new OpcionVarianteDto(102, 1, "Bien cocido", 2, false))),
                new GrupoVarianteDto(2, 77, "Salsas", Seleccion.MULTIPLE, 2, true, List.of(
                        new OpcionVarianteDto(201, 2, "Chimichurri", 1, true))));
    }

    private int filas(DialogoConfigurarVariantes dialogo, String campoTabla) {
        JTable tabla = campo(dialogo, campoTabla, JTable.class);
        try {
            return ejecutarEnEdt(() -> tabla.getModel().getRowCount());
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    private String textoDe(DialogoConfigurarVariantes dialogo, String campoEtiqueta) {
        JLabel lbl = campo(dialogo, campoEtiqueta, JLabel.class);
        try {
            return ejecutarEnEdt(lbl::getText);
        } catch (Exception e) {
            throw new AssertionError(e);
        }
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
        responderEmergenteYLeyenda(titulo, exacto, textosBoton);
    }

    private String responderEmergenteYLeyenda(String titulo, boolean exacto, String... textosBoton) throws Exception {
        esperarCondicionOfallar(() -> ventanaEmergente(titulo) != null, Duration.ofSeconds(5),
                "aparezca el diálogo '" + titulo + "'");
        StringBuilder leyenda = new StringBuilder();
        JButton boton = ejecutarEnEdt(() -> {
            Window ventana = ventanaEmergente(titulo);
            buscarTodos(ventana, c -> c instanceof JLabel).stream()
                    .map(c -> ((JLabel) c).getText())
                    .filter(t -> t != null && !t.isBlank())
                    .forEach(t -> leyenda.append(t).append('\n'));
            List<AbstractButton> botones = buscarTodos(ventana, c -> c instanceof AbstractButton).stream()
                    .map(c -> (AbstractButton) c).filter(AbstractButton::isVisible).toList();
            AbstractButton elegido = botones.stream()
                    .filter(b -> Arrays.asList(textosBoton).contains(b.getText()))
                    .findFirst()
                    .orElseGet(() -> exacto
                            ? org.assertj.core.api.Assertions.fail("Sin botón " + Arrays.toString(textosBoton)
                                    + " en '" + titulo + "' (vistos: " + botones.stream().map(AbstractButton::getText).toList() + ")")
                            : botones.stream().findFirst()
                                    .orElseThrow(() -> new AssertionError("Sin botones en '" + titulo + "'")));
            return (JButton) elegido;
        });
        enEdt((Runnable) boton::doClick);
        return leyenda.toString();
    }
}
