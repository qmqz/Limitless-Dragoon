"""Geometry and pictures for marking: camera, the game's own water strips, half-size plates."""
import struct,functools,zipfile,os
import numpy as np
from PIL import Image,ImageDraw,ImageFont
from plates import *
files=G/'files'; Z=G/'bundled-mods/WaterFX-v04.jar'
FILE={}
for l in zipfile.ZipFile(Z).read('seraphim/water/routes.txt').decode().splitlines():
    a=l.split(); FILE[int(a[0])]=int(a[1])
NAMES=zipfile.ZipFile(Z).namelist()
RDT=(files/'SUBMAP/NEWROOT.RDT').read_bytes()
def env(cut):
    idx=struct.unpack_from('<H',RDT,8*cut)[0]
    b=(files/f'SECT/DRGN{21+(idx>>13)}.BIN/{3*(idx&8191)+4}/0').read_bytes()
    v=np.array(struct.unpack_from('<3h',b,0),float); r=np.array(struct.unpack_from('<3h',b,8),float); h,rot=struct.unpack_from('<Hh',b,16)
    n=b[21]; L=T=9999; R=B=-9999
    for i in range(n):
        o=24+36*i
        if struct.unpack_from('<h',b,o+6)[0]==0x4e:
            x,y,w,hh=struct.unpack_from('<4h',b,o+8); u,t=struct.unpack_from('<2h',b,o+16)
            L=min(L,u);R=max(R,u+w);T=min(T,t);B=max(B,t+hh)
    d=r-v; pitch=np.degrees(np.arctan2(d[1],np.hypot(d[0],d[2])))
    return dict(h=h,rot=rot,pitch=round(float(pitch),2),w=R-L,ht=B-T)
def strips(cut,size):
    """The game's water faces drawn into a picture of this size (0..255)."""
    if cut not in FILE: return None
    e=env(cut); f=FILE[cut]; view=np.fromfile(files/f'SECT/DRGN0.BIN/{f+1}/1','<i2'); R=view[:9].reshape(3,3)/4096.; t=view[9:12]
    im=Image.new('L',size); d=ImageDraw.Draw(im); k=np.array(size)/(e['w'],e['ht'])
    with zipfile.ZipFile(Z) as z:
        for n in NAMES:
            if not n.startswith(f'seraphim/water/{f}-'): continue
            b=z.read(n); nv,nt=struct.unpack_from('>II',b); v=np.frombuffer(b,'>f4',8*nv,8).reshape(nv,8); ix=np.frombuffer(b,'>u2',3*nt,8+32*nv).reshape(-1,3)
            c=v[:,:3]@R.T+t
            uv=(c[:,:2]*e['h']/np.maximum(c[:,2:],1)+(e['w']/2,e['ht']/2))*k
            for q in ix:
                if (c[q,2]>10).all(): d.polygon([tuple(uv[i]) for i in q],fill=255)
    return im
@functools.lru_cache(4)
def half(cut):
    p=f'half{cut}.png'
    if not os.path.exists(p): bg(cut).convert('RGB').reduce(2).save(p,compress_level=1)
    return Image.open(p).convert('RGB')
def mark(cut,s=1000,overlay=None):
    im=half(cut).copy(); im.thumbnail((s,s)); a=np.asarray(im).astype(int)
    # lift dark scenes so shapes can be seen
    q=np.percentile(a,97); a=np.clip((a/255.)**(1 if q>150 else .6)*255,0,255).astype('u1'); im=Image.fromarray(a); d=ImageDraw.Draw(im,'RGBA')
    st=overlay if overlay is not None else strips(cut,im.size)
    if st is not None:
        from scipy import ndimage as nd
        m=np.asarray(st.resize(im.size))>127; e=m^nd.binary_erosion(m,iterations=1); b=np.asarray(im).copy(); b[e]=(255,0,0); im=Image.fromarray(b); d=ImageDraw.Draw(im,'RGBA')
    for i in range(0,1000,100):
        x=i*im.width/1000;y=i*im.height/1000
        d.line((x,0,x,im.height),fill=(255,255,0,70 if i%200 else 120)); d.line((0,y,im.width,y),fill=(255,255,0,70 if i%200 else 120))
        d.text((x+2,0),str(i),fill=(255,255,0)); d.text((0,y),str(i),fill=(255,255,0))
    d.text((40,12),f'CUT {cut}',fill=(255,60,255),font=ImageFont.load_default(26))
    return im
