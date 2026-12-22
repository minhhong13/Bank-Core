$ErrorActionPreference = 'Stop'
$backend = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$jar = Join-Path $backend 'target/bankcore-backend-0.1.0-SNAPSHOT-exec.jar'
if (!(Test-Path -LiteralPath $jar -PathType Leaf)) {
    throw 'Build the backend with mvn package before using the branch scope tool.'
}
& java '-Dloader.main=vn.bankcore.readonly.BranchScopeCli' '-cp' $jar 'org.springframework.boot.loader.launch.PropertiesLauncher' @args
if ($LASTEXITCODE -ne 0) { throw 'Branch mapping operation failed.' }
