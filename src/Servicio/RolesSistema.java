package Servicio;

import com.restaurante.shared.seguridad.CatalogoRolesPermisos;
import java.util.List;

/** Roles canónicos de acceso; delega la definición compartida a {@link CatalogoRolesPermisos}. */
public final class RolesSistema {
    public static final String ADMINISTRADOR = CatalogoRolesPermisos.ROL_ADMINISTRADOR;
    public static final String ASISTENTE = CatalogoRolesPermisos.ROL_ASISTENTE;
    public static final String MESONERO = CatalogoRolesPermisos.ROL_MESONERO;
    public static final String COCINERO = CatalogoRolesPermisos.ROL_COCINERO;
    public static final String CAJERO = CatalogoRolesPermisos.ROL_CAJERO;
    public static final String MAITRE = CatalogoRolesPermisos.ROL_MAITRE;
    public static final String HOST = CatalogoRolesPermisos.ROL_HOST;

    private RolesSistema() { }

    public static List<String> todos() {
        return CatalogoRolesPermisos.todosLosRoles();
    }

    public static boolean reconocido(String rol) {
        return CatalogoRolesPermisos.esRolReconocido(rol);
    }

    public static String clave(String rol) {
        return CatalogoRolesPermisos.claveRol(rol);
    }
}
