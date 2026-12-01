# Contexto del proyecto — Restaurante 2026

Documento de contexto para asistentes LLM y onboarding humano. Describe qué es el
sistema, su arquitectura, cómo compilarlo/ejecutarlo, el estado del repositorio y la
deuda técnica conocida.

---

## 1. Propósito

Aplicación de escritorio **Java Swing** para la gestión integral de un restaurante:
salas y mesas, toma de pedidos (incluyendo PWA móvil para mesoneros vía REST), platos y
categorías, usuarios/roles, cobro multimoneda (USD/VES, IGTF, Cashea y pagos mixtos),
cierre de caja (Cierre Z), Libro de Ventas SENIAT, dashboard de estadísticas y
facturación/comandas térmicas (tickets de 80 mm y ESC/POS). Persistencia en **MySQL 8.4**.

---

## 2. Stack técnico

- **Lenguaje / JDK:** Java 21 (Corretto 21). Compilado con `source/target = 21`
  y `javac.compilerargs=-proc:none`.
- **UI:** Java Swing + **AbsoluteLayout** (`org.netbeans.lib.awtextra`) para el layout de
  la ventana principal. Look & Feel del sistema (`UIManager.getSystemLookAndFeelClassName()`),
  con overrides de `UIManager` para diálogos e inputs.
- **Persistencia:** JDBC directo, **sin ORM**, con MySQL Connector/J 8.0.31.
- **PDF / impresión:** iTextPDF 5.5.13.4 + PDFBox/FontBox 2.0.31 (tickets y reportes) e
  impresión térmica ESC/POS vía TCP (`SpoolerCocinaTcp`).
- **Build:** Apache **Ant** (`build.xml`, `nbproject/`).
- **Testing:** JUnit 4.13.2 + Hamcrest 1.3. Tests unitarios en `test/`, integración MySQL
  en `test/integracion/` y E2E virtuales en Xvfb `:99` contra Docker (`127.0.0.1:3307`).

Dependencias en `librerias/` y empaquetadas en `dist/lib/`:
`AbsoluteLayout.jar`, `itextpdf-5.5.13.4.jar`, `mysql-connector-j-8.0.31.jar`,
`pdfbox-2.0.31.jar`, `fontbox-2.0.31.jar`, `commons-logging-1.2.jar`,
`junit-4.13.2.jar`, `hamcrest-core-1.3.jar`.

---

## 3. Arquitectura por capas

Paquetes bajo `src/`, con el flujo **Vista → Controlador → Servicio → DAO/Repositorio → MySQL**:

- `restaurante/` — **entrypoint**. `Restaurante.main` verifica instancia única (ServerSocket
  49200), configura LAF y `UIManager`, ejecuta la migración de esquema
  (`MigradorEsquemaJdbc`), lanza el backup diario en un hilo virtual y arma el árbol de
  dependencias (DI por constructor) antes de mostrar `FrmLogin` (o `FrmBootstrapInicial` en
  BD virgen). `SimularUsuario.java` es soporte de pruebas.
- `Vista/` — UI Swing. `Sistema.java` (~14.172 líneas) es la ventana principal con un
  `JTabbedPane` (Salas, Mesas, Platos, Finalizar Pedido, Historial, Empresa, Usuarios,
  Dashboard, Categorías). Incluye paneles y diálogos especializados (`PanelAtencionMesasSplit`,
  `DialogoCobroPedido`, `DialogoAnulacionAsistida`, `DialogoLibroVentas`,
  `DialogoReporteAnulados`, `DialogoGuiaCobro`, `DialogoAtajosTeclado`, `FrmLogin`,
  `FrmBootstrapInicial`, `ToastNotificacion`). Los `*SwingWorker.java` cargan datos de forma
  asíncrona. `Eventos.java` y `RefrescoVistas.java` implementan un bus Observer para refrescar
  vistas tras cambios en BD. `Tables.java`, `GestorAnchosTabla.java`, `RendererPlato.java` y
  `ManejadorErroresSwing.java` dan soporte a tablas y errores.
- `Controlador/` — controladores finos que delegan en servicios: `LoginControlador`,
  `PedidosControlador`, `PlatosControlador`, `SalasControlador`, `CategoriaControlador`,
  `FavoritoControlador`.
- `Servicio/` — lógica de negocio y casos de uso: `PedidoServicio`, `SalasServicio`,
  `PlatosServicio`, `CategoriaServicio`, `FavoritoServicio`, `AutenticacionServicio`,
  `CierreCajaServicio`, `ConsultaPedidosServicio`, `ConcurrenciaServicio`,
  `ConfiguracionServicio`, `ConfiguracionAccesosServicio`, `PoliticaAcceso`, `RolesSistema`,
  `ResultadoOperacion`, `CalculoMonetarioPedido`, `PlanPagosCobro`, `GestorBloqueoCobro`,
  `ServicioMesa`, `ServicioComandaCocina`, `ServicioBootstrapInicial`, `ServicioMesoneroNombre`,
  `ServicioRespaldoBaseDatos`, `ServicioLibroVentas`, generadores de reportes/PDF
  (`PedidoPdfServicio`, `GeneradorPdfPedido`, `GeneradorPdfCierre`, `ServicioImpresionTicket`,
  `GeneradorPdfLibroVentas`, `GeneradorExcelLibroVentas`, `GeneradorHtmlLibroVentas`,
  `GeneradorPdfReporteAnulados`, `GeneradorHtmlReporteAnulados`).
- `Modelo/` — entidades (`Pedidos`, `DetallePedido`, `Platos`, `Salas`, `Categoria`, `Cliente`,
  `Mesonero`, `Usuario`, `Config`, `CierreCaja`, `PagoPedido`, `ComandaMarcha`,
  `MovimientoComanda`, `MovimientoSaldoPedido`, `AuditoriaPedido`, `EstadisticasDashboard`,
  `RegistroLibroVenta`, `FiltroLibroVentas`, `ResumenFiscalVentas`, `ResumenConciliacionPedido`,
  `TicketAnuladoReporte`, `FiltroReporteAnulados`) + **DAO** (`*Dao`) + **repositorios**
  (`*Repositorio`) + `Conexion`, `ConfigClaves`, `PaletaCategorias`, `PlatoIdentidadMapeos`,
  records (`CalculoFiscalRecord`, `CotizacionMonedaRecord`, `IgtfRecord`,
  `ResultadoActualizacionPrecios`, `ResultadoPedidoComanda`) y excepciones de dominio
  (`DataAccessException`, `ErrorAplicacionException`, `PedidoPendienteExistenteException`).
- `infraestructura/` — `ProveedorConexionJdbc` (pool ligero con proxy, timeouts
  `connect/socket`, TLS configurable, lectura de `.env`), `MigradorEsquemaJdbc`,
  `ControlMantenimientoBD`, `DiarioRecuperacionBD`, `PasswordHasher`, `ConfiguracionLogs`,
  `ArchivoLogDiario`, y subpaquetes:
  - `infraestructura/api/`: `ServidorRestTablets`, `GestorTokensApi` (endpoints para PWA móvil de mesoneros).
  - `infraestructura/impresion/`: `SpoolerCocinaTcp`, `GeneradorEscPosComanda`, `ProtocoloEscPosDleEot`, `CircuitBreakerImpresora`.
  - `infraestructura/red/`: `ServicioTunelSsh`.
  - `infraestructura/seguridad/`: `ServicioLedgerFiscal`, `ValidadorLicencia`, `VerificadorIntegridadLogs`.

`PoliticaAcceso` aplica las reglas por rol del usuario autenticado.

---

## 4. Dominio y base de datos

MySQL 8.4 en Docker (`docker-compose.yml`, contenedor `restaurante-db-1`), volumen
`restaurante_mysql_data`, con `BD.sql` como esquema base. `actualizar_bd.sql` y
`db/migrations/actualizar_bd.sql` (que deben mantenerse byte-idénticos) contienen migraciones
idempotentes.

Tablas en `BD.sql` (26): `config`, `pedidos`, `pedido_liquidaciones`,
`pedido_saldos_movimientos`, `auditoria_cambios_precio`, `pedido_pagos`, `clientes`, `platos`,
`salas`, `usuarios`, `login_intentos`, `detalle_pedidos`, `comandas_marchas`,
`comandas_marchas_detalle`, `configuracion_sistema`, `auditoria_pedidos`, `cierres_caja`,
`preferencias_tabla`, `mesoneros`, `categorias`, `plato_categoria`, `plato_favorito`,
`restaurante_control`, `schema_migrations`, `ledger_fiscal_ancla`, `ledger_fiscal`.

Constraint relevante: `uq_pedidos_mesa_pendiente` — una mesa no puede tener dos pedidos
pendientes simultáneos.

### Marchas parciales de cocina

`comandas_marchas` y `comandas_marchas_detalle` actúan como diario inmutable de lo enviado a
cocina. Al crear una cuenta, se guarda la marcha inicial si la salida está habilitada. Al
agregar productos, la siguiente marcha contiene solo el incremento de cantidad de cada
plato/comentario que aún no se ha enviado; precio e impuestos no disparan una preparación nueva.
Reducir una cantidad o cambiar una nota de preparación produce movimientos `RETIRAR` y
`PREPARAR` en un comprobante de ajuste. Si el operador desactiva la impresión, los cambios se
guardan y se acumulan para la siguiente marcha emitida. Los pedidos pendientes existentes
reciben una marcha `BASE_LEGADA` no imprimible, para impedir que se reenvíe su detalle
completo tras actualizar la aplicación. Los flujos Swing imprimen el snapshot transaccional
de la marcha devuelta por `PedidosDao`; no reconstruyen la comanda desde los detalles
acumulados.

---

## 5. Build y ejecución

```bash
# Compilar y empaquetar (genera dist/Restaurante.jar y dist/lib/)
ant -q compile jar && cp -f dist/Restaurante.jar Restaurante_Ejecutable/Restaurante.jar

# Ejecutar (entorno gráfico)
cd Restaurante_Ejecutable && DISPLAY=:0.0 java -jar Restaurante.jar
```

Flujo de arranque: único proceso → LAF → migración de esquema → backup diario →
`FrmLogin` → al autenticar se construye `Sistema`. Credenciales demo del login:
**admin / admin**. Modos CLI sin GUI: `--migrate-db`, `--respaldar [dir]`,
`--verificar-respaldo <sql>`, `--restaurar-respaldo <sql>`.

Scripts de apoyo: `iniciar_restaurante.sh`, `empaquetar_produccion.sh`,
`generar_restaurante_ejecutable.sh`, `e2e_virtual.sh`, `e2e_bootstrap_virtual.sh`,
`e2e_dia_completo_virtual.sh`.

Tests de integración: `ant integration-test` (levanta `docker-compose.integration.yml` en
`127.0.0.1:3307` con usuario `restaurante_test_app`; aborta si la URL/credenciales no son
las fijas de `restaurante_test`).

---

## 6. Configuración

`.env` (presente en la raíz y en `Restaurante_Ejecutable/`):

```
MYSQL_DATABASE=restaurante
MYSQL_USER=admin
MYSQL_PASSWORD=admin
MYSQL_ROOT_PASSWORD=admin
MYSQL_HOST=127.0.0.1
MYSQL_PORT=3306

PDF_FORMATO=80MM
IMPRESORA_TICKETS=XP-80T
ACCION_IMPRESION=IMPRIMIR
```

`ProveedorConexionJdbc` resuelve cada clave por prioridad: **system property → variable de
entorno → `.env`** (con fallback a `../.env`). Acepta alias de variables (`DB_NAME`,
`DB_USER`, `DB_PASSWORD`/`DB_PASS`, `DB_HOST`, `DB_URL`) y opciones de pool/timeouts
(`DB_POOL_ENABLED`, `DB_POOL_MAX_SIZE`, `DB_CONNECT_TIMEOUT_MS`, `DB_SOCKET_TIMEOUT_MS`,
`DB_SSL`/`MYSQL_SSL`).

---

## 7. Estado del repositorio

- Rama: `main` (último commit: `bdb6f9d` — *Add CASHEA as payment method and certify release*).
- Trabajo reciente consolidado en `main`:
  - Método de pago **CASHEA** y certificación de release.
  - **PWA móvil para mesoneros** (`ServidorRestTablets`, endpoints de pre-cuenta y detalle,
    gestión de tokens y suite adversarial).
  - **Libro de Ventas SENIAT** (consulta y exportación PDF/Excel/HTML) y reportes de
    tickets anulados.
  - Corrección del flujo **"Agregar Productos"**: se desacopló `vaciarCarritoVisual()` de
    `LimpiarTableMenu()` (commit `9da3acd`, con test de regresión
    `test/Vista/EdicionPedidoPendienteTest.java`).
- **Archivos sin trackear actuales:** `docs/presentacion_comercial_mipymes_anexo_seniat.html`,
  `plans/guia-dueno-cashea.html`, `plans/integracion-cashea.html`.

---

## 8. Trabajo reciente en UI (`Sistema.java`)

- Ventana **maximizada y responsiva** (`configurarVentanaResponsiva` / `reacomodarComponentes`,
  constantes `ANCHO_BARRA_LATERAL=150`, `ALTO_CABECERA=90`).
- Cada pestaña envuelta en un `JScrollPane` cuya vista es `PanelScrollable`
  (`implements Scrollable`): rellena el viewport cuando hay espacio y muestra scroll H/V
  cuando el contenido es mayor.
- **Todas las tablas** con columnas redimensionables y scroll H/V
  (`configurarTablaIndividual` / `configurarTodasLasTablas`), y columnas ID ocultas en vistas
  de usuario.
- **Texto de la barra lateral centrado** (`centrarTextoBarraLateral`) y helper
  `iconoBarra` que escala iconos del menú a 32×32.
- Bus `RefrescoVistas` para refrescar vistas tras escrituras exitosas en BD.

---

## 9. Deuda técnica / notas conocidas

- `Sistema.java` es un archivo monolítico (~14.172 líneas) con edición manual fuera de
  `Sistema.form`: candidato a refactor incremental por pestañas.
- Documentos de planificación y referencia vigentes en `plans/`:
  - `plans/adecuacion-seniat.md` (adecuación tributaria SENIAT 2026/2027)
  - `plans/plan_arquitectura_empresarial_tablets_seguridad_restaurante.md` (arquitectura móvil/seguridad v2.0)
  - `plans/integracion-cashea.html` y `plans/guia-dueno-cashea.html`
  - `plans/qa.md`

---

## 10. Convenciones

- Código y nombres en **español**; paquetes con mayúscula inicial
  (`Vista`, `Modelo`, `Servicio`, `Controlador`, `infraestructura`).
- Política monetaria: **2 decimales** de punta a punta (`DECIMAL(*,2)`), aritmética
  intermedia con mayor precisión y redondeo único `HALF_UP` al límite de línea/pedido.
- Programación defensiva: los constructores validan dependencias nulas y lanzan
  `ErrorAplicacionException` (DI por constructor desde `Restaurante.main`).
- Cargas de datos desde la UI mediante `SwingWorker` para no bloquear el EDT.
- El logging de la aplicación se escribe en un archivo diario (`ArchivoLogDiario` /
  `ConfiguracionLogs`).

### Ciclo de vida de PDFs

Los tickets/facturas y sus versiones de reimpresión se conservan en `facturas/<AAAA-MM>` para
consulta y auditoría; no se consideran temporales y no deben purgarse de forma automática. Los
E2E que generan datos o archivos operativos deben usar `e2e_dia_completo_virtual.sh`, que
elimina su `E2E_WORKDIR`, contenedor y volumen desechables al terminar.
