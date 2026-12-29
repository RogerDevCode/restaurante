package Vista;

import Controlador.CategoriaControlador;
import Controlador.FavoritoControlador;
import Controlador.PedidosControlador;
import Controlador.PlatosControlador;
import Controlador.SalasControlador;
import Modelo.PlatosRepositorioMemoria;
import Modelo.Salas;
import Modelo.SalasRepositorioMemoria;
import Modelo.Usuario;
import Servicio.PlatosServicio;
import Servicio.PoliticaAcceso;
import Servicio.SalasServicio;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.restaurante.shared.dto.ConfiguracionOperativaDto;
import com.restaurante.shared.dto.EmpresaConfigDto;
import com.restaurante.shared.dto.EstadoTasaCambioDto;
import com.restaurante.shared.dto.SolicitudActualizarConfiguracionDto;
import com.restaurante.shared.dto.SolicitudActualizarEmpresaDto;
import com.restaurante.swing.cliente.AdaptadorConfiguracionHttp;
import com.restaurante.swing.cliente.AdaptadorVariantesHttp;
import com.restaurante.swing.cliente.ClienteHttpBackend;
import com.sun.net.httpserver.HttpServer;
import infraestructura.impresion.SpoolerCocinaTcp;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import javax.swing.JCheckBox;
import javax.swing.JTextField;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

class ImpresionLocalComandaConfigUiTest extends UiTestBase {

    private HttpServer servidor;

    @AfterEach
    void limpiarSpooler() {
        SpoolerCocinaTcp.restablecerParaPruebas();
        if (servidor != null) {
            servidor.stop(0);
        }
    }

    @Test
    void cargaConfiguracionDeCocinaYGuardaClavesAlActualizarLaEmpresa() throws Exception {
        ObjectMapper mapper = new ObjectMapper().registerModule(new JavaTimeModule());
        AtomicReference<Map<String, String>> operativasGuardadas = new AtomicReference<>(Map.of());
        servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        EmpresaConfigDto empresa = new EmpresaConfigDto(1, "J-12345678-0", "Arepera Avila", "0212-1112233",
                "Chacao", "Bienvenidos", new BigDecimal("40.0000"), new BigDecimal("16.00"),
                "/logo.png", "Consumidor Final", "V-00000000", 24, true, "DEFAULT",
                "TERMICA_DIRECTA", "OPCION_B");
        servidor.createContext("/api/v1/empresa", exchange -> {
            if ("GET".equals(exchange.getRequestMethod())) {
                responderJson(exchange, 200, mapper.writeValueAsBytes(empresa));
            } else {
                SolicitudActualizarEmpresaDto sol = mapper.readValue(exchange.getRequestBody(),
                        SolicitudActualizarEmpresaDto.class);
                EmpresaConfigDto guardada = new EmpresaConfigDto(sol.id(), sol.rif(), sol.nombre(), sol.telefono(),
                        sol.direccion(), sol.mensaje(), empresa.tasaDolar(), sol.ivaPorcentaje(), sol.logoPath(),
                        sol.clienteDefaultNombre(), sol.clienteDefaultDocumento(), sol.mesesRetencionPedidos(),
                        sol.imprimirLogoTicket(), sol.impresoraTickets(), sol.modoSalidaTickets(), sol.modoAtencion());
                responderJson(exchange, 200, mapper.writeValueAsBytes(guardada));
            }
        });
        servidor.createContext("/api/v1/configuracion", exchange -> {
            if ("GET".equals(exchange.getRequestMethod())) {
                Map<String, String> valores = new LinkedHashMap<>();
                valores.put("imprimir_comanda_cocina", "1");
                valores.put("imprimir_comanda_local", "1");
                valores.put("impresora_cocina_ip", "192.168.1.50");
                valores.put("impresora_cocina_puerto", "9101");
                valores.put("modo_atencion", "OPCION_B");
                valores.put("modo_cobro", "MULTIMETODO");
                valores.put("indicaciones_cocina", "Sin cebolla");
                valores.put("pantalla_cocina_habilitada", "1");
                responderJson(exchange, 200, mapper.writeValueAsBytes(
                        new ConfiguracionOperativaDto(valores, Map.of())));
            } else {
                SolicitudActualizarConfiguracionDto sol = mapper.readValue(exchange.getRequestBody(),
                        SolicitudActualizarConfiguracionDto.class);
                operativasGuardadas.set(sol.valores());
                responderJson(exchange, 200, mapper.writeValueAsBytes(
                        new ConfiguracionOperativaDto(sol.valores(), Map.of())));
            }
        });
        servidor.createContext("/api/v1/tasa-cambio", exchange ->
                responderJson(exchange, 200, mapper.writeValueAsBytes(
                        new EstadoTasaCambioDto(new BigDecimal("40.0000"), Instant.now(), false, 0))));
        servidor.start();

        try (ClienteHttpBackend cliente = new ClienteHttpBackend(
                URI.create("http://127.0.0.1:" + servidor.getAddress().getPort()), Duration.ofSeconds(3))) {
            AdaptadorConfiguracionHttp cfgHttp = new AdaptadorConfiguracionHttp(cliente, () -> "token");
            Sistema sistema = crearSistemaRemoto(cfgHttp);

            esperarCondicionOfallar(() -> {
                try {
                    return sistema.getTxtImpresoraCocinaIp().getText().equals("192.168.1.50")
                            && sistema.getTxtImpresoraCocinaPuerto().getText().equals("9101");
                } catch (Exception ex) {
                    return false;
                }
            }, Duration.ofSeconds(5), "configuración de impresión de cocina cargada desde la API");

            enEdt(() -> {
                assertThat(sistema.getChkImprimirComandaLocal().isEnabled()).isTrue();
                assertThat(sistema.getChkImprimirComandaLocal().isSelected()).isTrue();
                assertThat(sistema.isImprimirComandaLocal()).isTrue();
            });
            assertThat(SpoolerCocinaTcp.obtenerIpCocinaConfigurada()).isEqualTo("192.168.1.50");
            assertThat(SpoolerCocinaTcp.obtenerPuertoCocinaConfigurado()).isEqualTo(9101);

            enEdt(() -> {
                sistema.getTxtImpresoraCocinaIp().setText("10.0.0.7");
                sistema.getTxtImpresoraCocinaPuerto().setText("9200");
                sistema.getBtnActualizarConfig().doClick();
            });

            esperarCondicionOfallar(() -> {
                Map<String, String> guardadas = operativasGuardadas.get();
                return "1".equals(guardadas.get("imprimir_comanda_local"))
                        && "10.0.0.7".equals(guardadas.get("impresora_cocina_ip"))
                        && "9200".equals(guardadas.get("impresora_cocina_puerto"));
            }, Duration.ofSeconds(5), "claves de impresión local enviadas al backend");

            assertThat(operativasGuardadas.get())
                    .containsEntry("imprimir_comanda_local", "1")
                    .containsEntry("impresora_cocina_ip", "10.0.0.7")
                    .containsEntry("impresora_cocina_puerto", "9200");
            esperarCondicionOfallar(
                    () -> "10.0.0.7".equals(SpoolerCocinaTcp.obtenerIpCocinaConfigurada())
                            && SpoolerCocinaTcp.obtenerPuertoCocinaConfigurado() == 9200,
                    Duration.ofSeconds(5), "spooler local actualizado tras guardar la configuración");
            assertThat(SpoolerCocinaTcp.obtenerIpCocinaConfigurada()).isEqualTo("10.0.0.7");
            assertThat(SpoolerCocinaTcp.obtenerPuertoCocinaConfigurado()).isEqualTo(9200);

            String ipPrevia = System.getProperty("IMPRESORA_COCINA_IP");
            String puertoPrevio = System.getProperty("IMPRESORA_COCINA_PUERTO");
            System.setProperty("IMPRESORA_COCINA_IP", "10.9.8.7");
            System.setProperty("IMPRESORA_COCINA_PUERTO", "9300");
            try {
                enEdt(() -> {
                    sistema.getTxtImpresoraCocinaIp().setText("");
                    sistema.getTxtImpresoraCocinaPuerto().setText("");
                    sistema.getBtnActualizarConfig().doClick();
                });
                esperarCondicionOfallar(() -> {
                    Map<String, String> guardadas = operativasGuardadas.get();
                    return "".equals(guardadas.get("impresora_cocina_ip"))
                            && "9100".equals(guardadas.get("impresora_cocina_puerto"))
                            && "10.9.8.7".equals(SpoolerCocinaTcp.obtenerIpCocinaConfigurada())
                            && SpoolerCocinaTcp.obtenerPuertoCocinaConfigurado() == 9300;
                }, Duration.ofSeconds(5), "override vacío transparente a entorno tras guardar");
            } finally {
                if (ipPrevia == null) System.clearProperty("IMPRESORA_COCINA_IP");
                else System.setProperty("IMPRESORA_COCINA_IP", ipPrevia);
                if (puertoPrevio == null) System.clearProperty("IMPRESORA_COCINA_PUERTO");
                else System.setProperty("IMPRESORA_COCINA_PUERTO", puertoPrevio);
            }
        }
    }

    @Test
    void enMonoliticoLaImpresionLocalEstaDeshabilitadaPorSerIntrinseca() throws Exception {
        Sistema sistema = SistemaUiFixture.crearSistema(this);
        assertThat(sistema.esModoRemoto()).isFalse();
        enEdt(() -> {
            JCheckBox local = sistema.getChkImprimirComandaLocal();
            assertThat(local).isNotNull();
            assertThat(local.isEnabled()).isFalse();
            assertThat(local.getToolTipText()).contains("monolítico").containsIgnoringCase("siempre");
        });
        JTextField puerto = sistema.getTxtImpresoraCocinaPuerto();
        assertThat(puerto).isNotNull();
        assertThat(puerto.getName()).isEqualTo("txtImpresoraCocinaPuerto");
    }

    private Sistema crearSistemaRemoto(AdaptadorConfiguracionHttp cfgHttp) throws Exception {
        Usuario admin = new Usuario(1, "Admin", "admin", "x", "Administrador");
        PoliticaAcceso rbac = new PoliticaAcceso(admin);
        SalasRepositorioMemoria salasRepo = new SalasRepositorioMemoria()
                .sembrar(new Salas(1, "Principal", 4));
        PlatosRepositorioMemoria platosRepo = new PlatosRepositorioMemoria();
        SalasControlador salasCtrl = new SalasControlador(new SalasServicio(salasRepo, rbac));
        PlatosControlador platosCtrl = new PlatosControlador(new PlatosServicio(platosRepo, rbac));
        PedidosControlador pedidosCtrl = Mockito.mock(PedidosControlador.class);
        when(pedidosCtrl.getPoliticaAcceso()).thenReturn(rbac);
        when(pedidosCtrl.soportaCobroFiscalRemoto()).thenReturn(true);
        when(pedidosCtrl.listarPedidos()).thenReturn(List.of());
        CategoriaControlador catCtrl = Mockito.mock(CategoriaControlador.class);
        when(catCtrl.listar()).thenReturn(List.of());
        FavoritoControlador favCtrl = Mockito.mock(FavoritoControlador.class);
        AdaptadorVariantesHttp varHttp = Mockito.mock(AdaptadorVariantesHttp.class);
        return registrar(ejecutarEnEdt(() -> new Sistema(admin, salasCtrl, platosCtrl, pedidosCtrl,
                catCtrl, favCtrl, null, () -> true, null, cfgHttp, null, varHttp)));
    }

    private static void responderJson(com.sun.net.httpserver.HttpExchange exchange, int status, byte[] body)
            throws java.io.IOException {
        exchange.getResponseHeaders().add("Content-Type", "application/json; charset=UTF-8");
        exchange.sendResponseHeaders(status, body.length);
        try (OutputStream output = exchange.getResponseBody()) {
            output.write(body);
        }
    }
}
