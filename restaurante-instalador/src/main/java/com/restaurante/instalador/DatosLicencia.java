package com.restaurante.instalador;

public record DatosLicencia(
        boolean valida,
        String nombreEmpresa,
        String rif,
        String vencimiento,
        int maxMesas,
        String mensajeError
) {
}
