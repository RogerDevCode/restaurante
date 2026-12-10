@echo off
setlocal EnableExtensions
title Instalador de base nueva - Restaurante 2026
pushd "%~dp0" >nul 2>&1

set "IS_ADMIN=0"
whoami /groups 2>nul | findstr /R /C:"S-1-16-12288" /C:"S-1-16-16384" >nul 2>&1
if %errorlevel% equ 0 set "IS_ADMIN=1"
if "%IS_ADMIN%"=="1" goto :ya_elevado
net session >nul 2>&1
if %errorlevel% equ 0 goto :ya_elevado

echo [INFO] Se requieren permisos de Administrador para iniciar el servicio MySQL.
set "SELF_BAT=%~f0"
powershell -NoProfile -ExecutionPolicy Bypass -Command "try { $q = [char]34; $arg = '/c ' + $q + $q + $env:SELF_BAT + $q + $q; $p = Start-Process -FilePath 'cmd.exe' -ArgumentList $arg -Verb RunAs -Wait -PassThru -ErrorAction Stop; if ($null -eq $p.ExitCode) { exit 1 } else { exit $p.ExitCode } } catch [System.ComponentModel.Win32Exception] { if ($_.Exception.NativeErrorCode -eq 1223) { exit 1223 } else { exit 1 } } catch { exit 1 }"
set "UAC_EXIT=%errorlevel%"
popd >nul 2>&1
exit /b %UAC_EXIT%

:ya_elevado
if not exist "%~dp0instalar_mysql_y_bd.ps1" (
    echo [ERROR] No se encontro instalar_mysql_y_bd.ps1.
    pause
    popd >nul 2>&1
    exit /b 1
)

powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0instalar_mysql_y_bd.ps1"
set "INSTALLER_EXIT=%errorlevel%"
if not "%INSTALLER_EXIT%"=="0" echo [ERROR] Instalacion detenida. No se sobrescribio una base existente.
echo.
pause
popd >nul 2>&1
exit /b %INSTALLER_EXIT%
