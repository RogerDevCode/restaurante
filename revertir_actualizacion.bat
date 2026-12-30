@echo off
setlocal EnableExtensions
title Revertir Actualizacion - Restaurante 2026
pushd "%~dp0" >nul 2>&1

set "NO_ELEVATE=0"
set "PS_ARGS="
:parse_args
if "%~1"=="" goto :args_done
if /i "%~1"=="-NoElevate" (
    set "NO_ELEVATE=1"
) else (
    set "PS_ARGS=%PS_ARGS% %1"
)
shift
goto :parse_args
:args_done

set "PS_SCRIPT=%~dp0revertir_actualizacion.ps1"
if not exist "%PS_SCRIPT%" (
    echo [ERROR] No se encontro "%PS_SCRIPT%".
    pause
    popd >nul 2>&1
    exit /b 1
)

if "%NO_ELEVATE%"=="1" goto :run_ps

whoami /groups 2>nul | findstr /C:"S-1-16-12288" >nul 2>&1
if "%ERRORLEVEL%"=="0" goto :run_ps

echo [INFO] Solicitando permisos de Administrador para revertir actualizacion...
powershell -NoProfile -ExecutionPolicy Bypass -Command ^
    "$p = Start-Process -FilePath 'cmd.exe' -ArgumentList '/c \"\"%~f0\" -NoElevate %PS_ARGS%\"' -Verb RunAs -PassThru -Wait; if ($null -eq $p.ExitCode) { exit 1 } else { exit $p.ExitCode }"
set "RC=%ERRORLEVEL%"
popd >nul 2>&1
exit /b %RC%

:run_ps
powershell -NoProfile -ExecutionPolicy Bypass -File "%PS_SCRIPT%" %PS_ARGS%
set "RC=%ERRORLEVEL%"
popd >nul 2>&1
if not "%RC%"=="0" (
    echo.
    echo [ERROR] La reversion finalizo con codigo %RC%.
)
echo.
pause
exit /b %RC%
