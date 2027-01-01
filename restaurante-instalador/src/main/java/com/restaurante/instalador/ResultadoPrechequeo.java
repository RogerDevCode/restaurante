package com.restaurante.instalador;

import java.util.List;

public record ResultadoPrechequeo(
        EscenarioInstalacion escenario,
        List<ItemChequeo> chequeos,
        String tituloResumen,
        String mensajeResumen,
        String textoBotonPrincipal,
        boolean puedeContinuar
) {
    public ResultadoPrechequeo {
        chequeos = List.copyOf(chequeos);
    }

    public ItemChequeo chequeo(String codigo) {
        return chequeos.stream()
                .filter(c -> c.codigo().equals(codigo))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Chequeo no encontrado: " + codigo));
    }
}
