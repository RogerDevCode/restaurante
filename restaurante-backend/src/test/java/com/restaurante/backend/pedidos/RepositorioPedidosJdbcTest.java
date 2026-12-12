package com.restaurante.backend.pedidos;

import com.restaurante.shared.dto.GrupoVarianteDto;
import com.restaurante.shared.dto.ItemComandaDto;
import com.restaurante.shared.dto.OpcionVarianteDto;
import com.restaurante.shared.dto.SolicitudAjustarComandaDto;
import com.restaurante.shared.dto.SolicitudComandaDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RepositorioPedidosJdbcTest {
    @Test
    void consideraLaVersionComoPrecondicionYNoComoPayloadIdempotente() {
        var items = List.of(new ItemComandaDto(9, 2, "sin cebolla"));
        var primerEnvio = new SolicitudComandaDto(2, 4, items, 3);
        var reintentoTrasRespuestaPerdida = new SolicitudComandaDto(2, 4, items, 4);

        assertThat(RepositorioPedidosJdbc.hashSolicitud(primerEnvio))
                .isEqualTo(RepositorioPedidosJdbc.hashSolicitud(reintentoTrasRespuestaPerdida));
    }

    @Test
    void hashIncluyeOpcionesDeVariantesDelItem() {
        var sinVariantes = new SolicitudComandaDto(2, 4,
                List.of(new ItemComandaDto(9, 2, "sin cebolla")), 3);
        var conVariante = new SolicitudComandaDto(2, 4,
                List.of(new ItemComandaDto(9, 2, "sin cebolla", List.of(31))), 3);
        var conOtraVariante = new SolicitudComandaDto(2, 4,
                List.of(new ItemComandaDto(9, 2, "sin cebolla", List.of(32))), 3);
        var reintento = new SolicitudComandaDto(2, 4,
                List.of(new ItemComandaDto(9, 2, "sin cebolla", List.of(31))), 4);

        assertThat(RepositorioPedidosJdbc.hashSolicitud(conVariante))
                .isNotEqualTo(RepositorioPedidosJdbc.hashSolicitud(sinVariantes))
                .isNotEqualTo(RepositorioPedidosJdbc.hashSolicitud(conOtraVariante))
                .isEqualTo(RepositorioPedidosJdbc.hashSolicitud(reintento));
    }

    @Test
    void componeSnapshotDesdeOpcionesValidas() {
        assertThat(RepositorioPedidosJdbc.componerVariantes(gruposVariantes(), List.of(21, 10, 20)))
                .isEqualTo("Término: Medio | Extras: Sin cebolla, Salsa aparte");
        assertThat(RepositorioPedidosJdbc.componerVariantes(gruposVariantes(), List.of())).isEqualTo("");
    }

    @Test
    void rechazaOpcionInexistenteInactivaODeOtroGrupo() {
        assertThatThrownBy(() -> RepositorioPedidosJdbc.componerVariantes(gruposVariantes(), List.of(999)))
                .isInstanceOf(ExcepcionApi.class)
                .extracting(ex -> ((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.VALIDACION);

        var gruposConInactiva = List.of(new GrupoVarianteDto(1, 9, "Término",
                GrupoVarianteDto.Seleccion.UNICA, 1, true,
                List.of(new OpcionVarianteDto(10, 1, "Medio", 1, false))));
        assertThatThrownBy(() -> RepositorioPedidosJdbc.componerVariantes(gruposConInactiva, List.of(10)))
                .isInstanceOf(ExcepcionApi.class)
                .extracting(ex -> ((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.VALIDACION);

        assertThatThrownBy(() -> RepositorioPedidosJdbc.componerVariantes(
                List.of(), List.of(10)))
                .isInstanceOf(ExcepcionApi.class)
                .extracting(ex -> ((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.VALIDACION);
    }

    @Test
    void claveLineaIncluyeSnapshotDeVariantesNormalizado() {
        String conMedio = RepositorioPedidosJdbc.claveLinea(9, "Arepa", "Término: Medio", "sin cebolla");
        String conBienCocido = RepositorioPedidosJdbc.claveLinea(9, "Arepa", "Término: Bien cocido", "sin cebolla");
        String sinVariantes = RepositorioPedidosJdbc.claveLinea(9, "Arepa", "", "sin cebolla");

        assertThat(conMedio).isNotEqualTo(conBienCocido).isNotEqualTo(sinVariantes);
        assertThat(conMedio).isEqualTo(
                RepositorioPedidosJdbc.claveLinea(9, "Arepa", "término: medio", "Sin Cebolla"));
        assertThat(sinVariantes).contains("|var:|nota:sin cebolla");
    }

    @Test
    void hashRegistroDifiereSoloPorEnviarACocina() {
        var conCocina = new SolicitudComandaDto(2, 4,
                List.of(new ItemComandaDto(9, 2, "sin cebolla", List.of(), true)), 3);
        var sinCocina = new SolicitudComandaDto(2, 4,
                List.of(new ItemComandaDto(9, 2, "sin cebolla", List.of(), false)), 3);
        var reintento = new SolicitudComandaDto(2, 4,
                List.of(new ItemComandaDto(9, 2, "sin cebolla", List.of(), true)), 4);

        assertThat(RepositorioPedidosJdbc.hashSolicitud(conCocina))
                .isNotEqualTo(RepositorioPedidosJdbc.hashSolicitud(sinCocina))
                .isEqualTo(RepositorioPedidosJdbc.hashSolicitud(reintento));
    }

    @Test
    void hashAjusteDifiereSoloPorEnviarACocina() {
        var conCocina = new SolicitudAjustarComandaDto(3, "correccion",
                List.of(new ItemComandaDto(9, 2, "sin cebolla", List.of(), true)), true);
        var sinCocina = new SolicitudAjustarComandaDto(3, "correccion",
                List.of(new ItemComandaDto(9, 2, "sin cebolla", List.of(), false)), true);

        assertThat(RepositorioPedidosJdbc.hashSolicitud(7, conCocina))
                .isNotEqualTo(RepositorioPedidosJdbc.hashSolicitud(7, sinCocina));
    }

    @Test
    void ajusteSinCocinaNoGeneraPrepararYVoltearFlagGeneraRetirar() {
        assertThat(RepositorioPedidosJdbc.calcularAjuste(List.of(), List.of(linea(2, false)))).isEmpty();
        assertThat(RepositorioPedidosJdbc.calcularAjuste(List.of(linea(2, true)), List.of(linea(2, true)))).isEmpty();

        var retirar = RepositorioPedidosJdbc.calcularAjuste(List.of(linea(2, true)), List.of(linea(2, false)));
        assertThat(retirar).hasSize(1);
        assertThat(retirar.get(0).accion()).isEqualTo("RETIRAR");
        assertThat(retirar.get(0).cantidad()).isEqualTo(2);

        var mixto = RepositorioPedidosJdbc.calcularAjuste(List.of(), List.of(linea(2, false), linea(1, true)));
        assertThat(mixto).hasSize(1);
        assertThat(mixto.get(0).accion()).isEqualTo("PREPARAR");
        assertThat(mixto.get(0).cantidad()).isEqualTo(1);
    }

    private static RepositorioPedidosJdbc.Linea linea(int cantidad, boolean enviarCocina) {
        return new RepositorioPedidosJdbc.Linea(9, "Arepa", new BigDecimal("5.00"), cantidad, "",
                "USD", true, false, new BigDecimal("16"), "", enviarCocina);
    }

    private static List<GrupoVarianteDto> gruposVariantes() {
        return List.of(
                new GrupoVarianteDto(1, 9, "Término", GrupoVarianteDto.Seleccion.UNICA, 1, true,
                        List.of(new OpcionVarianteDto(10, 1, "Medio", 1, true),
                                new OpcionVarianteDto(11, 1, "Bien cocido", 2, true))),
                new GrupoVarianteDto(2, 9, "Extras", GrupoVarianteDto.Seleccion.MULTIPLE, 2, true,
                        List.of(new OpcionVarianteDto(20, 2, "Sin cebolla", 1, true),
                                new OpcionVarianteDto(21, 2, "Salsa aparte", 2, true))));
    }
}
