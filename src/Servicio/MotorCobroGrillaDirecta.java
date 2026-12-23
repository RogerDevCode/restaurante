package Servicio;

import Servicio.PlanPagosCobro.Linea;
import Servicio.PlanPagosCobro.Metodo;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Motor puro de cálculo y máquina de estados para pantallas de cobro directo multimétodo
 * (Pantalla B Multimétodo y Pantalla C Grilla POS Directa).
 *
 * <p>Opera internamente en céntimos enteros ({@code usdCents}, {@code bsCents}) y tasa en
 * diezmilésimas enteras para eliminar residuos de punto flotante al combinar 3 o más métodos
 * entre USD y VES. Sin dependencias de Swing ni de persistencia.</p>
 */
public final class MotorCobroGrillaDirecta {

    /** Métodos editables en la grilla numérica en orden visual canónico. */
    public static final List<Metodo> METODOS_GRILLA = List.of(
            Metodo.EFECTIVO_USD,
            Metodo.EFECTIVO_BS,
            Metodo.TARJETA,
            Metodo.PAGO_MOVIL,
            Metodo.TRANSFERENCIA,
            Metodo.CASHEA
    );

    private static final BigInteger DIEZ_MIL = BigInteger.valueOf(10_000L);
    private static final BigInteger CINCO_MIL = BigInteger.valueOf(5_000L);
    private static final BigInteger CIEN_MIL = BigInteger.valueOf(100_000L);
    private static final BigInteger CINCUENTA_MIL = BigInteger.valueOf(50_000L);
    private static final BigInteger CINCO = BigInteger.valueOf(5L);
    private static final BigInteger DOS = BigInteger.TWO;
    private static final long TOLERANCIA_MINIMA_BS_CENTS = 5L;

    /** Entrada de una fila de cobro para reconciliación en céntimos enteros. */
    public record EntradaFila(Metodo metodo, long montoCents, String referencia, int cuotas) {
        public EntradaFila {
            Objects.requireNonNull(metodo, "metodo");
            if (metodo == Metodo.CORTESIA) {
                throw new IllegalArgumentException("La cortesía se gestiona de forma aislada.");
            }
            if (montoCents < 0L) {
                throw new IllegalArgumentException("El monto no puede ser negativo.");
            }
            referencia = referencia == null || referencia.isBlank() ? null : referencia.trim();
        }
    }

    /** Resultado de una acción por tecla de atajo (F2–F6, F9). */
    public record ResultadoAtajo(boolean aplicado, Metodo metodo, boolean prellenadoConSaldo, boolean seleccionarTexto) { }

    /** Estado inmutable calculado por el motor tras cualquier cambio. */
    public record EstadoCobro(
            List<Linea> lineas,
            long totalUsdCents,
            long totalBsCents,
            long aplicadoUsdCents,
            long aplicadoBsCents,
            long pendienteUsdCents,
            long pendienteBsCents,
            long vueltoUsdCents,
            long vueltoBsCents,
            boolean cubierto,
            boolean valido,
            boolean puedeCobrar,
            String errorValidacion,
            String motivoCortesia,
            boolean defaultPreload,
            Metodo metodoActivo
    ) {
        public BigDecimal pendienteUsd() { return desdeCentimos(pendienteUsdCents); }
        public BigDecimal pendienteBs() { return desdeCentimos(pendienteBsCents); }
        public BigDecimal vueltoUsd() { return desdeCentimos(vueltoUsdCents); }
        public BigDecimal vueltoBs() { return desdeCentimos(vueltoBsCents); }
        public BigDecimal aplicadoUsd() { return desdeCentimos(aplicadoUsdCents); }
        public BigDecimal aplicadoBs() { return desdeCentimos(aplicadoBsCents); }
    }

    private final long totalUsdCents;
    private final long totalBsCents;
    private final long tasaDiezmilesimas;
    private final boolean tasaValida;

    private final Map<Metodo, Long> montosCents = new EnumMap<>(Metodo.class);
    private final Map<Metodo, String> referencias = new EnumMap<>(Metodo.class);
    private int cuotasCashea = 1;
    private String motivoCortesia;
    private boolean defaultPreload = false;
    private Metodo metodoActivo = Metodo.EFECTIVO_USD;

    public MotorCobroGrillaDirecta(BigDecimal totalUsd, BigDecimal totalBs, BigDecimal tasa, boolean tasaValida) {
        Objects.requireNonNull(totalUsd, "totalUsd");
        Objects.requireNonNull(totalBs, "totalBs");
        Objects.requireNonNull(tasa, "tasa");
        if (tasa.signum() <= 0) {
            throw new IllegalArgumentException("La tasa debe ser positiva");
        }
        this.totalUsdCents = aCentimos(totalUsd);
        this.totalBsCents = aCentimos(totalBs);
        this.tasaDiezmilesimas = aDiezmilesimas(tasa);
        this.tasaValida = tasaValida;
        for (Metodo m : METODOS_GRILLA) {
            montosCents.put(m, 0L);
        }
    }

    // ================================================================= conversión entera pura

    public static long aCentimos(BigDecimal valor) {
        if (valor == null) {
            return 0L;
        }
        return valor.setScale(2, RoundingMode.HALF_UP).movePointRight(2).longValueExact();
    }

    public static long aDiezmilesimas(BigDecimal tasa) {
        Objects.requireNonNull(tasa, "tasa");
        return tasa.setScale(4, RoundingMode.HALF_UP).movePointRight(4).longValueExact();
    }

    public static BigDecimal desdeCentimos(long centimos) {
        return BigDecimal.valueOf(centimos, 2);
    }

    /** Convierte céntimos de USD a céntimos de Bs usando aritmética entera HALF_UP. */
    public static long usdCentsToBsCents(long usdCents, long tasaDiezmilesimas) {
        if (usdCents == 0L) {
            return 0L;
        }
        BigInteger num = BigInteger.valueOf(Math.abs(usdCents))
                .multiply(BigInteger.valueOf(tasaDiezmilesimas))
                .add(CINCO_MIL);
        long res = num.divide(DIEZ_MIL).longValueExact();
        return usdCents < 0L ? -res : res;
    }

    /** Convierte céntimos de Bs a céntimos de USD usando aritmética entera HALF_UP. */
    public static long bsCentsToUsdCents(long bsCents, long tasaDiezmilesimas) {
        if (bsCents == 0L) {
            return 0L;
        }
        BigInteger tasaBi = BigInteger.valueOf(tasaDiezmilesimas);
        BigInteger num = BigInteger.valueOf(Math.abs(bsCents))
                .multiply(DIEZ_MIL)
                .add(tasaBi.divide(DOS));
        long res = num.divide(tasaBi).longValueExact();
        return bsCents < 0L ? -res : res;
    }

    /** Tolerancia oficial de ajuste cambiario: max(round2(0.005 * tasa), 0.05 Bs) en céntimos. */
    public static long toleranciaAjusteBsCents(long tasaDiezmilesimas) {
        BigInteger medioCentavo = BigInteger.valueOf(tasaDiezmilesimas)
                .multiply(CINCO)
                .add(CINCUENTA_MIL)
                .divide(CIEN_MIL);
        return Math.max(TOLERANCIA_MINIMA_BS_CENTS, medioCentavo.longValueExact());
    }

    /** Interpreta texto numérico a céntimos enteros; vacío devuelve 0. */
    public static long parsearACentimosPermitirCero(String texto) {
        if (texto == null) {
            return 0L;
        }
        String t = texto.trim().replace(" ", "");
        if (t.isEmpty()) {
            return 0L;
        }
        int coma = t.lastIndexOf(',');
        int punto = t.lastIndexOf('.');
        if (coma >= 0 && punto >= 0) {
            t = coma > punto ? t.replace(".", "").replace(',', '.') : t.replace(",", "");
        } else if (coma >= 0 || punto >= 0) {
            char sep = coma >= 0 ? ',' : '.';
            if (t.indexOf(sep) != t.lastIndexOf(sep)) {
                t = t.replace(String.valueOf(sep), "");
            } else {
                t = t.replace(sep, '.');
            }
        }
        BigDecimal v = new BigDecimal(t);
        if (v.signum() < 0) {
            throw new NumberFormatException("El monto no puede ser negativo.");
        }
        if (v.scale() > 2) {
            throw new NumberFormatException("Use como máximo dos decimales.");
        }
        return v.setScale(2, RoundingMode.UNNECESSARY).movePointRight(2).longValueExact();
    }

    public long usdCentsToBsCents(long usdCents) {
        return usdCentsToBsCents(usdCents, tasaDiezmilesimas);
    }

    public long bsCentsToUsdCents(long bsCents) {
        return bsCentsToUsdCents(bsCents, tasaDiezmilesimas);
    }

    // ================================================================= máquina de estados (Pantalla C)

    public boolean isTasaValida() { return tasaValida; }

    public boolean isDefaultPreload() { return defaultPreload; }

    public Metodo metodoActivo() { return metodoActivo; }

    public long montoCentsDe(Metodo m) { return montosCents.getOrDefault(m, 0L); }

    public String referenciaDe(Metodo m) { return referencias.getOrDefault(m, ""); }

    public int cuotasCashea() { return cuotasCashea; }

    public long totalUsdCents() { return totalUsdCents; }

    public long totalBsCents() { return totalBsCents; }

    public long tasaDiezmilesimas() { return tasaDiezmilesimas; }

    /**
     * Inicializa el estado de apertura: 100% del total prellenado en Efectivo $
     * con {@code isDefaultPreload = true} para cobro de 1 tecla.
     */
    public void inicializarPrecargaPorDefecto() {
        limpiarTodasLasFilasInterno();
        motivoCortesia = null;
        metodoActivo = Metodo.EFECTIVO_USD;
        if (totalUsdCents > 0L) {
            long inicialUsd = (tasaValida && totalBsCents > 0L)
                    ? bsCentsToUsdCents(totalBsCents)
                    : totalUsdCents;
            if (inicialUsd <= 0L) {
                inicialUsd = totalUsdCents;
            }
            montosCents.put(Metodo.EFECTIVO_USD, inicialUsd);
            defaultPreload = true;
        } else {
            defaultPreload = false;
        }
    }

    /**
     * Atajo de teclado {@code F2}–{@code F6}, {@code F9}:
     * <ul>
     *   <li>Si {@code isDefaultPreload == true}: mueve el 100% al método pulsado y mantiene {@code isDefaultPreload = true}.</li>
     *   <li>Si {@code isDefaultPreload == false}: enfoca el método sin borrar los anteriores; si estaba en 0 y hay saldo
     *       pendiente, prellena el saldo pendiente exacto en su moneda con texto listo para sobrescribir o confirmar.</li>
     * </ul>
     */
    public ResultadoAtajo seleccionarPorAtajo(Metodo m) {
        Objects.requireNonNull(m, "metodo");
        if (m == Metodo.CORTESIA) {
            return new ResultadoAtajo(false, m, false, false);
        }
        if (!tasaValida && !m.enUsd()) {
            return new ResultadoAtajo(false, m, false, false);
        }
        if (totalUsdCents <= 0L) {
            return new ResultadoAtajo(false, m, false, false);
        }
        if (defaultPreload) {
            limpiarTodasLasFilasInterno();
            motivoCortesia = null;
            long montoTotal = m.enUsd()
                    ? (tasaValida && totalBsCents > 0L ? bsCentsToUsdCents(totalBsCents) : totalUsdCents)
                    : totalBsCents;
            montosCents.put(m, montoTotal);
            metodoActivo = m;
            return new ResultadoAtajo(true, m, true, true);
        }

        metodoActivo = m;
        long actual = montosCents.getOrDefault(m, 0L);
        if (actual == 0L && motivoCortesia == null) {
            EstadoCobro estado = evaluar();
            long faltante = m.enUsd() ? estado.pendienteUsdCents() : estado.pendienteBsCents();
            if (faltante > 0L) {
                montosCents.put(m, faltante);
                return new ResultadoAtajo(true, m, true, true);
            }
        }
        return new ResultadoAtajo(true, m, false, true);
    }

    /** Edita manualmente una fila; desactiva {@code isDefaultPreload}. */
    public void establecerMontoManual(Metodo m, long centimos) {
        Objects.requireNonNull(m, "metodo");
        if (m == Metodo.CORTESIA) {
            throw new IllegalArgumentException("Use aplicarCortesia para cortesías.");
        }
        if (centimos < 0L) {
            throw new IllegalArgumentException("El monto no puede ser negativo.");
        }
        if (!tasaValida && !m.enUsd() && centimos > 0L) {
            return;
        }
        motivoCortesia = null;
        defaultPreload = false;
        metodoActivo = m;
        montosCents.put(m, centimos);
    }

    /** Suma un monto a una fila (por ejemplo, chips rápidos +$5, +$10, +$20). */
    public void sumarMontoManual(Metodo m, long incrementoCents) {
        Objects.requireNonNull(m, "metodo");
        if (incrementoCents <= 0L) {
            return;
        }
        long base = defaultPreload ? 0L : montosCents.getOrDefault(m, 0L);
        if (defaultPreload) {
            limpiarTodasLasFilasInterno();
        }
        establecerMontoManual(m, Math.addExact(base, incrementoCents));
    }

    /**
     * Acción {@code = Resto}: asigna el saldo pendiente exacto en la moneda de la fila;
     * si la fila ya tenía un monto, le suma el saldo faltante.
     */
    public boolean aplicarResto(Metodo m) {
        Objects.requireNonNull(m, "metodo");
        if (m == Metodo.CORTESIA || (!tasaValida && !m.enUsd()) || totalUsdCents <= 0L) {
            return false;
        }
        if (defaultPreload) {
            limpiarTodasLasFilasInterno();
            defaultPreload = false;
        }
        motivoCortesia = null;
        EstadoCobro estado = evaluar();
        long faltante = m.enUsd() ? estado.pendienteUsdCents() : estado.pendienteBsCents();
        metodoActivo = m;
        if (faltante <= 0L) {
            return false;
        }
        long actual = montosCents.getOrDefault(m, 0L);
        montosCents.put(m, Math.addExact(actual, faltante));
        return true;
    }

    /** Limpia una fila a 0 y borra sus metadatos contextuales. */
    public void limpiarFila(Metodo m) {
        Objects.requireNonNull(m, "metodo");
        defaultPreload = false;
        montosCents.put(m, 0L);
        referencias.remove(m);
        if (m == Metodo.CASHEA) {
            cuotasCashea = 1;
        }
    }

    public void establecerReferencia(Metodo m, String referencia) {
        Objects.requireNonNull(m, "metodo");
        if (referencia == null || referencia.isBlank()) {
            referencias.remove(m);
        } else {
            referencias.put(m, referencia.trim());
        }
    }

    public void establecerCuotasCashea(int cuotas) {
        if (cuotas < 1 || cuotas > 36) {
            throw new IllegalArgumentException("Las cuotas Cashea deben estar entre 1 y 36.");
        }
        this.cuotasCashea = cuotas;
    }

    public void aplicarCortesia(String motivo) {
        if (totalUsdCents <= 0L) {
            throw new IllegalStateException("No se puede cubrir una cuenta sin total positivo");
        }
        if (!tasaValida) {
            throw new IllegalStateException("No hay tasa de cambio válida: la cortesía se registra en Bs");
        }
        if (motivo == null || motivo.isBlank()) {
            throw new IllegalArgumentException("La cortesía requiere un motivo");
        }
        limpiarTodasLasFilasInterno();
        defaultPreload = false;
        metodoActivo = Metodo.CORTESIA;
        motivoCortesia = motivo.trim();
    }

    public void cancelarCortesia() {
        motivoCortesia = null;
    }

    public EstadoCobro evaluar() {
        List<EntradaFila> filas = new ArrayList<>();
        for (Metodo m : METODOS_GRILLA) {
            long monto = montosCents.getOrDefault(m, 0L);
            if (monto > 0L) {
                String ref = permiteReferencia(m) ? referencias.get(m) : null;
                int cuotas = m == Metodo.CASHEA ? cuotasCashea : 1;
                filas.add(new EntradaFila(m, monto, ref, cuotas));
            }
        }
        return reconciliarFilas(totalUsdCents, totalBsCents, tasaDiezmilesimas, tasaValida,
                filas, motivoCortesia, defaultPreload, metodoActivo);
    }

    // ================================================================= motor puro reusable (Pantallas B y C)

    public static boolean permiteReferencia(Metodo m) {
        return m == Metodo.TARJETA || m == Metodo.PAGO_MOVIL
                || m == Metodo.TRANSFERENCIA || m == Metodo.CASHEA;
    }

    /**
     * Reconcilia una lista arbitraria de filas de pago (permite métodos repetidos en Pantalla B
     * y filas únicas en Pantalla C) usando aritmética entera en céntimos.
     */
    public static EstadoCobro reconciliarFilas(
            long totalUsdCents,
            long totalBsCents,
            long tasaDiezmilesimas,
            boolean tasaValida,
            List<EntradaFila> filas,
            String motivoCortesia,
            boolean defaultPreload,
            Metodo metodoActivo) {

        if (totalUsdCents <= 0L) {
            return new EstadoCobro(List.of(), totalUsdCents, totalBsCents, 0L, 0L,
                    0L, 0L, 0L, 0L, false, false, false,
                    "No se puede cobrar un pedido sin total positivo.", null, defaultPreload, metodoActivo);
        }

        if (motivoCortesia != null && !motivoCortesia.isBlank()) {
            if (!tasaValida) {
                return new EstadoCobro(List.of(), totalUsdCents, totalBsCents, 0L, 0L,
                        totalUsdCents, 0L, 0L, 0L, false, false, false,
                        "No hay tasa de cambio válida: la cortesía se registra en Bs.",
                        null, defaultPreload, metodoActivo);
            }
            Linea cortesia = new Linea(Metodo.CORTESIA, desdeCentimos(totalBsCents),
                    desdeCentimos(totalBsCents), BigDecimal.ZERO.setScale(2), false, null, 1);
            return new EstadoCobro(List.of(cortesia), totalUsdCents, totalBsCents,
                    totalUsdCents, totalBsCents, 0L, 0L, 0L, 0L,
                    true, true, true, null, motivoCortesia.trim(), defaultPreload, Metodo.CORTESIA);
        }

        List<EntradaFila> activas = new ArrayList<>();
        if (filas != null) {
            for (EntradaFila f : filas) {
                if (f != null && f.montoCents() > 0L) {
                    activas.add(f);
                }
            }
        }

        for (EntradaFila f : activas) {
            if (!tasaValida && !f.metodo().enUsd()) {
                return new EstadoCobro(List.of(), totalUsdCents, totalBsCents, 0L, 0L,
                        totalUsdCents, 0L, 0L, 0L, false, false, false,
                        "No hay tasa de cambio válida. Solo se permite Efectivo $.", null, defaultPreload, metodoActivo);
            }
            if (f.referencia() != null && f.referencia().length() > 100) {
                return new EstadoCobro(List.of(), totalUsdCents, totalBsCents, 0L, 0L,
                        totalUsdCents, totalBsCents, 0L, 0L, false, false, false,
                        "La referencia no puede superar 100 caracteres.", null, defaultPreload, metodoActivo);
            }
            if (f.referencia() != null && !permiteReferencia(f.metodo())) {
                return new EstadoCobro(List.of(), totalUsdCents, totalBsCents, 0L, 0L,
                        totalUsdCents, totalBsCents, 0L, 0L, false, false, false,
                        "La referencia solo aplica a medios electrónicos.", null, defaultPreload, metodoActivo);
            }
            if (f.cuotas() < 1 || f.cuotas() > 36 || (f.metodo() != Metodo.CASHEA && f.cuotas() != 1)) {
                return new EstadoCobro(List.of(), totalUsdCents, totalBsCents, 0L, 0L,
                        totalUsdCents, totalBsCents, 0L, 0L, false, false, false,
                        "Las cuotas deben estar entre 1 y 36 y solo aplican a Cashea.", null, defaultPreload, metodoActivo);
            }
        }

        if (activas.isEmpty()) {
            long pendUsd = (tasaValida && totalBsCents > 0L)
                    ? bsCentsToUsdCents(totalBsCents, tasaDiezmilesimas) : totalUsdCents;
            return new EstadoCobro(List.of(), totalUsdCents, totalBsCents, 0L, 0L,
                    pendUsd, tasaValida ? totalBsCents : 0L, 0L, 0L,
                    false, true, false, null, null, defaultPreload, metodoActivo);
        }

        if (!tasaValida || totalBsCents <= 0L) {
            return reconciliarSoloUsd(totalUsdCents, activas, defaultPreload, metodoActivo);
        }

        // Separar no-efectivo y efectivo preservando la invariante de sobrepago
        List<EntradaFila> noEfectivo = new ArrayList<>();
        List<EntradaFila> efectivoBs = new ArrayList<>();
        List<EntradaFila> efectivoUsd = new ArrayList<>();
        long sumNoEfectivoBs = 0L;
        long sumEfectivoBs = 0L;
        long sumEfectivoUsd = 0L;

        for (EntradaFila f : activas) {
            if (!f.metodo().esEfectivo()) {
                noEfectivo.add(f);
                sumNoEfectivoBs = Math.addExact(sumNoEfectivoBs, f.montoCents());
            } else if (f.metodo().enUsd()) {
                efectivoUsd.add(f);
                sumEfectivoUsd = Math.addExact(sumEfectivoUsd, f.montoCents());
            } else {
                efectivoBs.add(f);
                sumEfectivoBs = Math.addExact(sumEfectivoBs, f.montoCents());
            }
        }

        if (sumNoEfectivoBs > totalBsCents) {
            String err = "El total en medios no-efectivo (Bs " + desdeCentimos(sumNoEfectivoBs).toPlainString()
                    + ") excede el total de la cuenta (Bs " + desdeCentimos(totalBsCents).toPlainString() + ").";
            return new EstadoCobro(List.of(), totalUsdCents, totalBsCents,
                    bsCentsToUsdCents(sumNoEfectivoBs, tasaDiezmilesimas), sumNoEfectivoBs,
                    0L, 0L, 0L, 0L, false, false, false, err, null, defaultPreload, metodoActivo);
        }

        List<Linea> lineas = new ArrayList<>(activas.size());
        long aplicadoBsTotal = 0L;
        long vueltoUsdCents = 0L;
        long vueltoBsCents = 0L;

        for (EntradaFila f : noEfectivo) {
            BigDecimal monto = desdeCentimos(f.montoCents());
            lineas.add(new Linea(f.metodo(), monto, monto, BigDecimal.ZERO.setScale(2),
                    false, f.referencia(), f.cuotas()));
            aplicadoBsTotal = Math.addExact(aplicadoBsTotal, f.montoCents());
        }

        long restanteBs = Math.max(0L, totalBsCents - aplicadoBsTotal);
        boolean tieneEfectivo = !efectivoBs.isEmpty() || !efectivoUsd.isEmpty();

        if (restanteBs == 0L && tieneEfectivo) {
            return new EstadoCobro(lineas, totalUsdCents, totalBsCents,
                    bsCentsToUsdCents(aplicadoBsTotal, tasaDiezmilesimas), aplicadoBsTotal,
                    0L, 0L, 0L, 0L, false, false, false,
                    "Los medios no-efectivo ya cubren el 100% de la cuenta; limpie el efectivo adicional.",
                    null, defaultPreload, metodoActivo);
        }

        // Si hay efectivo en ambas monedas, priorizar la moneda que no excede el restante para dar vuelto en la otra.
        boolean bsPrimero = sumEfectivoBs <= restanteBs
                || usdCentsToBsCents(sumEfectivoUsd, tasaDiezmilesimas) > restanteBs;

        if (bsPrimero) {
            long[] resBs = asignarEfectivoBs(efectivoBs, restanteBs, lineas);
            if (resBs == null) {
                return errorEfectivoRedundante(lineas, totalUsdCents, totalBsCents, aplicadoBsTotal,
                        tasaDiezmilesimas, defaultPreload, metodoActivo);
            }
            aplicadoBsTotal = Math.addExact(aplicadoBsTotal, resBs[0]);
            vueltoBsCents = Math.addExact(vueltoBsCents, resBs[1]);
            restanteBs = Math.max(0L, totalBsCents - aplicadoBsTotal);

            long[] resUsd = asignarEfectivoUsd(efectivoUsd, restanteBs, tasaDiezmilesimas, lineas, defaultPreload);
            if (resUsd == null) {
                return errorEfectivoRedundante(lineas, totalUsdCents, totalBsCents, aplicadoBsTotal,
                        tasaDiezmilesimas, defaultPreload, metodoActivo);
            }
            aplicadoBsTotal = Math.addExact(aplicadoBsTotal, resUsd[0]);
            vueltoUsdCents = Math.addExact(vueltoUsdCents, resUsd[1]);
        } else {
            long[] resUsd = asignarEfectivoUsd(efectivoUsd, restanteBs, tasaDiezmilesimas, lineas, defaultPreload);
            if (resUsd == null) {
                return errorEfectivoRedundante(lineas, totalUsdCents, totalBsCents, aplicadoBsTotal,
                        tasaDiezmilesimas, defaultPreload, metodoActivo);
            }
            aplicadoBsTotal = Math.addExact(aplicadoBsTotal, resUsd[0]);
            vueltoUsdCents = Math.addExact(vueltoUsdCents, resUsd[1]);
            restanteBs = Math.max(0L, totalBsCents - aplicadoBsTotal);

            long[] resBs = asignarEfectivoBs(efectivoBs, restanteBs, lineas);
            if (resBs == null) {
                return errorEfectivoRedundante(lineas, totalUsdCents, totalBsCents, aplicadoBsTotal,
                        tasaDiezmilesimas, defaultPreload, metodoActivo);
            }
            aplicadoBsTotal = Math.addExact(aplicadoBsTotal, resBs[0]);
            vueltoBsCents = Math.addExact(vueltoBsCents, resBs[1]);
        }

        long pendienteBs = Math.max(0L, totalBsCents - aplicadoBsTotal);
        long pendienteUsd = bsCentsToUsdCents(pendienteBs, tasaDiezmilesimas);
        boolean tieneUsd = !efectivoUsd.isEmpty();
        long toleranciaBs = toleranciaAjusteBsCents(tasaDiezmilesimas);

        boolean cubierto;
        if (!tieneUsd) {
            cubierto = !lineas.isEmpty() && pendienteBs == 0L;
        } else {
            cubierto = !lineas.isEmpty()
                    && (pendienteBs == 0L || (pendienteUsd == 0L && pendienteBs <= toleranciaBs));
        }

        if (cubierto) {
            pendienteBs = 0L;
            pendienteUsd = 0L;
        }

        long aplicadoUsdTotal = bsCentsToUsdCents(aplicadoBsTotal, tasaDiezmilesimas);
        return new EstadoCobro(
                List.copyOf(lineas),
                totalUsdCents,
                totalBsCents,
                aplicadoUsdTotal,
                aplicadoBsTotal,
                pendienteUsd,
                pendienteBs,
                vueltoUsdCents,
                vueltoBsCents,
                cubierto,
                true,
                cubierto,
                null,
                null,
                defaultPreload,
                metodoActivo
        );
    }

    private static EstadoCobro reconciliarSoloUsd(long totalUsdCents, List<EntradaFila> activas,
            boolean defaultPreload, Metodo metodoActivo) {
        List<Linea> lineas = new ArrayList<>(activas.size());
        long restanteUsd = totalUsdCents;
        long aplicadoUsdTotal = 0L;
        long vueltoUsdTotal = 0L;
        for (EntradaFila f : activas) {
            if (restanteUsd <= 0L) {
                return new EstadoCobro(List.copyOf(lineas), totalUsdCents, 0L, aplicadoUsdTotal, 0L,
                        0L, 0L, vueltoUsdTotal, 0L, false, false, false,
                        "El saldo en USD ya está cubierto; elimine la fila excedente.",
                        null, defaultPreload, metodoActivo);
            }
            long aplicado = Math.min(f.montoCents(), restanteUsd);
            long vuelto = f.montoCents() - aplicado;
            lineas.add(new Linea(Metodo.EFECTIVO_USD, desdeCentimos(aplicado), desdeCentimos(f.montoCents()),
                    desdeCentimos(vuelto), defaultPreload && activas.size() == 1, null, 1));
            aplicadoUsdTotal = Math.addExact(aplicadoUsdTotal, aplicado);
            vueltoUsdTotal = Math.addExact(vueltoUsdTotal, vuelto);
            restanteUsd = Math.max(0L, totalUsdCents - aplicadoUsdTotal);
        }
        boolean cubierto = restanteUsd == 0L && !lineas.isEmpty();
        return new EstadoCobro(List.copyOf(lineas), totalUsdCents, 0L, aplicadoUsdTotal, 0L,
                restanteUsd, 0L, vueltoUsdTotal, 0L, cubierto, true, cubierto,
                null, null, defaultPreload, metodoActivo);
    }

    /** Devuelve {aplicadoBsCents, vueltoBsCents} o null si alguna fila queda en 0 aplicado. */
    private static long[] asignarEfectivoBs(List<EntradaFila> filas, long restanteBs, List<Linea> salida) {
        long aplicadoTotal = 0L;
        long vueltoTotal = 0L;
        long rem = restanteBs;
        for (EntradaFila f : filas) {
            if (rem <= 0L) {
                return null;
            }
            long aplicado = Math.min(f.montoCents(), rem);
            long vuelto = f.montoCents() - aplicado;
            salida.add(new Linea(Metodo.EFECTIVO_BS, desdeCentimos(aplicado), desdeCentimos(f.montoCents()),
                    desdeCentimos(vuelto), false, null, 1));
            aplicadoTotal = Math.addExact(aplicadoTotal, aplicado);
            vueltoTotal = Math.addExact(vueltoTotal, vuelto);
            rem = Math.max(0L, rem - aplicado);
        }
        return new long[]{aplicadoTotal, vueltoTotal};
    }

    /** Devuelve {aplicadoBsEquivalenteCents, vueltoUsdCents} o null si alguna fila queda en 0 aplicado. */
    private static long[] asignarEfectivoUsd(List<EntradaFila> filas, long restanteBs, long tasaDiezmilesimas,
            List<Linea> salida, boolean esPrecarga) {
        long aplicadoBsTotal = 0L;
        long vueltoUsdTotal = 0L;
        long remBs = restanteBs;
        for (EntradaFila f : filas) {
            long remUsd = bsCentsToUsdCents(remBs, tasaDiezmilesimas);
            if (remUsd <= 0L) {
                return null;
            }
            long aplicadoUsd = Math.min(f.montoCents(), remUsd);
            long vueltoUsd = f.montoCents() - aplicadoUsd;
            long eqBs = usdCentsToBsCents(aplicadoUsd, tasaDiezmilesimas);
            salida.add(new Linea(Metodo.EFECTIVO_USD, desdeCentimos(aplicadoUsd), desdeCentimos(f.montoCents()),
                    desdeCentimos(vueltoUsd), esPrecarga && salida.isEmpty() && filas.size() == 1, null, 1));
            aplicadoBsTotal = Math.addExact(aplicadoBsTotal, eqBs);
            vueltoUsdTotal = Math.addExact(vueltoUsdTotal, vueltoUsd);
            remBs = Math.max(0L, remBs - eqBs);
        }
        return new long[]{aplicadoBsTotal, vueltoUsdTotal};
    }

    private static EstadoCobro errorEfectivoRedundante(List<Linea> lineas, long totalUsdCents, long totalBsCents,
            long aplicadoBsTotal, long tasaDiezmilesimas, boolean defaultPreload, Metodo metodoActivo) {
        return new EstadoCobro(List.copyOf(lineas), totalUsdCents, totalBsCents,
                bsCentsToUsdCents(aplicadoBsTotal, tasaDiezmilesimas), aplicadoBsTotal,
                0L, 0L, 0L, 0L, false, false, false,
                "El saldo ya está cubierto por otro pago; limpie o ajuste el efectivo excedente.",
                null, defaultPreload, metodoActivo);
    }

    private void limpiarTodasLasFilasInterno() {
        for (Metodo m : METODOS_GRILLA) {
            montosCents.put(m, 0L);
        }
        referencias.clear();
        cuotasCashea = 1;
    }
}
