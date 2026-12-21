package Modelo;

import Servicio.ConfiguracionServicio;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * SSOT legado: el servicio resuelve la tasa desde el KV (configuracion_sistema) y solo
 * cae al espejo {@code config.tasa_dolar} cuando el KV falta o es inválido; el overlay
 * de {@link LoginDao} nunca deja que un KV en cero anule la tasa del espejo.
 */
class TasaDolarSsocTest {

    private ConfiguracionServicio servicioConRespaldo(ConfiguracionRepositorio repo, BigDecimal respaldo) {
        return new ConfiguracionServicio(repo, () -> 0, (t, u, k) -> null, () -> respaldo);
    }

    @Test
    void tasaVigenteUsaKvAunqueElRespaldoDifiera() {
        ConfiguracionRepositorioMemoria repo = new ConfiguracionRepositorioMemoria();
        repo.guardar(ConfigClaves.TASA_DOLAR, "947.40");

        BigDecimal tasa = servicioConRespaldo(repo, new BigDecimal("1014.0000")).tasaDolarVigente();

        assertThat(tasa).isEqualByComparingTo("947.40");
    }

    @Test
    void tasaVigenteCaAlEspejoCuandoKvFaltaEsCeroOInvalido() {
        ConfiguracionRepositorioMemoria repo = new ConfiguracionRepositorioMemoria();
        ConfiguracionServicio servicio = servicioConRespaldo(repo, new BigDecimal("1014.0000"));

        assertThat(servicio.tasaDolarVigente()).isEqualByComparingTo("1014.0000");

        repo.guardar(ConfigClaves.TASA_DOLAR, "0.0000");
        servicio.recargar();
        assertThat(servicio.tasaDolarVigente()).isEqualByComparingTo("1014.0000");

        repo.guardar(ConfigClaves.TASA_DOLAR, "abc");
        servicio.recargar();
        assertThat(servicio.tasaDolarVigente()).isEqualByComparingTo("1014.0000");
    }

    @Test
    void tasaVigenteNullCuandoNingunaFuenteEsValida() {
        ConfiguracionRepositorioMemoria repo = new ConfiguracionRepositorioMemoria();
        assertThat(servicioConRespaldo(repo, null).tasaDolarVigente()).isNull();
    }

    @Test
    void overlayLoginDaoRespetaKvValidaYPreservaEspejoSiKvEsCero() throws Exception {
        ConfiguracionRepositorioMemoria repo = new ConfiguracionRepositorioMemoria();
        LoginDao dao = new LoginDao(mock(infraestructura.ProveedorConexionJdbc.class),
                mock(infraestructura.PasswordHasher.class), repo);
        Method overlay = LoginDao.class.getDeclaredMethod("aplicarConfiguracionClaveValor", Config.class);
        overlay.setAccessible(true);

        repo.guardar(ConfigClaves.TASA_DOLAR, "947.40");
        Config conKvValida = new Config();
        conKvValida.setTasaDolar(new BigDecimal("1014.0000"));
        overlay.invoke(dao, conKvValida);
        assertThat(conKvValida.getTasaDolar()).isEqualByComparingTo("947.40");

        repo.guardar(ConfigClaves.TASA_DOLAR, "0.0000");
        Config conKvCero = new Config();
        conKvCero.setTasaDolar(new BigDecimal("1014.0000"));
        overlay.invoke(dao, conKvCero);
        assertThat(conKvCero.getTasaDolar()).isEqualByComparingTo("1014.0000");
    }
}
