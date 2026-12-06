package com.restaurante.shared.dto;

import com.restaurante.shared.seguridad.CatalogoRolesPermisos;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** Matriz de permisos configurados para un rol del sistema. */
public record MatrizPermisosRolDto(
        String rol,
        Map<String, Boolean> permisos
) {
    public MatrizPermisosRolDto {
        if (!CatalogoRolesPermisos.esRolReconocido(rol)) {
            throw new IllegalArgumentException("Rol no reconocido.");
        }
        rol = rol.trim();
        Map<String, Boolean> copia = new LinkedHashMap<>();
        if (permisos != null) {
            for (Map.Entry<String, Boolean> entry : permisos.entrySet()) {
                if (entry.getKey() != null && entry.getValue() != null) {
                    copia.put(entry.getKey().trim(), entry.getValue());
                }
            }
        }
        permisos = Collections.unmodifiableMap(copia);
    }
}
