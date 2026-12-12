package com.restaurante.backend.pedidos;

import com.restaurante.shared.dto.GrupoVarianteDto;
import com.restaurante.shared.dto.ItemComandaDto;
import com.restaurante.shared.dto.OpcionVarianteDto;
import com.restaurante.shared.dto.SolicitudComandaDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import org.junit.jupiter.api.Test;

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
