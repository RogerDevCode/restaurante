package Modelo;

import java.math.BigDecimal;

/** Snapshot inmutable de una línea enviada a cocina o retirada de su preparación. */
public record MovimientoComanda(
        Accion accion,
        String nombre,
        int cantidad,
        String comentario,
        Integer idPlato,
        String monedaBase,
        BigDecimal precio,
        Boolean aplicaIva,
        Boolean precioIncluyeIva,
        BigDecimal ivaPorcentaje,
        String variantes) {

    public MovimientoComanda(
            Accion accion,
            String nombre,
            int cantidad,
            String comentario,
            Integer idPlato,
            String monedaBase,
            BigDecimal precio,
            Boolean aplicaIva,
            Boolean precioIncluyeIva,
            BigDecimal ivaPorcentaje) {
        this(accion, nombre, cantidad, comentario, idPlato, monedaBase, precio,
                aplicaIva, precioIncluyeIva, ivaPorcentaje, "");
    }

    public enum Accion {
        PREPARAR,
        RETIRAR
    }

    public MovimientoComanda {
        if (accion == null || nombre == null || nombre.isBlank() || cantidad <= 0) {
            throw ErrorAplicacionException.validacion("El movimiento de comanda debe tener acción, plato y cantidad positiva.");
        }
        comentario = comentario == null ? "" : comentario;
        variantes = variantes == null ? "" : variantes;
        precio = precio == null ? BigDecimal.ZERO.setScale(2) : precio.setScale(2, java.math.RoundingMode.HALF_UP);
    }

    /**
     * Descripción para ticket impreso: nombre + variantes sin el rótulo del grupo
     * «Contornos» (ahorro de papel en tickera de 80 mm). El snapshot completo,
     * con rótulos, se conserva en pantalla, cuenta e historial.
     */
    public String descripcionImprimible() {
        String limpias = variantesImprimibles();
        return limpias.isBlank() ? nombre : nombre + " (" + limpias + ")";
    }

    /** Variantes para papel: sin el rótulo «Contornos:», segmentos unidos por «; ». */
    public String variantesImprimibles() {
        return variantesPorSegmentos().stream()
                .map(s -> s.replaceFirst("(?i)^contornos?:\\s*", ""))
                .reduce((a, b) -> a + "; " + b)
                .orElse("");
    }

    private java.util.List<String> variantesPorSegmentos() {
        if (variantes == null || variantes.isBlank()) return java.util.List.of();
        return java.util.List.of(variantes.trim().split("; "));
    }

    public static MovimientoComanda desde(Accion accion, DetallePedido detalle, int cantidad) {
        if (detalle == null) {
            throw ErrorAplicacionException.validacion("La línea de comanda es obligatoria.");
        }
        return new MovimientoComanda(accion, detalle.getNombre(), cantidad, detalle.getComentario(),
                detalle.getIdPlato(), detalle.getMonedaBase(), detalle.getPrecioDecimal(), detalle.getAplicaIva(),
                detalle.getPrecioIncluyeIva(), detalle.getIvaPorcentaje(), detalle.getVariantes());
    }

    public DetallePedido convertirADetalle(int cantidadNueva) {
        DetallePedido detalle = new DetallePedido();
        detalle.setNombre(nombre);
        detalle.setCantidad(cantidadNueva);
        detalle.setComentario(comentario);
        detalle.setIdPlato(idPlato);
        detalle.setMonedaBase(monedaBase);
        detalle.setPrecioDecimal(precio);
        detalle.setAplicaIva(aplicaIva);
        detalle.setPrecioIncluyeIva(precioIncluyeIva);
        detalle.setIvaPorcentaje(ivaPorcentaje);
        detalle.setVariantes(variantes);
        return detalle;
    }
}
