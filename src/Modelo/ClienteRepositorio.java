package Modelo;

import com.restaurante.shared.dto.ItemEstadisticaMesoneroDto;
import java.time.LocalDate;
import java.util.List;

public interface ClienteRepositorio {
    boolean guardarOActualizar(Cliente cliente);
    List<Cliente> buscarClientes(String criterio);
    Cliente buscarPorDocumento(String documento);
    List<Pedidos> listarFacturasCliente(String documentoOCriterio);
    default List<Pedidos> listarFacturasRecientesDelDia() {
        return List.of();
    }
    EstadisticasDashboard obtenerEstadisticasDashboard();
    default List<ItemEstadisticaMesoneroDto> listarEstadisticasMesoneros(LocalDate desde, LocalDate hasta) {
        return List.of();
    }
}
