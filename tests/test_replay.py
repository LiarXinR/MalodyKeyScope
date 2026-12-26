"""Cross-check the Android .mrv importer and OD simulation with the supplied desktop version."""
from pathlib import Path
import os,sys,struct,hashlib,subprocess
root=Path(__file__).resolve().parents[1]
sys.path.insert(0,str(next(root.parent.glob('MalodyV*v2.8.10'))))
from malody_insight.od_result import analyze_replay
def v(n):
    n&=(1<<64)-1
    return bytes([128|(n&127)])+v(n>>7) if n>=128 else bytes([n])
def field(k,x):
    if type(x)==float:return v(8*k+5)+struct.pack('<f',x)
    if type(x)==int:return v(8*k)+v(x)
    return v(8*k+2)+v(len(x))+x
frames=[]
def frame(t,*entries):
    frames.append(field(9,field(1,t)+field(2,len(frames))+b''.join(field(3,x) for x in entries)))
frame(-500)
frame(-900,field(1,1))
frame(-400,field(2,1))
notes=[]
for i in range(60):
    k=i%4
    t=1000+500*i
    ln=i%3==0
    end=t+200 if ln else t
    d=(i*17)%246-133
    notes.append(f'{k*128+64},0,{t},{128 if ln else 1},0,'+(str(end)+':0:0:0:0:' if ln else '0:0:0:0:'))
    frame(t+d,field(1,k),field(31,field(1,k)+field(3,1)))
    frame(max(t+d+20,end+(i*23)%123-65),field(2,k))
frame(32000)
work=root/'build'/'replay'
work.mkdir(parents=True,exist_ok=True)
p=work/'ref.osu'
p.write_bytes(('osu file format v14\n[General]\nMode:3\n[Metadata]\nTitle:T\nArtist:A\nCreator:C\nVersion:H\n[Difficulty]\nCircleSize:4\nOverallDifficulty:8\n[TimingPoints]\n0,500,4,2,0,100,1,0\n[HitObjects]\n'+'\n'.join(notes)).encode())
raw=field(5,hashlib.md5(p.read_bytes()).hexdigest().encode())+field(8,field(5,99999)+field(11,95.)+field(12,1234)+field(18,1.))+b''.join(frames)+field(10,field(1,1.25))
q=work/'ref.mrv'
q.write_bytes(raw)
ref=analyze_replay(p,raw,1.25)
gson=next((Path.home()/'.gradle/caches/modules-2/files-2.1/com.google.code.gson/gson/2.10.1').glob('*/*.jar'))
src=root/'src/app/keyscope/rhythm'
(work/'Chart.java').write_text((src/'Chart.java').read_text(encoding='utf8').replace('android.util.JsonReader','com.google.gson.stream.JsonReader'),encoding='utf8')
models='Patterns PatternShare Rework SunnyRanks LiveSections Azusa Calibration Roxy RoxyData Rating Replay Rejudge Options Mixed DanTrees ReplayStore ChartMatcher Review ImportFile ReplayPages ReplayFrames'.split()
subprocess.run(['javac','--release','11','-encoding','UTF-8','-cp',str(gson),'-d',str(work),str(work/'Chart.java'),*[src/(m+'.java') for m in models],root/'tests/ReplayCheck.java'],check=True)
def run():
    return subprocess.run(['java','-cp',str(work)+os.pathsep+str(gson),'app.keyscope.rhythm.ReplayCheck',q,p],capture_output=True,text=True,encoding='utf8',errors='replace')
proc=run()
assert proc.returncode==0,proc.stderr
rows=proc.stdout.splitlines()
assert len(rows)==202
for row,item in zip(rows,ref['results']+ref['results_no_tail']):
    score,acc,*counts=row.split()
    assert int(score)==item['score'] and abs(float(acc)-item['acc'])<1e-7 and list(map(int,counts))==list(item['judgements'].values()),(row,item)
for invalid in (raw[:-1],b'\x80'*11,raw.replace(frames[7],b'')):
    q.write_bytes(invalid)
    assert run().returncode!=0
q.write_bytes(raw)
print('PASS: Malody A-E / Pro boundaries and transport, large local replay, 60/120/144 FPS pacing, history, 8-entry LRU, same-chart comparison, audio clock, per-note timing, .mrv matching and pause, 202 OD / tail results against PC, rejected malformed and missing records')
