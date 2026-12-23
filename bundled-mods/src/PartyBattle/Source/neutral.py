"""Local axis convention from the poses: field standing frame, battle rig family. Compared to the shape match."""
from align import *
L,T,H=[np.rint(euler(v)) for v in((3072,0,1024),(1024,0,3072),(3072,1024,1024))]
YB={'Lavitz','Shana','Rose','Haschel','Kongol'}
def snap(m):return max(range(24),key=lambda i:np.trace(ROT[i].T@m))
if __name__=='__main__':
    for n in src:
        fo,fa,bo,ba=load(n);print('\n'+n)
        # Yaw of the whole actor in the battle idle from the hips
        for s,i,j in zip(SEM,FIELD[n],BATTLE[n]):
            N=snap(np.mean([euler(k[i][:3]) for k in fa],0)); Bn=snap(euler(ba[0][j][:3]))
            tr=sorted((-np.trace(ROT[a].T@euler(fa[0][i][:3])),a) for a in range(24))
            m=match(fo[i],bo[j])
            axis=lambda R:' '.join('%5.1f'%x for x in R.ravel())
            q=snap(ROT[N].T@ROT[Bn])
            print(f'{s:5} field~{N:2}({-tr[0][0]:.1f},{tr[1][1]}:{-tr[1][0]:.1f}) battle~{Bn:2} pose Q {q:2} shape',' '.join(f'{x[1]}:{x[0]:.3f}' for x in m[:3]), 'pose Q as shape %.3f'%dict((b,a) for a,b in m)[q])
