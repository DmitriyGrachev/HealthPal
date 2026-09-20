[CmdletBinding(DefaultParameterSetName='New')]
param(
    [Parameter(Mandatory)][string]$DatabaseUrl,
    [Parameter(Mandatory)][string]$DatabaseUsername,
    [SecureString]$DatabasePassword,
    [Parameter(Mandatory,ParameterSetName='New')][switch]$NewDatabase,
    [Parameter(Mandatory,ParameterSetName='Existing')][switch]$ExistingDatabase,
    [SecureString]$OriginalEncryptionKey,
    [SecureString]$OriginalSigningKey,
    [string]$ConfigPath = (Join-Path $env:LOCALAPPDATA 'HealthPal\config\local.properties'),
    [string]$PostgresBin
)
. (Join-Path $PSScriptRoot 'local-common.ps1')
Assert-HealthPalExternalPath $ConfigPath
if (Test-Path -LiteralPath $ConfigPath) { throw 'CONFIG_EXISTS: preserve the existing keys; this command never overwrites a config.' }
if (!$DatabasePassword) { $DatabasePassword = Read-Host 'Database password' -AsSecureString }
$password = [Net.NetworkCredential]::new('', $DatabasePassword).Password
if ($password.Contains("`r") -or $password.Contains("`n") -or $password.Trim() -ne $password) { throw 'CONFIG_INVALID: use a database password without surrounding whitespace or newlines.' }
$config = @{ 'spring.datasource.url'=$DatabaseUrl; 'spring.datasource.username'=$DatabaseUsername; 'spring.datasource.password'=$password }
$target = Get-HealthPalTarget $config
[void](Assert-HealthPalDatabase -Target $target -PostgresBin $PostgresBin -Empty:$NewDatabase -NoOtherConnections)
function New-LocalKey {
    $bytes = New-Object byte[] 32
    $random = [Security.Cryptography.RandomNumberGenerator]::Create()
    try { $random.GetBytes($bytes); return [Convert]::ToBase64String($bytes) } finally { $random.Dispose() }
}
if ($ExistingDatabase) {
    if (!$OriginalEncryptionKey) { $OriginalEncryptionKey = Read-Host 'Original FatSecret encryption key (base64)' -AsSecureString }
    $encryption = [Net.NetworkCredential]::new('', $OriginalEncryptionKey).Password
    if (([Convert]::FromBase64String($encryption)).Length -notin @(16,24,32)) { throw 'ENCRYPTION_KEY_REQUIRED: supply the original AES key.' }
    if (!$OriginalSigningKey) { $OriginalSigningKey = Read-Host 'Original JWT signing key (base64)' -AsSecureString }
    $signing = [Net.NetworkCredential]::new('', $OriginalSigningKey).Password
    if (([Convert]::FromBase64String($signing)).Length -lt 32) { throw 'SIGNING_KEY_REQUIRED: supply the original signing key.' }
} else { $encryption = New-LocalKey; $signing = New-LocalKey }
$config['fitness.app.secret'] = $signing
$config['fatsecret.token-encryption.key'] = $encryption
$config['fitness.app.jwt-expiration'] = 'PT24H'
$directory = [IO.Path]::GetFullPath((Split-Path -Parent $ConfigPath))
New-Item -ItemType Directory -Path $directory -Force | Out-Null
Protect-HealthPalPath $directory
$lines = @('# HealthPal local configuration. Keep this file and its keys private.')
foreach ($key in ($config.Keys | Sort-Object)) {
    if ([string]$config[$key] -match '[\r\n]') { throw 'CONFIG_INVALID: multiline values are not supported.' }
    $lines += $key + '=' + (ConvertTo-HealthPalProperty ([string]$config[$key]))
}
[IO.File]::WriteAllLines([IO.Path]::GetFullPath($ConfigPath), $lines, [Text.UTF8Encoding]::new($false))
Protect-HealthPalPath $ConfigPath
Write-Output ('Configuration created: ' + [IO.Path]::GetFullPath($ConfigPath))
