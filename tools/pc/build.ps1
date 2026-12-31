# Optional Android client build. Does not start remote assistance or connect to a PC.
param([string]$Device, [string]$Ndk=$env:ANDROID_NDK_HOME, [string]$Sdk=$env:ANDROID_HOME)
$ErrorActionPreference='Stop'
if (!$Sdk) { $Sdk = Join-Path $env:LOCALAPPDATA 'Android\Sdk' }
$repo = (Resolve-Path -LiteralPath "$PSScriptRoot\..\..").Path
$cache = Join-Path $repo '.local\sanz-pc'
New-Item -ItemType Directory -Path $cache -Force | Out-Null
$originalGlobal=$env:ZIG_GLOBAL_CACHE_DIR
$originalLocal=$env:ZIG_LOCAL_CACHE_DIR
Push-Location -LiteralPath $cache
try {
    $env:ZIG_GLOBAL_CACHE_DIR = "$cache\cc-cache"
    $env:ZIG_LOCAL_CACHE_DIR = "$cache\cc-cache-local"
    $libs = "$cache\syslibs"
    if ($Ndk) {
        $libs = Join-Path $Ndk 'toolchains\llvm\prebuilt\windows-x86_64\sysroot\usr\lib\aarch64-linux-android\30'
    } elseif ($Device) {
        # Local link references only. None of these four system libraries is packaged.
        New-Item -ItemType Directory -Path $libs -Force | Out-Null
        foreach ($name in 'libc.so','libm.so','libdl.so','liblog.so') {
            & "$Sdk\platform-tools\adb.exe" -s $Device pull "/system/lib64/$name" "$libs\$name"
            if ($LASTEXITCODE -ne 0) { throw "Cannot get $name" }
        }
    }
    foreach ($name in 'libc.so','libm.so','libdl.so','liblog.so') {
        if (!(Test-Path -LiteralPath "$libs\$name")) { throw 'Provide -Ndk or -Device for the first build.' }
    }
    & python "$PSScriptRoot\prepare.py"
    if ($LASTEXITCODE -ne 0) { throw 'Preparation failed' }
    $cc = 'zig-x86_64-windows-0.14.1'
    & ".\$cc\zig.exe" clang --target=aarch64-linux-android30 -isystem "$cc/lib/include" @(
        '-D_GNU_SOURCE','-std=gnu17','-fPIC','-fvisibility=hidden','-O2','-g0','-fstack-protector-strong',
        '-fno-builtin','-fno-omit-frame-pointer','-mno-outline-atomics','-Wall','-nostdlibinc',
        '-isystem','native/include/aarch64-linux-android','-isystem','native/include',
        '-Inative/include/freerdp3','-Inative/include/winpr3','-c',"$repo\app\src\pc\cpp\pc.c",'-o','phone.o'
    )
    if ($LASTEXITCODE -ne 0) { throw 'Compilation failed' }
    & "$Sdk\build-tools\34.0.0\lld.exe" @(
        '-flavor','gnu','-m','aarch64linux','-shared','-soname','libsanzpc.so',
        '-z','relro','-z','now','-z','noexecstack','-z','max-page-size=16384',
        '--allow-shlib-undefined','--no-undefined','native/lib/crtbegin_so.o','phone.o',
        '-Lnative/lib',"-L$libs",'-lfreerdp-client3','-lfreerdp3','-lwinpr3','-llog','-l:libcrypto.so.4',
        '-lc','-ldl','-lm','native/lib/crtend_so.o','-o','libsanzpc.so'
    ) | Out-Host
    if ($LASTEXITCODE -ne 0) { throw 'Link failed' }
    & python "$PSScriptRoot\package.py"
    if ($LASTEXITCODE -ne 0) { throw 'Library staging failed' }
} finally {
    Pop-Location
    $env:ZIG_GLOBAL_CACHE_DIR=$originalGlobal
    $env:ZIG_LOCAL_CACHE_DIR=$originalLocal
}
