package Modelo;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Fake en memoria de {@link PlatosRepositorio} para tests de UI sin BD (Fase 1 del plan de cobertura).
 * Semántica CRUD real: alta con id correlativo, baja lógica (soft delete), reactivación y búsqueda
 * por nombre normalizado. Los objetos se guardan por referencia, como los fakes legados de <code>test/</code>.
 */
public final class PlatosRepositorioMemoria implements PlatosRepositorio {

    private final Map<Integer, Platos> porId = new LinkedHashMap<>();
    private final AtomicInteger secuencia = new AtomicInteger(0);

    /** Atajo de siembra para tests: registra cada plato devolviendo esta misma instancia. */
    public PlatosRepositorioMemoria sembrar(Platos... platos) {
        for (Platos plato : platos) {
            registrar(plato);
        }
        return this;
    }

    @Override
    public boolean registrar(Platos plato) {
        if (plato == null || buscarActivoPorNombre(plato.getNombre()).isPresent()) {
            return false;
        }
        if (plato.getId() <= 0) {
            plato.setId(secuencia.incrementAndGet());
        } else {
            secuencia.accumulateAndGet(plato.getId(), Math::max);
        }
        plato.setActivo(true);
        porId.put(plato.getId(), plato);
        return true;
    }

    @Override
    public List<Platos> listarPorFecha(String nombre, String fecha) {
        List<Platos> salida = new ArrayList<>();
        for (Platos plato : porId.values()) {
            if (!plato.isActivo()) {
                continue;
            }
            if (nombre != null && !nombre.isBlank()
                    && (plato.getNombre() == null || !plato.getNombre().toLowerCase().contains(nombre.trim().toLowerCase()))) {
                continue;
            }
            if (fecha != null && !fecha.isBlank() && !fecha.equals(plato.getFecha())) {
                continue;
            }
            salida.add(plato);
        }
        return salida;
    }

    @Override
    public List<Platos> listarPlatosParaVenta(String nombre, String fecha) {
        return listarPorFecha(nombre, fecha);
    }

    @Override
    public boolean modificar(Platos plato) {
        if (plato == null || !porId.containsKey(plato.getId())) {
            return false;
        }
        porId.put(plato.getId(), plato);
        return true;
    }

    @Override
    public boolean desactivar(int id) {
        Platos plato = porId.get(id);
        if (plato == null) {
            return false;
        }
        plato.setActivo(false);
        return true;
    }

    @Override
    public boolean eliminar(int id) {
        return desactivar(id);
    }

    @Override
    public boolean reactivar(int id) {
        Platos plato = porId.get(id);
        if (plato == null) {
            return false;
        }
        plato.setActivo(true);
        return true;
    }

    @Override
    public List<Platos> listarInactivos() {
        List<Platos> salida = new ArrayList<>();
        for (Platos plato : porId.values()) {
            if (!plato.isActivo()) {
                salida.add(plato);
            }
        }
        return salida;
    }

    @Override
    public Optional<Platos> buscarActivoPorNombre(String nombre) {
        String buscado = normalizar(nombre);
        if (buscado.isEmpty()) {
            return Optional.empty();
        }
        return porId.values().stream()
                .filter(Platos::isActivo)
                .filter(plato -> normalizar(plato.getNombre()).equals(buscado))
                .findFirst();
    }

    /** Búsqueda directa por id (incluye inactivos); apoyo de aserciones en tests. */
    public Optional<Platos> buscarPorId(int id) {
        return Optional.ofNullable(porId.get(id));
    }

    static String normalizar(String texto) {
        return texto == null ? "" : texto.trim().toLowerCase();
    }
}
