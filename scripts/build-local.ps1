[CmdletBinding()]
param([string]$Maven = 'mvn.cmd', [string]$Npm = 'npm.cmd', [string]$JavaHome)
Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
$previousJava = $env:JAVA_HOME
try {
    if ($JavaHome) { $env:JAVA_HOME = (Resolve-Path -LiteralPath $JavaHome).ProviderPath }
    Push-Location (Join-Path $projectRoot 'web')
    try {
        & $Npm ci --no-fund
        if ($LASTEXITCODE -ne 0) { throw 'Web dependencies failed to install.' }
        & $Npm run build
        if ($LASTEXITCODE -ne 0) { throw 'Web build failed.' }
    } finally { Pop-Location }
    if (!(Test-Path -LiteralPath (Join-Path $projectRoot 'web\dist\index.html'))) { throw 'Web entry point is missing.' }
    Push-Location $projectRoot
    try {
        # Default unit tests exclude the opt-in PostgreSQL/Testcontainers suites.
        & $Maven -B -ntp -Pweb clean package
        if ($LASTEXITCODE -ne 0) { throw 'Backend build or unit tests failed.' }
    } finally { Pop-Location }
    Write-Output ('Local package: ' + (Join-Path $projectRoot 'target\FitnessApp-0.0.1-SNAPSHOT.jar'))
} finally { $env:JAVA_HOME = $previousJava }
