package com.restaurante.shared.dto;

import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/** Solicitud versionada para convertir una cuenta pendiente en factura. */
public record SolicitudCobroDto(
        int versionEsperada,
        String clienteNombre,
        String clienteDocumento,
        List<PagoCobroDto> pagos,
        String motivoCortesia,
        BigDecimal tasaSecundariaAplicada
) {
    public SolicitudCobroDto(
            int versionEsperada,
            String clienteNombre,
            String clienteDocumento,
            List<PagoCobroDto> pagos,
            String motivoCortesia
    ) {
        this(versionEsperada, clienteNombre, clienteDocumento, pagos, motivoCortesia, null);
    }

    public SolicitudCobroDto {
        if (versionEsperada <= 0) throw validar("La versión esperada debe ser positiva.");
        clienteNombre = normalizar(clienteNombre, "Consumidor Final", 120, "El nombre del cliente es demasiado largo.");
        clienteDocumento = normalizar(clienteDocumento, "V-00000000", 30, "El documento del cliente es demasiado largo.");
        if (pagos == null || pagos.isEmpty()) throw validar("Registre al menos un medio de pago.");
        pagos = List.copyOf(pagos);
        if (pagos.stream().anyMatch(p -> p == null)) throw validar("Complete cada línea del desglose de pago.");
        boolean cortesia = pagos.stream().anyMatch(p -> p.metodo().equals("CORTESIA"));
        motivoCortesia = motivoCortesia == null ? "" : motivoCortesia.trim();
        if (cortesia && (motivoCortesia.isBlank() || motivoCortesia.length() > 255)) {
            throw validar("La cortesía requiere un motivo de hasta 255 caracteres.");
        }
        if (!cortesia && !motivoCortesia.isBlank()) throw validar("El motivo solo corresponde a pagos de cortesía.");
        if (tasaSecundariaAplicada != null) {
            if (tasaSecundariaAplicada.signum() <= 0
                    || tasaSecundariaAplicada.compareTo(TasaSecundariaDto.MAX_TASA) > 0) {
                throw validar("La tasa secundaria aplicada debe ser mayor que cero.");
            }
            tasaSecundariaAplicada = tasaSecundariaAplicada.setScale(4, RoundingMode.HALF_UP);
        }
    }

    public boolean usaTasaSecundaria() {
        return tasaSecundariaAplicada != null && tasaSecundariaAplicada.signum() > 0;
    }

    public boolean esCortesia() {
        return pagos != null && pagos.stream().anyMatch(p -> "CORTESIA".equals(p.metodo()));
    }

    private static String normalizar(String valor, String defecto, int maximo, String mensaje) {
        String salida = valor == null || valor.isBlank() ? defecto : valor.trim();
        if (salida.length() > maximo) throw validar(mensaje);
        return salida;
    }

    private static ExcepcionApi validar(String mensaje) {
        return new ExcepcionApi(CodigoErrorApi.VALIDACION, mensaje);
    }
}
