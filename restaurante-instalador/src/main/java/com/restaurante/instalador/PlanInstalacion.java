package com.restaurante.instalador;

import java.util.ArrayList;
import java.util.List;

/**
 * Genera el plan ordenado de etapas para cada rama del árbol de decisiones.
 * Regla de seguridad invariable: cuando hay BD previa que reiniciar o actualizar,
 * el respaldo SQL verificado ocurre SIEMPRE antes de tocar datos o binarios.
 */
public final class PlanInstalacion {

    private PlanInstalacion() {
    }

    public static List<EtapaInstalacion> construirEtapas(
            EscenarioInstalacion escenario,
            ModoInstalacion modo,
            boolean respaldarYReiniciarBd,
            boolean appEnEjecucion
    ) {
        List<EtapaInstalacion> etapas = new ArrayList<>();

        if (escenario == EscenarioInstalacion.ACTUALIZAR) {
            if (appEnEjecucion) {
                etapas.add(new EtapaInstalacion("CERRAR_APP", "Cerrar aplicación abierta",
                        "Deteniendo ventanas y servidor de forma segura."));
            }
            etapas.add(new EtapaInstalacion("RESPALDO_BD", "Respaldar y verificar BD actual",
                    "Si el respaldo falla, se cancela sin modificar nada."));
            etapas.add(new EtapaInstalacion("BACKUP_BINARIOS", "Guardar versión anterior",
                    "Respaldo rápido en backup_anterior\\ para reversión."));
            etapas.add(new EtapaInstalacion("ACTUALIZAR_BINARIOS", "Actualizar ejecutables y scripts",
                    "Se conservan .env, licencia.lic, facturas y PDFs."));
            etapas.add(new EtapaInstalacion("MIGRAR_BD", "Actualizar esquema de base de datos",
                    "Aplicando migraciones y comprobando registros."));
            etapas.add(new EtapaInstalacion("ACCESO_INFORME", "Acceso directo e informe final",
                    "Actualizando icono único y guardando reporte en Escritorio."));
            return List.copyOf(etapas);
        }

        if (escenario == EscenarioInstalacion.MISMA_VERSION_REPARAR) {
            if (appEnEjecucion) {
                etapas.add(new EtapaInstalacion("CERRAR_APP", "Cerrar aplicación abierta",
                        "Deteniendo procesos en uso."));
            }
            etapas.add(new EtapaInstalacion("BACKUP_BINARIOS", "Guardar binarios previos",
                    "Respaldo rápido en backup_anterior\\."));
            etapas.add(new EtapaInstalacion("ACTUALIZAR_BINARIOS", "Reparar archivos ejecutables",
                    "No se modifica la base de datos ni .env."));
            etapas.add(new EtapaInstalacion("ACCESO_INFORME", "Verificar acceso directo e informe",
                    "Guardando comprobante en el Escritorio."));
            return List.copyOf(etapas);
        }

        // NUEVA (Producción o Demo)
        if (respaldarYReiniciarBd) {
            etapas.add(new EtapaInstalacion("RESPALDO_BD", "Respaldar y verificar BD existente",
                    "Obligatorio antes de borrar. Si falla, no se toca la BD."));
        }
        etapas.add(new EtapaInstalacion("CARPETA", "Preparar carpeta del sistema",
                EvaluadorEntorno.RUTA_FIJA_WINDOWS));
        etapas.add(new EtapaInstalacion("EXTRAER", "Extraer archivos y validar SHA-256",
                "JARs, librerías y scripts verificados."));
        etapas.add(new EtapaInstalacion("LICENCIA_ENV",
                modo == ModoInstalacion.DEMO ? "Aplicar licencia demo y archivo .env" : "Guardar licencia.lic y archivo .env",
                "Generando claves de seguridad aleatorias."));
        etapas.add(new EtapaInstalacion("ESQUEMA_BD",
                respaldarYReiniciarBd ? "Reiniciar base de datos y crear esquema" : "Crear esquema de base de datos",
                modo == ModoInstalacion.DEMO ? "Importando BD-con-platos.sql." : "Importando BD.sql limpio."));
        if (modo == ModoInstalacion.DEMO) {
            etapas.add(new EtapaInstalacion("SEED_DEMO", "Cargar datos de demostración",
                    "90 platos, 7 días de ventas y usuarios demo."));
        } else {
            etapas.add(new EtapaInstalacion("DATOS_RESTAURANTE", "Registrar datos del restaurante",
                    "Nombre, RIF y acceso inicial admin / admin."));
        }
        etapas.add(new EtapaInstalacion("ACCESO_INFORME", "Crear acceso directo e informe",
                "Icono en Escritorio y reporte de instalación."));
        return List.copyOf(etapas);
    }
}
