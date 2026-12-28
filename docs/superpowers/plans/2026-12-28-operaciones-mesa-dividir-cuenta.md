# Operaciones de Mesa (4/5): Dividir Cuenta (Split Check) — Implementation Plan

> **For agentic workers:** Native execution (`executing-plans`) con TDD estricto + IT MySQL 3307 + revisión adversarial PAL.

**Spec:** [2026-12-28-operaciones-mesa-dividir-cuenta-design.md](../specs/2026-12-28-operaciones-mesa-dividir-cuenta-design.md)

## Tasks
- [ ] **Task 1 (Shared):** `SolicitudDividirCuentaDto`, `ResultadoDividirCuentaDto` + `DividirCuentaDtoTest` (RED→GREEN).
- [ ] **Task 2 (Backend):** `RepositorioPedidosBackend.dividirCuenta`, `RepositorioPedidosJdbc.dividirCuenta`, `ServicioPedidosBackend.dividirCuenta`, `POST /api/v1/pedidos/{id}/dividir-cuenta` (`RolRuta.OPERAR_MESAS`), `ControladorPedidosDividirCuentaHttpTest` + `RepositorioPedidosJdbcIT#dividirCuentaEnSubcuentaRapidaYEnMesaLibreValidaTotalesYAuditoria`.
- [ ] **Task 3 (Monolito + Swing HTTP):** `PedidosRepositorio`, `PedidosDao`, `PedidoServicio`, `PedidosControlador`, `ClienteHttpBackend`, `AdaptadorPedidosHttp` + `AdaptadorPedidosDividirCuentaHttpTest` + `PedidosControladorDividirCuentaTest`.
- [ ] **Task 4 (UI Swing):** `DialogoDividirCuenta` + opción *"Dividir cuenta..."* en `PanelAtencionMesasSplit` y `Sistema` (con apertura inmediata de cobro opcional) + `DialogoDividirCuentaUiTest`.
- [ ] **Task 5 (PAL + Gates + Cierre):** Revisión adversarial PAL, `./mvnw -Djacoco.append=false test`, `./mvnw -q -DskipTests package`, `ant -q compile jar`, 0 refs `com/mysql/`, actualización `AGENTS.md` y Graphify.
