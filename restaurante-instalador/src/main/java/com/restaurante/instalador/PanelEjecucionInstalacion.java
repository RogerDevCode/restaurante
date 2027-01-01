package com.restaurante.instalador;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingConstants;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.util.ArrayList;
import java.util.List;

/**
 * Paso 3 de 3: progreso etapa por etapa y resumen final (éxito o detención segura).
 */
public class PanelEjecucionInstalacion extends JPanel {

    private static final Color FONDO_LIENZO = new Color(244, 246, 249);
    private static final Color BORDE_CARD = new Color(220, 226, 234);
    private static final Color TEAL_ACCION = new Color(0, 105, 107);
    private static final Color TEXTO_PRIMARIO = new Color(24, 34, 48);
    private static final Color TEXTO_SECUNDARIO = new Color(71, 85, 105);

    private static final Color PEND_BG = new Color(241, 245, 249);
    private static final Color PEND_FG = new Color(71, 85, 105);
    private static final Color CURSO_BG = new Color(230, 242, 244);
    private static final Color CURSO_FG = new Color(0, 77, 82);
    private static final Color OK_BG = new Color(232, 245, 233);
    private static final Color OK_FG = new Color(27, 94, 32);
    private static final Color ERR_BG = new Color(255, 235, 238);
    private static final Color ERR_FG = new Color(183, 28, 28);

    private final Runnable onResultadoFinal;

    private JLabel lblTituloPlan;
    private JProgressBar barraProgreso;
    private JPanel panelEtapas;
    private JPanel panelResultado;
    private JLabel lblTituloResultado;
    private JTextArea txtMensajeResultado;
    private JTextArea txtNotaExtra;

    private final List<JLabel> badgesEtapa = new ArrayList<>();
    private final List<JLabel> detallesEtapa = new ArrayList<>();
    private int totalEtapas;
    private int completadas;
    private ResultadoEjecucion resultadoFinal;

    public PanelEjecucionInstalacion(Runnable onResultadoFinal) {
        this.onResultadoFinal = onResultadoFinal != null ? onResultadoFinal : () -> {};
        setBackground(FONDO_LIENZO);
        setLayout(new BorderLayout(0, 12));
        setBorder(BorderFactory.createEmptyBorder(16, 26, 12, 26));

        JPanel arriba = new JPanel();
        arriba.setOpaque(false);
        arriba.setLayout(new BoxLayout(arriba, BoxLayout.Y_AXIS));

        lblTituloPlan = new JLabel("Preparando instalación…");
        lblTituloPlan.setFont(new Font("SansSerif", Font.BOLD, 15));
        lblTituloPlan.setForeground(TEXTO_PRIMARIO);
        lblTituloPlan.setAlignmentX(LEFT_ALIGNMENT);
        arriba.add(lblTituloPlan);
        arriba.add(Box.createVerticalStrut(8));

        barraProgreso = new JProgressBar(0, 100);
        barraProgreso.setAlignmentX(LEFT_ALIGNMENT);
        barraProgreso.setStringPainted(true);
        barraProgreso.setForeground(TEAL_ACCION);
        barraProgreso.setBackground(Color.WHITE);
        barraProgreso.setPreferredSize(new Dimension(100, 22));
        barraProgreso.setMaximumSize(new Dimension(Integer.MAX_VALUE, 22));
        barraProgreso.getAccessibleContext().setAccessibleName("Progreso de la instalación");
        arriba.add(barraProgreso);
        add(arriba, BorderLayout.NORTH);

        panelEtapas = new JPanel();
        panelEtapas.setLayout(new BoxLayout(panelEtapas, BoxLayout.Y_AXIS));
        panelEtapas.setBackground(Color.WHITE);
        panelEtapas.setBorder(BorderFactory.createEmptyBorder(4, 6, 4, 6));

        JScrollPane scroll = new JScrollPane(panelEtapas);
        scroll.setBorder(BorderFactory.createLineBorder(BORDE_CARD, 1));
        scroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        add(scroll, BorderLayout.CENTER);

        panelResultado = new JPanel(new BorderLayout(0, 4));
        panelResultado.setVisible(false);

        lblTituloResultado = new JLabel();
        lblTituloResultado.setFont(new Font("SansSerif", Font.BOLD, 14));
        panelResultado.add(lblTituloResultado, BorderLayout.NORTH);

        txtMensajeResultado = new JTextArea();
        txtMensajeResultado.setEditable(false);
        txtMensajeResultado.setFocusable(false);
        txtMensajeResultado.setLineWrap(true);
        txtMensajeResultado.setWrapStyleWord(true);
        txtMensajeResultado.setOpaque(false);
        txtMensajeResultado.setFont(new Font("SansSerif", Font.PLAIN, 12));
        txtMensajeResultado.setForeground(TEXTO_PRIMARIO);
        txtMensajeResultado.setBorder(null);
        panelResultado.add(txtMensajeResultado, BorderLayout.CENTER);

        txtNotaExtra = new JTextArea();
        txtNotaExtra.setEditable(false);
        txtNotaExtra.setFocusable(false);
        txtNotaExtra.setLineWrap(true);
        txtNotaExtra.setWrapStyleWord(true);
        txtNotaExtra.setOpaque(false);
        txtNotaExtra.setFont(new Font("SansSerif", Font.PLAIN, 11));
        txtNotaExtra.setForeground(TEXTO_SECUNDARIO);
        txtNotaExtra.setBorder(null);
        panelResultado.add(txtNotaExtra, BorderLayout.SOUTH);

        add(panelResultado, BorderLayout.SOUTH);
    }

    public void cargarPlan(List<EtapaInstalacion> etapas, String tituloPlan) {
        this.totalEtapas = etapas.size();
        this.completadas = 0;
        this.resultadoFinal = null;
        badgesEtapa.clear();
        detallesEtapa.clear();
        panelEtapas.removeAll();

        lblTituloPlan.setText(tituloPlan);
        barraProgreso.setValue(0);
        barraProgreso.setString("0%");
        barraProgreso.setForeground(TEAL_ACCION);
        panelResultado.setVisible(false);

        for (int i = 0; i < etapas.size(); i++) {
            EtapaInstalacion e = etapas.get(i);
            JPanel fila = new JPanel(new BorderLayout(12, 0));
            fila.setBackground(Color.WHITE);
            fila.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createMatteBorder(0, 0, i < etapas.size() - 1 ? 1 : 0, 0, new Color(235, 239, 244)),
                    BorderFactory.createEmptyBorder(7, 12, 7, 12)
            ));
            fila.setMaximumSize(new Dimension(Integer.MAX_VALUE, 52));

            JLabel badge = new JLabel("PENDIENTE", SwingConstants.CENTER);
            badge.setOpaque(true);
            badge.setBackground(PEND_BG);
            badge.setForeground(PEND_FG);
            badge.setFont(new Font("SansSerif", Font.BOLD, 10));
            badge.setPreferredSize(new Dimension(86, 24));
            badgesEtapa.add(badge);

            JPanel wrapBadge = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 4));
            wrapBadge.setOpaque(false);
            wrapBadge.add(badge);
            fila.add(wrapBadge, BorderLayout.WEST);

            JPanel textos = new JPanel();
            textos.setOpaque(false);
            textos.setLayout(new BoxLayout(textos, BoxLayout.Y_AXIS));

            JLabel t = new JLabel((i + 1) + ". " + e.titulo());
            t.setFont(new Font("SansSerif", Font.BOLD, 12));
            t.setForeground(TEXTO_PRIMARIO);
            textos.add(t);

            JLabel d = new JLabel(e.descripcionInicial());
            d.setFont(new Font("SansSerif", Font.PLAIN, 11));
            d.setForeground(TEXTO_SECUNDARIO);
            detallesEtapa.add(d);
            textos.add(d);

            fila.add(textos, BorderLayout.CENTER);
            panelEtapas.add(fila);
        }

        panelEtapas.revalidate();
        panelEtapas.repaint();
    }

    public void actualizarEtapa(int indice, EstadoEtapa estado, String detalle) {
        if (indice < 0 || indice >= badgesEtapa.size()) {
            return;
        }
        JLabel badge = badgesEtapa.get(indice);
        JLabel det = detallesEtapa.get(indice);
        if (detalle != null && !detalle.isBlank()) {
            det.setText(detalle);
        }
        switch (estado) {
            case EN_CURSO -> {
                badge.setText("EN CURSO");
                badge.setBackground(CURSO_BG);
                badge.setForeground(CURSO_FG);
            }
            case LISTO -> {
                badge.setText("LISTO");
                badge.setBackground(OK_BG);
                badge.setForeground(OK_FG);
                completadas = Math.min(totalEtapas, completadas + 1);
            }
            case ERROR -> {
                badge.setText("ERROR");
                badge.setBackground(ERR_BG);
                badge.setForeground(ERR_FG);
                barraProgreso.setForeground(ERR_FG);
            }
            case OMITIDA -> {
                badge.setText("OMITIDA");
                badge.setBackground(PEND_BG);
                badge.setForeground(PEND_FG);
            }
            default -> {
                badge.setText("PENDIENTE");
                badge.setBackground(PEND_BG);
                badge.setForeground(PEND_FG);
            }
        }
        int pct = totalEtapas > 0 ? (int) Math.round(100.0 * completadas / totalEtapas) : 0;
        barraProgreso.setValue(pct);
        barraProgreso.setString(pct + "%");
        panelEtapas.repaint();
    }

    public void mostrarResultadoFinal(ResultadoEjecucion resultado) {
        this.resultadoFinal = resultado;
        Color acento = resultado.exito() ? OK_FG : ERR_FG;
        Color bg = resultado.exito() ? OK_BG : ERR_BG;

        panelResultado.setBackground(bg);
        panelResultado.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 4, 0, 0, acento),
                BorderFactory.createEmptyBorder(11, 14, 11, 14)
        ));
        lblTituloResultado.setText(resultado.exito()
                ? "Instalación completada"
                : "Operación detenida por seguridad");
        lblTituloResultado.setForeground(acento);
        txtMensajeResultado.setText(resultado.mensajeFinal());

        StringBuilder nota = new StringBuilder();
        if (resultado.rutaRespaldo() != null && !resultado.rutaRespaldo().isBlank()) {
            nota.append("Respaldo guardado: ").append(resultado.rutaRespaldo());
        }
        if (resultado.notaAdicional() != null && !resultado.notaAdicional().isBlank()) {
            if (!nota.isEmpty()) nota.append("\n");
            nota.append(resultado.notaAdicional());
        }
        txtNotaExtra.setText(nota.toString());

        if (resultado.exito()) {
            barraProgreso.setValue(100);
            barraProgreso.setString("100%");
            barraProgreso.setForeground(OK_FG);
        }

        panelResultado.setVisible(true);
        revalidate();
        repaint();
        onResultadoFinal.run();
    }

    public int getProgreso() {
        return barraProgreso.getValue();
    }

    public String getTituloResultado() {
        return lblTituloResultado.getText();
    }

    public ResultadoEjecucion getResultadoFinal() {
        return resultadoFinal;
    }
}
