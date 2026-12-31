package com.restaurante.shared.seguridad;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Fuente única de verdad para roles, acciones y reglas de autorización en {@code configuracion_sistema}. */
public final class CatalogoRolesPermisos {

    public static final String PREFIJO_CONFIG = "seguridad.rol.";
    public static final String ROL_ADMINISTRADOR = "Administrador";
    public static final String ROL_ASISTENTE = "Asistente";
    public static final String ROL_MESONERO = "Mesonero";
    public static final String ROL_COCINERO = "Cocinero";
    public static final String ROL_CAJERO = "Cajero";
    public static final String ROL_MAITRE = "Maitre";
    public static final String ROL_HOST = "Host";
    public static final String ACCION_RETIRAR_ITEMS_ENVIADOS = "RETIRAR_ITEMS_ENVIADOS";
    public static final String ACCION_APLICAR_TASA_SECUNDARIA = "APLICAR_TASA_SECUNDARIA";

    private static final List<String> ROLES = List.of(
            ROL_ADMINISTRADOR, ROL_ASISTENTE, ROL_MESONERO, ROL_COCINERO, ROL_CAJERO, ROL_MAITRE, ROL_HOST);

    private static final List<AccionDefinida> ACCIONES = List.of(
            new AccionDefinida("CONSULTAR_SALAS", false),
            new AccionDefinida("CONSULTAR_OCUPACION_MESAS", false),
            new AccionDefinida("GESTIONAR_SALAS", false),
            new AccionDefinida("CONSULTAR_PLATOS", false),
            new AccionDefinida("GESTIONAR_PLATOS", false),
            new AccionDefinida("REGISTRAR_PEDIDOS", false),
            new AccionDefinida("CONSULTAR_PEDIDOS_PENDIENTES", false),
            new AccionDefinida("EDITAR_PEDIDOS_ABIERTOS", false),
            new AccionDefinida(ACCION_RETIRAR_ITEMS_ENVIADOS, false),
            new AccionDefinida("OPERAR_MESAS", false),
            new AccionDefinida("CANCELAR_CUENTA_PENDIENTE", false),
            new AccionDefinida("APLICAR_CORTESIA", true),
            new AccionDefinida(ACCION_APLICAR_TASA_SECUNDARIA, true),
            new AccionDefinida("COBRAR_PEDIDOS", false),
            new AccionDefinida("CONSULTAR_HISTORIAL", false),
            new AccionDefinida("ANULAR_FACTURA_COBRADA", true),
            new AccionDefinida("GESTIONAR_CIERRE_CAJA", true),
            new AccionDefinida("CONGELAR_LINEA_PEDIDO", true),
            new AccionDefinida("GESTIONAR_USUARIOS", true),
            new AccionDefinida("GESTIONAR_ROLES_ACCESOS", true),
            new AccionDefinida("EDITAR_CONFIGURACION", true),
            new AccionDefinida("PURGAR_HISTORIAL", true)
    );

    private static final Set<String> TODOS_LOS_PERMISOS;
    private static final Map<String, AccionDefinida> ACCIONES_POR_NOMBRE;

    static {
        Set<String> nombres = new LinkedHashSet<>();
        Map<String, AccionDefinida> indice = new LinkedHashMap<>();
        for (AccionDefinida accion : ACCIONES) {
            nombres.add(accion.nombre());
            indice.put(accion.nombre(), accion);
        }
        TODOS_LOS_PERMISOS = Collections.unmodifiableSet(nombres);
        ACCIONES_POR_NOMBRE = Collections.unmodifiableMap(indice);
    }

    private CatalogoRolesPermisos() {
    }

    public static List<String> todosLosRoles() {
        return ROLES;
    }

    public static boolean esRolReconocido(String rol) {
        return rol != null && ROLES.contains(rol.trim());
    }

    public static String claveRol(String rol) {
        if (!esRolReconocido(rol)) {
            throw new IllegalArgumentException("Rol no reconocido");
        }
        return rol.trim().toLowerCase(Locale.ROOT);
    }

    public static String claveConfiguracion(String rol, String accion) {
        if (accion == null || !ACCIONES_POR_NOMBRE.containsKey(accion)) {
            throw new IllegalArgumentException("Acción no reconocida");
        }
        return PREFIJO_CONFIG + claveRol(rol) + "." + accion.toLowerCase(Locale.ROOT);
    }

    public static List<AccionDefinida> acciones() {
        return ACCIONES;
    }

    public static Set<String> todosLosPermisos() {
        return TODOS_LOS_PERMISOS;
    }

    public static Set<String> resolverPermisos(String rol, Map<String, String> valoresConfig) {
        if (!esRolReconocido(rol)) {
            return Set.of();
        }
        String rolNormalizado = rol.trim();
        if (ROL_ADMINISTRADOR.equals(rolNormalizado)) {
            return TODOS_LOS_PERMISOS;
        }
        if (valoresConfig == null || valoresConfig.isEmpty()) {
            return Set.of();
        }
        boolean existeMatriz = valoresConfig.keySet().stream().anyMatch(k -> k != null && k.startsWith(PREFIJO_CONFIG));
        if (!existeMatriz) {
            return Set.of();
        }
        Set<String> permisos = new LinkedHashSet<>();
        for (AccionDefinida accion : ACCIONES) {
            if (accion.soloAdministrador()) {
                continue;
            }
            String valor = valoresConfig.get(claveConfiguracion(rolNormalizado, accion.nombre()));
            if (valor != null && "1".equals(valor.trim())) {
                permisos.add(accion.nombre());
            }
        }
        return Set.copyOf(permisos);
    }

    public record AccionDefinida(String nombre, boolean soloAdministrador) { }
}
