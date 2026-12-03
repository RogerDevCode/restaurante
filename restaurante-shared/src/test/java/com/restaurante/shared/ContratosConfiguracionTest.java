package com.restaurante.shared;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.restaurante.shared.dto.ConfiguracionOperativaDto;
import com.restaurante.shared.dto.EmpresaConfigDto;
import com.restaurante.shared.dto.EstadoTasaCambioDto;
import com.restaurante.shared.dto.ResultadoTasaCambioDto;
import com.restaurante.shared.dto.SolicitudActualizarConfiguracionDto;
import com.restaurante.shared.dto.SolicitudActualizarEmpresaDto;
import com.restaurante.shared.dto.SolicitudActualizarTasaDto;
import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import com.restaurante.shared.seguridad.SoporteCifradoLicencia;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ContratosConfiguracionTest {

    private final ObjectMapper mapper = new ObjectMapper().registerModule(new JavaTimeModule());

    @Test
    void serializaYDeserializaContratosDeEmpresaConfiguracionYTasa() throws Exception {
        EmpresaConfigDto empresa = new EmpresaConfigDto(
                1, "J-12345678-0", "Restaurante Avila", "0212-5550101",
                "Chacao", "Gracias por su visita", new BigDecimal("42.5000"),
                new BigDecimal("16.00"), "/logo.png", "Consumidor Final", "V-00000000",
                24, true, "DEFAULT", "TERMICA_DIRECTA", "OPCION_B"
        );
        EmpresaConfigDto empresaLeida = mapper.readValue(mapper.writeValueAsString(empresa), EmpresaConfigDto.class);
        assertThat(empresaLeida).isEqualTo(empresa);

        SolicitudActualizarTasaDto solTasa = new SolicitudActualizarTasaDto(new BigDecimal("42.50"), "key-1");
        assertThat(solTasa.tasaNueva()).isEqualByComparingTo("42.5000");

        ResultadoTasaCambioDto resTasa = new ResultadoTasaCambioDto(
                new BigDecimal("40.0000"), new BigDecimal("42.5000"), 2,
                new BigDecimal("400.00"), new BigDecimal("425.00"), List.of(10, 12), false
        );
        assertThat(mapper.readValue(mapper.writeValueAsString(resTasa), ResultadoTasaCambioDto.class))
                .isEqualTo(resTasa);

        EstadoTasaCambioDto estadoTasa = new EstadoTasaCambioDto(
                new BigDecimal("42.5000"), Instant.parse("2026-12-02T12:00:00Z"), false, 3);
        assertThat(mapper.readValue(mapper.writeValueAsString(estadoTasa), EstadoTasaCambioDto.class))
                .isEqualTo(estadoTasa);

        ConfiguracionOperativaDto op = new ConfiguracionOperativaDto(
                Map.of("modo_atencion", "OPCION_C"),
                Map.of("modo_atencion", Instant.parse("2026-12-02T12:00:00Z")));
        assertThat(mapper.readValue(mapper.writeValueAsString(op), ConfiguracionOperativaDto.class))
                .isEqualTo(op);
    }

    @Test
    void rechazaSolicitudesConDatosInvalidosMarcadoresOLongitudesExcesivas() {
        assertThatThrownBy(() -> new SolicitudActualizarEmpresaDto(
                1, " ", "Nombre", "0212", "Dir", "",
                new BigDecimal("16.00"), null, "Consumidor", "V-1",
                24, true, "DEFAULT", "TERMICA_DIRECTA", "OPCION_B"))
                .isInstanceOf(ExcepcionApi.class)
                .extracting(e -> ((ExcepcionApi) e).getCodigo())
                .isEqualTo(CodigoErrorApi.VALIDACION);

        assertThatThrownBy(() -> new SolicitudActualizarEmpresaDto(
                1, SoporteCifradoLicencia.MARCADOR_BLOQUEADO, "Nombre", "0212", "Dir", "",
                new BigDecimal("16.00"), null, "Consumidor", "V-1",
                24, true, "DEFAULT", "TERMICA_DIRECTA", "OPCION_B"))
                .isInstanceOf(ExcepcionApi.class);

        assertThatThrownBy(() -> new SolicitudActualizarEmpresaDto(
                1, "J-1", "X".repeat(81), "0212", "Dir", "",
                new BigDecimal("16.00"), null, "Consumidor", "V-1",
                24, true, "DEFAULT", "TERMICA_DIRECTA", "OPCION_B"))
                .isInstanceOf(ExcepcionApi.class);

        assertThatThrownBy(() -> new SolicitudActualizarTasaDto(new BigDecimal("40.12345"), null))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> new SolicitudActualizarTasaDto(new BigDecimal("40.00"), "k".repeat(101)))
                .isInstanceOf(ExcepcionApi.class);

        assertThatThrownBy(() -> new SolicitudActualizarConfiguracionDto(Map.of()))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> new SolicitudActualizarConfiguracionDto(Map.of("tasa_dolar", "50.00")))
                .isInstanceOf(ExcepcionApi.class);

        SolicitudActualizarConfiguracionDto validOp = new SolicitudActualizarConfiguracionDto(
                Map.of("modo_atencion", "opcion_a", "imprimir_comanda_cocina", "true"));
        assertThat(validOp.valores()).containsEntry("modo_atencion", "OPCION_A")
                .containsEntry("imprimir_comanda_cocina", "1");
    }

    @Test
    void validaLimitesExactosMarcadorErrorDescifradoIdNormalizadoYClaves() {
        SolicitudActualizarEmpresaDto empresaEnLimite = new SolicitudActualizarEmpresaDto(
                -5, "J".repeat(30), "N".repeat(80), "T".repeat(40), "Dir", "",
                new BigDecimal("16.00"), null, " ", " ",
                600, true, " ", "DIRECTA", "clasico");
        assertThat(empresaEnLimite.id()).isEqualTo(0);
        assertThat(empresaEnLimite.clienteDefaultNombre()).isEqualTo("Consumidor Final");
        assertThat(empresaEnLimite.clienteDefaultDocumento()).isEqualTo("V-00000000");
        assertThat(empresaEnLimite.impresoraTickets()).isEqualTo("DEFAULT");
        assertThat(empresaEnLimite.modoSalidaTickets()).isEqualTo("TERMICA_DIRECTA");
        assertThat(empresaEnLimite.modoAtencion()).isEqualTo("CLASICO");

        assertThatThrownBy(() -> new SolicitudActualizarEmpresaDto(
                1, SoporteCifradoLicencia.MARCADOR_ERROR_DESCIFRADO, "Nombre", "0212", "Dir", "",
                new BigDecimal("16.00"), null, "Consumidor", "V-1",
                24, true, "DEFAULT", "TERMICA_DIRECTA", "OPCION_B"))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> new SolicitudActualizarEmpresaDto(
                1, "ENC:AES256GCM:basura", "Nombre", "0212", "Dir", "",
                new BigDecimal("16.00"), null, "Consumidor", "V-1",
                24, true, "DEFAULT", "TERMICA_DIRECTA", "OPCION_B"))
                .isInstanceOf(ExcepcionApi.class);
        assertThatThrownBy(() -> new SolicitudActualizarEmpresaDto(
                1, "J".repeat(31), "Nombre", "0212", "Dir", "",
                new BigDecimal("16.00"), null, "Consumidor", "V-1",
                24, true, "DEFAULT", "TERMICA_DIRECTA", "OPCION_B"))
                .isInstanceOf(ExcepcionApi.class);
        for (String ivaInvalido : List.of("-0.01", "100.01", "16.005")) {
            assertThatThrownBy(() -> new SolicitudActualizarEmpresaDto(
                    1, "J-1", "Nombre", "0212", "Dir", "",
                    new BigDecimal(ivaInvalido), null, "Consumidor", "V-1",
                    24, true, "DEFAULT", "TERMICA_DIRECTA", "OPCION_B"))
                    .isInstanceOf(ExcepcionApi.class);
        }

        SolicitudActualizarTasaDto tasaKeyBlanca = new SolicitudActualizarTasaDto(new BigDecimal("40.00"), "   ");
        assertThat(tasaKeyBlanca.idempotencyKey()).isNull();
        SolicitudActualizarTasaDto tasaKey100 = new SolicitudActualizarTasaDto(new BigDecimal("40.00"), "k".repeat(100));
        assertThat(tasaKey100.idempotencyKey()).hasSize(100);

        assertThatThrownBy(() -> new SolicitudActualizarConfiguracionDto(null))
                .isInstanceOf(ExcepcionApi.class);
        Map<String, String> demasiadasClaves = new java.util.LinkedHashMap<>();
        for (int i = 0; i < 21; i++) {
            demasiadasClaves.put("clave_" + i, "v");
        }
        assertThatThrownBy(() -> new SolicitudActualizarConfiguracionDto(demasiadasClaves))
                .isInstanceOf(ExcepcionApi.class);
    }
}
