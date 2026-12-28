# Diseño — Operaciones de Mesa (4/5): Dividir Cuenta (Split Check)

**Fecha:** 2026-12-28  
**Hoja de ruta (solo Swing, permiso `OPERAR_MESAS`):**
1. Cambiar de mesa *(Hecho)*
2. Unir / fusionar mesas *(Hecho)*
3. Transferir ítems entre mesas *(Hecho)*
4. **Dividir cuenta (split check)** *(este documento)*
5. Cambiar / reasignar mesonero

## 1. Propósito
Permitir separar ítems seleccionados (línea completa o cantidad parcial `1..disponible`, dejando al menos 1 ítem en la cuenta original) desde una cuenta `PENDIENTE` hacia una **nueva cuenta independiente lista para cobrar** (`tipo_pedido = 'RAPIDO'`, sin ocupar otra mesa del salón) o, de forma opcional, hacia una **mesa libre**, generando facturas fiscales independientes sin migración de BD (`VERSION_ESQUEMA = 27`), sin tocar inventario ni re-enviar preparación a cocina.

## 2. Enfoque elegido (Enfoque A)
- Sin migración de BD: aprovecha `uq_pedidos_mesa_pendiente` (que permite múltiples pedidos `RAPIDO` con `id_sala = NULL, num_mesa = NULL` y valida unicidad cuando el destino es una mesa libre).
- Transacción `FOR UPDATE` sobre el pedido origen y `lock.cobro.pedido.<id>` con `FOR UPDATE`.
- Guardias: origen `tipo_pedido = 'MESA'`, `estado = 'PENDIENTE'`, `cerrada_en IS NULL`, `version_precio` coincidente, 0 filas en `pedido_pagos`/`pedido_liquidaciones`/`pedido_saldos_movimientos`.
- **Invariante de división real:** no permite mover el 100% del consumo (para eso existe *Cambiar de mesa*); debe quedar al menos 1 unidad en el pedido origen tras la división.
- Si `idSalaDestino != null`: valida sala existente, `1 <= numeroMesaDestino <= salas.mesas`, y que la mesa destino esté libre (`FOR UPDATE` + captura de `SQLIntegrityConstraintViolationException` como `409`). Crea pedido nuevo con `tipo_pedido = 'MESA'`.
- Si `idSalaDestino == null`: crea pedido nuevo con `tipo_pedido = 'RAPIDO'`, `id_sala = NULL`, `num_mesa = NULL`, heredando `tasa_cambio`, `iva_porcentaje`, `id_mesonero`, `mesonero_nombre` y `usuario`.
- Mueve/clona cada ítem seleccionado en `detalle_pedidos` (`UPDATE` si cantidad completa, `INSERT...SELECT` + `UPDATE` si parcial), recalcula totales USD y Bs en ambos pedidos con `CalculadoraMonetariaPedido`, incrementa `version_precio` del origen y registra `DIVISION_CUENTA` en `auditoria_pedidos` para ambos pedidos.

## 3. Contratos (`restaurante-shared`)
- Reutiliza `ItemTransferenciaDto` e `ItemTransferidoResumenDto`.
- `SolicitudDividirCuentaDto(int versionEsperada, List<ItemTransferenciaDto> items, Integer idSalaDestino, Integer numeroMesaDestino, String motivo)`.
- `ResultadoDividirCuentaDto(int idPedidoOrigen, int idSalaOrigen, String nombreSalaOrigen, int numeroMesaOrigen, int nuevaVersionOrigen, BigDecimal nuevoTotalOrigenUsd, int idPedidoNuevo, String tipoPedidoNuevo, Integer idSalaDestino, String nombreSalaDestino, Integer numeroMesaDestino, BigDecimal totalNuevoUsd, BigDecimal totalNuevoBs, List<ItemTransferidoResumenDto> itemsSeparados, String motivo)`.

## 4. Endpoint y UI Swing
- `POST /api/v1/pedidos/{id}/dividir-cuenta` (`RolRuta.OPERAR_MESAS`).
- Opción **"Dividir cuenta..."** en el menú **"Operaciones de mesa ▾"** y clic derecho sobre mesas ocupadas (`PanelAtencionMesasSplit` y `Sistema`), abriendo `DialogoDividirCuenta`, con opción de **abrir cobro inmediatamente** sobre la nueva cuenta separada.
