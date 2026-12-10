package com.restaurante.shared;

import com.restaurante.shared.config.LectorArchivoEnv;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class LectorArchivoEnvTest {

    @Test
    void eliminaBomUtf8YPreservaBarrasInvertidasDeWindows(@TempDir Path tempDir) throws Exception {
        Path envFile = tempDir.resolve(".env");
        String contenido = "\uFEFFMYSQL_HOST=127.0.0.1\r\n"
                + "# comentario\r\n"
                + "IMPRESORA_TICKETS=\\\\CAJA\\POS-80\r\n"
                + "PDF_FACTURAS_DIR=C:\\Users\\Jose\\Restaurante\\facturas\r\n"
                + "MYSQL_PASSWORD=\"clave\\u1234$1'test\"\r\n"
                + "SIN_COMILLAS='valor_simple'\r\n";
        Files.write(envFile, contenido.getBytes(StandardCharsets.UTF_8));

        Map<String, String> mapa = LectorArchivoEnv.leerEstricto(envFile);

        assertThat(mapa).containsEntry("MYSQL_HOST", "127.0.0.1");
        assertThat(mapa).containsEntry("IMPRESORA_TICKETS", "\\\\CAJA\\POS-80");
        assertThat(mapa).containsEntry("PDF_FACTURAS_DIR", "C:\\Users\\Jose\\Restaurante\\facturas");
        assertThat(mapa).containsEntry("MYSQL_PASSWORD", "clave\\u1234$1'test");
        assertThat(mapa).containsEntry("SIN_COMILLAS", "valor_simple");
    }

    @Test
    void resuelveValorDesdeArchivoEnvCuandoFaltanPropiedadesYEntorno(@TempDir Path tempDir) throws Exception {
        Path envFile = tempDir.resolve("custom.env");
        Files.writeString(envFile, "IMPRESORA_COCINA_IP=192.168.1.99\nPDF_FORMATO=A4\n", StandardCharsets.UTF_8);

        String prevEnv = System.getProperty("restaurante.env");
        try {
            System.setProperty("restaurante.env", envFile.toString());
            assertThat(LectorArchivoEnv.resolverValor("IMPRESORA_COCINA_IP", "")).isEqualTo("192.168.1.99");
            assertThat(LectorArchivoEnv.resolverValor("PDF_FORMATO", "80MM")).isEqualTo("A4");
            assertThat(LectorArchivoEnv.resolverValor("CLAVE_INEXISTENTE", "respaldo")).isEqualTo("respaldo");
        } finally {
            if (prevEnv == null) {
                System.clearProperty("restaurante.env");
            } else {
                System.setProperty("restaurante.env", prevEnv);
            }
        }
    }
}
