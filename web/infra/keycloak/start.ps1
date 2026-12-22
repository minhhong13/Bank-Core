param([switch]$SkipUserProvisioning)
$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot
$local = Join-Path $root 'local'
$bootstrap = Join-Path $local 'bootstrap.env'
$usersFile = Join-Path $local 'users.json'
$utf8 = [System.Text.UTF8Encoding]::new($false)
function New-LocalSecret {
    $bytes = [System.Security.Cryptography.RandomNumberGenerator]::GetBytes(32)
    [Convert]::ToBase64String($bytes).TrimEnd('=').Replace('+','-').Replace('/','_')
}
function Assert-DockerSuccess {
    if ($LASTEXITCODE -ne 0) { throw 'Docker command failed. Check Docker Desktop access.' }
}
$existing = docker ps -a --filter 'name=^/bankcore-keycloak-dev$' --format '{{.ID}}'
Assert-DockerSuccess
if ($existing) {
    $project = docker inspect --format '{{ index .Config.Labels "com.docker.compose.project" }}' bankcore-keycloak-dev
    Assert-DockerSuccess
    if ($project -ne 'bankcore-keycloak-dev' -or !(Test-Path -LiteralPath $bootstrap)) {
        throw 'A container with this name already exists. Existing configuration was left untouched.'
    }
}
$volume = docker volume ls --filter 'name=^bankcore-keycloak-dev_keycloak-data$' --format '{{.Name}}'
Assert-DockerSuccess
if ($volume) {
    $project = docker volume inspect --format '{{ index .Labels "com.docker.compose.project" }}' $volume
    Assert-DockerSuccess
    if ($project -ne 'bankcore-keycloak-dev' -or !(Test-Path -LiteralPath $bootstrap)) {
        throw 'An existing volume has no matching local bootstrap configuration. It was left untouched.'
    }
}
New-Item -ItemType Directory -Path $local -Force | Out-Null
if (!(Test-Path -LiteralPath $bootstrap)) {
    [IO.File]::WriteAllText($bootstrap, "KC_BOOTSTRAP_ADMIN_USERNAME=bankcore-bootstrap`nKC_BOOTSTRAP_ADMIN_PASSWORD=$(New-LocalSecret)`n", $utf8)
}
docker compose --env-file $bootstrap -f (Join-Path $root 'compose.yaml') up -d
Assert-DockerSuccess
$base = 'http://127.0.0.1:8180'
$ready = $false
for ($i=0; $i -lt 90; $i++) {
    try {
        $metadata = Invoke-RestMethod -Uri "$base/realms/bank-core-dev/.well-known/openid-configuration" -TimeoutSec 3
        if ($metadata.issuer -eq "$base/realms/bank-core-dev") { $ready=$true; break }
    } catch {}
    Start-Sleep -Seconds 2
}
if (!$ready) { throw 'Keycloak discovery did not become ready. Check the local container logs.' }
if ($SkipUserProvisioning) { Write-Output 'Keycloak realm discovery ready; user provisioning skipped.'; return }

$config = @{}
Get-Content -LiteralPath $bootstrap | ForEach-Object {
    if ($_ -match '^([A-Z_]+)=(.*)$') { $config[$matches[1]] = $matches[2] }
}
$tokenResponse = Invoke-RestMethod -Method Post -Uri "$base/realms/master/protocol/openid-connect/token" -Body @{
    grant_type='password'; client_id='admin-cli'; username=$config.KC_BOOTSTRAP_ADMIN_USERNAME
    password=$config.KC_BOOTSTRAP_ADMIN_PASSWORD
}
$headers = @{ Authorization = "Bearer $($tokenResponse.access_token)" }
if (!(Test-Path -LiteralPath $usersFile)) {
    $records = @(
        @{ username='dev-system-admin'; role='QUAN_TRI_HE_THONG' },
        @{ username='dev-business-admin'; role='QUAN_TRI_VIEN' },
        @{ username='dev-auditor'; role='KIEM_TOAN_VIEN' },
        @{ username='dev-teller'; role='GIAO_DICH_VIEN' }
    ) | ForEach-Object { @{ username=$_.username; role=$_.role; password=(New-LocalSecret); marker=[guid]::NewGuid().ToString() } }
    [IO.File]::WriteAllText($usersFile, (ConvertTo-Json -InputObject @($records) -Depth 5), $utf8)
}
$users = Get-Content -LiteralPath $usersFile -Raw | ConvertFrom-Json
$admin = "$base/admin/realms/bank-core-dev"
foreach ($user in $users) {
    $encoded = [Uri]::EscapeDataString($user.username)
    $response = Invoke-RestMethod -Headers $headers -Uri "$admin/users?username=$encoded&exact=true"
    $found = @($response | Where-Object { $_ -and $_.id })
    if ($found.Count -eq 0) {
        $body = @{
            username=$user.username; enabled=$true
            firstName='BankCore'; lastName='Development'
            email="$($user.username)@example.invalid"; emailVerified=$true
            credentials=@(@{ type='password'; value=$user.password; temporary=$false })
        } | ConvertTo-Json -Depth 8
        Invoke-RestMethod -Method Post -Headers $headers -ContentType 'application/json' -Uri "$admin/users" -Body $body | Out-Null
        $response = Invoke-RestMethod -Headers $headers -Uri "$admin/users?username=$encoded&exact=true"
        $found = @($response | Where-Object { $_ -and $_.id })
        if ($found.Count -ne 1) { throw 'Unable to identify the newly created development user.' }
        $user | Add-Member -NotePropertyName id -NotePropertyValue $found[0].id -Force
        [IO.File]::WriteAllText($usersFile, (ConvertTo-Json -InputObject @($users) -Depth 8), $utf8)
    }
    if ($found.Count -ne 1) { throw 'Unable to identify the local development user safely.' }
    if (!$user.id -or $found[0].id -ne $user.id) {
        throw 'A development username does not match its local provisioning identifier. It was not modified.'
    }
    $id = $found[0].id
    $role = Invoke-RestMethod -Headers $headers -Uri "$admin/roles/$($user.role)"
    $response = Invoke-RestMethod -Headers $headers -Uri "$admin/users/$id/role-mappings/realm"
    $assigned = @($response | Where-Object { $_ -and $_.id })
    if ($assigned.name -notcontains $user.role) {
        $body = ConvertTo-Json -InputObject @($role) -Depth 8
        Invoke-RestMethod -Method Post -Headers $headers -ContentType 'application/json' -Uri "$admin/users/$id/role-mappings/realm" -Body $body | Out-Null
    }
}
Write-Output 'Keycloak discovery and local development users are ready. No Oracle access grants were created.'
