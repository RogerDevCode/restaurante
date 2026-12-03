package com.restaurante.shared.seguridad;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Objects;
import java.util.Properties;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Verificador ECDSA de licencia comercial y motor AES-256-GCM compartido para cifrar/descifrar datos de empresa.
 */
public final class SoporteCifradoLicencia {

    public static final String PREFIJO_ENC = "ENC:AES256GCM:";
    public static final String MARCADOR_BLOQUEADO = "[BLOQUEADO: REQUIERE LICENCIA VÁLIDA]";
    public static final String MARCADOR_ERROR_DESCIFRADO = "[ERROR DESCIFRADO LICENCIA]";

    private static final Logger LOGGER = Logger.getLogger(SoporteCifradoLicencia.class.getName());
    private static final int GCM_TAG_LENGTH = 128;
    private static final int GCM_IV_LENGTH = 12;
    private static final SecureRandom RANDOM = new SecureRandom();

    private static volatile SoporteCifradoLicencia instancia;

    private final boolean activa;
    private final String idLicencia;
    private final String rif;
    private final String nombreEmpresa;
    private final int maxMesas;
    private final String vencimiento;
    private final SecretKey dekKey;
    private final String errorMensaje;

    private SoporteCifradoLicencia(boolean activa, String id, String rif, String nombre,
                                   int maxMesas, String vencimiento, SecretKey dekKey, String error) {
        this.activa = activa;
        this.idLicencia = id != null ? id : "";
        this.rif = rif != null ? rif : "";
        this.nombreEmpresa = nombre != null ? nombre : "";
        this.maxMesas = maxMesas;
        this.vencimiento = vencimiento != null ? vencimiento : "DESCONOCIDO";
        this.dekKey = dekKey;
        this.errorMensaje = error != null ? error : "";
    }

    public static SoporteCifradoLicencia getInstancia() {
        SoporteCifradoLicencia actual = instancia;
        if (actual == null) {
            synchronized (SoporteCifradoLicencia.class) {
                actual = instancia;
                if (actual == null) {
                    actual = cargarDesdeSistema();
                    instancia = actual;
                }
            }
        }
        return actual;
    }

    public static synchronized void recargar() {
        instancia = cargarDesdeSistema();
    }

    public static SoporteCifradoLicencia sinLicencia(String errorMensaje) {
        return new SoporteCifradoLicencia(false, "", "", "", 0, "", null, errorMensaje);
    }

    public static SoporteCifradoLicencia desdeLicenciaYClavePublica(Path pathLicencia, PublicKey pubKey) {
        if (pathLicencia == null || !Files.isRegularFile(pathLicencia)) {
            return sinLicencia("Archivo licencia.lic no encontrado");
        }
        if (pubKey == null) {
            return sinLicencia("Clave pública CAPIP no disponible");
        }
        try {
            String contenido = Files.readString(pathLicencia, StandardCharsets.UTF_8);
            String payloadB64 = null;
            String firmaB64 = null;
            for (String lineaCruda : contenido.split("\\R")) {
                String linea = lineaCruda.trim();
                if (linea.startsWith("PAYLOAD_B64=")) {
                    payloadB64 = linea.substring("PAYLOAD_B64=".length()).trim();
                } else if (linea.startsWith("FIRMA_B64=")) {
                    firmaB64 = linea.substring("FIRMA_B64=".length()).trim();
                }
            }
            if (payloadB64 == null || firmaB64 == null) {
                return sinLicencia("Formato de licencia.lic corrupto o inválido");
            }
            byte[] payloadBytes = Base64.getDecoder().decode(payloadB64);
            byte[] firmaBytes = Base64.getDecoder().decode(firmaB64);

            Signature verifier = Signature.getInstance("SHA256withECDSA");
            verifier.initVerify(pubKey);
            verifier.update(payloadBytes);
            if (!verifier.verify(firmaBytes)) {
                LOGGER.log(Level.SEVERE, "¡ALERTA DE SEGURIDAD! La firma digital de 'licencia.lic' NO coincide.");
                return sinLicencia("Firma digital no válida (licencia alterada)");
            }

            Properties props = new Properties();
            props.load(new ByteArrayInputStream(payloadBytes));
            String licId = props.getProperty("LICENCIA_ID", "");
            String rif = props.getProperty("RIF", "");
            String nombre = props.getProperty("NOMBRE", "");
            int maxMesas = parsearEnteroSeguro(props.getProperty("MAX_MESAS", "0"));
            String vence = props.getProperty("VENCIMIENTO", "PERPETUA");
            String dekHex = props.getProperty("DEK_AES_256", "");

            String venceTrim = vence != null ? vence.trim() : "";
            if (!"PERPETUA".equalsIgnoreCase(venceTrim)) {
                try {
                    LocalDate fechaVence = LocalDate.parse(venceTrim);
                    if (LocalDate.now().isAfter(fechaVence)) {
                        LOGGER.log(Level.WARNING, "La licencia comercial ha expirado el {0}", fechaVence);
                        return new SoporteCifradoLicencia(false, licId, rif, nombre, maxMesas, venceTrim, null,
                                "Licencia expirada el " + venceTrim);
                    }
                } catch (DateTimeParseException ex) {
                    LOGGER.log(Level.SEVERE, "Formato de fecha VENCIMIENTO inválido en licencia: {0}", vence);
                    return sinLicencia("Fecha de vencimiento inválida en licencia");
                }
            }

            if (dekHex == null || dekHex.trim().length() != 64) {
                LOGGER.log(Level.SEVERE, "Licencia comercial sin DEK_AES_256 válida (se requieren 64 caracteres hex).");
                return sinLicencia("Licencia sin clave simétrica válida");
            }
            SecretKey dekKey = new SecretKeySpec(HexFormat.of().parseHex(dekHex.trim()), "AES");
            return new SoporteCifradoLicencia(true, licId, rif, nombre, maxMesas, venceTrim, dekKey, null);
        } catch (Exception ex) {
            LOGGER.log(Level.SEVERE, "Fallo validando licencia comercial: " + ex.getMessage(), ex);
            return sinLicencia("Error interno: " + ex.getMessage());
        }
    }

    public static boolean esMarcadorBloqueo(String valor) {
        if (valor == null) {
            return false;
        }
        String limpio = valor.trim();
        return Objects.equals(MARCADOR_BLOQUEADO, limpio) || Objects.equals(MARCADOR_ERROR_DESCIFRADO, limpio);
    }

    public static boolean contieneMarcadorOPrefijoCifrado(String valor) {
        if (valor == null) {
            return false;
        }
        String limpio = valor.trim();
        return esMarcadorBloqueo(limpio) || limpio.startsWith(PREFIJO_ENC);
    }

    public String cifrarDato(String textoPlano) {
        if (textoPlano == null || textoPlano.isEmpty()) {
            return textoPlano;
        }
        if (textoPlano.startsWith(PREFIJO_ENC)) {
            return textoPlano;
        }
        if (!activa || dekKey == null) {
            return textoPlano;
        }
        try {
            byte[] iv = new byte[GCM_IV_LENGTH];
            RANDOM.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, dekKey, new GCMParameterSpec(GCM_TAG_LENGTH, iv));
            byte[] cifrado = cipher.doFinal(textoPlano.getBytes(StandardCharsets.UTF_8));
            return PREFIJO_ENC + HexFormat.of().formatHex(iv) + ":" + HexFormat.of().formatHex(cifrado);
        } catch (Exception ex) {
            LOGGER.log(Level.SEVERE, "Error cifrando dato de empresa: " + ex.getMessage(), ex);
            throw new IllegalStateException("No se pudo cifrar dato sensible de empresa con la licencia activa.", ex);
        }
    }

    public String descifrarDato(String textoCifrado) {
        if (textoCifrado == null || !textoCifrado.startsWith(PREFIJO_ENC)) {
            return textoCifrado;
        }
        if (!activa || dekKey == null) {
            LOGGER.log(Level.WARNING, "Dato cifrado en BD pero no hay licencia activa para descifrar.");
            return MARCADOR_BLOQUEADO;
        }
        try {
            String resto = textoCifrado.substring(PREFIJO_ENC.length());
            int idxSep = resto.indexOf(':');
            if (idxSep <= 0) {
                return MARCADOR_ERROR_DESCIFRADO;
            }
            byte[] iv = HexFormat.of().parseHex(resto.substring(0, idxSep));
            byte[] cifrado = HexFormat.of().parseHex(resto.substring(idxSep + 1));

            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, dekKey, new GCMParameterSpec(GCM_TAG_LENGTH, iv));
            return new String(cipher.doFinal(cifrado), StandardCharsets.UTF_8);
        } catch (Exception ex) {
            LOGGER.log(Level.SEVERE, "Fallo al descifrar dato con la licencia actual: " + ex.getMessage());
            return MARCADOR_ERROR_DESCIFRADO;
        }
    }

    public boolean isDatoCifrado(String texto) {
        return texto != null && texto.startsWith(PREFIJO_ENC);
    }

    public boolean isActiva() {
        return activa;
    }

    public String getIdLicencia() {
        return idLicencia;
    }

    public String getRif() {
        return rif;
    }

    public String getNombreEmpresa() {
        return nombreEmpresa;
    }

    public int getMaxMesas() {
        return maxMesas;
    }

    public String getVencimiento() {
        return vencimiento;
    }

    public String getErrorMensaje() {
        return errorMensaje;
    }

    private static SoporteCifradoLicencia cargarDesdeSistema() {
        Path pathLicencia = localizarArchivoLicencia();
        if (pathLicencia == null || !Files.isRegularFile(pathLicencia)) {
            LOGGER.log(Level.INFO, "No se encontró archivo 'licencia.lic'. Operando en modo predeterminado.");
            return sinLicencia("Archivo licencia.lic no encontrado");
        }
        PublicKey pubKey = cargarClavePublica();
        return desdeLicenciaYClavePublica(pathLicencia, pubKey);
    }

    private static int parsearEnteroSeguro(String str) {
        try {
            return Integer.parseInt(str.trim());
        } catch (Exception ignored) {
            return 0;
        }
    }

    private static Path localizarArchivoLicencia() {
        String rutaConfigurada = System.getProperty("restaurante.licencia.path");
        if (rutaConfigurada == null || rutaConfigurada.isBlank()) {
            rutaConfigurada = System.getenv("RESTAURANTE_LICENCIA_PATH");
        }
        if (rutaConfigurada != null && !rutaConfigurada.isBlank()) {
            Path explicita = Path.of(rutaConfigurada.trim()).toAbsolutePath().normalize();
            return Files.isRegularFile(explicita) ? explicita : null;
        }
        Path dirJar = directorioEjecucion();
        Path[] candidatos = new Path[]{
                Path.of("licencia.lic"),
                Path.of("Restaurante_Ejecutable", "licencia.lic"),
                Path.of("..", "Restaurante_Ejecutable", "licencia.lic"),
                dirJar != null ? dirJar.resolve("licencia.lic") : null
        };
        for (Path c : candidatos) {
            if (c != null && Files.isRegularFile(c)) {
                return c.toAbsolutePath().normalize();
            }
        }
        return null;
    }

    private static Path directorioEjecucion() {
        try {
            var source = SoporteCifradoLicencia.class.getProtectionDomain().getCodeSource();
            if (source != null && source.getLocation() != null) {
                Path p = Path.of(source.getLocation().toURI());
                return Files.isRegularFile(p) ? p.getParent() : p;
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private static PublicKey cargarClavePublica() {
        try {
            byte[] derBytes = null;
            InputStream streamClasspath = SoporteCifradoLicencia.class.getResourceAsStream("/infraestructura/capip_publica.der");
            if (streamClasspath == null) {
                streamClasspath = SoporteCifradoLicencia.class.getResourceAsStream("/capip_publica.der");
            }
            if (streamClasspath != null) {
                try (InputStream cerrable = streamClasspath) {
                    derBytes = cerrable.readAllBytes();
                }
            }
            if (derBytes == null) {
                Path dirJar = directorioEjecucion();
                Path[] candidatos = new Path[]{
                        Path.of("capip_publica.der"),
                        Path.of("Restaurante_Ejecutable", "capip_publica.der"),
                        Path.of("src", "infraestructura", "capip_publica.der"),
                        Path.of("..", "src", "infraestructura", "capip_publica.der"),
                        dirJar != null ? dirJar.resolve("capip_publica.der") : null
                };
                for (Path c : candidatos) {
                    if (c != null && Files.isRegularFile(c)) {
                        derBytes = Files.readAllBytes(c);
                        break;
                    }
                }
            }
            if (derBytes != null && derBytes.length > 0) {
                return KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(derBytes));
            }
        } catch (Exception ex) {
            LOGGER.log(Level.WARNING, "No se pudo instanciar la clave pública EC: " + ex.getMessage());
        }
        return null;
    }
}
