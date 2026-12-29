package com.restaurante.shared.finanzas;

import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Calculadora pura de división equitativa de cuenta ({@code ÷ N}) sobre el saldo restante.
 *
 * <p>Garantiza suma exacta al centavo en USD y en Bs ({@code (N-1) * cuota + ultimaCuota == saldo}),
 * rechaza cuotas de {@code $0.00} ({@code N > saldoUsdCentavos}) y nunca pre-hornea IGTF:
 * el IGTF continúa aplicándose dinámicamente solo a los pagos efectivamente recibidos en {@code EFECTIVO_USD}.</p>
 */
public final class CalculadoraDivisionEquitativa {

    public static final int MIN_PERSONAS = 2;
    public static final int MAX_PERSONAS = 50;

    public record ResultadoDivision(
            int personas,
            BigDecimal cuotaUsd,
            BigDecimal ultimaCuotaUsd,
            BigDecimal cuotaBs,
            BigDecimal ultimaCuotaBs) {

        public boolean tieneResiduoUsd() {
            return cuotaUsd.compareTo(ultimaCuotaUsd) != 0;
        }

        public boolean tieneResiduoBs() {
            return cuotaBs.compareTo(ultimaCuotaBs) != 0;
        }
    }

    private CalculadoraDivisionEquitativa() {}

    public static ResultadoDivision calcular(BigDecimal saldoUsd, BigDecimal saldoBs, int personas) {
        if (personas < MIN_PERSONAS || personas > MAX_PERSONAS) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                    "La cantidad de personas debe estar entre " + MIN_PERSONAS + " y " + MAX_PERSONAS + ".");
        }
        if (saldoUsd == null || saldoUsd.signum() <= 0) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                    "No existe saldo pendiente positivo en USD para dividir.");
        }
        if (saldoBs == null || saldoBs.signum() <= 0) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                    "No existe saldo pendiente positivo en Bs para dividir.");
        }
        BigDecimal usd2 = saldoUsd.setScale(2, RoundingMode.HALF_UP);
        BigDecimal bs2 = saldoBs.setScale(2, RoundingMode.HALF_UP);
        long usdCentavos = usd2.movePointRight(2).longValueExact();
        if (personas > usdCentavos) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                    "No se puede dividir $" + usd2.toPlainString() + " entre " + personas
                            + " personas porque generaría cuotas menores a $0.01.");
        }

        BigDecimal n = BigDecimal.valueOf(personas);
        BigDecimal nMenosUno = BigDecimal.valueOf(personas - 1);

        BigDecimal cuotaUsd = usd2.divide(n, 2, RoundingMode.DOWN);
        BigDecimal ultimaCuotaUsd = usd2.subtract(cuotaUsd.multiply(nMenosUno)).setScale(2, RoundingMode.HALF_UP);

        BigDecimal cuotaBs = bs2.divide(n, 2, RoundingMode.DOWN);
        BigDecimal ultimaCuotaBs = bs2.subtract(cuotaBs.multiply(nMenosUno)).setScale(2, RoundingMode.HALF_UP);

        return new ResultadoDivision(personas, cuotaUsd, ultimaCuotaUsd, cuotaBs, ultimaCuotaBs);
    }
}
