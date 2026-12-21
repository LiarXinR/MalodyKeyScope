param([string]$Ndk = "$PSScriptRoot\..\build\android-ndk-r27d")
$ErrorActionPreference='Stop'
$cc=Join-Path $Ndk 'toolchains\llvm\prebuilt\windows-x86_64\bin\clang.exe'
Push-Location $PSScriptRoot
try {
    $output='../build/libanalysis.so'
    $files=Get-ChildItem quickjs/*,analysis.js,analyser.c,build-analysis.ps1
    if((Test-Path $output) -and !($files | Where-Object {$_.LastWriteTime -gt (Get-Item $output).LastWriteTime})) {return}
    & $cc --target=aarch64-linux-android28 -O2 -D_GNU_SOURCE '-DCONFIG_VERSION="2026-06-04"' -DNDEBUG -fwrapv -shared -fPIC -fvisibility=hidden '-Wl,-z,max-page-size=16384' '-Wl,-z,defs' '-Wl,-s' analyser.c quickjs/quickjs.c quickjs/cutils.c quickjs/libregexp.c quickjs/libunicode.c quickjs/dtoa.c -llog -lm -o $output
    if ($LASTEXITCODE) { throw "Analysis engine build failed" }
} finally {Pop-Location}
