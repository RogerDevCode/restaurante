package com.restaurante.instalador;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class EvaluadorEntornoTest {

    private static SnapshotEntorno baseLimpioWindows11() {
        return new SnapshotEntorno(
                "Windows 11",
                true,
                21,
                "OpenJDK 21.0.5",
                true,
                true,
                3306,
                "C:\\Users\\Admin\\Downloads\\Restaurante",
                true,
                "2.1.0",
                27,
                false,
                true,
                false,
                false,
                null,
                null,
                false
        );
    }

    @Test
    void abortaSiNoEsWindows10O11De64Bits() {
        SnapshotEntorno s = baseLimpioWindows11().conSistema("Linux", true);

        ResultadoPrechequeo r = EvaluadorEntorno.evaluar(s);

        assertThat(r.escenario()).isEqualTo(EscenarioInstalacion.ABORTAR);
        assertThat(r.puedeContinuar()).isFalse();
        assertThat(r.chequeo("SO").estado()).isEqualTo(EstadoChequeo.ERROR);
    }

    @Test
    void abortaSiWindowsEs32Bits() {
        SnapshotEntorno s = baseLimpioWindows11().conSistema("Windows 10", false);

        ResultadoPrechequeo r = EvaluadorEntorno.evaluar(s);

        assertThat(r.escenario()).isEqualTo(EscenarioInstalacion.ABORTAR);
        assertThat(r.puedeContinuar()).isFalse();
        assertThat(r.chequeo("SO").detalle()).contains("64");
    }

    @Test
    void abortaSiJavaEsMenorA21() {
        SnapshotEntorno s = baseLimpioWindows11().conJava(17, "Java 17.0.9");

        ResultadoPrechequeo r = EvaluadorEntorno.evaluar(s);

        assertThat(r.escenario()).isEqualTo(EscenarioInstalacion.ABORTAR);
        assertThat(r.puedeContinuar()).isFalse();
        assertThat(r.chequeo("JAVA").estado()).isEqualTo(EstadoChequeo.ERROR);
        assertThat(r.chequeo("JAVA").detalle()).contains("17").contains("21");
    }

    @Test
    void abortaSiMysqlNoEstaCorriendo() {
        SnapshotEntorno s = baseLimpioWindows11().conMysql(false, false, 3306);

        ResultadoPrechequeo r = EvaluadorEntorno.evaluar(s);

        assertThat(r.escenario()).isEqualTo(EscenarioInstalacion.ABORTAR);
        assertThat(r.puedeContinuar()).isFalse();
        assertThat(r.chequeo("MYSQL").estado()).isEqualTo(EstadoChequeo.ERROR);
    }

    @Test
    void abortaSiPaqueteEstaCorrupto() {
        SnapshotEntorno s = baseLimpioWindows11().conPaqueteIntegro(false);

        ResultadoPrechequeo r = EvaluadorEntorno.evaluar(s);

        assertThat(r.escenario()).isEqualTo(EscenarioInstalacion.ABORTAR);
        assertThat(r.puedeContinuar()).isFalse();
        assertThat(r.chequeo("PAQUETE").estado()).isEqualTo(EstadoChequeo.ERROR);
    }

    @Test
    void abortaSiSeEjecutaDesdeDentroDeLaCarpetaFija() {
        SnapshotEntorno s = baseLimpioWindows11()
                .conRutaEjecucion("C:\\Restaurant-CAPIP_Sistemas\\actualizador");

        ResultadoPrechequeo r = EvaluadorEntorno.evaluar(s);

        assertThat(r.escenario()).isEqualTo(EscenarioInstalacion.ABORTAR);
        assertThat(r.puedeContinuar()).isFalse();
        assertThat(r.chequeo("RUTA").estado()).isEqualTo(EstadoChequeo.ERROR);
        assertThat(r.chequeo("RUTA").detalle()).contains("C:\\Restaurant-CAPIP_Sistemas");
    }

    @Test
    void detectaInstalacionNuevaCuandoCarpetaNoExiste() {
        ResultadoPrechequeo r = EvaluadorEntorno.evaluar(baseLimpioWindows11());

        assertThat(r.escenario()).isEqualTo(EscenarioInstalacion.NUEVA);
        assertThat(r.puedeContinuar()).isTrue();
        assertThat(r.textoBotonPrincipal()).contains("Instalar");
        assertThat(r.chequeo("SO").estado()).isEqualTo(EstadoChequeo.OK);
        assertThat(r.chequeo("JAVA").estado()).isEqualTo(EstadoChequeo.OK);
        assertThat(r.chequeo("MYSQL").estado()).isEqualTo(EstadoChequeo.OK);
        assertThat(r.chequeo("RUTA").estado()).isEqualTo(EstadoChequeo.OK);
        assertThat(r.chequeo("PAQUETE").estado()).isEqualTo(EstadoChequeo.OK);
    }

    @Test
    void detectaActualizacionSeguraCuandoVersionEsMayor() {
        SnapshotEntorno s = baseLimpioWindows11()
                .conInstalacionExistente(true, false, true, true, "2.0.5", 25, false);

        ResultadoPrechequeo r = EvaluadorEntorno.evaluar(s);

        assertThat(r.escenario()).isEqualTo(EscenarioInstalacion.ACTUALIZAR);
        assertThat(r.puedeContinuar()).isTrue();
        assertThat(r.tituloResumen()).contains("Actualizar");
        assertThat(r.mensajeResumen()).contains("2.0.5").contains("2.1.0").contains("V25").contains("V27");
        assertThat(r.textoBotonPrincipal()).contains("Actualizar");
    }

    @Test
    void advierteSiAppEstaEnEjecucionAlActualizar() {
        SnapshotEntorno s = baseLimpioWindows11()
                .conInstalacionExistente(true, false, true, true, "2.0.5", 25, true);

        ResultadoPrechequeo r = EvaluadorEntorno.evaluar(s);

        assertThat(r.escenario()).isEqualTo(EscenarioInstalacion.ACTUALIZAR);
        assertThat(r.puedeContinuar()).isTrue();
        assertThat(r.chequeo("APP").estado()).isEqualTo(EstadoChequeo.ADVERTENCIA);
    }

    @Test
    void abortaDowngradeDeEsquemaOVersion() {
        SnapshotEntorno s = baseLimpioWindows11()
                .conInstalacionExistente(true, false, true, true, "2.2.0", 29, false);

        ResultadoPrechequeo r = EvaluadorEntorno.evaluar(s);

        assertThat(r.escenario()).isEqualTo(EscenarioInstalacion.ABORTAR);
        assertThat(r.puedeContinuar()).isFalse();
        assertThat(r.mensajeResumen()).containsIgnoringCase("anterior");
    }

    @Test
    void ofreceRepararCuandoEsLaMismaVersionYEsquema() {
        SnapshotEntorno s = baseLimpioWindows11()
                .conInstalacionExistente(true, false, true, true, "2.1.0", 27, false);

        ResultadoPrechequeo r = EvaluadorEntorno.evaluar(s);

        assertThat(r.escenario()).isEqualTo(EscenarioInstalacion.MISMA_VERSION_REPARAR);
        assertThat(r.puedeContinuar()).isTrue();
        assertThat(r.textoBotonPrincipal()).containsIgnoringCase("Reparar");
    }

    @Test
    void reportaInstalacionIncompletaSiCarpetaExisteSinEnvNiBd() {
        SnapshotEntorno s = baseLimpioWindows11()
                .conInstalacionExistente(true, false, false, false, null, null, false);

        ResultadoPrechequeo r = EvaluadorEntorno.evaluar(s);

        assertThat(r.escenario()).isEqualTo(EscenarioInstalacion.INSTALACION_INCOMPLETA);
        assertThat(r.puedeContinuar()).isFalse();
    }

    @Test
    void muestraDatosCompletosDeLicenciaExistenteEnActualizacion() {
        DatosLicencia lic = new DatosLicencia(true, "Restaurante La Avalancha C.A.", "J-40123456-7", "2027-12-31", 20, null);
        SnapshotEntorno s = baseLimpioWindows11()
                .conInstalacionExistente(true, false, true, true, "2.0.5", 25, false)
                .conLicenciaExistente(lic);

        ResultadoPrechequeo r = EvaluadorEntorno.evaluar(s);

        assertThat(r.escenario()).isEqualTo(EscenarioInstalacion.ACTUALIZAR);
        assertThat(r.puedeContinuar()).isTrue();
        ItemChequeo item = r.chequeo("LICENCIA");
        assertThat(item.estado()).isEqualTo(EstadoChequeo.OK);
        assertThat(item.detalle())
                .contains("Restaurante La Avalancha C.A.")
                .contains("J-40123456-7")
                .contains("2027-12-31")
                .contains("20");
    }

    @Test
    void advierteSinBloquearSiLicenciaExistenteEstaVencidaEnActualizacion() {
        DatosLicencia vencida = new DatosLicencia(false, "Restaurante Viejo C.A.", "J-11111111-1", "2026-12-31", 10, "La licencia comercial ha expirado.");
        SnapshotEntorno s = baseLimpioWindows11()
                .conInstalacionExistente(true, false, true, true, "2.0.5", 25, false)
                .conLicenciaExistente(vencida);

        ResultadoPrechequeo r = EvaluadorEntorno.evaluar(s);

        assertThat(r.escenario()).isEqualTo(EscenarioInstalacion.ACTUALIZAR);
        assertThat(r.puedeContinuar()).isTrue();
        ItemChequeo item = r.chequeo("LICENCIA");
        assertThat(item.estado()).isEqualTo(EstadoChequeo.ADVERTENCIA);
        assertThat(item.detalle()).containsIgnoringCase("expirado");
    }
}
