package com.restaurante.instalador;

public record ResultadoEjecucion(
        boolean exito,
        int etapasCompletadas,
        int totalEtapas,
        String codigoEtapaFallida,
        String mensajeFinal,
        String rutaRespaldo,
        String notaAdicional
) {
}
