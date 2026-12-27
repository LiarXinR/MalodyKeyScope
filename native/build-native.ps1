param([Parameter(Mandatory)][string]$Tools,[Parameter(Mandatory)][string]$OutputDir)
$ErrorActionPreference='Stop'
$oldPath=$env:PATH
function Wait-LinkedFile([string]$Name) {
    for ($attempt=0; $attempt -lt 50; $attempt++) {
        if (Test-Path -LiteralPath $Name -PathType Leaf) {
            try {
                $stream=[IO.File]::OpenRead((Resolve-Path -LiteralPath $Name).Path)
                try {if ($stream.Length -gt 0) {return}} finally {$stream.Dispose()}
            } catch [IO.IOException] {}
        }
        Start-Sleep -Milliseconds 100
    }
    throw "Missing linker output: $Name"
}
Push-Location $OutputDir
try {
    $env:PATH="$Tools;$oldPath"
    New-Item -ItemType Directory -Force ir,ir\bc32,ir\bc64,lib\arm64-v8a | Out-Null
    $cc="$env:WINDIR\Microsoft.NET\Framework\v4.0.30319\csc.exe"
    Invoke-BuildTool $cc @('/nologo','/platform:x86','/out:EmitObject.exe',"$PSScriptRoot\EmitObject.cs")
    # SDK 36.1 includes Clang in its offline RenderScript frontend. Use only
    # the 64-bit C IR. No Android RenderScript runtime or generated Java.
    Copy-Item "$PSScriptRoot\scene.c" 'scene.rs'
    Copy-Item "$PSScriptRoot\selection.h" 'selection.h'
    Invoke-BuildTool "$Tools\llvm-rs-cc.exe" @('-target-api','28','-I',"$Tools\renderscript\include",'-I',"$Tools\renderscript\clang-include",'-emit-llvm','-o','ir','scene.rs')
    $ir=Get-Content 'ir\bc64\scene.ll' -Raw
    $jni='i32 @Java_app_keyscope_rhythm_UnityScene_readScene'
    if (!$ir.Contains("define internal $jni") -or !$ir.Contains('target triple = "aarch64-')) {throw 'Unexpected Android LLVM IR'}
    $ir=$ir.Replace("define internal $jni","define $jni")
    $ir=$ir -replace '(?m)^define internal ([^\r\n]*?@(?:native_init|Java_app_keyscope_rhythm_UnityScene_readSelectedPath|Java_app_keyscope_rhythm_UnityScene_readRate|Java_app_keyscope_rhythm_UnityScene_readReplay|Java_app_keyscope_rhythm_UnityScene_readReplayClock)\()', 'define $1'
    $ir=$ir -replace '(?m)^define internal ([^\r\n]*?@Java_app_keyscope_host_HostScene_read(?:Scene|SelectedPath|Rate|Replay|ReplayClock)\()', 'define $1'
    $ir | Set-Content 'scene.ll' -Encoding ascii
    Invoke-BuildTool '.\EmitObject.exe' @('scene.ll','scene.o')
    # Link-time import table only. The device's standard libdl.so resolves
    # these two functions. Never include the link stub in the mod APK.
    @'
target triple = "aarch64-linux-android"
define i8* @dlopen(i8* %name, i32 %flags) { ret i8* null }
define i8* @dlsym(i8* %handle, i8* %name) { ret i8* null }
'@ | Set-Content 'imports.ll' -Encoding ascii
    Invoke-BuildTool '.\EmitObject.exe' @('imports.ll','imports.o')
    $ld=@('-flavor','gnu','-shared','-m','aarch64linux','-z','max-page-size=16384','-z','relro','-z','now','-z','noexecstack','--no-undefined','--hash-style=both')
    Invoke-BuildTool "$Tools\lld.exe" ($ld+@('-soname','libdl.so','imports.o','-o','libdl.so'))
    Wait-LinkedFile 'libdl.so'
    Invoke-BuildTool "$Tools\lld.exe" ($ld+@('-soname','libinsightscene.so','scene.o','libdl.so','-o','lib/arm64-v8a/libinsightscene.so'))
    Wait-LinkedFile 'lib/arm64-v8a/libinsightscene.so'
} finally {
    $env:PATH=$oldPath
    Pop-Location
}
