package Vista;

import Modelo.Categoria;
import Modelo.Mesonero;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Point;
import java.awt.Rectangle;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.SwingUtilities;
import javax.swing.table.DefaultTableModel;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Prueba de estrés con datos poblados sobre TODAS las pantallas (13 pestañas +
 * subtabs de Dashboard y Configuración) en dos escenarios:
 *  - Happy Path: operación realista diaria (1366x768 @ 100%)
 *  - Peor Caso : carga masiva + textos largos + viewport ajustado (1280x720 @ 100% y 1024x640 @ 150%)
 */
class EstresPantallasDatosUiTest extends UiTestBase {

    @Test
    void happyPathTodasLasPantallasPobladasSinInflacionNiSolapes() throws Exception {
        EscalaTexto.fijarNivelParaPruebas(100);
        Sistema sistema = SistemaUiFixture.crearSistema(this);
        poblarTodasLasPantallas(sistema, 4, 12, 30, 8, 12, false);

        Set<String> fallos = new LinkedHashSet<>();
        enEdt(() -> {
            sistema.setBounds(0, 0, 1366, 768);
            sistema.setVisible(true);
            sistema.validate();
        });
        Thread.sleep(200);

        JTabbedPane tabs = enEdt(sistema::getJTabbedPane1);
        int totalTabs = enEdt(tabs::getTabCount);
        for (int i = 0; i < totalTabs; i++) {
            final int idx = i;
            String titulo = enEdt(() -> tabs.getTitleAt(idx));
            enEdt(() -> {
                tabs.setSelectedIndex(idx);
                sistema.validate();
            });
            Thread.sleep(100);

            Component pagina = enEdt(() -> tabs.getComponentAt(idx));
            verificarContenidoNoInflado(pagina, titulo + " [Happy 1366x768@100%]", 820, fallos);
            auditarConScroll(sistema, pagina, titulo + " [Happy 1366x768@100%]", fallos);
            auditarSubtabsSiAplica(sistema, titulo, "Happy 1366x768@100%", 820, fallos);
        }

        // Validar además botones y tablas clave en Split (Happy Path)
        verificarSplitVisibleEnPantalla(sistema, 1366, 768, 100, true, fallos);
        assertThat(String.join("\n", fallos)).isEmpty();
    }

    @Test
    void peorCasoCargaMasivaYTextosLargosEnTodasLasPantallas() throws Exception {
        Sistema sistema = SistemaUiFixture.crearSistema(this);
        poblarTodasLasPantallas(sistema, 25, 45, 120, 40, 150, true);

        Set<String> fallos = new LinkedHashSet<>();
        int[][] escenarios = {
            {1280, 720, 100},
            {1024, 640, 150}
        };

        JTabbedPane tabs = enEdt(sistema::getJTabbedPane1);
        int totalTabs = enEdt(tabs::getTabCount);
        for (int[] esc : escenarios) {
            int w = esc[0], h = esc[1], escala = esc[2];
            int techoAltoPref = (escala >= 150) ? 1050 : 850;
            String tag = "PeorCaso " + w + "x" + h + "@" + escala + "%";
            EscalaTexto.fijarNivelParaPruebas(escala);
            enEdt(() -> {
                sistema.setBounds(0, 0, w, h);
                sistema.setVisible(true);
                sistema.validate();
            });
            Thread.sleep(200);

            for (int i = 0; i < totalTabs; i++) {
                final int idx = i;
                String titulo = enEdt(() -> tabs.getTitleAt(idx));
                enEdt(() -> {
                    tabs.setSelectedIndex(idx);
                    sistema.revalidate();
                    sistema.validate();
                });
                Thread.sleep(200);

                Component pagina = enEdt(() -> tabs.getComponentAt(idx));
                verificarContenidoNoInflado(pagina, titulo + " [" + tag + "]", techoAltoPref, fallos);
                auditarConScroll(sistema, pagina, titulo + " [" + tag + "]", fallos);
                auditarSubtabsSiAplica(sistema, titulo, tag, techoAltoPref, fallos);
            }
        }

        // En el peor caso (45 mesas + 120 platos + 25 ítems en carrito) a 1280x720@100%:
        // ITEMS DEL PEDIDO y Enviar a Cocina siguen visibles en pantalla (nunca empujados a y=2000).
        verificarSplitVisibleEnPantalla(sistema, 1280, 720, 100, false, fallos);
        assertThat(String.join("\n", fallos)).isEmpty();
    }

    private void poblarTodasLasPantallas(Sistema sistema, int nSalas, int nMesas, int nPlatos,
            int nCats, int nRegistros, boolean textosLargos) throws Exception {
        String sufijo = textosLargos ? " ESPECIAL RESERVA DE LA CASA PARRILLA MAR Y TIERRA" : "";
        enEdt(() -> {
            // 1. PanelSalas (Inicio)
            JPanel panelSalas = campo(sistema, "PanelSalas", JPanel.class);
            panelSalas.removeAll();
            for (int i = 1; i <= nSalas; i++) {
                JButton b = new JButton("SALA " + i + (textosLargos ? " TERRAZA VIP EXTERIOR" : ""));
                b.setPreferredSize(new Dimension(180, 140));
                panelSalas.add(b);
            }

            // 2. PanelMesas + tabs de sala (Selección de Mesas)
            JPanel panelMesas = campo(sistema, "PanelMesas", JPanel.class);
            panelMesas.removeAll();
            for (int i = 1; i <= nMesas; i++) {
                JButton b = new JButton("P-" + i + " Mesa " + i);
                b.setPreferredSize(new Dimension(130, 110));
                panelMesas.add(b);
            }
            JPanel tabsSalas = campo(sistema, "panelTabsSalasDirecto", JPanel.class);
            tabsSalas.removeAll();
            for (int i = 1; i <= Math.min(nSalas, 12); i++) {
                tabsSalas.add(new JButton("SALA " + i + (textosLargos ? " PRINCIPAL VIP" : "")));
            }

            // 3. Tablas Swing principales de Sistema
            llenarTabla(campo(sistema, "tableSala", JTable.class), nSalas,
                    i -> new Object[]{i, "Sala " + i + sufijo, nMesas, "Salón"});
            llenarTabla(campo(sistema, "tblTemPlatos", JTable.class), nPlatos,
                    i -> new Object[]{i, "Plato " + i + sufijo, "$ 15.00 (Bs. 14250.00)", "$"});
            llenarTabla(campo(sistema, "tableMenu", JTable.class), Math.min(25, nPlatos),
                    i -> new Object[]{i, "Plato pedido " + i + sufijo, 2, "$ 15.00", "$ 30.00", "Sin cebolla"});
            llenarTabla(campo(sistema, "tableFinalizar", JTable.class), Math.min(30, nPlatos),
                    i -> new Object[]{i, "Ítem factura " + i + sufijo, 2, "15.00", "30.00", "Nota"});
            llenarTabla(campo(sistema, "tablaPagosFac", JTable.class), textosLargos ? 8 : 2,
                    i -> new Object[]{"Pago Móvil #" + i, "VES", "14250.00", "15.00", "REF" + i});
            llenarTabla(campo(sistema, "TablePedidos", JTable.class), nRegistros,
                    i -> new Object[]{i, "Sala Principal", "Admin", "P-" + (i % 20 + 1), "2026-12-30 12:00", "45.00", "FINALIZADO"});
            llenarTabla(campo(sistema, "TablePlatos", JTable.class), nPlatos,
                    i -> new Object[]{i, "Plato catálogo " + i + sufijo, "15.00", "14250.00", "Carnes", "USD"});
            llenarTabla(campo(sistema, "TableUsuarios", JTable.class), Math.min(50, nRegistros),
                    i -> new Object[]{i, "Usuario Operador " + i + (textosLargos ? " Apellido Compuesto Largo" : ""),
                            "user" + i + "@restaurante.local", "Cajero", "Activo"});

            // 4. Categorías
            @SuppressWarnings("unchecked")
            DefaultListModel<Categoria> modCat = campo(sistema, "modeloListaCategorias", DefaultListModel.class);
            modCat.clear();
            for (int i = 1; i <= nCats; i++) {
                modCat.addElement(new Categoria(i, "Categoría " + i + (textosLargos ? " Gastronomía Especial" : ""),
                        "#1E88E5", i, true));
            }

            // 5. Dashboard (tablas de ventas, clientes, facturas, top platos, mesoneros)
            llenarTabla(campo(sistema, "tableMetodosResumen", JTable.class), textosLargos ? 10 : 4,
                    i -> new Object[]{"Método " + i, i * 3, "$ 120.00", "Bs. 114000.00", "15%"});
            llenarTabla(campo(sistema, "tableClientes", JTable.class), Math.min(80, nRegistros),
                    i -> new Object[]{"V-123456" + i, "Cliente Frecuente " + i + sufijo, "0414-0000" + i, 5, "$ 250.00", "Bs. 237500.00"});
            llenarTabla(campo(sistema, "tableFacturasCliente", JTable.class), Math.min(80, nRegistros),
                    i -> new Object[]{"FAC-" + i, "2026-12-30", "Sala Principal", "P-1", "$ 40.00", "Bs. 38000.00", "Carlos", "FINALIZADO"});
            llenarTabla(campo(sistema, "tableTopPlatos", JTable.class), Math.min(80, nPlatos),
                    i -> new Object[]{"Plato Top " + i + sufijo, 10 + i, "$ 300.00", "Bs. 285000.00"});
            llenarTabla(campo(sistema, "tableMesonerosDashboard", JTable.class), Math.min(40, nRegistros),
                    i -> new Object[]{"Mesonero " + i + (textosLargos ? " Rodríguez de los Santos" : ""),
                            20, 1, new BigDecimal("420.50"), new BigDecimal("399475.00"), new BigDecimal("21.03")});

            // 6. Configuración (Mesoneros + Roles y Permisos)
            llenarTabla(campo(sistema, "tableMesonerosConfig", JTable.class), Math.min(40, nRegistros),
                    i -> new Object[]{i, "Mesonero Config " + i + sufijo, "Activo", "0412-111" + i});
            JPanel pnlPerm = campo(sistema, "pnlListaPermisosRol", JPanel.class);
            pnlPerm.removeAll();
            int nPerm = textosLargos ? 35 : 12;
            for (int i = 1; i <= nPerm; i++) {
                pnlPerm.add(new JCheckBox("Permiso operativo del sistema #" + i));
            }

            // 7. Split (Mesas + Catálogo + Carrito + Mesonero)
            PanelAtencionMesasSplit split = sistema.getPanelSplitScreen();
            fijarCampo(split, "idSalaSeleccionada", 1);
            fijarCampo(split, "nombreSalaSeleccionada", "SALA PRINCIPAL");
            fijarCampo(split, "cantMesasSalaSeleccionada", nMesas);
            try {
                Method m = PanelAtencionMesasSplit.class.getDeclaredMethod(
                        "mostrarMesasEnGrilla", Map.class, Map.class, Map.class);
                m.setAccessible(true);
                m.invoke(split, Collections.emptyMap(), Collections.emptyMap(), Collections.emptyMap());
            } catch (ReflectiveOperationException ex) {
                throw new AssertionError(ex);
            }
            DefaultTableModel catSplit = campo(split, "modeloCatalogoPlatos", DefaultTableModel.class);
            catSplit.setRowCount(0);
            for (int i = 1; i <= nPlatos; i++) {
                catSplit.addRow(new Object[]{i, "Plato Split " + i + sufijo, "$ 16.00 (Bs. 15200.00)"});
            }
            split.seleccionarMesaParaComanda(1, "P-1", -1);
            DefaultTableModel carSplit = campo(split, "modeloCarrito", DefaultTableModel.class);
            carSplit.setRowCount(0);
            int nCarrito = textosLargos ? 25 : 4;
            for (int i = 1; i <= nCarrito; i++) {
                carSplit.addRow(new Object[]{i, "Ítem Split " + i + sufijo, 2, "$ 16.00", "$ 32.00", "", "", Boolean.TRUE, ""});
            }
            @SuppressWarnings("unchecked")
            JComboBox<Object> cbMes = campo(split, "cbMesonero", JComboBox.class);
            Mesonero mes = new Mesonero();
            mes.setId(77);
            mes.setNombreCompleto(textosLargos ? "María Alejandra Rodríguez de los Santos" : "Carlos Pérez");
            cbMes.addItem(mes);
            cbMes.setSelectedItem(mes);
        });
    }

    private void verificarContenidoNoInflado(Component pagina, String etiqueta, int techoAlto, Set<String> fallos) throws Exception {
        JScrollPane sp = buscarScrollDirecto(pagina);
        if (sp == null) return;
        Component vista = enEdt(() -> sp.getViewport().getView());
        if (vista == null) return;
        // Acerca de es una tarjeta informativa larga por diseño; resto debe permanecer acotado.
        if (etiqueta.startsWith("Acerca de")) return;
        int prefH = enEdt(() -> vista.getPreferredSize().height);
        if (prefH > techoAlto) {
            fallos.add(etiqueta + " -> INFLACION_ALTO: preferredHeight=" + prefH + " > " + techoAlto);
        }
    }

    private void auditarSubtabsSiAplica(Sistema sistema, String titulo, String tag, int techoAlto, Set<String> fallos) throws Exception {
        if ("Datos de la Empresa".equals(titulo)) {
            JTabbedPane sub = campo(sistema, "tabConfigDerecha", JTabbedPane.class);
            int n = enEdt(sub::getTabCount);
            for (int i = 0; i < n; i++) {
                final int idx = i;
                String subTit = enEdt(() -> sub.getTitleAt(idx));
                enEdt(() -> {
                    sub.setSelectedIndex(idx);
                    sistema.validate();
                });
                Thread.sleep(60);
                Component p = enEdt(() -> sub.getComponentAt(idx));
                auditarConScroll(sistema, p, "Config/" + subTit + " [" + tag + "]", fallos);
            }
        } else if ("Dashboard".equals(titulo)) {
            JTabbedPane sub = campo(sistema, "tabDashboardInterno", JTabbedPane.class);
            int n = enEdt(sub::getTabCount);
            for (int i = 0; i < n; i++) {
                final int idx = i;
                String subTit = enEdt(() -> sub.getTitleAt(idx));
                enEdt(() -> {
                    sub.setSelectedIndex(idx);
                    sistema.validate();
                });
                Thread.sleep(60);
                Component p = enEdt(() -> sub.getComponentAt(idx));
                auditarConScroll(sistema, p, "Dashboard/" + subTit + " [" + tag + "]", fallos);
            }
        }
    }

    private void verificarSplitVisibleEnPantalla(Sistema sistema, int w, int h, int escala,
            boolean exigirCobrarSinScroll, Set<String> fallos) throws Exception {
        EscalaTexto.fijarNivelParaPruebas(escala);
        PanelAtencionMesasSplit split = enEdt(sistema::getPanelSplitScreen);
        JTabbedPane tabs = enEdt(sistema::getJTabbedPane1);
        enEdt(() -> {
            sistema.setBounds(0, 0, w, h);
            tabs.setSelectedIndex(tabs.indexOfTab("Atención Directa (Split)"));
            sistema.validate();
        });
        Thread.sleep(150);

        JScrollPane scrollExterno = buscarScrollAncestro(split);
        JTable tblCarrito = campo(split, "tblCarrito", JTable.class);
        JButton btnEnviar = campo(split, "btnEnviarCocina", JButton.class);
        JButton btnCobrar = enEdt(split::getBtnCobrar);

        Rectangle visRect = enEdt(() -> scrollExterno.getViewport().getViewRect());
        Component vpCarrito = enEdt(tblCarrito::getParent);
        Rectangle rectCarrito = enEdt(() -> SwingUtilities.convertRectangle(
                vpCarrito.getParent(), vpCarrito.getBounds(), scrollExterno.getViewport().getView()));
        Rectangle rectEnviar = enEdt(() -> SwingUtilities.convertRectangle(
                btnEnviar.getParent(), btnEnviar.getBounds(), scrollExterno.getViewport().getView()));
        Rectangle rectCobrar = enEdt(() -> SwingUtilities.convertRectangle(
                btnCobrar.getParent(), btnCobrar.getBounds(), scrollExterno.getViewport().getView()));

        int altoVisibleCarrito = visRect.intersection(rectCarrito).height;
        if (altoVisibleCarrito < 50) {
            fallos.add("Split " + w + "x" + h + ": ITEMS DEL PEDIDO aplastado/fuera (altoVisible=" + altoVisibleCarrito
                    + ", vis=" + visRect + ", carrito=" + rectCarrito + ")");
        }
        if (rectCarrito.x + rectCarrito.width > visRect.x + visRect.width) {
            fallos.add("Split " + w + "x" + h + ": desborde horizontal (finCarrito="
                    + (rectCarrito.x + rectCarrito.width) + " > ancho=" + visRect.width + ")");
        }
        if (!visRect.contains(rectEnviar)) {
            fallos.add("Split " + w + "x" + h + ": btnEnviarCocina fuera de viewport (vis=" + visRect + ", btn=" + rectEnviar + ")");
        }
        if (exigirCobrarSinScroll && !visRect.contains(rectCobrar)) {
            fallos.add("Split " + w + "x" + h + ": btnCobrar fuera de viewport (vis=" + visRect + ", btn=" + rectCobrar + ")");
        }
    }

    private void auditarConScroll(Sistema sistema, Component raiz, String etiqueta, Set<String> fallos) throws Exception {
        if (!(raiz instanceof Container cont)) return;
        JScrollPane sp = buscarScrollDirecto(raiz);
        if (sp == null) {
            agregarHallazgos(cont, etiqueta, fallos);
            return;
        }
        int altoVp = enEdt(() -> sp.getViewport().getHeight());
        int altoTotal = enEdt(() -> sp.getViewport().getViewSize().height);
        if (altoVp <= 0 || altoTotal <= altoVp) {
            agregarHallazgos(cont, etiqueta, fallos);
            return;
        }
        int paso = Math.max(120, altoVp / 2);
        for (int y = 0; y <= altoTotal - altoVp; y += paso) {
            final int posY = Math.min(y, altoTotal - altoVp);
            enEdt(() -> {
                sp.getViewport().setViewPosition(new Point(0, posY));
                sistema.validate();
            });
            agregarHallazgos(cont, etiqueta + " y=" + posY, fallos);
        }
        enEdt(() -> sp.getViewport().setViewPosition(new Point(0, 0)));
    }

    private void agregarHallazgos(Container cont, String etiqueta, Set<String> fallos) throws Exception {
        List<DetectorSolapesUi.Hallazgo> hallazgos = enEdt(() -> DetectorSolapesUi.analizar(cont));
        for (DetectorSolapesUi.Hallazgo h : hallazgos) {
            if (h.tipo() == DetectorSolapesUi.Tipo.SOLAPE || h.tipo() == DetectorSolapesUi.Tipo.FUERA_DE_PADRE) {
                fallos.add(etiqueta + " -> " + DetectorSolapesUi.informe(List.of(h)));
            }
        }
    }

    private static void llenarTabla(JTable tabla, int filas, java.util.function.IntFunction<Object[]> filaFn) {
        if (tabla == null || !(tabla.getModel() instanceof DefaultTableModel dtm)) return;
        dtm.setRowCount(0);
        int cols = dtm.getColumnCount();
        for (int i = 1; i <= filas; i++) {
            Object[] raw = filaFn.apply(i);
            Object[] ajustada = new Object[cols];
            for (int c = 0; c < cols; c++) {
                ajustada[c] = c < raw.length ? raw[c] : "";
            }
            dtm.addRow(ajustada);
        }
    }

    private JScrollPane buscarScrollDirecto(Component c) throws Exception {
        return enEdt(() -> {
            if (c instanceof JScrollPane sp) return sp;
            if (c instanceof Container cont) {
                for (Component h : cont.getComponents()) {
                    if (h instanceof JScrollPane sp) return sp;
                }
            }
            return null;
        });
    }

    private JScrollPane buscarScrollAncestro(Component c) throws Exception {
        return enEdt(() -> {
            for (Container p = c.getParent(); p != null; p = p.getParent()) {
                if (p instanceof JScrollPane sp) return sp;
            }
            return null;
        });
    }

    private static <T> T campo(Object contenedor, String nombre, Class<T> tipo) {
        try {
            Field f = contenedor.getClass().getDeclaredField(nombre);
            f.setAccessible(true);
            return tipo.cast(f.get(contenedor));
        } catch (ReflectiveOperationException ex) {
            throw new AssertionError("Sin campo " + nombre, ex);
        }
    }

    private static void fijarCampo(Object contenedor, String nombre, Object valor) {
        try {
            Field f = contenedor.getClass().getDeclaredField(nombre);
            f.setAccessible(true);
            f.set(contenedor, valor);
        } catch (ReflectiveOperationException ex) {
            throw new AssertionError("Sin campo " + nombre, ex);
        }
    }
}
