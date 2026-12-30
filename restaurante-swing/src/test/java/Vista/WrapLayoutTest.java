package Vista;

import java.awt.Dimension;
import java.awt.FlowLayout;
import javax.swing.JButton;
import javax.swing.JPanel;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class WrapLayoutTest extends UiTestBase {

    @Test
    void pasaASegundaFilaYReportaAltoReal() throws Exception {
        JPanel panel = enEdt(() -> {
            JPanel p = new JPanel(new WrapLayout(FlowLayout.LEFT, 4, 4));
            for (int i = 0; i < 5; i++) {
                JButton b = new JButton("B" + i);
                b.setPreferredSize(new Dimension(100, 40));
                p.add(b);
            }
            p.setSize(330, 200);
            p.doLayout();
            return p;
        });
        assertThat(enEdt(() -> panel.getPreferredSize().height)).isEqualTo(92);
        boolean dentro = enEdt(() -> {
            for (java.awt.Component c : panel.getComponents()) {
                if (c.getX() + c.getWidth() > 330) return false;
            }
            return true;
        });
        assertThat(dentro).isTrue();
    }

    @Test
    void usaAnchoDelPadreSiTargetEsCero() throws Exception {
        JPanel panel = enEdt(() -> {
            JPanel p = new JPanel(new WrapLayout(FlowLayout.LEFT, 4, 4));
            for (int i = 0; i < 5; i++) {
                JButton b = new JButton("B" + i);
                b.setPreferredSize(new Dimension(100, 40));
                p.add(b);
            }
            JPanel padre = new JPanel(new java.awt.BorderLayout());
            padre.setSize(330, 200);
            padre.add(p, java.awt.BorderLayout.NORTH);
            padre.doLayout();
            return p;
        });
        assertThat(enEdt(() -> panel.getPreferredSize().height)).isEqualTo(92);
    }

    @Test
    void componenteMasAnchoQueElPanelSeRecortaAlDisponible() throws Exception {
        JPanel panel = enEdt(() -> {
            JPanel p = new JPanel(new WrapLayout(FlowLayout.LEFT, 4, 4));
            javax.swing.JLabel ancha = new javax.swing.JLabel("Un texto considerablemente largo");
            ancha.setPreferredSize(new Dimension(441, 26));
            p.add(ancha);
            p.setSize(200, 100);
            p.doLayout();
            return p;
        });
        boolean dentro = enEdt(() -> {
            java.awt.Component c = panel.getComponent(0);
            return c.getX() >= 0 && c.getX() + c.getWidth() <= panel.getWidth();
        });
        assertThat(dentro).isTrue();
    }

    @Test
    void unaFilaSiCabe() throws Exception {
        JPanel panel = enEdt(() -> {
            JPanel p = new JPanel(new WrapLayout(FlowLayout.LEFT, 4, 4));
            for (int i = 0; i < 5; i++) {
                JButton b = new JButton("B" + i);
                b.setPreferredSize(new Dimension(100, 40));
                p.add(b);
            }
            p.setSize(1000, 200);
            p.doLayout();
            return p;
        });
        assertThat(enEdt(() -> panel.getPreferredSize().height)).isEqualTo(48);
    }

    @Test
    void sinAnchoDisponibleNoInflaElAnchoPreferido() throws Exception {
        JPanel panel = enEdt(() -> {
            JPanel p = new JPanel(new WrapLayout(FlowLayout.LEFT, 4, 4));
            for (int i = 0; i < 8; i++) {
                JButton b = new JButton("B" + i);
                b.setPreferredSize(new Dimension(100, 40));
                p.add(b);
            }
            return p;
        });
        Dimension pref = enEdt(panel::getPreferredSize);
        assertThat(pref.width)
                .as("sin ancho real no debe devolver una fila única gigante")
                .isLessThanOrEqualTo(500);
        assertThat(pref.height)
                .as("debe envolver en más de una fila con el ancho de respaldo")
                .isGreaterThan(48);
    }
}
