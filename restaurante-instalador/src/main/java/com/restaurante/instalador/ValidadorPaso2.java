package com.restaurante.instalador;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Reglas puras del Paso 2 (solo instalación nueva):
 * - En Producción: licencia.lic obligatoria y válida, nombre del restaurante y MySQL probado.
 * - En Demo: usa licencia_demo.lic automática, nombre opcional y MySQL probado.
 * - Si la BD ya existe con datos (en Demo o Producción): exige elegir entre
 *   mantenerla y salir o respaldarla, borrarla y comenzar desde cero con confirmación explícita.
 */
public final class ValidadorPaso2 {

    private ValidadorPaso2() {
    }

    public static ResultadoValidacionPaso2 validar(
            ModoInstalacion modo,
            String nombreRestaurante,
            String rif,
            DatosLicencia licencia,
            ResultadoPruebaMysql pruebaMysql
    ) {
        return validar(modo, nombreRestaurante, rif, licencia, pruebaMysql,
                AccionBdExistente.PENDIENTE, false);
    }

    public static ResultadoValidacionPaso2 validar(
            ModoInstalacion modo,
            String nombreRestaurante,
            String rif,
            DatosLicencia licencia,
            ResultadoPruebaMysql pruebaMysql,
            AccionBdExistente accionBdExistente,
            boolean confirmacionReinicioBd
    ) {
        List<String> errores = new ArrayList<>();
        boolean bdConDatos = pruebaMysql != null && pruebaMysql.ok() && pruebaMysql.bdYaConDatos();
        AccionBdExistente accion = accionBdExistente != null ? accionBdExistente : AccionBdExistente.PENDIENTE;

        if (bdConDatos && accion == AccionBdExistente.MANTENER_Y_ABORTAR) {
            return new ResultadoValidacionPaso2(
                    false,
                    List.of(),
                    "Se conservará la base de datos actual sin cambios.",
                    true,
                    true,
                    "Mantener BD y salir"
            );
        }

        if (modo == ModoInstalacion.PRODUCCION) {
            if (licencia == null) {
                errores.add("Debe seleccionar un archivo licencia.lic válido.");
            } else if (!licencia.valida()) {
                String msg = licencia.mensajeError() != null && !licencia.mensajeError().isBlank()
                        ? licencia.mensajeError()
                        : "El archivo licencia.lic no es válido.";
                errores.add(msg);
            }

            if (nombreRestaurante == null || nombreRestaurante.isBlank()) {
                errores.add("Ingrese el nombre o razón social del restaurante.");
            }

            if (licencia != null && licencia.valida()
                    && licencia.rif() != null && !licencia.rif().isBlank()
                    && rif != null && !rif.isBlank()) {
                if (!normalizarRif(licencia.rif()).equals(normalizarRif(rif))) {
                    errores.add("El RIF no coincide con el registrado en licencia.lic (" + licencia.rif() + ").");
                }
            }
        }

        if (pruebaMysql == null || !pruebaMysql.ok()) {
            errores.add("Pruebe la conexión a MySQL antes de instalar.");
        } else if (bdConDatos) {
            if (accion == AccionBdExistente.PENDIENTE) {
                errores.add("La base de datos ya tiene datos. Elija conservarla o respaldar y reiniciar.");
            } else if (accion == AccionBdExistente.RESPALDAR_Y_REINICIAR && !confirmacionReinicioBd) {
                errores.add("Marque la casilla de confirmación para respaldar y borrar la BD existente.");
            }
        }

        boolean valido = errores.isEmpty();
        String textoBoton;
        String resumen;
        if (bdConDatos && accion == AccionBdExistente.RESPALDAR_Y_REINICIAR) {
            textoBoton = "Respaldar y Reiniciar";
            resumen = valido
                    ? (modo == ModoInstalacion.DEMO
                            ? "Listo: respaldará la BD actual, la reiniciará e instalará Demo."
                            : "Listo: respaldará la BD actual, la reiniciará e instalará Producción (admin / admin).")
                    : errores.get(0);
        } else {
            textoBoton = "Instalar ahora";
            resumen = valido
                    ? (modo == ModoInstalacion.DEMO
                            ? "Listo para instalar en modo Demo (licencia_demo.lic + datos de prueba)."
                            : "Listo para instalar en Producción (acceso inicial admin / admin).")
                    : errores.get(0);
        }

        return new ResultadoValidacionPaso2(valido, errores, resumen, bdConDatos, false, textoBoton);
    }

    private static String normalizarRif(String rif) {
        return rif.trim().toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
    }
}
