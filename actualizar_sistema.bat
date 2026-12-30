@echo off
setlocal EnableExtensions
title Restaurante 2026 - Actualizador Seguro de Sistema
pushd "%~dp0" >nul 2>&1

set "NO_PAUSE=0"
set "PS_ARGS="
set "IS_ELEVATED_CHILD=0"

:parse_args
if "%~1"=="" goto :args_done
if /i "%~1"=="--elevated" goto :parse_elevated
if /i "%~1"=="--no-pause" set "NO_PAUSE=1" & shift & goto :parse_args
if /i "%~1"=="--forzar" set "PS_ARGS=%PS_ARGS% -Forzar" & shift & goto :parse_args
if /i "%~1"=="-Forzar" set "PS_ARGS=%PS_ARGS% -Forzar" & shift & goto :parse_args
if /i "%~1"=="--destino" set "PS_ARGS=%PS_ARGS% -Destino \"%~2\"" & shift & shift & goto :parse_args
if /i "%~1"=="-Destino" set "PS_ARGS=%PS_ARGS% -Destino \"%~2\"" & shift & shift & goto :parse_args
if /i "%~1"=="--rollback" goto :delegar_rollback
shift
goto :parse_args

:parse_elevated
set "IS_ELEVATED_CHILD=1"
shift
if not "%~1"=="" if not "%~1"=="-" set "REST2026_CALLER_DESKTOP_B64=%~1"
shift
goto :parse_args

:delegar_rollback
if exist "%~dp0revertir_actualizacion.bat" (
    call "%~dp0revertir_actualizacion.bat"
    set "RB_EXIT=%errorlevel%"
    popd >nul 2>&1
    exit /b %RB_EXIT%
)
echo [ERROR] No se encontro revertir_actualizacion.bat en "%~dp0".
set "EXIT_CODE=1"
goto :finish

:args_done
if not exist "%~dp0actualizar_sistema.ps1" (
    echo [ERROR] No se encontro actualizar_sistema.ps1 junto a este script.
    echo Descomprima el paquete ZIP completo antes de ejecutar la actualizacion.
    set "EXIT_CODE=1"
    goto :finish
)

:: Propagar Escritorio real del operador antes de elevar (Windows 10/11 + OneDrive)
if not defined REST2026_CALLER_DESKTOP_B64 (
    for /f "usebackq delims=" %%D in (`powershell -NoProfile -ExecutionPolicy Bypass -Command "[Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes([Environment]::GetFolderPath('Desktop')))" 2^>nul`) do (
        set "REST2026_CALLER_DESKTOP_B64=%%D"
    )
)

powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0actualizar_sistema.ps1" %PS_ARGS%
set "EXIT_CODE=%errorlevel%"

:finish
popd >nul 2>&1
if not "%NO_PAUSE%"=="1" (
    echo.
    pause
)
endlocal & exit /b %EXIT_CODE%
