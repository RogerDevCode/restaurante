package Vista;

import Controlador.CategoriaControlador;
import Controlador.FavoritoControlador;
import Controlador.PedidosControlador;
import Controlador.PlatosControlador;
import Controlador.SalasControlador;
import Modelo.Config;
import Modelo.FavoritoRepositorio;
import Modelo.Platos;
import Modelo.PlatosRepositorio;
import Modelo.ResultadoActualizacionPrecios;
import Modelo.Salas;
import Modelo.SalasRepositorioMemoria;
import Modelo.Usuario;
import Servicio.FavoritoServicio;
import Servicio.PlatosServicio;
import Servicio.PoliticaAcceso;
import Servicio.SalasServicio;
import com.restaurante.swing.cliente.AdaptadorVariantesHttp;
import java.awt.Component;
import java.awt.Rectangle;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import javax.swing.JLabel;
import javax.swing.JTable;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/**
 * Verifica que los platos favoritos siempre aparezcan primero con distintivo '★ '
 * en las tres JTable de platos del cliente Swing (Catálogo admin, Toma clásica y Split)
 * y que el marcado de favoritos refresque y muestre inmediatamente la fila superior.
 */
class FavoritosPrimeroEnTablasUiTest extends UiTestBase {

    @Test
    void favoritosAparecenPrimeroConEstrellaEnLasTresJTablesDePlatos() throws Exception {
        RepoPlatosConFavoritos repo = new RepoPlatosConFavoritos();
        repo.agregar(plato(1, "Agua Mineral", "Bebidas", false, new BigDecimal("50")));
        repo.agregar(plato(2, "Arepa Clasica", "Entradas", false, new BigDecimal("20")));
        repo.agregar(plato(3, "Zumo Natural", "Bebidas", true, BigDecimal.ZERO));
        repo.agregar(plato(4, "Torta Especial", "Postres", true, new BigDecimal("3")));

        Sistema sistema = crearSistema(repo);

        esperarCondicionOfallar(() -> sistema.getTablePlatos().getRowCount() == 4
                        && sistema.getTblTemPlatos().getRowCount() == 4
                        && sistema.getPanelSplitScreen() != null
                        && sistema.getPanelSplitScreen().getTablaCatalogo().getRowCount() == 4,
                Duration.ofSeconds(5), "las tres tablas cargan los 4 platos");

        ejecutarEnEdt(() -> {
            verificarOrdenYEstrella(sistema.getTablePlatos(), "TablePlatos");
            verificarOrdenYEstrella(sistema.getTblTemPlatos(), "tblTemPlatos");
            verificarOrdenYEstrella(sistema.getPanelSplitScreen().getTablaCatalogo(), "tblCatalogoPlatos");
            return null;
        });
    }

    @Test
    void refrescoPlatosActualizaTablePlatosAdemasDeTomaYSplit() throws Exception {
        RepoPlatosConFavoritos repo = new RepoPlatosConFavoritos();
        repo.agregar(plato(1, "Arepa Reina", "Entradas", false, BigDecimal.ZERO));
        repo.agregar(plato(2, "Pabellon Criollo", "Platos", false, BigDecimal.ZERO));
        repo.agregar(plato(3, "Zarzuela de Mariscos", "Platos", false, BigDecimal.ZERO));

        Sistema sistema = crearSistema(repo);

        esperarCondicionOfallar(() -> sistema.getTablePlatos().getRowCount() == 3
                        && sistema.getTblTemPlatos().getRowCount() == 3
                        && sistema.getPanelSplitScreen().getTablaCatalogo().getRowCount() == 3,
                Duration.ofSeconds(5), "carga inicial sin favoritos");

        // Simular marcado desde la pestaña Categorías o terminal remoto (SSE) -> RefrescoVistas.PLATOS
        repo.marcar("Zarzuela de Mariscos", true);
        RefrescoVistas.notificar(RefrescoVistas.PLATOS);

        esperarCondicionOfallar(() -> {
            JTable admin = sistema.getTablePlatos();
            JTable toma = sistema.getTblTemPlatos();
            JTable split = sistema.getPanelSplitScreen().getTablaCatalogo();
            return "Zarzuela de Mariscos".equals(Tables.valorModelo(admin, 0, 1))
                    && "Zarzuela de Mariscos".equals(Tables.valorModelo(toma, 0, 1))
                    && "Zarzuela de Mariscos".equals(Tables.valorModelo(split, 0, 1));
        }, Duration.ofSeconds(5), "Zarzuela de Mariscos sube a fila 0 en las tres JTables");

        ejecutarEnEdt(() -> {
            assertThat(iconoRenderizado(sistema.getTablePlatos(), 0, 0)).isNotNull();
            assertThat(iconoRenderizado(sistema.getTblTemPlatos(), 0, 0)).isNotNull();
            assertThat(iconoRenderizado(sistema.getPanelSplitScreen().getTablaCatalogo(), 0, 0)).isNotNull();
            assertThat(textoRenderizado(sistema.getTablePlatos(), 0, 0)).doesNotContain("★");
            assertThat(textoRenderizado(sistema.getTblTemPlatos(), 0, 0)).doesNotContain("★");
            assertThat(textoRenderizado(sistema.getPanelSplitScreen().getTablaCatalogo(), 0, 0)).doesNotContain("★");
            return null;
        });
    }

    @Test
    void marcarFavoritoEnFichaCrudSubeAlInicioYDesplazaScrollAFilaCero() throws Exception {
        RepoPlatosConFavoritos repo = new RepoPlatosConFavoritos();
        for (int i = 1; i <= 35; i++) {
            repo.agregar(plato(i, String.format(Locale.ROOT, "Plato %02d", i), "Platos", false, BigDecimal.ZERO));
        }

        Sistema sistema = crearSistema(repo);
        esperarCondicionOfallar(() -> sistema.getTablePlatos().getRowCount() == 35,
                Duration.ofSeconds(5), "TablePlatos carga los 35 platos");

        // Abrir pestaña Platos con tamaño real y bajar el scroll hasta la última fila (Plato 35)
        ejecutarEnEdt(() -> {
            sistema.setSize(1280, 720);
            sistema.setVisible(true);
            sistema.getBtnPlatos().doClick();
            JTable tabla = sistema.getTablePlatos();
            tabla.setRowSelectionInterval(34, 34);
            tabla.scrollRectToVisible(tabla.getCellRect(34, 0, true));
            return null;
        });

        esperarCondicionOfallar(() -> "Plato 35".equals(sistema.getTxtNombrePlato().getText().trim()),
                Duration.ofSeconds(5), "ficha carga Plato 35");

        ejecutarEnEdt(() -> {
            sistema.getChkFavoritoFicha().setSelected(true);
            sistema.guardarOActualizarPlato();
            return null;
        });

        esperarCondicionOfallar(() -> "Plato 35".equals(Tables.valorModelo(sistema.getTablePlatos(), 0, 1))
                        && "Plato 35".equals(Tables.valorModelo(sistema.getTblTemPlatos(), 0, 1))
                        && "Plato 35".equals(Tables.valorModelo(sistema.getPanelSplitScreen().getTablaCatalogo(), 0, 1)),
                Duration.ofSeconds(5), "Plato 35 sube a fila 0 en las tres JTables");

        esperarCondicionOfallar(() -> {
            JTable tabla = sistema.getTablePlatos();
            Rectangle visible = tabla.getVisibleRect();
            Rectangle fila0 = tabla.getCellRect(0, 0, true);
            return visible.height > 0 && visible.intersects(fila0);
        }, Duration.ofSeconds(5), "el viewport de TablePlatos se desplaza para mostrar la fila 0");

        ejecutarEnEdt(() -> {
            assertThat(iconoRenderizado(sistema.getTablePlatos(), 0, 0)).isNotNull();
            assertThat(textoRenderizado(sistema.getTablePlatos(), 0, 0)).isEqualTo("Plato 35");
            assertThat(sistema.getTablePlatos().getSelectedRow()).isEqualTo(-1);
            return null;
        });
    }

    private static void verificarOrdenYEstrella(JTable tabla, String etiqueta) {
        assertThat(Tables.valorModelo(tabla, 0, 1))
                .as("%s fila 0 debe ser el favorito con mayor ranking", etiqueta)
                .isEqualTo("Torta Especial");
        assertThat(Tables.valorModelo(tabla, 1, 1))
                .as("%s fila 1 debe ser el segundo favorito", etiqueta)
                .isEqualTo("Zumo Natural");
        assertThat(Tables.valorModelo(tabla, 2, 1))
                .as("%s fila 2 debe ser el no-favorito con mayor ranking", etiqueta)
                .isEqualTo("Agua Mineral");
        assertThat(Tables.valorModelo(tabla, 3, 1))
                .as("%s fila 3", etiqueta)
                .isEqualTo("Arepa Clasica");

        assertThat(iconoRenderizado(tabla, 0, 0)).as("%s fila 0 icono estrella", etiqueta).isNotNull();
        assertThat(iconoRenderizado(tabla, 1, 0)).as("%s fila 1 icono estrella", etiqueta).isNotNull();
        assertThat(iconoRenderizado(tabla, 2, 0)).as("%s fila 2 sin icono estrella", etiqueta).isNull();
        assertThat(iconoRenderizado(tabla, 3, 0)).as("%s fila 3 sin icono estrella", etiqueta).isNull();
        assertThat(textoRenderizado(tabla, 0, 0)).as("%s fila 0 sin caracter ★", etiqueta).doesNotContain("★");
        assertThat(textoRenderizado(tabla, 1, 0)).as("%s fila 1 sin caracter ★", etiqueta).doesNotContain("★");
    }

    private static javax.swing.Icon iconoRenderizado(JTable tabla, int fila, int colVista) {
        Object val = tabla.getValueAt(fila, colVista);
        Component c = tabla.getCellRenderer(fila, colVista)
                .getTableCellRendererComponent(tabla, val, false, false, fila, colVista);
        return c instanceof JLabel lbl ? lbl.getIcon() : null;
    }

    private static String textoRenderizado(JTable tabla, int fila, int colVista) {
        Object val = tabla.getValueAt(fila, colVista);
        Component c = tabla.getCellRenderer(fila, colVista)
                .getTableCellRendererComponent(tabla, val, false, false, fila, colVista);
        return c instanceof JLabel lbl ? lbl.getText() : String.valueOf(val);
    }

    private Sistema crearSistema(RepoPlatosConFavoritos repo) throws Exception {
        Usuario admin = new Usuario(1, "Admin", "admin", "x", "Administrador");
        PoliticaAcceso rbac = new PoliticaAcceso(admin);
        SalasRepositorioMemoria salasRepo = new SalasRepositorioMemoria().sembrar(new Salas(1, "Principal", 4));
        SalasControlador salasCtrl = new SalasControlador(new SalasServicio(salasRepo, rbac));
        PlatosControlador platosCtrl = new PlatosControlador(new PlatosServicio(repo, rbac));
        PedidosControlador pedidosCtrl = Mockito.mock(PedidosControlador.class);
        when(pedidosCtrl.getPoliticaAcceso()).thenReturn(rbac);
        when(pedidosCtrl.listarPedidos()).thenReturn(List.of());
        CategoriaControlador catCtrl = Mockito.mock(CategoriaControlador.class);
        when(catCtrl.listar()).thenReturn(List.of());
        FavoritoControlador favCtrl = new FavoritoControlador(new FavoritoServicio(repo, rbac));
        AdaptadorVariantesHttp varHttp = Mockito.mock(AdaptadorVariantesHttp.class);
        com.restaurante.swing.cliente.AdaptadorConfiguracionHttp cfgHttp = Mockito.mock(com.restaurante.swing.cliente.AdaptadorConfiguracionHttp.class);
        Config cfg = new Config();
        cfg.setTasaDolar(new BigDecimal("36.5000"));
        cfg.setIvaPorcentaje(new BigDecimal("16.00"));
        cfg.setNombre("Restaurante Test");
        when(cfgHttp.cargarEmpresa()).thenReturn(cfg);
        when(cfgHttp.obtener(Mockito.anyString(), Mockito.anyString())).thenAnswer(inv -> inv.getArgument(1));
        com.restaurante.swing.cliente.AdaptadorOperacionHttp opHttp = Mockito.mock(com.restaurante.swing.cliente.AdaptadorOperacionHttp.class);
        when(opHttp.obtenerDashboardGerencial()).thenReturn(new com.restaurante.shared.dto.DashboardGerencialDto(
                BigDecimal.ZERO, BigDecimal.ZERO, 0, BigDecimal.ZERO, BigDecimal.ZERO, 0,
                0, 0, List.of(), List.of(), List.of(), List.of()));
        when(opHttp.obtenerResumenVentas(Mockito.any(), Mockito.any(), Mockito.any())).thenReturn(new com.restaurante.shared.dto.ResumenVentasDto(
                LocalDate.now().toString(), LocalDate.now().toString(),
                BigDecimal.ZERO, BigDecimal.ZERO, 0, new BigDecimal("36.50"), List.of()));
        return registrar(ejecutarEnEdt(() -> {
            Sistema sistema = new Sistema(admin, salasCtrl, platosCtrl, pedidosCtrl,
                    catCtrl, favCtrl, null, () -> true, null, cfgHttp, opHttp, varHttp);
            Field fConf = Sistema.class.getDeclaredField("conf");
            fConf.setAccessible(true);
            fConf.set(sistema, cfg);
            return sistema;
        }));
    }

    private static Platos plato(int id, String nombre, String categoria, boolean favorito, BigDecimal ranking) {
        Platos p = new Platos(id, nombre, new BigDecimal("10.00"), LocalDate.now().toString());
        p.setMonedaBase("USD");
        p.setPrecioUsd(new BigDecimal("10.00"));
        p.setPrecioVes(new BigDecimal("365.00"));
        p.setPrecioClasificado(true);
        p.setAplicaIva(true);
        p.setPrecioIncluyeIva(Boolean.FALSE);
        p.setCategoriaNombre(categoria);
        p.setCategoriaVaACocina(true);
        p.setFavorito(favorito);
        p.setRankingTotal(ranking);
        return p;
    }

    private static final class RepoPlatosConFavoritos implements PlatosRepositorio, FavoritoRepositorio {
        private final List<Platos> platos = new ArrayList<>();
        private final Set<String> favoritos = ConcurrentHashMap.newKeySet();
        final java.util.concurrent.atomic.AtomicInteger llamadasListar = new java.util.concurrent.atomic.AtomicInteger();

        void agregar(Platos p) {
            platos.add(p);
            if (p.isFavorito()) {
                favoritos.add(clave(p.getNombre()));
            }
        }

        private static String clave(String nombre) {
            return nombre == null ? "" : nombre.trim().toLowerCase(Locale.ROOT);
        }

        @Override
        public synchronized List<Platos> listarPorFecha(String nombre, String fecha) {
            String f = nombre == null ? "" : nombre.trim().toLowerCase(Locale.ROOT);
            List<Platos> salida = new ArrayList<>();
            for (Platos p : platos) {
                if (f.isEmpty() || p.getNombre().toLowerCase(Locale.ROOT).contains(f)) {
                    Platos copia = clonar(p);
                    copia.setFavorito(favoritos.contains(clave(p.getNombre())));
                    salida.add(copia);
                }
            }
            return salida;
        }

        @Override
        public synchronized List<Platos> listarPlatosParaVenta(String nombre, String fecha) {
            return listarPorFecha(nombre, fecha).stream()
                    .filter(p -> p.isPrecioClasificado() && !p.isOculto())
                    .toList();
        }

        @Override
        public synchronized boolean registrar(Platos plato) {
            plato.setId(platos.size() + 1);
            platos.add(clonar(plato));
            return true;
        }

        @Override
        public synchronized boolean modificar(Platos plato) {
            for (int i = 0; i < platos.size(); i++) {
                if (platos.get(i).getId() == plato.getId()) {
                    platos.set(i, clonar(plato));
                    return true;
                }
            }
            return false;
        }

        @Override
        public synchronized ResultadoActualizacionPrecios modificarProductoYRecalcularPendientes(Platos plato, String usuario) {
            modificar(plato);
            return new ResultadoActualizacionPrecios(plato, 0, BigDecimal.ZERO, BigDecimal.ZERO, List.of(), 0);
        }

        @Override
        public synchronized int contarPedidosAbiertosConPlato(int idPlato) {
            return 0;
        }

        @Override
        public synchronized boolean eliminar(int id) {
            return platos.removeIf(p -> p.getId() == id);
        }

        @Override
        public synchronized Optional<Platos> buscarActivoPorNombre(String nombre) {
            return platos.stream().filter(p -> clave(p.getNombre()).equals(clave(nombre))).findFirst().map(this::clonar);
        }

        @Override
        public boolean marcar(String nombrePlato, boolean favorito) {
            if (favorito) {
                favoritos.add(clave(nombrePlato));
            } else {
                favoritos.remove(clave(nombrePlato));
            }
            return true;
        }

        private Platos clonar(Platos p) {
            Platos c = new Platos(p.getId(), p.getNombre(), p.getPrecioDecimal(), p.getFecha());
            c.setMonedaBase(p.getMonedaBase());
            c.setPrecioUsd(p.getPrecioUsd());
            c.setPrecioVes(p.getPrecioVes());
            c.setPrecioClasificado(p.isPrecioClasificado());
            c.setAplicaIva(p.isAplicaIva());
            c.setPrecioIncluyeIva(p.getPrecioIncluyeIva());
            c.setIdCategoria(p.getIdCategoria());
            c.setCategoriaNombre(p.getCategoriaNombre());
            c.setCategoriaColor(p.getCategoriaColor());
            c.setCategoriaVaACocina(p.isCategoriaVaACocina());
            c.setEnviarCocina(p.getEnviarCocina());
            c.setFavorito(p.isFavorito());
            c.setOculto(p.isOculto());
            c.setRankingTotal(p.getRankingTotal());
            return c;
        }
    }
}
