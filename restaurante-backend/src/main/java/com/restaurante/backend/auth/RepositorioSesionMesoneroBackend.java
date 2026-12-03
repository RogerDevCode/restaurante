package com.restaurante.backend.auth;

import java.util.Optional;

/** Lectura de la clave PWA HMAC y del estado actual del mesonero. */
public interface RepositorioSesionMesoneroBackend {
    Optional<String> claveActualHex();
    Optional<String> nombreMesoneroActivo(int idMesonero);
}
