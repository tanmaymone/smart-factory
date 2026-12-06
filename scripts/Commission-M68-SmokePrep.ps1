# Dev-only: approve COMMISSIONING on HOWRAH/MX-01 and start a batch for M6.8 UI smoke.
$ErrorActionPreference = "Stop"
$Base = "https://localhost"
$Tmp = $env:TEMP
$Cookie = Join-Path $Tmp "sf-m68-smoke-cookies.txt"
if (Test-Path $Cookie) { Remove-Item $Cookie -Force }

function Write-JsonFile([string]$name, [string]$content) {
    $p = Join-Path $Tmp $name
    [System.IO.File]::WriteAllText($p, $content, [System.Text.UTF8Encoding]::new($false))
    return $p
}

function Invoke-SfApi {
    param([string]$Method = "GET", [string]$Path, [string]$BodyFile = $null)
    $curlArgs = @("-k", "-s", "-w", "`n%{http_code}", "-b", $Cookie, "-c", $Cookie, "-X", $Method, "$Base$Path", "-H", "Accept: application/json")
    if ($BodyFile) {
        $curlArgs += @("-H", "Content-Type: application/json", "--data-binary", "@$BodyFile")
    }
    $raw = & curl.exe @curlArgs
    $lines = $raw -split "`n"
    $code = [int]$lines[-1]
    $bodyText = ($lines[0..($lines.Length - 2)] -join "`n")
    if ($code -ge 400) {
        throw "HTTP $code from $Path : $bodyText"
    }
    if ([string]::IsNullOrWhiteSpace($bodyText)) { return $null }
    try {
        return ($bodyText | ConvertFrom-Json)
    } catch {
        throw "Non-JSON response from $Path : $bodyText"
    }
}

Write-Host "=== Login admin (RECIPE_APPROVE) ===" -ForegroundColor Cyan
$loginFile = Write-JsonFile "sf-m68-login.json" '{"actorId":"admin@factory.local","password":"admin-dev"}'
$null = Invoke-SfApi -Method POST -Path "/api/auth/login" -BodyFile $loginFile

Write-Host "=== List recipes HOWRAH/MX-01 ===" -ForegroundColor Cyan
$list = @(Invoke-SfApi -Path "/api/recipes?siteId=HOWRAH&lineId=MX-01").Where({ $_ -ne $null })
$commissioning = $list | Where-Object { $_.code -eq "COMMISSIONING" } | Select-Object -First 1
if (-not $commissioning) { throw "COMMISSIONING recipe not found; run demo seed first." }

$approvedVersion = $commissioning.versions | Where-Object { $_.status -eq "APPROVED" } | Select-Object -First 1
if ($approvedVersion) {
    $versionId = $approvedVersion.id
    Write-Host "Using APPROVED version $versionId (v$($approvedVersion.versionNumber))"
} else {
    $draftVersion = $commissioning.versions | Where-Object { $_.status -eq "DRAFT" } | Select-Object -First 1
    if (-not $draftVersion) { throw "No DRAFT or APPROVED COMMISSIONING version." }
    Write-Host "Approving draft $($draftVersion.id) as second admin (avoid self-approval)" -ForegroundColor Cyan
    Remove-Item $Cookie -Force -ErrorAction SilentlyContinue
    $approverLogin = Write-JsonFile "sf-m68-approver-login.json" '{"actorId":"guard-b@factory.local","password":"guard-b-pass-1"}'
    $null = Invoke-SfApi -Method POST -Path "/api/auth/login" -BodyFile $approverLogin
    $enableB = Write-JsonFile "sf-m68-enable-guard-b.json" '{"actorId":"guard-b@factory.local","displayName":"Guard B","role":"ONBOARDING_ADMIN","enabled":true}'
    try {
        $null = Invoke-SfApi -Method POST -Path "/api/access/actors" -BodyFile $enableB
    } catch {
        Write-Warning "Could not re-enable guard-b (approve may still work if already enabled): $_"
    }
    $approved = Invoke-SfApi -Method POST -Path "/api/recipes/versions/$($draftVersion.id)/approve" -BodyFile (Write-JsonFile "sf-m68-approve-empty.json" "{}")
    Write-Host "Approved v$($approved.versionNumber)"
    $recheck = @(Invoke-SfApi -Path "/api/recipes?siteId=HOWRAH&lineId=MX-01")
    $commissioning2 = $recheck | Where-Object { $_.code -eq "COMMISSIONING" } | Select-Object -First 1
    $versionId = ($commissioning2.versions | Where-Object { $_.status -eq "APPROVED" } | Select-Object -First 1).id
    if (-not $versionId) { throw "No APPROVED COMMISSIONING version after approve." }
}

Write-Host "=== Login operator for batch ===" -ForegroundColor Cyan
Remove-Item $Cookie -Force -ErrorAction SilentlyContinue
$opLogin = Write-JsonFile "sf-m68-op-login.json" '{"actorId":"handoff-op@factory.local","password":"handoff-op-1"}'
$null = Invoke-SfApi -Method POST -Path "/api/auth/login" -BodyFile $opLogin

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
$batchFile = Write-JsonFile "sf-m68-batch.json" $batchBody
try {
    $batch = Invoke-SfApi -Method POST -Path "/api/batches" -BodyFile $batchFile
    Write-Host "Batch $($batch.batchCode) id=$($batch.id) status=$($batch.status)"
} catch {
    if ($_.Exception.Message -notmatch "ACTIVE_BATCH_ALREADY_EXISTS") { throw }
    Write-Warning "Line already has an active batch; listing existing runs."
    $existing = @(Invoke-SfApi -Path "/api/batches?siteId=HOWRAH&lineId=MX-01")
    $active = $existing | Where-Object { $_.status -in @("RUNNING", "PAUSED", "STARTING") } | Select-Object -First 1
    if ($active) {
        Write-Host "Active batch $($active.batchCode) id=$($active.id) status=$($active.status)"
    }
}
Write-Host "Open: $Base/batches?siteId=HOWRAH&lineId=MX-01"