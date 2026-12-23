import glob,re,sys,numpy as np
from PIL import Image,ImageDraw
from scipy import ndimage as nd
from concurrent.futures import ThreadPoolExecutor
L=lambda p:Image.open(p).convert('RGB')
def f(p):
    c=int(re.search(r'cut(\d+)-',p)[1]); o=re.sub(r'-(\d+)\.png',lambda m:f'-{int(m[1])+20}.png',p)
    A,B=L(p),L(o); a,b=[nd.gaussian_filter(np.asarray(x.resize((640,360),Image.BOX)).astype('f'),(1.5,1.5,0)) for x in(A,B)]
    ch=lambda q:q/(q.sum(2,keepdims=True)+30); d=np.abs(ch(a)-ch(b)).max(2)
    m=nd.binary_opening(d>.045,iterations=2); l,n=nd.label(m)
    if not n: return 0,c,None
    s=nd.sum(m,l,range(1,n+1)); k=int(s.argmax()); y,x=nd.find_objects(l)[k]
    cy,cx=(y.start+y.stop)//2,(x.start+x.stop)//2; x0=min(max(cx-110,0),420);y0=min(max(cy-62,0),236); z=A.width/640
    bx=[int(v*z) for v in(x0,y0,x0+220,y0+124)]; t=Image.new('RGB',(980,276)); t.paste(A.crop(bx).resize((488,275)),(0,0)); t.paste(B.crop(bx).resize((488,275)),(491,0)); ImageDraw.Draw(t).text((4,4),f'{c}',fill='magenta',font_size=28)
    return int(s.sum()),c,t
P=sys.argv[1]; fs=[x for x in glob.glob(f'out/{P}/cut*.png') if re.search(r'-(68|200|400)\.png',x)]
with ThreadPoolExecutor(8) as x: r=sorted(x.map(f,fs),key=lambda v:-v[0])
print([(s,c) for s,c,_ in r if s][:60]); k=[t for s,c,t in r if s>30][:28]
s=Image.new('RGB',(1964,279*((len(k)+1)//2)))
for i,t in enumerate(k): s.paste(t,(984*(i%2),279*(i//2)))
s.save('hue.jpg',quality=88); print(s.size)
