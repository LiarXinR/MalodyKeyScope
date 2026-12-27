"""Offline APK/ELF checks, without connecting to an Android device."""
import zipfile,struct,sys
from pathlib import Path
root=Path(__file__).resolve().parents[1]
import xml.etree.ElementTree as ET
version=ET.parse(root/'AndroidManifest.xml').getroot().attrib['{http://schemas.android.com/apk/res/android}versionName']
build=ET.parse(root/'AndroidManifest.xml').getroot().attrib['{http://schemas.android.com/apk/res/android}versionCode']
assert f'int BUILD={build};' in (root/'src/app/keyscope/rhythm/GameHosts.java').read_text(encoding='utf8'), 'Sync GameHosts.BUILD with versionCode'
path=root/f'KeyScope-{version}-release.apk'
if len(sys.argv)==2: path=Path(sys.argv[1])
with zipfile.ZipFile(path) as z:
    assert z.testzip() is None
    assert z.read('META-INF/xposed/scope.list').strip()==b'me.mugzone.emiria'
    assert z.read('META-INF/xposed/native_init.list').strip()==b'libinsightscene.so'
    names=[n for n in z.namelist() if n.endswith('.so')]
    assert names==['lib/arm64-v8a/libinsightscene.so','lib/arm64-v8a/libmina.so','lib/arm64-v8a/libanalysis.so'],names
    assert z.getinfo(names[2]).compress_type==0 and b'Java_app_keyscope_rhythm_Analyser_run' in z.read(names[2])
    assert b'Leo_Black' in z.read('assets/ManiaMapAnalyser-LICENSE.txt')
    assert b'MiraiFx' in z.read('assets/ManiaLiveDan-LICENSE.txt')
    assert b'Bellard' in z.read('assets/QuickJS-LICENSE.txt')
    assert z.getinfo(names[1]).compress_type==0
    assert b'Java_app_keyscope_rhythm_Mixed_mina' in z.read(names[1])
    assert b'Etterna' in z.read('assets/Etterna-LICENSE.txt')
    assert z.getinfo(names[0]).compress_type==0
    data=z.read(names[0])
    assert b'KeyScopeHost' in z.read('assets/host.bin') and len(z.read('assets/host.bin'))<65536
    assert not any(n.lower().endswith(('.p12','.key','.jks','.keystore','.dpapi','.apk')) for n in z.namelist())
    import hashlib
    assert hashlib.sha256(z.read('assets/host.bin')).hexdigest() in (root/'src/app/keyscope/rhythm/GamePackage.java').read_text(encoding='utf8'), 'Register the new loader version before releasing'
    dex=z.read('classes.dex')
    for cls in ('ThemeColors','Sheet','PortableKey','SigningPanel','InstallTools','UpdateProvider','TransferProgress','BackupLibrary','Diagnostics','Issue','MigrationJob','GamePackage','GameBackup','TransferService','LocalSigner','UnityScene','Rework','SunnyRanks','ChartPaths','Dashboard','SettingsReceiver','Replay','Rejudge','Roxy','Azusa','Review','ReplayTimeline','ReplayScreen','ReplayPages'):
        assert ('Lapp/keyscope/rhythm/'+cls+';').encode() in dex,cls
    assert b'Lrikka/shizuku/ShizukuProvider;' in dex and b'Lcom/android/apksig/ApkSigner;' in dex
    assert b'readSelectedPath' in dex
    assert b'Lapp/keyscope/rhythm/GameSupport;' in dex and b'untested game build' not in dex
    assert b'unsupported game version' not in dex and b'canProbe' not in dex
    assert b'splitHud' in dex and b'DISABLE_REPLAY_DAN' in dex
    assert b'readerStatus' in dex and b'lastMatch' in dex
    assert 'res/mipmap-anydpi-v26/ic_launcher.xml' in z.namelist()
    assert not any(n.endswith('/headphones.png') for n in z.namelist())
    for density,side in zip(('mdpi','hdpi','xhdpi','xxhdpi','xxxhdpi'),(48,72,96,144,192)):
        for icon,pixels in (('ic_launcher',side),('launcher_art',side*3//2)):
            files=[n for n in z.namelist() if n.startswith('res/mipmap-'+density+'-') and n.endswith('/'+icon+'.png')]
            assert len(files)==1,(density,icon,files)
            assert struct.unpack_from('>II',z.read(files[0]),16)==(pixels,pixels),files[0]
    assert 'KeyScope 谱面分析'.encode('utf-8') in z.read('resources.arsc')
    assert z.read('META-INF/xposed/java_init.list').strip()==b'app.keyscope.rhythm.Entry'
    assert b'app.keyscope.rhythm' in dex
    for mode in ('跟随游玩小窗', '把选段当成新谱'):
        assert mode.encode('utf-8') in dex,mode
def unpack(f,off): return struct.unpack_from('<'+f,data,off)
assert data[:6]==b'\x7fELF\x02\x01' and unpack('HH',16)==(3,183)
ph,sh=unpack('QQ',32)
pe,pn,se,sn=unpack('HHHH',54)
for idx in range(pn):
    t,flags,offset,vaddr,paddr,size,mem,align=unpack('IIQQQQQQ',ph+pe*idx)
    if t==1:
        assert align>=16384 and offset%16384==vaddr%16384
        assert flags&3!=3,'writable executable segment'
    if t==0x6474e551: assert not flags&1
headers=[unpack('IIQQQQIIQQ',sh+i*se) for i in range(sn)]
def name(table,off):
    return data[headers[table][4]+off:].split(b'\0')[0].decode('ascii')
imports=set()
exports=set()
libs=[]
for _,t,_,_,start,size,strings,_,_,stride in headers:
    if t==11:
        for loc in range(start,start+size,stride):
            key,info,other,index=unpack('IBBH',loc)
            if key and info>>4 in (1,2):
                (exports if index else imports).add(name(strings,key))
    elif t==6:
        for loc in range(start,start+size,stride):
            tag,val=unpack('QQ',loc)
            if tag==1: libs.append(name(strings,val))
assert libs==['libdl.so'],libs
assert imports=={'dlopen','dlsym'},imports
assert exports=={'native_init'}|{'Java_app_keyscope_'+owner+'_'+method
    for owner in ('rhythm_UnityScene','host_HostScene')
    for method in ('readScene','readSelectedPath','readRate','readReplay','readReplayClock')},exports
print('PASS: ARM64, 16 KiB alignment, scene and selection readers, libdl imports, LSPosed scope and APK CRC')
