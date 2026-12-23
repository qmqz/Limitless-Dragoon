"""python old.py <folder of faces*.txt from probe/Shots.java> <WaterFX jar with the masks> <out old.txt> [preview folder]
Lists the faces of the game's own water that lie on the new water, so TownWater can switch them off.
Only ripple and net textures count as water. Fog, light rays, glows and foam share the model and stay."""
import glob,re,sys,zipfile
from pathlib import Path
import numpy as np
from PIL import Image,ImageDraw
from scene import env,files
# cut: strips that hold water, by hand from the textures. WaterFX.java already takes over the routed cuts.
WATER={13:'0',742:'0',50:'1',51:'0',58:'1',67:'1',199:'1',228:'0',297:'01',303:'0',304:'0',305:'0',308:'0',310:'0',315:'1',324:'0',325:'0',
 327:'0',329:'0',330:'0',331:'0',332:'0',333:'0',334:'0',335:'0',336:'0',344:'0',361:'0',364:'0',365:'01',366:'1',381:'0',382:'0',
 563:'0',564:'0',567:'01',568:'0',595:'1',601:'0',608:'0',609:'0',613:'0',629:'1',661:'1',663:'0',671:'1',672:'1',673:'0',698:'0',709:'01',710:'01',764:'0',779:'0'}
# 50, 51, 315 and 567 use the fog texture for the surface itself; light rays touch the water there, so ask for more overlap.
# 58, 344 and 698: the last scraps beside the new water go too. In 601 the glowing orb's ring reaches over the water.
LEAST={50:.5,51:.5,58:0,315:.5,344:0,567:.5,601:.5,698:0}
def load(p):
    M=[]
    for l in open(p):
        t=l.split()
        if l[0]=='M': M.append(dict(slot=int(t[2]),file=int(t[3].split('/')[1].split('_')[0]),n=int(t[4]),v=[]))
        elif l[0]=='V': M[-1]['v'].append([float(x) for x in t[1:]])
    for m in M: m['v']=np.array(m['v']).reshape(-1,16)
    return M
def main(src,jar,out,show=None):
    z=zipfile.ZipFile(jar); areas={int(l.split()[0]):l.split() for l in z.read('seraphim/water/town/areas.txt').decode().splitlines()}
    rows=[]
    for c,strips in sorted(WATER.items()):
        p=glob.glob(f'{src}/**/faces{c}.txt',recursive=True)
        M=load(p[0]); a=areas[c]; e=env(c); W,H,L,T,R,B=map(int,a[2:8]); full=Image.new('L',(W,H))
        full.paste(Image.open(z.open(f'seraphim/water/town/{a[1]}-mask.png')).convert('RGB').split()[0].resize((R-L,B-T)),(L,T))
        s=np.asarray(full)[::4,::4]>40; view=np.fromfile(files/f"SECT/DRGN0.BIN/{M[0]['file']+1}/1",'<i2'); m3=view[:9].reshape(3,3)/4096.; t=view[9:12]; k=np.array([W,H])/(e['w'],e['ht'])/4
        pic=Image.fromarray((s*90).astype('u1')).convert('RGB'); d=ImageDraw.Draw(pic); hid=kept=0
        for m in M:
            v=m['v']; i=0; gone=[]
            while i<len(v):
                n=4 if int(v[i,15])&16 else 3; f=v[i:i+n]; at=i; i+=n; row=(int(f[0,10])>>6)-368
                if not int(f[0,15])&2 or str(row) not in strips or int(f[0,9])&15!=15 or not f[:,:3].any() or f[:,7].min()<192: continue
                if c in(13,742) and f[:,7].mean()>=224: continue # smoke
                x=f[:,:3]@m3.T+t; q=[tuple(u) for u in (x[:,:2]*e['h']/np.maximum(x[:,2:],1)+(e['w']/2,e['ht']/2))*k]; q=[q[0],q[1],q[3],q[2]] if n==4 else q
                im=Image.new('1',(s.shape[1],s.shape[0])); ImageDraw.Draw(im).polygon(q,fill=1); im=np.asarray(im); wet=(s&im).sum()/max(1,im.sum())
                off=im.sum()>0 and wet>=LEAST.get(c,.08)
                d.polygon(q,outline=(255,80,80) if off else (80,255,80))
                if off: gone.append(at); hid+=1
                elif im.sum(): kept+=1
            if gone: rows.append(' '.join(map(str,[c,m['n'],m['slot'],len(v),*gone])))
        print(c,'hidden',hid,'kept',kept)
        if show: Path(show).mkdir(exist_ok=True); pic.save(f'{show}/{c}.png')
    Path(out).write_text('\n'.join(rows)+'\n')
if __name__=='__main__': main(*sys.argv[1:])
