package Modelo;

import java.sql.Timestamp;
import java.util.LinkedHashMap;
import java.util.Map;

/** Fake en memoria de {@link ConfiguracionRepositorio} (clave/valor) para tests sin BD (Fase 1). */
public final class ConfiguracionRepositorioMemoria implements ConfiguracionRepositorio {

    private final Map<String, String> valores = new LinkedHashMap<>();
    private final Map<String, Timestamp> actualizaciones = new LinkedHashMap<>();

    @Override
    public String obtener(String clave, String valorPorDefecto) {
        return valores.getOrDefault(clave, valorPorDefecto);
    }

    @Override
    public void guardar(String clave, String valor) {
        valores.put(clave, valor);
        actualizaciones.put(clave, new Timestamp(System.currentTimeMillis()));
    }

    @Override
    public Map<String, String> obtenerTodos() {
        return new LinkedHashMap<>(valores);
    }

    @Override
    public void guardarVarios(Map<String, String> configuraciones) {
        if (configuraciones != null) {
            configuraciones.forEach(this::guardar);
        }
    }

    @Override
    public boolean existe(String clave) {
        return valores.containsKey(clave);
    }

    @Override
    public void eliminar(String clave) {
        valores.remove(clave);
        actualizaciones.remove(clave);
    }

    @Override
    public Timestamp obtenerFechaActualizacion(String clave) {
        return actualizaciones.get(clave);
    }
}
