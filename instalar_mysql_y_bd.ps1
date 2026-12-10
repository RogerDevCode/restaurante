[CmdletBinding()]
param()

try {
    [Console]::OutputEncoding = [System.Text.Encoding]::UTF8
    $OutputEncoding = [System.Text.Encoding]::UTF8
} catch {}

$ErrorActionPreference = "Stop"
$scriptDir = $PSScriptRoot
if (-not $scriptDir) { $scriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path }
if (-not $scriptDir) { $scriptDir = (Get-Location).Path }

$sqlFile = Join-Path $scriptDir "BD.sql"
if (-not (Test-Path -LiteralPath $sqlFile -PathType Leaf)) {
    throw "No se encontró BD.sql junto al instalador."
}

$mysqlCmd = $null
$privMysql = Join-Path $scriptDir "runtime\mysql\bin\mysql.exe"
if (Test-Path -LiteralPath $privMysql) {
    $mysqlCmd = $privMysql
} else {
    $patronesMysql = @(
        "${env:ProgramFiles}\MySQL\MySQL Server 8.4\bin\mysql.exe",
        "${env:ProgramFiles}\MySQL\MySQL Server 8.0\bin\mysql.exe",
        "${env:ProgramFiles}\MySQL\MySQL Server *\bin\mysql.exe",
        "${env:ProgramFiles(x86)}\MySQL\MySQL Server *\bin\mysql.exe",
        "C:\laragon\bin\mysql\mysql*\bin\mysql.exe",
        "C:\xampp\mysql\bin\mysql.exe",
        "${env:ProgramFiles}\MariaDB 11.4\bin\mysql.exe",
        "${env:ProgramFiles}\MariaDB 10.11\bin\mysql.exe"
    )
    foreach ($patron in $patronesMysql) {
        $hallados = Resolve-Path -Path $patron -ErrorAction SilentlyContinue | Sort-Object Path -Descending
        if ($hallados) { $mysqlCmd = $hallados[0].Path; break }
    }
    if (-not $mysqlCmd) {
        $cmdFound = Get-Command mysql.exe -ErrorAction SilentlyContinue
        if ($cmdFound) { $mysqlCmd = $cmdFound.Source }
    }
}
if (-not $mysqlCmd) { throw "No se localizó mysql.exe. Ejecute instalacion_completa_un_clic.bat para auto-instalar MySQL." }

function Read-EnvSettings([string]$path) {
    $map = @{}
    if (-not (Test-Path -LiteralPath $path -PathType Leaf)) { return $map }
    $raw = [System.IO.File]::ReadAllText($path, [System.Text.Encoding]::UTF8).TrimStart([char]0xFEFF)
    foreach ($line in ($raw -split "\r?\n")) {
        $trimmed = $line.Trim()
        if ($trimmed.Length -eq 0 -or $trimmed.StartsWith("#")) { continue }
        $eq = $trimmed.IndexOf("=")
        if ($eq -le 0) { continue }
        $k = $trimmed.Substring(0, $eq).Trim()
        $v = $trimmed.Substring($eq + 1).Trim()
        if ($v.Length -ge 2 -and (($v.StartsWith('"') -and $v.EndsWith('"')) -or ($v.StartsWith("'") -and $v.EndsWith("'")))) {
            $v = $v.Substring(1, $v.Length - 2)
        }
        $map[$k] = $v
    }
    return $map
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

$envFile = Join-Path $scriptDir ".env"
$envInitial = Read-EnvSettings $envFile
$dbHost = if ($envInitial.ContainsKey("MYSQL_HOST") -and -not [string]::IsNullOrWhiteSpace($envInitial["MYSQL_HOST"])) { $envInitial["MYSQL_HOST"] } elseif ($envInitial.ContainsKey("DB_HOST") -and -not [string]::IsNullOrWhiteSpace($envInitial["DB_HOST"])) { $envInitial["DB_HOST"] } else { "127.0.0.1" }
$dbPort = if ($envInitial.ContainsKey("MYSQL_PORT") -and $envInitial["MYSQL_PORT"] -match '^\d+$') { $envInitial["MYSQL_PORT"] } elseif ($envInitial.ContainsKey("DB_PORT") -and $envInitial["DB_PORT"] -match '^\d+$') { $envInitial["DB_PORT"] } else { "3306" }

$mysqlBinDir = Split-Path -Parent $mysqlCmd
$mysqldCmd = Join-Path $mysqlBinDir "mysqld.exe"
$servicios = Get-Service -Name "RestauranteMySQL", "MySQL*", "MariaDB*" -ErrorAction SilentlyContinue
$recienInicializado = $false
$mysqlDataDir = $null
if (-not $servicios -and (Test-Path -LiteralPath $mysqldCmd)) {
    $mysqlBaseDir = Split-Path -Parent $mysqlBinDir
    $mysqlDataDir = Join-Path $mysqlBaseDir "data"
    $logsDir = Join-Path $scriptDir "logs"
    New-Item -ItemType Directory -LiteralPath $logsDir -Force | Out-Null
    $myIniPath = Join-Path $mysqlBaseDir "my.ini"
    $myIniLines = @(
        "[mysqld]",
        "port=$dbPort",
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
        if ($LASTEXITCODE -ne 0) { throw "Falló la inicialización de MySQL (--initialize-insecure, código $LASTEXITCODE)." }
        $recienInicializado = $true
    }
    & $mysqldCmd "--install" "MySQL80" "--defaults-file=$myIniPath" | Out-Null
    if ($LASTEXITCODE -ne 0) { throw "No se pudo registrar el servicio MySQL80 (código $LASTEXITCODE)." }
    $servicios = Get-Service -Name "RestauranteMySQL", "MySQL*", "MariaDB*" -ErrorAction SilentlyContinue
}

foreach ($srv in $servicios) {
    if ($srv.Status -ne "Running") {
        Start-Service -Name $srv.Name
        Start-Sleep -Seconds 3
    }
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

function Invoke-MySql([string]$optionFile, [string[]]$arguments, [string]$sql) {
    if ($null -eq $sql) {
        $output = & $mysqlCmd "--defaults-extra-file=$optionFile" @arguments 2>&1
    } else {
        $output = $sql | & $mysqlCmd "--defaults-extra-file=$optionFile" @arguments 2>&1
    }
    $code = $LASTEXITCODE
    return @{ Code = $code; Output = ($output | Out-String) }
}

function New-RandomDatabasePassword {
    $bytes = New-Object byte[] 32
    $generator = [Security.Cryptography.RandomNumberGenerator]::Create()
    try { $generator.GetBytes($bytes) }
    finally { $generator.Dispose() }
    return ([BitConverter]::ToString($bytes) -replace "-", "").ToLowerInvariant()
}

function Set-EnvValue([string]$path, [string]$key, [string]$value) {
    $content = [System.IO.File]::ReadAllText($path, [System.Text.Encoding]::UTF8).TrimStart([char]0xFEFF)
    $pattern = '(?m)^\s*' + [regex]::Escape($key) + '\s*=[^\r\n]*'
    if ([regex]::IsMatch($content, $pattern)) {
        $evaluator = [System.Text.RegularExpressions.MatchEvaluator]{ param($m) "$key=$value" }
        $content = [regex]::Replace($content, $pattern, $evaluator)
    } else {
        $content = $content.TrimEnd("`r", "`n") + "`r`n$key=$value`r`n"
    }
    [System.IO.File]::WriteAllText($path, $content, [System.Text.UTF8Encoding]::new($false))
}

function Set-EnvPassword([string]$path, [string]$password) {
    $content = [System.IO.File]::ReadAllText($path, [System.Text.Encoding]::UTF8).TrimStart([char]0xFEFF)
    $keys = @("DB_PASSWORD", "MYSQL_PASSWORD", "DB_PASS")
    $updated = $false
    foreach ($key in $keys) {
        $pattern = '(?m)^\s*' + [regex]::Escape($key) + '\s*=[^\r\n]*'
        if ([regex]::IsMatch($content, $pattern)) {
            $k = $key
            $evaluator = [System.Text.RegularExpressions.MatchEvaluator]{ param($m) "$k=$password" }
            $content = [regex]::Replace($content, $pattern, $evaluator)
            $updated = $true
        }
    }
    if (-not $updated) {
        $content = $content.TrimEnd("`r", "`n") + "`r`nMYSQL_PASSWORD=$password`r`n"
    }
    [System.IO.File]::WriteAllText($path, $content, [System.Text.UTF8Encoding]::new($false))
}

$rootFile = $null
$rootPtr = [IntPtr]::Zero
try {
    # Intentar primero conexión root sin contraseña (p.ej. XAMPP, Laragon o MySQL inicializado localmente)
    $tryAuto = New-ClientOptionFile "root" "" $dbHost $dbPort
    $autoProbe = Invoke-MySql $tryAuto @("-N", "-B", "-e", "SELECT 1") $null
    if ($autoProbe.Code -eq 0) {
        $rootFile = $tryAuto
    } else {
        Remove-Item -LiteralPath $tryAuto -Force -ErrorAction SilentlyContinue
        $rootSecure = Read-Host "Ingrese la contraseña ROOT de MySQL (Enter si no tiene)" -AsSecureString
        $rootPtr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($rootSecure)
        $rootPassword = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($rootPtr)
        $rootFile = New-ClientOptionFile "root" $rootPassword $dbHost $dbPort
    }

    $probe = Invoke-MySql $rootFile @("-N", "-B", "-e", "SELECT COUNT(*) FROM information_schema.schemata WHERE schema_name='restaurante'") $null
    if ($probe.Code -ne 0) { throw "No se pudo verificar la existencia de restaurante como root. No se modificó la base." }
    if ($probe.Output.Trim() -ne "0") {
        Write-Host ""
        Write-Host "AVISO: La base de datos 'restaurante' ya existe en este equipo." -ForegroundColor Yellow
        Write-Host "Este instalador es solo para una base nueva y no la sobrescribira." -ForegroundColor Yellow
        Write-Host "Sus datos actuales (ventas, platos, clientes, etc.) estan seguros y no se borraran." -ForegroundColor Cyan
        Write-Host ""
        $resp = Read-Host "Desea actualizar la base de datos existente conservando todos sus datos? (S/N) [S]"
        if ([string]::IsNullOrWhiteSpace($resp) -or $resp.Trim().ToUpperInvariant() -eq "S" -or $resp.Trim().ToUpperInvariant() -eq "SI") {
            Write-Host "Iniciando actualizador seguro de base de datos (actualizar_bd.bat)..." -ForegroundColor Green
            $actualizarBat = Join-Path $scriptDir "actualizar_bd.bat"
            if (-not (Test-Path -LiteralPath $actualizarBat)) {
                $actualizarBat = Join-Path (Join-Path $scriptDir "Restaurante_Ejecutable") "actualizar_bd.bat"
            }
            if (Test-Path -LiteralPath $actualizarBat) {
                $pAct = Start-Process -FilePath "cmd.exe" -ArgumentList ('/c ""' + $actualizarBat + '" --no-pause"') -NoNewWindow -Wait -PassThru
                if ($pAct.ExitCode -ne 0) {
                    throw "La actualizacion de la base de datos fallo (codigo $($pAct.ExitCode)). Revise logs y respaldos."
                }
                Write-Host "Base de datos actualizada con exito conservando todos los datos." -ForegroundColor Green
                return
            } else {
                throw "No se encontro actualizar_bd.bat para ejecutar la actualizacion."
            }
        } else {
            throw "Operacion cancelada por el usuario. La base de datos no fue modificada."
        }
    }

    $envExample = Join-Path $scriptDir ".env.example"
    if (-not (Test-Path -LiteralPath $envFile -PathType Leaf)) {
        if (Test-Path -LiteralPath $envExample -PathType Leaf) {
            Copy-Item -LiteralPath $envExample -Destination $envFile -Force
            Write-Host "Se inicializo .env a partir de .env.example."
        } else {
            throw "No se encontró .env ni .env.example. Configure las credenciales antes de crear la base nueva."
        }
    }
    $settings = Read-EnvSettings $envFile
    $dbUser = if ($settings.ContainsKey("DB_USER")) { $settings["DB_USER"] } elseif ($settings.ContainsKey("MYSQL_USER")) { $settings["MYSQL_USER"] } else { "restaurante_app" }
    $dbPassword = if ($settings.ContainsKey("DB_PASSWORD")) { $settings["DB_PASSWORD"] } elseif ($settings.ContainsKey("MYSQL_PASSWORD")) { $settings["MYSQL_PASSWORD"] } elseif ($settings.ContainsKey("DB_PASS")) { $settings["DB_PASS"] } else { $null }
    if ([string]::IsNullOrWhiteSpace($dbPassword) -or $dbPassword -eq "CAMBIAR_POR_CLAVE_LOCAL_APP" -or $dbPassword -eq "admin") {
        $dbPassword = New-RandomDatabasePassword
        Set-EnvPassword $envFile $dbPassword
        Write-Host "Se generó una contraseña aleatoria de aplicación y se guardó en .env."
    }
    Set-EnvValue $envFile "MYSQL_HOST" $dbHost
    Set-EnvValue $envFile "MYSQL_PORT" $dbPort
    Set-EnvValue $envFile "MYSQL_DATABASE" "restaurante"
    Set-EnvValue $envFile "MYSQL_USER" $dbUser
    if ($settings.ContainsKey("DB_HOST")) { Set-EnvValue $envFile "DB_HOST" $dbHost }
    if ($settings.ContainsKey("DB_PORT")) { Set-EnvValue $envFile "DB_PORT" $dbPort }
    if ($settings.ContainsKey("DB_NAME")) { Set-EnvValue $envFile "DB_NAME" "restaurante" }
    if ($settings.ContainsKey("DB_USER")) { Set-EnvValue $envFile "DB_USER" $dbUser }

    $backupKey = $settings["BACKUP_HMAC_KEY"]
    if ([string]::IsNullOrWhiteSpace($backupKey) -or $backupKey -notmatch '^[0-9a-fA-F]{64}$') {
        $backupKey = New-RandomDatabasePassword
        Set-EnvValue $envFile "BACKUP_HMAC_KEY" $backupKey
        Write-Host "Se generó una clave HMAC aleatoria de 256 bits y se guardó en .env."
    }
    $authSecret = $settings["AUTH_TOKEN_SECRET"]
    if ([string]::IsNullOrWhiteSpace($authSecret) -or $authSecret.Length -lt 32 -or $authSecret -match 'CAMBIAR_POR_') {
        $authSecret = New-RandomDatabasePassword
        Set-EnvValue $envFile "AUTH_TOKEN_SECRET" $authSecret
        Write-Host "Se generó un secreto AUTH_TOKEN_SECRET aleatorio y se guardó en .env."
    }
    Protect-EnvFileAcl $envFile
    if ([string]::IsNullOrWhiteSpace($dbUser) -or [string]::IsNullOrEmpty($dbPassword)) {
        throw "La configuración .env no contiene usuario y contraseña de aplicación válidos."
    }
    if ($dbUser -notmatch '^[A-Za-z0-9_]{1,32}$' -or $dbPassword.Contains("`r") -or $dbPassword.Contains("`n")) {
        throw "Las credenciales de .env contienen caracteres no admitidos por el instalador inicial."
    }
    $quote = { param([string]$value) $value.Replace("\", "\\").Replace("'", "''") }
    $userProbeSql = "SELECT COUNT(*) FROM mysql.user WHERE user='$(& $quote $dbUser)' AND host IN ('127.0.0.1','localhost')"
    $userProbe = Invoke-MySql $rootFile @("-N", "-B", "-e", $userProbeSql) $null
    if ($userProbe.Code -ne 0 -or $userProbe.Output.Trim() -ne "0") {
        throw "El usuario MySQL '$dbUser' ya existe o no se pudo verificar. Use instalacion_completa_un_clic.bat para sincronizar automáticamente."
    }
    $sqlCreate = "CREATE DATABASE restaurante CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci; " +
        "CREATE USER '$(& $quote $dbUser)'@'127.0.0.1' IDENTIFIED BY '$(& $quote $dbPassword)'; " +
        "CREATE USER '$(& $quote $dbUser)'@'localhost' IDENTIFIED BY '$(& $quote $dbPassword)'; " +
        "GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, ALTER, INDEX, REFERENCES ON restaurante.* TO '$(& $quote $dbUser)'@'127.0.0.1'; " +
        "GRANT DROP, LOCK TABLES, CREATE VIEW, SHOW VIEW, TRIGGER ON restaurante.* TO '$(& $quote $dbUser)'@'127.0.0.1'; " +
        "GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, ALTER, INDEX, REFERENCES, DROP, LOCK TABLES, CREATE VIEW, SHOW VIEW, TRIGGER ON restaurante.* TO '$(& $quote $dbUser)'@'localhost'; " +
        "FLUSH PRIVILEGES;"
    $create = Invoke-MySql $rootFile @() $sqlCreate
    if ($create.Code -ne 0) { throw "No se pudo crear la base nueva y su usuario de aplicación. $($create.Output)" }

    if ($recienInicializado -and $mysqlDataDir) {
        $rootSecret = New-RandomDatabasePassword
        $sqlRotateRoot = "SET PASSWORD FOR 'root'@'localhost' = '$(& $quote $rootSecret)'; FLUSH PRIVILEGES;"
        $rot = Invoke-MySql $rootFile @() $sqlRotateRoot
        if ($rot.Code -eq 0) {
            $rootSecretPath = Join-Path $mysqlDataDir ".root_secret"
            [System.IO.File]::WriteAllText($rootSecretPath, $rootSecret, [System.Text.UTF8Encoding]::new($false))
            Protect-EnvFileAcl $rootSecretPath
        }
    }

    $appFile = New-ClientOptionFile $dbUser $dbPassword $dbHost $dbPort
    try {
        $sql = Get-Content -LiteralPath $sqlFile -Raw -Encoding UTF8
        $import = Invoke-MySql $appFile @("restaurante") $sql
        if ($import.Code -ne 0) { throw "Falló la carga inicial de BD.sql (código $($import.Code)). $($import.Output)" }
    } finally {
        Remove-Item -LiteralPath $appFile -Force -ErrorAction SilentlyContinue
    }
    Write-Host "Esquema inicial cargado en una base que no existía. Usuario de aplicación: $dbUser" -ForegroundColor Green
} finally {
    if ($rootFile) { Remove-Item -LiteralPath $rootFile -Force -ErrorAction SilentlyContinue }
    if ($rootPtr -ne [IntPtr]::Zero) { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($rootPtr) }
}
