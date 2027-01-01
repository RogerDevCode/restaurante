package com.restaurante.instalador;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;

class ServicioInstalacionRealTest {

    @Test
    void ejecutaPasosDeCarpetaExtraccionLicenciaEnvYInformeEnInstalacionNueva(@TempDir Path temp) throws Exception {
        Path dest = temp.resolve("Restaurant-CAPIP_Sistemas");
        Path escritorio = temp.resolve("Desktop");
        Files.createDirectories(escritorio);

        Path payload = crearPayloadMinimo(temp.resolve("payload.zip"));
        Path licCliente = temp.resolve("cliente.lic");
        Files.writeString(licCliente, "LICENCIA_REAL_CLIENTE");

        ContextoInstalacion ctx = new ContextoInstalacion(
                EscenarioInstalacion.NUEVA,
                ModoInstalacion.PRODUCCION,
                false,
                dest,
                escritorio,
                payload,
                licCliente,
                "Restaurante El Sabor C.A.",
                "J-12345678-9",
                "127.0.0.1",
                3306,
                "restaurante",
                "root",
                "clave"
        );

        ServicioInstalacionReal servicio = new ServicioInstalacionReal(ctx);
        assertThat(servicio.ejecutarEtapa(new EtapaInstalacion("CARPETA", "", ""))).contains("Preparada");
        servicio.ejecutarEtapa(new EtapaInstalacion("EXTRAER", "", ""));
        servicio.ejecutarEtapa(new EtapaInstalacion("LICENCIA_ENV", "", ""));
        String informe = servicio.ejecutarEtapa(new EtapaInstalacion("ACCESO_INFORME", "", ""));

        assertThat(Files.exists(dest.resolve("Restaurante.jar"))).isTrue();
        assertThat(Files.exists(dest.resolve("LEEME_CONFIG_ENV.txt"))).isTrue();
        assertThat(Files.exists(dest.resolve(".env.example"))).isFalse();
        assertThat(Files.readString(dest.resolve("licencia.lic"))).isEqualTo("LICENCIA_REAL_CLIENTE");
        assertThat(Files.readString(dest.resolve(".env")))
                .contains("DB_NAME=restaurante")
                .contains("AUTH_TOKEN_SECRET=")
                .contains("BACKUP_HMAC_KEY=");
        assertThat(informe).endsWith(".txt");
        assertThat(Files.exists(Path.of(informe))).isTrue();
    }

    @Test
    void enActualizacionRespaldaBinariosYPreservaEnvYLicenciaDelCliente(@TempDir Path temp) throws Exception {
        Path dest = temp.resolve("Restaurant-CAPIP_Sistemas");
        Files.createDirectories(dest.resolve("lib"));
        Files.writeString(dest.resolve("Restaurante.jar"), "JAR_VIEJO");
        Files.writeString(dest.resolve("lib/a.jar"), "LIB_VIEJA");
        Files.writeString(dest.resolve(".env"), "ENV_DEL_CLIENTE");
        Files.writeString(dest.resolve("licencia.lic"), "LIC_DEL_CLIENTE");

        Path payload = crearPayloadMinimo(temp.resolve("payload.zip"));
        ContextoInstalacion ctx = new ContextoInstalacion(
                EscenarioInstalacion.ACTUALIZAR,
                ModoInstalacion.PRODUCCION,
                false,
                dest,
                temp.resolve("Desktop"),
                payload,
                null,
                null,
                null,
                "127.0.0.1",
                3306,
                "restaurante",
                "root",
                "clave"
        );

        ServicioInstalacionReal servicio = new ServicioInstalacionReal(ctx);
        servicio.ejecutarEtapa(new EtapaInstalacion("BACKUP_BINARIOS", "", ""));
        servicio.ejecutarEtapa(new EtapaInstalacion("ACTUALIZAR_BINARIOS", "", ""));

        assertThat(Files.readString(dest.resolve("backup_anterior/Restaurante.jar"))).isEqualTo("JAR_VIEJO");
        assertThat(Files.readString(dest.resolve("backup_anterior/lib/a.jar"))).isEqualTo("LIB_VIEJA");
        assertThat(Files.readString(dest.resolve("Restaurante.jar"))).isEqualTo("JAR_NUEVO");
        assertThat(Files.readString(dest.resolve(".env"))).isEqualTo("ENV_DEL_CLIENTE");
        assertThat(Files.readString(dest.resolve("licencia.lic"))).isEqualTo("LIC_DEL_CLIENTE");
    }

    @Test
    void comandoAccesoDirectoWindowsUsaWscriptIcono0YEscapaComillas() {
        String cmd = ServicioInstalacionReal.construirComandoAccesoDirectoPowerShell(
                Path.of("C:\\Restaurant-CAPIP_Sistemas"),
                Path.of("C:\\Users\\O'Brien\\OneDrive\\Escritorio\\Restaurante 2026.lnk"));

        assertThat(cmd)
                .contains("wscript.exe")
                .contains("iniciar_restaurante_silencioso.vbs")
                .contains("icono_restaurante.ico,0")
                .contains("O''Brien")
                .contains("WorkingDirectory")
                .contains("$s.Save()");
    }

    @Test
    void comandoAccesoDirectoDinamicoResuelveEscritorioConEnvironmentGetFolderPath() {
        String cmd = ServicioInstalacionReal.construirComandoAccesoDirectoEscritorioReal(
                Path.of("C:\\Restaurant-CAPIP_Sistemas"));

        assertThat(cmd)
                .contains("[Environment]::GetFolderPath('Desktop')")
                .contains("CommonDesktopDirectory")
                .contains("wscript.exe")
                .contains("icono_restaurante.ico,0");
    }

    @Test
    void resuelveMysqldumpDesdeRutaEstandarWindows(@TempDir Path temp) throws Exception {
        Path falsoDump = temp.resolve("mysqldump.exe");
        Files.writeString(falsoDump, "EXE");

        String resuelto = ServicioInstalacionReal.resolverMysqldump(
                List.of(temp.resolve("no_existe.exe"), falsoDump), false);

        assertThat(resuelto).isEqualTo(falsoDump.toAbsolutePath().toString());
    }

    @Test
    void divideSentenciasSqlIgnorandoComentariosYPuntoYComaEnStrings() {
        List<String> stmts = ServicioInstalacionReal.dividirSentenciasSql(
                "-- comentario\nCREATE TABLE t (a VARCHAR(10));\nINSERT INTO t VALUES ('a;b');\n/* bloque */ SELECT 1;\n");

        assertThat(stmts).hasSize(3);
        assertThat(stmts.get(0)).startsWith("CREATE TABLE t");
        assertThat(stmts.get(1)).contains("'a;b'");
        assertThat(stmts.get(2)).isEqualTo("SELECT 1");
    }

    private static Path crearPayloadMinimo(Path zip) throws Exception {
        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(zip))) {
            escribir(zos, "Restaurante.jar", "JAR_NUEVO");
            escribir(zos, "licencia_demo.lic", "LIC_DEMO");
            escribir(zos, "LEEME_CONFIG_ENV.txt", "GUIA ENV");
        }
        return zip;
    }

    private static void escribir(ZipOutputStream zos, String nombre, String contenido) throws Exception {
        zos.putNextEntry(new ZipEntry(nombre));
        zos.write(contenido.getBytes(StandardCharsets.UTF_8));
        zos.closeEntry();
    }
}
