@echo off
setlocal
title Restaurante 2026 - Cliente Swing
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
if not defined JAVA_CMD (
    echo [ERROR] No se encontro Java 21. Ejecute instalacion_completa_un_clic.bat para configurarlo.
    pause
    popd >nul 2>&1
    exit /b 1
)

if exist ".env" (
    for /f "usebackq eol=# tokens=1,* delims==" %%A in (".env") do (
        if not "%%A"=="" (
            if "%%A"=="RESTAURANTE_API_URL" if not defined RESTAURANTE_API_URL set "RESTAURANTE_API_URL=%%~B"
            if "%%A"=="RESTAURANTE_CAJA" if not defined RESTAURANTE_CAJA set "RESTAURANTE_CAJA=%%~B"
            if "%%A"=="API_PORT" if not defined API_PORT set "API_PORT=%%~B"
        )
    )
)

set "JAR_CLIENTE=RestauranteCliente.jar"
if not exist "%JAR_CLIENTE%" if exist "dist\RestauranteCliente.jar" set "JAR_CLIENTE=dist\RestauranteCliente.jar"
if not exist "%JAR_CLIENTE%" if exist "Restaurante.jar" set "JAR_CLIENTE=Restaurante.jar"
if not exist "%JAR_CLIENTE%" (
    echo [ERROR] No se encontro RestauranteCliente.jar.
    pause
    popd >nul 2>&1
    exit /b 1
)

if "%API_PORT%"=="" set "API_PORT=8080"
if "%RESTAURANTE_API_URL%"=="" set "RESTAURANTE_API_URL=http://127.0.0.1:%API_PORT%"

:: Si el cliente apunta a localhost/127.0.0.1 y el backend local existe pero no escucha, auto-iniciarlo en segundo plano
if exist "%~dp0iniciar_backend.bat" if exist "%~dp0RestauranteBackend.jar" (
    powershell -NoProfile -ExecutionPolicy Bypass -Command ^
        "$u = $env:RESTAURANTE_API_URL; try { $uri = [Uri]$u } catch { exit 0 }; " ^
        "if ($uri.Host -notin @('127.0.0.1','localhost','::1')) { exit 0 }; " ^
        "$port = if ($uri.Port -gt 0) { $uri.Port } else { 8080 }; " ^
        "function Test-Port([int]$p) { $c = New-Object Net.Sockets.TcpClient; try { $ar = $c.BeginConnect('127.0.0.1',$p,$null,$null); return ($ar.AsyncWaitHandle.WaitOne(400,$false) -and $c.Connected) } catch { return $false } finally { $c.Close() } }; " ^
        "if (Test-Port $port) { exit 0 }; " ^
        "Write-Host '[INFO] Iniciando Servidor Backend local automaticamente...'; " ^
        "$q = [char]34; $wd = (Get-Location).Path; $arg = '/c ' + $q + $q + (Join-Path $wd 'iniciar_backend.bat') + $q + $q; " ^
        "Start-Process 'cmd.exe' -ArgumentList $arg -WorkingDirectory $wd -WindowStyle Minimized | Out-Null; " ^
        "for ($i=0; $i -lt 40; $i++) { if (Test-Port $port) { exit 0 }; Start-Sleep -Milliseconds 500 }"
)

echo Iniciando Cliente Swing conectado a %RESTAURANTE_API_URL%...
"%JAVA_CMD%" -jar "%JAR_CLIENTE%"
set "CLIENTE_EXIT=%errorlevel%"
if not "%CLIENTE_EXIT%"=="0" (
    echo.
    echo [ERROR] El cliente finalizo con codigo %CLIENTE_EXIT%.
    echo Revise los registros en logs\ para mas detalles.
    pause
)
popd >nul 2>&1
exit /b %CLIENTE_EXIT%
