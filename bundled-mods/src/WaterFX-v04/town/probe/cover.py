from bake import *
def f(cut):
    s=strips(cut,half(cut).size)
    if s is None: return cut,None
    s=np.asarray(s)>127; r=open(f'baked/{cut}.row').read().split(); x0,y0,x1,y1=map(int,r[4:8]); m=np.zeros(s.shape,bool); m[y0:y1,x0:x1]=np.asarray(Image.open(f'baked/{cut}-mask.png').convert('RGB'))[...,0]>127
    d=s&~m; d=nd.binary_opening(d,iterations=12); L,n=nd.label(d); H,W=s.shape; big=[]
    for i,o in enumerate(nd.find_objects(L),1):
        c=(L[o]==i).sum()
        if c>3000: big.append((int(c/1000),int(o[1].start/W*1000),int(o[0].start/H*1000),int(o[1].stop/W*1000),int(o[0].stop/H*1000)))
    return cut,round(100*(s&~m).sum()/max(1,s.sum())),sorted(big)[::-1][:4]
if __name__=='__main__':
    from concurrent.futures import ProcessPoolExecutor
    import glob
    M=parse('marks.txt')
    with ProcessPoolExecutor(6) as p:
        for r in p.map(f,list(M)):
            if r[1] and r[2]: print(*r)
