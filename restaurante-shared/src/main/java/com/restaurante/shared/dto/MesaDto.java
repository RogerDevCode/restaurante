package com.restaurante.shared.dto;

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
        Integer numMesaUnidaA
) {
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
                ocupada, idPedidoPendiente, mesoneroNombre, null, null, null);
    }

    public boolean esMesaUnidaSecundaria() {
        return idPedidoUnidaA != null && idPedidoUnidaA > 0;
    }
}
