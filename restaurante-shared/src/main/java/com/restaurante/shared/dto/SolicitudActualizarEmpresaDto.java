package com.restaurante.shared.dto;

import com.restaurante.shared.config.CatalogoConfiguracionOperativa;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import com.restaurante.shared.finanzas.CalculadoraMonetariaPedido;
import com.restaurante.shared.seguridad.SoporteCifradoLicencia;

import java.math.BigDecimal;

/**
 * Solicitud para actualizar la configuración general de empresa vía {@code PUT /api/v1/empresa}.
 * Excluye intencionalmente la tasa oficial de cambio, cuyo recálculo atómico pertenece a {@code /api/v1/tasa-cambio}.
 */
public record SolicitudActualizarEmpresaDto(
        int id,
        String rif,
        String nombre,
        String telefono,
        String direccion,
        String mensaje,
        BigDecimal ivaPorcentaje,
        String logoPath,
        String clienteDefaultNombre,
        String clienteDefaultDocumento,
        int mesesRetencionPedidos,
        boolean imprimirLogoTicket,
        String impresoraTickets,
        String modoSalidaTickets,
        String modoAtencion
) {
    private static final int MAX_RIF = 30;
    private static final int MAX_NOMBRE = 80;
    private static final int MAX_TELEFONO = 40;
    private static final int MAX_DIRECCION = 500;
    private static final int MAX_MENSAJE = 255;
    private static final int MAX_LOGO = 255;
    private static final int MAX_CLIENTE_NOMBRE = 150;
    private static final int MAX_CLIENTE_DOC = 30;
    private static final int MAX_IMPRESORA = 150;

    public SolicitudActualizarEmpresaDto {
        id = Math.max(0, id);
        rif = textoObligatorio(rif, MAX_RIF, "rif");
        nombre = textoObligatorio(nombre, MAX_NOMBRE, "nombre");
        telefono = textoObligatorio(telefono, MAX_TELEFONO, "telefono");
        direccion = textoObligatorio(direccion, MAX_DIRECCION, "direccion");
        mensaje = textoOpcional(mensaje, MAX_MENSAJE, "", "mensaje");
        ivaPorcentaje = CalculadoraMonetariaPedido.validarIva(ivaPorcentaje);
        logoPath = (logoPath == null || logoPath.isBlank())
                ? null
                : textoOpcional(logoPath, MAX_LOGO, null, "logoPath");
        clienteDefaultNombre = (clienteDefaultNombre == null || clienteDefaultNombre.isBlank())
                ? "Consumidor Final"
                : textoOpcional(clienteDefaultNombre, MAX_CLIENTE_NOMBRE, "Consumidor Final", "clienteDefaultNombre");
        clienteDefaultDocumento = (clienteDefaultDocumento == null || clienteDefaultDocumento.isBlank())
                ? "V-00000000"
                : textoOpcional(clienteDefaultDocumento, MAX_CLIENTE_DOC, "V-00000000", "clienteDefaultDocumento");
        mesesRetencionPedidos = CatalogoConfiguracionOperativa.validarMesesRetencion(mesesRetencionPedidos);
        impresoraTickets = (impresoraTickets == null || impresoraTickets.isBlank())
                ? "DEFAULT"
                : textoOpcional(impresoraTickets, MAX_IMPRESORA, "DEFAULT", "impresoraTickets");
        modoSalidaTickets = CatalogoConfiguracionOperativa.normalizarModoSalida(modoSalidaTickets, true);
        modoAtencion = CatalogoConfiguracionOperativa.normalizarModoAtencion(modoAtencion, true);
    }

    private static String textoObligatorio(String valor, int maxLen, String campo) {
        if (valor == null || valor.isBlank()) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El campo '" + campo + "' es obligatorio.");
        }
        String limpio = valor.trim();
        if (SoporteCifradoLicencia.contieneMarcadorOPrefijoCifrado(limpio)) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                    "No se puede guardar un marcador o valor cifrado crudo sin licencia válida en '" + campo + "'.");
        }
        if (limpio.length() > maxLen) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                    "El campo '" + campo + "' excede el máximo de " + maxLen + " caracteres.");
        }
        return limpio;
    }

    private static String textoOpcional(String valor, int maxLen, String porDefecto, String campo) {
        if (valor == null) {
            return porDefecto;
        }
        String limpio = valor.trim();
        if (limpio.length() > maxLen) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                    "El campo '" + campo + "' excede el máximo de " + maxLen + " caracteres.");
        }
        return limpio;
    }
}
