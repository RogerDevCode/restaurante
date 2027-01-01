package com.restaurante.instalador;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ValidadorPaso2Test {

    private static DatosLicencia licenciaValida() {
        return new DatosLicencia(true, "Restaurante El Sabor C.A.", "J-12345678-9", "2027-12-31", 20, null);
    }

    private static ResultadoPruebaMysql mysqlOkVacia() {
        return new ResultadoPruebaMysql(true, false, "Conexión correcta. Base de datos lista.");
    }

    @Test
    void produccionExigeLicenciaValidaObligatoria() {
        ResultadoValidacionPaso2 r = ValidadorPaso2.validar(
                ModoInstalacion.PRODUCCION,
                "Restaurante El Sabor C.A.",
                "J-12345678-9",
                null,
                mysqlOkVacia()
        );

        assertThat(r.valido()).isFalse();
        assertThat(r.errores()).anyMatch(e -> e.toLowerCase().contains("licencia.lic"));
    }

    @Test
    void produccionRechazaLicenciaInvalidaOVencida() {
        DatosLicencia vencida = new DatosLicencia(false, null, null, null, 0, "La licencia está vencida.");
        ResultadoValidacionPaso2 r = ValidadorPaso2.validar(
                ModoInstalacion.PRODUCCION,
                "Restaurante El Sabor C.A.",
                "J-12345678-9",
                vencida,
                mysqlOkVacia()
        );

        assertThat(r.valido()).isFalse();
        assertThat(r.errores()).anyMatch(e -> e.contains("vencida"));
    }

    @Test
    void produccionExigeNombreDelRestaurante() {
        ResultadoValidacionPaso2 r = ValidadorPaso2.validar(
                ModoInstalacion.PRODUCCION,
                "   ",
                "J-12345678-9",
                licenciaValida(),
                mysqlOkVacia()
        );

        assertThat(r.valido()).isFalse();
        assertThat(r.errores()).anyMatch(e -> e.toLowerCase().contains("nombre"));
    }

    @Test
    void produccionExigeConexionMysqlProbada() {
        ResultadoValidacionPaso2 r = ValidadorPaso2.validar(
                ModoInstalacion.PRODUCCION,
                "Restaurante El Sabor C.A.",
                "J-12345678-9",
                licenciaValida(),
                null
        );

        assertThat(r.valido()).isFalse();
        assertThat(r.errores()).anyMatch(e -> e.toLowerCase().contains("mysql"));
    }

    @Test
    void produccionValidaConLicenciaYNombreYMysqlOk() {
        ResultadoValidacionPaso2 r = ValidadorPaso2.validar(
                ModoInstalacion.PRODUCCION,
                "Restaurante El Sabor C.A.",
                "J-12345678-9",
                licenciaValida(),
                mysqlOkVacia()
        );

        assertThat(r.valido()).isTrue();
        assertThat(r.errores()).isEmpty();
    }

    @Test
    void produccionBloqueaRifDistintoAlDeLaLicencia() {
        ResultadoValidacionPaso2 r = ValidadorPaso2.validar(
                ModoInstalacion.PRODUCCION,
                "Restaurante El Sabor C.A.",
                "J-99999999-0",
                licenciaValida(),
                mysqlOkVacia()
        );

        assertThat(r.valido()).isFalse();
        assertThat(r.errores()).anyMatch(e -> e.toLowerCase().contains("rif"));
    }

    @Test
    void demoNoExigeLicenciaExternaNiNombreManual() {
        ResultadoValidacionPaso2 r = ValidadorPaso2.validar(
                ModoInstalacion.DEMO,
                "",
                "",
                null,
                mysqlOkVacia()
        );

        assertThat(r.valido()).isTrue();
        assertThat(r.errores()).isEmpty();
    }

    @Test
    void demoYProduccionPidenDecisionSiBaseDeDatosYaTieneDatos() {
        ResultadoPruebaMysql conDatos = new ResultadoPruebaMysql(true, true, "La BD ya tiene tablas con datos.");

        ResultadoValidacionPaso2 rDemoPend = ValidadorPaso2.validar(
                ModoInstalacion.DEMO, "", "", null, conDatos, AccionBdExistente.PENDIENTE, false);
        ResultadoValidacionPaso2 rProdPend = ValidadorPaso2.validar(
                ModoInstalacion.PRODUCCION, "Restaurante El Sabor C.A.", "J-12345678-9", licenciaValida(), conDatos,
                AccionBdExistente.PENDIENTE, false);

        assertThat(rDemoPend.valido()).isFalse();
        assertThat(rDemoPend.requiereDecisionBdExistente()).isTrue();
        assertThat(rProdPend.valido()).isFalse();
        assertThat(rProdPend.requiereDecisionBdExistente()).isTrue();
    }

    @Test
    void mantenerBdActualPermiteSalirSinTocarNada() {
        ResultadoPruebaMysql conDatos = new ResultadoPruebaMysql(true, true, "La BD ya tiene tablas con datos.");

        ResultadoValidacionPaso2 r = ValidadorPaso2.validar(
                ModoInstalacion.PRODUCCION, "Restaurante El Sabor C.A.", "J-12345678-9", licenciaValida(), conDatos,
                AccionBdExistente.MANTENER_Y_ABORTAR, false);

        assertThat(r.valido()).isFalse();
        assertThat(r.debeAbortarConservandoBd()).isTrue();
        assertThat(r.resumenEstado()).containsIgnoringCase("conservar");
    }

    @Test
    void respaldarYReiniciarExigeConfirmacionExplicitaEnDemoYProduccion() {
        ResultadoPruebaMysql conDatos = new ResultadoPruebaMysql(true, true, "La BD ya tiene tablas con datos.");

        ResultadoValidacionPaso2 sinCheck = ValidadorPaso2.validar(
                ModoInstalacion.DEMO, "", "", null, conDatos, AccionBdExistente.RESPALDAR_Y_REINICIAR, false);
        ResultadoValidacionPaso2 demoOk = ValidadorPaso2.validar(
                ModoInstalacion.DEMO, "", "", null, conDatos, AccionBdExistente.RESPALDAR_Y_REINICIAR, true);
        ResultadoValidacionPaso2 prodOk = ValidadorPaso2.validar(
                ModoInstalacion.PRODUCCION, "Restaurante El Sabor C.A.", "J-12345678-9", licenciaValida(), conDatos,
                AccionBdExistente.RESPALDAR_Y_REINICIAR, true);

        assertThat(sinCheck.valido()).isFalse();
        assertThat(sinCheck.errores()).anyMatch(e -> e.toLowerCase().contains("confirm"));
        assertThat(demoOk.valido()).isTrue();
        assertThat(demoOk.resumenEstado()).containsIgnoringCase("respaldar");
        assertThat(prodOk.valido()).isTrue();
        assertThat(prodOk.resumenEstado()).containsIgnoringCase("respaldar");
    }
}
