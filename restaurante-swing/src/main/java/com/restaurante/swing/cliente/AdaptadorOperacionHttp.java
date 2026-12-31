package com.restaurante.swing.cliente;

import com.restaurante.shared.dto.AuditoriaPedidoDto;
import com.restaurante.shared.dto.ClienteResumenDto;
import com.restaurante.shared.dto.DashboardGerencialDto;
import com.restaurante.shared.dto.FacturaClienteDto;
import com.restaurante.shared.dto.ItemInventarioDto;
import com.restaurante.shared.dto.ItemVentaProductoDto;
import com.restaurante.shared.dto.LibroVentasDto;
import com.restaurante.shared.dto.MatrizPermisosRolDto;
import com.restaurante.shared.dto.MesoneroDetalleDto;
import com.restaurante.shared.dto.MesoneroResumenDto;
import com.restaurante.shared.dto.MovimientoInventarioDto;
import com.restaurante.shared.dto.PreferenciaTablaDto;
import com.restaurante.shared.dto.RespaldoCreadoDto;
import com.restaurante.shared.dto.ResumenVentasDto;
import com.restaurante.shared.dto.SolicitudCambiarContrasenaDto;
import com.restaurante.shared.dto.SolicitudCrearUsuarioDto;
import com.restaurante.shared.dto.SolicitudInformeDto;
import com.restaurante.shared.dto.SolicitudMesoneroDto;
import com.restaurante.shared.dto.SolicitudMovimientoInventarioDto;
import com.restaurante.shared.dto.TicketAnuladoReporteDto;
import com.restaurante.shared.dto.UsuarioResumenDto;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** Adaptador Swing hacia los endpoints remotos de clientes, usuarios, roles, dashboard y reportes. */
public final class AdaptadorOperacionHttp {

    private final ClienteHttpBackend clienteHttp;
    private final AdaptadorAutenticacionHttp autenticacionHttp;

    public AdaptadorOperacionHttp(ClienteHttpBackend clienteHttp, AdaptadorAutenticacionHttp autenticacionHttp) {
        this.clienteHttp = Objects.requireNonNull(clienteHttp, "clienteHttp es obligatorio");
        this.autenticacionHttp = Objects.requireNonNull(autenticacionHttp, "autenticacionHttp es obligatorio");
    }

    public List<ClienteResumenDto> buscarClientes(String criterio) {
        return clienteHttp.buscarClientes(tokenActivo(), criterio);
    }

    public List<FacturaClienteDto> listarFacturasCliente(String criterio) {
        return clienteHttp.listarFacturasCliente(tokenActivo(), criterio);
    }

    public List<FacturaClienteDto> listarFacturasRecientesDelDia() {
        return clienteHttp.listarFacturasRecientesDelDia(tokenActivo());
    }

    public List<UsuarioResumenDto> listarUsuarios() {
        return clienteHttp.listarUsuarios(tokenActivo());
    }

    /** Consulta la respuesta completa de salud de {@code /api/v1/health} (vacío si no está disponible). */
    public Optional<com.restaurante.shared.dto.RespuestaSaludDto> consultarSaludSegura() {
        try {
            return Optional.ofNullable(clienteHttp.consultarSalud());
        } catch (RuntimeException ex) {
            return Optional.empty();
        }
    }

    /** Consulta la versión de migración de BD reportada por {@code /api/v1/health} (null si no está disponible). */
    public Integer consultarVersionEsquemaBd() {
        return consultarSaludSegura().map(com.restaurante.shared.dto.RespuestaSaludDto::versionEsquemaBd).orElse(null);
    }

    public UsuarioResumenDto crearUsuario(String nombre, String correo, String pass, String rol) {
        return clienteHttp.crearUsuario(tokenActivo(), new SolicitudCrearUsuarioDto(nombre, correo, pass, rol));
    }

    public void cambiarContrasenaUsuario(int idUsuario, String nuevaContrasena) {
        clienteHttp.cambiarContrasenaUsuario(tokenActivo(), idUsuario,
                new SolicitudCambiarContrasenaDto(nuevaContrasena));
    }

    public void cambiarEstadoUsuario(int idUsuario, boolean activo) {
        clienteHttp.cambiarEstadoUsuario(tokenActivo(), idUsuario, activo);
    }

    public void eliminarUsuario(int idUsuario) {
        clienteHttp.eliminarUsuario(tokenActivo(), idUsuario);
    }

    public MatrizPermisosRolDto obtenerPermisosRol(String rol) {
        return clienteHttp.obtenerPermisosRol(tokenActivo(), rol);
    }

    public MatrizPermisosRolDto guardarPermisosRol(String rol, Map<String, Boolean> permisos) {
        return clienteHttp.guardarPermisosRol(tokenActivo(), rol, new MatrizPermisosRolDto(rol, permisos));
    }

    public DashboardGerencialDto obtenerDashboardGerencial() {
        return clienteHttp.obtenerDashboardGerencial(tokenActivo());
    }

    public ResumenVentasDto obtenerResumenVentas(String desde, String hasta, String usuario) {
        return clienteHttp.obtenerResumenVentas(tokenActivo(), desde, hasta, usuario);
    }

    public List<com.restaurante.shared.dto.ItemEstadisticaMesoneroDto> listarEstadisticasMesoneros(
            java.time.LocalDate desde, java.time.LocalDate hasta) {
        return clienteHttp.listarEstadisticasMesoneros(tokenActivo(), desde, hasta);
    }

    /** Descarga el informe ya generado por el backend (CSV/PDF); la emisión queda auditada en el servidor. */
    public ClienteHttpBackend.InformeDescargado descargarInforme(SolicitudInformeDto solicitud) {
        return clienteHttp.descargarInforme(tokenActivo(), solicitud);
    }

    public LibroVentasDto consultarLibroVentas(int ano, int mes, String periodo) {
        return clienteHttp.consultarLibroVentas(tokenActivo(), ano, mes, periodo);
    }

    public List<TicketAnuladoReporteDto> consultarTicketsAnulados(
            String desde, String hasta, Integer numMesa, String usuario, String tipo, String q) {
        return clienteHttp.consultarTicketsAnulados(tokenActivo(), desde, hasta, numMesa, usuario, tipo, q);
    }

    public List<String> listarUsuariosAnulados() {
        return clienteHttp.listarUsuariosAnulados(tokenActivo());
    }

    public List<AuditoriaPedidoDto> listarAuditoriaPedidos(Integer idPedido, int limite) {
        return clienteHttp.listarAuditoriaPedidos(tokenActivo(), idPedido, limite);
    }

    public boolean registrarAuditoriaPedido(int idPedido, String accion, String motivo, String usuario) {
        return clienteHttp.registrarAuditoriaPedido(
                tokenActivo(),
                new com.restaurante.shared.dto.SolicitudRegistrarAuditoriaPedidoDto(idPedido, accion, motivo, usuario));
    }

    public List<MesoneroResumenDto> listarMesonerosActivos() {
        return clienteHttp.listarMesonerosActivos(tokenActivo());
    }

    public List<MesoneroDetalleDto> listarMesonerosTodos() {
        return clienteHttp.listarMesonerosTodos(tokenActivo());
    }

    public MesoneroDetalleDto registrarMesonero(
            String nombreCompleto, String cedula, String telefono, boolean activo) {
        return registrarMesonero(nombreCompleto, cedula, telefono, activo, null);
    }

    public MesoneroDetalleDto registrarMesonero(
            String nombreCompleto, String cedula, String telefono, boolean activo, String pin) {
        return clienteHttp.registrarMesonero(
                tokenActivo(), new SolicitudMesoneroDto(nombreCompleto, cedula, telefono, activo, pin));
    }

    public MesoneroDetalleDto modificarMesonero(
            int idMesonero, String nombreCompleto, String cedula, String telefono, boolean activo) {
        return modificarMesonero(idMesonero, nombreCompleto, cedula, telefono, activo, null);
    }

    public MesoneroDetalleDto modificarMesonero(
            int idMesonero, String nombreCompleto, String cedula, String telefono, boolean activo, String pin) {
        return clienteHttp.modificarMesonero(
                tokenActivo(), idMesonero, new SolicitudMesoneroDto(nombreCompleto, cedula, telefono, activo, pin));
    }

    public void cambiarEstadoMesonero(int idMesonero, boolean activo) {
        clienteHttp.cambiarEstadoMesonero(tokenActivo(), idMesonero, activo);
    }

    public void eliminarMesonero(int idMesonero) {
        clienteHttp.eliminarMesonero(tokenActivo(), idMesonero);
    }

    public Optional<String> cargarPreferenciaTabla(String clave) {
        return clienteHttp.cargarPreferenciaTabla(tokenActivo(), clave)
                .map(PreferenciaTablaDto::layoutJson)
                .filter(s -> !s.isBlank());
    }

    public void guardarPreferenciaTabla(String clave, String layoutJson) {
        clienteHttp.guardarPreferenciaTabla(tokenActivo(), clave, layoutJson);
    }

    public List<ItemInventarioDto> listarInventario() {
        return clienteHttp.listarInventario(tokenActivo());
    }

    public List<ItemVentaProductoDto> listarVentasPorProducto(
            java.time.LocalDate desde, java.time.LocalDate hasta, boolean soloControlStock) {
        return clienteHttp.listarVentasPorProducto(tokenActivo(), desde, hasta, soloControlStock);
    }

    public List<MovimientoInventarioDto> listarMovimientosInventario(Integer idPlato, int limite) {
        return clienteHttp.listarMovimientosInventario(tokenActivo(), idPlato, limite);
    }

    public MovimientoInventarioDto registrarMovimientoInventario(SolicitudMovimientoInventarioDto solicitud) {
        return clienteHttp.registrarMovimientoInventario(tokenActivo(), solicitud);
    }

    public RespaldoCreadoDto crearRespaldo() {
        return clienteHttp.crearRespaldo(tokenActivo());
    }

    private String tokenActivo() {
        String token = autenticacionHttp.tokenActual();
        if (token == null || token.isBlank()) {
            throw new IllegalStateException("No hay sesión remota activa.");
        }
        return token;
    }
}
