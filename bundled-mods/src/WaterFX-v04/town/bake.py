"""Bake a scene's water: marks -> mask (colour-refined) and mirror image. See marks.txt for the hand marks."""
import sys,os
import numpy as np
from PIL import Image,ImageDraw
from scipy import ndimage as nd
from scene import *
def parse(path):
    """`cut key=value...` starts a scene; `+`water `-`never `~`ground/foreground that casts no reflection `s`sky `d`water that only moves (deep or murky, nothing to mirror), then x,y points (0-1000)"""
    M={};cur=None
    for l in open(path):
        l=l.split('#')[0].split()
        if not l: continue
        if l[0].isdigit() and l[1:] and l[1].startswith('like='): M[int(l[0])]={**M[int(l[1][5:])]}; M[int(l[0])]['opt']={**M[int(l[0])]['opt'],**dict(a.split('=') for a in l[2:])}
        elif l[0].isdigit(): cur=M[int(l[0])]={'+':[],'-':[],'~':[],'s':[],'d':[],'opt':dict(a.split('=') for a in l[1:])}
        else: cur[l[0]].append([tuple(map(float,q.split(','))) for q in l[1:]])
    return M
def draw(polys,size):
    im=Image.new('L',size); d=ImageDraw.Draw(im)
    for q in polys: d.polygon([(x*size[0]/1000,y*size[1]/1000) for x,y in q],fill=255)
    return np.asarray(im)>0
def refine(im,rough,never,o):
    """Colour model of the marked water against its surroundings decides the exact edge."""
    k=2; small=im.reduce(k); a=nd.gaussian_filter(np.asarray(small).astype('f'),(1,1,0)); H,W=a.shape[:2]
    r=np.asarray(Image.fromarray(rough).resize((W,H)))>0; nv=np.asarray(Image.fromarray(never).resize((W,H)))>0
    pad=int(o.get('band',10)); keep=float(o.get('keep',.6))
    din=nd.distance_transform_edt(np.pad(r,40,mode='edge'))[40:-40,40:-40]; dout=nd.distance_transform_edt(~r); lum=np.sqrt(a.mean(2)+1)
    s=a.sum(2)+24; f=np.stack([lum*1.6,(a[...,0]+8)/s*70,(a[...,2]+8)/s*70],-1).astype(int); f=np.clip(f,0,63)
    w=(din>pad/2)&~nv; out=~r&(dout<90)|nv
    for it in range(4):
        if w.sum()<30 or out.sum()<30: break
        hs=[]
        for m in(w,out):
            h=np.zeros((64,64,64),'f'); np.add.at(h,tuple(f[m].T),1); h=nd.gaussian_filter(h,1.3); hs.append(h/h.sum()+2e-7)
        ll=np.log(hs[0]/hs[1])[tuple(np.moveaxis(f,-1,0))]
        ll=nd.gaussian_filter(np.clip(ll,-5,5),1.2)+np.clip(din/pad,0,1)*keep-np.clip(dout/pad,0,1)*2*keep
        w=(ll>0)&(dout<pad)&~nv
        w=nd.binary_opening(w,iterations=1)
        out=~w&((dout<90))
    L,n=nd.label(w); c=nd.sum(w,L,range(1,n+1)); w=np.isin(L,1+np.flatnonzero(c>float(o.get('min',150))))
    L,n=nd.label(~w); c=nd.sum(~w,L,range(1,n+1)); w|=np.isin(L,1+np.flatnonzero(c<float(o.get('hole',60))))
    return np.asarray(Image.fromarray((w*255).astype('u1')).resize(im.size,Image.BICUBIC))>127
def hidden(cut,size):
    """Where a foreground piece shows something other than the plate behind it: the plate's water is not seen there."""
    W,H=size; p=np.asarray(half(cut)).astype(int); h=np.zeros((H,W),bool)
    for f in fgs(cut):
        q=np.asarray(f.resize((W,H),Image.BOX)).astype(int); h|=(q[...,3]>128)&(np.abs(nd.uniform_filter((q[...,:3]-p).astype('f'),(5,5,0))).max(2)>14)
    return nd.binary_opening(h,iterations=1)
def mask(cut,m):
    o=m['opt']; im=half(cut)
    if o.get('front'): # foreground pieces repaint the scene: mark what the player sees, not the plate behind it
        im=im.convert('RGBA')
        for f in fgs(cut): im.alpha_composite(f.convert('RGBA').resize(im.size,Image.BOX))
        im=im.convert('RGB')
    r=draw(m['+'],im.size)
    if o.get('strip'): r|=np.asarray(strips(cut,im.size))>127
    nv=draw(m['-'],im.size); r&=~nv
    w=r if o.get('raw') else refine(im,r,nv,o)
    if not (o.get('front') or o.get('cutouts') or o.get('over')): w&=~nd.binary_dilation(hidden(cut,im.size),iterations=3) # ladders, ropes and posts in front of the water
    return im,w
def mirror(im,w,m,pitch):
    """At quarter plate size: each water pixel shows what stands above its nearest bank."""
    o=m['opt']; q=im.reduce(2); a=(np.asarray(q).astype('f')/255)**2.2; H,W=a.shape[:2]
    ww=np.asarray(Image.fromarray(w).resize((W,H)))>0; skip=nd.binary_dilation(ww)|draw(m['~'],(W,H)); sky=draw(m['s'],(W,H))
    if m['s']: # open water: only the sky counts; close over whatever stands in front of it
        hz=float(o['hz'])*H/1000; n=nd.gaussian_filter(sky.astype('f'),(6,30))+1e-6; c=np.stack([nd.gaussian_filter(a[...,k]*sky,(6,30)) for k in range(3)],-1)/n[...,None]
        rows=(a*sky[...,None]).sum(1)/np.maximum(sky.sum(1),1)[:,None]; ok=sky.sum(1)>W*.01; ys=np.flatnonzero(ok)
        rows=np.stack([np.interp(np.arange(H),ys,rows[ys,k]) for k in range(3)],-1)[:,None]; t=np.clip(n*4,0,1)[...,None]; c=c*t+rows*(1-t)
        y=np.arange(H); src=np.clip(hz-(y-hz)*.8,ys[0],hz-1).astype(int); far=c[src]
        if o['hz'] and not o.get('banks'): return a,ww,nd.gaussian_filter(far,(4,8,0))
    else: far=None
    top=a[:max(4,int(H*.1))].mean(0); top=nd.gaussian_filter(top,(W*.08,0))
    out=np.zeros_like(a); dist=np.full((H,W),1e3,'f'); solid=~skip
    for x in range(W):
        col=solid[:,x]; d=np.diff(np.r_[0,col.astype(int),0]); s=np.flatnonzero(d==1); e=np.flatnonzero(d==-1)
        runs=[(i,j) for i,j in zip(s,e) if j-i>max(2,H*float(o.get('thin',.015)))]
        ys=np.flatnonzero(ww[:,x])
        for y in ys:
            for i,j in reversed(runs):
                if j>y+1: continue
                sy=2*j-1-y
                if sy>=i: out[y,x]=a[sy,x]; dist[y,x]=y-j; break
                if i<=1: out[y,x]=top[x]; dist[y,x]=y-j+20; break
            else: out[y,x]=far[y,x] if far is not None else top[x]; dist[y,x]=60
    # soften more with distance from the bank; spread colours just past the edge
    bl=float(o.get('blur',1))*(1 if pitch<30 else 2); have=ww.astype('f'); stack=[]
    for sg in(1.2,3,8,18):
        sg*=bl; n=nd.gaussian_filter(have,(sg*.8,sg))+1e-5
        stack.append(np.stack([nd.gaussian_filter(out[...,k]*have,(sg*.8,sg)) for k in range(3)],-1)/n[...,None])
    lev=np.clip(dist/W*18,0,2.99); lev=nd.gaussian_filter(np.where(ww,lev,0),4)/(nd.gaussian_filter(have,4)+1e-5); lev=np.clip(lev,0,2.99)
    i=lev.astype(int); t=(lev-i)[...,None]; st=np.stack(stack); yy,xx=np.indices((H,W)); res=st[i,yy,xx]*(1-t)+st[i+1,yy,xx]*t
    idx=nd.distance_transform_edt(~nd.binary_dilation(ww,iterations=6),return_distances=False,return_indices=True)
    return a,ww,res[tuple(idx)]
def bake(cut,m,out):
    o=m['opt']; e=env(cut); im,w=mask(cut,m); a,ww,mir=mirror(im,w,m,e['pitch']); W,H=im.size
    night=o.get('night')=='1'; dark=float(o.get('amount',.29 if night else .17))
    d=nd.distance_transform_edt(np.pad(w,((0,40),(0,40)),mode='edge'))[:H,:W]; soft=np.clip(nd.gaussian_filter(np.pad(w,8,mode='edge').astype('f'),1.1)[8:-8,8:-8],0,1)
    yy,xx=np.where(w); g=24; bx=[max(0,xx.min()-g)//2*2,max(0,yy.min()-g)//2*2,min(W,xx.max()+1+g),min(H,yy.max()+1+g)]; s=np.s_[bx[1]:bx[3],bx[0]:bx[2]]
    n=np.zeros((bx[3]-bx[1],bx[2]-bx[0],3),'u1'); n[...,0]=soft[s]*255+.5; n[...,1]=np.clip(d[s]*4,0,255); Image.fromarray(n).save(f'{out}/{cut}-mask.png',optimize=True)
    # tint: the water's own hue, kept as light as the Fletz tint
    qd=draw(m['d'],ww.shape[::-1]); wm=ww&~qd if (ww&~qd).any() else ww
    c=a[wm].mean(0); t=c/c.mean(); t=(1+(t-1)*.45); t*=.83/t.mean()
    # keep the overall brightness of the painted water: only the picture in it is new
    lum=(mir[wm]*t).mean(); g=min(1,float(o.get('gain',1.1 if m['s'] else 1.9))*c.mean()/max(lum,1e-4)); mir=mir*g
    if m['d']: # the water's own soft colour leaves its look unchanged
        q=nd.gaussian_filter(draw(m['d'],ww.shape[::-1]).astype('f'),6)[...,None]; n=nd.gaussian_filter(ww.astype('f'),12)+1e-4
        own=np.stack([nd.gaussian_filter(a[...,k]*ww,12) for k in range(3)],-1)/n[...,None]; mir=mir*(1-q)+own*.66*q
    full=Image.fromarray((np.clip(mir,0,1)**(1/2.2)*255+.5).astype('u1')); k=np.array(full.size)/(W,H); wh=((bx[2]-bx[0])//2,(bx[3]-bx[1])//2)
    full.resize(wh,Image.BICUBIC,box=(bx[0]*k[0],bx[1]*k[1],bx[2]*k[0],bx[3]*k[1])).save(f'{out}/{cut}-mirror.jpg',quality=90)
    cuts=[]
    for i,f in enumerate(fgs(cut)):
        if o.get('cutouts')=='none': break # these pieces hold no water, or slide over the plate
        al=np.asarray(f.getchannel('A').resize((W,H),Image.NEAREST))
        if ((al>8)&w).sum()>60: cuts.append(i)
    row=[cut,cut,W,H,*bx,e['h'],e['pitch'],e['w'],dark,int(night),round(float(o.get('wave',e['h']/466)),3),*(round(float(v),3) for v in t),round(min(.8,dark*2.2),3),*cuts]
    # preview: left outline, right estimated look
    z=np.asarray(im.reduce(2)).copy(); ed=ww^nd.binary_erosion(ww,iterations=2); lit=(z/255.)**2.2
    if np.percentile(z,97)<150: z=(np.clip(z/255.,0,1)**.6*255).astype('u1')
    z[ed]=(255,0,0); am=dark+.08; v=lit.copy(); v[ww]=v[ww]*(1-.55*am)+mir[ww]*t*am; v=(np.clip(v,0,1)**(1/2.2)*255).astype('u1')
    mm=(np.clip(mir,0,1)**(1/2.2)*255).astype('u1'); mm=np.where(ww[...,None],mm,z//3)
    p=Image.fromarray(np.concatenate([z,mm,v],1)); p.thumbnail((1960,1960)); ImageDraw.Draw(p).text((8,8),f'{cut}',fill=(255,60,255),font=ImageFont.load_default(40)); p.save(f'pv{cut}.jpg',quality=88)
    return row
def one(a):
    try: return bake(*a)
    except Exception as x: import traceback; traceback.print_exc(); return [a[0],'FAIL',repr(x)]
if __name__=='__main__':
    from concurrent.futures import ProcessPoolExecutor
    M=parse('marks.txt'); todo=[int(c) for c in sys.argv[2:]] or list(M); os.makedirs('baked',exist_ok=True)
    with ProcessPoolExecutor(6) as p: rows=list(p.map(one,[(c,M[c],'baked') for c in todo]))
    for r in rows: print(*r); open(f'baked/{r[0]}.row','w').write(' '.join(map(str,r)))
    # contact sheets of previews, 3 wide pairs
    hs=[Image.open(f'pv{c}.jpg') for c in todo]
    n=0; col=[];h=0
    def flush():
        global n,col,h
        if col:
            s=Image.new('RGB',(1960,h)); y=0
            for c in col: s.paste(c,(0,y)); y+=c.height+4
            s.save(f'{sys.argv[1]}{n}.jpg',quality=88); n+=1; col=[];h=0
    for i in hs:
        if h+i.height>1980: flush()
        col.append(i); h+=i.height+4
    flush(); print('sheets',n)
