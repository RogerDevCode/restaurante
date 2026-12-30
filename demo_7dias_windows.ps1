<#
.SYNOPSIS
    Siembra entorno Demo completo (usuarios, mesoneros, clientes y 7 dias cerrados de ventas) en MySQL.
.DESCRIPTION
    Ejecuta el sembrador compilado dentro de Restaurante.jar (--seed-demo), compatible con
    cualquier JRE 21 o JDK 21 (no requiere jdk.compiler). Configura:
      - Usuarios: admin/admin, cajero/cajero, mesonero/mesonero, cocina/cocina
      - Matriz completa de permisos y 6 mesoneros activos para comandera PWA
      - 7 dias cerrados de ventas (hasta ayer) con Cierre Z cuadrado, dejando HOY libre.
#>

[CmdletBinding()]
param(
    [switch]$Forzar,
    [switch]$ResetClaves
)

$ErrorActionPreference = "Stop"
try {
    [Console]::OutputEncoding = [System.Text.Encoding]::UTF8
    $OutputEncoding = [System.Text.Encoding]::UTF8
} catch {}

$ScriptDir = $PSScriptRoot
if (-not $ScriptDir) { $ScriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path }
if (-not $ScriptDir) { $ScriptDir = (Get-Location).Path }

$AppDir = $ScriptDir
if (-not (Test-Path -LiteralPath (Join-Path $AppDir "Restaurante.jar"))) {
    $parentDir = Split-Path -Parent $ScriptDir
    if ($parentDir -and (Test-Path -LiteralPath (Join-Path $parentDir "Restaurante.jar"))) {
        $AppDir = $parentDir
    } elseif (Test-Path -LiteralPath (Join-Path $ScriptDir "Restaurante_Ejecutable\Restaurante.jar")) {
        $AppDir = Join-Path $ScriptDir "Restaurante_Ejecutable"
    } elseif (Test-Path -LiteralPath (Join-Path $ScriptDir "dist\Restaurante.jar")) {
        $AppDir = $ScriptDir
    }
}

$envPath = Join-Path $AppDir ".env"
if (-not (Test-Path -LiteralPath $envPath)) {
    Write-Host "[ERROR] No se encontro el archivo .env en '$AppDir'." -ForegroundColor Red
    Write-Host "Ejecute primero 'instalacion_completa_un_clic.bat' para inicializar la base y .env." -ForegroundColor Yellow
    exit 1
}

if (-not $Forzar) {
    Write-Host ""
    Write-Host "================================================================================" -ForegroundColor Cyan
    Write-Host "     SEMBRADOR INTEGRAL DEMO (USUARIOS + 7 DIAS CERRADOS) - RESTAURANTE 2026    " -ForegroundColor Yellow
    Write-Host "================================================================================" -ForegroundColor Cyan
    Write-Host "  Carpeta de aplicacion : $AppDir" -ForegroundColor Gray
    Write-Host "  Alcance               : Usuarios demo + 7 dias cerrados (deja HOY libre)" -ForegroundColor Gray
    Write-Host "================================================================================" -ForegroundColor Cyan
    Write-Host ""
    $conf = Read-Host "Escribe SI para sembrar el entorno Demo"
    if ($conf.Trim().ToUpperInvariant() -ne "SI") {
        Write-Host "Operacion cancelada por el usuario." -ForegroundColor Yellow
        exit 0
    }
}

$svcPriv = Get-Service -Name "RestauranteMySQL" -ErrorAction SilentlyContinue
if ($svcPriv -and $svcPriv.Status -ne "Running") {
    try { Start-Service -Name "RestauranteMySQL" -ErrorAction Stop; Start-Sleep -Seconds 2 } catch {}
}

$javaExe = $null
foreach ($candJava in @(
    (Join-Path $AppDir "runtime\jre21\bin\java.exe"),
    (Join-Path $ScriptDir "runtime\jre21\bin\java.exe")
)) {
    if (Test-Path -LiteralPath $candJava) { $javaExe = $candJava; break }
}
if (-not $javaExe -and $env:JAVA_HOME -and (Test-Path -LiteralPath (Join-Path $env:JAVA_HOME "bin\java.exe"))) {
    $javaExe = Join-Path $env:JAVA_HOME "bin\java.exe"
}
if (-not $javaExe) {
    $javaCmd = Get-Command java.exe -ErrorAction SilentlyContinue
    if ($javaCmd) { $javaExe = $javaCmd.Source }
}
if (-not $javaExe) {
    Write-Host "[ERROR] No se encontro Java 21 (JRE o JDK). Ejecute instalacion_completa_un_clic.bat." -ForegroundColor Red
    exit 1
}

$jarMain = Join-Path $AppDir "Restaurante.jar"
if (-not (Test-Path -LiteralPath $jarMain)) {
    $jarMain = Join-Path $AppDir "dist\Restaurante.jar"
}
if (-not (Test-Path -LiteralPath $jarMain)) {
    Write-Host "[ERROR] No se encontro Restaurante.jar en '$AppDir'." -ForegroundColor Red
    exit 1
}

$libDir = Join-Path $AppDir "lib"
if (-not (Test-Path -LiteralPath $libDir)) {
    $libDir = Join-Path $AppDir "librerias"
}

$cp = "$jarMain;$libDir\*"
$seedArgs = @("-cp", $cp, "restaurante.Restaurante", "--seed-demo")
if ($ResetClaves) { $seedArgs += "--reset-claves" }

Push-Location -LiteralPath $AppDir
try {
    & $javaExe @seedArgs
    $code = $LASTEXITCODE
    if ($code -ne 0) {
        Write-Host "[ERROR] Fallo la siembra demo (codigo $code)." -ForegroundColor Red
        exit $code
    }
    Write-Host "[EXITO] Entorno Demo sembrado (admin/admin, cajero/cajero, mesonero/mesonero, cocina/cocina + 7 dias cerrados)." -ForegroundColor Green
} finally {
    Pop-Location
}
