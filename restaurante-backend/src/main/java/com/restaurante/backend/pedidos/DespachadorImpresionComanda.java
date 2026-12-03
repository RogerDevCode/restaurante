package com.restaurante.backend.pedidos;

import com.restaurante.shared.dto.ResultadoComandaDto;
import com.restaurante.shared.dto.SolicitudComandaDto;

/** Despacha una marcha ya confirmada por base de datos. */
public interface DespachadorImpresionComanda {
    void despachar(SolicitudComandaDto solicitud, ResultadoComandaDto resultado, String actor);
}
