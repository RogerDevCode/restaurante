package Servicio;

import com.restaurante.shared.dto.TasaSecundariaDto;
import java.math.BigDecimal;

/**
 * Contrato unificado (monolito + cliente HTTP) para el CRUD oculto de Tasa 2 y el switch global
 * Tasa 1 <-> Tasa 2.
 */
public interface ServicioSwitchTasaSecundaria {

    TasaSecundariaDto consultarEstado(String tokenSupervisor);

    TasaSecundariaDto guardarTasaSecundaria(BigDecimal tasa, String actor, String tokenSupervisor);

    TasaSecundariaDto eliminarTasaSecundaria(String tokenSupervisor);

    TasaSecundariaDto cambiarModoTasa(boolean activarTasaSecundaria, String actor, String tokenSupervisor);
}
