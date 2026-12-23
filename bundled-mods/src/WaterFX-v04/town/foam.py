"""Seamless picture for the white water: r light net, g foam lace, b soft patches."""
import numpy as np
from scipy import ndimage as nd
def foam_tile(size=512,cells=11):
    rng=np.random.default_rng(297)
    def soft(s): n=nd.gaussian_filter(rng.standard_normal((size,size)),s,mode='wrap'); return n/n.std()
    y,x=np.mgrid[:size,:size]/size*cells
    x=x+.16*soft(16); y=y+.16*soft(16) # bend the straight cell walls
    def walls(n):
        gx,gy=np.meshgrid(np.arange(n),np.arange(n)); px=(gx+.5+rng.uniform(-.42,.42,gx.shape)); py=(gy+.5+rng.uniform(-.42,.42,gx.shape))
        X=x*n/cells; Y=y*n/cells; ix=np.floor(X).astype(int); iy=np.floor(Y).astype(int); d=[]
        for i in range(-2,3):
            for j in range(-2,3):
                cx=(ix+i); cy=(iy+j); ax=px[cy%n,cx%n]+(cx//n)*n; ay=py[cy%n,cx%n]+(cy//n)*n; d.append(np.hypot(X-ax,Y-ay))
        d=np.sort(np.stack(d),0); return d[1]-d[0]
    a=walls(cells); b=walls(cells*3); p=soft(34); q=soft(14)
    thick=.035+.03*np.clip(q+.3,0,2) # the lines swell and thin out
    net=np.exp(-(a/thick)**1.3)+.22*np.exp(-a/.16); net*=np.clip(.75+.3*p,.15,1.3)
    lace=np.exp(-(b/.13)**2)*.6+.35*np.clip(q*.5+.5,0,1)+.12*soft(1.2)
    f=lambda v:(np.clip(v,0,1)*255+.5).astype('u1')
    return np.stack([f(net),f(lace),f(.5+.22*p)],-1)
if __name__=='__main__':
    from PIL import Image
    Image.fromarray(np.tile(foam_tile(),(2,2,1))).save('foam.png')
