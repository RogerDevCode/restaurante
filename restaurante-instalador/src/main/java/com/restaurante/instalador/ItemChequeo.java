package com.restaurante.instalador;

public record ItemChequeo(
        String codigo,
        String titulo,
        EstadoChequeo estado,
        String detalle
) {
}
