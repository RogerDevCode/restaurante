package com.restaurante.swing.cliente;

import Modelo.Config;
import Modelo.ConfigClaves;
import Modelo.ConfiguracionRepositorio;
import Modelo.ErrorAplicacionException;
import Modelo.ModoSalidaTicket;
import Modelo.ResultadoActualizacionPrecios;
import com.restaurante.shared.dto.ConfiguracionOperativaDto;
import com.restaurante.shared.dto.SolicitudMutarBloqueoCobroDto;
import com.restaurante.shared.dto.EmpresaConfigDto;
import com.restaurante.shared.dto.EstadoTasaCambioDto;
import com.restaurante.shared.dto.RespuestaLogoDto;
import com.restaurante.shared.dto.ResultadoTasaCambioDto;
import com.restaurante.shared.dto.SolicitudActualizarConfiguracionDto;
import com.restaurante.shared.dto.SolicitudActualizarEmpresaDto;
import com.restaurante.shared.dto.SolicitudActualizarTasaDto;
import com.restaurante.shared.dto.SolicitudSubirLogoDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;

import javax.swing.SwingUtilities;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Adaptador HTTP remoto de empresa, parámetros operativos clave-valor y tasa oficial para Swing.
 * Evita llamadas de red bloqueantes cuando se consulta caché de vigencia desde el EDT.
 */
public final class AdaptadorConfiguracionHttp
        implements ConfiguracionRepositorio, Servicio.ServicioSwitchTasaSecundaria {

    private static final Logger LOGGER = Logger.getLogger(AdaptadorConfiguracionHttp.class.getName());

    private final ClienteHttpBackend cliente;
    private final Supplier<String> proveedorToken;
    private final AtomicReference<EstadoTasaCambioDto> estadoTasaCache = new AtomicReference<>();
    private final AtomicReference<Map<String, Instant>> fechasOperativasCache = new AtomicReference<>(Map.of());

    public AdaptadorConfiguracionHttp(ClienteHttpBackend cliente, Supplier<String> proveedorToken) {
        this.cliente = Objects.requireNonNull(cliente, "cliente es obligatorio");
        this.proveedorToken = Objects.requireNonNull(proveedorToken, "proveedorToken es obligatorio");
    }

    public Config cargarEmpresa() {
        try {
            EmpresaConfigDto dto = cliente.consultarEmpresa(requerirToken());
            return aModeloConfig(dto);
        } catch (ExcepcionApi ex) {
            throw traducirExcepcion(ex);
        }
    }

    public Config guardarEmpresa(Config candidata) {
        if (candidata == null) {
            throw ErrorAplicacionException.validacion("Los datos de configuración son obligatorios.");
        }
        try {
            SolicitudActualizarEmpresaDto sol = new SolicitudActualizarEmpresaDto(
                    candidata.getId(),
                    candidata.getRif(),
                    candidata.getNombre(),
                    candidata.getTelefono(),
                    candidata.getDireccion(),
                    candidata.getMensaje(),
                    candidata.getIvaPorcentaje(),
                    candidata.getLogoPath(),
                    candidata.getClienteDefaultNombre(),
                    candidata.getClienteDefaultDocumento(),
                    candidata.getMesesRetencionPedidos(),
                    candidata.isImprimirLogoTicket(),
                    candidata.getImpresoraTickets(),
                    candidata.getModoSalidaTickets() != null
                            ? candidata.getModoSalidaTickets().name()
                            : ModoSalidaTicket.TERMICA_DIRECTA.name(),
                    candidata.getModoAtencion()
            );
            EmpresaConfigDto respuesta = cliente.actualizarEmpresa(requerirToken(), sol);
            return aModeloConfig(respuesta);
        } catch (ExcepcionApi ex) {
            throw traducirExcepcion(ex);
        }
    }

    public ConfiguracionOperativaDto cargarOperativas() {
        try {
            return consultarOperativasConCacheFechas();
        } catch (ExcepcionApi ex) {
            throw traducirExcepcion(ex);
        }
    }

    public EstadoTasaCambioDto consultarEstadoTasaCambio() {
        try {
            EstadoTasaCambioDto dto = cliente.consultarTasaCambio(requerirToken());
            estadoTasaCache.set(dto);
            return dto;
        } catch (ExcepcionApi ex) {
            throw traducirExcepcion(ex);
        }
    }

    public boolean estaTasaDesactualizadaSeguroEdt() {
        if (SwingUtilities.isEventDispatchThread()) {
            EstadoTasaCambioDto cache = estadoTasaCache.get();
            return cache == null || cache.desactualizada();
        }
        return consultarEstadoTasaCambio().desactualizada();
    }

    public int contarPedidosAbiertosTasa() {
        return consultarEstadoTasaCambio().pedidosAbiertosAfectados();
    }

    public ResultadoActualizacionPrecios actualizarTasaYRecalcular(BigDecimal tasaNueva, String idempotencyKey) {
        try {
            String key = (idempotencyKey == null || idempotencyKey.isBlank())
                    ? UUID.randomUUID().toString()
                    : idempotencyKey.trim();
            ResultadoTasaCambioDto res = cliente.actualizarTasaCambio(
                    requerirToken(),
                    new SolicitudActualizarTasaDto(tasaNueva, key)
            );
            estadoTasaCache.set(new EstadoTasaCambioDto(res.tasaNueva(), Instant.now(), false, 0));
            return new ResultadoActualizacionPrecios(
                    null,
                    res.pedidosRecalculados(),
                    res.totalAnteriorVes(),
                    res.totalNuevoVes(),
                    res.pedidosAfectados(),
                    0
            );
        } catch (ExcepcionApi ex) {
            throw traducirExcepcion(ex);
        }
    }

    @Override
    public String obtener(String clave, String valorPorDefecto) {
        if (clave == null || clave.isBlank()) {
            return valorPorDefecto;
        }
        String limpia = clave.trim();
        try {
            if (ConfigClaves.TASA_DOLAR.equals(limpia)) {
                BigDecimal tasa = consultarEstadoTasaCambio().tasaDolar();
                return tasa != null ? tasa.toPlainString() : valorPorDefecto;
            }
            if (ConfigClaves.TASA_DOLAR_SECUNDARIA.equals(limpia)) {
                var dto = cliente.consultarTasaSecundaria(requerirToken());
                return (dto != null && dto.configurada() && dto.tasa() != null)
                        ? dto.tasa().toPlainString() : valorPorDefecto;
            }
            ConfiguracionOperativaDto cfg = consultarOperativasConCacheFechas();
            return cfg.valores().getOrDefault(limpia, valorPorDefecto);
        } catch (RuntimeException ex) {
            LOGGER.log(Level.WARNING, "Aviso consultando clave remota '" + limpia + "': " + ex.getMessage());
            return valorPorDefecto;
        }
    }

    @Override
    public String obtenerEstrictamente(String clave, String valorPorDefecto) {
        Integer idPedido = idPedidoDeBloqueo(clave);
        if (idPedido == null) {
            return ConfiguracionRepositorio.super.obtenerEstrictamente(clave, valorPorDefecto);
        }
        try {
            String valor = cliente.consultarBloqueoCobro(requerirToken(), idPedido).valor();
            return valor != null ? valor : valorPorDefecto;
        } catch (ExcepcionApi ex) {
            throw traducirExcepcion(ex);
        }
    }

    @Override
    public boolean compararYActualizar(String clave, String valorEsperado, String valorNuevo) {
        Integer idPedido = idPedidoDeBloqueo(clave);
        if (idPedido == null) {
            return ConfiguracionRepositorio.super.compararYActualizar(clave, valorEsperado, valorNuevo);
        }
        try {
            return cliente.mutarBloqueoCobro(requerirToken(), idPedido,
                    new SolicitudMutarBloqueoCobroDto(valorEsperado, valorNuevo)).aplicado();
        } catch (ExcepcionApi ex) {
            throw traducirExcepcion(ex);
        }
    }

    @Override
    public boolean compararYEliminar(String clave, String valorEsperado) {
        Integer idPedido = idPedidoDeBloqueo(clave);
        if (idPedido == null) {
            return ConfiguracionRepositorio.super.compararYEliminar(clave, valorEsperado);
        }
        try {
            return cliente.mutarBloqueoCobro(requerirToken(), idPedido,
                    new SolicitudMutarBloqueoCobroDto(valorEsperado, null)).aplicado();
        } catch (ExcepcionApi ex) {
            throw traducirExcepcion(ex);
        }
    }

    private static Integer idPedidoDeBloqueo(String clave) {
        if (clave == null || !clave.startsWith(Servicio.GestorBloqueoCobro.PREFIJO_CLAVE)) return null;
        String sufijo = clave.substring(Servicio.GestorBloqueoCobro.PREFIJO_CLAVE.length()).trim();
        try {
            int id = Integer.parseInt(sufijo);
            return id > 0 ? id : null;
        } catch (NumberFormatException ex) {
            throw ErrorAplicacionException.validacion("La clave del lease de cobro no contiene un pedido válido.");
        }
    }

    @Override
    public void guardar(String clave, String valor) {
        if (clave == null || clave.isBlank()) {
            throw ErrorAplicacionException.validacion("La clave de configuración es obligatoria.");
        }
        String limpia = clave.trim();
        if (ConfigClaves.TASA_DOLAR_SECUNDARIA.equals(limpia)) {
            try {
                BigDecimal tasa = new BigDecimal(valor != null ? valor.trim() : "");
                cliente.guardarTasaSecundaria(requerirToken(), tasa);
                return;
            } catch (NumberFormatException ex) {
                throw ErrorAplicacionException.validacion("La tasa secundaria debe ser un número válido mayor que cero.");
            } catch (ExcepcionApi ex) {
                throw traducirExcepcion(ex);
            }
        }
        guardarVarios(Map.of(limpia, valor != null ? valor : ""));
    }

    @Override
    public Map<String, String> obtenerTodos() {
        Map<String, String> salida = new LinkedHashMap<>();
        try {
            ConfiguracionOperativaDto cfg = consultarOperativasConCacheFechas();
            salida.putAll(cfg.valores());
        } catch (RuntimeException ex) {
            LOGGER.log(Level.WARNING, "Aviso consultando configuración operativa remota: " + ex.getMessage());
        }
        try {
            EstadoTasaCambioDto tasa = consultarEstadoTasaCambio();
            if (tasa.tasaDolar() != null) {
                salida.put(ConfigClaves.TASA_DOLAR, tasa.tasaDolar().toPlainString());
            }
        } catch (RuntimeException ex) {
            LOGGER.log(Level.FINE, "Aviso consultando tasa remota en obtenerTodos: " + ex.getMessage());
        }
        return salida;
    }

    @Override
    public void guardarVarios(Map<String, String> configuraciones) {
        if (configuraciones == null || configuraciones.isEmpty()) {
            return;
        }
        try {
            ConfiguracionOperativaDto actualizada = cliente.actualizarConfiguracion(
                    requerirToken(),
                    new SolicitudActualizarConfiguracionDto(configuraciones)
            );
            if (!actualizada.actualizadoEn().isEmpty()) {
                fechasOperativasCache.set(actualizada.actualizadoEn());
            }
        } catch (ExcepcionApi ex) {
            throw traducirExcepcion(ex);
        }
    }

    @Override
    public boolean existe(String clave) {
        return obtener(clave, null) != null;
    }

    @Override
    public void eliminar(String clave) {
        if (clave != null && ConfigClaves.TASA_DOLAR_SECUNDARIA.equals(clave.trim())) {
            try {
                cliente.eliminarTasaSecundaria(requerirToken());
                return;
            } catch (ExcepcionApi ex) {
                throw traducirExcepcion(ex);
            }
        }
        throw new UnsupportedOperationException("La eliminación de claves operativas no está expuesta en cliente remoto.");
    }

    @Override
    public com.restaurante.shared.dto.TasaSecundariaDto consultarEstado(String tokenSupervisor) {
        try {
            return cliente.consultarTasaSecundaria(requerirToken(), tokenSupervisor);
        } catch (ExcepcionApi ex) {
            throw traducirExcepcion(ex);
        }
    }

    @Override
    public com.restaurante.shared.dto.TasaSecundariaDto guardarTasaSecundaria(
            BigDecimal tasa, String actor, String tokenSupervisor) {
        try {
            var res = cliente.guardarTasaSecundaria(requerirToken(), tasa, tokenSupervisor);
            if (res != null && res.tasaSecundariaActiva()) {
                invalidarCacheTasa();
            }
            return res;
        } catch (ExcepcionApi ex) {
            throw traducirExcepcion(ex);
        }
    }

    @Override
    public com.restaurante.shared.dto.TasaSecundariaDto eliminarTasaSecundaria(String tokenSupervisor) {
        try {
            return cliente.eliminarTasaSecundaria(requerirToken(), tokenSupervisor);
        } catch (ExcepcionApi ex) {
            throw traducirExcepcion(ex);
        }
    }

    @Override
    public com.restaurante.shared.dto.TasaSecundariaDto cambiarModoTasa(
            boolean activarTasaSecundaria, String actor, String tokenSupervisor) {
        try {
            var res = cliente.cambiarModoTasaSecundaria(requerirToken(), activarTasaSecundaria, tokenSupervisor);
            invalidarCacheTasa();
            return res;
        } catch (ExcepcionApi ex) {
            throw traducirExcepcion(ex);
        }
    }

    private void invalidarCacheTasa() {
        estadoTasaCache.set(null);
    }

    @Override
    public Timestamp obtenerFechaActualizacion(String clave) {
        if (clave == null || clave.isBlank()) {
            return null;
        }
        String limpia = clave.trim();
        if (ConfigClaves.TASA_DOLAR.equals(limpia)) {
            EstadoTasaCambioDto dto = SwingUtilities.isEventDispatchThread()
                    ? estadoTasaCache.get()
                    : consultarEstadoTasaCambio();
            return (dto != null && dto.actualizadoEn() != null) ? Timestamp.from(dto.actualizadoEn()) : null;
        }
        try {
            Instant instante = SwingUtilities.isEventDispatchThread()
                    ? fechasOperativasCache.get().get(limpia)
                    : consultarOperativasConCacheFechas().actualizadoEn().get(limpia);
            return instante != null ? Timestamp.from(instante) : null;
        } catch (ExcepcionApi ex) {
            throw traducirExcepcion(ex);
        }
    }

    public String subirLogo(Path archivo) {
        Objects.requireNonNull(archivo, "archivo es obligatorio");
        try {
            byte[] bytes = Files.readAllBytes(archivo);
            String b64 = Base64.getEncoder().encodeToString(bytes);
            RespuestaLogoDto resp = cliente.subirLogo(requerirToken(),
                    new SolicitudSubirLogoDto(archivo.getFileName().toString(), b64));
            return resp != null ? resp.logoPath() : "";
        } catch (IOException ex) {
            throw new ErrorAplicacionException("No se pudo leer el archivo de logo: " + ex.getMessage(), ex);
        } catch (ExcepcionApi ex) {
            throw traducirExcepcion(ex);
        }
    }

    public Path descargarLogoCacheado() {
        try {
            RespuestaLogoDto resp = cliente.descargarLogo(requerirToken());
            if (resp == null || resp.contenidoBase64() == null || resp.contenidoBase64().isBlank()) {
                return null;
            }
            byte[] bytes = Base64.getDecoder().decode(resp.contenidoBase64());
            String nombre = resp.logoPath() != null ? resp.logoPath().toLowerCase() : "";
            String ext = nombre.endsWith(".jpg") || nombre.endsWith(".jpeg") ? ".jpg" : ".png";
            Path carpeta = Path.of("config");
            Files.createDirectories(carpeta);
            Path destino = carpeta.resolve("logo_remoto_cache" + ext);
            Files.write(destino, bytes);
            return destino;
        } catch (ExcepcionApi ex) {
            if (ex.getCodigo() == CodigoErrorApi.NO_ENCONTRADO) {
                return null;
            }
            throw traducirExcepcion(ex);
        } catch (IOException ex) {
            throw new ErrorAplicacionException("No se pudo guardar el caché local del logo: " + ex.getMessage(), ex);
        }
    }

    private ConfiguracionOperativaDto consultarOperativasConCacheFechas() {
        ConfiguracionOperativaDto cfg = cliente.consultarConfiguracion(requerirToken());
        fechasOperativasCache.set(cfg.actualizadoEn());
        return cfg;
    }

    private String requerirToken() {
        String token = proveedorToken.get();
        if (token == null || token.isBlank()) {
            throw new ErrorAplicacionException("No hay sesión activa con el servidor backend.",
                    new ExcepcionApi(CodigoErrorApi.NO_AUTORIZADO, "No hay sesión activa con el servidor backend."));
        }
        return token.trim();
    }

    private static Config aModeloConfig(EmpresaConfigDto dto) {
        Config c = new Config(
                dto.id(),
                dto.rif(),
                dto.nombre(),
                dto.telefono(),
                dto.direccion(),
                dto.mensaje(),
                dto.tasaDolar(),
                dto.ivaPorcentaje(),
                dto.logoPath()
        );
        c.setClienteDefaultNombre(dto.clienteDefaultNombre());
        c.setClienteDefaultDocumento(dto.clienteDefaultDocumento());
        c.setMesesRetencionPedidos(dto.mesesRetencionPedidos());
        c.setImprimirLogoTicket(dto.imprimirLogoTicket());
        c.setImpresoraTickets(dto.impresoraTickets());
        c.setModoSalidaTickets(ModoSalidaTicket.desdeCodigo(dto.modoSalidaTickets()));
        c.setModoAtencion(dto.modoAtencion());
        return c;
    }

    private static ErrorAplicacionException traducirExcepcion(ExcepcionApi ex) {
        if (ex.getCodigo() == CodigoErrorApi.VALIDACION) {
            return ErrorAplicacionException.validacion(ex.getMessage());
        }
        return new ErrorAplicacionException(ex.getMessage(), ex);
    }
}
