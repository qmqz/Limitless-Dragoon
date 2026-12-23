"""Hidden isolated game runs. python run.py name:kind:tour[:chapter] ... ; variants before/after run side by side."""
import os,shutil,subprocess,sys
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
here=Path(__file__).resolve().parent;base=here.parent;root=base.parent
game=root/'Severed-Chains-Source';tools=root/'Severed Chains/jdk25/bin';eng=here/'engine'
P=f"{here/'classes'};{eng/'lod-game-snapshot.jar'};{eng/'libs'}/*"
# every mod that repaints or remodels people on the field; without them the disc's own characters are drawn
REMI=('PartyField-','OriginalDart-','SelesDart-','DartCart-','Disc1NPCs-','Discs2-4NPCs-','SelesParents-','SelesResidents-','FletzResidents-','DonauResidents-')
# variants: original = the disc's characters, before = Remi's HD field models, after = the new mod, public = the new mod with only the mods players get
NEW=base/'Mod/HDParty-v01.jar'
def build():
    cls=here/'classes';shutil.rmtree(cls,ignore_errors=True);cls.mkdir()
    show=lambda p:subprocess.run(['git','-C',str(game),'show','HEAD:'+p],check=True,capture_output=True).stdout.decode('utf-8')
    (here/'src').mkdir(exist_ok=True)
    (here/'src/SdlWindow.java').write_text(show('src/main/java/legend/core/platform/SdlWindow.java').replace('SDL_ShowWindow(this.window);',''),encoding='utf-8')
    c=show('src/main/java/legend/core/GameEngine.java').replace('Unpacker.unpack();','if(!Files.isRegularFile(Path.of("files/version"))) throw new UnpackerException("Missing private cache");')
    c='\n'.join(l for l in c.splitlines() if not any(t in l for t in('new ScriptPatcher(','DISCORD.init();','DISCORD.destroy();')))
    (here/'src/GameEngine.java').write_text(c,encoding='utf-8')
    subprocess.run([tools/'javac.exe','-nowarn','-proc:none','-cp',P,'-d',cls,here/'src/SdlWindow.java',here/'src/GameEngine.java',root/'VFX/World/work/Updater.java'],check=True)
    h=here/'helper';shutil.rmtree(h,ignore_errors=True)
    subprocess.run([tools/'javac.exe','-nowarn','-proc:none','-cp',P,'-d',h,here/'Shots.java'],check=True)
    (h/'battle_shots/lang').mkdir(parents=True);(h/'battle_shots/lang/en.lang').write_text('battle_shots.name=Shots\n')
    subprocess.run([tools/'jar.exe','--create','--file',here/'Shots.jar','-C',h,'.'],check=True)
def studio(variant):
    import json
    d=base/'Game'/f'studio-{variant}';(d/'mods').mkdir(parents=True,exist_ok=True);(d/'saves').mkdir(exist_ok=True)
    for n in('files','gfx','lang','patches','isos'):
        if not (d/n).exists():subprocess.run(['cmd','/c','mklink','/J',str(d/n),str(game/n)],check=True,stdout=subprocess.DEVNULL)
    for n in('config.conf','config.dcnf','credits.txt','gamecontrollerdb.txt','log4j2.xml'):shutil.copy2(game/n,d/n)
    c=d/'config.dcnf';c.write_bytes(c.read_bytes().replace(b'lod_core:fullscreen\x01\x00\x00\x00\x01',b'lod_core:fullscreen\x01\x00\x00\x00\x00'))
    for p in (d/'mods').glob('*.jar'):p.unlink()
    pick={'before':[game/'mods/PartyField-v01.jar',game/'mods/OriginalDart-v05.jar'],'original':[]}.get(variant,[NEW])
    for p in [*pick,here/'PartyViewer.jar']:os.link(p,d/'mods'/p.name)
    out=base/'Review/studio'/variant;out.mkdir(parents=True,exist_ok=True)
    rows=['\t'.join(['Dart','1','12','0','15','SECT/DRGN21.BIN/41',str(root/'Dart original cleanup/v04/Band/Dart-012-2K.png')])]
    for n in 'Lavitz Shana Rose Haschel Albert Meru Kongol Miranda'.split():
        m=json.loads((root/'Party original cleanup'/n/'source.json').read_text(encoding='utf-8-sig'))
        rows.append('\t'.join(map(str,[n,m['disc'],m['cut'],m['slot'],m['parts'],Path(m['model']).parent.as_posix(),m['texture']])))
    (out/'sources.tsv').write_text('\n'.join(rows)+'\n')
    log=d/'run.log'
    with log.open('wb') as f:
        try:subprocess.run([tools/'java.exe',f'-Dpreview.out={out}',f'-Dpreview.revised={str(variant!="original").lower()}',f'-Dviewer.retail={str(variant=="original").lower()}','-Dviewer.test=true','-Xmx3G','-Djoml.fastmath','-Djoml.sinLookup','-Djoml.useMathFma',
            '--add-opens=java.base/java.util=ALL-UNNAMED','--add-exports=java.base/jdk.internal.misc=ALL-UNNAMED','--enable-native-access=ALL-UNNAMED','-cp',P,'legend.game.MainWindows'],
            cwd=d,stdout=f,stderr=subprocess.STDOUT,env={**os.environ,'ALSOFT_DRIVERS':'null','SDL_AUDIODRIVER':'dummy'},timeout=80)
        except subprocess.TimeoutExpired:print('studio',variant,'TIMEOUT')
    print('== studio',variant,'\n'.join(l[:200] for l in log.read_text(errors='replace').splitlines() if any(k in l for k in('VIEWED','Exception','SHOTS_END',' ERROR','FAILED','at partyviewer')))[:3000])
def buildstudio():
    h=here/'viewer';shutil.rmtree(h,ignore_errors=True)
    subprocess.run([tools/'javac.exe','-nowarn','-proc:none','-cp',P,'-d',h,here/'src/PartyViewer.java'],check=True)
    (h/'party_viewer/lang').mkdir(parents=True);(h/'party_viewer/lang/en.lang').write_text('party_viewer.name=Viewer\n')
    subprocess.run([tools/'jar.exe','--create','--file',here/'PartyViewer.jar','-C',h,'.'],check=True)
def one(name,variant,kind,tour,chapter='0',lineup='',toggle=''):
    d=base/'Game'/f'{name}-{variant}';(d/'mods').mkdir(parents=True,exist_ok=True);(d/'saves').mkdir(exist_ok=True)
    for n in('files','gfx','lang','patches','isos','Disc1-4K','Discs2-4-4K','ArenaHD'):
        if not (d/n).exists():subprocess.run(['cmd','/c','mklink','/J',str(d/n),str(game/n)],check=True,stdout=subprocess.DEVNULL)
    for n in('config.conf','config.dcnf','credits.txt','gamecontrollerdb.txt','log4j2.xml'):shutil.copy2(game/n,d/n)
    s=d/'config.conf';s.write_text(s.read_text().replace('window_width=960','window_width=1280'))
    c=d/'config.dcnf';c.write_bytes(c.read_bytes().replace(b'lod_core:fullscreen\x01\x00\x00\x00\x01',b'lod_core:fullscreen\x01\x00\x00\x00\x00').replace(b'\x03_8K',b'\x03_4K'))
    for p in (d/'mods').glob('*.jar'):p.unlink()
    for p in (game/'mods').glob('*.jar'):
        if variant=='original' and p.name.startswith(REMI):continue
        if variant=='public' and not p.name.startswith(('ArenaHD-','Transitions-','HDMenus-')):continue
        if variant not in('before','installed') and p.name.startswith(('PartyField-','OriginalDart-','HDParty-')):continue   # installed = Remi's mods folder exactly as it is
        os.link(p,d/'mods'/p.name)
    if variant in('after','public'):os.link(NEW,d/'mods'/NEW.name)
    if variant=='public':os.link(game/'bundled-mods/WorldFX-v06.jar',d/'mods/WorldFX-v06.jar')
    shutil.copy2(here/'Shots.jar',d/'mods/Shots.jar')
    out=base/'Review/game'/variant;out.mkdir(parents=True,exist_ok=True)
    log=d/'run.log'
    with log.open('wb') as f:
        try:subprocess.run([tools/'java.exe',f'-Dshots.output={out}',f'-Dshots.tour={tour}',f'-Dshots.world={str(kind=="world").lower()}',f'-Dshots.chapter={chapter}',f'-Dshots.lineup={lineup}',f'-Dshots.toggle={toggle}',
            f'-Ddisc1.textures={game}/Disc1-4K',f'-Dlater.textures={game}/Discs2-4-4K',f'-Darena.textures={game}/ArenaHD','-Xmx3G','-Djoml.fastmath','-Djoml.sinLookup','-Djoml.useMathFma',
            '--add-opens=java.base/java.util=ALL-UNNAMED','--add-exports=java.base/jdk.internal.misc=ALL-UNNAMED','--enable-native-access=ALL-UNNAMED','-cp',P,'legend.game.MainWindows'],
            cwd=d,stdout=f,stderr=subprocess.STDOUT,env={**os.environ,'ALSOFT_DRIVERS':'null','SDL_AUDIODRIVER':'dummy'},timeout=100)
        except subprocess.TimeoutExpired:print(name,variant,'TIMEOUT')
    t=log.read_text(errors='replace').splitlines()
    print('==',name,variant,'\n'.join(l[:230] for l in t if any(k in l for k in('ACTOR','SKIP','SHOTS_END','HD party','Exception',' ERROR','FAILED')))[:5000])
if __name__=='__main__':
    if '--build' in sys.argv:build()
    V=next((a[3:].split(',') for a in sys.argv if a.startswith('-v=')),['original','after']);todo=[]
    if '--studio' in sys.argv:buildstudio();todo+=[(studio,(v,)) for v in V]
    todo+=[(one,(a.split('|')[0],v,*a.split('|')[1:])) for a in sys.argv[1:] if not a.startswith('-') for v in V]
    with ThreadPoolExecutor(3) as p:list(p.map(lambda j:j[0](*j[1]),todo))
