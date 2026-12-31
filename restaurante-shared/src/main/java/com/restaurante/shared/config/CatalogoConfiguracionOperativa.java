package com.restaurante.shared.config;

import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collections;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Catálogo compartido de claves operativas y reglas de normalización/aislamiento de secretos.
 */
public final class CatalogoConfiguracionOperativa {

    public static final String TASA_DOLAR = "tasa_dolar";
    /** Clave interna oculta (no expuesta en CLAVES_OPERATIVAS_PERMITIDAS) para segunda tasa USD <-> VES. */
    public static final String TASA_DOLAR_SECUNDARIA = "tasa_dolar_secundaria";
    /** Clave interna oculta que respalda el valor de Tasa 1 mientras Tasa 2 está activa globalmente. */
    public static final String TASA_DOLAR_PRINCIPAL_RESPALDO = "tasa_dolar_principal_respaldo";
    /** Clave interna oculta que indica el modo activo del switch global: TASA_1 (default) o TASA_2. */
    public static final String TASA_DOLAR_MODO_ACTIVO = "tasa_dolar_modo_activo";
    /** Clave interna oculta con la fecha local (YYYY-MM-DD) en que se activó Tasa 2; al cambiar de día vuelve a Tasa 1. */
    public static final String TASA_DOLAR_T2_FECHA = "tasa_dolar_t2_fecha";
    public static final String MODO_TASA_PRINCIPAL = "TASA_1";
    public static final String MODO_TASA_SECUNDARIA = "TASA_2";
    public static final String IVA_PORCENTAJE = "iva_porcentaje";
    public static final String IMPRESORA_TICKETS = "impresora_tickets";
    public static final String MODO_SALIDA_TICKETS = "modo_salida_tickets";
    public static final String IMPRIMIR_LOGO_TICKET = "imprimir_logo_ticket";
    public static final String CLIENTE_DEFAULT_NOMBRE = "cliente_predeterminado_nombre";
    public static final String CLIENTE_DEFAULT_DOCUMENTO = "cliente_predeterminado_documento";
    public static final String MESES_RETENCION_PEDIDOS = "meses_retencion_pedidos";
    public static final String MODO_ATENCION = "modo_atencion";
    public static final String MODO_COBRO = "modo_cobro";
    public static final String MODO_COBRO_CLASICO = "CLASICO";
    public static final String MODO_COBRO_MULTIMETODO = "MULTIMETODO";
    public static final String MODO_COBRO_GRILLA_DIRECTA = "GRILLA_DIRECTA";
    public static final String FILTRO_RAPIDO_PLATOS = "filtro_rapido_platos";
    public static final String IMPRIMIR_COMANDA_COCINA = "imprimir_comanda_cocina";
    public static final String IMPRIMIR_COMANDA_LOCAL = "imprimir_comanda_local";
    public static final String IMPRESORA_COCINA_IP = "impresora_cocina_ip";
    public static final String IMPRESORA_COCINA_PUERTO = "impresora_cocina_puerto";
    public static final String PANTALLA_COCINA_HABILITADA = "pantalla_cocina_habilitada";
    public static final String FISCAL_ALICUOTA_IGTF = "fiscal_alicuota_igtf";
    public static final String INDICACIONES_COCINA = "indicaciones_cocina";
    public static final String MESA_ESTADO_POR_LIMPIAR = "mesa_estado_por_limpiar";
    public static final String MESA_ALERTA_ESPERA_MIN = "mesa_alerta_espera_min";
    public static final String MESA_ALERTA_CUENTA_MIN = "mesa_alerta_cuenta_min";

    public static final int MESA_ALERTA_ESPERA_DEFECTO = 45;
    public static final int MESA_ALERTA_CUENTA_DEFECTO = 15;

    public static final List<String> INDICACIONES_COCINA_DEFECTO = List.of(
            "Término medio", "Bien cocido", "Sin cebolla", "Bien fría",
            "Salsa aparte", "Hielo aparte", "Para llevar");

    public static final int MAX_INDICACIONES_COCINA = 20;
    public static final int MAX_LONGITUD_INDICACION = 60;

    public static final Set<String> MODOS_ATENCION_VALIDOS = Set.of(
            "OPCION_B", "OPCION_A", "OPCION_C", "CLASICO"
    );

    public static final Set<String> MODOS_COBRO_VALIDOS = Set.of(
            MODO_COBRO_CLASICO, MODO_COBRO_MULTIMETODO, MODO_COBRO_GRILLA_DIRECTA
    );

    public static final Set<String> MODOS_SALIDA_VALIDOS = Set.of(
            "TERMICA_DIRECTA", "VISOR_PDF", "PDF24_CREATOR"
    );

    public static final Set<String> CLAVES_OPERATIVAS_PERMITIDAS = Set.of(
            MODO_ATENCION,
            MODO_COBRO,
            FILTRO_RAPIDO_PLATOS,
            IMPRIMIR_COMANDA_COCINA,
            IMPRIMIR_COMANDA_LOCAL,
            IMPRESORA_COCINA_IP,
            IMPRESORA_COCINA_PUERTO,
            PANTALLA_COCINA_HABILITADA,
            IMPRESORA_TICKETS,
            MODO_SALIDA_TICKETS,
            IMPRIMIR_LOGO_TICKET,
            CLIENTE_DEFAULT_NOMBRE,
            CLIENTE_DEFAULT_DOCUMENTO,
            MESES_RETENCION_PEDIDOS,
            FISCAL_ALICUOTA_IGTF,
            INDICACIONES_COCINA,
            MESA_ESTADO_POR_LIMPIAR,
            MESA_ALERTA_ESPERA_MIN,
            MESA_ALERTA_CUENTA_MIN
    );

    private static final int MAX_MESES_RETENCION = 600;
    private static final int MAX_IDEMPOTENCY_KEY_SUFIJO_LEN = 80;

    private CatalogoConfiguracionOperativa() {
    }

    public static boolean esClaveVisible(String clave) {
        return clave != null && CLAVES_OPERATIVAS_PERMITIDAS.contains(clave.trim());
    }

    public static Map<String, String> filtrarClavesVisibles(Map<String, String> origen) {
        if (origen == null || origen.isEmpty()) {
            return Map.of();
        }
        Map<String, String> salida = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : origen.entrySet()) {
            if (entry.getKey() != null && entry.getValue() != null && esClaveVisible(entry.getKey())) {
                salida.put(entry.getKey().trim(), entry.getValue());
            }
        }
        return Collections.unmodifiableMap(salida);
    }

    public static String validarYNormalizarEntrada(String claveCruda, String valorCrudo) {
        if (claveCruda == null || claveCruda.isBlank()) {
            throw validacion("La clave de configuración es obligatoria.");
        }
        String clave = claveCruda.trim();
        if (TASA_DOLAR.equals(clave)) {
            throw validacion("La tasa de cambio oficial solo puede actualizarse mediante /api/v1/tasa-cambio.");
        }
        if (IVA_PORCENTAJE.equals(clave)) {
            throw validacion("El porcentaje de IVA fiscal solo puede actualizarse mediante /api/v1/empresa.");
        }
        if (!CLAVES_OPERATIVAS_PERMITIDAS.contains(clave)) {
            throw validacion("Clave de configuración no permitida o desconocida: " + clave);
        }
        if (valorCrudo == null) {
            throw validacion("El valor para '" + clave + "' es obligatorio.");
        }

        return switch (clave) {
            case MODO_ATENCION -> normalizarModoAtencion(valorCrudo, true);
            case MODO_COBRO -> normalizarModoCobro(valorCrudo, true);
            case MODO_SALIDA_TICKETS -> normalizarModoSalida(valorCrudo, true);
            case FILTRO_RAPIDO_PLATOS, IMPRIMIR_COMANDA_COCINA, IMPRIMIR_COMANDA_LOCAL,
                    PANTALLA_COCINA_HABILITADA, MESA_ESTADO_POR_LIMPIAR ->
                    parsearBooleano(valorCrudo, clave) ? "1" : "0";
            case MESA_ALERTA_ESPERA_MIN -> validarEnteroEnRango(valorCrudo, 0, 480, MESA_ALERTA_ESPERA_MIN);
            case MESA_ALERTA_CUENTA_MIN -> validarEnteroEnRango(valorCrudo, 0, 240, MESA_ALERTA_CUENTA_MIN);
            case IMPRESORA_COCINA_IP -> normalizarHostCocina(valorCrudo);
            case IMPRESORA_COCINA_PUERTO -> normalizarPuertoCocina(valorCrudo);
            case IMPRIMIR_LOGO_TICKET -> parsearBooleano(valorCrudo, clave) ? "true" : "false";
            case IMPRESORA_TICKETS -> textoAcotado(valorCrudo, "DEFAULT", 150, true, "impresora_tickets");
            case CLIENTE_DEFAULT_NOMBRE -> textoAcotado(valorCrudo, null, 150, false, "cliente_predeterminado_nombre");
            case CLIENTE_DEFAULT_DOCUMENTO -> textoAcotado(valorCrudo, null, 30, false, "cliente_predeterminado_documento");
            case MESES_RETENCION_PEDIDOS -> validarMesesRetencion(valorCrudo);
            case FISCAL_ALICUOTA_IGTF -> validarAlicuotaIgtf(valorCrudo);
            case INDICACIONES_COCINA -> String.join("\n", parsearIndicacionesCocina(valorCrudo, true));
            default -> throw validacion("Clave de configuración no soportada: " + clave);
        };
    }

    public static List<String> indicacionesCocinaComoLista(String valorCrudo) {
        if (valorCrudo == null) {
            return INDICACIONES_COCINA_DEFECTO;
        }
        try {
            return parsearIndicacionesCocina(valorCrudo, true);
        } catch (ExcepcionApi ex) {
            return INDICACIONES_COCINA_DEFECTO;
        }
    }

    public static List<String> parsearIndicacionesCocina(String valorCrudo, boolean estricto) {
        if (valorCrudo == null) {
            throw validacion("Las indicaciones de cocina son obligatorias.");
        }
        List<String> salida = new java.util.ArrayList<>();
        Set<String> vistos = new LinkedHashSet<>();
        for (String lineaCruda : valorCrudo.split("\\r\\n|\\r|\\n", -1)) {
            String linea = lineaCruda.trim();
            if (linea.isEmpty()) {
                continue;
            }
            validarLineaIndicacion(linea);
            if (vistos.add(linea.toLowerCase(Locale.ROOT))) {
                salida.add(linea);
            }
        }
        if (salida.size() > MAX_INDICACIONES_COCINA) {
            throw validacion("Las indicaciones de cocina exceden el máximo de "
                    + MAX_INDICACIONES_COCINA + " líneas.");
        }
        return Collections.unmodifiableList(salida);
    }

    public static void validarLineaIndicacion(String linea) {
        if (linea.codePointCount(0, linea.length()) > MAX_LONGITUD_INDICACION) {
            throw validacion("Cada indicación de cocina excede el máximo de "
                    + MAX_LONGITUD_INDICACION + " caracteres.");
        }
        for (int i = 0; i < linea.length(); ) {
            int cp = linea.codePointAt(i);
            i += Character.charCount(cp);
            boolean permitido = Character.isLetter(cp) || Character.isDigit(cp) || cp == ' '
                    || cp == '.' || cp == ',' || cp == '-' || cp == '/' || cp == '&';
            if (!permitido) {
                throw validacion("Caracteres no permitidos en indicación de cocina: " + linea);
            }
        }
    }

    private static String validarEnteroEnRango(String raw, int min, int max, String nombre) {
        try {
            int val = Integer.parseInt(raw.trim());
            if (val < min || val > max) {
                throw validacion("El valor de '" + nombre + "' debe estar entre " + min + " y " + max + ".");
            }
            return Integer.toString(val);
        } catch (NumberFormatException | NullPointerException ex) {
            throw validacion("El valor de '" + nombre + "' debe ser un entero válido.");
        }
    }

    private static String validarAlicuotaIgtf(String raw) {        try {
            java.math.BigDecimal valor = new java.math.BigDecimal(raw.trim());
            if (valor.signum() < 0 || valor.compareTo(new java.math.BigDecimal("100")) > 0 || valor.scale() > 2) {
                throw validacion("La alícuota IGTF debe estar entre 0.00 y 100.00, con hasta dos decimales.");
            }
            return valor.setScale(2, java.math.RoundingMode.UNNECESSARY).toPlainString();
        } catch (NumberFormatException | NullPointerException ex) {
            throw validacion("La alícuota IGTF debe ser un porcentaje numérico válido.");
        }
    }

    public static String normalizarModoAtencion(String raw, boolean estricto) {
        if (raw == null || raw.isBlank()) {
            if (estricto) {
                throw validacion("El modo de atención es obligatorio.");
            }
            return "OPCION_B";
        }
        String normalizado = raw.trim().toUpperCase(Locale.ROOT);
        if (!MODOS_ATENCION_VALIDOS.contains(normalizado)) {
            if (estricto) {
                throw validacion("Modo de atención inválido: " + normalizado);
            }
            return "OPCION_B";
        }
        return normalizado;
    }

    public static String normalizarModoCobro(String raw, boolean estricto) {
        if (raw == null || raw.isBlank()) {
            if (estricto) {
                throw validacion("El modo de pantalla de cobro es obligatorio.");
            }
            return MODO_COBRO_MULTIMETODO;
        }
        String normalizado = raw.trim().toUpperCase(Locale.ROOT);
        if (!MODOS_COBRO_VALIDOS.contains(normalizado)) {
            if (estricto) {
                throw validacion("Modo de pantalla de cobro inválido: " + normalizado);
            }
            return MODO_COBRO_MULTIMETODO;
        }
        return normalizado;
    }

    public static String normalizarModoSalida(String raw, boolean estricto) {
        if (raw == null || raw.isBlank()) {
            if (estricto) {
                throw validacion("El modo de salida de tickets es obligatorio.");
            }
            return "TERMICA_DIRECTA";
        }
        String normalizado = raw.trim().toUpperCase(Locale.ROOT);
        String mapeado = switch (normalizado) {
            case "TERMICA_DIRECTA", "DIRECTA" -> "TERMICA_DIRECTA";
            case "VISOR_PDF", "VISOR" -> "VISOR_PDF";
            case "PDF24_CREATOR", "PDF24" -> "PDF24_CREATOR";
            default -> null;
        };
        if (mapeado == null) {
            if (estricto) {
                throw validacion("Modo de salida de tickets inválido: " + raw.trim());
            }
            return "TERMICA_DIRECTA";
        }
        return mapeado;
    }

    public static boolean parsearBooleano(String valorCrudo, String campo) {
        if (valorCrudo == null) {
            throw validacion("El valor booleano de '" + campo + "' es obligatorio.");
        }
        String normalizado = valorCrudo.trim().toLowerCase(Locale.ROOT);
        if ("true".equals(normalizado) || "1".equals(normalizado) || "si".equals(normalizado)
                || "yes".equals(normalizado) || "on".equals(normalizado)) {
            return true;
        }
        if ("false".equals(normalizado) || "0".equals(normalizado) || "no".equals(normalizado)
                || "off".equals(normalizado)) {
            return false;
        }
        throw validacion("Valor booleano inválido para '" + campo + "': " + valorCrudo);
    }

    public static int validarMesesRetencion(int meses) {
        if (meses < 1 || meses > MAX_MESES_RETENCION) {
            throw validacion("El período de retención debe estar entre 1 y " + MAX_MESES_RETENCION + " meses.");
        }
        return meses;
    }

    private static String validarMesesRetencion(String valorCrudo) {
        try {
            int meses = Integer.parseInt(valorCrudo.trim());
            return String.valueOf(validarMesesRetencion(meses));
        } catch (NumberFormatException ex) {
            throw validacion("El período de retención debe ser un entero positivo.");
        }
    }

    private static String normalizarHostCocina(String valorCrudo) {
        String limpio = valorCrudo.trim();
        if (limpio.isEmpty()) {
            return "";
        }
        if (limpio.length() > 253) {
            throw validacion("La IP/host de la impresora de cocina excede el máximo de 253 caracteres.");
        }
        if (!esIpv4LiteralValida(limpio) && !esHostnameDnsValido(limpio)) {
            throw validacion("La IP/host de la impresora de cocina debe ser una IPv4 literal o un hostname DNS válido (sin ':' ni caracteres especiales).");
        }
        return limpio;
    }

    private static boolean esIpv4LiteralValida(String texto) {
        String[] partes = texto.split("\\.", -1);
        if (partes.length != 4) {
            return false;
        }
        for (String parte : partes) {
            if (parte.isEmpty() || parte.length() > 3) {
                return false;
            }
            for (int i = 0; i < parte.length(); i++) {
                char c = parte.charAt(i);
                if (c < '0' || c > '9') {
                    return false;
                }
            }
            int valor = Integer.parseInt(parte);
            if (valor < 0 || valor > 255) {
                return false;
            }
            if (parte.length() > 1 && parte.charAt(0) == '0') {
                return false;
            }
        }
        return true;
    }

    private static boolean esHostnameDnsValido(String texto) {
        if (texto.startsWith("-") || texto.endsWith("-") || texto.startsWith(".") || texto.endsWith(".")) {
            return false;
        }
        String[] etiquetas = texto.split("\\.", -1);
        if (etiquetas.length == 0) {
            return false;
        }
        for (String etiqueta : etiquetas) {
            if (etiqueta.isEmpty() || etiqueta.length() > 63) {
                return false;
            }
            if (etiqueta.startsWith("-") || etiqueta.endsWith("-")) {
                return false;
            }
            for (int i = 0; i < etiqueta.length(); i++) {
                char c = etiqueta.charAt(i);
                boolean permitido = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')
                        || (c >= '0' && c <= '9') || c == '-';
                if (!permitido) {
                    return false;
                }
            }
        }
        String soloDigitosYPuntos = texto.replace(".", "");
        if (!soloDigitosYPuntos.isEmpty() && soloDigitosYPuntos.chars().allMatch(c -> c >= '0' && c <= '9')) {
            return false;
        }
        return true;
    }

    private static String normalizarPuertoCocina(String valorCrudo) {
        String limpio = valorCrudo.trim();
        if (limpio.isEmpty()) {
            return "9100";
        }
        try {
            int puerto = Integer.parseInt(limpio);
            if (puerto < 1 || puerto > 65535) {
                throw validacion("El puerto de la impresora de cocina debe estar entre 1 y 65535.");
            }
            return String.valueOf(puerto);
        } catch (NumberFormatException ex) {
            throw validacion("El puerto de la impresora de cocina debe ser un número entero válido.");
        }
    }

    private static String textoAcotado(String valorCrudo, String predeterminadoSiBlanco,
                                       int maxLen, boolean permitirBlanco, String campo) {
        String limpio = valorCrudo.trim();
        if (limpio.isEmpty()) {
            if (permitirBlanco) {
                return predeterminadoSiBlanco;
            }
            throw validacion("El campo '" + campo + "' no puede estar vacío.");
        }
        if (limpio.length() > maxLen) {
            throw validacion("El campo '" + campo + "' excede el máximo de " + maxLen + " caracteres.");
        }
        return limpio;
    }

    /**
     * SSOT de la tasa de cambio: manda {@code configuracion_sistema[tasa_dolar]} (KV);
     * {@code config.tasa_dolar} es espejo legado y solo resuelve si el KV falta o es inválido.
     * Devuelve {@code null} si ninguna fuente es positiva.
     */
    public static BigDecimal resolverTasaDolar(BigDecimal tasaKv, BigDecimal tasaConfig) {
        if (tasaKv != null && tasaKv.signum() > 0) {
            return tasaKv;
        }
        if (tasaConfig != null && tasaConfig.signum() > 0) {
            return tasaConfig;
        }
        return null;
    }

    /** Parsea el valor KV de la tasa; devuelve {@code null} si falta, no es número o no es positiva. */
    public static BigDecimal parsearTasaDolar(String valorKv) {
        if (valorKv == null || valorKv.isBlank()) {
            return null;
        }
        try {
            BigDecimal valor = new BigDecimal(valorKv.trim());
            return valor.signum() > 0 ? valor : null;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    /**
     * Indica si la activación de Tasa 2 sigue vigente para el día calendario {@code hoy}.
     * Solo es vigente cuando {@code fechaIso} corresponde exactamente a {@code hoy};
     * al cambiar de día (o si falta/es inválida) debe revertirse automáticamente a Tasa 1.
     */
    public static boolean esFechaTasaSecundariaVigente(String fechaIso, java.time.LocalDate hoy) {
        if (fechaIso == null || fechaIso.isBlank() || hoy == null) {
            return false;
        }
        try {
            return java.time.LocalDate.parse(fechaIso.trim()).equals(hoy);
        } catch (java.time.format.DateTimeParseException ex) {
            return false;
        }
    }

    public static String claveBaseIdempotenciaTasa(String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            return null;
        }
        String limpia = idempotencyKey.trim();
        if (limpia.length() <= MAX_IDEMPOTENCY_KEY_SUFIJO_LEN && !limpia.contains("-ped-")) {
            return limpia;
        }
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(limpia.getBytes(StandardCharsets.UTF_8));
            return "h256:" + HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 no disponible", ex);
        }
    }

    public static String escaparLikeSql(String texto) {
        return texto.replace("!", "!!").replace("%", "!%").replace("_", "!_");
    }

    private static ExcepcionApi validacion(String mensaje) {
        return new ExcepcionApi(CodigoErrorApi.VALIDACION, mensaje);
    }
}
