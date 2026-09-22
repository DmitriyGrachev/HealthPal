[CmdletBinding()]
param(
    [Parameter(Mandatory)][string]$SourceConfigPath,
    [Parameter(Mandatory)][string]$TargetConfigPath,
    [Parameter(Mandatory)][string]$ArtifactsDirectory,
    [Parameter(Mandatory)][string]$PostgresBin,
    [switch]$JournalCoverage
)
# Requires two explicitly prepared disposable PostgreSQL 16 databases and a stopped application.
$repo=[IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../../..'))
. (Join-Path $repo 'scripts/local-common.ps1')
$source=Get-HealthPalTarget (Get-HealthPalConfig $SourceConfigPath)
$target=Get-HealthPalTarget (Get-HealthPalConfig $TargetConfigPath)
$expectedSource=if($JournalCoverage){'healthpal_ops_source_13'}else{'healthpal_ops_source'}
$expectedTarget=if($JournalCoverage){'healthpal_ops_restored_13'}else{'healthpal_ops_restored'}
if($source.Host -ne '127.0.0.1' -or $target.Host -ne '127.0.0.1' -or $source.Name -ne $expectedSource -or $target.Name -ne $expectedTarget) {
    throw 'Only the explicitly named disposable operations fixtures are accepted.'
}
if($JournalCoverage) {
    foreach($database in @($source,$target)) {
        if((Get-HealthPalScalar $database "SELECT shobj_description(oid,'pg_database') FROM pg_database WHERE datname=current_database()" $PostgresBin) -ne 'healthpal-disposable-operations-test'){throw 'Unmarked journal operations fixture'}
    }
    foreach($table in @('workout_journal_entry','workout_journal_selection','workout_journal_operation','nutrition_journal_meal','nutrition_journal_food','nutrition_journal_day','nutrition_journal_import','nutrition_journal_command','nutrition_external_selection','nutrition_connector_state','journal_template','journal_favorite_food','journal_shortcut_command','investigation_reviews','investigation_decisions','investigation_context_links')) {
        if([long](Get-HealthPalScalar $source "SELECT count(*) FROM $table" $PostgresBin) -lt 1){throw "Missing journal fixture coverage: $table"}
    }
}
Assert-HealthPalExternalPath $ArtifactsDirectory
function Expect-Failure([scriptblock]$Action,[string]$Code) {
    try { & $Action | Out-Null } catch { if($_.Exception.Message.Contains($Code)){return};throw }
    throw "Expected failure: $Code"
}
function Snapshot($Database) {
    $tables=(Get-HealthPalScalar $Database "SELECT tablename FROM pg_tables WHERE schemaname='public' ORDER BY tablename" $PostgresBin) -split '\r?\n'
    $result=@()
    foreach($table in $tables) {
        if($table -notmatch '^[a-z0-9_]+$'){throw 'Unexpected fixture table name'}
        $result += $table + ':' + (Get-HealthPalScalar $Database "SELECT count(*)::text||':'||md5(coalesce(string_agg(to_jsonb(t)::text,',' ORDER BY to_jsonb(t)::text),'')) FROM public.$table t" $PostgresBin)
    }
    return ($result -join "`n")
}
$before=Snapshot $source
& (Join-Path $repo 'scripts/backup-local.ps1') -ConfigPath $SourceConfigPath -BackupDirectory $ArtifactsDirectory -PostgresBin $PostgresBin
$manifestPath=(Get-ChildItem -LiteralPath $ArtifactsDirectory -Filter 'healthpal-*.json' | Sort-Object LastWriteTime -Descending | Select-Object -First 1).FullName
$backup=Read-HealthPalBackup $manifestPath
$damaged=Join-Path $ArtifactsDirectory 'invalid-manifest.json'
$bad=$backup.Manifest | ConvertTo-Json -Depth 8 | ConvertFrom-Json
$bad.sha256='0'*64
$bad | ConvertTo-Json -Depth 8 | Set-Content -LiteralPath $damaged -Encoding utf8
Expect-Failure { & (Join-Path $repo 'scripts/restore-local.ps1') -ManifestPath $damaged -TargetConfigPath $TargetConfigPath -PostgresBin $PostgresBin } 'BACKUP_INVALID'
$bad.sha256=$backup.Manifest.sha256; $bad.schemaVersion='99999'
$bad | ConvertTo-Json -Depth 8 | Set-Content -LiteralPath $damaged -Encoding utf8
Expect-Failure { & (Join-Path $repo 'scripts/restore-local.ps1') -ManifestPath $damaged -TargetConfigPath $TargetConfigPath -PostgresBin $PostgresBin } 'RESTORE_SCHEMA_INCOMPATIBLE'
$bad.schemaVersion=$backup.Manifest.schemaVersion; $bad.signingKeySha256='0'*64
$bad | ConvertTo-Json -Depth 8 | Set-Content -LiteralPath $damaged -Encoding utf8
Expect-Failure { & (Join-Path $repo 'scripts/restore-local.ps1') -ManifestPath $damaged -TargetConfigPath $TargetConfigPath -PostgresBin $PostgresBin } 'BACKUP_KEYS_MISMATCH'
& (Join-Path $repo 'scripts/restore-local.ps1') -ManifestPath $manifestPath -TargetConfigPath $TargetConfigPath -PostgresBin $PostgresBin
if((Snapshot $target) -cne $before){throw 'Restored table contents differ from the source'}
Expect-Failure { & (Join-Path $repo 'scripts/restore-local.ps1') -ManifestPath $manifestPath -TargetConfigPath $TargetConfigPath -PostgresBin $PostgresBin } 'DATABASE_NOT_EMPTY'
Expect-Failure { & (Join-Path $repo 'scripts/restore-local.ps1') -ManifestPath $manifestPath -TargetConfigPath $SourceConfigPath -PostgresBin $PostgresBin } 'RESTORE_TARGET_INVALID'
if((Snapshot $source) -cne $before){throw 'Source changed during backup/restore'}
Write-Output ('PASS: physical backup/restore; '+($before -split "`n").Count+' tables match; checksum, schema, key, nonempty and original-target guards.')
