"""Leg close-ups for any character: battle pose, disc field model, our build. python Source/knees.py Dart [frame] [anim frame source]"""
import sys
from preview import *
from convert import load,fixuv,FIELD,BATTLE,SEM
def legs(n,parts,k,ids,tex,dim,y,size=(420,520),keep=(),alt=None):
    W=np.concatenate([parts[i][0]@euler(k[i][:3]).T+k[i][3:] for i in ids if len(parts[i][0])]);lo,hi=W.min(0),W.max(0)
    s=(hi[1]-lo[1])/80;kk=k.astype(float).copy();kk[:,3:]/=s;E0=(np.zeros((0,3)),np.zeros((0,3)),[])
    p=[(v/s,a,f) if i in ids else E0 for i,(v,a,f) in enumerate(parts)]
    return render(p,tex,dim,kk,y,size,lo/s-3,hi/s+3,keep,alt)
def row(n,fr=0):
    fo,fa,bo,ba=load(n);b,t,dm=battle(n);b=b[:len(fo)];bt=[(v,nn,fixuv(f)) for v,nn,f in bo];ims=[]
    F=[FIELD[n][SEM.index(s)] for s in('thL','thR','shL','shR','ftL','ftR','hips')];B=[BATTLE[n][SEM.index(s)] for s in('thL','thR','shL','shR','ftL','ftR','hips')]
    for y in(0,-300,1024,2048):ims.append(legs(n,bt,ba[0],B,t,dm,y))
    for y in(0,-300,1024,2048):ims.append(legs(n,b,fa[fr],F,t,dm,y))
    return ims
if __name__=='__main__':
    N=sys.argv[1].split(',');R=[row(n,int(sys.argv[2]) if len(sys.argv)>2 else 0) for n in N]
    s=Image.new('RGB',(420*8,520*len(R)))
    for j,r in enumerate(R):
        for i,x in enumerate(r):s.paste(x,(i*420,j*520))
    s.save(root/'Battle to field/Review/check/knees2.png')
