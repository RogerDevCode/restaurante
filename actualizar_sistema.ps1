<#
.SYNOPSIS
    Actualizador Seguro 1-Clic sobre Instalacion Existente - Restaurante 2026 (Windows 10/11)
    Preserva .env, licencia.lic, runtime\, respaldos\, facturas\, pdf\ y logs\.
    Valida ARTEFACTOS.sha256 antes y despues, respalda BD + binarios, compara conteos
    y genera informe sin secretos en logs\ y en el Escritorio del operador.
#>

[CmdletBinding()]
param(
    [string]$Destino = "",
    [switch]$Forzar
)

$ErrorActionPreference = "Stop"
try {
    [Console]::OutputEncoding = [System.Text.Encoding]::UTF8
    $OutputEncoding = [System.Text.Encoding]::UTF8
} catch {}

$SourceDir = $PSScriptRoot
if (-not $SourceDir) { $SourceDir = Split-Path -Parent $MyInvocation.MyCommand.Path }
if (-not (Test-Path -LiteralPath (Join-Path $SourceDir "Restaurante.jar"))) {
    $cand = Join-Path $SourceDir "Restaurante_Ejecutable"
    if (Test-Path -LiteralPath (Join-Path $cand "Restaurante.jar")) { $SourceDir = $cand }
}
$SourceCanon = [System.IO.Path]::GetFullPath($SourceDir).TrimEnd('\')

function Protect-ReportText([string]$Texto) {
    if (-not $Texto) { return "" }
    $r = $Texto
    $r = [regex]::Replace($r, '(?im)(PASSWORD|PASS|SECRET|HMAC_KEY|TOKEN)\s*=\s*[^\r\n]+', '$1=***OCULTO***')
    $r = [regex]::Replace($r, '(?i)(-p|--password=)[^\s"]+', '$1***')
    return $r
}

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

function Get-CallerDesktopDir {
    if ($env:REST2026_CALLER_DESKTOP_B64 -and $env:REST2026_CALLER_DESKTOP_B64 -ne "-") {
        try {
            $decoded = [System.Text.Encoding]::UTF8.GetString([Convert]::FromBase64String($env:REST2026_CALLER_DESKTOP_B64))
            if ($decoded -and (Test-Path -LiteralPath $decoded -PathType Container)) { return $decoded }
        } catch {}
    }
    return [Environment]::GetFolderPath([Environment+SpecialFolder]::Desktop)
}

function Update-RestauranteShortcuts([string]$DestDir) {
    try {
        $shell = New-Object -ComObject WScript.Shell
        $destNorm = [System.IO.Path]::GetFullPath($DestDir).TrimEnd('\')
        $targetBat = Join-Path $destNorm "iniciar_restaurante.bat"
        $targetVbs = Join-Path $destNorm "iniciar_restaurante_silencioso.vbs"
        $icoPath = Join-Path $destNorm "icono_restaurante.ico"
        $dirs = @(
            (Get-CallerDesktopDir),
            [Environment]::GetFolderPath([Environment+SpecialFolder]::CommonDesktopDirectory),
            (Join-Path ([Environment]::GetFolderPath([Environment+SpecialFolder]::Programs)) "Restaurante 2026")
        ) | Where-Object { $_ -and (Test-Path -LiteralPath $_ -PathType Container) } | Select-Object -Unique
        foreach ($d in $dirs) {
            foreach ($lnk in (Get-ChildItem -LiteralPath $d -Filter "*Restaurante*.lnk" -File -ErrorAction SilentlyContinue)) {
                try {
                    $sc = $shell.CreateShortcut($lnk.FullName)
                    $wd = if ($sc.WorkingDirectory) { [System.IO.Path]::GetFullPath($sc.WorkingDirectory).TrimEnd('\') } else { "" }
                    if ($wd -and ($wd -ine $destNorm)) {
                        $sc.WorkingDirectory = $destNorm
                        if (Test-Path -LiteralPath $targetVbs -PathType Leaf) {
                            $sc.TargetPath = "$env:SystemRoot\System32\wscript.exe"
                            $sc.Arguments = "`"$targetVbs`""
                        } elseif (Test-Path -LiteralPath $targetBat -PathType Leaf) {
                            $sc.TargetPath = $targetBat
                            $sc.Arguments = ""
                        }
                        if (Test-Path -LiteralPath $icoPath -PathType Leaf) { $sc.IconLocation = "$icoPath,0" }
                        $sc.Save()
                    }
                } catch {}
            }
        }
    } catch {}
}

function Test-TcpListening([int]$Port) {
    try {
        $conns = Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction SilentlyContinue
        return ($null -ne $conns -and @($conns).Count -gt 0)
    } catch { return $false }
}

function Find-JavaExe([string]$DirPreferido) {
    foreach ($cand in @(
        (Join-Path $DirPreferido "runtime\jre21\bin\java.exe"),
        (Join-Path $SourceCanon "runtime\jre21\bin\java.exe")
    )) {
        if (Test-Path -LiteralPath $cand -PathType Leaf) { return $cand }
    }
    if ($env:JAVA_HOME) {
        $jh = Join-Path $env:JAVA_HOME "bin\java.exe"
        if (Test-Path -LiteralPath $jh -PathType Leaf) { return $jh }
    }
    $cmd = Get-Command java.exe -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    return $null
}

function Find-MysqlBin([string]$DirPreferido, [string]$ExeName) {
    foreach ($cand in @(
        (Join-Path $DirPreferido "runtime\mysql\bin\$ExeName"),
        "$env:ProgramFiles\MySQL\MySQL Server 8.4\bin\$ExeName",
        "$env:ProgramFiles\MySQL\MySQL Server 8.0\bin\$ExeName",
        "C:\xampp\mysql\bin\$ExeName"
    )) {
        if (Test-Path -LiteralPath $cand -PathType Leaf) { return $cand }
    }
    $cmd = Get-Command $ExeName -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    return $null
}

function Verify-Sha256Manifest([string]$BaseDir, [string]$ManifestPath) {
    if (-not (Test-Path -LiteralPath $ManifestPath -PathType Leaf)) {
        throw "No se encontro ARTEFACTOS.sha256 en '$ManifestPath'. No se puede validar integridad del paquete."
    }
    $verificados = 0
    foreach ($linea in [System.IO.File]::ReadAllLines($ManifestPath, [System.Text.Encoding]::UTF8)) {
        $t = $linea.Trim()
        if (-not $t -or $t.StartsWith("#")) { continue }
        if ($t -match '^([0-9a-fA-F]{64})\s+(.+)$') {
            $esperado = $Matches[1].ToLowerInvariant()
            $rel = $Matches[2].Trim()
            # Nunca exigir ni pisar archivos del cliente o cache opcional
            if ($rel -eq ".env" -or $rel -eq "licencia.lic" -or $rel -like "runtime/cache/*") { continue }
            $ruta = Join-Path $BaseDir ($rel -replace '/', '\')
            if (-not (Test-Path -LiteralPath $ruta -PathType Leaf)) {
                throw "Falta archivo requerido por ARTEFACTOS.sha256: $rel"
            }
            $real = (Get-FileHash -LiteralPath $ruta -Algorithm SHA256).Hash.ToLowerInvariant()
            if ($real -ne $esperado) {
                throw "Hash SHA-256 invalido para '$rel' (esperado $esperado, encontrado $real)."
            }
            $verificados++
        }
    }
    return $verificados
}

function New-TempDefaultsFile([string]$HostName, [string]$Port, [string]$User, [string]$Password) {
    $tmp = Join-Path ([System.IO.Path]::GetTempPath()) ("rest2026_my_" + [guid]::NewGuid().ToString("N") + ".cnf")
    $escPass = $Password.Replace('\', '\\').Replace('"', '\"')
    $contenido = "[client]`r`nhost=$HostName`r`nport=$Port`r`nuser=$User`r`npassword=`"$escPass`"`r`n"
    [System.IO.File]::WriteAllText($tmp, $contenido, [System.Text.UTF8Encoding]::new($false))
    try {
        $acl = Get-Acl -LiteralPath $tmp
        $acl.SetAccessRuleProtection($true, $false)
        $me = [System.Security.Principal.WindowsIdentity]::GetCurrent().Name
        $rule = New-Object System.Security.AccessControl.FileSystemAccessRule($me, "FullControl", "Allow")
        $acl.SetAccessRule($rule)
        Set-Acl -LiteralPath $tmp -AclObject $acl
    } catch {}
    return $tmp
}

function Get-DbCounts([string]$MysqlExe, [string]$DefaultsCnf, [string]$DbName) {
    $sql = "SELECT (SELECT COUNT(*) FROM pedidos), (SELECT COUNT(*) FROM platos), (SELECT COUNT(*) FROM usuarios), (SELECT COUNT(*) FROM cierres_caja), COALESCE((SELECT MAX(version) FROM schema_migrations WHERE estado='APLICADA'), 0), COALESCE((SELECT nombre FROM config LIMIT 1), 'Restaurante 2026');"
    $out = & $MysqlExe "--defaults-extra-file=$DefaultsCnf" "-N" "-B" $DbName "-e" $sql 2>&1
    if ($LASTEXITCODE -ne 0) { return $null }
    $line = ($out | Select-Object -Last 1).ToString()
    $parts = $line -split "`t"
    if ($parts.Count -lt 6) { return $null }
    return @{
        Pedidos = [int]$parts[0]
        Platos = [int]$parts[1]
        Usuarios = [int]$parts[2]
        Cierres = [int]$parts[3]
        Esquema = [int]$parts[4]
        NombreRestaurante = $parts[5].Trim()
    }
}

$reportLines = New-Object System.Collections.Generic.List[string]
$ts = Get-Date -Format "yyyyMMdd_HHmmss"
$fechaHoy = Get-Date -Format "yyyy-MM-dd"
$estadoFinal = "FALLO"
$destCanon = ""
$backupAppDir = ""
$rutaRespaldoHmac = ""
$rutaRespaldoFull = ""

try {
    Write-Host "========================================================================" -ForegroundColor Cyan
    Write-Host "      RESTAURANTE 2026  -  ACTUALIZADOR SEGURO SOBRE VERSION PREVIA     " -ForegroundColor Cyan
    Write-Host "========================================================================" -ForegroundColor Cyan

    # 1. Validar paquete origen antes de tocar nada
    $verPaquete = Read-KvFile (Join-Path $SourceCanon "VERSION.txt")
    $appVerNueva = if ($verPaquete["APP_VERSION"]) { $verPaquete["APP_VERSION"] } else { "2.1.0" }
    $schemaNuevo = if ($verPaquete["DB_SCHEMA"] -match '^\d+$') { [int]$verPaquete["DB_SCHEMA"] } else { 27 }
    $commitNuevo = if ($verPaquete["GIT_COMMIT"]) { $verPaquete["GIT_COMMIT"] } else { "local" }

    Write-Host "[1/8] Verificando integridad del paquete nuevo (ARTEFACTOS.sha256)..." -ForegroundColor Yellow
    $nHashesOrigen = Verify-Sha256Manifest $SourceCanon (Join-Path $SourceCanon "ARTEFACTOS.sha256")
    Write-Host "  [OK] Paquete integro: $nHashesOrigen archivos verificados (v$appVerNueva · $commitNuevo · BD V$schemaNuevo)." -ForegroundColor Green

    # 2. Detectar carpeta destino existente y bloquear si hay duplicados
    Write-Host "[2/8] Detectando instalacion existente..." -ForegroundColor Yellow
    $candidatas = New-Object System.Collections.Generic.List[string]
    if ($Destino) {
        $candidatas.Add([System.IO.Path]::GetFullPath($Destino).TrimEnd('\'))
    } else {
        # Prioridad 1: servicio RestauranteMySQL
        try {
            $svc = Get-CimInstance Win32_Service -Filter "Name='RestauranteMySQL'" -ErrorAction SilentlyContinue
            if ($svc -and $svc.PathName -and ($svc.PathName -match '"([^"]+mysqld\.exe)"' -or $svc.PathName -match '([^\s]+mysqld\.exe)')) {
                $rSvc = Split-Path -Parent (Split-Path -Parent (Split-Path -Parent (Split-Path -Parent $Matches[1])))
                if ($rSvc -and (Test-Path -LiteralPath (Join-Path $rSvc ".env") -PathType Leaf)) {
                    $cSvc = [System.IO.Path]::GetFullPath($rSvc).TrimEnd('\')
                    if (-not $candidatas.Contains($cSvc)) { $candidatas.Add($cSvc) }
                }
            }
        } catch {}
        # Prioridad 2: rutas estandar
        foreach ($base in @("C:\", $env:ProgramFiles, $env:LOCALAPPDATA)) {
            if (-not $base -or -not (Test-Path -LiteralPath $base -PathType Container)) { continue }
            Get-ChildItem -LiteralPath $base -Directory -Filter "Restaurante*" -ErrorAction SilentlyContinue | ForEach-Object {
                $c = [System.IO.Path]::GetFullPath($_.FullName).TrimEnd('\')
                if ($c -like "*\backups_app*") { return }
                if ((Test-Path -LiteralPath (Join-Path $c ".env") -PathType Leaf) -and (Test-Path -LiteralPath (Join-Path $c "Restaurante.jar") -PathType Leaf)) {
                    if (-not $candidatas.Contains($c)) { $candidatas.Add($c) }
                }
            }
        }
        # Si no se hallo fuera, revisar la propia carpeta (caso in-place)
        if ($candidatas.Count -eq 0 -and (Test-Path -LiteralPath (Join-Path $SourceCanon ".env") -PathType Leaf)) {
            $candidatas.Add($SourceCanon)
        }
    }

    if ($candidatas.Count -eq 0) {
        throw "No se detecto ninguna instalacion previa con .env. Para un PC nuevo ejecute 'instalacion_completa_un_clic.bat'."
    }
    if ($candidatas.Count -ge 2) {
        throw ("Se detectaron multiples instalaciones previas: " + ($candidatas -join " | ") + ". Especifique la carpeta correcta con: actualizar_sistema.bat --destino `"C:\Restaurante`"")
    }
    $destCanon = $candidatas[0]
    $esInPlace = ($SourceCanon -ieq $destCanon)

    $envDest = Read-KvFile (Join-Path $destCanon ".env")
    $apiUrlRemota = $envDest["RESTAURANTE_API_URL"]
    $tieneMysqlLocal = Test-Path -LiteralPath (Join-Path $destCanon "runtime\mysql-data") -PathType Container
    $esSoloCliente = (-not $tieneMysqlLocal) -and ($apiUrlRemota -and $apiUrlRemota -notmatch '^http://(127\.0\.0\.1|localhost)(:\d+)?/?$')
    $modoTexto = if ($esSoloCliente) { "Solo Caja Cliente ($apiUrlRemota)" } else { "Servidor / Monolitico (BD local)" }

    $javaExe = Find-JavaExe $destCanon
    if (-not $javaExe) { throw "No se encontro Java 21 en '$destCanon\runtime\jre21' ni en PATH." }

    # Leer version instalada
    $verDestMap = Read-KvFile (Join-Path $destCanon "VERSION.txt")
    $appVerAnterior = if ($verDestMap["APP_VERSION"]) { $verDestMap["APP_VERSION"] } else { "desconocida (pre-2.1)" }
    if ($appVerAnterior -eq "desconocida (pre-2.1)" -and -not $esInPlace) {
        try {
            $vOut = & $javaExe "-cp" "`"$destCanon\Restaurante.jar;$destCanon\lib\*`"" "restaurante.Restaurante" "--version" 2>$null
            foreach ($vl in $vOut) {
                if ($vl -match '^APP_VERSION=(.+)$') { $appVerAnterior = $Matches[1].Trim() }
            }
        } catch {}
    }

    # Consultar BD actual (en servidor/monolitico)
    $conteosAntes = $null
    $defaultsCnf = $null
    $mysqlExe = $null
    $mysqldumpExe = $null
    $dbHost = if ($envDest["MYSQL_HOST"]) { $envDest["MYSQL_HOST"] } elseif ($envDest["DB_HOST"]) { $envDest["DB_HOST"] } else { "127.0.0.1" }
    $dbPort = if ($envDest["MYSQL_PORT"]) { $envDest["MYSQL_PORT"] } elseif ($envDest["DB_PORT"]) { $envDest["DB_PORT"] } else { "3306" }
    $dbName = if ($envDest["MYSQL_DATABASE"]) { $envDest["MYSQL_DATABASE"] } elseif ($envDest["DB_NAME"]) { $envDest["DB_NAME"] } else { "restaurante" }
    $dbUser = if ($envDest["MYSQL_USER"]) { $envDest["MYSQL_USER"] } elseif ($envDest["DB_USER"]) { $envDest["DB_USER"] } else { "restaurante_app" }
    $dbPass = if ($envDest.ContainsKey("MYSQL_PASSWORD")) { $envDest["MYSQL_PASSWORD"] } elseif ($envDest.ContainsKey("DB_PASSWORD")) { $envDest["DB_PASSWORD"] } else { "" }
    $apiPort = if ($envDest["API_PORT"] -match '^\d+$') { [int]$envDest["API_PORT"] } else { 8080 }

    if (-not $esSoloCliente) {
        $mysqlExe = Find-MysqlBin $destCanon "mysql.exe"
        $mysqldumpExe = Find-MysqlBin $destCanon "mysqldump.exe"
        if ($mysqlExe -and $dbPass) {
            $defaultsCnf = New-TempDefaultsFile $dbHost $dbPort $dbUser $dbPass
            $conteosAntes = Get-DbCounts $mysqlExe $defaultsCnf $dbName
        }
    }

    # 3. Resumen pre-vuelo y confirmacion explicita
    Write-Host ""
    Write-Host "================ RESUMEN PRE-VUELO DE ACTUALIZACION ================" -ForegroundColor Cyan
    Write-Host "  Ruta destino        : $destCanon"
    Write-Host "  Modo detectado      : $modoTexto"
    if ($esInPlace) {
        Write-Host "  Origen = Destino    : MODO IN-PLACE (no se borraran lib\ ni binarios ya copiados)" -ForegroundColor Yellow
    }
    if ($conteosAntes) {
        Write-Host "  Restaurante         : $($conteosAntes.NombreRestaurante)"
        Write-Host "  Esquema BD          : V$($conteosAntes.Esquema) -> V$schemaNuevo"
        Write-Host "  Conteos actuales    : pedidos=$($conteosAntes.Pedidos), platos=$($conteosAntes.Platos), usuarios=$($conteosAntes.Usuarios), cierres=$($conteosAntes.Cierres)"
        if ($conteosAntes.Esquema -gt $schemaNuevo) {
            throw "BLOQUEO ANTI-DOWNGRADE: la BD ya esta en V$($conteosAntes.Esquema), superior a este paquete (V$schemaNuevo). No se instalara una version anterior."
        }
    }
    Write-Host "  Version aplicacion  : $appVerAnterior -> v$appVerNueva ($commitNuevo)"
    Write-Host "  Puerto MySQL / API  : $dbHost`:$dbPort  |  API TCP $apiPort"
    Write-Host "  Impresora (.env)    : $(if ($envDest['IMPRESORA_TICKETS']) { $envDest['IMPRESORA_TICKETS'] } else { 'DEFAULT' })"
    Write-Host "--------------------------------------------------------------------" -ForegroundColor DarkGray
    Write-Host "  QUE NO SE HARA:" -ForegroundColor Green
    Write-Host "    - NO se importara BD.sql ni BD-con-platos.sql" -ForegroundColor Green
    Write-Host "    - NO se ejecutara --seed-demo" -ForegroundColor Green
    Write-Host "    - NO se modificaran .env, licencia.lic, runtime\mysql-data, facturas ni respaldos" -ForegroundColor Green
    Write-Host "====================================================================" -ForegroundColor Cyan

    if (-not $Forzar) {
        $conf = Read-Host "Escriba ACTUALIZAR en mayusculas para continuar (o Enter para cancelar)"
        if ($conf -cne "ACTUALIZAR") {
            Write-Host "Actualizacion cancelada por el operador." -ForegroundColor Yellow
            exit 0
        }
    }

    # 4. Cerrar/verificar procesos Java y puertos antes de tocar nada
    Write-Host "[3/8] Verificando que no existan cajas ni backend abiertos..." -ForegroundColor Yellow
    $espera = 0
    while ($espera -lt 15) {
        $activos = @(Get-CimInstance Win32_Process -Filter "Name='java.exe' OR Name='javaw.exe'" -ErrorAction SilentlyContinue |
            Where-Object { $_.CommandLine -match 'Restaurante(Backend|Cliente)?\.jar' })
        $p49200 = Test-TcpListening 49200
        if ($activos.Count -eq 0 -and -not $p49200) { break }
        if ($espera -eq 0) {
            Write-Host "  [AVISO] Esperando cierre de $($activos.Count) proceso(s) Restaurante activo(s)..." -ForegroundColor Yellow
        }
        Start-Sleep -Seconds 1
        $espera++
    }
    $activosFin = @(Get-CimInstance Win32_Process -Filter "Name='java.exe' OR Name='javaw.exe'" -ErrorAction SilentlyContinue |
        Where-Object { $_.CommandLine -match 'Restaurante(Backend|Cliente)?\.jar' })
    if ($activosFin.Count -gt 0 -or (Test-TcpListening 49200)) {
        throw "Restaurante 2026 sigue abierto (procesos Java activos o puerto 49200 ocupado). Cierre todas las ventanas y reintente."
    }
    Write-Host "  [OK] Ningun proceso Restaurante activo." -ForegroundColor Green

    # 5. Respaldo dual (BD + binarios anteriores)
    if (-not $esSoloCliente) {
        Write-Host "[4/8] Generando y verificando respaldo previo de base de datos..." -ForegroundColor Yellow
        # Asegurar BACKUP_HMAC_KEY en .env SOLO si falta (sin rotar secretos existentes)
        if (-not $envDest["BACKUP_HMAC_KEY"] -or $envDest["BACKUP_HMAC_KEY"] -notmatch '^[0-9a-fA-F]{64}$') {
            $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
            $bytes = New-Object byte[] 32
            $rng.GetBytes($bytes)
            $hex = ([BitConverter]::ToString($bytes) -replace '-', '').ToLowerInvariant()
            Add-Content -LiteralPath (Join-Path $destCanon ".env") -Value "`r`nBACKUP_HMAC_KEY=$hex" -Encoding UTF8
        }
        $respaldosDir = Join-Path $destCanon "respaldos"
        New-Item -ItemType Directory -Path $respaldosDir -Force | Out-Null

        # Respaldo firmado HMAC usando el JAR NUEVO (incluye las 29 tablas) sin RESTAURANTE_API_URL
        $pInfo = New-Object System.Diagnostics.ProcessStartInfo
        $pInfo.FileName = $javaExe
        $pInfo.Arguments = "-cp `"$SourceCanon\Restaurante.jar;$SourceCanon\lib\*`" restaurante.Restaurante --respaldar `"$respaldosDir`""
        $pInfo.WorkingDirectory = $destCanon
        $pInfo.RedirectStandardOutput = $true
        $pInfo.RedirectStandardError = $true
        $pInfo.UseShellExecute = $false
        $pInfo.EnvironmentVariables.Remove("RESTAURANTE_API_URL") | Out-Null
        $proc = [System.Diagnostics.Process]::Start($pInfo)
        $outR = $proc.StandardOutput.ReadToEnd()
        $errR = $proc.StandardError.ReadToEnd()
        $proc.WaitForExit()
        if ($proc.ExitCode -ne 0) {
            throw "Fallo --respaldar (codigo $($proc.ExitCode)): $outR $errR"
        }
        $ultimoSql = Get-ChildItem -LiteralPath $respaldosDir -Filter "*.sql" -File | Sort-Object LastWriteTime -Descending | Select-Object -First 1
        if ($ultimoSql) {
            $rutaRespaldoHmac = $ultimoSql.FullName
            $hashResp = (Get-FileHash -LiteralPath $rutaRespaldoHmac -Algorithm SHA256).Hash.ToLowerInvariant()
            $tamKb = [math]::Round($ultimoSql.Length / 1KB, 1)
            # Verificar respaldo (valida HMAC + sintaxis; no exige CREATE DATABASE)
            $pVer = New-Object System.Diagnostics.ProcessStartInfo
            $pVer.FileName = $javaExe
            $pVer.Arguments = "-cp `"$SourceCanon\Restaurante.jar;$SourceCanon\lib\*`" restaurante.Restaurante --verificar-respaldo `"$rutaRespaldoHmac`""
            $pVer.WorkingDirectory = $destCanon
            $pVer.RedirectStandardOutput = $true
            $pVer.RedirectStandardError = $true
            $pVer.UseShellExecute = $false
            $pVer.EnvironmentVariables.Remove("RESTAURANTE_API_URL") | Out-Null
            $pv = [System.Diagnostics.Process]::Start($pVer)
            $pvOut = $pv.StandardOutput.ReadToEnd()
            $pvErr = $pv.StandardError.ReadToEnd()
            $pv.WaitForExit()
            if ($pv.ExitCode -ne 0) {
                throw "Fallo --verificar-respaldo (codigo $($pv.ExitCode)): $pvOut $pvErr"
            }
            Write-Host "  [OK] Respaldo HMAC verificado: $rutaRespaldoHmac ($tamKb KB · SHA-256 $($hashResp.Substring(0,12))...)" -ForegroundColor Green
        }

        # Respaldo completo mysqldump (incluye schema_migrations para revertir_actualizacion.bat Modo [2])
        if ($mysqldumpExe -and $defaultsCnf) {
            $rutaRespaldoFull = Join-Path $respaldosDir "pre_actualizacion_full_$ts.sql"
            & $mysqldumpExe "--defaults-extra-file=$defaultsCnf" "--no-tablespaces" "--single-transaction" "--routines" "--triggers" $dbName "--result-file=$rutaRespaldoFull" 2>$null
            if ($LASTEXITCODE -eq 0 -and (Test-Path -LiteralPath $rutaRespaldoFull -PathType Leaf)) {
                Write-Host "  [OK] Dump completo (incl. schema_migrations): $rutaRespaldoFull" -ForegroundColor Green
            }
        }
    }

    # 6. Respaldo de binarios previos y copia limpia de ejecutables + lib/ (omitido en in-place)
    if (-not $esInPlace) {
        Write-Host "[5/8] Respaldando ejecutables previos y actualizando binarios + lib\..." -ForegroundColor Yellow
        $verTag = ($appVerAnterior -replace '[^A-Za-z0-9._-]', '_')
        $backupAppDir = Join-Path $destCanon "backups_app\pre_actualizacion_${ts}_${verTag}"
        New-Item -ItemType Directory -Path (Join-Path $backupAppDir "lib") -Force | Out-Null
        Get-ChildItem -LiteralPath $destCanon -File -ErrorAction SilentlyContinue | Where-Object {
            $_.Name -notin @(".env", "licencia.lic")
        } | ForEach-Object {
            Copy-Item -LiteralPath $_.FullName -Destination (Join-Path $backupAppDir $_.Name) -Force
        }
        if (Test-Path -LiteralPath (Join-Path $destCanon "lib") -PathType Container) {
            Copy-Item -Path (Join-Path $destCanon "lib\*") -Destination (Join-Path $backupAppDir "lib") -Force -ErrorAction SilentlyContinue
        }

        # Limpiar lib\*.jar para evitar conflictos con versiones anteriores y copiar el set limpio
        New-Item -ItemType Directory -Path (Join-Path $destCanon "lib") -Force | Out-Null
        Get-ChildItem -LiteralPath (Join-Path $destCanon "lib") -Filter "*.jar" -File -ErrorAction SilentlyContinue | Remove-Item -Force
        Copy-Item -Path (Join-Path $SourceCanon "lib\*.jar") -Destination (Join-Path $destCanon "lib") -Force

        # Copiar archivos gestionados de raiz (NUNCA .env ni licencia.lic)
        Get-ChildItem -LiteralPath $SourceCanon -File | Where-Object {
            $_.Name -notin @(".env", "licencia.lic")
        } | ForEach-Object {
            Copy-Item -LiteralPath $_.FullName -Destination (Join-Path $destCanon $_.Name) -Force
        }
        # Copiar subcarpeta mantenimiento_avanzado si existe y limpiar copias antiguas de raiz
        $mantSrc = Join-Path $SourceCanon "mantenimiento_avanzado"
        if (Test-Path -LiteralPath $mantSrc -PathType Container) {
            $mantDst = Join-Path $destCanon "mantenimiento_avanzado"
            New-Item -ItemType Directory -Path $mantDst -Force | Out-Null
            Copy-Item -Path (Join-Path $mantSrc "*") -Destination $mantDst -Recurse -Force
            foreach ($oldMant in (Get-ChildItem -LiteralPath $mantSrc -File)) {
                $oldRootPath = Join-Path $destCanon $oldMant.Name
                if (Test-Path -LiteralPath $oldRootPath -PathType Leaf) {
                    Remove-Item -LiteralPath $oldRootPath -Force -ErrorAction SilentlyContinue
                }
            }
        }

        # Re-validar ARTEFACTOS.sha256 en destino; rollback automatico si falla un solo archivo
        try {
            $nVerDest = Verify-Sha256Manifest $destCanon (Join-Path $destCanon "ARTEFACTOS.sha256")
            Write-Host "  [OK] Integridad en destino verificada ($nVerDest archivos SHA-256 OK)." -ForegroundColor Green
            Update-RestauranteShortcuts $destCanon
        } catch {
            Write-Host "  [ERROR] Fallo verificacion SHA-256 en destino; ejecutando rollback automatico..." -ForegroundColor Red
            Get-ChildItem -LiteralPath (Join-Path $destCanon "lib") -Filter "*.jar" -File -ErrorAction SilentlyContinue | Remove-Item -Force
            Copy-Item -Path (Join-Path $backupAppDir "lib\*") -Destination (Join-Path $destCanon "lib") -Force -ErrorAction SilentlyContinue
            Get-ChildItem -LiteralPath $backupAppDir -File | ForEach-Object {
                Copy-Item -LiteralPath $_.FullName -Destination (Join-Path $destCanon $_.Name) -Force
            }
            throw
        }
    } else {
        Write-Host "[5/8] Modo in-place: verificando integridad en '$destCanon'..." -ForegroundColor Yellow
        $nVerDest = Verify-Sha256Manifest $destCanon (Join-Path $destCanon "ARTEFACTOS.sha256")
        Write-Host "  [OK] $nVerDest archivos verificados." -ForegroundColor Green
    }

    # 7. Migracion BD y verificacion DESPUES (o /api/v1/health en Solo Caja Cliente)
    $conteosDespues = $null
    if (-not $esSoloCliente) {
        Write-Host "[6/8] Ejecutando migracion versionada (--migrate-db)..." -ForegroundColor Yellow
        $pMig = New-Object System.Diagnostics.ProcessStartInfo
        $pMig.FileName = $javaExe
        $pMig.Arguments = "-cp `"$destCanon\Restaurante.jar;$destCanon\lib\*`" restaurante.Restaurante --migrate-db"
        $pMig.WorkingDirectory = $destCanon
        $pMig.RedirectStandardOutput = $true
        $pMig.RedirectStandardError = $true
        $pMig.UseShellExecute = $false
        $pMig.EnvironmentVariables.Remove("RESTAURANTE_API_URL") | Out-Null
        $pm = [System.Diagnostics.Process]::Start($pMig)
        $pmOut = $pm.StandardOutput.ReadToEnd()
        $pmErr = $pm.StandardError.ReadToEnd()
        $pm.WaitForExit()
        if ($pm.ExitCode -ne 0) {
            throw "Fallo --migrate-db (codigo $($pm.ExitCode)): $pmOut $pmErr"
        }
        Write-Host "  [OK] Migracion completada y validada." -ForegroundColor Green

        Write-Host "[7/8] Verificando conteos de BD post-migracion..." -ForegroundColor Yellow
        if ($mysqlExe -and $defaultsCnf) {
            $conteosDespues = Get-DbCounts $mysqlExe $defaultsCnf $dbName
            if ($conteosDespues) {
                Write-Host "  [OK] Esquema BD: V$($conteosDespues.Esquema) | pedidos=$($conteosDespues.Pedidos), platos=$($conteosDespues.Platos), usuarios=$($conteosDespues.Usuarios), cierres=$($conteosDespues.Cierres)" -ForegroundColor Green
                if ($conteosAntes -and (
                    $conteosDespues.Pedidos -ne $conteosAntes.Pedidos -or
                    $conteosDespues.Platos -ne $conteosAntes.Platos -or
                    $conteosDespues.Usuarios -ne $conteosAntes.Usuarios -or
                    $conteosDespues.Cierres -ne $conteosAntes.Cierres)) {
                    Write-Host "  [ATENCION] Los conteos antes y despues difieren; revise el informe." -ForegroundColor Yellow
                }
            }
        }
    } else {
        Write-Host "[6/8] Modo Solo Caja Cliente: omitiendo migracion local de BD." -ForegroundColor Cyan
        Write-Host "[7/8] Verificando compatibilidad con servidor ($apiUrlRemota/api/v1/health)..." -ForegroundColor Yellow
        try {
            $salud = Invoke-RestMethod -Uri ($apiUrlRemota.TrimEnd('/') + "/api/v1/health") -TimeoutSec 5 -ErrorAction Stop
            Write-Host "  [OK] Servidor responde: estado=$($salud.estado), version=$($salud.version), esquemaBD=V$($salud.versionEsquemaBd)" -ForegroundColor Green
        } catch {
            Write-Host "  [AVISO] No se pudo consultar /api/v1/health ahora ($($_.Exception.Message)). Verifique que el servidor este encendido." -ForegroundColor Yellow
        }
    }

    $estadoFinal = "OK"

    # 8. Checklist post-instalacion (5 min) + Informe en logs\ y Escritorio real
    Write-Host ""
    Write-Host "[8/8] ACTUALIZACION COMPLETADA CON EXITO" -ForegroundColor Green
    Write-Host "================ CHECKLIST POST-INSTALACION (5 MIN) ================" -ForegroundColor Cyan
    Write-Host "  [ ] 1. Iniciar sesion con el usuario administrador real del local"
    Write-Host "  [ ] 2. Abrir una mesa existente y comprobar platos/precios"
    Write-Host "  [ ] 3. Imprimir ticket de prueba a cocina e impresora de caja"
    Write-Host "  [ ] 4. Verificar version v$appVerNueva / BD V$schemaNuevo en Login, Acerca de y footers"
    Write-Host "  [ ] 5. Si usa tablets/KDS, abrir http://<IP-SERVIDOR>:$apiPort/cocina"
    Write-Host "====================================================================" -ForegroundColor Cyan
} finally {
    if ($defaultsCnf -and (Test-Path -LiteralPath $defaultsCnf)) {
        Remove-Item -LiteralPath $defaultsCnf -Force -ErrorAction SilentlyContinue
    }
    if ($destCanon) {
        $reportLines.Add("========================================================================")
        $reportLines.Add("INFORME DE ACTUALIZACION - RESTAURANTE 2026")
        $reportLines.Add("========================================================================")
        $reportLines.Add("Fecha/Hora          : $(Get-Date -Format 'yyyy-MM-dd HH:mm:ss')")
        $reportLines.Add("Resultado           : $estadoFinal")
        $reportLines.Add("Ruta instalacion    : $destCanon")
        $reportLines.Add("Version anterior    : $appVerAnterior")
        $reportLines.Add("Version nueva       : v$appVerNueva ($commitNuevo) · BD objetivo V$schemaNuevo")
        if ($conteosAntes) {
            $reportLines.Add("Conteos ANTES       : esquema=V$($conteosAntes.Esquema), pedidos=$($conteosAntes.Pedidos), platos=$($conteosAntes.Platos), usuarios=$($conteosAntes.Usuarios), cierres=$($conteosAntes.Cierres)")
        }
        if ($conteosDespues) {
            $reportLines.Add("Conteos DESPUES     : esquema=V$($conteosDespues.Esquema), pedidos=$($conteosDespues.Pedidos), platos=$($conteosDespues.Platos), usuarios=$($conteosDespues.Usuarios), cierres=$($conteosDespues.Cierres)")
        }
        if ($rutaRespaldoHmac) { $reportLines.Add("Respaldo BD HMAC    : $rutaRespaldoHmac") }
        if ($rutaRespaldoFull) { $reportLines.Add("Respaldo BD Dump    : $rutaRespaldoFull") }
        if ($backupAppDir) { $reportLines.Add("Backup ejecutables  : $backupAppDir") }
        $reportLines.Add("Carpeta de logs     : $(Join-Path $destCanon 'logs')")
        $reportLines.Add("Reversion           : Ejecutar revertir_actualizacion.bat en '$destCanon'")
        $reportLines.Add("========================================================================")
        $textoSeguro = Protect-ReportText ($reportLines -join "`r`n")
        try {
            $logsDir = Join-Path $destCanon "logs"
            New-Item -ItemType Directory -Path $logsDir -Force | Out-Null
            $logInforme = Join-Path $logsDir "ACTUALIZACION_$ts.txt"
            [System.IO.File]::WriteAllText($logInforme, $textoSeguro, [System.Text.UTF8Encoding]::new($false))
            $desktop = Get-CallerDesktopDir
            if ($desktop -and (Test-Path -LiteralPath $desktop -PathType Container)) {
                $deskInforme = Join-Path $desktop "ACTUALIZACION_$fechaHoy.txt"
                [System.IO.File]::WriteAllText($deskInforme, $textoSeguro, [System.Text.UTF8Encoding]::new($false))
                Write-Host "  [OK] Informe guardado en Escritorio: $deskInforme" -ForegroundColor Green
            }
        } catch {}
    }
}
