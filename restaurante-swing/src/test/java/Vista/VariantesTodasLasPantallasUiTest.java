package Vista;

import Controlador.CategoriaControlador;
import Controlador.FavoritoControlador;
import Controlador.PedidosControlador;
import Controlador.PlatosControlador;
import Controlador.SalasControlador;
import Modelo.Config;
import Modelo.DetallePedido;
import Modelo.Pedidos;
import Modelo.Platos;
import Modelo.PlatosRepositorioMemoria;
import Modelo.Salas;
import Modelo.SalasRepositorioMemoria;
import Modelo.Usuario;
import Servicio.PlatosServicio;
import Servicio.PoliticaAcceso;
import Servicio.SalasServicio;
import com.restaurante.shared.dto.GrupoVarianteDto;
import com.restaurante.shared.dto.GrupoVarianteDto.Seleccion;
import com.restaurante.shared.dto.OpcionVarianteDto;
import com.restaurante.swing.cliente.AdaptadorVariantesHttp;
import java.awt.Component;
import java.awt.Container;
import java.awt.Window;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/**
 * Regresión integral de variantes/acompañamientos en todas las pantallas Swing:
 * 1) Toma de pedido tradicional (Pedido Normal, Atención Directa Modo A, Clásico, Pedido Rápido, Favoritos F4).
 * 2) Atención Directa Split (Modo C + Favoritos F4 + preservación en edición).
 * 3) Catálogo de Platos (ficha principal + manejo de errores + notificación tras configuración).
 */
class VariantesTodasLasPantallasUiTest extends UiTestBase {

    @Test
    void pedidoTradicionalSolicitaVariantesPermiteDosVariantesDelMismoPlatoYConstruyeDetalles() throws Exception {
        AdaptadorVariantesHttp adaptadorVar = Mockito.mock(AdaptadorVariantesHttp.class);
        when(adaptadorVar.listar(1)).thenReturn(variantesPabellon());

        Sistema sistema = crearSistemaConVariantes(adaptadorVar);
        JTable tblTemPlatos = campo(sistema, "tblTemPlatos", JTable.class);
        JTable tableMenu = campo(sistema, "tableMenu", JTable.class);
        JButton btnAddPlato = campo(sistema, "btnAddPlato", JButton.class);

        // Abrir Pedido Rápido para poblar tblTemPlatos (misma pantalla que Pedido Normal y Modo A)
        enEdt(() -> {
            try {
                Method abrirRapido = Sistema.class.getDeclaredMethod("abrirPedidoRapido");
                abrirRapido.setAccessible(true);
                abrirRapido.invoke(sistema);
            } catch (Exception ex) {
                throw new RuntimeException(ex);
            }
        });
        esperarCondicionOfallar(() -> tblTemPlatos.getRowCount() >= 1,
                Duration.ofSeconds(5), "catálogo tblTemPlatos cargado");

        // 1) Agregar Pabellón con Arroz (id=201)
        enEdt(() -> tblTemPlatos.setRowSelectionInterval(0, 0));
        SwingUtilities.invokeLater(btnAddPlato::doClick);
        JDialog modal1 = esperarModalSeleccion();
        enEdt(() -> {
            buscarPorNombre(modal1, "rbVarOpcion_101", JRadioButton.class).setSelected(true);
            buscarPorNombre(modal1, "cbVarOpcion_201", JCheckBox.class).setSelected(true);
            buscarPorNombre(modal1, "btnAceptarSeleccionVariantes", JButton.class).doClick();
        });
        esperarCondicionOfallar(() -> tableMenu.getRowCount() == 1,
                Duration.ofSeconds(5), "primera línea con variante agregada a tableMenu");

        // 2) Agregar el mismo Pabellón con Tajada (id=202) -> debe crear 2da fila, no fusionar
        SwingUtilities.invokeLater(btnAddPlato::doClick);
        JDialog modal2 = esperarModalSeleccion();
        enEdt(() -> {
            buscarPorNombre(modal2, "rbVarOpcion_102", JRadioButton.class).setSelected(true);
            buscarPorNombre(modal2, "cbVarOpcion_202", JCheckBox.class).setSelected(true);
            buscarPorNombre(modal2, "btnAceptarSeleccionVariantes", JButton.class).doClick();
        });
        esperarCondicionOfallar(() -> tableMenu.getRowCount() == 2,
                Duration.ofSeconds(5), "segunda línea del mismo plato con distinta variante");

        // 3) Agregar Pabellón con la MISMA variante que fila 0 -> debe sumar cantidad a 2
        SwingUtilities.invokeLater(btnAddPlato::doClick);
        JDialog modal3 = esperarModalSeleccion();
        enEdt(() -> {
            buscarPorNombre(modal3, "rbVarOpcion_101", JRadioButton.class).setSelected(true);
            buscarPorNombre(modal3, "cbVarOpcion_201", JCheckBox.class).setSelected(true);
            buscarPorNombre(modal3, "btnAceptarSeleccionVariantes", JButton.class).doClick();
        });
        esperarCondicionOfallar(() -> Integer.parseInt(tableMenu.getModel().getValueAt(0, 2).toString()) == 2,
                Duration.ofSeconds(5), "cantidad incrementada cuando coinciden variantes");

        assertThat(tableMenu.getRowCount()).isEqualTo(2);
        // Modelo conserva nombre puro; renderer muestra el resumen de variantes
        assertThat(tableMenu.getModel().getValueAt(0, 1).toString()).isEqualTo("Pabellón");
        Component celda0 = ejecutarEnEdt(() -> tableMenu.prepareRenderer(
                tableMenu.getCellRenderer(0, tableMenu.convertColumnIndexToView(1)),
                0, tableMenu.convertColumnIndexToView(1)));
        assertThat(((JLabel) celda0).getText()).contains("Pabellón").contains("Término: Medio").contains("Arroz");

        // 4) construirDetallesDesdeCarrito entrega idsOpcionesVariantes y texto para cocina
        List<DetallePedido> detalles = ejecutarEnEdt(() -> invocarConstruirDetalles(sistema));
        assertThat(detalles).hasSize(2);
        assertThat(detalles.get(0).getCantidad()).isEqualTo(2);
        assertThat(detalles.get(0).getIdsOpcionesVariantes()).containsExactlyInAnyOrder(101, 201);
        assertThat(detalles.get(0).getVariantes()).contains("Término: Medio").contains("Arroz");
        assertThat(detalles.get(1).getCantidad()).isEqualTo(1);
        assertThat(detalles.get(1).getIdsOpcionesVariantes()).containsExactlyInAnyOrder(102, 202);
        assertThat(detalles.get(1).getVariantes()).contains("Término: Tres cuartos").contains("Tajada");
    }

    @Test
    void editarPedidoExistenteEnTradicionalCargaYPreservaVariantes() throws Exception {
        AdaptadorVariantesHttp adaptadorVar = Mockito.mock(AdaptadorVariantesHttp.class);
        when(adaptadorVar.listar(1)).thenReturn(variantesPabellon());

        Sistema sistema = crearSistemaConVariantes(adaptadorVar);
        PedidosControlador pedidosCtrl = campo(sistema, "pedidosControlador", PedidosControlador.class);
        DetallePedido detExistente = new DetallePedido();
        detExistente.setId(501);
        detExistente.setIdPlato(1);
        detExistente.setNombre("Pabellón");
        detExistente.setCantidad(2);
        detExistente.setPrecioDecimal(new BigDecimal("12.00"));
        detExistente.setMonedaBase("USD");
        detExistente.setAplicaIva(true);
        detExistente.setComentario("sin sal");
        detExistente.setVariantes("Término: Medio | Acompañamiento: Arroz");
        detExistente.setEnviarCocina(true);
        when(pedidosCtrl.verPedidoDetalle(88)).thenReturn(List.of(detExistente));

        Pedidos ped = new Pedidos(88, 1, 3, "2026-12-23 11:00:00", new BigDecimal("24.00"),
                "Principal", "admin", "PENDIENTE", new BigDecimal("40.0000"), new BigDecimal("960.00"));
        Field fPed = Sistema.class.getDeclaredField("ped");
        fPed.setAccessible(true);
        Method btnMod = Sistema.class.getDeclaredMethod("btnModificarPedidoActionPerformed", java.awt.event.ActionEvent.class);
        btnMod.setAccessible(true);

        enEdt(() -> {
            try {
                fPed.set(sistema, ped);
                btnMod.invoke(sistema, new Object[]{null});
            } catch (Exception ex) {
                throw new RuntimeException(ex);
            }
        });

        JTable tableMenu = campo(sistema, "tableMenu", JTable.class);
        assertThat(tableMenu.getRowCount()).isEqualTo(1);
        assertThat(tableMenu.getModel().getValueAt(0, 9).toString())
                .isEqualTo("Término: Medio | Acompañamiento: Arroz");

        List<DetallePedido> detalles = ejecutarEnEdt(() -> invocarConstruirDetalles(sistema));
        assertThat(detalles).hasSize(1);
        assertThat(detalles.get(0).getNombre()).isEqualTo("Pabellón");
        assertThat(detalles.get(0).getVariantes()).isEqualTo("Término: Medio | Acompañamiento: Arroz");
    }

    @Test
    void favoritosF4EnTradicionalYSplitSolicitanVariantes() throws Exception {
        AdaptadorVariantesHttp adaptadorVar = Mockito.mock(AdaptadorVariantesHttp.class);
        when(adaptadorVar.listar(1)).thenReturn(variantesPabellon());

        Sistema sistema = crearSistemaConVariantes(adaptadorVar);
        Platos pabellon = plato(1, "Pabellón", "12.00");
        JTable tableMenu = campo(sistema, "tableMenu", JTable.class);

        // Favoritos en tradicional
        SwingUtilities.invokeLater(() -> sistema.agregarPlatoACarritoDirecto(pabellon));
        JDialog modalTrad = esperarModalSeleccion();
        enEdt(() -> {
            buscarPorNombre(modalTrad, "cbVarOpcion_201", JCheckBox.class).setSelected(true);
            buscarPorNombre(modalTrad, "btnAceptarSeleccionVariantes", JButton.class).doClick();
        });
        esperarCondicionOfallar(() -> tableMenu.getRowCount() == 1,
                Duration.ofSeconds(5), "favorito agregado a tableMenu con variantes");
        assertThat(tableMenu.getModel().getValueAt(0, 9).toString()).contains("Arroz");

        // Favoritos en Split
        PanelAtencionMesasSplit split = sistema.getPanelSplitScreen();
        enEdt(() -> {
            split.refrescarPlatos(List.of(pabellon));
            split.seleccionarMesa(2, "P2");
        });
        SwingUtilities.invokeLater(() -> split.agregarPlatoDirectoAlCarrito(pabellon));
        JDialog modalSplit = esperarModalSeleccion();
        enEdt(() -> {
            buscarPorNombre(modalSplit, "cbVarOpcion_202", JCheckBox.class).setSelected(true);
            buscarPorNombre(modalSplit, "btnAceptarSeleccionVariantes", JButton.class).doClick();
        });
        JTable tblCarrito = campo(split, "tblCarrito", JTable.class);
        esperarCondicionOfallar(() -> tblCarrito.getRowCount() == 1,
                Duration.ofSeconds(5), "favorito agregado a Split con variantes");
        assertThat(tblCarrito.getModel().getValueAt(0, 8).toString()).contains("Tajada");
        Component celdaSplit = ejecutarEnEdt(() -> tblCarrito.prepareRenderer(
                tblCarrito.getCellRenderer(0, tblCarrito.convertColumnIndexToView(1)),
                0, tblCarrito.convertColumnIndexToView(1)));
        assertThat(((JLabel) celdaSplit).getText()).contains("Pabellón").contains("Tajada");
    }

    @Test
    void panelVariantesEnCatalogoDePlatosMuestraCargaErrorYRefrescaConCambios() throws Exception {
        AdaptadorVariantesHttp adaptadorVar = Mockito.mock(AdaptadorVariantesHttp.class);
        when(adaptadorVar.listar(1))
                .thenReturn(variantesPabellon())
                .thenThrow(new RuntimeException("Servidor no responde"));

        Sistema sistema = crearSistemaConVariantes(adaptadorVar);
        Method cargarVar = Sistema.class.getDeclaredMethod("cargarVariantesPlatoEnFormulario", int.class);
        cargarVar.setAccessible(true);
        Method findPanel = Sistema.class.getDeclaredMethod("findPanelVariantes");
        findPanel.setAccessible(true);
        var txtIdPlato = campo(sistema, "txtIdPlato", javax.swing.JTextField.class);
        JButton btnConfig = campo(sistema, "btnConfigurarVariantes", JButton.class);
        JTextArea txtResumen = campo(sistema, "txtResumenVariantesPlato", JTextArea.class);

        // 1) Carga exitosa
        enEdt(() -> {
            txtIdPlato.setText("1");
            try {
                cargarVar.invoke(sistema, 1);
            } catch (Exception ex) {
                throw new RuntimeException(ex);
            }
        });
        esperarCondicionOfallar(() -> btnConfig.getText().contains("(2)")
                        && txtResumen.getText().contains("Acompañamiento"),
                Duration.ofSeconds(5), "resumen de 2 grupos cargado en ficha principal");
        JPanel pnl = ejecutarEnEdt(() -> {
            try {
                return (JPanel) findPanel.invoke(sistema);
            } catch (Exception ex) {
                throw new RuntimeException(ex);
            }
        });
        assertThat(pnl.isVisible()).isTrue();

        // 2) Ante error de carga, el panel NO desaparece silenciosamente
        enEdt(() -> {
            try {
                cargarVar.invoke(sistema, 1);
            } catch (Exception ex) {
                throw new RuntimeException(ex);
            }
        });
        esperarCondicionOfallar(() -> txtResumen.getText().contains("Servidor no responde"),
                Duration.ofSeconds(5), "error visible en resumen de variantes");
        assertThat(pnl.isVisible()).isTrue();

        // 3) DialogoConfigurarVariantes notifica RefrescoVistas.PLATOS al cerrar tras cambio
        AtomicInteger notificacionesPlatos = new AtomicInteger();
        RefrescoVistas.suscribir(RefrescoVistas.PLATOS, notificacionesPlatos::incrementAndGet);
        Mockito.doReturn(variantesPabellon()).when(adaptadorVar).listar(1);
        Mockito.doReturn(99).when(adaptadorVar).guardarGrupo(Mockito.any());
        AtomicInteger cambiosCallback = new AtomicInteger();
        DialogoConfigurarVariantes dlg = registrar(ejecutarEnEdt(() -> {
            DialogoConfigurarVariantes d = new DialogoConfigurarVariantes(
                    sistema, 1, "Pabellón", adaptadorVar, List.of(), cambiosCallback::incrementAndGet);
            d.setModal(false);
            d.setVisible(true);
            return d;
        }));
        esperarCondicionOfallar(() -> campo(dlg, "tblGrupos", JTable.class).getRowCount() == 2,
                Duration.ofSeconds(5), "modal cargado");
        enEdt(() -> {
            campo(dlg, "btnNuevoGrupo", JButton.class).doClick();
            campo(dlg, "txtNombreGrupo", javax.swing.JTextField.class).setText("Salsas");
            campo(dlg, "btnGuardarGrupo", JButton.class).doClick();
        });
        esperarCondicionOfallar(() -> notificacionesPlatos.get() >= 1,
                Duration.ofSeconds(5), "RefrescoVistas.PLATOS notificado al guardar variante");
        int antesDeCerrar = cambiosCallback.get();
        enEdt(dlg::dispose);
        esperarCondicionOfallar(() -> cambiosCallback.get() > antesDeCerrar,
                Duration.ofSeconds(5), "onCambio re-ejecutado al cerrar modal");
    }

    private Sistema crearSistemaConVariantes(AdaptadorVariantesHttp adaptadorVar) throws Exception {
        Usuario admin = new Usuario(1, "Admin", "admin", "x", "Administrador");
        PoliticaAcceso rbac = new PoliticaAcceso(admin);

        SalasRepositorioMemoria salasRepo = new SalasRepositorioMemoria()
                .sembrar(new Salas(1, "Principal", 4));
        PlatosRepositorioMemoria platosRepo = new PlatosRepositorioMemoria()
                .sembrar(plato(1, "Pabellón", "12.00"));

        SalasControlador salasCtrl = new SalasControlador(new SalasServicio(salasRepo, rbac));
        PlatosControlador platosCtrl = new PlatosControlador(new PlatosServicio(platosRepo, rbac));
        PedidosControlador pedidosCtrl = Mockito.mock(PedidosControlador.class);
        when(pedidosCtrl.getPoliticaAcceso()).thenReturn(rbac);
        when(pedidosCtrl.listarPedidos()).thenReturn(List.of());
        CategoriaControlador catCtrl = Mockito.mock(CategoriaControlador.class);
        when(catCtrl.listar()).thenReturn(List.of());
        FavoritoControlador favCtrl = Mockito.mock(FavoritoControlador.class);

        return registrar(ejecutarEnEdt(() -> {
            Sistema s = new Sistema(admin, salasCtrl, platosCtrl, pedidosCtrl,
                    catCtrl, favCtrl, null, () -> true, null, null, null, adaptadorVar);
            Config cfg = new Config();
            cfg.setTasaDolar(new BigDecimal("40.0000"));
            cfg.setIvaPorcentaje(new BigDecimal("16.00"));
            try {
                Field fConf = Sistema.class.getDeclaredField("conf");
                fConf.setAccessible(true);
                fConf.set(s, cfg);
            } catch (ReflectiveOperationException ex) {
                throw new RuntimeException(ex);
            }
            s.setVisible(true);
            return s;
        }));
    }

    @SuppressWarnings("unchecked")
    private List<DetallePedido> invocarConstruirDetalles(Sistema sistema) {
        try {
            Method m = Sistema.class.getDeclaredMethod("construirDetallesDesdeCarrito");
            m.setAccessible(true);
            return (List<DetallePedido>) m.invoke(sistema);
        } catch (Exception ex) {
            throw new AssertionError(ex);
        }
    }

    private static List<GrupoVarianteDto> variantesPabellon() {
        return List.of(
                new GrupoVarianteDto(1, 1, "Término", Seleccion.UNICA, 1, true, List.of(
                        new OpcionVarianteDto(101, 1, "Medio", 1, true),
                        new OpcionVarianteDto(102, 1, "Tres cuartos", 2, true))),
                new GrupoVarianteDto(2, 1, "Acompañamiento", Seleccion.MULTIPLE, 2, true, List.of(
                        new OpcionVarianteDto(201, 2, "Arroz", 1, true),
                        new OpcionVarianteDto(202, 2, "Tajada", 2, true)))
        );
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

    private JDialog esperarModalSeleccion() throws Exception {
        AtomicReference<JDialog> encontrado = new AtomicReference<>();
        esperarCondicionOfallar(() -> {
            for (Window w : Window.getWindows()) {
                if (w instanceof JDialog d && d.isShowing() && "dialogoSeleccionVariantes".equals(d.getName())) {
                    encontrado.set(d);
                    return true;
                }
            }
            return false;
        }, Duration.ofSeconds(5), "diálogo de selección de variantes visible");
        return encontrado.get();
    }

    private static <T extends Component> T buscarPorNombre(Container raiz, String nombre, Class<T> tipo) {
        T hallado = buscarPorNombreOpcional(raiz, nombre, tipo);
        if (hallado == null) {
            throw new AssertionError("No se encontró componente '" + nombre + "'");
        }
        return hallado;
    }

    private static <T extends Component> T buscarPorNombreOpcional(Container raiz, String nombre, Class<T> tipo) {
        for (Component c : raiz.getComponents()) {
            if (nombre.equals(c.getName()) && tipo.isInstance(c)) {
                return tipo.cast(c);
            }
            if (c instanceof Container sub) {
                T hallado = buscarPorNombreOpcional(sub, nombre, tipo);
                if (hallado != null) return hallado;
            }
        }
        return null;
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
