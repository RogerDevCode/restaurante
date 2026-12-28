package Servicio;

import Modelo.ConfiguracionSistemaDao;
import Modelo.DataAccessException;
import com.restaurante.shared.seguridad.CatalogoRolesPermisos;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/** Carga y persiste permisos de rol; cada sesión recibe una copia inmutable. */
public final class ConfiguracionAccesosServicio {
    private static final String PREFIJO = CatalogoRolesPermisos.PREFIJO_CONFIG;
    private static final java.util.logging.Logger LOGGER =
            java.util.logging.Logger.getLogger(ConfiguracionAccesosServicio.class.getName());
    private final ConfiguracionSistemaDao configuracion;

    public ConfiguracionAccesosServicio() {
        this(new ConfiguracionSistemaDao());
    }

    public ConfiguracionAccesosServicio(ConfiguracionSistemaDao configuracion) {
        if (configuracion == null) throw new IllegalArgumentException("El DAO de configuración es obligatorio.");
        this.configuracion = configuracion;
    }

    public Set<PoliticaAcceso.Accion> cargarPermisos(String rol) {
        if (!RolesSistema.reconocido(rol)) return Set.of();
        if (RolesSistema.ADMINISTRADOR.equals(rol.trim())) {
            return Collections.unmodifiableSet(EnumSet.allOf(PoliticaAcceso.Accion.class));
        }
        Map<String, String> valores = configuracion.obtenerTodosEstrictamente();
        boolean matrizConfigurada = valores.keySet().stream().anyMatch(k -> k != null && k.startsWith(PREFIJO));
        if (!matrizConfigurada) {
            LOGGER.warning("La matriz de permisos está vacía; se deniegan permisos por seguridad hasta configurarla.");
            return Set.of();
        }
        EnumSet<PoliticaAcceso.Accion> permisos = EnumSet.noneOf(PoliticaAcceso.Accion.class);
        for (String nombrePermiso : CatalogoRolesPermisos.resolverPermisos(rol, valores)) {
            try {
                permisos.add(PoliticaAcceso.Accion.valueOf(nombrePermiso));
            } catch (IllegalArgumentException ignored) {
            }
        }
        return Collections.unmodifiableSet(permisos);
    }

    public void guardarPermisos(String rol, Map<PoliticaAcceso.Accion, Boolean> cambios,
            PoliticaAcceso solicitante, int actorId) {
        if (solicitante == null || !solicitante.esAdministrador()
                || !solicitante.permite(PoliticaAcceso.Accion.GESTIONAR_ROLES_ACCESOS) || actorId <= 0) {
            throw new SecurityException("Se requiere una sesión de Administrador activa para modificar permisos.");
        }
        if (!RolesSistema.reconocido(rol) || RolesSistema.ADMINISTRADOR.equals(rol)) {
            throw new IllegalArgumentException("El rol seleccionado no puede modificarse.");
        }
        if (cambios == null || cambios.size() != PoliticaAcceso.Accion.values().length
                || !cambios.keySet().containsAll(EnumSet.allOf(PoliticaAcceso.Accion.class))) {
            throw new IllegalArgumentException("La matriz debe contener todos los permisos conocidos.");
        }
        Map<String, String> valores = new HashMap<>();
        for (PoliticaAcceso.Accion accion : PoliticaAcceso.Accion.values()) {
            Boolean permitido = cambios.get(accion);
            if (permitido == null) throw new IllegalArgumentException("El valor de un permiso no es válido.");
            if (accion.soloAdministrador() && permitido) {
                throw new IllegalArgumentException("Este permiso está reservado al Administrador.");
            }
            valores.put(clave(rol, accion), permitido ? "1" : "0");
        }
        configuracion.guardarVarios(valores);
        LOGGER.info(() -> "Permisos actualizados por el usuario #" + actorId + " para el rol " + rol
                + " (" + valores.size() + " permisos).");
    }

    /**
     * Siembra la matriz predeterminada solo cuando la instalación no tiene
     * ninguna clave de seguridad. Una matriz existente (aunque sea parcial)
     * no se sobrescribe: la decisión del operador prevalece.
     *
     * @return {@code true} si se sembraron los valores predeterminados
     */
    public boolean asegurarMatrizPredeterminada() {
        Map<String, String> actuales = configuracion.obtenerTodosEstrictamente();
        boolean matrizExistente = actuales.keySet().stream().anyMatch(k -> k.startsWith(PREFIJO));
        if (matrizExistente) {
            return false;
        }
        Map<String, String> semilla = new java.util.LinkedHashMap<>();
        for (String rol : RolesSistema.todos()) {
            if (RolesSistema.ADMINISTRADOR.equals(rol)) continue;
            Set<PoliticaAcceso.Accion> predeterminados = permisosPredeterminados(rol);
            for (PoliticaAcceso.Accion accion : PoliticaAcceso.Accion.values()) {
                semilla.put(clave(rol, accion), predeterminados.contains(accion) ? "1" : "0");
            }
        }
        configuracion.guardarVarios(semilla);
        LOGGER.info(() -> "Matriz de permisos inicial sembrada con valores predeterminados ("
                + semilla.size() + " claves).");
        return true;
    }

    public static Set<PoliticaAcceso.Accion> permisosPredeterminados(String rol) {
        if (!RolesSistema.reconocido(rol)) return Set.of();
        if (RolesSistema.ADMINISTRADOR.equals(rol)) {
            return Collections.unmodifiableSet(EnumSet.allOf(PoliticaAcceso.Accion.class));
        }
        EnumSet<PoliticaAcceso.Accion> permisos = EnumSet.noneOf(PoliticaAcceso.Accion.class);
        switch (rol) {
            case RolesSistema.ASISTENTE -> permisos.addAll(EnumSet.of(
                    PoliticaAcceso.Accion.CONSULTAR_SALAS,
                    PoliticaAcceso.Accion.CONSULTAR_OCUPACION_MESAS,
                    PoliticaAcceso.Accion.CONSULTAR_PLATOS,
                    PoliticaAcceso.Accion.REGISTRAR_PEDIDOS));
            case RolesSistema.MESONERO -> permisos.addAll(EnumSet.of(
                    PoliticaAcceso.Accion.CONSULTAR_SALAS,
                    PoliticaAcceso.Accion.CONSULTAR_OCUPACION_MESAS,
                    PoliticaAcceso.Accion.CONSULTAR_PLATOS,
                    PoliticaAcceso.Accion.REGISTRAR_PEDIDOS,
                    PoliticaAcceso.Accion.CONSULTAR_PEDIDOS_PENDIENTES,
                    PoliticaAcceso.Accion.EDITAR_PEDIDOS_ABIERTOS));
            case RolesSistema.COCINERO -> { }
            case RolesSistema.CAJERO -> permisos.addAll(EnumSet.of(
                    PoliticaAcceso.Accion.CONSULTAR_PEDIDOS_PENDIENTES,
                    PoliticaAcceso.Accion.OPERAR_MESAS,
                    PoliticaAcceso.Accion.COBRAR_PEDIDOS,
                    PoliticaAcceso.Accion.CONSULTAR_HISTORIAL));
            case RolesSistema.MAITRE -> permisos.addAll(EnumSet.of(
                    PoliticaAcceso.Accion.CONSULTAR_SALAS,
                    PoliticaAcceso.Accion.CONSULTAR_OCUPACION_MESAS,
                    PoliticaAcceso.Accion.CONSULTAR_PLATOS,
                    PoliticaAcceso.Accion.REGISTRAR_PEDIDOS,
                    PoliticaAcceso.Accion.CONSULTAR_PEDIDOS_PENDIENTES,
                    PoliticaAcceso.Accion.EDITAR_PEDIDOS_ABIERTOS,
                    PoliticaAcceso.Accion.OPERAR_MESAS,
                    PoliticaAcceso.Accion.CANCELAR_CUENTA_PENDIENTE));
            case RolesSistema.HOST -> permisos.addAll(EnumSet.of(
                    PoliticaAcceso.Accion.CONSULTAR_SALAS,
                    PoliticaAcceso.Accion.CONSULTAR_OCUPACION_MESAS));
            default -> { }
        }
        return Collections.unmodifiableSet(permisos);
    }

    private static String clave(String rol, PoliticaAcceso.Accion accion) {
        return CatalogoRolesPermisos.claveConfiguracion(rol, accion.name());
    }
}
