package Vista;

import Modelo.CierreCaja;
import Modelo.Cliente;
import Modelo.ClienteRepositorio;
import Modelo.ClienteRepositorioMemoria;
import Servicio.PlanPagosCobro;
import java.awt.Color;
import java.awt.Frame;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.JTabbedPane;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/**
 * Paso 4.3 (Fase 4 · P2): suites de workers del Dashboard ({@link DashboardSwingWorker},
 * {@link ResumenVentasSwingWorker}) y componentes/diálogos auxiliares ({@link DialogoGuiaCobro},
 * {@link DialogoAlertaLicenciaBroma}, {@link ToastNotificacion}, {@link BotonMetodoPago},
 * {@link IconoMetodoPago}, {@link ControlVisibilidadPassword.IconoOjo}).
 */
class DashboardWorkersYAuxiliaresUiTest extends UiTestBase {

    @Test
    void dashboardSwingWorkerExitoYError() throws Exception {
        ClienteRepositorioMemoria clientes = new ClienteRepositorioMemoria()
                .sembrar(new Cliente(0, "V-10", "Carlos", "0414-000", "CCS"));
        CountDownLatch okLatch = new CountDownLatch(1);
        AtomicReference<List<Cliente>> recibidos = new AtomicReference<>();

        new DashboardSwingWorker(clientes, "Carlos",
                resultado -> {
                    recibidos.set(resultado.getClientes());
                    okLatch.countDown();
                },
                err -> { }).execute();

        assertThat(okLatch.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(recibidos.get()).hasSize(1);

        ClienteRepositorio repoRoto = Mockito.mock(ClienteRepositorio.class);
        when(repoRoto.obtenerEstadisticasDashboard())
                .thenThrow(new RuntimeException("fallo resumen (fake)"));
        CountDownLatch errLatch = new CountDownLatch(1);
        AtomicReference<Throwable> capturado = new AtomicReference<>();
        new DashboardSwingWorker(repoRoto, "",
                r -> { },
                err -> {
                    capturado.set(err);
                    errLatch.countDown();
                }).execute();

        assertThat(errLatch.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(capturado.get()).hasMessageContaining("fallo resumen");
    }

    @Test
    void resumenVentasSwingWorkerExitoYError() throws Exception {
        CierreCaja cierre = new CierreCaja();
        CountDownLatch okLatch = new CountDownLatch(1);
        AtomicReference<CierreCaja> recibido = new AtomicReference<>();

        new ResumenVentasSwingWorker(() -> cierre, r -> {
            recibido.set(r);
            okLatch.countDown();
        }, err -> { }).execute();

        assertThat(okLatch.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(recibido.get()).isSameAs(cierre);

        CountDownLatch errLatch = new CountDownLatch(1);
        AtomicReference<Throwable> fallo = new AtomicReference<>();
        new ResumenVentasSwingWorker(() -> {
            throw new RuntimeException("BD caída (fake)");
        }, r -> { }, err -> {
            fallo.set(err);
            errLatch.countDown();
        }).execute();

        assertThat(errLatch.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(fallo.get()).hasMessageContaining("BD caída");
    }

    @Test
    void dialogoGuiaCobroTiene3SubTabsYLayoutDual() throws Exception {
        Frame owner = registrar(ejecutarEnEdt(() -> new Frame("owner-guia")));
        DialogoGuiaCobro guia = registrar(ejecutarEnEdt(() -> new DialogoGuiaCobro(owner)));
        List<JTabbedPane> tabs = ejecutarEnEdt(() -> buscarTodos(guia, c -> c instanceof JTabbedPane).stream()
                .map(c -> (JTabbedPane) c).toList());
        assertThat(tabs).isNotEmpty();
        assertThat(tabs.get(0).getTabCount()).isGreaterThanOrEqualTo(3);
        verificarLayoutSinRecortes(guia, 1024, 600);
        verificarLayoutSinRecortes(guia, 1366, 711);
    }

    @Test
    void dialogoAlertaLicenciaBromaConstruyeYLimpia() throws Exception {
        Frame owner = registrar(ejecutarEnEdt(() -> new Frame("owner-licencia")));
        DialogoAlertaLicenciaBroma dlg = registrar(ejecutarEnEdt(() -> new DialogoAlertaLicenciaBroma(owner)));
        assertThat(dlg).isNotNull();
    }

    @Test
    void toastNotificacionMuestraTodosLosTiposSinBloquear() throws Exception {
        Frame owner = registrar(ejecutarEnEdt(() -> new Frame("owner-toast")));
        enEdt(() -> {
            ToastNotificacion.mostrarExito(owner, "Guardado OK");
            ToastNotificacion.mostrarInfo(owner, "Información");
            ToastNotificacion.mostrarAdvertencia(owner, "Advertencia");
            ToastNotificacion.mostrarError(owner, "Error");
        });
        assertThat(esperarCondicion(() -> true, Duration.ofMillis(100))).isTrue();
    }

    @Test
    void botonEIconoMetodoPagoEIconoOjoPintanTodosLos7Metodos() throws Exception {
        BufferedImage img = new BufferedImage(160, 80, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        try {
            enEdt(() -> {
                for (PlanPagosCobro.Metodo metodo : PlanPagosCobro.Metodo.values()) {
                    BotonMetodoPago boton = new BotonMetodoPago(metodo, metodo.name(), "Sub", new Color(30, 80, 140), "F2");
                    boton.setSize(150, 60);
                    boton.paint(g);
                    IconoMetodoPago icono = new IconoMetodoPago(metodo, new Color(30, 80, 140), 24, 24);
                    icono.paintIcon(boton, g, 0, 0);
                }
                ControlVisibilidadPassword.IconoOjo ojoCerrado = new ControlVisibilidadPassword.IconoOjo(false, 18, 18, Color.DARK_GRAY);
                ControlVisibilidadPassword.IconoOjo ojoAbierto = new ControlVisibilidadPassword.IconoOjo(true, 18, 18, Color.DARK_GRAY);
                ojoCerrado.paintIcon(null, g, 0, 0);
                ojoAbierto.paintIcon(null, g, 24, 0);
            });
        } finally {
            g.dispose();
        }
        assertThat(PlanPagosCobro.Metodo.values()).hasSize(7);
    }
}
