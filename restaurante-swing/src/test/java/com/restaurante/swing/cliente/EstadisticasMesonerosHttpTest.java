package com.restaurante.swing.cliente;

import com.restaurante.shared.dto.ItemEstadisticaMesoneroDto;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class EstadisticasMesonerosHttpTest {

    @Test
    void consultaConRangoYConHistoricoEnviandoBearerYDeserializandoDtoCompleto() throws Exception {
        AtomicReference<String> ultimaRuta = new AtomicReference<>();
        AtomicReference<String> ultimoAuth = new AtomicReference<>();

        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/v1/dashboard/estadisticas-mesoneros", ex -> {
            ultimaRuta.set(ex.getRequestURI().toString());
            ultimoAuth.set(ex.getRequestHeaders().getFirst("Authorization"));
            String json = """
                    [
                      {
                        "nombre": "María Pérez",
                        "esMesoneroAsignado": true,
                        "pedidos": 4,
                        "anuladas": 1,
                        "totalUsd": 120.00,
                        "totalBs": 4800.00,
                        "cortesiasUsd": 10.00,
                        "ticketPromedioUsd": 30.00
                      }
                    ]
                    """;
            byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "application/json; charset=utf-8");
            ex.sendResponseHeaders(200, bytes.length);
            try (var os = ex.getResponseBody()) {
                os.write(bytes);
            }
        });
        server.start();
        try {
            URI base = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
            try (ClienteHttpBackend cliente = new ClienteHttpBackend(base, Duration.ofSeconds(5))) {
                AdaptadorAutenticacionHttp auth = org.mockito.Mockito.mock(AdaptadorAutenticacionHttp.class);
                org.mockito.Mockito.when(auth.tokenActual()).thenReturn("tok-mes-1");
                AdaptadorOperacionHttp adaptador = new AdaptadorOperacionHttp(cliente, auth);

                List<ItemEstadisticaMesoneroDto> rango = adaptador.listarEstadisticasMesoneros(
                        LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 29));
                assertThat(ultimaRuta.get()).isEqualTo("/api/v1/dashboard/estadisticas-mesoneros?desde=2026-12-01&hasta=2026-12-29");
                assertThat(ultimoAuth.get()).isEqualTo("Bearer tok-mes-1");
                assertThat(rango).hasSize(1);
                ItemEstadisticaMesoneroDto m = rango.get(0);
                assertThat(m.nombre()).isEqualTo("María Pérez");
                assertThat(m.esMesoneroAsignado()).isTrue();
                assertThat(m.pedidos()).isEqualTo(4);
                assertThat(m.anuladas()).isEqualTo(1);
                assertThat(m.totalUsd()).isEqualByComparingTo(new BigDecimal("120.00"));
                assertThat(m.totalBs()).isEqualByComparingTo(new BigDecimal("4800.00"));
                assertThat(m.cortesiasUsd()).isEqualByComparingTo(new BigDecimal("10.00"));
                assertThat(m.ticketPromedioUsd()).isEqualByComparingTo(new BigDecimal("30.00"));

                adaptador.listarEstadisticasMesoneros(null, null);
                assertThat(ultimaRuta.get()).isEqualTo("/api/v1/dashboard/estadisticas-mesoneros");
            }
        } finally {
            server.stop(0);
        }
    }
}
