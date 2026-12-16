package com.restaurante.shared.variantes;

import com.restaurante.shared.dto.GrupoVarianteDto;
import com.restaurante.shared.dto.OpcionVarianteDto;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Lógica pura de asistencia para configurar variantes de un plato:
 * parseo de alta rápida multi-opción, plantillas frecuentes en 1 clic
 * y planificación de copia entre platos sin duplicar grupos existentes.
 */
public final class AsistenteVariantesPlato {

    public record PlantillaVariante(
            String etiquetaBoton,
            String nombreGrupo,
            GrupoVarianteDto.Seleccion seleccion,
            List<String> opciones) {
    }

    public record OpcionACopiar(String nombre, int orden, boolean activo) {
    }

    public record GrupoACopiar(
            String nombre,
            GrupoVarianteDto.Seleccion seleccion,
            int orden,
            boolean activo,
            List<OpcionACopiar> opciones) {
    }

    private static final List<PlantillaVariante> PLANTILLAS = List.of(
            new PlantillaVariante(
                    "Término de cocción",
                    "Término",
                    GrupoVarianteDto.Seleccion.UNICA,
                    List.of("Crudo / Azul", "Término medio", "Tres cuartos", "Bien cocido")),
            new PlantillaVariante(
                    "Tamaño / Porción",
                    "Tamaño",
                    GrupoVarianteDto.Seleccion.UNICA,
                    List.of("Personal", "Mediana", "Familiar")),
            new PlantillaVariante(
                    "Extras / Sin ingredientes",
                    "Extras",
                    GrupoVarianteDto.Seleccion.MULTIPLE,
                    List.of("Sin cebolla", "Sin tomate", "Salsa aparte", "Extra queso")),
            new PlantillaVariante(
                    "Temperatura",
                    "Temperatura",
                    GrupoVarianteDto.Seleccion.UNICA,
                    List.of("Fría", "Al tiempo", "Sin hielo"))
    );

    private AsistenteVariantesPlato() {
    }

    public static List<PlantillaVariante> plantillasPredefinidas() {
        return PLANTILLAS;
    }

    /**
     * Divide un texto con opciones separadas por coma, punto y coma o salto de línea,
     * valida cada nombre con {@link ValidadorVariantesPlato} y elimina duplicados
     * ignorando mayúsculas/minúsculas.
     */
    public static List<String> parsearOpcionesRapidas(String entrada) {
        if (entrada == null || entrada.isBlank()) {
            throw ValidadorVariantesPlato.validacion("Escriba al menos una opción (ej. Personal, Mediana, Familiar).");
        }
        String[] fragmentos = entrada.split("[,;\\r\\n]+");
        List<String> resultado = new ArrayList<>();
        Set<String> vistos = new LinkedHashSet<>();
        for (String frag : fragmentos) {
            if (frag == null || frag.isBlank()) {
                continue;
            }
            String limpio = ValidadorVariantesPlato.validarNombre(frag);
            String clave = limpio.toLowerCase(Locale.ROOT);
            if (vistos.add(clave)) {
                resultado.add(limpio);
            }
        }
        if (resultado.isEmpty()) {
            throw ValidadorVariantesPlato.validacion("Escriba al menos una opción válida.");
        }
        return List.copyOf(resultado);
    }

    /**
     * Calcula los grupos y opciones a copiar desde otro plato hacia el destino actual,
     * omitiendo grupos cuyo nombre (case-insensitive) ya exista en el destino y asignando
     * orden correlativo a partir de los existentes.
     */
    public static List<GrupoACopiar> planificarCopiaDesdePlato(
            List<GrupoVarianteDto> origen,
            List<GrupoVarianteDto> destinoActual) {
        if (origen == null || origen.isEmpty()) {
            return List.of();
        }
        Set<String> nombresExistentes = new LinkedHashSet<>();
        int siguienteOrden = 1;
        if (destinoActual != null) {
            for (GrupoVarianteDto g : destinoActual) {
                if (g.nombre() != null) {
                    nombresExistentes.add(g.nombre().trim().toLowerCase(Locale.ROOT));
                }
                if (g.orden() >= siguienteOrden) {
                    siguienteOrden = g.orden() + 1;
                }
            }
        }
        List<GrupoACopiar> plan = new ArrayList<>();
        for (GrupoVarianteDto g : origen) {
            String nombreLimpio = ValidadorVariantesPlato.validarNombre(g.nombre());
            String clave = nombreLimpio.toLowerCase(Locale.ROOT);
            if (!nombresExistentes.add(clave)) {
                continue;
            }
            List<OpcionACopiar> opciones = new ArrayList<>();
            if (g.opciones() != null) {
                int ordOp = 1;
                for (OpcionVarianteDto op : g.opciones()) {
                    if (op.nombre() != null && !op.nombre().isBlank()) {
                        opciones.add(new OpcionACopiar(
                                ValidadorVariantesPlato.validarNombre(op.nombre()),
                                op.orden() > 0 ? op.orden() : ordOp,
                                op.activo()));
                        ordOp++;
                    }
                }
            }
            plan.add(new GrupoACopiar(
                    nombreLimpio,
                    g.seleccion() != null ? g.seleccion() : GrupoVarianteDto.Seleccion.UNICA,
                    siguienteOrden++,
                    g.activo(),
                    List.copyOf(opciones)));
        }
        return List.copyOf(plan);
    }
}
