package Modelo;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/** Fake en memoria de {@link SalasRepositorio} para tests de UI sin BD (Fase 1). */
public final class SalasRepositorioMemoria implements SalasRepositorio {

    private final Map<Integer, Salas> porId = new LinkedHashMap<>();
    private final AtomicInteger secuencia = new AtomicInteger(0);

    public SalasRepositorioMemoria sembrar(Salas... salas) {
        for (Salas sala : salas) {
            registrar(sala);
        }
        return this;
    }

    @Override
    public boolean registrar(Salas sala) {
        if (sala == null) {
            return false;
        }
        if (sala.getId() <= 0) {
            sala.setId(secuencia.incrementAndGet());
        } else {
            secuencia.accumulateAndGet(sala.getId(), Math::max);
        }
        porId.put(sala.getId(), sala);
        return true;
    }

    @Override
    public List<Salas> listar() {
        return new ArrayList<>(porId.values());
    }

    @Override
    public boolean eliminar(int id) {
        return porId.remove(id) != null;
    }

    @Override
    public boolean modificar(Salas sala) {
        if (sala == null || !porId.containsKey(sala.getId())) {
            return false;
        }
        porId.put(sala.getId(), sala);
        return true;
    }
}
