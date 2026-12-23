"""trio.py prefix oldkind newkind : old | new | off, for cuts in old.txt"""
import sys,glob,re
from PIL import Image,ImageDraw,ImageFont
P,A,B=sys.argv[1:4]; cuts=sorted({int(l.split()[0]) for l in open('src/bundled-mods/src/WaterFX-v04/town/old.txt')})
R=[]
for c in cuts:
    r=[]
    n=sorted(glob.glob(f'out/{B}*/cut{c}-*.png'),key=lambda f:int(re.search(r'-(\d+)\.png',f)[1]))
    o=sorted(glob.glob(f'out/{A}*/cut{c}-*.png'),key=lambda f:int(re.search(r'-(\d+)\.png',f)[1]))
    if not n or not o: print('missing',c); continue
    im=Image.new('RGB',(1956,370))
    for i,f in enumerate((o[0],n[0],n[-1])):
        x=Image.open(f).convert('RGB').resize((650,366),Image.BOX); im.paste(x,(i*653,0))
    ImageDraw.Draw(im).text((6,4),str(c),fill=(255,60,255),font=ImageFont.load_default(34)); R.append(im)
for i in range(0,len(R),5):
    s=Image.new('RGB',(1956,370*len(R[i:i+5])))
    for j,r in enumerate(R[i:i+5]): s.paste(r,(0,370*j))
    s.save(f'{P}{i//5}.jpg',quality=88)
print(len(R))
