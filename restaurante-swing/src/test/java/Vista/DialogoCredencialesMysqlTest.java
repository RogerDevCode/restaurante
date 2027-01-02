package Vista;

import infraestructura.ProveedorConexionJdbc;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class DialogoCredencialesMysqlTest {

    private static final List<String> CLAVES = List.of(
            "MYSQL_HOST", "DB_HOST", "MYSQL_PORT", "DB_PORT",
            "MYSQL_DATABASE", "DB_NAME", "MYSQL_USER", "DB_USER",
            "MYSQL_PASSWORD", "DB_PASSWORD", "DB_URL"
    );

    @TempDir
    Path tempDir;

    @AfterEach
    void limpiarPropiedades() {
        for (String clave : CLAVES) {
            System.clearProperty(clave);
        }
    }

    @Test
    void retornaTrueSinPreguntarCuandoConexionInicialFunciona() {
        AtomicInteger prompts = new AtomicInteger();
        boolean ok = DialogoCredencialesMysql.asegurarConexionInteractiva(
                new ProveedorConexionJdbc(),
                tempDir.resolve(".env"),
                (sug, err) -> {
                    prompts.incrementAndGet();
                    return Optional.empty();
                },
                () -> {
                },
                3
        );
        assertTrue(ok);
        assertEquals(0, prompts.get());
    }

    @Test
    void pideCredencialesTrasError1045AplicaYGuardaEnEnvSiSeMarca() throws Exception {
        Path env = tempDir.resolve(".env");
        Files.writeString(env,
                "MYSQL_HOST=127.0.0.1\r\nMYSQL_PORT=3306\r\nMYSQL_DATABASE=restaurante\r\n"
                        + "MYSQL_USER=viejo\r\nMYSQL_PASSWORD=mala\r\nAUTH_TOKEN_SECRET=keep-me\r\n",
                StandardCharsets.UTF_8);

        AtomicInteger intentos = new AtomicInteger();
        AtomicInteger prompts = new AtomicInteger();

        boolean ok = DialogoCredencialesMysql.asegurarConexionInteractiva(
                new ProveedorConexionJdbc(),
                env,
                (sug, err) -> {
                    prompts.incrementAndGet();
                    assertTrue(err.contains("Acceso denegado"));
                    return Optional.of(new DialogoCredencialesMysql.CredencialesMysql(
                            "127.0.0.1", "3306", "restaurante", "root", "secreta".toCharArray(), true));
                },
                () -> {
                    if (intentos.incrementAndGet() == 1) {
                        throw new SQLException("Access denied for user 'viejo'@'localhost'", "28000", 1045);
                    }
                },
                3
        );

        assertTrue(ok);
        assertEquals(1, prompts.get());
        assertEquals("root", System.getProperty("MYSQL_USER"));
        assertEquals("root", System.getProperty("DB_USER"));
        assertEquals("secreta", System.getProperty("MYSQL_PASSWORD"));
        String contenido = Files.readString(env, StandardCharsets.UTF_8);
        assertTrue(contenido.contains("MYSQL_USER=root\r\n"));
        assertTrue(contenido.contains("MYSQL_PASSWORD=secreta\r\n"));
        assertTrue(contenido.contains("AUTH_TOKEN_SECRET=keep-me\r\n"));

        Path log = tempDir.resolve("logs/conexion-mysql.log");
        assertTrue(Files.isRegularFile(log), "debe registrar el fallo inicial en logs/conexion-mysql.log");
        String detalle = Files.readString(log, StandardCharsets.UTF_8);
        assertTrue(detalle.contains("etapa=conexionInicial"));
        assertTrue(detalle.contains("Access denied"));
        assertTrue(detalle.contains("vendorCode=1045"));
        assertFalse(detalle.contains("secreta"), "el log nunca debe contener la clave");
    }

    @Test
    void cancelarNoModificaEnvYRetornaFalse() throws Exception {
        Path env = tempDir.resolve(".env");
        String original = "MYSQL_USER=viejo\nMYSQL_PASSWORD=mala\n";
        Files.writeString(env, original, StandardCharsets.UTF_8);

        boolean ok = DialogoCredencialesMysql.asegurarConexionInteractiva(
                new ProveedorConexionJdbc(),
                env,
                (sug, err) -> Optional.empty(),
                () -> {
                    throw new SQLException("Access denied", "28000", 1045);
                },
                3
        );

        assertFalse(ok);
        assertEquals(original, Files.readString(env, StandardCharsets.UTF_8));

        String detalle = Files.readString(tempDir.resolve("logs/conexion-mysql.log"), StandardCharsets.UTF_8);
        assertTrue(detalle.contains("etapa=conexionInicial"));
        assertTrue(detalle.contains("SQLState=28000"));
        assertFalse(detalle.contains("mala"), "el log nunca debe contener la clave del .env");
    }

    @Test
    void reescribeDbUrlConservandoParametrosYNoGuardaSiFalla() throws Exception {
        Path env = tempDir.resolve(".env");
        String original = "DB_URL=jdbc:mysql://old:3306/olddb?useSSL=false&serverTimezone=UTC\n";
        Files.writeString(env, original, StandardCharsets.UTF_8);

        assertEquals(
                "jdbc:mysql://10.0.0.5:3307/restaurante?useSSL=false&serverTimezone=UTC",
                DialogoCredencialesMysql.reescribirDbUrl(
                        "jdbc:mysql://old:3306/olddb?useSSL=false&serverTimezone=UTC",
                        "10.0.0.5", "3307", "restaurante")
        );

        boolean ok = DialogoCredencialesMysql.asegurarConexionInteractiva(
                new ProveedorConexionJdbc(),
                env,
                (sug, err) -> Optional.of(new DialogoCredencialesMysql.CredencialesMysql(
                        "10.0.0.5", "3307", "restaurante", "root", "bad".toCharArray(), true)),
                () -> {
                    throw new SQLException("Communications link failure", "08S01", 0);
                },
                2
        );

        assertFalse(ok);
        assertEquals(original, Files.readString(env, StandardCharsets.UTF_8));
    }
}
