package com.restaurante.shared.seguridad;

import java.util.Set;

/**
 * Lista blanca estricta de acciones operativas que admiten autorización puntual
 * de supervisor (one-shot override) sin cambiar la sesión del operador.
 * Ninguna acción administrativa (usuarios, roles, configuración, purga, cierre Z)
 * pertenece a esta lista.
 */
public final class AccionesSupervisables {

    public static final String HEADER_SUPERVISOR_TOKEN = "X-Supervisor-Token";

    public static final String RETIRAR_ITEMS_ENVIADOS = CatalogoRolesPermisos.ACCION_RETIRAR_ITEMS_ENVIADOS;
    public static final String CANCELAR_CUENTA_PENDIENTE = "CANCELAR_CUENTA_PENDIENTE";
    public static final String APLICAR_CORTESIA = "APLICAR_CORTESIA";
    public static final String ANULAR_FACTURA_COBRADA = "ANULAR_FACTURA_COBRADA";
    public static final String APLICAR_TASA_SECUNDARIA = CatalogoRolesPermisos.ACCION_APLICAR_TASA_SECUNDARIA;

    private static final Set<String> TODAS = Set.of(
            RETIRAR_ITEMS_ENVIADOS,
            CANCELAR_CUENTA_PENDIENTE,
            APLICAR_CORTESIA,
            ANULAR_FACTURA_COBRADA,
            APLICAR_TASA_SECUNDARIA
    );

    private AccionesSupervisables() {
    }

    public static boolean esSupervisable(String accion) {
        return accion != null && TODAS.contains(accion.trim());
    }

    public static Set<String> todas() {
        return TODAS;
    }
}
