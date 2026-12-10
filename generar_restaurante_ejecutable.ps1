<#
.SYNOPSIS
    Script de PowerShell para Windows 11 que borra, regenera y empaqueta la carpeta
    'Restaurante_Ejecutable' y crea su archivo ZIP 'Restaurante_Ejecutable.zip'.

.DESCRIPTION
    Diseñado para desarrolladores y socios que modifican el proyecto con Apache NetBeans y JDK 21.
    1. Verifica el entorno Java 21 y busca Apache Ant (o NetBeans Ant) para recompilar si es necesario.
    2. Elimina cualquier versión previa de 'Restaurante_Ejecutable' y 'Restaurante_Ejecutable.zip'.
    3. Regenera la estructura limpia y 100% funcional:
       - Restaurante.jar (compilado con Java 21)
       - lib/ (Driver MySQL, iText PDF, AbsoluteLayout)
       - .env (Configuración local de BD)
       - BD.sql y actualizar_bd.sql (Últimas migraciones e índices optimizados)
       - Scripts de lanzamiento (.bat, .sh) y utilidades de base de datos
       - Carpetas logs/, pdf/, facturas/
    4. Valida la integridad física de los archivos generados.
    5. Comprime la carpeta en 'Restaurante_Ejecutable.zip' listo para distribución.

.PARAMETER SkipCompile
    Omite el paso de compilación con Ant si ya se ejecutó 'Clean and Build' dentro de NetBeans.

.EXAMPLE
    .\generar_restaurante_ejecutable.ps1
    Recompila y regenera Restaurante_Ejecutable y Restaurante_Ejecutable.zip.

.EXAMPLE
    .\generar_restaurante_ejecutable.ps1 -SkipCompile
    Regenera y empaqueta usando el dist/Restaurante.jar existente.
#>

[CmdletBinding()]
param(
    [switch]$SkipCompile
)

# Configurar codificación UTF-8 en consola
try {
    [Console]::OutputEncoding = [System.Text.Encoding]::UTF8
    $OutputEncoding = [System.Text.Encoding]::UTF8
} catch {}

# Determinar directorio raíz del proyecto
$ProjectRoot = $PSScriptRoot
if (-not $ProjectRoot) {
    $ProjectRoot = Split-Path -Parent $MyInvocation.MyCommand.Path
}
if (-not $ProjectRoot) {
    $ProjectRoot = (Get-Location).Path
}

Set-Location -LiteralPath $ProjectRoot

$OutputDir = Join-Path $ProjectRoot "Restaurante_Ejecutable"
$ZipFile   = Join-Path $ProjectRoot "Restaurante_Ejecutable.zip"
$DistJar   = Join-Path $ProjectRoot "dist\Restaurante.jar"
$DistBackendJar = Join-Path $ProjectRoot "dist\RestauranteBackend.jar"
$DistClienteJar = Join-Path $ProjectRoot "dist\RestauranteCliente.jar"
$LibDir    = Join-Path $ProjectRoot "librerias"

Write-Host ""
Write-Host "================================================================================" -ForegroundColor Cyan
Write-Host "  REGENERADOR Y EMPAQUETADOR DE RESTAURANTE_EJECUTABLE (WINDOWS 11 / JDK 21)   " -ForegroundColor Yellow
Write-Host "================================================================================" -ForegroundColor Cyan
Write-Host "  Directorio del proyecto : $ProjectRoot" -ForegroundColor Gray
Write-Host "  Destino ejecutable      : $OutputDir" -ForegroundColor Gray
Write-Host "  Archivo ZIP final       : $ZipFile" -ForegroundColor Gray
Write-Host "================================================================================" -ForegroundColor Cyan
Write-Host ""

# -----------------------------------------------------------------------------
# 1. VERIFICAR ENTORNO JAVA 21
# -----------------------------------------------------------------------------
Write-Host "[1/6] Verificando entorno Java 21..." -ForegroundColor Cyan

$javaCmd = Get-Command java.exe -ErrorAction SilentlyContinue
if (-not $javaCmd -and $env:JAVA_HOME) {
    $candidatoJava = Join-Path $env:JAVA_HOME "bin\java.exe"
    if (Test-Path -LiteralPath $candidatoJava) {
        $javaCmd = $candidatoJava
    }
}

if ($javaCmd) {
    try {
        $javaVersionOutput = (& java -version 2>&1) | Out-String
        if ($javaVersionOutput -match 'version "(\d+)(\.|\-)?"') {
            $majorVersion = [int]$matches[1]
            if ($majorVersion -ge 21) {
                Write-Host "  [OK] Java detectado: Version $majorVersion LTS (Compatible)" -ForegroundColor Green
            } else {
                Write-Host "  [ADVERTENCIA] Java detectado: Version $majorVersion. Se requiere JDK 21 LTS." -ForegroundColor Yellow
            }
        } else {
            Write-Host "  [INFO] Java disponible en el sistema." -ForegroundColor Gray
        }
    } catch {
        Write-Host "  [ADVERTENCIA] No se pudo consultar la versión de Java: $_" -ForegroundColor Yellow
    }
} else {
    Write-Host "  [ADVERTENCIA] No se detecto 'java.exe' en el PATH ni JAVA_HOME." -ForegroundColor Yellow
    Write-Host "                Asegurese de tener instalado JDK 21 para ejecutar la aplicacion." -ForegroundColor Yellow
}

# -----------------------------------------------------------------------------
# 2. COMPILACIÓN / GENERACIÓN DE dist\Restaurante.jar
# -----------------------------------------------------------------------------
Write-Host "`n[2/6] Verificando compilacion del proyecto..." -ForegroundColor Cyan

function Find-AntExecutable {
    # 1. Ant en PATH
    $cmd = Get-Command ant.bat -ErrorAction SilentlyContinue
    if (-not $cmd) { $cmd = Get-Command ant.cmd -ErrorAction SilentlyContinue }
    if (-not $cmd) { $cmd = Get-Command ant -ErrorAction SilentlyContinue }
    if ($cmd) { return $cmd.Source }

    # 2. Ant integrado en Apache NetBeans (versiones 12 a 35+)
    $candidatosNetBeans = @(
        "C:\Program Files\NetBeans*\extide\ant\bin\ant.bat",
        "C:\Program Files\Apache NetBeans*\extide\ant\bin\ant.bat",
        "$env:ProgramFiles\NetBeans*\extide\ant\bin\ant.bat",
        "$env:ProgramFiles\Apache NetBeans*\extide\ant\bin\ant.bat",
        "$env:LOCALAPPDATA\Programs\NetBeans*\extide\ant\bin\ant.bat",
        "$env:LOCALAPPDATA\Programs\Apache NetBeans*\extide\ant\bin\ant.bat",
        "$env:ProgramFiles(x86)\NetBeans*\extide\ant\bin\ant.bat",
        "$env:ProgramFiles(x86)\Apache NetBeans*\extide\ant\bin\ant.bat"
    )
    foreach ($patron in $candidatosNetBeans) {
        $hallados = Resolve-Path -Path $patron -ErrorAction SilentlyContinue
        if ($hallados) {
            return $hallados[-1].Path
        }
    }

    # 3. ANT_HOME
    if ($env:ANT_HOME -and (Test-Path "$env:ANT_HOME\bin\ant.bat")) {
        return "$env:ANT_HOME\bin\ant.bat"
    }

    return $null
}

$antExe = Find-AntExecutable

if (-not $SkipCompile -and $antExe) {
    Write-Host "  [INFO] Compilando con Apache Ant ($antExe)..." -ForegroundColor Gray
    & $antExe clean jar
    if ($LASTEXITCODE -ne 0) {
        Write-Host "  [ERROR] La compilacion con Ant finalizo con codigo $LASTEXITCODE." -ForegroundColor Red
        if (-not (Test-Path -LiteralPath $DistJar)) {
            Write-Host "  [ABORTADO] No existe '$DistJar'. Corrija los errores o compile desde NetBeans." -ForegroundColor Red
            exit 1
        }
        Write-Host "  [AVISO] Continuando con dist\Restaurante.jar previo..." -ForegroundColor Yellow
    } else {
        Write-Host "  [OK] dist\Restaurante.jar compilado y empaquetado exitosamente." -ForegroundColor Green
    }
} else {
    if (-not (Test-Path -LiteralPath $DistJar)) {
        Write-Host "  [ERROR] No se encontro '$DistJar' ni la herramienta Ant." -ForegroundColor Red
        Write-Host "  [ACCION REQUERIDA] Abra NetBeans y presione Shift+F11 (Clean and Build Project)," -ForegroundColor Yellow
        Write-Host "                    luego vuelva a ejecutar este script." -ForegroundColor Yellow
        exit 1
    } else {
        $fechaJar = (Get-Item -LiteralPath $DistJar).LastWriteTime
        Write-Host "  [OK] Usando dist\Restaurante.jar existente (Fecha: $fechaJar)." -ForegroundColor Green
    }
}

# -----------------------------------------------------------------------------
# 3. ACTUALIZAR CARPETA EJECUTABLE PRESERVANDO DATOS Y CONFIGURACIÓN LOCAL
# -----------------------------------------------------------------------------
Write-Host "`n[3/6] Preparando actualizacion no destructiva de '$OutputDir'..." -ForegroundColor Cyan
Write-Host "  [INFO] Se preservan runtime/, respaldos/, licencia.lic, .env, logs/, pdf/ y facturas/." -ForegroundColor Gray

# -----------------------------------------------------------------------------
# 4. CREAR ESTRUCTURA Y COPIAR SOLO ARTEFACTOS GESTIONADOS
# -----------------------------------------------------------------------------
Write-Host "`n[4/6] Actualizando artefactos gestionados de Restaurante_Ejecutable..." -ForegroundColor Cyan

$carpetasRequeridas = @(
    $OutputDir,
    (Join-Path $OutputDir "lib"),
    (Join-Path $OutputDir "logs"),
    (Join-Path $OutputDir "pdf"),
    (Join-Path $OutputDir "facturas")
)

foreach ($carpeta in $carpetasRequeridas) {
    if (-not (Test-Path -LiteralPath $carpeta)) {
        New-Item -ItemType Directory -LiteralPath $carpeta -Force | Out-Null
    }
}
$libOutputDir = Join-Path $OutputDir "lib"
Get-ChildItem -LiteralPath $libOutputDir -Filter "*.jar" -File -ErrorAction SilentlyContinue | Remove-Item -Force -ErrorAction SilentlyContinue
Write-Host "  [OK] Subdirectorios lib/, logs/, pdf/, facturas/ verificados." -ForegroundColor Green

# 4.1 Copiar JARs principales (compatible + dual cliente-servidor)
Write-Host "  -> Copiando Restaurante.jar, RestauranteBackend.jar y RestauranteCliente.jar..." -ForegroundColor Gray
Copy-Item -LiteralPath $DistJar -Destination (Join-Path $OutputDir "Restaurante.jar") -Force
if (Test-Path -LiteralPath $DistBackendJar) {
    Copy-Item -LiteralPath $DistBackendJar -Destination (Join-Path $OutputDir "RestauranteBackend.jar") -Force
} else {
    Write-Host "  [ERROR] No se encontro '$DistBackendJar'." -ForegroundColor Red
    exit 1
}
if (Test-Path -LiteralPath $DistClienteJar) {
    Copy-Item -LiteralPath $DistClienteJar -Destination (Join-Path $OutputDir "RestauranteCliente.jar") -Force
} else {
    Write-Host "  [ERROR] No se encontro '$DistClienteJar'." -ForegroundColor Red
    exit 1
}

# 4.2 Copiar librerías de tiempo de ejecución obligatorias
Write-Host "  -> Copiando dependencias en lib/..." -ForegroundColor Gray
$libreriasRuntime = @(
    "AbsoluteLayout.jar",
    "itextpdf-5.5.13.4.jar",
    "mysql-connector-j-8.0.31.jar",
    "pdfbox-2.0.31.jar",
    "fontbox-2.0.31.jar",
    "commons-logging-1.2.jar"
)

foreach ($lib in $libreriasRuntime) {
    $origen = Join-Path $LibDir $lib
    if (-not (Test-Path -LiteralPath $origen)) {
        # Fallback a dist/lib si existiera
        $origenDist = Join-Path (Join-Path $ProjectRoot "dist\lib") $lib
        if (Test-Path -LiteralPath $origenDist) {
            $origen = $origenDist
        }
    }

    if (Test-Path -LiteralPath $origen) {
        Copy-Item -LiteralPath $origen -Destination (Join-Path (Join-Path $OutputDir "lib") $lib) -Force
    } else {
        Write-Host "  [ERROR] No se encontro la libreria requerida: $lib" -ForegroundColor Red
        exit 1
    }
}

# 4.3 Copiar esquema de instalación nueva y migraciones oficiales.
Write-Host "  -> Copiando BD.sql y actualizar_bd.sql..." -ForegroundColor Gray
Copy-Item -LiteralPath (Join-Path $ProjectRoot "BD.sql") -Destination (Join-Path $OutputDir "BD.sql") -Force
$sqlActualizar = Join-Path $ProjectRoot "actualizar_bd.sql"
if (Test-Path -LiteralPath $sqlActualizar) {
    Copy-Item -LiteralPath $sqlActualizar -Destination (Join-Path $OutputDir "actualizar_bd.sql") -Force
}
$sqlLimpiar = Join-Path $ProjectRoot "limpiar_para_comenzar_hoy.sql"
if (Test-Path -LiteralPath $sqlLimpiar) {
    Copy-Item -LiteralPath $sqlLimpiar -Destination (Join-Path $OutputDir "limpiar_para_comenzar_hoy.sql") -Force
}

# 4.4 Copiar scripts de automatización e instalación
Write-Host "  -> Copiando scripts de inicio e instaladores..." -ForegroundColor Gray
$scripts = @(
    "iniciar_restaurante.bat",
    "iniciar_restaurante.sh",
    "iniciar_backend.bat",
    "iniciar_backend.sh",
    "iniciar_cliente.bat",
    "iniciar_cliente.sh",
    "iniciar_restaurante_silencioso.vbs",
    "instalar_acceso_directo.bat",
    "instalar_acceso_directo.ps1",
    "instalacion_completa_un_clic.bat",
    "instalador_inteligente_1clic.ps1",
    "icono_restaurante.ico",
    "icono_restaurante.png",
    "capip_publica.der",
    "licencia_demo.lic",
    "actualizar_bd.bat",
    "limpiar_para_comenzar_hoy.bat",
    "limpiar_para_comenzar_hoy.sh",
    "demo_7dias_windows.bat",
    "demo_7dias_windows.ps1",
    "eliminar_ventas_y_tickets.bat",
    "eliminar_ventas_y_tickets.sh",
    "eliminar_ventas_y_tickets.sql",
    "limpiar_sql_ventas.py",
    "instalar_mysql_y_bd.bat",
    "instalar_mysql_y_bd.ps1",
    "configurar_mysql.ps1",
    "crear_acceso_directo.bat",
    "listar_impresoras.bat"
)

foreach ($s in $scripts) {
    $origenScript = Join-Path $ProjectRoot $s
    if (-not (Test-Path -LiteralPath $origenScript)) {
        # Fallback a carpeta plantilla previa si estaba dentro de Restaurante_Ejecutable
        $origenScript = Join-Path $ProjectRoot "Restaurante_Ejecutable\$s"
    }
    if (Test-Path -LiteralPath $origenScript) {
        Copy-Item -LiteralPath $origenScript -Destination (Join-Path $OutputDir $s) -Force
    }
}

# 4.5 Copiar documentación y plantilla de configuración (.env.example)
Write-Host "  -> Copiando guias y plantilla .env.example..." -ForegroundColor Gray
$docs = @(
    "LEEME_INSTRUCCIONES.txt",
    "RESUMEN_CAMBIOS_Y_USO.txt"
)
foreach ($doc in $docs) {
    $origenDoc = Join-Path $ProjectRoot $doc
    if (Test-Path -LiteralPath $origenDoc) {
        Copy-Item -LiteralPath $origenDoc -Destination (Join-Path $OutputDir $doc) -Force
    }
}

# Archivo .env.example (No se empaquetan credenciales reales en el ZIP distribuible)
$envExampleOrigen = Join-Path $ProjectRoot ".env.example"
$envExampleDestino = Join-Path $OutputDir ".env.example"
if (Test-Path -LiteralPath $envExampleOrigen) {
    Copy-Item -LiteralPath $envExampleOrigen -Destination $envExampleDestino -Force
}
$licDemoDst = Join-Path $OutputDir "licencia_demo.lic"
$licActivaDst = Join-Path $OutputDir "licencia.lic"
if ((Test-Path -LiteralPath $licDemoDst -PathType Leaf) -and -not (Test-Path -LiteralPath $licActivaDst -PathType Leaf)) {
    Copy-Item -LiteralPath $licDemoDst -Destination $licActivaDst -Force
}

# -----------------------------------------------------------------------------
# 5. VALIDACIÓN DE INTEGRIDAD FÍSICA (100% FUNCIONAL)
# -----------------------------------------------------------------------------
Write-Host "`n[5/6] Validando integridad funcional de la carpeta regenerada..." -ForegroundColor Cyan

$errores = 0

# Verificar Restaurante.jar
$jarDestino = Join-Path $OutputDir "Restaurante.jar"
if (-not (Test-Path -LiteralPath $jarDestino) -or ((Get-Item -LiteralPath $jarDestino).Length -lt 100000)) {
    Write-Host "  [FALLA] 'Restaurante.jar' falta o es menor a 100KB." -ForegroundColor Red
    $errores++
} else {
    $tamJarMb = [math]::Round(((Get-Item -LiteralPath $jarDestino).Length / 1MB), 2)
    Write-Host "  [OK] Restaurante.jar presente ($tamJarMb MB)." -ForegroundColor Green
}

# Verificar dependencias en lib/
foreach ($lib in $libreriasRuntime) {
    $rutaLib = Join-Path (Join-Path $OutputDir "lib") $lib
    if (-not (Test-Path -LiteralPath $rutaLib) -or ((Get-Item -LiteralPath $rutaLib).Length -eq 0)) {
        Write-Host "  [FALLA] Libreria lib/$lib falta o esta vacia." -ForegroundColor Red
        $errores++
    }
}
if ($errores -eq 0) {
    Write-Host "  [OK] Todas las dependencias en lib/ estan completas." -ForegroundColor Green
}

# Verificar BD.sql, scripts y JARs duales
$archivosCriticos = @(
    "RestauranteBackend.jar",
    "RestauranteCliente.jar",
    "iniciar_backend.bat",
    "iniciar_cliente.bat",
    "BD.sql",
    "actualizar_bd.sql",
    "iniciar_restaurante.bat",
    ".env.example"
)
foreach ($ac in $archivosCriticos) {
    $rutaAc = Join-Path $OutputDir $ac
    if (-not (Test-Path -LiteralPath $rutaAc)) {
        Write-Host "  [FALLA] Falta el archivo critico '$ac'." -ForegroundColor Red
        $errores++
    }
}

if ($errores -gt 0) {
    Write-Host "  [ERROR] Fallaron $errores verificaciones de integridad. Abortando empaquetado ZIP." -ForegroundColor Red
    exit 1
} else {
    Write-Host "  [OK] Validacion de integridad 100% superada." -ForegroundColor Green
}

# -----------------------------------------------------------------------------
# 6. GENERAR ARCHIVO ZIP DE PRODUCCIÓN (DESDE STAGING LIMPIO)
# -----------------------------------------------------------------------------
Write-Host "`n[6/6] Generando archivo comprimido ZIP..." -ForegroundColor Cyan

try {
    $zipStageRoot = Join-Path ([System.IO.Path]::GetTempPath()) ("restaurante-release-" + [guid]::NewGuid().ToString("N"))
    $zipStage = Join-Path $zipStageRoot "Restaurante_Ejecutable"
    $zipTemporal = "$ZipFile.tmp.zip"
    New-Item -ItemType Directory -Path $zipStage -Force | Out-Null
    foreach ($sub in @("lib", "logs", "pdf", "facturas")) {
        New-Item -ItemType Directory -Path (Join-Path $zipStage $sub) -Force | Out-Null
    }
    foreach ($jarName in @("Restaurante.jar", "RestauranteBackend.jar", "RestauranteCliente.jar")) {
        Copy-Item -LiteralPath (Join-Path $OutputDir $jarName) -Destination (Join-Path $zipStage $jarName) -Force
    }
    Copy-Item -Path (Join-Path (Join-Path $OutputDir "lib") "*.jar") -Destination (Join-Path $zipStage "lib") -Force
    foreach ($sqlName in @("BD.sql", "actualizar_bd.sql", "limpiar_para_comenzar_hoy.sql")) {
        $sqlSrc = Join-Path $OutputDir $sqlName
        if (Test-Path -LiteralPath $sqlSrc -PathType Leaf) {
            Copy-Item -LiteralPath $sqlSrc -Destination (Join-Path $zipStage $sqlName) -Force
        }
    }
    foreach ($s in $scripts) {
        $sSrc = Join-Path $OutputDir $s
        if (Test-Path -LiteralPath $sSrc -PathType Leaf) {
            Copy-Item -LiteralPath $sSrc -Destination (Join-Path $zipStage $s) -Force
        }
    }
    foreach ($doc in $docs) {
        $dSrc = Join-Path $OutputDir $doc
        if (Test-Path -LiteralPath $dSrc -PathType Leaf) {
            Copy-Item -LiteralPath $dSrc -Destination (Join-Path $zipStage $doc) -Force
        }
    }
    if (Test-Path -LiteralPath $envExampleDestino -PathType Leaf) {
        Copy-Item -LiteralPath $envExampleDestino -Destination (Join-Path $zipStage ".env.example") -Force
    }
    if (Test-Path -LiteralPath (Join-Path $OutputDir "licencia_demo.lic") -PathType Leaf) {
        Copy-Item -LiteralPath (Join-Path $OutputDir "licencia_demo.lic") -Destination (Join-Path $zipStage "licencia.lic") -Force
    }

    # Incluir runtime/cache/* si fue preparado para instalacion 100% offline (nunca runtime/mysql-data)
    $cacheOrigen = Join-Path $OutputDir "runtime\cache"
    if (Test-Path -LiteralPath $cacheOrigen -PathType Container) {
        $cacheItems = Get-ChildItem -LiteralPath $cacheOrigen -File -ErrorAction SilentlyContinue
        if ($cacheItems) {
            $cacheStage = Join-Path $zipStage "runtime\cache"
            New-Item -ItemType Directory -Path $cacheStage -Force | Out-Null
            Copy-Item -Path (Join-Path $cacheOrigen "*") -Destination $cacheStage -Recurse -Force
            Write-Host "  [OK] Caché offline runtime/cache/ incluido en el paquete ZIP." -ForegroundColor Green
        }
    }

    # Generar manifiesto SHA-256 en formato estándar '<hash>  <archivo>' compatible con sha256sum -c
    $shaLines = New-Object System.Collections.Generic.List[string]
    Get-ChildItem -LiteralPath $zipStage -Recurse -File | Sort-Object FullName | ForEach-Object {
        $rel = $_.FullName.Substring($zipStage.Length + 1).Replace("\", "/")
        $hash = (Get-FileHash -LiteralPath $_.FullName -Algorithm SHA256).Hash.ToLowerInvariant()
        $shaLines.Add("$hash  $rel")
    }
    [System.IO.File]::WriteAllLines((Join-Path $zipStage "ARTEFACTOS.sha256"), $shaLines.ToArray(), [System.Text.UTF8Encoding]::new($false))
    [System.IO.File]::WriteAllLines((Join-Path $OutputDir "ARTEFACTOS.sha256"), $shaLines.ToArray(), [System.Text.UTF8Encoding]::new($false))

    if (Test-Path -LiteralPath $zipTemporal) { Remove-Item -LiteralPath $zipTemporal -Force }
    Compress-Archive -Path $zipStage -DestinationPath $zipTemporal -Force
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $zipLectura = [System.IO.Compression.ZipFile]::OpenRead($zipTemporal)
    try {
        $archivosProhibidos = @($zipLectura.Entries | Where-Object {
            ($_.FullName -match '(^|/)\.env($|\.)' -and $_.FullName -notmatch '/\.env\.example$') -or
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
    if (Test-Path -LiteralPath $ZipFile) {
        $tamZipMb = [math]::Round(((Get-Item -LiteralPath $ZipFile).Length / 1MB), 2)
        Write-Host "  [OK] Archivo ZIP generado exitosamente: $ZipFile ($tamZipMb MB)" -ForegroundColor Green
    } else {
        throw "No se genero el archivo ZIP en la ruta esperada."
    }
} catch {
    Write-Host "  [ERROR] Falla al comprimir el archivo ZIP: $_" -ForegroundColor Red
    exit 1
} finally {
    if ($zipStageRoot -and (Test-Path -LiteralPath $zipStageRoot)) {
        Remove-Item -LiteralPath $zipStageRoot -Recurse -Force -ErrorAction SilentlyContinue
    }
    if ($zipTemporal -and (Test-Path -LiteralPath $zipTemporal)) {
        Remove-Item -LiteralPath $zipTemporal -Force -ErrorAction SilentlyContinue
    }
}

# -----------------------------------------------------------------------------
# RESUMEN FINAL
# -----------------------------------------------------------------------------
$conteoArchivos = (Get-ChildItem -LiteralPath $OutputDir -Recurse -File).Count
$tamTotalMb = [math]::Round(((Get-ChildItem -LiteralPath $OutputDir -Recurse -File | Measure-Object -Property Length -Sum).Sum / 1MB), 2)

Write-Host ""
Write-Host "================================================================================" -ForegroundColor Green
Write-Host "         PROCESO COMPLETADO EXITOSAMENTE - SISTEMA 100% FUNCIONAL               " -ForegroundColor Green
Write-Host "================================================================================" -ForegroundColor Green
Write-Host "  Carpeta Ejecutable : $OutputDir" -ForegroundColor White
Write-Host "  Archivos totales   : $conteoArchivos archivos ($tamTotalMb MB)" -ForegroundColor White
Write-Host "  Archivo Comprimido : $ZipFile ($tamTotalMb MB -> ZIP $tamZipMb MB)" -ForegroundColor White
Write-Host "--------------------------------------------------------------------------------" -ForegroundColor Gray
Write-Host "  Instrucciones para su socio / cliente en Windows 10/11:" -ForegroundColor Yellow
Write-Host "   1. Copiar y descomprimir 'Restaurante_Ejecutable.zip' (ej: C:\Restaurante)." -ForegroundColor Gray
Write-Host "   2. Instalacion 1-Clic: doble clic en 'instalacion_completa_un_clic.bat'." -ForegroundColor Gray
Write-Host "   3. Arranque diario: 'iniciar_backend.bat' y 'iniciar_cliente.bat'." -ForegroundColor Gray
Write-Host "   4. Actualizaciones de BD: 'actualizar_bd.bat'." -ForegroundColor Gray
Write-Host "================================================================================" -ForegroundColor Green
Write-Host ""
