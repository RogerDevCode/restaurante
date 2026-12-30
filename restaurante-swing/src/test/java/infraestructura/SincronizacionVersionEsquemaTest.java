package infraestructura;

import Servicio.ServicioRespaldoBaseDatos;
import com.restaurante.shared.config.VersionSistema;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Guardas de sincronización entre el contrato compartido de versión de esquema,
 * el migrador monolítico y la lista blanca de respaldo de tablas de negocio.
 */
class SincronizacionVersionEsquemaTest {

    @Test
    void migradorMonoliticoUsaMismaVersionQueVersionSistema() {
        assertThat(MigradorEsquemaJdbc.versionEsquemaActual())
                .isEqualTo(VersionSistema.VERSION_ESQUEMA_BD);
    }

    @Test
    void respaldoIncluyeTablasDeVariantesInventarioYLedger() {
        assertThat(ServicioRespaldoBaseDatos.TABLAS_PERMITIDAS_RESPALDO)
                .contains(
                        "inventario_movimientos",
                        "plato_grupo_variantes",
                        "plato_variante_opcion",
                        "ledger_fiscal",
                        "ledger_fiscal_ancla"
                );
    }
}
