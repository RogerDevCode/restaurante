# Diseño — Operaciones de Mesa (5/5): Cambiar / Reasignar Mesonero

**Fecha:** 2026-12-28  
**Hoja de ruta (solo Swing, permiso `OPERAR_MESAS`):**
1. Cambiar de mesa *(Hecho)*
2. Unir / fusionar mesas *(Hecho)*
3. Transferir ítems entre mesas *(Hecho)*
4. Dividir cuenta (split check) *(Hecho)*
5. **Cambiar / reasignar mesonero** *(este documento)*

## 1. Propósito
Permitir relevar o reasignar el mesonero responsable de una mesa `PENDIENTE` (cambio de turno, descanso o redistribución de salón) sin tocar el consumo, el inventario, las comandas ni el Cierre Z, dejando traza auditable en `auditoria_pedidos`.

## 2. Diseño técnico (Enfoque único — in-place sin migración BD)
- **Transacción `FOR UPDATE`:** bloquea el pedido en `pedidos` y `lock.cobro.pedido.<id>` en `configuracion_sistema`.
- **Validaciones:** existe (`404`), `tipo_pedido = 'MESA'` (`400`), `estado = 'PENDIENTE'` y `cerrada_en IS NULL` (`409`), `version_precio == versionEsperada` (`409`), sin bloqueo de cobro activo (`409`), mesonero destino existe en `mesoneros` con `activo = 1 AND eliminado = 0` (`400`), y es distinto al `id_mesonero` actual (`400`).
- **Actualización:** `UPDATE pedidos SET id_mesonero=?, mesonero_nombre=?, version_precio=version_precio+1 WHERE id=? AND estado='PENDIENTE' AND cerrada_en IS NULL AND version_precio=?`.
- **Auditoría:** `INSERT INTO auditoria_pedidos (id_pedido, accion, motivo, usuario, fecha_hora) VALUES (?, 'REASIGNACION_MESONERO', ?, ?, CURRENT_TIMESTAMP)`.
- **Contratos (`restaurante-shared`):**
  - `SolicitudReasignarMesoneroDto(int idMesoneroDestino, int versionEsperada, String motivo)`
  - `ResultadoReasignarMesoneroDto(int idPedido, int idSala, String nombreSala, int numeroMesa, Integer idMesoneroAnterior, String nombreMesoneroAnterior, int idMesoneroNuevo, String nombreMesoneroNuevo, int nuevaVersion, String motivo)`
- **Endpoint HTTP:** `POST /api/v1/pedidos/{id}/reasignar-mesonero` protegido por `RolRuta.OPERAR_MESAS`.
- **UI Swing:** opción **"Cambiar / reasignar mesonero..."** en el menú **"Operaciones de mesa ▾"** y clic derecho de `PanelAtencionMesasSplit` y `Sistema` → `DialogoReasignarMesonero` (fuera del EDT).
