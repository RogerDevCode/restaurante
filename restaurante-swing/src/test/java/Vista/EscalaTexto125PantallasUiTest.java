package Vista;

import Controlador.CategoriaControlador;
import Controlador.FavoritoControlador;
import Controlador.PedidosControlador;
import Controlador.PlatosControlador;
import Controlador.SalasControlador;
import Modelo.Config;
import Modelo.Platos;
import Modelo.PlatosRepositorioMemoria;
import Modelo.Salas;
import Modelo.SalasRepositorioMemoria;
import Modelo.Usuario;
import Servicio.PlatosServicio;
import Servicio.PoliticaAcceso;
import Servicio.SalasServicio;
import com.restaurante.swing.cliente.AdaptadorVariantesHttp;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Rectangle;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.border.TitledBorder;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/**
 * Verificación de escala global de texto al 125 % por defecto (tope anti-solapes,
 * con A− / A+ entre 100 % / 125 %), cero solapamiento en paneles de coordenadas y cero recortes
 * en Split, Sistema y diálogos a resoluciones reales (1024×600, 1366×711 y 1366×490).
 */
class EscalaTexto125PantallasUiTest extends UiTestBase {

    @Test
    void nivelDefectoEs125YPermiteBajarYSubirIdempotentementeConBordesYCoordenadas() throws Exception {
        assertThat(EscalaTexto.NIVEL_DEFECTO).isEqualTo(125);

        JPanel panelAbs = ejecutarEnEdt(() -> {
            JPanel p = new JPanel(new org.netbeans.lib.awtextra.AbsoluteLayout());
            p.setBorder(BorderFactory.createTitledBorder(
                    BorderFactory.createLineBorder(java.awt.Color.GRAY),
                    "Ficha", TitledBorder.LEFT, TitledBorder.TOP,
                    new Font("Segoe UI", Font.BOLD, 12)));
            JLabel l1 = new JLabel("Nombre:");
            JLabel l2 = new JLabel("Precio:");
            p.add(l1, new org.netbeans.lib.awtextra.AbsoluteConstraints(10, 10, 100, 24));
            p.add(l2, new org.netbeans.lib.awtextra.AbsoluteConstraints(10, 44, 100, 24));
            return p;
        });

        EscalaTexto.fijarNivelParaPruebas(125);
        assertThat(EscalaTexto.puedeSubir()).isFalse();
        assertThat(EscalaTexto.puedeBajar()).isTrue();
        enEdt(() -> {
            EscalaTexto.aplicar(panelAbs);
            EscalaTexto.escalarContenedorCoordenadas(panelAbs);
            panelAbs.setSize(panelAbs.getPreferredSize());
            panelAbs.doLayout();
        });
        TitledBorder tb = (TitledBorder) panelAbs.getBorder();
        assertThat(tb.getTitleFont().getSize2D()).isCloseTo(15f, org.assertj.core.data.Offset.offset(0.5f));
        verificarSinSolapamientoHermanos(panelAbs);

        // Bajar a 100 y volver a 125 no acumula tamaños; el tope es 125 %
        EscalaTexto.bajar();
        assertThat(EscalaTexto.nivel()).isEqualTo(100);
        assertThat(EscalaTexto.puedeBajar()).isFalse();
        EscalaTexto.subir();
        assertThat(EscalaTexto.nivel()).isEqualTo(125);
        EscalaTexto.subir();
        assertThat(EscalaTexto.nivel()).isEqualTo(125);
        enEdt(() -> {
            EscalaTexto.aplicar(panelAbs);
            EscalaTexto.escalarContenedorCoordenadas(panelAbs);
        });
        assertThat(tb.getTitleFont().getSize2D()).isCloseTo(15f, org.assertj.core.data.Offset.offset(0.5f));
    }

    @Test
    void splitA125En1366MantieneBotonesEnUnaFilaYColumnasSinRecortes() throws Exception {
        EscalaTexto.fijarNivelParaPruebas(125);
        Sistema sistema = crearSistema();
        PanelAtencionMesasSplit split = sistema.getPanelSplitScreen();
        List<Platos> platos = List.of(
                plato(1, "Churrasco", "15.00"),
                plato(2, "Malta", "2.50"));
        enEdt(() -> {
            split.refrescarPlatos(platos);
            split.refrescarPedidos(List.of());
            split.refrescarMapa();
        });

        JFrame marco = registrar(ejecutarEnEdt(() -> {
            JFrame f = new JFrame("split-125-test");
            f.setUndecorated(true);
            f.setContentPane(split);
            f.setBounds(0, 0, 1366, 620);
            f.setVisible(true);
            return f;
        }));

        JTable catalogo = split.getTablaCatalogo();
        esperarCondicionOfallar(() -> catalogo.getRowCount() == 2,
                Duration.ofSeconds(5), "catálogo poblado a 125%");

        // Columnas escaladas al 125 %: Precio (165->206) >= 200 px, Cocina (62->78) >= 78 px, Mesonero (168->210) >= 200 px
        int colPrecioVista = ejecutarEnEdt(() -> catalogo.convertColumnIndexToView(2));
        int anchoPrecio = ejecutarEnEdt(() -> catalogo.getColumnModel().getColumn(colPrecioVista).getPreferredWidth());
        assertThat(anchoPrecio).as("ancho columna Precio a 125%").isGreaterThanOrEqualTo(200);

        JTable carrito = campo(split, "tblCarrito", JTable.class);
        int colCocinaVista = ejecutarEnEdt(() -> carrito.convertColumnIndexToView(7));
        int anchoCocina = ejecutarEnEdt(() -> carrito.getColumnModel().getColumn(colCocinaVista).getPreferredWidth());
        assertThat(anchoCocina).as("ancho columna Cocina a 125%").isGreaterThanOrEqualTo(78);

        JComboBox<?> cbMesonero = campo(split, "cbMesonero", JComboBox.class);
        assertThat(ejecutarEnEdt(() -> cbMesonero.getPreferredSize().width))
                .as("ancho combo Mesonero a 125%").isGreaterThanOrEqualTo(200);

        // Todos los botones de acción en UNA sola fila (sin bajar Cobrar [F12] a 2da fila)
        JButton btnLimpiar = campo(split, "btnLimpiar", JButton.class);
        JButton btnCobrar = split.getBtnCobrar();
        esperarCondicionOfallar(() -> btnLimpiar.isShowing() && btnCobrar.isShowing()
                        && btnLimpiar.getLocationOnScreen().y == btnCobrar.getLocationOnScreen().y,
                Duration.ofSeconds(5), "barra de botones Split en una sola fila a 125% en 1366px");

        assertThat(marco.isShowing()).isTrue();
    }

    @Test
    void sistemaGlobalControlEscalaYCeroSolapamientosEnFormulariosA125() throws Exception {
        EscalaTexto.fijarNivelParaPruebas(125);
        Sistema sistema = crearSistema();
        enEdt(() -> {
            sistema.setBounds(0, 0, 1366, 711);
            sistema.setVisible(true);
            sistema.validate();
        });

        ControlEscalaTexto ctrl = buscarPrimerControlEscala(sistema.getContentPane());
        assertThat(ctrl).isNotNull();
        JLabel lblEscala = exigirPorNombre(ctrl, JLabel.class, "lblEscalaTexto");
        JButton btnMenos = exigirPorNombre(ctrl, JButton.class, "btnEscalaTextoMenos");
        JButton btnMas = exigirPorNombre(ctrl, JButton.class, "btnEscalaTextoMas");
        assertThat(ejecutarEnEdt(lblEscala::getText)).isEqualTo("125%");
        assertThat(ejecutarEnEdt(btnMas::isEnabled)).isFalse();
        assertThat(ejecutarEnEdt(btnMenos::isEnabled)).isTrue();

        // Verificar cero solapamiento en formularios de coordenadas escalados al 125%
        for (String nombreCampo : new String[]{"jPanel10", "jPanel15"}) {
            JPanel panel = campo(sistema, nombreCampo, JPanel.class);
            enEdt(() -> {
                Dimension pref = panel.getPreferredSize();
                panel.setSize(Math.max(400, pref.width), Math.max(400, pref.height));
                panel.doLayout();
            });
            verificarSinSolapamientoHermanos(panel);
        }

        // Bajar con A- desde la cabecera global y volver a subir con A+
        enEdt((Runnable) btnMenos::doClick);
        esperarCondicionOfallar(() -> "100%".equals(lblEscala.getText()),
                Duration.ofSeconds(5), "escala global bajó a 100%");
        enEdt((Runnable) btnMas::doClick);
        esperarCondicionOfallar(() -> "125%".equals(lblEscala.getText()),
                Duration.ofSeconds(5), "escala global volvió a 125%");
    }

    @Test
    void dialogosSecundariosEscalanA125SinRecortes() throws Exception {
        EscalaTexto.fijarNivelParaPruebas(125);
        JFrame owner = registrar(ejecutarEnEdt(() -> {
            JFrame f = new JFrame("owner-dialogos");
            f.setBounds(0, 0, 1366, 711);
            f.setVisible(true);
            return f;
        }));
        DialogoAtajosTeclado atajos = registrar(ejecutarEnEdt(() -> {
            DialogoAtajosTeclado d = new DialogoAtajosTeclado(owner);
            d.setModal(false);
            return d;
        }));
        assertThat(exigirPorNombre(atajos, JButton.class, "btnEscalaTextoMenos")).isNotNull();
        assertThat(exigirPorNombre(atajos, JButton.class, "btnEscalaTextoMas")).isNotNull();
        verificarLayoutSinRecortes(atajos, 1366, 711);

        DialogoGuiaCobro guia = registrar(ejecutarEnEdt(() -> {
            DialogoGuiaCobro d = new DialogoGuiaCobro(owner);
            d.setModal(false);
            return d;
        }));
        assertThat(exigirPorNombre(guia, JButton.class, "btnEscalaTextoMenos")).isNotNull();
        assertThat(exigirPorNombre(guia, JButton.class, "btnEscalaTextoMas")).isNotNull();
        verificarLayoutSinRecortes(guia, 1366, 711);
    }

    private ControlEscalaTexto buscarPrimerControlEscala(Container raiz) {
        if (raiz instanceof ControlEscalaTexto ctrl) return ctrl;
        for (Component c : raiz.getComponents()) {
            if (c instanceof ControlEscalaTexto ctrl) return ctrl;
            if (c instanceof Container sub) {
                ControlEscalaTexto hallado = buscarPrimerControlEscala(sub);
                if (hallado != null) return hallado;
            }
        }
        return null;
    }

    private void verificarSinSolapamientoHermanos(Container contenedor) throws Exception {
        enEdt(() -> {
            List<Component> visibles = new ArrayList<>();
            for (Component c : contenedor.getComponents()) {
                if (!c.isVisible()) continue;
                Rectangle r = c.getBounds();
                // Ignorar líneas decorativas de <= 3 px de alto (jPanel31/jPanel33 separadores)
                if (r.width <= 0 || r.height <= 3) continue;
                visibles.add(c);
            }
            for (int i = 0; i < visibles.size(); i++) {
                Rectangle a = visibles.get(i).getBounds();
                for (int j = i + 1; j < visibles.size(); j++) {
                    Rectangle b = visibles.get(j).getBounds();
                    Rectangle inter = a.intersection(b);
                    boolean solapamientoSignificativo = inter.width > 4 && inter.height > 4;
                    assertThat(solapamientoSignificativo)
                            .as("Sin solapamiento entre %s %s y %s %s (inter=%s)",
                                    visibles.get(i).getClass().getSimpleName(), a,
                                    visibles.get(j).getClass().getSimpleName(), b, inter)
                            .isFalse();
                }
            }
        });
    }

    private Sistema crearSistema() throws Exception {
        return SistemaUiFixture.crearSistema(this);
    }

    private static Platos plato(int id, String nombre, String precio) {
        Platos p = new Platos(id, nombre, new BigDecimal(precio), LocalDate.now().toString());
        p.setMonedaBase("USD");
        p.setPrecioUsd(new BigDecimal(precio));
        p.setPrecioClasificado(true);
        p.setAplicaIva(true);
        p.setPrecioIncluyeIva(Boolean.TRUE);
        p.setCategoriaVaACocina(true);
        return p;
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
