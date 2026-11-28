# Builds FuckVivoFreeze.apk from source.
# Usage:  powershell -ExecutionPolicy Bypass -File .\build.ps1
# Comments are ASCII only: Windows PowerShell 5 reads .ps1 as ANSI and
# non-ASCII text can break parsing.

$ErrorActionPreference = "Stop"
$root = $PSScriptRoot
Set-Location $root

# ---------------------------------------------------------------- toolchain
$sdk = $env:ANDROID_SDK_ROOT
if (-not $sdk) { $sdk = $env:ANDROID_HOME }
if (-not $sdk) { $sdk = Join-Path $env:LOCALAPPDATA "Android\Sdk" }
if (-not (Test-Path $sdk)) { throw "Android SDK not found. Set ANDROID_HOME or ANDROID_SDK_ROOT." }

$javaHome = $env:JAVA_HOME
if (-not $javaHome -or -not (Test-Path (Join-Path $javaHome "bin\javac.exe"))) {
    $candidates = @(
        "C:\Program Files\Android\Android Studio\jbr",
        (Join-Path $env:LOCALAPPDATA "Programs\Android Studio\jbr"),
        (Join-Path $env:ProgramFiles "Android\Android Studio\jbr")
    )
    $javaHome = $null
    foreach ($c in $candidates) {
        if (Test-Path (Join-Path $c "bin\javac.exe")) { $javaHome = $c; break }
    }
}
if (-not $javaHome) { throw "JDK not found. Set JAVA_HOME." }
$env:JAVA_HOME = $javaHome

$bt = Get-ChildItem (Join-Path $sdk "build-tools") -Directory |
    Sort-Object { [version]$_.Name } -Descending | Select-Object -First 1
if (-not $bt) { throw "No build-tools found under $sdk." }
$btDir = $bt.FullName

$platform = Get-ChildItem (Join-Path $sdk "platforms") -Directory |
    Where-Object { Test-Path (Join-Path $_.FullName "android.jar") } |
    Sort-Object { [int]($_.Name -replace 'android-', '') } -Descending | Select-Object -First 1
if (-not $platform) { throw "No platform with android.jar found under $sdk." }
$androidJar = Join-Path $platform.FullName "android.jar"

$apiJar = Join-Path $root "libs\libxposed-api-102.jar"
if (-not (Test-Path $apiJar)) { throw "Missing libs\libxposed-api-102.jar (libxposed API 102)." }

$ks = Join-Path $root "debug.keystore"
if (-not (Test-Path $ks)) {
    Write-Output "debug.keystore not found, generating one..."
    & "$javaHome\bin\keytool.exe" -genkeypair -keystore $ks -alias androiddebugkey `
        -storepass android -keypass android -dname "CN=Android Debug,O=Android,C=US" `
        -keyalg RSA -keysize 2048 -validity 10000
    if ($LASTEXITCODE -ne 0) { throw "keytool failed" }
}

# ---------------------------------------------------------------- cleanup
Remove-Item build, out, gen, base.apk, aligned.apk, FuckVivoFreeze.apk, `
    FuckVivoFreeze.apk.idsig, res.zip, classes-input.jar -Recurse -Force -ErrorAction SilentlyContinue
New-Item -ItemType Directory out, gen, build | Out-Null

# ---------------------------------------------------------------- resources
Write-Output "aapt2 compile + link"
& "$btDir\aapt2.exe" compile --dir res -o res.zip
if ($LASTEXITCODE -ne 0) { throw "aapt2 compile failed" }

& "$btDir\aapt2.exe" link -o base.apk -I $androidJar `
    --manifest AndroidManifest.xml --java gen res.zip
if ($LASTEXITCODE -ne 0) { throw "aapt2 link failed" }

# ---------------------------------------------------------------- java
$srcFiles = @(Get-ChildItem (Join-Path $root "src") -Recurse -Filter *.java |
    ForEach-Object { $_.FullName })
$genFiles = @(Get-ChildItem (Join-Path $root "gen") -Recurse -Filter *.java |
    ForEach-Object { $_.FullName })
$allSources = @($srcFiles + $genFiles)
Write-Output ("javac sources: " + $allSources.Count)
if ($allSources.Count -eq 0) { throw "No java sources found." }

& "$javaHome\bin\javac.exe" -nowarn -encoding UTF-8 -source 11 -target 11 `
    -cp "$androidJar;$apiJar" -d out $allSources
if ($LASTEXITCODE -ne 0) { throw "javac failed" }

$classesJar = Join-Path $root "classes-input.jar"
& "$javaHome\bin\jar.exe" cf $classesJar -C out .
if ($LASTEXITCODE -ne 0) { throw "jar failed" }

& "$btDir\d8.bat" --release --min-api 29 --output build $classesJar
if ($LASTEXITCODE -ne 0) { throw "d8 failed" }

# ---------------------------------------------------------------- package
Write-Output "inject classes.dex and xposed metadata"
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [System.IO.Compression.ZipFile]::Open((Join-Path $root "base.apk"), "Update")
[System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile(
    $zip, (Join-Path $root "build\classes.dex"), "classes.dex") | Out-Null
foreach ($f in (Get-ChildItem (Join-Path $root "meta") -Recurse -File)) {
    $rel = $f.FullName.Substring((Join-Path $root "meta").Length + 1).Replace('\', '/')
    [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, $f.FullName, $rel) | Out-Null
}
$zip.Dispose()

# ---------------------------------------------------------------- sign
Write-Output "zipalign + sign"
& "$btDir\zipalign.exe" -f 4 base.apk aligned.apk
if ($LASTEXITCODE -ne 0) { throw "zipalign failed" }

& "$btDir\apksigner.bat" sign --ks $ks --ks-pass pass:android --key-pass pass:android `
    --out FuckVivoFreeze.apk aligned.apk
if ($LASTEXITCODE -ne 0) { throw "apksigner failed" }

& "$btDir\apksigner.bat" verify FuckVivoFreeze.apk
if ($LASTEXITCODE -ne 0) { throw "apksigner verify failed" }

Get-Item FuckVivoFreeze.apk | Select-Object Name, Length
