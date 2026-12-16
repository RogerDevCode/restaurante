package com.restaurante.shared.catalogo;

import com.restaurante.shared.dto.SalaDto;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Asignador de prefijos determinista e idempotente para salas/mesas.
 *
 * <p>Diseñado con los siguientes principios:
 * <ul>
 *   <li><b>Determinista</b>: mismo conjunto de salas → mismos prefijos (ordenado por ID)</li>
 *   <li><b>Idempotente</b>: agregar salas no cambia prefijos ya asignados</li>
 *   <li><b>Explícito</b>: permite override manual de prefijos por sala</li>
 *   <li><b>Resiliente</b>: resolución de colisiones en 3 niveles</li>
 *   <li><b>Inmutable</b>: resultados son mapas inmutables</li>
 * </ul>
 *
 * <p>Patrones aplicados:
 * <ul>
 *   <li>Registry Pattern - registro persistente de asignaciones</li>
 *   <li>Strategy - generación base configurable</li>
 *   <li>Builder - configuración fluida</li>
 * </ul>
 */
public final class PrefixAllocator {

    private static final Set<String> RESERVED_PREFIXES = Set.of("M", "X", "Z");
    private static final int MAX_PREFIX_LENGTH = 3;

    private final Map<Integer, String> explicitOverrides;
    private final Function<SalaDto, String> basePrefixStrategy;
    private final Map<Integer, String> registry;

    private PrefixAllocator(Builder builder) {
        this.explicitOverrides = Collections.unmodifiableMap(new HashMap<>(builder.explicitOverrides));
        this.basePrefixStrategy = builder.basePrefixStrategy;
        this.registry = new LinkedHashMap<>();
    }

    /**
     * Construye la asignación completa de prefijos para un conjunto de salas.
     * Determinista: ordena por ID antes de procesar.
     */
    public Map<Integer, String> allocate(Collection<SalaDto> salas) {
        if (salas == null || salas.isEmpty()) {
            return Collections.emptyMap();
        }

        // 1. Orden determinista por ID (clave natural estable)
        List<SalaDto> ordenadas = salas.stream()
                .filter(Objects::nonNull)
                .sorted(Comparator.comparingInt(SalaDto::id))
                .toList();

        // 2. Resolver prefijos base para todas
        Map<Integer, String> basePrefixes = new LinkedHashMap<>();
        for (SalaDto sala : ordenadas) {
            String base = explicitOverrides.getOrDefault(sala.id(), basePrefixStrategy.apply(sala));
            base = sanitize(base);
            basePrefixes.put(sala.id(), base);
        }

        // 3. Resolver colisiones con estrategia de 3 niveles
        Map<Integer, String> resolved = resolveCollisions(basePrefixes, ordenadas);

        // 4. Actualizar registro (idempotente: no sobrescribe existentes)
        registry.putAll(resolved);

        return Collections.unmodifiableMap(new LinkedHashMap<>(resolved));
    }

    /**
     * Obtiene el prefijo asignado a una sala (desde registro si ya existe).
     */
    public String getPrefix(int salaId) {
        return registry.get(salaId);
    }

    /**
     * Verifica si un prefijo ya está en uso.
     */
    public boolean isPrefixUsed(String prefix) {
        return registry.containsValue(sanitize(prefix));
    }

    /**
     * Obtiene el mapa inverso Prefijo -> ID Sala.
     */
    public Map<String, Integer> inverse() {
        Map<String, Integer> inv = new LinkedHashMap<>();
        for (Map.Entry<Integer, String> e : registry.entrySet()) {
            if (e.getKey() != null && e.getValue() != null) {
                inv.put(e.getValue().toUpperCase(Locale.ROOT), e.getKey());
            }
        }
        return Collections.unmodifiableMap(inv);
    }

    /**
     * Estrategia por defecto: usa ReglasCatalogo.sugerirPrefijoSala
     */
    public static Function<SalaDto, String> defaultStrategy() {
        return sala -> ReglasCatalogo.sugerirPrefijoSala(sala.nombre(), sala.tipo() != null && sala.tipo().equalsIgnoreCase("BARRA"));
    }

    /**
     * Sanitiza prefijo: mayúsculas, alfanumérico, longitud máxima.
     */
    private static String sanitize(String prefix) {
        if (prefix == null || prefix.trim().isEmpty()) {
            return "S";
        }
        String p = prefix.trim().toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
        return p.length() > MAX_PREFIX_LENGTH ? p.substring(0, MAX_PREFIX_LENGTH) : p;
    }

    /**
     * Resolución de colisiones en 3 niveles:
     * 1. Prefijo extendido (2-3 chars del nombre)
     * 2. Sufijo numérico secuencial (P2, P3...)
     * 3. Fallback alfabético (AA, AB, AC...)
     */
    private Map<Integer, String> resolveCollisions(Map<Integer, String> basePrefixes, List<SalaDto> salas) {
        Map<Integer, String> result = new LinkedHashMap<>();
        Set<String> used = new TreeSet<>(); // TreeSet para orden determinista en fallback
        Map<Integer, SalaDto> salaById = salas.stream().collect(Collectors.toMap(SalaDto::id, Function.identity()));

        for (Map.Entry<Integer, String> e : basePrefixes.entrySet()) {
            int salaId = e.getKey();
            String base = e.getValue();

            // Si ya está en registro, mantenerlo (idempotencia)
            if (registry.containsKey(salaId)) {
                String existing = registry.get(salaId);
                result.put(salaId, existing);
                used.add(existing);
                continue;
            }

            // Nivel 1: base disponible
            if (!used.contains(base) && !RESERVED_PREFIXES.contains(base)) {
                result.put(salaId, base);
                used.add(base);
                continue;
            }

            // Nivel 2: prefijo extendido del nombre
            String extended = generateExtendedPrefix(salaById.get(salaId));
            if (extended != null && !used.contains(extended) && !RESERVED_PREFIXES.contains(extended)) {
                result.put(salaId, extended);
                used.add(extended);
                continue;
            }

            // Nivel 3: sufijo numérico
            String numeric = findNumericSuffix(base, used);
            if (numeric != null) {
                result.put(salaId, numeric);
                used.add(numeric);
                continue;
            }

            // Nivel 4: fallback alfabético (AA, AB, AC...)
            String alpha = findAlphaSuffix(used);
            result.put(salaId, alpha);
            used.add(alpha);
        }

        return result;
    }

    private String generateExtendedPrefix(SalaDto sala) {
        if (sala == null) return null;

        String[] words = sala.nombre().trim().toUpperCase(Locale.ROOT).split("[\\s_\\-]+");
        for (String word : words) {
            if (word.length() >= 2 && !ReglasCatalogo.PALABRAS_IGNORADAS_PREFIJO.contains(word)) {
                String candidate = word.substring(0, 2); // 2 chars para compatibilidad con versión anterior
                return candidate;
            }
        }
        return null;
    }

    private String findNumericSuffix(String base, Set<String> used) {
        for (int i = 2; i <= 99; i++) {
            String candidate = base + i;
            if (!used.contains(candidate) && !RESERVED_PREFIXES.contains(candidate)) {
                return candidate;
            }
        }
        return null;
    }

    private String findAlphaSuffix(Set<String> used) {
        for (char c1 = 'A'; c1 <= 'Z'; c1++) {
            for (char c2 = 'A'; c2 <= 'Z'; c2++) {
                String candidate = "" + c1 + c2;
                if (!used.contains(candidate) && !RESERVED_PREFIXES.contains(candidate)) {
                    return candidate;
                }
            }
        }
        return "XX"; // nunca debería llegar aquí
    }

    /**
     * Builder para configuración fluida.
     */
    public static class Builder {
        private final Map<Integer, String> explicitOverrides = new HashMap<>();
        private Function<SalaDto, String> basePrefixStrategy = defaultStrategy();

        public Builder overridePrefix(int salaId, String prefix) {
            explicitOverrides.put(salaId, sanitize(prefix));
            return this;
        }

        public Builder basePrefixStrategy(Function<SalaDto, String> strategy) {
            this.basePrefixStrategy = strategy;
            return this;
        }

        public PrefixAllocator build() {
            return new PrefixAllocator(this);
        }
    }

    /**
     * Factoría para asignación única (stateless, sin registro persistente).
     * Útil para casos donde no se requiere idempotencia entre llamadas.
     */
    public static Map<Integer, String> allocateOnce(Collection<SalaDto> salas) {
        return allocateOnce(salas, defaultStrategy(), Map.of());
    }

    public static Map<Integer, String> allocateOnce(Collection<SalaDto> salas,
                                                     Function<SalaDto, String> strategy,
                                                     Map<Integer, String> overrides) {
        Builder b = new Builder();
        b.basePrefixStrategy(strategy);
        overrides.forEach(b::overridePrefix);
        return b.build().allocate(salas);
    }
}