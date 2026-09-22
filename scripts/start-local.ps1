[CmdletBinding()]
param(
    [string]$ConfigPath = (Join-Path $env:LOCALAPPDATA 'HealthPal\config\local.properties'),
    [string]$JarPath = (Join-Path (Split-Path -Parent $PSScriptRoot) 'target\FitnessApp-0.0.1-SNAPSHOT.jar'),
    [string]$Java = 'java.exe',
    [string]$PostgresBin,
    [switch]$InitializeDatabase,
    [switch]$UpgradeDatabase,
    [string]$BackupManifest,
    [switch]$AcknowledgeLegacyNutritionPurge,
    [switch]$RecoveryMode,
    [switch]$OpenBrowser
)
. (Join-Path $PSScriptRoot 'local-common.ps1')
if ($InitializeDatabase -and $UpgradeDatabase) { throw 'Choose one schema action.' }
$config = Get-HealthPalConfig $ConfigPath
$target = Get-HealthPalTarget $config
[void](Assert-HealthPalDatabase -Target $target -PostgresBin $PostgresBin -Empty:$InitializeDatabase -NoOtherConnections:($InitializeDatabase -or $UpgradeDatabase))
$resolvedJar = (Resolve-Path -LiteralPath $JarPath).ProviderPath
$resolvedConfig = (Resolve-Path -LiteralPath $ConfigPath).ProviderPath
$action = if ($InitializeDatabase) { 'INIT' } elseif ($UpgradeDatabase) { 'UPGRADE' } else { 'VALIDATE' }
if ($UpgradeDatabase) {
    if (!$BackupManifest) { throw 'BACKUP_REQUIRED: supply a verified backup manifest for this target.' }
    $backup = Read-HealthPalBackup $BackupManifest
    Assert-HealthPalBackupKeys $backup.Manifest $config
    if ($backup.Manifest.database.host -ne $target.Host -or $backup.Manifest.database.port -ne $target.Port -or $backup.Manifest.database.name -ne $target.Name) { throw 'BACKUP_INVALID: target does not match.' }
}
$installationFile = Join-Path (Split-Path -Parent $resolvedConfig) 'installation.json'
$tableExists = Get-HealthPalScalar $target "SELECT to_regclass('public.local_installation') IS NOT NULL" $PostgresBin
if ($tableExists -eq 't') {
    $id = Get-HealthPalScalar $target 'SELECT installation_id::text FROM local_installation WHERE id=1' $PostgresBin
    if (!$id) { throw 'OWNER_RECOVERY_REQUIRED: installation metadata is missing.' }
    if (Test-Path -LiteralPath $installationFile) {
        $binding = Get-Content -LiteralPath $installationFile -Raw | ConvertFrom-Json
        if ($binding.installationId -ne $id -or $binding.database.host -ne $target.Host -or $binding.database.port -ne $target.Port -or $binding.database.name -ne $target.Name) {
            throw 'INSTALLATION_MISMATCH: review the selected target and use a separate config directory for a restored copy.'
        }
    } else {
        $bindingJson = @{ installationId=$id; database=@{host=$target.Host; port=$target.Port; name=$target.Name}; applicationVersion='0.0.1-SNAPSHOT' } | ConvertTo-Json -Depth 4
        [IO.File]::WriteAllText($installationFile, $bindingJson, [Text.UTF8Encoding]::new($false))
        Protect-HealthPalPath $installationFile
    }
}
$javaVersion = & $Java -version 2>&1
if ($LASTEXITCODE -ne 0 -or ($javaVersion -join ' ') -notmatch 'version "21\.') { throw 'CONFIG_INVALID: Java 21 is required.' }
$arguments = @('-jar', $resolvedJar, '--spring.profiles.active=local',
    ('--spring.config.additional-location=' + ([Uri]$resolvedConfig).AbsoluteUri), ('--app.local.schema-action=' + $action),
    ('--app.local.installation-file=' + $installationFile))
if ($BackupManifest) { $arguments += '--app.local.backup-manifest=' + (Resolve-Path -LiteralPath $BackupManifest).ProviderPath }
if ($AcknowledgeLegacyNutritionPurge) { $arguments += '--app.local.allow-legacy-nutrition-purge=true' }
if ($RecoveryMode) {
    $arguments += @('--app.chat.enabled=false', '--app.ai.allow-sensitive-external-egress=false', '--app.jobs.worker.enabled=false', '--fatsecret.enabled=false', '--fatsecret.config-check.enabled=false')
    Write-Output 'Recovery mode: AI, FatSecret and background job processing are disabled for this run.'
}
$port = if ($config.ContainsKey('server.port')) { [int]$config['server.port'] } else {8080}
Write-Output ('Starting HealthPal: http://127.0.0.1:' + $port + '/app/ (' + $action + ')')
$browserJob = $null
try {
    if ($OpenBrowser) {
        $browserJob = Start-Job -ArgumentList $port -ScriptBlock {
            param($Port)
            $url = 'http://127.0.0.1:' + $Port
            for ($attempt=0; $attempt -lt 60; $attempt++) {
                try {
                    $status = Invoke-WebRequest ($url + '/web-api/auth/setup-status') -UseBasicParsing -TimeoutSec 1
                    if ($status.StatusCode -eq 200) { Start-Process ($url + '/app/'); return }
                } catch { }
                Start-Sleep -Seconds 1
            }
        }
    }
    & $Java @arguments
    if ($LASTEXITCODE -ne 0) { throw 'START_FAILED: inspect the startup error; no fallback database or port was selected.' }
} finally {
    if ($browserJob) { Stop-Job $browserJob; Remove-Job $browserJob }
}
