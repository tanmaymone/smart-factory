# Dev-only: approve COMMISSIONING on HOWRAH/MX-01 and start a batch for M6.8 UI smoke.
$ErrorActionPreference = "Stop"
$Base = "https://localhost"
$Cookie = Join-Path $env:TEMP "sf-m68-smoke-cookies.txt"
if (Test-Path $Cookie) { Remove-Item $Cookie -Force }

function Invoke-SfApi {
    param([string]$Method = "GET", [string]$Path, [string]$Body = $null)
    $curlArgs = @("-k", "-s", "-b", $Cookie, "-c", $Cookie, "-X", $Method, "$Base$Path", "-H", "Accept: application/json")
    if ($Body) {
        $curlArgs += @("-H", "Content-Type: application/json", "--data-binary", $Body)
    }
    $raw = & curl.exe @curlArgs
    try {
        return ($raw | ConvertFrom-Json)
    } catch {
        throw "Non-JSON response from $Path : $raw"
    }
}

Write-Host "=== Login checker ===" -ForegroundColor Cyan
$null = Invoke-SfApi -Method POST -Path "/api/auth/login" -Body '{"actorId":"checker@factory.local","password":"admin-dev"}'

Write-Host "=== List recipes HOWRAH/MX-01 ===" -ForegroundColor Cyan
$list = @(Invoke-SfApi -Path "/api/recipes?siteId=HOWRAH&lineId=MX-01").Where({ $_ -ne $null })
$commissioning = $list | Where-Object { $_.code -eq "COMMISSIONING" } | Select-Object -First 1
if (-not $commissioning) { throw "COMMISSIONING recipe not found; run demo seed first." }
$versionId = $commissioning.versions | Where-Object { $_.status -eq "DRAFT" } | Select-Object -First 1 -ExpandProperty id
if (-not $versionId) {
    $versionId = $commissioning.versions[0].id
    Write-Host "No DRAFT; using $($commissioning.versions[0].status) version $versionId"
} else {
    Write-Host "Approving draft version $versionId"
    try {
        $approved = Invoke-SfApi -Method POST -Path "/api/recipes/versions/$versionId/approve"
        Write-Host "Approved v$($approved.versionNumber)"
    } catch {
        Write-Warning "Approve skipped or failed (may already be approved): $_"
    }
}

$recheck = @(Invoke-SfApi -Path "/api/recipes?siteId=HOWRAH&lineId=MX-01")
$commissioning2 = $recheck | Where-Object { $_.code -eq "COMMISSIONING" } | Select-Object -First 1
$versionId = ($commissioning2.versions | Where-Object { $_.status -eq "APPROVED" } | Select-Object -First 1).id
if (-not $versionId) { throw "No APPROVED COMMISSIONING version." }

Write-Host "=== Create & start batch ===" -ForegroundColor Cyan
$batchBody = @{
    siteId = "HOWRAH"
    lineId = "MX-01"
    recipeVersionId = $versionId
    batchCode = "M68-SMOKE-" + (Get-Date -Format "HHmmss")
    startImmediately = $true
    batchContext = @{}
    notes = "M6.8 browser smoke"
} | ConvertTo-Json -Compress
$batch = Invoke-SfApi -Method POST -Path "/api/batches" -Body $batchBody
Write-Host "Batch $($batch.batchCode) id=$($batch.id) status=$($batch.status)"
Write-Host "Open: $Base/batches?siteId=HOWRAH&lineId=MX-01"