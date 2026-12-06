package com.restaurante.shared.dto;

import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/** Snapshot fiscal inmutable que el backend devuelve a la caja para imprimir localmente. */
public record FacturaFiscalDto(
        String numeroFactura,
        String numeroControl,
        String fechaEmision,
        String clienteNombre,
        String clienteDocumento,
        BigDecimal subtotalBs,
        BigDecimal ivaBs,
        BigDecimal totalBs,
        BigDecimal tasaCambio,
        BigDecimal igtfBs,
        List<PagoCobroDto> pagos,
        List<DetalleFacturaFiscalDto> detalles
) {
    public FacturaFiscalDto {
        if (numeroFactura == null || numeroFactura.isBlank()) throw validar("La factura debe tener número.");
        if (fechaEmision == null || fechaEmision.isBlank()) throw validar("La factura debe tener fecha de emisión.");
        if (clienteNombre == null || clienteDocumento == null) throw validar("La factura debe identificar al cliente.");
        subtotalBs = dinero(subtotalBs, "subtotalBs");
        ivaBs = dinero(ivaBs, "ivaBs");
        totalBs = dinero(totalBs, "totalBs");
        igtfBs = dinero(igtfBs, "igtfBs");
        tasaCambio = tasa(tasaCambio);
        if (totalBs.compareTo(subtotalBs.add(ivaBs)) != 0) throw validar("El total fiscal debe coincidir con subtotal más IVA.");
        pagos = pagos == null ? List.of() : List.copyOf(pagos);
        if (pagos.isEmpty()) throw validar("La factura debe conservar el desglose de pagos.");
        detalles = detalles == null ? List.of() : List.copyOf(detalles);
        if (detalles.isEmpty() || detalles.stream().anyMatch(java.util.Objects::isNull)) {
            throw validar("La factura fiscal debe incluir sus líneas para impresión local.");
        }
        BigDecimal sumaBase = detalles.stream().map(d -> d.baseImponibleBs().add(d.exentoBs()))
                .reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add).setScale(2, RoundingMode.UNNECESSARY);
        BigDecimal sumaIva = detalles.stream().map(DetalleFacturaFiscalDto::ivaBs)
                .reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add).setScale(2, RoundingMode.UNNECESSARY);
        BigDecimal sumaTotal = detalles.stream().map(DetalleFacturaFiscalDto::totalBs)
                .reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add).setScale(2, RoundingMode.UNNECESSARY);
        if (sumaBase.compareTo(subtotalBs) != 0 || sumaIva.compareTo(ivaBs) != 0 || sumaTotal.compareTo(totalBs) != 0) {
            throw validar("El detalle fiscal no concilia con los totales de cabecera.");
        }
    }

    private static BigDecimal dinero(BigDecimal valor, String nombre) {
        if (valor == null || valor.signum() < 0 || valor.scale() > 2) throw validar(nombre + " debe ser no negativo y tener dos decimales.");
        return valor.setScale(2, RoundingMode.UNNECESSARY);
    }

    private static BigDecimal tasa(BigDecimal valor) {
        if (valor == null || valor.signum() <= 0 || valor.scale() > 4) throw validar("La tasa de cambio debe ser positiva y tener hasta cuatro decimales.");
        return valor.setScale(4, RoundingMode.UNNECESSARY);
    }

    private static ExcepcionApi validar(String mensaje) {
        return new ExcepcionApi(CodigoErrorApi.VALIDACION, mensaje);
    }
}
