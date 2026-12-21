package com.restaurante.shared.dto;

import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;
import java.util.Set;

/** Línea de pago enviada por caja al backend al finalizar una cuenta. */
public record PagoCobroDto(
        String metodo,
        String moneda,
        BigDecimal montoRecibido,
        BigDecimal montoAplicado,
        BigDecimal cambioDevuelto,
        String referencia,
        int cuotas
) {
    private static final Set<String> METODOS = Set.of("EFECTIVO_BS", "EFECTIVO_USD", "TRANSFERENCIA",
            "TARJETA", "PAGO_MOVIL", "CASHEA", "CORTESIA");

    public PagoCobroDto {
        metodo = normalizar(metodo, "Seleccione un medio de pago.");
        moneda = normalizar(moneda, "Seleccione la moneda del pago.");
        if (!METODOS.contains(metodo)) throw validar("El medio de pago no es válido.");
        if (!moneda.equals("VES") && !moneda.equals("USD")) throw validar("La moneda debe ser VES o USD.");
        if (metodo.equals("EFECTIVO_BS") && !moneda.equals("VES")
                || metodo.equals("EFECTIVO_USD") && !moneda.equals("USD")) {
            throw validar("La moneda no corresponde al medio de efectivo seleccionado.");
        }
        montoRecibido = monto(montoRecibido, "El monto recibido");
        montoAplicado = monto(montoAplicado, "El monto aplicado");
        cambioDevuelto = montoNoNegativo(cambioDevuelto, "El cambio devuelto");
        referencia = referencia == null || referencia.isBlank() ? null : referencia.trim();
        if (referencia != null && referencia.length() > 100) throw validar("La referencia no puede superar 100 caracteres.");
        if (cuotas == 0) cuotas = 1; // compatibilidad con solicitudes creadas antes de este campo
        if (cuotas < 1 || cuotas > 36) throw validar("Las cuotas deben estar entre 1 y 36.");
        if (!metodo.equals("CASHEA") && cuotas != 1) throw validar("Las cuotas solo se permiten en Cashea.");
        int comparacionMinimo=montoRecibido.compareTo(montoAplicado.add(cambioDevuelto));
        if (metodo.equals("EFECTIVO_USD") ? comparacionMinimo < 0 : comparacionMinimo != 0) {
            throw validar("El monto recibido no concilia con el monto aplicado, el cambio y los cargos fiscales permitidos.");
        }
        if (cambioDevuelto.signum() > 0 && !metodo.equals("EFECTIVO_BS") && !metodo.equals("EFECTIVO_USD")) {
            throw validar("El cambio devuelto solo se permite en efectivo.");
        }
    }

    public PagoCobroDto(String metodo, String moneda, BigDecimal montoRecibido,
            BigDecimal montoAplicado, BigDecimal cambioDevuelto) {
        this(metodo, moneda, montoRecibido, montoAplicado, cambioDevuelto, null, 1);
    }

    private static String normalizar(String valor, String mensaje) {
        if (valor == null || valor.isBlank()) throw validar(mensaje);
        return valor.trim().toUpperCase(Locale.ROOT);
    }

    private static BigDecimal monto(BigDecimal valor, String nombre) {
        BigDecimal normalizado = montoNoNegativo(valor, nombre);
        if (normalizado.signum() <= 0) throw validar(nombre + " debe ser mayor que cero.");
        return normalizado;
    }

    private static BigDecimal montoNoNegativo(BigDecimal valor, String nombre) {
        if (valor == null || valor.signum() < 0 || valor.scale() > 2) {
            throw validar(nombre + " debe ser no negativo y tener hasta dos decimales.");
        }
        return valor.setScale(2, RoundingMode.UNNECESSARY);
    }

    private static ExcepcionApi validar(String mensaje) {
        return new ExcepcionApi(CodigoErrorApi.VALIDACION, mensaje);
    }
}
