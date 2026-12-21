package Vista;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;

/** Renderiza el desglose no fiscal de cortesías e ingreso para los KPI del dashboard. */
final class ResumenKpiDashboard {

    private ResumenKpiDashboard() {}

    static String detalleCortesias(BigDecimal consumoFacturado, BigDecimal cortesias) {
        BigDecimal consumo = valor(consumoFacturado);
        BigDecimal cortesia = valor(cortesias);
        BigDecimal ingreso = consumo.subtract(cortesia).setScale(2, RoundingMode.HALF_UP);
        StringBuilder html = new StringBuilder("<span style='color:#666666;font-size:10px;'>Cortesías: $")
                .append(String.format(Locale.US, "%.2f", cortesia))
                .append(" · Ingreso por ventas: $")
                .append(String.format(Locale.US, "%.2f", ingreso))
                .append("</span>");
        if (ingreso.signum() < 0) {
            html.append("<br><span style='color:#b42318;font-size:10px;font-weight:bold;'>"
                    + "Revisar inconsistencia histórica</span>");
        }
        return html.toString();
    }

    private static BigDecimal valor(BigDecimal monto) {
        return monto == null ? BigDecimal.ZERO.setScale(2) : monto.setScale(2, RoundingMode.HALF_UP);
    }
}
