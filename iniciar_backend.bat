@echo off
setlocal
title Restaurante 2026 - Backend API
pushd "%~dp0" >nul 2>&1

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

set "NEED_MYSQL_SETUP=0"
if not exist ".env" set "NEED_MYSQL_SETUP=1"
if exist ".env" (
    findstr /C:"CAMBIAR_POR_CLAVE_LOCAL_APP" ".env" >nul 2>&1
    if not errorlevel 1 set "NEED_MYSQL_SETUP=1"
)
if "%NEED_MYSQL_SETUP%"=="1" goto :ejecutar_setup
goto :cargar_env

:ejecutar_setup
echo [INFO] Primera ejecucion detectada: lanzando Instalador Inteligente 1-Clic...
if exist "%~dp0instalacion_completa_un_clic.bat" (
    call "%~dp0instalacion_completa_un_clic.bat"
    set "EXIT_SETUP=%errorlevel%"
    popd >nul 2>&1
    exit /b %EXIT_SETUP%
)
if exist "%~dp0instalar_mysql_y_bd.bat" (
    call "%~dp0instalar_mysql_y_bd.bat"
    if errorlevel 1 (
        popd >nul 2>&1
        exit /b 1
    )
)

:cargar_env
if exist ".env" (
    for /f "usebackq eol=# tokens=1,* delims==" %%A in (".env") do (
        if not "%%A"=="" (
            if "%%A"=="API_HOST" if not defined API_HOST set "API_HOST=%%~B"
            if "%%A"=="API_PORT" if not defined API_PORT set "API_PORT=%%~B"
        )
    )
)

if not defined JAVA_CMD (
    echo [ERROR] No se encontro Java 21. Ejecute instalacion_completa_un_clic.bat para configurarlo.
    pause
    popd >nul 2>&1
    exit /b 1
)

set "JAR_BACKEND=RestauranteBackend.jar"
if not exist "%JAR_BACKEND%" if exist "dist\RestauranteBackend.jar" set "JAR_BACKEND=dist\RestauranteBackend.jar"
if not exist "%JAR_BACKEND%" (
    echo [ERROR] No se encontro RestauranteBackend.jar.
    pause
    popd >nul 2>&1
    exit /b 1
)

if "%API_HOST%"=="" set "API_HOST=0.0.0.0"
if "%API_PORT%"=="" set "API_PORT=8080"
echo Iniciando Backend REST en %API_HOST%:%API_PORT%...
echo Tablets y telefonos (misma red Wi-Fi): http://IP-DE-ESTE-PC:%API_PORT%/
echo Cocina KDS: http://IP-DE-ESTE-PC:%API_PORT%/cocina  ^|  Gerencia: /gerencia
"%JAVA_CMD%" -jar "%JAR_BACKEND%"
set "BACKEND_EXIT=%errorlevel%"
if not "%BACKEND_EXIT%"=="0" (
    echo.
    echo [ERROR] El servidor Backend finalizo con codigo %BACKEND_EXIT%.
    echo Revise los registros en logs\ para diagnosticar el problema.
    pause
)
popd >nul 2>&1
exit /b %BACKEND_EXIT%
