package Vista;

import Servicio.MotorCobroGrillaDirecta;
import Servicio.MotorCobroGrillaDirecta.EntradaFila;
import Servicio.MotorCobroGrillaDirecta.EstadoCobro;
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
import java.util.ArrayList;
import java.util.List;

/**
 * Pantalla B ({@code MULTIMETODO}): planilla directa de pagos combinados.
 *
 * <p>Muestra todos los métodos de pago simultáneamente con conversión bidireccional en vivo
 * ({@code $ ↔ Bs}), botón {@code = Resto} en cada fila, referencia y cuotas de Cashea en línea,
 * y soporte para añadir filas repetidas (por ejemplo, dos Pago Móvil en la misma factura).
 * Reconcilia mediante el motor puro {@link MotorCobroGrillaDirecta}.</p>
 */
public final class PanelCobroMultimetodo extends JPanel {

    private static final Color COLOR_TEXTO = new Color(44, 62, 80);
    private static final Color COLOR_BORDE = new Color(213, 221, 229);
    private static final Color COLOR_BORDE_ACTIVO = new Color(0, 128, 128);
    private static final Color COLOR_ERROR_BG = new Color(253, 237, 236);

    private static final List<Metodo> METODOS_INICIALES = List.of(
            Metodo.EFECTIVO_USD,
            Metodo.CASHEA,
            Metodo.PAGO_MOVIL,
            Metodo.TARJETA,
            Metodo.EFECTIVO_BS,
            Metodo.TRANSFERENCIA
    );

    private final long totalUsdCents;
    private final long totalBsCents;
    private final long tasaDiezmilesimas;
    private final boolean tasaValida;
    private final Runnable onCambioEstado;
    private final Runnable onSolicitarCobro;
    private final Runnable onSolicitarCortesia;

    private final List<FilaUi> filas = new ArrayList<>();
    private JPanel pnlFilas;
    private JButton btnAgregarFila;
    private JButton btnDividirN;
    private JButton btnLimpiarTodo;
    private JButton btnCortesia;
    private JLabel lblResumenPagado;

    private Metodo metodoActivo = Metodo.EFECTIVO_USD;
    private String motivoCortesia;
    private boolean sincronizando = false;
    private boolean habilitado = true;
    private boolean hayErrorFormato = false;
    private String mensajeErrorFormato;
    private int contadorFilas = 0;

    public PanelCobroMultimetodo(
            BigDecimal totalUsd,
            BigDecimal totalBs,
            BigDecimal tasaCambio,
            boolean tasaValida,
            Runnable onCambioEstado,
            Runnable onSolicitarCobro,
            Runnable onSolicitarCortesia) {
        this.totalUsdCents = MotorCobroGrillaDirecta.aCentimos(totalUsd);
        this.totalBsCents = MotorCobroGrillaDirecta.aCentimos(totalBs);
        this.tasaDiezmilesimas = MotorCobroGrillaDirecta.aDiezmilesimas(tasaCambio);
        this.tasaValida = tasaValida;
        this.onCambioEstado = onCambioEstado;
        this.onSolicitarCobro = onSolicitarCobro;
        this.onSolicitarCortesia = onSolicitarCortesia;

        construirUi();
        for (Metodo m : METODOS_INICIALES) {
            agregarFila(m, false);
        }
        actualizarVistaInterna();
    }

    private void construirUi() {
        setName("panelCobroMultimetodo");
        setLayout(new BorderLayout(0, 6));
        setBackground(Color.WHITE);
        setBorder(BorderFactory.createCompoundBorder(
                new LineBorder(COLOR_BORDE, 1, true), new EmptyBorder(8, 10, 8, 10)));

        JPanel cabecera = new JPanel(new BorderLayout(6, 0));
        cabecera.setOpaque(false);
        JLabel titulo = new JLabel("PLANILLA MULTIMÉTODO  (escriba en $ o Bs · '= Resto' cierra el saldo)");
        titulo.setFont(new Font("Segoe UI", Font.BOLD, 11));
        titulo.setForeground(COLOR_TEXTO);
        cabecera.add(titulo, BorderLayout.WEST);

        JPanel accionesTop = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        accionesTop.setOpaque(false);

        btnAgregarFila = new JButton("+ Otro pago");
        btnAgregarFila.setName("btnMultiAgregarFila");
        btnAgregarFila.setFont(new Font("Segoe UI", Font.BOLD, 11));
        btnAgregarFila.setFocusable(false);
        btnAgregarFila.setToolTipText("Agregar otra fila (útil para 2 Pago Móvil o 2 tarjetas en la misma cuenta)");
        btnAgregarFila.addActionListener(e -> mostrarMenuAgregarFila());
        accionesTop.add(btnAgregarFila);

        btnDividirN = new JButton("÷ N");
        btnDividirN.setName("btnMultiDividirN");
        btnDividirN.setFont(new Font("Segoe UI", Font.BOLD, 11));
        btnDividirN.setFocusable(false);
        btnDividirN.setToolTipText("Calcular cuota equitativa sobre el saldo pendiente (2 a 50 personas, sin IGTF)");
        btnDividirN.addActionListener(e -> solicitarDivisionEquitativaUi());
        accionesTop.add(btnDividirN);

        btnLimpiarTodo = new JButton("Limpiar");
        btnLimpiarTodo.setName("btnMultiLimpiarTodo");
        btnLimpiarTodo.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        btnLimpiarTodo.setFocusable(false);
        btnLimpiarTodo.setToolTipText("Poner todos los montos en cero");
        btnLimpiarTodo.addActionListener(e -> limpiarTodo());
        accionesTop.add(btnLimpiarTodo);

        cabecera.add(accionesTop, BorderLayout.EAST);
        add(cabecera, BorderLayout.NORTH);

        pnlFilas = new JPanel();
        pnlFilas.setLayout(new BoxLayout(pnlFilas, BoxLayout.Y_AXIS));
        pnlFilas.setOpaque(false);

        JScrollPane scroll = new JScrollPane(pnlFilas,
                ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setName("scrollMultiFilas");
        scroll.setBorder(null);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        add(scroll, BorderLayout.CENTER);

        JPanel pie = new JPanel(new BorderLayout(8, 0));
        pie.setOpaque(false);
        pie.setBorder(new EmptyBorder(4, 0, 0, 0));

        btnCortesia = new JButton("Cortesía (F7)");
        btnCortesia.setName("btnMultiCortesia");
        btnCortesia.setFont(new Font("Segoe UI", Font.BOLD, 11));
        btnCortesia.setFocusable(false);
        Sistema.botonSolido(btnCortesia, new Color(211, 84, 0), Color.WHITE);
        btnCortesia.setToolTipText("Aplicar cortesía de la casa por el 100% de la cuenta (requiere permiso y motivo)");
        btnCortesia.addActionListener(e -> {
            if (habilitado && onSolicitarCortesia != null) {
                onSolicitarCortesia.run();
            }
        });
        pie.add(btnCortesia, BorderLayout.WEST);

        lblResumenPagado = new JLabel("Pagado: $ 0.00  /  Bs 0.00");
        lblResumenPagado.setName("lblMultiResumenPagado");
        lblResumenPagado.setFont(new Font("Segoe UI", Font.BOLD, 11));
        lblResumenPagado.setForeground(COLOR_TEXTO);
        lblResumenPagado.setHorizontalAlignment(SwingConstants.RIGHT);
        pie.add(lblResumenPagado, BorderLayout.CENTER);

        add(pie, BorderLayout.SOUTH);
    }

    private void mostrarMenuAgregarFila() {
        if (!habilitado) {
            return;
        }
        JPopupMenu menu = new JPopupMenu();
        for (Metodo m : METODOS_INICIALES) {
            JMenuItem it = new JMenuItem("+ " + m.nombreCorto() + (m.enUsd() ? " ($)" : " (Bs)"));
            it.setName("itemMultiAgregar_" + m.name());
            it.setEnabled(tasaValida || m.enUsd());
            it.addActionListener(e -> {
                FilaUi nueva = agregarFila(m, true);
                EscalaTexto.aplicar(nueva.card);
                pnlFilas.revalidate();
                pnlFilas.repaint();
                actualizarVistaInterna();
                JTextField objetivo = m.enUsd() ? nueva.txtUsd : nueva.txtBs;
                objetivo.requestFocusInWindow();
                SwingUtilities.invokeLater(() -> pnlFilas.scrollRectToVisible(nueva.card.getBounds()));
                notificarHost();
            });
            menu.add(it);
        }
        menu.show(btnAgregarFila, 0, btnAgregarFila.getHeight());
    }

    private FilaUi agregarFila(Metodo metodo, boolean extraRemovible) {
        int id = contadorFilas++;
        FilaUi fila = new FilaUi(id, metodo, extraRemovible);
        filas.add(fila);
        pnlFilas.add(fila.card);
        pnlFilas.add(Box.createVerticalStrut(4));
        return fila;
    }

    // ================================================================= API para DialogoCobroPedido

    public EstadoCobro estadoActual() {
        if (hayErrorFormato) {
            return new EstadoCobro(List.of(), totalUsdCents, totalBsCents, 0L, 0L,
                    totalUsdCents, totalBsCents, 0L, 0L, false, false, false,
                    mensajeErrorFormato, null, false, metodoActivo);
        }
        List<EntradaFila> entradas = new ArrayList<>();
        for (FilaUi f : filas) {
            if (f.montoNativoCents > 0L) {
                String ref = MotorCobroGrillaDirecta.permiteReferencia(f.metodo) && f.txtRef != null
                        ? f.txtRef.getText() : null;
                int cuotas = f.metodo == Metodo.CASHEA && f.spnCuotas != null
                        ? ((Number) f.spnCuotas.getValue()).intValue() : 1;
                entradas.add(new EntradaFila(f.metodo, f.montoNativoCents, ref, cuotas));
            }
        }
        return MotorCobroGrillaDirecta.reconciliarFilas(
                totalUsdCents, totalBsCents, tasaDiezmilesimas, tasaValida,
                entradas, motivoCortesia, false, metodoActivo);
    }

    public boolean hayPagosManuales() {
        if (motivoCortesia != null && !motivoCortesia.isBlank()) {
            return true;
        }
        return filas.stream().anyMatch(f -> f.montoNativoCents > 0L);
    }

    public void aplicarCortesia(String motivo) {
        if (totalUsdCents <= 0L) {
            throw new IllegalStateException("No se puede cubrir una cuenta sin total positivo");
        }
        if (!tasaValida) {
            throw new IllegalStateException("No hay tasa de cambio válida: la cortesía se registra en Bs");
        }
        if (motivo == null || motivo.isBlank()) {
            throw new IllegalArgumentException("La cortesía requiere un motivo");
        }
        sincronizando = true;
        try {
            for (FilaUi f : filas) {
                f.limpiarCampos();
            }
            motivoCortesia = motivo.trim();
            hayErrorFormato = false;
            mensajeErrorFormato = null;
        } finally {
            sincronizando = false;
        }
        actualizarVistaInterna();
        notificarHost();
    }

    public void quitarLinea(int indice) {
        if (!habilitado) {
            return;
        }
        if (motivoCortesia != null) {
            motivoCortesia = null;
            actualizarVistaInterna();
            notificarHost();
            return;
        }
        EstadoCobro estado = estadoActual();
        if (indice < 0 || indice >= estado.lineas().size()) {
            return;
        }
        Linea objetivo = estado.lineas().get(indice);
        int ocurrencia = 0;
        for (int i = 0; i < indice; i++) {
            if (estado.lineas().get(i).metodo() == objetivo.metodo()) {
                ocurrencia++;
            }
        }
        int vistos = 0;
        for (FilaUi f : filas) {
            if (f.metodo == objetivo.metodo() && f.montoNativoCents > 0L) {
                if (vistos == ocurrencia) {
                    limpiarORemoverFila(f);
                    return;
                }
                vistos++;
            }
        }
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
        if (!tasaValida && !m.enUsd()) {
            return;
        }
        for (FilaUi f : filas) {
            if (f.metodo == m) {
                metodoActivo = m;
                JTextField campo = m.enUsd() ? f.txtUsd : f.txtBs;
                campo.requestFocusInWindow();
                campo.selectAll();
                SwingUtilities.invokeLater(() -> pnlFilas.scrollRectToVisible(f.card.getBounds()));
                actualizarVistaInterna();
                return;
            }
        }
    }

    public void enfocarInicial() {
        if (!filas.isEmpty()) {
            FilaUi primera = filas.get(0);
            primera.txtUsd.requestFocusInWindow();
            primera.txtUsd.selectAll();
        }
    }

    public void setHabilitado(boolean valor) {
        this.habilitado = valor;
        actualizarVistaInterna();
    }

    /**
     * Calcula la cuota equitativa {@code ÷ personas} sobre el <b>saldo restante actual</b>
     * y la precarga en una fila vacía del método activo (o añade una nueva fila si ya tiene monto),
     * sin pre-hornear IGTF y manteniendo una única factura fiscal.
     */
    public com.restaurante.shared.finanzas.CalculadoraDivisionEquitativa.ResultadoDivision
            aplicarCuotaDivisionEquitativa(int personas) {
        EstadoCobro estado = estadoActual();
        BigDecimal saldoUsd = MotorCobroGrillaDirecta.desdeCentimos(estado.pendienteUsdCents());
        BigDecimal saldoBs = MotorCobroGrillaDirecta.desdeCentimos(estado.pendienteBsCents());
        var res = com.restaurante.shared.finanzas.CalculadoraDivisionEquitativa.calcular(saldoUsd, saldoBs, personas);

        Metodo m = (metodoActivo == null || metodoActivo == Metodo.CORTESIA || (!tasaValida && !metodoActivo.enUsd()))
                ? Metodo.EFECTIVO_USD : metodoActivo;
        FilaUi destino = null;
        for (FilaUi f : filas) {
            if (f.metodo == m && f.montoNativoCents == 0L) {
                destino = f;
                break;
            }
        }
        if (destino == null) {
            agregarFila(m, true);
            destino = filas.get(filas.size() - 1);
        }
        long cuotaCents = m.enUsd()
                ? MotorCobroGrillaDirecta.aCentimos(res.cuotaUsd())
                : MotorCobroGrillaDirecta.aCentimos(res.cuotaBs());
        sincronizando = true;
        try {
            motivoCortesia = null;
            destino.fijarDesdeMontoNativo(cuotaCents);
        } finally {
            sincronizando = false;
        }
        actualizarVistaInterna();
        notificarHost();
        return res;
    }

    private void solicitarDivisionEquitativaUi() {
        if (!habilitado) return;
        Object raw = JOptionPane.showInputDialog(
                this,
                "¿Entre cuántas personas dividir el saldo restante (2 a 50)?",
                "Dividir saldo ÷ N",
                JOptionPane.PLAIN_MESSAGE,
                null,
                null,
                "2");
        if (raw == null) return;
        try {
            int n = Integer.parseInt(raw.toString().trim());
            var res = aplicarCuotaDivisionEquitativa(n);
            String notaRes = res.tieneResiduoUsd()
                    ? "\nÚltima cuota (con residuo): $" + res.ultimaCuotaUsd().toPlainString()
                            + " (Bs. " + res.ultimaCuotaBs().toPlainString() + ")"
                    : "";
            JOptionPane.showMessageDialog(this,
                    "Cuota aplicada sobre el saldo restante (÷ " + res.personas() + "):\n"
                            + "• $" + res.cuotaUsd().toPlainString() + " / Bs. " + res.cuotaBs().toPlainString()
                            + " por persona (sin IGTF)." + notaRes,
                    "Cuota equitativa ÷ " + res.personas(),
                    JOptionPane.INFORMATION_MESSAGE);
        } catch (NumberFormatException ex) {
            JOptionPane.showMessageDialog(this, "Ingrese un número entero entre 2 y 50.",
                    "Dividir saldo", JOptionPane.WARNING_MESSAGE);
        } catch (com.restaurante.shared.error.ExcepcionApi ex) {
            JOptionPane.showMessageDialog(this, ex.getMessage(),
                    "Dividir saldo", JOptionPane.WARNING_MESSAGE);
        }
    }

    public void aplicarEscalaTexto() {
        EscalaTexto.aplicar(this);
        for (FilaUi f : filas) {
            f.ajustarDimensionesEscala();
        }
        revalidate();
        repaint();
    }

    // ================================================================= lógica interna de filas

    private void limpiarTodo() {
        if (!habilitado) {
            return;
        }
        sincronizando = true;
        try {
            motivoCortesia = null;
            hayErrorFormato = false;
            mensajeErrorFormato = null;
            filas.removeIf(f -> {
                if (f.extraRemovible) {
                    pnlFilas.remove(f.card);
                    return true;
                }
                f.limpiarCampos();
                return false;
            });
        } finally {
            sincronizando = false;
        }
        reconstruirContenedorFilas();
        actualizarVistaInterna();
        notificarHost();
    }

    private void limpiarORemoverFila(FilaUi f) {
        if (!habilitado) {
            return;
        }
        sincronizando = true;
        try {
            if (f.extraRemovible) {
                filas.remove(f);
            } else {
                f.limpiarCampos();
            }
            revalidarErroresFormato();
        } finally {
            sincronizando = false;
        }
        if (f.extraRemovible) {
            reconstruirContenedorFilas();
        }
        actualizarVistaInterna();
        notificarHost();
    }

    private void reconstruirContenedorFilas() {
        pnlFilas.removeAll();
        for (FilaUi f : filas) {
            pnlFilas.add(f.card);
            pnlFilas.add(Box.createVerticalStrut(4));
        }
        pnlFilas.revalidate();
        pnlFilas.repaint();
    }

    private void aplicarRestoEnFila(FilaUi f) {
        if (!habilitado || (!tasaValida && !f.metodo.enUsd())) {
            return;
        }
        motivoCortesia = null;
        EstadoCobro estado = estadoActual();
        if (!estado.valido()) {
            return;
        }
        long faltante = f.metodo.enUsd() ? estado.pendienteUsdCents() : estado.pendienteBsCents();
        if (faltante <= 0L) {
            return;
        }
        sincronizando = true;
        try {
            long nuevo = Math.addExact(f.montoNativoCents, faltante);
            f.fijarDesdeMontoNativo(nuevo);
            metodoActivo = f.metodo;
            revalidarErroresFormato();
        } finally {
            sincronizando = false;
        }
        actualizarVistaInterna();
        notificarHost();
        JTextField foco = f.metodo.enUsd() ? f.txtUsd : f.txtBs;
        foco.requestFocusInWindow();
        foco.selectAll();
    }

    private void sumarUsdEnFila(FilaUi f, long incrementoUsdCents) {
        if (!habilitado || !f.metodo.enUsd()) {
            return;
        }
        motivoCortesia = null;
        sincronizando = true;
        try {
            long nuevo = Math.addExact(f.montoNativoCents, incrementoUsdCents);
            f.fijarDesdeMontoNativo(nuevo);
            metodoActivo = f.metodo;
            revalidarErroresFormato();
        } finally {
            sincronizando = false;
        }
        actualizarVistaInterna();
        notificarHost();
    }

    private void revalidarErroresFormato() {
        hayErrorFormato = false;
        mensajeErrorFormato = null;
        for (FilaUi f : filas) {
            if (f.errorFormato != null) {
                hayErrorFormato = true;
                mensajeErrorFormato = f.errorFormato;
                return;
            }
        }
    }

    private void actualizarVistaInterna() {
        boolean libre = habilitado;
        btnAgregarFila.setEnabled(libre);
        btnLimpiarTodo.setEnabled(libre);
        btnCortesia.setEnabled(libre && tasaValida);

        EstadoCobro estado = estadoActual();
        if (tasaValida) {
            lblResumenPagado.setText("Aplicado: $ " + estado.aplicadoUsd().toPlainString()
                    + "  /  Bs " + estado.aplicadoBs().toPlainString());
        } else {
            lblResumenPagado.setText("Aplicado: $ " + estado.aplicadoUsd().toPlainString());
        }

        for (FilaUi f : filas) {
            f.actualizarHabilitacionYEstilo(libre, estado);
        }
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

    // ================================================================= fila individual

    private final class FilaUi {
        final int id;
        final Metodo metodo;
        final boolean extraRemovible;
        final JPanel card;
        final JTextField txtUsd;
        final JTextField txtBs;
        final JButton btnResto;
        final JButton btnLimpiar;
        JTextField txtRef;
        JSpinner spnCuotas;
        final List<JButton> botonesRapidosUsd = new ArrayList<>();

        long montoNativoCents = 0L;
        String errorFormato;

        FilaUi(int id, Metodo metodo, boolean extraRemovible) {
            this.id = id;
            this.metodo = metodo;
            this.extraRemovible = extraRemovible;
            String sufijo = extraRemovible ? (metodo.name() + "_" + id) : metodo.name();

            card = new JPanel();
            card.setName("filaMulti_" + sufijo);
            card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
            card.setBackground(new Color(250, 252, 254));
            card.setBorder(BorderFactory.createCompoundBorder(
                    new LineBorder(COLOR_BORDE, 1, true), new EmptyBorder(5, 8, 5, 8)));
            card.setAlignmentX(Component.LEFT_ALIGNMENT);

            // Fila principal: [Badge Método] [$ Input] [↔] [Bs Input] [= Resto] [✕]
            JPanel superior = new JPanel(new GridBagLayout());
            superior.setOpaque(false);
            superior.setAlignmentX(Component.LEFT_ALIGNMENT);
            GridBagConstraints gc = new GridBagConstraints();
            gc.gridy = 0;
            gc.insets = new Insets(0, 2, 0, 2);
            gc.fill = GridBagConstraints.HORIZONTAL;

            JLabel badge = new JLabel(atajoMetodo(metodo) + " · " + metodo.nombreCorto());
            badge.setFont(new Font("Segoe UI", Font.BOLD, 12));
            badge.setForeground(Color.WHITE);
            badge.setOpaque(true);
            badge.setBackground(colorMetodo(metodo));
            badge.setBorder(new EmptyBorder(3, 7, 3, 7));
            gc.gridx = 0;
            gc.weightx = 0;
            superior.add(badge, gc);

            JLabel lblUsd = new JLabel("$");
            lblUsd.setFont(new Font("Segoe UI", Font.BOLD, 12));
            lblUsd.setForeground(new Color(30, 132, 73));
            gc.gridx = 1;
            superior.add(lblUsd, gc);

            txtUsd = new JTextField(7);
            txtUsd.setName("txtMultiUsd_" + sufijo);
            txtUsd.setFont(new Font("Segoe UI", Font.BOLD, 13));
            txtUsd.setHorizontalAlignment(JTextField.RIGHT);
            txtUsd.setToolTipText(metodo.enUsd()
                    ? "Monto en dólares (USD) para " + metodo.nombreCorto()
                    : "Equivalente en USD: escriba aquí y se convierte automáticamente a Bs");
            gc.gridx = 2;
            gc.weightx = 0.45;
            superior.add(txtUsd, gc);

            JLabel lblFlecha = new JLabel("↔");
            lblFlecha.setFont(new Font("Segoe UI", Font.BOLD, 11));
            lblFlecha.setForeground(new Color(120, 132, 145));
            gc.gridx = 3;
            gc.weightx = 0;
            superior.add(lblFlecha, gc);

            JLabel lblBs = new JLabel("Bs");
            lblBs.setFont(new Font("Segoe UI", Font.BOLD, 12));
            lblBs.setForeground(new Color(36, 113, 163));
            gc.gridx = 4;
            superior.add(lblBs, gc);

            txtBs = new JTextField(9);
            txtBs.setName("txtMultiBs_" + sufijo);
            txtBs.setFont(new Font("Segoe UI", Font.BOLD, 13));
            txtBs.setHorizontalAlignment(JTextField.RIGHT);
            txtBs.setEditable(!metodo.enUsd());
            if (metodo.enUsd()) {
                txtBs.setBackground(new Color(242, 245, 248));
                txtBs.setToolTipText("Equivalente informativo en Bs a la tasa oficial");
            } else {
                txtBs.setToolTipText("Monto en bolívares (Bs) para " + metodo.nombreCorto());
            }
            gc.gridx = 5;
            gc.weightx = 0.55;
            superior.add(txtBs, gc);

            btnResto = new JButton("= Resto");
            btnResto.setName("btnMultiResto_" + sufijo);
            btnResto.setFont(new Font("Segoe UI", Font.BOLD, 11));
            btnResto.setFocusable(false);
            Sistema.botonSolido(btnResto, new Color(0, 115, 115), Color.WHITE);
            btnResto.setMargin(new Insets(2, 6, 2, 6));
            btnResto.setToolTipText("Cargar el saldo pendiente exacto en " + metodo.nombreCorto());
            btnResto.addActionListener(e -> aplicarRestoEnFila(this));
            gc.gridx = 6;
            gc.weightx = 0;
            superior.add(btnResto, gc);

            btnLimpiar = new JButton("✕");
            btnLimpiar.setName("btnMultiLimpiar_" + sufijo);
            btnLimpiar.setFont(new Font("Segoe UI", Font.BOLD, 12));
            btnLimpiar.setFocusable(false);
            btnLimpiar.setMargin(new Insets(2, 6, 2, 6));
            btnLimpiar.setToolTipText(extraRemovible ? "Quitar esta fila" : "Limpiar esta fila a cero");
            btnLimpiar.addActionListener(e -> limpiarORemoverFila(this));
            gc.gridx = 7;
            superior.add(btnLimpiar, gc);

            card.add(superior);

            // Sub-barra contextual inline (billetes para USD, referencia/cuotas para electrónicos)
            if (metodo == Metodo.EFECTIVO_USD) {
                JPanel chips = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
                chips.setOpaque(false);
                chips.setAlignmentX(Component.LEFT_ALIGNMENT);
                for (int val : new int[]{5, 10, 20, 50, 100}) {
                    JButton b = new JButton("+$" + val);
                    b.setName("btnMultiUsdMas" + val + "_" + sufijo);
                    b.setFont(new Font("Segoe UI", Font.BOLD, 10));
                    b.setFocusable(false);
                    b.setMargin(new Insets(1, 5, 1, 5));
                    b.setBackground(new Color(235, 245, 251));
                    b.setForeground(new Color(21, 67, 96));
                    b.addActionListener(e -> sumarUsdEnFila(this, val * 100L));
                    botonesRapidosUsd.add(b);
                    chips.add(b);
                }
                card.add(chips);
            } else if (MotorCobroGrillaDirecta.permiteReferencia(metodo)) {
                JPanel extra = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
                extra.setOpaque(false);
                extra.setAlignmentX(Component.LEFT_ALIGNMENT);
                JLabel lblRef = new JLabel("Ref:");
                lblRef.setFont(new Font("Segoe UI", Font.PLAIN, 11));
                lblRef.setForeground(COLOR_TEXTO);
                txtRef = new JTextField(12);
                txtRef.setName("txtMultiRef_" + sufijo);
                txtRef.setFont(new Font("Segoe UI", Font.PLAIN, 11));
                txtRef.setToolTipText("Referencia opcional para " + metodo.nombreCorto());
                txtRef.addActionListener(e -> intentarCobroConEnter());
                txtRef.getDocument().addDocumentListener(simpleListener(() -> {
                    if (!sincronizando) {
                        notificarHost();
                    }
                }));
                extra.add(lblRef);
                extra.add(txtRef);
                if (metodo == Metodo.CASHEA) {
                    JLabel lblCuotas = new JLabel("Cuotas:");
                    lblCuotas.setFont(new Font("Segoe UI", Font.PLAIN, 11));
                    lblCuotas.setForeground(COLOR_TEXTO);
                    spnCuotas = new JSpinner(new SpinnerNumberModel(1, 1, 36, 1));
                    spnCuotas.setName("spnMultiCuotas_" + sufijo);
                    spnCuotas.addChangeListener(e -> {
                        if (!sincronizando) {
                            notificarHost();
                        }
                    });
                    extra.add(lblCuotas);
                    extra.add(spnCuotas);
                }
                card.add(extra);
            }

            // Listeners de sincronización $ <-> Bs
            txtUsd.getDocument().addDocumentListener(simpleListener(this::alEditarUsd));
            txtUsd.addActionListener(e -> intentarCobroConEnter());
            txtUsd.addFocusListener(new FocusAdapter() {
                @Override
                public void focusGained(FocusEvent e) {
                    metodoActivo = metodo;
                    txtUsd.selectAll();
                    actualizarVistaInterna();
                }
            });

            if (!metodo.enUsd()) {
                txtBs.getDocument().addDocumentListener(simpleListener(this::alEditarBs));
                txtBs.addActionListener(e -> intentarCobroConEnter());
                txtBs.addFocusListener(new FocusAdapter() {
                    @Override
                    public void focusGained(FocusEvent e) {
                        metodoActivo = metodo;
                        txtBs.selectAll();
                        actualizarVistaInterna();
                    }
                });
            }
            ajustarDimensionesEscala();
        }

        private void intentarCobroConEnter() {
            if (!habilitado) {
                return;
            }
            EstadoCobro est = estadoActual();
            if (est.puedeCobrar() && onSolicitarCobro != null) {
                onSolicitarCobro.run();
            }
        }

        private void alEditarUsd() {
            if (sincronizando) {
                return;
            }
            sincronizando = true;
            try {
                motivoCortesia = null;
                metodoActivo = metodo;
                String texto = txtUsd.getText();
                if (texto == null || texto.isBlank()) {
                    montoNativoCents = 0L;
                    errorFormato = null;
                    txtBs.setText("");
                } else {
                    long usdCents = MotorCobroGrillaDirecta.parsearACentimosPermitirCero(texto);
                    errorFormato = null;
                    if (metodo.enUsd()) {
                        montoNativoCents = usdCents;
                        txtBs.setText(tasaValida && usdCents > 0L
                                ? MotorCobroGrillaDirecta.desdeCentimos(
                                        MotorCobroGrillaDirecta.usdCentsToBsCents(usdCents, tasaDiezmilesimas)).toPlainString()
                                : "");
                    } else if (tasaValida) {
                        long bsCents = MotorCobroGrillaDirecta.usdCentsToBsCents(usdCents, tasaDiezmilesimas);
                        montoNativoCents = bsCents;
                        txtBs.setText(bsCents > 0L ? MotorCobroGrillaDirecta.desdeCentimos(bsCents).toPlainString() : "");
                    }
                }
            } catch (NumberFormatException ex) {
                errorFormato = "Monto USD inválido en " + metodo.nombreCorto() + ": use hasta 2 decimales positivos.";
            } finally {
                revalidarErroresFormato();
                sincronizando = false;
            }
            actualizarVistaInterna();
            notificarHost();
        }

        private void alEditarBs() {
            if (sincronizando || metodo.enUsd()) {
                return;
            }
            sincronizando = true;
            try {
                motivoCortesia = null;
                metodoActivo = metodo;
                String texto = txtBs.getText();
                if (texto == null || texto.isBlank()) {
                    montoNativoCents = 0L;
                    errorFormato = null;
                    txtUsd.setText("");
                } else {
                    long bsCents = MotorCobroGrillaDirecta.parsearACentimosPermitirCero(texto);
                    errorFormato = null;
                    montoNativoCents = bsCents;
                    long usdCents = tasaValida
                            ? MotorCobroGrillaDirecta.bsCentsToUsdCents(bsCents, tasaDiezmilesimas) : 0L;
                    txtUsd.setText(usdCents > 0L ? MotorCobroGrillaDirecta.desdeCentimos(usdCents).toPlainString() : "");
                }
            } catch (NumberFormatException ex) {
                errorFormato = "Monto Bs inválido en " + metodo.nombreCorto() + ": use hasta 2 decimales positivos.";
            } finally {
                revalidarErroresFormato();
                sincronizando = false;
            }
            actualizarVistaInterna();
            notificarHost();
        }

        void fijarDesdeMontoNativo(long centimos) {
            montoNativoCents = Math.max(0L, centimos);
            errorFormato = null;
            if (montoNativoCents == 0L) {
                txtUsd.setText("");
                txtBs.setText("");
                return;
            }
            if (metodo.enUsd()) {
                txtUsd.setText(MotorCobroGrillaDirecta.desdeCentimos(montoNativoCents).toPlainString());
                txtBs.setText(tasaValida
                        ? MotorCobroGrillaDirecta.desdeCentimos(
                                MotorCobroGrillaDirecta.usdCentsToBsCents(montoNativoCents, tasaDiezmilesimas)).toPlainString()
                        : "");
            } else {
                txtBs.setText(MotorCobroGrillaDirecta.desdeCentimos(montoNativoCents).toPlainString());
                long usdEq = tasaValida
                        ? MotorCobroGrillaDirecta.bsCentsToUsdCents(montoNativoCents, tasaDiezmilesimas) : 0L;
                txtUsd.setText(usdEq > 0L ? MotorCobroGrillaDirecta.desdeCentimos(usdEq).toPlainString() : "");
            }
        }

        void limpiarCampos() {
            montoNativoCents = 0L;
            errorFormato = null;
            txtUsd.setText("");
            txtBs.setText("");
            if (txtRef != null) {
                txtRef.setText("");
            }
            if (spnCuotas != null) {
                spnCuotas.setValue(1);
            }
        }

        void actualizarHabilitacionYEstilo(boolean libre, EstadoCobro estado) {
            boolean disponible = libre && (tasaValida || metodo.enUsd());
            txtUsd.setEnabled(disponible);
            txtBs.setEnabled(disponible);
            if (txtRef != null) {
                txtRef.setEnabled(disponible);
            }
            if (spnCuotas != null) {
                spnCuotas.setEnabled(disponible);
            }
            boolean hayFaltante = estado.valido()
                    && (metodo.enUsd() ? estado.pendienteUsdCents() > 0L : estado.pendienteBsCents() > 0L);
            btnResto.setEnabled(disponible && hayFaltante);
            btnLimpiar.setEnabled(disponible && (montoNativoCents > 0L || extraRemovible || errorFormato != null));
            for (JButton b : botonesRapidosUsd) {
                b.setEnabled(disponible);
            }

            txtUsd.setBackground(errorFormato != null ? COLOR_ERROR_BG : Color.WHITE);
            if (!metodo.enUsd()) {
                txtBs.setBackground(errorFormato != null ? COLOR_ERROR_BG : Color.WHITE);
            }
            boolean activa = metodo == metodoActivo || montoNativoCents > 0L;
            card.setBorder(BorderFactory.createCompoundBorder(
                    new LineBorder(errorFormato != null ? new Color(192, 57, 43)
                            : (activa ? COLOR_BORDE_ACTIVO : COLOR_BORDE), activa ? 2 : 1, true),
                    new EmptyBorder(5, 8, 5, 8)));
        }

        void ajustarDimensionesEscala() {
            int hInput = EscalaTexto.tamano(28);
            txtUsd.setPreferredSize(new Dimension(EscalaTexto.tamano(78), hInput));
            txtBs.setPreferredSize(new Dimension(EscalaTexto.tamano(102), hInput));
            if (spnCuotas != null) {
                spnCuotas.setPreferredSize(new Dimension(EscalaTexto.tamano(58), EscalaTexto.tamano(26)));
            }
            card.setMaximumSize(new Dimension(Short.MAX_VALUE, EscalaTexto.tamano(88)));
        }
    }

    private static DocumentListener simpleListener(Runnable accion) {
        return new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { accion.run(); }
            @Override public void removeUpdate(DocumentEvent e) { accion.run(); }
            @Override public void changedUpdate(DocumentEvent e) { accion.run(); }
        };
    }
}
