package Vista;

import Controlador.LoginControlador;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Callable;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.plaf.nimbus.NimbusLookAndFeel;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThat;

class LoginArranqueRealUiTest extends UiTestBase {

    private static final Color VERDE_PANEL = new Color(27, 62, 55);

    @Test
    void botonesEscalaNoSeRecortanEnArranqueReal() throws Exception {
        String lafPrevio = activarNimbus();
        EscalaTexto.fijarNivelParaPruebas(150);
        try {
            FrmLogin login = crearLoginReal();
            boolean ok = esperarCondicion(() -> seguro(() -> {
                JButton menos = buscarBotonPorNombre(login.getContentPane(), JButton.class, "btnEscalaTextoMenos");
                JButton mas = buscarBotonPorNombre(login.getContentPane(), JButton.class, "btnEscalaTextoMas");
                if (menos == null || mas == null) return false;
                return cabeTextoEnBoton(menos) && cabeTextoEnBoton(mas);
            }), Duration.ofSeconds(2));
            JButton menos = enEdt(() -> buscarBotonPorNombre(login.getContentPane(), JButton.class, "btnEscalaTextoMenos"));
            JButton mas = enEdt(() -> buscarBotonPorNombre(login.getContentPane(), JButton.class, "btnEscalaTextoMas"));
            assertThat(menos).as("botón A− presente").isNotNull();
            assertThat(mas).as("botón A+ presente").isNotNull();
            assertThat(ok).as("A−/A+ caben completos en arranque real: menos pref=%s width=%s necesario=%d | mas pref=%s width=%s necesario=%d",
                    enEdt(() -> String.valueOf(menos.getPreferredSize())),
                    enEdt(() -> String.valueOf(menos.getWidth())),
                    enEdt(() -> AjusteTextoUi.anchoNecesario(menos)),
                    enEdt(() -> String.valueOf(mas.getPreferredSize())),
                    enEdt(() -> String.valueOf(mas.getWidth())),
                    enEdt(() -> AjusteTextoUi.anchoNecesario(mas))).isTrue();
        } finally {
            EscalaTexto.fijarNivelParaPruebas(100);
            restaurarLaf(lafPrevio);
        }
    }

    @Test
    void tituloBienvenidaCabeSinRecorte() throws Exception {
        String lafPrevio = activarNimbus();
        EscalaTexto.fijarNivelParaPruebas(150);
        try {
            FrmLogin login = crearLoginReal();
            boolean ok = esperarCondicion(() -> seguro(() -> {
                Component titulo = buscarPorTextoParcial(login.getContentPane(), "Todo listo");
                return titulo instanceof JLabel lbl
                        && lbl.getWidth() >= lbl.getPreferredSize().width
                        && lbl.getHeight() >= lbl.getPreferredSize().height;
            }), Duration.ofSeconds(2));
            Component titulo = enEdt(() -> buscarPorTextoParcial(login.getContentPane(), "Todo listo"));
            assertThat(titulo).as("título de bienvenida presente").isInstanceOf(JLabel.class);
            assertThat(ok).as("título sin recorte: width=%d prefWidth=%d height=%d prefHeight=%d",
                    enEdt(() -> titulo.getWidth()),
                    enEdt(() -> titulo.getPreferredSize().width),
                    enEdt(() -> titulo.getHeight()),
                    enEdt(() -> titulo.getPreferredSize().height)).isTrue();
        } finally {
            EscalaTexto.fijarNivelParaPruebas(100);
            restaurarLaf(lafPrevio);
        }
    }

    @Test
    void descripcionTransparenteYLeguibleEnNimbus() throws Exception {
        String lafPrevio = activarNimbus();
        EscalaTexto.fijarNivelParaPruebas(150);
        try {
            FrmLogin login = crearLoginReal();
            boolean ok = esperarCondicion(() -> seguro(() -> descripcionLegible(login)), Duration.ofSeconds(2));
            assertThat(ok).as("descripción con fondo verde y contraste legible en Nimbus: %s",
                    enEdt(() -> diagnosticoDescripcion(login))).isTrue();
        } finally {
            EscalaTexto.fijarNivelParaPruebas(100);
            restaurarLaf(lafPrevio);
        }
    }

    @Test
    void arranqueRealSinRevalidateExtra() throws Exception {
        String lafPrevio = activarNimbus();
        EscalaTexto.fijarNivelParaPruebas(150);
        try {
            FrmLogin login = crearLoginReal();
            boolean ok = esperarCondicion(() -> seguro(() ->
                    descripcionLegible(login)
                            && tituloCabe(login)
                            && botonesCaben(login)), Duration.ofSeconds(2));
            assertThat(ok).as("arranque real completo sin revalidate manual: %s",
                    enEdt(() -> diagnosticoDescripcion(login) + " titulo=" + tituloCabe(login)
                            + " botones=" + botonesCaben(login))).isTrue();
        } finally {
            EscalaTexto.fijarNivelParaPruebas(100);
            restaurarLaf(lafPrevio);
        }
    }

    // ---------- helpers ----------

    private String activarNimbus() throws Exception {
        String previo = enEdt(() -> UIManager.getLookAndFeel() != null
                ? UIManager.getLookAndFeel().getClass().getName() : null);
        enEdt(() -> {
            try {
                UIManager.setLookAndFeel(new NimbusLookAndFeel());
            } catch (Exception ex) {
                throw new RuntimeException(ex);
            }
        });
        return previo;
    }

    private void restaurarLaf(String lafPrevio) throws Exception {
        if (lafPrevio != null) {
            enEdt(() -> {
                try {
                    UIManager.setLookAndFeel(lafPrevio);
                } catch (Exception ex) {
                    throw new RuntimeException(ex);
                }
            });
        }
    }

    private FrmLogin crearLoginReal() throws Exception {
        LoginControlador ctrl = Mockito.mock(LoginControlador.class);
        FrmLogin login = registrar(ejecutarEnEdt(() -> new FrmLogin(ctrl, u -> null)));
        enEdt(() -> login.setVisible(true));
        esperarCondicionOfallar(() -> seguro(() -> login.isShowing()
                        && login.getContentPane().getWidth() > 0
                        && buscarPorTextoParcial(login.getContentPane(), "Todo listo") != null
                        && buscarPorTextoParcial(login.getContentPane(), "Administra tus mesas") != null),
                Duration.ofSeconds(3), "login real mostrado");
        enEdt(() -> { });
        return login;
    }

    private boolean cabeTextoEnBoton(JButton b) {
        int anchoNecesario = AjusteTextoUi.anchoNecesario(b);
        int altoNecesario = b.getFontMetrics(b.getFont()).getHeight()
                + b.getInsets().top + b.getInsets().bottom;
        return b.getWidth() >= anchoNecesario && b.getHeight() >= altoNecesario;
    }

    private boolean botonesCaben(FrmLogin login) {
        JButton menos = buscarBotonPorNombre(login.getContentPane(), JButton.class, "btnEscalaTextoMenos");
        JButton mas = buscarBotonPorNombre(login.getContentPane(), JButton.class, "btnEscalaTextoMas");
        return menos != null && mas != null && cabeTextoEnBoton(menos) && cabeTextoEnBoton(mas);
    }

    private boolean tituloCabe(FrmLogin login) {
        Component titulo = buscarPorTextoParcial(login.getContentPane(), "Todo listo");
        return titulo instanceof JLabel lbl
                && lbl.getWidth() >= lbl.getPreferredSize().width
                && lbl.getHeight() >= lbl.getPreferredSize().height;
    }

    private boolean descripcionLegible(FrmLogin login) {
        Component desc = buscarPorTextoParcial(login.getContentPane(), "Administra tus mesas");
        if (desc == null || desc.getWidth() <= 0 || desc.getHeight() <= 0) {
            return false;
        }
        Rectangle enContenido = SwingUtilities.convertRectangle(
                desc.getParent(), desc.getBounds(), login.getContentPane());
        BufferedImage img = new BufferedImage(login.getContentPane().getWidth(),
                login.getContentPane().getHeight(), BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        try {
            login.getContentPane().paint(g);
        } finally {
            g.dispose();
        }
        Rectangle r = enContenido.intersection(new Rectangle(0, 0, img.getWidth(), img.getHeight()));
        if (r.width < 20 || r.height < 20) {
            return false;
        }
        Map<Integer, Integer> histograma = new HashMap<>();
        int casiBlancos = 0;
        int total = 0;
        for (int y = r.y; y < r.y + r.height; y += 2) {
            for (int x = r.x; x < r.x + r.width; x += 2) {
                int rgb = img.getRGB(x, y);
                int rr = (rgb >> 16) & 0xff;
                int gg = (rgb >> 8) & 0xff;
                int bb = rgb & 0xff;
                total++;
                if (rr > 235 && gg > 235 && bb > 235) {
                    casiBlancos++;
                }
                histograma.merge(rgb & 0xffffff, 1, Integer::sum);
            }
        }
        if (total == 0) {
            return false;
        }
        int dominanteRgb = histograma.entrySet().stream()
                .max(Map.Entry.comparingByValue()).orElseThrow().getKey();
        Color dominante = new Color(dominanteRgb);
        double distanciaVerde = Math.abs(dominante.getRed() - VERDE_PANEL.getRed())
                + Math.abs(dominante.getGreen() - VERDE_PANEL.getGreen())
                + Math.abs(dominante.getBlue() - VERDE_PANEL.getBlue());
        double fraccionBlanca = casiBlancos / (double) total;
        double contraste = contraste(desc.getForeground(), dominante);
        return distanciaVerde <= 45 && fraccionBlanca < 0.06 && contraste >= 4.5;
    }

    private String diagnosticoDescripcion(FrmLogin login) {
        Component desc = buscarPorTextoParcial(login.getContentPane(), "Administra tus mesas");
        if (desc == null) return "desc=null";
        return "desc=" + desc.getClass().getSimpleName()
                + " bounds=" + desc.getBounds()
                + " opaque=" + (desc instanceof javax.swing.JComponent jc && jc.isOpaque())
                + " fg=" + desc.getForeground();
    }

    private static double contraste(Color a, Color b) {
        double la = luminancia(a);
        double lb = luminancia(b);
        double mayor = Math.max(la, lb);
        double menor = Math.min(la, lb);
        return (mayor + 0.05) / (menor + 0.05);
    }

    private static double luminancia(Color c) {
        return 0.2126 * lineal(c.getRed() / 255.0)
                + 0.7152 * lineal(c.getGreen() / 255.0)
                + 0.0722 * lineal(c.getBlue() / 255.0);
    }

    private static double lineal(double v) {
        return v <= 0.03928 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4);
    }

    private Component buscarPorTextoParcial(Container raiz, String parte) {
        for (Component c : raiz.getComponents()) {
            if (c instanceof JLabel lbl && lbl.getText() != null && lbl.getText().contains(parte)) {
                return c;
            }
            if (c instanceof JLabel lbl && lbl.getClientProperty(AjusteTextoUi.PROP_TEXTO_ENVOLVENTE) instanceof String s
                    && s.contains(parte)) {
                return c;
            }
            if (c instanceof JTextArea ta && ta.getText() != null && ta.getText().contains(parte)) {
                return c;
            }
            if (c instanceof Container cont) {
                Component hallado = buscarPorTextoParcial(cont, parte);
                if (hallado != null) {
                    return hallado;
                }
            }
        }
        return null;
    }

    private JButton buscarBotonPorNombre(Container raiz, Class<JButton> tipo, String nombre) {
        for (Component c : raiz.getComponents()) {
            if (tipo.isInstance(c) && nombre.equals(c.getName())) {
                return tipo.cast(c);
            }
            if (c instanceof Container cont) {
                JButton hallado = buscarBotonPorNombre(cont, tipo, nombre);
                if (hallado != null) {
                    return hallado;
                }
            }
        }
        return null;
    }

    private boolean seguro(Callable<Boolean> tarea) {
        try {
            return Boolean.TRUE.equals(enEdt(tarea));
        } catch (Exception ex) {
            return false;
        }
    }
}
