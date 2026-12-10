# ========================================================
# Script PowerShell para Configuración Automática de MySQL
# Sistema Restaurante 2026
# ========================================================

try {
    [Console]::OutputEncoding = [System.Text.Encoding]::UTF8
    $OutputEncoding = [System.Text.Encoding]::UTF8
} catch {}

$currentPrincipal = New-Object Security.Principal.WindowsPrincipal([Security.Principal.WindowsIdentity]::GetCurrent())
if (-not $currentPrincipal.IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)) {
    Write-Host "[INFO] Elevando permisos a Administrador..." -ForegroundColor Yellow
    $psCmdEsc = $PSCommandPath.Replace('"', '\"')
    $p = Start-Process powershell.exe -ArgumentList ('-NoProfile -ExecutionPolicy Bypass -File "' + $psCmdEsc + '"') -Verb RunAs -Wait -PassThru
    if ($null -eq $p.ExitCode) { exit 1 } else { exit $p.ExitCode }
}

Write-Host "========================================================" -ForegroundColor Cyan
Write-Host "  CONFIGURADOR AUTOMATICO DE MYSQL - RESTAURANTE 2026   " -ForegroundColor Yellow
Write-Host "========================================================" -ForegroundColor Cyan
Write-Host ""

$ScriptDir = Split-Path -Parent $PSCommandPath
if (-not $ScriptDir) { $ScriptDir = (Get-Location).Path }

# Delega en instalar_mysql_y_bd.ps1 si está presente para mantener .env y privilegios 100% sincronizados
$instaladorPrincipal = Join-Path $ScriptDir "instalar_mysql_y_bd.ps1"
if (Test-Path -LiteralPath $instaladorPrincipal) {
    & powershell.exe -NoProfile -ExecutionPolicy Bypass -File $instaladorPrincipal
    $code = $LASTEXITCODE
    Write-Host ""
    pause
    exit $code
}

$sqlFile = Join-Path $ScriptDir "BD.sql"
if (-not (Test-Path -LiteralPath $sqlFile -PathType Leaf)) {
    Write-Host "[ERROR] No se encontró el archivo BD.sql en: $ScriptDir" -ForegroundColor Red
    pause
    exit 1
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

function New-ClientOptionFile([string]$user, [string]$password, [string]$hostName = "127.0.0.1", [string]$port = "3306") {
    $file = Join-Path $env:TEMP ("restaurante-mysql-" + [guid]::NewGuid().ToString("N") + ".cnf")
    $lines = New-Object System.Collections.Generic.List[string]
    $lines.Add("[client]")
    $lines.Add("user=$user")
    if (-not [string]::IsNullOrEmpty($password)) {
        $escaped = $password.Replace("\", "\\").Replace('"', '\"').Replace("`r", "").Replace("`n", "")
        $lines.Add("password=`"$escaped`"")
    }
    $lines.Add("host=$hostName")
    $lines.Add("port=$port")
    [System.IO.File]::WriteAllLines($file, $lines.ToArray(), [System.Text.UTF8Encoding]::new($false))
    Protect-EnvFileAcl $file
    return $file
}

function New-RandomHex64 {
    $bytes = New-Object byte[] 32
    $rng = [Security.Cryptography.RandomNumberGenerator]::Create()
    try { $rng.GetBytes($bytes) } finally { $rng.Dispose() }
    return ([BitConverter]::ToString($bytes) -replace "-", "").ToLowerInvariant()
}

# 1. Localizar mysql.exe
$mysqlCmd = $null
$privMysql = Join-Path $ScriptDir "runtime\mysql\bin\mysql.exe"
if (Test-Path -LiteralPath $privMysql) {
    $mysqlCmd = $privMysql
} else {
    $rutasComunes = @(
        "${env:ProgramFiles}\MySQL\MySQL Server 8.4\bin\mysql.exe",
        "${env:ProgramFiles}\MySQL\MySQL Server 8.0\bin\mysql.exe",
        "${env:ProgramFiles}\MySQL\MySQL Server *\bin\mysql.exe",
        "${env:ProgramFiles(x86)}\MySQL\MySQL Server *\bin\mysql.exe",
        "C:\laragon\bin\mysql\mysql*\bin\mysql.exe",
        "C:\xampp\mysql\bin\mysql.exe",
        "${env:ProgramFiles}\MariaDB 11.4\bin\mysql.exe",
        "${env:ProgramFiles}\MariaDB 10.11\bin\mysql.exe"
    )
    foreach ($ruta in $rutasComunes) {
        $encontrados = Resolve-Path $ruta -ErrorAction SilentlyContinue | Sort-Object Path -Descending
        if ($encontrados) {
            $mysqlCmd = $encontrados[0].Path
            break
        }
    }
    if (-not $mysqlCmd -and (Get-Command mysql.exe -ErrorAction SilentlyContinue)) {
        $mysqlCmd = (Get-Command mysql.exe).Source
    }
}

if (-not $mysqlCmd) {
    Write-Host "[ERROR] No se pudo encontrar 'mysql.exe'. Instale MySQL 8.x." -ForegroundColor Red
    pause
    exit 1
}

# 2. Inicializar servicio si se instaló sin configurar
$servicios = Get-Service -Name "RestauranteMySQL","MySQL*","MariaDB*" -ErrorAction SilentlyContinue
if (-not $servicios) {
    $mysqlBinDir = Split-Path -Parent $mysqlCmd
    $mysqldCmd = Join-Path $mysqlBinDir "mysqld.exe"
    if (Test-Path -LiteralPath $mysqldCmd) {
        $mysqlBaseDir = Split-Path -Parent $mysqlBinDir
        $mysqlDataDir = Join-Path $mysqlBaseDir "data"
        $logsDir = Join-Path $ScriptDir "logs"
        New-Item -ItemType Directory -LiteralPath $logsDir -Force | Out-Null
        $myIniPath = Join-Path $mysqlBaseDir "my.ini"
        $myIniLines = @(
            "[mysqld]",
            "port=3306",
            "bind-address=127.0.0.1",
            "basedir=$($mysqlBaseDir.Replace('\', '/'))",
            "datadir=$($mysqlDataDir.Replace('\', '/'))",
            "log-error=$((Join-Path $logsDir 'mysqld-error.log').Replace('\', '/'))",
            "character-set-server=utf8mb4",
            "collation-server=utf8mb4_unicode_ci"
        )
        [System.IO.File]::WriteAllLines($myIniPath, $myIniLines, [System.Text.UTF8Encoding]::new($false))
        if (-not (Test-Path -LiteralPath (Join-Path $mysqlDataDir "mysql"))) {
            if (Test-Path -LiteralPath $mysqlDataDir) {
                Get-ChildItem -LiteralPath $mysqlDataDir -Force -ErrorAction SilentlyContinue | Remove-Item -Recurse -Force -ErrorAction SilentlyContinue
            }
            New-Item -ItemType Directory -LiteralPath $mysqlDataDir -Force | Out-Null
            & $mysqldCmd "--defaults-file=$myIniPath" "--initialize-insecure" "--basedir=$mysqlBaseDir" "--datadir=$mysqlDataDir"
            if ($LASTEXITCODE -ne 0) {
                Write-Host "[ERROR] Falló la inicialización de MySQL (--initialize-insecure)." -ForegroundColor Red
                pause
                exit 1
            }
        }
        & $mysqldCmd "--install" "MySQL80" "--defaults-file=$myIniPath" | Out-Null
        $servicios = Get-Service -Name "RestauranteMySQL","MySQL*","MariaDB*" -ErrorAction SilentlyContinue
    }
}

foreach ($srv in $servicios) {
    if ($srv.Status -ne "Running") {
        Start-Service $srv.Name -ErrorAction SilentlyContinue
        Start-Sleep -Seconds 3
    }
}

$rootFile = $null
$appFile = $null
$bstr = [IntPtr]::Zero
try {
    $tryAuto = New-ClientOptionFile "root" "" "127.0.0.1" "3306"
    $null = & $mysqlCmd "--defaults-extra-file=$tryAuto" "-N" "-B" "-e" "SELECT 1" 2>&1
    if ($LASTEXITCODE -eq 0) {
        $rootFile = $tryAuto
    } else {
        Remove-Item -LiteralPath $tryAuto -Force -ErrorAction SilentlyContinue
        Write-Host "Ingrese la contraseña de ROOT de MySQL (o presione ENTER si está vacía):" -ForegroundColor Yellow
        $rootPass = Read-Host -AsSecureString
        $bstr = [System.Runtime.InteropServices.Marshal]::SecureStringToBSTR($rootPass)
        $plainRootPass = [System.Runtime.InteropServices.Marshal]::PtrToStringBSTR($bstr)
        $rootFile = New-ClientOptionFile "root" $plainRootPass "127.0.0.1" "3306"
    }

    $probeDb = & $mysqlCmd "--defaults-extra-file=$rootFile" "-N" "-B" "-e" "SELECT COUNT(*) FROM information_schema.schemata WHERE schema_name='restaurante'" 2>&1
    if ($LASTEXITCODE -ne 0) {
        Write-Host "[ERROR] No se pudo conectar como root a MySQL. Verifique la contraseña." -ForegroundColor Red
        pause
        exit 1
    }
    if (($probeDb | Out-String).Trim() -ne "0") {
        Write-Host "[ERROR] La base de datos 'restaurante' ya existe. Este configurador no sobrescribe datos existentes; use actualizar_bd.bat." -ForegroundColor Red
        pause
        exit 1
    }

    $appPass = New-RandomHex64
    $hmacHex = New-RandomHex64
    $authHex = New-RandomHex64

    $cmdSetup = @"
CREATE DATABASE restaurante CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE USER 'restaurante_app'@'localhost' IDENTIFIED BY '$appPass';
CREATE USER 'restaurante_app'@'127.0.0.1' IDENTIFIED BY '$appPass';
GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, DROP, ALTER, INDEX, REFERENCES, LOCK TABLES, CREATE VIEW, SHOW VIEW, TRIGGER ON restaurante.* TO 'restaurante_app'@'localhost';
GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, DROP, ALTER, INDEX, REFERENCES, LOCK TABLES, CREATE VIEW, SHOW VIEW, TRIGGER ON restaurante.* TO 'restaurante_app'@'127.0.0.1';
FLUSH PRIVILEGES;
"@

    $setupOut = $cmdSetup | & $mysqlCmd "--defaults-extra-file=$rootFile" 2>&1
    if ($LASTEXITCODE -ne 0) {
        Write-Host "[ERROR] No se pudo crear la base de datos o el usuario de aplicación: $setupOut" -ForegroundColor Red
        pause
        exit 1
    }

    $appFile = New-ClientOptionFile "restaurante_app" $appPass "127.0.0.1" "3306"
    $importOut = Get-Content -LiteralPath $sqlFile -Raw -Encoding UTF8 | & $mysqlCmd "--defaults-extra-file=$appFile" "restaurante" 2>&1
    if ($LASTEXITCODE -ne 0) {
        Write-Host "[ERROR] Falló la importación de BD.sql: $importOut" -ForegroundColor Red
        pause
        exit 1
    }

    $envFile = Join-Path $ScriptDir ".env"
    $envContent = @"
MYSQL_HOST=127.0.0.1
MYSQL_PORT=3306
MYSQL_DATABASE=restaurante
MYSQL_USER=restaurante_app
MYSQL_PASSWORD=$appPass
BACKUP_HMAC_KEY=$hmacHex
AUTH_TOKEN_SECRET=$authHex
PDF_FORMATO=80MM
IMPRESORA_TICKETS=DEFAULT
ACCION_IMPRESION=IMPRIMIR
API_HOST=0.0.0.0
API_PORT=8080
RESTAURANTE_API_URL=http://127.0.0.1:8080
"@
    [System.IO.File]::WriteAllText($envFile, $envContent, [System.Text.UTF8Encoding]::new($false))
    Protect-EnvFileAcl $envFile
    Write-Host "[OK] Base de datos, usuario MySQL y archivo .env configurados con éxito." -ForegroundColor Green
    pause
} finally {
    if ($rootFile) { Remove-Item -LiteralPath $rootFile -Force -ErrorAction SilentlyContinue }
    if ($appFile) { Remove-Item -LiteralPath $appFile -Force -ErrorAction SilentlyContinue }
    if ($bstr -ne [IntPtr]::Zero) { [System.Runtime.InteropServices.Marshal]::ZeroFreeBSTR($bstr) }
}
