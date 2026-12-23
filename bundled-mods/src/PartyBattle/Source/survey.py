"""Compare each battle model with the field model of the same character. Reads only."""
import sys,json
from pathlib import Path
import numpy as np
root=Path(__file__).resolve().parents[2]
sys.dont_write_bytecode=True
sys.path.insert(0,str(root/'Dart original cleanup/Source'))
from read_tmd import read
files=root/'Severed Chains/files'
src={'Dart':('SECT/DRGN21.BIN/41/0','SECT/DRGN21.BIN/41/1')}
for n in 'Lavitz Shana Rose Haschel Albert Meru Kongol Miranda'.split():
    d=json.loads((root/'Party original cleanup'/n/'source.json').read_text(encoding='utf-8-sig'));src[n]=(d['model'],d['pose'])
def anim(p):
    b=p.read_bytes();n=int.from_bytes(b[12:14],'little')
    return np.frombuffer(b[16:16+(len(b)-16)//(12*n)*12*n],np.int16).reshape(-1,n,6)
if __name__=='__main__':
    for n,(m,a) in src.items():
        c=files/'characters'/n.lower()/'models/combat'
        for tag,mp,ap in(('field',files/m,files/a),('battle',c/'32',c/'0')):
            o=read(mp);k=anim(ap)
            tris=sum(len(f[0])-2 for p in o for f in p[2])
            print(f'\n{n} {tag}: parts {len(o)} anim {k.shape[:2]} tris {tris}')
            for i,p in enumerate(o):
                v=p[0];
                print(f'  {i:2} v{len(v):3} f{len(p[2]):3} tex{sum(bool(f[1]) for f in p[2]):3} min{v.min(0).astype(int) if len(v) else "-"} max{v.max(0).astype(int) if len(v) else "-"} T{k[0][i][3:] if i<k.shape[1] else "-"} R{k[0][i][:3] if i<k.shape[1] else "-"}')
