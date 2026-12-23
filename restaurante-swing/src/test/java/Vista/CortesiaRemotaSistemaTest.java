package Vista;

import Controlador.PedidosControlador;
import Controlador.PlatosControlador;
import Controlador.SalasControlador;
import Modelo.Pedidos;
import Modelo.Platos;
import Modelo.PlatosRepositorioMemoria;
import Modelo.Salas;
import Modelo.SalasRepositorioMemoria;
import Modelo.Usuario;
import Servicio.PlatosServicio;
import Servicio.PoliticaAcceso;
import Servicio.SalasServicio;
import com.restaurante.shared.dto.FacturaFiscalDto;
import com.restaurante.shared.dto.ResultadoCobroDto;
import com.restaurante.shared.dto.SolicitudCobroDto;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import javax.swing.JButton;
import javax.swing.JTextField;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Regresion: al aplicar cortesia en modo remoto (sin driver MySQL en el cliente Swing),
 * Sistema.aplicarCortesiaActual() debe usar cobrarFiscalRemoto() y no FinalizarPedidoSwingWorker JDBC.
 */
class CortesiaRemotaSistemaTest extends UiTestBase {

    @Test
    void cortesiaEnModoRemotoEnrutaPorCobrarFiscalRemotoYNoPorJdbc() throws Exception {
        Usuario usuario = new Usuario(1, "Admin Test", "admin", "x", "Administrador");
        PoliticaAcceso rbac = new PoliticaAcceso(usuario);

        SalasControlador salasCtrl = new SalasControlador(
                new SalasServicio(new SalasRepositorioMemoria().sembrar(new Salas(1, "Sala 1", 4)), rbac));
        PlatosControlador platosCtrl = new PlatosControlador(
                new PlatosServicio(new PlatosRepositorioMemoria()
                        .sembrar(new Platos(1, "Lomo Saltado", new BigDecimal("32.50"), LocalDate.now().toString())), rbac));
        PedidosControlador pedidosCtrl = Mockito.mock(PedidosControlador.class);
        when(pedidosCtrl.getPoliticaAcceso()).thenReturn(rbac);
        when(pedidosCtrl.soportaCobroFiscalRemoto()).thenReturn(true);
        when(pedidosCtrl.listarPedidos()).thenReturn(List.of());

        FacturaFiscalDto facturaMock = mock(FacturaFiscalDto.class);
        when(facturaMock.numeroFactura()).thenReturn("F-000123");
        ResultadoCobroDto resultadoMock = new ResultadoCobroDto(42, 4, false, facturaMock);
        when(pedidosCtrl.cobrarFiscalRemoto(eq(42), anyString(), any(SolicitudCobroDto.class)))
                .thenReturn(resultadoMock);

        Sistema sistema = ejecutarEnEdt(() -> new Sistema(usuario, salasCtrl, platosCtrl, pedidosCtrl));
        try {
        Pedidos ped = new Pedidos();
        ped.setId(42);
        ped.setVersionPrecio(3);
        ped.setSala("Sala 1");
        ped.setNum_mesa(3);
        campo(sistema, "ped", Pedidos.class);
        asignar(sistema, "ped", ped);
        JTextField txtId = campo(sistema, "txtIdPedido", JTextField.class);
        JTextField txtCliente = campo(sistema, "txtClienteNombreFac", JTextField.class);
        JButton btnCortesia = sistema.getBtnCortesiaPedido();
        long version = campo(sistema, "versionPedidoPantalla", Long.class);

        enEdt(() -> {
            txtId.setText("42");
            txtCliente.setText("Cliente Activo");
            btnCortesia.setEnabled(true);
            sistema.ejecutarCortesiaPedido(42, "Consumidor Final", "V-00000000",
                    "Consumo de la casa / Autorizado por Gerencia",
                    new BigDecimal("32955.00"), version, "3");
        });

        ArgumentCaptor<SolicitudCobroDto> captor = ArgumentCaptor.forClass(SolicitudCobroDto.class);
        verify(pedidosCtrl, timeout(5000)).cobrarFiscalRemoto(eq(42), anyString(), captor.capture());
        verify(pedidosCtrl, never()).finalizarPedidoConCliente(eq(42), anyString(), anyString(), anyString(), any());

        SolicitudCobroDto req = captor.getValue();
        assertThat(req.versionEsperada()).isEqualTo(3);
        assertThat(req.clienteNombre()).isEqualTo("Consumidor Final");
        assertThat(req.clienteDocumento()).isEqualTo("V-00000000");
        assertThat(req.motivoCortesia()).isEqualTo("Consumo de la casa / Autorizado por Gerencia");
        assertThat(req.pagos()).hasSize(1);
        assertThat(req.pagos().getFirst().metodo()).isEqualTo("CORTESIA");
        assertThat(req.pagos().getFirst().moneda()).isEqualTo("VES");
        assertThat(req.pagos().getFirst().montoAplicado()).isEqualByComparingTo("32955.00");
        assertThat(req.pagos().getFirst().montoRecibido()).isEqualByComparingTo("32955.00");
        assertThat(req.pagos().getFirst().cambioDevuelto()).isEqualByComparingTo("0.00");
        assertThat(esperarCondicion(() -> {
            try {
                return ejecutarEnEdt(txtCliente::getText).isEmpty();
            } catch (Exception e) {
                return false;
            }
        }, java.time.Duration.ofSeconds(5))).isTrue();
        } finally {
            enEdt(() -> {
                for (java.awt.Window w : java.awt.Window.getWindows()) {
                    if (w instanceof javax.swing.JDialog && w.isDisplayable()) w.dispose();
                }
                sistema.dispose();
            });
        }
    }

    @Test
    void cortesiaEnModoMonoliticoConservaFinalizarPedidoSwingWorker() throws Exception {
        Usuario usuario = new Usuario(1, "Admin Test", "admin", "x", "Administrador");
        PoliticaAcceso rbac = new PoliticaAcceso(usuario);

        SalasControlador salasCtrl = new SalasControlador(
                new SalasServicio(new SalasRepositorioMemoria().sembrar(new Salas(1, "Sala 1", 4)), rbac));
        PlatosControlador platosCtrl = new PlatosControlador(
                new PlatosServicio(new PlatosRepositorioMemoria()
                        .sembrar(new Platos(1, "Lomo Saltado", new BigDecimal("32.50"), LocalDate.now().toString())), rbac));
        PedidosControlador pedidosCtrl = Mockito.mock(PedidosControlador.class);
        when(pedidosCtrl.getPoliticaAcceso()).thenReturn(rbac);
        when(pedidosCtrl.soportaCobroFiscalRemoto()).thenReturn(false);
        when(pedidosCtrl.listarPedidos()).thenReturn(List.of());
        when(pedidosCtrl.finalizarPedidoConCliente(eq(42), anyString(), anyString(), eq("CORTESIA"), any()))
                .thenReturn(true);

        Sistema sistema = ejecutarEnEdt(() -> new Sistema(usuario, salasCtrl, platosCtrl, pedidosCtrl));
        try {
        JTextField txtId = campo(sistema, "txtIdPedido", JTextField.class);
        JTextField txtCliente = campo(sistema, "txtClienteNombreFac", JTextField.class);
        long version = campo(sistema, "versionPedidoPantalla", Long.class);

        enEdt(() -> {
            txtId.setText("42");
            txtCliente.setText("Cliente Activo");
            sistema.ejecutarCortesiaPedido(42, "Consumidor Final", "V-00000000",
                    "Autorizado", new BigDecimal("1000.00"), version, "3");
        });

        verify(pedidosCtrl, timeout(5000))
                .finalizarPedidoConCliente(eq(42), eq("Consumidor Final [Cortesía: Autorizado]"),
                        eq("V-00000000"), eq("CORTESIA"), any());
        verify(pedidosCtrl, never()).cobrarFiscalRemoto(eq(42), anyString(), any());
        assertThat(esperarCondicion(() -> {
            try {
                return ejecutarEnEdt(txtCliente::getText).isEmpty();
            } catch (Exception e) {
                return false;
            }
        }, java.time.Duration.ofSeconds(5))).isTrue();
        } finally {
            enEdt(() -> {
                for (java.awt.Window w : java.awt.Window.getWindows()) {
                    if (w instanceof javax.swing.JDialog && w.isDisplayable()) w.dispose();
                }
                sistema.dispose();
            });
        }
    }

    @org.junit.jupiter.api.AfterEach
    void cerrarDialogosHijos() throws Exception {
        enEdt(() -> {
            for (java.awt.Window w : java.awt.Window.getWindows()) {
                if (w instanceof javax.swing.JDialog && w.isDisplayable()) {
                    w.dispose();
                }
            }
        });
    }

    private <T> T campo(Object contenedor, String nombreCampo, Class<T> tipo) {
        try {
            Field campo = contenedor.getClass().getDeclaredField(nombreCampo);
            campo.setAccessible(true);
            return tipo.cast(campo.get(contenedor));
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("Sin campo " + nombreCampo, e);
        }
    }

    private void asignar(Object contenedor, String nombreCampo, Object valor) {
        try {
            Field campo = contenedor.getClass().getDeclaredField(nombreCampo);
            campo.setAccessible(true);
            campo.set(contenedor, valor);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("No se pudo asignar " + nombreCampo, e);
        }
    }
}
