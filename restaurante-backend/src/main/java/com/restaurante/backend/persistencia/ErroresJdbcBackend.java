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
                if (sqlEx.getErrorCode() == 1062 || "23000".equals(sqlEx.getSQLState())) {
                    return true;
                }
            }
        }
        return false;
    }
}
