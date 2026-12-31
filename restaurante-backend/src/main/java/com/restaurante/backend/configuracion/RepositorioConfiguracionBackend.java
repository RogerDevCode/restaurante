package com.restaurante.backend.configuracion;

import com.restaurante.shared.dto.ConfiguracionOperativaDto;
import com.restaurante.shared.dto.EmpresaConfigDto;
import com.restaurante.shared.dto.ResultadoTasaCambioDto;
import com.restaurante.shared.dto.SolicitudActualizarConfiguracionDto;
import com.restaurante.shared.dto.SolicitudActualizarEmpresaDto;
import com.restaurante.shared.dto.SolicitudActualizarTasaDto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;

/** Contrato de persistencia para empresa, parámetros operativos y actualización atómica de tasa. */
public interface RepositorioConfiguracionBackend {

    record TasaCambioCruda(
            BigDecimal tasaDolar,
            Instant actualizadoEn,
            int pedidosAbiertosAfectados,
            boolean tasaSecundariaActiva) {
        public TasaCambioCruda(BigDecimal tasaDolar, Instant actualizadoEn, int pedidosAbiertosAfectados) {
            this(tasaDolar, actualizadoEn, pedidosAbiertosAfectados, false);
        }
    }

    Optional<EmpresaConfigDto> consultarEmpresa();

    EmpresaConfigDto actualizarEmpresa(SolicitudActualizarEmpresaDto solicitud);

    void actualizarLogoPath(String logoPath);

    ConfiguracionOperativaDto consultarConfiguracionOperativa();

    ConfiguracionOperativaDto actualizarConfiguracionOperativa(SolicitudActualizarConfiguracionDto solicitud);

    TasaCambioCruda consultarTasaCambioCruda();

    default TasaCambioCruda consultarTasaCambioCruda(java.time.LocalDate hoy) {
        return consultarTasaCambioCruda();
    }

    ResultadoTasaCambioDto actualizarTasaYRecalcularPendientes(SolicitudActualizarTasaDto solicitud, String actor);

    default com.restaurante.shared.dto.TasaSecundariaDto consultarTasaSecundaria() {
        return com.restaurante.shared.dto.TasaSecundariaDto.noConfigurada();
    }

    default com.restaurante.shared.dto.TasaSecundariaDto consultarTasaSecundaria(java.time.LocalDate hoy) {
        return consultarTasaSecundaria();
    }

    default com.restaurante.shared.dto.TasaSecundariaDto guardarTasaSecundaria(BigDecimal tasa) {
        return com.restaurante.shared.dto.TasaSecundariaDto.activa(tasa);
    }

    default com.restaurante.shared.dto.TasaSecundariaDto guardarTasaSecundaria(
            BigDecimal tasa, String actor, java.time.LocalDate hoy) {
        return guardarTasaSecundaria(tasa);
    }

    default com.restaurante.shared.dto.TasaSecundariaDto eliminarTasaSecundaria() {
        return com.restaurante.shared.dto.TasaSecundariaDto.noConfigurada();
    }

    default com.restaurante.shared.dto.TasaSecundariaDto cambiarModoTasa(
            boolean activarTasaSecundaria, String actor, java.time.LocalDate hoy) {
        return consultarTasaSecundaria(hoy);
    }

    default boolean revertirATasaPrincipalSiActiva(String actor, String motivo) {
        return false;
    }
}
