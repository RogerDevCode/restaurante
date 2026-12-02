package com.restaurante.shared.seguridad;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.Objects;

/** Derivación y verificación PBKDF2-HMAC-SHA256 compartida entre backend y módulo legacy. */
public final class CodificadorContrasenaPbkdf2 {

    private static final String PREFIJO = "pbkdf2-sha256";
    private static final int ITERACIONES = 600_000;
    private static final int LONGITUD_SAL = 16;
    private static final int LONGITUD_CLAVE_BITS = 256;
    private static final int ITERACIONES_MINIMAS = 100_000;
    private static final int ITERACIONES_MAXIMAS = 1_000_000;
    private static final String DUMMY_HASH =
            "pbkdf2-sha256$600000$4rRaMK7S7lSdpTKgN6YRiA$O4BlX32Y2+lu3IjnBmn08WaE3waaVtdvv7xiuszXxNM";

    private final SecureRandom aleatorio;

    public CodificadorContrasenaPbkdf2() {
        this(new SecureRandom());
    }

    public CodificadorContrasenaPbkdf2(SecureRandom aleatorio) {
        this.aleatorio = Objects.requireNonNull(aleatorio, "El generador aleatorio es obligatorio");
    }

    public boolean esHashSoportado(String valor) {
        if (valor == null) {
            return false;
        }
        String[] partes = valor.split("\\$", -1);
        return partes.length == 4 && PREFIJO.equals(partes[0]);
    }

    public boolean esPrefijoPbkdf2(String valor) {
        return valor != null && valor.startsWith(PREFIJO + "$");
    }

    public String hash(char[] contrasena) {
        validarContrasena(contrasena);
        byte[] sal = new byte[LONGITUD_SAL];
        aleatorio.nextBytes(sal);
        byte[] derivada = derivar(contrasena, sal, ITERACIONES);
        try {
            return PREFIJO + "$" + ITERACIONES + "$"
                    + Base64.getEncoder().withoutPadding().encodeToString(sal) + "$"
                    + Base64.getEncoder().withoutPadding().encodeToString(derivada);
        } finally {
            Arrays.fill(derivada, (byte) 0);
        }
    }

    public boolean verificar(char[] contrasena, String hashGuardado) {
        validarContrasena(contrasena);
        if (hashGuardado == null) {
            return false;
        }
        if (!esHashSoportado(hashGuardado)) {
            if (hashGuardado.startsWith(PREFIJO + "$")) {
                throw new IllegalArgumentException("El formato del hash guardado no es válido");
            }
            return compararTextoPlanoTiempoConstante(contrasena, hashGuardado);
        }
        String[] partes = hashGuardado.split("\\$", -1);
        int iteraciones = Integer.parseInt(partes[1]);
        if (iteraciones < ITERACIONES_MINIMAS || iteraciones > ITERACIONES_MAXIMAS) {
            throw new IllegalArgumentException("Iteraciones PBKDF2 fuera de rango");
        }
        byte[] sal = Base64.getDecoder().decode(partes[2]);
        byte[] esperada = Base64.getDecoder().decode(partes[3]);
        if (sal.length != LONGITUD_SAL || esperada.length != LONGITUD_CLAVE_BITS / 8) {
            throw new IllegalArgumentException("Longitud de sal o hash PBKDF2 inválida");
        }
        byte[] derivada = derivar(contrasena, sal, iteraciones);
        try {
            return MessageDigest.isEqual(esperada, derivada);
        } finally {
            Arrays.fill(derivada, (byte) 0);
        }
    }

    public void verificarDummyAntiTiming(char[] contrasena) {
        char[] entrada = (contrasena == null || contrasena.length == 0) ? new char[]{'x'} : contrasena;
        verificar(entrada, DUMMY_HASH);
    }

    private static boolean compararTextoPlanoTiempoConstante(char[] entrada, String textoGuardado) {
        ByteBuffer buf = StandardCharsets.UTF_8.encode(CharBuffer.wrap(entrada));
        byte[] a = new byte[buf.remaining()];
        buf.get(a);
        if (buf.hasArray()) {
            Arrays.fill(buf.array(), (byte) 0);
        }
        byte[] b = textoGuardado.getBytes(StandardCharsets.UTF_8);
        try {
            return MessageDigest.isEqual(a, b);
        } finally {
            Arrays.fill(a, (byte) 0);
            Arrays.fill(b, (byte) 0);
        }
    }

    private static byte[] derivar(char[] contrasena, byte[] sal, int iteraciones) {
        PBEKeySpec spec = new PBEKeySpec(contrasena, sal, iteraciones, LONGITUD_CLAVE_BITS);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("No se pudo derivar la contraseña", ex);
        } finally {
            spec.clearPassword();
        }
    }

    private static void validarContrasena(char[] contrasena) {
        if (contrasena == null || contrasena.length == 0) {
            throw new IllegalArgumentException("La contraseña es obligatoria");
        }
    }
}
