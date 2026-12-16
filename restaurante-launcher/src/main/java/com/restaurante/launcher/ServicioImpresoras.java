package com.restaurante.launcher;

import javax.print.PrintService;
import javax.print.PrintServiceLookup;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Lista impresoras instaladas en el sistema operativo usando javax.print (reemplaza listar_impresoras.bat). */
public final class ServicioImpresoras {

    private ServicioImpresoras() {
    }

    public record InfoImpresora(String nombre, boolean predeterminada) { }

    public static List<InfoImpresora> listarImpresoras() {
        PrintService predeterminada = PrintServiceLookup.lookupDefaultPrintService();
        String nombreDefecto = predeterminada != null ? predeterminada.getName() : null;
        PrintService[] servicios = PrintServiceLookup.lookupPrintServices(null, null);
        List<InfoImpresora> resultado = new ArrayList<>();
        if (servicios != null) {
            for (PrintService ps : servicios) {
                String nombre = ps.getName();
                resultado.add(new InfoImpresora(nombre, nombre.equals(nombreDefecto)));
            }
        }
        resultado.sort(Comparator.comparing(InfoImpresora::nombre, String.CASE_INSENSITIVE_ORDER));
        return List.copyOf(resultado);
    }
}
