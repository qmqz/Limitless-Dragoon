"""python sheet.py prefix name... : per capture: on | off | difference outside/inside water"""
import sys,glob,re
import numpy as np
from PIL import Image,ImageDraw,ImageFont
from concurrent.futures import ThreadPoolExecutor
Image.MAX_IMAGE_PIXELS=None
def row(f):
    n=int(re.search(r'cut(\d+)-',f)[1]); a=Image.open(f).convert('RGB')
    try: b=Image.open(re.sub(r'-(\d+)\.png',lambda m:f'-{int(m[1])+20}.png',f)).convert('RGB')
    except FileNotFoundError: return None
    s=(660,int(660*a.height/a.width)); a=a.resize(s,Image.BOX); b=b.resize(s,Image.BOX)
    d=np.abs(np.asarray(a).astype(int)-np.asarray(b)).max(2); dd=Image.fromarray(np.clip(d*6,0,255).astype('u1')).convert('RGB')
    o=Image.new('RGB',(1984,s[1])); o.paste(a,(0,0)); o.paste(b,(662,0)); o.paste(dd,(1324,0)); ImageDraw.Draw(o).text((6,4),str(n),fill=(255,60,255),font=ImageFont.load_default(34)); return o
fs=[f for n in sys.argv[2:] for f in sorted([f for f in glob.glob(f'out/{n}/cut*.png') if re.search(r'-(68|200|400)\.png',f)],key=lambda f:int(re.search(r'cut(\d+)-',f)[1]))]
with ThreadPoolExecutor(6) as p: rs=[r for r in p.map(row,fs) if r]
n=0
while rs:
    h=0;k=[]
    while rs and h+rs[0].height<1990: k.append(rs.pop(0)); h+=k[-1].height+3
    s=Image.new('RGB',(1984,h)); y=0
    for r in k: s.paste(r,(0,y)); y+=r.height+3
    s.save(f'{sys.argv[1]}{n}.jpg',quality=90); print(n,s.size); n+=1
