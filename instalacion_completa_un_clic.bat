@echo off
setlocal EnableExtensions
title Restaurante 2026 - Instalador Inteligente 1-Clic (Windows 10 / 11)
pushd "%~dp0" >nul 2>&1

:: Parsear parametros soportados (--produccion, --demo, --clean-db, --borrar-todo / --desinstalar, --forzar, --headless, --no-auto-launch)
set "IS_ELEVATED_CHILD=0"
set "PS_NO_ELEVATE="
set "FALLBACK_NO_ELEVATE="
set "FLAG_PRODUCCION="
set "FLAG_ACTUALIZAR="
set "FLAG_DEMO="
set "FLAG_BORRAR_TODO="
set "FLAG_FORZAR="
set "FLAG_HEADLESS="
set "FLAG_NO_AUTOLAUNCH="
set "FORWARD_BAT_ARGS="

:parse_args
if "%~1"=="" goto :args_done
if /i "%~1"=="--elevated" goto :parse_elevated
if /i "%~1"=="--no-elevate" set "PS_NO_ELEVATE=-NoElevate" & set "FALLBACK_NO_ELEVATE=-NoElevate" & shift & goto :parse_args
if /i "%~1"=="-NoElevate" set "PS_NO_ELEVATE=-NoElevate" & set "FALLBACK_NO_ELEVATE=-NoElevate" & shift & goto :parse_args
if /i "%~1"=="--produccion" set "FLAG_PRODUCCION=-Produccion" & set "FORWARD_BAT_ARGS=%FORWARD_BAT_ARGS% --produccion" & shift & goto :parse_args
if /i "%~1"=="-Produccion" set "FLAG_PRODUCCION=-Produccion" & set "FORWARD_BAT_ARGS=%FORWARD_BAT_ARGS% --produccion" & shift & goto :parse_args
if /i "%~1"=="--actualizar" set "FLAG_ACTUALIZAR=-Actualizar" & set "FLAG_PRODUCCION=-Produccion" & set "FORWARD_BAT_ARGS=%FORWARD_BAT_ARGS% --actualizar" & shift & goto :parse_args
if /i "%~1"=="-Actualizar" set "FLAG_ACTUALIZAR=-Actualizar" & set "FLAG_PRODUCCION=-Produccion" & set "FORWARD_BAT_ARGS=%FORWARD_BAT_ARGS% --actualizar" & shift & goto :parse_args
if /i "%~1"=="--demo" set "FLAG_DEMO=1" & set "FORWARD_BAT_ARGS=%FORWARD_BAT_ARGS% --demo" & shift & goto :parse_args
if /i "%~1"=="-Demo" set "FLAG_DEMO=1" & set "FORWARD_BAT_ARGS=%FORWARD_BAT_ARGS% --demo" & shift & goto :parse_args
if /i "%~1"=="--clean-db" goto :delegar_clean_db
if /i "%~1"=="--borrar-todo" set "FLAG_BORRAR_TODO=-BorrarTodo" & set "FORWARD_BAT_ARGS=%FORWARD_BAT_ARGS% --borrar-todo" & shift & goto :parse_args
if /i "%~1"=="--desinstalar" set "FLAG_BORRAR_TODO=-BorrarTodo" & set "FORWARD_BAT_ARGS=%FORWARD_BAT_ARGS% --borrar-todo" & shift & goto :parse_args
if /i "%~1"=="-BorrarTodo" set "FLAG_BORRAR_TODO=-BorrarTodo" & set "FORWARD_BAT_ARGS=%FORWARD_BAT_ARGS% --borrar-todo" & shift & goto :parse_args
if /i "%~1"=="-Uninstall" set "FLAG_BORRAR_TODO=-BorrarTodo" & set "FORWARD_BAT_ARGS=%FORWARD_BAT_ARGS% --borrar-todo" & shift & goto :parse_args
if /i "%~1"=="--forzar" set "FLAG_FORZAR=-Forzar" & set "FORWARD_BAT_ARGS=%FORWARD_BAT_ARGS% --forzar" & shift & goto :parse_args
if /i "%~1"=="-Forzar" set "FLAG_FORZAR=-Forzar" & set "FORWARD_BAT_ARGS=%FORWARD_BAT_ARGS% --forzar" & shift & goto :parse_args
if /i "%~1"=="-Force" set "FLAG_FORZAR=-Forzar" & set "FORWARD_BAT_ARGS=%FORWARD_BAT_ARGS% --forzar" & shift & goto :parse_args
if /i "%~1"=="--headless" set "FLAG_HEADLESS=-Headless" & set "FORWARD_BAT_ARGS=%FORWARD_BAT_ARGS% --headless" & shift & goto :parse_args
if /i "%~1"=="-Headless" set "FLAG_HEADLESS=-Headless" & set "FORWARD_BAT_ARGS=%FORWARD_BAT_ARGS% --headless" & shift & goto :parse_args
if /i "%~1"=="--no-auto-launch" set "FLAG_NO_AUTOLAUNCH=-NoAutoLaunch" & set "FORWARD_BAT_ARGS=%FORWARD_BAT_ARGS% --no-auto-launch" & shift & goto :parse_args
if /i "%~1"=="-NoAutoLaunch" set "FLAG_NO_AUTOLAUNCH=-NoAutoLaunch" & set "FORWARD_BAT_ARGS=%FORWARD_BAT_ARGS% --no-auto-launch" & shift & goto :parse_args
shift
goto :parse_args

:parse_elevated
set "IS_ELEVATED_CHILD=1"
shift
if not "%~1"=="" if not "%~1"=="-" set "REST2026_CALLER_DESKTOP_B64=%~1"
shift
if not "%~1"=="" if not "%~1"=="-" set "REST2026_CALLER_PROGRAMS_B64=%~1"
shift
goto :parse_args

:args_done
:: En modo --borrar-todo escribimos el log de bootstrap en %TEMP% para no dejar archivos abiertos en logs\
if defined FLAG_BORRAR_TODO goto :boot_log_temp
if not exist "%~dp0logs" mkdir "%~dp0logs" >nul 2>&1
set "BOOT_LOG=%~dp0logs\instalador_bootstrap_cmd.log"
goto :boot_log_listo

:boot_log_temp
set "BOOT_LOG=%TEMP%\rest2026_uninstall_bootstrap.log"

:boot_log_listo
echo ====================================================================== >> "%BOOT_LOG%"
echo [%DATE% %TIME%] Inicio instalacion_completa_un_clic.bat >> "%BOOT_LOG%"
echo Directorio actual : "%~dp0" >> "%BOOT_LOG%"
echo Flags detectados  : "%FORWARD_BAT_ARGS%" >> "%BOOT_LOG%"
echo Usuario Windows   : "%USERNAME%" en "%COMPUTERNAME%" >> "%BOOT_LOG%"

:: 1. Verificar que el ZIP fue extraido (salvo en --borrar-todo donde puede limpiarse una instalacion parcial)
if defined FLAG_BORRAR_TODO goto :jar_verificado
if exist "%~dp0Restaurante.jar" goto :jar_verificado
if exist "%~dp0Restaurante_Ejecutable\Restaurante.jar" goto :jar_verificado

echo [ERROR] No se encontro Restaurante.jar junto al instalador (posible ejecucion dentro del ZIP sin extraer). >> "%BOOT_LOG%"
powershell -NoProfile -ExecutionPolicy Bypass -Command "Add-Type -AssemblyName System.Windows.Forms; [System.Windows.Forms.MessageBox]::Show('Debes descomprimir primero el archivo ZIP antes de instalar.' + [Environment]::NewLine + [Environment]::NewLine + '1. Haz clic derecho sobre el archivo ZIP.' + [Environment]::NewLine + '2. Selecciona Extraer todo... en C:\Restaurante.' + [Environment]::NewLine + '3. Abre la carpeta extraida y ejecuta instalacion_completa_un_clic.bat.', 'Restaurante 2026 - Extraer ZIP primero', 'OK', 'Warning') | Out-Null"
popd >nul 2>&1
exit /b 1

:jar_verificado
echo [OK] Carpeta extraida verificada. >> "%BOOT_LOG%"

:: 1b. Menu unificado (solo cuando no se indico modo explicito ni es hijo elevado ni headless/forzar)
if "%IS_ELEVATED_CHILD%"=="1" goto :menu_listo
if defined FLAG_PRODUCCION goto :menu_listo
if defined FLAG_ACTUALIZAR goto :menu_listo
if defined FLAG_DEMO goto :menu_listo
if defined FLAG_BORRAR_TODO goto :menu_listo
if defined FLAG_HEADLESS goto :menu_listo
if defined FLAG_FORZAR goto :menu_listo

echo.
echo ========================================================================
echo           RESTAURANTE 2026  -  INSTALADOR / MANTENIMIENTO
echo ========================================================================
echo ------------------------------------------------------------------------
echo.
echo   [1] INSTALAR / ACTUALIZAR EN PRODUCCION  (BD limpia, admin / admin)
echo       Importa BD.sql limpio (0 platos/salas/ventas; sin datos demo).
echo.
echo   [2] INSTALAR / ACTUALIZAR EN MODO DEMO   (90 platos + 7 dias)
echo       Importa BD-con-platos.sql y siembra entorno de pruebas.
echo.
echo   [3] LIMPIAR / REINICIAR BASE DE DATOS    (delegado a clean-db.bat)
echo       Abre el menu unico de mantenimiento (operativa / total / DROP).
echo.
echo   [4] DESINSTALAR / BORRAR TODO            (conserva carpeta y JARs)
echo       Ejecuta modo --borrar-todo del instalador.
echo.
echo   [0] Cancelar y salir
echo.
echo ------------------------------------------------------------------------
set "OPC_INST="
set /p "OPC_INST=  Seleccione una opcion [1 / 2 / 3 / 4 / 0]: "
if not defined OPC_INST goto :menu_cancelar
set "OPC_INST=%OPC_INST:"=%"
if "%OPC_INST%"=="1" set "FLAG_PRODUCCION=-Produccion" & set "FORWARD_BAT_ARGS=%FORWARD_BAT_ARGS% --produccion" & goto :menu_listo
if "%OPC_INST%"=="2" set "FLAG_DEMO=1" & set "FORWARD_BAT_ARGS=%FORWARD_BAT_ARGS% --demo" & goto :menu_listo
if "%OPC_INST%"=="3" goto :delegar_clean_db
if "%OPC_INST%"=="4" set "FLAG_BORRAR_TODO=-BorrarTodo" & set "FORWARD_BAT_ARGS=%FORWARD_BAT_ARGS% --borrar-todo" & goto :menu_listo

:menu_cancelar
echo Operacion cancelada por el usuario.
popd >nul 2>&1
exit /b 0

:delegar_clean_db
if exist "%~dp0mantenimiento_avanzado\clean-db.bat" (
    call "%~dp0mantenimiento_avanzado\clean-db.bat"
    set "CLEAN_EXIT=%errorlevel%"
    popd >nul 2>&1
    exit /b %CLEAN_EXIT%
)
if exist "%~dp0clean-db.bat" (
    call "%~dp0clean-db.bat"
    set "CLEAN_EXIT=%errorlevel%"
    popd >nul 2>&1
    exit /b %CLEAN_EXIT%
)
if exist "%~dp0Restaurante_Ejecutable\mantenimiento_avanzado\clean-db.bat" (
    call "%~dp0Restaurante_Ejecutable\mantenimiento_avanzado\clean-db.bat"
    set "CLEAN_EXIT=%errorlevel%"
    popd >nul 2>&1
    exit /b %CLEAN_EXIT%
)
if exist "%~dp0Restaurante_Ejecutable\clean-db.bat" (
    call "%~dp0Restaurante_Ejecutable\clean-db.bat"
    set "CLEAN_EXIT=%errorlevel%"
    popd >nul 2>&1
    exit /b %CLEAN_EXIT%
)
echo [ERROR] No se encontro clean-db.bat junto al instalador.
pause
popd >nul 2>&1
exit /b 1

:menu_listo

:: 2. Verificar privilegios de Administrador (whoami sin depender de LanmanServer, fallback net session)
set "IS_ADMIN=0"
whoami /groups 2>nul | findstr /R /C:"S-1-16-12288" /C:"S-1-16-16384" >nul 2>&1
if %errorlevel% equ 0 set "IS_ADMIN=1"
if "%IS_ADMIN%"=="1" goto :ya_elevado
net session >nul 2>&1
if %errorlevel% equ 0 goto :ya_elevado
if "%IS_ELEVATED_CHILD%"=="1" goto :sin_elevacion
if defined PS_NO_ELEVATE goto :sin_elevacion

echo [INFO] Solicitando elevacion UAC a Administrador... >> "%BOOT_LOG%"
set "SELF_BAT=%~f0"
powershell -NoProfile -ExecutionPolicy Bypass -Command "try { $d = [Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes([Environment]::GetFolderPath('Desktop'))); if (-not $d) { $d = '-' }; $pr = [Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes([Environment]::GetFolderPath('Programs'))); if (-not $pr) { $pr = '-' }; $extra = if ($env:FORWARD_BAT_ARGS) { $env:FORWARD_BAT_ARGS } else { '' }; $q = [char]34; $arg = '/c ' + $q + $q + $env:SELF_BAT + $q + ' --elevated ' + $d + ' ' + $pr + $extra + $q; $p = Start-Process -FilePath 'cmd.exe' -ArgumentList $arg -Verb RunAs -Wait -PassThru -ErrorAction Stop; if ($null -eq $p.ExitCode) { exit 1 } else { exit $p.ExitCode } } catch [System.ComponentModel.Win32Exception] { if ($_.Exception.NativeErrorCode -eq 1223) { exit 1223 } else { exit 1 } } catch { exit 1 }"
set "UAC_EXIT=%errorlevel%"
echo [INFO] Resultado proceso elevado UAC: codigo %UAC_EXIT% >> "%BOOT_LOG%"
if "%UAC_EXIT%"=="1223" goto :uac_cancelado
popd >nul 2>&1
exit /b %UAC_EXIT%

:uac_cancelado
echo [WARN] El usuario cancelo la ventana UAC (1223); continuando con permisos del usuario actual sin re-elevar. >> "%BOOT_LOG%"
set "PS_NO_ELEVATE=-NoElevate"
set "FALLBACK_NO_ELEVATE=-NoElevate"
goto :lanzar_ps1

:sin_elevacion
echo [WARN] Ejecutando sin privilegios de Administrador. >> "%BOOT_LOG%"
set "PS_NO_ELEVATE=-NoElevate"
set "FALLBACK_NO_ELEVATE=-NoElevate"
goto :lanzar_ps1

:ya_elevado
echo [OK] Ejecutando con privilegios de Administrador confirmados. >> "%BOOT_LOG%"

:lanzar_ps1
set "WORK_DIR=%~dp0"
echo [INFO] Desbloqueando Zone.Identifier (SmartScreen)... >> "%BOOT_LOG%"
powershell -NoProfile -ExecutionPolicy Bypass -Command "Get-ChildItem -LiteralPath $env:WORK_DIR -Recurse -ErrorAction SilentlyContinue | Unblock-File -ErrorAction SilentlyContinue" >> "%BOOT_LOG%" 2>&1

if not exist "%~dp0instalador_inteligente_1clic.ps1" goto :fallback_consola

set "PS1_TARGET=%~dp0instalador_inteligente_1clic.ps1"
set "REST2026_DIAG_STARTED_FLAG=%TEMP%\rest2026_diag_%RANDOM%_%RANDOM%.flag"
if exist "%REST2026_DIAG_STARTED_FLAG%" del /f /q "%REST2026_DIAG_STARTED_FLAG%" >nul 2>&1
set "PS_ALL_FLAGS=%PS_NO_ELEVATE% %FLAG_PRODUCCION% %FLAG_ACTUALIZAR% %FLAG_BORRAR_TODO% %FLAG_FORZAR% %FLAG_HEADLESS% %FLAG_NO_AUTOLAUNCH%"
echo [INFO] Lanzando instalador_inteligente_1clic.ps1 %PS_ALL_FLAGS%... >> "%BOOT_LOG%"

if defined FLAG_HEADLESS goto :lanzar_ps1_consola
if defined FLAG_BORRAR_TODO goto :lanzar_ps1_consola

echo [INFO] Instalador grafico en ejecucion. No cierre esta ventana hasta que finalice.
powershell -NoProfile -ExecutionPolicy Bypass -STA -WindowStyle Hidden -File "%PS1_TARGET%" %PS_ALL_FLAGS% 2>> "%BOOT_LOG%"
goto :evaluar_salida_ps1

:lanzar_ps1_consola
powershell -NoProfile -ExecutionPolicy Bypass -STA -File "%PS1_TARGET%" %PS_ALL_FLAGS% 2>> "%BOOT_LOG%"

:evaluar_salida_ps1
set "PS_EXIT=%errorlevel%"
if not defined FLAG_BORRAR_TODO echo [%DATE% %TIME%] instalador_inteligente_1clic.ps1 finalizo con codigo: %PS_EXIT% >> "%BOOT_LOG%"
if not "%PS_EXIT%"=="0" goto :fallo_ps1
if exist "%REST2026_DIAG_STARTED_FLAG%" del /f /q "%REST2026_DIAG_STARTED_FLAG%" >nul 2>&1
if defined FLAG_BORRAR_TODO if exist "%BOOT_LOG%" del /f /q "%BOOT_LOG%" >nul 2>&1
popd >nul 2>&1
exit /b 0

:fallback_consola
echo [ERROR] No se encontro instalador_inteligente_1clic.ps1 junto al instalador. >> "%BOOT_LOG%"
echo [ERROR] No se encontro instalador_inteligente_1clic.ps1. Descomprima el ZIP completo y vuelva a intentar.
pause
popd >nul 2>&1
exit /b 1

:fallo_ps1
echo [ERROR] El instalador devolvio codigo de error %PS_EXIT%. Revise logs\instalador_diagnostico_completo.log y logs\instalador_errores_y_warnings.log >> "%BOOT_LOG%"
if not exist "%REST2026_DIAG_STARTED_FLAG%" goto :fallo_temprano_ps1
del /f /q "%REST2026_DIAG_STARTED_FLAG%" >nul 2>&1
popd >nul 2>&1
exit /b %PS_EXIT%

:fallo_temprano_ps1
echo.
echo [ERROR] Fallo temprano al iniciar PowerShell - codigo %PS_EXIT%.
echo Abriendo registro detallado: "%BOOT_LOG%"
start "" notepad.exe "%BOOT_LOG%"
pause
popd >nul 2>&1
exit /b %PS_EXIT%
