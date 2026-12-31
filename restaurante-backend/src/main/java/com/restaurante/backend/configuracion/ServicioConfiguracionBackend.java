package com.restaurante.backend.configuracion;

import com.restaurante.backend.eventos.BusEventos;
import com.restaurante.backend.eventos.TopicosEventos;
import com.restaurante.shared.config.CatalogoConfiguracionOperativa;
import com.restaurante.shared.dto.ConfiguracionOperativaDto;
import com.restaurante.shared.dto.EmpresaConfigDto;
import com.restaurante.shared.dto.IndicacionesCocinaDto;
import com.restaurante.shared.dto.EstadoTasaCambioDto;
import com.restaurante.shared.dto.ResultadoTasaCambioDto;
import com.restaurante.shared.dto.SolicitudActualizarConfiguracionDto;
import com.restaurante.shared.dto.SolicitudActualizarEmpresaDto;
import com.restaurante.shared.dto.SolicitudActualizarTasaDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Servicio de dominio para empresa, configuración operativa filtrada sin secretos y tasa oficial.
 */
public final class ServicioConfiguracionBackend {

    private final RepositorioConfiguracionBackend repositorio;
    private final Clock clock;
    private final ZoneId zoneId;
    private BusEventos busEventos;
    private volatile com.restaurante.backend.auth.ServicioAutorizacionSupervisor servicioSupervisor;

    public ServicioConfiguracionBackend conBusEventos(BusEventos busEventos) {
        this.busEventos = busEventos;
        return this;
    }

    public ServicioConfiguracionBackend conAutorizacionSupervisor(
            com.restaurante.backend.auth.ServicioAutorizacionSupervisor servicioSupervisor) {
        this.servicioSupervisor = servicioSupervisor;
        return this;
    }

    public void validarAccesoTasaSecundaria(
            com.restaurante.shared.dto.UsuarioSesionDto sesion, String tokenSupervisor) {
        if (sesion == null) {
            throw new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO, "Sesión requerida.");
        }
        boolean autorizadoDirecto = com.restaurante.shared.seguridad.CatalogoRolesPermisos.ROL_ADMINISTRADOR.equals(sesion.rol())
                || (sesion.permisos() != null && sesion.permisos().contains("EDITAR_CONFIGURACION"));
        if (autorizadoDirecto) {
            return;
        }
        com.restaurante.backend.auth.ServicioAutorizacionSupervisor sup = this.servicioSupervisor;
        if (sup == null || tokenSupervisor == null || tokenSupervisor.isBlank()) {
            throw new ExcepcionApi(CodigoErrorApi.PROHIBIDO,
                    "Se requiere rol Administrador o autorización de supervisor para gestionar la Tasa 2.");
        }
        sup.verificarSinConsumir(
                tokenSupervisor.trim(),
                sesion.id(),
                com.restaurante.shared.seguridad.AccionesSupervisables.APLICAR_TASA_SECUNDARIA,
                1);
    }

    private void publicarConfiguracion() {
        if (busEventos != null) {
            busEventos.publicar(TopicosEventos.CONFIGURACION);
        }
    }

    public ServicioConfiguracionBackend(RepositorioConfiguracionBackend repositorio, Clock clock) {
        this(repositorio, clock, ZoneId.systemDefault());
    }

    public ServicioConfiguracionBackend(RepositorioConfiguracionBackend repositorio, Clock clock, ZoneId zoneId) {
        this.repositorio = Objects.requireNonNull(repositorio, "repositorio es obligatorio");
        this.clock = Objects.requireNonNull(clock, "clock es obligatorio");
        this.zoneId = Objects.requireNonNull(zoneId, "zoneId es obligatorio");
    }

    public EmpresaConfigDto consultarEmpresa() {
        return repositorio.consultarEmpresa()
                .orElseThrow(() -> new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO,
                        "No existe la configuración de la empresa."));
    }

    public EmpresaConfigDto actualizarEmpresa(SolicitudActualizarEmpresaDto solicitud) {
        Objects.requireNonNull(solicitud, "solicitud es obligatoria");
        EmpresaConfigDto actualizada = repositorio.actualizarEmpresa(solicitud);
        publicarConfiguracion();
        return actualizada;
    }

    public void actualizarLogoPath(String logoPath) {
        repositorio.actualizarLogoPath(logoPath);
        publicarConfiguracion();
    }

    public ConfiguracionOperativaDto consultarConfiguracionOperativa() {
        ConfiguracionOperativaDto cruda = repositorio.consultarConfiguracionOperativa();
        return aislarClavesVisibles(cruda);
    }

    public IndicacionesCocinaDto obtenerIndicacionesCocina() {
        String valorCrudo = repositorio.consultarConfiguracionOperativa().valores()
                .get(CatalogoConfiguracionOperativa.INDICACIONES_COCINA);
        return new IndicacionesCocinaDto(
                CatalogoConfiguracionOperativa.indicacionesCocinaComoLista(valorCrudo));
    }

    public ConfiguracionOperativaDto actualizarConfiguracionOperativa(SolicitudActualizarConfiguracionDto solicitud) {
        Objects.requireNonNull(solicitud, "solicitud es obligatoria");
        ConfiguracionOperativaDto actualizada = repositorio.actualizarConfiguracionOperativa(solicitud);
        publicarConfiguracion();
        return aislarClavesVisibles(actualizada);
    }

    public EstadoTasaCambioDto consultarEstadoTasaCambio() {
        LocalDate hoy = LocalDate.ofInstant(clock.instant(), zoneId);
        RepositorioConfiguracionBackend.TasaCambioCruda cruda = repositorio.consultarTasaCambioCruda(hoy);
        if (cruda == null) {
            cruda = repositorio.consultarTasaCambioCruda();
        }
        boolean desactualizada = esTasaDesactualizada(cruda.actualizadoEn());
        return new EstadoTasaCambioDto(
                cruda.tasaDolar(),
                cruda.actualizadoEn(),
                desactualizada,
                cruda.pedidosAbiertosAfectados(),
                cruda.tasaSecundariaActiva()
        );
    }

    public ResultadoTasaCambioDto actualizarTasa(SolicitudActualizarTasaDto solicitud, String actor) {
        Objects.requireNonNull(solicitud, "solicitud es obligatoria");
        String actorNormalizado = (actor == null || actor.isBlank()) ? "Sistema" : actor.trim();
        ResultadoTasaCambioDto resultado = repositorio.actualizarTasaYRecalcularPendientes(solicitud, actorNormalizado);
        publicarConfiguracion();
        if (busEventos != null) {
            busEventos.publicar(TopicosEventos.PEDIDOS);
        }
        return resultado;
    }

    public com.restaurante.shared.dto.TasaSecundariaDto consultarTasaSecundaria() {
        LocalDate hoy = LocalDate.ofInstant(clock.instant(), zoneId);
        return repositorio.consultarTasaSecundaria(hoy);
    }

    public com.restaurante.shared.dto.TasaSecundariaDto guardarTasaSecundaria(java.math.BigDecimal tasa) {
        return guardarTasaSecundaria(tasa, "Sistema");
    }

    public com.restaurante.shared.dto.TasaSecundariaDto guardarTasaSecundaria(
            java.math.BigDecimal tasa, String actor) {
        com.restaurante.shared.dto.TasaSecundariaDto normalizada =
                com.restaurante.shared.dto.TasaSecundariaDto.activa(tasa);
        LocalDate hoy = LocalDate.ofInstant(clock.instant(), zoneId);
        String actorNorm = (actor == null || actor.isBlank()) ? "Sistema" : actor.trim();
        com.restaurante.shared.dto.TasaSecundariaDto res =
                repositorio.guardarTasaSecundaria(normalizada.tasa(), actorNorm, hoy);
        if (res.tasaSecundariaActiva()) {
            publicarConfiguracion();
            if (busEventos != null) {
                busEventos.publicar(TopicosEventos.PEDIDOS);
            }
        }
        return res;
    }

    public com.restaurante.shared.dto.TasaSecundariaDto eliminarTasaSecundaria() {
        return repositorio.eliminarTasaSecundaria();
    }

    public com.restaurante.shared.dto.TasaSecundariaDto cambiarModoTasa(
            boolean activarTasaSecundaria, String actor) {
        LocalDate hoy = LocalDate.ofInstant(clock.instant(), zoneId);
        String actorNorm = (actor == null || actor.isBlank()) ? "Sistema" : actor.trim();
        com.restaurante.shared.dto.TasaSecundariaDto res =
                repositorio.cambiarModoTasa(activarTasaSecundaria, actorNorm, hoy);
        publicarConfiguracion();
        if (busEventos != null) {
            busEventos.publicar(TopicosEventos.PEDIDOS);
        }
        return res;
    }

    boolean esTasaDesactualizada(Instant actualizadoEn) {
        if (actualizadoEn == null) {
            return true;
        }
        LocalDate fechaTasa = LocalDate.ofInstant(actualizadoEn, zoneId);
        LocalDate hoy = LocalDate.ofInstant(clock.instant(), zoneId);
        return fechaTasa.isBefore(hoy);
    }

    private static ConfiguracionOperativaDto aislarClavesVisibles(ConfiguracionOperativaDto origen) {
        Map<String, String> valoresVisibles = CatalogoConfiguracionOperativa.filtrarClavesVisibles(origen.valores());
        Map<String, Instant> fechasVisibles = new LinkedHashMap<>();
        for (Map.Entry<String, Instant> entry : origen.actualizadoEn().entrySet()) {
            if (CatalogoConfiguracionOperativa.esClaveVisible(entry.getKey()) && entry.getValue() != null) {
                fechasVisibles.put(entry.getKey().trim(), entry.getValue());
            }
        }
        return new ConfiguracionOperativaDto(valoresVisibles, fechasVisibles);
    }
}
