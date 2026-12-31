package Servicio;

import Modelo.ActualizacionTasaDao;
import Modelo.ConfigClaves;
import Modelo.ConfiguracionRepositorio;
import Modelo.ResultadoActualizacionPrecios;
import com.restaurante.shared.config.CatalogoConfiguracionOperativa;
import com.restaurante.shared.dto.TasaSecundariaDto;
import Modelo.ErrorAplicacionException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiFunction;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Implementación monolítica del CRUD oculto de Tasa 2 y del switch global Tasa 1 <-> Tasa 2.
 * Persiste el estado en {@code configuracion_sistema} sin DDL adicional y reutiliza
 * {@link ActualizacionTasaDao} para recalcular mesas abiertas de forma atómica.
 */
public final class ServicioSwitchTasaSecundariaLocal implements ServicioSwitchTasaSecundaria {

    private static final Logger LOGGER = Logger.getLogger(ServicioSwitchTasaSecundariaLocal.class.getName());

    private final ConfiguracionRepositorio configRepo;
    private final BiFunction<BigDecimal, String, ResultadoActualizacionPrecios> recalculadorTasa;
    private final Clock clock;

    public ServicioSwitchTasaSecundariaLocal(ConfiguracionRepositorio configRepo) {
        this(configRepo, (tasa, actor) -> new ActualizacionTasaDao().actualizarTasaYRecalcularPendientes(tasa, actor),
                Clock.systemDefaultZone());
    }

    public ServicioSwitchTasaSecundariaLocal(
            ConfiguracionRepositorio configRepo,
            BiFunction<BigDecimal, String, ResultadoActualizacionPrecios> recalculadorTasa,
            Clock clock) {
        this.configRepo = Objects.requireNonNull(configRepo, "configRepo es obligatorio");
        this.recalculadorTasa = Objects.requireNonNull(recalculadorTasa, "recalculadorTasa es obligatorio");
        this.clock = Objects.requireNonNull(clock, "clock es obligatorio");
    }

    /**
     * Verifica si Tasa 2 quedó activa de un día anterior y la revierte automáticamente a Tasa 1.
     * Devuelve {@code true} si Tasa 2 sigue activa para hoy.
     */
    public boolean verificarAutoRetornoYEsT2Activa() {
        LocalDate hoy = LocalDate.now(clock);
        String modo = configRepo.obtener(ConfigClaves.TASA_DOLAR_MODO_ACTIVO,
                CatalogoConfiguracionOperativa.MODO_TASA_PRINCIPAL);
        if (!CatalogoConfiguracionOperativa.MODO_TASA_SECUNDARIA.equalsIgnoreCase(modo)) {
            return false;
        }
        String fecha = configRepo.obtener(ConfigClaves.TASA_DOLAR_T2_FECHA, null);
        BigDecimal tasaSec = leerDecimalPositivo(ConfigClaves.TASA_DOLAR_SECUNDARIA);
        if (tasaSec == null || !CatalogoConfiguracionOperativa.esFechaTasaSecundariaVigente(fecha, hoy)) {
            revertirATasaPrincipalAutomatico("Cambio de día (" + fecha + " -> " + hoy + ")");
            return false;
        }
        return true;
    }

    @Override
    public TasaSecundariaDto consultarEstado(String tokenSupervisor) {
        boolean t2Activa = verificarAutoRetornoYEsT2Activa();
        BigDecimal vigente = leerDecimalPositivo(ConfigClaves.TASA_DOLAR);
        BigDecimal tasaSec = leerDecimalPositivo(ConfigClaves.TASA_DOLAR_SECUNDARIA);
        BigDecimal respaldo = leerDecimalPositivo(ConfigClaves.TASA_DOLAR_PRINCIPAL_RESPALDO);
        BigDecimal principal = t2Activa ? (respaldo != null ? respaldo : vigente) : vigente;
        String fecha = t2Activa ? configRepo.obtener(ConfigClaves.TASA_DOLAR_T2_FECHA, null) : null;
        return TasaSecundariaDto.estado(tasaSec, principal, vigente, t2Activa, fecha, 0);
    }

    @Override
    public TasaSecundariaDto guardarTasaSecundaria(BigDecimal tasa, String actor, String tokenSupervisor) {
        TasaSecundariaDto normalizada = TasaSecundariaDto.activa(tasa);
        BigDecimal valorFinal = normalizada.tasa();
        boolean t2Activa = verificarAutoRetornoYEsT2Activa();
        String fecha = t2Activa ? configRepo.obtener(ConfigClaves.TASA_DOLAR_T2_FECHA, LocalDate.now(clock).toString()) : null;
        BigDecimal respaldo = leerDecimalPositivo(ConfigClaves.TASA_DOLAR_PRINCIPAL_RESPALDO);
        BigDecimal vigenteActual = leerDecimalPositivo(ConfigClaves.TASA_DOLAR);
        BigDecimal principal = t2Activa ? (respaldo != null ? respaldo : vigenteActual) : vigenteActual;

        configRepo.guardar(ConfigClaves.TASA_DOLAR_SECUNDARIA, valorFinal.toPlainString());
        int recalculados = 0;
        if (t2Activa && (vigenteActual == null || vigenteActual.compareTo(valorFinal) != 0)) {
            ResultadoActualizacionPrecios res = recalculadorTasa.apply(valorFinal, normalizarActor(actor));
            recalculados = res != null ? res.pedidosRecalculados() : 0;
            // Reafirmar metadatos del switch (en caso de que el recalculador normalice a TASA_1)
            Map<String, String> meta = new LinkedHashMap<>();
            if (principal != null && principal.signum() > 0) {
                meta.put(ConfigClaves.TASA_DOLAR_PRINCIPAL_RESPALDO, principal.toPlainString());
            }
            meta.put(ConfigClaves.TASA_DOLAR_MODO_ACTIVO, CatalogoConfiguracionOperativa.MODO_TASA_SECUNDARIA);
            meta.put(ConfigClaves.TASA_DOLAR_T2_FECHA, fecha != null ? fecha : LocalDate.now(clock).toString());
            configRepo.guardarVarios(meta);
            vigenteActual = valorFinal;
        }
        return TasaSecundariaDto.estado(valorFinal, principal, vigenteActual, t2Activa, fecha, recalculados);
    }

    @Override
    public TasaSecundariaDto eliminarTasaSecundaria(String tokenSupervisor) {
        if (verificarAutoRetornoYEsT2Activa()) {
            throw ErrorAplicacionException.validacion(
                    "No se puede eliminar la Tasa 2 mientras está activa. Cambie primero a Tasa 1.");
        }
        configRepo.eliminar(ConfigClaves.TASA_DOLAR_SECUNDARIA);
        eliminarSeguro(ConfigClaves.TASA_DOLAR_T2_FECHA);
        configRepo.guardar(ConfigClaves.TASA_DOLAR_MODO_ACTIVO, CatalogoConfiguracionOperativa.MODO_TASA_PRINCIPAL);
        BigDecimal vigente = leerDecimalPositivo(ConfigClaves.TASA_DOLAR);
        return TasaSecundariaDto.estado(null, vigente, vigente, false, null, 0);
    }

    @Override
    public TasaSecundariaDto cambiarModoTasa(boolean activarTasaSecundaria, String actor, String tokenSupervisor) {
        String actorNorm = normalizarActor(actor);
        LocalDate hoy = LocalDate.now(clock);
        boolean t2ActivaAhora = verificarAutoRetornoYEsT2Activa();
        BigDecimal tasaActual = leerDecimalPositivo(ConfigClaves.TASA_DOLAR);
        BigDecimal tasaSec = leerDecimalPositivo(ConfigClaves.TASA_DOLAR_SECUNDARIA);
        BigDecimal respaldo = leerDecimalPositivo(ConfigClaves.TASA_DOLAR_PRINCIPAL_RESPALDO);

        if (activarTasaSecundaria) {
            if (tasaSec == null || tasaSec.signum() <= 0) {
                throw ErrorAplicacionException.validacion(
                        "Configure primero un valor válido para la Tasa 2 antes de activarla.");
            }
            BigDecimal principal = (t2ActivaAhora && respaldo != null) ? respaldo : tasaActual;
            int recalculados = 0;
            if (tasaActual == null || tasaActual.compareTo(tasaSec) != 0) {
                ResultadoActualizacionPrecios res = recalculadorTasa.apply(tasaSec, actorNorm);
                recalculados = res != null ? res.pedidosRecalculados() : 0;
            }
            Map<String, String> meta = new LinkedHashMap<>();
            if (principal != null && principal.signum() > 0) {
                meta.put(ConfigClaves.TASA_DOLAR_PRINCIPAL_RESPALDO, principal.toPlainString());
            }
            meta.put(ConfigClaves.TASA_DOLAR_MODO_ACTIVO, CatalogoConfiguracionOperativa.MODO_TASA_SECUNDARIA);
            meta.put(ConfigClaves.TASA_DOLAR_T2_FECHA, hoy.toString());
            configRepo.guardarVarios(meta);
            return TasaSecundariaDto.estado(tasaSec, principal, tasaSec, true, hoy.toString(), recalculados);
        } else {
            BigDecimal principal = (t2ActivaAhora && respaldo != null) ? respaldo : tasaActual;
            int recalculados = 0;
            if (principal != null && principal.signum() > 0
                    && (tasaActual == null || tasaActual.compareTo(principal) != 0)) {
                ResultadoActualizacionPrecios res = recalculadorTasa.apply(principal, actorNorm);
                recalculados = res != null ? res.pedidosRecalculados() : 0;
            }
            configRepo.guardar(ConfigClaves.TASA_DOLAR_MODO_ACTIVO, CatalogoConfiguracionOperativa.MODO_TASA_PRINCIPAL);
            eliminarSeguro(ConfigClaves.TASA_DOLAR_T2_FECHA);
            return TasaSecundariaDto.estado(tasaSec, principal, principal, false, null, recalculados);
        }
    }

    private void revertirATasaPrincipalAutomatico(String motivo) {
        try {
            BigDecimal principal = leerDecimalPositivo(ConfigClaves.TASA_DOLAR_PRINCIPAL_RESPALDO);
            BigDecimal tasaActual = leerDecimalPositivo(ConfigClaves.TASA_DOLAR);
            if (principal != null && principal.signum() > 0
                    && (tasaActual == null || tasaActual.compareTo(principal) != 0)) {
                recalculadorTasa.apply(principal, "Sistema");
            }
            configRepo.guardar(ConfigClaves.TASA_DOLAR_MODO_ACTIVO, CatalogoConfiguracionOperativa.MODO_TASA_PRINCIPAL);
            eliminarSeguro(ConfigClaves.TASA_DOLAR_T2_FECHA);
            LOGGER.log(Level.INFO, "Switch tasa revertido automáticamente a Tasa 1 ({0}): {1} -> {2}",
                    new Object[]{motivo, tasaActual, principal});
        } catch (RuntimeException ex) {
            LOGGER.log(Level.WARNING, "No se pudo revertir automáticamente Tasa 2 a Tasa 1: " + ex.getMessage(), ex);
        }
    }

    private BigDecimal leerDecimalPositivo(String clave) {
        String raw = configRepo.obtener(clave, null);
        BigDecimal dec = CatalogoConfiguracionOperativa.parsearTasaDolar(raw);
        return dec != null ? dec.setScale(4, RoundingMode.HALF_UP) : null;
    }

    private void eliminarSeguro(String clave) {
        try {
            configRepo.eliminar(clave);
        } catch (RuntimeException ignored) {
        }
    }

    private static String normalizarActor(String actor) {
        return (actor == null || actor.isBlank()) ? "Sistema" : actor.trim();
    }
}
