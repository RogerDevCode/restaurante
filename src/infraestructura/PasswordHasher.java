package infraestructura;

import Modelo.ErrorAplicacionException;
import com.restaurante.shared.seguridad.CodificadorContrasenaPbkdf2;
import java.security.SecureRandom;

/** Adaptador legacy de {@link CodificadorContrasenaPbkdf2} que preserva {@link ErrorAplicacionException}. */
public final class PasswordHasher {
    private final CodificadorContrasenaPbkdf2 codificador;

    public PasswordHasher() {
        this.codificador = new CodificadorContrasenaPbkdf2();
    }

    PasswordHasher(SecureRandom aleatorio) {
        if (aleatorio == null) {
            throw ErrorAplicacionException.validacion("El generador aleatorio es obligatorio.");
        }
        this.codificador = new CodificadorContrasenaPbkdf2(aleatorio);
    }

    public String hash(char[] contrasena) {
        validarContrasena(contrasena);
        try {
            return codificador.hash(contrasena);
        } catch (IllegalArgumentException ex) {
            throw ErrorAplicacionException.validacion(ex.getMessage());
        } catch (IllegalStateException ex) {
            throw new ErrorAplicacionException("No se pudo procesar la contraseña de forma segura.", ex);
        }
    }

    public boolean verificar(char[] contrasena, String hashGuardado) {
        validarContrasena(contrasena);
        if (!esHash(hashGuardado)) {
            if (codificador.esPrefijoPbkdf2(hashGuardado)) {
                throw new ErrorAplicacionException("El formato de la contraseña almacenada no es válido.",
                        new IllegalArgumentException("Se esperaba algoritmo, iteraciones, salt y hash."));
            }
            return false;
        }
        try {
            return codificador.verificar(contrasena, hashGuardado);
        } catch (IllegalArgumentException ex) {
            throw new ErrorAplicacionException("El formato de la contraseña almacenada no es válido.", ex);
        } catch (IllegalStateException ex) {
            throw new ErrorAplicacionException("No se pudo procesar la contraseña de forma segura.", ex);
        }
    }

    public boolean esHash(String valor) {
        return codificador.esHashSoportado(valor);
    }

    private void validarContrasena(char[] contrasena) {
        if (contrasena == null || contrasena.length == 0) {
            throw ErrorAplicacionException.validacion("La contraseña es obligatoria.");
        }
    }
}
