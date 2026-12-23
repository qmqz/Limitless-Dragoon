"""Check picture: Meru in battle pose, then the field build with groups removed."""
import sys
from preview import *
from convert import load
import json
n=sys.argv[1]
fo,fa,bo,ba=load(n);b,t,dm=battle(n)
from convert import fixuv
bt=[(v,nn,fixuv(f)) for v,nn,f in bo]
def bounds(parts,k):
    W=np.concatenate([v@euler(k[i][:3]).T+k[i][3:] for i,(v,_,_) in enumerate(parts) if len(v)]);return W.min(0)-3,W.max(0)+2
E0=(np.zeros((0,3)),np.zeros((0,3)),[])
ims=[]
lo,hi=bounds(bt,ba[0]);
def R(parts,tex,dim,k,y,lo,hi,keep=(),alt=None):
    # battle units are larger: normalise
    s=(hi[1]-lo[1])/80;p=[(v/s,a,f) for v,a,f in parts];kk=k.astype(float).copy();kk[:,3:]/=s
    return render(p,tex,dim,kk,y,(420,620),lo/s,hi/s,keep,alt)
for y in(-300,2048-300):ims.append(R(bt,t,dm,ba[0],y,lo,hi))
c=current(n);keep=KEEP.get(n,());k=fa[0];lo,hi=bounds(fo,k)
for drop in [set(),*[set(json.loads(x)) for x in sys.argv[2:]]]:
    for y in(-300,2048-300):ims.append(R([E0 if i in drop else p for i,p in enumerate(b)],t,dm,k,y,lo,hi,keep,c[1:]))
s=Image.new('RGB',(420*len(ims),620))
for i,x in enumerate(ims):s.paste(x,(i*420,0))
s.save(root/'Battle to field/Review/check/parts.png')
