from PIL import Image
from pathlib import Path
r=Path(__file__).resolve().parent;N='Dart Lavitz Shana Rose Haschel Albert Meru Kongol Miranda'.split()
s=Image.new('RGB',(2700,1800))
for q,(d,k) in enumerate((('check/old-','Idle'),('studio/after/','Idle'),('check/old-','Walk'),('studio/after/','Walk'),('check/old-','Back'),('studio/after/','Back'))):
  for i,n in enumerate(N):
    a=Image.open(r/f'{d}{n}-{k}.png').convert('RGB');w,h=a.size;s.paste(a.crop((w//2-w//8,int(h*.7),w//2+w//8,int(h*.7)+w//4)).resize((300,300),Image.LANCZOS),(i*300,q*300))
s.save(r/'check/feet.png')
