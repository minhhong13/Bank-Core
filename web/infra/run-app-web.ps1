param([ValidateRange(1,65535)][int]$BackendPort = 8083)
$ErrorActionPreference = 'Stop'
$web = (Resolve-Path (Join-Path $PSScriptRoot '../web')).Path
try {
    $health = Invoke-RestMethod -Uri "http://127.0.0.1:$BackendPort/actuator/health/readiness" -TimeoutSec 8
    if ($health.status -ne 'UP') { throw 'Oracle readiness is not UP.' }
} catch { throw "Backend or Oracle is not ready on port $BackendPort. Start run-app-backend.ps1 first." }
$settings = @{
    VITE_DATA_SOURCE = 'api'; VITE_API_BASE_URL = "http://127.0.0.1:$BackendPort/api/v1"
    VITE_ORACLE_OPERATIONS_ENABLED = 'true'; VITE_READ_ONLY_OIDC = 'false'
}
$previous = @{}
foreach ($key in $settings.Keys) {
    $previous[$key] = [Environment]::GetEnvironmentVariable($key, 'Process')
    [Environment]::SetEnvironmentVariable($key, $settings[$key], 'Process')
}
Push-Location $web
try {
    & npm.cmd run dev -- --port 5174 --strictPort
    if ($LASTEXITCODE -ne 0) { throw 'Web failed.' }
} finally {
    Pop-Location
    foreach ($key in $settings.Keys) { [Environment]::SetEnvironmentVariable($key, $previous[$key], 'Process') }
}
