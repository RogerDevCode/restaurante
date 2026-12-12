package com.restaurante.shared.dto;

/** Catálogo de informes gerenciales V1; cada valor expone su slug para el nombre de archivo. */
public enum TipoInforme {
    VENTAS("Ventas", "ventas"),
    INVENTARIO("Inventario", "inventario"),
    DASHBOARD("Dashboard gerencial", "dashboard"),
    CAJA("Caja / Cierre Z", "caja"),
    PLATOS_MAS_VENDIDOS("Platos más vendidos", "platos-mas-vendidos"),
    MESONEROS("Mesoneros", "mesoneros"),
    ANULADOS("Anulados y cortesías", "anulados"),
    OCUPACION("Ocupación y horas pico", "ocupacion");

    private final String titulo;
    private final String slug;

    TipoInforme(String titulo, String slug) {
        this.titulo = titulo;
        this.slug = slug;
    }

    public String titulo() {
        return titulo;
    }

    public String slug() {
        return slug;
    }
}
