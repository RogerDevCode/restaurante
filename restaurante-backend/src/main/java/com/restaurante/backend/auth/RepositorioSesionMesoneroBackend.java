package com.restaurante.backend.auth;

import java.util.Optional;

/** Lectura/aseguramiento de la clave PWA HMAC y búsqueda del estado actual del mesonero. */
public interface RepositorioSesionMesoneroBackend {

    record MesoneroActivoRow(int id, String cedula, String nombre, String pinHash) {
        public MesoneroActivoRow(int id, String cedula, String nombre) {
            this(id, cedula, nombre, "");
        }
    }

    Optional<String> claveActualHex();

    Optional<String> nombreMesoneroActivo(int idMesonero);

    default Optional<String> asegurarClaveActualHex() {
        return claveActualHex();
    }

    /** Lista los mesoneros activos con su hash PBKDF2 de PIN (si fue enrolado). */
    default java.util.List<MesoneroActivoRow> listarMesonerosActivosConPin() {
        return java.util.List.of();
    }

    default void guardarCorteRevocacionMesonero(int idMesonero, long corteMs) {
    }

    default long obtenerCorteRevocacionMesonero(int idMesonero) {
        return 0L;
    }

    default void registrarTokenMesoneroRevocado(String jti, long expiraEnMs) {
    }

    default boolean esTokenMesoneroRevocado(String jti) {
        return false;
    }
}
