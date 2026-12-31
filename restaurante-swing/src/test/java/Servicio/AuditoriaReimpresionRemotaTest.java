package Servicio;

import Controlador.PedidosControlador;
import Modelo.AuditoriaPedidosDao;
import Modelo.PedidosRepositorio;
import Modelo.Usuario;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/**
 * Evita el error "No se pudo generar el PDF: No se pudo registrar el evento de auditoría.
 * Acción cancelada por seguridad." en cliente remoto (sin driver MySQL) y en tablas utf8_spanish_ci.
 */
class AuditoriaReimpresionRemotaTest {

    @Test
    void reimpresionRemotaUsaRegistradorHttpSinTocarJdbcMySql() {
        Usuario admin = new Usuario(1, "Admin", "admin", "x", RolesSistema.ADMINISTRADOR);
        PoliticaAcceso politica = new PoliticaAcceso(admin);
        PedidosRepositorio repo = Mockito.mock(PedidosRepositorio.class);
        PedidoPdfServicio pdfSrv = Mockito.mock(PedidoPdfServicio.class);
        when(pdfSrv.reimprimirConResultado(42)).thenReturn(ResultadoSalidaTicket.visor("Visor", "pedido-42.pdf"));

        AtomicReference<String> capturado = new AtomicReference<>();
        ConsultaPedidosServicio consultas = new ConsultaPedidosServicio(
                repo, politica, null,
                (id, accion, motivo, usr) -> {
                    capturado.set(id + "|" + accion + "|" + motivo + "|" + usr);
                    return true;
                });

        PedidosControlador ctrl = new PedidosControlador(
                new PedidoServicio(repo, politica), pdfSrv, politica, consultas);

        ResultadoSalidaTicket res = ctrl.reimprimirPdfPedidoConResultado(42, "Copia para el cliente", "Admin");
        assertThat(res.estado()).isEqualTo(ResultadoSalidaTicket.EstadoSalida.ABIERTO_EN_VISOR);
        assertThat(capturado.get()).isEqualTo("42|REIMPRESION|Copia para el cliente [ABIERTO_EN_VISOR]|Admin");
    }

    @Test
    void auditoriaPedidosDaoSanitizaEmojisYRecortaLimitesDeColumnasUtf8() {
        String conEmoji = "🧾 Copia para cliente 👍 " + "X".repeat(300);
        String limpio = AuditoriaPedidosDao.sanitizarYTruncar(conEmoji, 255);
        assertThat(limpio.length()).isEqualTo(255);
        assertThat(limpio).doesNotContain("🧾").doesNotContain("👍");
        assertThat(limpio).startsWith("Copia para cliente");

        assertThat(AuditoriaPedidosDao.sanitizarYTruncar("A".repeat(80), 50)).hasSize(50);
        assertThat(AuditoriaPedidosDao.sanitizarYTruncar("👤 Admin 🌟", 100)).isEqualTo("Admin");
    }
}
