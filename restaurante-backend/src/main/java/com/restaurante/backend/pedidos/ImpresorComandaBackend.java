package com.restaurante.backend.pedidos;

import com.restaurante.shared.config.LectorArchivoEnv;
import com.restaurante.shared.dto.ItemComandaDto;
import com.restaurante.shared.dto.MovimientoComandaDto;
import com.restaurante.shared.dto.ResultadoComandaDto;
import com.restaurante.shared.dto.SolicitudComandaDto;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Impresión de cocina configurable por TCP o por la cola local de CUPS. */
public final class ImpresorComandaBackend implements DespachadorImpresionComanda {
    private static final Logger LOGGER = Logger.getLogger(ImpresorComandaBackend.class.getName());
    private static final int UMBRAL_FALLOS = 3;
    private static final long ENFRIAMIENTO_MS = Duration.ofSeconds(30).toMillis();
    private final boolean tcp;
    private final String host;
    private final int port;
    private final String impresoraLocal;
    private final Path directorioCola;
    private final AtomicInteger fallos = new AtomicInteger();
    private final AtomicLong ultimoFalloMs = new AtomicLong();
    private final AtomicBoolean sondeoEnCurso = new AtomicBoolean();

    public ImpresorComandaBackend(boolean tcp, String host, int port, String impresoraLocal, Path directorioCola) {
        this.tcp = tcp;
        this.host = host == null ? "" : host.trim();
        this.port = port;
        this.impresoraLocal = impresoraLocal == null ? "" : impresoraLocal.trim();
        this.directorioCola = directorioCola == null ? Paths.get("tickets", "cola_cocina_backend") : directorioCola;
        if (port < 1 || port > 65535) throw new IllegalArgumentException("El puerto de impresora debe estar entre 1 y 65535.");
    }

    public static ImpresorComandaBackend desdeEntorno() {
        String modo = valor("IMPRESION_COMANDA_MODO", "TCP");
        String host = valor("IMPRESORA_COCINA_IP", "");
        int port;
        try { port = Integer.parseInt(valor("IMPRESORA_COCINA_PUERTO", "9100")); }
        catch (NumberFormatException ex) { port = 9100; }
        return new ImpresorComandaBackend(!"LOCAL".equalsIgnoreCase(modo), host, port,
                valor("IMPRESORA_COCINA_LOCAL", ""), Paths.get(valor("IMPRESION_COMANDA_COLA", "tickets/cola_cocina_backend")));
    }

    @Override
    public void despachar(SolicitudComandaDto solicitud, ResultadoComandaDto resultado, String actor) {
        byte[] contenido = formato(solicitud, resultado, actor);
        try {
            if (!permiteIntento()) throw new IOException("circuit breaker de cocina abierto");
            if (tcp) enviarTcp(contenido); else enviarLocal(contenido);
            fallos.set(0);
            sondeoEnCurso.set(false);
        } catch (IOException ex) {
            ultimoFalloMs.set(System.currentTimeMillis());
            int fallosActuales = fallos.incrementAndGet();
            sondeoEnCurso.set(false);
            encolar(contenido, resultado);
            LOGGER.log(Level.WARNING, "Comanda #{0}, marcha {1} encolada tras fallo de impresión ({2}/{3}): {4}",
                    new Object[]{resultado.idPedido(), resultado.secuenciaMarcha(), fallosActuales, UMBRAL_FALLOS, ex.getMessage()});
        }
    }

    private void enviarTcp(byte[] contenido) throws IOException {
        if (host.isBlank()) throw new IOException("IMPRESORA_COCINA_IP no configurada");
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, port), 2500);
            socket.setSoTimeout(2500);
            try (OutputStream salida = socket.getOutputStream()) {
                salida.write(new byte[]{0x1B, 0x40});
                salida.write(contenido);
                salida.write(new byte[]{0x0A, 0x0A, 0x0A, 0x1D, 0x56, 0x00});
                salida.flush();
            }
        }
    }

    private void enviarLocal(byte[] contenido) throws IOException {
        ProcessBuilder builder = impresoraLocal.isBlank()
                ? new ProcessBuilder("lp")
                : new ProcessBuilder("lp", "-d", impresoraLocal);
        Process proceso = builder.redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.DISCARD).start();
        try (OutputStream salida = proceso.getOutputStream()) {
            salida.write(contenido);
        }
        try {
            if (!proceso.waitFor(4, TimeUnit.SECONDS)) {
                proceso.destroyForcibly();
                throw new IOException("timeout esperando lp");
            }
            if (proceso.exitValue() != 0) throw new IOException("lp terminó con código " + proceso.exitValue());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IOException("impresión local interrumpida", ex);
        }
    }

    private void encolar(byte[] contenido, ResultadoComandaDto resultado) {
        try {
            Files.createDirectories(directorioCola);
            Path archivo = directorioCola.resolve("comanda-" + resultado.idPedido() + "-m"
                    + resultado.secuenciaMarcha() + "-" + UUID.randomUUID() + ".txt");
            Files.write(archivo, contenido);
        } catch (IOException ex) {
            LOGGER.log(Level.SEVERE, "No se pudo persistir la marcha fallida en la cola local de impresión", ex);
        }
    }

    static byte[] formato(SolicitudComandaDto solicitud, ResultadoComandaDto resultado, String actor) {
        return formato(solicitud, resultado, actor, java.util.List.of(), null);
    }

    static byte[] formato(SolicitudComandaDto solicitud, ResultadoComandaDto resultado, String actor,
            java.util.List<String> codigosAnexas, String aliasGrupo) {
        boolean esAjuste = resultado.comanda() != null && "AJUSTE".equals(resultado.comanda().tipo());
        String lineaMesa;
        if (resultado.idSala() == 0 && resultado.numeroMesa() == 0) {
            lineaMesa = "Pedido rápido";
        } else {
            String anexas = (codigosAnexas != null && !codigosAnexas.isEmpty())
                    ? " (+ " + String.join(", ", codigosAnexas.stream().map(ImpresorComandaBackend::textoImprimible).toList()) + ")"
                    : "";
            lineaMesa = "Sala: " + resultado.idSala() + "  Mesa: " + resultado.numeroMesa() + anexas;
        }
        StringBuilder ticket = new StringBuilder(esAjuste ? "*** AJUSTE DE COMANDA ***\n" : "*** COMANDA ***\n")
                .append("Pedido: #").append(resultado.idPedido()).append("  Marcha: ")
                .append(resultado.secuenciaMarcha()).append('\n')
                .append(lineaMesa).append('\n');
        if (aliasGrupo != null && !aliasGrupo.isBlank()) {
            String aliasEsc = com.restaurante.shared.catalogo.AliasMesaSanitizador.transliterarEscPos(aliasGrupo);
            if (!aliasEsc.isEmpty()) {
                ticket.append("Grupo: ").append(aliasEsc).append('\n');
            }
        }
        ticket.append("Mesonero: ").append(textoImprimible(actor)).append("\n\n");
        if (resultado.comanda() != null) {
            for (MovimientoComandaDto movimiento : resultado.comanda().movimientos()) {
                if (esAjuste) {
                    ticket.append(movimiento.accion()).append(" [").append(movimiento.cantidad()).append("] ")
                            .append(textoImprimible(movimiento.nombre())).append('\n');
                } else {
                    ticket.append(movimiento.cantidad()).append(" x ").append(textoImprimible(movimiento.nombre())).append('\n');
                }
                String nota = notaImprimible(movimiento);
                if (!nota.isBlank()) ticket.append("  NOTA: ").append(textoImprimible(nota)).append('\n');
            }
        } else {
            for (ItemComandaDto item : solicitud.items()) {
                if (!item.enviarACocina()) continue;
                ticket.append(item.cantidad()).append(" x Plato #").append(item.idPlato()).append('\n');
                if (!item.comentario().isBlank()) ticket.append("  NOTA: ").append(textoImprimible(item.comentario())).append('\n');
            }
        }
        return ticket.append('\n').toString().getBytes(StandardCharsets.UTF_8);
    }

    private static String notaImprimible(MovimientoComandaDto movimiento) {
        String variantes = movimiento.variantes() == null ? "" : movimiento.variantes().trim();
        String comentario = movimiento.comentario() == null ? "" : movimiento.comentario();
        if (variantes.isBlank()) return comentario;
        return comentario.isBlank() ? variantes : variantes + " | " + comentario;
    }

    private static String valor(String clave, String respaldo) {
        return LectorArchivoEnv.resolverValor(clave, respaldo);
    }

    private static String textoImprimible(String valor) {
        return valor == null ? "" : valor.replaceAll("[\\p{Cntrl}]", " ").replaceAll(" +", " ").trim();
    }

    private boolean permiteIntento() {
        if (fallos.get() < UMBRAL_FALLOS) return true;
        if (System.currentTimeMillis() - ultimoFalloMs.get() < ENFRIAMIENTO_MS) return false;
        return sondeoEnCurso.compareAndSet(false, true);
    }
}
