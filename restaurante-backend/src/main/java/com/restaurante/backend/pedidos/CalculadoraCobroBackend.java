package com.restaurante.backend.pedidos;

import com.restaurante.shared.dto.PagoCobroDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Objects;

/** Reconciliación server-side de las líneas de pago contra los totales congelados del pedido. */
public final class CalculadoraCobroBackend {
    private static final BigDecimal CERO = new BigDecimal("0.00");
    private static final BigDecimal MAXIMO_AJUSTE_BS = new BigDecimal("0.05");
    private static final BigDecimal MEDIO_CENTAVO_USD = new BigDecimal("0.005");

    private CalculadoraCobroBackend() { }

    public record Resultado(BigDecimal aplicadoVes, BigDecimal aplicadoUsd,
            BigDecimal efectivoBs, BigDecimal efectivoUsd, BigDecimal ajusteCambioBs,
            String metodoResumen) { }

    public static Resultado calcular(BigDecimal totalUsd, BigDecimal totalBs, BigDecimal tasa,
            List<PagoCobroDto> pagos) {
        BigDecimal totalUsd2 = montoNoNegativo(totalUsd, "totalUsd");
        BigDecimal totalBs2 = montoNoNegativo(totalBs, "totalBs");
        BigDecimal tasa4 = validarTasa(tasa);
        if (pagos == null || pagos.isEmpty()) throw validar("Registre al menos un medio de pago.");

        BigDecimal aplicadoVes = CERO;
        BigDecimal aplicadoUsd = CERO;
        BigDecimal efectivoBs = CERO;
        BigDecimal efectivoUsd = CERO;
        BigDecimal aplicadoEquivalenteBs = CERO;
        BigDecimal electronicoEquivalenteBs = CERO;
        int cantidadCortesias = 0;

        for (PagoCobroDto pago : pagos) {
            if (pago == null) throw validar("Complete cada línea del desglose de pago.");
            if (pago.metodo().equals("CASHEA") && !pago.moneda().equals("VES")) {
                throw validar("CASHEA solo admite pagos en VES.");
            }
            if (pago.metodo().equals("CORTESIA")) cantidadCortesias++;

            BigDecimal aplicado = pago.montoAplicado();
            BigDecimal equivalenteBs = pago.moneda().equals("USD")
                    ? aplicado.multiply(tasa4).setScale(2, RoundingMode.HALF_UP)
                    : aplicado;
            aplicadoEquivalenteBs = aplicadoEquivalenteBs.add(equivalenteBs);
            if (pago.moneda().equals("USD")) aplicadoUsd = aplicadoUsd.add(aplicado);
            else aplicadoVes = aplicadoVes.add(aplicado);

            if (pago.metodo().equals("EFECTIVO_BS")) efectivoBs = efectivoBs.add(aplicado);
            if (pago.metodo().equals("EFECTIVO_USD")) efectivoUsd = efectivoUsd.add(aplicado);
            if (!pago.metodo().equals("EFECTIVO_BS") && !pago.metodo().equals("EFECTIVO_USD")
                    && !pago.metodo().equals("CORTESIA")) {
                electronicoEquivalenteBs = electronicoEquivalenteBs.add(equivalenteBs);
            }
        }

        if (cantidadCortesias > 0) {
            if (cantidadCortesias != 1 || pagos.size() != 1 || !aplicadoUsd.equals(CERO)
                    || aplicadoVes.compareTo(totalBs2) != 0) {
                throw validar("La cortesía debe cubrir exactamente la cuenta y ser el único medio de pago.");
            }
        }
        if (electronicoEquivalenteBs.compareTo(totalBs2) > 0) {
            throw validar("Un pago electrónico no puede superar el saldo de la cuenta.");
        }

        BigDecimal ajusteCambioBs = totalBs2.subtract(aplicadoEquivalenteBs).setScale(2, RoundingMode.HALF_UP);
        if (aplicadoUsd.signum() == 0) {
            if (ajusteCambioBs.signum() != 0) {
                throw validar("Los pagos solo en VES deben completar exactamente el total en bolívares.");
            }
        } else {
            BigDecimal tolerancia = MEDIO_CENTAVO_USD.multiply(tasa4).setScale(2, RoundingMode.HALF_UP)
                    .max(MAXIMO_AJUSTE_BS);
            if (ajusteCambioBs.abs().compareTo(tolerancia) > 0) {
                throw validar("El desglose de pagos no concilia con el total del pedido.");
            }
        }

        aplicadoVes = aplicadoVes.setScale(2, RoundingMode.UNNECESSARY);
        aplicadoUsd = aplicadoUsd.setScale(2, RoundingMode.UNNECESSARY);
        efectivoBs = efectivoBs.setScale(2, RoundingMode.UNNECESSARY);
        efectivoUsd = efectivoUsd.setScale(2, RoundingMode.UNNECESSARY);
        String metodoResumen = pagos.size() == 1 ? pagos.getFirst().metodo() : "MIXTO";
        return new Resultado(aplicadoVes, aplicadoUsd, efectivoBs, efectivoUsd, ajusteCambioBs, metodoResumen);
    }

    private static BigDecimal montoNoNegativo(BigDecimal valor, String nombre) {
        Objects.requireNonNull(valor, nombre + " es obligatorio");
        if (valor.signum() < 0 || valor.scale() > 2) throw validar(nombre + " debe ser no negativo y tener hasta dos decimales.");
        return valor.setScale(2, RoundingMode.UNNECESSARY);
    }

    private static BigDecimal validarTasa(BigDecimal tasa) {
        Objects.requireNonNull(tasa, "tasa es obligatoria");
        if (tasa.signum() <= 0 || tasa.scale() > 4) throw validar("La tasa congelada del pedido debe ser positiva y tener hasta cuatro decimales.");
        return tasa.setScale(4, RoundingMode.UNNECESSARY);
    }

    private static ExcepcionApi validar(String mensaje) {
        return new ExcepcionApi(CodigoErrorApi.VALIDACION, mensaje);
    }
}
