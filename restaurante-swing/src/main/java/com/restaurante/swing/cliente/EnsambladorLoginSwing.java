package com.restaurante.swing.cliente;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import Controlador.LoginControlador;
import Modelo.LoginDao;
import Modelo.Usuario;
import Modelo.PedidosRepositorio;
import Servicio.AutenticacionServicio;
import Servicio.ConfiguracionAccesosServicio;
import Servicio.PoliticaAcceso;
import Vista.RefrescoVistas;

import java.net.URI;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.logging.Logger;

/** Ensambla el flujo de login Swing en modo HTTP (remoto) o JDBC (transición local). */
public final class EnsambladorLoginSwing implements AutoCloseable {

    private static final Logger LOGGER = Logger.getLogger(EnsambladorLoginSwing.class.getName());
    private static final Duration TIMEOUT_DEFAULT = Duration.ofSeconds(5);

    private final ClienteHttpBackend clienteHttp;
    private final AdaptadorAutenticacionHttp adaptadorHttp;
    private final AdaptadorConfiguracionHttp adaptadorConfiguracion;
    private final AdaptadorCatalogoHttp adaptadorCatalogo;
    private final AdaptadorVariantesHttp adaptadorVariantes;
    private final AdaptadorOperacionHttp adaptadorOperacion;
    private final LoginDao loginDaoLocal;
    private final LoginControlador controlador;
    private volatile AutoCloseable suscripcionEventos;

    private EnsambladorLoginSwing(
            ClienteHttpBackend clienteHttp,
            AdaptadorAutenticacionHttp adaptadorHttp,
            AdaptadorConfiguracionHttp adaptadorConfiguracion,
            AdaptadorCatalogoHttp adaptadorCatalogo,
            AdaptadorVariantesHttp adaptadorVariantes,
            LoginDao loginDaoLocal,
            LoginControlador controlador
    ) {
        this.clienteHttp = clienteHttp;
        this.adaptadorHttp = adaptadorHttp;
        this.adaptadorConfiguracion = adaptadorConfiguracion;
        this.adaptadorCatalogo = adaptadorCatalogo;
        this.adaptadorVariantes = adaptadorVariantes;
        this.adaptadorOperacion = (clienteHttp != null && adaptadorHttp != null)
                ? new AdaptadorOperacionHttp(clienteHttp, adaptadorHttp)
                : null;
        this.loginDaoLocal = loginDaoLocal;
        this.controlador = Objects.requireNonNull(controlador, "controlador es obligatorio");
    }

    public static EnsambladorLoginSwing desdeEntornoYPropiedades() {
        Map<String, String> fuente = new LinkedHashMap<>(System.getenv());
        System.getProperties().forEach((k, v) -> {
            if (k != null && v != null) {
                fuente.put(String.valueOf(k), String.valueOf(v));
            }
        });
        return desdeConfiguracion(fuente, TIMEOUT_DEFAULT);
    }

    public static boolean hayApiConfiguradaEnEntorno() {
        String prop = System.getProperty("restaurante.api.url");
        if (prop != null && !prop.isBlank()) {
            return true;
        }
        String env = System.getenv("RESTAURANTE_API_URL");
        return env != null && !env.isBlank();
    }

    public static EnsambladorLoginSwing desdeConfiguracion(Map<String, String> fuente, Duration timeout) {
        Objects.requireNonNull(timeout, "timeout es obligatorio");
        String urlApi = obtener(fuente, "restaurante.api.url", "RESTAURANTE_API_URL");
        if (urlApi == null) {
            LoginDao loginDao = new LoginDao();
            LoginControlador local = new LoginControlador(new AutenticacionServicio(loginDao));
            return new EnsambladorLoginSwing(null, null, null, null, null, loginDao, local);
        }

        URI uri = URI.create(urlApi);
        String nombreCaja = obtener(fuente, "restaurante.caja", "RESTAURANTE_CAJA");
        ClienteHttpBackend cliente = new ClienteHttpBackend(uri, timeout);
        AdaptadorAutenticacionHttp adaptador = new AdaptadorAutenticacionHttp(cliente, nombreCaja != null ? nombreCaja : "");
        AdaptadorConfiguracionHttp adaptadorConfig = new AdaptadorConfiguracionHttp(cliente, adaptador::tokenActual);
        AdaptadorCatalogoHttp adaptadorCat = new AdaptadorCatalogoHttp(cliente, adaptador::tokenActual);
        AdaptadorVariantesHttp adaptadorVar = new AdaptadorVariantesHttp(cliente, adaptador::tokenActual);
        LoginControlador remoto = new LoginControlador(adaptador, adaptador::desvincularParaCierre);
        return new EnsambladorLoginSwing(cliente, adaptador, adaptadorConfig, adaptadorCat, adaptadorVar, null, remoto);
    }

    public boolean esModoRemoto() {
        return adaptadorHttp != null;
    }

    public java.util.Optional<AdaptadorConfiguracionHttp> adaptadorConfiguracion() {
        return java.util.Optional.ofNullable(adaptadorConfiguracion);
    }

    public java.util.Optional<AdaptadorCatalogoHttp> adaptadorCatalogo() {
        return java.util.Optional.ofNullable(adaptadorCatalogo);
    }

    public java.util.Optional<AdaptadorVariantesHttp> adaptadorVariantes() {
        return java.util.Optional.ofNullable(adaptadorVariantes);
    }

    public java.util.Optional<AdaptadorOperacionHttp> adaptadorOperacion() {
        return java.util.Optional.ofNullable(adaptadorOperacion);
    }

    public PedidosRepositorio crearRepositorioPedidos(PedidosRepositorio repositorioLegado) {
        Objects.requireNonNull(repositorioLegado, "repositorioLegado es obligatorio");
        if (adaptadorHttp == null) return repositorioLegado;
        return new AdaptadorPedidosHttp(clienteHttp, adaptadorHttp::tokenActual, repositorioLegado);
    }

    public Servicio.AutorizadorSupervisor crearAutorizadorSupervisor() {
        if (adaptadorHttp != null) {
            return new AdaptadorAutorizacionSupervisorHttp(clienteHttp, adaptadorHttp::tokenActual);
        }
        return new Servicio.AutorizadorSupervisorLocal(
                new Servicio.AutenticacionServicio(loginDaoLocal),
                new ConfiguracionAccesosServicio());
    }

    public LoginControlador controlador() {
        return controlador;
    }

    public PoliticaAcceso crearPolitica(Usuario usuario) {
        if (adaptadorHttp != null) {
            var sesion = adaptadorHttp.ultimaSesion()
                    .orElseThrow(() -> new IllegalStateException("No existe sesión autenticada en modo remoto"));
            if (usuario == null || usuario.getId() != sesion.id() || !Objects.equals(usuario.getRol(), sesion.rol())) {
                throw new IllegalStateException("El usuario no coincide con la sesión remota activa");
            }
            return new PoliticaAcceso(usuario, adaptadorHttp::sesionActivaYVerificada, adaptadorHttp::permisosActuales);
        }
        ConfiguracionAccesosServicio accesosServicio = new ConfiguracionAccesosServicio();
        final java.util.concurrent.atomic.AtomicReference<Set<PoliticaAcceso.Accion>> cachePermisos =
                new java.util.concurrent.atomic.AtomicReference<>();
        final java.util.concurrent.atomic.AtomicLong ultimaCargaMs = new java.util.concurrent.atomic.AtomicLong(0L);
        final java.util.concurrent.atomic.AtomicBoolean refrescoPermisosEnCurso =
                new java.util.concurrent.atomic.AtomicBoolean(false);
        java.util.function.BooleanSupplier verificadorSesion = crearVerificadorSesionConCache(usuario, () -> {
            try {
                return loginDaoLocal.esUsuarioActivoConRol(usuario.getId(), usuario.getRol());
            } catch (Exception ex) {
                LOGGER.warning("No se pudo verificar el estado activo del usuario #" + usuario.getId()
                        + " en la BD; acceso denegado por seguridad: " + ex.getMessage());
                return false;
            }
        });
        return new PoliticaAcceso(usuario, verificadorSesion, () -> {
            long ahora = System.currentTimeMillis();
            Set<PoliticaAcceso.Accion> cached = cachePermisos.get();
            if (cached != null && (ahora - ultimaCargaMs.get()) < 5_000L) {
                return cached;
            }
            if (cached != null && javax.swing.SwingUtilities.isEventDispatchThread()) {
                if (refrescoPermisosEnCurso.compareAndSet(false, true)) {
                    Servicio.ConcurrenciaServicio.ejecutar(() -> {
                        try {
                            Set<PoliticaAcceso.Accion> cargados = accesosServicio.cargarPermisos(
                                    usuario != null ? usuario.getRol() : null);
                            cachePermisos.set(cargados);
                            ultimaCargaMs.set(System.currentTimeMillis());
                        } catch (Exception ex) {
                            LOGGER.warning("No se pudieron recargar permisos del rol; acceso denegado por seguridad: "
                                    + ex.getMessage());
                            cachePermisos.set(Set.of());
                            ultimaCargaMs.set(System.currentTimeMillis());
                        } finally {
                            refrescoPermisosEnCurso.set(false);
                        }
                    });
                }
                return cached;
            }
            try {
                Set<PoliticaAcceso.Accion> cargados = accesosServicio.cargarPermisos(
                        usuario != null ? usuario.getRol() : null);
                cachePermisos.set(cargados);
                ultimaCargaMs.set(ahora);
                return cargados;
            } catch (Exception ex) {
                LOGGER.warning("No se pudieron recargar permisos del rol; acceso denegado por seguridad: "
                        + ex.getMessage());
                return Set.of();
            }
        });
    }

    /**
     * Revalidación de sesión con caché de 5 s y ejecución estrictamente no bloqueante en el EDT:
     * evita congelamientos de 30 s cuando MySQL sufre un timeout de socket durante eventos Swing
     * (p. ej. al cancelar cobro o refrescar el Dashboard), manteniendo fail-closed ante fallos.
     */
    static java.util.function.BooleanSupplier crearVerificadorSesionConCache(
            Usuario usuario,
            java.util.function.BooleanSupplier verificadorJdbc) {
        final long ttlMs = 5_000L;
        final java.util.concurrent.atomic.AtomicBoolean estadoCache =
                new java.util.concurrent.atomic.AtomicBoolean(usuario != null && usuario.isActivo());
        final java.util.concurrent.atomic.AtomicLong ultimaVerificacionMs =
                new java.util.concurrent.atomic.AtomicLong(0L);
        final java.util.concurrent.atomic.AtomicBoolean refrescoEnCurso =
                new java.util.concurrent.atomic.AtomicBoolean(false);
        return () -> {
            if (usuario == null || usuario.getId() <= 0) {
                return false;
            }
            long ahora = System.currentTimeMillis();
            long ultima = ultimaVerificacionMs.get();
            if (ultima > 0L && (ahora - ultima) < ttlMs) {
                return estadoCache.get();
            }
            if (javax.swing.SwingUtilities.isEventDispatchThread()) {
                if (refrescoEnCurso.compareAndSet(false, true)) {
                    Servicio.ConcurrenciaServicio.ejecutar(() -> {
                        boolean vigente = false;
                        try {
                            vigente = verificadorJdbc.getAsBoolean();
                        } catch (Exception ex) {
                            LOGGER.warning("No se pudo revalidar sesión off-EDT; acceso denegado por seguridad: "
                                    + ex.getMessage());
                            vigente = false;
                        } finally {
                            estadoCache.set(vigente);
                            ultimaVerificacionMs.set(System.currentTimeMillis());
                            refrescoEnCurso.set(false);
                        }
                    });
                }
                return estadoCache.get();
            }
            boolean vigente = false;
            try {
                vigente = verificadorJdbc.getAsBoolean();
            } catch (Exception ex) {
                LOGGER.warning("No se pudo revalidar sesión; acceso denegado por seguridad: " + ex.getMessage());
                vigente = false;
            }
            estadoCache.set(vigente);
            ultimaVerificacionMs.set(System.currentTimeMillis());
            return vigente;
        };
    }

    /**
     * Tras el login remoto, escucha el canal SSE del backend y traduce cada
     * invalidación a {@link RefrescoVistas} (que coalesce y despacha en el EDT).
     * Idempotente; sin efecto en modo local (allí el bus intra-proceso basta).
     */
    public synchronized void iniciarEscuchaEventos() {
        if (adaptadorHttp == null || clienteHttp == null || suscripcionEventos != null) {
            return;
        }
        ObjectMapper mapper = new ObjectMapper();
        try {
            suscripcionEventos = clienteHttp.suscribirEventos(adaptadorHttp.tokenActual(), datosJson -> {
                try {
                    JsonNode datos = mapper.readTree(datosJson);
                    JsonNode topicoNodo = datos.get("topico");
                    if (topicoNodo == null || !topicoNodo.isTextual()) {
                        return;
                    }
                    Object cargaUtil = datos.get("cargaUtil") != null
                            ? mapper.convertValue(datos.get("cargaUtil"), Map.class)
                            : null;
                    RefrescoVistas.notificar(topicoNodo.asText(), cargaUtil);
                } catch (RuntimeException | com.fasterxml.jackson.core.JsonProcessingException ex) {
                    LOGGER.log(java.util.logging.Level.FINE, "Evento SSE no interpretable: " + ex.getMessage());
                }
            });
        } catch (RuntimeException ex) {
            LOGGER.log(java.util.logging.Level.FINE, "No se pudo iniciar la escucha de eventos SSE: " + ex.getMessage());
        }
    }

    public boolean verificarVigenciaUsuario(Usuario usuario) {
        if (adaptadorHttp != null) {
            return adaptadorHttp.verificarVigenciaRemota();
        }
        if (usuario == null || usuario.getId() <= 0) {
            return false;
        }
        return loginDaoLocal.esUsuarioActivoConRol(usuario.getId(), usuario.getRol());
    }

    @Override
    public void close() {
        AutoCloseable suscripcion = suscripcionEventos;
        suscripcionEventos = null;
        if (suscripcion != null) {
            try {
                suscripcion.close();
            } catch (Exception ignorada) {
                // El cierre de la sesión remota no depende de este canal.
            }
        }
        if (adaptadorHttp != null) {
            adaptadorHttp.cerrarSesionSilenciosamente();
        }
        if (clienteHttp != null) {
            clienteHttp.close();
        }
    }

    private static String obtener(Map<String, String> fuente, String... claves) {
        if (fuente == null) {
            return null;
        }
        for (String clave : claves) {
            String valor = fuente.get(clave);
            if (valor != null && !valor.isBlank()) {
                return valor.trim();
            }
        }
        return null;
    }
}
