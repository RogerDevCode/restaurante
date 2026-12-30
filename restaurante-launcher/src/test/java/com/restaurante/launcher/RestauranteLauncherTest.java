package com.restaurante.launcher;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.time.Duration;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class RestauranteLauncherTest {

    @Test
    void instaladorGeneraEnvConSecretosAleatoriosYNoSobrescribeExistente(@TempDir Path dirConEspacios) throws Exception {
        Path subDir = dirConEspacios.resolve("Restaurante 2026");
        Files.createDirectories(subDir);
        Files.writeString(subDir.resolve(".env.example"),
                "DB_HOST=127.0.0.1\nDB_PORT=3306\nDB_NAME=restaurante\nDB_USER=restaurante_app\n"
                        + "DB_PASSWORD=CAMBIAR_POR_CLAVE_LOCAL_APP\nBACKUP_HMAC_KEY=\n",
                StandardCharsets.UTF_8);

        Path envCreado = InstaladorWindowsJava.inicializarOProtegerEnv(
                subDir, "127.0.0.1", "3306", "restaurante", "restaurante_app");
        String contenido1 = Files.readString(envCreado, StandardCharsets.UTF_8);

        assertThat(contenido1).doesNotContain("CAMBIAR_POR_CLAVE_LOCAL_APP");
        assertThat(contenido1).contains("AUTH_TOKEN_SECRET=");
        assertThat(contenido1).contains("BACKUP_HMAC_KEY=");

        if (!BuscadorJava21.esWindows()) {
            Set<PosixFilePermission> perms = Files.getPosixFilePermissions(envCreado);
            assertThat(perms).containsExactlyInAnyOrder(
                    PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE);
        }

        // Segunda invocación no debe sobrescribir un .env ya configurado
        Path env2 = InstaladorWindowsJava.inicializarOProtegerEnv(
                subDir, "10.0.0.5", "3307", "otra_bd", "otro_user");
        assertThat(Files.readString(env2, StandardCharsets.UTF_8)).isEqualTo(contenido1);
    }

    @Test
    void esperarSaludBackendDetectaEndpointHttp200() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/v1/health", ex -> {
            byte[] body = "{\"estado\":\"OK\"}".getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, body.length);
            ex.getResponseBody().write(body);
            ex.close();
        });
        server.start();
        try {
            URI uri = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
            assertThat(LanzadorProcesos.esperarSaludBackend(uri, Duration.ofSeconds(3))).isTrue();
            assertThat(LanzadorProcesos.esHostLocal("127.0.0.1")).isTrue();
            assertThat(LanzadorProcesos.esHostLocal("192.168.1.50")).isFalse();
        } finally {
            server.stop(0);
        }
    }

    @Test
    void parsearSentenciasSqlIgnoraComentariosYDivideCorrectamente() {
        String sql = """
                -- Comentario inicial
                # Otro comentario
                DELETE FROM detalle_pedidos;
                UPDATE mesas
                   SET estado = 'LIBRE';
                """;
        List<String> sentencias = EjecutorMantenimientoSql.parsearSentenciasSql(sql);
        assertThat(sentencias).hasSize(2);
        assertThat(sentencias.get(0)).isEqualTo("DELETE FROM detalle_pedidos");
        assertThat(sentencias.get(1)).contains("UPDATE mesas").contains("SET estado = 'LIBRE'");
    }

    @Test
    void cliRespondeComandosBasicosYRechazaDesconocidos(@TempDir Path dir) throws Exception {
        Files.writeString(dir.resolve(".env"), "DB_PASSWORD=demo\n", StandardCharsets.UTF_8);
        assertThat(RestauranteLauncherMain.ejecutarCli(dir, "--help")).isEqualTo(0);
        assertThat(RestauranteLauncherMain.ejecutarCli(dir, "--proteger-env")).isEqualTo(0);
        assertThat(RestauranteLauncherMain.ejecutarCli(dir, "--listar-impresoras")).isEqualTo(0);
        assertThat(RestauranteLauncherMain.ejecutarCli(dir, "--limpiar-hoy")).isEqualTo(2);
        assertThat(RestauranteLauncherMain.ejecutarCli(dir, "--eliminar-ventas")).isEqualTo(2);
        assertThat(RestauranteLauncherMain.ejecutarCli(dir, "--comando-inexistente")).isEqualTo(2);
    }

    @Test
    void instaladorPreservaClaveRealCuandoFaltaSoloAuthSecretEnEnv(@TempDir Path dir) throws Exception {
        Files.writeString(dir.resolve(".env"),
                "DB_HOST=10.1.2.3\nDB_PASSWORD=MiClaveRealSegura99\nBACKUP_HMAC_KEY=deadbeef\nAUTH_TOKEN_SECRET=CAMBIAR_POR_CLAVE_LOCAL_APP\n",
                StandardCharsets.UTF_8);
        Path env = InstaladorWindowsJava.inicializarOProtegerEnv(dir, "127.0.0.1", "3306", "restaurante", "restaurante_app");
        String actualizado = Files.readString(env, StandardCharsets.UTF_8);
        assertThat(actualizado).contains("DB_HOST=10.1.2.3");
        assertThat(actualizado).contains("DB_PASSWORD=MiClaveRealSegura99");
        assertThat(actualizado).contains("BACKUP_HMAC_KEY=deadbeef");
        assertThat(actualizado).doesNotContain("CAMBIAR_POR_CLAVE_LOCAL_APP");
    }

    @Test
    void resolverScriptSqlEncuentraEnMantenimientoAvanzadoYFallbackEnRaiz(@TempDir Path dir) throws Exception {
        Path raizSql = dir.resolve("limpiar_para_comenzar_hoy.sql");
        Files.writeString(raizSql, "DELETE FROM pedidos;", StandardCharsets.UTF_8);
        assertThat(EjecutorMantenimientoSql.resolverScriptSql(dir, "limpiar_para_comenzar_hoy.sql"))
                .isEqualTo(raizSql);

        Path mantDir = dir.resolve("mantenimiento_avanzado");
        Files.createDirectories(mantDir);
        Path mantSql = mantDir.resolve("limpiar_para_comenzar_hoy.sql");
        Files.writeString(mantSql, "DELETE FROM pedidos;", StandardCharsets.UTF_8);
        assertThat(EjecutorMantenimientoSql.resolverScriptSql(dir, "limpiar_para_comenzar_hoy.sql"))
                .isEqualTo(mantSql);
    }
}
