package com.restaurante.shared.catalogo;

import com.restaurante.shared.dto.SalaDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import com.restaurante.shared.finanzas.CalculadoraMonetariaPedido;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Reglas de validación y normalización compartidas para Salas, Categorías y Platos.
 * Evita duplicar validaciones de dominio entre DTOs, backend HTTP y servicios Swing.
 */
public final class ReglasCatalogo {

    public static final int MESAS_MAXIMAS_POR_SALA = 500;
    public static final int MAX_NOMBRE_SALA = 100;
    public static final String TIPO_SALA_SALON = "SALON";
    public static final String TIPO_SALA_BARRA = "BARRA";

    public static final String NOMBRE_CATEGORIA_GENERAL = "General";
    public static final String COLOR_CATEGORIA_GENERAL = "#6B7280";
    public static final int MAX_NOMBRE_CATEGORIA = 60;
    public static final List<String> PALETA_COLORES_CATEGORIA = List.of(
            "#E45A4E", "#E56F1A", "#C78605", "#E9B10C", "#71B314", "#2E9E4F",
            "#0F9D9D", "#558EDD", "#2563EB", "#4F46E5", "#A270DB", "#E1489A",
            COLOR_CATEGORIA_GENERAL
    );

    public static final int MAX_NOMBRE_PLATO = 200;
    public static final BigDecimal PRECIO_MAXIMO_PLATO = new BigDecimal("99999999.99");
    public static final int MAX_IDEMPOTENCY_KEY = 100;

    private static final Set<String> PALABRAS_IGNORADAS_PREFIJO = Set.of(
            "SALA", "SALON", "AREA", "ZONA", "ESPACIO", "SECTOR", "DE", "DEL", "LA", "EL", "LOS", "LAS"
    );
    private static final Pattern PATRON_COLOR_HEX = Pattern.compile("^#[0-9A-Fa-f]{6}$");

    private ReglasCatalogo() {
    }

    public static String validarNombreSala(String nombre) {
        String limpio = nombre != null ? nombre.trim() : "";
        if (limpio.isEmpty()) {
            throw validacion("El nombre de la sala es obligatorio.");
        }
        if (limpio.length() > MAX_NOMBRE_SALA) {
            throw validacion("El nombre de la sala no puede superar " + MAX_NOMBRE_SALA + " caracteres.");
        }
        return limpio;
    }

    public static int validarMesasSala(int mesas) {
        if (mesas < 1 || mesas > MESAS_MAXIMAS_POR_SALA) {
            throw validacion("La cantidad de mesas o puestos debe estar entre 1 y " + MESAS_MAXIMAS_POR_SALA + ".");
        }
        return mesas;
    }

    public static String normalizarTipoSala(String tipo) {
        if (tipo == null || tipo.trim().isEmpty()) {
            return TIPO_SALA_SALON;
        }
        String normalizado = tipo.trim().toUpperCase(Locale.ROOT).replace('Ó', 'O');
        if (!TIPO_SALA_SALON.equals(normalizado) && !TIPO_SALA_BARRA.equals(normalizado)) {
            throw validacion("El tipo de sala debe ser SALON o BARRA.");
        }
        return normalizado;
    }

    public static boolean esCategoriaGeneral(String nombre) {
        return NOMBRE_CATEGORIA_GENERAL.equalsIgnoreCase(nombre != null ? nombre.trim() : "");
    }

    public static String validarNombreCategoria(String nombre) {
        String limpio = nombre != null ? nombre.trim() : "";
        if (limpio.isEmpty()) {
            throw validacion("El nombre de la categoría es obligatorio.");
        }
        if (limpio.length() > MAX_NOMBRE_CATEGORIA) {
            throw validacion("El nombre de la categoría debe tener como máximo " + MAX_NOMBRE_CATEGORIA + " caracteres.");
        }
        return limpio;
    }

    public static String validarColorCategoria(String color) {
        if (color == null || !PATRON_COLOR_HEX.matcher(color.trim()).matches()) {
            throw validacion("El color debe tener formato #RRGGBB (por ejemplo #E45A4E).");
        }
        return color.trim().toUpperCase(Locale.ROOT);
    }

    /**
     * Resuelve el default «enviar a cocina» de un ítem nuevo a dos niveles:
     * el override explícito del plato manda; {@code null} hereda el flag de su categoría.
     */
    public static boolean resolverEnviarCocina(Boolean overrideDelPlato, boolean vaACocinaDeLaCategoria) {
        return overrideDelPlato != null ? overrideDelPlato : vaACocinaDeLaCategoria;
    }

    public static String validarNombrePlato(String nombre) {
        String limpio = nombre != null ? nombre.trim() : "";
        if (limpio.isEmpty()) {
            throw validacion("El nombre del plato es obligatorio.");
        }
        if (limpio.length() > MAX_NOMBRE_PLATO) {
            throw validacion("El nombre del plato no puede superar " + MAX_NOMBRE_PLATO + " caracteres.");
        }
        return limpio;
    }

    public static String validarFechaMenu(String fecha) {
        if (fecha == null || fecha.trim().isEmpty()) {
            throw validacion("La fecha del menú es obligatoria.");
        }
        String limpia = fecha.trim();
        try {
            LocalDate.parse(limpia);
            return limpia;
        } catch (DateTimeParseException ex) {
            throw validacion("La fecha del menú debe usar formato AAAA-MM-DD.");
        }
    }

    public static BigDecimal validarPrecioPrimarioPlato(BigDecimal precio) {
        BigDecimal validado = CalculadoraMonetariaPedido.validarPrecio(precio);
        if (validado.compareTo(PRECIO_MAXIMO_PLATO) > 0) {
            throw validacion("El precio debe ser positivo y caber en DECIMAL(10,2) con hasta dos decimales.");
        }
        return validado.setScale(CalculadoraMonetariaPedido.ESCALA_MONEDA, RoundingMode.UNNECESSARY);
    }

    public static Boolean normalizarPrecioIncluyeIva(boolean aplicaIva, Boolean precioIncluyeIva) {
        if (!aplicaIva) {
            if (Boolean.TRUE.equals(precioIncluyeIva)) {
                throw validacion("Un producto exento no puede tener la condición de precio con IVA incluido.");
            }
            return Boolean.FALSE;
        }
        if (precioIncluyeIva == null) {
            throw validacion("Debe indicar si el precio del plato incluye IVA.");
        }
        return precioIncluyeIva;
    }

    public static String clavePlato(String nombrePlato) {
        String limpio = nombrePlato != null ? nombrePlato.trim() : "";
        if (limpio.isEmpty()) {
            throw validacion("El nombre del plato es obligatorio.");
        }
        return limpio.toLowerCase(Locale.ROOT);
    }

    public static String normalizarIdempotencyKey(String idempotencyKey) {
        if (idempotencyKey == null) {
            return null;
        }
        String limpia = idempotencyKey.trim();
        if (limpia.isEmpty()) {
            return null;
        }
        if (limpia.length() > MAX_IDEMPOTENCY_KEY) {
            throw validacion("La clave de idempotencia no debe exceder " + MAX_IDEMPOTENCY_KEY + " caracteres.");
        }
        return limpia;
    }

    /** Genera un mapa {@code idSala -> prefijo} único resolviendo colisiones de iniciales entre salas. */
    public static Map<Integer, String> generarPrefijosSalas(Collection<SalaDto> salas) {
        if (salas == null || salas.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Integer, String> resultado = new LinkedHashMap<>();
        Set<String> prefijosAsignados = new HashSet<>();
        for (SalaDto s : salas) {
            if (s == null) {
                continue;
            }
            boolean esBarra = TIPO_SALA_BARRA.equalsIgnoreCase(s.tipo());
            String base = sugerirPrefijoSala(s.nombre(), esBarra);
            String elegido = base;
            if (prefijosAsignados.contains(elegido)) {
                String extendido = sugerirPrefijoExtendido(s.nombre());
                if (extendido != null && !prefijosAsignados.contains(extendido)) {
                    elegido = extendido;
                } else {
                    int sufijo = 2;
                    while (prefijosAsignados.contains(base + sufijo)) {
                        sufijo++;
                    }
                    elegido = base + sufijo;
                }
            }
            prefijosAsignados.add(elegido);
            resultado.put(s.id(), elegido);
        }
        return Collections.unmodifiableMap(resultado);
    }

    /** Sugiere el prefijo base de 1 o 2 caracteres para una sala o barra. */
    public static String sugerirPrefijoSala(String nombreSala, boolean esBarra) {
        if (esBarra) {
            return "B";
        }
        if (nombreSala == null || nombreSala.trim().isEmpty()) {
            return "S";
        }
        String limpio = nombreSala.trim().toUpperCase(Locale.ROOT);
        if (limpio.contains("VIP")) {
            return "V";
        }
        if (limpio.contains("BARRA")) {
            return "B";
        }
        String[] palabras = limpio.split("[\\s_\\-]+");
        for (String palabra : palabras) {
            if (!palabra.isEmpty() && !PALABRAS_IGNORADAS_PREFIJO.contains(palabra)) {
                if (palabra.matches("^\\d+.*")) {
                    return palabra.substring(0, Math.min(2, palabra.length()));
                }
                return String.valueOf(palabra.charAt(0));
            }
        }
        return palabras.length > 0 && !palabras[0].isEmpty()
                ? String.valueOf(palabras[0].charAt(0))
                : "S";
    }

    /** Formatea el código mnemotécnico de una mesa ({@code P-1}, {@code B-3}). */
    public static String formatearCodigoMesa(String prefijo, int numMesa) {
        String p = (prefijo != null && !prefijo.trim().isEmpty()) ? prefijo.trim().toUpperCase(Locale.ROOT) : "M";
        return p + "-" + Math.max(1, numMesa);
    }

    private static String sugerirPrefijoExtendido(String nombreSala) {
        if (nombreSala == null || nombreSala.trim().isEmpty()) {
            return null;
        }
        String[] palabras = nombreSala.trim().toUpperCase(Locale.ROOT).split("[\\s_\\-]+");
        for (String palabra : palabras) {
            if (!palabra.isEmpty() && !PALABRAS_IGNORADAS_PREFIJO.contains(palabra) && palabra.length() >= 2) {
                return palabra.substring(0, 2);
            }
        }
        return null;
    }

    private static ExcepcionApi validacion(String mensaje) {
        return new ExcepcionApi(CodigoErrorApi.VALIDACION, mensaje);
    }
}
