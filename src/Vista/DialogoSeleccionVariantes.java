package Vista;

import Modelo.Platos;
import Modelo.VariantesPlatoDao;
import com.restaurante.shared.dto.GrupoVarianteDto;
import com.restaurante.shared.dto.OpcionVarianteDto;
import com.restaurante.shared.variantes.CompositorVariantesPlato;
import com.restaurante.swing.cliente.AdaptadorVariantesHttp;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dialog;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Window;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.border.TitledBorder;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.TableCellRenderer;

/**
 * Diálogo reutilizable de selección de variantes/acompañamientos de un plato
 * para todas las pantallas de toma de pedido (Split, Atención Directa, Pedido Normal,
 * Pedido Rápido y Favoritos F4).
 */
public final class DialogoSeleccionVariantes {

    /**
     * Resultado de la selección de variantes.
     * {@code idsOpciones} contiene los IDs elegidos (vacío si el plato no tiene variantes
     * o si el usuario no marcó ninguna opción múltiple) y {@code textoResumen} contiene
     * la composición exacta ({@link CompositorVariantesPlato}).
     */
    public record Seleccion(List<Integer> idsOpciones, String textoResumen) {
        public Seleccion {
            idsOpciones = idsOpciones == null ? List.of() : List.copyOf(idsOpciones);
            textoResumen = textoResumen == null ? "" : textoResumen.trim();
        }

        public static Seleccion vacia() {
            return new Seleccion(List.of(), "");
        }

        public String idsComoTexto() {
            return unirIds(idsOpciones);
        }
    }

    /** Proveedor testeable de grupos activos por plato (HTTP remoto o DAO local). */
    @FunctionalInterface
    public interface CargadorVariantes {
        List<GrupoVarianteDto> cargar(int idPlato);
    }

    private DialogoSeleccionVariantes() {
    }

    /**
     * Filtra grupos y opciones inactivas y omite grupos que no tengan ninguna opción activa.
     */
    public static List<GrupoVarianteDto> filtrarGruposYOpcionesActivos(List<GrupoVarianteDto> brutos) {
        if (brutos == null || brutos.isEmpty()) {
            return List.of();
        }
        List<GrupoVarianteDto> activos = new ArrayList<>();
        for (GrupoVarianteDto g : brutos) {
            if (g == null || !g.activo() || g.opciones() == null) {
                continue;
            }
            List<OpcionVarianteDto> opsActivas = g.opciones().stream()
                    .filter(op -> op != null && op.activo())
                    .toList();
            if (!opsActivas.isEmpty()) {
                activos.add(new GrupoVarianteDto(
                        g.id(), g.idPlato(), g.nombre(), g.seleccion(), g.orden(), true, opsActivas));
            }
        }
        return List.copyOf(activos);
    }

    /**
     * Carga las variantes activas del plato (remoto HTTP si {@code adaptador != null} o DAO local)
     * y muestra el diálogo de selección si el plato tiene variantes activas.
     *
     * @return {@link Seleccion} (vacía si el plato no tiene variantes activas), o {@code null} si el usuario cancela.
     */
    public static Seleccion seleccionar(
            Component padre,
            int idPlato,
            Platos platoObj,
            AdaptadorVariantesHttp adaptador,
            java.util.function.Consumer<String> notificarAviso) {
        String nombrePlato = platoObj != null && platoObj.getNombre() != null && !platoObj.getNombre().isBlank()
                ? platoObj.getNombre()
                : ("Plato #" + idPlato);
        CargadorVariantes cargador = adaptador != null
                ? adaptador::listar
                : (id -> new VariantesPlatoDao().listarActivosPorPlato(id));
        return seleccionar(padre, idPlato, nombrePlato, cargador, notificarAviso);
    }

    /**
     * Variante con {@link CargadorVariantes} inyectable (facilita pruebas unitarias/UI sin BD).
     */
    public static Seleccion seleccionar(
            Component padre,
            int idPlato,
            String nombrePlato,
            CargadorVariantes cargador,
            java.util.function.Consumer<String> notificarAviso) {
        if (idPlato <= 0 || cargador == null) {
            return Seleccion.vacia();
        }
        List<GrupoVarianteDto> grupos = cargarConReintento(padre, idPlato, nombrePlato, cargador, notificarAviso);
        if (grupos == null) {
            return null; // Usuario canceló tras error
        }
        if (grupos.isEmpty()) {
            return Seleccion.vacia();
        }
        return mostrarModal(padre, nombrePlato, grupos);
    }

    private static List<GrupoVarianteDto> cargarConReintento(
            Component padre,
            int idPlato,
            String nombrePlato,
            CargadorVariantes cargador,
            java.util.function.Consumer<String> notificarAviso) {
        while (true) {
            try {
                return filtrarGruposYOpcionesActivos(cargador.cargar(idPlato));
            } catch (Exception ex) {
                String detalle = ex.getMessage() != null && !ex.getMessage().isBlank()
                        ? ex.getMessage()
                        : ex.getClass().getSimpleName();
                if (notificarAviso != null) {
                    notificarAviso.accept("No se pudieron cargar las variantes: " + detalle);
                }
                Object[] opciones = {"Reintentar", "Agregar sin variantes", "Cancelar"};
                int eleccion = JOptionPane.showOptionDialog(
                        padre,
                        "No se pudieron consultar las variantes/acompañamientos de \"" + nombrePlato + "\":\n"
                                + detalle + "\n\n¿Cómo desea continuar?",
                        "Error al consultar variantes",
                        JOptionPane.YES_NO_CANCEL_OPTION,
                        JOptionPane.WARNING_MESSAGE,
                        null,
                        opciones,
                        opciones[0]);
                if (eleccion == 0) {
                    continue; // Reintentar
                }
                if (eleccion == 1) {
                    return List.of(); // Agregar sin variantes explícitamente
                }
                return null; // Cancelar o cerrar diálogo
            }
        }
    }

    /**
     * Muestra el diálogo modal de selección para una lista ya cargada de grupos activos.
     */
    public static Seleccion mostrarModal(Component padre, String nombrePlato, List<GrupoVarianteDto> grupos) {
        if (grupos == null || grupos.isEmpty()) {
            return Seleccion.vacia();
        }
        String tituloPlato = nombrePlato != null && !nombrePlato.isBlank() ? nombrePlato : "Plato";

        JPanel panelContenido = new JPanel();
        panelContenido.setName("pnlContenidoSeleccionVariantes");
        panelContenido.setLayout(new BoxLayout(panelContenido, BoxLayout.Y_AXIS));
        panelContenido.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
        panelContenido.setBackground(new Color(248, 250, 252));

        JLabel lblTitulo = new JLabel("Seleccione las variantes / acompañamientos para: " + tituloPlato);
        lblTitulo.setFont(new Font("Segoe UI", Font.BOLD, EscalaTexto.tamano(14)));
        lblTitulo.setForeground(new Color(15, 23, 42));
        lblTitulo.setAlignmentX(Component.LEFT_ALIGNMENT);
        panelContenido.add(lblTitulo);
        panelContenido.add(Box.createVerticalStrut(10));

        Map<Integer, JComponent> selectoresPorGrupo = new LinkedHashMap<>();
        Map<Integer, GrupoVarianteDto> grupoPorId = new LinkedHashMap<>();

        for (GrupoVarianteDto grupo : grupos) {
            List<OpcionVarianteDto> opciones = grupo.opciones();
            if (opciones == null || opciones.isEmpty()) {
                continue;
            }
            grupoPorId.put(grupo.id(), grupo);

            JPanel panelGrupo = new JPanel();
            panelGrupo.setLayout(new BoxLayout(panelGrupo, BoxLayout.Y_AXIS));
            panelGrupo.setBackground(Color.WHITE);
            String sufijoTipo = grupo.seleccion() == GrupoVarianteDto.Seleccion.UNICA
                    ? " (selección única — elija 1)"
                    : " (selección múltiple — puede marcar varias)";
            panelGrupo.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createTitledBorder(
                            BorderFactory.createLineBorder(new Color(180, 195, 210)),
                            grupo.nombre() + sufijoTipo,
                            TitledBorder.LEFT, TitledBorder.TOP,
                            new Font("Segoe UI", Font.BOLD, EscalaTexto.tamano(12)),
                            new Color(15, 118, 110)),
                    BorderFactory.createEmptyBorder(4, 8, 6, 8)));
            panelGrupo.setAlignmentX(Component.LEFT_ALIGNMENT);

            Font fontOpcion = new Font("Segoe UI", Font.PLAIN, EscalaTexto.tamano(13));
            if (grupo.seleccion() == GrupoVarianteDto.Seleccion.UNICA) {
                ButtonGroup bg = new ButtonGroup();
                for (int i = 0; i < opciones.size(); i++) {
                    OpcionVarianteDto opcion = opciones.get(i);
                    JRadioButton rb = new JRadioButton(opcion.nombre());
                    rb.setName("rbVarOpcion_" + opcion.id());
                    rb.setFont(fontOpcion);
                    rb.setOpaque(false);
                    rb.setCursor(new Cursor(Cursor.HAND_CURSOR));
                    rb.putClientProperty("opcionId", opcion.id());
                    rb.putClientProperty("grupoId", grupo.id());
                    bg.add(rb);
                    panelGrupo.add(rb);
                    if (i == 0) {
                        rb.setSelected(true);
                    }
                }
            } else {
                for (OpcionVarianteDto opcion : opciones) {
                    JCheckBox cb = new JCheckBox(opcion.nombre());
                    cb.setName("cbVarOpcion_" + opcion.id());
                    cb.setFont(fontOpcion);
                    cb.setOpaque(false);
                    cb.setCursor(new Cursor(Cursor.HAND_CURSOR));
                    cb.putClientProperty("opcionId", opcion.id());
                    cb.putClientProperty("grupoId", grupo.id());
                    panelGrupo.add(cb);
                }
            }
            selectoresPorGrupo.put(grupo.id(), panelGrupo);
            panelContenido.add(panelGrupo);
            panelContenido.add(Box.createVerticalStrut(8));
        }

        if (selectoresPorGrupo.isEmpty()) {
            return Seleccion.vacia();
        }

        Window propietario = padre != null ? SwingUtilities.getWindowAncestor(padre) : null;
        if (propietario == null && padre instanceof Window w) {
            propietario = w;
        }
        JDialog dialogo = new JDialog(propietario, "Variantes del plato", Dialog.ModalityType.APPLICATION_MODAL);
        dialogo.setName("dialogoSeleccionVariantes");
        dialogo.setLayout(new BorderLayout(0, 0));

        JPanel barraTop = new JPanel(new BorderLayout(8, 0));
        barraTop.setBackground(new Color(24, 38, 56));
        barraTop.setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 12));
        JLabel lblBarra = new JLabel("Variantes / Acompañamientos");
        lblBarra.setFont(new Font("Segoe UI", Font.BOLD, 13));
        lblBarra.setForeground(Color.WHITE);
        barraTop.add(lblBarra, BorderLayout.WEST);
        barraTop.add(new ControlEscalaTexto(Color.WHITE, new Color(41, 60, 86)), BorderLayout.EAST);
        dialogo.add(barraTop, BorderLayout.NORTH);

        JScrollPane scroll = new JScrollPane(panelContenido);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        int anchoPref = Math.min(560, Math.max(420, EscalaTexto.tamano(440)));
        int altoPref = Math.min(520, Math.max(260, EscalaTexto.tamano(360)));
        scroll.setPreferredSize(new Dimension(anchoPref, altoPref));
        dialogo.add(scroll, BorderLayout.CENTER);

        final boolean[] confirmado = {false};

        JPanel pnlBotones = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 8));
        pnlBotones.setBackground(new Color(241, 245, 249));
        pnlBotones.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, new Color(203, 213, 225)));

        JButton btnCancelar = new JButton("Cancelar (ESC)");
        btnCancelar.setName("btnCancelarSeleccionVariantes");
        btnCancelar.setFont(new Font("Segoe UI", Font.BOLD, EscalaTexto.tamano(12)));
        btnCancelar.setCursor(new Cursor(Cursor.HAND_CURSOR));
        btnCancelar.addActionListener(e -> dialogo.dispose());

        JButton btnAceptar = new JButton("Agregar al pedido (Enter)");
        btnAceptar.setName("btnAceptarSeleccionVariantes");
        btnAceptar.setFont(new Font("Segoe UI", Font.BOLD, EscalaTexto.tamano(12)));
        btnAceptar.setCursor(new Cursor(Cursor.HAND_CURSOR));
        Sistema.botonSolido(btnAceptar, IconosSistema.TEAL_MARCA, Color.WHITE);
        btnAceptar.addActionListener(e -> {
            confirmado[0] = true;
            dialogo.dispose();
        });

        pnlBotones.add(btnCancelar);
        pnlBotones.add(btnAceptar);
        dialogo.add(pnlBotones, BorderLayout.SOUTH);

        dialogo.getRootPane().setDefaultButton(btnAceptar);
        dialogo.getRootPane().registerKeyboardAction(
                e -> dialogo.dispose(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW);

        EscalaTexto.vincularVentana(dialogo, 480, 400, 420, 260);
        dialogo.setLocationRelativeTo(padre);
        dialogo.setVisible(true);

        if (!confirmado[0]) {
            return null;
        }

        List<Integer> idsSeleccionados = new ArrayList<>();
        Map<Integer, List<Integer>> seleccionPorGrupo = new HashMap<>();
        for (Map.Entry<Integer, JComponent> entry : selectoresPorGrupo.entrySet()) {
            int grupoId = entry.getKey();
            GrupoVarianteDto grupo = grupoPorId.get(grupoId);
            JComponent panel = entry.getValue();
            List<Integer> idsGrupo = new ArrayList<>();

            if (grupo.seleccion() == GrupoVarianteDto.Seleccion.UNICA) {
                for (Component comp : panel.getComponents()) {
                    if (comp instanceof JRadioButton rb && rb.isSelected()) {
                        Integer opcionId = (Integer) rb.getClientProperty("opcionId");
                        if (opcionId != null) {
                            idsSeleccionados.add(opcionId);
                            idsGrupo.add(opcionId);
                        }
                        break;
                    }
                }
            } else {
                for (Component comp : panel.getComponents()) {
                    if (comp instanceof JCheckBox cb && cb.isSelected()) {
                        Integer opcionId = (Integer) cb.getClientProperty("opcionId");
                        if (opcionId != null) {
                            idsSeleccionados.add(opcionId);
                            idsGrupo.add(opcionId);
                        }
                    }
                }
            }
            if (!idsGrupo.isEmpty()) {
                seleccionPorGrupo.put(grupoId, idsGrupo);
            }
        }

        String resumen = seleccionPorGrupo.isEmpty()
                ? ""
                : CompositorVariantesPlato.componer(grupos, seleccionPorGrupo);
        return new Seleccion(idsSeleccionados, resumen);
    }

    public static String unirIds(List<Integer> ids) {
        if (ids == null || ids.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (Integer id : ids) {
            if (id == null || id <= 0) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append(',');
            }
            sb.append(id.intValue());
        }
        return sb.toString();
    }

    public static List<Integer> parsearIds(Object valor) {
        List<Integer> ids = new ArrayList<>();
        String texto = Objects.toString(valor, "").trim();
        if (texto.isEmpty()) {
            return ids;
        }
        for (String token : texto.split(",")) {
            try {
                int id = Integer.parseInt(token.trim());
                if (id > 0) {
                    ids.add(id);
                }
            } catch (NumberFormatException ignored) {
            }
        }
        return ids;
    }

    public static String formatearNombreConVariantes(String nombrePlato, String variantesTexto) {
        String base = nombrePlato == null ? "" : nombrePlato;
        String var = variantesTexto == null ? "" : variantesTexto.trim();
        if (var.isEmpty()) {
            return base;
        }
        return base + " (" + var + ")";
    }

    /**
     * Renderer para la columna "Plato" de tablas de carrito ({@code tableMenu} y {@code tblCarrito})
     * que muestra el nombre junto con sus variantes/acompañamientos sin alterar el valor puro
     * almacenado en el modelo.
     */
    public static TableCellRenderer crearRendererColumnaPlato(Function<Integer, String> proveedorVariantesPorFilaModelo) {
        return new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(
                    JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
                JLabel lbl = (JLabel) super.getTableCellRendererComponent(
                        table, value, isSelected, hasFocus, row, column);
                String nombre = value != null ? value.toString() : "";
                String variantes = "";
                if (table != null && row >= 0 && row < table.getRowCount() && proveedorVariantesPorFilaModelo != null) {
                    int filaModelo = table.convertRowIndexToModel(row);
                    String v = proveedorVariantesPorFilaModelo.apply(filaModelo);
                    if (v != null) {
                        variantes = v.trim();
                    }
                }
                String visible = formatearNombreConVariantes(nombre, variantes);
                lbl.setText(visible);
                lbl.setToolTipText(variantes.isEmpty() ? null : visible);
                return lbl;
            }
        };
    }
}
