import sys
from concurrent.futures import ProcessPoolExecutor
from scene import *
if __name__=='__main__':
    pre,*c=sys.argv[1:]; c=[int(x) for x in c]
    with ProcessPoolExecutor(8) as p: ims=list(p.map(mark,c))
    # shelf-pack onto 2000 wide sheets
    n=0; i=0
    while i<len(ims):
        x=y=row=0; W=Image.new('RGB',(2004,2004)); used=[]
        while i<len(ims):
            im=ims[i]
            if x+im.width>2004: x=0;y+=row+4;row=0
            if y+im.height>2004: break
            W.paste(im,(x,y)); x+=im.width+4; row=max(row,im.height); used.append(c[i]); i+=1
        W.crop((0,0,2004,min(2004,y+row))).save(f'{pre}{n}.jpg',quality=90); print(n,used); n+=1
    for k in c: print(k,env(k),end='; ')
