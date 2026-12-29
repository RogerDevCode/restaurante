package Vista;

import Servicio.PlanPagosCobro.Metodo;
import com.restaurante.shared.error.ExcepcionApi;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DialogoCobroDivisionEquitativaUiTest extends UiTestBase {

    @Test
    void precargaCuotaSobreSaldoRestanteSinPreHornearIgtf() throws Exception {
        enEdt(() -> {
            PanelCobroMultimetodo panel = new PanelCobroMultimetodo(
                    new BigDecimal("30.00"),
                    new BigDecimal("1200.00"),
                    new BigDecimal("40.00"),
                    true,
                    () -> {},
                    () -> {},
                    () -> {});

            // 1. Primer comensal paga 1/3 en EFECTIVO_USD ($10.00) -> saldo restante baja a $20.00
            panel.manejarAtajoMetodo(Metodo.EFECTIVO_USD);
            var r1 = panel.aplicarCuotaDivisionEquitativa(3);
            assertThat(r1.cuotaUsd()).isEqualByComparingTo("10.00");
            assertThat(panel.estadoActual().pendienteUsdCents()).isEqualTo(2000L);

            // 2. Dos comensales restantes dividen el saldo restante ($20.00 / Bs 800.00) ÷ 2 en TRANSFERENCIA (sin IGTF)
            panel.manejarAtajoMetodo(Metodo.TRANSFERENCIA);
            var r2 = panel.aplicarCuotaDivisionEquitativa(2);
            assertThat(r2.cuotaUsd()).isEqualByComparingTo("10.00");
            assertThat(r2.cuotaBs()).isEqualByComparingTo("400.00");
            assertThat(panel.estadoActual().pendienteUsdCents()).isEqualTo(1000L);
            assertThat(panel.estadoActual().lineas())
                    .anyMatch(l -> l.metodo() == Metodo.TRANSFERENCIA
                            && l.aplicado().compareTo(new BigDecimal("400.00")) == 0);

            // 3. Rechaza dividir $10.00 entre 51 personas
            assertThatThrownBy(() -> panel.aplicarCuotaDivisionEquitativa(51))
                    .isInstanceOf(ExcepcionApi.class);
        });
    }
}
