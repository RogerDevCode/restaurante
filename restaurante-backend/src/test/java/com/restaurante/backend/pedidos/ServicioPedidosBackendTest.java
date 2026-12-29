package com.restaurante.backend.pedidos;

import com.restaurante.shared.dto.ItemComandaDto;
import com.restaurante.shared.dto.ComandaDto;
import com.restaurante.shared.dto.MovimientoComandaDto;
import com.restaurante.shared.dto.ResultadoComandaDto;
import com.restaurante.shared.dto.SolicitudComandaDto;
import com.restaurante.shared.dto.SolicitudAjustarComandaDto;
import com.restaurante.shared.dto.PedidoDto;
import com.restaurante.shared.dto.DetallePedidoDto;
import com.restaurante.shared.dto.PagoCobroDto;
import com.restaurante.shared.dto.FacturaFiscalDto;
import com.restaurante.shared.dto.ResultadoCobroDto;
import com.restaurante.shared.dto.ResultadoAnulacionFacturaDto;
import com.restaurante.shared.dto.SolicitudCobroDto;
import com.restaurante.shared.dto.SolicitudAnularFacturaDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.atomic.AtomicInteger;
import java.math.BigDecimal;

import com.restaurante.backend.eventos.BusEventos;
import com.restaurante.backend.eventos.EventoActualizacion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ServicioPedidosBackendTest {
    private final SolicitudComandaDto solicitud = new SolicitudComandaDto(2, 4,
            List.of(new ItemComandaDto(9, 2, "sin cebolla")), 0);

    @Test
    void obtenerDocumentoDelegaLaConsultaSinExigirEstadoPendiente() {
        AtomicReference<Integer> solicitado = new AtomicReference<>();
        PedidoDto factura = new PedidoDto(41, 2, 4, "MESA", "FINALIZADO", 4,
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ONE,
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, "Caja", "2026-12-03", List.of());
        RepositorioPedidosBackend repo = new RepositorioPedidosBackend() {
            @Override public List<PedidoDto> listarPendientes(Integer idSala) { return List.of(); }
            @Override public PedidoDto obtenerPendiente(int idPedido) { return null; }
            @Override public PedidoDto obtenerDocumento(int idPedido) { solicitado.set(idPedido); return factura; }
            @Override public ResultadoComandaDto registrarComanda(SolicitudComandaDto s, String k, String a, Integer m) { return null; }
            @Override public boolean anularFuga(int id, int version, String motivo, String actor) { return false; }
            @Override public ResultadoComandaDto ajustarComanda(int id, SolicitudAjustarComandaDto s, String k, String a, Integer m) { return null; }
        };

        assertThat(new ServicioPedidosBackend(repo).obtenerDocumento(41)).isSameAs(factura);
        assertThat(solicitado.get()).isEqualTo(41);
        assertThatThrownBy(() -> new ServicioPedidosBackend(repo).obtenerDocumento(0))
                .isInstanceOf(ExcepcionApi.class)
                .extracting(ex -> ((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.VALIDACION);
    }

    @Test
    void anulaFacturaConVersionMotivoActorYUuid() {
        UUID idempotencia=UUID.randomUUID();
        AtomicReference<String> key=new AtomicReference<>();
        var solicitudAnulacion=new SolicitudAnularFacturaDto(7,"Doble cobro");
        var esperado=new ResultadoAnulacionFacturaDto(41,7,false,"NC-41","FAC-41","2026-12-03T12:00:00",
                solicitudAnulacion.motivo(),new BigDecimal("400.00"));
        RepositorioPedidosBackend repo=new RepositorioPedidosBackend() {
            @Override public List<PedidoDto> listarPendientes(Integer idSala) { return List.of(); }
            @Override public PedidoDto obtenerPendiente(int idPedido) { return null; }
            @Override public ResultadoComandaDto registrarComanda(SolicitudComandaDto s,String k,String a,Integer m) { return null; }
            @Override public boolean anularFuga(int id,int version,String motivo,String actor) { return false; }
            @Override public ResultadoComandaDto ajustarComanda(int id,SolicitudAjustarComandaDto s,String k,String a,Integer m) { return null; }
            @Override public ResultadoAnulacionFacturaDto anularFactura(int id,SolicitudAnularFacturaDto s,String k,String a) {
                assertThat(id).isEqualTo(41); assertThat(s).isSameAs(solicitudAnulacion); key.set(k); assertThat(a).isEqualTo("Caja"); return esperado;
            }
        };
        var resultado=new ServicioPedidosBackend(repo).anularFactura(41,solicitudAnulacion," "+idempotencia+" "," Caja ");
        assertThat(resultado).isSameAs(esperado); assertThat(key.get()).isEqualTo(idempotencia.toString());
    }

    @Test
    void cobraConUuidDurableYActorAutenticado() {
        UUID idempotencia = UUID.randomUUID();
        AtomicReference<String> key = new AtomicReference<>();
        AtomicReference<String> actor = new AtomicReference<>();
        var pago = new PagoCobroDto("EFECTIVO_USD", "USD", new BigDecimal("10.00"),
                new BigDecimal("10.00"), BigDecimal.ZERO.setScale(2));
        var solicitudCobro = new SolicitudCobroDto(3, "Cliente", "V-1", List.of(pago), null);
        var factura = new FacturaFiscalDto("FAC-41", null, "2026-12-03T12:00:00", "Cliente", "V-1",
                new BigDecimal("344.83"), new BigDecimal("55.17"), new BigDecimal("400.00"),
                new BigDecimal("40.0000"), BigDecimal.ZERO.setScale(2), List.of(pago), List.of(
                        new com.restaurante.shared.dto.DetalleFacturaFiscalDto("Producto", 1,
                                new BigDecimal("400.00"), "VES", true, true, new BigDecimal("16.00"),
                                new BigDecimal("344.83"), BigDecimal.ZERO.setScale(2), new BigDecimal("55.17"),
                                new BigDecimal("400.00"))));
        var esperado = new ResultadoCobroDto(41, 3, false, factura);
        RepositorioPedidosBackend repo = new RepositorioPedidosBackend() {
            @Override public List<PedidoDto> listarPendientes(Integer idSala) { return List.of(); }
            @Override public PedidoDto obtenerPendiente(int idPedido) { return null; }
            @Override public ResultadoComandaDto registrarComanda(SolicitudComandaDto s, String k, String a, Integer m) { return null; }
            @Override public boolean anularFuga(int id, int version, String motivo, String quien) { return false; }
            @Override public ResultadoComandaDto ajustarComanda(int id, SolicitudAjustarComandaDto s, String k, String a, Integer m) { return null; }
            @Override public ResultadoCobroDto cobrar(int id, SolicitudCobroDto s, String k, String a) {
                assertThat(id).isEqualTo(41); assertThat(s).isSameAs(solicitudCobro);
                key.set(k); actor.set(a); return esperado;
            }
        };

        var resultado = new ServicioPedidosBackend(repo).cobrar(41, solicitudCobro, " " + idempotencia + " ", " Caja ");

        assertThat(resultado).isSameAs(esperado);
        assertThat(key.get()).isEqualTo(idempotencia.toString());
        assertThat(actor.get()).isEqualTo("Caja");
    }

    @Test
    void rechazaClaveDeCobroNoUuidAntesDePersistir() {
        var pago = new PagoCobroDto("EFECTIVO_USD", "USD", new BigDecimal("10.00"),
                new BigDecimal("10.00"), BigDecimal.ZERO.setScale(2));
        var solicitudCobro = new SolicitudCobroDto(3, "Cliente", "V-1", List.of(pago), null);
        ServicioPedidosBackend servicio = new ServicioPedidosBackend(repositorio((s, k, a) -> null));

        assertThatThrownBy(() -> servicio.cobrar(41, solicitudCobro, "no-uuid", "Caja"))
                .isInstanceOf(ExcepcionApi.class)
                .extracting(ex -> ((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.VALIDACION);
    }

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
    void respetaLaPreferenciaDeNoImprimirComanda() {
        AtomicInteger impresiones = new AtomicInteger();
        ServicioPedidosBackend servicio = new ServicioPedidosBackend(
                repositorio((s, k, a) -> new ResultadoComandaDto(3, 2, 4, 1, 7, 1, 1, false)),
                (s, r, a) -> impresiones.incrementAndGet());

        servicio.registrarComanda(new SolicitudComandaDto(2, 4, solicitud.items(), 0, false),
                UUID.randomUUID().toString(), "Ana");

        assertThat(impresiones).hasValue(0);
    }

    @Test
    void registrarConImpresionEnClienteOmiteDespachoYDevuelveLaMarcha() throws Exception {
        AtomicInteger impresiones = new AtomicInteger();
        List<EventoActualizacion> eventos = new CopyOnWriteArrayList<>();
        BusEventos bus = new BusEventos();
        var movimiento = new MovimientoComandaDto("PREPARAR", 1, "Arepa", 2, "sin cebolla", 9,
                "USD", new BigDecimal("10.00"), true, false, new BigDecimal("16.00"));
        ResultadoComandaDto resultado = new ResultadoComandaDto(3, 2, 4, 2, 7, 1, 1, false,
                new ComandaDto(7, 3, 1, "INICIAL", List.of(movimiento)));
        ServicioPedidosBackend servicio = new ServicioPedidosBackend(
                repositorio((s, k, a) -> resultado), (s, r, a) -> impresiones.incrementAndGet())
                .conBusEventos(bus);
        try (AutoCloseable ignored = bus.suscribir(eventos::add)) {
            var solicitudLocal = new SolicitudComandaDto(2, 4, solicitud.items(), 0, true, "MESA", true);
            assertThat(solicitudLocal.imprimirEnCliente()).isTrue();

            ResultadoComandaDto devuelto = servicio.registrarComanda(
                    solicitudLocal, UUID.randomUUID().toString(), "Ana");

            assertThat(impresiones).hasValue(0);
            assertThat(devuelto.comanda()).isNotNull();
            assertThat(devuelto.comanda().movimientos()).hasSize(1);
            assertThat(eventos).extracting(EventoActualizacion::topico).containsExactly("comandas", "pedidos", "mesas");
        }
    }

    @Test
    void registrarConImpresionEnBackendDespachaNormalmente() {
        AtomicInteger impresiones = new AtomicInteger();
        var movimiento = new MovimientoComandaDto("PREPARAR", 1, "Arepa", 2, "sin cebolla", 9,
                "USD", new BigDecimal("10.00"), true, false, new BigDecimal("16.00"));
        ResultadoComandaDto resultado = new ResultadoComandaDto(3, 2, 4, 2, 7, 1, 1, false,
                new ComandaDto(7, 3, 1, "INICIAL", List.of(movimiento)));
        ServicioPedidosBackend servicio = new ServicioPedidosBackend(
                repositorio((s, k, a) -> resultado), (s, r, a) -> impresiones.incrementAndGet());

        servicio.registrarComanda(new SolicitudComandaDto(2, 4, solicitud.items(), 0, true, "MESA", false),
                UUID.randomUUID().toString(), "Ana");

        assertThat(impresiones).hasValue(1);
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
            @Override public boolean anularFuga(int id, int version, String razon, String operador) { return false; }
            @Override public ResultadoComandaDto ajustarComanda(int id, SolicitudAjustarComandaDto s, String k, String a, Integer m) { return null; }
        };

        ServicioPedidosBackend servicio = new ServicioPedidosBackend(repo);

        assertThat(servicio.versionMesa(2, 4)).isEqualTo(7);
        assertThat(servicio.versionMesa(2, 5)).isZero();
    }

    @Test
    void fugaValidaVersionMotivoYDelegacionAuditada() {
        AtomicReference<String> actor = new AtomicReference<>();
        AtomicReference<String> motivo = new AtomicReference<>();
        RepositorioPedidosBackend repo = new RepositorioPedidosBackend() {
            @Override public List<PedidoDto> listarPendientes(Integer idSala) { return List.of(); }
            @Override public PedidoDto obtenerPendiente(int idPedido) { return null; }
            @Override public ResultadoComandaDto registrarComanda(SolicitudComandaDto s, String k, String a, Integer m) { return null; }
            @Override public boolean anularFuga(int id, int version, String razon, String operador) {
                actor.set(operador); motivo.set(razon); return true;
            }
            @Override public ResultadoComandaDto ajustarComanda(int id, SolicitudAjustarComandaDto s, String k, String a, Integer m) { return null; }
        };
        ServicioPedidosBackend servicio = new ServicioPedidosBackend(repo);

        assertThat(servicio.anularFuga(41, 7, "  se retiró sin pagar  ", " Caja ")).isTrue();
        assertThat(actor.get()).isEqualTo("Caja");
        assertThat(motivo.get()).isEqualTo("se retiró sin pagar");
        assertThatThrownBy(() -> servicio.anularFuga(41, 0, "motivo", "Caja"))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> servicio.anularFuga(41, 7, " ", "Caja"))
                .isInstanceOf(ExcepcionApi.class);
    }

    @Test
    void ajusteValidaIdempotenciaYConservaSolicitudYActor() {
        AtomicReference<SolicitudAjustarComandaDto> solicitudCapturada = new AtomicReference<>();
        AtomicReference<String> keyCapturada = new AtomicReference<>();
        AtomicReference<String> actorCapturado = new AtomicReference<>();
        var solicitudAjuste = new SolicitudAjustarComandaDto(7, "Retiro parcial",
                List.of(new ItemComandaDto(9, 1, "sin cebolla")), false);
        var esperado = new ResultadoComandaDto(41, 2, 4, 1, 99, 3, 8, false);
        RepositorioPedidosBackend repo = new RepositorioPedidosBackend() {
            @Override public List<PedidoDto> listarPendientes(Integer idSala) { return List.of(); }
            @Override public PedidoDto obtenerPendiente(int idPedido) { return null; }
            @Override public ResultadoComandaDto registrarComanda(SolicitudComandaDto s, String k, String a, Integer m) { return null; }
            @Override public boolean anularFuga(int id, int version, String razon, String operador) { return false; }
            @Override public ResultadoComandaDto ajustarComanda(int id, SolicitudAjustarComandaDto s, String k, String a, Integer m) {
                assertThat(id).isEqualTo(41);
                solicitudCapturada.set(s); keyCapturada.set(k); actorCapturado.set(a);
                return esperado;
            }
        };
        ServicioPedidosBackend servicio = new ServicioPedidosBackend(repo);
        UUID uuid = UUID.randomUUID();

        assertThat(servicio.ajustarComanda(41, solicitudAjuste, " " + uuid + " ", " Caja ", null)).isSameAs(esperado);
        assertThat(solicitudCapturada.get()).isSameAs(solicitudAjuste);
        assertThat(keyCapturada.get()).isEqualTo(uuid.toString());
        assertThat(actorCapturado.get()).isEqualTo("Caja");
        assertThatThrownBy(() -> servicio.ajustarComanda(41, solicitudAjuste, "bad", "Caja", null))
                .isInstanceOf(ExcepcionApi.class);
    }

    @Test
    void ajusteRepetidoNoImprimeNiPublicaEventosAunqueTraigaMovimientos() throws Exception {
        // D1: el no-op del backend vuelve repetida=true sobre la ultima marcha;
        // ni con imprimirComanda=true ni con movimientos debe reimprimir en
        // cocina ni publicar SSE (evita doble comanda y refrescos fantasmas).
        AtomicInteger impresiones = new AtomicInteger();
        List<EventoActualizacion> eventos = new CopyOnWriteArrayList<>();
        BusEventos bus = new BusEventos();
        try (AutoCloseable ignored = bus.suscribir(eventos::add)) {
            ResultadoComandaDto repetida = resultadoAjuste(true, true);
            ServicioPedidosBackend servicio = servicioConAjuste(repetida, impresiones).conBusEventos(bus);

            servicio.ajustarComanda(41, solicitudAjusteImprimir(), UUID.randomUUID().toString(), "Caja", null);

            assertThat(impresiones).hasValue(0);
            assertThat(eventos).isEmpty();
        }
    }

    @Test
    void ajusteRealImprimeYPubliaComandasPedidosMesas() throws Exception {
        AtomicInteger impresiones = new AtomicInteger();
        List<EventoActualizacion> eventos = new CopyOnWriteArrayList<>();
        BusEventos bus = new BusEventos();
        try (AutoCloseable ignored = bus.suscribir(eventos::add)) {
            ResultadoComandaDto real = resultadoAjuste(false, true);
            ServicioPedidosBackend servicio = servicioConAjuste(real, impresiones).conBusEventos(bus);

            servicio.ajustarComanda(41, solicitudAjusteImprimir(), UUID.randomUUID().toString(), "Caja", null);

            assertThat(impresiones).hasValue(1);
            assertThat(eventos).extracting(EventoActualizacion::topico)
                    .containsExactly("comandas", "pedidos", "mesas");
        }
    }

    @Test
    void ajusteConImpresionEnClienteOmiteDespachoYConservaComandaYEventos() throws Exception {
        AtomicInteger impresiones = new AtomicInteger();
        List<EventoActualizacion> eventos = new CopyOnWriteArrayList<>();
        BusEventos bus = new BusEventos();
        try (AutoCloseable ignored = bus.suscribir(eventos::add)) {
            ResultadoComandaDto real = resultadoAjuste(false, true);
            ServicioPedidosBackend servicio = servicioConAjuste(real, impresiones).conBusEventos(bus);
            var solicitudLocal = new SolicitudAjustarComandaDto(7, "Ajuste local",
                    List.of(new ItemComandaDto(9, 1, "sin cebolla")), true, true);

            var devuelto = servicio.ajustarComanda(41, solicitudLocal, UUID.randomUUID().toString(), "Caja", null);

            assertThat(impresiones).hasValue(0);
            assertThat(devuelto.comanda()).isNotNull();
            assertThat(devuelto.comanda().movimientos()).hasSize(1);
            assertThat(eventos).extracting(EventoActualizacion::topico)
                    .containsExactly("comandas", "pedidos", "mesas");
        }
    }

    @Test
    void hashDeIdempotenciaDistingueImpresionEnClienteSinCambiarElContenido() {
        var base = new SolicitudComandaDto(2, 4, solicitud.items(), 0, true, "MESA", false);
        var local = new SolicitudComandaDto(2, 4, solicitud.items(), 0, true, "MESA", true);
        assertThat(RepositorioPedidosJdbc.hashSolicitud(base))
                .isNotEqualTo(RepositorioPedidosJdbc.hashSolicitud(local));

        var ajusteBase = new SolicitudAjustarComandaDto(7, "Ajuste", solicitud.items(), true, false);
        var ajusteLocal = new SolicitudAjustarComandaDto(7, "Ajuste", solicitud.items(), true, true);
        assertThat(RepositorioPedidosJdbc.hashSolicitud(41, ajusteBase))
                .isNotEqualTo(RepositorioPedidosJdbc.hashSolicitud(41, ajusteLocal));
    }

    @Test
    void ajusteRealSinMovimientosNoImprimePeroSiPublica() throws Exception {
        // Toggle de cocina sobre linea nunca preparada: marcha AJUSTE sin
        // movimientos imprimibles. No hay nada que imprimir, pero la cuenta
        // si cambio y las vistas deben refrescarse.
        AtomicInteger impresiones = new AtomicInteger();
        List<EventoActualizacion> eventos = new CopyOnWriteArrayList<>();
        BusEventos bus = new BusEventos();
        try (AutoCloseable ignored = bus.suscribir(eventos::add)) {
            ResultadoComandaDto real = resultadoAjuste(false, false);
            ServicioPedidosBackend servicio = servicioConAjuste(real, impresiones).conBusEventos(bus);

            servicio.ajustarComanda(41, solicitudAjusteImprimir(), UUID.randomUUID().toString(), "Caja", null);

            assertThat(impresiones).hasValue(0);
            assertThat(eventos).extracting(EventoActualizacion::topico)
                    .containsExactly("comandas", "pedidos", "mesas");
        }
    }

    private static SolicitudAjustarComandaDto solicitudAjusteImprimir() {
        return new SolicitudAjustarComandaDto(7, "Ajuste de prueba",
                List.of(new ItemComandaDto(9, 1, "sin cebolla")), true);
    }

    private static ResultadoComandaDto resultadoAjuste(boolean repetida, boolean conMovimientos) {
        var movimiento = new MovimientoComandaDto("PREPARAR", 1, "Arepa", 1, "sin cebolla", 9,
                "USD", new BigDecimal("10.00"), true, false, new BigDecimal("16.00"));
        var comanda = new ComandaDto(99, 41, 3, "AJUSTE",
                conMovimientos ? List.of(movimiento) : List.of());
        return new ResultadoComandaDto(41, 2, 4, 1, 99, 3, 8, repetida, comanda);
    }

    private static ServicioPedidosBackend servicioConAjuste(ResultadoComandaDto resultado, AtomicInteger impresiones) {
        RepositorioPedidosBackend repo = new RepositorioPedidosBackend() {
            @Override public List<PedidoDto> listarPendientes(Integer idSala) { return List.of(); }
            @Override public PedidoDto obtenerPendiente(int idPedido) { return null; }
            @Override public ResultadoComandaDto registrarComanda(SolicitudComandaDto s, String k, String a, Integer m) { return null; }
            @Override public boolean anularFuga(int id, int version, String razon, String operador) { return false; }
            @Override public ResultadoComandaDto ajustarComanda(int id, SolicitudAjustarComandaDto s, String k, String a, Integer m) { return resultado; }
        };
        return new ServicioPedidosBackend(repo, (s, r, a) -> impresiones.incrementAndGet());
    }

    private static RepositorioPedidosBackend repositorio(RegistrarComanda registrar) {
        return new RepositorioPedidosBackend() {
            @Override public List<com.restaurante.shared.dto.PedidoDto> listarPendientes(Integer idSala) { return List.of(); }
            @Override public com.restaurante.shared.dto.PedidoDto obtenerPendiente(int idPedido) { return null; }
            @Override public ResultadoComandaDto registrarComanda(SolicitudComandaDto s, String k, String a, Integer idMesonero) {
                return registrar.registrar(s,k,a);
            }
            @Override public boolean anularFuga(int id, int version, String razon, String operador) { return false; }
            @Override public ResultadoComandaDto ajustarComanda(int id, SolicitudAjustarComandaDto s, String k, String a, Integer m) { return null; }
        };
    }

    @FunctionalInterface
    private interface RegistrarComanda {
        ResultadoComandaDto registrar(SolicitudComandaDto solicitud, String key, String actor);
    }

    private static ResultadoComandaDto resultadoMarcha(int secuencia, boolean repetida) {
        var movimiento = new com.restaurante.shared.dto.MovimientoComandaDto(
                "PREPARAR", 1, "Pollo", 2, "Término medio", 9, "USD",
                new BigDecimal("10.00"), true, false, new BigDecimal("16.00"), "Término medio");
        var comanda = new com.restaurante.shared.dto.ComandaDto(700L + secuencia, 41, secuencia,
                "INICIAL", List.of(movimiento));
        return new ResultadoComandaDto(41, 2, 4, 2, 700L + secuencia, secuencia, 3, repetida, comanda);
    }

    private static RepositorioPedidosBackend repoReimpresionReenvio(
            java.util.function.Function<Integer, ResultadoComandaDto> reimprimir,
            java.util.function.Function<Integer, ResultadoComandaDto> reenviar) {
        return new RepositorioPedidosBackend() {
            @Override public List<PedidoDto> listarPendientes(Integer idSala) { return List.of(); }
            @Override public PedidoDto obtenerPendiente(int idPedido) { return null; }
            @Override public ResultadoComandaDto registrarComanda(SolicitudComandaDto s, String k, String a, Integer m) { return null; }
            @Override public boolean anularFuga(int id, int version, String motivo, String actor) { return false; }
            @Override public ResultadoComandaDto ajustarComanda(int id, SolicitudAjustarComandaDto s, String k, String a, Integer m) { return null; }
            @Override public ResultadoComandaDto reimprimirComanda(int idPedido, int secuencia, String actor) {
                assertThat(idPedido).isEqualTo(41);
                assertThat(actor).isEqualTo("Caja");
                return reimprimir.apply(secuencia);
            }
            @Override public ResultadoComandaDto reenviarComanda(int idPedido, int secuencia, String actor) {
                assertThat(idPedido).isEqualTo(41);
                assertThat(actor).isEqualTo("Caja");
                return reenviar.apply(secuencia);
            }
        };
    }

    @Test
    void reimprimirDespachaLaMarchaPersistidaSinTocarElRepositorioDeRegistro() {
        AtomicInteger despachos = new AtomicInteger();
        var repo = repoReimpresionReenvio(sec -> resultadoMarcha(sec, false), sec -> null);
        var servicio = new ServicioPedidosBackend(repo, (s, r, a) -> despachos.incrementAndGet());

        var resultado = servicio.reimprimirComanda(41, 2, " Caja ");

        assertThat(resultado.idPedido()).isEqualTo(41);
        assertThat(resultado.secuencia()).isEqualTo(2);
        assertThat(resultado.reimpresa()).isTrue();
        assertThat(despachos.get()).isEqualTo(1);
        assertThatThrownBy(() -> servicio.reimprimirComanda(0, 2, "Caja"))
                .isInstanceOf(ExcepcionApi.class)
                .extracting(ex -> ((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.VALIDACION);
        assertThatThrownBy(() -> servicio.reimprimirComanda(41, 2, " "))
                .isInstanceOf(ExcepcionApi.class)
                .extracting(ex -> ((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.NO_AUTORIZADO);
    }

    @Test
    void reenviarDespachaSoloCuandoCreaMarchaNueva() {
        AtomicInteger despachos = new AtomicInteger();
        var repo = repoReimpresionReenvio(sec -> null, sec -> resultadoMarcha(3, false));
        var servicio = new ServicioPedidosBackend(repo, (s, r, a) -> despachos.incrementAndGet());

        var creado = servicio.reenviarComanda(41, 2, "Caja");

        assertThat(creado.secuenciaOrigen()).isEqualTo(2);
        assertThat(creado.secuenciaNueva()).isEqualTo(3);
        assertThat(creado.repetida()).isFalse();
        assertThat(despachos.get()).isEqualTo(1);
    }

    @Test
    void reenviarRepetidoNoVuelveAImprimirNiDuplicaEnCocina() {
        AtomicInteger despachos = new AtomicInteger();
        var repo = repoReimpresionReenvio(sec -> null, sec -> resultadoMarcha(3, true));
        var servicio = new ServicioPedidosBackend(repo, (s, r, a) -> despachos.incrementAndGet());

        var repetido = servicio.reenviarComanda(41, 2, "Caja");

        assertThat(repetido.secuenciaNueva()).isEqualTo(3);
        assertThat(repetido.repetida()).isTrue();
        assertThat(despachos.get()).isZero();
        assertThatThrownBy(() -> servicio.reenviarComanda(41, 0, "Caja"))
                .isInstanceOf(ExcepcionApi.class)
                .extracting(ex -> ((ExcepcionApi) ex).getCodigo()).isEqualTo(CodigoErrorApi.VALIDACION);
    }
}
