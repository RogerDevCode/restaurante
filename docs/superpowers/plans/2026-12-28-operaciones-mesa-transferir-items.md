# Operaciones de Mesa (3/5): Transferir Ítems entre Mesas — Implementation Plan

> **For agentic workers:** Native execution (`executing-plans`) con TDD estricto + IT MySQL 3307 + revisión adversarial PAL.

**Spec:** [2026-12-28-operaciones-mesa-transferir-items-design.md](../specs/2026-12-28-operaciones-mesa-transferir-items-design.md)

## Tasks
- [ ] **Task 1 (Shared):** `ItemTransferenciaDto`, `ItemTransferidoResumenDto`, `SolicitudTransferirItemsDto`, `ResultadoTransferirItemsDto` + `TransferirItemsDtoTest` (RED→GREEN).
- [ ] **Task 2 (Backend):** `RepositorioPedidosBackend.transferirItems`, `RepositorioPedidosJdbc.transferirItems`, `ServicioPedidosBackend.transferirItems`, `POST /api/v1/pedidos/{id}/transferir-items` (`RolRuta.OPERAR_MESAS`), `ControladorPedidosTransferirItemsHttpTest` + `RepositorioPedidosJdbcIT#transferirItemsParcialYTotalValidaTotalesConcurrenciaYAuditoria`.
- [ ] **Task 3 (Monolito + Swing HTTP):** `PedidosRepositorio`, `PedidosDao`, `PedidoServicio`, `PedidosControlador`, `ClienteHttpBackend`, `AdaptadorPedidosHttp` + `AdaptadorPedidosTransferirItemsHttpTest` + `PedidosControladorTransferirItemsTest`.
- [ ] **Task 4 (Cocina/Barra):** `ServicioComandaCocina.formatearAvisoTransferenciaItems` / `imprimirAvisoTransferenciaItemsAsync` + `ServicioComandaCocinaAvisoTransferenciaTest`.
- [ ] **Task 5 (UI Swing):** `DialogoTransferirItems` (tabla con checkbox + spinner/cantidad `1..max`, selector sala + mesa ocupada destino, motivo, checkbox aviso cocina/barra) + menú en `PanelAtencionMesasSplit` y `Sistema` + `DialogoTransferirItemsUiTest`.
- [ ] **Task 6 (PAL + Gates + Cierre):** Revisión adversarial PAL, `./mvnw -Djacoco.append=false test`, `./mvnw -q -DskipTests package`, `ant -q compile jar`, 0 refs `com/mysql/`, actualización `AGENTS.md` y Graphify.
