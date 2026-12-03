package com.restaurante.backend.persistencia;

import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;

import java.sql.SQLException;
import java.sql.SQLRecoverableException;
import java.sql.SQLTransientException;
import java.util.Map;

/** Utilidad compartida para traducir errores JDBC transitorios y detectar deadlocks MySQL. */
public final class ErroresJdbcBackend {

    private ErroresJdbcBackend() {
    }

    public static RuntimeException traducirErrorSql(String operacion, SQLException ex) {
        for (Throwable t = ex; t != null; t = t.getCause()) {
            if (t instanceof SQLTransientException || t instanceof SQLRecoverableException) {
                return new ExcepcionApi(CodigoErrorApi.SERVICIO_NO_DISPONIBLE,
                        "Base de datos temporalmente no disponible", Map.of(), ex);
            }
            if (t instanceof SQLException sqlEx && sqlEx.getSQLState() != null && sqlEx.getSQLState().startsWith("08")) {
                return new ExcepcionApi(CodigoErrorApi.SERVICIO_NO_DISPONIBLE,
                        "Base de datos temporalmente no disponible", Map.of(), ex);
            }
        }
        return new IllegalStateException(operacion, ex);
    }

    public static boolean esDeadlock(SQLException ex) {
        for (Throwable t = ex; t != null; t = t.getCause()) {
            if (t instanceof SQLException sqlEx) {
                if ("40001".equals(sqlEx.getSQLState())
                        || sqlEx.getErrorCode() == 1213
                        || sqlEx.getErrorCode() == 1205
                        || (sqlEx.getMessage() != null && sqlEx.getMessage().contains("Deadlock"))) {
                    return true;
                }
            }
        }
        return false;
    }

    public static boolean esDuplicadoUnique(SQLException ex) {
        for (Throwable t = ex; t != null; t = t.getCause()) {
            if (t instanceof SQLException sqlEx) {
                int code = sqlEx.getErrorCode();
                if (code == 1062 || ("23000".equals(sqlEx.getSQLState()) && code != 1451 && code != 1452)) {
                    return true;
                }
            }
        }
        return false;
    }

    public static boolean esReferenciaExtranjeraEnUso(SQLException ex) {
        return tieneCodigoMysql(ex, 1451);
    }

    public static boolean esReferenciaExtranjeraInexistente(SQLException ex) {
        return tieneCodigoMysql(ex, 1452);
    }

    private static boolean tieneCodigoMysql(SQLException ex, int codigoBuscado) {
        for (Throwable t = ex; t != null; t = t.getCause()) {
            if (t instanceof SQLException sqlEx && sqlEx.getErrorCode() == codigoBuscado) {
                return true;
            }
        }
        return false;
    }
}
