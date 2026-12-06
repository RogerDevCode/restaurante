package com.restaurante.swing.cliente;

import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * Conserva la clave de idempotencia de una operación Swing mientras su payload no cambie.
 *
 * <p>Un reintento tras un timeout debe reenviar exactamente la misma clave para que el backend
 * reconozca la repetición; si el operador modifica el payload se estrena una clave nueva. El
 * espacio separa operaciones distintas (cobro, anulación, cierre) y la huella identifica el
 * contenido exacto de la solicitud.</p>
 */
public final class GestorClaveIdempotencia {

    private final ConcurrentMap<String, ClavePendiente> pendientes = new ConcurrentHashMap<>();

    private record ClavePendiente(String huella, String clave) { }

    /** Devuelve la clave vigente para la huella indicada, generándola si es la primera vez o cambió. */
    public String clavePara(String espacio, String huella) {
        validar(espacio, "espacio");
        validar(huella, "huella");
        return pendientes.compute(espacio, (k, actual) -> actual != null && actual.huella().equals(huella)
                ? actual : new ClavePendiente(huella, UUID.randomUUID().toString())).clave();
    }

    /** Descarta la clave de un espacio completo; la próxima operación estrenará clave. */
    public void olvidar(String espacio) {
        validar(espacio, "espacio");
        pendientes.remove(espacio);
    }

    /** Descarta la clave solo si la huella sigue siendo la misma que se reintentó. */
    public void olvidar(String espacio, String huella) {
        validar(espacio, "espacio");
        validar(huella, "huella");
        pendientes.computeIfPresent(espacio, (k, actual) -> actual.huella().equals(huella) ? null : actual);
    }

    private static void validar(String valor, String nombre) {
        Objects.requireNonNull(valor, nombre + " es obligatorio");
        if (valor.isBlank()) throw new IllegalArgumentException(nombre + " no puede estar en blanco.");
    }
}
