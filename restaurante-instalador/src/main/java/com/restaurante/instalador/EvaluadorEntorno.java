package com.restaurante.instalador;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Árbol de decisiones puro para instalar o actualizar Restaurante 2026
 * únicamente en C:\Restaurant-CAPIP_Sistemas sobre Windows 10/11 (64-bit).
 */
public final class EvaluadorEntorno {

    public static final String RUTA_FIJA_WINDOWS = "C:\\Restaurant-CAPIP_Sistemas";
    public static final int JAVA_MINIMO = 21;

    private EvaluadorEntorno() {
    }

    public static ResultadoPrechequeo evaluar(SnapshotEntorno s) {
        List<ItemChequeo> chequeos = new ArrayList<>();

        boolean esWin10O11 = esWindows10O11(s.osNombre());
        if (esWin10O11 && s.os64Bits()) {
            chequeos.add(new ItemChequeo("SO", "Sistema operativo", EstadoChequeo.OK,
                    s.osNombre() + " (64 bits)"));
        } else {
            String detalle = !esWin10O11
                    ? "Detectado: " + s.osNombre() + ". Este instalador requiere Windows 10 u 11."
                    : "Detectado: " + s.osNombre() + " de 32 bits. Se requiere edición de 64 bits.";
            chequeos.add(new ItemChequeo("SO", "Sistema operativo", EstadoChequeo.ERROR, detalle));
        }

        if (s.javaFeatureVersion() >= JAVA_MINIMO) {
            chequeos.add(new ItemChequeo("JAVA", "Java 21 o superior", EstadoChequeo.OK,
                    s.javaDetalle() != null && !s.javaDetalle().isBlank()
                            ? s.javaDetalle()
                            : "Java " + s.javaFeatureVersion()));
        } else {
            chequeos.add(new ItemChequeo("JAVA", "Java 21 o superior", EstadoChequeo.ERROR,
                    "Se detectó Java " + s.javaFeatureVersion()
                            + ". Instale Java " + JAVA_MINIMO + " LTS y vuelva a ejecutar."));
        }

        if (s.mysqlServicioActivo() && s.mysqlPuertoResponde()) {
            chequeos.add(new ItemChequeo("MYSQL", "MySQL activo", EstadoChequeo.OK,
                    "Servicio MySQL en ejecución (puerto " + s.mysqlPuerto() + ")"));
        } else {
            String motivo = !s.mysqlServicioActivo()
                    ? "No se detectó un servicio MySQL en ejecución."
                    : "El servicio está activo pero el puerto " + s.mysqlPuerto() + " no responde.";
            chequeos.add(new ItemChequeo("MYSQL", "MySQL activo", EstadoChequeo.ERROR,
                    motivo + " Inicie MySQL y vuelva a intentar."));
        }

        boolean dentroDeRutaFija = estaDentroDeRutaFija(s.rutaEjecucion());
        if (!dentroDeRutaFija) {
            chequeos.add(new ItemChequeo("RUTA", "Ubicación de ejecución", EstadoChequeo.OK,
                    "Destino fijo: " + RUTA_FIJA_WINDOWS));
        } else {
            chequeos.add(new ItemChequeo("RUTA", "Ubicación de ejecución", EstadoChequeo.ERROR,
                    "Ejecute el instalador fuera de " + RUTA_FIJA_WINDOWS + " (por ejemplo, desde Descargas)."));
        }

        if (s.paqueteIntegro()) {
            chequeos.add(new ItemChequeo("PAQUETE", "Integridad del paquete", EstadoChequeo.OK,
                    "v" + s.versionPaquete() + " · Esquema BD V" + s.esquemaPaquete() + " (SHA-256 OK)"));
        } else {
            chequeos.add(new ItemChequeo("PAQUETE", "Integridad del paquete", EstadoChequeo.ERROR,
                    "El paquete está incompleto o alterado. Descárguelo nuevamente."));
        }

        boolean hayBloqueoPrevio = chequeos.stream().anyMatch(c -> c.estado() == EstadoChequeo.ERROR);
        if (hayBloqueoPrevio) {
            return new ResultadoPrechequeo(
                    EscenarioInstalacion.ABORTAR,
                    chequeos,
                    "No es posible continuar todavía",
                    "Corrija los requisitos marcados en rojo y vuelva a ejecutar este instalador. No se modificó ningún archivo ni la base de datos.",
                    "Cerrar",
                    false
            );
        }

        if (!s.carpetaDestinoExiste() || s.carpetaDestinoVacia()) {
            return new ResultadoPrechequeo(
                    EscenarioInstalacion.NUEVA,
                    chequeos,
                    "Instalación nueva detectada",
                    "Se instalará Restaurante 2026 v" + s.versionPaquete() + " (BD V" + s.esquemaPaquete()
                            + ") en " + RUTA_FIJA_WINDOWS + ". En el siguiente paso validará la conexión a MySQL.",
                    "Continuar e Instalar",
                    true
            );
        }

        if (!s.envExiste() || !s.bdConTablas()) {
            chequeos.add(new ItemChequeo("ESTADO", "Instalación previa", EstadoChequeo.ERROR,
                    "La carpeta " + RUTA_FIJA_WINDOWS + " existe pero falta .env o la base de datos está incompleta."));
            return new ResultadoPrechequeo(
                    EscenarioInstalacion.INSTALACION_INCOMPLETA,
                    chequeos,
                    "Instalación previa incompleta",
                    "Se encontró una carpeta previa en " + RUTA_FIJA_WINDOWS
                            + " sin configuración válida. Por seguridad no se modificó nada; contacte a soporte.",
                    "Cerrar",
                    false
            );
        }

        String verInst = s.versionInstalada() != null ? s.versionInstalada() : "desconocida";
        int esqInst = s.esquemaInstalado() != null ? s.esquemaInstalado() : 0;

        int cmpVersion = compararVersiones(verInst, s.versionPaquete());
        if (esqInst > s.esquemaPaquete() || cmpVersion > 0) {
            chequeos.add(new ItemChequeo("ESTADO", "Compatibilidad de versión", EstadoChequeo.ERROR,
                    "Instalada v" + verInst + " (V" + esqInst + ") > Paquete v"
                            + s.versionPaquete() + " (V" + s.esquemaPaquete() + ")"));
            return new ResultadoPrechequeo(
                    EscenarioInstalacion.ABORTAR,
                    chequeos,
                    "No se permite bajar de versión",
                    "Este paquete es anterior a la versión instalada (v" + verInst + " / BD V" + esqInst
                            + "). Utilice un instalador igual o más reciente.",
                    "Cerrar",
                    false
            );
        }

        if (s.appEnEjecucion()) {
            chequeos.add(new ItemChequeo("APP", "Aplicación abierta", EstadoChequeo.ADVERTENCIA,
                    "Restaurante 2026 está abierto. Se cerrará de forma segura antes de actualizar."));
        } else {
            chequeos.add(new ItemChequeo("APP", "Aplicación cerrada", EstadoChequeo.OK,
                    "No se detectaron ventanas ni servidor en uso."));
        }

        if (s.licenciaExistente() != null) {
            chequeos.add(construirChequeoLicenciaExistente(s.licenciaExistente()));
        }

        if (esqInst == s.esquemaPaquete() && cmpVersion == 0) {
            return new ResultadoPrechequeo(
                    EscenarioInstalacion.MISMA_VERSION_REPARAR,
                    chequeos,
                    "La misma versión ya está instalada",
                    "Restaurante 2026 v" + verInst + " (BD V" + esqInst
                            + ") ya está en " + RUTA_FIJA_WINDOWS
                            + ". Puede reparar archivos ejecutables sin tocar sus ventas ni su configuración.",
                    "Reparar archivos",
                    true
            );
        }

        return new ResultadoPrechequeo(
                EscenarioInstalacion.ACTUALIZAR,
                chequeos,
                "Actualizar instalación existente",
                "Se actualizará de v" + verInst + " (BD V" + esqInst + ") a v"
                        + s.versionPaquete() + " (BD V" + s.esquemaPaquete()
                        + "). Se realizará respaldo previo y se conservarán ventas, .env, licencia y facturas.",
                "Continuar y Actualizar",
                true
        );
    }

    private static ItemChequeo construirChequeoLicenciaExistente(DatosLicencia lic) {
        String mesasTxt = lic.maxMesas() <= 0 ? "Mesas ilimitadas" : "Hasta " + lic.maxMesas() + " mesas";
        String empresa = lic.nombreEmpresa() != null && !lic.nombreEmpresa().isBlank()
                ? lic.nombreEmpresa() : "Sin razón social";
        String rif = lic.rif() != null && !lic.rif().isBlank() ? lic.rif() : "Sin RIF";
        String vence = lic.vencimiento() != null && !lic.vencimiento().isBlank() ? lic.vencimiento() : "Desconocido";

        if (lic.valida()) {
            String detalle = empresa + " · RIF " + rif + " · Vence: " + vence + " · " + mesasTxt;
            return new ItemChequeo("LICENCIA", "Licencia actual instalada", EstadoChequeo.OK, detalle);
        }
        String err = lic.mensajeError() != null && !lic.mensajeError().isBlank()
                ? lic.mensajeError() : "Licencia inválida o vencida.";
        String detalle = (lic.nombreEmpresa() != null && !lic.nombreEmpresa().isBlank()
                ? empresa + " · RIF " + rif + " · " : "")
                + err + " (puede actualizarla ahora o conservarla)";
        return new ItemChequeo("LICENCIA", "Licencia actual instalada", EstadoChequeo.ADVERTENCIA, detalle);
    }

    private static boolean esWindows10O11(String osNombre) {
        if (osNombre == null) {
            return false;
        }
        String n = osNombre.trim().toLowerCase(Locale.ROOT);
        return n.startsWith("windows 10") || n.startsWith("windows 11");
    }

    private static boolean estaDentroDeRutaFija(String ruta) {
        if (ruta == null || ruta.isBlank()) {
            return false;
        }
        String norm = ruta.replace('/', '\\').toLowerCase(Locale.ROOT);
        String base = RUTA_FIJA_WINDOWS.toLowerCase(Locale.ROOT);
        while (norm.endsWith("\\") && norm.length() > 3) {
            norm = norm.substring(0, norm.length() - 1);
        }
        return norm.equals(base) || norm.startsWith(base + "\\");
    }

    private static int compararVersiones(String a, String b) {
        int[] pa = parsearSemver(a);
        int[] pb = parsearSemver(b);
        for (int i = 0; i < 3; i++) {
            int c = Integer.compare(pa[i], pb[i]);
            if (c != 0) {
                return c;
            }
        }
        return 0;
    }

    private static int[] parsearSemver(String v) {
        int[] r = {0, 0, 0};
        if (v == null || v.isBlank()) {
            return r;
        }
        String limpio = v.trim();
        if (limpio.startsWith("v") || limpio.startsWith("V")) {
            limpio = limpio.substring(1);
        }
        String[] partes = limpio.split("\\.");
        for (int i = 0; i < Math.min(3, partes.length); i++) {
            String digitos = partes[i].replaceAll("[^0-9]", "");
            if (!digitos.isEmpty()) {
                r[i] = Integer.parseInt(digitos);
            }
        }
        return r;
    }
}
