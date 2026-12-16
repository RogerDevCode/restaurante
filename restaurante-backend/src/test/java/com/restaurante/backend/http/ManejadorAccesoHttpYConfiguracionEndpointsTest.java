package com.restaurante.backend.http;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.restaurante.backend.auth.RepositorioAutenticacion;
import com.restaurante.backend.auth.RepositorioSesionMesoneroBackend;
import com.restaurante.backend.auth.ServicioAutenticacion;
import com.restaurante.backend.auth.ServicioSesionMesoneroBackend;
import com.restaurante.backend.auth.ServicioTokensSesion;
import com.restaurante.backend.configuracion.RepositorioConfiguracionBackend;
import com.restaurante.backend.configuracion.ServicioConfiguracionBackend;
import com.restaurante.backend.salud.ServicioSaludBackend;
import com.restaurante.shared.dto.ConfiguracionOperativaDto;
import com.restaurante.shared.dto.EmpresaConfigDto;
import com.restaurante.shared.dto.ErrorApiDto;
import com.restaurante.shared.dto.EstadoTasaCambioDto;
import com.restaurante.shared.dto.IndicacionesCocinaDto;
import com.restaurante.shared.dto.RespuestaLoginDto;
import com.restaurante.shared.dto.ResultadoTasaCambioDto;
import com.restaurante.shared.dto.SolicitudActualizarConfiguracionDto;
import com.restaurante.shared.dto.SolicitudActualizarEmpresaDto;
import com.restaurante.shared.dto.SolicitudActualizarTasaDto;
import com.restaurante.shared.dto.SolicitudLoginDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import com.restaurante.shared.seguridad.CodificadorContrasenaPbkdf2;
import io.javalin.Javalin;
import io.javalin.testtools.JavalinTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class ManejadorAccesoHttpYConfiguracionEndpointsTest {

    private static final Instant INSTANTE = Instant.parse("2026-12-02T15:00:00Z");
    private static final byte[] SECRETO = "0123456789abcdef0123456789abcdef".getBytes(StandardCharsets.UTF_8);
    private static final String CLAVE_MESONERO_HEX =
            "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";

    private final Clock reloj = Clock.fixed(INSTANTE, ZoneOffset.UTC);
    private final ObjectMapper mapper = AplicacionBackend.crearObjectMapper();

    private static final class EstadoRepoMemoria implements RepositorioConfiguracionBackend {
        EmpresaConfigDto empresa = new EmpresaConfigDto(
                1, "J-12345678-0", "Restaurante Avila", "0212-1234567", "Chacao",
                "Gracias", new BigDecimal("40.0000"), new BigDecimal("16.00"),
                null, "Consumidor Final", "V-00000000", 24, true,
                "DEFAULT", "TERMICA_DIRECTA", "OPCION_B");
        Map<String, String> kv = new java.util.HashMap<>(Map.of(
                "modo_atencion", "OPCION_B",
                "imprimir_comanda_cocina", "1",
                "pantalla_cocina_token", "SECRETO-NO-EXPONER",
                "seguridad.rol.cajero.cobrar_pedidos", "1"
        ));
        Instant actualizadoTasa = INSTANTE.minus(Duration.ofHours(2));
        boolean lanzarTransitorio = false;
        boolean faltarEmpresa = false;
        boolean lanzarInternoInesperado = false;
        boolean lanzarConflictoTasa = false;

        @Override
        public Optional<EmpresaConfigDto> consultarEmpresa() {
            if (lanzarTransitorio) {
                throw new ExcepcionApi(CodigoErrorApi.SERVICIO_NO_DISPONIBLE, "BD no disponible");
            }
            if (lanzarInternoInesperado) {
                throw new RuntimeException("SQL SELECT password FROM secreto");
            }
            return faltarEmpresa ? Optional.empty() : Optional.of(empresa);
        }

        @Override
        public EmpresaConfigDto actualizarEmpresa(SolicitudActualizarEmpresaDto s) {
            empresa = new EmpresaConfigDto(
                    s.id(), s.rif(), s.nombre(), s.telefono(), s.direccion(), s.mensaje(),
                    empresa.tasaDolar(), s.ivaPorcentaje(), s.logoPath(),
                    s.clienteDefaultNombre(), s.clienteDefaultDocumento(),
                    s.mesesRetencionPedidos(), s.imprimirLogoTicket(),
                    s.impresoraTickets(), s.modoSalidaTickets(), s.modoAtencion());
            return empresa;
        }

        @Override
        public void actualizarLogoPath(String logoPath) {
            empresa = new EmpresaConfigDto(
                    empresa.id(), empresa.rif(), empresa.nombre(), empresa.telefono(), empresa.direccion(),
                    empresa.mensaje(), empresa.tasaDolar(), empresa.ivaPorcentaje(), logoPath,
                    empresa.clienteDefaultNombre(), empresa.clienteDefaultDocumento(),
                    empresa.mesesRetencionPedidos(), empresa.imprimirLogoTicket(),
                    empresa.impresoraTickets(), empresa.modoSalidaTickets(), empresa.modoAtencion());
        }

        @Override
        public ConfiguracionOperativaDto consultarConfiguracionOperativa() {
            return new ConfiguracionOperativaDto(kv, Map.of());
        }

        @Override
        public ConfiguracionOperativaDto actualizarConfiguracionOperativa(SolicitudActualizarConfiguracionDto s) {
            kv.putAll(s.valores());
            return new ConfiguracionOperativaDto(kv, Map.of());
        }

        @Override
        public TasaCambioCruda consultarTasaCambioCruda() {
            return new TasaCambioCruda(empresa.tasaDolar(), actualizadoTasa, 2);
        }

        @Override
        public ResultadoTasaCambioDto actualizarTasaYRecalcularPendientes(SolicitudActualizarTasaDto s, String actor) {
            if (lanzarConflictoTasa) {
                throw new ExcepcionApi(CodigoErrorApi.CONFLICTO, "Clave de idempotencia en conflicto");
            }
            BigDecimal anterior = empresa.tasaDolar();
            empresa = new EmpresaConfigDto(
                    empresa.id(), empresa.rif(), empresa.nombre(), empresa.telefono(), empresa.direccion(),
                    empresa.mensaje(), s.tasaNueva(), empresa.ivaPorcentaje(), empresa.logoPath(),
                    empresa.clienteDefaultNombre(), empresa.clienteDefaultDocumento(),
                    empresa.mesesRetencionPedidos(), empresa.imprimirLogoTicket(),
                    empresa.impresoraTickets(), empresa.modoSalidaTickets(), empresa.modoAtencion());
            actualizadoTasa = INSTANTE;
            return new ResultadoTasaCambioDto(anterior, s.tasaNueva(), 2,
                    new BigDecimal("200.00"), new BigDecimal("225.00"), List.of(10, 11), false);
        }
    }

    private ServicioAutenticacion crearAuth(AtomicReference<Set<String>> permisosCajero) {
        return crearAuth(permisosCajero, new AtomicBoolean(true));
    }

    private ServicioAutenticacion crearAuth(AtomicReference<Set<String>> permisosCajero, AtomicBoolean cajeroActivo) {
        CodificadorContrasenaPbkdf2 codificador = new CodificadorContrasenaPbkdf2();
        ServicioTokensSesion tokens = new ServicioTokensSesion(SECRETO, reloj, Duration.ofHours(8));
        String hash = codificador.hash("clave123".toCharArray());
        RepositorioAutenticacion repoAuth = new RepositorioAutenticacion() {
            private UsuarioAuthRegistro admin() {
                return new UsuarioAuthRegistro(1, "Admin", "admin@rest.local", hash, "Administrador", true);
            }

            private UsuarioAuthRegistro cajero() {
                return new UsuarioAuthRegistro(2, "Cajero1", "cajero@rest.local", hash, "Cajero", cajeroActivo.get());
            }

            @Override
            public Optional<UsuarioAuthRegistro> buscarPorIdentificador(String id) {
                if ("admin@rest.local".equals(id)) return Optional.of(admin());
                if ("cajero@rest.local".equals(id)) return Optional.of(cajero());
                return Optional.empty();
            }

            @Override
            public Optional<UsuarioAuthRegistro> buscarPorId(int usuarioId) {
                if (usuarioId == 1) return Optional.of(admin());
                if (usuarioId == 2) return Optional.of(cajero());
                return Optional.empty();
            }

            @Override public boolean estaBloqueado(int usuarioId, long ahoraMs) { return false; }
            @Override public void registrarIntentoFallidoAtomico(int usuarioId, int maxIntentos, long duracionMs, long ahoraMs) { }
            @Override public void limpiarIntentos(int usuarioId) { }
            @Override public void actualizarHashPasswordSiCoincide(int usuarioId, String esperada, String hashAct) { }

            @Override
            public Set<String> cargarPermisosRol(String rol) {
                return "Administrador".equals(rol)
                        ? com.restaurante.shared.seguridad.CatalogoRolesPermisos.todosLosPermisos()
                        : permisosCajero.get();
            }
        };
        return new ServicioAutenticacion(repoAuth, codificador, tokens, reloj);
    }

    private Javalin crearApp(EstadoRepoMemoria repoConfig, AtomicReference<Set<String>> permisosCajero) {
        ServicioAutenticacion auth = crearAuth(permisosCajero);
        ServicioSaludBackend salud = new ServicioSaludBackend(() -> true, reloj, "restaurante-backend", "dev");
        ServicioConfiguracionBackend srvConfig = new ServicioConfiguracionBackend(repoConfig, reloj, ZoneOffset.UTC);
        return new AplicacionBackend(salud, auth, srvConfig, reloj, 30).crearApp();
    }

    @Test
    void beforeMatchedAplicaAuthYPermisosYPermiteLecturaYSoloAdminEscritura() {
        EstadoRepoMemoria repo = new EstadoRepoMemoria();
        AtomicReference<Set<String>> permisosCajero = new AtomicReference<>(Set.of("COBRAR_PEDIDOS"));
        Javalin app = crearApp(repo, permisosCajero);

        JavalinTest.test(app, (server, client) -> {
            assertThat(client.get("/api/v1/empresa").code()).isEqualTo(401);
            assertThat(client.get("/api/v1/configuracion").code()).isEqualTo(401);
            assertThat(client.get("/api/v1/tasa-cambio").code()).isEqualTo(401);
            assertThat(client.get("/api/v1/ruta-inexistente").code()).isEqualTo(404);

            String tokenCajero = mapper.readValue(
                    client.post("/api/v1/auth/login", new SolicitudLoginDto("cajero@rest.local", "clave123", "CAJA-1"))
                            .body().string(), RespuestaLoginDto.class).token();
            String tokenAdmin = mapper.readValue(
                    client.post("/api/v1/auth/login", new SolicitudLoginDto("admin@rest.local", "clave123", "CAJA-0"))
                            .body().string(), RespuestaLoginDto.class).token();

            // Cajero autenticado puede consultar
            var getEmpresa = client.get("/api/v1/empresa", req -> req.header("Authorization", "Bearer " + tokenCajero));
            assertThat(getEmpresa.code()).isEqualTo(200);
            EmpresaConfigDto empresaDto = mapper.readValue(getEmpresa.body().string(), EmpresaConfigDto.class);
            assertThat(empresaDto.rif()).isEqualTo("J-12345678-0");

            var getConfig = client.get("/api/v1/configuracion", req -> req.header("Authorization", "Bearer " + tokenCajero));
            assertThat(getConfig.code()).isEqualTo(200);
            ConfiguracionOperativaDto configDto = mapper.readValue(getConfig.body().string(), ConfiguracionOperativaDto.class);
            assertThat(configDto.valores()).containsEntry("modo_atencion", "OPCION_B")
                    .doesNotContainKeys("pantalla_cocina_token", "seguridad.rol.cajero.cobrar_pedidos");

            // Cajero sin EDITAR_CONFIGURACION recibe 403 en PUT /empresa, /configuracion y /tasa-cambio
            var putEmpresaForbidden = client.put("/api/v1/empresa",
                    new SolicitudActualizarEmpresaDto(
                            1, "J-99999999-1", "Otro", "0414-0001122", "Altamira",
                            "Bienvenidos", new BigDecimal("16.00"), null, "Consumidor Final", "V-00000000",
                            24, false, "DEFAULT", "TERMICA_DIRECTA", "OPCION_B"),
                    req -> req.header("Authorization", "Bearer " + tokenCajero));
            assertThat(putEmpresaForbidden.code()).isEqualTo(403);

            var putConfigForbidden = client.put("/api/v1/configuracion",
                    new SolicitudActualizarConfiguracionDto(Map.of("modo_atencion", "OPCION_A")),
                    req -> req.header("Authorization", "Bearer " + tokenCajero));
            assertThat(putConfigForbidden.code()).isEqualTo(403);
            assertThat(mapper.readValue(putConfigForbidden.body().string(), ErrorApiDto.class).codigo())
                    .isEqualTo("PROHIBIDO");

            var putTasaForbidden = client.put("/api/v1/tasa-cambio",
                    new SolicitudActualizarTasaDto(new BigDecimal("45.0000"), "k1"),
                    req -> req.header("Authorization", "Bearer " + tokenCajero));
            assertThat(putTasaForbidden.code()).isEqualTo(403);

            // Admin puede actualizar empresa (sin alterar tasa_dolar), config y tasa
            var putEmpresaOk = client.put("/api/v1/empresa",
                    new SolicitudActualizarEmpresaDto(
                            1, "J-99999999-1", "Arepera Nueva", "0414-0001122", "Altamira",
                            "Bienvenidos", new BigDecimal("16.00"), null, "Consumidor Final", "V-00000000",
                            24, false, "EPSON-80", "VISOR_PDF", "OPCION_C"),
                    req -> req.header("Authorization", "Bearer " + tokenAdmin));
            assertThat(putEmpresaOk.code()).isEqualTo(200);
            EmpresaConfigDto empresaAct = mapper.readValue(putEmpresaOk.body().string(), EmpresaConfigDto.class);
            assertThat(empresaAct.nombre()).isEqualTo("Arepera Nueva");
            assertThat(empresaAct.tasaDolar()).isEqualByComparingTo("40.0000");

            var putTasaOk = client.put("/api/v1/tasa-cambio",
                    new SolicitudActualizarTasaDto(new BigDecimal("45.5000"), "idem-1"),
                    req -> req.header("Authorization", "Bearer " + tokenAdmin));
            assertThat(putTasaOk.code()).isEqualTo(200);
            ResultadoTasaCambioDto resTasa = mapper.readValue(putTasaOk.body().string(), ResultadoTasaCambioDto.class);
            assertThat(resTasa.tasaAnterior()).isEqualByComparingTo("40.0000");
            assertThat(resTasa.tasaNueva()).isEqualByComparingTo("45.5000");

            var getTasa = client.get("/api/v1/tasa-cambio", req -> req.header("Authorization", "Bearer " + tokenCajero));
            assertThat(getTasa.code()).isEqualTo(200);
            EstadoTasaCambioDto estadoTasa = mapper.readValue(getTasa.body().string(), EstadoTasaCambioDto.class);
            assertThat(estadoTasa.tasaDolar()).isEqualByComparingTo("45.5000");
            assertThat(estadoTasa.desactualizada()).isFalse();
            assertThat(estadoTasa.pedidosAbiertosAfectados()).isEqualTo(2);

            // Validacion HTTP 400 para tasa con >4 decimales, cuerpo null o clave restringida
            var tasa5Dec = client.put("/api/v1/tasa-cambio", "{\"tasaNueva\":45.12345}",
                    req -> req.header("Authorization", "Bearer " + tokenAdmin));
            assertThat(tasa5Dec.code()).isEqualTo(400);
            assertThat(mapper.readValue(tasa5Dec.body().string(), ErrorApiDto.class).codigo())
                    .isEqualTo("VALIDACION");

            var configProhibida = client.put("/api/v1/configuracion",
                    "{\"valores\":{\"tasa_dolar\":\"99.00\"}}",
                    req -> req.header("Authorization", "Bearer " + tokenAdmin));
            assertThat(configProhibida.code()).isEqualTo(400);

            var configIvaProhibida = client.put("/api/v1/configuracion",
                    "{\"valores\":{\"iva_porcentaje\":\"16.00\"}}",
                    req -> req.header("Authorization", "Bearer " + tokenAdmin));
            assertThat(configIvaProhibida.code()).isEqualTo(400);

            var empresaEncInyeccion = client.put("/api/v1/empresa",
                    new SolicitudActualizarEmpresaDto(
                            1, "J-99999999-1", "Arepera", "0414", "Altamira",
                            "Bienvenidos", new BigDecimal("16.00"), null, "Consumidor Final", "V-00000000",
                            24, false, "EPSON", "TERMICA_DIRECTA", "OPCION_B"),
                    req -> req.header("Authorization", "Bearer " + tokenAdmin));
            assertThat(empresaEncInyeccion.code()).isEqualTo(200);

            for (String payloadInvalido : List.of(
                    "{\"id\":1,\"rif\":\"ENC:AES256GCM:fake\",\"nombre\":\"A\",\"telefono\":\"1\",\"direccion\":\"D\",\"ivaPorcentaje\":16,\"mesesRetencionPedidos\":24,\"imprimirLogoTicket\":true,\"modoSalidaTickets\":\"TERMICA_DIRECTA\",\"modoAtencion\":\"OPCION_B\"}",
                    "{\"id\":1,\"rif\":\"" + "J".repeat(31) + "\",\"nombre\":\"A\",\"telefono\":\"1\",\"direccion\":\"D\",\"ivaPorcentaje\":16,\"mesesRetencionPedidos\":24,\"imprimirLogoTicket\":true,\"modoSalidaTickets\":\"TERMICA_DIRECTA\",\"modoAtencion\":\"OPCION_B\"}",
                    "{\"id\":1,\"rif\":\"J-1\",\"nombre\":\"A\",\"telefono\":\"1\",\"direccion\":\"D\",\"ivaPorcentaje\":-0.01,\"mesesRetencionPedidos\":24,\"imprimirLogoTicket\":true,\"modoSalidaTickets\":\"TERMICA_DIRECTA\",\"modoAtencion\":\"OPCION_B\"}",
                    "{\"id\":1,\"rif\":\"J-1\",\"nombre\":\"A\",\"telefono\":\"1\",\"direccion\":\"D\",\"ivaPorcentaje\":100.01,\"mesesRetencionPedidos\":24,\"imprimirLogoTicket\":true,\"modoSalidaTickets\":\"TERMICA_DIRECTA\",\"modoAtencion\":\"OPCION_B\"}",
                    "{\"id\":1,\"rif\":\"J-1\",\"nombre\":\"A\",\"telefono\":\"1\",\"direccion\":\"D\",\"ivaPorcentaje\":16.005,\"mesesRetencionPedidos\":24,\"imprimirLogoTicket\":true,\"modoSalidaTickets\":\"TERMICA_DIRECTA\",\"modoAtencion\":\"OPCION_B\"}"
            )) {
                var resInv = client.put("/api/v1/empresa", payloadInvalido,
                        req -> req.header("Authorization", "Bearer " + tokenAdmin));
                assertThat(resInv.code()).isEqualTo(400);
            }

            Map<String, String> excesoClaves = new java.util.LinkedHashMap<>();
            for (int i = 1; i <= 21; i++) {
                excesoClaves.put("impresora_tickets_" + i, "DEFAULT");
            }
            var config21Claves = client.put("/api/v1/configuracion",
                    mapper.writeValueAsString(Map.of("valores", excesoClaves)),
                    req -> req.header("Authorization", "Bearer " + tokenAdmin));
            assertThat(config21Claves.code()).isEqualTo(400);
            assertThat(mapper.readValue(config21Claves.body().string(), ErrorApiDto.class).codigo())
                    .isEqualTo("VALIDACION");

            var bodyNulo = client.put("/api/v1/empresa", "null",
                    req -> req.header("Authorization", "Bearer " + tokenAdmin));
            assertThat(bodyNulo.code()).isEqualTo(400);

            // NumberFormatException dentro de JSON malformado no filtra detalle JDK interno
            var badNum = client.put("/api/v1/tasa-cambio", "{\"tasaNueva\":\"no-es-numero\"}",
                    req -> req.header("Authorization", "Bearer " + tokenAdmin));
            assertThat(badNum.code()).isEqualTo(400);
            ErrorApiDto errNum = mapper.readValue(badNum.body().string(), ErrorApiDto.class);
            assertThat(errNum.mensaje()).isEqualTo("Cuerpo JSON inválido o incompleto");

            // 409 Conflicto de idempotencia en tasa
            repo.lanzarConflictoTasa = true;
            var conflictRes = client.put("/api/v1/tasa-cambio",
                    new SolicitudActualizarTasaDto(new BigDecimal("46.0000"), "idem-1"),
                    req -> req.header("Authorization", "Bearer " + tokenAdmin));
            assertThat(conflictRes.code()).isEqualTo(409);
            repo.lanzarConflictoTasa = false;

            // 404 si empresa falta en BD
            repo.faltarEmpresa = true;
            assertThat(client.get("/api/v1/empresa", req -> req.header("Authorization", "Bearer " + tokenAdmin)).code())
                    .isEqualTo(404);
            repo.faltarEmpresa = false;

            // 500 error inesperado no expone texto interno SQL
            repo.lanzarInternoInesperado = true;
            var err500 = client.get("/api/v1/empresa", req -> req.header("Authorization", "Bearer " + tokenAdmin));
            assertThat(err500.code()).isEqualTo(500);
            assertThat(err500.body().string()).doesNotContain("SELECT").doesNotContain("secreto");
            repo.lanzarInternoInesperado = false;

            // Logout revoca token y beforeMatched rechaza con 401 posteriores peticiones en /empresa y /tasa-cambio
            assertThat(client.post("/api/v1/auth/logout", "", req -> req.header("Authorization", "Bearer " + tokenCajero)).code())
                    .isEqualTo(204);
            assertThat(client.get("/api/v1/empresa", req -> req.header("Authorization", "Bearer " + tokenCajero)).code())
                    .isEqualTo(401);
            assertThat(client.get("/api/v1/tasa-cambio", req -> req.header("Authorization", "Bearer " + tokenCajero)).code())
                    .isEqualTo(401);

            // Fallo transitorio en repositorio responde 503
            repo.lanzarTransitorio = true;
            assertThat(client.get("/api/v1/empresa", req -> req.header("Authorization", "Bearer " + tokenAdmin)).code())
                    .isEqualTo(503);
        });
    }

    @Test
    void rutasDeConfiguracionDevuelven503CuandoBdNoEstaConfigurada() {
        ServicioSaludBackend salud = new ServicioSaludBackend(() -> false, reloj, "restaurante-backend", "dev");
        Javalin appSinBd = new AplicacionBackend(salud, null, null, reloj, 30).crearApp();

        JavalinTest.test(appSinBd, (server, client) -> {
            assertThat(client.get("/api/v1/empresa").code()).isEqualTo(503);
            assertThat(client.get("/api/v1/configuracion").code()).isEqualTo(503);
            assertThat(client.get("/api/v1/tasa-cambio").code()).isEqualTo(503);
            assertThat(client.put("/api/v1/tasa-cambio", "{}").code()).isEqualTo(503);
        });
    }

    @Test
    void beforeMatchedRechazaRolVacioPublicoMixtoYRevocacionDinamicaSinRelogin() {
        AtomicReference<Set<String>> permisosCajero = new AtomicReference<>(Set.of("EDITAR_CONFIGURACION"));
        AtomicBoolean cajeroActivo = new AtomicBoolean(true);
        ServicioAutenticacion auth = crearAuth(permisosCajero, cajeroActivo);
        ManejadorErroresHttp manejadorErrores = new ManejadorErroresHttp(reloj);
        ManejadorAccesoHttp manejadorAcceso = new ManejadorAccesoHttp(auth);

        Javalin appMixta = Javalin.create(cfg -> {
            manejadorErrores.registrar(cfg.routes);
            manejadorAcceso.registrar(cfg.routes);
            new ControladorAuthHttp(auth, 30, reloj).registrar(cfg.routes);
            cfg.routes.get("/test/sin-roles", ctx -> ctx.result("NO"));
            cfg.routes.get("/test/publico-mixto", ctx -> ctx.result("NO"),
                    RolRuta.PUBLICO, RolRuta.AUTENTICADO);
            cfg.routes.get("/test/autenticado-mas-editar", ctx -> ctx.result("OK"),
                    RolRuta.AUTENTICADO, RolRuta.EDITAR_CONFIGURACION);
        });

        JavalinTest.test(appMixta, (server, client) -> {
            assertThat(client.get("/test/sin-roles").code()).isEqualTo(500);
            assertThat(client.get("/test/publico-mixto").code()).isEqualTo(500);

            String tokenCajero = mapper.readValue(
                    client.post("/api/v1/auth/login", new SolicitudLoginDto("cajero@rest.local", "clave123", "CAJA-1"))
                            .body().string(), RespuestaLoginDto.class).token();
            String tokenAdmin = mapper.readValue(
                    client.post("/api/v1/auth/login", new SolicitudLoginDto("admin@rest.local", "clave123", "CAJA-ADMIN"))
                            .body().string(), RespuestaLoginDto.class).token();

            assertThat(client.get("/test/autenticado-mas-editar",
                    req -> req.header("Authorization", "Bearer " + tokenCajero)).code()).isEqualTo(200);
            assertThat(client.get("/test/autenticado-mas-editar",
                    req -> req.header("Authorization", "Bearer " + tokenAdmin)).code()).isEqualTo(200);

            // Revocación dinámica del permiso del rol en runtime -> 403 sin re-login
            permisosCajero.set(Set.of("COBRAR_PEDIDOS"));
            assertThat(client.get("/test/autenticado-mas-editar",
                    req -> req.header("Authorization", "Bearer " + tokenCajero)).code()).isEqualTo(403);

            // Desactivación del usuario en BD tras emitir token -> 401 sin re-login
            cajeroActivo.set(false);
            assertThat(client.get("/test/autenticado-mas-editar",
                    req -> req.header("Authorization", "Bearer " + tokenCajero)).code()).isEqualTo(401);
        });
    }

    @Test
    void indicacionesCocinaConTokenMesoneroDevuelveSoloIndicacionesYSinToken401() {
        EstadoRepoMemoria repo = new EstadoRepoMemoria();
        repo.kv.put("indicaciones_cocina", "Sin cebolla\nBien fría\nPara llevar");
        AtomicReference<Set<String>> permisosCajero = new AtomicReference<>(Set.of("COBRAR_PEDIDOS"));
        ServicioAutenticacion auth = crearAuth(permisosCajero);
        ServicioSesionMesoneroBackend sesiones = new ServicioSesionMesoneroBackend(
                new RepositorioSesionMesoneroBackend() {
                    @Override
                    public Optional<String> claveActualHex() {
                        return Optional.of(CLAVE_MESONERO_HEX);
                    }

                    @Override
                    public Optional<String> nombreMesoneroActivo(int idMesonero) {
                        return idMesonero == 12 ? Optional.of("Ana Pérez") : Optional.empty();
                    }
                }, mapper, reloj);
        ServicioSaludBackend salud = new ServicioSaludBackend(() -> true, reloj, "restaurante-backend", "dev");
        ServicioConfiguracionBackend srvConfig = new ServicioConfiguracionBackend(repo, reloj, ZoneOffset.UTC);
        Javalin app = new AplicacionBackend(salud, auth, srvConfig, null, null, sesiones, reloj).crearApp();
        String tokenMesonero = tokenMesoneroPwa();

        JavalinTest.test(app, (server, client) -> {
            assertThat(client.get("/api/v1/configuracion/indicaciones-cocina").code()).isEqualTo(401);

            var resp = client.get("/api/v1/configuracion/indicaciones-cocina",
                    req -> req.header("Authorization", "Bearer " + tokenMesonero));
            assertThat(resp.code()).isEqualTo(200);
            String body = resp.body().string();
            IndicacionesCocinaDto dto = mapper.readValue(body, IndicacionesCocinaDto.class);
            assertThat(dto.indicaciones()).containsExactly("Sin cebolla", "Bien fría", "Para llevar");
            assertThat(body)
                    .doesNotContain("modo_atencion")
                    .doesNotContain("pantalla_cocina_token")
                    .doesNotContain("SECRETO-NO-EXPONER")
                    .doesNotContain("valores");
        });
    }

    @Test
    void logoPostYGetRechazanPayloadsInvalidosYPathTraversal(@TempDir Path tempDir) throws Exception {
        Path carpetaLogos = tempDir.resolve("logos");
        EstadoRepoMemoria repoConfig = new EstadoRepoMemoria();
        ServicioConfiguracionBackend srvConfig = new ServicioConfiguracionBackend(repoConfig, reloj, ZoneOffset.UTC);
        ServicioAutenticacion auth = crearAuth(new AtomicReference<>(Set.of("COBRAR_PEDIDOS")));
        String tokenAdmin = auth.iniciarSesion(new SolicitudLoginDto("admin@rest.local", "clave123", "CAJA-1")).token();
        ServicioSaludBackend salud = new ServicioSaludBackend(() -> true, reloj, "restaurante-backend", "dev");
        Javalin app = new AplicacionBackend(salud, auth, srvConfig, null, null, null, reloj)
                .conCarpetaLogos(carpetaLogos)
                .crearApp();

        JavalinTest.test(app, (server, client) -> {
            // POST sin imagen válida -> 400
            String basuraB64 = Base64.getEncoder().encodeToString("<html><script>alert(1)</script></html>".getBytes(StandardCharsets.UTF_8));
            assertThat(client.post("/api/v1/configuracion/logo",
                    "{\"nombreArchivo\":\"x.png\",\"contenidoBase64\":\"" + basuraB64 + "\"}",
                    req -> req.header("Authorization", "Bearer " + tokenAdmin)).code()).isEqualTo(400);

            // POST imagen > 4096 px -> 400 (bomba de dimensiones)
            var imgGigante = new java.awt.image.BufferedImage(4097, 1, java.awt.image.BufferedImage.TYPE_INT_RGB);
            ByteArrayOutputStream baosGigante = new ByteArrayOutputStream();
            javax.imageio.ImageIO.write(imgGigante, "png", baosGigante);
            String giganteB64 = Base64.getEncoder().encodeToString(baosGigante.toByteArray());
            assertThat(client.post("/api/v1/configuracion/logo",
                    "{\"nombreArchivo\":\"gigante.png\",\"contenidoBase64\":\"" + giganteB64 + "\"}",
                    req -> req.header("Authorization", "Bearer " + tokenAdmin)).code()).isEqualTo(400);

            // PUT /empresa con rutas fuera de config/logo_empresa.* -> 400
            for (String rutaMala : List.of("../../.env", "/etc/passwd.png", "config/otro.png")) {
                assertThat(client.put("/api/v1/empresa",
                        "{\"rif\":\"J-1\",\"nombre\":\"Rest\",\"telefono\":\"\",\"direccion\":\"\",\"mensaje\":\"\",\"tasaDolar\":1,\"ivaPorcentaje\":16,\"logoPath\":\"" + rutaMala + "\"}",
                        req -> req.header("Authorization", "Bearer " + tokenAdmin)).code()).isEqualTo(400);
            }

            // POST con PNG 1x1 válido -> 200 y persiste logo_path en empresa + GET devuelve mismo PNG
            byte[] png1x1 = Base64.getDecoder().decode(
                    "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=");
            String pngB64 = Base64.getEncoder().encodeToString(png1x1);
            var postOk = client.post("/api/v1/configuracion/logo",
                    "{\"nombreArchivo\":\"logo.png\",\"contenidoBase64\":\"" + pngB64 + "\"}",
                    req -> req.header("Authorization", "Bearer " + tokenAdmin));
            assertThat(postOk.code()).isEqualTo(200);
            assertThat(postOk.body().string()).contains("config/logo_empresa.png");
            assertThat(repoConfig.empresa.logoPath()).isEqualTo("config/logo_empresa.png");
            assertThat(Files.isRegularFile(carpetaLogos.resolve("logo_empresa.png"))).isTrue();

            var getOk = client.get("/api/v1/configuracion/logo",
                    req -> req.header("Authorization", "Bearer " + tokenAdmin));
            assertThat(getOk.code()).isEqualTo(200);
            String getBody = getOk.body().string();
            assertThat(getBody).contains("config/logo_empresa.png").contains(pngB64);

            // Symlink escape fuera de carpetaLogos -> 404
            Path secretoExterno = tempDir.resolve("externo.png");
            Files.write(secretoExterno, png1x1);
            Files.deleteIfExists(carpetaLogos.resolve("logo_empresa.png"));
            Files.createSymbolicLink(carpetaLogos.resolve("logo_empresa.png"), secretoExterno);
            assertThat(client.get("/api/v1/configuracion/logo",
                    req -> req.header("Authorization", "Bearer " + tokenAdmin)).code()).isEqualTo(404);
        });
    }

    private String tokenMesoneroPwa() {
        try {
            String json = "{\"sub\":12,\"cedula\":\"V-12\",\"nombre\":\"Ana Pérez\",\"rol\":\"MESONERO\",\"iat\":"
                    + reloj.millis() + ",\"exp\":" + (reloj.millis() + Duration.ofHours(2).toMillis())
                    + ",\"nonce\":\"fase5\"}";
            String payload = Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(json.getBytes(StandardCharsets.UTF_8));
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(HexFormat.of().parseHex(CLAVE_MESONERO_HEX), "HmacSHA256"));
            return payload + "." + HexFormat.of().formatHex(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }
}
