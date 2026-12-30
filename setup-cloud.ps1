<#
  One-time setup for cloud builds. Run it yourself, on your PC:

    powershell -ExecutionPolicy Bypass -File .\setup-cloud.ps1

  It creates the permanent signing key (outside this folder), stores it in the
  GitHub repo's encrypted Actions secrets, replaces the project files in this
  folder with the latest from GitHub, and starts the first permanent release.
  Safe to run again if it stops partway.
#>
param([string]$Repo = 'crochet-longform')
Set-StrictMode -Version 2
$ErrorActionPreference = 'Stop'
$OutputEncoding = [Text.Encoding]::ASCII
Set-Location $PSScriptRoot

function Assert-Ok([string]$What) {
    if ($LASTEXITCODE -ne 0) { throw "$What failed (exit code $LASTEXITCODE)." }
}
function Get-Plain($Secure) { return (New-Object Net.NetworkCredential('', $Secure)).Password }

# ---- Tools ------------------------------------------------------------------
foreach ($c in 'git', 'gh') {
    if (-not (Get-Command $c -ErrorAction SilentlyContinue)) { throw "$c is not installed or not on PATH." }
}
$keytool = $null
$candidates = @()
if ($env:JAVA_HOME) { $candidates += (Join-Path $env:JAVA_HOME 'bin\keytool.exe') }
$candidates += @(Get-ChildItem 'C:\Program Files\Java' -Directory -Filter 'jdk*' -ErrorAction SilentlyContinue |
    ForEach-Object { Join-Path $_.FullName 'bin\keytool.exe' })
$candidates += 'C:\Program Files\Android\Android Studio\jbr\bin\keytool.exe'
foreach ($k in $candidates) { if (-not $keytool -and (Test-Path $k)) { $keytool = $k } }
if (-not $keytool) { throw 'keytool not found. Install a JDK or set JAVA_HOME.' }

$owner = gh api user --jq .login
Assert-Ok 'GitHub login check (try: gh auth login)'
$full = "$owner/$Repo"

Write-Host ''
Write-Host "This will add your signing key to the encrypted secrets of $full,"
Write-Host 'replace the project files in this folder with the latest from GitHub,'
Write-Host 'and publish a release signed with the permanent key.'
if ((Read-Host 'Continue? (y/n)') -ne 'y') { Write-Host 'Stopped. Nothing was changed.'; exit 0 }

gh auth setup-git
Assert-Ok 'gh auth setup-git'

# ---- Signing key ------------------------------------------------------------
$dir = Join-Path $HOME '.crochet-longform'
New-Item -ItemType Directory -Force -Path $dir | Out-Null
$ks = Join-Path $dir 'release.p12'
$pwFile = Join-Path $dir 'release.password'
if (-not (Test-Path $ks)) {
    Write-Host ''
    Write-Host 'Choose a signing password (12+ letters, digits or - _ . characters).'
    Write-Host 'Save it in your password manager. It cannot be recovered.'
    $p1 = Read-Host 'Password' -AsSecureString
    $p2 = Read-Host 'Again' -AsSecureString
    $plain = Get-Plain $p1
    if ($plain -cne (Get-Plain $p2)) { throw 'The passwords do not match. Run the script again.' }
    if ($plain -notmatch '^[A-Za-z0-9_.-]{12,}$') { throw 'Use 12 or more letters, digits or - _ . characters.' }
    # Saved encrypted, readable only by this Windows account.
    ConvertFrom-SecureString $p1 | Set-Content -Path $pwFile -Encoding ASCII
    $env:CROCHET_KEYGEN_PASS = $plain
    try {
        & $keytool -genkeypair -keystore $ks -storetype PKCS12 -storepass:env CROCHET_KEYGEN_PASS `
            -alias crochet -keyalg RSA -keysize 4096 -validity 10000 -dname 'CN=Crochet Longform'
        Assert-Ok 'keytool'
    } finally { Remove-Item Env:CROCHET_KEYGEN_PASS -ErrorAction SilentlyContinue }
} else {
    Write-Host "Using the existing key $ks"
    $plain = Get-Plain (ConvertTo-SecureString ([IO.File]::ReadAllText($pwFile).Trim()))
}

# ---- Secrets ----------------------------------------------------------------
[Convert]::ToBase64String([IO.File]::ReadAllBytes($ks)) | gh secret set CROCHET_KEYSTORE_BASE64 --repo $full
Assert-Ok 'Saving the key secret'
$plain | gh secret set CROCHET_KEYSTORE_PASSWORD --repo $full
Assert-Ok 'Saving the password secret'

# ---- Match this folder to GitHub --------------------------------------------
if (-not (Test-Path '.git')) {
    git init -q -b main; Assert-Ok 'git init'
    git remote add origin "https://github.com/$full.git"; Assert-Ok 'git remote add'
    git fetch -q origin main; Assert-Ok 'git fetch'
    git checkout -q -f -B main origin/main; Assert-Ok 'git checkout'
} else {
    git pull --ff-only origin main; Assert-Ok 'git pull'
}

gh workflow run release.yml --repo $full --ref main
Assert-Ok 'Starting the build'

Write-Host ''
Write-Host 'Done. The build takes a few minutes, then appears at:' -ForegroundColor Green
Write-Host "  https://github.com/$full/releases/latest"
Write-Host "Back up this file somewhere safe: $ks"
