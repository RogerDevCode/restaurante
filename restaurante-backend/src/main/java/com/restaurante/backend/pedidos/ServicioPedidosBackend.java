package com.restaurante.backend.pedidos;

import com.restaurante.shared.dto.ResultadoComandaDto;
import com.restaurante.shared.dto.SolicitudComandaDto;
import com.restaurante.shared.dto.PedidoDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;

import java.util.Objects;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.UUID;

/** Reglas de aplicación para el ingreso idempotente de comandas desde clientes remotos. */
public final class ServicioPedidosBackend {
    private static final Logger LOGGER = Logger.getLogger(ServicioPedidosBackend.class.getName());
    private final RepositorioPedidosBackend repositorio;
    private final DespachadorImpresionComanda impresor;

    public ServicioPedidosBackend(RepositorioPedidosBackend repositorio) {
        this(repositorio, (solicitud, resultado, actor) -> { });
    }

    public ServicioPedidosBackend(RepositorioPedidosBackend repositorio, DespachadorImpresionComanda impresor) {
        this.repositorio = Objects.requireNonNull(repositorio, "repositorio es obligatorio");
        this.impresor = Objects.requireNonNull(impresor, "impresor es obligatorio");
    }

    public ResultadoComandaDto registrarComanda(SolicitudComandaDto solicitud, String claveIdempotencia, String actor) {
        return registrarComanda(solicitud, claveIdempotencia, actor, null);
    }

    public ResultadoComandaDto registrarComanda(SolicitudComandaDto solicitud, String claveIdempotencia,
            String actor, Integer idMesonero) {
        Objects.requireNonNull(solicitud, "solicitud es obligatoria");
        if (solicitud.versionEsperada() == null) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                    "versionEsperada es obligatoria para registrar cambios sin sobrescribir una cuenta reciente.");
        }
        if (actor == null || actor.isBlank()) {
            throw new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO, "La sesión no identifica al usuario.");
        }
        UUID clave;
        try {
            clave = UUID.fromString(claveIdempotencia == null ? "" : claveIdempotencia.trim());
        } catch (IllegalArgumentException ex) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                    "La cabecera Idempotency-Key debe contener un UUID válido.");
        }
        String actorLimpio = actor.trim();
        ResultadoComandaDto resultado = repositorio.registrarComanda(solicitud, clave.toString(), actorLimpio, idMesonero);
        if (!resultado.repetida()) {
            try {
                impresor.despachar(solicitud, resultado, actorLimpio);
            } catch (RuntimeException ex) {
                LOGGER.log(Level.SEVERE, "La comanda se guardó, pero falló su despacho de impresión", ex);
            }
        }
        return resultado;
    }

    public List<PedidoDto> listarPendientes(Integer idSala) {
        if (idSala != null && idSala <= 0) throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "La sala debe ser válida.");
        return repositorio.listarPendientes(idSala);
    }

    public PedidoDto obtenerPendiente(int idPedido) {
        if (idPedido <= 0) throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El pedido debe ser válido.");
        return repositorio.obtenerPendiente(idPedido);
    }

    /** Devuelve la versión que un cliente debe enviar al mutar una mesa; 0 significa mesa libre. */
    public int versionMesa(int idSala, int numeroMesa) {
        if (idSala <= 0 || numeroMesa <= 0) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "La sala y la mesa deben ser válidas.");
        }
        return repositorio.listarPendientes(idSala).stream()
                .filter(p -> p.numeroMesa() == numeroMesa)
                .mapToInt(PedidoDto::version)
                .findFirst().orElse(0);
    }
}
