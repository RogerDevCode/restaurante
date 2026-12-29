# Plan de Implementación (Validado por Redteam): Estadísticas de Mesoneros por Período (Diario, Semanal, Mensual, Anual, Rango e Histórico)

**Fecha:** 2026-12-29  
**Estado:** Validado y blindado tras auditoría Redteam adversarial (16/16 hallazgos incorporados: 3 CRÍTICOS, 5 ALTOS, 5 MEDIOS, 3 BAJOS)  
**Alcance:** `restaurante-shared`, `restaurante-backend`, `restaurante-swing` (`src/` + cliente HTTP)  
**Sin migración de BD:** `VERSION_ESQUEMA` se mantiene en `27` (0 cambios DDL).  
**Paridad obligatoria:** Monolítico JDBC (`ClienteDao`) ↔ Backend HTTP (`RepositorioOperacionJdbc` → `ServicioOperacionBackend` → `ControladorOperacionHttp` → `ClienteHttpBackend` → `AdaptadorOperacionHttp`) ↔ Informes (`RepositorioInformesJdbc.mesoneros`) ↔ Swing (`Sistema.java` Dashboard → *Rendimiento* → *Mesoneros*).

---

## 1. Objetivo y Problemas que Resuelve

Hoy existen dos mundos desconectados para el rendimiento de mesoneros:
1. **Dashboard de Swing (`Sistema.java` → *Rendimiento* → *Atención por Mesonero*):** solo consulta el acumulado histórico total (`WHERE p.estado = 'FINALIZADO'` sin filtro de fechas), con solo 4 columnas formateadas como texto (`"$ 100.00"`), criterios divergentes entre monolítico y backend, sin descontar cortesías y sin filtro diario/semanal/mensual/por período.
2. **Informes Gerenciales (`TipoInforme.MESONEROS`):** soporta rangos de fechas y PDF/CSV en backend y PWA de Gerencia, pero en Swing solo funciona en modo remoto (bloqueado en monolítico), omite mesoneros con solo anulaciones y cuenta como anulaciones punitivas los cierres administrativos por fusión de mesas (`FUSION_MESA`) o transferencia total (`TRANSFERENCIA_ITEMS`).

Este plan implementa **estadísticas interactivas por período en el Dashboard de Swing** (Hoy, Ayer, Esta semana, Últimos 7 días, Este mes, Últimos 30 días, Este año, Histórico y Personalizado) con **exportación PDF y CSV en ambos modos (monolítico y remoto)** y paridad contable estricta con el backend y los informes gerenciales.

---

## 2. Decisiones de Diseño (Blindadas por Redteam)

### 2.1 Contrato compartido (`restaurante-shared`)
- **Nuevo DTO inmutable:** `com.restaurante.shared.dto.ItemEstadisticaMesoneroDto`
  ```java
  public record ItemEstadisticaMesoneroDto(
      String nombre,
      boolean esMesoneroAsignado,
      int pedidos,
      int anuladas,
      BigDecimal totalUsd,
      BigDecimal totalBs,
      BigDecimal cortesiasUsd,
      BigDecimal ticketPromedioUsd
  )
  ```
  - Compact constructor normaliza:
    - `nombre`: si es `null` o blanco → `"Sin Mesonero Asignado"`.
    - `pedidos`, `anuladas`: `Math.max(0, ...)`.
    - `totalUsd`, `totalBs`, `cortesiasUsd`, `ticketPromedioUsd`: escala estricta `2` decimales (`HALF_UP`), nunca `null` (`0.00`).
    - Si `ticketPromedioUsd` viene `null`: si `pedidos > 0`, `totalUsd.divide(BigDecimal.valueOf(pedidos), 2, RoundingMode.HALF_UP)`; si `pedidos == 0`, `0.00`.
    - `totalUsd` y `totalBs` representan **ventas netas (descontando cortesías)**; `cortesiasUsd` conserva la visibilidad de cortesías atendidas (hallazgo **A1**).
    - `esMesoneroAsignado`: distingue mesoneros reales (`id_mesonero IS NOT NULL` o `mesonero_nombre` no vacío) de ventas directas de caja/pedido rápido, para que un cajero de mostrador no desplace injustamente a un mesonero en el KPI *MESONERO DESTACADO* (hallazgo **M1**).
- **Nuevo enum de períodos:** `com.restaurante.shared.dto.PeriodoEstadisticaMesonero` (sin alterar `PeriodoConsultaVentas` usado por `DialogoVentasPorProducto`):
  - `HOY("Hoy")` → `[hoy, hoy]`
  - `AYER("Ayer")` → `[hoy - 1, hoy - 1]`
  - `ESTA_SEMANA("Esta semana")` → `[lunes de esta semana, hoy]`
  - `ULTIMOS_7_DIAS("Últimos 7 días")` → `[hoy - 6, hoy]`
  - `ESTE_MES("Este mes")` → `[día 1 del mes, hoy]`
  - `ULTIMOS_30_DIAS("Últimos 30 días")` → `[hoy - 29, hoy]`
  - `ESTE_ANO("Este año")` → `[1 de enero del año, hoy]`
  - `HISTORICO("Histórico (todo)")` → `(null, null)`
  - `PERSONALIZADO("Personalizado")` → `[desde, hasta]` (validado: `desde <= hasta`, máximo `366` días).
- **Helper CSV seguro compartido (`restaurante-shared`):** `com.restaurante.shared.informes.SanitizadorCsv`
  - Neutraliza *formula injection* (`=`, `+`, `-`, `@`, `|`, `\t`, `\r`, `\n`), **incluso precedidos por espacios en blanco** (hallazgo **M5**), reutilizable tanto por `GeneradorCsvInforme` (backend) como por `GeneradorCsvEstadisticasMesoneros` (Swing/monolítico).

### 2.2 Regla contable y SQL canónica (paridad monolítico ↔ backend ↔ informes)
1. **Resolución de identidad del mesonero (`LEFT JOIN mesoneros`, hallazgo M1):**
   - Si el mesonero fue renombrado en `mesoneros`, `LEFT JOIN mesoneros m ON m.id = p.id_mesonero` consolida su historial bajo el nombre vigente (`m.nombre_completo`), preservando compatibilidad con pedidos históricos donde `id_mesonero IS NULL` y solo existe `p.mesonero_nombre` (p. ej. `RepositorioInformesJdbcIT`).
   - Etiqueta unificada:
     - Con mesonero (`id_mesonero` o `mesonero_nombre` no vacío): `COALESCE(NULLIF(TRIM(m.nombre_completo), ''), NULLIF(TRIM(p.mesonero_nombre), ''))`, `es_mesonero = 1`.
     - Sin mesonero (venta directa / pedido rápido): `CASE WHEN NULLIF(TRIM(p.usuario), '') IS NOT NULL THEN CONCAT('Caja / ', TRIM(p.usuario)) ELSE 'Sin Mesonero Asignado' END`, `es_mesonero = 0`.
2. **Exclusión de falsas anulaciones por fusión/transferencia (hallazgo C1):**
   - Las operaciones `unirMesas` (`FUSION_MESA`) y `transferirItems` al 100 % (`TRANSFERENCIA_ITEMS`) cierran el pedido origen como `estado='ANULADO', total=0.00` sin registrar `ANULACION%` en `auditoria_pedidos`.
   - Esos cierres administrativos **NO se cuentan como anulaciones** del mesonero:
     ```sql
     CASE WHEN p.estado = 'ANULADO'
           AND NOT (
               p.total = 0.00
               AND EXISTS (SELECT 1 FROM auditoria_pedidos a
                           WHERE a.id_pedido = p.id
                             AND a.accion IN ('FUSION_MESA', 'TRANSFERENCIA_ITEMS'))
               AND NOT EXISTS (SELECT 1 FROM auditoria_pedidos a2
                               WHERE a2.id_pedido = p.id
                                 AND a2.accion LIKE 'ANULACION%')
           )
     THEN 1 ELSE 0 END AS es_anulada_real
     ```
   - Se aplica `HAVING cant > 0 OR anuladas > 0` para evitar filas fantasma `0 facturas / 0 anuladas` de pedidos absorbidos en fusiones.
3. **Descuento de cortesías (hallazgo A1):**
   - `LEFT JOIN (SELECT id_pedido, COALESCE(SUM(monto_usd), 0.00) AS c_usd, COALESCE(SUM(monto_bs), 0.00) AS c_bs FROM pedido_pagos WHERE metodo_pago = 'CORTESIA' GROUP BY id_pedido) cort ON cort.id_pedido = p.id`
   - Ventas netas del pedido finalizado:
     - `venta_usd = GREATEST(ROUND(p.total - COALESCE(cort.c_usd, 0.00), 2), 0.00)`
     - `venta_bs = GREATEST(ROUND(<TOTAL_BS_EXPR> - COALESCE(cort.c_bs, 0.00), 2), 0.00)`
     - `cortesia_usd = COALESCE(cort.c_usd, 0.00)`
   - Así los totales del equipo cuadran con el *Ingreso por ventas* del Dashboard y del informe de Ventas, sin inflar el ranking por cortesías.
4. **Fecha efectiva segura contra `serverTimezone=UTC` (hallazgos C2 y M4):**
   - **Prohibido `Timestamp.valueOf(...)`**.
   - Se usa `DATE(COALESCE(p.cerrada_en, p.fecha)) BETWEEN ? AND ?` bindeando `ps.setObject(i, desde)` y `ps.setObject(i, hasta)` (`java.time.LocalDate`, JDBC 4.2, sin conversión de huso horario), idéntico a `CierreCajaDao`, `RepositorioOperacionJdbc.obtenerResumenVentas`, `listarVentasPorProducto` y `RepositorioInformesJdbc.mesoneros`.
   - `COALESCE(p.cerrada_en, p.fecha)` es obligatorio porque `pedidos.fecha` tiene `ON UPDATE current_timestamp()` (`BD.sql:64`) y las transmisiones fiscales diferidas actualizan `fecha` sin alterar `cerrada_en`.
5. **Tabla derivada para `GROUP BY` seguro bajo `ONLY_FULL_GROUP_BY` (hallazgo M2):**
   ```sql
   SELECT t.nombre,
          MAX(t.es_mesonero) AS es_mesonero,
          SUM(t.es_finalizado) AS cant,
          SUM(t.es_anulada_real) AS anuladas,
          COALESCE(SUM(t.venta_usd), 0.00) AS total_usd,
          COALESCE(SUM(t.venta_bs), 0.00) AS total_bs,
          COALESCE(SUM(t.cortesia_usd), 0.00) AS cortesias_usd
   FROM (
       SELECT ...
       FROM pedidos p
       LEFT JOIN mesoneros m ON m.id = p.id_mesonero
       LEFT JOIN (
           SELECT id_pedido,
                  COALESCE(SUM(monto_usd), 0.00) AS c_usd,
                  COALESCE(SUM(monto_bs), 0.00) AS c_bs
           FROM pedido_pagos
           WHERE metodo_pago = 'CORTESIA'
           GROUP BY id_pedido
       ) cort ON cort.id_pedido = p.id
       WHERE p.estado IN ('FINALIZADO', 'ANULADO')
         [AND DATE(COALESCE(p.cerrada_en, p.fecha)) BETWEEN ? AND ?]
   ) t
   GROUP BY t.nombre
   HAVING cant > 0 OR anuladas > 0
   ORDER BY total_usd DESC, cant DESC, t.nombre ASC
   ```
   - Nota de rendimiento (M2): `pedidos` no tiene índice sobre `cerrada_en`; en V27 no se agrega DDL, y se documenta como mejora futura (V28) un índice sobre columna generada `fecha_efectiva`.

### 2.3 API REST (`restaurante-backend`)
- **Nuevo endpoint:** `GET /api/v1/dashboard/estadisticas-mesoneros`
  - Query params opcionales: `desde=AAAA-MM-DD`, `hasta=AAAA-MM-DD`.
  - Validación (HTTP `400 VALIDACION`):
    - Si solo viene `desde` o solo `hasta` → `400` *"Debe indicar ambas fechas (desde y hasta) o ninguna para histórico."*
    - Si `desde.isAfter(hasta)` → `400` *"La fecha inicial no puede ser posterior a la final."*
    - Si `ChronoUnit.DAYS.between(desde, hasta) + 1 > 366` → `400` *"El rango no puede superar 366 días."*
    - **No** se rechaza `hasta` frente a `LocalDate.now(Clock.systemUTC())` por diferencia de 1 día en horario nocturno `UTC-4` (hallazgo **B1**).
  - Autorización: `RolRuta.CONSULTAR_HISTORIAL` (coherente con `/api/v1/dashboard/*` y PWA Gerencia; hallazgo **M3**).
  - Respuesta: `200 OK` JSON array de `ItemEstadisticaMesoneroDto`.
- **Actualización de `RepositorioInformesJdbc.mesoneros(...)`:** migrar a la misma consulta canónica (excluyendo `FUSION_MESA`/`TRANSFERENCIA_ITEMS`, descontando cortesías, `LEFT JOIN mesoneros`, incluyendo mesoneros con solo anulaciones reales).

### 2.4 Cliente HTTP y Monolítico (`restaurante-swing` + `src/`)
- **`ClienteHttpBackend`:** `listarEstadisticasMesoneros(String bearerToken, LocalDate desde, LocalDate hasta)` → `GET api/v1/dashboard/estadisticas-mesoneros[?desde=...&hasta=...]`.
- **`AdaptadorOperacionHttp`:** `listarEstadisticasMesoneros(LocalDate desde, LocalDate hasta)`.
- **`ClienteRepositorio`:** `default List<ItemEstadisticaMesoneroDto> listarEstadisticasMesoneros(LocalDate desde, LocalDate hasta)` implementado en:
  - `ClienteDao` (monolítico JDBC con la SQL canónica).
  - `Sistema.crearClienteRepositorioRemoto` (delegando en `adaptador.listarEstadisticasMesoneros(desde, hasta)`).
  - `ClienteRepositorioMemoria` en tests (con setter configurable para pruebas UI sin BD; hallazgo **B2**).

### 2.5 Interfaz Swing (`Sistema.java` — Dashboard → *Rendimiento* → *Mesoneros*)
1. **Propiedad exclusiva sin race conditions (hallazgo C3):**
   - **Retirar** el bloque viejo `Sistema.java:10993-11034` en `mostrarDashboardEnPantalla` y los `setText` de `lblTopMesoneroDestacado` / `lblMesonerosTotalUsd` / `lblMesonerosTotalPedidos` en `cargarDashboardYClientes` (`10815-10817`) y `mostrarErrorDashboard` (`11113-11115`).
   - `tableMesonerosDashboard` y sus 3 KPIs pertenecen exclusivamente a `cargarEstadisticasMesonerosPorPeriodo()` con contador monótono `versionEstadisticasMesoneros` y `SwingWorker` fuera del EDT.
2. **Eliminar configuración duplicada de columnas (hallazgo A4):**
   - Quitar la llamada duplicada de 4 columnas en `Sistema.java:1446`.
   - Configurar los 6 anchos proporcionales en `initDashboardYClientes` (`10125`) y re-escalar en `aplicarEscalaTextoSistema()`.
3. **Barra de filtros compacta y responsive sin solapes a `1024×640@150%` (hallazgo A3):**
   - Contenedor `NORTH` con `WrapLayout(FlowLayout.LEFT, 6, 4)`:
     - Combo `comboPeriodoMesoneros` (`PeriodoEstadisticaMesonero`: Hoy, Ayer, Esta semana, Últimos 7 días, Este mes, Últimos 30 días, Este año, Histórico (todo), Personalizado).
     - Accesos rápidos compactos: **Hoy**, **Semana**, **Mes**, **Histórico** (4 botones en vez de 8, excluidos de `ANCHO_BOTON_ESTANDAR` y medidos con `AjusteTextoUi.ajustarBotonAlTexto(b, 56, 30)` en `aplicarEscalaTextoSistema()`).
     - Spinners `spinnerDesdeMesoneros` / `spinnerHastaMesoneros` visibles **solo** cuando se selecciona *Personalizado*.
     - Botones compactos **Ver**, **PDF** y **CSV** (también medidos con `AjusteTextoUi.ajustarBotonAlTexto(b, 54, 30)`).
     - Etiqueta de período activo (`lblPeriodoMesonerosActivo`) con truncado seguro.
   - Ancho de `pnlKpisMesoneros` ajustado a `260 px` (en lugar de `320 px`) para dar aire a la tabla de 6 columnas incluso a `1024×640@150%`.
4. **Tabla `tableMesonerosDashboard` tipada (hallazgo B2):**
   - 6 columnas en `DefaultTableModel`:
     - Col 0: `String` — `Mesonero / Atención`
     - Col 1: `Integer` — `Facturas`
     - Col 2: `Integer` — `Anuladas`
     - Col 3: `BigDecimal` — `Total ($)` (renderer `$ #,##0.00`, alineado derecha)
     - Col 4: `BigDecimal` — `Total (Bs.)` (renderer `Bs. #,##0.00`, alineado derecha)
     - Col 5: `BigDecimal` — `Ticket Prom. ($)` (renderer `$ #,##0.00`, alineado derecha)
   - `TableRowSorter` habilitado con ordenamiento numérico real (no lexicográfico).
5. **KPIs seguros contra HTML Injection (hallazgos A2 y M1):**
   - Todo texto dinámico (`nombre`, `etiquetaPeriodo`) se escapa obligatoriamente con `escapeHtml(...)`.
   - **MESONERO DESTACADO:** prioriza `esMesoneroAsignado == true` con mayor `totalUsd` (y desempate por `pedidos`); solo si no hay ningún mesonero asignado muestra el líder general o `"—"`.
   - **VENTAS DEL PERÍODO:** total neto USD + Bs. + ticket promedio global (y sublínea de cortesías si `cortesiasUsd > 0`).
   - **GESTIÓN DEL EQUIPO:** total facturas finalizadas + anuladas reales del período.
6. **Activación, RBAC y E2E (hallazgos A5 y M3):**
   - Guarda defensiva `politicaAcceso.permite(PoliticaAcceso.Accion.CONSULTAR_HISTORIAL)` al cargar y al exportar PDF/CSV.
   - Período inicial predeterminado: **`ESTE_MES`** (muestra resultados útiles de inmediato en operación real y E2E, con acceso 1-clic a *Hoy*, *Semana*, *Histórico* y el resto de períodos en el combo).
   - `ChangeListener` en `tabDashboardInterno` (al activar *Rendimiento*) y en `tabLeftDashboard` (al activar *Mesoneros*), además de invocarse al refrescar `cargarDashboardYClientes()`.
7. **Exportación PDF y CSV fuera del EDT (hallazgo M5):**
   - **PDF:** `GeneradorPdfReportesOperativos.generarEstadisticasMesoneros(...)` en `SwingWorker` (monolítico y remoto).
   - **CSV:** `GeneradorCsvEstadisticasMesoneros` usando `SanitizadorCsv` (UTF-8 con BOM, `;`, neutralización completa) escrito en `SwingWorker` tras `JFileChooser`.
8. **Ampliación de `SolapesUiMatrizTest` (hallazgo A3):**
   - Ampliar `auditarSubTabs` para recorrer también las sub-pestañas internas de `tabLeftDashboard` (`"Top Platos"` y `"Mesoneros"`) en `1024×640@150%`, `1366×768@150%` y `1366×768@100%`.

---

## 3. Tareas Ordenadas (TDD Estricto)

### Task 1 — Contratos compartidos y sanitizador CSV (`restaurante-shared`)
- **Crear:**
  - `restaurante-shared/src/main/java/com/restaurante/shared/dto/ItemEstadisticaMesoneroDto.java`
  - `restaurante-shared/src/main/java/com/restaurante/shared/dto/PeriodoEstadisticaMesonero.java`
  - `restaurante-shared/src/main/java/com/restaurante/shared/informes/SanitizadorCsv.java`
  - `restaurante-shared/src/test/java/com/restaurante/shared/dto/EstadisticaMesoneroDtoTest.java`
- **Modificar:**
  - `restaurante-backend/src/main/java/com/restaurante/backend/informes/GeneradorCsvInforme.java` (delegar en `SanitizadorCsv`).
- **TDD:** normalización escala 2 `HALF_UP`, `ticketPromedioUsd` (con 0 y >0 pedidos), rangos de los 9 períodos (incl. lunes de semana, cambio de año, año bisiesto, `HISTORICO` → `null/null`), y sanitización CSV con `=`, `+`, `-`, `@`, `|`, `\t`, `\r`, `\n` y espacios iniciales (`"  =1+1"`).
- **Verificación:** `./mvnw -q -pl restaurante-shared test`

### Task 2 — Backend JDBC, Servicio, Endpoint HTTP e Informe unificado (`restaurante-backend`)
- **Modificar:**
  - `restaurante-backend/src/main/java/com/restaurante/backend/operacion/RepositorioOperacionBackend.java`
  - `restaurante-backend/src/main/java/com/restaurante/backend/operacion/RepositorioOperacionJdbc.java`
  - `restaurante-backend/src/main/java/com/restaurante/backend/operacion/ServicioOperacionBackend.java`
  - `restaurante-backend/src/main/java/com/restaurante/backend/http/ControladorOperacionHttp.java`
  - `restaurante-backend/src/main/java/com/restaurante/backend/informes/RepositorioInformesJdbc.java` (unificar `mesoneros(...)` a la misma SQL canónica: sin falsas anulaciones `FUSION_MESA`/`TRANSFERENCIA_ITEMS`, neto de cortesías, `LEFT JOIN mesoneros`, incluye solo-anulados).
- **Crear tests TDD:**
  - `restaurante-backend/src/test/java/com/restaurante/backend/operacion/EstadisticasMesonerosBackendTest.java` (validaciones 400: una sola fecha, `desde > hasta`, > 366 días, histórico `null/null`, no rechazo por fecha local vs UTC).
  - `restaurante-backend/src/test/java/com/restaurante/backend/http/ControladorOperacionHttpEstadisticasMesonerosTest.java` (401 sin token, 403 sin `CONSULTAR_HISTORIAL`, 400 fechas inválidas, 200 JSON con rango e histórico).
  - Ampliar `RepositorioOperacionJdbcIT` (MySQL 8.4 efímero 3307): fronteras `00:00:01` y `23:59:59`, `FUSION_MESA` y `TRANSFERENCIA_ITEMS` excluidos de `anuladas`, anulación real contada, cortesía descontada de ventas netas, renombrado de mesonero consolidado por `id_mesonero`, mesonero con solo anulaciones reales visible.
- **Verificación:** `./mvnw -q -pl restaurante-backend -am test` (+ IT MySQL 3307).

### Task 3 — Monolítico JDBC + Cliente HTTP Swing (`src/` + `restaurante-swing`)
- **Modificar:**
  - `src/Modelo/ClienteRepositorio.java`
  - `src/Modelo/ClienteDao.java` (`listarEstadisticasMesoneros(LocalDate desde, LocalDate hasta)` con la misma SQL canónica y `ps.setObject(..., LocalDate)`).
  - `restaurante-swing/src/main/java/com/restaurante/swing/cliente/ClienteHttpBackend.java`
  - `restaurante-swing/src/main/java/com/restaurante/swing/cliente/AdaptadorOperacionHttp.java`
  - `restaurante-swing/src/test/java/Modelo/ClienteRepositorioMemoria.java` (soporte `listarEstadisticasMesoneros`).
- **Crear test TDD:**
  - `restaurante-swing/src/test/java/com/restaurante/swing/cliente/EstadisticasMesonerosHttpTest.java` (query params con rango e histórico, Bearer token, deserialización de todos los campos).
- **Verificación:** `./mvnw -q -pl restaurante-swing -am -Dtest=EstadisticasMesonerosHttpTest -Dsurefire.failIfNoSpecifiedTests=false test`

### Task 4 — Exportación PDF y CSV local (`src/` + `restaurante-swing`)
- **Modificar:**
  - `src/Servicio/GeneradorPdfReportesOperativos.java` (`generarEstadisticasMesoneros(...)`)
- **Crear:**
  - `src/Servicio/GeneradorCsvEstadisticasMesoneros.java` (usando `SanitizadorCsv` de `restaurante-shared`)
  - `restaurante-swing/src/test/java/Servicio/ExportacionEstadisticasMesonerosTest.java` (verifica PDF no vacío y legible con PDFBox + CSV con BOM, `;`, totales y neutralización de `=CMD`, `|calc`, `"  +1+1"`).
- **Verificación:** `./mvnw -q -pl restaurante-swing -am -Dtest=ExportacionEstadisticasMesonerosTest -Dsurefire.failIfNoSpecifiedTests=false test`

### Task 5 — UI Dashboard *Atención por Mesonero* + `SolapesUiMatrizTest` (`src/Vista/Sistema.java`)
- **Modificar:**
  - `src/Vista/Sistema.java`:
    - Retirar código obsoleto de `tableMesonerosDashboard` / KPIs en `mostrarDashboardEnPantalla` (`10993-11034`), `cargarDashboardYClientes` (`10815-10817`), `mostrarErrorDashboard` (`11113-11115`) y configuración duplicada de 4 columnas (`1446`).
    - Construir barra compacta `WrapLayout` con combo de 9 períodos, 4 botones rápidos (*Hoy / Semana / Mes / Histórico*), spinners condicionales (*Personalizado*), botones *Ver / PDF / CSV* excluidos de `ANCHO_BOTON_ESTANDAR` y re-medidos con `AjusteTextoUi` en `aplicarEscalaTextoSistema()`.
    - Tabla de 6 columnas tipadas (`String`, `Integer`, `Integer`, `BigDecimal`, `BigDecimal`, `BigDecimal`) con `TableRowSorter` y renderers de moneda alineados a la derecha.
    - KPIs con `escapeHtml(...)`, líder priorizando `esMesoneroAsignado`, visibilidad de cortesías y anulaciones.
    - `cargarEstadisticasMesonerosPorPeriodo()` con `versionEstadisticasMesoneros`, guarda RBAC `CONSULTAR_HISTORIAL`, `SwingWorker` fuera del EDT y `ChangeListener` en `tabDashboardInterno` / `tabLeftDashboard`.
    - Exportación PDF y CSV en `SwingWorker` en ambos modos (monolítico y remoto).
  - `restaurante-swing/src/test/java/Vista/SolapesUiMatrizTest.java`: incluir sub-pestañas de `tabLeftDashboard` (`"Top Platos"` y `"Mesoneros"`).
- **Crear test TDD UI (`Xvfb`):**
  - `restaurante-swing/src/test/java/Vista/DashboardMesonerosPeriodoUiTest.java`:
    - Cambio de período (*Hoy*, *Esta semana*, *Este mes*, *Histórico*, *Personalizado*) invoca con el rango exacto y actualiza tabla + KPIs.
    - Ordenamiento numérico en `TableRowSorter` (`100.00 > 25.00`).
    - Escape HTML con nombre `"Ana & <Luis>"` en `lblTopMesoneroDestacado`.
    - Validación en UI de rango inválido (`desde > hasta`) sin disparar consulta.
    - Verificación con `DetectorSolapesUi` en `1024×640@150%` y `1366×768@100%`.
- **Verificación:** `xvfb-run -a ./mvnw -pl restaurante-swing -am -Dtest="DashboardMesonerosPeriodoUiTest,SolapesUiMatrizTest" -Dsurefire.failIfNoSpecifiedTests=false test`

### Task 6 — Verificación integral, JaCoCo, Ant y Redteam de cierre
- Correr suite enfocada de los 3 módulos afectados (`restaurante-shared`, `restaurante-backend`, `restaurante-swing`) con JaCoCo regenerado y sin regresión de cobertura.
- Compilar Ant (`ant -q compile jar`) y verificar `0` referencias `com/mysql/` en `restaurante-swing/target/*swing*.jar` y `dist/RestauranteCliente.jar`.
- Verificar sincronización BD ↔ Java en MySQL 8.4 efímero (`3307`).
