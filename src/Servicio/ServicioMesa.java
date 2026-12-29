package Servicio;

import Modelo.Salas;
import com.restaurante.shared.catalogo.ReglasCatalogo;
import com.restaurante.shared.dto.SalaDto;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Servicio encargado de la identificación mnemotécnica y visual de mesas mediante prefijos de sala.
 *
 * Permite que cada mesa del restaurante posea un código directo compacto y unívoco
 * (ej. "P-1" para Sala Principal mesa 1, "T-2" para Terraza mesa 2, "B-3" para Barra puesto 3),
 * facilitando la búsqueda, digitación directa y visualización rápida sin ambigüedades.
 */
public final class ServicioMesa {

    /** Paleta de alto contraste para tarjetas de mesa (blanco sobre fondo oscuro ~5-7:1). */
    public static final java.awt.Color FONDO_MESA_LIBRE = new java.awt.Color(27, 94, 32);
    public static final java.awt.Color FONDO_MESA_OCUPADA = new java.awt.Color(183, 28, 28);
    public static final java.awt.Color FONDO_MESA_UNIDA = new java.awt.Color(106, 27, 154); // Morado #6A1B9A: Mesa secundaria unida físicamente
    public static final java.awt.Color FONDO_MESA_PREFACTURA = new java.awt.Color(21, 101, 192); // Azul #1565C0: Cuenta pedida
    public static final java.awt.Color FONDO_MESA_COBRADA = new java.awt.Color(97, 97, 97); // Gris #616161: Pendiente limpiar
    public static final java.awt.Color BORDE_MESA_SELECCIONADA = new java.awt.Color(255, 214, 0);
    public static final java.awt.Color BORDE_ALERTA_ESPERA = new java.awt.Color(245, 158, 11); // Ámbar: espera alta
    public static final java.awt.Color BORDE_ALERTA_CUENTA = new java.awt.Color(230, 81, 0);   // Naranja: cuenta demorada

    /** Registro en memoria de pedidos con pre-factura emitida y esperando pago. */
    private static final java.util.Set<Integer> PEDIDOS_PREFACTURADOS = java.util.concurrent.ConcurrentHashMap.newKeySet();

    private static final Pattern PATRON_CODIGO_MESA = Pattern.compile(
            "^([A-Z0-9]+)\\s*[-/._#]?\\s*0*(\\d+)$"
    );

    private ServicioMesa() {
    }

    public static void marcarPreFactura(int idPedido) {
        if (idPedido > 0) {
            PEDIDOS_PREFACTURADOS.add(idPedido);
        }
    }

    public static boolean tienePreFactura(int idPedido) {
        return idPedido > 0 && PEDIDOS_PREFACTURADOS.contains(idPedido);
    }

    public static void limpiarPreFactura(int idPedido) {
        if (idPedido > 0) {
            PEDIDOS_PREFACTURADOS.remove(idPedido);
        }
    }

    public static void limpiarTodasLasPreFacturas() {
        PEDIDOS_PREFACTURADOS.clear();
    }

    /**
     * Calcula una etiqueta concisa de tiempo transcurrido (ej. "12m", "1h 15m")
     * a partir de una fecha o timestamp de inicio de comanda.
     */
    public static String formatearTiempoTranscurrido(java.util.Date fechaInicio) {
        if (fechaInicio == null) {
            return "";
        }
        long diffMs = System.currentTimeMillis() - fechaInicio.getTime();
        if (diffMs < 0) {
            return "0m";
        }
        long diffMin = java.util.concurrent.TimeUnit.MILLISECONDS.toMinutes(diffMs);
        if (diffMin < 60) {
            return Math.max(1, diffMin) + "m";
        }
        long horas = diffMin / 60;
        long minRestantes = diffMin % 60;
        return horas + "h" + (minRestantes > 0 ? " " + minRestantes + "m" : "");
    }

    /**
     * Parsea un String de fecha SQL ("yyyy-MM-dd HH:mm:ss" o similar) y calcula el tiempo transcurrido.
     */
    public static String formatearTiempoTranscurrido(String fechaTexto) {
        if (fechaTexto == null || fechaTexto.isBlank()) {
            return "";
        }
        String texto = fechaTexto.trim();
        try {
            if (texto.length() >= 19) {
                java.time.LocalDateTime ldt = java.time.LocalDateTime.parse(
                        texto.substring(0, 19).replace(' ', 'T'));
                java.time.ZonedDateTime zdt = ldt.atZone(java.time.ZoneId.systemDefault());
                return formatearTiempoTranscurrido(java.util.Date.from(zdt.toInstant()));
            }
        } catch (Exception ignored) {
        }
        return "";
    }

    /** Devuelve los minutos transcurridos desde una fecha SQL o {@code 0} si no se puede parsear. */
    public static long calcularMinutosTranscurridos(String fechaTexto) {
        if (fechaTexto == null || fechaTexto.isBlank()) return 0L;
        String texto = fechaTexto.trim();
        try {
            if (texto.length() >= 19) {
                java.time.LocalDateTime ldt = java.time.LocalDateTime.parse(
                        texto.substring(0, 19).replace(' ', 'T'));
                long diffMs = System.currentTimeMillis()
                        - ldt.atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli();
                return Math.max(0L, diffMs / 60_000L);
            }
        } catch (Exception ignored) {
        }
        return 0L;
    }

    /**
     * Genera el fragmento HTML del tiempo de ocupación para tarjetas de mesa:
     * discreto por debajo del umbral, píldora ámbar al alcanzar el umbral de espera
     * y píldora naranja intensa en demora prolongada (≥ max(90, umbral + 30) min).
     */
    public static String construirBadgeTiempoHtml(String tiempoFormateado, long minutosTranscurridos, int umbralAlertaMin) {
        if (tiempoFormateado == null || tiempoFormateado.isBlank()) {
            return "";
        }
        String esc = tiempoFormateado.trim()
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
        int umbral = umbralAlertaMin > 0 ? umbralAlertaMin : 60;
        int umbralCritico = Math.max(90, umbral + 30);
        if (minutosTranscurridos >= umbralCritico) {
            return " <span style='background-color:#E65100; color:#FFFFFF; padding:0px 3px;'><b>" + esc + "</b></span>";
        }
        if (minutosTranscurridos >= umbral) {
            return " <span style='background-color:#F59E0B; color:#111827; padding:0px 3px;'><b>" + esc + "</b></span>";
        }
        return " • <b>" + esc + "</b>";
    }

    /**
     * Registro inmutable que representa una mesa identificada tras parsear un código directo.
     */
    public record MesaIdentificada(int idSala, int numMesa, String codigoFormateado) {}

    /**
     * Modelo de vista con la información visual completa de una mesa para cualquiera de las interfaces.
     */
    public record MesaVisual(
            int idSala,
            String nombreSala,
            String prefijoSala,
            int numMesa,
            String codigoMesa,
            boolean esBarra,
            int idPedidoPendiente,
            String nombreMesonero,
            String nombreVisualMesonero,
            boolean ocupada,
            java.math.BigDecimal totalUsd,
            java.math.BigDecimal totalBs,
            String tiempoTranscurrido,
            boolean preFacturaEmitida
    ) {
        public MesaVisual(
                int idSala,
                String nombreSala,
                String prefijoSala,
                int numMesa,
                String codigoMesa,
                boolean esBarra,
                int idPedidoPendiente,
                String nombreMesonero,
                String nombreVisualMesonero,
                boolean ocupada
        ) {
            this(idSala, nombreSala, prefijoSala, numMesa, codigoMesa, esBarra,
                    idPedidoPendiente, nombreMesonero, nombreVisualMesonero, ocupada,
                    java.math.BigDecimal.ZERO, java.math.BigDecimal.ZERO, "", false);
        }

        public String etiquetaBoton() {
            String etiqueta = esBarra ? "Puesto " : "Mesa ";
            return codigoMesa + " (" + etiqueta + numMesa + ")";
        }
    }

    /**
     * Genera un mapa de id_sala -> prefijo único garantizado para toda la colección de salas.
     * Si dos salas comparten la misma letra inicial (ej. "Principal" y "Patio"),
     * desempata asignando 2 letras o sufijo numérico (ej. "PR", "PA").
     */
    public static Map<Integer, String> generarPrefijosSalas(Collection<Salas> salas) {
        if (salas == null || salas.isEmpty()) {
            return Collections.emptyMap();
        }
        List<SalaDto> dtos = new ArrayList<>(salas.size());
        for (Salas s : salas) {
            if (s != null) {
                dtos.add(new SalaDto(s.getId(), s.getNombre(), s.getMesas(), s.getTipo()));
            }
        }
        return ReglasCatalogo.generarPrefijosSalas(dtos);
    }

    /**
     * Sugiere el prefijo base de 1 o 2 caracteres para el nombre de una sala.
     */
    public static String sugerirPrefijoBase(String nombreSala, boolean esBarra) {
        return ReglasCatalogo.sugerirPrefijoSala(nombreSala, esBarra);
    }

    /**
     * Formatea el código de la mesa a partir del prefijo y el número de mesa.
     * Ejemplo: ("P", 1) -> "P-1"
     */
    public static String formatearCodigo(String prefijo, int numMesa) {
        return ReglasCatalogo.formatearCodigoMesa(prefijo, numMesa);
    }

    /**
     * Formatea la etiqueta de una mesa principal junto a sus mesas anexadas físicamente.
     * En modo compacto (tarjetas a 150 %) muestra {@code P-2 (+ P-5)} para 1 anexa o {@code P-2 (+3)} para 2+.
     */
    public static String formatearMesaConAnexas(String codigoPrincipal, List<String> codigosAnexas, boolean compacto) {
        String base = codigoPrincipal == null ? "" : codigoPrincipal.trim();
        if (codigosAnexas == null || codigosAnexas.isEmpty()) {
            return base;
        }
        List<String> limpias = codigosAnexas.stream()
                .filter(s -> s != null && !s.isBlank())
                .map(String::trim)
                .distinct()
                .toList();
        if (limpias.isEmpty()) {
            return base;
        }
        if (limpias.size() == 1) {
            return base + " (+ " + limpias.get(0) + ")";
        }
        if (compacto) {
            return base + " (+" + limpias.size() + ")";
        }
        return base + " (+ " + String.join(", ", limpias) + ")";
    }

    /**
     * Parsea un texto ingresado por el usuario (ej. "P-1", "p1", "T 4", "B-03")
     * y resuelve la sala y número de mesa correspondiente.
     *
     * @param texto Código escrito o buscado por el operador.
     * @param prefijoASalaId Mapa de Prefijo (en mayúsculas) -> ID de Sala.
     * @return MesaIdentificada si el formato y el prefijo son válidos, vacío si no coincide.
     */
    public static Optional<MesaIdentificada> parsearCodigoMesa(String texto, Map<String, Integer> prefijoASalaId) {
        if (texto == null || prefijoASalaId == null || prefijoASalaId.isEmpty()) {
            return Optional.empty();
        }

        String limpio = texto.trim().toUpperCase(Locale.ROOT);
        Matcher matcher = PATRON_CODIGO_MESA.matcher(limpio);
        if (!matcher.matches()) {
            return Optional.empty();
        }

        String prefijo = matcher.group(1);
        int numMesa;
        try {
            numMesa = Integer.parseInt(matcher.group(2));
        } catch (NumberFormatException e) {
            return Optional.empty();
        }

        Integer idSala = prefijoASalaId.get(prefijo);
        if (idSala == null || numMesa <= 0) {
            return Optional.empty();
        }

        return Optional.of(new MesaIdentificada(idSala, numMesa, formatearCodigo(prefijo, numMesa)));
    }

    /**
     * Construye un mapa inverso de Prefijo (en mayúsculas) -> ID de Sala
     * a partir del mapa de ID -> Prefijo.
     */
    public static Map<String, Integer> invertirPrefijos(Map<Integer, String> salaIdAPrefijo) {
        if (salaIdAPrefijo == null || salaIdAPrefijo.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<String, Integer> invertido = new HashMap<>();
        for (Map.Entry<Integer, String> e : salaIdAPrefijo.entrySet()) {
            if (e.getKey() != null && e.getValue() != null) {
                invertido.put(e.getValue().toUpperCase(Locale.ROOT), e.getKey());
            }
        }
        return Collections.unmodifiableMap(invertido);
    }

    /**
     * Construye la lista de mesas visuales para una sala dada, cruzando el estado de pedidos y mesoneros.
     */
    public static List<MesaVisual> construirMesasVisuales(
            Salas sala,
            String prefijoSala,
            Map<Integer, Integer> estadosMesas,
            Map<Integer, String> mesonerosMesas,
            Map<String, String> nombresVisualesMesoneros
    ) {
        if (sala == null || sala.getMesas() <= 0) {
            return Collections.emptyList();
        }

        int idSala = sala.getId();
        String nombreSala = sala.getNombre();
        boolean esBarra = sala.esBarra();
        int cant = sala.getMesas();
        String prefijo = (prefijoSala != null && !prefijoSala.isBlank()) ? prefijoSala : sugerirPrefijoBase(nombreSala, esBarra);

        List<MesaVisual> resultado = new ArrayList<>(cant);
        for (int i = 1; i <= cant; i++) {
            int numMesa = i;
            int idPedido = estadosMesas != null ? estadosMesas.getOrDefault(numMesa, 0) : 0;
            String mesoneroCompleto = mesonerosMesas != null ? mesonerosMesas.get(numMesa) : null;
            String visualMesonero = null;
            if (mesoneroCompleto != null && !mesoneroCompleto.isBlank()) {
                visualMesonero = (nombresVisualesMesoneros != null)
                        ? nombresVisualesMesoneros.getOrDefault(mesoneroCompleto.trim(), ServicioMesoneroNombre.extraerPrimerNombre(mesoneroCompleto))
                        : ServicioMesoneroNombre.extraerPrimerNombre(mesoneroCompleto);
            }

            resultado.add(new MesaVisual(
                    idSala,
                    nombreSala,
                    prefijo,
                    numMesa,
                    formatearCodigo(prefijo, numMesa),
                    esBarra,
                    idPedido,
                    mesoneroCompleto,
                    visualMesonero,
                    idPedido > 0
            ));
        }

        return Collections.unmodifiableList(resultado);
    }
}
