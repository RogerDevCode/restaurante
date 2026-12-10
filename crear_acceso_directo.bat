@echo off
setlocal
title Crear Acceso Directo en el Escritorio - Restaurante 2026
pushd "%~dp0" >nul 2>&1

echo ========================================================
echo   CREANDO ACCESO DIRECTO EN EL ESCRITORIO DE WINDOWS
echo   Restaurante 2026
echo ========================================================
echo.

set "BACKEND_BAT=%~dp0iniciar_backend.bat"
set "CLIENTE_BAT=%~dp0iniciar_cliente.bat"
set "ICO_FILE=%~dp0icono_restaurante.ico"
set "APP_DIR=%~dp0"

powershell -NoProfile -ExecutionPolicy Bypass -Command ^
    "$wsh = New-Object -ComObject WScript.Shell; " ^
    "$desktop = [Environment]::GetFolderPath([Environment+SpecialFolder]::Desktop); " ^
    "$q = [char]34; " ^
    "$ico = $env:ICO_FILE; $app = $env:APP_DIR; " ^
    "if (Test-Path -LiteralPath $env:BACKEND_BAT) { " ^
    "    $sc1 = $wsh.CreateShortcut((Join-Path $desktop 'Restaurante 2026 - 1. Servidor Backend.lnk')); " ^
    "    $sc1.TargetPath = 'cmd.exe'; " ^
    "    $sc1.Arguments = '/c ' + $q + $q + $env:BACKEND_BAT + $q + $q; " ^
    "    $sc1.WorkingDirectory = $app; " ^
    "    if (Test-Path -LiteralPath $ico) { $sc1.IconLocation = ($ico + ',0') }; " ^
    "    $sc1.Description = 'Servidor Backend REST - Restaurante 2026'; " ^
    "    $sc1.Save(); " ^
    "}; " ^
    "if (Test-Path -LiteralPath $env:CLIENTE_BAT) { " ^
    "    foreach ($name in @('Restaurante 2026 - 2. Caja Cliente.lnk','Restaurante 2026.lnk')) { " ^
    "        $sc2 = $wsh.CreateShortcut((Join-Path $desktop $name)); " ^
    "        $sc2.TargetPath = 'cmd.exe'; " ^
    "        $sc2.Arguments = '/c ' + $q + $q + $env:CLIENTE_BAT + $q + $q; " ^
    "        $sc2.WorkingDirectory = $app; " ^
    "        if (Test-Path -LiteralPath $ico) { $sc2.IconLocation = ($ico + ',0') }; " ^
    "        $sc2.Description = 'Sistema de Gestion de Restaurante 2026'; " ^
    "        $sc2.Save(); " ^
    "    } " ^
    "}; " ^
    "Write-Host '  [OK] Accesos directos creados en el Escritorio.' -ForegroundColor Green"

if errorlevel 1 (
    echo.
    echo [ERROR] No se pudo crear el acceso directo.
    pause
    popd >nul 2>&1
    exit /b 1
)

echo.
echo ========================================================
echo  ACCESO DIRECTO CREADO EXITOSAMENTE EN EL ESCRITORIO
echo  (El acceso directo no modifica la base de datos)
echo ========================================================
echo.
pause
popd >nul 2>&1
exit /b 0
