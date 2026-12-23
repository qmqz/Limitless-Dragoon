"""Build trial jars: the shipped loaders with battle geometry and battle atlases. Same mod IDs, so they replace the shipped jars one for one."""
import subprocess,zipfile,re,io
from pathlib import Path
here=Path(__file__).resolve().parent;base=here.parent;root=base.parent
tools=root/'Severed Chains/jdk25/bin';engine=base/'Probe/engine'
cp=f"{engine/'lod-game-snapshot.jar'};{engine/'libs'}/*"
mods=root/'Severed-Chains-Source/mods'
def sub(s,*pairs):
    for a,b in pairs:
        assert s.count(a)==1,(s.count(a),a);s=s.replace(a,b)
    return s
party=sub((root/'Party original cleanup/Runtime/Loader/PartyField.java').read_text(encoding='utf-8'),
 ('record Asset(String name, TmdObjTable1c[] parts, byte[] png) {}','record Asset(String name, TmdObjTable1c[] parts, byte[] png, Set<Integer> keep, byte[] keepPng) {}'),
 ('''byte[] model = read(f[0] + ".model"), png = read(f[0] + ".png");
                if(!sha(model).equals(f[2]) || !sha(png).equals(f[3]))
                    throw new IOException("Payload mismatch for " + f[0]);
                var hd = parts(f[0], model);''','''byte[] model = read("battle/" + f[0] + ".model"), png = read("battle/" + f[0] + ".png");
                var hd = parts(f[0], model);
                // Ponytail and ribbon channels that no battle part covers keep the field art.
                Set<Integer> keep = f[0].equals("Albert") ? Set.of(17, 18, 19) : f[0].equals("Meru") ? Set.of(14, 15, 16, 17, 18, 19) : Set.of();
                byte[] keepPng = null;
                if(!keep.isEmpty()) {
                    var field = parts(f[0], read(f[0] + ".model"));
                    for(int k : keep) hd[k] = field[k];
                    keepPng = read(f[0] + ".png");
                }'''),
 ('asset = new Asset(f[0], hd, png);','asset = new Asset(f[0], hd, png, keep, keepPng);'),
 ('Texture texture = null;\n        try {\n            texture = Texture.create("HD " + asset.name + " atlas", builder -> {\n                var bytes = MemoryUtil.memAlloc(asset.png.length);\n                try {\n                    builder.png(bytes.put(asset.png).flip());',
  'Texture texture = null, extra = null;\n        try {\n            texture = atlas(asset.name, asset.png);\n            if(asset.keepPng != null) extra = atlas(asset.name + " field", asset.keepPng);\n            /*'),
 ('finally { MemoryUtil.memFree(bytes); }\n            });','finally { MemoryUtil.memFree(bytes); }\n            });*/'),
 ('var mesh = TmdObjLoader.fromObjTable("HD " + asset.name + " " + i, asset.parts[i], 0, 64, 112);\n                draws[i] = new Draw(mesh, texture, i == 0);',
  'boolean kept = asset.keep.contains(i);\n                var mesh = TmdObjLoader.fromObjTable("HD " + asset.name + " " + i, asset.parts[i], 0, kept ? 64 : 256, kept ? 112 : 256);\n                draws[i] = new Draw(mesh, kept ? extra : texture, i == 0 || kept && i == Collections.min(asset.keep));'),
 ('    private void attach(Target target, boolean live) {','''    private static Texture atlas(String name, byte[] png) {
        return Texture.create("HD " + name + " atlas", builder -> {
            var bytes = MemoryUtil.memAlloc(png.length);
            try {
                builder.png(bytes.put(png).flip());
                builder.minFilter(true); builder.magFilter(true);
                builder.wrapS(false); builder.wrapT(false);
            } finally { MemoryUtil.memFree(bytes); }
        });
    }

    private void attach(Target target, boolean live) {'''),
 ('HD Party v01 | {}','HD Party battle trial | {}'))
fix=root/'Expansion/TextureAudit/41/repair'
dart=sub((fix/'GlobalDart.java').read_text(encoding='utf-8'),
 ('header.getInt(16) != 1170 || header.getInt(20) != 2048','header.getInt(16) != 2048 || header.getInt(20) != 2048'),
 ('hd[source], 0, 64, 112)','hd[source], 0, 256, 256)'),('HD Dart v01 | {}','HD Dart battle trial | {}'))
def jar(src,out,sources,put):
    work=here/'work'/out;(work/'src').mkdir(parents=True,exist_ok=True)
    for n,t in sources.items():(work/'src'/n).write_text(t,encoding='utf-8')
    subprocess.run([tools/'javac.exe','-proc:none','-cp',cp,'-d',work/'classes',*[work/'src'/n for n in sources]],check=True)
    with zipfile.ZipFile(mods/src) as a,zipfile.ZipFile(here/out,'w',zipfile.ZIP_STORED) as z:
        for n in a.namelist():
            if not n.endswith('/') and not n.endswith('.class') and n not in put:z.writestr(n,a.read(n))
        for p in (work/'classes').rglob('*.class'):z.write(p,p.relative_to(work/'classes').as_posix())
        for n,p in put.items():z.write(p,n)
    print(out,(here/out).stat().st_size)
M=base/'Models'
jar('PartyField-v01.jar','PartyField-battle.jar',{'PartyField.java':party},{f'seraphim/party/battle/{n}.{e}':M/f'{n}.{e}' for n in 'Shana Lavitz Rose Haschel Albert Meru Kongol Miranda'.split() for e in('model','png')})
jar('OriginalDart-v05.jar','OriginalDart-battle.jar',{'GlobalDart.java':dart,'SwordGuard.java':(fix/'SwordGuard.java').read_text(encoding='utf-8')},{'seraphim/dart/Dart.model':M/'Dart.model','seraphim/dart/Dart-012-2K.png':M/'Dart.png'})
