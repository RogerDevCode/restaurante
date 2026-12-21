package Vista;

import Controlador.PedidosControlador;
import Controlador.PlatosControlador;
import Controlador.SalasControlador;
import Modelo.Platos;
import Modelo.PlatosRepositorioMemoria;
import Modelo.Salas;
import Modelo.SalasRepositorioMemoria;
import Modelo.Usuario;
import Servicio.PlatosServicio;
import Servicio.PoliticaAcceso;
import Servicio.SalasServicio;
import java.math.BigDecimal;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.time.LocalDate;
import java.util.List;
import javax.swing.JTabbedPane;
import javax.swing.JTextField;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/**
 * Navegacion posterior al cobro: tras un cobro exitoso, la app vuelve a Inicio (pestaña
 * "Panel"), salvo cuando el cobro se lanzo desde el Historial, que permanece en el Historial.
 * Cubre el helper {@code volverAInicioTrasCobro()} y la regla pura {@code debeVolverAInicio}.
 */
class VolverInicioTrasCobroUiTest extends UiTestBase {

    @Test
    void volverAInicioTrasCobroSeleccionaPanelYLimpiaFicha() throws Exception {
        Sistema sistema = crearSistema("Administrador");
        JTabbedPane tabs = ejecutarEnEdt(sistema::getJTabbedPane1);
        JTextField txtCliente = campo(sistema, "txtClienteNombreFac", JTextField.class);
        JTextField txtDoc = campo(sistema, "txtClienteDocFac", JTextField.class);

        enEdt(() -> {
            tabs.setSelectedIndex(tabs.indexOfTab("Mesas"));
            txtCliente.setText("Ana Perez");
            txtDoc.setText("V-12345678");
        });

        invocar(sistema, "volverAInicioTrasCobro");

        int esperado = ejecutarEnEdt(() -> tabs.indexOfTab("Panel"));
        int obtenido = ejecutarEnEdt(tabs::getSelectedIndex);
        assertThat(obtenido)
                .as("tras cobrar se muestra Inicio (Panel)")
                .isEqualTo(esperado);
        String cliente = ejecutarEnEdt(txtCliente::getText);
        String documento = ejecutarEnEdt(txtDoc::getText);
        assertThat(cliente).as("cliente de facturacion limpiado").isEmpty();
        assertThat(documento).as("documento de facturacion limpiado").isEmpty();
    }

    @Test
    void navegaSoloTrasCobroExitosoYFueraDelHistorial() {
        assertThat(Sistema.debeVolverAInicio(true, Sistema.DestinoTrasCobro.INICIO))
                .as("cobro exitoso desde mesa/finalizar -> Inicio").isTrue();
        assertThat(Sistema.debeVolverAInicio(true, Sistema.DestinoTrasCobro.PERMANECER))
                .as("cobro exitoso desde Historial -> se queda").isFalse();
        assertThat(Sistema.debeVolverAInicio(false, Sistema.DestinoTrasCobro.INICIO))
                .as("cancelar sin cobrar -> sin navegacion").isFalse();
    }

    private Sistema crearSistema(String rol) throws Exception {
        Usuario usuario = new Usuario(1, "Usuario Test", "test", "x", rol);
        PoliticaAcceso rbac = new PoliticaAcceso(usuario);

        SalasRepositorioMemoria salasRepo = new SalasRepositorioMemoria()
                .sembrar(new Salas(1, "Principal", 4));
        PlatosRepositorioMemoria platosRepo = new PlatosRepositorioMemoria()
                .sembrar(new Platos(1, "Plato", new BigDecimal("10.00"), LocalDate.now().toString()));

        SalasControlador salasCtrl = new SalasControlador(new SalasServicio(salasRepo, rbac));
        PlatosControlador platosCtrl = new PlatosControlador(new PlatosServicio(platosRepo, rbac));
        PedidosControlador pedidosCtrl = Mockito.mock(PedidosControlador.class);
        when(pedidosCtrl.getPoliticaAcceso()).thenReturn(rbac);
        when(pedidosCtrl.soportaCobroFiscalRemoto()).thenReturn(false);
        when(pedidosCtrl.listarPedidos()).thenReturn(List.of());

        return registrar(ejecutarEnEdt(() -> new Sistema(usuario, salasCtrl, platosCtrl, pedidosCtrl)));
    }

    private void invocar(Object target, String metodo) {
        try {
            Method m = target.getClass().getDeclaredMethod(metodo);
            m.setAccessible(true);
            m.invoke(target);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("No se pudo invocar " + metodo, e);
        }
    }

    private <T> T campo(Object contenedor, String nombreCampo, Class<T> tipo) {
        try {
            Field campo = contenedor.getClass().getDeclaredField(nombreCampo);
            campo.setAccessible(true);
            return tipo.cast(campo.get(contenedor));
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("Sin campo " + nombreCampo + " en " + contenedor.getClass().getSimpleName(), e);
        }
    }
}
