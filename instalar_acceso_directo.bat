@echo off
setlocal EnableExtensions
title Instalador de Acceso Directo - Restaurante 2026
pushd "%~dp0" >nul 2>&1

set "PS_NO_ELEVATE="
if /i "%~1"=="--elevated" if not "%~2"=="" set "REST2026_CALLER_DESKTOP_B64=%~2"
if /i "%~1"=="--elevated" if not "%~3"=="" set "REST2026_CALLER_PROGRAMS_B64=%~3"
if /i "%~1"=="--no-elevate" set "PS_NO_ELEVATE=-NoElevate"

:: Verificar privilegios de Administrador (sin depender de LanmanServer)
set "IS_ADMIN=0"
whoami /groups 2>nul | findstr /R /C:"S-1-16-12288" /C:"S-1-16-16384" >nul 2>&1
if %errorlevel% equ 0 set "IS_ADMIN=1"
if "%IS_ADMIN%"=="1" goto :ya_elevado
net session >nul 2>&1
if %errorlevel% equ 0 goto :ya_elevado

if /i "%~1"=="--no-elevate" goto :sin_elevacion
if /i "%~1"=="--elevated" goto :sin_elevacion

echo [INFO] Solicitando permisos de Administrador para verificacion y configuracion del sistema...
set "SELF_BAT=%~f0"
powershell -NoProfile -ExecutionPolicy Bypass -Command "try { $d = [Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes([Environment]::GetFolderPath('Desktop'))); $pr = [Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes([Environment]::GetFolderPath('Programs'))); $q = [char]34; $arg = '/c ' + $q + $q + $env:SELF_BAT + $q + ' --elevated ' + $d + ' ' + $pr + $q; $p = Start-Process -FilePath 'cmd.exe' -ArgumentList $arg -Verb RunAs -Wait -PassThru -ErrorAction Stop; if ($null -eq $p.ExitCode) { exit 1 } else { exit $p.ExitCode } } catch [System.ComponentModel.Win32Exception] { if ($_.Exception.NativeErrorCode -eq 1223) { exit 1223 } else { exit 1 } } catch { exit 1 }"
set "UAC_EXIT=%errorlevel%"
if "%UAC_EXIT%"=="1223" goto :uac_cancelado
popd >nul 2>&1
exit /b %UAC_EXIT%

:uac_cancelado
echo [INFO] Elevacion UAC cancelada; continuando con permisos de usuario actual...
set "PS_NO_ELEVATE=-NoElevate"
goto :ejecutar_ps1

:sin_elevacion
set "PS_NO_ELEVATE=-NoElevate"
goto :ejecutar_ps1

:ya_elevado
:ejecutar_ps1
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0instalar_acceso_directo.ps1" %PS_NO_ELEVATE%
set "PS_EXIT=%errorlevel%"
if "%PS_EXIT%"=="0" goto :fin_ok

echo.
echo [AVISO] El instalador finalizo con observaciones (codigo %PS_EXIT%). Presione cualquier tecla para cerrar.
pause >nul
popd >nul 2>&1
exit /b %PS_EXIT%

:fin_ok
popd >nul 2>&1
exit /b 0
