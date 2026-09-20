[CmdletBinding()]
param(
    [string]$ConfigPath = (Join-Path $env:LOCALAPPDATA 'HealthPal\config\local.properties'),
    [string]$BackupDirectory = (Join-Path $env:LOCALAPPDATA 'HealthPal\backups'),
    [string]$PostgresBin
)
. (Join-Path $PSScriptRoot 'local-common.ps1')
Assert-HealthPalExternalPath $BackupDirectory
$config = Get-HealthPalConfig $ConfigPath
$target = Get-HealthPalTarget $config
$database = Assert-HealthPalDatabase -Target $target -PostgresBin $PostgresBin -NoOtherConnections
$schema = Get-HealthPalScalar $target 'SELECT version FROM flyway_schema_history WHERE success AND version IS NOT NULL ORDER BY installed_rank DESC LIMIT 1' $PostgresBin
if (!$schema) { throw 'DATABASE_SCHEMA_INCOMPATIBLE: no successful schema version.' }
$tableExists = Get-HealthPalScalar $target "SELECT to_regclass('public.local_installation') IS NOT NULL" $PostgresBin
$id = if ($tableExists -eq 't') { Get-HealthPalScalar $target 'SELECT installation_id::text FROM local_installation WHERE id=1' $PostgresBin } else { $null }
$folder = [IO.Path]::GetFullPath($BackupDirectory)
New-Item -ItemType Directory -Path $folder -Force | Out-Null
Protect-HealthPalPath $folder
$name = 'healthpal-' + [DateTime]::UtcNow.ToString('yyyyMMdd-HHmmss') + '-' + [Guid]::NewGuid().ToString('N').Substring(0,8)
$partial = Join-Path $folder ($name + '.dump.partial')
$archive = Join-Path $folder ($name + '.dump')
$manifestPath = Join-Path $folder ($name + '.json')
[void](Invoke-HealthPalPg -Target $target -Program 'pg_dump' -PostgresBin $PostgresBin -Arguments @('--format=custom',('--file=' + $partial)))
Move-Item -LiteralPath $partial -Destination $archive
Protect-HealthPalPath $archive
$manifest = @{
    formatVersion=1; installationId=$id; applicationVersion='0.0.1-SNAPSHOT'; schemaVersion=$schema
    postgresVersion=$database.PostgresVersion; vectorVersion=$database.VectorVersion
    createdAt=[DateTime]::UtcNow.ToString('o'); database=@{host=$target.Host;port=$target.Port;name=$target.Name}
    archive=[IO.Path]::GetFileName($archive); sha256=(Get-FileHash -LiteralPath $archive -Algorithm SHA256).Hash.ToLowerInvariant()
    encryptionKeySha256=(Get-HealthPalKeyFingerprint $config['fatsecret.token-encryption.key'])
    signingKeySha256=(Get-HealthPalKeyFingerprint $config['fitness.app.secret'])
}
[IO.File]::WriteAllText($manifestPath, ($manifest | ConvertTo-Json -Depth 4), [Text.UTF8Encoding]::new($false))
Protect-HealthPalPath $manifestPath
[void](Read-HealthPalBackup $manifestPath)
Write-Output ('Backup verified: ' + $manifestPath)
Write-Output 'Keep a separate protected copy of the original encryption/signing keys. The dump contains no config keys.'
