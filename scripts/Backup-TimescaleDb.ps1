#Requires -Version 5.1
# Wrapper for scripts/backup-timescaledb.sh on Windows (Git Bash / WSL).
$ErrorActionPreference = "Stop"
$RepoRoot = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path
$bash = Get-Command bash -ErrorAction SilentlyContinue
if (-not $bash) {
    throw "bash not found; install Git for Windows or use WSL to run backup-timescaledb.sh"
}
& bash (Join-Path $RepoRoot "scripts/backup-timescaledb.sh") @args
if ($LASTEXITCODE -ne 0) { throw "backup failed with exit $LASTEXITCODE" }