package com.restaurante.backend.pedidos;

import com.restaurante.shared.dto.ResultadoComandaDto;
import com.restaurante.shared.dto.SolicitudComandaDto;
import com.restaurante.shared.dto.PedidoDto;

import java.util.List;

/** Puerto para registrar una comanda incremental y su actualización de cuenta de mesa. */
public interface RepositorioPedidosBackend {
    List<PedidoDto> listarPendientes(Integer idSala);
    PedidoDto obtenerPendiente(int idPedido);
    ResultadoComandaDto registrarComanda(SolicitudComandaDto solicitud, String claveIdempotencia, String actor,
            Integer idMesonero);
}
