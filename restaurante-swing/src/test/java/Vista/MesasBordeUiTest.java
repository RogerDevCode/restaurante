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
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import javax.swing.JButton;
import javax.swing.JPanel;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/**
 * Mapa grafico de mesas: cada rectangulo de mesa se dibuja con borde visible y
 * entre celdas existe una separacion minima (sin rectangulos pegados).
 */
class MesasBordeUiTest extends UiTestBase {

    @Test
    void mesasDibujadasConBordeYSeparacion() throws Exception {
        Sistema sistema = crearSistema();
        PanelMesasSwingWorker.DatosMesasSala datos =
                new PanelMesasSwingWorker.DatosMesasSala(Collections.emptyMap(), Collections.emptyMap());
        invocar(sistema, "mostrarPanelMesas",
                new Class<?>[]{int.class, String.class, int.class, PanelMesasSwingWorker.DatosMesasSala.class},
                new Object[]{1, "Principal", 3, datos});

        JPanel panel = campo(sistema, "PanelMesas", JPanel.class);
        assertThat(panel.getLayout()).isInstanceOf(java.awt.GridLayout.class);
        java.awt.GridLayout grilla = (java.awt.GridLayout) panel.getLayout();
        assertThat(grilla.getHgap()).as("separacion horizontal entre mesas").isGreaterThanOrEqualTo(6);
        assertThat(grilla.getVgap()).as("separacion vertical entre mesas").isGreaterThanOrEqualTo(6);

        JButton[] botones = ejecutarEnEdt(() -> {
            JButton[] salida = new JButton[panel.getComponentCount()];
            for (int i = 0; i < salida.length; i++) {
                salida[i] = (JButton) panel.getComponent(i);
            }
            return salida;
        });
        assertThat(botones).hasSize(3);
        for (JButton boton : botones) {
            assertThat(ejecutarEnEdt(boton::getBorder))
                    .as("la mesa '" + ejecutarEnEdt(boton::getText) + "' tiene borde")
                    .isNotNull();
            assertThat(ejecutarEnEdt(() -> boton.getBorder().getBorderInsets(boton).left))
                    .as("el borde de la mesa tiene grosor visible")
                    .isGreaterThanOrEqualTo(2);
        }
    }

    private void invocar(Object target, String metodo, Class<?>[] tipos, Object[] args) {
        try {
            Method m = target.getClass().getDeclaredMethod(metodo, tipos);
            m.setAccessible(true);
            m.invoke(target, args);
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

    private Sistema crearSistema() throws Exception {
        Usuario usuario = new Usuario(1, "Usuario Test", "test", "x", "Administrador");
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
}
