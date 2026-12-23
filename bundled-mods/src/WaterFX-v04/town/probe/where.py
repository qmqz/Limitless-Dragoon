"""where.py capture cut x0,y0,x1,y1 ... : screen boxes (0-1000) to plate boxes (0-1000), found by matching the picture"""
import sys,numpy as np
from scene import *
def fit(cap,cut):
    c=Image.open(cap).convert('L'); s=np.asarray(c.resize((552,270))).astype('f'); p=half(cut).convert('L'); best=None
    for w in np.arange(384,560,4 if 1 else 1)*1.0:
        pass
    x=np.flatnonzero(s.mean(0)>3); return c,x
def run(cap,cut,boxes):
    import scipy.signal as sg
    e=env(cut); C=Image.open(cap).convert('L'); W,H=C.size; k=H/240 # native pixel height
    best=None
    for pw in (e['w'],):
        for asp in (1.0,): 
            sx=W/ (W/k); q=half(cut).convert('L').resize((pw,e['ht'])); a=np.asarray(q).astype('f')
            for z in np.arange(.94,1.13,.01):
                s=np.asarray(C.resize((int(W/k*z),240))).astype('f')
                big=np.zeros((s.shape[0]+2*0,s.shape[1]),'f')+s
                f=lambda i:(i-i.mean())
                A=np.pad(f(a),((120,120),(120,120))); r=sg.fftconvolve(A,f(big)[::-1,::-1],mode='same'); y,x=np.unravel_index(r.argmax(),r.shape); v=r.max()/np.linalg.norm(f(big))
                if best is None or v>best[0]: best=(v,z,x-120-s.shape[1]/2,y-120-120,W/k*z)
    v,z,x0,y0,w=best; print(cut,'fit',round(z,2),round(x0),round(y0))
    for b in boxes:
        b=list(map(float,b.split(','))); print('  ',[round(v) for v in((x0+b[0]/1000*w)/e['w']*1000,(y0+b[1]/1000*240)/e['ht']*1000,(x0+b[2]/1000*w)/e['w']*1000,(y0+b[3]/1000*240)/e['ht']*1000)])
if __name__=='__main__': run(sys.argv[1],int(sys.argv[2]),sys.argv[3:])
