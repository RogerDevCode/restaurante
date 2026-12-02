package com.restaurante.shared.error;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/** Excepción de dominio/API traducida de forma uniforme a respuestas HTTP estructuradas. */
public class ExcepcionApi extends RuntimeException {

    private final CodigoErrorApi codigo;
    private final Map<String, String> detalles;

    public ExcepcionApi(CodigoErrorApi codigo, String mensaje) {
        this(codigo, mensaje, Map.of(), null);
    }

    public ExcepcionApi(CodigoErrorApi codigo, String mensaje, Map<String, String> detalles) {
        this(codigo, mensaje, detalles, null);
    }

    public ExcepcionApi(CodigoErrorApi codigo, String mensaje, Map<String, String> detalles, Throwable causa) {
        super(validarMensaje(mensaje), causa);
        this.codigo = Objects.requireNonNull(codigo, "codigo no puede ser nulo");
        if (detalles == null || detalles.isEmpty()) {
            this.detalles = Map.of();
        } else {
            Map<String, String> copia = new LinkedHashMap<>();
            detalles.forEach((clave, valor) -> {
                if (clave == null || clave.isBlank() || valor == null) {
                    throw new IllegalArgumentException("detalles no admite claves vacias ni valores nulos");
                }
                copia.put(clave, valor);
            });
            this.detalles = Collections.unmodifiableMap(copia);
        }
    }

    public CodigoErrorApi getCodigo() {
        return codigo;
    }

    public int getStatusHttp() {
        return codigo.statusHttp();
    }

    public Map<String, String> getDetalles() {
        return detalles;
    }

    private static String validarMensaje(String mensaje) {
        if (mensaje == null || mensaje.isBlank()) {
            throw new IllegalArgumentException("mensaje no puede estar vacio");
        }
        return mensaje;
    }
}
