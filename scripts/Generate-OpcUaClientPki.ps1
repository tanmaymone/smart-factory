#Requires -Version 5.1
# Dev / plant commissioning: OPC UA client PKI tree for plant-edge-service (M4.3).
# Run from repo root: .\scripts\Generate-OpcUaClientPki.ps1
# Optional: -ServerCertPath <exported-server.der> to seed trusted/certs.

param(
    [string]$PkiDir = "",
    [string]$SiteId = "",
    [string]$ServerCertPath = "",
    [switch]$Force
)

$ErrorActionPreference = "Stop"
$RepoRoot = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path
Set-Location $RepoRoot

if ([string]::IsNullOrWhiteSpace($PkiDir)) {
    $PkiDir = Join-Path $RepoRoot "infra\opcua-pki"
} else {
    $PkiDir = (Resolve-Path -LiteralPath $PkiDir).Path
}

if ([string]::IsNullOrWhiteSpace($SiteId)) {
    $SiteId = if ($env:EDGE_SITE_ID) { $env:EDGE_SITE_ID } else { "INDORE" }
}

$GitOpenSsl = "C:\Program Files\Git\usr\ssl\openssl.cnf"
if (Test-Path $GitOpenSsl) {
    $env:OPENSSL_CONF = $GitOpenSsl
}

function Invoke-OpenSsl {
    param([string[]]$Args)
    & openssl @Args
    if ($LASTEXITCODE -ne 0) {
        throw "openssl failed: $($Args -join ' ')"
    }
}

$dirs = @(
    (Join-Path $PkiDir "own"),
    (Join-Path $PkiDir "trusted\certs"),
    (Join-Path $PkiDir "trusted\crl"),
    (Join-Path $PkiDir "issuer\certs"),
    (Join-Path $PkiDir "issuer\crl"),
    (Join-Path $PkiDir "rejected")
)
foreach ($d in $dirs) {
    New-Item -ItemType Directory -Force -Path $d | Out-Null
}

$OwnCertDer = Join-Path $PkiDir "own\cert.der"
$OwnKeyPem = Join-Path $PkiDir "own\private-key.pem"
$ApplicationUri = "urn:smart-factory:plant-edge:$SiteId"

if (-not $Force -and (Test-Path $OwnCertDer) -and (Test-Path $OwnKeyPem)) {
    Write-Host "Client key material already present under $PkiDir\own (use -Force to regenerate)."
} else {
    $Cn = "Smart Factory Plant Edge $SiteId"
    $KeyTmp = Join-Path $PkiDir "own\.private-key.tmp.pem"
    $Csr = Join-Path $PkiDir "own\.client.csr"
    $CrtPem = Join-Path $PkiDir "own\.cert.pem"
    $Ext = Join-Path $PkiDir "own\.client.ext"

    @(
        "basicConstraints = CA:FALSE",
        "keyUsage = critical, digitalSignature, nonRepudiation, keyEncipherment, dataEncipherment",
        "extendedKeyUsage = clientAuth",
        "subjectAltName = URI:$ApplicationUri"
    ) | Set-Content -Path $Ext -Encoding ascii

    Invoke-OpenSsl @(
        "req", "-x509", "-newkey", "rsa:2048",
        "-keyout", $KeyTmp, "-out", $CrtPem,
        "-days", "825", "-nodes",
        "-subj", "/CN=$Cn",
        "-addext", "subjectAltName=URI:$ApplicationUri",
        "-addext", "keyUsage=critical,digitalSignature,nonRepudiation,keyEncipherment,dataEncipherment",
        "-addext", "extendedKeyUsage=clientAuth"
    )

    Invoke-OpenSsl @("pkcs8", "-topk8", "-nocrypt", "-in", $KeyTmp, "-out", $OwnKeyPem)
    Invoke-OpenSsl @("x509", "-in", $CrtPem, "-outform", "DER", "-out", $OwnCertDer)

    Remove-Item -Force $KeyTmp, $Csr, $CrtPem, $Ext -ErrorAction SilentlyContinue
    Write-Host "Generated client certificate (URI SAN $ApplicationUri) at $OwnCertDer"
}

if (-not [string]::IsNullOrWhiteSpace($ServerCertPath)) {
  if (-not (Test-Path -LiteralPath $ServerCertPath)) {
    throw "ServerCertPath not found: $ServerCertPath"
  }
  $Dest = Join-Path $PkiDir "trusted\certs\server.der"
  Copy-Item -LiteralPath $ServerCertPath -Destination $Dest -Force
  Write-Host "Copied server certificate to $Dest"
}

Write-Host "PKI layout ready at $PkiDir"
Write-Host "Container mount: set OPC_UA_PKI_DIR=/pki and OPC_UA_PKI_HOST_DIR=$PkiDir in compose."
Write-Host "Trust the client cert on the OPC UA server; place server cert(s) under trusted\certs."