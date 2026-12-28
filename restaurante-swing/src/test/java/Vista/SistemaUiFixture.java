package Vista;

import Controlador.CategoriaControlador;
import Controlador.FavoritoControlador;
import Controlador.PedidosControlador;
import Controlador.PlatosControlador;
import Controlador.SalasControlador;
import Modelo.Config;
import Modelo.PlatosRepositorioMemoria;
import Modelo.Salas;
import Modelo.SalasRepositorioMemoria;
import Modelo.Usuario;
import Servicio.PlatosServicio;
import Servicio.PoliticaAcceso;
import Servicio.SalasServicio;
import com.restaurante.swing.cliente.AdaptadorVariantesHttp;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.util.List;
import org.mockito.Mockito;

import static org.mockito.Mockito.when;

final class SistemaUiFixture {

    private SistemaUiFixture() {}

    static Sistema crearSistema(UiTestBase base) throws Exception {
        Usuario admin = new Usuario(1, "Admin", "admin", "x", "Administrador");
        PoliticaAcceso rbac = new PoliticaAcceso(admin);
        SalasRepositorioMemoria salasRepo = new SalasRepositorioMemoria().sembrar(new Salas(1, "Principal", 4));
        PlatosRepositorioMemoria platosRepo = new PlatosRepositorioMemoria()
                .sembrar(plato(1, "Churrasco", "15.00"), plato(2, "Malta", "2.50"));
        SalasControlador salasCtrl = new SalasControlador(new SalasServicio(salasRepo, rbac));
        PlatosControlador platosCtrl = new PlatosControlador(new PlatosServicio(platosRepo, rbac));
        PedidosControlador pedidosCtrl = Mockito.mock(PedidosControlador.class);
        when(pedidosCtrl.getPoliticaAcceso()).thenReturn(rbac);
        when(pedidosCtrl.listarPedidos()).thenReturn(List.of());
        CategoriaControlador catCtrl = Mockito.mock(CategoriaControlador.class);
        when(catCtrl.listar()).thenReturn(List.of());
        FavoritoControlador favCtrl = Mockito.mock(FavoritoControlador.class);
        AdaptadorVariantesHttp varHttp = Mockito.mock(AdaptadorVariantesHttp.class);
        return base.registrar(base.ejecutarEnEdt(() -> {
            Sistema sistema = new Sistema(admin, salasCtrl, platosCtrl, pedidosCtrl,
                    catCtrl, favCtrl, null, () -> true, null, null, null, varHttp);
            Config cfg = new Config();
            cfg.setTasaDolar(new BigDecimal("36.5000"));
            cfg.setIvaPorcentaje(new BigDecimal("16.00"));
            Field fConf = Sistema.class.getDeclaredField("conf");
            fConf.setAccessible(true);
            fConf.set(sistema, cfg);
            return sistema;
        }));
    }

    private static Modelo.Platos plato(int id, String nombre, String precio) {
        Modelo.Platos plato = new Modelo.Platos(id, nombre, new BigDecimal(precio), java.time.LocalDate.now().toString());
        plato.setMonedaBase("USD");
        plato.setPrecioUsd(new BigDecimal(precio));
        plato.setPrecioClasificado(true);
        plato.setAplicaIva(true);
        plato.setPrecioIncluyeIva(Boolean.TRUE);
        plato.setCategoriaVaACocina(true);
        return plato;
    }
}
