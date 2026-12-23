"""Fit battle parts onto the field rig. Finds local axis convention per part."""
import itertools,sys
import numpy as np
from scipy.spatial import cKDTree
from survey import *
B=lambda s:[int(x) for x in s.split()]
# semantic -> part index:        faL faR torso ftL ftR hdL hdR head hips shL shR uaL uaR thL thR
SEM='faL faR torso ftL ftR hdL hdR head hips shL shR uaL uaR thL thR'.split()
FIELD=dict(Dart=B('0 1 2 3 4 5 6 7 8 9 10 11 12 13 14'),Lavitz=B('0 1 2 3 4 5 6 7 8 9 10 11 12 13 14'),
 Shana=B('0 1 2 3 4 5 6 7 8 9 10 11 12 13 14'),Haschel=B('0 1 2 3 4 5 6 7 8 9 10 11 12 13 14'),
 Miranda=B('0 1 2 3 4 5 6 7 8 9 10 11 12 13 14'),Rose=B('0 1 2 3 4 7 8 9 10 11 12 13 14 15 16'),
 Albert=B('0 1 2 3 4 5 6 7 8 13 14 15 16 20 21'),Kongol=B('0 1 2 3 4 5 6 7 8 9 10 13 14 15 16'),
 Meru=B('10 11 1 2 3 4 5 6 26 12 13 24 25 20 21'))
BATTLE=dict(Dart=B('0 1 2 3 4 5 6 7 8 10 11 12 13 15 16'),Lavitz=B('0 1 2 4 5 6 7 8 9 10 11 12 13 14 15'),
 Shana=B('0 1 6 7 8 10 11 12 13 14 15 16 17 18 19'),Haschel=B('0 1 2 3 4 5 6 7 10 11 12 13 14 15 16'),
 Miranda=B('0 1 6 7 8 9 10 11 12 13 14 15 16 17 18'),Rose=B('0 1 2 5 6 8 9 10 11 12 13 14 15 16 17'),
 Albert=B('0 1 2 4 5 6 7 8 9 15 16 17 18 19 20'),Kongol=B('0 1 2 3 4 5 6 7 8 12 13 14 15 16 17'),
 Meru=B('0 1 2 3 4 6 7 8 12 15 16 17 18 19 20'))
EXTRA=dict(Rose={5:3,6:4},Albert={9:10,10:11,11:12,12:13},Kongol={11:10,12:11},
 Meru={0:5,7:9,8:10,9:11,22:13,23:14}) # field:battle
def euler(r):
    x,y,z=np.asarray(r)*np.pi/2048
    cx,sx,cy,sy,cz,sz=np.cos(x),np.sin(x),np.cos(y),np.sin(y),np.cos(z),np.sin(z)
    X=np.array([[1,0,0],[0,cx,-sx],[0,sx,cx]]);Y=np.array([[cy,0,sy],[0,1,0],[-sy,0,cy]]);Z=np.array([[cz,-sz,0],[sz,cz,0],[0,0,1]])
    return Z@Y@X
ROT=[]
for p in itertools.permutations(range(3)):
    for s in itertools.product((1,-1),repeat=3):
        m=np.zeros((3,3))
        for i in range(3):m[i,p[i]]=s[i]
        if np.linalg.det(m)>0:ROT.append(m)
def samples(part,n=700):
    v,_,f=part;t=[]
    for ids,*_ in f:
        t.append([v[k] for k in ids[:3]])
        if len(ids)==4:t.append([v[k] for k in ids[1:]])
    t=np.array(t);a=np.linalg.norm(np.cross(t[:,1]-t[:,0],t[:,2]-t[:,0]),axis=1)+1e-9
    r=np.random.default_rng(1);k=r.choice(len(t),n,p=a/a.sum());u=r.random((n,2));w=u.sum(1)>1;u[w]=1-u[w]
    return t[k,0]+u[:,:1]*(t[k,1]-t[k,0])+u[:,1:]*(t[k,2]-t[k,0])
def unit(p):
    lo,hi=p.min(0),p.max(0);return (p-(lo+hi)/2)/(hi-lo).max()
def match(f,b):
    F=unit(samples(f));B0=samples(b);tf=cKDTree(F);out=[]
    for i,q in enumerate(ROT):
        G=unit(B0@q.T);out.append((tf.query(G)[0].mean()+cKDTree(G).query(F)[0].mean(),i))
    return sorted(out)
def load(n):
    m,a=src[n];c=files/'characters'/n.lower()/'models/combat'
    return read(files/m),anim(files/a),read(c/'32'),anim(c/'0')
if __name__=='__main__':
    for n in src:
        fo,fa,bo,ba=load(n);print('\n'+n)
        for s,i,j in list(zip(SEM,FIELD[n],BATTLE[n]))+[('x',i,j) for i,j in EXTRA.get(n,{}).items()]:
            m=match(fo[i],bo[j]);q=ROT[m[0][1]]
            f=np.ptp(fo[i][0],axis=0);b=np.ptp(bo[j][0]@q.T,axis=0)
            print(f'{s:5} f{i:2} b{j:2}',' '.join(f'{x[0]:.3f}:{x[1]}' for x in m[:4]),'axes',(q@[1,2,3]).astype(int),'ratio',np.round(b/np.maximum(f,1),1))
