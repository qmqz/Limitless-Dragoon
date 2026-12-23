"""Build WaterFX-v04.jar: python build.py <WaterFX-v03.jar> <classpath> <javac> <plate dir with bg201/202/217/218.png> <out jar>
The retail overlay data comes from v03 unchanged; only the classes, options and town maps are new."""
import subprocess,sys,zipfile
from pathlib import Path
from tempfile import TemporaryDirectory
from PIL import Image
HERE=Path(__file__).resolve().parent
prev,cp,javac,plates,out=sys.argv[1:]
VIEW={201:'475 23.9 day',202:'457 25.06 day 3',217:'475 23.9 night',218:'457 25.06 night 3'}
with TemporaryDirectory() as t:
    t=Path(t); (t/'town').mkdir(); (t/'cls').mkdir()
    jobs=[subprocess.Popen([sys.executable,HERE/'town/reflect.py',plates,t/'town']),
          subprocess.Popen([javac,'-nowarn','-proc:none','-cp',cp,'-d',t/'cls',*HERE.glob('*.java')])]
    assert all([j.wait()==0 for j in jobs])
    sys.path.insert(0,str(HERE/'town')); from waves import wave_atlas
    Image.fromarray(wave_atlas()).save(t/'town/slopes.png')
    rows=[l.strip()+' '+VIEW[int(l.split()[0])] for l in (t/'town/areas.txt').read_text().splitlines()]
    (t/'town/areas.txt').write_text('\n'.join(rows)+'\n')
    with zipfile.ZipFile(prev) as old,zipfile.ZipFile(out,'w',zipfile.ZIP_DEFLATED) as jar:
        for n in old.namelist():
            if not n.endswith(('.class','.glsl','.lang')): jar.writestr(n,old.read(n))
        for f in (t/'cls').rglob('*.class'): jar.write(f,f.relative_to(t/'cls'))
        jar.write(HERE/'reflection.glsl','seraphim/water/reflection.glsl')
        for f in (HERE/'water_fx').rglob('*.lang'): jar.write(f,f.relative_to(HERE))
        for f in [*(t/'town').iterdir(),HERE/'town/town.glsl']: jar.write(f,'seraphim/water/town/'+f.name)
print(out,Path(out).stat().st_size)
