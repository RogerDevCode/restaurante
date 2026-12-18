package Modelo;

import java.math.BigDecimal;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Demuestra los fakes en memoria de la Fase 1 contra sus contratos reales, sin BD ni JDBC. */
class FakesMemoriaTest {

    @Test
    void platosCRUDyBajaLogica() {
        PlatosRepositorioMemoria repo = new PlatosRepositorioMemoria()
                .sembrar(new Platos(0, "Sopa Criolla", new BigDecimal("500.00"), "2026-12-18"),
                        new Platos(0, "Pabellón", new BigDecimal("12.00"), "2026-12-18"),
                        new Platos(0, "Flan", new BigDecimal("3.50"), "2026-12-17"));

        assertThat(repo.listarPorFecha("", "")).hasSize(3);
        assertThat(repo.listarPorFecha("sopa", "")).extracting(Platos::getNombre).containsExactly("Sopa Criolla");
        assertThat(repo.registrar(new Platos(0, " sopa criolla ", BigDecimal.ONE, "2026-12-18"))).isFalse();
        assertThat(repo.buscarActivoPorNombre("PABELLÓN")).isPresent();

        Platos flan = repo.buscarActivoPorNombre("Flan").orElseThrow();
        assertThat(repo.desactivar(flan.getId())).isTrue();
        assertThat(repo.listarPorFecha("", "")).hasSize(2);
        assertThat(repo.listarInactivos()).extracting(Platos::getNombre).containsExactly("Flan");
        assertThat(repo.reactivar(flan.getId())).isTrue();
        assertThat(repo.listarPlatosParaVenta("", "2026-12-17")).extracting(Platos::getNombre).containsExactly("Flan");
    }

    @Test
    void salasCRUD() {
        SalasRepositorioMemoria repo = new SalasRepositorioMemoria()
                .sembrar(new Salas(0, "Salón Principal", 4), new Salas(0, "Terraza", 2));

        assertThat(repo.listar()).hasSize(2);
        Salas terraza = repo.listar().get(1);
        terraza.setMesas(6);
        assertThat(repo.modificar(terraza)).isTrue();
        assertThat(repo.listar()).extracting(Salas::getMesas).containsExactly(4, 6);
        assertThat(repo.eliminar(terraza.getId())).isTrue();
        assertThat(repo.listar()).hasSize(1);
        assertThat(repo.modificar(new Salas(999, "Inexistente", 1))).isFalse();
    }

    @Test
    void categoriasPuntoGeneralYAsignaciones() {
        CategoriaRepositorioMemoria repo = new CategoriaRepositorioMemoria()
                .sembrar(new Categoria(0, "Bebidas", "#00AA00", 2));

        Categoria general = repo.obtenerGeneral();
        assertThat(general.getNombre()).isEqualTo("General");
        assertThat(repo.obtenerGeneral().getId()).isEqualTo(general.getId());

        int bebidasId = repo.buscarPorNombre("bebidas").getId();
        assertThat(repo.asignarPlato("Jugo Natural", bebidasId)).isTrue();
        assertThat(repo.categoriaEnUso(bebidasId)).isTrue();
        assertThat(repo.contarPlatosEnCategoria(bebidasId)).isEqualTo(1);

        assertThat(repo.desactivarConReasignacion(bebidasId, general.getId())).isTrue();
        assertThat(repo.listar()).extracting(Categoria::getNombre).containsExactly("General");
        assertThat(repo.contarPlatosEnCategoria(general.getId())).isEqualTo(1);
        assertThat(repo.quitarAsignacionPlato("Jugo Natural")).isTrue();
        assertThat(repo.categoriaEnUso(general.getId())).isFalse();
    }

    @Test
    void clientesBusquedaPorDocumentoYCriterio() {
        ClienteRepositorioMemoria repo = new ClienteRepositorioMemoria()
                .sembrar(new Cliente(0, "V-123", "Ana Pérez", "0414-111", "Caracas"),
                        new Cliente(0, "J-456", "Café Centro", "0212-222", "Caracas"));

        assertThat(repo.buscarPorDocumento("v-123").getNombre()).isEqualTo("Ana Pérez");
        assertThat(repo.buscarClientes("ana")).extracting(Cliente::getDocumento).containsExactly("V-123");
        assertThat(repo.buscarClientes("")).hasSize(2);
        assertThat(repo.obtenerEstadisticasDashboard().getTotalClientes()).isEqualTo(2);
        assertThat(repo.guardarOActualizar(new Cliente(0, " ", "Sin documento", "", ""))).isFalse();
    }

    @Test
    void configuracionClaveValorConDefectoYCopiaAislada() {
        ConfiguracionRepositorioMemoria repo = new ConfiguracionRepositorioMemoria();
        assertThat(repo.obtener("tasa", "1")).isEqualTo("1");

        repo.guardarVarios(Map.of("tasa", "36.50", "iva", "16"));
        assertThat(repo.obtener("tasa", "1")).isEqualTo("36.50");
        assertThat(repo.existe("iva")).isTrue();
        assertThat(repo.obtenerFechaActualizacion("iva")).isNotNull();

        Map<String, String> copia = repo.obtenerTodos();
        copia.put("tasa", "0");
        assertThat(repo.obtener("tasa", "1")).isEqualTo("36.50");

        repo.eliminar("tasa");
        assertThat(repo.existe("tasa")).isFalse();
        assertThat(repo.obtenerFechaActualizacion("tasa")).isNull();
    }
}
