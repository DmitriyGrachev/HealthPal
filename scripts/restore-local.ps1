[CmdletBinding()]
param(
    [Parameter(Mandatory)][string]$ManifestPath,
    [Parameter(Mandatory)][string]$TargetConfigPath,
    [string]$PostgresBin
)
. (Join-Path $PSScriptRoot 'local-common.ps1')
# Validate the archive before even connecting to a target.
$backup = Read-HealthPalBackup $ManifestPath
Assert-HealthPalRestoreSchema $backup.Manifest
$config = Get-HealthPalConfig $TargetConfigPath
Assert-HealthPalBackupKeys $backup.Manifest $config
$target = Get-HealthPalTarget $config
$source = $backup.Manifest.database
if ($source.host -eq $target.Host -and $source.port -eq $target.Port -and $source.name -eq $target.Name) {
    throw 'RESTORE_TARGET_INVALID: restore into a different empty database.'
}
$database = Assert-HealthPalDatabase -Target $target -PostgresBin $PostgresBin -Empty -NoOtherConnections
if ($database.VectorVersion -ne $backup.Manifest.vectorVersion -or [math]::Floor($backup.Manifest.postgresVersion / 10000) -ne 16) {
    throw 'RESTORE_TARGET_INVALID: PostgreSQL/pgvector versions are incompatible.'
}
# --single-transaction leaves a failed restore empty. Never use --clean or change the owner's active config.
[void](Invoke-HealthPalPg -Target $target -Program 'pg_restore' -PostgresBin $PostgresBin -Arguments @('--exit-on-error','--single-transaction','--no-owner','--no-privileges',$backup.Archive))
$restoredVersion = Get-HealthPalScalar $target 'SELECT version FROM flyway_schema_history WHERE success AND version IS NOT NULL ORDER BY installed_rank DESC LIMIT 1' $PostgresBin
if ($restoredVersion -ne $backup.Manifest.schemaVersion) { throw 'RESTORE_VALIDATION_FAILED: schema version differs.' }
if ($backup.Manifest.installationId) {
    $restoredId = Get-HealthPalScalar $target 'SELECT installation_id::text FROM local_installation WHERE id=1' $PostgresBin
    if ($restoredId -ne $backup.Manifest.installationId) { throw 'RESTORE_VALIDATION_FAILED: installation identity differs.' }
}
Write-Output 'Restore completed in the separate target. First start it with start-local.ps1 -RecoveryMode and this TargetConfigPath; verify the owner, timezone and saved data.'
Write-Output 'For an older schema use an explicit backed-up upgrade before starting. Enable normal processing only after verifying the restored copy.'
Write-Output 'The active installation config was not changed. Use the original encryption key for this restored copy.'
