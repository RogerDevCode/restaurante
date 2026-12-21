package Servicio;

import Modelo.ErrorAplicacionException;
import Modelo.Platos;
import Modelo.PlatosRepositorio;
import com.restaurante.shared.catalogo.ReglasCatalogo;
import com.restaurante.shared.error.ExcepcionApi;
import com.restaurante.shared.finanzas.CalculadoraMonetariaPedido;
import java.math.BigDecimal;
import java.util.List;

/** Casos de uso del menú diario de platos con autorización y reglas monetarias. */
public final class PlatosServicio {
    private final PlatosRepositorio repositorio;
    private final PoliticaAcceso politica;

    public PlatosServicio(PlatosRepositorio repositorio) {
        this(repositorio, new PoliticaAcceso(new Modelo.Usuario(0, "Sistema", "admin", "admin", RolesSistema.ADMINISTRADOR)));
    }

    public PlatosServicio(PlatosRepositorio repositorio, PoliticaAcceso politica) {
        if (repositorio == null || politica == null) {
            throw ErrorAplicacionException.validacion("El repositorio y la política de platos son obligatorios.");
        }
        this.repositorio = repositorio;
        this.politica = politica;
    }

    public List<Platos> listarPorFecha(String nombre, String fecha) {
        exigir(PoliticaAcceso.Accion.CONSULTAR_PLATOS);
        if (nombre == null) {
            throw ErrorAplicacionException.validacion("El filtro del menú es obligatorio.");
        }
        validarFecha(fecha);
        List<Platos> lista = repositorio.listarPorFecha(nombre.trim(), fecha);
        if (lista == null || lista.isEmpty()) {
            return lista != null ? lista : java.util.Collections.emptyList();
        }
        List<Platos> ordenada = new java.util.ArrayList<>(lista);
        ordenada.sort(java.util.Comparator
                .comparing(Platos::isFavorito, java.util.Comparator.reverseOrder())
                .thenComparing(p -> p.getRankingTotal() != null ? p.getRankingTotal() : BigDecimal.ZERO, java.util.Comparator.reverseOrder())
                .thenComparing(Platos::getCategoriaNombre, java.util.Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER))
                .thenComparing(p -> p.getNombre() != null ? p.getNombre() : "", String.CASE_INSENSITIVE_ORDER)
        );
        return ordenada;
    }

    public List<Platos> listarPlatosParaVenta(String nombre, String fecha) {
        exigir(PoliticaAcceso.Accion.CONSULTAR_PLATOS);
        if (nombre == null) {
            throw ErrorAplicacionException.validacion("El filtro del menú es obligatorio.");
        }
        validarFecha(fecha);
        List<Platos> lista = repositorio.listarPlatosParaVenta(nombre.trim(), fecha);
        if (lista == null || lista.isEmpty()) {
            return lista != null ? lista : java.util.Collections.emptyList();
        }
        List<Platos> ordenada = new java.util.ArrayList<>(lista);
        ordenada.sort(java.util.Comparator
                .comparing(Platos::isFavorito, java.util.Comparator.reverseOrder())
                .thenComparing(p -> p.getRankingTotal() != null ? p.getRankingTotal() : BigDecimal.ZERO, java.util.Comparator.reverseOrder())
                .thenComparing(Platos::getCategoriaNombre, java.util.Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER))
                .thenComparing(p -> p.getNombre() != null ? p.getNombre() : "", String.CASE_INSENSITIVE_ORDER)
        );
        return ordenada;
    }

    public boolean registrar(Platos plato) {
        return registrar(plato, null);
    }

    public boolean registrar(Platos plato, BigDecimal tasa) {
        exigir(PoliticaAcceso.Accion.GESTIONAR_PLATOS);
        validarDatos(plato);
        String nombre = plato.getNombre().trim();
        if (repositorio.buscarActivoPorNombre(nombre).isPresent()) {
            throw ErrorAplicacionException.validacion(
                    "Ya existe el plato '" + nombre + "'. Selecciónelo en la tabla y use Editar para modificarlo.");
        }
        return repositorio.registrar(normalizar(plato, tasa));
    }

    public boolean modificar(Platos plato) {
        return modificar(plato, null);
    }

    public boolean modificar(Platos plato, BigDecimal tasa) {
        exigir(PoliticaAcceso.Accion.GESTIONAR_PLATOS);
        validarDatos(plato);
        if (plato.getId() <= 0) {
            throw ErrorAplicacionException.validacion("Selecciona un plato válido para modificar.");
        }
        return repositorio.modificar(normalizar(plato, tasa));
    }

    public Modelo.ResultadoActualizacionPrecios modificarProductoYRecalcularPendientes(Platos plato, String usuario) {
        return modificarProductoYRecalcularPendientes(plato, null, usuario);
    }

    public Modelo.ResultadoActualizacionPrecios modificarProductoYRecalcularPendientes(Platos plato, BigDecimal tasa, String usuario) {
        exigir(PoliticaAcceso.Accion.GESTIONAR_PLATOS);
        validarDatos(plato);
        if (plato.getId() <= 0) {
            throw ErrorAplicacionException.validacion("Selecciona un plato válido para modificar.");
        }
        return repositorio.modificarProductoYRecalcularPendientes(normalizar(plato, tasa), usuario);
    }

    public int contarPedidosAbiertosConPlato(int idPlato) {
        exigir(PoliticaAcceso.Accion.GESTIONAR_PLATOS);
        return repositorio.contarPedidosAbiertosConPlato(idPlato);
    }

    public boolean desactivar(int id) {
        exigir(PoliticaAcceso.Accion.GESTIONAR_PLATOS);
        if (id <= 0) {
            throw ErrorAplicacionException.validacion("Selecciona un plato válido para desactivar.");
        }
        return repositorio.desactivar(id);
    }

    public boolean reactivar(int id) {
        exigir(PoliticaAcceso.Accion.GESTIONAR_PLATOS);
        if (id <= 0) {
            throw ErrorAplicacionException.validacion("Selecciona un plato válido para reactivar.");
        }
        return repositorio.reactivar(id);
    }

    public java.util.List<Platos> listarInactivos() {
        exigir(PoliticaAcceso.Accion.GESTIONAR_PLATOS);
        return repositorio.listarInactivos();
    }

    public boolean eliminar(int id) {
        return desactivar(id);
    }

    private void exigir(PoliticaAcceso.Accion accion) {
        if (!politica.permite(accion)) {
            throw ErrorAplicacionException.validacion("Tu rol no permite realizar esta acción.");
        }
    }

    private void validarDatos(Platos plato) {
        if (plato == null) {
            throw ErrorAplicacionException.validacion("El nombre del plato es obligatorio.");
        }
        try {
            ReglasCatalogo.validarNombrePlato(plato.getNombre());
            if (plato.getMonedaBase() == null || plato.getMonedaBase().trim().isEmpty()) {
                throw ErrorAplicacionException.validacion("Debe indicar la moneda base del plato (USD o VES).");
            }
            CalculadoraMonetariaPedido.validarMoneda(plato.getMonedaBase());
            validarPrecio(plato.getPrecioDecimal());
            ReglasCatalogo.validarFechaMenu(plato.getFecha());
        } catch (ExcepcionApi ex) {
            throw ErrorAplicacionException.validacion(ex.getMessage());
        }
    }

    private void validarPrecio(BigDecimal precio) {
        try {
            ReglasCatalogo.validarPrecioPrimarioPlato(precio);
        } catch (ExcepcionApi ex) {
            throw ErrorAplicacionException.validacion(ex.getMessage());
        }
    }

    private void validarFecha(String fecha) {
        try {
            ReglasCatalogo.validarFechaMenu(fecha);
        } catch (ExcepcionApi ex) {
            throw ErrorAplicacionException.validacion(ex.getMessage());
        }
    }

    private Platos normalizar(Platos plato, BigDecimal tasa) {
        String moneda = plato.getMonedaBase().trim().toUpperCase(java.util.Locale.ROOT);

        Platos normalizado = new Platos(
                plato.getId(), plato.getNombre().trim(), plato.getPrecioDecimal(), plato.getFecha());
        normalizado.setAplicaIva(plato.isAplicaIva());
        normalizado.setIdCategoria(plato.getIdCategoria());
        normalizado.setCategoriaNombre(plato.getCategoriaNombre());
        normalizado.setCategoriaColor(plato.getCategoriaColor());
        normalizado.setFavorito(plato.isFavorito());
        normalizado.setOculto(plato.isOculto());
        normalizado.setRankingTotal(plato.getRankingTotal());
        normalizado.setMonedaBase(moneda);
        normalizado.setControlaStock(plato.isControlaStock());
        normalizado.setStockActual(plato.isControlaStock() ? plato.getStockActual() : 0);
        normalizado.setStockMinimo(plato.isControlaStock() ? Math.max(0, plato.getStockMinimo()) : 0);
        normalizado.setEnviarCocina(plato.getEnviarCocina());
        normalizado.setCategoriaVaACocina(plato.isCategoriaVaACocina());

        if (!normalizado.isAplicaIva()) {
            normalizado.setPrecioIncluyeIva(Boolean.FALSE);
        } else {
            if (plato.getPrecioIncluyeIva() == null) {
                throw ErrorAplicacionException.validacion("Debe indicar si el precio del plato incluye IVA.");
            }
            normalizado.setPrecioIncluyeIva(plato.getPrecioIncluyeIva());
        }

        BigDecimal precioPrimario = plato.getPrecioDecimal().setScale(2, java.math.RoundingMode.HALF_UP);
        if ("VES".equals(moneda)) {
            normalizado.setPrecioVes(precioPrimario);
            if (plato.getPrecioUsd() != null && plato.getPrecioUsd().signum() > 0) {
                normalizado.setPrecioUsd(plato.getPrecioUsd().setScale(2, java.math.RoundingMode.HALF_UP));
            } else if (tasa != null && tasa.compareTo(BigDecimal.ZERO) > 0) {
                normalizado.setPrecioUsd(precioPrimario.divide(tasa, 2, java.math.RoundingMode.HALF_UP));
            }
        } else {
            normalizado.setPrecioUsd(precioPrimario);
            if (plato.getPrecioVes() != null && plato.getPrecioVes().signum() > 0) {
                normalizado.setPrecioVes(plato.getPrecioVes().setScale(2, java.math.RoundingMode.HALF_UP));
            } else if (tasa != null && tasa.compareTo(BigDecimal.ZERO) > 0) {
                normalizado.setPrecioVes(precioPrimario.multiply(tasa).setScale(2, java.math.RoundingMode.HALF_UP));
            }
        }

        boolean clasificado = plato.isPrecioClasificado()
                || (normalizado.getMonedaBase() != null && normalizado.getPrecioUsd() != null
                    && normalizado.getPrecioVes() != null && normalizado.getPrecioIncluyeIva() != null);
        normalizado.setPrecioClasificado(clasificado);

        return normalizado;
    }

    public boolean esAptoParaVenta(Platos plato) {
        if (plato == null || !plato.isPrecioClasificado()) {
            return false;
        }
        String moneda = plato.getMonedaBase();
        if (!"USD".equalsIgnoreCase(moneda) && !"VES".equalsIgnoreCase(moneda)) {
            return false;
        }
        BigDecimal precioPrimario = "VES".equalsIgnoreCase(moneda) ? plato.getPrecioVes() : plato.getPrecioUsd();
        if (precioPrimario == null || precioPrimario.signum() <= 0 || precioPrimario.scale() > 2) {
            return false;
        }
        if (plato.getPrecioIncluyeIva() == null) {
            return false;
        }
        if (!plato.isAplicaIva() && Boolean.TRUE.equals(plato.getPrecioIncluyeIva())) {
            return false;
        }
        return true;
    }
}
