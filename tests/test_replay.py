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
models='LaneAcc Patterns PatternShare Rework SunnyRanks LiveSections Azusa Calibration Roxy RoxyData Rating Replay Rejudge Options Mixed DanTrees ReplayStore ChartMatcher Review ImportFile ReplayPages ReplayFrames'.split()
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
# A countdown may restart after touch positions, before any key or judgement.
def row(i,t,*entries):
    return field(9,field(1,t)+field(2,i)+b''.join(field(3,e) for e in entries))
touch=field(21,b'')
def countdown(*prefix):
    start=row(0,101,touch,*prefix)+row(1,-1852,field(1,1),field(32,0),touch)+row(2,104,field(2,1))
    q.write_bytes(raw.replace(b''.join(frames[:3]),start))
    return subprocess.run(['java','-cp',str(work)+os.pathsep+str(gson),'app.keyscope.rhythm.ReplayCheck',q,p,'countdown'],capture_output=True)
good=countdown()
assert good.returncode==0,good.stderr
for prefix in [(field(41,1),),(field(31,field(3,2)),)]:
    bad=countdown(*prefix)
    assert bad.returncode!=0 and b'java.io.IOException' in bad.stderr,bad.stderr
# Compare every input, timing and release against the same play without a pause.
def down(k):return field(1,k)
def up(k):return field(2,k)
def hit(k,timing=2):return field(31,field(1,k)+field(2,1)+field(3,timing))
def pause_case(name,actual,expected=None,pauses=1):
    def save(path,events):
        data=b''.join(row(i,t,*cells) for i,(t,*cells) in enumerate(events))
        path.write_bytes(raw.replace(b''.join(frames),data))
    baseline=work/'continuous.mrv'
    save(baseline,normal if expected is None else expected)
    save(q,actual)
    result=subprocess.run(['java','-cp',str(work)+os.pathsep+str(gson),'app.keyscope.rhythm.ReplayCheck',
                           q,p,'pause',baseline,str(pauses)],capture_output=True)
    if expected is None:
        assert result.returncode!=0 and b'java.io.IOException' in result.stderr,(name,result.stderr)
    else:
        assert result.returncode==0,(name,result.stderr)
# First LN is on lane 0 from 1000 to 1200 ms. Keep remaining chart events unchanged.
rest=[]
for i in range(1,60):
    k=i%4
    t=1000+500*i
    rest.extend([(t,down(k),hit(k)),(t+(200 if i%3==0 else 25),up(k))])
head=[(1000,down(0),hit(0)),(1060,touch)]
tail=[(1080,hit(0,128)),(1200,up(0),hit(0,2048))]+rest
normal=head+tail
pause_case('touch in countdown',normal[:4]+[(1300,touch),(250,touch),(900,touch),(1300,touch)]+rest,normal)
pause_case('preserve prelude keys',[(101,touch,down(1),up(1)),(-1852,down(1),touch),(104,up(1))]+normal,
           [(101,down(1),up(1))]+normal)
pause_case('keep held LN',head+[(200,touch),(1055,touch)]+tail,normal)
pause_case('re-grip on boundary',head+[(200,up(0)),(1060,down(0))]+tail,normal)
pause_case('carry chord independently',[(1000,down(0),hit(0),down(3)),(1060,touch),
           (100,up(3),up(0)),(1060,down(0))]+tail,
           [(1000,down(0),hit(0),down(3)),(1060,up(3))]+tail)
pause_case('re-grip LN and ignore spare key',head+[(200,up(0),touch),(900,down(0),down(2)),(1061,up(2))]+tail,normal)
pause_case('new press after countdown release',normal[:4]+[(1300,touch),(900,down(1)),
           (1500,up(1),down(1),hit(1))]+rest[1:],normal)
pause_case('second pause',head+[(200,touch),(1061,touch),(400,up(0)),(1000,down(0))]+tail,normal,2)
pause_case('drop LN',head+[(200,up(0)),(900,touch),(1070,touch)]+rest,
           head+[(1060,up(0))]+rest)
pause_case('repeated taps in countdown',normal[:4]+[(1300,touch),(200,touch)]+
           [(t,down(k),touch,up(k)) for t in range(220,1250,35) for k in range(4)]+
           [(1300,touch)]+rest,normal)
pause_case('touches while frozen',normal[:4]+[(1300,touch)]*12+[(500,touch),(1300,touch)]+rest,normal)
pause_case('early scored head at resume',normal[:4]+[(1560,touch),(200,touch),
           (1500,down(1),hit(1),field(41,1020))]+rest[1:],normal)
pause_case('unmatched near-edge score',normal[:4]+[(1560,touch),(200,touch),
           (1500,hit(1),field(41,1020))]+rest[1:])
pause_case('wrong lane near-edge score',normal[:4]+[(1560,touch),(200,touch),
           (1500,down(2),hit(1),field(41,1020))]+rest[1:])
pause_case('score in rewind',head+[(200,field(41,1))]+tail)
pause_case('judgement in rewind',head+[(200,hit(0,128))]+tail)
pause_case('unfinished rewind',normal+[(1000,touch)])
pause_case('stray countdown key judged',head+[(300,down(2)),(1070,hit(2,128))]+tail)
for invalid in (raw[:-1],b'\x80'*11,raw.replace(frames[7],b'')):
    q.write_bytes(invalid)
    assert run().returncode!=0
q.write_bytes(raw)
print('PASS: Malody A-E / Pro boundaries and transport, large local replay, 30/60/90/120/144 FPS pacing, history, 8-entry LRU, same-chart comparison, audio clock, per-note timing, .mrv matching, pause touches and LN re-grips, 202 OD / tail results against PC, rejected malformed and missing records')
