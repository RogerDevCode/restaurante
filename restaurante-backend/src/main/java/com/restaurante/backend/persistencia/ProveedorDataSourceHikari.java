package com.restaurante.backend.persistencia;

import com.restaurante.backend.config.ConfiguracionBackend;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

import javax.sql.DataSource;
import java.util.Objects;

/** Implementación de {@link ProveedorDataSource} respaldada por HikariCP. */
public final class ProveedorDataSourceHikari implements ProveedorDataSource {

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
        hc.setConnectionTimeout(5000);
        hc.setValidationTimeout(2000);
        hc.addDataSourceProperty("cachePrepStmts", "true");
        hc.addDataSourceProperty("prepStmtCacheSize", "250");
        hc.addDataSourceProperty("prepStmtCacheSqlLimit", "2048");
        this.hikariDataSource = new HikariDataSource(hc);
    }

    @Override
    public DataSource dataSource() {
        return hikariDataSource;
    }

    @Override
    public void close() {
        hikariDataSource.close();
    }
}
