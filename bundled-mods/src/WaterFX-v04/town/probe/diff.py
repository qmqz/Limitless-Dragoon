import numpy as np
from concurrent.futures import ProcessPoolExecutor
from PIL import Image
def f(a):
    n,c=a; A=np.asarray(Image.open(f'out/beforeb/cut{c}-60.png')).astype(int);B=np.asarray(Image.open(f'out/{n}/cut{c}-60.png')).astype(int)
    d=np.abs(A-B).max(2)>2; Image.fromarray((d*255).astype('u1')).resize((1104,540),Image.BOX).save(f'd-{n}-{c}.png'); return n,c,round(100*d.mean(),3)
if __name__=='__main__':
    with ProcessPoolExecutor(4) as p: print(*p.map(f,[(n,c) for n in('after','full','toggle') for c in(201,202)]),sep='\n')
    W=Image.new('L',(2208,1080)); [W.paste(Image.open(f'd-after-{c}.png'),((i%2)*1104,(i//2)*540)) for i,c in enumerate((201,202,217,218))]; W.save('d.png')
