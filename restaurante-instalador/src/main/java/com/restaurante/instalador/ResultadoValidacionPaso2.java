package com.restaurante.instalador;

import java.util.List;

public record ResultadoValidacionPaso2(
        boolean valido,
        List<String> errores,
        String resumenEstado,
        boolean requiereDecisionBdExistente,
        boolean debeAbortarConservandoBd,
        String textoBotonPrincipal
) {
    public ResultadoValidacionPaso2 {
        errores = List.copyOf(errores);
    }
}
