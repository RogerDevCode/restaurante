package com.restaurante.instalador;

import com.restaurante.shared.seguridad.SoporteCifradoLicencia;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.spec.X509EncodedKeySpec;

/**
 * Valida archivos licencia.lic reutilizando la criptografía oficial de restaurante-shared.
 */
public final class ValidadorLicenciaLocal {

    private ValidadorLicenciaLocal() {
    }

    public static DatosLicencia validar(Path pathLicencia, Path pathClavePublicaDer) {
        if (pathLicencia == null || !Files.isRegularFile(pathLicencia)) {
            return new DatosLicencia(false, null, null, null, 0,
                    "El archivo licencia.lic no existe o no se puede leer.");
        }
        if (pathClavePublicaDer == null || !Files.isRegularFile(pathClavePublicaDer)) {
            return new DatosLicencia(false, null, null, null, 0,
                    "Falta la clave pública capip_publica.der del instalador.");
        }
        try {
            byte[] derBytes = Files.readAllBytes(pathClavePublicaDer);
            PublicKey pubKey = KeyFactory.getInstance("EC")
                    .generatePublic(new X509EncodedKeySpec(derBytes));
            SoporteCifradoLicencia soporte = SoporteCifradoLicencia
                    .desdeLicenciaYClavePublica(pathLicencia, pubKey);
            if (!soporte.isActiva()) {
                String err = soporte.getErrorMensaje();
                return new DatosLicencia(false, null, null, null, 0,
                        err != null && !err.isBlank() ? err : "Licencia inválida o vencida.");
            }
            return new DatosLicencia(
                    true,
                    soporte.getNombreEmpresa(),
                    soporte.getRif(),
                    soporte.getVencimiento(),
                    soporte.getMaxMesas(),
                    null
            );
        } catch (Exception ex) {
            return new DatosLicencia(false, null, null, null, 0,
                    "No se pudo validar licencia.lic: " + ex.getMessage());
        }
    }
}
