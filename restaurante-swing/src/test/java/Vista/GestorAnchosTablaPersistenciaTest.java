package Vista;

import Modelo.PreferenciasTablaDao;
import org.junit.jupiter.api.Test;

import javax.swing.JTable;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableColumn;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Persistencia de anchos con columnas ocultas (ancho 0): solo deben guardarse
 * y restaurarse las visibles, sin romper el formato legacy (todas visibles).
 */
class GestorAnchosTablaPersistenciaTest extends UiTestBase {

    private static PreferenciasTablaDao daoMemoria(ConcurrentMap<String, String> store) {
        return new PreferenciasTablaDao(
                clave -> Optional.ofNullable(store.get(clave)),
                store::put);
    }

    private static JTable tablaConOculta() {
        DefaultTableModel modelo = new DefaultTableModel(
                new Object[][]{{"a1", "b1", "c1", "d1"}}, new String[]{"A", "B", "C", "D"});
        JTable tabla = new JTable(modelo);
        tabla.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        tabla.setSize(400, 80);
        TableColumn oculta = tabla.getColumnModel().getColumn(1);
        oculta.setMinWidth(0);
        oculta.setMaxWidth(0);
        oculta.setPreferredWidth(0);
        oculta.setWidth(0);
        return tabla;
    }

    @Test
    void guardaYRestauraAnchosVisiblesConColumnaOculta() throws Exception {
        ConcurrentMap<String, String> store = new ConcurrentHashMap<>();
        PreferenciasTablaDao dao = daoMemoria(store);

        JTable origen = enEdt(() -> {
            JTable t = tablaConOculta();
            t.getColumnModel().getColumn(0).setWidth(75);
            t.getColumnModel().getColumn(2).setWidth(75);
            t.getColumnModel().getColumn(3).setWidth(75);
            return t;
        });
        GestorAnchosTabla gestor = enEdt(() -> new GestorAnchosTabla(origen, "prueba_oculta", 7, dao));
        // Arrastrar un borde: nuevos anchos y aviso al modelo (lo que hace la UI).
        enEdt(() -> {
            origen.getColumnModel().getColumn(0).setWidth(100);
            origen.getColumnModel().getColumn(2).setWidth(200);
            origen.getColumnModel().getColumn(3).setWidth(100);
            gestor.guardar();
            return null;
        });

        esperarCondicionOfallar(() -> store.containsKey("prueba_oculta"),
                Duration.ofSeconds(5), "se guardo el layout tras el cambio de ancho");
        assertThat(store.get("prueba_oculta")).contains("\"w\":[");
        // Solo columnas visibles: el JSON no debe traer peso 0 para la oculta.
        assertThat(store.get("prueba_oculta")).doesNotContain("0.0");

        JTable destino = enEdt(() -> {
            JTable t = tablaConOculta();
            t.getColumnModel().getColumn(0).setWidth(75);
            t.getColumnModel().getColumn(2).setWidth(75);
            t.getColumnModel().getColumn(3).setWidth(75);
            return t;
        });
        enEdt(() -> new GestorAnchosTabla(destino, "prueba_oculta", 7, dao));

        esperarCondicionOfallar(() -> {
            try {
                return enEdt(() -> destino.getColumnModel().getColumn(2).getPreferredWidth()) > 150;
            } catch (Exception ex) {
                return false;
            }
        }, Duration.ofSeconds(5), "restaura el ancho proporcional de la columna visible C");
        int prefOculta = enEdt(() -> destino.getColumnModel().getColumn(1).getPreferredWidth());
        assertThat(prefOculta).isZero();
    }

    @Test
    void formatoLegacySinOcultasSigueRestaurando() throws Exception {
        ConcurrentMap<String, String> store = new ConcurrentHashMap<>();
        store.put("prueba_legacy", "{\"v\":1,\"w\":[0.5,0.5]}");
        PreferenciasTablaDao dao = daoMemoria(store);

        JTable tabla = enEdt(() -> {
            DefaultTableModel modelo = new DefaultTableModel(
                    new Object[][]{{"a1", "b1"}}, new String[]{"A", "B"});
            JTable t = new JTable(modelo);
            t.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
            t.setSize(400, 80);
            t.getColumnModel().getColumn(0).setWidth(75);
            t.getColumnModel().getColumn(1).setWidth(75);
            return t;
        });
        enEdt(() -> new GestorAnchosTabla(tabla, "prueba_legacy", 7, dao));

        esperarCondicionOfallar(() -> {
            try {
                int p0 = enEdt(() -> tabla.getColumnModel().getColumn(0).getPreferredWidth());
                int p1 = enEdt(() -> tabla.getColumnModel().getColumn(1).getPreferredWidth());
                return p0 > 150 && p1 > 150;
            } catch (Exception ex) {
                return false;
            }
        }, Duration.ofSeconds(5), "restaura pesos legacy 50/50 sobre 400px");
    }
}
