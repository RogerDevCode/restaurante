package com.restaurante.backend.informes;

import com.restaurante.shared.dto.FormatoInforme;
import com.restaurante.shared.dto.SolicitudInformeDto;

import java.util.Objects;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Emisión de informes: obtiene la tabla, la renderiza en el formato pedido y deja constancia auditable en el log. */
public final class ServicioInformesBackend {
    private static final Logger LOGGER = Logger.getLogger(ServicioInformesBackend.class.getName());

    private final RepositorioInformesBackend repositorio;

    public ServicioInformesBackend(RepositorioInformesBackend repositorio) {
        this.repositorio = Objects.requireNonNull(repositorio, "repositorio de informes es obligatorio");
    }

    public byte[] generar(SolicitudInformeDto solicitud, String usuarioEmisor) {
        Objects.requireNonNull(solicitud, "solicitud de informe es obligatoria");
        String emisor = usuarioEmisor == null || usuarioEmisor.isBlank() ? "desconocido" : usuarioEmisor.trim();
        InformeTabla tabla = repositorio.obtener(solicitud);
        byte[] contenido = solicitud.formato() == FormatoInforme.PDF
                ? GeneradorPdfInforme.generar(tabla, solicitud, emisor)
                : GeneradorCsvInforme.generar(tabla, solicitud, emisor);
        LOGGER.log(Level.INFO, "INFORME_EMITIDO usuario={0} tipo={1} desde={2} hasta={3} formato={4} filas={5} bytes={6}",
                new Object[]{emisor, solicitud.tipo(), solicitud.desde(), solicitud.hasta(),
                        solicitud.formato(), tabla.filas().size(), contenido.length});
        return contenido;
    }

    public static String tipoContenido(FormatoInforme formato) {
        return formato == FormatoInforme.PDF ? "application/pdf" : "text/csv; charset=UTF-8";
    }
}
