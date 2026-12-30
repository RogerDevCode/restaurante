<#
.SYNOPSIS
    Script de PowerShell para Windows 11 que regenera y empaqueta la carpeta
    'Restaurante_Ejecutable' y crea su archivo ZIP 'Restaurante_Ejecutable.zip'.

.DESCRIPTION
    1. Verifica Java 21 y compila con Apache Ant si no se pasa -SkipCompile.
    2. Actualiza solo artefactos gestionados (preserva .env, licencia.lic, runtime/, respaldos/, logs/, pdf/, facturas/).
    3. Incluye los 4 JARs principales, los 9 JARs en lib/ (incl. Jackson 2.23.0),
       subcarpeta mantenimiento_avanzado/, VERSION.txt y ARTEFACTOS.sha256 sin licencia.lic ni runtime/cache/*.
    4. Genera 'Restaurante_Ejecutable.zip' desde staging limpio sin secretos.

.PARAMETER SkipCompile
    Omite la compilacion con Ant si ya existen los JARs en dist/.
#>

[CmdletBinding()]
param(
    [switch]$SkipCompile,
    [ValidateSet("PRODUCCION", "DEMO")]
    [string]$BuildMode = "PRODUCCION"
)

try {
    [Console]::OutputEncoding = [System.Text.Encoding]::UTF8
    $OutputEncoding = [System.Text.Encoding]::UTF8
} catch {}

$ProjectRoot = $PSScriptRoot
if (-not $ProjectRoot) { $ProjectRoot = Split-Path -Parent $MyInvocation.MyCommand.Path }
if (-not $ProjectRoot) { $ProjectRoot = (Get-Location).Path }

Set-Location -LiteralPath $ProjectRoot

$OutputDir      = Join-Path $ProjectRoot "Restaurante_Ejecutable"
$DistJar        = Join-Path $ProjectRoot "dist\Restaurante.jar"
$DistBackendJar = Join-Path $ProjectRoot "dist\RestauranteBackend.jar"
$DistClienteJar = Join-Path $ProjectRoot "dist\RestauranteCliente.jar"
$LibDir         = Join-Path $ProjectRoot "librerias"

function Resolve-AppVersion {
    $pomPath = Join-Path $ProjectRoot "pom.xml"
    if (Test-Path -LiteralPath $pomPath -PathType Leaf) {
        $txt = [System.IO.File]::ReadAllText($pomPath, [System.Text.Encoding]::UTF8)
        if ($txt -match '(?s)<artifactId>restaurante-parent</artifactId>.*?<version>([^<]+)</version>') {
            return $Matches[1].Trim()
        }
    }
    return "2.1.0"
}

function Resolve-DbSchema {
    $vsPath = Join-Path $ProjectRoot "restaurante-shared\src\main\java\com\restaurante\shared\config\VersionSistema.java"
    if (Test-Path -LiteralPath $vsPath -PathType Leaf) {
        $txt = [System.IO.File]::ReadAllText($vsPath, [System.Text.Encoding]::UTF8)
        if ($txt -match 'VERSION_ESQUEMA_BD\s*=\s*(\d+)') { return $Matches[1] }
    }
    return "27"
}

$appVer = Resolve-AppVersion
$dbSchema = Resolve-DbSchema
$buildDate = (Get-Date).ToUniversalTime().ToString("yyyy-MM-dd")
$buildDateCompact = $buildDate.Replace("-", "")
$ZipFile = Join-Path $ProjectRoot ("Restaurante_Ejecutable_v" + $appVer + "_BD-V" + $dbSchema + "_" + $buildDateCompact + ".zip")

function Resolve-LauncherJar {
    $distLauncher = Join-Path $ProjectRoot "dist\RestauranteLauncher.jar"
    if (Test-Path -LiteralPath $distLauncher -PathType Leaf) { return $distLauncher }
    $targetDir = Join-Path $ProjectRoot "restaurante-launcher\target"
    if (Test-Path -LiteralPath $targetDir -PathType Container) {
        $cand = Get-ChildItem -LiteralPath $targetDir -Filter "restaurante-launcher-*.jar" -File -ErrorAction SilentlyContinue |
            Where-Object { $_.Name -notlike "original-*" } | Sort-Object Name | Select-Object -Last 1
        if ($cand) { return $cand.FullName }
    }
    return $null
}

Write-Host ""
Write-Host "================================================================================" -ForegroundColor Cyan
Write-Host "  REGENERADOR Y EMPAQUETADOR DE RESTAURANTE_EJECUTABLE (WINDOWS 11 / JDK 21)   " -ForegroundColor Yellow
Write-Host "================================================================================" -ForegroundColor Cyan
Write-Host "  Directorio del proyecto : $ProjectRoot" -ForegroundColor Gray
Write-Host "  Destino ejecutable      : $OutputDir" -ForegroundColor Gray
Write-Host "  Archivo ZIP final       : $ZipFile" -ForegroundColor Gray
Write-Host "================================================================================" -ForegroundColor Cyan
Write-Host ""

Write-Host "[1/6] Verificando entorno Java 21..." -ForegroundColor Cyan
$javaCmd = Get-Command java.exe -ErrorAction SilentlyContinue
if (-not $javaCmd -and $env:JAVA_HOME) {
    $candidatoJava = Join-Path $env:JAVA_HOME "bin\java.exe"
    if (Test-Path -LiteralPath $candidatoJava) { $javaCmd = $candidatoJava }
}
if ($javaCmd) {
    Write-Host "  [OK] Java disponible." -ForegroundColor Green
} else {
    Write-Host "  [ADVERTENCIA] No se detecto java.exe en PATH ni JAVA_HOME." -ForegroundColor Yellow
}

Write-Host "`n[2/6] Verificando compilacion del proyecto..." -ForegroundColor Cyan
function Find-AntExecutable {
    $cmd = Get-Command ant.bat -ErrorAction SilentlyContinue
    if (-not $cmd) { $cmd = Get-Command ant.cmd -ErrorAction SilentlyContinue }
    if (-not $cmd) { $cmd = Get-Command ant -ErrorAction SilentlyContinue }
    if ($cmd) { return $cmd.Source }
    foreach ($patron in @(
        "C:\Program Files\NetBeans*\extide\ant\bin\ant.bat",
        "C:\Program Files\Apache NetBeans*\extide\ant\bin\ant.bat",
        "$env:ProgramFiles\NetBeans*\extide\ant\bin\ant.bat",
        "$env:ProgramFiles\Apache NetBeans*\extide\ant\bin\ant.bat",
        "$env:LOCALAPPDATA\Programs\NetBeans*\extide\ant\bin\ant.bat",
        "$env:LOCALAPPDATA\Programs\Apache NetBeans*\extide\ant\bin\ant.bat"
    )) {
        $hallados = Resolve-Path -Path $patron -ErrorAction SilentlyContinue
        if ($hallados) { return $hallados[-1].Path }
    }
    if ($env:ANT_HOME -and (Test-Path "$env:ANT_HOME\bin\ant.bat")) { return "$env:ANT_HOME\bin\ant.bat" }
    return $null
}

$antExe = Find-AntExecutable
if (-not $SkipCompile -and $antExe) {
    Write-Host "  [INFO] Compilando con Apache Ant ($antExe)..." -ForegroundColor Gray
    & $antExe clean jar
    if ($LASTEXITCODE -ne 0) {
        Write-Host "  [ERROR] La compilacion con Ant finalizo con codigo $LASTEXITCODE." -ForegroundColor Red
        exit 1
    }
} elseif (-not (Test-Path -LiteralPath $DistJar)) {
    Write-Host "  [ERROR] No se encontro '$DistJar' ni Ant." -ForegroundColor Red
    exit 1
}

$DistLauncherJar = Resolve-LauncherJar
if (-not $DistLauncherJar) {
    Write-Host "  [ERROR] No se encontro RestauranteLauncher.jar en dist\ ni en restaurante-launcher\target\." -ForegroundColor Red
    exit 1
}

Write-Host "`n[3/6] Preparando actualizacion no destructiva de '$OutputDir'..." -ForegroundColor Cyan
Write-Host "  [INFO] Se preservan runtime/, respaldos/, licencia.lic, .env, logs/, pdf/ y facturas/." -ForegroundColor Gray

Write-Host "`n[4/6] Actualizando artefactos gestionados de Restaurante_Ejecutable..." -ForegroundColor Cyan
foreach ($carpeta in @(
    $OutputDir,
    (Join-Path $OutputDir "lib"),
    (Join-Path $OutputDir "mantenimiento_avanzado"),
    (Join-Path $OutputDir "logs"),
    (Join-Path $OutputDir "pdf"),
    (Join-Path $OutputDir "facturas")
)) {
    if (-not (Test-Path -LiteralPath $carpeta)) { New-Item -ItemType Directory -LiteralPath $carpeta -Force | Out-Null }
}

$libOutputDir = Join-Path $OutputDir "lib"
Get-ChildItem -LiteralPath $libOutputDir -Filter "*.jar" -File -ErrorAction SilentlyContinue | Remove-Item -Force -ErrorAction SilentlyContinue

Copy-Item -LiteralPath $DistJar -Destination (Join-Path $OutputDir "Restaurante.jar") -Force
if (-not (Test-Path -LiteralPath $DistBackendJar)) { throw "Falta '$DistBackendJar'." }
if (-not (Test-Path -LiteralPath $DistClienteJar)) { throw "Falta '$DistClienteJar'." }
Copy-Item -LiteralPath $DistBackendJar -Destination (Join-Path $OutputDir "RestauranteBackend.jar") -Force
Copy-Item -LiteralPath $DistClienteJar -Destination (Join-Path $OutputDir "RestauranteCliente.jar") -Force
Copy-Item -LiteralPath $DistLauncherJar -Destination (Join-Path $OutputDir "RestauranteLauncher.jar") -Force

$libreriasRuntime = @(
    "AbsoluteLayout.jar",
    "itextpdf-5.5.13.4.jar",
    "mysql-connector-j-8.0.31.jar",
    "pdfbox-2.0.31.jar",
    "fontbox-2.0.31.jar",
    "commons-logging-1.2.jar",
    "jackson-core-2.23.0.jar",
    "jackson-databind-2.23.0.jar",
    "jackson-annotations-2.23.jar"
)
foreach ($lib in $libreriasRuntime) {
    $origen = Join-Path $LibDir $lib
    if (-not (Test-Path -LiteralPath $origen)) { $origen = Join-Path (Join-Path $ProjectRoot "dist\lib") $lib }
    if (-not (Test-Path -LiteralPath $origen)) { throw "No se encontro la libreria requerida: $lib" }
    Copy-Item -LiteralPath $origen -Destination (Join-Path $libOutputDir $lib) -Force
}

$filesRaiz = @(
    "BD.sql",
    "BD-con-platos.sql",
    "actualizar_bd.sql",
    "iniciar_restaurante.bat",
    "iniciar_restaurante.sh",
    "iniciar_backend.bat",
    "iniciar_backend.sh",
    "iniciar_cliente.bat",
    "iniciar_cliente.sh",
    "iniciar_restaurante_silencioso.vbs",
    "instalacion_completa_un_clic.bat",
    "instalacion_completa_un_clic_vzla.bat",
    "instalador_inteligente_1clic.ps1",
    "actualizar_sistema.bat",
    "actualizar_sistema.ps1",
    "revertir_actualizacion.bat",
    "revertir_actualizacion.ps1",
    "verificar_version_bd.bat",
    "configurar_mysql.ps1",
    "listar_impresoras.bat",
    "icono_restaurante.ico",
    "icono_restaurante.png",
    "capip_publica.der",
    "licencia_demo.lic",
    "LEEME_INSTRUCCIONES.txt",
    "LEEME_ACTUALIZACION.txt",
    "RESUMEN_CAMBIOS_Y_USO.txt"
)

$filesMantenimiento = @(
    "limpiar_para_comenzar_hoy.sql",
    "limpiar_total_desde_cero.sql",
    "clean-db.bat",
    "clean-db.sh",
    "demo_7dias_windows.bat",
    "demo_7dias_windows.ps1",
    "eliminar_ventas_y_tickets.sql",
    "eliminar_ventas_y_tickets.bat",
    "eliminar_ventas_y_tickets.sh",
    "limpiar_sql_ventas.py",
    "actualizar_bd.bat",
    "configurar_tunel_remoto.bat"
)

foreach ($f in $filesRaiz) {
    $src = Join-Path $ProjectRoot $f
    if (Test-Path -LiteralPath $src -PathType Leaf) {
        Copy-Item -LiteralPath $src -Destination (Join-Path $OutputDir $f) -Force
    }
}
$mantOutputDir = Join-Path $OutputDir "mantenimiento_avanzado"
foreach ($m in $filesMantenimiento) {
    $oldRoot = Join-Path $OutputDir $m
    if (Test-Path -LiteralPath $oldRoot -PathType Leaf) { Remove-Item -LiteralPath $oldRoot -Force -ErrorAction SilentlyContinue }
    $src = Join-Path $ProjectRoot $m
    if (Test-Path -LiteralPath $src -PathType Leaf) {
        Copy-Item -LiteralPath $src -Destination (Join-Path $mantOutputDir $m) -Force
    }
}

$envExampleOrigen = Join-Path $ProjectRoot ".env.example"
$envExampleDestino = Join-Path $OutputDir ".env.example"
if (Test-Path -LiteralPath $envExampleOrigen -PathType Leaf) {
    Copy-Item -LiteralPath $envExampleOrigen -Destination $envExampleDestino -Force
}

$gitCommit = "local"
try {
    $gc = (& git -C $ProjectRoot rev-parse --short HEAD 2>$null)
    if ($LASTEXITCODE -eq 0 -and $gc) { $gitCommit = $gc.Trim() }
} catch {}

$versionLines = @(
    "APP_VERSION=$appVer",
    "BUILD_DATE=$buildDate",
    "GIT_COMMIT=$gitCommit",
    "DB_SCHEMA=$dbSchema",
    "BUILD_MODE=$BuildMode"
)
[System.IO.File]::WriteAllLines((Join-Path $OutputDir "VERSION.txt"), $versionLines, [System.Text.UTF8Encoding]::new($false))

Write-Host "`n[5/6] Validando integridad funcional de la carpeta regenerada..." -ForegroundColor Cyan
$errores = 0
foreach ($ac in @(
    "Restaurante.jar", "RestauranteBackend.jar", "RestauranteCliente.jar", "RestauranteLauncher.jar",
    "iniciar_backend.bat", "iniciar_cliente.bat", "iniciar_restaurante.bat",
    "actualizar_sistema.bat", "actualizar_sistema.ps1", "revertir_actualizacion.bat", "revertir_actualizacion.ps1",
    "verificar_version_bd.bat", "VERSION.txt", "LEEME_ACTUALIZACION.txt",
    "BD.sql", "actualizar_bd.sql", ".env.example", "capip_publica.der", "licencia_demo.lic",
    "mantenimiento_avanzado\clean-db.bat"
)) {
    if (-not (Test-Path -LiteralPath (Join-Path $OutputDir $ac) -PathType Leaf)) {
        Write-Host "  [FALLA] Falta el archivo critico '$ac'." -ForegroundColor Red
        $errores++
    }
}
foreach ($lib in $libreriasRuntime) {
    if (-not (Test-Path -LiteralPath (Join-Path $libOutputDir $lib) -PathType Leaf)) {
        Write-Host "  [FALLA] Falta libreria lib\$lib." -ForegroundColor Red
        $errores++
    }
}
if ($errores -gt 0) { exit 1 }
Write-Host "  [OK] Validacion de integridad 100% superada." -ForegroundColor Green

Write-Host "`n[6/6] Generando archivo comprimido ZIP..." -ForegroundColor Cyan
$zipStageRoot = $null
$zipTemporal = "$ZipFile.tmp.zip"
try {
    $zipStageRoot = Join-Path ([System.IO.Path]::GetTempPath()) ("restaurante-release-" + [guid]::NewGuid().ToString("N"))
    $zipStage = Join-Path $zipStageRoot "Restaurante_Ejecutable"
    New-Item -ItemType Directory -Path $zipStage -Force | Out-Null
    foreach ($sub in @("lib", "mantenimiento_avanzado", "logs", "pdf", "facturas")) {
        New-Item -ItemType Directory -Path (Join-Path $zipStage $sub) -Force | Out-Null
    }
    foreach ($jarName in @("Restaurante.jar", "RestauranteBackend.jar", "RestauranteCliente.jar", "RestauranteLauncher.jar")) {
        Copy-Item -LiteralPath (Join-Path $OutputDir $jarName) -Destination (Join-Path $zipStage $jarName) -Force
    }
    Copy-Item -Path (Join-Path $libOutputDir "*.jar") -Destination (Join-Path $zipStage "lib") -Force
    foreach ($f in $filesRaiz) {
        $fSrc = Join-Path $OutputDir $f
        if (Test-Path -LiteralPath $fSrc -PathType Leaf) { Copy-Item -LiteralPath $fSrc -Destination (Join-Path $zipStage $f) -Force }
    }
    foreach ($m in $filesMantenimiento) {
        $mSrc = Join-Path $mantOutputDir $m
        if (Test-Path -LiteralPath $mSrc -PathType Leaf) { Copy-Item -LiteralPath $mSrc -Destination (Join-Path (Join-Path $zipStage "mantenimiento_avanzado") $m) -Force }
    }
    Copy-Item -LiteralPath $envExampleDestino -Destination (Join-Path $zipStage ".env.example") -Force
    Copy-Item -LiteralPath (Join-Path $OutputDir "VERSION.txt") -Destination (Join-Path $zipStage "VERSION.txt") -Force

    # Generar manifiesto SHA-256 SIN licencia.lic ni runtime/cache/*
    $shaLines = New-Object System.Collections.Generic.List[string]
    Get-ChildItem -LiteralPath $zipStage -Recurse -File | Sort-Object FullName | ForEach-Object {
        $rel = $_.FullName.Substring($zipStage.Length + 1).Replace("\", "/")
        if ($rel -eq "licencia.lic" -or $rel -like "runtime/cache/*") { return }
        $hash = (Get-FileHash -LiteralPath $_.FullName -Algorithm SHA256).Hash.ToLowerInvariant()
        $shaLines.Add("$hash  $rel")
    }
    [System.IO.File]::WriteAllLines((Join-Path $zipStage "ARTEFACTOS.sha256"), $shaLines.ToArray(), [System.Text.UTF8Encoding]::new($false))
    [System.IO.File]::WriteAllLines((Join-Path $OutputDir "ARTEFACTOS.sha256"), $shaLines.ToArray(), [System.Text.UTF8Encoding]::new($false))

    # Incluir runtime/cache/* DESPUES de calcular ARTEFACTOS.sha256
    $cacheOrigen = Join-Path $OutputDir "runtime\cache"
    if (Test-Path -LiteralPath $cacheOrigen -PathType Container) {
        $cacheItems = Get-ChildItem -LiteralPath $cacheOrigen -File -ErrorAction SilentlyContinue
        if ($cacheItems) {
            $cacheStage = Join-Path $zipStage "runtime\cache"
            New-Item -ItemType Directory -Path $cacheStage -Force | Out-Null
            Copy-Item -Path (Join-Path $cacheOrigen "*") -Destination $cacheStage -Recurse -Force
            Write-Host "  [OK] Cache offline runtime/cache/ incluido en el paquete ZIP (fuera de ARTEFACTOS.sha256)." -ForegroundColor Green
        }
    }

    if (Test-Path -LiteralPath $zipTemporal) { Remove-Item -LiteralPath $zipTemporal -Force }
    Compress-Archive -Path $zipStage -DestinationPath $zipTemporal -Force
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $zipLectura = [System.IO.Compression.ZipFile]::OpenRead($zipTemporal)
    try {
        $archivosProhibidos = @($zipLectura.Entries | Where-Object {
            ($_.FullName -match '(^|/)\.env($|\.)' -and $_.FullName -notmatch '/\.env\.example$') -or
            $_.FullName -match '(^|/)licencia\.lic$' -or
            $_.FullName -match 'runtime/mysql-data/' -or
            $_.FullName -match '(?i)privada' -or
            $_.FullName -match '\.(key|pem|p12|jks|sql\.gz|log)$'
        })
    } finally {
        $zipLectura.Dispose()
    }
    if ($archivosProhibidos.Count -gt 0) {
        throw "El ZIP contiene archivos prohibidos: $($archivosProhibidos.FullName -join ', ')"
    }
    Move-Item -LiteralPath $zipTemporal -Destination $ZipFile -Force
    Write-Host "  [OK] Archivo ZIP generado exitosamente: $ZipFile" -ForegroundColor Green
} catch {
    Write-Host "  [ERROR] Falla al comprimir el archivo ZIP: $_" -ForegroundColor Red
    exit 1
} finally {
    if ($zipStageRoot -and (Test-Path -LiteralPath $zipStageRoot)) { Remove-Item -LiteralPath $zipStageRoot -Recurse -Force -ErrorAction SilentlyContinue }
    if ($zipTemporal -and (Test-Path -LiteralPath $zipTemporal)) { Remove-Item -LiteralPath $zipTemporal -Force -ErrorAction SilentlyContinue }
}
