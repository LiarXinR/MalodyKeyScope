"""Use the supplied v2.8.10 implementation as an oracle. No game or network."""
import json, math, os, random, subprocess, sys, bisect
from pathlib import Path
root=Path(__file__).resolve().parents[1]
pc=next(root.parent.glob("MalodyV*v2.8.10"))
sys.path.insert(0,str(pc))
from malody_insight.engine import prepare_chart_bytes
from malody_insight.basic_patterns import analyze_basic_coverage
from malody_insight.tempo import bpm_profile
from malody_insight._vendor.toolkit.algorithm.estimator.sunny import est_diff
from malody_insight._vendor.toolkit.algorithm.rework.xxy_algorithm import calculate as sunny
from malody_insight._vendor.toolkit.algorithm.estimator.azusa import estimate_azusa_result
from malody_insight._vendor.toolkit.algorithm.estimator.daniel import estimate_daniel_result
from malody_insight._vendor.toolkit.algorithm.estimator.sunny import estimate_sunny_result
from malody_insight._vendor.toolkit.algorithm.estimator.roxy import run_roxy_estimator_from_text
from malody_insight._vendor.toolkit.algorithm.estimator.mixed import estimate_mixed_result
os.chdir(root)
work=root/'build'/'checks'
work.mkdir(exist_ok=True,parents=True)
# Android JsonReader shares its streaming API with Gson. Only swap the import for JVM runs.
gson=next((Path.home()/'.gradle/caches/modules-2/files-2.1/com.google.code.gson/gson/2.10.1').glob('*/*.jar'))
src=root/'src/app/keyscope/rhythm'
(work/'Chart.java').write_text((src/'Chart.java').read_text(encoding='utf8').replace('android.util.JsonReader','com.google.gson.stream.JsonReader'),encoding='utf8')
models=['Patterns','Rework','SunnyRanks','Azusa','Calibration','Roxy','RoxyData','Rating','Mixed','DanTrees']
subprocess.run(['javac','--release','11','-encoding','UTF-8','-cp',str(gson),'-d',str(work),str(work/'Chart.java'),*[src/(m+'.java') for m in models],'tests/Check.java'],check=True)
subprocess.run(['javac','--release','11','-encoding','UTF-8','-cp',str(work)+os.pathsep+str(gson),'-d',str(work),str(src/'Selection.java'),str(src/'Difficulty.java'),'tests/SelectionTest.java'],check=True)
subprocess.run(['java','-cp',str(work)+os.pathsep+str(gson),'app.keyscope.rhythm.SelectionTest'],check=True)
rng=random.Random(1042)
files=[]
def fixture(name,content):
    p=work/name
    p.write_text(content,encoding='utf8')
    files.append(p)
for keys in (4,6,7):
    for style in range(8):
        lines=['osu file format v14','','[General]','Mode: 3','AudioFilename: silent.ogg','','[Metadata]','Title: Test','Version: Pattern','Creator: AI','Artist: Fixture','','[Difficulty]',f'CircleSize: {keys}','OverallDifficulty: 8','','[TimingPoints]','-300,500,4,2,0,100,1,0','2000,-50,4,2,0,100,0,0','3500,400,4,2,0,100,1,0','35000,900,4,2,0,100,1,0','','[HitObjects]']
        t=0
        for i in range(100):
            t+=rng.choice([100,125,125,150]) if style%2 else 125
            cols=([i%3] if style<2 else [0,1] if style<4 else
                  [0,1] if style==4 and i%2 else [2,3] if style==4 else
                  rng.sample(range(keys),rng.randint(1,keys)))
            for col in cols:
                hold=style==7 and rng.random()<.3
                lines.append(f'{int((col+.5)*512/keys)},192,{t},{128 if hold else 1},0,'+(f'{t+55}:' if hold else '')+'0:0:0:0:')
        fixture(f'{keys}_{style}.osu','\n'.join(lines)+'\n')
mc={'meta':{'mode':0,'mode_ext':{'column':4},'creator':'Demo','version':'4K · Preview','song':{'title':'Blue Shift','artist':'Insight'}},
    'time':[{'beat':[0,0,1],'bpm':120},{'beat':[8,0,1],'bpm':150}],
    'note':[{'type':1,'sound':'preview.ogg','offset':272,'beat':[0,0,1]}]}
for i in range(80):
    for col in ([i%3] if i<24 else [0,1] if i<40 or i%2 else [2,3]):
        n={'beat':[i//4,i%4,4],'column':col}
        if i%9==0: n['endbeat']=[i//4,i%4*2+1,8]
        mc['note'].append(n)
fixture('preview.mc',json.dumps(mc))
# Non-uniform chords, empty lanes, long overlapping holds on separate lanes
# and fractional OD. One longer song tests the full reference windows.
for keys in (1,2,3,4,5,6,7,8,9,10):
    text='\n'.join(lines[:lines.index('[HitObjects]')+1]).replace('CircleSize: 7',f'CircleSize: {keys}').replace('OverallDifficulty: 8',f'OverallDifficulty: {4.3+keys*.5:.1f}')
    free=[0]*keys
    clock=650
    for i in range(1550 if keys==4 else 160):
        clock+=rng.choice([57,78,95,102,110,112,115,127,187])
        for k in rng.sample(range(keys),rng.randint(1,min(keys,4))):
            if free[k]>=clock or (keys==7 and k in (0,3)): continue
            hold=rng.random()<.34
            free[k]=clock+(rng.choice([72,150,322,873,1555]) if hold else 0)
            text+=f'\n{int((k+.5)*512/keys)},192,{clock},{128 if hold else 1},0,'+(f'{free[k]}:' if hold else '')+'0:0:0:0:'
    fixture(f'long_{keys}.osu',text+'\n')

for interval in (47,69,100):
    text='\n'.join(lines[:lines.index('[HitObjects]')+1]).replace('CircleSize: 7','CircleSize: 4')
    clock=800
    for i in range(1120):
        clock+=interval+rng.choice([-2,0,0,2])
        for col in sorted(rng.sample(range(4),rng.choice([1,1,2,2,3]))):
            text+=f'\n{64+col*128},192,{clock},1,0,0:0:0:0:'
    fixture(f'dense_{interval}.osu',text+'\n')
fixture('nonkey.bad','{"meta":{"mode":1}}')
fixture('invalid.bad','[General]\nMode:0\n[HitObjects]\n100,192,0,1,0,0:0:0:0:')
fixture('denominator.bad',json.dumps(mc).replace('[0, 0, 1]','[0, 0, 0]'))
fixture('oversize.bad','x'*(4*1024*1024+1))
actual=subprocess.check_output(['java','-cp',str(work)+os.pathsep+str(gson),'app.keyscope.rhythm.Check',*map(str,files)],text=True).splitlines()
valid=[p for p in files if p.suffix!='.bad']
assert len(actual)==len(valid)
for path,line in zip(valid,actual):
    chart,data,_=prepare_chart_bytes(path.read_bytes(),path.suffix)
    target=work/'normalized.osu'
    target.write_bytes(data)
    t=sorted(map(float,chart.note_starts))
    end=float(max(chart.note_ends))
    bpm=bpm_profile(data,t[0],end,1)
    def peak(rate): return max(bisect.bisect_left(t,x+1000*rate)-bisect.bisect_left(t,x) for x in t)
    expect=[chart.column_count,len(t),sum(bool(x&128) for x in chart.note_types),end-t[0],bpm['min'],bpm['max'],bpm['dominant'],peak(1),peak(1.5)]
    expect.extend(x['coverage_ratio'] for x in analyze_basic_coverage(target))
    expect.extend(sunny(str(target),rate,chart=chart)[0] for rate in (.8,1,1.2,1.5))
    if chart.column_count==4:
        for rate in (.8,1,1.2,1.5):
            dn=estimate_daniel_result(str(target),rate,chart=chart)
            sn=estimate_sunny_result(str(target),rate,chart=chart)
            az=estimate_azusa_result(str(target),rate,sunny_result=sn,daniel_result=dn,chart=chart)
            ro=run_roxy_estimator_from_text(data.decode('utf-8-sig'),rate)
            mix=estimate_mixed_result(str(target),rate,None,None,sn,chart=chart)
            expect.extend([dn['star'],az['star'] if az.get('numericDifficulty') is not None else -1,ro['star'] if math.isfinite(ro.get('star') or math.nan) else -1, mix['star']])
    numbers,_,grade=line.partition('|')
    if chart.column_count in (4,6,7):
        wanted=est_diff(expect[14],chart.get_LN_ratio(),chart.column_count).replace(" || "," / ")
        assert grade==wanted,(path,grade,wanted)
    values=list(map(float,numbers.split()))
    assert len(values)==len(expect) and all(math.isclose(a,b,abs_tol=5.01e-5 if i>=17 and (i-17)%4==3 else 1e-7) for i,(a,b) in enumerate(zip(values,expect))),(path,values,expect)
print(f'PASS: {len(valid)} charts x 17 metrics, 4K Daniel/Azusa/Roxy/Mixed core x 4 rates, {len(files)-len(valid)} rejected inputs')
