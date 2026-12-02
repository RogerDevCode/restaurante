package com.restaurante.backend;

import com.restaurante.backend.config.ConfiguracionBackend;
import com.restaurante.backend.http.AplicacionBackend;
import com.restaurante.backend.persistencia.ProveedorDataSource;
import com.restaurante.backend.persistencia.ProveedorDataSourceHikari;
import com.restaurante.backend.salud.PuertoSaludBaseDatos;
import com.restaurante.backend.salud.ServicioSaludBackend;
import com.restaurante.backend.salud.VerificadorSaludJdbc;
import io.javalin.Javalin;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Clock;
import java.util.List;

/** Punto de entrada del proceso servidor backend independiente. */
public final class RestauranteBackendMain {

    private static final Logger LOGGER = LoggerFactory.getLogger(RestauranteBackendMain.class);

    private RestauranteBackendMain() {
    }

    public static void main(String[] args) {
        ConfiguracionBackend cfg = ConfiguracionBackend.desdeEntornoYPropiedades();
        Clock clock = Clock.systemUTC();

        ProveedorDataSource dataSource = cfg.tieneConfiguracionBaseDatos()
                ? new ProveedorDataSourceHikari(cfg)
                : null;
        PuertoSaludBaseDatos puertoSalud = dataSource != null
                ? new VerificadorSaludJdbc(dataSource.dataSource(), 2)
                : () -> false;

        ServicioSaludBackend servicioSalud = new ServicioSaludBackend(
                puertoSalud,
                clock,
                cfg.nombreServicio(),
                cfg.versionServicio()
        );

        Javalin app = new AplicacionBackend(servicioSalud, clock, cfg.origenesCors(), List.of()).crearApp();
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            app.stop();
            if (dataSource != null) {
                dataSource.close();
            }
        }, "shutdown-restaurante-backend"));

        app.start(cfg.puertoHttp());
        LOGGER.info("Backend iniciado en puerto {} (BD configurada: {})", cfg.puertoHttp(), dataSource != null);
    }
}
