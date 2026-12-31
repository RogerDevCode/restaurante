package com.restaurante.backend.pedidos;

import com.restaurante.backend.configuracion.TasaDolarVigente;
import com.restaurante.backend.persistencia.ErroresJdbcBackend;
import com.restaurante.shared.config.CatalogoConfiguracionOperativa;
import com.restaurante.shared.dto.ComandaDto;
import com.restaurante.shared.dto.ComandaEnviadaDto;
import com.restaurante.shared.dto.DetallePedidoDto;
import com.restaurante.shared.dto.GrupoVarianteDto;
import com.restaurante.shared.dto.ItemComandaDto;
import com.restaurante.shared.dto.OpcionVarianteDto;
import com.restaurante.shared.dto.MovimientoComandaDto;
import com.restaurante.shared.dto.PedidoDto;
import com.restaurante.shared.dto.ResultadoComandaDto;
import com.restaurante.shared.dto.SolicitudComandaDto;
import com.restaurante.shared.dto.FacturaFiscalDto;
import com.restaurante.shared.dto.PagoCobroDto;
import com.restaurante.shared.dto.ResultadoCobroDto;
import com.restaurante.shared.dto.SolicitudCobroDto;
import com.restaurante.shared.dto.ResultadoAnulacionFacturaDto;
import com.restaurante.shared.dto.SolicitudAnularFacturaDto;
import com.restaurante.shared.dto.ArqueoCajaDto;
import com.restaurante.shared.dto.DetallePagoArqueoDto;
import com.restaurante.shared.dto.ResultadoCierreCajaDto;
import com.restaurante.shared.dto.SolicitudCierreCajaDto;
import com.restaurante.shared.dto.SolicitudAjustarComandaDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import com.restaurante.shared.finanzas.CalculadoraMonetariaPedido;
import com.restaurante.shared.finanzas.LineaPedidoCalculo;
import com.restaurante.shared.seguridad.FormateadorAuditoriaSupervisor;
import com.restaurante.shared.variantes.CompositorVariantesPlato;

import javax.sql.DataSource;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.text.Normalizer;
import java.util.Map;
import java.util.TreeMap;
import java.time.LocalDateTime;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** Persistencia transaccional de pedidos de mesa y marchas incrementales. */
public final class RepositorioPedidosJdbc implements RepositorioPedidosBackend {
    private final DataSource dataSource;
    private static final ObjectMapper JSON = new ObjectMapper().registerModule(new JavaTimeModule());
    private static final String EPOCH_LEDGER_DEV = "DEV-GENESIS-KEY";
    private static final byte[] SALT_LEDGER = "CAPIP_LEDGER_FISCAL_SALT_2026".getBytes(StandardCharsets.UTF_8);

    record Linea(
            int idPlato,
            String nombre,
            BigDecimal precio,
            int cantidad,
            String comentario,
            String moneda,
            Boolean aplicaIva,
            Boolean incluyeIva,
            BigDecimal iva,
            String variantes,
            boolean enviarCocina
    ) {
        Linea {
            variantes = variantes == null ? "" : variantes;
        }
    }
    private record ClaveEncontrada(String hash, ResultadoComandaDto resultado) { }
    private record PedidoMesa(int id, int version) { }

    public RepositorioPedidosJdbc(DataSource dataSource) {
        this.dataSource = Objects.requireNonNull(dataSource, "dataSource es obligatorio");
    }

    @Override
    public String obtenerBloqueoCobro(int idPedido) {
        validarPedidoBloqueo(idPedido);
        String sql = "SELECT valor FROM configuracion_sistema WHERE clave=?";
        try (Connection con = dataSource.getConnection(); PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, claveBloqueoCobro(idPedido));
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("No se pudo leer el lease de cobro", ex);
        }
    }

    @Override
    public boolean compararYMutarBloqueoCobro(int idPedido, String esperado, String nuevo) {
        validarPedidoBloqueo(idPedido);
        String clave = claveBloqueoCobro(idPedido);
        try (Connection con = dataSource.getConnection()) {
            if (nuevo == null) {
                if (esperado == null) return false;
                try (PreparedStatement ps = con.prepareStatement(
                        "DELETE FROM configuracion_sistema WHERE clave=? AND valor=?")) {
                    ps.setString(1, clave);
                    ps.setString(2, esperado);
                    return ps.executeUpdate() == 1;
                }
            }
            if (esperado == null) {
                try (PreparedStatement ps = con.prepareStatement(
                        "INSERT IGNORE INTO configuracion_sistema(clave,valor,descripcion) VALUES(?,?,?)")) {
                    ps.setString(1, clave);
                    ps.setString(2, nuevo);
                    ps.setString(3, "Lease temporal de cobro administrado por backend");
                    return ps.executeUpdate() == 1;
                }
            }
            try (PreparedStatement ps = con.prepareStatement(
                    "UPDATE configuracion_sistema SET valor=?,actualizado_en=CURRENT_TIMESTAMP WHERE clave=? AND valor=?")) {
                ps.setString(1, nuevo);
                ps.setString(2, clave);
                ps.setString(3, esperado);
                return ps.executeUpdate() == 1;
            }
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("No se pudo mutar el lease de cobro", ex);
        }
    }

    private static String claveBloqueoCobro(int idPedido) {
        return "lock.cobro.pedido." + idPedido;
    }

    private static void validarPedidoBloqueo(int idPedido) {
        if (idPedido <= 0) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El identificador del pedido debe ser positivo.");
        }
    }

    @Override
    public ResultadoCobroDto cobrar(int idPedido, SolicitudCobroDto solicitud, String claveIdempotencia, String actor) {
        return cobrar(idPedido, solicitud, claveIdempotencia, actor, null);
    }

    @Override
    public ResultadoCobroDto cobrar(int idPedido, SolicitudCobroDto solicitud, String claveIdempotencia,
            String actor, AutorizadorOperacion autorizador) {
        String hashSolicitud = hashCobro(idPedido, solicitud);
        try (Connection con = dataSource.getConnection()) {
            con.setAutoCommit(false);
            try {
                ResultadoCobroDto repetida;
                BigDecimal totalUsd;
                BigDecimal totalBs;
                BigDecimal subtotalBs;
                BigDecimal ivaBs;
                BigDecimal ivaPorcentaje;
                BigDecimal tasa;
                int version;
                int idSalaCobro;
                int numMesaCobro;
                String tipoPedidoCobro;
                try (PreparedStatement ps = con.prepareStatement("""
                        SELECT total,total_bs,subtotal_bs,iva_bs,iva_porcentaje,tasa_cambio,version_precio,estado,cerrada_en,id_sala,num_mesa,tipo_pedido
                        FROM pedidos WHERE id=? FOR UPDATE
                        """)) {
                    ps.setInt(1, idPedido);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) throw new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO, "Pedido no encontrado: #" + idPedido);
                        if (!"PENDIENTE".equalsIgnoreCase(rs.getString("estado")) || rs.getTimestamp("cerrada_en") != null) {
                            repetida = buscarCobroPorClave(con, claveIdempotencia, hashSolicitud);
                            if (repetida != null) { con.commit(); return repetida; }
                            throw new ExcepcionApi(CodigoErrorApi.CONFLICTO, "El pedido ya no está pendiente de cobro.");
                        }
                        totalUsd = rs.getBigDecimal("total");
                        totalBs = rs.getBigDecimal("total_bs");
                        subtotalBs = rs.getBigDecimal("subtotal_bs");
                        ivaBs = rs.getBigDecimal("iva_bs");
                        ivaPorcentaje = rs.getBigDecimal("iva_porcentaje");
                        tasa = rs.getBigDecimal("tasa_cambio");
                        version = rs.getInt("version_precio");
                        idSalaCobro = rs.getInt("id_sala");
                        numMesaCobro = rs.getInt("num_mesa");
                        tipoPedidoCobro = rs.getString("tipo_pedido");
                    }
                }
                repetida = buscarCobroPorClave(con, claveIdempotencia, hashSolicitud);
                if (repetida != null) { con.commit(); return repetida; }
                if (version != solicitud.versionEsperada()) throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,
                        "La cuenta cambió desde la consulta; actualiza antes de cobrar.");
                String motivoAuditoriaOverride = autorizador != null ? autorizador.autorizarYFormatearMotivo() : null;
                if (tasa == null || totalBs == null || subtotalBs == null || ivaBs == null) {
                    throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El pedido no tiene una tasa o snapshot monetario completo.");
                }
                BigDecimal tasaOriginal = tasa;
                BigDecimal subtotalUsdRecalc = null;
                BigDecimal ivaUsdRecalc = null;
                boolean aplicoTasaSecundaria = solicitud.usaTasaSecundaria();
                if (aplicoTasaSecundaria) {
                    BigDecimal tasaSecConfig = leerTasaSecundariaActiva(con);
                    if (tasaSecConfig == null || tasaSecConfig.compareTo(solicitud.tasaSecundariaAplicada()) != 0) {
                        throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,
                                "La tasa secundaria configurada no coincide o no está activa; actualiza e intenta de nuevo.");
                    }
                    List<Linea> detallesRecalc = leerDetalles(con, idPedido, ivaPorcentaje);
                    var calcSec = CalculadoraMonetariaPedido.calcularPedido(detallesRecalc.stream().map(l ->
                            new LineaPedidoCalculo(l.precio(), l.cantidad(), l.moneda(),
                                    l.aplicaIva(), l.incluyeIva(), l.iva())).toList(), tasaSecConfig);
                    tasa = tasaSecConfig;
                    subtotalUsdRecalc = calcSec.subtotalUsd();
                    ivaUsdRecalc = calcSec.ivaUsd();
                    totalUsd = calcSec.totalUsd();
                    subtotalBs = calcSec.subtotalVes();
                    ivaBs = calcSec.ivaVes();
                    totalBs = calcSec.totalVes();
                }
                CalculadoraCobroBackend.Resultado calculo = CalculadoraCobroBackend.calcular(totalUsd, totalBs, tasa, solicitud.pagos());
                BigDecimal alicuota = leerAlicuotaIgtf(con);
                BigDecimal igtfUsd = BigDecimal.ZERO.setScale(2);
                BigDecimal igtfBs = BigDecimal.ZERO.setScale(2);
                for (PagoCobroDto pago : solicitud.pagos()) {
                    BigDecimal impuestoLinea=BigDecimal.ZERO.setScale(2);
                    if (pago.metodo().equals("EFECTIVO_USD")) {
                        BigDecimal lineaIgtfUsd = pago.montoAplicado().multiply(alicuota)
                                .divide(new BigDecimal("100"), 8, java.math.RoundingMode.HALF_UP)
                                .setScale(2, java.math.RoundingMode.HALF_UP);
                        impuestoLinea=lineaIgtfUsd;
                        igtfUsd = igtfUsd.add(lineaIgtfUsd);
                        igtfBs = igtfBs.add(lineaIgtfUsd.multiply(tasa).setScale(2, java.math.RoundingMode.HALF_UP));
                    }
                    BigDecimal recibidoEsperado=pago.montoAplicado().add(pago.cambioDevuelto()).add(impuestoLinea);
                    if(pago.montoRecibido().compareTo(recibidoEsperado)!=0) throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                            "El efectivo recibido debe incluir exactamente el IGTF calculado para la línea.");
                }

                long idLiquidacion;
                try (PreparedStatement ps = con.prepareStatement("""
                        INSERT INTO pedido_liquidaciones
                          (id_pedido,version_precio,saldo_restante_ves,aplicado_ves,aplicado_usd,tasa_cambio,
                           ajuste_cambio_bs,diferencia_usd,version_regla,actor,idempotency_key,payload_sha256)
                        VALUES(?,?,0.00,?,?,?,?,0.00,'BACKEND_COBRO_V1',?,?,?)
                        """, Statement.RETURN_GENERATED_KEYS)) {
                    ps.setInt(1,idPedido); ps.setInt(2,version); ps.setBigDecimal(3,calculo.aplicadoVes());
                    ps.setBigDecimal(4,calculo.aplicadoUsd()); ps.setBigDecimal(5,tasa); ps.setBigDecimal(6,calculo.ajusteCambioBs());
                    ps.setString(7,actor); ps.setString(8,claveIdempotencia); ps.setString(9,hashSolicitud); ps.executeUpdate();
                    try (ResultSet keys=ps.getGeneratedKeys()) { if (!keys.next()) throw new SQLException("No se obtuvo id de liquidación."); idLiquidacion=keys.getLong(1); }
                }

                try (PreparedStatement ps = con.prepareStatement("""
                        INSERT INTO pedido_pagos
                          (id_pedido,metodo_pago,moneda,monto,tasa_cambio,monto_bs,monto_usd,monto_recibido,
                           monto_aplicado,cambio_devuelto,es_legado,id_liquidacion,idempotency_key,igtf_porcentaje,igtf_monto_usd,igtf_monto_bs,
                           referencia,cuotas)
                        VALUES(?,?,?,?,?,?,?,?,?,?,0,?,?,?,?,?,?,?)
                        """)) {
                    int n=0;
                    for (PagoCobroDto pago : solicitud.pagos()) {
                        BigDecimal aplicado=pago.montoAplicado();
                        BigDecimal equivalenciaBs=pago.moneda().equals("USD")
                                ? aplicado.multiply(tasa).setScale(2,java.math.RoundingMode.HALF_UP) : aplicado;
                        BigDecimal equivalenciaUsd=pago.moneda().equals("USD") ? aplicado
                                : aplicado.divide(tasa,2,java.math.RoundingMode.HALF_UP);
                        BigDecimal pagoIgtfUsd=pago.metodo().equals("EFECTIVO_USD")
                                ? aplicado.multiply(alicuota).divide(new BigDecimal("100"),8,java.math.RoundingMode.HALF_UP).setScale(2,java.math.RoundingMode.HALF_UP)
                                : BigDecimal.ZERO.setScale(2);
                        BigDecimal pagoIgtfBs=pagoIgtfUsd.multiply(tasa).setScale(2,java.math.RoundingMode.HALF_UP);
                        ps.setInt(1,idPedido); ps.setString(2,pago.metodo()); ps.setString(3,pago.moneda());
                        ps.setBigDecimal(4,aplicado); ps.setBigDecimal(5,tasa); ps.setBigDecimal(6,equivalenciaBs); ps.setBigDecimal(7,equivalenciaUsd);
                        ps.setBigDecimal(8,pago.montoRecibido()); ps.setBigDecimal(9,aplicado); ps.setBigDecimal(10,pago.cambioDevuelto());
                        ps.setLong(11,idLiquidacion); ps.setString(12,claveIdempotencia+"-"+(++n)); ps.setBigDecimal(13,pagoIgtfUsd.signum()>0?alicuota:BigDecimal.ZERO);
                        ps.setBigDecimal(14,pagoIgtfUsd); ps.setBigDecimal(15,pagoIgtfBs);
                        ps.setString(16,pago.referencia()); ps.setInt(17,pago.cuotas()); ps.addBatch();
                    }
                    ps.executeBatch();
                }

                if (aplicoTasaSecundaria) {
                    try (PreparedStatement ps = con.prepareStatement("""
                            UPDATE pedidos SET estado='FINALIZADO',cliente_nombre=?,cliente_documento=?,metodo_pago=?,
                              efectivo_bs=?,efectivo_usd=?,igtf_total_usd=?,igtf_total_bs=?,
                              tasa_cambio=?,subtotal=?,iva_monto=?,total=?,subtotal_bs=?,iva_bs=?,total_bs=?,
                              cerrada_en=CURRENT_TIMESTAMP
                            WHERE id=? AND estado='PENDIENTE' AND version_precio=?
                            """)) {
                        ps.setString(1,solicitud.clienteNombre()); ps.setString(2,solicitud.clienteDocumento()); ps.setString(3,calculo.metodoResumen());
                        ps.setBigDecimal(4,calculo.efectivoBs()); ps.setBigDecimal(5,calculo.efectivoUsd().add(igtfUsd)); ps.setBigDecimal(6,igtfUsd);
                        ps.setBigDecimal(7,igtfBs);
                        ps.setBigDecimal(8,tasa); ps.setBigDecimal(9,subtotalUsdRecalc); ps.setBigDecimal(10,ivaUsdRecalc);
                        ps.setBigDecimal(11,totalUsd); ps.setBigDecimal(12,subtotalBs); ps.setBigDecimal(13,ivaBs); ps.setBigDecimal(14,totalBs);
                        ps.setInt(15,idPedido); ps.setInt(16,version);
                        if (ps.executeUpdate()!=1) throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,"El pedido cambió durante el cobro.");
                    }
                    String audTasa = FormateadorAuditoriaSupervisor.truncar(
                            "Tasa secundaria aplicada: " + tasaOriginal.toPlainString() + " -> " + tasa.toPlainString()
                                    + (motivoAuditoriaOverride != null && !motivoAuditoriaOverride.isBlank()
                                            ? " | " + motivoAuditoriaOverride : ""),
                            FormateadorAuditoriaSupervisor.MAX_AUDITORIA_PEDIDOS);
                    try (PreparedStatement ps = con.prepareStatement(
                            "INSERT INTO auditoria_pedidos(id_pedido,accion,motivo,usuario,fecha_hora) VALUES(?,'TASA_SECUNDARIA',?,?,CURRENT_TIMESTAMP)")) {
                        ps.setInt(1, idPedido); ps.setString(2, audTasa); ps.setString(3, actor); ps.executeUpdate();
                    }
                } else {
                    try (PreparedStatement ps=con.prepareStatement("""
                            UPDATE pedidos SET estado='FINALIZADO',cliente_nombre=?,cliente_documento=?,metodo_pago=?,
                              efectivo_bs=?,efectivo_usd=?,igtf_total_usd=?,igtf_total_bs=?,cerrada_en=CURRENT_TIMESTAMP
                            WHERE id=? AND estado='PENDIENTE' AND version_precio=?
                            """)) {
                        ps.setString(1,solicitud.clienteNombre()); ps.setString(2,solicitud.clienteDocumento()); ps.setString(3,calculo.metodoResumen());
                        ps.setBigDecimal(4,calculo.efectivoBs()); ps.setBigDecimal(5,calculo.efectivoUsd().add(igtfUsd)); ps.setBigDecimal(6,igtfUsd);
                        ps.setBigDecimal(7,igtfBs); ps.setInt(8,idPedido); ps.setInt(9,version);
                        if (ps.executeUpdate()!=1) throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,"El pedido cambió durante el cobro.");
                    }
                }
                try (PreparedStatement ps=con.prepareStatement("INSERT INTO clientes(documento,nombre) VALUES(?,?) ON DUPLICATE KEY UPDATE nombre=VALUES(nombre)")) {
                    ps.setString(1,solicitud.clienteDocumento()); ps.setString(2,solicitud.clienteNombre()); ps.executeUpdate();
                }

                List<Linea> detalles = leerDetalles(con, idPedido, ivaPorcentaje);
                var calculoFiscal = CalculadoraMonetariaPedido.calcularPedido(detalles.stream().map(l -> new LineaPedidoCalculo(
                        l.precio(), l.cantidad(), l.moneda(), l.aplicaIva(), l.incluyeIva(), l.iva())).toList(), tasa);
                List<com.restaurante.shared.dto.DetalleFacturaFiscalDto> detalleFiscal = new ArrayList<>();
                for (int i = 0; i < detalles.size(); i++) {
                    Linea linea = detalles.get(i);
                    var importes = calculoFiscal.lineas().get(i);
                    detalleFiscal.add(new com.restaurante.shared.dto.DetalleFacturaFiscalDto(linea.nombre(), linea.cantidad(),
                            linea.precio(), linea.moneda(), Boolean.TRUE.equals(linea.aplicaIva()),
                            Boolean.TRUE.equals(linea.incluyeIva()), linea.iva(), importes.baseImponibleVes(),
                            importes.exentoVes(), importes.ivaVes(), importes.totalVes()));
                }
                String fecha=LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME);
                FacturaFiscalDto factura=new FacturaFiscalDto("FAC-"+idPedido,null,fecha,solicitud.clienteNombre(),solicitud.clienteDocumento(),
                        subtotalBs,ivaBs,subtotalBs.add(ivaBs).setScale(2,java.math.RoundingMode.HALF_UP),tasa,igtfBs,solicitud.pagos(),detalleFiscal);
                ResultadoCobroDto resultado=new ResultadoCobroDto(idPedido,version,false,factura);
                String motivoAuditoria;
                if (motivoAuditoriaOverride != null && !motivoAuditoriaOverride.isBlank()) {
                    motivoAuditoria = FormateadorAuditoriaSupervisor.truncar(
                            motivoAuditoriaOverride, FormateadorAuditoriaSupervisor.MAX_AUDITORIA_PEDIDOS);
                } else {
                    motivoAuditoria = solicitud.motivoCortesia().isBlank()
                            ? "Cobro registrado"
                            : FormateadorAuditoriaSupervisor.truncar(
                                    "CORTESIA: " + solicitud.motivoCortesia(),
                                    FormateadorAuditoriaSupervisor.MAX_AUDITORIA_PEDIDOS);
                }
                try (PreparedStatement ps=con.prepareStatement("INSERT INTO auditoria_pedidos(id_pedido,accion,motivo,usuario,fecha_hora) VALUES(?,'COBRO',?,?,CURRENT_TIMESTAMP)")) {
                    ps.setInt(1,idPedido); ps.setString(2,motivoAuditoria); ps.setString(3,actor); ps.executeUpdate();
                }
                anexarFacturaLedger(con,idPedido,"FAC-"+idPedido,fecha,subtotalBs,ivaBs,subtotalBs.add(ivaBs),leerRif(con));
                var anexasLiberadas = MesasUnidasBackendJdbc.liberarMesasUnidasDePedidoYRetornar(con, idPedido);
                MetadatosMesaBackendJdbc.limpiarMetadatosPedido(con, idPedido);
                if ("MESA".equalsIgnoreCase(tipoPedidoCobro) && idSalaCobro > 0 && numMesaCobro > 0) {
                    MetadatosMesaBackendJdbc.marcarPorLimpiarSiHabilitado(
                            con, idPedido, idSalaCobro, numMesaCobro, anexasLiberadas, actor);
                }
                try (PreparedStatement ps=con.prepareStatement("UPDATE pedido_liquidaciones SET respuesta_json=? WHERE id=?")) {
                    ps.setString(1,serializarResultado(resultado)); ps.setLong(2,idLiquidacion); ps.executeUpdate();
                }
                con.commit();
                return resultado;
            } catch (SQLException | RuntimeException ex) {
                try { con.rollback(); } catch (SQLException rollback) { ex.addSuppressed(rollback); }
                if (ex instanceof ExcepcionApi api) throw api;
                if (ex instanceof SQLException sql) {
                    if (esClaveDuplicada(sql)) throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,
                            "La clave de idempotencia del cobro ya fue utilizada.");
                    throw ErroresJdbcBackend.traducirErrorSql("Error registrando cobro",sql);
                }
                throw ex;
            } finally { try { con.setAutoCommit(true); } catch (SQLException ignored) { } }
        } catch (SQLException ex) { throw ErroresJdbcBackend.traducirErrorSql("Error iniciando cobro",ex); }
    }

    @Override
    public ResultadoAnulacionFacturaDto anularFactura(int idPedido, SolicitudAnularFacturaDto solicitud, String clave, String actor) {
        return anularFactura(idPedido, solicitud, clave, actor, null);
    }

    @Override
    public ResultadoAnulacionFacturaDto anularFactura(int idPedido, SolicitudAnularFacturaDto solicitud,
            String clave, String actor, AutorizadorOperacion autorizador) {
        String hash=hashAnulacion(idPedido,solicitud);
        try(Connection con=dataSource.getConnection()) {
            con.setAutoCommit(false);
            try {
                String estado; int version; BigDecimal totalBs;
                try(PreparedStatement ps=con.prepareStatement("SELECT estado,version_precio,total_bs FROM pedidos WHERE id=? FOR UPDATE")) {
                    ps.setInt(1,idPedido);try(ResultSet rs=ps.executeQuery()) {
                        if(!rs.next()) throw new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO,"Factura no encontrada: #"+idPedido);
                        estado=rs.getString("estado");version=rs.getInt("version_precio");totalBs=rs.getBigDecimal("total_bs");
                    }
                }
                ResultadoAnulacionFacturaDto previa=buscarAnulacionPorClave(con,clave,hash);
                if(previa!=null) {con.commit();return previa;}
                if(!"FINALIZADO".equalsIgnoreCase(estado)) throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,
                        "Solo se puede anular una factura FINALIZADO que aún no tenga contra-asiento.");
                if(version!=solicitud.versionEsperada()) throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,
                        "La factura cambió desde la consulta; actualiza antes de anular.");
                String motivoAuditoriaOverride = autorizador != null ? autorizador.autorizarYFormatearMotivo() : null;
                String motivoEfectivo = (motivoAuditoriaOverride != null && !motivoAuditoriaOverride.isBlank())
                        ? motivoAuditoriaOverride : solicitud.motivo();
                long idLiquidacion; String numeroFactura="FAC-"+idPedido;
                try(PreparedStatement ps=con.prepareStatement("SELECT id FROM pedido_liquidaciones WHERE id_pedido=? AND version_precio=? FOR UPDATE")) {
                    ps.setInt(1,idPedido);ps.setInt(2,version);try(ResultSet rs=ps.executeQuery()) {
                        if(!rs.next()) throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,"La factura no tiene liquidación asociada.");
                        idLiquidacion=rs.getLong(1);
                    }
                }
                record PagoReversion(long id,Long liquidacion,String moneda,BigDecimal origen,BigDecimal equivalenteBs,BigDecimal tasa) { }
                List<PagoReversion> pagos=new ArrayList<>();
                try(PreparedStatement ps=con.prepareStatement("SELECT id,id_liquidacion,moneda,monto_aplicado,monto,monto_bs,tasa_cambio FROM pedido_pagos WHERE id_pedido=? ORDER BY id FOR UPDATE")) {
                    ps.setInt(1,idPedido);try(ResultSet rs=ps.executeQuery()) { while(rs.next()) {
                        long pagoId=rs.getLong("id");Object rawLiq=rs.getObject("id_liquidacion");
                        BigDecimal origen=rs.getBigDecimal("monto_aplicado");if(origen==null) origen=rs.getBigDecimal("monto");
                        BigDecimal eq=rs.getBigDecimal("monto_bs");if(eq==null) eq=origen;
                        Long liq=rawLiq==null?idLiquidacion:((Number)rawLiq).longValue();
                        pagos.add(new PagoReversion(pagoId,liq,rs.getString("moneda"),origen,eq,rs.getBigDecimal("tasa_cambio")));
                    }}
                }
                if(pagos.isEmpty()) throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,"La factura no conserva pagos para generar contra-asientos.");
                BigDecimal revertido=BigDecimal.ZERO.setScale(2);
                try(PreparedStatement ps=con.prepareStatement("""
                        INSERT INTO pedido_saldos_movimientos(id_pedido,id_liquidacion,tipo,moneda,monto_origen,equivalente_ves,tasa_cambio,actor,motivo,idempotency_key)
                        VALUES(?,?,'ANULACION',?,?,?,?,?,?,?)
                        """)) {
                    for(PagoReversion pago:pagos) {
                        ps.setInt(1,idPedido);ps.setLong(2,pago.liquidacion());ps.setString(3,pago.moneda());ps.setBigDecimal(4,pago.origen());
                        ps.setBigDecimal(5,pago.equivalenteBs());ps.setBigDecimal(6,pago.tasa());ps.setString(7,actor);
                        ps.setString(8, FormateadorAuditoriaSupervisor.truncar(
                                "Anulación factura #" + idPedido + " (" + pago.moneda() + "): " + motivoEfectivo,
                                FormateadorAuditoriaSupervisor.MAX_SALDOS_MOVIMIENTOS));
                        ps.setString(9,"ANUL-"+idPedido+"-PAGO-"+pago.id());ps.addBatch();revertido=revertido.add(pago.equivalenteBs());
                    }
                    ps.executeBatch();
                }
                try(PreparedStatement ps=con.prepareStatement("UPDATE pedidos SET estado='ANULADO',cerrada_en=CURRENT_TIMESTAMP WHERE id=? AND estado='FINALIZADO' AND version_precio=?")) {
                    ps.setInt(1,idPedido);ps.setInt(2,version);if(ps.executeUpdate()!=1) throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,"La factura cambió durante la anulación.");
                }
                try(PreparedStatement ps=con.prepareStatement("INSERT INTO auditoria_pedidos(id_pedido,accion,motivo,usuario,fecha_hora) VALUES(?,'ANULACION',?,?,CURRENT_TIMESTAMP)")) {
                    ps.setInt(1,idPedido);
                    ps.setString(2, FormateadorAuditoriaSupervisor.truncar(motivoEfectivo, FormateadorAuditoriaSupervisor.MAX_AUDITORIA_PEDIDOS));
                    ps.setString(3,actor);
                    ps.executeUpdate();
                }
                restaurarStockPedido(con, idPedido, FormateadorAuditoriaSupervisor.truncar(
                        "Anulación factura #" + idPedido + ": " + motivoEfectivo,
                        FormateadorAuditoriaSupervisor.MAX_INVENTARIO_MOVIMIENTOS), actor);
                String fecha=LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME);
                ResultadoAnulacionFacturaDto resultado=new ResultadoAnulacionFacturaDto(idPedido,version,false,"NC-"+idPedido,
                        numeroFactura,fecha,solicitud.motivo(),revertido.setScale(2,java.math.RoundingMode.HALF_UP));
                anexarAnulacionLedger(con,idPedido,"ANUL-"+idPedido,fecha,resultado.totalRevertidoBs(),solicitud.motivo(),leerRif(con));
                try(PreparedStatement ps=con.prepareStatement("UPDATE pedido_liquidaciones SET anulacion_idempotency_key=?,anulacion_payload_sha256=?,anulacion_respuesta_json=? WHERE id=?")) {
                    ps.setString(1,clave);ps.setString(2,hash);ps.setString(3,serializarAnulacion(resultado));ps.setLong(4,idLiquidacion);
                    if(ps.executeUpdate()!=1) throw new SQLException("No se conservó el resultado durable de la anulación.");
                }
                con.commit();return resultado;
            } catch(SQLException|RuntimeException ex) {
                try{con.rollback();}catch(SQLException rollback){ex.addSuppressed(rollback);}
                if(ex instanceof ExcepcionApi api) throw api;
                if(ex instanceof SQLException sql) {
                    if(esClaveDuplicada(sql)) throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,"La factura o la clave ya se usó en otra anulación.");
                    throw ErroresJdbcBackend.traducirErrorSql("Error registrando anulación fiscal",sql);
                }
                throw ex;
            } finally {try{con.setAutoCommit(true);}catch(SQLException ignored){}}
        } catch(SQLException ex) {throw ErroresJdbcBackend.traducirErrorSql("Error iniciando anulación fiscal",ex);}
    }

    @Override
    public ArqueoCajaDto consultarArqueo(LocalDate fecha) {
        try(Connection con=dataSource.getConnection()){return consultarArqueo(con,fecha);}
        catch(SQLException ex){throw ErroresJdbcBackend.traducirErrorSql("Error consultando arqueo de caja",ex);}
    }

    @Override
    public ResultadoCierreCajaDto cerrarCaja(SolicitudCierreCajaDto solicitud,String clave,String actor) {
        String hash=hashCierre(solicitud);
        try(Connection con=dataSource.getConnection()) {
            con.setAutoCommit(false);
            try {
                ResultadoCierreCajaDto previa=buscarCierrePorClave(con,clave,hash);
                if(previa!=null){con.commit();return previa;}
                if("TOTAL".equals(solicitud.tipo())) {
                    try(PreparedStatement ps=con.prepareStatement("SELECT id FROM cierres_caja WHERE tipo='TOTAL' AND fecha_jornada=? FOR UPDATE")) {
                        ps.setObject(1,solicitud.fechaJornada());try(ResultSet rs=ps.executeQuery()) {
                            if(rs.next()) throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,"Ya existe un Cierre Z para esta jornada.");
                        }
                    }
                }
                try(PreparedStatement ps=con.prepareStatement("SELECT id FROM pedidos WHERE estado='FINALIZADO' AND DATE(COALESCE(cerrada_en,fecha))=? ORDER BY id FOR UPDATE")) {
                    ps.setObject(1,solicitud.fechaJornada());try(ResultSet rs=ps.executeQuery()){while(rs.next()) { /* bloqueo de los pedidos que forman el snapshot */ }}
                }
                ArqueoCajaDto arqueo=consultarArqueo(con,solicitud.fechaJornada());
                BigDecimal diferenciaBs=solicitud.efectivoDeclaradoBs().subtract(arqueo.efectivoEsperadoBs()).setScale(2,java.math.RoundingMode.HALF_UP);
                BigDecimal diferenciaUsd=solicitud.efectivoDeclaradoUsd().subtract(arqueo.efectivoEsperadoUsd()).setScale(2,java.math.RoundingMode.HALF_UP);
                int id;
                String emision=LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
                try(PreparedStatement ps=con.prepareStatement("""
                        INSERT INTO cierres_caja(tipo,fecha_jornada,fecha_hora_emision,usuario_emisor,total_ventas_usd,total_ventas_bs,
                          efectivo_esperado_bs,efectivo_declarado_bs,diferencia_bs,estado_conciliacion_bs,
                          efectivo_esperado_usd,efectivo_declarado_usd,diferencia_usd,estado_conciliacion_usd,tasa_cambio,
                          idempotency_key,payload_sha256,snapshot_json)
                        VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                        """,Statement.RETURN_GENERATED_KEYS)) {
                    ps.setString(1,solicitud.tipo());ps.setObject(2,solicitud.fechaJornada());ps.setString(3,emision);ps.setString(4,actor);
                    ps.setBigDecimal(5,arqueo.ventasUsd());ps.setBigDecimal(6,arqueo.ventasBs());ps.setBigDecimal(7,arqueo.efectivoEsperadoBs());
                    ps.setBigDecimal(8,solicitud.efectivoDeclaradoBs());ps.setBigDecimal(9,diferenciaBs);ps.setString(10,estadoConciliacion(diferenciaBs));
                    ps.setBigDecimal(11,arqueo.efectivoEsperadoUsd());ps.setBigDecimal(12,solicitud.efectivoDeclaradoUsd());ps.setBigDecimal(13,diferenciaUsd);
                    ps.setString(14,estadoConciliacion(diferenciaUsd));ps.setBigDecimal(15,arqueo.tasaCambio());ps.setString(16,clave);ps.setString(17,hash);ps.setNull(18,Types.LONGVARCHAR);
                    if(ps.executeUpdate()!=1) throw new SQLException("No se insertó el cierre de caja.");
                    try(ResultSet rs=ps.getGeneratedKeys()){if(!rs.next())throw new SQLException("No se obtuvo el id del cierre.");id=rs.getInt(1);}
                }
                ResultadoCierreCajaDto resultado=new ResultadoCierreCajaDto(id,false,solicitud.tipo(),actor,
                        solicitud.efectivoDeclaradoBs(),solicitud.efectivoDeclaradoUsd(),diferenciaBs,diferenciaUsd,arqueo);
                try(PreparedStatement ps=con.prepareStatement("UPDATE cierres_caja SET snapshot_json=? WHERE id=?")) {
                    ps.setString(1,serializarCierre(resultado));ps.setInt(2,id);ps.executeUpdate();
                }
                if("TOTAL".equals(solicitud.tipo())) {
                    anexarCierreZLedger(con,id,solicitud.fechaJornada().toString(),arqueo.ventasBs(),arqueo.ventasUsd(),leerRif(con));
                    com.restaurante.backend.configuracion.RepositorioConfiguracionJdbc.revertirSwitchTasa2EnConexion(con, actor);
                }
                con.commit();return resultado;
            } catch(SQLException|RuntimeException ex) {
                try{con.rollback();}catch(SQLException rollback){ex.addSuppressed(rollback);}
                if(ex instanceof ExcepcionApi api) throw api;
                if(ex instanceof SQLException sql){if(esClaveDuplicada(sql)) throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,"Ya existe un cierre para la fecha o la clave ya fue utilizada.");throw ErroresJdbcBackend.traducirErrorSql("Error guardando Cierre Z",sql);}
                throw ex;
            } finally {try{con.setAutoCommit(true);}catch(SQLException ignored){}}
        } catch(SQLException ex){throw ErroresJdbcBackend.traducirErrorSql("Error iniciando Cierre Z",ex);}
    }

    private ArqueoCajaDto consultarArqueo(Connection con,LocalDate fecha) throws SQLException {
        BigDecimal totalUsd=BigDecimal.ZERO.setScale(2),totalBs=BigDecimal.ZERO.setScale(2),tasa=null,igtfUsd=BigDecimal.ZERO.setScale(2),igtfBs=BigDecimal.ZERO.setScale(2);
        try(PreparedStatement ps=con.prepareStatement("""
                SELECT COALESCE(SUM(total),0),COALESCE(SUM(total_bs),0),COALESCE(MAX(tasa_cambio),0),
                       COALESCE(SUM(igtf_total_usd),0),COALESCE(SUM(igtf_total_bs),0)
                FROM pedidos WHERE estado='FINALIZADO' AND DATE(COALESCE(cerrada_en,fecha))=?
                """)) {
            ps.setObject(1,fecha);try(ResultSet rs=ps.executeQuery()){rs.next();totalUsd=rs.getBigDecimal(1).setScale(2,java.math.RoundingMode.HALF_UP);
                totalBs=rs.getBigDecimal(2).setScale(2,java.math.RoundingMode.HALF_UP);tasa=rs.getBigDecimal(3);
                igtfUsd=rs.getBigDecimal(4).setScale(2,java.math.RoundingMode.HALF_UP);igtfBs=rs.getBigDecimal(5).setScale(2,java.math.RoundingMode.HALF_UP);}
        }
        if(tasa==null||tasa.signum()<=0) tasa=leerConfiguracion(con,"tasa_dolar","tasa_dolar");
        if(tasa==null||tasa.signum()<=0) throw new ExcepcionApi(CodigoErrorApi.SERVICIO_NO_DISPONIBLE,"No hay una tasa válida para el arqueo.");
        List<DetallePagoArqueoDto> pagos=new ArrayList<>();BigDecimal efectivoBs=BigDecimal.ZERO.setScale(2),efectivoUsd=BigDecimal.ZERO.setScale(2);
        try(PreparedStatement ps=con.prepareStatement("""
                SELECT pp.metodo_pago,pp.moneda,COALESCE(SUM(COALESCE(pp.monto_aplicado,pp.monto)),0)
                FROM pedido_pagos pp JOIN pedidos p ON p.id=pp.id_pedido
                WHERE p.estado='FINALIZADO' AND DATE(COALESCE(p.cerrada_en,p.fecha))=?
                GROUP BY pp.metodo_pago,pp.moneda ORDER BY pp.metodo_pago,pp.moneda
                """)) {
            ps.setObject(1,fecha);try(ResultSet rs=ps.executeQuery()){while(rs.next()) {
                String metodo=rs.getString(1),moneda=rs.getString(2);BigDecimal monto=rs.getBigDecimal(3).setScale(2,java.math.RoundingMode.HALF_UP);
                pagos.add(new DetallePagoArqueoDto(metodo,moneda,monto));
                if("EFECTIVO_BS".equalsIgnoreCase(metodo)&&"VES".equalsIgnoreCase(moneda)) efectivoBs=efectivoBs.add(monto);
                if("EFECTIVO_USD".equalsIgnoreCase(metodo)&&"USD".equalsIgnoreCase(moneda)) efectivoUsd=efectivoUsd.add(monto);
            }}
        }
        efectivoUsd=efectivoUsd.add(igtfUsd);
        if(igtfUsd.signum()>0) pagos.add(new DetallePagoArqueoDto("IGTF","USD",igtfUsd));
        if(igtfBs.signum()>0) pagos.add(new DetallePagoArqueoDto("IGTF","VES",igtfBs));
        return new ArqueoCajaDto(fecha,tasa,totalUsd,totalBs,efectivoBs,efectivoUsd,igtfUsd,igtfBs,pagos);
    }

    private ResultadoCierreCajaDto buscarCierrePorClave(Connection con,String clave,String hash) throws SQLException {
        try(PreparedStatement ps=con.prepareStatement("SELECT payload_sha256,snapshot_json FROM cierres_caja WHERE idempotency_key=? FOR UPDATE")) {
            ps.setString(1,clave);try(ResultSet rs=ps.executeQuery()){if(!rs.next())return null;
                if(!MessageDigest.isEqual(rs.getString(1).getBytes(StandardCharsets.US_ASCII),hash.getBytes(StandardCharsets.US_ASCII)))
                    throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,"La clave de idempotencia ya se usó con otro cierre.");
                try {ResultadoCierreCajaDto r=JSON.readValue(rs.getString(2),ResultadoCierreCajaDto.class);return new ResultadoCierreCajaDto(r.idCierre(),true,r.tipo(),r.usuarioEmisor(),r.efectivoDeclaradoBs(),r.efectivoDeclaradoUsd(),r.diferenciaBs(),r.diferenciaUsd(),r.arqueo());}
                catch(com.fasterxml.jackson.core.JsonProcessingException ex){throw new SQLException("No se pudo recuperar el snapshot de cierre.",ex);}
            }
        }
    }

    private static String estadoConciliacion(BigDecimal diferencia){return diferencia.signum()==0?"CUADRADO":diferencia.signum()>0?"SOBRANTE":"FALTANTE";}

    @Override
    public List<PedidoDto> listarPendientes(Integer idSala) {
        String sql = "SELECT id FROM pedidos WHERE estado='PENDIENTE' AND cerrada_en IS NULL"
                + (idSala == null ? "" : " AND id_sala=?") + " ORDER BY id_sala,num_mesa,id";
        try (Connection con=dataSource.getConnection()) {
            con.setAutoCommit(false);
            try (PreparedStatement ps=con.prepareStatement(sql)) {
                if (idSala != null) ps.setInt(1,idSala);
                List<PedidoDto> pedidos=new ArrayList<>();
                try(ResultSet rs=ps.executeQuery()) { while(rs.next()) pedidos.add(leerPedido(con,rs.getInt(1))); }
                con.commit();
                return List.copyOf(pedidos);
            } catch (SQLException | RuntimeException ex) {
                try { con.rollback(); } catch (SQLException rollback) { ex.addSuppressed(rollback); }
                throw ex;
            } finally {
                try { con.setAutoCommit(true); } catch (SQLException ignored) { }
            }
        } catch(SQLException ex) { throw ErroresJdbcBackend.traducirErrorSql("Error listando pedidos pendientes",ex); }
    }

    @Override
    public List<PedidoDto> listarHistorial(int limite) {
        int max = Math.max(1, Math.min(limite, 1000));
        String sql = "SELECT id FROM pedidos ORDER BY id DESC LIMIT ?";
        try (Connection con = dataSource.getConnection()) {
            con.setAutoCommit(false);
            try (PreparedStatement ps = con.prepareStatement(sql)) {
                ps.setInt(1, max);
                List<PedidoDto> pedidos = new ArrayList<>();
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        pedidos.add(leerPedido(con, rs.getInt(1), false));
                    }
                }
                con.commit();
                return List.copyOf(pedidos);
            } catch (SQLException | RuntimeException ex) {
                try { con.rollback(); } catch (SQLException rollback) { ex.addSuppressed(rollback); }
                throw ex;
            } finally {
                try { con.setAutoCommit(true); } catch (SQLException ignored) { }
            }
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error listando historial de pedidos", ex);
        }
    }

    @Override
    public PedidoDto obtenerPendiente(int idPedido) {
        try(Connection con=dataSource.getConnection()) {
            con.setAutoCommit(false);
            try {
                PedidoDto pedido = leerPedido(con,idPedido);
                con.commit();
                return pedido;
            } catch(SQLException | RuntimeException ex) {
                try { con.rollback(); } catch(SQLException rollback) { ex.addSuppressed(rollback); }
                throw ex;
            } finally {
                try { con.setAutoCommit(true); } catch(SQLException ignored) { }
            }
        } catch(SQLException ex) { throw ErroresJdbcBackend.traducirErrorSql("Error consultando pedido pendiente",ex); }
    }

    @Override
    public PedidoDto obtenerDocumento(int idPedido) {
        try(Connection con=dataSource.getConnection()) {
            con.setAutoCommit(false);
            try {
                PedidoDto pedido = leerPedido(con,idPedido,false);
                con.commit();
                return pedido;
            } catch(SQLException | RuntimeException ex) {
                try { con.rollback(); } catch(SQLException rollback) { ex.addSuppressed(rollback); }
                throw ex;
            } finally {
                try { con.setAutoCommit(true); } catch(SQLException ignored) { }
            }
        } catch(SQLException ex) { throw ErroresJdbcBackend.traducirErrorSql("Error consultando documento",ex); }
    }

    @Override
    public boolean anularFuga(int idPedido, int versionEsperada, String motivo, String actor) {
        try (Connection con = dataSource.getConnection()) {
            con.setAutoCommit(false);
            try {
                String estado;
                int version;
                boolean cerrada;
                try (PreparedStatement ps = con.prepareStatement(
                        "SELECT estado,version_precio,cerrada_en FROM pedidos WHERE id=? FOR UPDATE")) {
                    ps.setInt(1, idPedido);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) throw new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO, "Pedido no encontrado: #" + idPedido);
                        estado = rs.getString("estado");
                        version = rs.getInt("version_precio");
                        cerrada = rs.getTimestamp("cerrada_en") != null;
                    }
                }
                if (!"PENDIENTE".equalsIgnoreCase(estado) || cerrada) {
                    throw new ExcepcionApi(CodigoErrorApi.CONFLICTO, "Solo se puede anular por fuga una cuenta pendiente abierta.");
                }
                if (version != versionEsperada) {
                    throw new ExcepcionApi(CodigoErrorApi.CONFLICTO, "La cuenta cambió desde la consulta; actualiza antes de anular.");
                }
                try (PreparedStatement ps = con.prepareStatement("SELECT COUNT(*) FROM pedido_pagos WHERE id_pedido=?")) {
                    ps.setInt(1, idPedido);
                    try (ResultSet rs = ps.executeQuery()) {
                        rs.next();
                        if (rs.getInt(1) > 0) throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,
                                "La cuenta tiene pagos registrados y requiere el flujo formal de devolución.");
                    }
                }
                try (PreparedStatement ps = con.prepareStatement(
                        "UPDATE pedidos SET estado='ANULADO',version_precio=version_precio+1 WHERE id=? AND estado='PENDIENTE' AND version_precio=?")) {
                    ps.setInt(1, idPedido); ps.setInt(2, versionEsperada);
                    if (ps.executeUpdate() != 1) throw new ExcepcionApi(CodigoErrorApi.CONFLICTO, "El pedido cambió durante la anulación.");
                }
                try (PreparedStatement ps = con.prepareStatement(
                        "INSERT INTO auditoria_pedidos(id_pedido,accion,motivo,usuario,fecha_hora) VALUES(?,'ANULACION',?,?,CURRENT_TIMESTAMP)")) {
                    ps.setInt(1, idPedido);
                    ps.setString(2, FormateadorAuditoriaSupervisor.truncar(motivo, FormateadorAuditoriaSupervisor.MAX_AUDITORIA_PEDIDOS));
                    ps.setString(3, actor);
                    ps.executeUpdate();
                }
                restaurarStockPedido(con, idPedido, FormateadorAuditoriaSupervisor.truncar(
                        "Anulación fuga #" + idPedido + ": " + motivo,
                        FormateadorAuditoriaSupervisor.MAX_INVENTARIO_MOVIMIENTOS), actor);
                MesasUnidasBackendJdbc.liberarMesasUnidasDePedido(con, idPedido);
                MetadatosMesaBackendJdbc.limpiarMetadatosPedido(con, idPedido);
                con.commit();
                return true;
            } catch (SQLException | RuntimeException ex) {
                try { con.rollback(); } catch (SQLException rollback) { ex.addSuppressed(rollback); }
                if (ex instanceof ExcepcionApi api) throw api;
                if (ex instanceof SQLException sql) throw ErroresJdbcBackend.traducirErrorSql("Error anulando cuenta por fuga", sql);
                throw ex;
            } finally {
                try { con.setAutoCommit(true); } catch (SQLException ignored) { }
            }
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error iniciando anulación por fuga", ex);
        }
    }

    @Override
    public ResultadoComandaDto anularFugaConRetiro(int idPedido, int versionEsperada, String motivo,
            String actor, boolean imprimirEnCliente) {
        try (Connection con = dataSource.getConnection()) {
            con.setAutoCommit(false);
            try {
                int idSala;
                int numMesa;
                String estado;
                int version;
                boolean cerrada;
                try (PreparedStatement ps = con.prepareStatement(
                        "SELECT id_sala, num_mesa, estado, version_precio, cerrada_en FROM pedidos WHERE id=? FOR UPDATE")) {
                    ps.setInt(1, idPedido);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) throw new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO, "Pedido no encontrado: #" + idPedido);
                        idSala = rs.getInt("id_sala");
                        numMesa = rs.getInt("num_mesa");
                        estado = rs.getString("estado");
                        version = rs.getInt("version_precio");
                        cerrada = rs.getTimestamp("cerrada_en") != null;
                    }
                }
                if (!"PENDIENTE".equalsIgnoreCase(estado) || cerrada) {
                    throw new ExcepcionApi(CodigoErrorApi.CONFLICTO, "Solo se puede retirar el último ítem de una cuenta pendiente abierta.");
                }
                if (version != versionEsperada) {
                    throw new ExcepcionApi(CodigoErrorApi.CONFLICTO, "La cuenta cambió desde la consulta; actualiza antes de cancelar.");
                }
                try (PreparedStatement ps = con.prepareStatement("SELECT COUNT(*) FROM pedido_pagos WHERE id_pedido=?")) {
                    ps.setInt(1, idPedido);
                    try (ResultSet rs = ps.executeQuery()) {
                        rs.next();
                        if (rs.getInt(1) > 0) throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,
                                "La cuenta tiene pagos registrados y requiere el flujo formal de devolución.");
                    }
                }
                List<com.restaurante.shared.dto.MovimientoComandaDto> retiros =
                        calcularAjuste(leerEstadoPreparado(con, idPedido), List.of());
                long idMarcha = insertarMarchaConMovimientos(con, idPedido, actor, retiros, "", null, "AJUSTE");
                int secuencia = consultarSecuencia(con, idMarcha);

                restaurarStockPedido(con, idPedido, FormateadorAuditoriaSupervisor.truncar(
                        "Retiro último ítem #" + idPedido + ": " + motivo,
                        FormateadorAuditoriaSupervisor.MAX_INVENTARIO_MOVIMIENTOS), actor);

                try (PreparedStatement ps = con.prepareStatement(
                        "UPDATE pedidos SET estado='ANULADO',version_precio=version_precio+1 WHERE id=? AND estado='PENDIENTE' AND version_precio=?")) {
                    ps.setInt(1, idPedido); ps.setInt(2, versionEsperada);
                    if (ps.executeUpdate() != 1) throw new ExcepcionApi(CodigoErrorApi.CONFLICTO, "El pedido cambió durante la anulación.");
                }
                try (PreparedStatement ps = con.prepareStatement(
                        "INSERT INTO auditoria_pedidos(id_pedido,accion,motivo,usuario,fecha_hora) VALUES(?,'ANULACION',?,?,CURRENT_TIMESTAMP)")) {
                    ps.setInt(1, idPedido);
                    ps.setString(2, FormateadorAuditoriaSupervisor.truncar(motivo, FormateadorAuditoriaSupervisor.MAX_AUDITORIA_PEDIDOS));
                    ps.setString(3, actor);
                    ps.executeUpdate();
                }
                MesasUnidasBackendJdbc.liberarMesasUnidasDePedido(con, idPedido);
                MetadatosMesaBackendJdbc.limpiarMetadatosPedido(con, idPedido);
                ResultadoComandaDto resultado = new ResultadoComandaDto(
                        idPedido, idSala, numMesa, Math.max(1, retiros.size()), idMarcha, secuencia, version + 1, false,
                        new com.restaurante.shared.dto.ComandaDto(idMarcha, idPedido, secuencia, "AJUSTE", retiros));
                con.commit();
                return resultado;
            } catch (SQLException | RuntimeException ex) {
                try { con.rollback(); } catch (SQLException rollback) { ex.addSuppressed(rollback); }
                if (ex instanceof ExcepcionApi api) throw api;
                if (ex instanceof SQLException sql) throw ErroresJdbcBackend.traducirErrorSql("Error anulando cuenta con retiro a cocina", sql);
                throw ex;
            } finally {
                try { con.setAutoCommit(true); } catch (SQLException ignored) { }
            }
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error iniciando anulación con retiro a cocina", ex);
        }
    }

    @Override
    public com.restaurante.shared.dto.ResultadoCambiarMesaDto cambiarMesa(
            int idPedido, com.restaurante.shared.dto.SolicitudCambiarMesaDto solicitud, String actor) {
        try (Connection con = dataSource.getConnection()) {
            con.setAutoCommit(false);
            try {
                int idSalaOrigen;
                int numMesaOrigen;
                String tipoPedido;
                String estado;
                int version;
                boolean cerrada;
                String nombreMesonero;
                try (PreparedStatement ps = con.prepareStatement(
                        "SELECT id_sala, num_mesa, tipo_pedido, estado, version_precio, cerrada_en, mesonero_nombre "
                                + "FROM pedidos WHERE id=? FOR UPDATE")) {
                    ps.setInt(1, idPedido);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            throw new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO, "Pedido no encontrado: #" + idPedido);
                        }
                        idSalaOrigen = rs.getInt("id_sala");
                        numMesaOrigen = rs.getInt("num_mesa");
                        tipoPedido = rs.getString("tipo_pedido");
                        estado = rs.getString("estado");
                        version = rs.getInt("version_precio");
                        cerrada = rs.getTimestamp("cerrada_en") != null;
                        nombreMesonero = rs.getString("mesonero_nombre");
                    }
                }
                if (!"MESA".equalsIgnoreCase(tipoPedido)) {
                    throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                            "Solo se pueden cambiar de mesa pedidos de tipo MESA.");
                }
                if (!"PENDIENTE".equalsIgnoreCase(estado) || cerrada) {
                    throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,
                            "Solo se pueden cambiar de mesa cuentas pendientes abiertas.");
                }
                if (version != solicitud.versionEsperada()) {
                    throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,
                            "La cuenta cambió en otra estación; actualiza antes de cambiar de mesa.");
                }
                if (idSalaOrigen == solicitud.idSalaDestino() && numMesaOrigen == solicitud.numeroMesaDestino()) {
                    throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                            "La mesa destino debe ser distinta a la mesa actual.");
                }
                verificarSinBloqueoCobroActivo(con, idPedido);

                String nombreSalaOrigen = consultarNombreSala(con, idSalaOrigen);
                String nombreSalaDestino;
                int capacidadDestino;
                try (PreparedStatement ps = con.prepareStatement(
                        "SELECT nombre, mesas FROM salas WHERE id=?")) {
                    ps.setInt(1, solicitud.idSalaDestino());
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                                    "La sala destino no existe: #" + solicitud.idSalaDestino());
                        }
                        nombreSalaDestino = rs.getString("nombre");
                        capacidadDestino = rs.getInt("mesas");
                    }
                }
                if (solicitud.numeroMesaDestino() < 1 || solicitud.numeroMesaDestino() > capacidadDestino) {
                    throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                            "La mesa destino #" + solicitud.numeroMesaDestino()
                                    + " está fuera del rango de la sala '" + nombreSalaDestino
                                    + "' (1-" + capacidadDestino + ").");
                }
                try (PreparedStatement ps = con.prepareStatement(
                        "SELECT id FROM pedidos WHERE id_sala=? AND num_mesa=? "
                                + "AND estado='PENDIENTE' AND cerrada_en IS NULL FOR UPDATE")) {
                    ps.setInt(1, solicitud.idSalaDestino());
                    ps.setInt(2, solicitud.numeroMesaDestino());
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next()) {
                            throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,
                                    "La mesa destino ya está ocupada por otra cuenta abierta.");
                        }
                    }
                }
                MesasUnidasBackendJdbc.verificarMesaNoUnidaFisicamente(
                        con, solicitud.idSalaDestino(), solicitud.numeroMesaDestino());

                try (PreparedStatement ps = con.prepareStatement(
                        "UPDATE pedidos SET id_sala=?, num_mesa=?, version_precio=version_precio+1 "
                                + "WHERE id=? AND estado='PENDIENTE' AND cerrada_en IS NULL AND version_precio=?")) {
                    ps.setInt(1, solicitud.idSalaDestino());
                    ps.setInt(2, solicitud.numeroMesaDestino());
                    ps.setInt(3, idPedido);
                    ps.setInt(4, solicitud.versionEsperada());
                    if (ps.executeUpdate() != 1) {
                        throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,
                                "El pedido cambió durante el traslado de mesa.");
                    }
                } catch (java.sql.SQLIntegrityConstraintViolationException dup) {
                    throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,
                            "La mesa destino ya está ocupada por otra cuenta abierta.");
                }
                MesasUnidasBackendJdbc.liberarMesasUnidasDePedido(con, idPedido);

                String resumenAuditoria = nombreSalaOrigen + " M-" + numMesaOrigen
                        + " -> " + nombreSalaDestino + " M-" + solicitud.numeroMesaDestino();
                if (!solicitud.motivo().isBlank()) {
                    resumenAuditoria = resumenAuditoria + " | " + solicitud.motivo();
                }
                if (resumenAuditoria.length() > 255) {
                    resumenAuditoria = resumenAuditoria.substring(0, 255);
                }
                try (PreparedStatement ps = con.prepareStatement(
                        "INSERT INTO auditoria_pedidos(id_pedido,accion,motivo,usuario,fecha_hora) "
                                + "VALUES(?,'CAMBIO_MESA',?,?,CURRENT_TIMESTAMP)")) {
                    ps.setInt(1, idPedido);
                    ps.setString(2, resumenAuditoria);
                    ps.setString(3, actor);
                    ps.executeUpdate();
                }

                boolean tieneComandas = false;
                try (PreparedStatement ps = con.prepareStatement(
                        "SELECT 1 FROM comandas_marchas WHERE id_pedido=? LIMIT 1")) {
                    ps.setInt(1, idPedido);
                    try (ResultSet rs = ps.executeQuery()) {
                        tieneComandas = rs.next();
                    }
                }
                boolean tieneCocina = false;
                boolean tieneBarra = false;
                try (PreparedStatement ps = con.prepareStatement(
                        "SELECT enviar_cocina FROM detalle_pedidos WHERE id_pedido=? AND cantidad > 0")) {
                    ps.setInt(1, idPedido);
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            if (rs.getInt(1) == 1) {
                                tieneCocina = true;
                            } else {
                                tieneBarra = true;
                            }
                        }
                    }
                }
                if (tieneCocina) {
                    tieneComandas = true;
                }
                java.util.List<String> destinos = new java.util.ArrayList<>();
                if (tieneComandas) {
                    if (tieneCocina) destinos.add("COCINA");
                    if (tieneBarra) destinos.add("BARRA");
                    if (destinos.isEmpty()) destinos.add("COCINA");
                }

                con.commit();
                return new com.restaurante.shared.dto.ResultadoCambiarMesaDto(
                        idPedido,
                        idSalaOrigen, nombreSalaOrigen, numMesaOrigen,
                        solicitud.idSalaDestino(), nombreSalaDestino, solicitud.numeroMesaDestino(),
                        version + 1,
                        nombreMesonero,
                        solicitud.motivo(),
                        tieneComandas,
                        destinos);
            } catch (SQLException | RuntimeException ex) {
                try { con.rollback(); } catch (SQLException rollback) { ex.addSuppressed(rollback); }
                if (ex instanceof ExcepcionApi api) throw api;
                if (ex instanceof SQLException sql) throw ErroresJdbcBackend.traducirErrorSql("Error cambiando de mesa", sql);
                throw ex;
            } finally {
                try { con.setAutoCommit(true); } catch (SQLException ignored) { }
            }
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error iniciando cambio de mesa", ex);
        }
    }

    private static void verificarSinBloqueoCobroActivo(Connection con, int idPedido) throws SQLException {
        final long ttlMs = 180_000L;
        try (PreparedStatement ps = con.prepareStatement(
                "SELECT valor FROM configuracion_sistema WHERE clave=? FOR UPDATE")) {
            ps.setString(1, claveBloqueoCobro(idPedido));
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return;
                String valor = rs.getString(1);
                if (valor == null || valor.isBlank()) return;
                String[] partes = valor.split("\\|");
                if (partes.length < 4) return;
                try {
                    long ts = Long.parseLong(partes[3].trim());
                    if ((System.currentTimeMillis() - ts) < ttlMs) {
                        String ocupante = partes[2] != null && !partes[2].isBlank() ? partes[2].trim() : "otro usuario";
                        throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,
                                "La mesa está en proceso de cobro por " + ocupante + ".");
                    }
                } catch (NumberFormatException ignored) {
                    // Lease malformado no debe bloquear indefinidamente
                }
            }
        }
    }

    private static String consultarNombreSala(Connection con, int idSala) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement("SELECT nombre FROM salas WHERE id=?")) {
            ps.setInt(1, idSala);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && rs.getString(1) != null ? rs.getString(1) : ("Sala " + idSala);
            }
        }
    }

    @Override
    public com.restaurante.shared.dto.ResultadoUnirMesasDto unirMesas(
            int idPedidoOrigen, com.restaurante.shared.dto.SolicitudUnirMesasDto solicitud, String actor) {
        int idPedidoDestino = solicitud.idPedidoDestino();
        if (idPedidoOrigen <= 0 || idPedidoDestino <= 0 || idPedidoOrigen == idPedidoDestino) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                    "Los pedidos origen y destino deben ser válidos y distintos.");
        }
        record FilaPedidoFusion(int id, int idSala, int numMesa, String tipoPedido, String estado, int version,
                boolean cerrada, BigDecimal tasaCambio, BigDecimal ivaPorcentaje,
                String clienteNombre, String clienteDocumento, Integer idMesonero, String mesoneroNombre) {}

        try (Connection con = dataSource.getConnection()) {
            con.setAutoCommit(false);
            try {
                // Bloqueo FOR UPDATE siempre en orden ascendente de ID para evitar deadlocks cruzados
                int primero = Math.min(idPedidoOrigen, idPedidoDestino);
                int segundo = Math.max(idPedidoOrigen, idPedidoDestino);
                Map<Integer, FilaPedidoFusion> filas = new LinkedHashMap<>();
                for (int idLock : new int[]{primero, segundo}) {
                    try (PreparedStatement ps = con.prepareStatement(
                            "SELECT id, id_sala, num_mesa, tipo_pedido, estado, version_precio, cerrada_en, "
                                    + "tasa_cambio, iva_porcentaje, cliente_nombre, cliente_documento, "
                                    + "id_mesonero, mesonero_nombre FROM pedidos WHERE id=? FOR UPDATE")) {
                        ps.setInt(1, idLock);
                        try (ResultSet rs = ps.executeQuery()) {
                            if (!rs.next()) {
                                throw new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO, "Pedido no encontrado: #" + idLock);
                            }
                            int rawMesonero = rs.getInt("id_mesonero");
                            Integer idMes = rs.wasNull() ? null : rawMesonero;
                            filas.put(idLock, new FilaPedidoFusion(
                                    rs.getInt("id"),
                                    rs.getInt("id_sala"),
                                    rs.getInt("num_mesa"),
                                    rs.getString("tipo_pedido"),
                                    rs.getString("estado"),
                                    rs.getInt("version_precio"),
                                    rs.getTimestamp("cerrada_en") != null,
                                    rs.getBigDecimal("tasa_cambio"),
                                    rs.getBigDecimal("iva_porcentaje"),
                                    rs.getString("cliente_nombre"),
                                    rs.getString("cliente_documento"),
                                    idMes,
                                    rs.getString("mesonero_nombre")));
                        }
                    }
                }
                FilaPedidoFusion orig = filas.get(idPedidoOrigen);
                FilaPedidoFusion dest = filas.get(idPedidoDestino);

                if (!"MESA".equalsIgnoreCase(orig.tipoPedido()) || !"MESA".equalsIgnoreCase(dest.tipoPedido())) {
                    throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                            "Solo se pueden unir pedidos de tipo MESA.");
                }
                if (!"PENDIENTE".equalsIgnoreCase(orig.estado()) || orig.cerrada()) {
                    throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,
                            "La cuenta origen (#" + idPedidoOrigen + ") ya no está pendiente abierta.");
                }
                if (!"PENDIENTE".equalsIgnoreCase(dest.estado()) || dest.cerrada()) {
                    throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,
                            "La cuenta destino (#" + idPedidoDestino + ") ya no está pendiente abierta.");
                }
                if (orig.version() != solicitud.versionEsperadaOrigen()) {
                    throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,
                            "La cuenta origen cambió en otra estación; actualiza antes de unir mesas.");
                }
                if (dest.version() != solicitud.versionEsperadaDestino()) {
                    throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,
                            "La cuenta destino cambió en otra estación; actualiza antes de unir mesas.");
                }

                // Verificar bloqueo de cobro en orden ascendente de ID
                verificarSinBloqueoCobroActivo(con, primero);
                verificarSinBloqueoCobroActivo(con, segundo);

                // Ninguno de los pedidos puede tener pagos, liquidaciones ni movimientos de saldo registrados
                for (int idCheck : new int[]{primero, segundo}) {
                    for (String tablaFin : new String[]{"pedido_pagos", "pedido_liquidaciones", "pedido_saldos_movimientos"}) {
                        try (PreparedStatement ps = con.prepareStatement("SELECT COUNT(*) FROM " + tablaFin + " WHERE id_pedido=?")) {
                            ps.setInt(1, idCheck);
                            try (ResultSet rs = ps.executeQuery()) {
                                rs.next();
                                if (rs.getInt(1) > 0) {
                                    throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,
                                            "No se puede unir la cuenta #" + idCheck + " porque ya tiene movimientos financieros registrados.");
                                }
                            }
                        }
                    }
                }

                String nombreSalaOrigen = consultarNombreSala(con, orig.idSala());
                String nombreSalaDestino = consultarNombreSala(con, dest.idSala());

                // Trasladar líneas de detalle del origen al destino
                int itemsTransferidos;
                try (PreparedStatement ps = con.prepareStatement(
                        "UPDATE detalle_pedidos SET id_pedido=? WHERE id_pedido=?")) {
                    ps.setInt(1, idPedidoDestino);
                    ps.setInt(2, idPedidoOrigen);
                    itemsTransferidos = ps.executeUpdate();
                }

                // Leer todas las líneas del destino y recalcular totales monetarios exactos
                BigDecimal tasaDestino = dest.tasaCambio() != null && dest.tasaCambio().signum() > 0
                        ? dest.tasaCambio()
                        : (orig.tasaCambio() != null && orig.tasaCambio().signum() > 0 ? orig.tasaCambio() : BigDecimal.ONE);
                BigDecimal ivaDefault = dest.ivaPorcentaje() != null ? dest.ivaPorcentaje() : BigDecimal.ZERO;
                List<LineaPedidoCalculo> lineasCalculo = new ArrayList<>();
                boolean tieneCocina = false;
                boolean tieneBarra = false;
                try (PreparedStatement ps = con.prepareStatement(
                        "SELECT precio, cantidad, moneda_base, aplica_iva, precio_incluye_iva, iva_porcentaje, enviar_cocina "
                                + "FROM detalle_pedidos WHERE id_pedido=? AND cantidad > 0")) {
                    ps.setInt(1, idPedidoDestino);
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            BigDecimal precio = rs.getBigDecimal("precio");
                            int cant = rs.getInt("cantidad");
                            String moneda = rs.getString("moneda_base");
                            if (moneda == null || moneda.isBlank()) moneda = "USD";
                            boolean aplicaIva = rs.getInt("aplica_iva") == 1;
                            int incRaw = rs.getInt("precio_incluye_iva");
                            boolean incluyeIva = !rs.wasNull() && incRaw == 1;
                            BigDecimal ivaLinea = rs.getBigDecimal("iva_porcentaje");
                            if (ivaLinea == null) ivaLinea = aplicaIva ? ivaDefault : BigDecimal.ZERO;
                            lineasCalculo.add(new LineaPedidoCalculo(precio, cant, moneda, aplicaIva, incluyeIva, ivaLinea));
                            if (rs.getInt("enviar_cocina") == 1) tieneCocina = true;
                            else tieneBarra = true;
                        }
                    }
                }
                var calculo = CalculadoraMonetariaPedido.calcularPedido(lineasCalculo, tasaDestino);

                // Herencia de cliente fiscal y mesonero si destino es genérico o vacío
                String clienteNombreFinal = dest.clienteNombre();
                String clienteDocFinal = dest.clienteDocumento();
                boolean destClienteGenerico = clienteNombreFinal == null || clienteNombreFinal.isBlank()
                        || "Consumidor Final".equalsIgnoreCase(clienteNombreFinal.trim());
                boolean origTieneCliente = orig.clienteNombre() != null && !orig.clienteNombre().isBlank()
                        && !"Consumidor Final".equalsIgnoreCase(orig.clienteNombre().trim());
                if (destClienteGenerico && origTieneCliente) {
                    clienteNombreFinal = orig.clienteNombre();
                    clienteDocFinal = orig.clienteDocumento();
                }
                Integer idMesoneroFinal = dest.idMesonero();
                String mesoneroNombreFinal = dest.mesoneroNombre();
                if (idMesoneroFinal == null && orig.idMesonero() != null) {
                    idMesoneroFinal = orig.idMesonero();
                    mesoneroNombreFinal = orig.mesoneroNombre();
                }

                // Actualizar pedido destino con totales recalculados y nueva versión
                try (PreparedStatement ps = con.prepareStatement(
                        "UPDATE pedidos SET subtotal=?, iva_monto=?, total=?, subtotal_bs=?, iva_bs=?, total_bs=?, "
                                + "cliente_nombre=?, cliente_documento=?, id_mesonero=?, mesonero_nombre=?, "
                                + "version_precio=version_precio+1 "
                                + "WHERE id=? AND estado='PENDIENTE' AND cerrada_en IS NULL AND version_precio=?")) {
                    ps.setBigDecimal(1, calculo.subtotalUsd());
                    ps.setBigDecimal(2, calculo.ivaUsd());
                    ps.setBigDecimal(3, calculo.totalUsd());
                    ps.setBigDecimal(4, calculo.subtotalVes());
                    ps.setBigDecimal(5, calculo.ivaVes());
                    ps.setBigDecimal(6, calculo.totalVes());
                    ps.setString(7, clienteNombreFinal != null ? clienteNombreFinal : "Consumidor Final");
                    ps.setString(8, clienteDocFinal != null ? clienteDocFinal : "V-00000000");
                    if (idMesoneroFinal == null) ps.setNull(9, Types.INTEGER); else ps.setInt(9, idMesoneroFinal);
                    if (mesoneroNombreFinal == null) ps.setNull(10, Types.VARCHAR); else ps.setString(10, mesoneroNombreFinal);
                    ps.setInt(11, idPedidoDestino);
                    ps.setInt(12, solicitud.versionEsperadaDestino());
                    if (ps.executeUpdate() != 1) {
                        throw new ExcepcionApi(CodigoErrorApi.CONFLICTO, "La cuenta destino cambió durante la fusión.");
                    }
                }

                // Cerrar pedido origen como ANULADO con totales 0.00 (libera la mesa sin tocar stock)
                try (PreparedStatement ps = con.prepareStatement(
                        "UPDATE pedidos SET estado='ANULADO', subtotal=0.00, iva_monto=0.00, total=0.00, "
                                + "subtotal_bs=0.00, iva_bs=0.00, total_bs=0.00, version_precio=version_precio+1 "
                                + "WHERE id=? AND estado='PENDIENTE' AND cerrada_en IS NULL AND version_precio=?")) {
                    ps.setInt(1, idPedidoOrigen);
                    ps.setInt(2, solicitud.versionEsperadaOrigen());
                    if (ps.executeUpdate() != 1) {
                        throw new ExcepcionApi(CodigoErrorApi.CONFLICTO, "La cuenta origen cambió durante la fusión.");
                    }
                }

                // Auditoría FUSION_MESA en ambos pedidos
                String sufijoMotivo = solicitud.motivo().isBlank() ? "" : (" | " + solicitud.motivo());
                String audDestino = "Absorbió cuenta #" + idPedidoOrigen + " (" + nombreSalaOrigen + " M-" + orig.numMesa()
                        + ") -> " + nombreSalaDestino + " M-" + dest.numMesa() + " (+" + itemsTransferidos + " líneas)" + sufijoMotivo;
                if (audDestino.length() > 255) audDestino = audDestino.substring(0, 255);
                String audOrigen = "Fusionada en cuenta #" + idPedidoDestino + " (" + nombreSalaDestino + " M-" + dest.numMesa() + ")" + sufijoMotivo;
                if (audOrigen.length() > 255) audOrigen = audOrigen.substring(0, 255);

                try (PreparedStatement ps = con.prepareStatement(
                        "INSERT INTO auditoria_pedidos(id_pedido,accion,motivo,usuario,fecha_hora) "
                                + "VALUES(?,'FUSION_MESA',?,?,CURRENT_TIMESTAMP)")) {
                    ps.setInt(1, idPedidoDestino);
                    ps.setString(2, audDestino);
                    ps.setString(3, actor);
                    ps.executeUpdate();

                    ps.setInt(1, idPedidoOrigen);
                    ps.setString(2, audOrigen);
                    ps.setString(3, actor);
                    ps.executeUpdate();
                }

                // Detectar comandas enviadas en origen o destino
                boolean tieneComandas = false;
                try (PreparedStatement ps = con.prepareStatement(
                        "SELECT 1 FROM comandas_marchas WHERE id_pedido IN (?,?) LIMIT 1")) {
                    ps.setInt(1, idPedidoOrigen);
                    ps.setInt(2, idPedidoDestino);
                    try (ResultSet rs = ps.executeQuery()) {
                        tieneComandas = rs.next();
                    }
                }
                if (tieneCocina) tieneComandas = true;
                List<String> destinosCocina = new ArrayList<>();
                if (tieneComandas) {
                    if (tieneCocina) destinosCocina.add("COCINA");
                    if (tieneBarra) destinosCocina.add("BARRA");
                    if (destinosCocina.isEmpty()) destinosCocina.add("COCINA");
                }

                MesasUnidasBackendJdbc.vincularYTransferirEnFusion(
                        con,
                        idPedidoOrigen, orig.idSala(), orig.numMesa(),
                        idPedidoDestino, dest.idSala(), dest.numMesa(),
                        solicitud.mantenerMesaOrigenOcupada());
                MetadatosMesaBackendJdbc.heredarAliasYLimpiarOrigenEnFusion(con, idPedidoOrigen, idPedidoDestino);

                con.commit();
                return new com.restaurante.shared.dto.ResultadoUnirMesasDto(
                        idPedidoOrigen, orig.idSala(), nombreSalaOrigen, orig.numMesa(),
                        idPedidoDestino, dest.idSala(), nombreSalaDestino, dest.numMesa(),
                        dest.version() + 1,
                        itemsTransferidos,
                        calculo.totalUsd(),
                        calculo.totalVes(),
                        mesoneroNombreFinal,
                        solicitud.motivo(),
                        tieneComandas,
                        destinosCocina,
                        solicitud.mantenerMesaOrigenOcupada());
            } catch (SQLException | RuntimeException ex) {
                try { con.rollback(); } catch (SQLException rollback) { ex.addSuppressed(rollback); }
                if (ex instanceof ExcepcionApi api) throw api;
                if (ex instanceof SQLException sql) throw ErroresJdbcBackend.traducirErrorSql("Error uniendo mesas", sql);
                throw ex;
            } finally {
                try { con.setAutoCommit(true); } catch (SQLException ignored) { }
            }
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error iniciando unión de mesas", ex);
        }
    }

    @Override
    public com.restaurante.shared.dto.ResultadoDesvincularMesaDto desvincularMesaUnida(
            int idSala, int numMesa, String actor) {
        if (idSala <= 0 || numMesa <= 0) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "La sala y el número de mesa deben ser positivos.");
        }
        try (Connection con = dataSource.getConnection()) {
            con.setAutoCommit(false);
            try {
                var res = MesasUnidasBackendJdbc.desvincularMesa(con, idSala, numMesa, actor);
                con.commit();
                return res;
            } catch (SQLException | RuntimeException ex) {
                try { con.rollback(); } catch (SQLException rollback) { ex.addSuppressed(rollback); }
                if (ex instanceof ExcepcionApi api) throw api;
                if (ex instanceof SQLException sql) throw ErroresJdbcBackend.traducirErrorSql("Error desvinculando mesa", sql);
                throw ex;
            } finally {
                try { con.setAutoCommit(true); } catch (SQLException ignored) { }
            }
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error iniciando desvinculación de mesa", ex);
        }
    }

    @Override
    public com.restaurante.shared.dto.ResultadoAnexarMesaLibreDto anexarMesaLibre(
            int idPedidoPrincipal, com.restaurante.shared.dto.SolicitudAnexarMesaLibreDto solicitud, String actor) {
        try (Connection con = dataSource.getConnection()) {
            con.setAutoCommit(false);
            try {
                var res = MesasUnidasBackendJdbc.anexarMesaLibre(
                        con, idPedidoPrincipal, solicitud.idSalaSecundaria(), solicitud.numMesaSecundaria(),
                        solicitud.motivo(), actor);
                con.commit();
                return res;
            } catch (SQLException | RuntimeException ex) {
                try { con.rollback(); } catch (SQLException rollback) { ex.addSuppressed(rollback); }
                if (ex instanceof ExcepcionApi api) throw api;
                if (ex instanceof SQLException sql) throw ErroresJdbcBackend.traducirErrorSql("Error anexando mesa libre", sql);
                throw ex;
            } finally {
                try { con.setAutoCommit(true); } catch (SQLException ignored) { }
            }
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error iniciando anexo de mesa libre", ex);
        }
    }

    @Override
    public boolean marcarMesaLista(int idSala, int numMesa, String actor) {
        if (idSala <= 0 || numMesa <= 0) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "La sala y el número de mesa deben ser positivos.");
        }
        try (Connection con = dataSource.getConnection()) {
            con.setAutoCommit(false);
            try {
                boolean estaba = MetadatosMesaBackendJdbc.marcarMesaLista(con, idSala, numMesa);
                con.commit();
                return estaba;
            } catch (SQLException | RuntimeException ex) {
                try { con.rollback(); } catch (SQLException rollback) { ex.addSuppressed(rollback); }
                if (ex instanceof ExcepcionApi api) throw api;
                if (ex instanceof SQLException sql) throw ErroresJdbcBackend.traducirErrorSql("Error marcando mesa lista", sql);
                throw ex;
            } finally {
                try { con.setAutoCommit(true); } catch (SQLException ignored) { }
            }
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error iniciando marcar mesa lista", ex);
        }
    }

    @Override
    public long marcarPreFactura(int idPedido, String actor) {
        if (idPedido <= 0) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El identificador del pedido debe ser positivo.");
        }
        try (Connection con = dataSource.getConnection()) {
            con.setAutoCommit(false);
            try {
                long ts = MetadatosMesaBackendJdbc.marcarPreFacturaPrimeraVez(con, idPedido);
                con.commit();
                return ts;
            } catch (SQLException | RuntimeException ex) {
                try { con.rollback(); } catch (SQLException rollback) { ex.addSuppressed(rollback); }
                if (ex instanceof ExcepcionApi api) throw api;
                if (ex instanceof SQLException sql) throw ErroresJdbcBackend.traducirErrorSql("Error marcando pre-factura", sql);
                throw ex;
            } finally {
                try { con.setAutoCommit(true); } catch (SQLException ignored) { }
            }
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error iniciando marca de pre-factura", ex);
        }
    }

    @Override
    public String actualizarAliasPedido(int idPedido, String alias, String actor) {
        if (idPedido <= 0) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El identificador del pedido debe ser positivo.");
        }
        try (Connection con = dataSource.getConnection()) {
            con.setAutoCommit(false);
            try {
                String guardado = MetadatosMesaBackendJdbc.guardarAlias(con, idPedido, alias);
                con.commit();
                return guardado;
            } catch (SQLException | RuntimeException ex) {
                try { con.rollback(); } catch (SQLException rollback) { ex.addSuppressed(rollback); }
                if (ex instanceof ExcepcionApi api) throw api;
                if (ex instanceof SQLException sql) throw ErroresJdbcBackend.traducirErrorSql("Error actualizando alias de mesa", sql);
                throw ex;
            } finally {
                try { con.setAutoCommit(true); } catch (SQLException ignored) { }
            }
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error iniciando actualización de alias", ex);
        }
    }

    @Override
    public com.restaurante.shared.dto.ResultadoTransferirItemsDto transferirItems(
            int idPedidoOrigen, com.restaurante.shared.dto.SolicitudTransferirItemsDto solicitud, String actor) {
        int idPedidoDestino = solicitud.idPedidoDestino();
        if (idPedidoOrigen <= 0 || idPedidoDestino <= 0 || idPedidoOrigen == idPedidoDestino) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                    "Los pedidos origen y destino deben ser válidos y distintos.");
        }
        record FilaPedTrf(int id, int idSala, int numMesa, String tipoPedido, String estado, int version,
                boolean cerrada, BigDecimal tasaCambio, BigDecimal ivaPorcentaje, String mesoneroNombre) {}

        try (Connection con = dataSource.getConnection()) {
            con.setAutoCommit(false);
            try {
                int primero = Math.min(idPedidoOrigen, idPedidoDestino);
                int segundo = Math.max(idPedidoOrigen, idPedidoDestino);
                Map<Integer, FilaPedTrf> filas = new LinkedHashMap<>();
                for (int idLock : new int[]{primero, segundo}) {
                    try (PreparedStatement ps = con.prepareStatement(
                            "SELECT id, id_sala, num_mesa, tipo_pedido, estado, version_precio, cerrada_en, "
                                    + "tasa_cambio, iva_porcentaje, mesonero_nombre FROM pedidos WHERE id=? FOR UPDATE")) {
                        ps.setInt(1, idLock);
                        try (ResultSet rs = ps.executeQuery()) {
                            if (!rs.next()) {
                                throw new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO, "Pedido no encontrado: #" + idLock);
                            }
                            filas.put(idLock, new FilaPedTrf(
                                    rs.getInt("id"), rs.getInt("id_sala"), rs.getInt("num_mesa"),
                                    rs.getString("tipo_pedido"), rs.getString("estado"),
                                    rs.getInt("version_precio"), rs.getTimestamp("cerrada_en") != null,
                                    rs.getBigDecimal("tasa_cambio"), rs.getBigDecimal("iva_porcentaje"),
                                    rs.getString("mesonero_nombre")));
                        }
                    }
                }
                FilaPedTrf orig = filas.get(idPedidoOrigen);
                FilaPedTrf dest = filas.get(idPedidoDestino);

                if (!"MESA".equalsIgnoreCase(orig.tipoPedido()) || !"MESA".equalsIgnoreCase(dest.tipoPedido())) {
                    throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "Solo se pueden transferir ítems entre mesas.");
                }
                if (!"PENDIENTE".equalsIgnoreCase(orig.estado()) || orig.cerrada()) {
                    throw new ExcepcionApi(CodigoErrorApi.CONFLICTO, "La cuenta origen ya no está pendiente abierta.");
                }
                if (!"PENDIENTE".equalsIgnoreCase(dest.estado()) || dest.cerrada()) {
                    throw new ExcepcionApi(CodigoErrorApi.CONFLICTO, "La cuenta destino ya no está pendiente abierta.");
                }
                if (orig.version() != solicitud.versionEsperadaOrigen()) {
                    throw new ExcepcionApi(CodigoErrorApi.CONFLICTO, "La cuenta origen cambió; actualiza antes de transferir.");
                }
                if (dest.version() != solicitud.versionEsperadaDestino()) {
                    throw new ExcepcionApi(CodigoErrorApi.CONFLICTO, "La cuenta destino cambió; actualiza antes de transferir.");
                }

                verificarSinBloqueoCobroActivo(con, primero);
                verificarSinBloqueoCobroActivo(con, segundo);

                for (int idCheck : new int[]{primero, segundo}) {
                    for (String tablaFin : new String[]{"pedido_pagos", "pedido_liquidaciones", "pedido_saldos_movimientos"}) {
                        try (PreparedStatement ps = con.prepareStatement("SELECT COUNT(*) FROM " + tablaFin + " WHERE id_pedido=?")) {
                            ps.setInt(1, idCheck);
                            try (ResultSet rs = ps.executeQuery()) {
                                rs.next();
                                if (rs.getInt(1) > 0) {
                                    throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,
                                            "La cuenta #" + idCheck + " tiene movimientos financieros y no permite transferir ítems.");
                                }
                            }
                        }
                    }
                }

                String nombreSalaOrigen = consultarNombreSala(con, orig.idSala());
                String nombreSalaDestino = consultarNombreSala(con, dest.idSala());

                List<com.restaurante.shared.dto.ItemTransferidoResumenDto> transferidos = new ArrayList<>();
                boolean tieneCocina = false;
                boolean tieneBarra = false;

                for (var item : solicitud.items()) {
                    String nombre;
                    int cantActual;
                    String variantes;
                    String comentario;
                    int enviarCocina;
                    try (PreparedStatement ps = con.prepareStatement(
                            "SELECT nombre, cantidad, variantes, comentario, enviar_cocina "
                                    + "FROM detalle_pedidos WHERE id=? AND id_pedido=? FOR UPDATE")) {
                        ps.setInt(1, item.idDetalle());
                        ps.setInt(2, idPedidoOrigen);
                        try (ResultSet rs = ps.executeQuery()) {
                            if (!rs.next()) {
                                throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                                        "El detalle #" + item.idDetalle() + " no pertenece al pedido origen.");
                            }
                            nombre = rs.getString("nombre");
                            cantActual = rs.getInt("cantidad");
                            variantes = rs.getString("variantes");
                            comentario = rs.getString("comentario");
                            enviarCocina = rs.getInt("enviar_cocina");
                        }
                    }
                    if (item.cantidad() > cantActual) {
                        throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                                "Cantidad solicitada (" + item.cantidad() + ") supera la disponible ("
                                        + cantActual + ") para '" + nombre + "'.");
                    }
                    if (item.cantidad() == cantActual) {
                        try (PreparedStatement ps = con.prepareStatement(
                                "UPDATE detalle_pedidos SET id_pedido=? WHERE id=? AND id_pedido=?")) {
                            ps.setInt(1, idPedidoDestino);
                            ps.setInt(2, item.idDetalle());
                            ps.setInt(3, idPedidoOrigen);
                            if (ps.executeUpdate() != 1) {
                                throw new ExcepcionApi(CodigoErrorApi.CONFLICTO, "La línea cambió durante la transferencia.");
                            }
                        }
                    } else {
                        try (PreparedStatement ps = con.prepareStatement(
                                "INSERT INTO detalle_pedidos (nombre, precio, id_plato, moneda_base, precio_incluye_iva, "
                                        + "iva_porcentaje, precio_congelado, congelado_motivo, congelado_por, congelado_en, "
                                        + "cantidad, comentario, variantes, enviar_cocina, id_pedido, aplica_iva) "
                                        + "SELECT nombre, precio, id_plato, moneda_base, precio_incluye_iva, "
                                        + "iva_porcentaje, precio_congelado, congelado_motivo, congelado_por, congelado_en, "
                                        + "?, comentario, variantes, enviar_cocina, ?, aplica_iva "
                                        + "FROM detalle_pedidos WHERE id=? AND id_pedido=?")) {
                            ps.setInt(1, item.cantidad());
                            ps.setInt(2, idPedidoDestino);
                            ps.setInt(3, item.idDetalle());
                            ps.setInt(4, idPedidoOrigen);
                            ps.executeUpdate();
                        }
                        try (PreparedStatement ps = con.prepareStatement(
                                "UPDATE detalle_pedidos SET cantidad=cantidad-? WHERE id=? AND id_pedido=?")) {
                            ps.setInt(1, item.cantidad());
                            ps.setInt(2, item.idDetalle());
                            ps.setInt(3, idPedidoOrigen);
                            if (ps.executeUpdate() != 1) {
                                throw new ExcepcionApi(CodigoErrorApi.CONFLICTO, "La línea cambió durante la transferencia.");
                            }
                        }
                    }
                    if (enviarCocina == 1) tieneCocina = true; else tieneBarra = true;
                    transferidos.add(new com.restaurante.shared.dto.ItemTransferidoResumenDto(
                            nombre, item.cantidad(), variantes, comentario));
                }

                // Recalcular totales destino
                BigDecimal tasaDest = dest.tasaCambio() != null && dest.tasaCambio().signum() > 0
                        ? dest.tasaCambio() : BigDecimal.ONE;
                BigDecimal ivaDest = dest.ivaPorcentaje() != null ? dest.ivaPorcentaje() : BigDecimal.ZERO;
                var lineasDest = leerLineasParaCalculo(con, idPedidoDestino, ivaDest);
                var calcDest = CalculadoraMonetariaPedido.calcularPedido(lineasDest, tasaDest);
                try (PreparedStatement ps = con.prepareStatement(
                        "UPDATE pedidos SET subtotal=?, iva_monto=?, total=?, subtotal_bs=?, iva_bs=?, total_bs=?, "
                                + "version_precio=version_precio+1 WHERE id=? AND estado='PENDIENTE' AND version_precio=?")) {
                    ps.setBigDecimal(1, calcDest.subtotalUsd());
                    ps.setBigDecimal(2, calcDest.ivaUsd());
                    ps.setBigDecimal(3, calcDest.totalUsd());
                    ps.setBigDecimal(4, calcDest.subtotalVes());
                    ps.setBigDecimal(5, calcDest.ivaVes());
                    ps.setBigDecimal(6, calcDest.totalVes());
                    ps.setInt(7, idPedidoDestino);
                    ps.setInt(8, solicitud.versionEsperadaDestino());
                    if (ps.executeUpdate() != 1) {
                        throw new ExcepcionApi(CodigoErrorApi.CONFLICTO, "La cuenta destino cambió durante la transferencia.");
                    }
                }

                // Recalcular totales origen (o cerrar como ANULADO en 0.00 si quedó sin líneas)
                BigDecimal tasaOrig = orig.tasaCambio() != null && orig.tasaCambio().signum() > 0
                        ? orig.tasaCambio() : tasaDest;
                BigDecimal ivaOrig = orig.ivaPorcentaje() != null ? orig.ivaPorcentaje() : BigDecimal.ZERO;
                var lineasOrig = leerLineasParaCalculo(con, idPedidoOrigen, ivaOrig);
                boolean origenCerradoPorVacio = lineasOrig.isEmpty();
                BigDecimal nuevoTotalOrigUsd;
                if (origenCerradoPorVacio) {
                    nuevoTotalOrigUsd = BigDecimal.ZERO.setScale(2);
                    try (PreparedStatement ps = con.prepareStatement(
                            "UPDATE pedidos SET estado='ANULADO', subtotal=0.00, iva_monto=0.00, total=0.00, "
                                    + "subtotal_bs=0.00, iva_bs=0.00, total_bs=0.00, version_precio=version_precio+1 "
                                    + "WHERE id=? AND estado='PENDIENTE' AND version_precio=?")) {
                        ps.setInt(1, idPedidoOrigen);
                        ps.setInt(2, solicitud.versionEsperadaOrigen());
                        if (ps.executeUpdate() != 1) {
                            throw new ExcepcionApi(CodigoErrorApi.CONFLICTO, "La cuenta origen cambió durante la transferencia.");
                        }
                    }
                    MesasUnidasBackendJdbc.liberarMesasUnidasDePedido(con, idPedidoOrigen);
                } else {
                    var calcOrig = CalculadoraMonetariaPedido.calcularPedido(lineasOrig, tasaOrig);
                    nuevoTotalOrigUsd = calcOrig.totalUsd();
                    try (PreparedStatement ps = con.prepareStatement(
                            "UPDATE pedidos SET subtotal=?, iva_monto=?, total=?, subtotal_bs=?, iva_bs=?, total_bs=?, "
                                    + "version_precio=version_precio+1 WHERE id=? AND estado='PENDIENTE' AND version_precio=?")) {
                        ps.setBigDecimal(1, calcOrig.subtotalUsd());
                        ps.setBigDecimal(2, calcOrig.ivaUsd());
                        ps.setBigDecimal(3, calcOrig.totalUsd());
                        ps.setBigDecimal(4, calcOrig.subtotalVes());
                        ps.setBigDecimal(5, calcOrig.ivaVes());
                        ps.setBigDecimal(6, calcOrig.totalVes());
                        ps.setInt(7, idPedidoOrigen);
                        ps.setInt(8, solicitud.versionEsperadaOrigen());
                        if (ps.executeUpdate() != 1) {
                            throw new ExcepcionApi(CodigoErrorApi.CONFLICTO, "La cuenta origen cambió durante la transferencia.");
                        }
                    }
                }

                int totalUnidades = transferidos.stream().mapToInt(com.restaurante.shared.dto.ItemTransferidoResumenDto::cantidad).sum();
                String sufijo = solicitud.motivo().isBlank() ? "" : (" | " + solicitud.motivo());
                String audOrig = "Transfirió " + totalUnidades + " ítem(s) a #" + idPedidoDestino
                        + " (" + nombreSalaDestino + " M-" + dest.numMesa() + ")" + sufijo;
                if (audOrig.length() > 255) audOrig = audOrig.substring(0, 255);
                String audDest = "Recibió " + totalUnidades + " ítem(s) desde #" + idPedidoOrigen
                        + " (" + nombreSalaOrigen + " M-" + orig.numMesa() + ")" + sufijo;
                if (audDest.length() > 255) audDest = audDest.substring(0, 255);

                try (PreparedStatement ps = con.prepareStatement(
                        "INSERT INTO auditoria_pedidos(id_pedido,accion,motivo,usuario,fecha_hora) "
                                + "VALUES(?,'TRANSFERENCIA_ITEMS',?,?,CURRENT_TIMESTAMP)")) {
                    ps.setInt(1, idPedidoOrigen); ps.setString(2, audOrig); ps.setString(3, actor); ps.executeUpdate();
                    ps.setInt(1, idPedidoDestino); ps.setString(2, audDest); ps.setString(3, actor); ps.executeUpdate();
                }

                boolean tieneComandas = false;
                try (PreparedStatement ps = con.prepareStatement(
                        "SELECT 1 FROM comandas_marchas WHERE id_pedido IN (?,?) LIMIT 1")) {
                    ps.setInt(1, idPedidoOrigen);
                    ps.setInt(2, idPedidoDestino);
                    try (ResultSet rs = ps.executeQuery()) { tieneComandas = rs.next(); }
                }
                if (tieneCocina) tieneComandas = true;
                List<String> destinosCocina = new ArrayList<>();
                if (tieneComandas) {
                    if (tieneCocina) destinosCocina.add("COCINA");
                    if (tieneBarra) destinosCocina.add("BARRA");
                    if (destinosCocina.isEmpty()) destinosCocina.add("COCINA");
                }

                con.commit();
                return new com.restaurante.shared.dto.ResultadoTransferirItemsDto(
                        idPedidoOrigen, orig.idSala(), nombreSalaOrigen, orig.numMesa(),
                        origenCerradoPorVacio, orig.version() + 1, nuevoTotalOrigUsd,
                        idPedidoDestino, dest.idSala(), nombreSalaDestino, dest.numMesa(),
                        dest.version() + 1, calcDest.totalUsd(), calcDest.totalVes(),
                        transferidos, dest.mesoneroNombre(), solicitud.motivo(),
                        tieneComandas, destinosCocina);
            } catch (SQLException | RuntimeException ex) {
                try { con.rollback(); } catch (SQLException rollback) { ex.addSuppressed(rollback); }
                if (ex instanceof ExcepcionApi api) throw api;
                if (ex instanceof SQLException sql) throw ErroresJdbcBackend.traducirErrorSql("Error transfiriendo ítems", sql);
                throw ex;
            } finally {
                try { con.setAutoCommit(true); } catch (SQLException ignored) { }
            }
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error iniciando transferencia de ítems", ex);
        }
    }

    @Override
    public com.restaurante.shared.dto.ResultadoDividirCuentaDto dividirCuenta(
            int idPedidoOrigen, com.restaurante.shared.dto.SolicitudDividirCuentaDto solicitud, String actor) {
        if (idPedidoOrigen <= 0 || solicitud == null) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El pedido origen y la solicitud son obligatorios.");
        }
        try (Connection con = dataSource.getConnection()) {
            con.setAutoCommit(false);
            try {
                int idSalaOrig;
                int numMesaOrig;
                String tipoPedido;
                String estado;
                int version;
                boolean cerrada;
                BigDecimal tasaCambio;
                BigDecimal ivaPorcentaje;
                Integer idMesonero;
                String mesoneroNombre;
                try (PreparedStatement ps = con.prepareStatement(
                        "SELECT id_sala, num_mesa, tipo_pedido, estado, version_precio, cerrada_en, "
                                + "tasa_cambio, iva_porcentaje, id_mesonero, mesonero_nombre FROM pedidos WHERE id=? FOR UPDATE")) {
                    ps.setInt(1, idPedidoOrigen);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            throw new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO, "Pedido no encontrado: #" + idPedidoOrigen);
                        }
                        idSalaOrig = rs.getInt("id_sala");
                        numMesaOrig = rs.getInt("num_mesa");
                        tipoPedido = rs.getString("tipo_pedido");
                        estado = rs.getString("estado");
                        version = rs.getInt("version_precio");
                        cerrada = rs.getTimestamp("cerrada_en") != null;
                        tasaCambio = rs.getBigDecimal("tasa_cambio");
                        ivaPorcentaje = rs.getBigDecimal("iva_porcentaje");
                        int rawMes = rs.getInt("id_mesonero");
                        idMesonero = rs.wasNull() ? null : rawMes;
                        mesoneroNombre = rs.getString("mesonero_nombre");
                    }
                }
                if (!"MESA".equalsIgnoreCase(tipoPedido)) {
                    throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "Solo se pueden dividir cuentas de tipo MESA.");
                }
                if (!"PENDIENTE".equalsIgnoreCase(estado) || cerrada) {
                    throw new ExcepcionApi(CodigoErrorApi.CONFLICTO, "La cuenta origen ya no está pendiente abierta.");
                }
                if (version != solicitud.versionEsperada()) {
                    throw new ExcepcionApi(CodigoErrorApi.CONFLICTO, "La cuenta cambió en otra estación; actualiza antes de dividir.");
                }
                verificarSinBloqueoCobroActivo(con, idPedidoOrigen);

                for (String tablaFin : new String[]{"pedido_pagos", "pedido_liquidaciones", "pedido_saldos_movimientos"}) {
                    try (PreparedStatement ps = con.prepareStatement("SELECT COUNT(*) FROM " + tablaFin + " WHERE id_pedido=?")) {
                        ps.setInt(1, idPedidoOrigen);
                        try (ResultSet rs = ps.executeQuery()) {
                            rs.next();
                            if (rs.getInt(1) > 0) {
                                throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,
                                        "La cuenta ya tiene movimientos financieros registrados y no puede dividirse.");
                            }
                        }
                    }
                }

                String nombreSalaOrigen = consultarNombreSala(con, idSalaOrig);
                String tipoNuevo = solicitud.esDestinoMesaLibre() ? "MESA" : "RAPIDO";
                String nombreSalaDestino = "";
                if (solicitud.esDestinoMesaLibre()) {
                    int capacidad;
                    try (PreparedStatement ps = con.prepareStatement("SELECT nombre, mesas FROM salas WHERE id=?")) {
                        ps.setInt(1, solicitud.idSalaDestino());
                        try (ResultSet rs = ps.executeQuery()) {
                            if (!rs.next()) {
                                throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "La sala destino no existe.");
                            }
                            nombreSalaDestino = rs.getString("nombre");
                            capacidad = rs.getInt("mesas");
                        }
                    }
                    if (solicitud.numeroMesaDestino() < 1 || solicitud.numeroMesaDestino() > capacidad) {
                        throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                                "La mesa destino está fuera del rango de la sala '" + nombreSalaDestino + "'.");
                    }
                    try (PreparedStatement ps = con.prepareStatement(
                            "SELECT id FROM pedidos WHERE id_sala=? AND num_mesa=? AND estado='PENDIENTE' AND cerrada_en IS NULL FOR UPDATE")) {
                        ps.setInt(1, solicitud.idSalaDestino());
                        ps.setInt(2, solicitud.numeroMesaDestino());
                        try (ResultSet rs = ps.executeQuery()) {
                            if (rs.next()) {
                                throw new ExcepcionApi(CodigoErrorApi.CONFLICTO, "La mesa destino ya está ocupada.");
                            }
                        }
                    }
                    MesasUnidasBackendJdbc.verificarMesaNoUnidaFisicamente(
                            con, solicitud.idSalaDestino(), solicitud.numeroMesaDestino());
                }

                BigDecimal tasaSegura = tasaCambio != null && tasaCambio.signum() > 0 ? tasaCambio : BigDecimal.ONE;
                BigDecimal ivaSeguro = ivaPorcentaje != null ? ivaPorcentaje : BigDecimal.ZERO;

                int idPedidoNuevo;
                try (PreparedStatement ps = con.prepareStatement(
                        "INSERT INTO pedidos(id_sala, num_mesa, tipo_pedido, total, estado, usuario, version_precio, "
                                + "subtotal, iva_porcentaje, iva_monto, tasa_cambio, subtotal_bs, iva_bs, total_bs, "
                                + "id_mesonero, mesonero_nombre) "
                                + "VALUES(?, ?, ?, 0.00, 'PENDIENTE', ?, 1, 0.00, ?, 0.00, ?, 0.00, 0.00, 0.00, ?, ?)",
                        Statement.RETURN_GENERATED_KEYS)) {
                    if (solicitud.esDestinoMesaLibre()) {
                        ps.setInt(1, solicitud.idSalaDestino());
                        ps.setInt(2, solicitud.numeroMesaDestino());
                    } else {
                        ps.setNull(1, Types.INTEGER);
                        ps.setNull(2, Types.INTEGER);
                    }
                    ps.setString(3, tipoNuevo);
                    ps.setString(4, actor);
                    ps.setBigDecimal(5, ivaSeguro);
                    ps.setBigDecimal(6, tasaSegura);
                    if (idMesonero == null) ps.setNull(7, Types.INTEGER); else ps.setInt(7, idMesonero);
                    if (mesoneroNombre == null) ps.setNull(8, Types.VARCHAR); else ps.setString(8, mesoneroNombre);
                    ps.executeUpdate();
                    try (ResultSet rs = ps.getGeneratedKeys()) {
                        if (!rs.next()) throw new SQLException("No se generó ID para el pedido dividido.");
                        idPedidoNuevo = rs.getInt(1);
                    }
                } catch (java.sql.SQLIntegrityConstraintViolationException dup) {
                    throw new ExcepcionApi(CodigoErrorApi.CONFLICTO, "La mesa destino ya está ocupada.");
                }

                List<com.restaurante.shared.dto.ItemTransferidoResumenDto> separados = new ArrayList<>();
                for (var item : solicitud.items()) {
                    String nombre;
                    int cantActual;
                    String variantes;
                    String comentario;
                    try (PreparedStatement ps = con.prepareStatement(
                            "SELECT nombre, cantidad, variantes, comentario FROM detalle_pedidos WHERE id=? AND id_pedido=? FOR UPDATE")) {
                        ps.setInt(1, item.idDetalle());
                        ps.setInt(2, idPedidoOrigen);
                        try (ResultSet rs = ps.executeQuery()) {
                            if (!rs.next()) {
                                throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                                        "El detalle #" + item.idDetalle() + " no pertenece al pedido origen.");
                            }
                            nombre = rs.getString("nombre");
                            cantActual = rs.getInt("cantidad");
                            variantes = rs.getString("variantes");
                            comentario = rs.getString("comentario");
                        }
                    }
                    if (item.cantidad() > cantActual) {
                        throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                                "Cantidad solicitada (" + item.cantidad() + ") supera la disponible (" + cantActual + ") para '" + nombre + "'.");
                    }
                    if (item.cantidad() == cantActual) {
                        try (PreparedStatement ps = con.prepareStatement(
                                "UPDATE detalle_pedidos SET id_pedido=? WHERE id=? AND id_pedido=?")) {
                            ps.setInt(1, idPedidoNuevo);
                            ps.setInt(2, item.idDetalle());
                            ps.setInt(3, idPedidoOrigen);
                            if (ps.executeUpdate() != 1) {
                                throw new ExcepcionApi(CodigoErrorApi.CONFLICTO, "La línea cambió durante la división.");
                            }
                        }
                    } else {
                        try (PreparedStatement ps = con.prepareStatement(
                                "INSERT INTO detalle_pedidos (nombre, precio, id_plato, moneda_base, precio_incluye_iva, "
                                        + "iva_porcentaje, precio_congelado, congelado_motivo, congelado_por, congelado_en, "
                                        + "cantidad, comentario, variantes, enviar_cocina, id_pedido, aplica_iva) "
                                        + "SELECT nombre, precio, id_plato, moneda_base, precio_incluye_iva, "
                                        + "iva_porcentaje, precio_congelado, congelado_motivo, congelado_por, congelado_en, "
                                        + "?, comentario, variantes, enviar_cocina, ?, aplica_iva "
                                        + "FROM detalle_pedidos WHERE id=? AND id_pedido=?")) {
                            ps.setInt(1, item.cantidad());
                            ps.setInt(2, idPedidoNuevo);
                            ps.setInt(3, item.idDetalle());
                            ps.setInt(4, idPedidoOrigen);
                            ps.executeUpdate();
                        }
                        try (PreparedStatement ps = con.prepareStatement(
                                "UPDATE detalle_pedidos SET cantidad=cantidad-? WHERE id=? AND id_pedido=?")) {
                            ps.setInt(1, item.cantidad());
                            ps.setInt(2, item.idDetalle());
                            ps.setInt(3, idPedidoOrigen);
                            if (ps.executeUpdate() != 1) {
                                throw new ExcepcionApi(CodigoErrorApi.CONFLICTO, "La línea cambió durante la división.");
                            }
                        }
                    }
                    separados.add(new com.restaurante.shared.dto.ItemTransferidoResumenDto(
                            nombre, item.cantidad(), variantes, comentario));
                }

                // Invariante de división real: la cuenta original debe conservar al menos un ítem
                var lineasOrig = leerLineasParaCalculo(con, idPedidoOrigen, ivaSeguro);
                if (lineasOrig.isEmpty()) {
                    throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                            "La cuenta original debe conservar al menos un ítem; para mover toda la cuenta use Cambiar de mesa.");
                }
                var lineasNuevo = leerLineasParaCalculo(con, idPedidoNuevo, ivaSeguro);
                var calcOrig = CalculadoraMonetariaPedido.calcularPedido(lineasOrig, tasaSegura);
                var calcNuevo = CalculadoraMonetariaPedido.calcularPedido(lineasNuevo, tasaSegura);

                try (PreparedStatement ps = con.prepareStatement(
                        "UPDATE pedidos SET subtotal=?, iva_monto=?, total=?, subtotal_bs=?, iva_bs=?, total_bs=?, "
                                + "version_precio=version_precio+1 WHERE id=? AND estado='PENDIENTE' AND version_precio=?")) {
                    ps.setBigDecimal(1, calcOrig.subtotalUsd());
                    ps.setBigDecimal(2, calcOrig.ivaUsd());
                    ps.setBigDecimal(3, calcOrig.totalUsd());
                    ps.setBigDecimal(4, calcOrig.subtotalVes());
                    ps.setBigDecimal(5, calcOrig.ivaVes());
                    ps.setBigDecimal(6, calcOrig.totalVes());
                    ps.setInt(7, idPedidoOrigen);
                    ps.setInt(8, solicitud.versionEsperada());
                    if (ps.executeUpdate() != 1) {
                        throw new ExcepcionApi(CodigoErrorApi.CONFLICTO, "La cuenta origen cambió durante la división.");
                    }
                }
                try (PreparedStatement ps = con.prepareStatement(
                        "UPDATE pedidos SET subtotal=?, iva_monto=?, total=?, subtotal_bs=?, iva_bs=?, total_bs=? WHERE id=?")) {
                    ps.setBigDecimal(1, calcNuevo.subtotalUsd());
                    ps.setBigDecimal(2, calcNuevo.ivaUsd());
                    ps.setBigDecimal(3, calcNuevo.totalUsd());
                    ps.setBigDecimal(4, calcNuevo.subtotalVes());
                    ps.setBigDecimal(5, calcNuevo.ivaVes());
                    ps.setBigDecimal(6, calcNuevo.totalVes());
                    ps.setInt(7, idPedidoNuevo);
                    ps.executeUpdate();
                }

                String destDesc = solicitud.esDestinoMesaLibre()
                        ? (nombreSalaDestino + " M-" + solicitud.numeroMesaDestino())
                        : "Cuenta independiente (cobro directo)";
                String sufijo = solicitud.motivo().isBlank() ? "" : (" | " + solicitud.motivo());
                String audOrig = "Dividió cuenta hacia #" + idPedidoNuevo + " (" + destDesc + ")" + sufijo;
                if (audOrig.length() > 255) audOrig = audOrig.substring(0, 255);
                String audNuevo = "Creada por división desde #" + idPedidoOrigen + " (" + nombreSalaOrigen + " M-" + numMesaOrig + ")" + sufijo;
                if (audNuevo.length() > 255) audNuevo = audNuevo.substring(0, 255);

                try (PreparedStatement ps = con.prepareStatement(
                        "INSERT INTO auditoria_pedidos(id_pedido,accion,motivo,usuario,fecha_hora) "
                                + "VALUES(?,'DIVISION_CUENTA',?,?,CURRENT_TIMESTAMP)")) {
                    ps.setInt(1, idPedidoOrigen); ps.setString(2, audOrig); ps.setString(3, actor); ps.executeUpdate();
                    ps.setInt(1, idPedidoNuevo); ps.setString(2, audNuevo); ps.setString(3, actor); ps.executeUpdate();
                }

                con.commit();
                return new com.restaurante.shared.dto.ResultadoDividirCuentaDto(
                        idPedidoOrigen, idSalaOrig, nombreSalaOrigen, numMesaOrig,
                        version + 1, calcOrig.totalUsd(),
                        idPedidoNuevo, tipoNuevo,
                        solicitud.idSalaDestino(), nombreSalaDestino, solicitud.numeroMesaDestino(),
                        calcNuevo.totalUsd(), calcNuevo.totalVes(),
                        separados, solicitud.motivo());
            } catch (SQLException | RuntimeException ex) {
                try { con.rollback(); } catch (SQLException rollback) { ex.addSuppressed(rollback); }
                if (ex instanceof ExcepcionApi api) throw api;
                if (ex instanceof SQLException sql) throw ErroresJdbcBackend.traducirErrorSql("Error dividiendo cuenta", sql);
                throw ex;
            } finally {
                try { con.setAutoCommit(true); } catch (SQLException ignored) { }
            }
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error iniciando división de cuenta", ex);
        }
    }

    @Override
    public com.restaurante.shared.dto.ResultadoReasignarMesoneroDto reasignarMesonero(
            int idPedido, com.restaurante.shared.dto.SolicitudReasignarMesoneroDto solicitud, String actor) {
        if (idPedido <= 0 || solicitud == null) {
            throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El pedido y la solicitud son obligatorios.");
        }
        try (Connection con = dataSource.getConnection()) {
            con.setAutoCommit(false);
            try {
                int idSala;
                int numMesa;
                String tipoPedido;
                String estado;
                int version;
                boolean cerrada;
                Integer idMesAnterior;
                String nombreMesAnterior;
                try (PreparedStatement ps = con.prepareStatement(
                        "SELECT id_sala, num_mesa, tipo_pedido, estado, version_precio, cerrada_en, "
                                + "id_mesonero, mesonero_nombre FROM pedidos WHERE id=? FOR UPDATE")) {
                    ps.setInt(1, idPedido);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            throw new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO, "Pedido no encontrado: #" + idPedido);
                        }
                        idSala = rs.getInt("id_sala");
                        numMesa = rs.getInt("num_mesa");
                        tipoPedido = rs.getString("tipo_pedido");
                        estado = rs.getString("estado");
                        version = rs.getInt("version_precio");
                        cerrada = rs.getTimestamp("cerrada_en") != null;
                        int rawMes = rs.getInt("id_mesonero");
                        idMesAnterior = rs.wasNull() ? null : rawMes;
                        nombreMesAnterior = rs.getString("mesonero_nombre");
                    }
                }
                if (!"MESA".equalsIgnoreCase(tipoPedido)) {
                    throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "Solo se puede reasignar mesonero en pedidos de tipo MESA.");
                }
                if (!"PENDIENTE".equalsIgnoreCase(estado) || cerrada) {
                    throw new ExcepcionApi(CodigoErrorApi.CONFLICTO, "Solo se puede reasignar mesonero en cuentas pendientes abiertas.");
                }
                if (version != solicitud.versionEsperada()) {
                    throw new ExcepcionApi(CodigoErrorApi.CONFLICTO, "La cuenta cambió en otra estación; actualiza antes de reasignar.");
                }
                verificarSinBloqueoCobroActivo(con, idPedido);

                if (idMesAnterior != null && idMesAnterior == solicitud.idMesoneroDestino()) {
                    throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "El mesonero seleccionado ya está asignado a esta mesa.");
                }

                String nombreMesNuevo;
                try (PreparedStatement ps = con.prepareStatement(
                        "SELECT nombre_completo FROM mesoneros WHERE id=? AND activo=1 AND eliminado=0 FOR SHARE")) {
                    ps.setInt(1, solicitud.idMesoneroDestino());
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                                    "El mesonero destino (#" + solicitud.idMesoneroDestino() + ") no existe o está inactivo.");
                        }
                        nombreMesNuevo = rs.getString("nombre_completo");
                    }
                }

                String nombreSala = consultarNombreSala(con, idSala);
                try (PreparedStatement ps = con.prepareStatement(
                        "UPDATE pedidos SET id_mesonero=?, mesonero_nombre=?, version_precio=version_precio+1 "
                                + "WHERE id=? AND estado='PENDIENTE' AND cerrada_en IS NULL AND version_precio=?")) {
                    ps.setInt(1, solicitud.idMesoneroDestino());
                    ps.setString(2, nombreMesNuevo);
                    ps.setInt(3, idPedido);
                    ps.setInt(4, solicitud.versionEsperada());
                    if (ps.executeUpdate() != 1) {
                        throw new ExcepcionApi(CodigoErrorApi.CONFLICTO, "El pedido cambió durante la reasignación.");
                    }
                }

                String antTxt = (nombreMesAnterior != null && !nombreMesAnterior.isBlank()) ? nombreMesAnterior.trim() : "Sin asignar";
                String sufijo = solicitud.motivo().isBlank() ? "" : (" | " + solicitud.motivo());
                String resumenAud = antTxt + " -> " + nombreMesNuevo + sufijo;
                if (resumenAud.length() > 255) resumenAud = resumenAud.substring(0, 255);

                try (PreparedStatement ps = con.prepareStatement(
                        "INSERT INTO auditoria_pedidos(id_pedido,accion,motivo,usuario,fecha_hora) "
                                + "VALUES(?,'REASIGNACION_MESONERO',?,?,CURRENT_TIMESTAMP)")) {
                    ps.setInt(1, idPedido);
                    ps.setString(2, resumenAud);
                    ps.setString(3, actor);
                    ps.executeUpdate();
                }

                con.commit();
                return new com.restaurante.shared.dto.ResultadoReasignarMesoneroDto(
                        idPedido, idSala, nombreSala, numMesa,
                        idMesAnterior, nombreMesAnterior,
                        solicitud.idMesoneroDestino(), nombreMesNuevo,
                        version + 1, solicitud.motivo());
            } catch (SQLException | RuntimeException ex) {
                try { con.rollback(); } catch (SQLException rollback) { ex.addSuppressed(rollback); }
                if (ex instanceof ExcepcionApi api) throw api;
                if (ex instanceof SQLException sql) throw ErroresJdbcBackend.traducirErrorSql("Error reasignando mesonero", sql);
                throw ex;
            } finally {
                try { con.setAutoCommit(true); } catch (SQLException ignored) { }
            }
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error iniciando reasignación de mesonero", ex);
        }
    }

    private static List<LineaPedidoCalculo> leerLineasParaCalculo(Connection con, int idPedido, BigDecimal ivaDefault) throws SQLException {
        List<LineaPedidoCalculo> lineas = new ArrayList<>();
        try (PreparedStatement ps = con.prepareStatement(
                "SELECT precio, cantidad, moneda_base, aplica_iva, precio_incluye_iva, iva_porcentaje "
                        + "FROM detalle_pedidos WHERE id_pedido=? AND cantidad > 0")) {
            ps.setInt(1, idPedido);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    BigDecimal precio = rs.getBigDecimal("precio");
                    int cant = rs.getInt("cantidad");
                    String moneda = rs.getString("moneda_base");
                    if (moneda == null || moneda.isBlank()) moneda = "USD";
                    boolean aplicaIva = rs.getInt("aplica_iva") == 1;
                    int incRaw = rs.getInt("precio_incluye_iva");
                    boolean incluyeIva = !rs.wasNull() && incRaw == 1;
                    BigDecimal ivaLinea = rs.getBigDecimal("iva_porcentaje");
                    if (ivaLinea == null) ivaLinea = aplicaIva ? ivaDefault : BigDecimal.ZERO;
                    lineas.add(new LineaPedidoCalculo(precio, cant, moneda, aplicaIva, incluyeIva, ivaLinea));
                }
            }
        }
        return lineas;
    }

    @Override
    public ResultadoComandaDto ajustarComanda(int idPedido, SolicitudAjustarComandaDto solicitud,
            String claveIdempotencia, String actor, Integer idMesonero) {
        return ajustarComanda(idPedido, solicitud, claveIdempotencia, actor, idMesonero, null);
    }

    @Override
    public ResultadoComandaDto ajustarComanda(int idPedido, SolicitudAjustarComandaDto solicitud,
            String claveIdempotencia, String actor, Integer idMesonero,
            ValidadorSupervisionRetiro validadorRetiro) {
        String hash = hashSolicitud(idPedido, solicitud);
        try (Connection con = dataSource.getConnection()) {
            con.setAutoCommit(false);
            try {
                ClaveEncontrada previa = buscarIdempotencia(con, claveIdempotencia);
                if (previa != null) {
                    validarMismoPayload(previa.hash(), hash);
                    con.commit();
                    return marcarRepetida(previa.resultado());
                }
                int sala;
                int mesa;
                int version;
                try (PreparedStatement ps = con.prepareStatement(
                        "SELECT id_sala,num_mesa,version_precio FROM pedidos WHERE id=? AND estado='PENDIENTE' AND cerrada_en IS NULL FOR UPDATE")) {
                    ps.setInt(1, idPedido);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) throw new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO, "Pedido pendiente no encontrado: #" + idPedido);
                        sala = rs.getInt("id_sala");
                        mesa = rs.getInt("num_mesa");
                        version = rs.getInt("version_precio");
                    }
                }
                if (version != solicitud.versionEsperada()) {
                    throw new ExcepcionApi(CodigoErrorApi.CONFLICTO, "La cuenta cambió desde la consulta; actualiza antes de ajustar.");
                }
                BigDecimal tasa = leerConfiguracion(con, "tasa_dolar", "tasa_dolar");
                BigDecimal iva = leerConfiguracion(con, "iva_porcentaje", "iva_porcentaje");
                List<Linea> actuales = leerDetalles(con, idPedido, iva);
                List<Linea> destino = resolverAjustePlatos(con, solicitud.items(), iva, actuales);
                List<com.restaurante.shared.dto.MovimientoComandaDto> cambios = calcularAjuste(leerEstadoPreparado(con, idPedido), destino);
                if (cambios.isEmpty() && !hayCambiosCuenta(actuales, destino)) {
                    // Ajuste sin cambios (p. ej. cobrar desde split sin tocar
                    // el carrito): no-op idempotente sobre la última marcha
                    // válida, sin marcha/auditoría/inventario nuevos. Si el
                    // pedido solo tiene marcha BASE_LEGADA no hay DTO válido
                    // que devolver y se mantiene la validación (residual R3).
                    long idUltima;
                    int secUltima;
                    try (PreparedStatement ps = con.prepareStatement(
                            "SELECT id,secuencia FROM comandas_marchas WHERE id_pedido=? AND tipo<>'BASE_LEGADA' ORDER BY secuencia DESC,id DESC LIMIT 1")) {
                        ps.setInt(1, idPedido);
                        try (ResultSet rs = ps.executeQuery()) {
                            if (!rs.next()) {
                                throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                                        "La cuenta no tiene cambios de preparación para aplicar.");
                            }
                            idUltima = rs.getLong(1);
                            secUltima = rs.getInt(2);
                        }
                    }
                    ResultadoComandaDto repetida = resultadoComanda(con, idPedido, sala, mesa,
                            idUltima, secUltima, version, false);
                    con.commit();
                    return marcarRepetida(repetida);
                }
                String resumenRetiros = detectarRetirosReales(actuales, destino);
                String accionAuditoria = resumenRetiros != null ? "RETIRO_ITEM" : "AJUSTE_COMANDA";
                String motivoAuditoria = solicitud.motivo();
                if (validadorRetiro != null) {
                    String autorizado = validadorRetiro.validarYAutorizar(resumenRetiros);
                    if (autorizado != null && !autorizado.isBlank()) {
                        motivoAuditoria = autorizado;
                    }
                }
                try (PreparedStatement ps = con.prepareStatement("DELETE FROM detalle_pedidos WHERE id_pedido=?")) {
                    ps.setInt(1, idPedido);
                    ps.executeUpdate();
                }
                insertarDetalles(con, idPedido, destino);
                aplicarAjusteInventario(con, idPedido, actuales, destino,
                        FormateadorAuditoriaSupervisor.truncar(motivoAuditoria, FormateadorAuditoriaSupervisor.MAX_INVENTARIO_MOVIMIENTOS),
                        actor);
                actualizarTotales(con, idPedido, actor, idMesonero, tasa, iva, destino);
                long idMarcha = insertarMarchaConMovimientos(con, idPedido, actor,
                        solicitud.imprimirComanda() ? cambios : List.of(), hash, claveIdempotencia, "AJUSTE");
                try (PreparedStatement ps = con.prepareStatement(
                        "INSERT INTO auditoria_pedidos(id_pedido,accion,motivo,usuario,fecha_hora) VALUES(?,?,?,?,CURRENT_TIMESTAMP)")) {
                    ps.setInt(1, idPedido);
                    ps.setString(2, accionAuditoria);
                    ps.setString(3, FormateadorAuditoriaSupervisor.truncar(motivoAuditoria, FormateadorAuditoriaSupervisor.MAX_AUDITORIA_PEDIDOS));
                    ps.setString(4, actor);
                    ps.executeUpdate();
                }
                int secuencia = consultarSecuencia(con, idMarcha);
                ResultadoComandaDto resultado = resultadoComanda(con, idPedido, sala, mesa, idMarcha, secuencia, version + 1, false);
                con.commit();
                return resultado;
            } catch (SQLException | RuntimeException ex) {
                try { con.rollback(); } catch (SQLException rollback) { ex.addSuppressed(rollback); }
                if (esClaveDuplicada(ex)) {
                    ResultadoComandaDto repetida = resolverDuplicado(claveIdempotencia, hash);
                    if (repetida != null) return repetida;
                }
                if (ex instanceof ExcepcionApi api) throw api;
                if (ex instanceof SQLException sql) throw ErroresJdbcBackend.traducirErrorSql("Error ajustando comanda", sql);
                throw ex;
            } finally {
                try { con.setAutoCommit(true); } catch (SQLException ignored) { }
            }
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error iniciando ajuste de comanda", ex);
        }
    }

    /**
     * Compara cantidades persistidas vs destino agregadas por (idPlato, variantes),
     * cubriendo también ítems con {@code enviarCocina = false} y sin disparar falsos
     * positivos por cambios exclusivos de comentario.
     */
    private static String detectarRetirosReales(List<Linea> actuales, List<Linea> destino) {
        Map<String, Integer> cantActual = new LinkedHashMap<>();
        Map<String, String> nombres = new LinkedHashMap<>();
        for (Linea l : actuales) {
            String k = claveProductoVariantes(l);
            cantActual.merge(k, l.cantidad(), Integer::sum);
            nombres.putIfAbsent(k, l.nombre());
        }
        Map<String, Integer> cantDestino = new LinkedHashMap<>();
        for (Linea l : destino) {
            String k = claveProductoVariantes(l);
            cantDestino.merge(k, l.cantidad(), Integer::sum);
        }
        List<String> retirados = new ArrayList<>();
        for (Map.Entry<String, Integer> e : cantActual.entrySet()) {
            int antes = e.getValue();
            int despues = cantDestino.getOrDefault(e.getKey(), 0);
            if (despues < antes) {
                retirados.add((antes - despues) + "x " + nombres.getOrDefault(e.getKey(), "Ítem"));
            }
        }
        return retirados.isEmpty() ? null : "RETIRAR: " + String.join(", ", retirados);
    }

    private static String claveProductoVariantes(Linea l) {
        String var = l.variantes() == null ? "" : l.variantes().trim().toLowerCase(java.util.Locale.ROOT);
        String base = l.idPlato() > 0 ? "ID:" + l.idPlato()
                : "NOM:" + (l.nombre() == null ? "" : l.nombre().trim().toLowerCase(java.util.Locale.ROOT));
        return base + "|" + var;
    }

    private List<Linea> leerEstadoPreparado(Connection con, int idPedido) throws SQLException {
        Map<String, Linea> estado = new LinkedHashMap<>();
        String sql = "SELECT md.accion,md.id_plato,md.nombre,md.precio,md.cantidad,md.comentario,md.moneda_base,md.aplica_iva,md.precio_incluye_iva,md.iva_porcentaje,md.variantes FROM comandas_marchas m JOIN comandas_marchas_detalle md ON md.id_marcha=m.id WHERE m.id_pedido=? ORDER BY m.secuencia,md.id";
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, idPedido);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    int rawId = rs.getInt("id_plato");
                    int idPlato = rs.wasNull() ? 0 : rawId;
                    String comentario = rs.getString("comentario");
                    Linea movimiento = new Linea(idPlato, rs.getString("nombre"), rs.getBigDecimal("precio"),
                            rs.getInt("cantidad"), comentario, rs.getString("moneda_base"),
                            rs.getBoolean("aplica_iva"), rs.getBoolean("precio_incluye_iva"), rs.getBigDecimal("iva_porcentaje"),
                            rs.getString("variantes"), true);
                    String key = claveLinea(movimiento);
                    Linea anterior = estado.get(key);
                    int cantidadAnterior = anterior == null ? 0 : anterior.cantidad();
                    int cantidadNueva = "PREPARAR".equals(rs.getString("accion"))
                            ? Math.addExact(cantidadAnterior, movimiento.cantidad())
                            : Math.max(0, cantidadAnterior - movimiento.cantidad());
                    if (cantidadNueva == 0) estado.remove(key);
                    else estado.put(key, new Linea(movimiento.idPlato(), movimiento.nombre(), movimiento.precio(),
                            cantidadNueva, movimiento.comentario(), movimiento.moneda(), movimiento.aplicaIva(),
                            movimiento.incluyeIva(), movimiento.iva(), movimiento.variantes(), movimiento.enviarCocina()));
                }
            }
        }
        return List.copyOf(estado.values());
    }

    private boolean existeMovimientoHistorico(Connection con, int idPedido) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement(
                "SELECT 1 FROM comandas_marchas_detalle md JOIN comandas_marchas m ON m.id=md.id_marcha WHERE m.id_pedido=? LIMIT 1")) {
            ps.setInt(1, idPedido);
            try (ResultSet rs = ps.executeQuery()) { return rs.next(); }
        }
    }

    static List<com.restaurante.shared.dto.MovimientoComandaDto> calcularAjuste(
            List<Linea> preparados, List<Linea> destino) {
        Map<String, Linea> enviados = acumular(preparados);
        Map<String, Linea> actuales = acumular(destino.stream().filter(Linea::enviarCocina).toList());
        List<com.restaurante.shared.dto.MovimientoComandaDto> movimientos = new ArrayList<>();
        for (Map.Entry<String, Linea> entry : actuales.entrySet()) {
            Linea preparado = enviados.get(entry.getKey());
            int anterior = preparado == null ? 0 : preparado.cantidad();
            if (entry.getValue().cantidad() > anterior) movimientos.add(aMovimiento("PREPARAR", entry.getValue(), entry.getValue().cantidad() - anterior));
        }
        for (Map.Entry<String, Linea> entry : enviados.entrySet()) {
            Linea actual = actuales.get(entry.getKey());
            int cantidadActual = actual == null ? 0 : actual.cantidad();
            if (entry.getValue().cantidad() > cantidadActual) movimientos.add(aMovimiento("RETIRAR", entry.getValue(), entry.getValue().cantidad() - cantidadActual));
        }
        return List.copyOf(movimientos);
    }

    private static Map<String, Linea> acumular(List<Linea> lineas) {
        Map<String, Linea> resultado = new LinkedHashMap<>();
        for (Linea linea : lineas) {
            String key = claveLinea(linea);
            Linea previa = resultado.get(key);
            resultado.put(key, previa == null ? linea : new Linea(previa.idPlato(), previa.nombre(), previa.precio(),
                    previa.cantidad() + linea.cantidad(), previa.comentario(), previa.moneda(), previa.aplicaIva(),
                    previa.incluyeIva(), previa.iva(), previa.variantes(), previa.enviarCocina()));
        }
        return resultado;
    }

    private static boolean hayCambiosCuenta(List<Linea> actuales, List<Linea> destino) {
        // Semántica única R1: la clave ya normaliza el comentario (caso/
        // espacios) y las variantes; solo importan cantidad agregada por
        // clave y el flag de cocina. Un comentario que solo cambia de
        // caso/espacios NO ensucia la cuenta.
        return !cantidadesPorClave(actuales).equals(cantidadesPorClave(destino));
    }

    private static Map<String, Integer> cantidadesPorClave(List<Linea> lineas) {
        Map<String, Integer> resultado = new LinkedHashMap<>();
        for (Linea linea : lineas) {
            String key = claveLinea(linea) + "|cocina=" + (linea.enviarCocina() ? 1 : 0);
            resultado.merge(key, linea.cantidad(), Integer::sum);
        }
        return resultado;
    }

    private static String claveLinea(Linea linea) {
        return claveLinea(linea.idPlato(), linea.nombre(), linea.variantes(), linea.comentario());
    }

    static String claveLinea(int idPlato, String nombre, String variantes, String comentario) {
        String plato = idPlato > 0 ? "id:" + idPlato : "nombre:" + normalizarComanda(nombre);
        return plato + "|var:" + normalizarComanda(variantes) + "|nota:" + normalizarComanda(comentario);
    }

    private static String normalizarComanda(String texto) {
        return Normalizer.normalize(texto == null ? "" : texto.trim().toLowerCase(Locale.ROOT), Normalizer.Form.NFC);
    }

    private static com.restaurante.shared.dto.MovimientoComandaDto aMovimiento(String accion, Linea linea, int cantidad) {
        return new com.restaurante.shared.dto.MovimientoComandaDto(accion, 1, linea.nombre(), cantidad,
                linea.comentario(), linea.idPlato() > 0 ? linea.idPlato() : null, linea.moneda(), linea.precio(),
                linea.aplicaIva(), linea.incluyeIva(), linea.iva(), linea.variantes());
    }

    private long insertarMarchaConMovimientos(Connection con, int idPedido, String actor,
            List<com.restaurante.shared.dto.MovimientoComandaDto> movimientos, String hash, String key,
            String tipo) throws SQLException {
        int secuencia;
        try (PreparedStatement ps = con.prepareStatement("SELECT COALESCE(MAX(secuencia),0)+1 FROM comandas_marchas WHERE id_pedido=?")) {
            ps.setInt(1, idPedido); try (ResultSet rs = ps.executeQuery()) { rs.next(); secuencia = rs.getInt(1); }
        }
        long id;
        try (PreparedStatement ps = con.prepareStatement(
                "INSERT INTO comandas_marchas(id_pedido,secuencia,tipo,actor,idempotency_key,payload_sha256) VALUES(?,?,?,?,?,?)",
                Statement.RETURN_GENERATED_KEYS)) {
            ps.setInt(1, idPedido); ps.setInt(2, secuencia); ps.setString(3, tipo); ps.setString(4, actor); ps.setString(5, key); ps.setString(6, hash);
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) { if (!rs.next()) throw new SQLException("MySQL no devolvió el ID de marcha."); id = rs.getLong(1); }
        }
        String sql = "INSERT INTO comandas_marchas_detalle(id_marcha,accion,nombre,cantidad,comentario,id_plato,moneda_base,precio,aplica_iva,precio_incluye_iva,iva_porcentaje,variantes) VALUES(?,?,?,?,?,?,?,?,?,?,?,?)";
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            for (var movimiento : movimientos) {
                ps.setLong(1, id); ps.setString(2, movimiento.accion()); ps.setString(3, movimiento.nombre());
                ps.setInt(4, movimiento.cantidad()); ps.setString(5, movimiento.comentario());
                if (movimiento.idPlato() == null) ps.setNull(6, Types.INTEGER); else ps.setInt(6, movimiento.idPlato());
                ps.setString(7, movimiento.monedaBase()); ps.setBigDecimal(8, movimiento.precio());
                if (movimiento.aplicaIva() == null) ps.setNull(9, Types.TINYINT); else ps.setBoolean(9, movimiento.aplicaIva());
                if (movimiento.precioIncluyeIva() == null) ps.setNull(10, Types.TINYINT); else ps.setBoolean(10, movimiento.precioIncluyeIva());
                if (movimiento.ivaPorcentaje() == null) ps.setNull(11, Types.DECIMAL); else ps.setBigDecimal(11, movimiento.ivaPorcentaje());
                ps.setString(12, movimiento.variantes());
                ps.addBatch();
            }
            ps.executeBatch();
        }
        return id;
    }

    private PedidoDto leerPedido(Connection con,int idPedido) throws SQLException {
        return leerPedido(con, idPedido, true);
    }

    private PedidoDto leerPedido(Connection con,int idPedido,boolean soloPendiente) throws SQLException {
        String sql="SELECT id,id_sala,num_mesa,tipo_pedido,estado,version_precio,iva_porcentaje,subtotal,iva_monto,total,tasa_cambio,subtotal_bs,iva_bs,total_bs,usuario,fecha FROM pedidos WHERE id=?"
                + (soloPendiente ? " AND estado='PENDIENTE' AND cerrada_en IS NULL" : "");
        try(PreparedStatement ps=con.prepareStatement(sql)) {
            ps.setInt(1,idPedido);
            try(ResultSet rs=ps.executeQuery()) {
                if(!rs.next()) throw new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO,
                        (soloPendiente ? "Pedido pendiente no encontrado: #" : "Documento no encontrado: #")+idPedido);
                List<DetallePedidoDto> detalles=new ArrayList<>();
                try(PreparedStatement pd=con.prepareStatement("SELECT id,id_plato,nombre,precio,cantidad,comentario,moneda_base,aplica_iva,precio_incluye_iva,iva_porcentaje,precio_congelado,variantes,enviar_cocina FROM detalle_pedidos WHERE id_pedido=? ORDER BY id")) {
                    pd.setInt(1,idPedido);
                    try(ResultSet rd=pd.executeQuery()) {
                        while(rd.next()) {
                            int rawIdPlato=rd.getInt("id_plato"); Integer idPlato=rd.wasNull()?null:rawIdPlato;
                            boolean rawAplica=rd.getBoolean("aplica_iva"); Boolean aplica=rd.wasNull()?null:rawAplica;
                            boolean rawIncluye=rd.getBoolean("precio_incluye_iva"); Boolean incluye=rd.wasNull()?null:rawIncluye;
                            boolean rawCocina=rd.getBoolean("enviar_cocina"); boolean cocina=rd.wasNull()?true:rawCocina;
                            detalles.add(new DetallePedidoDto(rd.getInt("id"),idPlato,rd.getString("nombre"),rd.getBigDecimal("precio"),
                                    rd.getInt("cantidad"),rd.getString("comentario"),rd.getString("moneda_base"),aplica,incluye,
                                    rd.getBigDecimal("iva_porcentaje"),rd.getBoolean("precio_congelado"),rd.getString("variantes"),cocina));
                        }
                    }
                }
                BigDecimal tasa=rs.getBigDecimal("tasa_cambio"); if(tasa==null)tasa=BigDecimal.ONE;
                return new PedidoDto(rs.getInt("id"),rs.getInt("id_sala"),rs.getInt("num_mesa"),rs.getString("tipo_pedido"),
                        rs.getString("estado"),rs.getInt("version_precio"),rs.getBigDecimal("iva_porcentaje"),rs.getBigDecimal("subtotal"),
                        rs.getBigDecimal("iva_monto"),rs.getBigDecimal("total"),tasa,rs.getBigDecimal("subtotal_bs"),
                        rs.getBigDecimal("iva_bs"),rs.getBigDecimal("total_bs"),rs.getString("usuario"),
                        rs.getTimestamp("fecha")==null?null:rs.getTimestamp("fecha").toLocalDateTime().toString(),detalles);
            }
        }
    }

    @Override
    public ResultadoComandaDto registrarComanda(SolicitudComandaDto solicitud, String claveIdempotencia, String actor,
            Integer idMesonero) {
        String hash = hashSolicitud(solicitud);
        try (Connection con = dataSource.getConnection()) {
            con.setAutoCommit(false);
            try {
                ClaveEncontrada previa = buscarIdempotencia(con, claveIdempotencia);
                if (previa != null) {
                    validarMismoPayload(previa.hash(), hash);
                    con.commit();
                    return marcarRepetida(previa.resultado());
                }

                BigDecimal tasa = leerConfiguracion(con, "tasa_dolar", "tasa_dolar");
                BigDecimal iva = leerConfiguracion(con, "iva_porcentaje", "iva_porcentaje");
                boolean rapido = "RAPIDO".equals(solicitud.tipoPedido());
                PedidoMesa pedidoExistente = rapido ? null : buscarPedidoMesa(con, solicitud.idSala(), solicitud.numeroMesa());
                if (!rapido) {
                    bloquearSala(con, solicitud.idSala(), solicitud.numeroMesa());
                    if (pedidoExistente == null) {
                        // El bloqueo de sala serializa la creación de la primera cuenta para esa mesa.
                        pedidoExistente = buscarPedidoMesa(con, solicitud.idSala(), solicitud.numeroMesa());
                    }
                } else if (solicitud.versionEsperada() == null || solicitud.versionEsperada() != 0) {
                    throw new ExcepcionApi(CodigoErrorApi.CONFLICTO, "Un pedido rápido nuevo debe usar versionEsperada=0.");
                }
                Integer idPedido = pedidoExistente == null ? null : pedidoExistente.id();
                validarVersionEsperada(solicitud, pedidoExistente);
                List<Linea> preparados = idPedido == null ? List.of() : leerEstadoPreparado(con, idPedido);
                List<Linea> existentes = idPedido == null ? new ArrayList<>() : leerDetalles(con, idPedido, iva);
                List<Linea> nuevas = resolverPlatos(con, solicitud.items(), iva);

                int pedido = idPedido == null
                        ? crearPedido(con, solicitud, actor, idMesonero, tasa, iva)
                        : idPedido;
                if (idPedido == null) existentes = new ArrayList<>();
                insertarDetalles(con, pedido, nuevas);
                aplicarDeltasLineas(con, nuevas, -1, "SALIDA_COMANDA", pedido, "Comanda #" + pedido, actor);
                List<Linea> todas = new ArrayList<>(existentes);
                todas.addAll(nuevas);
                actualizarTotales(con, pedido, actor, idMesonero, tasa, iva, todas);
                List<com.restaurante.shared.dto.MovimientoComandaDto> cambios = calcularAjuste(preparados, todas);
                boolean huboDespachoPrevio = existeMovimientoHistorico(con, pedido);
                String tipoMarcha = !huboDespachoPrevio ? "INICIAL"
                        : (cambios.stream().anyMatch(m -> "RETIRAR".equals(m.accion())) ? "AJUSTE" : "INCREMENTO");
                long idMarcha = insertarMarchaConMovimientos(con, pedido, actor,
                        solicitud.imprimirComanda() ? cambios : List.of(), hash, claveIdempotencia, tipoMarcha);
                int secuencia = consultarSecuencia(con, idMarcha);
                ResultadoComandaDto resultado = resultadoComanda(con, pedido, solicitud.idSala(),
                        solicitud.numeroMesa(), idMarcha, secuencia,
                        pedidoExistente == null ? 1 : pedidoExistente.version() + 1, false);
                con.commit();
                return resultado;
            } catch (SQLException | RuntimeException ex) {
                try { con.rollback(); } catch (SQLException rollback) { ex.addSuppressed(rollback); }
                if (esClaveDuplicada(ex)) {
                    ResultadoComandaDto repetida = resolverDuplicado(claveIdempotencia, hash);
                    if (repetida != null) return repetida;
                }
                if (ex instanceof ExcepcionApi api) throw api;
                if (ex instanceof SQLException sqlEx) {
                    throw ErroresJdbcBackend.traducirErrorSql("Error registrando comanda", sqlEx);
                }
                throw ex;
            } finally {
                try { con.setAutoCommit(true); } catch (SQLException ignored) { }
            }
        } catch (ExcepcionApi ex) {
            throw ex;
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error abriendo transacción de comanda", ex);
        }
    }

    private ClaveEncontrada buscarIdempotencia(Connection con, String key) throws SQLException {
        String sql = """
                SELECT m.payload_sha256,m.id,m.id_pedido,m.secuencia,p.id_sala,p.num_mesa,p.version_precio
                FROM comandas_marchas m JOIN pedidos p ON p.id=m.id_pedido
                WHERE m.idempotency_key=? FOR UPDATE
                """;
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, key);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return null;
                long idMarcha = rs.getLong("id");
                ResultadoComandaDto resultado = resultadoComanda(con, rs.getInt("id_pedido"), rs.getInt("id_sala"),
                        rs.getInt("num_mesa"), idMarcha, rs.getInt("secuencia"), rs.getInt("version_precio"), true);
                return new ClaveEncontrada(rs.getString("payload_sha256"), resultado);
            }
        }
    }

    private BigDecimal leerConfiguracion(Connection con, String claveSistema, String columnaConfig) throws SQLException {
        if (CatalogoConfiguracionOperativa.TASA_DOLAR.equals(claveSistema)) {
            BigDecimal tasaSsot = TasaDolarVigente.leer(con, true).tasa();
            if (tasaSsot == null) {
                throw new ExcepcionApi(CodigoErrorApi.SERVICIO_NO_DISPONIBLE,
                        "La configuración de " + claveSistema + " no está disponible.");
            }
            return tasaSsot;
        }
        BigDecimal valor = null;
        try (PreparedStatement ps = con.prepareStatement("SELECT " + columnaConfig + " FROM config ORDER BY id LIMIT 1 FOR UPDATE");
             ResultSet rs = ps.executeQuery()) {
            if (rs.next()) valor = rs.getBigDecimal(1);
        }
        try (PreparedStatement ps = con.prepareStatement("SELECT valor FROM configuracion_sistema WHERE clave=? FOR UPDATE")) {
            ps.setString(1, claveSistema);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next() && rs.getString(1) != null && !rs.getString(1).isBlank()) {
                    valor = new BigDecimal(rs.getString(1).trim());
                }
            }
        }
        if (valor == null) throw new ExcepcionApi(CodigoErrorApi.SERVICIO_NO_DISPONIBLE,
                "La configuración de " + claveSistema + " no está disponible.");
        return valor;
    }

    private void bloquearSala(Connection con, int sala, int mesa) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement("SELECT mesas FROM salas WHERE id=? FOR UPDATE")) {
            ps.setInt(1, sala);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) throw new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO, "Sala no encontrada: #" + sala);
                if (mesa > rs.getInt(1)) throw new ExcepcionApi(CodigoErrorApi.VALIDACION, "La mesa solicitada no existe en la sala.");
            }
        }
    }

    private PedidoMesa buscarPedidoMesa(Connection con, int sala, int mesa) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement("SELECT id,version_precio FROM pedidos WHERE id_sala=? AND num_mesa=? AND estado='PENDIENTE' AND cerrada_en IS NULL FOR UPDATE")) {
            ps.setInt(1, sala); ps.setInt(2, mesa);
            try (ResultSet rs = ps.executeQuery()) { return rs.next() ? new PedidoMesa(rs.getInt(1), rs.getInt(2)) : null; }
        }
    }

    private static void validarVersionEsperada(SolicitudComandaDto solicitud, PedidoMesa actual) {
        Integer esperada = solicitud.versionEsperada();
        if (esperada == null) return;
        if (actual == null && esperada != 0) {
            throw new ExcepcionApi(CodigoErrorApi.CONFLICTO, "La mesa está libre y la versión esperada debe ser 0.");
        }
        if (actual != null && esperada != actual.version()) {
            throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,
                    "La cuenta cambió desde que se consultó. Actualiza los datos antes de enviar la comanda.");
        }
    }

    private List<Linea> resolverPlatos(Connection con, List<ItemComandaDto> items, BigDecimal iva) throws SQLException {
        List<Linea> lineas = new ArrayList<>();
        String sql = "SELECT id,nombre,moneda_base,precio_usd,precio_ves,precio_clasificado,aplica_iva,precio_incluye_iva FROM platos WHERE id=? AND activo=1 FOR UPDATE";
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            for (ItemComandaDto item : items) {
                ps.setInt(1, item.idPlato());
                String nombre;
                String moneda;
                BigDecimal precio;
                Boolean aplica;
                boolean incluye;
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) throw new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO, "Plato activo no encontrado: #" + item.idPlato());
                    if (!rs.getBoolean("precio_clasificado")) throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,
                            "El plato '" + rs.getString("nombre") + "' requiere clasificar moneda e IVA antes de venderse.");
                    nombre = rs.getString("nombre");
                    moneda = rs.getString("moneda_base");
                    precio = "VES".equalsIgnoreCase(moneda) ? rs.getBigDecimal("precio_ves") : rs.getBigDecimal("precio_usd");
                    aplica = rs.getBoolean("aplica_iva");
                    incluye = rs.getBoolean("precio_incluye_iva");
                    if (rs.wasNull()) throw new ExcepcionApi(CodigoErrorApi.CONFLICTO, "El plato no tiene clasificación de IVA completa.");
                }
                String variantes = componerVariantesDesdeBd(con, item.idPlato(), item.idsOpcionesVariantes());
                lineas.add(new Linea(item.idPlato(), nombre, precio, item.cantidad(), item.comentario(),
                        moneda, aplica, incluye, iva, variantes, item.enviarACocina()));
            }
        }
        return lineas;
    }

    private String componerVariantesDesdeBd(Connection con, int idPlato, List<Integer> idsOpciones) throws SQLException {
        if (idsOpciones == null || idsOpciones.isEmpty()) return "";
        return componerVariantes(cargarGruposVariantesActivos(con, idPlato), idsOpciones);
    }

    static String componerVariantes(List<GrupoVarianteDto> grupos, List<Integer> idsOpciones) {
        if (idsOpciones == null || idsOpciones.isEmpty()) return "";
        Map<Integer, Integer> grupoDeOpcion = new HashMap<>();
        if (grupos != null) {
            for (GrupoVarianteDto grupo : grupos) {
                for (OpcionVarianteDto opcion : grupo.opciones()) {
                    grupoDeOpcion.put(opcion.id(), grupo.id());
                }
            }
        }
        Map<Integer, List<Integer>> porGrupo = new LinkedHashMap<>();
        for (Integer idOpcion : idsOpciones) {
            Integer idGrupo = idOpcion == null ? null : grupoDeOpcion.get(idOpcion);
            if (idGrupo == null) {
                throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                        "La opción de variante " + idOpcion + " no existe, está inactiva o no pertenece al plato.");
            }
            porGrupo.computeIfAbsent(idGrupo, clave -> new ArrayList<>()).add(idOpcion);
        }
        return CompositorVariantesPlato.componer(grupos == null ? List.of() : grupos, porGrupo);
    }

    private List<GrupoVarianteDto> cargarGruposVariantesActivos(Connection con, int idPlato) throws SQLException {
        Map<Integer, GrupoVarianteDto> grupos = new LinkedHashMap<>();
        try (PreparedStatement ps = con.prepareStatement(
                "SELECT id,nombre,seleccion,orden FROM plato_grupo_variantes WHERE id_plato=? AND activo=1 ORDER BY orden,id")) {
            ps.setInt(1, idPlato);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    int idGrupo = rs.getInt("id");
                    grupos.put(idGrupo, new GrupoVarianteDto(idGrupo, idPlato, rs.getString("nombre"),
                            GrupoVarianteDto.Seleccion.valueOf(rs.getString("seleccion").trim()),
                            rs.getInt("orden"), true, List.of()));
                }
            }
        }
        if (grupos.isEmpty()) return List.of();
        Map<Integer, List<OpcionVarianteDto>> opcionesPorGrupo = new LinkedHashMap<>();
        try (PreparedStatement ps = con.prepareStatement(
                "SELECT o.id,o.id_grupo,o.nombre,o.orden FROM plato_variante_opcion o "
                        + "JOIN plato_grupo_variantes g ON g.id=o.id_grupo "
                        + "WHERE g.id_plato=? AND g.activo=1 AND o.activo=1 ORDER BY o.id_grupo,o.orden,o.id")) {
            ps.setInt(1, idPlato);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    int idGrupo = rs.getInt("id_grupo");
                    opcionesPorGrupo.computeIfAbsent(idGrupo, clave -> new ArrayList<>())
                            .add(new OpcionVarianteDto(rs.getInt("id"), idGrupo, rs.getString("nombre"),
                                    rs.getInt("orden"), true));
                }
            }
        }
        List<GrupoVarianteDto> resultado = new ArrayList<>();
        for (GrupoVarianteDto grupo : grupos.values()) {
            resultado.add(new GrupoVarianteDto(grupo.id(), grupo.idPlato(), grupo.nombre(), grupo.seleccion(),
                    grupo.orden(), true, opcionesPorGrupo.getOrDefault(grupo.id(), List.of())));
        }
        return List.copyOf(resultado);
    }

    private List<Linea> resolverAjustePlatos(Connection con, List<ItemComandaDto> items, BigDecimal iva,
            List<Linea> actuales) throws SQLException {
        List<Linea> disponibles = new ArrayList<>(actuales);
        List<Linea> resultado = new ArrayList<>();
        for (ItemComandaDto item : items) {
            boolean traeVariantes = item.idsOpcionesVariantes() != null && !item.idsOpcionesVariantes().isEmpty();
            String variantesDestino = traeVariantes
                    ? componerVariantesDesdeBd(con, item.idPlato(), item.idsOpcionesVariantes())
                    : null;
            Linea coincidente = null;
            if (traeVariantes) {
                String variantesNormalizadas = normalizarComanda(variantesDestino);
                coincidente = disponibles.stream().filter(l -> l.idPlato() == item.idPlato()
                        && normalizarComanda(l.comentario()).equals(normalizarComanda(item.comentario()))
                        && normalizarComanda(l.variantes()).equals(variantesNormalizadas))
                        .findFirst().orElse(null);
            }
            if (coincidente == null) {
                coincidente = disponibles.stream().filter(l -> l.idPlato() == item.idPlato()
                        && normalizarComanda(l.comentario()).equals(normalizarComanda(item.comentario())))
                        .findFirst().orElse(null);
            }
            if (coincidente == null) {
                coincidente = disponibles.stream().filter(l -> l.idPlato() == item.idPlato()).findFirst().orElse(null);
            }
            if (coincidente != null) {
                disponibles.remove(coincidente);
                resultado.add(new Linea(coincidente.idPlato(), coincidente.nombre(), coincidente.precio(), item.cantidad(),
                        item.comentario(), coincidente.moneda(), coincidente.aplicaIva(), coincidente.incluyeIva(), coincidente.iva(),
                        traeVariantes ? variantesDestino : coincidente.variantes(), item.enviarACocina()));
            } else {
                resultado.addAll(resolverPlatos(con, List.of(item), iva));
            }
        }
        return List.copyOf(resultado);
    }

    private List<Linea> leerDetalles(Connection con, int pedido, BigDecimal iva) throws SQLException {
        List<Linea> lineas = new ArrayList<>();
        String sql = "SELECT id_plato,nombre,precio,cantidad,comentario,COALESCE(moneda_base,'USD') moneda_base,aplica_iva,COALESCE(precio_incluye_iva,0) precio_incluye_iva,COALESCE(iva_porcentaje,?) iva_porcentaje,variantes,enviar_cocina FROM detalle_pedidos WHERE id_pedido=? ORDER BY id FOR UPDATE";
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setBigDecimal(1, iva); ps.setInt(2, pedido);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    int id = rs.getInt("id_plato"); Integer idPlato = rs.wasNull() ? 0 : id;
                    boolean rawCocina = rs.getBoolean("enviar_cocina");
                    boolean cocina = rs.wasNull() ? true : rawCocina;
                    lineas.add(new Linea(idPlato, rs.getString("nombre"), rs.getBigDecimal("precio"), rs.getInt("cantidad"),
                            rs.getString("comentario"), rs.getString("moneda_base"), rs.getBoolean("aplica_iva"),
                            rs.getBoolean("precio_incluye_iva"), rs.getBigDecimal("iva_porcentaje"), rs.getString("variantes"), cocina));
                }
            }
        }
        return lineas;
    }

    private int crearPedido(Connection con, SolicitudComandaDto sol, String actor, Integer idMesonero,
            BigDecimal tasa, BigDecimal iva) throws SQLException {
        if (!"RAPIDO".equals(sol.tipoPedido())) {
            MesasUnidasBackendJdbc.verificarMesaNoUnidaFisicamente(con, sol.idSala(), sol.numeroMesa());
            MetadatosMesaBackendJdbc.limpiarPorLimpiarAlAbrir(con, sol.idSala(), sol.numeroMesa());
        }
        String sql = "INSERT INTO pedidos(id_sala,num_mesa,tipo_pedido,subtotal,iva_porcentaje,iva_monto,total,usuario,tasa_cambio,subtotal_bs,iva_bs,total_bs,version_precio,id_mesonero,mesonero_nombre) VALUES(?,?,?,0,?,0,0,?,?,0,0,0,0,?,?)";
        try (PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            if ("RAPIDO".equals(sol.tipoPedido())) {
                ps.setNull(1, Types.INTEGER); ps.setNull(2, Types.INTEGER);
            } else {
                ps.setInt(1, sol.idSala()); ps.setInt(2, sol.numeroMesa());
            }
            ps.setString(3, sol.tipoPedido()); ps.setBigDecimal(4, iva); ps.setString(5, actor); ps.setBigDecimal(6, tasa);
            if (idMesonero == null) ps.setNull(7, Types.INTEGER); else ps.setInt(7,idMesonero);
            ps.setString(8,actor); ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) { if (!rs.next()) throw new SQLException("MySQL no devolvió el ID del pedido."); return rs.getInt(1); }
        }
    }

    private void insertarDetalles(Connection con, int pedido, List<Linea> lineas) throws SQLException {
        String sql = "INSERT INTO detalle_pedidos(nombre,precio,cantidad,comentario,id_pedido,aplica_iva,id_plato,moneda_base,precio_incluye_iva,iva_porcentaje,variantes,enviar_cocina) VALUES(?,?,?,?,?,?,?,?,?,?,?,?)";
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            for (Linea l : lineas) {
                ps.setString(1,l.nombre()); ps.setBigDecimal(2,l.precio()); ps.setInt(3,l.cantidad()); ps.setString(4,l.comentario());
                ps.setInt(5,pedido); ps.setBoolean(6,Boolean.TRUE.equals(l.aplicaIva()));
                if (l.idPlato() > 0) ps.setInt(7,l.idPlato()); else ps.setNull(7,Types.INTEGER);
                ps.setString(8,l.moneda()); ps.setBoolean(9,Boolean.TRUE.equals(l.incluyeIva())); ps.setBigDecimal(10,l.iva());
                ps.setString(11,l.variantes()); ps.setBoolean(12,l.enviarCocina()); ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    private void actualizarTotales(Connection con, int pedido, String actor, Integer idMesonero,
            BigDecimal tasa, BigDecimal iva, List<Linea> lineas) throws SQLException {
        var calculo = CalculadoraMonetariaPedido.calcularPedido(lineas.stream().map(l -> new LineaPedidoCalculo(
                l.precio(), l.cantidad(), l.moneda(), l.aplicaIva(), l.incluyeIva(), l.iva())).toList(), tasa);
        BigDecimal subtotal = calculo.subtotalUsd(); BigDecimal ivaUsd = calculo.ivaUsd(); BigDecimal total = calculo.totalUsd();
        try (PreparedStatement ps = con.prepareStatement("UPDATE pedidos SET subtotal=?,iva_porcentaje=?,iva_monto=?,total=?,tasa_cambio=?,subtotal_bs=?,iva_bs=?,total_bs=?,version_precio=version_precio+1,usuario=?,id_mesonero=?,mesonero_nombre=? WHERE id=? AND estado='PENDIENTE' AND cerrada_en IS NULL")) {
            ps.setBigDecimal(1,subtotal); ps.setBigDecimal(2,iva); ps.setBigDecimal(3,ivaUsd); ps.setBigDecimal(4,total); ps.setBigDecimal(5,tasa);
            ps.setBigDecimal(6,calculo.subtotalVes()); ps.setBigDecimal(7,calculo.ivaVes()); ps.setBigDecimal(8,calculo.totalVes()); ps.setString(9,actor);
            if (idMesonero == null) ps.setNull(10,Types.INTEGER); else ps.setInt(10,idMesonero);
            ps.setString(11,actor); ps.setInt(12,pedido);
            if (ps.executeUpdate()!=1) throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,"El pedido ya no está pendiente.");
        }
    }

    private int consultarSecuencia(Connection con, long id) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement("SELECT secuencia FROM comandas_marchas WHERE id=?")) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) throw new SQLException("No se encontró secuencia para la marcha " + id);
                return rs.getInt(1);
            }
        }
    }

    private List<MovimientoComandaDto> leerMovimientosMarcha(Connection con, long marcha) throws SQLException {
        List<MovimientoComandaDto> movimientos = new ArrayList<>();
        String sql = "SELECT id,accion,nombre,cantidad,comentario,id_plato,moneda_base,precio,aplica_iva,precio_incluye_iva,iva_porcentaje,variantes FROM comandas_marchas_detalle WHERE id_marcha=? ORDER BY id";
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setLong(1, marcha);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    int rawPlato = rs.getInt("id_plato");
                    Integer idPlato = rs.wasNull() ? null : rawPlato;
                    boolean rawAplica = rs.getBoolean("aplica_iva");
                    Boolean aplica = rs.wasNull() ? null : rawAplica;
                    boolean rawIncluye = rs.getBoolean("precio_incluye_iva");
                    Boolean incluye = rs.wasNull() ? null : rawIncluye;
                    movimientos.add(new MovimientoComandaDto(
                            rs.getString("accion"), rs.getLong("id"), rs.getString("nombre"), rs.getInt("cantidad"),
                            rs.getString("comentario"), idPlato, rs.getString("moneda_base"), rs.getBigDecimal("precio"),
                            aplica, incluye, rs.getBigDecimal("iva_porcentaje"), rs.getString("variantes")));
                }
            }
        }
        return movimientos;
    }

    @Override
    public List<ComandaEnviadaDto> listarComandasEnviadas(int idPedido) {
        try (Connection con = dataSource.getConnection()) {
            try (PreparedStatement ps = con.prepareStatement("SELECT 1 FROM pedidos WHERE id=?")) {
                ps.setInt(1, idPedido);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) throw new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO, "Pedido no encontrado: #" + idPedido);
                }
            }
            List<ComandaEnviadaDto> resultado = new ArrayList<>();
            String sql = "SELECT id,secuencia,tipo,creado_en FROM comandas_marchas WHERE id_pedido=? AND tipo<>'BASE_LEGADA' ORDER BY secuencia,id";
            try (PreparedStatement ps = con.prepareStatement(sql)) {
                ps.setInt(1, idPedido);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        long idMarcha = rs.getLong("id");
                        List<MovimientoComandaDto> movimientos = leerMovimientosMarcha(con, idMarcha);
                        if (movimientos.isEmpty()) continue;
                        var creadoEn = rs.getTimestamp("creado_en");
                        resultado.add(new ComandaEnviadaDto(rs.getInt("secuencia"), rs.getString("tipo"),
                                creadoEn == null ? null : creadoEn.toLocalDateTime(), movimientos));
                    }
                }
            }
            return List.copyOf(resultado);
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error consultando comandas enviadas", ex);
        }
    }

    @Override
    public ResultadoComandaDto reimprimirComanda(int idPedido, int secuencia, String actor) {
        try (Connection con = dataSource.getConnection()) {
            int sala = 0;
            int mesa = 0;
            int version = 0;
            try (PreparedStatement ps = con.prepareStatement(
                    "SELECT id_sala,num_mesa,version_precio FROM pedidos WHERE id=?")) {
                ps.setInt(1, idPedido);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) throw new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO, "Pedido no encontrado: #" + idPedido);
                    sala = rs.getInt("id_sala"); if (rs.wasNull()) sala = 0;
                    mesa = rs.getInt("num_mesa"); if (rs.wasNull()) mesa = 0;
                    version = rs.getInt("version_precio");
                }
            }
            long idMarcha;
            String tipo;
            try (PreparedStatement ps = con.prepareStatement(
                    "SELECT id,tipo FROM comandas_marchas WHERE id_pedido=? AND secuencia=? AND tipo<>'BASE_LEGADA'")) {
                ps.setInt(1, idPedido);
                ps.setInt(2, secuencia);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) throw new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO,
                            "Comanda #" + secuencia + " no encontrada en el pedido #" + idPedido + ".");
                    idMarcha = rs.getLong("id");
                    tipo = rs.getString("tipo");
                }
            }
            List<MovimientoComandaDto> movimientos = leerMovimientosMarcha(con, idMarcha);
            if (movimientos.isEmpty()) {
                throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                        "La comanda #" + secuencia + " no tiene movimientos imprimibles.");
            }
            int cantidad = movimientos.stream().mapToInt(MovimientoComandaDto::cantidad).sum();
            registrarAuditoriaComanda(con, idPedido, "REIMPRESION_COMANDA",
                    "Marcha #" + secuencia + " reimpresa desde caja/PWA",
                    actor == null || actor.isBlank() ? "Sistema" : actor.trim());
            return new ResultadoComandaDto(idPedido, sala, mesa, cantidad, idMarcha, secuencia, version, false,
                    new ComandaDto(idMarcha, idPedido, secuencia, tipo, movimientos));
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error preparando reimpresión de comanda", ex);
        }
    }

    @Override
    public ResultadoComandaDto reenviarComanda(int idPedido, int secuenciaOrigen, String actor) {
        String claveReenvio = "reenvio-" + idPedido + "-" + secuenciaOrigen;
        String hashReenvio = sha256Hex("reenvio|" + idPedido + "|" + secuenciaOrigen);
        try (Connection con = dataSource.getConnection()) {
            con.setAutoCommit(false);
            try {
                int sala = 0;
                int mesa = 0;
                int version = 0;
                try (PreparedStatement ps = con.prepareStatement(
                        "SELECT id_sala,num_mesa,version_precio,estado,cerrada_en FROM pedidos WHERE id=? FOR UPDATE")) {
                    ps.setInt(1, idPedido);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) throw new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO, "Pedido no encontrado: #" + idPedido);
                        sala = rs.getInt("id_sala"); if (rs.wasNull()) sala = 0;
                        mesa = rs.getInt("num_mesa"); if (rs.wasNull()) mesa = 0;
                        version = rs.getInt("version_precio");
                        String estado = rs.getString("estado");
                        boolean cerrada = rs.getTimestamp("cerrada_en") != null;
                        if (!"PENDIENTE".equals(estado) || cerrada) {
                            throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                                    "La cuenta #" + idPedido + " ya está cerrada (" + estado + "); "
                                            + "no se puede reenviar una comanda a cocina.");
                        }
                    }
                }
                // Anti-duplicado 1: esta marcha origen ya fue reenviada una vez.
                try (PreparedStatement ps = con.prepareStatement(
                        "SELECT id FROM comandas_marchas WHERE idempotency_key=?")) {
                    ps.setString(1, claveReenvio);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next()) {
                            long idPrevia = rs.getLong(1);
                            int secPrevia = consultarSecuencia(con, idPrevia);
                            ResultadoComandaDto repetida = resultadoComanda(con, idPedido, sala, mesa,
                                    idPrevia, secPrevia, version, false);
                            con.commit();
                            return marcarRepetida(repetida);
                        }
                    }
                }
                long idOrigen;
                try (PreparedStatement ps = con.prepareStatement(
                        "SELECT id FROM comandas_marchas WHERE id_pedido=? AND secuencia=? AND tipo<>'BASE_LEGADA'")) {
                    ps.setInt(1, idPedido);
                    ps.setInt(2, secuenciaOrigen);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) throw new ExcepcionApi(CodigoErrorApi.NO_ENCONTRADO,
                                "Comanda #" + secuenciaOrigen + " no encontrada en el pedido #" + idPedido + ".");
                        idOrigen = rs.getLong(1);
                    }
                }
                // Anti-duplicado 2: solo la última marcha de cocina sigue vigente; las
                // anteriores ya fueron procesadas o reemplazadas (reenviarlas repetiría platos).
                int ultimaSecuencia;
                try (PreparedStatement ps = con.prepareStatement(
                        "SELECT COALESCE(MAX(secuencia),0) FROM comandas_marchas WHERE id_pedido=? AND tipo<>'BASE_LEGADA'")) {
                    ps.setInt(1, idPedido);
                    try (ResultSet rs = ps.executeQuery()) {
                        rs.next();
                        ultimaSecuencia = rs.getInt(1);
                    }
                }
                if (secuenciaOrigen != ultimaSecuencia) {
                    throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                            "La comanda #" + secuenciaOrigen + " ya fue procesada o reemplazada por la comanda #"
                                    + ultimaSecuencia + "; reenviarla duplicaría los platos en cocina.");
                }
                List<MovimientoComandaDto> preparables = leerMovimientosMarcha(con, idOrigen).stream()
                        .filter(m -> "PREPARAR".equals(m.accion()))
                        .toList();
                if (preparables.isEmpty()) {
                    throw new ExcepcionApi(CodigoErrorApi.VALIDACION,
                            "La comanda #" + secuenciaOrigen + " no tiene ítems preparables para reenviar.");
                }
                long idNueva = insertarMarchaConMovimientos(con, idPedido, actor, preparables,
                        hashReenvio, claveReenvio, "INCREMENTO");
                int secuenciaNueva = consultarSecuencia(con, idNueva);
                registrarAuditoriaComanda(con, idPedido, "REENVIO_COMANDA",
                        "Comanda #" + secuenciaOrigen + " reenviada a cocina como marcha #" + secuenciaNueva, actor);
                ResultadoComandaDto resultado = resultadoComanda(con, idPedido, sala, mesa,
                        idNueva, secuenciaNueva, version, false);
                con.commit();
                return resultado;
            } catch (SQLException | RuntimeException ex) {
                try { con.rollback(); } catch (SQLException rollback) { ex.addSuppressed(rollback); }
                if (ex instanceof SQLException sql && esClaveDuplicada(sql)) {
                    // Carrera entre dos reenvíos simultáneos: la clave única ya quedó creada.
                    try (Connection con2 = dataSource.getConnection()) {
                        try (PreparedStatement ps = con2.prepareStatement(
                                "SELECT id,id_pedido,secuencia FROM comandas_marchas WHERE idempotency_key=?")) {
                            ps.setString(1, claveReenvio);
                            try (ResultSet rs = ps.executeQuery()) {
                                if (rs.next()) {
                                    return marcarRepetida(resultadoComanda(con2, rs.getInt("id_pedido"), 0, 0,
                                            rs.getLong("id"), rs.getInt("secuencia"), 0, false));
                                }
                            }
                        }
                    } catch (SQLException lectura) {
                        ex.addSuppressed(lectura);
                    }
                }
                if (ex instanceof ExcepcionApi api) throw api;
                if (ex instanceof SQLException sql) throw ErroresJdbcBackend.traducirErrorSql("Error reenviando comanda", sql);
                throw ex;
            } finally {
                try { con.setAutoCommit(true); } catch (SQLException ignored) { }
            }
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error iniciando reenvío de comanda", ex);
        }
    }

    private static void registrarAuditoriaComanda(Connection con, int idPedido, String accion,
            String motivo, String actor) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement(
                "INSERT INTO auditoria_pedidos(id_pedido,accion,motivo,usuario,fecha_hora) VALUES(?,?,?,?,CURRENT_TIMESTAMP)")) {
            ps.setInt(1, idPedido);
            ps.setString(2, accion);
            ps.setString(3, motivo);
            ps.setString(4, actor);
            ps.executeUpdate();
        }
    }

    private static String sha256Hex(String texto) {
        try {
            byte[] resumen = MessageDigest.getInstance("SHA-256")
                    .digest(texto.getBytes(StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(resumen);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 no disponible", ex);
        }
    }

    private ResultadoComandaDto resultadoComanda(Connection con, int pedido, int sala, int mesa, long marcha,
            int secuencia, int version, boolean repetida) throws SQLException {
        List<MovimientoComandaDto> movimientos = leerMovimientosMarcha(con, marcha);
        int cantidad = movimientos.stream().mapToInt(MovimientoComandaDto::cantidad).sum();
        if (cantidad == 0) {
            try (PreparedStatement ps = con.prepareStatement("SELECT COALESCE(SUM(cantidad),0) FROM detalle_pedidos WHERE id_pedido=?")) {
                ps.setInt(1, pedido);
                try (ResultSet rs = ps.executeQuery()) { rs.next(); cantidad = rs.getInt(1); }
            }
        }
        String tipo;
        try (PreparedStatement ps = con.prepareStatement("SELECT tipo FROM comandas_marchas WHERE id=?")) {
            ps.setLong(1, marcha);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) throw new SQLException("Marcha no encontrada: " + marcha);
                tipo = rs.getString(1);
            }
        }
        ComandaDto dto = new ComandaDto(marcha, pedido, secuencia, tipo, movimientos);
        return new ResultadoComandaDto(pedido, sala, mesa, cantidad, marcha, secuencia, version, repetida, dto);
    }

    private ResultadoComandaDto resolverDuplicado(String key, String hash) {
        try (Connection con = dataSource.getConnection()) {
            ClaveEncontrada encontrada = buscarIdempotencia(con, key);
            if (encontrada == null) return null;
            validarMismoPayload(encontrada.hash(), hash);
            return marcarRepetida(encontrada.resultado());
        } catch (SQLException ex) {
            throw ErroresJdbcBackend.traducirErrorSql("Error comprobando idempotencia", ex);
        }
    }

    private static void validarMismoPayload(String previo, String actual) {
        if (!MessageDigest.isEqual(previo.getBytes(StandardCharsets.US_ASCII), actual.getBytes(StandardCharsets.US_ASCII))) {
            throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,
                    "La clave de idempotencia ya se usó con otra comanda.");
        }
    }

    private static ResultadoComandaDto marcarRepetida(ResultadoComandaDto resultado) {
        return new ResultadoComandaDto(resultado.idPedido(), resultado.idSala(), resultado.numeroMesa(),
                resultado.itemsRecibidos(), resultado.idMarcha(), resultado.secuenciaMarcha(),
                resultado.versionPedido(), true, resultado.comanda());
    }

    private static boolean esClaveDuplicada(Throwable error) {
        for (Throwable actual = error; actual != null; actual = actual.getCause()) {
            if (actual instanceof SQLException sql && sql.getErrorCode() == 1062) return true;
        }
        return false;
    }

    private ResultadoCobroDto buscarCobroPorClave(Connection con, String clave, String hash) throws SQLException {
        try (PreparedStatement ps=con.prepareStatement("SELECT payload_sha256,respuesta_json FROM pedido_liquidaciones WHERE idempotency_key=? FOR UPDATE")) {
            ps.setString(1,clave);
            try (ResultSet rs=ps.executeQuery()) {
                if (!rs.next()) return null;
                String previo=rs.getString("payload_sha256");
                if (previo==null || !MessageDigest.isEqual(previo.getBytes(StandardCharsets.US_ASCII),hash.getBytes(StandardCharsets.US_ASCII))) {
                    throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,"La clave de idempotencia ya se usó con otro cobro.");
                }
                String json=rs.getString("respuesta_json");
                if (json==null || json.isBlank()) throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,
                        "El cobro tiene una clave registrada sin snapshot fiscal recuperable.");
                try {
                    ResultadoCobroDto resultado=JSON.readValue(json,ResultadoCobroDto.class);
                    return new ResultadoCobroDto(resultado.idPedido(),resultado.version(),true,resultado.factura());
                } catch (com.fasterxml.jackson.core.JsonProcessingException ex) {
                    throw new SQLException("No se pudo leer el snapshot fiscal guardado para el cobro.",ex);
                }
            }
        }
    }

    private ResultadoAnulacionFacturaDto buscarAnulacionPorClave(Connection con,String clave,String hash) throws SQLException {
        try(PreparedStatement ps=con.prepareStatement("SELECT anulacion_payload_sha256,anulacion_respuesta_json FROM pedido_liquidaciones WHERE anulacion_idempotency_key=? FOR UPDATE")) {
            ps.setString(1,clave);try(ResultSet rs=ps.executeQuery()) {
                if(!rs.next()) return null;
                String previo=rs.getString(1);
                if(previo==null || !MessageDigest.isEqual(previo.getBytes(StandardCharsets.US_ASCII),hash.getBytes(StandardCharsets.US_ASCII))) {
                    throw new ExcepcionApi(CodigoErrorApi.CONFLICTO,"La clave de idempotencia ya se usó con otra anulación.");
                }
                String json=rs.getString(2);
                if(json==null || json.isBlank()) throw new SQLException("No existe respuesta durable para la anulación fiscal.");
                try {ResultadoAnulacionFacturaDto r=JSON.readValue(json,ResultadoAnulacionFacturaDto.class);
                    return new ResultadoAnulacionFacturaDto(r.idPedido(),r.version(),true,r.numeroNotaCredito(),r.numeroFactura(),r.fechaEmision(),r.motivo(),r.totalRevertidoBs());}
                catch(com.fasterxml.jackson.core.JsonProcessingException ex){throw new SQLException("No se pudo leer el snapshot de nota de crédito.",ex);}
            }
        }
    }

    private static String serializarResultado(ResultadoCobroDto resultado) throws SQLException {
        try { return JSON.writeValueAsString(resultado); }
        catch (com.fasterxml.jackson.core.JsonProcessingException ex) { throw new SQLException("No se pudo serializar el snapshot fiscal del cobro.",ex); }
    }

    private static String serializarAnulacion(ResultadoAnulacionFacturaDto resultado) throws SQLException {
        try{return JSON.writeValueAsString(resultado);}
        catch(com.fasterxml.jackson.core.JsonProcessingException ex){throw new SQLException("No se pudo serializar la nota de crédito.",ex);}
    }

    private static String serializarCierre(ResultadoCierreCajaDto resultado) throws SQLException {
        try{return JSON.writeValueAsString(resultado);}
        catch(com.fasterxml.jackson.core.JsonProcessingException ex){throw new SQLException("No se pudo serializar el snapshot del cierre.",ex);}
    }

    private BigDecimal leerAlicuotaIgtf(Connection con) throws SQLException {
        try (PreparedStatement ps=con.prepareStatement("SELECT valor FROM configuracion_sistema WHERE clave='fiscal_alicuota_igtf' FOR UPDATE");
             ResultSet rs=ps.executeQuery()) {
            if (!rs.next() || rs.getString(1)==null || rs.getString(1).isBlank()) return BigDecimal.ZERO.setScale(2);
            BigDecimal valor=new BigDecimal(rs.getString(1).trim());
            if (valor.signum()<0 || valor.compareTo(new BigDecimal("100"))>0 || valor.scale()>2) {
                throw new ExcepcionApi(CodigoErrorApi.SERVICIO_NO_DISPONIBLE,"La configuración de IGTF no es válida.");
            }
            return valor.setScale(2,java.math.RoundingMode.UNNECESSARY);
        }
    }

    private String leerRif(Connection con) throws SQLException {
        try (PreparedStatement ps=con.prepareStatement("SELECT ruc FROM config ORDER BY id LIMIT 1"); ResultSet rs=ps.executeQuery()) {
            if (!rs.next()) return "V-00000000";
            String rif=rs.getString(1);
            return rif==null?"V-00000000":rif.replaceAll("[|\\r\\n]","").trim();
        }
    }

    /** Agrega una factura con el mismo formato y encadenamiento del ledger legado. */
    private static void anexarFacturaLedger(Connection con,int id,String correlativo,String fecha,BigDecimal subtotal,
            BigDecimal iva,BigDecimal total,String rif) throws SQLException {
        String parcial="FACTURA|id="+id+"|corr="+correlativo+"|fecha="+fecha+"|sub="+subtotal.setScale(2,java.math.RoundingMode.HALF_UP).toPlainString()
                +"|iva="+iva.setScale(2,java.math.RoundingMode.HALF_UP).toPlainString()+"|tot="+total.setScale(2,java.math.RoundingMode.HALF_UP).toPlainString()+"|rif="+rif;
        anexarEventoLedger(con,"FACTURA",id,correlativo,parcial);
    }

    private static void anexarAnulacionLedger(Connection con,int id,String correlativo,String fecha,BigDecimal total,String motivo,String rif) throws SQLException {
        String seguro=motivo.replaceAll("[|\\r\\n]"," ").trim();
        String parcial="ANULACION|id="+id+"|corr="+correlativo+"|fecha="+fecha+"|tot_rev="+total.setScale(2,java.math.RoundingMode.HALF_UP).toPlainString()
                +"|motivo="+seguro+"|rif="+rif;
        anexarEventoLedger(con,"ANULACION_FACTURA",id,correlativo,parcial);
    }

    private static void anexarCierreZLedger(Connection con,int id,String jornada,BigDecimal ventasBs,BigDecimal ventasUsd,String rif) throws SQLException {
        String parcial="CIERRE_Z|id="+id+"|jornada="+jornada+"|bs="+ventasBs.setScale(2,java.math.RoundingMode.HALF_UP).toPlainString()
                +"|usd="+ventasUsd.setScale(2,java.math.RoundingMode.HALF_UP).toPlainString()+"|rif="+rif;
        anexarEventoLedger(con,"CIERRE_Z",id,"Z-"+jornada,parcial);
    }

    private static void anexarEventoLedger(Connection con,String tipo,int id,String correlativo,String parcial) throws SQLException {
        long secuencia=0; String anterior="0".repeat(64);
        try (PreparedStatement ps=con.prepareStatement("SELECT secuencia,hash_actual FROM ledger_fiscal_ancla WHERE id=1 FOR UPDATE"); ResultSet rs=ps.executeQuery()) {
            if (rs.next()) { secuencia=rs.getLong(1); anterior=rs.getString(2); }
            else try (Statement st=con.createStatement()) { st.executeUpdate("INSERT IGNORE INTO ledger_fiscal_ancla(id,secuencia,hash_actual) VALUES(1,0,'"+anterior+"')"); }
        }
        String epoch=EPOCH_LEDGER_DEV;
        try (Statement st=con.createStatement(); ResultSet rs=st.executeQuery("SELECT key_epoch_id FROM ledger_fiscal ORDER BY secuencia DESC LIMIT 1")) {
            if (rs.next() && rs.getString(1)!=null) epoch=rs.getString(1);
        }
        String payload=parcial+"|ant="+anterior;
        try {
            MessageDigest digest=MessageDigest.getInstance("SHA-256"); digest.update(SALT_LEDGER); digest.update(epoch.getBytes(StandardCharsets.UTF_8));
            byte[] key=digest.digest(); Mac mac=Mac.getInstance("HmacSHA256"); mac.init(new SecretKeySpec(key,"HmacSHA256"));
            String actual=HexFormat.of().formatHex(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
            long siguiente=secuencia+1;
            try (PreparedStatement ps=con.prepareStatement("INSERT INTO ledger_fiscal(secuencia,tipo_evento,referencia_id,correlativo,payload_canonico,hash_anterior,hash_actual,key_epoch_id) VALUES(?,?,?,?,?,?,?,?)")) {
                ps.setLong(1,siguiente);ps.setString(2,tipo);ps.setInt(3,id);ps.setString(4,correlativo);ps.setString(5,payload);ps.setString(6,anterior);ps.setString(7,actual);ps.setString(8,epoch);ps.executeUpdate();
            }
            try (PreparedStatement ps=con.prepareStatement("UPDATE ledger_fiscal_ancla SET secuencia=?,hash_actual=? WHERE id=1")) {
                ps.setLong(1,siguiente); ps.setString(2,actual); if (ps.executeUpdate()!=1) throw new SQLException("No se pudo actualizar el ancla del ledger.");
            }
        } catch (java.security.GeneralSecurityException ex) { throw new SQLException("No se pudo calcular el sello HMAC del ledger fiscal.",ex); }
    }

    private static String hashCobro(int idPedido,SolicitudCobroDto solicitud) {
        StringBuilder texto=new StringBuilder().append(idPedido).append('|').append(solicitud.versionEsperada()).append('|')
                .append(solicitud.clienteNombre()).append('|').append(solicitud.clienteDocumento()).append('|').append(solicitud.motivoCortesia());
        for (PagoCobroDto p:solicitud.pagos()) texto.append('|').append(p.metodo()).append(':').append(p.moneda()).append(':')
                .append(p.montoRecibido().toPlainString()).append(':').append(p.montoAplicado().toPlainString()).append(':').append(p.cambioDevuelto().toPlainString());
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(texto.toString().getBytes(StandardCharsets.UTF_8))); }
        catch (NoSuchAlgorithmException ex) { throw new IllegalStateException("SHA-256 no disponible",ex); }
    }

    private static String hashAnulacion(int idPedido,SolicitudAnularFacturaDto solicitud) {
        String canonico=idPedido+"|"+solicitud.versionEsperada()+"|"+solicitud.motivo();
        try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(canonico.getBytes(StandardCharsets.UTF_8)));}
        catch(NoSuchAlgorithmException ex){throw new IllegalStateException("SHA-256 no disponible",ex);}
    }

    private static String hashCierre(SolicitudCierreCajaDto solicitud) {
        String canonico=solicitud.tipo()+"|"+solicitud.fechaJornada()+"|"+solicitud.efectivoDeclaradoBs().toPlainString()+"|"+solicitud.efectivoDeclaradoUsd().toPlainString();
        try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(canonico.getBytes(StandardCharsets.UTF_8)));}
        catch(NoSuchAlgorithmException ex){throw new IllegalStateException("SHA-256 no disponible",ex);}
    }

    static String hashSolicitud(SolicitudComandaDto solicitud) {
        StringBuilder canonico = new StringBuilder()
                .append(solicitud.idSala()).append('|')
                .append(solicitud.numeroMesa()).append('|').append(solicitud.tipoPedido()).append('|')
                .append(solicitud.imprimirComanda()).append('|')
                .append(Boolean.TRUE.equals(solicitud.imprimirEnCliente()));
        for (ItemComandaDto item : solicitud.items()) {
            canonico.append('|').append(item.idPlato()).append(':').append(item.cantidad()).append(':').append(item.comentario())
                    .append(":var=").append(item.idsOpcionesVariantes())
                    .append(":cocina=").append(item.enviarACocina() ? 1 : 0);
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(canonico.toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 no disponible", ex);
        }
    }

    static String hashSolicitud(int idPedido, SolicitudAjustarComandaDto solicitud) {
        StringBuilder canonico = new StringBuilder().append(idPedido).append('|').append(solicitud.versionEsperada()).append('|')
                .append(solicitud.motivo()).append('|').append(solicitud.imprimirComanda()).append('|')
                .append(Boolean.TRUE.equals(solicitud.imprimirEnCliente()));
        for (ItemComandaDto item : solicitud.items()) {
            canonico.append('|').append(item.idPlato()).append(':').append(item.cantidad()).append(':').append(item.comentario())
                    .append(":var=").append(item.idsOpcionesVariantes())
                    .append(":cocina=").append(item.enviarACocina() ? 1 : 0);
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(canonico.toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 no disponible", ex);
        }
    }

    private void aplicarDeltasLineas(
            Connection con,
            List<Linea> lineas,
            int signo,
            String tipo,
            int idPedido,
            String motivo,
            String actor) throws SQLException {
        Map<Integer, Integer> deltas = new TreeMap<>();
        for (Linea linea : lineas) {
            if (linea.idPlato() > 0 && linea.cantidad() > 0) {
                deltas.merge(linea.idPlato(), signo * linea.cantidad(), Integer::sum);
            }
        }
        for (Map.Entry<Integer, Integer> entry : deltas.entrySet()) {
            aplicarDeltaInventario(con, entry.getKey(), entry.getValue(), tipo, idPedido, motivo, actor);
        }
    }

    private void aplicarAjusteInventario(
            Connection con,
            int idPedido,
            List<Linea> actuales,
            List<Linea> destino,
            String motivoAjuste,
            String actor) throws SQLException {
        Map<Integer, Integer> deltas = new TreeMap<>();
        for (Linea linea : actuales) {
            if (linea.idPlato() > 0 && linea.cantidad() > 0) {
                deltas.merge(linea.idPlato(), linea.cantidad(), Integer::sum);
            }
        }
        for (Linea linea : destino) {
            if (linea.idPlato() > 0 && linea.cantidad() > 0) {
                deltas.merge(linea.idPlato(), -linea.cantidad(), Integer::sum);
            }
        }
        String motivo = "Ajuste comanda #" + idPedido + (motivoAjuste == null || motivoAjuste.isBlank() ? "" : ": " + motivoAjuste.trim());
        for (Map.Entry<Integer, Integer> entry : deltas.entrySet()) {
            int delta = entry.getValue();
            if (delta != 0) {
                String tipo = delta < 0 ? "SALIDA_COMANDA" : "REVERSION_ANULACION";
                aplicarDeltaInventario(con, entry.getKey(), delta, tipo, idPedido, motivo, actor);
            }
        }
    }

    private void restaurarStockPedido(Connection con, int idPedido, String motivo, String actor) throws SQLException {
        Map<Integer, Integer> cantidades = new TreeMap<>();
        try (PreparedStatement ps = con.prepareStatement(
                "SELECT id_plato, cantidad FROM detalle_pedidos WHERE id_pedido = ? AND id_plato IS NOT NULL AND id_plato > 0")) {
            ps.setInt(1, idPedido);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    int idPlato = rs.getInt("id_plato");
                    int cantidad = rs.getInt("cantidad");
                    if (idPlato > 0 && cantidad > 0) {
                        cantidades.merge(idPlato, cantidad, Integer::sum);
                    }
                }
            }
        }
        for (Map.Entry<Integer, Integer> entry : cantidades.entrySet()) {
            aplicarDeltaInventario(con, entry.getKey(), entry.getValue(), "REVERSION_ANULACION", idPedido, motivo, actor);
        }
    }

    private void aplicarDeltaInventario(
            Connection con,
            int idPlato,
            int delta,
            String tipo,
            Integer idPedido,
            String motivo,
            String actor) throws SQLException {
        if (idPlato <= 0 || delta == 0) {
            return;
        }
        int stockAnterior;
        try (PreparedStatement ps = con.prepareStatement(
                "SELECT controla_stock, stock_actual FROM platos WHERE id = ? FOR UPDATE")) {
            ps.setInt(1, idPlato);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next() || rs.getInt("controla_stock") == 0) {
                    return;
                }
                stockAnterior = rs.getInt("stock_actual");
            }
        }
        int stockNuevo = stockAnterior + delta;
        try (PreparedStatement ps = con.prepareStatement(
                "UPDATE platos SET stock_actual = ? WHERE id = ?")) {
            ps.setInt(1, stockNuevo);
            ps.setInt(2, idPlato);
            ps.executeUpdate();
        }
        String motivoSeguro = motivo == null ? "" : motivo.trim();
        if (motivoSeguro.length() > 255) {
            motivoSeguro = motivoSeguro.substring(0, 255);
        }
        String actorSeguro = actor == null || actor.isBlank() ? "sistema" : actor.trim();
        if (actorSeguro.length() > 100) {
            actorSeguro = actorSeguro.substring(0, 100);
        }
        try (PreparedStatement ps = con.prepareStatement("""
                INSERT INTO inventario_movimientos
                    (id_plato, tipo, cantidad_delta, stock_anterior, stock_nuevo, referencia_pedido_id, motivo, usuario)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """)) {
            ps.setInt(1, idPlato);
            ps.setString(2, tipo);
            ps.setInt(3, delta);
            ps.setInt(4, stockAnterior);
            ps.setInt(5, stockNuevo);
            if (idPedido == null || idPedido <= 0) {
                ps.setNull(6, Types.INTEGER);
            } else {
                ps.setInt(6, idPedido);
            }
            ps.setString(7, motivoSeguro);
            ps.setString(8, actorSeguro);
            ps.executeUpdate();
        }
    }

    private static BigDecimal leerTasaSecundariaActiva(Connection con) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement(
                "SELECT valor FROM configuracion_sistema WHERE clave = ?")) {
            ps.setString(1, com.restaurante.shared.config.CatalogoConfiguracionOperativa.TASA_DOLAR_SECUNDARIA);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    String raw = rs.getString("valor");
                    if (raw != null && !raw.isBlank()) {
                        BigDecimal val = new BigDecimal(raw.trim()).setScale(4, java.math.RoundingMode.HALF_UP);
                        return val.signum() > 0 ? val : null;
                    }
                }
            }
        } catch (NumberFormatException ignored) {
            return null;
        }
        return null;
    }
}
