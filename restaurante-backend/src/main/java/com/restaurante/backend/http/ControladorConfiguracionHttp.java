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
import javax.imageio.ImageIO;

/** Endpoints REST para datos de empresa, parámetros operativos y actualización de tasa oficial. */
public final class ControladorConfiguracionHttp {

    private static final int MAX_BYTES_LOGO = 2 * 1024 * 1024;
    private static final int MAX_BASE64_LEN = ((MAX_BYTES_LOGO + 2) / 3) * 4 + 16;
    private static final Path CARPETA_LOGOS = Path.of("config").toAbsolutePath().normalize();
    private final ServicioConfiguracionBackend servicioConfiguracion;

    public ControladorConfiguracionHttp(ServicioConfiguracionBackend servicioConfiguracion) {
        this.servicioConfiguracion = servicioConfiguracion;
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
    }

    private void consultarEmpresa(Context ctx) {
        ctx.status(200).json(requerirServicio().consultarEmpresa());
    }

    private void actualizarEmpresa(Context ctx) {
        ServicioConfiguracionBackend servicio = requerirServicio();
        SolicitudActualizarEmpresaDto sol = leerBody(ctx, SolicitudActualizarEmpresaDto.class,
                "El cuerpo JSON de datos de empresa es obligatorio");
        ctx.status(200).json(servicio.actualizarEmpresa(sol));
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

    private void subirLogo(Context ctx) {
        requerirServicio();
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
            Files.createDirectories(CARPETA_LOGOS);
            String nombreArchivo = "logo_empresa" + ext;
            Path destino = CARPETA_LOGOS.resolve(nombreArchivo).normalize();
            if (!destino.startsWith(CARPETA_LOGOS)) {
                throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "Ruta de destino inválida");
            }
            Path tmp = Files.createTempFile(CARPETA_LOGOS, "logo_", ".tmp");
            try {
                Files.write(tmp, bytes);
                try {
                    Files.move(tmp, destino, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                } catch (AtomicMoveNotSupportedException ex) {
                    Files.move(tmp, destino, StandardCopyOption.REPLACE_EXISTING);
                }
            } finally {
                Files.deleteIfExists(tmp);
            }
            ctx.status(200).json(new RespuestaLogoDto("config/" + nombreArchivo, null));
        } catch (IOException ex) {
            throw new ExcepcionApi(CodigoErrorApi.SERVICIO_NO_DISPONIBLE,
                    "No se pudo guardar el logo en el servidor: " + ex.getMessage());
        }
    }

    private void descargarLogo(Context ctx) {
        var empresa = requerirServicio().consultarEmpresa();
        String logoPath = empresa.logoPath();
        if (logoPath == null || logoPath.isBlank()) {
            ctx.status(404).json(new RespuestaLogoDto("", ""));
            return;
        }
        Path p = Path.of(logoPath).toAbsolutePath().normalize();
        String nombre = p.getFileName() != null ? p.getFileName().toString().toLowerCase() : "";
        boolean extPermitida = nombre.endsWith(".png") || nombre.endsWith(".jpg") || nombre.endsWith(".jpeg");
        if (!p.startsWith(CARPETA_LOGOS) || !extPermitida || !Files.isRegularFile(p)) {
            ctx.status(404).json(new RespuestaLogoDto("", ""));
            return;
        }
        try {
            long size = Files.size(p);
            if (size <= 0 || size > MAX_BYTES_LOGO) {
                ctx.status(404).json(new RespuestaLogoDto("", ""));
                return;
            }
            byte[] bytes = Files.readAllBytes(p);
            if (detectarExtensionImagen(bytes) == null) {
                ctx.status(404).json(new RespuestaLogoDto("", ""));
                return;
            }
            ctx.status(200).json(new RespuestaLogoDto("config/" + p.getFileName(), Base64.getEncoder().encodeToString(bytes)));
        } catch (IOException ex) {
            throw new ExcepcionApi(CodigoErrorApi.SERVICIO_NO_DISPONIBLE,
                    "No se pudo leer el logo del servidor: " + ex.getMessage());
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
        try {
            BufferedImage img = ImageIO.read(new ByteArrayInputStream(bytes));
            return img != null && img.getWidth() > 0 && img.getHeight() > 0;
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
