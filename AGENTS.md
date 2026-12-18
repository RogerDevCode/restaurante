# AGENTS.md — Proyecto Restaurante 2026

> Contexto de sistema (arquitectura, BD, build, estado actual): ver `CONTEXT.md`.
> Stack: Java 21 + Swing, MySQL 8.4 (Docker `restaurante-db-1`, `admin/admin`). Conviven dos árboles de build: **Ant legado** (`src/`, `build.xml`) y **multi-módulo Maven** (`restaurante-shared`, `restaurante-backend`, `restaurante-swing`, `restaurante-launcher`). Display `DISPLAY=:0.0`.
> Git: nunca commitear scratch (`Test*.java`, `test_tab*`, `debug.log`, `target.txt`, capturas/PDF generados en la raíz).

## Build / Deploy / Test (Linux, repo root)

| Comando | Uso |
|---|---|
| `ant -q compile jar && cp -f dist/Restaurante.jar Restaurante_Ejecutable/Restaurante.jar` | Compilación/despliegue del cliente Swing legado (monolítico) |
| `./mvnw test` | Suite Maven de los 4 módulos (JUnit 5 + Vintage para los tests JUnit 4). Última corrida local registrada (17/12/2026): 321 tests, 0 fallos (shared 94, backend 153, swing 69, launcher 5) — volver a ejecutar antes de citar como evidencia |
| `./mvnw -q -pl restaurante-backend,restaurante-swing -am test` | Verificación enfocada de backend + cliente |
| `./generar_restaurante_ejecutable.sh` | Regenera `Restaurante_Ejecutable/` con los **cuatro** jars (`Restaurante.jar`, `RestauranteBackend.jar`, `RestauranteCliente.jar`, `RestauranteLauncher.jar`), librerías y zip reproducible. Exige árbol git limpio. también borra y regenera `/home/manager/Sync/java_proyects/RETAURANTE2026/Restaurante.zip` excluyendo la carpeta `test/` |
| `./empaquetar_produccion.sh [--ligero]` | Genera `../Restaurante_2026_Produccion.zip` (opción `--ligero` para paquete reducido) |
| `ant test` | Suite unitaria Ant (resultados en `build/test/results/`; usa BD del `.env` — con `.env` operativo aborta por guardia). Para BD desechable 3307: `ant test -DDB_URL="jdbc:mysql://127.0.0.1:3307/restaurante_test" -DDB_NAME=restaurante_test -DMYSQL_DATABASE=restaurante_test -DDB_USER=restaurante_test_app -DDB_PASSWORD=test_only_app_password` (+ mismas `-Dtest-sys-prop.*` con URL completa `?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC`), previo `docker compose -p <proyecto> -f docker-compose.e2e.yml up -d` + `./inicializar_bd_test.sh --datos` |
| `ant integration-test` | Suite integra contra MySQL efímero (`restaurante_test` 3307); levanta/baja compose solo (liberar 3307 antes) |
| `./e2e_virtual.sh [clase]` · `./e2e_bootstrap_virtual.sh` · `./e2e_dia_completo_virtual.sh [clase]` | E2E en Xvfb `:99` por UI real sobre BD desechable `restaurante_test` (bootstrap/seed por interfaz; `E2E_SEED_PLATOS=108` siembra combinatoria) |
| `./e2e_fase6_remota_virtual.sh` | E2E del modo separado: levanta MySQL efímero, arranca el backend Javalin en puerto libre y ejecuta la UI Swing contra `RESTAURANTE_API_URL`; exige **cero clases `com/mysql/` en el jar cliente** |
| `./generar_bd_test.sh` · `./cargar_bd_test.sh` · `./inicializar_bd_test.sh [--datos]` · `./verificar_bd_test.sh` | Ciclo del fixture `BD-test.sql` (esquema completo V23 con salas id=1 ×4 mesas, 109 platos, config 40/16) en BD desechable 3307 |
| `./drill_restauracion_bd.sh` / `..._secundaria.sh` / `./redteam_autoreparacion_bd.sh` / `./drill_corte_electrico.sh` | Drills efímeros: respaldo/restauración, restauración heterogénea (`RESTAURACION_SECUNDARIA_OK`), autoreparación de esquema (`REDTEAM_AUTOREPARACION_OK`) y durabilidad ante corte (`DRILL_CORTE_ELECTRICO_OK`) |

## Arranque (producción)

| Acción | Cómo |
|---|---|
| Arranque manual monolítico | `cd Restaurante_Ejecutable && DISPLAY=:0.0 java -jar Restaurante.jar` |
| Arranque separado (Fase 8) | `./iniciar_backend.sh` (Javalin en `API_HOST:API_PORT`, 8080 por defecto) y `./iniciar_cliente.sh` (Swing leyendo `RESTAURANTE_API_URL`). Jars: `RestauranteBackend.jar` + `RestauranteCliente.jar`; el cliente **no** lleva driver MySQL |
| Servicios útiles sin abrir la app | `java -jar Restaurante.jar --migrate-db` · `--respaldar [dir]` · `--verificar-respaldo <sql>` · `--restaurar-respaldo <sql>` |
| Login demo | `admin` / `admin` · instancia única por puerto **49200** |

## Base de datos

- Esquema oficial `VERSION_ESQUEMA = 26` (`src/infraestructura/MigradorEsquemaJdbc.java`): **29 tablas**, incluidas `inventario_movimientos` (V23), `plato_grupo_variantes`/`plato_variante_opcion` (V24) y el destino a cocina a dos niveles (V26: `categorias.va_a_cocina` + `platos.enviar_cocina` NULL=hereda). La migración se valida con `CHECKSUM_MIGRACION_V26`.
- `./inicio_fresco.sh [--forzar]`: **destructivo** — backup → vacía 25 tablas (incl. `inventario_movimientos`) → siembra maestra/demos (probar con `MYSQL_DB=restaurante_prueba ... --forzar`).
- `./limpiar_para_comenzar_hoy.sh` / `.bat`: limpieza operativa de pedidos/pagos/cierres para iniciar servicio (backup previo; preserva maestros).
- `BD.sql` + `actualizar_bd.sql` + `db/migrations/actualizar_bd.sql` — los dos últimos **deben ser byte-idénticos** (lo exige `InstaladoresSeguridadTest`). Todo cambio de esquema debe reflejarse además en `inicio_fresco.sh`, `limpiar_para_comenzar_hoy.sql`, `eliminar_ventas_y_tickets.sql` y en el fixture `BD-test.sql`/`db/e2e/`.
- **Sincronización BD ↔ Java (regla obligatoria de redteam):** ante cualquier modificación de la base de datos (tablas, columnas, índices, constraints, triggers, migraciones) o del código Java asociado a la BD (DAOs, repositorios JDBC, consultas SQL, DTOs persistidos), se debe asegurar la mutua sincronización entre la BD viva/esquema oficial y el código Java mediante auditoría adversarial/redteam antes de cerrar la tarea.

## Instaladores Windows (un clic, requieren Admin)

`instalacion_completa_un_clic.bat` + `instalador_inteligente_1clic.ps1` (instalador vigente; variantes obsoletas retiradas). Utilidades: `configurar_mysql.ps1`, `iniciar_restaurante.bat`, `iniciar_backend.bat`, `iniciar_cliente.bat`, `generar_restaurante_ejecutable.bat`, `listar_impresoras.bat`, `demo_7dias_windows.bat/.ps1`, `limpiar_para_comenzar_hoy.bat`, `eliminar_ventas_y_tickets.bat`. En `Restaurante_Ejecutable/` se incluye además `instalacion_completa_un_clic_vzla.bat` (lanzador offline estricto).

## Vocabulario de dominio (usarlo sin excepciones)

- **Comanda** (`ServicioComandaCocina`): ronda enviada a cocina/barra; se imprime solo el incremento de la ronda en curso, nunca se reimprime lo servido. Cero impacto contable.
- **Cuenta de Mesa / Pedido** (`pedidos`/`detalle_pedidos` en `PENDIENTE`): consumo acumulado; pre-cuenta informativa no fiscal, modificable.
- **Factura** (`FINALIZADO`): venta definitiva fiscal (correlativo, IVA, `pedido_pagos`); libera mesa y alimenta el Cierre Z inmutable.
- **3 anulaciones**: ① ítem/comanda (cocina, no toca dinero); ② fuga/cuenta no pagada (sin pagos, sin caja); ③ factura cobrada (contra-asiento formal en `pedido_saldos_movimientos` y reversión en caja para cuadrar Cierre Z).
- **Inventario (V23)**: solo los platos con `controla_stock=1` (`stock_actual`, `stock_minimo`) son inventariables; cada `ENTRADA`, `AJUSTE`, `SALIDA_COMANDA` y `REVERSION_ANULACION` se registra en `inventario_movimientos`. No confundir comanda con movimiento de stock: el descuento ocurre al enviar la comanda, no al cobrar.

## Notas para agentes

### Graphify (sugerencia preferente para cualquier LLM/agente)

- **Si existe `graphify-out/graph.json`, prefiere consultarlo antes que grepear el árbol completo** para preguntas enfocadas de estructura: dónde se define algo, quién llama a quién, cadena de llamadas, importadores, tests de un símbolo, cómo se reparte una funcionalidad entre ficheros/módulos. Es solo una sugerencia preferente, no una obligación. Comandos CLI (v0.9.130; la consulta no consume tokens LLM; ejemplo real de este repo, verificado):
  - `graphify query "<pregunta>"` — subgrafo acotado de una pregunta amplia (p. ej. cómo se reparte el cobro entre módulos).
  - `graphify def <Nombre>` · `callers <Nombre>` · `callees <Nombre>` · `chain <A> <B>` · `importers <fichero/módulo>` · `tests <Nombre>` · `outline <fichero>` — salidas tersas con `fichero:línea` (p. ej. `graphify def ServicioComandaCocina` → `src/Servicio/ServicioComandaCocina.java:28`).
  - `graphify-out/GRAPH_REPORT.md` solo para contexto amplio de arquitectura (god nodes, conexiones sorprendentes, preguntas sugeridas); no leerlo entero por defecto.
- **Excepciones — sigue con `rg`/grep y lectura directa de la fuente**: literales, valores de configuración, comentarios y SQL dentro de strings (el grafo indexa estructura, no literales); cuando no exista grafo o esté desactualizado frente al cambio en curso; y siempre para verificar/editar el código citado (el grafo orienta, la fuente manda). `graphify callers` ya cruza con `rg`: si reporta líneas sin arista en el grafo, confía en `rg` para esas.
- **Actualización obligatoria del grafo (sin coste LLM)**: cuando exista `graphify-out/` (o tras un `git pull`), ejecuta `GRAPHIFY_BACKEND=none graphify update .` **al comenzar la sesión** y **después de hacer `commit` y `push`**, para mantener el árbol sincronizado con los cambios recientes sin consumir tokens.
- **No reconstruyas el grafo completo desde cero sin necesidad.** Si no existe `graphify-out/` y la tarea lo amerita (corpus grande o desconocido, muchas preguntas sobre él, ciclos entre módulos), constrúyelo **sin coste de tokens** en modo solo-código: `GRAPHIFY_BACKEND=none graphify extract . --code-only`, seguido de `graphify cluster-only .`. La capa semántica (docs/imágenes) exige un backend LLM (`graphifyy[gemini]`, o el skill `/graphify` con el agente anfitrión cuando no hay clave en el entorno): **no la actives por defecto**.
- `graphify-out/` es salida generada (el `graph.json` de este repo pesa ~16 MB): no commitearla sin decisión expresa.

### Separación backend/frontend (estado)

- **Fases 5–8 cerradas** (03–06/12/2026): pedidos/comandas con versión optimista e idempotencia durable; cobro, IGTF/Cashea, factura, anulación fiscal y Cierre Z en el backend con payload firmado impreso localmente; operación/auditoría (clientes, usuarios/roles, dashboard, Libro de Ventas, anulados, mesoneros, telemetría, KDS); retirada del driver MySQL del cliente y empaquetado dual. Evidencia histórica de cierre en `bitacora-contexto-produccion.md` y `docs/plan_separacion_backend_frontend.html` (fases 5–8).
- **Trabajo posterior (09–11/12/2026)**: inventario V23 (DTOs en Shared, repositorio y endpoints en Backend, UI y E2E), migración de catálogo, mesoneros y `listarPedidos` a HTTP, PWA con pantallas de cocina/gerencia, barra de migas y logo cuadrado en la UI, instalador 1-clic con pre-flight/offline y E2E remoto que falla rápido si el cliente incluye MySQL.
- En cada fase actualizar `docs/plan_separacion_backend_frontend.html` con alcance realmente terminado y evidencia de verificación; **no cerrar una fase por tener solo endpoints o compilación**. Volver a ejecutar los gates completos antes de afirmar un cierre.

### Tarea cerrada: E2E «día completo» combinatorio (completada el 15/12/2026)

- **Documento de continuidad**: `docs/continuidad_dia_completo_e2e.html` — leerlo primero al retomar: trae estado exacto, receta de ejecución, trampas del entorno (Xvfb/lock/3307, jars Jackson) y el orden de pasos que falta.
- **Estado**: `./e2e_dia_completo_virtual.sh` → `E2E_OK` (15/12/2026): fases 12–14 cerradas (variantes repetidas con detalle visible, gerente con Libro de Ventas, verificación 16 finalizados / 2 anulados / Bs 8603.40 + Cierre Z). Fixes aplicados: volver al split tras crear el plato, mostrar el snapshot de variantes en Finalizar, restaurar OPCION_B por texto antes del cobro, y ancho preferido honesto del toolbar del historial (scroll horizontal real a 1366px).
- **Jackson**: los jars 2.23.0 de `librerias/` quedaron trackeados y en el classpath Ant (`nbproject/project.properties`, `build.xml -post-jar`, `generar_restaurante_ejecutable.sh`); `run.test.jvmargs=` declarado para que `ant test` forkée bien.

### Reglas de implementación

- **Ruta de datos nueva**: Shared (DTO contrato) → Backend (controlador/servicio/repositorio JDBC) → Swing (`Adaptador*Http`) → Vista. El cliente Swing no debe abrir JDBC ni instanciar DAOs; verificar `unzip -l RestauranteCliente.jar | grep com/mysql` antes de dar por buena una separación. Los E2E remotos se niegan a correr si hay driver en el cliente.
- **Inventario (V23) y esquema**: conservar `controlaStock`, `stockActual` y `stockMinimo` en `PlatosServicio.normalizar` (regresión ya corregida); mantener sincronizados los scripts SQL y el fixture con las columnas/movimientos; validar `CHECKSUM_MIGRACION_V26` (`MigradorEsquemaJdbc`).
- **Rama de trabajo: `main`**: commitear y pushear directamente a `main` (sin ramas feature ni PR). Antes de cambios: `git checkout main && git pull --ff-only origin main`.
- **Secretos fuera de git — regla**: TODO archivo que pueda contener usuarios/contraseñas, HMAC o firmas, volcados de BD con datos reales (respaldos `*.sql`, dumps `pre_migracion_*`, emergencias) o logs con credenciales va a `.gitignore` **aunque sea de pruebas/test en scratch**; nunca commitear secretos reales (el `.env` real nunca se rastrea, solo `.env.example`). Antes de cada commit: `git status --short` + `git ls-files | grep -iE "env|respaldo|log|key|hmac|cred|sql"` para verificar que no se haya rastreado algo sensible; si existe y es sensible, `git rm --cached` y añadir el patrón a `.gitignore` (patrones preferentes bona fide: `**/respaldo_*`, `**/pre_migracion_*`, `**/restaurante_*.sql`, `*.hmac`, `*.pem/`claves). En scripts/tests que generen credenciales temporales: escribir a `/tmp/opencode` o a rutas ya ignoradas.
- **DB prod**: `docker exec restaurante-db-1 mysql -uadmin -padmin restaurante -e "..."` (no hay `mysql` CLI en host). Toda BD efímera se levanta/baja con proyecto Compose **SIEMPRE explícito**: `docker compose -f docker-compose.integration.yml -p <proyecto> up -d` / `down --volumes` — jamás sin `-p`.
- **E2E y preferencia de pruebas por interfaz**: en todos los tests se debe preferir el uso directo de la interfaz gráfica/web (botones, campos, tablas), corriendo en un ambiente virtual (Xvfb `:99`) con teclado y mouse virtuales propios; PROHIBIDO invocar DAO/servicios o tocar BD para preparar/verificar estado en pruebas E2E. Wrapper solo acepta `restaurante_test` en 3307. Bootstrap en BD virgen: `./e2e_bootstrap_virtual.sh` (privilegios mínimos, no ampliar). Impresión en E2E: `ACCION_IMPRESION=IMPRIMIR` con el `lp` falso del runner (nunca `VISOR`: bloquea al Robot).
- **Reinicio desde agente**: jamás mezclar en una llamada `pkill -f "[R]estaurante.jar"` con texto plano `Restaurante.jar` (la bash propia se auto-mata): `pkill` en una llamada, arranque en otra. Arranque con `systemd-run --user --collect --unit=restaurante-app --working-directory=<Restaurante_Ejecutable> --setenv=DISPLAY=:0.0 --setenv=XAUTHORITY=~/.Xauthority java -jar Restaurante.jar`; si la unit está cargada: `systemctl --user stop restaurante-app; sleep 2; systemctl --user reset-failed restaurante-app`. No reiniciar en horario de servicio sin pedirlo.
- **Tests unitarios** usan la BD del `.env`: no correr `ant test` tras sembrar datos limpios, salvo necesario. Para un test único en scratch 3307: `ant test-single(-method) -Dtest.class=… -Dtest.includes=… -Djavac.includes=…` + neutralizar `.env` con `-DDB_URL/-DDB_NAME/-DMYSQL_DATABASE` apuntando a `restaurante_test` y pasar las sysprops como `-Dtest-sys-prop.DB_URL/DB_USER/DB_PASSWORD`.
- **Evidencia** (`bitacora-contexto-produccion.md`): encabezado `snapshot DD/MM/AAAA HH:MM`; formato `comando → archivo de salida → PASS/FLAKY/FAIL` con alcance real demostrado; un PASS parcial no cierra un gate integral. Al cerrar trabajo reciente, añadir snapshot nuevo en vez de citar evidencia antigua.
- **Dinero — política**: 2 decimales de punta a punta (`DECIMAL(*,2)`, setters y `CalculoMonetarioPedido.validarMontoCalculado` rechazan `scale > 2`); aritmética intermedia con más decimales (ESCALA_INTERMEDIA 8, `ROUND(...,2)` por pedido en SQL) y redondeo único HALF_UP al límite de línea/pedido: así `Σ desglose == cabecera`. No subir decimales a la BD para "cuadrar" reportes.
- **Esquema vs clave/valor**: antes de añadir columna (sobre todo en `config`), evaluar resolverlo con `configuracion_sistema` (`ConfigClaves` / `ConfiguracionRepositorio`) y evitar DDL innecesario.
- **Transacciones JDBC**: toda conexión pooled devuelta en `autocommit=false` se revierte como protección y, si hubo escrituras, `close()` registra SEVERE y propaga la excepción: todo flujo propietario debe confirmar o revertir explícitamente.
- **DI por constructor** para dependencias nuevas/modificadas; ensamblaje en el punto de composición (`restaurante.Restaurante`, `com.restaurante.backend.RestauranteBackendMain`); no instanciar DAOs/servicios dentro de vistas. Migración incremental, sin frameworks DI ni refactors masivos sin necesidad.
- **Diseñador Swing**: `src/Vista/Sistema.java` tiene edición manual fuera de `Sistema.form` (scroll lateral, `btnDashboard`, contrastes, barra de migas). No regenerar desde Matisse; si se edita el `.form`, remodelar el `JScrollPane` allí.
- **Scripts Windows** (`.bat`/`.cmd`/`.ps1`/`.vbs`): guardar en **CRLF** (`sed -i 's/\r$//; s/$/\r/' <archivo>`; `.gitattributes` fija `eol=crlf`). `.bat`: sin `chcp 65001`, ASCII puro sin BOM (sin acentos/ñ/¿). `.ps1`: UTF-8 **con BOM** + `[Console]::OutputEncoding = [System.Text.Encoding]::UTF8` al inicio. `.vbs`: ASCII puro sin BOM.
- **Generación de ejecutable y zip de proyecto**: Al generar el ejecutable (`./generar_restaurante_ejecutable.sh`), también se debe generar el archivo `/home/manager/Sync/java_proyects/RETAURANTE2026/Restaurante.zip`. La regla estricta es: primero borrarlo si existe (`rm -f /home/manager/Sync/java_proyects/RETAURANTE2026/Restaurante.zip`) y luego generarlo empaquetando el proyecto sin la carpeta de los tests (`cd .. && zip -r Restaurante.zip Restaurante/ -x "Restaurante/test/*"`).
- **Empaquetado ligero de `RETAURANTE2026.zip`**: Cuando se genere `/home/manager/Sync/java_proyects/RETAURANTE2026.zip`, primero limpiar media/scratch/reportes obsoletos si aplica (`videos/`, `error*.mp4`, `error-1.ogg`, `img.jpeg`, `Pedro-icon.jpeg`, `bounds-real.csv`, `evidencias/`, `respaldos/`, `tickets/`, `graphify-out/`), borrar el zip previo (`rm -f /home/manager/Sync/java_proyects/RETAURANTE2026.zip`) y empaquetar desde `/home/manager/Sync/java_proyects` conservando fuentes, configuraciones, `capip_claves_maestras/` y compilados (`Restaurante_Ejecutable/`, `dist/`, `build/`, `restaurante-*/target/`) pero excluyendo `.git/`, `test/`, `docs/`, `media/`, `Restaurante_Ejecutable.zip` y los `.zip`/`.sha256` del nivel superior (`-x "RETAURANTE2026/*.zip" "RETAURANTE2026/*.zip.sha256" "RETAURANTE2026/Restaurante/Restaurante_Ejecutable.zip" "RETAURANTE2026/Restaurante/.git/*" "RETAURANTE2026/Restaurante/.git" "RETAURANTE2026/Restaurante/test/*" "RETAURANTE2026/Restaurante/docs/*" "RETAURANTE2026/Restaurante/media/*" "RETAURANTE2026/Restaurante/media"`).
- **Documentación y reportes en formato HTML**: Toda la documentación generada para el proyecto (reportes, informes, estadísticas, manuales, README, etc.) deberá estar en formato `.html`, aprovechando los beneficios de visualización adicionales de HTML respecto a Markdown (estilos CSS modernos y pulidos, tablas estilizadas, componentes interactivos o dinámicos, gráficos visuales, tipografía optimizada, badges y mejor responsividad/navegación).
- **Skills quirúrgicas instaladas (`~/.gemini/skills/`)**:
  - `verification-before-completion`: evidencia obligatoria antes de dar tareas por resueltas (ejecutar comando completo, comprobar código de salida y 0 fallos).
  - `systematic-debugging`: diagnóstico de causa raíz en 4 fases; prohibido el "shotgun debugging" o parches a ciegas.
  - `test-driven-development`: ciclo red-green-refactor obligatorio para lógica contable, financiera y de autorización.
  - `java-concurrency-edt-audit`: auditoría de hilos en Swing + Java 21; prohibido bloquear el EDT con E/S o JDBC, derivar a `SwingUtilities.invokeLater()`.
  - `crossplatform-scripts-guard`: salvaguarda de codificación, BOM y CRLF/LF en instaladores y scripts multiplataforma.
  - **Skills locales del proyecto (`.agents/skills/` y `.claude/skills`)**: usa `brainstorming` antes de diseñar features, `ub-mode` + `test-driven-development` en lógica contable/fiscal nueva (sin refactors masivos en Swing legacy), `java-concurrency-edt-audit` al tocar UI Swing, `systematic-debugging` ante fallos, `caveman` para respuestas concisas y `verification-before-completion` siempre antes de cerrar.
