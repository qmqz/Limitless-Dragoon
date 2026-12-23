"""Load any scene's current art. plate(cut) -> (bg opener, [fg openers])"""
import csv,io,zipfile,functools
from pathlib import Path
from PIL import Image
Image.MAX_IMAGE_PIXELS=None
F=Path(r'C:/Users/Seraphim/Desktop/legend of dragoon modding'); G=F/'Severed-Chains-Source'; M=G/'mods'
ROUTES={int(l.split()[0]):list(map(int,l.split()[1:])) for l in zipfile.ZipFile(G/'bundled-mods/WaterFX-v04.jar').read('seraphim/water/routes.txt').decode().splitlines()}
LATER={}
for l in zipfile.ZipFile(M/'Discs2-4Scenery-v03.jar').read('later_scenery/index.txt').decode().splitlines():
    a=l.split(); LATER.setdefault(int(a[1]),G/'Discs2-4-4K'/(a[2]+'.zip'))
def rows(): return list(csv.DictReader(open(F/'Background coverage.csv')))
@functools.lru_cache(None)
def where(cut):
    if cut==201: return M/'FletzEntrance-v01.jar','seraphim/fletz/cut201/','background.png'
    if cut==202: return M/'FletzCanalBridge-v01.jar','seraphim/fletz/cut202/','background.png'
    if cut==12: return M/'SelesVillage-v01.jar','seraphim/seles/cut012/','background.png'
    for j,p in(('FletzCity-v02.jar','city/%d/'),('DonauCity-v01.jar','donau_bg/%d/')):
        with zipfile.ZipFile(M/j) as z:
            if p%cut+'bg.png' in z.namelist(): return M/j,p%cut,'bg.png'
    for r in rows():
        if int(r['Cut'])==cut and r['ArtCut']:
            for q in(G/'Disc1-4K'/f'{int(r["ArtCut"]):03}.zip' if r['ArtDisc']=='1' else None,LATER.get(cut)):
                if q and q.exists(): return q,'','bg.png'
    return None
def bg(cut):
    j,p,n=where(cut)
    with zipfile.ZipFile(j) as z: return Image.open(io.BytesIO(z.read(p+n)))
def fgs(cut):
    j,p,_=where(cut)
    with zipfile.ZipFile(j) as z: return [Image.open(io.BytesIO(z.read(n))) for n in sorted(z.namelist()) if n.startswith(p+'fg') and n.endswith('.png')]
