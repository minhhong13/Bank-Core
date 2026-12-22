$ErrorActionPreference = 'Stop'
$config = Join-Path (Resolve-Path (Join-Path $PSScriptRoot '../backend')).Path '.env.app'
$secret = $null
$pointer = [IntPtr]::Zero
$plain = $null
$temporary = $null

try {
    if (!(Test-Path -LiteralPath $config -PathType Leaf)) { throw 'Không tìm thấy backend/.env.app.' }
    $lines = [IO.File]::ReadAllLines($config)
    $passwordLines = @($lines | Where-Object { $_ -match '^\s*ORACLE_PASSWORD\s*=' })
    if ($passwordLines.Count -ne 1 -or $passwordLines[0] -notmatch '^\s*ORACLE_PASSWORD\s*=\s*$') {
        throw 'Trường mật khẩu đã có giá trị hoặc cấu hình không hợp lệ. Hãy kiểm tra file cục bộ.'
    }
    Write-Host 'Nhập mật khẩu Oracle được cấp cho DT08_APP. Ký tự sẽ được ẩn.' -ForegroundColor Cyan
    Write-Host 'Chỉ sử dụng tài khoản được phép kết nối cơ sở dữ liệu đã cấu hình.'
    $secret = Read-Host 'Mật khẩu' -AsSecureString
    if (!$secret -or $secret.Length -eq 0) { throw 'Mật khẩu không được để trống.' }
    $pointer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secret)
    $plain = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($pointer)
    $escaped = [Text.StringBuilder]::new()
    foreach ($character in $plain.ToCharArray()) {
        $number = [int]$character
        if ($character -eq '\') { [void]$escaped.Append('\\') }
        elseif ($number -eq 32) { [void]$escaped.Append('\ ') }
        elseif ($number -lt 32 -or $number -gt 126) { [void]$escaped.Append(('\u{0:X4}' -f $number)) }
        else { [void]$escaped.Append($character) }
    }
    for ($i = 0; $i -lt $lines.Length; $i++) {
        if ($lines[$i] -match '^\s*ORACLE_PASSWORD\s*=') { $lines[$i] = 'ORACLE_PASSWORD=' + $escaped.ToString() }
    }
    $temporary = $config + '.' + [guid]::NewGuid().ToString('N') + '.tmp'
    [IO.File]::WriteAllLines($temporary, $lines, [Text.UTF8Encoding]::new($false))
    [IO.File]::Move($temporary, $config, $true)
    $temporary = $null
    Write-Host 'Đã lưu mật khẩu cục bộ. Quay lại Codex và báo đã nhập.' -ForegroundColor Green
    Start-Sleep -Seconds 3
} catch {
    Write-Host ('Không lưu được cấu hình. ' + $_.Exception.Message) -ForegroundColor Red
    [void](Read-Host 'Nhấn Enter để đóng')
    exit 1
} finally {
    if ($pointer -ne [IntPtr]::Zero) { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($pointer) }
    if ($secret) { $secret.Dispose() }
    $plain = $null
    $escaped = $null
    if ($temporary -and (Test-Path -LiteralPath $temporary)) { Remove-Item -LiteralPath $temporary -Force }
}
