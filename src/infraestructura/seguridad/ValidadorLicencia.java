package infraestructura.seguridad;

import com.restaurante.shared.seguridad.SoporteCifradoLicencia;

/**
 * Wrapper legacy de {@link SoporteCifradoLicencia} para preservar compatibilidad con el paquete original.
 */
public final class ValidadorLicencia {

    private final SoporteCifradoLicencia delegado;

    private ValidadorLicencia(SoporteCifradoLicencia delegado) {
        this.delegado = delegado;
    }

    public static ValidadorLicencia getInstancia() {
        return new ValidadorLicencia(SoporteCifradoLicencia.getInstancia());
    }

    public static synchronized void recargar() {
        SoporteCifradoLicencia.recargar();
    }

    public String cifrarDato(String textoPlano) {
        return delegado.cifrarDato(textoPlano);
    }

    public String descifrarDato(String textoCifrado) {
        return delegado.descifrarDato(textoCifrado);
    }

    public boolean isDatoCifrado(String texto) {
        return delegado.isDatoCifrado(texto);
    }

    public boolean isActiva() {
        return delegado.isActiva();
    }

    public String getIdLicencia() {
        return delegado.getIdLicencia();
    }

    public String getRif() {
        return delegado.getRif();
    }

    public String getNombreEmpresa() {
        return delegado.getNombreEmpresa();
    }

    public int getMaxMesas() {
        return delegado.getMaxMesas();
    }

    public String getVencimiento() {
        return delegado.getVencimiento();
    }

    public String getErrorMensaje() {
        return delegado.getErrorMensaje();
    }
}
