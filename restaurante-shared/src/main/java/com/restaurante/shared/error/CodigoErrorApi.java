package com.restaurante.shared.error;

/** Códigos de error estándar compartidos entre el backend HTTP y los clientes. */
public enum CodigoErrorApi {
    VALIDACION(400),
    NO_AUTORIZADO(401),
    PROHIBIDO(403),
    NO_ENCONTRADO(404),
    CONFLICTO(409),
    LIMITE_EXCEDIDO(429),
    ERROR_INTERNO(500),
    SERVICIO_NO_DISPONIBLE(503);

    private final int statusHttp;

    CodigoErrorApi(int statusHttp) {
        this.statusHttp = statusHttp;
    }

    public int statusHttp() {
        return statusHttp;
    }

    public static CodigoErrorApi desdeStatusHttp(int status) {
        return switch (status) {
            case 401 -> NO_AUTORIZADO;
            case 403 -> PROHIBIDO;
            case 404 -> NO_ENCONTRADO;
            case 409 -> CONFLICTO;
            case 429 -> LIMITE_EXCEDIDO;
            case 502, 503, 504 -> SERVICIO_NO_DISPONIBLE;
            default -> (status >= 400 && status < 500) ? VALIDACION : ERROR_INTERNO;
        };
    }
}
