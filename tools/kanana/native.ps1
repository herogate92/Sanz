param(
    [Parameter(Mandatory)][string]$Inputs,
    [Parameter(Mandatory)][string]$Output,
    [Parameter(Mandatory)][string]$Ndk
)
$ErrorActionPreference='Stop'
$destination=New-Item -ItemType Directory -Force "$Output/jniLibs/arm64-v8a"
$source=Join-Path $PSScriptRoot '../../app/src/main/cpp/kanana.cpp'
$tool="$Ndk/toolchains/llvm/prebuilt/windows-x86_64/bin"
foreach($name in @('libllama.so','libggml.so','libggml-base.so','libggml-cpu-android_armv*.so')) {
    Copy-Item -Path "$Inputs/bin/$name" -Destination $destination -Force
}
Copy-Item -LiteralPath "$Inputs/jni/arm64-v8a/libonnxruntime.so" -Destination $destination -Force
& "$tool/clang++.exe" --target=aarch64-linux-android31 -std=c++17 -O3 -fPIC -shared -fvisibility=hidden -static-libstdc++ "-I$Inputs/headers" "-I$Inputs" $source "-L$destination" -lllama -lggml -lonnxruntime '-Wl,-z,max-page-size=16384' '-Wl,--exclude-libs,ALL' -o "$destination/libsanz_kanana.so"
if($LASTEXITCODE){throw "Kanana JNI build failed"}
& "$tool/llvm-strip.exe" --strip-debug "$destination/libsanz_kanana.so"
if($LASTEXITCODE){throw "Kanana JNI strip failed"}
