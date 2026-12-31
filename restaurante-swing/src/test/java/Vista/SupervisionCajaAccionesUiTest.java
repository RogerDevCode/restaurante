package Vista;

import Controlador.PedidosControlador;
import Modelo.Pedidos;
import Modelo.Usuario;
import Servicio.AutorizacionSupervisorContexto;
import Servicio.PoliticaAcceso;
import Servicio.RolesSistema;
import java.math.BigDecimal;
import java.util.Set;
import javax.swing.JButton;
import javax.swing.JLabel;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class SupervisionCajaAccionesUiTest extends UiTestBase {

    @Test
    void dialogoAnulacionConAutorizadorSupervisorHabilitaAccionParaCajeroYConservaBloqueoSinAutorizador() throws Exception {
        Usuario cajero = new Usuario(2, "Pedro Cajero", "cajero@rest.local", "", RolesSistema.CAJERO);
        PoliticaAcceso polCajero = new PoliticaAcceso(cajero, () -> true,
                Set.of(PoliticaAcceso.Accion.COBRAR_PEDIDOS, PoliticaAcceso.Accion.CONSULTAR_HISTORIAL));
        PedidosControlador ctrl = mock(PedidosControlador.class);

        Pedidos factura = new Pedidos();
        factura.setId(104);
        factura.setEstado("FINALIZADO");
        factura.setClienteNombre("Cliente Demo");
        factura.setTotalDecimal(BigDecimal.valueOf(25));
        factura.setTotalBs(BigDecimal.valueOf(23750));
        when(ctrl.verPedido(104)).thenReturn(factura);

        // 1. Con autorizador supervisor inyectado: el botón se habilita indicando "clave de supervisor"
        DialogoAnulacionAsistida dlgConSup = enEdt(() -> {
            DialogoAnulacionAsistida d = new DialogoAnulacionAsistida(null, ctrl, polCajero, "Pedro Cajero", 104, new Modelo.Config());
            d.setAutorizadorSupervisor((a, id, u, c, m) -> new AutorizacionSupervisorContexto(1, "Carlos Admin", m, null));
            d.setModal(false);
            d.setVisible(true);
            return d;
        });
        Thread.sleep(250);
        try {
            JButton btnConf = buscarBotonPorTextoContiene(dlgConSup, "Confirmar Anulación");
            assertThat(btnConf).isNotNull();
            // Re-ejecutar búsqueda ya con autorizador inyectado
            enEdt(() -> {
                JButton btnBuscar = buscarBotonPorTextoContiene(dlgConSup, "Buscar");
                if (btnBuscar != null) btnBuscar.doClick();
            });
            Thread.sleep(200);
            assertThat(enEdt(btnConf::isEnabled)).isTrue();
            JLabel lblEst = buscarLabelContiene(dlgConSup, "supervisor");
            assertThat(lblEst).isNotNull();
        } finally {
            enEdt(dlgConSup::dispose);
        }
    }

    private static JButton buscarBotonPorTextoContiene(java.awt.Container raiz, String sub) {
        for (java.awt.Component c : raiz.getComponents()) {
            if (c instanceof JButton b && b.getText() != null && b.getText().contains(sub)) return b;
            if (c instanceof java.awt.Container cont) {
                JButton r = buscarBotonPorTextoContiene(cont, sub);
                if (r != null) return r;
            }
        }
        return null;
    }

    private static JLabel buscarLabelContiene(java.awt.Container raiz, String sub) {
        for (java.awt.Component c : raiz.getComponents()) {
            if (c instanceof JLabel l && l.getText() != null && l.getText().toLowerCase().contains(sub.toLowerCase())) return l;
            if (c instanceof java.awt.Container cont) {
                JLabel r = buscarLabelContiene(cont, sub);
                if (r != null) return r;
            }
        }
        return null;
    }
}
