# Dev-only post-deploy verification (https://localhost): access guard APIs, HOWRAH/MX-01 seed, handoff operator.
# Mutates local actor enablement temporarily; restores any ONBOARDING_ADMIN accounts disabled for the sole-admin test.
$ErrorActionPreference = "Stop"
$Base = "https://localhost"
$Tmp = $env:TEMP

$baseUri = [Uri]$Base
if ($baseUri.Host -notin @("localhost", "127.0.0.1")) {
    throw "Refusing to run against non-local host '$($baseUri.Host)'. Use https://localhost only."
}

function Write-JsonFile([string]$name, [string]$content) {
    $p = Join-Path $Tmp $name
    [System.IO.File]::WriteAllText($p, $content, [System.Text.UTF8Encoding]::new($false))
    return $p
}

function Invoke-Sf {
    param(
        [string]$Method = "GET",
        [string]$Path,
        [string]$BodyFile = $null,
        [string]$CookieFile
    )
    $curlArgs = @("-k", "-s", "-w", "`n%{http_code}", "-b", $CookieFile, "-c", $CookieFile, "-X", $Method, "$Base$Path", "-H", "Accept: application/json")
    if ($BodyFile) {
        $curlArgs += @("-H", "Content-Type: application/json", "--data-binary", "@$BodyFile")
    }
    $raw = & curl.exe @curlArgs
    $lines = $raw -split "`n"
    return @{ Code = [int]$lines[-1]; Body = ($lines[0..($lines.Length - 2)] -join "`n") }
}

$AdminCookie = Join-Path $Tmp "sf-verify-admin-cookie.txt"
if (Test-Path $AdminCookie) { Remove-Item $AdminCookie -Force }
$loginFile = Write-JsonFile "sf-verify-admin-login.json" '{"actorId":"admin@factory.local","password":"admin-dev"}'
$r = Invoke-Sf -Method POST -Path "/api/auth/login" -BodyFile $loginFile -CookieFile $AdminCookie
if ($r.Code -ne 200) { throw "Admin login failed $($r.Code) $($r.Body)" }

function Get-Actors([string]$CookieFile) {
    $r = Invoke-Sf -Method GET -Path "/api/access/actors" -CookieFile $CookieFile
    if ($r.Code -ne 200) { throw "list actors $($r.Code)" }
    return @($r.Body | ConvertFrom-Json)
}

function Upsert-Actor([string]$CookieFile, [hashtable]$Body) {
    $file = Write-JsonFile ("sf-verify-upsert-" + [Guid]::NewGuid().ToString("N") + ".json") ($Body | ConvertTo-Json -Compress)
    $resp = Invoke-Sf -Method POST -Path "/api/access/actors" -BodyFile $file -CookieFile $CookieFile
    if ($resp.Code -notin 200, 201) { throw "upsert $($Body.actorId) $($resp.Code) $($resp.Body)" }
}

$adminsDisabledForSoleTest = @()
try {
    Write-Host "=== Ensure single enabled ONBOARDING_ADMIN for LAST guard test ===" -ForegroundColor Cyan
    $actors = Get-Actors $AdminCookie
    foreach ($a in $actors) {
        if ($a.role -ne "ONBOARDING_ADMIN" -or -not $a.enabled) { continue }
        if ($a.actorId -eq "admin@factory.local") { continue }
        $adminsDisabledForSoleTest += [pscustomobject]@{
            actorId     = $a.actorId
            displayName = $a.displayName
        }
        Upsert-Actor $AdminCookie @{
            actorId     = $a.actorId
            displayName = $a.displayName
            role        = "ONBOARDING_ADMIN"
            enabled     = $false
        }
    }

    Write-Host "=== Guard: sole admin self-disable => LAST_ONBOARDING_ADMIN ===" -ForegroundColor Cyan
    $disableSelf = Write-JsonFile "sf-verify-disable-self.json" '{"actorId":"admin@factory.local","displayName":"Dev Admin","role":"ONBOARDING_ADMIN","enabled":false}'
    $r = Invoke-Sf -Method POST -Path "/api/access/actors" -BodyFile $disableSelf -CookieFile $AdminCookie
    if ($r.Code -ne 422) { throw "Expected 422 sole-admin disable, got $($r.Code) $($r.Body)" }
    $err = $r.Body | ConvertFrom-Json
    if ($err.code -ne "LAST_ONBOARDING_ADMIN") { throw "Expected LAST_ONBOARDING_ADMIN got $($err.code)" }

    Write-Host "=== Guard: create second admin ===" -ForegroundColor Cyan
    $secondAdmin = Write-JsonFile "sf-verify-adminb.json" '{"actorId":"guard-b@factory.local","displayName":"Guard B","role":"ONBOARDING_ADMIN","password":"guard-b-pass-1","enabled":true}'
    $r = Invoke-Sf -Method POST -Path "/api/access/actors" -BodyFile $secondAdmin -CookieFile $AdminCookie
    if ($r.Code -notin 200, 201) { throw "Create guard-b failed $($r.Code) $($r.Body)" }

    $Bcookie = Join-Path $Tmp "sf-verify-guard-b-cookie.txt"
    if (Test-Path $Bcookie) { Remove-Item $Bcookie -Force }
    $bLogin = Write-JsonFile "sf-verify-guard-b-login.json" '{"actorId":"guard-b@factory.local","password":"guard-b-pass-1"}'
    $r = Invoke-Sf -Method POST -Path "/api/auth/login" -BodyFile $bLogin -CookieFile $Bcookie
    if ($r.Code -ne 200) { throw "guard-b login failed $($r.Code)" }

    Write-Host "=== Guard: self-disable with 2 admins => SELF_LOCKOUT ===" -ForegroundColor Cyan
    $disableB = Write-JsonFile "sf-verify-disable-b.json" '{"actorId":"guard-b@factory.local","displayName":"Guard B","role":"ONBOARDING_ADMIN","enabled":false}'
    $r = Invoke-Sf -Method POST -Path "/api/access/actors" -BodyFile $disableB -CookieFile $Bcookie
    if ($r.Code -ne 422) { throw "Expected 422 self-lockout, got $($r.Code) $($r.Body)" }
    $err = $r.Body | ConvertFrom-Json
    if ($err.code -ne "SELF_LOCKOUT") { throw "Expected SELF_LOCKOUT got $($err.code)" }

    Write-Host "=== HOWRAH/MX-01 registry (idempotent) ===" -ForegroundColor Cyan
    $siteFile = Write-JsonFile "sf-verify-site.json" '{"siteCode":"HOWRAH","name":"Howrah Plant","timezone":"Asia/Kolkata","lifecycle":"ACTIVE"}'
    $r = Invoke-Sf -Method POST -Path "/api/registry/sites" -BodyFile $siteFile -CookieFile $AdminCookie
    if ($r.Code -notin 200, 201) { throw "site HOWRAH $($r.Code) $($r.Body)" }
    $lineFile = Write-JsonFile "sf-verify-line.json" '{"siteCode":"HOWRAH","lineCode":"MX-01","name":"Main Line","lifecycle":"ACTIVE"}'
    $r = Invoke-Sf -Method POST -Path "/api/registry/lines" -BodyFile $lineFile -CookieFile $AdminCookie
    if ($r.Code -notin 200, 201) { throw "line MX-01 $($r.Code) $($r.Body)" }

    $endpoint = "opc.tcp://host.docker.internal:53530/OPCUA/SimulationServer"
    $addr = "nsu=http://www.prosysopc.com/OPCUA/SimulationNodes/;i=1002"
    $tags = @(
        '{"siteId":"HOWRAH","lineId":"MX-01","tagCode":"REACTOR_TEMP_C","description":"Reactor temperature","protocol":"OPC_UA","endpointUrl":"' + $endpoint + '","externalAddress":"' + $addr + '","dataType":"FLOAT","unit":"°C","writable":false,"deadband":0.2,"warningLow":30,"warningHigh":70,"criticalLow":20,"criticalHigh":80,"lifecycle":"ACTIVE"}',
        '{"siteId":"HOWRAH","lineId":"MX-01","tagCode":"VALVE_101_POS","description":"Valve position","protocol":"OPC_UA","endpointUrl":"' + $endpoint + '","externalAddress":"nsu=http://www.prosysopc.com/OPCUA/SimulationNodes/;i=1007","dataType":"FLOAT","unit":"%","writable":true,"minValue":0,"maxValue":100,"deadband":0.5,"lifecycle":"ACTIVE"}',
        '{"siteId":"HOWRAH","lineId":"MX-01","tagCode":"REACTOR_TEMP_SP","description":"Reactor setpoint","protocol":"OPC_UA","endpointUrl":"' + $endpoint + '","externalAddress":"nsu=http://www.prosysopc.com/OPCUA/SimulationNodes/;i=1007","dataType":"FLOAT","unit":"°C","writable":true,"minValue":15,"maxValue":90,"deadband":0.1,"lifecycle":"ACTIVE"}'
    )
    $i = 0
    foreach ($tagJson in $tags) {
        $i++
        $tagFile = Write-JsonFile "sf-verify-tag-$i.json" $tagJson
        $r = Invoke-Sf -Method POST -Path "/api/registry/tags" -BodyFile $tagFile -CookieFile $AdminCookie
        if ($r.Code -eq 409 -and $r.Body -match "TAG_CODE_EXISTS") { continue }
        if ($r.Code -notin 200, 201) { throw "tag $i $($r.Code) $($r.Body)" }
    }

    Write-Host "=== Demo seed COMMISSIONING on HOWRAH/MX-01 ===" -ForegroundColor Cyan
    $seedFile = Write-JsonFile "sf-verify-demo-seed.json" '{"siteId":"HOWRAH","lineId":"MX-01"}'
    $r = Invoke-Sf -Method POST -Path "/api/recipes/demo/seed" -BodyFile $seedFile -CookieFile $AdminCookie
    if ($r.Code -notin 200, 201) { throw "demo seed $($r.Code) $($r.Body)" }
    Write-Host $r.Body

    $opFile = Write-JsonFile "sf-verify-ui-op.json" '{"actorId":"handoff-op@factory.local","displayName":"Handoff Operator","role":"OPERATOR","password":"handoff-op-1","enabled":true}'
    $r = Invoke-Sf -Method POST -Path "/api/access/actors" -BodyFile $opFile -CookieFile $AdminCookie
    if ($r.Code -notin 200, 201) { throw "handoff operator $($r.Code) $($r.Body)" }

    Write-Host "=== Access guard API checks PASSED ===" -ForegroundColor Green
} finally {
    if ($adminsDisabledForSoleTest.Count -gt 0) {
        Write-Host "=== Restore ONBOARDING_ADMIN accounts disabled for sole-admin test ===" -ForegroundColor Cyan
        foreach ($a in $adminsDisabledForSoleTest) {
            try {
                Upsert-Actor $AdminCookie @{
                    actorId     = $a.actorId
                    displayName = $a.displayName
                    role        = "ONBOARDING_ADMIN"
                    enabled     = $true
                }
                Write-Host "Re-enabled $($a.actorId)"
            } catch {
                Write-Warning "Could not re-enable $($a.actorId): $_"
            }
        }
    }
}