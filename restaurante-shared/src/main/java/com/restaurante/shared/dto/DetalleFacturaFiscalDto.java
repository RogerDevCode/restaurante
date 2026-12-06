package com.restaurante.shared.dto;

import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;

/** Línea congelada de una factura fiscal, lista para render local sin consultar la base de datos. */
public record DetalleFacturaFiscalDto(String descripcion, int cantidad, BigDecimal precioUnitario,
        String monedaBase, boolean aplicaIva, boolean precioIncluyeIva, BigDecimal ivaPorcentaje,
        BigDecimal baseImponibleBs, BigDecimal exentoBs, BigDecimal ivaBs, BigDecimal totalBs) {
    public DetalleFacturaFiscalDto {
        if (descripcion == null || descripcion.isBlank() || descripcion.trim().length() > 160
                || cantidad <= 0 || cantidad > 999) {
            throw validar("La línea fiscal requiere descripción y cantidad válidas.");
        }
        descripcion = descripcion.trim();
        monedaBase = monedaBase == null ? "" : monedaBase.trim().toUpperCase(Locale.ROOT);
        if (!monedaBase.equals("USD") && !monedaBase.equals("VES")) throw validar("La moneda base de la línea no es válida.");
        if (!aplicaIva && precioIncluyeIva) throw validar("Una línea exenta no puede incluir IVA en su precio.");
        precioUnitario = monto(precioUnitario, "El precio unitario", false);
        ivaPorcentaje = iva(ivaPorcentaje);
        baseImponibleBs = monto(baseImponibleBs, "La base imponible", true);
        exentoBs = monto(exentoBs, "El monto exento", true);
        ivaBs = monto(ivaBs, "El IVA", true);
        totalBs = monto(totalBs, "El total", true);
        if (totalBs.compareTo(baseImponibleBs.add(exentoBs).add(ivaBs)) != 0
                || (aplicaIva && exentoBs.signum() != 0) || (!aplicaIva && baseImponibleBs.signum() != 0)
                || (!aplicaIva && ivaBs.signum() != 0)) {
            throw validar("Los importes de la línea fiscal no concilian con su clasificación tributaria.");
        }
    }

    private static BigDecimal monto(BigDecimal valor, String nombre, boolean permiteCero) {
        if (valor == null || valor.signum() < 0 || (!permiteCero && valor.signum() == 0) || valor.scale() > 2) {
            throw validar(nombre + " debe tener hasta dos decimales y ser válido.");
        }
        return valor.setScale(2, RoundingMode.UNNECESSARY);
    }

    private static BigDecimal iva(BigDecimal valor) {
        if (valor == null || valor.signum() < 0 || valor.compareTo(new BigDecimal("100.00")) > 0 || valor.scale() > 2) {
            throw validar("La alícuota de IVA debe estar entre 0 y 100 con hasta dos decimales.");
        }
        return valor.setScale(2, RoundingMode.UNNECESSARY);
    }

    private static ExcepcionApi validar(String mensaje) {
        return new ExcepcionApi(CodigoErrorApi.VALIDACION, mensaje);
    }
}
