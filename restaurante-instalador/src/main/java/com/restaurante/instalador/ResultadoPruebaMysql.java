package com.restaurante.instalador;

public record ResultadoPruebaMysql(
        boolean ok,
        boolean bdYaConDatos,
        String mensaje
) {
}
