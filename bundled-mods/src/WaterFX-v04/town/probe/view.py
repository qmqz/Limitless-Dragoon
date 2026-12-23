import sys
from PIL import Image
# view.py out cut:x0,y0,x1,y1 name... (frame fractions) -> stacked
out,spec,*names=sys.argv[1:]; c,b=spec.split(':'); b=[float(v) for v in b.split(',')]
ims=[Image.open(f'out/{n}/cut{c}.png') for n in names]; ims=[i.crop([int(b[0]*i.width),int(b[1]*i.height),int(b[2]*i.width),int(b[3]*i.height)]) for i in ims]
wide=ims[0].width>ims[0].height*1.2; W=Image.new('RGB',(ims[0].width,sum(i.height for i in ims)) if wide else (sum(i.width for i in ims),ims[0].height)); o=0
for i in ims: W.paste(i,(0,o) if wide else (o,0)); o+=i.height if wide else i.width
W.thumbnail((2200,2200)); W.save(out); print(W.size)
