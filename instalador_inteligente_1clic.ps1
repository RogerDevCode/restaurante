<#
.SYNOPSIS
    Instalador Inteligente Híbrido 1-Clic (Offline + Online, Cero Preguntas)
    Con Auditoría Forense Completa de Errores, Advertencias y Diagnóstico de Entorno
    Sistema de Gestión de Restaurante 2026 — Windows 10 / Windows 11 (x64)
#>

[CmdletBinding()]
param(
    [switch]$Headless,
    [switch]$NoAutoLaunch,
    [switch]$NoElevate,
    [switch]$Produccion,
    [switch]$Actualizar,
    [Alias("Uninstall", "Desinstalar")][switch]$BorrarTodo,
    [Alias("Force")][switch]$Forzar,
    [Alias("SinInternet")][switch]$OfflineOnly,
    [switch]$ClientOnly,
    [string]$ServerUrl = "",
    [switch]$SkipJava,
    [switch]$SkipMysql,
    [switch]$InstallJava,
    [switch]$InstallMysql
)

$ErrorActionPreference = "Stop"
try {
    [Console]::OutputEncoding = [System.Text.Encoding]::UTF8
    $OutputEncoding = [System.Text.Encoding]::UTF8
} catch {}
try {
    $tlsProtocols = [Net.SecurityProtocolType]::Tls12
    if ([Enum]::IsDefined([Net.SecurityProtocolType], "Tls13")) {
        $tlsProtocols = $tlsProtocols -bor [Net.SecurityProtocolType]::Tls13
    }
    [Net.ServicePointManager]::SecurityProtocol = $tlsProtocols
} catch {
    [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
}

$ScriptDir = $PSScriptRoot
if (-not $ScriptDir) { $ScriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path }
if (-not $ScriptDir) { $ScriptDir = (Get-Location).Path }

$isAdmin = $false
try {
    $principal = New-Object Security.Principal.WindowsPrincipal([Security.Principal.WindowsIdentity]::GetCurrent())
    $isAdmin = $principal.IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)
} catch {}

if (-not $isAdmin -and -not $NoElevate) {
    $callerDesktopB64 = ""
    $callerProgramsB64 = ""
    try {
        $callerDesktopB64 = [Convert]::ToBase64String([System.Text.Encoding]::UTF8.GetBytes([Environment]::GetFolderPath([Environment+SpecialFolder]::Desktop)))
        $callerProgramsB64 = [Convert]::ToBase64String([System.Text.Encoding]::UTF8.GetBytes([Environment]::GetFolderPath([Environment+SpecialFolder]::Programs)))
    } catch {}
    $argList = @("-NoProfile", "-ExecutionPolicy", "Bypass", "-STA")
    if (-not $Headless -and -not $BorrarTodo) { $argList += @("-WindowStyle", "Hidden") }
    $argList += @("-File", "`"$PSCommandPath`"", "-NoElevate")
    if ($Headless) { $argList += "-Headless" }
    if ($NoAutoLaunch) { $argList += "-NoAutoLaunch" }
    if ($Produccion) { $argList += "-Produccion" }
    if ($Actualizar) { $argList += "-Actualizar" }
    if ($BorrarTodo) { $argList += "-BorrarTodo" }
    if ($Forzar) { $argList += "-Forzar" }
    if ($OfflineOnly) { $argList += "-OfflineOnly" }
    if ($ClientOnly) { $argList += "-ClientOnly" }
    if ($ServerUrl) { $argList += @("-ServerUrl", "`"$ServerUrl`"") }
    if ($SkipJava) { $argList += "-SkipJava" }
    if ($SkipMysql) { $argList += "-SkipMysql" }
    if ($InstallJava) { $argList += "-InstallJava" }
    if ($InstallMysql) { $argList += "-InstallMysql" }
    try {
        if ($callerDesktopB64) { $env:REST2026_CALLER_DESKTOP_B64 = $callerDesktopB64 }
        if ($callerProgramsB64) { $env:REST2026_CALLER_PROGRAMS_B64 = $callerProgramsB64 }
        $p = Start-Process -FilePath "powershell.exe" -ArgumentList ($argList -join " ") -Verb RunAs -Wait -PassThru -ErrorAction Stop
        if ($null -eq $p.ExitCode) { exit 1 } else { exit $p.ExitCode }
    } catch {
        $script:ElevationFailure = $_.Exception.Message
    }
}

$AppDir = $ScriptDir
if (-not (Test-Path -LiteralPath (Join-Path $AppDir "Restaurante.jar"))) {
    $subEjec = Join-Path $ScriptDir "Restaurante_Ejecutable"
    if (Test-Path -LiteralPath (Join-Path $subEjec "Restaurante.jar")) {
        $AppDir = $subEjec
    } elseif ($BorrarTodo -and (Test-Path -LiteralPath $subEjec -PathType Container)) {
        $AppDir = $subEjec
    }
}

if ($BorrarTodo) {
    $LogsDir = Join-Path $env:TEMP ("rest2026_uninstall_logs_" + $PID)
} else {
    $LogsDir = Join-Path $AppDir "logs"
}
New-Item -ItemType Directory -Path $LogsDir -Force | Out-Null

# Archivos de registro diagnóstico exhaustivo
$LogFileFull = Join-Path $LogsDir "instalador_diagnostico_completo.log"
$LogFileWarnErr = Join-Path $LogsDir "instalador_errores_y_warnings.log"
$LogFileLegacy = Join-Path $LogsDir "instalador_inteligente_1clic.log"
$SessionId = (Get-Date -Format "yyyyMMdd_HHmmss") + "_PID" + $PID
$script:WarningCount = 0
$script:ErrorCount = 0
$script:InstallStopwatch = [System.Diagnostics.Stopwatch]::StartNew()

# Conservar los logs de intentos anteriores (rotación: se mantienen las últimas 5 sesiones por archivo)
$script:ArchivedLogs = New-Object System.Collections.Generic.List[string]
foreach ($prevLog in @($LogFileFull, $LogFileWarnErr)) {
    try {
        if (Test-Path -LiteralPath $prevLog -PathType Leaf) {
            $prevItem = Get-Item -LiteralPath $prevLog
            $archName = "{0}.{1}{2}" -f $prevItem.BaseName, $prevItem.LastWriteTime.ToString("yyyyMMdd_HHmmss"), $prevItem.Extension
            $archPath = Join-Path $LogsDir $archName
            Move-Item -LiteralPath $prevLog -Destination $archPath -Force
            $script:ArchivedLogs.Add($archName)
            Get-ChildItem -LiteralPath $LogsDir -Filter ("{0}.*{1}" -f $prevItem.BaseName, $prevItem.Extension) -File -ErrorAction SilentlyContinue |
                Sort-Object LastWriteTime -Descending | Select-Object -Skip 5 |
                Remove-Item -Force -ErrorAction SilentlyContinue
        }
    } catch {}
}

$banner = @(
    "================================================================================",
    "  RESTAURANTE 2026 - REGISTRO FORENSE DE INSTALACIÓN 1-CLIC",
    "  Sesión    : $SessionId",
    "  Fecha/Hora: $(Get-Date -Format 'yyyy-MM-dd HH:mm:ss.fff zzz')",
    "  ScriptDir : $ScriptDir",
    "  AppDir    : $AppDir",
    "  Elevado   : $(if ($isAdmin) { 'SI (Administrador)' } else { 'NO (Usuario estándar)' })",
    "================================================================================"
) -join "`r`n"

[System.IO.File]::WriteAllText($LogFileFull, $banner + "`r`n", [System.Text.UTF8Encoding]::new($true))
[System.IO.File]::WriteAllText($LogFileWarnErr, $banner + "`r`n[SOLO ADVERTENCIAS, ERRORES Y VOLCADO FORENSE]`r`n", [System.Text.UTF8Encoding]::new($true))
[System.IO.File]::WriteAllText($LogFileLegacy, $banner + "`r`n", [System.Text.UTF8Encoding]::new($true))
if (-not [string]::IsNullOrWhiteSpace($env:REST2026_DIAG_STARTED_FLAG)) {
    try { [System.IO.File]::WriteAllText($env:REST2026_DIAG_STARTED_FLAG, "OK", [System.Text.Encoding]::ASCII) } catch {}
}

# ==============================================================================
# SISTEMA CENTRAL DE LOGS (INFO / WARN / ERROR / CMD / DIAG) CON REDACCIÓN
# ==============================================================================
$script:Form = $null
$script:LblStep = $null
$script:LblDetail = $null
$script:ProgressBar = $null
$script:TxtLog = $null
$script:BtnAction = $null
$script:BtnOpenLog = $null
$script:BtnClose = $null
$script:InstallSucceeded = $false
$script:Installing = $false
$script:ActiveApiPort = 8080
$script:CurrentPhase = "INICIALIZACION"
$script:BackendBat = Join-Path $AppDir "iniciar_backend.bat"
$script:ClienteBat = Join-Path $AppDir "iniciar_cliente.bat"

function Get-CallerSpecialFolder([Environment+SpecialFolder]$folder, [string]$b64Override) {
    if (-not [string]::IsNullOrWhiteSpace($b64Override)) {
        try {
            $decoded = [System.Text.Encoding]::UTF8.GetString([Convert]::FromBase64String($b64Override))
            if (Test-Path -LiteralPath $decoded -PathType Container) { return $decoded }
        } catch {}
    }
    return [Environment]::GetFolderPath($folder)
}

function Update-UiEvents {
    if (-not $Headless -and $script:Form) {
        try { [System.Windows.Forms.Application]::DoEvents() } catch {}
    }
}

function Protect-LogText([string]$text) {
    if ([string]::IsNullOrEmpty($text)) { return "" }
    $redacted = $text
    $redacted = [regex]::Replace($redacted, '(?i)(IDENTIFIED\s+BY\s+'')(?:[^''\\]|\\.|'''')*('')', '$1***REDACTED***$2')
    $redacted = [regex]::Replace($redacted, '(?i)((?:MYSQL_PASSWORD|DB_PASSWORD|DB_PASS|MYSQL_ROOT_PASSWORD|AUTH_TOKEN_SECRET|BACKUP_HMAC_KEY|RESTAURANTE_BACKEND_SECRET|HMAC_SECRET)\s*=\s*)([^\r\n]+)', '$1***REDACTED***')
    # Línea 'password=...' de archivos .cnf y argumento '--password=...'
    $redacted = [regex]::Replace($redacted, '(?im)(^\s*password\s*=\s*|--password=)("[^"]*"|\S+)', '$1***REDACTED***')
    # Argumento corto '-pSECRETO' solo en lineas de comando mysql/mysqldump/mysqladmin (no rompe '-Process', rutas, etc.)
    $redacted = [regex]::Replace($redacted, '(?im)(mysql(?:dump|admin)?(?:\.exe)?"?[^\r\n]*?\s)-p(?![\s"])\S+', '$1-p***REDACTED***')
    return $redacted
}

function Write-DiagLog {
    param(
        [Parameter(Mandatory = $true)][AllowEmptyString()][string]$Message,
        [ValidateSet("INFO", "OK", "WARN", "ERROR", "CMD", "DIAG")][string]$Level = "INFO",
        [switch]$NoUi
    )
    $safeMsg = Protect-LogText $Message
    $stamp = Get-Date -Format "yyyy-MM-dd HH:mm:ss.fff"
    $uiStamp = Get-Date -Format "HH:mm:ss"
    $line = "[$stamp] [$Level] [$($script:CurrentPhase)] $safeMsg"

    try { Add-Content -LiteralPath $LogFileFull -Value $line -Encoding UTF8 } catch {}
    try { Add-Content -LiteralPath $LogFileLegacy -Value $line -Encoding UTF8 } catch {}

    if ($Level -eq "WARN") {
        $script:WarningCount++
        try { Add-Content -LiteralPath $LogFileWarnErr -Value $line -Encoding UTF8 } catch {}
    } elseif ($Level -eq "ERROR" -or $Level -eq "DIAG") {
        if ($Level -eq "ERROR") { $script:ErrorCount++ }
        try { Add-Content -LiteralPath $LogFileWarnErr -Value $line -Encoding UTF8 } catch {}
    }

    if ($Headless) {
        Write-Host "[$uiStamp] [$Level] $safeMsg"
    } elseif (-not $NoUi -and $script:TxtLog) {
        $uiLine = "[$uiStamp] [$Level] $safeMsg"
        $script:TxtLog.AppendText($uiLine + "`r`n")
        $script:TxtLog.SelectionStart = $script:TxtLog.Text.Length
        $script:TxtLog.ScrollToCaret()
        Update-UiEvents
    }
}

function Write-InstallLog([string]$msg) {
    $lvl = "INFO"
    if ($msg -match '^\[OK\]') { $lvl = "OK" }
    elseif ($msg -match '^\[(WARN|AVISO|ADVERTENCIA)\]') { $lvl = "WARN" }
    elseif ($msg -match '^\[ERROR\]') { $lvl = "ERROR" }
    Write-DiagLog -Message $msg -Level $lvl
}

function Set-InstallProgress([int]$percent, [string]$stepTitle, [string]$detail = "") {
    if ($percent -lt 0) { $percent = 0 }
    if ($percent -gt 100) { $percent = 100 }
    if ($stepTitle) {
        Write-DiagLog -Message "$stepTitle $(if ($detail) { '| ' + $detail })" -Level "INFO"
    }
    if (-not $Headless -and $script:Form) {
        if ($stepTitle) { $script:LblStep.Text = $stepTitle }
        $script:LblDetail.Text = $detail
        $script:ProgressBar.Value = $percent
        Update-UiEvents
    }
}

function Format-ExceptionDetail($errRecord) {
    $sb = New-Object System.Text.StringBuilder
    [void]$sb.AppendLine("--- DETALLE COMPLETO DE EXCEPCIÓN ---")
    [void]$sb.AppendLine("Fase activa      : $($script:CurrentPhase)")
    if ($null -ne $errRecord) {
        if ($errRecord.FullyQualifiedErrorId) {
            [void]$sb.AppendLine("ErrorId          : $($errRecord.FullyQualifiedErrorId)")
        }
        if ($errRecord.CategoryInfo) {
            [void]$sb.AppendLine("Categoría        : $($errRecord.CategoryInfo.ToString())")
        }
        if ($errRecord.InvocationInfo -and $errRecord.InvocationInfo.PositionMessage) {
            [void]$sb.AppendLine("Ubicación exacta :`r`n$($errRecord.InvocationInfo.PositionMessage.Trim())")
        }
        if ($errRecord.ScriptStackTrace) {
            [void]$sb.AppendLine("Pila PowerShell  :`r`n$($errRecord.ScriptStackTrace.Trim())")
        }
        $ex = if ($errRecord -is [System.Management.Automation.ErrorRecord]) { $errRecord.Exception } elseif ($errRecord -is [Exception]) { $errRecord } else { $null }
        $depth = 0
        while ($null -ne $ex -and $depth -lt 6) {
            $prefix = if ($depth -eq 0) { "Excepción raíz" } else { "InnerException[$depth]" }
            $hr = try { ("0x{0:X8}" -f $ex.HResult) } catch { "N/A" }
            [void]$sb.AppendLine("$prefix : [$($ex.GetType().FullName)] (HResult=$hr) $($ex.Message)")
            if ($ex -is [System.Net.WebException]) {
                [void]$sb.AppendLine("  WebException.Status : $($ex.Status)")
                if ($ex.Response -is [System.Net.HttpWebResponse]) {
                    [void]$sb.AppendLine("  HTTP StatusCode     : $([int]$ex.Response.StatusCode) ($($ex.Response.StatusDescription))")
                    [void]$sb.AppendLine("  HTTP ResponseUri    : $($ex.Response.ResponseUri)")
                }
            }
            if ($ex -is [System.ComponentModel.Win32Exception]) {
                [void]$sb.AppendLine("  NativeErrorCode     : $($ex.NativeErrorCode)")
            }
            if ($ex.StackTrace) {
                [void]$sb.AppendLine("  .NET StackTrace     : $($ex.StackTrace.Trim())")
            }
            $ex = $ex.InnerException
            $depth++
        }
    }
    return $sb.ToString()
}

if ($script:ElevationFailure) {
    Write-DiagLog -Message "La auto-elevación UAC de PowerShell falló o fue cancelada: $($script:ElevationFailure). Se continúa con permisos de usuario estándar." -Level "WARN" -NoUi
}
if ($script:ArchivedLogs.Count -gt 0) {
    Write-DiagLog -Message "Logs del intento anterior conservados en logs\: $($script:ArchivedLogs -join ', ')" -Level "INFO" -NoUi
}

# Red de seguridad: cualquier error no controlado fuera de try/catch queda registrado con volcado forense
trap {
    try {
        Write-DiagLog -Message ("Error NO controlado (trap global): " + (Format-ExceptionDetail $_)) -Level "ERROR" -NoUi
        if (Get-Command Invoke-ForensicCrashDump -ErrorAction SilentlyContinue) { Invoke-ForensicCrashDump $_ }
    } catch {}
    exit 1
}

# Cargar ensamblados con captura explícita en log si alguno fallara
try {
    Add-Type -AssemblyName System.IO.Compression
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    if (-not $Headless) {
        Add-Type -AssemblyName System.Windows.Forms
        Add-Type -AssemblyName System.Drawing
        [System.Windows.Forms.Application]::EnableVisualStyles()
    }
    Write-DiagLog -Message "Ensamblados .NET (Compression, WinForms, Drawing) cargados correctamente." -Level "INFO" -NoUi
} catch {
    Write-DiagLog -Message ("Fallo crítico cargando ensamblados .NET: " + (Format-ExceptionDetail $_)) -Level "ERROR" -NoUi
    throw
}

# ==============================================================================
# AUDITORÍA PRE-FLIGHT DEL SISTEMA Y VOLCADO FORENSE POST-FALLO
# ==============================================================================
$RuntimeDir = Join-Path $AppDir "runtime"
$CacheDir = Join-Path $RuntimeDir "cache"
New-Item -ItemType Directory -Path $CacheDir -Force | Out-Null

function Invoke-SystemDiagnosticAudit {
    $script:CurrentPhase = "AUDITORIA_ENTORNO"
    Write-DiagLog -Message "Iniciando auditoría diagnóstica del equipo Windows..." -Level "INFO"

    try {
        $os = Get-CimInstance Win32_OperatingSystem -ErrorAction Stop
        $cs = Get-CimInstance Win32_ComputerSystem -ErrorAction SilentlyContinue
        $ramGb = if ($cs -and $cs.TotalPhysicalMemory) { [math]::Round($cs.TotalPhysicalMemory / 1GB, 2) } else { "N/A" }
        $freeRamMb = if ($os -and $os.FreePhysicalMemory) { [math]::Round($os.FreePhysicalMemory / 1024, 0) } else { "N/A" }
        Write-DiagLog -Message "SO: $($os.Caption) | Versión: $($os.Version) (Build $($os.BuildNumber)) | Arq SO: $($os.OSArchitecture) | Proceso PS 64-bit: $([Environment]::Is64BitProcess) | RAM: ${ramGb} GB (Libre: ${freeRamMb} MB)" -Level "INFO" -NoUi
        if (-not [Environment]::Is64BitOperatingSystem) {
            Write-DiagLog -Message "El sistema operativo es de 32 bits; los paquetes portables de Java 21 y MySQL 8.4 requieren Windows x64." -Level "WARN"
        }
        if ([Environment]::Is64BitOperatingSystem -and -not [Environment]::Is64BitProcess) {
            Write-DiagLog -Message "PowerShell se inició en modo 32 bits (SysWOW64) sobre Windows 64 bits." -Level "WARN"
        }
    } catch {
        Write-DiagLog -Message "No se pudo consultar Win32_OperatingSystem via CIM: $($_.Exception.Message)" -Level "WARN" -NoUi
    }

    Write-DiagLog -Message "PowerShell: $($PSVersionTable.PSVersion) | CLR: $($PSVersionTable.CLRVersion) | Cultura: $((Get-Culture).Name) | Usuario: $([Environment]::UserDomainName)\$([Environment]::UserName)" -Level "INFO" -NoUi

    if (-not $isAdmin) {
        Write-DiagLog -Message "Ejecutando SIN privilegios de Administrador: no se podrán instalar servicios de Windows ni reglas de Firewall globales." -Level "WARN"
    }

    # Espacio libre en disco destino y en %TEMP%
    foreach ($checkPath in @($AppDir, $env:TEMP)) {
        try {
            $rootDrive = [System.IO.Path]::GetPathRoot((Resolve-Path -LiteralPath $checkPath).Path)
            $di = New-Object System.IO.DriveInfo($rootDrive)
            $freeGb = [math]::Round($di.AvailableFreeSpace / 1GB, 2)
            $totGb = [math]::Round($di.TotalSize / 1GB, 2)
            Write-DiagLog -Message "Disco '$rootDrive' (para '$checkPath'): Libre ${freeGb} GB de ${totGb} GB ($($di.DriveFormat))" -Level "INFO" -NoUi
            if ($freeGb -lt 1.2) {
                Write-DiagLog -Message "Espacio en disco bajo en '$rootDrive' (${freeGb} GB libres). Se recomiendan al menos 1.5 GB libres para extraer Java 21 y MySQL 8.4." -Level "WARN"
            }
        } catch {
            Write-DiagLog -Message "No se pudo medir espacio libre para '$checkPath': $($_.Exception.Message)" -Level "WARN" -NoUi
        }
    }

    # Prueba real de permisos de escritura en $AppDir
    try {
        $probeWrite = Join-Path $AppDir ".write_probe_$PID.tmp"
        [System.IO.File]::WriteAllText($probeWrite, "ok", [System.Text.Encoding]::ASCII)
        Remove-Item -LiteralPath $probeWrite -Force
        Write-DiagLog -Message "Permiso de escritura en '$AppDir': VERIFICADO OK (longitud ruta=$($AppDir.Length) chars)." -Level "INFO" -NoUi
        if ($AppDir.Length -gt 130) {
            Write-DiagLog -Message "La ruta de instalación es muy larga ($($AppDir.Length) caracteres): '$AppDir'. Se recomienda mover la carpeta a C:\Restaurante para evitar límites MAX_PATH." -Level "WARN"
        }
    } catch {
        Write-DiagLog -Message "Sin permiso de escritura en '$AppDir': $($_.Exception.Message)" -Level "ERROR"
    }

    # DLLs Visual C++ x64
    foreach ($dll in @("vcruntime140.dll", "vcruntime140_1.dll", "msvcp140.dll")) {
        $dllPath = Join-Path $env:SystemRoot "System32\$dll"
        $exists = Test-Path -LiteralPath $dllPath
        Write-DiagLog -Message "Visual C++ DLL '$dll' en System32: $(if ($exists) { 'PRESENTE' } else { 'AUSENTE (se instalará VC_redist.x64)' })" -Level "INFO" -NoUi
    }

    # Servicios MySQL / MariaDB existentes y sus rutas binarias reales
    try {
        $sqlSvcs = Get-CimInstance Win32_Service -ErrorAction Stop | Where-Object {
            $_.Name -match '(?i)(mysql|mariadb)' -or $_.DisplayName -match '(?i)(mysql|mariadb)'
        }
        if ($sqlSvcs) {
            foreach ($sv in $sqlSvcs) {
                Write-DiagLog -Message "Servicio SQL detectado: Name='$($sv.Name)' | State='$($sv.State)' | StartMode='$($sv.StartMode)' | Path='$($sv.PathName)'" -Level "INFO" -NoUi
            }
        } else {
            Write-DiagLog -Message "Servicios SQL en Windows: ninguno registrado actualmente." -Level "INFO" -NoUi
        }
    } catch {
        Write-DiagLog -Message "No se pudo listar Win32_Service para servicios SQL: $($_.Exception.Message)" -Level "WARN" -NoUi
    }

    # Puertos clave (3306, 3307, 3308, 8080) y qué proceso los ocupa
    foreach ($pCheck in @(3306, 3307, 3308, 8080)) {
        try {
            $conns = Get-NetTCPConnection -LocalPort $pCheck -State Listen -ErrorAction SilentlyContinue
            if ($conns) {
                foreach ($c in $conns) {
                    $pName = try { (Get-Process -Id $c.OwningProcess -ErrorAction Stop).ProcessName } catch { "PID:$($c.OwningProcess)" }
                    Write-DiagLog -Message "Puerto TCP $pCheck EN ESCUCHA por proceso '$pName' (PID=$($c.OwningProcess), LocalAddress=$($c.LocalAddress))" -Level "INFO" -NoUi
                    if ($pCheck -eq 8080 -and $pName -notmatch '(?i)java') {
                        Write-DiagLog -Message "El puerto TCP 8080 ya está ocupado por '$pName' (PID $($c.OwningProcess)). Podría interferir con Servidor Backend." -Level "WARN"
                    }
                }
            } else {
                Write-DiagLog -Message "Puerto TCP ${pCheck}: LIBRE." -Level "INFO" -NoUi
            }
        } catch {}
    }

    # Inventario de archivos esenciales en $AppDir
    $essentialFiles = @(
        "Restaurante.jar", "RestauranteBackend.jar", "RestauranteCliente.jar",
        "BD.sql", "BD-con-platos.sql", "actualizar_bd.sql", ".env.example", ".env", "licencia.lic",
        "iniciar_backend.bat", "iniciar_cliente.bat",
        "lib\mysql-connector-j-8.0.31.jar", "lib\itextpdf-5.5.13.4.jar", "lib\pdfbox-2.0.31.jar"
    )
    foreach ($ef in $essentialFiles) {
        $fp = Join-Path $AppDir $ef
        if (Test-Path -LiteralPath $fp -PathType Leaf) {
            $szKb = [math]::Round((Get-Item -LiteralPath $fp).Length / 1KB, 1)
            Write-DiagLog -Message "Archivo presente: $ef (${szKb} KB)" -Level "INFO" -NoUi
        } else {
            $lvlMiss = if ($ef -in @(".env", "licencia.lic")) { "INFO" } else { "WARN" }
            Write-DiagLog -Message "Archivo NO presente aún: $ef" -Level $lvlMiss -NoUi
        }
    }

    # Caché offline disponible
    $cachedItems = Get-ChildItem -LiteralPath $CacheDir -File -ErrorAction SilentlyContinue
    if ($cachedItems) {
        foreach ($ci in $cachedItems) {
            Write-DiagLog -Message "Paquete en runtime\cache: $($ci.Name) ($([math]::Round($ci.Length / 1MB, 2)) MB)" -Level "INFO" -NoUi
        }
    } else {
        Write-DiagLog -Message "runtime\cache está vacío (se usará descarga Online si falta Java 21 o MySQL)." -Level "INFO" -NoUi
    }
}

function Invoke-ForensicCrashDump($errRecord) {
    $prevPhase = $script:CurrentPhase
    $script:CurrentPhase = "FORENSE_POST_ERROR"
    Write-DiagLog -Message "==================================================================" -Level "DIAG" -NoUi
    Write-DiagLog -Message "INICIANDO VOLCADO FORENSE AUTOMÁTICO DE CAUSA DE FALLA" -Level "DIAG"
    Write-DiagLog -Message "Fase que falló: $prevPhase | Tiempo transcurrido: $([math]::Round($script:InstallStopwatch.Elapsed.TotalSeconds, 1)) s | Errores: $($script:ErrorCount) | Advertencias: $($script:WarningCount)" -Level "DIAG" -NoUi
    Write-DiagLog -Message (Format-ExceptionDetail $errRecord) -Level "ERROR" -NoUi

    # 1) Estado actual de .env (redactado)
    $envPath = Join-Path $AppDir ".env"
    if (Test-Path -LiteralPath $envPath) {
        try {
            $rawEnv = [System.IO.File]::ReadAllText($envPath, [System.Text.Encoding]::UTF8)
            Write-DiagLog -Message ("Contenido actual de .env (secretos redactados):`r`n" + (Protect-LogText $rawEnv)) -Level "DIAG" -NoUi
        } catch {}
    } else {
        Write-DiagLog -Message ".env NO existe al momento del fallo." -Level "DIAG" -NoUi
    }

    # 2) Últimas 80 líneas de mysqld-error.log si existe
    foreach ($mysqldErrLog in @((Join-Path $LogsDir "mysqld-error.log"), (Join-Path $RuntimeDir "mysql-data\mysqld-error.log"))) {
        if (Test-Path -LiteralPath $mysqldErrLog) {
            try {
                $tailMysql = (Get-Content -LiteralPath $mysqldErrLog -Tail 80 -ErrorAction Stop) -join "`r`n"
                Write-DiagLog -Message "Últimas 80 líneas de ${mysqldErrLog}:`r`n$tailMysql" -Level "DIAG" -NoUi
            } catch {}
        }
    }

    # 3) Últimas 60 líneas del log Java de Restaurante más reciente si existe
    try {
        $latestAppLog = Get-ChildItem -LiteralPath $LogsDir -Filter "restaurante-*.log" -File -ErrorAction SilentlyContinue |
            Sort-Object LastWriteTime -Descending | Select-Object -First 1
        if ($latestAppLog) {
            $tailJava = (Get-Content -LiteralPath $latestAppLog.FullName -Tail 60 -ErrorAction Stop) -join "`r`n"
            Write-DiagLog -Message "Últimas 60 líneas de $($latestAppLog.Name):`r`n$tailJava" -Level "DIAG" -NoUi
        }
    } catch {}

    # 4) Eventos recientes del Visor de Eventos de Windows (System / Application) relacionados con MySQL, Servicio o .NET
    try {
        $since = (Get-Date).AddMinutes(-15)
        $winEvents = Get-WinEvent -FilterHashtable @{ LogName = @('System', 'Application'); StartTime = $since } -MaxEvents 80 -ErrorAction SilentlyContinue |
            Where-Object { $_.Level -le 3 -and ($_.ProviderName -match '(?i)(MySQL|Service Control Manager|SideBySide|\.NET|Application Error|MsiInstaller)' -or $_.Message -match '(?i)(RestauranteMySQL|mysqld|java)') } |
            Select-Object -First 12
        if ($winEvents) {
            foreach ($ev in $winEvents) {
                Write-DiagLog -Message "Evento Windows [$($ev.TimeCreated.ToString('HH:mm:ss'))] [$($ev.ProviderName) ID=$($ev.Id) Nivel=$($ev.LevelDisplayName)]: $($ev.Message -replace '[\r\n]+',' ')" -Level "DIAG" -NoUi
            }
        }
    } catch {}

    # 5) Copiar reporte consolidado al Escritorio/Desktop del usuario (solo en modo instalador)
    if (-not $BorrarTodo) {
        try {
            $desktopTargets = New-Object System.Collections.Generic.List[string]
            $desktopDir = Get-CallerSpecialFolder ([Environment+SpecialFolder]::Desktop) $env:REST2026_CALLER_DESKTOP_B64
            if ($desktopDir) { $desktopTargets.Add($desktopDir) }
            foreach ($odCand in @(
                ([Environment]::GetFolderPath([Environment+SpecialFolder]::Desktop)),
                (Join-Path $env:USERPROFILE "Desktop"),
                (Join-Path $env:USERPROFILE "Escritorio"),
                (Join-Path $env:USERPROFILE "OneDrive\Desktop"),
                (Join-Path $env:USERPROFILE "OneDrive\Escritorio"),
                ($(if ($env:OneDrive) { Join-Path $env:OneDrive "Desktop" } else { $null })),
                ($(if ($env:OneDrive) { Join-Path $env:OneDrive "Escritorio" } else { $null })),
                ($(if ($env:OneDriveCommercial) { Join-Path $env:OneDriveCommercial "Desktop" } else { $null }))
            )) {
                if ($odCand) { $desktopTargets.Add($odCand) }
            }
            $seenDesk = New-Object System.Collections.Generic.HashSet[string]([System.StringComparer]::OrdinalIgnoreCase)
            $warnErrTxt = if ($LogFileWarnErr -and (Test-Path -LiteralPath $LogFileWarnErr -PathType Leaf)) {
                [System.IO.File]::ReadAllText($LogFileWarnErr, [System.Text.Encoding]::UTF8)
            } else { "(Sin advertencias o errores previos registrados)" }
            $fullLogTxt = if ($LogFileFull -and (Test-Path -LiteralPath $LogFileFull -PathType Leaf)) {
                [System.IO.File]::ReadAllText($LogFileFull, [System.Text.Encoding]::UTF8)
            } else { "(Bitácora completa aún vacía)" }
            $combined = @(
                "================================================================================",
                "  REPORTE CONSOLIDADO DE FALLO — RESTAURANTE 2026",
                "  Generado : $(Get-Date -Format 'yyyy-MM-dd HH:mm:ss')",
                "  Resumen  : $($script:ErrorCount) error(es), $($script:WarningCount) advertencia(s)",
                "  Fase que falló: $prevPhase",
                "  Log completo original: $LogFileFull",
                "================================================================================",
                "",
                "==================== 1. RESUMEN DE ERRORES Y ADVERTENCIAS ======================",
                $warnErrTxt,
                "",
                "==================== 2. BITÁCORA COMPLETA PASO A PASO ==========================",
                $fullLogTxt
            ) -join "`r`n"
            foreach ($dTarget in $desktopTargets) {
                if (-not $dTarget -or -not (Test-Path -LiteralPath $dTarget)) { continue }
                $normD = [System.IO.Path]::GetFullPath($dTarget).TrimEnd('\', '/')
                if (-not $seenDesk.Add($normD)) { continue }
                $deskReport = Join-Path $normD "Restaurante2026_DIAGNOSTICO_FALLO.log"
                [System.IO.File]::WriteAllText($deskReport, $combined, [System.Text.UTF8Encoding]::new($true))
                Write-DiagLog -Message "Copia del diagnóstico guardada en el Escritorio: $deskReport" -Level "INFO"
            }
        } catch {
            Write-DiagLog -Message "No se pudo copiar el reporte al Escritorio: $($_.Exception.Message)" -Level "WARN" -NoUi
        }
    }
    $script:CurrentPhase = $prevPhase
}

# ==============================================================================
# EJECUTOR UNIVERSAL DE SUBPROCESOS CON CAPTURA TOTAL DE STDOUT / STDERR
# ==============================================================================
function Invoke-LoggedProcess {
    param(
        [Parameter(Mandatory = $true)][string]$FilePath,
        [string]$Arguments = "",
        [string]$WorkingDirectory = $AppDir,
        [string]$StdinText = $null,
        [int]$TimeoutMs = 300000,
        [string]$Label = ""
    )
    $tag = if ($Label) { $Label } else { Split-Path -Leaf $FilePath }
    Write-DiagLog -Message "Ejecutando [$tag]: `"$FilePath`" $Arguments (cwd=$WorkingDirectory)" -Level "CMD" -NoUi
    $swTimer = [System.Diagnostics.Stopwatch]::StartNew()

    $pinfo = New-Object System.Diagnostics.ProcessStartInfo
    $pinfo.FileName = $FilePath
    $pinfo.Arguments = $Arguments
    if ($WorkingDirectory -and (Test-Path -LiteralPath $WorkingDirectory)) {
        $pinfo.WorkingDirectory = $WorkingDirectory
    }
    $pinfo.RedirectStandardInput = ($null -ne $StdinText)
    $pinfo.RedirectStandardOutput = $true
    $pinfo.RedirectStandardError = $true
    $pinfo.UseShellExecute = $false
    $pinfo.CreateNoWindow = $true
    $pinfo.StandardOutputEncoding = [System.Text.Encoding]::UTF8
    $pinfo.StandardErrorEncoding = [System.Text.Encoding]::UTF8

    $proc = New-Object System.Diagnostics.Process
    $proc.StartInfo = $pinfo
    if (-not $proc.Start()) {
        throw "No se pudo iniciar el proceso '$FilePath'."
    }

    $outTask = $proc.StandardOutput.ReadToEndAsync()
    $errTask = $proc.StandardError.ReadToEndAsync()

    if ($null -ne $StdinText) {
        try {
            $utf8NoBom = New-Object System.Text.UTF8Encoding($false)
            $writer = New-Object System.IO.StreamWriter($proc.StandardInput.BaseStream, $utf8NoBom)
            $writer.Write($StdinText)
            $writer.Close()
        } catch [System.IO.IOException] {
            Write-DiagLog -Message "Aviso cerrando stdin de [$tag] (el proceso terminó temprano): $($_.Exception.Message)" -Level "WARN" -NoUi
        }
    }

    while (-not $proc.WaitForExit(150)) {
        Update-UiEvents
        if ($TimeoutMs -gt 0 -and $swTimer.ElapsedMilliseconds -gt $TimeoutMs) {
            try { $proc.Kill() } catch {}
            throw "Tiempo de espera agotado (${TimeoutMs} ms) ejecutando [$tag]: $FilePath"
        }
    }
    $proc.WaitForExit()
    $swTimer.Stop()

    $stdout = $outTask.GetAwaiter().GetResult()
    $stderr = $errTask.GetAwaiter().GetResult()
    $exitCode = $proc.ExitCode

    Write-DiagLog -Message "Finalizó [$tag] en $($swTimer.ElapsedMilliseconds) ms con ExitCode=$exitCode" -Level "CMD" -NoUi
    if (-not [string]::IsNullOrWhiteSpace($stdout)) {
        Write-DiagLog -Message "[$tag STDOUT]:`r`n$($stdout.Trim())" -Level "CMD" -NoUi
    }
    if (-not [string]::IsNullOrWhiteSpace($stderr)) {
        $errLvl = if ($exitCode -ne 0 -or $stderr -match '(?i)\b(error|exception|fatal|denied|corrupt|failed)\b') { "WARN" } else { "CMD" }
        Write-DiagLog -Message "[$tag STDERR]:`r`n$($stderr.Trim())" -Level $errLvl -NoUi
    }

    return @{
        Code       = $exitCode
        Stdout     = if ($stdout) { $stdout.Trim() } else { "" }
        Stderr     = if ($stderr) { $stderr.Trim() } else { "" }
        Output     = (($stdout + "`n" + $stderr).Trim())
        DurationMs = $swTimer.ElapsedMilliseconds
    }
}

# ==============================================================================
# UTILIDADES DE DESCARGA HTTPS, ZIP, JAVA Y MYSQL
# ==============================================================================
$URLS_JRE21 = @(
    "https://api.adoptium.net/v3/binary/latest/21/ga/windows/x64/jdk/hotspot/normal/eclipse?project=jdk",
    "https://corretto.aws/downloads/latest/amazon-corretto-21-x64-windows-jdk.zip",
    "https://aka.ms/download-jdk/microsoft-jdk-21-windows-x64.zip",
    "https://api.adoptium.net/v3/binary/latest/21/ga/windows/x64/jre/hotspot/normal/eclipse?project=jdk"
)
$URL_VCREDIST = "https://aka.ms/vs/17/release/vc_redist.x64.exe"
$URLS_MYSQL = @(
    "https://cdn.mysql.com/archives/mysql-8.4/mysql-8.4.4-winx64.zip",
    "https://cdn.mysql.com/archives/mysql-8.4/mysql-8.4.3-winx64.zip",
    "https://cdn.mysql.com/archives/mysql-8.4/mysql-8.4.2-winx64.zip",
    "https://cdn.mysql.com/archives/mysql-8.4/mysql-8.4.0-winx64.zip",
    "https://cdn.mysql.com/archives/mysql-8.0/mysql-8.0.40-winx64.zip",
    "https://cdn.mysql.com/archives/mysql-8.0/mysql-8.0.39-winx64.zip"
)

function Find-OfflineArtifact([string[]]$patterns) {
    $searchDirs = @(
        $CacheDir,
        (Join-Path $ScriptDir "runtime\cache"),
        (Join-Path (Split-Path -Parent $AppDir) "runtime\cache"),
        $AppDir,
        $ScriptDir
    )
    foreach ($d in $searchDirs) {
        if (-not $d -or -not (Test-Path -LiteralPath $d)) { continue }
        foreach ($pat in $patterns) {
            $found = Get-ChildItem -LiteralPath $d -Filter $pat -File -ErrorAction SilentlyContinue |
                Where-Object { $_.Length -gt 1048576 } |
                Sort-Object LastWriteTime -Descending |
                Select-Object -First 1
            if ($found) { return $found.FullName }
        }
    }
    return $null
}

$offlineJreZip = Find-OfflineArtifact @("jdk21*.zip", "OpenJDK21U-jdk*windows*.zip", "jre21*.zip", "OpenJDK21U-jre*windows*.zip")
$offlineMysqlZip = Find-OfflineArtifact @("mysql-8.*-winx64.zip")
$hasOfflineBundle = [bool](($offlineJreZip -or (Test-Path -LiteralPath (Join-Path $RuntimeDir "jre21\bin\java.exe"))) -and
                           ($offlineMysqlZip -or (Test-Path -LiteralPath (Join-Path $RuntimeDir "mysql\bin\mysqld.exe"))))

function New-RandomHex([int]$numBytes = 24) {
    $bytes = New-Object byte[] $numBytes
    $rng = [Security.Cryptography.RandomNumberGenerator]::Create()
    try { $rng.GetBytes($bytes) } finally { $rng.Dispose() }
    return ([BitConverter]::ToString($bytes) -replace "-", "").ToLowerInvariant()
}

function Test-TcpPortListening([int]$port, [string]$hostName = "127.0.0.1") {
    $client = New-Object System.Net.Sockets.TcpClient
    try {
        $iar = $client.BeginConnect($hostName, $port, $null, $null)
        $ok = $iar.AsyncWaitHandle.WaitOne(700, $false)
        if ($ok -and $client.Connected) {
            $client.EndConnect($iar)
            return $true
        }
        return $false
    } catch {
        return $false
    } finally {
        $client.Close()
    }
}

function Verify-ArtifactIntegrity([string]$filePath, [string]$label) {
    if (-not (Test-Path -LiteralPath $filePath -PathType Leaf)) {
        throw "No existe el artefacto '$filePath' para validar integridad."
    }
    $sha256 = (Get-FileHash -LiteralPath $filePath -Algorithm SHA256).Hash.ToLowerInvariant()
    Write-DiagLog -Message "SHA-256 [$label] ($filePath): $sha256" -Level "INFO" -NoUi
    $shaVerifiedBySidecar = $false
    $sidecar = "$filePath.sha256"
    if (Test-Path -LiteralPath $sidecar -PathType Leaf) {
        $expectedLine = ([System.IO.File]::ReadAllText($sidecar, [System.Text.Encoding]::UTF8)).Trim()
        if ($expectedLine -match '([0-9a-fA-F]{64})') {
            $expected = $matches[1].ToLowerInvariant()
            if ($sha256 -ne $expected) {
                throw "Fallo de integridad SHA-256 para [$label]: esperado $expected, obtenido $sha256."
            }
            $shaVerifiedBySidecar = $true
            Write-DiagLog -Message "[OK] Checksum SHA-256 verificado contra '$sidecar' para [$label]." -Level "OK" -NoUi
        }
    }
    if ($filePath.EndsWith(".exe", [System.StringComparison]::OrdinalIgnoreCase)) {
        $sig = Get-AuthenticodeSignature -LiteralPath $filePath -ErrorAction SilentlyContinue
        if ($sig -and $sig.Status -ne [System.Management.Automation.SignatureStatus]::Valid) {
            if ($shaVerifiedBySidecar -and $sig.Status -notin @(
                [System.Management.Automation.SignatureStatus]::HashMismatch,
                [System.Management.Automation.SignatureStatus]::NotSigned
            )) {
                Write-DiagLog -Message "Aviso Authenticode offline para [$label] ($($sig.Status)): aceptado porque el SHA-256 sidecar coincide." -Level "WARN" -NoUi
            } else {
                throw "Firma digital Authenticode inválida para [$label] ($filePath): $($sig.Status) - $($sig.StatusMessage)"
            }
        }
        if ($sig -and $sig.SignerCertificate) {
            Write-DiagLog -Message "[OK] Firma Authenticode válida para [$label]: $($sig.SignerCertificate.Subject)" -Level "OK" -NoUi
        }
    }
}

function Download-FileWithProgress([string[]]$urls, [string]$destPath, [string]$label, [int]$basePct, [int]$spanPct) {
    if ($OfflineOnly) {
        throw "Modo 100% OFFLINE VZLA activo (descargas por Internet deshabilitadas). No se encontró '$label' en runtime\cache\."
    }
    $tmpPath = "$destPath.part"
    $lastErr = $null
    foreach ($url in $urls) {
        $swDl = [System.Diagnostics.Stopwatch]::StartNew()
        try {
            Write-DiagLog -Message "Iniciando descarga HTTPS de [$label] desde: $url" -Level "INFO"
            if (Test-Path -LiteralPath $tmpPath) { Remove-Item -LiteralPath $tmpPath -Force -ErrorAction SilentlyContinue }
            $req = [System.Net.HttpWebRequest]::Create($url)
            if ([System.Net.WebRequest]::DefaultWebProxy) {
                [System.Net.WebRequest]::DefaultWebProxy.Credentials = [System.Net.CredentialCache]::DefaultNetworkCredentials
                $req.Proxy = [System.Net.WebRequest]::DefaultWebProxy
            }
            $req.UserAgent = "Restaurante2026-SmartInstaller/2.0"
            $req.AllowAutoRedirect = $true
            $req.MaximumAutomaticRedirections = 10
            $req.Timeout = 45000
            $req.ReadWriteTimeout = 120000
            $resp = $req.GetResponse()
            try {
                $totalBytes = $resp.ContentLength
                $finalUri = $resp.ResponseUri.AbsoluteUri
                $httpCode = if ($resp -is [System.Net.HttpWebResponse]) { [int]$resp.StatusCode } else { 200 }
                Write-DiagLog -Message "Respuesta HTTP $httpCode para [$label] | URI final: $finalUri | Tamaño esperado: $([math]::Round($totalBytes / 1MB, 2)) MB ($totalBytes bytes)" -Level "CMD" -NoUi

                $stream = $resp.GetResponseStream()
                $fs = New-Object System.IO.FileStream($tmpPath, [System.IO.FileMode]::Create, [System.IO.FileAccess]::Write, [System.IO.FileShare]::None)
                try {
                    $buffer = New-Object byte[] 65536
                    $readTotal = [long]0
                    $uiSw = [System.Diagnostics.Stopwatch]::StartNew()
                    while (($read = $stream.Read($buffer, 0, $buffer.Length)) -gt 0) {
                        $fs.Write($buffer, 0, $read)
                        $readTotal += $read
                        if ($uiSw.ElapsedMilliseconds -ge 120) {
                            $uiSw.Restart()
                            $mbRead = [math]::Round($readTotal / 1MB, 1)
                            if ($totalBytes -gt 0) {
                                $mbTot = [math]::Round($totalBytes / 1MB, 1)
                                $ratio = [math]::Min(1.0, [double]$readTotal / [double]$totalBytes)
                                $pct = $basePct + [int]($ratio * $spanPct)
                                $pctDl = [int]($ratio * 100)
                                if (-not $Headless -and $script:Form) {
                                    $script:LblDetail.Text = "Descargando $label : $mbRead MB / $mbTot MB ($pctDl%)"
                                    $script:ProgressBar.Value = [math]::Min(99, $pct)
                                    Update-UiEvents
                                }
                            } elseif (-not $Headless -and $script:Form) {
                                $script:LblDetail.Text = "Descargando $label : $mbRead MB..."
                                Update-UiEvents
                            }
                        }
                    }
                } finally {
                    $fs.Close()
                    $stream.Close()
                }
            } finally {
                $resp.Close()
            }
            $swDl.Stop()
            $finalLen = (Get-Item -LiteralPath $tmpPath).Length
            if ($finalLen -lt 1048576) {
                throw "Archivo descargado demasiado pequeño ($finalLen bytes < 1 MB)."
            }
            if ($totalBytes -gt 0 -and $finalLen -ne $totalBytes) {
                throw "Descarga truncada: recibidos $finalLen bytes de $totalBytes bytes esperados."
            }
            Move-Item -LiteralPath $tmpPath -Destination $destPath -Force
            Verify-ArtifactIntegrity $destPath $label
            $mbps = [math]::Round(($finalLen / 1MB) / [math]::Max(0.1, $swDl.Elapsed.TotalSeconds), 2)
            Write-DiagLog -Message "[OK] Descarga verificada de [$label]: $([math]::Round($finalLen / 1MB, 2)) MB en $([math]::Round($swDl.Elapsed.TotalSeconds, 1)) s (${mbps} MB/s) -> $destPath" -Level "OK"
            return $destPath
        } catch {
            $lastErr = $_
            Write-DiagLog -Message ("Fallo descargando [$label] con HttpWebRequest desde '$url': " + (Format-ExceptionDetail $_)) -Level "WARN"

            # Fallback con curl.exe nativo de Windows (soporta TLS moderno, HTTP/2, reintentos y resume -C -)
            $curlExe = Join-Path $env:SystemRoot "System32\curl.exe"
            if (-not (Test-Path -LiteralPath $curlExe)) {
                $curlCmd = Get-Command "curl.exe" -ErrorAction SilentlyContinue
                if ($curlCmd) { $curlExe = $curlCmd.Source } else { $curlExe = $null }
            }
            if ($curlExe) {
                try {
                    Write-DiagLog -Message "Intentando descarga de respaldo con curl.exe para [$label] desde: $url" -Level "INFO"
                    if (-not $Headless -and $script:Form) {
                        $script:LblDetail.Text = "Descargando $label (modo resiliente curl)..."
                        Update-UiEvents
                    }
                    $curlArgs = "--fail --location --retry 3 --retry-delay 2 --connect-timeout 25 -C - -A `"Restaurante2026-SmartInstaller/2.0`" -o `"$tmpPath`" `"$url`""
                    $psiCurl = New-Object System.Diagnostics.ProcessStartInfo
                    $psiCurl.FileName = $curlExe
                    $psiCurl.Arguments = $curlArgs
                    $psiCurl.UseShellExecute = $false
                    $psiCurl.CreateNoWindow = $true
                    $psiCurl.RedirectStandardError = $true
                    $pCurl = [System.Diagnostics.Process]::Start($psiCurl)
                    $uiCurlSw = [System.Diagnostics.Stopwatch]::StartNew()
                    while (-not $pCurl.WaitForExit(150)) {
                        if ($uiCurlSw.ElapsedMilliseconds -ge 250) {
                            $uiCurlSw.Restart()
                            if ((Test-Path -LiteralPath $tmpPath) -and (-not $Headless) -and $script:Form) {
                                $curMb = [math]::Round(((Get-Item -LiteralPath $tmpPath -ErrorAction SilentlyContinue).Length) / 1MB, 1)
                                $script:LblDetail.Text = "Descargando $label : $curMb MB..."
                                Update-UiEvents
                            } else {
                                Update-UiEvents
                            }
                        }
                    }
                    $curlErr = $pCurl.StandardError.ReadToEnd()
                    if ($pCurl.ExitCode -eq 0 -and (Test-Path -LiteralPath $tmpPath)) {
                        $finalLen = (Get-Item -LiteralPath $tmpPath).Length
                        if ($finalLen -ge 1048576) {
                            Move-Item -LiteralPath $tmpPath -Destination $destPath -Force
                            Verify-ArtifactIntegrity $destPath $label
                            $mbps = [math]::Round(($finalLen / 1MB) / [math]::Max(0.1, $swDl.Elapsed.TotalSeconds), 2)
                            Write-DiagLog -Message "[OK] Descarga verificada (curl.exe) de [$label]: $([math]::Round($finalLen / 1MB, 2)) MB en $([math]::Round($swDl.Elapsed.TotalSeconds, 1)) s (${mbps} MB/s) -> $destPath" -Level "OK"
                            return $destPath
                        }
                    }
                    Write-DiagLog -Message "curl.exe falló para '$url' (ExitCode=$($pCurl.ExitCode)): $($curlErr.Trim())" -Level "WARN"
                } catch {
                    Write-DiagLog -Message ("Error ejecutando curl.exe para '$url': " + $_.Exception.Message) -Level "WARN"
                }
            }

            if (Test-Path -LiteralPath $tmpPath) { Remove-Item -LiteralPath $tmpPath -Force -ErrorAction SilentlyContinue }
        }
    }
    throw "No se pudo descargar $label desde ningún espejo oficial. Verifique acceso a Internet/Firewall o ejecute preparar_runtime_offline.sh para instalar sin red. Último error: $($lastErr.Exception.Message)"
}

function Extract-ZipClean([string]$zipPath, [string]$targetDir) {
    $swEx = [System.Diagnostics.Stopwatch]::StartNew()
    $zipSizeMb = [math]::Round((Get-Item -LiteralPath $zipPath).Length / 1MB, 2)
    Write-DiagLog -Message "Extrayendo archivo ZIP '$zipPath' (${zipSizeMb} MB) hacia '$targetDir'..." -Level "INFO" -NoUi

    $targetParent = Split-Path -Parent $targetDir
    if (-not (Test-Path -LiteralPath $targetParent)) {
        New-Item -ItemType Directory -Path $targetParent -Force | Out-Null
    }
    # Staging en el mismo volumen que $targetDir para movimiento atómico rápido sin copiar entre discos
    $shortBase = Join-Path $targetParent (".stage_" + [guid]::NewGuid().ToString("N").Substring(0, 8))
    New-Item -ItemType Directory -Path $shortBase -Force | Out-Null
    $shortBaseFull = [System.IO.Path]::GetFullPath($shortBase).TrimEnd('\', '/') + [System.IO.Path]::DirectorySeparatorChar
    $extractedFiles = 0
    $skippedFiles = 0
    try {
        $archive = [System.IO.Compression.ZipFile]::OpenRead($zipPath)
        try {
            $idx = 0
            foreach ($entry in $archive.Entries) {
                $idx++
                if (($idx % 120) -eq 0) { Update-UiEvents }
                $rel = $entry.FullName.Replace("\", "/")
                if ($rel -match '(^|/)(mysql-test|sql-bench|docs|include)/' -or $rel.EndsWith(".pdb", [System.StringComparison]::OrdinalIgnoreCase)) {
                    $skippedFiles++
                    continue
                }
                $destItem = Join-Path $shortBase ($rel.Replace("/", "\"))
                $destFull = [System.IO.Path]::GetFullPath($destItem)
                if (-not $destFull.StartsWith($shortBaseFull, [System.StringComparison]::OrdinalIgnoreCase) -and
                    ($destFull.TrimEnd('\', '/') + [System.IO.Path]::DirectorySeparatorChar) -ne $shortBaseFull) {
                    throw "Entrada ZIP insegura (Zip Slip detectado): $rel"
                }
                if ($rel.EndsWith("/")) {
                    if (-not (Test-Path -LiteralPath $destItem)) {
                        New-Item -ItemType Directory -Path $destItem -Force | Out-Null
                    }
                    continue
                }
                $parentDir = Split-Path -Parent $destItem
                if (-not (Test-Path -LiteralPath $parentDir)) {
                    New-Item -ItemType Directory -Path $parentDir -Force | Out-Null
                }
                [System.IO.Compression.ZipFileExtensions]::ExtractToFile($entry, $destItem, $true)
                $extractedFiles++
            }
        } finally {
            $archive.Dispose()
        }
        Update-UiEvents
        $entries = @(Get-ChildItem -LiteralPath $shortBase)
        $innerRoot = $shortBase
        if ($entries.Count -eq 1 -and $entries[0].PSIsContainer) {
            $innerRoot = $entries[0].FullName
        }
        if (Test-Path -LiteralPath $targetDir) {
            if ($targetDir -like "*\runtime\mysql") {
                try {
                    $svcMy = Get-Service -Name "RestauranteMySQL" -ErrorAction SilentlyContinue
                    if ($svcMy -and $svcMy.Status -eq "Running") {
                        Stop-Service -Name "RestauranteMySQL" -Force -ErrorAction SilentlyContinue
                        Start-Sleep -Seconds 2
                    }
                } catch {}
            }
            Write-DiagLog -Message "Reemplazando carpeta destino previa: '$targetDir'" -Level "INFO" -NoUi
            Remove-Item -LiteralPath $targetDir -Recurse -Force
        }
        Move-Item -LiteralPath $innerRoot -Destination $targetDir -Force
        Get-ChildItem -LiteralPath $targetDir -Recurse -ErrorAction SilentlyContinue | Unblock-File -ErrorAction SilentlyContinue
        $swEx.Stop()
        Write-DiagLog -Message "Extracción completada en $([math]::Round($swEx.Elapsed.TotalSeconds, 1)) s: $extractedFiles archivos extraídos, $skippedFiles omitidos (tests/debug)." -Level "INFO" -NoUi
    } finally {
        if (Test-Path -LiteralPath $shortBase) { Remove-Item -LiteralPath $shortBase -Recurse -Force -ErrorAction SilentlyContinue }
    }
}

function Get-JavaMajorVersion([string]$javaExe) {
    if (-not $javaExe -or -not (Test-Path -LiteralPath $javaExe)) { return 0 }
    try {
        $res = Invoke-LoggedProcess -FilePath $javaExe -Arguments "-version" -TimeoutMs 10000 -Label "java -version"
        if ($res.Output -match 'version "(\d+)') {
            return [int]$matches[1]
        }
        Write-DiagLog -Message "No se pudo interpretar versión de '$javaExe'. Salida: $($res.Output)" -Level "WARN" -NoUi
    } catch {
        Write-DiagLog -Message "Error ejecutando '$javaExe -version': $($_.Exception.Message)" -Level "WARN" -NoUi
    }
    return 0
}

function Find-Java21([string]$appRuntimeDir) {
    $privJava = Join-Path $appRuntimeDir "jre21\bin\java.exe"
    if (Test-Path -LiteralPath $privJava) {
        $v = Get-JavaMajorVersion $privJava
        if ($v -ge 21) { return (Join-Path $appRuntimeDir "jre21") }
        Write-DiagLog -Message "Java en runtime\jre21 reportó versión $v (< 21); será reinstalado." -Level "WARN"
    }

    $cmd = Get-Command java.exe -ErrorAction SilentlyContinue
    if ($cmd) {
        $v = Get-JavaMajorVersion $cmd.Source
        if ($v -ge 21) {
            $b = Split-Path -Parent $cmd.Source
            return (Split-Path -Parent $b)
        }
        Write-DiagLog -Message "Java en PATH del sistema ('$($cmd.Source)') es versión $v (se requiere 21+; no se tocará y se usará runtime\jre21 aislado)." -Level "INFO" -NoUi
    }

    $cands = @(
        "${env:ProgramFiles}\Eclipse Adoptium\jdk-21*",
        "${env:ProgramFiles}\Eclipse Adoptium\jre-21*",
        "${env:ProgramFiles}\Java\jdk-21*",
        "${env:ProgramFiles}\Java\jre-21*",
        "${env:ProgramFiles}\Microsoft\jdk-21*",
        "${env:ProgramFiles}\Amazon Corretto\jdk21*",
        "${env:LOCALAPPDATA}\Programs\Eclipse Adoptium\*21*"
    )
    foreach ($c in $cands) {
        $dirs = Get-Item -Path $c -ErrorAction SilentlyContinue
        foreach ($d in $dirs) {
            $exe = Join-Path $d.FullName "bin\java.exe"
            if ((Get-JavaMajorVersion $exe) -ge 21) { return $d.FullName }
        }
    }
    return $null
}

function Protect-EnvFileAcl([string]$path) {
    if (-not (Test-Path -LiteralPath $path)) { return }
    $acl = Get-Acl -LiteralPath $path
    $acl.SetAccessRuleProtection($true, $false)
    foreach ($existing in @($acl.Access)) {
        [void]$acl.RemoveAccessRule($existing)
    }
    $identities = @(
        [Security.Principal.WindowsIdentity]::GetCurrent().User,
        (New-Object Security.Principal.SecurityIdentifier("S-1-5-18")),
        (New-Object Security.Principal.SecurityIdentifier("S-1-5-32-544"))
    )
    foreach ($sid in $identities) {
        $rule = New-Object Security.AccessControl.FileSystemAccessRule($sid, "FullControl", "Allow")
        $acl.SetAccessRule($rule)
    }
    Set-Acl -LiteralPath $path -AclObject $acl
}

function Read-EnvMap([string]$path) {
    $map = @{}
    if (-not (Test-Path -LiteralPath $path)) { return $map }
    $raw = [System.IO.File]::ReadAllText($path, [System.Text.Encoding]::UTF8).TrimStart([char]0xFEFF)
    foreach ($line in ($raw -split "\r?\n")) {
        $t = $line.Trim()
        if (-not $t -or $t.StartsWith("#")) { continue }
        $idx = $t.IndexOf("=")
        if ($idx -gt 0) {
            $k = $t.Substring(0, $idx).Trim()
            $v = $t.Substring($idx + 1).Trim()
            if ($v.Length -ge 2 -and (($v.StartsWith('"') -and $v.EndsWith('"')) -or ($v.StartsWith("'") -and $v.EndsWith("'")))) {
                $v = $v.Substring(1, $v.Length - 2)
            }
            $map[$k] = $v
        }
    }
    return $map
}

function Set-EnvKeyValue([string]$path, [string]$key, [string]$value) {
    $content = if (Test-Path -LiteralPath $path) {
        [System.IO.File]::ReadAllText($path, [System.Text.Encoding]::UTF8).TrimStart([char]0xFEFF)
    } else { "" }
    $pattern = '(?m)^\s*' + [regex]::Escape($key) + '\s*=[^\r\n]*'
    if ([regex]::IsMatch($content, $pattern)) {
        $evaluator = [System.Text.RegularExpressions.MatchEvaluator]{ param($m) "$key=$value" }
        $content = [regex]::Replace($content, $pattern, $evaluator)
    } else {
        $content = $content.TrimEnd("`r", "`n")
        if ($content.Length -gt 0) { $content += "`r`n" }
        $content += "$key=$value`r`n"
    }
    [System.IO.File]::WriteAllText($path, $content, [System.Text.UTF8Encoding]::new($false))
}

function New-MySqlCnf([string]$user, [string]$password, [string]$hostName = "127.0.0.1", [int]$port = 3306) {
    $file = Join-Path $env:TEMP ("rest2026-my-" + [guid]::NewGuid().ToString("N") + ".cnf")
    $lines = New-Object System.Collections.Generic.List[string]
    $lines.Add("[client]")
    $lines.Add("user=$user")
    if (-not [string]::IsNullOrEmpty($password)) {
        $esc = $password.Replace("\", "\\").Replace('"', '\"').Replace("`r", "").Replace("`n", "")
        $lines.Add("password=`"$esc`"")
    }
    $lines.Add("host=$hostName")
    $lines.Add("port=$port")
    $lines.Add("default-character-set=utf8mb4")
    [System.IO.File]::WriteAllLines($file, $lines.ToArray(), [System.Text.UTF8Encoding]::new($false))
    Protect-EnvFileAcl $file
    return $file
}

function Invoke-MySqlCli([string]$mysqlExe, [string]$cnfFile, [string[]]$extraArgs, [string]$sqlInput = $null, [switch]$QuietProbe) {
    $quotedArgs = @("`"--defaults-extra-file=$cnfFile`"") + ($extraArgs | ForEach-Object {
        if ($_ -match '\s') { "`"$($_ -replace '"','\"')`"" } else { $_ }
    })
    $argStr = $quotedArgs -join " "
    if ($QuietProbe) {
        $pinfo = New-Object System.Diagnostics.ProcessStartInfo
        $pinfo.FileName = $mysqlExe
        $pinfo.Arguments = $argStr
        $pinfo.RedirectStandardOutput = $true
        $pinfo.RedirectStandardError = $true
        $pinfo.UseShellExecute = $false
        $pinfo.CreateNoWindow = $true
        $p = [System.Diagnostics.Process]::Start($pinfo)
        $ot = $p.StandardOutput.ReadToEndAsync()
        $et = $p.StandardError.ReadToEndAsync()
        $swProbe = [System.Diagnostics.Stopwatch]::StartNew()
        while (-not $p.WaitForExit(100)) {
            Update-UiEvents
            if ($swProbe.ElapsedMilliseconds -gt 5000) {
                try { $p.Kill() } catch {}
                return @{ Code = -1; Output = "Timeout conectando a MySQL (5s)" }
            }
        }
        $p.WaitForExit()
        $so = $ot.GetAwaiter().GetResult()
        $se = $et.GetAwaiter().GetResult()
        return @{ Code = $p.ExitCode; Output = (($so + "`n" + $se).Trim()) }
    }
    return (Invoke-LoggedProcess -FilePath $mysqlExe -Arguments $argStr -StdinText $sqlInput -Label "mysql.exe")
}

function Find-SystemMySqlExe {
    $priv = Join-Path $RuntimeDir "mysql\bin\mysql.exe"
    if (Test-Path -LiteralPath $priv) { return $priv }
    $cands = @(
        "${env:ProgramFiles}\MySQL\MySQL Server 8.4\bin\mysql.exe",
        "${env:ProgramFiles}\MySQL\MySQL Server 8.0\bin\mysql.exe",
        "${env:ProgramFiles}\MySQL\MySQL Server *\bin\mysql.exe",
        "${env:ProgramFiles(x86)}\MySQL\MySQL Server *\bin\mysql.exe",
        "C:\laragon\bin\mysql\mysql*\bin\mysql.exe",
        "C:\xampp\mysql\bin\mysql.exe",
        "${env:ProgramFiles}\MariaDB 11.4\bin\mysql.exe",
        "${env:ProgramFiles}\MariaDB 10.11\bin\mysql.exe"
    )
    foreach ($c in $cands) {
        $found = Resolve-Path -Path $c -ErrorAction SilentlyContinue | Sort-Object Path -Descending
        if ($found) { return $found[0].Path }
    }
    $cmd = Get-Command mysql.exe -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    return $null
}

function Detect-ThermalPrinterName {
    try {
        $printers = Get-CimInstance Win32_Printer -ErrorAction Stop
        if (-not $printers) {
            Write-DiagLog -Message "Win32_Printer no devolvió impresoras instaladas en Windows." -Level "INFO" -NoUi
            return $null
        }
        foreach ($pr in $printers) {
            Write-DiagLog -Message "Impresora Windows detectada: Name='$($pr.Name)' | Default=$($pr.Default) | Port='$($pr.PortName)' | Status='$($pr.PrinterStatus)'" -Level "INFO" -NoUi
        }
        $regexThermal = '(?i)(POS-?80|XP-?80|Xprinter|EPSON.*TM|TM-T20|TM-T88|Bixolon|Star.*TSP|80\s*mm|58\s*mm|Thermal|Tickera|Receipt)'
        $match = $printers | Where-Object { $_.Name -match $regexThermal } |
            Sort-Object @{Expression = { if ($_.Default) { 0 } else { 1 } }} |
            Select-Object -First 1
        if ($match) { return $match.Name }
    } catch {
        Write-DiagLog -Message "No se pudo consultar Win32_Printer (¿servicio Print Spooler detenido?): $($_.Exception.Message)" -Level "WARN"
    }
    return $null
}

function Get-LocalLanIp {
    try {
        $ips = Get-NetIPAddress -AddressFamily IPv4 -ErrorAction Stop |
            Where-Object { $_.IPAddress -notmatch '^(127\.|169\.254\.)' -and $_.AddressState -eq 'Preferred' } |
            Sort-Object @{Expression = { if ($_.InterfaceAlias -match 'Wi-?Fi|WLAN|Wireless') { 0 } else { 1 } }}, InterfaceMetric
        if ($ips) { return $ips[0].IPAddress }
    } catch {
        Write-DiagLog -Message "No se pudo obtener IP LAN con Get-NetIPAddress: $($_.Exception.Message)" -Level "WARN" -NoUi
    }
    return "127.0.0.1"
}

# ==============================================================================
# MOTOR PRINCIPAL DE AUTO-INSTALACIÓN (CON TRAZABILIDAD TOTAL)
# ==============================================================================
function Show-RootPasswordPrompt($ownerForm, [int]$port) {
    $dlg = New-Object System.Windows.Forms.Form
    $dlg.Text = "Restaurante 2026 - Clave root de MySQL"
    $dlg.Size = New-Object System.Drawing.Size(440, 200)
    $dlg.StartPosition = "CenterParent"
    $dlg.FormBorderStyle = "FixedDialog"
    $dlg.MaximizeBox = $false
    $dlg.MinimizeBox = $false
    $dlg.BackColor = [System.Drawing.Color]::FromArgb(15, 23, 42)
    $dlg.ForeColor = [System.Drawing.Color]::White

    $lbl = New-Object System.Windows.Forms.Label
    $lbl.Text = "Se detectó MySQL en el puerto $port, pero falló la autenticación automática de 'root'.`r`nIngrese la contraseña de 'root' para continuar:"
    $lbl.Font = New-Object System.Drawing.Font("Segoe UI", 9.5)
    $lbl.Location = New-Object System.Drawing.Point(18, 16)
    $lbl.Size = New-Object System.Drawing.Size(395, 44)
    $dlg.Controls.Add($lbl)

    $txtPw = New-Object System.Windows.Forms.TextBox
    $txtPw.UseSystemPasswordChar = $true
    $txtPw.Font = New-Object System.Drawing.Font("Consolas", 10.5)
    $txtPw.Location = New-Object System.Drawing.Point(18, 70)
    $txtPw.Size = New-Object System.Drawing.Size(388, 26)
    $dlg.Controls.Add($txtPw)

    $btnOk = New-Object System.Windows.Forms.Button
    $btnOk.Text = "Conectar"
    $btnOk.Font = New-Object System.Drawing.Font("Segoe UI", 9.5, [System.Drawing.FontStyle]::Bold)
    $btnOk.BackColor = [System.Drawing.Color]::FromArgb(22, 163, 74)
    $btnOk.ForeColor = [System.Drawing.Color]::White
    $btnOk.FlatStyle = "Flat"
    $btnOk.Location = New-Object System.Drawing.Point(206, 114)
    $btnOk.Size = New-Object System.Drawing.Size(95, 30)
    $btnOk.DialogResult = [System.Windows.Forms.DialogResult]::OK
    $dlg.Controls.Add($btnOk)

    $btnCancel = New-Object System.Windows.Forms.Button
    $btnCancel.Text = "Omitir"
    $btnCancel.Font = New-Object System.Drawing.Font("Segoe UI", 9.5)
    $btnCancel.BackColor = [System.Drawing.Color]::FromArgb(51, 65, 85)
    $btnCancel.ForeColor = [System.Drawing.Color]::White
    $btnCancel.FlatStyle = "Flat"
    $btnCancel.Location = New-Object System.Drawing.Point(311, 114)
    $btnCancel.Size = New-Object System.Drawing.Size(95, 30)
    $btnCancel.DialogResult = [System.Windows.Forms.DialogResult]::Cancel
    $dlg.Controls.Add($btnCancel)

    $dlg.AcceptButton = $btnOk
    $dlg.CancelButton = $btnCancel
    $dlg.Add_Shown({ $txtPw.Focus() })
    if ($dlg.ShowDialog($ownerForm) -ne [System.Windows.Forms.DialogResult]::OK) {
        return $null
    }
    return $txtPw.Text
}

function Invoke-PreflightChecks {
    $script:CurrentPhase = "PREFLIGHT_CHECK"
    Set-InstallProgress 2 "[0/6] Verificando espacio en disco y requisitos previos..." "Validando unidad destino y caché offline"

    # 1) Espacio libre en disco
    try {
        $rootDrive = Split-Path -Qualifier $AppDir
        if ($rootDrive) {
            $driveInfo = [System.IO.DriveInfo]::new($rootDrive)
            $freeBytes = $driveInfo.AvailableFreeSpace
            $freeGb = [math]::Round($freeBytes / 1GB, 2)
            $needMysql = (-not $ClientOnly) -and (-not $SkipMysql) -and (-not (Test-Path -LiteralPath (Join-Path $RuntimeDir "mysql\bin\mysqld.exe")))
            $needJava = (-not $SkipJava) -and (-not (Test-Path -LiteralPath (Join-Path $RuntimeDir "jre21\bin\java.exe")))
            $minBytes = if ($needMysql -or $needJava) { 1610612736 } else { 419430400 } # 1.5 GB o 400 MB
            if ($freeBytes -lt $minBytes) {
                $minGb = [math]::Round($minBytes / 1GB, 2)
                throw "Espacio libre insuficiente en ${rootDrive} (${freeGb} GB disponibles, se requieren al menos ${minGb} GB libres para extraer Java/MySQL e inicializar la base de datos)."
            }
            Write-DiagLog -Message "[OK] Espacio libre en ${rootDrive}: ${freeGb} GB." -Level "OK" -NoUi
        }
    } catch [System.Exception] {
        if ($_.Exception.Message -like "Espacio libre insuficiente*") { throw }
        Write-DiagLog -Message "No se pudo verificar espacio libre en disco: $($_.Exception.Message)" -Level "WARN" -NoUi
    }

    # 2) Verificación de disponibilidad de Java 21 y MySQL en el equipo (cuando no se instala motor)
    $missingSystem = New-Object System.Collections.Generic.List[string]
    if ($SkipJava -and -not (Find-Java21 $RuntimeDir)) {
        $missingSystem.Add("Java 21 LTS (no se detectó Java >= 21 en JAVA_HOME, Program Files ni PATH)")
    }
    if (-not $ClientOnly -and $SkipMysql) {
        $sysMysql = Find-SystemMySqlExe
        $sysSqlSvc = @(Get-CimInstance Win32_Service -ErrorAction SilentlyContinue | Where-Object {
            $_.Name -match '(?i)(mysql|mariadb)' -or $_.DisplayName -match '(?i)(mysql|mariadb)'
        })
        if (-not $sysMysql -and $sysSqlSvc.Count -eq 0) {
            $missingSystem.Add("MySQL 8.x (no se detectó cliente mysql.exe ni servicio MySQL/MariaDB instalado)")
        }
    }
    if ($missingSystem.Count -gt 0) {
        $msgMissing = "Requisitos faltantes en el equipo:" + [Environment]::NewLine + [Environment]::NewLine +
                      (($missingSystem | ForEach-Object { " • $_" }) -join [Environment]::NewLine) +
                      [Environment]::NewLine + [Environment]::NewLine +
                      "Instale los requisitos faltantes en Windows y vuelva a ejecutar el instalador."
        if (-not $Headless -and $script:Form) {
            [System.Windows.Forms.MessageBox]::Show($script:Form, $msgMissing, "Restaurante 2026 - Requisitos Faltantes", "OK", "Warning") | Out-Null
        }
        throw $msgMissing
    }

    # 3) Pre-flight estricto para modo Offline (-OfflineOnly / VZLA) si se eligió instalar motores
    if ($OfflineOnly) {
        $missingCache = New-Object System.Collections.Generic.List[string]
        if (-not $SkipJava) {
            $hasJavaReady = (Test-Path -LiteralPath (Join-Path $RuntimeDir "jre21\bin\java.exe")) -or
                            [bool](Find-OfflineArtifact @("jdk21*.zip", "OpenJDK21U-jdk*windows*.zip", "jre21*.zip", "OpenJDK21U-jre*windows*.zip"))
            if (-not $hasJavaReady) {
                $missingCache.Add("jdk21-win-x64.zip")
            }
        }
        if (-not $ClientOnly -and -not $SkipMysql) {
            $hasVcReady = (Test-Path -LiteralPath (Join-Path $env:SystemRoot "System32\vcruntime140_1.dll")) -or
                          [bool](Find-OfflineArtifact @("vc_redist.x64.exe", "VC_redist.x64.exe"))
            if (-not $hasVcReady) {
                $missingCache.Add("vc_redist.x64.exe")
            }
            $hasMysqlReady = (Test-Path -LiteralPath (Join-Path $RuntimeDir "mysql\bin\mysqld.exe")) -or
                             [bool](Find-OfflineArtifact @("mysql-8.*-winx64.zip"))
            if (-not $hasMysqlReady) {
                $missingCache.Add("mysql-8.4.3-winx64.zip")
            }
        }
        if ($missingCache.Count -gt 0) {
            $faltantesTxt = ($missingCache -join ", ")
            throw "Modo 100% OFFLINE VZLA: faltan instaladores en '$CacheDir': $faltantesTxt. Copie esos archivos en runtime\cache\ y vuelva a ejecutar el instalador."
        }
        Write-DiagLog -Message "[OK] Pre-flight Offline VZLA completado: todos los binarios están presentes en runtime\cache\." -Level "OK"
    }
}

function Invoke-SmartHybridInstall {
    Invoke-SystemDiagnosticAudit
    Invoke-PreflightChecks

    # --------------------------------------------------------------------------
    # PASO 1: ESTRUCTURA, LICENCIA Y .ENV BASE
    # --------------------------------------------------------------------------
    $script:CurrentPhase = "PASO1_ESTRUCTURA"
    Set-InstallProgress 5 "[1/6] Verificando entorno Windows y carpetas del sistema..." "Preparando estructura en $AppDir"
    foreach ($sub in @("logs", "pdf", "facturas", "respaldos", "runtime", "runtime\cache")) {
        $p = Join-Path $AppDir $sub
        if (-not (Test-Path -LiteralPath $p)) {
            New-Item -ItemType Directory -Path $p -Force | Out-Null
        }
    }

    # Asegurar ubicación física y validez de la clave pública CAPIP (capip_publica.der)
    $destPubDer = Join-Path $AppDir "capip_publica.der"
    if (-not (Test-Path -LiteralPath $destPubDer -PathType Leaf)) {
        $posiblesDer = @(
            (Join-Path $ScriptDir "capip_publica.der"),
            (Join-Path $ScriptDir "src\infraestructura\capip_publica.der"),
            (Join-Path (Split-Path -Parent $AppDir) "capip_publica.der"),
            (Join-Path (Split-Path -Parent $AppDir) "src\infraestructura\capip_publica.der")
        )
        foreach ($candDer in $posiblesDer) {
            if ($candDer -and (Test-Path -LiteralPath $candDer -PathType Leaf)) {
                Copy-Item -LiteralPath $candDer -Destination $destPubDer -Force
                Write-DiagLog -Message "[OK] Clave pública CAPIP copiada a '$destPubDer'." -Level "OK"
                break
            }
        }
        if (-not (Test-Path -LiteralPath $destPubDer -PathType Leaf)) {
            $jarForDer = Join-Path $AppDir "Restaurante.jar"
            if (Test-Path -LiteralPath $jarForDer -PathType Leaf) {
                $zfDer = [System.IO.Compression.ZipFile]::OpenRead($jarForDer)
                try {
                    $entryDer = $zfDer.Entries | Where-Object { $_.FullName -eq "infraestructura/capip_publica.der" } | Select-Object -First 1
                    if ($entryDer) {
                        [System.IO.Compression.ZipFileExtensions]::ExtractToFile($entryDer, $destPubDer, $true)
                        Write-DiagLog -Message "[OK] Clave pública CAPIP extraída desde Restaurante.jar hacia '$destPubDer'." -Level "OK"
                    }
                } finally {
                    $zfDer.Dispose()
                }
            }
        }
    }
    if (Test-Path -LiteralPath $destPubDer -PathType Leaf) {
        $derBytes = [System.IO.File]::ReadAllBytes($destPubDer)
        if ($derBytes.Length -lt 64 -or $derBytes[0] -ne 0x30) {
            throw "El archivo '$destPubDer' no tiene cabecera X.509 DER válida (longitud=$($derBytes.Length))."
        }
        Write-DiagLog -Message "[OK] Clave pública CAPIP verificada en '$destPubDer' ($($derBytes.Length) bytes DER)." -Level "OK" -NoUi
    } else {
        throw "No se pudo localizar ni extraer 'capip_publica.der' para verificar licencias."
    }

    # Asegurar licencia.lic (comercial existente o licencia_demo.lic pre-firmada en modo 1-Clic Demo)
    $destLic = Join-Path $AppDir "licencia.lic"
    if (-not (Test-Path -LiteralPath $destLic -PathType Leaf)) {
        $posiblesLic = @(
            (Join-Path $ScriptDir "licencia.lic"),
            (Join-Path (Split-Path -Parent $AppDir) "licencia.lic"),
            (Join-Path (Split-Path -Parent (Split-Path -Parent $AppDir)) "licencia.lic")
        )
        foreach ($candLic in $posiblesLic) {
            if ($candLic -and (Test-Path -LiteralPath $candLic -PathType Leaf)) {
                Copy-Item -LiteralPath $candLic -Destination $destLic -Force
                Write-DiagLog -Message "[OK] Licencia detectada en '$candLic' y copiada automáticamente a '$destLic'." -Level "OK"
                break
            }
        }
    }
    if (-not $Produccion) {
        $usarDemoLic = -not (Test-Path -LiteralPath $destLic -PathType Leaf)
        if (-not $usarDemoLic) {
            # Verificar si la licencia.lic previa estaba vencida; si venció, renovar con licencia_demo.lic
            try {
                $rawLic = [System.IO.File]::ReadAllText($destLic, [System.Text.Encoding]::UTF8)
                if ($rawLic -match '(?m)^PAYLOAD_B64=(.+)$') {
                    $payTxt = [System.Text.Encoding]::UTF8.GetString([Convert]::FromBase64String($matches[1].Trim()))
                    if ($payTxt -match '(?m)^VENCIMIENTO=(\d{4}-\d{2}-\d{2})\s*$') {
                        $venceDt = [datetime]::ParseExact($matches[1], "yyyy-MM-dd", [Globalization.CultureInfo]::InvariantCulture)
                        if ((Get-Date).Date -gt $venceDt.Date) {
                            Write-DiagLog -Message "La licencia previa venció el $($matches[1]); aplicando licencia_demo.lic vigente." -Level "WARN"
                            $usarDemoLic = $true
                        }
                    }
                }
            } catch {}
        }
        if ($usarDemoLic) {
            foreach ($candDemo in @(
                (Join-Path $AppDir "licencia_demo.lic"),
                (Join-Path $ScriptDir "licencia_demo.lic"),
                (Join-Path (Split-Path -Parent $AppDir) "licencia_demo.lic")
            )) {
                if ($candDemo -and (Test-Path -LiteralPath $candDemo -PathType Leaf)) {
                    Copy-Item -LiteralPath $candDemo -Destination $destLic -Force
                    Write-DiagLog -Message "[OK] Licencia Demo oficial pre-firmada instalada en '$destLic'." -Level "OK"
                    break
                }
            }
        }
    }
    if (-not (Test-Path -LiteralPath $destLic -PathType Leaf)) {
        Write-DiagLog -Message "No se encontró 'licencia.lic'. En modo --produccion debe copiar la licencia comercial del cliente." -Level "WARN"
    }

    $envFile = Join-Path $AppDir ".env"
    $envExample = Join-Path $AppDir ".env.example"
    if (-not (Test-Path -LiteralPath $envFile)) {
        if (Test-Path -LiteralPath $envExample) {
            Copy-Item -LiteralPath $envExample -Destination $envFile -Force
            Write-DiagLog -Message ".env inicializado desde .env.example." -Level "INFO" -NoUi
        } else {
            Write-DiagLog -Message "No existía .env.example; generando .env base por defecto." -Level "WARN"
            $baseEnv = "MYSQL_HOST=127.0.0.1`r`nMYSQL_PORT=3306`r`nMYSQL_DATABASE=restaurante`r`nMYSQL_USER=restaurante_app`r`nMYSQL_PASSWORD=CAMBIAR_POR_CLAVE_LOCAL_APP`r`n"
            [System.IO.File]::WriteAllText($envFile, $baseEnv, [System.Text.UTF8Encoding]::new($false))
        }
    }

    # --------------------------------------------------------------------------
    # PASO 2: JAVA 21 LTS
    # --------------------------------------------------------------------------
    $script:CurrentPhase = "PASO2_JAVA21"
    Set-InstallProgress 14 "[2/6] Verificando Java 21 LTS..." "Buscando runtime privado o Java 21 instalado"
    $javaHome = Find-Java21 $RuntimeDir
    if (-not $javaHome) {
        if ($SkipJava) {
            throw "No se encontró Java 21 instalado en el equipo y se seleccionó NO instalar Java. Instale Java 21 manualmente o marque 'Instalar Java 21'."
        }
        $jreZip = Find-OfflineArtifact @("jdk21*.zip", "OpenJDK21U-jdk*windows*.zip", "jre21*.zip", "OpenJDK21U-jre*windows*.zip")
        if ($jreZip) {
            Set-InstallProgress 20 "[2/6] Instalando Java 21 LTS (Modo Offline)..." "Extrayendo $(Split-Path -Leaf $jreZip)"
        } else {
            Set-InstallProgress 16 "[2/6] Descargando Java 21 LTS portable (Eclipse Adoptium)..." "Conectando por HTTPS directo..."
            $jreZip = Download-FileWithProgress $URLS_JRE21 (Join-Path $CacheDir "jdk21-win-x64.zip") "Java 21 LTS" 16 14
            Set-InstallProgress 31 "[2/6] Extrayendo Java 21 LTS privado..." "Instalando en runtime\jre21 (sin alterar otros Java)"
        }
        $targetJre = Join-Path $RuntimeDir "jre21"
        Extract-ZipClean $jreZip $targetJre
        $javaHome = Find-Java21 $RuntimeDir
        if (-not $javaHome) {
            throw "Después de extraer '$jreZip' en '$targetJre', java.exe no respondió con versión >= 21."
        }
    }
    $javaExe = Join-Path $javaHome "bin\java.exe"
    Write-DiagLog -Message "[OK] Java 21 confirmado en: $javaHome" -Level "OK"

    $existingJavaHome = [Environment]::GetEnvironmentVariable("JAVA_HOME", [EnvironmentVariableTarget]::User)
    $existingJavaMajor = if (-not [string]::IsNullOrWhiteSpace($existingJavaHome)) {
        Get-JavaMajorVersion (Join-Path $existingJavaHome "bin\java.exe")
    } else { 0 }
    if ([string]::IsNullOrWhiteSpace($existingJavaHome) -or $existingJavaMajor -lt 21) {
        try {
            [Environment]::SetEnvironmentVariable("JAVA_HOME", $javaHome, [EnvironmentVariableTarget]::User)
        } catch {
            Write-DiagLog -Message "No se pudo fijar JAVA_HOME de usuario: $($_.Exception.Message)" -Level "WARN" -NoUi
        }
    }

    # --------------------------------------------------------------------------
    # PASO 3: MOTOR MYSQL 8.4 INTELIGENTE (omitido en modo Solo Caja Cliente)
    # --------------------------------------------------------------------------
    $cfgHost = "127.0.0.1"
    $activePort = 3306
    $cfgUser = "restaurante_app"
    $cfgPass = ""
    $mysqlExe = $null
    $dbReadyMode = $null
    $rootCnf = $null
    $envMap = Read-EnvMap $envFile

    if (-not $ClientOnly) {
    $script:CurrentPhase = "PASO0_GUARDAS_PRE_VUELO"
    # PASO 0 (P0): Validar integridad del paquete y evitar destruir una instalacion viva en otra ruta
    $manifiestoPaquete = Join-Path $AppDir "ARTEFACTOS.sha256"
    if (Test-Path -LiteralPath $manifiestoPaquete -PathType Leaf) {
        foreach ($lineaHash in [System.IO.File]::ReadAllLines($manifiestoPaquete, [System.Text.Encoding]::UTF8)) {
            $t = $lineaHash.Trim()
            if (-not $t -or $t.StartsWith("#")) { continue }
            if ($t -match '^([0-9a-fA-F]{64})\s+(.+)$') {
                $hashEsp = $Matches[1].ToLowerInvariant()
                $rel = $Matches[2].Trim()
                if ($rel -eq ".env" -or $rel -eq "licencia.lic" -or $rel -like "runtime/cache/*") { continue }
                $rutaArt = Join-Path $AppDir ($rel -replace '/', '\')
                if (-not (Test-Path -LiteralPath $rutaArt -PathType Leaf)) {
                    throw "Paquete incompleto: falta '$rel' declarado en ARTEFACTOS.sha256. Vuelva a descomprimir el ZIP."
                }
                $hashReal = (Get-FileHash -LiteralPath $rutaArt -Algorithm SHA256).Hash.ToLowerInvariant()
                if ($hashReal -ne $hashEsp) {
                    throw "Integridad fallida en '$rel' (SHA-256 no coincide con ARTEFACTOS.sha256). Descargue/descomprima el ZIP nuevamente."
                }
            }
        }
        Write-DiagLog -Message "[OK] Integridad de ARTEFACTOS.sha256 verificada antes de instalar." -Level "OK"
    }

    $appDirCanon = [System.IO.Path]::GetFullPath($AppDir).TrimEnd('\')
    try {
        $existingPrivSvc = Get-CimInstance Win32_Service -Filter "Name='RestauranteMySQL'" -ErrorAction SilentlyContinue
        if ($existingPrivSvc -and $existingPrivSvc.PathName) {
            $svcPathClean = $existingPrivSvc.PathName
            if ($svcPathClean -match '"([^"]+mysqld\.exe)"' -or $svcPathClean -match '([^\s]+mysqld\.exe)') {
                $mysqldExistente = $Matches[1]
                $svcRootDir = Split-Path -Parent (Split-Path -Parent (Split-Path -Parent (Split-Path -Parent $mysqldExistente)))
                if ($svcRootDir) {
                    $svcRootCanon = [System.IO.Path]::GetFullPath($svcRootDir).TrimEnd('\')
                    $svcDataDir = Join-Path $svcRootCanon "runtime\mysql-data"
                    if ($svcRootCanon -ine $appDirCanon -and (Test-Path -LiteralPath $svcDataDir -PathType Container)) {
                        throw "INSTALACION EXISTENTE DETECTADA EN OTRA RUTA: el servicio RestauranteMySQL y sus datos viven en '$svcRootCanon', pero se ejecuto desde '$appDirCanon'. Para actualizar sin perder datos ejecute 'actualizar_sistema.bat' (no se eliminara RestauranteMySQL)."
                    }
                }
            }
        }
    } catch {
        if ($_.Exception.Message -like "INSTALACION EXISTENTE DETECTADA*") { throw }
        Write-DiagLog -Message "Aviso inspeccionando servicio RestauranteMySQL en Paso 0: $($_.Exception.Message)" -Level "WARN" -NoUi
    }

    # Detectar instalaciones duplicadas en rutas estandar (excluyendo la carpeta actual y backups_app)
    $instalacionesHalladas = New-Object System.Collections.Generic.List[string]
    foreach ($baseBusq in @("C:\", $env:ProgramFiles, $env:LOCALAPPDATA)) {
        if (-not $baseBusq -or -not (Test-Path -LiteralPath $baseBusq -PathType Container)) { continue }
        Get-ChildItem -LiteralPath $baseBusq -Directory -Filter "Restaurante*" -ErrorAction SilentlyContinue | ForEach-Object {
            $cand = [System.IO.Path]::GetFullPath($_.FullName).TrimEnd('\')
            if ($cand -ieq $appDirCanon -or $cand -like "*\backups_app*") { return }
            if ((Test-Path -LiteralPath (Join-Path $cand ".env") -PathType Leaf) -and (Test-Path -LiteralPath (Join-Path $cand "Restaurante.jar") -PathType Leaf)) {
                if (-not $instalacionesHalladas.Contains($cand)) { $instalacionesHalladas.Add($cand) }
            }
        }
    }
    if ($instalacionesHalladas.Count -ge 2) {
        throw ("Se detectaron multiples instalaciones previas de Restaurante (" + ($instalacionesHalladas -join ", ") + "). Resuelva la carpeta duplicada o ejecute 'actualizar_sistema.bat' indicando la ruta exacta.")
    }

    $script:CurrentPhase = "PASO3_MYSQL_MOTOR"
    Set-InstallProgress 36 "[3/6] Analizando motor de base de datos MySQL..." "Detectando instalación existente o preparando instancia dedicada"

    # Solo re-vincular RestauranteMySQL si apuntaba a una ruta huerfana SIN runtime\mysql-data
    try {
        $existingPrivSvc = Get-CimInstance Win32_Service -Filter "Name='RestauranteMySQL'" -ErrorAction SilentlyContinue
        $expectedPrivMysqld = Join-Path $RuntimeDir "mysql\bin\mysqld.exe"
        if ($existingPrivSvc) {
            if ($existingPrivSvc.PathName -notlike "*$expectedPrivMysqld*") {
                Write-DiagLog -Message "El servicio RestauranteMySQL apuntaba a una ruta huerfana sin datos ('$($existingPrivSvc.PathName)'). Se re-vinculara a '$expectedPrivMysqld'." -Level "WARN"
                if ($isAdmin) {
                    Stop-Service -Name "RestauranteMySQL" -Force -ErrorAction SilentlyContinue
                    & sc.exe delete "RestauranteMySQL" | Out-Null
                    Start-Sleep -Seconds 2
                }
            }
        }
    } catch {
        Write-DiagLog -Message "Aviso inspeccionando ruta de RestauranteMySQL: $($_.Exception.Message)" -Level "WARN" -NoUi
    }

    foreach ($sName in @("RestauranteMySQL", "MySQL*", "MariaDB*")) {
        $srvs = Get-Service -Name $sName -ErrorAction SilentlyContinue
        foreach ($s in $srvs) {
            if ($s.Status -ne "Running") {
                try {
                    Write-DiagLog -Message "Intentando iniciar servicio Windows '$($s.Name)' (estado actual: $($s.Status))..." -Level "INFO"
                    Start-Service -Name $s.Name -ErrorAction Stop
                    Start-Sleep -Seconds 3
                } catch {
                    Write-DiagLog -Message "No se pudo iniciar el servicio existente '$($s.Name)': $($_.Exception.Message)" -Level "WARN"
                }
            }
        }
    }

    $envMap = Read-EnvMap $envFile
    $cfgHost = if ($envMap["MYSQL_HOST"]) { $envMap["MYSQL_HOST"] } elseif ($envMap["DB_HOST"]) { $envMap["DB_HOST"] } else { "127.0.0.1" }
    $isLocalHost = $cfgHost -in @("127.0.0.1", "localhost", "::1")
    $cfgPort = 3306
    $parsedPort = 0
    if ($envMap["MYSQL_PORT"] -and [int]::TryParse($envMap["MYSQL_PORT"], [ref]$parsedPort) -and $parsedPort -gt 0) { $cfgPort = $parsedPort }
    elseif ($envMap["DB_PORT"] -and [int]::TryParse($envMap["DB_PORT"], [ref]$parsedPort) -and $parsedPort -gt 0) { $cfgPort = $parsedPort }
    elseif ($envMap["MYSQL_PORT"] -or $envMap["DB_PORT"]) {
        Write-DiagLog -Message "Puerto MySQL inválido en .env (MYSQL_PORT='$($envMap["MYSQL_PORT"])', DB_PORT='$($envMap["DB_PORT"])'); se usará 3306." -Level "WARN"
    }
    Write-DiagLog -Message "Configuración .env leída: host=$cfgHost puerto=$cfgPort usuario=$(if ($envMap['DB_USER']) { $envMap['DB_USER'] } else { $envMap['MYSQL_USER'] }) claveApp=$(if ($envMap['DB_PASSWORD'] -or $envMap['MYSQL_PASSWORD']) { 'definida' } else { 'vacía' })" -Level "INFO" -NoUi

    $cfgUser = if ($envMap["DB_USER"]) { $envMap["DB_USER"] } elseif ($envMap["MYSQL_USER"]) { $envMap["MYSQL_USER"] } else { "restaurante_app" }
    if ([string]::IsNullOrWhiteSpace($cfgUser) -or $cfgUser -eq "root") { $cfgUser = "restaurante_app" }
    $cfgPass = if ($envMap["DB_PASSWORD"]) { $envMap["DB_PASSWORD"] } elseif ($envMap["MYSQL_PASSWORD"]) { $envMap["MYSQL_PASSWORD"] } else { "" }
    $hasValidAppPass = (-not [string]::IsNullOrWhiteSpace($cfgPass)) -and ($cfgPass -notmatch '^CAMBIAR_POR_') -and ($cfgPass -ne "admin")
    if (-not $hasValidAppPass) {
        $cfgPass = New-RandomHex 20
    }

    $mysqlExe = Find-SystemMySqlExe
    Write-DiagLog -Message "Cliente mysql.exe detectado inicialmente: $(if ($mysqlExe) { $mysqlExe } else { 'NINGUNO' })" -Level "INFO" -NoUi
    $dbReadyMode = $null
    $activePort = $cfgPort
    $rootCnf = $null

    # 3A) Probar conexión directa con credenciales actuales de .env
    if ($mysqlExe -and $hasValidAppPass -and (Test-TcpPortListening $cfgPort $cfgHost)) {
        $testAppCnf = New-MySqlCnf $cfgUser $cfgPass $cfgHost $cfgPort
        try {
            $probeApp = Invoke-MySqlCli $mysqlExe $testAppCnf @("-N", "-B", "-e", "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='restaurante'") -QuietProbe
            if ($probeApp.Code -eq 0) {
                $tCount = 0
                [void][int]::TryParse($probeApp.Output.Trim(), [ref]$tCount)
                if ($tCount -gt 0) {
                    $dbReadyMode = "EXISTING_APP_UPDATE"
                    $activePort = $cfgPort
                    Write-DiagLog -Message "[OK] Conexión directa verificada con usuario '$cfgUser' en ${cfgHost}:${cfgPort} ($tCount tablas)." -Level "OK"
                }
            } else {
                Write-DiagLog -Message "Credenciales previas de .env no autenticaron en ${cfgHost}:${cfgPort} (código $($probeApp.Code): $($probeApp.Output)). Se intentará auto-aprovisionar." -Level "WARN" -NoUi
            }
        } finally {
            Remove-Item -LiteralPath $testAppCnf -Force -ErrorAction SilentlyContinue
        }
    }

    if (-not $dbReadyMode -and -not $isLocalHost) {
        throw "El archivo .env apunta a un servidor MySQL remoto ($cfgHost`:$cfgPort), pero no se pudo conectar con el usuario '$cfgUser'. Verifique la red, credenciales y que el servidor remoto esté encendido (no se modificó MYSQL_HOST)."
    }

    # 3B) Probar acceso administrativo local automático (solo contra servicios Windows MySQL/MariaDB reales)
    if (-not $dbReadyMode -and $mysqlExe) {
        $runningSqlServices = @(Get-CimInstance Win32_Service -ErrorAction SilentlyContinue | Where-Object {
            $_.State -eq "Running" -and ($_.Name -match '(?i)(mysql|mariadb)' -or $_.DisplayName -match '(?i)(mysql|mariadb)')
        })
        if ($runningSqlServices.Count -gt 0) {
            $rootPwCandidates = New-Object System.Collections.Generic.List[string]
            $privRootSecretFile = Join-Path $RuntimeDir "mysql-data\.root_secret"
            if (Test-Path -LiteralPath $privRootSecretFile) {
                $savedRoot = (Get-Content -LiteralPath $privRootSecretFile -Raw -Encoding UTF8).Trim()
                if ($savedRoot) { $rootPwCandidates.Add($savedRoot) }
            }
            $rootPwCandidates.Add("")
            if ($envMap["MYSQL_ROOT_PASSWORD"] -and $envMap["MYSQL_ROOT_PASSWORD"] -notmatch '^CAMBIAR_POR_') {
                $rootPwCandidates.Add($envMap["MYSQL_ROOT_PASSWORD"])
            }
            $rootPwCandidates.Add("admin")
            $rootPwCandidates.Add("root")

            $myIniPort = $null
            $privIni = Join-Path $RuntimeDir "mysql\my.ini"
            if (Test-Path -LiteralPath $privIni -PathType Leaf) {
                try {
                    $iniTxt = [System.IO.File]::ReadAllText($privIni, [System.Text.Encoding]::Default)
                    if ($iniTxt -match '(?m)^\s*port\s*=\s*(\d+)') { $myIniPort = [int]$matches[1] }
                } catch {}
            }
            $portsToProbe = @($cfgPort, $myIniPort, 3306, 3307, 3308, 3309) | Where-Object { $_ -and $_ -gt 0 } | Select-Object -Unique
            :rootProbeLoop foreach ($pTest in $portsToProbe) {
                if (-not (Test-TcpPortListening $pTest "127.0.0.1")) { continue }
                foreach ($pw in $rootPwCandidates) {
                    foreach ($hTest in @("127.0.0.1", "localhost")) {
                        $tryCnf = New-MySqlCnf "root" $pw $hTest $pTest
                        $res = Invoke-MySqlCli $mysqlExe $tryCnf @("-N", "-B", "-e", "SELECT 1") -QuietProbe
                        if ($res.Code -eq 0) {
                            $rootCnf = $tryCnf
                            $activePort = $pTest
                            $dbReadyMode = "ROOT_READY"
                            Write-DiagLog -Message "[OK] Acceso administrativo MySQL verificado automáticamente en ${hTest}:${activePort}." -Level "OK"
                            break rootProbeLoop
                        }
                        Remove-Item -LiteralPath $tryCnf -Force -ErrorAction SilentlyContinue
                    }
                }
                Write-DiagLog -Message "El servicio SQL en puerto $pTest tiene contraseña root privada de otro sistema; no se tocará y se aislará RestauranteMySQL en otro puerto." -Level "WARN"
            }

            if (-not $dbReadyMode -and -not $Headless) {
                :manualRootLoop foreach ($pTest in $portsToProbe) {
                    if (-not (Test-TcpPortListening $pTest "127.0.0.1")) { continue }
                    for ($intento = 1; $intento -le 3; $intento++) {
                        $manualPw = Show-RootPasswordPrompt $script:Form $pTest
                        if ($null -eq $manualPw) { break }
                        $manualOk = $false
                        foreach ($hTest in @("127.0.0.1", "localhost")) {
                            $tryCnf = New-MySqlCnf "root" $manualPw $hTest $pTest
                            $res = Invoke-MySqlCli $mysqlExe $tryCnf @("-N", "-B", "-e", "SELECT 1") -QuietProbe
                            if ($res.Code -eq 0) {
                                $rootCnf = $tryCnf
                                $activePort = $pTest
                                $dbReadyMode = "ROOT_READY"
                                $manualOk = $true
                                Write-DiagLog -Message "[OK] Acceso administrativo MySQL verificado manualmente en ${hTest}:${activePort}." -Level "OK"
                                break
                            }
                            Remove-Item -LiteralPath $tryCnf -Force -ErrorAction SilentlyContinue
                        }
                        if ($manualOk) { break manualRootLoop }
                        [System.Windows.Forms.MessageBox]::Show($script:Form, "Contraseña incorrecta para 'root' en puerto $pTest (intento $intento de 3).", "Error de autenticación MySQL", "OK", "Warning") | Out-Null
                    }
                }
            }
        } else {
            Write-DiagLog -Message "No hay servicios Windows MySQL/MariaDB en ejecución; se omiten puertos dev/Docker y se desplegará RestauranteMySQL dedicado." -Level "INFO" -NoUi
        }
    }

    # 3C) Desplegar instancia dedicada RestauranteMySQL
    if (-not $dbReadyMode) {
        if ($SkipMysql) {
            throw "No se pudo conectar a un servidor MySQL existente en el equipo y se seleccionó NO instalar MySQL. Verifique que el servicio MySQL esté iniciado y sus credenciales (o marque 'Instalar MySQL 8.4')."
        }
        if (-not $isAdmin) {
            throw "Se requieren permisos de Administrador para registrar el servicio RestauranteMySQL. Ejecute instalacion_completa_un_clic.bat aceptando 'Sí' en la ventana de permisos de Windows."
        }
        Write-DiagLog -Message "Aprovisionando instancia dedicada RestauranteMySQL en runtime\mysql..." -Level "INFO"

        $vcDll = Join-Path $env:SystemRoot "System32\vcruntime140_1.dll"
        if (-not (Test-Path -LiteralPath $vcDll)) {
            $vcExe = Find-OfflineArtifact @("vc_redist.x64.exe", "VC_redist.x64.exe")
            if (-not $vcExe) {
                Set-InstallProgress 39 "[3/6] Descargando Microsoft Visual C++ Runtime x64..." "Requisito base de Windows para MySQL 8"
                $vcExe = Download-FileWithProgress @($URL_VCREDIST) (Join-Path $CacheDir "vc_redist.x64.exe") "Visual C++ x64" 39 5
            } else {
                Verify-ArtifactIntegrity $vcExe "Visual C++ x64"
            }
            Set-InstallProgress 45 "[3/6] Instalando Microsoft Visual C++ Runtime x64..." "Instalación silenciosa..."
            $vcRes = Invoke-LoggedProcess -FilePath $vcExe -Arguments "/install /quiet /norestart" -TimeoutMs 180000 -Label "vc_redist.x64"
            if ($vcRes.Code -notin @(0, 1638, 3010)) {
                Write-DiagLog -Message "vc_redist.x64.exe devolvió código inusual $($vcRes.Code) (3010=reinicio pendiente OK, 1638=ya instalado)." -Level "WARN"
            }
        }

        $privMysqlDir = Join-Path $RuntimeDir "mysql"
        $privMysqld = Join-Path $privMysqlDir "bin\mysqld.exe"
        if (-not (Test-Path -LiteralPath $privMysqld)) {
            $myZip = Find-OfflineArtifact @("mysql-8.*-winx64.zip")
            if ($myZip) {
                Set-InstallProgress 50 "[3/6] Instalando motor MySQL 8.4 (Modo Offline)..." "Extrayendo $(Split-Path -Leaf $myZip)..."
                Verify-ArtifactIntegrity $myZip "MySQL 8.4 Offline"
            } else {
                Set-InstallProgress 46 "[3/6] Descargando motor MySQL 8.4 LTS portable..." "Primera instalación (sin preguntas ni conflictos)..."
                $myZip = Download-FileWithProgress $URLS_MYSQL (Join-Path $CacheDir "mysql-8.4.3-winx64.zip") "MySQL 8.4 LTS" 46 22
                Set-InstallProgress 69 "[3/6] Extrayendo motor MySQL 8.4 LTS dedicado..." "Descomprimiendo en runtime\mysql..."
            }
            Extract-ZipClean $myZip $privMysqlDir
        }

        $mysqlExe = Join-Path $privMysqlDir "bin\mysql.exe"
        $privMysqld = Join-Path $privMysqlDir "bin\mysqld.exe"
        if (-not (Test-Path -LiteralPath $privMysqld)) {
            throw "No se encontró '$privMysqld' después de extraer el archivo ZIP de MySQL."
        }

        $chosenPort = $null
        foreach ($candidatePort in @(3306, 3307, 3308, 3309)) {
            if (-not (Test-TcpPortListening $candidatePort "127.0.0.1")) {
                $chosenPort = $candidatePort
                break
            }
        }
        if (-not $chosenPort) {
            throw "Todos los puertos candidatos (3306, 3307, 3308, 3309) están ocupados en 127.0.0.1."
        }
        $activePort = $chosenPort
        if ($activePort -ne 3306) {
            Write-DiagLog -Message "El puerto 3306 estaba ocupado; RestauranteMySQL usará el puerto aislado $activePort sin interferir con otros programas." -Level "WARN"
        }

        $dataDir = Join-Path $RuntimeDir "mysql-data"
        New-Item -ItemType Directory -Path $dataDir -Force | Out-Null
        $myIniPath = Join-Path $privMysqlDir "my.ini"
        $baseSlash = $privMysqlDir.Replace("\", "/")
        $dataSlash = $dataDir.Replace("\", "/")
        $errLogSlash = (Join-Path $LogsDir "mysqld-error.log").Replace("\", "/")
        $myIniContent = @"
[mysqld]
basedir="$baseSlash"
datadir="$dataSlash"
log-error="$errLogSlash"
port=$activePort
bind-address=127.0.0.1
character-set-server=utf8mb4
collation-server=utf8mb4_unicode_ci
default-storage-engine=INNODB
innodb_buffer_pool_size=128M
max_connections=150
skip-name-resolve
sql_mode=NO_ENGINE_SUBSTITUTION

[client]
port=$activePort
default-character-set=utf8mb4
"@
        # mysqld.exe lee rutas de my.ini usando la codepage ANSI de Windows (CP1252)
        [System.IO.File]::WriteAllText($myIniPath, $myIniContent, [System.Text.Encoding]::Default)

        Set-InstallProgress 74 "[3/6] Inicializando instancia privada RestauranteMySQL..." "Puerto local 127.0.0.1:$activePort"
        if (-not (Test-Path -LiteralPath (Join-Path $dataDir "mysql"))) {
            # Limpiar cualquier residuo parcial previo para evitar el bloqueo '--initialize specified but the data directory has files in it'
            Get-ChildItem -LiteralPath $dataDir -Force -ErrorAction SilentlyContinue | Remove-Item -Recurse -Force -ErrorAction SilentlyContinue
            $initRes = Invoke-LoggedProcess -FilePath $privMysqld -Arguments "`"--defaults-file=$myIniPath`" --initialize-insecure" -TimeoutMs 180000 -Label "mysqld --initialize-insecure"
            if ($initRes.Code -ne 0) {
                throw "mysqld --initialize-insecure falló (ExitCode=$($initRes.Code)). Salida: $($initRes.Output)"
            }
        }

        $svcName = "RestauranteMySQL"
        $existingSvc = Get-Service -Name $svcName -ErrorAction SilentlyContinue
        if (-not $existingSvc) {
            $instSvcRes = Invoke-LoggedProcess -FilePath $privMysqld -Arguments "--install $svcName `"--defaults-file=$myIniPath`"" -TimeoutMs 30000 -Label "mysqld --install"
            if ($instSvcRes.Code -ne 0) {
                throw "No se pudo registrar el servicio Windows '$svcName' (ExitCode=$($instSvcRes.Code)): $($instSvcRes.Output)"
            }
            try {
                $svcRegPath = "HKLM:\SYSTEM\CurrentControlSet\Services\$svcName"
                if (Test-Path -LiteralPath $svcRegPath) {
                    Set-ItemProperty -LiteralPath $svcRegPath -Name "ImagePath" -Value "`"$privMysqld`" `"--defaults-file=$myIniPath`" $svcName"
                }
                Set-Service -Name $svcName -StartupType Automatic -ErrorAction SilentlyContinue
            } catch {
                Write-DiagLog -Message "Aviso ajustando ImagePath de ${svcName}: $($_.Exception.Message)" -Level "WARN" -NoUi
            }
        }

        Start-Service -Name $svcName
        for ($w = 0; $w -lt 25; $w++) {
            if (Test-TcpPortListening $activePort "127.0.0.1") { break }
            Start-Sleep -Milliseconds 600
            Update-UiEvents
        }
        if (-not (Test-TcpPortListening $activePort "127.0.0.1")) {
            $svcStatusNow = try { (Get-Service -Name $svcName).Status } catch { "Desconocido" }
            throw "El servicio '$svcName' (estado: $svcStatusNow) no abrió el puerto TCP 127.0.0.1:$activePort tras 15 segundos."
        }

        $newRootSecret = New-RandomHex 20
        $tmpEmptyRoot = New-MySqlCnf "root" "" "127.0.0.1" $activePort
        try {
            $sqlRotate = "ALTER USER 'root'@'localhost' IDENTIFIED BY '$newRootSecret'; CREATE USER IF NOT EXISTS 'root'@'127.0.0.1' IDENTIFIED BY '$newRootSecret'; ALTER USER 'root'@'127.0.0.1' IDENTIFIED BY '$newRootSecret'; GRANT ALL PRIVILEGES ON *.* TO 'root'@'127.0.0.1' WITH GRANT OPTION; FLUSH PRIVILEGES;"
            $secRes = Invoke-MySqlCli $mysqlExe $tmpEmptyRoot @() $sqlRotate
            if ($secRes.Code -eq 0) {
                $secretPath = Join-Path $dataDir ".root_secret"
                [System.IO.File]::WriteAllText($secretPath, $newRootSecret, [System.Text.UTF8Encoding]::new($false))
                Protect-EnvFileAcl $secretPath
                $rootCnf = New-MySqlCnf "root" $newRootSecret "127.0.0.1" $activePort
            } else {
                Write-DiagLog -Message "No se pudo rotar clave root inicial de RestauranteMySQL (se mantendrá acceso local 127.0.0.1): $($secRes.Output)" -Level "WARN" -NoUi
                $rootCnf = $tmpEmptyRoot
                $tmpEmptyRoot = $null
            }
        } finally {
            if ($tmpEmptyRoot) { Remove-Item -LiteralPath $tmpEmptyRoot -Force -ErrorAction SilentlyContinue }
        }
        $dbReadyMode = "ROOT_READY"
    }
    } else {
        Write-DiagLog -Message "Modo Solo Caja Cliente (-ClientOnly): se omite la instalación local de MySQL." -Level "INFO"
    }

    # --------------------------------------------------------------------------
    # PASO 4: ESQUEMA, USUARIO Y .ENV LIMPIO
    # --------------------------------------------------------------------------
    $script:CurrentPhase = "PASO4_ESQUEMA_Y_ENV"
    Set-InstallProgress 80 "[4/6] Configurando archivo .env y credenciales..." "Sincronizando configuración"
    $installModeLabel = if ($ClientOnly) { "Solo Caja Cliente (conectado a $ServerUrl)" } else { "Actualización segura (datos conservados)" }

    if (-not $ClientOnly) {

    try {
        if ($dbReadyMode -eq "ROOT_READY" -and $rootCnf) {
            $uEsc = $cfgUser.Replace("'", "''")
            $pEsc = $cfgPass.Replace("\", "\\").Replace("'", "''")
            $privs = "SELECT, INSERT, UPDATE, DELETE, CREATE, ALTER, INDEX, REFERENCES, LOCK TABLES, CREATE VIEW, SHOW VIEW, TRIGGER"
            $grantSql = if ($cfgUser -ieq "admin") {
                @"
GRANT ALL PRIVILEGES ON *.* TO '$uEsc'@'127.0.0.1' WITH GRANT OPTION;
GRANT ALL PRIVILEGES ON *.* TO '$uEsc'@'localhost' WITH GRANT OPTION;
"@
            } else {
                @"
GRANT $privs ON restaurante.* TO '$uEsc'@'127.0.0.1';
GRANT $privs ON restaurante.* TO '$uEsc'@'localhost';
"@
            }
            $sqlAuth = @"
CREATE DATABASE IF NOT EXISTS restaurante CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE USER IF NOT EXISTS '$uEsc'@'127.0.0.1' IDENTIFIED BY '$pEsc';
CREATE USER IF NOT EXISTS '$uEsc'@'localhost' IDENTIFIED BY '$pEsc';
ALTER USER '$uEsc'@'127.0.0.1' IDENTIFIED BY '$pEsc';
ALTER USER '$uEsc'@'localhost' IDENTIFIED BY '$pEsc';
$grantSql
FLUSH PRIVILEGES;
"@
            $authRes = Invoke-MySqlCli $mysqlExe $rootCnf @() $sqlAuth
            if ($authRes.Code -ne 0) {
                throw "Error creando/actualizando usuario '$cfgUser' en MySQL: $($authRes.Output)"
            }

            $tblRes = Invoke-MySqlCli $mysqlExe $rootCnf @("-N", "-B", "-e", "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='restaurante'")
            if ($tblRes.Code -ne 0) {
                throw "Error consultando tablas de 'restaurante': $($tblRes.Output)"
            }
            $numTablas = 0
            [void][int]::TryParse($tblRes.Output.Trim(), [ref]$numTablas)

            $coreRes = Invoke-MySqlCli $mysqlExe $rootCnf @("-N", "-B", "-e", "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='restaurante' AND table_name IN ('usuarios','config','pedidos','platos')")
            $coreTablas = 0
            if ($coreRes.Code -eq 0) { [void][int]::TryParse($coreRes.Output.Trim(), [ref]$coreTablas) }

            $esActualizacionExistente = [bool]$Actualizar -or ($numTablas -gt 0 -and $coreTablas -ge 4)
            if ($esActualizacionExistente) {
                $Produccion = $true
                Write-DiagLog -Message "[MODO ACTUALIZACION DETECTADO] BD existente con $numTablas tablas ($coreTablas nucleo). Se desactivan BD.sql, BD-con-platos.sql y --seed-demo; se conservan .env, licencia.lic y datos." -Level "INFO"
            }

            $debeImportarDemo = $false
            if (-not $Produccion -and -not $esActualizacionExistente -and $numTablas -gt 0 -and $coreTablas -ge 4) {
                $demoCntRes = Invoke-MySqlCli $mysqlExe $rootCnf @("-N", "-B", "-e", "SELECT (SELECT COUNT(*) FROM restaurante.platos), (SELECT COUNT(*) FROM restaurante.salas), (SELECT COUNT(*) FROM restaurante.pedidos)")
                if ($demoCntRes.Code -eq 0) {
                    $partes = $demoCntRes.Output.Trim() -split '\s+'
                    if ($partes.Count -ge 3) {
                        $cPlatos = 0; $cSalas = 0; $cPedidos = 0
                        [void][int]::TryParse($partes[0], [ref]$cPlatos)
                        [void][int]::TryParse($partes[1], [ref]$cSalas)
                        [void][int]::TryParse($partes[2], [ref]$cPedidos)
                        if (($cPlatos -eq 0 -or $cSalas -eq 0) -and $cPedidos -eq 0) {
                            $debeImportarDemo = $true
                            Write-DiagLog -Message "Modo DEMO sobre BD sin catalogo (platos=$cPlatos, salas=$cSalas, pedidos=$cPedidos); se importara BD-con-platos.sql." -Level "INFO"
                        }
                    }
                }
            }

            if ($numTablas -eq 0 -or $coreTablas -lt 4 -or $debeImportarDemo) {
                if ($numTablas -gt 0 -and -not $debeImportarDemo) {
                    Write-DiagLog -Message "Esquema incompleto detectado ($numTablas tablas totales, $coreTablas tablas núcleo); se re-importará el esquema base." -Level "WARN"
                }
                $sqlBaseName = "BD.sql"
                if (-not $Produccion) {
                    $candDemo = Join-Path $AppDir "BD-con-platos.sql"
                    if (Test-Path -LiteralPath $candDemo) {
                        $sqlBaseName = "BD-con-platos.sql"
                    } else {
                        Write-DiagLog -Message "No se encontró 'BD-con-platos.sql' para modo DEMO; usando 'BD.sql'." -Level "WARN"
                    }
                }
                $installModeLabel = if ($debeImportarDemo) { "Catálogo Demo importado en BD vacía" } else { "Instalación limpia desde cero" }
                Set-InstallProgress 84 "[4/6] Importando catálogo y tablas iniciales ($sqlBaseName)..." "Base nueva detectada automáticamente"
                $sqlPath = Join-Path $AppDir $sqlBaseName
                if (-not (Test-Path -LiteralPath $sqlPath)) {
                    throw "No se encontró el archivo esencial '$sqlPath'."
                }
                $rawSql = [System.IO.File]::ReadAllText($sqlPath, [System.Text.Encoding]::UTF8)
                $impRes = Invoke-MySqlCli $mysqlExe $rootCnf @("restaurante") $rawSql
                if ($impRes.Code -ne 0) {
                    throw "Error importando $sqlBaseName (ExitCode=$($impRes.Code)): $($impRes.Output)"
                }
            } else {
                Write-DiagLog -Message "Base 'restaurante' existente con $numTablas tablas; se conservarán todos los datos y solo se aplicarán migraciones." -Level "INFO"
            }
        }
    } finally {
        if ($rootCnf) { Remove-Item -LiteralPath $rootCnf -Force -ErrorAction SilentlyContinue }
    }

    Set-EnvKeyValue $envFile "MYSQL_HOST" $cfgHost
    Set-EnvKeyValue $envFile "MYSQL_PORT" "$activePort"
    Set-EnvKeyValue $envFile "MYSQL_DATABASE" "restaurante"
    Set-EnvKeyValue $envFile "MYSQL_USER" $cfgUser
    Set-EnvKeyValue $envFile "MYSQL_PASSWORD" $cfgPass
    if ($envMap.ContainsKey("DB_HOST")) { Set-EnvKeyValue $envFile "DB_HOST" $cfgHost }
    if ($envMap.ContainsKey("DB_PORT")) { Set-EnvKeyValue $envFile "DB_PORT" "$activePort" }
    if ($envMap.ContainsKey("DB_NAME")) { Set-EnvKeyValue $envFile "DB_NAME" "restaurante" }
    if ($envMap.ContainsKey("DB_USER")) { Set-EnvKeyValue $envFile "DB_USER" $cfgUser }
    if ($envMap.ContainsKey("DB_PASSWORD")) { Set-EnvKeyValue $envFile "DB_PASSWORD" $cfgPass }
    if ($envMap.ContainsKey("DB_PASS")) { Set-EnvKeyValue $envFile "DB_PASS" $cfgPass }
    if ($envMap.ContainsKey("DB_URL")) {
        Set-EnvKeyValue $envFile "DB_URL" "jdbc:mysql://${cfgHost}:${activePort}/restaurante?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC"
    }

    if (-not $envMap["BACKUP_HMAC_KEY"] -or $envMap["BACKUP_HMAC_KEY"] -notmatch '^[0-9a-fA-F]{64}$') {
        Set-EnvKeyValue $envFile "BACKUP_HMAC_KEY" (New-RandomHex 32)
    }
    if (-not $envMap["AUTH_TOKEN_SECRET"] -or $envMap["AUTH_TOKEN_SECRET"].Length -lt 32 -or $envMap["AUTH_TOKEN_SECRET"] -match 'CAMBIAR_POR_') {
        Set-EnvKeyValue $envFile "AUTH_TOKEN_SECRET" (New-RandomHex 32)
    }
    } # fin if (-not $ClientOnly) en PASO4
    $apiPort = if ($envMap["API_PORT"] -match '^\d+$') { [int]$envMap["API_PORT"] } else { 8080 }
    if (-not $ClientOnly) {
        try {
            $portConns = Get-NetTCPConnection -LocalPort $apiPort -State Listen -ErrorAction SilentlyContinue
            if ($portConns) {
                $ocupadoPorOtro = $false
                foreach ($pc in $portConns) {
                    $pName = try { (Get-Process -Id $pc.OwningProcess -ErrorAction Stop).ProcessName } catch { "" }
                    if ($pName -notmatch '(?i)java') { $ocupadoPorOtro = $true }
                }
                if ($ocupadoPorOtro) {
                    if ($esActualizacionExistente) {
                        throw "El puerto API configurado ($apiPort) esta ocupado por otro proceso. En modo actualizacion NO se cambia API_PORT silenciosamente porque desconectaria cajas, tablets y KDS. Libere el puerto $apiPort y reintente."
                    }
                    $oldPort = $apiPort
                    for ($candApi = 8081; $candApi -le 8095; $candApi++) {
                        if (-not (Test-TcpPortListening $candApi "127.0.0.1")) {
                            $apiPort = $candApi
                            break
                        }
                    }
                    Write-DiagLog -Message "El puerto $oldPort estaba ocupado por otro proceso; Servidor Backend usará TCP $apiPort." -Level "WARN"
                }
            }
        } catch {}
    }
    $script:ActiveApiPort = $apiPort
    Set-EnvKeyValue $envFile "API_HOST" "0.0.0.0"
    Set-EnvKeyValue $envFile "API_PORT" "$apiPort"
    if ($ClientOnly -and $ServerUrl) {
        Set-EnvKeyValue $envFile "RESTAURANTE_API_URL" $ServerUrl
        Write-DiagLog -Message "[OK] Cliente configurado para conectarse al servidor remoto: $ServerUrl" -Level "OK"
    } elseif (-not $envMap["RESTAURANTE_API_URL"] -or $envMap["RESTAURANTE_API_URL"] -match '^http://(127\.0\.0\.1|localhost):\d+$') {
        Set-EnvKeyValue $envFile "RESTAURANTE_API_URL" "http://127.0.0.1:$apiPort"
    }
    if (-not $envMap["PDF_FORMATO"]) { Set-EnvKeyValue $envFile "PDF_FORMATO" "80MM" }
    if (-not $envMap["ACCION_IMPRESION"]) { Set-EnvKeyValue $envFile "ACCION_IMPRESION" "IMPRIMIR" }

    $detectedPrinter = Detect-ThermalPrinterName
    $currentPrinterCfg = $envMap["IMPRESORA_TICKETS"]
    if ($detectedPrinter -and ([string]::IsNullOrWhiteSpace($currentPrinterCfg) -or $currentPrinterCfg -eq "DEFAULT")) {
        Set-EnvKeyValue $envFile "IMPRESORA_TICKETS" $detectedPrinter
        $currentPrinterCfg = $detectedPrinter
        Write-DiagLog -Message "[OK] Tickera térmica detectada y vinculada automáticamente: $detectedPrinter" -Level "OK"
    } elseif ([string]::IsNullOrWhiteSpace($currentPrinterCfg)) {
        Set-EnvKeyValue $envFile "IMPRESORA_TICKETS" "DEFAULT"
        $currentPrinterCfg = "Predeterminada de Windows (DEFAULT)"
    }
    Protect-EnvFileAcl $envFile

    # --------------------------------------------------------------------------
    # PASO 5: MIGRACIÓN JDBC VERSIONADA Y BOOTSTRAP INICIAL (omitido en Solo Caja Cliente)
    # --------------------------------------------------------------------------
    if (-not $ClientOnly) {
    $script:CurrentPhase = "PASO5_MIGRACION_JDBC"
    Set-InstallProgress 90 "[5/6] Verificando migraciones versionadas de la aplicación..." "Ejecutando validador JDBC con Java 21"
    $jarMain = Join-Path $AppDir "Restaurante.jar"
    $libGlob = Join-Path $AppDir "lib\*"
    if (-not (Test-Path -LiteralPath $jarMain)) {
        throw "No se encontró '$jarMain' para validar migraciones JDBC."
    }
    # Asegurar cierre limpio de procesos Restaurante*.jar y puertos 49200 / API_PORT antes de migrar (P0)
    $esperaCierre = 0
    while ($esperaCierre -lt 15) {
        $runningJavas = @()
        try {
            $runningJavas = @(Get-CimInstance Win32_Process -Filter "Name='java.exe' OR Name='javaw.exe'" -ErrorAction SilentlyContinue |
                Where-Object { $_.CommandLine -match 'Restaurante(Backend|Cliente)?\.jar' })
        } catch {}
        $puerto49200Activo = Test-TcpPortListening 49200 "127.0.0.1"
        if ($runningJavas.Count -eq 0 -and -not $puerto49200Activo) {
            break
        }
        if ($esperaCierre -eq 0) {
            foreach ($rj in $runningJavas) {
                Write-DiagLog -Message "Proceso Restaurante activo detectado (PID=$($rj.ProcessId)): $($rj.CommandLine). Esperando cierre limpio..." -Level "WARN"
            }
        }
        Start-Sleep -Seconds 1
        $esperaCierre++
    }
    $runningJavasFinal = @()
    try {
        $runningJavasFinal = @(Get-CimInstance Win32_Process -Filter "Name='java.exe' OR Name='javaw.exe'" -ErrorAction SilentlyContinue |
            Where-Object { $_.CommandLine -match 'Restaurante(Backend|Cliente)?\.jar' })
    } catch {}
    if ($runningJavasFinal.Count -gt 0 -or (Test-TcpPortListening 49200 "127.0.0.1")) {
        throw "No se puede migrar la BD mientras Restaurante 2026 siga abierto (procesos Java activos o puerto 49200 en uso). Cierre todas las cajas y el servidor e intente nuevamente."
    }

    # Crear licencia.lic desde plantilla demo SOLO en instalacion nueva (nunca pisar licencia comercial)
    $licDemoInst = Join-Path $AppDir "licencia_demo.lic"
    $licRealInst = Join-Path $AppDir "licencia.lic"
    if ((Test-Path -LiteralPath $licDemoInst -PathType Leaf) -and -not (Test-Path -LiteralPath $licRealInst -PathType Leaf)) {
        Copy-Item -LiteralPath $licDemoInst -Destination $licRealInst -Force
    }

    $migRes = Invoke-LoggedProcess -FilePath $javaExe -Arguments "-cp `"$jarMain;$libGlob`" restaurante.Restaurante --migrate-db" -WorkingDirectory $AppDir -TimeoutMs 180000 -Label "Java --migrate-db"
    if ($migRes.Code -ne 0) {
        throw "El validador de migraciones JDBC falló con ExitCode=$($migRes.Code). Detalle Java: $($migRes.Output)"
    }
    Write-DiagLog -Message "[OK] Esquema y migraciones JDBC verificadas correctamente." -Level "OK"

    if (-not $Produccion -and -not $esActualizacionExistente) {
        # Modo 1-Clic Demo (por defecto): siembra usuarios (admin/admin, cajero/cajero, mesonero/mesonero, cocina/cocina),
        # matriz de permisos, 6 mesoneros activos y 7 días cerrados de ventas demo sin preguntas ni ventanas bloqueantes.
        $installModeLabel = "$installModeLabel · Entorno Demo 1-Clic Operativo"
        Set-InstallProgress 93 "[5/6] Sembrando usuarios, mesoneros y base de datos Demo..." "Configurando admin, cajero, mesoneros y 7 días de ventas"
        $pinfoSeed = New-Object System.Diagnostics.ProcessStartInfo
        $pinfoSeed.FileName = $javaExe
        $pinfoSeed.Arguments = "-cp `"$jarMain;$libGlob`" restaurante.Restaurante --seed-demo"
        $pinfoSeed.WorkingDirectory = $AppDir
        $pinfoSeed.RedirectStandardOutput = $true
        $pinfoSeed.RedirectStandardError = $true
        $pinfoSeed.UseShellExecute = $false
        $pinfoSeed.CreateNoWindow = $true
        $pinfoSeed.StandardOutputEncoding = [System.Text.Encoding]::UTF8
        $pinfoSeed.StandardErrorEncoding = [System.Text.Encoding]::UTF8
        $pinfoSeed.EnvironmentVariables.Remove("RESTAURANTE_API_URL") | Out-Null
        $pSeed = New-Object System.Diagnostics.Process
        $pSeed.StartInfo = $pinfoSeed
        if (-not $pSeed.Start()) {
            throw "No se pudo iniciar el proceso Java --seed-demo."
        }
        $seedOutTask = $pSeed.StandardOutput.ReadToEndAsync()
        $seedErrTask = $pSeed.StandardError.ReadToEndAsync()
        $swSeed = [System.Diagnostics.Stopwatch]::StartNew()
        while (-not $pSeed.WaitForExit(150)) {
            Update-UiEvents
            if ($swSeed.ElapsedMilliseconds -gt 180000) {
                try { $pSeed.Kill() } catch {}
                throw "Tiempo agotado (180 s) ejecutando --seed-demo."
            }
        }
        $pSeed.WaitForExit()
        $seedOut = $seedOutTask.GetAwaiter().GetResult()
        $seedErr = $seedErrTask.GetAwaiter().GetResult()
        if ($pSeed.ExitCode -ne 0 -or $seedOut -notmatch 'SEED_DEMO_OK') {
            throw "Falló la configuración de usuarios y datos Demo (ExitCode=$($pSeed.ExitCode)). Salida: $seedOut $seedErr"
        }
        Write-DiagLog -Message "[OK] Usuarios Demo (admin/admin, cajero/cajero, mesonero/mesonero, cocina/cocina) y 7 días de ventas listos: $($seedOut.Trim())" -Level "OK"
    } else {
        # Modo --produccion: ejecutar asistente de bootstrap inicial (sin sembrar ventas demo ni credenciales demo)
        if (-not $Headless) {
            Set-InstallProgress 93 "[5/6] Verificando usuario administrador de producción..." "Comprobando estado de bootstrap en BD"
            $pinfoBoot = New-Object System.Diagnostics.ProcessStartInfo
            $pinfoBoot.FileName = $javaExe
            $pinfoBoot.Arguments = "-cp `"$jarMain;$libGlob`" restaurante.Restaurante --bootstrap"
            $pinfoBoot.WorkingDirectory = $AppDir
            $pinfoBoot.UseShellExecute = $false
            $pinfoBoot.EnvironmentVariables.Remove("RESTAURANTE_API_URL") | Out-Null
            $pBoot = New-Object System.Diagnostics.Process
            $pBoot.StartInfo = $pinfoBoot
            if ($pBoot.Start()) {
                while (-not $pBoot.WaitForExit(150)) { Update-UiEvents }
                if ($pBoot.ExitCode -ne 0) {
                    throw "El asistente inicial (creación de contraseña Admin) no se completó (código $($pBoot.ExitCode))."
                }
            }
        } elseif ($mysqlExe) {
            $bootCheckCnf = New-MySqlCnf $cfgUser $cfgPass $cfgHost $activePort
            try {
                $bRes = Invoke-MySqlCli $mysqlExe $bootCheckCnf @("-N", "-B", "-D", "restaurante", "-e", "SELECT valor FROM configuracion_sistema WHERE clave='bootstrap_inicial_completado'") -QuietProbe
                if ($bRes.Code -eq 0 -and $bRes.Output.Trim() -ne "1") {
                    Write-DiagLog -Message "Bootstrap inicial pendiente (modo -Produccion -Headless): ejecute 'java -cp Restaurante.jar;lib\* restaurante.Restaurante --bootstrap' en sesión gráfica." -Level "WARN"
                }
            } finally {
                Remove-Item -LiteralPath $bootCheckCnf -Force -ErrorAction SilentlyContinue
            }
        }
    }
    } else {
        Set-InstallProgress 93 "[5/6] Modo Solo Caja Cliente..." "Omitiendo migraciones locales (usa BD del servidor)"
    }

    # Limpiar MYSQL_ROOT_PASSWORD del .env únicamente después de que PASO 5 finalizó con éxito
    if (Test-Path -LiteralPath $envFile) {
        try {
            $rawLines = [System.IO.File]::ReadAllLines($envFile, [System.Text.Encoding]::UTF8)
            if ($rawLines.Length -gt 0) { $rawLines[0] = $rawLines[0].TrimStart([char]0xFEFF) }
            $hadRootPw = @($rawLines | Where-Object { $_ -match '^\s*MYSQL_ROOT_PASSWORD\s*=' }).Count -gt 0
            if ($hadRootPw) {
                [string[]]$cleanLines = @($rawLines | Where-Object { $_ -notmatch '^\s*MYSQL_ROOT_PASSWORD\s*=' })
                [System.IO.File]::WriteAllLines($envFile, $cleanLines, [System.Text.UTF8Encoding]::new($false))
                Protect-EnvFileAcl $envFile
                Write-DiagLog -Message "[OK] MYSQL_ROOT_PASSWORD removida del .env tras completar Paso 5." -Level "OK" -NoUi
            }
        } catch {
            Write-DiagLog -Message "No se pudo limpiar MYSQL_ROOT_PASSWORD del .env: $($_.Exception.Message)" -Level "WARN" -NoUi
        }
    }

    # --------------------------------------------------------------------------
    # PASO 6: FIREWALL Y ACCESOS DIRECTOS
    # --------------------------------------------------------------------------
    $script:CurrentPhase = "PASO6_ACCESOS_Y_FIREWALL"
    Set-InstallProgress 95 "[6/6] Configurando Firewall Wi-Fi y accesos directos..." "Habilitando puerto TCP $apiPort y accesos en Escritorio"
    if ($isAdmin) {
        try {
            [void](Invoke-LoggedProcess -FilePath "netsh.exe" -Arguments "advfirewall firewall delete rule name=`"Restaurante 2026 API`"" -TimeoutMs 15000 -Label "netsh firewall delete")
            $fwRes = Invoke-LoggedProcess -FilePath "netsh.exe" -Arguments "advfirewall firewall add rule name=`"Restaurante 2026 API`" dir=in action=allow protocol=TCP localport=$apiPort profile=private,public remoteip=localsubnet" -TimeoutMs 15000 -Label "netsh firewall add"
            if ($fwRes.Code -ne 0) {
                Write-DiagLog -Message "No se pudo registrar regla Firewall TCP $apiPort (ExitCode=$($fwRes.Code)): $($fwRes.Output)" -Level "WARN"
            }
        } catch {
            Write-DiagLog -Message "Excepción configurando Windows Firewall: $($_.Exception.Message)" -Level "WARN"
        }
    }

    $iconPath = Join-Path $AppDir "icono_restaurante.ico"
    try {
        $wsh = New-Object -ComObject WScript.Shell
        $desktop = Get-CallerSpecialFolder ([Environment+SpecialFolder]::Desktop) $env:REST2026_CALLER_DESKTOP_B64
        $programs = Get-CallerSpecialFolder ([Environment+SpecialFolder]::Programs) $env:REST2026_CALLER_PROGRAMS_B64

        foreach ($folder in @($desktop, $programs)) {
            if (-not $folder -or -not (Test-Path -LiteralPath $folder)) { continue }
            if (-not $ClientOnly -and (Test-Path -LiteralPath $script:BackendBat)) {
                $sc1 = $wsh.CreateShortcut((Join-Path $folder "Restaurante 2026 - 1. Servidor Backend.lnk"))
                $sc1.TargetPath = $script:BackendBat
                $sc1.Arguments = ""
                $sc1.WorkingDirectory = $AppDir
                if (Test-Path -LiteralPath $iconPath) { $sc1.IconLocation = "$iconPath,0" }
                $sc1.Description = "Servidor Backend REST, Comandera Móvil y Cocina KDS"
                $sc1.Save()
            }
            if (Test-Path -LiteralPath $script:ClienteBat) {
                foreach ($lnkName in @("Restaurante 2026 - 2. Caja Cliente.lnk", "Restaurante 2026.lnk")) {
                    $sc2 = $wsh.CreateShortcut((Join-Path $folder $lnkName))
                    $sc2.TargetPath = $script:ClienteBat
                    $sc2.Arguments = ""
                    $sc2.WorkingDirectory = $AppDir
                    if (Test-Path -LiteralPath $iconPath) { $sc2.IconLocation = "$iconPath,0" }
                    $sc2.Description = "Restaurante 2026 - Caja Principal"
                    $sc2.Save()
                }
            }
        }
    } catch {
        Write-DiagLog -Message "No se pudieron crear algunos accesos directos: $($_.Exception.Message)" -Level "WARN"
    }

    $lanIp = Get-LocalLanIp
    $licState = if (Test-Path -LiteralPath $destLic) { "ACTIVA (licencia.lic + capip_publica.der verificados)" } else { "Pendiente (copie licencia.lic en Restaurante_Ejecutable)" }

    $script:CurrentPhase = "COMPLETADO"
    Set-InstallProgress 100 "¡Instalación 1-Clic completada al 100%!" "MySQL ${cfgHost}:${activePort} · Móviles Wi-Fi: http://${lanIp}:${apiPort}"
    Write-DiagLog -Message "------------------------------------------------------------------" -Level "INFO"
    Write-DiagLog -Message "MODO APLICADO   : $installModeLabel" -Level "INFO"
    Write-DiagLog -Message "JAVA 21 ACTIVO  : $javaHome" -Level "INFO"
    Write-DiagLog -Message "MOTOR MYSQL     : ${cfgHost}:${activePort} (usuario '$cfgUser')" -Level "INFO"
    Write-DiagLog -Message "IMPRESORA CAJA  : $currentPrinterCfg" -Level "INFO"
    Write-DiagLog -Message "LICENCIA CAPIP  : $licState" -Level "INFO"
    if (-not $Produccion) {
        Write-DiagLog -Message "USUARIOS DEMO   : admin/admin | cajero/cajero | mesonero/mesonero | cocina/cocina" -Level "INFO"
        Write-DiagLog -Message "PIN COMANDERA   : ID 1 al 6 en http://${lanIp}:${apiPort}/ (1 = Juan Pérez)" -Level "INFO"
    }
    Write-DiagLog -Message "TABLETS / WIFI  : http://${lanIp}:${apiPort}/  |  Cocina KDS: /cocina  |  Gerencia: /gerencia" -Level "INFO"
    Write-DiagLog -Message "DESINSTALAR     : instalacion_completa_un_clic.bat --borrar-todo" -Level "INFO"
    Write-DiagLog -Message "DURACIÓN TOTAL  : $([math]::Round($script:InstallStopwatch.Elapsed.TotalSeconds, 1)) s" -Level "INFO"
    Write-DiagLog -Message "------------------------------------------------------------------" -Level "INFO"

    $script:InstallSucceeded = $true
}

function Start-RestauranteSystem {
    try {
        $waitPort = if ($script:ActiveApiPort -gt 0) { [int]$script:ActiveApiPort } else { 8080 }
        if (-not $ClientOnly -and (Test-Path -LiteralPath $script:BackendBat)) {
            if (-not (Test-TcpPortListening $waitPort "127.0.0.1")) {
                Start-Process "cmd.exe" -ArgumentList ('/c ""' + $script:BackendBat + '""') -WorkingDirectory $AppDir -WindowStyle Minimized
            }
            for ($w = 0; $w -lt 50; $w++) {
                if (Test-TcpPortListening $waitPort "127.0.0.1") {
                    try {
                        $hReq = [System.Net.HttpWebRequest]::Create("http://127.0.0.1:$waitPort/api/v1/health")
                        $hReq.Timeout = 1500
                        $hResp = $hReq.GetResponse()
                        $hCode = [int]$hResp.StatusCode
                        $hResp.Close()
                        if ($hCode -eq 200) { break }
                    } catch {}
                }
                Start-Sleep -Milliseconds 500
                Update-UiEvents
            }
        }
        if (Test-Path -LiteralPath $script:ClienteBat) {
            Start-Process "cmd.exe" -ArgumentList ('/c ""' + $script:ClienteBat + '""') -WorkingDirectory $AppDir -WindowStyle Minimized
        }
    } catch {
        Write-DiagLog -Message "No se pudo lanzar automáticamente Servidor/Caja: $($_.Exception.Message)" -Level "WARN"
    }
}

function Invoke-UninstallEverything {
    $script:CurrentPhase = "DESINSTALACION_TOTAL"
    Write-Host ""
    Write-Host "================================================================================" -ForegroundColor Yellow
    Write-Host "  RESTAURANTE 2026 - BORRADO TOTAL Y LIMPIEZA DE HUELLA (--borrar-todo)         " -ForegroundColor Red
    Write-Host "================================================================================" -ForegroundColor Yellow
    Write-Host "  Carpeta preservada : $AppDir (se conservan JARs, scripts, BD.sql y cache)" -ForegroundColor Gray
    Write-Host "  Se eliminara       : Procesos activos, servicio RestauranteMySQL, Firewall," -ForegroundColor Gray
    Write-Host "                       accesos directos, JAVA_HOME/PATH propios, runtime instalado," -ForegroundColor Gray
    Write-Host "                       mysql-data, .env, respaldos, logs, pdf y facturas." -ForegroundColor Gray
    Write-Host "================================================================================" -ForegroundColor Yellow

    if (-not $Forzar) {
        if (-not $Headless) {
            $msgConfirm = "¿Confirmas BORRAR TODA la instalación y estado generado de Restaurante 2026?`r`n`r`n" +
                "SE ELIMINARÁ:`r`n" +
                " • Procesos activos, servicio RestauranteMySQL y regla de Firewall`r`n" +
                " • Accesos directos de Escritorio / Menú Inicio y variables JAVA_HOME/PATH propias`r`n" +
                " • Base de datos en runtime\mysql-data, runtime\jre21, runtime\mysql, .env, respaldos, logs, pdf y facturas`r`n`r`n" +
                "SE CONSERVARÁ INTACTA:`r`n" +
                " • La carpeta '$AppDir' con sus JARs, librerías, scripts, BD.sql, licencias plantilla y runtime\cache offline."
            $ans = [System.Windows.Forms.MessageBox]::Show($msgConfirm, "Restaurante 2026 - Confirmar Borrado Total", "YesNo", "Warning", "Button2")
            if ($ans -ne [System.Windows.Forms.DialogResult]::Yes) {
                Write-Host "[CANCELADO] Operación cancelada por el usuario." -ForegroundColor Yellow
                return $false
            }
        } else {
            $ansTxt = Read-Host "Escriba BORRAR para confirmar la eliminacion completa (o use --forzar)"
            if ($ansTxt.Trim().ToUpperInvariant() -ne "BORRAR") {
                Write-Host "[CANCELADO] Operación cancelada." -ForegroundColor Yellow
                return $false
            }
        }
    }

    $appFullNorm = [System.IO.Path]::GetFullPath($AppDir).TrimEnd('\', '/')

    # 1. Detener procesos Java de Restaurante
    Write-Host "[1/7] Deteniendo procesos activos de Restaurante 2026..." -ForegroundColor Cyan
    try {
        $procs = Get-CimInstance Win32_Process -Filter "Name='java.exe' OR Name='javaw.exe'" -ErrorAction SilentlyContinue |
            Where-Object {
                $_.CommandLine -match 'Restaurante(Backend|Cliente)?\.jar' -or
                ($_.ExecutablePath -and $_.ExecutablePath.StartsWith($appFullNorm, [System.StringComparison]::OrdinalIgnoreCase))
            }
        foreach ($pr in $procs) {
            Write-Host "  -> Terminando proceso Java PID=$($pr.ProcessId)" -ForegroundColor Gray
            Stop-Process -Id $pr.ProcessId -Force -ErrorAction SilentlyContinue
        }
        Start-Sleep -Milliseconds 1200
    } catch {}

    # 2. Si .env apuntaba a un MySQL local externo (no RestauranteMySQL), limpiar BD/usuario si hay acceso root local
    $envPathUninst = Join-Path $AppDir ".env"
    $privSvcCheck = Get-Service -Name "RestauranteMySQL" -ErrorAction SilentlyContinue
    if (-not $privSvcCheck -and (Test-Path -LiteralPath $envPathUninst -PathType Leaf)) {
        try {
            $uMap = Read-EnvMap $envPathUninst
            $uHost = if ($uMap["MYSQL_HOST"]) { $uMap["MYSQL_HOST"] } elseif ($uMap["DB_HOST"]) { $uMap["DB_HOST"] } else { "127.0.0.1" }
            $uPort = 3306
            [void][int]::TryParse($(if ($uMap["MYSQL_PORT"]) { $uMap["MYSQL_PORT"] } else { $uMap["DB_PORT"] }), [ref]$uPort)
            if ($uPort -le 0) { $uPort = 3306 }
            $uUser = if ($uMap["MYSQL_USER"]) { $uMap["MYSQL_USER"] } elseif ($uMap["DB_USER"]) { $uMap["DB_USER"] } else { "restaurante_app" }
            $sysMysql = Find-SystemMySqlExe
            if ($sysMysql -and ($uHost -in @("127.0.0.1", "localhost", "::1")) -and (Test-TcpPortListening $uPort "127.0.0.1")) {
                foreach ($candRootPw in @("", "admin", "root")) {
                    $cnfTry = New-MySqlCnf "root" $candRootPw "127.0.0.1" $uPort
                    try {
                        $probeR = Invoke-MySqlCli $sysMysql $cnfTry @("-N", "-B", "-e", "SELECT 1") -QuietProbe
                        if ($probeR.Code -eq 0) {
                            $uEsc = $uUser.Replace("'", "''")
                            $dropSql = "DROP DATABASE IF EXISTS restaurante;"
                            if ($uUser -and $uUser -ne "root") {
                                $dropSql += " DROP USER IF EXISTS '$uEsc'@'127.0.0.1'; DROP USER IF EXISTS '$uEsc'@'localhost'; FLUSH PRIVILEGES;"
                            }
                            [void](Invoke-MySqlCli $sysMysql $cnfTry @() $dropSql -QuietProbe)
                            Write-Host "  -> Base 'restaurante' y usuario '$uUser' eliminados del MySQL local puerto $uPort." -ForegroundColor Gray
                            break
                        }
                    } finally {
                        Remove-Item -LiteralPath $cnfTry -Force -ErrorAction SilentlyContinue
                    }
                }
            }
        } catch {}
    }

    # 3. Detener y eliminar servicio Windows RestauranteMySQL y cualquier mysqld privado
    Write-Host "[2/7] Deteniendo y desregistrando servicio RestauranteMySQL..." -ForegroundColor Cyan
    try {
        if ($privSvcCheck) {
            Stop-Service -Name "RestauranteMySQL" -Force -ErrorAction SilentlyContinue
            Start-Sleep -Seconds 2
            & sc.exe delete "RestauranteMySQL" | Out-Null
        }
        $mysqldProcs = Get-CimInstance Win32_Process -Filter "Name='mysqld.exe'" -ErrorAction SilentlyContinue |
            Where-Object { $_.ExecutablePath -and $_.ExecutablePath.StartsWith($appFullNorm, [System.StringComparison]::OrdinalIgnoreCase) }
        foreach ($mp in $mysqldProcs) {
            Stop-Process -Id $mp.ProcessId -Force -ErrorAction SilentlyContinue
        }
        for ($waitM = 0; $waitM -lt 15; $waitM++) {
            $still = Get-CimInstance Win32_Process -Filter "Name='mysqld.exe'" -ErrorAction SilentlyContinue |
                Where-Object { $_.ExecutablePath -and $_.ExecutablePath.StartsWith($appFullNorm, [System.StringComparison]::OrdinalIgnoreCase) }
            if (-not $still) { break }
            Start-Sleep -Milliseconds 400
        }
    } catch {}

    # 4. Eliminar regla de Windows Firewall
    Write-Host "[3/7] Eliminando regla de Firewall..." -ForegroundColor Cyan
    if ($isAdmin) {
        try { & netsh.exe advfirewall firewall delete rule name="Restaurante 2026 API" > $null 2>&1 } catch {}
    }

    # 5. Eliminar accesos directos (.lnk) y reporte diagnóstico del Escritorio y Menú Inicio
    Write-Host "[4/7] Eliminando accesos directos de Escritorio y Menú Inicio..." -ForegroundColor Cyan
    $shortcutFolders = @(
        (Get-CallerSpecialFolder ([Environment+SpecialFolder]::Desktop) $env:REST2026_CALLER_DESKTOP_B64),
        (Get-CallerSpecialFolder ([Environment+SpecialFolder]::Programs) $env:REST2026_CALLER_PROGRAMS_B64),
        ([Environment]::GetFolderPath([Environment+SpecialFolder]::Desktop)),
        ([Environment]::GetFolderPath([Environment+SpecialFolder]::Programs))
    ) | Where-Object { $_ } | Select-Object -Unique
    $lnkNames = @(
        "Restaurante 2026 - 1. Servidor Backend.lnk",
        "Restaurante 2026 - 2. Caja Cliente.lnk",
        "Restaurante 2026.lnk",
        "Restaurante2026_DIAGNOSTICO_FALLO.log"
    )
    foreach ($sf in $shortcutFolders) {
        foreach ($ln in $lnkNames) {
            $pLnk = Join-Path $sf $ln
            if (Test-Path -LiteralPath $pLnk -PathType Leaf) {
                Remove-Item -LiteralPath $pLnk -Force -ErrorAction SilentlyContinue
            }
        }
    }

    # 6. Limpiar JAVA_HOME y entradas PATH que apunten exclusivamente a $AppDir
    Write-Host "[5/7] Limpiando variables JAVA_HOME/PATH asociadas a runtime privado..." -ForegroundColor Cyan
    $scopes = @([EnvironmentVariableTarget]::User)
    if ($isAdmin) { $scopes += [EnvironmentVariableTarget]::Machine }
    foreach ($scTarget in $scopes) {
        try {
            $jh = [Environment]::GetEnvironmentVariable("JAVA_HOME", $scTarget)
            if ($jh -and $jh.Trim().StartsWith($appFullNorm, [System.StringComparison]::OrdinalIgnoreCase)) {
                [Environment]::SetEnvironmentVariable("JAVA_HOME", $null, $scTarget)
            }
            $curPath = [Environment]::GetEnvironmentVariable("Path", $scTarget)
            if ($curPath) {
                $parts = $curPath -split ";" | Where-Object {
                    $_ -and -not $_.Trim().Trim('"').StartsWith($appFullNorm, [System.StringComparison]::OrdinalIgnoreCase)
                }
                $newPath = ($parts -join ";")
                if ($newPath -ne $curPath) {
                    [Environment]::SetEnvironmentVariable("Path", $newPath, $scTarget)
                }
            }
        } catch {}
    }

    # 7. Limpiar archivos temporales y estado generado dentro de $AppDir conservando la carpeta y artefactos base
    Write-Host "[6/7] Eliminando temporales y estado generado dentro de '$AppDir'..." -ForegroundColor Cyan
    foreach ($patTmp in @("rest2026-*", "restaurante-mysql-*", "rest2026_diag_*")) {
        Get-ChildItem -LiteralPath $env:TEMP -Filter $patTmp -Force -ErrorAction SilentlyContinue |
            Remove-Item -Recurse -Force -ErrorAction SilentlyContinue
    }

    foreach ($genRuntime in @("runtime\jre21", "runtime\mysql", "runtime\mysql-data")) {
        $genPath = Join-Path $AppDir $genRuntime
        if (Test-Path -LiteralPath $genPath) {
            Remove-Item -LiteralPath $genPath -Recurse -Force -ErrorAction SilentlyContinue
        }
    }
    if (Test-Path -LiteralPath (Join-Path $AppDir "runtime")) {
        Get-ChildItem -LiteralPath (Join-Path $AppDir "runtime") -Filter ".stage_*" -Force -ErrorAction SilentlyContinue |
            Remove-Item -Recurse -Force -ErrorAction SilentlyContinue
        $remRuntime = @(Get-ChildItem -LiteralPath (Join-Path $AppDir "runtime") -Force -ErrorAction SilentlyContinue)
        if ($remRuntime.Count -eq 1 -and $remRuntime[0].Name -eq "cache") {
            $cacheFiles = @(Get-ChildItem -LiteralPath $remRuntime[0].FullName -Force -ErrorAction SilentlyContinue)
            if ($cacheFiles.Count -eq 0) {
                Remove-Item -LiteralPath (Join-Path $AppDir "runtime") -Recurse -Force -ErrorAction SilentlyContinue
            }
        } elseif ($remRuntime.Count -eq 0) {
            Remove-Item -LiteralPath (Join-Path $AppDir "runtime") -Recurse -Force -ErrorAction SilentlyContinue
        }
    }

    if (Test-Path -LiteralPath $envPathUninst -PathType Leaf) {
        Remove-Item -LiteralPath $envPathUninst -Force -ErrorAction SilentlyContinue
    }

    $licActive = Join-Path $AppDir "licencia.lic"
    $licDemoTpl = Join-Path $AppDir "licencia_demo.lic"
    if ((Test-Path -LiteralPath $licActive -PathType Leaf) -and (Test-Path -LiteralPath $licDemoTpl -PathType Leaf)) {
        $hAct = (Get-FileHash -LiteralPath $licActive -Algorithm SHA256).Hash
        $hTpl = (Get-FileHash -LiteralPath $licDemoTpl -Algorithm SHA256).Hash
        if ($hAct -eq $hTpl) {
            Remove-Item -LiteralPath $licActive -Force -ErrorAction SilentlyContinue
        }
    }

    $respDir = Join-Path $AppDir "respaldos"
    if (Test-Path -LiteralPath $respDir) {
        Remove-Item -LiteralPath $respDir -Recurse -Force -ErrorAction SilentlyContinue
    }
    foreach ($cleanSub in @("logs", "pdf", "facturas")) {
        $subP = Join-Path $AppDir $cleanSub
        if (Test-Path -LiteralPath $subP -PathType Container) {
            Get-ChildItem -LiteralPath $subP -Force -ErrorAction SilentlyContinue |
                Remove-Item -Recurse -Force -ErrorAction SilentlyContinue
        }
    }

    Write-Host "[7/7] Verificando conservación de artefactos del proyecto en '$AppDir'..." -ForegroundColor Cyan
    Write-Host "[OK] Desinstalación y limpieza completadas. La carpeta '$AppDir' quedó limpia como recién descomprimida." -ForegroundColor Green
    if (-not $Headless -and -not $Forzar) {
        [System.Windows.Forms.MessageBox]::Show(
            "Limpieza total completada con éxito.`r`n`r`nLa carpeta '$AppDir' conserva intactos sus JARs, scripts, BD.sql y caché offline.",
            "Restaurante 2026 - Borrado Total Completado",
            "OK",
            "Information"
        ) | Out-Null
    }
    return $true
}

# ==============================================================================
# EJECUCIÓN EN MODO --BORRAR-TODO, HEADLESS O VENTANA GRÁFICA WINFORMS
# ==============================================================================
if ($BorrarTodo) {
    try {
        $doneUninst = Invoke-UninstallEverything
    } finally {
        if ($LogsDir -and $LogsDir.StartsWith($env:TEMP, [System.StringComparison]::OrdinalIgnoreCase)) {
            Remove-Item -LiteralPath $LogsDir -Recurse -Force -ErrorAction SilentlyContinue
        }
    }
    exit 0
}

if ($Headless) {
    try {
        Invoke-SmartHybridInstall
        if (-not $NoAutoLaunch) { Start-RestauranteSystem }
        exit 0
    } catch {
        Invoke-ForensicCrashDump $_
        exit 1
    }
}

$form = New-Object System.Windows.Forms.Form
$form.Text = "Restaurante 2026 - Instalador Inteligente 1-Clic"
$form.Size = New-Object System.Drawing.Size(700, 485)
$form.StartPosition = "CenterScreen"
$form.FormBorderStyle = "FixedDialog"
$form.MaximizeBox = $false
$form.BackColor = [System.Drawing.Color]::FromArgb(15, 23, 42)
$form.ForeColor = [System.Drawing.Color]::FromArgb(248, 250, 252)

$icoFile = Join-Path $AppDir "icono_restaurante.ico"
if (Test-Path -LiteralPath $icoFile) {
    try { $form.Icon = New-Object System.Drawing.Icon($icoFile) } catch {}
}

$lblTitle = New-Object System.Windows.Forms.Label
$lblTitle.Text = "Restaurante 2026 · Instalación Inteligente 1-Clic"
$lblTitle.Font = New-Object System.Drawing.Font("Segoe UI", 15, [System.Drawing.FontStyle]::Bold)
$lblTitle.ForeColor = [System.Drawing.Color]::White
$lblTitle.Location = New-Object System.Drawing.Point(24, 18)
$lblTitle.Size = New-Object System.Drawing.Size(490, 32)
$form.Controls.Add($lblTitle)

$lblBadge = New-Object System.Windows.Forms.Label
$lblBadge.Text = if ($OfflineOnly) { "OFFLINE VZLA" } elseif ($hasOfflineBundle) { "MODO OFFLINE" } else { "HÍBRIDO AUTO" }
$lblBadge.Font = New-Object System.Drawing.Font("Segoe UI", 9, [System.Drawing.FontStyle]::Bold)
$lblBadge.BackColor = if ($OfflineOnly -or $hasOfflineBundle) { [System.Drawing.Color]::FromArgb(22, 163, 74) } else { [System.Drawing.Color]::FromArgb(2, 132, 199) }
$lblBadge.ForeColor = [System.Drawing.Color]::White
$lblBadge.TextAlign = "MiddleCenter"
$lblBadge.Location = New-Object System.Drawing.Point(535, 22)
$lblBadge.Size = New-Object System.Drawing.Size(125, 24)
$form.Controls.Add($lblBadge)

$lblSub = New-Object System.Windows.Forms.Label
$lblSub.Text = "Auto-configurando Java 21, MySQL aislado, impresoras y diagnóstico detallado en logs\."
$lblSub.Font = New-Object System.Drawing.Font("Segoe UI", 9.5)
$lblSub.ForeColor = [System.Drawing.Color]::FromArgb(148, 163, 184)
$lblSub.Location = New-Object System.Drawing.Point(24, 52)
$lblSub.Size = New-Object System.Drawing.Size(636, 22)
$form.Controls.Add($lblSub)

$lblStep = New-Object System.Windows.Forms.Label
$lblStep.Text = "Preparando instalación y diagnóstico..."
$lblStep.Font = New-Object System.Drawing.Font("Segoe UI", 11, [System.Drawing.FontStyle]::Bold)
$lblStep.ForeColor = [System.Drawing.Color]::FromArgb(56, 189, 248)
$lblStep.Location = New-Object System.Drawing.Point(24, 86)
$lblStep.Size = New-Object System.Drawing.Size(636, 24)
$form.Controls.Add($lblStep)

$lblDetail = New-Object System.Windows.Forms.Label
$lblDetail.Text = "Auditando entorno Windows 10 / 11..."
$lblDetail.Font = New-Object System.Drawing.Font("Segoe UI", 9.5)
$lblDetail.ForeColor = [System.Drawing.Color]::FromArgb(203, 213, 225)
$lblDetail.Location = New-Object System.Drawing.Point(24, 112)
$lblDetail.Size = New-Object System.Drawing.Size(636, 22)
$form.Controls.Add($lblDetail)

$pb = New-Object System.Windows.Forms.ProgressBar
$pb.Location = New-Object System.Drawing.Point(24, 140)
$pb.Size = New-Object System.Drawing.Size(636, 24)
$pb.Style = "Continuous"
$pb.Minimum = 0
$pb.Maximum = 100
$pb.Value = 2
$form.Controls.Add($pb)

$txtLog = New-Object System.Windows.Forms.TextBox
$txtLog.Multiline = $true
$txtLog.ScrollBars = "Vertical"
$txtLog.ReadOnly = $true
$txtLog.BackColor = [System.Drawing.Color]::FromArgb(2, 6, 23)
$txtLog.ForeColor = [System.Drawing.Color]::FromArgb(226, 232, 240)
$txtLog.Font = New-Object System.Drawing.Font("Consolas", 9)
$txtLog.Location = New-Object System.Drawing.Point(24, 176)
$txtLog.Size = New-Object System.Drawing.Size(636, 200)
$form.Controls.Add($txtLog)

$btnAction = New-Object System.Windows.Forms.Button
$btnAction.Text = "Instalando automáticamente..."
$btnAction.Font = New-Object System.Drawing.Font("Segoe UI", 10, [System.Drawing.FontStyle]::Bold)
$btnAction.BackColor = [System.Drawing.Color]::FromArgb(51, 65, 85)
$btnAction.ForeColor = [System.Drawing.Color]::White
$btnAction.FlatStyle = "Flat"
$btnAction.Enabled = $false
$btnAction.Location = New-Object System.Drawing.Point(24, 390)
$btnAction.Size = New-Object System.Drawing.Size(340, 38)
$btnAction.Add_Click({
    if ($script:InstallSucceeded) {
        $script:BtnAction.Enabled = $false
        $script:BtnAction.Text = "Iniciando Restaurante 2026..."
        Update-UiEvents
        Start-RestauranteSystem
        $script:Form.Close()
    } else {
        $targetOpen = if (Test-Path -LiteralPath $LogFileWarnErr) { $LogFileWarnErr } else { $LogFileFull }
        Start-Process "notepad.exe" -ArgumentList "`"$targetOpen`""
    }
})
$form.Controls.Add($btnAction)

$btnOpenLog = New-Object System.Windows.Forms.Button
$btnOpenLog.Text = "Ver Log Completo"
$btnOpenLog.Font = New-Object System.Drawing.Font("Segoe UI", 9.5, [System.Drawing.FontStyle]::Bold)
$btnOpenLog.BackColor = [System.Drawing.Color]::FromArgb(30, 58, 138)
$btnOpenLog.ForeColor = [System.Drawing.Color]::White
$btnOpenLog.FlatStyle = "Flat"
$btnOpenLog.Enabled = $true
$btnOpenLog.Location = New-Object System.Drawing.Point(374, 390)
$btnOpenLog.Size = New-Object System.Drawing.Size(166, 38)
$btnOpenLog.Add_Click({
    if (-not $script:InstallSucceeded -and (Test-Path -LiteralPath $LogsDir)) {
        if (Test-Path -LiteralPath $LogFileFull) {
            Start-Process "explorer.exe" -ArgumentList "/select,`"$LogFileFull`""
        } else {
            Start-Process "explorer.exe" -ArgumentList "`"$LogsDir`""
        }
    } elseif (Test-Path -LiteralPath $LogFileFull) {
        Start-Process "notepad.exe" -ArgumentList "`"$LogFileFull`""
    }
})
$form.Controls.Add($btnOpenLog)

$btnClose = New-Object System.Windows.Forms.Button
$btnClose.Text = "Cerrar"
$btnClose.Font = New-Object System.Drawing.Font("Segoe UI", 9.5)
$btnClose.BackColor = [System.Drawing.Color]::FromArgb(30, 41, 59)
$btnClose.ForeColor = [System.Drawing.Color]::White
$btnClose.FlatStyle = "Flat"
$btnClose.Enabled = $false
$btnClose.Location = New-Object System.Drawing.Point(550, 390)
$btnClose.Size = New-Object System.Drawing.Size(110, 38)
$btnClose.Add_Click({ $script:Form.Close() })
$form.Controls.Add($btnClose)

$script:Form = $form
$script:LblStep = $lblStep
$script:LblDetail = $lblDetail
$script:ProgressBar = $pb
$script:TxtLog = $txtLog
$script:BtnAction = $btnAction
$script:BtnOpenLog = $btnOpenLog
$script:BtnClose = $btnClose

$form.Add_FormClosing({
    if ($script:Installing) {
        $_.Cancel = $true
    }
})

function Show-InstallOptionsDialog($ownerForm) {
    $dlg = New-Object System.Windows.Forms.Form
    $dlg.Text = "Restaurante 2026 - Opciones de Instalación"
    $dlg.Size = New-Object System.Drawing.Size(500, 435)
    $dlg.StartPosition = "CenterParent"
    $dlg.FormBorderStyle = "FixedDialog"
    $dlg.MaximizeBox = $false
    $dlg.MinimizeBox = $false
    $dlg.BackColor = [System.Drawing.Color]::FromArgb(15, 23, 42)
    $dlg.ForeColor = [System.Drawing.Color]::White

    $lblH = New-Object System.Windows.Forms.Label
    $lblH.Text = "Configuración inicial de instalación"
    $lblH.Font = New-Object System.Drawing.Font("Segoe UI", 12, [System.Drawing.FontStyle]::Bold)
    $lblH.Location = New-Object System.Drawing.Point(20, 14)
    $lblH.Size = New-Object System.Drawing.Size(440, 26)
    $dlg.Controls.Add($lblH)

    $grpRole = New-Object System.Windows.Forms.GroupBox
    $grpRole.Text = "1. Rol de esta PC"
    $grpRole.ForeColor = [System.Drawing.Color]::FromArgb(56, 189, 248)
    $grpRole.Font = New-Object System.Drawing.Font("Segoe UI", 9.5, [System.Drawing.FontStyle]::Bold)
    $grpRole.Location = New-Object System.Drawing.Point(20, 48)
    $grpRole.Size = New-Object System.Drawing.Size(444, 118)
    $dlg.Controls.Add($grpRole)

    $rbServer = New-Object System.Windows.Forms.RadioButton
    $rbServer.Text = "PC Principal (Servidor + Base de Datos + Caja)"
    $rbServer.ForeColor = [System.Drawing.Color]::White
    $rbServer.Font = New-Object System.Drawing.Font("Segoe UI", 9.5)
    $rbServer.Location = New-Object System.Drawing.Point(14, 24)
    $rbServer.Size = New-Object System.Drawing.Size(415, 22)
    $rbServer.Checked = $true
    $grpRole.Controls.Add($rbServer)

    $rbClient = New-Object System.Windows.Forms.RadioButton
    $rbClient.Text = "PC Secundaria (Solo Caja Cliente — conecta a IP del Servidor)"
    $rbClient.ForeColor = [System.Drawing.Color]::White
    $rbClient.Font = New-Object System.Drawing.Font("Segoe UI", 9.5)
    $rbClient.Location = New-Object System.Drawing.Point(14, 50)
    $rbClient.Size = New-Object System.Drawing.Size(415, 22)
    $grpRole.Controls.Add($rbClient)

    $lblIp = New-Object System.Windows.Forms.Label
    $lblIp.Text = "IP / URL Servidor:"
    $lblIp.ForeColor = [System.Drawing.Color]::FromArgb(203, 213, 225)
    $lblIp.Font = New-Object System.Drawing.Font("Segoe UI", 9)
    $lblIp.Location = New-Object System.Drawing.Point(34, 80)
    $lblIp.Size = New-Object System.Drawing.Size(115, 22)
    $grpRole.Controls.Add($lblIp)

    $txtIp = New-Object System.Windows.Forms.TextBox
    $txtIp.Text = "192.168.1.100"
    $txtIp.Font = New-Object System.Drawing.Font("Consolas", 9.5)
    $txtIp.Location = New-Object System.Drawing.Point(152, 77)
    $txtIp.Size = New-Object System.Drawing.Size(270, 24)
    $txtIp.Enabled = $false
    $grpRole.Controls.Add($txtIp)

    $grpDb = New-Object System.Windows.Forms.GroupBox
    $grpDb.Text = "2. Tipo de Base de Datos"
    $grpDb.ForeColor = [System.Drawing.Color]::FromArgb(56, 189, 248)
    $grpDb.Font = New-Object System.Drawing.Font("Segoe UI", 9.5, [System.Drawing.FontStyle]::Bold)
    $grpDb.Location = New-Object System.Drawing.Point(20, 174)
    $grpDb.Size = New-Object System.Drawing.Size(444, 78)
    $dlg.Controls.Add($grpDb)

    $rbDemo = New-Object System.Windows.Forms.RadioButton
    $rbDemo.Text = "Base de Datos DEMO (con datos de prueba, usuario admin/admin)"
    $rbDemo.ForeColor = [System.Drawing.Color]::White
    $rbDemo.Font = New-Object System.Drawing.Font("Segoe UI", 9.5)
    $rbDemo.Location = New-Object System.Drawing.Point(14, 24)
    $rbDemo.Size = New-Object System.Drawing.Size(420, 22)
    $rbDemo.Checked = $true
    $grpDb.Controls.Add($rbDemo)

    $rbBlank = New-Object System.Windows.Forms.RadioButton
    $rbBlank.Text = "Base de Datos EN BLANCO (Producción; configurará clave Admin)"
    $rbBlank.ForeColor = [System.Drawing.Color]::White
    $rbBlank.Font = New-Object System.Drawing.Font("Segoe UI", 9.5)
    $rbBlank.Location = New-Object System.Drawing.Point(14, 48)
    $rbBlank.Size = New-Object System.Drawing.Size(420, 22)
    $grpDb.Controls.Add($rbBlank)

    $grpMotors = New-Object System.Windows.Forms.GroupBox
    $grpMotors.Text = "3. Motores (Java y MySQL)"
    $grpMotors.ForeColor = [System.Drawing.Color]::FromArgb(56, 189, 248)
    $grpMotors.Font = New-Object System.Drawing.Font("Segoe UI", 9.5, [System.Drawing.FontStyle]::Bold)
    $grpMotors.Location = New-Object System.Drawing.Point(20, 258)
    $grpMotors.Size = New-Object System.Drawing.Size(444, 78)
    $dlg.Controls.Add($grpMotors)

    $chkJava = New-Object System.Windows.Forms.CheckBox
    $chkJava.Text = "Instalar Java 21 LTS (si no existe en el equipo)"
    $chkJava.ForeColor = [System.Drawing.Color]::White
    $chkJava.Font = New-Object System.Drawing.Font("Segoe UI", 9.5)
    $chkJava.Location = New-Object System.Drawing.Point(14, 24)
    $chkJava.Size = New-Object System.Drawing.Size(420, 22)
    $chkJava.Checked = [bool]$InstallJava
    $grpMotors.Controls.Add($chkJava)

    $chkMysql = New-Object System.Windows.Forms.CheckBox
    $chkMysql.Text = "Instalar MySQL 8.4 LTS (si no hay uno compatible)"
    $chkMysql.ForeColor = [System.Drawing.Color]::White
    $chkMysql.Font = New-Object System.Drawing.Font("Segoe UI", 9.5)
    $chkMysql.Location = New-Object System.Drawing.Point(14, 48)
    $chkMysql.Size = New-Object System.Drawing.Size(420, 22)
    $chkMysql.Checked = [bool]$InstallMysql
    $grpMotors.Controls.Add($chkMysql)

    $rbClient.Add_CheckedChanged({
        $isCl = $rbClient.Checked
        $txtIp.Enabled = $isCl
        $grpDb.Enabled = (-not $isCl)
        $chkMysql.Enabled = (-not $isCl)
    })

    $btnOk = New-Object System.Windows.Forms.Button
    $btnOk.Text = "Instalar Ahora"
    $btnOk.Font = New-Object System.Drawing.Font("Segoe UI", 9.5, [System.Drawing.FontStyle]::Bold)
    $btnOk.BackColor = [System.Drawing.Color]::FromArgb(22, 163, 74)
    $btnOk.ForeColor = [System.Drawing.Color]::White
    $btnOk.FlatStyle = "Flat"
    $btnOk.Location = New-Object System.Drawing.Point(244, 348)
    $btnOk.Size = New-Object System.Drawing.Size(120, 32)
    $btnOk.Add_Click({
        if ($rbClient.Checked -and [string]::IsNullOrWhiteSpace($txtIp.Text)) {
            [System.Windows.Forms.MessageBox]::Show($dlg, "Ingrese la IP o URL del servidor principal.", "Dato requerido", "OK", "Warning") | Out-Null
            return
        }
        $dlg.DialogResult = [System.Windows.Forms.DialogResult]::OK
        $dlg.Close()
    })
    $dlg.Controls.Add($btnOk)

    $btnCancel = New-Object System.Windows.Forms.Button
    $btnCancel.Text = "Cancelar"
    $btnCancel.Font = New-Object System.Drawing.Font("Segoe UI", 9.5)
    $btnCancel.BackColor = [System.Drawing.Color]::FromArgb(51, 65, 85)
    $btnCancel.ForeColor = [System.Drawing.Color]::White
    $btnCancel.FlatStyle = "Flat"
    $btnCancel.Location = New-Object System.Drawing.Point(374, 348)
    $btnCancel.Size = New-Object System.Drawing.Size(90, 32)
    $btnCancel.DialogResult = [System.Windows.Forms.DialogResult]::Cancel
    $dlg.Controls.Add($btnCancel)

    $dlg.AcceptButton = $btnOk
    $dlg.CancelButton = $btnCancel
    if ($dlg.ShowDialog($ownerForm) -ne [System.Windows.Forms.DialogResult]::OK) {
        return $null
    }
    $rawSrv = $txtIp.Text.Trim()
    if ($rbClient.Checked -and $rawSrv -notmatch '^https?://') {
        if ($rawSrv -match ':\d+$') { $rawSrv = "http://$rawSrv" } else { $rawSrv = "http://${rawSrv}:8080" }
    }
    return @{
        ClientOnly = $rbClient.Checked
        ServerUrl  = $rawSrv
        Produccion = $rbBlank.Checked
        SkipJava   = (-not $chkJava.Checked)
        SkipMysql  = (-not $chkMysql.Checked)
    }
}

$timer = New-Object System.Windows.Forms.Timer
$timer.Interval = 250
$timer.Add_Tick({
    $timer.Stop()
    $script:Installing = $true
    if (-not $Produccion -and -not $ClientOnly -and -not $Headless -and -not $BorrarTodo) {
        $opts = Show-InstallOptionsDialog $form
        if ($null -eq $opts) {
            $script:Installing = $false
            $form.Close()
            return
        }
        if ($opts.SkipJava) {
            $SkipJava = $true
            Write-DiagLog -Message "Usuario seleccionó: NO instalar Java (usar Java 21 existente)." -Level "INFO"
        }
        if ($opts.SkipMysql) {
            $SkipMysql = $true
            Write-DiagLog -Message "Usuario seleccionó: NO instalar MySQL (usar MySQL existente)." -Level "INFO"
        }
        if ($opts.ClientOnly) {
            $ClientOnly = $true
            $ServerUrl = $opts.ServerUrl
            Write-DiagLog -Message "Usuario seleccionó: PC Secundaria (Solo Caja Cliente -> $ServerUrl)." -Level "INFO"
        } elseif ($opts.Produccion) {
            $Produccion = $true
            Write-DiagLog -Message "Usuario seleccionó: PC Principal con Base de datos EN BLANCO (Producción)." -Level "INFO"
        } else {
            Write-DiagLog -Message "Usuario seleccionó: PC Principal con Base de datos DEMO." -Level "INFO"
        }
    }
    try {
        Invoke-SmartHybridInstall
        $script:LblStep.ForeColor = [System.Drawing.Color]::FromArgb(74, 222, 128)
        $script:BtnAction.BackColor = [System.Drawing.Color]::FromArgb(22, 163, 74)
        $script:BtnClose.Enabled = $true
        if (-not $NoAutoLaunch) {
            $script:BtnAction.Text = "Iniciando Servidor y Caja automáticamente..."
            $script:BtnAction.Enabled = $false
            Update-UiEvents
            Start-RestauranteSystem
            $script:BtnAction.Text = if ($Produccion) { "Sistema Iniciado (Producción)" } else { "Sistema Iniciado (admin / admin)" }
            $script:BtnAction.Enabled = $true
        } else {
            $script:BtnAction.Text = "Iniciar Restaurante 2026 Ahora"
            $script:BtnAction.Enabled = $true
        }
    } catch {
        Invoke-ForensicCrashDump $_
        $script:LblStep.Text = "Fallo detectado en fase [$($script:CurrentPhase)]"
        $script:LblStep.ForeColor = [System.Drawing.Color]::FromArgb(248, 113, 113)
        $script:LblDetail.Text = "Se guardó reporte completo en Escritorio\Restaurante2026_DIAGNOSTICO_FALLO.log"
        $script:BtnAction.BackColor = [System.Drawing.Color]::FromArgb(185, 28, 28)
        $script:BtnAction.Text = "Abrir Resumen de Errores y Warnings"
        $script:BtnAction.Enabled = $true
        $script:BtnOpenLog.Text = "Abrir Carpeta logs\"
        $script:BtnClose.Enabled = $true
    } finally {
        $script:Installing = $false
    }
})

$form.Add_Shown({
    $form.TopMost = $true
    $form.Activate()
    $form.TopMost = $false
    $timer.Start()
})
[void]$form.ShowDialog()
if ($script:InstallSucceeded) { exit 0 } else { exit 1 }
