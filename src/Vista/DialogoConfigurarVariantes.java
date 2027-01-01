package Vista;

import Modelo.PreferenciasTablaDao;
import Modelo.VariantesPlatoDao;
import com.restaurante.shared.dto.GrupoVarianteDto;
import com.restaurante.shared.dto.OpcionVarianteDto;
import com.restaurante.shared.dto.SolicitudGuardarGrupoVarianteDto;
import com.restaurante.shared.dto.SolicitudGuardarOpcionVarianteDto;
import com.restaurante.shared.variantes.AsistenteVariantesPlato;
import com.restaurante.shared.variantes.ValidadorVariantesPlato;
import com.restaurante.swing.cliente.AdaptadorVariantesHttp;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Frame;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import javax.swing.BorderFactory;
import javax.swing.ButtonGroup;
import javax.swing.DefaultComboBoxModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.ListSelectionModel;
import javax.swing.SwingConstants;
import javax.swing.SwingWorker;
import javax.swing.table.DefaultTableModel;

/**
 * Modal unificado y guiado para configurar grupos y opciones de variantes de un plato
 * sin cascadas de {@code JOptionPane}. Ofrece plantillas en 1 clic, alta rápida de
 * múltiples opciones separadas por coma/línea, edición en línea y copia entre platos.
 */
public class DialogoConfigurarVariantes extends JDialog {

    public record PlatoResumen(int id, String nombre) {
        @Override
        public String toString() {
            return nombre != null ? nombre : ("Plato #" + id);
        }
    }

    private final int idPlato;
    private final String nombrePlato;
    private final AdaptadorVariantesHttp adaptadorHttp;
    private final List<PlatoResumen> otrosPlatos;
    private final Runnable onCambio;

    private List<GrupoVarianteDto> gruposActuales = List.of();
    private Integer idGrupoEnEdicion;
    private Integer idOpcionEnEdicion;
    private Integer idGrupoAReseleccionar;
    private boolean cargandoFormulario;
    private boolean huboCambios;

    private JLabel lblEstado;
    private JTable tblGrupos;
    private DefaultTableModel modeloGrupos;
    private JTextField txtNombreGrupo;
    private JRadioButton rbUnica;
    private JRadioButton rbMultiple;
    private JCheckBox chkGrupoActivo;
    private JButton btnGuardarGrupo;
    private JButton btnNuevoGrupo;
    private JButton btnEliminarGrupo;
    private JButton btnSubirGrupo;
    private JButton btnBajarGrupo;

    private JTable tblOpciones;
    private DefaultTableModel modeloOpciones;
    private JTextField txtOpcionesRapidas;
    private JButton btnAgregarOpcionesRapidas;
    private JTextField txtNombreOpcionEditar;
    private JCheckBox chkOpcionActiva;
    private JButton btnGuardarOpcion;
    private JButton btnEliminarOpcion;
    private JButton btnSubirOpcion;
    private JButton btnBajarOpcion;

    private JComboBox<PlatoResumen> cbPlatoOrigen;
    private JButton btnCopiarPlato;
    private JCheckBox chkVerVariantesInactivas;
    private JButton btnCerrar;

    public DialogoConfigurarVariantes(
            Frame propietario,
            int idPlato,
            String nombrePlato,
            AdaptadorVariantesHttp adaptadorHttp,
            List<PlatoResumen> otrosPlatos,
            Runnable onCambio) {
        this(propietario, idPlato, nombrePlato, adaptadorHttp, otrosPlatos, onCambio, 0, null);
    }

    public DialogoConfigurarVariantes(
            Frame propietario,
            int idPlato,
            String nombrePlato,
            AdaptadorVariantesHttp adaptadorHttp,
            List<PlatoResumen> otrosPlatos,
            Runnable onCambio,
            int usuarioIdPref,
            PreferenciasTablaDao daoPref) {
        super(propietario, "Configurar Variantes — " + (nombrePlato != null ? nombrePlato : "Plato #" + idPlato), true);
        this.idPlato = idPlato;
        this.nombrePlato = nombrePlato != null ? nombrePlato : ("Plato #" + idPlato);
        this.adaptadorHttp = adaptadorHttp;
        this.otrosPlatos = otrosPlatos != null ? List.copyOf(otrosPlatos) : List.of();
        this.onCambio = onCambio;

        construirUi();
        GestorAnchosTabla.registrarSiSePuede(tblGrupos, "variantes_grupos", usuarioIdPref, daoPref);
        GestorAnchosTabla.registrarSiSePuede(tblOpciones, "variantes_opciones", usuarioIdPref, daoPref);
        registrarAtajos();
        EscalaTexto.vincularVentana(this, 900, 560, 760, 460);
        setLocationRelativeTo(getOwner());
        addWindowListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowClosed(java.awt.event.WindowEvent e) {
                if (huboCambios) {
                    if (onCambio != null) {
                        onCambio.run();
                    }
                    RefrescoVistas.notificar(RefrescoVistas.PLATOS);
                }
            }
        });
        cargarVariantesAsync(null);
    }

    private void construirUi() {
        setSize(880, 540);
        setMinimumSize(new Dimension(780, 480));
        setLocationRelativeTo(getOwner());
        setLayout(new BorderLayout(0, 0));
        getContentPane().setBackground(new Color(245, 247, 250));

        // ── Cabecera + Plantillas rápidas + Copia ──
        JPanel norte = new JPanel(new BorderLayout(0, 8));
        norte.setBackground(new Color(248, 250, 252));
        norte.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, new Color(203, 213, 225)));

        JPanel barraTitulo = new JPanel(new BorderLayout(10, 0));
        barraTitulo.setBackground(new Color(24, 38, 56));
        barraTitulo.setBorder(BorderFactory.createEmptyBorder(10, 16, 10, 16));

        JLabel lblTitulo = new JLabel("Variantes de: " + nombrePlato);
        lblTitulo.setFont(new Font("Segoe UI", Font.BOLD, 16));
        lblTitulo.setForeground(Color.WHITE);
        IconosSistema.aplicar(lblTitulo, IconosSistema.Tipo.LISTA, 20, Color.WHITE);
        barraTitulo.add(lblTitulo, BorderLayout.WEST);

        JPanel derechaTitulo = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        derechaTitulo.setOpaque(false);
        JLabel lblSub = new JLabel("1) Elija una plantilla o cree un grupo  •  2) Escriba opciones separadas por coma");
        lblSub.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        lblSub.setForeground(new Color(203, 213, 225));
        derechaTitulo.add(lblSub);
        derechaTitulo.add(new ControlEscalaTexto(Color.WHITE, new Color(41, 60, 86)));
        barraTitulo.add(derechaTitulo, BorderLayout.EAST);
        norte.add(barraTitulo, BorderLayout.NORTH);

        JPanel barraAsistente = new JPanel(new BorderLayout(8, 4));
        barraAsistente.setOpaque(false);
        barraAsistente.setBorder(BorderFactory.createEmptyBorder(6, 14, 8, 14));

        JPanel pnlPlantillas = new JPanel(new WrapLayout(FlowLayout.LEFT, 6, 2));
        pnlPlantillas.setOpaque(false);
        JLabel lblPlantillas = new JLabel("Plantillas 1 clic:");
        lblPlantillas.setFont(new Font("Segoe UI", Font.BOLD, 12));
        lblPlantillas.setForeground(IconosSistema.TEXTO_OSCURO);
        pnlPlantillas.add(lblPlantillas);

        for (AsistenteVariantesPlato.PlantillaVariante plantilla : AsistenteVariantesPlato.plantillasPredefinidas()) {
            JButton btnP = new JButton("+ " + plantilla.nombreGrupo());
            btnP.setName("btnPlantilla_" + plantilla.nombreGrupo());
            btnP.setFont(new Font("Segoe UI", Font.BOLD, 11));
            btnP.setMargin(new Insets(3, 8, 3, 8));
            btnP.setCursor(new Cursor(Cursor.HAND_CURSOR));
            btnP.setToolTipText(plantilla.etiquetaBoton() + ": " + String.join(", ", plantilla.opciones()));
            btnP.addActionListener(e -> aplicarPlantilla(plantilla));
            pnlPlantillas.add(btnP);
        }
        barraAsistente.add(pnlPlantillas, BorderLayout.CENTER);

        JPanel pnlCopiar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 2));
        pnlCopiar.setOpaque(false);
        chkVerVariantesInactivas = new JCheckBox("Ver eliminadas");
        chkVerVariantesInactivas.setName("chkVerVariantesInactivas");
        chkVerVariantesInactivas.setOpaque(false);
        chkVerVariantesInactivas.setToolTipText("Incluye grupos y opciones con borrado lógico para poder revisarlos o reactivarlos");
        chkVerVariantesInactivas.addActionListener(e -> cargarVariantesAsync(idGrupoEnEdicion));
        pnlCopiar.add(chkVerVariantesInactivas);

        cbPlatoOrigen = new JComboBox<>(new DefaultComboBoxModel<>(otrosPlatos.toArray(new PlatoResumen[0])));
        cbPlatoOrigen.setName("cbPlatoOrigenCopia");
        cbPlatoOrigen.setPreferredSize(new Dimension(170, 28));
        cbPlatoOrigen.setEnabled(!otrosPlatos.isEmpty());
        pnlCopiar.add(cbPlatoOrigen);

        btnCopiarPlato = new JButton("Copiar de plato");
        btnCopiarPlato.setName("btnCopiarDesdePlato");
        btnCopiarPlato.setFont(new Font("Segoe UI", Font.BOLD, 11));
        btnCopiarPlato.setCursor(new Cursor(Cursor.HAND_CURSOR));
        IconosSistema.aplicarAdaptativo(btnCopiarPlato, IconosSistema.Tipo.PLATO, 15);
        btnCopiarPlato.setEnabled(!otrosPlatos.isEmpty());
        btnCopiarPlato.setToolTipText("Copia todos los grupos y opciones del plato elegido sin duplicar existentes");
        btnCopiarPlato.addActionListener(e -> copiarDesdeOtroPlato());
        pnlCopiar.add(btnCopiarPlato);
        barraAsistente.add(pnlCopiar, BorderLayout.EAST);

        norte.add(barraAsistente, BorderLayout.CENTER);
        add(norte, BorderLayout.NORTH);

        // ── Centro: Split Grupos (izq) / Opciones (der) ──
        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, crearPanelGrupos(), crearPanelOpciones());
        split.setResizeWeight(0.46);
        split.setDividerLocation(395);
        split.setBorder(BorderFactory.createEmptyBorder(10, 12, 6, 12));
        add(split, BorderLayout.CENTER);

        // ── Sur: Estado + Cerrar ──
        JPanel sur = new JPanel(new BorderLayout(10, 0));
        sur.setBackground(new Color(248, 250, 252));
        sur.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, new Color(203, 213, 225)),
                BorderFactory.createEmptyBorder(8, 14, 8, 14)));

        lblEstado = new JLabel("Listo.");
        lblEstado.setName("lblEstadoVariantes");
        lblEstado.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        lblEstado.setForeground(IconosSistema.SUBTITULO_OSCURO);
        sur.add(lblEstado, BorderLayout.CENTER);

        btnCerrar = new JButton("Listo / Cerrar (ESC)");
        btnCerrar.setName("btnCerrarVariantes");
        btnCerrar.setFont(new Font("Segoe UI", Font.BOLD, 12));
        btnCerrar.setMargin(new Insets(6, 14, 6, 14));
        btnCerrar.setCursor(new Cursor(Cursor.HAND_CURSOR));
        Sistema.botonSolido(btnCerrar, IconosSistema.GRIS_OSCURO, Color.WHITE);
        IconosSistema.aplicar(btnCerrar, IconosSistema.Tipo.CERRAR, 16, Color.WHITE);
        btnCerrar.addActionListener(e -> dispose());
        sur.add(btnCerrar, BorderLayout.EAST);
        add(sur, BorderLayout.SOUTH);
    }

    private JPanel crearPanelGrupos() {
        JPanel panel = new JPanel(new BorderLayout(0, 8));
        panel.setBackground(Color.WHITE);
        panel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(203, 213, 225), 1),
                BorderFactory.createEmptyBorder(10, 10, 10, 10)));

        JPanel cabecera = new JPanel(new BorderLayout(6, 0));
        cabecera.setOpaque(false);
        JLabel lbl = new JLabel("1. Grupos de variantes");
        lbl.setFont(new Font("Segoe UI", Font.BOLD, 13));
        lbl.setForeground(IconosSistema.TEAL_MARCA);
        AjusteTextoUi.marcarTruncadoIntencional(lbl);
        cabecera.add(lbl, BorderLayout.CENTER);

        JPanel ordenBtns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        ordenBtns.setOpaque(false);
        btnSubirGrupo = new JButton("▲");
        btnSubirGrupo.setName("btnSubirGrupo");
        btnSubirGrupo.setToolTipText("Subir orden del grupo");
        btnSubirGrupo.addActionListener(e -> moverGrupo(-1));
        btnBajarGrupo = new JButton("▼");
        btnBajarGrupo.setName("btnBajarGrupo");
        btnBajarGrupo.setToolTipText("Bajar orden del grupo");
        btnBajarGrupo.addActionListener(e -> moverGrupo(1));
        ordenBtns.add(btnSubirGrupo);
        ordenBtns.add(btnBajarGrupo);
        cabecera.add(ordenBtns, BorderLayout.EAST);
        panel.add(cabecera, BorderLayout.NORTH);

        modeloGrupos = new DefaultTableModel(new String[]{"Grupo", "Modo", "Ord.", "Activo"}, 0) {
            @Override
            public boolean isCellEditable(int row, int col) {
                return false;
            }

            @Override
            public Class<?> getColumnClass(int col) {
                return col == 2 ? Integer.class : (col == 3 ? Boolean.class : String.class);
            }
        };
        tblGrupos = new JTable(modeloGrupos);
        tblGrupos.setName("tblModalGruposVariante");
        tblGrupos.setRowHeight(26);
        tblGrupos.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        tblGrupos.getTableHeader().setReorderingAllowed(false);
        tblGrupos.getColumnModel().getColumn(1).setPreferredWidth(85);
        tblGrupos.getColumnModel().getColumn(2).setMinWidth(54);
        tblGrupos.getColumnModel().getColumn(2).setMaxWidth(68);
        tblGrupos.getColumnModel().getColumn(3).setMinWidth(66);
        tblGrupos.getColumnModel().getColumn(3).setMaxWidth(82);
        tblGrupos.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                onSeleccionGrupo();
            }
        });
        panel.add(new JScrollPane(tblGrupos), BorderLayout.CENTER);

        // Editor inline de grupo
        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        form.setBorder(BorderFactory.createTitledBorder("Crear o editar grupo"));
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(3, 4, 3, 4);
        g.fill = GridBagConstraints.HORIZONTAL;
        g.weightx = 1.0;

        g.gridx = 0;
        g.gridy = 0;
        g.gridwidth = 2;
        txtNombreGrupo = new JTextField();
        txtNombreGrupo.setName("txtNombreGrupoModal");
        txtNombreGrupo.setToolTipText("Ej: Término, Tamaño, Salsas, Extras");
        txtNombreGrupo.addActionListener(e -> guardarGrupoInline());
        form.add(txtNombreGrupo, g);

        g.gridy = 1;
        g.gridwidth = 1;
        rbUnica = new JRadioButton("1 opción — OR (ej. Término)", true);
        rbUnica.setName("rbSeleccionUnica");
        rbUnica.putClientProperty(AjusteTextoUi.PROP_TRUNCADO_INTENCIONAL, Boolean.TRUE);
        rbUnica.setToolTipText("Selección única (OR): solo se puede elegir una opción, ej. término de la carne");
        rbUnica.setOpaque(false);
        rbMultiple = new JRadioButton("Varias — AND (ej. Extras/Contornos)");
        rbMultiple.setName("rbSeleccionMultiple");
        rbMultiple.putClientProperty(AjusteTextoUi.PROP_TRUNCADO_INTENCIONAL, Boolean.TRUE);
        rbMultiple.setToolTipText("Selección múltiple (AND): se pueden sumar varias opciones a la vez, ej. arroz, ensalada, tajada");
        rbMultiple.setOpaque(false);
        ButtonGroup bgSel = new ButtonGroup();
        bgSel.add(rbUnica);
        bgSel.add(rbMultiple);
        g.gridx = 0;
        g.gridy = 1;
        g.gridwidth = 2;
        form.add(rbUnica, g);
        g.gridy = 2;
        form.add(rbMultiple, g);

        g.gridx = 0;
        g.gridy = 3;
        chkGrupoActivo = new JCheckBox("Grupo activo", true);
        chkGrupoActivo.setName("chkGrupoActivoModal");
        chkGrupoActivo.setOpaque(false);
        form.add(chkGrupoActivo, g);

        g.gridy = 4;
        JPanel pnlAcc = new JPanel(new WrapLayout(FlowLayout.LEFT, 6, 2));
        pnlAcc.setOpaque(false);

        btnGuardarGrupo = new JButton("Guardar");
        btnGuardarGrupo.setName("btnGuardarGrupoModal");
        btnGuardarGrupo.setFont(new Font("Segoe UI", Font.BOLD, 11));
        Sistema.botonSolido(btnGuardarGrupo, IconosSistema.VERDE_PRIMARIO, Color.WHITE);
        IconosSistema.aplicar(btnGuardarGrupo, IconosSistema.Tipo.GUARDAR, 14, Color.WHITE);
        btnGuardarGrupo.addActionListener(e -> guardarGrupoInline());
        pnlAcc.add(btnGuardarGrupo);

        btnNuevoGrupo = new JButton("Nuevo");
        btnNuevoGrupo.setName("btnNuevoGrupoModal");
        btnNuevoGrupo.addActionListener(e -> prepararNuevoGrupo());
        pnlAcc.add(btnNuevoGrupo);

        btnEliminarGrupo = new JButton("Eliminar");
        btnEliminarGrupo.setName("btnEliminarGrupoModal");
        btnEliminarGrupo.setFont(new Font("Segoe UI", Font.BOLD, 11));
        Sistema.botonSolido(btnEliminarGrupo, IconosSistema.ROJO_PELIGRO, Color.WHITE);
        IconosSistema.aplicar(btnEliminarGrupo, IconosSistema.Tipo.ELIMINAR, 14, Color.WHITE);
        btnEliminarGrupo.addActionListener(e -> eliminarGrupoSeleccionado());
        pnlAcc.add(btnEliminarGrupo);
        form.add(pnlAcc, g);

        panel.add(form, BorderLayout.SOUTH);
        return panel;
    }

    private JPanel crearPanelOpciones() {
        JPanel panel = new JPanel(new BorderLayout(0, 8));
        panel.setBackground(Color.WHITE);
        panel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(203, 213, 225), 1),
                BorderFactory.createEmptyBorder(10, 10, 10, 10)));

        // Norte: Alta rápida multi-opción
        JPanel pnlNorte = new JPanel(new BorderLayout(0, 6));
        pnlNorte.setOpaque(false);

        JPanel cabecera = new JPanel(new BorderLayout());
        cabecera.setOpaque(false);
        JLabel lbl = new JLabel("2. Opciones del grupo seleccionado");
        lbl.setFont(new Font("Segoe UI", Font.BOLD, 13));
        lbl.setForeground(IconosSistema.AZUL_PRIMARIO);
        cabecera.add(lbl, BorderLayout.WEST);

        JPanel ordenBtns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        ordenBtns.setOpaque(false);
        btnSubirOpcion = new JButton("▲");
        btnSubirOpcion.setName("btnSubirOpcion");
        btnSubirOpcion.setToolTipText("Subir orden de la opción");
        btnSubirOpcion.addActionListener(e -> moverOpcion(-1));
        btnBajarOpcion = new JButton("▼");
        btnBajarOpcion.setName("btnBajarOpcion");
        btnBajarOpcion.setToolTipText("Bajar orden de la opción");
        btnBajarOpcion.addActionListener(e -> moverOpcion(1));
        ordenBtns.add(btnSubirOpcion);
        ordenBtns.add(btnBajarOpcion);
        cabecera.add(ordenBtns, BorderLayout.EAST);
        pnlNorte.add(cabecera, BorderLayout.NORTH);

        JPanel pnlRapida = new JPanel(new BorderLayout(6, 2));
        pnlRapida.setOpaque(false);
        JLabel lblHint = new JLabel("Agregar una o varias opciones separadas por coma (ej: Personal, Mediana, Familiar):");
        lblHint.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        lblHint.setForeground(IconosSistema.SUBTITULO_OSCURO);
        pnlRapida.add(lblHint, BorderLayout.NORTH);

        txtOpcionesRapidas = new JTextField();
        txtOpcionesRapidas.setName("txtOpcionesRapidasModal");
        txtOpcionesRapidas.addActionListener(e -> agregarOpcionesRapidas());
        pnlRapida.add(txtOpcionesRapidas, BorderLayout.CENTER);

        btnAgregarOpcionesRapidas = new JButton("+ Agregar");
        btnAgregarOpcionesRapidas.setName("btnAgregarOpcionesRapidasModal");
        btnAgregarOpcionesRapidas.setFont(new Font("Segoe UI", Font.BOLD, 11));
        Sistema.botonSolido(btnAgregarOpcionesRapidas, IconosSistema.AZUL_PRIMARIO, Color.WHITE);
        IconosSistema.aplicar(btnAgregarOpcionesRapidas, IconosSistema.Tipo.MAS, 14, Color.WHITE);
        btnAgregarOpcionesRapidas.addActionListener(e -> agregarOpcionesRapidas());
        pnlRapida.add(btnAgregarOpcionesRapidas, BorderLayout.EAST);
        pnlNorte.add(pnlRapida, BorderLayout.SOUTH);

        panel.add(pnlNorte, BorderLayout.NORTH);

        modeloOpciones = new DefaultTableModel(new String[]{"Opción", "Ord.", "Activo"}, 0) {
            @Override
            public boolean isCellEditable(int row, int col) {
                return false;
            }

            @Override
            public Class<?> getColumnClass(int col) {
                return col == 1 ? Integer.class : (col == 2 ? Boolean.class : String.class);
            }
        };
        tblOpciones = new JTable(modeloOpciones);
        tblOpciones.setName("tblModalOpcionesVariante");
        tblOpciones.setRowHeight(26);
        tblOpciones.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        tblOpciones.getTableHeader().setReorderingAllowed(false);
        tblOpciones.getColumnModel().getColumn(1).setMinWidth(54);
        tblOpciones.getColumnModel().getColumn(1).setMaxWidth(68);
        tblOpciones.getColumnModel().getColumn(2).setMinWidth(66);
        tblOpciones.getColumnModel().getColumn(2).setMaxWidth(82);
        tblOpciones.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                onSeleccionOpcion();
            }
        });
        panel.add(new JScrollPane(tblOpciones), BorderLayout.CENTER);

        // Sur opciones: Edición en línea de opción seleccionada (2 filas para evitar wrap/clip)
        JPanel formOp = new JPanel();
        formOp.setLayout(new javax.swing.BoxLayout(formOp, javax.swing.BoxLayout.Y_AXIS));
        formOp.setOpaque(false);
        formOp.setBorder(BorderFactory.createTitledBorder("Editar opción seleccionada"));

        JPanel filaOpCampos = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        filaOpCampos.setOpaque(false);
        txtNombreOpcionEditar = new JTextField(18);
        txtNombreOpcionEditar.setName("txtNombreOpcionEditarModal");
        txtNombreOpcionEditar.addActionListener(e -> guardarOpcionInline());
        filaOpCampos.add(txtNombreOpcionEditar);

        chkOpcionActiva = new JCheckBox("Activa", true);
        chkOpcionActiva.setName("chkOpcionActivaModal");
        chkOpcionActiva.setOpaque(false);
        filaOpCampos.add(chkOpcionActiva);
        formOp.add(filaOpCampos);

        JPanel filaOpBotones = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        filaOpBotones.setOpaque(false);
        btnGuardarOpcion = new JButton("Actualizar");
        btnGuardarOpcion.setName("btnGuardarOpcionModal");
        btnGuardarOpcion.setFont(new Font("Segoe UI", Font.BOLD, 11));
        Sistema.botonSolido(btnGuardarOpcion, IconosSistema.TEAL_MARCA, Color.WHITE);
        IconosSistema.aplicar(btnGuardarOpcion, IconosSistema.Tipo.GUARDAR, 14, Color.WHITE);
        btnGuardarOpcion.addActionListener(e -> guardarOpcionInline());
        filaOpBotones.add(btnGuardarOpcion);

        btnEliminarOpcion = new JButton("Eliminar");
        btnEliminarOpcion.setName("btnEliminarOpcionModal");
        btnEliminarOpcion.setFont(new Font("Segoe UI", Font.BOLD, 11));
        Sistema.botonSolido(btnEliminarOpcion, IconosSistema.ROJO_PELIGRO, Color.WHITE);
        IconosSistema.aplicar(btnEliminarOpcion, IconosSistema.Tipo.ELIMINAR, 14, Color.WHITE);
        btnEliminarOpcion.addActionListener(e -> eliminarOpcionSeleccionada());
        filaOpBotones.add(btnEliminarOpcion);
        formOp.add(filaOpBotones);

        panel.add(formOp, BorderLayout.SOUTH);
        return panel;
    }

    private void registrarAtajos() {
        getRootPane().registerKeyboardAction(
                e -> dispose(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
    }

    private void cargarVariantesAsync(Integer grupoASeleccionar) {
        setCargando(true, "Cargando variantes...");
        new SwingWorker<List<GrupoVarianteDto>, Void>() {
            @Override
            protected List<GrupoVarianteDto> doInBackground() {
                return listarGruposBackendOLocal(idPlato);
            }

            @Override
            protected void done() {
                setCargando(false, "Listo.");
                try {
                    gruposActuales = get();
                    if (gruposActuales == null) {
                        gruposActuales = List.of();
                    }
                    idGrupoAReseleccionar = grupoASeleccionar;
                    repintarTablaGrupos();
                    if (onCambio != null) {
                        onCambio.run();
                    }
                } catch (Exception ex) {
                    mostrarError("No se pudieron cargar las variantes", ex);
                }
            }
        }.execute();
    }

    private void repintarTablaGrupos() {
        cargandoFormulario = true;
        try {
            modeloGrupos.setRowCount(0);
            int idxSeleccion = -1;
            for (int i = 0; i < gruposActuales.size(); i++) {
                GrupoVarianteDto g = gruposActuales.get(i);
                modeloGrupos.addRow(new Object[]{
                        g.nombre(),
                        g.seleccion() == GrupoVarianteDto.Seleccion.MULTIPLE ? "Múltiple" : "Única",
                        g.orden(),
                        g.activo()
                });
                if (idGrupoAReseleccionar != null && g.id() == idGrupoAReseleccionar) {
                    idxSeleccion = i;
                }
            }
            if (idxSeleccion < 0 && !gruposActuales.isEmpty()) {
                idxSeleccion = 0;
            }
            if (idxSeleccion >= 0) {
                tblGrupos.setRowSelectionInterval(idxSeleccion, idxSeleccion);
            } else {
                prepararNuevoGrupo();
                modeloOpciones.setRowCount(0);
                limpiarEditorOpcion();
            }
        } finally {
            cargandoFormulario = false;
        }
        if (tblGrupos.getSelectedRow() >= 0) {
            onSeleccionGrupo();
        }
    }

    private void onSeleccionGrupo() {
        if (cargandoFormulario) {
            return;
        }
        GrupoVarianteDto g = grupoSeleccionado();
        if (g == null) {
            prepararNuevoGrupo();
            modeloOpciones.setRowCount(0);
            limpiarEditorOpcion();
            return;
        }
        idGrupoEnEdicion = g.id();
        txtNombreGrupo.setText(g.nombre());
        if (g.seleccion() == GrupoVarianteDto.Seleccion.MULTIPLE) {
            rbMultiple.setSelected(true);
        } else {
            rbUnica.setSelected(true);
        }
        chkGrupoActivo.setSelected(g.activo());
        btnGuardarGrupo.setText("Guardar grupo");
        repintarTablaOpciones(g);
    }

    private void repintarTablaOpciones(GrupoVarianteDto g) {
        modeloOpciones.setRowCount(0);
        List<OpcionVarianteDto> ops = g.opciones() != null ? g.opciones() : List.of();
        for (OpcionVarianteDto op : ops) {
            modeloOpciones.addRow(new Object[]{op.nombre(), op.orden(), op.activo()});
        }
        if (!ops.isEmpty()) {
            tblOpciones.setRowSelectionInterval(0, 0);
            onSeleccionOpcion();
        } else {
            limpiarEditorOpcion();
        }
    }

    private void onSeleccionOpcion() {
        OpcionVarianteDto op = opcionSeleccionada();
        if (op == null) {
            limpiarEditorOpcion();
            return;
        }
        idOpcionEnEdicion = op.id();
        txtNombreOpcionEditar.setText(op.nombre());
        chkOpcionActiva.setSelected(op.activo());
    }

    private void prepararNuevoGrupo() {
        idGrupoEnEdicion = null;
        tblGrupos.clearSelection();
        txtNombreGrupo.setText("");
        rbUnica.setSelected(true);
        chkGrupoActivo.setSelected(true);
        btnGuardarGrupo.setText("Crear grupo");
        modeloOpciones.setRowCount(0);
        limpiarEditorOpcion();
        txtNombreGrupo.requestFocusInWindow();
    }

    private void limpiarEditorOpcion() {
        idOpcionEnEdicion = null;
        txtNombreOpcionEditar.setText("");
        chkOpcionActiva.setSelected(true);
    }

    private void guardarGrupoInline() {
        String nombre;
        try {
            nombre = ValidadorVariantesPlato.validarNombre(txtNombreGrupo.getText());
        } catch (Exception ex) {
            lblEstado.setText(ex.getMessage());
            txtNombreGrupo.requestFocusInWindow();
            return;
        }
        GrupoVarianteDto.Seleccion sel = rbMultiple.isSelected()
                ? GrupoVarianteDto.Seleccion.MULTIPLE
                : GrupoVarianteDto.Seleccion.UNICA;
        boolean activo = chkGrupoActivo.isSelected();
        int orden = gruposActuales.size() + 1;
        if (idGrupoEnEdicion != null) {
            for (GrupoVarianteDto g : gruposActuales) {
                if (g.id() == idGrupoEnEdicion) {
                    orden = g.orden();
                    break;
                }
            }
        }
        SolicitudGuardarGrupoVarianteDto sol = new SolicitudGuardarGrupoVarianteDto(
                idGrupoEnEdicion, idPlato, nombre, sel, orden, activo);
        final boolean esNuevo = (idGrupoEnEdicion == null);
        setCargando(true, esNuevo ? "Creando grupo..." : "Actualizando grupo...");
        new SwingWorker<Integer, Void>() {
            @Override
            protected Integer doInBackground() {
                return guardarOModificarGrupo(sol);
            }

            @Override
            protected void done() {
                try {
                    int idGuardado = get();
                    registrarCambioYRecargar(esNuevo ? "Grupo '" + nombre + "' creado." : "Grupo actualizado.", idGuardado);
                } catch (Exception ex) {
                    setCargando(false, "Error al guardar grupo.");
                    mostrarError("No se pudo guardar el grupo", ex);
                }
            }
        }.execute();
    }

    private void eliminarGrupoSeleccionado() {
        GrupoVarianteDto g = grupoSeleccionado();
        if (g == null) {
            lblEstado.setText("Seleccione un grupo para eliminar.");
            return;
        }
        int confirm = JOptionPane.showConfirmDialog(
                this,
                "¿Eliminar el grupo '" + g.nombre() + "' y todas sus opciones?",
                "Confirmar eliminación",
                JOptionPane.YES_NO_OPTION,
                JOptionPane.WARNING_MESSAGE);
        if (confirm != JOptionPane.YES_OPTION) {
            return;
        }
        setCargando(true, "Eliminando grupo...");
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() {
                eliminarGrupoRemotoOLocal(g.id());
                return null;
            }

            @Override
            protected void done() {
                try {
                    get();
                    registrarCambioYRecargar("Grupo eliminado.", null);
                } catch (Exception ex) {
                    setCargando(false, "Error al eliminar grupo.");
                    mostrarError("No se pudo eliminar el grupo", ex);
                }
            }
        }.execute();
    }

    private void moverGrupo(int delta) {
        int idx = tblGrupos.getSelectedRow();
        if (idx < 0 || idx + delta < 0 || idx + delta >= gruposActuales.size()) {
            return;
        }
        GrupoVarianteDto actual = gruposActuales.get(idx);
        GrupoVarianteDto vecino = gruposActuales.get(idx + delta);
        int ordenActual = actual.orden() == vecino.orden() ? (idx + 1) : actual.orden();
        int ordenVecino = actual.orden() == vecino.orden() ? (idx + delta + 1) : vecino.orden();
        setCargando(true, "Reordenando grupos...");
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() {
                guardarOModificarGrupo(new SolicitudGuardarGrupoVarianteDto(
                        actual.id(), idPlato, actual.nombre(), actual.seleccion(), ordenVecino, actual.activo()));
                guardarOModificarGrupo(new SolicitudGuardarGrupoVarianteDto(
                        vecino.id(), idPlato, vecino.nombre(), vecino.seleccion(), ordenActual, vecino.activo()));
                return null;
            }

            @Override
            protected void done() {
                try {
                    get();
                    registrarCambioYRecargar("Orden de grupos actualizado.", actual.id());
                } catch (Exception ex) {
                    setCargando(false, "Error al reordenar.");
                    mostrarError("No se pudo cambiar el orden", ex);
                }
            }
        }.execute();
    }

    private void agregarOpcionesRapidas() {
        GrupoVarianteDto g = grupoSeleccionado();
        if (g == null) {
            lblEstado.setText("Primero cree o seleccione un grupo a la izquierda.");
            txtNombreGrupo.requestFocusInWindow();
            return;
        }
        List<String> nuevas;
        try {
            nuevas = AsistenteVariantesPlato.parsearOpcionesRapidas(txtOpcionesRapidas.getText());
        } catch (Exception ex) {
            lblEstado.setText(ex.getMessage());
            txtOpcionesRapidas.requestFocusInWindow();
            return;
        }
        Set<String> existentes = new LinkedHashSet<>();
        int siguienteOrden = 1;
        if (g.opciones() != null) {
            for (OpcionVarianteDto op : g.opciones()) {
                if (op.nombre() != null) {
                    existentes.add(op.nombre().trim().toLowerCase(Locale.ROOT));
                }
                if (op.orden() >= siguienteOrden) {
                    siguienteOrden = op.orden() + 1;
                }
            }
        }
        List<SolicitudGuardarOpcionVarianteDto> porCrear = new ArrayList<>();
        int orden = siguienteOrden;
        for (String nombre : nuevas) {
            if (existentes.add(nombre.toLowerCase(Locale.ROOT))) {
                porCrear.add(new SolicitudGuardarOpcionVarianteDto(null, g.id(), nombre, orden++, true));
            }
        }
        if (porCrear.isEmpty()) {
            lblEstado.setText("Todas esas opciones ya existen en '" + g.nombre() + "'.");
            return;
        }
        setCargando(true, "Agregando " + porCrear.size() + " opción(es)...");
        new SwingWorker<Integer, Void>() {
            @Override
            protected Integer doInBackground() {
                for (SolicitudGuardarOpcionVarianteDto sol : porCrear) {
                    guardarOModificarOpcion(sol);
                }
                return porCrear.size();
            }

            @Override
            protected void done() {
                try {
                    int n = get();
                    txtOpcionesRapidas.setText("");
                    registrarCambioYRecargar("Se agregaron " + n + " opción(es) en '" + g.nombre() + "'.", g.id());
                } catch (Exception ex) {
                    setCargando(false, "Error al agregar opciones.");
                    mostrarError("No se pudieron agregar las opciones", ex);
                }
            }
        }.execute();
    }

    private void guardarOpcionInline() {
        GrupoVarianteDto g = grupoSeleccionado();
        OpcionVarianteDto op = opcionSeleccionada();
        if (g == null || op == null) {
            lblEstado.setText("Seleccione una opción de la tabla para actualizar.");
            return;
        }
        String nombre;
        try {
            nombre = ValidadorVariantesPlato.validarNombre(txtNombreOpcionEditar.getText());
        } catch (Exception ex) {
            lblEstado.setText(ex.getMessage());
            txtNombreOpcionEditar.requestFocusInWindow();
            return;
        }
        boolean activa = chkOpcionActiva.isSelected();
        setCargando(true, "Actualizando opción...");
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() {
                guardarOModificarOpcion(new SolicitudGuardarOpcionVarianteDto(
                        op.id(), g.id(), nombre, op.orden(), activa));
                return null;
            }

            @Override
            protected void done() {
                try {
                    get();
                    registrarCambioYRecargar("Opción '" + nombre + "' actualizada.", g.id());
                } catch (Exception ex) {
                    setCargando(false, "Error al actualizar opción.");
                    mostrarError("No se pudo actualizar la opción", ex);
                }
            }
        }.execute();
    }

    private void eliminarOpcionSeleccionada() {
        GrupoVarianteDto g = grupoSeleccionado();
        OpcionVarianteDto op = opcionSeleccionada();
        if (g == null || op == null) {
            lblEstado.setText("Seleccione una opción para eliminar.");
            return;
        }
        int confirm = JOptionPane.showConfirmDialog(
                this,
                "¿Eliminar la opción '" + op.nombre() + "'?",
                "Confirmar eliminación",
                JOptionPane.YES_NO_OPTION,
                JOptionPane.WARNING_MESSAGE);
        if (confirm != JOptionPane.YES_OPTION) {
            return;
        }
        setCargando(true, "Eliminando opción...");
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() {
                eliminarOpcionRemotoOLocal(op.id());
                return null;
            }

            @Override
            protected void done() {
                try {
                    get();
                    registrarCambioYRecargar("Opción eliminada.", g.id());
                } catch (Exception ex) {
                    setCargando(false, "Error al eliminar opción.");
                    mostrarError("No se pudo eliminar la opción", ex);
                }
            }
        }.execute();
    }

    private void moverOpcion(int delta) {
        GrupoVarianteDto g = grupoSeleccionado();
        if (g == null || g.opciones() == null) {
            return;
        }
        int idx = tblOpciones.getSelectedRow();
        List<OpcionVarianteDto> ops = g.opciones();
        if (idx < 0 || idx + delta < 0 || idx + delta >= ops.size()) {
            return;
        }
        OpcionVarianteDto actual = ops.get(idx);
        OpcionVarianteDto vecino = ops.get(idx + delta);
        int ordenActual = actual.orden() == vecino.orden() ? (idx + 1) : actual.orden();
        int ordenVecino = actual.orden() == vecino.orden() ? (idx + delta + 1) : vecino.orden();
        setCargando(true, "Reordenando opciones...");
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() {
                guardarOModificarOpcion(new SolicitudGuardarOpcionVarianteDto(
                        actual.id(), g.id(), actual.nombre(), ordenVecino, actual.activo()));
                guardarOModificarOpcion(new SolicitudGuardarOpcionVarianteDto(
                        vecino.id(), g.id(), vecino.nombre(), ordenActual, vecino.activo()));
                return null;
            }

            @Override
            protected void done() {
                try {
                    get();
                    registrarCambioYRecargar("Orden de opciones actualizado.", g.id());
                } catch (Exception ex) {
                    setCargando(false, "Error al reordenar opción.");
                    mostrarError("No se pudo reordenar la opción", ex);
                }
            }
        }.execute();
    }

    private void aplicarPlantilla(AsistenteVariantesPlato.PlantillaVariante plantilla) {
        for (GrupoVarianteDto g : gruposActuales) {
            if (g.nombre() != null && g.nombre().trim().equalsIgnoreCase(plantilla.nombreGrupo())) {
                lblEstado.setText("El grupo '" + plantilla.nombreGrupo() + "' ya existe en este plato.");
                cargarVariantesAsync(g.id());
                return;
            }
        }
        int orden = gruposActuales.size() + 1;
        setCargando(true, "Aplicando plantilla '" + plantilla.nombreGrupo() + "'...");
        new SwingWorker<Integer, Void>() {
            @Override
            protected Integer doInBackground() {
                int idGrupo = guardarOModificarGrupo(new SolicitudGuardarGrupoVarianteDto(
                        null, idPlato, plantilla.nombreGrupo(), plantilla.seleccion(), orden, true));
                int ordOp = 1;
                for (String op : plantilla.opciones()) {
                    guardarOModificarOpcion(new SolicitudGuardarOpcionVarianteDto(
                            null, idGrupo, op, ordOp++, true));
                }
                return idGrupo;
            }

            @Override
            protected void done() {
                try {
                    int idGrupo = get();
                    registrarCambioYRecargar("Plantilla '" + plantilla.nombreGrupo() + "' agregada con "
                            + plantilla.opciones().size() + " opciones.", idGrupo);
                } catch (Exception ex) {
                    setCargando(false, "Error aplicando plantilla.");
                    mostrarError("No se pudo aplicar la plantilla", ex);
                }
            }
        }.execute();
    }

    private void copiarDesdeOtroPlato() {
        PlatoResumen origen = (PlatoResumen) cbPlatoOrigen.getSelectedItem();
        if (origen == null || origen.id() <= 0) {
            return;
        }
        setCargando(true, "Consultando variantes de '" + origen.nombre() + "'...");
        new SwingWorker<Integer, Void>() {
            @Override
            protected Integer doInBackground() {
                List<GrupoVarianteDto> brutos = listarGruposBackendOLocal(origen.id());
                List<AsistenteVariantesPlato.GrupoACopiar> plan =
                        AsistenteVariantesPlato.planificarCopiaDesdePlato(brutos, gruposActuales);
                for (AsistenteVariantesPlato.GrupoACopiar g : plan) {
                    int idNuevoGrupo = guardarOModificarGrupo(new SolicitudGuardarGrupoVarianteDto(
                            null, idPlato, g.nombre(), g.seleccion(), g.orden(), g.activo()));
                    for (AsistenteVariantesPlato.OpcionACopiar op : g.opciones()) {
                        guardarOModificarOpcion(new SolicitudGuardarOpcionVarianteDto(
                                null, idNuevoGrupo, op.nombre(), op.orden(), op.activo()));
                    }
                }
                return plan.size();
            }

            @Override
            protected void done() {
                try {
                    int copiados = get();
                    if (copiados == 0) {
                        lblEstado.setText("No hubo grupos nuevos que copiar desde '" + origen.nombre() + "'.");
                        setCargando(false, lblEstado.getText());
                    } else {
                        registrarCambioYRecargar(
                                "Se copiaron " + copiados + " grupo(s) desde '" + origen.nombre() + "'.", null);
                    }
                } catch (Exception ex) {
                    setCargando(false, "Error al copiar variantes.");
                    mostrarError("No se pudieron copiar las variantes", ex);
                }
            }
        }.execute();
    }

    private GrupoVarianteDto grupoSeleccionado() {
        int fila = tblGrupos.getSelectedRow();
        if (fila < 0 || fila >= gruposActuales.size()) {
            return null;
        }
        return gruposActuales.get(fila);
    }

    private OpcionVarianteDto opcionSeleccionada() {
        GrupoVarianteDto g = grupoSeleccionado();
        if (g == null || g.opciones() == null) {
            return null;
        }
        int fila = tblOpciones.getSelectedRow();
        if (fila < 0 || fila >= g.opciones().size()) {
            return null;
        }
        return g.opciones().get(fila);
    }

    private List<GrupoVarianteDto> listarGruposBackendOLocal(int platoId) {
        if (adaptadorHttp != null) {
            return chkVerVariantesInactivas.isSelected()
                    ? adaptadorHttp.listarTodas(platoId)
                    : adaptadorHttp.listar(platoId);
        }
        VariantesPlatoDao dao = new VariantesPlatoDao();
        return chkVerVariantesInactivas.isSelected()
                ? dao.listarTodosPorPlato(platoId)
                : dao.listarActivosPorPlato(platoId);
    }

    private int guardarOModificarGrupo(SolicitudGuardarGrupoVarianteDto sol) {
        if (adaptadorHttp != null) {
            return sol.id() == null ? adaptadorHttp.guardarGrupo(sol) : adaptadorHttp.modificarGrupo(sol);
        }
        return new VariantesPlatoDao().guardarGrupo(sol);
    }

    private void eliminarGrupoRemotoOLocal(int idGrupo) {
        if (adaptadorHttp != null) {
            adaptadorHttp.eliminarGrupo(idGrupo);
        } else {
            new VariantesPlatoDao().eliminarGrupo(idGrupo);
        }
    }

    private int guardarOModificarOpcion(SolicitudGuardarOpcionVarianteDto sol) {
        if (adaptadorHttp != null) {
            return sol.id() == null ? adaptadorHttp.guardarOpcion(sol) : adaptadorHttp.modificarOpcion(sol);
        }
        return new VariantesPlatoDao().guardarOpcion(sol);
    }

    private void eliminarOpcionRemotoOLocal(int idOpcion) {
        if (adaptadorHttp != null) {
            adaptadorHttp.eliminarOpcion(idOpcion);
        } else {
            new VariantesPlatoDao().eliminarOpcion(idOpcion);
        }
    }

    private void setCargando(boolean cargando, String mensaje) {
        if (mensaje != null) {
            lblEstado.setText(mensaje);
        }
        btnGuardarGrupo.setEnabled(!cargando);
        btnNuevoGrupo.setEnabled(!cargando);
        btnEliminarGrupo.setEnabled(!cargando);
        btnAgregarOpcionesRapidas.setEnabled(!cargando);
        btnGuardarOpcion.setEnabled(!cargando);
        btnEliminarOpcion.setEnabled(!cargando);
        btnCopiarPlato.setEnabled(!cargando && !otrosPlatos.isEmpty());
    }

    private void registrarCambioYRecargar(String mensajeEstado, Integer grupoASeleccionar) {
        huboCambios = true;
        if (mensajeEstado != null) {
            lblEstado.setText(mensajeEstado);
        }
        RefrescoVistas.notificar(RefrescoVistas.PLATOS);
        cargarVariantesAsync(grupoASeleccionar);
    }

    private void mostrarError(String prefijo, Exception ex) {
        Throwable causa = ex.getCause() != null ? ex.getCause() : ex;
        String msg = causa.getMessage() != null ? causa.getMessage() : causa.getClass().getSimpleName();
        JOptionPane.showMessageDialog(this, prefijo + ": " + msg, "Variantes", JOptionPane.WARNING_MESSAGE);
    }
}
