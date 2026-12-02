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
        super(Objects.requireNonNull(mensaje, "mensaje no puede ser nulo"), causa);
        this.codigo = Objects.requireNonNull(codigo, "codigo no puede ser nulo");
        this.detalles = detalles == null || detalles.isEmpty()
                ? Map.of()
                : Collections.unmodifiableMap(new LinkedHashMap<>(detalles));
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
}
