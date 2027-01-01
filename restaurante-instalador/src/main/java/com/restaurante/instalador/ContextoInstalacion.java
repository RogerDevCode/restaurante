package com.restaurante.instalador;

import java.nio.file.Path;

public record ContextoInstalacion(
        EscenarioInstalacion escenario,
        ModoInstalacion modo,
        boolean respaldarYReiniciarBd,
        Path carpetaDestino,
        Path carpetaEscritorio,
        Path payloadZip,
        Path licenciaSeleccionada,
        String nombreRestaurante,
        String rif,
        String hostMysql,
        int puertoMysql,
        String baseDatosMysql,
        String usuarioMysql,
        String claveMysql
) {
}
