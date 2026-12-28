# Diseño — Operaciones de Mesa (3/5): Transferir Ítems entre Mesas

**Fecha:** 2026-12-28  
**Hoja de ruta (solo Swing, permiso `OPERAR_MESAS`):**
1. Cambiar de mesa *(Hecho)*
2. Unir / fusionar mesas *(Hecho)*
3. **Transferir ítems entre mesas** *(este documento)*
4. Dividir cuenta (split check)
5. Cambiar / reasignar mesonero

## 1. Propósito
Permitir mover ítems seleccionados (líneas completas o cantidades parciales `1..cantidad`) desde una cuenta `PENDIENTE` (origen) hacia otra cuenta `PENDIENTE` (destino) en la misma sala u otra, recalculando totales en ambos pedidos sin tocar inventario ni re-enviar preparación a cocina, con auditoría `TRANSFERENCIA_ITEMS` y aviso corto opcional a cocina/barra.

## 2. Enfoque elegido (Enfoque A)
- Mutación atómica in-place sobre `detalle_pedidos` y `pedidos` sin migración de BD (`VERSION_ESQUEMA = 27`).
- Bloqueo `FOR UPDATE` en orden ascendente de ID en `pedidos` y `lock.cobro.pedido.*` (0 deadlocks).
- Guardias: ambos `tipo_pedido = 'MESA'`, `estado = 'PENDIENTE'`, `cerrada_en IS NULL`, `version_precio` coincidente en ambos, 0 filas en `pedido_pagos`/`pedido_liquidaciones`/`pedido_saldos_movimientos`.
- Por cada ítem `(idDetalle, cantidad)`:
  - Validar que `idDetalle` pertenezca a `idPedidoOrigen` y `1 <= cantidad <= detalle.cantidad` (rechazar `idDetalle` repetidos en la solicitud).
  - Si `cantidad == detalle.cantidad`: `UPDATE detalle_pedidos SET id_pedido = ? WHERE id = ?`.
  - Si `cantidad < detalle.cantidad`: `UPDATE detalle_pedidos SET cantidad = cantidad - ? WHERE id = ?` + `INSERT INTO detalle_pedidos (...)` clonando precio, moneda_base, aplica_iva, precio_incluye_iva, iva_porcentaje, precio_congelado, congelado_*, comentario, variantes, enviar_cocina.
- Recalcular totales USD y Bs en ambos pedidos con `CalculadoraMonetariaPedido`. Si origen queda sin líneas (`0` ítems), cerrar origen como `ANULADO` con totales `0.00` (libera la mesa origen automáticamente).
- Registrar `TRANSFERENCIA_ITEMS` en `auditoria_pedidos` para ambos pedidos.
- Emitir ticket corto opcional (`*** TRANSFERENCIA DE ÍTEMS ***`) con la lista de ítems y cantidades movidas si el checkbox está marcado.

## 3. Contratos (`restaurante-shared`)
- `ItemTransferenciaDto(int idDetalle, int cantidad)` (`idDetalle > 0`, `cantidad > 0`).
- `ItemTransferidoResumenDto(String nombre, int cantidad, String variantes, String comentario)`.
- `SolicitudTransferirItemsDto(int idPedidoDestino, int versionEsperadaOrigen, int versionEsperadaDestino, List<ItemTransferenciaDto> items, String motivo)`.
- `ResultadoTransferirItemsDto(int idPedidoOrigen, int idSalaOrigen, String nombreSalaOrigen, int numeroMesaOrigen, boolean origenCerradoPorVacio, int nuevaVersionOrigen, BigDecimal nuevoTotalOrigenUsd, int idPedidoDestino, int idSalaDestino, String nombreSalaDestino, int numeroMesaDestino, int nuevaVersionDestino, BigDecimal nuevoTotalDestinoUsd, BigDecimal nuevoTotalDestinoBs, List<ItemTransferidoResumenDto> itemsTransferidos, String nombreMesoneroDestino, String motivo, boolean tieneComandasEnviadas, List<String> destinosCocinaAfectados)`.

## 4. Endpoint y UI Swing
- `POST /api/v1/pedidos/{id}/transferir-items` (`RolRuta.OPERAR_MESAS`).
- Opción **"Transferir ítems..."** en el menú **"Operaciones de mesa ▾"** y clic derecho sobre mesas ocupadas (`PanelAtencionMesasSplit` y `Sistema`), abriendo `DialogoTransferirItems`.
