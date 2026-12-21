package Modelo;

import java.util.Map;

/**
 * Contrato de repositorio para el almacenamiento clave-valor de las configuraciones del sistema.
 */
public interface ConfiguracionRepositorio {

    /**
     * Obtiene el valor textual asociado a la clave, o el valor por defecto si no existe.
     */
    String obtener(String clave, String valorPorDefecto);

    /** Lectura estricta para decisiones exclusivas: los fallos de almacenamiento deben propagarse. */
    default String obtenerEstrictamente(String clave, String valorPorDefecto) {
        return obtener(clave, valorPorDefecto);
    }

    /**
     * Sustituye el valor únicamente si aún coincide con el observado por el llamador.
     * El default serializa repositorios en memoria; JDBC debe implementarlo con una operación atómica.
     */
    default boolean compararYActualizar(String clave, String valorEsperado, String valorNuevo) {
        synchronized (this) {
            String actual = obtenerEstrictamente(clave, null);
            if (!java.util.Objects.equals(actual, valorEsperado)) return false;
            guardar(clave, valorNuevo);
            return true;
        }
    }

    /** Elimina el valor solo si aún pertenece a la operación que lo leyó. */
    default boolean compararYEliminar(String clave, String valorEsperado) {
        synchronized (this) {
            String actual = obtenerEstrictamente(clave, null);
            if (!java.util.Objects.equals(actual, valorEsperado) || actual == null) return false;
            eliminar(clave);
            return true;
        }
    }

    /**
     * Guarda o actualiza un par clave-valor.
     */
    void guardar(String clave, String valor);

    /**
     * Obtiene todos los pares clave-valor almacenados en la base de datos.
     */
    Map<String, String> obtenerTodos();

    /**
     * Guarda o actualiza un conjunto de pares clave-valor en una sola operación.
     */
    void guardarVarios(Map<String, String> configuraciones);

    /**
     * Guarda un lote usando la conexión y transacción controladas por el llamador.
     * Las implementaciones no JDBC pueden conservar el comportamiento de lote existente.
     */
    default void guardarVarios(java.sql.Connection conexion, Map<String, String> configuraciones)
            throws java.sql.SQLException {
        guardarVarios(configuraciones);
    }

    /**
     * Verifica si una clave existe en el almacenamiento.
     */
    boolean existe(String clave);

    /**
     * Elimina una clave del almacenamiento.
     */
    void eliminar(String clave);

    /**
     * Obtiene la fecha/hora en que fue actualizada la clave, o null si no existe.
     */
    default java.sql.Timestamp obtenerFechaActualizacion(String clave) {
        return null;
    }
}
