package com.restaurante.instalador;

import java.util.List;

/**
 * Ejecuta secuencialmente un plan de etapas reportando progreso.
 * Se detiene de inmediato en la primera falla y marca las siguientes como OMITIDA.
 */
public final class EjecutorInstalacion {

    @FunctionalInterface
    public interface AccionEtapa {
        String ejecutar(EtapaInstalacion etapa) throws Exception;
    }

    @FunctionalInterface
    public interface ListenerProgreso {
        void onProgreso(int indice, int total, EtapaInstalacion etapa, EstadoEtapa estado, String detalle);
    }

    private EjecutorInstalacion() {
    }

    public static ResultadoEjecucion ejecutar(
            List<EtapaInstalacion> etapas,
            AccionEtapa accion,
            ListenerProgreso listener
    ) {
        int total = etapas.size();
        int completadas = 0;
        String rutaRespaldo = null;

        for (int i = 0; i < total; i++) {
            EtapaInstalacion etapa = etapas.get(i);
            listener.onProgreso(i, total, etapa, EstadoEtapa.EN_CURSO, etapa.descripcionInicial());
            try {
                String detalle = accion.ejecutar(etapa);
                if ("RESPALDO_BD".equals(etapa.codigo()) && detalle != null && detalle.endsWith(".sql")) {
                    rutaRespaldo = detalle;
                }
                completadas++;
                listener.onProgreso(i, total, etapa, EstadoEtapa.LISTO,
                        detalle != null && !detalle.isBlank() ? detalle : "Completado");
            } catch (Exception ex) {
                String msg = ex.getMessage() != null && !ex.getMessage().isBlank()
                        ? ex.getMessage()
                        : ex.getClass().getSimpleName();
                listener.onProgreso(i, total, etapa, EstadoEtapa.ERROR, msg);
                for (int j = i + 1; j < total; j++) {
                    listener.onProgreso(j, total, etapas.get(j), EstadoEtapa.OMITIDA,
                            "No ejecutada por error previo.");
                }
                String prefijo = "RESPALDO_BD".equals(etapa.codigo())
                        ? "Operación detenida por seguridad: no se borró la base de datos. "
                        : "Operación detenida por seguridad: ";
                return new ResultadoEjecucion(
                        false,
                        completadas,
                        total,
                        etapa.codigo(),
                        prefijo + msg,
                        rutaRespaldo,
                        "Revise el detalle anterior o guarde el diagnóstico para soporte."
                );
            }
        }

        return new ResultadoEjecucion(
                true,
                completadas,
                total,
                null,
                "Proceso completado correctamente en " + EvaluadorEntorno.RUTA_FIJA_WINDOWS + ".",
                rutaRespaldo,
                "Acceso inicial en instalación nueva: usuario admin / clave admin."
        );
    }
}
