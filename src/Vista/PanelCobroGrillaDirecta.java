package Vista;

import Servicio.MotorCobroGrillaDirecta;
import Servicio.MotorCobroGrillaDirecta.EstadoCobro;
import Servicio.MotorCobroGrillaDirecta.ResultadoAtajo;
import Servicio.PlanPagosCobro.Linea;
import Servicio.PlanPagosCobro.Metodo;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.border.LineBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.*;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.math.BigDecimal;
import java.util.EnumMap;
import java.util.Map;

/**
 * Pantalla C ({@code GRILLA_DIRECTA}): Grilla Directa POS de alta velocidad con botón
 * {@code = Resto}, campos contextuales colapsables por fila y máquina de estados
 * {@code isDefaultPreload} respaldada por {@link MotorCobroGrillaDirecta}.
 */
public final class PanelCobroGrillaDirecta extends JPanel {

    private static final Color COLOR_TEXTO = new Color(44, 62, 80);
    private static final Color COLOR_BORDE = new Color(213, 221, 229);
    private static final Color COLOR_ACTIVO = new Color(241, 196, 15);
    private static final Color COLOR_ERROR = new Color(192, 57, 43);
    private static final Color COLOR_ERROR_BG = new Color(253, 237, 236);

    private final MotorCobroGrillaDirecta motor;
    private final Runnable onCambioEstado;
    private final Runnable onSolicitarCobro;
    private final Runnable onSolicitarCortesia;

    private final Map<Metodo, FilaGrilla> filas = new EnumMap<>(Metodo.class);
    private JPanel pnlFilas;
    private JButton btnCortesia;
    private Metodo metodoEnfocado = Metodo.EFECTIVO_USD;
    private boolean sincronizandoUi = false;
    private boolean habilitado = true;
    private final Map<Metodo, String> erroresFormato = new EnumMap<>(Metodo.class);

    public PanelCobroGrillaDirecta(
            BigDecimal totalUsd,
            BigDecimal totalBs,
            BigDecimal tasaCambio,
            boolean tasaValida,
            Runnable onCambioEstado,
            Runnable onSolicitarCobro,
            Runnable onSolicitarCortesia) {
        this.motor = new MotorCobroGrillaDirecta(totalUsd, totalBs, tasaCambio, tasaValida);
        this.motor.inicializarPrecargaPorDefecto();
        this.onCambioEstado = onCambioEstado;
        this.onSolicitarCobro = onSolicitarCobro;
        this.onSolicitarCortesia = onSolicitarCortesia;

        construirUi();
        sincronizarTodoDesdeMotor();
    }

    public MotorCobroGrillaDirecta motor() {
        return motor;
    }

    private void construirUi() {
        setName("panelCobroGrillaDirecta");
        setLayout(new BorderLayout(0, 6));
        setBackground(Color.WHITE);
        setBorder(BorderFactory.createCompoundBorder(
                new LineBorder(COLOR_BORDE, 1, true), new EmptyBorder(8, 10, 8, 10)));

        JLabel titulo = new JLabel("GRILLA DIRECTA POS  (F2–F6, F9 atajos · '= Resto' liquida saldo · ENTER cobra)");
        titulo.setFont(new Font("Segoe UI", Font.BOLD, 11));
        titulo.setForeground(COLOR_TEXTO);
        add(titulo, BorderLayout.NORTH);

        pnlFilas = new JPanel();
        pnlFilas.setLayout(new BoxLayout(pnlFilas, BoxLayout.Y_AXIS));
        pnlFilas.setOpaque(false);

        for (Metodo m : MotorCobroGrillaDirecta.METODOS_GRILLA) {
            FilaGrilla fila = new FilaGrilla(m);
            filas.put(m, fila);
            pnlFilas.add(fila.contenedor);
            pnlFilas.add(Box.createVerticalStrut(4));
        }

        JScrollPane scroll = new JScrollPane(pnlFilas,
                ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setName("scrollGrillaFilas");
        scroll.setBorder(null);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        add(scroll, BorderLayout.CENTER);

        // Acción aislada fuera de la grilla numérica: Cortesía (F7)
        JPanel pie = new JPanel(new BorderLayout(8, 0));
        pie.setOpaque(false);
        pie.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, COLOR_BORDE),
                new EmptyBorder(6, 0, 0, 0)));

        btnCortesia = new JButton("Cortesía (F7) — Cubre 100% con permiso y motivo");
        btnCortesia.setName("btnGrillaCortesia");
        btnCortesia.setFont(new Font("Segoe UI", Font.BOLD, 12));
        btnCortesia.setFocusable(false);
        btnCortesia.setCursor(new Cursor(Cursor.HAND_CURSOR));
        Sistema.botonSolido(btnCortesia, new Color(211, 84, 0), Color.WHITE);
        btnCortesia.addActionListener(e -> {
            if (habilitado && onSolicitarCortesia != null) {
                onSolicitarCortesia.run();
            }
        });
        pie.add(btnCortesia, BorderLayout.CENTER);
        add(pie, BorderLayout.SOUTH);
    }

    // ================================================================= API para DialogoCobroPedido

    public EstadoCobro estadoActual() {
        if (!erroresFormato.isEmpty()) {
            String err = erroresFormato.values().iterator().next();
            return new EstadoCobro(java.util.List.of(), motor.totalUsdCents(), motor.totalBsCents(),
                    0L, 0L, motor.totalUsdCents(), motor.totalBsCents(), 0L, 0L,
                    false, false, false, err, null, motor.isDefaultPreload(), motor.metodoActivo());
        }
        return motor.evaluar();
    }

    public boolean hayPagosManuales() {
        EstadoCobro est = motor.evaluar();
        if (est.motivoCortesia() != null && !est.motivoCortesia().isBlank()) {
            return true;
        }
        if (motor.isDefaultPreload()) {
            return false;
        }
        return !est.lineas().isEmpty();
    }

    public void aplicarCortesia(String motivo) {
        motor.aplicarCortesia(motivo);
        erroresFormato.clear();
        sincronizarTodoDesdeMotor();
        notificarHost();
    }

    public void quitarLinea(int indice) {
        if (!habilitado) {
            return;
        }
        EstadoCobro est = motor.evaluar();
        if (est.motivoCortesia() != null) {
            motor.cancelarCortesia();
            sincronizarTodoDesdeMotor();
            notificarHost();
            return;
        }
        if (indice < 0 || indice >= est.lineas().size()) {
            return;
        }
        Linea l = est.lineas().get(indice);
        motor.limpiarFila(l.metodo());
        erroresFormato.remove(l.metodo());
        sincronizarTodoDesdeMotor();
        notificarHost();
    }

    public void manejarAtajoMetodo(Metodo m) {
        if (!habilitado || m == null) {
            return;
        }
        if (m == Metodo.CORTESIA) {
            if (onSolicitarCortesia != null) {
                onSolicitarCortesia.run();
            }
            return;
        }
        ResultadoAtajo res = motor.seleccionarPorAtajo(m);
        if (!res.aplicado()) {
            return;
        }
        erroresFormato.remove(m);
        metodoEnfocado = m;
        sincronizarTodoDesdeMotor();
        FilaGrilla fila = filas.get(m);
        if (fila != null) {
            fila.txtMonto.requestFocusInWindow();
            if (res.seleccionarTexto()) {
                fila.txtMonto.selectAll();
            }
            SwingUtilities.invokeLater(() -> pnlFilas.scrollRectToVisible(fila.contenedor.getBounds()));
        }
        notificarHost();
    }

    public void enfocarInicial() {
        metodoEnfocado = motor.metodoActivo();
        FilaGrilla fila = filas.get(metodoEnfocado);
        if (fila == null) {
            fila = filas.get(Metodo.EFECTIVO_USD);
        }
        if (fila != null) {
            fila.txtMonto.requestFocusInWindow();
            fila.txtMonto.selectAll();
        }
        actualizarVisibilidadContextual();
    }

    public void setHabilitado(boolean valor) {
        this.habilitado = valor;
        sincronizarTodoDesdeMotor();
    }

    public void aplicarEscalaTexto() {
        EscalaTexto.aplicar(this);
        for (FilaGrilla fila : filas.values()) {
            fila.ajustarDimensionesEscala();
        }
        revalidate();
        repaint();
    }

    // ================================================================= sincronización UI <-> Motor

    private void sincronizarTodoDesdeMotor() {
        sincronizandoUi = true;
        try {
            EstadoCobro estado = estadoActual();
            btnCortesia.setEnabled(habilitado && motor.isTasaValida());
            for (Metodo m : MotorCobroGrillaDirecta.METODOS_GRILLA) {
                FilaGrilla f = filas.get(m);
                if (f != null) {
                    f.sincronizarDesdeMotor(estado);
                }
            }
        } finally {
            sincronizandoUi = false;
        }
        actualizarVisibilidadContextual();
    }

    private void actualizarVisibilidadContextual() {
        for (Metodo m : MotorCobroGrillaDirecta.METODOS_GRILLA) {
            FilaGrilla f = filas.get(m);
            if (f != null) {
                f.actualizarContextual();
            }
        }
        pnlFilas.revalidate();
        pnlFilas.repaint();
    }

    private void notificarHost() {
        if (onCambioEstado != null) {
            onCambioEstado.run();
        }
    }

    private static Color colorMetodo(Metodo m) {
        return switch (m) {
            case EFECTIVO_USD -> new Color(39, 174, 96);
            case EFECTIVO_BS -> new Color(41, 128, 185);
            case TARJETA -> new Color(52, 73, 94);
            case PAGO_MOVIL -> new Color(142, 68, 173);
            case TRANSFERENCIA -> new Color(22, 160, 133);
            case CASHEA -> new Color(183, 138, 16);
            case CORTESIA -> new Color(211, 84, 0);
        };
    }

    private static String atajoMetodo(Metodo m) {
        return switch (m) {
            case EFECTIVO_USD -> "F2";
            case EFECTIVO_BS -> "F3";
            case TARJETA -> "F4";
            case PAGO_MOVIL -> "F5";
            case TRANSFERENCIA -> "F6";
            case CASHEA -> "F9";
            case CORTESIA -> "F7";
        };
    }

    // ================================================================= fila individual POS

    private final class FilaGrilla {
        final Metodo metodo;
        final JPanel contenedor;
        final JLabel badge;
        final JTextField txtMonto;
        final JButton btnResto;
        final JButton btnLimpiar;
        final JPanel panelContextual;
        JTextField txtReferencia;
        JSpinner spnCuotas;

        FilaGrilla(Metodo metodo) {
            this.metodo = metodo;

            contenedor = new JPanel();
            contenedor.setName("filaGrilla_" + metodo.name());
            contenedor.setLayout(new BoxLayout(contenedor, BoxLayout.Y_AXIS));
            contenedor.setBackground(new Color(250, 252, 254));
            contenedor.setBorder(BorderFactory.createCompoundBorder(
                    new LineBorder(COLOR_BORDE, 1, true), new EmptyBorder(5, 8, 5, 8)));
            contenedor.setAlignmentX(Component.LEFT_ALIGNMENT);

            // Estructura fija: [Badge Atajo + Nombre] [Prefijo $/Bs + Input] [= Resto] [×]
            JPanel filaPrincipal = new JPanel(new GridBagLayout());
            filaPrincipal.setOpaque(false);
            filaPrincipal.setAlignmentX(Component.LEFT_ALIGNMENT);
            GridBagConstraints gc = new GridBagConstraints();
            gc.gridy = 0;
            gc.insets = new Insets(0, 3, 0, 3);
            gc.fill = GridBagConstraints.HORIZONTAL;

            badge = new JLabel(atajoMetodo(metodo) + "  " + metodo.nombreCorto());
            badge.setFont(new Font("Segoe UI", Font.BOLD, 12));
            badge.setForeground(Color.WHITE);
            badge.setOpaque(true);
            badge.setBackground(colorMetodo(metodo));
            badge.setBorder(new EmptyBorder(4, 8, 4, 8));
            badge.setPreferredSize(new Dimension(EscalaTexto.tamano(162), EscalaTexto.tamano(28)));
            gc.gridx = 0;
            gc.weightx = 0;
            filaPrincipal.add(badge, gc);

            JLabel prefijo = new JLabel(metodo.enUsd() ? "$" : "Bs");
            prefijo.setFont(new Font("Segoe UI", Font.BOLD, 13));
            prefijo.setForeground(metodo.enUsd() ? new Color(30, 132, 73) : new Color(36, 113, 163));
            gc.gridx = 1;
            filaPrincipal.add(prefijo, gc);

            txtMonto = new JTextField(10);
            txtMonto.setName("txtGrillaMonto_" + metodo.name());
            txtMonto.getAccessibleContext().setAccessibleName("Monto " + metodo.nombreCorto());
            txtMonto.setFont(new Font("Segoe UI", Font.BOLD, 15));
            txtMonto.setHorizontalAlignment(JTextField.RIGHT);
            txtMonto.setToolTipText("Monto en " + (metodo.enUsd() ? "USD ($)" : "Bolívares (Bs)")
                    + " · ENTER cobra si el saldo está cubierto");
            txtMonto.addActionListener(e -> {
                if (habilitado && estadoActual().puedeCobrar() && onSolicitarCobro != null) {
                    onSolicitarCobro.run();
                }
            });
            txtMonto.addFocusListener(new FocusAdapter() {
                @Override
                public void focusGained(FocusEvent e) {
                    metodoEnfocado = metodo;
                    txtMonto.selectAll();
                    actualizarVisibilidadContextual();
                }
            });
            txtMonto.getDocument().addDocumentListener(new DocumentListener() {
                @Override public void insertUpdate(DocumentEvent e) { alEditarMonto(); }
                @Override public void removeUpdate(DocumentEvent e) { alEditarMonto(); }
                @Override public void changedUpdate(DocumentEvent e) { alEditarMonto(); }
            });
            gc.gridx = 2;
            gc.weightx = 1.0;
            filaPrincipal.add(txtMonto, gc);

            btnResto = new JButton("= Resto");
            btnResto.setName("btnGrillaResto_" + metodo.name());
            btnResto.setFont(new Font("Segoe UI", Font.BOLD, 11));
            btnResto.setFocusable(false);
            btnResto.setMargin(new Insets(3, 8, 3, 8));
            Sistema.botonSolido(btnResto, new Color(0, 115, 115), Color.WHITE);
            btnResto.setToolTipText("Asignar o sumar el saldo pendiente exacto en " + metodo.nombreCorto());
            btnResto.addActionListener(e -> {
                if (!habilitado) return;
                erroresFormato.remove(metodo);
                metodoEnfocado = metodo;
                if (motor.aplicarResto(metodo)) {
                    sincronizarTodoDesdeMotor();
                    txtMonto.requestFocusInWindow();
                    txtMonto.selectAll();
                    notificarHost();
                }
            });
            gc.gridx = 3;
            gc.weightx = 0;
            filaPrincipal.add(btnResto, gc);

            btnLimpiar = new JButton("×");
            btnLimpiar.setName("btnGrillaLimpiar_" + metodo.name());
            btnLimpiar.getAccessibleContext().setAccessibleName("Limpiar " + metodo.nombreCorto());
            btnLimpiar.setFont(new Font("Segoe UI", Font.BOLD, 14));
            btnLimpiar.setFocusable(false);
            btnLimpiar.setMargin(new Insets(2, 8, 2, 8));
            btnLimpiar.setToolTipText("Poner en 0 y limpiar los datos de " + metodo.nombreCorto());
            btnLimpiar.addActionListener(e -> {
                if (!habilitado) return;
                erroresFormato.remove(metodo);
                motor.limpiarFila(metodo);
                sincronizarTodoDesdeMotor();
                notificarHost();
            });
            gc.gridx = 4;
            filaPrincipal.add(btnLimpiar, gc);

            contenedor.add(filaPrincipal);

            panelContextual = construirPanelContextual(metodo);
            if (panelContextual != null) {
                panelContextual.setName("pnlGrillaContextual_" + metodo.name());
                panelContextual.setVisible(false);
                contenedor.add(panelContextual);
            }
            ajustarDimensionesEscala();
        }

        private JPanel construirPanelContextual(Metodo m) {
            return switch (m) {
                case EFECTIVO_USD -> {
                    JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 3));
                    p.setOpaque(false);
                    p.setAlignmentX(Component.LEFT_ALIGNMENT);
                    p.add(crearChipFijo("$50", "btnGrillaUsd50", () -> aplicarMontoFijoUsd(5000L)));
                    p.add(crearChipFijo("$100", "btnGrillaUsd100", () -> aplicarMontoFijoUsd(10000L)));
                    JButton exacto = crearChipFijo("Exacto", "btnGrillaUsdExacto", () -> {
                        if (!habilitado) return;
                        erroresFormato.remove(Metodo.EFECTIVO_USD);
                        motor.limpiarFila(Metodo.EFECTIVO_USD);
                        motor.aplicarResto(Metodo.EFECTIVO_USD);
                        metodoEnfocado = Metodo.EFECTIVO_USD;
                        sincronizarTodoDesdeMotor();
                        notificarHost();
                    });
                    Sistema.botonSolido(exacto, new Color(0, 102, 102), Color.WHITE);
                    p.add(exacto);
                    for (int val : new int[]{5, 10, 20, 50, 100}) {
                        p.add(crearChipFijo("+$" + val, "btnGrillaUsdMas" + val, () -> {
                            if (!habilitado) return;
                            erroresFormato.remove(Metodo.EFECTIVO_USD);
                            motor.sumarMontoManual(Metodo.EFECTIVO_USD, val * 100L);
                            metodoEnfocado = Metodo.EFECTIVO_USD;
                            sincronizarTodoDesdeMotor();
                            notificarHost();
                        }));
                    }
                    yield p;
                }
                case EFECTIVO_BS -> {
                    JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 3));
                    p.setOpaque(false);
                    p.setAlignmentX(Component.LEFT_ALIGNMENT);
                    JButton exactoBs = crearChipFijo("Exacto Bs", "btnGrillaBsExacto", () -> {
                        if (!habilitado) return;
                        erroresFormato.remove(Metodo.EFECTIVO_BS);
                        motor.limpiarFila(Metodo.EFECTIVO_BS);
                        motor.aplicarResto(Metodo.EFECTIVO_BS);
                        metodoEnfocado = Metodo.EFECTIVO_BS;
                        sincronizarTodoDesdeMotor();
                        notificarHost();
                    });
                    Sistema.botonSolido(exactoBs, new Color(41, 128, 185), Color.WHITE);
                    p.add(exactoBs);
                    p.add(crearChipFijo("Limpiar", "btnGrillaBsLimpiar", () -> {
                        if (!habilitado) return;
                        erroresFormato.remove(Metodo.EFECTIVO_BS);
                        motor.limpiarFila(Metodo.EFECTIVO_BS);
                        sincronizarTodoDesdeMotor();
                        notificarHost();
                    }));
                    yield p;
                }
                case PAGO_MOVIL, TRANSFERENCIA -> {
                    JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 3));
                    p.setOpaque(false);
                    p.setAlignmentX(Component.LEFT_ALIGNMENT);
                    JLabel lbl = new JLabel("Referencia:");
                    lbl.setFont(new Font("Segoe UI", Font.PLAIN, 11));
                    lbl.setForeground(COLOR_TEXTO);
                    txtReferencia = new JTextField(16);
                    txtReferencia.setName("txtGrillaRef_" + m.name());
                    txtReferencia.setFont(new Font("Segoe UI", Font.PLAIN, 11));
                    txtReferencia.addFocusListener(new FocusAdapter() {
                        @Override public void focusGained(FocusEvent e) {
                            metodoEnfocado = m;
                            actualizarVisibilidadContextual();
                        }
                    });
                    txtReferencia.addActionListener(e -> {
                        if (habilitado && estadoActual().puedeCobrar() && onSolicitarCobro != null) {
                            onSolicitarCobro.run();
                        }
                    });
                    txtReferencia.getDocument().addDocumentListener(new DocumentListener() {
                        @Override public void insertUpdate(DocumentEvent e) { alEditarReferencia(); }
                        @Override public void removeUpdate(DocumentEvent e) { alEditarReferencia(); }
                        @Override public void changedUpdate(DocumentEvent e) { alEditarReferencia(); }
                    });
                    p.add(lbl);
                    p.add(txtReferencia);
                    yield p;
                }
                case CASHEA -> {
                    JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 3));
                    p.setOpaque(false);
                    p.setAlignmentX(Component.LEFT_ALIGNMENT);
                    JLabel lblCuotas = new JLabel("Cuotas Cashea:");
                    lblCuotas.setFont(new Font("Segoe UI", Font.PLAIN, 11));
                    lblCuotas.setForeground(COLOR_TEXTO);
                    spnCuotas = new JSpinner(new SpinnerNumberModel(1, 1, 36, 1));
                    spnCuotas.setName("spnGrillaCuotasCashea");
                    spnCuotas.setToolTipText("Número de cuotas acordadas en Cashea (1 a 36)");
                    spnCuotas.addChangeListener(e -> {
                        if (!sincronizandoUi) {
                            motor.establecerCuotasCashea(((Number) spnCuotas.getValue()).intValue());
                            notificarHost();
                        }
                    });
                    JLabel lblRef = new JLabel("Referencia:");
                    lblRef.setFont(new Font("Segoe UI", Font.PLAIN, 11));
                    lblRef.setForeground(COLOR_TEXTO);
                    txtReferencia = new JTextField(13);
                    txtReferencia.setName("txtGrillaRef_CASHEA");
                    txtReferencia.setFont(new Font("Segoe UI", Font.PLAIN, 11));
                    txtReferencia.addFocusListener(new FocusAdapter() {
                        @Override public void focusGained(FocusEvent e) {
                            metodoEnfocado = Metodo.CASHEA;
                            actualizarVisibilidadContextual();
                        }
                    });
                    txtReferencia.addActionListener(e -> {
                        if (habilitado && estadoActual().puedeCobrar() && onSolicitarCobro != null) {
                            onSolicitarCobro.run();
                        }
                    });
                    txtReferencia.getDocument().addDocumentListener(new DocumentListener() {
                        @Override public void insertUpdate(DocumentEvent e) { alEditarReferencia(); }
                        @Override public void removeUpdate(DocumentEvent e) { alEditarReferencia(); }
                        @Override public void changedUpdate(DocumentEvent e) { alEditarReferencia(); }
                    });
                    p.add(lblCuotas);
                    p.add(spnCuotas);
                    p.add(lblRef);
                    p.add(txtReferencia);
                    yield p;
                }
                case TARJETA, CORTESIA -> null;
            };
        }

        private JButton crearChipFijo(String texto, String nombre, Runnable accion) {
            JButton b = new JButton(texto);
            b.setName(nombre);
            b.setFont(new Font("Segoe UI", Font.BOLD, 10));
            b.setFocusable(false);
            b.setMargin(new Insets(1, 6, 1, 6));
            b.setBackground(new Color(235, 245, 251));
            b.setForeground(new Color(21, 67, 96));
            b.addActionListener(e -> accion.run());
            return b;
        }

        private void aplicarMontoFijoUsd(long usdCents) {
            if (!habilitado) return;
            erroresFormato.remove(Metodo.EFECTIVO_USD);
            motor.establecerMontoManual(Metodo.EFECTIVO_USD, usdCents);
            metodoEnfocado = Metodo.EFECTIVO_USD;
            sincronizarTodoDesdeMotor();
            notificarHost();
        }

        private void alEditarMonto() {
            if (sincronizandoUi) {
                return;
            }
            String texto = txtMonto.getText();
            try {
                long centimos = MotorCobroGrillaDirecta.parsearACentimosPermitirCero(texto);
                erroresFormato.remove(metodo);
                motor.establecerMontoManual(metodo, centimos);
                metodoEnfocado = metodo;
            } catch (NumberFormatException ex) {
                erroresFormato.put(metodo, "Monto inválido en " + metodo.nombreCorto() + ": use hasta 2 decimales positivos.");
            }
            actualizarEstilosSinSobrescribirTexto();
            actualizarVisibilidadContextual();
            notificarHost();
        }

        private void alEditarReferencia() {
            if (sincronizandoUi || txtReferencia == null) {
                return;
            }
            motor.establecerReferencia(metodo, txtReferencia.getText());
            notificarHost();
        }

        void sincronizarDesdeMotor(EstadoCobro estado) {
            long cents = motor.montoCentsDe(metodo);
            String esperado = cents > 0L ? MotorCobroGrillaDirecta.desdeCentimos(cents).toPlainString() : "";
            if (!esperado.equals(txtMonto.getText())) {
                txtMonto.setText(esperado);
            }
            if (txtReferencia != null) {
                String ref = motor.referenciaDe(metodo);
                if (!ref.equals(txtReferencia.getText())) {
                    txtReferencia.setText(ref);
                }
            }
            if (spnCuotas != null && ((Number) spnCuotas.getValue()).intValue() != motor.cuotasCashea()) {
                spnCuotas.setValue(motor.cuotasCashea());
            }
            aplicarHabilitacionYEstilo(estado);
        }

        private void actualizarEstilosSinSobrescribirTexto() {
            EstadoCobro estado = estadoActual();
            for (FilaGrilla f : filas.values()) {
                f.aplicarHabilitacionYEstilo(estado);
            }
        }

        private void aplicarHabilitacionYEstilo(EstadoCobro estado) {
            boolean disponible = habilitado && (motor.isTasaValida() || metodo.enUsd());
            txtMonto.setEnabled(disponible);
            if (txtReferencia != null) {
                txtReferencia.setEnabled(disponible);
            }
            if (spnCuotas != null) {
                spnCuotas.setEnabled(disponible);
            }
            boolean tieneError = erroresFormato.containsKey(metodo);
            long monto = motor.montoCentsDe(metodo);
            boolean hayFaltante = estado.valido()
                    && (metodo.enUsd() ? estado.pendienteUsdCents() > 0L : estado.pendienteBsCents() > 0L);
            btnResto.setEnabled(disponible && (motor.isDefaultPreload() || hayFaltante));
            btnLimpiar.setEnabled(disponible && (monto > 0L || tieneError
                    || (txtReferencia != null && !txtReferencia.getText().isBlank())));

            txtMonto.setBackground(tieneError ? COLOR_ERROR_BG : Color.WHITE);
            boolean activa = metodo == metodoEnfocado || monto > 0L;
            Color bordeColor = tieneError ? COLOR_ERROR : (metodo == metodoEnfocado ? COLOR_ACTIVO
                    : (monto > 0L ? colorMetodo(metodo) : COLOR_BORDE));
            contenedor.setBorder(BorderFactory.createCompoundBorder(
                    new LineBorder(bordeColor, activa ? 2 : 1, true),
                    new EmptyBorder(5, 8, 5, 8)));
        }

        void actualizarContextual() {
            if (panelContextual == null) {
                return;
            }
            boolean disponible = motor.isTasaValida() || metodo.enUsd();
            boolean visible = disponible && (metodo == metodoEnfocado || motor.montoCentsDe(metodo) > 0L);
            if (panelContextual.isVisible() != visible) {
                panelContextual.setVisible(visible);
            }
        }

        void ajustarDimensionesEscala() {
            badge.setPreferredSize(new Dimension(EscalaTexto.tamano(162), EscalaTexto.tamano(28)));
            badge.setMinimumSize(new Dimension(EscalaTexto.tamano(162), EscalaTexto.tamano(26)));
            txtMonto.setPreferredSize(new Dimension(EscalaTexto.tamano(120), EscalaTexto.tamano(30)));
            if (spnCuotas != null) {
                spnCuotas.setPreferredSize(new Dimension(EscalaTexto.tamano(60), EscalaTexto.tamano(26)));
            }
        }
    }
}
