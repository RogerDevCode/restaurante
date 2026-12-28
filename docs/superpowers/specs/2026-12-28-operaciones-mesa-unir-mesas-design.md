# Diseño — Operaciones de Mesa (2/5): Unir / Fusionar Mesas

**Fecha:** 2026-12-28  
**Hoja de ruta general (una a una, solo Swing):**
1. Cambiar de mesa *(Hecho — 28/12/2026)*
2. **Unir / fusionar mesas** *(este documento)*
3. Transferir ítems entre mesas
4. Dividir cuenta (split check)
5. Cambiar / reasignar mesonero

---

## 1. Intención y por qué

Cuando dos grupos de clientes deciden juntarse en una sola mesa (o cuando alguien que estaba esperando en Barra se une a la mesa de sus acompañantes en Salón), hoy el cajero o Maître tiene que cobrar dos facturas separadas o anular una cuenta y volver a cargarla en la otra. Eso genera errores de inventario, dobles comandas a cocina y fricción al cobrar.

Esta entrega permite **unir / fusionar** una cuenta `PENDIENTE` (origen) dentro de otra cuenta `PENDIENTE` (destino) en una sola operación atómica, sin tocar inventario ni re-enviar platos a cocina, dejando la mesa origen libre al instante.

## 2. Alcance, no-objetivos y anti-objetivos

### Objetivos (In-Scope)
- Trasladar todas las líneas de `detalle_pedidos` del pedido **origen** al pedido **destino** (ambos `PENDIENTE`, `tipo_pedido = 'MESA'`), permitiendo unir mesas de la **misma sala o de salas distintas**.
- Recalcular exactamente los totales (`subtotal`, `iva_monto`, `total`, `subtotal_bs`, `iva_bs`, `total_bs`) del pedido destino usando `CalculadoraMonetariaPedido` / `CalculoMonetarioPedido`, respetando precios congelados, moneda base, IVA y variantes de cada línea.
- Conservar sala, número de mesa, mesonero y cliente fiscal del destino; si el destino tenía `"Consumidor Final"` / `"V-00000000"` o sin mesonero asignado, heredar el del origen.
- Cerrar limpiamente el pedido origen marcándolo como `ANULADO` con totales en `0.00` (libera automáticamente la mesa origen en `uq_pedidos_mesa_pendiente`, sin migración de BD y sin borrar filas con FK `ON DELETE RESTRICT`).
- Registrar auditoría `FUSION_MESA` en `auditoria_pedidos` en **ambos** pedidos (origen y destino).
- Reutilizar el permiso `OPERAR_MESAS` exclusivamente en **Swing** (paridad monolítico + backend HTTP, sin exposición en PWA).
- Emitir ticket corto opcional de aviso a cocina/barra (`*** FUSIÓN DE MESAS ***`) con checkbox marcado por defecto cuando alguna de las dos mesas ya haya enviado comandas.

### No-objetivos (Out-Scope)
- Migración de BD (se mantiene `VERSION_ESQUEMA = 27`).
- Fusionar cuentas que ya tengan abonos/pagos parciales en `pedido_pagos` (se rechaza con conflicto `409`).
- Transferencia parcial de ítems o división de cuentas (Entregas #3 y #4).
- Modificación de `inventario_movimientos` o creación de rondas nuevas en `comandas_marchas`.

### Anti-objetivos
- Deadlocks por bloqueos cruzados cuando dos cajas fusionan A→B y B→A simultáneamente (se evita bloqueando siempre en orden ascendente de `id`).
- Doble conteo contable en reportes/anulados (el pedido origen queda en `0.00` y `ANULADO`, no entra en Libro de Ventas ni Cierre Z).
- Dependencia de `com/mysql/` en el JAR cliente separado.

## 3. Enfoque elegido (Enfoque A)
- **Aprobado:** Absorción atómica in-place en `pedidos`/`detalle_pedidos` sin migración de BD, bloqueo `FOR UPDATE` ordenado por ID ascendente en `pedidos` y en `lock.cobro.pedido.<id>`, recálculo monetario exacto, `ANULADO` con totales `0.00` en origen, auditoría `FUSION_MESA` en ambos y aviso corto opcional a cocina/barra.
- **Descartados:** Enfoque B (nuevo estado `'FUSIONADO'` en `ENUM` → migración V28 innecesaria) y Enfoque C (recrear comanda en destino → duplica cocina y stock).

## 4. Diseño técnico

### 4.1 Contrato compartido (`restaurante-shared`)
- `SolicitudUnirMesasDto(int idPedidoDestino, int versionEsperadaOrigen, int versionEsperadaDestino, String motivo)`
  - `idPedidoDestino > 0`, `versionEsperadaOrigen > 0`, `versionEsperadaDestino > 0`, `motivo` opcional recortado a máx. 200 chars.
- `ResultadoUnirMesasDto`:
  - `int idPedidoOrigen`, `int idSalaOrigen`, `String nombreSalaOrigen`, `int numeroMesaOrigen`
  - `int idPedidoDestino`, `int idSalaDestino`, `String nombreSalaDestino`, `int numeroMesaDestino`
  - `int nuevaVersionDestino`
  - `int itemsTransferidos`
  - `BigDecimal nuevoTotalUsd`, `BigDecimal nuevoTotalBs`
  - `String nombreMesoneroDestino`, `String motivo`
  - `boolean tieneComandasEnviadas`, `List<String> destinosCocinaAfectados`

### 4.2 Reglas transaccionales (Backend `RepositorioPedidosJdbc` y Monolito `PedidosDao`)
1. Validar `idPedidoOrigen > 0`, `idPedidoDestino > 0`, `idPedidoOrigen != idPedidoDestino`.
2. Bloquear ambos pedidos en `pedidos` con `FOR UPDATE` en orden `minId = Math.min(orig, dest)`, `maxId = Math.max(orig, dest)`.
3. Verificar en ambos: existen (`404`), `tipo_pedido = 'MESA'` (`400`), `estado = 'PENDIENTE'` y `cerrada_en IS NULL` (`409`), `version_precio` coincide con la esperada (`409`).
4. Verificar bloqueo de cobro (`configuracion_sistema WHERE clave = 'lock.cobro.pedido.<id>' FOR UPDATE`) en orden `minId`, `maxId`: si alguno tiene lease vigente (`ahora - ts < 180_000 ms`) → `409`.
5. Verificar que ninguno tiene filas en `pedido_pagos` → si alguno tiene pagos, `409`.
6. Trasladar líneas: `UPDATE detalle_pedidos SET id_pedido = ? WHERE id_pedido = ?` (contando filas transferidas).
7. Leer todas las líneas resultantes de `detalle_pedidos` del destino y recalcular `subtotal`, `iva_monto`, `total`, `subtotal_bs`, `iva_bs`, `total_bs` con `CalculadoraMonetariaPedido` (backend) / `CalculoMonetarioPedido` (monolito) usando la tasa del destino.
8. Determinar herencia de cliente/mesonero: si destino tiene `cliente_nombre` genérico (`Consumidor Final` o vacío) y origen tiene un cliente específico, heredar `cliente_nombre` y `cliente_documento`; si destino tiene `id_mesonero IS NULL` y origen tiene mesonero, heredar `id_mesonero` y `mesonero_nombre`.
9. Actualizar destino (`subtotal`, `iva_monto`, `total`, `subtotal_bs`, `iva_bs`, `total_bs`, `cliente_*`, `id_mesonero`, `mesonero_nombre`, `version_precio = version_precio + 1`).
10. Actualizar origen (`estado = 'ANULADO'`, `subtotal = 0`, `iva_monto = 0`, `total = 0`, `subtotal_bs = 0`, `iva_bs = 0`, `total_bs = 0`, `version_precio = version_precio + 1`).
11. Insertar 2 filas en `auditoria_pedidos` (`accion = 'FUSION_MESA'`), una para `idPedidoDestino` y otra para `idPedidoOrigen`.
12. Consultar `tieneComandasEnviadas` (si origen o destino tienen `comandas_marchas` o `detalle_pedidos.enviar_cocina = 1`) y `destinosCocinaAfectados` (`COCINA`, `BARRA`).
13. `commit()` y devolver `ResultadoUnirMesasDto`.

### 4.3 Endpoint HTTP (`restaurante-backend`)
- `POST /api/v1/pedidos/{id}/unir-mesa` protegido con `RolRuta.OPERAR_MESAS` (`{id}` es el pedido origen que se absorbe dentro de `solicitud.idPedidoDestino()`).
- Publica eventos en `TopicosEventos.PEDIDOS` y `TopicosEventos.MESAS` con ambas salas/pedidos.

### 4.4 Aviso corto a cocina/barra (`ServicioComandaCocina`)
- `formatearAvisoFusionMesas(ResultadoUnirMesasDto, destino, actor, fechaHora)` + `imprimirAvisoFusionMesasAsync(...)`:
  - Encabezado `*** FUSIÓN DE MESAS ***`
  - `MESA ABSORBIDA: <SalaOrig> - Mesa <X> (Pedido #<idOrig>)`
  - `SE UNE A:       <SalaDest> - Mesa <Y> (Pedido #<idDest>)`
  - `Ítems sumados: <N> | Mesonero: <nombre>`
  - `Por: <actor> | <fecha>` + motivo opcional.

### 4.5 UI Swing (`DialogoUnirMesas` + menú *"Operaciones de mesa ▾"*)
- Nueva opción **"Unir con otra mesa..."** en el menú **"Operaciones de mesa ▾"** de `PanelAtencionMesasSplit` y en el clic derecho sobre mesas ocupadas (`PanelAtencionMesasSplit` y `Sistema`).
- `DialogoUnirMesas`:
  - Muestra la mesa origen (`Se moverá el consumo de: Salón · Mesa 3 · Pedido #42`).
  - Selector de **Sala destino** + selector de **Mesa ocupada destino** (filtra **solo mesas ocupadas**, excluyendo la propia mesa origen; muestra `Mesa X (Pedido #ID · $Total)`).
  - Si no hay otras mesas ocupadas en esa sala, muestra aviso y deshabilita Confirmar.
  - Campo opcional de **Motivo**.
  - Checkbox **"Avisar a cocina/barra (imprimir ticket)"** marcado por defecto cuando hay comandas enviadas.
  - Ejecución en `SwingWorker` con token `AtomicLong` para carga de mesas ocupadas.
  - Al confirmar: refresca mapa (origen libre, destino con cuenta combinada), selecciona la mesa destino y despacha aviso asíncrono a cocina/barra si el checkbox está activo.
