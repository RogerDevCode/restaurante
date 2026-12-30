@echo off
setlocal
title Sistema de Restaurante 2026 - Iniciando
pushd "%~dp0" >nul 2>&1
cls

echo ========================================================
echo       SISTEMA DE GESTION DE RESTAURANTE 2026
echo ========================================================
echo.

set "JAVA_CMD="
if exist "%~dp0runtime\jre21\bin\java.exe" goto :usar_jre_privado
if defined JAVA_HOME goto :usar_java_home
goto :buscar_java_path

:usar_jre_privado
set "JAVA_HOME=%~dp0runtime\jre21"
set "JAVA_CMD=%~dp0runtime\jre21\bin\java.exe"
set "PATH=%~dp0runtime\jre21\bin;%PATH%"
goto :java_listo

:usar_java_home
if not exist "%JAVA_HOME%\bin\java.exe" goto :buscar_java_path
set "JAVA_CMD=%JAVA_HOME%\bin\java.exe"
set "PATH=%JAVA_HOME%\bin;%PATH%"
goto :java_listo

:buscar_java_path
for /f "delims=" %%J in ('where java.exe 2^>nul') do if not defined JAVA_CMD set "JAVA_CMD=%%J"

:java_listo
sc query RestauranteMySQL >nul 2>&1
if %errorlevel% equ 0 net start RestauranteMySQL >nul 2>&1

if not defined JAVA_CMD goto :sin_java
"%JAVA_CMD%" -version >nul 2>&1
if %errorlevel% equ 0 goto :verificar_env

:sin_java
if exist "%~dp0instalacion_completa_un_clic.bat" goto :menu_entorno
echo [ERROR] Java no esta instalado o no se encuentra en el PATH ni JAVA_HOME.
echo Por favor ejecute 'instalacion_completa_un_clic.bat' para configurar el sistema automaticamente.
echo.
pause
popd >nul 2>&1
exit /b 1

:verificar_env
set "NEED_MYSQL_SETUP=0"
if not exist ".env" set "NEED_MYSQL_SETUP=1"
if exist ".env" (
    findstr /C:"CAMBIAR_POR_CLAVE_LOCAL_APP" ".env" >nul 2>&1
    if not errorlevel 1 set "NEED_MYSQL_SETUP=1"
)
if "%NEED_MYSQL_SETUP%"=="1" (
    if exist "%~dp0instalacion_completa_un_clic.bat" goto :menu_entorno
)
goto :arrancar_app

:menu_entorno
echo ========================================================================
echo           RESTAURANTE 2026  -  ASISTENTE DE ARRANQUE
echo ========================================================================
echo   El entorno aun no esta configurado (falta Java 21 o .env).
echo ------------------------------------------------------------------------
echo.
echo   [1] INSTALAR EN MODO PRODUCCION  (BD limpia, solo admin / admin)
echo       Ejecuta instalacion_completa_un_clic.bat --produccion
echo.
echo   [2] INSTALAR EN MODO DEMO        (90 platos + 7 dias de ventas)
echo       Ejecuta instalacion_completa_un_clic.bat --demo
echo.
echo   [3] LIMPIAR / REINICIAR BASE DE DATOS  (delegado a clean-db.bat)
echo       Abre el menu unico de mantenimiento (operativa / total / DROP).
echo.
echo   [0] Cancelar y salir
echo.
echo ------------------------------------------------------------------------
set "OPC_ARR="
set /p "OPC_ARR=  Seleccione una opcion [1 / 2 / 3 / 0]: "
if not defined OPC_ARR goto :salir_menu
set "OPC_ARR=%OPC_ARR:"=%"
if "%OPC_ARR%"=="1" (
    call "%~dp0instalacion_completa_un_clic.bat" --produccion
    set "EXIT_INST=%errorlevel%"
    popd >nul 2>&1
    exit /b %EXIT_INST%
)
if "%OPC_ARR%"=="2" (
    call "%~dp0instalacion_completa_un_clic.bat" --demo
    set "EXIT_INST=%errorlevel%"
    popd >nul 2>&1
    exit /b %EXIT_INST%
)
if "%OPC_ARR%"=="3" (
    set "CLEAN_BAT=%~dp0mantenimiento_avanzado\clean-db.bat"
    if not exist "%CLEAN_BAT%" set "CLEAN_BAT=%~dp0clean-db.bat"
    if exist "%CLEAN_BAT%" (
        call "%CLEAN_BAT%"
        set "EXIT_INST=%errorlevel%"
        popd >nul 2>&1
        exit /b %EXIT_INST%
    )
    echo [ERROR] No se encontro clean-db.bat en "%~dp0mantenimiento_avanzado\" ni en "%~dp0"
    pause
    popd >nul 2>&1
    exit /b 1
)
:salir_menu
echo Operacion cancelada por el usuario.
popd >nul 2>&1
exit /b 0

:arrancar_app

if exist "Restaurante.jar" (
    echo [INFO] Ejecutando Sistema desde Restaurante.jar...
    "%JAVA_CMD%" -cp "%~dp0Restaurante.jar;%~dp0lib\*" restaurante.Restaurante
    goto :fin
)

if exist "dist\Restaurante.jar" (
    echo [INFO] Ejecutando Sistema desde dist\Restaurante.jar...
    "%JAVA_CMD%" -cp "%~dp0dist\Restaurante.jar;%~dp0dist\lib\*;%~dp0lib\*" restaurante.Restaurante
    goto :fin
)

where ant >nul 2>&1
if %errorlevel% equ 0 (
    echo [INFO] Compilando y ejecutando con Apache Ant...
    call ant run
    goto :fin
)

echo [ERROR] No se encontro Restaurante.jar ni dist\Restaurante.jar.
echo Ejecute 'generar_restaurante_ejecutable.bat' o compile con Maven/Ant primero.
pause
popd >nul 2>&1
exit /b 1

:fin
set "APP_EXIT=%errorlevel%"
if not "%APP_EXIT%"=="0" (
    echo.
    echo [AVISO] La aplicacion finalizo con codigo de error %APP_EXIT%.
    echo Revisa los archivos en la carpeta logs\ para mas informacion.
    pause
)
popd >nul 2>&1
exit /b %APP_EXIT%
