# Operaciones de Mesa (1/5): Cambiar de Mesa — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Permitir trasladar una cuenta `PENDIENTE` de una mesa a otra mesa libre (misma sala u otra) exclusivamente desde Swing con permiso `OPERAR_MESAS`, paridad monolítico/backend, auditoría en BD y ticket corto opcional de aviso a cocina/barra (checkbox marcado por defecto).

**Architecture:** Enfoque A — mutación atómica in-place sobre `pedidos` (`id_sala`, `num_mesa`, `version_precio + 1`) con bloqueo `FOR UPDATE`, validación de `bloqueo-cobro` (`lock.cobro.pedido.<id>`) y unicidad reforzada por `uq_pedidos_mesa_pendiente`, sin migración de BD (`VERSION_ESQUEMA = 27`). Flujo completo `restaurante-shared` (DTOs + permiso) → `restaurante-backend` (`POST /api/v1/pedidos/{id}/cambiar-mesa`) + `PedidosDao` monolítico → `AdaptadorPedidosHttp`/`PedidosControlador` → `ServicioComandaCocina` (aviso corto asíncrono) + `DialogoCambiarMesa` / menú *"Operaciones de mesa"* en Swing.

**Tech Stack:** Java 21, Maven 4 módulos (`restaurante-shared`, `restaurante-backend`, `restaurante-swing`, `restaurante-launcher`), Javalin, Jackson, JDBC/MySQL 8.4, Swing, JUnit 5, AssertJ, JaCoCo, PAL (`codereview`/`challenge`).

**Spec:** [2026-12-28-operaciones-mesa-cambio-mesa-design.md](../specs/2026-12-28-operaciones-mesa-cambio-mesa-design.md)

## Global Constraints

- **Sin migración de BD:** se mantiene `VERSION_ESQUEMA = 27`; cero DDL nuevo.
- **Solo Swing:** prohibido exponer endpoints o botones de operaciones de mesa en `ServidorRestTablets` (PWA de mesoneros).
- **Cero JDBC en cliente separado:** tras `./mvnw package`, `unzip -l restaurante-swing/target/*Cliente*.jar | grep com/mysql/` debe ser vacío.
- **Sin impacto contable ni de stock:** cambiar de mesa no modifica `detalle_pedidos`, `inventario_movimientos`, `comandas_marchas`, totales ni Cierre Z.
- **EDT libre:** toda carga de mesas libres, traslado de mesa e impresión de aviso en Swing corre fuera del EDT (`SwingWorker` / `imprimirAvisoCambioMesaAsync`).
- **JaCoCo obligatorio:** regenerar reporte con `./mvnw -Djacoco.append=false test` sin bajar cobertura de los paquetes tocados.
- **Revisión adversarial con PAL:** auditar concurrencia, permisos, sincronización BD ↔ Java y paridad monolítico/separado antes del cierre.

## Review Focus

1. **Lease de cobro vencido vs vigente:** un registro `lock.cobro.pedido.<id>` con timestamp vencido (`ahora - ts >= 180_000 ms`) o corrupto no debe bloquear indefinidamente el cambio de mesa, mientras que uno vigente (`ahora - ts < 180_000 ms`) sí debe rechazarlo con `409` (pinneado en Task 2 y Task 3).
2. **Carrera concurrente hacia la misma mesa libre:** dos cajas intentando mover dos cuentas distintas a la misma mesa destino simultáneamente — la segunda debe recibir conflicto `409` limpio (capturando `SQLIntegrityConstraintViolationException` de `uq_pedidos_mesa_pendiente`) y nunca un `500` ni corrupción parcial (pinneado en Task 2 y Task 3).
3. **Pedido sin comandas enviadas (o con destinos mixtos COCINA + BARRA):** cuando el pedido no tiene comandas/ítems con `enviar_cocina = 1`, el diálogo debe mostrar el checkbox deshabilitado y no imprimir; cuando tiene ítems de `COCINA` y `BARRA`, el aviso se despacha a ambos destinos (pinneado en Task 4 y Task 5).
4. **Fallo de impresora tras cambio confirmado en BD:** si `ServicioComandaCocina` falla al imprimir el aviso, el traslado en BD **no** se revierte; la UI actualiza el mapa de mesas igualmente y muestra un aviso claro de que la mesa se movió pero el ticket no pudo imprimirse (pinneado en Task 4 y Task 5).
5. **Autorización estricta en backend y monolito:** un `Mesonero` o `Cocinero` sin permiso `OPERAR_MESAS` debe recibir `403` en `POST /api/v1/pedidos/{id}/cambiar-mesa` y `ErrorAplicacionException` de autorización en `PedidosControlador`, además de no ver el menú en Swing (pinneado en Task 1, Task 2 y Task 3).

---

### Task 1: Permiso `OPERAR_MESAS` y contratos DTO en `restaurante-shared` + políticas de acceso

**Files:**
- Create: `restaurante-shared/src/main/java/com/restaurante/shared/dto/SolicitudCambiarMesaDto.java`
- Create: `restaurante-shared/src/main/java/com/restaurante/shared/dto/ResultadoCambiarMesaDto.java`
- Modify: `restaurante-shared/src/main/java/com/restaurante/shared/seguridad/CatalogoRolesPermisos.java`
- Modify: `src/Servicio/PoliticaAcceso.java`
- Modify: `src/Servicio/ConfiguracionAccesosServicio.java`
- Modify: `restaurante-backend/src/main/java/com/restaurante/backend/http/RolRuta.java`
- Create: `restaurante-shared/src/test/java/com/restaurante/shared/dto/CambioMesaDtoTest.java`
- Modify/Verify: `restaurante-shared/src/test/java/com/restaurante/shared/seguridad/CatalogoRolesPermisosTest.java` (o crear test focal si no existe)

**Interfaces:**
- Produces:
  - `CatalogoRolesPermisos` acción `"OPERAR_MESAS"` (`soloAdministrador = false`).
  - `PoliticaAcceso.Accion.OPERAR_MESAS("Operaciones de mesa", "Pedidos")`.
  - `ConfiguracionAccesosServicio.permisosPredeterminados(rol)`: incluye `OPERAR_MESAS` para `Administrador`, `Cajero` y `Maitre`; excluida por defecto para `Mesonero`, `Cocinero`, `Asistente` y `Host`.
  - `RolRuta.OPERAR_MESAS("OPERAR_MESAS")`.
  - `record SolicitudCambiarMesaDto(int idSalaDestino, int numeroMesaDestino, int versionEsperada, String motivo)` con validación/normalización (`motivo` opcional recortado a 200 chars; `idSalaDestino > 0`, `numeroMesaDestino > 0`, `versionEsperada > 0`).
  - `record ResultadoCambiarMesaDto(int idPedido, int idSalaOrigen, String nombreSalaOrigen, int numeroMesaOrigen, int idSalaDestino, String nombreSalaDestino, int numeroMesaDestino, int nuevaVersion, String nombreMesonero, String motivo, boolean tieneComandasEnviadas, List<String> destinosCocinaAfectados)` con copia defensiva inmutable de `destinosCocinaAfectados`.

- [ ] **Step 1: Write failing tests for `OPERAR_MESAS` and DTOs**
  - En `CambioMesaDtoTest`: probar round-trip JSON Jackson de `SolicitudCambiarMesaDto` y `ResultadoCambiarMesaDto`, recorte de `motivo` nulo/blanco y rechazo de `idSalaDestino <= 0`, `numeroMesaDestino <= 0`, `versionEsperada <= 0` y `motivo > 200` caracteres; probar que `CatalogoRolesPermisos.acciones()` contiene `"OPERAR_MESAS"` con `claveConfiguracion("Maitre", "OPERAR_MESAS") == "seguridad.rol.maitre.operar_mesas"`.
- [ ] **Step 2: Run shared tests to verify RED**
  - Run: `./mvnw -q -pl restaurante-shared test -Dtest=CambioMesaDtoTest`
  - Expected: FAIL (clases y acción inexistentes).
- [ ] **Step 3: Implement DTOs and `OPERAR_MESAS` across shared, PoliticaAcceso, ConfiguracionAccesosServicio and RolRuta**
  - Crear `SolicitudCambiarMesaDto` y `ResultadoCambiarMesaDto` en `com.restaurante.shared.dto`.
  - Registrar `OPERAR_MESAS` en `CatalogoRolesPermisos`, `PoliticaAcceso.Accion`, `ConfiguracionAccesosServicio` (predeterminado en `Administrador`, `Cajero`, `Maitre`) y `RolRuta`.
- [ ] **Step 4: Run shared + backend compile/tests to verify GREEN**
  - Run: `./mvnw -q -pl restaurante-shared test`
  - Expected: PASS (0 fallos).
- [ ] **Step 5: Commit Task 1**
  - Commit en `main`: `feat(shared): agregar permiso OPERAR_MESAS y DTOs de cambio de mesa`

---

### Task 2: Transacción JDBC, servicio y endpoint HTTP en `restaurante-backend`

**Files:**
- Modify: `restaurante-backend/src/main/java/com/restaurante/backend/pedidos/RepositorioPedidosBackend.java`
- Modify: `restaurante-backend/src/main/java/com/restaurante/backend/pedidos/RepositorioPedidosJdbc.java`
- Modify: `restaurante-backend/src/main/java/com/restaurante/backend/pedidos/ServicioPedidosBackend.java`
- Modify: `restaurante-backend/src/main/java/com/restaurante/backend/http/ControladorPedidosHttp.java`
- Modify: `restaurante-backend/src/test/java/com/restaurante/backend/pedidos/ServicioPedidosBackendTest.java`
- Create: `restaurante-backend/src/test/java/com/restaurante/backend/http/ControladorPedidosCambioMesaHttpTest.java`
- Modify: `restaurante-backend/src/test/java/com/restaurante/backend/pedidos/RepositorioPedidosJdbcIT.java`

**Interfaces:**
- Consumes: `SolicitudCambiarMesaDto`, `ResultadoCambiarMesaDto`, `RolRuta.OPERAR_MESAS` (Task 1).
- Produces:
  - `RepositorioPedidosBackend.cambiarMesa(int idPedido, SolicitudCambiarMesaDto solicitud, String actor)` → `ResultadoCambiarMesaDto` (default lanza `SERVICIO_NO_DISPONIBLE`).
  - `ServicioPedidosBackend.cambiarMesa(int idPedido, SolicitudCambiarMesaDto solicitud, String actor)` → `ResultadoCambiarMesaDto`.
  - Endpoint `POST /api/v1/pedidos/{id}/cambiar-mesa` protegido por `RolRuta.OPERAR_MESAS`, devuelve `200` con `ResultadoCambiarMesaDto`.

- [ ] **Step 1: Write failing unit & HTTP tests in `restaurante-backend`**
  - En `ServicioPedidosBackendTest`: validar delegación al repositorio, rechazo de `idPedido <= 0`, `solicitud == null`, `actor` vacío.
  - En `ControladorPedidosCambioMesaHttpTest`: probar `200 OK` con rol `Maitre`/`Administrador`, `403 FORBIDDEN` con `Mesonero` sin `OPERAR_MESAS`, `400` con destino inválido y `409` ante conflicto de mesa ocupada o bloqueo de cobro.
- [ ] **Step 2: Run backend unit tests to verify RED**
  - Run: `./mvnw -q -pl restaurante-backend test -Dtest=ServicioPedidosBackendTest,ControladorPedidosCambioMesaHttpTest`
  - Expected: FAIL.
- [ ] **Step 3: Implement `cambiarMesa` in `RepositorioPedidosBackend`, `RepositorioPedidosJdbc`, `ServicioPedidosBackend` and `ControladorPedidosHttp`**
  - En `RepositorioPedidosJdbc.cambiarMesa`:
    1. Transacción `autoCommit=false`, `SELECT ... FROM pedidos WHERE id = ? FOR UPDATE`.
    2. Validar existencia (`404`), `PENDIENTE` y `cerrada_en IS NULL` (`409`), `version_precio == versionEsperada` (`409`), destino distinto a origen (`400`).
    3. Consultar `configuracion_sistema` por `lock.cobro.pedido.<idPedido>`: parsear timestamp (4º segmento separado por `|`); si existe y `System.currentTimeMillis() - ts < 180_000L`, lanzar `ExcepcionApi(CONFLICTO, ...)` (`409`). Si está vencido o malformado, permitir continuar.
    4. Consultar sala destino (`SELECT id, nombre, mesas FROM salas WHERE id = ?`): validar existencia y `1 <= numeroMesaDestino <= mesas` (`400`).
    5. Consultar ocupación en `(idSalaDestino, numeroMesaDestino)` y ejecutar `UPDATE pedidos SET id_sala = ?, num_mesa = ?, version_precio = version_precio + 1 WHERE id = ? AND estado = 'PENDIENTE' AND cerrada_en IS NULL AND version_precio = ?` capturando `SQLIntegrityConstraintViolationException` como `409`.
    6. Insertar en `auditoria_pedidos` (`accion = 'CAMBIO_MESA'`, `motivo = "<SalaOrig> M-<N> -> <SalaDest> M-<M>" + (motivo opcional)`).
    7. Consultar si tiene comandas enviadas (`comandas_marchas` o `detalle_pedidos.enviar_cocina = 1`) y destinos V26 distintos (`COALESCE(NULLIF(TRIM(p.destino_cocina), ''), 'COCINA')`).
    8. `commit()` y retornar `ResultadoCambiarMesaDto`.
- [ ] **Step 4: Run backend unit tests to verify GREEN**
  - Run: `./mvnw -q -pl restaurante-backend test -Dtest=ServicioPedidosBackendTest,ControladorPedidosCambioMesaHttpTest`
  - Expected: PASS.
- [ ] **Step 5: Write & run integration tests in `RepositorioPedidosJdbcIT` against ephemeral MySQL 3307**
  - Casos: cambio misma sala, cambio entre salas, mesa ocupada (`409`), versión desactualizada (`409`), bloqueo de cobro vigente (`409`) vs vencido (`200`), pedido finalizado (`409`), auditoría `CAMBIO_MESA` persistida, `inventario_movimientos` y `comandas_marchas` intactos, `destinosCocinaAfectados` detectados.
  - Levantar compose efímero explícito (`docker compose -f docker-compose.integration.yml -p qa_cambio_mesa up -d`), correr `./mvnw -pl restaurante-backend test-compile failsafe:integration-test -Dit.test=RepositorioPedidosJdbcIT ...` (o comando IT del repo), y bajar con `down --volumes`.
  - Expected: PASS y limpieza completa de contenedores/volúmenes.
- [ ] **Step 6: Commit Task 2**
  - Commit en `main`: `feat(backend): implementar cambio de mesa transaccional y endpoint HTTP`

---

### Task 3: Persistencia monolítica y cliente HTTP en Swing

**Files:**
- Modify: `src/Modelo/PedidosRepositorio.java`
- Modify: `src/Modelo/PedidosDao.java`
- Modify: `src/Servicio/PedidosServicio.java`
- Modify: `src/Controlador/PedidosControlador.java`
- Modify: `restaurante-swing/src/main/java/com/restaurante/swing/cliente/ClienteHttpBackend.java`
- Modify: `restaurante-swing/src/main/java/com/restaurante/swing/cliente/AdaptadorPedidosHttp.java`
- Create: `restaurante-swing/src/test/java/com/restaurante/swing/cliente/AdaptadorPedidosCambioMesaHttpTest.java`
- Create: `restaurante-swing/src/test/java/Controlador/PedidosControladorCambioMesaTest.java`

**Interfaces:**
- Consumes: `SolicitudCambiarMesaDto`, `ResultadoCambiarMesaDto`, `PoliticaAcceso.Accion.OPERAR_MESAS` (Task 1), `POST /api/v1/pedidos/{id}/cambiar-mesa` (Task 2).
- Produces:
  - `PedidosRepositorio.cambiarMesa(int idPedido, SolicitudCambiarMesaDto solicitud, String actor)` → `ResultadoCambiarMesaDto` (default lanza `UnsupportedOperationException`).
  - `PedidosServicio.cambiarMesa(int idPedido, SolicitudCambiarMesaDto solicitud, String actor)` → `ResultadoCambiarMesaDto`.
  - `PedidosControlador.cambiarMesa(int idPedido, int idSalaDestino, int numeroMesaDestino, int versionEsperada, String motivo)` → `ResultadoCambiarMesaDto` (exige `PoliticaAcceso.Accion.OPERAR_MESAS`).
  - `ClienteHttpBackend.cambiarMesa(String bearerToken, int idPedido, SolicitudCambiarMesaDto solicitud)` → `ResultadoCambiarMesaDto`.

- [ ] **Step 1: Write failing tests for `AdaptadorPedidosHttp` and `PedidosControlador`**
  - `AdaptadorPedidosCambioMesaHttpTest`: servidor HTTP embebido verifica `POST /api/v1/pedidos/42/cambiar-mesa`, header Bearer, deserialización de `ResultadoCambiarMesaDto`, y propagación de `409`/`403` como `ErrorAplicacionException`.
  - `PedidosControladorCambioMesaTest`: verifica que `Maitre`/`Cajero`/`Administrador` con `OPERAR_MESAS` ejecuta el traslado y `Mesonero` sin permiso lanza `ErrorAplicacionException` de autorización antes de tocar el repositorio.
- [ ] **Step 2: Run tests to verify RED**
  - Run: `./mvnw -q -pl restaurante-swing test -Dtest=AdaptadorPedidosCambioMesaHttpTest,PedidosControladorCambioMesaTest`
  - Expected: FAIL.
- [ ] **Step 3: Implement monolith (`PedidosDao`/`PedidosServicio`/`PedidosControlador`) and HTTP adapter (`ClienteHttpBackend`/`AdaptadorPedidosHttp`)**
  - En `PedidosDao.cambiarMesa`: replicar exactamente las mismas invariantes transaccionales de `RepositorioPedidosJdbc.cambiarMesa` (bloqueo `FOR UPDATE`, `version_precio`, `lock.cobro.pedido.<id>`, rango de sala, `uq_pedidos_mesa_pendiente`, `auditoria_pedidos` `CAMBIO_MESA`, destinos V26).
  - En `PedidosControlador.cambiarMesa`: `exigirPermiso(PoliticaAcceso.Accion.OPERAR_MESAS)` y delegar en `PedidosServicio.cambiarMesa(...)` usando el nombre del usuario autenticado.
- [ ] **Step 4: Run tests to verify GREEN**
  - Run: `./mvnw -q -pl restaurante-swing test -Dtest=AdaptadorPedidosCambioMesaHttpTest,PedidosControladorCambioMesaTest`
  - Expected: PASS.
- [ ] **Step 5: Commit Task 3**
  - Commit en `main`: `feat(swing): cablear cambio de mesa en monolito y adaptador HTTP`

---

### Task 4: Ticket corto de aviso a cocina/barra en `ServicioComandaCocina`

**Files:**
- Modify: `src/Servicio/ServicioComandaCocina.java`
- Create: `restaurante-swing/src/test/java/Servicio/ServicioComandaCocinaAvisoCambioMesaTest.java`

**Interfaces:**
- Consumes: `ResultadoCambiarMesaDto` (Task 1).
- Produces:
  - `ServicioComandaCocina.formatearAvisoCambioMesa(ResultadoCambiarMesaDto resultado, String destino, String actor, LocalDateTime fechaHora)` → `String` (puro y determinista para pruebas).
  - `ServicioComandaCocina.imprimirAvisoCambioMesaAsync(ResultadoCambiarMesaDto resultado, String actor, Consumer<String> onError)` → `void` (despacha fuera del EDT a cada destino en `resultado.destinosCocinaAfectados()`, con fallback a `COCINA` si `tieneComandasEnviadas` y lista vacía; no imprime nada si `!resultado.tieneComandasEnviadas()`).

- [ ] **Step 1: Write failing tests for formatting and dispatch rules**
  - Probar que `formatearAvisoCambioMesa` incluye `*** CAMBIO DE MESA ***`, sala/mesa origen y destino, `Pedido #<id>`, mesonero, operador y motivo (cuando existe), y omite la línea de motivo cuando está vacío.
  - Probar que cuando `destinosCocinaAfectados` contiene `["COCINA", "BARRA"]`, resuelve ambos destinos; cuando `tieneComandasEnviadas == false`, no envía ningún trabajo de impresión; cuando el despachador falla, invoca `onError` sin lanzar excepción sin capturar.
- [ ] **Step 2: Run tests to verify RED**
  - Run: `./mvnw -q -pl restaurante-swing test -Dtest=ServicioComandaCocinaAvisoCambioMesaTest`
  - Expected: FAIL.
- [ ] **Step 3: Implement formatting and async dispatch in `ServicioComandaCocina`**
  - Reutilizar la resolución de impresora por destino V26 existente en `ServicioComandaCocina`.
- [ ] **Step 4: Run tests to verify GREEN**
  - Run: `./mvnw -q -pl restaurante-swing test -Dtest=ServicioComandaCocinaAvisoCambioMesaTest`
  - Expected: PASS.
- [ ] **Step 5: Commit Task 4**
  - Commit en `main`: `feat(cocina): agregar ticket corto de aviso por cambio de mesa`

---

### Task 5: UI Swing — `DialogoCambiarMesa` y menú *"Operaciones de mesa"*

**Files:**
- Create: `src/Vista/DialogoCambiarMesa.java`
- Modify: `src/Vista/PanelAtencionMesasSplit.java`
- Modify: `src/Vista/Sistema.java`
- Create: `restaurante-swing/src/test/java/Vista/DialogoCambiarMesaUiTest.java`

**Interfaces:**
- Consumes: `PedidosControlador.cambiarMesa(...)` (Task 3), `ServicioComandaCocina.imprimirAvisoCambioMesaAsync(...)` (Task 4), `PoliticaAcceso.Accion.OPERAR_MESAS` (Task 1).
- Produces:
  - `DialogoCambiarMesa` (modal Swing, sin lógica JDBC ni llamadas en el EDT; acepta callbacks/proveedores inyectables para pruebas limpias).
  - Menú/botón **"Operaciones de mesa ▾"** (con *"Cambiar de mesa..."*) en `PanelAtencionMesasSplit` y menú contextual (clic derecho en mesa ocupada) en `Sistema.mostrarPanelMesas` / `PanelAtencionMesasSplit`, visible/habilitado solo si `politicaAcceso.permite(OPERAR_MESAS)`.

- [ ] **Step 1: Write failing UI tests in `DialogoCambiarMesaUiTest`**
  - Verificar: muestra origen correcto; lista **solo mesas libres** de la sala seleccionada (excluye ocupadas y la propia mesa origen); si una sala no tiene mesas libres muestra mensaje y deshabilita botón Confirmar; checkbox **"Avisar a cocina/barra (imprimir ticket)"** está **marcado por defecto** cuando `tieneComandasEnviadas == true` y **deshabilitado/desmarcado** con tooltip cuando `tieneComandasEnviadas == false`; confirmar invoca la acción fuera del EDT y expone el `ResultadoCambiarMesaDto`; si la impresión falla, notifica advertencia sin marcar el traslado como fallido; si el backend/DAO devuelve conflicto, muestra error y mantiene el diálogo abierto.
- [ ] **Step 2: Run UI tests to verify RED**
  - Run: `./mvnw -q -pl restaurante-swing test -Dtest=DialogoCambiarMesaUiTest`
  - Expected: FAIL.
- [ ] **Step 3: Implement `DialogoCambiarMesa` and wire entry points in `PanelAtencionMesasSplit` and `Sistema`**
  - Respetar Matisse (no regenerar `Sistema.form`).
  - Al confirmar traslado exitoso: refrescar mapa de mesas (origen libre, destino ocupada), mover la selección activa al pedido en la mesa destino y disparar `imprimirAvisoCambioMesaAsync` solo si el checkbox está marcado.
- [ ] **Step 4: Run UI tests to verify GREEN**
  - Run: `./mvnw -q -pl restaurante-swing test -Dtest=DialogoCambiarMesaUiTest`
  - Expected: PASS.
- [ ] **Step 5: Commit Task 5**
  - Commit en `main`: `feat(ui): agregar dialogo y menu Operaciones de mesa para cambiar de mesa`

---

### Task 6: Revisión adversarial con PAL, gates completos y cierre de Entrega #1

**Files:**
- Modify: `AGENTS.md` (actualizar checkboxes y tabla de avance de #1)
- Modify: `bitacora-contexto-produccion.md` (snapshot con comandos, archivos y resultados verificados)

- [ ] **Step 1: Ejecutar revisión adversarial con PAL (`codereview` / `challenge`)**
  - Revisar todo el diff de Tasks 1–5 con `pal` buscando: condiciones de carrera, fugas de transacción, bypass de permiso `OPERAR_MESAS`, discrepancias monolito ↔ backend, bloqueos en EDT, y fugas de JDBC en cliente separado.
  - Corregir con ciclo TDD cualquier hallazgo válido antes de continuar.
- [ ] **Step 2: Ejecutar suite Maven completa con JaCoCo limpio y empaquetado**
  - Run: `./mvnw -Djacoco.append=false test && ./mvnw -q -DskipTests package`
  - Verificar `0` fallos, sin caída de cobertura en paquetes tocados, y `unzip -l restaurante-swing/target/*Cliente*.jar | grep com/mysql/` vacío.
- [ ] **Step 3: Ejecutar verificación Ant compile/jar (monolito legado)**
  - Run: `ant -q compile jar`
  - Expected: BUILD SUCCESSFUL.
- [ ] **Step 4: Actualizar `AGENTS.md`, `bitacora-contexto-produccion.md`, Graphify y commitear cierre**
  - Marcar Entrega #1 como **Hecho** en `AGENTS.md`.
  - Ejecutar `GRAPHIFY_BACKEND=none graphify update .` tras commit.
