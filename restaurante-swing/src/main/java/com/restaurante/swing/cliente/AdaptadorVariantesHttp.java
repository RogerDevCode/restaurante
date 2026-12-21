package com.restaurante.swing.cliente;

import Modelo.DataAccessException;
import Modelo.ErrorAplicacionException;
import com.restaurante.shared.dto.GrupoVarianteDto;
import com.restaurante.shared.dto.OpcionVarianteDto;
import com.restaurante.shared.dto.SolicitudGuardarGrupoVarianteDto;
import com.restaurante.shared.dto.SolicitudGuardarOpcionVarianteDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;

import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Adaptador HTTP remoto de variantes de plato para Swing.
 * Expone operaciones de lectura y escritura de grupos y opciones de variantes,
 * compartiendo cliente HTTP, bearer y traducción de errores.
 */
public final class AdaptadorVariantesHttp {

    private final ClienteHttpBackend cliente;
    private final Supplier<String> proveedorToken;

    public AdaptadorVariantesHttp(ClienteHttpBackend cliente, Supplier<String> proveedorToken) {
        this.cliente = Objects.requireNonNull(cliente, "cliente es obligatorio");
        this.proveedorToken = Objects.requireNonNull(proveedorToken, "proveedorToken es obligatorio");
    }

    public List<GrupoVarianteDto> listar(int idPlato) {
        try {
            return cliente.listarVariantesDePlato(requerirToken(), idPlato);
        } catch (ExcepcionApi ex) {
            throw traducirExcepcion(ex);
        }
    }

    public List<GrupoVarianteDto> listarTodas(int idPlato) {
        try {
            return cliente.listarTodasVariantesDePlato(requerirToken(), idPlato);
        } catch (ExcepcionApi ex) {
            throw traducirExcepcion(ex);
        }
    }

    public int guardarGrupo(SolicitudGuardarGrupoVarianteDto solicitud) {
        if (solicitud == null) {
            throw ErrorAplicacionException.validacion("La solicitud del grupo de variantes es obligatoria.");
        }
        try {
            GrupoVarianteDto dto = cliente.registrarGrupoVariante(requerirToken(), solicitud);
            return dto.id();
        } catch (ExcepcionApi ex) {
            throw traducirExcepcion(ex);
        }
    }

    public int modificarGrupo(SolicitudGuardarGrupoVarianteDto solicitud) {
        if (solicitud == null) {
            throw ErrorAplicacionException.validacion("La solicitud del grupo de variantes es obligatoria.");
        }
        if (solicitud.id() == null || solicitud.id() <= 0) {
            throw ErrorAplicacionException.validacion("El identificador del grupo de variantes es obligatorio para modificar.");
        }
        try {
            GrupoVarianteDto dto = cliente.modificarGrupoVariante(requerirToken(), solicitud.id(), solicitud);
            return dto.id();
        } catch (ExcepcionApi ex) {
            throw traducirExcepcion(ex);
        }
    }

    public void eliminarGrupo(int idGrupo) {
        if (idGrupo <= 0) {
            throw ErrorAplicacionException.validacion("El grupo de variantes debe ser válido para eliminarlo.");
        }
        try {
            cliente.eliminarGrupoVariante(requerirToken(), idGrupo);
        } catch (ExcepcionApi ex) {
            throw traducirExcepcion(ex);
        }
    }

    public int guardarOpcion(SolicitudGuardarOpcionVarianteDto solicitud) {
        if (solicitud == null) {
            throw ErrorAplicacionException.validacion("La solicitud de la opción de variante es obligatoria.");
        }
        try {
            OpcionVarianteDto dto = cliente.registrarOpcionVariante(requerirToken(), solicitud);
            return dto.id();
        } catch (ExcepcionApi ex) {
            throw traducirExcepcion(ex);
        }
    }

    public int modificarOpcion(SolicitudGuardarOpcionVarianteDto solicitud) {
        if (solicitud == null) {
            throw ErrorAplicacionException.validacion("La solicitud de la opción de variante es obligatoria.");
        }
        if (solicitud.id() == null || solicitud.id() <= 0) {
            throw ErrorAplicacionException.validacion("El identificador de la opción de variante es obligatorio para modificar.");
        }
        try {
            OpcionVarianteDto dto = cliente.modificarOpcionVariante(requerirToken(), solicitud.id(), solicitud);
            return dto.id();
        } catch (ExcepcionApi ex) {
            throw traducirExcepcion(ex);
        }
    }

    public void eliminarOpcion(int idOpcion) {
        if (idOpcion <= 0) {
            throw ErrorAplicacionException.validacion("La opción de variante debe ser válida para eliminarla.");
        }
        try {
            cliente.eliminarOpcionVariante(requerirToken(), idOpcion);
        } catch (ExcepcionApi ex) {
            throw traducirExcepcion(ex);
        }
    }

    private String requerirToken() {
        String token = proveedorToken.get();
        if (token == null || token.isBlank()) {
            throw new DataAccessException("No hay sesión activa con el servidor backend.",
                    new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO, "No hay sesión activa con el servidor backend."));
        }
        return token.trim();
    }

    private static ErrorAplicacionException traducirExcepcion(ExcepcionApi ex) {
        CodigoErrorApi cod = ex.getCodigo();
        if (cod == CodigoErrorApi.VALIDACION
                || cod == CodigoErrorApi.CONFLICTO
                || cod == CodigoErrorApi.NO_ENCONTRADO
                || cod == CodigoErrorApi.PROHIBIDO) {
            return ErrorAplicacionException.validacion(ex.getMessage());
        }
        return new DataAccessException(ex.getMessage(), ex);
    }
}
