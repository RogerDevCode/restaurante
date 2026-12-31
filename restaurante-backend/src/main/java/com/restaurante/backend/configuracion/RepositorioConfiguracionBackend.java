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

    record TasaCambioCruda(BigDecimal tasaDolar, Instant actualizadoEn, int pedidosAbiertosAfectados) {
    }

    Optional<EmpresaConfigDto> consultarEmpresa();

    EmpresaConfigDto actualizarEmpresa(SolicitudActualizarEmpresaDto solicitud);

    void actualizarLogoPath(String logoPath);

    ConfiguracionOperativaDto consultarConfiguracionOperativa();

    ConfiguracionOperativaDto actualizarConfiguracionOperativa(SolicitudActualizarConfiguracionDto solicitud);

    TasaCambioCruda consultarTasaCambioCruda();

    ResultadoTasaCambioDto actualizarTasaYRecalcularPendientes(SolicitudActualizarTasaDto solicitud, String actor);

    default com.restaurante.shared.dto.TasaSecundariaDto consultarTasaSecundaria() {
        return com.restaurante.shared.dto.TasaSecundariaDto.noConfigurada();
    }

    default com.restaurante.shared.dto.TasaSecundariaDto guardarTasaSecundaria(BigDecimal tasa) {
        return com.restaurante.shared.dto.TasaSecundariaDto.activa(tasa);
    }

    default com.restaurante.shared.dto.TasaSecundariaDto eliminarTasaSecundaria() {
        return com.restaurante.shared.dto.TasaSecundariaDto.noConfigurada();
    }
}
