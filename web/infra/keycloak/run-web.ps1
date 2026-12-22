param([ValidateRange(0,65535)][int]$BackendPort = 0)
$ErrorActionPreference = 'Stop'
if ($BackendPort -eq 0) {
    $BackendPort = [int]((Get-Content -Raw -LiteralPath (Join-Path $PSScriptRoot 'local-stack.json') | ConvertFrom-Json).backendPort)
    if ($BackendPort -lt 1 -or $BackendPort -gt 65535) { throw 'Invalid canonical Backend port.' }
}
$web = (Resolve-Path (Join-Path $PSScriptRoot '../../web')).Path
$identityUrl = "http://127.0.0.1:$BackendPort/api/v1/read-only/identity"
try {
    $probe = Invoke-WebRequest -Uri $identityUrl -Method Get -TimeoutSec 5 -SkipHttpErrorCheck
} catch {
    throw "Backend cổng $BackendPort chưa truy cập được. Hãy khởi động run-backend.ps1 cùng cổng trước."
}
$identityError = $null
try { $identityError = $probe.Content | ConvertFrom-Json } catch {}
if ($probe.StatusCode -ne 401 -or $identityError.code -ne 'AUTH_FAILED') {
    throw "Backend cổng $BackendPort chưa xác nhận cấu hình OIDC chỉ đọc (HTTP $($probe.StatusCode)). Hãy kiểm tra tiến trình đang dùng cổng."
}
try {
    $health = Invoke-WebRequest -Uri "http://127.0.0.1:$BackendPort/actuator/health/liveness" -TimeoutSec 5 -SkipHttpErrorCheck
    if ($health.StatusCode -ne 200) { throw 'Backend liveness failed.' }
} catch { throw "Backend cổng $BackendPort chưa sẵn sàng. Hãy kiểm tra liveness trước khi mở Web." }
$env:VITE_DATA_SOURCE='api'
$env:VITE_API_BASE_URL="http://127.0.0.1:$BackendPort/api/v1"
$env:VITE_READ_ONLY_OIDC='true'
$env:VITE_READ_ONLY_IDENTITY='true'
$env:VITE_READ_ONLY_OIDC_AUTHORITY='http://127.0.0.1:8180/realms/bank-core-dev'
$env:VITE_READ_ONLY_OIDC_CLIENT_ID='bank-core-web'
$env:VITE_READ_ONLY_OIDC_SCOPE='openid profile'
$env:VITE_READ_ONLY_OIDC_RESOURCE=''
$env:VITE_READ_ONLY_OIDC_END_SESSION='true'
Push-Location $web
try { & npm.cmd run dev -- --port 5173 --strictPort; if ($LASTEXITCODE -ne 0) { throw 'Web failed.' } }
finally { Pop-Location }
