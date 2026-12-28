# Operaciones de Mesa (5/5): Cambiar / Reasignar Mesonero — Implementation Plan

> **For agentic workers:** Native execution (`executing-plans`) con TDD estricto + IT MySQL 3307 + revisión adversarial PAL.

**Spec:** [2026-12-28-operaciones-mesa-reasignar-mesonero-design.md](../specs/2026-12-28-operaciones-mesa-reasignar-mesonero-design.md)

## Tasks
- [ ] **Task 1 (Shared):** `SolicitudReasignarMesoneroDto`, `ResultadoReasignarMesoneroDto` + `ReasignarMesoneroDtoTest` (RED→GREEN).
- [ ] **Task 2 (Backend):** `RepositorioPedidosBackend.reasignarMesonero`, `RepositorioPedidosJdbc.reasignarMesonero`, `ServicioPedidosBackend.reasignarMesonero`, `POST /api/v1/pedidos/{id}/reasignar-mesonero` (`RolRuta.OPERAR_MESAS`), `ControladorPedidosReasignarMesoneroHttpTest` + `RepositorioPedidosJdbcIT#reasignarMesoneroValidaActivoConcurrenciaBloqueoYAuditoria`.
- [ ] **Task 3 (Monolito + Swing HTTP):** `PedidosRepositorio`, `PedidosDao`, `PedidoServicio`, `PedidosControlador`, `ClienteHttpBackend`, `AdaptadorPedidosHttp` + `AdaptadorPedidosReasignarMesoneroHttpTest` + `PedidosControladorReasignarMesoneroTest`.
- [ ] **Task 4 (UI Swing):** `DialogoReasignarMesonero` + opción *"Cambiar / reasignar mesonero..."* en `PanelAtencionMesasSplit` y `Sistema` + `DialogoReasignarMesoneroUiTest`.
- [ ] **Task 5 (PAL + Gates + Cierre):** Revisión adversarial PAL, `./mvnw -Djacoco.append=false test`, `./mvnw -q -DskipTests package`, `ant -q compile jar`, 0 refs `com/mysql/`, actualización `AGENTS.md` (5/5 completas) y Graphify.
