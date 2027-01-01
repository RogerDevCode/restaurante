package com.restaurante.instalador;

public record SnapshotEntorno(
        String osNombre,
        boolean os64Bits,
        int javaFeatureVersion,
        String javaDetalle,
        boolean mysqlServicioActivo,
        boolean mysqlPuertoResponde,
        int mysqlPuerto,
        String rutaEjecucion,
        boolean paqueteIntegro,
        String versionPaquete,
        int esquemaPaquete,
        boolean carpetaDestinoExiste,
        boolean carpetaDestinoVacia,
        boolean envExiste,
        boolean bdConTablas,
        String versionInstalada,
        Integer esquemaInstalado,
        boolean appEnEjecucion,
        DatosLicencia licenciaExistente
) {
    public SnapshotEntorno(
            String osNombre,
            boolean os64Bits,
            int javaFeatureVersion,
            String javaDetalle,
            boolean mysqlServicioActivo,
            boolean mysqlPuertoResponde,
            int mysqlPuerto,
            String rutaEjecucion,
            boolean paqueteIntegro,
            String versionPaquete,
            int esquemaPaquete,
            boolean carpetaDestinoExiste,
            boolean carpetaDestinoVacia,
            boolean envExiste,
            boolean bdConTablas,
            String versionInstalada,
            Integer esquemaInstalado,
            boolean appEnEjecucion
    ) {
        this(osNombre, os64Bits, javaFeatureVersion, javaDetalle,
                mysqlServicioActivo, mysqlPuertoResponde, mysqlPuerto,
                rutaEjecucion, paqueteIntegro, versionPaquete, esquemaPaquete,
                carpetaDestinoExiste, carpetaDestinoVacia, envExiste, bdConTablas,
                versionInstalada, esquemaInstalado, appEnEjecucion, null);
    }

    public SnapshotEntorno conSistema(String nuevoOs, boolean es64) {
        return new SnapshotEntorno(nuevoOs, es64, javaFeatureVersion, javaDetalle,
                mysqlServicioActivo, mysqlPuertoResponde, mysqlPuerto, rutaEjecucion,
                paqueteIntegro, versionPaquete, esquemaPaquete, carpetaDestinoExiste,
                carpetaDestinoVacia, envExiste, bdConTablas, versionInstalada,
                esquemaInstalado, appEnEjecucion, licenciaExistente);
    }

    public SnapshotEntorno conJava(int version, String detalle) {
        return new SnapshotEntorno(osNombre, os64Bits, version, detalle,
                mysqlServicioActivo, mysqlPuertoResponde, mysqlPuerto, rutaEjecucion,
                paqueteIntegro, versionPaquete, esquemaPaquete, carpetaDestinoExiste,
                carpetaDestinoVacia, envExiste, bdConTablas, versionInstalada,
                esquemaInstalado, appEnEjecucion, licenciaExistente);
    }

    public SnapshotEntorno conMysql(boolean servicio, boolean puerto, int numPuerto) {
        return new SnapshotEntorno(osNombre, os64Bits, javaFeatureVersion, javaDetalle,
                servicio, puerto, numPuerto, rutaEjecucion,
                paqueteIntegro, versionPaquete, esquemaPaquete, carpetaDestinoExiste,
                carpetaDestinoVacia, envExiste, bdConTablas, versionInstalada,
                esquemaInstalado, appEnEjecucion, licenciaExistente);
    }

    public SnapshotEntorno conPaqueteIntegro(boolean integro) {
        return new SnapshotEntorno(osNombre, os64Bits, javaFeatureVersion, javaDetalle,
                mysqlServicioActivo, mysqlPuertoResponde, mysqlPuerto, rutaEjecucion,
                integro, versionPaquete, esquemaPaquete, carpetaDestinoExiste,
                carpetaDestinoVacia, envExiste, bdConTablas, versionInstalada,
                esquemaInstalado, appEnEjecucion, licenciaExistente);
    }

    public SnapshotEntorno conRutaEjecucion(String nuevaRuta) {
        return new SnapshotEntorno(osNombre, os64Bits, javaFeatureVersion, javaDetalle,
                mysqlServicioActivo, mysqlPuertoResponde, mysqlPuerto, nuevaRuta,
                paqueteIntegro, versionPaquete, esquemaPaquete, carpetaDestinoExiste,
                carpetaDestinoVacia, envExiste, bdConTablas, versionInstalada,
                esquemaInstalado, appEnEjecucion, licenciaExistente);
    }

    public SnapshotEntorno conInstalacionExistente(
            boolean existe,
            boolean vacia,
            boolean env,
            boolean tablas,
            String verInstalada,
            Integer esqInstalado,
            boolean enEjecucion
    ) {
        return new SnapshotEntorno(osNombre, os64Bits, javaFeatureVersion, javaDetalle,
                mysqlServicioActivo, mysqlPuertoResponde, mysqlPuerto, rutaEjecucion,
                paqueteIntegro, versionPaquete, esquemaPaquete, existe, vacia, env,
                tablas, verInstalada, esqInstalado, enEjecucion, licenciaExistente);
    }

    public SnapshotEntorno conLicenciaExistente(DatosLicencia licencia) {
        return new SnapshotEntorno(osNombre, os64Bits, javaFeatureVersion, javaDetalle,
                mysqlServicioActivo, mysqlPuertoResponde, mysqlPuerto, rutaEjecucion,
                paqueteIntegro, versionPaquete, esquemaPaquete, carpetaDestinoExiste,
                carpetaDestinoVacia, envExiste, bdConTablas, versionInstalada,
                esquemaInstalado, appEnEjecucion, licencia);
    }
}
