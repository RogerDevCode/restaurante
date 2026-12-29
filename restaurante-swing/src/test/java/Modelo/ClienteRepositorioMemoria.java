package Modelo;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Fake en memoria de {@link ClienteRepositorio} para tests de UI sin BD (Fase 1).
 * Las facturas por cliente se devuelven vacías: para esos casos usar el fake de pedidos.
 */
public final class ClienteRepositorioMemoria implements ClienteRepositorio {

    private final Map<String, Cliente> porDocumento = new LinkedHashMap<>();
    private final AtomicInteger secuencia = new AtomicInteger(0);
    private java.util.function.BiFunction<java.time.LocalDate, java.time.LocalDate, List<com.restaurante.shared.dto.ItemEstadisticaMesoneroDto>> proveedorMesoneros =
            (d, h) -> List.of();

    public ClienteRepositorioMemoria conEstadisticasMesoneros(
            java.util.function.BiFunction<java.time.LocalDate, java.time.LocalDate, List<com.restaurante.shared.dto.ItemEstadisticaMesoneroDto>> proveedor) {
        this.proveedorMesoneros = proveedor != null ? proveedor : (d, h) -> List.of();
        return this;
    }

    public ClienteRepositorioMemoria sembrar(Cliente... clientes) {
        for (Cliente cliente : clientes) {
            guardarOActualizar(cliente);
        }
        return this;
    }

    @Override
    public boolean guardarOActualizar(Cliente cliente) {
        if (cliente == null || cliente.getDocumento() == null || cliente.getDocumento().isBlank()) {
            return false;
        }
        if (cliente.getId() <= 0) {
            cliente.setId(secuencia.incrementAndGet());
        } else {
            secuencia.accumulateAndGet(cliente.getId(), Math::max);
        }
        porDocumento.put(normalizarDocumento(cliente.getDocumento()), cliente);
        return true;
    }

    @Override
    public List<Cliente> buscarClientes(String criterio) {
        String buscado = criterio == null ? "" : criterio.trim().toLowerCase();
        List<Cliente> salida = new ArrayList<>();
        for (Cliente cliente : porDocumento.values()) {
            if (buscado.isEmpty()
                    || contiene(cliente.getDocumento(), buscado)
                    || contiene(cliente.getNombre(), buscado)
                    || contiene(cliente.getTelefono(), buscado)) {
                salida.add(cliente);
            }
        }
        return salida;
    }

    @Override
    public Cliente buscarPorDocumento(String documento) {
        if (documento == null || documento.isBlank()) {
            return null;
        }
        return porDocumento.get(normalizarDocumento(documento));
    }

    @Override
    public List<Pedidos> listarFacturasCliente(String documentoOCriterio) {
        return List.of();
    }

    @Override
    public List<Pedidos> listarFacturasRecientesDelDia() {
        return List.of();
    }

    @Override
    public EstadisticasDashboard obtenerEstadisticasDashboard() {
        EstadisticasDashboard estadisticas = new EstadisticasDashboard();
        estadisticas.setTotalClientes(porDocumento.size());
        return estadisticas;
    }

    @Override
    public List<com.restaurante.shared.dto.ItemEstadisticaMesoneroDto> listarEstadisticasMesoneros(
            java.time.LocalDate desde, java.time.LocalDate hasta) {
        return proveedorMesoneros.apply(desde, hasta);
    }

    private static boolean contiene(String valor, String buscadoMinusculas) {
        return valor != null && valor.toLowerCase().contains(buscadoMinusculas);
    }

    private static String normalizarDocumento(String documento) {
        return documento.trim().toUpperCase();
    }
}
