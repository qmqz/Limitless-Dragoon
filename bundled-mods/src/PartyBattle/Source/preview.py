"""Offline check render (not the game). Rows: view angles. Columns: current HD field model, battle model on the field rig."""
import sys
from align import *
from PIL import Image
P=root/'Party original cleanup'
def current(n):
    if n=='Dart':m=root/'Dart original cleanup/v05/Dart.model';t=root/'Dart original cleanup/v04/Band/Dart-012-2K.png'
    else:m=P/n/f'{n}.model';t=json.loads((P/n/'source.json').read_text(encoding='utf-8-sig'))['texture']
    return [(v/256,a,f) for v,a,f in read(m)],np.asarray(Image.open(t).convert('RGB').resize((585,1024)))/255.,(64,112)
def battle(n):
    d=root/'Battle to field/Models'
    return [(v/256,a,f) for v,a,f in read(d/f'{n}.model')],np.asarray(Image.open(d/f'{n}.png').convert('RGB').resize((1024,1024)))/255.,(256,256)
def render(parts,tex,dim,pose,yaw,size,lo,hi,keep=(),alt=None):
    w,h=size;img=np.full((h,w,3),.19);zb=np.full((h,w),1e9)
    sc=min(h*.92/(hi[1]-lo[1]),w*.9/60);cy=(lo[1]+hi[1])/2
    Y=euler((0,yaw,0));li=np.array([-.4,-.6,-.7]);li/=np.linalg.norm(li)
    for pi,(v,nn,f) in enumerate(parts):
        t,dm=(tex,dim) if pi not in keep else alt
        R=euler(pose[pi][:3]);W=(v@R.T+pose[pi][3:])@Y.T;N=nn@R.T@Y.T
        S=np.stack([W[:,0]*sc+w/2,(W[:,1]-cy)*sc+h/2,W[:,2]],1)
        for ids,uv,c,ni,hh in f:
            for tri in([0,1,2],[1,3,2])[:len(ids)-2]:
                p=S[[ids[k] for k in tri]]
                ar=(p[1,0]-p[0,0])*(p[2,1]-p[0,1])-(p[2,0]-p[0,0])*(p[1,1]-p[0,1])
                if ar<=1e-6 and not int(hh,16)&2 or abs(ar)<1e-6:continue
                x0,y0=np.floor(p[:,:2].min(0)).astype(int).clip(0);x1=min(w,int(p[:,0].max())+2);y1=min(h,int(p[:,1].max())+2)
                if x0>=x1 or y0>=y1:continue
                yy,xx=np.mgrid[y0:y1,x0:x1]+.5
                a=((p[1,0]-xx)*(p[2,1]-yy)-(p[2,0]-xx)*(p[1,1]-yy))/ar;b=((p[2,0]-xx)*(p[0,1]-yy)-(p[0,0]-xx)*(p[2,1]-yy))/ar;g=1-a-b
                z=a*p[0,2]+b*p[1,2]+g*p[2,2];m=(a>=0)&(b>=0)&(g>=0)&(z<zb[y0:y1,x0:x1])
                if not m.any():continue
                B=np.stack([a[m],b[m],g[m]],1)
                col=np.ones((m.sum(),3))
                if uv:
                    q=B@np.array([[uv[k][0]/dm[0],uv[k][1]/dm[1]] for k in tri]);H,Wt=t.shape[:2]
                    col=t[(q[:,1]*H).astype(int).clip(0,H-1),(q[:,0]*Wt).astype(int).clip(0,Wt-1)]
                    ok=col.sum(1)>0
                else:ok=np.ones(len(col),bool)
                if c is not None:
                    cc=np.array(c)[:, :3] if np.ndim(c)==2 else np.array([c[:3]]*4)
                    col=col*(B@cc[tri])/(127.5 if uv else 255)
                if not int(hh,16)&1:
                    NN=N[[ni[k] for k in tri]] if max(ni)<len(N) else np.zeros((3,3))
                    col=col*(.5+.75*np.clip(B@NN@li,0,1))[:,None]
                mm=m.copy();mm[m]=ok
                img[y0:y1,x0:x1][mm]=col[ok].clip(0,1);zb[y0:y1,x0:x1][mm]=z[mm]
    return Image.fromarray((img*255).astype('uint8'))
KEEP=dict(Albert=[17,18,19],Meru=[14,15,16,17,18,19])
def sheet(n,frame=0,yaws=(0,-600,2048),size=(380,520),pose=None):
    fa=anim(files/src[n][1]) if pose is None else pose
    fo=read(files/src[n][0]);k=fa[frame%len(fa)]
    W=np.concatenate([v@euler(k[i][:3]).T+k[i][3:] for i,(v,_,_) in enumerate(fo)]);lo,hi=W.min(0),W.max(0);lo=lo-3;hi=hi+2
    c=current(n);b=battle(n);im=Image.new('RGB',(size[0]*len(yaws)*2,size[1]))
    for a,y in enumerate(yaws):
        im.paste(render(*c,k,y,size,lo,hi),(a*size[0],0))
        im.paste(render(*b,k,y,size,lo,hi,KEEP.get(n,()),c[1:]),((a+len(yaws))*size[0],0))
    return im
if __name__=='__main__':
    d=root/'Battle to field/Review/check';d.mkdir(parents=True,exist_ok=True)
    for n in sys.argv[1:] or src:sheet(n).save(d/f'{n}.png');print(n)
