# Operaciones de Mesa (2/5): Unir / Fusionar Mesas — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans (Native mode). Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Permitir unir/fusionar atómicamente una cuenta `PENDIENTE` (origen) dentro de otra cuenta `PENDIENTE` (destino) en la misma sala o entre salas, solo desde Swing con permiso `OPERAR_MESAS`, paridad monolítico/backend, auditoría `FUSION_MESA` en ambos pedidos y aviso corto opcional a cocina/barra.

**Architecture:** Enfoque A — absorción in-place sin migración BD (`VERSION_ESQUEMA = 27`), bloqueo `FOR UPDATE` en orden ascendente de ID (cero deadlocks), traslado de `detalle_pedidos`, recálculo monetario exacto, cierre del pedido origen como `ANULADO` con totales `0.00`, y aviso corto asíncrono vía `ServicioComandaCocina`.

**Tech Stack:** Java 21, Maven 4 módulos, Javalin, Jackson, JDBC/MySQL 8.4, Swing, JUnit 5, AssertJ, JaCoCo, PAL.

**Spec:** [2026-12-28-operaciones-mesa-unir-mesas-design.md](../specs/2026-12-28-operaciones-mesa-unir-mesas-design.md)

## Tasks

- [ ] **Task 1 (Shared):** `SolicitudUnirMesasDto`, `ResultadoUnirMesasDto` y `UnirMesasDtoTest` (RED→GREEN).
- [ ] **Task 2 (Backend):** `RepositorioPedidosBackend.unirMesas`, `RepositorioPedidosJdbc.unirMesas`, `ServicioPedidosBackend.unirMesas`, `POST /api/v1/pedidos/{id}/unir-mesa` (`RolRuta.OPERAR_MESAS`), `ControladorPedidosUnirMesasHttpTest` + `RepositorioPedidosJdbcIT#unirMesasValidaConcurrenciaTotalesAuditoriaYHerencia` en MySQL efímero 3307.
- [ ] **Task 3 (Monolito + Swing HTTP):** `PedidosRepositorio.unirMesas`, `PedidosDao.unirMesas`, `PedidoServicio.unirMesas`, `PedidosControlador.unirMesas`, `ClienteHttpBackend.unirMesas`, `AdaptadorPedidosHttp.unirMesas`, `AdaptadorPedidosUnirMesasHttpTest` y `PedidosControladorUnirMesasTest`.
- [ ] **Task 4 (Cocina/Barra):** `ServicioComandaCocina.formatearAvisoFusionMesas` / `resolverDestinosAvisoFusionMesas` / `imprimirAvisoFusionMesasAsync` + `ServicioComandaCocinaAvisoFusionMesasTest`.
- [ ] **Task 5 (UI Swing):** `DialogoUnirMesas` + opción *"Unir con otra mesa..."* en `PanelAtencionMesasSplit` y `Sistema` + `DialogoUnirMesasUiTest`.
- [ ] **Task 6 (PAL + Gates + Cierre):** Revisión adversarial PAL, fixes TDD si aplica, `./mvnw -Djacoco.append=false test`, `./mvnw -q -DskipTests package`, `ant -q compile jar`, 0 refs `com/mysql/` en JAR cliente, actualización de `AGENTS.md` y Graphify.
