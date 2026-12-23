import sys,numpy as np
from bake import *
def hidden(cut,size):
    """Where a foreground piece shows something other than the plate behind it: the plate's water is not seen there."""
    W,H=size; p=np.asarray(half(cut)).astype(int); h=np.zeros((H,W),bool)
    for f in fgs(cut):
        q=np.asarray(f.resize((W,H),Image.BOX)).astype(int); h|=(q[...,3]>128)&(np.abs(nd.uniform_filter((q[...,:3]-p).astype('f'),(5,5,0))).max(2)>14)
    return nd.binary_opening(h,iterations=1)
def go(c):
    try:
        m=np.asarray(Image.open(f'baked/{c}-mask.png')); r=open(f'baked/{c}.row').read().split(); x0,y0,x1,y1=map(int,r[4:8]); W,H=int(r[2]),int(r[3])
        w=m[...,0]>127; h=hidden(c,(W,H))[y0:y1,x0:x1]; return c,round(100*(w&h).sum()/w.sum(),1)
    except Exception as e: return c,repr(e)
if __name__=='__main__':
    from concurrent.futures import ProcessPoolExecutor
    with ProcessPoolExecutor(6) as p: print(sorted([r for r in p.map(go,list(parse('marks.txt'))) if r[1]!=0],key=lambda r:-r[1] if not isinstance(r[1],str) else -999))
