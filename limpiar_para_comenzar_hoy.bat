@echo off
setlocal
title Limpiar Base de Datos para Comenzar Hoy - Restaurante 2026
pushd "%~dp0" >nul 2>&1

echo ========================================================
echo  RESTAURANTE 2026 - LIMPIEZA PARA COMENZAR HOY
echo ========================================================
echo.
echo  Este proceso prepara el sistema para iniciar operaciones:
echo    - ELIMINA pedidos anteriores, consumos, pagos y cierres.
echo    - REINICIA el contador de pedidos al numero 1.
echo    - LIBERA todas las mesas de todas las salas.
echo    - CONSERVA intactos los platos, precios, categorias,
echo      mesoneros, clientes, usuarios y configuracion.
echo.
echo  Se creara un respaldo preventivo antes de la limpieza.
echo ========================================================
echo.
echo  Presione cualquier tecla para CONTINUAR...
echo  (O cierre esta ventana si desea CANCELAR)
pause >nul

set "SQL_NAME=limpiar_para_comenzar_hoy.sql"
set "SQL_FILE=%~dp0%SQL_NAME%"
if not exist "%SQL_FILE%" if exist "%SQL_NAME%" set "SQL_FILE=%SQL_NAME%"
if not exist "%SQL_FILE%" (
    echo [ERROR] No se encontro el archivo "%SQL_NAME%" en "%~dp0"
    goto :error
)

echo.
echo [1/4] Localizando cliente MySQL (mysql.exe)...
sc query RestauranteMySQL >nul 2>&1
if %errorlevel% equ 0 net start RestauranteMySQL >nul 2>&1
set "MYSQL_CMD="
set "MYSQLDUMP_CMD="

if exist "%~dp0runtime\mysql\bin\mysql.exe" (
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
    echo [ERROR] No se encontro mysql.exe en PATH ni en las rutas estandar.
    goto :error
)
echo   - mysql.exe: "%MYSQL_CMD%"

set "APP_DIR=%~dp0"
set "ENV_FILE=%~dp0.env"
echo [2/4] Generando respaldo preventivo y [3/4] ejecutando limpieza...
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
    "$cnf = Join-Path $env:TEMP ('rest-clean-' + [guid]::NewGuid().ToString('N') + '.cnf'); " ^
    "try { " ^
    "  $esc = $cfg.pass.Replace('\','\\').Replace($q,('\' + $q)).Replace([char]13,'').Replace([char]10,''); " ^
    "  [IO.File]::WriteAllLines($cnf, @('[client]', ('user=' + $cfg.user), ('password=' + $q + $esc + $q), ('host=' + $cfg.host), ('port=' + $cfg.port)), [Text.UTF8Encoding]::new($false)); " ^
    "  $acl = Get-Acl -LiteralPath $cnf; $acl.SetAccessRuleProtection($true,$false); " ^
    "  $acl.SetAccessRule((New-Object Security.AccessControl.FileSystemAccessRule([Security.Principal.WindowsIdentity]::GetCurrent().User,'FullControl','Allow'))); " ^
    "  Set-Acl -LiteralPath $cnf -AclObject $acl; " ^
    "  $dt = Get-Date -Format 'yyyyMMdd_HHmmss'; " ^
    "  $bak = Join-Path $env:APP_DIR ('respaldo_antes_de_limpiar_' + $dt + '.sql'); " ^
    "  if ($dumpExe -and (Test-Path -LiteralPath $dumpExe)) { " ^
    "    $p = Start-Process -FilePath $dumpExe -ArgumentList ($q + '--defaults-extra-file=' + $cnf + $q + ' --single-transaction ' + $cfg.db) -RedirectStandardOutput $bak -NoNewWindow -Wait -PassThru; " ^
    "    if ($p.ExitCode -ne 0 -or -not (Test-Path -LiteralPath $bak) -or (Get-Item -LiteralPath $bak).Length -lt 200) { throw 'Fallo el respaldo preventivo con mysqldump. Se aborta la limpieza para proteger sus datos.' }; " ^
    "    Write-Host ('  - Respaldo guardado exitosamente en: ' + $bak) " ^
    "  } else { throw 'No se encontro mysqldump.exe; se aborta la limpieza por seguridad.' }; " ^
    "  $sqlRaw = [IO.File]::ReadAllText($sqlPath, [Text.Encoding]::UTF8); " ^
    "  $sqlRaw | & $mysqlExe ('--defaults-extra-file=' + $cnf) '--default-character-set=utf8mb4' $cfg.db; " ^
    "  if ($LASTEXITCODE -ne 0) { throw ('mysql.exe devolvio codigo ' + $LASTEXITCODE) } " ^
    "} finally { if (Test-Path -LiteralPath $cnf) { Remove-Item -LiteralPath $cnf -Force -ErrorAction SilentlyContinue } }"
if errorlevel 1 (
    echo [ERROR] Fallo el respaldo o la limpieza transaccional. No se destruyeron datos sin respaldo.
    goto :error
)
echo   - Tablas transaccionales limpiadas correctamente.
echo   - Contadores de pedidos reiniciados a 1.

echo [4/4] Validando migraciones de esquema con Restaurante.jar...
set "JAVA_CMD="
if exist "%~dp0runtime\jre21\bin\java.exe" set "JAVA_CMD=%~dp0runtime\jre21\bin\java.exe"
if not defined JAVA_CMD if defined JAVA_HOME if exist "%JAVA_HOME%\bin\java.exe" set "JAVA_CMD=%JAVA_HOME%\bin\java.exe"
if not defined JAVA_CMD for /f "delims=" %%J in ('where java.exe 2^>nul') do if not defined JAVA_CMD set "JAVA_CMD=%%J"

if not defined JAVA_CMD (
    echo [ERROR] No se encontro Java 21 para validar migraciones posteriores a la limpieza.
    goto :error
)
if exist "%~dp0Restaurante.jar" (
    "%JAVA_CMD%" -cp "%~dp0Restaurante.jar;%~dp0lib\*" restaurante.Restaurante --migrate-db
    if errorlevel 1 (
        echo [ERROR] Fallo la validacion de migraciones posteriores a la limpieza.
        goto :error
    )
)

echo.
echo ========================================================
echo  LIMPIEZA COMPLETADA CON EXITO
echo ========================================================
echo  El sistema esta listo para comenzar operaciones hoy:
echo    - Pedidos anteriores eliminados.
echo    - Siguiente pedido: #1.
echo    - Mesas disponibles: 100%%.
echo    - Platos y catalogo: Intactos con fecha de hoy.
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
