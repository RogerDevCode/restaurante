package Servicio;

import Modelo.AutenticacionRepositorio;
import Modelo.ErrorAplicacionException;
import Modelo.Usuario;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AutorizadorSupervisorLocalTest {

    private AutenticacionServicio authServicio;
    private AutorizadorSupervisorLocal autorizador;

    @BeforeEach
    void setUp() {
        AutenticacionServicio.resetearBloqueosParaPruebas();
        AutenticacionRepositorio repoAuth = new AutenticacionRepositorio() {
            @Override
            public Optional<Usuario> autenticar(String correo, String pass) {
                if ("admin@rest.local".equalsIgnoreCase(correo) && "adminPass!".equals(pass)) {
                    Usuario u = new Usuario(1, "Carlos Admin", "admin@rest.local", "", RolesSistema.ADMINISTRADOR);
                    u.setActivo(true);
                    return Optional.of(u);
                }
                if ("cajero@rest.local".equalsIgnoreCase(correo) && "cajeroPass!".equals(pass)) {
                    Usuario u = new Usuario(2, "Pedro Cajero", "cajero@rest.local", "", RolesSistema.CAJERO);
                    u.setActivo(true);
                    return Optional.of(u);
                }
                if ("inactivo@rest.local".equalsIgnoreCase(correo) && "pass!".equals(pass)) {
                    Usuario u = new Usuario(3, "Admin Inactivo", "inactivo@rest.local", "", RolesSistema.ADMINISTRADOR);
                    u.setActivo(false);
                    return Optional.of(u);
                }
                return Optional.empty();
            }
        };
        authServicio = new AutenticacionServicio(repoAuth);
        autorizador = new AutorizadorSupervisorLocal(authServicio, rol -> {
            if (RolesSistema.ADMINISTRADOR.equals(rol)) {
                return Set.of(PoliticaAcceso.Accion.values());
            }
            return Set.of(PoliticaAcceso.Accion.COBRAR_PEDIDOS);
        });
    }

    @Test
    void autorizaAdministradorYBorraArrayDeClave() {
        char[] clave = "adminPass!".toCharArray();
        AutorizacionSupervisorContexto ctx = autorizador.autorizar(
                PoliticaAcceso.Accion.RETIRAR_ITEMS_ENVIADOS, 104,
                "admin@rest.local", clave, "Cliente se arrepintió");

        assertThat(ctx.supervisorId()).isEqualTo(1);
        assertThat(ctx.supervisorNombre()).isEqualTo("Carlos Admin");
        assertThat(ctx.motivo()).isEqualTo("Cliente se arrepintió");
        assertThat(ctx.esAutorizacionDirecta()).isFalse();
        assertThat(clave).containsOnly('\0');
    }

    @Test
    void rechazaSinPermisoInactivoClaveErroneaYAccionNoSupervisableYComparteBloqueo() {
        char[] claveCajero = "cajeroPass!".toCharArray();
        assertThatThrownBy(() -> autorizador.autorizar(
                PoliticaAcceso.Accion.ANULAR_FACTURA_COBRADA, 104,
                "cajero@rest.local", claveCajero, "Error"))
                .isInstanceOf(ErrorAplicacionException.class);
        assertThat(claveCajero).containsOnly('\0');

        char[] claveAdmin = "adminPass!".toCharArray();
        assertThatThrownBy(() -> autorizador.autorizar(
                PoliticaAcceso.Accion.GESTIONAR_USUARIOS, 104,
                "admin@rest.local", claveAdmin, "No supervisable"))
                .isInstanceOf(ErrorAplicacionException.class);
        assertThat(claveAdmin).containsOnly('\0');

        char[] claveInactivo = "pass!".toCharArray();
        assertThatThrownBy(() -> autorizador.autorizar(
                PoliticaAcceso.Accion.RETIRAR_ITEMS_ENVIADOS, 104,
                "inactivo@rest.local", claveInactivo, "Motivo"))
                .isInstanceOf(ErrorAplicacionException.class);
        assertThat(claveInactivo).containsOnly('\0');

        // 5 intentos fallidos comparten el contador de AutenticacionServicio y bloquean al 6to
        for (int i = 0; i < AutenticacionServicio.MAX_INTENTOS_FALLIDOS; i++) {
            char[] mala = "mala".toCharArray();
            assertThatThrownBy(() -> autorizador.autorizar(
                    PoliticaAcceso.Accion.RETIRAR_ITEMS_ENVIADOS, 104,
                    "admin@rest.local", mala, "Motivo"))
                    .isInstanceOf(ErrorAplicacionException.class);
            assertThat(mala).containsOnly('\0');
        }
        assertThat(authServicio.estaBloqueado("admin@rest.local")).isTrue();
    }
}
