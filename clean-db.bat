@echo off
setlocal
title Clean DB - Limpieza de Base de Datos - Restaurante 2026
pushd "%~dp0" >nul 2>&1

set "FORZAR=0"
set "NO_PAUSE=0"
set "MODO="

:parse_args
if "%~1"=="" goto :args_ok
if /i "%~1"=="--operativo" set "MODO=1" & shift & goto :parse_args
if /i "%~1"=="--total" set "MODO=2" & shift & goto :parse_args
if /i "%~1"=="--profundo" set "MODO=3" & shift & goto :parse_args
if /i "%~1"=="--si" set "FORZAR=1" & shift & goto :parse_args
if /i "%~1"=="--forzar" set "FORZAR=1" & shift & goto :parse_args
if /i "%~1"=="-y" set "FORZAR=1" & shift & goto :parse_args
if /i "%~1"=="--yes" set "FORZAR=1" & shift & goto :parse_args
if /i "%~1"=="--no-pause" set "NO_PAUSE=1" & shift & goto :parse_args
if /i "%~1"=="--no-prompt" set "NO_PAUSE=1" & shift & goto :parse_args
if /i "%~1"=="--batch" set "NO_PAUSE=1" & shift & goto :parse_args
if /i "%~1"=="-h" goto :ayuda
if /i "%~1"=="--help" goto :ayuda
echo [ERROR] Opcion desconocida: %~1
echo Use --help para ver las opciones disponibles.
set "EXIT_CODE=2"
goto :finish

:ayuda
echo Uso: clean-db.bat [--operativo^|--total^|--profundo] [--si^|--forzar^|-y] [--no-prompt^|--no-pause^|--batch]
echo.
echo Modos:
echo   [1] --operativo      Borra pedidos, pagos, cierres y auditorias;
echo                        CONSERVA platos, salas, clientes, usuarios y config.
echo   [2] --total          BORRA TODO desde 0 (0 platos, 0 salas, 0 clientes,
echo                        0 ventas); deja UNICAMENTE el usuario admin/admin.
echo   [3] --profundo       DROP DATABASE + CREATE DATABASE + importa BD.sql limpio
echo                        (esquema completo desde 0, solo admin/admin; req. root).
echo.
echo Si el usuario o clave MySQL fallan, los solicita de forma interactiva.
echo.
echo Opciones:
echo   --si, --forzar, -y   Omite las confirmaciones interactivas
echo   --no-prompt, --no-pause, --batch  No pausa ni solicita credenciales en consola
echo   -h, --help           Muestra esta ayuda
echo Nota: --docker solo esta disponible en Linux; Windows usa el cliente MySQL local.
set "EXIT_CODE=0"
goto :finish

:args_ok
echo ========================================================================
echo           RESTAURANTE 2026  -  CLEAN DB  (MANTENIMIENTO DE BD)
echo ========================================================================
echo   ANTES DE CONTINUAR:
echo     * Cierre Restaurante 2026 en todas las cajas.
echo     * En los 3 modos se crea y valida un respaldo antes de modificar.
echo ------------------------------------------------------------------------
echo.
if defined MODO goto :modo_elegido
if "%NO_PAUSE%"=="1" (
    echo [ERROR] En modo --batch debe indicar --operativo, --total o --profundo.
    set "EXIT_CODE=2"
    goto :finish
)
echo   [1] LIMPIEZA OPERATIVA                      (Riesgo: BAJO)
echo       Borra : pedidos, comandas, pagos, cierres y auditorias.
echo       Deja  : platos, precios, stock, salas, clientes, usuarios y config.
echo       Conf. : SI  ^|  Cuenta: normal (.env)
echo.
echo   [2] REINICIO TOTAL DESDE 0                  (Riesgo: ALTO)
echo       Borra : TODO (platos, categorias, variantes, salas, mesoneros,
echo               clientes, preferencias, ventas y TODOS los usuarios).
echo       Deja  : solo usuario  admin / admin  (esquema intacto).
echo       Conf. : SI + BORRAR TODO  ^|  Cuenta: normal (.env)
echo.
echo   [3] BORRADO PROFUNDO (DROP DATABASE)        (Riesgo: MAXIMO)
echo       Borra : la base de datos completa (incluye tablas huerfanas).
echo       Crea  : BD nueva desde BD.sql (0 platos/salas/ventas,
echo               solo Consumidor Final, config base y admin / admin).
echo       Conf. : SI + DESTRUIR BD  ^|  Cuenta: privilegiada (ej: root)
echo.
echo   [0] Cancelar y salir
echo.
echo ------------------------------------------------------------------------
set "OPC_MODO="
set /p "OPC_MODO=  Seleccione una opcion [1 / 2 / 3 / 0]: "
if not defined OPC_MODO goto :cancelado
set "OPC_MODO=%OPC_MODO:"=%"
if "%OPC_MODO%"=="1" set "MODO=1" & goto :modo_elegido
if "%OPC_MODO%"=="2" set "MODO=2" & goto :modo_elegido
if "%OPC_MODO%"=="3" set "MODO=3" & goto :modo_elegido
goto :cancelado

:modo_elegido
echo.
if "%MODO%"=="3" (
    set "SQL_NAME=BD.sql"
    set "MODO_LABEL=BORRADO PROFUNDO (DROP DATABASE + BD.sql limpio)"
    echo   MODO [3]: BORRADO PROFUNDO ^(DROP DATABASE + REGENERACION^)
    echo     - Respalda la BD actual antes de eliminarla.
    echo     - Ejecuta DROP DATABASE + CREATE DATABASE ^(requiere root^).
    echo     - Regenera esquema y datos minimos desde BD.sql ^(admin / admin^).
) else if "%MODO%"=="2" (
    set "SQL_NAME=limpiar_total_desde_cero.sql"
    set "MODO_LABEL=REINICIO TOTAL DESDE 0 (solo admin/admin)"
    echo   MODO [2]: REINICIO TOTAL DESDE 0
    echo     - Elimina pedidos, comandas, pagos, cierres y auditorias.
    echo     - Elimina platos, categorias, variantes, salas, mesoneros y clientes.
    echo     - Elimina todos los usuarios y deja solo: admin / admin.
    echo     - Conserva esquema, schema_migrations, config y config base.
) else (
    set "SQL_NAME=limpiar_para_comenzar_hoy.sql"
    set "MODO_LABEL=LIMPIEZA OPERATIVA (conserva catalogo)"
    echo   MODO [1]: LIMPIEZA OPERATIVA
    echo     - Elimina pedidos, detalle, comandas, pagos y cierres.
    echo     - Elimina auditorias, intentos de login y mov. inventario.
    echo     - Reinicia contadores AUTO_INCREMENT a 1 y libera las mesas.
    echo     - Conserva platos ^(stock^), salas, clientes, usuarios y config.
)
echo.
echo ========================================================================
echo.

rem Resolver APP_DIR (raiz, carpeta padre si corre en mantenimiento_avanzado o subcarpeta Restaurante_Ejecutable)
set "APP_DIR=%~dp0"
if not exist "%APP_DIR%.env" if exist "%~dp0..\.env" set "APP_DIR=%~dp0..\"
if not exist "%APP_DIR%.env" if exist "%~dp0Restaurante_Ejecutable\.env" set "APP_DIR=%~dp0Restaurante_Ejecutable\"
set "ENV_FILE=%APP_DIR%.env"
if not exist "%ENV_FILE%" (
    echo [ERROR] No se encontro el archivo .env en:
    echo   "%~dp0"
    echo   ni en "%~dp0..\"
    echo   ni en "%~dp0Restaurante_Ejecutable\"
    echo Ejecute primero el instalador o configure .env antes de limpiar.
    set "EXIT_CODE=1"
    goto :finish
)

set "SQL_FILE=%~dp0%SQL_NAME%"
if not exist "%SQL_FILE%" if exist "%APP_DIR%%SQL_NAME%" set "SQL_FILE=%APP_DIR%%SQL_NAME%"
if not exist "%SQL_FILE%" if exist "%APP_DIR%mantenimiento_avanzado\%SQL_NAME%" set "SQL_FILE=%APP_DIR%mantenimiento_avanzado\%SQL_NAME%"
if not exist "%SQL_FILE%" (
    echo [ERROR] No se encontro "%SQL_NAME%" en "%~dp0" ni en "%APP_DIR%"
    set "EXIT_CODE=1"
    goto :finish
)

set "RESPALDOS_DIR=%APP_DIR%respaldos"

echo [1/4] Leyendo configuracion de .env y verificando conexion...
powershell -NoProfile -ExecutionPolicy Bypass -Command ^
    "$ErrorActionPreference='Stop'; $q=[char]34; $sq=[char]39; $m=@{}; " ^
    "foreach($l in [IO.File]::ReadAllLines($env:ENV_FILE,[Text.Encoding]::UTF8)){ " ^
    "  $t=$l.TrimStart([char]0xFEFF).Trim(); if(-not $t -or $t.StartsWith('#')){continue}; " ^
    "  $i=$t.IndexOf('='); if($i -le 0){continue}; " ^
    "  $k=$t.Substring(0,$i).Trim().TrimStart([char]0xFEFF); $v=$t.Substring($i+1).Trim(); " ^
    "  if($v.Length -ge 2 -and (($v.StartsWith($q) -and $v.EndsWith($q)) -or ($v.StartsWith($sq) -and $v.EndsWith($sq)))){$v=$v.Substring(1,$v.Length-2)}; $m[$k]=$v }; " ^
    "$h='127.0.0.1'; $po='3306'; $db='restaurante'; $u=''; $pw=''; " ^
    "if($m['DB_URL'] -match '^jdbc:mysql://([^:/?#]+)(?::(\d+))?/([^/?#]+)'){$h=$Matches[1]; if($Matches[2]){$po=$Matches[2]}; $db=$Matches[3]}; " ^
    "if($m['MYSQL_HOST']){$h=$m['MYSQL_HOST']}; if($m['MYSQL_PORT']){$po=$m['MYSQL_PORT']}; " ^
    "if($m['MYSQL_DATABASE']){$db=$m['MYSQL_DATABASE']}; if($m['MYSQL_USER']){$u=$m['MYSQL_USER']}; if($m.ContainsKey('MYSQL_PASSWORD')){$pw=$m['MYSQL_PASSWORD']}; " ^
    "if($m['DB_HOST']){$h=$m['DB_HOST']}; if($m['DB_PORT']){$po=$m['DB_PORT']}; " ^
    "if($m['DB_NAME']){$db=$m['DB_NAME']}; if($m['DB_USER']){$u=$m['DB_USER']}; " ^
    "if($m.ContainsKey('DB_PASSWORD')){$pw=$m['DB_PASSWORD']} elseif($m.ContainsKey('DB_PASS')){$pw=$m['DB_PASS']}; " ^
    "if(-not $u){$u='restaurante_app'}; " ^
    "if((-not $pw -or $pw -eq 'CAMBIAR_POR_CLAVE_LOCAL_APP') -and $env:NO_PAUSE -eq '1'){throw 'DB_PASSWORD / MYSQL_PASSWORD no configurada en .env.'}; " ^
    "$tc=New-Object Net.Sockets.TcpClient; $ok=$false; " ^
    "try{$ar=$tc.BeginConnect($h,[int]$po,$null,$null); if($ar.AsyncWaitHandle.WaitOne(2000,$false)){$tc.EndConnect($ar); $ok=$true}}catch{}finally{$tc.Close()}; " ^
    "Write-Host ('  - Servidor destino : ' + $h + ':' + $po); " ^
    "Write-Host ('  - Base de datos    : ' + $db); " ^
    "Write-Host ('  - Usuario          : ' + $u); " ^
    "Write-Host ('  - Archivo SQL      : ' + $env:SQL_FILE); " ^
    "Write-Host ('  - Carpeta respaldos: ' + $env:RESPALDOS_DIR); " ^
    "if(-not $pw -or $pw -eq 'CAMBIAR_POR_CLAVE_LOCAL_APP'){Write-Host '  - [AVISO] Sin clave en .env; se solicitara en el paso 3.'}; " ^
    "if(-not $ok){Write-Host '  - [AVISO] Puerto MySQL no responde aun; se intentara iniciar servicio local.'; exit 3}; " ^
    "Write-Host '  - Conexion TCP     : OK'"
set "INSPECT_EXIT=%ERRORLEVEL%"
if "%INSPECT_EXIT%"=="1" (
    echo [ERROR] Configuracion .env invalida o incompleta.
    set "EXIT_CODE=1"
    goto :finish
)
if "%INSPECT_EXIT%"=="3" (
    for %%S in (RestauranteMySQL MySQL84 MySQL80 MySQL MariaDB) do (
        sc query "%%S" >nul 2>&1
        if not errorlevel 1 net start "%%S" >nul 2>&1
    )
)

echo.
if "%FORZAR%"=="1" goto :confirmado
set "CONFIRMA="
set /p "CONFIRMA=Escriba SI en mayusculas para confirmar la limpieza: "
if not defined CONFIRMA goto :cancelado
set "CONFIRMA=%CONFIRMA:"=%"
if not "%CONFIRMA%"=="SI" goto :cancelado
if "%MODO%"=="3" (
    echo.
    echo [PELIGRO] Se ejecutara DROP DATABASE y se regenerara todo desde BD.sql.
    set "CONFIRMA2="
    set /p "CONFIRMA2=Escriba DESTRUIR BD en mayusculas para confirmar: "
    if not defined CONFIRMA2 goto :cancelado
    set "CONFIRMA2=%CONFIRMA2:"=%"
    if not "%CONFIRMA2%"=="DESTRUIR BD" goto :cancelado
) else if "%MODO%"=="2" (
    echo.
    echo [ATENCION] Se borraran TODOS los platos, salas, clientes y usuarios.
    set "CONFIRMA2="
    set /p "CONFIRMA2=Escriba BORRAR TODO en mayusculas para confirmar: "
    if not defined CONFIRMA2 goto :cancelado
    set "CONFIRMA2=%CONFIRMA2:"=%"
    if not "%CONFIRMA2%"=="BORRAR TODO" goto :cancelado
)

:confirmado
echo.
echo [2/4] Localizando mysql.exe, mysqldump.exe y Java...
set "MYSQL_CMD="
set "MYSQLDUMP_CMD="

for %%B in (
    "%APP_DIR%runtime\mysql\bin"
    "%~dp0runtime\mysql\bin"
    "%~dp0Restaurante_Ejecutable\runtime\mysql\bin"
) do (
    if not defined MYSQL_CMD if exist "%%~B\mysql.exe" set "MYSQL_CMD=%%~B\mysql.exe"
    if not defined MYSQLDUMP_CMD if exist "%%~B\mysqldump.exe" set "MYSQLDUMP_CMD=%%~B\mysqldump.exe"
)

if not defined MYSQL_CMD for /f "delims=" %%I in ('where mysql.exe 2^>nul') do if not defined MYSQL_CMD set "MYSQL_CMD=%%I"
if not defined MYSQLDUMP_CMD for /f "delims=" %%I in ('where mysqldump.exe 2^>nul') do if not defined MYSQLDUMP_CMD set "MYSQLDUMP_CMD=%%I"

if defined MYSQL_CMD if not defined MYSQLDUMP_CMD (
    for %%D in ("%MYSQL_CMD%") do if exist "%%~dpDmysqldump.exe" set "MYSQLDUMP_CMD=%%~dpDmysqldump.exe"
)
if defined MYSQLDUMP_CMD if not defined MYSQL_CMD (
    for %%D in ("%MYSQLDUMP_CMD%") do if exist "%%~dpDmysql.exe" set "MYSQL_CMD=%%~dpDmysql.exe"
)

for %%P in (
    "%ProgramFiles%\MySQL\MySQL Server 8.4\bin"
    "%ProgramFiles%\MySQL\MySQL Server 8.0\bin"
    "%ProgramFiles%\MySQL\MySQL Server 5.7\bin"
    "%ProgramFiles(x86)%\MySQL\MySQL Server 8.0\bin"
    "%ProgramFiles%\MariaDB 11.4\bin"
    "%ProgramFiles%\MariaDB 10.11\bin"
    "C:\xampp\mysql\bin"
    "C:\MySQL\bin"
) do (
    if not defined MYSQL_CMD if exist "%%~P\mysql.exe" set "MYSQL_CMD=%%~P\mysql.exe"
    if not defined MYSQLDUMP_CMD if exist "%%~P\mysqldump.exe" set "MYSQLDUMP_CMD=%%~P\mysqldump.exe"
)

if not defined MYSQL_CMD (
    for /d %%L in ("C:\laragon\bin\mysql\*") do if not defined MYSQL_CMD if exist "%%~L\bin\mysql.exe" set "MYSQL_CMD=%%~L\bin\mysql.exe"
)
if not defined MYSQLDUMP_CMD (
    for /d %%L in ("C:\laragon\bin\mysql\*") do if not defined MYSQLDUMP_CMD if exist "%%~L\bin\mysqldump.exe" set "MYSQLDUMP_CMD=%%~L\bin\mysqldump.exe"
)
if not defined MYSQL_CMD (
    for /d %%W in ("C:\wamp64\bin\mysql\*") do if not defined MYSQL_CMD if exist "%%~W\bin\mysql.exe" set "MYSQL_CMD=%%~W\bin\mysql.exe"
)
if not defined MYSQLDUMP_CMD (
    for /d %%W in ("C:\wamp64\bin\mysql\*") do if not defined MYSQLDUMP_CMD if exist "%%~W\bin\mysqldump.exe" set "MYSQLDUMP_CMD=%%~W\bin\mysqldump.exe"
)

if not defined MYSQL_CMD (
    echo [ERROR] No se encontro mysql.exe en runtime, PATH ni rutas estandar.
    if exist "%APP_DIR%RestauranteLauncher.jar" (
        echo [TIP] Puede usar el lanzador Java sin mysql.exe:
        echo       java -jar "%APP_DIR%RestauranteLauncher.jar" --limpiar-hoy --si
    )
    set "EXIT_CODE=1"
    goto :finish
)
if not defined MYSQLDUMP_CMD (
    echo [ERROR] No se encontro mysqldump.exe. Se aborta por seguridad sin respaldo.
    if exist "%APP_DIR%RestauranteLauncher.jar" (
        echo [TIP] Puede usar el lanzador Java sin mysqldump.exe:
        echo       java -jar "%APP_DIR%RestauranteLauncher.jar" --limpiar-hoy --si
    )
    set "EXIT_CODE=1"
    goto :finish
)

set "JAVA_CMD="
if exist "%APP_DIR%runtime\jre21\bin\java.exe" set "JAVA_CMD=%APP_DIR%runtime\jre21\bin\java.exe"
if not defined JAVA_CMD if exist "%~dp0runtime\jre21\bin\java.exe" set "JAVA_CMD=%~dp0runtime\jre21\bin\java.exe"
if not defined JAVA_CMD if exist "%~dp0Restaurante_Ejecutable\runtime\jre21\bin\java.exe" set "JAVA_CMD=%~dp0Restaurante_Ejecutable\runtime\jre21\bin\java.exe"
if not defined JAVA_CMD if defined JAVA_HOME if exist "%JAVA_HOME%\bin\java.exe" set "JAVA_CMD=%JAVA_HOME%\bin\java.exe"
if not defined JAVA_CMD for /f "delims=" %%J in ('where java.exe 2^>nul') do if not defined JAVA_CMD set "JAVA_CMD=%%J"

set "APP_JAR=%APP_DIR%Restaurante.jar"
set "APP_LIB=%APP_DIR%lib"
if not exist "%APP_JAR%" if exist "%~dp0dist\Restaurante.jar" (
    set "APP_JAR=%~dp0dist\Restaurante.jar"
    if exist "%~dp0dist\lib" set "APP_LIB=%~dp0dist\lib"
)
if not exist "%APP_JAR%" set "APP_JAR="

echo   - mysql.exe     : "%MYSQL_CMD%"
echo   - mysqldump.exe : "%MYSQLDUMP_CMD%"

echo.
if "%MODO%"=="3" goto :ejecutar_profundo
echo [3/4] Creando respaldo preventivo, limpiando BD y [4/4] validando esquema...
powershell -NoProfile -ExecutionPolicy Bypass -Command ^
    "$ErrorActionPreference='Stop'; $q=[char]34; $sq=[char]39; $bs=[char]92; $int=($env:NO_PAUSE -ne '1'); " ^
    "function E([string]$s){$s.Replace($bs,$bs+$bs).Replace($q,$bs+$q).Replace([char]13,'').Replace([char]10,'')}; " ^
    "function A([string]$s){$q + $s.Replace($q,$bs+$q) + $q}; " ^
    "function Ask(){ " ^
    "  Write-Host ''; Write-Host '[CREDENCIALES] Ingrese usuario y clave MySQL (clave vacia para cancelar).'; " ^
    "  $nu=Read-Host ('  Usuario MySQL [' + $script:u + ']'); if($nu -and $nu.Trim()){$script:u=$nu.Trim()}; " ^
    "  $sp=Read-Host '  Clave MySQL (oculta)' -AsSecureString; " ^
    "  $b=[Runtime.InteropServices.Marshal]::SecureStringToBSTR($sp); " ^
    "  try{$script:pw=[Runtime.InteropServices.Marshal]::PtrToStringBSTR($b)}finally{[Runtime.InteropServices.Marshal]::ZeroFreeBSTR($b)}; " ^
    "  if(-not $script:pw){Write-Host 'Operacion cancelada por el usuario.'; exit 2} }; " ^
    "$m=@{}; " ^
    "foreach($l in [IO.File]::ReadAllLines($env:ENV_FILE,[Text.Encoding]::UTF8)){ " ^
    "  $t=$l.TrimStart([char]0xFEFF).Trim(); if(-not $t -or $t.StartsWith('#')){continue}; " ^
    "  $i=$t.IndexOf('='); if($i -le 0){continue}; " ^
    "  $k=$t.Substring(0,$i).Trim().TrimStart([char]0xFEFF); $v=$t.Substring($i+1).Trim(); " ^
    "  if($v.Length -ge 2 -and (($v.StartsWith($q) -and $v.EndsWith($q)) -or ($v.StartsWith($sq) -and $v.EndsWith($sq)))){$v=$v.Substring(1,$v.Length-2)}; $m[$k]=$v }; " ^
    "$h='127.0.0.1'; $po='3306'; $db='restaurante'; $script:u=''; $script:pw=''; " ^
    "if($m['DB_URL'] -match '^jdbc:mysql://([^:/?#]+)(?::(\d+))?/([^/?#]+)'){$h=$Matches[1]; if($Matches[2]){$po=$Matches[2]}; $db=$Matches[3]}; " ^
    "if($m['MYSQL_HOST']){$h=$m['MYSQL_HOST']}; if($m['MYSQL_PORT']){$po=$m['MYSQL_PORT']}; " ^
    "if($m['MYSQL_DATABASE']){$db=$m['MYSQL_DATABASE']}; if($m['MYSQL_USER']){$script:u=$m['MYSQL_USER']}; if($m.ContainsKey('MYSQL_PASSWORD')){$script:pw=$m['MYSQL_PASSWORD']}; " ^
    "if($m['DB_HOST']){$h=$m['DB_HOST']}; if($m['DB_PORT']){$po=$m['DB_PORT']}; " ^
    "if($m['DB_NAME']){$db=$m['DB_NAME']}; if($m['DB_USER']){$script:u=$m['DB_USER']}; " ^
    "if($m.ContainsKey('DB_PASSWORD')){$script:pw=$m['DB_PASSWORD']} elseif($m.ContainsKey('DB_PASS')){$script:pw=$m['DB_PASS']}; " ^
    "if(-not $script:u){$script:u='restaurante_app'}; " ^
    "if(-not $script:pw -or $script:pw -eq 'CAMBIAR_POR_CLAVE_LOCAL_APP'){if($int){Ask}else{throw 'DB_PASSWORD / MYSQL_PASSWORD no configurada en .env.'}}; " ^
    "$tc=New-Object Net.Sockets.TcpClient; $ok=$false; " ^
    "try{$ar=$tc.BeginConnect($h,[int]$po,$null,$null); if($ar.AsyncWaitHandle.WaitOne(3000,$false)){$tc.EndConnect($ar); $ok=$true}}catch{}finally{$tc.Close()}; " ^
    "if(-not $ok){throw ('No hay conexion TCP con MySQL en ' + $h + ':' + $po + '.')}; " ^
    "$id=[guid]::NewGuid().ToString('N'); $t=$env:TEMP; " ^
    "$cnf=Join-Path $t ('rc-'+$id+'.cnf'); $eD=Join-Path $t ('rd-'+$id+'.err'); $oD=Join-Path $t ('rd-'+$id+'.out'); " ^
    "$eM=Join-Path $t ('rm-'+$id+'.err'); $oM=Join-Path $t ('rm-'+$id+'.out'); $eQ=Join-Path $t ('rq-'+$id+'.err'); $oQ=Join-Path $t ('rq-'+$id+'.out'); " ^
    "try { " ^
    "  New-Item -ItemType Directory -Path $env:RESPALDOS_DIR -Force | Out-Null; " ^
    "  $bak=Join-Path $env:RESPALDOS_DIR ('respaldo_antes_de_limpiar_' + (Get-Date -Format 'yyyyMMdd_HHmmss') + '.sql'); " ^
    "  $mx=if($int){3}else{1}; $pd=$null; $msg=''; " ^
    "  for($k=1; $k -le $mx; $k++){ " ^
    "    [IO.File]::WriteAllLines($cnf,@('[client]',('user='+$q+(E $script:u)+$q),('password='+$q+(E $script:pw)+$q),('host='+(E $h)),('port='+(E $po))),[Text.UTF8Encoding]::new($false)); " ^
    "    try{$acl=Get-Acl -LiteralPath $cnf; $acl.SetAccessRuleProtection($true,$false); $acl.SetAccessRule((New-Object Security.AccessControl.FileSystemAccessRule([Security.Principal.WindowsIdentity]::GetCurrent().User,'FullControl','Allow'))); Set-Acl -LiteralPath $cnf -AclObject $acl}catch{}; " ^
    "    $da=((A ('--defaults-extra-file='+$cnf))+' --no-tablespaces --single-transaction --quick --default-character-set=utf8mb4 '+(A ('--result-file='+$bak))+' '+(A $db)); " ^
    "    $pd=Start-Process -FilePath $env:MYSQLDUMP_CMD -ArgumentList $da -RedirectStandardOutput $oD -RedirectStandardError $eD -NoNewWindow -Wait -PassThru; " ^
    "    if($pd.ExitCode -eq 0){break}; " ^
    "    $msg=if(Test-Path -LiteralPath $eD){[IO.File]::ReadAllText($eD).Trim()}else{''}; " ^
    "    if($int -and $k -lt $mx -and $msg -match '1045|Access denied|using password|authentication'){ " ^
    "      Write-Host ('[AVISO] Acceso denegado para usuario ' + $script:u + ' (intento ' + $k + '/' + $mx + ').'); " ^
    "      if(Test-Path -LiteralPath $bak){Remove-Item -LiteralPath $bak -Force -ErrorAction SilentlyContinue}; Ask; continue }; " ^
    "    break }; " ^
    "  if($pd.ExitCode -ne 0){throw ('mysqldump fallo (codigo ' + $pd.ExitCode + '). ' + $msg)}; " ^
    "  if(-not (Test-Path -LiteralPath $bak) -or (Get-Item -LiteralPath $bak).Length -lt 200){throw 'Respaldo vacio o incompleto. Se aborta la limpieza.'}; " ^
    "  $sr=[IO.StreamReader]::new($bak,[Text.Encoding]::UTF8); try{$bf=New-Object char[] 65536; $n=$sr.ReadBlock($bf,0,$bf.Length); $bh=New-Object string($bf,0,$n)}finally{$sr.Dispose()}; " ^
    "  if($bh -notmatch 'CREATE TABLE|MySQL dump|MariaDB dump'){throw 'El respaldo no parece un volcado SQL valido. Se aborta.'}; " ^
    "  Write-Host ('  - Respaldo verificado (' + [math]::Round((Get-Item -LiteralPath $bak).Length / 1KB,1) + ' KB): ' + $bak); " ^
    "  $ma=((A ('--defaults-extra-file='+$cnf))+' --default-character-set=utf8mb4 --batch '+(A $db)); " ^
    "  $pm=Start-Process -FilePath $env:MYSQL_CMD -ArgumentList $ma -RedirectStandardInput $env:SQL_FILE -RedirectStandardOutput $oM -RedirectStandardError $eM -NoNewWindow -Wait -PassThru; " ^
    "  if($pm.ExitCode -ne 0){$mm=if(Test-Path -LiteralPath $eM){[IO.File]::ReadAllText($eM).Trim()}else{''}; throw ('mysql fallo (codigo ' + $pm.ExitCode + '). Respaldo: ' + $bak + '. ' + $mm)}; " ^
    "  Write-Host '  - Script SQL ejecutado correctamente.'; " ^
    "  $sc='SELECT CONCAT(t,CHAR(58),CHAR(32),c) FROM (SELECT '+$sq+'pedidos'+$sq+' t,COUNT(*) c FROM pedidos UNION ALL SELECT '+$sq+'detalle_pedidos'+$sq+',COUNT(*) FROM detalle_pedidos UNION ALL SELECT '+$sq+'cierres_caja'+$sq+',COUNT(*) FROM cierres_caja UNION ALL SELECT '+$sq+'platos'+$sq+',COUNT(*) FROM platos UNION ALL SELECT '+$sq+'categorias'+$sq+',COUNT(*) FROM categorias UNION ALL SELECT '+$sq+'salas'+$sq+',COUNT(*) FROM salas UNION ALL SELECT '+$sq+'clientes'+$sq+',COUNT(*) FROM clientes UNION ALL SELECT '+$sq+'usuarios'+$sq+',COUNT(*) FROM usuarios) s;'; " ^
    "  $qa=((A ('--defaults-extra-file='+$cnf))+' --default-character-set=utf8mb4 -N -B -e '+(A $sc)+' '+(A $db)); " ^
    "  $pq=Start-Process -FilePath $env:MYSQL_CMD -ArgumentList $qa -RedirectStandardOutput $oQ -RedirectStandardError $eQ -NoNewWindow -Wait -PassThru; " ^
    "  if($pq.ExitCode -eq 0 -and (Test-Path -LiteralPath $oQ)){Write-Host '  - Resumen post-limpieza:'; foreach($ln in [IO.File]::ReadAllLines($oQ)){if($ln.Trim()){Write-Host ('      '+$ln)}}}; " ^
    "  if(-not $env:APP_JAR){Write-Host '  - [AVISO] No se encontro Restaurante.jar; se omitio --migrate-db.'} " ^
    "  elseif(-not $env:JAVA_CMD){throw 'No se encontro Java 21 para validar migraciones posteriores.'} " ^
    "  else { " ^
    "    $env:DB_HOST=$h; $env:DB_PORT=$po; $env:DB_NAME=$db; $env:DB_USER=$script:u; $env:DB_PASSWORD=$script:pw; " ^
    "    $env:MYSQL_HOST=$h; $env:MYSQL_PORT=$po; $env:MYSQL_DATABASE=$db; $env:MYSQL_USER=$script:u; $env:MYSQL_PASSWORD=$script:pw; " ^
    "    Push-Location -LiteralPath $env:APP_DIR; " ^
    "    try{ & $env:JAVA_CMD '-cp' ($env:APP_JAR+';'+$env:APP_LIB+$bs+'*') 'restaurante.Restaurante' '--migrate-db'; if($LASTEXITCODE -ne 0){throw ('--migrate-db fallo (codigo '+$LASTEXITCODE+')')} }finally{Pop-Location} } " ^
    "} finally { foreach($f in @($cnf,$eD,$oD,$eM,$oM,$eQ,$oQ)){if(Test-Path -LiteralPath $f){Remove-Item -LiteralPath $f -Force -ErrorAction SilentlyContinue}} }"
set "RUN_EXIT=%ERRORLEVEL%"
goto :verificar_run

:ejecutar_profundo
echo [3/4] Respaldando, ejecutando DROP/CREATE DATABASE, importando BD.sql y [4/4] validando...
powershell -NoProfile -ExecutionPolicy Bypass -Command ^
    "$ErrorActionPreference='Stop'; $q=[char]34; $sq=[char]39; $bs=[char]92; $bt=[char]96; $in=($env:NO_PAUSE -ne '1'); " ^
    "function E([string]$s){$s.Replace($bs,$bs+$bs).Replace($q,$bs+$q).Replace([char]13,'').Replace([char]10,'')}; " ^
    "function A([string]$s){$q+$s.Replace($q,$bs+$q)+$q}; " ^
    "function Ask([string]$m){Write-Host $m; $nu=Read-Host ('  Usuario ['+$script:u+']'); if($nu -and $nu.Trim()){$script:u=$nu.Trim()}; " ^
    "  $sp=Read-Host '  Clave (oculta)' -AsSecureString; $b=[Runtime.InteropServices.Marshal]::SecureStringToBSTR($sp); " ^
    "  try{$script:pw=[Runtime.InteropServices.Marshal]::PtrToStringBSTR($b)}finally{[Runtime.InteropServices.Marshal]::ZeroFreeBSTR($b)}; " ^
    "  if(-not $script:pw){exit 2}}; " ^
    "function W([string]$f,[string]$h,[string]$po){ " ^
    "  [IO.File]::WriteAllLines($f,@('[client]',('user='+$q+(E $script:u)+$q),('password='+$q+(E $script:pw)+$q),('host='+(E $h)),('port='+(E $po))),[Text.UTF8Encoding]::new($false)); " ^
    "  try{$acl=Get-Acl -LiteralPath $f; $acl.SetAccessRuleProtection($true,$false); $acl.SetAccessRule((New-Object Security.AccessControl.FileSystemAccessRule([Security.Principal.WindowsIdentity]::GetCurrent().User,'FullControl','Allow'))); Set-Acl -LiteralPath $f -AclObject $acl}catch{} }; " ^
    "$m=@{}; foreach($l in [IO.File]::ReadAllLines($env:ENV_FILE,[Text.Encoding]::UTF8)){ " ^
    "  $t=$l.TrimStart([char]0xFEFF).Trim(); if(-not $t -or $t.StartsWith('#')){continue}; $i=$t.IndexOf('='); if($i -le 0){continue}; " ^
    "  $v=$t.Substring($i+1).Trim(); if($v.Length -ge 2 -and (($v.StartsWith($q) -and $v.EndsWith($q)) -or ($v.StartsWith($sq) -and $v.EndsWith($sq)))){$v=$v.Substring(1,$v.Length-2)}; $m[$t.Substring(0,$i).Trim()]=$v }; " ^
    "$h='127.0.0.1'; $po='3306'; $db='restaurante'; $script:u=''; $script:pw=''; " ^
    "if($m['DB_URL'] -match '^jdbc:mysql://([^:/?#]+)(?::(\d+))?/([^/?#]+)'){$h=$Matches[1]; if($Matches[2]){$po=$Matches[2]}; $db=$Matches[3]}; " ^
    "foreach($p in @(@('MYSQL_HOST','h'),@('DB_HOST','h'),@('MYSQL_PORT','po'),@('DB_PORT','po'),@('MYSQL_DATABASE','db'),@('DB_NAME','db'))){if($m[$p[0]]){Set-Variable $p[1] $m[$p[0]]}}; " ^
    "if($m['MYSQL_USER']){$script:u=$m['MYSQL_USER']}; if($m['DB_USER']){$script:u=$m['DB_USER']}; if(-not $script:u){$script:u='root'}; " ^
    "if($m.ContainsKey('MYSQL_PASSWORD')){$script:pw=$m['MYSQL_PASSWORD']}; if($m.ContainsKey('DB_PASSWORD')){$script:pw=$m['DB_PASSWORD']} elseif($m.ContainsKey('DB_PASS')){$script:pw=$m['DB_PASS']}; " ^
    "if($db -notmatch '^[A-Za-z0-9_$-]+$'){throw ('BD invalida: '+$db)}; " ^
    "$sr=[IO.StreamReader]::new($env:SQL_FILE,[Text.Encoding]::UTF8); try{$bf=New-Object char[] 65536; $sh=New-Object string($bf,0,$sr.ReadBlock($bf,0,$bf.Length))}finally{$sr.Dispose()}; " ^
    "if((Get-Item -LiteralPath $env:SQL_FILE).Length -lt 1000 -or $sh -notmatch 'CREATE TABLE'){throw 'BD.sql invalido.'}; " ^
    "if(-not $script:pw -or $script:pw -eq 'CAMBIAR_POR_CLAVE_LOCAL_APP'){if($in){Ask '[CREDENCIALES] Cuenta MySQL (privilegios DROP/CREATE):'}else{throw 'Sin clave en .env.'}}; " ^
    "$id=[guid]::NewGuid().ToString('N'); $td=$env:TEMP; $c=Join-Path $td ('rc-'+$id+'.cnf'); " ^
    "$eD=Join-Path $td ('rd-'+$id+'.err'); $oD=Join-Path $td ('rd-'+$id+'.out'); $eM=Join-Path $td ('rm-'+$id+'.err'); $oM=Join-Path $td ('rm-'+$id+'.out'); $oQ=Join-Path $td ('rq-'+$id+'.out'); $eQ=Join-Path $td ('rq-'+$id+'.err'); " ^
    "try { New-Item -ItemType Directory -Path $env:RESPALDOS_DIR -Force | Out-Null; " ^
    "  $bak=Join-Path $env:RESPALDOS_DIR ('respaldo_antes_de_limpiar_'+(Get-Date -Format 'yyyyMMdd_HHmmss')+'.sql'); $mx=if($in){3}else{1}; $msg=''; " ^
    "  for($k=1;$k -le $mx;$k++){ W $c $h $po; $da=(A ('--defaults-extra-file='+$c))+' --no-tablespaces --single-transaction --quick --default-character-set=utf8mb4 '+(A ('--result-file='+$bak))+' '+(A $db); " ^
    "    $pd=Start-Process $env:MYSQLDUMP_CMD -ArgumentList $da -RedirectStandardOutput $oD -RedirectStandardError $eD -NoNewWindow -Wait -PassThru; " ^
    "    if($pd.ExitCode -eq 0){break}; $msg=[IO.File]::ReadAllText($eD).Trim(); " ^
    "    if($in -and $k -lt $mx -and $msg -match '1045|Access denied|using password'){Ask ('[AVISO] Acceso denegado ('+$k+'/'+$mx+'):'); continue}; break }; " ^
    "  if($pd.ExitCode -ne 0 -or (Get-Item -LiteralPath $bak).Length -lt 200){throw ('mysqldump fallo: '+$msg)}; " ^
    "  Write-Host ('  - Respaldo verificado: '+$bak); " ^
    "  $ds='DROP DATABASE IF EXISTS '+$bt+$db+$bt+'; CREATE DATABASE '+$bt+$db+$bt+' CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;'; $mm=''; " ^
    "  for($k=1;$k -le $mx;$k++){ W $c $h $po; $dm=(A ('--defaults-extra-file='+$c))+' --default-character-set=utf8mb4 --batch -e '+(A $ds); " ^
    "    $pm=Start-Process $env:MYSQL_CMD -ArgumentList $dm -RedirectStandardOutput $oM -RedirectStandardError $eM -NoNewWindow -Wait -PassThru; " ^
    "    if($pm.ExitCode -eq 0){break}; $mm=[IO.File]::ReadAllText($eM).Trim(); " ^
    "    if($in -and $k -lt $mx -and $mm -match '1045|1044|1142|Access denied|command denied|using password'){Ask ('[AVISO] Sin privilegios DROP/CREATE ('+$k+'/'+$mx+'). Use root:'); continue}; break }; " ^
    "  if($pm.ExitCode -ne 0){throw ('DROP/CREATE fallo. Respaldo: '+$bak+'. '+$mm)}; " ^
    "  Write-Host ('  - BD '+$db+' eliminada y recreada.'); " ^
    "  $im=(A ('--defaults-extra-file='+$c))+' --default-character-set=utf8mb4 --batch '+(A $db); " ^
    "  $pi=Start-Process $env:MYSQL_CMD -ArgumentList $im -RedirectStandardInput $env:SQL_FILE -RedirectStandardOutput $oM -RedirectStandardError $eM -NoNewWindow -Wait -PassThru; " ^
    "  if($pi.ExitCode -ne 0){throw ('Import BD.sql fallo. Respaldo: '+$bak+'. '+[IO.File]::ReadAllText($eM).Trim())}; " ^
    "  Write-Host '  - Esquema BD.sql importado.'; " ^
    "  $sc='SELECT CONCAT(t,CHAR(58),CHAR(32),c) FROM (SELECT '+$sq+'pedidos'+$sq+' t,COUNT(*) c FROM pedidos UNION ALL SELECT '+$sq+'platos'+$sq+',COUNT(*) FROM platos UNION ALL SELECT '+$sq+'salas'+$sq+',COUNT(*) FROM salas UNION ALL SELECT '+$sq+'clientes'+$sq+',COUNT(*) FROM clientes UNION ALL SELECT '+$sq+'usuarios'+$sq+',COUNT(*) FROM usuarios) s;'; " ^
    "  $pq=Start-Process $env:MYSQL_CMD -ArgumentList ((A ('--defaults-extra-file='+$c))+' --default-character-set=utf8mb4 -N -B -e '+(A $sc)+' '+(A $db)) -RedirectStandardOutput $oQ -RedirectStandardError $eQ -NoNewWindow -Wait -PassThru; " ^
    "  if($pq.ExitCode -eq 0){Write-Host '  - Resumen:'; foreach($ln in [IO.File]::ReadAllLines($oQ)){if($ln.Trim()){Write-Host ('      '+$ln)}}}; " ^
    "  if($env:APP_JAR -and $env:JAVA_CMD){$env:DB_HOST=$h; $env:DB_PORT=$po; $env:DB_NAME=$db; $env:DB_USER=$script:u; $env:DB_PASSWORD=$script:pw; $env:MYSQL_HOST=$h; $env:MYSQL_PORT=$po; $env:MYSQL_DATABASE=$db; $env:MYSQL_USER=$script:u; $env:MYSQL_PASSWORD=$script:pw; Push-Location -LiteralPath $env:APP_DIR; try{& $env:JAVA_CMD '-cp' ($env:APP_JAR+';'+$env:APP_LIB+$bs+'*') 'restaurante.Restaurante' '--migrate-db'; if($LASTEXITCODE -ne 0){throw '--migrate-db fallo.'}}finally{Pop-Location}} " ^
    "} finally { foreach($f in @($c,$eD,$oD,$eM,$oM,$eQ,$oQ)){if(Test-Path -LiteralPath $f){Remove-Item -LiteralPath $f -Force -ErrorAction SilentlyContinue}} }"
set "RUN_EXIT=%ERRORLEVEL%"

:verificar_run
if "%RUN_EXIT%"=="2" (
    set "EXIT_CODE=2"
    goto :finish
)
if not "%RUN_EXIT%"=="0" (
    echo [ERROR] Fallo el respaldo, la limpieza o la validacion. Revise el detalle anterior.
    set "EXIT_CODE=1"
    goto :finish
)

echo.
echo ========================================================
echo  CLEAN DB COMPLETADO CON EXITO
echo ========================================================
echo  Modo ejecutado: %MODO_LABEL%
if "%MODO%"=="3" (
    echo    - Base de datos eliminada y regenerada desde BD.sql.
    echo    - Platos, salas y ventas en 0 (solo Consumidor Final y config base).
    echo    - Unico usuario activo: admin / admin.
) else if "%MODO%"=="2" (
    echo    - Platos, salas, clientes y ventas en 0.
    echo    - Proximo pedido: #1.
    echo    - Unico usuario activo: admin / admin.
) else (
    echo    - Pedidos, comandas, pagos y cierres eliminados.
    echo    - Proximo pedido: #1.
    echo    - Mesas libres: 100%%.
    echo    - Catalogo, usuarios y configuracion conservados.
)
echo ========================================================
set "EXIT_CODE=0"
goto :finish

:cancelado
echo Operacion cancelada por el usuario. No se modifico la base de datos.
set "EXIT_CODE=2"

:finish
popd >nul 2>&1
if "%NO_PAUSE%"=="1" exit /b %EXIT_CODE%
echo.
pause
exit /b %EXIT_CODE%
