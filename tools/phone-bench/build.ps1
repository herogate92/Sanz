# Build a test-only APK without changing the app's manifest, permissions, or installed data.
[CmdletBinding()]
param([switch]$Offline)
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path "$PSScriptRoot/../..").Path
$scratch = Join-Path $root ('.local/bench-' + [guid]::NewGuid().ToString('N'))
$app = Join-Path $scratch 'app'
$src = Join-Path $app 'src/main'
New-Item -ItemType Directory -Path $src -Force | Out-Null
foreach ($name in 'gradle','gradle.properties','settings.gradle','gradlew.bat','build.gradle') {
    Copy-Item -LiteralPath (Join-Path $root $name) -Destination $scratch -Recurse
}
foreach ($name in 'java','res') {
    Copy-Item -LiteralPath "$root/app/src/main/$name" -Destination $src -Recurse
}
$package = "$src/java/kr/s25/hanmadi"
Copy-Item -LiteralPath "$PSScriptRoot/SpeedBench.kt" -Destination $package
$build = [IO.File]::ReadAllText("$root/app/build.gradle")
$isolated = $build.Replace("applicationId 'kr.s25.hanmadi'", "applicationId 'kr.s25.sanzspeed'")
if ($isolated -eq $build) { throw 'Cannot isolate benchmark package' }
[IO.File]::WriteAllText("$app/build.gradle", $isolated)
$manifest = @'
<manifest xmlns:android="http://schemas.android.com/apk/res/android">
    <application android:label="SANZ offline test" android:allowBackup="false" android:testOnly="true">
        <uses-native-library android:name="libOpenCL.so" android:required="false"/>
    </application>
    <instrumentation android:name="kr.s25.hanmadi.SpeedBench" android:targetPackage="kr.s25.sanzspeed"/>
</manifest>
'@
[IO.File]::WriteAllText("$src/AndroidManifest.xml", $manifest)
# Disable reasoning on the experimental candidates only. Gemma keeps its production config.
$model = [IO.File]::ReadAllText("$package/Model.kt")
$tuned = $model.Replace('maxOutputToken = maxTokens',
    'thinkingConfig = if (file.name == FILE) null else com.google.ai.edge.litertlm.ThinkingConfig(false,0), maxOutputToken = maxTokens')
if ($model -eq $tuned) { throw 'Review updated LiteRT-LM options before benchmarking' }
[IO.File]::WriteAllText("$package/Model.kt", $tuned)
$flags = @(':app:assembleDebug','--console=plain')
if ($Offline) { $flags += '--offline' }
Push-Location $scratch
try {
    & .\gradlew.bat @flags
    if ($LASTEXITCODE -ne 0) { throw 'Benchmark build failed' }
    Resolve-Path 'app/build/outputs/apk/debug/app-debug.apk'
} finally { Pop-Location }
