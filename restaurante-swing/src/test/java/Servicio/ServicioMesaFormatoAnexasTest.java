package Servicio;

import java.util.List;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ServicioMesaFormatoAnexasTest {

    @Test
    void formateaMesaPrincipalSinAnexasConUnaYConVariasEnModoCompactoYCompleto() {
        assertThat(ServicioMesa.formatearMesaConAnexas("P-2", List.of(), false)).isEqualTo("P-2");
        assertThat(ServicioMesa.formatearMesaConAnexas("P-2", List.of("P-5"), false)).isEqualTo("P-2 (+ P-5)");
        assertThat(ServicioMesa.formatearMesaConAnexas("P-2", List.of("T-3"), true)).isEqualTo("P-2 (+ T-3)");
        assertThat(ServicioMesa.formatearMesaConAnexas("P-2", List.of("P-5", "P-6", "T-3"), true))
                .isEqualTo("P-2 (+3)");
        assertThat(ServicioMesa.formatearMesaConAnexas("P-2", List.of("P-5", "P-6", "T-3"), false))
                .isEqualTo("P-2 (+ P-5, P-6, T-3)");
    }
}
