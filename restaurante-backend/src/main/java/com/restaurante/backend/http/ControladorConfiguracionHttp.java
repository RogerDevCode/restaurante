package com.restaurante.backend.http;

import com.restaurante.backend.configuracion.ServicioConfiguracionBackend;
import com.restaurante.shared.dto.RespuestaLogoDto;
import com.restaurante.shared.dto.SolicitudActualizarConfiguracionDto;
import com.restaurante.shared.dto.SolicitudActualizarEmpresaDto;
import com.restaurante.shared.dto.SolicitudActualizarTasaDto;
import com.restaurante.shared.dto.SolicitudSubirLogoDto;
import com.restaurante.shared.dto.UsuarioSesionDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import io.javalin.http.Context;
import io.javalin.router.JavalinDefaultRoutingApi;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Base64;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;

/** Endpoints REST para datos de empresa, parámetros operativos y actualización de tasa oficial. */
public final class ControladorConfiguracionHttp {

    private static final int MAX_BYTES_LOGO = 2 * 1024 * 1024;
    private static final int MAX_BASE64_LEN = ((MAX_BYTES_LOGO + 2) / 3) * 4 + 16;
    private static final int MAX_DIMENSION_LOGO_PX = 4096;
    private static final List<String> EXTENSIONES_LOGO = List.of(".png", ".jpg", ".jpeg");
    private final ServicioConfiguracionBackend servicioConfiguracion;
    private final Path carpetaLogos;

    public ControladorConfiguracionHttp(ServicioConfiguracionBackend servicioConfiguracion) {
        this(servicioConfiguracion, Path.of("config"));
    }

    public ControladorConfiguracionHttp(ServicioConfiguracionBackend servicioConfiguracion, Path carpetaLogos) {
        this.servicioConfiguracion = servicioConfiguracion;
        this.carpetaLogos = Objects.requireNonNull(carpetaLogos, "carpetaLogos es obligatorio")
                .toAbsolutePath().normalize();
    }

    public void registrar(JavalinDefaultRoutingApi routes) {
        routes.get("/api/v1/empresa", this::consultarEmpresa, RolRuta.AUTENTICADO);
        routes.put("/api/v1/empresa", this::actualizarEmpresa, RolRuta.EDITAR_CONFIGURACION);

        routes.get("/api/v1/configuracion", this::consultarConfiguracion, RolRuta.AUTENTICADO);
        routes.put("/api/v1/configuracion", this::actualizarConfiguracion, RolRuta.EDITAR_CONFIGURACION);
        routes.get("/api/v1/configuracion/logo", this::descargarLogo, RolRuta.AUTENTICADO);
        routes.post("/api/v1/configuracion/logo", this::subirLogo, RolRuta.EDITAR_CONFIGURACION);
        routes.get("/api/v1/configuracion/indicaciones-cocina", this::consultarIndicacionesCocina,
                RolRuta.PEDIDOS_HIBRIDO);

        routes.get("/api/v1/tasa-cambio", this::consultarTasa, RolRuta.AUTENTICADO);
        routes.put("/api/v1/tasa-cambio", this::actualizarTasa, RolRuta.EDITAR_CONFIGURACION);

        routes.get("/api/v1/tasa-cambio-secundaria", this::consultarTasaSecundaria, RolRuta.AUTENTICADO);
        routes.put("/api/v1/tasa-cambio-secundaria", this::guardarTasaSecundaria, RolRuta.AUTENTICADO);
        routes.delete("/api/v1/tasa-cambio-secundaria", this::eliminarTasaSecundaria, RolRuta.AUTENTICADO);
        routes.post("/api/v1/tasa-cambio-secundaria/modo", this::cambiarModoTasa, RolRuta.AUTENTICADO);
    }

    private void consultarEmpresa(Context ctx) {
        ctx.status(200).json(requerirServicio().consultarEmpresa());
    }

    private void actualizarEmpresa(Context ctx) {
        ServicioConfiguracionBackend servicio = requerirServicio();
        SolicitudActualizarEmpresaDto sol = leerBody(ctx, SolicitudActualizarEmpresaDto.class,
                "El cuerpo JSON de datos de empresa es obligatorio");
        validarLogoPathSeguro(sol.logoPath());
        ctx.status(200).json(servicio.actualizarEmpresa(sol));
    }

    private static void validarLogoPathSeguro(String logoPath) {
        if (logoPath == null || logoPath.isBlank()) {
            return;
        }
        String norm = logoPath.trim().replace('\\', '/').toLowerCase(Locale.ROOT);
        boolean canonico = norm.equals("config/logo_empresa.png")
                || norm.equals("config/logo_empresa.jpg")
                || norm.equals("config/logo_empresa.jpeg");
        if (!canonico) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                    "Ruta de logo inválida: solo se permiten 'config/logo_empresa.png', '.jpg' o '.jpeg'");
        }
    }

    private void consultarConfiguracion(Context ctx) {
        ctx.status(200).json(requerirServicio().consultarConfiguracionOperativa());
    }

    private void consultarIndicacionesCocina(Context ctx) {
        ctx.status(200).json(requerirServicio().obtenerIndicacionesCocina());
    }

    private void actualizarConfiguracion(Context ctx) {
        ServicioConfiguracionBackend servicio = requerirServicio();
        SolicitudActualizarConfiguracionDto sol = leerBody(ctx, SolicitudActualizarConfiguracionDto.class,
                "El cuerpo JSON de configuración operativa es obligatorio");
        ctx.status(200).json(servicio.actualizarConfiguracionOperativa(sol));
    }

    private void consultarTasa(Context ctx) {
        ctx.status(200).json(requerirServicio().consultarEstadoTasaCambio());
    }

    private void actualizarTasa(Context ctx) {
        ServicioConfiguracionBackend servicio = requerirServicio();
        SolicitudActualizarTasaDto sol = leerBody(ctx, SolicitudActualizarTasaDto.class,
                "El cuerpo JSON de actualización de tasa es obligatorio");
        UsuarioSesionDto sesion = ManejadorAccesoHttp.sesionActual(ctx);
        String actor = sesion != null ? sesion.nombre() : "Sistema";
        ctx.status(200).json(servicio.actualizarTasa(sol, actor));
    }

    private void consultarTasaSecundaria(Context ctx) {
        ServicioConfiguracionBackend srv = requerirServicio();
        UsuarioSesionDto sesion = ManejadorAccesoHttp.sesionActual(ctx);
        if (sesion != null) {
            srv.validarAccesoTasaSecundaria(sesion, ManejadorAccesoHttp.tokenSupervisorActual(ctx));
        }
        ctx.status(200).json(srv.consultarTasaSecundaria());
    }

    private void guardarTasaSecundaria(Context ctx) {
        ServicioConfiguracionBackend srv = requerirServicio();
        UsuarioSesionDto sesion = ManejadorAccesoHttp.sesionActual(ctx);
        srv.validarAccesoTasaSecundaria(sesion, ManejadorAccesoHttp.tokenSupervisorActual(ctx));
        com.restaurante.shared.dto.TasaSecundariaDto sol = leerBody(
                ctx, com.restaurante.shared.dto.TasaSecundariaDto.class,
                "El cuerpo JSON de tasa secundaria es obligatorio");
        if (!sol.configurada() || sol.tasa() == null) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "Indique una tasa secundaria válida mayor que cero.");
        }
        String actor = sesion != null ? sesion.nombre() : "Sistema";
        ctx.status(200).json(srv.guardarTasaSecundaria(sol.tasa(), actor));
    }

    private void eliminarTasaSecundaria(Context ctx) {
        ServicioConfiguracionBackend srv = requerirServicio();
        UsuarioSesionDto sesion = ManejadorAccesoHttp.sesionActual(ctx);
        srv.validarAccesoTasaSecundaria(sesion, ManejadorAccesoHttp.tokenSupervisorActual(ctx));
        ctx.status(200).json(srv.eliminarTasaSecundaria());
    }

    private void cambiarModoTasa(Context ctx) {
        ServicioConfiguracionBackend srv = requerirServicio();
        UsuarioSesionDto sesion = ManejadorAccesoHttp.sesionActual(ctx);
        srv.validarAccesoTasaSecundaria(sesion, ManejadorAccesoHttp.tokenSupervisorActual(ctx));
        com.restaurante.shared.dto.SolicitudCambiarModoTasaDto sol = leerBody(
                ctx, com.restaurante.shared.dto.SolicitudCambiarModoTasaDto.class,
                "El cuerpo JSON del modo de tasa es obligatorio");
        String actor = sesion != null ? sesion.nombre() : "Sistema";
        ctx.status(200).json(srv.cambiarModoTasa(sol.activarTasaSecundaria(), actor));
    }

    private void subirLogo(Context ctx) {
        ServicioConfiguracionBackend servicio = requerirServicio();
        SolicitudSubirLogoDto sol = leerBody(ctx, SolicitudSubirLogoDto.class,
                "El cuerpo JSON del logo es obligatorio");
        if (sol.contenidoBase64().isEmpty()) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El contenido Base64 del logo es obligatorio");
        }
        if (sol.contenidoBase64().length() > MAX_BASE64_LEN) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El logo excede el tamaño máximo permitido (2 MB)");
        }
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(sol.contenidoBase64());
        } catch (IllegalArgumentException ex) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "Contenido Base64 inválido para el logo");
        }
        if (bytes.length == 0 || bytes.length > MAX_BYTES_LOGO) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El logo debe pesar entre 1 byte y 2 MB");
        }
        String ext = detectarExtensionImagen(bytes);
        if (ext == null || !esImagenDecodificable(bytes)) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "Solo se permiten imágenes PNG o JPEG válidas");
        }
        try {
            Files.createDirectories(carpetaLogos);
            Path carpetaReal = carpetaLogos.toRealPath();
            String nombreArchivo = "logo_empresa" + ext;
            Path destino = carpetaReal.resolve(nombreArchivo).normalize();
            if (!destino.startsWith(carpetaReal) || Files.isSymbolicLink(destino)) {
                throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "Ruta de destino inválida");
            }
            Path tmp = Files.createTempFile(carpetaReal, "logo_", ".tmp");
            try {
                Files.write(tmp, bytes);
                try {
                    Files.move(tmp, destino, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                } catch (AtomicMoveNotSupportedException ex) {
                    Files.move(tmp, destino, StandardCopyOption.REPLACE_EXISTING);
                }
                for (String otraExt : EXTENSIONES_LOGO) {
                    if (!otraExt.equals(ext)) {
                        Files.deleteIfExists(carpetaReal.resolve("logo_empresa" + otraExt));
                    }
                }
            } finally {
                Files.deleteIfExists(tmp);
            }
            String rutaRelativa = "config/" + nombreArchivo;
            servicio.actualizarLogoPath(rutaRelativa);
            ctx.status(200).json(new RespuestaLogoDto(rutaRelativa, null));
        } catch (IOException ex) {
            throw new ExcepcionApi(CodigoErrorApi.SERVICIO_NO_DISPONIBLE,
                    "No se pudo guardar el logo en el servidor");
        }
    }

    private void descargarLogo(Context ctx) {
        var empresa = requerirServicio().consultarEmpresa();
        String logoPath = empresa.logoPath();
        if (logoPath == null || logoPath.isBlank()) {
            ctx.status(404).json(new RespuestaLogoDto("", ""));
            return;
        }
        String norm = logoPath.trim().replace('\\', '/');
        if (!norm.startsWith("config/")) {
            ctx.status(404).json(new RespuestaLogoDto("", ""));
            return;
        }
        String nombreArchivo = norm.substring("config/".length());
        if (nombreArchivo.isEmpty() || nombreArchivo.contains("/") || nombreArchivo.contains("..")) {
            ctx.status(404).json(new RespuestaLogoDto("", ""));
            return;
        }
        try {
            if (!Files.isDirectory(carpetaLogos)) {
                ctx.status(404).json(new RespuestaLogoDto("", ""));
                return;
            }
            Path carpetaReal = carpetaLogos.toRealPath();
            Path p = carpetaReal.resolve(nombreArchivo).normalize();
            if (!p.startsWith(carpetaReal) || Files.isSymbolicLink(p) || !Files.isRegularFile(p)) {
                ctx.status(404).json(new RespuestaLogoDto("", ""));
                return;
            }
            Path real = p.toRealPath();
            String nombre = real.getFileName() != null ? real.getFileName().toString().toLowerCase(Locale.ROOT) : "";
            boolean extPng = nombre.endsWith(".png");
            boolean extJpg = nombre.endsWith(".jpg") || nombre.endsWith(".jpeg");
            if (!real.startsWith(carpetaReal) || (!extPng && !extJpg)) {
                ctx.status(404).json(new RespuestaLogoDto("", ""));
                return;
            }
            long size = Files.size(real);
            if (size <= 0 || size > MAX_BYTES_LOGO) {
                ctx.status(404).json(new RespuestaLogoDto("", ""));
                return;
            }
            byte[] bytes = Files.readAllBytes(real);
            String extDetectada = detectarExtensionImagen(bytes);
            boolean magicCoincide = (extPng && ".png".equals(extDetectada)) || (extJpg && ".jpg".equals(extDetectada));
            if (!magicCoincide || !esImagenDecodificable(bytes)) {
                ctx.status(404).json(new RespuestaLogoDto("", ""));
                return;
            }
            ctx.status(200).json(new RespuestaLogoDto("config/" + real.getFileName(), Base64.getEncoder().encodeToString(bytes)));
        } catch (IOException ex) {
            throw new ExcepcionApi(CodigoErrorApi.SERVICIO_NO_DISPONIBLE,
                    "No se pudo leer el logo del servidor");
        }
    }

    private static String detectarExtensionImagen(byte[] bytes) {
        if (bytes.length >= 8
                && (bytes[0] & 0xFF) == 0x89 && bytes[1] == 'P' && bytes[2] == 'N' && bytes[3] == 'G'
                && bytes[4] == 0x0D && bytes[5] == 0x0A && bytes[6] == 0x1A && bytes[7] == 0x0A) {
            return ".png";
        }
        if (bytes.length >= 3
                && (bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xD8 && (bytes[2] & 0xFF) == 0xFF) {
            return ".jpg";
        }
        return null;
    }

    private static boolean esImagenDecodificable(byte[] bytes) {
        try (ImageInputStream iis = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            if (iis == null) {
                return false;
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(iis);
            if (!readers.hasNext()) {
                return false;
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(iis, true, true);
                int w = reader.getWidth(0);
                int h = reader.getHeight(0);
                if (w <= 0 || h <= 0 || w > MAX_DIMENSION_LOGO_PX || h > MAX_DIMENSION_LOGO_PX) {
                    return false;
                }
                BufferedImage img = reader.read(0);
                return img != null && img.getWidth() > 0 && img.getHeight() > 0;
            } finally {
                reader.dispose();
            }
        } catch (IOException ex) {
            return false;
        }
    }

    private ServicioConfiguracionBackend requerirServicio() {
        if (servicioConfiguracion == null) {
            throw new ExcepcionApi(CodigoErrorApi.SERVICIO_NO_DISPONIBLE,
                    "Servicio de configuración no disponible: base de datos sin configurar");
        }
        return servicioConfiguracion;
    }

    private static <T> T leerBody(Context ctx, Class<T> tipo, String mensajeVacio) {
        String body = ctx.body();
        if (body.isBlank() || "null".equals(body.trim())) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, mensajeVacio);
        }
        return ctx.bodyAsClass(tipo);
    }
}
