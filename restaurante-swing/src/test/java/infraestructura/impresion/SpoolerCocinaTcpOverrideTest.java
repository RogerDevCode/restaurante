package infraestructura.impresion;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class SpoolerCocinaTcpOverrideTest {

    private String ipPrevia;
    private String puertoPrevio;
    private String envPrevio;

    @AfterEach
    void limpiarOverride() {
        SpoolerCocinaTcp.restablecerParaPruebas();
        restaurarPropiedad("IMPRESORA_COCINA_IP", ipPrevio);
        restaurarPropiedad("IMPRESORA_COCINA_PUERTO", puertoPrevio);
        restaurarPropiedad("restaurante.env", envPrevio);
    }

    private void prepararEntorno(Path envFalso) {
        ipPrevio = System.getProperty("IMPRESORA_COCINA_IP");
        puertoPrevio = System.getProperty("IMPRESORA_COCINA_PUERTO");
        envPrevio = System.getProperty("restaurante.env");
        System.setProperty("restaurante.env", envFalso.toString());
        System.clearProperty("IMPRESORA_COCINA_IP");
        System.clearProperty("IMPRESORA_COCINA_PUERTO");
    }

    private static void restaurarPropiedad(String clave, String valor) {
        if (valor == null) System.clearProperty(clave);
        else System.setProperty(clave, valor);
    }

    @Test
    void destinoConfiguradoPorSwingTienePrioridadSobreEntornoYBase() {
        SpoolerCocinaTcp.configurarDestinoCocina(" 192.168.50.25 ", 9101);

        assertThat(SpoolerCocinaTcp.obtenerIpCocinaConfigurada()).isEqualTo("192.168.50.25");
        assertThat(SpoolerCocinaTcp.obtenerPuertoCocinaConfigurado()).isEqualTo(9101);
    }

    @Test
    void overrideVacioEsTransparenteAlEntornoYBase() throws Exception {
        Path envFalso = Files.createTempFile("restaurante-", ".env");
        prepararEntorno(envFalso);
        System.setProperty("IMPRESORA_COCINA_IP", "10.20.30.40");
        System.setProperty("IMPRESORA_COCINA_PUERTO", "9200");

        SpoolerCocinaTcp.configurarDestinoCocina("   ", null);

        assertThat(SpoolerCocinaTcp.obtenerIpCocinaConfigurada()).isEqualTo("10.20.30.40");
        assertThat(SpoolerCocinaTcp.obtenerPuertoCocinaConfigurado()).isEqualTo(9200);
        Files.deleteIfExists(envFalso);
    }

    @Test
    void ipVaciaYpuertoInvalidoUsanValoresSegurosParaImpresoraLocal() throws Exception {
        Path envFalso = Files.createTempFile("restaurante-", ".env");
        prepararEntorno(envFalso);

        SpoolerCocinaTcp.configurarSesionRemota(true);
        SpoolerCocinaTcp.configurarDestinoCocina("   ", null);

        assertThat(SpoolerCocinaTcp.obtenerIpCocinaConfigurada()).isEmpty();
        assertThat(SpoolerCocinaTcp.obtenerPuertoCocinaConfigurado()).isEqualTo(9100);

        SpoolerCocinaTcp.configurarDestinoCocina("10.0.0.9", 70000);
        assertThat(SpoolerCocinaTcp.obtenerPuertoCocinaConfigurado()).isEqualTo(9100);
        assertThat(SpoolerCocinaTcp.isSesionRemota()).isTrue();
        Files.deleteIfExists(envFalso);
    }

    @Test
    void sesionRemotaSinOverrideNoConsultaJdbcLocalYUsaValoresPorDefecto() throws Exception {
        Path envFalso = Files.createTempFile("restaurante-", ".env");
        prepararEntorno(envFalso);
        SpoolerCocinaTcp.configurarSesionRemota(true);

        assertThat(SpoolerCocinaTcp.obtenerIpCocinaConfigurada()).isEmpty();
        assertThat(SpoolerCocinaTcp.obtenerPuertoCocinaConfigurado()).isEqualTo(9100);
        assertThat(SpoolerCocinaTcp.isFailoverHabilitado()).isTrue();
        assertThat(SpoolerCocinaTcp.isBuzzerHabilitado()).isTrue();
        Files.deleteIfExists(envFalso);
    }
}
