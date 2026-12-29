package com.restaurante.backend.http;

import io.javalin.config.RoutesConfig;
import io.javalin.http.Context;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/** Controlador que sirve las interfaces web PWA (Comandera, KDS Cocina y Gerencia) desde el backend unificado. */
public final class ControladorWebPwaHttp {

    private final String pwaHtml;
    private final String cocinaHtml;
    private final String gerenciaHtml;
    private final String serviceWorkerJs;

    public ControladorWebPwaHttp() {
        this.pwaHtml = cargarRecurso("web/pwa.html");
        this.cocinaHtml = cargarRecurso("web/cocina.html");
        this.gerenciaHtml = cargarRecurso("web/gerencia.html");
        this.serviceWorkerJs = cargarRecurso("web/service-worker.js");
    }

    public void registrar(RoutesConfig routes) {
        routes.get("/", ctx -> responder(ctx, "text/html; charset=UTF-8", pwaHtml), RolRuta.PUBLICO);
        routes.get("/cocina", ctx -> responder(ctx, "text/html; charset=UTF-8", cocinaHtml), RolRuta.PUBLICO);
        routes.get("/gerencia", ctx -> responder(ctx, "text/html; charset=UTF-8", gerenciaHtml), RolRuta.PUBLICO);
        routes.get("/service-worker.js", ctx -> responder(ctx, "application/javascript; charset=UTF-8", serviceWorkerJs), RolRuta.PUBLICO);
        routes.get("/manifest.json", ctx -> responder(ctx, "application/json; charset=UTF-8",
                "{\"name\":\"Comandera Restaurante 2026\",\"short_name\":\"Comandera\",\"start_url\":\"/\","
                        + "\"display\":\"standalone\",\"background_color\":\"#0b1120\",\"theme_color\":\"#0ea5e9\"}"),
                RolRuta.PUBLICO);
    }

    private static final String CSP_PWA =
            "default-src 'self'; script-src 'self' 'unsafe-inline'; style-src 'self' 'unsafe-inline'; "
                    + "img-src 'self' data:; connect-src 'self'; object-src 'none'; base-uri 'self'; frame-ancestors 'none'";

    private static void responder(Context ctx, String contentType, String contenido) {
        ctx.header("Cache-Control", "no-cache, no-store, must-revalidate");
        ctx.header("X-Content-Type-Options", "nosniff");
        if (contentType != null && contentType.startsWith("text/html")) {
            ctx.header("Content-Security-Policy", CSP_PWA);
        }
        ctx.contentType(contentType).result(contenido);
    }

    private static String cargarRecurso(String ruta) {
        try (InputStream is = ControladorWebPwaHttp.class.getClassLoader().getResourceAsStream(ruta)) {
            if (is == null) {
                throw new IllegalStateException("Recurso web no encontrado en classpath: " + ruta);
            }
            return new String(is.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new IllegalStateException("Error leyendo recurso web " + ruta, ex);
        }
    }
}
