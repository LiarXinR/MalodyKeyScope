"""Build the native scene logic against a host-only simulated Unity API."""
import ctypes,os,subprocess,tempfile,time
from pathlib import Path
root=Path(__file__).resolve().parents[1]
bt=Path(os.environ['ANDROID_HOME'])/'build-tools/36.1.0'
os.environ['PATH']=str(bt)+os.pathsep+os.environ['PATH']
os.chdir(tempfile.mkdtemp(dir=root/'build'))
def run(*cmd): subprocess.run(cmd,check=True)
run(Path(os.environ['WINDIR'])/'Microsoft.NET/Framework/v4.0.30319/csc.exe','/nologo','/platform:x86','/out:EmitObject.exe',root/'native/EmitObject.cs')
selection=(root/'native/selection.h').read_text()+'''
static int sampleRate,sampleRules;
static Ref makeString(Ref env,const unsigned short *s,int n){
    if(n==4 && s[0]=='S' && s[3]=='n')return ex1;
    if(active>=81 && active<=86 && n>32) {
        sampleRate=0;
        for(int j=33;j<n && s[j]>='0' && s[j]<='9';j++)sampleRate=sampleRate*10+s[j]-'0';
        const char *expected=active==81?",100,1234,0":active==82?",100,7100,0":
            active==83?",100,300,0":",100,-100000000,0";
        int i=0;
        while(expected[i] && i+32<n && s[i+32]==expected[i])i++;
        int at=32;
        for(int sep=0;sep<4;sep++){while(at<n && s[at]!=',')at++;at++;}
        sampleRules=0;
        while(at<n)sampleRules=sampleRules*10+s[at++]-'0';
        if(!expected[i] && (i+32==n || s[i+32]==','))return ex1;
        return 0;
    }
    if(n==44 && s[1]=='a' && s[33]=='/')return s[0]=='@'?ex1:(s[0]=='?'?ex2:0);
    if(n==54 && s[32]=='/' && s[37]=='4' && s[43]=='/' && s[53]=='4')return ex1;
    if(n==7 && s[0]==10 && s[1]=='a' && s[2]==10 && s[3]=='2') return ex2;
    if(n!=8 || s[6]!=10 || s[7]!=10) return 0;
    return s[2]=='1'?ex1:(s[2]=='2'?ex2:0);
}
ENTRY int fixture_rate(int scene,int mask,int turbo){
    active=scene;
    chosenMask=mask;
    turboEnabled=turbo!=0;
    audioSpeed=turboEnabled?(float)turbo/100.0f:1.0f;
    if(scene==15)return Java_app_keyscope_rhythm_UnityScene_readRate(0,0);
    JavaStrings functions;
    functions.NewString=makeString;
    JavaStrings *ptr=&functions;
    sampleRate=-1;
    if(scene==82)Java_app_keyscope_rhythm_UnityScene_readReplayClock(&ptr,0);
    else Java_app_keyscope_rhythm_UnityScene_readSelectedPath(&ptr,0,PLAYING);
    return sampleRate;
}
ENTRY int fixture_rules(int scene,int level,int pro,int mask){
    ruleLevel=level;rulePro=pro;sampleRules=-1;
    fixture_rate(scene,mask,100);
    return sampleRules;
}
ENTRY int fixture_selection(int id){
    active=id;
    if(id>=1000) {
        chosenMask=id-1000;
        audioSpeed=id>1100?(float)(id-1100)/100.0f:0;
        turboEnabled=audioSpeed!=0;
        return Java_app_keyscope_rhythm_UnityScene_readRate(0,0);
    }
    JavaStrings functions;
    functions.NewString=makeString;
    JavaStrings *ptr=&functions;
    if(id>=90&&id<=94)
        return Java_app_keyscope_rhythm_UnityScene_readSelectedPath(&ptr,0,id==94?2000007:2000004)==ex1;
    Ref value=id>=82 && id<=86?Java_app_keyscope_rhythm_UnityScene_readReplayClock(&ptr,0):
        Java_app_keyscope_rhythm_UnityScene_readSelectedPath(&ptr,0,id==81?PLAYING:id==71||id==72?ROOM:id==37?RESULTS:id==73?REPLAY:SELECTED);
    return value==ex1?1:(value==ex2?2:0);
}
'''
Path('fixture.rs').write_text('#define SCENE_TEST 1\n'+(root/'native/scene.c').read_text().replace('#include "scene_fixture.h"',(root/'tests/scene_fixture.h').read_text())+'\n'+selection,encoding='ascii')
for p in ['ir/bc32','ir/bc64']: Path(p).mkdir(parents=True)
run(bt/'llvm-rs-cc.exe','-target-api','28','-I',bt/'renderscript/include','-I',bt/'renderscript/clang-include','-emit-llvm','-o','ir','fixture.rs')
ir=Path('ir/bc64/fixture.ll').read_text()
jni='Java_app_keyscope_rhythm_UnityScene_readScene'
ir=ir.replace('aarch64-none-linux-gnueabi','x86_64-pc-windows-msvc')
for f in (jni,'fixture_case','fixture_selection','fixture_rules','fixture_rate'):
    ir=ir.replace('define internal i32 @'+f,'define i32 @'+f)
Path('fixture.ll').write_text(ir,encoding='ascii')
run(str(Path.cwd()/'EmitObject.exe'),'fixture.ll','fixture.obj','fixture')
run(bt/'lld.exe','-flavor','link','/dll','/noentry','/machine:x64','/out:fixture.dll','/export:fixture_case','/export:fixture_selection','/export:fixture_rate','/export:fixture_rules','/export:'+jni,'fixture.obj')
for attempt in range(20):
    try:
        dll=ctypes.CDLL(str(Path.cwd()/'fixture.dll'))
        break
    except FileNotFoundError:
        if attempt==19: raise
        time.sleep(.15)
read=getattr(dll,jni)
assert read(None,None)==-2
for state,want in [(42,4),(15,1),(98,1),(81,2),(81,2),(37,3),(15,1),(993,0),(-1,-6)]:
    dll.fixture_case(state)
    got=read(None,None)
    assert got==want,(state,got,want)
print('PASS: native discovery, home, song, inventory, play, retry, result, return, unknown, exception')

assert [dll.fixture_selection(i) for i in (15,98,0,15,99,71,72,71,37)]==[1,2,0,1,2,1,2,1,1]
print('PASS: Protocol.dll room selection, missing chart, download completion and verified result key')
dll.fixture_case(71)
assert read(None,None)==5
dll.fixture_case(72)
assert read(None,None)==6
assert [dll.fixture_selection(i) for i in (90,91,92,93,94,90)]==[1,0,0,0,0,1]
print('PASS: live Key skin directory, absent instance, exception, wrong signature, wrong key count and recovery')
assert dll.fixture_selection(73)==1
assert [dll.fixture_selection(i) for i in (81,81,73,81)]==[1,1,1,1]
assert [dll.fixture_selection(i) for i in (82,82,83,84,85,86,73,81)]==[1,1,1,1,0,1,1,1]
print('PASS: replay clock, rewind, missing/wrong clock, missing scene player, settlement, return to play')
print('PASS: live chart clock from latest record, resume after replay')
print("PASS: replay scene and identity from playback's own ChartPlayer")
print('PASS: simulated visible selection, changed difficulty, invisible panel and return')
for mask,base in [(16,80),(4,150),(8,120),(0,100)]:
    for turbo in [100,137,75,0,100,0]:
        for scene in [81,82,15]:
            got=dll.fixture_rate(scene,mask,turbo)
            want=(-turbo if scene==15 else turbo) if turbo else base
            assert got==want,(scene,mask,turbo,got,want)
            mirrored=dll.fixture_rate(scene,mask|128,turbo)
            expected=want if scene!=15 else (1 if want>0 else -1)*(abs(want)|4096)
            assert mirrored==expected,(scene,mask,turbo,mirrored,expected)
print('PASS: Flip follows the enum in selection with and without Turbo, live clocks keep plain rates')
print('PASS: Turbo overrides fixed mods even at 1.00x, including play, replay and selection')
# fixture_selection uses id-1000 for the mask and id-1100 for Turbo.
# Thus 1237 has Flip (237 & 128) as well as Turbo 1.37x. Check both fields.
codes=[dll.fixture_selection(i) for i in (1000,1004,1008,1016,1012,1237,2500)]
assert [(abs(n)&~0x1000)*(-1 if n<0 else 1) for n in codes]==[100,150,120,80,150,-137,0]
assert [bool(abs(n)&0x1000) for n in codes]==[False,False,False,False,False,True,False]
print('PASS: field-only Android references, fixed mods, precedence, Turbo and invalid rate')

for level in range(5):
    for pro in [0,1]:
        for mask in [0,8,64,64|8]:
            assert dll.fixture_rules(81,level,pro,mask)==level+1+5*pro+(16 if mask&64 else 0)
            assert dll.fixture_rules(82,level,pro,mask)==5+5*pro+16
print('PASS: A-E, Pro, Const independent of Turbo, replay uses recorded settings')
