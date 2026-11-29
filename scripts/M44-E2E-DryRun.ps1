# M4.4 manual E2E dry-run helpers (docker-compose.dev.yml). API assertions only; UI still verify in browser.
$ErrorActionPreference = "Stop"
$Base = "https://localhost"
$Cookie = Join-Path $env:TEMP "sf-m44-e2e-cookies.txt"
if (Test-Path $Cookie) { Remove-Item $Cookie -Force }

function Invoke-SfApi {
    param([string]$Method = "GET", [string]$Path, [string]$Body = $null)
    $args = @("-k", "-s", "-b", $Cookie, "-c", $Cookie, "-X", $Method, "$Base$Path", "-H", "Accept: application/json")
    if ($Body) { $args += @("-H", "Content-Type: application/json", "--data-binary", $Body) }
    $raw = & curl.exe @args
    try { return $raw | ConvertFrom-Json } catch { return $raw }
}

Write-Host "=== Login ===" -ForegroundColor Cyan
$login = Invoke-SfApi -Method POST -Path "/api/auth/login" -Body '{"actorId":"admin@factory.local","password":"admin-dev"}'
Write-Host "Logged in as $($login.actorId)"

Write-Host "`n=== Baseline edge health ===" -ForegroundColor Cyan
$edge = Invoke-SfApi -Path "/api/telemetry/edge-status?siteId=INDORE"
$edge | ConvertTo-Json -Compress
if ($edge.status -ne "ONLINE" -and $edge.status -ne "BACKOFF") {
    Write-Warning "Expected ONLINE/BACKOFF at baseline, got $($edge.status)"
}

Write-Host "`n=== Stop plant-edge >30s (staleness) ===" -ForegroundColor Cyan
docker stop smart-factory-plant-edge-1 | Out-Null
Start-Sleep -Seconds 35
$edgeOff = Invoke-SfApi -Path "/api/telemetry/edge-status?siteId=INDORE"
$edgeOff | ConvertTo-Json -Compress
$latest = Invoke-SfApi -Path "/api/telemetry/latest?siteId=INDORE&lineId=LINE-01&tagCode=REACTOR_TEMP_C"
if ($latest -is [array] -and $latest.Count -gt 0) {
    $row = $latest[0]
    Write-Host "Tag stale=$($row.stale) staleReason=$($row.staleReason) quality=$($row.quality) ageMs=$($row.ageMs)"
}
docker start smart-factory-plant-edge-1 | Out-Null
Write-Host "Waiting for plant-edge + ONLINE heartbeat..."
Start-Sleep -Seconds 25
$edgeBack = Invoke-SfApi -Path "/api/telemetry/edge-status?siteId=INDORE"
Write-Host "After recovery: status=$($edgeBack.status) stale=$($edgeBack.stale)"