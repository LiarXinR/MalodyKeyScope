"""After compare.py, check the converted ONNX ensemble and auxiliary features."""
import sys,os,subprocess
from pathlib import Path
root=Path(__file__).resolve().parents[1]
pc=next(root.parent.glob('MalodyV*v2.8.10'))
sys.path[:0]=[str(root/'build/modeltools'),str(pc)]
import numpy as np,onnx
from onnx.reference import ReferenceEvaluator
from malody_insight._vendor.toolkit.algorithm.estimator.interlude import calculate_interlude_star
from malody_insight._vendor.toolkit.algorithm.estimator.azusa import compute_marathon_correction
from malody_insight._vendor.toolkit.algorithm.estimator.shared import js_fixed
work=root/'build/checks'
cp=str(work)+os.pathsep+str(next((Path.home()/'.gradle/caches/modules-2/files-2.1/com.google.code.gson/gson/2.10.1').glob('*/*.jar')))
subprocess.run(['javac','--release','11','-d',work,'-cp',cp,root/'tests/MixedCheck.java'],check=True)
files=[work/x for x in ['long_4.osu','dense_47.osu','dense_69.osu','dense_100.osu']]
x=np.random.default_rng(17).uniform(0,28,(150,10)).astype('float32')
out=subprocess.check_output(['java','-cp',cp,'app.keyscope.rhythm.MixedCheck',*files],input=''.join(' '.join(map(str,row))+'\n' for row in x),text=True).splitlines()
for f in files:
 for rate in [.5,1,1.37,2]:
  got=float(out.pop(0));ref=calculate_interlude_star(str(f),rate)
  assert abs(got-ref)<1e-5,(f,rate,got,ref)
model=onnx.load(str(next(pc.glob('malody_insight/**/dan_model.onnx'))))
ref=ReferenceEvaluator(model).run(None,{'X':x})[0].ravel()
for line,y,row in zip(out,ref,x,strict=True):
 p,m=map(float,line.split())
 expected=js_fixed(float(np.clip(y,1,20))+1,2)
 assert p==expected,(p,expected)
 features=dict(zip('Overall Stream Jumpstream Handstream Stamina JackSpeed Chordjack Technical'.split(),row))
 assert abs(m-compute_marathon_correction(433,features,12.5))<1e-7
print('PASS: 150 Companella ONNX and marathon comparisons, 16 Interlude comparisons')
