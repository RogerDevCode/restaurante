@echo off
setlocal EnableExtensions
chcp 65001 >nul 2>&1
title Verificar Version de Base de Datos - Restaurante 2026
pushd "%~dp0" >nul 2>&1

set "DB_HOST=127.0.0.1"
set "DB_PORT=3306"
set "DB_USER=root"
set "DB_NAME=restaurante"
set "NO_PAUSE=0"

if /i "%~1"=="--no-pause" set "NO_PAUSE=1" & shift
if not "%~1"=="" set "DB_USER=%~1"
if not "%~2"=="" set "DB_NAME=%~2"
if not "%~3"=="" set "DB_HOST=%~3"
if not "%~4"=="" set "DB_PORT=%~4"

rem Localizar mysql.exe (PATH o rutas habituales de Windows)
set "MYSQL_EXE="
for /f "delims=" %%I in ('where mysql 2^>nul') do (
    if not defined MYSQL_EXE set "MYSQL_EXE=%%I"
)
if not defined MYSQL_EXE (
    for %%P in (
        "%ProgramFiles%\MySQL\MySQL Server 8.4\bin\mysql.exe"
        "%ProgramFiles%\MySQL\MySQL Server 8.0\bin\mysql.exe"
        "%ProgramFiles%\MySQL\MySQL Server 5.7\bin\mysql.exe"
        "C:\xampp\mysql\bin\mysql.exe"
    ) do (
        if not defined MYSQL_EXE if exist %%P set "MYSQL_EXE=%%~P"
    )
)
if not defined MYSQL_EXE (
    for /d %%D in ("%ProgramFiles%\MySQL\MySQL Server *" "%ProgramFiles%\MariaDB*" "C:\laragon\bin\mysql\*" "C:\wamp64\bin\mysql\*") do (
        if not defined MYSQL_EXE if exist "%%~D\bin\mysql.exe" set "MYSQL_EXE=%%~D\bin\mysql.exe"
    )
)

if not defined MYSQL_EXE (
    echo [ERROR] No se encontro mysql.exe en PATH ni en las rutas estandar de MySQL/XAMPP/Laragon/WAMP.
    echo Agregue la carpeta bin de MySQL al PATH o ejecute este script desde el servidor donde esta MySQL.
    set "EXIT_CODE=1"
    goto :finish
)

echo ========================================================================
echo       RESTAURANTE 2026 - VERSION DE BASE DE DATOS Y MIGRACIONES
echo ========================================================================
echo   Servidor : %DB_HOST%:%DB_PORT%
echo   Base     : %DB_NAME%
echo   Usuario  : %DB_USER%
echo   Cliente  : %MYSQL_EXE%
echo ------------------------------------------------------------------------
echo Ingrese la clave de MySQL para '%DB_USER%' cuando se solicite:
echo.

"%MYSQL_EXE%" -h %DB_HOST% -P %DB_PORT% -u %DB_USER% -p %DB_NAME% -e "SELECT VERSION() AS mysql_ver; SELECT version, nombre, estado, aplicada_en FROM schema_migrations ORDER BY version DESC LIMIT 5;"
set "EXIT_CODE=%ERRORLEVEL%"

echo.
if "%EXIT_CODE%"=="0" (
    echo [OK] Consulta completada correctamente.
) else (
    echo [ERROR] No se pudo consultar la base de datos ^(codigo %EXIT_CODE%^).
    echo Verifique que el servicio MySQL este activo, la clave sea correcta y la BD '%DB_NAME%' exista.
)

:finish
popd >nul 2>&1
if not "%NO_PAUSE%"=="1" (
    echo.
    pause
)
endlocal & exit /b %EXIT_CODE%
