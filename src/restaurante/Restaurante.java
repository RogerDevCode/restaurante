package restaurante;

import Vista.FrmLogin;
import Vista.ManejadorErroresSwing;
import Controlador.CategoriaControlador;
import Controlador.FavoritoControlador;
import Controlador.LoginControlador;
import Controlador.PedidosControlador;
import Controlador.PlatosControlador;
import Controlador.SalasControlador;
import Modelo.CategoriaDao;
import Modelo.FavoritoDao;
import Modelo.LoginDao;
import Modelo.PedidosDao;
import Modelo.PlatosDao;
import Modelo.SalasDao;
import Modelo.Usuario;
import Servicio.AutenticacionServicio;
import Servicio.CategoriaServicio;
import Servicio.ConsultaPedidosServicio;
import Servicio.FavoritoServicio;
import Servicio.GeneradorPdfPedido;
import Servicio.PedidoPdfServicio;
import Servicio.PedidoServicio;
import Servicio.PlatosServicio;
import Servicio.PoliticaAcceso;
import Servicio.SalasServicio;
import Servicio.ServicioImpresionTicket;
import Vista.Sistema;
import java.util.function.Function;
import java.awt.Desktop;
import java.nio.file.Paths;
import javax.swing.SwingUtilities;

public class Restaurante {

    private static final Object LOCK_ENSAMBLADOR_LOGIN = new Object();
    private static com.restaurante.swing.cliente.EnsambladorLoginSwing ensambladorLoginActivo;
    private static boolean hookCierreLoginRegistrado;
    private static java.net.ServerSocket socketInstanciaUnica;
    /**
     * Comandos de mantenimiento sin interfaz: respaldo y restauración desde la
     * línea de comandos. Devuelve {@code true} si la invocación era un comando
     * y ya fue atendida (el proceso debe terminar).
     */
    private static boolean ejecutarComandoMantenimiento(String[] args) {
        if (args == null || args.length == 0) {
            return false;
        }
        boolean respaldar = "--respaldar".equalsIgnoreCase(args[0]);
        boolean restaurar = "--restaurar-respaldo".equalsIgnoreCase(args[0]);
        boolean verificar = "--verificar-respaldo".equalsIgnoreCase(args[0]);
        boolean api = "--api".equalsIgnoreCase(args[0]) || "--servidor-api".equalsIgnoreCase(args[0]);
        if (!respaldar && !restaurar && !verificar && !api) {
            return false;
        }
        try {
            infraestructura.ConfiguracionLogs.configurar();
        } catch (Exception ignored) {
        }
        try {
            if (api) {
                int puerto = args.length >= 2 ? Integer.parseInt(args[1]) : 8080;
                infraestructura.MigradorEsquemaJdbc.migrarSiEsNecesario(new infraestructura.ProveedorConexionJdbc());
                infraestructura.api.ServidorRestTablets.iniciar(puerto);
                System.out.println("SERVIDOR_API_INICIADO en puerto " + puerto);
                try {
                    Thread.currentThread().join();
                } catch (InterruptedException ignored) {
                }
                return true;
            }
            Servicio.ServicioRespaldoBaseDatos servicio = new Servicio.ServicioRespaldoBaseDatos();
            servicio.recuperarOperacionInterrumpida();
            if (respaldar) {
                java.nio.file.Path directorio = args.length >= 2 && !args[1].isBlank()
                        ? java.nio.file.Paths.get(args[1])
                        : Servicio.ServicioRespaldoBaseDatos.DIRECTORIO_RESPALDOS_DEFAULT;
                java.nio.file.Path archivo = servicio.crearRespaldo(directorio);
                System.out.println("RESPALDO_OK " + archivo.toAbsolutePath());
            } else {
                if (args.length < 2 || args[1].isBlank()) {
                    System.err.println("Uso: java -jar Restaurante.jar "
                            + (verificar ? "--verificar-respaldo" : "--restaurar-respaldo") + " <archivo.sql>");
                    System.exit(2);
                }
                java.nio.file.Path archivo = java.nio.file.Paths.get(args[1]).toAbsolutePath().normalize();
                if (verificar) {
                    servicio.validarRestaurableEnEsquemaTemporal(archivo);
                    System.out.println("VERIFICACION_OK " + archivo);
                } else {
                    java.nio.file.Path previo = servicio.restaurarRespaldo(archivo);
                    System.out.println("RESTAURACION_OK respaldo_previo=" + previo.toAbsolutePath());
                }
            }
        } catch (Exception ex) {
            String prefijo = respaldar ? "RESPALDO_FALLIDO: "
                    : verificar ? "VERIFICACION_FALLIDA: " : "RESTAURACION_FALLIDA: ";
            System.err.println(prefijo + ex.getMessage());
            ex.printStackTrace(System.err);
            System.exit(1);
        }
        return true;
    }

    private static boolean verificarInstanciaUnica() {
        try {
            // El puerto puede sobrescribirse en pruebas aisladas; el arranque normal conserva 49200.
            int puerto = Integer.getInteger("restaurante.instancia.puerto", 49200);
            socketInstanciaUnica = new java.net.ServerSocket(puerto, 1, java.net.InetAddress.getByName("127.0.0.1"));
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                try {
                    if (socketInstanciaUnica != null && !socketInstanciaUnica.isClosed()) {
                        socketInstanciaUnica.close();
                    }
                } catch (Exception ignored) {
                }
            }, "shutdown-socket-instancia"));
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public static final String RUTA_FIJA_WINDOWS = "C:\\Restaurant-CAPIP_Sistemas";

    static boolean esRutaEjecucionValida(String osNombre, String dirActual, boolean bypassDev) {
        if (bypassDev) {
            return true;
        }
        if (osNombre == null || !osNombre.toLowerCase(java.util.Locale.ROOT).startsWith("windows")) {
            return true;
        }
        if (dirActual == null || dirActual.isBlank()) {
            return false;
        }
        String norm = dirActual.trim().replace('/', '\\').toLowerCase(java.util.Locale.ROOT);
        while (norm.endsWith("\\") && norm.length() > 3) {
            norm = norm.substring(0, norm.length() - 1);
        }
        return norm.equals(RUTA_FIJA_WINDOWS.toLowerCase(java.util.Locale.ROOT));
    }

    private static java.nio.file.Path resolverAppDirRestaurante() {
        try {
            var source = Restaurante.class.getProtectionDomain().getCodeSource();
            if (source != null && source.getLocation() != null) {
                java.nio.file.Path p = java.nio.file.Path.of(source.getLocation().toURI());
                if (p.toString().toLowerCase(java.util.Locale.ROOT).endsWith(".jar")) {
                    return p.getParent().toAbsolutePath().normalize();
                }
            }
        } catch (Exception ignored) {
        }
        return java.nio.file.Path.of("").toAbsolutePath().normalize();
    }

    public static void main(String[] args) {
        if (args != null && args.length == 1
                && ("--version".equalsIgnoreCase(args[0]) || "-v".equalsIgnoreCase(args[0]))) {
            System.out.println(com.restaurante.shared.config.VersionSistema.bloqueCliVersion());
            return;
        }
        java.nio.file.Path appDir = resolverAppDirRestaurante();
        boolean bypassDev = Boolean.getBoolean("restaurante.permitir_ruta_dev");
        if (!esRutaEjecucionValida(System.getProperty("os.name", ""), appDir.toString(), bypassDev)) {
            String msg = "Restaurante 2026 solo puede ejecutarse desde:\n" + RUTA_FIJA_WINDOWS
                    + "\n\nUbicación actual detectada:\n" + appDir;
            System.err.println(msg);
            if (!java.awt.GraphicsEnvironment.isHeadless() && (args == null || args.length == 0)) {
                javax.swing.JOptionPane.showMessageDialog(null, msg,
                        "Ubicación no permitida", javax.swing.JOptionPane.ERROR_MESSAGE);
            }
            System.exit(3);
            return;
        }
        if (ejecutarComandoMantenimiento(args)) {
            return;
        }
        if (args != null && args.length == 1 && "--migrate-db".equalsIgnoreCase(args[0])) {
            infraestructura.ConfiguracionLogs.configurar();
            try {
                new Servicio.ServicioRespaldoBaseDatos().recuperarOperacionInterrumpida();
                infraestructura.MigradorEsquemaJdbc.migrarSiEsNecesario(new infraestructura.ProveedorConexionJdbc());
                new Servicio.ConfiguracionAccesosServicio().asegurarMatrizPredeterminada();
            } catch (Exception ex) {
                Throwable raiz = ex;
                while (raiz.getCause() != null && raiz.getCause() != raiz) {
                    raiz = raiz.getCause();
                }
                String detalle = raiz.getMessage() != null && !raiz.getMessage().isBlank()
                        ? raiz.getMessage() : ex.getMessage();
                System.err.println("MIGRACION_FALLIDA: " + detalle);
                System.exit(1);
                return;
            }
            System.out.println("Migración de base de datos validada correctamente.");
            return;
        }
        if (args != null && args.length >= 1 && "--seed-demo".equalsIgnoreCase(args[0])) {
            infraestructura.ConfiguracionLogs.configurar();
            boolean resetClaves = false;
            for (int i = 1; i < args.length; i++) {
                if ("--reset-claves".equalsIgnoreCase(args[i]) || "--forzar".equalsIgnoreCase(args[i])) {
                    resetClaves = true;
                }
            }
            try {
                infraestructura.ProveedorConexionJdbc proveedor = new infraestructura.ProveedorConexionJdbc();
                infraestructura.MigradorEsquemaJdbc.migrarSiEsNecesario(proveedor);
                Servicio.ServicioSembradorDemo.ResultadoSiembraDemo res =
                        new Servicio.ServicioSembradorDemo(proveedor).sembrar(resetClaves);
                System.out.println("SEED_DEMO_OK usuarios=" + res.usuariosAsegurados()
                        + " mesoneros=" + res.mesonerosActivos()
                        + " clientes=" + res.clientesActivos()
                        + " pedidos=" + res.pedidosSembrados()
                        + " cierres=" + res.cierresSembrados());
            } catch (Exception ex) {
                Throwable raiz = ex;
                while (raiz.getCause() != null && raiz.getCause() != raiz) {
                    raiz = raiz.getCause();
                }
                String detalle = raiz.getMessage() != null && !raiz.getMessage().isBlank()
                        ? raiz.getMessage() : ex.getMessage();
                System.err.println("SEED_DEMO_FALLIDO: " + detalle);
                System.exit(1);
                return;
            }
            return;
        }
        if (!verificarInstanciaUnica()) {
            javax.swing.JOptionPane.showMessageDialog(null, "El sistema ya se encuentra en ejecución.\nPor favor revisa la barra de tareas o las aplicaciones abiertas.", "Instancia en Ejecución", javax.swing.JOptionPane.WARNING_MESSAGE);
            System.exit(0);
        }
        try {
            // FlatLaf (IntelliJ Light): moderno, nítido en HiDPI (Windows 100/125/150 %) y multiplataforma.
            // Si no está disponible o falla en algún entorno, se usa el L&F del sistema.
            boolean flatLafActivo = false;
            try {
                flatLafActivo = com.formdev.flatlaf.FlatIntelliJLaf.setup();
            } catch (Throwable t) {
                java.util.logging.Logger.getLogger(Restaurante.class.getName())
                        .log(java.util.logging.Level.WARNING, "FlatLaf no pudo iniciarse; usando L&F del sistema.", t);
            }
            if (!flatLafActivo) {
                javax.swing.UIManager.setLookAndFeel(javax.swing.UIManager.getSystemLookAndFeelClassName());
            }

            // UX/UI Customizations for Dialogs and Inputs
            java.awt.Color colorFondoDialogo = new java.awt.Color(242, 242, 242);
            java.awt.Color colorBorde = new java.awt.Color(0, 102, 102);

            javax.swing.UIManager.put("OptionPane.background", colorFondoDialogo);
            javax.swing.UIManager.put("Panel.background", colorFondoDialogo);
            javax.swing.UIManager.put("OptionPane.border", javax.swing.BorderFactory.createLineBorder(colorBorde, 3));

            // Fix input fields contrast (preservando bordes y focus ring nativos de FlatLaf)
            javax.swing.UIManager.put("TextField.background", java.awt.Color.WHITE);
            javax.swing.UIManager.put("PasswordField.background", java.awt.Color.WHITE);
            if (!flatLafActivo) {
                javax.swing.UIManager.put("TextField.border", javax.swing.BorderFactory.createCompoundBorder(
                        javax.swing.BorderFactory.createLineBorder(new java.awt.Color(153, 153, 153), 1),
                        javax.swing.BorderFactory.createEmptyBorder(4, 6, 4, 6)));
                javax.swing.UIManager.put("PasswordField.border", javax.swing.BorderFactory.createCompoundBorder(
                        javax.swing.BorderFactory.createLineBorder(new java.awt.Color(153, 153, 153), 1),
                        javax.swing.BorderFactory.createEmptyBorder(4, 6, 4, 6)));
            }
        } catch (Exception ex) {
            java.util.logging.Logger.getLogger(Restaurante.class.getName()).log(java.util.logging.Level.SEVERE, null, ex);
        }
        ManejadorErroresSwing.instalar();
        infraestructura.ConfiguracionLogs.configurar();
        if (args != null && args.length == 1 && "--bootstrap".equalsIgnoreCase(args[0])) {
            try {
                Servicio.ServicioBootstrapInicial servicioBootstrap = new Servicio.ServicioBootstrapInicial(new infraestructura.ProveedorConexionJdbc());
                if (!servicioBootstrap.esBootstrapCompletado()) {
                    if (java.awt.GraphicsEnvironment.isHeadless()) {
                        System.err.println("BOOTSTRAP_REQUERIDO: No se puede mostrar el asistente inicial en entorno headless.");
                        System.exit(2);
                        return;
                    }
                    boolean completado = Vista.FrmBootstrapInicial.mostrarDialogo(null, servicioBootstrap);
                    if (!completado) {
                        System.exit(2);
                        return;
                    }
                }
            } catch (Exception ex) {
                System.err.println("BOOTSTRAP_FALLIDO: " + ex.getMessage());
                System.exit(1);
                return;
            }
            System.out.println("Bootstrap inicial verificado correctamente.");
            System.exit(0);
            return;
        }
        boolean modoApiRemoto = com.restaurante.swing.cliente.EnsambladorLoginSwing.hayApiConfiguradaEnEntorno();
        if (!modoApiRemoto) {
            if (!java.awt.GraphicsEnvironment.isHeadless() && !"true".equals(System.getProperty("modo.automatizado"))) {
                boolean conexionOk = Vista.DialogoCredencialesMysql.asegurarConexionInteractiva(
                        new infraestructura.ProveedorConexionJdbc());
                if (!conexionOk) {
                    System.exit(2);
                    return;
                }
            }
            new Servicio.ServicioRespaldoBaseDatos().recuperarOperacionInterrumpida();
            infraestructura.MigradorEsquemaJdbc.migrarSiEsNecesario(new infraestructura.ProveedorConexionJdbc());
            new Servicio.ConfiguracionAccesosServicio().asegurarMatrizPredeterminada();
            Thread.ofVirtual().name("backup-diario-inicio").start(() -> {
                try {
                    new Servicio.ServicioRespaldoBaseDatos().crearRespaldoAutomaticoSiEsNecesario();
                } catch (Exception ex) {
                    java.util.logging.Logger.getLogger(Restaurante.class.getName())
                            .log(java.util.logging.Level.FINE, "Aviso en respaldo automático inicial: " + ex.getMessage());
                }
            });
            Thread.ofVirtual().name("servidor-rest-tablets").start(() -> {
                try {
                    infraestructura.api.ServidorRestTablets.iniciarSiEstaHabilitado();
                } catch (Exception ex) {
                    java.util.logging.Logger.getLogger(Restaurante.class.getName())
                            .log(java.util.logging.Level.WARNING, "Aviso iniciando servidor REST para tablets: " + ex.getMessage());
                }
            });
            Thread.ofVirtual().name("tunel-inverso-ssh").start(() -> {
                try {
                    infraestructura.red.ServicioTunelSsh.iniciarSiEstaHabilitado();
                } catch (Exception ex) {
                    java.util.logging.Logger.getLogger(Restaurante.class.getName())
                            .log(java.util.logging.Level.WARNING, "Aviso iniciando túnel SSH para monitoreo: " + ex.getMessage());
                }
            });
            Runtime.getRuntime().addShutdownHook(new Thread(infraestructura.red.ServicioTunelSsh::detener, "shutdown-tunel-ssh"));

            if (!java.awt.GraphicsEnvironment.isHeadless()) {
                Servicio.ServicioBootstrapInicial servicioBootstrap = new Servicio.ServicioBootstrapInicial(new infraestructura.ProveedorConexionJdbc());
                if (!servicioBootstrap.esBootstrapCompletado()) {
                    boolean completado = Vista.FrmBootstrapInicial.mostrarDialogo(null, servicioBootstrap);
                    if (!completado) {
                        System.exit(0);
                        return;
                    }
                }
            }

            verificarMostrarBromaLicencia();
        }
        lanzarLogin();
    }

    private static void verificarMostrarBromaLicencia() {
        if (java.awt.GraphicsEnvironment.isHeadless() || "true".equals(System.getProperty("modo.automatizado"))) {
            return;
        }
        try {
            Modelo.ConfiguracionSistemaDao configDao = new Modelo.ConfiguracionSistemaDao();
            int conteo = 0;
            try {
                String strConteo = configDao.obtener(Modelo.ConfigClaves.BROMA_INICIO_CONTEO, "0");
                conteo = Integer.parseInt(strConteo.trim());
            } catch (Exception ignored) {}

            if (conteo < 3) {
                configDao.guardar(Modelo.ConfigClaves.BROMA_INICIO_CONTEO, String.valueOf(conteo + 1));
                Vista.DialogoAlertaLicenciaBroma.mostrar();
            }
        } catch (Exception ex) {
            java.util.logging.Logger.getLogger(Restaurante.class.getName())
                    .log(java.util.logging.Level.FINE, "Aviso verificando broma de inicio: " + ex.getMessage());
        }
    }

    public static void lanzarLogin() {
        com.restaurante.swing.cliente.EnsambladorLoginSwing nuevo =
                com.restaurante.swing.cliente.EnsambladorLoginSwing.desdeEntornoYPropiedades();
        com.restaurante.swing.cliente.EnsambladorLoginSwing previo;
        synchronized (LOCK_ENSAMBLADOR_LOGIN) {
            previo = ensambladorLoginActivo;
            ensambladorLoginActivo = nuevo;
            if (nuevo.esModoRemoto() && !hookCierreLoginRegistrado) {
                Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                    com.restaurante.swing.cliente.EnsambladorLoginSwing activo;
                    synchronized (LOCK_ENSAMBLADOR_LOGIN) {
                        activo = ensambladorLoginActivo;
                        ensambladorLoginActivo = null;
                    }
                    if (activo != null) {
                        activo.close();
                    }
                }, "shutdown-sesion-api"));
                hookCierreLoginRegistrado = true;
            }
        }
        if (previo != null) {
            Thread.ofVirtual().name("cierre-ensamblador-previo").start(previo::close);
        }
        LoginControlador controlador = nuevo.controlador();
        Function<Usuario, Sistema> crearSistema = usuario -> {
            nuevo.iniciarEscuchaEventos();
            LoginDao empresaDao = new LoginDao();
            var adaptadorConfig = nuevo.adaptadorConfiguracion().orElse(null);
            PedidoPdfServicio.ConsultaConfiguracion proveedorEmpresa =
                    adaptadorConfig != null ? adaptadorConfig::cargarEmpresa : empresaDao::datosEmpresa;
            PoliticaAcceso politica = nuevo.crearPolitica(usuario);
            PedidosDao pedidosDao = new PedidosDao();
            Modelo.PedidosRepositorio repositorioPedidos = nuevo.crearRepositorioPedidos(pedidosDao);
            PedidoPdfServicio pdfServicio = new PedidoPdfServicio(
                    repositorioPedidos::verPedido,
                    repositorioPedidos::verPedidoDetalle,
                    proveedorEmpresa,
                    GeneradorPdfPedido.conEstructuraMensual(GeneradorPdfPedido.resolverDirectorioFacturasPorDefecto()),
                    PedidoPdfServicio.AbridorPdf.porDefecto(),
                    ServicioImpresionTicket::abrirVisor,
                    PedidoPdfServicio.ProcesadorSalidaTicket.porDefecto());
            Servicio.CierreCajaServicio cierreServicio = nuevo.esModoRemoto() ? null
                    : new Servicio.CierreCajaServicio(new Modelo.CierreCajaDao(), proveedorEmpresa,
                            new Servicio.GeneradorPdfCierre());
            var adaptadorOperacion = nuevo.adaptadorOperacion().orElse(null);
            ConsultaPedidosServicio consultaPedidosServicio = nuevo.esModoRemoto()
                    ? new ConsultaPedidosServicio(
                            repositorioPedidos,
                            politica,
                            null,
                            adaptadorOperacion != null ? adaptadorOperacion::registrarAuditoriaPedido : null)
                    : new ConsultaPedidosServicio(repositorioPedidos, politica);
            PedidosControlador pedidosControlador = new PedidosControlador(
                    new PedidoServicio(repositorioPedidos, politica), pdfServicio, politica,
                    consultaPedidosServicio,
                    cierreServicio);
            ControladoresCatalogo catalogos = crearControladoresCatalogo(nuevo, politica);
            Sistema ventana = new Sistema(usuario,
                    catalogos.salas(),
                    catalogos.platos(),
                    pedidosControlador,
                    catalogos.categorias(),
                    catalogos.favoritos(),
                    empresaDao,
                    nuevo.esModoRemoto() ? () -> nuevo.verificarVigenciaUsuario(usuario) : null,
                    nuevo.esModoRemoto() ? nuevo::close : null,
                    adaptadorConfig,
                    nuevo.adaptadorOperacion().orElse(null),
                    nuevo.adaptadorVariantes().orElse(null));
            ventana.setAutorizadorSupervisor(nuevo.crearAutorizadorSupervisor());
            return ventana;
        };
        java.util.function.Supplier<java.util.Optional<com.restaurante.shared.dto.RespuestaSaludDto>> proveedorSalud =
                nuevo.esModoRemoto()
                        ? () -> nuevo.adaptadorOperacion()
                                .flatMap(com.restaurante.swing.cliente.AdaptadorOperacionHttp::consultarSaludSegura)
                        : null;
        SwingUtilities.invokeLater(() -> {
            FrmLogin iniciar = new FrmLogin(controlador, crearSistema, proveedorSalud);
            iniciar.setVisible(true);
        });
    }

    /** Agrupa los controladores de catálogo inyectados según modo remoto (HTTP) o local (JDBC). */
    public record ControladoresCatalogo(
            SalasControlador salas,
            PlatosControlador platos,
            CategoriaControlador categorias,
            FavoritoControlador favoritos
    ) {
    }

    /** Crea los controladores de catálogo reutilizando el adaptador HTTP remoto cuando está configurado. */
    public static ControladoresCatalogo crearControladoresCatalogo(
            com.restaurante.swing.cliente.EnsambladorLoginSwing ensamblador,
            PoliticaAcceso politica
    ) {
        var remoto = ensamblador != null ? ensamblador.adaptadorCatalogo().orElse(null) : null;
        if (remoto != null) {
            return new ControladoresCatalogo(
                    new SalasControlador(new SalasServicio(remoto.salas(), politica)),
                    new PlatosControlador(new PlatosServicio(remoto.platos(), politica)),
                    new CategoriaControlador(new CategoriaServicio(remoto.categorias(), politica)),
                    new FavoritoControlador(new FavoritoServicio(remoto.favoritos(), politica))
            );
        }
        return new ControladoresCatalogo(
                new SalasControlador(new SalasServicio(new SalasDao(), politica)),
                new PlatosControlador(new PlatosServicio(new PlatosDao(), politica)),
                new CategoriaControlador(new CategoriaServicio(new CategoriaDao(), politica)),
                new FavoritoControlador(new FavoritoServicio(new FavoritoDao(), politica))
        );
    }
}
