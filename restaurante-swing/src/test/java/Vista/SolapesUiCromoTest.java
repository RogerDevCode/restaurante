package Vista;

import java.awt.Component;
import java.lang.reflect.Field;
import java.util.List;
import javax.swing.JLabel;
import javax.swing.JPanel;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SolapesUiCromoTest extends UiTestBase {

    @Test
    void formulaTamanoTituloEsMonotonaYHastaMinimo12() {
        assertThat(Sistema.calcularTamanoBaseTitulo(null)).isEqualTo(48);
        assertThat(Sistema.calcularTamanoBaseTitulo("   ")).isEqualTo(48);
        assertThat(Sistema.calcularTamanoBaseTitulo("Café")).isEqualTo(48);
        assertThat(Sistema.calcularTamanoBaseTitulo("La Esquina")).isEqualTo(48);
        assertThat(Sistema.calcularTamanoBaseTitulo("Restaurante RedTeam")).isEqualTo(25);
        assertThat(Sistema.calcularTamanoBaseTitulo("Restaurante Las Delicias del Llano Venezolano")).isEqualTo(12);
        assertThat(Sistema.calcularTamanoBaseTitulo("X".repeat(120))).isEqualTo(12);
        int previo = 48;
        for (int len = 1; len <= 80; len++) {
            int actual = Sistema.calcularTamanoBaseTitulo("A".repeat(len));
            assertThat(actual).isBetween(12, 48);
            assertThat(actual).isLessThanOrEqualTo(previo);
            previo = actual;
        }
    }

    @Test
    void cabeceraNoSaleDelPanelConNombreCortoYLargo() throws Exception {
        Sistema sistema = SistemaUiFixture.crearSistema(this);
        JLabel titulo = enEdt(sistema::getLabelTituloRestaurante);
        JPanel conmutador = campo(sistema, "panelConmutadorModoGlobal", JPanel.class);
        String[] nombres = {"Restaurante RedTeam", "Restaurante Las Delicias del Llano Venezolano"};
        int[][] tamanos = {{1024, 640}, {1366, 768}, {2732, 768}};
        for (int escala : new int[]{150, 100}) {
            EscalaTexto.fijarNivelParaPruebas(escala);
            for (String nombre : nombres) {
                enEdt(() -> sistema.actualizarNombreRestaurante(nombre));
                for (int[] tam : tamanos) {
                    enEdt(() -> {
                        sistema.setBounds(0, 0, tam[0], tam[1]);
                        sistema.setVisible(true);
                        sistema.revalidate();
                    });
                    Thread.sleep(150);
                    // Segunda subida/bajada de escala: sin acumular tamaños
                    EscalaTexto.fijarNivelParaPruebas(escala == 150 ? 100 : 150);
                    EscalaTexto.fijarNivelParaPruebas(escala);
                    enEdt(() -> sistema.revalidate());
                    Thread.sleep(120);
                    String tooltipTitulo = ejecutarEnEdt(titulo::getToolTipText);
                    assertThat(tooltipTitulo)
                            .as("tooltip = nombre completo").isEqualTo(nombre);
                    boolean dentro = enEdt(() -> titulo.getX() >= 0 && titulo.getY() >= 0
                            && titulo.getX() + titulo.getWidth() <= sistema.getContentPane().getWidth()
                            && titulo.getY() + titulo.getHeight() <= sistema.getContentPane().getHeight());
                    assertThat(dentro).as("título dentro del panel %dx%d escala %d%% nombre=%s bounds=%s",
                            tam[0], tam[1], escala, nombre, ejecutarEnEdt(titulo::getBounds)).isTrue();
                    // Sin solape título <-> conmutador de modo
                    boolean solapa = enEdt(() -> {
                        java.awt.Rectangle a = new java.awt.Rectangle(
                                titulo.getLocationOnScreen(), titulo.getSize());
                        java.awt.Rectangle b = new java.awt.Rectangle(
                                conmutador.getLocationOnScreen(), conmutador.getSize());
                        return a.intersects(b) && a.intersection(b).width > 2 && a.intersection(b).height > 2;
                    });
                    assertThat(solapa).as("título no tapa el conmutador").isFalse();
                    // Icono: oculto o escalado si no cabe junto al texto
                    assertThat(enEdt(() -> titulo.getIcon() == null
                                    || titulo.getIcon().getIconWidth() <= titulo.getWidth()))
                            .as("icono cabe en el ancho asignado").isTrue();
                    assertThat(enEdt(() -> titulo.getFont().getSize()))
                            .as("tamaño mínimo de fuente 12 px para %s a %dx%d %d%%", nombre, tam[0], tam[1], escala)
                            .isGreaterThanOrEqualTo(12);
                    // El nombre del restaurante nunca debe marcarse truncado ni cortarse con "…"
                    assertThat(enEdt(() -> titulo.getClientProperty(AjusteTextoUi.PROP_TRUNCADO_INTENCIONAL)))
                            .as("nombre sin truncar %dx%d escala %d%% nombre=%s bounds=%s",
                                    tam[0], tam[1], escala, nombre, ejecutarEnEdt(() -> titulo.getBounds().toString()))
                            .isNull();
                    List<DetectorSolapesUi.Hallazgo> hallazgosTitulo =
                            enEdt(() -> DetectorSolapesUi.analizar(sistema.getContentPane()).stream()
                                    .filter(h -> h.a() == titulo
                                            && (h.tipo() == DetectorSolapesUi.Tipo.TEXTO_TRUNCADO
                                            || h.tipo() == DetectorSolapesUi.Tipo.RECORTE_VERTICAL))
                                    .toList());
                    assertThat(DetectorSolapesUi.informe(hallazgosTitulo))
                            .as("título completo visible %dx%d escala %d%% nombre=%s",
                                    tam[0], tam[1], escala, nombre)
                            .isEmpty();
                }
            }
        }
    }

    @Test
    void barraEstadoUnaSolaFilaInclusoConBdCaidaYUsuarioLargo() throws Exception {
        EscalaTexto.fijarNivelParaPruebas(150);
        Sistema sistema = SistemaUiFixture.crearSistema(this);
        enEdt(() -> {
            sistema.setBounds(0, 0, 1024, 640);
            sistema.setVisible(true);
            sistema.revalidate();
        });
        Thread.sleep(250);
        JLabel usuario = campo(sistema, "lblEstadoUsuario", JLabel.class);
        JLabel bd = campo(sistema, "lblEstadoBd", JLabel.class);
        JLabel tasa = campo(sistema, "lblEstadoTasa", JLabel.class);
        JPanel barra = campo(sistema, "pnlBarraEstado", JPanel.class);
        enEdt(() -> {
            usuario.setText("👤 Administradora Principal de Turno Nocturno (Administrador)");
            sistema.notificarEstadoBd(false);
            sistema.revalidate();
        });
        Thread.sleep(250);
        String textoBd = ejecutarEnEdt(bd::getText);
        assertThat(textoBd).contains("Error de enlace");
        boolean bdDentro = enEdt(() -> {
            java.awt.Rectangle r = javax.swing.SwingUtilities.convertRectangle(
                    bd.getParent(), bd.getBounds(), barra);
            return r.y >= 0 && r.y + r.height <= barra.getHeight()
                    && r.x >= 0 && r.x + r.width <= barra.getWidth();
        });
        assertThat(bdDentro).as("BD en una sola fila sin recorte vertical barra=%s",
                ejecutarEnEdt(() -> barra.getSize().toString())).isTrue();
        boolean tasaOk = enEdt(() -> {
            if (!tasa.isVisible()) return true;
            java.awt.Rectangle r = javax.swing.SwingUtilities.convertRectangle(
                    tasa.getParent(), tasa.getBounds(), barra);
            return r.y >= 0 && r.y + r.height <= barra.getHeight()
                    && r.x >= 0 && r.x + r.width <= barra.getWidth();
        });
        assertThat(tasaOk).as("tasa oculta solo si no cabe").isTrue();
        boolean usuarioOk = enEdt(() -> {
            java.awt.Rectangle r = javax.swing.SwingUtilities.convertRectangle(
                    usuario.getParent(), usuario.getBounds(), barra);
            return r.y >= 0 && r.y + r.height <= barra.getHeight();
        });
        assertThat(usuarioOk).as("usuario en una sola fila").isTrue();
    }

    private static <T> T campo(Object contenedor, String nombreCampo, Class<T> tipo) {
        try {
            Field f = contenedor.getClass().getDeclaredField(nombreCampo);
            f.setAccessible(true);
            return tipo.cast(f.get(contenedor));
        } catch (ReflectiveOperationException ex) {
            throw new AssertionError("Sin campo " + nombreCampo, ex);
        }
    }
}
