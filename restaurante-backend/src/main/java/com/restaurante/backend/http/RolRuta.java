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
    EDITAR_CONFIGURACION("EDITAR_CONFIGURACION"),
    /** Requiere permiso {@code CONSULTAR_SALAS} (o rol Administrador). */
    CONSULTAR_SALAS("CONSULTAR_SALAS"),
    /** Requiere permiso {@code GESTIONAR_SALAS} (o rol Administrador). */
    GESTIONAR_SALAS("GESTIONAR_SALAS"),
    /** Requiere permiso {@code CONSULTAR_PLATOS} (o rol Administrador). */
    CONSULTAR_PLATOS("CONSULTAR_PLATOS"),
    /** Requiere permiso {@code GESTIONAR_PLATOS} (o rol Administrador). */
    GESTIONAR_PLATOS("GESTIONAR_PLATOS"),
    /** Requiere permiso {@code REGISTRAR_PEDIDOS} (o rol Administrador). */
    REGISTRAR_PEDIDOS("REGISTRAR_PEDIDOS"),
    /** Requiere permiso {@code CONSULTAR_PEDIDOS_PENDIENTES} (o rol Administrador). */
    CONSULTAR_PEDIDOS("CONSULTAR_PEDIDOS_PENDIENTES"),
    /** Requiere permiso {@code OPERAR_MESAS} (o rol Administrador). */
    OPERAR_MESAS("OPERAR_MESAS"),
    /** Requiere permiso {@code CANCELAR_CUENTA_PENDIENTE} (o rol Administrador). */
    CANCELAR_CUENTA_PENDIENTE("CANCELAR_CUENTA_PENDIENTE"),
    /** Requiere permiso {@code COBRAR_PEDIDOS} (o rol Administrador). */
    COBRAR_PEDIDOS("COBRAR_PEDIDOS"),
    /** Requiere permiso {@code ANULAR_FACTURA_COBRADA} (o rol Administrador). */
    ANULAR_FACTURA_COBRADA("ANULAR_FACTURA_COBRADA"),
    /** Requiere permiso {@code GESTIONAR_CIERRE_CAJA} (o rol Administrador). */
    GESTIONAR_CIERRE_CAJA("GESTIONAR_CIERRE_CAJA"),
    /** Requiere permiso {@code CONSULTAR_HISTORIAL} (o rol Administrador). */
    CONSULTAR_HISTORIAL("CONSULTAR_HISTORIAL"),
    /** Requiere permiso {@code GESTIONAR_USUARIOS} (o rol Administrador). */
    GESTIONAR_USUARIOS("GESTIONAR_USUARIOS"),
    /** Requiere permiso {@code GESTIONAR_ROLES_ACCESOS} (o rol Administrador). */
    GESTIONAR_ROLES_ACCESOS("GESTIONAR_ROLES_ACCESOS"),
    /** Permite sesión de usuario con permiso o sesión HMAC activa de mesonero en rutas de pedidos. */
    PEDIDOS_HIBRIDO(null);

    private final String permisoRequerido;

    RolRuta(String permisoRequerido) {
        this.permisoRequerido = permisoRequerido;
    }

    public String permisoRequerido() {
        return permisoRequerido;
    }
}
