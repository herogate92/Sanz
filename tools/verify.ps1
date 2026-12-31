[CmdletBinding()]
param([switch]$Offline)
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$oldSdk = $env:ANDROID_HOME
$oldJdk = $env:JAVA_HOME
Push-Location -LiteralPath $root
try {
    $sdk = @($env:ANDROID_HOME,$env:ANDROID_SDK_ROOT,"$env:USERPROFILE\AppData\Local\Android\Sdk") |
        Where-Object { $_ -and (Test-Path -LiteralPath (Join-Path $_ 'platforms\android-34\android.jar')) } |
        Select-Object -First 1
    if (-not $sdk) { throw 'Install Android SDK Platform 34 and set ANDROID_HOME.' }
    $env:ANDROID_HOME = $sdk
    if (-not $env:JAVA_HOME) {
        $env:JAVA_HOME = Split-Path -Parent (Split-Path -Parent (Get-Command javac.exe).Source)
    }
    $bt = Get-ChildItem -Directory -LiteralPath (Join-Path $sdk 'build-tools') |
        Where-Object { $_.Name -match '^\d+\.\d+\.\d+$' } |
        Sort-Object { [version]$_.Name } -Descending | Select-Object -First 1
    if (-not $bt) { throw 'Install the Android SDK build tools.' }
    $params = @(':app:testReleaseUnitTest', ':app:lintRelease', ':app:assembleRelease', '--no-daemon', '--console=plain')
    if ($Offline) { $params += '--offline' }
    & .\gradlew.bat @params
    if ($LASTEXITCODE -ne 0) { throw 'Gradle build failed.' }
    $apk = (Resolve-Path -LiteralPath '.\app\build\outputs\apk\release\app-release.apk').Path
    $total = 0
    $suites = Get-ChildItem -LiteralPath '.\app\build\test-results\testReleaseUnitTest' -Filter 'TEST-*.xml'
    foreach ($suite in $suites) {
        $report = [xml](Get-Content -LiteralPath $suite.FullName -Raw -Encoding UTF8)
        if ([int]$report.testsuite.skipped -or [int]$report.testsuite.errors -or [int]$report.testsuite.failures) { throw 'Unit test gate failed.' }
        $total += [int]$report.testsuite.tests
    }
    if ($total -lt 445) { throw 'Incomplete test suite.' }
    & (Join-Path $bt.FullName 'apksigner.bat') verify --verbose $apk
    if ($LASTEXITCODE -ne 0) { throw 'APK signature check failed.' }
    $previousEncoding = [Console]::OutputEncoding
    try {
        [Console]::OutputEncoding = [Text.UTF8Encoding]::new($false)
        $badging = (& (Join-Path $bt.FullName 'aapt2.exe') dump badging $apk) -join [Environment]::NewLine
    } finally {
        [Console]::OutputEncoding = $previousEncoding
    }
    if ($LASTEXITCODE -ne 0 -or !$badging.Contains("package: name='kr.s25.hanmadi'") -or
        !$badging.Contains("launchable-activity: name='kr.s25.hanmadi.MainActivity'") -or
        !$badging.Contains("versionName='2.16.0-beta.3'") -or !$badging.Contains("versionCode='39'") -or
        $badging.Contains("application-debuggable") -or !$badging.Contains("'x86_64'") -or
        !$badging.Contains("'arm64-v8a'")) { throw 'Invalid package, ABI or launcher.' }
    $sanzLabel = [string]([char]0xc0cc) + [char]0xc988
    if (!$badging.Contains("application-label:'$sanzLabel'")) { throw 'Sanz launcher label missing.' }
    $perms = [regex]::Matches($badging,"(?m)^uses-permission[^:]*: name='([^']+)'")
    $expected = @('android.permission.RECORD_AUDIO','android.permission.FOREGROUND_SERVICE','android.permission.FOREGROUND_SERVICE_MICROPHONE')
    $actual = @($perms | ForEach-Object { $_.Groups[1].Value })
    if ($actual.Count -ne $expected.Count -or (Compare-Object -ReferenceObject $expected -DifferenceObject $actual)) {
        throw 'Unexpected Android permission. Review the merged manifest.'
    }
    if ($bt.Name -as [version] -and [version]$bt.Name -ge [version]'35.0.0') {
        & (Join-Path $bt.FullName 'zipalign.exe') -c -P 16 4 $apk
        if ($LASTEXITCODE -ne 0) { throw 'Native library alignment check failed.' }
    }
    Write-Output ("Tests passed: " + $total)
    Write-Output "Non-debuggable personal build, launcher, ABIs, signature and permissions verified. No app installation performed."
    $outDir = Join-Path $root 'releases'
    $null = New-Item -ItemType Directory -Force -Path $outDir
    $out = Join-Path $outDir 'Sanz-2.16.0-beta.3.apk'
    Copy-Item -LiteralPath $apk -Destination $out -Force
    $checksum = Get-FileHash -LiteralPath $out -Algorithm SHA256
    ($checksum.Hash.ToLowerInvariant() + '  ' + (Split-Path -Leaf $out)) |
        Set-Content -LiteralPath "$out.sha256" -Encoding ascii
    $checksum | Format-List
} finally {
    Pop-Location
    $env:ANDROID_HOME = $oldSdk
    $env:JAVA_HOME = $oldJdk
}
