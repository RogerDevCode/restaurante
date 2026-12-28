# AGENTS.md — Proyecto Restaurante 2026

> Contexto (arquitectura, BD, build, estado): ver `CONTEXT.md`. Stack: Java 21 + Swing, MySQL 8.4 (Docker `restaurante-db-1`, `admin/admin`). Ant legado (`src/`, `build.xml`) + Maven 4 módulos (`restaurante-shared`, `restaurante-backend`, `restaurante-swing`, `restaurante-launcher`). `DISPLAY=:0.0`. Git: nunca commitear scratch (`Test*.java`, `test_tab*`, `debug.log`, `target.txt`, capturas/PDF en raíz).

## Build / Deploy / Test (Linux, raíz)

| Comando | Uso |
|---|---|
| `ant -q compile jar && cp -f dist/Restaurante.jar Restaurante_Ejecutable/Restaurante.jar` | Compilar/desplegar cliente Swing legado monolítico |
| `./mvnw test` | Suite Maven 4 módulos (JUnit 5 + Vintage). Última corrida 18/12/2026: **446 tests, 0 fallos** (shared 94, backend 164, swing 183, launcher 5; 3/3 corridas seguidas sin flake) — re-ejecutar antes de citar. JaCoCo corre en fase `test`: reportes en `*/target/site/jacoco/` |
| `./mvnw -q -pl restaurante-backend,restaurante-swing -am test` | Verificación enfocada backend + cliente |
| `./mvnw -pl restaurante-swing -am test -Plegacy-tests` | Árbol legado `test/` (867 `@Test` unitarios; excluye `*IT`/`*E2EVirtual`). **Solo** con `-DDB_URL/-DDB_NAME/-DMYSQL_DATABASE` → `restaurante_test` en 3307: la guardia **RT-01** (`validate`) aborta en cualquier otro caso. Nunca distribuir jars de esta corrida (incluyen MySQL en scope test) |
| `./generar_restaurante_ejecutable.sh` | Regenera `Restaurante_Ejecutable/` con los **cuatro** jars + librerías + zip reproducible; exige git limpio. También borra/regenera `/home/manager/Sync/java_proyects/RETAURANTE2026/Restaurante.zip` excluyendo `test/` (ver Reglas) |
| `./empaquetar_produccion.sh [--ligero]` | Genera `../Restaurante_2026_Produccion.zip` |
| `ant test` | Suite Ant (`build/test/results/`); con `.env` operativo aborta por guardia. Desechable 3307: previo `docker compose -p <proyecto> -f docker-compose.e2e.yml up -d` + `./inicializar_bd_test.sh --datos`, y `ant test -DDB_URL="jdbc:mysql://127.0.0.1:3307/restaurante_test" -DDB_NAME=restaurante_test -DMYSQL_DATABASE=restaurante_test -DDB_USER=restaurante_test_app -DDB_PASSWORD=test_only_app_password` (+ mismas `-Dtest-sys-prop.*`, URL completa `?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC`) |
| `ant integration-test` | Integración contra MySQL efímero 3307; levanta/baja compose solo (liberar 3307 antes) |
| `./e2e_virtual.sh [clase]` · `./e2e_bootstrap_virtual.sh` · `./e2e_dia_completo_virtual.sh [clase]` | E2E Xvfb `:99`, UI real, BD desechable `restaurante_test` (`E2E_SEED_PLATOS=108` = siembra combinatoria) |
| `./e2e_fase6_remota_virtual.sh` | Modo separado: MySQL efímero + backend Javalin en puerto libre + Swing contra `RESTAURANTE_API_URL`; exige **cero `com/mysql/` en el jar cliente** |
| `./generar_bd_test.sh` · `./cargar_bd_test.sh` · `./inicializar_bd_test.sh [--datos]` · `./verificar_bd_test.sh` | Ciclo fixture `BD-test.sql` (109 platos, config 40/16) en BD desechable 3307 |
| `./drill_restauracion_bd.sh` · `..._secundaria.sh` · `./redteam_autoreparacion_bd.sh` · `./drill_corte_electrico.sh` | Drills efímeros: restauración (`RESTAURACION_SECUNDARIA_OK`), autoreparación (`REDTEAM_AUTOREPARACION_OK`), corte eléctrico (`DRILL_CORTE_ELECTRICO_OK`) |

## Arranque (producción)

- Monolítico: `cd Restaurante_Ejecutable && DISPLAY=:0.0 java -jar Restaurante.jar`. Separado: `./iniciar_backend.sh` (Javalin `API_HOST:API_PORT`, 8080) + `./iniciar_cliente.sh` (`RESTAURANTE_API_URL`); cliente **sin** driver MySQL.
- Servicios sin abrir la app: `java -jar Restaurante.jar --migrate-db` · `--respaldar [dir]` · `--verificar-respaldo <sql>` · `--restaurar-respaldo <sql>`. Login demo `admin`/`admin`; instancia única puerto **49200**.

## Base de datos

- Esquema oficial `VERSION_ESQUEMA = 27` (`src/infraestructura/MigradorEsquemaJdbc.java`): **29 tablas** (`inventario_movimientos` V23; `plato_grupo_variantes`/`plato_variante_opcion` V24; destino cocina V26; referencia/cuotas por pago V27). Validar `CHECKSUM_MIGRACION_V27`.
- `./inicio_fresco.sh [--forzar]` **destructivo**: backup → vacía 25 tablas → siembra (probar con `MYSQL_DB=restaurante_prueba ... --forzar`). `./clean-db.sh` / `clean-db.bat`: modo `[1]` (`--operativo`, `limpiar_para_comenzar_hoy.sql`, conserva maestros), `[2]` (`--total`, `limpiar_total_desde_cero.sql`, vacía todo y deja solo `admin`/`admin`), o `[3]` (`--profundo`, `DROP DATABASE` + `CREATE DATABASE` + importa `BD.sql` limpio + `--migrate-db`), todos con backup previo verificado y reintento interactivo ante errores `1045`/`1044`/`1142`.
- `BD.sql` (limpio: 0 platos/salas/categorías/mesoneros, solo `admin`/`admin` activo + `bootstrap_inicial_completado='1'` para dev/arranque inmediato) + `BD-con-platos.sql` (respaldo del catálogo demo original, montado por `docker-compose*.yml` y drills) + `actualizar_bd.sql` + `db/migrations/actualizar_bd.sql`: los dos últimos **byte-idénticos** (`InstaladoresSeguridadTest`). Todo cambio de esquema se refleja además en `inicio_fresco.sh`, `limpiar_para_comenzar_hoy.sql`, `limpiar_total_desde_cero.sql`, `eliminar_ventas_y_tickets.sql` y el fixture `BD-test.sql`/`db/e2e/`.
- **Sincronización BD ↔ Java (redteam obligatoria):** ante cualquier cambio de BD (tablas/columnas/índices/constraints/triggers/migraciones) o de Java asociado (DAOs, repos JDBC, SQL, DTOs persistidos), auditar adversarialmente la sincronización BD viva/esquema ↔ código antes de cerrar.

## Instaladores Windows (1-clic, requieren Admin)

Vigente: `instalacion_completa_un_clic.bat` + `instalador_inteligente_1clic.ps1`. Utilidades: `configurar_mysql.ps1`, `iniciar_restaurante.bat`, `iniciar_backend.bat`, `iniciar_cliente.bat`, `generar_restaurante_ejecutable.bat`, `listar_impresoras.bat`, `demo_7dias_windows.bat/.ps1`, `clean-db.bat`, `eliminar_ventas_y_tickets.bat`; en `Restaurante_Ejecutable/` además `instalacion_completa_un_clic_vzla.bat` (offline estricto).

## Vocabulario de dominio (sin excepciones)

- **Comanda** (`ServicioComandaCocina`): ronda a cocina/barra; imprime solo el incremento de la ronda, nunca lo servido. Cero impacto contable.
- **Cuenta de Mesa / Pedido** (`pedidos`/`detalle_pedidos` en `PENDIENTE`): consumo acumulado; pre-cuenta informativa no fiscal, modificable.
- **Factura** (`FINALIZADO`): venta fiscal definitiva (correlativo, IVA, `pedido_pagos`); libera mesa y alimenta el Cierre Z inmutable.
- **3 anulaciones**: ① ítem/comanda (cocina, sin dinero); ② fuga/cuenta no pagada (sin pagos ni caja); ③ factura cobrada (contra-asiento formal en `pedido_saldos_movimientos` + reversión en caja para cuadrar Cierre Z).
- **Inventario (V23)**: solo platos con `controla_stock=1` (`stock_actual`, `stock_minimo`); cada `ENTRADA`/`AJUSTE`/`SALIDA_COMANDA`/`REVERSION_ANULACION` va a `inventario_movimientos`. El descuento de stock ocurre al enviar la comanda, no al cobrar.

## Notas para agentes

### Graphify

- Si existe `graphify-out/graph.json`, preferirlo antes que grepear para estructura (definiciones, callers/callees, cadenas, importadores, tests): `graphify query "<pregunta>"` · `def/callers/callees/chain/importers/tests/outline <Término>` (salida `fichero:línea` tersa, sin coste LLM). `GRAPH_REPORT.md` solo para contexto amplio.
- Excepciones (usar `rg`/fuente): literales, config, comentarios, SQL en strings; grafo ausente/stale; siempre para verificar/editar lo citado (el grafo orienta, la fuente manda). Si `callers` discrepa de `rg`, confiar en `rg`.
- **Update obligatorio sin coste LLM** al comenzar sesión, tras `git pull` y después de `commit`+`push`: `GRAPHIFY_BACKEND=none graphify update .`. No reconstruir desde cero sin necesidad (`extract . --code-only` + `cluster-only .`); capa semántica LLM **no** por defecto. `graphify-out/` es salida generada (~16 MB): no commitearla sin decisión expresa.

### Separación backend/frontend (estado)

- **Fases 5–8 cerradas (03–06/12/2026):** pedidos/comandas con versión optimista e idempotencia durable; cobro, IGTF/Cashea, factura, anulación fiscal y Cierre Z en backend con payload firmado impreso localmente; operación/auditoría (clientes, usuarios/roles, dashboard, Libro de Ventas, anulados, mesoneros, telemetría, KDS); retirada del driver MySQL del cliente y empaquetado dual. Evidencia: `bitacora-contexto-produccion.md` y `docs/plan_separacion_backend_frontend.html`.
- **Posterior (09–11/12/2026):** inventario V23 (DTOs Shared, endpoints Backend, UI/E2E), catálogo/mesoneros/`listarPedidos` a HTTP, PWA cocina/gerencia, barra de migas y logo cuadrado, instalador 1-clic pre-flight/offline, E2E remoto fail-fast si el cliente incluye MySQL.
- Por fase: actualizar `docs/plan_separacion_backend_frontend.html` con lo realmente terminado y su evidencia; **no cerrar por tener solo endpoints o compilación**; re-correr gates completos antes de afirmar cierre.

### E2E «día completo» combinatorio (cerrado 15/12/2026)

- Continuidad: `docs/continuidad_dia_completo_e2e.html` — leer primero al retomar (receta, trampas Xvfb/lock/3307, jars Jackson, pasos pendientes).
- Estado: `./e2e_dia_completo_virtual.sh` → `E2E_OK` (fases 12–14: variantes repetidas visibles, gerente con Libro de Ventas, 16 finalizados / 2 anulados / Bs 8603.40 + Cierre Z). Fixes: volver al split tras crear plato, snapshot de variantes en Finalizar, restaurar OPCION_B por texto antes del cobro, ancho honesto del toolbar del historial (scroll real a 1366px). Jackson 2.23.0: jars trackeados en `librerias/` y en classpath Ant (`nbproject/project.properties`, `build.xml -post-jar`, `generar_restaurante_ejecutable.sh`); `run.test.jvmargs=` para que `ant test` forkée bien.

## Reglas de implementación

### Avance de ejecución — Operaciones de Mesa (1 a 5, solo Swing) — iniciado 28/12/2026

**Hoja de ruta:** implementar una a una en orden 1 → 5, solo en cliente Swing (caja, gerencia, Maître / responsable con permiso `OPERAR_MESAS`), con paridad monolítico + backend HTTP, TDD estricto y revisión adversarial con PAL por entrega.

| # | Operación | Spec / Plan | Estado |
|---|---|---|---|
| 1 | **Cambiar de mesa** (misma sala u otra, permiso `OPERAR_MESAS`, aviso opcional a cocina/barra marcado por defecto) | [Spec](docs/superpowers/specs/2026-12-28-operaciones-mesa-cambio-mesa-design.md) · [Plan](docs/superpowers/plans/2026-12-28-operaciones-mesa-cambio-mesa.md) | **Hecho (28/12/2026)** |
| 2 | **Unir / fusionar mesas** (misma sala u otra, permiso `OPERAR_MESAS`, absorción in-place sin migración BD + aviso cocina/barra) | [Spec](docs/superpowers/specs/2026-12-28-operaciones-mesa-unir-mesas-design.md) · [Plan](docs/superpowers/plans/2026-12-28-operaciones-mesa-unir-mesas.md) | **Hecho (28/12/2026)** |
| 3 | **Transferir ítems entre mesas** | Pendiente | Pendiente |
| 4 | **Dividir cuenta (split check)** | Pendiente | Pendiente |
| 5 | **Cambiar / reasignar mesonero** | Pendiente | Pendiente |

**Avance detallado — Entrega #1 (Cambiar de mesa):**
- [x] Diseño aprobado (`Enfoque A`: mutación atómica in-place en las 3 capas + aviso informativo a cocina/barra, sin migración BD).
- [x] Plan TDD creado en `docs/superpowers/plans/2026-12-28-operaciones-mesa-cambio-mesa.md`.
- [x] Task 1: Permiso `OPERAR_MESAS` y DTOs en `restaurante-shared` + `PoliticaAcceso`/`ConfiguracionAccesosServicio`/`RolRuta`.
- [x] Task 2: Transacción JDBC + servicio + `POST /api/v1/pedidos/{id}/cambiar-mesa` en `restaurante-backend` + IT MySQL efímero 3307.
- [x] Task 3: Ruta monolítica (`PedidosDao`/`PedidoServicio`/`PedidosControlador`) y cliente remoto (`ClienteHttpBackend`/`AdaptadorPedidosHttp`).
- [x] Task 4: Ticket corto de aviso a cocina/barra en `ServicioComandaCocina`.
- [x] Task 5: UI Swing (`DialogoCambiarMesa`, menú *"Operaciones de mesa"* y clic derecho en mapa de mesas).
- [x] Task 6: Revisión adversarial con PAL (fixes: validación `tipo_pedido = 'MESA'`, `FOR UPDATE` en `lock.cobro.pedido.<id>`, `AtomicLong` token de carga en diálogo), suite Maven 4 módulos + JaCoCo PASS, Ant `compile jar` PASS, JAR cliente 0 refs `com/mysql/`.

- **Ruta de datos nueva:** Shared (DTO) → Backend (controlador/servicio/repo JDBC) → Swing (`Adaptador*Http`) → Vista. El cliente Swing no abre JDBC ni instancia DAOs; verificar `unzip -l RestauranteCliente.jar | grep com/mysql` antes de dar por buena una separación (los E2E remotos se niegan a correr si hay driver).
- **JaCoCo obligatorio:** JaCoCo está configurado en el pom raíz (executions `prepare-agent` + `report` enlazadas a la fase `test` de shared/backend/swing; reportes en `*/target/site/jacoco/jacoco.csv` e `index.html`). **Ningún cambio a código de producción (ni de tests) se cierra sin regenerar el reporte JaCoCo** y sin que bajen la cobertura de líneas/ramas de los paquetes tocados respecto de la línea base de `docs/plan_cobertura_tests_pantallas.html`. Umbrales meta (Fase 6): paquete `Vista` ≥70% líneas / ≥60% ramas; rutas P0 de dinero ≥90% / ≥80%. Nunca empaquetar ni distribuir artefactos generados bajo `-Plegacy-tests` (lleva `mysql-connector-j` en scope test); tras `package`, `unzip -l *Cliente.jar | grep com/mysql/` debe ser vacío. El perfil `legacy-tests` exige la guardia **RT-01** (`restaurante_test` en 3307; aborta en `validate` en cualquier otro caso).
- **Inventario/esquema:** conservar `controlaStock`, `stockActual`, `stockMinimo` en `PlatosServicio.normalizar`; scripts SQL y fixture sincronizados; validar `CHECKSUM_MIGRACION_V26`.
- **Rama `main`:** commitear/pushear directo a `main` (sin feature branches ni PR). Antes de cambios: `git checkout main && git pull --ff-only origin main`.
- **Secretos fuera de git:** todo archivo con usuarios/contraseñas, HMAC/firmas, volcados con datos reales (`*.sql` de respaldo, `pre_migracion_*`, emergencias) o logs con credenciales va a `.gitignore` **aunque sea de pruebas**; el `.env` real nunca se rastrea (solo `.env.example`). Antes de cada commit: `git status --short` + `git ls-files | grep -iE "env|respaldo|log|key|hmac|cred|sql"`; si algo sensible está rastreado, `git rm --cached` + patrón en `.gitignore` (preferentes: `**/respaldo_*`, `**/pre_migracion_*`, `**/restaurante_*.sql`, `*.hmac`, claves `*.pem`). Credenciales temporales de scripts/tests → `/tmp/opencode` o rutas ya ignoradas.
- **DB prod:** `docker exec restaurante-db-1 mysql -uadmin -padmin restaurante -e "..."` (sin `mysql` CLI en host). Toda BD efímera con proyecto Compose **explícito**: `docker compose -f docker-compose.integration.yml -p <proyecto> up -d` / `down --volumes` — jamás sin `-p`.
- **E2E por interfaz (obligatorio):** preferir siempre UI real (botones/campos/tablas) en Xvfb `:99` con teclado/mouse virtuales; **prohibido** invocar DAO/servicios o tocar BD para preparar/verificar estado en E2E. Wrapper solo acepta `restaurante_test` en 3307. Bootstrap en BD virgen: `./e2e_bootstrap_virtual.sh` (privilegios mínimos, no ampliar). Impresión E2E: `ACCION_IMPRESION=IMPRIMIR` con el `lp` falso del runner (nunca `VISOR`: bloquea al Robot).
- **Reinicio desde agente:** jamás mezclar en una llamada `pkill -f "[R]estaurante.jar"` con texto plano `Restaurante.jar` (la bash se auto-mata): `pkill` en una llamada, arranque en otra. Arranque: `systemd-run --user --collect --unit=restaurante-app --working-directory=<Restaurante_Ejecutable> --setenv=DISPLAY=:0.0 --setenv=XAUTHORITY=~/.Xauthority java -jar Restaurante.jar`; si la unit está cargada: `systemctl --user stop restaurante-app; sleep 2; systemctl --user reset-failed restaurante-app`. No reiniciar en horario de servicio sin pedirlo.
- **Tests unitarios:** usan la BD del `.env`: no correr `ant test` tras sembrar datos limpios salvo necesidad. Test único en scratch 3307: `ant test-single(-method) -Dtest.class=… -Dtest.includes=… -Djavac.includes=…` neutralizando `.env` con `-DDB_URL/-DDB_NAME/-DMYSQL_DATABASE` → `restaurante_test` y sysprops vía `-Dtest-sys-prop.DB_URL/DB_USER/DB_PASSWORD`.
- **Evidencia** (`bitacora-contexto-produccion.md`): encabezado `snapshot DD/MM/AAAA HH:MM`; formato `comando → archivo de salida → PASS/FLAKY/FAIL` con alcance real demostrado (un PASS parcial no cierra un gate integral). Al cerrar trabajo reciente, snapshot nuevo en vez de citar evidencia antigua.
- **Watchdogs inteligentes + patrón Observer (obligatorio en procesos largos):** todo proceso, sub-proceso o sub-agente lanzado en segundo plano (suites completas, E2E, builds, drills, agentes) debe nacer con su **observador** registrado antes de arrancar: comando exacto, log, archivo de estado/marcadores con exit codes, PID raíz del árbol y señal de fin esperada; el agente principal se suscribe a la **notificación de término/fallo** del harness y **no hace polling en bucle** (solo lecturas puntuales ante eventos o consulta del usuario). Su **watchdog** vigila *progreso real* (crecimiento/mtime del log, marcadores, árbol de procesos hijo, consumo), nunca solo el tiempo transcurrido, con umbrales **conservadores y período de gracia**: ante sospecha de cuelgue primero diagnostica (árbol, huérfanos que heredan pipes/FDs, stacks, último reporte) y solo actúa si el estancamiento está confirmado, con la intervención **menos invasiva** (p. ej. terminar solo los nietos huérfanos identificados por PID, jamás matar el proceso padre a mitad ni romper su cleanup: dejar correr el `down`/cierre del script, preservar logs y exit codes, y registrar la acción en el archivo de estado). Ejemplo canónico: baseline Fase 0 (18/12/2026), donde 3 `atril` huérfanos retenían el pipe del fork de Surefire y congelaron el log 45 min: se diagnosticó por árbol/pila y se desbloquearon solo esos PID, completando la corrida sin romperla.
- **Dinero:** 2 decimales de punta a punta (`DECIMAL(*,2)`; setters y `CalculoMonetarioPedido.validarMontoCalculado` rechazan `scale > 2`); intermedia con más decimales (ESCALA_INTERMEDIA 8, `ROUND(...,2)` por pedido en SQL) y redondeo único HALF_UP al límite de línea/pedido: `Σ desglose == cabecera`. No subir decimales a la BD para "cuadrar".
- **Esquema vs clave/valor:** antes de añadir columna (sobre todo en `config`), evaluar `configuracion_sistema` (`ConfigClaves`/`ConfiguracionRepositorio`) y evitar DDL innecesario.
- **Transacciones JDBC:** conexión pooled devuelta en `autocommit=false` se revierte como protección y, si hubo escrituras, `close()` registra SEVERE y propaga: todo flujo propietario confirma o revierte explícitamente.
- **DI por constructor** en dependencias nuevas/modificadas; ensamblaje en el punto de composición (`restaurante.Restaurante`, `com.restaurante.backend.RestauranteBackendMain`); no instanciar DAOs/servicios dentro de vistas. Incremental, sin frameworks DI ni refactors masivos sin necesidad.
- **Matisse:** `src/Vista/Sistema.java` tiene edición manual fuera de `Sistema.form` (scroll lateral, `btnDashboard`, contrastes, barra de migas). No regenerar desde Matisse; si se edita el `.form`, remodelar el `JScrollPane` allí.
- **Scripts Windows:** `.bat`/`.cmd`/`.ps1`/`.vbs` en **CRLF** (`.gitattributes` fija `eol=crlf`). `.bat` sin `chcp 65001`, ASCII puro sin BOM (sin acentos/ñ/¿); `.ps1` UTF-8 **con BOM** + `[Console]::OutputEncoding = [System.Text.Encoding]::UTF8`; `.vbs` ASCII puro sin BOM.
- **Regenerar (`"regenerar"`):** cuando el usuario pida **regenerar**, ejecutar el ciclo completo en orden: ① **clean build** (`ant clean jar && ./mvnw clean -q -DskipTests package`, verificando `0` referencias `com/mysql/` en el JAR cliente), ② **generar `Restaurante_Ejecutable/`** (`./generar_restaurante_ejecutable.sh`, con árbol git limpio → regenera `Restaurante_Ejecutable/`, `Restaurante_Ejecutable.zip` y `../Restaurante.zip`), y ③ **regenerar todos los `.zip` de distribución** (`./empaquetar_produccion.sh` → `../Restaurante_2026_Produccion.zip`, y `/home/manager/Sync/java_proyects/RETAURANTE2026.zip` según la regla de empaquetado ligero).
- **Ejecutable + zip de proyecto:** al generar el ejecutable, generar también `/home/manager/Sync/java_proyects/RETAURANTE2026/Restaurante.zip`: `rm -f` previo y `cd .. && zip -r Restaurante.zip Restaurante/ -x "Restaurante/test/*"`.
- **Empaquetado ligero `RETAURANTE2026.zip`:** limpiar media/scratch/reportes obsoletos si aplica (`videos/`, `error*.mp4`, `error-1.ogg`, `img.jpeg`, `Pedro-icon.jpeg`, `bounds-real.csv`, `evidencias/`, `respaldos/`, `tickets/`, `graphify-out/`), `rm -f` del zip previo y empaquetar desde `/home/manager/Sync/java_proyects` conservando fuentes, configuraciones, `capip_claves_maestras/` y compilados (`Restaurante_Ejecutable/`, `dist/`, `build/`, `restaurante-*/target/`), excluyendo `.git/`, `test/`, `docs/`, `media/`, `Restaurante_Ejecutable.zip` y los `.zip`/`.sha256` de nivel superior (`-x "RETAURANTE2026/*.zip" "RETAURANTE2026/*.zip.sha256" "RETAURANTE2026/Restaurante/Restaurante_Ejecutable.zip" "RETAURANTE2026/Restaurante/.git/*" "RETAURANTE2026/Restaurante/.git" "RETAURANTE2026/Restaurante/test/*" "RETAURANTE2026/Restaurante/docs/*" "RETAURANTE2026/Restaurante/media/*" "RETAURANTE2026/Restaurante/media"`).
- **Documentación en HTML:** toda documentación/reportes del proyecto en `.html` (CSS pulido, tablas estilizadas, componentes interactivos, gráficos, badges, buena responsividad), aprovechando el HTML frente a Markdown.
- **Skills:** `verification-before-completion` (evidencia antes de cerrar), `systematic-debugging` (causa raíz en 4 fases, sin shotgun), `test-driven-development` (rojo-verde-refactor en lógica contable/fiscal/autorización), `java-concurrency-edt-audit` (prohibido bloquear el EDT con E/S/JDBC; derivar a `SwingUtilities.invokeLater()`), `crossplatform-scripts-guard` (encoding/BOM/CRLF); locales (`.agents/skills/`, `.claude/skills`): `brainstorming` antes de diseñar features, `ub-mode`+TDD en lógica contable/fiscal nueva (sin refactors masivos en Swing legacy), `java-concurrency-edt-audit` al tocar UI, `systematic-debugging` ante fallos, `caveman` para respuestas concisas, `verification-before-completion` siempre al cerrar.
