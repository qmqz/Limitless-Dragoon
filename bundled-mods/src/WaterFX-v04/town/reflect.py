"""Bake mirrored scenery for the Fletz canals: python reflect.py <dir with bgNNN.png> <out dir>

Every upright object is outlined on the plate with the line where its foot would meet the
water plane. The camera is close to level, so an upright point appears as far below that line in the
water as it stands above it. Paving never shows, just as it wouldn't in a real canal."""
import sys
from concurrent.futures import ProcessPoolExecutor
import numpy as np
from PIL import Image,ImageDraw
from scipy import ndimage as nd
from masks import mask,P1,P2
SRC,OUT=sys.argv[1:3]
# (outline, foot line), nearest first
L201=[
 ([(965,385),(985,350),(1010,330),(1050,300),(1110,278),(1160,272),(1210,280),(1250,300),(1248,350),(1238,362),(1200,352),(1150,345),(1110,350),(1060,370),(1030,395),(1005,425),(990,440),(962,425)],[(962,441),(1000,432),(1245,365)]),
 ([(1110,345),(1180,348),(1290,368),(1410,405),(1410,478),(1290,428),(1180,387),(1110,367)],[(1110,362),(1180,383),(1290,425),(1402,468)]),
 ([(1025,205),(1075,150),(1075,95),(1110,75),(1165,90),(1170,50),(1310,65),(1310,100),(1368,110),(1365,190),(1410,200),(1410,265),(1290,275),(1155,250),(1030,215)],[(1025,230),(1155,268),(1290,298),(1402,325)]),
 ([(695,175),(700,150),(715,120),(750,110),(800,120),(860,130),(860,165),(800,175),(830,200),(905,225),(905,268),(850,268),(780,240),(725,212)],[(695,178),(720,213),(780,239),(870,268)]),
 ([(112,150),(125,120),(170,85),(230,55),(310,45),(315,60),(260,80),(215,100),(175,125),(145,150),(140,182),(118,180)],[(112,185),(145,180),(310,75)]),
 ([(240,185),(245,95),(290,60),(290,-90),(260,-190),(330,-210),(345,-330),(415,-400),(480,-330),(500,-220),(600,-210),(640,-100),(640,30),(685,40),(685,80),(655,95),(652,142),(600,168),(570,185),(400,205)],[(240,185),(400,203),(570,188),(600,170),(652,142),(690,100)]),
 ([(1180,-10),(1200,-150),(1410,-200),(1410,300),(1310,230),(1310,60),(1240,40)],[(1180,290),(1402,300)]),
 ([(860,80),(860,-60),(880,-200),(1100,-260),(1410,-200),(1410,0),(1200,0),(1010,120)],[(860,110),(1010,135),(1402,150)]),
 ([(705,40),(700,-90),(740,-160),(780,-330),(905,-350),(920,-160),(890,-100),(880,40)],[(700,65),(900,65)]),
 ([(-500,-450),(1410,-450),(1410,0),(-500,0)],[(-500,45),(1402,45)])]
L202=[
 ([(383,648),(375,600),(388,500),(405,488),(425,500),(437,580),(437,600),(432,645)],[(370,643),(440,643)]),
 ([(568,563),(560,520),(572,440),(580,420),(592,415),(606,425),(612,480),(625,510),(614,530),(612,563)],[(560,560),(625,560)]),
 ([(430,628),(430,600),(445,560),(450,540),(455,505),(490,478),(525,490),(542,515),(570,515),(570,532),(530,534),(470,562),(440,602)],[(410,643),(592,560)]),
 ([(612,520),(640,515),(690,545),(725,610),(740,650),(790,672),(1005,700),(1005,748),(800,715),(735,695),(700,643),(668,573),(625,538)],[(612,528),(625,535),(668,570),(700,640),(735,692),(800,712),(1000,745)]),
 ([(185,700),(262,700),(262,731),(185,731)],[(185,729),(262,729)]),
 ([(745,655),(750,612),(780,605),(840,625),(842,660)],[(745,672),(842,680)]),
 ([(880,560),(900,440),(960,400),(1005,390),(1005,605)],[(880,580),(1000,625)]),
 ([(530,395),(540,300),(545,200),(620,190),(640,130),(720,110),(800,150),(860,190),(865,260),(960,300),(1005,330),(1005,560),(900,545),(800,520),(725,490),(740,445),(600,430),(540,400)],[(530,420),(600,440),(735,460),(800,530),(900,562),(1000,580)]),
 ([(295,398),(300,350),(350,300),(358,310),(322,350),(307,398)],[(295,397),(322,350),(357,311)]),
 ([(338,308),(338,185),(350,130),(362,130),(368,185),(430,185),(434,130),(444,130),(444,308),(425,308),(425,285),(415,262),(395,255),(370,262),(358,285),(356,312)],[(338,312),(444,307)]),
 ([(-5,-505),(1005,-505),(1005,100),(-5,100)],[(-5,135),(1000,135)])]
def bake(c):
    day=201 if c in(201,217) else 202; f,layers=(P1,L201) if day==201 else (P2,L202)
    im,w=mask(day)
    im=Image.open(f'{SRC}/bg{c}.png').convert('RGB').reduce(2); a=(np.asarray(im).astype('f')/255)**2.2
    H,W=w.shape; y,x=np.indices((H,W),dtype='f')
    out=np.zeros((H,W,3),'f'); left=np.ones((H,W),'f')
    sky=a[:int(H*.12)].mean((0,1)); far=np.zeros((H,W),"f")
    for poly,foot in layers:
        m=Image.new('L',im.size); ImageDraw.Draw(m).polygon([f(p) for p in poly],fill=255)
        # Occluders inside the outline that belong to nearer things are rare here and small.
        m=nd.gaussian_filter(np.asarray(m)/255.,.8).astype('f')
        fx,fy=np.array([f(p) for p in foot]).T; base=np.interp(np.arange(W),fx,fy)
        base[(np.arange(W)<fx[0]-3)|(np.arange(W)>fx[-1]+3)]=-1e5
        sy=2*base[None]-y; ok=(y>=base[None]-1)
        cov=nd.map_coordinates(m,(sy,x),order=1,mode='constant')*ok
        if poly[0][1]<-400: cov=np.maximum(cov,ok*(sy<0)) # above the plate: more sky
        rgb=np.stack([nd.map_coordinates(a[...,k],(sy,x),order=1,mode='nearest') for k in range(3)],-1)
        rgb=np.where((sy<0)[...,None],sky,rgb)
        g=(cov*left)[...,None]; out+=rgb*g; left*=1-cov
        if poly[0][1]<-400: far+=g[...,0]
    out+=sky*left[...,None]
    far=nd.gaussian_filter(np.clip(far+left,0,1),3)[...,None]
    out=nd.gaussian_filter(out,(1.2,.6,0))*(1-far)+nd.gaussian_filter(out,(14,8,0))*far
    d=nd.distance_transform_edt(np.pad(w,((0,40),(0,40)),mode='edge'))[:H,:W]
    soft=np.clip(nd.gaussian_filter(np.pad(w,8,mode='edge').astype('f'),1.1)[8:-8,8:-8],0,1)
    yy,xx=np.where(w); g=24; bx=[max(0,xx.min()-g),max(0,yy.min()-g),min(W,xx.max()+1+g),min(H,yy.max()+1+g)]
    s=np.s_[bx[1]:bx[3],bx[0]:bx[2]]
    Image.fromarray((np.clip(out[s],0,1)**(1/2.2)*255+.5).astype('u1')).save(f'{OUT}/{c}-mirror.jpg',quality=93,subsampling=0)
    n=np.zeros(out[s].shape,'u1'); n[...,0]=soft[s]*255+.5; n[...,1]=np.clip(d[s]*4,0,255); Image.fromarray(n).save(f'{OUT}/{c}-mask.png',optimize=True)
    prev=a.copy(); prev[w]=prev[w]*.35+out[w]*.65
    Image.fromarray((prev**(1/2.2)*255).astype('u1')).crop(bx).save(f'{SRC}/prev{c}.png')
    return c,W,H,*map(int,bx)
if __name__=='__main__':
    with ProcessPoolExecutor(4) as p: rows=list(p.map(bake,(201,202,217,218)))
    open(f'{OUT}/areas.txt','w').write(''.join(' '.join(map(str,r))+'\n' for r in rows)); print(rows)
