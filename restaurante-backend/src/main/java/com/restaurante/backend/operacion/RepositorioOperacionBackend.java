package com.restaurante.backend.operacion;

import com.restaurante.shared.dto.AuditoriaPedidoDto;
import com.restaurante.shared.dto.ClienteResumenDto;
import com.restaurante.shared.dto.DashboardGerencialDto;
import com.restaurante.shared.dto.FacturaClienteDto;
import com.restaurante.shared.dto.ItemCocinaDto;
import com.restaurante.shared.dto.ItemEstadisticaMesoneroDto;
import com.restaurante.shared.dto.ItemInventarioDto;
import com.restaurante.shared.dto.ItemVentaProductoDto;
import com.restaurante.shared.dto.MesoneroDetalleDto;
import com.restaurante.shared.dto.MesoneroResumenDto;
import com.restaurante.shared.dto.MovimientoInventarioDto;
import com.restaurante.shared.dto.PreferenciaTablaDto;
import com.restaurante.shared.dto.RegistroLibroVentaDto;
import com.restaurante.shared.dto.ResumenVentasDto;
import com.restaurante.shared.dto.SolicitudMesoneroDto;
import com.restaurante.shared.dto.SolicitudMovimientoInventarioDto;
import com.restaurante.shared.dto.TicketAnuladoReporteDto;
import com.restaurante.shared.dto.UsuarioResumenDto;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Contrato de persistencia para operación, clientes, usuarios, dashboard, reportes y KDS. */
public interface RepositorioOperacionBackend {

    List<ClienteResumenDto> buscarClientes(String criterio);

    List<FacturaClienteDto> listarFacturasCliente(String criterio);

    List<FacturaClienteDto> listarFacturasRecientesDelDia();

    List<UsuarioResumenDto> listarUsuarios();

    boolean existeCorreoUsuario(String correoNormalizado);

    int crearUsuario(String nombre, String correoNormalizado, String hashContrasena, String rol);

    boolean cambiarContrasenaUsuario(int idUsuario, String nuevoHash);

    boolean cambiarEstadoUsuario(int idUsuario, boolean activo);

    boolean eliminarUsuario(int idUsuario);

    boolean esAdministradorPrimario(int idUsuario);

    Map<String, String> obtenerMatrizPermisosConfig();

    void guardarPermisosRol(Map<String, String> clavesValores);

    DashboardGerencialDto obtenerDashboardGerencial();

    ResumenVentasDto obtenerResumenVentas(LocalDate desde, LocalDate hasta, String usuarioEmisor);

    List<RegistroLibroVentaDto> consultarLibroVentas(LocalDate desde, LocalDate hasta);

    List<TicketAnuladoReporteDto> consultarTicketsAnulados(
            LocalDate desde, LocalDate hasta, Integer numMesa, String usuario, String tipo, String textoBusqueda);

    List<String> listarUsuariosInvolucradosAnulados();

    List<AuditoriaPedidoDto> listarAuditoriaPedidos(Integer idPedido, int limite);

    default boolean registrarAuditoriaPedido(int idPedido, String accion, String motivo, String usuario) {
        return true;
    }

    List<MesoneroResumenDto> listarMesonerosActivos();

    List<MesoneroDetalleDto> listarMesonerosTodos();

    MesoneroDetalleDto registrarMesonero(SolicitudMesoneroDto solicitud);

    MesoneroDetalleDto modificarMesonero(int id, SolicitudMesoneroDto solicitud);

    void cambiarEstadoMesonero(int id, boolean activo);

    void eliminarMesonero(int id);

    List<ComandaCocinaRow> listarComandasPendientesCocina();

    Optional<PreferenciaTablaDto> cargarPreferenciaTabla(int usuarioId, String tablaClave);

    void guardarPreferenciaTabla(int usuarioId, String tablaClave, String layoutJson);

    Map<String, String> cargarClavesPrefijo(String prefijo);

    void guardarClaveSistema(String clave, String valor);

    List<ItemInventarioDto> listarInventario();

    MovimientoInventarioDto registrarMovimientoInventario(SolicitudMovimientoInventarioDto solicitud, String usuario);

    List<MovimientoInventarioDto> listarMovimientosInventario(Integer idPlato, int limite);

    List<ItemVentaProductoDto> listarVentasPorProducto(LocalDate desde, LocalDate hasta, boolean soloControlStock);

    default List<ItemEstadisticaMesoneroDto> listarEstadisticasMesoneros(LocalDate desde, LocalDate hasta) {
        return List.of();
    }

    record ComandaCocinaRow(
            int idPedido,
            int numMesa,
            String tipoPedido,
            String sala,
            String mesonero,
            long minutosTranscurridos,
            List<ItemCocinaDto> items
    ) {
    }
}
