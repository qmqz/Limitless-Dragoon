"""Painted-water masks for the Fletz canals, at half plate resolution. Day art drives the shape; the night plates share it."""
import sys
import numpy as np
from PIL import Image,ImageDraw
from scipy import ndimage as nd
SRC=sys.argv[1] if len(sys.argv)>1 else '.'
P1=lambda p:((1000+p[0]/.49296)/2,(900+p[1]/.49296)/2)
P2=lambda p:(p[0]/.34722/2,(1450+p[1]/.34722)/2)
KEEP={201:[[(1008,428),(1058,383),(1108,355),(1180,372),(1290,412),(1420,455),(1420,615),(1300,565),(1180,510),(1095,465)],
           [(640,70),(700,70),(722,90),(748,130),(702,172),(722,205),(780,228),(868,258),(862,285),(824,300),(812,324),(755,303),(690,268),(640,238),(585,218),(575,190),(600,165),(655,130)],
           [(140,172),(150,150),(205,118),(248,100),(254,158),(238,185),(200,175)],
           [(20,-60),(75,-60),(75,10),(20,10)]],
      202:[[(355,255),(428,255),(430,305),(402,350),(374,400),(407,455),(412,494),(364,474),(285,400),(285,375),(335,325)],
           [(425,600),(455,550),(530,522),(566,515),(568,557),(590,566),(613,558),(620,522),(664,555),(706,635),(738,682),(800,700),(1010,728),(1010,840),(890,800),(740,770),(690,745),(630,705),(540,650),(470,660),(375,655),(375,630),(425,628)],
           [(205,731),(268,731),(262,760),(262,840),(205,840),(205,770)],
           [(-5,-110),(62,-110),(40,-10),(-5,-5)]]}
CUT={201:[],202:[]}
def mask(c):
    im=Image.open(f'{SRC}/bg{c}.png').convert('RGB').reduce(2); a=np.asarray(im).astype('f'); f=P1 if c==201 else P2
    poly=Image.new('L',im.size); d=ImageDraw.Draw(poly)
    for q in KEEP[c]: d.polygon([f(p) for p in q],fill=255)
    for q in CUT[c]: d.polygon([f(p) for p in q],fill=0)
    poly=np.asarray(poly)>0
    r,g,b=np.moveaxis(nd.gaussian_filter(a,(1.5,1.5,0)),2,0)
    w=(b-r>26)&(b>=g*.93)&poly
    w=nd.binary_opening(np.pad(w,9,mode='edge'),iterations=2)[9:-9,9:-9]; w=nd.binary_closing(np.pad(w,9,mode='edge'),iterations=5)[9:-9,9:-9]&poly
    w&=~nd.binary_dilation(nd.binary_opening(b-r<12,iterations=1),iterations=1) # posts, anchor, spikes
    l,n=nd.label(w); s=nd.sum(w,l,range(1,n+1)); w=np.isin(l,1+np.flatnonzero(s>1500))
    h,m=nd.label(~w); s=nd.sum(~w,h,range(1,m+1)); w|=np.isin(h,1+np.flatnonzero(s<40))
    return im,w
if __name__=='__main__':
    for c in (201,202):
        im,w=mask(c); Image.fromarray((w*255).astype('u1')).save(f'mask{c}.png')
        a=np.asarray(im).copy(); e=w^nd.binary_erosion(w,iterations=2); a[e]=(255,0,0); a[~w]=(a[~w]*.6).astype('u1')
        y,x=np.where(w); box=(x.min()-20,max(0,y.min()-20),min(im.width,x.max()+20),min(im.height,y.max()+20)); print(c,box,w.sum())
        Image.fromarray(a).crop(box).save(f'over{c}.png')
