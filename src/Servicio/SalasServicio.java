package Servicio;

import Modelo.ErrorAplicacionException;
import Modelo.Salas;
import Modelo.SalasRepositorio;
import com.restaurante.shared.catalogo.ReglasCatalogo;
import com.restaurante.shared.error.ExcepcionApi;
import java.util.List;

/** Casos de uso de salas con autorización y validación antes de tocar persistencia. */
public final class SalasServicio {
    private final SalasRepositorio repositorio;
    private final PoliticaAcceso politica;

    public SalasServicio(SalasRepositorio repositorio) {
        this(repositorio, new PoliticaAcceso(new Modelo.Usuario(0, "Sistema", "admin", "admin", RolesSistema.ADMINISTRADOR)));
    }

    public SalasServicio(SalasRepositorio repositorio, PoliticaAcceso politica) {
        if (repositorio == null || politica == null) {
            throw ErrorAplicacionException.validacion("El repositorio y la política de salas son obligatorios.");
        }
        this.repositorio = repositorio;
        this.politica = politica;
    }

    public List<Salas> listar() {
        exigir(PoliticaAcceso.Accion.CONSULTAR_SALAS);
        return repositorio.listar();
    }

    public boolean registrar(Salas sala) {
        exigir(PoliticaAcceso.Accion.GESTIONAR_SALAS);
        return repositorio.registrar(validarYNormalizar(sala));
    }

    public boolean modificar(Salas sala) {
        exigir(PoliticaAcceso.Accion.GESTIONAR_SALAS);
        Salas normalizada = validarYNormalizar(sala);
        if (normalizada.getId() <= 0) {
            throw ErrorAplicacionException.validacion("Selecciona una sala válida para modificar.");
        }
        return repositorio.modificar(normalizada);
    }

    public boolean eliminar(int id) {
        exigir(PoliticaAcceso.Accion.GESTIONAR_SALAS);
        if (id <= 0) {
            throw ErrorAplicacionException.validacion("Selecciona una sala válida para eliminar.");
        }
        return repositorio.eliminar(id);
    }

    private void exigir(PoliticaAcceso.Accion accion) {
        if (!politica.permite(accion)) {
            throw ErrorAplicacionException.validacion("Tu rol no permite realizar esta acción.");
        }
    }

    private Salas validarYNormalizar(Salas sala) {
        if (sala == null) {
            throw ErrorAplicacionException.validacion("El nombre de la sala es obligatorio.");
        }
        try {
            String nombre = ReglasCatalogo.validarNombreSala(sala.getNombre());
            int mesas = ReglasCatalogo.validarMesasSala(sala.getMesas());
            String tipo = ReglasCatalogo.normalizarTipoSala(sala.getTipo());
            return new Salas(sala.getId(), nombre, mesas, tipo);
        } catch (ExcepcionApi ex) {
            throw ErrorAplicacionException.validacion(ex.getMessage());
        }
    }
}
