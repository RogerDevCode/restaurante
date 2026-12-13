package com.restaurante.backend.http;

import com.restaurante.backend.eventos.BusEventos;
import com.restaurante.backend.eventos.EventoActualizacion;
import io.javalin.config.RoutesConfig;
import io.javalin.http.sse.SseClient;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Canal SSE de invalidaciones: empuja {@code actualizacion} a las vistas suscritas al bus. */
public final class ControladorEventosHttp {

    private static final Logger LOGGER = Logger.getLogger(ControladorEventosHttp.class.getName());
    private static final long KEEP_ALIVE_MS = 25_000;

    private final BusEventos busEventos;

    public ControladorEventosHttp(BusEventos busEventos) {
        this.busEventos = Objects.requireNonNull(busEventos, "busEventos es obligatorio");
    }

    public void registrar(RoutesConfig routes) {
        routes.sse("/api/v1/eventos", this::conectar, RolRuta.PEDIDOS_HIBRIDO);
    }

    private void conectar(SseClient cliente) {
        long desde = parsearUltimoEvento(cliente.ctx().header("Last-Event-Id"));
        if (desde >= 0) {
            for (EventoActualizacion evento : busEventos.eventosDesde(desde)) {
                enviar(cliente, evento);
            }
        }
        AtomicBoolean abierto = new AtomicBoolean(true);
        AutoCloseable suscripcion = busEventos.suscribir(evento -> enviar(cliente, evento));
        cliente.onClose(() -> {
            abierto.set(false);
            try {
                suscripcion.close();
            } catch (Exception ignorada) {
                // La suscripción ya pudo retirarse; cerrar el canal no depende de esto.
            }
        });
        // El handler de Javalin corre en un hilo virtual y debe permanecer abierto:
        // si retorna, el contexto async se completa y el canal se cierra tras el primer envío.
        mantenerVivo(cliente, abierto);
    }

    private void mantenerVivo(SseClient cliente, AtomicBoolean abierto) {
        long ultimoKeepAlive = System.currentTimeMillis();
        while (abierto.get() && !cliente.terminated()) {
            try {
                Thread.sleep(500);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                return;
            }
            long ahora = System.currentTimeMillis();
            if (ahora - ultimoKeepAlive >= KEEP_ALIVE_MS) {
                ultimoKeepAlive = ahora;
                try {
                    cliente.keepAlive();
                } catch (RuntimeException ex) {
                    LOGGER.log(Level.FINE, "Keep-alive SSE interrumpido", ex);
                    return;
                }
            }
        }
    }

    private void enviar(SseClient cliente, EventoActualizacion evento) {
        if (cliente.terminated()) {
            return;
        }
        try {
            cliente.sendEvent("actualizacion", evento, String.valueOf(evento.secuencia()));
        } catch (RuntimeException ex) {
            LOGGER.log(Level.FINE, "No se pudo empujar el evento " + evento.secuencia() + " al cliente SSE", ex);
        }
    }

    /** -1 si el cliente no envió Last-Event-ID (primera conexión); 0 = repetir todo el anillo. */
    private static long parsearUltimoEvento(String valor) {
        if (valor == null || valor.isBlank()) {
            return -1;
        }
        try {
            return Math.max(0, Long.parseLong(valor.trim()));
        } catch (NumberFormatException ex) {
            return -1;
        }
    }
}
