@echo off
setlocal EnableExtensions
title Verificar Version de Base de Datos - Restaurante 2026
pushd "%~dp0" >nul 2>&1

set "NO_PAUSE=0"
set "USAR_ROOT=0"
:parse_args
if "%~1"=="" goto :args_ok
if /i "%~1"=="--no-pause" set "NO_PAUSE=1" & shift & goto :parse_args
if /i "%~1"=="--batch" set "NO_PAUSE=1" & shift & goto :parse_args
if /i "%~1"=="--root" set "USAR_ROOT=1" & shift & goto :parse_args
shift
goto :parse_args

:args_ok
set "APP_DIR=%~dp0"
if not exist "%APP_DIR%.env" if exist "%~dp0..\.env" set "APP_DIR=%~dp0..\"
if not exist "%APP_DIR%.env" if exist "%~dp0Restaurante_Ejecutable\.env" set "APP_DIR=%~dp0Restaurante_Ejecutable\"
set "ENV_FILE=%APP_DIR%.env"

rem Localizar mysql.exe dando prioridad al runtime privado del sistema
set "MYSQL_EXE="
for %%B in (
    "%APP_DIR%runtime\mysql\bin\mysql.exe"
    "%~dp0runtime\mysql\bin\mysql.exe"
    "%~dp0Restaurante_Ejecutable\runtime\mysql\bin\mysql.exe"
) do (
    if not defined MYSQL_EXE if exist "%%~B" set "MYSQL_EXE=%%~B"
)
if not defined MYSQL_EXE (
    for /f "delims=" %%I in ('where mysql.exe 2^>nul') do if not defined MYSQL_EXE set "MYSQL_EXE=%%I"
)
if not defined MYSQL_EXE (
    for %%P in (
        "%ProgramFiles%\MySQL\MySQL Server 8.4\bin\mysql.exe"
        "%ProgramFiles%\MySQL\MySQL Server 8.0\bin\mysql.exe"
        "%ProgramFiles%\MySQL\MySQL Server 5.7\bin\mysql.exe"
        "C:\xampp\mysql\bin\mysql.exe"
    ) do (
        if not defined MYSQL_EXE if exist "%%~P" set "MYSQL_EXE=%%~P"
    )
)
if not defined MYSQL_EXE (
    for /d %%D in ("%ProgramFiles%\MySQL\MySQL Server *" "%ProgramFiles%\MariaDB*" "C:\laragon\bin\mysql\*" "C:\wamp64\bin\mysql\*") do (
        if not defined MYSQL_EXE if exist "%%~D\bin\mysql.exe" set "MYSQL_EXE=%%~D\bin\mysql.exe"
    )
)

if not defined MYSQL_EXE (
    echo [ERROR] No se encontro mysql.exe en runtime\mysql\bin, PATH ni rutas estandar.
    echo Ejecute este script desde el servidor donde esta instalado MySQL.
    set "EXIT_CODE=1"
    goto :finish
)

sc query RestauranteMySQL >nul 2>&1
if "%ERRORLEVEL%"=="0" net start RestauranteMySQL >nul 2>&1

powershell -NoProfile -ExecutionPolicy Bypass -Command ^
    "$ErrorActionPreference='Stop'; $q=[char]34; $sq=[char]39; $bs=[char]92; " ^
    "function E([string]$s){ $s.Replace($bs,$bs+$bs).Replace($q,$bs+$q).Replace([char]13,'').Replace([char]10,'') }; " ^
    "$m=@{}; " ^
    "if(Test-Path -LiteralPath $env:ENV_FILE -PathType Leaf){ " ^
    "  foreach($l in [IO.File]::ReadAllLines($env:ENV_FILE,[Text.Encoding]::UTF8)){ " ^
    "    $t=$l.TrimStart([char]0xFEFF).Trim(); if(-not $t -or $t.StartsWith('#')){continue}; " ^
    "    $i=$t.IndexOf('='); if($i -le 0){continue}; " ^
    "    $k=$t.Substring(0,$i).Trim(); $v=$t.Substring($i+1).Trim(); " ^
    "    if($v.Length -ge 2 -and (($v.StartsWith($q) -and $v.EndsWith($q)) -or ($v.StartsWith($sq) -and $v.EndsWith($sq)))){$v=$v.Substring(1,$v.Length-2)}; $m[$k]=$v } }; " ^
    "$h='127.0.0.1'; $po='3306'; $db='restaurante'; $u=''; $pw=''; " ^
    "if($m['DB_URL'] -match '^jdbc:mysql://([^:/?#]+)(?::(\d+))?/([^/?#]+)'){$h=$Matches[1]; if($Matches[2]){$po=$Matches[2]}; $db=$Matches[3]}; " ^
    "if($m['MYSQL_HOST']){$h=$m['MYSQL_HOST']}; if($m['MYSQL_PORT']){$po=$m['MYSQL_PORT']}; if($m['MYSQL_DATABASE']){$db=$m['MYSQL_DATABASE']}; " ^
    "if($m['MYSQL_USER']){$u=$m['MYSQL_USER']}; if($m.ContainsKey('MYSQL_PASSWORD')){$pw=$m['MYSQL_PASSWORD']}; " ^
    "if($m['DB_HOST']){$h=$m['DB_HOST']}; if($m['DB_PORT']){$po=$m['DB_PORT']}; if($m['DB_NAME']){$db=$m['DB_NAME']}; " ^
    "if($m['DB_USER']){$u=$m['DB_USER']}; if($m.ContainsKey('DB_PASSWORD')){$pw=$m['DB_PASSWORD']} elseif($m.ContainsKey('DB_PASS')){$pw=$m['DB_PASS']}; " ^
    "$esperada=27; $verTxt=Join-Path $env:APP_DIR 'VERSION.txt'; " ^
    "if(Test-Path -LiteralPath $verTxt -PathType Leaf){ foreach($vl in [IO.File]::ReadAllLines($verTxt,[Text.Encoding]::UTF8)){ if($vl -match '^DB_SCHEMA=(\d+)'){ $esperada=[int]$Matches[1] } } }; " ^
    "if($env:USAR_ROOT -eq '1' -or -not $pw -or $pw -eq 'CAMBIAR_POR_CLAVE_LOCAL_APP'){ " ^
    "  if($env:USAR_ROOT -eq '1'){ $u='root' } elseif(-not $u){ $u='restaurante_app' }; " ^
    "  if($env:NO_PAUSE -eq '1'){ throw 'Sin credenciales validas en .env para modo no interactivo.' }; " ^
    "  $nu=Read-Host ('  Usuario MySQL [' + $u + ']'); if($nu -and $nu.Trim()){$u=$nu.Trim()}; " ^
    "  $sp=Read-Host '  Clave MySQL (oculta)' -AsSecureString; $b=[Runtime.InteropServices.Marshal]::SecureStringToBSTR($sp); " ^
    "  try{$pw=[Runtime.InteropServices.Marshal]::PtrToStringBSTR($b)}finally{[Runtime.InteropServices.Marshal]::ZeroFreeBSTR($b)} }; " ^
    "if(-not $u){$u='restaurante_app'}; " ^
    "Write-Host '========================================================================'; " ^
    "Write-Host '      RESTAURANTE 2026 - VERSION DE BASE DE DATOS Y MIGRACIONES'; " ^
    "Write-Host '========================================================================'; " ^
    "Write-Host ('  Servidor : ' + $h + ':' + $po); " ^
    "Write-Host ('  Base     : ' + $db); " ^
    "Write-Host ('  Usuario  : ' + $u); " ^
    "Write-Host ('  Cliente  : ' + $env:MYSQL_EXE); " ^
    "Write-Host '------------------------------------------------------------------------'; " ^
    "$cnf=Join-Path $env:TEMP ('rest2026_ver_' + [guid]::NewGuid().ToString('N') + '.cnf'); " ^
    "try { " ^
    "  [IO.File]::WriteAllLines($cnf,@('[client]',('user='+$q+(E $u)+$q),('password='+$q+(E $pw)+$q),('host='+(E $h)),('port='+(E $po))),[Text.UTF8Encoding]::new($false)); " ^
    "  try{$acl=Get-Acl -LiteralPath $cnf; $acl.SetAccessRuleProtection($true,$false); foreach($r in @($acl.Access)){$acl.RemoveAccessRule($r)|Out-Null}; $acl.SetAccessRule((New-Object Security.AccessControl.FileSystemAccessRule([Security.Principal.WindowsIdentity]::GetCurrent().User,'FullControl','Allow'))); Set-Acl -LiteralPath $cnf -AclObject $acl}catch{}; " ^
    "  $q1='SELECT VERSION() AS mysql_ver; SELECT version, nombre, estado, aplicada_en FROM schema_migrations ORDER BY version DESC LIMIT 5;'; " ^
    "  & $env:MYSQL_EXE ('--defaults-extra-file=' + $cnf) '--default-character-set=utf8mb4' $db '-e' $q1; " ^
    "  if($LASTEXITCODE -ne 0){ exit $LASTEXITCODE }; " ^
    "  $maxRaw = & $env:MYSQL_EXE ('--defaults-extra-file=' + $cnf) '-N' '-B' $db '-e' 'SELECT COALESCE(MAX(version), 0) FROM schema_migrations WHERE estado = ''APLICADA'';'; " ^
    "  $vActual = [int](($maxRaw | Select-Object -Last 1).ToString().Trim()); " ^
    "  Write-Host ''; " ^
    "  if($vActual -eq $esperada){ Write-Host ('[OK] Esquema V' + $vActual + ' al dia (objetivo V' + $esperada + ').') -ForegroundColor Green } " ^
    "  elseif($vActual -lt $esperada){ Write-Host ('[ATENCION] Esquema V' + $vActual + ' requiere actualizacion a V' + $esperada + ' (ejecute actualizar_sistema.bat).') -ForegroundColor Yellow } " ^
    "  else { Write-Host ('[ERROR] Esquema V' + $vActual + ' es superior al soportado por esta app (V' + $esperada + '). Actualice la app.') -ForegroundColor Red; exit 2 } " ^
    "} finally { if(Test-Path -LiteralPath $cnf){ Remove-Item -LiteralPath $cnf -Force -ErrorAction SilentlyContinue } }"
set "EXIT_CODE=%ERRORLEVEL%"

:finish
popd >nul 2>&1
if not "%NO_PAUSE%"=="1" (
    echo.
    pause
)
endlocal & exit /b %EXIT_CODE%
