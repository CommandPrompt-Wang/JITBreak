param(
    [string]$Ndk = $env:ANDROID_NDK_HOME,
    [string]$Output = 'app/src/main/jniLibs/arm64-v8a/libjitbreak.so'
)

$ErrorActionPreference = 'Stop'
if (-not $Ndk) {
    throw 'Set ANDROID_NDK_HOME or pass -Ndk <path-to-Android-NDK>.'
}

$cc = Join-Path $Ndk 'toolchains\llvm\prebuilt\windows-x86_64\bin\aarch64-linux-android29-clang.cmd'
if (-not (Test-Path $cc)) {
    throw "Compiler not found: $cc"
}

$dir = Split-Path -Parent $Output
if ($dir -and -not (Test-Path $dir)) {
    New-Item -ItemType Directory -Force -Path $dir | Out-Null
}

$clRoot = 'upstream/root/exploit/cl_root.c'
if (-not (Test-Path $clRoot)) {
    throw "Upstream source not found: $clRoot. Run: git submodule update --init --recursive"
}

& $cc -shared -fPIC -O2 -o $Output 'app/src/main/cpp/jitbreak.c' $clRoot -DJITBREAK_APP -Dmain=cl_root_main -llog -ldl
if ($LASTEXITCODE -ne 0) {
    exit $LASTEXITCODE
}
Write-Host "built $Output"
