# Actualización de videos tutoriales — Operaciones de Mesa (1 a 5)

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Regenerar de forma reproducible (código versionado en el repo, sin scripts desechables) los dos videos HD — `videos/tutorial_cambiar_mesa_HD.mp4` (~70 s) y `videos/tutorial_operaciones_mesa_1_a_5_HD.mp4` (~4 min) — grabados contra la **UI Swing actual** (`main` ≥ `c211372`), eliminando todos los defectos visuales que aparecen en las grabaciones de la mañana del 28/12/2026 y la cola de audio corrupta al minuto 04:00.

**Architecture:** Reutilizar el patrón probado de `e2e_video_variantes_virtual.sh` + `e2e_dia_completo_virtual.sh`: un driver Java Robot (`test/Vista/VideoOperacionesMesaE2EVirtual.java`) maneja la **UI real** en Xvfb `:99` sobre la BD efímera `restaurante_test` (puerto 3307), graba video crudo MKV (`ffmpeg x11grab`, 24 fps, `libx264`, `yuv420p`) y emite `timestamps.json` por escena. Un post-procesador Python (`scripts/ensamblar_video_operaciones_mesa.py`) sintetiza la voz con `edge-tts` (`es-CL-LorenzoNeural`, cacheada por SHA-256), genera `.srt` sincronizado, arma bandas inferiores (*lower-thirds*) que no tapen el menú lateral, normaliza audio (`loudnorm`) y exporta ambos MP4 H.264/AAC `+faststart` más una hoja de contactos PNG para inspección visual.

**Tech Stack:** Java 21 + Swing + `java.awt.Robot`, Apache Ant + `docker-compose.e2e.yml` (MySQL 8.4 efímero en 3307), Xvfb `:99` + `xdotool`, `ffmpeg`/`ffprobe`, Python 3, `edge-tts` (`es-CL-LorenzoNeural`).

**Specs de referencia (fuente de verdad de reglas, textos y errores narrados):**
- [`docs/superpowers/specs/2026-12-28-operaciones-mesa-cambio-mesa-design.md`](../specs/2026-12-28-operaciones-mesa-cambio-mesa-design.md)
- [`docs/superpowers/specs/2026-12-28-operaciones-mesa-unir-mesas-design.md`](../specs/2026-12-28-operaciones-mesa-unir-mesas-design.md)
- [`docs/superpowers/specs/2026-12-28-operaciones-mesa-transferir-items-design.md`](../specs/2026-12-28-operaciones-mesa-transferir-items-design.md)
- [`docs/superpowers/specs/2026-12-28-operaciones-mesa-dividir-cuenta-design.md`](../specs/2026-12-28-operaciones-mesa-dividir-cuenta-design.md)
- [`docs/superpowers/specs/2026-12-28-operaciones-mesa-reasignar-mesonero-design.md`](../specs/2026-12-28-operaciones-mesa-reasignar-mesonero-design.md)

---

## Defectos de los videos actuales (28/12/2026 mañana) que DEBEN desaparecer

Auditado con `read_file` (frames + transcript) sobre `videos/tutorial_operaciones_mesa_1_a_5_HD.mp4` (`241.2 s`, `1280×720`) y `videos/tutorial_cambiar_mesa_HD.mp4` (`62.8 s`, `1280×720`):

| # | Defecto observado en video viejo | Corrección ya presente en `main` (`≥ c211372`) / a aplicar en video |
|---|---|---|
| 1 | `Restaura...` recortado arriba a la derecha | Fórmula continua `c211372` + sin doble conteo de icono `7bb8abc` (mostrar nombre completo) |
| 2 | Doble barra (`< Atención Directa... A− 150% A+` y otra vez `A− 150% A+` dentro de `MESA:`) | Un solo `A− 150% A+` en el encabezado pastel (`0ff4898`) |
| 3 | Botón `Quitar` pisando `USD $ 179.80` en Split | Filas en `WrapLayout` (`2b2807f`), cero solapes |
| 4 | `SALON PRINCIPA...` truncado en mapa de mesas | `btnTab` dimensionado dinámicamente (`2b2807f`) |
| 5 | Confirmación `Cuenta #134 trasladada...` reemplazando el título `ATENCIÓN DIRECTA (SPLIT)` (`00:33`) | El aviso ahora va a `uxDescEncabezado` (`c2b3be4`), conservando el título |
| 6 | Rótulo negro abajo a la izquierda tapando botones `Usuarios`/`Inventario` | Reubicar *lower-third* en zona central-inferior limpia (o margen dedicado sobre la barra de estado) sin cubrir botones operativos |
| 7 | Cola de audio corrupta al `04:00` (*"I think it's fair to say..."*) | Recortar video al cierre exacto de la última narración + 1,5 s de fade-out sin relleno basura |
| 8 | Scripts de grabación perdidos (no reproducibles en el repo) | Versionar driver Java, wrapper `.sh`, guión JSON y ensamblador Python |

## Global Constraints

- **Solo ambiente virtual:** grabar únicamente en `Xvfb :99` (nunca en `:0.0` ni tocando mouse/teclado del operador).
- **Solo BD desechable 3307:** usar `docker-compose.e2e.yml` con `-p` explícito; jamás apuntar a MySQL operativo (`3306`). Verificar que el puerto `3307` esté libre antes de lanzar.
- **Todo por UI real en el driver E2E:** preparar platos/salas/mesoneros/mesas ocupadas mediante los seeders UI existentes (`SeedBaseE2EVirtual`) y clics/teclas de `Robot`; prohibido mutar estado de BD desde el driver para fingir diálogos o errores.
- **Impresión falsa:** `ACCION_IMPRESION=IMPRIMIR` con `lp` dummy (nunca `VISOR`).
- **Archivos grandes fuera de git:** `*.mp4` ya está en `.gitignore` (línea 33) y `videos/` se excluye del empaquetado ligero (`AGENTS.md`). Commitear solo código, wrapper, guión JSON y `.srt` opcional; nunca `*.mp4` ni `*.mkv` ni caches TTS.
- **Especificaciones de salida:**
  - `videos/tutorial_cambiar_mesa_HD.mp4` + `.srt` (`1280×720`, `24 fps`, `h264`, `yuv420p`, `aac 48000 Hz stereo`, `+faststart`, `~65–80 s`)
  - `videos/tutorial_operaciones_mesa_1_a_5_HD.mp4` + `.srt` (`1280×720`, `24 fps`, `h264`, `yuv420p`, `aac 48000 Hz stereo`, `+faststart`, `~220–260 s`)
- **Voz:** `edge-tts` con voz `es-CL-LorenzoNeural` (misma que `e2e_video_variantes_virtual.sh`).
- **Sin cambios de código de producción** (`src/**` intacto salvo que el E2E revele un bug visual real — en cuyo caso se corrige aparte con su test antes de re-grabar).
- **Watchdog/Observer:** al lanzar el wrapper largo, registrar log, PID y marcadores; no hacer polling en bucle.

## Review Focus

1. **Consistencia UI ↔ guión:** que cada botón, checkbox y mensaje de error nombrado por el locutor coincida **literalmente** con el texto actual en Swing (p. ej. `"Operaciones de mesa ▾"`, `"Cambiar de mesa…"`, `"Unir con otra mesa…"`, `"Transferir ítems…"`, `"Dividir cuenta…"`, `"Cambiar / reasignar mesonero…"`, `"Imprimir aviso a cocina/barra"`).
2. **Desincronización audio/video:** si un clip TTS dura más que la escena grabada, el ensamblador debe **congelar el último frame** (`tpad=stop_mode=clone`) hasta cubrir el audio + `0.4 s`, nunca cortar la voz ni desplazar capítulos posteriores.
3. **Nombre de restaurante de prueba realista:** usar un nombre que demuestre la nueva fórmula dinámica (p. ej. `"Restaurante RedTeam"` o `"Bistro La Terraza"`) y verificar en frames que **no** aparezca truncado con `…`.
4. **Resolución y legibilidad del Split:** grabar a **`1280×720`** (o `1366×768` reescalado nítido con `lanczos` a `1280×720`) a escala **`125 %` o `150 %`** — comprobar antes de grabar la toma completa que en `1280×720` el Split se vea nítido, con el botón *Cobrar [F12]* y los diálogos centrados y legibles (y si aplica, un breve plano mostrando el resalte condicional teal del scroll `37ba075`).
5. **Reproducibilidad y limpieza:** si falla una escena, `trap` baja el contenedor Compose (`down --volumes`), mata `ffmpeg`/`Xvfb` propios y conserva logs en `/tmp/opencode/` para diagnóstico.

---

## Mapa de archivos

| Archivo | Acción | Responsabilidad |
|---|---|---|
| `scripts/guion_operaciones_mesa.json` | Crear | Fuente única de capítulos, texto de narración, *lower-third* (título + subtítulo) e indicador de inclusión en el video corto (`cambiar_mesa`) y en el largo (`1_a_5`) |
| `scripts/ensamblar_video_operaciones_mesa.py` | Crear | Sintetiza voz con `edge-tts` (cache SHA-256 en `/tmp/opencode/tts_cache_operaciones_mesa/`), arma `.srt`, alinea video/audio por escena, quema *lower-thirds* en zona limpia, normaliza audio (`loudnorm`) y genera ambos MP4 + hoja de contactos PNG |
| `test/Vista/VideoOperacionesMesaE2EVirtual.java` | Crear | Driver E2E (`Robot` en Xvfb `:99`) que prepara escenario por UI, recorre las 11 escenas reales (intro + 5×[flujo correcto + qué no hacer] + cierre), graba `x11grab` MKV y escribe `timestamps.json` |
| `e2e_video_operaciones_mesa_virtual.sh` | Crear | Wrapper siguiendo `e2e_video_variantes_virtual.sh` + `e2e_dia_completo_virtual.sh` (Compose `-p` en 3307, `Xvfb`, `lp` dummy, invoca driver y ensamblador, imprime `ffprobe` y rutas finales) |
| `videos/tutorial_cambiar_mesa_HD.mp4` (+ `.srt`) | Regenerar (local, gitignored) | Video corto actualizado (Operación 1 + qué no hacer) |
| `videos/tutorial_operaciones_mesa_1_a_5_HD.mp4` (+ `.srt`) | Regenerar (local, gitignored) | Video completo actualizado (Operaciones 1–5 + qué no hacer) |
| `docs/superpowers/plans/2026-12-28-actualizacion-video-tutorial-operaciones-mesa.md` | Ya creado | Este plan |

---

## Guión y matriz de escenas (`scripts/guion_operaciones_mesa.json`)

| ID escena | Video corto | Video largo | *Lower-third* | Qué muestra la UI real en pantalla |
|---|:---:|:---:|---|---|
| `00_intro` | ✅ (intro breve) | ✅ | **Operaciones de mesa (1 a 5)** · Solo escritorio Swing · Permiso `OPERAR_MESAS` | Split limpio en `1280×720` con nombre completo en cabecera, un único `A− 150% A+` en encabezado pastel, mapa con 2 salas y 2 mesas ocupadas + 1 libre, botón `Operaciones de mesa ▾` |
| `01_cambiar_ok` | ✅ | ✅ | **1. Cambiar de mesa — Flujo correcto** | Menú → *Cambiar de mesa…* → elige sala/mesa libre (casilla aviso cocina/barra marcada) → confirmar → mesa origen libre, mesa destino ocupada con misma cuenta, aviso en `uxDescEncabezado` (título intacto) |
| `01_cambiar_error` | ✅ | ✅ | **1. Cambiar de mesa — Qué no hacer** | Reabre diálogo e intenta elegir mesa ocupada / en cobro (o explica bloqueo rojo por cobro activo) → mensaje de validación visible |
| `02_unir_ok` | — | ✅ | **2. Unir / fusionar mesas — Flujo correcto** | Menú → *Unir con otra mesa…* → elige mesa ocupada destino → confirmar → consumo consolidado, origen libre, aviso corto cocina/barra |
| `02_unir_error` | — | ✅ | **2. Unir / fusionar mesas — Qué no hacer** | Bloqueo por abonos/pagos o misma mesa; recordar no borrar y recapturar platos |
| `03_transferir_ok` | — | ✅ | **3. Transferir ítems — Flujo correcto** | Menú → *Transferir ítems…* → elige destino ocupada → indica cantidad parcial en columna *Transferir* → confirmar → ambas cuentas recalculadas |
| `03_transferir_error` | — | ✅ | **3. Transferir ítems — Qué no hacer** | Pulsa confirmar sin marcar ninguna unidad → alerta roja visible; nota sobre liberar origen si se transfieren todos los ítems |
| `04_dividir_ok` | — | ✅ | **4. Dividir cuenta — Flujo correcto** | Menú → *Dividir cuenta…* → selecciona subconjunto de ítems + cuenta independiente o mesa libre + opción *Abrir cobro* → confirmar |
| `04_dividir_error` | — | ✅ | **4. Dividir cuenta — Qué no hacer** | Selecciona el 100 % de los ítems → botón/validación bloquea (debe quedar ≥ 1 ítem en la cuenta original) |
| `05_mesonero_ok` | — | ✅ | **5. Reasignar mesonero — Flujo correcto** | Menú → *Cambiar / reasignar mesonero…* → elige otro mesonero activo + motivo `"Relevo de turno"` → confirmar → sin ticket en cocina ni cambio en totales/stock |
| `05_mesonero_error` | — | ✅ | **5. Reasignar mesonero — Qué no hacer** | Solo aparecen otros mesoneros activos (no el actual ni inactivos); nota de auditoría y credenciales personales |
| `06_cierre` | ✅ (cierre corto) | ✅ | **Resumen operativo** · Inventario, cocina y Cierre Z intactos | Vista general limpia del mapa/Split actualizado, *fade-out* limpio de 1,5 s (sin cola de audio) |

*Nota de texto exacto:* en Task 1 confirmar con `grep` los literales exactos de cada menú y diálogo (`DialogoCambiarMesa`, `DialogoUnirMesas`, `DialogoTransferirItems`, `DialogoDividirCuenta`, `DialogoReasignarMesonero`, `PanelAtencionMesasSplit`) para que el guión no diga ningún texto desfasado.

---

### Task 0: Pre-flight y verificación de herramientas

**Files:** ninguno.

- [ ] **Step 1:** Verificar `docker`, `Xvfb`, `xdotool`, `ant`, `java -version` (21), `ffmpeg`, `ffprobe`, `edge-tts`, `python3`, y que el puerto `3307` esté libre (`! (: >/dev/tcp/127.0.0.1/3307) 2>/dev/null`).
- [ ] **Step 2:** Verificar que `main` tiene el último build desplegado (`git log --oneline -3` → `≥ c211372`; `ant -q compile jar` si hubo cambios).
- [ ] **Step 3:** Extraer literales exactos de UI para las 5 operaciones:
  `grep -nE "Cambiar de mesa|Unir|Transferir|Dividir|mesonero|aviso a cocina|Abrir cobro" src/Vista/PanelAtencionMesasSplit.java src/Vista/DialogoCambiarMesa.java src/Vista/DialogoUnirMesas.java src/Vista/DialogoTransferirItems.java src/Vista/DialogoDividirCuenta.java src/Vista/DialogoReasignarMesonero.java | head -60`
- [ ] **Step 4:** Respaldar temporalmente (fuera del repo, en `/tmp/opencode/backup_videos_2026-12-28/`) los 2 MP4 actuales por si se quiere comparar antes/después.

---

### Task 1: Guión estructurado (`scripts/guion_operaciones_mesa.json`)

**Files:**
- Create: `scripts/guion_operaciones_mesa.json`

**Interfaces (Produces):** JSON con array `escenas`, cada entrada:
```json
{
  "id": "01_cambiar_ok",
  "videos": ["corto", "largo"],
  "titulo": "1. Cambiar de mesa — Flujo correcto",
  "subtitulo": "Traslada la cuenta completa a una mesa libre",
  "locucion": "..."
}
```
Además metadatos `voz: "es-CL-LorenzoNeural"`, `velocidad: "+0%"`, `fade_out_s: 1.5`, `resolucion: [1280, 720]`, `fps: 24`.

- [ ] **Step 1:** Redactar las 12 escenas alineadas con la tabla de arriba y los literales confirmados en Task 0 Step 3 (frases cortas, tono claro para personal de caja/gerencia/maître, mencionando el nuevo aviso en la banda sin pisar el título cuando corresponda).
- [ ] **Step 2:** Validar JSON y longitud estimada (`python3 -m json.tool scripts/guion_operaciones_mesa.json >/dev/null` y conteo de palabras: `corto` ~140–180 palabras ≈ 60–75 s; `largo` ~520–620 palabras ≈ 220–260 s).
- [ ] **Step 3: Commit** `docs(video): guion estructurado para tutoriales de operaciones de mesa`

---

### Task 2: Ensamblador Python (`scripts/ensamblar_video_operaciones_mesa.py`)

**Files:**
- Create: `scripts/ensamblar_video_operaciones_mesa.py`

**Interfaces (Consumes / Produces):**
- CLI: `python3 scripts/ensamblar_video_operaciones_mesa.py --guion scripts/guion_operaciones_mesa.json --mkv <raw.mkv> --timestamps <timestamps.json> --salida-dir videos/ [--solo-largo|--solo-corto]`
- `timestamps.json` esperado: `{ "escenas": [ { "id": "00_intro", "inicio_s": 0.0, "fin_s": 18.4 }, ... ] }`
- Salidas:
  - `videos/tutorial_cambiar_mesa_HD.mp4` + `videos/tutorial_cambiar_mesa_HD.srt`
  - `videos/tutorial_operaciones_mesa_1_a_5_HD.mp4` + `videos/tutorial_operaciones_mesa_1_a_5_HD.srt`
  - `/tmp/opencode/contact_sheet_cambiar_mesa.png` y `/tmp/opencode/contact_sheet_operaciones_mesa.png` (hoja 4×3 para QA visual rápida)
- Lógica clave:
  1. Cachear TTS por `sha256(voz + velocidad + locucion)` en `/tmp/opencode/tts_cache_operaciones_mesa/`.
  2. Medir duración exacta de cada clip TTS y de cada segmento MKV con `ffprobe`.
  3. Por escena: recortar `[inicio_s, fin_s]` con `libx264 -preset veryfast -crf 19 -pix_fmt yuv420p -r 24`; si `audio_s + 0.4 > video_s`, clonar último frame con `tpad=stop_mode=clone:stop_duration=<diff>`; si `video_s > audio_s + 1.5`, acelerar levemente o recortar cola sobrante (sin cortar clicks!).
  4. Quemar *lower-third* semitransparente **bottom-center** (`x=(w-text_w)/2`, `y=h-76` — **encima de la barra de estado y a la derecha del menú lateral**, para no tapar `Usuarios`/`Inventario`!).
  5. Concatenar escenas del video pedido (`corto` / `largo`), normalizar audio con `loudnorm=I=-16:TP=-1.5:LRA=11`, convertir a `48000 Hz stereo aac 128k`, añadir `fade`/`afade` final de `1.5 s` y `-movflags +faststart`.
  6. Emitir `.srt` con timestamps reales acumulados (cada frase ≤ 2 líneas legibles).
  7. Abortar con exit ≠ 0 si falta cualquier escena en `timestamps.json` o si algún MP4 resultante tiene duración < suma de audios o silencio/basura inesperada al final.

- [ ] **Step 1:** Escribir el script y verificar sintaxis: `python3 -m py_compile scripts/ensamblar_video_operaciones_mesa.py`.
- [ ] **Step 2:** Prueba en seco con un MKV sintético de 3 s + `--dry-run` (flag opcional que valida guión + genera TTS cacheado + arma `.srt` sin necesitar BD): confirmar que `edge-tts` produce audio válido para las 12 escenas y que el `.srt` tiene los 12 bloques sin solapes de tiempo.
- [ ] **Step 3: Commit** `feat(video): ensamblador reproducible con edge-tts, lower-thirds y srt`

---

### Task 3: Driver E2E (`test/Vista/VideoOperacionesMesaE2EVirtual.java`) + wrapper (`e2e_video_operaciones_mesa_virtual.sh`)

**Files:**
- Create: `test/Vista/VideoOperacionesMesaE2EVirtual.java`
- Create: `e2e_video_operaciones_mesa_virtual.sh` (chmod +x)

**Requisitos del escenario sembrado por UI (idempotente):**
- Config: nombre `"Restaurante RedTeam"`, tasa `1014.00 Bs/$` (actualizada hoy, para que el banner superior esté verde y no muestre alerta roja ni desvíe atención).
- 2 salas: `"Salón Principal"` (6 mesas) y `"Terraza"` (4 mesas).
- 3 mesoneros activos: `"Carlos Pérez"`, `"María López"`, `"Ana García"` (necesarios para el relevo y validar filtro).
- 3 platos (ej. `"Café con leche"` $5.00, `"Pabellón Criollo"` $14.00, `"Jugo de Parchita"` $3.50) con categorías configuradas.
- **2 mesas ocupadas** al iniciar la grabación (`00_intro`): Mesa 1 (`Salón Principal`, 2 platos distintos para permitir transferencia parcial y división de cuenta) y Mesa 2 (`Salón Principal`, 1 plato, para *Unir* y *Transferir*). Mesa 5 libre en `Salón Principal` y Mesa 1 libre en `Terraza`.
- **Resolución de ventana:** `1280×720` (misma que el canvas de `x11grab` para captura 1:1 ultra nítida, **sin** escalado borroso). Verificar escala **`150 %`** (o `125 %` si en `1280×720` algún diálogo quedara muy justo — dejar configurable por env `VIDEO_ESCALA_PCT=150`).

- [ ] **Step 1:** Crear `test/Vista/VideoOperacionesMesaE2EVirtual.java` siguiendo la estructura exacta de `test/Vista/VideoVariantesUnificadoE2EVirtual.java`:
  - Abre `ffmpeg x11grab` en `DISPLAY=:99`, `1280×720`, `24 fps`, `libx264 -crf 18 -preset veryfast`.
  - Ejecuta las 12 escenas en orden usando `Robot` con movimientos suaves y pausas legibles (≥ 1,2 s antes de confirmar y ≥ 2,0 s tras cada resultado).
  - Registra `{id, inicio_s, fin_s}` usando `System.nanoTime()` desde el arranque de `ffmpeg` y escribe `timestamps.json` al cerrar.
  - En `01_cambiar_error`, `02_unir_error`, `03_transferir_error`, `04_dividir_error`, `05_mesonero_error`, dispara las validaciones **reales** de la UI (nunca texto falso).
  - Cierra `ffmpeg` ordenadamente enviando `q` y esperando `waitFor`.
- [ ] **Step 2:** Crear `e2e_video_operaciones_mesa_virtual.sh` (`chmod +x`):
  - Reutiliza `e2e_dia_completo_virtual.sh` (o Compose `-p restaurante-video-mesas-$$` + `Xvfb :99` en `1280×720×24` + `lp` dummy + `SeedBaseE2EVirtual`), preservando logs en `/tmp/opencode/video_mesas/`.
  - Invoca `python3 scripts/ensamblar_video_operaciones_mesa.py` al terminar la grabación.
  - Imprime `ffprobe` de ambos MP4 y rutas de las hojas de contactos.
  - `trap` limpia Compose (`down --volumes`), `ffmpeg` y `Xvfb` propios (si lo levantó el wrapper).
- [ ] **Step 3:** Validar compilación Java (`ant -q compile-test` o compilación del driver vía wrapper) y `bash -n e2e_video_operaciones_mesa_virtual.sh`.
- [ ] **Step 4: Commit** `feat(video): driver E2E y wrapper para tutoriales de operaciones de mesa`

---

### Task 4: Grabación real y verificación visual + técnica

**Files:**
- Generate (local, gitignored): `videos/tutorial_cambiar_mesa_HD.mp4`, `videos/tutorial_operaciones_mesa_1_a_5_HD.mp4`
- Generate (local): `videos/tutorial_cambiar_mesa_HD.srt`, `videos/tutorial_operaciones_mesa_1_a_5_HD.srt`

- [ ] **Step 1:** Ejecutar `./e2e_video_operaciones_mesa_virtual.sh > /tmp/opencode/video_mesas/run.log 2>&1` (con `NotificationTimeoutSeconds`, sin polling).
- [ ] **Step 2:** Verificar salida técnica con `ffprobe` en ambos MP4:
  - `h264`, `yuv420p`, `1280×720`, `24 fps`
  - `aac`, `48000 Hz`, `stereo`
  - `tutorial_cambiar_mesa_HD.mp4`: `60–85 s`
  - `tutorial_operaciones_mesa_1_a_5_HD.mp4`: `210–270 s`
  - **Sin cola de audio extraña** en los últimos 5 s (leer transcript de cierre con `read_file`).
- [ ] **Step 3:** Inspección visual real de ambos MP4 (`read_file` en hojas de contactos PNG + muestreo de frames clave con `read_file` en modo `video/mp4`):
  - [ ] Nombre del restaurante **completo** en cabecera (cero `Restaura...`).
  - [ ] **Un solo** `A− 150% A+` en el encabezado pastel (sin fila de migas ni duplicado en Split).
  - [ ] `Quitar` no tapa `USD $`; `SALON PRINCIPAL (P)` completo.
  - [ ] Confirmación `Cuenta #... trasladada` en `uxDescEncabezado` (título `ATENCIÓN DIRECTA (SPLIT)` intacto).
  - [ ] *Lower-third* legible sin tapar botones `Usuarios`/`Inventario` ni diálogos.
  - [ ] Diálogos de las 5 operaciones nítidos y errores en rojo visibles.
  - [ ] Audio sincronizado con cada transición de escena.
- [ ] **Step 4:** Si algún frame/timing requiere ajuste, editar **solo** `scripts/guion_operaciones_mesa.json` (TTS cacheado) o pausas del driver y re-ejecutar únicamente lo afectado (`ensamblar` solo tarda segundos si el MKV ya está bien).

---

### Task 5: Cierre e higiene

- [ ] **Step 1:** Confirmar `git status --short` (no commitear `*.mp4`, `*.mkv`, ni cachés; decidir explícitamente si los `.srt` van trackeados junto a `docs/` o en `videos/`).
- [ ] **Step 2:** Registrar snapshot en `bitacora-contexto-produccion.md` (`comando → log → PASS`, duraciones, tamaños y rutas de los 2 MP4 + hojas de contactos).
- [ ] **Step 3:** Preguntar al usuario antes de `git push origin main` (regla `ub-mode`) y limpiar `/tmp/opencode/backup_videos_2026-12-28/` una vez aprobados los nuevos videos.
