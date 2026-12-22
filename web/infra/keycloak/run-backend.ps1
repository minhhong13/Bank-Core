param(
    [ValidateRange(0,65535)][int]$Port = 0,
    [string]$ApprovedPolicyFile,
    [string]$ApprovalPublicKeyFile,
    [string]$ApprovalKeySha256
)
$ErrorActionPreference = 'Stop'
if ($Port -eq 0) {
    $Port = [int]((Get-Content -Raw -LiteralPath (Join-Path $PSScriptRoot 'local-stack.json') | ConvertFrom-Json).backendPort)
    if ($Port -lt 1 -or $Port -gt 65535) { throw 'Invalid canonical Backend port.' }
}
$repo = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$backend = Join-Path $repo 'backend'
$jar = Join-Path $backend 'target/bankcore-backend-0.1.0-SNAPSHOT-exec.jar'
if (!(Test-Path -LiteralPath $jar)) { throw 'Build the backend with Maven first.' }
$listener = [Net.Sockets.TcpListener]::new([Net.IPAddress]::Loopback, $Port)
try {
    $listener.ExclusiveAddressUse = $true
    $listener.Start()
} catch {
    $owners = @(Get-NetTCPConnection -State Listen -LocalPort $Port -ErrorAction SilentlyContinue |
        Select-Object -ExpandProperty OwningProcess -Unique) -join ', '
    throw "Không thể mở cổng $Port. PID đang lắng nghe: $owners. Hãy kiểm tra tiến trình từ tài khoản đã khởi động nó."
} finally {
    $listener.Stop()
}
$env:SERVER_ADDRESS='127.0.0.1'
$env:SERVER_PORT=[string]$Port
$env:WEB_ALLOWED_ORIGINS='http://127.0.0.1:5173'
$env:BANK_READ_API_MODE='disabled'
$env:BANK_ORACLE_PACKAGE_EXECUTE_ENABLED='false'
$env:BANK_ORACLE_WRITE_ENABLED='false'
$env:BANK_READ_ONLY_REPORTS_ENABLED='true'
$env:BANK_READ_ONLY_ISSUER='http://127.0.0.1:8180/realms/bank-core-dev'
$env:BANK_READ_ONLY_AUDIENCE='bank-core-api'
$env:BANK_READ_ONLY_DISCOVERY_URI='http://127.0.0.1:8180/realms/bank-core-dev/.well-known/openid-configuration'
$env:BANK_READ_ONLY_JWKS_URI=''
$env:BANK_READ_ONLY_PUBLIC_KEY_FILE=''
$env:BANK_READ_ONLY_ROLE_CLAIM=''
$env:BANK_READ_ONLY_AUDITOR_ROLE_VALUE=''
$env:BANK_READ_ONLY_ROLES_CLAIM='bank_roles'
if ($ApprovedPolicyFile) {
    if (!$ApprovalPublicKeyFile -or $ApprovalKeySha256 -notmatch '^[0-9a-fA-F]{64}$') {
        throw 'A trusted approval public key and its independently verified SHA-256 fingerprint are required.'
    }
    $env:BANK_READ_ONLY_POLICY_FILE=(Resolve-Path -LiteralPath $ApprovedPolicyFile).Path
    $env:BANK_READ_ONLY_APPROVAL_PUBLIC_KEY_FILE=(Resolve-Path -LiteralPath $ApprovalPublicKeyFile).Path
    $env:BANK_READ_ONLY_APPROVAL_KEY_SHA256=$ApprovalKeySha256
} else {
    $env:BANK_READ_ONLY_POLICY_FILE=''
    $env:BANK_READ_ONLY_APPROVAL_PUBLIC_KEY_FILE=''
    $env:BANK_READ_ONLY_APPROVAL_KEY_SHA256=''
}
Push-Location $backend
try { & java -jar $jar; if ($LASTEXITCODE -ne 0) { throw 'Backend failed.' } }
finally { Pop-Location }
