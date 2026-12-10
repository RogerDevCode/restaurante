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
if exist "%~dp0instalacion_completa_un_clic.bat" (
    echo [INFO] Configurando entorno por primera vez con el Instalador Inteligente 1-Clic...
    call "%~dp0instalacion_completa_un_clic.bat"
    set "EXIT_INST=%errorlevel%"
    popd >nul 2>&1
    exit /b %EXIT_INST%
)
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
    echo [INFO] Credenciales de MySQL aun no configuradas en .env.
    if exist "%~dp0instalador_inteligente_1clic.ps1" (
        echo [INFO] Ejecutando Instalador Inteligente 1-Clic para auto-configurar el sistema...
        call "%~dp0instalacion_completa_un_clic.bat"
        set "EXIT_INST=%errorlevel%"
        popd >nul 2>&1
        exit /b %EXIT_INST%
    )
    if exist "%~dp0instalar_mysql_y_bd.bat" (
        echo [INFO] Iniciando configurador automatico de usuario y base de datos MySQL...
        call "%~dp0instalar_mysql_y_bd.bat"
        if errorlevel 1 (
            echo [ERROR] No se completaron las credenciales de MySQL.
            pause
            popd >nul 2>&1
            exit /b 1
        )
    )
)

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
