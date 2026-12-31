package com.restaurante.backend.http;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.restaurante.backend.auth.ServicioAutenticacion;
import com.restaurante.backend.auth.ServicioAutorizacionSupervisor;
import com.restaurante.backend.auth.ServicioSesionMesoneroBackend;
import com.restaurante.backend.catalogo.ServicioCatalogoBackend;
import com.restaurante.backend.informes.ServicioInformesBackend;
import com.restaurante.backend.operacion.ServicioOperacionBackend;
import com.restaurante.backend.pedidos.ServicioPedidosBackend;
import com.restaurante.backend.configuracion.ServicioConfiguracionBackend;
import com.restaurante.backend.eventos.BusEventos;
import com.restaurante.backend.salud.ServicioSaludBackend;
import com.restaurante.shared.dto.RespuestaSaludDto;
import io.javalin.Javalin;
import io.javalin.json.JavalinJackson;

import java.nio.file.Path;
import java.time.Clock;
import java.util.Objects;

/** Ensamblador HTTP del servidor Javalin 7 con virtual threads, Jackson y middleware de acceso. */
public final class AplicacionBackend {

    private final ServicioSaludBackend servicioSalud;
    private final ServicioAutenticacion servicioAutenticacion;
    private final ServicioConfiguracionBackend servicioConfiguracion;
    private final ServicioCatalogoBackend servicioCatalogo;
    private final ServicioPedidosBackend servicioPedidos;
    private final ServicioSesionMesoneroBackend servicioSesionMesonero;
    private final ServicioOperacionBackend servicioOperacion;
    private ServicioInformesBackend servicioInformes;
    private ServicioAutorizacionSupervisor servicioAutorizacionSupervisor;
    private Path carpetaLogos = Path.of("config");
    private final BusEventos busEventos = new BusEventos();
    private final Clock clock;
    private final int maxIntentosLoginPorMinuto;

    public AplicacionBackend(
            ServicioSaludBackend servicioSalud,
            ServicioAutenticacion servicioAutenticacion,
            Clock clock
    ) {
        this(servicioSalud, servicioAutenticacion, null, null, null, clock, ControladorAuthHttp.MAX_INTENTOS_POR_MINUTO_DEFAULT);
    }

    AplicacionBackend(
            ServicioSaludBackend servicioSalud,
            ServicioAutenticacion servicioAutenticacion,
            Clock clock,
            int maxIntentosLoginPorMinuto
    ) {
        this(servicioSalud, servicioAutenticacion, null, null, null, clock, maxIntentosLoginPorMinuto);
    }

    public AplicacionBackend(
            ServicioSaludBackend servicioSalud,
            ServicioAutenticacion servicioAutenticacion,
            ServicioConfiguracionBackend servicioConfiguracion,
            Clock clock
    ) {
        this(servicioSalud, servicioAutenticacion, servicioConfiguracion, null, null, clock,
                ControladorAuthHttp.MAX_INTENTOS_POR_MINUTO_DEFAULT);
    }

    AplicacionBackend(
            ServicioSaludBackend servicioSalud,
            ServicioAutenticacion servicioAutenticacion,
            ServicioConfiguracionBackend servicioConfiguracion,
            Clock clock,
            int maxIntentosLoginPorMinuto
    ) {
        this(servicioSalud, servicioAutenticacion, servicioConfiguracion, null, null, clock, maxIntentosLoginPorMinuto);
    }

    public AplicacionBackend(
            ServicioSaludBackend servicioSalud,
            ServicioAutenticacion servicioAutenticacion,
            ServicioConfiguracionBackend servicioConfiguracion,
            ServicioCatalogoBackend servicioCatalogo,
            Clock clock
    ) {
        this(servicioSalud, servicioAutenticacion, servicioConfiguracion, servicioCatalogo, null, clock,
                ControladorAuthHttp.MAX_INTENTOS_POR_MINUTO_DEFAULT);
    }

    public AplicacionBackend(ServicioSaludBackend servicioSalud, ServicioAutenticacion servicioAutenticacion,
            ServicioConfiguracionBackend servicioConfiguracion, ServicioCatalogoBackend servicioCatalogo,
            ServicioPedidosBackend servicioPedidos, Clock clock) {
        this(servicioSalud, servicioAutenticacion, servicioConfiguracion, servicioCatalogo, servicioPedidos, null, null, clock,
                ControladorAuthHttp.MAX_INTENTOS_POR_MINUTO_DEFAULT);
    }

    public AplicacionBackend(ServicioSaludBackend servicioSalud, ServicioAutenticacion servicioAutenticacion,
            ServicioConfiguracionBackend servicioConfiguracion, ServicioCatalogoBackend servicioCatalogo,
            ServicioPedidosBackend servicioPedidos, ServicioSesionMesoneroBackend servicioSesionMesonero, Clock clock) {
        this(servicioSalud, servicioAutenticacion, servicioConfiguracion, servicioCatalogo, servicioPedidos,
                servicioSesionMesonero, null, clock, ControladorAuthHttp.MAX_INTENTOS_POR_MINUTO_DEFAULT);
    }

    public AplicacionBackend(ServicioSaludBackend servicioSalud, ServicioAutenticacion servicioAutenticacion,
            ServicioConfiguracionBackend servicioConfiguracion, ServicioCatalogoBackend servicioCatalogo,
            ServicioPedidosBackend servicioPedidos, ServicioSesionMesoneroBackend servicioSesionMesonero,
            ServicioOperacionBackend servicioOperacion, Clock clock) {
        this(servicioSalud, servicioAutenticacion, servicioConfiguracion, servicioCatalogo, servicioPedidos,
                servicioSesionMesonero, servicioOperacion, clock, ControladorAuthHttp.MAX_INTENTOS_POR_MINUTO_DEFAULT);
    }

    AplicacionBackend(
            ServicioSaludBackend servicioSalud,
            ServicioAutenticacion servicioAutenticacion,
            ServicioConfiguracionBackend servicioConfiguracion,
            ServicioCatalogoBackend servicioCatalogo,
            ServicioPedidosBackend servicioPedidos,
            Clock clock,
            int maxIntentosLoginPorMinuto
    ) {
        this(servicioSalud, servicioAutenticacion, servicioConfiguracion, servicioCatalogo, servicioPedidos,
                null, null, clock, maxIntentosLoginPorMinuto);
    }

    AplicacionBackend(
            ServicioSaludBackend servicioSalud,
            ServicioAutenticacion servicioAutenticacion,
            ServicioConfiguracionBackend servicioConfiguracion,
            ServicioCatalogoBackend servicioCatalogo,
            ServicioPedidosBackend servicioPedidos,
            ServicioSesionMesoneroBackend servicioSesionMesonero,
            ServicioOperacionBackend servicioOperacion,
            Clock clock,
            int maxIntentosLoginPorMinuto
    ) {
        this.servicioSalud = Objects.requireNonNull(servicioSalud, "servicioSalud es obligatorio");
        this.servicioAutenticacion = servicioAutenticacion;
        this.servicioConfiguracion = servicioConfiguracion;
        this.servicioCatalogo = servicioCatalogo;
        this.servicioPedidos = servicioPedidos;
        this.servicioSesionMesonero = servicioSesionMesonero;
        this.servicioOperacion = servicioOperacion;
        this.clock = Objects.requireNonNull(clock, "clock es obligatorio");
        if (maxIntentosLoginPorMinuto <= 0) {
            throw new IllegalArgumentException("maxIntentosLoginPorMinuto debe ser positivo");
        }
        this.maxIntentosLoginPorMinuto = maxIntentosLoginPorMinuto;
        if (servicioPedidos != null) {
            servicioPedidos.conBusEventos(busEventos);
        }
        if (servicioCatalogo != null) {
            servicioCatalogo.conBusEventos(busEventos);
        }
        if (servicioConfiguracion != null) {
            servicioConfiguracion.conBusEventos(busEventos);
        }
        if (servicioOperacion != null) {
            servicioOperacion.conBusEventos(busEventos);
        }
    }

    public BusEventos busEventos() {
        return busEventos;
    }

    /** Adjunta el servicio de informes gerenciales (opcional según el despliegue). */
    public AplicacionBackend conInformes(ServicioInformesBackend servicioInformes) {
        this.servicioInformes = servicioInformes;
        return this;
    }

    /** Sobrescribe la carpeta donde se almacenan/sirven logos (útil para tests herméticos). */
    public AplicacionBackend conCarpetaLogos(Path carpetaLogos) {
        this.carpetaLogos = Objects.requireNonNull(carpetaLogos, "carpetaLogos es obligatorio");
        return this;
    }

    /** Sobrescribe el servicio de autorización puntual de supervisor (útil para tests). */
    public AplicacionBackend conAutorizacionSupervisor(ServicioAutorizacionSupervisor servicio) {
        this.servicioAutorizacionSupervisor = servicio;
        return this;
    }

    public Javalin crearApp() {
        boolean usarVirtualThreads = true;
        ServicioAutorizacionSupervisor sup = this.servicioAutorizacionSupervisor;
        if (sup == null && servicioAutenticacion != null) {
            sup = new ServicioAutorizacionSupervisor(servicioAutenticacion, clock);
        }
        if (servicioPedidos != null && sup != null) {
            servicioPedidos.conAutorizacionSupervisor(sup);
        }
        if (servicioConfiguracion != null && sup != null) {
            servicioConfiguracion.conAutorizacionSupervisor(sup);
        }
        ManejadorErroresHttp manejadorErrores = new ManejadorErroresHttp(clock);
        ManejadorAccesoHttp manejadorAcceso = new ManejadorAccesoHttp(
                servicioAutenticacion, servicioSesionMesonero, sup);
        ControladorAuthHttp controladorAuth = new ControladorAuthHttp(
                servicioAutenticacion, servicioSesionMesonero, sup, maxIntentosLoginPorMinuto, clock);
        ControladorConfiguracionHttp controladorConfiguracion = new ControladorConfiguracionHttp(
                servicioConfiguracion, carpetaLogos);
        ControladorCatalogoHttp controladorCatalogo = new ControladorCatalogoHttp(servicioCatalogo);
        ControladorPedidosHttp controladorPedidos = new ControladorPedidosHttp(servicioPedidos);
        ControladorOperacionHttp controladorOperacion = new ControladorOperacionHttp(
                servicioOperacion, servicioAutenticacion, servicioSesionMesonero);
        ControladorInformesHttp controladorInformes = new ControladorInformesHttp(servicioInformes);
        ControladorWebPwaHttp controladorWebPwa = new ControladorWebPwaHttp();
        ControladorEventosHttp controladorEventos = new ControladorEventosHttp(busEventos);
        return Javalin.create(config -> {
            config.concurrency.useVirtualThreads = usarVirtualThreads;
            config.http.maxRequestSize = 4L * 1024 * 1024;
            config.jsonMapper(new JavalinJackson(crearObjectMapper(), usarVirtualThreads));

            manejadorErrores.registrar(config.routes);
            manejadorAcceso.registrar(config.routes);

            config.routes.get("/api/v1/health", ctx -> {
                RespuestaSaludDto salud = servicioSalud.consultar();
                ctx.status(salud.baseDatosDisponible() ? 200 : 503).json(salud);
            }, RolRuta.PUBLICO);

            controladorAuth.registrar(config.routes);
            controladorConfiguracion.registrar(config.routes);
            controladorCatalogo.registrar(config.routes);
            controladorPedidos.registrar(config.routes);
            controladorOperacion.registrar(config.routes);
            controladorInformes.registrar(config.routes);
            controladorWebPwa.registrar(config.routes);
            controladorEventos.registrar(config.routes);
        });
    }

    static ObjectMapper crearObjectMapper() {
        return new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
                .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .setDefaultPropertyInclusion(JsonInclude.Include.NON_NULL);
    }
}
