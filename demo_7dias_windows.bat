@echo off
setlocal
title Demo 7 Dias de Ventas - Restaurante 2026
cd /d "%~dp0"

where powershell >nul 2>nul
if %ERRORLEVEL% neq 0 (
    echo [ERROR] No se encontro PowerShell en el sistema.
    pause
    exit /b 1
)

powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0demo_7dias_windows.ps1" %*
set "DEMO_EXIT=%ERRORLEVEL%"

echo.
pause
exit /b %DEMO_EXIT%
