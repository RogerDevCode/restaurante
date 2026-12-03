package Servicio;

import Modelo.DetallePedido;
import Modelo.ErrorAplicacionException;
import com.restaurante.shared.error.ExcepcionApi;
import com.restaurante.shared.finanzas.CalculadoraMonetariaPedido;
import com.restaurante.shared.finanzas.LineaPedidoCalculo;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * Adaptador del motor monetario compartido {@link CalculadoraMonetariaPedido} para la capa legacy.
 */
public final class CalculoMonetarioPedido {

    private static final int ESCALA_MONEDA = CalculadoraMonetariaPedido.ESCALA_MONEDA;

    private CalculoMonetarioPedido() {
    }

    public static CalculoLinea calcularLinea(
            BigDecimal precioBase,
            int cantidad,
            String monedaBase,
            Boolean aplicaIva,
            Boolean precioIncluyeIva,
            BigDecimal ivaPorcentaje,
            BigDecimal tasa) {
        try {
            return desdeCompartida(CalculadoraMonetariaPedido.calcularLinea(
                    precioBase, cantidad, monedaBase, aplicaIva, precioIncluyeIva, ivaPorcentaje, tasa));
        } catch (ExcepcionApi ex) {
            throw ErrorAplicacionException.validacion(ex.getMessage());
        }
    }

    public static CalculoPedido calcularPedido(List<DetallePedido> detalles, BigDecimal tasa) {
        if (detalles == null || detalles.isEmpty()) {
            throw ErrorAplicacionException.validacion("El pedido debe incluir detalles para calcular sus importes.");
        }
        List<LineaPedidoCalculo> entradas = new ArrayList<>(detalles.size());
        for (DetallePedido d : detalles) {
            if (d == null) {
                throw ErrorAplicacionException.validacion("El pedido contiene una línea nula.");
            }
            entradas.add(new LineaPedidoCalculo(
                    d.getPrecioDecimal(),
                    d.getCantidad(),
                    d.getMonedaBase(),
                    d.getAplicaIva(),
                    d.getPrecioIncluyeIva(),
                    d.getIvaPorcentaje()
            ));
        }
        try {
            CalculadoraMonetariaPedido.CalculoPedido res = CalculadoraMonetariaPedido.calcularPedido(entradas, tasa);
            List<CalculoLinea> lineas = new ArrayList<>(res.lineas().size());
            for (CalculadoraMonetariaPedido.CalculoLinea l : res.lineas()) {
                lineas.add(desdeCompartida(l));
            }
            return new CalculoPedido(
                    lineas,
                    res.baseImponibleVes(),
                    res.exentoVes(),
                    res.ivaVes(),
                    res.totalVes(),
                    res.totalUsdReferencia(),
                    res.tasa(),
                    res.ajusteCambioBs()
            );
        } catch (ExcepcionApi ex) {
            throw ErrorAplicacionException.validacion(ex.getMessage());
        }
    }

    private static CalculoLinea desdeCompartida(CalculadoraMonetariaPedido.CalculoLinea l) {
        return new CalculoLinea(
                l.monedaBase(),
                l.baseImponibleFuente(),
                l.exentoFuente(),
                l.ivaFuente(),
                l.totalFuente(),
                l.baseImponibleVes(),
                l.exentoVes(),
                l.ivaVes(),
                l.totalVes(),
                l.totalUsdReferencia(),
                l.ajusteCambioBs()
        );
    }

    private static BigDecimal convertirADolaresReferencia(BigDecimal montoVes, BigDecimal tasa) {
        return CalculadoraMonetariaPedido.convertirADolaresReferencia(montoVes, tasa);
    }

    public record CalculoLinea(
            String monedaBase,
            BigDecimal baseImponibleFuente,
            BigDecimal exentoFuente,
            BigDecimal ivaFuente,
            BigDecimal totalFuente,
            BigDecimal baseImponibleVes,
            BigDecimal exentoVes,
            BigDecimal ivaVes,
            BigDecimal totalVes,
            BigDecimal totalUsdReferencia,
            BigDecimal ajusteCambioBs) {

        public BigDecimal baseImponibleUsd(BigDecimal tasa) {
            return "VES".equals(monedaBase)
                    ? convertirADolaresReferencia(baseImponibleVes, tasa)
                    : baseImponibleFuente;
        }

        public BigDecimal exentoUsd(BigDecimal tasa) {
            return "VES".equals(monedaBase)
                    ? convertirADolaresReferencia(exentoVes, tasa)
                    : exentoFuente;
        }

        public BigDecimal ivaUsd(BigDecimal tasa) {
            return "VES".equals(monedaBase)
                    ? convertirADolaresReferencia(ivaVes, tasa)
                    : ivaFuente;
        }

        public BigDecimal subtotalUsd(BigDecimal tasa) {
            return baseImponibleUsd(tasa).add(exentoUsd(tasa)).setScale(ESCALA_MONEDA, RoundingMode.HALF_UP);
        }

        public BigDecimal subtotalVes() {
            return baseImponibleVes.add(exentoVes).setScale(ESCALA_MONEDA, RoundingMode.HALF_UP);
        }

        public BigDecimal totalUsd(BigDecimal tasa) {
            return subtotalUsd(tasa).add(ivaUsd(tasa)).setScale(ESCALA_MONEDA, RoundingMode.HALF_UP);
        }
    }

    public record CalculoPedido(
            List<CalculoLinea> lineas,
            BigDecimal baseImponibleVes,
            BigDecimal exentoVes,
            BigDecimal ivaVes,
            BigDecimal totalVes,
            BigDecimal totalUsdReferencia,
            BigDecimal tasa,
            BigDecimal ajusteCambioBs) {

        private static final BigDecimal CERO = new BigDecimal("0.00");

        public CalculoPedido {
            lineas = List.copyOf(lineas);
        }

        public BigDecimal totalUsd() {
            return subtotalUsd().add(ivaUsd()).setScale(ESCALA_MONEDA, RoundingMode.HALF_UP);
        }

        public BigDecimal subtotalVes() {
            return baseImponibleVes.add(exentoVes).setScale(ESCALA_MONEDA, RoundingMode.HALF_UP);
        }

        public BigDecimal baseImponibleUsd() {
            BigDecimal base = CERO;
            for (CalculoLinea linea : lineas) {
                if ("VES".equals(linea.monedaBase())) {
                    base = base.add(convertirADolaresReferencia(linea.baseImponibleVes(), tasa));
                } else {
                    base = base.add(linea.baseImponibleFuente());
                }
            }
            return base.setScale(ESCALA_MONEDA, RoundingMode.HALF_UP);
        }

        public BigDecimal exentoUsd() {
            BigDecimal exento = CERO;
            for (CalculoLinea linea : lineas) {
                if ("VES".equals(linea.monedaBase())) {
                    exento = exento.add(convertirADolaresReferencia(linea.exentoVes(), tasa));
                } else {
                    exento = exento.add(linea.exentoFuente());
                }
            }
            return exento.setScale(ESCALA_MONEDA, RoundingMode.HALF_UP);
        }

        public BigDecimal subtotalUsd() {
            BigDecimal subtotal = CERO;
            for (CalculoLinea linea : lineas) {
                if ("VES".equals(linea.monedaBase())) {
                    subtotal = subtotal.add(convertirADolaresReferencia(
                            linea.baseImponibleVes().add(linea.exentoVes()), tasa));
                } else {
                    subtotal = subtotal.add(linea.baseImponibleFuente()).add(linea.exentoFuente());
                }
            }
            return subtotal.setScale(ESCALA_MONEDA, RoundingMode.HALF_UP);
        }

        public BigDecimal ivaUsd() {
            BigDecimal iva = CERO;
            for (CalculoLinea linea : lineas) {
                if ("VES".equals(linea.monedaBase())) {
                    iva = iva.add(convertirADolaresReferencia(linea.ivaVes(), tasa));
                } else {
                    iva = iva.add(linea.ivaFuente());
                }
            }
            return iva.setScale(ESCALA_MONEDA, RoundingMode.HALF_UP);
        }
    }
}
