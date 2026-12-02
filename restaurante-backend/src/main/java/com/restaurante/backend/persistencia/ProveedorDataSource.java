package com.restaurante.backend.persistencia;

import javax.sql.DataSource;

/** Puerto de acceso al pool JDBC para los repositorios del backend. */
public interface ProveedorDataSource extends AutoCloseable {

    DataSource dataSource();

    @Override
    void close();
}
