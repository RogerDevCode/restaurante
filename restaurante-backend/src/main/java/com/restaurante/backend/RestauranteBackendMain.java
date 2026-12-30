package com.restaurante.backend;

import com.restaurante.backend.auth.RepositorioAutenticacionJdbc;
import com.restaurante.backend.auth.RepositorioSesionMesoneroJdbc;
import com.restaurante.backend.auth.ServicioAutenticacion;
import com.restaurante.backend.auth.ServicioSesionMesoneroBackend;
import com.restaurante.backend.auth.ServicioTokensSesion;
import com.restaurante.backend.catalogo.RepositorioCatalogoJdbc;
import com.restaurante.backend.catalogo.ServicioCatalogoBackend;
import com.restaurante.backend.informes.RepositorioInformesJdbc;
import com.restaurante.backend.informes.ServicioInformesBackend;
import com.restaurante.backend.operacion.RepositorioOperacionJdbc;
import com.restaurante.backend.operacion.ServicioOperacionBackend;
import com.restaurante.backend.operacion.ServicioRespaldoBackend;
import com.restaurante.backend.pedidos.RepositorioPedidosJdbc;
import com.restaurante.backend.pedidos.ImpresorComandaBackend;
import com.restaurante.backend.pedidos.ServicioPedidosBackend;
import com.restaurante.backend.config.ConfiguracionBackend;
import com.restaurante.backend.configuracion.RepositorioConfiguracionJdbc;
import com.restaurante.backend.configuracion.ServicioConfiguracionBackend;
import com.restaurante.backend.http.AplicacionBackend;
import com.restaurante.backend.persistencia.ProveedorDataSourceHikari;
import com.restaurante.backend.salud.ServicioSaludBackend;
import com.restaurante.backend.salud.VerificadorSaludJdbc;
import com.restaurante.shared.seguridad.CodificadorContrasenaPbkdf2;
import com.fasterxml.jackson.databind.ObjectMapper;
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
        if (args != null && args.length == 1
                && ("--version".equalsIgnoreCase(args[0]) || "-v".equalsIgnoreCase(args[0]))) {
            System.out.println(com.restaurante.shared.config.VersionSistema.bloqueCliVersion());
            return;
        }
        ConfiguracionBackend cfg = ConfiguracionBackend.desdeEntornoYPropiedades();
        ProveedorDataSourceHikari dataSource = cfg.tieneConfiguracionBaseDatos()
                ? new ProveedorDataSourceHikari(cfg)
                : null;
        if (dataSource != null) {
            VerificadorSaludJdbc.verificarEsquemaCompatible(dataSource.dataSource());
        }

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
        VerificadorSaludJdbc verificadorJdbc = dataSource != null
                ? new VerificadorSaludJdbc(dataSource.dataSource(), TIMEOUT_SONDA_SEGUNDOS)
                : null;
        BooleanSupplier sondaBd = verificadorJdbc != null ? verificadorJdbc : () -> false;

        ServicioSaludBackend servicioSalud = new ServicioSaludBackend(
                sondaBd,
                verificadorJdbc != null ? verificadorJdbc::consultarVersionEsquemaAplicada : () -> null,
                clock,
                NOMBRE_SERVICIO,
                ConfiguracionBackend.versionAplicacion()
        );
        ServicioAutenticacion servicioAuth = dataSource != null
                ? new ServicioAutenticacion(
                        new RepositorioAutenticacionJdbc(dataSource.dataSource()),
                        new CodificadorContrasenaPbkdf2(),
                        ServicioTokensSesion.conClaveOGenerada(cfg.authTokenSecret(), clock),
                        clock
                )
                : null;
        ServicioConfiguracionBackend servicioConfig = dataSource != null
                ? new ServicioConfiguracionBackend(
                        new RepositorioConfiguracionJdbc(dataSource.dataSource()),
                        clock,
                        cfg.zonaHoraria()
                )
                : null;
        ServicioCatalogoBackend servicioCatalogo = dataSource != null
                ? new ServicioCatalogoBackend(
                        new RepositorioCatalogoJdbc(dataSource.dataSource()),
                        clock,
                        cfg.zonaHoraria()
                )
                : null;
        ServicioPedidosBackend servicioPedidos = dataSource != null
                ? new ServicioPedidosBackend(new RepositorioPedidosJdbc(dataSource.dataSource()),
                        ImpresorComandaBackend.desdeEntorno())
                : null;
        ServicioSesionMesoneroBackend servicioSesionMesonero = dataSource != null
                ? new ServicioSesionMesoneroBackend(new RepositorioSesionMesoneroJdbc(dataSource.dataSource()),
                        new ObjectMapper(), clock)
                : null;
        ServicioOperacionBackend servicioOperacion = dataSource != null
                ? new ServicioOperacionBackend(new RepositorioOperacionJdbc(dataSource.dataSource()),
                        new CodificadorContrasenaPbkdf2(), clock)
                        .conServicioRespaldo(new ServicioRespaldoBackend(dataSource.dataSource()))
                : null;
        ServicioInformesBackend servicioInformes = dataSource != null
                ? new ServicioInformesBackend(new RepositorioInformesJdbc(dataSource.dataSource()))
                : null;
        return new AplicacionBackend(servicioSalud, servicioAuth, servicioConfig, servicioCatalogo, servicioPedidos,
                servicioSesionMesonero, servicioOperacion, clock)
                .conInformes(servicioInformes).crearApp();
    }
}
