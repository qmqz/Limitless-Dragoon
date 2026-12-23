"""loop.py dir cut first n fade x0 y0 x1 y1 width out.gif : seamless loop, still parts frozen"""
import sys,numpy as np
from PIL import Image
from concurrent.futures import ThreadPoolExecutor
d,cut,first,n,k,x0,y0,x1,y1,w,out=sys.argv[1:]; first,n,k,w=map(int,(first,n,k,w)); x0,y0,x1,y1=map(float,(x0,y0,x1,y1))
def load(i):
    m=Image.open(f'{d}/cut{cut}-{i}.bmp').convert('RGB'); W,H=m.size; c=m.crop((int(x0*W),int(y0*H),int(x1*W),int(y1*H))); return np.asarray(c.resize((w,round(w*c.height/c.width)),Image.LANCZOS)).astype('f')
with ThreadPoolExecutor(6) as p: f=np.stack(list(p.map(load,range(first,first+n+k))))
lin=lambda a:(a/255)**2.2
r=[]
for i in range(n):
    if i<n-k: a=f[i+k]
    else:
        t=(i-(n-k)+1)/(k+1); t=t*t*(3-2*t); a=255*((1-t)*lin(f[i+k])+t*lin(f[i-(n-k)]))**(1/2.2)
    r.append(a)
r=np.stack(r); still=(r.max(0)-r.min(0)).max(-1)<6; r[:,still]=np.median(r[:,still],0)
jump=[np.abs(r[i]-r[(i+1)%n]).mean() for i in range(n)]; print('step mean %.3f max %.3f, wrap %.3f'%(np.mean(jump),np.max(jump),jump[-1]))
im=[Image.fromarray(a.clip(0,255).astype('u1')) for a in r]; pal=Image.fromarray(np.concatenate([np.asarray(im[j]) for j in(0,n//2)])).quantize(256,Image.MEDIANCUT)
q=[i.quantize(palette=pal,dither=Image.Dither.NONE) for i in im]; q[0].save(out,save_all=True,append_images=q[1:],duration=50,loop=0,optimize=False,disposal=1)
import os; print(os.path.getsize(out)/1e6,'MB',im[0].size); im[0].save('v0.png'); q[n//2].convert('RGB').save('v1.png')
