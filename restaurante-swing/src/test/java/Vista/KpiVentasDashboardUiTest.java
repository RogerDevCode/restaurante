package Vista;

import Modelo.EstadisticasDashboard;
import javax.swing.JLabel;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class KpiVentasDashboardUiTest {

    @Test
    void detalleKpiMuestraBrutoCortesiaEIngresoYCabeEnTarjeta() {
        String html = ResumenKpiDashboard.detalleCortesias(
                new java.math.BigDecimal("120.00"), new java.math.BigDecimal("30.00"));
        JLabel tarjeta = new JLabel("<html>" + html + "</html>");
        tarjeta.setSize(320, 44);

        assertThat(html).contains("Cortesías: $30.00", "Ingreso por ventas: $90.00");
        assertThat(tarjeta.getPreferredSize().height).isLessThanOrEqualTo(tarjeta.getHeight());
    }

    @Test
    void historicoConCortesiaMayorQueFacturaMuestraNetoNegativoYAlerta() {
        String html = ResumenKpiDashboard.detalleCortesias(
                new java.math.BigDecimal("20.00"), new java.math.BigDecimal("35.00"));

        assertThat(html).contains("Cortesías: $35.00", "Ingreso por ventas: $-15.00",
                "Revisar inconsistencia histórica");
    }
}
