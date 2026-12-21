"""Regenerate the compact read-only Companella trees using onnx 1.17."""
from pathlib import Path
import onnx,base64,struct,textwrap
from onnx.helper import get_attribute_value
root=Path(__file__).resolve().parents[1]
model=next(root.parent.glob('MalodyV*/malody_insight/_vendor/toolkit/algorithm/estimator/dan_model.onnx'))
g=onnx.load(str(model)).graph
assert len(g.node)==1 and g.node[0].op_type=='TreeEnsembleRegressor'
a={x.name:get_attribute_value(x) for x in g.node[0].attribute}
assert a['post_transform']==b'NONE' and a['n_targets']==1
def rows(group,*fields):
 return zip(*(a[group+'_'+f] for f in fields),strict=True)
leaf={(t,i):w for t,i,w in rows('target','treeids','nodeids','weights')}
raw=bytearray(struct.pack('>f',a['base_values'][0]))
nodes=list(rows('nodes','treeids','nodeids','featureids','truenodeids','falsenodeids','values','modes'))
for t in range(max(a['nodes_treeids'])+1):
 tree=sorted(n for n in nodes if n[0]==t)
 raw.append(len(tree))
 for j,(_,i,k,y,n,v,mode) in enumerate(tree):
  assert i==j and mode in (b'LEAF',b'BRANCH_LEQ') and k<10 and max(y,n)<len(tree)
  if mode==b'LEAF':k=255;v=leaf[t,i]
  raw.extend(struct.pack('>BBBf',k,y,n,v))
code='''package app.keyscope.rhythm;

// Generated from the supplied dan_model.onnx by tests/export_model.py.
final class DanTrees {
    static final String[] DATA={
'''
for chunk in textwrap.wrap(base64.b64encode(raw).decode(),2048):
 code+='        "'+chunk+'",\n'
(root/'src/app/keyscope/rhythm/DanTrees.java').write_text(code+'    };\n}\n',encoding='utf8')
