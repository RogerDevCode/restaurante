package com.restaurante.backend.auth;

import java.util.Optional;

/** Lectura/aseguramiento de la clave PWA HMAC y búsqueda del estado actual del mesonero. */
public interface RepositorioSesionMesoneroBackend {

    record MesoneroActivoRow(int id, String cedula, String nombre) { }

    Optional<String> claveActualHex();

    Optional<String> nombreMesoneroActivo(int idMesonero);

    default Optional<String> asegurarClaveActualHex() {
        return claveActualHex();
    }

    default Optional<MesoneroActivoRow> buscarMesoneroActivoPorCodigo(String codigo) {
        if (codigo == null || codigo.isBlank()) {
            return Optional.empty();
        }
        try {
            int id = Integer.parseInt(codigo.trim());
            return nombreMesoneroActivo(id).map(n -> new MesoneroActivoRow(id, String.valueOf(id), n));
        } catch (NumberFormatException ignored) {
            return Optional.empty();
        }
    }

    default void guardarCorteRevocacionMesonero(int idMesonero, long corteMs) {
    }

    default long obtenerCorteRevocacionMesonero(int idMesonero) {
        return 0L;
    }
}
