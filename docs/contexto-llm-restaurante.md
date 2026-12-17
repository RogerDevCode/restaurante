# Prompt de Contexto — Restaurante 2026
> Documento de onboarding rápido para LLMs. Para arquitectura completa y estado detallado del repositorio, ver `CONTEXT.md` y `AGENTS.md`.
> Actualizado: **17/12/2026** (Esquema V26 / 4 módulos Maven).

---

## ¿Qué es este sistema?
Sistema de gestión integral de restaurante (**Java 21 + Swing + Javalin 7 + MySQL 8.4**): salas/mesas, pedidos, variantes e indicaciones configurables, comandas incrementales y opcionales por ítem/categoría/plato, inventario (V23), usuarios/roles, cobro multimoneda (USD/VES, IGTF, Cashea y pagos mixtos), cierre de caja Z, Libro de Ventas SENIAT, informes gerenciales CSV/PDF, PWA (mesoneros, cocina, gerencia) y facturación/comandas térmicas (80 mm y ESC/POS).

Puede ejecutarse en modo **monolítico** (`Restaurante.jar`, puerto único `49200`) o **separado** (`RestauranteBackend.jar` + `RestauranteCliente.jar` sin driver MySQL), además del lanzador Java 21 (`RestauranteLauncher.jar`).

---

## Stack en 30 segundos

| Capa | Tecnología |
|---|---|
| Lenguaje | Java 21 Corretto, `release=21` |
| UI | Java Swing + AbsoluteLayout (`Sistema.java`, ~16.892 líneas) + PWA HTML/JS |
| API / Eventos | Javalin 7.3.0, Jackson 2.23.0, SSE post-commit (`BusEventos`) |
| BD | MySQL 8.4 Docker (`restaurante-db-1`), JDBC directo sin ORM, HikariCP 7.1.0 |
| PDF / Impresión | iTextPDF 5.5.13.4 (QR nativo con `BarcodeQRCode`), PDFBox 2.0.37, ESC/POS TCP (`SpoolerCocinaTcp`) |
| Build | Dual: Maven multi-módulo (`./mvnw test`: `restaurante-shared`, `restaurante-backend`, `restaurante-swing`, `restaurante-launcher`) + Apache Ant (`build.xml`) |
| Tests | JUnit 5/6 + Vintage (JUnit 4), Mockito, AssertJ; integración MySQL y E2E Xvfb `:99` en puerto `3307` |

---

## Base de datos — estado actual

- **Esquema versión:** `VERSION_ESQUEMA = 26` (`MigradorEsquemaJdbc.java`, **29 tablas**, validado con `CHECKSUM_MIGRACION_V26`).
- **Hitos recientes de esquema:** V23 (`inventario_movimientos`), V24 (`plato_grupo_variantes`, `plato_variante_opcion` + `indicaciones_cocina`), V25 (`detalle_pedidos.enviar_cocina`), V26 (`categorias.va_a_cocina` + `platos.enviar_cocina` `NULL`=hereda).
- **Regla crítica:** `actualizar_bd.sql` (raíz) y `db/migrations/actualizar_bd.sql` **deben ser byte-idénticos** (verificado por `InstaladoresSeguridadTest`).

---

## Comandos de uso frecuente (desde raíz del repo)

```bash
# Suite Maven completa (4 módulos, 321 tests al 17/12/2026)
./mvnw test

# Compilar y desplegar cliente Swing legado (Ant)
ant -q compile jar && cp -f dist/Restaurante.jar Restaurante_Ejecutable/Restaurante.jar

# Paquete ejecutable completo (4 jars + zips)
./generar_restaurante_ejecutable.sh

# BD producción (no hay mysql CLI en host)
docker exec restaurante-db-1 mysql -uadmin -padmin restaurante -e "..."
```

---

## Convenciones clave

- Idioma: **español** en código y nombres; paquetes con mayúscula inicial (`Vista`, `Modelo`, `Servicio`, `Controlador`, `infraestructura`).
- DI por constructor; ensamblaje en `restaurante.Restaurante` / `RestauranteBackendMain`; no instanciar DAOs/servicios dentro de vistas.
- No bloquear el EDT de Swing con I/O, JDBC o HTTP (`SwingWorker` / `ConcurrenciaServicio.ejecutarAsync`).
- Dinero: `BigDecimal` con `scale=2`, `HALF_UP`, sin subir decimales a BD para cuadrar.
- Transacciones JDBC: toda conexión pooled devuelta con `autocommit=false` debe confirmar o revertir explícitamente.
- Scripts `.bat`/`.ps1`/`.vbs` Windows: CRLF, ASCII puro sin BOM (`.bat`/`.vbs`), UTF-8 con BOM (`.ps1`).
