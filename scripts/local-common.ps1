Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'

function Protect-HealthPalPath {
    param([Parameter(Mandatory)][string]$Path)
    $resolved = (Resolve-Path -LiteralPath $Path).ProviderPath
    $isDirectory = (Get-Item -LiteralPath $resolved).PSIsContainer
    if ($isDirectory -and $resolved.TrimEnd('\') -in @($env:USERPROFILE, $env:LOCALAPPDATA, $env:APPDATA, $env:SystemRoot, [IO.Path]::GetPathRoot($resolved).TrimEnd('\'))) {
        throw 'CONFIG_INVALID: choose a dedicated HealthPal directory, not a system/profile root.'
    }
    # A fresh DACL avoids reapplying SACL/owner fields, which requires administrator privileges.
    $acl = if ($isDirectory) { [Security.AccessControl.DirectorySecurity]::new() } else { [Security.AccessControl.FileSecurity]::new() }
    $acl.SetAccessRuleProtection($true, $false)
    $ownerSid = [Security.Principal.WindowsIdentity]::GetCurrent().User
    $inheritance = if ($isDirectory) { 'ContainerInherit, ObjectInherit' } else { 'None' }
    foreach ($sid in @($ownerSid, [Security.Principal.SecurityIdentifier]::new('S-1-5-18'))) {
        $rule = [Security.AccessControl.FileSystemAccessRule]::new($sid, 'FullControl', $inheritance, 'None', 'Allow')
        $acl.AddAccessRule($rule)
    }
    $item = Get-Item -LiteralPath $resolved
    if ($PSVersionTable.PSVersion.Major -ge 7) { [IO.FileSystemAclExtensions]::SetAccessControl($item, $acl) }
    else { $item.SetAccessControl($acl) }
}

function Get-HealthPalConfig {
    param([Parameter(Mandatory)][string]$ConfigPath)
    Assert-HealthPalExternalPath $ConfigPath
    if (!(Test-Path -LiteralPath $ConfigPath -PathType Leaf)) { throw 'CONFIG_MISSING: run configure-local.ps1 first, or supply the existing installation config.' }
    $resolved = (Resolve-Path -LiteralPath $ConfigPath).ProviderPath
    $values = @{}
    foreach ($line in [IO.File]::ReadAllLines($resolved)) {
        if ($line -match '^\s*([#!]|$)') { continue }
        if ($line -notmatch '^\s*([^\s=:]+)\s*=\s*(.*)$') { throw 'CONFIG_INVALID: use one key=value per line.' }
        $key = $Matches[1]; $value = $Matches[2]
        if ($values.ContainsKey($key)) { throw ('CONFIG_INVALID: duplicate key ' + $key) }
        $trailingSlashes = $value.Length - $value.TrimEnd('\').Length
        if ($value.Contains('${') -or $trailingSlashes % 2 -ne 0) { throw 'CONFIG_INVALID: placeholders and continuation lines are not supported by the launcher.' }
        # Decode Java properties escapes in one pass; never execute config text.
        $values[$key] = [regex]::Replace($value, '\\(u[0-9a-fA-F]{4}|.)', {
            param($match)
            $escaped = $match.Groups[1].Value
            if ($escaped.StartsWith('u') -and $escaped.Length -eq 5) { return [string][char][Convert]::ToInt32($escaped.Substring(1),16) }
            switch -CaseSensitive ($escaped) { 't' { return "`t" }; 'n' { return "`n" }; 'r' { return "`r" }; 'f' { return "`f" }; default { return $escaped } }
        })
    }
    foreach ($key in @('spring.datasource.url','spring.datasource.username','spring.datasource.password','fitness.app.secret','fatsecret.token-encryption.key')) {
        if (!$values.ContainsKey($key) -or [string]::IsNullOrWhiteSpace($values[$key])) { throw ('CONFIG_MISSING: ' + $key) }
    }
    [void](Get-HealthPalTarget $values)
    $signing = [Convert]::FromBase64String($values['fitness.app.secret'])
    $encryption = [Convert]::FromBase64String($values['fatsecret.token-encryption.key'])
    if ($signing.Length -lt 32 -or $encryption.Length -notin @(16,24,32)) { throw 'CONFIG_INVALID: invalid local key length.' }
    return $values
}

function Get-HealthPalTarget {
    param([Parameter(Mandatory)][hashtable]$Config)
    $url = $Config['spring.datasource.url']
    if (!$url -or !$url.StartsWith('jdbc:postgresql://')) { throw 'CONFIG_INVALID: an explicit PostgreSQL JDBC URL is required.' }
    $uri = [Uri]$url.Substring(5)
    if (!$uri.Host -or $uri.UserInfo -or $uri.Query -or $uri.Fragment -or $uri.AbsolutePath -notmatch '^/[A-Za-z0-9_-]+$') {
        throw 'CONFIG_INVALID: use a PostgreSQL host and database, without URL credentials or parameters.'
    }
    return [PSCustomObject]@{ Host = $uri.Host; Port = $(if ($uri.Port -lt 0) {5432} else {$uri.Port}); Name = $uri.AbsolutePath.Substring(1); Username = $Config['spring.datasource.username']; Password = $Config['spring.datasource.password'] }
}

function Find-HealthPalPgTool {
    param([string]$Name, [string]$PostgresBin)
    $path = if ($PostgresBin) { Join-Path $PostgresBin ($Name + '.exe') } else { (Get-Command ($Name + '.exe') -ErrorAction Stop).Source }
    if (!(Test-Path -LiteralPath $path -PathType Leaf)) { throw ('CONFIG_MISSING: PostgreSQL tool ' + $Name) }
    $version = & $path --version
    if ($LASTEXITCODE -ne 0 -or ($version -join '') -notmatch 'PostgreSQL\) 16\.') { throw 'CONFIG_INVALID: PostgreSQL 16 client tools are required.' }
    return (Resolve-Path -LiteralPath $path).ProviderPath
}

function Invoke-HealthPalPg {
    param([Parameter(Mandatory)]$Target, [Parameter(Mandatory)][string]$Program, [string[]]$Arguments, [string]$PostgresBin)
    $tool = Find-HealthPalPgTool $Program $PostgresBin
    $tempRoot = Join-Path $env:LOCALAPPDATA 'HealthPal\temp'
    New-Item -ItemType Directory -Path $tempRoot -Force | Out-Null
    Protect-HealthPalPath $tempRoot
    $passwordFile = Join-Path $tempRoot ([Guid]::NewGuid().ToString('N') + '.pgpass')
    $escape = { param($value) ([string]$value).Replace('\','\\').Replace(':','\:') }
    $passwordLine = (@($Target.Host, $Target.Port, $Target.Name, $Target.Username, $Target.Password) | ForEach-Object { & $escape $_ }) -join ':'
    [IO.File]::WriteAllText($passwordFile, $passwordLine + [Environment]::NewLine, [Text.UTF8Encoding]::new($false))
    Protect-HealthPalPath $passwordFile
    $previous = @{}
    foreach ($name in @('PGPASSFILE','PGPASSWORD','PGCONNECT_TIMEOUT','PGOPTIONS','PGSERVICE','PGSERVICEFILE')) { $previous[$name] = [Environment]::GetEnvironmentVariable($name, 'Process') }
    try {
        $env:PGPASSFILE = $passwordFile
        foreach ($name in @('PGPASSWORD','PGSERVICE','PGSERVICEFILE')) { Remove-Item -LiteralPath ('Env:' + $name) -ErrorAction SilentlyContinue }
        $env:PGCONNECT_TIMEOUT = '5'
        $env:PGOPTIONS = '-c search_path=public'
        $connectionArgs = @(('--host=' + $Target.Host), ('--port=' + $Target.Port), ('--username=' + $Target.Username), ('--dbname=' + $Target.Name), '--no-password')
        $result = & $tool @connectionArgs @Arguments 2>&1
        if ($LASTEXITCODE -ne 0) { throw ('DATABASE_OPERATION_FAILED: ' + $Program + ' exited with code ' + $LASTEXITCODE) }
        return $result
    } finally {
        foreach ($name in $previous.Keys) {
            if ($null -eq $previous[$name]) { Remove-Item -LiteralPath ('Env:' + $name) -ErrorAction SilentlyContinue }
            else { [Environment]::SetEnvironmentVariable($name, $previous[$name], 'Process') }
        }
        Remove-Item -LiteralPath $passwordFile -Force
    }
}

function Get-HealthPalScalar {
    param($Target, [string]$Sql, [string]$PostgresBin)
    $output = Invoke-HealthPalPg -Target $Target -Program 'psql' -PostgresBin $PostgresBin -Arguments @('-X','-q','-A','-t','-v','ON_ERROR_STOP=1','-c',$Sql)
    return ($output -join [Environment]::NewLine).Trim()
}

function Assert-HealthPalDatabase {
    param($Target, [string]$PostgresBin, [switch]$Empty, [switch]$NoOtherConnections)
    $version = Get-HealthPalScalar $Target "SELECT current_setting('server_version_num')" $PostgresBin
    if ([int]$version -lt 160000 -or [int]$version -ge 170000) { throw 'DATABASE_SCHEMA_INCOMPATIBLE: PostgreSQL 16 is required.' }
    $vector = Get-HealthPalScalar $Target "SELECT extversion FROM pg_extension WHERE extname='vector'" $PostgresBin
    if (!$vector) { throw 'VECTOR_EXTENSION_MISSING: prepare pgvector in the chosen database first.' }
    if ($Empty) {
        $count = Get-HealthPalScalar $Target "SELECT count(*) FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='public' AND c.relkind IN ('r','p','v','m','S','f') AND NOT EXISTS (SELECT 1 FROM pg_depend d WHERE d.classid='pg_class'::regclass AND d.objid=c.oid AND d.deptype='e')" $PostgresBin
        if ($count -ne '0') { throw 'DATABASE_NOT_EMPTY: this operation only accepts a new empty application schema.' }
    }
    if ($NoOtherConnections) {
        $count = Get-HealthPalScalar $Target 'SELECT count(*) FROM pg_stat_activity WHERE datname=current_database() AND pid<>pg_backend_pid()' $PostgresBin
        if ($count -ne '0') { throw 'DATABASE_IN_USE: stop the app and other database clients first.' }
    }
    return [PSCustomObject]@{ PostgresVersion = [int]$version; VectorVersion = $vector }
}

function Read-HealthPalBackup {
    param([Parameter(Mandatory)][string]$ManifestPath)
    $manifestFile = (Resolve-Path -LiteralPath $ManifestPath).ProviderPath
    $manifest = Get-Content -LiteralPath $manifestFile -Raw | ConvertFrom-Json
    if ($manifest.formatVersion -ne 1 -or [IO.Path]::GetFileName($manifest.archive) -ne $manifest.archive -or !$manifest.archive) {
        throw 'BACKUP_INVALID: unsupported manifest or archive path.'
    }
    $archive = Join-Path (Split-Path -Parent $manifestFile) $manifest.archive
    if (!(Test-Path -LiteralPath $archive -PathType Leaf)) { throw 'BACKUP_INVALID: archive is missing.' }
    if ((Get-FileHash -LiteralPath $archive -Algorithm SHA256).Hash -ne $manifest.sha256) { throw 'BACKUP_INVALID: archive checksum mismatch.' }
    return [PSCustomObject]@{ Manifest = $manifest; Archive = (Resolve-Path -LiteralPath $archive).ProviderPath }
}

function Assert-HealthPalExternalPath {
    param([string]$Path)
    $resolved = [IO.Path]::GetFullPath($Path).TrimEnd('\')
    $repository = [IO.Path]::GetFullPath((Split-Path -Parent $PSScriptRoot)).TrimEnd('\')
    if ($resolved -eq $repository -or $resolved.StartsWith($repository + '\', [StringComparison]::OrdinalIgnoreCase)) {
        throw 'CONFIG_INVALID: keep private configuration and backups outside the repository.'
    }
    $ancestor = $resolved
    while ($ancestor) {
        if (Test-Path -LiteralPath (Join-Path $ancestor '.git')) {
            throw 'CONFIG_INVALID: keep private configuration and backups outside Git worktrees.'
        }
        $ancestor = Split-Path -Parent $ancestor
    }
}

function Assert-HealthPalRestoreSchema {
    param($Manifest)
    $migrations = Join-Path (Split-Path -Parent $PSScriptRoot) 'src/main/resources/db/migration'
    $supported = (Get-ChildItem -LiteralPath $migrations -File | ForEach-Object {
        if ($_.Name -match '^V([0-9]+)__') { [int]$Matches[1] }
    } | Measure-Object -Maximum).Maximum
    $version = 0
    if (![int]::TryParse([string]$Manifest.schemaVersion, [ref]$version) -or $version -lt 1 -or $version -gt $supported) {
        throw 'RESTORE_SCHEMA_INCOMPATIBLE: this checkout cannot restore a backup with an unknown or newer schema.'
    }
}

function Get-HealthPalKeyFingerprint {
    param([string]$Key)
    $hash = [Security.Cryptography.SHA256]::Create()
    try { return ([BitConverter]::ToString($hash.ComputeHash([Convert]::FromBase64String($Key)))).Replace('-','').ToLowerInvariant() }
    finally { $hash.Dispose() }
}

function ConvertTo-HealthPalProperty {
    param([string]$Value)
    $result = [Text.StringBuilder]::new()
    foreach ($character in $Value.ToCharArray()) {
        if ($character -eq '\') { [void]$result.Append('\\') }
        elseif ([int]$character -le 32 -or [int]$character -gt 126) { [void]$result.Append(('\u{0:x4}' -f [int]$character)) }
        else { [void]$result.Append($character) }
    }
    return $result.ToString()
}

function Assert-HealthPalBackupKeys {
    param($Manifest, [hashtable]$Config)
    if ($Manifest.encryptionKeySha256 -ne (Get-HealthPalKeyFingerprint $Config['fatsecret.token-encryption.key']) -or
        $Manifest.signingKeySha256 -ne (Get-HealthPalKeyFingerprint $Config['fitness.app.secret'])) {
        throw 'BACKUP_KEYS_MISMATCH: supply the original installation encryption and signing keys.'
    }
}
