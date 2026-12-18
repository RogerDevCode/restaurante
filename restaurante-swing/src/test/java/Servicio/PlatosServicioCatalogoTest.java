package Servicio;

import Modelo.Categoria;
import Modelo.CategoriaRepositorioMemoria;
import Modelo.ErrorAplicacionException;
import Modelo.Platos;
import Modelo.PlatosRepositorioMemoria;
import Modelo.Usuario;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Paso 3.2 (Fase 3 · P1): reglas de negocio del catálogo de platos y categorías.
 * Verifica la preservación de campos V23 (controlaStock, stockActual, stockMinimo) en
 * {@link PlatosServicio#normalizar}, herencia/override V26 ({@link Platos#enviarCocinaEfectivo()}),
 * validaciones de IVA incluido/exento, duplicados y control de acceso por rol.
 */
class PlatosServicioCatalogoTest {

    private static final BigDecimal TASA = new BigDecimal("36.5000");

    @Test
    void registrarPreservaCamposInventarioV23YDestinoCocinaV26() {
        PlatosRepositorioMemoria repo = new PlatosRepositorioMemoria();
        PlatosServicio servicio = new PlatosServicio(repo, admin());

        Platos bebida = platoBase("Malta Polar", "2.50", true, true);
        bebida.setControlaStock(true);
        bebida.setStockActual(24);
        bebida.setStockMinimo(6);
        bebida.setCategoriaVaACocina(true);
        bebida.setEnviarCocina(Boolean.FALSE); // override V26: no enviar a cocina aunque categoría sí

        assertThat(servicio.registrar(bebida, TASA)).isTrue();
        Platos guardado = repo.listarPorFecha("Malta", "").get(0);
        assertThat(guardado.isControlaStock()).isTrue();
        assertThat(guardado.getStockActual()).isEqualTo(24);
        assertThat(guardado.getStockMinimo()).isEqualTo(6);
        assertThat(guardado.getEnviarCocina()).isEqualTo(Boolean.FALSE);
        assertThat(guardado.enviarCocinaEfectivo()).isFalse();
    }

    @Test
    void normalizarLimpiaStockCuandoNoControlaStockYNormalizaMinimoNegativo() {
        PlatosRepositorioMemoria repo = new PlatosRepositorioMemoria();
        PlatosServicio servicio = new PlatosServicio(repo, admin());

        Platos plato = platoBase("Pabellón", "12.00", true, false);
        plato.setControlaStock(false);
        plato.setStockActual(50);
        plato.setStockMinimo(10);
        assertThat(servicio.registrar(plato, TASA)).isTrue();
        Platos guardado = repo.listarPorFecha("Pabellón", "").get(0);
        assertThat(guardado.isControlaStock()).isFalse();
        assertThat(guardado.getStockActual()).isZero();
        assertThat(guardado.getStockMinimo()).isZero();

        Platos conMinNeg = platoBase("Jugo Parchita", "3.00", false, true);
        conMinNeg.setControlaStock(true);
        conMinNeg.setStockActual(5);
        conMinNeg.setStockMinimo(-3);
        assertThat(servicio.registrar(conMinNeg, TASA)).isTrue();
        Platos guardado2 = repo.listarPorFecha("Jugo", "").get(0);
        assertThat(guardado2.getStockMinimo()).isZero();
        assertThat(guardado2.getPrecioIncluyeIva()).isEqualTo(Boolean.FALSE);
    }

    @Test
    void herenciaDestinoCocinaV26SegunValorNullTrueFalse() {
        Platos p = platoBase("Tequeños", "6.00", true, true);
        p.setCategoriaVaACocina(false);
        p.setEnviarCocina(null);
        assertThat(p.enviarCocinaEfectivo()).isFalse();

        p.setCategoriaVaACocina(true);
        assertThat(p.enviarCocinaEfectivo()).isTrue();

        p.setCategoriaVaACocina(false);
        p.setEnviarCocina(Boolean.TRUE);
        assertThat(p.enviarCocinaEfectivo()).isTrue();

        p.setCategoriaVaACocina(true);
        p.setEnviarCocina(Boolean.FALSE);
        assertThat(p.enviarCocinaEfectivo()).isFalse();
    }

    @Test
    void rechazaIvaIndeterminadoODuplicadoOAccesoNoAutorizado() {
        PlatosRepositorioMemoria repo = new PlatosRepositorioMemoria();
        PlatosServicio servicioAdmin = new PlatosServicio(repo, admin());

        Platos sinFlagIva = platoBase("Arepa", "4.00", true, null);
        assertThatThrownBy(() -> servicioAdmin.registrar(sinFlagIva, TASA))
                .isInstanceOf(ErrorAplicacionException.class)
                .hasMessageContaining("incluye IVA");

        assertThat(servicioAdmin.registrar(platoBase("Arepa Reina", "5.00", true, true), TASA)).isTrue();
        assertThatThrownBy(() -> servicioAdmin.registrar(platoBase("Arepa Reina", "5.00", true, true), TASA))
                .isInstanceOf(ErrorAplicacionException.class)
                .hasMessageContaining("Ya existe el plato");

        PlatosServicio servicioMesonero = new PlatosServicio(repo, mesonero());
        assertThatThrownBy(() -> servicioMesonero.registrar(platoBase("Empanada", "2.00", true, true), TASA))
                .isInstanceOf(ErrorAplicacionException.class);
    }

    @Test
    void categoriaRepositorioMemoriaConservaEstadoYVaACocina() {
        CategoriaRepositorioMemoria cats = new CategoriaRepositorioMemoria();
        Categoria bebidas = new Categoria(0, "Bebidas", "#0EA5E9", 1, true);
        bebidas.setVaACocina(false);
        assertThat(cats.registrar(bebidas)).isPositive();
        assertThat(cats.listar()).hasSize(1);
        assertThat(cats.listar().get(0).isVaACocina()).isFalse();
    }

    private static Platos platoBase(String nombre, String precio, boolean aplicaIva, Boolean precioIncluyeIva) {
        Platos p = new Platos(0, nombre, new BigDecimal(precio), LocalDate.now().toString());
        p.setMonedaBase("USD");
        p.setAplicaIva(aplicaIva);
        p.setPrecioIncluyeIva(precioIncluyeIva);
        return p;
    }

    private static PoliticaAcceso admin() {
        return new PoliticaAcceso(new Usuario(1, "Admin", "admin", "x", "Administrador"));
    }

    private static PoliticaAcceso mesonero() {
        return new PoliticaAcceso(new Usuario(2, "Juan", "juan", "x", "Mesonero"));
    }
}
