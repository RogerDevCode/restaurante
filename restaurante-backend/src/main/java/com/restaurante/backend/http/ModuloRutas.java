package com.restaurante.backend.http;

import io.javalin.router.JavalinDefaultRoutingApi;

/** Contrato para registrar rutas de un dominio de forma modular y desacoplada. */
@FunctionalInterface
public interface ModuloRutas {

    void registrar(JavalinDefaultRoutingApi routes);
}
