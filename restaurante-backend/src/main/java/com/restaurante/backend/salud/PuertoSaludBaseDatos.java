package com.restaurante.backend.salud;

/** Puerto de verificación de conectividad hacia la base de datos. */
@FunctionalInterface
public interface PuertoSaludBaseDatos {

    boolean estaDisponible();
}
