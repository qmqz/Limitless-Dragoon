"""Build field models from battle models. Field pivots, channel order and animations are kept.
Writes ../Models/Name.model (positions x256), Name.png (2K battle atlas) and Name.parts (channels that keep field art)."""
from align import *
from struct import pack,pack_into
import json,shutil,csv
from PIL import Image
out=root/'Battle to field/Models'
XF={'Shana','Rose','Haschel','Albert','Meru','Kongol','Miranda'}   # field limbs run along X
XB={'Dart','Albert','Meru','Miranda'}                             # battle limbs run along X
L,T,H=[np.rint(euler(v)) for v in((3072,0,1024),(1024,0,3072),(3072,1024,1024))]
H2=np.rint(euler((1024,1024,1024)))
I=np.eye(3)
# battle parts carried by another part because the field rig has no channel for them: battle:(parent battle part)
CARRY=dict(Dart={9:2},Shana={5:6,9:12},Rose={7:10},Haschel={8:7,9:7},Miranda={5:6},Albert={14:13})
# weapons are left out: Dart 14, Lavitz 3, Shana 2-4, Rose 18, Albert 3, Meru 21, Kongol 9, Miranda 2-4
KEEP=dict(Albert=[5,6,17,18,19],Dart=[6],Meru=[4,5])  # from the HD field models: Albert's hair tail, and open hands where the battle ones are fists shaped round a weapon
EMPTY=dict(Meru=[14,15,16,17,18,19])     # the battle bow and skirt already include these ribbons and flaps
TAPER=dict(Albert=[9,10,11,12])          # cape sections: follow the field outline so neighbours meet
def basis(n,s,x,battle):
    if not x:return I
    if s=='torso':return T
    if s=='head':return H2 if battle and n in('Albert','Meru') else H
    return L
def footbasis(R):
    # sole flat, heading kept: pitch of the foot in the field standing pose
    d=R[1]                       # local direction that points down
    f=-R[2]; f=f-d*(f@d); f/=np.linalg.norm(f)  # local forward, squared to the sole
    return d,f
def rel(ba,child,parent):
    Rp,Rc=euler(ba[parent][:3]),euler(ba[child][:3])
    return Rp.T@Rc,Rp.T@(ba[child][3:]-ba[parent][3:]).astype(float)
def merged(n,bo,ba,j):
    v,nn,f=bo[j];v=v.copy();nn=nn.copy();f=list(f)
    for c,p in CARRY.get(n,{}).items():
        if p!=j:continue
        R,t=rel(ba[0],c,p);cv,cn,cf=bo[c];a,b=len(v),len(nn)
        v=np.vstack([v,cv@R.T+t]);nn=np.vstack([nn,cn@R.T])
        f+=[([k+a for k in ids],uv,c_,[k+b for k in ni],h) for ids,uv,c_,ni,h in cf]
    return v,nn,f
# (scale divisor along each field axis or one number, anchor: 'pivot' keeps the joint origin, 'box' centres on the field part)
FIT={('Meru','hips'):(15.5,'pivot'),('Meru','head'):(13.4,'pivot'),('Shana','head'):(12.8,'pivot'),
     ('Dart','uaL'):((16.5,15.1,12.9),(1,-8.5,0)),
     ('Meru','torso'):((13.8,12.6,10),(0,-1,0)),
     ('Dart','faR'):((14.5,17.3,14.5),'box'),   # the disc's cuffs are blocks. Filling them made these forearms far too thick
     ('Meru','faL'):((19.4,10.5,10.5),'box'),('Meru','faR'):((19.4,10.5,10.5),'box'),
     ('Albert','torso'):((17.2,14.4,14),'pivot')}
# Haschel's left limbs are authored back to front in battle
TURN={('Haschel',s) for s in('ftL','shL','thL','uaL','faL','hdL')}
SWORDHAND=[]
def swordhand(bo,ba,d=14.4):
    # channel 6 of the scenes where Dart holds his sword: battle fist, grip and blade, one scale
    Q=L;v,nn,f=bo[6];R,t=rel(ba[0],14,6);cv,cn,cf=bo[14];a,b=len(v),len(nn)
    Q=np.array([[1,0,0],[0,0,1],[0,-1,0]])@Q   # the field animations expect the blade across the hand, along -z
    v=np.vstack([v,cv@R.T+t])@Q.T/d;nn=np.vstack([nn,cn@R.T])@Q.T
    fist=read(files/'SECT/DRGN21.BIN/35/231')[6][0][:12]   # the disc's fist, without its blade
    v=v+(fist.min(0)+fist.max(0)-v[:a].min(0)-v[:a].max(0))/2
    return v,nn,list(f)+[([k+a for k in ids],uv,c,[k+b for k in ni],h) for ids,uv,c,ni,h in cf]
# thigh and shin meet at the knee as they do in battle: wanted (fore-aft offset, overlap) as a share of the thigh's length
KNEE=dict(Dart=(-.07,.12))   # a little forward and less overlap than in battle, or the thigh pokes through the knee pad when he walks
def knee(parts,pose,i,j,ahead,lap):
    # bend both parts toward each other at the knee. Hip and ankle ends stay where they are
    Ra,Rb=euler(pose[i][:3]),euler(pose[j][:3]);(v,vn,vf),(w,wn,wf)=parts[i],parts[j]
    A=v@Ra.T+pose[i][3:];B=w@Rb.T+pose[j][3:]
    ax=B.mean(0)-A.mean(0);ax/=np.linalg.norm(ax);ta,tb=A@ax,B@ax;L,M=np.ptp(ta),np.ptp(tb)
    d=B[tb<tb.min()+.25*M].mean(0)-A[ta>ta.max()-.25*L].mean(0)-[0,0,ahead*L];d-=ax*(d@ax)
    up=ax*max(0,lap*L-(ta.max()-tb.min()))   # only the shin gets longer
    A=A+np.outer((ta-ta.min())/L,d/2);B=B-np.outer((tb.max()-tb)/M,d/2+up)
    parts[i]=((A-pose[i][3:])@Ra,vn,vf);parts[j]=((B-pose[j][3:])@Rb,wn,wf)
WRIST=dict(Lavitz='LR',Miranda='L',Rose='LR',Haschel='LR')
def seat(parts,pose,i,j,foot):
    # slide a foot or hand sideways so its opening sits on the end of the limb. Boxes with toes, cuffs or fingers are not centred on it
    A=parts[i][0]@euler(pose[i][:3]).T+pose[i][3:];Rb=euler(pose[j][:3]);v,vn,f=parts[j];B=v@Rb.T+pose[j][3:]
    if foot:ax=np.array([0,1.,0])      # along the floor
    else:
        c=A-A.mean(0);ax=np.linalg.svd(c,full_matrices=False)[2][0];ax=ax*np.sign((B.mean(0)-A.mean(0))@ax)
    ta,tb=A@ax,B@ax;mid=lambda x:(x.min(0)+x.max(0))/2
    d=mid(A[ta>ta.max()-.2*np.ptp(ta)])-mid(B[tb<tb.min()+.25*np.ptp(tb)]);d-=ax*(d@ax)
    parts[j]=(v+d@Rb,vn,f);return d
def build(n,free=.18):
    fo,fa,bo,ba=load(n);xf,xb=n in XF,n in XB
    pairs=[(s,i,j) for s,i,j in zip(SEM,FIELD[n],BATTLE[n])]
    for i,j in EXTRA.get(n,{}).items():pairs.append(('x',i,j))
    tilt=[]
    for s in(3,4):
        d,f=footbasis(euler(fa[0][FIELD[n][s]][:3]));tilt.append((max(abs(d)),d,f))
    parts=[None]*len(fo);info=[]
    whole=(np.ptp(bo[BATTLE[n][8]][0],axis=0).max())
    for s,i,j in pairs:
        if s in('ftL','ftR'):
            d,f=footbasis(euler(fa[0][i][:3]))
            other=tilt[0] if s=='ftR' else tilt[1]
            if other[0]>max(abs(d))+.03:d,f=other[1]*np.sign(1),other[2]
            W=np.stack([np.cross(d,-f),d,-f],1)          # local <- (right,down,back)
            Q=W@(L if n=='Meru' else I)
        elif s=='x':Q=XQ(n,i)
        else:Q=basis(n,s,xf,False).T@basis(n,s,xb,True)
        if (n,s) in TURN:Q=Q@np.diag([-1,1,-1.])
        v,nn,f=merged(n,bo,ba,j)
        if (n,s)==('Dart','hdR'):f=[x for x in f if not x[1]]          # sword grip
        body=bo[j][0]@Q.T if s!='x' else v@Q.T   # size from the part itself, never from what it carries
        g=v@Q.T;tgt=fo[i][0]
        if (n,s)==('Dart','uaL'):tgt=fo[FIELD[n][12]][0]*[-1,1,1]      # the field arm includes the shoulder plate
        blo,bhi=body.min(0),body.max(0);flo,fhi=tgt.min(0),tgt.max(0)
        r=(fhi-flo)/np.maximum(bhi-blo,1e-6)
        big=(fhi-flo)>.35*(fhi-flo).max()
        u=np.exp(np.log(r[big]).mean())
        k=np.clip(r,u*(1-free),u*(1+free)) if s!='x' else np.where(big,r,u)
        if s in('shL','shR','thL','thR','uaL','uaR','faL','faR','torso'):
            a=0 if xf else 1;k[a]=r[a]                    # joints still meet along the bone
        if s=='head':k[:]=np.exp(np.log(r).mean())
        off=(flo+fhi)/2-k*(blo+bhi)/2
        if (n,s) in FIT:
            d,anchor=FIT[n,s];k=np.ones(3)/np.array(d);off=np.zeros(3) if anchor=='pivot' else np.array(anchor,float) if anchor!='box' else (flo+fhi)/2-k*(blo+bhi)/2
        nn2=nn@Q.T/k;nn2/=np.maximum(np.linalg.norm(nn2,axis=1,keepdims=True),1e-9)
        parts[i]=(g*k+off,nn2,f);info.append((s,i,j,np.round(1/k,1)))
    if n in KNEE:
        for l in'LR':knee(parts,fa[0],FIELD[n][SEM.index('th'+l)],FIELD[n][SEM.index('sh'+l)],*KNEE[n])
    for l in'LR':
        seat(parts,fa[0],FIELD[n][SEM.index('sh'+l)],FIELD[n][SEM.index('ft'+l)],True)
        if l in WRIST.get(n,''):seat(parts,fa[0],FIELD[n][SEM.index('fa'+l)],FIELD[n][SEM.index('hd'+l)],False)
    for i in TAPER.get(n,[]):
        g,nn,f=parts[i];tgt=fo[i][0]
        def half(v,q):
            y=v[:,1];lo,hi=y.min(),y.max();m=(y-lo)/(hi-lo);return abs(v[(m<.35) if q==0 else (m>.65),0]).max()
        y=g[:,1];t=(y-y.min())/(np.ptp(y));wf=half(tgt,0)*(1-t)+half(tgt,1)*t;wb=half(g,0)*(1-t)+half(g,1)*t
        g=g.copy();g[:,0]*=wf/wb;parts[i]=(g,nn,f)
    for i,p in enumerate(parts):
        if p is None and i in EMPTY.get(n,[]):parts[i]=(np.zeros((1,3)),np.array([[0,-1.,0]]),[]);continue
        if p is None or i in KEEP.get(n,[]):
            assert i in KEEP.get(n,[]),(n,i)
            if n=='Dart':SWORDHAND[:]=[swordhand(bo,ba)]
            parts[i]=(fo[i][0].copy(),fo[i][1].copy(),fo[i][2])
    return parts,info,fo,fa
def XQ(n,i):
    if n in('Rose','Kongol'):return I if i!=12 else np.diag([-1,1,-1.])
    if n=='Albert':return ROT[18]
    if n=='Meru':
        if i==0:return I
        return ROT[{7:18,8:18,9:18,22:12,23:12}[i]]
def fixuv(f):
    r=[]
    for ids,uv,c,ni,h in f:
        if uv and ((uv[1][2]>>7)&3)==1:uv=[(min(a*2,255),b,x) for a,b,x in uv]
        r.append((ids,uv,c,ni,h))
    return r
def write(n,parts):
    m=files/src[n][0];raw=bytearray(m.read_bytes()[:12]);raw=bytearray(pack('<III',12,0,0))+m.read_bytes()[m.read_bytes()[0]:m.read_bytes()[0]+12]
    pack_into('<I',raw,20,len(parts))
    raw+=bytes(28*len(parts))
    start0=24
    for i,(vs,ns,fs) in enumerate(parts):
        start=len(raw)-start0
        for ids,uv,c,ni,h in fixuv(fs):
            mode=int(h,16);n4=len(ids)==4;multi=c is not None and np.ndim(c)==2
            words=bytearray()
            if uv:
                for u in uv:words+=pack('<BBH',*map(int,u))
            if multi:
                for cc in c:words+=pack('<4B',*cc)
            elif not uv:words+=pack('<4B',*c)
            if mode&1:
                for k in ids:words+=pack('<H',k)
            elif mode&16:
                for a,k in zip(ni,ids):words+=pack('<HH',a,k)
            else:
                words+=pack('<HH',ni[0],ids[0])
                for k in ids[1:]:words+=pack('<H',k)
            while len(words)%4:words+=b'\0'
            shaded=0x40000 if multi and not mode&1 else 0
            raw+=pack('<I',(mode<<24)|shaded|(len(words)//4)<<8|(len(words)//4))+words
        vstart=len(raw)-start0;q=np.rint(vs*256).astype(int);assert abs(q).max()<32768,(n,i)
        for p in q:raw+=pack('<hhhH',*p,0)
        nstart=len(raw)-start0
        for p in np.rint(ns*4096).astype(int):raw+=pack('<hhhH',*p,0)
        pack_into('<7I',raw,24+28*i,vstart,len(vs),nstart,len(ns),start,len(fs),0)
    dest=out/f'{n}.model';dest.write_bytes(raw)
    chk=read(dest)
    for a,b in zip(chk,parts):assert len(a[2])==len(b[2]) and np.abs(a[0]/256-b[0]).max()<.01
crc={r['actor']:r['tim_crc32'] for r in csv.DictReader(open(root/'Expansion/Actors/Coverage.csv',encoding='utf-8-sig'))}
def atlas(n):return root/f"Expansion/Actors/packed/{crc[n.lower()+'_combat']}.png"
if __name__=='__main__':
    out.mkdir(exist_ok=True)
    for n in src:
        parts,info,_,_=build(n);write(n,parts+(SWORDHAND if n=='Dart' else []))
        a=np.asarray(Image.open(atlas(n)).convert('RGBA')).copy();seen=(a!=0).any(2)
        a[...,:3][seen]=np.maximum(a[...,:3][seen],1)   # the field shader drops pure black. Alpha stays: Kongol's mohawk is a subtractive blend
        Image.fromarray(a).save(out/f'{n}.png',optimize=True)
        print(n,'triangles',sum(len(f[0])-2 for p in parts for f in p[2]),'modes',sorted({f[4] for p in parts for f in p[2]}))
        print('  ',' '.join(f'{s}:{k}' for s,i,j,k in info))
