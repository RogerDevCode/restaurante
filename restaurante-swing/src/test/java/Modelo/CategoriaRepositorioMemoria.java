package Modelo;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Fake en memoria de {@link CategoriaRepositorio} para tests de UI sin BD (Fase 1).
 * La baja es lógica (soft delete) y las asignaciones plato→categoría se rastrean por nombre normalizado.
 */
public final class CategoriaRepositorioMemoria implements CategoriaRepositorio {

    private final Map<Integer, Categoria> porId = new LinkedHashMap<>();
    private final Map<String, Integer> asignacionPorPlato = new HashMap<>();
    private final AtomicInteger secuencia = new AtomicInteger(0);

    public CategoriaRepositorioMemoria sembrar(Categoria... categorias) {
        for (Categoria categoria : categorias) {
            registrar(categoria);
        }
        return this;
    }

    @Override
    public int registrar(Categoria categoria) {
        if (categoria == null || buscarPorNombre(categoria.getNombre()) != null) {
            return -1;
        }
        if (categoria.getId() <= 0) {
            categoria.setId(secuencia.incrementAndGet());
        } else {
            secuencia.accumulateAndGet(categoria.getId(), Math::max);
        }
        categoria.setActivo(true);
        porId.put(categoria.getId(), categoria);
        return categoria.getId();
    }

    @Override
    public boolean modificar(Categoria categoria) {
        if (categoria == null || !porId.containsKey(categoria.getId())) {
            return false;
        }
        porId.put(categoria.getId(), categoria);
        return true;
    }

    @Override
    public boolean eliminar(int id) {
        return cambiarEstadoActivo(id, false);
    }

    @Override
    public List<Categoria> listar() {
        List<Categoria> salida = new ArrayList<>();
        for (Categoria categoria : porId.values()) {
            if (categoria.isActivo()) {
                salida.add(categoria);
            }
        }
        salida.sort(Comparator.comparingInt(Categoria::getOrden).thenComparing(Categoria::getNombre));
        return salida;
    }

    @Override
    public List<Categoria> listarTodas() {
        List<Categoria> salida = new ArrayList<>(porId.values());
        salida.sort(Comparator.comparingInt(Categoria::getOrden).thenComparing(Categoria::getNombre));
        return salida;
    }

    @Override
    public Categoria buscar(int id) {
        return porId.get(id);
    }

    @Override
    public Categoria buscarPorNombre(String nombre) {
        String buscado = PlatosRepositorioMemoria.normalizar(nombre);
        if (buscado.isEmpty()) {
            return null;
        }
        for (Categoria categoria : porId.values()) {
            if (categoria.isActivo() && PlatosRepositorioMemoria.normalizar(categoria.getNombre()).equals(buscado)) {
                return categoria;
            }
        }
        return null;
    }

    @Override
    public Categoria obtenerGeneral() {
        for (Categoria categoria : porId.values()) {
            if (PlatosRepositorioMemoria.normalizar(categoria.getNombre()).equals("general")) {
                categoria.setActivo(true);
                return categoria;
            }
        }
        Categoria general = new Categoria(0, "General", "#808080", 0);
        registrar(general);
        return general;
    }

    @Override
    public boolean cambiarEstadoActivo(int id, boolean activo) {
        Categoria categoria = porId.get(id);
        if (categoria == null) {
            return false;
        }
        categoria.setActivo(activo);
        return true;
    }

    @Override
    public boolean desactivarConReasignacion(int idCategoriaADesactivar, int idCategoriaDestino) {
        if (!porId.containsKey(idCategoriaADesactivar) || !porId.containsKey(idCategoriaDestino)) {
            return false;
        }
        asignacionPorPlato.replaceAll((plato, idCat) -> idCat == idCategoriaADesactivar ? idCategoriaDestino : idCat);
        return cambiarEstadoActivo(idCategoriaADesactivar, false);
    }

    @Override
    public boolean asignarPlato(String nombrePlato, int idCategoria) {
        if (!porId.containsKey(idCategoria) || nombrePlato == null || nombrePlato.isBlank()) {
            return false;
        }
        asignacionPorPlato.put(PlatosRepositorioMemoria.normalizar(nombrePlato), idCategoria);
        return true;
    }

    @Override
    public boolean quitarAsignacionPlato(String nombrePlato) {
        return nombrePlato != null && asignacionPorPlato.remove(PlatosRepositorioMemoria.normalizar(nombrePlato)) != null;
    }

    @Override
    public boolean categoriaEnUso(int idCategoria) {
        return asignacionPorPlato.containsValue(idCategoria);
    }

    @Override
    public int contarPlatosEnCategoria(int idCategoria) {
        int total = 0;
        for (int asignada : asignacionPorPlato.values()) {
            if (asignada == idCategoria) {
                total++;
            }
        }
        return total;
    }
}
