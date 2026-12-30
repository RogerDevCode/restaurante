# Plan Detallado (Auditado por Redteam): Actualización Segura y Versionado para Técnicos Instaladores

**Fecha:** 2026-12-30  
**Estado:** Validado y endurecido tras revisión adversarial Redteam (**6 CRITICAL, 5 HIGH, 5 MEDIUM, 2 LOW** incorporados).  
**Alcance:** Empaquetado reproducible, instalación nueva, actualización sobre versión anterior (monolítico y cliente/servidor), verificación pre/post-vuelo, trazabilidad y reversión segura.  
**Esquema BD:** Sin migración nueva (`VERSION_ESQUEMA = 27`).  
**Compatibilidad:** Windows 10/11 + Linux, modo monolítico (`Restaurante.jar`) y modo separado (`RestauranteBackend.jar` + `RestauranteCliente.jar`).

---

## 0. Hallazgos Reales Verificados en el Código (Auditoría Inicial + Redteam)

### Bloqueantes críticos ya presentes o descubiertos en el código actual
1. **`instalador_inteligente_1clic.ps1:1994` y `:1852`:** sin `-Produccion`, el instalador corre `--seed-demo` incondicionalmente sobre BD viva (inyecta usuarios demo y 7 días de ventas falsas) e importa `BD-con-platos.sql` si `platos==0` o `salas==0`.
2. **`instalador_inteligente_1clic.ps1:1493-1504` (Redteam C5):** si el técnico abre el instalador desde una carpeta temporal (ej. `Descargas\Restaurante_v2.1\`), `PathName` del servicio `RestauranteMySQL` difiere de `$AppDir` y **el instalador ejecuta `sc.exe delete "RestauranteMySQL"` borrando el servicio de producción** antes de cualquier guarda de tablas.
3. **`instalador_inteligente_1clic.ps1:1982` y `:1927-1944`:** solo loguea procesos Java activos sin detenerlos/bloquearlos antes de migrar, y reasigna silenciosamente `API_PORT` (`8080→8081`) dejando desconectadas cajas, tablets y KDS.
4. **Endpoint real es `/api/v1/health` (Redteam C1):** `AplicacionBackend.java:199` y `ClienteHttpBackend.java:130` usan `/api/v1/health` (NO `/api/v1/salud`; corregir también el Javadoc engañoso en `AdaptadorOperacionHttp.java:53`).
5. **Restauración de BD y respaldo incompleto (Redteam C2):**
   - `restaurante_app` no tiene privilegio `DROP` (`instalador_inteligente_1clic.ps1:1799`, `InstaladoresSeguridadTest.java:203`). Invocar `--restaurar-respaldo` con `restaurante_app` falla en `DROP TABLE` y **deja la BD bloqueada en `MANTENIMIENTO`**.
   - `ServicioRespaldoBaseDatos.TABLAS_PERMITIDAS_RESPALDO` (`:73-96`) **omite 5 tablas de producción**: `inventario_movimientos`, `plato_grupo_variantes`, `plato_variante_opcion`, `ledger_fiscal`, `ledger_fiscal_ancla`.
   - `TABLAS_PROTEGIDAS_INFRAESTRUCTURA` (`:98-102`) excluye `schema_migrations`, causando split-brain de esquema si se revierte una migración con `--restaurar-respaldo`.
6. **`ARTEFACTOS.sha256` y `licencia.lic` (Redteam C4):** `generar_restaurante_ejecutable.sh:141,161,184`, `generar_restaurante_ejecutable.ps1:419,430-436` y `empaquetar_produccion.sh:120` incluyen `licencia.lic` (copia de `licencia_demo.lic`) en el ZIP y en `ARTEFACTOS.sha256` (y `.ps1` incluye `runtime/cache/*`). En cualquier local comercial provocaría **sobrescritura de licencia** o **rollback automático del 100 % al validar hashes**.
7. **`empaquetar_produccion.sh:57,77` y `generar_restaurante_ejecutable.ps1:145-398` (Redteam H3):** faltan los 3 JARs de Jackson 2.23.0, `RestauranteLauncher.jar` y `ARTEFACTOS.sha256` en `empaquetar_produccion.sh`; y `.ps1` omite `RestauranteLauncher.jar`, `instalacion_completa_un_clic_vzla.bat`, `verificar_version_bd.bat` y `configurar_tunel_remoto.bat`.
8. **`VerificadorSaludJdbc.java:18`:** `VERSION_ESQUEMA_MINIMA = 26` permite arrancar el backend sobre una BD V26 y fallar luego en runtime sobre columnas V27 (`platos.oculto`, `pedido_pagos.referencia`/cuotas).
9. **`verificar_version_bd.bat` (Redteam H5):** contiene `chcp 65001` (prohibido por `InstaladoresSeguridadTest.java:137-138`), asume `-u root -p` en vez de `.env` y no busca `runtime\mysql\bin\mysql.exe`.

---

## 1. Decisiones Arquitectónicas e Invariantes (No Negociables)

- **Carpeta estable de datos/servicio + backup versionado de binarios:** `$AppDir` (ej. `C:\Restaurante\`) permanece estable para `RestauranteMySQL`, `runtime\`, `.env`, `licencia.lic`, `respaldos\`, `facturas\`, `pdf\` y `logs\`. Los ejecutables previos se respaldan en `backups_app\pre_actualizacion_<YYYYMMDD_HHMMSS>_v<ant>\`, se limpian y reemplazan `lib\*.jar` y JARs principales, y se re-apuntan/retiran accesos directos obsoletos.
- **Protección contra ejecución in-place (Redteam C6):** `actualizar_sistema.ps1` compara rutas canónicas (`[IO.Path]::GetFullPath`); si `$SourceDir == $DestDir`, **nunca ejecuta `Remove-Item lib\*.jar` ni sobrescribe `backups_app\`** — entra en modo in-place seguro (valida `ARTEFACTOS.sha256`, avisa que binarios ya estaban copiados, ejecuta respaldo BD + `--migrate-db` + conteos + informe) o exige extraer en carpeta temporal.
- **Privilegios mínimos intactos (Redteam C2):** jamás otorgar `DROP` a `restaurante_app`. Los respaldos pre-actualización combinan `--respaldar` (firmado HMAC, tras incluir las 5 tablas faltantes) + `mysqldump --no-tablespaces --single-transaction` (con `schema_migrations` y las 29 tablas). La reversión de BD (`Modo [2]`) usa `mysql.exe` con credencial privilegiada (`runtime\mysql-data\.root_secret` o `Read-Host -AsSecureString`, mismo patrón que `clean-db.bat --profundo`).
- **Cierre seguro (no `kill -9` silencioso):** detener servicio/backend limpiamente, dar espera activa (15 s) y abortar si puertos `49200` / `API_PORT` o procesos `Restaurante*.jar` siguen activos.
- **Escritorio real bajo UAC (Redteam L1):** propagar `REST2026_CALLER_DESKTOP_B64` (mismo patrón que `instalacion_completa_un_clic.bat:156`) y filtrar siempre el informe con `Protect-LogText`.
- **Reglas de codificación Windows (`InstaladoresSeguridadTest`):** todos los `.bat`/`.vbs` en **ASCII puro (≤ 127) + CRLF** y **sin `chcp 65001`**; todos los `.ps1` en **UTF-8 con BOM + CRLF**.
- **Cero `com/mysql/` en `RestauranteCliente.jar`.**

---

## 2. Tareas Ordenadas (Ejecución Lineal con TDD Estricto)

---

### Task 1 — Fuente única de versión (`VersionSistema`), los 5 POMs y Manifests sin hardcodes
*(Incorpora Redteam C3, M5 y L2)*

- **Crear:**
  - `restaurante-shared/src/main/java/com/restaurante/shared/config/VersionSistema.java`:
    - `public static final int VERSION_ESQUEMA_BD = 27;`
    - Lee `version-sistema.properties` del classpath (con fallback seguro si falta).
    - `versionAplicacion()`, `commitCorto()`, `fechaCompilacion()` (`YYYY-MM-DD`, determinista para `VERIFICAR_ZIP_REPRODUCIBLE=SI`), `etiquetaCompleta()` (`"v2.1.0 (2026-12-30 · d65434f) · BD V27"`).
    - `compatibilidadEsquema(int versionCliente, Integer versionServidor)` → `COMPATIBLE | CLIENTE_DESACTUALIZADO | SERVIDOR_DESACTUALIZADO | DESCONOCIDO`.
  - `restaurante-shared/src/test/java/com/restaurante/shared/config/VersionSistemaTest.java`.
- **Modificar:**
  - **Los 5 POMs sincronizados** (`pom.xml`, `restaurante-shared/pom.xml`, `restaurante-backend/pom.xml`, `restaurante-swing/pom.xml`, `restaurante-launcher/pom.xml`): actualizar versión a `2.1.0`.
  - `restaurante-shared/pom.xml`: en fase `generate-resources`, usar `maven-antrun-plugin` (ya declarado y offline) para generar `target/generated-resources/version-sistema.properties` con `app.version=${project.version}`, `build.date` (`YYYY-MM-DD`), `git.commit` (`git rev-parse --short HEAD`, fallback `local`) y `db.schema=27`.
  - `restaurante-backend/pom.xml`, `restaurante-swing/pom.xml`, `restaurante-launcher/pom.xml`: agregar `<manifestEntries>` (`Implementation-Version`, `DB-Schema-Version`) en `maven-shade-plugin` y `<finalName>` estable o copiar sin hardcodear versión.
  - Eliminar hardcodes `2.0.0-SNAPSHOT` en:
    - `build.xml:241,244,247` (copiar usando `<first>` / `<fileset includes="restaurante-*-*.jar" excludes="original-*.jar"/>` y copiar también `dist/RestauranteLauncher.jar` + inyectar `MANIFEST.MF` en `dist/Restaurante.jar`).
    - `generar_restaurante_ejecutable.sh:16` (resolver `restaurante-launcher/target/restaurante-launcher-*.jar` excluyendo `original-*`).
    - `e2e_fase6_remota_virtual.sh:159,180`, `e2e_tablet_mesero_virtual.sh:141`, `e2e_video_impresion_cocina_virtual.sh:184,210`.
  - `restaurante-backend/src/main/java/com/restaurante/backend/config/ConfiguracionBackend.java:216`: `versionAplicacion()` delega en `VersionSistema.versionAplicacion()` (deja de devolver `"dev"`).
  - `restaurante-shared/src/main/java/com/restaurante/shared/dto/RespuestaSaludDto.java`: agregar `Integer versionEsquemaEsperada` y `String commitCompilacion` **conservando los constructores sobrecargados de 5 y 6 argumentos** (Redteam M5).
- **Verificación:** `./mvnw -pl restaurante-shared test`.

---

### Task 2 — Sincronización estricta de `VERSION_ESQUEMA = 27` y tablas faltantes en `ServicioRespaldoBaseDatos`
*(Incorpora Redteam C1, C2 y M5)*

- **Modificar:**
  - `src/infraestructura/MigradorEsquemaJdbc.java`: `VERSION_ESQUEMA = VersionSistema.VERSION_ESQUEMA_BD`.
  - `restaurante-backend/src/main/java/com/restaurante/backend/salud/VerificadorSaludJdbc.java`:
    - `VERSION_ESQUEMA_MINIMA = VersionSistema.VERSION_ESQUEMA_BD;` (**27**).
    - Ampliar `existenMarcadoresV27(Connection)` añadiendo `platos.oculto` y `pedido_pagos.referencia` (total 9 marcadores).
    - Mensaje de error claro: versión encontrada vs requerida (`V27`) + acción `actualizar_sistema.bat`.
  - `restaurante-backend/src/main/java/com/restaurante/backend/salud/ServicioSaludBackend.java`: incluir `VersionSistema.versionAplicacion()`, `VersionSistema.VERSION_ESQUEMA_BD` y `VersionSistema.commitCorto()` en `RespuestaSaludDto` servido por `GET /api/v1/health`.
  - `restaurante-swing/src/main/java/com/restaurante/swing/cliente/AdaptadorOperacionHttp.java:53`: corregir Javadoc (`/api/v1/health`) y agregar `consultarSaludSegura()`.
  - `src/Servicio/ServicioRespaldoBaseDatos.java:73-96` (Redteam C2): incorporar a `TABLAS_PERMITIDAS_RESPALDO` las 5 tablas omitidas (`inventario_movimientos`, `plato_grupo_variantes`, `plato_variante_opcion`, `ledger_fiscal`, `ledger_fiscal_ancla`) en orden respetando llaves foráneas.
- **Tests TDD:**
  - `VerificadorSaludJdbcTest.java`: guarda `VERSION_ESQUEMA_MINIMA == VersionSistema.VERSION_ESQUEMA_BD`; V26 rechazada; V27 aceptada; `version=0` con/sin marcadores V27.
  - `SincronizacionVersionEsquemaTest.java` (`restaurante-swing`): `MigradorEsquemaJdbc.versionEsquemaActual() == VersionSistema.VERSION_ESQUEMA_BD` y verificación de que `TABLAS_PERMITIDAS_RESPALDO` cubre las 29 tablas de negocio (menos `TABLAS_PROTEGIDAS_INFRAESTRUCTURA`).
- **Verificación:** `./mvnw -pl restaurante-shared,restaurante-backend -am test`.

---

### Task 3 — CLI `--version`, Visibilidad en UI y Validación Cliente ↔ Backend en `FrmLogin`
*(Incorpora Redteam C1, H2, M1 y M2)*

- **Modificar:**
  - `src/restaurante/Restaurante.java` y `RestauranteBackendMain.java` (Redteam M2): evaluar `--version` en la **primera línea de `main(String[] args)`** (antes de logs, lock puerto `49200`, `.env` o BD), imprimiendo:
    ```ini
    APP_VERSION=2.1.0
    BUILD_DATE=2026-12-30
    GIT_COMMIT=<sha>
    DB_SCHEMA=27
    ```
    y saliendo con código `0`.
  - `src/Vista/Sistema.java`:
    - *Acerca de* (`panelAcercaDe:10574`): mostrar `VersionSistema.etiquetaCompleta()` usando `AjusteTextoUi.crearTextoEnvolvente(...)` o `marcarTruncadoIntencional(lblVersion)` (Redteam M1, cero clipping en `SolapesUiAcercaDeTest`).
    - Footers de *Dashboard* y *Configuración*: mostrar `App v<ver> (<commit>) · Base de datos · Migración aplicada: V27 (al día)` (con `marcarTruncadoIntencional`).
  - `src/Vista/FrmLogin.java` y `src/restaurante/Restaurante.java:386` (Redteam H2):
    - **Conservar el constructor de 2 argumentos** `FrmLogin(LoginControlador, Function<Usuario, Sistema>)` delegando a una sobrecarga de 3 argumentos `FrmLogin(..., Supplier<RespuestaSaludDto> proveedorSalud)` (inyectada desde `Restaurante.java:386` cuando `nuevo.esModoRemoto()` usando `nuevo.adaptadorOperacion()::consultarSaludSegura`).
    - **Conservar intacto** el pie `"Una experiencia simple, cada día."` (contrato `SolapesUiLoginTest.java:53`) y agregar debajo/junto un `JLabel` compacto de versión (sin provocar scrollbar en `scrollBienvenida` a `1350×728@150%`).
    - Montar en `NORTH` del formulario un banner de compatibilidad oculto por defecto (`setVisible(false)`):
      - Si falla compatibilidad de esquema contra `/api/v1/health` → banner rojo visible: *"Versión incompatible: esta caja es vX (BD V26) y el servidor es vY (BD V27). Ejecute actualizar_sistema.bat."*
      - Si coincide el esquema pero difiere el build → aviso ámbar discreto.
- **Tests TDD (Xvfb):**
  - `CompatibilidadVersionClienteServidorUiTest.java`: 3 estados + `DetectorSolapesUi` en `FrmLogin` (`850×560@150%`, `1350×728@150%`).
  - Actualizar `FooterVersionMigracionUiTest.java` (Redteam M1).
  - Verificación: `xvfb-run -a ./mvnw -pl restaurante-swing -am -Dtest="CompatibilidadVersionClienteServidorUiTest,FooterVersionMigracionUiTest,SolapesUiLoginTest,SolapesUiAcercaDeTest,SolapesUiMatrizTest" -Dsurefire.failIfNoSpecifiedTests=false test`.

---

### Task 4 — Unificar Empaquetadores, Fix `empaquetar_produccion.sh`, `VERSION.txt` y `ARTEFACTOS.sha256` Limpio
*(Incorpora Redteam C3, C4, H3, M3 y L2)*

- **Modificar `empaquetar_produccion.sh`, `generar_restaurante_ejecutable.sh` y `generar_restaurante_ejecutable.ps1`:**
  - **Fix Jackson + Launcher (Redteam H3):** los 3 empaquetadores incluyen exactamente los **9 JARs** en `lib/` (incluyendo `jackson-core-2.23.0.jar`, `jackson-databind-2.23.0.jar`, `jackson-annotations-2.23.jar`) y los **4 JARs** principales (`Restaurante.jar`, `RestauranteBackend.jar`, `RestauranteCliente.jar`, `RestauranteLauncher.jar`).
  - **Fix `licencia.lic` y `ARTEFACTOS.sha256` (Redteam C4):** retirar `licencia.lic` del ZIP y de `ARTEFACTOS.sha256` en los **3 empaquetadores** (conservar solo `licencia_demo.lic` y `capip_publica.der`; nunca incluir `runtime/cache/*` en `ARTEFACTOS.sha256`).
  - **Generar `VERSION.txt` determinista (Redteam L2)** antes de calcular `ARTEFACTOS.sha256` y `construir_zip`:
    ```ini
    APP_VERSION=2.1.0
    BUILD_DATE=2026-12-30
    GIT_COMMIT=<sha>
    DB_SCHEMA=27
    BUILD_MODE=PRODUCCION
    ```
  - **Nombres de ZIP diferenciados (Redteam M3):**
    - `empaquetar_produccion.sh` genera por defecto `../Restaurante_2026_PROD_v<ver>_BD-V27_<YYYYMMDD>.zip` (o `DEMO` con `--demo`, con icono/acceso directo distintivo), respetando override por variable `ARCHIVO_ZIP` cuando se requiera compatibilidad con el nombre histórico `Restaurante_2026_Produccion.zip`.
    - Incluir `ARTEFACTOS.sha256`, `VERSION.txt`, `actualizar_sistema.bat/.ps1`, `revertir_actualizacion.bat/.ps1`, `verificar_version_bd.bat`, `instalacion_completa_un_clic_vzla.bat`, `configurar_tunel_remoto.bat` y `LEEME_ACTUALIZACION.txt` en los 3 empaquetadores.

---

### Task 5 — Blindar `instalador_inteligente_1clic.ps1` y `instalacion_completa_un_clic*.bat` (Controles P0)
*(Incorpora Redteam C5, M4)*

- **Modificar `instalador_inteligente_1clic.ps1`, `instalacion_completa_un_clic.bat` y `instalacion_completa_un_clic_vzla.bat`:**
  - **Paso 0 (ANTES de Paso 3 / `sc.exe delete`, Redteam C5):**
    - Consultar `Win32_Service(Name='RestauranteMySQL')` y extraer la ruta real desde `PathName`. Si apunta a una carpeta existente con `runtime\mysql-data\` **distinta** de `$AppDir`, **abortar de inmediato** mostrando la ruta real e indicando usar `actualizar_sistema.bat` (jamás ejecutar `sc.exe delete` automáticamente sobre una instalación viva).
    - Escanear únicamente rutas acotadas (`C:\Restaurante*`, `%ProgramFiles%\Restaurante*`, `%LOCALAPPDATA%\Restaurante*` y destino de accesos directos, excluyendo `$PSScriptRoot` y `backups_app\`). Si detecta 2 instalaciones reales distintas, **bloquear y mostrar ambas rutas**.
  - **Modo `-Actualizar` (`--actualizar`) explícito y automático (P0):**
    - Si existe BD `restaurante` con tablas núcleo (`coreTablas >= 4`) **o** `.env` configurado con datos: activar automáticamente modo actualización y **bloquear incondicionalmente** `--seed-demo` (`:1994`) y la importación de `BD.sql` / `BD-con-platos.sql` (`:1852`), incluso sin `-Produccion`.
  - **Integridad previa del paquete:** verificar `VERSION.txt` y `ARTEFACTOS.sha256` antes de tocar nada.
  - **Cierre seguro de procesos (`:1982`):** detener servicio/backend limpiamente, esperar hasta 15 s liberación de puertos `49200` / `API_PORT` y procesos `Restaurante*.jar`, y **abortar** si persisten activos.
  - **Preservación de `.env` y `API_PORT` (`:1915-1949`):** en upgrade no regenerar `AUTH_TOKEN_SECRET`, `BACKUP_HMAC_KEY`, `DB_PASSWORD`, `IMPRESORA_TICKETS` ni `RESTAURANTE_API_URL`. Si `API_PORT` está ocupado, **bloquear y mostrar qué proceso lo ocupa** (advirtiendo que cambiar el puerto desconecta cajas/tablets/KDS).
  - **Licencia:** solo crear `licencia.lic` desde `licencia_demo.lic` si **no existe** `licencia.lic` en destino.
  - **Accesos directos:** actualizar accesos directos en Escritorio/Menú Inicio y retirar iconos obsoletos.
  - **`instalacion_completa_un_clic_vzla.bat` (Redteam M4):** añadir soporte `--actualizar` y eliminar el fallback muerto a `instalar_acceso_directo.ps1` (`:141-147`).

---

### Task 6 — Actualizador Dedicado 1-Clic (`actualizar_sistema.bat` + `actualizar_sistema.ps1`), Conteos Antes/Después e Informe
*(Incorpora Redteam C1, C2, C4, C6, H4 y L1)*

- **Crear `actualizar_sistema.bat` (ASCII + CRLF, propaga `REST2026_CALLER_DESKTOP_B64`) y `actualizar_sistema.ps1` (UTF-8 BOM + CRLF):**
  1. **Validación previa del paquete:** lee `VERSION.txt` y verifica hashes en `ARTEFACTOS.sha256` con `Get-FileHash -Algorithm SHA256` (excluyendo `.env`, `licencia.lic` y `runtime/cache/*`).
  2. **Detección de destino + guarda `$SourceDir == $DestDir` (Redteam C6):**
     - Localiza la instalación existente vía `RestauranteMySQL`, accesos directos o rutas acotadas; bloquea si hay 2 instalaciones.
     - Si `[IO.Path]::GetFullPath($SourceDir) -eq [IO.Path]::GetFullPath($DestDir)`: **NO borra `lib\*.jar` ni sobrescribe `backups_app\`**; entra en modo in-place (valida hashes, avisa que los binarios ya estaban reemplazados y corre respaldo BD + migración + conteos + informe).
  3. **Resumen pre-vuelo + confirmación:**
     - Muestra ruta detectada, modo (`Servidor/Monolítico` vs `Solo Caja Cliente`), nombre del restaurante (`config.nombre`), puerto MySQL/API, versión app `anterior → nueva` (vía `--version` / `VERSION.txt`) y esquema BD `actual → 27`.
     - Bloquea downgrade (`actual > 27`).
     - Muestra lista explícita de qué **NO** se hará (`no BD.sql`, `no seed-demo`, `.env / licencia.lic / runtime intactos`).
     - Exige escribir `ACTUALIZAR`.
  4. **Cierre y bloqueo de procesos:** detiene servicio/backend limpiamente, valida puertos `49200` y `API_PORT` libres y aborta si quedan procesos `Restaurante*.jar`.
  5. **Conteos "ANTES" + Respaldo dual verificado (Redteam C2 y H4, solo Servidor/Monolítico):**
     - Consulta conteos actuales de `pedidos`, `platos`, `usuarios` y `cierres_caja`.
     - Asegura `BACKUP_HMAC_KEY` en `.env` solo si faltaba (sin rotar la existente).
     - Ejecuta con el **JAR nuevo** (`-cp "$SourceDir\Restaurante.jar;$SourceDir\lib\*" restaurante.Restaurante --respaldar` con `WorkingDirectory = $DestDir` y removiendo `RESTAURANTE_API_URL`) + `--verificar-respaldo <sql>` (documentando que sin `CREATE DATABASE` valida HMAC + sintaxis SQL), mostrando ruta, tamaño y SHA-256.
     - Ejecuta **además** un respaldo `mysqldump --no-tablespaces --single-transaction` (29 tablas + `schema_migrations`) en `respaldos\pre_actualizacion_full_<ts>.sql` (para permitir reversión limpia de esquema en Task 7).
     - Respalda binarios previos de destino (`*.jar`, `lib\`, scripts, `VERSION.txt`) en `backups_app\pre_actualizacion_<ts>_v<ant>\`.
  6. **Actualización limpia de binarios y `lib\` (si `$SourceDir != $DestDir`):**
     - Limpia `destino\lib\*.jar`, copia los 9 JARs nuevos + 4 JARs principales + scripts + `VERSION.txt` + `ARTEFACTOS.sha256` (jamás toca `.env`, `licencia.lic`, `respaldos\`, `facturas\`, `pdf\`, `logs\`, `runtime\`, `backups_app\`).
     - Re-valida `ARTEFACTOS.sha256` sobre artefactos gestionados en destino; si falla uno solo, restaura automáticamente desde `backups_app\pre_actualizacion_<ts>_v<ant>\` y aborta.
     - Re-apunta accesos directos y retira duplicados obsoletos.
  7. **Migración + Verificación "DESPUÉS" (Redteam C1):**
     - En Servidor/Monolítico: ejecuta `-cp "$DestDir\Restaurante.jar;$DestDir\lib\*" restaurante.Restaurante --migrate-db` (sin `RESTAURANTE_API_URL`), confirma `schema_migrations = V27`, vuelve a contar `pedidos`, `platos`, `usuarios`, `cierres_caja` y **verifica igualdad exacta** con los conteos "ANTES"; si el backend está habilitado, consulta `GET /api/v1/health` confirmando `HTTP 200` y `versionEsquemaBd == 27`.
     - En Solo Caja Cliente: omite BD local y consulta `GET <RESTAURANTE_API_URL>/api/v1/health` confirmando compatibilidad de esquema con el servidor.
  8. **Checklist post-instalación + Informe en Escritorio (Redteam L1):**
     - Muestra los 4 checks manuales de 5 min (login admin real, abrir mesa existente, ticket cocina/impresora, PWA/KDS + versión en Login/Acerca de) sin bloquear la finalización.
     - Escribe informe filtrado con `Protect-LogText` (cero secretos) en `<APP_DIR>\logs\ACTUALIZACION_<ts>.txt` y copia en el Escritorio del operador real (`REST2026_CALLER_DESKTOP_B64` → `ACTUALIZACION_YYYY-MM-DD.txt`).

---

### Task 7 — Reversión Segura (`revertir_actualizacion.bat`), `verificar_version_bd.bat` con `.env` y Separación de `mantenimiento_avanzado/`
*(Incorpora Redteam C2, H1 y H5)*

- **Crear `revertir_actualizacion.bat` (ASCII + CRLF) + `revertir_actualizacion.ps1` (UTF-8 BOM + CRLF):**
  - Verifica/detiene procesos `Restaurante*.jar` y puertos `49200` / `API_PORT`.
  - Detecta el último snapshot en `backups_app\pre_actualizacion_*` y el último dump en `respaldos\pre_actualizacion_full_*.sql`.
  - Presenta 2 modos explícitos:
    - `[1] Solo revertir ejecutables (JARs + lib/ + scripts)` — cero pérdida de ventas (válido si la BD no cambió de versión).
    - `[2] Revertir ejecutables + restaurar BD pre-actualización` — muestra fecha/hora del respaldo, advierte que **descarta ventas posteriores**, exige escribir `REVERTIR BD`, y restaura con `mysql.exe` usando credenciales privilegiadas (`runtime\mysql-data\.root_secret` o `Read-Host -AsSecureString`, **nunca** `restaurante_app` sin `DROP`, evitando el bloqueo en `MANTENIMIENTO` de Redteam C2).
- **Refactorizar `verificar_version_bd.bat` (Redteam H5):**
  - **Eliminar `chcp 65001`** y mantener ASCII puro + CRLF.
  - Buscar primero `%APP_DIR%runtime\mysql\bin\mysql.exe` antes de rutas globales.
  - Leer `.env` mediante PowerShell inline y pasar credenciales a `mysql.exe` vía `--defaults-extra-file` temporal con ACL restringida (soporta cualquier carácter especial `%!^&"=` en la contraseña sin inyección en `cmd.exe`), manteniendo `--root` con `Read-Host -AsSecureString` como opción explícita.
  - Imprimir veredicto claro: `[OK] Esquema V27 al dia` o `[ATENCION] Esquema V<X> requiere actualizacion a V27`.
- **Separar `mantenimiento_avanzado/` sin romper integraciones (Redteam H1):**
  - Mover en el paquete generado (`Restaurante_Ejecutable/mantenimiento_avanzado/`): `clean-db.bat/.sh`, `limpiar_*.sql`, `eliminar_ventas_y_tickets.*`, `limpiar_sql_ventas.py`, `demo_7dias_windows.*`, `actualizar_bd.bat`, `configurar_tunel_remoto.bat`.
  - Ajustar los **7 consumidores verificados** para soportar tanto raíz del repo como `mantenimiento_avanzado\`:
    1. `clean-db.bat` y `clean-db.sh`: resolver `APP_DIR` subiendo a `..` si existe `..\.env` (y buscar `BD.sql` en `APP_DIR` manteniendo `limpiar_*.sql` junto al script).
    2. `eliminar_ventas_y_tickets.bat`: resolver `APP_DIR` subiendo a `..` para `.env`, `runtime\`, `Restaurante.jar`, `lib\*`.
    3. `actualizar_bd.bat`: añadir fallback a `..\` para `.env`, `Restaurante.jar`, `lib\`.
    4. `demo_7dias_windows.ps1`: añadir fallback a `..\` para `Restaurante.jar` y `.env`.
    5. `configurar_tunel_remoto.bat`: crear `capip_claves_maestras\` en `APP_DIR` (`..\` si corre desde `mantenimiento_avanzado\`).
    6. `instalacion_completa_un_clic.bat:124-137` e `iniciar_restaurante.bat:93-102`: buscar `clean-db.bat` en `%~dp0mantenimiento_avanzado\clean-db.bat` con fallback a `%~dp0clean-db.bat`.
    7. `restaurante-launcher/src/main/java/com/restaurante/launcher/EjecutorMantenimientoSql.java:32`: buscar SQL en `appDir.resolve("mantenimiento_avanzado").resolve(nombre)` con fallback a `appDir.resolve(nombre)`.
  - En `generar_restaurante_ejecutable.sh:122` y `empaquetar_produccion.sh:111`: cambiar `-maxdepth 1` por `-maxdepth 2` (excluyendo `runtime/`) para normalizar CRLF también dentro de `mantenimiento_avanzado/`.
- **Crear `LEEME_ACTUALIZACION.txt`:** hoja de ruta de 1 página (≤ 30 líneas) en raíz del paquete: Local nuevo / Actualización servidor-monolítico / Actualización caja cliente / Reversión.

---

### Task 8 — Contratos de Seguridad Automatizados y Verificación Integral de Cierre
*(Incorpora Redteam M3, M4, M5)*

- **Espejar/ampliar contratos estáticos en Maven y legado:**
  - Actualizar `test/infraestructura/InstaladoresSeguridadTest.java` (añadiendo `actualizar_sistema.bat/.ps1`, `revertir_actualizacion.bat/.ps1`, `verificar_version_bd.bat`, `instalacion_completa_un_clic_vzla.bat`, lista de 9 librerías con Jackson 2.23.0, ausencia de `licencia.lic` en ZIP/`ARTEFACTOS.sha256`, Paso 0 `RestauranteMySQL`, bloqueo `--seed-demo`/`BD*.sql` en upgrade, `/api/v1/health`, subcarpeta `mantenimiento_avanzado/`).
  - Crear `restaurante-swing/src/test/java/infraestructura/InstaladoresContratosMavenTest.java` (Redteam M3) para que las guardas críticas corran automáticamente en `./mvnw test` sin depender solo del perfil `-Plegacy-tests`.
- **Gates finales obligatorios:**
  1. `xvfb-run -a ./mvnw clean test` (4 módulos, 0 fallos, JaCoCo sin regresión en `Vista` ni módulos tocados).
  2. `InstaladoresSeguridadTest` en verde (`-Plegacy-tests` contra BD desechable `3307` con guardas RT-01).
  3. `ant -q compile jar` + `java -jar dist/Restaurante.jar --version` y `java -jar dist/RestauranteBackend.jar --version` devuelven `APP_VERSION=2.1.0` / `DB_SCHEMA=27` y exit `0`.
  4. `./generar_restaurante_ejecutable.sh` y `./empaquetar_produccion.sh` exit `0` con:
     - `0` referencias `com/mysql/` en `RestauranteCliente.jar`.
     - `0` secretos ni `licencia.lic` en los ZIPs ni en `ARTEFACTOS.sha256`.
     - `9/9` JARs en `lib/` (con Jackson 2.23.0), `4/4` JARs principales, `VERSION.txt`, `ARTEFACTOS.sha256`, `LEEME_ACTUALIZACION.txt` y `mantenimiento_avanzado/` con CRLF normalizado.
  5. Integración MySQL 8.4 efímero (`3307`):
     - Backend rechaza BD en V26 con mensaje claro.
     - Tras `--migrate-db`, backend arranca OK y `GET /api/v1/health` devuelve `version: "2.1.0"`, `versionEsquemaBd: 27`, `versionEsquemaEsperada: 27`.
     - `--respaldar` incluye las 29 tablas de negocio (incluyendo `inventario_movimientos`, `plato_grupo_variantes`, `plato_variante_opcion`, `ledger_fiscal`, `ledger_fiscal_ancla`).
