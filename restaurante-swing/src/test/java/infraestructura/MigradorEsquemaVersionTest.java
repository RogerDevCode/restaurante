package infraestructura;

import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.Test;

class MigradorEsquemaVersionTest {
    @Test
    void versionaReferenciaYCuotasPorPago() {
        assertThat(MigradorEsquemaJdbc.versionEsquemaActual()).isGreaterThanOrEqualTo(27);
    }
}
