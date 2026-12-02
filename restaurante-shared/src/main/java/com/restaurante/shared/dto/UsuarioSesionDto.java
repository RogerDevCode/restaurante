package com.restaurante.shared.dto;

import java.util.LinkedHashSet;
import java.util.Set;

/** Datos públicos del usuario autenticado, su caja y sus permisos efectivos de aplicación. */
public record UsuarioSesionDto(
        int id,
        String nombre,
        String correo,
        String rol,
        String caja,
        Set<String> permisos
) {
    public UsuarioSesionDto {
        if (id <= 0) {
            throw new IllegalArgumentException("id debe ser positivo");
        }
        if (nombre == null || nombre.isBlank()) {
            throw new IllegalArgumentException("nombre es obligatorio");
        }
        if (rol == null || rol.isBlank()) {
            throw new IllegalArgumentException("rol es obligatorio");
        }
        correo = (correo == null) ? "" : correo.trim();
        caja = (caja == null || caja.isBlank()) ? "" : caja.trim();
        permisos = sanearPermisos(permisos);
    }

    private static Set<String> sanearPermisos(Set<String> origen) {
        if (origen == null || origen.isEmpty()) {
            return Set.of();
        }
        Set<String> limpios = new LinkedHashSet<>();
        for (String p : origen) {
            if (p != null && !p.isBlank()) {
                limpios.add(p.trim());
            }
        }
        return Set.copyOf(limpios);
    }
}
