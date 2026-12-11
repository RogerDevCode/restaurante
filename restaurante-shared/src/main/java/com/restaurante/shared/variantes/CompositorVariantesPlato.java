package com.restaurante.shared.variantes;

import com.restaurante.shared.dto.GrupoVarianteDto;
import com.restaurante.shared.dto.OpcionVarianteDto;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class CompositorVariantesPlato {

    private CompositorVariantesPlato() {
    }

    public static String componer(List<GrupoVarianteDto> grupos, Map<Integer, List<Integer>> seleccionPorGrupo) {
        if (seleccionPorGrupo == null || seleccionPorGrupo.isEmpty()) {
            return "";
        }
        Map<Integer, GrupoVarianteDto> porId = new HashMap<>();
        if (grupos != null) {
            for (GrupoVarianteDto grupo : grupos) {
                porId.put(grupo.id(), grupo);
            }
        }
        List<GrupoVarianteDto> ordenados = new ArrayList<>(porId.values());
        ordenados.sort(Comparator.comparingInt(GrupoVarianteDto::orden).thenComparingInt(GrupoVarianteDto::id));

        List<String> partes = new ArrayList<>();
        for (GrupoVarianteDto grupo : ordenados) {
            List<Integer> ids = seleccionPorGrupo.get(grupo.id());
            if (ids == null || ids.isEmpty()) {
                continue;
            }
            if (!grupo.activo()) {
                throw ValidadorVariantesPlato.validacion(
                        "El grupo de variantes '" + grupo.nombre() + "' no está activo.");
            }
            Set<Integer> unicos = new HashSet<>(ids);
            if (unicos.size() != ids.size()) {
                throw ValidadorVariantesPlato.validacion(
                        "Selección duplicada en el grupo de variantes '" + grupo.nombre() + "'.");
            }
            if (grupo.seleccion() == GrupoVarianteDto.Seleccion.UNICA && ids.size() > 1) {
                throw ValidadorVariantesPlato.validacion(
                        "El grupo de variantes '" + grupo.nombre() + "' admite una sola opción.");
            }
            Map<Integer, OpcionVarianteDto> opcionesPorId = new HashMap<>();
            for (OpcionVarianteDto opcion : grupo.opciones()) {
                opcionesPorId.put(opcion.id(), opcion);
            }
            List<OpcionVarianteDto> elegidas = new ArrayList<>();
            for (Integer idOpcion : ids) {
                OpcionVarianteDto opcion = opcionesPorId.get(idOpcion);
                if (opcion == null) {
                    throw ValidadorVariantesPlato.validacion(
                            "La opción " + idOpcion + " no pertenece al grupo '" + grupo.nombre() + "'.");
                }
                if (!opcion.activo()) {
                    throw ValidadorVariantesPlato.validacion(
                            "La opción '" + opcion.nombre() + "' no está activa.");
                }
                elegidas.add(opcion);
            }
            elegidas.sort(Comparator.comparingInt(OpcionVarianteDto::orden).thenComparingInt(OpcionVarianteDto::id));
            List<String> nombres = new ArrayList<>();
            for (OpcionVarianteDto opcion : elegidas) {
                nombres.add(opcion.nombre());
            }
            partes.add(grupo.nombre() + ": " + String.join(", ", nombres));
        }
        for (Integer idGrupo : seleccionPorGrupo.keySet()) {
            if (!porId.containsKey(idGrupo)) {
                List<Integer> ids = seleccionPorGrupo.get(idGrupo);
                if (ids != null && !ids.isEmpty()) {
                    throw ValidadorVariantesPlato.validacion(
                            "El grupo de variantes " + idGrupo + " no existe para este plato.");
                }
            }
        }
        return String.join(" | ", partes);
    }
}
