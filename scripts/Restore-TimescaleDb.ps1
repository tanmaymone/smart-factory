#Requires -Version 5.1
$ErrorActionPreference = "Stop"
$RepoRoot = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path
$bash = Get-Command bash -ErrorAction SilentlyContinue
if (-not $bash) {
    throw "bash not found; install Git for Windows or use WSL to run restore-timescaledb.sh"
}
& bash (Join-Path $RepoRoot "scripts/restore-timescaledb.sh") @args
if ($LASTEXITCODE -ne 0) { throw "restore failed with exit $LASTEXITCODE" }