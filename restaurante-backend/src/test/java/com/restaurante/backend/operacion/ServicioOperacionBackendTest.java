package com.restaurante.backend.operacion;

import com.restaurante.shared.dto.ItemInventarioDto;
import com.restaurante.shared.dto.LibroVentasDto;
import com.restaurante.shared.dto.MatrizPermisosRolDto;
import com.restaurante.shared.dto.MovimientoInventarioDto;
import com.restaurante.shared.dto.RegistroLibroVentaDto;
import com.restaurante.shared.dto.SolicitudCambiarContrasenaDto;
import com.restaurante.shared.dto.SolicitudCrearUsuarioDto;
import com.restaurante.shared.dto.SolicitudDespachoCocinaDto;
import com.restaurante.shared.dto.SolicitudMovimientoInventarioDto;
import com.restaurante.shared.dto.UsuarioResumenDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import com.restaurante.shared.seguridad.CatalogoRolesPermisos;
import com.restaurante.shared.seguridad.CodificadorContrasenaPbkdf2;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ServicioOperacionBackendTest {

    @Mock
    private RepositorioOperacionBackend repositorio;

    private final CodificadorContrasenaPbkdf2 codificador = new CodificadorContrasenaPbkdf2();
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-06T12:00:00Z"), ZoneOffset.UTC);

    @Test
    void creaUsuarioYRechazaCorreoDuplicado() {
        ServicioOperacionBackend servicio = new ServicioOperacionBackend(repositorio, codificador, clock);
        when(repositorio.existeCorreoUsuario("nuevo@restaurante.com")).thenReturn(false);
        when(repositorio.crearUsuario(eq("Nuevo"), eq("nuevo@restaurante.com"), anyString(), eq("Cajero")))
                .thenReturn(15);

        UsuarioResumenDto creado = servicio.crearUsuario(
                new SolicitudCrearUsuarioDto("Nuevo", "nuevo@restaurante.com", "Clave1234", "Cajero"));
        assertThat(creado.id()).isEqualTo(15);
        assertThat(creado.activo()).isTrue();

        when(repositorio.existeCorreoUsuario("dup@restaurante.com")).thenReturn(true);
        assertThatThrownBy(() -> servicio.crearUsuario(
                new SolicitudCrearUsuarioDto("Dup", "dup@restaurante.com", "Clave1234", "Cajero")))
                .isInstanceOf(ExcepcionApi.class)
                .extracting(ex -> ((ExcepcionApi) ex).getCodigo())
                .isEqualTo(CodigoErrorApi.CONFLICTO);
    }

    @Test
    void protegeAdministradorPrimarioYAutoDesactivacion() {
        ServicioOperacionBackend servicio = new ServicioOperacionBackend(repositorio, codificador, clock);

        assertThatThrownBy(() -> servicio.cambiarEstadoUsuario(5, 5, false))
                .isInstanceOf(ExcepcionApi.class)
                .extracting(ex -> ((ExcepcionApi) ex).getCodigo())
                .isEqualTo(CodigoErrorApi.CONFLICTO);

        when(repositorio.esAdministradorPrimario(1)).thenReturn(true);
        assertThatThrownBy(() -> servicio.eliminarUsuario(1, 2))
                .isInstanceOf(ExcepcionApi.class)
                .extracting(ex -> ((ExcepcionApi) ex).getCodigo())
                .isEqualTo(CodigoErrorApi.CONFLICTO);

        when(repositorio.cambiarContrasenaUsuario(eq(99), anyString())).thenReturn(false);
        assertThatThrownBy(() -> servicio.cambiarContrasena(99, new SolicitudCambiarContrasenaDto("Clave1234")))
                .isInstanceOf(ExcepcionApi.class)
                .extracting(ex -> ((ExcepcionApi) ex).getCodigo())
                .isEqualTo(CodigoErrorApi.NO_ENCONTRADO);
    }

    @Test
    void rechazaPermisoExclusivoAdminEnOtroRolYGuardaMatrizValida() {
        ServicioOperacionBackend servicio = new ServicioOperacionBackend(repositorio, codificador, clock);
        Map<String, Boolean> invalida = new LinkedHashMap<>();
        for (CatalogoRolesPermisos.AccionDefinida a : CatalogoRolesPermisos.acciones()) {
            invalida.put(a.nombre(), "GESTIONAR_USUARIOS".equals(a.nombre()));
        }

        assertThatThrownBy(() -> servicio.guardarPermisosRol("Cajero", new MatrizPermisosRolDto("Cajero", invalida)))
                .isInstanceOf(ExcepcionApi.class);

        Map<String, Boolean> valida = new LinkedHashMap<>();
        for (CatalogoRolesPermisos.AccionDefinida a : CatalogoRolesPermisos.acciones()) {
            valida.put(a.nombre(), "COBRAR_PEDIDOS".equals(a.nombre()));
        }
        MatrizPermisosRolDto guardada = servicio.guardarPermisosRol("Cajero", new MatrizPermisosRolDto("Cajero", valida));
        assertThat(guardada.permisos()).containsEntry("COBRAR_PEDIDOS", true);
        verify(repositorio).guardarPermisosRol(anyMap());
    }

    @Test
    void calculaResumenSeniatYSaltosCorrelativoEnLibroVentas() {
        ServicioOperacionBackend servicio = new ServicioOperacionBackend(repositorio, codificador, clock);
        RegistroLibroVentaDto r1 = new RegistroLibroVentaDto(1, "2026-12-01", "V-1", "Uno", "00000001", "00-1",
                "", "", "", "01-REG", new BigDecimal("116.00"), BigDecimal.ZERO, new BigDecimal("100.00"),
                new BigDecimal("16.00"), new BigDecimal("16.00"),
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO, "", new BigDecimal("3.00"));
        RegistroLibroVentaDto r3 = new RegistroLibroVentaDto(2, "2026-12-02", "V-2", "Dos", "00000003", "00-3",
                "", "NC-3", "00000003", "03-ANU", BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                new BigDecimal("16.00"), BigDecimal.ZERO,
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO, "", BigDecimal.ZERO);

        when(repositorio.consultarLibroVentas(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 15)))
                .thenReturn(List.of(r1, r3));

        LibroVentasDto libro = servicio.consultarLibroVentas(2026, 12, "PRIMERA_QUINCENA");
        assertThat(libro.resumen().totalOperaciones()).isEqualTo(2);
        assertThat(libro.resumen().totalFacturasEmitidas()).isEqualTo(1);
        assertThat(libro.resumen().totalFacturasAnuladas()).isEqualTo(1);
        assertThat(libro.resumen().totalVentasConIvaBs()).isEqualByComparingTo("116.00");
        assertThat(libro.resumen().totalIgtfPercibidoBs()).isEqualByComparingTo("3.00");
        assertThat(libro.saltosCorrelativo()).containsExactly(2);
    }

    @Test
    void coordinaDespachoEnCocinaKds() {
        ServicioOperacionBackend servicio = new ServicioOperacionBackend(repositorio, codificador, clock);
        when(repositorio.listarComandasPendientesCocina()).thenReturn(List.of(
                new RepositorioOperacionBackend.ComandaCocinaRow(
                        10, 4, "MESA", "Salon", "Carlos", 12,
                        List.of(new com.restaurante.shared.dto.ItemCocinaDto(101, "Pizza", 1, "", false)))
        ));

        var estadoInicial = servicio.obtenerEstadoCocina(true);
        assertThat(estadoInicial.totalActivas()).isEqualTo(1);
        assertThat(estadoInicial.comandas().get(0).urgencia()).isEqualTo("ADVERTENCIA");

        servicio.despacharCocina(new SolicitudDespachoCocinaDto("ITEM", 0, 101));
        servicio.despacharCocina(new SolicitudDespachoCocinaDto("COMANDA", 10, 0));

        var estadoDespachado = servicio.obtenerEstadoCocina(true);
        assertThat(estadoDespachado.totalActivas()).isZero();
        assertThat(estadoDespachado.comandas().get(0).despachada()).isTrue();
        assertThat(estadoDespachado.comandas().get(0).items().get(0).listo()).isTrue();
    }

    @Test
    void delegaYValidaConsultasYMovimientosDeInventario() {
        ServicioOperacionBackend servicio = new ServicioOperacionBackend(repositorio, codificador, clock);
        when(repositorio.listarInventario()).thenReturn(List.of(
                new ItemInventarioDto(5, "Coca Cola", "Bebidas", 3, 6, true, false)));
        var sol = new SolicitudMovimientoInventarioDto(5, "ENTRADA", 10, "Compra");
        var mov = new MovimientoInventarioDto(1L, 5, "Coca Cola", "ENTRADA", 10, 3, 13, null, "Compra", "admin", "2026-12-09 12:00:00");
        when(repositorio.registrarMovimientoInventario(sol, "admin")).thenReturn(mov);
        when(repositorio.listarMovimientosInventario(5, 100)).thenReturn(List.of(mov));

        assertThat(servicio.listarInventario()).hasSize(1);
        assertThat(servicio.registrarMovimientoInventario(sol, "admin").stockNuevo()).isEqualTo(13);
        assertThat(servicio.listarMovimientosInventario(5, 0)).hasSize(1);

        assertThatThrownBy(() -> servicio.registrarMovimientoInventario(null, "admin"))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> servicio.listarMovimientosInventario(0, 50))
                .isInstanceOf(ExcepcionApi.class);
    }
}
