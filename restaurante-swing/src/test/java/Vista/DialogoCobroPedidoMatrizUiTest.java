package Vista;

import Controlador.PedidosControlador;
import Modelo.Cliente;
import Modelo.ClienteRepositorioMemoria;
import Modelo.ConfiguracionRepositorioMemoria;
import Modelo.Config;
import Modelo.PagoPedido;
import Modelo.Pedidos;
import Servicio.GestorBloqueoCobro;
import Servicio.PlanPagosCobro;
import Servicio.PoliticaAcceso;
import Servicio.ResultadoSalidaTicket;
import com.restaurante.shared.dto.ConfiguracionOperativaDto;
import com.restaurante.shared.dto.DetalleFacturaFiscalDto;
import com.restaurante.shared.dto.FacturaFiscalDto;
import com.restaurante.shared.dto.PagoCobroDto;
import com.restaurante.shared.dto.ResultadoCobroDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import com.restaurante.shared.finanzas.CalculadoraMonetariaPedido;
import java.awt.Frame;
import java.awt.Window;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.swing.AbstractButton;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Paso 2.2 (RT-03): matriz conductual del diálogo de cobro contra el código real.
 * Los 7 métodos son los de <code>PlanPagosCobro.Metodo</code> (no existe Zelle ni crédito).
 * La composición monetaria fina se prueba en <code>PlanPagosCobro</code>; aquí se prueba el
 * estado del diálogo: precarga, selección con monto, tasa inválida, F10/billetes, mixto,
 * vuelto, cortesía, búsqueda de cliente, confirmación monolito/remota y centinela de bloqueo.
 */
class DialogoCobroPedidoMatrizUiTest extends UiTestBase {

    private PedidosControlador controlador;
    private PoliticaAcceso politica;
    private GestorBloqueoCobro gestor;
    private final List<Boolean> callbacks = Collections.synchronizedList(new ArrayList<>());

    @Test
    void precargaEfectivoUsdCubreElTotalYHabilitaConfirmar() throws Exception {
        DialogoCobroPedido dialogo = crearCobro(true, true);

        assertThat(ejecutarEnEdt(() -> campo(dialogo, "lblSaldo", JLabel.class).getText()))
                .contains("SALDO CUBIERTO");
        assertThat(ejecutarEnEdt(() -> campo(dialogo, "btnConfirmarCobro", JButton.class).isEnabled())).isTrue();
        PlanPagosCobro plan = plan(dialogo);
        assertThat(plan.cubierto()).isTrue();
        assertThat(plan.lineas()).hasSize(1);
        assertThat(plan.lineas().get(0).metodo().name()).isEqualTo("EFECTIVO_USD");
        assertThat(plan.lineas().get(0).aplicado().compareTo(bd("100.00"))).isZero();
    }

    @Test
    void tasaInvalidaSoloDejaEfectivoUsdDisponible() throws Exception {
        DialogoCobroPedido dialogo = crearCobro(true, false);

        assertThat(habilitado(dialogo, "btnCobroEfectivoUsd")).isTrue();
        assertThat(habilitado(dialogo, "btnCobroEfectivoBs")).isFalse();
        assertThat(habilitado(dialogo, "btnCobroTarjeta")).isFalse();
        assertThat(ejecutarEnEdt(() -> campo(dialogo, "lblTotalBs", JLabel.class).getText()))
                .isEqualTo("Sin equivalente en Bs");
    }

    @Test
    void totalUsdYEquivalenteBsSeMuestranConTamanoLegible() throws Exception {
        DialogoCobroPedido dialogo = crearCobro(true, true,
                "Consumidor Final", "V-00000000", "63.80");

        JLabel totalUsd = campo(dialogo, "lblTotalUsd", JLabel.class);
        JLabel totalBs = campo(dialogo, "lblTotalBs", JLabel.class);

        assertThat(ejecutarEnEdt(totalUsd::getFont).getSize()).isGreaterThanOrEqualTo(24);
        assertThat(ejecutarEnEdt(totalBs::getFont).getSize()).isGreaterThanOrEqualTo(16);
        assertThat(ejecutarEnEdt(totalUsd::getText)).contains("63.80");
        assertThat(ejecutarEnEdt(totalBs::getText)).contains("2328.70");
    }

    @Test
    void filaDePagoAplicadoTieneAlturaParaMostrarSuControlDeQuitar() throws Exception {
        DialogoCobroPedido dialogo = crearCobro(true, true);
        quitarPrecarga(dialogo);
        enEdt(() -> {
            campo(dialogo, "txtMonto", JTextField.class).setText("20.00");
            exigirPorNombre(dialogo, JButton.class, "btnCobroEfectivoUsd").doClick();
        });

        javax.swing.JScrollPane scroll = exigirPorNombre(dialogo, javax.swing.JScrollPane.class, "scrollCobroLineas");
        javax.swing.JPanel lista = (javax.swing.JPanel) scroll.getViewport().getView();
        javax.swing.JPanel fila = (javax.swing.JPanel) lista.getComponent(0);
        JButton quitar = exigirPorNombre(fila, JButton.class, "btnCobroQuitarPago0");

        assertThat(plan(dialogo).lineas()).hasSize(1);
        assertThat(fila.getMaximumSize().height).isGreaterThanOrEqualTo(quitar.getMinimumSize().height);
    }

    @Test
    void seleccionarCasheaAntesDelMontoNoAplicaTodoElSaldo() throws Exception {
        DialogoCobroPedido dialogo = crearCobro(true, true);
        quitarPrecarga(dialogo);
        JTextField monto = campo(dialogo, "txtMonto", JTextField.class);

        enEdt(() -> exigirPorNombre(dialogo, JButton.class, "btnCobroCashea").doClick());
        assertThat(plan(dialogo).lineas()).isEmpty();
        assertThat(campo(dialogo, "metodoActivo", PlanPagosCobro.Metodo.class))
                .isEqualTo(PlanPagosCobro.Metodo.CASHEA);

        enEdt(() -> {
            monto.setText("1460.00");
            monto.postActionEvent();
        });

        assertThat(plan(dialogo).lineas()).singleElement().satisfies(linea -> {
            assertThat(linea.metodo()).isEqualTo(PlanPagosCobro.Metodo.CASHEA);
            assertThat(linea.aplicado()).isEqualByComparingTo("1460.00");
        });
        assertThat(plan(dialogo).saldo().usd()).isEqualByComparingTo("60.00");
    }

    @Test
    void tarjetaConMontoAplicaLineaYMontoInvalidoSeRechaza() throws Exception {
        DialogoCobroPedido dialogo = crearCobro(true, true);
        quitarPrecarga(dialogo);
        JTextField txtMonto = campo(dialogo, "txtMonto", JTextField.class);

        // TARJETA es método en Bs: 1460 Bs equivalen a $40 a la tasa 36,50 del fixture.
        enEdt(() -> txtMonto.setText("1460.00"));
        enEdt(() -> exigirPorNombre(dialogo, JButton.class, "btnCobroTarjeta").doClick());
        PlanPagosCobro plan = plan(dialogo);
        assertThat(plan.lineas()).hasSize(1);
        assertThat(plan.lineas().get(0).metodo().name()).isEqualTo("TARJETA");
        assertThat(plan.saldo().usd().compareTo(bd("60.00"))).isZero();

        enEdt(() -> txtMonto.setText("abc"));
        enEdt(() -> exigirPorNombre(dialogo, JButton.class, "btnCobroPagoMovil").doClick());
        assertThat(ejecutarEnEdt(() -> campo(dialogo, "lblEstado", JLabel.class).getText()))
                .contains("Monto inválido");
        assertThat(plan.lineas()).hasSize(1);
        assertThat(plan.saldo().usd().compareTo(bd("60.00"))).isZero();
    }

    @Test
    void montoConEscalaMayorA2SeRechazaSinRedondearEnInput() throws Exception {
        DialogoCobroPedido dialogo = crearCobro(true, true);
        quitarPrecarga(dialogo);
        JTextField txtMonto = campo(dialogo, "txtMonto", JTextField.class);

        enEdt(() -> txtMonto.setText("10.999"));
        enEdt(() -> exigirPorNombre(dialogo, JButton.class, "btnCobroPagoMovil").doClick());

        PlanPagosCobro plan = plan(dialogo);
        assertThat(plan.lineas()).isEmpty();
        assertThat(ejecutarEnEdt(() -> campo(dialogo, "lblEstado", JLabel.class).getText()))
                .contains("Monto inválido");

        // En el límite monetario de dominio/persistencia, scale > 2 debe rechazarse explícitamente.
        assertThatThrownBy(() -> new PagoPedido("PAGO_MOVIL", "VES", bd("10.999")))
                .isInstanceOf(Modelo.ErrorAplicacionException.class);
        assertThatThrownBy(() -> CalculadoraMonetariaPedido.validarMontoCalculado(bd("10.999")))
                .isInstanceOf(RuntimeException.class);
    }

    @Test
    void metodosEfectivoBsTransferenciaYCasheaAplicanEnBolivares() throws Exception {
        DialogoCobroPedido dialogo = crearCobro(true, true);
        quitarPrecarga(dialogo);
        JTextField txtMonto = campo(dialogo, "txtMonto", JTextField.class);

        // Total Bs = 3650.00 ($100 * 36.50): 1000 EFECTIVO_BS + 1000 TRANSFERENCIA + 1650 CASHEA = 3650.00
        enEdt(() -> txtMonto.setText("1000.00"));
        enEdt(() -> exigirPorNombre(dialogo, JButton.class, "btnCobroEfectivoBs").doClick());
        enEdt(() -> txtMonto.setText("1000.00"));
        enEdt(() -> exigirPorNombre(dialogo, JButton.class, "btnCobroTransferencia").doClick());
        enEdt(() -> txtMonto.setText("1650.00"));
        enEdt(() -> exigirPorNombre(dialogo, JButton.class, "btnCobroCashea").doClick());

        PlanPagosCobro plan = plan(dialogo);
        assertThat(plan.cubierto()).isTrue();
        assertThat(plan.lineas()).extracting(l -> l.metodo().name())
                .containsExactly("EFECTIVO_BS", "TRANSFERENCIA", "CASHEA");
        assertThat(plan.saldo().usd().compareTo(BigDecimal.ZERO.setScale(2))).isZero();
    }

    @Test
    void billetesFijosYChipExactoAbonanUsdHastaCubrir() throws Exception {
        DialogoCobroPedido dialogo = crearCobro(true, true);
        quitarPrecarga(dialogo);

        enEdt(() -> exigirPorNombre(dialogo, JButton.class, "btnBilleteFijo50").doClick());
        PlanPagosCobro plan = plan(dialogo);
        assertThat(plan.saldo().usd().compareTo(bd("50.00"))).isZero();

        enEdt(() -> exigirPorNombre(dialogo, JButton.class, "btnChipExactoUsd").doClick());
        assertThat(plan.cubierto()).isTrue();
        assertThat(plan.lineas().stream().map(PlanPagosCobro.Linea::aplicado)
                .reduce(BigDecimal.ZERO, BigDecimal::add).compareTo(bd("100.00"))).isZero();
    }

    @Test
    void chipEfectivoUsdActualizaMetodoActivoAntesDelF10() throws Exception {
        DialogoCobroPedido dialogo = crearCobro(true, true);
        quitarPrecarga(dialogo);
        enEdt(() -> campo(dialogo, "txtMonto", JTextField.class).setText("10.00"));
        enEdt(() -> exigirPorNombre(dialogo, JButton.class, "btnCobroTarjeta").doClick());
        enEdt(() -> exigirPorNombre(dialogo, JButton.class, "btnChipExactoUsd").doClick());

        assertThat(campo(dialogo, "metodoActivo", PlanPagosCobro.Metodo.class))
                .isEqualTo(PlanPagosCobro.Metodo.EFECTIVO_USD);
        assertThat(ejecutarEnEdt(() -> exigirPorNombre(dialogo, JButton.class, "btnCobroEfectivoUsd")
                .getBorder().toString())).isNotBlank();
    }

    @Test
    void controlesDePagoTienenNombreAccesibleYBotonQuitarUsable() throws Exception {
        DialogoCobroPedido dialogo = crearCobro(true, true);
        Object[] datos = ejecutarEnEdt(() -> {
            JButton tile = exigirPorNombre(dialogo, JButton.class, "btnCobroTarjeta");
            PlanPagosCobro planLocal = plan(dialogo);
            planLocal.quitar(0);
            planLocal.aplicar(PlanPagosCobro.Metodo.TARJETA, bd("3650.00"));
            refrescar(dialogo);
            JButton quitar = exigirPorNombre(dialogo, JButton.class, "btnCobroQuitarPago0");
            return new Object[]{tile.getAccessibleContext().getAccessibleName(),
                    quitar.getAccessibleContext().getAccessibleName(), quitar.getMinimumSize()};
        });

        assertThat((String) datos[0]).contains("Tarjeta");
        assertThat((String) datos[1]).contains("Quitar").contains("Tarjeta");
        assertThat((java.awt.Dimension) datos[2]).satisfies(d -> {
            assertThat(d.width).isGreaterThanOrEqualTo(32);
            assertThat(d.height).isGreaterThanOrEqualTo(32);
        });
    }

    @Test
    void quitarPagoDesdeElBotonVisibleActualizaElPlanYElSaldo() throws Exception {
        DialogoCobroPedido dialogo = crearCobro(true, true);
        quitarPrecarga(dialogo);
        JTextField monto = campo(dialogo, "txtMonto", JTextField.class);
        enEdt(() -> monto.setText("20.00"));
        enEdt(() -> exigirPorNombre(dialogo, JButton.class, "btnCobroEfectivoUsd").doClick());

        assertThat(plan(dialogo).lineas()).hasSize(1);
        enEdt(() -> exigirPorNombre(dialogo, JButton.class, "btnCobroQuitarPago0").doClick());

        assertThat(plan(dialogo).lineas()).isEmpty();
        assertThat(ejecutarEnEdt(() -> campo(dialogo, "lblSaldo", JLabel.class).getText()))
                .contains("$ 100.00", "Bs 3650.00");
    }

    @Test
    void dialogoCapturaReferenciaYCuotasCasheaEnLinea() throws Exception {
        DialogoCobroPedido dialogo = crearCobro(true, true);
        quitarPrecarga(dialogo);
        enEdt(() -> {
            campo(dialogo, "txtMonto", JTextField.class).setText("3650.00");
            campo(dialogo, "txtReferenciaPago", JTextField.class).setText("CH-0098");
            campo(dialogo, "spnCuotasCashea", javax.swing.JSpinner.class).setValue(6);
            exigirPorNombre(dialogo, JButton.class, "btnCobroCashea").doClick();
        });

        assertThat(plan(dialogo).lineas()).singleElement().satisfies(linea -> {
            assertThat(linea.metodo()).isEqualTo(PlanPagosCobro.Metodo.CASHEA);
            assertThat(linea.referencia()).isEqualTo("CH-0098");
            assertThat(linea.cuotas()).isEqualTo(6);
        });
    }

    @Test
    void vistaPreviaIgtfMuestraEstimadoDuranteElDialogoAntesDeCobrar() throws Exception {
        DialogoCobroPedido dialogo = crearCobro(true, true,
                "Consumidor Final", "V-00000000", "100.00", "3.00");

        JLabel previa = exigirPorNombre(dialogo, JLabel.class, "lblCobroIgtfEstimado");
        esperarCondicionOfallar(() -> {
            try {
                return ejecutarEnEdt(() -> previa.getText().contains("Bs 109.50"));
            } catch (Exception ex) {
                throw new AssertionError("No se pudo leer la previa IGTF en el EDT", ex);
            }
        },
                Duration.ofSeconds(5), "estimado IGTF visible antes de cobrar");

        assertThat(ejecutarEnEdt(previa::getText))
                .contains("IGTF estimado", "3.00%", "USD 3.00", "Bs 109.50");

        enEdt(() -> {
            plan(dialogo).quitar(0);
            plan(dialogo).aplicar(PlanPagosCobro.Metodo.CASHEA, bd("3650.00"));
            refrescar(dialogo);
        });
        assertThat(ejecutarEnEdt(previa::getText)).contains("USD 0.00", "Bs 0.00");
    }

    @Test
    void vistaPreviaIgtfMonoliticaCargaConfiguracionFueraDelEdt() throws Exception {
        AtomicBoolean proveedorFueraDelEdt = new AtomicBoolean();
        DialogoCobroPedido dialogo = crearCobro(true, true,
                "Consumidor Final", "V-00000000", "100.00", null, () -> {
                    proveedorFueraDelEdt.set(!SwingUtilities.isEventDispatchThread());
                    return bd("3.00");
                });

        esperarCondicionOfallar(() -> ejecutarEnEdtSinExcepcion(() ->
                        campo(dialogo, "lblIgtfEstimado", JLabel.class).getText().contains("Bs 109.50")),
                Duration.ofSeconds(5), "estimado IGTF monolítico cargado fuera del EDT");
        assertThat(proveedorFueraDelEdt).isTrue();
    }

    @Test
    void monolitoRecibeReferenciaYCuotasCasheaEnPagoPersistible() throws Exception {
        DialogoCobroPedido dialogo = crearCobro(true, true);
        enEdt(() -> {
            plan(dialogo).quitar(0);
            campo(dialogo, "txtMonto", JTextField.class).setText("3650.00");
            campo(dialogo, "txtReferenciaPago", JTextField.class).setText("CH-0098");
            campo(dialogo, "spnCuotasCashea", javax.swing.JSpinner.class).setValue(6);
            exigirPorNombre(dialogo, JButton.class, "btnCobroCashea").doClick();
        });
        ArgumentCaptor<List<PagoPedido>> captor = ArgumentCaptor.forClass(List.class);
        when(controlador.finalizarPedidoConCliente(eq(7), anyString(), anyString(), eq("CASHEA"), captor.capture()))
                .thenReturn(true);
        when(controlador.generarPdfPedidoConResultado(7)).thenReturn(ResultadoSalidaTicket.spooler("TEST"));
        enEdt(() -> SwingUtilities.invokeLater(() -> campo(dialogo, "btnConfirmarCobro", JButton.class).doClick()));
        esperarCondicionOfallar(() -> callbacks.contains(Boolean.TRUE), Duration.ofSeconds(5), "cobro monolítico confirmado");

        assertThat(captor.getValue()).singleElement().satisfies(pago -> {
            assertThat(pago.referencia()).isEqualTo("CH-0098");
            assertThat(pago.cuotas()).isEqualTo(6);
        });
    }

    @Test
    void remotoRecibeReferenciaYCuotasCasheaEnDtoFiscal() throws Exception {
        DialogoCobroPedido dialogo = crearCobro(true, true,
                "Consumidor Final", "V-00000000", "100.00", "0");
        when(controlador.cobrarFiscalRemoto(eq(7), anyString(), any()))
                .thenThrow(new ExcepcionApi(CodigoErrorApi.ERROR_INTERNO, "respuesta controlada"));
        enEdt(() -> {
            plan(dialogo).quitar(0);
            campo(dialogo, "txtMonto", JTextField.class).setText("3650.00");
            campo(dialogo, "txtReferenciaPago", JTextField.class).setText("CH-0098");
            campo(dialogo, "spnCuotasCashea", javax.swing.JSpinner.class).setValue(6);
            exigirPorNombre(dialogo, JButton.class, "btnCobroCashea").doClick();
        });
        enEdt(() -> SwingUtilities.invokeLater(() -> campo(dialogo, "btnConfirmarCobro", JButton.class).doClick()));
        String fallo = responderEmergenteYLeyenda("Fallo de Cobro", false, "Aceptar", "OK");
        assertThat(fallo).contains("respuesta controlada");
        ArgumentCaptor<com.restaurante.shared.dto.SolicitudCobroDto> captor =
                ArgumentCaptor.forClass(com.restaurante.shared.dto.SolicitudCobroDto.class);
        verify(controlador).cobrarFiscalRemoto(eq(7), anyString(), captor.capture());

        assertThat(captor.getValue().pagos()).singleElement().satisfies(pago -> {
            assertThat(pago.referencia()).isEqualTo("CH-0098");
            assertThat(pago.cuotas()).isEqualTo(6);
        });
    }

    @Test
    void pagoMixtoDesdeUiPersisteAmbasLineasEnSolicitudRemota() throws Exception {
        DialogoCobroPedido dialogo = crearCobro(true, true,
                "Consumidor Final", "V-00000000", "100.00", "0");
        when(controlador.cobrarFiscalRemoto(eq(7), anyString(), any()))
                .thenThrow(new ExcepcionApi(CodigoErrorApi.ERROR_INTERNO, "fallo remoto de prueba"));
        quitarPrecarga(dialogo);

        enEdt(() -> exigirPorNombre(dialogo, JButton.class, "btnCobroCashea").doClick());
        enEdt(() -> {
            campo(dialogo, "txtMonto", JTextField.class).setText("1460.00");
            campo(dialogo, "txtMonto", JTextField.class).postActionEvent();
        });
        enEdt(() -> exigirPorNombre(dialogo, JButton.class, "btnCobroTarjeta").doClick());
        enEdt(() -> {
            campo(dialogo, "txtMonto", JTextField.class).setText("2190.00");
            exigirPorNombre(dialogo, JButton.class, "btnCobroTarjeta").doClick();
        });
        assertThat(plan(dialogo).cubierto()).isTrue();

        enEdt(() -> campo(dialogo, "btnConfirmarCobro", JButton.class).doClick());
        responderEmergenteYLeyenda("Fallo de Cobro", false, "Aceptar", "OK");

        ArgumentCaptor<com.restaurante.shared.dto.SolicitudCobroDto> captor =
                ArgumentCaptor.forClass(com.restaurante.shared.dto.SolicitudCobroDto.class);
        verify(controlador).cobrarFiscalRemoto(eq(7), anyString(), captor.capture());
        assertThat(captor.getValue().pagos()).extracting(PagoCobroDto::metodo)
                .containsExactly("CASHEA", "TARJETA");
        assertThat(captor.getValue().pagos()).extracting(PagoCobroDto::montoAplicado)
                .containsExactly(bd("1460.00"), bd("2190.00"));
    }

    @Test
    void botonSaldoF10PreRellenaElMontoPendiente() throws Exception {
        DialogoCobroPedido dialogo = crearCobro(true, true);
        quitarPrecarga(dialogo);

        enEdt(() -> exigirPorNombre(dialogo, JButton.class, "btnPrellenarSaldo").doClick());

        assertThat(ejecutarEnEdt(() -> campo(dialogo, "txtMonto", JTextField.class).getText()))
                .isEqualTo("100.00");
    }

    @Test
    void pagoParcialMantieneCobrarHabilitadoYAlPulsarAvisaSaldoPendiente() throws Exception {
        DialogoCobroPedido dialogo = crearCobro(true, true);
        quitarPrecarga(dialogo);
        JTextField txtMonto = campo(dialogo, "txtMonto", JTextField.class);

        enEdt(() -> txtMonto.setText("1460.00"));
        enEdt(() -> exigirPorNombre(dialogo, JButton.class, "btnCobroTarjeta").doClick());

        assertThat(plan(dialogo).cubierto()).isFalse();
        assertThat(habilitado(dialogo, "btnConfirmarCobro")).isTrue();

        enEdt(() -> exigirPorNombre(dialogo, JButton.class, "btnConfirmarCobro").doClick());

        assertThat(ejecutarEnEdt(() -> campo(dialogo, "lblEstado", JLabel.class).getText()))
                .contains("saldo pendiente");
        assertThat(callbacks).isEmpty();
    }

    @Test
    void pagoMixtoDosMetodosSumaLaCabeceraExacta() throws Exception {
        DialogoCobroPedido dialogo = crearCobro(true, true);
        quitarPrecarga(dialogo);
        JTextField txtMonto = campo(dialogo, "txtMonto", JTextField.class);

        // Mixto: TARJETA Bs 1460 (= $40) + EFECTIVO_USD $60 -> saldo en USD en cero.
        enEdt(() -> txtMonto.setText("1460.00"));
        enEdt(() -> exigirPorNombre(dialogo, JButton.class, "btnCobroTarjeta").doClick());
        enEdt(() -> txtMonto.setText("60.00"));
        enEdt(() -> exigirPorNombre(dialogo, JButton.class, "btnCobroEfectivoUsd").doClick());

        PlanPagosCobro plan = plan(dialogo);
        assertThat(plan.cubierto()).isTrue();
        assertThat(plan.saldo().usd().compareTo(BigDecimal.ZERO.setScale(2))).isZero();
        assertThat(plan.lineas()).hasSize(2);
    }

    @Test
    void pagoMixtoAlSeleccionarSegundoMetodoCargaSaldoPendienteEnSuMoneda() throws Exception {
        DialogoCobroPedido dialogo = crearCobro(true, true);
        quitarPrecarga(dialogo);
        JTextField txtMonto = campo(dialogo, "txtMonto", JTextField.class);

        // 1. Abono parcial de $40 en Efectivo $ (quedan $60 / Bs 2190.00)
        enEdt(() -> txtMonto.setText("40.00"));
        enEdt(() -> exigirPorNombre(dialogo, JButton.class, "btnCobroEfectivoUsd").doClick());
        assertThat(textoActual(txtMonto)).isEmpty();

        // 2. Seleccionar Pago Móvil debe cargar automáticamente Bs 2190.00 en Monto
        enEdt(() -> exigirPorNombre(dialogo, JButton.class, "btnCobroPagoMovil").doClick());
        assertThat(textoActual(txtMonto)).isEqualTo("2190.00");
        assertThat(plan(dialogo).lineas()).hasSize(1);

        // 3. Cambiar a Efectivo $ sin editar debe recalcular el saldo a USD 60.00 (no aplicar $2190)
        enEdt(() -> exigirPorNombre(dialogo, JButton.class, "btnCobroEfectivoUsd").doClick());
        assertThat(textoActual(txtMonto)).isEqualTo("60.00");
        assertThat(plan(dialogo).lineas()).hasSize(1);

        // 4. Volver a Pago Móvil recarga Bs 2190.00 y ENTER aplica el resto
        enEdt(() -> exigirPorNombre(dialogo, JButton.class, "btnCobroPagoMovil").doClick());
        assertThat(textoActual(txtMonto)).isEqualTo("2190.00");
        enEdt(txtMonto::postActionEvent);

        assertThat(plan(dialogo).cubierto()).isTrue();
        assertThat(plan(dialogo).lineas()).extracting(l -> l.metodo().name())
                .containsExactly("EFECTIVO_USD", "PAGO_MOVIL");
        assertThat(plan(dialogo).lineas().get(1).aplicado()).isEqualByComparingTo("2190.00");
    }

    @Test
    void pagoMixtoSaldoF10LuegoCambioDeMetodoConvierteMonedaEnVezDeAplicarMontoDeOtraMoneda() throws Exception {
        DialogoCobroPedido dialogo = crearCobro(true, true);
        quitarPrecarga(dialogo);
        JTextField txtMonto = campo(dialogo, "txtMonto", JTextField.class);

        // Abono parcial de $40 en Efectivo $ -> quedan $60 / Bs 2190.00 (metodoActivo sigue en EFECTIVO_USD)
        enEdt(() -> txtMonto.setText("40.00"));
        enEdt(() -> exigirPorNombre(dialogo, JButton.class, "btnCobroEfectivoUsd").doClick());

        // Cajero pulsa Saldo (F10) -> carga 60.00 (USD)
        enEdt(() -> exigirPorNombre(dialogo, JButton.class, "btnPrellenarSaldo").doClick());
        assertThat(textoActual(txtMonto)).isEqualTo("60.00");

        // Luego elige Pago Móvil -> debe convertir el saldo a Bs 2190.00, NO registrar Bs 60.00
        enEdt(() -> exigirPorNombre(dialogo, JButton.class, "btnCobroPagoMovil").doClick());
        assertThat(plan(dialogo).lineas()).hasSize(1);
        assertThat(textoActual(txtMonto)).isEqualTo("2190.00");
    }

    @Test
    void billeteRapidoLimpiaMontoAutocompletadoYQuitarLineaActualizaSaldoCargado() throws Exception {
        DialogoCobroPedido dialogo = crearCobro(true, true);
        quitarPrecarga(dialogo);
        JTextField txtMonto = campo(dialogo, "txtMonto", JTextField.class);

        // Seleccionar Pago Móvil carga Bs 3650.00
        enEdt(() -> exigirPorNombre(dialogo, JButton.class, "btnCobroPagoMovil").doClick());
        assertThat(textoActual(txtMonto)).isEqualTo("3650.00");

        // Pulsar +$20 debe abonar $20 y limpiar el monto autocompletado obsoleto (no dejar 3650.00)
        enEdt(() -> exigirPorNombre(dialogo, JButton.class, "btnBilleteFijo20").doClick());
        assertThat(textoActual(txtMonto)).isEmpty();
        assertThat(plan(dialogo).saldo().bs()).isEqualByComparingTo("2920.00");

        // Seleccionar Pago Móvil ahora carga el saldo real pendiente: Bs 2920.00
        enEdt(() -> exigirPorNombre(dialogo, JButton.class, "btnCobroPagoMovil").doClick());
        assertThat(textoActual(txtMonto)).isEqualTo("2920.00");

        // Si se quita la línea de $20, el monto autocompletado se actualiza al nuevo saldo (Bs 3650.00)
        enEdt(() -> exigirPorNombre(dialogo, JButton.class, "btnCobroQuitarPago0").doClick());
        assertThat(textoActual(txtMonto)).isEqualTo("3650.00");
    }

    @Test
    void seleccionarMetodoConPrecargaAutomaticaYCobrarAplicaElMetodoElegido() throws Exception {
        DialogoCobroPedido dialogo = crearCobro(true, true);
        ArgumentCaptor<List<PagoPedido>> captorPagos = ArgumentCaptor.forClass(List.class);
        when(controlador.finalizarPedidoConCliente(eq(7), anyString(), anyString(), eq("PAGO_MOVIL"), captorPagos.capture()))
                .thenReturn(true);
        when(controlador.generarPdfPedidoConResultado(7)).thenReturn(ResultadoSalidaTicket.spooler("TEST"));

        // Sin quitar precarga automática: clic en Pago Móvil carga Bs 3650.00 y clic en COBRAR cobra por PAGO_MOVIL
        enEdt(() -> exigirPorNombre(dialogo, JButton.class, "btnCobroPagoMovil").doClick());
        assertThat(textoActual(campo(dialogo, "txtMonto", JTextField.class))).isEqualTo("3650.00");

        enEdt(() -> SwingUtilities.invokeLater(
                () -> campo(dialogo, "btnConfirmarCobro", JButton.class).doClick()));
        esperarCondicionOfallar(() -> callbacks.contains(Boolean.TRUE), Duration.ofSeconds(5),
                "cobro confirmado con Pago Móvil seleccionado");

        assertThat(captorPagos.getValue()).singleElement().satisfies(pago -> {
            assertThat(pago.metodo()).isEqualTo("PAGO_MOVIL");
            assertThat(pago.montoAplicado()).isEqualByComparingTo("3650.00");
        });
    }

    @Test
    void sobrepagoEnEfectivoGeneraVueltoUsd() throws Exception {
        DialogoCobroPedido dialogo = crearCobro(true, true);
        quitarPrecarga(dialogo);
        JTextField txtMonto = campo(dialogo, "txtMonto", JTextField.class);

        enEdt(() -> txtMonto.setText("150.00"));
        enEdt(() -> exigirPorNombre(dialogo, JButton.class, "btnCobroEfectivoUsd").doClick());

        assertThat(plan(dialogo).vueltoUsd().compareTo(bd("50.00"))).isZero();
        assertThat(ejecutarEnEdt(() -> campo(dialogo, "lblVueltoValor", JLabel.class).getText()))
                .contains("50.00");
    }

    @Test
    void cortesiaSinPermisoEsDenegadaYSinEfecto() throws Exception {
        DialogoCobroPedido dialogo = crearCobro(false, true);
        quitarPrecarga(dialogo);

        SwingUtilities.invokeLater(() -> exigirPorNombre(dialogo, JButton.class, "btnCobroCortesia").doClick());
        responderEmergente("Acceso Denegado", false, "Aceptar", "OK");

        assertThat(plan(dialogo).motivoCortesia()).isNull();
        assertThat(plan(dialogo).lineas()).isEmpty();
    }

    @Test
    void cortesiaConPermisoYMotivoAplicaElTotal() throws Exception {
        DialogoCobroPedido dialogo = crearCobro(true, true);
        quitarPrecarga(dialogo);

        SwingUtilities.invokeLater(() -> exigirPorNombre(dialogo, JButton.class, "btnCobroCortesia").doClick());
        responderInput("Cortesía de la Casa", "Cliente frecuente");
        // El cierre del input y aplicarCortesiaConPermiso reanudan en frames distintos del bucle modal: esperar por condición.
        esperarCondicionOfallar(() -> "Cliente frecuente".equals(plan(dialogo).motivoCortesia()),
                Duration.ofSeconds(5), "la cortesía aplicada registra el motivo");

        assertThat(plan(dialogo).motivoCortesia()).isEqualTo("Cliente frecuente");
        assertThat(plan(dialogo).cubierto()).isTrue();
    }

    @Test
    void aceptarMotivoCortesiaFinalizaPedidoSinSegundoClicEnCobrar() throws Exception {
        DialogoCobroPedido dialogo = crearCobro(true, true);
        when(controlador.finalizarPedidoConCliente(eq(7), anyString(), anyString(), eq("CORTESIA"), any()))
                .thenReturn(true);
        when(controlador.generarPdfPedidoConResultado(7)).thenReturn(ResultadoSalidaTicket.spooler("TEST"));

        SwingUtilities.invokeLater(() -> exigirPorNombre(dialogo, JButton.class, "btnCobroCortesia").doClick());
        responderInput("Cortesía de la Casa", "Cliente frecuente");
        esperarCondicionOfallar(() -> callbacks.contains(Boolean.TRUE), Duration.ofSeconds(5),
                "aceptar el motivo de cortesía finaliza el pedido");

        verify(controlador).finalizarPedidoConCliente(eq(7), anyString(), anyString(), eq("CORTESIA"), any());
    }

    @Test
    void busquedaClientePorDocumentoCargaNombreYConsumidorFinalRestablece() throws Exception {
        DialogoCobroPedido dialogo = crearCobro(true, true);
        JTextField txtDoc = campo(dialogo, "txtClienteDoc", JTextField.class);
        JTextField txtNombre = campo(dialogo, "txtClienteNombre", JTextField.class);

        enEdt(() -> exigirPorNombre(dialogo, JButton.class, "btnCobroCambiarCliente").doClick());
        enEdt(() -> txtDoc.setText("V-123"));
        enEdt(txtDoc::postActionEvent);
        esperarCondicionOfallar(() -> "Ana Pérez".equals(textoActual(txtNombre)),
                Duration.ofSeconds(5), "la búsqueda por C.I./RIF carga el nombre");

        enEdt(() -> exigirPorNombre(dialogo, JButton.class, "btnCobroClienteDefecto").doClick());
        esperarCondicionOfallar(() -> "V-00000000".equals(textoActual(txtDoc)),
                Duration.ofSeconds(5), "Consumidor Final restablece el documento");
    }

    @Test
    void busquedaClienteSinCoincidenciaDejaElCampoFiscalEditable() throws Exception {
        DialogoCobroPedido dialogo = crearCobro(true, true);
        JTextField txtDoc = campo(dialogo, "txtClienteDoc", JTextField.class);
        JTextField txtNombre = campo(dialogo, "txtClienteNombre", JTextField.class);

        enEdt(() -> exigirPorNombre(dialogo, JButton.class, "btnCobroCambiarCliente").doClick());
        enEdt(() -> txtDoc.setText("V-NO-REGISTRADO"));
        enEdt(txtDoc::postActionEvent);

        esperarCondicionOfallar(() -> ejecutarEnEdtSinExcepcion(() -> campo(dialogo, "lblEstado", JLabel.class)
                .getText().contains("Documento no registrado")), Duration.ofSeconds(5),
                "el documento desconocido permite completar el nombre fiscal");
        assertThat(ejecutarEnEdt(txtNombre::isEnabled)).isTrue();
        assertThat(textoActual(txtDoc)).isEqualTo("V-NO-REGISTRADO");
    }

    @Test
    void previsualizacionDeTicketPropagaErrorDeImpresionEnDialogoVisor() throws Exception {
        DialogoCobroPedido dialogo = crearCobro(true, true);
        Mockito.doThrow(new IllegalStateException("impresora desconectada"))
                .when(controlador).previsualizarPdfPedido(7);
        javax.swing.JPopupMenu menu = campo(dialogo, "menuMas", javax.swing.JPopupMenu.class);
        javax.swing.JMenuItem visor = exigirPorNombre(menu, javax.swing.JMenuItem.class,
                "itemCobroPrevisualizarTicket");

        enEdt((Runnable) visor::doClick);
        String mensaje = responderEmergenteYLeyenda("Visor", true, "Aceptar", "OK");

        assertThat(mensaje).contains("impresora desconectada");
        verify(controlador).previsualizarPdfPedido(7);
    }

    @Test
    void camposFiscalesInicianConElClienteGuardadoEnElPedido() throws Exception {
        DialogoCobroPedido dialogo = crearCobro(true, true, "Empresa Ejemplo", "J-12345678-9");

        assertThat(textoActual(campo(dialogo, "txtClienteNombre", JTextField.class)))
                .isEqualTo("Empresa Ejemplo");
        assertThat(textoActual(campo(dialogo, "txtClienteDoc", JTextField.class)))
                .isEqualTo("J-12345678-9");
    }

    @Test
    void pedidoSinTotalPositivoMuestraAvisoYDeshabilitaCobrar() throws Exception {
        DialogoCobroPedido dialogo = crearCobro(true, true, "0.00");

        assertThat(habilitado(dialogo, "btnConfirmarCobro")).isFalse();
        assertThat(ejecutarEnEdt(() -> campo(dialogo, "lblEstado", JLabel.class).getText()))
                .contains("total positivo");
    }

    @Test
    void atajoF2AplicaMontoAunqueElFocoEsteEnElCampoMonto() throws Exception {
        DialogoCobroPedido dialogo = crearCobro(true, true);
        quitarPrecarga(dialogo);
        JTextField monto = campo(dialogo, "txtMonto", JTextField.class);
        enEdt(() -> monto.setText("20.00"));
        java.awt.KeyboardFocusManager anterior = java.awt.KeyboardFocusManager.getCurrentKeyboardFocusManager();
        java.awt.KeyboardFocusManager focoMonto = new java.awt.DefaultKeyboardFocusManager() {
            @Override
            public java.awt.Component getFocusOwner() {
                return monto;
            }
        };

        enEdt(() -> {
            java.awt.KeyboardFocusManager.setCurrentKeyboardFocusManager(focoMonto);
            try {
                dialogo.getRootPane().getActionMap().get("metodoEFECTIVO_USD")
                        .actionPerformed(new java.awt.event.ActionEvent(dialogo, 0, "F2"));
            } finally {
                java.awt.KeyboardFocusManager.setCurrentKeyboardFocusManager(anterior);
            }
        });

        assertThat(plan(dialogo).lineas()).hasSize(1);
        assertThat(plan(dialogo).lineas().get(0).aplicado()).isEqualByComparingTo("20.00");
    }

    @Test
    void dialogoMantieneRenovacionDelCentinelaMientrasPermaneceAbierto() throws Exception {
        DialogoCobroPedido dialogo = crearCobro(true, true);
        java.lang.reflect.Field timerField = Arrays.stream(DialogoCobroPedido.class.getDeclaredFields())
                .filter(field -> field.getName().equals("timerRenovacionCentinela"))
                .findFirst().orElse(null);

        assertThat(timerField).as("el diálogo debe mantener un timer de renovación").isNotNull();
        timerField.setAccessible(true);
        assertThat(((javax.swing.Timer) timerField.get(dialogo)).isRunning()).isTrue();
    }

    @Test
    void cancelarConPagosManualesPideConfirmacionYConservarlosMantieneDialogoAbierto() throws Exception {
        DialogoCobroPedido dialogo = crearCobro(true, true);
        quitarPrecarga(dialogo);
        JTextField monto = campo(dialogo, "txtMonto", JTextField.class);
        enEdt(() -> monto.setText("20.00"));
        enEdt(() -> exigirPorNombre(dialogo, JButton.class, "btnCobroEfectivoUsd").doClick());

        enEdt(() -> SwingUtilities.invokeLater(
                () -> campo(dialogo, "btnCancelar", JButton.class).doClick()));
        String aviso = responderEmergenteYLeyenda("Cancelar cobro", true, "No");

        assertThat(aviso).contains("pagos").contains("descartarán");
        assertThat(dialogo.isDisplayable()).isTrue();
        assertThat(callbacks).isEmpty();
    }

    @Test
    void fugaNoSeNotificaComoFacturaFinalizada() throws Exception {
        DialogoCobroPedido dialogo = crearCobro(true, true);
        when(controlador.anularPedido(eq(7), eq("Cliente se retiró"), eq("cajero1"))).thenReturn(true);
        java.lang.reflect.Method fuga = DialogoCobroPedido.class.getDeclaredMethod("anularPorFuga");
        fuga.setAccessible(true);

        enEdt(() -> SwingUtilities.invokeLater(() -> {
            try {
                fuga.invoke(dialogo);
            } catch (ReflectiveOperationException ex) {
                throw new AssertionError(ex);
            }
        }));
        responderInput("Anular por Fuga / No Pagó", "Cliente se retiró");
        esperarCondicionOfallar(() -> !callbacks.isEmpty(), Duration.ofSeconds(5), "callback de fuga");
        String aviso = responderEmergenteYLeyenda("Anulación por fuga", false, "Aceptar", "OK");

        assertThat(callbacks).containsExactly(false);
        assertThat(aviso).contains("No se emitió factura");
    }

    @Test
    void preFacturaSeEjecutaFueraDelEdtEInformaResultadoFalso() throws Exception {
        DialogoCobroPedido dialogo = crearCobro(true, true);
        AtomicBoolean llamadaEnEdt = new AtomicBoolean(true);
        java.util.concurrent.CountDownLatch llamadaReal = new java.util.concurrent.CountDownLatch(1);
        when(controlador.emitirPreFactura(7)).thenAnswer(invocacion -> {
            llamadaEnEdt.set(SwingUtilities.isEventDispatchThread());
            llamadaReal.countDown();
            return false;
        });
        Method metodo = DialogoCobroPedido.class.getDeclaredMethod("emitirPreFactura");
        metodo.setAccessible(true);

        enEdt(() -> metodo.invoke(dialogo));
        assertThat(llamadaReal.await(5, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
        esperarCondicionOfallar(() -> {
            try {
                return ejecutarEnEdt(() -> campo(dialogo, "lblEstado", JLabel.class)
                        .getText().contains("No se pudo emitir"));
            } catch (Exception ex) {
                return false;
            }
        }, Duration.ofSeconds(5), "resultado falso de pre-factura");

        assertThat(llamadaEnEdt.get()).isFalse();
        assertThat(ejecutarEnEdt(() -> campo(dialogo, "lblEstado", JLabel.class).getText()))
                .contains("No se pudo emitir");
    }

    @Test
    void confirmarMonolitoExitoInvocaCallbackConPagosExactos() throws Exception {
        DialogoCobroPedido dialogo = crearCobro(true, true);
        ArgumentCaptor<List<PagoPedido>> captorPagos = ArgumentCaptor.forClass(List.class);
        when(controlador.finalizarPedidoConCliente(eq(7), anyString(), anyString(), eq("EFECTIVO_USD"), captorPagos.capture()))
                .thenReturn(true);
        when(controlador.generarPdfPedidoConResultado(7)).thenReturn(ResultadoSalidaTicket.spooler("TEST"));

        enEdt(() -> SwingUtilities.invokeLater(
                () -> campo(dialogo, "btnConfirmarCobro", JButton.class).doClick()));
        esperarCondicionOfallar(() -> callbacks.contains(Boolean.TRUE), Duration.ofSeconds(5),
                "callback de finalizado=true tras cobrar");

        assertThat(captorPagos.getValue()).hasSize(1);
        assertThat(captorPagos.getValue().get(0).metodo()).isEqualTo("EFECTIVO_USD");
        assertThat(captorPagos.getValue().get(0).montoAplicado().compareTo(bd("100.00"))).isZero();
    }

    @Test
    void confirmarMonolitoQueRetornaFalsoMuestraErrorAlCobrar() throws Exception {
        DialogoCobroPedido dialogo = crearCobro(true, true);
        when(controlador.finalizarPedidoConCliente(eq(7), anyString(), anyString(), eq("EFECTIVO_USD"), any()))
                .thenReturn(false);

        enEdt(() -> SwingUtilities.invokeLater(
                () -> campo(dialogo, "btnConfirmarCobro", JButton.class).doClick()));
        responderEmergente("Error al Cobrar", false, "Aceptar", "OK");

        assertThat(callbacks).doesNotContain(Boolean.TRUE);
    }

    @Test
    void confirmarRemotoConFalloNoMarcaCallback() throws Exception {
        DialogoCobroPedido dialogo = crearCobro(true, true,
                "Consumidor Final", "V-00000000", "100.00", "3");
        when(controlador.cobrarFiscalRemoto(eq(7), anyString(), any()))
                .thenThrow(new ExcepcionApi(CodigoErrorApi.ERROR_INTERNO, "backend caído (fake)"));

        enEdt(() -> SwingUtilities.invokeLater(
                () -> campo(dialogo, "btnConfirmarCobro", JButton.class).doClick()));
        responderEmergente("Fallo de Cobro", false, "Aceptar", "OK");

        verify(controlador).consultarConfiguracionOperativaRemota();
        verify(controlador).cobrarFiscalRemoto(eq(7), anyString(), any());
        assertThat(callbacks).doesNotContain(Boolean.TRUE);
    }

    @Test
    void motivoCortesiaNoSeConcatenaAlNombreFiscalDelCliente() throws Exception {
        DialogoCobroPedido dialogo = crearCobro(true, true,
                "Empresa Ejemplo", "J-12345678-9", "100.00", "0");
        when(controlador.cobrarFiscalRemoto(eq(7), anyString(), any()))
                .thenThrow(new ExcepcionApi(CodigoErrorApi.ERROR_INTERNO, "fin controlado"));
        enEdt(() -> plan(dialogo).aplicarCortesia("Promoción autorizada"));
        Method ejecutar = DialogoCobroPedido.class.getDeclaredMethod("ejecutarCobro");
        ejecutar.setAccessible(true);

        enEdt(() -> SwingUtilities.invokeLater(() -> {
            try { ejecutar.invoke(dialogo); } catch (ReflectiveOperationException ex) { throw new AssertionError(ex); }
        }));
        responderEmergente("Fallo de Cobro", false, "Aceptar", "OK");
        ArgumentCaptor<com.restaurante.shared.dto.SolicitudCobroDto> captor =
                ArgumentCaptor.forClass(com.restaurante.shared.dto.SolicitudCobroDto.class);
        verify(controlador).cobrarFiscalRemoto(eq(7), anyString(), captor.capture());
        assertThat(captor.getValue().clienteNombre()).isEqualTo("Empresa Ejemplo");
        assertThat(captor.getValue().motivoCortesia()).isEqualTo("Promoción autorizada");
    }

    @Test
    void reemplazarCortesiaPideConfirmacionYNoLaBorraAlCancelar() throws Exception {
        DialogoCobroPedido dialogo = crearCobro(true, true);
        enEdt(() -> plan(dialogo).aplicarCortesia("Autorización gerente"));
        Method aplicar = DialogoCobroPedido.class.getDeclaredMethod("aplicarPago",
                PlanPagosCobro.Metodo.class, BigDecimal.class);
        aplicar.setAccessible(true);
        enEdt(() -> SwingUtilities.invokeLater(() -> {
            try { aplicar.invoke(dialogo, PlanPagosCobro.Metodo.TARJETA, bd("100.00")); }
            catch (ReflectiveOperationException ex) { throw new AssertionError(ex); }
        }));
        responderEmergente("Confirmar reemplazo", false, "No");

        assertThat(plan(dialogo).lineas()).singleElement()
                .extracting(PlanPagosCobro.Linea::metodo).isEqualTo(PlanPagosCobro.Metodo.CORTESIA);
        assertThat(plan(dialogo).motivoCortesia()).isEqualTo("Autorización gerente");
    }

    @Test
    void cortesiaSeDeniegaSiNoHayPoliticaDeAccesoCargada() throws Exception {
        DialogoCobroPedido dialogo = crearCobro(true, true);
        Field politicaDialogo = DialogoCobroPedido.class.getDeclaredField("politicaAcceso");
        politicaDialogo.setAccessible(true);
        politicaDialogo.set(dialogo, null);
        Method aplicar = DialogoCobroPedido.class.getDeclaredMethod("aplicarCortesiaConPermiso");
        aplicar.setAccessible(true);

        enEdt(() -> SwingUtilities.invokeLater(() -> {
            try { aplicar.invoke(dialogo); } catch (ReflectiveOperationException ex) { throw new AssertionError(ex); }
        }));
        responderEmergente("Acceso Denegado", false, "Aceptar", "OK");

        assertThat(plan(dialogo).motivoCortesia()).isNull();
        assertThat(plan(dialogo).lineas()).hasSize(1).allSatisfy(l ->
                assertThat(l.metodo()).isEqualTo(PlanPagosCobro.Metodo.EFECTIVO_USD));
    }

    @Test
    void confirmarRemotoExitoConFalloImpresionLocalInvocaCallback(@TempDir Path tempDir) throws Exception {
        Path bloqueador = tempDir.resolve("no-es-directorio");
        Files.writeString(bloqueador, "x");
        DialogoCobroPedido dialogo = crearCobro(true, true,
                "Consumidor Final", "V-00000000", "100.00", "0");
        FacturaFiscalDto factura = new FacturaFiscalDto(
                "F-00000007", "CTRL-007", "2026-12-18 11:00:00",
                "Consumidor Final", "V-00000000",
                bd("3155.17"), bd("494.83"), bd("3650.00"), bd("36.5000"), bd("5.50"),
                List.of(new PagoCobroDto("EFECTIVO_USD", "USD", bd("100.00"), bd("100.00"), bd("0.00"))),
                List.of(new DetalleFacturaFiscalDto("Plato prueba", 1, bd("100.00"), "USD",
                        true, false, bd("16.00"), bd("3155.17"), bd("0.00"), bd("494.83"), bd("3650.00"))));
        when(controlador.cobrarFiscalRemoto(eq(7), anyString(), any()))
                .thenReturn(new ResultadoCobroDto(7, 4, false, factura));

        String previo = System.getProperty("PDF_FACTURAS_DIR");
        System.setProperty("PDF_FACTURAS_DIR", bloqueador.toString());
        try {
            enEdt(() -> SwingUtilities.invokeLater(
                    () -> campo(dialogo, "btnConfirmarCobro", JButton.class).doClick()));
            String mensaje = responderEmergenteYLeyenda("Cobro confirmado", false, "Aceptar", "OK");
            assertThat(mensaje).contains("F-00000007").contains("IGTF: Bs 5.50")
                    .contains("falló la impresión local");
        } finally {
            if (previo == null) {
                System.clearProperty("PDF_FACTURAS_DIR");
            } else {
                System.setProperty("PDF_FACTURAS_DIR", previo);
            }
        }

        esperarCondicionOfallar(() -> callbacks.contains(Boolean.TRUE), Duration.ofSeconds(5),
                "callback de finalizado=true tras cobro remoto con error de impresión local");
        verify(controlador).cobrarFiscalRemoto(eq(7), anyString(), any());
    }

    @Test
    void modoLetraGrandeEscalaFuentesEnCobroYSePersiste() throws Exception {
        int original = EscalaTexto.nivel();
        EscalaTexto.fijarNivelParaPruebas(100);
        try {
            DialogoCobroPedido dialogo = crearCobro(true, true);
            JButton mas = exigirPorNombre(dialogo, JButton.class, "btnEscalaTextoMas");
            JButton menos = exigirPorNombre(dialogo, JButton.class, "btnEscalaTextoMenos");
            JLabel nivel = exigirPorNombre(dialogo, JLabel.class, "lblEscalaTexto");
            JLabel total = campo(dialogo, "lblTotalUsd", JLabel.class);
            int baseTotal = ejecutarEnEdt(() -> total.getFont().getSize());

            enEdt((Runnable) mas::doClick);
            assertThat(EscalaTexto.nivel()).isEqualTo(125);
            assertThat(ejecutarEnEdt(nivel::getText)).isEqualTo("125%");
            assertThat(ejecutarEnEdt(() -> total.getFont().getSize())).isGreaterThan(baseTotal);
            verificarLayoutSinRecortes(dialogo, 1366, 711);

            enEdt((Runnable) mas::doClick);
            // Tope anti-solapes: el segundo A+ no supera el 125 %
            assertThat(EscalaTexto.nivel()).isEqualTo(125);
            assertThat(ejecutarEnEdt(nivel::getText)).isEqualTo("125%");
            assertThat(ejecutarEnEdt(() -> total.getFont().getSize())).isGreaterThan(baseTotal);
            verificarLayoutSinRecortes(dialogo, 1366, 711);
            verificarLayoutSinRecortes(dialogo, 1024, 600);

            enEdt((Runnable) menos::doClick);
            assertThat(EscalaTexto.nivel()).isEqualTo(100);
            assertThat(ejecutarEnEdt(() -> menos.isEnabled())).isFalse();
        } finally {
            EscalaTexto.fijarNivel(original);
        }
    }

    @Test
    void layoutDualSinRecortes1024Y1366() throws Exception {
        DialogoCobroPedido dialogo = crearCobro(true, true);
        verificarLayoutSinRecortes(dialogo, 1024, 600);
        verificarLayoutSinRecortes(dialogo, 1366, 711);
    }

    @Test
    void centinelaColisionEntreCajerosYLiberacion() {
        GestorBloqueoCobro gestorLocal = new GestorBloqueoCobro(new ConfiguracionRepositorioMemoria(), "test-caja");
        assertThat(gestorLocal.adquirir(7, 99, "Ana").adquirido()).isTrue();
        GestorBloqueoCobro.ResultadoBloqueo choque = gestorLocal.adquirir(7, 100, "Luis");
        assertThat(choque.adquirido()).isFalse();
        assertThat(choque.usuarioOcupante()).isEqualTo("Ana");
        assertThat(gestorLocal.adquirir(7, 99, "Ana").adquirido()).isFalse();
        gestorLocal.liberar(7, 99);
        assertThat(gestorLocal.adquirir(7, 100, "Luis").adquirido()).isTrue();
        gestorLocal.liberar(7, 100);
    }

    @Test
    void liberarCentinelaAlCancelarNoBloqueaElEdt() throws Exception {
        java.util.concurrent.CountDownLatch inicio = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch soltar = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.atomic.AtomicInteger llamadasLiberar = new java.util.concurrent.atomic.AtomicInteger();
        GestorBloqueoCobro gestorLento = Mockito.mock(GestorBloqueoCobro.class);
        Mockito.doAnswer(inv -> {
            llamadasLiberar.incrementAndGet();
            inicio.countDown();
            soltar.await(5, java.util.concurrent.TimeUnit.SECONDS);
            return null;
        }).when(gestorLento).liberar(Mockito.anyInt(), Mockito.anyInt());

        Pedidos pedido = new Pedidos(88, 1, 2, "2026-12-18 10:15:00", bd("50.00"), "Salón",
                "cajero1", "PENDIENTE", bd("40.0000"), bd("2000.00"));
        Config cfg = new Config();
        cfg.setTasaDolar(bd("40.0000"));
        PedidosControlador ctrl = Mockito.mock(PedidosControlador.class);
        PoliticaAcceso pol = Mockito.mock(PoliticaAcceso.class);
        Frame owner = registrar(ejecutarEnEdt(() -> new Frame("owner-lock-edt")));
        DialogoCobroPedido dlg = registrar(ejecutarEnEdt(() -> new DialogoCobroPedido(
                owner, ctrl, 88, pedido, List.of(), gestorLento, 99, "cajero1", cfg,
                pol, b -> {}, new ClienteRepositorioMemoria(), null)));

        Method liberar = DialogoCobroPedido.class.getDeclaredMethod("liberarCentinela");
        liberar.setAccessible(true);

        long t0 = System.nanoTime();
        enEdt(() -> {
            try {
                liberar.invoke(dlg);
                liberar.invoke(dlg); // idempotente: no debe disparar dos liberaciones
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
        long elapsedMs = java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - t0);
        assertThat(elapsedMs).as("liberarCentinela no debe bloquear el EDT").isLessThan(300);
        assertThat(inicio.await(2, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
        soltar.countDown();
        assertThat(llamadasLiberar.get()).isEqualTo(1);
        enEdt(dlg::dispose);
    }

    // ---------- infraestructura del test ----------

    private DialogoCobroPedido crearCobro(boolean permisoCortesia, boolean tasaValida) throws Exception {
        return crearCobro(permisoCortesia, tasaValida, "Consumidor Final", "V-00000000", "100.00");
    }

    private DialogoCobroPedido crearCobro(boolean permisoCortesia, boolean tasaValida,
            String clienteNombre, String clienteDocumento) throws Exception {
        return crearCobro(permisoCortesia, tasaValida, clienteNombre, clienteDocumento, "100.00");
    }

    private DialogoCobroPedido crearCobro(boolean permisoCortesia, boolean tasaValida, String totalUsd) throws Exception {
        return crearCobro(permisoCortesia, tasaValida, "Consumidor Final", "V-00000000", totalUsd);
    }

    private DialogoCobroPedido crearCobro(boolean permisoCortesia, boolean tasaValida,
            String clienteNombre, String clienteDocumento, String totalUsd) throws Exception {
        return crearCobro(permisoCortesia, tasaValida, clienteNombre, clienteDocumento, totalUsd, null);
    }

    private DialogoCobroPedido crearCobro(boolean permisoCortesia, boolean tasaValida,
            String clienteNombre, String clienteDocumento, String totalUsd, String alicuotaRemota) throws Exception {
        return crearCobro(permisoCortesia, tasaValida, clienteNombre, clienteDocumento, totalUsd, alicuotaRemota, null);
    }

    private DialogoCobroPedido crearCobro(boolean permisoCortesia, boolean tasaValida,
            String clienteNombre, String clienteDocumento, String totalUsd, String alicuotaRemota,
            java.util.function.Supplier<BigDecimal> proveedorAlicuota) throws Exception {
        controlador = Mockito.mock(PedidosControlador.class);
        when(controlador.soportaCobroFiscalRemoto()).thenReturn(alicuotaRemota != null);
        if (alicuotaRemota != null) {
            when(controlador.consultarConfiguracionOperativaRemota()).thenReturn(
                    new ConfiguracionOperativaDto(Map.of("fiscal_alicuota_igtf", alicuotaRemota), Map.of()));
        }
        politica = Mockito.mock(PoliticaAcceso.class);
        when(politica.permite(PoliticaAcceso.Accion.APLICAR_CORTESIA)).thenReturn(permisoCortesia);
        gestor = new GestorBloqueoCobro();
        callbacks.clear();

        BigDecimal total = bd(totalUsd);
        Pedidos pedido = new Pedidos(7, 1, 2, "2026-12-18 10:15:00", total, "Salón",
                "cajero1", "PENDIENTE",
                tasaValida ? bd("36.5000") : null, tasaValida ? total.multiply(bd("36.5000")).setScale(2) : null);
        pedido.setClienteNombre(clienteNombre);
        pedido.setClienteDocumento(clienteDocumento);
        pedido.setVersionPrecio(3);
        Config config = new Config();
        if (tasaValida) {
            config.setTasaDolar(bd("36.5000"));
        }
        ClienteRepositorioMemoria clientes = new ClienteRepositorioMemoria()
                .sembrar(new Cliente(0, "V-123", "Ana Pérez", "0414-111", "Caracas"));

        java.util.function.Supplier<BigDecimal> proveedor = proveedorAlicuota != null
                ? proveedorAlicuota
                : alicuotaRemota == null ? null : () -> new BigDecimal(alicuotaRemota);

        Frame propietario = registrar(ejecutarEnEdt(() -> new Frame("owner-cobro")));
        return registrar(ejecutarEnEdt(() -> new DialogoCobroPedido(propietario, controlador, 7, pedido,
                List.of(), gestor, 99, "cajero1", config, politica, callbacks::add, clientes,
                proveedor)));
    }

    private boolean ejecutarEnEdtSinExcepcion(java.util.function.Supplier<Boolean> accion) {
        try {
            return ejecutarEnEdt(accion::get);
        } catch (Exception ex) {
            throw new AssertionError("No se pudo consultar el estimado IGTF en el EDT", ex);
        }
    }

    private void quitarPrecarga(DialogoCobroPedido dialogo) throws Exception {
        enEdt(() -> {
            PlanPagosCobro plan = plan(dialogo);
            if (!plan.lineas().isEmpty()) {
                plan.quitar(0);
            }
            refrescar(dialogo);
        });
    }

    private PlanPagosCobro plan(DialogoCobroPedido dialogo) {
        return campo(dialogo, "plan", PlanPagosCobro.class);
    }

    private void refrescar(DialogoCobroPedido dialogo) {
        try {
            Method refrescar = DialogoCobroPedido.class.getDeclaredMethod("refrescar");
            refrescar.setAccessible(true);
            refrescar.invoke(dialogo);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("No se pudo refrescar el diálogo de cobro", e);
        }
    }

    private String textoActual(JTextField campoTexto) {
        try {
            return ejecutarEnEdt(campoTexto::getText);
        } catch (Exception e) {
            throw new AssertionError("No se pudo leer el campo de texto en el EDT", e);
        }
    }

    private boolean habilitado(DialogoCobroPedido dialogo, String nombreBoton) throws Exception {
        return ejecutarEnEdt(() -> exigirPorNombre(dialogo, JButton.class, nombreBoton).isEnabled());
    }

    @SuppressWarnings("unchecked")
    private <T> T campo(Object contenedor, String nombreCampo, Class<T> tipo) {
        try {
            Field campo = contenedor.getClass().getDeclaredField(nombreCampo);
            campo.setAccessible(true);
            return tipo.cast(campo.get(contenedor));
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("Sin campo " + nombreCampo + " en " + contenedor.getClass().getSimpleName(), e);
        }
    }

    private static BigDecimal bd(String valor) {
        return new BigDecimal(valor);
    }

    private Window ventanaEmergente(String titulo) {
        return Arrays.stream(Window.getWindows())
                .filter(ventana -> ventana.isShowing() && titulo.equals(titula(ventana)))
                .findFirst().orElse(null);
    }

    private static String titula(Window ventana) {
        if (ventana instanceof Frame frame) {
            return frame.getTitle();
        }
        if (ventana instanceof java.awt.Dialog dialogo) {
            return dialogo.getTitle();
        }
        return null;
    }

    private void responderEmergente(String titulo, boolean soloTextosExactos, String... textosBoton) throws Exception {
        responderEmergenteYLeyenda(titulo, soloTextosExactos, textosBoton);
    }

    private String responderEmergenteYLeyenda(String titulo, boolean soloTextosExactos, String... textosBoton) throws Exception {
        esperarCondicionOfallar(() -> ventanaEmergente(titulo) != null, Duration.ofSeconds(5),
                "aparezca el diálogo '" + titulo + "'");
        StringBuilder leyenda = new StringBuilder();
        JButton boton = ejecutarEnEdt(() -> {
            Window ventana = ventanaEmergente(titulo);
            buscarTodos(ventana, c -> c instanceof JLabel).stream()
                    .map(c -> ((JLabel) c).getText())
                    .filter(t -> t != null && !t.isBlank())
                    .forEach(t -> leyenda.append(t).append('\n'));
            List<AbstractButton> botones = buscarTodos(ventana,
                    c -> c instanceof AbstractButton).stream()
                    .map(c -> (AbstractButton) c)
                    .filter(AbstractButton::isVisible)
                    .toList();
            AbstractButton elegido = botones.stream()
                    .filter(b -> Arrays.asList(textosBoton).contains(b.getText()))
                    .findFirst()
                    .orElseGet(() -> soloTextosExactos
                            ? org.assertj.core.api.Assertions.fail("Sin botón " + Arrays.toString(textosBoton)
                                    + " en '" + titulo + "' (vistos: " + botones.stream().map(AbstractButton::getText).toList() + ")")
                            : botones.stream().findFirst()
                                    .orElseThrow(() -> new AssertionError("Sin botones visibles en '" + titulo + "'")));
            return (JButton) elegido;
        });
        enEdt((Runnable) boton::doClick);
        return leyenda.toString();
    }

    private void responderInput(String titulo, String texto) throws Exception {
        esperarCondicionOfallar(() -> ventanaEmergente(titulo) != null, Duration.ofSeconds(5),
                "aparezca el input '" + titulo + "'");
        JButton aceptar = ejecutarEnEdt(() -> {
            Window ventana = ventanaEmergente(titulo);
            JTextField campoTexto = buscarTodos(ventana, c -> c instanceof JTextField).stream()
                    .map(c -> (JTextField) c).filter(JTextField::isVisible).findFirst()
                    .orElseThrow(() -> new AssertionError("Sin campo de texto en '" + titulo + "'"));
            campoTexto.setText(texto);
            List<AbstractButton> botones = buscarTodos(ventana, c -> c instanceof AbstractButton).stream()
                    .map(c -> (AbstractButton) c)
                    .filter(AbstractButton::isVisible)
                    .toList();
            return botones.stream()
                    .filter(b -> "Aceptar".equals(b.getText()) || "OK".equals(b.getText()) || "Confirmar".equals(b.getText()))
                    .map(b -> (JButton) b)
                    .findFirst()
                    .orElseThrow(() -> new AssertionError("Sin botón aceptar en '" + titulo + "' (vistos: "
                            + botones.stream().map(AbstractButton::getText).toList() + ")"));
        });
        enEdt((Runnable) aceptar::doClick);
    }

    @Test
    void sanidadMetodoCortesiaExisteEnElPlanReal() {
        assertThat(PlanPagosCobro.Metodo.valueOf("CORTESIA")).isNotNull();
        assertThat(PlanPagosCobro.Metodo.values()).hasSize(7);
    }
}
