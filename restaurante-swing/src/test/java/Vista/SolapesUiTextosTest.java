package Vista;

import java.awt.Component;
import java.awt.Container;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JTabbedPane;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SolapesUiTextosTest extends UiTestBase {

    private static final String[] TITULOS_ENCABEZADO = {
            "INICIO - SELECCIÓN DE SALA", "GESTIÓN DE SALAS", "SELECCIÓN DE MESAS",
            "TOMA DE PEDIDO", "CAJA Y FACTURACIÓN", "HISTORIAL Y CIERRES",
            "CONFIGURACIÓN", "USUARIOS", "GESTIÓN DE PLATOS",
            "ATENCIÓN DIRECTA (SPLIT)", "DASHBOARD", "ACERCA DE", "GESTIÓN DE CATEGORÍAS"};

    @Test
    void ningunTextoTruncadoNoIntencional() throws Exception {
        Sistema sistema = SistemaUiFixture.crearSistema(this);
        JTabbedPane tabs = enEdt(sistema::getJTabbedPane1);
        List<String> fallos = new ArrayList<>();
        int[][] tamanos = {{1366, 768}, {2732, 768}};
        for (int escala : new int[]{150, 125, 100}) {
            EscalaTexto.fijarNivelParaPruebas(escala);
            for (int[] tam : tamanos) {
                enEdt(() -> {
                    sistema.setBounds(0, 0, tam[0], tam[1]);
                    sistema.setVisible(true);
                    sistema.revalidate();
                });
                Thread.sleep(150);
                for (int i = 0; i < tabs.getTabCount(); i++) {
                    final int idx = i;
                    enEdt(() -> {
                        tabs.setSelectedIndex(idx);
                        sistema.revalidate();
                    });
                    Thread.sleep(80);
                    esperarTituloEstable(tabs.getComponentAt(idx), idx);
                    String tituloTab = enEdt(() -> tabs.getTitleAt(idx));
                    fallos.addAll(analizarPagina(tabs.getComponentAt(idx),
                            tituloTab + " @" + tam[0] + "px " + escala + "%"));
                    if ("Datos de la Empresa".equals(tituloTab)) {
                        fallos.addAll(analizarSubTabsEmpresa(sistema, tam[0], escala));
                    }
                    if ("Dashboard".equals(tituloTab)) {
                        fallos.addAll(analizarSubTabsDashboard(sistema, tam[0], escala));
                    }
                }
            }
        }
        assertThat(String.join("\n", fallos)).isEmpty();
    }

    @Test
    void botonEstadoUsuarioSeRedimensionaAlCambiarTexto() throws Exception {
        EscalaTexto.fijarNivelParaPruebas(150);
        Sistema sistema = SistemaUiFixture.crearSistema(this);
        enEdt(() -> {
            sistema.setBounds(0, 0, 1366, 768);
            sistema.setVisible(true);
            sistema.getJTabbedPane1().setSelectedIndex(
                    sistema.getJTabbedPane1().indexOfTab("Usuarios"));
            sistema.revalidate();
        });
        Thread.sleep(250);
        enEdt(sistema::actualizarEstadoBotonesUsuarios);
        JButton btn = campo(sistema, "btnEstadoUsuario", JButton.class);
        List<DetectorSolapesUi.Hallazgo> hallazgos =
                enEdt(() -> DetectorSolapesUi.analizar((Container) sistema.getJTabbedPane1()
                        .getComponentAt(sistema.getJTabbedPane1().indexOfTab("Usuarios"))));
        boolean trunc = hallazgos.stream()
                .anyMatch(h -> h.tipo() == DetectorSolapesUi.Tipo.TEXTO_TRUNCADO && h.a() == btn);
        assertThat(trunc).as("btnEstadoUsuario sin truncar a 150%").isFalse();
    }

    private List<String> analizarPagina(Component pagina, String contexto) throws Exception {
        List<DetectorSolapesUi.Hallazgo> hallazgos =
                enEdt(() -> DetectorSolapesUi.analizar((Container) pagina));
        return hallazgos.stream()
                .filter(h -> h.tipo() == DetectorSolapesUi.Tipo.TEXTO_TRUNCADO
                        || h.tipo() == DetectorSolapesUi.Tipo.RECORTE_VERTICAL)
                .map(h -> contexto + " -> " + h.tipo() + ": " + h.descripcion())
                .distinct()
                .toList();
    }

    private List<String> analizarSubTabsEmpresa(Sistema sistema, int ancho, int escala) throws Exception {
        JTabbedPane sub = campo(sistema, "tabConfigDerecha", JTabbedPane.class);
        List<String> fallos = new ArrayList<>();
        for (int i = 0; i < sub.getTabCount(); i++) {
            final int idx = i;
            enEdt(() -> {
                sub.setSelectedIndex(idx);
                sistema.revalidate();
            });
            Thread.sleep(100);
            fallos.addAll(analizarPagina(sub.getComponentAt(idx),
                    "Empresa/" + enEdt(() -> sub.getTitleAt(idx)) + " @" + ancho + "px " + escala + "%"));
        }
        enEdt(() -> sub.setSelectedIndex(0));
        return fallos;
    }

    private List<String> analizarSubTabsDashboard(Sistema sistema, int ancho, int escala) throws Exception {
        JTabbedPane sub = campo(sistema, "tabDashboardInterno", JTabbedPane.class);
        List<String> fallos = new ArrayList<>();
        for (int i = 0; i < sub.getTabCount(); i++) {
            final int idx = i;
            enEdt(() -> {
                sub.setSelectedIndex(idx);
                sistema.revalidate();
            });
            Thread.sleep(100);
            fallos.addAll(analizarPagina(sub.getComponentAt(idx),
                    "Dashboard/" + enEdt(() -> sub.getTitleAt(idx)) + " @" + ancho + "px " + escala + "%"));
        }
        enEdt(() -> sub.setSelectedIndex(0));
        return fallos;
    }

    private void esperarTituloEstable(Component pagina, int idx) throws Exception {
        if (idx < 0 || idx >= TITULOS_ENCABEZADO.length || pagina == null) return;
        String esperado = TITULOS_ENCABEZADO[idx];
        long fin = System.currentTimeMillis() + 6000;
        while (System.currentTimeMillis() < fin) {
            String actual = enEdt(() -> {
                for (Component t : buscarTitulos(pagina)) {
                    if (t instanceof JLabel lbl) return lbl.getText();
                }
                return null;
            });
            if (esperado.equals(actual)) return;
            Thread.sleep(150);
        }
    }

    private List<Component> buscarTitulos(Component raiz) {
        List<Component> salida = new ArrayList<>();
        recolectarTitulos(raiz, salida);
        return salida;
    }

    private void recolectarTitulos(Component c, List<Component> salida) {
        if (c instanceof JLabel && "uxTituloEncabezado".equals(c.getName())) salida.add(c);
        if (c instanceof Container cont) {
            for (Component h : cont.getComponents()) recolectarTitulos(h, salida);
        }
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
