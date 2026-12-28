package Vista;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.util.Set;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AjusteTextoUiTest extends UiTestBase {

    @Test
    void botonCreceAlEscalarYNoAcumula() throws Exception {
        EscalaTexto.fijarNivelParaPruebas(150);
        JButton boton = enEdt(() -> {
            JButton b = new JButton("Guardar cambios");
            b.setFont(new Font("Segoe UI", Font.BOLD, 18)); // como deja EscalaTexto.aplicar al 150 %
            AjusteTextoUi.ajustarBotonAlTexto(b, 100, 38);
            return b;
        });
        int ancho150 = enEdt(() -> boton.getPreferredSize().width);
        assertThat(ancho150).isGreaterThanOrEqualTo(150);
        // Idempotente a la misma escala
        enEdt(() -> AjusteTextoUi.ajustarBotonAlTexto(boton, 100, 38));
        assertThat(enEdt(() -> boton.getPreferredSize().width)).isEqualTo(ancho150);

        // Al bajar a 100 % (fuente restaurada por EscalaTexto.aplicar) encoge y no acumula
        EscalaTexto.fijarNivelParaPruebas(100);
        enEdt(() -> {
            boton.setFont(new Font("Segoe UI", Font.BOLD, 12));
            AjusteTextoUi.ajustarBotonAlTexto(boton, 100, 38);
        });
        int ancho100 = enEdt(() -> boton.getPreferredSize().width);
        assertThat(ancho100).isLessThan(ancho150);

        // Cambio dinámico de texto: Reactivar (> Desactivar) crece
        enEdt(() -> {
            boton.setText("Desactivar");
            AjusteTextoUi.ajustarBotonAlTexto(boton, 100, 38);
        });
        int desactivar = enEdt(() -> boton.getPreferredSize().width);
        enEdt(() -> {
            boton.setText("Reactivar");
            AjusteTextoUi.ajustarBotonAlTexto(boton, 100, 38);
        });
        // "Desactivar" (10) es más largo que "Reactivar" (9): el ancho sigue al texto, sin acumular
        assertThat(enEdt(() -> boton.getPreferredSize().width)).isLessThanOrEqualTo(desactivar);
    }

    @Test
    void reajustarRespetaExcluidos() throws Exception {
        EscalaTexto.fijarNivelParaPruebas(150);
        JPanel panel = new JPanel();
        JButton libre = new JButton("Guardar cambios");
        JButton excluido = new JButton("Guardar cambios");
        enEdt(() -> {
            libre.setFont(new Font("Segoe UI", Font.BOLD, 12));
            excluido.setFont(new Font("Segoe UI", Font.BOLD, 12));
            panel.add(libre);
            panel.add(excluido);
            AjusteTextoUi.registrarMedidaEstandar(libre, 100, 38);
            AjusteTextoUi.registrarMedidaEstandar(excluido, 100, 38);
            Dimension antes = excluido.getPreferredSize();
            AjusteTextoUi.reajustarBotonesMarcados(panel, Set.of(excluido));
            assertThat(libre.getPreferredSize().width).isGreaterThanOrEqualTo(150);
            assertThat(excluido.getPreferredSize()).isEqualTo(antes);
        });
    }

    @Test
    void crearTextoEnvolventeCalculaAltoRealParaAncho() throws Exception {
        EscalaTexto.fijarNivelParaPruebas(100);
        JTextArea area = enEdt(() -> {
            JTextArea t = AjusteTextoUi.crearTextoEnvolvente(
                    "texto envolvente ".repeat(20), new Font("Segoe UI", Font.PLAIN, 12), Color.BLACK);
            JPanel p = new JPanel(new java.awt.BorderLayout());
            p.setSize(180, 300);
            p.add(t, java.awt.BorderLayout.NORTH);
            p.doLayout();
            return t;
        });
        int fm = enEdt(() -> area.getFontMetrics(area.getFont()).getHeight());
        assertThat(enEdt(() -> area.getPreferredSize().height)).isGreaterThan(fm * 3);
        assertThat(enEdt(() -> area.isEditable())).isFalse();
    }

    @Test
    void tamanoFuenteQueCabe() throws Exception {
        JLabel corta = new JLabel("Hola");
        assertThat(enEdt(() -> AjusteTextoUi.tamanoFuenteQueCabe(
                corta, new Font("Segoe UI", Font.BOLD, 20), 8, 40, 400))).isGreaterThan(0);
        assertThat(enEdt(() -> AjusteTextoUi.tamanoFuenteQueCabe(
                corta, new Font("Segoe UI", Font.BOLD, 20), 8, 40, 4))).isEqualTo(-1);
    }

    @Test
    void marcarTruncadoPoneTooltip() throws Exception {
        JLabel lbl = new JLabel("Un texto considerablemente largo para truncar");
        enEdt(() -> AjusteTextoUi.marcarTruncadoIntencional(lbl));
        assertThat(enEdt(() -> lbl.getToolTipText()))
                .isEqualTo("Un texto considerablemente largo para truncar");
        assertThat(enEdt(() -> lbl.getClientProperty(AjusteTextoUi.PROP_TRUNCADO_INTENCIONAL)))
                .isEqualTo(Boolean.TRUE);
    }
}
