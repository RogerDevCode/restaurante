package com.restaurante.backend.eventos;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Bus Observer en memoria: los servicios publican una invalidación tras confirmar
 * la escritura y los canales SSE la empujan a las vistas conectadas. Conserva un
 * anillo corto para repetir eventos a clientes que reconectan (Last-Event-ID).
 */
public final class BusEventos {

    private static final Logger LOGGER = Logger.getLogger(BusEventos.class.getName());
    private static final int MAX_HISTORIAL = 200;

    private final AtomicLong secuencia = new AtomicLong();
    private final CopyOnWriteArrayList<Consumer<EventoActualizacion>> observadores = new CopyOnWriteArrayList<>();
    private final ArrayList<EventoActualizacion> historial = new ArrayList<>();

    public EventoActualizacion publicar(String topico) {
        return publicar(topico, Map.of());
    }

    public EventoActualizacion publicar(String topico, Map<String, Object> cargaUtil) {
        EventoActualizacion evento = new EventoActualizacion(
                secuencia.incrementAndGet(), topico, cargaUtil, Instant.now());
        synchronized (historial) {
            historial.add(evento);
            while (historial.size() > MAX_HISTORIAL) {
                historial.remove(0);
            }
        }
        for (Consumer<EventoActualizacion> observador : observadores) {
            try {
                observador.accept(evento);
            } catch (RuntimeException ex) {
                LOGGER.log(Level.WARNING, "Un observador del bus de eventos falló para el tópico " + topico, ex);
            }
        }
        return evento;
    }

    /** Registra un observador; cerrar la suscripción lo retira del bus. */
    public AutoCloseable suscribir(Consumer<EventoActualizacion> observador) {
        observadores.add(observador);
        return () -> observadores.remove(observador);
    }

    /** Eventos posteriores a la secuencia dada (replay de reconexión); vacío si ya salieron del anillo. */
    public List<EventoActualizacion> eventosDesde(long desde) {
        synchronized (historial) {
            return historial.stream().filter(e -> e.secuencia() > desde).toList();
        }
    }

    public long ultimaSecuencia() {
        return secuencia.get();
    }
}
