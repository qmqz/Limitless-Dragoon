from PIL import Image
from pathlib import Path
r=Path(__file__).resolve().parent
s=Image.new('RGB',(2700,1200))
for q,k in enumerate(('Idle','Walk')):
  for i,n in enumerate('Dart Lavitz Shana Rose Haschel Albert Meru Kongol Miranda'.split()):
    a=Image.open(r/f'studio/after/{n}-{k}.png');w,h=a.size;s.paste(a.crop((w//2-h//4,0,w//2+h//4,h)).resize((300,600),Image.LANCZOS),(i*300,q*600))
s.save(r/'check/fix2.png')
