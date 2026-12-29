# Mejoras Operativas de Salón y Mesas Unidas (0 a 7) — Plan de Implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans (modo nativo) o superpowers:subagent-driven-development para implementar este plan tarea por tarea. **Regla de velocidad acordada con el usuario:** TDD enfocado únicamente en los tests específicos de cada tarea y sus archivos directamente conectados (`./mvnw -pl <módulo> -am test -Dtest=...`), reservando la suite completa + `ant compile jar` + JaCoCo para el cierre final. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Implementar de punta a punta las 8 mejoras operativas de salón sobre la base de Unión Física de Mesas (Opción A pura) **sin modificar el esquema de base de datos (`VERSION_ESQUEMA = 27`)**:
- **F0:** Anexar mesa libre para grupos grandes.
- **F1:** Mostrar mesas anexas (`P-2 (+ P-5)`) en cabecera Swing, comandas de cocina y pre-cuenta.
- **F2:** Reflejar mesas unidas (y por limpiar / alias) en la PWA de mesoneros (`pwa.html`).
- **F3:** Dividir pre-cuenta / cobro en `N` partes iguales (`÷ N`).
- **F4:** Alias o nombre corto del grupo en la mesa (separado del cliente fiscal).
- **F5:** Aviso preventivo en `DialogoCambiarMesa` cuando la cuenta tiene mesas anexas.
- **F6:** Estado opcional *"Por limpiar"* tras cobrar (`FONDO_MESA_COBRADA`, desactivado por defecto).
- **F7:** Alertas visuales de rotación/espera en el mapa con persistencia de pre-cuenta entre PCs y PWA.

**Architecture:** Todo el estado operativo auxiliar vive en `configuracion_sistema(clave VARCHAR(80) PK, valor TEXT)` usando codecs deterministas en `restaurante-shared`, con paridad estricta entre monolito (`PedidosDao` / `MesasUnidasJdbcHelper`) y backend HTTP (`RepositorioPedidosJdbc` / `MesasUnidasBackendJdbc` / `RepositorioCatalogoJdbc`), respetando un orden global único de locks InnoDB (`salas ASC` → `pedidos ASC` → `configuracion_sistema clave ASC`) y reclamo atómico por `INSERT IGNORE` (nunca `SELECT ... FOR UPDATE` sobre claves inexistentes).

**Tech Stack:** Java 21, Swing, Javalin (backend HTTP), MySQL 8.4 InnoDB, iText (PDF 80 mm), ESC/POS TCP/CUPS, HTML/JS vanilla (`pwa.html`), JUnit 5 + AssertJ + Mockito + JaCoCo.

**Spec / Contexto base:** Continuación directa de la Opción A pura ya en `main` (`6c230c4`, `a3660c3`, `a06ab8e`) y auditoría RedTeam con **PAL `deepseek-reasoner`** (29/12/2026).

---

## Global Constraints

1. **Cero cambios DDL:** `VERSION_ESQUEMA = 27` intacto (0 tablas, 0 columnas, 0 índices, 0 ENUM nuevos; `BD.sql`, `actualizar_bd.sql` y `MigradorEsquemaJdbc.java` NO se tocan).
2. **Separación cliente Swing:** `restaurante-swing-2.0.0-SNAPSHOT.jar` debe mantener **0 referencias `com/mysql/`**.
3. **Cero impacto fiscal / contable:** ninguna de las 8 funciones altera `pedidos.total`, `iva_monto`, `igtf_total_*`, Libro de Ventas ni Cierre Z. `÷ N` mantiene **1 sola factura fiscal** con `N` filas en `pedido_pagos` (o línea no fiscal en pre-cuenta).
4. **Orden global de locks InnoDB (invariante obligatorio):**
   `salas(id ASC)` → `pedidos(id ASC)` → `configuracion_sistema(clave ASC)`. Nunca adquirir locks de `salas` o `pedidos` después de un lock de `configuracion_sistema`.
5. **Reclamo atómico sin gap-lock deadlock:** nunca hacer `SELECT ... FOR UPDATE` sobre una clave esperada ausente en `configuracion_sistema`; reclamar primero con `INSERT IGNORE INTO configuracion_sistema` (filas afectadas == 1 ⇒ mutex adquirido; == 0 ⇒ leer y validar/auto-reparar).
6. **Ciclo de vida acotado de claves KV:** toda clave por pedido (`pedido.mesas_unidas.<id>`, `pedido.alias.<id>`, `pedido.prefactura.<id>`) se elimina en la misma transacción de `cobrar`/`finalizar`, `anular`/`fuga` y `cortesía`, más purga defensiva en `limpiar_para_comenzar_hoy.sql`, `limpiar_total_desde_cero.sql` y limpieza de huérfanos.
7. **Seguridad de renderizado (alias):** allowlist estricta en escritura `^[\p{L}\p{N} .,'\-_+()/#]{0,40}$` (prohibido `<`, `>`, `&`, control `< 0x20`, CR/LF, ESC/GS) + escape por destino (`textContent`/`escapeHtml` en `pwa.html`, `escapeHtml` en Swing, transliteración ASCII/CP850 sin bytes `< 0x20` en ESC/POS).
8. **UI Swing sin regresiones a 150 %:** cualquier cambio en tarjetas, leyendas o diálogos debe pasar `SolapesUiSplitTest` y `SolapesUiMatrizTest` (`1024/1366/2732 × 150%/100%`). Tests UI/E2E siempre en `DISPLAY=:99` (nunca `:0.0`); ITs siempre en MySQL efímero 3307 con `down --volumes`.
9. **TDD enfocado por tarea:** correr únicamente los tests específicos de cada tarea + sus conectados durante el desarrollo; suite completa + JaCoCo + `ant compile jar` solo al cerrar.

---

## Auditoría RedTeam (PAL `deepseek-reasoner`) — Hallazgos Incorporados

| ID | Severidad | Hallazgo detectado por RedTeam | Mitigación incorporada en el plan |
|---|---|---|---|
| **C1** | Crítico | `SELECT ... FOR UPDATE` de 0 filas en `pedidos` o claves ausentes en `configuracion_sistema` crea gap-locks InnoDB y deadlocks (SQLState 40001) al correr `anexar-mesa` y `registrarComanda` en paralelo. | **Task 0 + Task 1:** `anexarMesaLibre` bloquea `salas(id ASC) FOR UPDATE` (mismo mutex que `registrarComanda`), verifica `pedidos`, y reclama `mesa.unida.<s2>.<m2>` mediante `INSERT IGNORE` (atomicidad sobre la PK). |
| **C2** | Crítico | Orden de locks divergente entre `registrarComanda` (`salas→pedidos→config`) y `cambiarMesa`/`anexar`. | **Task 0:** helper único `bloquearClavesConfigOrdenadas(con, SortedSet<String>)` y regla estricta `salas(id ASC) → pedidos(id ASC) → configuracion_sistema(clave ASC)`. |
| **C3** | Crítico | Crecimiento sin límite en `configuracion_sistema` + `ConfiguracionSistemaDao.java:149,169` hacían `SELECT clave, valor FROM configuracion_sistema` completo. | **Task 0:** borrado transaccional al cerrar pedido + `purgarClavesOperativasHuerfanas` + excluir prefijos internos (`mesa.unida.`, `pedido.`, `mesa.por_limpiar.`, `lock.cobro.`) en listados generales de `ConfiguracionSistemaDao`. |
| **C4** | Crítico | Semántica indefinida en `dividirCuenta` cuando el principal tiene mesas anexas; colisión potencial `anexar` vs `unirMesas`. | **Task 1:** `anexarMesaLibre` y `unirMesas(mantenerOcupada=true)` comparten exactamente el mismo modelo (`mesa.unida.*` + `pedido.mesas_unidas.*`); en `dividirCuenta`, **la cuenta original conserva las mesas anexas** (el grupo sigue ahí). |
| **C5** | Crítico | Inyección ESC/POS (`\u001b\u0070...` abre gaveta de efectivo), XSS en `pwa.html` (`innerHTML`), e inyección `<html>` en `JLabel` vía `pedido.alias`. | **Task 5:** `AliasMesaSanitizador` en `restaurante-shared` (allowlist + máx 40 chars + `transliterarEscPos()` que elimina `< 0x20` y normaliza acentos), `escapeHtml` en `pwa.html` y Swing, cabecera CSP en PWA. |
| **C6** | Crítico | Deriva de redondeo en `÷ N`, IGTF 3 % pre-calculado erróneamente antes de elegir método de pago, y `N > totalCents`. | **Task 4:** `CalculadoraDivisionEquitativa` calcula sobre **saldo restante** (recalculado tras abonos parciales), rechaza `N > saldoCentavos`, última cuota absorbe el residuo para que `Σ cuotas == saldoRestante`, **nunca pre-calcula IGTF** (lo calcula `PlanPagosCobro`/`CalculadoraCobro` al elegir `EFECTIVO_USD` con la alícuota vigente), 1 sola factura fiscal. |
| **C7** | Crítico | Estado `"Por limpiar"` bloquea mesas para siempre si no se consulta/limpia en todos los puntos. | **Task 6:** compuerta única `estadoMesa(s,m)` (`LIBRE | OCUPADA | UNIDA | POR_LIMPIAR`), opt-in (`mesa_estado_por_limpiar=0` por defecto), auto-limpieza al abrir pedido nuevo tras confirmación en UI, y RBAC de mínimo privilegio (`OPERAR_MESAS` **o** `REGISTRAR_PEDIDOS` para `marcar-lista`). |
| **H2** | Alto | Anexo entre salas sin validar existencia/rango ni desambiguar prefijo (`P-2 (+ T-3)`). | **Task 1 + Task 2:** validar `salas` existe y `1 <= numMesa <= salas.mesas`; soportar misma sala u otra mostrando siempre el código con prefijo de sala (`P-2 (+ T-3)`). |
| **H3** | Alto | Desborde de `P-2 (+ P-5, P-6)` + alias de 40 chars a 150 % DPI y en ticket 80 mm (32–42 cols). | **Task 2 + Task 5:** tope visual compacto en tarjeta (`P-2 (+ P-5)` para 1 anexa, `P-2 (+3)` con lista completa en tooltip para ≥2), truncado con `AjusteTextoUi` y envoltura de 38 cols en 80 mm. |
| **H5/H9** | Alto | Desfase de reloj en tablets PWA (`Date.now()`) y escritura de `pedido.prefactura` desde un `GET`. | **Task 7:** minutos activos/pre-factura y enum `alertaRotacion` calculados **en el servidor/BD** (`MesaDto`); `pedido.prefactura.<id>` escrito por `INSERT IGNORE` (solo la primera emisión, reimpresiones no reinician reloj) vía `POST /api/v1/pedidos/{id}/prefactura`. |

---

## Review Focus (Casos Borde Obligatorios a Blindar con Tests)

1. **Carrera `anexarMesaLibre` vs `registrarComanda` sobre la misma mesa libre `(s2, m2)`:** una gana limpiamente y la otra recibe `409 CONFLICTO` (nunca deadlock ni doble ocupación) — *pin en Task 1 IT MySQL 3307*.
2. **Inyección de bytes de control ESC/POS (`\u001b\u0070\u0000`) y HTML (`<img src=x onerror=alert(1)>`) en `pedido.alias`:** rechazada/sanitizada en frontera de escritura y escapada en `ImpresorComandaBackend`, `ServicioComandaCocina` y `pwa.html` — *pin en Task 5*.
3. **División `÷ 50` sobre monto pequeño (`$0.40` → rechazado) y `÷ 3` sobre `$10.00` (`3.33 + 3.33 + 3.34 = 10.00` exacto, sin pre-calcular IGTF) + recálculo tras abono parcial** — *pin en Task 4*.
4. **`dividirCuenta` sobre mesa principal con anexas (`P-2` con `P-5`):** `P-2` conserva `P-5` unida; al cobrar la subcuenta nueva NO se libera `P-5`, solo al cobrar `P-2` — *pin en Task 1 IT*.
5. **Tarjeta de mesa con `P-2 (+3)`, alias largo (40 chars), alerta de cuenta demorada y leyenda con `Por limpiar` a `1024×640 @ 150 %`:** 0 solapes y 0 recortes en `SolapesUiSplitTest` y `SolapesUiMatrizTest` — *pin en Task 6 y Task 7*.

---

## Mapa de Archivos (Estructura)

| Módulo / Carpeta | Nuevos | Modificados |
|---|---|---|
| `restaurante-shared` | `MetadatosMesaCodec.java`, `AliasMesaSanitizador.java`, `CalculadoraDivisionEquitativa.java`, `SolicitudAnexarMesaLibreDto.java`, `ResultadoAnexarMesaLibreDto.java`, `SolicitudAliasMesaDto.java`, `EstadoLimpiezaMesaDto.java`, `AlertaRotacionMesa.java` + tests | `MesaDto.java`, `CatalogoConfiguracionOperativa.java`, `MesasUnidasCodec.java` |
| `restaurante-backend` | `MetadatosMesaBackendJdbc.java` + tests focales | `MesasUnidasBackendJdbc.java`, `RepositorioPedidosBackend.java`, `RepositorioPedidosJdbc.java`, `ServicioPedidosBackend.java`, `RepositorioCatalogoJdbc.java`, `ControladorPedidosHttp.java`, `ImpresorComandaBackend.java`, `web/pwa.html`, `ControladorWebPwaHttp.java` |
| `src/` (Monolito + Swing) | `Modelo/MetadatosMesaJdbcHelper.java`, `Vista/DialogoAnexarMesaLibre.java` | `ConfigClaves.java`, `ConfiguracionSistemaDao.java`, `PedidosRepositorio.java`, `PedidosDao.java`, `PedidoServicio.java`, `PedidosControlador.java`, `PedidoPdfServicio.java`, `GeneradorPdfPedido.java`, `ServicioComandaCocina.java`, `ServicioMesa.java`, `DialogoCambiarMesa.java`, `DialogoCobroPedido.java`, `PanelCobroMultimetodo.java`, `PanelAtencionMesasSplit.java`, `PanelMesasSwingWorker.java`, `Sistema.java` |
| `restaurante-swing` (HTTP + tests) | `DialogoAnexarMesaLibreUiTest.java`, `MesasOperacionAvanzadaHttpTest.java` | `ClienteHttpBackend.java`, `AdaptadorPedidosHttp.java`, `DialogoCambiarMesaUiTest.java`, `PanelAtencionMesasSplitUiTest.java` |
| Raíz SQL | — | `limpiar_para_comenzar_hoy.sql`, `limpiar_total_desde_cero.sql` |

---

## Plan de Tareas (Secuencia Recomendada tras RedTeam)

### Task 0: Endurecimiento Core, Contratos Compartidos y Claves Operativas

**Objetivo:** Establecer los codecs/DTOs/claves en `restaurante-shared`, la purga en `limpiar_*.sql`, el filtro de prefijos internos en `ConfiguracionSistemaDao` y el helper de bloqueo lexicográfico ordenado `bloquearClavesConfigOrdenadas`.

**Files:**
- Create: `restaurante-shared/src/main/java/com/restaurante/shared/catalogo/MetadatosMesaCodec.java`
- Create: `restaurante-shared/src/main/java/com/restaurante/shared/catalogo/AlertaRotacionMesa.java`
- Create: `restaurante-shared/src/main/java/com/restaurante/shared/dto/SolicitudAnexarMesaLibreDto.java`
- Create: `restaurante-shared/src/main/java/com/restaurante/shared/dto/ResultadoAnexarMesaLibreDto.java`
- Create: `restaurante-shared/src/main/java/com/restaurante/shared/dto/SolicitudAliasMesaDto.java`
- Modify: `restaurante-shared/src/main/java/com/restaurante/shared/dto/MesaDto.java`
- Modify: `restaurante-shared/src/main/java/com/restaurante/shared/config/CatalogoConfiguracionOperativa.java`
- Modify: `src/Modelo/ConfigClaves.java`
- Modify: `src/Modelo/ConfiguracionSistemaDao.java` (excluir prefijos operativos internos en `SELECT clave, valor` generales)
- Modify: `limpiar_para_comenzar_hoy.sql`, `limpiar_total_desde_cero.sql`
- Test: `restaurante-shared/src/test/java/com/restaurante/shared/catalogo/MetadatosMesaCodecTest.java`

**Interfaces:**
- Produces:
  - `MetadatosMesaCodec`: prefijos `pedido.alias.`, `mesa.por_limpiar.`, `pedido.prefactura.`, métodos `claveAlias(id)`, `clavePorLimpiar(s, m)`, `clavePreFactura(id)`, `esClaveOperativaInterna(clave)`, `evaluarAlertaRotacion(long minActiva, Long minPreFactura, int umbralEspera, int umbralCuenta)`.
  - `CatalogoConfiguracionOperativa`: constantes `MESA_ESTADO_POR_LIMPIAR = "mesa_estado_por_limpiar"` (`"0"`/`"1"`, default `"0"`), `MESA_ALERTA_ESPERA_MIN = "mesa_alerta_espera_min"` (`0..480`, default `45`), `MESA_ALERTA_CUENTA_MIN = "mesa_alerta_cuenta_min"` (`0..240`, default `15`) con validación en `validarYNormalizarEntrada`.
  - `MesaDto`: mantiene constructores previos (10 y 13 args) y añade `boolean porLimpiar`, `String aliasGrupo`, `List<String> mesasAnexas`, `Integer minutosActiva`, `Integer minutosPreFactura`, `AlertaRotacionMesa alertaRotacion`.

- [ ] **Step 1: Escribir tests fallidos** en `MetadatosMesaCodecTest` y `CatalogoConfiguracionOperativaTest` validando claves (≤80 chars), serialización/retrocompatibilidad JSON de `MesaDto`, validación de `mesa_estado_por_limpiar` y umbrales `0..480`/`0..240`, y `evaluarAlertaRotacion`.
- [ ] **Step 2: Correr tests y confirmar fallo:** `./mvnw -q -pl restaurante-shared test -Dtest='MetadatosMesaCodecTest,CatalogoConfiguracionOperativaTest,UnirMesasDtoTest'`
- [ ] **Step 3: Implementar codecs, DTOs, constantes y purga** en `restaurante-shared`, `ConfigClaves`, `ConfiguracionSistemaDao` (filtrar `esClaveOperativaInterna` en listados de configuración general) y `limpiar_*.sql`.
- [ ] **Step 4: Verificar PASS:** `./mvnw -q -pl restaurante-shared test -Dtest='MetadatosMesaCodecTest,CatalogoConfiguracionOperativaTest,UnirMesasDtoTest'`
- [ ] **Step 5: Commit:** `feat(shared): contratos, codecs y configuracion operativa para mejoras de salon v27`

---

### Task 1 (F0 + F5): Anexar Mesa Libre para Grupos Grandes + Aviso Preventivo en Cambiar de Mesa

**Objetivo:** Permitir anexar una mesa libre (misma sala u otra) a una cuenta `MESA` `PENDIENTE` sin crear pedidos vacíos, cerrando la carrera TOCTOU con `salas(id ASC) FOR UPDATE` + `INSERT IGNORE` sobre `mesa.unida.<s2>.<m2>`, y mostrar aviso preventivo en `DialogoCambiarMesa` cuando el pedido principal tenga mesas anexas.

**Files:**
- Modify: `restaurante-backend/src/main/java/com/restaurante/backend/pedidos/MesasUnidasBackendJdbc.java`
- Modify: `restaurante-backend/src/main/java/com/restaurante/backend/pedidos/RepositorioPedidosBackend.java`
- Modify: `restaurante-backend/src/main/java/com/restaurante/backend/pedidos/RepositorioPedidosJdbc.java`
- Modify: `restaurante-backend/src/main/java/com/restaurante/backend/pedidos/ServicioPedidosBackend.java`
- Modify: `restaurante-backend/src/main/java/com/restaurante/backend/http/ControladorPedidosHttp.java`
- Modify: `src/Modelo/MesasUnidasJdbcHelper.java`, `src/Modelo/PedidosRepositorio.java`, `src/Modelo/PedidosDao.java`, `src/Servicio/PedidoServicio.java`, `src/Controlador/PedidosControlador.java`
- Modify: `restaurante-swing/src/main/java/com/restaurante/swing/cliente/ClienteHttpBackend.java`, `AdaptadorPedidosHttp.java`
- Create: `src/Vista/DialogoAnexarMesaLibre.java`
- Modify: `src/Vista/DialogoCambiarMesa.java` (sobrecarga con `List<String> codigosMesasAnexas` + banner ámbar compacto)
- Modify: `src/Vista/PanelAtencionMesasSplit.java`, `src/Vista/Sistema.java` (opción `"Anexar mesa libre..."` en menú *Operaciones de mesa ▾* y clic derecho; pasar anexas a `DialogoCambiarMesa`)
- Test: `restaurante-backend/src/test/java/com/restaurante/backend/pedidos/RepositorioPedidosJdbcIT.java` (nuevo test IT: anexar libre, idempotencia, carrera con `registrarComanda`, `dividirCuenta` conserva anexas, `cambiarMesa` las libera), `ControladorPedidosUnirMesasHttpTest.java`, `DialogoAnexarMesaLibreUiTest.java`, `DialogoCambiarMesaUiTest.java`

**Interfaces:**
- Consumes: `SolicitudAnexarMesaLibreDto`, `ResultadoAnexarMesaLibreDto`, `MesasUnidasCodec`.
- Produces:
  - Endpoint `POST /api/v1/pedidos/{id}/anexar-mesa` (`RolRuta.OPERAR_MESAS`).
  - `PedidosControlador.anexarMesaLibre(int idPedido, int idSalaSec, int numMesaSec, String motivo, String usuario)`.
  - `PedidosControlador.consultarMesasAnexasDePedido(int idPedido)` → `List<MesaUnidaDto>`.
  - Regla transaccional exacta en `anexarMesaLibre`:
    1. Bloquear `salas` involucradas en orden `id ASC` (`SELECT nombre, mesas FROM salas WHERE id=? FOR UPDATE`), validar `1 <= numMesaSec <= mesas`.
    2. Bloquear `pedidos(idPedidoPrincipal) FOR UPDATE`, verificar `tipo_pedido='MESA'`, `estado='PENDIENTE'`, `cerrada_en IS NULL`.
    3. Verificar sin `pedidos` `PENDIENTE` en `(idSalaSec, numMesaSec)`.
    4. Reclamar `mesa.unida.<s2>.<m2>` con `INSERT IGNORE`; si `rows == 0`, leer con `FOR UPDATE`: si ya apunta al mismo `idPedidoPrincipal` → **idempotente (200 OK sin duplicar)**; si apunta a otro pedido `PENDIENTE` → `409 CONFLICTO`; si apunta a pedido cerrado → auto-reparar con `UPDATE`.
    5. Actualizar `pedido.mesas_unidas.<idPedPrincipal>` (ordenado y deduplicado) y registrar auditoría `ANEXAR_MESA`.

- [ ] **Step 1: Escribir tests fallidos** (HTTP `POST /anexar-mesa` + RBAC 403, UI `DialogoAnexarMesaLibreUiTest` + banner ámbar en `DialogoCambiarMesaUiTest`, y test IT en `RepositorioPedidosJdbcIT`).
- [ ] **Step 2: Correr tests dirigidos y confirmar fallo:** `./mvnw -q -pl restaurante-backend,restaurante-swing -am test -Dsurefire.failIfNoSpecifiedTests=false -Dtest='ControladorPedidosUnirMesasHttpTest,DialogoAnexarMesaLibreUiTest,DialogoCambiarMesaUiTest'`
- [ ] **Step 3: Implementar backend, monolito, adaptador HTTP, `DialogoAnexarMesaLibre` y banner en `DialogoCambiarMesa`.**
- [ ] **Step 4: Verificar PASS unitario/UI + IT MySQL 3307** (con `./inicializar_bd_test.sh --datos` + `RepositorioPedidosJdbcIT#anexarMesaLibre*` y `SolapesUiMatrizTest` en `DISPLAY=:99`).
- [ ] **Step 5: Commit:** `feat(mesas): anexar mesa libre con mutex INSERT IGNORE y aviso en cambio de mesa`

---

### Task 2 (F1): Mostrar Mesas Anexas `P-2 (+ P-5)` en Cabecera, Comandas y Pre-Cuenta

**Objetivo:** Propagar las mesas anexas de un pedido principal hacia la cabecera de atención, los tickets de cocina (PDF 80 mm + ESC/POS backend) y la pre-cuenta PDF 80 mm, manteniendo compacidad en UI a 150 %.

**Files:**
- Modify: `src/Servicio/ServicioMesa.java` (`formatearMesaConAnexas(String codigoPrincipal, List<String> codigosAnexas, boolean compacto)` → `"P-2 (+ P-5)"` para 1 anexa; compacto `"P-2 (+2)"` para ≥2 en tarjeta; completo `"P-2 (+ P-5, P-6)"` en tooltip/comanda/pre-cuenta)
- Modify: `src/Servicio/ServicioComandaCocina.java` (sobrecarga aceptando etiqueta compuesta `mesaEtiqueta` con envoltura ≤38 cols)
- Modify: `restaurante-backend/src/main/java/com/restaurante/backend/pedidos/ImpresorComandaBackend.java` + `RepositorioPedidosJdbc.java` (incluir códigos anexos en el encabezado ESC/POS)
- Modify: `src/Servicio/GeneradorPdfPedido.java` + `src/Servicio/PedidoPdfServicio.java` (línea `Mesas: P-2 (+ P-5)` en pre-cuenta)
- Modify: `src/Vista/PanelAtencionMesasSplit.java` + `src/Vista/Sistema.java` (cabecera `fijarCabeceraMesa` + título de pedido clásico)
- Test: `restaurante-swing/src/test/java/Servicio/ServicioMesaFormatoAnexasTest.java`, `restaurante-backend/src/test/java/com/restaurante/backend/pedidos/ImpresorComandaBackendTest.java`

**Interfaces:**
- Consumes: `PedidosControlador.consultarMesasAnexasDePedido`, `MesasUnidasBackendJdbc.consultarAnexasDePedido`.
- Produces: `ServicioMesa.formatearMesaConAnexas(String, List<String>, boolean)`.

- [ ] **Step 1: Escribir tests fallidos** verificando `"P-2"` (0 anexas), `"P-2 (+ P-5)"` (1 anexa), `"P-2 (+ T-3)"` (otra sala), compacto `"P-2 (+3)"` vs completo `"P-2 (+ P-5, P-6, T-3)"`, salida ESC/POS de `ImpresorComandaBackend` y pre-cuenta de `GeneradorPdfPedido`.
- [ ] **Step 2: Correr tests y confirmar fallo.**
- [ ] **Step 3: Implementar formateo e inyección** en `ServicioMesa`, `ServicioComandaCocina`, `ImpresorComandaBackend`, `GeneradorPdfPedido`, `PedidoPdfServicio`, `PanelAtencionMesasSplit` y `Sistema`.
- [ ] **Step 4: Verificar PASS:** `./mvnw -q -pl restaurante-backend,restaurante-swing -am test -Dsurefire.failIfNoSpecifiedTests=false -Dtest='ServicioMesaFormatoAnexasTest,ImpresorComandaBackendTest,PanelAtencionMesasSplitUiTest'`
- [ ] **Step 5: Commit:** `feat(mesas): mostrar mesas anexas en cabecera, comandas cocina y pre-cuenta`

---

### Task 3 (F6): Estado Opcional "Por Limpiar" tras Cobrar (`FONDO_MESA_COBRADA`)

**Objetivo:** Cuando `mesa_estado_por_limpiar = 1` (default `0`), al cobrar una mesa principal (y todas sus anexas) marcarlas en `configuracion_sistema` como `mesa.por_limpiar.<idSala>.<numMesa>`, mostrarlas en gris (`#616161`) con 1 clic para *"Marcar lista (Libre)"*, y auto-limpiar si se confirma apertura de pedido nuevo.

**Files:**
- Create: `restaurante-backend/src/main/java/com/restaurante/backend/pedidos/MetadatosMesaBackendJdbc.java`
- Create: `src/Modelo/MetadatosMesaJdbcHelper.java`
- Modify: `RepositorioPedidosJdbc.java`, `RepositorioPedidosBackend.java`, `ServicioPedidosBackend.java`, `ControladorPedidosHttp.java` (`POST /api/v1/mesas/{idSala}/{numMesa}/marcar-lista` con `RolRuta.OPERAR_MESAS, RolRuta.REGISTRAR_PEDIDOS`)
- Modify: `RepositorioCatalogoJdbc.java` (`listarMesas` incluye `porLimpiar = true`)
- Modify: `PedidosDao.java`, `PedidosRepositorio.java`, `PedidoServicio.java`, `PedidosControlador.java`, `ClienteHttpBackend.java`, `AdaptadorPedidosHttp.java`
- Modify: `PanelAtencionMesasSplit.java`, `PanelMesasSwingWorker.java`, `Sistema.java` (render `FONDO_MESA_COBRADA`, diálogo rápido *"Marcar lista"*, exclusión en combos de Cambiar/Dividir/Anexar, switch en pestaña Configuración operativa, leyenda `WrapLayout` con `Por limpiar` solo cuando está activo o verificado a 150 %)
- Test: `RepositorioPedidosJdbcIT` (`cobrarConEstadoPorLimpiarMarcaPrincipalYAnexasYMarcarListaLibera`), `ControladorPedidosUnirMesasHttpTest`, `SolapesUiSplitTest`.

**Interfaces:**
- Consumes: `CatalogoConfiguracionOperativa.MESA_ESTADO_POR_LIMPIAR`, `MetadatosMesaCodec.clavePorLimpiar`.
- Produces:
  - Endpoint `POST /api/v1/mesas/{idSala}/{numMesa}/marcar-lista` (idempotente `DELETE`, audita o registra evento `TopicosEventos.MESAS`).
  - Compuerta única `verificarMesaDisponibleParaOcupar` (`LIBRE | OCUPADA | UNIDA | POR_LIMPIAR`).
  - Regla de negocio: al `cobrar` en `dividirCuenta` de subcuenta independiente (sin mesa), NO se marca nada por limpiar; al `registrarComanda` sobre una mesa `por_limpiar` se auto-borra `mesa.por_limpiar.*` dentro de la misma transacción para evitar bloqueos en hora pico.

- [ ] **Step 1: Escribir tests fallidos** (HTTP `marcar-lista` con rol Mesonero permitido 200 y sin rol 403, IT MySQL 3307 con flag `0` vs `1` y liberación + auto-clear al abrir nueva comanda).
- [ ] **Step 2: Correr tests y confirmar fallo.**
- [ ] **Step 3: Implementar helpers JDBC, endpoints, adaptador HTTP y UI Swing (incl. checkbox en Configuración operativa).**
- [ ] **Step 4: Verificar PASS unitario + IT 3307 + `SolapesUiSplitTest` a 150 %.**
- [ ] **Step 5: Commit:** `feat(mesas): estado opcional Por limpiar tras cobrar en monolito, backend y Swing`

---

### Task 4 (F2): PWA Mesoneros Reflejando Mesas Unidas, Por Limpiar y Anexas

**Objetivo:** Actualizar `pwa.html` para mostrar mesas secundarias en morado (`UNIDA → <código>`), mesas por limpiar en gris (con botón *"Marcar lista"*), y mesas principales con `(+ P-5)`, asegurando que tocar una mesa secundaria sea de **solo lectura / redirección** hacia la cuenta principal (con `idPedido` explícito e idempotencia, nunca creando un pedido en la mesa secundaria).

**Files:**
- Modify: `restaurante-backend/src/main/resources/web/pwa.html`
- Modify: `restaurante-backend/src/main/java/com/restaurante/backend/http/ControladorWebPwaHttp.java` (añadir cabecera `Content-Security-Policy` compatible con la PWA)
- Test: `restaurante-backend/src/test/java/com/restaurante/backend/http/ControladorWebPwaUxContratoTest.java`

**Interfaces:**
- Consumes: `GET /api/v1/mesas?idSala=...` (`MesaDto`: `idPedidoUnidaA`, `idSalaUnidaA`, `numMesaUnidaA`, `porLimpiar`, `mesasAnexas`), `POST /api/v1/mesas/{idSala}/{numMesa}/marcar-lista`.
- Produces: clases CSS `.mesa-card.unida`, `.mesa-card.limpiar`, función `escapeHtml(str)` obligatoria en toda interpolación de texto dinámico en `pwa.html`.

- [ ] **Step 1: Escribir tests fallidos** en `ControladorWebPwaUxContratoTest` validando que `pwa.html` contiene `.mesa-card.unida`, `idPedidoUnidaA`, `escapeHtml`, redirección a cuenta principal y flujo `marcar-lista`.
- [ ] **Step 2: Correr test y confirmar fallo:** `./mvnw -q -pl restaurante-backend test -Dtest=ControladorWebPwaUxContratoTest`
- [ ] **Step 3: Implementar render seguro y redirección en `pwa.html` + CSP en `ControladorWebPwaHttp`.**
- [ ] **Step 4: Verificar PASS:** `./mvnw -q -pl restaurante-backend test -Dtest=ControladorWebPwaUxContratoTest`
- [ ] **Step 5: Commit:** `feat(pwa): mostrar mesas unidas, anexas y por limpiar con redireccion segura`

---

### Task 5 (F7): Alertas Visuales de Rotación / Espera + Pre-Factura Persistida

**Objetivo:** Persistir el timestamp de la **primera** emisión de pre-cuenta (`pedido.prefactura.<idPedido> = epochMs` con `INSERT IGNORE` desde `POST /api/v1/pedidos/{id}/prefactura`, borrado al cobrar/anular) para que PCs y PWA compartan el estado `[CUENTA]` y el reloj de espera; calcular `minutosActiva`, `minutosPreFactura` y `alertaRotacion` **en el servidor/BD** (sin skew de reloj de tablets) usando `mesa_alerta_espera_min` y `mesa_alerta_cuenta_min`.

**Files:**
- Modify: `MetadatosMesaBackendJdbc.java`, `MetadatosMesaJdbcHelper.java` (`marcarPreFacturaPrimeraVez`, `limpiarMetadatosPedido`, `purgarClavesOperativasHuerfanas`)
- Modify: `RepositorioCatalogoJdbc.java` (`listarMesas` resuelve `minutosActiva`, `minutosPreFactura`, `alertaRotacion` en 1 query por sala, sin N+1)
- Modify: `ControladorPedidosHttp.java` (`POST /api/v1/pedidos/{id}/prefactura` registra `pedido.prefactura.<id>` + publica evento `TopicosEventos.MESAS`)
- Modify: `PedidoPdfServicio.java`, `PedidosDao.java`, `AdaptadorPedidosHttp.java`, `ClienteHttpBackend.java`
- Modify: `ServicioMesa.java`, `PanelAtencionMesasSplit.java`, `Sistema.java`, `pwa.html` (resalte ámbar/naranja en el badge de tiempo + tooltip con umbral)
- Test: `MetadatosMesaCodecTest.java`, `ControladorWebPwaUxContratoTest.java`, `RepositorioPedidosJdbcIT.java` (reimpresión no sobrescribe timestamp; cobrar borra clave), `PanelAtencionMesasSplitUiTest.java`

**Interfaces:**
- Consumes: `CatalogoConfiguracionOperativa.MESA_ALERTA_ESPERA_MIN`, `MESA_ALERTA_CUENTA_MIN`, `AlertaRotacionMesa` (`NONE`, `ESPERA_ALTA`, `CUENTA_DEMORADA`).
- Produces: `POST /api/v1/pedidos/{id}/prefactura` (idempotente `INSERT IGNORE`).

- [ ] **Step 1: Escribir tests fallidos** (umbral `0` desactiva, `ESPERA_ALTA`, `CUENTA_DEMORADA`, idempotencia `INSERT IGNORE` en reimpresión de pre-cuenta y limpieza al cobrar).
- [ ] **Step 2: Correr tests y confirmar fallo.**
- [ ] **Step 3: Implementar persistencia `pedido.prefactura.<id>`, cómputo en servidor y badges visuales en Swing + PWA + campos numéricos en Configuración operativa.**
- [ ] **Step 4: Verificar PASS unitario + IT 3307 + UI Split.**
- [ ] **Step 5: Commit:** `feat(mesas): pre-factura persistida y alertas configurables de rotacion en mapa y PWA`

---

### Task 6 (F4): Alias / Nombre Corto del Grupo en la Mesa (Sanitizado para Swing, PWA y ESC/POS)

**Objetivo:** Permitir asignar un alias corto (máx. 40 chars, p. ej. `"Cumpleaños Ana"`) a cualquier mesa ocupada en `pedido.alias.<idPedido>`, totalmente separado de `cliente_nombre` fiscal, sanitizado contra XSS, HTML en `JLabel` e inyección de comandos ESC/POS.

**Files:**
- Create: `restaurante-shared/src/main/java/com/restaurante/shared/catalogo/AliasMesaSanitizador.java` (allowlist `^[\p{L}\p{N} .,'\-_+()/#]{0,40}$` + `transliterarEscPos(String)`)
- Modify: `MetadatosMesaBackendJdbc.java`, `MetadatosMesaJdbcHelper.java` (`guardarAlias`, herencia en `unirMesas`, borrado en `limpiarMetadatosPedido`)
- Modify: `RepositorioPedidosJdbc.java`, `RepositorioPedidosBackend.java`, `ServicioPedidosBackend.java`, `ControladorPedidosHttp.java` (`PUT /api/v1/pedidos/{id}/alias` con `RolRuta.OPERAR_MESAS, RolRuta.REGISTRAR_PEDIDOS`)
- Modify: `PedidosDao.java`, `PedidosRepositorio.java`, `PedidoServicio.java`, `PedidosControlador.java`, `ClienteHttpBackend.java`, `AdaptadorPedidosHttp.java`
- Modify: `RepositorioCatalogoJdbc.java`, `PanelAtencionMesasSplit.java`, `Sistema.java`, `ServicioComandaCocina.java`, `ImpresorComandaBackend.java`, `GeneradorPdfPedido.java`, `pwa.html`
- Test: `restaurante-shared/src/test/java/com/restaurante/shared/catalogo/AliasMesaSanitizadorTest.java` (bytes `\u001b\u0070`, `\n`, `<script>`, `<html>`, acentos/Ñ, >40 chars), `ImpresorComandaBackendTest.java`, `ControladorPedidosUnirMesasHttpTest.java`

**Interfaces:**
- Produces:
  - `AliasMesaSanitizador.validarYNormalizar(String)` (lanza `VALIDACION` o devuelve `""` para limpiar alias).
  - `AliasMesaSanitizador.transliterarEscPos(String)` (ASCII/CP850 limpio, 0 bytes `< 0x20`).
  - Endpoint `PUT /api/v1/pedidos/{id}/alias`.

- [ ] **Step 1: Escribir tests fallidos** en `AliasMesaSanitizadorTest` (incluyendo payload gaveta ESC/POS `\u001b\u0070\u0000\u0019\u00fa`, `<img onerror=...>`, `<html><b>X</b>`, >40 chars, y transliteración de `Cumpleaños Niño` → `Cumpleanos Nino`), HTTP `PUT /alias` y salida ESC/POS.
- [ ] **Step 2: Correr tests y confirmar fallo.**
- [ ] **Step 3: Implementar sanitizador, persistencia/herencia/limpieza, endpoint y render escapado en los 4 destinos (Swing tarjetas/cabecera, PWA con `escapeHtml`, comanda ESC/POS/PDF, pre-cuenta PDF).**
- [ ] **Step 4: Verificar PASS unitario + HTTP + `SolapesUiSplitTest` con alias de 40 chars a 150 %.**
- [ ] **Step 5: Commit:** `feat(mesas): alias corto de grupo sanitizado para Swing, PWA, cocina y pre-cuenta`

---

### Task 7 (F3): Dividir Pre-Cuenta y Cobro en `N` Partes Iguales (`÷ N`)

**Objetivo:** Permitir calcular división equitativa entre `2..50` personas sobre el **saldo restante** (recalculado tras abonos parciales), con suma exacta al centavo (última cuota absorbe residuo), **1 sola factura fiscal**, sin pre-hornear IGTF (el IGTF se calcula dinámicamente por `PlanPagosCobro`/`CalculadoraCobro` al ingresar pagos en `EFECTIVO_USD` con la alícuota vigente).

**Files:**
- Create: `restaurante-shared/src/main/java/com/restaurante/shared/finanzas/CalculadoraDivisionEquitativa.java`
- Modify: `src/Servicio/GeneradorPdfPedido.java`, `src/Servicio/PedidoPdfServicio.java` (sobrecarga `emitirPreFactura(int idPedido, int dividirEntre)` que imprime 1 línea informativa no fiscal `"Referencia ÷ N pers.: $X.XX (Bs. Y.YY) c/u (sin IGTF)"` + nota de residuo si aplica)
- Modify: `src/Vista/DialogoCobroPedido.java`, `src/Vista/PanelCobroMultimetodo.java` (selector compacto `÷ N` que calcula cuota sobre **saldo pendiente actual** y precarga el monto del pago siguiente; nunca genera 50 filas de UI)
- Modify: `src/Vista/PanelAtencionMesasSplit.java` (opción rápida en botón Pre-Factura / menú *Operaciones de mesa ▾*: `"Pre-cuenta dividida entre N..."`)
- Test: `restaurante-shared/src/test/java/com/restaurante/shared/finanzas/CalculadoraDivisionEquitativaTest.java`, `restaurante-swing/src/test/java/Vista/DialogoCobroDivisionEquitativaUiTest.java`

**Interfaces:**
- Produces:
  - `CalculadoraDivisionEquitativa.calcular(BigDecimal saldoUsd, BigDecimal saldoBs, int personas)` → `ResultadoDivision(int personas, BigDecimal cuotaUsd, BigDecimal ultimaCuotaUsd, BigDecimal cuotaBs, BigDecimal ultimaCuotaBs)`.
  - Reglas duras: `2 <= personas <= 50`; rechaza `personas > saldoUsdCentavos` (impide cuotas `$0.00`); invariante `(personas - 1) * cuota + ultimaCuota == saldo` en USD y Bs.

- [ ] **Step 1: Escribir tests fallidos** en `CalculadoraDivisionEquitativaTest` (`$10.00 ÷ 3`, `$100.00 ÷ 7`, `$0.40 ÷ 50` rechazado, `personas = 1` o `51` rechazado, verificación `Σ cuotas == saldo` en USD y Bs) y `DialogoCobroDivisionEquitativaUiTest` (precarga sobre saldo restante tras abono parcial, sin alterar IGTF cuando el método es Transferencia vs `EFECTIVO_USD`).
- [ ] **Step 2: Correr tests y confirmar fallo.**
- [ ] **Step 3: Implementar `CalculadoraDivisionEquitativa`, línea no fiscal en pre-cuenta y selector compacto `÷ N` en `DialogoCobroPedido`/`PanelCobroMultimetodo`.**
- [ ] **Step 4: Verificar PASS unitario + UI cobro + `SolapesUiMatrizTest` diálogo de cobro a 150 %.**
- [ ] **Step 5: Commit:** `feat(cobro): division equitativa en N partes sobre saldo restante sin alterar logica fiscal`

---

### Task 8: Cierre, Matriz Cruzada y Verificación Final

**Objetivo:** Ejecutar la matriz cruzada de regresión **una sola vez** al concluir las 7 tareas, regenerar JaCoCo, verificar 0 `com/mysql/` en JAR cliente, compilar Ant JAR y actualizar bitácora + grafo.

- [ ] **Step 1: Correr IT MySQL 3307 completo de matriz cruzada** (anexar × dividirCuenta, anexar × cobrar, anexar × anularFuga, anexar × cambiarMesa, por-limpiar × registrarComanda, pre-factura idempotente + limpieza de huérfanos).
- [ ] **Step 2: Correr suite Maven 4 módulos + JaCoCo:** `DISPLAY=:99 ./mvnw -Djacoco.append=false test` y verificar `Vista` líneas/ramas ≥ línea base (`61,41 % / 34,92 %`).
- [ ] **Step 3: Empaquetar cliente + validar `0` refs `com/mysql/` + `ant -q compile jar`.**
- [ ] **Step 4: Actualizar `bitacora-contexto-produccion.md` + `GRAPHIFY_BACKEND=none graphify update .`.**
- [ ] **Step 5: Commit final y pedir confirmación humana antes de `git push origin main`.**
