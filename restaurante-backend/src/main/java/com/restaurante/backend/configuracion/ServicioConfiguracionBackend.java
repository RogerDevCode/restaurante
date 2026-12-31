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

    public ServicioConfiguracionBackend conBusEventos(BusEventos busEventos) {
        this.busEventos = busEventos;
        return this;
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
        RepositorioConfiguracionBackend.TasaCambioCruda cruda = repositorio.consultarTasaCambioCruda();
        boolean desactualizada = esTasaDesactualizada(cruda.actualizadoEn());
        return new EstadoTasaCambioDto(
                cruda.tasaDolar(),
                cruda.actualizadoEn(),
                desactualizada,
                cruda.pedidosAbiertosAfectados()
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
        return repositorio.consultarTasaSecundaria();
    }

    public com.restaurante.shared.dto.TasaSecundariaDto guardarTasaSecundaria(java.math.BigDecimal tasa) {
        com.restaurante.shared.dto.TasaSecundariaDto normalizada =
                com.restaurante.shared.dto.TasaSecundariaDto.activa(tasa);
        return repositorio.guardarTasaSecundaria(normalizada.tasa());
    }

    public com.restaurante.shared.dto.TasaSecundariaDto eliminarTasaSecundaria() {
        return repositorio.eliminarTasaSecundaria();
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
