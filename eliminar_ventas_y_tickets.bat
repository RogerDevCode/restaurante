@echo off
setlocal
title Eliminar Ventas y Tickets - Restaurante 2026
pushd "%~dp0" >nul 2>&1

echo ========================================================
echo  RESTAURANTE 2026 - ELIMINAR VENTAS, PEDIDOS Y TICKETS
echo ========================================================

if not "%~1"=="" goto :limpiar_archivo

echo.
echo  Seleccione una opcion:
echo    [1] Vaciar ventas y tickets de la BASE DE DATOS activa (MySQL)
echo    [2] Limpiar un archivo de respaldo SQL (ej: a1.sql)
echo    [0] Salir
echo.
set /p "OPCION=Opcion [1/2/0]: "

if "%OPCION%"=="1" goto :vaciar_bd
if "%OPCION%"=="2" goto :pedir_archivo
goto :salir

:pedir_archivo
set "ARCHIVO_INPUT=a1.sql"
if exist "%~dp0a1.sql" (
    set /p "ARCHIVO_INPUT=Ruta del archivo SQL [%ARCHIVO_INPUT%]: "
) else (
    set /p "ARCHIVO_INPUT=Ruta del archivo SQL a limpiar: "
)
if "%ARCHIVO_INPUT%"=="" set "ARCHIVO_INPUT=a1.sql"
set "PARAM_FILE=%ARCHIVO_INPUT%"
goto :ejecutar_limpieza_archivo

:limpiar_archivo
set "PARAM_FILE=%~1"

:ejecutar_limpieza_archivo
if not exist "%PARAM_FILE%" (
    echo [ERROR] No se encontro el archivo: "%PARAM_FILE%"
    goto :error
)

echo.
echo Procesando archivo: "%PARAM_FILE%"...

set "PYTHON_CMD="
for /f "delims=" %%P in ('where python.exe 2^>nul') do if not defined PYTHON_CMD set "PYTHON_CMD=%%P"
for /f "delims=" %%P in ('where python3.exe 2^>nul') do if not defined PYTHON_CMD set "PYTHON_CMD=%%P"

if defined PYTHON_CMD if exist "%~dp0limpiar_sql_ventas.py" (
    "%PYTHON_CMD%" "%~dp0limpiar_sql_ventas.py" "%PARAM_FILE%"
    if not errorlevel 1 goto :fin_archivo
)

echo Usando motor PowerShell nativo de Windows...
powershell -NoProfile -ExecutionPolicy Bypass -Command ^
    "$inFile = $env:PARAM_FILE; " ^
    "$base = [System.IO.Path]::GetFileNameWithoutExtension($inFile); " ^
    "$dir = [System.IO.Path]::GetDirectoryName($inFile); " ^
    "if ([string]::IsNullOrEmpty($dir)) { $dir = '.'; }; " ^
    "$outFile = Join-Path $dir ($base + '-sin-ventas.sql'); " ^
    "$txt = [System.IO.File]::ReadAllText($inFile, [System.Text.Encoding]::UTF8); " ^
    "$tables = @('pedidos','detalle_pedidos','pedido_pagos','pedido_liquidaciones','pedido_saldos_movimientos','cierres_caja','auditoria_pedidos','auditoria_cambios_precio','login_intentos','plato_favorito','comandas_marchas','comandas_marchas_detalle','ledger_fiscal','ledger_fiscal_ancla'); " ^
    "foreach ($t in $tables) { " ^
    "    $pAuto = '(?s)CREATE TABLE `' + $t + '`\s*\(.*?\)\s*ENGINE=[^;]+;'; " ^
    "    $txt = [regex]::Replace($txt, $pAuto, { param($m) [regex]::Replace($m.Value, 'AUTO_INCREMENT=\d+', 'AUTO_INCREMENT=1') }); " ^
    "    $pData = '(?s)/\*Data for the table `' + $t + '` \*/\s*insert\s+into\s+`' + $t + '`.*?;\s*'; " ^
    "    $txt = [regex]::Replace($txt, $pData, ('/*Data for the table `' + $t + '` */' + [Environment]::NewLine + [Environment]::NewLine)); " ^
    "}; " ^
    "[System.IO.File]::WriteAllText($outFile, $txt, [System.Text.UTF8Encoding]::new($false)); " ^
    "Write-Host '[OK] Archivo generado exitosamente: ' $outFile;"

if errorlevel 1 (
    echo [ERROR] No se pudo procesar el archivo SQL.
    goto :error
)

:fin_archivo
echo.
echo ========================================================
echo  ARCHIVO SQL DEPURADO CON EXITO
echo  Se eliminaron pedidos, ventas, pagos y auditorias.
echo  Contadores AUTO_INCREMENT reiniciados a 1.
echo ========================================================
echo.
pause
popd >nul 2>&1
exit /b 0

:vaciar_bd
echo.
echo ========================================================
echo  [ATENCION] VACIADO DE VENTAS EN BASE DE DATOS ACTIVA
echo ========================================================
echo  Este proceso:
echo    - ELIMINA pedidos anteriores, consumos, pagos y cierres.
echo    - REINICIA el contador de pedidos al numero 1.
echo    - LIBERA todas las mesas de todas las salas.
echo    - CONSERVA platos, precios, categorias, salas, mesas,
echo      mesoneros, clientes, usuarios y configuracion.
echo.
echo  Se creara un respaldo preventivo antes de la limpieza.
echo ========================================================
echo.
set /p "CONFIRMA=Desea continuar? (Escriba S para SI, o N para Cancelar): "
if /i not "%CONFIRMA%"=="S" (
    echo Operacion cancelada.
    goto :salir
)

set "APP_DIR=%~dp0"
if not exist "%APP_DIR%.env" if exist "%~dp0..\.env" set "APP_DIR=%~dp0..\"
if not exist "%APP_DIR%.env" if exist "%~dp0Restaurante_Ejecutable\.env" set "APP_DIR=%~dp0Restaurante_Ejecutable\"

set "SQL_FILE=%~dp0eliminar_ventas_y_tickets.sql"
if not exist "%SQL_FILE%" if exist "%APP_DIR%eliminar_ventas_y_tickets.sql" set "SQL_FILE=%APP_DIR%eliminar_ventas_y_tickets.sql"
if not exist "%SQL_FILE%" if exist "%APP_DIR%mantenimiento_avanzado\eliminar_ventas_y_tickets.sql" set "SQL_FILE=%APP_DIR%mantenimiento_avanzado\eliminar_ventas_y_tickets.sql"
if not exist "%SQL_FILE%" (
    echo [ERROR] No se encontro el archivo "%SQL_FILE%"
    goto :error
)

echo.
echo [1/3] Localizando cliente MySQL (mysql.exe)...
sc query RestauranteMySQL >nul 2>&1
if %errorlevel% equ 0 net start RestauranteMySQL >nul 2>&1
set "MYSQL_CMD="
set "MYSQLDUMP_CMD="

if exist "%APP_DIR%runtime\mysql\bin\mysql.exe" (
    set "MYSQL_CMD=%APP_DIR%runtime\mysql\bin\mysql.exe"
    set "MYSQLDUMP_CMD=%APP_DIR%runtime\mysql\bin\mysqldump.exe"
)
if not defined MYSQL_CMD if exist "%~dp0runtime\mysql\bin\mysql.exe" (
    set "MYSQL_CMD=%~dp0runtime\mysql\bin\mysql.exe"
    set "MYSQLDUMP_CMD=%~dp0runtime\mysql\bin\mysqldump.exe"
)
if not defined MYSQL_CMD for /f "delims=" %%I in ('where mysql.exe 2^>nul') do if not defined MYSQL_CMD set "MYSQL_CMD=%%I"
if not defined MYSQLDUMP_CMD for /f "delims=" %%I in ('where mysqldump.exe 2^>nul') do if not defined MYSQLDUMP_CMD set "MYSQLDUMP_CMD=%%I"

if not defined MYSQL_CMD (
    for %%P in (
        "%ProgramFiles%\MySQL\MySQL Server 8.4\bin"
        "%ProgramFiles%\MySQL\MySQL Server 8.0\bin"
        "%ProgramFiles%\MySQL\MySQL Server 5.7\bin"
        "%ProgramFiles(x86)%\MySQL\MySQL Server 8.0\bin"
        "C:\xampp\mysql\bin"
        "C:\MySQL\bin"
    ) do (
        if not defined MYSQL_CMD if exist "%%~P\mysql.exe" (
            set "MYSQL_CMD=%%~P\mysql.exe"
            set "MYSQLDUMP_CMD=%%~P\mysqldump.exe"
        )
    )
)

if not defined MYSQL_CMD (
    echo [ERROR] No se encontro mysql.exe en PATH ni en rutas estandar.
    goto :error
)

set "ENV_FILE=%APP_DIR%.env"
echo [2/3] Generando respaldo preventivo y [3/3] ejecutando vaciado...
powershell -NoProfile -ExecutionPolicy Bypass -Command ^
    "$ErrorActionPreference = 'Stop'; $q = [char]34; $sq = [char]39; " ^
    "$envPath = $env:ENV_FILE; $sqlPath = $env:SQL_FILE; $mysqlExe = $env:MYSQL_CMD; $dumpExe = $env:MYSQLDUMP_CMD; " ^
    "$cfg = @{ host='127.0.0.1'; port='3306'; db='restaurante'; user='admin'; pass='admin' }; " ^
    "if (Test-Path -LiteralPath $envPath) { " ^
    "  $m = @{}; " ^
    "  foreach ($l in [IO.File]::ReadAllLines($envPath, [Text.Encoding]::UTF8)) { " ^
    "    $t = $l.TrimStart([char]0xFEFF).Trim(); if (-not $t -or $t.StartsWith('#')) { continue }; " ^
    "    $i = $t.IndexOf('='); if ($i -gt 0) { " ^
    "      $k = $t.Substring(0,$i).Trim(); $v = $t.Substring($i+1).Trim(); " ^
    "      if ($v.Length -ge 2 -and (($v.StartsWith($q) -and $v.EndsWith($q)) -or ($v.StartsWith($sq) -and $v.EndsWith($sq)))) { $v = $v.Substring(1,$v.Length-2) }; " ^
    "      $m[$k] = $v " ^
    "    } " ^
    "  }; " ^
    "  if ($m['DB_HOST']) { $cfg.host = $m['DB_HOST'] } elseif ($m['MYSQL_HOST']) { $cfg.host = $m['MYSQL_HOST'] }; " ^
    "  if ($m['DB_PORT']) { $cfg.port = $m['DB_PORT'] } elseif ($m['MYSQL_PORT']) { $cfg.port = $m['MYSQL_PORT'] }; " ^
    "  if ($m['DB_NAME']) { $cfg.db = $m['DB_NAME'] } elseif ($m['MYSQL_DATABASE']) { $cfg.db = $m['MYSQL_DATABASE'] }; " ^
    "  if ($m['DB_USER']) { $cfg.user = $m['DB_USER'] } elseif ($m['MYSQL_USER']) { $cfg.user = $m['MYSQL_USER'] }; " ^
    "  if ($m.ContainsKey('DB_PASSWORD')) { $cfg.pass = $m['DB_PASSWORD'] } elseif ($m.ContainsKey('MYSQL_PASSWORD')) { $cfg.pass = $m['MYSQL_PASSWORD'] } elseif ($m.ContainsKey('DB_PASS')) { $cfg.pass = $m['DB_PASS'] } " ^
    "}; " ^
    "$cnf = Join-Path $env:TEMP ('rest-del-' + [guid]::NewGuid().ToString('N') + '.cnf'); " ^
    "try { " ^
    "  $esc = $cfg.pass.Replace('\','\\').Replace($q,('\' + $q)).Replace([char]13,'').Replace([char]10,''); " ^
    "  [IO.File]::WriteAllLines($cnf, @('[client]', ('user=' + $cfg.user), ('password=' + $q + $esc + $q), ('host=' + $cfg.host), ('port=' + $cfg.port)), [Text.UTF8Encoding]::new($false)); " ^
    "  $acl = Get-Acl -LiteralPath $cnf; $acl.SetAccessRuleProtection($true,$false); " ^
    "  $acl.SetAccessRule((New-Object Security.AccessControl.FileSystemAccessRule([Security.Principal.WindowsIdentity]::GetCurrent().User,'FullControl','Allow'))); " ^
    "  Set-Acl -LiteralPath $cnf -AclObject $acl; " ^
    "  $dt = Get-Date -Format 'yyyyMMdd_HHmmss'; " ^
    "  $bak = Join-Path $env:APP_DIR ('respaldo_antes_de_eliminar_ventas_' + $dt + '.sql'); " ^
    "  if ($dumpExe -and (Test-Path -LiteralPath $dumpExe)) { " ^
    "    $p = Start-Process -FilePath $dumpExe -ArgumentList ($q + '--defaults-extra-file=' + $cnf + $q + ' --single-transaction ' + $cfg.db) -RedirectStandardOutput $bak -NoNewWindow -Wait -PassThru; " ^
    "    if ($p.ExitCode -ne 0 -or -not (Test-Path -LiteralPath $bak) -or (Get-Item -LiteralPath $bak).Length -lt 200) { throw 'Fallo el respaldo preventivo con mysqldump. Se aborta el vaciado para proteger sus datos.' }; " ^
    "    Write-Host ('  - Respaldo guardado exitosamente en: ' + $bak) " ^
    "  } else { throw 'No se encontro mysqldump.exe; se aborta el vaciado por seguridad.' }; " ^
    "  $sqlRaw = [IO.File]::ReadAllText($sqlPath, [Text.Encoding]::UTF8); " ^
    "  $sqlRaw | & $mysqlExe ('--defaults-extra-file=' + $cnf) '--default-character-set=utf8mb4' $cfg.db; " ^
    "  if ($LASTEXITCODE -ne 0) { throw ('mysql.exe devolvio codigo ' + $LASTEXITCODE) } " ^
    "} finally { if (Test-Path -LiteralPath $cnf) { Remove-Item -LiteralPath $cnf -Force -ErrorAction SilentlyContinue } }"
if errorlevel 1 (
    echo [ERROR] Fallo el respaldo o la ejecucion del vaciado.
    goto :error
)

set "JAVA_CMD="
if exist "%APP_DIR%runtime\jre21\bin\java.exe" set "JAVA_CMD=%APP_DIR%runtime\jre21\bin\java.exe"
if not defined JAVA_CMD if exist "%~dp0runtime\jre21\bin\java.exe" set "JAVA_CMD=%~dp0runtime\jre21\bin\java.exe"
if not defined JAVA_CMD if defined JAVA_HOME if exist "%JAVA_HOME%\bin\java.exe" set "JAVA_CMD=%JAVA_HOME%\bin\java.exe"
if not defined JAVA_CMD for /f "delims=" %%J in ('where java.exe 2^>nul') do if not defined JAVA_CMD set "JAVA_CMD=%%J"

if not defined JAVA_CMD (
    echo [ERROR] No se encontro Java 21 para validar migraciones posteriores.
    goto :error
)
if exist "%APP_DIR%Restaurante.jar" (
    pushd "%APP_DIR%"
    "%JAVA_CMD%" -cp "%APP_DIR%Restaurante.jar;%APP_DIR%lib\*" restaurante.Restaurante --migrate-db
    set "MIG_ERR=%ERRORLEVEL%"
    popd
    if not "%MIG_ERR%"=="0" (
        echo [ERROR] Fallo la validacion de migraciones posteriores.
        goto :error
    )
)

echo.
echo ========================================================
echo  OPERACION COMPLETADA CON EXITO
echo  Todas las ventas y pedidos han sido eliminados.
echo  El proximo ticket sera el #1.
echo  100%% de mesas libres.
echo  Platos, precios y configuracion intactos.
echo ========================================================
echo.
pause
popd >nul 2>&1
exit /b 0

:error
echo.
echo [ERROR] La operacion no pudo completarse. Revise los mensajes anteriores.
echo.
pause
popd >nul 2>&1
exit /b 1

:salir
popd >nul 2>&1
exit /b 0
