package com.restaurante.instalador;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ExtractorPayloadTest {

    @Test
    void extraeArchivosYPreservaEnvLicenciaYRespaldosEnActualizacion(@TempDir Path temp) throws Exception {
        Path zip = temp.resolve("payload.zip");
        byte[] jarNuevo = "JAR_V210".getBytes(StandardCharsets.UTF_8);
        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(zip))) {
            escribirEntrada(zos, "Restaurante.jar", jarNuevo);
            escribirEntrada(zos, ".env", "NO_DEBE_PISAR".getBytes(StandardCharsets.UTF_8));
            escribirEntrada(zos, "licencia.lic", "LIC_NO_DEBE_PISAR".getBytes(StandardCharsets.UTF_8));
            escribirEntrada(zos, "lib/test.jar", "LIB_NUEVA".getBytes(StandardCharsets.UTF_8));
        }

        Path destino = temp.resolve("app");
        Files.createDirectories(destino);
        Files.writeString(destino.resolve(".env"), "ENV_REAL_CLIENTE");
        Files.writeString(destino.resolve("licencia.lic"), "LIC_REAL_CLIENTE");
        Files.writeString(destino.resolve("Restaurante.jar"), "JAR_V200");

        ExtractorPayload.extraer(zip, destino, true);

        assertThat(Files.readString(destino.resolve("Restaurante.jar"))).isEqualTo("JAR_V210");
        assertThat(Files.readString(destino.resolve("lib/test.jar"))).isEqualTo("LIB_NUEVA");
        assertThat(Files.readString(destino.resolve(".env"))).isEqualTo("ENV_REAL_CLIENTE");
        assertThat(Files.readString(destino.resolve("licencia.lic"))).isEqualTo("LIC_REAL_CLIENTE");
    }

    @Test
    void bloqueaZipSlipMalicioso(@TempDir Path temp) throws Exception {
        Path zip = temp.resolve("malo.zip");
        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(zip))) {
            escribirEntrada(zos, "../escape.txt", "PWN".getBytes(StandardCharsets.UTF_8));
        }
        Path destino = temp.resolve("app");

        assertThatThrownBy(() -> ExtractorPayload.extraer(zip, destino, false))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("ruta");
    }

    @Test
    void validaChecksumSha256YDetectaAlteracion(@TempDir Path temp) throws Exception {
        Path dir = temp.resolve("pkg");
        Files.createDirectories(dir);
        Path archivo = dir.resolve("Restaurante.jar");
        Files.writeString(archivo, "CONTENIDO_ORIGINAL");
        String hash = ExtractorPayload.sha256Hex(archivo);
        Files.writeString(dir.resolve("ARTEFACTOS.sha256"), hash + "  Restaurante.jar\n");

        assertThat(ExtractorPayload.verificarSha256(dir)).isTrue();

        Files.writeString(archivo, "CONTENIDO_ALTERADO");
        assertThat(ExtractorPayload.verificarSha256(dir)).isFalse();
    }

    @Test
    void verificaPayloadEmbebidoContraSha256(@TempDir Path temp) throws Exception {
        Path payload = temp.resolve("payload.zip");
        Files.writeString(payload, "PAYLOAD_REAL_EMBEBIDO");
        String hash = ExtractorPayload.sha256Hex(payload);

        try (var is = Files.newInputStream(payload)) {
            assertThat(ExtractorPayload.verificarSha256Stream(is, hash)).isTrue();
        }
        try (var is = Files.newInputStream(payload)) {
            assertThat(ExtractorPayload.verificarSha256Stream(is, "0000000000000000000000000000000000000000000000000000000000000000")).isFalse();
        }
    }

    private static void escribirEntrada(ZipOutputStream zos, String nombre, byte[] data) throws Exception {
        zos.putNextEntry(new ZipEntry(nombre));
        zos.write(data);
        zos.closeEntry();
    }
}
