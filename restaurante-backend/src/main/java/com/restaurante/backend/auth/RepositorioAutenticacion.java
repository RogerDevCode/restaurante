package com.restaurante.backend.auth;

import java.util.Optional;
import java.util.Set;

/** Puerto de acceso a datos de autenticación, bloqueo transaccional y permisos de rol. */
public interface RepositorioAutenticacion {

    Optional<UsuarioAuthRegistro> buscarPorIdentificador(String identificador);

    Optional<UsuarioAuthRegistro> buscarPorId(int usuarioId);

    boolean estaBloqueado(int usuarioId, long ahoraMs);

    void registrarIntentoFallidoAtomico(int usuarioId, int maxIntentos, long duracionBloqueoMs, long ahoraMs);

    void limpiarIntentos(int usuarioId);

    void actualizarHashPasswordSiCoincide(int usuarioId, String passwordEsperada, String hashActualizado);

    Set<String> cargarPermisosRol(String rol);

    default void guardarCorteRevocacionUsuario(int usuarioId, long corteMs) {
    }

    default long obtenerCorteRevocacionUsuario(int usuarioId) {
        return 0L;
    }

    default void guardarCorteRevocacionRol(String rol, long corteMs) {
    }

    default long obtenerCorteRevocacionRol(String rol) {
        return 0L;
    }

    default void registrarTokenRevocado(String idToken, long expiraEnMs) {
    }

    default boolean esTokenRevocado(String idToken) {
        return false;
    }

    record UsuarioAuthRegistro(
            int id,
            String nombre,
            String correo,
            String passwordGuardada,
            String rol,
            boolean activo
    ) { }
}
