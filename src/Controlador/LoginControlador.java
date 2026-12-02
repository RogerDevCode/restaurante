package Controlador;

import Modelo.AutenticacionRepositorio;
import Modelo.ErrorAplicacionException;
import Modelo.LoginDao;
import Modelo.Usuario;
import Servicio.AutenticacionServicio;
import java.util.Optional;
import java.util.function.Supplier;

/** Coordina el caso de uso de inicio de sesión entre la vista y el servicio/repositorio. */
public final class LoginControlador {
    private final AutenticacionServicio servicio;
    private final AutenticacionRepositorio repositorioDirecto;
    private final Supplier<Runnable> preparadorCierreSesion;

    public LoginControlador() {
        this(new AutenticacionServicio(new LoginDao()));
    }

    public LoginControlador(AutenticacionServicio servicio) {
        if (servicio == null) {
            throw ErrorAplicacionException.validacion("El servicio de autenticación es obligatorio.");
        }
        this.servicio = servicio;
        this.repositorioDirecto = null;
        this.preparadorCierreSesion = null;
    }

    public LoginControlador(AutenticacionRepositorio repositorioDirecto, Runnable accionCierreSesion) {
        this(repositorioDirecto, () -> accionCierreSesion != null ? accionCierreSesion : () -> {});
    }

    public LoginControlador(AutenticacionRepositorio repositorioDirecto, Supplier<Runnable> preparadorCierreSesion) {
        if (repositorioDirecto == null) {
            throw ErrorAplicacionException.validacion("El repositorio de autenticación es obligatorio.");
        }
        this.servicio = null;
        this.repositorioDirecto = repositorioDirecto;
        this.preparadorCierreSesion = preparadorCierreSesion;
    }

    public Optional<Usuario> autenticar(String correo, String clave) {
        if (repositorioDirecto != null) {
            if (correo == null || correo.trim().isEmpty() || clave == null || clave.isEmpty()) {
                throw ErrorAplicacionException.validacion("El correo y la contraseña son obligatorios.");
            }
            return repositorioDirecto.autenticar(correo.trim(), clave);
        }
        return servicio.autenticar(correo, clave);
    }

    /** Coordina el caso de uso para consumidores migrados al modelo Usuario. */
    public Optional<Usuario> autenticarUsuario(String correo, String clave) {
        return autenticar(correo, clave);
    }

    public Runnable desvincularSesionActiva() {
        if (preparadorCierreSesion == null) {
            return () -> {};
        }
        Runnable remoto = preparadorCierreSesion.get();
        return remoto != null ? remoto : () -> {};
    }

    public void cerrarSesionActiva() {
        desvincularSesionActiva().run();
    }
}
