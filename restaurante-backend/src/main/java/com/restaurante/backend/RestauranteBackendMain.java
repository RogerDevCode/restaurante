package com.restaurante.backend;

import com.restaurante.backend.config.ConfiguracionBackend;
import com.restaurante.backend.http.AplicacionBackend;
import com.restaurante.backend.persistencia.ProveedorDataSourceHikari;
import com.restaurante.backend.salud.ServicioSaludBackend;
import com.restaurante.backend.salud.VerificadorSaludJdbc;
import io.javalin.Javalin;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Clock;
import java.util.function.BooleanSupplier;

/** Punto de entrada del proceso servidor backend independiente. */
public final class RestauranteBackendMain {

    private static final Logger LOGGER = LoggerFactory.getLogger(RestauranteBackendMain.class);
    private static final String NOMBRE_SERVICIO = "restaurante-backend";
    private static final int TIMEOUT_SONDA_SEGUNDOS = 1;

    private RestauranteBackendMain() {
    }

    public static void main(String[] args) {
        ConfiguracionBackend cfg = ConfiguracionBackend.desdeEntornoYPropiedades();
        ProveedorDataSourceHikari dataSource = cfg.tieneConfiguracionBaseDatos()
                ? new ProveedorDataSourceHikari(cfg)
                : null;

        Javalin app = construirApp(cfg, dataSource, Clock.systemUTC());
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            app.stop();
            if (dataSource != null) {
                dataSource.close();
            }
        }, "shutdown-restaurante-backend"));

        try {
            app.start(cfg.hostHttp(), cfg.puertoHttp());
            LOGGER.info("Backend iniciado en {}:{} (BD configurada: {})",
                    cfg.hostHttp(), cfg.puertoHttp(), dataSource != null);
        } catch (RuntimeException ex) {
            if (dataSource != null) {
                dataSource.close();
            }
            throw ex;
        }
    }

    static Javalin construirApp(ConfiguracionBackend cfg, ProveedorDataSourceHikari dataSource, Clock clock) {
        BooleanSupplier sondaBd = dataSource != null
                ? new VerificadorSaludJdbc(dataSource.dataSource(), TIMEOUT_SONDA_SEGUNDOS)
                : () -> false;

        ServicioSaludBackend servicioSalud = new ServicioSaludBackend(
                sondaBd,
                clock,
                NOMBRE_SERVICIO,
                ConfiguracionBackend.versionAplicacion()
        );
        return new AplicacionBackend(servicioSalud, clock, cfg.origenesCors()).crearApp();
    }
}
