package com.restaurante.backend.pedidos;

import com.restaurante.backend.auth.ServicioAutorizacionSupervisor;
import com.restaurante.backend.configuracion.RepositorioConfiguracionBackend;
import com.restaurante.backend.configuracion.ServicioConfiguracionBackend;
import com.restaurante.backend.eventos.BusEventos;
import com.restaurante.backend.eventos.TopicosEventos;
import com.restaurante.shared.dto.DetalleFacturaFiscalDto;
import com.restaurante.shared.dto.EstadoTasaCambioDto;
import com.restaurante.shared.dto.FacturaFiscalDto;
import com.restaurante.shared.dto.PagoCobroDto;
import com.restaurante.shared.dto.ResultadoCobroDto;
import com.restaurante.shared.dto.SolicitudCobroDto;
import com.restaurante.shared.dto.TasaSecundariaDto;
import com.restaurante.shared.dto.UsuarioSesionDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import com.restaurante.shared.seguridad.AccionesSupervisables;
import com.restaurante.shared.seguridad.CatalogoRolesPermisos;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Pruebas unitarias de tasa secundaria y switch global T1 <-> T2 en backend.
 */
class TasaSecundariaBackendTest {

    @Test
    void crudYSwitchGlobalT1T2PublicaEventosYPropagaEstadoTasa() {
        AtomicReference<BigDecimal> t1 = new AtomicReference<>(new BigDecimal("50.0000"));
        AtomicReference<BigDecimal> t2 = new AtomicReference<>();
        AtomicBoolean t2Activa = new AtomicBoolean(false);
        LocalDate hoy = LocalDate.of(2026, 12, 31);
        Clock clockFijo = Clock.fixed(hoy.atTime(10, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC);

        RepositorioConfiguracionBackend repo = Mockito.mock(RepositorioConfiguracionBackend.class);
        when(repo.consultarTasaSecundaria(any())).thenAnswer(i -> TasaSecundariaDto.estado(
                t2.get(), t1.get(), t2Activa.get() ? t2.get() : t1.get(),
                t2Activa.get(), t2Activa.get() ? hoy.toString() : null, 0));
        when(repo.guardarTasaSecundaria(any(), anyString(), any())).thenAnswer(i -> {
            BigDecimal nueva = i.getArgument(0);
            t2.set(nueva);
            return TasaSecundariaDto.estado(
                    nueva, t1.get(), t2Activa.get() ? nueva : t1.get(),
                    t2Activa.get(), t2Activa.get() ? hoy.toString() : null, t2Activa.get() ? 2 : 0);
        });
        when(repo.eliminarTasaSecundaria()).thenAnswer(i -> {
            if (t2Activa.get()) {
                throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "Cambie primero a Tasa 1.");
            }
            t2.set(null);
            return TasaSecundariaDto.estado(null, t1.get(), t1.get(), false, null, 0);
        });
        when(repo.cambiarModoTasa(anyBoolean(), anyString(), any())).thenAnswer(i -> {
            boolean act = i.getArgument(0);
            t2Activa.set(act);
            return TasaSecundariaDto.estado(
                    t2.get(), t1.get(), act ? t2.get() : t1.get(),
                    act, act ? hoy.toString() : null, 3);
        });
        when(repo.consultarTasaCambioCruda(any())).thenAnswer(i ->
                new RepositorioConfiguracionBackend.TasaCambioCruda(
                        t2Activa.get() ? t2.get() : t1.get(), Instant.now(clockFijo), 3, t2Activa.get()));

        BusEventos bus = Mockito.mock(BusEventos.class);
        ServicioConfiguracionBackend srv = new ServicioConfiguracionBackend(repo, clockFijo, ZoneOffset.UTC)
                .conBusEventos(bus);

        assertThat(srv.consultarTasaSecundaria().configurada()).isFalse();

        TasaSecundariaDto guardada = srv.guardarTasaSecundaria(new BigDecimal("54.25"), "Admin");
        assertThat(guardada.configurada()).isTrue();
        assertThat(guardada.tasa()).isEqualByComparingTo("54.2500");
        assertThat(guardada.tasaSecundariaActiva()).isFalse();

        // Activar switch global a Tasa 2
        TasaSecundariaDto enT2 = srv.cambiarModoTasa(true, "Admin");
        assertThat(enT2.tasaSecundariaActiva()).isTrue();
        assertThat(enT2.tasaVigente()).isEqualByComparingTo("54.2500");
        assertThat(enT2.pedidosRecalculados()).isEqualTo(3);
        verify(bus).publicar(TopicosEventos.CONFIGURACION);
        verify(bus).publicar(TopicosEventos.PEDIDOS);

        EstadoTasaCambioDto estadoBarra = srv.consultarEstadoTasaCambio();
        assertThat(estadoBarra.tasaDolar()).isEqualByComparingTo("54.2500");
        assertThat(estadoBarra.tasaSecundariaActiva()).isTrue();

        // No permite eliminar T2 mientras está activa
        assertThatThrownBy(srv::eliminarTasaSecundaria)
                .isInstanceOf(ExcepcionApi.class)
                .hasMessageContaining("Tasa 1");

        // Volver a Tasa 1 y luego eliminar T2
        TasaSecundariaDto enT1 = srv.cambiarModoTasa(false, "Admin");
        assertThat(enT1.tasaSecundariaActiva()).isFalse();
        assertThat(enT1.tasaVigente()).isEqualByComparingTo("50.0000");

        TasaSecundariaDto eliminada = srv.eliminarTasaSecundaria();
        assertThat(eliminada.configurada()).isFalse();
    }

    @Test
    void validarAccesoTasaSecundariaPermiteAdminDirectoYExigeSupervisorParaCajero() {
        RepositorioConfiguracionBackend repo = Mockito.mock(RepositorioConfiguracionBackend.class);
        ServicioAutorizacionSupervisor sup = Mockito.mock(ServicioAutorizacionSupervisor.class);
        when(sup.verificarSinConsumir(eq("tok-ok"), eq(2), eq(AccionesSupervisables.APLICAR_TASA_SECUNDARIA), eq(1)))
                .thenReturn(new ServicioAutorizacionSupervisor.AutorizacionSupervisorVerificada(
                        1, "Admin", "Administrador", AccionesSupervisables.APLICAR_TASA_SECUNDARIA, 1, "Switch T2"));

        ServicioConfiguracionBackend srv = new ServicioConfiguracionBackend(repo, Clock.systemUTC())
                .conAutorizacionSupervisor(sup);

        UsuarioSesionDto admin = new UsuarioSesionDto(1, "Admin", "a@r.l",
                CatalogoRolesPermisos.ROL_ADMINISTRADOR, "CAJA-1", Set.of("EDITAR_CONFIGURACION"));
        UsuarioSesionDto cajero = new UsuarioSesionDto(2, "Cajero", "c@r.l",
                "Cajero", "CAJA-1", Set.of("COBRAR_PEDIDOS"));

        // Admin entra directo sin token
        srv.validarAccesoTasaSecundaria(admin, null);

        // Cajero sin token -> 403
        assertThatThrownBy(() -> srv.validarAccesoTasaSecundaria(cajero, null))
                .isInstanceOf(ExcepcionApi.class)
                .hasMessageContaining("supervisor");

        // Cajero con token válido -> autorizado
        srv.validarAccesoTasaSecundaria(cajero, "tok-ok");
        verify(sup).verificarSinConsumir("tok-ok", 2, AccionesSupervisables.APLICAR_TASA_SECUNDARIA, 1);
    }

    @Test
    void cobrarConTasaSecundariaExigeTokenSupervisorYRechazaCombinarConCortesia() {
        ServicioAutorizacionSupervisor supSrv = Mockito.mock(ServicioAutorizacionSupervisor.class);
        when(supSrv.consumirUnUso(eq("tok-ok"), eq(2), eq(AccionesSupervisables.APLICAR_TASA_SECUNDARIA), eq(77)))
                .thenReturn(new ServicioAutorizacionSupervisor.AutorizacionSupervisorVerificada(
                        1, "Carlos Admin", "Administrador",
                        AccionesSupervisables.APLICAR_TASA_SECUNDARIA, 77, "Tasa especial"));
        when(supSrv.consumirUnUso(eq(null), anyInt(), eq(AccionesSupervisables.APLICAR_TASA_SECUNDARIA), eq(77)))
                .thenThrow(new ExcepcionApi(CodigoErrorApi.PROHIBIDO, "Se requiere autorización de supervisor."));

        AtomicReference<String> motivoRecibido = new AtomicReference<>();
        RepositorioPedidosBackend repo = Mockito.mock(RepositorioPedidosBackend.class);
        when(repo.cobrar(eq(77), any(), anyString(), anyString(), any())).thenAnswer(inv -> {
            SolicitudCobroDto sol = inv.getArgument(1);
            RepositorioPedidosBackend.AutorizadorOperacion aut = inv.getArgument(4);
            if (aut != null) {
                motivoRecibido.set(aut.autorizarYFormatearMotivo());
            }
            var det = new DetalleFacturaFiscalDto("Plato", 1, new BigDecimal("10.00"), "USD",
                    false, false, BigDecimal.ZERO, BigDecimal.ZERO, new BigDecimal("542.50"),
                    BigDecimal.ZERO, new BigDecimal("542.50"));
            var fac = new FacturaFiscalDto("FAC-77", null, "2026-12-30T22:00:00",
                    sol.clienteNombre(), sol.clienteDocumento(),
                    new BigDecimal("542.50"), BigDecimal.ZERO, new BigDecimal("542.50"),
                    sol.tasaSecundariaAplicada(), BigDecimal.ZERO, sol.pagos(), List.of(det));
            return new ResultadoCobroDto(77, 1, false, fac);
        });

        ServicioPedidosBackend srv = new ServicioPedidosBackend(repo).conAutorizacionSupervisor(supSrv);
        UsuarioSesionDto cajero = new UsuarioSesionDto(2, "Pedro Cajero", "cajero@rest.local", "Cajero",
                "CAJA-1", Set.of("COBRAR_PEDIDOS"));

        PagoCobroDto pagoBs = new PagoCobroDto("EFECTIVO_BS", "VES",
                new BigDecimal("542.50"), new BigDecimal("542.50"), BigDecimal.ZERO, null, 0);
        SolicitudCobroDto solSec = new SolicitudCobroDto(1, "Cliente", "V-1", List.of(pagoBs), "", new BigDecimal("54.25"));

        // Sin token supervisor -> 403
        assertThatThrownBy(() -> srv.cobrarConSupervision(77, solSec, UUID.randomUUID().toString(), cajero, "Pedro Cajero", null))
                .isInstanceOf(ExcepcionApi.class)
                .hasMessageContaining("supervisor");

        // Con token supervisor válido -> cobra con tasa secundaria 54.2500 y registra motivo de auditoría
        ResultadoCobroDto res = srv.cobrarConSupervision(77, solSec, UUID.randomUUID().toString(), cajero, "Pedro Cajero", "tok-ok");
        assertThat(res.factura().tasaCambio()).isEqualByComparingTo("54.2500");
        assertThat(motivoRecibido.get()).contains("TASA_SECUNDARIA").contains("Carlos Admin");

        // No permite combinar cortesía + tasa secundaria
        SolicitudCobroDto cortesiaYTasa = new SolicitudCobroDto(1, "Cliente", "V-1",
                List.of(new PagoCobroDto("CORTESIA", "USD", BigDecimal.TEN, BigDecimal.TEN, BigDecimal.ZERO, null, 0)),
                "Cortesía", new BigDecimal("54.25"));
        assertThatThrownBy(() -> srv.cobrarConSupervision(77, cortesiaYTasa, UUID.randomUUID().toString(), cajero, "Pedro Cajero", "tok-ok"))
                .isInstanceOf(ExcepcionApi.class)
                .hasMessageContaining("cortesía");
    }
}
