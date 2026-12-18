package Vista;

import Controlador.PedidosControlador;
import Modelo.ErrorAplicacionException;
import Modelo.PagoPedido;
import Servicio.ResultadoSalidaTicket;
import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Paso 2.3: contrato del worker de finalización (éxito/error/cancelación).
 * La composición monetaria Σ desglose == cabecera se verifica en <code>PlanPagosCobro</code>
 * (suite por defecto) y la liberación de mesa en la capa de servicio; aquí se prova que el
 * worker delega la lista exacta de pagos y que un fallo de PDF/impresión posterior a la
 * venta confirmada NO se propaga como error fatal.
 */
class FinalizarPedidoSwingWorkerUiTest {

    private static ResultadoHolder nuevaCaptura() {
        return new ResultadoHolder();
    }

    private static final class ResultadoHolder {
        final CountDownLatch completado = new CountDownLatch(1);
        final CountDownLatch fallido = new CountDownLatch(1);
        final AtomicReference<FinalizarPedidoSwingWorker.ResultadoFinalizacion> resultado = new AtomicReference<>();
        final AtomicReference<Throwable> error = new AtomicReference<>();
        final AtomicBoolean confirmado = new AtomicBoolean(false);

        FinalizarPedidoSwingWorker worker(PedidosControlador controlador, int idPedido,
                String nombre, String documento, String metodo, List<PagoPedido> pagos) {
            return new FinalizarPedidoSwingWorker(controlador, idPedido, nombre, documento, metodo, pagos,
                    resultado -> {
                        this.resultado.set(resultado);
                        completado.countDown();
                    },
                    (throwable, confirmadoEnBd) -> {
                        error.set(throwable);
                        confirmado.set(Boolean.TRUE.equals(confirmadoEnBd));
                        fallido.countDown();
                    });
        }
    }

    @Test
    void exitoConPagosMixtosPasaLaListaExactaYCompleta() throws Exception {
        PedidosControlador controlador = Mockito.mock(PedidosControlador.class);
        List<PagoPedido> pagos = List.of(
                new PagoPedido("EFECTIVO_USD", "USD", new BigDecimal("60.00")),
                new PagoPedido("TARJETA", "VES", new BigDecimal("1460.00")));
        when(controlador.finalizarPedidoConCliente(eq(7), eq("Ana"), eq("V-1"), eq("MIXTO"), eq(pagos)))
                .thenReturn(true);
        when(controlador.generarPdfPedidoConResultado(7))
                .thenReturn(ResultadoSalidaTicket.spooler("TEST"));
        ResultadoHolder captura = nuevaCaptura();

        captura.worker(controlador, 7, "Ana", "V-1", "MIXTO", pagos).execute();

        assertThat(captura.completado.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(captura.resultado.get().finalizado()).isTrue();
        assertThat(captura.resultado.get().impresoDirecto()).isTrue();
        verify(controlador).finalizarPedidoConCliente(7, "Ana", "V-1", "MIXTO", pagos);
        verify(controlador).generarPdfPedidoConResultado(7);
    }

    @Test
    void exitoPorMontosEfectivoUsaLaSobrecargaBsUsd() throws Exception {
        PedidosControlador controlador = Mockito.mock(PedidosControlador.class);
        when(controlador.finalizarPedidoConCliente(eq(7), eq("Consumidor Final"), eq("V-00000000"),
                eq("EFECTIVO"), eq(new BigDecimal("3650.00")), isNull()))
                .thenReturn(true);
        when(controlador.generarPdfPedidoConResultado(7))
                .thenReturn(ResultadoSalidaTicket.visor("TEST", "visor"));
        ResultadoHolder captura = nuevaCaptura();

        new FinalizarPedidoSwingWorker(controlador, 7,
                (String) null, null, "EFECTIVO", new BigDecimal("3650.00"), null,
                resultado -> {
                    captura.resultado.set(resultado);
                    captura.completado.countDown();
                },
                (throwable, confirmadoEnBd) -> {
                    captura.error.set(throwable);
                    captura.fallido.countDown();
                }).execute();

        assertThat(captura.completado.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(captura.resultado.get().finalizado()).isTrue();
        verify(controlador).finalizarPedidoConCliente(7, "Consumidor Final", "V-00000000", "EFECTIVO",
                new BigDecimal("3650.00"), null);
    }

    @Test
    void falloDePdfPosteriorAConfirmacionNoRevierteLaVenta() throws Exception {
        PedidosControlador controlador = Mockito.mock(PedidosControlador.class);
        when(controlador.finalizarPedidoConCliente(eq(7), eq("Ana"), eq("V-1"), eq("EFECTIVO"), isNull(), isNull()))
                .thenReturn(true);
        when(controlador.generarPdfPedidoConResultado(7))
                .thenThrow(new RuntimeException("sin papel (fake)"));
        ResultadoHolder captura = nuevaCaptura();

        captura.worker(controlador, 7, "Ana", "V-1", "EFECTIVO", null).execute();

        assertThat(captura.completado.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(captura.resultado.get().finalizado()).isTrue();
        assertThat(captura.resultado.get().salidaTicket().estado())
                .isEqualTo(ResultadoSalidaTicket.EstadoSalida.FALLO);
        assertThat(captura.resultado.get().impresoDirecto()).isFalse();
        assertThat(captura.fallido.getCount()).isEqualTo(1);
    }

    @Test
    void finalizarQueRetornaFalsoCompletaConFinalizadoFalse() throws Exception {
        PedidosControlador controlador = Mockito.mock(PedidosControlador.class);
        when(controlador.finalizarPedidoConCliente(eq(7), eq("Ana"), eq("V-1"), eq("EFECTIVO"), isNull(), isNull()))
                .thenReturn(false);
        ResultadoHolder captura = nuevaCaptura();

        captura.worker(controlador, 7, "Ana", "V-1", "EFECTIVO", null).execute();

        assertThat(captura.completado.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(captura.resultado.get().finalizado()).isFalse();
        verify(controlador, never()).generarPdfPedidoConResultado(7);
    }

    @Test
    void excepcionAlFinalizarVaAFallarSinConfirmacion() throws Exception {
        PedidosControlador controlador = Mockito.mock(PedidosControlador.class);
        RuntimeException boom = new RuntimeException("BD caída (fake)");
        when(controlador.finalizarPedidoConCliente(eq(7), eq("Ana"), eq("V-1"), eq("EFECTIVO"), isNull(), isNull()))
                .thenThrow(boom);
        ResultadoHolder captura = nuevaCaptura();

        captura.worker(controlador, 7, "Ana", "V-1", "EFECTIVO", null).execute();

        assertThat(captura.fallido.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(captura.error.get()).isSameAs(boom);
        assertThat(captura.confirmado.get()).isFalse();
        assertThat(captura.completado.getCount()).isEqualTo(1);
    }

    @Test
    void cancelacionDuranteLaFinalizacionNotificaFalloNoConfirmado() throws Exception {
        PedidosControlador controlador = Mockito.mock(PedidosControlador.class);
        CountDownLatch entroABd = new CountDownLatch(1);
        CountDownLatch liberar = new CountDownLatch(1);
        when(controlador.finalizarPedidoConCliente(eq(7), eq("Ana"), eq("V-1"), eq("EFECTIVO"), isNull(), isNull()))
                .thenAnswer(invocation -> {
                    entroABd.countDown();
                    try {
                        liberar.await(10, TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        throw new RuntimeException(e);
                    }
                    return true;
                });
        ResultadoHolder captura = nuevaCaptura();
        FinalizarPedidoSwingWorker worker = captura.worker(controlador, 7, "Ana", "V-1", "EFECTIVO", null);
        worker.execute();
        assertThat(entroABd.await(5, TimeUnit.SECONDS)).isTrue();

        assertThat(worker.cancel(true)).isTrue();
        assertThat(captura.fallido.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(captura.error.get()).isInstanceOf(CancellationException.class);
        assertThat(captura.confirmado.get()).isFalse();
    }

    @Test
    void constructorExigeControladorIdYCallbacks() {
        PedidosControlador controlador = Mockito.mock(PedidosControlador.class);
        assertThatThrownBy(() -> new FinalizarPedidoSwingWorker(null, 7, resultado -> { }, (error, confirmado) -> { }))
                .isInstanceOf(ErrorAplicacionException.class);
        assertThatThrownBy(() -> new FinalizarPedidoSwingWorker(controlador, 0, resultado -> { }, (error, confirmado) -> { }))
                .isInstanceOf(ErrorAplicacionException.class);
        assertThatThrownBy(() -> new FinalizarPedidoSwingWorker(controlador, 7, null, (error, confirmado) -> { }))
                .isInstanceOf(ErrorAplicacionException.class);
        assertThatThrownBy(() -> new FinalizarPedidoSwingWorker(controlador, 7, resultado -> { }, null))
                .isInstanceOf(ErrorAplicacionException.class);
    }
}
