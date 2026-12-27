param([string]$Sdk = $env:ANDROID_HOME, [string]$Ndk = "$PSScriptRoot\build\android-ndk-r27d")
$ErrorActionPreference='Stop'
[xml]$manifest=Get-Content -LiteralPath "$PSScriptRoot\AndroidManifest.xml" -Raw -Encoding utf8
$version=$manifest.manifest.GetAttribute('versionName','http://schemas.android.com/apk/res/android')
$notes=Get-Content -LiteralPath "$PSScriptRoot\CHANGELOG.md" -Encoding utf8 | Where-Object { $_ -like '## *' } | Select-Object -First 1
if (!$version -or $notes -cne "## $version") {throw 'Update the first CHANGELOG.md entry to match versionName.'}
if (!$Sdk) { throw 'Set ANDROID_HOME or pass -Sdk' }
$bt = Join-Path $Sdk 'build-tools\36.1.0'
$platform = Join-Path $Sdk 'platforms\android-36\android.jar'
function Invoke-BuildTool([string]$Exe, [string[]]$Arguments) {
    & $Exe @Arguments
    if ($LASTEXITCODE -ne 0) {throw "Failed: $Exe ($LASTEXITCODE)"}
}
Push-Location $PSScriptRoot
try {
    $aar = Join-Path $PSScriptRoot 'build/api-102.0.0.aar'
    if (!(Test-Path -LiteralPath $aar)) {
        $aar = (Get-ChildItem "$env:USERPROFILE\.gradle\caches\modules-2\files-2.1\io.github.libxposed\api\102.0.0" -Filter '*.aar' -Recurse | Select-Object -First 1).FullName
    }
    if (!$aar -or (Get-FileHash $aar).Hash -ne '423484A6E1807E7A423C4B88FCD8176D104318259D91791877FED88FE91479D0') {throw 'Missing pinned libxposed API 102.0.0 AAR'}
    $out=Join-Path $PSScriptRoot ('build\apk-'+[guid]::NewGuid().ToString('N').Substring(0,8))
    New-Item -ItemType Directory -Force -Path "$out\classes","$out\dex","$out\api" | Out-Null
    Push-Location "$out\api"
    try {Invoke-BuildTool jar @('xf',$aar,'classes.jar')} finally {Pop-Location}
    $api="$out\api\classes.jar"
    & "$PSScriptRoot\native\build-native.ps1" -Tools $bt -OutputDir $out
    & "$PSScriptRoot\native\build-mina.ps1" -Ndk $Ndk
    & "$PSScriptRoot\native\build-analysis.ps1" -Ndk $Ndk
    Copy-Item -LiteralPath 'build/libanalysis.so' -Destination "$out/lib/arm64-v8a/libanalysis.so"
    Copy-Item -LiteralPath 'build/libmina.so' -Destination "$out/lib/arm64-v8a/libmina.so"
    Invoke-BuildTool python @('-B','portable/deps.py',"$bt/lib/apksigner.jar","$out/deps.jar")
    New-Item -ItemType Directory -Force -Path "$out/host","$out/hostdex","$out/gen/assets" | Out-Null
    Invoke-BuildTool javac @('--release','11','-encoding','UTF-8','-cp',$platform,'-d',"$out/host",'portable/KeyScopeHost.java','portable/HostScene.java')
    Invoke-BuildTool java @('-cp',"$bt/lib/d8.jar",'com.android.tools.r8.D8','--min-api','23','--lib',$platform,'--output',"$out/hostdex","$out/host/app/keyscope/host/KeyScopeHost.class","$out/host/app/keyscope/host/HostScene.class")
    Copy-Item "$out/hostdex/classes.dex" "$out/gen/assets/host.bin"
    $sources=@(Get-ChildItem src -Recurse -Filter '*.java' | ForEach-Object FullName)
    Invoke-BuildTool javac (@('--release','11','-encoding','UTF-8','-cp',"$platform;$api;$out/deps.jar",'-d',"$out\classes")+$sources)
    Invoke-BuildTool jar @('cf',"$out\app.jar",'-C',"$out\classes",'.')
    Invoke-BuildTool java @('-cp',"$bt\lib\d8.jar",'com.android.tools.r8.D8','--min-api','28','--lib',$platform,'--classpath',$api,'--output',"$out\dex","$out\app.jar","$out/deps.jar")
    Invoke-BuildTool "$bt\aapt2.exe" @('compile','--dir','res','-o',"$out\res.zip")
    Invoke-BuildTool "$bt\aapt2.exe" @('link','-o',"$out\raw.apk",'-I',$platform,'--manifest','AndroidManifest.xml','-A','assets',"$out\res.zip")
    Invoke-BuildTool jar @('uf',"$out\raw.apk",'-C',"$out\dex",'classes.dex','-C',"$out/gen",'assets','-C','metadata','META-INF')
    Invoke-BuildTool jar @('u0f',"$out\raw.apk",'-C',$out,'lib/arm64-v8a/libinsightscene.so','-C',$out,'lib/arm64-v8a/libmina.so','-C',$out,'lib/arm64-v8a/libanalysis.so')
    Invoke-BuildTool "$bt\zipalign.exe" @('-f','-P','16','4',"$out\raw.apk","$out\aligned.apk")
    $signer="$bt\lib\apksigner.jar"
    $apk="KeyScope-$version-debug.apk"
    $signOptions=@('--v4-signing-enabled','false','--out',"$out\signed.apk","$out\aligned.apk")
    Invoke-BuildTool java (@('-jar',$signer,'sign','--ks',"$env:USERPROFILE\.android\debug.keystore",'--ks-key-alias','androiddebugkey','--ks-pass','pass:android','--key-pass','pass:android')+$signOptions)
    Invoke-BuildTool java @('-jar',$signer,'verify','--verbose','--print-certs',"$out\signed.apk")
    Invoke-BuildTool "$bt\zipalign.exe" @('-c','-P','16','4',"$out\signed.apk")
    Invoke-BuildTool python @('-B','tests/check_apk.py',"$out\signed.apk")
    Copy-Item "$out\signed.apk" $apk -Force
    Get-FileHash $apk | Format-List
} finally {Pop-Location}
