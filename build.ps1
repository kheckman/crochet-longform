<#
  Crochet Longform build script (no Gradle).
  Works in Windows PowerShell 5.1 and PowerShell 7 (Windows or Linux).

  .\build.ps1 doctor              Check the toolchain
  .\build.ps1 clean               Delete build output
  .\build.ps1 test                Run the plain-JVM tests
  .\build.ps1 debug               Build a debug APK
  .\build.ps1 release [-NoBump]   Test, bump versionCode, build and sign the APK and the Google Play bundle
  .\build.ps1 web                 Build the website into build/web/site (needs Node.js)
  .\build.ps1 install [-Release] [-Serial X]   Install over USB with adb
#>
param(
    [Parameter(Position = 0)]
    [ValidateSet('doctor', 'clean', 'test', 'debug', 'release', 'install', 'web')]
    [string]$Command = 'doctor',
    [switch]$NoBump,
    [switch]$Release,
    [string]$Serial
)
Set-StrictMode -Version 2
$ErrorActionPreference = 'Stop'

# ---- Settings ---------------------------------------------------------------
$AppId      = 'com.kheckman.crochetlongform'
# The id on Google Play. It can never change once the app is published there.
$StoreAppId = 'com.heckinlabs.crochetlongform'
$MinSdk     = 26
$TargetSdk  = 36
$JavaLevel  = 11
$KeyAlias   = 'crochet'
$SigningDir = Join-Path $HOME '.crochet-longform'

$Root    = $PSScriptRoot
$Build   = Join-Path $Root 'build'
$Dist    = Join-Path $Root 'dist'
$OnWin   = [IO.Path]::DirectorySeparatorChar -eq '\'
$Exe     = ''
if ($OnWin) { $Exe = '.exe' }

# ---- Helpers ----------------------------------------------------------------
function Join-Parts([string]$Base) {
    foreach ($p in $args) { $Base = Join-Path $Base $p }
    return $Base
}
function Say([string]$Text) { Write-Host "==> $Text" -ForegroundColor Cyan }

function Invoke-Tool([string]$File, [string[]]$Arguments) {
    & $File @Arguments | Out-Host
    if ($LASTEXITCODE -ne 0) {
        throw "$([IO.Path]::GetFileName($File)) failed with exit code $LASTEXITCODE"
    }
}
function New-Dir([string]$Path) {
    New-Item -ItemType Directory -Force -Path $Path | Out-Null
    return $Path
}
function Reset-Dir([string]$Path) {
    if (Test-Path -LiteralPath $Path) { Remove-Item -LiteralPath $Path -Recurse -Force }
    return (New-Dir $Path)
}
function Write-Text([string]$Path, [string]$Text) {
    # UTF-8 without BOM on every PowerShell version.
    [IO.File]::WriteAllText($Path, $Text, (New-Object Text.UTF8Encoding($false)))
}

# ---- Toolchain discovery ----------------------------------------------------
function Find-Jdk {
    $homes = @()
    if ($env:JAVA_HOME) { $homes += $env:JAVA_HOME }
    $onPath = Get-Command javac -CommandType Application -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($OnWin) {
        foreach ($base in 'C:\Program Files\Java', 'C:\Program Files\Eclipse Adoptium', 'C:\Program Files\Microsoft') {
            if (Test-Path $base) {
                $homes += @(Get-ChildItem $base -Directory -Filter 'jdk*' | Sort-Object Name -Descending | ForEach-Object { $_.FullName })
            }
        }
        $homes += 'C:\Program Files\Android\Android Studio\jbr'
    }
    foreach ($h in $homes) {
        if (Test-Path -LiteralPath (Join-Parts $h 'bin' "javac$Exe")) { return (Join-Path $h 'bin') }
    }
    if ($onPath) { return (Split-Path $onPath.Source) }
    return $null
}

function Find-Sdk {
    $places = @($env:ANDROID_HOME, $env:ANDROID_SDK_ROOT)
    if ($env:LOCALAPPDATA) { $places += (Join-Parts $env:LOCALAPPDATA 'Android' 'Sdk') }
    $places += (Join-Parts $HOME 'Android' 'Sdk')
    if ($OnWin) { $places += 'C:\Program Files (x86)\Android\android-sdk' }
    foreach ($p in $places) {
        if ($p -and (Test-Path -LiteralPath (Join-Path $p 'build-tools'))) { return $p }
    }
    return $null
}

function Get-Toolchain {
    $t = @{ Jdk = Find-Jdk; Sdk = Find-Sdk; BuildTools = $null; AndroidJar = $null; Api = $null; Adb = $null }
    if ($t.Sdk) {
        # Newest stable build-tools; preview folders such as 36.0.0-rc1 are skipped.
        $bt = Get-ChildItem (Join-Path $t.Sdk 'build-tools') -Directory |
            Where-Object { $_.Name -match '^\d+\.\d+\.\d+$' } |
            Sort-Object { [version]$_.Name } -Descending | Select-Object -First 1
        if ($bt) { $t.BuildTools = $bt.FullName }

        $platforms = Join-Path $t.Sdk 'platforms'
        if (Test-Path -LiteralPath $platforms) {
            $pf = Get-ChildItem $platforms -Directory |
                Where-Object { $_.Name -match '^android-\d+(\.\d+)?$' -and (Test-Path (Join-Path $_.FullName 'android.jar')) } |
                Sort-Object { $v = $_.Name.Substring(8); if ($v -notmatch '\.') { $v += '.0' }; [version]$v } -Descending |
                Select-Object -First 1
            if ($pf) {
                $t.AndroidJar = Join-Path $pf.FullName 'android.jar'
                $t.Api = [int]([regex]::Match($pf.Name, '\d+').Value)
            }
        }
        $adb = Join-Parts $t.Sdk 'platform-tools' "adb$Exe"
        if (Test-Path -LiteralPath $adb) { $t.Adb = $adb }
    }
    if (-not $t.Adb) {
        $cmd = Get-Command adb -CommandType Application -ErrorAction SilentlyContinue | Select-Object -First 1
        if ($cmd) { $t.Adb = $cmd.Source }
    }
    return $t
}

function Assert-Jdk($T) {
    if (-not $T.Jdk) { throw 'No JDK found. Install JDK 17 or newer, or set JAVA_HOME.' }
}
function Assert-Sdk($T) {
    Assert-Jdk $T
    if (-not $T.BuildTools) { throw 'Android build-tools not found. Run: .\build.ps1 doctor' }
    if (-not $T.AndroidJar -or $T.Api -lt $TargetSdk) { throw "Android platform $TargetSdk or newer not found. Run: .\build.ps1 doctor" }
}
function Get-Jdk-Tool($T, [string]$Name) { return (Join-Path $T.Jdk "$Name$Exe") }
function Get-Sdk-Tool($T, [string]$Name) { return (Join-Path $T.BuildTools "$Name$Exe") }

# ---- Version ----------------------------------------------------------------
function Get-AppVersion {
    $text = [IO.File]::ReadAllText((Join-Path $Root 'version.properties'))
    $base = [regex]::Match($text, '(?m)^versionBase=(\d+\.\d+)\s*$')
    $code = [regex]::Match($text, '(?m)^versionCode=(\d+)\s*$')
    if (-not $base.Success -or -not $code.Success) { throw 'version.properties is malformed.' }
    $c = [int]$code.Groups[1].Value
    return @{ Base = $base.Groups[1].Value; Code = $c; Name = "$($base.Groups[1].Value).$c" }
}
function Set-VersionCode([int]$Code) {
    $file = Join-Path $Root 'version.properties'
    $text = [IO.File]::ReadAllText($file)
    Write-Text $file ([regex]::Replace($text, '(?m)^versionCode=\d+', "versionCode=$Code"))
}

# ---- Java -------------------------------------------------------------------
function Invoke-Javac($T, [string[]]$SourceDirs, [string]$OutDir, [string[]]$ClassPath) {
    $files = @(Get-ChildItem $SourceDirs -Recurse -Filter '*.java' -File | ForEach-Object { '"' + $_.FullName.Replace('\', '/') + '"' })
    if ($files.Count -eq 0) { throw "No Java sources in $SourceDirs" }
    $list = "$OutDir.sources.txt"
    Write-Text $list ($files -join "`n")
    $a = @('-encoding', 'UTF-8', '--release', "$JavaLevel", '-Xlint:all', '-Xlint:-options', '-d', $OutDir)
    if ($ClassPath) { $a += @('-classpath', ($ClassPath -join [IO.Path]::PathSeparator)) }
    $a += "@$list"
    Invoke-Tool (Get-Jdk-Tool $T 'javac') $a
}

function Invoke-Tests($T) {
    Assert-Jdk $T
    Say 'Testing core (plain JVM)'
    $main = Reset-Dir (Join-Parts $Build 'test' 'main')
    $test = Reset-Dir (Join-Parts $Build 'test' 'test')
    # No android.jar here, so any android.* import in core fails to compile.
    Invoke-Javac $T @((Join-Parts $Root 'core' 'src' 'main' 'java')) $main $null
    Invoke-Javac $T @((Join-Parts $Root 'core' 'src' 'test' 'java')) $test @($main)
    $cp = @($main, $test) -join [IO.Path]::PathSeparator
    Invoke-Tool (Get-Jdk-Tool $T 'java') @('-ea', "-Dgolden.dir=$(Join-Parts $Root 'core' 'src' 'test' 'golden')", '-cp', $cp, "$AppId.core.TestMain", $test)
}

# ---- APK --------------------------------------------------------------------
function Get-DebugSigning($T) {
    $ks = Join-Path (New-Dir $SigningDir) 'debug.p12'
    if (-not (Test-Path -LiteralPath $ks)) {
        Say 'Creating debug key'
        Invoke-Tool (Get-Jdk-Tool $T 'keytool') @('-genkeypair', '-keystore', $ks, '-storetype', 'PKCS12',
            '-storepass', 'android', '-alias', $KeyAlias, '-keyalg', 'RSA', '-keysize', '2048',
            '-validity', '10000', '-dname', 'CN=Crochet Debug')
    }
    return @{ Keystore = $ks; Password = 'android' }
}

function Get-ReleaseSigning {
    # Cloud builds set both variables. On a PC they come from setup-cloud.ps1.
    if ($env:CROCHET_KEYSTORE -and $env:CROCHET_KEYSTORE_PASSWORD) {
        return @{ Keystore = $env:CROCHET_KEYSTORE; Password = $env:CROCHET_KEYSTORE_PASSWORD.Trim() }
    }
    $ks = Join-Path $SigningDir 'release.p12'
    $pw = Join-Path $SigningDir 'release.password'
    if (-not (Test-Path -LiteralPath $ks) -or -not (Test-Path -LiteralPath $pw)) {
        throw 'No release key found. Run .\setup-cloud.ps1 once to create it.'
    }
    $secure = ConvertTo-SecureString ([IO.File]::ReadAllText($pw).Trim())
    $plain = (New-Object Net.NetworkCredential('', $secure)).Password
    return @{ Keystore = $ks; Password = $plain }
}

# Compiles everything for one variant: debug, release (updates itself) or store (updated by Google Play).
# Returns the linked, unsigned package. The store variant's resources are in the format a bundle needs.
function New-Package($T, [string]$Variant, $Version) {
    Assert-Sdk $T
    $isDebug = $Variant -eq 'debug'
    $isStore = $Variant -eq 'store'
    $flavour = 'direct'
    $id      = $AppId
    if ($isDebug) { $id = "$AppId.debug" }
    if ($isStore) { $flavour = 'store'; $id = $StoreAppId }
    $app     = Join-Parts $Root 'app' 'src'
    $work    = Reset-Dir (Join-Path $Build $Variant)
    $gen     = New-Dir (Join-Path $work 'gen')
    $classes = New-Dir (Join-Path $work 'classes')
    $dex     = New-Dir (Join-Path $work 'dex')
    $aapt2   = Get-Sdk-Tool $T 'aapt2'

    Say "Resources ($Variant $($Version.Name), API $($T.Api), build-tools $(Split-Path $T.BuildTools -Leaf))"
    $manifest = Join-Path $work 'AndroidManifest.xml'
    $xml = [IO.File]::ReadAllText((Join-Parts $app 'main' 'AndroidManifest.xml')).Replace('@APP_ID@', $id)
    if ($isStore) { $xml = [regex]::Replace($xml, '(?s)[ \t]*<!-- direct only.*?<!-- end direct only -->\r?\n', '') }
    Write-Text $manifest $xml
    $resMain = Join-Path $work 'res-main.zip'
    Invoke-Tool $aapt2 @('compile', '--dir', (Join-Parts $app 'main' 'res'), '-o', $resMain)
    # The photo page is shared with the website.
    $assets = New-Dir (Join-Path $work 'assets')
    Copy-Item -LiteralPath (Join-Parts $app 'main' 'assets' 'photo') -Destination $assets -Recurse
    $photo = Join-Path $assets 'photo'
    foreach ($name in 'photo.js', 'pictures.js', 'style.css', 'licences.txt') {
        Copy-Item -LiteralPath (Join-Parts $Root 'web' 'site' $name) -Destination $photo
    }
    Add-Reader $photo $work
    Add-Pdf $photo $work
    $apk = Join-Path $work 'unaligned.apk'
    # Debug and store have their own app ids, so all three can be installed side by side.
    $link = @('link', '-o', $apk, '-I', $T.AndroidJar, '--manifest', $manifest,
        '-A', $assets, '--java', $gen, '--min-sdk-version', "$MinSdk", '--target-sdk-version', "$TargetSdk",
        '--version-code', "$($Version.Code)", '--version-name', $Version.Name,
        '--rename-manifest-package', $id, '--custom-package', $AppId)
    if ($isStore) { $link += '--proto-format' }
    if ($isDebug) {
        $resDebug = Join-Path $work 'res-debug.zip'
        Invoke-Tool $aapt2 @('compile', '--dir', (Join-Parts $app 'debug' 'res'), '-o', $resDebug)
        $link += @('--debug-mode', '-R', $resDebug)
    }
    $link += $resMain
    Invoke-Tool $aapt2 $link

    Say 'Java'
    Invoke-Javac $T @((Join-Parts $Root 'core' 'src' 'main' 'java'), (Join-Parts $app 'main' 'java'),
        (Join-Parts $app $flavour 'java'), $gen) $classes @($T.AndroidJar)
    $jar = Join-Path $work 'classes.jar'
    Invoke-Tool (Get-Jdk-Tool $T 'jar') @('-c', '-f', $jar, '-C', $classes, '.')

    Say 'Dex'
    $mode = '--release'
    if ($isDebug) { $mode = '--debug' }
    Invoke-Tool (Get-Jdk-Tool $T 'java') @('-cp', (Join-Parts $T.BuildTools 'lib' 'd8.jar'), 'com.android.tools.r8.D8',
        $mode, '--min-api', "$MinSdk", '--lib', $T.AndroidJar, '--output', $dex, $jar)
    $jarArgs = @('-u', '-f', $apk)
    foreach ($d in Get-ChildItem $dex -Filter '*.dex') { $jarArgs += @('-C', $dex, $d.Name) }
    Invoke-Tool (Get-Jdk-Tool $T 'jar') $jarArgs
    return $apk
}

function New-Apk($T, [string]$Variant, $Version, $Signing, [string]$Output) {
    $apk  = @(New-Package $T $Variant $Version)[-1]
    $work = Split-Path $apk
    Say 'Align, sign, verify'
    $aligned = Join-Path $work 'aligned.apk'
    Invoke-Tool (Get-Sdk-Tool $T 'zipalign') @('-f', '-p', '4', $apk, $aligned)
    Invoke-Tool (Get-Sdk-Tool $T 'zipalign') @('-c', '-p', '4', $aligned)
    New-Dir (Split-Path $Output) | Out-Null
    $signer = Join-Parts $T.BuildTools 'lib' 'apksigner.jar'
    $java = Get-Jdk-Tool $T 'java'
    # The password travels in an environment variable, never on the command line.
    $env:CROCHET_SIGN_PASS = $Signing.Password
    try {
        Invoke-Tool $java @('-jar', $signer, 'sign', '--ks', $Signing.Keystore, '--ks-key-alias', $KeyAlias,
            '--ks-pass', 'env:CROCHET_SIGN_PASS', '--v4-signing-enabled', 'false', '--out', $Output, $aligned)
    } finally {
        Remove-Item Env:CROCHET_SIGN_PASS -ErrorAction SilentlyContinue
    }
    Invoke-Tool $java @('-jar', $signer, 'verify', '--print-certs', $Output)
    Say "Built $Output"
}

# The file Google Play asks for. Google signs what it sends to phones; the key here only proves who uploaded it.
function New-Bundle($T, $Version, $Signing, [string]$Output) {
    $bundletool = Get-Library 'bundletool-all-1.18.1.jar' `
        'https://github.com/google/bundletool/releases/download/1.18.1/bundletool-all-1.18.1.jar' `
        '675786493983787ffa11550bdb7c0715679a44e1643f3ff980a529e9c822595c'
    $package = @(New-Package $T 'store' $Version)[-1]
    $work = Split-Path $package
    $jar  = Get-Jdk-Tool $T 'jar'
    $java = Get-Jdk-Tool $T 'java'

    Say 'Bundle for Google Play'
    $module = New-Dir (Join-Path $work 'module')
    Push-Location $module
    try { Invoke-Tool $jar @('-x', '-f', $package) } finally { Pop-Location }
    Remove-Item -LiteralPath (Join-Path $module 'META-INF') -Recurse -Force -ErrorAction SilentlyContinue
    Move-Item -LiteralPath (Join-Path $module 'AndroidManifest.xml') -Destination (New-Dir (Join-Path $module 'manifest'))
    $dex = New-Dir (Join-Path $module 'dex')
    Get-ChildItem $module -Filter '*.dex' | ForEach-Object { Move-Item -LiteralPath $_.FullName -Destination $dex }
    $zip = Join-Path $work 'base.zip'
    Invoke-Tool $jar @('-c', '-M', '-f', $zip, '-C', $module, '.')
    New-Dir (Split-Path $Output) | Out-Null
    if (Test-Path -LiteralPath $Output) { Remove-Item -LiteralPath $Output -Force }
    Invoke-Tool $java @('-jar', $bundletool, 'build-bundle', "--modules=$zip", "--output=$Output")
    Invoke-Tool $java @('-jar', $bundletool, 'validate', "--bundle=$Output")

    # Google Play refuses apps that install their own updates.
    $seen = (& $java '-jar' $bundletool 'dump' 'manifest' "--bundle=$Output") -join "`n"
    if ($LASTEXITCODE -ne 0) { throw 'bundletool could not read the bundle back.' }
    if ($seen -notmatch "package=`"$([regex]::Escape($StoreAppId))`"") { throw 'The bundle has the wrong app id.' }
    if ($seen -notmatch "targetSdkVersion=`"$TargetSdk`"") { throw 'The bundle has the wrong target version.' }
    if ($seen -match 'REQUEST_INSTALL_PACKAGES|InstallReceiver') { throw 'The bundle still has the updater in it.' }

    $env:CROCHET_SIGN_PASS = $Signing.Password
    try {
        Invoke-Tool (Get-Jdk-Tool $T 'jarsigner') @('-keystore', $Signing.Keystore, '-storepass:env', 'CROCHET_SIGN_PASS',
            '-sigalg', 'SHA256withRSA', '-digestalg', 'SHA-256', $Output, $KeyAlias)
    } finally {
        Remove-Item Env:CROCHET_SIGN_PASS -ErrorAction SilentlyContinue
    }
    Invoke-Tool (Get-Jdk-Tool $T 'jarsigner') @('-verify', $Output)
    Say "Built $Output"
}

function Build-Debug($T) {
    Assert-Sdk $T
    $out = Join-Path $Dist 'CrochetLongform-debug.apk'
    New-Apk $T 'debug' (Get-AppVersion) (Get-DebugSigning $T) $out
}

function Build-Release($T) {
    Assert-Sdk $T
    $signing = Get-ReleaseSigning
    Invoke-Tests $T
    $v = Get-AppVersion
    if (-not $NoBump) {
        $v.Code = $v.Code + 1
        $v.Name = "$($v.Base).$($v.Code)"
    }
    $name = "CrochetLongform-$($v.Name).apk"
    $out = Join-Path $Dist $name
    New-Apk $T 'release' $v $signing $out
    $hash = (Get-FileHash -LiteralPath $out -Algorithm SHA256).Hash.ToLowerInvariant()
    Write-Text "$out.sha256" "$hash  $name`n"
    New-Bundle $T $v $signing (Join-Path $Dist "CrochetLongform-$($v.Name)-google-play.aab")
    # The new number is saved only after a successful build.
    if (-not $NoBump) { Set-VersionCode $v.Code }
    Say "SHA-256 $hash"
}

# ---- Website ----------------------------------------------------------------
function Get-Library([string]$Name, [string]$Url, [string]$Sha256) {
    $file = Join-Path (New-Dir (Join-Parts $Root 'local' 'lib')) $Name
    if (-not (Test-Path -LiteralPath $file)) {
        Say "Downloading $Name"
        $ProgressPreference = 'SilentlyContinue'
        Invoke-WebRequest -Uri $Url -OutFile $file -UseBasicParsing
    }
    if ((Get-FileHash -LiteralPath $file -Algorithm SHA256).Hash -ne $Sha256) {
        Remove-Item -LiteralPath $file -Force
        throw "$Name does not match its expected SHA-256."
    }
    return $file
}

# The text reader for photos: Tesseract compiled to WebAssembly, with its English data. Used by the app and the website.
function Add-Reader([string]$Target, [string]$Work) {
    $target = New-Dir (Join-Path $Target 'reader')
    $registry = 'https://registry.npmjs.org'
    $packages = @(
        @{ File = 'tesseract.js-7.0.0.tgz'; Url = "$registry/tesseract.js/-/tesseract.js-7.0.0.tgz"
           Hash = '9a93bf51c3387f945d10a24bf8b3a4bf2e45c7c7161b8242aafbaf9d3c4b606a'
           Take = @{ 'dist/tesseract.esm.min.js' = 'tesseract.esm.min.js'; 'dist/worker.min.js' = 'worker.min.js'; 'LICENSE.md' = 'LICENSE.txt' } },
        @{ File = 'tesseract.js-core-7.0.0.tgz'; Url = "$registry/tesseract.js-core/-/tesseract.js-core-7.0.0.tgz"
           Hash = 'ba584355515eaff877552022853c0e71f2cb70466e759d1d6940484929718ee0'
           Take = @{ 'tesseract-core-simd-lstm.wasm.js' = 'tesseract-core-simd-lstm.wasm.js' } },
        @{ File = 'tesseract-eng-1.0.0.tgz'; Url = "$registry/@tesseract.js-data/eng/-/eng-1.0.0.tgz"
           Hash = 'c9bddf2e2f0a214ac7918f3f4a3caf45e09ce8674fe26662ae7787ac8927f7bb'
           Take = @{ '4.0.0_best_int/eng.traineddata.gz' = 'eng.traineddata.gz' } })
    foreach ($package in $packages) {
        $archive = Get-Library $package.File $package.Url $package.Hash
        $unpacked = Reset-Dir (Join-Path $Work 'unpacked')
        Invoke-Tool 'tar' @('-xzf', $archive, '-C', $unpacked)
        foreach ($name in $package.Take.Keys) {
            Copy-Item -LiteralPath (Join-Path (Join-Path $unpacked 'package') $name) -Destination (Join-Path $target $package.Take[$name])
        }
        Remove-Item -LiteralPath $unpacked -Recurse -Force
    }
}

# The PDF reader that finds pictures. Used by the app and the website.
function Add-Pdf([string]$Target, [string]$Work) {
    $pdfjs = Get-Library 'pdfjs-dist-6.4.299.tgz' 'https://registry.npmjs.org/pdfjs-dist/-/pdfjs-dist-6.4.299.tgz' `
        '86269B40170EB41740EA05AD2102D71D33DE4F122B34EB2F478BE0EA7779C415'
    $unpacked = Reset-Dir (Join-Path $Work 'pdfjs')
    Invoke-Tool 'tar' @('-xzf', $pdfjs, '-C', $unpacked)
    $target = New-Dir (Join-Path $Target 'pdfjs')
    foreach ($name in 'pdf.min.mjs', 'pdf.worker.min.mjs') {
        Copy-Item -LiteralPath (Join-Parts $unpacked 'package' 'legacy' 'build' $name) -Destination $target
    }
    Copy-Item -LiteralPath (Join-Parts $unpacked 'package' 'LICENSE') -Destination $target
    Remove-Item -LiteralPath $unpacked -Recurse -Force
}

function Build-Web($T) {
    Assert-Jdk $T
    $central = 'https://repo1.maven.org/maven2'
    $teavm = Get-Library 'teavm-cli-0.14.1-all.jar' "$central/org/teavm/teavm-cli/0.14.1/teavm-cli-0.14.1-all.jar" `
        '7677bf653e59a8b515dddaad760bc18c51b3ecc78bec3f98cf2e3314259c2e26'
    $cli = Get-Library 'commons-cli-1.9.0.jar' "$central/commons-cli/commons-cli/1.9.0/commons-cli-1.9.0.jar" `
        'd3d530d0f28fd0fbbffe2b0b338f70e8cb96f1605579e2e3abd4db29cac24e69'

    $work = Reset-Dir (Join-Path $Build 'web')
    $classes = New-Dir (Join-Path $work 'classes')
    $site = Join-Path $work 'site'
    $web = Join-Path $Root 'web'
    Say 'Compiling the translator to JavaScript'
    Invoke-Javac $T @((Join-Parts $Root 'core' 'src' 'main' 'java'), (Join-Parts $web 'src' 'main' 'java')) $classes @($teavm)
    Copy-Item -LiteralPath (Join-Path $web 'site') -Destination $site -Recurse
    # web/teavm registers plugins that are missing from the TeaVM bundle.
    $cp = @($classes, (Join-Path $web 'teavm'), $teavm, $cli) -join [IO.Path]::PathSeparator
    Invoke-Tool (Get-Jdk-Tool $T 'java') @('-cp', $cp, 'org.teavm.cli.TeaVMRunner', '-t', 'js', '--js-module-type', 'es2015',
        '-O', '2', '-m', '-d', $site, '-f', 'engine.js', "$AppId.web.WebApi")
    if (-not (Test-Path -LiteralPath (Join-Path $site 'engine.js'))) { throw 'TeaVM produced no engine.js' }

    Add-Pdf $site $work
    Add-Reader $site $work

    Say 'Checking it against the same expected results as the app'
    $node = Get-Command node -CommandType Application -ErrorAction SilentlyContinue | Select-Object -First 1
    if (-not $node) { throw 'Node.js is needed to test the website.' }
    # Node reads ES modules from .mjs files.
    $module = Join-Path $work 'engine.mjs'
    Copy-Item -LiteralPath (Join-Path $site 'engine.js') -Destination $module
    Invoke-Tool $node.Source @((Join-Parts $web 'test' 'golden.mjs'), $module, (Join-Parts $Root 'core' 'src' 'test' 'golden'))

    Invoke-Tool $node.Source @((Join-Parts $web 'test' 'helper.mjs'))

    Compress-Archive -Path (Join-Parts $web 'extension' '*') -DestinationPath (Join-Path $site 'crochet-longform-extension.zip')

    # A new address for each build, so browsers never mix old and new files.
    $stamp = (Get-FileHash -LiteralPath $module -Algorithm SHA256).Hash.Substring(0, 8).ToLowerInvariant() + (Get-AppVersion).Code
    foreach ($name in 'index.html', 'app.js', 'privacy.html') {
        $file = Join-Path $site $name
        Write-Text $file ([IO.File]::ReadAllText($file).Replace('__BUILD__', $stamp))
    }
    Say "Built $site"
}

function Install-App($T) {
    if (-not $T.Adb) { throw 'adb not found. Run: .\build.ps1 doctor' }
    if ($Release) {
        $apk = Get-ChildItem $Dist -Filter 'CrochetLongform-*.apk' -ErrorAction SilentlyContinue |
            Where-Object { $_.Name -ne 'CrochetLongform-debug.apk' } |
            Sort-Object LastWriteTime -Descending | Select-Object -First 1
        if (-not $apk) { throw 'No release APK in dist. Run: .\build.ps1 release' }
        $path = $apk.FullName
    } else {
        Build-Debug $T
        $path = Join-Path $Dist 'CrochetLongform-debug.apk'
    }
    $a = @()
    if ($Serial) { $a += @('-s', $Serial) }
    Say "Installing $(Split-Path $path -Leaf)"
    Invoke-Tool $T.Adb ($a + @('install', '-r', $path))
}

function Show-Doctor($T) {
    $script:bad = 0
    function Check([string]$Label, $Value, [string]$Fix) {
        if ($Value) { Write-Host ('  OK       {0,-20} {1}' -f $Label, $Value) -ForegroundColor Green }
        else { Write-Host ('  MISSING  {0,-20} {1}' -f $Label, $Fix) -ForegroundColor Yellow; $script:bad++ }
    }
    Say "PowerShell $($PSVersionTable.PSVersion)"
    Check 'JDK' $T.Jdk 'Install JDK 17 or newer, or set JAVA_HOME'
    Check 'Android SDK' $T.Sdk 'Set ANDROID_HOME to your SDK folder'
    Check 'build-tools' $T.BuildTools 'sdkmanager "build-tools;36.0.0"'
    $platform = $null
    if ($T.AndroidJar -and $T.Api -ge $TargetSdk) { $platform = $T.AndroidJar }
    Check "platform $TargetSdk+" $platform "sdkmanager `"platforms;android-$TargetSdk`""
    if ($T.BuildTools) {
        foreach ($f in "aapt2$Exe", "zipalign$Exe", (Join-Path 'lib' 'd8.jar'), (Join-Path 'lib' 'apksigner.jar')) {
            $p = Join-Path $T.BuildTools $f
            $found = $null
            if (Test-Path -LiteralPath $p) { $found = 'found' }
            Check $f $found 'Reinstall build-tools'
        }
    }
    Check 'adb' $T.Adb 'sdkmanager "platform-tools" (only needed for USB install)'
    $v = Get-AppVersion
    Say "App version $($v.Name) (versionCode $($v.Code))"
    if ($script:bad -gt 0) { throw "$($script:bad) item(s) missing. Cloud builds do not need any of these on your PC." }
    Say 'Everything needed is installed'
}

# ---- Main -------------------------------------------------------------------
if ($Command -eq 'clean') {
    foreach ($d in $Build, $Dist) {
        if (Test-Path -LiteralPath $d) { Remove-Item -LiteralPath $d -Recurse -Force }
    }
    Say 'Clean'
    exit 0
}
$tools = Get-Toolchain
switch ($Command) {
    'doctor'  { Show-Doctor $tools }
    'test'    { Invoke-Tests $tools }
    'debug'   { Build-Debug $tools }
    'release' { Build-Release $tools }
    'install' { Install-App $tools }
    'web'     { Build-Web $tools }
}
exit 0
