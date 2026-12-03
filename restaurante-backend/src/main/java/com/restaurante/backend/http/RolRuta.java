package com.restaurante.backend.http;

import io.javalin.security.RouteRole;

/** Roles de acceso evaluados por el middleware {@link ManejadorAccesoHttp} en {@code beforeMatched}. */
public enum RolRuta implements RouteRole {
    /** Ruta accesible sin token Bearer (salud, login). */
    PUBLICO(null),
    /** Requiere BD disponible y cabecera Bearer bien formada, delegando validación/idempotencia al handler (logout). */
    SOLO_BEARER(null),
    /** Requiere sesión Bearer activa, no revocada y usuario habilitado en base de datos. */
    AUTENTICADO(null),
    /** Requiere sesión autenticada y permiso {@code EDITAR_CONFIGURACION} (o rol Administrador). */
    EDITAR_CONFIGURACION("EDITAR_CONFIGURACION");

    private final String permisoRequerido;

    RolRuta(String permisoRequerido) {
        this.permisoRequerido = permisoRequerido;
    }

    public String permisoRequerido() {
        return permisoRequerido;
    }
}
