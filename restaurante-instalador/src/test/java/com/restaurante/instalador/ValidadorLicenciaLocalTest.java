package com.restaurante.instalador;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class ValidadorLicenciaLocalTest {

    @Test
    void rechazaArchivoInexistente() {
        DatosLicencia d = ValidadorLicenciaLocal.validar(
                Path.of("/no/existe/licencia.lic"),
                Path.of("Restaurante_Ejecutable/capip_publica.der"));

        assertThat(d.valida()).isFalse();
        assertThat(d.mensajeError()).containsIgnoringCase("existe");
    }

    @Test
    void rechazaArchivoBasuraOAlterado(@TempDir Path temp) throws Exception {
        Path falsa = temp.resolve("licencia.lic");
        Files.writeString(falsa, "NO_ES_UNA_LICENCIA_VALIDA");

        DatosLicencia d = ValidadorLicenciaLocal.validar(
                falsa,
                Path.of("Restaurante_Ejecutable/capip_publica.der"));

        assertThat(d.valida()).isFalse();
        assertThat(d.mensajeError()).isNotBlank();
    }

    @Test
    void leeFirmaRealDeLicenciaDemoConClavePublicaCapip() {
        Path licDemo = Path.of("Restaurante_Ejecutable/licencia_demo.lic");
        Path pubKey = Path.of("Restaurante_Ejecutable/capip_publica.der");
        org.junit.jupiter.api.Assumptions.assumeTrue(Files.exists(licDemo) && Files.exists(pubKey));

        DatosLicencia d = ValidadorLicenciaLocal.validar(licDemo, pubKey);

        // Verifica que la clave pública EC (capip_publica.der) se cargó y la firma se validó sin error técnico.
        if (d.valida()) {
            assertThat(d.nombreEmpresa()).isNotBlank();
            assertThat(d.rif()).isNotBlank();
            assertThat(d.vencimiento()).isNotBlank();
        } else {
            assertThat(d.mensajeError())
                    .isNotBlank()
                    .doesNotContain("No se pudo validar", "KeyFactory", "algKey", "X509");
        }
    }
}
