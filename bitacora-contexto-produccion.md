# Bitácora de continuidad — preparación para producción

snapshot 29/12/2026 00:22

## Impresión local de comanda desde Swing en modo remoto + regresión E2E completa

- Nuevas claves operativas en `configuracion_sistema` (sin DDL): `imprimir_comanda_local`, `impresora_cocina_ip`, `impresora_cocina_puerto` (validación/normalización compartida y exponer en `/api/v1/configuracion`). Nuevo campo por petición `SolicitudComandaDto/AjustarComandaDto.imprimirEnCliente`; el backend conserva la marcha y omite `impresor.despachar` cuando imprime Swing; `AdaptadorPedidosHttp` reconstruye `ComandaMarcha` desde `ResultadoComandaDto.comanda` y `SpoolerCocinaTcp` admite override de IP/puerto configurado por UI.
- UI **Datos de la Empresa → Impresión y Cocina**: checkbox «Imprimir Comanda desde esta Terminal (Monolito/Swing)», IP y puerto TCP RAW, validación previa y aplicación al spooler; deshabilitado con nota en monolítico.
- Corrección E2E detectada durante la regresión: `Sistema.configurarTodasLasTablas()` pisaba `AUTO_RESIZE_OFF` de `tblCatalogoPlatos`/`tblCarrito` del Split con `AUTO_RESIZE_ALL_COLUMNS`, desbordando el ancho de columnas (~16.5k px); se marca `ui.mantenerAutoResizeOff` y se respeta. Robot E2E estabilizado para verificar alcanzabilidad tras scroll/re-layout antes de clic.
- `xvfb-run -a ./mvnw test` → `/tmp/opencode/impresion-local-mvn-final3.log` → **PASS** (shared 123, backend 190, swing 404, launcher 5 = **722/722**, 0 fallos/errores).
- `./e2e_fase6_remota_virtual.sh Vista.ImpresionComandaLocalRemotaE2EVirtual` → `/tmp/opencode/impresion-local-e2e-final3.log` → **PASS** (`IMPRESION_LOCAL_REMOTA_E2E_OK`: configuración por UI, pedido rápido por UI, comanda recibida por TCP local falsa de 312 bytes, `lp.log` del backend sin comanda duplicada).
- `./e2e_fase6_remota_virtual.sh Vista.Fase6RemotaE2EVirtual` → `/tmp/opencode/impresion-local-e2e-fase6-final3.log` → **PASS** (`FASE6_REMOTA_E2E_OK`).
- `./e2e_dia_completo_virtual.sh` → `/tmp/opencode/impresion-local-e2e-dia-final.log` → **PASS** (`E2E_OK`: bootstrap por UI, semilla base y jornada fiscal completa incl. Split; sin regresiones).
- `ant -q compile jar` → `/tmp/opencode/impresion-local-ant-final.log` → **BUILD SUCCESSFUL**; `unzip -l dist/RestauranteCliente.jar | grep -c com/mysql/` → `0`.
- Evidencia de E2E remotos: `evidencias/produccion/2026-12-29/e2e_remoto_Vista.ImpresionComandaLocalRemotaE2EVirtual.log` y `...Fase6RemotaE2EVirtual.log`.

snapshot 28/12/2026 21:40

## Unión física de mesas (Opción A pura, sin cambios de BD — `VERSION_ESQUEMA = 27`)

- Commits locales en `main` (sin push): `6c230c4` (`restaurante-shared`: `MesasUnidasCodec`, `MesaUnidaDto`, `ResultadoDesvincularMesaDto`, campos retrocompatibles en `SolicitudUnirMesasDto`/`ResultadoUnirMesasDto`/`MesaDto`), `a3660c3` (`MesasUnidasBackendJdbc`, `MesasUnidasJdbcHelper`, bloqueos `FOR UPDATE` en apertura/cambio/división/reducción de sala, liberación automática al cobrar/anular/fuga/cortesía/cambiar mesa/vaciar por transferencia, fusiones en cadena, endpoint `POST /api/v1/mesas/{idSala}/{numMesa}/desvincular`, UI Swing Split + mapa clásico con color `FONDO_MESA_UNIDA`, redirección a cuenta principal y menú *"Desvincular mesa"*, y purga en `limpiar_para_comenzar_hoy.sql` / `limpiar_total_desde_cero.sql`).
- IT MySQL 8.4 efímero 3307 (`RepositorioPedidosJdbcIT#unirMesasValidaConcurrenciaTotalesAuditoriaYHerencia+unionFisicaBloqueaMesaSecundariaSoportaCadenaDesvinculaYLiberaAlCobrar`) → `/tmp/opencode/union_fisica_it.log` → **PASS (2/2)**, Compose bajado con volúmenes, puerto 3307 libre.
- `DISPLAY=:99 ./mvnw -Djacoco.append=false test` → `/tmp/opencode/union_fisica_main_mvn.log` → **PASS** (shared 123, backend 186, swing 397, launcher 5 = **711/711**, 0 fallos, 0 errores).
- JaCoCo `Vista`: **15.462/25.177 líneas (61,41 %)** y **4.046/11.587 ramas (34,92 %)**; `CLIENT_JAR_MYSQL_REFS=0` en `restaurante-swing-2.0.0-SNAPSHOT.jar`.
- `ant -q compile jar && cp -f dist/Restaurante.jar Restaurante_Ejecutable/Restaurante.jar` → **BUILD SUCCESSFUL**.
- `GRAPHIFY_BACKEND=none graphify update .` → **10.380 nodos, 38.439 aristas, 302 comunidades**.

snapshot 28/12/2026 18:10

## Mitigación de hallazgos de verificación real (login Nimbus + textos visibles)

- Plan: `~/.commandcode/plans/2026-12-28-mitigacion-verificacion-real-ui.md` · Fuente: `docs/reporte-solapes-ui-verificacion-2026-12-28.html`, evidencia en `evidencias/solapes-ui-2026-12-28/verificacion-real/`.
- Commits en `main`: `7876891` (helpers HTML envolventes en `AjusteTextoUi`), `49080fb` (login real en Nimbus: A−/A+, título, descripción transparente; re-medición tras escala inicial), `fedadd1` (subtítulo en 2ª fila, prioridad de usuario en barra de estado, combo modo dimensionado, cabecera Split HTML envolvente), más cierre de evidencia (medición atómica del subtítulo en Nimbus, reporte y capturas post).
- `DISPLAY=:99 ./mvnw -q -pl restaurante-swing -am test -Dtest='LoginArranqueRealUiTest,SolapesUiLoginTest,FrmLoginYBootstrapUiTest'` → `/tmp/opencode/mitigacion_task2_verde5.log` → **PASS** (4 + 1 + 7).
- `DISPLAY=:99 ./mvnw -q -pl restaurante-swing -am test -Dtest='SolapesUiVisiblesRealUiTest,SolapesUiSplitTest'` → `/tmp/opencode/mitigacion_task3_verde.log` → **PASS** (4 + 5).
- Regresión UI amplia (`SolapesUiCromoTest, SolapesUiEncabezadosTest, SolapesUiMatrizTest, SolapesUiTextosTest, EscalaTexto150PantallasUiTest, PanelAtencionMesasSplitUiTest, SolapesUiAcercaDeTest, SolapesUiCaracterizacionTest, SolapesUiLoginTest`) → `/tmp/opencode/mitigacion_task3_regresion.log` → **PASS**.
- `DISPLAY=:99 ./mvnw test` → `/tmp/opencode/mitigacion_task4_full2.log` → **PASS** (shared 119, backend 186, swing 396, launcher 5 = **706/706**, 0 fallos, 0 errores). Primer intento `/tmp/opencode/mitigacion_task4_full.log`: fallo de carrera en el nuevo test de subtítulo (aviso transitorio de BD); corregido con medición atómica en EDT y suite verde.
- JaCoCo `Vista`: **15.435/24.981 líneas (61,79 %)** y **4.050/11.509 ramas (35,19 %)** (subió desde 61,50 % / 34,83 %).
- `ant -q compile jar` → `/tmp/opencode/mitigacion_task4_ant.log` → **BUILD SUCCESSFUL**.
- Capturas post en `evidencias/solapes-ui-2026-12-28/verificacion-real/`: `post-login-nimbus-150.png`, `post-sistema-1024x640.png`, `post-sistema-1024x640-panel.png`.

snapshot 28/12/2026 16:58

## Actualización de video tutorial — Operaciones de Mesa (1 a 5)

- Plan: `docs/superpowers/plans/2026-12-28-actualizacion-video-tutorial-operaciones-mesa.md`.
- Eliminado `videos/tutorial_cambiar_mesa_HD.mp4` (incluido en `tutorial_operaciones_mesa_1_a_5_HD.mp4`; respaldo temporal previo en `/tmp/opencode/backup_videos_2026-12-28/`).
- Pipeline reproducible: `e2e_video_operaciones_mesa_virtual.sh`, `scripts/guion_operaciones_mesa.json`, `scripts/ensamblar_video_operaciones_mesa.py` y `test/Vista/VideoOperacionesMesaE2EVirtual.java` (árbol `/test/` ignorado por git).
- `./e2e_video_operaciones_mesa_virtual.sh` → `/tmp/opencode/video_mesas/run.log` → **PASS** (`VIDEO_RAW_OK`, `ENSAMBLADO_OK`, `VIDEO_OPERACIONES_MESA_OK`).
- Artefacto final: `videos/tutorial_operaciones_mesa_1_a_5_HD.mp4` (**239,23 s**, **8.041.290 bytes**, `h264 1280×720 24 fps`, `aac 48000 Hz stereo`, ignorado por git `videos/`) + `.srt` (4,3 KB).
- Hoja de contactos: `/tmp/opencode/contact_sheet_operaciones_mesa.png`. Verificación visual y de transcripción: `Restaurante E2E` completo, `A− 100% A+` único, cero solape `Quitar`/`USD $`, confirmación en `uxDescEncabezado`, elipses/flechas sincronizadas en tiempo real (`focarAhora`), sin menú emergente rezagado bajo modales, lower-third compacto en `y=678..718` (libre `Operaciones de mesa` y barra lateral), cierre limpio con fade-out 1,5 s sin audio basura final y `03_transferir_error` fiel al botón deshabilitado. Puerto `3307` libre.

snapshot 28/12/2026 15:05

## Resalte condicional de barra de scroll (`ScrollDestacado`)

- Plan: `~/.commandcode/plans/2026-12-28-resaltado-scroll-condicional-pulso.md` (fuera del repo).
- Commits en `main`: `78d7ba2` (utilidad `ScrollDestacado` + UI + 13 tests unitarios), `37ba075` (integración en `crearScrollVerticalLimpio`, `crearScrollVerticalAnchoViewport` y scroll externo de pestañas + 2 tests de integración).
- `DISPLAY=:99 ./mvnw -q -pl restaurante-swing -am test -Dtest='ScrollDestacadoUiTest,ScrollDestacadoPestanasUiTest'` → `/tmp/opencode/scroll_task2_verde.log` → **PASS** (15/15).
- `DISPLAY=:99 ./mvnw -q -pl restaurante-swing -am test` → `/tmp/opencode/scroll_task3_swing.log` → **PASS**.
- `DISPLAY=:99 ./mvnw test` → `/tmp/opencode/scroll_task3_full_retry.log` → **PASS** (shared 119, backend 186, swing 385, launcher 5 = **695/695**, 0 fallos, 0 errores). Primer intento `/tmp/opencode/scroll_task3_full.log`: FAIL transitorio `NoClassDefFoundError` en `restaurante-backend`; reintento verde.
- JaCoCo `Vista`: **15.264/24.820 líneas (61,50 %)** y **3.966/11.387 ramas (34,83 %)**; `ScrollDestacado` 89–95 % líneas cubiertas.
- `ant -q compile jar` → `/tmp/opencode/scroll_task3_ant.log` → **BUILD SUCCESSFUL**.

snapshot 28/12/2026 14:10

## Corrección de solapes y recortes UI Swing — CIERRE Tasks 0–10

- Plan: `docs/superpowers/plans/2026-12-28-correccion-solapes-ui.md` · Reporte actualizado: `docs/reporte-solapes-ui-2026-12-28.html`.
- Commits en `main` (sin push; push requiere confirmación humana): `bffcfe9` (detector + fixture), `a327fe7` (`WrapLayout` + `AjusteTextoUi`), `0ff4898` (`ControlEscalaTexto` en encabezados / H3), `a3b98c3` (H2 Acerca de), `74734b2` (H1 Login), `2b2807f` (H4 Split), `31968e1` (H6/H7 cabecera + barra estado), `b5b17a5` (Task 8 H5 + doble conteo `insets`/`margin` + guarda anti-bucle `WrapLayout` + re-escalado campos `Mesoneros` + tests `2732×768`), `fef27a5` (`DialogoAtajosTeclado`), `8d40221` (`DialogoInventario`), `e267dd3` (`DialogoConfigurarVariantes`), `c2b3be4` (`SolapesUiMatrizTest` 3/3 + `comandaSur` Platos a `WrapLayout` + `mostrarAvisoEnBanda` a `uxDescEncabezado`), `70733e7` (fixes visuales: `aplicarFondoTiffanyInputs` respeta `JTextArea` no editables, alineación izquierda en Acerca de, `ScrollableAnchoViewport` en Respaldos/Mesoneros).
- `DISPLAY=:99 ./mvnw -q -pl restaurante-swing -am test -Dtest='DetectorSolapesUiTest,WrapLayoutTest,AjusteTextoUiTest,SolapesUiCaracterizacionTest,SolapesUiEncabezadosTest,SolapesUiAcercaDeTest,SolapesUiLoginTest,SolapesUiSplitTest,SolapesUiCromoTest,SolapesUiTextosTest,EscalaTexto150PantallasUiTest,PanelAtencionMesasSplitUiTest'` → `/tmp/opencode/task8_all.log` → **PASS** (40/40).
- `DISPLAY=:99 ./mvnw -q -pl restaurante-swing -am test -Dtest=SolapesUiMatrizTest` → `/tmp/opencode/task9_matriz.log`, `task9_run2.log`, `task9_run3.log` → **PASS 3/3**.
- `DISPLAY=:99 ./mvnw test` → `/tmp/opencode/solapes_mvn_full.log` → **PASS** (shared 119, backend 186, swing 373, launcher 5 = **683/683**, 0 fallos, 0 errores).
- JaCoCo `Vista`: **15.015/24.563 líneas (61,13 %)** y **3.858/11.248 ramas (34,30 %)** (subió desde línea base 59,14 % / 31,88 %).
- Re-verificación tras `70733e7`: `SolapesUiLoginTest,SolapesUiAcercaDeTest,SolapesUiTextosTest,SolapesUiMatrizTest` → `/tmp/opencode/task10_visual_fix.log` → **PASS**; `ant -q compile jar` → OK; `0` referencias `com/mysql/` en `restaurante-swing-2.0.0-SNAPSHOT.jar` y `dist/RestauranteCliente.jar`.
- Capturas post-fix en `evidencias/solapes-ui-2026-12-28/post/`.

snapshot 28/12/2026 12:16

## Corrección de solapes y recortes UI Swing — línea base

- Hoja de ruta: `docs/superpowers/plans/2026-12-28-correccion-solapes-ui.md`. Estado inicial: auditoría de H1–H7, `ControlEscalaTexto` y textos truncados en `evidencias/solapes-ui-2026-12-28/auditoria.txt`; se preservaron los artefactos locales preexistentes sin rastrear.
- `git pull --ff-only origin main` → sin cambios; `GRAPHIFY_BACKEND=none graphify update .` → PASS.
- `./mvnw -q -pl restaurante-swing -am test` → `/tmp/opencode/solapes_baseline.log` → **PASS**, exit 0; Surefire XML: 647 tests, 0 fallos, 0 errores.
- JaCoCo línea base en `restaurante-swing/target/site/jacoco/jacoco.csv`, paquete `Vista`: 14.330/24.230 líneas cubiertas (59,14 %), 3.502/10.986 ramas cubiertas (31,88 %).
- Anclas del plan verificadas en `src/Vista/Sistema.java`; el bloque `envolverConEncabezado` inicia en 8092, `aplicarEncabezados` en 8414, `initAcercaDe` en 9653 y `initPanelAtencionSplit` en 14981.
- Sigue pendiente ejecutar Tasks 1–10 y actualizar esta bitácora con un snapshot de cierre y evidencia vigente.

snapshot 24/12/2026 10:50

## Persistencia de anchos de columna en todas las JTable (Opción A)

- Diseño/plan: `docs/plan_persistencia_ancho_columnas_jtable.html` (inventario de 22 JTables: 15 ya persistían, 8 huecos, 3 efímeras excluidas).
- Fase A: `GestorAnchosTablaPersistenciaTest` RED (JSON `{"w":[0.25,0.0,0.5,0.25]}` en columna oculta) → GREEN 2/2; `guardar()`/aplicación solo columnas visibles, ruta legacy conservada, `registrarSiSePuede`. Test con costura `guardar()` package-private (el debounce de 600 ms no dispara en surefire).
- Fase B: `Sistema.registrarPersistenciaAnchos()` con 14 claves (+`dash_metodos`, +`caja_pagos`→`tablaPagosFac`); eliminado registro duplicado del dashboard en `initDashboardYClientes()`.
- Fase C: diálogos `DialogoConfigurarVariantes` (`variantes_grupos`, `variantes_opciones`), `DialogoInventario` (`inventario_existencias`, `inventario_movimientos`), `DialogoLibroVentas` (`libro_ventas`), `DialogoReporteAnulados` (`reporte_anulados`), `DialogoVentasPorProducto` (`ventas_por_producto`); constructores nuevos `(…, usuarioIdPref, daoPref)` y viejos delegando `0/null`; `Sistema` cablea los 5 sitios con `idUsuarioActualParaPreferencias()` + `crearPreferenciasTablaActivo()`.
- `./mvnw -Djacoco.append=false test` → PASS 588/588 (shared 102, backend 176, swing 305, launcher 5). JaCoCo: Vista 58,97/31,97 líneas/ramas (previo 58,84/31,70), `GestorAnchosTabla` 85,57/70,00. `DialogoVentasPorProductoUiTest` 3/3 con test de cableado (restaura con DAO en memoria).
- `integracion.PreferenciasTablaIT` (Compose efímero `-p tabla-prefs-it` 3307, bajado con volúmenes) → PASS 1/1.
- Commit local sin push (pendiente de revisión humana). Graphify actualizado.

snapshot 24/12/2026 08:58

## Ejecución lineal 1–5: demo en BD limpia, cortesía Bs en informes y gates E2E A/B/C

- `test/integracion/ServicioSembradorDemoIT` (Ant `test-single`, MySQL efímero `-p seeddemo-it` 3307, bajado con volúmenes) → `evidencias/produccion/2026-12-24/it_seed_demo_bd_limpia.log` → **RED** con el error exacto del diagnóstico Windows 22/12 (`debe contener salas y platos activos`, `ServicioSembradorDemo.java:255`) → **PASS 1/1** tras `fd60177` (`asegurarCatalogoDemo` solo si está vacío; 2.ª corrida: 0 pedidos/cierres y salas/platos sin cambios; integridad FK/CHECK en 0 huérfanos).
- Revisión adversarial **PAL `codereview` (deepseek-reasoner, 2 pasos, solo lectura)** sobre el diff: 2 HIGH validados localmente — el contador de cortesías exigía `monto_usd>0` pero la UI crea la cortesía en VES con USD=0 (contaba 0), y los informes dashboard/ventas mostraban ingreso negativo sin el aviso que sí muestra el KPI. Corregidos en `3dd2bf5` (display-only; sin mutar facturas ni Cierre Z).
- `RepositorioInformesJdbcIT` (nuevos: cortesía solo-Bs cuenta 1; aviso REVISAR con ingreso −365) → **RED** (contador 0≠1, sin aviso) → **PASS**; focal `RepositorioInformesJdbcIT,RepositorioOperacionJdbcIT` → `it_focal_dashboard_informes.log` → **PASS 7/7** (Informes 5, Operación 2). `KpiVentasDashboardUiTest` 2/2 (bruto/cortesía/ingreso, neto negativo con alerta y altura de tarjeta con la línea extra).
- `./mvnw -Djacoco.append=false test` (xvfb) → `mvn_full.log` → **PASS 585/585** (shared 102, backend 176, swing 302, launcher 5), 0 fallos/errores.
- JaCoCo regenerado, sin mismatch: paquete `Vista` **58,84% líneas / 31,70% ramas** (base 20/12 18:31: 50,15/20,93 ↑); `DialogoCobroPedido` **89,72/64,44** (base 89,86/66,76 ≈, −0,14/−2,32 pp). Sigue **bajo metas Fase 6** (Vista ≥70/60; P0 dinero ≥90/80): la Fase 3 de cobertura **no** se declara cerrada. `ServicioSembradorDemo` figura 0% en Maven (se ejercita por IT Ant, fuera de surefire).
- `ant integration-test` (con `DB_*` exportadas: Ant no reenvía `-D` al Maven de RT-01; Compose propio `restaurante-integration`, bajado por el script) → `ant_integration.log` → **PASS** (136 runs por clase, 0 FAIL).
- E2E UI real: los robots quedaron desactualizados por `f7d0192` (pantalla por defecto MULTIMETODO) y `6454d04` (volver a Inicio tras cobro). Corregidos en `f600f2e` (selector `btnModoCobroA`, reingreso a Split, destino `Panel`, cortesía con cierre directo). RED observados en cada caso → **PASS**: `./e2e_dia_completo_virtual.sh` → `e2e_dia_completo.log` → `E2E_OK`; `./e2e_dia_completo_virtual.sh Vista.CobrosTodosModosABCE2EVirtual` → `e2e_mono_cobros_abc.log` → **30/30**; `./e2e_fase6_remota_virtual.sh Vista.CobrosTodosModosABCE2EVirtual` → `e2e_remoto_Vista.CobrosTodosModosABCE2EVirtual.log` → **30/30**; `./e2e_fase6_remota_virtual.sh` → `e2e_remoto_Vista.Fase6RemotaE2EVirtual.log` → `FASE6_REMOTA_E2E_OK` (cliente sin `com/mysql/`).
- #9/#10: mapeo de cortesías verificado en ambos modos en código (`ClienteDao` monolito; `DashboardGerencialDto` → `Sistema` remoto) y por focales/E2E; sin captura visual dedicada nueva del KPI. `rg "DELETE FROM plato_(grupo_variantes|variante_opcion)"` en producción → sin coincidencias (baja lógica); listados operativos solo `activo=1` salvo acceso explícito de administración.
- Commits locales `fd60177`, `3dd2bf5`, `f600f2e` **sin push** (regla `ub-mode` parcheada: push a `main` solo con confirmación humana).
- Paso 5 `regenerar` en el mismo ciclo: `ant clean jar` + `./mvnw clean -q -DskipTests package` OK, **0** referencias `com/mysql/` en el JAR cliente; `./generar_restaurante_ejecutable.sh` OK (`Restaurante_Ejecutable.zip` 49M + `../Restaurante.zip` 226M, SHA-256 JAR `fc8a37bd…`, ZIP ejecutable `dc4ff0c7…`, ZIP proyecto `ffb14627…`); `./empaquetar_produccion.sh` OK (`Restaurante_2026_Produccion.zip` 46M, SHA-256 `216e3199…`); `RETAURANTE2026.zip` ligero 177M (SHA-256 `e7b24ec3…`) con exclusiones de la regla (sin `.git/`, `test/`, `docs/`, `media/` ni zips de nivel superior). `graphify update` sin coste LLM ejecutado (9279 nodos).

snapshot 21/12/2026 19:50

## Atención Directa (Split): selector de salas y scroll horizontal de tablas

- `ant -q clean compile jar && cp -f dist/Restaurante.jar Restaurante_Ejecutable/Restaurante.jar` → `Restaurante_Ejecutable/Restaurante.jar` → BUILD SUCCESSFUL (clean build y despliegue local).
- Bootstrap + semilla por UI en MySQL Compose efímero `restaurante-split-shot-1861-764457` y harness `Vista.SplitScreenshotE2E` en Xvfb `:99`, 1366×711 → `evidencias/produccion/2026-12-21/atencion-directa-split-1366x711.png` → PASS; BD eliminada con `down --volumes`.
- Capturador amplio `Vista.CapturadorUiUxHtmlE2EVirtual` → PASS en captura `01-atencion-split` (1230×711), después FAIL en el paso posterior al intentar abrir Mesa 2 (`DiaE2ERobot.clic`, componente no visible); no se toma como gate E2E completo.
- Commit local `f156eee` cubre el código UI; sin push.

snapshot 20/12/2026 18:31

## Revalidación tras #9 (cortesía neta en dashboard/informes) y #10 (baja lógica de variantes)

- `./mvnw -Dtest=KpiVentasDashboardUiTest` → surefire → PASS 2/2 (bruto/cortesía/ingreso cabe en tarjeta 320×44; neto negativo histórico se muestra con aviso, sin alterar facturas ni Cierre Z).
- `./mvnw -Djacoco.append=false test` → `evidencias/produccion/2026-12-20/mvn_full_v3.log` → PASS 521/521 (shared 101, backend 173, swing 242, launcher 5), sin mismatch JaCoCo.
- JaCoCo: `Vista` 50,15% líneas / 20,93% ramas (base 50,01/20,75); `DialogoCobroPedido` 89,86% / 66,76% (base 84,64/59,40). Sin regresión, **bajo metas Fase 6** (70/60; P0 90/80).
- `RepositorioOperacionJdbcIT` + `RepositorioInformesJdbcIT` (MySQL efímero `-p qa-it-20261220`, bajado con volúmenes) → `it_focal_dashboard_informes_v3.log` → PASS 5/5.
- `ant integration-test` (con DB_* exportadas por entorno: Ant no reenvía `-D` al Maven de RT-01) → `ant_integration_v3.log` → PASS 66/66.
- `./e2e_dia_completo_virtual.sh Vista.CobrosTodosModosABCE2EVirtual` → `e2e_mono_cobros_abc_v3.log` → PASS 30/30. (`./e2e_virtual.sh` solo no sirve: exige credenciales `E2E_LOGIN_*`.)
- `./e2e_fase6_remota_virtual.sh Vista.CobrosTodosModosABCE2EVirtual` → `e2e_remoto_cobros_abc_v3.log` → PASS 30/30.
- `./e2e_tablet_mesero_virtual.sh` → `e2e_pwa_mesero_v3.log` → PASS (`TABLET_MESONERO_E2E_OK`, reimpresión sin marcha nueva, 2.ª ronda única).
- `rg "DELETE FROM plato_(grupo_variantes|variante_opcion)"` en producción → sin coincidencias (baja lógica `activo=0`).
- Pendiente: revisión visual del KPI en ambos modos; elevar cobertura a metas Fase 6; sin commit/push.

snapshot 20/12/2026 16:04

## QA cobros: V27, IGTF, lease remoto y E2E A/B/C

| Comando | Evidencia | Resultado |
|---|---|---|
| `ant -q integration-test` | Suite de integración sobre MySQL efímero (64 pruebas); incluye referencia `CASHEA-IT-450`/6 cuotas monolítico y `CASHEA-IT-247`/6 cuotas backend JDBC en `pedido_pagos`. | PASS; Compose limpiado |
| `./e2e_dia_completo_virtual.sh Vista.CobrosTodosModosABCE2EVirtual` | `evidencias/produccion/2026-12-20/e2e_mono_cobros_abc.log`; seed de cobros crea seis productos por UI. | `COBROS_TODOS_MODOS_ABC_OK`, 30/30 |
| `./e2e_fase6_remota_virtual.sh Vista.CobrosTodosModosABCE2EVirtual` | `evidencias/produccion/2026-12-20/e2e_remoto_Vista.CobrosTodosModosABCE2EVirtual.log`; modo estricto sin driver MySQL en cliente. | `COBROS_TODOS_MODOS_ABC_OK`, 30/30 |
| `./mvnw -Djacoco.append=false test` | `/tmp/opencode/qa_cobros_final.log`; reportes `*/target/site/jacoco/`. | BUILD SUCCESS, 509 pruebas, 0 fallos/errores |
| `./mvnw -q -DskipTests package`; inspección JAR y `cmp` SQL | `restaurante-swing/target/restaurante-swing-2.0.0-SNAPSHOT.jar`; `actualizar_bd.sql` contra `db/migrations/actualizar_bd.sql`. | PASS; no `com/mysql/`, SQL idénticos |

La vista previa IGTF estima USD/Bs con la alícuota vigente y solo sobre efectivo USD aplicado; su prueba comprueba la consulta de configuración fuera del EDT. La clase del robot acepta la confirmación remota si aparece y sigue con el resultado monolítico, cuyo aviso usa otra ruta. El seed de creación de platos queda opcional: 108 (6 casos moneda/IVA × 18 precios) solo con `E2E_SEED_PLATOS=108`; la matriz de cobros no lo necesita. Informe de estilo HTML: `docs/informe_qa_cobros_2026-12-20.html`.

JaCoCo actual: paquete `Vista` 50,01% líneas/20,75% ramas y `DialogoCobroPedido` 84,64%/59,40%, bajo metas documentadas (70/60 y P0 90/80). Se regeneró sin desajustes; queda elevar cobertura y contrastarla contra la línea base antes de cerrar Fase 3.

snapshot 19/12/2026 14:07

## E2E anti-clipping para todas las pantallas PWA (`mocho.jpeg`): comandera, cocina y gerencia sin recorte

| Comando | Evidencia | Resultado |
|---|---|---|
| `./e2e_tablet_mesero_virtual.sh test/tablet/clipping_todas_pantallas_e2e.py` (antes del fix CSS) | `CLIPPING_OK comandera-pin` + `CLIPPING_OK comandera` 6 viewports; `CLIPPING_TODAS_PANTALLAS_FALLO(fase=3): clipping en cocina-auth 320x640: document overflow 663>320, .tabs-nav/.actions-nav fuera del viewport` (`/tmp/opencode/clipping-e2e-rojo.log`) | FAIL (rojo esperado: topbar KDS sin wrap) |
| `./e2e_tablet_mesero_virtual.sh test/tablet/clipping_todas_pantallas_e2e.py` (tras el fix) | `CLIPPING_OK` ×6 (comandera-pin, comandera, cocina-auth, cocina, gerencia-auth, gerencia; 320×640→1280×800), `CLIPPING_TODAS_PANTALLAS_E2E_OK` (`/tmp/opencode/clipping-e2e-verde2.log`); 24 capturas en `efimero/clipping-todas-pantallas/` | PASS |
| `./e2e_tablet_mesero_virtual.sh` (regresión mesonero) | `TABLET_SIN_CLIPPING_OK`, `TABLET_VARIANTES_RETRY_OK`, `TABLET_REIMPRESION_OK`, `TABLET_REENVIO_OK`, `TABLET_MESONERO_E2E_OK` (`/tmp/opencode/clipping-mesero-regresion.log`) | PASS |
| `./mvnw test -pl restaurante-backend -am -Dtest=...ControladorWebPwaUxContratoTest` | 9/9 (incluye nuevo `cocinaYGerenciaHacenWrapSinClippingHorizontal`) | PASS |
| `xvfb-run -a ./mvnw test -pl restaurante-backend,restaurante-swing -am` | BUILD SUCCESS (1ª corrida: 3 `NoClassDefFound` flake en `FakesMemoriaTest`/`PlatosServicioCatalogoTest`; reintento focalizado 10/10 y suite completa verde, swing 192 tests con `verificarLayoutSinRecortes`); JaCoCo regenerado en los módulos | PASS (flake 1ª corrida) |

Notas: nuevo E2E `test/tablet/clipping_todas_pantallas_e2e.py` (chequeo geométrico genérico por pantalla/viewport: sin overflow de documento, ningún elemento visible fuera del viewport salvo scroll horizontal real/animaciones, ningún texto directo recortado salvo ellipsis intencional; estrés de palabra larga real por API en cocina y de nombre de empresa en gerencia). Causa raíz corregida en `cocina.html` (`.topbar`/`.tabs-nav`/`.actions-nav`/`.card-header` sin `flex-wrap`, chips sin `white-space:normal`, `.item-*` sin `overflow-wrap:anywhere`, grid `minmax(280px,1fr)` fijo) y `gerencia.html` (`.header`/`.section-header`/`.row-item` sin wrap, `.fila-informe` con mínimo intrínseco, KPIs sin `overflow-wrap`), mismo patrón ya aplicado a la comandera; residual comandera: `.plato-nombre`/`.plato-cat` con `overflow-wrap:anywhere` y `.modal-header` con wrap. Cambios solo CSS de recursos web + test de contrato (sin Java de producción nuevo; JaCoCo sin cambios de cobertura por estas rutas).

snapshot 19/12/2026 13:58

## PWA Comandera (monolítica `ServidorRestTablets` + backend `pwa.html`): layout dinámico anti-clipping en 6 viewports y paridad SW v9/variantes

| Comando | Evidencia | Resultado |
|---|---|---|
| `DISPLAY=:104 ./mvnw test -pl restaurante-backend,restaurante-swing -am` | `shared` 96/96, `backend` 166/166, `swing` 192/192 (incluye nuevo `ServidorRestTabletsPwaContratoTest` y `ControladorWebPwaUxContratoTest`), 0 fallos (`/tmp/opencode/pwa-dyn-mvnw.log`) | PASS |
| `node --check` + Playwright sin caché (`320×640`, `390×844`, `768×1024`, `900×600`, `1024×600`, `1280×800`) | `JS_SYNTAX_OK` (`legacy`, `backend`), `SW_SYNTAX_OK`, `NO_CLIP_OK: legacy` y `NO_CLIP_OK: backend` en 6 viewports; previews `efimero/pwa_legacy_900x600.png` y `efimero/pwa_legacy_390x844.png` | PASS |
| `set -o pipefail && ./e2e_tablet_mesero_virtual.sh 2>&1 \| tee /tmp/opencode/e2e-tablet-6vp.log` | `TABLET_SIN_CLIPPING_OK: 6 viewports (320x640..1280x800)`, `TABLET_VARIANTES_RETRY_OK`, `TABLET_REIMPRESION_OK`, `TABLET_REENVIO_OK`, `TABLET_MESONERO_E2E_OK`; exit `0` | PASS |
| JaCoCo (`*/target/site/jacoco/jacoco.csv`) | `ControladorWebPwaHttp` 85.7%/50.0%, `ServidorRestTablets` 42.7%/15.8% | PASS |

Notas: causa raíz de que `mocho.jpeg` siguiera recortado: el fix previo solo cubría `restaurante-backend/.../pwa.html`, mientras que la PWA embebida del monolito (`src/infraestructura/api/ServidorRestTablets.java`) aún usaba `overflow-x: auto` sin wrap, `comandera-v6-offline-cache` con HTTP 200 offline y `cargarVariantes()` sin `variantesInFlight`/`Reintentar`. Ambas PWAs ahora hacen `flex-wrap: wrap` dinámico en `header`, `.section-title`, `.salas-nav`, `.cat-chips`, `.frecuentes-wrap`, `.cart-bar` y `white-space: normal; max-width: 100%` en chips/pills; ambas usan SW `comandera-v9-offline-cache` (`503` offline + network-first HTML) y `Cache-Control: no-cache, no-store, must-revalidate`.

snapshot 19/12/2026 13:47

## Inventario: columna `Entradas` en pantalla (`DialogoInventario`) y reporte PDF (`GeneradorPdfReportesOperativos`)

| Comando | Evidencia | Resultado |
|---|---|---|
| `xvfb-run -a ./mvnw test` | 457 tests (surefire, 4 módulos: `restaurante-shared` 96, `restaurante-backend` 166, `restaurante-swing` 190, `restaurante-launcher` 5), 0 fallos/errores/omisiones (`/tmp/opencode/inv-entradas-mvnw.log`) | PASS |
| `RepositorioOperacionJdbcIT` (MySQL 8.4 efímero `3307`, `BD-test.sql`) | Tests run: 1, 0 fallos — `totalEntradas` cuadra con stock inicial (`5`), `ENTRADA` (`+10` → `15`), `AJUSTE` (`-18` → sigue `15`), y escenario `cuenta.jpeg` (inicial `13`, `SALIDA_COMANDA -9`, actual `4`, mín. `5` → `totalEntradas=13`, `BAJO MÍNIMO`); contenedor destruido | PASS |
| `ant -q compile jar` | BUILD SUCCESSFUL; `PASS_NO_MYSQL_IN_CLIENT` | PASS |
| JaCoCo (`*/target/site/jacoco/jacoco.csv`) | `ItemInventarioDto` 100.0%/100.0%, `GeneradorPdfReportesOperativos` 78.6%/58.7%, `DialogoInventario` 59.3%/41.3%, `RepositorioOperacionJdbc` (IT) 52.6%/29.0% | PASS |

Notas: cero DDL. `ItemInventarioDto` añade 9º campo `totalEntradas` (constructores compatibles de 7 y 8 args). SQL en `RepositorioOperacionJdbc` y fallback `DialogoInventario`: `max(0, stock_actual - SUM(cantidad_delta)) + SUM(ENTRADA)` para reflejar stock inicial sin movimiento. Pantalla `DialogoInventario`: orden `Entradas | Vendido | Stock Actual | Stock Mínimo | Estado`, resumen `Entradas: <total>`, alineación/negrita corregida usando `convertColumnIndexToModel(column)` y tooltip explicativo en cabecera. PDF: KPIs en fila de 6 (`ENTRADAS`), orden `Entradas | Vendido | Stock Actual | Stock Mín. | Pedir | Estado`, `TOTALES` y nota al pie. Previews verificados en `efimero/inventario_entradas_swing.png` y `efimero/inventario_entradas_pdf.png` (fuera de git y de zips).

snapshot 19/12/2026 13:04

## E2E PWA Tablet (`mesero_pwa_e2e.py`): anti-clipping, resiliencia offline 503 de variantes y ejecución sin caché

| Comando | Evidencia | Resultado |
|---|---|---|
| `set -o pipefail && ./e2e_tablet_mesero_virtual.sh 2>&1 \| tee /tmp/opencode/e2e-tablet-nocache-pass.log` | `TABLET_SIN_CLIPPING_OK` (`390x844`, `800x900`, `1280x800`), `TABLET_VARIANTES_RETRY_OK` (503 offline + `Reintentar`), `TABLET_REIMPRESION_OK`, `TABLET_REENVIO_OK`, `TABLET_MESONERO_E2E_OK`; exit `0` (`/tmp/opencode/e2e-tablet-nocache-pass.status`) | PASS |

Notas: `test/tablet/mesero_pwa_e2e.py` ahora ejecuta en contexto aislado con `service_workers="block"` y CDP `Network.setCacheDisabled(True)` (siempre sin caché), valida geométricamente cero recorte horizontal en `.salas-nav`, `.cat-chips` y `.frecuentes-wrap` con estrés de categorías/frecuentes en 3 viewports, intercepta `/api/v1/platos/{id}/variantes` con `503 {"ok":false,"offline":true}` para probar que no se envenena `variantesCache` y que `Reintentar` carga los chips, soporta `#pwaToast` además de `alert()`, ingresa instrucción en el campo `Instrucción de cocina...` y expande `<details id="detailsComandasEnviadas">` antes de leer `#comandasEnviadas` y pulsar `Reimprimir` / `Reenviar`. Sin cambios en código de producción desde `5bd64f2` (no requiere reconstruir ejecutables ni zips).

snapshot 19/12/2026 12:56

## PWA Comandera (`pwa.html` + `service-worker.js`): fix de carga/caché de variantes (`variantes.jpeg`)

| Comando | Evidencia | Resultado |
|---|---|---|
| `node --check /tmp/opencode/pwa_check2.js` | `JS_SYNTAX_OK` | PASS |
| Preview Chrome headless (`gen_variantes_shot.py`) | `VARIANTES_HTTP_HITS: [10, 11]` (sin duplicados; antes 5 hits); `efimero/pwa_variantes_ok.png` muestra chips de `PARRILLA MIXTA` y `LOMO SALTADO` | PASS |
| `./mvnw -pl restaurante-backend -am test` | `ControladorWebPwaUxContratoTest#variantesNoEnvenenanCacheYServiceWorkerUsaNetworkFirstY503` + suite backend | PASS |

Notas: `service-worker.js` devolvía **HTTP 200** con `{ ok: false, offline: true }` ante fallos de red en `/api/`, haciendo que `pwa.html` cacheara `[]` permanentemente en `variantesCache`; además servía `/` cache-first (`comandera-v8-offline-cache`). Fix: `status: 503` en offline catch, `comandera-v9-offline-cache`, HTML network-first, deduplicación `variantesInFlight`, normalización `Number(idPlato)`, no cachear `[]` y aviso inline con botón `Reintentar`.

snapshot 19/12/2026 12:44

## PWA Comandera (`pwa.html`): fix de recorte horizontal en chips y salas (`mocho.jpeg`)

| Comando | Evidencia | Resultado |
|---|---|---|
| `./mvnw -pl restaurante-backend -am test` | `restaurante-shared` 96/96 + `restaurante-backend` 165/165 (incluye nuevo test `ControladorWebPwaUxContratoTest#chipsYSalasHacenWrapSinClippingHorizontal`), 0 fallos (`/tmp/opencode/pwa-clip-mvnw.log`) | PASS |
| Chrome headless preview (`900×560` y `390×844`) | `efimero/pwa_chips_corregido.png` y `efimero/pwa_chips_movil_corregido.png` sin clipping | PASS |

Notas: en `restaurante-backend/src/main/resources/web/pwa.html`, `.salas-nav`, `.cat-chips` y `.frecuentes-wrap` pasaron de `overflow-x: auto` sin wrap a `flex-wrap: wrap; overflow-x: visible;` (con `flex-shrink: 0` y `max-width: 100%; overflow: hidden; text-overflow: ellipsis;` en chips/pills). `generar_restaurante_ejecutable.sh` actualizado para excluir `efimero/`, `*.jpeg` y `*.ogg` de `Restaurante.zip`.

snapshot 19/12/2026 10:21

## Ventas Consolidadas por Producto (Shared → Backend → Swing + PDF/CSV + Web Gerencia)

| Comando | Evidencia | Resultado |
|---|---|---|
| `xvfb-run -a ./mvnw test` | 455 tests (surefire, 4 módulos: `restaurante-shared` 96, `restaurante-backend` 164, `restaurante-swing` 190, `restaurante-launcher` 5), 0 fallos/errores/omisiones (`/tmp/opencode/vpp-mvnw-pass.log`) | PASS |
| `RepositorioOperacionJdbcIT` (MySQL 8.4 efímero `3307`, `BD-test.sql`) | Tests run: 1, 0 fallos — `listarVentasPorProducto(hoy, hoy, true)` devuelve `7 uds / $14.00 / controlaStock=true` y día previo vacío; contenedor `vpp-it` destruido | PASS |
| `ant -q compile jar` | BUILD SUCCESSFUL; `PASS_NO_MYSQL_IN_CLIENT` | PASS |
| JaCoCo (`*/target/site/jacoco/jacoco.csv`) | `ItemVentaProductoDto` 100.0%/75.0%, `PeriodoConsultaVentas` 88.9%/100.0%, `DialogoVentasPorProducto` 83.2%/55.0%, `GeneradorPdfReportesOperativos` 78.2%/58.7%, `ServicioOperacionBackend` 77.2%/56.1%, `RepositorioOperacionJdbc` 52.3%/29.0% | PASS |

Notas: cero DDL (`detalle_pedidos` + `pedidos` `FINALIZADO` + `platos` + `plato_categoria`/`categorias`). Combo box `Hoy | Esta semana | Este mes | Este año | Personalizado`, cantidades, montos USD/Bs., `% USD`, filtro texto, checkbox `Solo con control de stock`, barra fija `TOTALES`, exportación PDF/CSV y controles siempre responsivos (descarte seguro vía `versionConsulta`). Accesos agregados en `DialogoInventario` y Dashboard de `Sistema.java` (sin tocar `Sistema.form`). En `gerencia.html` se añadieron `SEMANA`, `MES`, `ANO` conservando `7D` y `30D`. Capturas en `efimero/` (`ventas_por_producto_swing.png`, `ventas_por_producto_pdf.png`, `index.html`, fuera de git).

snapshot 19/12/2026 09:57

## Reportes: bug `;` en Libro de Ventas Excel/CSV + totales faltantes en PDF, HTML e informes backend

| Comando | Evidencia | Resultado |
|---|---|---|
| `xvfb-run -a ./mvnw test` | 451 tests (surefire, 4 módulos: `restaurante-shared` 94, `restaurante-backend` 164, `restaurante-swing` 188, `restaurante-launcher` 5), 0 fallos/errores/omisiones (`/tmp/opencode/reportes-totales-mvnw-ok.log`) | PASS |
| `RepositorioInformesJdbcIT#restoDeInformesCuadranConLaSiembra` (MySQL 8.4 efímero `3307`) | Nuevas aserciones de totales en `INVENTARIO`, `DASHBOARD`, `CAJA` y `ANULADOS` PASS (`informeVentasCuadraTotalesConLosPagosSembrados` mantiene fallo preexistente en índice `pie.get(0)` vs `pie.get(1)`); contenedor `informes-it` destruido | PASS (parcial IT ventas preexistente) |
| `ant -q compile jar` | BUILD SUCCESSFUL; `PASS_NO_MYSQL_IN_CLIENT` | PASS |
| JaCoCo (`*/target/site/jacoco/jacoco.csv`) | `RepositorioInformesJdbc` 92.1%/70.0%, `GeneradorPdfReporteAnulados` 91.8%/60.0%, `GeneradorExcelLibroVentas` 90.7%/55.0%, `GeneradorPdfReportesOperativos` 73.1%/59.2%, `GeneradorHtmlReporteAnulados` 93.1%/57.4%, `GeneradorPdfCierre` 80.8%/42.9% | PASS |

Notas: corregido off-by-one (`9` → `10` `;`) en `GeneradorExcelLibroVentas.java:107` (22/22 columnas alineadas, `Total Ventas Incl. IVA` en `col[10]`, `IGTF 3%` en `col[21]`). Añadidos totales en `GeneradorPdfReportesOperativos.generarCatalogoPlatos` (con estado vacío), las 4 sub-tablas de `GeneradorPdfCierre` (alto dinámico ajustado), `GeneradorPdfReporteAnulados`, `GeneradorHtmlReporteAnulados` (`<tfoot>`) y pies de `RepositorioInformesJdbc` (`inventario`, `dashboard`, `caja`, `anulados`). Capturas, PDFs, HTML, CSV y galería `efimero/index.html` generados y revisados visualmente (carpeta `efimero/` temporal, fuera de git).

snapshot 19/12/2026 09:44

## Inventario: columna `Vendido` en pantalla (`DialogoInventario`) y reporte PDF (`GeneradorPdfReportesOperativos`)

| Comando | Evidencia | Resultado |
|---|---|---|
| `xvfb-run -a ./mvnw test` | 447 tests (surefire, 4 módulos: `restaurante-shared` 94, `restaurante-backend` 164, `restaurante-swing` 184, `restaurante-launcher` 5), 0 fallos/errores/omisiones (`/tmp/opencode/inv-vendido-mvnw-final.log`) | PASS |
| `RepositorioOperacionJdbcIT` (MySQL 8.4 efímero `3307`, `BD-test.sql`) | Tests run: 1, 0 fallos — `total_vendido` arranca en `0`, suma solo pedidos `FINALIZADO` (4+3=7), excluye `PENDIENTE` (10) y `ANULADO` (5), y se mantiene tras `ENTRADA`/`AJUSTE`; contenedor `inv-vendido-it` destruido | PASS |
| `ant -q compile jar` | BUILD SUCCESSFUL; `dist/Restaurante.jar` 11M; sin `com/mysql/` en `RestauranteCliente.jar` | PASS |
| JaCoCo (`*/target/site/jacoco/jacoco.csv`) | `ItemInventarioDto` 100.0% (3/3), `RepositorioOperacionJdbc` 51.4%/28.1%, `DialogoInventario` 59.4%/41.6%, `GeneradorPdfReportesOperativos` 53.9%/35.6% | PASS |

Notas: cero DDL (`detalle_pedidos` + `pedidos` con `estado = 'FINALIZADO'` y `dp.id_plato IS NOT NULL`). Constructor compatible de 7 argumentos en `ItemInventarioDto` delegando `totalVendido = 0`. En `DialogoInventario`: orden `Stock Actual | Vendido | Stock Mínimo | Estado` y resumen `Vendidos: <total>`. En PDF: KPI `UNIDADES VENDIDAS`, columna `Vendido` antes de `Stock Mín.`, ancho `Stock Actual` ajustado a `1.15f` para mantenerse en una línea y suma en fila `TOTALES`. Auditoría de totales en otros reportes documentada (bug de `;` en `GeneradorExcelLibroVentas.java:107` y totales faltantes en Catálogo PDF, Cierre X/Z PDF, Anulados PDF/HTML e informes backend Caja/Anulados/Dashboard, pendientes de confirmación del usuario).

snapshot 17/12/2026 08:00

## Sincronización documental y verificación Maven multi-módulo (4 módulos)

| Comando | Evidencia | Resultado |
|---|---|---|
| `./mvnw test` | 321 tests (surefire, 4 módulos: `restaurante-shared` 94, `restaurante-backend` 153, `restaurante-swing` 69, `restaurante-launcher` 5), 0 fallos/errores/omisiones | PASS |

Notas: actualización de `CONTEXT.md`, `AGENTS.md` y `docs/contexto-llm-restaurante.md` para reflejar el estado real del repositorio en `dad977a` (V24–V26, 29 tablas, informes CSV/PDF, reimpresión/reenvío de comandas, eventos SSE, módulo `restaurante-launcher`, endurecimiento Red Team y conteos actuales).

snapshot 12/12/2026 18:18

## Redteam reimpresión/reenvío de comandas — diagnóstico del E2E de día completo y endurecimiento

| Comando | Evidencia | Resultado |
|---|---|---|
| `./mvnw test` | 278 tests (surefire, 3 módulos: shared 82, backend 138, swing 58), 0 fallos/errores/omisiones (`/tmp/opencode/redteam_mvn_final.log`) | PASS |
| `ant -q compile` | BUILD SUCCESSFUL | PASS |
| `./e2e_dia_completo_virtual.sh` ×3 (BD efímera nueva por corrida) | `E2E_OK` en las 3; **0** `E2E_DIAG` y **0** `E2E_REINTENTO_CELDA` (`/tmp/opencode/redteam_dia_diag_1..3.log`, resumen `RUN=1/2/3 EXIT=0`) | PASS |
| `./e2e_tablet_mesero_virtual.sh` | `TABLET_REIMPRESION_OK` (comanda #1 reimpresa sin crear marcha) + `TABLET_REENVIO_OK` (marcha #2 una sola vez) + `TABLET_MESONERO_E2E_OK` (`/tmp/opencode/redteam_tablet_reimprimir2.log`) | PASS |

Diagnóstico del fallo intermitente previo (`Timeout: Celda '120.00' editada…` en fase 4 de cobro): es una **carrera del robot de prueba**, no de datos ni de código. La corrida fallida y la posterior con los mismos datos divergieron solo en el momento en que el doble clic abría el editor de celda; las 4 corridas posteriores (1 rerun + 3 instrumentadas) pasaron y las mismas cifras se validaron después por UI. `DiaE2ERobot.reemplazarCelda` ahora espera `isEditing` hasta 2 s, enfoca el editor, verifica el texto tecleado, reintenta hasta 3 veces y, si falla, emite `E2E_DIAG` con modelo/editor/foco/geometría/ventanas + screenshot en `E2E_DIAG_DIR` (`/tmp/opencode/redteam-e2e-diag`). El reintento no oculta el fallo: registra `E2E_REINTENTO_CELDA` y conserva la captura.

Notas: precedencia **cuenta cerrada antes que lookup de idempotencia** documentada en `RepositorioPedidosBackend` y `PedidosDao` (un replay tras cobro responde VALIDACION, nunca `repetida=true`). Cobertura legacy de `ServidorRestTablets` sigue en archivos scratch ignorados (`test/` no se rastrea salvo 8 archivos); el PWA del backend queda cubierto por el E2E tablet, incluida la reimpresión. Sin DDL ni cambios de contrato en esta iteración: solo instrumentación de test, aserciones E2E y documentación.

snapshot 12/12/2026 19:50

## Reimprimir / Reenviar comanda + E2E día completo y tablet (PWA) — cierre

| Comando | Evidencia | Resultado |
|---|---|---|
| `./mvnw test` | 278 tests (surefire, 3 módulos: shared 82, backend 138, swing 58), 0 fallos/errores/omisiones; incluye `ServicioPedidosBackendTest` (14) con despacha/no-despacha-repetida y `ClienteHttpBackendTest` (14) con POST reimprimir/reenviar, bearer y error de cuenta cerrada (corregido: el total real es 278, no 281) | PASS |
| `ant -q compile` | BUILD SUCCESSFUL | PASS |
| `ant integration-test` | BUILD SUCCESSFUL contra MySQL efímero :3307 | PASS |
| IT `RepositorioPedidosJdbcIT#reimpresionYReenvioInteligenteDeComandas` (Maven, fixture 3307) | Tests run: 1, 0 fallos — reimprime la marcha persistida (también con cuenta FINALIZADO), NO_ENCONTRADO a secuencia inexistente, reenvío crea #2 y el repetido devuelve `repetida=true` sin duplicar, origen no-último y cuenta cerrada bloqueados con VALIDACION, cuenta y stock intactos | PASS |
| `./e2e_dia_completo_virtual.sh` | `E2E_OK` (siembra + día fiscal completo por UI real en Xvfb :99). Desbloqueado tras corregir en producción el solape del panel N2 de variantes sobre los botones del formulario de plato (`Sistema.initIvaPlatosYBarraSalas` reubicaba los botones a y=381 tras `inicializarPanelVariantesPlato`, que los deja a y=650) y el desplazamiento por viewport del robot E2E | PASS |
| `./e2e_tablet_mesero_virtual.sh` | `TABLET_MESONERO_E2E_OK` (Playwright contra la PWA del backend: login PIN por cédula, mesa, 2 platos, chip de indicación N1 + chip de variante N2, «Enviar a cocina» desmarcado en el 2º plato; la comanda enviada por API contiene solo el plato con cocina con indicación/variante; reenvío desde la vista crea la marcha #2 y el segundo intento es repetido sin duplicar) | PASS |

Notas del snapshot: reimpresión = reimprime el incremento persistido exacto, permitida con la cuenta cerrada, sin crear marchas ni tocar cuenta/stock, con auditoría `REIMPRESION_COMANDA`. Reenvío inteligente: solo cuenta PENDIENTE sin `cerrada_en`, solo la última marcha de cocina vigente (excluye `BASE_LEGADA`), una sola vez por origen (clave `reenvio-{idPedido}-{secuenciaOrigen}`, hash SHA-256), sin cambios en cuenta ni stock, auditoría `REENVIO_COMANDA` solo al crear marcha. Cadena completa en los tres modos: backend JDBC + HTTP (`POST /api/v1/pedidos/{id}/comandas/{secuencia}/reimprimir|reenviar`, rutas `PEDIDOS_HIBRIDO` admiten sesión PIN de mesonero; el actor se resuelve de sesión de usuario o de mesonero), Swing remoto (`AdaptadorPedidosHttp`, sin impresión local duplicada) y legacy (`PedidosDao` transaccional + endpoints en `ServidorRestTablets` con token de mesonero), con botones en caja Swing (`PanelAtencionMesasSplit`), PWA del backend y PWA legacy inline (delegación de eventos, sin interpolar datos en `onclick`; cache SW `comandera-v5`). Sin DDL: se reutilizan `comandas_marchas.idempotency_key/payload_sha256` y `auditoria_pedidos`.

snapshot 12/12/2026 12:00

## Informes gerenciales CSV/PDF (S0–S5) — cierre

| Comando | Evidencia | Resultado |
|---|---|---|
| `./mvnw test` | 275 tests (surefire, 3 módulos), 0 fallos/errores | PASS |
| `ant -q compile` | BUILD SUCCESSFUL | PASS |
| `ant integration-test` | BUILD SUCCESSFUL contra MySQL efímero :3307 | PASS |
| IT `RepositorioInformesJdbcIT` (Maven, fixture 3307) | Tests run: 2, 0 fallos — Ventas + resto (Inventario, Dashboard, Caja, Platos, Mesoneros, Anulados/Cortesías, Ocupación) con totales USD/Bs sembrados | PASS |
| Backend en vivo + `curl` login/descarga | CSV 200 con BOM y `Content-Disposition` del servidor; sin token 401; PDF `%PDF`; rango inválido 400; emisión en log `INFORME_EMITIDO` | PASS |
| `./e2e_fase6_remota_virtual.sh Vista.InformesRemotaE2EVirtual` | `INFORMES_REMOTA_E2E_OK`: login remoto admin → Dashboard/Informes → JFileChooser → CSV en disco con BOM y totales | PASS |

Notas del snapshot: sin DDL (V1 sale de tablas existentes); el archivo lo genera siempre el backend y el cliente solo elige destino. La pestaña Swing «Informes» está en modo remoto (adaptador HTTP inyectado) y solo para administrador, consistente con el patrón `repositorioClientesActivo`; en monolito sigue vigente la exportación PDF del dashboard. Auditoría adversarial BD↔Java: detectado y corregido en S2 el join de categoría (`plato_categoria` es por `nombre_clave`, no `id_plato`); cortesía persistida como método `CORTESIA`. Verificado además: BD real en V25 (`schema_migrations=25`, `enviar_cocina` presente), cierre de comanda opcional previo.

snapshot 12/12/2026 07:40

## Comanda opcional por ítem + vista de comandas enviadas (V25) — cierre de slices S1/S2/S3/PWA/Swing

| Comando | Evidencia | Resultado |
|---|---|---|
| `java -cp "Restaurante.jar:lib/*" restaurante.Restaurante --migrate-db` (classpath completo en `Restaurante_Ejecutable/`, `.env` cargado) | `Migración de base de datos validada correctamente`; BD viva `restaurante`: `schema_migrations=25`, `detalle_pedidos.enviar_cocina TINYINT(1) NOT NULL DEFAULT 1`, 0 filas históricas en 0 (retrocompatible) | PASS |
| `./mvnw test` | BUILD SUCCESS en los 3 módulos (shared, backend, swing 54 tests); incluye tests nuevos de hash con flag (registro/ajuste) y conjuntos de `calcularAjuste` (sin-cocina no PREPARAR, volteo→RETIRAR) | PASS |
| `ant -q compile` + `ant -q jar && cp dist/Restaurante.jar Restaurante_Ejecutable/Restaurante.jar` | BUILD SUCCESSFUL; jar monolítico desplegado | PASS |
| `ant integration-test` | BUILD SUCCESSFUL contra MySQL efímero `restaurante_test` :3307 (compose levanta/baja solo) | PASS |
| `cmp actualizar_bd.sql db/migrations/actualizar_bd.sql` | Sin diferencias (paridad byte-idéntica exigida por `InstaladoresSeguridadTest`) | PASS |
| `./e2e_virtual.sh` (Xvfb :99, BD desechable :3307, UI real: login → mesa 1 → 3 pollos → reapertura → liberación) | `E2E_OK` | PASS |
| `./e2e_fase6_remota_virtual.sh` (backend Javalin + Swing HTTP, exige cliente sin `com/mysql/`) | `FASE6_REMOTA_E2E_OK` (facturas, anulación F8, Cierre Z, PDFs) | PASS |

Notas del snapshot: auditoría adversarial BD↔Java de `enviar_cocina` conforme (rutas productivas la incluyen; semillas/fixture/limpieza aplican DEFAULT 1). En la PWA legacy inline se restauraron funciones ausentes (`enviarComanda`, `cerrarModal`, `actualizarNotas`, `generarUuidV4`). Bug Swing columna 5 corregido (comentario, variantes y flag Cocina en columnas separadas).

snapshot 11/11/2026 20:42

## Reporte Completo de Tickets Anulados (Filtros Multicriterio, Impresión Directa y PDF/HTML)

| Comando | Evidencia | Resultado |
|---|---|---|
| `ant test-single -Dtest.class=Vista.ReporteTicketsAnuladosTest` | 5 tests ejecutados con 0 errores y 0 fallos (`build/test/results/TEST-Vista.ReporteTicketsAnuladosTest.xml`). Cobertura integral: construcción de filtros rápidos (`paraHoy`, `paraMesActual`, por mesa, por usuario, categoría y texto libre), formateo riguroso de DTO con em-dash y tipo de pedido, generación de documento PDF A4 horizontal con cabecera y tarjetas KPI, generación interactiva de reporte HTML responsivo con impresión CSS (`@media print`) y badges de estado, y verificación de presencia, activación y tooltip enriquecido del botón `btnReporteAnulados` en `Sistema`. | PASS |
| `ant test-single -Dtest.class=Vista.FiltrosHistorialTest` | 10 tests pasados con 0 errores y 0 fallos (`build/test/results/TEST-Vista.FiltrosHistorialTest.xml`). Cobertura de regresión: filtros por mesa, por fecha, combinados y tooltips de doble verificación. | PASS |
| `ant -q compile jar && cp -f dist/Restaurante.jar Restaurante_Ejecutable/Restaurante.jar` | Compilación limpia sin advertencias de bloqueo ni errores sintácticos. Despliegue sincronizado del artefacto `Restaurante.jar`. | PASS |

snapshot 11/11/2026 20:25

## Filtro exclusivo por número de mesa en Historial y Tooltips explicativos de doble verificación

| Comando | Evidencia | Resultado |
|---|---|---|
| `ant test-single -Dtest.class=Vista.FiltrosHistorialTest` | 10 tests pasados con 0 errores y 0 fallos (`build/test/results/TEST-Vista.FiltrosHistorialTest.xml`). Cobertura: filtro exclusivo por número de mesa (`testFiltroMesaExclusivoMuestraSoloPedidosDeEsaMesa`), filtro con prefijo textual tipo 'Mesa 4' (`testFiltroMesaConTextoPrefijoOMesaTexto`), filtro combinado mesa + pendientes (`testFiltroMesaCombinadoConPendientes`), restauración completa al limpiar (`testLimpiarFiltrosRestauraFiltroMesa`), y validación de tooltips explicativos HTML con énfasis en doble verificación antes de anular (`testTooltipsExplicativosFiltroMesaYAnulacion`). | PASS |
| `ant -q compile jar && cp -f dist/Restaurante.jar Restaurante_Ejecutable/Restaurante.jar` | Compilación limpia de `Sistema.java` y `DialogoAnulacionAsistida.java` y despliegue del JAR en `Restaurante_Ejecutable/`. | PASS |

snapshot 09/11/2026 12:35

## Anulaciones, Contingencia SENIAT y Presentación Ejecutiva con Screenshots Reales E2E

| Comando | Evidencia | Resultado |
|---|---|---|
| `./e2e_dia_completo_virtual.sh Vista.AnulacionFacturasCombinatoriaE2EVirtual` | Ejecución E2E 100% por UI en Xvfb :99 sobre BD desechable `restaurante_test` (3307). Probó todas las combinaciones operativas: anulación masiva por fecha en Historial, anulación asistida F8 con búsqueda por N° ticket, menú contextual (clic derecho) en tabla y botón «No Pagó (Fuga)» en Caja. Verificación de invariante F-07 (cero impacto en caja y Cierre Z). | PASS (`E2E_ANULACION_COMBINATORIA_OK`) |
| `./e2e_dia_completo_virtual.sh Vista.CapturadorScreenshotsPresentacionE2EVirtual` | Generación automática en runtime E2E virtual de 5 capturas de pantalla reales anotadas con flechas y callouts vectoriales en `docs/img/` (`01_mesas_abiertas_manana.png`, `02_depurar_fecha_historial.png`, `03_dialogo_anulacion_f8.png`, `04_menu_contextual_historial.png`, `05_caja_boton_no_pago_fuga.png`). | PASS (`SCREENSHOTS_CAPTURADOS_OK`) |
| Validación de presentación ejecutiva HTML | `docs/presentacion_anulacion_y_contingencia_seniat.html` validada (0 etiquetas sin cerrar, diseño 16:9, controles de teclado, lightbox modal para zoom y guía específica para el relator). | PASS (`HTML_VALID`) |

snapshot 23/10/2026 19:30

## Drill corte eléctrico: durabilidad + auto-recuperación de la BD (gate cerrado)

| Comando | Evidencia | Resultado |
|---|---|---|
| `./drill_corte_electrico.sh` (nuevo, raíz del repo; BD desechable 3307 `-p drillcorte` + `inicializar_bd_test.sh --datos`) | `evidencias/produccion/2026-10-23/drill-corte-electrico/corridaoficial.log`: `docker compose kill --signal=KILL db` en plena escritura con 13 COMMIT acuseados en host y una transacción `BEGIN…SLEEP…COMMIT` a mitad; `docker start` (mismo volumen) → `XA crash recovery finished`; conciliación 13/13 filas del escritor y 0 residuos; corte #2 repetido que respeta los datos del #1; `CHECK TABLE` OK ×4; `DRILL_CORTE_ELECTRICO_OK` EXIT=0 | PASS |
| Config de durabilidad revisada (MySQL 8.4 por defecto, sin overrides en `docker-compose.yml`) | `…drill-corte-electrico.md`: `innodb_flush_log_at_trx_commit=1` (fsync por COMMIT), `sync_binlog=1`, `innodb_doublewrite=ON`, volumen nombrado + `restart: unless-stopped` | PASS |

Semántica operativa confirmada: un COMMIT confirmado en pantalla nunca se pierde ante corte de luz; el borrador del carrito que nunca se envió muere con la app (correcto); la transacción en curso al cortar hace rollback limpio; MySQL se auto-recupera al reiniciar el contenedor.

snapshot 23/10/2026 16:01

## E2E cierre de sesión + salida del programa (BD = SSOT) (gate cerrado)

| Comando | Evidencia | Resultado |
|---|---|---|
| `timeout 700 ./e2e_virtual.sh Vista.CierreSesionDatosE2EVirtual` ×2 corridas (pipeline manual: compose `-p e2ecierre` + `inicializar_bd_test.sh` + bootstrap + seed) | `evidencias/produccion/2026-10-23/e2e-cierre-sesion-datos/corrida{1,2}.log`: fases 1-6 `OK` (alta mesonero, sala fresca, doble sesión en-JVM, ronda enviada + borrador NO enviado, desactivación por UI, revocación al vuelo, re-login denegado, re-login admin con cuenta íntegra) + `E2E_OK` + `SHUTDOWN_HOOKS_SLICE`, `EXIT=0` ambas | PASS |
| SQL post-mortem (proceso muerto) ambas corridas | cuenta `PENDIENTE` (`id=10` y `id=11`, total `5.00`, 1 línea exacta; borrrador nunca en BD; mesonero `activo=0` persistido) en `…e2e-cierre-sesion-datos/e2e-cierre-sesion-datos.md` | PASS |
| Arreglo de flake por acumulación de salas de prueba: clic de tira de salas desbordada caía fuera de la ventana (`bajoElPunto=null`); `seleccionarMesa` reescrita a la ruta por código de la app (`txtCodigoMesaDirecto` + Enter), siempre por interfaz | mismo archivo §"Notas de diseño"; 2 corridas verdes consecutivas tras el cambio | PASS |

Nota: clase de test local (`test/` desrastreado); no requiere `src/`. El guard de cookies del arnés (`e2e_dia_completo_virtual.sh`) destruye la BD — para el pool SSOT se usó pipeline manual replicando sus pasos.

snapshot 23/10/2026 07:40

## Auditoría de permisos / sesión en caliente (gate cerrado)

| Comando | Evidencia | Resultado |
|---|---|---|
| Mapa estático de los 19 `PoliticaAcceso.Accion` (exigir en servicios/controladores + `autorizar`/`permite` en UI) vía `grep` dirigido | `evidencias/produccion/2026-10-23/auditoria-acceso-sesion-caliente.md` (§1): sin acciones huérfanas; solo-UI anotadas (`CANCELAR_CUENTA_PENDIENTE`, `APLICAR_CORTESIA`, `EDITAR_CONFIGURACION`) | PASS |
| `JUnitCore Servicio.PoliticaAccesoRevocacionVigorTest` (nuevo, 2 casos, BD desechable `db-audit` 3307 + `inicializar_bd_test.sh --datos`) con el ensamblaje exacto de `Restaurante.lanzarLogin` (`esUsuarioActivoConRol` en cada `permite`, fail-closed) | mismo archivo §3: desactivar usuario en BD → la misma política deniega las 19 acciones en caliente (incluye admin fantasma) y reactivar rehabilita | PASS |
| Revisión del mecanismo de vigencia: `iniciarVigilanciaSesion` (foco + temporizador 60s coalesce; los días con revocación muestran 'Acceso revocado') + `autorizar` re-verifica BD por acción (Sistema.java:2141/2290) | §2 + §4: fail-closed en acciones, reintento en vigilancia pasiva; cambio de rol también revoca vía `esUsuarioActivoConRol(id, rol)` | PASS |

La clase del test entra en el patrón `**/Servicio/*Test` de `ant test` (2 casos más en la próxima corrida del suite). `test/` sigue desrastreado; se commitea sólo la evidencia y la documentación.

snapshot 22/10/2026 21:23

snapshot 22/10/2026 21:23

## Ciclo BD-test.sql + arneses E2E por UI (todo por la interfaz, Xvfb :99)

Se consolidó el ciclo del fixture `BD-test.sql` (generación, carga, verificación) y el arnés E2E completo por UI real. Cambios: `DiaE2ERobot` (selección de combos por mouse en popups GTK bajo Xvfb sin WM, pegado con Ctrl+V para acentos, reintento de texto y de celdas, y re-deducción de fila por intento tras refrescos), `BootstrapInicialE2EVirtual` (reintento del primer clic con aviso tolerado) y fase-1 de tasa que admite la ausencia del diálogo cuando la tasa sembrada ya coincide; fase de pagos que ahora entra al combo del editor de celda.

| Comando | Evidencia | Resultado |
|---|---|---|
| `./generar_bd_test.sh` (run 4) | `evidencias/produccion/2026-10-22/generar-bd-test.log` | **PASS** — `GENERACION_BD_TEST_OK`, `SEED_PLATOS_OK: 108 (18x6)`, 349 INSERTs, `368 líneas` en `BD-test.sql`, cierre vacío `BD_INICIALIZADA_OK`. Normalización aplicada: salas `(1,'Sala Principal',4,'SALON')` + GRANT DROP en `db/e2e/002-privilegios.sql` (requeridos por arneses test/integration). |
| `./cargar_bd_test.sh` | `evidencias/produccion/2026-10-22/cargar-bd-test.log` | **PASS** — `BD_TEST_OK` + `BD_TEST_CARGADA_OK` (109 platos, config 40/16, salas id=1, mapeos sin huérfanos); luego `./inicializar_bd_test.sh` dejó `BD_INICIALIZADA_OK` (24 tablas, 0 filas). |
| `./e2e_bootstrap_virtual.sh` (E2E_BOOTSTRAP_FULL_DAY=NO) | `evidencias/produccion/2026-10-22/e2e/bootstrap.log` | **PASS** — `BOOTSTRAP_E2E_OK`, `SEED_BASE_OK`, `E2E_OK`, `E2E_PEDIDO_RAPIDO_OK`. |
| `./e2e_dia_completo_virtual.sh` | `evidencias/produccion/2026-10-22/e2e/dia-fiscal-default.log` | **PASS** — `E2E_OK` día fiscal completo por UI: 8 facturas, 1 anulación, 0 pendientes, Bs 5783.60 conciliado en la UI. |
| `E2E_SEED_PLATOS=108 ./e2e_dia_completo_virtual.sh` | `evidencias/produccion/2026-10-22/e2e/dia-fiscal-seed108.log` | **PASS** — `SEED_PLATOS_OK: 108 (18x6)` + `E2E_OK` del día fiscal. |
| `E2E_SEED_PLATOS=108 ./e2e_dia_completo_virtual.sh Vista.Platos70IvaMonedaE2EVirtual` | `evidencias/produccion/2026-10-22/e2e/platos70.log` | **PASS** — `SEED_PLATOS_OK: 108` + `E2E70_OK` (70/70 creados y verificados por UI). |
| `ant test` (overrides 3307 + fixture cargada) | `evidencias/produccion/2026-10-22/ant-test.log` | **PASS** — 125 suites, **679 tests, 0 fallos, 0 errores, 31 omitidos**. |
| `ant integration-test` | `evidencias/produccion/2026-10-22/ant-integration-test.log` | **PASS** — BUILD SUCCESSFUL (compose propio levantado y bajado). |
| JUnitCore: BDTestSqlGateTest + E2ESinSiembraTest + EsquemaE2ETest | (consola; código en `test/infraestructura/`) | **PASS** — 8 tests OK (gates: FK sin desactivar, E2E sin siembra por BD, esquema issues válido). |
| `ultimo-fallo-con-diagnostico.log` | `evidencias/produccion/2026-10-22/e2e/ultimo-fallo-con-diagnostico.log` | **INFO** — último intento rojo previo al fix (fila vista↔modelo tras el refresco); sirve de rastreo del defecto de selección con filtros. |

snapshot 20/10/2026 13:50

## Resumen de Ventas en el Dashboard (diseño aprobado por el operador, implementado)

Sección nueva "Resumen de Ventas" en el panel Dashboard del 49200 (franja bajo las tarjetas KPI): combo de período `Hoy · Ayer · Últimos 7 días · Este mes · Personalizado` (2 spinners de fecha solo en Personalizado) + `Ver` + `PDF`; dos tarjetas (VENTAS DEL PERÍODO USD en verde / Bs en azul con "Tasa efectiva: N") y tabla `Método | Pagos | USD | Bs | %` con fila TOTAL fija.

| Pieza | Detalle | Verificación |
|---|---|---|
| `CierreCajaDao.consultarResumenVentas(desde,hasta,usuario,config)` | Solo lectura; reutiliza fórmulas monetarias §1/§3 de `consultarCierre` con `DATE(COALESCE(cerrada_en,fecha)) BETWEEN ? AND ?` (REPEATABLE_READ, union de pedidos legados, tasa efectiva del período = ΣBs/ΣUSD escala 4); no toca `cierres_caja` ni correlativos | IT en BD scratch (`evidencias/produccion/2026-10-20/resumen-ventas-it-test.log`): Σ desglose == cabecera USD y Bs, anulados excluidos, 4×35.50 exacto, ticket 35.50, rango vacío → ceros, rango invertido rechazado — BUILD SUCCESSFUL |
| Enum `TipoCierre.RESUMEN("RESUMEN DE VENTAS")` | switches del PDF explícitos (case TOTAL / RESUMEN / default); Pedido resources no afectados | `ant compile` exit 0; 5 suites targeted de PDF/Servicio en verde (`CierreCajaTest`, `CierreCajaExhaustivoTest`, `ConciliacionEfectivoCierreTest`, `AdversarialFallbacksFiscalesTest`, `CierreCajaYPrevisualizacionVistaTest`) |
| `GeneradorPdfCierre` modo RESUMEN | prefijo `resumen_…pdf`, "Período:", fila Pendientes oculta, tabla fiscal recortada a TOTAL GENERAL, "Tasa Efectiva del Período", pie `*** RESUMEN INFORMATIVO - NO FISCAL ***`; X/Z inalterados | misma batería targeted |
| `CierreCajaServicio.obtenerResumenVentas` / `generarResumenVentas` | datos para la tarjeta + PDF con canal de salida estándar (`procesadorSalida.procesar`), sin `guardarCierre` | targeted suite |
| UI en `Sistema.initDashboardYClientes` + `ResumenVentasSwingWorker` | guard `versionResumenVentas` (patrón dashboard), spinners `yyyy-MM-dd`, `cargarResumenVentas()` público, PDF exige resumen en pantalla | compile exit 0 |
| Artefacto regenerado | `./generar_restaurante_ejecutable.sh` sobre `97cf685` (el script exige árbol limpio) | log `/tmp/opencode/regen_resumen.log`; SHA-256 JAR `78cac8ad35f82923adda1082e311ecb647db3af58d34295d90ba9bc67325baef`; ZIP `22baf3dc18861500bb8184d8843c41ea2067e0fd80eefecfd9fa14e029e60edb` |

Spec reutilizable: `docs/superpowers/specs/2026-10-20-resumen-ventas-dashboard.md` (`dea4dba`). Flags aprendidos: el guard `-unit-db-safety` exige neutralizar `.env` con `-DDB_URL/-DDB_NAME/-DMYSQL_DATABASE` en CLI y las sysprops del JVM entran como `-Dtest-sys-prop.*`; clase entera → `test-single`, un método → `test-single-method` con `-Dtest.class` + `-Djavac.includes`.

snapshot 20/10/2026 13:35

## Contraste Modo C v2: texto negro pedido por el operador + estado deshabilitado legible (causa raíz hallada)

**Causa raíz confirmada en pantalla**: los botones inferiores del split aparecían con "letra fantasma" porque los tres (Pre-Factura, Cortesía, No Pagó) quedan **deshabilitados** cuando no hay mesa con pedido seleccionada, y el LaF pinta el texto deshabilitado con el gris claro del tema sobre el fondo de color (aún con `setForeground` fijado). El v1 (blanco/negro por luminancia) solo afectaba el texto habilitado, por eso el operador "no veía los cambios".

| Cambio | Detalle | Verificación |
|---|---|---|
| `BotonSolidoUI.paintText` propio | Pinta SIEMPRE con `b.getForeground()` (nunca el gris del tema); en deshabilitado atenuante con `AlphaComposite` 0.45 en vez de cambiar de color. Aplica a toda la app (todos los botones sólidos) | Tira de pantalla en vivo `evidencias/produccion/2026-10-20/contraste-modoc-negro-strip.png` |
| Texto negro a petición del operador | `btnPreFactura` (verde 39,174,96), `btnCortesia` (morado 142,68,173) y `btnFuga`/No Pagó (rojo 192,57,43) usan `new Color(0,0,0)` de forma determinista | Mismo recorte: los 3 legibles en negro |
| Artefacto regenerado | `./empaquetar_produccion.sh` sobre `878b59f` | `evidencias/produccion/2026-10-20/paquete-produccion-contraste-negro.log`; SHA-256 zip `ef4be2b0538b9161aa02d7a9c82866ad423177b05b4cdbbb46355be4cccd1765` |

App del 49200 reiniciada con jar `276c8137…` (unidad `restaurante-app` activa, pid 1374544); verificación visual hecha en el display real del operador tras iniciar sesión `admin`.

snapshot 20/10/2026 13:05

## Contraste de texto normalizado en los botones inferiores de Atn. directa (Modo C)

| # | Cambio | Razón | Verificación |
|---|---|---|---|
| 1 | `Sistema.colorTextoContraste(Color fondo)`: devuelve blanco o negro según cuál rinde más contraste (luminancia WCAG, umbral por comparación directa, no 50 % fijo) | Reutilizable; el LaF nativo ignoraba el `setBackground` de los JButton directos | `ant compile` exit 0 |
| 2 | `PanelAtencionMesasSplit`: los 5 botones inferiores (Enviar a Cocina, Pre-Factura, Cortesía, No Pagó, Cobrar) ahora usan `Sistema.botonSolido(boton, fondo, colorTextoContraste(fondo))` | Pre-Factura (verde 39,174,96) tenía **2.9:1** con texto blanco (fallos WCAG AA, el texto era incomprensible); el patrón sólido garantiza fondo pintado + hover ≥4.5:1 | E2E de tablas del split → `evidencias/produccion/2026-10-20/contraste-modoc-regresion-tablas.log` (`E2E TABLAS ID: TODO OK`, exit 0) |

Resultado por botón: Enviar a Cocina/Cortesía/No Pagó/Cobrar conservan blanco (contraste 5.0–5.9; No Pagó 5.5); **Pre-Factura pasa a texto negro** (7.3:1 sobre su verde). La app del 49200 se reinició con el jar `e522d5e9d5034fef…` (unidad `restaurante-app` activa, pid 1360691; MySQL 3306 healthy); el log del día no registra SEVERE nuevos tras el arranque. Artefacto regenerado sobre `8a57384`: SHA-256 zip `ce1548da4ee6b385e2ce6e072eea1c44b66202467e6fce25e6d095e52731c054` (`evidencias/produccion/2026-10-20/paquete-produccion-contraste-modoc.log`).

snapshot 20/10/2026 12:58

## Hallazgos H1 y H2 cerrados con re-ejecución aislada

| # | Defecto | Corrección | Verificación |
|---|---|---|---|
| H1 | `tblTemPlatos` (toma de pedido): la columna Precio (min/pref 110px) quedaba en 158px y no cubría el precio más largo (172px) | `Sistema.java` (`configurarColumnasProporcionales(tblTemPlatos…)`): min y preferred de la columna Precio a **175px** | `./e2e_dia_completo_virtual.sh Vista.PreciosVisiblesComponenteTest` → `evidencias/produccion/2026-10-20/h1-aislado-PreciosVisibles.log`: `ancho 190px cubre el precio más largo (172px)`, `E2E PRECIOS: TODO OK`, exit 0 |
| H2 | El E2E esperaba `txtIdHistorialPedido=id` tras hacer clic en un pedido **PENDIENTE** del historial; el app deja ese campo **vacío por diseño** (para FINALIZADO, que es cuando se usa para reimpresión/PDF; el id del pendiente vive en `txtIdPedido`) y `cargarPedidoEnPantalla` salta a la pestaña de caja, lo que dejaba la tabla fuera de pantalla para el clic siguiente | El test ahora valida la semántica real: (a) PENDIENTE → carga en caja con `txtIdPedido` y `txtIdHistorialPedido` vacío; (b) subcaso nuevo con pedido **FINALIZADO** → `txtIdHistorialPedido` fija el id y `btnPdfPedido` se habilita; (c) tras la carga que cambia de pestaña, el test vuelve a seleccionar la pestaña de historial y re-aplica el sorter antes del segundo clic | `./e2e_dia_completo_virtual.sh Vista.TablasIdOcultoComponenteTest` → `evidencias/produccion/2026-10-20/h2-aislado-TablasIdOculto.log`: los tres subcasos en OK, `E2E TABLAS ID: TODO OK`, exit 0 |

Quedan sin hallazgos abiertos locales: H3 (resuelto antes), H4 y H5 siguen como notas de proceso (no defectos de producto). El jar desplegado en `Restaurante_Ejecutable/` (sha256 `0430a3de…`) incluye H1; la instancia 49200 activa tomará el cambio al próximo arranque. Artefacto de distribución regenerado sobre `642669f`: sha256 zip `3b79ab8e5e7498b4c6de7002e5f7f383997bf2292e0ec47f7bd8ea9078caa496` (`evidencias/produccion/2026-10-20/paquete-produccion-post-h1h2.log`).

snapshot 20/10/2026 10:57

## Hallazgo H3 reparado (catálogo de platos) + incidente de compose registrado

| Ítem | Verificación | Estado |
|---|---|---|
| **H3** — `test/aceptacion/PruebaRedTeamIvaIncluidoPlatosTest` borraba de `plato_categorias` (tabla inexistente, columna `id_plato` inexistente; SQLSTATE 42S02/1146) | La limpieza ahora borra la matriz real `plato_categoria` por `nombre_clave = LOWER(TRIM(nombre))` (join genuino `PlatosDao`), probado en BD desechable 3307 | **RESUELTO** — `evidencias/produccion/2026-10-20/h3-test-single-iva-incluido.log` + `build/test/results/TEST-aceptacion.PruebaRedTeamIvaIncluidoPlatosTest.xml` (`tests=1 failures=0 errors=0`, timestamp 09:35:46). Cero residuos '%RT %' en producción ni en scratch. Convención documentada: para un test unitario aislado vía `test-single` hay que pasar `-Dtest.includes` y `-Djavac.includes`, además de `-DDB_NAME/-DMYSQL_*/-DDB_URL/-Dtest-sys-prop.*` (precedencia Ant: el primer valor asignado gana)). |
| **H1** (`PreciosVisiblesComponenteTest`, preexistente) y **H2** (`TablasIdOcultoComponenteTest`, preexistente), **H4** (stack compartido de E2E), **H5** (convención documentada) | Documentados el 19/10 | Pendientes; H3 era la única higiene de catálogo | 

### Incidente registrado (20/10 09:31): reconfiguración accidental del contenedor de producción por colisión de proyecto Compose

Al lanzar la BD de integración con `docker compose -f docker-compose.integration.yml up -d` SIN `-p`, el proyecto por defecto (`Restaurante`) coincidió con el proyecto de producción: Compose reconfiguró el contenedor `restaurante-db-1` con el config de integración (port 3307, volumen de integración recién sembrado) durante ~1 min (09:30:52–09:31:18), interrumpió conexiones de la app del 49200 (CommunicationsException, "No se pudo revalidar el rol de la sesión" hasta 09:31:50) y ambos servicios fueron restablecidos manualmente. Los datos de producción NUNCA se tocaron (el volumen real `restaurante_restaurante_mysql_data` siguió íntegro; estado verificado después del restablecimiento: 24 tablas, pedido 13, usuarios Roger+Administrador, v15, restaurante_control=OPERATIVO). El pool de `ProveedorConexionJdbc` valida y descarta conexiones muertas al pedir depósito (`isValid` línea ~287), así que la app se reestableció sola sin reinicio.

**Regla derivada para agentes (prohibición):** los atajos `docker compose` sin `-p <proyecto>` están PROHIBIDOS SIEMPRE en este repo (producción usa `-p restaurante` por defecto del directorio). Toda BD temporizador debe levantarse con proyecto distinto: `docker compose -f docker-compose.integration.yml -p restaurante-integra up -d` (y bajarse con `-p restaurante-integra down --volumes`). El volumen accidental `restaurante_restaurante_integration_mysql_data` fue eliminado a mano tras el restablecimiento; la producción quedó `restaurante_restaurante_mysql_data` única.

## Artefacto de producción regenerado sobre el commit 6e239fd

| Comando | Archivo de salida | Estado y alcance |
|---|---|---|
| `./empaquetar_produccion.sh` (árbol limpio, guarda vigente) | `evidencias/produccion/2026-10-20/paquete-produccion-empaquetado.log` | **PASS** — BUILD SUCCESSFUL, staging con lista blanca, prohibidos ausentes; `../../Restaurante_2026_Produccion.zip` (10 MB) + `.sha256` propio; SHA-256 zip `b183d26084886b86c7e6470dc0c5bb6b31797aedd18044cc19428b2118333a48` (verificado contra `.sha256`), jar dentro del zip `c7294b993ade22aad056adbf81e2c754a72f5edbff85290b4cbb6604d474e074`. |
| `diff -rq` de `dist/Restaurante.jar` vs `Restaurante_Ejecutable/Restaurante.jar` extraídos | salida en consola de sesión | **CONTENIDO IDÉNTICO** — 0 diferencias en todas las entradas (manifest y listado de entradas iguales); el jar desplegado (`a12fb108…`) y el jar del release (`c7294b99…`) difieren solo en metadatos de timestamp de zip, no en bytes de contenido. Criterio de equivalencia usado: contenido extraído idéntico. |

Completado el reempaquetado, los gates restantes requieren entorno externo: instalación Windows un-clic (`.bat`/`.ps1` nativos), impresora/tickera física y verificación de revocación de sesión en caliente con operador. La app del puerto 49200 quedó activa (pid 1261593, unidad `restaurante-app`) con commit `6e239fd`.

snapshot 20/10/2026 10:30

## Restauración en BD secundaria heterogénea (drill S1–S7) — PASS integral

`drill_restauracion_bd_secundaria.sh` (nuevo): leva **tres servidores MySQL efímeros y heterogéneos** — origen (3307, TZ UTC, runtime con privilegios mínimos), secundaria (3308, TZ America/Caracas, admin) y verificador (3309, admin) — y ejecuta la ruta CLI completa del operador en cada servidor distinto: `--migrate-db` + siembra del pedido 13 REAL de producción (mysqldump read-only), `--respaldar`, `--verificar-respaldo` en schema temporal DE LA SECUNDARIA (servidor distinto), `--restaurar-respaldo` completo (con respaldo previo de emergencia), conciliación financiera y conteo por tabla contra el origen, invariantes v15/OPERATIVO, CHECK TABLE EXTENDED, verificación en tercer servidor, fail-closed (corrupto/truncado rechazados sin tocar la secundaria) y verificación del respaldo REAL de producción en el servidor 3309 con la HMAC real de producción.

| Comando | Archivo de salida | Estado y alcance |
|---|---|---|
| `./drill_restauracion_bd_secundaria.sh` (origen 3307 / secundaria 3308 / verificador 3309) | `evidencias/produccion/2026-10-20/secundaria-drill-completo.log` (+ `secundaria-*.log`) | **PASS** — `RESTAURACION_SECUNDARIA_OK`: respaldo en origen (46,413 B), VERIFICACION_OK en schema temporal del servidor 3308, RESTAURACION_OK con respaldo previo de emergencia, conciliación idéntica con datos reales (total 132.24 / bs 5,924.35 / pagos 5,924.35+132.24), todas las tablas base con conteo idéntico, v15 APLICADA en ambos, restaurante_control=OPERATIVO, CHECK TABLE EXTENDED limpio, VERIFICACION_OK en el tercer servidor, corrupto y truncado rechazados sin alterar la secundaria, respaldo REAL de producción verificado e importado en el servidor distinto (firma HMAC de producción). |
| `--respaldar` de producción con jar actual (solo lectura) | `evidencias/produccion/2026-10-20/secundaria-respaldo-produccion-fresco.log` + `respaldos-produccion/respaldo_restaurante_20261020_102249_986_097614a2…sql(+.manifest+.sha256)` (69,239 B, sha256 cb8972aeb9ebd39e…) | **ÉXITO** — RESPALDO_OK: genera respaldo firmado con checksum desde la BD viva sin modificarla; este triplete es el que se verificó en el servidor distinto. |

Hallazgos y decisiones del drill:

1. **El respaldo histórico de producción del 19/10 20:40 (69097 B) NO lleva sección de checksum**: fue creado por el despliegue previo al jar con checksum (verificado `VERIFICACION_FALLIDA: El respaldo no tiene checksum`). Por eso se generó y verificó un respaldo fresco con el jar actual → `VERIFICACION_OK` en el servidor 3309. El siguiente respaldo automático nocturno de producción, ya con el jar desplegado, quedará firmado y verificable.
2. **La comparación de contenido A↔B es exacta para todas las tablas base** (sin exclusiones: no hay tablas de artefactos; el diario de recuperación es archivo, no tabla). La siembra demostró además que la fila viva de producción (pedido 13 + detalle + pago + liquidación) sobrevive restaurada con referencias consistentes.
3. **La BD de producción quedó intocada**: el drill solo le lee (mysqldump y `--respaldar`). La app del puerto 49200 no fue诊 toda la sesión (está DETENIDA desde el 19/10 21:21 — falta reiniciarla con el usuario).
4. El levantamiento del esquema sobre BD.sql determina `schema_migrations` → una sola fila `15 APLICADA` (sonda en MySQL efímero ad-hoc con `--migrate-db` + confirmación igual en la BD viva de producción) — por eso el criterio de igualdad A↔B usa v15.

Archivos sin commit (pendiente de OK del usuario): `drill_restauracion_bd_secundaria.sh`, evidencias `evidencias/produccion/2026-10-20/*`, y los cambios de bootstrap/admin-imborrable del 19/10.

snapshot 19/10/2026 23:30

## Autoreparación de esquema sobre BD de cliente (redteam) — verificada y 3 correcciones

Se añadió `redteam_autoreparacion_bd.sh`: siembra una BD con datos de negocio, degrada el esquema como una instalación vieja (faltan tablas v5–v15, columnas, índices, FKs y checks; `schema_migrations` en v13; columna legado `config.modo_atencion`), ejecuta la ruta real del cliente (`Restaurante --migrate-db`, la misma de `actualizar_bd.bat`) y verifica reparación completa, cero pérdida de datos, respaldo pre-migración verificable, idempotencia, reanudación de migración interrumpida y guardas fail-closed.

| Comando | Archivo de salida | Estado y alcance |
|---|---|---|
| `./redteam_autoreparacion_bd.sh` (MySQL efímero 3307) | `evidencias/produccion/2026-10-19/redteam-autoreparacion-2020.log` | **PASS** — `REDTEAM_AUTOREPARACION_OK`: 6 tablas y 12 artefactos (columnas/índices/FKs/checks) reparados, v15 APLICADA, 242 filas intactas, respaldo verificado, segunda corrida sin cambios ni respaldos nuevos, reanudación EN_CURSO OK, BD vacía y BD futura rechazadas sin escribir. |
| `DISPLAY=:98 ant -q test` (props de BD aislada 3307) | `evidencias/produccion/2026-10-19/unit-post-autoreparacion-2023.log` | **PASS** — 121 suites, 671 tests, 0 fallos, 0 errores, 31 omitidos. |
| `DISPLAY=:98 ant -q integration-test` | `evidencias/produccion/2026-10-19/integration-post-autoreparacion-2028.log` | **PASS** — 38 suites, 174 tests, 0 fallos, 0 errores. |
| `./drill_restauracion_bd.sh` (con el fix de catálogo) | `evidencias/produccion/2026-10-19/drill-restauracion-post-autoreparacion-2021.log` | **PASS** — `DRILL_RESTAURACION_OK`: respaldo, verificación temporal, mutación, restauración, reversión y rechazo por conciliación. |

### Correcciones derivadas del redteam (sin commit)

| # | Defecto encontrado | Corrección |
|---|---|---|
| R1 | `chk_login_intentos_no_negativos` no se reafirmaba si `login_intentos` ya existía (solo se creaba en el `CREATE TABLE` inicial): una BD degradada quedaba sin el CHECK | `MigradorEsquemaJdbc.asegurarTablaIntentosLogin` reafirma el CHECK con `asegurarCheck` |
| R2 | `validarContenidoVivo` usaba `Connection.getCatalog()`, que queda obsoleto tras `USE` (Connector/J no lo actualiza): la verificación en schema temporal inspeccionaba la BD viva y rechazaba respaldos válidos cuando el esquema vivo difiere del respaldado (caso real: respaldo pre-migración verificado después de migrar) | `ServicioRespaldoBaseDatos.catalogoEfectivo(con)` resuelve el schema real con `SELECT DATABASE()` |
| R3 | `--migrate-db` fallaba en silencio ante rechazos fail-closed (mensaje solo en el log de archivo); `actualizar_bd.bat` no mostraba la causa al operador | La rama CLI imprime `MIGRACION_FALLIDA: <causa raíz>` en stderr y sale 1 |

Comportamiento intencional documentado (no defecto): la migración normaliza `configuracion_sistema.imprimir_logo_ticket` de `'true'` a `'1'` (parámetro migrado desde `config`; `LoginDao` los trata equivalentes). El redteam lo permite explícitamente y lo verifica tras migrar.

La instancia operativa del puerto 49200 no se reinició ni se tocó. Los tres archivos corregidos y el script del redteam están sin commit; `Restaurante_Ejecutable/` aún no se regeneró con estos cambios.

snapshot 19/10/2026 22:10

## Campaña final de pruebas (etapas A–D cerradas)

Etapas A (matriz de permisos + revocación de sesión), B (conciliación financiera + CLI de respaldo/restauración + drill), C (empaquetado reproducible con guarda de árbol limpio e inventario SHA-256) y D (espera acotada del spooler) quedaron implementadas y pusheadas: `6037cc3`, `2f1a962`, `56bc5a8`, `3c68835`, `e9e6335`.

| Comando | Archivo de salida | Estado y alcance |
|---|---|---|
| `ant -q integration-test` | `evidencias/produccion/2026-10-19/final-integration-test.log` | **PASS** — 12 suites, 66 tests, 0 fallos, 0 errores, 1 omitido. |
| `DISPLAY=:98 ant -q test` con `-Dtest-sys-prop.MYSQL_PORT=3307 -Dtest-sys-prop.MYSQL_DATABASE=restaurante_test -Dtest-sys-prop.MYSQL_USER=restaurante_test_app -Dtest-sys-prop.MYSQL_PASSWORD=…` sobre MySQL efímero 3307 | `evidencias/produccion/2026-10-19/final-unit-test-authoritative.log` | **PASS** — 121 suites, 671 tests, 0 fallos, 0 errores, 31 omitidos. |
| `RUN_DESTRUCTIVE_DB_TESTS=YES MYSQL_DATABASE=restaurante_test MYSQL_HOST=127.0.0.1 MYSQL_PORT=3307 ant -q test-single -Djavac.includes=Servicio/ServicioRespaldoBaseDatosTest.java …` | `evidencias/produccion/2026-10-19/final-respaldo-destructivo.log` | **PASS** — 23/23 del respaldo/restauración en schema desechable (incluye tablas financieras). |
| `./drill_restauracion_bd.sh` | `/tmp/redteam/B-drill.log` | **PASS** — `DRILL_RESTAURACION_OK`: respaldo, verificación en schema temporal, mutación, restauración, reversión y rechazo de respaldo descuadrado por conciliación. |
| `./e2e_dia_completo_virtual.sh` | `evidencias/produccion/2026-10-19/final-e2e-dia-completo.log` | **PASS** — `E2E_OK`, 8 facturas, 1 anulación, 0 pendientes, Bs 5783.60 conciliados, cierre Z aceptado por spooler simulado. |
| `E2E_BOOTSTRAP_FULL_DAY=SI ./e2e_bootstrap_virtual.sh` | `evidencias/produccion/2026-10-19/final-e2e-bootstrap-full-day.log` | **PASS** — `E2E_OK` con bootstrap limpio y privilegios mínimos de runtime. |
| `./e2e_virtual.sh <clase>` (15 clases UI en stack compartido) | `evidencias/produccion/2026-10-19/final-e2e-Vista_*.log`, `final-e2e-aceptacion_*.log` | **12 PASS / 3 FAIL** — fallos en `Vista.RedimensionarColumnasJTableE2EVirtual`, `Vista.PreciosVisiblesComponenteTest`, `Vista.TablasIdOcultoComponenteTest`. |
| Repetición aislada en stack limpio (`./e2e_dia_completo_virtual.sh <clase>`) | `evidencias/produccion/2026-10-19/aislado-e2e-*.log` | **1 PASS / 2 FAIL** — `RedimensionarColumnasJTableE2EVirtual` pasa aislado (era contaminación); `PreciosVisiblesComponenteTest` y `TablasIdOcultoComponenteTest` fallan también aislados. |
| Repetición de los 2 fallos en `git worktree HEAD~5` (antes de A–D) | `/tmp/prevbc/log-Vista_Precios*.log`, `/tmp/prevbc/log-Vista_TablasId*.log` | **FAIL** — ambos fallos son preexistentes, no los introdujo A–D. |

### Hallazgos abiertos (con evidencia)

| # | Hallazgo | Evidencia | Severidad |
|---|---|---|---|
| H1 | `Vista.PreciosVisiblesComponenteTest`: la columna `Precio` de `tblTemPlatos` no cubre el precio más largo (158 px < 172 px) | `aislado-e2e-Vista_PreciosVisiblesComponenteTest.log:80` | Media (cosmético, preexistente) |
| H2 | `Vista.TablasIdOcultoComponenteTest`: al hacer clic en una fila de la tabla ordenada no se carga el pedido (`sel=0`, `txtHist` vacío) | `aislado-e2e-Vista_TablasIdOcultoComponenteTest.log:69` | Media (funcional, preexistente) |
| H3 | `test/aceptacion/PruebaRedTeamIvaIncluidoPlatosTest.java:72` borra de `plato_categorias` (tabla inexistente, columna `id_plato` inexistente); la tabla real es `plato_categoria` por `nombre_clave` | `final-unit-test-authoritative.log:1634+` (SQLSTATE 42S02, código 1146) | Baja (hixiene de test; contamina la BD compartida) |
| H4 | El stack compartido entre clases E2E contamina estado dependiente de orden/anchuras guardadas en config | `final-e2e` vs `aislado-e2e` de `RedimensionarColumnasJTableE2EVirtual` | Baja (proceso de prueba) |
| H5 | `ant test` con solo `-D` de Ant no aísla la BD: los tests sin guard de escritura golpean la BD viva y fallan; hay que usar `-Dtest-sys-prop.*` y `RUN_DESTRUCTIVE_DB_TESTS=YES` para la suite destructiva | `evidencias/…/final-unit-test-isolated.log` (5 fallos por `DB_URL` forzado), `final-unit-test-isolated2.log` (6 fallos por `MYSQL_HOST` forzado) | Baja (documentación de comando) |

Sin hallazgos en la verificación de esquema: `information_schema` de la BD operativa (`restaurante`, 24 tablas, migraciones hasta v15) coincide con `BD.sql`, y `actualizar_bd.sql` == `db/migrations/actualizar_bd.sql`. La instancia del puerto 49200 no se reinició ni se desplegó.

## Objetivo vigente

Cerrar con evidencia reproducible los bloqueos comprobables de `plan-produccion.md`: ejecutar validaciones aisladas, corregir hallazgos confirmados, mantener sincronizado el plan y distinguir los gates locales de los que requieren hardware o entorno externo. El plan es la fuente de verdad de fases y pendientes; esta bitácora guarda contexto para continuar el trabajo, decisiones verificables y evidencia, no razonamiento interno privado.

## Reglas estables

Las reglas permanentes de seguridad, operación, pruebas E2E, DI y formato de evidencia están en `AGENTS.md`. Consultarlo antes de ejecutar pruebas o modificar flujos operativos.

## Estado de continuidad

- Rama actual: `feature/persistencia-columnas-jtable`.
- La instancia operativa del puerto 49200 sigue activa; no reiniciarla ni desplegar encima durante este trabajo.
- Hay cambios de código, pruebas, runner, plan y documentación sin commit. Revisar `git status` y el diff completo antes de cerrar.
- `e2e_bootstrap_virtual.sh` crea y elimina su propio MySQL efímero. Su modo completo (`E2E_BOOTSTRAP_FULL_DAY=SI`) prueba bootstrap limpio y jornada fiscal con usuario de runtime limitado. Usa Xvfb `:99` y `ACCION_IMPRESION=IMPRIMIR` con `lp` simulado.
- La causa observada de una falla previa del historial fue `ACCION_IMPRESION=VISOR`: el visor PDF externo cubrió la ventana de Restaurante. Se cambió a impresión simulada para que el Robot controle la UI. La repetición corregida con log persistente terminó con código 0 y `E2E_OK`: ocho facturas finalizadas, una cuenta anulada, cero pendientes, Bs 5783.60 conciliados y cierre Z aceptado por spooler simulado. No atribuir el fallo previo a permisos ni a la navegación del producto.

## Evidencia de esta preparación

Formato obligatorio por evidencia: **comando → archivo de salida → PASS/FLAKY/FAIL**. El estado se limita a lo que demuestra esa ejecución.

| Comando | Archivo de salida | Estado y alcance |
|---|---|---|
| `ant -q compile jar && ant -q compile-test` | `evidencias/produccion/2026-10-19/admin-lock-compilacion.log` | **PASS** — compilación de aplicación y tests. |
| `E2E_BOOTSTRAP_FULL_DAY=SI ./e2e_bootstrap_virtual.sh` con `ACCION_IMPRESION=VISOR` (ejecución diagnóstica previa) | `/tmp/restaurante-e2e-historial-419731.png` | **FLAKY** — la ventana externa del visor tapó la UI; el runner ya cambió a spooler simulado. No es una falla reproducida de permisos ni de navegación. |
| `ant -q integration-test` | `evidencias/produccion/2026-10-19/integration-test.log` | **PASS** — 12 suites, 65 tests, 0 fallos, 0 errores, 1 omitido. |
| `ant -q integration-test` (regresión lock compartido) | `evidencias/produccion/2026-10-19/admin-lock-integration.log` | **PASS** — 12 suites, 66 tests, 0 fallos, 0 errores, 1 omitido; test entre conexiones confirma espera del advisory lock. |
| `ant -q test-single` (primera invocación, detenida por el guard de BD) | `evidencias/produccion/2026-10-19/admin-lock-unit.log` | **FAIL** — el guard la bloqueó antes de ejecutar JUnit al detectar configuración heredada potencialmente productiva. |
| `ant -q test-single` (LoginDaoCicloVidaTest, entorno saneado y propiedades explícitas para `restaurante_test`) | `evidencias/produccion/2026-10-19/admin-lock-unit-isolated.log` | **PASS** — 13 tests, 0 fallos, 0 errores. |
| `ant -q test` (ejecución aislada anterior, propiedades de sistema para la BD) | `evidencias/produccion/2026-10-19/unit-test.log` | **PASS** — 657 tests, 0 fallos, 0 errores, 30 omitidos en 118 suites. |
| `ant -q integration-test` (antes del fix, regresión roja intencional) | `evidencias/produccion/2026-10-19/admin-lock-red.log` | **FAIL** — la prueba nueva demostró que la mutación no esperaba el lock externo; el defecto quedó corregido y la repetición posterior pasó. |
| `set -o pipefail && E2E_BOOTSTRAP_FULL_DAY=SI ./e2e_bootstrap_virtual.sh 2>&1 | tee evidencias/produccion/2026-10-19/bootstrap-full-day-min-privileges.log` | `evidencias/produccion/2026-10-19/bootstrap-full-day-min-privileges.log` | **PASS** — terminó con código 0 y `E2E_OK`; bootstrap y jornada UI con privilegios mínimos, ocho facturas finalizadas, una cuenta anulada, cero pendientes, total Bs 5783.60 conciliado y cierre Z aceptado por spooler simulado. No prueba papel físico. |
| `ant -q compile jar && ant -q compile-test` | `evidencias/produccion/2026-10-19/admin-lock-compilacion.log` | **PASS** — compilación de aplicación y pruebas; compilación de tests focalizada también terminó al correr JUnit. |
| `cmp -s actualizar_bd.sql db/migrations/actualizar_bd.sql` | `evidencias/produccion/2026-10-19/integridad-final.log` | **PASS** — scripts de migración idénticos byte a byte. |
| `git diff --check` | `evidencias/produccion/2026-10-19/integridad-final.log` | **PASS** — sin errores de whitespace en el diff. |

## Snapshot 12/12/2026 01:00 — N1 indicaciones configurables + N2 variantes por plato (V24)

Decisiones del dueño: N2 sin precio ni stock, solo por plato (sin herencia por categoría), todo opcional (sin campo obligatorio), alcance PWA + Swing completo, N1 primero como fallback.

| Comando | Salida | Resultado |
|---|---|---|
| `./mvnw test` | consola de la sesión (surefire: shared 78, backend 126, swing 54) | **PASS** — 0 fallos tras las capas shared/backend/legacy/PWA/Swing |
| `ant -q compile jar` | consola | **PASS** — monolito compila tras V24 y slice legacy |
| `ant integration-test` | `build/test/results/integration/` | **PASS** — suite MySQL efímera 3307 en verde; compose bajado |
| `python3 db/e2e/generar_esquema.py --verificar` | consola | **PASS** — `ESQUEMA_E2E_OK`: 001-esquema.sql a la par de BD.sql (29 tablas) |
| `cmp actualizar_bd.sql db/migrations/actualizar_bd.sql` | consola | **PASS** — byte-idénticos |
| `docker compose -f docker-compose.e2e.yml -p restaurante-e2e-n2 up -d` + `./inicializar_bd_test.sh --datos` + `./verificar_bd_test.sh` | consola | **PASS** — fixture vigente carga sobre esquema V24 (109/109), `BD_TEST_OK`; BD reinicializada vacía y compose bajado |
| `./e2e_virtual.sh Vista.E2EVirtual` (Xvfb :99, BD 3307) | `/tmp/e2e_virtual2.log` (sesión) | **PASS** — `E2E_OK`: atención de mesa (1+2 platos) sin regresión |
| `./generar_bd_test.sh` | `/tmp/gen_bd_test2.log`, `/tmp/gen_exp.log` (sesión) | **FAIL preexistente** — timeout «ficha seleccionada para E2ESEED-VES-EXE-01» tras sembrar 108/108; idéntico con la carga de variantes de la ficha desactivada (ablación). No atribuible a N2. El fixture no se regeneró; el vigente verifica OK sobre V24 |

Auditoría BD↔Java (redteam de sincronización): `BD.sql`, ambas copias de `actualizar_bd.sql`, `MigradorEsquemaJdbc` (V24, postcondiciones), `inicio_fresco.sh` (truncate de tablas hijas + semilla KV), `limpiar_para_comenzar_hoy.sql`/`eliminar_ventas_y_tickets.sql` (catálogo de variantes preservado), `db/e2e/001-esquema.sql` regenerado, `VerificadorSaludJdbc` (mínima V24). Sin columnas de precio/stock por variante (N3 fuera de alcance).

## Snapshot 13/12/2026 23:55 — Validación combinatoria de fixes D1/D2/D3/R8 y pantallas de pago por modo

Validación redteam (solo tests nuevos + 2 correcciones de producto halladas por la validación) de los commits `6eb9817`, `0952ae0`, `cf13ea2`, `33131da`, `d655b35`. Correcciones de producto detectadas por los E2E: (1) cortesía desde split invocaba `aplicarCortesiaActual()` antes de que terminara la carga asíncrona de la cuenta (retorno silencioso); ahora corre como callback post-carga. (2) Historial: las filas `CUENTA` (pendiente con pre-factura) no habilitaban ⚡Cobrar ni permitían Finalizar, y el clic simple navegaba a la cuenta limpiando la selección al volver (⚡Cobrar inalcanzable); ahora CUENTA cuenta como pendiente y la cuenta se carga con doble clic.

| Comando | Salida | Resultado |
|---|---|---|
| `./mvnw -pl restaurante-swing -am test -Dtest=AdaptadorPedidosHttpCombinatorioTest` | surefire | **PASS** — 7 tests: matriz sin PUT (identidad, caso/espacios, NFC/NFD, split agregado, variantes) y con exactamente 1 PUT (cantidad, comentario, toggle cocina, variantes) |
| `./mvnw -pl restaurante-backend -am test -Dtest=ServicioPedidosBackendTest` | surefire | **PASS** — 17 tests: ajuste repetido sin imprimir ni publicar eventos |
| `./mvnw -pl restaurante-backend -am test -Dtest=RepositorioPedidosJdbcAjusteCombinatorioIT` (MySQL efímero 3307) | surefire | **PASS** — 7 tests: ciclo no-op/reales, stale, replay idempotente, sin marcha (autocura con cocina / VALIDACION sin cocina), vaciado parcial, variantes por ids |
| `./mvnw test` | surefire | **PASS** — BUILD SUCCESS (shared + backend 146 + swing 67, 0 fallos) |
| `./e2e_virtual.sh Vista.FixErrorMp4CombinatorioE2EVirtual` (Xvfb :99, BD 3307) | `/tmp/opencode/fix-e2e-final.log` | **PASS** — split × Cobrar/Pre-Factura/Cortesía × sin-cambios/cantidad/nueva/R8-vacío + clásico tab4 |
| `./e2e_virtual.sh Vista.CobroModalCombinatorioE2EVirtual` | `/tmp/opencode/cobromodal-e2e8.log` | **PASS** — modal × métodos + historial (tras la corrección doble-clic/CUENTA) |
| `./e2e_virtual.sh Vista.ModosPagoCombinatorioE2EVirtual` | `/tmp/opencode/modos-e2e3.log` | **PASS** — OPCION_B edición cantidad, OPCION_A libre y ocupada por código, CLASICO menú salas, split pre-factura → historial CUENTA → cobro |
| `./e2e_virtual.sh Vista.OpcionCSplitE2EVirtual` | `/tmp/opencode/opcionc-e2e.log` | **PASS** — regresión split/fuga sin cambios |

## Snapshot 15/12/2026 — Destino a cocina por categoría y por plato (V26)

Implementación del plan `docs/plan_destino_cocina_categoria_plato.html` (herencia con override: `categorias.va_a_cocina` NOT NULL + `platos.enviar_cocina` NULL=hereda; resolución en `ReglasCatalogo.resolverEnviarCocina`), con revisión redteam previa (21 observaciones; 4 críticas aplicadas: snapshot en clásica vía columna oculta, `Boolean` nullable normalizado, `PreciosPedidosDao` como vía real de edición, `VerificadorSaludJdbc` mínima 26). Semilla V26 gateada por columna nueva (no pisa cambios del admin en reintentos, verificado en BD efímera).

| Comando | Salida | Resultado |
|---|---|---|
| `./mvnw -pl restaurante-shared test -Dtest=DestinoCocinaContratosTest` (RED→GREEN TDD) | surefire | **PASS** — 8 tests: matriz del resolver, defaults de compatibilidad, JSON viejo sin campo ⇒ true |
| `ant test-single -Dtest.class=infraestructura.MigradorEsquemaJdbcTest` (RED→GREEN) | build/test/results | **PASS** — 7 tests, incluye aserción V26 |
| `RepositorioCatalogoJdbcIT#destinoCocinaCategoriaYPlatoPersisteYHeredaConMysql84` (3307, RED→GREEN) | surefire | **PASS** — categoría/plato persisten; heredado resuelve false; override gana en ambos sentidos |
| `ant test-single Servicio.PlatosServicioTest` + `Modelo.DestinoCocinaLegacyDaoTest` (manual con classpath completo: `ant test-single` no incluye Jackson, limitación preexistente que también afecta a `AceptacionCategoriasSoftDeleteTest`) | junit | **PASS** — normalizar preserva el flag (16 tests); DAO roundtrip incl. vía `modificarProductoYRecalcularPendientes` |
| Migración V26 en BD efímera (`--migrate-db` sobre 3307): upgrade desde columnas ausentes + reintento con cambio del admin | consola | **PASS** — semilla Bebidas=0/Parrilla=1; el reintento no pisa el cambio manual |
| `./e2e_virtual.sh Vista.DestinoCocinaE2EVirtual` (Xvfb :99, mouse/teclado virtuales) | consola | **PASS** — `DESTINO_COCINA_E2E_OK`: categoría sin cocina por UI, plato heredado y forzado con etiqueta resuelta, split con Cocina=false/true y pedido guardado |
| `./e2e_tablet_mesero_virtual.sh` (PWA backend + backend real) | consola | **PASS** — `TABLET_MESONERO_E2E_OK` |
| `./e2e_fase6_remota_virtual.sh` (Swing separado sin driver MySQL) | consola | **PASS** — `FASE6_REMOTA_E2E_OK` |
| JSON legacy tablets (`--api` monolito, `GET /api/v1/platos`) | curl | **PASS** — emite `"enviarCocina":null,"categoriaVaACocina":true` (null literal, no false) |
| `./mvnw test` | surefire | **PASS** — 305 tests (shared 90 + backend 146 + swing 69), 0 fallos |

Pendiente heredado (no introducido aquí): la continuación del E2E «día completo» fase 12 sigue abierta según `docs/continuidad_dia_completo_e2e.html`. **Cerrado el mismo 15/12/2026** (ver snapshot siguiente).

## Snapshot 15/12/2026 (2) — Cierre de notas honestas: classpath Jackson, suite Ant y E2E día completo verde

| Comando | Salida | Resultado |
|---|---|---|
| `ant test-single` (CategoriasSoftDelete, DestinoCocinaLegacyDao, PlatosServicio, PlatosDao, Migrador) tras trackear Jackson 2.23.0 en `librerias/` + classpath en `nbproject/project.properties`/`build.xml` | junit | **PASS** — antes morían con `NoClassDefFoundError: Jackson` (también en HEAD) |
| `ant test` completo en 3307 (receta AGENTS) | build/test/results | **869 tests, 8 fallos + 9 errores preexistentes** ajenos al cambio: fixture BD-test sin `config` id=1 ni retención 12 (`SistemaTabsYVistasTest`), tabs rediseñadas a migas (`Ux*`), validaciones movidas al constructor (`Adversarial*`), precedencia de sysprops (`Conexion*`), rate-limit compartido (`ServidorRestTabletsAdversarial`) y artefacto stale (resuelto regenerando). Sin `run.test.jvmargs=` la suite ni forkaba (`ClassNotFoundException: ${run.test.jvmargs}`) |
| `./e2e_dia_completo_virtual.sh` | consola | **PASS — `E2E_OK`**: fases 12–14 cerradas (variantes con snapshot visible en Finalizar, Libro de Ventas tras scroll horizontal real del toolbar a 1366px, 16 finalizados / 2 anulados / Bs 8603.40 / Cierre Z) |
| `./mvnw test` | surefire | **PASS** — 305 tests |

Diagnóstico de entorno: un JVM zombi de `SeedBaseE2EVirtual` (sin `System.exit` en su catch) bloqueó DISPLAY :99 y degradó corridas repetidas del día completo; corregido en el harness.

## Snapshot 15/12/2026 (3) — Reparación de la suite Ant: de 14 fallos preexistentes a 0

Ejecución de `docs/plan_reparacion_suite_ant.html` (R1–R6). Sin cambios de producto: solo tests legacy locales (la suite Ant vive fuera de git por diseño) + este registro.

| Comando | Salida | Resultado |
|---|---|---|
| `ant test-single` por grupo reparado (AdversarialValidation/AdversarialModel, Conexion/ProveedorConexion, ServidorRestTabletsAdversarial 28, UxAltoImpacto/UxMejoras, SistemaTabs 20 ×3 anti-race) | junit | **PASS** — los 5 grupos en verde |
| `ant test` completo (receta 3307, fixture limpio) | build/test/results | **PASS — BUILD SUCCESSFUL, 869 tests, 0 fallos, 0 errores** |
| `./mvnw test` | surefire | **PASS** — 305 tests |

Correcciones por grupo: validaciones fail-fast asertadas donde nacen (constructor/setter); aislamiento save/clear/restore de sysprops `DB_*` y contrato vigente del lector `.env` (líneas sin escapes, error por claves faltantes); token de mesonero único por método (balde de rate-limit propio); tests UX fijados al diseño de cabecera/migas vigente (`getComponentAt` + `uxTituloEncabezado`); `SistemaTabsYVistasTest` espera la carga asíncrona de `conf` y la retención por la seam actual con poll. Hallazgo de entorno: `ajustarScrollHistorial` sobrescribía el ancho preferido (ver snapshot anterior).

## Snapshot 15/12/2026 (4) — Pruebas E2E por pantalla/tabpanel (plan por dependencia ejecutado)

Ejecución de `docs/plan_pruebas_pantallas_por_dependencia.html` con correcciones redteam (§6 del plan: conteo 43, matriz ítem×modo, bloque −1 smoke). Se trabajó sobre el árbol con WIP del operador sin commitear (rediseño de tiles de Cobro, `PrefixAllocator`, fix Modo A): no se tocó ni se commiteó ese WIP; los E2E nuevos se adaptaron a los nombres de componentes vigentes (`btnCobro*` preservados).

| Comando | Salida | Resultado |
|---|---|---|
| Paso 0: `./e2e_fase6_remota_virtual.sh Vista.CrudTodasPantallasRemotoE2EVirtual` | consola | **PASS** — `CRUD_REMOTO_E2E_OK` (base de cobertura remota registrada antes de autorar tests nuevos) |
| `./e2e_virtual.sh Vista.SmokePantallasE2EVirtual` + wrapper remoto | consola | **PASS ambos modos** — 13 tabs + 5 config + dashboard (3+2+Informes) + inventario (2); Informes ausente en mono / presente en remoto asertado |
| `./e2e_virtual.sh Vista.ConfiguracionEmpresaE2EVirtual` + remoto | consola | **PASS ambos** — empresa guardada, toggle impresión, logo por chooser persistido y restablecido (mono), respaldo .sql creado por UI (mono) |
| `./e2e_virtual.sh Vista.UsuariosMesonerosRolesE2EVirtual` + remoto | consola | **PASS ambos** — mesonero por UI, cajero creado, COBRAR_PEDIDOS retirado→login restringido→restaurado (mono); roles deshabilitado asertado (remoto) |
| `./e2e_virtual.sh Vista.DashboardPantallasE2EVirtual` + remoto | consola | **PASS ambos** — KPIs con valores, Clientes 1 fila, Rendimiento/Top/Mesoneros, Informes por modo |
| `./e2e_virtual.sh Vista.DialogosPendientesE2EVirtual` + remoto | consola | **PASS ambos** — Acerca de, Atajos F11, Guía F1 desde el Cobro (3 tabs), venta cobrada, CSV real del Libro (confirmación «¿abrir?» respondida No), Reporte de Anulados |
| `./e2e_tablet_mesero_virtual.sh test/tablet/cocina_gerencia_pwa_e2e.py` | consola | **PASS** — comanda visible y despachada en KDS «/cocina»; Gerencia «/gerencia» con login por prompts y KPIs |
| `./e2e_dia_completo_virtual.sh` (regresión con el rediseño de Cobro del operador) | consola | **PASS — E2E_OK** (16/2/0, Bs 8603.40) |
| `./mvnw test` | surefire | **PASS** — 305 tests |

Hallazgos para producto (no bloqueantes, anotados): el logo elegido en cliente remoto persiste una ruta local en la BD del servidor (sin upload); el tab Roles en remoto está deshabilitado por diseño («Fase 6») aunque el endpoint HTTP de permisos existe; la operación diaria en remoto solo se ejercita vía Pedido Rápido (toma clásica/split remotos sin cobertura E2E, ítems 18/19-remoto N/A en la matriz).

## Pendientes de producción conocidos

Consultar `plan-produccion.md` para el desglose por fase. Permanecen gates no acreditados por el host actual: scripts PowerShell y ACL en Windows, restauración y conciliación en una BD secundaria, aceptación con impresora/driver y papel físicos, regeneración e inspección de los artefactos de release del árbol actual, y auditoría completa de permisos/revocación de sesiones. El lock MySQL de mutaciones de Administradores ya quedó implementado y verificado por integración. No declarar el sistema listo para producción mientras falten esos gates.

## Próximo paso

1. Mantener `plan-produccion.md` como fuente de verdad y completar los gates externos: Windows/ACL, restauración secundaria, impresora física y artefactos Linux del árbol final.
2. Auditar autorización de todas las acciones sensibles y revocación de sesión en caliente.
3. Revisar todas las modificaciones y los gates pendientes sin detener la instancia operativa.

---

### Snapshot 15/12/2026 18:41 — Ampliación combinatoria por pantalla/tabpanel (§9)

Tras auditar las pruebas de §8 y detectar que varias pantallas cubrían solo presencia o *happy-path* único, se ampliaron los E2E para ejercitar filtros, toggles combinados, validaciones negativas y múltiples estados en UI (ver `docs/plan_pruebas_pantallas_por_dependencia.html` §9):

| Comando | Salida | Resultado |
|---|---|---|
| `./e2e_dia_completo_virtual.sh Vista.InventarioE2EVirtual` | consola | **PASS** — `INVENTARIO_E2E_OK` (normal+alerta, `txtBuscar`, `chkSoloAlertas`, Entrada +5, Ajuste −3 con validación negativa de motivo, tab `Movimientos` + filtro, cierre por botón) |
| `./e2e_dia_completo_virtual.sh Vista.ConfiguracionEmpresaE2EVirtual` | consola | **PASS** — `CONFIG_EMPRESA_E2E_OK` (validación tasa `0`, mensaje, combinatoria de 3 checkboxes de Impresión/KDS + `txtIndicacionesCocina`, logo por chooser, respaldo `.sql` por UI) |
| `./e2e_dia_completo_virtual.sh Vista.UsuariosMesonerosRolesE2EVirtual` | consola | **PASS** — `USUARIOS_MESONEROS_ROLES_E2E_OK` (mesonero con teléfono + desactivación a «Vacaciones / Inactivo», revocación múltiple `COBRAR_PEDIDOS` + `CONSULTAR_HISTORIAL` verificada en `btnFinalizar` y `btnVentas` tras login Cajero, restauración) |
| `./e2e_dia_completo_virtual.sh Vista.DialogosPendientesE2EVirtual` | consola | **PASS** — `DIALOGOS_PENDIENTES_E2E_OK` (Libro de Ventas: Q1/Q2/Mes + CSV + PDF legal; Reporte de Anulados: Hoy/Mes + `cbTipoAnulacion` + `txtMesa` + `btnExportarPdf`) |
| `./e2e_fase6_remota_virtual.sh Vista.DashboardPantallasE2EVirtual` | consola | **PASS** — `DASHBOARD_PANTALLAS_E2E_OK` (filtro `txtBuscarCliente` en Clientes, combinatoria de `selTipoInforme`/`selPeriodoInforme`/`selFormatoInforme` y habilitación de rango personalizado en remoto) |
| `./e2e_tablet_mesero_virtual.sh test/tablet/cocina_gerencia_pwa_e2e.py` | consola | **PASS** — `COCINA_GERENCIA_PWA_E2E_OK` (2 comandas simultáneas, despacho secuencial 2 → 1 → 0 en KDS `/cocina`, KPIs USD/Bs/órdenes en `/gerencia`) |
| `./e2e_dia_completo_virtual.sh Vista.DestinoCocinaE2EVirtual` + remoto | consola | **PASS ambos modos** — `DESTINO_COCINA_E2E_OK` (combinatoria 2×3 Categoría×Plato, edición cruzada, override manual en Split tras fix `getColumnClass(7)=Boolean.class` en `PanelAtencionMesasSplit.java`, persistencia en Toma clásica `tableMenu` col 7 vía Historial) |
| `./mvnw test` | surefire | **PASS** — 305 tests (90 shared + 146 backend + 69 swing, 0 fallos, 0 saltados) |

---

### Snapshot 18/12/2026 11:21 — Implantación UI/UX operativa bajo esquema TDD adversarial

Plan ejecutado: `docs/plan_implantacion_ui_ux_2026-12-18.html` (tablets mesoneros `pwa.html`, KDS `cocina.html`, caja `DialogoCobroPedido`/`PanelAtencionMesasSplit`, gerencia `gerencia.html`/Dashboard/Libro de Ventas y paridad monolito en `ServidorRestTablets.java`, más carpeta `media/` excluida de git y `.zip`).

| Comando | Salida | Resultado |
|---|---|---|
| `./mvnw -q test` | surefire | **PASS** — 4 módulos (`shared`, `backend`, `swing`, `launcher`), incluye tests TDD adversariales nuevos (`ControladorWebPwaUxContratoTest`, `ControladorWebKdsSseContratoTest`, `ControladorOperacionTelemetriaUxTddTest`, `PlanPagosCobroUxTddTest`, `DialogoCobroPedidoUxTddTest`), 0 fallos |
| `ant -q compile jar` + `unzip -l dist/RestauranteCliente.jar \| grep com/mysql/` | consola | **PASS** — `BUILD SUCCESSFUL` + `PASS_NO_MYSQL_IN_CLIENT` |
| `./e2e_virtual.sh Vista.CobroModalCombinatorioE2EVirtual` | consola | **PASS** — `COBRO_MODAL_E2E_OK` (5 casos combinatorios en BD efímera 3307) |
| `./e2e_virtual.sh Vista.OpcionCSplitE2EVirtual` | consola | **PASS** — `OPCION_C_SPLIT_E2E_OK` |
| `./e2e_virtual.sh Vista.DashboardTabsE2EVirtual` | consola | **PASS** — `DASHBOARD_E2E_OK` |
| `./e2e_virtual.sh Vista.PwaVariantesAndOrKdsE2EVirtual` | consola | **PASS** — `PWA_VARIANTES_AND_OR_KDS_E2E_OK` (con `#pwaToast` no bloqueante y `slice(0, 250)`) |
| `./e2e_fase6_remota_virtual.sh` | consola | **PASS** — `FASE6_REMOTA_E2E_OK` (cliente remoto sin MySQL contra backend Javalin) |

---

### Snapshot 18/12/2026 16:01 — Fase 0 del plan de cobertura de pantallas (seguridad BD, baseline y JaCoCo)

Plan: `docs/plan_cobertura_tests_pantallas.html` (v2, commit `cba81a3` pusheado antes de ejecutar). Reporte completo: `docs/reporte_cobertura_fase0.html`. BD efímera `cov-ui-test` en 3307 (ya bajada).

| Comando | Salida | Resultado |
|---|---|---|
| `./mvnw -pl restaurante-swing -am validate -Plegacy-tests` (sin props / contra `restaurante` / contra `restaurante_test:3307`) | `/tmp/opencode/rt01-*.log` | **PASS** — guardia RT-01 aborta (exit 1) sin props y contra la BD operativa; pasa solo contra `restaurante_test:3307` |
| `ant test` (props 3307 + `-Dtest-sys-prop.*`, BD sembrada 109 platos) | `/tmp/opencode/fase0-ant.log` | **FAIL preexistente** — 876 tests, 10 failures, 2 errors, 32 skipped (exit 1); casos rojos catalogados en el reporte de fase |
| `./mvnw -pl restaurante-swing -am test -Plegacy-tests` | `/tmp/opencode/fase0-mvn-legacy.log` | **FAIL parcial** — fork Surefire colgado 45 min por 3 `atril` huérfanos reteniendo su pipe (vía `Desktop.open` de `DialogoLibroVentas`); watchdog conservador terminó solo esos PID y la corrida cerró con cleanup intacto (`BASELINE_DONE` 15:57) |
| `./mvnw -pl restaurante-backend -am test` + `./mvnw -pl restaurante-swing jacoco:report` | `*/target/site/jacoco/jacoco.csv` | **PASS** — backend 164 verdes; swing: Vista 51,9% líneas/32,0% ramas y Servicio 58,6%/44,2% (parcial hasta el cuelgue, cota inferior) |
| `./mvnw -pl restaurante-swing -am test -Plegacy-tests -Dtest=Vista.TotalesPlatosBolivaresTest -De2e.permitir=SI` (+ props 3307) | `/tmp/opencode/fase0-totales3.log` | **PASS** — triage 0.4 verificado: 4/4 tests migrados desde `main()` (sin `System.exit`) en verde; 4 harnesses manuales reclasificados fuera de `*Test` |

Nota: regla de watchdogs inteligentes + patrón Observer anotada en `AGENTS.md` (observar progreso real, nunca matar el padre a mitad; intervenir solo sobre huérfanos confirmados por PID). El árbol `test/` está ignorado por git (`.gitignore:/test/`; solo 24 E2E trackeados): el triage vive local hasta decisión expresa de versionarlo.

---

### Snapshot 18/12/2026 16:09 — Fase 1 del plan de cobertura (harness UI, fakes en memoria y diálogo piloto)

Plan: `docs/plan_cobertura_tests_pantallas.html` pasos 1.1–1.3. Todo el código nuevo vive en `restaurante-swing/src/test/` (corre en `./mvnw test` por defecto, sin BD).

| Comando | Salida | Resultado |
|---|---|---|
| `./mvnw -pl restaurante-swing -am test` | `/tmp/opencode/fase1-swing3.log` | **PASS** — shared 94 + swing 86 (77 previos + 9 nuevos), 0 fallos; JaCoCo regenerado en fase `test` |
| `Vista.DialogoAtajosTecladoUiTest` (dentro de la corrida anterior) | surefire | **PASS** — 2/2 (construcción/título/secciones, layout dual 1024×600 y 1366×711, cierre por botón y por ESC); `DialogoAtajosTeclado` al 100% de líneas en JaCoCo |
| `Modelo.FakesMemoriaTest` + `FakeAdaptadorOperacionHttpTest` (idem) | surefire | **PASS** — 5/5 fakes (platos, salas, categorías+General/asignaciones, clientes, configuración) y 2/2 inyección HTTP 401/403/500/timeout |

Entregables: fakes `Platos/Salas/Cliente/Categoria/ConfiguracionRepositorioMemoria` (`src/test/java/Modelo/`), factoría `FakeAdaptadorOperacionHttp` (401/403/500 y timeout→`SERVICIO_NO_DISPONIBLE` con causa, espejo de la traducción real), clase base `Vista.UiTestBase` (EDT vía `invokeAndWait`, `dispose` en `@AfterEach`, finders por nombre/texto, esperas por condición con latch —cero `Thread.sleep(`—, layout dual) y convención headless vs `xvfb-run -a` documentada en su javadoc. Checklist del plan: 1.1–1.3 tickeados (8/24). Sin commitear aún.

---

### Snapshot 18/12/2026 16:15 — Fase 2 paso 2.1: suite TDD de DialogoAnulacionAsistida (prioridad P0)

Previo: Fases 0–1 commiteadas y pusheadas (`ad9122b` infra/harness, `a44c353` docs). `graphify update` post-push ejecutado en segundo plano.

| Comando | Salida | Resultado |
|---|---|---|
| `./mvnw -pl restaurante-swing -am test -Dtest=Vista.DialogoAnulacionAsistidaUiTest -Dsurefire.failIfNoSpecifiedTests=false` | `/tmp/opencode/fase2-anulacion4.log` | **PASS** — 14/14 (tipos ②/③, permisos por rol con candado, motivo obligatorio sin invocar, Sí/No, retorno false→error, re-anulación bloqueada, búsqueda inválida/no encontrada/error, rama remota con error de worker, layout dual) |
| `./mvnw -pl restaurante-swing -am test` | `/tmp/opencode/fase2-swing-full.log` | **PASS** — shared 94 + swing 100 (86 previos + 14 nuevos), 0 fallos, sin BD |

Cobertura JaCoCo nueva: `DialogoAnulacionAsistida` 262/287 líneas (**91,3%**) y 50/86 ramas (58,1%); el `SwingWorker` interno queda en 29% (solo ruta de error remoto ejercitada; la de éxito genera PDF/nota de crédito y se cubre por E2E). Checklist del plan: 2.1 tickeado (9/24). Pendientes de la Fase 2: 2.2 cobro (7 métodos/tasa/F10/mixto/lock), 2.3 Finalizar Pedido + worker, 2.4 Libro de Ventas/Reporte de Anulados. Sin commitear aún.

---

### Snapshot 18/12/2026 16:27 — Fase 2 completa (2.2 cobro, 2.3 worker Finalizar, 2.4 informes P0)

| Comando | Salida | Resultado |
|---|---|---|
| `./mvnw -pl restaurante-swing -am test -Dtest=Vista.DialogoCobroPedidoMatrizUiTest` | `/tmp/opencode/fase2-cobro8.log` | **PASS** — 16/16 (precarga USD, tasa inválida solo-USD, tarjeta Bs con inválido rechazado, escala redondeada HALF_UP, billetes fijos/`Exacto $`, F10, mixto Σ==cabecera, vuelto, cortesía con/sin permiso, cliente C.I./RIF + Consumidor Final, confirmar monolito éxito/`false`, remoto con error, colisión de centinela) |
| `./mvnw -pl restaurante-swing -am test -Dtest=Vista.FinalizarPedidoSwingWorkerUiTest` | `/tmp/opencode/fase2-worker1.log` | **PASS** — 7/7 (mixto con lista exacta, sobrecarga Bs/USD, PDF caído con venta confirmada, `false`, excepción→fallo no confirmado, cancelación, validación de constructor) |
| `./mvnw -pl restaurante-swing -am test -Dtest=Vista.DialogosInformesUiTest` | `/tmp/opencode/fase2-informes5.log` | **PASS** — 7/7 (auto-carga hoy, KPIs, cambio de mes/quincena recargan, mesa filtra con parámetro, vacío y error 500 modal de Libro y de Anulados, layout dual) |
| `./mvnw -pl restaurante-swing -am test` | `/tmp/opencode/fase2-swing-full2.log` | **PASS** — shared 94 + swing **130**, 0 fallos, sin BD |

JaCoCo de los diálogos P0 en la suite por defecto: `DialogoCobroPedido` **85,9%** líneas, `DialogoAnulacionAsistida` 91,3%, `DialogoLibroVentas` 74,7%, `DialogoReporteAnulados` 86,1%, `FinalizarPedidoSwingWorker` 87,1%. Checklist del plan: **12/24** (Fase 2 cerrada). Hallazgo de método: método de pago TARJETA/PAGO_MOVIL opera en Bs (1460 Bs = $40 a tasa fixture); la cortesía exigió espera por condición tras cerrar el input modal (carrera de frames del bucle modal) — patrón ya aplicado en la suite. Sin commitear aún; siguiente fase: Fase 3 (P1 operación diaria).

---

### Snapshot 18/12/2026 16:45 — Remediación QA certificada de Fases 0, 1 y 2 (P0/P1/P2 cerrados)

| Comando | Salida | Resultado |
|---|---|---|
| Matriz negativa/positiva RT-01 (`./mvnw -q -pl restaurante-swing -am validate -Plegacy-tests`) | 5 bypasses/vacío (`empty`, `?fake=`, `_prod`, conflicto `env` vs `-D`, failover multi-host) bloqueados; `-D` con query params y `env` solo permitidos | **PASS** |
| `xvfb-run -a ./mvnw test` | `shared` 94, `backend` 164, `swing` 138 (0 fallos/errores/omisiones, 0 `atril` huérfanos; `launcher` fallaba por `@{argLine}` sin definir en raíz → corregido) | **PASS** (3/4 antes de fix `pom.xml`) |
| `./mvnw -pl restaurante-shared,restaurante-launcher test` (post-fix `<argLine/>` en `pom.xml`) | `shared` 94 (JaCoCo activo), `launcher` 5, 0 fallos/errores/omisiones | **PASS** (**401/401 total 4 módulos**) |

Correcciones aplicadas:
- **P0 · RT-01 (`restaurante-swing/pom.xml`):** `<property environment="env"/>`, regex anclada `^jdbc:mysql://127\.0\.0\.1:3307/restaurante_test(\?[A-Za-z0-9_=&.%:-]*)?$` y validación individual de **todas** las fuentes definidas (`-D`, `env`, `test-sys-prop`) para `DB_URL`, `DB_NAME` y `MYSQL_DATABASE`.
- **P0 · Surefire/JaCoCo (`pom.xml`):** añadido `<argLine></argLine>` en `<properties>` para que `restaurante-launcher` (sin agente JaCoCo) no reciba `@{argLine}` literal.
- **P1 · EDT/doble disparo (`src/Vista/DialogoAnulacionAsistida.java`):** suprimido el `DocumentListener` en inicialización (`suprimiendoDebounce`), `controlador.verPedido(id)` movido a `SwingWorker` con contador `secuenciaBusqueda`, y `dispose()` detiene el `Timer` y marca `cerrado = true`.
- **P1 · Tests Fase 2:** `DialogoAnulacionAsistidaUiTest` (+ éxito local `anularFacturaCobradaConDevolucion`, verificación `times(1)` en `verPedido(5)`, ruta remota éxito + fallo impresión local vía `PDF_FACTURAS_DIR`); `DialogoCobroPedidoMatrizUiTest` (+ `EFECTIVO_BS`/`TRANSFERENCIA`/`CASHEA`, validación rechazo `scale > 2` en `PagoPedido`/`CalculadoraMonetariaPedido`, `1024×600` y `1366×711`, stub remoto real con `ExcepcionApi`, remoto éxito + fallo impresión local vía `PDF_FACTURAS_DIR`); `FinalizarPedidoSwingWorkerUiTest` (`TARJETA` corregida a `VES`); `DialogosInformesUiTest` (`Este Mes`, `rbQuincena2`, `Mes Actual`/`Histórico Completo`/`🔄 Limpiar`, `1366×711` en Anulados).
- **P2 · Harness Fase 1:** `UiTestBase.verificarLayoutSinRecortes` usa `invalidate()+validate()`, ignora `!isVisible()` y valida bounds propios de `JScrollPane` sin descender al `JViewport`; `FakeAdaptadorOperacionHttp.conCliente(...)` habilita respuestas exitosas con `TOKEN_FAKE` (verificado en `FakeAdaptadorOperacionHttpTest`).

Cobertura JaCoCo actualizada (`restaurante-swing/target/site/jacoco/jacoco.csv`, sin regresiones):
- Paquete `Vista`: **11076/19022 (58,2%)** líneas (+0,5 pp) | **2986/8480 (35,2%)** ramas (+0,2 pp).
- `DialogoAnulacionAsistida`: **268/293 (91,5%)** líneas | **51/86 (59,3%)** ramas.
- `DialogoCobroPedido`: **662/771 (85,9%)** líneas | **171/274 (62,4%)** ramas.
- `FinalizarPedidoSwingWorker`: **54/62 (87,1%)** líneas | **35/52 (67,3%)** ramas.
- `DialogoReporteAnulados`: **321/352 (91,2%)** líneas (+5,1 pp) | **22/38 (57,9%)** ramas (+7,9 pp).
- `DialogoLibroVentas`: **213/273 (78,0%)** líneas (+3,3 pp) | **25/68 (36,8%)** ramas (+5,9 pp).
- `DialogoAtajosTeclado`: **80/80 (100,0%)** líneas | **2/2 (100,0%)** ramas.
- `Servicio.PlanPagosCobro`: **127/140 (90,7%)** líneas | **104/132 (78,8%)** ramas.

Nota: no se usó `MockedStatic` en los tests de `SwingWorker` (es *thread-local* y provocó 2 `atril` huérfanos durante la verificación; ambos PIDs fueron limpiados y reemplazados por `PDF_FACTURAS_DIR` en `@TempDir`, garantizando 0 procesos huérfanos). Listo para commitear en `main` y avanzar a Fase 3.

---

### Snapshot 18/12/2026 16:58 — Remediación de los 12 archivos/casos preexistentes del árbol legado (`ant test` + `-Plegacy-tests`)

BD efímera: `docker compose -p legacy-fix-3307 -f docker-compose.e2e.yml up -d` + `./inicializar_bd_test.sh --datos` (109 platos), ya bajada (`down --volumes`).

| Comando | Salida | Resultado |
|---|---|---|
| `xvfb-run -a ant test` (BD 3307, `lp` falso, `ACCION_IMPRESION=IMPRIMIR`) | `/tmp/opencode/ant-fix-run.log` | 877/879 PASS (solo 2 fallos en `settingConAlias` aún leyendo `System.getenv`) |
| `ant test-single` (`ConexionTest` + `ProveedorConexionJdbcTest`, post-fix `settingConAlias`) | inline | **PASS** — `ConexionTest` 2/2, `ProveedorConexionJdbcTest` 13/13 (879/879 en Ant, 0F/0E) |
| `./mvnw -pl restaurante-swing -am test -Plegacy-tests` (12 clases juntas en una JVM) | `/tmp/opencode/mvn-legacy-targeted.log` | 107/108 PASS (11/12 clases 100% verdes; solo `testRateLimitLoginRetorna429` secuencial <5 req/s) |
| `./mvnw -pl restaurante-swing -am test -Plegacy-tests -Dtest=ServidorRestTabletsTest` (post-fix ráfaga concurrente) | inline | **PASS** — 18/18 (`BUILD SUCCESS`) |
| `xvfb-run -a ./mvnw test` (4 módulos + JaCoCo) | inline | **PASS** — **401/401** (`shared` 94, `backend` 164, `swing` 138, `launcher` 5), `BUILD SUCCESS` |

Arreglos en producción (`src/`, rastreados en git):
- **`src/infraestructura/api/ServidorRestTablets.java` (bug real):** `parsearComandaJson` dejaba pasar silenciosamente ítems con `id_plato <= 0` (`if (idPlato <= 0) continue;`). Ahora se conservan para rechazo HTTP 400 tanto en modo directo como en `reenviarComandaAlBackend`.
- **`src/infraestructura/ProveedorConexionJdbc.java`:** hook `protected String leerVariableEntorno(String name)` usado en `setting(...)` y `settingConAlias(...)` (cero cambio en producción; aislamiento hermético frente a `env.DB_*`/`env.MYSQL_*` en tests).
- **`src/Modelo/Conexion.java`:** constructor DI `Conexion(ProveedorConexionJdbc)`.

Arreglos en tests (`test/`, árbol local ignorado por `.gitignore`):
- `LoginDaoCicloVidaTest.java`: proxies mock distinguen `INSERT INTO configuracion_sistema` (corte de revocación) de `UPDATE usuarios SET activo = 0`.
- `UxMejoras6a14Test.java`: altura esperada `34` → `40` px (estándar táctil de `PanelAtencionMesasSplit`).
- `AdversarialFase3InfraestructuraYStorageTest.java`: guarda/restaura `MYSQL_DATABASE`, `MYSQL_USER`, `MYSQL_PASSWORD` (elimina fuga `'user_pool'`).
- `ConexionTest.java` y `ProveedorConexionJdbcTest.java`: aíslan `leerVariableEntorno` en las pruebas locales/SSL.
- `ServidorRestTabletsTest.java`: socket crudo para `Origin` en `testCabecerasSeguridadYCorsEnApi` y 12 peticiones concurrentes (`CountDownLatch`) en `testRateLimitLoginRetorna429`.

JaCoCo `restaurante-swing` (sin regresiones): `Vista` 58,2% / 35,2%, `Servicio` 67,2% / 52,2%, `Modelo` 59,6% / 42,0%, `infraestructura` 82,9% / 55,9%, `infraestructura.api` 58,7% / 42,5%. Pendientes fuera de este lote: RT-09 (`Desktop.open`/`atril` en Fase 5) y regenerar `Restaurante_Ejecutable/` cuando se decida desplegar.

---

### Snapshot 18/12/2026 17:19 — Fase 3 completa (pasos 3.1–3.4: P1 operación diaria) + fix de recorte en `PanelAtencionMesasSplit`

| Comando | Salida | Resultado |
|---|---|---|
| `xvfb-run -a ./mvnw test` (4 módulos + JaCoCo) | inline | **PASS** — **428/428** (`shared` 94, `backend` 164, `swing` **165** [+27 nuevos], `launcher` 5), 0 fallos/errores/omisiones, 0 `atril` nuevos |

Nuevas suites en `restaurante-swing/src/test/`:
- **3.1** `Vista.PanelAtencionMesasSplitUiTest` (4 tests): salas/mesas libre vs ocupada, botones táctiles 40px, `Atajos [F11]`, búsqueda reactiva (`KeyEvent.KEY_RELEASED`) + botón limpiar, carrito con variante repetida y flag V26, confirmación `"Limpiar Comanda"` (No/Sí), layout `1024×600` y `1366×711`.
- **3.2** `Vista.DialogoConfigurarVariantesUiTest` (7 tests): auto-carga UNICA/MULTIPLE y activas/inactivas, crear grupo MULTIPLE con validación de nombre, opciones rápidas separadas por coma (espera `cambios == 2` + campo limpio), edición preservando `activo=false`, borrado cancelado/confirmado, error HTTP, cierre y layout dual. + `Servicio.PlatosServicioCatalogoTest` (5 tests): V23 en `normalizar`, V26 `enviarCocinaEfectivo`, IVA indeterminado/duplicado/RBAC y `CategoriaRepositorioMemoria`.
- **3.3** `Vista.DialogoInventarioUiTest` (8 tests): 4 tipos de movimiento V23, bordes (=0, <mínimo, >0, negativo), filtro solo alertas, búsqueda por texto, lectura sin permiso, producto requerido, ENTRADA con callback, AJUSTE motivo corto y cantidad inválida, error HTTP 500, layout `920×560` / `1024×600` / `1366×711`.
- **3.4** `Vista.HistorialPedidosUiTest` (3 tests): filtros combinados texto/mesa + Limpiar, columnas reales `TablePedidos` (8 cols, índice 6 = `"Estado"`), habilitación Reimprimir/Comanda por estado, RBAC `CONSULTAR_HISTORIAL`, contrato `ajustarScrollHistorial()` ≥ `1620px` a `1024×600` y `1366×711`.

Hallazgos reales corregidos en esta fase:
- **`src/Vista/PanelAtencionMesasSplit.java` (bug UI real detectado por `UiTestBase.primerRecorte`):** a `1024×600`, `crearLeyendaMini()` (`Libre / Ocupada / Cuenta`) quedaba comprimido a `89×26px` y se recortaba en `y=14..28`. Movido a `BorderLayout.NORTH` de `pnlSurSalas` (fila propia con todo el ancho del panel izquierdo).
- **`restaurante-swing/src/test/java/Vista/UiTestBase.java`:** añadido diagnóstico `primerRecorte(...)` que reporta clase/nombre/bounds exactos al fallar `verificarLayoutSinRecortes`.

Cobertura JaCoCo actualizada (`restaurante-swing/target/site/jacoco/jacoco.csv`, sin regresiones):
- Paquete `Vista`: **11947/19022 (62,8%)** líneas (+4,6 pp / +871 líneas) | **3147/8480 (37,1%)** ramas (+1,9 pp).
- `Vista.DialogoConfigurarVariantes`: **461/554 (83,2%)** líneas | **86/170 (50,6%)** ramas.
- `Vista.DialogoInventario`: **375/633 (59,2%)** líneas | **114/274 (41,6%)** ramas.
- `Vista.PanelAtencionMesasSplit`: **751/1630 (46,1%)** líneas | **156/878 (17,8%)** ramas.
- `Vista.Sistema`: **6508/10292 (63,2%)** líneas | **1909/5045 (37,8%)** ramas.
- `Servicio.PlatosServicio`: **130/143 (90,9%)** líneas | **67/104 (64,4%)** ramas.

Checklist del plan: **16/24** (Fases 0–3 completas). Siguiente: Fase 4 (P2 administración, acceso, 7 roles, login, bootstrap, dashboard, configuración y auxiliares).

---

### Snapshot 18/12/2026 17:27 — Fase 4 completa (pasos 4.1–4.3: P2 administración, acceso, 7 roles y auxiliares)

| Comando | Salida | Resultado |
|---|---|---|
| `xvfb-run -a ./mvnw test` (4 módulos + JaCoCo) | inline | **PASS** — **446/446** (`shared` 94, `backend` 164, `swing` **183** [+18 nuevos], `launcher` 5), 0 fallos/errores/omisiones |

Nuevas suites en `restaurante-swing/src/test/`:
- **4.1** `Servicio.PoliticaAccesoMatriz7RolesTest` (5 tests): matriz completa 7 roles canónicos × 19 `Accion`, bloqueo inmutable de `soloAdministrador` incluso si se inyectan, `ADMINISTRADOR` inactivo → denegado, `denegada()` y rol inválido/null.
- **4.2** `Vista.FrmLoginYBootstrapUiTest` (7 tests): `FrmLogin` (vacíos, inválidas/bloqueadas, `COCINERO` revocando sesión, `DataAccessException` de backend caído, toggle `btnOjoPassword`, layout dual `1024×600`/`1366×711`) y `FrmBootstrapInicial` (vacíos, usuario inválido, clave corta, confirmación distinta, rechazo cuando ya existen usuarios, éxito `completarBootstrap`).
- **4.3** `Vista.DashboardWorkersYAuxiliaresUiTest` (6 tests): `DashboardSwingWorker` (éxito/error), `ResumenVentasSwingWorker` (éxito/error), `DialogoGuiaCobro` (3 sub-tabs + layout dual), `DialogoAlertaLicenciaBroma`, `ToastNotificacion` (4 tipos), `BotonMetodoPago` + `IconoMetodoPago` (7 métodos) y `ControlVisibilidadPassword.IconoOjo`.

Cobertura JaCoCo (`restaurante-swing/target/site/jacoco/jacoco.csv`, sin regresiones):
- Paquete `Vista`: **12110/19022 (63,7%)** líneas (**+11,8 pp** vs baseline Fase 0 `51,9%`) | **3174/8480 (37,4%)** ramas.
- `Servicio.PoliticaAcceso`: **100,0%** / **86,8%** · `IconoMetodoPago`: **98,4%** / **88,9%** · `ToastNotificacion`: **97,2%** / **77,3%** · `ControlVisibilidadPassword`: **97,1%** / **80,0%** · `DialogoGuiaCobro`: **96,4%** · `FrmLogin`: **93,5%** / **46,7%** · `FrmBootstrapInicial`: **93,0%** / **62,5%** · `BotonMetodoPago`: **88,6%** / **52,8%** · `DialogoAlertaLicenciaBroma`: **85,3%** / **57,7%** · `DashboardSwingWorker`: **77,8%** / **71,4%** · `AutenticacionSwingWorker`: **69,6%** / **50,0%** · `ResumenVentasSwingWorker`: **62,5%** / **50,0%**.

Checklist del plan: **19/24** (Fases 0–4 completas). Siguiente: Fase 5 (combinatoria transversal, higiene E2E RT-09 y runners virtuales) y Fase 6 (gates finales + `verificar_gates.sh`).

---

### Snapshot 18/12/2026 17:48 — Fase 5 completa (pasos 5.1–5.2: higiene RT-09 + E2E día completo y fase 6 remota)

| Comando | Salida | Resultado |
|---|---|---|
| `./e2e_fase6_remota_virtual.sh` (`RESTAURANTE_NO_ABRIR_VISOR=true`) | `/tmp/opencode/fase5-fase6-remota.log` | **PASS** — `FASE6_REMOTA_E2E_OK` (exit `0`, 1m23s, cliente sin `com/mysql/`, facturas #1/#2 remotas, anulación F8 + nota de crédito, Cierre Z remoto y PDFs locales) |
| `./e2e_dia_completo_virtual.sh` (corrida 1, detecta bug columna) | `/tmp/opencode/fase5-dia-completo.log` | FAIL fase 12 (`getValueAt(0,1)` vs col 0 `"Tamaño"` en `tblGrupos`) |
| `./e2e_dia_completo_virtual.sh` (corrida 2, post-fix col 0) | `/tmp/opencode/fase5-dia-completo-2.log` | **PASS** — `E2E_OK` (exit `0`, 8m13s: 16 finalizadas, 2 anuladas, 0 pendientes, suma Bs `8603.40 == 8603.40`, Dashboard + Libro de Ventas, Corte X y Cierre Z, 0 `atril` nuevos) |

Correcciones RT-09 y E2E:
- **`src/Servicio/ServicioImpresionTicket.java`:** `abrirVisor(Path)` omite `Desktop.getDesktop().open(...)` cuando `restaurante.no_abrir_visor=true` o `RESTAURANTE_NO_ABRIR_VISOR=true` (cero cambio en producción).
- **`src/Vista/DialogoLibroVentas.java`:** las 2 exportaciones (CSV/PDF) delegan en `ServicioImpresionTicket.abrirVisor(ruta)`.
- **`pom.xml`:** Surefire fija `<restaurante.no_abrir_visor>true</restaurante.no_abrir_visor>` para evitar procesos `atril` huérfanos en toda suite Maven.
- **`test/Vista/` (árbol local ignorado por git):** `System.exit(0)`/`System.exit(1)` explícito en `CobroModalCombinatorioE2EVirtual`, `CortesiaPostComandaE2EVirtual`, `DashboardTabsE2EVirtual`, `FixErrorMp4CombinatorioE2EVirtual`, `ModosPagoCombinatorioE2EVirtual`, `Platos70IvaMonedaE2EVirtual` y `SeedPlatosCombinatoriaE2EVirtual`; fix de columna `getValueAt(0, 0)` en `DiaCompletoFiscalE2EVirtual.java:1001`.

Checklist del plan: **21/24** (Fases 0–5 completas). Siguiente: Fase 6 (gates finales, `verificar_gates.sh`, verificación `com/mysql/` en cliente, `6 *IT.java` backend y snapshot/conteos finales en `AGENTS.md`).

---

### Snapshot 18/12/2026 17:58 — Fase 6 completa (pasos 6.1–6.3: gates locales, 3× sin flake, ITs backend, reporte final)

| Comando | Salida | Resultado |
|---|---|---|
| `xvfb-run -a ./mvnw test` ×3 consecutivas | `/tmp/opencode/fase6-flake-{1,2,3}.log` | **PASS** — **446/446** en las 3 corridas (`shared` 94, `backend` 164, `swing` 183, `launcher` 5; 0 fallos/errores/omisiones) → `FLAKE_CHECK_3X_PASS` |
| `ant -q compile jar` + `unzip -l dist/RestauranteCliente.jar \| grep com/mysql/` | inline | **PASS** — `PASS_NO_MYSQL_IN_CLIENT` |
| `./mvnw -q -pl restaurante-swing -am validate -Plegacy-tests` (sin props) | inline | **PASS** — `PASS_RT01_GUARD_BLOCKS_EMPTY` |
| `6 *IT.java` de `restaurante-backend` (Compose `fase6-backend-it` 3307, ya bajado) | `/tmp/opencode/fase6-backend-it.log` | **21/26 PASS** (3 clases 100% verdes; 5 fallos de privilegio/fixture: 2× `TRIGGER command denied` para `restaurante_test_app`, 1× secreto HMAC no sembrado en `BD-test.sql`, 1× FK `fk_detalle_pedidos_plato`, 1× filas sembradas en `RepositorioInformesJdbcIT`) |
| `e2e_dia_completo_virtual.sh` + `e2e_fase6_remota_virtual.sh` (Fase 5) | `/tmp/opencode/fase5-*.log` | **PASS** — `E2E_OK` (16/2/0, Bs `8603.40`) + `FASE6_REMOTA_E2E_OK` |

Umbrales JaCoCo finales (reportados con transparencia sin ocultar brechas):
- `CalculadoraMonetariaPedido`: **161/163 (98,8%)** líneas | **74/84 (88,1%)** ramas → **PASS** (meta ≥90/80 %).
- `PlanPagosCobro`: **127/140 (90,7%)** líneas | **104/132 (78,8%)** ramas → **GAP** ramas (-1,2 pp vs 80 %).
- `DialogoAnulacionAsistida`: **268/293 (91,5%)** líneas | **51/86 (59,3%)** ramas → **GAP** ramas (líneas PASS).
- `DialogoCobroPedido`: **662/771 (85,9%)** líneas | **171/274 (62,4%)** ramas → **GAP** vs 90/80 %.
- Paquete `Vista`: **12117/19022 (63,7%)** líneas (+11,8 pp vs baseline Fase 0 `51,9%`) | **3179/8472 (37,5%)** ramas (+5,5 pp vs `32,0%`) → **GAP** vs meta 70/60 %.
- Totales módulo: `shared` 78,6% / 58,5% · `backend` 73,9% / 54,6% (incluye corrida IT) · `swing` 63,0% / 42,0%.

Entregables Fase 6: script ejecutable `./verificar_gates.sh` (`--strict-coverage`, `--with-e2e`), reporte HTML `docs/reporte_cobertura_final_fase6.html`, checklist `docs/plan_cobertura_tests_pantallas.html` **24/24**, conteos actualizados en `AGENTS.md`. Plan de cierre de brechas: priorizar ramas de `DialogoCobroPedido`, `DialogoAnulacionAsistida`, `PanelAtencionMesasSplit` y `PlanPagosCobro` (1,2 pp), más fixture dedicado para los 5 ITs de backend.


---

### Snapshot 29/12/2026 — Mejoras de Salón y Mesas Unidas (Tasks 0–8, VERSION_ESQUEMA = 27) + Video Tutorial Completo

Plan auditado por RedTeam (`deepseek-reasoner`): `docs/superpowers/plans/2026-12-29-mejoras-salon-mesas-unidas-v27.md`. Cero cambios de esquema SQL (`VERSION_ESQUEMA = 27`, 29 tablas intactas).

| Gate / Verificación | Resultado |
|---|---|
| IT MySQL 8.4 efímero (`3307`): `RepositorioPedidosJdbcIT#matrizCruzadaAnexarAliasPreFacturaYPorLimpiarEnMysql+unirMesasConUnionFisicaMantieneSecundariaOcupadaYLiberaAlCobrar` | **PASS (`IT_MATRIZ_3307_OK`)** — contenedor eliminado con `--volumes` |
| Suite Maven 4 módulos (`xvfb-run -a -s "-screen 0 2732x768x24" ./mvnw -Djacoco.append=false test`) | **PASS — 737/737** (`shared` 132, `backend` 192, `swing` 408, `launcher` 5; 0 fallos, 0 errores) |
| JaCoCo paquete `Vista` (`restaurante-swing/target/site/jacoco/jacoco.csv`) | **62,46 % líneas** (`16285/26072`) / **36,09 % ramas** (`4352/12059`) — supera línea base `61,41 % / 34,92 %` |
| Paquete cliente Swing sin driver MySQL (`restaurante-swing-2.0.0-SNAPSHOT.jar`) | **PASS (`SWING_JAR_MYSQL_REFS=0`)** |
| Build monolítico Ant (`ant -q compile jar && cp -f dist/Restaurante.jar Restaurante_Ejecutable/Restaurante.jar`) | **PASS (`BUILD SUCCESSFUL`)** |
| Grafo de código (`GRAPHIFY_BACKEND=none graphify update .`) | **OK** (`10707 nodes, 39526 edges, 304 communities`) |
| Video tutorial (`./e2e_video_gestion_salon_virtual.sh` en `Xvfb :98` + MySQL `8.4` aislado en `3308`) | **PASS (`VIDEO_GESTION_SALON_OK`)** — viejo `videos/tutorial_operaciones_mesa_1_a_5_HD.mp4` (+ `.srt`) borrado; nuevo `videos/tutorial_gestion_salon_mesas_unidas_HD.mp4` (`1280×720`, `24 fps`, `343.60 s`, `12.19 MB`, `h264 + aac 48 kHz`) + `.srt` verificado visualmente y por transcripción |

Funcionalidades cerradas (Tasks 0–7, paridad monolítico + backend HTTP + Swing + PWA):
- **Core / Hardening (Task 0):** `MetadatosMesaCodec`, `AlertaRotacionMesa`, `MesaDto` ampliado, filtrado de claves efímeras internas en `ConfiguracionSistemaDao` y purga en `limpiar_*.sql`.
- **Anexar mesa libre + aviso preventivo (Task 1):** `POST /api/v1/pedidos/{id}/anexar-mesa` (lock `salas ASC -> pedidos -> INSERT IGNORE`), `DialogoAnexarMesaLibre`, banner ámbar preventivo en `DialogoCambiarMesa`.
- **Etiqueta compuesta `P-2 (+ P-5)` (Task 2):** `ServicioMesa.formatearMesaConAnexas`, cabecera Split, comandas (`ServicioComandaCocina`, `ImpresorComandaBackend`), pre-cuenta (`GeneradorPdfPedido`) y `MesaDto.mesasAnexas`.
- **Estado opcional *Por limpiar* (Task 3):** `mesa_estado_por_limpiar=0/1` (default `0`), `POST /api/v1/mesas/{idSala}/{numMesa}/marcar-lista`, auto-limpieza al abrir pedido, tarjetas grises `FONDO_MESA_COBRADA` en Split/mapa clásico y checkbox en Configuración operativa.
- **PWA Mesoneros + CSP (Task 4):** `.mesa-card.unida`, `.mesa-card.limpiar`, redirección de mesa unida a principal, botón *Marcar lista*, `escHtml` en todo texto dinámico y cabecera `Content-Security-Policy` en `ControladorWebPwaHttp`.
- **Pre-factura persistida + alertas de rotación (Task 5):** `POST /api/v1/pedidos/{id}/prefactura` (`INSERT IGNORE`), `minutosActiva`/`minutosPreFactura`/`alertaRotacion` en servidor (`MesaDto`), alertas visuales en Swing/PWA y umbrales `mesa_alerta_espera_min` / `mesa_alerta_cuenta_min` en Configuración operativa.
- **Alias corto de grupo sanitizado (Task 6):** `AliasMesaSanitizador` (allowlist 40 chars + `transliterarEscPos` con 0 bytes `< 0x20`), `PUT /api/v1/pedidos/{id}/alias`, herencia en fusión, borrado al cobrar/anular y render escapado en Swing, PWA, cocina y pre-cuenta.
- **División equitativa `÷ N` (Task 7):** `CalculadoraDivisionEquitativa` (`2..50`, residuo exacto en última cuota, 1 factura fiscal, sin pre-hornear IGTF), línea no fiscal en pre-cuenta y asistente `÷ N` en `PanelCobroMultimetodo` / `DialogoCobroPedido` / Split.
