package com.restaurante.shared.dto;

/** Formato de archivo de un informe gerencial; CSV y PDF se emiten de forma independiente. */
public enum FormatoInforme {
    CSV("csv"),
    PDF("pdf");

    private final String extension;

    FormatoInforme(String extension) {
        this.extension = extension;
    }

    public String extension() {
        return extension;
    }
}
