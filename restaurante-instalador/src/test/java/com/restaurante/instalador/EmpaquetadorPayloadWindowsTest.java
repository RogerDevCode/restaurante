package com.restaurante.instalador;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.assertj.core.api.Assertions.assertThat;

class EmpaquetadorPayloadWindowsTest {

    @Test
    void empaquetaSoloEsencialesWindowsYExcluyeLinuxFuentesDocsVideosYEnvExample(@TempDir Path temp) throws Exception {
        Path origen = temp.resolve("Restaurante_Ejecutable");
        Files.createDirectories(origen.resolve("lib"));
        Files.createDirectories(origen.resolve("docs"));
        Files.createDirectories(origen.resolve("videos"));
        Files.createDirectories(origen.resolve("src/Vista"));
        Files.createDirectories(origen.resolve("logs"));
        Files.createDirectories(origen.resolve("respaldos"));
        Files.createDirectories(origen.resolve("runtime/jre21"));
        Files.createDirectories(origen.resolve("capip_claves_maestras"));

        // Permitidos
        Files.writeString(origen.resolve("Restaurante.jar"), "JAR1");
        Files.writeString(origen.resolve("RestauranteBackend.jar"), "JAR2");
        Files.writeString(origen.resolve("RestauranteCliente.jar"), "JAR3");
        Files.writeString(origen.resolve("RestauranteLauncher.jar"), "JAR4");
        Files.writeString(origen.resolve("lib/mysql-connector.jar"), "LIB");
        Files.writeString(origen.resolve("iniciar_restaurante.bat"), "@echo off");
        Files.writeString(origen.resolve("iniciar_backend.bat"), "@echo off");
        Files.writeString(origen.resolve("iniciar_cliente.bat"), "@echo off");
        Files.writeString(origen.resolve("iniciar_restaurante_silencioso.vbs"), "WScript");
        Files.writeString(origen.resolve("icono_restaurante.ico"), "ICO");
        Files.writeString(origen.resolve("capip_publica.der"), "PUB");
        Files.writeString(origen.resolve("licencia_demo.lic"), "LIC");
        Files.writeString(origen.resolve("BD.sql"), "SQL1");
        Files.writeString(origen.resolve("BD-con-platos.sql"), "SQL2");
        Files.writeString(origen.resolve("actualizar_bd.sql"), "SQL3");
        Files.writeString(origen.resolve("VERSION.txt"), "APP_VERSION=2.1.0\n");

        // Prohibidos (Linux, .env.example, .env vivo, fuentes, .class, docs, videos, estado, claves maestras, instaladores viejos)
        Files.writeString(origen.resolve("iniciar_restaurante.sh"), "#!/bin/bash");
        Files.writeString(origen.resolve("iniciar_backend.sh"), "#!/bin/bash");
        Files.writeString(origen.resolve("iniciar_cliente.sh"), "#!/bin/bash");
        Files.writeString(origen.resolve(".env.example"), "EXAMPLE");
        Files.writeString(origen.resolve(".env"), "SECRETO_REAL");
        Files.writeString(origen.resolve("licencia.lic"), "LIC_CLIENTE");
        Files.writeString(origen.resolve("docs/manual.html"), "DOC");
        Files.writeString(origen.resolve("videos/demo.mp4"), "VID");
        Files.writeString(origen.resolve("src/Vista/App.java"), "class App{}");
        Files.writeString(origen.resolve("App.class"), "BYTECODE");
        Files.writeString(origen.resolve("logs/app.log"), "LOG");
        Files.writeString(origen.resolve("respaldos/b.sql"), "BACKUP");
        Files.writeString(origen.resolve("runtime/jre21/java.exe"), "JRE");
        Files.writeString(origen.resolve("capip_claves_maestras/capip_privada.pem"), "PRIV");
        Files.writeString(origen.resolve("instalacion_completa_un_clic.bat"), "OLD_INST");
        Files.writeString(origen.resolve("instalador_inteligente_1clic.ps1"), "OLD_PS1");

        Path zipSalida = temp.resolve("payload.zip");
        int total = EmpaquetadorPayloadWindows.generar(origen, zipSalida);
        Set<String> entradas = leerEntradas(zipSalida);

        assertThat(total).isEqualTo(entradas.size());
        assertThat(entradas).contains(
                "Restaurante.jar",
                "RestauranteBackend.jar",
                "RestauranteCliente.jar",
                "RestauranteLauncher.jar",
                "lib/mysql-connector.jar",
                "iniciar_restaurante.bat",
                "iniciar_backend.bat",
                "iniciar_cliente.bat",
                "iniciar_restaurante_silencioso.vbs",
                "icono_restaurante.ico",
                "capip_publica.der",
                "licencia_demo.lic",
                "BD.sql",
                "BD-con-platos.sql",
                "actualizar_bd.sql",
                "VERSION.txt",
                "LEEME_CONFIG_ENV.txt"
        );
        assertThat(entradas).noneMatch(n -> n.endsWith(".sh"));
        assertThat(entradas).noneMatch(n -> n.endsWith(".env.example"));
        assertThat(entradas).noneMatch(n -> n.equals(".env"));
        assertThat(entradas).noneMatch(n -> n.equals("licencia.lic"));
        assertThat(entradas).noneMatch(n -> n.endsWith(".java") || n.endsWith(".class"));
        assertThat(entradas).noneMatch(n -> n.startsWith("docs/") || n.startsWith("videos/") || n.startsWith("src/"));
        assertThat(entradas).noneMatch(n -> n.startsWith("logs/") || n.startsWith("respaldos/") || n.startsWith("runtime/"));
        assertThat(entradas).noneMatch(n -> n.startsWith("capip_claves_maestras/"));
        assertThat(entradas).noneMatch(n -> n.startsWith("instalacion_completa_un_clic") || n.startsWith("instalador_inteligente_1clic"));
    }

    @Test
    void empaquetaLeemeConInstruccionesClarasParaEditarEnv(@TempDir Path temp) throws Exception {
        Path origen = temp.resolve("orig");
        Files.createDirectories(origen);
        Files.writeString(origen.resolve("Restaurante.jar"), "J");
        Path zipSalida = temp.resolve("payload.zip");

        EmpaquetadorPayloadWindows.generar(origen, zipSalida);

        String contenido = null;
        try (ZipInputStream zis = new ZipInputStream(Files.newInputStream(zipSalida))) {
            ZipEntry e;
            while ((e = zis.getNextEntry()) != null) {
                if ("LEEME_CONFIG_ENV.txt".equals(e.getName())) {
                    contenido = new String(zis.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                    break;
                }
            }
        }
        assertThat(contenido).isNotNull()
                .contains(".env")
                .contains("DB_HOST")
                .contains("DB_PORT")
                .contains("DB_USER")
                .contains("DB_PASSWORD")
                .contains("C:\\Restaurant-CAPIP_Sistemas");
    }

    private static Set<String> leerEntradas(Path zip) throws Exception {
        Set<String> s = new TreeSet<>();
        try (ZipInputStream zis = new ZipInputStream(Files.newInputStream(zip))) {
            ZipEntry e;
            while ((e = zis.getNextEntry()) != null) {
                s.add(e.getName());
            }
        }
        return s;
    }
}
