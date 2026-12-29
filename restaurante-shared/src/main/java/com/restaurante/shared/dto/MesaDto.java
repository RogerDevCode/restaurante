package com.restaurante.shared.dto;

import com.restaurante.shared.catalogo.AlertaRotacionMesa;
import java.util.List;

/** Representación de una mesa o puesto de barra devuelta por {@code /api/v1/mesas}. */
public record MesaDto(
        int idSala,
        String nombreSala,
        String prefijoSala,
        int numMesa,
        String codigoMesa,
        String tipoSala,
        boolean esBarra,
        boolean ocupada,
        Integer idPedidoPendiente,
        String mesoneroNombre,
        Integer idPedidoUnidaA,
        Integer idSalaUnidaA,
        Integer numMesaUnidaA,
        boolean porLimpiar,
        String aliasGrupo,
        List<String> mesasAnexas,
        Integer minutosActiva,
        Integer minutosPreFactura,
        AlertaRotacionMesa alertaRotacion
) {
    public MesaDto {
        aliasGrupo = aliasGrupo == null ? "" : aliasGrupo.trim();
        mesasAnexas = mesasAnexas == null ? List.of() : List.copyOf(mesasAnexas);
        alertaRotacion = alertaRotacion == null ? AlertaRotacionMesa.NONE : alertaRotacion;
    }

    public MesaDto(
            int idSala,
            String nombreSala,
            String prefijoSala,
            int numMesa,
            String codigoMesa,
            String tipoSala,
            boolean esBarra,
            boolean ocupada,
            Integer idPedidoPendiente,
            String mesoneroNombre) {
        this(idSala, nombreSala, prefijoSala, numMesa, codigoMesa, tipoSala, esBarra,
                ocupada, idPedidoPendiente, mesoneroNombre, null, null, null,
                false, "", List.of(), null, null, AlertaRotacionMesa.NONE);
    }

    public MesaDto(
            int idSala,
            String nombreSala,
            String prefijoSala,
            int numMesa,
            String codigoMesa,
            String tipoSala,
            boolean esBarra,
            boolean ocupada,
            Integer idPedidoPendiente,
            String mesoneroNombre,
            Integer idPedidoUnidaA,
            Integer idSalaUnidaA,
            Integer numMesaUnidaA) {
        this(idSala, nombreSala, prefijoSala, numMesa, codigoMesa, tipoSala, esBarra,
                ocupada, idPedidoPendiente, mesoneroNombre, idPedidoUnidaA, idSalaUnidaA, numMesaUnidaA,
                false, "", List.of(), null, null, AlertaRotacionMesa.NONE);
    }

    public boolean esMesaUnidaSecundaria() {
        return idPedidoUnidaA != null && idPedidoUnidaA > 0;
    }
}
