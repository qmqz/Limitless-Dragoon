"""python crop.py out.jpg name:cut:x0,y0,x1,y1[:on:off] ... ; coords 0-1000 of the capture; each row on|off at native resolution"""
import sys
from PIL import Image,ImageDraw,ImageFont
R=[]
for a in sys.argv[2:]:
    q=a.split(':'); on,off=(q[3],q[4]) if len(q)>4 else ('68','88')
    I=[Image.open(f'out/fulltoggle{q[0]}/cut{q[1]}-{t}.png').convert('RGB') for t in(on,off)]
    b=list(map(float,q[2].split(','))); c=[i.crop((int(b[0]*i.width/1000),int(b[1]*i.height/1000),int(b[2]*i.width/1000),int(b[3]*i.height/1000))) for i in I]
    w,h=c[0].size; k=min(1,960/w); c=[i.resize((int(w*k),int(h*k)),Image.LANCZOS) for i in c]; w,h=c[0].size
    o=Image.new('RGB',(2*w+4,h)); o.paste(c[0],(0,0)); o.paste(c[1],(w+4,0)); ImageDraw.Draw(o).text((4,2),f'{q[1]} {k:.2f}',fill=(255,60,255),font=ImageFont.load_default(26)); R.append(o)
s=Image.new('RGB',(max(r.width for r in R),sum(r.height+4 for r in R))); y=0
for r in R: s.paste(r,(0,y)); y+=r.height+4
s.save(sys.argv[1],quality=90); print(s.size)
