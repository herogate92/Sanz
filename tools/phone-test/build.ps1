# Offline fixture only. Standard debug signing keeps this independent of the SANZ key.
[CmdletBinding()]
param()
$ErrorActionPreference='Stop'
$root=Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
$build=New-Item -ItemType Directory -Path "$root\.local\phone-test" -Force
$classes=New-Item -ItemType Directory -Path "$build\classes" -Force
$bt=Get-ChildItem -Directory "$env:ANDROID_HOME\build-tools" | Where-Object {$_.Name -match '^\d+\.\d+\.\d+$'} |
    Sort-Object {[version]$_.Name} -Descending | Select-Object -First 1 -ExpandProperty FullName
$android="$env:ANDROID_HOME\platforms\android-34\android.jar"
function Assert-ToolOk { if ($LASTEXITCODE -ne 0) {throw "Fixture tool failed $LASTEXITCODE"} }
Push-Location $build
try {
    & javac -encoding UTF-8 --release 11 -classpath $android -d $classes "$PSScriptRoot\Fixture.java" "$PSScriptRoot\Probe.java"
    Assert-ToolOk
    & jar --create --file test.jar -C $classes .
    Assert-ToolOk
    & "$bt\d8.bat" --min-api 31 --lib $android --output . test.jar
    Assert-ToolOk
    & "$bt\aapt2.exe" link -I $android --manifest "$PSScriptRoot\AndroidManifest.xml" -o test.zip
    Assert-ToolOk
    & jar --update --file test.zip classes.dex
    Assert-ToolOk
    & "$bt\zipalign.exe" -f 4 test.zip aligned.apk
    Assert-ToolOk
    if (!(Test-Path -LiteralPath fixture.keystore)) {
        & keytool -genkeypair -keystore fixture.keystore -storepass android -keypass android -alias fixture -dname CN=Fixture -keyalg RSA -validity 3650
        Assert-ToolOk
    }
    & "$bt\apksigner.bat" sign --ks fixture.keystore --ks-pass pass:android --out fixture.apk aligned.apk
    Assert-ToolOk
} finally { Pop-Location }
