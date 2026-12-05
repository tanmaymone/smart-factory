<#
.SYNOPSIS
  Automates Mosquitto edge ACL/passwd and central registry commissioning (cold-start APIs).

.DESCRIPTION
  Mirrors the API sequence in ColdStartDryRunIT (SF-M36): site/line, equipment template batch,
  optional ACTIVE lifecycle, edge config credential, and manifest verification.
  Does not start Java processes, run OPC UA probe, or disable APP_ONBOARDING_PROBE_ENABLED.

.PARAMETER SiteId
  Registry siteCode and EDGE_SITE_ID (e.g. SITE-COLD).

.PARAMETER LineId
  Registry lineCode (e.g. REACTOR-01).

.EXAMPLE
  .\scripts\Commission-Plant.ps1 -SiteId SITE-COLD -LineId REACTOR-01

.EXAMPLE
  .\scripts\Commission-Plant.ps1 -SiteId NASHIK -LineId LINE-01 -TemplateKey utilities `
    -OpcEndpointUrl "opc.tcp://localhost:53530/OPCUA/SimulationServer" -NoActivate

.EXAMPLE
  .\scripts\Commission-Plant.ps1 -SiteId SITE-COLD -LineId REACTOR-01 -SkipMqttProvision `
    -SkipRegistryCreate
#>
[CmdletBinding()]
param(
    [Parameter(Mandatory)]
    [string] $SiteId,
    [Parameter(Mandatory)]
    [string] $LineId,
    [string] $RepoRoot = $(if ($PSScriptRoot) {
            (Resolve-Path (Join-Path $PSScriptRoot "..")).Path
        } else {
            (Resolve-Path (Join-Path (Split-Path -Parent $MyInvocation.MyCommand.Path) "..")).Path
        }),
    [string] $BackendOrigin = "http://localhost:8080",
    [string] $CaCertPath,
    [string] $SiteName,
    [string] $LineName,
    [string] $Timezone = "Asia/Kolkata",
    [ValidateSet("reactor", "utilities", "vessel")]
    [string] $TemplateKey = "reactor",
    [string] $OpcEndpointUrl = "opc.tcp://localhost:53530/OPCUA/SimulationServer",
    [string] $AdminActorId,
    [string] $AdminPassword,
    [string] $CredentialLabel = "commissioning-script",
    [string] $MqttEdgePassword,
    [switch] $SkipMqttProvision,
    [switch] $SkipRegistryCreate,
    [switch] $SkipTags,
    [switch] $NoActivate,
    [switch] $RestartMosquitto
)

$ErrorActionPreference = "Stop"

if ([string]::IsNullOrWhiteSpace($CaCertPath) -and $BackendOrigin -match '^https://') {
    $defaultCa = Join-Path $RepoRoot "infra\certs\ca.crt"
    if (Test-Path -LiteralPath $defaultCa) {
        $CaCertPath = $defaultCa
    }
}
$script:CommissionCaCertPath = $CaCertPath

if ([string]::IsNullOrWhiteSpace($SiteName)) {
    $SiteName = "$SiteId Plant"
}
if ([string]::IsNullOrWhiteSpace($LineName)) {
    $LineName = "$LineId Line"
}
if ([string]::IsNullOrWhiteSpace($AdminActorId)) {
    $AdminActorId = $env:APP_ADMIN_USERNAME
    if ([string]::IsNullOrWhiteSpace($AdminActorId)) { $AdminActorId = "admin@factory.local" }
}
if ([string]::IsNullOrWhiteSpace($AdminPassword)) {
    $AdminPassword = $env:APP_ADMIN_PASSWORD
    if ([string]::IsNullOrWhiteSpace($AdminPassword)) { $AdminPassword = "admin-dev" }
}

$siteId = $SiteId.Trim()
$lineId = $LineId.Trim()
$mqttUser = "edge-$siteId"
if ([string]::IsNullOrWhiteSpace($MqttEdgePassword)) {
    $MqttEdgePassword = "edge-$($siteId.ToLowerInvariant())-dev"
}

function Write-Step([string] $Message) {
    Write-Host ("==> {0}" -f $Message) -ForegroundColor Cyan
}

function Invoke-Curl {
    param(
        [Parameter(Mandatory)] [string] $Method,
        [Parameter(Mandatory)] [string] $Url,
        [string] $CookieJar,
        [string] $BodyPath,
        [string] $ContentType = "application/json",
        [string] $Bearer,
        [switch] $WriteBodyOut,
        [string] $OutFile
    )
    $curlArgs = @("-sS", "-w", "`n%{http_code}", "-X", $Method, $Url)
    if ($script:CommissionCaCertPath) {
        $curlArgs += @("--cacert", $script:CommissionCaCertPath, "--ssl-no-revoke")
    }
    if ($CookieJar) {
        $curlArgs += @("-b", $CookieJar, "-c", $CookieJar)
    }
    if ($Bearer) {
        $curlArgs += @("-H", "Authorization: Bearer $Bearer")
    }
    if ($ContentType) {
        $curlArgs += @("-H", "Content-Type: $ContentType")
    }
    if ($BodyPath) {
        $curlArgs += @("--data-binary", "@$BodyPath")
    }
    if ($OutFile) {
        $curlArgs += @("-o", $OutFile)
    }
    $raw = & curl.exe @curlArgs
    if ($LASTEXITCODE -ne 0) {
        throw "curl.exe failed ($LASTEXITCODE) for $Method $Url"
    }
  $lines = $raw -split "`n"
    $statusLine = $lines[-1].Trim()
    $body = ($lines[0..($lines.Length - 2)] -join "`n").TrimEnd()
    if (-not ($statusLine -match '^\d{3}$')) {
        throw "Unexpected curl output for $Method $Url"
    }
    $code = [int]$statusLine
    if ($code -ge 400) {
        throw "HTTP $code for $Method $Url`n$body"
    }
    if ($WriteBodyOut) {
        return $body
    }
    if ([string]::IsNullOrWhiteSpace($body)) {
        return $null
    }
    return $body | ConvertFrom-Json
}

function Ensure-MqttEdgeAcl {
    param([string] $AclPath, [string] $User, [string] $Site)
    $aclText = Get-Content -Raw -Path $AclPath
    if ($aclText -match "(?m)^user\s+$([regex]::Escape($User))\s*$") {
        Write-Host "Mosquitto ACL already defines user $User"
        return $false
    }
    $block = @"

user $User
topic write site/$Site/line/+/telemetry
topic write site/$Site/line/+/commands/acks
topic write site/$Site/edge/status
topic read site/$Site/line/+/commands
"@
    $utf8NoBom = [System.Text.UTF8Encoding]::new($false)
    [System.IO.File]::AppendAllText($AclPath, $block, $utf8NoBom)
    Write-Host "Appended ACL block for $User"
    return $true
}

function Set-MqttEdgePassword {
    param([string] $PasswdPath, [string] $User, [string] $Password)
    $resolved = (Resolve-Path $PasswdPath).Path
    docker run --rm `
        -v "${resolved}:/mosquitto/config/passwd" `
        eclipse-mosquitto:2 `
        mosquitto_passwd -b /mosquitto/config/passwd $User $Password | Out-Null
    if ($LASTEXITCODE -ne 0) {
        throw "mosquitto_passwd failed for $User"
    }
    Write-Host "Updated Mosquitto password for $User"
}

function Save-JsonBody([hashtable] $Object) {
    $path = [System.IO.Path]::GetTempFileName()
    $json = $Object | ConvertTo-Json -Compress
    [System.IO.File]::WriteAllText($path, $json, [System.Text.UTF8Encoding]::new($false))
    return $path
}

function Save-TextBody([string] $Text) {
    $path = [System.IO.Path]::GetTempFileName()
    [System.IO.File]::WriteAllText($path, $Text, [System.Text.UTF8Encoding]::new($false))
    return $path
}

function Build-TagPutBody($Tag) {
    @{
        siteId           = $Tag.siteId
        lineId           = $Tag.lineId
        tagCode          = $Tag.tagCode
        description      = $Tag.description
        protocol         = [string]$Tag.protocol
        endpointUrl      = $Tag.endpointUrl
        externalAddress  = $Tag.externalAddress
        dataType         = [string]$Tag.dataType
        unit             = $Tag.unit
        writable         = [bool]$Tag.writable
        minValue         = $Tag.minValue
        maxValue         = $Tag.maxValue
        deadband         = [double]$Tag.deadband
        warningLow       = $Tag.warningLow
        warningHigh      = $Tag.warningHigh
        criticalLow      = $Tag.criticalLow
        criticalHigh     = $Tag.criticalHigh
        interlockRuleKey = $Tag.interlockRuleKey
        lifecycle        = "ACTIVE"
    }
}

if (-not $SkipMqttProvision) {
    Write-Step "Mosquitto edge user $mqttUser"
    $aclPath = Join-Path $RepoRoot "infra\mosquitto\acl"
    $passwdPath = Join-Path $RepoRoot "infra\mosquitto\passwd"
    if (-not (Test-Path $aclPath)) { throw "Missing $aclPath — run .\scripts\Generate-DevTls.ps1 first." }
    if (-not (Test-Path $passwdPath)) { throw "Missing $passwdPath — run .\scripts\Generate-DevTls.ps1 first." }
    $aclChanged = Ensure-MqttEdgeAcl -AclPath $aclPath -User $mqttUser -Site $siteId
    Set-MqttEdgePassword -PasswdPath $passwdPath -User $mqttUser -Password $MqttEdgePassword
    if ($aclChanged -or $RestartMosquitto) {
        Push-Location $RepoRoot
        try {
            docker compose restart mosquitto | Out-Null
            Write-Host "Restarted smart-factory-mosquitto"
        } finally {
            Pop-Location
        }
    }
}

$cookieJar = Join-Path ([System.IO.Path]::GetTempPath()) ("sf-commission-{0}.cookies" -f [guid]::NewGuid().ToString("n"))
try {
    Write-Step "Admin login ($AdminActorId)"
    $loginPath = Save-JsonBody @{ actorId = $AdminActorId; password = $AdminPassword }
  try {
        Invoke-Curl -Method POST -Url "$BackendOrigin/api/auth/login" -CookieJar $cookieJar -BodyPath $loginPath | Out-Null
    } finally {
        Remove-Item -Force $loginPath -ErrorAction SilentlyContinue
    }

    if (-not $SkipRegistryCreate) {
        Write-Step "Register site $siteId and line $lineId (DRAFT)"
        $sitePath = Save-JsonBody @{
            siteCode = $siteId; name = $SiteName; timezone = $Timezone; lifecycle = "DRAFT"
        }
        $linePath = Save-JsonBody @{
            siteCode = $siteId; lineCode = $lineId; name = $LineName; lifecycle = "DRAFT"
        }
        try {
            Invoke-Curl -Method POST -Url "$BackendOrigin/api/registry/sites" -CookieJar $cookieJar -BodyPath $sitePath | Out-Null
            Invoke-Curl -Method POST -Url "$BackendOrigin/api/registry/lines" -CookieJar $cookieJar -BodyPath $linePath | Out-Null
        } finally {
            Remove-Item -Force $sitePath, $linePath -ErrorAction SilentlyContinue
        }
    }

    if (-not $SkipTags) {
        Write-Step "Load template '$TemplateKey' and batch-save tags"
        $templateUrl = "$BackendOrigin/api/onboarding/templates/$TemplateKey" +
            "?format=csv&siteId=$([uri]::EscapeDataString($siteId))" +
            "&lineId=$([uri]::EscapeDataString($lineId))" +
            "&endpointUrl=$([uri]::EscapeDataString($OpcEndpointUrl))" +
            "&download=false"
        $csv = Invoke-Curl -Method GET -Url $templateUrl -CookieJar $cookieJar -ContentType $null -WriteBodyOut
        $csvPath = Save-TextBody $csv
        try {
            $batch = Invoke-Curl -Method POST -Url "$BackendOrigin/api/registry/tags/batch" `
                -CookieJar $cookieJar -BodyPath $csvPath -ContentType "text/csv"
            Write-Host ("Batch: created={0} failed={1}" -f $batch.created, $batch.failed)
            if ($batch.failed -gt 0) {
                throw "Tag batch reported failures — resolve duplicates or use -SkipTags for re-runs."
            }
        } finally {
            Remove-Item -Force $csvPath -ErrorAction SilentlyContinue
        }
    }

    if (-not $NoActivate) {
        Write-Step "Activate site, line, and tags"
        $sitePut = Save-JsonBody @{ name = $SiteName; timezone = $Timezone; lifecycle = "ACTIVE" }
        $linePut = Save-JsonBody @{ name = $LineName; lifecycle = "ACTIVE" }
        try {
            Invoke-Curl -Method PUT -Url "$BackendOrigin/api/registry/sites/$siteId" -CookieJar $cookieJar -BodyPath $sitePut | Out-Null
            Invoke-Curl -Method PUT -Url "$BackendOrigin/api/registry/lines/$siteId/$lineId" -CookieJar $cookieJar -BodyPath $linePut | Out-Null
        } finally {
            Remove-Item -Force $sitePut, $linePut -ErrorAction SilentlyContinue
        }
        $tags = Invoke-Curl -Method GET -Url "$BackendOrigin/api/registry/tags?siteId=$([uri]::EscapeDataString($siteId))&lineId=$([uri]::EscapeDataString($lineId))" `
            -CookieJar $cookieJar -ContentType $null
        foreach ($tag in $tags) {
            if ([string]$tag.lifecycle -eq "ACTIVE") { continue }
            $putPath = Save-JsonBody (Build-TagPutBody $tag)
            try {
                Invoke-Curl -Method PUT -Url "$BackendOrigin/api/registry/tags/$($tag.id)" -CookieJar $cookieJar -BodyPath $putPath | Out-Null
            } finally {
                Remove-Item -Force $putPath -ErrorAction SilentlyContinue
            }
        }
    }

    Write-Step "Mint edge config credential"
    $credPath = Save-JsonBody @{ siteId = $siteId; label = $CredentialLabel }
    try {
        $cred = Invoke-Curl -Method POST -Url "$BackendOrigin/api/access/edge-credentials" -CookieJar $cookieJar -BodyPath $credPath
    } finally {
        Remove-Item -Force $credPath -ErrorAction SilentlyContinue
    }
    $edgeToken = [string]$cred.token

    Write-Step "Verify edge manifest"
    $manifest = Invoke-Curl -Method GET -Url "$BackendOrigin/api/edge/$siteId/config" -Bearer $edgeToken -ContentType $null
    $tagCount = 0
    if ($manifest.lines) {
        foreach ($line in $manifest.lines) {
            if ($line.lineId -eq $lineId -and $line.tags) {
                $tagCount = @($line.tags).Count
            }
        }
    }
    Write-Host ("Manifest siteId={0} tags on {1}={2}" -f $manifest.siteId, $lineId, $tagCount)

    $caCert = Join-Path $RepoRoot "infra\certs\ca.crt"
    $snapDir = Join-Path $RepoRoot "plant-edge-service\data\$($siteId.ToLowerInvariant())"
    Write-Host ""
    Write-Host "Edge plant PC — set on host, then restart plant-edge-service:" -ForegroundColor Green
    Write-Host @"
  `$env:EDGE_SITE_ID = "$siteId"
  `$env:EDGE_CONFIG_TOKEN = "$edgeToken"
  `$env:CENTRAL_BASE_URL = "$BackendOrigin"
  `$env:MQTT_BROKER_URL = "ssl://localhost:8883"
  `$env:MQTT_CA_CERT_PATH = "$caCert"
  `$env:MQTT_USERNAME = "$mqttUser"
  `$env:MQTT_PASSWORD = "$MqttEdgePassword"
  `$env:EDGE_MQTT_CLIENT_ID = "plant-edge-$($siteId.ToLowerInvariant())"
  `$env:EDGE_CONFIG_SNAPSHOT_PATH = "$snapDir\edge-config.json"
  `$env:EDGE_BUFFER_PATH = "$snapDir\edge-outbound.db"
  `$env:APP_ONBOARDING_PROBE_ENABLED = "true"   # false after OPC commissioning / cutover
"@ -ForegroundColor Gray
    Write-Host ""
    $uiOrigin = if ($BackendOrigin -match ':8080$') {
        $BackendOrigin -replace ':8080$', ':3000'
    } elseif ($BackendOrigin -match '^https://') {
        $BackendOrigin
    } else {
        "http://localhost:3000"
    }
    Write-Host "UI: ${uiOrigin}/onboarding  or  ${uiOrigin}/?siteId=$siteId&lineId=$lineId"
    Write-Warning "EDGE_CONFIG_TOKEN is shown once — store it securely before closing this window."
} finally {
    Remove-Item -Force $cookieJar -ErrorAction SilentlyContinue
}