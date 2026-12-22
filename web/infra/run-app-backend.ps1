param([ValidateRange(1,65535)][int]$Port = 8083)
$ErrorActionPreference = 'Stop'
$backend = (Resolve-Path (Join-Path $PSScriptRoot '../backend')).Path
$config = Join-Path $backend '.env.app'
$jar = Join-Path $backend 'target/bankcore-backend-0.1.0-SNAPSHOT-exec.jar'
if (!(Test-Path -LiteralPath $config)) { throw 'Create backend/.env.app from .env.app.example using the DT08_APP development credential.' }
if ([string]::IsNullOrWhiteSpace($env:ORACLE_PASSWORD) -and
        !(Select-String -LiteralPath $config -Pattern '^\s*ORACLE_PASSWORD\s*=\s*\S.*$' -Quiet)) {
    throw 'Enter the issued DT08_APP password in backend/.env.app or set ORACLE_PASSWORD before starting.'
}
if (!(Test-Path -LiteralPath $jar)) { throw 'Build the backend with Maven first.' }
$listener = [Net.Sockets.TcpListener]::new([Net.IPAddress]::Loopback, $Port)
try { $listener.ExclusiveAddressUse = $true; $listener.Start() }
catch { throw "Port $Port is unavailable. Choose another port with -Port." }
finally { $listener.Stop() }

$settings = @{
    SERVER_ADDRESS = '127.0.0.1'; SERVER_PORT = [string]$Port
    WEB_ALLOWED_ORIGINS = 'http://127.0.0.1:5174'
    BANK_ORACLE_ACCESS_MODE = 'app'; BANK_READ_API_MODE = 'oracle'
    BANK_ORACLE_PACKAGE_EXECUTE_ENABLED = 'true'; BANK_ORACLE_WRITE_ENABLED = 'true'
    BANK_READ_ONLY_REPORTS_ENABLED = 'false'
}
if ([string]::IsNullOrWhiteSpace($env:JWT_HMAC_SECRET_B64)) {
    $settings.JWT_HMAC_SECRET_B64 = [Convert]::ToBase64String([Security.Cryptography.RandomNumberGenerator]::GetBytes(32))
}
$previous = @{}
foreach ($key in $settings.Keys) {
    $previous[$key] = [Environment]::GetEnvironmentVariable($key, 'Process')
    [Environment]::SetEnvironmentVariable($key, $settings[$key], 'Process')
}
Push-Location $backend
try {
    & java -jar $jar --spring.profiles.active=app
    if ($LASTEXITCODE -ne 0) { throw 'Backend failed.' }
} finally {
    Pop-Location
    foreach ($key in $settings.Keys) { [Environment]::SetEnvironmentVariable($key, $previous[$key], 'Process') }
}
