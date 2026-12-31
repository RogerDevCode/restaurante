package Modelo;

import com.restaurante.shared.config.CatalogoConfiguracionOperativa;

/**
 * Constantes con los nombres de claves estándar para la tabla clave-valor `configuracion_sistema`.
 * Las claves operativas compartidas delegan en {@link CatalogoConfiguracionOperativa}.
 */
public final class ConfigClaves {

    private ConfigClaves() {
    }

    public static final String TASA_DOLAR = CatalogoConfiguracionOperativa.TASA_DOLAR;
    public static final String TASA_DOLAR_SECUNDARIA = CatalogoConfiguracionOperativa.TASA_DOLAR_SECUNDARIA;
    public static final String TASA_DOLAR_PRINCIPAL_RESPALDO = CatalogoConfiguracionOperativa.TASA_DOLAR_PRINCIPAL_RESPALDO;
    public static final String TASA_DOLAR_MODO_ACTIVO = CatalogoConfiguracionOperativa.TASA_DOLAR_MODO_ACTIVO;
    public static final String TASA_DOLAR_T2_FECHA = CatalogoConfiguracionOperativa.TASA_DOLAR_T2_FECHA;
    public static final String IVA_PORCENTAJE = CatalogoConfiguracionOperativa.IVA_PORCENTAJE;
    public static final String IMPRESORA_TICKETS = CatalogoConfiguracionOperativa.IMPRESORA_TICKETS;
    public static final String MODO_SALIDA_TICKETS = CatalogoConfiguracionOperativa.MODO_SALIDA_TICKETS;
    public static final String IMPRIMIR_LOGO_TICKET = CatalogoConfiguracionOperativa.IMPRIMIR_LOGO_TICKET;
    public static final String CLIENTE_DEFAULT_NOMBRE = CatalogoConfiguracionOperativa.CLIENTE_DEFAULT_NOMBRE;
    public static final String CLIENTE_DEFAULT_DOCUMENTO = CatalogoConfiguracionOperativa.CLIENTE_DEFAULT_DOCUMENTO;
    public static final String MESES_RETENCION_PEDIDOS = CatalogoConfiguracionOperativa.MESES_RETENCION_PEDIDOS;
    public static final String MODO_ATENCION = CatalogoConfiguracionOperativa.MODO_ATENCION;
    public static final String MODO_COBRO = CatalogoConfiguracionOperativa.MODO_COBRO;
    public static final String FILTRO_RAPIDO_PLATOS = CatalogoConfiguracionOperativa.FILTRO_RAPIDO_PLATOS;
    public static final String IMPRIMIR_COMANDA_COCINA = CatalogoConfiguracionOperativa.IMPRIMIR_COMANDA_COCINA;
    public static final String IMPRIMIR_COMANDA_LOCAL = CatalogoConfiguracionOperativa.IMPRIMIR_COMANDA_LOCAL;
    public static final String IMPRESORA_COCINA_IP = CatalogoConfiguracionOperativa.IMPRESORA_COCINA_IP;
    public static final String IMPRESORA_COCINA_PUERTO = CatalogoConfiguracionOperativa.IMPRESORA_COCINA_PUERTO;
    public static final String IMPRESORA_COCINA_FAILOVER = "impresora_cocina_failover";
    public static final String IMPRESORA_COCINA_BUZZER = "impresora_cocina_buzzer";
    public static final String PANTALLA_COCINA_HABILITADA = CatalogoConfiguracionOperativa.PANTALLA_COCINA_HABILITADA;
    public static final String INDICACIONES_COCINA = CatalogoConfiguracionOperativa.INDICACIONES_COCINA;
    public static final String MESA_ESTADO_POR_LIMPIAR = CatalogoConfiguracionOperativa.MESA_ESTADO_POR_LIMPIAR;
    public static final String MESA_ALERTA_ESPERA_MIN = CatalogoConfiguracionOperativa.MESA_ALERTA_ESPERA_MIN;
    public static final String MESA_ALERTA_CUENTA_MIN = CatalogoConfiguracionOperativa.MESA_ALERTA_CUENTA_MIN;
    public static final String PANTALLA_COCINA_TOKEN = "pantalla_cocina_token";
    public static final String PANTALLA_COCINA_PIN = "pantalla_cocina_pin";
    public static final String TUNEL_SSH_HABILITADO = "tunel_ssh_habilitado";
    public static final String TUNEL_SSH_HOST = "tunel_ssh_host";
    public static final String TUNEL_SSH_PUERTO = "tunel_ssh_puerto";
    public static final String TUNEL_SSH_USUARIO = "tunel_ssh_usuario";
    public static final String TUNEL_SSH_CLAVE_PRIVADA = "tunel_ssh_clave_privada";
    public static final String TUNEL_SSH_PUERTO_REMOTO = "tunel_ssh_puerto_remoto";
    public static final String TUNEL_SSH_TOKEN_ADMIN = "tunel_ssh_token_admin";
    public static final String BROMA_INICIO_CONTEO = "broma_inicio_conteo";

    // Facturación Digital SENIAT — Providencia SNAT/2026/00093
    public static final String FISCAL_PROVEEDOR_URL = "fiscal_proveedor_url";
    public static final String FISCAL_PROVEEDOR_TOKEN = "fiscal_proveedor_token";
    public static final String FISCAL_MODO_TRANSMISION = "fiscal_modo_transmision";
    public static final String FISCAL_RIF_CONTRIBUYENTE = "fiscal_rif_contribuyente";
    public static final String FISCAL_PROVEEDOR_NOMBRE = "fiscal_proveedor_nombre";
    public static final String FISCAL_TIMEOUT_MS = "fiscal_timeout_ms";
    public static final String FISCAL_ES_CONTRIBUYENTE_ESPECIAL = "fiscal_es_contribuyente_especial";
    public static final String FISCAL_ALICUOTA_IGTF = "fiscal_alicuota_igtf";
    public static final String FISCAL_DAEMON_INTERVALO_S = "fiscal_daemon_intervalo_s";
    public static final String FISCAL_CONTINGENCIA_TALONARIO_DESDE = "fiscal_contingencia_talonario_desde";
    public static final String FISCAL_CONTINGENCIA_TALONARIO_HASTA = "fiscal_contingencia_talonario_hasta";
    public static final String FISCAL_CONTINGENCIA_TALONARIO_ACTUAL = "fiscal_contingencia_talonario_actual";
    public static final String FISCAL_CONTINGENCIA_AUTORIZACION_SENIAT = "fiscal_contingencia_autorizacion_seniat";
    public static final String FISCAL_MODO_MOCK = "fiscal_modo_mock";
}
