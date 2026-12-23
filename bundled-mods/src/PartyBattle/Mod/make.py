"""Build HDParty-v01.jar: one mod with the loader in Mod/src and the models in Models. Replaces PartyField-v01 and OriginalDart-v05."""
import subprocess,zipfile,shutil,sys
from pathlib import Path
import numpy as np
here=Path(__file__).resolve().parent;base=here.parent;root=base.parent
sys.path.insert(0,str(base/'Source'))
from convert import read,KEEP
tools=root/'Severed Chains/jdk25/bin';cp=f"{base/'Probe/engine/lod-game-snapshot.jar'};{base/'Probe/engine/libs'}/*"
mods=root/'Severed-Chains-Source/mods'
PF,OD='PartyField-v01.jar','OriginalDart-v05.jar'
old={n:((mods/PF),f'seraphim/party/{n}') for n in KEEP if n!='Dart'}|{'Dart':(mods/OD,'seraphim/dart/Dart')}   # Remi's HD field models
put={}
import tempfile
M=base/'Models'
for n in 'Dart Lavitz Shana Rose Haschel Albert Meru Kongol Miranda'.split():
    model=bytearray((M/f'{n}.model').read_bytes());put[n+'.png']=(M/f'{n}.png').read_bytes()
    if n in old:
        # move the kept field parts into our file
        jar,key=old[n];z=zipfile.ZipFile(jar)
        with tempfile.TemporaryDirectory() as t:
            q=Path(t)/'f';q.write_bytes(z.read(key+'.model'));f=read(q);raw=q.read_bytes()
        for i in KEEP[n]:
            assert not any(x[1] for x in f[i][2]),(n,i,'needs a texture')   # vertex colours only, so the battle atlas is enough
            # append the part's blocks, then point its table entry at them
            e=24+28*i;src=np.frombuffer(raw[e:e+28],'<u4').copy()
            ends=sorted({len(raw)-24,*[int(x) for k in range(len(f)) for x in np.frombuffer(raw[24+28*k:52+28*k],'<u4')[[0,2,4]]]})
            for c in(0,2,4):
                s=int(src[c]);stop=next(x for x in ends if x>s)
                while len(model)%4:model+=b'\0'
                src[c]=len(model)-24;model+=raw[24+s:24+stop]
            model[e:e+28]=src.tobytes()
        with tempfile.TemporaryDirectory() as t:
            q=Path(t)/'f';q.write_bytes(model);chk=read(q)
        for i in KEEP[n]:assert len(chk[i][2])==len(f[i][2]) and np.array_equal(chk[i][0],f[i][0]),(n,i)
    put[n+'.model']=bytes(model)
routes=zipfile.ZipFile(mods/PF).read('seraphim/party/routes.txt').decode().split('\n')
put['routes.txt']='\n'.join(' '.join((f[0],f[1],f[4],f[5])) for f in(l.split() for l in routes) if f).encode()+b'\n'
work=here/'work'/'HDParty';shutil.rmtree(work,ignore_errors=True)
subprocess.run([tools/'javac.exe','-proc:none','-cp',cp,'-d',work,*sorted((here/'src').glob('*.java'))],check=True)
out=here/'HDParty-v01.jar'
def add(z,n,d):
    i=zipfile.ZipInfo(n,(2026,1,1,0,0,0));i.compress_type=zipfile.ZIP_STORED if n.endswith('.png') else zipfile.ZIP_DEFLATED;z.writestr(i,d)
with zipfile.ZipFile(out,'w') as z:
    add(z,'META-INF/MANIFEST.MF','Manifest-Version: 1.0\r\n\r\n')
    for p in sorted((here/'src/party_field/lang').glob('*')):add(z,f'party_field/lang/{p.name}',p.read_bytes())
    for p in sorted(work.rglob('*.class')):add(z,p.relative_to(work).as_posix(),p.read_bytes())
    for n in sorted(put):add(z,'seraphim/party/'+n,put[n])
print(out.name,out.stat().st_size)
