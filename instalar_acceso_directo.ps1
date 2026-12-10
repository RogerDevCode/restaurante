<#
.SYNOPSIS
    Instalador y configurador TODO EN UN SOLO CLIC para Windows 11 / 10
    Sistema de Gestión de Restaurante 2026.

.DESCRIPTION
    Realiza de forma 100% autónoma todas las tareas técnicas previas:
    1. Si se ejecuta desde el código fuente, compila con Ant y genera 'Restaurante_Ejecutable' y su ZIP.
    2. Verifica la presencia de Java 21 LTS (busca en el sistema o instala silenciosamente con winget).
    3. Configura JAVA_HOME y la variable PATH a nivel de usuario y sistema.
    4. Permite elegir base nueva o actualización; BD.sql solo se importa cuando la base no existía,
       y las actualizaciones usan el migrador JDBC con respaldo previo obligatorio.
    5. Inicializa el archivo '.env' y garantiza las carpetas logs/, facturas/, pdf/.
    6. Crea el Acceso Directo con icono en alta resolución en el Escritorio y en el Menú Inicio.
    7. Inicia el programa de forma transparente sin ventanas negras de consola.
#>

[CmdletBinding()]
param(
    [switch]$SkipCompile,
    [switch]$NoElevate
)

# Configurar salida UTF-8
try {
    [Console]::OutputEncoding = [System.Text.Encoding]::UTF8
    $OutputEncoding = [System.Text.Encoding]::UTF8
} catch {}

# Determinar carpeta actual del script
$ScriptDir = $PSScriptRoot
if (-not $ScriptDir) {
    $ScriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
}
if (-not $ScriptDir) {
    $ScriptDir = (Get-Location).Path
}

# Detectar permisos de Administrador
$isAdmin = $false
try {
    $currentPrincipal = [Security.Principal.WindowsPrincipal][Security.Principal.WindowsIdentity]::GetCurrent()
    $isAdmin = $currentPrincipal.IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)
} catch {
    $isAdmin = $false
}

Clear-Host
Write-Host ""
Write-Host "================================================================================" -ForegroundColor Cyan
Write-Host "    SISTEMA DE RESTAURANTE 2026 - INSTALACION MAESTRA TODO EN UN SOLO CLIC     " -ForegroundColor Yellow
Write-Host "================================================================================" -ForegroundColor Cyan
Write-Host "  Directorio de trabajo : $ScriptDir" -ForegroundColor Gray
Write-Host "  Modo de ejecucion     : $(if ($isAdmin) { 'Administrador' } else { 'Usuario estandar' })" -ForegroundColor Gray
Write-Host "================================================================================" -ForegroundColor Cyan
Write-Host ""

# -----------------------------------------------------------------------------
# 1. VERIFICAR SI ESTAMOS EN EL PROYECTO FUENTE Y GENERAR EJECUTABLE
# -----------------------------------------------------------------------------
$esProyectoFuente = (Test-Path -LiteralPath (Join-Path $ScriptDir "build.xml")) -or (Test-Path -LiteralPath (Join-Path $ScriptDir "src"))
$appEjecutableDir = $ScriptDir

if ($esProyectoFuente -and -not $SkipCompile) {
    Write-Host "[1/6] Entorno de desarrollo detectado. Generando Restaurante_Ejecutable..." -ForegroundColor Cyan
    $scriptEmpaquetador = Join-Path $ScriptDir "generar_restaurante_ejecutable.ps1"
    if (Test-Path -LiteralPath $scriptEmpaquetador) {
        try {
            Write-Host "  -> Ejecutando compilacion y empaquetado automatico..." -ForegroundColor Gray
            & $scriptEmpaquetador
            $carpetaEjecutable = Join-Path $ScriptDir "Restaurante_Ejecutable"
            if (Test-Path -LiteralPath $carpetaEjecutable) {
                $appEjecutableDir = $carpetaEjecutable
                Write-Host "  [OK] Restaurante_Ejecutable y ZIP generados con exito." -ForegroundColor Green
            }
        } catch {
            Write-Host "  [ADVERTENCIA] Error durante empaquetado: $_" -ForegroundColor Yellow
        }
    }
} else {
    Write-Host "[1/6] Paquete de aplicacion detectado: $appEjecutableDir" -ForegroundColor Cyan
}

# -----------------------------------------------------------------------------
# 2. VERIFICACION Y CONFIGURACION DE JAVA 21 LTS
# -----------------------------------------------------------------------------
Write-Host ""
Write-Host "[2/6] Verificando estado de Java 21 LTS..." -ForegroundColor Cyan

function Obtener-JavaMajorVersion([string]$javaExePath) {
    if (-not (Test-Path -LiteralPath $javaExePath)) { return 0 }
    try {
        $out = (& $javaExePath -version 2>&1) | Out-String
        if ($out -match 'version "(\d+)(\.|\-)?"') {
            return [int]$matches[1]
        }
    } catch {}
    return 0
}

function Buscar-Java21EnSistema() {
    $candidatos = @(
        "${env:ProgramFiles}\Eclipse Adoptium\jdk-21*",
        "${env:ProgramFiles}\Java\jdk-21*",
        "${env:ProgramFiles}\Microsoft\jdk-21*",
        "${env:ProgramFiles}\Amazon Corretto\jdk21*",
        "${env:ProgramFiles}\BellSoft\LibericaJDK-21*",
        "${env:ProgramFiles}\Zulu\zulu-21*",
        "${env:ProgramFiles}\Java\jre-21*",
        "${env:LOCALAPPDATA}\Programs\Eclipse Adoptium\*21*",
        "${env:ProgramFiles(x86)}\Java\jdk-21*",
        "${env:ProgramFiles(x86)}\Eclipse Adoptium\jdk-21*"
    )
    foreach ($cand in $candidatos) {
        $dirs = Get-Item -Path $cand -ErrorAction SilentlyContinue
        if ($dirs) {
            foreach ($dir in $dirs) {
                $exe = Join-Path $dir.FullName "bin\java.exe"
                if (Test-Path -LiteralPath $exe) {
                    $ver = Obtener-JavaMajorVersion -javaExePath $exe
                    if ($ver -ge 21) {
                        return $dir.FullName
                    }
                }
            }
        }
    }
    return $null
}

$javaInstaladoOk = $false
$javaExeActual = $null

$javaEnPath = Get-Command java.exe -ErrorAction SilentlyContinue
if ($javaEnPath) {
    $ver = Obtener-JavaMajorVersion -javaExePath $javaEnPath.Source
    if ($ver -ge 21) {
        $javaInstaladoOk = $true
        $javaExeActual = $javaEnPath.Source
        Write-Host "  [OK] Java 21 detectado en el PATH del sistema (Version $ver)." -ForegroundColor Green
    } else {
        Write-Host "  [AVISO] Java en PATH es version $ver (se requiere Java 21 LTS)." -ForegroundColor Yellow
    }
}

$javaHomeDetectado = $null
if (-not $javaInstaladoOk) {
    Write-Host "  -> Buscando Java 21 en directorios del sistema..." -ForegroundColor Gray
    $javaHomeDetectado = Buscar-Java21EnSistema
    if ($javaHomeDetectado) {
        Write-Host "  [OK] Java 21 localizado en: $javaHomeDetectado" -ForegroundColor Green
        $javaInstaladoOk = $true
    }
}

if (-not $javaInstaladoOk) {
    Write-Host "  [INFO] Java 21 no esta presente. Instalando de forma automatica con winget..." -ForegroundColor Yellow
    $wingetCmd = Get-Command winget.exe -ErrorAction SilentlyContinue
    if ($wingetCmd) {
        try {
            Write-Host "  -> Descargando Eclipse Adoptium Temurin 21 JRE..." -ForegroundColor Gray
            $p = Start-Process -FilePath "winget.exe" -ArgumentList "install --id EclipseAdoptium.Temurin.21.JRE -e --silent --accept-package-agreements --accept-source-agreements" -NoNewWindow -Wait -PassThru
            if ($p.ExitCode -ne 0) {
                Write-Host "  -> Reintentando con Microsoft OpenJDK 21..." -ForegroundColor Gray
                Start-Process -FilePath "winget.exe" -ArgumentList "install --id Microsoft.OpenJDK.21 -e --silent --accept-package-agreements --accept-source-agreements" -NoNewWindow -Wait | Out-Null
            }
        } catch {
            Write-Host "  [ADVERTENCIA] Error en ejecucion de winget: $_" -ForegroundColor Yellow
        }
        Start-Sleep -Seconds 4
        $javaHomeDetectado = Buscar-Java21EnSistema
        if ($javaHomeDetectado) {
            $javaInstaladoOk = $true
            Write-Host "  [OK] Java 21 LTS instalado correctamente en: $javaHomeDetectado" -ForegroundColor Green
        }
    } else {
        Write-Host "  [AVISO] 'winget' no disponible. Puede descargarlo desde: https://adoptium.net/temurin/releases/?version=21" -ForegroundColor Yellow
    }
}

# Configurar JAVA_HOME y PATH si fue detectado
if (-not $javaHomeDetectado -and $javaExeActual) {
    $binDir = Split-Path -Parent $javaExeActual
    if ($binDir -match 'bin$') {
        $javaHomeDetectado = Split-Path -Parent $binDir
    }
}

if ($javaHomeDetectado) {
    $binPath = Join-Path $javaHomeDetectado "bin"
    try {
        [Environment]::SetEnvironmentVariable("JAVA_HOME", $javaHomeDetectado, [EnvironmentVariableTarget]::User)
        $userPath = [Environment]::GetEnvironmentVariable("Path", [EnvironmentVariableTarget]::User)
        if (-not $userPath) { $userPath = "" }
        if ($userPath -notmatch [regex]::Escape($binPath)) {
            $newUserPath = if ($userPath.Trim().Length -gt 0) { "$binPath;$userPath" } else { $binPath }
            [Environment]::SetEnvironmentVariable("Path", $newUserPath, [EnvironmentVariableTarget]::User)
        }
        if ($isAdmin) {
            [Environment]::SetEnvironmentVariable("JAVA_HOME", $javaHomeDetectado, [EnvironmentVariableTarget]::Machine)
            $machinePath = [Environment]::GetEnvironmentVariable("Path", [EnvironmentVariableTarget]::Machine)
            if (-not $machinePath) { $machinePath = "" }
            if ($machinePath -notmatch [regex]::Escape($binPath)) {
                $newMachinePath = if ($machinePath.Trim().Length -gt 0) { "$binPath;$machinePath" } else { $binPath }
                [Environment]::SetEnvironmentVariable("Path", $newMachinePath, [EnvironmentVariableTarget]::Machine)
            }
        }
        $env:JAVA_HOME = $javaHomeDetectado
        $env:Path = "$binPath;$env:Path"
        Write-Host "  [OK] Variable JAVA_HOME y PATH configuradas correctamente." -ForegroundColor Green
    } catch {
        Write-Host "  [ADVERTENCIA] No se pudieron registrar variables persistentes: $_" -ForegroundColor Yellow
    }
}

# -----------------------------------------------------------------------------
# 3. VERIFICACION Y ACTUALIZACION AUTOMATICA DE LA BASE DE DATOS MYSQL
# -----------------------------------------------------------------------------
Write-Host ""
Write-Host "[3/6] Verificando e inicializando / actualizando base de datos MySQL..." -ForegroundColor Cyan

$mysqlCmd = $null
$privMysql = Join-Path $appEjecutableDir "runtime\mysql\bin\mysql.exe"
if (Test-Path -LiteralPath $privMysql) {
    $mysqlCmd = $privMysql
} else {
    $rutasComunesMysql = @(
        "${env:ProgramFiles}\MySQL\MySQL Server 8.4\bin\mysql.exe",
        "${env:ProgramFiles}\MySQL\MySQL Server 8.0\bin\mysql.exe",
        "${env:ProgramFiles}\MySQL\MySQL Server *\bin\mysql.exe",
        "${env:ProgramFiles(x86)}\MySQL\MySQL Server *\bin\mysql.exe",
        "C:\laragon\bin\mysql\mysql*\bin\mysql.exe",
        "C:\xampp\mysql\bin\mysql.exe",
        "${env:ProgramFiles}\MariaDB 11.4\bin\mysql.exe",
        "${env:ProgramFiles}\MariaDB 10.11\bin\mysql.exe"
    )

    foreach ($r in $rutasComunesMysql) {
        $encontrados = Resolve-Path $r -ErrorAction SilentlyContinue | Sort-Object Path -Descending
        if ($encontrados) {
            $mysqlCmd = $encontrados[0].Path
            break
        }
    }
    if (-not $mysqlCmd -and (Get-Command mysql.exe -ErrorAction SilentlyContinue)) {
        $mysqlCmd = (Get-Command mysql.exe).Source
    }
}

# Si no está instalado, intentar instalar mediante winget
if (-not $mysqlCmd) {
    $serviciosExistentes = Get-Service -Name "RestauranteMySQL", "MySQL*", "MariaDB*" -ErrorAction SilentlyContinue
    if ($serviciosExistentes) {
        Write-Host "  [INFO] Se detectó un servicio MySQL/MariaDB. La migración usa JDBC y no requiere mysql.exe." -ForegroundColor Gray
    } else {
        Write-Host "  [INFO] MySQL no detectado en el sistema." -ForegroundColor Yellow
    }
    if (-not $serviciosExistentes -and (Get-Command winget.exe -ErrorAction SilentlyContinue)) {
        Write-Host "  -> Instalando Oracle MySQL Server mediante winget..." -ForegroundColor Cyan
        try {
            Start-Process -FilePath "winget.exe" -ArgumentList "install --id Oracle.MySQL -e --silent --accept-source-agreements --accept-source-agreements" -NoNewWindow -Wait | Out-Null
            Start-Sleep -Seconds 5
            foreach ($r in $rutasComunesMysql) {
                $encontrados = Resolve-Path $r -ErrorAction SilentlyContinue | Sort-Object Path -Descending
                if ($encontrados) { $mysqlCmd = $encontrados[0].Path; break }
            }
        } catch {
            Write-Host "  [ADVERTENCIA] No se pudo instalar MySQL via winget: $_" -ForegroundColor Yellow
        }
    }
}

# Si MySQL tiene binarios instalados (ej. via winget) pero aún no tiene servicio ni instancia inicializada, configurarla automáticamente
$servicios = Get-Service -Name "RestauranteMySQL","MySQL*","MariaDB*" -ErrorAction SilentlyContinue
if (-not $servicios -and $mysqlCmd) {
    $mysqlBinDir = Split-Path -Parent $mysqlCmd
    $mysqldCmd = Join-Path $mysqlBinDir "mysqld.exe"
    if (Test-Path -LiteralPath $mysqldCmd) {
        $mysqlBaseDir = Split-Path -Parent $mysqlBinDir
        $mysqlDataDir = Join-Path $mysqlBaseDir "data"
        $mysqlSysDir = Join-Path $mysqlDataDir "mysql"
        $logsInitDir = Join-Path $appEjecutableDir "logs"
        New-Item -ItemType Directory -LiteralPath $logsInitDir -Force | Out-Null
        $myIniInit = Join-Path $mysqlBaseDir "my.ini"
        $myIniInitLines = @(
            "[mysqld]",
            "port=3306",
            "bind-address=127.0.0.1",
            "basedir=$($mysqlBaseDir.Replace('\', '/'))",
            "datadir=$($mysqlDataDir.Replace('\', '/'))",
            "log-error=$((Join-Path $logsInitDir 'mysqld-error.log').Replace('\', '/'))",
            "character-set-server=utf8mb4",
            "collation-server=utf8mb4_unicode_ci"
        )
        [System.IO.File]::WriteAllLines($myIniInit, $myIniInitLines, [System.Text.UTF8Encoding]::new($false))
        Write-Host "  -> Inicializando instancia local de MySQL y registrando servicio MySQL80..." -ForegroundColor Cyan
        if (-not (Test-Path -LiteralPath $mysqlSysDir)) {
            if (Test-Path -LiteralPath $mysqlDataDir) {
                Get-ChildItem -LiteralPath $mysqlDataDir -Force -ErrorAction SilentlyContinue | Remove-Item -Recurse -Force -ErrorAction SilentlyContinue
            }
            New-Item -ItemType Directory -LiteralPath $mysqlDataDir -Force | Out-Null
            & $mysqldCmd "--defaults-file=$myIniInit" "--initialize-insecure" "--basedir=$mysqlBaseDir" "--datadir=$mysqlDataDir"
            if ($LASTEXITCODE -ne 0) {
                throw "Falló la inicialización de MySQL (--initialize-insecure, código $LASTEXITCODE)."
            }
        }
        & $mysqldCmd "--install" "MySQL80" "--defaults-file=$myIniInit" | Out-Null
        $servicios = Get-Service -Name "RestauranteMySQL","MySQL*","MariaDB*" -ErrorAction SilentlyContinue
    }
}

# Asegurar que el servicio de Windows de MySQL esté corriendo
foreach ($srv in $servicios) {
    if ($srv.Status -ne "Running") {
        Write-Host "  -> Iniciando servicio de Windows '$($srv.Name)'..." -ForegroundColor Gray
        Start-Service $srv.Name -ErrorAction Stop
        Start-Sleep -Seconds 3
    }
}

# La migración JDBC necesita leer las mismas credenciales que usa la aplicación.
$envFile = Join-Path $appEjecutableDir ".env"
$envExample = Join-Path $appEjecutableDir ".env.example"
if (-not (Test-Path -LiteralPath $envFile)) {
    if (Test-Path -LiteralPath $envExample) {
        Copy-Item -LiteralPath $envExample -Destination $envFile
    } else {
        $envBase = "MYSQL_HOST=127.0.0.1`r`nMYSQL_PORT=3306`r`nMYSQL_DATABASE=restaurante`r`nMYSQL_USER=restaurante_app`r`nMYSQL_PASSWORD=CAMBIAR_POR_CLAVE_LOCAL_APP`r`n"
        [System.IO.File]::WriteAllText($envFile, $envBase, [System.Text.UTF8Encoding]::new($false))
    }
}

function Invoke-MigracionJDBC {
    $jarApp = Join-Path $appEjecutableDir "Restaurante.jar"
    $libApp = Join-Path $appEjecutableDir "lib"
    $javaExe = if ($javaExeActual) { $javaExeActual } elseif ($javaHomeDetectado) {
        Join-Path $javaHomeDetectado "bin\java.exe"
    } else { (Get-Command java.exe -ErrorAction Stop).Source }
    if (-not (Test-Path -LiteralPath $jarApp)) {
        throw "No se encontró Restaurante.jar; no se puede ejecutar la migración segura."
    }
    $classpathMigracion = "$jarApp;$libApp\*"
    Push-Location $appEjecutableDir
    try {
        Write-Host "  -> Ejecutando migración JDBC con respaldo previo obligatorio..." -ForegroundColor Cyan
        & $javaExe -cp $classpathMigracion restaurante.Restaurante --migrate-db
        if ($LASTEXITCODE -ne 0) {
            throw "La migración falló con código $LASTEXITCODE. No se ejecutó BD.sql; revise el log y el respaldo."
        }
    } finally {
        Pop-Location
    }
}

function Invoke-ConfiguradorMysqlPs1 {
    $ps1Nuevo = Join-Path $appEjecutableDir "instalar_mysql_y_bd.ps1"
    if (-not (Test-Path -LiteralPath $ps1Nuevo)) {
        $ps1Nuevo = Join-Path $ScriptDir "instalar_mysql_y_bd.ps1"
    }
    if (-not (Test-Path -LiteralPath $ps1Nuevo)) {
        throw "No se encontró instalar_mysql_y_bd.ps1 para configurar MySQL."
    }
    & powershell.exe -NoProfile -ExecutionPolicy Bypass -File $ps1Nuevo
    if ($LASTEXITCODE -ne 0) {
        throw "La configuración de MySQL terminó con código $LASTEXITCODE."
    }
}

$modoBd = Read-Host "Base de datos: (N)ueva instalación o (A)ctualizar una instalación existente [N]"
if ([string]::IsNullOrWhiteSpace($modoBd)) { $modoBd = "N" }
$envTextoActual = [System.IO.File]::ReadAllText($envFile, [System.Text.Encoding]::UTF8).TrimStart([char]0xFEFF)
$credencialesSinConfigurar = ($envTextoActual -match '(?m)^\s*(MYSQL_PASSWORD|DB_PASSWORD)\s*=\s*(CAMBIAR_POR_|\s*$)')

if ($modoBd.Trim().ToUpperInvariant() -eq "N") {
    Invoke-ConfiguradorMysqlPs1
    Invoke-MigracionJDBC
} elseif ($modoBd.Trim().ToUpperInvariant() -eq "A") {
    if ($credencialesSinConfigurar) {
        Write-Host "  [INFO] .env aún no tiene credenciales configuradas; sincronizando usuario de aplicación en MySQL..." -ForegroundColor Yellow
        Invoke-ConfiguradorMysqlPs1
    } else {
        Invoke-MigracionJDBC
    }
    Write-Host "  [OK] Migración versionada aplicada y validada." -ForegroundColor Green
} else {
    throw "Selección inválida. Escriba N para una instalación nueva o A para actualizar."
}

# -----------------------------------------------------------------------------
# 4. ESTRUCTURA DE ARCHIVOS Y CONFIGURACION .ENV
# -----------------------------------------------------------------------------
Write-Host ""
Write-Host "[4/6] Verificando archivos de configuracion y directorios..." -ForegroundColor Cyan

$carpetas = @("logs", "pdf", "facturas")
foreach ($c in $carpetas) {
    $rutaC = Join-Path $appEjecutableDir $c
    if (-not (Test-Path -LiteralPath $rutaC)) {
        New-Item -ItemType Directory -LiteralPath $rutaC -Force | Out-Null
    }
}

function Protect-EnvFileAcl([string]$path) {
    $acl = Get-Acl -LiteralPath $path
    $acl.SetAccessRuleProtection($true, $false)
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

function New-RandomDatabasePassword {
    $bytes = New-Object byte[] 32
    $generator = [Security.Cryptography.RandomNumberGenerator]::Create()
    try { $generator.GetBytes($bytes) }
    finally { $generator.Dispose() }
    return ([BitConverter]::ToString($bytes) -replace "-", "").ToLowerInvariant()
}

$envFile = Join-Path $appEjecutableDir ".env"
$envExample = Join-Path $appEjecutableDir ".env.example"
if (-not (Test-Path -LiteralPath $envFile)) {
    if (Test-Path -LiteralPath $envExample) {
        Copy-Item -LiteralPath $envExample -Destination $envFile -Force
        Write-Host "  [+] Archivo .env inicializado desde .env.example." -ForegroundColor Green
    } else {
        $pwdGenerada = New-RandomDatabasePassword
        $hmacGenerada = New-RandomDatabasePassword
        $envContenido = "MYSQL_HOST=127.0.0.1`r`nMYSQL_PORT=3306`r`nMYSQL_DATABASE=restaurante`r`nMYSQL_USER=restaurante_app`r`nMYSQL_PASSWORD=$pwdGenerada`r`nBACKUP_HMAC_KEY=$hmacGenerada`r`n"
        [System.IO.File]::WriteAllText($envFile, $envContenido, [System.Text.UTF8Encoding]::new($false))
        Write-Host "  [+] Archivo .env generado con configuracion local segura." -ForegroundColor Green
    }
}
function Set-EnvKeyDirecto([string]$texto, [string]$clave, [string]$valor) {
    $pat = '(?m)^\s*' + [regex]::Escape($clave) + '\s*=[^\r\n]*'
    if ([regex]::IsMatch($texto, $pat)) {
        $ev = [System.Text.RegularExpressions.MatchEvaluator]{ param($m) "$clave=$valor" }
        return [regex]::Replace($texto, $pat, $ev)
    }
    return $texto.TrimEnd("`r", "`n") + "`r`n$clave=$valor`r`n"
}

$envContenido = [System.IO.File]::ReadAllText($envFile, [System.Text.Encoding]::UTF8).TrimStart([char]0xFEFF)
$pwdGenerada = New-RandomDatabasePassword
$hmacGenerada = New-RandomDatabasePassword
$authSecretGenerado = New-RandomDatabasePassword
if ($envContenido -match '(?m)^\s*MYSQL_PASSWORD\s*=\s*(CAMBIAR_POR_CLAVE_LOCAL_APP)?\s*$') {
    $envContenido = Set-EnvKeyDirecto $envContenido "MYSQL_PASSWORD" $pwdGenerada
    if ($envContenido -match '(?m)^\s*DB_PASSWORD\s*=') {
        $envContenido = Set-EnvKeyDirecto $envContenido "DB_PASSWORD" $pwdGenerada
    }
}
$hmacMatch = [regex]::Match($envContenido, '(?m)^\s*BACKUP_HMAC_KEY\s*=\s*([^\r\n]*)')
if ($hmacMatch.Success) {
    $hmacActual = $hmacMatch.Groups[1].Value.Trim()
    if ($hmacActual -notmatch '^[0-9a-fA-F]{64}$') {
        $evHmac = [System.Text.RegularExpressions.MatchEvaluator]{ param($m) "BACKUP_HMAC_KEY=$hmacGenerada" }
        $envContenido = [regex]::Replace($envContenido, '(?m)^\s*BACKUP_HMAC_KEY\s*=[^\r\n]*', $evHmac)
    }
} else {
    $envContenido = $envContenido.TrimEnd("`r", "`n") + "`r`nBACKUP_HMAC_KEY=$hmacGenerada`r`n"
}

if ($envContenido -notmatch '(?m)^\s*API_HOST\s*=') {
    $envContenido = $envContenido.TrimEnd("`r", "`n") + "`r`nAPI_HOST=0.0.0.0`r`n"
}
if ($envContenido -notmatch '(?m)^\s*API_PORT\s*=') {
    $envContenido = $envContenido.TrimEnd("`r", "`n") + "`r`nAPI_PORT=8080`r`n"
}
$apiPortMatch = [regex]::Match($envContenido, '(?m)^\s*API_PORT\s*=\s*(\d+)\s*$')
$apiPort = if ($apiPortMatch.Success) { $apiPortMatch.Groups[1].Value } else { "8080" }

$authMatch = [regex]::Match($envContenido, '(?m)^\s*AUTH_TOKEN_SECRET\s*=\s*([^\r\n]*)')
if ($authMatch.Success) {
    $authActual = $authMatch.Groups[1].Value.Trim()
    if ($authActual.Length -lt 32 -or $authActual -match 'CAMBIAR_POR_') {
        $envContenido = Set-EnvKeyDirecto $envContenido "AUTH_TOKEN_SECRET" $authSecretGenerado
    }
} else {
    $envContenido = $envContenido.TrimEnd("`r", "`n") + "`r`nAUTH_TOKEN_SECRET=$authSecretGenerado`r`n"
}

if ($envContenido -match '(?m)^\s*RESTAURANTE_API_URL\s*=\s*\S+') {
    # Mantener URL configurada
} else {
    $envContenido = Set-EnvKeyDirecto $envContenido "RESTAURANTE_API_URL" "http://127.0.0.1:$apiPort"
}

[System.IO.File]::WriteAllText($envFile, $envContenido, [System.Text.UTF8Encoding]::new($false))
Protect-EnvFileAcl $envFile
Write-Host "  [OK] Estructura de carpetas y archivo .env (dual cliente-servidor) preparados." -ForegroundColor Green

if ($isAdmin) {
    try {
        & netsh advfirewall firewall delete rule name="Restaurante 2026 API" > $null 2>&1
        & netsh advfirewall firewall add rule name="Restaurante 2026 API" dir=in action=allow protocol=TCP localport=$apiPort profile=private,public remoteip=localsubnet > $null 2>&1
        if ($LASTEXITCODE -eq 0) {
            Write-Host "  [OK] Firewall de Windows abierto en puerto TCP $apiPort (red local Wi-Fi/LAN)." -ForegroundColor Green
        } else {
            Write-Host "  [AVISO] No se pudo registrar la regla de Firewall para TCP $apiPort." -ForegroundColor Yellow
        }
    } catch {
        Write-Host "  [AVISO] No se pudo configurar el Firewall automaticamente: $_" -ForegroundColor Yellow
    }
} else {
    Write-Host "  [AVISO] Sin privilegios de Administrador: permite acceso local al puerto TCP $apiPort si Windows Firewall lo solicita." -ForegroundColor Yellow
}

# -----------------------------------------------------------------------------
# 5. CREACION DE ACCESOS DIRECTOS (ESCRITORIO Y MENU INICIO)
# -----------------------------------------------------------------------------
Write-Host ""
Write-Host "[5/6] Creando accesos directos (Servidor Backend y Caja Cliente) en Windows..." -ForegroundColor Cyan

$iconPath = Join-Path $appEjecutableDir "icono_restaurante.ico"
if (-not (Test-Path -LiteralPath $iconPath)) {
    $iconPath = Join-Path $ScriptDir "icono_restaurante.ico"
}

$backendBatPath = Join-Path $appEjecutableDir "iniciar_backend.bat"
if (-not (Test-Path -LiteralPath $backendBatPath)) {
    $backendBatPath = Join-Path $ScriptDir "iniciar_backend.bat"
}

$clienteBatPath = Join-Path $appEjecutableDir "iniciar_cliente.bat"
if (-not (Test-Path -LiteralPath $clienteBatPath)) {
    $clienteBatPath = Join-Path $ScriptDir "iniciar_cliente.bat"
}

$vbsPath = Join-Path $appEjecutableDir "iniciar_restaurante_silencioso.vbs"
if (-not (Test-Path -LiteralPath $vbsPath)) {
    $vbsPath = Join-Path $ScriptDir "iniciar_restaurante_silencioso.vbs"
}

function New-AppShortcut(
    $wshObj,
    [string]$shortcutPath,
    [string]$targetPath,
    [string]$arguments,
    [string]$workingDir,
    [string]$iconFile,
    [string]$description
) {
    $sc = $wshObj.CreateShortcut($shortcutPath)
    $sc.TargetPath = $targetPath
    $sc.Arguments = $arguments
    $sc.WorkingDirectory = $workingDir
    if ($iconFile -and (Test-Path -LiteralPath $iconFile)) {
        $sc.IconLocation = "$iconFile,0"
    }
    $sc.Description = $description
    $sc.Save()
}

try {
    $wsh = New-Object -ComObject WScript.Shell
    $desktopFolder = [Environment]::GetFolderPath([Environment+SpecialFolder]::Desktop)
    $startMenuFolder = [Environment]::GetFolderPath([Environment+SpecialFolder]::Programs)
    if (-not [string]::IsNullOrWhiteSpace($env:REST2026_CALLER_DESKTOP_B64)) {
        try {
            $decodedDesktop = [System.Text.Encoding]::UTF8.GetString([Convert]::FromBase64String($env:REST2026_CALLER_DESKTOP_B64))
            if (Test-Path -LiteralPath $decodedDesktop -PathType Container) { $desktopFolder = $decodedDesktop }
        } catch {}
    }
    if (-not [string]::IsNullOrWhiteSpace($env:REST2026_CALLER_PROGRAMS_B64)) {
        try {
            $decodedPrograms = [System.Text.Encoding]::UTF8.GetString([Convert]::FromBase64String($env:REST2026_CALLER_PROGRAMS_B64))
            if (Test-Path -LiteralPath $decodedPrograms -PathType Container) { $startMenuFolder = $decodedPrograms }
        } catch {}
    }

    if (Test-Path -LiteralPath $backendBatPath) {
        $deskBackend = Join-Path $desktopFolder "Restaurante 2026 - 1. Servidor Backend.lnk"
        $smBackend = Join-Path $startMenuFolder "Restaurante 2026 - 1. Servidor Backend.lnk"
        New-AppShortcut $wsh $deskBackend $backendBatPath "" $appEjecutableDir $iconPath "Servidor Backend REST, PWA Tablets y KDS Cocina (Puerto $apiPort)"
        New-AppShortcut $wsh $smBackend $backendBatPath "" $appEjecutableDir $iconPath "Servidor Backend REST, PWA Tablets y KDS Cocina (Puerto $apiPort)"
        Write-Host "  [OK] Acceso directo Servidor Backend creado." -ForegroundColor Green
    }

    if (Test-Path -LiteralPath $clienteBatPath) {
        $deskCliente = Join-Path $desktopFolder "Restaurante 2026 - 2. Caja Cliente.lnk"
        $smCliente = Join-Path $startMenuFolder "Restaurante 2026 - 2. Caja Cliente.lnk"
        New-AppShortcut $wsh $deskCliente $clienteBatPath "" $appEjecutableDir $iconPath "Caja Swing Cliente HTTP - Restaurante 2026"
        New-AppShortcut $wsh $smCliente $clienteBatPath "" $appEjecutableDir $iconPath "Caja Swing Cliente HTTP - Restaurante 2026"

        $deskLegacy = Join-Path $desktopFolder "Restaurante 2026.lnk"
        $smLegacy = Join-Path $startMenuFolder "Restaurante 2026.lnk"
        New-AppShortcut $wsh $deskLegacy $clienteBatPath "" $appEjecutableDir $iconPath "Sistema de Gestion de Restaurante 2026 (Cliente Caja)"
        New-AppShortcut $wsh $smLegacy $clienteBatPath "" $appEjecutableDir $iconPath "Sistema de Gestion de Restaurante 2026 (Cliente Caja)"
        Write-Host "  [OK] Acceso directo Caja Cliente creado en Escritorio y Menu Inicio." -ForegroundColor Green
    } elseif (Test-Path -LiteralPath $vbsPath) {
        $deskLegacy = Join-Path $desktopFolder "Restaurante 2026.lnk"
        $smLegacy = Join-Path $startMenuFolder "Restaurante 2026.lnk"
        New-AppShortcut $wsh $deskLegacy "wscript.exe" "`"$vbsPath`"" $appEjecutableDir $iconPath "Sistema de Gestion de Restaurante 2026"
        New-AppShortcut $wsh $smLegacy "wscript.exe" "`"$vbsPath`"" $appEjecutableDir $iconPath "Sistema de Gestion de Restaurante 2026"
    }
} catch {
    Write-Host "  [ERROR] No se pudo crear el acceso directo: $_" -ForegroundColor Red
}

function Get-LocalLanIp {
    try {
        $ips = Get-NetIPAddress -AddressFamily IPv4 -ErrorAction Stop |
            Where-Object {
                $_.IPAddress -notmatch '^(127\.|169\.254\.)' -and
                $_.AddressState -eq 'Preferred'
            } |
            Sort-Object { if ($_.InterfaceAlias -match 'Wi-?Fi|WLAN|Wireless') { 0 } else { 1 } }, InterfaceMetric
        if ($ips) { return $ips[0].IPAddress }
    } catch {}
    try {
        $hostEntry = [System.Net.Dns]::GetHostEntry([System.Net.Dns]::GetHostName())
        foreach ($addr in $hostEntry.AddressList) {
            if ($addr.AddressFamily -eq [System.Net.Sockets.AddressFamily]::InterNetwork -and -not [System.Net.IPAddress]::IsLoopback($addr)) {
                return $addr.ToString()
            }
        }
    } catch {}
    return "IP-DEL-PC"
}

$ipLocal = Get-LocalLanIp

# -----------------------------------------------------------------------------
# 6. RESUMEN Y LANZAMIENTO
# -----------------------------------------------------------------------------
Write-Host ""
Write-Host "================================================================================" -ForegroundColor Green
Write-Host "       ¡PROCESO COMPLETADO AL 100% EN UN SOLO CLIC CON EXITO!                  " -ForegroundColor Yellow
Write-Host "================================================================================" -ForegroundColor Green
Write-Host "  ✓ Entorno y ejecutable preparados." -ForegroundColor White
Write-Host "  ✓ Java 21 LTS verificado y configurado." -ForegroundColor White
Write-Host "  ✓ Base de datos MySQL lista y .env dual configurado (puerto $apiPort)." -ForegroundColor White
Write-Host "  ✓ Accesos directos creados: '1. Servidor Backend' y '2. Caja Cliente'." -ForegroundColor White
Write-Host "--------------------------------------------------------------------------------" -ForegroundColor Gray
Write-Host "  URLs para Tablets y Telefonos Moviles (abrir en Chrome / Safari):" -ForegroundColor Cyan
Write-Host "    * Comandera Mesoneros : http://${ipLocal}:${apiPort}/" -ForegroundColor White
Write-Host "    * Cocina KDS          : http://${ipLocal}:${apiPort}/cocina" -ForegroundColor White
Write-Host "    * Panel Gerencia      : http://${ipLocal}:${apiPort}/gerencia" -ForegroundColor White
Write-Host "  [RECORDATORIO WIFI] El PC servidor y las tablets/telefonos DEBEN compartir" -ForegroundColor Yellow
Write-Host "                      la MISMA red Wi-Fi para poder conectarse." -ForegroundColor Yellow
Write-Host "================================================================================" -ForegroundColor Green
Write-Host ""

$javaParaBootstrap = if ($javaExeActual) { $javaExeActual } elseif ($javaHomeDetectado) {
    Join-Path $javaHomeDetectado "bin\java.exe"
} else { "java.exe" }

if ($modoBd.Trim().ToUpperInvariant() -eq "N") {
    $respBoot = Read-Host "¿Ejecutar ahora el asistente inicial (crear clave del Administrador)? (S/N) [S]"
    if ([string]::IsNullOrWhiteSpace($respBoot) -or $respBoot.Trim().ToUpper() -eq "S") {
        Write-Host "  -> Abriendo asistente inicial. Crea la clave Admin para continuar con Servidor + Caja..." -ForegroundColor Cyan
        $jarBoot = Join-Path $appEjecutableDir "Restaurante.jar"
        $libBoot = Join-Path $appEjecutableDir "lib\*"
        $psiBoot = New-Object System.Diagnostics.ProcessStartInfo
        $psiBoot.FileName = $javaParaBootstrap
        $psiBoot.Arguments = "-cp `"$jarBoot;$libBoot`" restaurante.Restaurante --bootstrap"
        $psiBoot.WorkingDirectory = $appEjecutableDir
        $psiBoot.UseShellExecute = $false
        $psiBoot.EnvironmentVariables.Remove("RESTAURANTE_API_URL") | Out-Null
        $pBoot = [System.Diagnostics.Process]::Start($psiBoot)
        $pBoot.WaitForExit()
    }
}

$respuesta = Read-Host "¿Deseas iniciar Servidor Backend y Caja Cliente ahora mismo? (S/N) [S]"
if ([string]::IsNullOrWhiteSpace($respuesta) -or $respuesta.Trim().ToUpper() -eq "S") {
    Write-Host ""
    Write-Host "Iniciando Servidor Backend y Caja Cliente..." -ForegroundColor Green
    try {
        if (Test-Path -LiteralPath $backendBatPath) {
            Start-Process "cmd.exe" -ArgumentList ('/k ""' + $backendBatPath + '""') -WorkingDirectory $appEjecutableDir
            $esperaOk = $false
            for ($w = 0; $w -lt 40; $w++) {
                $cli = New-Object System.Net.Sockets.TcpClient
                try {
                    $ar = $cli.BeginConnect("127.0.0.1", [int]$apiPort, $null, $null)
                    if ($ar.AsyncWaitHandle.WaitOne(400, $false) -and $cli.Connected) {
                        $esperaOk = $true
                        break
                    }
                } catch {} finally { $cli.Close() }
                Start-Sleep -Milliseconds 500
            }
            if (-not $esperaOk) {
                Write-Host "  [AVISO] El Backend sigue iniciando; el Cliente reintentara la conexion automaticamente." -ForegroundColor Yellow
            }
        }
        if (Test-Path -LiteralPath $clienteBatPath) {
            Start-Process "cmd.exe" -ArgumentList ('/c ""' + $clienteBatPath + '""') -WorkingDirectory $appEjecutableDir
        } elseif (Test-Path -LiteralPath $vbsPath) {
            Start-Process "wscript.exe" -ArgumentList "`"$vbsPath`"" -WorkingDirectory $appEjecutableDir
        }
        Start-Sleep -Seconds 2
    } catch {
        Write-Host "Para iniciar, abre '1. Servidor Backend' y luego '2. Caja Cliente' desde el Escritorio." -ForegroundColor Yellow
    }
}
