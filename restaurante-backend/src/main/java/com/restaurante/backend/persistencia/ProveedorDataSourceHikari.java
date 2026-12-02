package com.restaurante.backend.persistencia;

import com.restaurante.backend.config.ConfiguracionBackend;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

import javax.sql.DataSource;
import java.util.Objects;

/** Pool JDBC respaldado por HikariCP con tolerancia a arranque degradado sin BD. */
public final class ProveedorDataSourceHikari implements AutoCloseable {

    private static final int CONNECTION_TIMEOUT_MS = 1200;
    private static final int VALIDATION_TIMEOUT_MS = 1000;

    private final HikariDataSource hikariDataSource;

    public ProveedorDataSourceHikari(ConfiguracionBackend configuracion) {
        Objects.requireNonNull(configuracion, "configuracion es obligatoria");
        HikariConfig hc = new HikariConfig();
        hc.setPoolName("restaurante-backend-pool");
        hc.setJdbcUrl(configuracion.jdbcUrl());
        hc.setUsername(configuracion.dbUser());
        hc.setPassword(configuracion.dbPassword());
        hc.setMaximumPoolSize(20);
        hc.setMinimumIdle(2);
        hc.setConnectionTimeout(CONNECTION_TIMEOUT_MS);
        hc.setValidationTimeout(VALIDATION_TIMEOUT_MS);
        // Permite iniciar el servidor HTTP aunque MySQL no esté disponible en el arranque.
        hc.setInitializationFailTimeout(-1);
        hc.addDataSourceProperty("cachePrepStmts", "true");
        hc.addDataSourceProperty("prepStmtCacheSize", "250");
        hc.addDataSourceProperty("prepStmtCacheSqlLimit", "2048");
        this.hikariDataSource = new HikariDataSource(hc);
    }

    public DataSource dataSource() {
        return hikariDataSource;
    }

    @Override
    public void close() {
        hikariDataSource.close();
    }
}
