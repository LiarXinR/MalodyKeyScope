param([string]$Ndk = "$PSScriptRoot\..\build\android-ndk-r27d")
$ErrorActionPreference='Stop'
$cc=Join-Path $Ndk 'toolchains\llvm\prebuilt\windows-x86_64\bin\clang++.exe'
Push-Location $PSScriptRoot
try {
    & $cc --target=aarch64-linux-android28 -std=c++20 -O2 -DSTANDALONE_CALC -DNDEBUG -static-libstdc++ -shared -fPIC -fvisibility=hidden -fvisibility-inlines-hidden '-Wl,--exclude-libs,ALL' '-Wl,-z,max-page-size=16384' '-Wl,-z,defs' '-Wl,-s' -include cstdint -include cmath -include algorithm -include set -include numeric mina.cpp etterna/src/Etterna/MinaCalc/MinaCalc.cpp -o ../build/libmina.so
    if ($LASTEXITCODE) { throw "MinaCalc build failed" }
} finally { Pop-Location }
