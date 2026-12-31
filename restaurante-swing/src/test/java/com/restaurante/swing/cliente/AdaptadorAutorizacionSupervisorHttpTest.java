package com.restaurante.swing.cliente;

import Modelo.DetallePedido;
import Modelo.Pedidos;
import Modelo.PedidosRepositorio;
import Modelo.ResultadoPedidoComanda;
import Servicio.AutorizacionSupervisorContexto;
import Servicio.PoliticaAcceso;
import com.restaurante.shared.dto.*;
import com.restaurante.shared.seguridad.AccionesSupervisables;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AdaptadorAutorizacionSupervisorHttpTest {

    @Test
    void autorizarEnviaBearerActualLimpiaClaveYDevuelveContextoConTokenRemoto() {
        ClienteHttpBackend cliente = mock(ClienteHttpBackend.class);
        when(cliente.autorizarSupervisor(eq("bearer-cajero"), any(SolicitudAutorizacionSupervisorDto.class)))
                .thenReturn(new RespuestaAutorizacionSupervisorDto(
                        "sup-tok-123", Instant.now().plusSeconds(60),
                        1, "Carlos Admin", AccionesSupervisables.RETIRAR_ITEMS_ENVIADOS, 104));

        AdaptadorAutorizacionSupervisorHttp adaptador =
                new AdaptadorAutorizacionSupervisorHttp(cliente, () -> "bearer-cajero");

        char[] clave = "adminPass1!".toCharArray();
        AutorizacionSupervisorContexto ctx = adaptador.autorizar(
                PoliticaAcceso.Accion.RETIRAR_ITEMS_ENVIADOS, 104,
                "admin@rest.local", clave, "Cliente se arrepintió");

        assertThat(ctx.supervisorId()).isEqualTo(1);
        assertThat(ctx.supervisorNombre()).isEqualTo("Carlos Admin");
        assertThat(ctx.tokenRemotoOpcional()).isEqualTo("sup-tok-123");
        assertThat(clave).containsOnly('\0');
    }

    @Test
    void adaptadorPedidosPropagaTokenSupervisorYPreservaVariantesEnADetalle() {
        ClienteHttpBackend cliente = mock(ClienteHttpBackend.class);
        PedidosRepositorio legado = mock(PedidosRepositorio.class);
        AdaptadorPedidosHttp adaptador = new AdaptadorPedidosHttp(cliente, () -> "bearer-cajero", legado);

        DetallePedidoDto detDto = new DetallePedidoDto(10, 1, "Parrilla Mixta", BigDecimal.TEN, 2,
                "", "USD", true, false, BigDecimal.valueOf(16), false, "Término medio", true);
        PedidoDto pedDto = new PedidoDto(104, 1, 1, "MESA", "PENDIENTE", 3,
                BigDecimal.valueOf(16), BigDecimal.valueOf(20), BigDecimal.valueOf(3.20),
                BigDecimal.valueOf(23.20), BigDecimal.valueOf(950), BigDecimal.valueOf(19000),
                BigDecimal.valueOf(3040), BigDecimal.valueOf(22040), "Pedro", "2026-12-30", List.of(detDto));
        when(cliente.consultarPedidoPendiente("bearer-cajero", 104)).thenReturn(pedDto);

        // Fix aDetalle: variantes deben conservarse
        List<DetallePedido> cargados = adaptador.verPedidoDetalle(104);
        assertThat(cargados).hasSize(1);
        assertThat(cargados.get(0).getVariantes()).isEqualTo("Término medio");

        // Propagación de token supervisor en ajustarComanda
        MovimientoComandaDto movRet = new MovimientoComandaDto("RETIRAR", 1L, "Parrilla Mixta", 1, "",
                1, "USD", BigDecimal.TEN, true, false, BigDecimal.valueOf(16), "Término medio");
        ResultadoComandaDto respAdj = new ResultadoComandaDto(104, 1, 1, 1, 50L, 2, 4, false,
                new ComandaDto(50L, 104, 2, "AJUSTE", List.of(movRet)));
        when(cliente.ajustarComanda(eq("bearer-cajero"), eq(104), anyString(), any(), eq("sup-tok-1")))
                .thenReturn(respAdj);

        DetallePedido nuevo = new DetallePedido();
        nuevo.setIdPlato(1);
        nuevo.setNombre("Parrilla Mixta");
        nuevo.setCantidad(1);
        nuevo.setVariantes("Término medio");
        nuevo.setEnviarCocina(true);
        AutorizacionSupervisorContexto sup = new AutorizacionSupervisorContexto(1, "Carlos Admin", "Se arrepintió", "sup-tok-1");
        ResultadoPedidoComanda res = adaptador.actualizarPedidoCompletoConMarcha(
                104, new Pedidos(), List.of(nuevo), true, true, sup);
        assertThat(res.guardado()).isTrue();
        assertThat(res.marcha()).isNotNull();
        verify(cliente).ajustarComanda(eq("bearer-cajero"), eq(104), anyString(), any(), eq("sup-tok-1"));

        // Propagación en retirarUltimoItemYCancelarCuenta
        when(cliente.anularFugaConRetiro(eq("bearer-cajero"), eq(104), any(), eq("sup-tok-2")))
                .thenReturn(respAdj);
        AutorizacionSupervisorContexto sup2 = new AutorizacionSupervisorContexto(1, "Carlos Admin", "Último plato", "sup-tok-2");
        ResultadoPedidoComanda resUlt = adaptador.retirarUltimoItemYCancelarCuenta(
                104, "Último plato", "Pedro", true, true, sup2);
        assertThat(resUlt.guardado()).isTrue();
        verify(cliente).anularFugaConRetiro(eq("bearer-cajero"), eq(104),
                argThat(s -> s.enviarRetiroCocina() && s.imprimirEnCliente()), eq("sup-tok-2"));
    }
}
