package com.restaurante.backend.pedidos;

import com.restaurante.shared.dto.ItemComandaDto;
import com.restaurante.shared.dto.ResultadoComandaDto;
import com.restaurante.shared.dto.SolicitudComandaDto;
import com.restaurante.shared.dto.PedidoDto;
import com.restaurante.shared.dto.DetallePedidoDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.atomic.AtomicInteger;
import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ServicioPedidosBackendTest {
    private final SolicitudComandaDto solicitud = new SolicitudComandaDto(2, 4,
            List.of(new ItemComandaDto(9, 2, "sin cebolla")), 0);

    @Test
    void validaClaveUuidYActorAntesDeLlamarAlRepositorio() {
        ServicioPedidosBackend servicio = new ServicioPedidosBackend(repositorio((s, k, a) -> null));

        assertThatThrownBy(() -> servicio.registrarComanda(solicitud, "mala", "Ana"))
                .isInstanceOf(ExcepcionApi.class)
                .extracting(ex -> ((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.VALIDACION);
        assertThatThrownBy(() -> servicio.registrarComanda(solicitud, UUID.randomUUID().toString(), " "))
                .isInstanceOf(ExcepcionApi.class)
                .extracting(ex -> ((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.NO_AUTORIZADO);
        assertThatThrownBy(() -> servicio.registrarComanda(
                new SolicitudComandaDto(2, 4, solicitud.items()), UUID.randomUUID().toString(), "Ana"))
                .isInstanceOf(ExcepcionApi.class)
                .extracting(ex -> ((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.VALIDACION);
    }

    @Test
    void normalizaClaveYActorYDevuelveResultadoDelRepositorio() {
        AtomicReference<String> clave = new AtomicReference<>();
        AtomicReference<String> actor = new AtomicReference<>();
        ResultadoComandaDto esperado = new ResultadoComandaDto(3, 2, 4, 2, 7, 1, false);
        ServicioPedidosBackend servicio = new ServicioPedidosBackend(repositorio((s, k, a) -> {
            assertThat(s).isSameAs(solicitud);
            clave.set(k);
            actor.set(a);
            return esperado;
        }));
        UUID idempotencia = UUID.randomUUID();

        assertThat(servicio.registrarComanda(solicitud, " " + idempotencia + " ", " Ana ")).isSameAs(esperado);
        assertThat(clave.get()).isEqualTo(idempotencia.toString());
        assertThat(actor.get()).isEqualTo("Ana");
    }

    @Test
    void noReimprimeUnaComandaRepetidaPorLaClaveDeIdempotencia() {
        AtomicInteger impresiones = new AtomicInteger();
        ResultadoComandaDto repetida = new ResultadoComandaDto(3, 2, 4, 2, 7, 1, 1, true);
        ServicioPedidosBackend servicio = new ServicioPedidosBackend(repositorio((s, k, a) -> repetida),
                (s, r, a) -> impresiones.incrementAndGet());

        servicio.registrarComanda(solicitud, UUID.randomUUID().toString(), "Ana");

        assertThat(impresiones).hasValue(0);
    }

    @Test
    void consultaVersionDeMesaODevuelveCeroSiEstaLibre() {
        PedidoDto pendiente = new PedidoDto(41, 2, 4, "MESA", "PENDIENTE", 7,
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ONE,
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, "Ana", "2026-12-03", List.<DetallePedidoDto>of());
        RepositorioPedidosBackend repo = new RepositorioPedidosBackend() {
            @Override public List<PedidoDto> listarPendientes(Integer idSala) { return List.of(pendiente); }
            @Override public PedidoDto obtenerPendiente(int idPedido) { return pendiente; }
            @Override public ResultadoComandaDto registrarComanda(SolicitudComandaDto s, String k, String a, Integer m) { return null; }
        };

        ServicioPedidosBackend servicio = new ServicioPedidosBackend(repo);

        assertThat(servicio.versionMesa(2, 4)).isEqualTo(7);
        assertThat(servicio.versionMesa(2, 5)).isZero();
    }

    private static RepositorioPedidosBackend repositorio(RegistrarComanda registrar) {
        return new RepositorioPedidosBackend() {
            @Override public List<com.restaurante.shared.dto.PedidoDto> listarPendientes(Integer idSala) { return List.of(); }
            @Override public com.restaurante.shared.dto.PedidoDto obtenerPendiente(int idPedido) { return null; }
            @Override public ResultadoComandaDto registrarComanda(SolicitudComandaDto s, String k, String a, Integer idMesonero) {
                return registrar.registrar(s,k,a);
            }
        };
    }

    @FunctionalInterface
    private interface RegistrarComanda {
        ResultadoComandaDto registrar(SolicitudComandaDto solicitud, String key, String actor);
    }
}
