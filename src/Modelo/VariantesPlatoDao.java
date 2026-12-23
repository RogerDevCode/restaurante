package Modelo;

import com.restaurante.shared.dto.GrupoVarianteDto;
import com.restaurante.shared.dto.OpcionVarianteDto;
import com.restaurante.shared.dto.SolicitudGuardarGrupoVarianteDto;
import com.restaurante.shared.dto.SolicitudGuardarOpcionVarianteDto;
import com.restaurante.shared.error.ExcepcionApi;
import com.restaurante.shared.variantes.CompositorVariantesPlato;
import com.restaurante.shared.variantes.ValidadorVariantesPlato;
import infraestructura.ProveedorConexionJdbc;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Acceso a datos del catálogo de variantes por plato (V24):
 * grupos (`plato_grupo_variantes`) y opciones (`plato_variante_opcion`), sin precio ni stock.
 */
public class VariantesPlatoDao {

    private final ProveedorConexionJdbc conexiones;

    public VariantesPlatoDao() {
        this(new ProveedorConexionJdbc());
    }

    public VariantesPlatoDao(ProveedorConexionJdbc conexiones) {
        if (conexiones == null) {
            throw ErrorAplicacionException.validacion("El proveedor de conexiones es obligatorio.");
        }
        this.conexiones = conexiones;
    }

    public List<GrupoVarianteDto> listarActivosPorPlato(int idPlato) {
        validarIdPlato(idPlato);
        try (Connection conexion = conexiones.getConnection()) {
            return listarActivosPorPlato(conexion, idPlato);
        } catch (SQLException ex) {
            throw new DataAccessException("No se pudieron consultar las variantes del plato.", ex);
        }
    }

    public List<GrupoVarianteDto> listarTodosPorPlato(int idPlato) {
        validarIdPlato(idPlato);
        try (Connection conexion = conexiones.getConnection()) {
            return cargarPorPlato(conexion, idPlato, false);
        } catch (SQLException ex) {
            throw new DataAccessException("No se pudieron consultar todas las variantes del plato.", ex);
        }
    }

    public static List<GrupoVarianteDto> listarActivosPorPlato(Connection conexion, int idPlato) throws SQLException {
        validarIdPlato(idPlato);
        return cargarPorPlato(conexion, idPlato, true);
    }

    public String componerSnapshot(int idPlato, List<Integer> idsOpciones) {
        if (idsOpciones == null || idsOpciones.isEmpty()) {
            return "";
        }
        try (Connection conexion = conexiones.getConnection()) {
            return componerSnapshot(conexion, idPlato, idsOpciones);
        } catch (SQLException ex) {
            throw new DataAccessException("No se pudo componer el snapshot de variantes del plato.", ex);
        }
    }

    public static String componerSnapshot(Connection conexion, int idPlato, List<Integer> idsOpciones)
            throws SQLException {
        if (idsOpciones == null || idsOpciones.isEmpty()) {
            return "";
        }
        validarIdPlato(idPlato);
        List<GrupoVarianteDto> grupos = cargarPorPlato(conexion, idPlato, false);
        Map<Integer, Integer> grupoPorOpcion = new HashMap<>();
        for (GrupoVarianteDto grupo : grupos) {
            for (OpcionVarianteDto opcion : grupo.opciones()) {
                grupoPorOpcion.put(opcion.id(), grupo.id());
            }
        }
        Map<Integer, List<Integer>> seleccionPorGrupo = new HashMap<>();
        for (Integer idOpcion : idsOpciones) {
            Integer idGrupo = idOpcion == null ? null : grupoPorOpcion.get(idOpcion);
            if (idGrupo == null) {
                throw ErrorAplicacionException.validacion(
                        "La opción de variante " + idOpcion + " no pertenece a ningún grupo de este plato.");
            }
            seleccionPorGrupo.computeIfAbsent(idGrupo, clave -> new ArrayList<>()).add(idOpcion);
        }
        try {
            return CompositorVariantesPlato.componer(grupos, seleccionPorGrupo);
        } catch (ExcepcionApi ex) {
            throw ErrorAplicacionException.validacion(ex.getMessage());
        }
    }

    public int guardarGrupo(SolicitudGuardarGrupoVarianteDto solicitud) {
        if (solicitud == null) {
            throw ErrorAplicacionException.validacion("La solicitud del grupo de variantes es obligatoria.");
        }
        validarIdPlato(solicitud.idPlato());
        String nombre = validarNombre(solicitud.nombre());
        if (solicitud.seleccion() == null) {
            throw ErrorAplicacionException.validacion("El tipo de selección del grupo de variantes es obligatorio.");
        }
        boolean esAlta = solicitud.id() == null || solicitud.id() <= 0;
        String sql = esAlta
                ? "INSERT INTO plato_grupo_variantes (id_plato, nombre, seleccion, orden, activo) VALUES (?, ?, ?, ?, ?)"
                : "UPDATE plato_grupo_variantes SET nombre = ?, seleccion = ?, orden = ?, activo = ? WHERE id = ?";
        try (Connection conexion = conexiones.getConnection();
             PreparedStatement sentencia = conexion.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            int indice = 1;
            if (esAlta) {
                sentencia.setInt(indice++, solicitud.idPlato());
            }
            sentencia.setString(indice++, nombre);
            sentencia.setString(indice++, solicitud.seleccion().name());
            sentencia.setInt(indice++, solicitud.orden());
            sentencia.setInt(indice++, solicitud.activo() ? 1 : 0);
            if (!esAlta) {
                sentencia.setInt(indice, solicitud.id());
            }
            if (sentencia.executeUpdate() != 1) {
                throw new DataAccessException("No se pudo guardar el grupo de variantes.");
            }
            if (esAlta) {
                try (ResultSet claves = sentencia.getGeneratedKeys()) {
                    if (!claves.next()) {
                        throw new DataAccessException("La base de datos no devolvió el ID del grupo de variantes.");
                    }
                    return claves.getInt(1);
                }
            }
            return solicitud.id();
        } catch (SQLException ex) {
            if (esAlta && ex.getErrorCode() == 1062) {
                Integer idReactivado = intentarReactivarGrupoInactivo(solicitud.idPlato(), nombre,
                        solicitud.seleccion(), solicitud.orden(), solicitud.activo());
                if (idReactivado != null) {
                    return idReactivado;
                }
            }
            throw traducirError(ex, "Ya existe un grupo de variantes con ese nombre para este plato.");
        }
    }

    private Integer intentarReactivarGrupoInactivo(
            int idPlato, String nombre, GrupoVarianteDto.Seleccion seleccion, int orden, boolean activo) {
        String sqlBuscar = "SELECT id FROM plato_grupo_variantes WHERE id_plato = ? AND nombre_clave = ? AND activo = 0 LIMIT 1";
        String sqlReactivar = "UPDATE plato_grupo_variantes SET nombre = ?, seleccion = ?, orden = ?, activo = ? WHERE id = ?";
        try (Connection conexion = conexiones.getConnection();
             PreparedStatement buscar = conexion.prepareStatement(sqlBuscar)) {
            buscar.setInt(1, idPlato);
            buscar.setString(2, nombre.toLowerCase(java.util.Locale.ROOT).trim());
            try (ResultSet rs = buscar.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                int idExistente = rs.getInt("id");
                try (PreparedStatement actualizar = conexion.prepareStatement(sqlReactivar)) {
                    actualizar.setString(1, nombre);
                    actualizar.setString(2, seleccion.name());
                    actualizar.setInt(3, orden);
                    actualizar.setInt(4, activo ? 1 : 0);
                    actualizar.setInt(5, idExistente);
                    if (actualizar.executeUpdate() == 1) {
                        return idExistente;
                    }
                }
            }
            return null;
        } catch (SQLException ex) {
            throw traducirError(ex, "Ya existe un grupo de variantes con ese nombre para este plato.");
        }
    }

    public boolean eliminarGrupo(int idGrupo) {
        if (idGrupo <= 0) {
            throw ErrorAplicacionException.validacion("El grupo de variantes debe ser válido para eliminarlo.");
        }
        try (Connection conexion = conexiones.getConnection();
             PreparedStatement sentencia = conexion.prepareStatement(
                     "UPDATE plato_grupo_variantes SET activo = 0 WHERE id = ? AND activo = 1")) {
            sentencia.setInt(1, idGrupo);
            return sentencia.executeUpdate() > 0;
        } catch (SQLException ex) {
            throw new DataAccessException("No se pudo eliminar el grupo de variantes.", ex);
        }
    }

    public int guardarOpcion(SolicitudGuardarOpcionVarianteDto solicitud) {
        if (solicitud == null) {
            throw ErrorAplicacionException.validacion("La solicitud de la opción de variante es obligatoria.");
        }
        if (solicitud.idGrupo() <= 0) {
            throw ErrorAplicacionException.validacion("El grupo de la opción de variante debe ser válido.");
        }
        String nombre = validarNombre(solicitud.nombre());
        boolean esAlta = solicitud.id() == null || solicitud.id() <= 0;
        String sql = esAlta
                ? "INSERT INTO plato_variante_opcion (id_grupo, nombre, orden, activo) VALUES (?, ?, ?, ?)"
                : "UPDATE plato_variante_opcion SET nombre = ?, orden = ?, activo = ? WHERE id = ?";
        try (Connection conexion = conexiones.getConnection();
             PreparedStatement sentencia = conexion.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            int indice = 1;
            if (esAlta) {
                sentencia.setInt(indice++, solicitud.idGrupo());
            }
            sentencia.setString(indice++, nombre);
            sentencia.setInt(indice++, solicitud.orden());
            sentencia.setInt(indice++, solicitud.activo() ? 1 : 0);
            if (!esAlta) {
                sentencia.setInt(indice, solicitud.id());
            }
            if (sentencia.executeUpdate() != 1) {
                throw new DataAccessException("No se pudo guardar la opción de variante.");
            }
            if (esAlta) {
                try (ResultSet claves = sentencia.getGeneratedKeys()) {
                    if (!claves.next()) {
                        throw new DataAccessException("La base de datos no devolvió el ID de la opción de variante.");
                    }
                    return claves.getInt(1);
                }
            }
            return solicitud.id();
        } catch (SQLException ex) {
            if (esAlta && ex.getErrorCode() == 1062) {
                Integer idReactivado = intentarReactivarOpcionInactiva(
                        solicitud.idGrupo(), nombre, solicitud.orden(), solicitud.activo());
                if (idReactivado != null) {
                    return idReactivado;
                }
            }
            if (ex.getErrorCode() == 1452) {
                throw ErrorAplicacionException.validacion("El grupo de variantes indicado no existe.");
            }
            throw traducirError(ex, "Ya existe una opción de variante con ese nombre en este grupo.");
        }
    }

    private Integer intentarReactivarOpcionInactiva(int idGrupo, String nombre, int orden, boolean activo) {
        String sqlBuscar = "SELECT id FROM plato_variante_opcion WHERE id_grupo = ? AND nombre_clave = ? AND activo = 0 LIMIT 1";
        String sqlReactivar = "UPDATE plato_variante_opcion SET nombre = ?, orden = ?, activo = ? WHERE id = ?";
        try (Connection conexion = conexiones.getConnection();
             PreparedStatement buscar = conexion.prepareStatement(sqlBuscar)) {
            buscar.setInt(1, idGrupo);
            buscar.setString(2, nombre.toLowerCase(java.util.Locale.ROOT).trim());
            try (ResultSet rs = buscar.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                int idExistente = rs.getInt("id");
                try (PreparedStatement actualizar = conexion.prepareStatement(sqlReactivar)) {
                    actualizar.setString(1, nombre);
                    actualizar.setInt(2, orden);
                    actualizar.setInt(3, activo ? 1 : 0);
                    actualizar.setInt(4, idExistente);
                    if (actualizar.executeUpdate() == 1) {
                        return idExistente;
                    }
                }
            }
            return null;
        } catch (SQLException ex) {
            throw traducirError(ex, "Ya existe una opción de variante con ese nombre en este grupo.");
        }
    }

    public boolean eliminarOpcion(int idOpcion) {
        if (idOpcion <= 0) {
            throw ErrorAplicacionException.validacion("La opción de variante debe ser válida para eliminarla.");
        }
        try (Connection conexion = conexiones.getConnection();
             PreparedStatement sentencia = conexion.prepareStatement(
                     "UPDATE plato_variante_opcion SET activo = 0 WHERE id = ? AND activo = 1")) {
            sentencia.setInt(1, idOpcion);
            return sentencia.executeUpdate() > 0;
        } catch (SQLException ex) {
            throw new DataAccessException("No se pudo eliminar la opción de variante.", ex);
        }
    }

    private static List<GrupoVarianteDto> cargarPorPlato(Connection conexion, int idPlato, boolean soloActivos)
            throws SQLException {
        String sqlGrupos = "SELECT id, id_plato, nombre, seleccion, orden, activo "
                + "FROM plato_grupo_variantes WHERE id_plato = ?"
                + (soloActivos ? " AND activo = 1" : "")
                + " ORDER BY orden ASC, id ASC";
        List<GrupoVarianteDto> grupos = new ArrayList<>();
        Map<Integer, List<OpcionVarianteDto>> opcionesPorGrupo = new HashMap<>();
        try (PreparedStatement sentencia = conexion.prepareStatement(sqlGrupos)) {
            sentencia.setInt(1, idPlato);
            try (ResultSet resultados = sentencia.executeQuery()) {
                while (resultados.next()) {
                    int idGrupo = resultados.getInt("id");
                    grupos.add(new GrupoVarianteDto(
                            idGrupo,
                            resultados.getInt("id_plato"),
                            resultados.getString("nombre"),
                            ValidadorVariantesPlato.parsearSeleccion(resultados.getString("seleccion")),
                            resultados.getInt("orden"),
                            resultados.getInt("activo") != 0,
                            List.of()));
                    opcionesPorGrupo.put(idGrupo, new ArrayList<>());
                }
            }
        }
        if (grupos.isEmpty()) {
            return grupos;
        }
        String sqlOpciones = "SELECT id, id_grupo, nombre, orden, activo FROM plato_variante_opcion "
                + "WHERE id_grupo IN (" + placeholders(grupos.size()) + ")"
                + (soloActivos ? " AND activo = 1" : "")
                + " ORDER BY orden ASC, id ASC";
        try (PreparedStatement sentencia = conexion.prepareStatement(sqlOpciones)) {
            for (int i = 0; i < grupos.size(); i++) {
                sentencia.setInt(i + 1, grupos.get(i).id());
            }
            try (ResultSet resultados = sentencia.executeQuery()) {
                while (resultados.next()) {
                    int idGrupo = resultados.getInt("id_grupo");
                    List<OpcionVarianteDto> opciones = opcionesPorGrupo.get(idGrupo);
                    if (opciones != null) {
                        opciones.add(new OpcionVarianteDto(
                                resultados.getInt("id"),
                                idGrupo,
                                resultados.getString("nombre"),
                                resultados.getInt("orden"),
                                resultados.getInt("activo") != 0));
                    }
                }
            }
        }
        List<GrupoVarianteDto> completos = new ArrayList<>(grupos.size());
        for (GrupoVarianteDto grupo : grupos) {
            completos.add(new GrupoVarianteDto(
                    grupo.id(), grupo.idPlato(), grupo.nombre(), grupo.seleccion(),
                    grupo.orden(), grupo.activo(),
                    opcionesPorGrupo.getOrDefault(grupo.id(), List.of())));
        }
        return completos;
    }

    private static String placeholders(int cantidad) {
        return String.join(", ", java.util.Collections.nCopies(cantidad, "?"));
    }

    private static void validarIdPlato(int idPlato) {
        if (idPlato <= 0) {
            throw ErrorAplicacionException.validacion("El plato de las variantes debe ser válido.");
        }
    }

    private static String validarNombre(String nombreCrudo) {
        try {
            return ValidadorVariantesPlato.validarNombre(nombreCrudo);
        } catch (ExcepcionApi ex) {
            throw ErrorAplicacionException.validacion(ex.getMessage());
        }
    }

    private static RuntimeException traducirError(SQLException ex, String mensajeDuplicado) {
        if (ex.getErrorCode() == 1062) {
            return ErrorAplicacionException.validacion(mensajeDuplicado);
        }
        if (ex.getErrorCode() == 1054) {
            return new DataAccessException(
                    "El esquema de variantes está desactualizado (columna faltante). Ejecute --migrate-db.", ex);
        }
        return new DataAccessException("No se pudo guardar la variante solicitada.", ex);
    }
}
