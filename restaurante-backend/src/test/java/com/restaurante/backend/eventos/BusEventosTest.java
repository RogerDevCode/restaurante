package com.restaurante.backend.eventos;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class BusEventosTest {

    @Test
    void publicarIncrementaSecuenciaNotificaObservadoresYConservaCargaUtil() throws Exception {
        BusEventos bus = new BusEventos();
        List<EventoActualizacion> recibidos = new ArrayList<>();
        AutoCloseable suscripcion = bus.suscribir(recibidos::add);

        EventoActualizacion primero = bus.publicar(TopicosEventos.PEDIDOS, Map.of("idPedido", 7));
        EventoActualizacion segundo = bus.publicar(TopicosEventos.COMANDAS);

        assertThat(primero.secuencia()).isEqualTo(1);
        assertThat(segundo.secuencia()).isEqualTo(2);
        assertThat(recibidos).containsExactly(primero, segundo);
        assertThat(primero.topico()).isEqualTo("pedidos");
        assertThat(primero.cargaUtil()).containsEntry("idPedido", 7);
        assertThat(segundo.cargaUtil()).isEmpty();
        assertThat(bus.ultimaSecuencia()).isEqualTo(2);

        suscripcion.close();
        bus.publicar(TopicosEventos.MESAS);
        assertThat(recibidos).hasSize(2);
    }

    @Test
    void eventosDesdeDevuelveSoloPosterioresYElAnilloRecortaAMaximo200() {
        BusEventos bus = new BusEventos();
        for (int i = 0; i < 250; i++) {
            bus.publicar(TopicosEventos.PEDIDOS);
        }

        assertThat(bus.eventosDesde(0)).hasSize(200);
        assertThat(bus.eventosDesde(0).getFirst().secuencia()).isEqualTo(51);
        assertThat(bus.eventosDesde(248).stream().map(EventoActualizacion::secuencia).toList())
                .containsExactly(249L, 250L);
        assertThat(bus.eventosDesde(250)).isEmpty();
    }

    @Test
    void unObservadorQueFallaNoImpideNotificarALosDemasNiRomperPublicar() {
        BusEventos bus = new BusEventos();
        List<EventoActualizacion> recibidos = new ArrayList<>();
        bus.suscribir(evento -> { throw new IllegalStateException("observador roto"); });
        bus.suscribir(recibidos::add);

        EventoActualizacion evento = bus.publicar(TopicosEventos.STOCK);

        assertThat(recibidos).containsExactly(evento);
        assertThat(bus.eventosDesde(0)).containsExactly(evento);
    }
}
