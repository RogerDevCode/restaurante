@echo off
setlocal
title Actualizador seguro de base de datos - Restaurante 2026
pushd "%~dp0" >nul 2>&1

set "NO_PAUSE=0"
if /i "%~1"=="--no-pause" set "NO_PAUSE=1"
if /i "%~1"=="--batch" set "NO_PAUSE=1"

echo ========================================================
echo   ACTUALIZADOR SEGURO DE BASE DE DATOS - RESTAURANTE 2026
echo ========================================================
echo.

set "APP_DIR=%~dp0"
set "APP_JAR=%APP_DIR%Restaurante.jar"
set "APP_LIB=%APP_DIR%lib"
if exist "%APP_JAR%" goto :app_encontrado
if exist "%~dp0..\Restaurante.jar" (
    set "APP_DIR=%~dp0..\"
    set "APP_JAR=%~dp0..\Restaurante.jar"
    set "APP_LIB=%~dp0..\lib"
    goto :app_encontrado
)
if not exist "%APP_DIR%dist\Restaurante.jar" goto :buscar_subcarpeta
set "APP_JAR=%APP_DIR%dist\Restaurante.jar"
if exist "%APP_DIR%dist\lib" set "APP_LIB=%APP_DIR%dist\lib"
goto :app_encontrado

:buscar_subcarpeta
if not exist "%APP_DIR%Restaurante_Ejecutable\Restaurante.jar" goto :app_encontrado
set "APP_DIR=%APP_DIR%Restaurante_Ejecutable\"
set "APP_JAR=%APP_DIR%Restaurante.jar"
set "APP_LIB=%APP_DIR%lib"

:app_encontrado
set "JAVA_CMD="
if exist "%APP_DIR%runtime\jre21\bin\java.exe" set "JAVA_CMD=%APP_DIR%runtime\jre21\bin\java.exe"
if not defined JAVA_CMD if exist "%~dp0runtime\jre21\bin\java.exe" set "JAVA_CMD=%~dp0runtime\jre21\bin\java.exe"
if not defined JAVA_CMD if exist "%~dp0Restaurante_Ejecutable\runtime\jre21\bin\java.exe" set "JAVA_CMD=%~dp0Restaurante_Ejecutable\runtime\jre21\bin\java.exe"
if not defined JAVA_CMD if defined JAVA_HOME if exist "%JAVA_HOME%\bin\java.exe" set "JAVA_CMD=%JAVA_HOME%\bin\java.exe"
if not defined JAVA_CMD for /f "delims=" %%J in ('where java.exe 2^>nul') do if not defined JAVA_CMD set "JAVA_CMD=%%J"
if not defined JAVA_CMD (
    echo [ERROR] No se encontro Java. Instale Java 21 y vuelva a ejecutar.
    set "EXIT_CODE=1"
    goto :finish
)
if not exist "%APP_JAR%" (
    echo [ERROR] No se encontro Restaurante.jar. Compile o genere el paquete antes de migrar.
    set "EXIT_CODE=1"
    goto :finish
)
if not exist "%APP_DIR%.env" (
    echo [ERROR] No se encontro .env. La actualizacion no usara credenciales supuestas.
    set "EXIT_CODE=1"
    goto :finish
)

echo [INFO] Se creara y verificara un respaldo antes de cualquier cambio de esquema.
echo [INFO] Una base desconocida o incompleta se rechazara sin reconstruirla.
pushd "%APP_DIR%"
"%JAVA_CMD%" -cp "%APP_JAR%;%APP_LIB%\*" restaurante.Restaurante --migrate-db
set "JAVA_EXIT=%ERRORLEVEL%"
popd
if not "%JAVA_EXIT%"=="0" (
    echo.
    echo [ERROR] La migracion fallo. No se importo BD.sql. Revise logs y respaldos.
    set "EXIT_CODE=1"
    goto :finish
)

echo.
echo [OK] Migracion completada y postcondiciones verificadas.
set "EXIT_CODE=0"

:finish
popd >nul 2>&1
if "%NO_PAUSE%"=="1" exit /b %EXIT_CODE%
echo.
pause
exit /b %EXIT_CODE%
