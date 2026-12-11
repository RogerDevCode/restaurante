# Contexto del proyecto — Restaurante 2026

> Documento de contexto para asistentes LLM y onboarding humano. Describe qué es el
> sistema, su arquitectura (legado Ant + multi-módulo Maven), cómo compilarlo/ejecutarlo,
> el estado real del repositorio y la deuda técnica conocida.
> Actualizado: **11/12/2026**. Reglas operativas: ver `AGENTS.md`.

---

## 1. Propósito

Aplicación para la gestión integral de un restaurante: salas y mesas, toma de pedidos
(incluyendo PWA móvil para mesoneros y pantallas de cocina/gerencia vía REST), platos,
categorías y **inventario de productos**, usuarios/roles, cobro multimoneda (USD/VES,
IGTF, Cashea y pagos mixtos), cierre de caja (Cierre Z), Libro de Ventas SENIAT,
dashboard gerencial, reportes PDF/HTML y facturación/comandas térmicas (tickets de
80 mm y ESC/POS). Persistencia en **MySQL 8.4**.

El cliente de escritorio es **Java Swing** y puede ejecutarse en dos modos:
- **Monolítico** (legado): Swing abre JDBC directamente contra MySQL.
- **Separado** (Fases 5–8): Swing consume la API HTTP del backend Javalin; el jar del
  cliente no incluye driver MySQL.

---

## 2. Stack técnico

- **Lenguaje / JDK:** Java 21 (Corretto 21), `release=21`.
- **UI:** Java Swing + **AbsoluteLayout** (`org.netbeans.lib.awtextra`) en la ventana
  principal. Look & Feel del sistema con overrides de `UIManager`.
- **Build:** doble vía — Apache **Ant** (`build.xml`, `nbproject/`) para el árbol legado
  `src/` y **Maven multi-módulo** (`pom.xml`, `./mvnw`).
- **Módulos Maven:**
  - `restaurante-shared`: DTOs de contrato y utilidades (p. ej. `LectorArchivoEnv`).
  - `restaurante-backend`: API **Javalin 7.3.0** + Jackson 2.23.0 + HikariCP 7.1.0 +
    MySQL Connector/J 9.7.0 + Logback; controladores HTTP, repositorios JDBC y el PWA
    (`src/main/resources/web/{pwa,cocina,gerencia}.html`, `service-worker.js`).
  - `restaurante-swing`: adaptadores HTTP (`AdaptadorCatalogoHttp`, `AdaptadorPedidosHttp`,
    `AdaptadorOperacionHttp`, `ClienteHttpBackend`); vía `build-helper` añade `../src`
    como fuente, por lo que compila también el código legado. Sin driver MySQL en runtime.
- **Persistencia:** JDBC directo, **sin ORM**, tanto en DAOs legacy como en repositorios
  del backend. Connector/J 8.0.31 en `librerias/` (Ant); 9.7.0 gestionado por Maven.
- **PDF / impresión:** iTextPDF 5.5.13.4 + PDFBox 2.0.37/FontBox (tickets y reportes) e
  impresión térmica ESC/POS vía TCP (`SpoolerCocinaTcp`).
- **Testing:** JUnit 4.13.2 + Hamcrest (Ant), JUnit 5 + Mockito + AssertJ + Vintage
  (Maven). Tests unitarios en `test/` y en `*/src/test/`; integración MySQL en
  `test/integracion/` y `restaurante-backend/src/test/.../*IT.java`; E2E virtuales en
  Xvfb `:99` contra Docker (`127.0.0.1:3307`).

---

## 3. Arquitectura por capas

### Árbol legado (`src/`) — flujo **Vista → Controlador → Servicio → DAO/Repositorio → MySQL**

- `restaurante/` — **entrypoint**. `Restaurante.main` verifica instancia única (ServerSocket
  49200), configura LAF y `UIManager`, ejecuta la migración de esquema
  (`MigradorEsquemaJdbc`, versión 23), lanza el backup diario en un hilo virtual y arma el
  árbol de dependencias (DI por constructor) antes de mostrar `FrmLogin` (o
  `FrmBootstrapInicial` en BD virgen). `SimularUsuario.java` y `ServicioSembradorDemo.java`
  son soporte de pruebas/demo.
- `Vista/` — UI Swing. `Sistema.java` (~14.172 líneas) es la ventana principal con un
  `JTabbedPane` y barra lateral de navegación: Salas, Mesas, Platos, Inventario,
  Finalizar Pedido, Historial, Empresa, Usuarios, Dashboard, Categorías. Incluye paneles y
  diálogos especializados (`PanelAtencionMesasSplit`, `DialogoInventario`,
  `DialogoCobroPedido`, `DialogoAnulacionAsistida`, `DialogoLibroVentas`,
  `DialogoReporteAnulados`, `DialogoGuiaCobro`, `DialogoAtajosTeclado`, `FrmLogin`,
  `FrmBootstrapInicial`, `ToastNotificacion`). Los `*SwingWorker.java` cargan datos de
  forma asíncrona. `Eventos.java` y `RefrescoVistas.java` implementan un bus Observer para
  refrescar vistas tras cambios en BD. `Tables.java`, `GestorAnchosTabla.java`,
  `RendererPlato.java` y `ManejadorErroresSwing.java` dan soporte a tablas y errores.
- `Controlador/` — controladores finos: `LoginControlador`, `PedidosControlador`,
  `PlatosControlador`, `SalasControlador`, `CategoriaControlador`, `FavoritoControlador`.
- `Servicio/` — lógica de negocio y casos de uso: `PedidoServicio`, `SalasServicio`,
  `PlatosServicio`, `CategoriaServicio`, `FavoritoServicio`, `AutenticacionServicio`,
  `CierreCajaServicio`, `ConsultaPedidosServicio`, `ConcurrenciaServicio`,
  `ConfiguracionServicio`, `ConfiguracionAccesosServicio`, `PoliticaAcceso`, `RolesSistema`,
  `ResultadoOperacion`, `CalculoMonetarioPedido`, `PlanPagosCobro`, `GestorBloqueoCobro`,
  `ServicioMesa`, `ServicioComandaCocina`, `ServicioBootstrapInicial`,
  `ServicioMesoneroNombre`, `ServicioRespaldoBaseDatos`, `ServicioLibroVentas`, más los
  generadores de PDF/Excel/HTML (`PedidoPdfServicio`, `GeneradorPdfPedido`,
  `GeneradorPdfCierre`, `ServicioImpresionTicket`, `GeneradorPdfLibroVentas`,
  `GeneradorExcelLibroVentas`, `GeneradorHtmlLibroVentas`,
  `GeneradorPdfReporteAnulados`, `GeneradorHtmlReporteAnulados`) y
  `GeneradorPdfReportesOperativos` (nuevo, sin commitear; ver §7).
- `Modelo/` — entidades (`Pedidos`, `DetallePedido`, `Platos`, `Salas`, `Categoria`,
  `Cliente`, `Mesonero`, `Usuario`, `Config`, `CierreCaja`, `PagoPedido`, `ComandaMarcha`,
  `MovimientoComanda`, `MovimientoSaldoPedido`, `AuditoriaPedido`, `EstadisticasDashboard`,
  `RegistroLibroVenta`, `FiltroLibroVentas`, `ResumenFiscalVentas`,
  `ResumenConciliacionPedido`, `TicketAnuladoReporte`, `FiltroReporteAnulados`) + **DAO**
  (`*Dao`) + **repositorios** (`*Repositorio`) + `Conexion`, `ConfigClaves`,
  `PaletaCategorias`, `PlatoIdentidadMapeos`, records y excepciones de dominio
  (`DataAccessException`, `ErrorAplicacionException`, `PedidoPendienteExistenteException`).
- `infraestructura/` — `ProveedorConexionJdbc` (pool ligero con proxy, timeouts
  `connect/socket`, TLS configurable, lectura de `.env`), `MigradorEsquemaJdbc`,
  `ControlMantenimientoBD`, `DiarioRecuperacionBD`, `PasswordHasher`, `ConfiguracionLogs`,
  `ArchivoLogDiario`, y subpaquetes:
  - `infraestructura/api/`: `ServidorRestTablets` (endpoints PWA de mesoneros, cocina y gerencia).
  - `infraestructura/impresion/`: `SpoolerCocinaTcp`, `GeneradorEscPosComanda`,
    `ProtocoloEscPosDleEot`, `CircuitBreakerImpresora`.
  - `infraestructura/red/`: `ServicioTunelSsh`.
  - `infraestructura/seguridad/`: `ServicioLedgerFiscal`, `ValidadorLicencia`,
    `VerificadorIntegridadLogs`.

### Árbol separado — flujo **Vista → Adaptador*Http → API Javalin → Repositorio JDBC → MySQL**

- Autenticación/sesiones de mesoneros, catálogo, pedidos/comandas/cobro/anulación/Cierre Z,
  operación (clientes, usuarios, roles, dashboard, Libro de Ventas, anulados, mesoneros,
  telemetría, KDS) y configuración ya tienen controlador y servicio en `restaurante-backend`.
- `restaurante-swing` contiene los adaptadores HTTP; las vistas `DialogoCobroPedido`,
  `DialogoAnulacionAsistida`, `DialogoLibroVentas`, `DialogoReporteAnulados` y la consulta
  de documentos operan contra la API (`GET /api/v1/pedidos/{id}/documento`, restringido a
  `CONSULTAR_HISTORIAL`), sin caer silenciosamente al DAO.
- Las impresoras físicas siguen en el cliente: el backend devuelve un payload firmado por
  los datos persistidos y Swing lo imprime localmente.
- `PoliticaAcceso` aplica las reglas por rol del usuario autenticado.

---

## 4. Dominio y base de datos

MySQL 8.4 en Docker (`docker-compose.yml`, contenedor `restaurante-db-1`), volumen
`restaurante_mysql_data`, con `BD.sql` como esquema base (dump MariaDB adaptado,
**29 tablas**). `actualizar_bd.sql` y `db/migrations/actualizar_bd.sql` (byte-idénticos,
verificados por `InstaladoresSeguridadTest`) contienen migraciones idempotentes hasta
**V24**; `MigradorEsquemaJdbc.VERSION_ESQUEMA = 24` y valida `CHECKSUM_MIGRACION_V24`.

Tablas en `BD.sql`: `config`, `pedidos`, `pedido_liquidaciones`,
`pedido_saldos_movimientos`, `auditoria_cambios_precio`, `pedido_pagos`, `clientes`,
`platos`, `salas`, `usuarios`, `login_intentos`, `detalle_pedidos`, `comandas_marchas`,
`comandas_marchas_detalle`, `configuracion_sistema`, `auditoria_pedidos`, `cierres_caja`,
`preferencias_tabla`, `mesoneros`, `categorias`, `plato_categoria`, `plato_favorito`,
`restaurante_control`, `schema_migrations`, `ledger_fiscal_ancla`, `ledger_fiscal`,
`inventario_movimientos`, `plato_grupo_variantes`, `plato_variante_opcion`.

Constraint relevante: `uq_pedidos_mesa_pendiente` — una mesa no puede tener dos pedidos
pendientes simultáneos.

### Inventario (V23)

Los platos inventariables tienen `controla_stock`, `stock_actual` y `stock_minimo`.
`inventario_movimientos` es el diario de movimientos (`ENTRADA`, `AJUSTE`,
`SALIDA_COMANDA`, `REVERSION_ANULACION`), con `CHECK chk_inv_mov_tipo`. La desventa de
stock ocurre al enviar la comanda y se revierte al anular; `PlatosServicio.normalizar`
conserva los tres campos (regresión corregida en `9d264ad`). El módulo Swing
`DialogoInventario` consulta el backend o el DAO local y dispone de entrada, ajuste y
movimientos por producto.

### Marchas parciales de cocina

`comandas_marchas` y `comandas_marchas_detalle` actúan como diario inmutable de lo enviado a
cocina. Al crear una cuenta, se guarda la marcha inicial si la salida está habilitada. Al
agregar productos, la siguiente marcha contiene solo el incremento de cantidad de cada
plato/comentario que aún no se ha enviado; precio e impuestos no disparan una preparación
nueva. Reducir una cantidad o cambiar una nota de preparación produce movimientos
`RETIRAR` y `PREPARAR` en un comprobante de ajuste. Si el operador desactiva la impresión,
los cambios se guardan y se acumulan para la siguiente marcha emitida. Los pedidos
pendientes existentes reciben una marcha `BASE_LEGADA` no imprimible, para impedir que se
reenvíe su detalle completo tras actualizar la aplicación. Los flujos Swing imprimen el
snapshot transaccional de la marcha devuelta por `PedidosDao`; no reconstruyen la comanda
desde los detalles acumulados.

### Anulaciones

① ítem/comanda (cocina, sin impacto monetario); ② fuga/cuenta no pagada (sin pagos, sin
caja); ③ factura cobrada (contra-asiento en `pedido_saldos_movimientos` y reversión en caja
para cuadrar el Cierre Z inmutable).

---

## 5. Build y ejecución

```bash
#Cliente Swing legado (Ant)
ant -q compile jar && cp -f dist/Restaurante.jar Restaurante_Ejecutable/Restaurante.jar

# Suite Maven (3 módulos)
./mvnw test

# Paquete ejecutable completo (3 jars + zips)
./generar_restaurante_ejecutable.sh

# Modo monolítico
cd Restaurante_Ejecutable && DISPLAY=:0.0 java -jar Restaurante.jar

# Modo separado (dos procesos)
./iniciar_backend.sh     # API Javalin en API_HOST:API_PORT (8080)
./iniciar_cliente.sh     # Swing apuntando a RESTAURANTE_API_URL
```

Flujo de arranque del cliente: proceso único → LAF → migración de esquema → backup diario →
`FrmLogin` → al autenticar se construye `Sistema`. Credenciales demo: **admin / admin**.
Modos CLI sin GUI: `--migrate-db`, `--respaldar [dir]`, `--verificar-respaldo <sql>`,
`--restaurar-respaldo <sql>`.

Pruebas: `ant test` (unitarias Ant, usan la BD del `.env`), `./mvnw test`,
`ant integration-test` (MySQL efímero `restaurante_test` en 3307), `./e2e_virtual.sh`,
`./e2e_dia_completo_virtual.sh`, `./e2e_fase6_remota_virtual.sh` (backend separado). Todo
Compose efímero se levanta con proyecto explícito (`-p <proyecto>`).

Scripts de apoyo: `inicio_fresco.sh` (destructivo; backup → vacía 25 tablas → siembra),
`limpiar_para_comenzar_hoy.sh`, `eliminar_ventas_y_tickets.sh`, `generar_bd_test.sh`,
`cargar_bd_test.sh`, `inicializar_bd_test.sh`, `verificar_bd_test.sh`,
`empaquetar_produccion.sh`, drills de respaldo/restauración/autoreparación/corte.

---

## 6. Configuración

`.env` en la raíz y en `Restaurante_Ejecutable/`; plantilla rastreada: `.env.example`:

```
MYSQL_HOST=127.0.0.1
MYSQL_PORT=3306
MYSQL_DATABASE=restaurante
MYSQL_USER=restaurante_app
MYSQL_PASSWORD=...

API_HOST=0.0.0.0
API_PORT=8080
RESTAURANTE_API_URL=http://127.0.0.1:8080
AUTH_TOKEN_SECRET=...
BACKUP_HMAC_KEY=...

PDF_FORMATO=80MM
IMPRESORA_TICKETS=DEFAULT
ACCION_IMPRESION=IMPRIMIR
IMPRESORA_COCINA_IP=
IMPRESORA_COCINA_PUERTO=9100
```

`ProveedorConexionJdbc` / `LectorArchivoEnv` resuelven cada clave por prioridad:
**system property → variable de entorno → `.env`** (con fallback a `../.env`). Aceptan
alias (`DB_NAME`, `DB_USER`, `DB_PASSWORD`/`DB_PASS`, `DB_HOST`, `DB_URL`) y opciones de
pool/timeouts/TLS. `PDF_FACTURAS_DIR` permite cambiar el directorio de salida de PDFs
(por defecto `~/Restaurante/facturas`).

---

## 7. Estado del repositorio

- Rama: `main`, último commit **`6628da9` (11/12/2026)** — *fix(pedidos,e2e,demo): route
  listarPedidos via HTTP, enforce strict no-MySQL-driver in remote E2E, seed demo stock items*.
- Trabajo consolidado en `main` (09–11/12/2026):
  - **Inventario V23**: DTOs Shared (`ItemInventarioDto`, `MovimientoInventarioDto`,
    `SolicitudMovimientoInventarioDto`), repositorio/controlador/endpoints en Backend,
    UI `DialogoInventario` y regresión `InventarioE2EVirtual`.
  - Migración a HTTP de catálogo, mesoneros y `listarPedidos`; E2E remoto con fallo rápido
    si el cliente incluye `com/mysql/`.
  - PWA con pantallas de cocina y gerencia; barra de migas, logo cuadrado, avisos en banda;
    instalador 1-clic con pre-flight, modo demo/Producción virgen, lanzador offline
    `instalacion_completa_un_clic_vzla.bat` (en `Restaurante_Ejecutable/`) y `--ligero` en
    `empaquetar_produccion.sh`.
  - Sincronización de `inicio_fresco.sh`, `limpiar_para_comenzar_hoy.sql` y
    `eliminar_ventas_y_tickets.sql` con las tablas V23; validación de
    `CHECKSUM_MIGRACION_V23`.
- **Trabajo sin commitear en el momento de esta actualización** (11/12/2026):
  - `src/Vista/DialogoInventario.java`: botones **+ Nuevo producto**, **Habilitar del
    catálogo**, **Sugerir por defecto** y **Exportar PDF**; creación de platos
    inventariables habilitando `controla_stock`, selector multi-selección para activar
    stock en platos existentes, paquete base de 4 productos si el catálogo está vacío.
  - `src/Servicio/GeneradorPdfReportesOperativos.java` (nuevo): PDFs de inventario,
    catálogo de platos e informe del dashboard (KPIs y tablas con iText).
  - `src/Vista/Sistema.java`: botones "Informe PDF" en Dashboard y "Exportar PDF" en
    administración de platos, más el paso de controladores/tasa al diálogo de inventario.
  - `?? cocina_preview.png` (captura sin trackear; **no commitear**).
  - Verificación parcial en esta sesión: `ant -q compile` → `BUILD SUCCESSFUL` (11/12/2026);
    **no se ejecutaron** `./mvnw test`, `ant integration-test` ni E2E. Por tanto el trabajo
    está en curso y no debe darse por cerrado hasta completar los gates (incluida la
    auditoría de sincronización BD↔Java si se toca esquema/SQL).

---

## 8. Trabajo reciente en UI (`Sistema.java`)

- Ventana maximizada y responsiva (`configurarVentanaResponsiva` / `reacomodarComponentes`).
- Cada pestaña envuelta en `JScrollPane` con vista `PanelScrollable` (`implements
  Scrollable`): rellena el viewport cuando hay espacio y muestra scroll H/V cuando el
  contenido es mayor.
- Todas las tablas con columnas redimensionables y scroll H/V; columnas ID ocultas en
  vistas de usuario.
- Texto de la barra lateral centrado (`centrarTextoBarraLateral`) y helper `iconoBarra`
  que escala iconos del menú a 32×32.
- Barra superior de pestañas sustituida por **barra de migas** y resaltado del botón activo
  de la barra lateral; logo superior izquierdo cuadrado 130×130.
- Bus `RefrescoVistas` para refrescar vistas tras escrituras exitosas en BD; se evitan
  consultas duplicadas al refrescar pestañas y se difiere el refresco con `invokeLater`.
- Salida de tickets en E2E con `ACCION_IMPRESION=IMPRIMIR` y `lp` falso; `VISOR` bloquea
  al Robot.

---

## 9. Deuda técnica / notas conocidas

- `Sistema.java` es un archivo monolítico (~14.172 líneas) con edición manual fuera de
  `Sistema.form`: candidato a refactor incremental por pestañas. No regenerar desde Matisse.
- **Documentación rezagada** (no se tomaron como fuente para esta actualización):
  `docs/contexto-llm-restaurante.md` (01/11/2026; describe `VERSION_ESQUEMA = 17`,
  `Sistema.java` de 7.159 líneas y solo modo monolítico); `bitacora-contexto-produccion.md`
  (último snapshot 11/11/2026); `docs/plan_separacion_backend_frontend.html` (llega hasta
  la Fase 8, no registra inventario V23 ni la migración HTTP posterior).
- Los PDFs operativos nuevos (inventario/catálogo/dashboard) carecen aún de tests
  específicos y de verificación E2E; el generador nuevo escribe en `~/Restaurante/facturas`
  o en `PDF_FACTURAS_DIR`.
- Planes y referencias vigentes en `plans/`: `adecuacion-seniat.md`,
  `plan_arquitectura_empresarial_tablets_seguridad_restaurante.md`,
  `integracion-cashea.html`, `guia-dueno-cashea.html`, `qa.md`.

---

## 10. Convenciones

- Código y nombres en **español**; paquetes con mayúscula inicial (`Vista`, `Modelo`,
  `Servicio`, `Controlador`, `infraestructura`).
- Política monetaria: **2 decimales** de punta a punta (`DECIMAL(*,2)`), aritmética
  intermedia con mayor precisión y redondeo único `HALF_UP` al límite de línea/pedido.
- Programación defensiva: los constructores validan dependencias nulas y lanzan
  `ErrorAplicacionException` (DI por constructor desde `Restaurante.main` /
  `RestauranteBackendMain`).
- Cargas de datos desde la UI mediante `SwingWorker` / `ConcurrenciaServicio.ejecutarAsync`
  para no bloquear el EDT.
- El logging de la aplicación se escribe en un archivo diario (`ArchivoLogDiario` /
  `ConfiguracionLogs`).

### Ciclo de vida de PDFs

Los tickets/facturas y sus versiones de reimpresión se conservan en `facturas/<AAAA-MM>`
para consulta y auditoría; no se consideran temporales y no deben purgarse de forma
automática. Los nuevos reportes operativos (inventario, catálogo, dashboard) se escriben
en el directorio resuelto por `LectorArchivoEnv` (`PDF_FACTURAS_DIR` o
`~/Restaurante/facturas`). Los E2E que generan datos o archivos operativos deben usar
`e2e_dia_completo_virtual.sh`, que elimina su `E2E_WORKDIR`, contenedor y volumen
desechables al terminar.
