<#
.SYNOPSIS
    Reversion Segura de Actualizacion - Restaurante 2026 (Windows 10/11)
    Modo [1]: Revierte solo ejecutables (JARs, lib\, scripts) sin tocar ventas ni BD.
    Modo [2]: Revierte ejecutables + restaura volcado completo pre-actualizacion
              usando mysql.exe con credenciales privilegiadas (nunca restaurante_app sin DROP).
#>

[CmdletBinding()]
param(
    [string]$Destino = "",
    [ValidateSet("0", "1", "2")]
    [string]$Modo = "0",
    [switch]$Forzar
)

$ErrorActionPreference = "Stop"
try {
    [Console]::OutputEncoding = [System.Text.Encoding]::UTF8
    $OutputEncoding = [System.Text.Encoding]::UTF8
} catch {}

$ScriptDir = $PSScriptRoot
if (-not $ScriptDir) { $ScriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path }
if (-not $Destino) {
    $Destino = $ScriptDir
    if (-not (Test-Path -LiteralPath (Join-Path $Destino "backups_app") -PathType Container)) {
        $candParent = Split-Path -Parent $ScriptDir
        if ($candParent -and (Test-Path -LiteralPath (Join-Path $candParent "backups_app") -PathType Container)) {
            $Destino = $candParent
        }
    }
}
$DestCanon = [System.IO.Path]::GetFullPath($Destino).TrimEnd('\')

function Read-KvFile([string]$Path) {
    $map = @{}
    if (-not (Test-Path -LiteralPath $Path -PathType Leaf)) { return $map }
    foreach ($line in [System.IO.File]::ReadAllLines($Path, [System.Text.Encoding]::UTF8)) {
        $t = $line.TrimStart([char]0xFEFF).Trim()
        if (-not $t -or $t.StartsWith("#")) { continue }
        $idx = $t.IndexOf('=')
        if ($idx -le 0) { continue }
        $k = $t.Substring(0, $idx).Trim()
        $v = $t.Substring($idx + 1).Trim()
        if ($v.Length -ge 2 -and (($v.StartsWith('"') -and $v.EndsWith('"')) -or ($v.StartsWith("'") -and $v.EndsWith("'")))) {
            $v = $v.Substring(1, $v.Length - 2)
        }
        $map[$k] = $v
    }
    return $map
}

function Test-TcpListening([int]$Port) {
    try {
        $conns = Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction SilentlyContinue
        return ($null -ne $conns -and @($conns).Count -gt 0)
    } catch { return $false }
}

function Find-MysqlExe([string]$AppDir) {
    foreach ($cand in @(
        (Join-Path $AppDir "runtime\mysql\bin\mysql.exe"),
        "$env:ProgramFiles\MySQL\MySQL Server 8.4\bin\mysql.exe",
        "$env:ProgramFiles\MySQL\MySQL Server 8.0\bin\mysql.exe",
        "C:\xampp\mysql\bin\mysql.exe"
    )) {
        if (Test-Path -LiteralPath $cand -PathType Leaf) { return $cand }
    }
    $cmd = Get-Command mysql.exe -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    return $null
}

function New-TempDefaultsFile([string]$HostName, [string]$Port, [string]$User, [string]$Password) {
    $tmp = Join-Path ([System.IO.Path]::GetTempPath()) ("rest2026_rev_" + [guid]::NewGuid().ToString("N") + ".cnf")
    $escPass = $Password.Replace('\', '\\').Replace('"', '\"').Replace("`r", "").Replace("`n", "")
    $contenido = "[client]`r`nhost=$HostName`r`nport=$Port`r`nuser=`"$User`"`r`npassword=`"$escPass`"`r`n"
    [System.IO.File]::WriteAllText($tmp, $contenido, [System.Text.UTF8Encoding]::new($false))
    try {
        $acl = Get-Acl -LiteralPath $tmp
        $acl.SetAccessRuleProtection($true, $false)
        foreach ($rule in @($acl.Access)) { $acl.RemoveAccessRule($rule) | Out-Null }
        $me = [System.Security.Principal.WindowsIdentity]::GetCurrent().User
        $acl.SetAccessRule((New-Object System.Security.AccessControl.FileSystemAccessRule($me, "FullControl", "Allow")))
        Set-Acl -LiteralPath $tmp -AclObject $acl
    } catch {}
    return $tmp
}

function Get-ActiveRestauranteProcesses {
    $activos = @()
    try {
        $procs = Get-CimInstance Win32_Process -Filter "Name='java.exe' OR Name='javaw.exe'" -ErrorAction SilentlyContinue
        foreach ($p in $procs) {
            if ($p.CommandLine -and ($p.CommandLine -match 'Restaurante(Backend|Cliente|Launcher)?\.jar' -or $p.CommandLine -match 'restaurante\.Restaurante')) {
                $activos += $p
            }
        }
    } catch {}
    return $activos
}

Write-Host "========================================================================" -ForegroundColor Cyan
Write-Host "       RESTAURANTE 2026 - REVERSION SEGURA DE ACTUALIZACION             " -ForegroundColor Yellow
Write-Host "========================================================================" -ForegroundColor Cyan
Write-Host "  Carpeta destino : $DestCanon" -ForegroundColor Gray

# 1. Localizar ultimo backup de ejecutables y ultimo volcado completo de BD
$backupsAppRoot = Join-Path $DestCanon "backups_app"
$ultimoSnapshot = $null
if (Test-Path -LiteralPath $backupsAppRoot -PathType Container) {
    $ultimoSnapshot = Get-ChildItem -LiteralPath $backupsAppRoot -Directory -Filter "pre_actualizacion_*" |
        Sort-Object LastWriteTime -Descending | Select-Object -First 1
}

$respaldosRoot = Join-Path $DestCanon "respaldos"
$ultimoDump = $null
if (Test-Path -LiteralPath $respaldosRoot -PathType Container) {
    $ultimoDump = Get-ChildItem -LiteralPath $respaldosRoot -File -Filter "pre_actualizacion_full_*.sql" |
        Sort-Object LastWriteTime -Descending | Select-Object -First 1
}

if (-not $ultimoSnapshot) {
    Write-Host "[ERROR] No se encontro ningun respaldo de ejecutables en '$backupsAppRoot'." -ForegroundColor Red
    exit 1
}

Write-Host "  Ultimo snapshot ejecutables : $($ultimoSnapshot.Name) ($($ultimoSnapshot.LastWriteTime.ToString('yyyy-MM-dd HH:mm:ss')))" -ForegroundColor Green
if ($ultimoDump) {
    $dumpKb = [math]::Round($ultimoDump.Length / 1KB, 1)
    Write-Host "  Ultimo volcado BD completo  : $($ultimoDump.Name) ($dumpKb KB, $($ultimoDump.LastWriteTime.ToString('yyyy-MM-dd HH:mm:ss')))" -ForegroundColor Green
} else {
    Write-Host "  Ultimo volcado BD completo  : (no encontrado en respaldos\)" -ForegroundColor Yellow
}
Write-Host ""

# 2. Seleccionar modo
if ($Modo -eq "0") {
    Write-Host "  [1] Solo revertir ejecutables (JARs + lib\ + scripts)" -ForegroundColor White
    Write-Host "      -> CERO perdida de ventas. Ideal si el esquema de BD no cambio." -ForegroundColor Gray
    Write-Host ""
    Write-Host "  [2] Revertir ejecutables + restaurar BD pre-actualizacion" -ForegroundColor Yellow
    Write-Host "      -> ATENCION: DESCARTA ventas, pedidos y cambios posteriores al volcado." -ForegroundColor Red
    Write-Host "      -> Requiere cuenta MySQL privilegiada (root/.root_secret)." -ForegroundColor Gray
    Write-Host ""
    Write-Host "  [0] Cancelar y salir" -ForegroundColor Gray
    Write-Host ""
    $sel = (Read-Host "Seleccione una opcion [1 / 2 / 0]").Trim()
    if ($sel -eq "1" -or $sel -eq "2") { $Modo = $sel } else {
        Write-Host "Reversion cancelada por el usuario." -ForegroundColor Yellow
        exit 0
    }
}

if ($Modo -eq "2" -and -not $ultimoDump) {
    Write-Host "[ERROR] No existe volcado 'respaldos\pre_actualizacion_full_*.sql' para restaurar la BD." -ForegroundColor Red
    exit 1
}

# 3. Confirmaciones explicitas
if (-not $Forzar) {
    if ($Modo -eq "1") {
        $c1 = (Read-Host "Escriba REVERTIR para restaurar ejecutables desde '$($ultimoSnapshot.Name)'").Trim()
        if ($c1 -cne "REVERTIR") {
            Write-Host "Reversion cancelada." -ForegroundColor Yellow
            exit 0
        }
    } else {
        Write-Host ""
        Write-Host "[PELIGRO] Esta a punto de restaurar la base de datos al estado de:" -ForegroundColor Red
        Write-Host "          $($ultimoDump.FullName)" -ForegroundColor Yellow
        Write-Host "          Fecha: $($ultimoDump.LastWriteTime.ToString('yyyy-MM-dd HH:mm:ss'))" -ForegroundColor Yellow
        Write-Host "          TODA venta registrada despues de esa hora SE PERDERA." -ForegroundColor Red
        Write-Host ""
        $c2 = (Read-Host "Escriba REVERTIR BD exactamente en mayusculas para continuar").Trim()
        if ($c2 -cne "REVERTIR BD") {
            Write-Host "Reversion de BD cancelada. No se modifico ningun dato." -ForegroundColor Yellow
            exit 0
        }
    }
}

# 4. Verificar y esperar cierre limpio de procesos y puertos (49200 y API_PORT)
$envMap = Read-KvFile (Join-Path $DestCanon ".env")
$apiPort = 8080
if ($envMap["API_PORT"] -match '^\d+$') { $apiPort = [int]$envMap["API_PORT"] }

Write-Host "[1/3] Verificando cierre de procesos Restaurante y puertos (49200 / $apiPort)..." -ForegroundColor Yellow
$svcBackend = Get-Service -Name "RestauranteBackend" -ErrorAction SilentlyContinue
if ($svcBackend -and $svcBackend.Status -eq "Running") {
    try { Stop-Service -Name "RestauranteBackend" -Force -ErrorAction SilentlyContinue } catch {}
}

$esperaMax = 15
for ($i = 0; $i -lt $esperaMax; $i++) {
    $activos = Get-ActiveRestauranteProcesses
    $p49200 = Test-TcpListening 49200
    $pApi = Test-TcpListening $apiPort
    if ($activos.Count -eq 0 -and -not $p49200 -and -not $pApi) { break }
    Start-Sleep -Seconds 1
}
$activos = Get-ActiveRestauranteProcesses
if ($activos.Count -gt 0 -or (Test-TcpListening 49200) -or (Test-TcpListening $apiPort)) {
    Write-Host "[ERROR] Restaurante 2026 sigue en ejecucion (procesos Java o puertos 49200/$apiPort activos)." -ForegroundColor Red
    Write-Host "Cierre todas las ventanas de caja/backend y vuelva a ejecutar revertir_actualizacion.bat." -ForegroundColor Yellow
    exit 1
}
Write-Host "  [OK] Sin procesos activos ni puertos bloqueados." -ForegroundColor Green

# 5. Restaurar ejecutables (preservando .env, licencia.lic, runtime\, respaldos\, facturas\, pdf\, logs\)
Write-Host "[2/3] Restaurando ejecutables desde '$($ultimoSnapshot.Name)'..." -ForegroundColor Yellow
$libDest = Join-Path $DestCanon "lib"
New-Item -ItemType Directory -Path $libDest -Force | Out-Null
Get-ChildItem -LiteralPath $libDest -Filter "*.jar" -File -ErrorAction SilentlyContinue | Remove-Item -Force
$libSnap = Join-Path $ultimoSnapshot.FullName "lib"
if (Test-Path -LiteralPath $libSnap -PathType Container) {
    Copy-Item -Path (Join-Path $libSnap "*.jar") -Destination $libDest -Force
}
Get-ChildItem -LiteralPath $ultimoSnapshot.FullName -File | Where-Object {
    $_.Name -notin @(".env", "licencia.lic")
} | ForEach-Object {
    Copy-Item -LiteralPath $_.FullName -Destination (Join-Path $DestCanon $_.Name) -Force
}
Write-Host "  [OK] Ejecutables y lib\ restaurados (.env y licencia.lic intactos)." -ForegroundColor Green

# 6. Modo [2]: Restaurar volcado completo de BD con cuenta privilegiada (mysql.exe)
if ($Modo -eq "2") {
    Write-Host "[3/3] Restaurando base de datos desde '$($ultimoDump.Name)' con cuenta privilegiada..." -ForegroundColor Yellow
    $mysqlExe = Find-MysqlExe $DestCanon
    if (-not $mysqlExe) {
        throw "No se encontro mysql.exe en '$DestCanon\runtime\mysql\bin' ni en rutas estandar."
    }

    $dbHost = if ($envMap["DB_HOST"]) { $envMap["DB_HOST"] } elseif ($envMap["MYSQL_HOST"]) { $envMap["MYSQL_HOST"] } else { "127.0.0.1" }
    $dbPort = if ($envMap["DB_PORT"]) { $envMap["DB_PORT"] } elseif ($envMap["MYSQL_PORT"]) { $envMap["MYSQL_PORT"] } else { "3306" }
    $dbName = if ($envMap["DB_NAME"]) { $envMap["DB_NAME"] } elseif ($envMap["MYSQL_DATABASE"]) { $envMap["MYSQL_DATABASE"] } else { "restaurante" }

    $svcMysql = Get-Service -Name "RestauranteMySQL" -ErrorAction SilentlyContinue
    if ($svcMysql -and $svcMysql.Status -ne "Running") {
        try { Start-Service -Name "RestauranteMySQL" -ErrorAction SilentlyContinue; Start-Sleep -Seconds 2 } catch {}
    }

    $privUser = "root"
    $privPass = ""
    $rootSecretFile = Join-Path $DestCanon "runtime\mysql-data\.root_secret"
    if (Test-Path -LiteralPath $rootSecretFile -PathType Leaf) {
        try {
            $privPass = ([System.IO.File]::ReadAllText($rootSecretFile, [System.Text.Encoding]::UTF8)).Trim()
        } catch {}
    }

    $defaultsCnf = $null
    $errFile = Join-Path ([System.IO.Path]::GetTempPath()) ("rest2026_rev_" + [guid]::NewGuid().ToString("N") + ".err")
    $outFile = Join-Path ([System.IO.Path]::GetTempPath()) ("rest2026_rev_" + [guid]::NewGuid().ToString("N") + ".out")
    try {
        $restaurado = $false
        for ($intento = 1; $intento -le 3; $intento++) {
            if (-not $privPass) {
                Write-Host "  [CREDENCIALES] Ingrese cuenta MySQL con privilegios DROP/CREATE (ej: root):" -ForegroundColor Cyan
                $inUser = Read-Host "    Usuario MySQL [$privUser]"
                if ($inUser -and $inUser.Trim()) { $privUser = $inUser.Trim() }
                $sec = Read-Host "    Clave MySQL (oculta)" -AsSecureString
                $bstr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($sec)
                try { $privPass = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($bstr) } finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($bstr) }
                if (-not $privPass) { throw "Reversion cancelada: clave vacia." }
            }

            if ($defaultsCnf -and (Test-Path -LiteralPath $defaultsCnf)) { Remove-Item -LiteralPath $defaultsCnf -Force -ErrorAction SilentlyContinue }
            $defaultsCnf = New-TempDefaultsFile $dbHost $dbPort $privUser $privPass

            $argsMysql = "`"--defaults-extra-file=$defaultsCnf`" --default-character-set=utf8mb4 --batch `"$dbName`""
            $proc = Start-Process -FilePath $mysqlExe -ArgumentList $argsMysql -RedirectStandardInput $ultimoDump.FullName -RedirectStandardOutput $outFile -RedirectStandardError $errFile -NoNewWindow -Wait -PassThru
            if ($proc.ExitCode -eq 0) {
                $restaurado = $true
                break
            }
            $errMsg = if (Test-Path -LiteralPath $errFile) { [System.IO.File]::ReadAllText($errFile).Trim() } else { "" }
            if ($intento -lt 3 -and $errMsg -match '1045|1044|1142|Access denied|command denied|using password') {
                Write-Host "  [AVISO] Credenciales insuficientes o invalidas para '$privUser' (intento $intento/3)." -ForegroundColor Yellow
                $privPass = ""
                continue
            }
            throw "mysql.exe fallo al restaurar (codigo $($proc.ExitCode)): $errMsg"
        }

        if (-not $restaurado) {
            throw "No se pudo autenticar con privilegios suficientes para restaurar la BD."
        }

        # Limpiar posible estado MANTENIMIENTO y reportar version de esquema restaurada
        $postSql = "DELETE FROM configuracion_sistema WHERE clave = 'sistema.estado_mantenimiento'; SELECT COALESCE(MAX(version), 0) FROM schema_migrations WHERE estado='APLICADA';"
        $verOut = & $mysqlExe "--defaults-extra-file=$defaultsCnf" "-N" "-B" $dbName "-e" $postSql 2>&1
        $verRest = ($verOut | Select-Object -Last 1).ToString().Trim()
        Write-Host "  [OK] Base de datos restaurada correctamente (esquema actual: V$verRest)." -ForegroundColor Green
    } finally {
        foreach ($f in @($defaultsCnf, $errFile, $outFile)) {
            if ($f -and (Test-Path -LiteralPath $f)) { Remove-Item -LiteralPath $f -Force -ErrorAction SilentlyContinue }
        }
    }
} else {
    Write-Host "[3/3] Modo [1]: base de datos preservada intacta (sin perdida de ventas)." -ForegroundColor Green
}

Write-Host ""
Write-Host "========================================================================" -ForegroundColor Green
Write-Host "  REVERSION COMPLETADA CON EXITO" -ForegroundColor Green
Write-Host "  Puede iniciar la aplicacion con iniciar_restaurante.bat o iniciar_backend.bat." -ForegroundColor White
Write-Host "========================================================================" -ForegroundColor Green
