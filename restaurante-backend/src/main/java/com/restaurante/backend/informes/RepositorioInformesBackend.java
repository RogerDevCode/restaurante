package com.restaurante.backend.informes;

import com.restaurante.shared.dto.SolicitudInformeDto;

/** Fuente de datos de los informes gerenciales: una tabla formateada por tipo y rango. */
@FunctionalInterface
public interface RepositorioInformesBackend {
    InformeTabla obtener(SolicitudInformeDto solicitud);
}
