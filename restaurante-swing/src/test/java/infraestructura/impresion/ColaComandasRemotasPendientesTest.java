package infraestructura.impresion;

import Modelo.ComandaMarcha;
import Modelo.MovimientoComanda;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ColaComandasRemotasPendientesTest {

    private Path directorio;

    @AfterEach
    void limpiar() throws Exception {
        System.clearProperty("restaurante.cola.comandas.dir");
        if (directorio != null && Files.isDirectory(directorio)) {
            try (var s = Files.list(directorio)) {
                for (Path p : s.toList()) Files.deleteIfExists(p);
            }
            Files.deleteIfExists(directorio);
        }
    }

    private void usarDirectorioTemporal() throws Exception {
        directorio = Files.createTempDirectory("cola-comandas-test-");
        System.setProperty("restaurante.cola.comandas.dir", directorio.toString());
    }

    @Test
    void persisteYRecuperaMarchaConMetadatosParaReintento() throws Exception {
        usarDirectorioTemporal();
        var mov = new MovimientoComanda(MovimientoComanda.Accion.PREPARAR, "Pollo «asado»", 2,
                "sin cebolla\tlinea", 9, "USD", new BigDecimal("10.00"), true, false,
                new BigDecimal("16.00"), "Término medio; Salsa aparte");
        var marcha = new ComandaMarcha(77, 41, 3, ComandaMarcha.Tipo.AJUSTE, List.of(mov));

        Path archivo = ColaComandasRemotasPendientes.registrar(marcha, "Terraza", 4, "Ana");

        assertThat(Files.exists(archivo)).isTrue();
        List<ColaComandasRemotasPendientes.Pendiente> pendientes =
                ColaComandasRemotasPendientes.listarPendientes();
        assertThat(pendientes).hasSize(1);
        var p = pendientes.get(0);
        assertThat(p.nombreSala()).isEqualTo("Terraza");
        assertThat(p.numMesa()).isEqualTo(4);
        assertThat(p.nombreMesonero()).isEqualTo("Ana");
        assertThat(p.marcha().idPedido()).isEqualTo(41);
        assertThat(p.marcha().secuencia()).isEqualTo(3);
        assertThat(p.marcha().tipo()).isEqualTo(ComandaMarcha.Tipo.AJUSTE);
        assertThat(p.marcha().movimientos()).singleElement().satisfies(m -> {
            assertThat(m.accion()).isEqualTo(MovimientoComanda.Accion.PREPARAR);
            assertThat(m.nombre()).isEqualTo("Pollo «asado»");
            assertThat(m.comentario()).isEqualTo("sin cebolla\tlinea");
            assertThat(m.cantidad()).isEqualTo(2);
            assertThat(m.variantes()).isEqualTo("Término medio; Salsa aparte");
        });
    }

    @Test
    void marcarImpresaEliminaSoloLaMarchaIndicadaYReemplazaDuplicados() throws Exception {
        usarDirectorioTemporal();
        var mov = new MovimientoComanda(MovimientoComanda.Accion.PREPARAR, "Arepa", 1, "", 9,
                "USD", new BigDecimal("3.00"), false, false, BigDecimal.ZERO);
        var m1 = new ComandaMarcha(1, 10, 1, ComandaMarcha.Tipo.INICIAL, List.of(mov));
        var m2 = new ComandaMarcha(2, 11, 1, ComandaMarcha.Tipo.INICIAL, List.of(mov));

        ColaComandasRemotasPendientes.registrar(m1, "Sala", 2, "Ana");
        ColaComandasRemotasPendientes.registrar(m1, "Sala", 2, "Ana");
        ColaComandasRemotasPendientes.registrar(m2, "Sala", 3, "Luis");
        assertThat(ColaComandasRemotasPendientes.listarPendientes()).hasSize(2);

        ColaComandasRemotasPendientes.marcarImpresa(m1);

        assertThat(ColaComandasRemotasPendientes.listarPendientes())
                .singleElement().satisfies(p -> assertThat(p.marcha().idPedido()).isEqualTo(11));
    }
}
