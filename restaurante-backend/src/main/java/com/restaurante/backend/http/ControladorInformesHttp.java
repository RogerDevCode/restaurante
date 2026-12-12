package com.restaurante.backend.http;

import com.restaurante.backend.informes.ServicioInformesBackend;
import com.restaurante.shared.dto.FormatoInforme;
import com.restaurante.shared.dto.SolicitudInformeDto;
import com.restaurante.shared.dto.TipoInforme;
import com.restaurante.shared.dto.UsuarioSesionDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import io.javalin.http.Context;
import io.javalin.router.JavalinDefaultRoutingApi;

import java.io.ByteArrayInputStream;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;

/** Endpoints de informes gerenciales: descarga CSV/PDF con rol de historial; la emisión queda registrada en el servicio. */
public final class ControladorInformesHttp {
    private final ServicioInformesBackend servicio;

    public ControladorInformesHttp(ServicioInformesBackend servicio) {
        this.servicio = servicio;
    }

    public void registrar(JavalinDefaultRoutingApi routes) {
        routes.get("/api/v1/informes/{tipo}", this::descargar, RolRuta.CONSULTAR_HISTORIAL);
    }

    private void descargar(Context ctx) {
        if (servicio == null) {
            throw new ExcepcionApi(CodigoErrorApi.SERVICIO_NO_DISPONIBLE, "El módulo de informes no está disponible.");
        }
        TipoInforme tipo = parsearTipo(ctx.pathParam("tipo"));
        FormatoInforme formato = parsearFormato(ctx.queryParam("formato"));
        LocalDate desde = parsearFecha(ctx.queryParam("desde"), "desde");
        LocalDate hasta = parsearFecha(ctx.queryParam("hasta"), "hasta");
        var solicitud = new SolicitudInformeDto(tipo, desde, hasta, formato);
        UsuarioSesionDto sesion = ManejadorAccesoHttp.sesionActual(ctx);
        String usuario = sesion != null ? sesion.nombre() : "desconocido";
        byte[] contenido = servicio.generar(solicitud, usuario);
        ctx.contentType(ServicioInformesBackend.tipoContenido(formato));
        ctx.header("Content-Disposition", "attachment; filename=\"" + solicitud.nombreArchivo() + "\"");
        ctx.result(new ByteArrayInputStream(contenido));
    }

    private static TipoInforme parsearTipo(String raw) {
        try {
            return TipoInforme.valueOf(raw == null ? "" : raw.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "Tipo de informe inválido: " + raw);
        }
    }

    private static FormatoInforme parsearFormato(String raw) {
        try {
            return FormatoInforme.valueOf(raw == null ? "" : raw.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "Formato de informe inválido (use csv o pdf): " + raw);
        }
    }

    private static LocalDate parsearFecha(String raw, String campo) {
        if (raw == null || raw.isBlank()) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "Debe indicar la fecha '" + campo + "' (AAAA-MM-DD).");
        }
        try {
            return LocalDate.parse(raw.trim());
        } catch (DateTimeParseException ex) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "Fecha '" + campo + "' inválida (AAAA-MM-DD): " + raw);
        }
    }
}
