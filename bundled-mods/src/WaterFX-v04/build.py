"""Build WaterFX-v04.jar: python build.py <any earlier WaterFX jar> <classpath> <javac> <plate dir with bg201/202/217/218.png> <folder written by bake.py> <out jar>
The retail overlay data comes from the earlier jar unchanged; only the classes, options and town maps are new."""
import shutil,subprocess,sys,zipfile
from pathlib import Path
from tempfile import TemporaryDirectory
from PIL import Image
HERE=Path(__file__).resolve().parent
prev,cp,javac,plates,baked,out=sys.argv[1:]
# art, size and box come from reflect.py; then distance, pitch, native width, strength, lamps, waves, tint, strongest, cutouts
FLETZ={201:'475 23.9 384 .15 0',202:'457 25.06 384 .15 0',217:'475 23.9 384 .29 1',218:'457 25.06 384 .29 1'}
SAME={56:14,742:13,236:230} # cuts that show another cut's plate
sys.path.insert(0,str(HERE/'town'))
from waves import wave_atlas
from foam import foam_tile
from scene import env
with TemporaryDirectory() as t:
    t=Path(t); (t/'town').mkdir(); (t/'cls').mkdir()
    jobs=[subprocess.Popen([sys.executable,HERE/'town/reflect.py',plates,t/'town']),
          subprocess.Popen([javac,'-nowarn','-proc:none','-cp',cp,'-d',t/'cls',*HERE.glob('*.java')])]
    assert all([j.wait()==0 for j in jobs])
    Image.fromarray(wave_atlas()).save(t/'town/slopes.png')
    Image.fromarray(foam_tile()).save(t/'town/foam.png')
    rows=[]
    for l in (t/'town/areas.txt').read_text().splitlines():
        c,rest=l.split(' ',1); c=int(c); rows.append(f"{c} {c} {rest} {FLETZ[c]} 1 .58 .84 1.08 .8"+(' 3' if c in(202,218) else ''))
    for f in sorted(Path(baked).glob('*.row')):
        r=f.read_text().split(); rows.append(' '.join(r))
        for k in('mirror.jpg','mask.png'): shutil.copy(Path(baked)/f'{r[1]}-{k}',t/'town')
        for cut in(k for k,v in SAME.items() if v==int(r[0])):
            e=env(cut); rows.append(' '.join(map(str,[cut,*r[1:8],e['h'],e['pitch'],e['w'],*r[11:]])))
    print(len(rows),'scenes')
    (t/'town/areas.txt').write_text('\n'.join(rows)+'\n')
    with zipfile.ZipFile(prev) as old,zipfile.ZipFile(out,'w',zipfile.ZIP_DEFLATED) as jar:
        for n in old.namelist():
            if not n.endswith(('.class','.glsl','.lang')) and '/town/' not in n: jar.writestr(n,old.read(n))
        for f in (t/'cls').rglob('*.class'): jar.write(f,f.relative_to(t/'cls'))
        jar.write(HERE/'reflection.glsl','seraphim/water/reflection.glsl')
        for f in (HERE/'water_fx').rglob('*.lang'): jar.write(f,f.relative_to(HERE))
        for f in [*(t/'town').iterdir(),HERE/'town/town.glsl',HERE/'town/old.txt',HERE/'town/foam.txt']: jar.write(f,'seraphim/water/town/'+f.name)
print(out,Path(out).stat().st_size)
