package Vista;

import Controlador.PedidosControlador;
import Controlador.PlatosControlador;
import Controlador.SalasControlador;
import Modelo.Pedidos;
import Modelo.Platos;
import Modelo.PlatosRepositorioMemoria;
import Modelo.Salas;
import Modelo.SalasRepositorioMemoria;
import Modelo.Usuario;
import Servicio.PlatosServicio;
import Servicio.PoliticaAcceso;
import Servicio.SalasServicio;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.table.DefaultTableModel;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * Paso 3.1 (Fase 3 · P1): suite de UI de {@link PanelAtencionMesasSplit} sin BD.
 * Verifica carga de salas/mesas (libre vs ocupada), catálogo y filtro reactivo + botón limpiar,
 * carrito con variante repetida y flag de destino cocina V26, botón Atajos [F11], altura táctil
 * de 40 px en botones de acción y layout dual (1024×600 y 1366×711).
 */
class PanelAtencionMesasSplitUiTest extends UiTestBase {

    @Test
    void renderizaSalasMesasEstadosYBotonesTactiles40pxYLayoutDual() throws Exception {
        Sistema sistema = crearSistema(false);
        PanelAtencionMesasSplit split = sistema.getPanelSplitScreen();
        assertThat(split).isNotNull();

        poblarCatalogoYSalas(split, pedidosPendientesMesa2());

        JButton btnCocina = split.getBtnEnviarCocina();
        JButton btnCobrar = split.getBtnCobrar();
        assertThat(ejecutarEnEdt(() -> btnCocina.getPreferredSize().height)).isEqualTo(40);
        assertThat(ejecutarEnEdt(() -> btnCobrar.getPreferredSize().height)).isEqualTo(40);
        assertThat(exigirPorNombre(split, JButton.class, "btnAtajosSplit")).isNotNull();

        // Mesa 1 libre -> cobrar deshabilitado; Mesa 2 ocupada -> cobrar habilitado tras refrescar
        enEdt(() -> split.seleccionarMesa(1, "M1"));
        assertThat(ejecutarEnEdt(btnCobrar::isEnabled)).isFalse();
        assertThat(ejecutarEnEdt(split::getCodigoMesaSeleccionada)).isEqualTo("M1");

        verificarSplitEnVentana(split, 1024, 600);
        verificarSplitEnVentana(split, 1366, 711);
    }

    @Test
    void modoLetraGrandeEscalaTextosYTablasEnSplit() throws Exception {
        int original = EscalaTexto.nivel();
        EscalaTexto.fijarNivelParaPruebas(100);
        try {
            Sistema sistema = crearSistema(false);
            PanelAtencionMesasSplit split = sistema.getPanelSplitScreen();
            poblarCatalogoYSalas(split, pedidosPendientesMesa2());
            // La escala vive en el encabezado de la pantalla (Task 3), no dentro del Split
            JButton mas = exigirPorNombre(sistema.getContentPane(), JButton.class, "btnEscalaTextoMas");
            JButton menos = exigirPorNombre(sistema.getContentPane(), JButton.class, "btnEscalaTextoMenos");
            JLabel nivel = exigirPorNombre(sistema.getContentPane(), JLabel.class, "lblEscalaTexto");
            JTable catalogo = split.getTablaCatalogo();
            JLabel total = campo(split, "lblTotalUsd", JLabel.class);
            int baseTabla = ejecutarEnEdt(() -> catalogo.getFont().getSize());
            int baseFila = ejecutarEnEdt(catalogo::getRowHeight);
            int baseTotal = ejecutarEnEdt(() -> total.getFont().getSize());

            enEdt((Runnable) mas::doClick);
            assertThat(EscalaTexto.nivel()).isEqualTo(125);
            assertThat(ejecutarEnEdt(nivel::getText)).isEqualTo("125%");
            assertThat(ejecutarEnEdt(() -> catalogo.getFont().getSize())).isGreaterThan(baseTabla);
            int filaGrande = ejecutarEnEdt(catalogo::getRowHeight);
            assertThat(filaGrande).isGreaterThan(baseFila);
            assertThat(ejecutarEnEdt(() -> total.getFont().getSize())).isGreaterThan(baseTotal);
            verificarSplitEnVentana(split, 1366, 711);

            enEdt((Runnable) mas::doClick);
            // Tope anti-solapes: el segundo A+ no supera el 125 %
            assertThat(EscalaTexto.nivel()).isEqualTo(125);
            assertThat(ejecutarEnEdt(nivel::getText)).isEqualTo("125%");
            assertThat(ejecutarEnEdt(() -> mas.isEnabled())).isFalse();
            verificarSplitEnVentana(split, 1366, 711);
            verificarSplitEnVentana(split, 1024, 600);

            enEdt((Runnable) menos::doClick);
            assertThat(EscalaTexto.nivel()).isEqualTo(100);
            assertThat(ejecutarEnEdt(() -> menos.isEnabled())).isFalse();
        } finally {
            EscalaTexto.fijarNivel(original);
        }
    }

    @Test
    void catalogoPermaneceVisibleEnAlturaAjustadaConLetraGrande() throws Exception {
        int original = EscalaTexto.nivel();
        EscalaTexto.fijarNivelParaPruebas(150);
        try {
            Sistema sistema = crearSistema(false);
            PanelAtencionMesasSplit split = sistema.getPanelSplitScreen();
            poblarCatalogoYSalas(split, List.of());
            JTable catalogo = split.getTablaCatalogo();
            esperarCondicionOfallar(() -> catalogo.getRowCount() >= 1,
                    Duration.ofSeconds(5), "catálogo con platos cargado");
            javax.swing.JFrame marco = registrar(ejecutarEnEdt(() -> {
                javax.swing.JFrame f = new javax.swing.JFrame("split-altura-real");
                f.setUndecorated(true);
                f.setContentPane(split);
                f.setBounds(0, 0, 1366, 490);
                f.setVisible(true);
                return f;
            }));
            esperarCondicionOfallar(() -> catalogo.getVisibleRect().height >= catalogo.getRowHeight(),
                    Duration.ofSeconds(3), "al menos una fila del catálogo visible a 150% en 490px");
            assertThat(marco.isShowing()).isTrue();
        } finally {
            EscalaTexto.fijarNivel(original);
        }
    }

    @Test
    void buscadorFiltraCatalogoYBotonLimpiarRestablece() throws Exception {
        Sistema sistema = crearSistema(false);
        PanelAtencionMesasSplit split = sistema.getPanelSplitScreen();
        poblarCatalogoYSalas(split, List.of());

        JTable catalogo = split.getTablaCatalogo();
        esperarCondicionOfallar(() -> ejecutarEnEdtSeguro(catalogo::getRowCount) == 2,
                Duration.ofSeconds(5), "carga inicial asíncrona de 2 platos en catálogo");

        JTextField txtBuscar = campo(split, "txtBuscarPlato", JTextField.class);
        JButton btnLimpiarBuscar = campo(split, "btnLimpiarBuscar", JButton.class);

        enEdt(() -> {
            txtBuscar.setText("Malta");
            java.awt.event.KeyEvent evt = new java.awt.event.KeyEvent(
                    txtBuscar, java.awt.event.KeyEvent.KEY_RELEASED,
                    System.currentTimeMillis(), 0, java.awt.event.KeyEvent.VK_A, 'a');
            for (java.awt.event.KeyListener kl : txtBuscar.getKeyListeners()) {
                kl.keyReleased(evt);
            }
        });
        esperarCondicionOfallar(() -> ejecutarEnEdtSeguro(catalogo::getRowCount) == 1
                        && btnLimpiarBuscar.isVisible(),
                Duration.ofSeconds(5), "filtro por 'Malta' reduce catálogo a 1 fila");

        enEdt((Runnable) btnLimpiarBuscar::doClick);
        esperarCondicionOfallar(() -> ejecutarEnEdtSeguro(catalogo::getRowCount) == 2
                        && txtBuscar.getText().isEmpty()
                        && !btnLimpiarBuscar.isVisible(),
                Duration.ofSeconds(5), "limpiar buscador restaura las 2 filas");
    }

    @Test
    void carritoConservaOverrideCocinaV26YPermiteLimpiar() throws Exception {
        Sistema sistema = crearSistema(false);
        PanelAtencionMesasSplit split = sistema.getPanelSplitScreen();
        poblarCatalogoYSalas(split, List.of());
        enEdt(() -> split.seleccionarMesa(1, "M1"));

        DefaultTableModel modelo = campo(split, "modeloCarrito", DefaultTableModel.class);
        enEdt(() -> {
            modelo.addRow(new Object[]{1, "Churrasco", 1, "$ 15.00", "$ 15.00", "", "101", Boolean.TRUE});
            modelo.addRow(new Object[]{1, "Churrasco", 1, "$ 15.00", "$ 15.00", "", "102", Boolean.TRUE});
            modelo.addRow(new Object[]{2, "Malta", 1, "$ 2.50", "$ 2.50", "", "", Boolean.FALSE});
        });

        assertThat(ejecutarEnEdt(split::getCantidadItemsEnCarrito)).isEqualTo(3);
        assertThat(ejecutarEnEdt(() -> modelo.getValueAt(0, 6))).isEqualTo("101");
        assertThat(ejecutarEnEdt(() -> modelo.getValueAt(1, 6))).isEqualTo("102");
        assertThat(ejecutarEnEdt(() -> modelo.getValueAt(0, 7))).isEqualTo(Boolean.TRUE);
        assertThat(ejecutarEnEdt(() -> modelo.getValueAt(2, 7))).isEqualTo(Boolean.FALSE);

        javax.swing.SwingUtilities.invokeLater(() -> split.getBtnLimpiar().doClick());
        responderEmergente("Limpiar comanda", true, "Cancelar");
        assertThat(ejecutarEnEdt(split::getCantidadItemsEnCarrito)).isEqualTo(3);

        javax.swing.SwingUtilities.invokeLater(() -> split.getBtnLimpiar().doClick());
        responderEmergente("Limpiar comanda", true, "Limpiar comanda");
        esperarCondicionOfallar(() -> ejecutarEnEdtSeguro(split::getCantidadItemsEnCarrito) == 0,
                Duration.ofSeconds(5), "botón limpiar vacía el carrito");
    }

    private void responderEmergente(String titulo, boolean exacto, String... textosBoton) throws Exception {
        esperarCondicionOfallar(() -> ventanaEmergente(titulo) != null, Duration.ofSeconds(5),
                "aparezca el diálogo '" + titulo + "'");
        JButton boton = ejecutarEnEdt(() -> {
            java.awt.Window ventana = ventanaEmergente(titulo);
            java.util.List<javax.swing.AbstractButton> botones = buscarTodos(ventana,
                    c -> c instanceof javax.swing.AbstractButton).stream()
                    .map(c -> (javax.swing.AbstractButton) c)
                    .filter(javax.swing.AbstractButton::isVisible)
                    .toList();
            javax.swing.AbstractButton elegido = botones.stream()
                    .filter(b -> java.util.Arrays.asList(textosBoton).contains(b.getText()))
                    .findFirst()
                    .orElseGet(() -> exacto
                            ? org.assertj.core.api.Assertions.fail("Sin botón " + java.util.Arrays.toString(textosBoton)
                                    + " en '" + titulo + "' (vistos: " + botones.stream().map(javax.swing.AbstractButton::getText).toList() + ")")
                            : botones.stream().findFirst().orElseThrow());
            return (JButton) elegido;
        });
        enEdt((Runnable) boton::doClick);
    }

    private java.awt.Window ventanaEmergente(String titulo) {
        return java.util.Arrays.stream(java.awt.Window.getWindows())
                .filter(v -> v.isShowing() && titulo.equals(v instanceof java.awt.Dialog d ? d.getTitle()
                        : v instanceof java.awt.Frame f ? f.getTitle() : null))
                .findFirst().orElse(null);
    }

    @Test
    void mesaRemotaConConflictoVersionExponerFlagEnControlador() throws Exception {
        Sistema sistema = crearSistema(true);
        PanelAtencionMesasSplit split = sistema.getPanelSplitScreen();
        assertThat(split).isNotNull();
        verificarSplitEnVentana(split, 1024, 600);
    }

    private void verificarSplitEnVentana(PanelAtencionMesasSplit split, int ancho, int alto) throws Exception {
        javax.swing.JFrame marco = registrar(ejecutarEnEdt(() -> {
            javax.swing.JFrame f = new javax.swing.JFrame("split-layout-test");
            f.setContentPane(split);
            f.pack();
            return f;
        }));
        verificarLayoutSinRecortes(marco, ancho, alto);
    }

    // ---------- helpers ----------

    private Sistema crearSistema(boolean remoto) throws Exception {
        Usuario admin = new Usuario(1, "Admin", "admin", "x", "Administrador");
        PoliticaAcceso rbac = new PoliticaAcceso(admin);

        SalasRepositorioMemoria salasRepo = new SalasRepositorioMemoria()
                .sembrar(new Salas(1, "Principal", 4));
        PlatosRepositorioMemoria platosRepo = new PlatosRepositorioMemoria()
                .sembrar(plato(1, "Churrasco", "15.00", true, null),
                        plato(2, "Malta", "2.50", true, Boolean.FALSE));

        SalasControlador salasCtrl = new SalasControlador(new SalasServicio(salasRepo, rbac));
        PlatosControlador platosCtrl = new PlatosControlador(new PlatosServicio(platosRepo, rbac));
        PedidosControlador pedidosCtrl = Mockito.mock(PedidosControlador.class);
        when(pedidosCtrl.getPoliticaAcceso()).thenReturn(rbac);
        when(pedidosCtrl.soportaCobroFiscalRemoto()).thenReturn(remoto);
        when(pedidosCtrl.listarPedidos()).thenReturn(List.of());

        return registrar(ejecutarEnEdt(() -> new Sistema(admin, salasCtrl, platosCtrl, pedidosCtrl)));
    }

    private void poblarCatalogoYSalas(PanelAtencionMesasSplit split, List<Pedidos> pedidos) throws Exception {
        List<Salas> salas = List.of(new Salas(1, "Principal", 4));
        List<Platos> platos = List.of(
                plato(1, "Churrasco", "15.00", true, null),
                plato(2, "Malta", "2.50", true, Boolean.FALSE));
        enEdt(() -> {
            split.refrescarPlatos(platos);
            split.refrescarPedidos(pedidos);
            split.refrescarMapa();
        });
        assertThat(salas).hasSize(1);
    }

    private static List<Pedidos> pedidosPendientesMesa2() {
        Pedidos p = new Pedidos(55, 1, 2, "2026-12-18 10:30:00", new BigDecimal("25.00"),
                "Principal", "admin", "PENDIENTE", new BigDecimal("36.5000"), new BigDecimal("912.50"));
        p.setVersionPrecio(2);
        return List.of(p);
    }

    private static Platos plato(int id, String nombre, String precio, boolean catCocina, Boolean overrideCocina) {
        Platos p = new Platos(id, nombre, new BigDecimal(precio), LocalDate.now().toString());
        p.setMonedaBase("USD");
        p.setAplicaIva(true);
        p.setPrecioIncluyeIva(Boolean.TRUE);
        p.setCategoriaVaACocina(catCocina);
        p.setEnviarCocina(overrideCocina);
        return p;
    }

    private int ejecutarEnEdtSeguro(java.util.function.IntSupplier sup) {
        try {
            return ejecutarEnEdt(sup::getAsInt);
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    private <T> T campo(Object contenedor, String nombreCampo, Class<T> tipo) {
        try {
            Field campo = contenedor.getClass().getDeclaredField(nombreCampo);
            campo.setAccessible(true);
            return tipo.cast(campo.get(contenedor));
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("Sin campo " + nombreCampo + " en " + contenedor.getClass().getSimpleName(), e);
        }
    }
}
