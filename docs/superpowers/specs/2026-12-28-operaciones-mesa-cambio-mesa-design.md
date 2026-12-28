# Diseño — Operaciones de Mesa (1/5): Cambiar de Mesa

**Fecha:** 2026-12-28  
**Hoja de ruta general (una a una, solo Swing):**
1. **Cambiar de mesa** *(este documento)*
2. Unir / fusionar mesas
3. Transferir ítems entre mesas
4. Dividir cuenta (split check)
5. Cambiar / reasignar mesonero

---

## 1. Intención y por qué

Durante el servicio es habitual que un grupo de comensales se mude a otra mesa (por espacio, clima, ruido, o al pasar de barra a salón). Hoy el sistema no permite trasladar una cuenta `PENDIENTE` de una mesa a otra sin anular y recapturar el consumo, lo cual rompe la trazabilidad, el inventario (descontado en comanda) y confunde a cocina/barra.

Esta primera entrega agrega **Cambiar de mesa** y establece la base común (permiso dedicado, menú de *"Operaciones de mesa"* y patrón transaccional Shared → Backend → Swing) sobre la cual se construirán las operaciones 2 a 5.

## 2. Alcance, no-objetivos y anti-objetivos

### Objetivos (In-Scope)
- Permitir trasladar un pedido `PENDIENTE` de su `(id_sala, num_mesa)` actual a otra mesa **libre** (`1..salas.mesas`), en la misma sala o en otra sala (ej. Barra → Salón).
- Restringir la operación exclusivamente al cliente **Swing** (caja, gerencia o responsables autorizados como Maître / Capitán de meseros) mediante un permiso dedicado `OPERAR_MESAS`.
- Garantizar paridad entre **modo monolítico** (`PedidosDao`) y **modo separado** (`restaurante-backend` HTTP + `AdaptadorPedidosHttp` sin JDBC en cliente).
- Garantizar concurrencia segura: transacción con `FOR UPDATE`, validación de `version_precio`, rechazo si hay bloqueo de cobro activo (`GestorBloqueoCobro`), y unicidad reforzada por `uq_pedidos_mesa_pendiente`.
- Registrar trazabilidad completa en `auditoria_pedidos` (`accion = 'CAMBIO_MESA'`, origen → destino, motivo opcional, actor).
- Ofrecer aviso impreso corto a cocina/barra mediante un **checkbox marcado por defecto** (*"Avisar a cocina/barra (imprimir ticket)"*) cuando el pedido ya tenga ítems enviados a cocina/barra, respetando destinos V26 (`COCINA`/`BARRA`). El KDS se actualiza automáticamente al leer `pedidos`.

### No-objetivos (Out-of-Scope en esta entrega)
- Operaciones 2 a 5 (unir, transferir ítems, dividir cuenta, reasignar mesonero): se diseñarán e implementarán en entregas sucesivas.
- Exposición en PWA de mesoneros (`ServidorRestTablets`): explícitamente excluida por responsabilidad operativa.
- Migración de esquema de base de datos (no se requieren nuevas tablas ni columnas; se mantiene `VERSION_ESQUEMA = 27`).
- Modificación de inventario, totales, precios congelados, impuestos o Cierre Z (cambiar de mesa tiene cero impacto contable y de stock).

### Anti-objetivos (qué haría fallar esta entrega)
- Permitir mover una cuenta mientras otra caja la está cobrando (condición de carrera con `DialogoCobroPedido`).
- Sobrescribir o fusionar accidentalmente una mesa ocupada al intentar un cambio simple.
- Descontar o revertir inventario, o crear una ronda nueva de preparación en `comandas_marchas` que haga a cocina preparar los platos dos veces.
- Introducir dependencia de `com/mysql/` en el JAR cliente separado.

## 3. Enfoques evaluados

| Enfoque | Resumen | Trade-offs | Decisión |
|---|---|---|---|
| **A. Mutación atómica in-place en las 3 capas + aviso informativo a cocina** | Actualiza `pedidos.id_sala`, `num_mesa` y `version_precio + 1` en transacción `FOR UPDATE`; audita en `auditoria_pedidos`; imprime ticket corto de aviso vía `ServicioComandaCocina` si el checkbox está activo. | Toca `shared`, `backend` y `swing`, pero mantiene paridad monolítico/separado, cero migración BD y deja lista la base para #2–#5. | **Elegido** |
| **B. Solo monolito (`PedidosDao` + Swing)** | Sin DTO compartido ni endpoint en `restaurante-backend`. | Rompe paridad con modo separado y contraviene la arquitectura `Shared → Backend → Swing`. | Descartado |
| **C. Registrar cambio como tipo nuevo en `comandas_marchas`** | Permite reimprimir el aviso desde historial de comandas. | Mezcla avisos informativos con rondas de producción y exige migración V28 (`CHECK` en `tipo`). | Descartado |

## 4. Diseño técnico

### 4.1 Permiso y roles (`OPERAR_MESAS`)
- **Identificador:** `OPERAR_MESAS` (etiqueta UI: *"Operaciones de mesa"*, módulo: *"Pedidos"*).
- **Registro en:**
  - `CatalogoRolesPermisos` (`restaurante-shared`): nueva `AccionDefinida("OPERAR_MESAS", false)` (o restringida según política; habilitada por defecto solo para `Administrador`, `Cajero` y `Maitre` en `ConfiguracionAccesosServicio`, configurable desde *Roles y Accesos* para cualquier rol).
  - `PoliticaAcceso.Accion.OPERAR_MESAS` (`src/Servicio/PoliticaAcceso.java`).
  - `RolRuta.OPERAR_MESAS("OPERAR_MESAS")` (`restaurante-backend`).
- **PWA:** no se agrega ningún endpoint ni control en `ServidorRestTablets`.

### 4.2 Contrato compartido (`restaurante-shared`)
- `SolicitudCambiarMesaDto`:
  - `int idSalaDestino`
  - `int numeroMesaDestino`
  - `int versionEsperada`
  - `String motivo` (opcional, máx. 200 caracteres; sanitizado/recortado)
- `ResultadoCambiarMesaDto`:
  - `int idPedido`
  - `int idSalaOrigen`, `String nombreSalaOrigen`, `int numeroMesaOrigen`
  - `int idSalaDestino`, `String nombreSalaDestino`, `int numeroMesaDestino`
  - `int nuevaVersion`
  - `String nombreMesonero` (para el ticket de aviso)
  - `boolean tieneComandasEnviadas`
  - `List<String> destinosCocinaAfectados` (destinos V26 presentes en los detalles con `enviar_cocina = 1`, ej. `["COCINA"]`, `["BARRA"]` o ambos)

### 4.3 Reglas transaccionales (Backend `RepositorioPedidosJdbc` y Monolito `PedidosDao`)
Dentro de una transacción JDBC (`SERIALIZABLE` o `READ COMMITTED` con bloqueo explícito `FOR UPDATE`):
1. Leer y bloquear el pedido origen: `SELECT ... FROM pedidos WHERE id = ? FOR UPDATE`.
   - Si no existe → error `404` / no encontrado.
   - Si `estado != 'PENDIENTE'` o `cerrada_en IS NOT NULL` → conflicto `409` ("Solo se pueden cambiar mesas con cuenta pendiente").
   - Si `version_precio != versionEsperada` → conflicto `409` ("La cuenta cambió en otra estación; recargue antes de moverla").
   - Si `id_sala == idSalaDestino && num_mesa == numeroMesaDestino` → error `400` ("La mesa destino debe ser distinta a la actual").
2. Verificar **bloqueo de cobro activo** sobre `idPedido` (misma clave y TTL que `GestorBloqueoCobro` en `configuracion_sistema`).
   - Si existe bloqueo vigente → conflicto `409` ("La mesa está en proceso de cobro por otro usuario").
3. Validar sala y mesa destino:
   - Leer `salas WHERE id = ?` → verificar que existe y que `1 <= numeroMesaDestino <= salas.mesas` (si no → `400`).
   - Verificar que no exista otro pedido `PENDIENTE` en `(idSalaDestino, numeroMesaDestino)` (y capturar `SQLIntegrityConstraintViolationException` de `uq_pedidos_mesa_pendiente` como `409` "La mesa destino ya está ocupada").
4. Ejecutar actualización:
   - `UPDATE pedidos SET id_sala = ?, num_mesa = ?, version_precio = version_precio + 1 WHERE id = ? AND estado = 'PENDIENTE' AND cerrada_en IS NULL AND version_precio = ?`
5. Registrar auditoría:
   - `INSERT INTO auditoria_pedidos (id_pedido, accion, motivo, usuario) VALUES (?, 'CAMBIO_MESA', ?, ?)`
   - Formato de motivo: `"SalaOrigen M-X -> SalaDestino M-Y"` + (`" | " + motivo` si el operador escribió uno).
6. Consultar `tieneComandasEnviadas` (`EXISTS` en `comandas_marchas` o detalles con `enviar_cocina = 1`) y los `destinosCocinaAfectados` desde `detalle_pedidos`/`platos`, y retornar `ResultadoCambiarMesaDto`.

### 4.4 Endpoint HTTP (`restaurante-backend`)
- `POST /api/v1/pedidos/{id}/cambiar-mesa` protegido con `RolRuta.OPERAR_MESAS`.
- Validación de payload y mapeo estándar de errores (`400`, `403`, `404`, `409`).
- Cliente Swing (`ClienteHttpBackend` + `AdaptadorPedidosHttp`) consume este endpoint cuando corre en modo separado.

### 4.5 Ticket corto de aviso a cocina/barra (`ServicioComandaCocina`)
- Nuevo método `imprimirAvisoCambioMesaAsync(ResultadoCambiarMesaDto resultado, String actor)` (y método puro de formateo de texto/ESC-POS testeable unitariamente).
- Contenido del ticket corto:
  - Encabezado destacado: `*** CAMBIO DE MESA ***`
  - `DE: <Sala Origen> - Mesa <N>`
  - `A:  <Sala Destino> - Mesa <M>`
  - `Pedido #<id> | Mesonero: <nombre>`
  - `Por: <actor> | <fecha/hora>`
  - Si hay motivo: `Motivo: <motivo>`
- Se envía **solo** si el checkbox está marcado **y** `resultado.tieneComandasEnviadas()` es verdadero, dirigido a las impresoras/destinos en `destinosCocinaAfectados` (si la lista viene vacía por datos legados, usa el destino por defecto `COCINA`).
- Nunca bloquea el EDT (impresión asíncrona) y un fallo de impresora no revierte el cambio de mesa ya confirmado en BD (se registra warning y se informa al usuario que la mesa se movió pero no se pudo imprimir el aviso).

### 4.6 Interfaz Swing
- **Puntos de entrada (visibles/habilitados solo con permiso `OPERAR_MESAS`):**
  1. Botón/menú **"Operaciones de mesa ▾"** en la vista de cuenta abierta (`PanelAtencionMesasSplit` y barra de acciones del pedido activo en `Sistema`), con la opción *"Cambiar de mesa..."*.
  2. **Menú contextual (clic derecho)** sobre cualquier mesa **ocupada** en el mapa de mesas (`Sistema.mostrarPanelMesas` y `PanelAtencionMesasSplit`), con *"Cambiar de mesa..."*.
- **Diálogo modal `DialogoCambiarMesa`:**
  - Muestra claramente el origen: `Origen: Salón Principal · Mesa 3 (Pedido #42)`.
  - Selector de **Sala destino** (combo con todas las salas) y selector de **Mesa destino** (muestra **solo mesas libres** de la sala elegida; si no hay libres en esa sala, lo indica y deshabilita Confirmar).
  - Campo opcional de **Motivo** (texto corto).
  - Checkbox **"Avisar a cocina/barra (imprimir ticket)"**, **marcado por defecto** (si el pedido no tiene comandas enviadas aún, se muestra deshabilitado/informativo con tooltip *"Esta mesa aún no ha enviado comandas a cocina"*).
  - Ejecución en `SwingWorker` (fuera del EDT) para cargar mesas libres y para confirmar el traslado.
  - Al completar con éxito: refresca el mapa de mesas (origen pasa a libre, destino a ocupada), actualiza la selección activa hacia la mesa destino, y dispara el aviso impreso si corresponde.

## 5. Estrategia de pruebas y verificación

- **TDD estricto** (rojo → verde → refactor) en todas las capas:
  - `restaurante-shared`: tests de `CatalogoRolesPermisos` (`OPERAR_MESAS`) y serialización/validación de `SolicitudCambiarMesaDto` / `ResultadoCambiarMesaDto`.
  - `restaurante-backend`: tests unitarios de `ServicioPedidosBackend` + `ControladorPedidosHttp` (incluyendo 403 sin permiso, 400, 409) y tests de integración `RepositorioPedidosJdbcIT` sobre MySQL efímero 3307 (cambio misma sala, cambio entre salas, mesa ocupada 409, versión desactualizada 409, bloqueo de cobro activo 409, pedido finalizado 409, auditoría registrada, inventario intacto).
  - `restaurante-swing` / `src`: tests unitarios de `AdaptadorPedidosHttp`, formateo de ticket de aviso en `ServicioComandaCocina`, `PoliticaAcceso`, y tests de UI de `DialogoCambiarMesa` (filtrado de mesas libres, checkbox marcado por defecto, deshabilitado sin comandas, manejo de conflicto).
- **Revisión adversarial con PAL:** tras la implementación, ejecutar auditoría adversarial con `pal` (`codereview` / `challenge`) enfocada en concurrencia, permisos, sincronización BD ↔ Java y paridad monolítico/separado.
- **Gates obligatorios del proyecto:** `./mvnw -Djacoco.append=false test` (sin bajar cobertura JaCoCo), verificación `unzip -l *Cliente.jar | grep com/mysql/` vacío, e integración en MySQL efímero 3307.
