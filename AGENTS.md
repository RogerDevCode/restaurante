# AGENTS.md — Proyecto Restaurante 2026

> Contexto (arquitectura, BD, build, estado): ver `CONTEXT.md`. Stack: Java 21 + Swing, MySQL 8.4 (Docker `restaurante-db-1`, `admin/admin`). Ant legado (`src/`, `build.xml`) + Maven 5 módulos (`restaurante-shared`, `restaurante-backend`, `restaurante-swing`, `restaurante-launcher`, `restaurante-instalador`). `DISPLAY=:0.0`. Git: nunca commitear scratch (`Test*.java`, `test_tab*`, `debug.log`, `target.txt`, capturas/PDF en raíz).

## Build / Deploy / Test (Linux, raíz)

| Comando | Uso |
|---|---|
| `ant -q compile jar && cp -f dist/Restaurante.jar Restaurante_Ejecutable/Restaurante.jar` | Compilar/desplegar cliente Swing legado monolítico |
| `./mvnw test` | Suite Maven 4 módulos (JUnit 5 + Vintage). Última corrida 31/12/2026 (`e9435f2`, Xvfb): **856 tests, 0 fallos** (shared 149, backend 208, swing 493, launcher 6) — re-ejecutar antes de citar. JaCoCo corre en fase `test`: reportes en `*/target/site/jacoco/` |
| `./mvnw -q -pl restaurante-backend,restaurante-swing -am test` | Verificación enfocada backend + cliente |
| `./mvnw -pl restaurante-swing -am test -Plegacy-tests` | Árbol legado `test/` (867 `@Test` unitarios; excluye `*IT`/`*E2EVirtual`). **Solo** con `-DDB_URL/-DDB_NAME/-DMYSQL_DATABASE` → `restaurante_test` en 3307: la guardia **RT-01** (`validate`) aborta en cualquier otro caso. Nunca distribuir jars de esta corrida (incluyen MySQL en scope test) |
| `./generar_restaurante_ejecutable.sh` | Regenera `Restaurante_Ejecutable/` con los **cuatro** jars + librerías + `VERSION.txt` + zip reproducible; exige git limpio |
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

## Estado actual y cierre de sesión (31/12/2026)

- **Rama `main` = `origin/main` en `e9435f2`** (0 cambios de código pendientes; `VERSION_ESQUEMA = 27`, `APP_VERSION = 2.1.0`).
- **Tests / Cobertura vigentes (31/12/2026, Xvfb):** `./mvnw test` **856/856 PASS** (shared 149, backend 208, swing 493, launcher 6). JaCoCo `restaurante-swing`: **`Vista` `66,64%` líneas / `40,14%` ramas** (`19.093/28.650`, `5.342/13.308`) · **`Servicio` `46,13%` / `30,93%`**. `RestauranteCliente.jar`: **0** refs `com/mysql/`.
- **Graphify:** `12.084` nodos, `44.948` aristas, `364` comunidades.
- **Entregas cerradas (referencia rápida):**
  - Separación backend/frontend (Fases 5–8), inventario V23, PWA cocina/gerencia, E2E «día completo» (`docs/plan_separacion_backend_frontend.html`, `docs/continuidad_dia_completo_e2e.html`).
  - Corrección de solapes/recortes UI Swing H1–H7 + matriz global (`docs/reporte-solapes-ui-2026-12-28.html`).
  - Operaciones de mesa 1–5 (`OPERAR_MESAS`): cambiar mesa, unir mesas, transferir ítems, dividir cuenta y reasignar mesonero (specs/plans en `docs/superpowers/`).
  - 31/12/2026: switch global oculto T1/T2 (`Alt+F12`), discreción total Opción C (`🌿` en barra inferior sin texto de tasa), *Limpiar mesa* con devolución de stock, fix auditoría PDF remota (`POST /api/v1/auditoria/pedidos`), *Venta directa* (`F6`) con check `Cocina` por línea, Top 5 atajos (`F7`, `F9`, `Ctrl+H`, `Ctrl+I`, `Ctrl+L`) registrados en «Acerca de» y `DialogoAtajosTeclado`, fixes `better-interface` (4 `HIGH` + 7 `MEDIUM`/`LOW`), y fix ticket corto en cobro fiscal remoto (`GeneradorPdfDocumentoFiscal`).
- **ZIP vigente:** `/home/manager/Sync/java_proyects/RETAURANTE2026_v2.1.0_BD-V27_20261231.zip` (**68 MB**, 1.311 archivos, SHA-256 `de73b6c3936a6eb597d3ae26bc0dfeecaff63ed1d4651e9bf3f578432cce04f0`). Incluye `test/` (para NetBeans Ant) y `capip_claves_maestras/` (**USO PRIVADO**, contiene `capip_privada.pem` — **nunca** entregar al cliente final ni subir a GitHub).
- **Prompt adversarial UI/UX guardado:** `revision.txt` (en raíz, sin rastrear) — listo para pegar a un agente red-team de solo lectura.
- **Archivos sin rastrear (no commitear sin decisión expresa):** `falla1.txt`, `revision.txt`, `liberar-mesa.png`, `evidencias/produccion/2026-12-29/`, `evidencias/ui-fixes-2026-12-30/`, `e2e_video_impresion_cocina_virtual.sh` y `e2e_video_platos_favoritos_virtual.sh` (tienen credenciales/HMAC de prueba embebidos); opcionales limpios: `docs/superpowers/plans/2026-12-30-autorizacion-puntual-supervisor.md`, `scripts/guion_impresion_cocina.json`, `scripts/guion_platos_favoritos.json`.

### Mejoras pendientes (implementar 1 a 1)

- [ ] **1. Estabilidad y layout inicial de *Atención Directa (Split)* en Windows:** `minimoDerechoSplit` acotado ya aplicado en `e9435f2` (mantiene 1 fila a `1366@150%` y evita scroll horizontal forzado); falta validar visualmente en laptop Windows `1366×768` real con barra de tareas y red-team usando `revision.txt`.
- [ ] **2. Completar atajos de caja de alta frecuencia:** `Ctrl+Shift+R` (reimprimir última factura sin entrar a Pedidos), `Ctrl+M` (selector rápido de mesa), `Ctrl+K` (acceso directo a Cierre X/Z) y `Ctrl++`/`Ctrl+-`/`Ctrl+0` (escala de texto rápida).
- [ ] **3. Cerrar meta JaCoCo de `Vista` (≥ 70% líneas):** actualmente **`66,64%` líneas / `40,14%` ramas** (`restaurante-swing`, `e9435f2`); cubrir rutas faltantes de `PanelAtencionMesasSplit`, `DialogoVentaDirecta` y cobro multimoneda.
- [ ] **4. Respaldo automático verificado tras Cierre Z:** ejecutar `--respaldar` + `--verificar-respaldo` automático al completar cada Cierre Z con rotación (p. ej. 30 días) y aviso discreto solo si falla.
- [ ] **5. Revisión de seguridad y auditoría SQL / API:** auditar consultas JDBC, validación de permisos (`OPERAR_MESAS`, `APLICAR_TASA_SECUNDARIA`) y endpoints Javalin usados por tablets y PWA.
- [ ] **6. PWA Cocina (KDS) y Gerencia:** reconexión automática ante microcortes de Wi-Fi, indicador de última sincronización y alerta visual/sonora opcional para nuevas comandas o demora.

## Notas y reglas para agentes

- **Graphify:** si existe `graphify-out/graph.json`, preferirlo antes que grepear para estructura (`graphify query`, `def/callers/callees/chain/importers/tests/outline`). Excepciones (`rg`/fuente): literales, config, comentarios, SQL en strings, verificar lo citado. **Update obligatorio sin coste LLM** al comenzar sesión, tras `git pull` y tras `commit`+`push`: `GRAPHIFY_BACKEND=none graphify update .`. No commitear `graphify-out/`.
- **Ruta de datos nueva:** Shared (DTO) → Backend (controlador/servicio/repo JDBC) → Swing (`Adaptador*Http`) → Vista. El cliente Swing no abre JDBC ni instancia DAOs; verificar `unzip -l RestauranteCliente.jar | grep com/mysql` vacío.
- **JaCoCo obligatorio:** ningún cambio a código de producción (ni tests) se cierra sin regenerar JaCoCo y sin bajar líneas/ramas respecto de la línea base. Metas Fase 6: `Vista` ≥70% líneas / ≥60% ramas; rutas P0 de dinero ≥90% / ≥80%. Nunca distribuir jars generados bajo `-Plegacy-tests`.
- **Inventario/esquema:** conservar `controlaStock`, `stockActual`, `stockMinimo` en `PlatosServicio.normalizar`; scripts SQL y fixture sincronizados; validar `CHECKSUM_MIGRACION_V27`.
- **Rama `main`:** commitear/pushear directo a `main` (sin feature branches ni PR). Antes de cambios: `git checkout main && git pull --ff-only origin main`.
- **Secretos fuera de git:** todo archivo con usuarios/contraseñas, HMAC/firmas, volcados reales o logs con credenciales va a `.gitignore` **aunque sea de pruebas**; `.env` real nunca se rastrea (solo `.env.example`). Antes de cada commit: `git status --short` + revisión de nombres sensibles.
- **DB prod:** `docker exec restaurante-db-1 mysql -uadmin -padmin restaurante -e "..."`. Toda BD efímera con `-p <proyecto>` explícito en `docker compose`.
- **Tests UI/E2E siempre en ambiente virtual no visible:** Xvfb (`DISPLAY=:99` o wrappers `e2e_*_virtual.sh`); nunca lanzar ventanas en `:0.0`. Prohibido tocar BD/DAOs en E2E por interfaz. Impresión E2E: `ACCION_IMPRESION=IMPRIMIR` con el `lp` falso del runner (nunca `VISOR`).
- **Reinicio desde agente:** no mezclar `pkill -f "[R]estaurante.jar"` con texto plano `Restaurante.jar` en la misma llamada. Arranque: `systemd-run --user --collect --unit=restaurante-app --working-directory=<Restaurante_Ejecutable> --setenv=DISPLAY=:0.0 --setenv=XAUTHORITY=~/.Xauthority java -jar Restaurante.jar`.
- **Watchdogs + patrón Observer:** procesos largos en segundo plano deben tener comando, log, marcadores/exit codes y notificación automática (sin polling en bucle). Ante cuelgue, diagnosticar árbol/FDs/stacks y actuar de forma mínima.
- **Dinero:** 2 decimales de punta a punta (`DECIMAL(*,2)`, escala intermedia 8, redondeo único HALF_UP al límite de línea/pedido: `Σ desglose == cabecera`).
- **Esquema vs clave/valor:** antes de añadir columna, evaluar `configuracion_sistema` (`ConfigClaves`/`ConfiguracionRepositorio`).
- **Transacciones JDBC:** todo flujo propietario en `autocommit=false` confirma o revierte explícitamente.
- **DI por constructor** en dependencias nuevas/modificadas; ensamblaje en `restaurante.Restaurante` y `com.restaurante.backend.RestauranteBackendMain`.
- **Matisse:** `src/Vista/Sistema.java` tiene edición manual fuera de `Sistema.form` (scroll lateral, `btnDashboard`, `btnInventario`, `btnAcercaDe`, `btnAtencionDirecta`, contrastes). No regenerar `initComponents()` desde Matisse.
- **Scripts Windows:** `.bat`/`.cmd`/`.ps1`/`.vbs` en **CRLF** (`.gitattributes`). `.bat`/`.vbs`: ASCII puro sin BOM (sin `chcp 65001`). `.ps1`: UTF-8 **con BOM**.
- **Regenerar (`"regenerar"`):** ① clean build (`./mvnw -q clean package -DskipTests && ant -q clean compile jar`, `0` refs `com/mysql/` en `RestauranteCliente.jar`), ② `SKIP_COMPILE=SI ./generar_restaurante_ejecutable.sh`, ③ **actualizar instalador Windows** (`./scripts/empaquetar_instalador_windows.sh` → `restaurante-instalador/target/InstaladorRestaurante.jar` con `payload.zip` Windows-only sin `.sh`, sin `.env.example`, sin fuentes/docs/videos/`.class`, y `Instalar_Restaurante_2026_v<ver>.exe` vía `installer/launch4j-config.xml` si Launch4j está disponible), ④ borrar el resto de `.zip`/`.sha256`, ⑤ generar únicamente `/home/manager/Sync/java_proyects/RETAURANTE2026_v<ver>_BD-V<schema>_<YYYYMMDD>.zip`.
- **Empaquetado `RETAURANTE2026_v<ver>_BD-V<schema>_<YYYYMMDD>.zip`:** desde `/home/manager/Sync/java_proyects`, conservar fuentes, **`test/`** (requerido por NetBeans Ant), `nbproject/` (sin `private/`), `capip_claves_maestras/` (**solo copia privada del propietario/socio**; jamás al cliente final) y `Restaurante_Ejecutable/` listo para correr; **excluir** siempre: `.git/`, `docs/`, `media/`, `*.zip`, `*.zip.sha256`, `logs/`, `Restaurante_Ejecutable/logs/`, `respaldos/`, `tickets/`, `graphify-out/`, `videos/`, `evidencias/`, `capturas/`, `efimero/`, `observaciones-videos-resueltas.html`, `checkbox-oculto-plato.html`, `Restaurante2026_DIAGNOSTICO_FALLO.log.txt`, `revision.txt`, `fallos.md`, `falla1.txt`, `tablet.txt`, `liberar-mesa.png`, `worktrees/`, `.agents/`, `.claude/`, `.commandcode/`, `.nb-cache/`, `nbproject/private/`, `dist/`, `build/`, `restaurante-*/target/`, `Restaurante_Ejecutable/runtime/`, `.env` y `Restaurante_Ejecutable/licencia.lic`.
- **Documentación en HTML:** toda documentación/reportes del proyecto en `.html` (CSS pulido, tablas, badges, responsividad).
- **Skills:** `verification-before-completion`, `systematic-debugging`, `test-driven-development`, `java-concurrency-edt-audit`, `crossplatform-scripts-guard`; UI/UX global instalada (`jakubkrehel/skills` en `~/.agents/skills/` y symlinks en Claude/Gemini/Codex/OpenCode/Cursor/Copilot: `better-interface`, `better-layout`, `better-accessibility`, `better-typography`, `better-colors`, `better-motion`, `better-ui`, `better-writing`, `interface-review`, `viewport-audit`, `build-design`, `explain-interface`, `state-machine`, `variant`, `break`, `afk`, `upskill`); locales: `brainstorming`, `ub-mode`, `caveman`.
