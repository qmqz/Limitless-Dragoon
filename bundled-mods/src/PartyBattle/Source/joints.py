"""How far each limb joint is out of line, in field units: disc model, our build, battle model scaled to field size. Offsets are across the limb, (right, down, back)."""
import sys
from convert import *
J=[('thigh-shin','th','sh'),('shin-foot','sh','ft'),('arm-forearm','ua','fa'),('forearm-hand','fa','hd')]
def end(parts,pose,i,j):
    A=parts[i][0]@euler(pose[i][:3]).T+pose[i][3:];B=parts[j][0]@euler(pose[j][:3]).T+pose[j][3:]
    return A,B
def off(parts,pose,I,a,b,foot):
    A,B=end(parts,pose,I[a],I[b])
    # limb direction: principal axis of the upper piece, pointing at the lower one
    c=A-A.mean(0);ax=np.linalg.svd(c,full_matrices=False)[2][0]
    if (B.mean(0)-A.mean(0))@ax<0:ax=-ax
    ta,tb=A@ax,B@ax;P=A[ta>ta.max()-.2*np.ptp(ta)];Q=B[tb<tb.min()+(.3 if foot else .25)*np.ptp(tb)]
    mid=lambda x:(x.min(0)+x.max(0))/2
    d=mid(Q)-mid(P);d-=ax*(d@ax);return d,ta.max()-tb.min()
if __name__=='__main__':
    for n in FIELD:
        fo,fa,bo,ba=load(n);p,*_=build(n);h=lambda parts,k:np.ptp(np.concatenate([parts[i][0]@euler(k[i][:3]).T+k[i][3:] for i in range(min(len(parts),len(k))) if len(parts[i][0])])[:,1])
        s=h(fo,fa[0])/h(bo,ba[0])
        for t,a,b in J:
            for l in'LR':
                A,B=SEM.index(a+l),SEM.index(b+l);g=t=='shin-foot'
                x,y,z=[off(q,k,I,A,B,g) for q,k,I in((fo,fa[0],FIELD[n]),(p,fa[0],FIELD[n]),(bo,ba[0],BATTLE[n]))]
                m=np.linalg.norm(y[0]);print(f'{n:8}{t:13}{l} disc {np.round(x[0],1)} lap {x[1]:.1f} | ours {np.round(y[0],1)} lap {y[1]:.1f} | battle {np.linalg.norm(z[0])*s:.1f} lap {z[1]*s:.1f}','<<<' if m>1.8 and m>np.linalg.norm(x[0])+.8 or y[1]<0 else '')
