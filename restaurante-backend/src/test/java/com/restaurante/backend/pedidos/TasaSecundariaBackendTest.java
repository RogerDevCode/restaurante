package com.restaurante.backend.pedidos;

import com.restaurante.backend.auth.ServicioAutorizacionSupervisor;
import com.restaurante.backend.configuracion.RepositorioConfiguracionBackend;
import com.restaurante.backend.configuracion.ServicioConfiguracionBackend;
import com.restaurante.shared.dto.DetalleFacturaFiscalDto;
import com.restaurante.shared.dto.FacturaFiscalDto;
import com.restaurante.shared.dto.PagoCobroDto;
import com.restaurante.shared.dto.ResultadoCobroDto;
import com.restaurante.shared.dto.SolicitudCobroDto;
import com.restaurante.shared.dto.TasaSecundariaDto;
import com.restaurante.shared.dto.UsuarioSesionDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import com.restaurante.shared.seguridad.AccionesSupervisables;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

/**
 * Pruebas unitarias de tasa secundaria en backend:
 * CRUD en ServicioConfiguracionBackend y exigencia de X-Supervisor-Token en cobro con tasa secundaria.
 */
class TasaSecundariaBackendTest {

    @Test
    void crudTasaSecundariaEnServicioConfiguracionFuncionaSinExponerClaveOperativa() {
        AtomicReference<BigDecimal> estado = new AtomicReference<>();
        RepositorioConfiguracionBackend repo = Mockito.mock(RepositorioConfiguracionBackend.class);
        when(repo.consultarTasaSecundaria()).thenAnswer(i -> estado.get() == null
                ? TasaSecundariaDto.noConfigurada() : TasaSecundariaDto.activa(estado.get()));
        when(repo.guardarTasaSecundaria(any())).thenAnswer(i -> {
            BigDecimal t = i.getArgument(0);
            estado.set(t);
            return TasaSecundariaDto.activa(t);
        });
        when(repo.eliminarTasaSecundaria()).thenAnswer(i -> {
            estado.set(null);
            return TasaSecundariaDto.noConfigurada();
        });

        ServicioConfiguracionBackend srv = new ServicioConfiguracionBackend(repo, Clock.systemUTC());
        assertThat(srv.consultarTasaSecundaria().configurada()).isFalse();

        TasaSecundariaDto guardada = srv.guardarTasaSecundaria(new BigDecimal("54.25"));
        assertThat(guardada.configurada()).isTrue();
        assertThat(guardada.tasa()).isEqualByComparingTo("54.2500");
        assertThat(srv.consultarTasaSecundaria().tasa()).isEqualByComparingTo("54.2500");

        TasaSecundariaDto eliminada = srv.eliminarTasaSecundaria();
        assertThat(eliminada.configurada()).isFalse();
        assertThat(srv.consultarTasaSecundaria().configurada()).isFalse();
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
